package com.benaderh.hwttf

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class WordPreviewView(context: Context) : View(context) {
    var riwaya: String = "warsh"
    var darkMode: Boolean = false
    var tajweed: Boolean = true
    var word: String = ""
    var wSpec: String? = null
    var dxArr: IntArray? = null
    var dyArr: IntArray? = null
    var isFirstWord: Boolean = false
    var zoomFactor: Float = 1.0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || word.isEmpty()) return

        canvas.drawColor(if (darkMode) Color.rgb(18, 18, 18) else Color.rgb(255, 253, 248))

        val fonts = MushafRepository.getFonts(riwaya)
        var fontPx = minOf(w * 0.22f, h * 0.44f) * zoomFactor
        val naturalW = MushafPageView.measureWordWidth(paint, fonts, riwaya, tajweed && wSpec != null, word, fontPx)
        val maxW = w * 0.88f
        if (naturalW > maxW && naturalW > 0f) {
            fontPx *= (maxW / naturalW)
        }
        val measuredW = MushafPageView.measureWordWidth(paint, fonts, riwaya, tajweed && wSpec != null, word, fontPx)
        val wordRight = (w + measuredW) / 2f
        val yBase = h * 0.62f

        if (tajweed && wSpec != null) {
            MushafPageView.drawColoredWord(
                canvas, paint, fonts, riwaya, darkMode,
                word, wSpec, fontPx, wordRight, yBase, isFirstWord, dxArr, dyArr
            )
        } else {
            paint.typeface = fonts.base
            paint.textSize = fontPx
            paint.style = Paint.Style.FILL_AND_STROKE
            paint.strokeWidth = fontPx * 0.012f
            paint.color = MushafTajweed.colorFor('.', darkMode)
            canvas.drawTextRun(word, 0, word.length, 0, word.length, wordRight - measuredW, yBase, true, paint)
        }
    }
}

object WordEditorDialog {

    private data class ColorOption(val code: Char, val label: String)

    private val COLOR_OPTIONS = listOf(
        ColorOption('.', "عادي"),
        ColorOption('6', "مد 6"),
        ColorOption('4', "واجب 5"),
        ColorOption('3', "جائز"),
        ColorOption('2', "حركتان"),
        ColorOption('g', "غنة"),
        ColorOption('l', "لا يلفظ"),
        ColorOption('t', "تفخيم"),
        ColorOption('k', "قلقلة")
    )

    private val DIACRITIC_PALETTE = listOf(
        "\u064E" to "فتحة",
        "\u0650" to "كسرة",
        "\u064F" to "ضمة",
        "\u064B" to "فتحتان",
        "\u064D" to "كسرتان",
        "\u064C" to "ضمتان",
        "\u0651" to "شدة",
        "\u06E1" to "سكون",
        "\u0670" to "ألف خنجرية",
        "\u0653" to "مدة",
        "\u08F6" to "مدة عالية",
        "\u065A" to "شدة+مد",
        "\u06E2" to "إقلاب",
        "\u0654" to "همزة فوق",
        "\u0655" to "همزة تحت",
        "\u06D6" to "صلى",
        "\u06D7" to "قلى",
        "\u06D8" to "م وقف",
        "\u06D9" to "لا وقف",
        "\u06DA" to "ج وقف",
        "\u06DB" to "تعانق",
        "ء" to "همزة",
        "ا" to "ألف",
        "ى" to "ألف مقصورة",
        "و" to "واو",
        "ي" to "ياء"
    )

