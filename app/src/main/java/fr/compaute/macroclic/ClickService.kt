package fr.compaute.macroclic

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Cible ronde numérotée qu'on déplace au doigt. */
class TargetView(ctx: Context, private val label: String, tint: Int) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; alpha = 80 }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3 * d; color = tint
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = 13 * d; isFakeBoldText = true
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - ring.strokeWidth
        c.drawCircle(cx, cy, r, fill)
        c.drawCircle(cx, cy, r, ring)
        c.drawLine(cx - 4 * d, cy, cx + 4 * d, cy, ring)
        c.drawLine(cx, cy - 4 * d, cx, cy + 4 * d, ring)
        c.drawText(label, cx, cy - r * 0.45f - (txt.descent() + txt.ascent()) / 2, txt)
    }
}

class ClickService : AccessibilityService() {

    companion object {
        var instance: ClickService? = null
            private set
    }

    private class Step(
        val a: TargetView, val la: WindowManager.LayoutParams,
        val b: TargetView? = null, val lb: WindowManager.LayoutParams? = null
    )

    private lateinit var wm: WindowManager
    private val h = Handler(Looper.getMainLooper())
    private val steps = mutableListOf<Step>()

    private var bar: LinearLayout? = null
    private var barLp: WindowManager.LayoutParams? = null
    private var playBtn: TextView? = null

    private var running = false
    private var hidden = false
    private var idx = 0
    private var loops = 0

    // réglages lus au lancement
    private var delayMs = 500
    private var repeat = 0
    private var jitterMs = 0
    private var jitterPx = 0
    private var tapMs = 50
    private var swipeMs = 300

    private val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { stop() }

    override fun onDestroy() {
        hidePanel()
        instance = null
        super.onDestroy()
    }

