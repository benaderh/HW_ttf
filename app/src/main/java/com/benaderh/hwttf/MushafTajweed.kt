package com.benaderh.hwttf

import android.graphics.Color

data class ClusterSpan(
    val start: Int,
    val end: Int,
    val code: Char,
    val dagLeft: Boolean
)

data class NormalizedLine(
    val text: String,
    val spec: String?
)

object MushafTajweed {
    val DIACRITIC_STRIP_REGEX = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")

    private fun isCombining(ch: Char): Boolean {
        val c = ch.code
        return (c in 0x0610..0x061A) ||
            (c in 0x064B..0x065F) ||
            (c == 0x0670) ||
            (c in 0x06D6..0x06ED) ||
            (c in 0x08D3..0x08FF)
    }

    fun colorFor(code: Char, darkMode: Boolean): Int {
        return if (darkMode) {
            when (code) {
                '6' -> Color.rgb(255, 77, 77)
                '4', '5' -> Color.rgb(255, 51, 102)
                '3' -> Color.rgb(251, 146, 60)
                '2' -> Color.rgb(234, 179, 8)
                'g', 'G', 'f', 'i', 'j', 'q', 'b' -> Color.rgb(34, 197, 94)
                'l', 'n', 's' -> Color.rgb(156, 163, 175)
                't' -> Color.rgb(96, 165, 250)
                'k' -> Color.rgb(56, 189, 248)
                else -> Color.WHITE
            }
        } else {
            when (code) {
                '6' -> Color.rgb(139, 0, 0)
                '4', '5' -> Color.rgb(214, 0, 54)
                '3' -> Color.rgb(234, 88, 12)
                '2' -> Color.rgb(184, 134, 11)
                'g', 'G', 'f', 'i', 'j', 'q', 'b' -> Color.rgb(0, 153, 68)
                'l', 'n', 's' -> Color.rgb(148, 163, 184)
                't' -> Color.rgb(21, 101, 192)
                'k' -> Color.rgb(0, 153, 204)
                else -> Color.rgb(17, 24, 39)
            }
        }
    }

    fun normalizeText(text: String, spec: String?, riwaya: String): NormalizedLine {
        val outText = StringBuilder(text.length + 8)
        val outSpec = if (spec != null) StringBuilder(spec.length + 8) else null
        val n = text.length
        var i = 0
        while (i < n) {
            if (riwaya == "warsh" && i + 1 < n && text[i] == '\u0651' && text[i + 1] == '\u0653') {
                outText.append('\u065A')
                if (outSpec != null) {
                    val c1 = if (i < spec!!.length) spec[i] else '.'
                    val c2 = if (i + 1 < spec.length) spec[i + 1] else '.'
                    outSpec.append(if (c2 != '.') c2 else c1)
                }
                i += 2
                continue
            }
            val ch = text[i]
            if (ch == '\u06E2') {
                outText.append('\u065C')
                outSpec?.append('b')
                i++
                continue
            }
            if (ch == ' ' && i + 1 < n && text[i + 1] in '\u0660'..'\u0669') {
                outText.append('\u202F')
                outSpec?.append('.')
                i++
                continue
            }
            outText.append(ch)
            outSpec?.append(if (spec != null && i < spec.length) spec[i] else '.')
            if (ch in '\u06D6'..'\u06DC') {
                val nextIsSpace = i + 1 < n && text[i + 1] == ' '
                val afterIsAyah = nextIsSpace && i + 2 < n && text[i + 2] in '\u0660'..'\u0669'
                if ((nextIsSpace && !afterIsAyah) || i == n - 1) {
                    outText.append('\u2002')
                    outSpec?.append('.')
                }
            }
            i++
        }
        return NormalizedLine(outText.toString(), outSpec?.toString())
    }

