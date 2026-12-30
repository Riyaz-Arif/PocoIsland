package com.pocoisland

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.cos

enum class Stage { IDLE, COMPACT, EXPANDED }

/** Draws the whole island on a Canvas. `resize` asks the service to change the window. */
class IslandView(context: Context, private val resize: (Int, Int, Boolean) -> Unit) : View(context) {
    var config = Config(context)
    var visible = true
    private var stage = Stage.IDLE
    private var item: Item? = null
    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = v * d
    private val margin = dp(10)
    private val w = Spring(dp(config.num("pillW")))
    private val h = Spring(dp(config.num("pillH")))
    private val r = Spring(dp(config.num("radius")))
    private var last = 0L
    private var changed = SystemClock.uptimeMillis()
    private val timers = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val hits = ArrayList<Pair<RectF, () -> Unit>>()
    private var torch = false
    private var timerEnd = 0L

    private val collapse = Runnable { item = null; go(Stage.IDLE) }

    fun show(new: Item) {
        item = new
        go(if (config.flag("autoExpand") || stage == Stage.EXPANDED) Stage.EXPANDED else Stage.COMPACT)
        arm()
    }

    fun remove(key: String) { if (item?.key == key) collapse.run() }

    private fun arm() {
        timers.removeCallbacks(collapse)
        val seconds = config.num("timeout") * if (stage == Stage.EXPANDED) 2 else 1
        timers.postDelayed(collapse, seconds * 1000L)
    }

    fun refresh() { layoutStage(); invalidate() }

    private fun go(next: Stage) {
        if (next != stage) changed = SystemClock.uptimeMillis()
        stage = next
        layoutStage()
        invalidate()
    }

    private fun layoutStage() {
        when (stage) {
            Stage.IDLE -> {
                val playing = Bus.media?.playing == true
                w.target = dp(if (playing) max(config.num("pillW"), 150) else config.num("pillW"))
                h.target = dp(config.num("pillH")); r.target = dp(config.num("radius"))
            }
            Stage.COMPACT -> {
                w.target = dp(config.num("compactW")); h.target = dp(config.num("pillH") + 6); r.target = dp(config.num("radius"))
            }
            Stage.EXPANDED -> {
                w.target = min(dp(config.num("expW")), resources.displayMetrics.widthPixels - 2 * margin)
                h.target = dp(config.num("expH")); r.target = dp(config.num("expRadius"))
            }
        }
        // Keep the window large enough for both ends of the animation.
        request(max(w.value, w.target), max(h.value, h.target))
    }

    private fun request(width: Float, height: Float) =
        resize((width * 1.08f + 2 * margin).toInt(), (height * 1.12f + 2 * margin).toInt(), stage == Stage.EXPANDED)

