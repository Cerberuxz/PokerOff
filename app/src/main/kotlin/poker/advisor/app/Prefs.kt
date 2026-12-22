package poker.advisor.app

import android.content.Context

/** Tiny settings holder shared by the activity, the capture service and the on-screen toggle (same process). */
object Prefs {
    private const val FILE = "advisor"

    /** Auto-play on/off. Needs the accessibility service to be enabled to do anything. */
    @Volatile var auto = false
    @Volatile var summary = "No hands yet"

    fun load(c: Context) {
        val p = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        auto = p.getBoolean("auto", false)
        summary = p.getString("summary", "No hands yet") ?: "No hands yet"
    }

    fun setAuto(c: Context, on: Boolean) {
        auto = on
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("auto", on).apply()
    }

    fun setSummary(c: Context, s: String) {
        summary = s
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("summary", s).apply()
    }
}