    private fun isAllahMiddleLamTafkhim(text: String, start: Int, prevWord: String? = null): Boolean {
        if (text[start] != 'ل' || start + 1 >= text.length || text[start + 1] != '\u0651') return false
        var prevIdx = start - 1
        while (prevIdx >= 0 && isCombining(text[prevIdx])) prevIdx--
        if (prevIdx < 0 || text[prevIdx] != 'ل') return false
        var nextIdx = start + 1
        while (nextIdx < text.length && isCombining(text[nextIdx])) nextIdx++
        if (nextIdx >= text.length || text[nextIdx] != 'ه') return false

        var before = start - 1
        while (before > prevIdx) {
            val ch = text[before]
            if (ch == '\u0650' || ch == 'ي' || ch == 'ۦ' || ch == '\u06D2') return false
            if (ch == '\u064E' || ch == '\u064F' || ch == '\u064B' || ch == '\u064C' || ch == '\u0670' || ch == 'ى') return true
            before--
        }

        before = prevIdx - 1
        while (before >= 0) {
            val ch = text[before]
            if (ch == '\u0650' || ch == 'ي' || ch == 'ۦ' || ch == '\u06D2') return false
            if (ch == '\u064E' || ch == '\u064F' || ch == '\u064B' || ch == '\u064C' || ch == '\u0670' || ch == 'ى') return true
            if (ch == 'ٱ' || ch == 'ا' || ch == ' ' || ch == '\u202F' || ch == '\u2002' || isCombining(ch)) {
                before--
                continue
            }
            break
        }
        if (!prevWord.isNullOrEmpty()) {
            var pIdx = prevWord.length - 1
            while (pIdx >= 0) {
                val ch = prevWord[pIdx]
                if (ch == '\u0650' || ch == 'ي' || ch == 'ۦ' || ch == '\u06D2') return false
                if (ch == '\u064E' || ch == '\u064F' || ch == '\u064B' || ch == '\u064C' || ch == '\u0670' || ch == 'ى') return true
                if (ch == 'ا' || ch == 'ٱ' || ch == '\u06E1' || isCombining(ch) || ch in '\u06D6'..'\u06DC') {
                    pIdx--
                    continue
                }
                return false
            }
        }
        return true
    }

    private fun getEffectiveCode(text: String, spec: String?, i: Int, mode: String): Char {
        return if (spec != null && i < spec.length) spec[i] else '.'
    }

    fun isCombiningMark(ch: Char): Boolean = isCombining(ch)

    fun resolveDagCharIdx(word: String, charIdx: Int): Int {
        if (charIdx < 0 || charIdx >= word.length) return charIdx
        val ch = word[charIdx]
        if (ch == '\u0670' || ch == '\u0653' || ch == '\u08F6' || ch == '\u065A' ||
            ch == '\u06E5' || ch == '\u06E6' || ch == '\u06E2' || ch == '\u065C'
        ) {
            return charIdx
        }
        // Ligatures like حۡمَٰنِ (gly028) merge base + dag into cluster = ح; find the dag mark inside it
        var k = charIdx + 1
        val limit = minOf(word.length, charIdx + 6)
        while (k < limit) {
            val mk = word[k]
            if (mk == '\u0670' || mk == '\u0653' || mk == '\u08F6' || mk == '\u065A' ||
                mk == '\u06E5' || mk == '\u06E6' || mk == '\u06E2' || mk == '\u065C'
            ) {
                return k
            }
            k++
        }
        return charIdx
    }

