/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.graphics.Typeface
import android.view.KeyEvent
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.keyboard.BackspaceKey
import org.fcitx.fcitx5.android.input.keyboard.CapsKey
import org.fcitx.fcitx5.android.input.keyboard.KeyAction
import org.fcitx.fcitx5.android.input.keyboard.KeyDef
import org.fcitx.fcitx5.android.input.keyboard.KeyDef.Appearance.Variant
import org.fcitx.fcitx5.android.input.keyboard.LanguageKey
import org.fcitx.fcitx5.android.input.keyboard.LayoutSwitchKey
import org.fcitx.fcitx5.android.input.keyboard.ReturnKey
import org.fcitx.fcitx5.android.input.keyboard.SpaceKey

/**
 * Custom keyboard layout modeled after danjing.termux.trime.yaml:
 * - Compact top utility row (0.72 weight): Tab, Left/Up/Down/Right (long-press Home/PgUp/PgDn/End), Esc, Del
 * - Letter keys: press letter, swipe-up symbol, swipe-down symbol, long-press Ctrl+<letter>
 * - Comma: press ',', swipe '/', long-press Emoji/QuickPhrase/Unicode menu
 * - Period: press '.', swipe '?', long-press '?'
 */
object TermuxKeyboardLayout {

    // Row 4 (spacebar) = 1.24 / 4.96 = exact 25% (same height as original 4-row keyboard)
    val RowWeights: List<Float> = listOf(0.72f, 1f, 1f, 1f, 1.24f)

    private fun letterKeyCode(c: String): Int {
        val ch = c.uppercase()[0]
        return KeyEvent.KEYCODE_A + (ch - 'A')
    }

