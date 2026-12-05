package dev.geminilimit.widget

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val statusViews = mutableMapOf<Provider, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UsageWorker.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        fun text(s: String, size: Float = 14f, top: Int = 0) = TextView(this).apply {
            text = s
            textSize = size
            setPadding(0, top, 0, 0)
            root.addView(this)
        }
        fun button(s: String, onClick: (View) -> Unit) = Button(this).apply {
            text = s
            setOnClickListener(onClick)
            root.addView(this)
        }
        fun numberField(hint: String) = EditText(this).apply {
            this.hint = hint
            inputType = InputType.TYPE_CLASS_NUMBER
            root.addView(this)
        }

        text(getString(R.string.intro))

        for (p in Provider.entries) {
            text(p.label, 20f, pad)
            CheckBox(this).apply {
                text = getString(R.string.show_in_widget)
                isChecked = UsageStore.isEnabled(this@MainActivity, p)
                setOnCheckedChangeListener { _, on ->
                    UsageStore.setEnabled(this@MainActivity, p, on)
                    UsageWidget.refreshAll(this@MainActivity)
                }
                root.addView(this)
            }
            statusViews[p] = text("")
            button(getString(R.string.login_to, p.label)) {
                startActivity(LoginActivity.intent(this, p))
            }
        }

        text(getString(R.string.alarm_title), 20f, pad)
        val thresholdField = numberField(getString(R.string.hint_threshold)).apply {
            setText(UsageStore.threshold(this@MainActivity).toString())
        }
        button(getString(R.string.save_threshold)) {
            thresholdField.text.toString().toIntOrNull()?.let {
                UsageStore.setThreshold(this, it)
                Toast.makeText(this, getString(R.string.threshold_saved, UsageStore.threshold(this)), Toast.LENGTH_SHORT).show()
                UsageWidget.refreshAll(this)
            }
        }
        button(getString(R.string.test_alarm)) {
            Alerts.notify(this, Provider.GEMINI, "five", UsageStore.threshold(this))
        }

        text(getString(R.string.manual_title), 20f, pad)
        val fiveField = numberField(getString(R.string.hint_five))
        val weekField = numberField(getString(R.string.hint_week))
        button(getString(R.string.save_manual)) {
            val five = fiveField.text.toString().toIntOrNull()?.coerceIn(0, 100)
            val week = weekField.text.toString().toIntOrNull()?.coerceIn(0, 100)
            val old = UsageStore.load(this, Provider.GEMINI)
            val u = old.copy(
                fiveHour = five ?: old.fiveHour,
                weekly = week ?: old.weekly,
                updatedAt = System.currentTimeMillis(),
                manual = true,
                error = "",
            )
            UsageStore.save(this, Provider.GEMINI, u)
            Alerts.check(this, Provider.GEMINI, u)
            UsageWidget.refreshAll(this)
            showStatus()
        }

        text("", top = pad)
        button(getString(R.string.refresh_now)) {
            UsageWorker.refreshNow(this)
            Toast.makeText(this, R.string.refreshing, Toast.LENGTH_SHORT).show()
        }
        button(getString(R.string.logout)) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            Provider.entries.forEach { UsageStore.save(this, it, Usage()) }
            UsageWidget.refreshAll(this)
            showStatus()
        }

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        showStatus()
    }

    private fun showStatus() {
        fun fmt(pct: Int, reset: String) =
            (if (pct < 0) "–" else "$pct%") + if (reset.isNotBlank()) "  ($reset)" else ""
        for ((p, view) in statusViews) {
            val u = UsageStore.load(this, p)
            val lines = mutableListOf(
                getString(R.string.label_five) + ": " + fmt(u.fiveHour, u.fiveHourReset),
                getString(R.string.label_week) + ": " + fmt(u.weekly, u.weeklyReset),
            )
            if (u.error.isNotBlank()) lines += "⚠ " + u.error
            view.text = lines.joinToString("\n")
        }
    }
}
