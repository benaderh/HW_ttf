package com.benaderh.hwttf

import android.app.Dialog
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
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
            val pad = 10f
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

        canvas.drawColor(if (darkMode) Color.BLACK else Color.rgb(255, 253, 248))

        val lines = MushafRepository.getPageLines(riwaya, page)
        val item = lines.getOrNull(lineIdx) ?: return
        val fonts = MushafRepository.getFonts(riwaya)

        val norm = MushafTajweed.normalizeText(item.text, item.spec, riwaya)
        val rawWords = norm.text.split(' ')
        val rawSpecs = if (norm.spec != null) splitSpec(norm.text, norm.spec) else null
        val overrides = Array(rawWords.size) { wi -> MushafRepository.getWordOverride(riwaya, page, lineIdx, wi) }
        val words = Array(rawWords.size) { wi -> overrides[wi]?.text ?: rawWords[wi] }
        val wordSpecs = Array(rawWords.size) { wi -> overrides[wi]?.spec ?: rawSpecs?.getOrNull(wi) }

        val padX = w * 0.012f
        val availW = w - 2f * padX
        var fontPx = minOf(w * 0.068f, h * 0.44f)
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
        val spaceAdvance = if (spaceCount == 0) naturalSpaceW * scale else maxOf(naturalSpaceW * scale * 0.7f, (availW - scaledWordsW) / spaceCount)
        val totalLineW = scaledWordsW + spaceCount * spaceAdvance
        var cursorRight = (w + totalLineW) / 2f
        val yBase = h * 0.65f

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
                val prevWord = if (wi > 0) words[wi - 1] else null
                val nextWord = if (wi + 1 < words.size) words[wi + 1] else null
                val effSpec = if (tajweed) wSpec else null
                if (effSpec != null || MushafRepository.getShapedWord(riwaya, word) != null) {
                    MushafPageView.drawColoredWord(
                        canvas, paint, fonts, riwaya, darkMode,
                        word, effSpec, fontPx, cursorRight, yBase, wi == 0, ov?.dx, ov?.dy, prevWord, tajweed, nextWord
                    )
                } else {
                    paint.typeface = fonts.base
                    paint.textSize = fontPx
                    paint.style = Paint.Style.FILL_AND_STROKE
                    paint.strokeWidth = fontPx * 0.028f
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

    private fun findMediaStoreImageUri(context: Context, riwaya: String, page: Int): Uri? {
        val fileName = "p$page.${if (riwaya == "hafs") "jpg" else "png"}"
        val folderKey = if (riwaya == "hafs") "QuranHW/HI" else "QuranHW/WI"
        val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATA)
        val sel = "${MediaStore.Images.Media.DISPLAY_NAME}=? AND ${MediaStore.Images.Media.DATA} LIKE ?"
        val args = arrayOf(fileName, "%$folderKey%")
        context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, sel, args, null)?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            }
        }
        return null
    }

    private fun decodeCroppedRegion(
        context: Context,
        imgPath: String,
        riwaya: String,
        page: Int,
        lineIdx: Int,
        totalLines: Int,
        lineOffsetFrac: Float
    ): Pair<Bitmap?, String?> {
        val file = File(imgPath)
        val isCompact = totalLines <= 10
        val bandFrac = if (isCompact) 0.15f else 0.115f
        val centerFrac = (if (isCompact) {
            0.5f + ((lineIdx + 0.5f) - totalLines / 2f) * 0.085f
        } else {
            (lineIdx + 0.5f) / totalLines.toFloat()
        }) + lineOffsetFrac

        fun cropFromStream(openStream: () -> java.io.InputStream?): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
            val imgW = opts.outWidth
            val imgH = opts.outHeight
            if (imgW <= 0 || imgH <= 0) return null
            val top = ((centerFrac - bandFrac / 2f) * imgH).toInt().coerceIn(0, imgH - 20)
            val bot = ((centerFrac + bandFrac / 2f) * imgH).toInt().coerceIn(top + 20, imgH)
            openStream()?.use { stream ->
                val decoder = BitmapRegionDecoder.newInstance(stream, false)
                val bmp = decoder?.decodeRegion(Rect(0, top, imgW, bot), BitmapFactory.Options())
                decoder?.recycle()
                return bmp
            }
            return null
        }

        if (file.exists() && file.canRead()) {
            try {
                val bmp = cropFromStream { file.inputStream() }
                if (bmp != null) return Pair(bmp, null)
            } catch (_: Exception) {
            }
        }

        try {
            val uri = findMediaStoreImageUri(context, riwaya, page)
            if (uri != null) {
                val bmp = cropFromStream { context.contentResolver.openInputStream(uri) }
                if (bmp != null) return Pair(bmp, null)
            }
        } catch (_: Exception) {
        }

        val err = if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            "NEED_ALL_FILES"
        } else if (!file.exists()) {
            "غير موجود: $imgPath"
        } else {
            "تعذر قراءة: $imgPath"
        }
        return Pair(null, err)
    }

    fun show(
        context: Context,
        riwaya: String,
        page: Int,
        tajweed: Boolean,
        darkMode: Boolean,
        hit: WordHit,
        onPageChanged: ((Int) -> Unit)? = null,
        onSaved: () -> Unit
    ) {
        var currentPage = page
        var lines = MushafRepository.getPageLines(riwaya, currentPage)
        var totalLines = maxOf(1, lines.size)
        var currentLineIdx = hit.lineIdx.coerceIn(0, totalLines - 1)
        var lineOffsetFrac = 0f

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(if (darkMode) Color.rgb(18, 18, 22) else Color.rgb(245, 245, 245))
        }

        fun currentImgPath(): String = if (riwaya == "hafs") {
            "/storage/emulated/0/QuranHW/HI/p$currentPage.jpg"
        } else {
            "/storage/emulated/0/QuranHW/WI/p$currentPage.png"
        }

        val imgView = ImageView(context).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(145))
        }
        root.addView(imgView)

        val permRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val imgStatus = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.rgb(220, 38, 38))
            setPadding(dp(6), 0, dp(6), 0)
        }
        val btnGrantFiles = Button(context).apply {
            text = "منح صلاحية الوصول للملفات"
            textSize = 12f
            visibility = View.GONE
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
            }
        }
        permRow.addView(imgStatus)
        permRow.addView(btnGrantFiles)
        root.addView(permRow)

        fun loadCroppedLine() {
            val (bmp, err) = decodeCroppedRegion(context, currentImgPath(), riwaya, currentPage, currentLineIdx, totalLines, lineOffsetFrac)
            if (bmp != null) {
                imgView.setImageBitmap(bmp)
                imgView.visibility = View.VISIBLE
                permRow.visibility = View.GONE
            } else {
                imgView.visibility = View.GONE
                permRow.visibility = View.VISIBLE
                if (err == "NEED_ALL_FILES") {
                    imgStatus.text = "اضغط لمنح صلاحية قراءة مجلد QuranHW:"
                    btnGrantFiles.visibility = View.VISIBLE
                } else {
                    imgStatus.text = err ?: ""
                    btnGrantFiles.visibility = View.GONE
                }
            }
        }

        loadCroppedLine()

        var dragStartY = 0f
        var dragStartFrac = 0f
        imgView.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = ev.y
                    dragStartFrac = lineOffsetFrac
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.y - dragStartY
                    lineOffsetFrac = (dragStartFrac - dy / dp(900).toFloat()).coerceIn(-0.45f, 0.45f)
                    loadCroppedLine()
                    true
                }
                else -> false
            }
        }

        val lineView = LineCompareView(context).apply {
            this.riwaya = riwaya
            this.page = page
            this.lineIdx = currentLineIdx
            this.tajweed = tajweed
            this.darkMode = darkMode
            this.selectedWordIdx = hit.wordIdx
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(135)).apply {
                topMargin = dp(4)
            }
        }
        root.addView(lineView)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(2))
        }
        val btnPrevLine = Button(context).apply { text = "سطر ▲"; textSize = 12f }
        val btnNextLine = Button(context).apply { text = "سطر ▼"; textSize = 12f }
        val btnFlag = Button(context).apply { text = "🚩"; textSize = 12f }
        val btnEdit = Button(context).apply { text = "تعديل"; textSize = 12f }
        val btnClose = Button(context).apply { text = "✕"; textSize = 12f }
        for (b in listOf(btnPrevLine, btnNextLine, btnFlag, btnEdit, btnClose)) {
            b.setPadding(dp(2), dp(2), dp(2), dp(2))
            btnRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
        }
        root.addView(btnRow)

        fun switchLine(newPage: Int, newIdx: Int) {
            if (newPage != currentPage) {
                currentPage = newPage.coerceIn(1, 604)
                lines = MushafRepository.getPageLines(riwaya, currentPage)
                totalLines = maxOf(1, lines.size)
                lineOffsetFrac = 0f
                onPageChanged?.invoke(currentPage)
            }
            currentLineIdx = newIdx.coerceIn(0, totalLines - 1)
            lineView.page = currentPage
            lineView.lineIdx = currentLineIdx
            lineView.selectedWordIdx = 0
            lineView.invalidate()
            loadCroppedLine()
        }

        fun openEditorFor(targetHit: WordHit) {
            WordEditorDialog.show(
                context = context,
                riwaya = riwaya,
                page = currentPage,
                tajweed = tajweed,
                darkMode = darkMode,
                hit = targetHit
            ) {
                lineView.invalidate()
                onSaved()
            }
        }

        lineView.onWordTap = { tapped -> openEditorFor(tapped) }
        btnPrevLine.setOnClickListener {
            if (currentLineIdx > 0) {
                switchLine(currentPage, currentLineIdx - 1)
            } else if (currentPage > 1) {
                val prevLines = MushafRepository.getPageLines(riwaya, currentPage - 1)
                switchLine(currentPage - 1, maxOf(0, prevLines.size - 1))
            }
        }
        btnNextLine.setOnClickListener {
            if (currentLineIdx < totalLines - 1) {
                switchLine(currentPage, currentLineIdx + 1)
            } else if (currentPage < 604) {
                switchLine(currentPage + 1, 0)
            }
        }
        btnFlag.setOnClickListener {
            val hit = lineView.getSelectedHit() ?: return@setOnClickListener
            val reasons = arrayOf("لون", "موضع / تراكب", "سكون / علامة", "نقل كلمة / سطر", "حرف مفقود / شكل")
            android.app.AlertDialog.Builder(context)
                .setTitle("🚩 تعليم: ${hit.word} (ص$currentPage س${currentLineIdx + 1})")
                .setItems(reasons) { _, which ->
                    MushafRepository.addReviewFlag(context, riwaya, currentPage, currentLineIdx + 1, hit.wordIdx, hit.word, reasons[which])
                    val total = MushafRepository.getReviewFlagCount(context)
                    android.widget.Toast.makeText(context, "تم تعليم الكلمة ($total علامة)", android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        btnEdit.setOnClickListener { lineView.getSelectedHit()?.let { openEditorFor(it) } }
        btnClose.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(root)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }
}
