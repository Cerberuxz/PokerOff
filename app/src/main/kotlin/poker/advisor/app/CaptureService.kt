package poker.advisor.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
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
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.nio.ByteOrder
import kotlin.random.Random
import poker.engine.Action
import poker.engine.Cards
import poker.vision.AdvicePresenter
import poker.vision.Frame
import poker.vision.OverlayModel
import poker.vision.RaiseMath
import poker.vision.SessionStats
import poker.vision.TableReader
import poker.vision.TableState
import poker.vision.Tone

/**
 * Foreground service: captures the screen about once a second, reads the table and shows the advice in a small
 * overlay at the bottom-left. With Auto-play on (and the accessibility service enabled) it also performs the move
 * and keeps a session log so you can see whether the strategy wins chips against the bots.
 */
class CaptureService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "poker.advisor.app.STOP"
        private const val CHANNEL = "advisor"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 900L

        // button centres and slider geometry in the 2400x1080 reference frame
        private const val BTN_Y = 1023.0
        private const val BTN_FOLD_X = 1395.0
        private const val BTN_MID_X = 1742.0
        private const val BTN_RAISE_X = 2090.0
        private const val ALL_IN_X = 2215.0
        private const val ALL_IN_Y = 290.0
        private const val KNOB_X = 2051.0

        @Volatile var running = false
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var workHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var overlay: LinearLayout? = null
    private var accentBar: View? = null
    private var headline: TextView? = null
    private var autoBadge: TextView? = null
    private var detail: TextView? = null
    private var statsLine: TextView? = null
    private var meter: ProgressBar? = null
    private var card: GradientDrawable? = null
    private var pill: TextView? = null

    // created lazily on the worker thread (loads the glyph templates once)
    private val tableReader by lazy { TableReader() }
    private val presenter by lazy { AdvicePresenter() }
    private val stats = SessionStats()

    @Volatile private var lastFrame: Frame? = null
    private var statsHandKey: String? = null
    private var lastModel: OverlayModel? = null

    // auto-play bookkeeping (worker thread only)
    private var stableKey: String? = null
    private var stableCount = 0
    private var retries = 0
    private var lastActAt = 0L
    private var sliderStuckFrames = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        startAsForeground()
        Prefs.load(this)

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
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { mainHandler.post { stopSelf() } }
        }, mainHandler)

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
        showToggle()
        running = true
        scheduleNext()
        return START_NOT_STICKY
    }

    private fun scheduleNext() {
        workHandler?.postDelayed({
            if (running) {
                try { processFrame() } catch (e: Exception) { post(OverlayModel("Error: " + (e.message ?: e.javaClass.simpleName), "", Tone.ERROR)) }
                scheduleNext()
            }
        }, INTERVAL_MS)
    }

    // ---- frames ---------------------------------------------------------------------------

    private fun toFrame(image: android.media.Image): Frame {
        val w = image.width
        val h = image.height
        val plane = image.planes[0]
        val ints = plane.buffer.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val rowInts = plane.rowStride / 4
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
        return Frame(w, h, px)
    }

    /** The newest frame, or null when the screen has not changed since the last one. */
    private fun grabFrame(): Frame? {
        val image = reader?.acquireLatestImage() ?: return null
        return try { toFrame(image) } finally { image.close() }
    }

    /** Polls for fresh frames until [ok] accepts one (used after a tap, to see what the game did). */
    private fun waitFrame(timeoutMs: Long = 1500, ok: (Frame) -> Boolean): Frame? {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            Thread.sleep(170)
            val f = grabFrame() ?: continue
            lastFrame = f
            if (ok(f)) return f
        }
        return null
    }

    private fun processFrame() {
        // A static screen delivers no new image; reuse the last one so a waiting auto-play still gets its turn.
        val frame = grabFrame()?.also { lastFrame = it } ?: lastFrame ?: return
        val state = tableReader.read(frame)
        val model = presenter.present(state)
        if (model != null) { lastModel = model; post(model) }
        if (state.heroTurn) trackHand(frame, state)
        if (Prefs.auto) autoPlay(frame, state, model)
        else { stableKey = null; stableCount = 0 }
    }

    // ---- session stats + log ----------------------------------------------------------------

    private fun trackHand(frame: Frame, s: TableState) {
        if (s.sliderOpen || s.hero.any { it == null }) return
        val key = s.hero.joinToString(",")
        if (key == statsHandKey) return
        statsHandKey = key
        val stack = tableReader.heroStack(frame)
        if (stats.onTurn(s.hero, stack)) {
            Prefs.setSummary(this, stats.summary())
            mainHandler.post { statsLine?.text = stats.summary() }
        }
    }

    private fun log(s: TableState, play: poker.vision.Play, equity: Double?) {
        try {
            val dir = getExternalFilesDir(null) ?: return
            val f = File(dir, "autoplay_log.csv")
            if (!f.exists()) f.writeText("time,hand,hero,board,pot,action,raise_to,equity,stack,profit\n")
            val hero = s.hero.joinToString(" ") { Cards.name(it!!) }
            val board = s.board.filterNotNull().joinToString(" ") { Cards.name(it) }
            f.appendText(
                "${System.currentTimeMillis()},${stats.hands},$hero,$board,${s.pot ?: ""},${play.action}," +
                    "${play.raiseTo ?: ""},${equity?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: ""}," +
                    "${stats.lastStack ?: ""},${stats.profit ?: ""}\n"
            )
        } catch (e: Exception) { /* logging is best effort */ }
    }

    // ---- auto-play --------------------------------------------------------------------------

    private fun autoPlay(frame: Frame, s: TableState, model: OverlayModel?) {
        if (!s.heroTurn) { stableKey = null; stableCount = 0; retries = 0; sliderStuckFrames = 0; return }
        val svc = AutoPlayService.instance
        if (svc == null) {
            post(OverlayModel("Auto-play needs the accessibility service", "Enable it in Android settings", Tone.ERROR))
            return
        }

        // A slider left open (e.g. a drag that failed): after a few frames just call/check to get out of it.
        if (s.sliderOpen) {
            sliderStuckFrames++
            if (sliderStuckFrames >= 4) { svc.tap(BTN_MID_X, BTN_Y); sliderStuckFrames = 0 }
            return
        }
        sliderStuckFrames = 0

        val play = model?.play ?: return
        val key = listOf(s.hero, s.board, s.pot, s.bets.values.toList()).joinToString("|")
        if (key != stableKey) { stableKey = key; stableCount = 1; retries = 0; return }
        stableCount++
        if (stableCount < 2) return                       // two identical frames: the table has settled
        val now = SystemClock.elapsedRealtime()
        if (now - lastActAt < 2500 || retries >= 3) return

        retries++
        Thread.sleep(Random.nextLong(450, 1200))          // small think-time, also lets animations finish
        val done = when (play.action) {
            Action.FOLD -> svc.tap(BTN_FOLD_X, BTN_Y)
            Action.CALL, Action.CHECK -> svc.tap(BTN_MID_X, BTN_Y)
            Action.RAISE -> doRaise(svc, play.raiseTo ?: 0L)
        }
        lastActAt = SystemClock.elapsedRealtime()
        if (done && retries == 1) {
            stats.record(play.action)
            Prefs.setSummary(this, stats.summary())
            log(s, play, model?.equity)
            mainHandler.post { statsLine?.text = stats.summary() }
        }
    }

    /**
     * Opens the slider, learns its two ends from the game itself (minimum on opening, maximum after the All In preset),
     * drags the knob to the target and corrects from the value the game shows, then confirms.
     */
    private fun doRaise(svc: AutoPlayService, target: Long): Boolean {
        if (!svc.tap(BTN_RAISE_X, BTN_Y)) return false
        val open = waitFrame { tableReader.sliderOpen(it) && tableReader.sliderValue(it) != null && tableReader.sliderKnobY(it) != null }
            ?: return false
        val min = tableReader.sliderValue(open)!!
        val yMin = tableReader.sliderKnobY(open)!!

        if (target <= min * 1.05) return confirm(svc)

        svc.tap(ALL_IN_X, ALL_IN_Y)
        val top = waitFrame { f -> (tableReader.sliderValue(f) ?: 0L) > min }
            ?: return confirm(svc)                         // could not learn the maximum: settle for the minimum raise
        val max = tableReader.sliderValue(top)!!
        val yMax = tableReader.sliderKnobY(top) ?: return confirm(svc)

        if (target >= max * 0.85) return confirm(svc)      // so close to all-in that jamming is the same decision

        var knobY = yMax
        var value = max
        for (i in 0 until 4) {
            val wantY = if (i == 0) RaiseMath.sliderY(target, min, max, yMin, yMax)
            else (knobY + (value - target).toDouble() / (max - min) * (yMin - yMax)).coerceIn(yMax, yMin)
            svc.drag(KNOB_X, knobY, wantY)
            val f = waitFrame(1200) { tableReader.sliderValue(it) != null } ?: break
            value = tableReader.sliderValue(f) ?: break
            knobY = tableReader.sliderKnobY(f) ?: wantY
            if (RaiseMath.closeEnough(value, target, min, max)) break
        }
        return confirm(svc)
    }

    private fun confirm(svc: AutoPlayService): Boolean {
        Thread.sleep(250)
        return svc.tap(BTN_RAISE_X, BTN_Y)
    }

    // ---- overlay --------------------------------------------------------------------------

    private fun post(m: OverlayModel) = mainHandler.post { render(m) }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun showOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val bg = GradientDrawable().apply {
            setColor(Color.argb(238, 14, 16, 28))
            cornerRadius = dp(14f).toFloat()
            setStroke(dp(1.5f), Color.rgb(150, 155, 175))
        }
        card = bg
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = bg
        }
        val bar = View(this).apply { setBackgroundColor(Color.rgb(150, 155, 175)) }
        accentBar = bar
        box.addView(bar, LinearLayout.LayoutParams(dp(4f), LinearLayout.LayoutParams.MATCH_PARENT))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(4f), dp(12f), dp(5f))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val head = TextView(this).apply {
            text = "Waiting for your turn"
            setTextColor(Color.WHITE)
            textSize = 17f
            includeFontPadding = false
            setTypeface(typeface, Typeface.BOLD)
        }
        val badge = TextView(this).apply {
            text = "AUTO"
            textSize = 9f
            setTextColor(Color.rgb(14, 16, 28))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(5f), dp(1f), dp(5f), dp(1f))
            background = GradientDrawable().apply { setColor(Color.rgb(70, 225, 125)); cornerRadius = dp(6f).toFloat() }
            visibility = View.GONE
        }
        top.addView(head)
        top.addView(badge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(8f) })
        val m = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        val sub = TextView(this).apply {
            setTextColor(Color.argb(225, 220, 222, 235))
            textSize = 10f
            includeFontPadding = false
            maxLines = 1
            visibility = View.GONE
            maxWidth = (maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.40).toInt()
        }
        val st = TextView(this).apply {
            setTextColor(Color.argb(170, 190, 195, 215))
            textSize = 9f
            includeFontPadding = false
            maxLines = 1
            text = Prefs.summary
        }
        col.addView(top)
        col.addView(m, LinearLayout.LayoutParams(dp(190f), dp(3f)).apply { topMargin = dp(3f); bottomMargin = dp(3f) })
        col.addView(sub)
        col.addView(st)
        box.addView(col)

        meter = m; headline = head; autoBadge = badge; detail = sub; statsLine = st; overlay = box

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.START; x = dp(6f); y = dp(2f) }
        wm.addView(box, lp)
        updateBadge()
    }

    /** Small round AUTO switch at the bottom-right corner, right of the game's buttons. */
    private fun showToggle() {
        val wm = windowManager ?: return
        val size = dp(46f)
        val p = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setOnClickListener {
                val on = !Prefs.auto
                if (on && AutoPlayService.instance == null) {
                    Toast.makeText(context, "Enable the Poker Advisor accessibility service first", Toast.LENGTH_LONG).show()
                } else {
                    Prefs.setAuto(context, on)
                }
                updateBadge()
            }
        }
        pill = p
        val lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END; x = dp(4f); y = dp(6f) }
        wm.addView(p, lp)
        updateBadge()
    }

    private fun updateBadge() {
        val on = Prefs.auto
        autoBadge?.visibility = if (on) View.VISIBLE else View.GONE
        pill?.let {
            it.text = if (on) "AUTO\nON" else "AUTO\nOFF"
            it.setTextColor(if (on) Color.rgb(14, 16, 28) else Color.rgb(220, 222, 235))
            it.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) Color.rgb(70, 225, 125) else Color.argb(220, 30, 33, 50))
                setStroke(dp(1.5f), if (on) Color.rgb(70, 225, 125) else Color.rgb(150, 155, 175))
            }
        }
    }

    private fun render(m: OverlayModel) {
        updateBadge()
        headline?.text = m.headline
        val accent = when (m.tone) {
            Tone.RAISE -> Color.rgb(70, 225, 125)
            Tone.CHECK_CALL -> Color.rgb(90, 170, 255)
            Tone.FOLD -> Color.rgb(255, 90, 105)
            Tone.ERROR -> Color.rgb(255, 190, 80)
            Tone.WAIT -> Color.rgb(150, 155, 175)
        }
        headline?.setTextColor(accent)
        accentBar?.setBackgroundColor(accent)
        card?.setStroke(dp(1.5f), Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)))
        meter?.visibility = if (m.equity == null) View.GONE else View.VISIBLE
        meter?.progress = ((m.equity ?: 0.0) * 100).toInt()
        meter?.progressTintList = ColorStateList.valueOf(accent)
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
            .setContentText("Tap Stop to end screen capture and auto-play")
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
        pill?.let { try { windowManager?.removeView(it) } catch (e: Exception) { /* already gone */ } }
        super.onDestroy()
    }
}
