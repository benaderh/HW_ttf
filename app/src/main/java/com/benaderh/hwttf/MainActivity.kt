package com.benaderh.hwttf

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

class MainActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2
    private lateinit var landscapeRecycler: RecyclerView
    private lateinit var btnRiwaya: Button
    private lateinit var btnTajweed: Button
    private lateinit var btnTheme: Button
    private lateinit var btnPage: Button
    private lateinit var btnSura: Button
    private lateinit var topToolbar: View
    private lateinit var adapter: MushafPagerAdapter
    private lateinit var landscapeAdapter: MushafPagerAdapter
    private lateinit var landscapeManager: androidx.recyclerview.widget.LinearLayoutManager
    private var isLandscape = false

    private var riwaya = "warsh"
    private var tajweed = true
    private var darkMode = false
    private var currentPage = 1

    private val prefs by lazy { getSharedPreferences("mushaf_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        MushafRepository.init(this)
        setContentView(R.layout.activity_main)

        riwaya = prefs.getString("riwaya", "warsh") ?: "warsh"
        tajweed = prefs.getBoolean("tajweed", true)
        darkMode = prefs.getBoolean("darkMode", false)
        currentPage = prefs.getInt("page", 1).coerceIn(1, 604)

        viewPager = findViewById(R.id.viewPager)
        landscapeRecycler = findViewById(R.id.landscapeRecycler)
        btnRiwaya = findViewById(R.id.btnRiwaya)
        btnTajweed = findViewById(R.id.btnTajweed)
        btnTheme = findViewById(R.id.btnTheme)
        btnPage = findViewById(R.id.btnPage)
        btnSura = findViewById(R.id.btnSura)
        topToolbar = findViewById(R.id.topToolbar)

        adapter = MushafPagerAdapter(forLandscape = false)
        landscapeAdapter = MushafPagerAdapter(forLandscape = true)
        viewPager.orientation = ViewPager2.ORIENTATION_HORIZONTAL
        viewPager.adapter = adapter
        viewPager.offscreenPageLimit = 1
        viewPager.setCurrentItem(currentPage - 1, false)

        landscapeManager = androidx.recyclerview.widget.LinearLayoutManager(this, RecyclerView.VERTICAL, false)
        landscapeRecycler.layoutManager = landscapeManager
        landscapeRecycler.adapter = landscapeAdapter
        landscapeRecycler.setHasFixedSize(false)
        landscapeRecycler.setItemViewCacheSize(2)
        landscapeRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isLandscape) return
                val pos = landscapeManager.findFirstVisibleItemPosition()
                if (pos in 0..603 && pos + 1 != currentPage) {
                    currentPage = pos + 1
                    saveState()
                    updateButtons()
                }
            }
        })

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (isLandscape) return
                currentPage = position + 1
                saveState()
                updateButtons()
            }
        })

        applyOrientationLayout(resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)

        btnRiwaya.setOnClickListener {
            riwaya = if (riwaya == "warsh") "hafs" else "warsh"
            saveState()
            updateButtons()
            refreshAllPages()
        }

        btnTajweed.setOnClickListener {
            tajweed = !tajweed
            saveState()
            updateButtons()
            refreshAllPages()
        }

        btnTheme.setOnClickListener {
            darkMode = !darkMode
            saveState()
            updateButtons()
            refreshAllPages()
        }

        btnPage.setOnClickListener { showGoToPageDialog() }
        btnSura.setOnClickListener { showSurahPickerDialog() }
        findViewById<Button>(R.id.btnEdits).setOnClickListener { showEditsBackupDialog() }

        requestImagePermissionIfNeeded()
        updateButtons()
    }

    private var askedAllFilesAccess = false

    private fun hasAllFilesAccess(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else {
            androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    private fun openAllFilesAccessSettings() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            try {
                val intent = android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                }
            }
        } else {
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                102
            )
        }
    }

    private fun requestImagePermissionIfNeeded() {
        val perm = if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(perm), 101)
        }
        if (!hasAllFilesAccess() && !askedAllFilesAccess) {
            askedAllFilesAccess = true
            AlertDialog.Builder(this)
                .setTitle("صلاحية قراءة وكتابة قاعدة البيانات")
                .setMessage("لقراءة وحفظ قاعدة البيانات SQLite في مجلد:\n/storage/emulated/0/QuranHW/\nيرجى تفعيل صلاحية «الوصول إلى جميع الملفات» لهذا التطبيق.")
                .setPositiveButton("فتح الإعدادات") { _, _ -> openAllFilesAccessSettings() }
                .setNegativeButton("لاحقًا", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        // After granting All Files Access, automatically restore QuranHW/mushaf_rules_backup.sqlite if local DB is empty
        if (hasAllFilesAccess() && MushafRepository.getOverrideCount() == 0 && MushafDb.getGlyphRuleCount() == 0) {
            val n = MushafDb.restoreFromExternal(this)
            if (n > 0) {
                val total = MushafRepository.reloadOverridesFromDb(this)
                refreshAllPages()
                android.widget.Toast.makeText(
                    this,
                    "تمت استعادة قاعدة البيانات تلقائيًا ($total تعديل)",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun applyOrientationLayout(landscape: Boolean) {
        isLandscape = landscape
        if (landscape) {
            viewPager.visibility = View.GONE
            landscapeRecycler.visibility = View.VISIBLE
            landscapeManager.scrollToPositionWithOffset(currentPage - 1, 0)
        } else {
            landscapeRecycler.visibility = View.GONE
            viewPager.visibility = View.VISIBLE
            viewPager.setCurrentItem(currentPage - 1, false)
        }
    }

    private fun goToPage(pageNum: Int) {
        val p = pageNum.coerceIn(1, 604)
        currentPage = p
        saveState()
        updateButtons()
        if (isLandscape) {
            landscapeManager.scrollToPositionWithOffset(p - 1, 0)
        } else {
            viewPager.setCurrentItem(p - 1, false)
        }
    }

    private fun refreshAllPages() {
        adapter.notifyDataSetChanged()
        landscapeAdapter.notifyDataSetChanged()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientationLayout(newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        refreshAllPages()
    }

    private fun showEditsBackupDialog() {
        val count = MushafRepository.getOverrideCount()
        val flagCount = MushafRepository.getReviewFlagCount(this)
        val ruleCount = MushafDb.getGlyphRuleCount()
        val options = arrayOf(
            "نسخ التعديلات إلى الحافظة ($count كلمة)",
            "مشاركة ملف التعديلات (JSON)",
            "استيراد تعديلات (لصق JSON)",
            "🚩 نسخ علامات المراجعة ($flagCount علامة)",
            "مسح علامات المراجعة ($flagCount)",
            "🗄️ نسخ قاعدة البيانات SQLite إلى QuranHW ($ruleCount قاعدة)",
            "📥 استعادة قاعدة البيانات SQLite من QuranHW"
        )
        AlertDialog.Builder(this)
            .setTitle("حفظ ونقل ($count) | 🚩 ($flagCount) | SQLite ($ruleCount)")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val json = MushafRepository.exportOverridesJson()
                        val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cb.setPrimaryClip(android.content.ClipData.newPlainText("mushaf_overrides", json))
                        android.widget.Toast.makeText(this, "تم نسخ $count تعديل إلى الحافظة", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    1 -> {
                        val json = MushafRepository.exportOverridesJson()
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_SUBJECT, "mushaf_overrides.json")
                            putExtra(android.content.Intent.EXTRA_TEXT, json)
                        }
                        startActivity(android.content.Intent.createChooser(intent, "مشاركة التعديلات"))
                    }
                    2 -> {
                        val input = EditText(this).apply {
                            hint = "الصق نص JSON هنا"
                        }
                        AlertDialog.Builder(this)
                            .setTitle("استيراد تعديلات")
                            .setView(input)
                            .setPositiveButton("استيراد") { _, _ ->
                                try {
                                    val n = MushafRepository.importOverridesJson(this, input.text.toString())
                                    refreshAllPages()
                                    android.widget.Toast.makeText(this, "تم استيراد $n تعديل بنجاح", android.widget.Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(this, "صيغة JSON غير صالحة", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            .setNegativeButton("إلغاء", null)
                            .show()
                    }
                    3 -> {
                        val txt = MushafRepository.exportReviewFlagsText(this)
                        if (txt.isEmpty()) {
                            android.widget.Toast.makeText(this, "لا توجد علامات مراجعة", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cb.setPrimaryClip(android.content.ClipData.newPlainText("mushaf_review_flags", txt))
                            android.widget.Toast.makeText(this, "تم نسخ $flagCount علامة إلى الحافظة", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    4 -> {
                        MushafRepository.clearReviewFlags(this)
                        android.widget.Toast.makeText(this, "تم مسح علامات المراجعة", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    5 -> {
                        if (!hasAllFilesAccess()) {
                            openAllFilesAccessSettings()
                            android.widget.Toast.makeText(this, "يرجى تفعيل صلاحية الوصول لجميع الملفات أولًا", android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            val path = MushafDb.exportDatabaseToExternal(this)
                            val msg = if (path != null) "تم الحفظ في: $path" else "تعذر الحفظ في مجلد QuranHW"
                            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    6 -> {
                        if (!hasAllFilesAccess()) {
                            openAllFilesAccessSettings()
                            android.widget.Toast.makeText(this, "يرجى تفعيل صلاحية الوصول لجميع الملفات أولًا", android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            val n = MushafDb.restoreFromExternal(this)
                            if (n >= 0) {
                                val total = MushafRepository.reloadOverridesFromDb(this)
                                refreshAllPages()
                                android.widget.Toast.makeText(this, "تمت الاستعادة بنجاح ($total تعديل)", android.widget.Toast.LENGTH_LONG).show()
                            } else {
                                android.widget.Toast.makeText(this, "لم يُعثر على QuranHW/mushaf_rules_backup.sqlite", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun saveState() {
        prefs.edit()
            .putString("riwaya", riwaya)
            .putBoolean("tajweed", tajweed)
            .putBoolean("darkMode", darkMode)
            .putInt("page", currentPage)
            .apply()
    }

    private fun updateButtons() {
        btnRiwaya.text = if (riwaya == "warsh") "ورش" else "حفص"
        btnTajweed.text = if (tajweed) "تجويد ملون" else "خط محايد"
        btnTheme.text = if (darkMode) "ليلي" else "نهاري"
        btnPage.text = "ص $currentPage / 604"
    }

    private fun showGoToPageDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentPage.toString())
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("الانتقال إلى الصفحة (1 - 604)")
            .setView(input)
            .setPositiveButton("انتقال") { _, _ ->
                val p = input.text.toString().toIntOrNull()?.coerceIn(1, 604) ?: currentPage
                goToPage(p)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showSurahPickerDialog() {
        val suras = MushafRepository.getSuras()
        val labels = suras.map { "${it.sura}. ${it.name} (ص ${it.page})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("فهرس السور")
            .setItems(labels) { _, which ->
                val targetPage = suras[which].page.coerceIn(1, 604)
                goToPage(targetPage)
            }
            .show()
    }

    inner class MushafPagerAdapter(private val forLandscape: Boolean) : RecyclerView.Adapter<MushafPagerAdapter.PageHolder>() {
        inner class PageHolder(
            val container: View,
            val pageView: MushafPageView
        ) : RecyclerView.ViewHolder(container)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val pv = MushafPageView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    if (forLandscape) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
                )
                setOnClickListener {
                    topToolbar.visibility = if (topToolbar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                onWordLongClick = { hit ->
                    requestImagePermissionIfNeeded()
                    LineCompareDialog.show(
                        context = this@MainActivity,
                        riwaya = riwaya,
                        page = page,
                        tajweed = tajweed,
                        darkMode = darkMode,
                        hit = hit,
                        onPageChanged = { newPage ->
                            goToPage(newPage)
                        }
                    ) {
                        refreshAllPages()
                    }
                }
            }
            if (forLandscape) {
                return PageHolder(pv, pv)
            }
            val sv = androidx.core.widget.NestedScrollView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isFillViewport = true
                addView(pv)
            }
            return PageHolder(sv, pv)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            holder.pageView.riwaya = riwaya
            holder.pageView.tajweed = tajweed
            holder.pageView.darkMode = darkMode
            holder.pageView.page = position + 1
            (holder.container as? androidx.core.widget.NestedScrollView)?.scrollTo(0, 0)
        }

        override fun getItemCount(): Int = 604
    }
}
