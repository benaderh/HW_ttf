package com.benaderh.hwttf

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class LineCompareView(context: Context) : View(context) {
    var riwaya: String = "warsh"
    var page: Int = 1
    var lineIdx: Int = 0
    var tajweed: Boolean = true
    var darkMode: Boolean = false
    var selectedWordIdx: Int = 0
    var onWordTap: ((WordHit) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val hlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(16, 185, 129)
    }
    private val hits = ArrayList<WordHit>()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val pad = 8f
            val hit = hits.firstOrNull {
                event.x >= it.rect.left - pad && event.x <= it.rect.right + pad &&
                    event.y >= it.rect.top - pad && event.y <= it.rect.bottom + pad
            }
            if (hit != null) {
                selectedWordIdx = hit.wordIdx
                invalidate()
                onWordTap?.invoke(hit)
                return true
            }
        }
        return true
    }

    fun getSelectedHit(): WordHit? = hits.firstOrNull { it.wordIdx == selectedWordIdx } ?: hits.firstOrNull()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hits.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(if (darkMode) Color.rgb(12, 12, 16) else Color.rgb(255, 253, 248))

        val lines = MushafRepository.getPageLines(riwaya, page)
        val item = lines.getOrNull(lineIdx) ?: return
        val fonts = MushafRepository.getFonts(riwaya)

        val norm = MushafTajweed.normalizeText(item.text, item.spec, riwaya)
        val rawWords = norm.text.split(' ')
        val rawSpecs = if (norm.spec != null) splitSpec(norm.text, norm.spec) else null
        val overrides = Array(rawWords.size) { wi -> MushafRepository.getWordOverride(riwaya, page, lineIdx, wi) }
        val words = Array(rawWords.size) { wi -> overrides[wi]?.text ?: rawWords[wi] }
        val wordSpecs = Array(rawWords.size) { wi -> overrides[wi]?.spec ?: rawSpecs?.getOrNull(wi) }

        val padX = w * 0.025f
        val availW = w - 2f * padX
        var fontPx = minOf(w * 0.072f, h * 0.42f)
        val hasAnySpec = wordSpecs.any { it != null }

        val wordWidths = FloatArray(words.size)
        var wordsSumW = 0f
        for (wi in words.indices) {
            val ww = MushafPageView.measureWordWidth(paint, fonts, riwaya, tajweed && hasAnySpec, words[wi], fontPx)
            wordWidths[wi] = ww
            wordsSumW += ww
        }

        paint.typeface = if (tajweed && hasAnySpec) fonts.nd else fonts.base
        paint.textSize = fontPx
        val naturalSpaceW = paint.measureText(" ")
        val spaceCount = maxOf(0, words.size - 1)
        val naturalTotalW = wordsSumW + spaceCount * naturalSpaceW

        var scale = 1f
        if (naturalTotalW > availW && naturalTotalW > 0f) {
            scale = availW / naturalTotalW
            fontPx *= scale
        }

        val scaledWordsW = wordsSumW * scale
        val spaceAdvance = naturalSpaceW * scale
        val totalLineW = scaledWordsW + spaceCount * spaceAdvance
        var cursorRight = (w + totalLineW) / 2f
        val yBase = h * 0.64f

        for (wi in words.indices) {
            val word = words[wi]
            val wSpec = wordSpecs[wi]
            val ov = overrides[wi]
            val ww = wordWidths[wi] * scale
            val wordLeft = cursorRight - ww

            if (word.isNotEmpty()) {
                val rect = RectF(wordLeft, yBase - fontPx * 0.95f, cursorRight, yBase + fontPx * 0.45f)
                hits.add(
                    WordHit(
                        lineIdx = lineIdx,
                        wordIdx = wi,
                        word = word,
                        wSpec = wSpec,
                        dx = ov?.dx,
                        dy = ov?.dy,
                        rect = rect,
                        isFirstWord = (wi == 0)
                    )
                )
                if (wi == selectedWordIdx) {
                    canvas.drawRoundRect(rect, 8f, 8f, hlPaint)
                }
                if (tajweed && wSpec != null) {
                    val prevWord = if (wi > 0) words[wi - 1] else null
                    MushafPageView.drawColoredWord(
                        canvas, paint, fonts, riwaya, darkMode,
                        word, wSpec, fontPx, cursorRight, yBase, wi == 0, ov?.dx, ov?.dy, prevWord
                    )
                } else {
                    paint.typeface = fonts.base
                    paint.textSize = fontPx
                    paint.style = Paint.Style.FILL_AND_STROKE
                    paint.strokeWidth = fontPx * 0.012f
                    paint.color = MushafTajweed.colorFor('.', darkMode)
                    canvas.drawTextRun(word, 0, word.length, 0, word.length, wordLeft, yBase, true, paint)
                }
            }
            cursorRight -= (ww + spaceAdvance)
        }
    }

    private fun splitSpec(text: String, spec: String): List<String> {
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
}

