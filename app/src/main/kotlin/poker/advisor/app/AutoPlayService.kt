package poker.advisor.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.util.DisplayMetrics
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Performs the taps and the slider drag for auto-play. It has no logic of its own: [CaptureService] decides
 * what to do and calls [tap] / [drag] with coordinates in the 2400x1080 reference frame.
 * Only meant for offline / play-money tables against bots.
 */
class AutoPlayService : AccessibilityService() {

    companion object {
        @Volatile var instance: AutoPlayService? = null
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }

    private fun scale(): Double {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return maxOf(dm.widthPixels, dm.heightPixels) / 2400.0
    }

    /** Tap at reference coordinates. Blocks until the gesture finishes; call from a worker thread. */
    fun tap(x: Double, y: Double): Boolean {
        val sc = scale()
        val p = Path().apply { moveTo((x * sc).toFloat(), (y * sc).toFloat()) }
        return run(p, 70)
    }

    /** Drag from (x, y1) to (x, y2) in reference coordinates, slowly enough for the game to follow. */
    fun drag(x: Double, y1: Double, y2: Double): Boolean {
        val sc = scale()
        val p = Path().apply {
            moveTo((x * sc).toFloat(), (y1 * sc).toFloat())
            lineTo((x * sc).toFloat(), (y2 * sc).toFloat())
        }
        return run(p, 450)
    }

    private fun run(path: Path, durationMs: Long): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val queued = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, main)
        if (!queued) return false
        latch.await(4, TimeUnit.SECONDS)
        return ok
    }
}
