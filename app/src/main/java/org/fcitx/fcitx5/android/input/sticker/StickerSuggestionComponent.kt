/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.core.FormattedText
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcastReceiver
import org.fcitx.fcitx5.android.input.dependency.UniqueViewComponent
import org.fcitx.fcitx5.android.input.dependency.context
import org.fcitx.fcitx5.android.input.dependency.fcitx
import org.fcitx.fcitx5.android.input.dependency.inputMethodService
import org.fcitx.fcitx5.android.input.dependency.theme
import splitties.dimensions.dp
import splitties.views.backgroundColor
import splitties.views.padding

class StickerSuggestionComponent :
    UniqueViewComponent<StickerSuggestionComponent, RecyclerView>(),
    InputBroadcastReceiver {

    private val context by manager.context()
    private val theme by manager.theme()
    private val service by manager.inputMethodService()
    private val fcitx by manager.fcitx()

    private val stickerEnabled by AppPrefs.getInstance().internal.stickerSuggestionsEnabled

    private val thumbnailLoader by lazy { StickerThumbnailLoader(context) }
    private val adapter by lazy {
        StickerAdapter(thumbnailLoader) { entry ->
            StickerSender.send(service, fcitx, entry) {
                clearSuggestions()
            }
        }
    }

    private var acceptsWebp: Boolean = false
    private var currentPreedit: String = ""
    private var currentClientPreedit: String = ""
    private var currentCandidates: List<String> = emptyList()

    override val view: RecyclerView by lazy {
        RecyclerView(context).apply {
            id = View.generateViewId()
            visibility = View.GONE
            backgroundColor =
                if (ThemeManager.prefs.keyBorder.getValue()) Color.TRANSPARENT
                else theme.barColor
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
            itemAnimator = null
            clipToPadding = false
            this.adapter = this@StickerSuggestionComponent.adapter
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) {
                    thumbnailLoader.clear()
                }
            })
        }
    }

    override fun onStartInput(info: EditorInfo, capFlags: CapabilityFlags) {
        acceptsWebp = StickerSender.acceptsWebp(info)
        currentPreedit = ""
        currentClientPreedit = ""
        currentCandidates = emptyList()
        clearSuggestions()
    }

    override fun onInputPanelUpdate(data: FcitxEvent.InputPanelEvent.Data) {
        currentPreedit = data.preedit.toString()
        refreshSuggestions()
    }

    override fun onClientPreeditUpdate(data: FormattedText) {
        currentClientPreedit = data.toString()
        refreshSuggestions()
    }

    override fun onCandidateUpdate(data: FcitxEvent.CandidateListEvent.Data) {
        currentCandidates = data.candidates
            .take(MAX_CANDIDATES_TO_MATCH)
            .map { it.text }
        refreshSuggestions()
    }

    private fun refreshSuggestions() {
        if (!stickerEnabled || !acceptsWebp) {
            clearSuggestions()
            return
        }
        val index = StickerRepository.index
        if (index.isEmpty()) {
            clearSuggestions()
            return
        }

        val queries = ArrayList<String>(currentCandidates.size + 2)
        queries.addAll(currentCandidates)
        if (currentPreedit.isNotBlank()) queries.add(currentPreedit)
        if (currentClientPreedit.isNotBlank()) queries.add(currentClientPreedit)

        val matches = index.query(queries, StickerIndex.DEFAULT_LIMIT)
        if (matches.isEmpty()) {
            clearSuggestions()
        } else {
            adapter.submit(matches)
            if (view.visibility != View.VISIBLE) {
                view.visibility = View.VISIBLE
            }
        }
    }

    private fun clearSuggestions() {
        if (view.visibility != View.GONE) {
            view.visibility = View.GONE
        }
        adapter.submit(emptyList())
    }

    private class StickerAdapter(
        private val loader: StickerThumbnailLoader,
        private val onClick: (StickerEntry) -> Unit
    ) : RecyclerView.Adapter<StickerAdapter.Holder>() {

        private var items: List<StickerEntry> = emptyList()

        fun submit(newItems: List<StickerEntry>) {
            if (items == newItems) return
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val sizePx = parent.context.dp(ITEM_SIZE_DP)
            val imageView = ImageView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(sizePx, sizePx)
                scaleType = ImageView.ScaleType.FIT_CENTER
                padding = parent.context.dp(4)
                isClickable = true
                isFocusable = true
            }
            return Holder(imageView)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            holder.imageView.contentDescription = entry.name.ifBlank { entry.pack }
            holder.imageView.setOnClickListener { onClick(entry) }
            loader.load(holder.imageView, entry)
        }

        class Holder(val imageView: ImageView) : RecyclerView.ViewHolder(imageView)
    }

    companion object {
        const val HEIGHT_DP = 56
        private const val ITEM_SIZE_DP = 52
        private const val MAX_CANDIDATES_TO_MATCH = 5
    }
}
