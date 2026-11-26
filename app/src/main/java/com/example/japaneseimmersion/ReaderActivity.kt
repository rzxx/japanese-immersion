package com.example.japaneseimmersion

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ClickableSpan
import android.text.style.UnderlineSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import java.util.Locale

class ReaderActivity : ImmersionActivity() {
    private var popup: View? = null
    private var popupToDismiss: View? = null
    private var highlightedText: Spannable? = null
    private val highlights = mutableListOf<CharacterStyle>()
    private var choice: ConnectionChoice? = null
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closePopup()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, backCallback)
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val heading = text(14f, R.color.muted_ink).apply {
            setText(R.string.daily_reading)
            isAccessibilityHeading = true
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(header)

        val loading = ProgressBar(this).apply { isIndeterminate = true }
        page.addView(loading, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(36)
        })
        loadEdition({ today() }) { edition ->
            page.removeView(loading)
            header.addView(action(R.string.daily_kanji) {
                closePopup()
                startActivity(Intent(this, KanjiActivity::class.java)
                    .putExtra(KanjiActivity.EDITION_DATE, edition.date.toString()))
            })
            edition.sentences.forEachIndexed { index, sentence -> addSentence(sentence, index == 0) }
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> closePopup() }
    }

    private fun addSentence(sentence: Sentence, first: Boolean) {
        val ranges = mutableListOf<IntRange>()
        val sentenceText = buildString {
            for (part in sentence.parts) {
                val start = length
                append(part.text)
                ranges.add(start until length)
            }
        }
        val view = text(21f).apply {
            setLineSpacing(dp(8).toFloat(), 1f)
            highlightColor = getColor(android.R.color.transparent)
        }
        val passage = Passage(view, sentence, ranges)
        view.movementMethod = PassageMovement(view) { showSentence(passage) }
        view.isLongClickable = false
        view.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                    AccessibilityNodeInfo.ACTION_LONG_CLICK, getString(R.string.translation)))
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                if (action != AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                    return super.performAccessibilityAction(host, action, args)
                }
                showSentence(passage)
                return true
            }
        }
        val spannable = SpannableString(sentenceText)
        sentence.parts.forEachIndexed { index, part ->
            if (part.lookup != null) {
                val span = object : ClickableSpan() {
                    override fun onClick(widget: View) = tapWord(passage, index)
                    override fun updateDrawState(ds: TextPaint) = Unit
                }
                spannable.setSpan(span, ranges[index].first, ranges[index].last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        view.setText(spannable, TextView.BufferType.SPANNABLE)
        page.addView(view, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = if (first) resources.getDimensionPixelSize(R.dimen.reader_start) else dp(14)
        })
    }

    private fun tapWord(passage: Passage, index: Int) {
        val pending = choice
        if (pending != null && pending.passage === passage && index != pending.anchor) {
            val selected = pending.connections.filter { index in it.entries }
            if (selected.isNotEmpty()) {
                showConnection(passage, pending.anchor, selected)
                return
            }
        }

        val part = passage.sentence.parts[index]
        val lookup = checkNotNull(part.lookup)
        val connections = passage.sentence.connections.filter { index in it.entries }
        val button = if (connections.isNotEmpty()) {
            action(R.string.connection_symbol) { chooseConnection(passage, index, connections) }.apply {
                textSize = 21f
                contentDescription = getString(R.string.connections)
            }
        } else null
        val heading = if (lookup.reading.isEmpty()) part.text
            else getString(R.string.kanji_example, part.text, lookup.reading)

        closePopup()
        mark(passage, mapOf(index to R.color.selection), index)
        showCard(passage, index, heading, lookup.meaning, button)
    }

    private fun chooseConnection(passage: Passage, index: Int, connections: List<Connection>) {
        if (connections.size == 1) {
            showConnection(passage, index, connections)
            return
        }
        val partners = connections.flatMap { it.entries }.distinct().filter { it != index }.sorted()
        val colors = partners.mapIndexed { position, part -> part to connectionColor(position) }.toMap()
        val buttons = LinearLayout(this)
        for ((part, color) in colors) {
            val word = passage.sentence.parts[part].text
            val button = action(word) { tapWord(passage, part) }.apply {
                textSize = 16f
                setTextColor(getColor(R.color.ink))
                setBackgroundColor(getColor(color))
            }
            buttons.addView(button, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        val choices = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(buttons)
        }

        closePopup()
        choice = ConnectionChoice(passage, index, connections)
        mark(passage, colors + (index to R.color.selection), index)
        showCard(passage, index, getString(R.string.connection_symbol), choices = choices)
    }

    private fun showConnection(passage: Passage, anchor: Int, connections: List<Connection>) {
        val roleColors = mutableMapOf(anchor to R.color.selection)
        val colors = mutableMapOf<Int, Int>()
        val clue = SpannableStringBuilder()
        connections.forEachIndexed { index, connection ->
            if (index > 0) clue.append("\n\n")
            for (fragment in connection.clue) {
                val start = clue.length
                clue.append(fragment.text)
                val entry = fragment.entry ?: continue
                val color = roleColors.getOrPut(entry) { connectionColor(roleColors.size - 1) }
                fragment.parts.forEach { colors[it] = color }
                clue.setSpan(BackgroundColorSpan(getColor(color)), start, clue.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (entry == anchor) clue.setSpan(UnderlineSpan(), start, clue.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        closePopup()
        mark(passage, colors + (anchor to R.color.selection), anchor)
        showCard(passage, anchor, getString(R.string.connections), clue)
    }

    private fun showSentence(passage: Passage, reveal: Boolean = false) {
        val button = if (reveal) null else action(R.string.reveal_translation) { showSentence(passage, reveal = true) }
        val heading = getString(if (reveal) R.string.translation else R.string.sentence)
        closePopup()
        mark(passage, passage.ranges.indices.associateWith { R.color.selection })
        showCard(passage, 0, heading, if (reveal) passage.sentence.translation else "", button)
    }

    private fun mark(passage: Passage, colors: Map<Int, Int>, selected: Int? = null) {
        val words = passage.view.text as Spannable
        highlightedText = words
        for ((index, color) in colors) {
            val range = passage.ranges[index]
            val background = BackgroundColorSpan(getColor(color))
            words.setSpan(background, range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            highlights.add(background)
            if (index == selected) {
                val underline = UnderlineSpan()
                words.setSpan(underline, range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                highlights.add(underline)
            }
        }
    }

    private fun showCard(
        passage: Passage,
        anchor: Int,
        heading: String,
        detail: CharSequence = "",
        button: View? = null,
        choices: View? = null,
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(9), dp(10), dp(14))
        }
        val title = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
        }
        title.addView(text(17f).apply { text = heading }, LinearLayout.LayoutParams(0, -2, 1f))
        button?.let(title::addView)
        card.addView(title)
        if (detail.isNotEmpty()) {
            card.addView(text(16f, R.color.ink, Locale.ENGLISH).apply {
                text = detail
                setLineSpacing(dp(3).toFloat(), 1f)
                setPadding(0, 0, dp(6), 0)
            })
        }
        choices?.let(card::addView)

        val floating = ScrollView(this).apply {
            background = GradientDrawable().apply {
                setColor(getColor(R.color.popup_surface))
                setStroke(dp(1), getColor(R.color.popup_border))
                cornerRadius = dp(15).toFloat()
            }
            elevation = dp(5).toFloat()
            isClickable = true
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        placePopup(floating, passage.view, passage.ranges[anchor].first)
        popup = floating
        backCallback.isEnabled = true
    }

    private fun placePopup(card: View, passage: TextView, offset: Int) {
        val padding = dp(12)
        val availableWidth = root.width - root.paddingLeft - root.paddingRight
        val availableHeight = root.height - root.paddingTop - root.paddingBottom
        val width = minOf(dp(320), availableWidth - 2 * padding)
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(availableHeight - 2 * padding, View.MeasureSpec.AT_MOST))
        val height = card.measuredHeight

        val position = IntArray(2).also(passage::getLocationInWindow)
        val origin = IntArray(2).also(root::getLocationInWindow)
        val layout = passage.layout
        val top = position[1] - origin[1] - root.paddingTop
        val below = top + passage.height + dp(8)
        val above = top - height - dp(8)
        val lastSentence = page.getChildAt(page.childCount - 1)
        val lastPosition = IntArray(2).also(lastSentence::getLocationInWindow)
        val afterPassage = lastPosition[1] - origin[1] - root.paddingTop + lastSentence.height + dp(8)
        val lastAvailableTop = availableHeight - padding - height
        val y = when {
            afterPassage <= lastAvailableTop -> afterPassage
            below <= lastAvailableTop || above < padding -> below
            else -> above
        }
        val x = position[0] - origin[0] - root.paddingLeft + layout.getPrimaryHorizontal(offset).toInt()
        root.addView(card, FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.START).apply {
            marginStart = x.coerceIn(padding, availableWidth - width - padding)
            topMargin = y.coerceIn(padding, availableHeight - height - padding)
        })
    }

    private fun closePopup() {
        popup?.let(root::removeView)
        popup = null
        highlightedText?.let { text -> highlights.forEach(text::removeSpan) }
        highlights.clear()
        highlightedText = null
        choice = null
        backCallback.isEnabled = false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val currentPopup = popup
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            popupToDismiss = currentPopup?.takeIf {
                val position = IntArray(2).also(it::getLocationOnScreen)
                val x = event.rawX - position[0]
                val y = event.rawY - position[1]
                x < 0 || x >= it.width || y < 0 || y >= it.height
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (event.actionMasked == MotionEvent.ACTION_UP && popupToDismiss != null && popup === popupToDismiss) {
                closePopup()
            }
            popupToDismiss = null
        }
        return handled
    }

    override fun onDestroy() {
        closePopup()
        super.onDestroy()
    }

    private data class Passage(val view: TextView, val sentence: Sentence, val ranges: List<IntRange>)
    private data class ConnectionChoice(val passage: Passage, val anchor: Int, val connections: List<Connection>)
}

private val connectionColors = listOf(R.color.connection_gold, R.color.connection_blue,
    R.color.connection_purple, R.color.connection_rose)

private fun connectionColor(index: Int): Int = connectionColors[index % connectionColors.size]

private class PassageMovement(view: TextView, holdSentence: () -> Unit) : LinkMovementMethod() {
    private val gestures = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent): Boolean = characterAt(view, event) != null

        override fun onSingleTapUp(event: MotionEvent): Boolean {
            val offset = characterAt(view, event) ?: return false
            val words = view.text as Spannable
            val link = words.getSpans(offset, offset + 1, ClickableSpan::class.java).firstOrNull() ?: return false
            link.onClick(view)
            return true
        }

        override fun onLongPress(event: MotionEvent) {
            if (characterAt(view, event) != null) holdSentence()
        }
    }).apply { setOnDoubleTapListener(null) }

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean =
        gestures.onTouchEvent(event)

    private fun characterAt(widget: TextView, event: MotionEvent): Int? {

        val layout = widget.layout ?: return null
        val x = event.x - widget.totalPaddingLeft + widget.scrollX
        val y = (event.y - widget.totalPaddingTop + widget.scrollY).toInt()
        if (y !in 0 until layout.height) return null
        val line = layout.getLineForVertical(y)
        if (x < layout.getLineLeft(line) || x >= layout.getLineRight(line)) return null

        // Android gives the nearest caret. Select the character whose bounds contain the tap.
        val caret = layout.getOffsetForHorizontal(line, x)
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line)
        return if (caret == end || (caret > start && x < layout.getPrimaryHorizontal(caret))) {
            Character.offsetByCodePoints(widget.text, caret, -1)
        } else {
            caret
        }
    }
}
