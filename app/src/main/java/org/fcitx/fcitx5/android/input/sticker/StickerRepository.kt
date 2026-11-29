/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import timber.log.Timber
import java.io.File
import java.security.MessageDigest

object StickerRepository {

    data class LoadState(
        val rootUri: String = "",
        val entryCount: Int = 0,
        val packCount: Int = 0,
        val loading: Boolean = false,
        val error: String? = null
    )

    private const val INDEX_FILE_NAME = "index.json"
    private const val CACHE_SUBDIR = "stickers"
    private const val MAX_CACHED_FILES = 40

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("StickerRepository"))

    private lateinit var appContext: Context
    private var initialized = false
    private var reloadJob: Job? = null

    @Volatile
    var index: StickerIndex = StickerIndex.EMPTY
        private set

    @Volatile
    private var pathToUri: Map<String, Uri> = emptyMap()

    private val _state = MutableStateFlow(LoadState())
    val state: StateFlow<LoadState> = _state.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        initialized = true
        val rootUri = AppPrefs.getInstance().internal.stickerRootUri.getValue()
        if (rootUri.isNotBlank()) {
            reload()
        }
    }

    fun setRootUriAndReload(uri: Uri) {
        AppPrefs.getInstance().internal.stickerRootUri.setValue(uri.toString())
        reload()
    }

    fun clearRootUri() {
        AppPrefs.getInstance().internal.stickerRootUri.setValue("")
        reloadJob?.cancel()
        index = StickerIndex.EMPTY
        pathToUri = emptyMap()
        _state.value = LoadState()
    }

    fun reload(): Job {
        reloadJob?.cancel()
        val job = scope.launch {
            reloadInternal()
        }
        reloadJob = job
        return job
    }

    private suspend fun reloadInternal() {
        if (!initialized) return
        val rootUriStr = AppPrefs.getInstance().internal.stickerRootUri.getValue()
        if (rootUriStr.isBlank()) {
            index = StickerIndex.EMPTY
            pathToUri = emptyMap()
            _state.value = LoadState()
            return
        }

        _state.value = _state.value.copy(rootUri = rootUriStr, loading = true, error = null)

        try {
            val treeUri = Uri.parse(rootUriStr)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val uriMap = HashMap<String, Uri>()
            var indexDocUri: Uri? = null

            val resolver = appContext.contentResolver

            fun scanDirectory(parentDocId: String, prefix: String) {
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val childDocId = cursor.getString(idIdx) ?: continue
                        val displayName = cursor.getString(nameIdx) ?: continue
                        val mimeType = cursor.getString(mimeIdx) ?: ""
                        val relPath = if (prefix.isEmpty()) displayName else "$prefix/$displayName"

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            scanDirectory(childDocId, relPath)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                            if (prefix.isEmpty() && displayName == INDEX_FILE_NAME) {
                                indexDocUri = docUri
                            } else if (displayName.endsWith(".webp", ignoreCase = true)) {
                                uriMap[normalizeRelPath(relPath)] = docUri
                            }
                        }
                    }
                }
            }

            scanDirectory(rootDocId, "")

            val resolvedIndexUri = indexDocUri
                ?: throw IllegalStateException("index.json not found in selected folder")

            val rawJson = resolver.openInputStream(resolvedIndexUri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: throw IllegalStateException("Unable to read index.json")

            val parsed = json.decodeFromString<List<StickerEntry>>(rawJson)
            val validEntries = parsed.filter { uriMap.containsKey(normalizeRelPath(it.path)) }
            val builtIndex = StickerIndex(validEntries)

            pathToUri = uriMap
            index = builtIndex
            _state.value = LoadState(
                rootUri = rootUriStr,
                entryCount = builtIndex.entries.size,
                packCount = builtIndex.packCount,
                loading = false,
                error = null
            )
            Timber.i(
                "Loaded %d stickers (%d packs, %d in index.json) from %s",
                builtIndex.entries.size,
                builtIndex.packCount,
                parsed.size,
                rootUriStr
            )
        } catch (e: Exception) {
            Timber.w(e, "Failed to load sticker index")
            index = StickerIndex.EMPTY
            pathToUri = emptyMap()
            _state.value = LoadState(
                rootUri = rootUriStr,
                entryCount = 0,
                packCount = 0,
                loading = false,
                error = e.localizedMessage ?: e.javaClass.simpleName
            )
        }
    }

    fun resolveUri(relativePath: String): Uri? = pathToUri[normalizeRelPath(relativePath)]

    suspend fun stageToCacheFile(context: Context, entry: StickerEntry): File? =
        withContext(Dispatchers.IO) {
            val sourceUri = resolveUri(entry.path) ?: return@withContext null
            val cacheDir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            val targetFile = File(cacheDir, "${hashPath(entry.path)}.webp")

            if (targetFile.exists() && targetFile.length() > 0L) {
                targetFile.setLastModified(System.currentTimeMillis())
                return@withContext targetFile
            }

            val tmpFile = File(cacheDir, "${targetFile.name}.tmp")
            try {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    tmpFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null

                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                pruneCacheDir(cacheDir)
                targetFile
            } catch (e: Exception) {
                tmpFile.delete()
                Timber.w(e, "Failed to stage sticker %s", entry.path)
                null
            }
        }

    private fun pruneCacheDir(cacheDir: File) {
        val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".webp") } ?: return
        if (files.size <= MAX_CACHED_FILES) return
        files.sortBy { it.lastModified() }
        val toDelete = files.size - MAX_CACHED_FILES
        for (i in 0 until toDelete) {
            files[i].delete()
        }
    }

    private fun normalizeRelPath(path: String): String =
        path.replace('\\', '/').trimStart('/')

    private fun hashPath(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        return buildString(16) {
            for (i in 0 until 8) {
                val v = digest[i].toInt() and 0xFF
                append("0123456789abcdef"[v ushr 4])
                append("0123456789abcdef"[v and 0x0F])
            }
        }
    }
}
