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
    private const val MIME_WHATSAPP_STICKER = "image/webp.wasticker"

    fun resolveAcceptedMime(editorInfo: EditorInfo?): String? {
        if (editorInfo == null) return null
        val mimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        // Prefer WhatsApp's sticker MIME type so it sends directly as a sticker
        if (mimeTypes.any { it.equals(MIME_WHATSAPP_STICKER, ignoreCase = true) }) {
            return MIME_WHATSAPP_STICKER
        }
        if (mimeTypes.any { ClipDescription.compareMimeTypes(MIME_WEBP, it) }) {
            return MIME_WEBP
        }
        return null
    }

    fun acceptsWebp(editorInfo: EditorInfo?): Boolean = resolveAcceptedMime(editorInfo) != null

    fun send(
        service: FcitxInputMethodService,
        fcitx: FcitxConnection,
        entry: StickerEntry,
        onSent: (() -> Unit)? = null
    ) {
        service.lifecycleScope.launch {
            val editorInfo = service.currentInputEditorInfo ?: return@launch
            val ic = service.currentInputConnection ?: return@launch
            val acceptedMime = resolveAcceptedMime(editorInfo)
            if (acceptedMime == null) {
                Timber.d("Target editor does not accept image/webp or image/webp.wasticker, skipping")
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
                arrayOf(acceptedMime)
            )
            val contentInfo = InputContentInfoCompat(contentUri, description, null)
            val ok = InputConnectionCompat.commitContent(
                ic,
                editorInfo,
                contentInfo,
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null
            )
            Timber.d("commitContent(%s, mime=%s) -> %s", entry.path, acceptedMime, ok)
            if (ok) {
                onSent?.invoke()
            }
        }
    }
}