    fun colorCodeForGlyph(
        word: String,
        spec: String?,
        layer: Int,
        charIdx: Int,
        riwaya: String,
        isFirstWordInLine: Boolean,
        prevWord: String? = null,
        nextWord: String? = null
    ): Char {
        if (charIdx < 0 || charIdx >= word.length) return '.'
        val raw = if (spec != null && charIdx < spec.length) spec[charIdx] else '.'
        if (raw == '0') return '.'

        if (layer == 0) {
            var code = getEffectiveCode(word, spec, charIdx, "nd")
            val ch = word[charIdx]

            // 1. Iqlab noon (ن followed by ۢ \u06E2 or \u065C) or final bare/sakin noon before idgham (مِن نِّعۡمَةٖ, مِن نَّارٖ) is gray ('l')
            if (ch == 'ن') {
                val lim = minOf(word.length, charIdx + 5)
                var hasIqlab = false
                var hasFollowingLetter = false
                for (k in (charIdx + 1) until lim) {
                    val mk = word[k]
                    if (mk == '\u06E2' || mk == '\u065C') {
                        hasIqlab = true
                        break
                    }
                    if (!isCombining(mk)) {
                        hasFollowingLetter = true
                        break
                    }
                }
                if (hasIqlab) return 'l'
                if (!hasFollowingLetter && !nextWord.isNullOrEmpty()) {
                    val firstNext = nextWord[0]
                    val hasShadda = nextWord.length > 1 && (nextWord[1] == '\u0651' || (nextWord.length > 2 && nextWord[2] == '\u0651'))
                    // In the printed Mushaf (Hafs & Warsh): ن before نّ (e.g. مِّن نَّارٖ p334, مِن نِّعۡمَةٖ p596) is BLACK ('.')
                    if (firstNext == 'ن' && hasShadda) {
                        return '.'
                    }
                    if (firstNext in charArrayOf('م', 'ي', 'و', 'ر', 'ل') &&
                        (code == '.' || code == 'n') && hasShadda
                    ) {
                        return 'l'
                    }
                }
            }

            // 2. Allah lams: first ل is always black ('.'); middle ل (with shadda) is tafkhim ('t') or tarqiq ('.')
            if (ch == 'ل' && charIdx + 2 < word.length && word[charIdx + 1] == 'ل' && word[charIdx + 2] == '\u0651') {
                var nextH = charIdx + 2
                while (nextH < word.length && isCombining(word[nextH])) nextH++
                if (nextH < word.length && word[nextH] == 'ه') {
                    return '.'
                }
            }
            if (ch == 'ل' && charIdx + 1 < word.length && word[charIdx + 1] == '\u0651') {
                var prevL = charIdx - 1
                while (prevL >= 0 && isCombining(word[prevL])) prevL--
                var nextH = charIdx + 1
                while (nextH < word.length && isCombining(word[nextH])) nextH++
                if (prevL >= 0 && word[prevL] == 'ل' && nextH < word.length && word[nextH] == 'ه') {
                    return if (isAllahMiddleLamTafkhim(word, charIdx, prevWord)) 't' else '.'
                }
            }

            // 3. بِٱللَّهِ / بِاللَّهِ: initial alif after بـِ is black (not gray 's')
            if ((ch == 'ٱ' || ch == 'ا') && code == 's' && charIdx >= 2 && word[0] == 'ب' && word[1] == '\u0650') {
                val rest = word.substring(charIdx)
                if (rest.startsWith("ٱللَّه") || rest.startsWith("اللَّه")) {
                    return '.'
                }
            }

            // 4. Warsh hamzat wasl after وَ/فَ/بِ (e.g. وَاسۡتَكۡبَرَ, وَاتَّق۪ىٰ, بِاسۡمِ, وَالذِينَ): gray ('s')
            if (riwaya == "warsh" && (ch == 'ا' || ch == 'ٱ') && code == '.' && charIdx == 2 &&
                (word[0] == 'و' || word[0] == 'ف' || word[0] == 'ب') &&
                (word[1] == '\u064E' || word[1] == '\u0650')
            ) {
                val hasNextSukunOrShadda = (charIdx + 2 < word.length && (word[charIdx + 2] == '\u06E1' || word[charIdx + 2] == '\u0651'))
                val isLamSunLetter = (charIdx + 2 < word.length && word[charIdx + 1] == 'ل' &&
                    word[charIdx + 2] in charArrayOf('ذ', 'ت', 'ث', 'د', 'ر', 'ز', 'س', 'ش', 'ص', 'ض', 'ط', 'ظ', 'ن') &&
                    !(word.length > charIdx + 3 && word[charIdx + 2] == 'ل'))
                if (hasNextSukunOrShadda || isLamSunLetter) return 's'
            }

            // 5. Warsh badal madd (ءَا as in ءَانِيَةٍ, ءَامَنَ, ءَايَٰت, and naql اٰ as in اٰنِيَةٖۖ): orange ('3')
            if (riwaya == "warsh" && ch == 'ا' && code == '.' && charIdx >= 2 &&
                word[charIdx - 2] == 'ء' && word[charIdx - 1] == '\u064E' &&
                (charIdx + 1 >= word.length || word[charIdx + 1] != '\u0653')
            ) {
                return '3'
            }
            if (riwaya == "warsh" && ch == 'ا' && charIdx == 0 && word.length > 1 && word[1] == '\u0670' && code == '.') {
                return '3'
            }
            // Warsh اُ۬لُاول۪ىٰ / وَالُاول۪ىٰ / الُاولَىٰ: ONLY the badal و (after لُا, NOT conjunction وَ at index 0!) is orange ('3')
            if (riwaya == "warsh" && ch == 'و' && charIdx >= 4 && word.contains("لُاول") && code == '.') {
                return '3'
            }
            // Warsh badal alif in لَلَاخِرَة / الَاخِرَة / بِالَاخِرَة (alif after لَ)
            if (riwaya == "warsh" && ch == 'ا' && charIdx >= 2 && word.contains("لَاخِر") && code == '.') {
                var prevL = charIdx - 1
                while (prevL >= 0 && isCombining(word[prevL])) prevL--
                if (prevL >= 0 && word[prevL] == 'ل') return '3'
            }

            // 6. لِأٓ... (e.g. لِأٓدَمَ, لِأٓيَٰتِنَا): madd/alif is badal orange ('3')
            if (word.contains("لِأٓ") && (ch == 'أ' || ch == '\u0653') && code == '.') {
                return '3'
            }

            // 7. Mid-word alif maqsura (ى) carrying dagger alif (\u0670) (e.g. فَسَوَّىٰهُنَّ p5, أَدۡر۪ىٰكَ p598):
            //    the carrier tooth (ى) is gray ('l') in both Hafs and Warsh.
            if (ch == '\u0649' && charIdx + 1 < word.length && word[charIdx + 1] == '\u0670') {
                var hasFollowingLetter = false
                for (k in (charIdx + 2) until word.length) {
                    val nk = word[k]
                    if (nk == ' ' || nk == '\u202F' || nk == '\u2002' || nk in '\u0660'..'\u0669') break
                    if (nk.code in 0x0621..0x064A || nk == '\u0671' || nk == '\u06D2') {
                        hasFollowingLetter = true
                        break
                    }
                }
                if (hasFollowingLetter) return 'l'
            }

            // 8. Idgham mutajanisayn ذۡت / ذتّ (21 each) and دۡت / دتّ (38 each, e.g. وَمَهَّدتُّ p575): silent gray ('l')
            if ((ch == 'ذ' && code == '.') || (ch == 'د' && (code == '.' || code == 'j'))) {
                var nextIdx = charIdx + 1
                while (nextIdx < word.length && (word[nextIdx] == '\u06E1' || word[nextIdx] == '\u0652')) nextIdx++
                if (nextIdx < word.length && word[nextIdx] == 'ت') {
                    return 'l'
                }
            }

            // 9. Warsh يٓٔ (e.g. اُ۬لۡبَرِيَٓٔةِۖ p598): مد متصل — ي is pink/red ('5')
            if (riwaya == "warsh" && ch == 'ي' && charIdx + 2 < word.length &&
                word[charIdx + 1] == '\u0653' && word[charIdx + 2] == '\u0654' && code == '.'
            ) {
                return '5'
            }

            // 10. Warsh طُوَى (p584 & p312): و is black ('.'), not orange ('3')
            if (riwaya == "warsh" && ch == 'و' && code == '3' && word.contains("طُو")) {
                return '.'
            }

            // 11. Warsh يُدۡرِيكَ (p585 & everywhere): ر is blue ('t') and ي after رِ is orange ('3')
            if (riwaya == "warsh" && word.contains("يُدۡرِيك")) {
                if (ch == 'ر' && code == '.') return 't'
                if (ch == 'ي' && charIdx >= 2 && word[charIdx - 2] == 'ر' && code == '.') return '3'
            }

            // 12. Warsh ر۪ء۪اهُ (p586 & everywhere): badal alif after ء۪ is orange ('3')
            if (riwaya == "warsh" && ch == 'ا' && code == '.' && charIdx >= 2 &&
                word[charIdx - 2] == 'ء' && word[charIdx - 1] == '\u06EA' &&
                word.contains("ر۪ء۪اه")
            ) {
                return '3'
            }

            if (riwaya == "warsh" && ch == 'ل' && code == '.') {
                val prevCtx = word.substring(maxOf(0, charIdx - 4), charIdx)
                val nextCtx = word.substring(charIdx + 1, minOf(word.length, charIdx + 5))
                if (prevCtx.contains('ص') && nextCtx.contains("وٰ")) code = 't'
            }
            if (riwaya == "warsh" && (ch == '\u06D2' || ch == 'ي') && code == '.') {
                val prevCtx = word.substring(maxOf(0, charIdx - 3), charIdx)
                val nextCtx = word.substring(charIdx + 1, minOf(word.length, charIdx + 5))
                if (prevCtx.contains('ش') && (nextCtx.contains('ء') || nextCtx.contains('\u0640') || nextCtx.contains('\u0654'))) code = '3'
            }
            if (riwaya == "warsh" && ch == 'ا' && code == 's') {
                val nextEnd = minOf(word.length, charIdx + 4)
                if ((charIdx == 0 || isFirstWordInLine) && word.substring(charIdx, nextEnd).contains('\u06DF')) code = '.'
            }
            if (riwaya == "warsh" && ch == 'و' && code == '3') {
                if (spec != null && charIdx + 1 < spec.length && spec[charIdx + 1] == 's') code = '.'
            }
            return code
        }

        // For mark layers (1=do, 2=dag, 3=waqf):
        if (layer == 1 && word[charIdx] == '\u06EA') {
            return '.'
        }
        var baseIdx = charIdx
        while (baseIdx > 0 && isCombining(word[baseIdx])) baseIdx--

        if (layer == 3) {
            return if (raw != '.') raw else '.'
        }
        if (layer == 2) {
            val effIdx = resolveDagCharIdx(word, charIdx)
            val effRaw = if (spec != null && effIdx < spec.length) spec[effIdx] else '.'
            if (effRaw == '0') return '.'
            val ch = word[effIdx]
            // Dagger alif (\u0670) directly over alif maqsura (\u0649):
            // - Real madd munfasil ('4', '5', '6', e.g. ٱسۡتَوَىٰٓ إِلَى) keeps its madd color
            // - End-of-word ىٰ / non-madd ىٰٓ (Surah Al-Layl: يَغۡش۪ىٰ, تَجَلّ۪ىٰ, وَٱلۡأُنثَىٰٓ, تَرَدَّىٰٓ, لَشَتّ۪ىٰ, فَهَد۪ىٰ, فَسَوّ۪ىٰ) is black ('.')
            // - Mid-word ىٰ followed by another letter (أَدۡر۪ىٰكَ) is orange ('3')
            if (ch == '\u0670' && effIdx > 0 && word[effIdx - 1] == '\u0649') {
                if (effRaw in charArrayOf('4', '5', '6')) {
                    return effRaw
                }
                var hasFollowingLetter = false
                for (k in (effIdx + 1) until word.length) {
                    val nk = word[k]
                    if (nk == ' ' || nk == '\u202F' || nk == '\u2002' || nk in '\u0660'..'\u0669') break
                    if (nk.code in 0x0621..0x064A || nk == '\u0671' || nk == '\u06D2') {
                        hasFollowingLetter = true
                        break
                    }
                }
                return if (hasFollowingLetter) '3' else '.'
            }
            // Warsh badal madd with naql (e.g. عَيۡنٍ اٰنِيَةٖۖ): initial اٰ is orange ('3')
            if (riwaya == "warsh" && ch == '\u0670' && effIdx == 1 && word[0] == 'ا' && effRaw == '.') {
                return '3'
            }
            if (ch == '\u06E2' || ch == '\u065C') {
                return if (effRaw != '.') effRaw else 'b'
            }
            // Warsh يٓٔ (e.g. اُ۬لۡبَرِيَٓٔةِۖ p598): maddah (\u0653) is pink/red ('5')
            if (riwaya == "warsh" && ch == '\u0653' && effIdx > 0 && effIdx + 1 < word.length &&
                word[effIdx - 1] == 'ي' && word[effIdx + 1] == '\u0654' && effRaw == '.'
            ) {
                return '5'
            }
            var mCode = getEffectiveCode(word, spec, effIdx, "dag")
            if (ch == '\u08F6' && mCode == '.') {
                mCode = getEffectiveCode(word, spec, baseIdx, "dag")
                if (mCode == '.') mCode = '6'
            }
            return mCode
        }
        // layer == 1 (do)
        if (raw != '.') return getEffectiveCode(word, spec, charIdx, "do")
        return colorCodeForGlyph(word, spec, 0, baseIdx, riwaya, isFirstWordInLine, prevWord)
    }

