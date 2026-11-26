package com.example.japaneseimmersion

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import java.util.Locale

class KanjiActivity : ImmersionActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page.addView(action(R.string.back) { finish() }, LinearLayout.LayoutParams(-2, -2))
        loadEdition({ forDate(intent.getStringExtra(EDITION_DATE)) }) { display(it.kanji) }
    }

    private fun display(kanji: Kanji) {
        page.addView(text(14f, R.color.muted_ink).apply {
            setText(R.string.daily_kanji)
            gravity = Gravity.CENTER
            isAccessibilityHeading = true
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
        page.addView(text(98f).apply {
            text = kanji.character
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(2)
            bottomMargin = dp(34)
        })

        kanji.examples.forEach { example ->
            page.addView(text(23f).apply { text = getString(R.string.kanji_example, example.word, example.reading) },
                LinearLayout.LayoutParams(-1, -2))
            page.addView(text(16f, R.color.muted_ink, Locale.ENGLISH).apply { text = example.meaning },
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
        }
    }

    companion object {
        internal const val EDITION_DATE = "edition_date"
    }
}
