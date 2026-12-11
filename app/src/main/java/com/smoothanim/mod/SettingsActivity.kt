package com.smoothanim.mod

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView

class SettingsActivity : Activity() {

    @Suppress("DEPRECATION", "WorldReadableFiles")
    private fun openPrefs(): SharedPreferences? = try {
        getSharedPreferences("settings", MODE_WORLD_READABLE)
    } catch (e: SecurityException) {
        null
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        setContentView(root)

        val prefs = openPrefs()
        if (prefs == null) {
            root.addView(TextView(this).apply {
                text = "Modul belum aktif di LSPosed.\nAktifkan modul, centang scope " +
                    "SystemUI dan Launcher (com.android.launcher3), lalu buka lagi."
                textSize = 16f
            })
            return
        }

        // Kecepatan animasi
        val label = TextView(this).apply { textSize = 16f }
        val seek = SeekBar(this).apply {
            max = 120 // 30%..150%
            progress = prefs.getInt("scale_pct", 100) - 30
        }
        fun refresh() {
            label.text = "Durasi animasi: ${seek.progress + 30}%  (lebih kecil = lebih cepat)"
        }
        refresh()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                refresh()
                if (fromUser) prefs.edit().putInt("scale_pct", p + 30).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        root.addView(label)
        root.addView(seek)

        // Kurva animasi
        root.addView(TextView(this).apply {
            text = "\nKurva animasi"
            textSize = 16f
        })
        val names = listOf(
            "Bawaan ROM",
            "Emphasized (halus, cepat di awal)",
            "Fast-out-slow-in",
            "Decelerate",
            "iOS-like (mirip iPhone)"
        )
        val group = RadioGroup(this)
        names.forEachIndexed { i, n ->
            group.addView(RadioButton(this).apply { text = n; id = 100 + i })
        }
        group.check(100 + prefs.getInt("interp", 4))
        group.setOnCheckedChangeListener { _, id ->
            prefs.edit().putInt("interp", id - 100).apply()
        }
        root.addView(group)

        root.addView(Button(this).apply {
            text = "Reset ke bawaan modul"
            setOnClickListener {
                prefs.edit().putInt("scale_pct", 100).putInt("interp", 4).apply()
                recreate()
            }
        })

        root.addView(TextView(this).apply {
            text = "\nPerubahan berlaku untuk animasi berikutnya. Kalau tidak terasa, " +
                "restart SystemUI/launcher (atau reboot)."
            textSize = 13f
        })
    }
}
