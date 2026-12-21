package com.benaderh.hwttf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View

data class WordHit(
    val lineIdx: Int,
    val wordIdx: Int,
    val word: String,
    val wSpec: String?,
    val rect: RectF,
    val isFirstWord: Boolean
)

class MushafPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onWordLongClick: ((WordHit) -> Unit)? = null

    var page: Int = 1
        set(value) {
            field = value
            invalidate()
        }

    var riwaya: String = "warsh"
        set(value) {
            field = value
            invalidate()
        }

    var tajweed: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var darkMode: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val rectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderRect = RectF()
    private val wordHits = ArrayList<WordHit>()

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            performClick()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val pad = 12f
            val hit = wordHits.firstOrNull {
                e.x >= it.rect.left - pad && e.x <= it.rect.right + pad &&
                    e.y >= it.rect.top - pad && e.y <= it.rect.bottom + pad
            }
            if (hit != null) {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                onWordLongClick?.invoke(hit)
            }
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return gestureDetector.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        wordHits.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val bgColor = if (darkMode) Color.BLACK else Color.rgb(255, 253, 248)
        canvas.drawColor(bgColor)

        val lines = MushafRepository.getPageLines(riwaya, page)
        if (lines.isEmpty()) return

        val fonts = MushafRepository.getFonts(riwaya)
        val padX = w * 0.022f
        val padY = h * 0.020f
        val availW = w - 2f * padX
        val baseFontPx = w * 0.0585f
        val isCompact = lines.size <= 10

        val lineStep: Float
        val startY: Float
        if (isCompact) {
            lineStep = baseFontPx * 1.58f
            val totalBlockH = lineStep * lines.size
            startY = (h - totalBlockH) / 2f + baseFontPx * 0.95f
        } else {
            lineStep = (h - 2f * padY) / lines.size.toFloat()
            startY = padY + lineStep * 0.72f
        }

        for (idx in lines.indices) {
            val item = lines[idx]
            val yBase = startY + idx * lineStep

            if (item.type == "s") {
                drawSurahBanner(canvas, item.text, fonts.base, w, padX, yBase, lineStep, baseFontPx)
                continue
            }

            val norm = MushafTajweed.normalizeText(item.text, item.spec, riwaya)
            val nextItem = if (idx + 1 < lines.size) lines[idx + 1] else null
            val baseLen = MushafTajweed.DIACRITIC_STRIP_REGEX.replace(item.text, "").length
            val isCentered = (item.type == "b") || (page <= 2) || (nextItem?.type == "s") || (baseLen < 33)

            // Split into space-separated words so justify distributes space strictly between words
            val rawWords = norm.text.split(' ')
            val rawSpecs = if (norm.spec != null) splitSpecBySpaces(norm.text, norm.spec) else null
            val words = Array(rawWords.size) { wi ->
                MushafRepository.getWordOverride(riwaya, page, idx, wi)?.text ?: rawWords[wi]
            }
            val wordSpecs = Array(rawWords.size) { wi ->
                MushafRepository.getWordOverride(riwaya, page, idx, wi)?.spec ?: rawSpecs?.getOrNull(wi)
            }

            val hasAnySpec = wordSpecs.any { it != null }
            val measureTypeface = if (tajweed && hasAnySpec) fonts.nd else fonts.base
            paint.typeface = measureTypeface
            paint.textSize = baseFontPx

            val wordWidths = FloatArray(words.size)
            var wordsSumW = 0f
            for (wi in words.indices) {
                val ww = if (words[wi].isEmpty()) 0f else paint.measureText(words[wi])
                wordWidths[wi] = ww
                wordsSumW += ww
            }

            val naturalSpaceW = paint.measureText(" ")
            val spaceCount = maxOf(0, words.size - 1)
            val naturalTotalW = wordsSumW + spaceCount * naturalSpaceW

            var lineFontPx = baseFontPx
            var scale = 1f
            if (naturalTotalW > availW && naturalTotalW > 0f) {
                scale = availW / naturalTotalW
                lineFontPx *= scale
            }

            val scaledWordsW = wordsSumW * scale
            val spaceAdvance = if (isCentered || spaceCount == 0) {
                naturalSpaceW * scale
            } else {
                maxOf(naturalSpaceW * scale * 0.7f, (availW - scaledWordsW) / spaceCount)
            }

            val totalLineW = scaledWordsW + spaceCount * spaceAdvance
            var cursorRight = if (isCentered) (w + totalLineW) / 2f else (w - padX)

            for (wi in words.indices) {
                val word = words[wi]
                val wSpec = wordSpecs[wi]
                val ww = wordWidths[wi] * scale
                val wordLeft = cursorRight - ww

                if (word.isNotEmpty()) {
                    wordHits.add(
                        WordHit(
                            lineIdx = idx,
                            wordIdx = wi,
                            word = word,
                            wSpec = wSpec,
                            rect = RectF(wordLeft, yBase - lineStep * 0.72f, cursorRight, yBase + lineStep * 0.35f),
                            isFirstWord = (wi == 0)
                        )
                    )
                    if (tajweed && wSpec != null) {
                        drawColoredWord(canvas, paint, fonts, riwaya, darkMode, word, wSpec, lineFontPx, cursorRight, yBase, wi == 0)
                    } else {
                        paint.typeface = fonts.base
                        paint.textSize = lineFontPx
                        paint.style = Paint.Style.FILL_AND_STROKE
                        paint.strokeWidth = lineFontPx * 0.012f
                        paint.color = MushafTajweed.colorFor('.', darkMode)
                        canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft, yBase, true, paint)
                    }
                }
                cursorRight -= (ww + spaceAdvance)
            }
        }
    }

    private fun drawSurahBanner(
        canvas: Canvas,
        title: String,
        typeface: Typeface,
        w: Float,
        padX: Float,
        yBase: Float,
        lineStep: Float,
        baseFontPx: Float
    ) {
        val boxH = lineStep * 0.80f
        val y0 = yBase - boxH * 0.68f
        val y1 = y0 + boxH
        borderRect.set(padX, y0, w - padX, y1)

        rectPaint.style = Paint.Style.FILL
        rectPaint.color = if (darkMode) Color.rgb(15, 23, 42) else Color.rgb(241, 245, 249)
        canvas.drawRoundRect(borderRect, 14f, 14f, rectPaint)

        rectPaint.style = Paint.Style.STROKE
        rectPaint.strokeWidth = maxOf(2f, w * 0.003f)
        rectPaint.color = if (darkMode) Color.rgb(71, 85, 105) else Color.rgb(30, 41, 59)
        canvas.drawRoundRect(borderRect, 14f, 14f, rectPaint)

        paint.typeface = typeface
        paint.textSize = baseFontPx * 0.96f
        paint.color = if (darkMode) Color.WHITE else Color.rgb(15, 23, 42)
        val tw = paint.measureText(title)
        val xLeft = (w - tw) / 2f
        canvas.drawTextRun(title, 0, title.length, 0, title.length, xLeft, yBase, true, paint)
    }

    private fun splitSpecBySpaces(text: String, spec: String): List<String> {
        val list = ArrayList<String>()
        var start = 0
        for (i in text.indices) {
            if (text[i] == ' ') {
                list.add(if (start < spec.length) spec.substring(start, minOf(i, spec.length)) else "")
                start = i + 1
            }
        }
        list.add(if (start < spec.length) spec.substring(start, minOf(text.length, spec.length)) else "")
        return list
    }

    companion object {
        fun drawColoredWord(
            canvas: Canvas,
            paint: Paint,
            fonts: FontBundle,
            riwaya: String,
            darkMode: Boolean,
            word: String,
            wSpec: String?,
            fontPx: Float,
            wordRight: Float,
            yBase: Float,
            isFirstWord: Boolean
        ) {
            drawWordLayer(canvas, paint, fonts.nd, riwaya, darkMode, word, wSpec, "nd", fontPx, wordRight, yBase, isFirstWord)
            drawWordLayer(canvas, paint, fonts.doFont, riwaya, darkMode, word, wSpec, "do", fontPx, wordRight, yBase, isFirstWord)
            if (hasAnyDagChar(word)) {
                drawWordLayer(canvas, paint, fonts.dag, riwaya, darkMode, word, wSpec, "dag", fontPx, wordRight, yBase, isFirstWord)
            }
            if (hasAnyWaqfChar(word)) {
                drawWordLayer(canvas, paint, fonts.waqf, riwaya, darkMode, word, wSpec, "waqf", fontPx, wordRight, yBase, isFirstWord)
            }
        }

        private fun drawWordLayer(
            canvas: Canvas,
            paint: Paint,
            typeface: Typeface,
            riwaya: String,
            darkMode: Boolean,
            word: String,
            wSpec: String?,
            mode: String,
            fontPx: Float,
            wordRight: Float,
            yBase: Float,
            isFirstWord: Boolean
        ) {
            paint.typeface = typeface
            paint.textSize = fontPx
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeWidth = fontPx * 0.012f
            val clusters = MushafTajweed.computeWordClusters(word, wSpec, mode, riwaya, isFirstWord)
            if (clusters.isEmpty()) return

            val totalAdv = paint.getRunAdvance(word, 0, word.length, 0, word.length, true, word.length)
            val wordLeft = wordRight - totalAdv

            // Group consecutive clusters with identical color & dagLeft
            var runStart = clusters[0].start
            var runEnd = clusters[0].end
            var runCode = clusters[0].code
            var runDagLeft = clusters[0].dagLeft

            fun flushRun() {
                paint.color = MushafTajweed.colorFor(runCode, darkMode)
                val dx = if (runDagLeft) -fontPx * 0.15f else 0f
                if (runStart == 0 && runEnd == word.length) {
                    canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx, yBase, true, paint)
                    return
                }
                val advStart = paint.getRunAdvance(word, 0, word.length, 0, word.length, true, runStart)
                val advEnd = paint.getRunAdvance(word, 0, word.length, 0, word.length, true, runEnd)
                val clipRight = if (runStart == 0) wordRight + fontPx * 2f else wordLeft + (totalAdv - advStart) + dx
                val clipLeft = if (runEnd == word.length) wordLeft - fontPx * 2f else wordLeft + (totalAdv - advEnd) + dx
                if (clipRight <= clipLeft) return
                canvas.save()
                canvas.clipRect(clipLeft, yBase - fontPx * 1.6f, clipRight, yBase + fontPx * 1.1f)
                canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx, yBase, true, paint)
                canvas.restore()
            }

            for (i in 1 until clusters.size) {
                val c = clusters[i]
                if (c.code == runCode && c.dagLeft == runDagLeft) {
                    runEnd = c.end
                } else {
                    flushRun()
                    runStart = c.start
                    runEnd = c.end
                    runCode = c.code
                    runDagLeft = c.dagLeft
                }
            }
            flushRun()
        }

        private fun hasAnyDagChar(s: String): Boolean {
            for (ch in s) {
                if (ch == '\u0670' || ch == '\u0653' || ch == '\u08F6' || ch == '\u065A' ||
                    ch == '\u06E5' || ch == '\u06E6' || ch == '\u06E2' || ch == '\u065C'
                ) return true
            }
            return false
        }

        private fun hasAnyWaqfChar(s: String): Boolean {
            for (ch in s) {
                if (ch in '\u06D6'..'\u06DC') return true
            }
            return false
        }
    }
}
