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

object MushafRepository {
    private var hafsPages: Map<Int, List<MushafLine>>? = null
    private var warshPages: Map<Int, List<MushafLine>>? = null
    private var suraList: List<SuraEntry>? = null
    private var hafsFonts: FontBundle? = null
    private var warshFonts: FontBundle? = null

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
        val list = ArrayList<SuraEntry>(surasArr.length() + 1)
        list.add(SuraEntry(sura = 0, page = 0, name = "صفحة الاختبار والقياس"))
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

    fun getPageLines(riwaya: String, page: Int): List<MushafLine> {
        if (page == 0) return getCalibrationLines(riwaya)
        return (if (riwaya == "hafs") hafsPages else warshPages)?.get(page) ?: emptyList()
    }

    private fun getCalibrationLines(riwaya: String): List<MushafLine> {
        return if (riwaya == "hafs") {
            listOf(
                MushafLine(1, "s", "صفحة الاختبار والقياس", 2, null),
                MushafLine(2, "b", "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ", 2, "................lttt....2....lttt..3.."),
                MushafLine(3, "a", "الٓمٓ ١ ذَٰلِكَ ٱلۡكِتَٰبُ لَا رَيۡبَۛ فِيهِۛ هُدٗى", null, ".6666.....2............2.......tt........3.......n."),
                MushafLine(4, "a", "ٱلصَّلَوٰةَ وَبِٱلۡأٓخِرَةِ أُوْلَٰٓئِكَ عَلَىٰ", null, ".lttt..s2......s....tt......ss..55..........."),
                MushafLine(5, "a", "سَوَآءٌ عَلَيۡهِمۡ إِلَّآ أَلَآ قَالُوٓاْ إِنَّا", null, "..55..............44....44....44ss...ggg."),
                MushafLine(6, "a", "يَجۡعَلُونَ ظُلُمَٰتٞ وَرَعۡدٞ وَبَرۡقٞ صُمُّۢ", null, "..kk.......tt....2.n.ggtt...n.gg..tttn..gggb"),
                MushafLine(7, "a", "مُحِيطُۢ بِٱلۡكَٰفِرِينَ ١٩ تَجۡعَلُواْ فَلَا نَزَّلۡنَا", null, "....t.b...s....2....3.....kk................"),
                MushafLine(8, "a", "ذَهَبَ ٱللَّهُ مَرَضٞ فَزَادَهُمُ ٱللَّهُ", null, "..............ttti..............."),
                MushafLine(9, "a", "كَصَيِّبٖ مِّنَ شَيۡءٖ ٱعۡبُدُواْ وَٱلۡحِجَارَةُۖ", null, ".....nnn.gg................................")
            )
        } else {
            listOf(
                MushafLine(1, "s", "صفحة الاختبار والقياس", 2, null),
                MushafLine(2, "b", "بِسۡمِ اِ۬للَّهِ اِ۬لرَّحۡمَٰنِ اِ۬لرَّحِيمِ", 2, "....................lttt....2......lttt....."),
                MushafLine(3, "a", "أَلَࣶمِّٓۖ ذَٰلِكَ اَ۬لۡكِتَٰبُ لَا رَيۡبَۖ فِيهِ هُدٗى", null, "..66.6666....2..............2.......tt33.............n."),
                MushafLine(4, "a", "اَ۬لصَّلَوٰةَ وَبِالَاخِرَةِ أُوْلَٰٓئِكَ عَلَىٰ", null, "...lttt..s2...3tt.......ss..55..........."),
                MushafLine(5, "a", "سَوَآءٌ عَلَيۡهِمُۥٓ إِلَّآ أَلَآ قَالُوٓاْ إِنَّا", null, "..55......44...44....44ss...44ss...ggg."),
                MushafLine(6, "a", "يَجۡعَلُونَ ظُلُمَٰتٞ وَرَعۡدٞ وَبَرۡقٞۖ صُمُّۢ", null, "..kk.......tt....2.n.ggtt...n.gg..tttn..gggb"),
                MushafLine(7, "a", "مُحِيطُۢ بِالۡكٰ۪فِرِينَۖ تَجۡعَلُواْ فَلَا نَزَّلۡنَا", null, "....t.b...s....2....3.....kk................"),
                MushafLine(8, "a", "ذَهَبَ اَ۬للَّهُ مَرَضٞۖ فَزَادَهُمُ اُ۬للَّهُ", null, "................ttti..............."),
                MushafLine(9, "a", "كَصَيِّبٖ مِّنَ شَےۡءٖ اُ۟عۡبُدُواْ وَالۡحِجَارَةُۖ", null, ".....nnn.gg.....3....s..................")
            )
        }
    }

    fun getSuras(): List<SuraEntry> = suraList ?: emptyList()

    fun getFonts(riwaya: String): FontBundle {
        return (if (riwaya == "hafs") hafsFonts else warshFonts)!!
    }
}
