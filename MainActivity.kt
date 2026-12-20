package com.example.reelautoscroll

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        status = TextView(this).apply { textSize = 16f }
        col.addView(status)

        col.addView(Button(this).apply {
            text = "Accessibility settings kholo"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })

        col.addView(toggle(prefs, Prefs.ENABLED, "Auto-scroll ON", false))
        col.addView(toggle(prefs, Prefs.SKIP_ADS, "Ads skip karo", true))
        col.addView(toggle(prefs, Prefs.REELS_ONLY, "Sirf Reels/Shorts screen pe chalao", true))
        col.addView(toggle(prefs, Prefs.DEBUG, "Debug toast dikhao", false))

        val fbLabel = TextView(this).apply { setPadding(0, pad, 0, 0) }
        val fbBar = SeekBar(this)
        fbBar.max = 120
        fbBar.progress = prefs.getInt(Prefs.FALLBACK_SEC, 0)
        fbLabel.text = fallbackText(fbBar.progress)
        fbBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, value: Int, fromUser: Boolean) {
                fbLabel.text = fallbackText(value)
                prefs.edit().putInt(Prefs.FALLBACK_SEC, value).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(fbLabel)
        col.addView(fbBar)

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (serviceEnabled()) {
            "✅ Accessibility service chalu hai"
        } else {
            "⚠️ Accessibility me 'Reel AutoScroll' ko ON karo"
        }
    }

    private fun toggle(prefs: SharedPreferences, key: String, label: String, def: Boolean) =
        Switch(this).apply {
            text = label
            isChecked = prefs.getBoolean(key, def)
            setPadding(0, 24, 0, 24)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
        }

    private fun fallbackText(sec: Int) =
        if (sec == 0) "Fallback timer: band (sirf video khatam detect hone par scroll)"
        else "Fallback timer: $sec sec (jab progress bar na mile)"

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains("$packageName/${AutoScrollService::class.java.name}")
    }
}
