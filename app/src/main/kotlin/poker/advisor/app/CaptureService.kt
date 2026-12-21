package poker.advisor.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import poker.vision.AdvicePresenter
import poker.vision.Frame
import poker.vision.OverlayModel
import poker.vision.TableReader
import poker.vision.Tone

/**
 * Foreground service: captures the screen about once a second, reads the table, and shows the advice
 * in a small non-touchable overlay at the bottom-left (an area the reader does not look at).
 */
class CaptureService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "poker.advisor.app.STOP"
        private const val CHANNEL = "advisor"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 900L
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var workHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var overlay: LinearLayout? = null
    private var headline: TextView? = null
    private var detail: TextView? = null

    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        startAsForeground()

        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val thread = HandlerThread("advisor-worker").also { it.start() }
        worker = thread
        workHandler = Handler(thread.looper)

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data)
        projection = proj
        // Android 14 requires a callback to be registered before creating the virtual display
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { mainHandler.post { stopSelf() } }
        }, mainHandler)

        // The game is landscape: always capture as landscape.
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        val w = maxOf(dm.widthPixels, dm.heightPixels)
        val h = minOf(dm.widthPixels, dm.heightPixels)

        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r
        display = proj.createVirtualDisplay(
            "poker-advisor", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )

        showOverlay()
        running = true
        scheduleNext()
        return START_NOT_STICKY
    }

    private fun scheduleNext() {
        workHandler?.postDelayed({ if (running) { processFrame(); scheduleNext() } }, INTERVAL_MS)
    }

    // Created lazily on the worker thread (loads the glyph templates once).
    private val tableReader by lazy { TableReader() }
    private val presenter by lazy { AdvicePresenter() }

    private fun processFrame() {
        val image = reader?.acquireLatestImage() ?: return
        val frame = try {
            val w = image.width
            val h = image.height
            val plane = image.planes[0]
            val buf = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val px = IntArray(w * h)
            for (y in 0 until h) {
                var off = y * rowStride
                for (x in 0 until w) {
                    val r = buf.get(off).toInt() and 255
                    val g = buf.get(off + 1).toInt() and 255
                    val b = buf.get(off + 2).toInt() and 255
                    px[y * w + x] = (255 shl 24) or (r shl 16) or (g shl 8) or b
                    off += pixelStride
                }
            }
            Frame(w, h, px)
        } finally {
            image.close()
        }
        val model = try {
            presenter.present(tableReader.read(frame))
        } catch (e: Exception) {
            OverlayModel("Error: " + (e.message ?: e.javaClass.simpleName), "", Tone.ERROR)
        }
        if (model != null) mainHandler.post { render(model) }
    }

    // ---- overlay --------------------------------------------------------------------------

    private fun showOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable().apply {
                setColor(Color.argb(215, 15, 15, 25))
                cornerRadius = 10 * d
            }
            background = bg
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
        }
        val head = TextView(this).apply {
            text = "Waiting for your turn"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val sub = TextView(this).apply {
            setTextColor(Color.argb(220, 220, 220, 230))
            textSize = 11f
            visibility = View.GONE
        }
        box.addView(head)
        box.addView(sub)
        overlay = box
        headline = head
        detail = sub

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = (6 * d).toInt()
            y = (4 * d).toInt()
        }
        wm.addView(box, lp)
    }

    private fun render(m: OverlayModel) {
        headline?.text = m.headline
        headline?.setTextColor(
            when (m.tone) {
                Tone.RAISE -> Color.rgb(90, 220, 110)
                Tone.CHECK_CALL -> Color.rgb(110, 170, 255)
                Tone.FOLD -> Color.rgb(255, 100, 100)
                Tone.ERROR -> Color.rgb(255, 190, 80)
                Tone.WAIT -> Color.WHITE
            }
        )
        detail?.text = m.detail
        detail?.visibility = if (m.detail.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---- foreground notification ------------------------------------------------------------

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Poker Advisor", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Poker Advisor is running")
            .setContentText("Tap Stop to end screen capture")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    override fun onDestroy() {
        running = false
        workHandler?.removeCallbacksAndMessages(null)
        worker?.quitSafely()
        display?.release()
        reader?.close()
        projection?.stop()
        overlay?.let { try { windowManager?.removeView(it) } catch (e: Exception) { /* already gone */ } }
        super.onDestroy()
    }
}
