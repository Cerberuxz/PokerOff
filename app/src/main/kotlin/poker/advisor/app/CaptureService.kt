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
import java.nio.ByteOrder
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
        var frame: Frame? = null
        try {
            val w = image.width
            val h = image.height
            val plane = image.planes[0]
            // RGBA bytes read as little-endian ints: p = R | G<<8 | B<<16 | A<<24
            val ints = plane.buffer.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
            val rowInts = plane.rowStride / 4
            val sc = w / Frame.REF_WIDTH
            val y = (TableReader.PROBE_Y * sc).toInt().coerceIn(0, h - 1)
            fun argb(x: Int): Int {
                val p = ints.get(y * rowInts + (x * sc).toInt().coerceIn(0, w - 1))
                return (0xFF shl 24) or ((p and 0xFF) shl 16) or (p and 0xFF00) or ((p shr 16) and 0xFF)
            }
            // Cheap probe first: while it is not your turn there is nothing to read.
            if (TableReader.buttonsLit(argb(TableReader.PROBE_X[0]), argb(TableReader.PROBE_X[1]), argb(TableReader.PROBE_X[2]))) {
                val px = IntArray(w * h)
                val row = IntArray(w)
                for (yy in 0 until h) {
                    ints.position(yy * rowInts)
                    ints.get(row, 0, w)
                    val base = yy * w
                    for (x in 0 until w) {
                        val p = row[x]
                        px[base + x] = (0xFF shl 24) or ((p and 0xFF) shl 16) or (p and 0xFF00) or ((p shr 16) and 0xFF)
                    }
                }
                frame = Frame(w, h, px)
            }
        } finally {
            image.close()
        }
        val model = try {
            if (frame == null) presenter.waiting() else presenter.present(tableReader.read(frame))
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
            maxWidth = (maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.42).toInt()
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