    private fun ctrlAlphabetKey(
        character: String,
        swipeUp: String? = null,
        swipeDown: String? = null,
        hint: String = swipeDown ?: "",
        topHint: String = swipeUp ?: ""
    ): KeyDef {
        val behaviors = buildSet {
            add(KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(character)))
            if (swipeUp != null) {
                add(KeyDef.Behavior.SwipeUp(KeyAction.FcitxKeyAction(swipeUp)))
            }
            if (swipeDown != null) {
                add(KeyDef.Behavior.SwipeDown(KeyAction.FcitxKeyAction(swipeDown)))
            }
            add(
                KeyDef.Behavior.LongPress(
                    KeyAction.AndroidKeyAction(letterKeyCode(character), ctrl = true)
                )
            )
        }
        return KeyDef(
            KeyDef.Appearance.AltText(
                displayText = character,
                altText = hint,
                textSize = 22f,
                variant = Variant.Normal,
                topAltText = topHint
            ),
            behaviors,
            arrayOf(
                KeyDef.Popup.AltPreview(character, swipeUp ?: swipeDown ?: "")
            )
        )
    }

    private fun utilityKey(
        label: String,
        altLabel: String = "",
        keyCode: Int,
        longPressKeyCode: Int? = null,
        repeat: Boolean = false,
        percentWidth: Float = 0.14f
    ): KeyDef {
        val behaviors = buildSet {
            add(KeyDef.Behavior.Press(KeyAction.AndroidKeyAction(keyCode)))
            if (longPressKeyCode != null) {
                add(KeyDef.Behavior.LongPress(KeyAction.AndroidKeyAction(longPressKeyCode)))
            } else if (repeat) {
                add(KeyDef.Behavior.Repeat(KeyAction.AndroidKeyAction(keyCode)))
            }
        }
        return KeyDef(
            KeyDef.Appearance.AltText(
                displayText = label,
                altText = altLabel,
                textSize = 14f,
                textStyle = Typeface.BOLD,
                percentWidth = percentWidth,
                variant = Variant.Alternative
            ),
            behaviors
        )
    }

    val UtilityRow: List<KeyDef> = listOf(
        utilityKey("Tab", keyCode = KeyEvent.KEYCODE_TAB, percentWidth = 0.15f),
        utilityKey("←", "⇤", KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MOVE_HOME, percentWidth = 0.14f),
        utilityKey("↑", "⇑", KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP, percentWidth = 0.14f),
        utilityKey("↓", "⇓", KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, percentWidth = 0.14f),
        utilityKey("→", "⇥", KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MOVE_END, percentWidth = 0.14f),
        utilityKey("Esc", keyCode = KeyEvent.KEYCODE_ESCAPE, percentWidth = 0.14f),
        utilityKey("Del", keyCode = KeyEvent.KEYCODE_FORWARD_DEL, repeat = true, percentWidth = 0.15f)
    )

    private fun commaSlashKey(percentWidth: Float = 0.1f): KeyDef = KeyDef(
        KeyDef.Appearance.AltText(
            displayText = ",",
            altText = "/",
            textSize = 23f,
            percentWidth = percentWidth,
            variant = Variant.Alternative
        ),
        setOf(
            KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(",")),
            KeyDef.Behavior.LongPress(KeyAction.FcitxKeyAction("/")),
            KeyDef.Behavior.SwipeDown(KeyAction.FcitxKeyAction("/"))
        ),
        arrayOf(
            KeyDef.Popup.AltPreview(",", "/"),
            KeyDef.Popup.Menu(
                arrayOf(
                    KeyDef.Popup.Menu.Item(
                        "Emoji",
                        R.drawable.ic_baseline_tag_faces_24,
                        KeyAction.PickerSwitchAction()
                    ),
                    KeyDef.Popup.Menu.Item(
                        "Stickers",
                        R.drawable.ic_baseline_emoji_symbols_24,
                        KeyAction.StickerPickerAction
                    ),
                    KeyDef.Popup.Menu.Item(
                        "QuickPhrase",
                        R.drawable.ic_baseline_format_quote_24,
                        KeyAction.QuickPhraseAction
                    ),
                    KeyDef.Popup.Menu.Item(
                        "Unicode",
                        R.drawable.ic_logo_unicode,
                        KeyAction.UnicodeAction
                    )
                ),
                triggerOnSwipeUp = true
            )
        )
    )

    private fun periodQuestionKey(percentWidth: Float = 0.1f): KeyDef = KeyDef(
        KeyDef.Appearance.AltText(
            displayText = ".",
            altText = "?",
            textSize = 23f,
            percentWidth = percentWidth,
            variant = Variant.Alternative
        ),
        setOf(
            KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(".")),
            KeyDef.Behavior.SwipeUp(KeyAction.FcitxKeyAction("?")),
            KeyDef.Behavior.SwipeDown(KeyAction.FcitxKeyAction("?")),
            KeyDef.Behavior.LongPress(KeyAction.FcitxKeyAction("?"))
        ),
        arrayOf(
            KeyDef.Popup.AltPreview(".", "?")
        )
    )

    val Layout: List<List<KeyDef>> = listOf(
        UtilityRow,
        listOf(
            ctrlAlphabetKey("Q", swipeUp = "!", swipeDown = "1"),
            ctrlAlphabetKey("W", swipeUp = "@", swipeDown = "2"),
            ctrlAlphabetKey("E", swipeUp = "#", swipeDown = "3"),
            ctrlAlphabetKey("R", swipeUp = "$", swipeDown = "4"),
            ctrlAlphabetKey("T", swipeUp = "%", swipeDown = "5"),
            ctrlAlphabetKey("Y", swipeUp = "^", swipeDown = "6"),
            ctrlAlphabetKey("U", swipeUp = "&", swipeDown = "7"),
            ctrlAlphabetKey("I", swipeUp = "*", swipeDown = "8"),
            ctrlAlphabetKey("O", swipeUp = "(", swipeDown = "9"),
            ctrlAlphabetKey("P", swipeUp = ")", swipeDown = "0")
        ),
        listOf(
            ctrlAlphabetKey("A", swipeUp = "@"),
            ctrlAlphabetKey("S", swipeUp = "-", swipeDown = "~"),
            ctrlAlphabetKey("D", swipeUp = "_", swipeDown = "<"),
            ctrlAlphabetKey("F", swipeUp = "+", swipeDown = ">"),
            ctrlAlphabetKey("G", swipeUp = "="),
            ctrlAlphabetKey("H", swipeUp = "[", swipeDown = "{"),
            ctrlAlphabetKey("J", swipeUp = "]", swipeDown = "}"),
            ctrlAlphabetKey("K", swipeUp = ":"),
            ctrlAlphabetKey("L", swipeUp = ";")
        ),
        listOf(
            CapsKey(),
            ctrlAlphabetKey("Z", swipeUp = "`"),
            ctrlAlphabetKey("X", swipeUp = "~"),
            ctrlAlphabetKey("C", swipeUp = "<"),
            ctrlAlphabetKey("V", swipeUp = ">"),
            ctrlAlphabetKey("B", swipeUp = "\\", swipeDown = "|"),
            ctrlAlphabetKey("N", swipeUp = "\""),
            ctrlAlphabetKey("M", swipeUp = "'"),
            BackspaceKey()
        ),
        listOf(
            LayoutSwitchKey("?123", ""),
            commaSlashKey(0.1f),
            LanguageKey(),
            SpaceKey(),
            periodQuestionKey(0.1f),
            ReturnKey()
        )
    )
}
