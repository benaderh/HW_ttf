package com.benaderh.hwttf

import android.content.Context
import android.graphics.Typeface
import org.json.JSONObject

data class MushafLine(
    val line: Int,
    val type: String, // "s", "b", "a"
    val text: String,
    val sura: Int?,
    val spec: String?
)

data class SuraEntry(
    val sura: Int,
    val page: Int,
    val name: String
)

data class FontBundle(
    val base: Typeface,
    val nd: Typeface,
    val doFont: Typeface,
    val dag: Typeface,
    val waqf: Typeface
)

data class ShapedGlyph(
    val layer: Int,
    val gid: Int,
    val cluster: Int,
    val gx: Int,
    val gy: Int
)

data class ShapedWord(
    val totalAdv: Int,
    val glyphs: Array<ShapedGlyph>
)

object MushafRepository {
    private var hafsPages: Map<Int, List<MushafLine>>? = null
    private var warshPages: Map<Int, List<MushafLine>>? = null
    private var suraList: List<SuraEntry>? = null
    private var hafsFonts: FontBundle? = null
    private var warshFonts: FontBundle? = null
    private var hafsShaped: HashMap<String, ShapedWord>? = null
    private var warshShaped: HashMap<String, ShapedWord>? = null

    fun init(context: Context) {
        if (hafsPages != null) return
        val am = context.assets
        hafsFonts = FontBundle(
            base = Typeface.createFromAsset(am, "hafs.ttf"),
            nd = Typeface.createFromAsset(am, "hafs_nd.ttf"),
            doFont = Typeface.createFromAsset(am, "hafs_do.ttf"),
            dag = Typeface.createFromAsset(am, "hafs_dag.ttf"),
            waqf = Typeface.createFromAsset(am, "hafs_waqf.ttf")
        )
        warshFonts = FontBundle(
            base = Typeface.createFromAsset(am, "warsh.ttf"),
            nd = Typeface.createFromAsset(am, "warsh_nd.ttf"),
            doFont = Typeface.createFromAsset(am, "warsh_do.ttf"),
            dag = Typeface.createFromAsset(am, "warsh_dag.ttf"),
            waqf = Typeface.createFromAsset(am, "warsh_waqf.ttf")
        )

        val jsonStr = am.open("mushaf_data.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(jsonStr)
        hafsPages = parseRiwayaPages(root.getJSONObject("hafs"))
        warshPages = parseRiwayaPages(root.getJSONObject("warsh"))

        val surasArr = root.getJSONArray("suras")
        val list = ArrayList<SuraEntry>(surasArr.length())
        for (i in 0 until surasArr.length()) {
            val obj = surasArr.getJSONObject(i)
            list.add(
                SuraEntry(
                    sura = obj.getInt("sura"),
                    page = obj.getInt("page"),
                    name = obj.getString("name")
                )
            )
        }
        suraList = list
        TtfGlyphCache.init(am)
        hafsShaped = loadShapedBin(am.open("shaped_hafs.bin"))
        warshShaped = loadShapedBin(am.open("shaped_warsh.bin"))
        MushafDb.init(context)
        loadOverrides(context)
    }

    private fun loadShapedBin(stream: java.io.InputStream): HashMap<String, ShapedWord> {
        val bytes = stream.use { it.readBytes() }
        val bb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val wordCount = bb.int
        val map = HashMap<String, ShapedWord>(wordCount)
        for (w in 0 until wordCount) {
            val wLen = bb.short.toInt() and 0xFFFF
            val totalAdv = bb.int
            val gCount = bb.short.toInt() and 0xFFFF
            val strBytes = ByteArray(wLen)
            bb.get(strBytes)
            val word = String(strBytes, Charsets.UTF_8)
            val glyphs = Array(gCount) {
                val layer = bb.get().toInt() and 0xFF
                val gid = bb.short.toInt() and 0xFFFF
                val cluster = bb.short.toInt() and 0xFFFF
                val gx = bb.short.toInt()
                val gy = bb.short.toInt()
                ShapedGlyph(layer, gid, cluster, gx, gy)
            }
            map[word] = ShapedWord(totalAdv, glyphs)
        }
        return map
    }

    fun getShapedWord(riwaya: String, word: String): ShapedWord? {
        return (if (riwaya == "hafs") hafsShaped else warshShaped)?.get(word)
    }

    private fun parseRiwayaPages(obj: JSONObject): Map<Int, List<MushafLine>> {
        val map = HashMap<Int, List<MushafLine>>(604)
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val arr = obj.getJSONArray(key)
            val lines = ArrayList<MushafLine>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                lines.add(
                    MushafLine(
                        line = item.getInt("l"),
                        type = item.getString("t"),
                        text = item.getString("x"),
                        sura = if (item.has("s")) item.getInt("s") else null,
                        spec = if (item.has("j")) item.getString("j") else null
                    )
                )
            }
            map[key.toInt()] = lines
        }
        return map
    }

    data class WordOverride(
        val text: String,
        val spec: String,
        val dx: IntArray? = null,
        val dy: IntArray? = null
    )

    private const val OVERRIDES_FILE = "mushaf_overrides.json"
    private val overrides = HashMap<String, WordOverride>()

    private fun overrideKey(riwaya: String, page: Int, lineIdx: Int, wordIdx: Int): String =
        "$riwaya:$page:$lineIdx:$wordIdx"

    fun getWordOverride(riwaya: String, page: Int, lineIdx: Int, wordIdx: Int): WordOverride? =
        overrides[overrideKey(riwaya, page, lineIdx, wordIdx)]

    fun getOverrideCount(): Int = overrides.size

    private fun jsonArrayToIntArray(arr: org.json.JSONArray?): IntArray? {
        if (arr == null) return null
        return IntArray(arr.length()) { arr.getInt(it) }
    }

    private fun intArrayToJsonArray(arr: IntArray?): org.json.JSONArray? {
        if (arr == null || arr.all { it == 0 }) return null
        val ja = org.json.JSONArray()
        for (v in arr) ja.put(v)
        return ja
    }

    fun reloadOverridesFromDb(context: Context): Int {
        loadOverrides(context)
        return overrides.size
    }

    private fun overrideToJson(v: WordOverride): String {
        val obj = JSONObject()
        obj.put("t", v.text)
        obj.put("s", v.spec)
        intArrayToJsonArray(v.dx)?.let { obj.put("dx", it) }
        intArrayToJsonArray(v.dy)?.let { obj.put("dy", it) }
        return obj.toString()
    }

    private fun loadOverrides(context: Context) {
        overrides.clear()
        // 1. Load directly from SQLite (survives uninstall via QuranHW/mushaf_rules_backup.sqlite)
        val dbMap = MushafDb.loadAllWordOverridesJson()
        for ((k, vStr) in dbMap) {
            try {
                val obj = JSONObject(vStr)
                overrides[k] = WordOverride(
                    text = obj.getString("t"),
                    spec = obj.getString("s"),
                    dx = jsonArrayToIntArray(obj.optJSONArray("dx")),
                    dy = jsonArrayToIntArray(obj.optJSONArray("dy"))
                )
            } catch (_: Exception) {
            }
        }

        // 2. Automatic one-time migration from legacy mushaf_overrides.json (keeps all already-reviewed pages 1–10!)
        val file = java.io.File(context.filesDir, OVERRIDES_FILE)
        if (file.exists()) {
            var migrated = 0
            try {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = root.getJSONObject(k)
                    val ov = WordOverride(
                        text = obj.getString("t"),
                        spec = obj.getString("s"),
                        dx = jsonArrayToIntArray(obj.optJSONArray("dx")),
                        dy = jsonArrayToIntArray(obj.optJSONArray("dy"))
                    )
                    if (!overrides.containsKey(k)) {
                        overrides[k] = ov
                        MushafDb.saveWordOverrideJson(context, k, overrideToJson(ov), backup = false)
                        migrated++
                    }
                }
                if (migrated > 0) {
                    MushafDb.exportDatabaseToExternal(context)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun exportOverridesJson(): String {
        val root = JSONObject()
        for ((k, v) in overrides) {
            val obj = JSONObject()
            obj.put("t", v.text)
            obj.put("s", v.spec)
            intArrayToJsonArray(v.dx)?.let { obj.put("dx", it) }
            intArrayToJsonArray(v.dy)?.let { obj.put("dy", it) }
            root.put(k, obj)
        }
        return root.toString()
    }

    fun importOverridesJson(context: Context, jsonStr: String): Int {
        val root = JSONObject(jsonStr)
        val keys = root.keys()
        var imported = 0
        while (keys.hasNext()) {
            val k = keys.next()
            val obj = root.getJSONObject(k)
            overrides[k] = WordOverride(
                text = obj.getString("t"),
                spec = obj.getString("s"),
                dx = jsonArrayToIntArray(obj.optJSONArray("dx")),
                dy = jsonArrayToIntArray(obj.optJSONArray("dy"))
            )
            imported++
        }
        persistOverrides(context)
        return imported
    }

    private fun persistOverrides(context: Context) {
        // Fast single SQLite transaction + background external backup (never blocks the UI thread)
        val batch = HashMap<String, String>(overrides.size)
        for ((k, v) in overrides) {
            batch[k] = overrideToJson(v)
        }
        MushafDb.saveWordOverridesBatch(context, batch)
        try {
            java.io.File(context.filesDir, OVERRIDES_FILE).writeText(exportOverridesJson(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun isTrailingNonWordChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x06D6..0x06DC) || code == 0x06DF || code == 0x06E9 ||
            code == 0x2002 || code == 0x202F || (code in 0x0660..0x0669)
    }

    fun stripWaqfMarks(s: String): String {
        var end = s.length
        while (end > 0 && isTrailingNonWordChar(s[end - 1])) {
            end--
        }
        return s.substring(0, end)
    }

    fun saveWordOverride(
        context: Context,
        riwaya: String,
        fromPage: Int,
        fromLineIdx: Int,
        fromWordIdx: Int,
        origWordCore: String,
        newText: String,
        newSpec: String,
        newDx: IntArray?,
        newDy: IntArray?,
        applyForward: Boolean
    ): Int {
        val origKey = overrideKey(riwaya, fromPage, fromLineIdx, fromWordIdx)
        val cleanDx = if (newDx != null && newDx.any { it != 0 }) newDx.copyOf() else null
        val cleanDy = if (newDy != null && newDy.any { it != 0 }) newDy.copyOf() else null
        overrides[origKey] = WordOverride(newText, newSpec, cleanDx, cleanDy)
        var count = 1

        if (applyForward) {
            val targetCore = stripWaqfMarks(origWordCore)
            val baseOrigCore = getPageLines(riwaya, fromPage).getOrNull(fromLineIdx)?.let { line ->
                val norm = MushafTajweed.normalizeText(line.text, line.spec, riwaya)
                norm.text.split(" ").getOrNull(fromWordIdx)?.let { stripWaqfMarks(it) }
            }
            val newCore = stripWaqfMarks(newText)
            val newCoreSpec = if (newSpec.length >= newCore.length) newSpec.substring(0, newCore.length) else newSpec.padEnd(newCore.length, '.')
            for (p in fromPage..604) {
                val pLines = getPageLines(riwaya, p)
                for (li in pLines.indices) {
                    val line = pLines[li]
                    if (line.type == "s") continue
                    val norm = MushafTajweed.normalizeText(line.text, line.spec, riwaya)
                    val words = norm.text.split(" ")
                    for (wi in words.indices) {
                        if (p == fromPage && (li < fromLineIdx || (li == fromLineIdx && wi <= fromWordIdx))) {
                            continue
                        }
                        val k = overrideKey(riwaya, p, li, wi)
                        val existing = overrides[k]
                        val curWord = existing?.text ?: words[wi]
                        val curCore = stripWaqfMarks(curWord)
                        val rawCore = stripWaqfMarks(words[wi])
                        if (curCore == targetCore || (baseOrigCore != null && rawCore == baseOrigCore)) {
                            val trailing = curWord.substring(curCore.length)
                            val trailingSpec = ".".repeat(trailing.length)
                            val fullLen = newCore.length + trailing.length
                            val fwdDx = cleanDx?.let { IntArray(fullLen) { idx -> if (idx < it.size) it[idx] else 0 } }
                            val fwdDy = cleanDy?.let { IntArray(fullLen) { idx -> if (idx < it.size) it[idx] else 0 } }
                            overrides[k] = WordOverride(newCore + trailing, newCoreSpec + trailingSpec, fwdDx, fwdDy)
                            count++
                        }
                    }
                }
            }
        }
        persistOverrides(context)
        return count
    }

    data class ColorRule(
        val targetChar: Char,
        val prevChar: Char,
        val nextIsEnd: Boolean,
        val oldCode: Char,
        val nextWordFirstLetter: Char,
        val newCode: Char
    )

    fun firstBaseLetterOf(word: String?): Char {
        if (word.isNullOrEmpty()) return '\u0000'
        for (ch in word) {
            if (!MushafTajweed.isCombiningMark(ch) && !isTrailingNonWordChar(ch)) {
                return ch
            }
        }
        return '\u0000'
    }

    private fun nextWordFirstBaseLetter(riwaya: String, p: Int, li: Int, wi: Int, wordsOnLine: List<String>): Char {
        if (wi + 1 < wordsOnLine.size) {
            val next = firstBaseLetterOf(wordsOnLine[wi + 1])
            if (next != '\u0000') return next
        }
        val pLines = getPageLines(riwaya, p)
        if (li + 1 < pLines.size && pLines[li + 1].type != "s") {
            val normNext = MushafTajweed.normalizeText(pLines[li + 1].text, pLines[li + 1].spec, riwaya)
            return firstBaseLetterOf(normNext.text.split(" ").firstOrNull())
        }
        if (p + 1 <= 604) {
            val npLines = getPageLines(riwaya, p + 1)
            val firstLine = npLines.firstOrNull { it.type != "s" }
            if (firstLine != null) {
                val normNext = MushafTajweed.normalizeText(firstLine.text, firstLine.spec, riwaya)
                return firstBaseLetterOf(normNext.text.split(" ").firstOrNull())
            }
        }
        return '\u0000'
    }

    private fun hasFollowingBaseLetter(word: String, idx: Int): Boolean {
        for (k in (idx + 1) until word.length) {
            val ch = word[k]
            if (!MushafTajweed.isCombiningMark(ch) && !isTrailingNonWordChar(ch)) {
                return true
            }
        }
        return false
    }

    fun getNextWordFirstLetter(riwaya: String, page: Int, lineIdx: Int, wordIdx: Int): Char {
        val line = getPageLines(riwaya, page).getOrNull(lineIdx) ?: return '\u0000'
        val norm = MushafTajweed.normalizeText(line.text, line.spec, riwaya)
        return nextWordFirstBaseLetter(riwaya, page, lineIdx, wordIdx, norm.text.split(" "))
    }

    fun applyColorRulesForward(
        context: Context,
        riwaya: String,
        fromPage: Int,
        fromLineIdx: Int,
        fromWordIdx: Int,
        rules: List<ColorRule>
    ): Int {
        if (rules.isEmpty()) return 0
        var updatedWords = 0
        for (p in fromPage..604) {
            val pLines = getPageLines(riwaya, p)
            for (li in pLines.indices) {
                val line = pLines[li]
                if (line.type == "s") continue
                val norm = MushafTajweed.normalizeText(line.text, line.spec, riwaya)
                val words = norm.text.split(" ")
                val rawSpecs = if (norm.spec != null) {
                    val list = ArrayList<String>(words.size)
                    var start = 0
                    for (i in norm.text.indices) {
                        if (norm.text[i] == ' ') {
                            list.add(if (start < norm.spec.length) norm.spec.substring(start, minOf(i, norm.spec.length)) else "")
                            start = i + 1
                        }
                    }
                    list.add(if (start < norm.spec.length) norm.spec.substring(start, minOf(norm.text.length, norm.spec.length)) else "")
                    list
                } else null

                for (wi in words.indices) {
                    if (p == fromPage && (li < fromLineIdx || (li == fromLineIdx && wi <= fromWordIdx))) {
                        continue
                    }
                    val k = overrideKey(riwaya, p, li, wi)
                    val existing = overrides[k]
                    val curWord = existing?.text ?: words[wi]
                    if (curWord.isEmpty()) continue
                    val baseSpec = existing?.spec ?: rawSpecs?.getOrNull(wi) ?: ".".repeat(curWord.length)
                    val specArr = if (baseSpec.length >= curWord.length) {
                        baseSpec.substring(0, curWord.length).toCharArray()
                    } else {
                        baseSpec.padEnd(curWord.length, '.').toCharArray()
                    }
                    var nextLetter: Char? = null
                    var changed = false
                    for (ci in curWord.indices) {
                        val ch = curWord[ci]
                        val prev = if (ci > 0) curWord[ci - 1] else '\u0000'
                        val isEnd = !hasFollowingBaseLetter(curWord, ci)
                        val curCode = if (specArr[ci] == '0') '.' else specArr[ci]
                        for (rule in rules) {
                            if (ch == rule.targetChar && prev == rule.prevChar && isEnd == rule.nextIsEnd) {
                                val expectedOld = if (rule.oldCode == '0') '.' else rule.oldCode
                                if (curCode != expectedOld) continue
                                if (rule.nextIsEnd && rule.nextWordFirstLetter != '\u0000') {
                                    if (nextLetter == null) {
                                        nextLetter = nextWordFirstBaseLetter(riwaya, p, li, wi, words)
                                    }
                                    if (nextLetter != rule.nextWordFirstLetter) continue
                                }
                                if (specArr[ci] != rule.newCode) {
                                    specArr[ci] = rule.newCode
                                    changed = true
                                }
                            }
                        }
                    }
                    if (changed) {
                        overrides[k] = WordOverride(curWord, String(specArr), existing?.dx, existing?.dy)
                        updatedWords++
                    }
                }
            }
        }
        if (updatedWords > 0) persistOverrides(context)
        return updatedWords
    }

    fun clearWordOverride(context: Context, riwaya: String, page: Int, lineIdx: Int, wordIdx: Int) {
        val k = overrideKey(riwaya, page, lineIdx, wordIdx)
        overrides.remove(k)
        MushafDb.deleteWordOverrideJson(context, k)
        persistOverrides(context)
    }

    // --- Quick Review Flags (mushaf_review_flags.json) ---
    private const val FLAGS_FILE = "mushaf_review_flags.json"
    private val reviewFlags = ArrayList<JSONObject>()
    private var flagsLoaded = false

    private fun ensureFlagsLoaded(context: Context) {
        if (flagsLoaded) return
        flagsLoaded = true
        try {
            val f = java.io.File(context.filesDir, FLAGS_FILE)
            if (f.exists()) {
                val arr = org.json.JSONArray(f.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) reviewFlags.add(arr.getJSONObject(i))
            }
        } catch (_: Exception) {
        }
    }

    private fun persistFlags(context: Context) {
        try {
            val arr = org.json.JSONArray()
            for (obj in reviewFlags) arr.put(obj)
            java.io.File(context.filesDir, FLAGS_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun addReviewFlag(context: Context, riwaya: String, page: Int, lineNum: Int, wordIdx: Int, word: String, note: String) {
        ensureFlagsLoaded(context)
        val obj = JSONObject()
            .put("r", riwaya)
            .put("p", page)
            .put("l", lineNum)
            .put("wi", wordIdx)
            .put("w", word)
            .put("n", note)
        reviewFlags.add(obj)
        persistFlags(context)
    }

    fun getReviewFlagCount(context: Context): Int {
        ensureFlagsLoaded(context)
        return reviewFlags.size
    }

    fun exportReviewFlagsText(context: Context): String {
        ensureFlagsLoaded(context)
        if (reviewFlags.isEmpty()) return ""
        val sb = StringBuilder()
        for ((idx, obj) in reviewFlags.withIndex()) {
            val r = if (obj.optString("r") == "hafs") "حفص" else "ورش"
            sb.append("${idx + 1}. [$r ص${obj.optInt("p")} س${obj.optInt("l")} ك${obj.optInt("wi") + 1}] ")
            sb.append(obj.optString("w"))
            sb.append(" — ")
            sb.append(obj.optString("n"))
            sb.append('\n')
        }
        return sb.toString().trim()
    }

    fun clearReviewFlags(context: Context) {
        ensureFlagsLoaded(context)
        reviewFlags.clear()
        persistFlags(context)
    }

    fun getPageLines(riwaya: String, page: Int): List<MushafLine> {
        return (if (riwaya == "hafs") hafsPages else warshPages)?.get(page) ?: emptyList()
    }

    fun getSuras(): List<SuraEntry> = suraList ?: emptyList()

    fun getFonts(riwaya: String): FontBundle {
        return (if (riwaya == "hafs") hafsFonts else warshFonts)!!
    }
}