    fun show(
        context: Context,
        riwaya: String,
        page: Int,
        tajweed: Boolean,
        darkMode: Boolean,
        hit: WordHit,
        onSaved: () -> Unit
    ) {
        var curWord = hit.word
        val baseLen = curWord.length
        val rawSpec = hit.wSpec ?: ".".repeat(baseLen)
        var curSpec = if (rawSpec.length >= baseLen) rawSpec.substring(0, baseLen) else rawSpec.padEnd(baseLen, '.')
        val origSpec = curSpec
        var curDx = hit.dx?.let { IntArray(baseLen) { idx -> if (idx < it.size) it[idx] else 0 } } ?: IntArray(baseLen)
        var curDy = hit.dy?.let { IntArray(baseLen) { idx -> if (idx < it.size) it[idx] else 0 } } ?: IntArray(baseLen)
        var selectedIdx = 0
        val editedColorIndices = HashSet<Int>()

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(if (darkMode) Color.rgb(24, 24, 28) else Color.rgb(248, 250, 252))
        }

        // 1. Zoomed Word Preview + Zoom Controls
        val preview = WordPreviewView(context).apply {
            this.riwaya = riwaya
            this.darkMode = darkMode
            this.tajweed = tajweed
            this.word = curWord
            this.wSpec = curSpec
            this.isFirstWord = hit.isFirstWord
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(155))
        }
        root.addView(preview)

        val zoomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
        }
        val btnZoomIn = Button(context).apply {
            text = "تكبير +"
            textSize = 12f
        }
        val btnZoomOut = Button(context).apply {
            text = "تصغير -"
            textSize = 12f
        }
        val btnEditText = Button(context).apply {
            text = "تعديل النص"
            textSize = 12f
        }
        zoomRow.addView(btnZoomIn)
        zoomRow.addView(btnZoomOut)
        zoomRow.addView(btnEditText)
        root.addView(zoomRow)

        // 2. Character Strip
        val charTitle = TextView(context).apply {
            text = "حروف الكلمة وعلاماتها (اضغط على الحرف لتعديله):"
            textSize = 12f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(2), 0, dp(4))
        }
        root.addView(charTitle)

        val charScroll = HorizontalScrollView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val charStrip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        charScroll.addView(charStrip)
        root.addView(charScroll)

        // 3. Color Palette
        val colorTitle = TextView(context).apply {
            text = "تلوين الحرف المحدد:"
            textSize = 12f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(colorTitle)

        val colorRow1 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val colorRow2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(colorRow1)
        root.addView(colorRow2)

        // 4. Move Selected Character / Mark (4 Directions)
        val moveTitle = TextView(context).apply {
            text = "تحريك الحرف / التشكيل / النقطة المحددة (dx=0, dy=0):"
            textSize = 12f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(moveTitle)

        val moveRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val btnRight = Button(context).apply { text = "يمين ▶"; textSize = 11.5f }
        val btnLeft = Button(context).apply { text = "◀ يسار"; textSize = 11.5f }
        val btnUp = Button(context).apply { text = "▲ أعلى"; textSize = 11.5f }
        val btnDown = Button(context).apply { text = "▼ أسفل"; textSize = 11.5f }
        val btnZero = Button(context).apply { text = "↺ تصفير"; textSize = 11.5f }
        for (b in listOf(btnRight, btnUp, btnDown, btnLeft, btnZero)) {
            moveRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        root.addView(moveRow)

        // 5. Diacritic / Character Tools
        val toolsTitle = TextView(context).apply {
            text = "إدراج تشكيل / نقاط / علامة بعد المحدد أو حذف:"
            textSize = 12f
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(toolsTitle)

        val diacriticScroll = HorizontalScrollView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val diacriticRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        diacriticScroll.addView(diacriticRow)
        root.addView(diacriticScroll)

        fun refreshUI() {
            if (curWord.isEmpty()) selectedIdx = 0
            else if (selectedIdx >= curWord.length) selectedIdx = curWord.length - 1
            else if (selectedIdx < 0) selectedIdx = 0

            val dxVal = curDx.getOrElse(selectedIdx) { 0 }
            val dyVal = curDy.getOrElse(selectedIdx) { 0 }
            moveTitle.text = "تحريك الحرف / التشكيل / العلامة المحددة (dx=$dxVal, dy=$dyVal):"

            preview.word = curWord
            preview.wSpec = curSpec
            preview.dxArr = curDx
            preview.dyArr = curDy
            preview.invalidate()

            charStrip.removeAllViews()
            for (i in curWord.indices) {
                val ch = curWord[i]
                val code = curSpec.getOrElse(i) { '.' }
                val cColor = MushafTajweed.colorFor(code, darkMode)
                val isSel = (i == selectedIdx)
                val label = formatCharLabel(ch)
                val hasOffset = (curDx.getOrElse(i) { 0 } != 0 || curDy.getOrElse(i) { 0 } != 0)
                val offsetDot = if (hasOffset) "*" else ""

                val chip = Button(context).apply {
                    text = "$label$offsetDot\n[$code]"
                    textSize = 12f
                    minWidth = dp(46)
                    minimumWidth = dp(46)
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                    setTextColor(cColor)
                    background = GradientDrawable().apply {
                        setColor(if (isSel) (if (darkMode) Color.rgb(55, 65, 81) else Color.rgb(219, 234, 254)) else (if (darkMode) Color.rgb(38, 38, 44) else Color.WHITE))
                        setStroke(dp(if (isSel) 2 else 1), if (isSel) Color.rgb(16, 185, 129) else Color.GRAY)
                        cornerRadius = dp(6).toFloat()
                    }
                    setOnClickListener {
                        selectedIdx = i
                        refreshUI()
                    }
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(3), dp(2), dp(3), dp(2))
                }
                charStrip.addView(chip, lp)
            }
        }

        COLOR_OPTIONS.forEachIndexed { idx, opt ->
            val btn = Button(context).apply {
                text = opt.label
                textSize = 11.5f
                setTextColor(Color.WHITE)
                setPadding(dp(6), dp(4), dp(6), dp(4))
                background = GradientDrawable().apply {
                    setColor(MushafTajweed.colorFor(opt.code, false))
                    cornerRadius = dp(6).toFloat()
                }
                setOnClickListener {
                    if (selectedIdx in curSpec.indices) {
                        val arr = curSpec.toCharArray()
                        val ch = curWord[selectedIdx]
                        arr[selectedIdx] = if (opt.code == '.' && MushafTajweed.isCombiningMark(ch)) '0' else opt.code
                        curSpec = String(arr)
                        editedColorIndices.add(selectedIdx)
                        refreshUI()
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            if (idx < 5) colorRow1.addView(btn, lp) else colorRow2.addView(btn, lp)
        }

        btnRight.setOnClickListener {
            if (selectedIdx in curDx.indices) { curDx[selectedIdx] += 1; refreshUI() }
        }
        btnLeft.setOnClickListener {
            if (selectedIdx in curDx.indices) { curDx[selectedIdx] -= 1; refreshUI() }
        }
        btnUp.setOnClickListener {
            if (selectedIdx in curDy.indices) { curDy[selectedIdx] -= 1; refreshUI() }
        }
        btnDown.setOnClickListener {
            if (selectedIdx in curDy.indices) { curDy[selectedIdx] += 1; refreshUI() }
        }
        btnZero.setOnClickListener {
            if (selectedIdx in curDx.indices) {
                curDx[selectedIdx] = 0
                curDy[selectedIdx] = 0
                refreshUI()
            }
        }

        // Delete button
        val btnDel = Button(context).apply {
            text = "حذف المحدد"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(185, 28, 28))
                cornerRadius = dp(6).toFloat()
            }
            setOnClickListener {
                if (curWord.length > 1 && selectedIdx in curWord.indices) {
                    curWord = curWord.removeRange(selectedIdx, selectedIdx + 1)
                    curSpec = curSpec.removeRange(selectedIdx, selectedIdx + 1)
                    curDx = IntArray(curWord.length) { idx ->
                        if (idx < selectedIdx) curDx[idx] else curDx[idx + 1]
                    }
                    curDy = IntArray(curWord.length) { idx ->
                        if (idx < selectedIdx) curDy[idx] else curDy[idx + 1]
                    }
                    refreshUI()
                }
            }
        }
        diacriticRow.addView(btnDel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(3), dp(2), dp(3), dp(2))
        })

        for ((mark, name) in DIACRITIC_PALETTE) {
            val btn = Button(context).apply {
                text = "◌$mark\n$name"
                textSize = 11f
                setPadding(dp(6), dp(2), dp(6), dp(2))
                setOnClickListener {
                    val insPos = if (curWord.isEmpty()) 0 else (selectedIdx + 1).coerceAtMost(curWord.length)
                    curWord = curWord.substring(0, insPos) + mark + curWord.substring(insPos)
                    val defaultCode = when (mark) {
                        "\u0653", "\u065A" -> '4'
                        "\u08F6" -> '6'
                        "\u0670" -> '2'
                        "\u06E2" -> 'b'
                        "\u06D6", "\u06D7", "\u06D8", "\u06D9", "\u06DA", "\u06DB" -> '0'
                        else -> '.'
                    }
                    curSpec = curSpec.substring(0, insPos) + defaultCode + curSpec.substring(insPos)
                    val oldDx = curDx
                    val oldDy = curDy
                    curDx = IntArray(curWord.length) { idx ->
                        when {
                            idx < insPos -> oldDx[idx]
                            idx == insPos -> 0
                            else -> oldDx[idx - 1]
                        }
                    }
                    curDy = IntArray(curWord.length) { idx ->
                        when {
                            idx < insPos -> oldDy[idx]
                            idx == insPos -> 0
                            else -> oldDy[idx - 1]
                        }
                    }
                    selectedIdx = insPos
                    refreshUI()
                }
            }
            diacriticRow.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }

        btnZoomIn.setOnClickListener {
            preview.zoomFactor = (preview.zoomFactor + 0.25f).coerceAtMost(2.5f)
            preview.invalidate()
        }
        btnZoomOut.setOnClickListener {
            preview.zoomFactor = (preview.zoomFactor - 0.25f).coerceAtLeast(0.5f)
            preview.invalidate()
        }
        btnEditText.setOnClickListener {
            val et = EditText(context).apply {
                setText(curWord)
                inputType = InputType.TYPE_CLASS_TEXT
            }
            AlertDialog.Builder(context)
                .setTitle("تعديل نص الكلمة")
                .setView(et)
                .setPositiveButton("موافق") { _, _ ->
                    val txt = et.text.toString().trim()
                    if (txt.isNotEmpty()) {
                        curWord = txt
                        curSpec = if (curSpec.length >= txt.length) curSpec.substring(0, txt.length) else curSpec.padEnd(txt.length, '.')
                        curDx = IntArray(txt.length) { idx -> if (idx < curDx.size) curDx[idx] else 0 }
                        curDy = IntArray(txt.length) { idx -> if (idx < curDy.size) curDy[idx] else 0 }
                        refreshUI()
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }

        refreshUI()

        val chkRuleForward = android.widget.CheckBox(context).apply {
            text = "تطبيق قاعدة الأحكام (نفس الحرف وسياقه) على بقية الصفحات"
            textSize = 12f
            isChecked = true
            setTextColor(if (darkMode) Color.LTGRAY else Color.DKGRAY)
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        root.addView(chkRuleForward)

        val scrollWrapper = ScrollView(context).apply {
            addView(root)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle("تعديل الكلمة — ص $page")
            .setView(scrollWrapper)
            .setPositiveButton("حفظ وتطبيق من ص $page ← 604") { _, _ ->
                var count = MushafRepository.saveWordOverride(
                    context = context,
                    riwaya = riwaya,
                    fromPage = page,
                    fromLineIdx = hit.lineIdx,
                    fromWordIdx = hit.wordIdx,
                    origWordCore = hit.word,
                    newText = curWord,
                    newSpec = curSpec,
                    newDx = curDx,
                    newDy = curDy,
                    applyForward = !chkRuleForward.isChecked
                )
                if (chkRuleForward.isChecked && editedColorIndices.isNotEmpty()) {
                    val nextLetter = MushafRepository.getNextWordFirstLetter(riwaya, page, hit.lineIdx, hit.wordIdx)
                    val rules = ArrayList<MushafRepository.ColorRule>()
                    for (ci in editedColorIndices) {
                        if (ci in curWord.indices && ci in curSpec.indices) {
                            val ch = curWord[ci]
                            val prev = if (ci > 0) curWord[ci - 1] else '\u0000'
                            var hasFollow = false
                            for (k in (ci + 1) until curWord.length) {
                                val nk = curWord[k]
                                if (!MushafTajweed.isCombiningMark(nk) && nk !in '\u06D6'..'\u06DC' && nk != '\u2002') {
                                    hasFollow = true
                                    break
                                }
                            }
                            val oldC = origSpec.getOrElse(ci) { '.' }
                            rules.add(
                                MushafRepository.ColorRule(
                                    targetChar = ch,
                                    prevChar = prev,
                                    nextIsEnd = !hasFollow,
                                    oldCode = oldC,
                                    nextWordFirstLetter = if (!hasFollow) nextLetter else '\u0000',
                                    newCode = curSpec[ci]
                                )
                            )
                        }
                    }
                    count += MushafRepository.applyColorRulesForward(
                        context = context,
                        riwaya = riwaya,
                        fromPage = page,
                        fromLineIdx = hit.lineIdx,
                        fromWordIdx = hit.wordIdx,
                        rules = rules
                    )
                    Toast.makeText(context, "تم الحفظ وتطبيق قاعدة الأحكام على $count موضع (ص $page ← 604)", Toast.LENGTH_LONG).show()
                } else {
                    if (chkRuleForward.isChecked) {
                        count = MushafRepository.saveWordOverride(
                            context = context,
                            riwaya = riwaya,
                            fromPage = page,
                            fromLineIdx = hit.lineIdx,
                            fromWordIdx = hit.wordIdx,
                            origWordCore = hit.word,
                            newText = curWord,
                            newSpec = curSpec,
                            newDx = curDx,
                            newDy = curDy,
                            applyForward = true
                        )
                    }
                    Toast.makeText(context, "تم الحفظ وتطبيق التعديل على $count كلمة (ص $page ← 604)", Toast.LENGTH_LONG).show()
                }
                onSaved()
            }
            .setNeutralButton("حفظ لهذه الكلمة فقط") { _, _ ->
                MushafRepository.saveWordOverride(
                    context = context,
                    riwaya = riwaya,
                    fromPage = page,
                    fromLineIdx = hit.lineIdx,
                    fromWordIdx = hit.wordIdx,
                    origWordCore = hit.word,
                    newText = curWord,
                    newSpec = curSpec,
                    newDx = curDx,
                    newDy = curDy,
                    applyForward = false
                )
                Toast.makeText(context, "تم حفظ التعديل لهذه الكلمة فقط", Toast.LENGTH_SHORT).show()
                onSaved()
            }
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.show()
    }

    private fun formatCharLabel(ch: Char): String {
        return when (ch) {
            '\u064E' -> "◌َ"
            '\u064F' -> "◌ُ"
            '\u0650' -> "◌ِ"
            '\u064B' -> "◌ً"
            '\u064C' -> "◌ٌ"
            '\u064D' -> "◌ٍ"
            '\u0651' -> "◌ّ"
            '\u0652', '\u06E1' -> "◌ۡ"
            '\u0653' -> "◌ٓ"
            '\u0670' -> "◌ٰ"
            '\u06E2', '\u065C' -> "◌ۢ"
            '\u08F6' -> "◌ࣶ"
            '\u065A' -> "◌ٚ"
            '\u06D6' -> "ۖ"
            '\u06D7' -> "ۗ"
            '\u06D8' -> "ۘ"
            '\u06D9' -> "ۙ"
            '\u06DA' -> "ۚ"
            '\u06DB' -> "ۛ"
            '\u06DC' -> "ۜ"
            else -> ch.toString()
        }
    }
}