    private val springStyle get() = when (config.num("open")) {
        0 -> 380f to 0.75f; 1 -> 420f to 0.5f; 2 -> 260f to 0.62f; 3 -> 300f to 1f
        4 -> 500f to 0.38f; 5 -> 450f to 1f; 6 -> 320f to 0.8f; else -> 900f to 0.85f
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val speed = config.num("speed") / 100f
        val dt = if (last == 0L) 0.016f else (now - last) / 1000f * speed
        last = now
        val moving = !(w.settled && h.settled && r.settled)
        val (k, z) = springStyle
        w.step(dt, k, z)
        // Liquid: height follows a bit later than width, giving a stretchy look.
        h.step(dt, if (config.num("open") == 2) k * 0.65f else k, z)
        r.step(dt, k, 1f)
        if (moving && w.settled && h.settled) request(w.target, h.target)

        val age = min(1f, (now - changed) * speed / 320f)
        val expanded = stage == Stage.EXPANDED
        val left = (width - w.value) / 2
        var top = margin
        if (config.num("open") == 6) top -= (1f - age) * dp(14)
        val box = RectF(left, top, left + w.value, top + h.value)
        val radius = min(max(0f, r.value), h.value / 2)
        val accent = item?.color?.takeIf { it != 0 && config.flag("appColor") }?.let { it or -0x1000000 } ?: config.num("accent")

        canvas.save()
        if (config.num("open") == 5) {
            val s = 0.92f + 0.08f * age
            canvas.scale(s, s, box.centerX(), box.centerY())
        }
        paint.reset(); paint.isAntiAlias = true
        paint.color = config.num(if (expanded) "expBg" else "bg")
        paint.alpha = config.num(if (expanded) "expOpacity" else "opacity") * 255 / 100
        if (config.flag("shadow")) paint.setShadowLayer(dp(8), 0f, dp(3), 0x66000000)
        canvas.drawRoundRect(box, radius, radius, paint)
        paint.clearShadowLayer()
        if (expanded && config.flag("gloss")) {
            paint.shader = LinearGradient(box.left, box.top, box.right * 0.6f, box.bottom,
                intArrayOf(0x40FFFFFF, 0x08FFFFFF, 0x1AFFFFFF), null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(box, radius, radius, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1); paint.color = 0x55FFFFFF
            canvas.drawRoundRect(box, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
        if (config.num("border") > 0) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(config.num("border")); paint.color = config.num("borderColor")
            canvas.drawRoundRect(box, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
        hits.clear()
        val clip = Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) }
        canvas.save(); canvas.clipPath(clip)
        val t = now / 1000f * speed
        var animating = moving || age < 1f
        if (!expanded) {
            val choice = config.num(if (stage == Stage.COMPACT) "notifyAnim" else "idle")
            val playing = stage == Stage.IDLE && Bus.media?.playing == true
            if (stage == Stage.COMPACT) compact(canvas, box, age, accent)
            if (playing) {
                Bus.media?.art?.let { circle(canvas, it, box.left + box.height() / 2, box.centerY(), box.height() * 0.34f) }
                idle(canvas, box, 3, t, accent, true); animating = true
            } else if (choice != 0) { idle(canvas, box, choice, t, accent, false); animating = true }
        } else {
            canvas.save()
            var alpha = age
            when (config.num("content")) {
                1 -> canvas.translate(0f, (1 - age) * dp(18))
                2 -> canvas.translate((1 - age) * dp(40), 0f)
                3 -> canvas.scale(0.8f + 0.2f * age, 0.8f + 0.2f * age, box.centerX(), box.centerY())
                4 -> { val s = 1f + 0.12f * sin(age * Math.PI.toFloat()); canvas.scale(s, s, box.centerX(), box.centerY()) }
                5 -> { canvas.clipRect(box.left, box.top, box.left + box.width() * age, box.bottom); alpha = 1f }
            }
            val card = item
            val media = Bus.media
            if (card != null) notification(canvas, box, card, accent, alpha)
            else if (media != null) { player(canvas, box, media, accent, alpha); animating = animating || media.playing }
            else home(canvas, box, accent, alpha)
            canvas.restore()
            animating = animating || timerEnd > 0L
        }
        canvas.restore(); canvas.restore()
        if (animating) postInvalidateOnAnimation() else last = 0L
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Int, width: Float, alpha: Float,
                      bold: Boolean = false, color: Int = config.num("fg")) {
        text.textSize = dp(size); text.color = color; text.alpha = (alpha * 255).toInt()
        text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(TextUtils.ellipsize(s.replace('\n', ' '), text, max(0f, width), TextUtils.TruncateAt.END).toString(), x, y, text)
    }

    private fun circle(c: Canvas, b: Bitmap, x: Float, y: Float, radius: Float) {
        c.save()
        c.clipPath(Path().apply { addCircle(x, y, radius, Path.Direction.CW) })
        paint.alpha = 255
        c.drawBitmap(b, null, RectF(x - radius, y - radius, x + radius, y + radius), paint)
        c.restore()
    }

    private fun badge(c: Canvas, i: Item, x: Float, y: Float, radius: Float, accent: Int) {
        val icon = i.icon
        if (icon != null) circle(c, icon, x, y, radius)
        else {
            paint.color = accent; c.drawCircle(x, y, radius, paint)
            text.textAlign = Paint.Align.CENTER
            label(c, i.glyph, x, y + radius * 0.35f, (radius / d).toInt(), radius * 2, 1f, color = Color.BLACK)
            text.textAlign = Paint.Align.LEFT
        }
    }

    private fun compact(c: Canvas, box: RectF, age: Float, accent: Int) {
        val i = item ?: return
        val size = box.height() * 0.36f
        badge(c, i, box.left + box.height() / 2, box.centerY(), size, accent)
        val start = box.left + box.height() + dp(4)
        label(c, i.title, start, box.centerY() + dp(4), 12, box.right - start - dp(38), age, true)
        i.progress?.let { bar(c, start, box.bottom - dp(5), box.right - dp(20), it, accent) }
    }

    private fun bar(c: Canvas, from: Float, y: Float, to: Float, value: Float, accent: Int) {
        paint.strokeWidth = dp(4); paint.strokeCap = Paint.Cap.ROUND; paint.style = Paint.Style.STROKE
        paint.color = 0x44FFFFFF; c.drawLine(from, y, to, y, paint)
        paint.color = accent; c.drawLine(from, y, from + (to - from) * value.coerceIn(0f, 1f), y, paint)
        paint.style = Paint.Style.FILL
    }

    private fun idle(c: Canvas, box: RectF, kind: Int, t: Float, accent: Int, music: Boolean) {
        val cy = box.centerY()
        val right = box.right - box.height() / 2
        paint.style = Paint.Style.FILL; paint.color = accent
        when (kind) {
            1 -> { paint.alpha = (70 + 60 * sin(t * 2)).toInt()
                c.drawCircle(right, cy, box.height() * 0.3f, paint); paint.alpha = 255; c.drawCircle(right, cy, box.height() * 0.13f, paint) }
            2 -> c.drawCircle(right, cy, box.height() * (0.14f + 0.1f * sin(t * 2.4f)), paint)
            3 -> for (i in 0..4) {
                val tall = box.height() * (0.12f + 0.22f * abs(sin(t * (4f + i) + i * 1.7f)))
                val x = right - dp(if (music) 16 else 14) + i * dp(4)
                c.drawRoundRect(x, cy - tall, x + dp(2), cy + tall, dp(1), dp(1), paint)
            }
            4 -> for (i in 0..1) c.drawCircle(right + cos(t * 3 + i * 3.14f) * dp(7), cy + sin(t * 3 + i * 3.14f) * dp(7), dp(3), paint)
            5 -> { val path = Path(); path.moveTo(box.left, cy)
                var x = box.left
                while (x <= box.right) { path.lineTo(x, cy + sin(x / dp(9) + t * 5) * box.height() * 0.16f); x += dp(3) }
                paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2); paint.alpha = 150; c.drawPath(path, paint) }
            6 -> { paint.shader = SweepGradient(box.centerX(), cy,
                    intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
                    .apply { setLocalMatrix(Matrix().apply { setRotate(t * 120, box.centerX(), cy) }) }
                paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(5)
                c.drawRoundRect(box, box.height() / 2, box.height() / 2, paint); paint.shader = null }
            7 -> { val p = (t * 0.6f) % 1f
                for (i in 0..8) { paint.alpha = 255 - i * 28
                    c.drawCircle(box.left + box.width() * p - i * dp(5), box.bottom - dp(3), dp(2), paint) } }
            8 -> for (i in 0..2) { paint.alpha = (140 + 115 * sin(t * 5 - i)).toInt()
                c.drawCircle(right - dp(16) + i * dp(8), cy, dp(2), paint) }
        }
        paint.style = Paint.Style.FILL; paint.alpha = 255
    }

    private fun button(c: Canvas, rect: RectF, caption: String, alpha: Float, accent: Int, active: Boolean, run: () -> Unit) {
        paint.color = if (active) accent else 0x2EFFFFFF
        c.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint)
        text.textAlign = Paint.Align.CENTER
        label(c, caption, rect.centerX(), rect.centerY() + dp(5), 13, rect.width() - dp(8), alpha, true,
            if (active) Color.BLACK else config.num("fg"))
        text.textAlign = Paint.Align.LEFT
        hits.add(RectF(rect) to run)
    }

    private fun row(c: Canvas, box: RectF, items: List<Triple<String, Boolean, () -> Unit>>, alpha: Float, accent: Int) {
        if (items.isEmpty()) return
        val pad = dp(config.num("pad")); val gap = dp(8)
        val each = (box.width() - 2 * pad - gap * (items.size - 1)) / items.size
        items.forEachIndexed { i, (caption, active, run) ->
            val x = box.left + pad + i * (each + gap)
            button(c, RectF(x, box.bottom - pad - dp(34), x + each, box.bottom - pad), caption, alpha, accent, active, run)
        }
    }

    private fun notification(c: Canvas, box: RectF, i: Item, accent: Int, alpha: Float) {
        val pad = dp(config.num("pad")); val icon = dp(config.num("iconSize"))
        badge(c, i, box.left + pad + icon / 2, box.top + pad + icon / 2, icon / 2, accent)
        val x = box.left + pad * 1.7f + icon
        val width = box.right - x - pad
        label(c, i.title, x, box.top + pad + dp(config.num("titleSize")), config.num("titleSize"), width, alpha, true)
        label(c, i.text, x, box.top + pad + dp(config.num("titleSize") + config.num("textSize") + 7), config.num("textSize"), width, alpha * 0.8f)
        i.progress?.let { bar(c, box.left + pad, box.bottom - pad - dp(46), box.right - pad, it, accent) }
        val buttons = if (config.flag("actions")) i.actions.map { a -> Triple(a.label, false, { a.run(); collapse.run() }) } else emptyList()
        row(c, box, buttons.ifEmpty { listOf(Triple("Open", true, { open(i) }), Triple("Dismiss", false, { collapse.run() })) }, alpha, accent)
    }

    private fun player(c: Canvas, box: RectF, m: Media, accent: Int, alpha: Float) {
        val pad = dp(config.num("pad")); val icon = dp(config.num("iconSize"))
        val art = m.art
        if (art != null) circle(c, art, box.left + pad + icon / 2, box.top + pad + icon / 2, icon / 2)
        val x = box.left + pad * 1.7f + icon
        label(c, m.title, x, box.top + pad + dp(config.num("titleSize")), config.num("titleSize"), box.right - x - pad, alpha, true)
        label(c, m.artist, x, box.top + pad + dp(config.num("titleSize") + config.num("textSize") + 7), config.num("textSize"), box.right - x - pad, alpha * 0.8f)
        if (m.duration > 0) bar(c, box.left + pad, box.bottom - pad - dp(46), box.right - pad, m.position.toFloat() / m.duration, accent)
        row(c, box, listOf(Triple("⏮", false, m.previous), Triple(if (m.playing) "❚❚" else "▶", true, m.toggle), Triple("⏭", false, m.next)), alpha, accent)
    }

    private fun home(c: Canvas, box: RectF, accent: Int, alpha: Float) {
        val pad = dp(config.num("pad"))
        val now = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val left = max(0L, timerEnd - SystemClock.elapsedRealtime())
        val head = if (timerEnd > 0) "%d:%02d".format(left / 60000, left / 1000 % 60) else now
        label(c, head, box.left + pad, box.top + pad + dp(28), 30, box.width() - 2 * pad, alpha, true)
        val battery = context.getSystemService(android.os.BatteryManager::class.java)
            .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        label(c, "Battery $battery%", box.left + pad, box.top + pad + dp(50), 13, box.width() - 2 * pad, alpha * 0.8f)
        if (config.flag("tools")) row(c, box, listOf(
            Triple("Torch", torch, { toggleTorch() }),
            Triple("1 min", false, { startTimer(1) }),
            Triple("5 min", false, { startTimer(5) }),
            Triple(if (timerEnd > 0) "Stop" else "10 min", false, { if (timerEnd > 0) stopTimer() else startTimer(10) })), alpha, accent)
    }

    private val ring = Runnable { timerEnd = 0L; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        show(Item("timer", "Timer finished", "Your countdown is over", glyph = "⏰")) }
    private fun startTimer(minutes: Int) { stopTimer(); timerEnd = SystemClock.elapsedRealtime() + minutes * 60000L
        timers.postDelayed(ring, minutes * 60000L); arm(); invalidate() }
    private fun stopTimer() { timers.removeCallbacks(ring); timerEnd = 0L; invalidate() }

    private fun toggleTorch() {
        runCatching {
            val manager = context.getSystemService(CameraManager::class.java)
            val id = manager.cameraIdList.first { manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            manager.setTorchMode(id, !torch); torch = !torch
        }
        invalidate()
    }

    private fun open(i: Item?) {
        runCatching {
            val pending = i?.open
            val pkg = i?.pkg ?: Bus.media?.pkg
            if (pending != null) pending.send()
            else if (pkg != null) context.packageManager.getLaunchIntentForPackage(pkg)
                ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        collapse.run()
    }

    private fun buzz() { if (config.flag("haptic")) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            buzz()
            val hit = hits.firstOrNull { it.first.contains(e.x, e.y) }
            if (hit != null) { hit.second(); arm() }
            else if (stage == Stage.EXPANDED) go(if (item != null) Stage.COMPACT else Stage.IDLE)
            else { go(Stage.EXPANDED); arm() }
            return true
        }
        override fun onLongPress(e: MotionEvent) { buzz(); open(item) }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            buzz()
            if (abs(velocityY) > abs(velocityX)) {
                if (velocityY < 0) go(if (item != null) Stage.COMPACT else Stage.IDLE) else { go(Stage.EXPANDED); arm() }
            } else {
                val media = Bus.media
                if (item != null) collapse.run() else if (media != null) { if (velocityX < 0) media.next() else media.previous() }
            }
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent) = gestures.onTouchEvent(event)

    fun destroy() { timers.removeCallbacksAndMessages(null) }
}
