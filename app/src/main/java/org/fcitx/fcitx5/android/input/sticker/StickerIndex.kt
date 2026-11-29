/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

/**
 * In-memory sticker search index.
 *
 * Ranking priority:
 * 1. Exact Chinese match on [StickerEntry.name] or [StickerEntry.keywords]
 * 2. Prefix Chinese match on [StickerEntry.name] or [StickerEntry.keywords]
 * 3. Exact ASCII match on [StickerEntry.pinyin] or [StickerEntry.initials]
 * 4. Prefix ASCII match on [StickerEntry.pinyin] or [StickerEntry.initials] (min 2 chars)
 */
class StickerIndex(val entries: List<StickerEntry>) {

    private val exactChinese: Map<String, List<StickerEntry>>
    private val chineseTerms: List<Pair<String, StickerEntry>>
    private val exactAscii: Map<String, List<StickerEntry>>
    private val asciiTerms: List<Pair<String, StickerEntry>>

    val packCount: Int = entries.asSequence().map { it.pack }.filter { it.isNotBlank() }.toSet().size

    init {
        val exactZhMap = LinkedHashMap<String, MutableList<StickerEntry>>()
        val zhList = ArrayList<Pair<String, StickerEntry>>()
        val exactAscMap = LinkedHashMap<String, MutableList<StickerEntry>>()
        val ascList = ArrayList<Pair<String, StickerEntry>>()

        for (entry in entries) {
            val zhSet = LinkedHashSet<String>()
            val normName = entry.name.trim().lowercase()
            if (normName.isNotEmpty()) zhSet.add(normName)
            for (kw in entry.keywords) {
                val normKw = kw.trim().lowercase()
                if (normKw.isNotEmpty()) zhSet.add(normKw)
            }
            for (term in zhSet) {
                exactZhMap.getOrPut(term) { ArrayList() }.add(entry)
                zhList.add(term to entry)
            }

            val ascSet = LinkedHashSet<String>()
            val normPinyin = normalizeAscii(entry.pinyin)
            if (normPinyin.isNotEmpty()) ascSet.add(normPinyin)
            val normInitials = normalizeAscii(entry.initials)
            if (normInitials.isNotEmpty()) ascSet.add(normInitials)
            for (term in ascSet) {
                exactAscMap.getOrPut(term) { ArrayList() }.add(entry)
                ascList.add(term to entry)
            }
        }

        exactChinese = exactZhMap
        chineseTerms = zhList
        exactAscii = exactAscMap
        asciiTerms = ascList
    }

    fun isEmpty(): Boolean = entries.isEmpty()

    fun query(rawQueries: List<String>, limit: Int = DEFAULT_LIMIT): List<StickerEntry> {
        if (entries.isEmpty() || rawQueries.isEmpty() || limit <= 0) return emptyList()

        val zhQueries = ArrayList<String>()
        val asciiQueries = ArrayList<String>()
        val seenRaw = HashSet<String>()

        for (raw in rawQueries) {
            val trimmed = raw.trim().lowercase()
            if (trimmed.isEmpty() || !seenRaw.add(trimmed)) continue
            if (isAsciiQuery(trimmed)) {
                val clean = normalizeAscii(trimmed)
                if (clean.length >= MIN_ASCII_QUERY_LENGTH) {
                    asciiQueries.add(clean)
                }
            } else {
                zhQueries.add(trimmed)
            }
        }

        if (zhQueries.isEmpty() && asciiQueries.isEmpty()) return emptyList()

        val results = ArrayList<StickerEntry>(limit)
        val seenPaths = HashSet<String>(limit * 2)

        fun addEntry(entry: StickerEntry): Boolean {
            if (seenPaths.add(entry.path)) {
                results.add(entry)
                if (results.size >= limit) return true
            }
            return false
        }

        // 1. Exact Chinese match on name / keywords
        for (q in zhQueries) {
            exactChinese[q]?.forEach { if (addEntry(it)) return results }
        }

        // 2. Prefix Chinese match on name / keywords
        for (q in zhQueries) {
            for ((term, entry) in chineseTerms) {
                if (term.startsWith(q) && term != q) {
                    if (addEntry(entry)) return results
                }
            }
        }

        // 3. Exact ASCII match on pinyin / initials
        for (q in asciiQueries) {
            exactAscii[q]?.forEach { if (addEntry(it)) return results }
        }

        // 4. Prefix ASCII match on pinyin / initials
        for (q in asciiQueries) {
            for ((term, entry) in asciiTerms) {
                if (term.startsWith(q) && term != q) {
                    if (addEntry(entry)) return results
                }
            }
        }

        return results
    }

    companion object {
        const val DEFAULT_LIMIT = 12
        private const val MIN_ASCII_QUERY_LENGTH = 2
        val EMPTY = StickerIndex(emptyList())

        private fun isAsciiQuery(s: String): Boolean = s.all { it.code < 128 }

        private fun normalizeAscii(s: String): String = buildString(s.length) {
            for (ch in s) {
                if (ch in 'a'..'z' || ch in '0'..'9') {
                    append(ch)
                } else if (ch in 'A'..'Z') {
                    append(ch.lowercaseChar())
                }
            }
        }
    }
}
