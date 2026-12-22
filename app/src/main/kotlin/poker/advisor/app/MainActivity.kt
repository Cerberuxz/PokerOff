package poker.advisor.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * Start / stop screen with the Auto-play switch and the session summary.
 * Auto-play is meant for offline / play-money tables against bots only.
 */
class MainActivity : Activity() {

    private companion object {
        const val REQ_OVERLAY = 1
        const val REQ_CAPTURE = 2
        val BG = Color.rgb(13, 15, 26)
        val PANEL = Color.rgb(24, 27, 44)
        val MUTED = Color.rgb(150, 155, 175)
        val GREEN = Color.rgb(70, 225, 125)
        val BLUE = Color.rgb(90, 170, 255)
        val AMBER = Color.rgb(255, 190, 80)
    }

    private lateinit var overlayStatus: TextView
    private lateinit var a11yStatus: TextView
    private lateinit var summary: TextView
    private lateinit var autoSwitch: Switch

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(PANEL); cornerRadius = dp(16).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12) }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun pillButton(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 16f
        setTextColor(Color.rgb(13, 15, 26))
        setTypeface(typeface, Typeface.BOLD)
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.load(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
        }
        root.addView(label("Poker Advisor", 30f, Color.WHITE, true))
        root.addView(label("Odds-based advice and optional auto-play for offline, play-money tables.", 14f, MUTED).apply {
            setPadding(0, dp(4), 0, dp(4))
        })

        // status
        val status = panel()
        status.addView(label("Setup", 13f, MUTED, true))
        overlayStatus = label("", 15f, Color.WHITE).apply { setPadding(0, dp(8), 0, 0) }
        a11yStatus = label("", 15f, Color.WHITE).apply { setPadding(0, dp(6), 0, 0) }
        status.addView(overlayStatus)
        status.addView(a11yStatus)
        root.addView(status)

        // auto-play
        val auto = panel()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label("Auto-play", 18f, Color.WHITE, true))
        texts.addView(label("Taps Fold / Call / Raise and sets the raise slider for you. Bots only, never real money.", 12f, MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        autoSwitch = Switch(this).apply {
            isChecked = Prefs.auto
            setOnCheckedChangeListener { _, on ->
                if (on && AutoPlayService.instance == null) {
                    Toast.makeText(this@MainActivity, "Turn on \"Poker Advisor auto-play\" in Accessibility, then come back", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                Prefs.setAuto(this@MainActivity, on)
            }
        }
        row.addView(autoSwitch)
        auto.addView(row)
        auto.addView(label("Also switchable in-game with the round AUTO button at the bottom-right.", 12f, MUTED).apply {
            setPadding(0, dp(8), 0, 0)
        })
        root.addView(auto)

        // session
        val sess = panel()
        sess.addView(label("Last session", 13f, MUTED, true))
        summary = label("", 18f, GREEN, true).apply { setPadding(0, dp(6), 0, dp(4)) }
        sess.addView(summary)
        sess.addView(label("Every auto move is logged to autoplay_log.csv in\nAndroid/data/poker.advisor.app/files (open it in a spreadsheet).", 12f, MUTED))
        sess.addView(Button(this).apply {
            text = "Reset log"
            isAllCaps = false
            setOnClickListener {
                File(getExternalFilesDir(null), "autoplay_log.csv").delete()
                Prefs.setSummary(this@MainActivity, "No hands yet")
                refresh()
            }
        })
        root.addView(sess)

        // start / stop
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
        }
        buttons.addView(pillButton("Start", GREEN) { start() })
        buttons.addView(pillButton("Stop", Color.rgb(255, 90, 105)) {
            stopService(Intent(this, CaptureService::class.java))
        })
        root.addView(buttons)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        Prefs.load(this)
        val overlayOk = Settings.canDrawOverlays(this)
        overlayStatus.text = (if (overlayOk) "●  " else "○  ") + "Display over other apps"
        overlayStatus.setTextColor(if (overlayOk) GREEN else AMBER)
        val enabled = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .contains(packageName)
        a11yStatus.text = (if (enabled) "●  " else "○  ") + "Accessibility service (needed for auto-play only)"
        a11yStatus.setTextColor(if (enabled) GREEN else AMBER)
        summary.text = Prefs.summary
        autoSwitch.isChecked = Prefs.auto
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\", then tap Start again", Toast.LENGTH_LONG).show()
            startActivityForResult(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
                REQ_OVERLAY
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 0)
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) {
            val svc = Intent(this, CaptureService::class.java)
                .putExtra(CaptureService.EXTRA_CODE, resultCode)
                .putExtra(CaptureService.EXTRA_DATA, data)
            startForegroundService(svc)
            Toast.makeText(this, "Running. Switch to your game.", Toast.LENGTH_SHORT).show()
        }
    }
}
