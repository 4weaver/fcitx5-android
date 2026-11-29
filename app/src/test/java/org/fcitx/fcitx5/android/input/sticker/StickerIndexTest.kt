/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerIndexTest {

    private val sampleEntries = listOf(
        StickerEntry(
            path = "契和他的朋友们/吃瓜_chigua_cg.webp",
            pack = "契和他的朋友们",
            name = "吃瓜",
            keywords = listOf("吃瓜"),
            pinyin = "chigua",
            initials = "cg",
            animated = true
        ),
        StickerEntry(
            path = "日常/吃瓜群众_chiguaqunzhong_cgqz.webp",
            pack = "日常",
            name = "吃瓜群众",
            keywords = listOf("吃瓜群众", "围观"),
            pinyin = "chiguaqunzhong",
            initials = "cgqz",
            animated = false
        ),
        StickerEntry(
            path = "日常/成功_chenggong_cg.webp",
            pack = "日常",
            name = "成功",
            keywords = listOf("成功"),
            pinyin = "chenggong",
            initials = "cg",
            animated = false
        ),
        StickerEntry(
            path = "契和他的朋友们/开心_kaixin_kx.webp",
            pack = "契和他的朋友们",
            name = "开心",
            keywords = listOf("开心", "快乐"),
            pinyin = "kaixin",
            initials = "kx",
            animated = false
        )
    )

    @Test
    fun exactChineseRankedBeforePrefixChinese() {
        val index = StickerIndex(sampleEntries)
        val result = index.query(listOf("吃瓜"))
        assertEquals(listOf("吃瓜", "吃瓜群众"), result.map { it.name })
    }

    @Test
    fun chineseMatchedBeforeAsciiPinyin() {
        val index = StickerIndex(sampleEntries)
        val result = index.query(listOf("吃瓜", "cg"))
        assertEquals(listOf("吃瓜", "吃瓜群众", "成功"), result.map { it.name })
    }

    @Test
    fun pinyinAndInitialsMatchIncludingApostrophe() {
        val index = StickerIndex(sampleEntries)
        val byPinyin = index.query(listOf("chi'gua"))
        assertEquals(listOf("吃瓜", "吃瓜群众"), byPinyin.map { it.name })

        val byInitials = index.query(listOf("cg"))
        assertEquals(listOf("吃瓜", "成功", "吃瓜群众"), byInitials.map { it.name })
    }

    @Test
    fun singleAsciiCharDoesNotTriggerNoisyMatches() {
        val index = StickerIndex(sampleEntries)
        assertTrue(index.query(listOf("c")).isEmpty())
    }

    @Test
    fun singleChineseCharMatchesPrefix() {
        val index = StickerIndex(sampleEntries)
        val result = index.query(listOf("吃"))
        assertEquals(listOf("吃瓜", "吃瓜群众"), result.map { it.name })
    }

    @Test
    fun capsResultsToLimit() {
        val many = (1..25).map { i ->
            StickerEntry(
                path = "pack/吃瓜$i.webp",
                pack = "pack",
                name = "吃瓜$i",
                keywords = listOf("吃瓜"),
                pinyin = "chigua$i",
                initials = "cg$i",
                animated = false
            )
        }
        val index = StickerIndex(many)
        val result = index.query(listOf("吃瓜"))
        assertEquals(StickerIndex.DEFAULT_LIMIT, result.size)
    }
}
