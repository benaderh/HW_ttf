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
    private lateinit var btnRiwaya: Button
    private lateinit var btnTajweed: Button
    private lateinit var btnTheme: Button
    private lateinit var btnPage: Button
    private lateinit var btnSura: Button
    private lateinit var topToolbar: View
    private lateinit var adapter: MushafPagerAdapter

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
        btnRiwaya = findViewById(R.id.btnRiwaya)
        btnTajweed = findViewById(R.id.btnTajweed)
        btnTheme = findViewById(R.id.btnTheme)
        btnPage = findViewById(R.id.btnPage)
        btnSura = findViewById(R.id.btnSura)
        topToolbar = findViewById(R.id.topToolbar)

        adapter = MushafPagerAdapter()
        viewPager.orientation = if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            ViewPager2.ORIENTATION_VERTICAL
        } else {
            ViewPager2.ORIENTATION_HORIZONTAL
        }
        viewPager.adapter = adapter
        viewPager.offscreenPageLimit = 1
        viewPager.setCurrentItem(currentPage - 1, false)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentPage = position + 1
                saveState()
                updateButtons()
            }
        })

        btnRiwaya.setOnClickListener {
            riwaya = if (riwaya == "warsh") "hafs" else "warsh"
            saveState()
            updateButtons()
            adapter.notifyDataSetChanged()
        }

        btnTajweed.setOnClickListener {
            tajweed = !tajweed
            saveState()
            updateButtons()
            adapter.notifyDataSetChanged()
        }

        btnTheme.setOnClickListener {
            darkMode = !darkMode
            saveState()
            updateButtons()
            adapter.notifyDataSetChanged()
        }

        btnPage.setOnClickListener { showGoToPageDialog() }
        btnSura.setOnClickListener { showSurahPickerDialog() }
        findViewById<Button>(R.id.btnEdits).setOnClickListener { showEditsBackupDialog() }

        requestImagePermissionIfNeeded()
        updateButtons()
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
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLand = newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        viewPager.orientation = if (isLand) ViewPager2.ORIENTATION_VERTICAL else ViewPager2.ORIENTATION_HORIZONTAL
        adapter.notifyDataSetChanged()
    }

    private fun showEditsBackupDialog() {
        val count = MushafRepository.getOverrideCount()
        val options = arrayOf(
            "نسخ التعديلات إلى الحافظة ($count كلمة)",
            "مشاركة ملف التعديلات (JSON)",
            "استيراد تعديلات (لصق JSON)"
        )
        AlertDialog.Builder(this)
            .setTitle("حفظ ونقل التعديلات ($count)")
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
                                    adapter.notifyDataSetChanged()
                                    android.widget.Toast.makeText(this, "تم استيراد $n تعديل بنجاح", android.widget.Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(this, "صيغة JSON غير صالحة", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            .setNegativeButton("إلغاء", null)
                            .show()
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
                viewPager.setCurrentItem(p - 1, false)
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
                viewPager.setCurrentItem(targetPage - 1, false)
            }
            .show()
    }

    inner class MushafPagerAdapter : RecyclerView.Adapter<MushafPagerAdapter.PageHolder>() {
        inner class PageHolder(
            val scrollView: androidx.core.widget.NestedScrollView,
            val pageView: MushafPageView
        ) : RecyclerView.ViewHolder(scrollView)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val pv = MushafPageView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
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
                            currentPage = newPage
                            viewPager.setCurrentItem(newPage - 1, false)
                            saveState()
                            updateButtons()
                        }
                    ) {
                        adapter.notifyDataSetChanged()
                    }
                }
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
            holder.scrollView.scrollTo(0, 0)
        }

        override fun getItemCount(): Int = 604
    }
}
