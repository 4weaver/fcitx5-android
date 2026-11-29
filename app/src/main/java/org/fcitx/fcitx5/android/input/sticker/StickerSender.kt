/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.content.ClipDescription
import android.view.inputmethod.EditorInfo
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import timber.log.Timber

object StickerSender {

    private const val MIME_WEBP = "image/webp"

    fun acceptsWebp(editorInfo: EditorInfo?): Boolean {
        if (editorInfo == null) return false
        val mimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        return mimeTypes.any { mime ->
            ClipDescription.compareMimeTypes(MIME_WEBP, mime)
        }
    }

    fun send(
        service: FcitxInputMethodService,
        fcitx: FcitxConnection,
        entry: StickerEntry,
        onSent: (() -> Unit)? = null
    ) {
        service.lifecycleScope.launch {
            val editorInfo = service.currentInputEditorInfo ?: return@launch
            val ic = service.currentInputConnection ?: return@launch
            if (!acceptsWebp(editorInfo)) {
                Timber.d("Target editor does not accept image/webp, skipping sticker send")
                return@launch
            }

            val cacheFile = StickerRepository.stageToCacheFile(service, entry)
            if (cacheFile == null) {
                Timber.w("Could not stage sticker file for %s", entry.path)
                return@launch
            }

            val authority = "${service.packageName}.sticker.fileprovider"
            val contentUri = try {
                FileProvider.getUriForFile(service, authority, cacheFile)
            } catch (e: Exception) {
                Timber.w(e, "FileProvider.getUriForFile failed for %s", cacheFile)
                return@launch
            }

            // Reset fcitx5 state and clear any active composing text before committing the sticker
            fcitx.runOnReady { reset() }
            ic.setComposingText("", 1)
            ic.finishComposingText()

            val description = ClipDescription(
                entry.name.ifBlank { "sticker" },
                arrayOf(MIME_WEBP)
            )
            val contentInfo = InputContentInfoCompat(contentUri, description, null)
            val ok = InputConnectionCompat.commitContent(
                ic,
                editorInfo,
                contentInfo,
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null
            )
            Timber.d("commitContent(%s) -> %s", entry.path, ok)
            if (ok) {
                onSent?.invoke()
            }
        }
    }
}