    /** Volume bas = arrêt d'urgence pendant la lecture. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (running && event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_UP) stop()
            return true
        }
        return false
    }

    // ---------- Fenêtres ----------

    private fun lp(x: Int, y: Int, w: Int, hgt: Int) = WindowManager.LayoutParams(
        w, hgt, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, baseFlags, PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun attachDrag(
        touchView: View, windowView: View, p: WindowManager.LayoutParams,
        onClick: (() -> Unit)? = null, onMoved: (() -> Unit)? = null
    ) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        touchView.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = p.x; sy = p.y; tx = e.rawX; ty = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt()
                    val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        p.x = sx + dx; p.y = sy + dy
                        wm.updateViewLayout(windowView, p)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) onMoved?.invoke() else onClick?.invoke()
                    true
                }
                else -> false
            }
        }
    }

    private fun barButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 20f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(6), dp(10), dp(6))
        setOnClickListener { onClick() }
    }

    fun showPanel() {
        if (bar != null) return
        val prefs = Prefs(this)
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 30, 30, 46)); cornerRadius = dp(22).toFloat()
            }
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        val handle = barButton("⠿") {}
        val play = barButton("▶") { if (running) stop() else play() }
        b.addView(handle)
        b.addView(play)
        b.addView(barButton("＋") { addStep(swipe = false) })
        b.addView(barButton("↗") { addStep(swipe = true) })
        b.addView(barButton("−") { removeLast() })
        b.addView(barButton("👁") { hidden = !hidden; refreshTargets() })
        b.addView(barButton("✕") { hidePanel() })

        val p = lp(prefs.barX, prefs.barY, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
        wm.addView(b, p)
        attachDrag(handle, b, p, onMoved = { prefs.barX = p.x; prefs.barY = p.y })
        bar = b; barLp = p; playBtn = play

        // Restaure la macro enregistrée
        for (s in prefs.loadSteps()) {
            if (s.size >= 4) addStep(true, s[0], s[1], s[2], s[3], save = false)
            else if (s.size >= 2) addStep(false, s[0], s[1], save = false)
        }
    }

    fun hidePanel() {
        stop()
        for (s in steps) {
            safeRemove(s.a); s.b?.let { safeRemove(it) }
        }
        steps.clear()
        bar?.let { safeRemove(it) }
        bar = null; barLp = null; playBtn = null
    }

    private fun safeRemove(v: View) {
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    // ---------- Étapes ----------

    private fun addTarget(label: String, tint: Int, x: Int, y: Int): Pair<TargetView, WindowManager.LayoutParams> {
        val size = dp(52)
        val v = TargetView(this, label, tint)
        val p = lp(x - size / 2, y - size / 2, size, size)
        wm.addView(v, p)
        attachDrag(v, v, p, onMoved = { saveSteps() })
        return v to p
    }

    private fun addStep(
        swipe: Boolean, x: Int = -1, y: Int = -1, x2: Int = -1, y2: Int = -1, save: Boolean = true
    ) {
        if (running) return
        val dm = resources.displayMetrics
        val off = (steps.size % 6) * dp(18)
        val n = steps.size + 1
        val cx = if (x >= 0) x else dm.widthPixels / 2 + off
        val cy = if (y >= 0) y else dm.heightPixels / 2 + off
        if (swipe) {
            val (a, la) = addTarget("$n▶", Color.rgb(80, 200, 120), cx, cy)
            val (bv, lb) = addTarget("$n■", Color.rgb(230, 70, 70),
                if (x2 >= 0) x2 else cx, if (y2 >= 0) y2 else cy - dp(200))
            steps.add(Step(a, la, bv, lb))
        } else {
            val (a, la) = addTarget("$n", Color.rgb(255, 107, 53), cx, cy)
            steps.add(Step(a, la))
        }
        refreshTargets()
        if (save) saveSteps()
    }

    private fun removeLast() {
        if (running || steps.isEmpty()) return
        val s = steps.removeAt(steps.size - 1)
        safeRemove(s.a); s.b?.let { safeRemove(it) }
        saveSteps()
    }

    private fun centerOf(p: WindowManager.LayoutParams) = (p.x + p.width / 2) to (p.y + p.height / 2)

    private fun saveSteps() {
        val list = steps.map { s ->
            val (ax, ay) = centerOf(s.la)
            if (s.lb != null) {
                val (bx, by) = centerOf(s.lb)
                listOf(ax, ay, bx, by)
            } else listOf(ax, ay)
        }
        Prefs(this).saveSteps(list)
    }

    private fun refreshTargets() {
        val touchable = !running && !hidden
        for (s in steps) {
            for ((v, p) in listOfNotNull(s.a to s.la, if (s.b != null && s.lb != null) s.b to s.lb else null)) {
                p.flags = if (touchable) baseFlags else baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                v.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
                v.alpha = if (running) 0.4f else 1f
                try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
            }
        }
    }

    // ---------- Lecture ----------

    private fun screenCenter(v: View, p: WindowManager.LayoutParams): Pair<Float, Float> {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return if (v.width > 0) (loc[0] + v.width / 2f) to (loc[1] + v.height / 2f)
        else (p.x + p.width / 2f) to (p.y + p.height / 2f)
    }

    private fun jit(): Float = if (jitterPx > 0) Random.nextInt(-jitterPx, jitterPx + 1).toFloat() else 0f

    fun play() {
        if (steps.isEmpty()) {
            Toast.makeText(this, "Ajoute au moins un point avec ＋", Toast.LENGTH_SHORT).show(); return
        }
        val prefs = Prefs(this)
        delayMs = prefs.delayMs; repeat = prefs.repeat; jitterMs = prefs.jitterMs
        jitterPx = prefs.jitterPx; tapMs = prefs.tapMs; swipeMs = prefs.swipeMs
        running = true; idx = 0; loops = 0
        playBtn?.text = "■"
        refreshTargets()
        h.postDelayed({ next() }, 400)
    }

    fun stop() {
        running = false
        h.removeCallbacksAndMessages(null)
        playBtn?.text = "▶"
        if (bar != null) refreshTargets()
    }

    private fun next() {
        if (!running) return
        val s = steps[idx]
        val (x1, y1) = screenCenter(s.a, s.la)
        val path = Path().apply { moveTo(max(0f, x1 + jit()), max(0f, y1 + jit())) }
        val dur: Long
        if (s.b != null && s.lb != null) {
            val (x2, y2) = screenCenter(s.b, s.lb)
            path.lineTo(max(0f, x2 + jit()), max(0f, y2 + jit()))
            dur = swipeMs.toLong().coerceAtLeast(1)
        } else {
            dur = tapMs.toLong().coerceAtLeast(1)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
            .build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { after() }
            override fun onCancelled(gestureDescription: GestureDescription?) { after() }
        }, null)
        if (!ok) {
            Toast.makeText(this, "Geste refusé par Android", Toast.LENGTH_SHORT).show()
            stop()
        }
    }

    private fun after() {
        if (!running) return
        idx++
        if (idx >= steps.size) {
            idx = 0; loops++
            if (repeat > 0 && loops >= repeat) { stop(); return }
        }
        val j = if (jitterMs > 0) Random.nextInt(-jitterMs, jitterMs + 1) else 0
        h.postDelayed({ next() }, max(10, delayMs + j).toLong())
    }
}
