/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import kotlinx.serialization.Serializable

@Serializable
data class StickerEntry(
    val path: String,
    val pack: String = "",
    val name: String = "",
    val keywords: List<String> = emptyList(),
    val pinyin: String = "",
    val initials: String = "",
    val animated: Boolean = false
)