    fun isDagLeftMark(word: String, charIdx: Int): Boolean {
        var baseIdx = charIdx
        while (baseIdx > 0 && isCombining(word[baseIdx])) baseIdx--
        if (word[baseIdx] != 'ك') return false
        var end = baseIdx + 1
        while (end < word.length && isCombining(word[end])) end++
        val cluster = word.substring(baseIdx, end)
        return cluster.contains('\u06EA') && cluster.contains('\u0670')
    }

    fun computeWordClusters(word: String, spec: String?, mode: String, riwaya: String, isFirstWordInLine: Boolean): List<ClusterSpan> {
        val clusters = ArrayList<ClusterSpan>(word.length)
        val n = word.length
        var i = 0
        while (i < n) {
            val start = i
            i++
            while (i < n && isCombining(word[i])) i++
            val cluster = word.substring(start, i)
            var code = getEffectiveCode(word, spec, start, mode)

            if (riwaya == "warsh" && mode == "nd" && word[start] == 'ل' && code == '.') {
                val prevCtx = word.substring(maxOf(0, start - 4), start)
                val nextCtx = word.substring(start + 1, minOf(n, start + 5))
                if (prevCtx.contains('ص') && nextCtx.contains("وٰ")) {
                    code = 't'
                }
            }

            if (mode == "nd" && code == '.' && isAllahMiddleLamTafkhim(word, start)) {
                code = 't'
            }

            if (riwaya == "warsh" && mode == "nd" && word[start] == '\u06D2' && code == '.') {
                val prevCtx = word.substring(maxOf(0, start - 3), start)
                val nextCtx = word.substring(start + 1, minOf(n, start + 5))
                if (prevCtx.contains('ش') && nextCtx.contains('ء')) {
                    code = '3'
                }
            }

            if (riwaya == "warsh" && mode == "nd" && word[start] == 'ا' && code == 's') {
                if ((start == 0 || isFirstWordInLine) && cluster.contains('\u06DF')) {
                    code = '.'
                }
            }

            if (riwaya == "warsh" && mode == "nd" && word[start] == 'و' && code == '3') {
                if (spec != null && start + 1 < spec.length && spec[start + 1] == 's') {
                    code = '.'
                }
            }

            if (mode == "do") {
                for (k in (start + 1) until i) {
                    val ch = word[k]
                    if (ch == '\u0670' || ch == '\u0653' || ch == '\u08F6' || ch == '\u06E5' || ch == '\u06E6' || ch == '\u06E2' || ch == '\u065C' || ch in '\u06D6'..'\u06DC') {
                        continue
                    }
                    val mCode = getEffectiveCode(word, spec, k, mode)
                    if (mCode != '.') code = mCode
                }
            } else if (mode == "dag") {
                code = '.'
                for (k in (start + 1) until i) {
                    val ch = word[k]
                    if (ch == '\u0670' || ch == '\u0653' || ch == '\u08F6' || ch == '\u065A' || ch == '\u06E5' || ch == '\u06E6' || ch == '\u06E2' || ch == '\u065C') {
                        var mCode = getEffectiveCode(word, spec, k, mode)
                        if (ch == '\u06E2' || ch == '\u065C') {
                            mCode = 'b'
                        } else if (ch == '\u08F6' && mCode == '.') {
                            mCode = getEffectiveCode(word, spec, start, mode)
                            if (mCode == '.') mCode = '6'
                        }
                        if (mCode != '.') {
                            code = mCode
                            if (ch == '\u0653' || ch == '\u065A' || ch == '\u06E2' || ch == '\u065C') break
                        }
                    }
                }
            } else if (mode == "waqf") {
                code = '.'
            }

            val dagLeft = (mode == "dag" && word[start] == 'ك' && cluster.contains('\u06EA') && cluster.contains('\u0670'))
            clusters.add(ClusterSpan(start, i, code, dagLeft))
        }

        if (mode == "dag") {
            for (idx in 0 until clusters.size - 2) {
                val c0 = clusters[idx]
                val c1 = clusters[idx + 1]
                val c2 = clusters[idx + 2]
                if (word.substring(c0.start, c0.end).startsWith('ح') &&
                    word.substring(c1.start, c1.end).startsWith('م') &&
                    word.substring(c1.start, c1.end).contains('\u0670') &&
                    word.substring(c2.start, c2.end).startsWith('ن')
                ) {
                    clusters[idx] = c0.copy(code = c1.code)
                    clusters[idx + 2] = c2.copy(code = c1.code)
                }
            }
        }

        return clusters
    }
}