object LineCompareDialog {

    fun show(
        context: Context,
        riwaya: String,
        page: Int,
        tajweed: Boolean,
        darkMode: Boolean,
        hit: WordHit,
        onSaved: () -> Unit
    ) {
        val lines = MushafRepository.getPageLines(riwaya, page)
        val totalLines = maxOf(1, lines.size)
        var lineOffsetShift = 0

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(if (darkMode) Color.rgb(24, 24, 28) else Color.rgb(248, 250, 252))
        }

        val imgPath = if (riwaya == "hafs") {
            "/storage/emulated/0/QuranHW/HI/p$page.jpg"
        } else {
            "/storage/emulated/0/QuranHW/WI/p$page.png"
        }

        val imgHeaderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val imgTitle = TextView(context).apply {
            text = "سطر المصحف المصور (ص $page - سطر ${hit.lineIdx + 1}):"
            textSize = 12.5f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnShiftUp = Button(context).apply { text = "▲"; textSize = 11f }
        val btnShiftDown = Button(context).apply { text = "▼"; textSize = 11f }
        imgHeaderRow.addView(imgTitle)
        imgHeaderRow.addView(btnShiftUp)
        imgHeaderRow.addView(btnShiftDown)
        root.addView(imgHeaderRow)

        val imgView = ImageView(context).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(115))
        }
        root.addView(imgView)

        val imgStatus = TextView(context).apply {
            textSize = 11.5f
            setTextColor(Color.rgb(220, 38, 38))
            visibility = View.GONE
        }
        root.addView(imgStatus)

        fun loadCroppedLine() {
            val f = File(imgPath)
            if (!f.exists() || !f.canRead()) {
                imgView.visibility = View.GONE
                imgStatus.visibility = View.VISIBLE
                imgStatus.text = if (!f.exists()) "الصورة غير موجودة: $imgPath" else "لا توجد صلاحية قراءة للصورة: $imgPath"
                return
            }
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(imgPath, opts)
                val imgW = opts.outWidth
                val imgH = opts.outHeight
                if (imgW <= 0 || imgH <= 0) {
                    imgView.visibility = View.GONE
                    imgStatus.visibility = View.VISIBLE
                    imgStatus.text = "تعذر قراءة أبعاد الصورة: $imgPath"
                    return
                }
                val isCompact = totalLines <= 10
                val bandFrac = if (isCompact) 0.14f else 0.105f
                val centerFrac = if (isCompact) {
                    0.5f + ((hit.lineIdx + 0.5f) - totalLines / 2f) * 0.085f
                } else {
                    (hit.lineIdx + 0.5f) / totalLines.toFloat()
                } + lineOffsetShift * 0.03f
                val top = ((centerFrac - bandFrac / 2f) * imgH).toInt().coerceIn(0, imgH - 20)
                val bot = ((centerFrac + bandFrac / 2f) * imgH).toInt().coerceIn(top + 20, imgH)

                val decoder = BitmapRegionDecoder.newInstance(imgPath, false)
                val bmp: Bitmap = decoder.decodeRegion(Rect(0, top, imgW, bot), BitmapFactory.Options())
                decoder.recycle()
                imgView.setImageBitmap(bmp)
                imgView.visibility = View.VISIBLE
                imgStatus.visibility = View.GONE
            } catch (e: Exception) {
                imgView.visibility = View.GONE
                imgStatus.visibility = View.VISIBLE
                imgStatus.text = "خطأ في عرض الصورة: ${e.message}"
            }
        }

        loadCroppedLine()
        btnShiftUp.setOnClickListener { lineOffsetShift--; loadCroppedLine() }
        btnShiftDown.setOnClickListener { lineOffsetShift++; loadCroppedLine() }

        val appLineTitle = TextView(context).apply {
            text = "سطر التطبيق (اضغط على أي كلمة لتعديلها):"
            textSize = 12.5f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(appLineTitle)

        val lineView = LineCompareView(context).apply {
            this.riwaya = riwaya
            this.page = page
            this.lineIdx = hit.lineIdx
            this.tajweed = tajweed
            this.darkMode = darkMode
            this.selectedWordIdx = hit.wordIdx
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(105))
        }
        root.addView(lineView)

        fun openEditorFor(targetHit: WordHit) {
            WordEditorDialog.show(
                context = context,
                riwaya = riwaya,
                page = page,
                tajweed = tajweed,
                darkMode = darkMode,
                hit = targetHit
            ) {
                lineView.invalidate()
                onSaved()
            }
        }

        lineView.onWordTap = { tapped -> openEditorFor(tapped) }

        val scrollWrapper = ScrollView(context).apply { addView(root) }

        AlertDialog.Builder(context)
            .setTitle("مقارنة السطر — ص $page")
            .setView(scrollWrapper)
            .setPositiveButton("تعديل الكلمة المحددة") { _, _ ->
                lineView.getSelectedHit()?.let { openEditorFor(it) }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }
}
