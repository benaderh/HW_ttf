package com.benaderh.hwttf

data class SurahInfo(
    val number: Int,
    val isMakki: Boolean,
    val ayahCount: Int
)

object SurahMeta {
    // 1..114: (isMakki, ayahCount)
    private val DATA = arrayOf(
        Pair(true, 7),    // 1 الفاتحة
        Pair(false, 286), // 2 البقرة
        Pair(false, 200), // 3 آل عمران
        Pair(false, 176), // 4 النساء
        Pair(false, 120), // 5 المائدة
        Pair(true, 165),  // 6 الأنعام
        Pair(true, 206),  // 7 الأعراف
        Pair(false, 75),  // 8 الأنفال
        Pair(false, 129), // 9 التوبة
        Pair(true, 109),  // 10 يونس
        Pair(true, 123),  // 11 هود
        Pair(true, 111),  // 12 يوسف
        Pair(false, 43),  // 13 الرعد
        Pair(true, 52),   // 14 إبراهيم
        Pair(true, 99),   // 15 الحجر
        Pair(true, 128),  // 16 النحل
        Pair(true, 111),  // 17 الإسراء
        Pair(true, 110),  // 18 الكهف
        Pair(true, 98),   // 19 مريم
        Pair(true, 135),  // 20 طه
        Pair(true, 112),  // 21 الأنبياء
        Pair(false, 78),  // 22 الحج
        Pair(true, 118),  // 23 المؤمنون
        Pair(false, 64),  // 24 النور
        Pair(true, 77),   // 25 الفرقان
        Pair(true, 227),  // 26 الشعراء
        Pair(true, 93),   // 27 النمل
        Pair(true, 88),   // 28 القصص
        Pair(true, 69),   // 29 العنكبوت
        Pair(true, 60),   // 30 الروم
        Pair(true, 34),   // 31 لقمان
        Pair(true, 30),   // 32 السجدة
        Pair(false, 73),  // 33 الأحزاب
        Pair(true, 54),   // 34 سبأ
        Pair(true, 45),   // 35 فاطر
        Pair(true, 83),   // 36 يس
        Pair(true, 182),  // 37 الصافات
        Pair(true, 88),   // 38 ص
        Pair(true, 75),   // 39 الزمر
        Pair(true, 85),   // 40 غافر
        Pair(true, 54),   // 41 فصلت
        Pair(true, 53),   // 42 الشورى
        Pair(true, 89),   // 43 الزخرف
        Pair(true, 59),   // 44 الدخان
        Pair(true, 37),   // 45 الجاثية
        Pair(true, 35),   // 46 الأحقاف
        Pair(false, 38),  // 47 محمد
        Pair(false, 29),  // 48 الفتح
        Pair(false, 18),  // 49 الحجرات
        Pair(true, 45),   // 50 ق
        Pair(true, 60),   // 51 الذاريات
        Pair(true, 49),   // 52 الطور
        Pair(true, 62),   // 53 النجم
        Pair(true, 55),   // 54 القمر
        Pair(false, 78),  // 55 الرحمن
        Pair(true, 96),   // 56 الواقعة
        Pair(false, 29),  // 57 الحديد
        Pair(false, 22),  // 58 المجادلة
        Pair(false, 24),  // 59 الحشر
        Pair(false, 13),  // 60 الممتحنة
        Pair(false, 14),  // 61 الصف
        Pair(false, 11),  // 62 الجمعة
        Pair(false, 11),  // 63 المنافقون
        Pair(false, 18),  // 64 التغابن
        Pair(false, 12),  // 65 الطلاق
        Pair(false, 12),  // 66 التحريم
        Pair(true, 30),   // 67 الملك
        Pair(true, 52),   // 68 القلم
        Pair(true, 52),   // 69 الحاقة
        Pair(true, 44),   // 70 المعارج
        Pair(true, 28),   // 71 نوح
        Pair(true, 28),   // 72 الجن
        Pair(true, 20),   // 73 المزمل
        Pair(true, 56),   // 74 المدثر
        Pair(true, 40),   // 75 القيامة
        Pair(false, 31),  // 76 الإنسان
        Pair(true, 50),   // 77 المرسلات
        Pair(true, 40),   // 78 النبأ
        Pair(true, 46),   // 79 النازعات
        Pair(true, 42),   // 80 عبس
        Pair(true, 29),   // 81 التكوير
        Pair(true, 19),   // 82 الانفطار
        Pair(true, 36),   // 83 المطففين
        Pair(true, 25),   // 84 الانشقاق
        Pair(true, 22),   // 85 البروج
        Pair(true, 17),   // 86 الطارق
        Pair(true, 19),   // 87 الأعلى
        Pair(true, 26),   // 88 الغاشية
        Pair(true, 30),   // 89 الفجر
        Pair(true, 20),   // 90 البلد
        Pair(true, 15),   // 91 الشمس
        Pair(true, 21),   // 92 الليل
        Pair(true, 11),   // 93 الضحى
        Pair(true, 8),    // 94 الشرح
        Pair(true, 8),    // 95 التين
        Pair(true, 19),   // 96 العلق
        Pair(true, 5),    // 97 القدر
        Pair(false, 8),   // 98 البينة
        Pair(false, 8),   // 99 الزلزلة
        Pair(true, 11),   // 100 العاديات
        Pair(true, 11),   // 101 القارعة
        Pair(true, 8),    // 102 التكاثر
        Pair(true, 3),    // 103 العصر
        Pair(true, 9),    // 104 الهمزة
        Pair(true, 5),    // 105 الفيل
        Pair(true, 4),    // 106 قريش
        Pair(true, 7),    // 107 الماعون
        Pair(true, 3),    // 108 الكوثر
        Pair(true, 6),    // 109 الكافرون
        Pair(false, 3),   // 110 النصر
        Pair(true, 5),    // 111 المسد
        Pair(true, 4),    // 112 الإخلاص
        Pair(true, 5),    // 113 الفلق
        Pair(true, 6)     // 114 الناس
    )

    fun get(suraNum: Int?): SurahInfo? {
        if (suraNum == null || suraNum !in 1..114) return null
        val (makki, ayahs) = DATA[suraNum - 1]
        return SurahInfo(suraNum, makki, ayahs)
    }
}
