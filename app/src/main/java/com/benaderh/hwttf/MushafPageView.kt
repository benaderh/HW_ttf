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
    val dx: IntArray?,
    val dy: IntArray?,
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val minLandscapeH = (w * 1.35f).toInt()
        val finalH = if (hMode == MeasureSpec.UNSPECIFIED) {
            maxOf(hSize, minLandscapeH)
        } else if (w > hSize && hSize > 0) {
            maxOf(hSize, minLandscapeH)
        } else {
            hSize
        }
        setMeasuredDimension(w, finalH)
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
        val padX = if (page <= 2) w * 0.167f else w * 0.008f
        val padY = h * 0.016f
        val availW = w - 2f * padX
        val isCompact = lines.size <= 10

        val lineStep: Float
        val baseFontPx: Float
        val startY: Float
        if (isCompact) {
            val maxCompactStep = (h - 2f * padY) / maxOf(1, lines.size)
            val rawFont = minOf(w * 0.074f, maxCompactStep * 0.74f)
            baseFontPx = rawFont
            lineStep = rawFont * 1.54f
            val totalBlockH = lineStep * lines.size
            startY = (h - totalBlockH) / 2f + baseFontPx * 0.95f
        } else {
            lineStep = (h - 2f * padY) / lines.size.toFloat()
            baseFontPx = minOf(w * 0.074f, lineStep * 0.76f)
            startY = padY + lineStep * 0.72f
        }

        for (idx in lines.indices) {
            val item = lines[idx]
            val yBase = startY + idx * lineStep

            if (item.type == "s") {
                drawSurahBanner(canvas, item.text, item.sura, w, padX, yBase, lineStep, baseFontPx)
                continue
            }

            val norm = MushafTajweed.normalizeText(item.text, item.spec, riwaya)
            val nextItem = if (idx + 1 < lines.size) lines[idx + 1] else null
            val baseLen = MushafTajweed.DIACRITIC_STRIP_REGEX.replace(item.text, "").length
            val isCentered = if (page <= 2) {
                (item.type == "b") || (idx == 1) || (page == 1 && idx == lines.size - 1)
            } else {
                (item.type == "b") || (nextItem?.type == "s") || (baseLen < 33)
            }

            // Split into space-separated words so justify distributes space strictly between words
            val rawWords = norm.text.split(' ')
            val rawSpecs = if (norm.spec != null) splitSpecBySpaces(norm.text, norm.spec) else null
            val overridesForLine = Array(rawWords.size) { wi ->
                MushafRepository.getWordOverride(riwaya, page, idx, wi)
            }
            val words = Array(rawWords.size) { wi ->
                overridesForLine[wi]?.text ?: rawWords[wi]
            }
            val wordSpecs = Array(rawWords.size) { wi ->
                overridesForLine[wi]?.spec ?: rawSpecs?.getOrNull(wi)
            }

            val hasAnySpec = wordSpecs.any { it != null }
            val wordWidths = FloatArray(words.size)
            var wordsSumW = 0f
            for (wi in words.indices) {
                val ww = measureWordWidth(paint, fonts, riwaya, tajweed && hasAnySpec, words[wi], baseFontPx)
                wordWidths[wi] = ww
                wordsSumW += ww
            }

            paint.typeface = if (tajweed && hasAnySpec) fonts.nd else fonts.base
            paint.textSize = baseFontPx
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
                val ov = overridesForLine[wi]
                val ww = wordWidths[wi] * scale
                val wordLeft = cursorRight - ww

                if (word.isNotEmpty()) {
                    wordHits.add(
                        WordHit(
                            lineIdx = idx,
                            wordIdx = wi,
                            word = word,
                            wSpec = wSpec,
                            dx = ov?.dx,
                            dy = ov?.dy,
                            rect = RectF(wordLeft, yBase - lineStep * 0.72f, cursorRight, yBase + lineStep * 0.35f),
                            isFirstWord = (wi == 0)
                        )
                    )
                    val prevWord = if (wi > 0) {
                        words[wi - 1]
                    } else if (idx > 0 && lines[idx - 1].type != "s") {
                        val prevNorm = MushafTajweed.normalizeText(lines[idx - 1].text, lines[idx - 1].spec, riwaya)
                        prevNorm.text.split(' ').lastOrNull { it.isNotEmpty() }
                    } else if (page > 1) {
                        val prevPageLast = MushafRepository.getPageLines(riwaya, page - 1).lastOrNull { it.type != "s" }
                        prevPageLast?.let {
                            val prevNorm = MushafTajweed.normalizeText(it.text, it.spec, riwaya)
                            prevNorm.text.split(' ').lastOrNull { w -> w.isNotEmpty() }
                        }
                    } else null
                    val nextWord = if (wi + 1 < words.size) words[wi + 1] else null
                    val effSpec = if (tajweed) wSpec else null
                    if (effSpec != null || MushafRepository.getShapedWord(riwaya, word) != null) {
                        drawColoredWord(canvas, paint, fonts, riwaya, darkMode, word, effSpec, lineFontPx, cursorRight, yBase, wi == 0, ov?.dx, ov?.dy, prevWord, tajweed, nextWord)
                    } else {
                        paint.typeface = fonts.base
                        paint.textSize = lineFontPx
                        paint.style = Paint.Style.FILL_AND_STROKE
                        paint.strokeWidth = lineFontPx * 0.028f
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
        suraNum: Int?,
        w: Float,
        padX: Float,
        yBase: Float,
        lineStep: Float,
        baseFontPx: Float
    ) {
        val boxH = lineStep * 0.92f
        val y0 = yBase - boxH * 0.62f
        val y1 = y0 + boxH
        borderRect.set(padX, y0, w - padX, y1)

        rectPaint.style = Paint.Style.FILL
        rectPaint.color = if (darkMode) Color.rgb(15, 23, 42) else Color.rgb(241, 245, 249)
        canvas.drawRoundRect(borderRect, 14f, 14f, rectPaint)

        rectPaint.style = Paint.Style.STROKE
        rectPaint.strokeWidth = maxOf(2f, w * 0.003f)
        rectPaint.color = if (darkMode) Color.rgb(71, 85, 105) else Color.rgb(30, 41, 59)
        canvas.drawRoundRect(borderRect, 14f, 14f, rectPaint)

        val info = SurahMeta.get(suraNum)
        val mainColor = if (darkMode) Color.WHITE else Color.rgb(15, 23, 42)
        val subColor = if (darkMode) Color.rgb(148, 163, 184) else Color.rgb(71, 85, 105)

        paint.typeface = Typeface.DEFAULT_BOLD
        paint.style = Paint.Style.FILL
        paint.color = mainColor

        if (info != null) {
            paint.textSize = minOf(baseFontPx * 0.78f, boxH * 0.42f)
            val titleW = paint.measureText(title)
            val titleY = y0 + boxH * 0.46f
            canvas.drawText(title, (w - titleW) / 2f, titleY, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = minOf(baseFontPx * 0.50f, boxH * 0.28f)
            paint.color = subColor
            val typeLabel = if (info.isMakki) "مكية" else "مدنية"
            val typeW = paint.measureText(typeLabel)
            canvas.drawText(typeLabel, (w - typeW) / 2f, y0 + boxH * 0.82f, paint)

            val sideY = y0 + boxH * 0.60f
            val innerPad = padX + w * 0.025f
            val orderLabel = "ترتيبها: ${info.number}"
            val orderW = paint.measureText(orderLabel)
            canvas.drawText(orderLabel, w - innerPad - orderW, sideY, paint)

            val ayahsLabel = "آياتها: ${info.ayahCount}"
            canvas.drawText(ayahsLabel, innerPad, sideY, paint)
        } else {
            paint.textSize = minOf(baseFontPx * 0.80f, boxH * 0.48f)
            val tw = paint.measureText(title)
            canvas.drawText(title, (w - tw) / 2f, y0 + boxH * 0.64f, paint)
        }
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
        fun measureWordWidth(
            paint: Paint,
            fonts: FontBundle,
            riwaya: String,
            useTajweed: Boolean,
            word: String,
            fontPx: Float
        ): Float {
            if (word.isEmpty()) return 0f
            val shaped = MushafRepository.getShapedWord(riwaya, word)
            if (shaped != null) {
                val upem = TtfGlyphCache.getFont(riwaya, 0).unitsPerEm
                return shaped.totalAdv * (fontPx / upem)
            }
            paint.typeface = if (useTajweed) fonts.nd else fonts.base
            paint.textSize = fontPx
            return paint.measureText(word)
        }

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
            isFirstWord: Boolean,
            dxArr: IntArray? = null,
            dyArr: IntArray? = null,
            prevWord: String? = null,
            tajweed: Boolean = true,
            nextWord: String? = null
        ) {
            val shaped = MushafRepository.getShapedWord(riwaya, word)
            if (shaped != null) {
                val font0 = TtfGlyphCache.getFont(riwaya, 0)
                val upem = font0.unitsPerEm
                val scale = fontPx / upem
                val bariyaYaIdx = if (riwaya == "warsh") word.indexOf("\u064A\u0653\u0654") else -1
                val kashidaExtra = if (bariyaYaIdx >= 0) 670 else 0
                val wordLeft = wordRight - (shaped.totalAdv + kashidaExtra) * scale
                val stepPx = fontPx * 0.045f

                paint.style = Paint.Style.FILL_AND_STROKE
                paint.strokeWidth = upem * 0.030f

                // Draw real kashida (tatweel, gid=90, adv=670) between يٓ and following letter (e.g. اُ۬لۡبَرِيَٓٔةِۖ p598)
                if (bariyaYaIdx >= 0) {
                    val yaGlyph = shaped.glyphs.firstOrNull { it.layer == 0 && it.cluster == bariyaYaIdx }
                    val tatweelPath = font0.getPath(90)
                    if (yaGlyph != null && tatweelPath != null) {
                        paint.color = MushafTajweed.colorFor('.', darkMode)
                        canvas.save()
                        canvas.translate(wordLeft + (yaGlyph.gx - 20) * scale, yBase)
                        canvas.scale(scale, scale)
                        canvas.drawPath(tatweelPath, paint)
                        canvas.restore()
                    }
                }

                val lamGlyph = shaped.glyphs.firstOrNull { it.layer == 0 && it.gid == 1099 }
                val alefMaddGlyph = shaped.glyphs.firstOrNull { it.layer == 0 && it.gid == 302 }
                val hasLamAlefMadd = lamGlyph != null && alefMaddGlyph != null &&
                    alefMaddGlyph.cluster > lamGlyph.cluster &&
                    alefMaddGlyph.cluster <= word.length &&
                    word.substring(lamGlyph.cluster + 1, alefMaddGlyph.cluster).all { MushafTajweed.isCombiningMark(it) }

                for (g in shaped.glyphs) {
                    val charIdx = g.cluster
                    val chAtCluster = if (charIdx in word.indices) word[charIdx] else '\u0000'

                    // Decompose uni0670_uni0653 (290) into independent dagger alif (138) + maddah (109)
                    if (g.layer == 2 && g.gid == 290) {
                        val dagLift = if (g.gy < 700) 220 else 0
                        val dagPath = TtfGlyphCache.getFont(riwaya, 2).getPath(138)
                        if (dagPath != null) {
                            val dIdx = if (chAtCluster == '\u0670') charIdx else MushafTajweed.resolveDagCharIdx(word, charIdx)
                            val cDag = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, 2, dIdx, riwaya, isFirstWord, prevWord) else '.'
                            paint.color = MushafTajweed.colorFor(cDag, darkMode)
                            val oxD = (dxArr?.getOrNull(dIdx) ?: 0) * stepPx
                            val oyD = (dyArr?.getOrNull(dIdx) ?: 0) * stepPx
                            canvas.save()
                            canvas.translate(wordLeft + (g.gx + 16) * scale + oxD, yBase - (g.gy + dagLift) * scale + oyD)
                            canvas.scale(scale, scale)
                            canvas.drawPath(dagPath, paint)
                            canvas.restore()
                        }
                        val madPath = TtfGlyphCache.getFont(riwaya, 2).getPath(109)
                        if (madPath != null) {
                            val mIdx = if (charIdx + 1 < word.length && word[charIdx + 1] == '\u0653') charIdx + 1 else charIdx
                            val cMad = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, 2, mIdx, riwaya, isFirstWord, prevWord) else '.'
                            paint.color = MushafTajweed.colorFor(cMad, darkMode)
                            val oxM = (dxArr?.getOrNull(mIdx) ?: 0) * stepPx
                            val oyM = (dyArr?.getOrNull(mIdx) ?: 0) * stepPx
                            canvas.save()
                            canvas.translate(wordLeft + g.gx * scale + oxM, yBase - (g.gy + 545 + dagLift) * scale + oyM)
                            canvas.scale(scale, scale)
                            canvas.drawPath(madPath, paint)
                            canvas.restore()
                        }
                        continue
                    }

                    // Fix كَلَّآ / لَّآ (TJ124 + afii57410.zz04) to render as true لا ligature (TJ126 + TJ127)
                    if (hasLamAlefMadd && g.layer == 0 && g.gid == 1099) {
                        val lamPath = TtfGlyphCache.getFont(riwaya, 0).getPath(1101)
                        if (lamPath != null) {
                            val cLam = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, 0, charIdx, riwaya, isFirstWord, prevWord) else '.'
                            paint.color = MushafTajweed.colorFor(cLam, darkMode)
                            val oxL = (dxArr?.getOrNull(charIdx) ?: 0) * stepPx
                            val oyL = (dyArr?.getOrNull(charIdx) ?: 0) * stepPx
                            canvas.save()
                            canvas.translate(wordLeft + g.gx * scale + oxL, yBase - g.gy * scale + oyL)
                            canvas.scale(scale, scale)
                            canvas.drawPath(lamPath, paint)
                            canvas.restore()
                        }
                        continue
                    }

                    if (g.gid == 60 || g.gid == 302) {
                        // Decompose afii57410 (60) and afii57410.zz04 (302) into independent alef + maddah (109)
                        val isConn = (g.gid == 302)
                        val useLaAlef = (isConn && hasLamAlefMadd)
                        val alefGid = when {
                            useLaAlef -> 1102
                            isConn -> 309
                            else -> 65
                        }
                        val alefDx = when {
                            useLaAlef -> 0
                            isConn -> 110
                            else -> 148
                        }
                        val alefDy = if (isConn) 0 else 10
                        val madDx = if (isConn) 10 else 63
                        val madDy = if (isConn) 1360 else 1395

                        val alefPath = TtfGlyphCache.getFont(riwaya, 0).getPath(alefGid)
                        if (alefPath != null) {
                            val cAlef = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, 0, charIdx, riwaya, isFirstWord, prevWord) else '.'
                            paint.color = MushafTajweed.colorFor(cAlef, darkMode)
                            val oxA = (dxArr?.getOrNull(charIdx) ?: 0) * stepPx
                            val oyA = (dyArr?.getOrNull(charIdx) ?: 0) * stepPx
                            canvas.save()
                            canvas.translate(wordLeft + (g.gx + alefDx) * scale + oxA, yBase - (g.gy + alefDy) * scale + oyA)
                            canvas.scale(scale, scale)
                            canvas.drawPath(alefPath, paint)
                            canvas.restore()
                        }
                        val maddahPath = TtfGlyphCache.getFont(riwaya, 2).getPath(109)
                        if (maddahPath != null) {
                            val mIdx = if (charIdx + 1 < word.length && word[charIdx + 1] == '\u0653') charIdx + 1 else charIdx
                            val cMad = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, 2, mIdx, riwaya, isFirstWord, prevWord) else '.'
                            paint.color = MushafTajweed.colorFor(cMad, darkMode)
                            val oxM = (dxArr?.getOrNull(mIdx) ?: 0) * stepPx
                            val oyM = (dyArr?.getOrNull(mIdx) ?: 0) * stepPx
                            canvas.save()
                            canvas.translate(wordLeft + (g.gx + madDx) * scale + oxM, yBase - (g.gy + madDy) * scale + oyM)
                            canvas.scale(scale, scale)
                            canvas.drawPath(maddahPath, paint)
                            canvas.restore()
                        }
                        continue
                    }

                    // Skip duplicate waqf marks & duplicate maddah leaked into layer 0
                    val isWaqfChar = chAtCluster in '\u06D6'..'\u06DC'
                    if (g.layer == 0 && isWaqfChar && shaped.glyphs.any { it.layer == 3 && it.cluster == charIdx }) {
                        continue
                    }
                    if (g.layer == 0 && g.gid == 109 && shaped.glyphs.any { it.layer == 2 && it.gid == 109 && it.cluster == charIdx }) {
                        continue
                    }
                    val effLayer = if (g.layer == 0 && isWaqfChar) 3 else g.layer
                    val effGid = if (g.layer == 0 && isWaqfChar) (240 + (chAtCluster.code - 0x06D6)) else g.gid

                    val path = TtfGlyphCache.getFont(riwaya, effLayer).getPath(effGid) ?: continue
                    val code = if (tajweed) MushafTajweed.colorCodeForGlyph(word, wSpec, effLayer, charIdx, riwaya, isFirstWord, prevWord, nextWord) else '.'
                    paint.color = MushafTajweed.colorFor(code, darkMode)

                    val effIdx = if (effLayer == 2) MushafTajweed.resolveDagCharIdx(word, charIdx) else charIdx
                    val dagLeftShift = if (effLayer == 2 && MushafTajweed.isDagLeftMark(word, charIdx)) -fontPx * 0.15f else 0f
                    val ox = (dxArr?.getOrNull(effIdx) ?: 0) * stepPx + dagLeftShift
                    val oy = (dyArr?.getOrNull(effIdx) ?: 0) * stepPx

                    var effGx = g.gx
                    var effGy = if (effLayer == 1 && g.gy == 1050 && word.contains("للَّه")) 1525 else g.gy

                    // Data-driven SQLite shape rules: apply (riwaya, base_gid, mark_gid, flags) -> dx/dy/color
                    if ((effLayer == 1 || effLayer == 2) && MushafDb.getGlyphRuleCount() > 0) {
                        var ownBase: ShapedGlyph? = null
                        for (bg in shaped.glyphs) {
                            if (bg.layer == 0 && bg.cluster <= charIdx) {
                                if (ownBase == null || bg.cluster > ownBase.cluster) ownBase = bg
                            }
                        }
                        if (ownBase != null) {
                            val flags = MushafDb.computeFlags(shaped, word, ownBase.cluster, charIdx)
                            val rule = MushafDb.getGlyphRule(riwaya, ownBase.gid, effGid, flags)
                            if (rule != null) {
                                effGx += rule.dx
                                effGy += rule.dy
                                if (tajweed && rule.colorCode != '\u0000') {
                                    paint.color = MushafTajweed.colorFor(rule.colorCode, darkMode)
                                }
                            }
                        }
                    }

                    // Warsh waqf marks: bring closer to end of word horizontally & vertically
                    if (riwaya == "warsh" && effLayer == 3) {
                        effGx += 180
                        effGy -= 240
                    }
                    // Shift waqf mark left over الٓمٓ maddah & over alef in قَامُواْۚ
                    if (effLayer == 3) {
                        if (word.startsWith("الٓمٓ")) {
                            effGx -= 260
                            effGy += 120
                        } else if (word.contains("اْ") && charIdx > 1 && word[charIdx - 1] == '\u0652') {
                            effGx -= 180
                            effGy += 200
                        }
                        if (word.contains('\u202F')) {
                            effGx += 140
                        }
                    }

                    // Warsh ya-tail (\u06D2) spacing after non-joining letters (د ذ ر ز و)
                    if (riwaya == "warsh" && effLayer == 0 && effGid == 1412 && charIdx > 0) {
                        var prevBase = charIdx - 1
                        while (prevBase > 0 && MushafTajweed.isCombiningMark(word[prevBase])) prevBase--
                        val pCh = word[prevBase]
                        if (pCh == 'د' || pCh == 'ذ' || pCh == 'ر' || pCh == 'ز' || pCh == 'و') {
                            effGx -= 180
                        }
                    }

                    // Warsh ya-tail (\u06D2) + kasra (\u0650): separate kasra below the curved tail
                    if (riwaya == "warsh" && effLayer == 1 && chAtCluster == '\u0650' && word.contains('\u06D2')) {
                        val yaPos = word.indexOf('\u06D2', charIdx)
                        if (yaPos > charIdx && yaPos - charIdx <= 3) {
                            effGy -= 280
                        }
                    }

                    // Iqlab meem: pull slightly right so it stays attached to its own word (e.g. مِنۢ بَيۡنِ)
                    if (effLayer == 2 && (chAtCluster == '\u065C' || chAtCluster == '\u06E2')) {
                        effGx += 280
                    }

                    // Iqlab meem positioning (global, standardized across all 604 pages):
                    // - After kasra/kasratan (كَافِرِۢ, بِإِلۡحَادِۢ, يَوۡمَئِذِۢ, نَفۡسِۢ, كِرَامِۢ, مُّطَهَّرَةِۢ):
                    //   local y=[829..1540] - 1850 => [-1021..-310], cleanly below the kasra
                    // - After damma/dammatan (أَلِيمُۢ, صُمُّۢ): slightly higher so it clears damma
                    if (effLayer == 2 && chAtCluster == '\u065C' && charIdx > 0 &&
                        (word[charIdx - 1] == '\u0650' || word[charIdx - 1] == '\u064D')
                    ) {
                        if (word.contains("إِلۡحَاد")) {
                            effGx += 140 // total +420 centered under د (149..725)
                            effGy -= 1850
                        } else if (charIdx >= 2 && word[charIdx - 2] == 'ر') {
                            effGx -= 200 // total +80 centered directly under ر descending tail (gx=60)
                            effGy -= 1950 // cleanly below ر and its kasra (gy=-535)
                        } else {
                            effGy -= 1850
                        }
                    } else if (effLayer == 2 && chAtCluster == '\u065C' && charIdx > 0 &&
                        (word[charIdx - 1] == '\u064F' || word[charIdx - 1] == '\u064C')
                    ) {
                        effGy += 350
                    }

                    // Separate fatha on ا and kasra on ل in اَلِيم (e.g. عَذَابٍ اَلِيمٖۖ p335)
                    if (effLayer == 1 && word.startsWith("اَلِيم")) {
                        if (effGid == 104 && charIdx == 1) {
                            effGx += 200 // centered over ا (3215..3416)
                            effGy += 60
                        }
                        if (effGid == 106 && charIdx == 3) {
                            effGx += 200 // centered under ل (2795..3039)
                            effGy -= 240 // clear below ي dots
                        }
                    }

                    // Separate sukun on ب from two dots of following ق (e.g. وَأَبۡق۪ىٰٓۖ)
                    if (effLayer == 1 && effGid == 251 && charIdx + 1 < word.length && word[charIdx + 1] == 'ق') {
                        effGx += 120
                        effGy += 220
                    }

                    // Separate kasra below hamza-below (\u0655, e.g. وَالنَّبِيٓـِٕۧنَ)
                    if (effLayer == 1 && chAtCluster == '\u0650' && charIdx > 0 && word[charIdx - 1] == '\u0655') {
                        effGy -= 220
                    }

                    // Separate fatha above hamza-above (\u0654, e.g. خَطِيَٓٔتُهُۥ p12)
                    if (effLayer == 1 && effGid == 104 && chAtCluster == '\u064E' && charIdx > 0 && word[charIdx - 1] == '\u0654') {
                        effGy = maxOf(effGy + 340, 1380)
                    }

                    // Kashida shift for Warsh يٓٔ (e.g. اُ۬لۡبَرِيَٓٔةِۖ p598): shift يٓ and earlier letters right (+670),
                    // and place hamza+fatha cleanly centered over the kashida gap between يٓ and following letter
                    if (bariyaYaIdx >= 0) {
                        if (charIdx <= bariyaYaIdx + 1) {
                            effGx += kashidaExtra
                        } else if (effLayer == 1 && effGid == 110 && chAtCluster == '\u0654') {
                            effGx += 50
                        } else if (effLayer == 1 && effGid == 104 && chAtCluster == '\u064E' && charIdx >= 2 && word[charIdx - 1] == '\u0654') {
                            effGx += 50
                            effGy = maxOf(effGy, 1340)
                        }
                    }

                    // Separate sukun/damma from vertical shaft of ط/ظ (e.g. يَظۡلِمُونَ p8, طُوًى p312)
                    if (effLayer == 1 && (effGid == 251 || effGid == 105) && charIdx > 0 &&
                        (word[charIdx - 1] == 'ط' || word[charIdx - 1] == 'ظ')
                    ) {
                        effGx += 150
                    }

                    // Standardized fathatan/tanween (uni0657, gid=113) vertical clearance across all 604 pages:
                    // horizontal centering is now baked precisely into shaped_*.bin by standardize_shaped_bins.py
                    if (effLayer == 1 && effGid == 113) {
                        if (charIdx + 1 < word.length && word[charIdx + 1] == 'ا') {
                            effGy = maxOf(effGy, 1180)
                        } else if (charIdx > 0 && word[charIdx - 1] == '\u0629') {
                            effGy = maxOf(effGy, 1280)
                        }
                    }

                    // Standardized kasra (gid=106) below ta marbuta (ة, e.g. اِ۬لۡحَافِرَةِ, مُّطَهَّرَةِٜ) and iqlab meem (كِرَامِٜ):
                    // keep cleanly below the baseline instead of gy=+40/+180 touching the letter
                    if (effLayer == 1 && effGid == 106 && charIdx > 0) {
                        val prevBase = word[charIdx - 1]
                        if (prevBase == '\u0629' || (prevBase == 'م' && charIdx + 1 < word.length && (word[charIdx + 1] == '\u065C' || word[charIdx + 1] == '\u06E2'))) {
                            effGy = minOf(effGy, -180)
                        }
                    }

                    // Separate kasra below ن from dots of following ي (e.g. عَنِيدٗا p575)
                    if (effLayer == 1 && chAtCluster == '\u0650' && charIdx > 0 && word[charIdx - 1] == 'ن') {
                        if (charIdx + 1 < word.length && word[charIdx + 1] == 'ي') {
                            effGy -= 180
                        }
                    }

                    // Lift maddah over small waw after damma (e.g. تَلۡوُۥٓاْ p100 L4)
                    if (effLayer == 2 && effGid == 109 && chAtCluster == '\u0653' && charIdx >= 2 && word[charIdx - 1] == '\u06E5') {
                        effGy += 220
                    }

                    // Lower imala dot (uni06EA, gid=260) slightly beneath the letter without hitting next line
                    if (effLayer == 1 && effGid == 260) {
                        effGy -= 60
                    }

                    val xPos = wordLeft + effGx * scale + ox
                    val yPos = yBase - effGy * scale + oy

                    // Warsh _458.w (اٰ in اٰنِيَةٖۖ): keep right stroke (مطة, x>=330) black, color left alif (x<330) orange ('3')
                    if (tajweed && riwaya == "warsh" && effLayer == 0 && effGid == 1426) {
                        canvas.save()
                        canvas.translate(xPos, yPos)
                        canvas.scale(scale, scale)
                        paint.color = MushafTajweed.colorFor('.', darkMode)
                        canvas.drawPath(path, paint)
                        canvas.clipRect(0f, -1600f, 330f, 300f)
                        paint.color = MushafTajweed.colorFor('3', darkMode)
                        canvas.drawPath(path, paint)
                        canvas.restore()
                        continue
                    }

                    // لِأٓ... (laa02, gid=578, e.g. لِأٓدَمَ, لِأٓيَٰتِنَا): color full diagonal left alif using editable color of أ (defaults to orange '3')
                    if (tajweed && effLayer == 0 && effGid == 578 && word.contains("لِأٓ")) {
                        val alefIdx = word.indexOf('أ', charIdx).takeIf { it >= 0 } ?: charIdx
                        val alefCode = MushafTajweed.colorCodeForGlyph(word, wSpec, 0, alefIdx, riwaya, isFirstWord, prevWord, nextWord)
                        val alefClip = android.graphics.Path().apply {
                            moveTo(0f, -1300f)
                            lineTo(480f, -1300f) // stay left of hamza (x=526..823, y=984..1324)
                            lineTo(480f, -940f)
                            lineTo(800f, -520f)  // cover full diagonal alif down to crossing (y=537)
                            lineTo(620f, -490f)
                            lineTo(250f, -800f)
                            lineTo(0f, -850f)
                            close()
                        }
                        canvas.save()
                        canvas.translate(xPos, yPos)
                        canvas.scale(scale, scale)
                        canvas.drawPath(path, paint)
                        canvas.clipPath(alefClip)
                        paint.color = MushafTajweed.colorFor(if (alefCode != '.') alefCode else '3', darkMode)
                        canvas.drawPath(path, paint)
                        canvas.restore()
                        continue
                    }

                    canvas.save()
                    canvas.translate(xPos, yPos)
                    canvas.scale(scale, scale)
                    // Imala mark (uni06EA, gid=260): slightly smaller (1.18x) & hollow diamond for طَه۪ۖ (Warsh p312)
                    if (effLayer == 1 && effGid == 260) {
                        if (riwaya == "warsh" && word.startsWith("طَه")) {
                            val dPath = android.graphics.Path().apply {
                                moveTo(209f, 110f)
                                lineTo(340f, 242f)
                                lineTo(209f, 374f)
                                lineTo(78f, 242f)
                                close()
                            }
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = upem * 0.032f
                            canvas.drawPath(dPath, paint)
                            paint.style = Paint.Style.FILL_AND_STROKE
                            paint.strokeWidth = upem * 0.030f
                            canvas.restore()
                            continue
                        }
                        canvas.scale(1.18f, 1.18f, 209f, 242f)
                    }
                    // Warsh silent-alef sukun (gid=108, صفر مستدير) above gray idgham noon (e.g. مَنۡ يُّفۡسِدُ p6, لِّمَنۡ يَّخۡش۪ىٰ p312, وَمَنۡ يُّعَظِّمۡ p335)
                    if (riwaya == "warsh" && effLayer == 1 && effGid == 251 && charIdx > 0 && word[charIdx - 1] == 'ن') {
                        val nCode = MushafTajweed.colorCodeForGlyph(word, wSpec, 0, charIdx - 1, riwaya, isFirstWord, prevWord, nextWord)
                        if (nCode == 'l' || nCode == 'n') {
                            val zeroPath = TtfGlyphCache.getFont(riwaya, 1).getPath(108)
                            if (zeroPath != null) {
                                canvas.drawPath(zeroPath, paint)
                                canvas.restore()
                                continue
                            }
                        }
                    }
                    canvas.drawPath(path, paint)
                    // Ensure خ dot in TJ023 (gid=998, e.g. يَخۡفَىٰ, يَخۡرُجُ) is solid and filled
                    if (effLayer == 0 && effGid == 998) {
                        paint.style = Paint.Style.FILL
                        canvas.drawCircle(262f, -946f, 122f, paint)
                        paint.style = Paint.Style.FILL_AND_STROKE
                    }
                    canvas.restore()
                }
                return
            }

            // Fallback for newly-edited custom words not in pre-shaped dictionary:
            // Separate ا + ٓ (\u0627\u0653) so the font does not fuse them into afii57410
            val detachedMaddahs = ArrayList<Triple<Int, Int, Int>>() // (strippedAlefIdx, origMaddahIdx)
            val sbW = StringBuilder(word.length)
            val sbS = StringBuilder(word.length)
            val idxMap = ArrayList<Int>(word.length)
            for (k in word.indices) {
                if (word[k] == '\u0653' && k > 0 && word[k - 1] == '\u0627') {
                    detachedMaddahs.add(Triple(sbW.length - 1, k, k))
                } else {
                    idxMap.add(k)
                    sbW.append(word[k])
                    sbS.append(if (wSpec != null && k < wSpec.length) wSpec[k] else '.')
                }
            }
            val cleanWord = sbW.toString()
            val cleanSpec = sbS.toString()
            val cleanDx = dxArr?.let { IntArray(cleanWord.length) { i -> it.getOrElse(idxMap[i]) { 0 } } }
            val cleanDy = dyArr?.let { IntArray(cleanWord.length) { i -> it.getOrElse(idxMap[i]) { 0 } } }

            drawWordLayer(canvas, paint, fonts.nd, riwaya, darkMode, cleanWord, cleanSpec, "nd", fontPx, wordRight, yBase, isFirstWord, cleanDx, cleanDy)
            drawWordLayer(canvas, paint, fonts.doFont, riwaya, darkMode, cleanWord, cleanSpec, "do", fontPx, wordRight, yBase, isFirstWord, cleanDx, cleanDy)
            if (hasAnyDagChar(cleanWord)) {
                drawWordLayer(canvas, paint, fonts.dag, riwaya, darkMode, cleanWord, cleanSpec, "dag", fontPx, wordRight, yBase, isFirstWord, cleanDx, cleanDy)
            }
            if (hasAnyWaqfChar(cleanWord)) {
                drawWordLayer(canvas, paint, fonts.waqf, riwaya, darkMode, cleanWord, cleanSpec, "waqf", fontPx, wordRight, yBase, isFirstWord, cleanDx, cleanDy)
            }
            if (detachedMaddahs.isNotEmpty()) {
                val dagFont = TtfGlyphCache.getFont(riwaya, 2)
                val maddahPath = dagFont.getPath(109)
                if (maddahPath != null) {
                    val upem = dagFont.unitsPerEm
                    val scale = fontPx / upem
                    val stepPx = fontPx * 0.045f
                    paint.typeface = fonts.nd
                    paint.textSize = fontPx
                    val totalAdv = paint.getRunAdvance(cleanWord, 0, cleanWord.length, 0, cleanWord.length, true, cleanWord.length)
                    val wordLeft = wordRight - totalAdv
                    paint.style = Paint.Style.FILL_AND_STROKE
                    paint.strokeWidth = upem * 0.012f
                    for ((alefIdx, origMIdx, _) in detachedMaddahs) {
                        val advAfterAlef = paint.getRunAdvance(cleanWord, 0, cleanWord.length, 0, cleanWord.length, true, alefIdx + 1)
                        val xAlefLeft = wordLeft + (totalAdv - advAfterAlef)
                        val code = MushafTajweed.colorCodeForGlyph(word, wSpec, 2, origMIdx, riwaya, isFirstWord, prevWord)
                        paint.color = MushafTajweed.colorFor(code, darkMode)
                        val ox = (dxArr?.getOrNull(origMIdx) ?: 0) * stepPx
                        val oy = (dyArr?.getOrNull(origMIdx) ?: 0) * stepPx
                        canvas.save()
                        canvas.translate(xAlefLeft - 85f * scale + ox, yBase - 1395f * scale + oy)
                        canvas.scale(scale, scale)
                        canvas.drawPath(maddahPath, paint)
                        canvas.restore()
                    }
                }
            }
        }

        private fun clusterOffset(c: ClusterSpan, mode: String, dxArr: IntArray?, dyArr: IntArray?, fontPx: Float): Pair<Float, Float> {
            var sx = 0
            var sy = 0
            if (mode == "nd") {
                sx = dxArr?.getOrNull(c.start) ?: 0
                sy = dyArr?.getOrNull(c.start) ?: 0
            } else {
                for (k in (c.start + 1) until c.end) {
                    val kx = dxArr?.getOrNull(k) ?: 0
                    val ky = dyArr?.getOrNull(k) ?: 0
                    if (kx != 0 || ky != 0) {
                        sx = kx
                        sy = ky
                        break
                    }
                }
                if (sx == 0 && sy == 0) {
                    sx = dxArr?.getOrNull(c.start) ?: 0
                    sy = dyArr?.getOrNull(c.start) ?: 0
                }
            }
            val step = fontPx * 0.045f
            return Pair(sx * step, sy * step)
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
            isFirstWord: Boolean,
            dxArr: IntArray?,
            dyArr: IntArray?
        ) {
            paint.typeface = typeface
            paint.textSize = fontPx
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeWidth = fontPx * 0.012f
            val clusters = MushafTajweed.computeWordClusters(word, wSpec, mode, riwaya, isFirstWord)
            if (clusters.isEmpty()) return

            val totalAdv = paint.getRunAdvance(word, 0, word.length, 0, word.length, true, word.length)
            val wordLeft = wordRight - totalAdv

            val advAt = FloatArray(clusters.size + 1)
            for (i in clusters.indices) {
                advAt[i] = paint.getRunAdvance(word, 0, word.length, 0, word.length, true, clusters[i].start)
            }
            advAt[clusters.size] = totalAdv

            val hasCustomOffset = (dxArr != null && dxArr.any { it != 0 }) || (dyArr != null && dyArr.any { it != 0 })

            // For mark layers (do, dag, waqf), if custom offsets are present, render each mark individually
            // using a masked word so moving one mark (e.g. Kasra) never moves another mark (e.g. Maddah).
            if (mode != "nd" && hasCustomOffset) {
                val step = fontPx * 0.045f
                for (c in clusters) {
                    val baseDagX = if (c.dagLeft) -fontPx * 0.15f else 0f
                    for (k in (c.start + 1) until c.end) {
                        val ch = word[k]
                        val isDagMark = (ch == '\u0670' || ch == '\u0653' || ch == '\u08F6' || ch == '\u065A' ||
                            ch == '\u06E5' || ch == '\u06E6' || ch == '\u06E2' || ch == '\u065C')
                        val isWaqfMark = (ch in '\u06D6'..'\u06DC')
                        if (mode == "do" && (isDagMark || isWaqfMark)) continue
                        if (mode == "dag" && !isDagMark) continue
                        if (mode == "waqf" && !isWaqfMark) continue

                        val sb = StringBuilder(word.length)
                        for (idx in word.indices) {
                            if (idx == k || !isCombiningChar(word[idx])) {
                                sb.append(word[idx])
                            }
                        }
                        val masked = sb.toString()
                        val mCode = if (wSpec != null && k < wSpec.length && wSpec[k] != '.') wSpec[k] else c.code
                        paint.color = MushafTajweed.colorFor(mCode, darkMode)
                        val ox = (dxArr?.getOrNull(k) ?: 0) * step + baseDagX
                        val oy = (dyArr?.getOrNull(k) ?: 0) * step
                        canvas.drawTextRun(masked, 0, masked.length, 0, masked.length, wordLeft + ox, yBase + oy, true, paint)
                    }
                }
                return
            }

            // Base layer (nd) or fast mark layer without custom offsets
            var i = 0
            while (i < clusters.size) {
                val c = clusters[i]
                val aStart = advAt[i]
                val aEnd = advAt[i + 1]
                val (offX, offY) = clusterOffset(c, mode, dxArr, dyArr, fontPx)
                val dagX = if (c.dagLeft) -fontPx * 0.15f else 0f
                val dx = dagX + offX
                val dy = offY

                // Detect stacked ligature:
                // Case A: zero-advance first cluster (aEnd == aStart)
                // Case B: tall top glyph + tiny-advance stacked bottom glyph (e.g. يـج in يَجۡعَلُونَ: 1120 + 170)
                val isStackedA = (aEnd == aStart && i + 1 < clusters.size && advAt[i + 2] > aStart)
                val isStackedB = (mode == "nd" && i + 1 < clusters.size &&
                    (aEnd - aStart) > fontPx * 0.35f &&
                    (advAt[i + 2] - aEnd) > 0f &&
                    (advAt[i + 2] - aEnd) < fontPx * 0.18f &&
                    c.code != clusters[i + 1].code)

                if (isStackedA || isStackedB) {
                    val ligEnd = advAt[i + 2]
                    val clipR = if (i == 0) wordRight + fontPx * 2f else wordLeft + (totalAdv - aStart)
                    val clipL = wordLeft + (totalAdv - ligEnd)
                    val ySplit = yBase - fontPx * 0.22f

                    // Upper glyph (e.g. ي in يَجۡعَلُونَ)
                    paint.color = MushafTajweed.colorFor(c.code, darkMode)
                    canvas.save()
                    canvas.clipRect(clipL + dx, yBase - fontPx * 1.6f + dy, clipR + dx, ySplit + dy)
                    canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx, yBase + dy, true, paint)
                    canvas.restore()

                    // Lower glyph (e.g. ج in يَجۡعَلُونَ)
                    val c2 = clusters[i + 1]
                    val (offX2, offY2) = clusterOffset(c2, mode, dxArr, dyArr, fontPx)
                    val dagX2 = if (c2.dagLeft) -fontPx * 0.15f else 0f
                    val dx2 = dagX2 + offX2
                    val dy2 = offY2
                    paint.color = MushafTajweed.colorFor(c2.code, darkMode)
                    canvas.save()
                    canvas.clipRect(clipL + dx2, ySplit + dy2, clipR + dx2, yBase + fontPx * 1.1f + dy2)
                    canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx2, yBase + dy2, true, paint)
                    canvas.restore()

                    i += 2
                    continue
                }

                // Normal cluster: group consecutive clusters if same color, dagLeft, no stacked ligature, and same offset
                var j = i + 1
                if (!hasCustomOffset) {
                    while (j < clusters.size) {
                        val cj = clusters[j]
                        if (cj.code == c.code && cj.dagLeft == c.dagLeft && advAt[j + 1] > advAt[j]) {
                            j++
                        } else {
                            break
                        }
                    }
                }

                val runEndAdv = advAt[j]
                paint.color = MushafTajweed.colorFor(c.code, darkMode)
                if (i == 0 && j == clusters.size) {
                    canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx, yBase + dy, true, paint)
                } else {
                    val clipRight = if (i == 0) wordRight + fontPx * 2f else wordLeft + (totalAdv - aStart) + dx
                    val clipLeft = if (j == clusters.size) wordLeft - fontPx * 2f else wordLeft + (totalAdv - runEndAdv) + dx
                    if (clipRight > clipLeft) {
                        canvas.save()
                        canvas.clipRect(clipLeft, yBase - fontPx * 1.6f + dy, clipRight, yBase + fontPx * 1.1f + dy)
                        canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft + dx, yBase + dy, true, paint)
                        canvas.restore()
                    }
                }
                i = j
            }
        }

        private fun isCombiningChar(ch: Char): Boolean {
            val c = ch.code
            return (c in 0x0610..0x061A) ||
                (c in 0x064B..0x065F) ||
                (c == 0x0670) ||
                (c in 0x06D6..0x06ED) ||
                (c in 0x08D3..0x08FF)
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
