/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.common.PaddingPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.modified.MySwitchPreference
import org.fcitx.fcitx5.android.utils.addPreference
import org.fcitx.fcitx5.android.utils.toast

class StickerSettingsFragment : PaddingPreferenceFragment() {

    private lateinit var pickFolderLauncher: ActivityResultLauncher<Uri?>
    private var folderPref: Preference? = null
    private var statusPref: Preference? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickFolderLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                ctx.toast(e)
                return@registerForActivityResult
            }
            StickerRepository.init(ctx)
            StickerRepository.setRootUriAndReload(uri)
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val ctx = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(ctx).apply {
            addPreference(MySwitchPreference(ctx).apply {
                key = AppPrefs.getInstance().internal.stickerSuggestionsEnabled.key
                setTitle(R.string.sticker_suggestions_enable)
                setSummary(R.string.sticker_suggestions_enable_summary)
                setDefaultValue(true)
                isIconSpaceReserved = false
                isSingleLineTitle = false
            })

            folderPref = Preference(ctx).apply {
                setTitle(R.string.sticker_folder)
                isIconSpaceReserved = false
                isSingleLineTitle = false
                setOnPreferenceClickListener {
                    val current = AppPrefs.getInstance().internal.stickerRootUri.getValue()
                    val initial = current.takeIf { it.isNotBlank() }?.let(Uri::parse)
                    pickFolderLauncher.launch(initial)
                    true
                }
            }.also { addPreference(it) }

            addPreference(R.string.sticker_reload_index) {
                StickerRepository.init(ctx)
                StickerRepository.reload()
                ctx.toast(R.string.sticker_reloading)
            }

            addPreference(R.string.sticker_clear_folder) {
                StickerRepository.clearRootUri()
                ctx.toast(R.string.done)
            }

            statusPref = Preference(ctx).apply {
                setTitle(R.string.sticker_index_status)
                isSelectable = false
                isIconSpaceReserved = false
                isSingleLineTitle = false
            }.also { addPreference(it) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StickerRepository.init(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                StickerRepository.state.collect { state ->
                    updateUi(state)
                }
            }
        }
    }

    private fun updateUi(state: StickerRepository.LoadState) {
        val ctx = context ?: return
        folderPref?.summary = if (state.rootUri.isBlank()) {
            ctx.getString(R.string.sticker_folder_not_set)
        } else {
            Uri.decode(state.rootUri)
        }

        statusPref?.summary = when {
            state.loading -> ctx.getString(R.string.sticker_reloading)
            state.error != null -> ctx.getString(R.string.sticker_status_error, state.error)
            state.rootUri.isBlank() -> ctx.getString(R.string.sticker_folder_not_set)
            else -> ctx.getString(R.string.sticker_status_loaded, state.entryCount, state.packCount)
        }
    }
}
