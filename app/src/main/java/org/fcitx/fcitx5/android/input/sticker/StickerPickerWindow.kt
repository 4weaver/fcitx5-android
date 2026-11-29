/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.dependency.fcitx
import org.fcitx.fcitx5.android.input.dependency.inputMethodService
import org.fcitx.fcitx5.android.input.dependency.theme
import org.fcitx.fcitx5.android.input.wm.InputWindow
import org.fcitx.fcitx5.android.utils.borderlessRippleDrawable
import org.fcitx.fcitx5.android.utils.toast
import splitties.dimensions.dp
import splitties.views.dsl.core.add
import splitties.views.dsl.core.frameLayout
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.wrapContent
import splitties.views.gravityCenter
import splitties.views.horizontalPadding
import splitties.views.padding

class StickerPickerWindow : InputWindow.ExtendedInputWindow<StickerPickerWindow>() {

    private val theme by manager.theme()
    private val service by manager.inputMethodService()
    private val fcitx by manager.fcitx()

    private val thumbnailLoader by lazy { StickerThumbnailLoader(context) }

    private var packs: List<Pair<String, List<StickerEntry>>> = emptyList()
    private var selectedPackIndex: Int = 0

    private lateinit var gridView: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var tabsView: RecyclerView

    private val gridAdapter by lazy {
        StickerGridAdapter(thumbnailLoader, theme.keyTextColor) { entry ->
            if (!StickerSender.acceptsWebp(service.currentInputEditorInfo)) {
                context.toast(R.string.sticker_app_unsupported)
                return@StickerGridAdapter
            }
            StickerSender.send(service, fcitx, entry)
        }
    }

    private val tabAdapter by lazy {
        PackTabAdapter(
            activeColor = theme.keyTextColor,
            inactiveColor = theme.altKeyTextColor,
            rippleColor = theme.keyPressHighlightColor
        ) { index ->
            selectPack(index)
        }
    }

    override val title: String
        get() = context.getString(R.string.stickers)

    override val showTitle: Boolean
        get() = false

    override fun onCreateView(): View {
        gridView = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, GRID_SPAN_COUNT)
            itemAnimator = null
            clipToPadding = false
            padding = dp(6)
            adapter = gridAdapter
        }

        emptyView = TextView(context).apply {
            text = context.getString(R.string.sticker_picker_empty)
            setTextColor(theme.altKeyTextColor)
            textSize = 14f
            gravity = Gravity.CENTER
            padding = dp(16)
            visibility = View.GONE
        }

        return context.frameLayout {
            add(gridView, lParams(matchParent, matchParent))
            add(emptyView, lParams(wrapContent, wrapContent, gravityCenter))
        }
    }

    override fun onCreateBarExtension(): View {
        tabsView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
            itemAnimator = null
            clipToPadding = false
            adapter = tabAdapter
        }
        return tabsView
    }

    override fun onAttached() {
        loadPacks()
    }

    override fun onDetached() {
        thumbnailLoader.clear()
    }

    private fun loadPacks() {
        val grouped = LinkedHashMap<String, MutableList<StickerEntry>>()
        for (entry in StickerRepository.index.entries) {
            val packName = entry.pack.ifBlank { "Default" }
            grouped.getOrPut(packName) { ArrayList() }.add(entry)
        }
        packs = grouped.entries.map { it.key to it.value }

        if (packs.isEmpty()) {
            gridView.visibility = View.GONE
            emptyView.visibility = View.VISIBLE
            tabAdapter.submit(emptyList(), -1)
            return
        }

        gridView.visibility = View.VISIBLE
        emptyView.visibility = View.GONE

        val restoredIdx = lastSelectedPack?.let { saved ->
            packs.indexOfFirst { it.first == saved }
        } ?: -1
        selectPack(if (restoredIdx >= 0) restoredIdx else 0)
    }

    private fun selectPack(index: Int) {
        if (index !in packs.indices) return
        selectedPackIndex = index
        val (packName, entries) = packs[index]
        lastSelectedPack = packName
        tabAdapter.submit(packs.map { it.first }, selectedPackIndex)
        gridAdapter.submit(entries)
        gridView.scrollToPosition(0)
    }

    private class PackTabAdapter(
        private val activeColor: Int,
        private val inactiveColor: Int,
        private val rippleColor: Int,
        private val onSelect: (Int) -> Unit
    ) : RecyclerView.Adapter<PackTabAdapter.Holder>() {

        private var names: List<String> = emptyList()
        private var selectedIndex: Int = -1

        fun submit(newNames: List<String>, newSelected: Int) {
            names = newNames
            selectedIndex = newSelected
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = names.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val tv = TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                gravity = Gravity.CENTER
                horizontalPadding = parent.context.dp(10)
                textSize = 13f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                background = borderlessRippleDrawable(rippleColor, parent.context.dp(16))
                isClickable = true
                isFocusable = true
            }
            return Holder(tv)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val selected = position == selectedIndex
            holder.textView.text = names[position]
            holder.textView.setTextColor(if (selected) activeColor else inactiveColor)
            holder.textView.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            holder.textView.setOnClickListener { onSelect(position) }
        }

        class Holder(val textView: TextView) : RecyclerView.ViewHolder(textView)
    }

    private class StickerGridAdapter(
        private val loader: StickerThumbnailLoader,
        private val labelColor: Int,
        private val onClick: (StickerEntry) -> Unit
    ) : RecyclerView.Adapter<StickerGridAdapter.Holder>() {

        private var items: List<StickerEntry> = emptyList()

        fun submit(newItems: List<StickerEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val imageSize = ctx.dp(THUMB_SIZE_DP)
            val imageView = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(imageSize, imageSize).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val labelView = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                gravity = Gravity.CENTER_HORIZONTAL
                textSize = 10f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(labelColor)
            }
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                padding = ctx.dp(4)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                isClickable = true
                isFocusable = true
                addView(imageView)
                addView(labelView)
            }
            return Holder(container, imageView, labelView)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            holder.labelView.text = entry.name
            holder.container.contentDescription = entry.name.ifBlank { entry.pack }
            holder.container.setOnClickListener { onClick(entry) }
            loader.load(holder.imageView, entry)
        }

        class Holder(
            val container: LinearLayout,
            val imageView: ImageView,
            val labelView: TextView
        ) : RecyclerView.ViewHolder(container)
    }

    companion object {
        private const val GRID_SPAN_COUNT = 5
        private const val THUMB_SIZE_DP = 56
        private var lastSelectedPack: String? = null
    }
}
