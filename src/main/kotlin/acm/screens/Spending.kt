package `in`.acmpro.smsmaster.screens

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.Spend
import `in`.acmpro.smsmaster.core.SpendView
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Db
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 0.8: one colour per spend category, the same everywhere. Mid tones that read on light and dark. */
object SpendLook {
    fun color(c: Spend.Category): Int = when (c) {
        Spend.Category.FOOD -> 0xFFE0703A.toInt()
        Spend.Category.SHOPPING -> 0xFF8B5CF6.toInt()
        Spend.Category.BILLS -> 0xFF2F80ED.toInt()
        Spend.Category.TRAVEL -> 0xFF14A38B.toInt()
        Spend.Category.FUEL -> 0xFFD4A017.toInt()
        Spend.Category.PEOPLE -> 0xFFD6457A.toInt()
        Spend.Category.OTHERS -> 0xFF8A94A6.toInt()
    }

    /**
     * Asks which category a payee belongs to and remembers the answer for every spend to it, past
     * and future. [done] runs on the UI thread once it's saved.
     */
    fun retag(a: MainActivity, payee: String?, current: Spend.Category, tagged: Boolean, done: () -> Unit) {
        if (payee == null || payee == "ATM cash") {
            a.info("Can't change this one", if (payee == null) "The message doesn't say who was paid, so there's no payee to tag. It stays in Others."
                else "Cash taken out at an ATM stays in Others.")
            return
        }
        val cats = Spend.Category.values().toList()
        val labels = cats.map { (if (it == current) "✓  " else "      ") + it.label }.toMutableList()
        if (tagged) labels.add("      Go back to the built-in category")
        a.choose("Category for $payee", labels) { i ->
            val pick = cats.getOrNull(i)
            Bg.run {
                Db.get(a).setPayeeTag(Spend.key(payee), payee, pick?.key)
                Bg.ui { done() }
            }
        }
    }
}

/** A ring chart of spend categories. Tap a slice to open it. */
class DonutView(ctx: Context, private val sizeDp: Int) : View(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val box = RectF()
    private var parts: List<Pair<Int, Float>> = emptyList()
    private var top = ""
    private var bottom = ""
    var onSlice: ((Int) -> Unit)? = null

    fun set(parts: List<Pair<Int, Float>>, top: String, bottom: String, textColor: Int, mutedColor: Int, typeface: android.graphics.Typeface?) {
        this.parts = parts; this.top = top; this.bottom = bottom
        big.color = textColor; small.color = mutedColor
        big.typeface = typeface
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (sizeDp * density).toInt()
        setMeasuredDimension(resolveSize(s, widthMeasureSpec).coerceAtMost(s), resolveSize(s, heightMeasureSpec).coerceAtMost(s))
    }

    private fun geometry(): Triple<Float, Float, Float> {
        val s = minOf(width, height).toFloat()
        val stroke = s * 0.16f
        return Triple(width / 2f, height / 2f, s / 2f - stroke / 2f - 2 * density)
    }

    override fun onDraw(c: Canvas) {
        val (cx, cy, r) = geometry()
        val stroke = minOf(width, height) * 0.16f
        ring.strokeWidth = stroke
        box.set(cx - r, cy - r, cx + r, cy + r)
        val gap = if (parts.size > 1) 1.6f else 0f
        var start = -90f
        if (parts.isEmpty()) { ring.color = small.color and 0x33FFFFFF; c.drawArc(box, 0f, 360f, false, ring) }
        for ((color, frac) in parts) {
            val sweep = 360f * frac
            ring.color = color
            if (sweep > gap) c.drawArc(box, start + gap / 2, sweep - gap, false, ring)
            start += sweep
        }
        big.textSize = r * 0.30f
        small.textSize = r * 0.17f
        c.drawText(top, cx, cy + big.textSize * 0.15f, big)
        c.drawText(bottom, cx, cy + big.textSize * 0.15f + small.textSize * 1.4f, small)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (onSlice == null || parts.isEmpty()) return false
        if (e.action == MotionEvent.ACTION_DOWN) return true
        if (e.action != MotionEvent.ACTION_UP) return true
        val (cx, cy, r) = geometry()
        val dx = e.x - cx; val dy = e.y - cy
        val d = Math.sqrt((dx * dx + dy * dy).toDouble())
        val stroke = minOf(width, height) * 0.16f
        if (d < r - stroke) return true      // the middle of the ring isn't a slice
        val ang = ((Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())) + 90 + 360) % 360).toFloat()
        var acc = 0f
        for ((i, p) in parts.withIndex()) {
            acc += 360f * p.second
            if (ang <= acc) { performClick(); onSlice?.invoke(i); return true }
        }
        onSlice?.invoke(parts.size - 1)
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}

/** The spends in one category for one month, newest first. Tap a spend to change its payee's category. */
class SpendListScreen(
    a: MainActivity, private val category: Spend.Category, private val monthLabel: String,
    private val showAmounts: Boolean,
    /** This category's spends for the month, worked out with the given payee tags. */
    private val source: (Map<String, String>) -> List<SpendView.Item>,
    private val onChanged: () -> Unit
) : Screen(a) {
    private var items: List<SpendView.Item> = emptyList()
    private lateinit var body: LinearLayout
    private val eye = EyeToggle(a, "amounts") { render() }
    private var tags: Map<String, String> = emptyMap()

    override fun build(): View {
        val (root, b) = a.page(a.header(category.label, true, eye.button))
        body = b
        if (showAmounts) eye.set(true)
        return root
    }

    override fun onBackground() { eye.set(false) }

    override fun onShow() {
        Bg.run { val t = Db.get(a).payeeTags(); Bg.ui { tags = t; items = source(t); render() } }
    }

    private fun amt(v: Long) = if (eye.shown) Rupees.show(v) else Rupees.MASKED

    private fun render() {
        body.removeAllViews()
        val total = items.sumOf { it.amount }
        body.addView(ui.text("$monthLabel · ${items.size} ${if (items.size == 1) "spend" else "spends"} · ${amt(total)}", 14, 700, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })
        if (items.isEmpty()) {
            body.addView(ui.card(20, 16).apply { addView(ui.text("Nothing left in this category for $monthLabel.", 13, 500, p.muted)) })
            return
        }
        val box = ui.card(20, 0)
        val fmt = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        for ((i, sp) in items.withIndex()) {
            if (i > 0) box.addView(ui.divider())
            val r = ui.row(12, 16, 12)
            val col = ui.col(2)
            col.addView(ui.text(sp.payee ?: "Payee not named in the message", 14, 700, if (sp.payee == null) p.muted else p.text, 2))
            val bankName = sp.bank?.let { k -> `in`.acmpro.smsmaster.core.Banks.of(k)?.short ?: k.uppercase(Locale.ROOT) }
            col.addView(ui.text(listOfNotNull(fmt.format(Date(sp.date)), bankName).joinToString(" · "), 12, 500, p.muted, 1))
            r.addView(col, ui.lp(0, ui.wrap(), 1f))
            r.addView(ui.text(amt(sp.amount), 14, 800).apply { gravity = Gravity.END })
            r.background = ui.ripple(null); r.isClickable = true; r.isFocusable = true
            val tagged = sp.payee?.let { pe -> tags.containsKey(Spend.key(pe)) } ?: false
            r.setOnClickListener {
                SpendLook.retag(a, sp.payee, category, tagged) {
                    // The spend leaves this list when its payee moves to another category.
                    Bg.run {
                        val t = Db.get(a).payeeTags()
                        Bg.ui { tags = t; items = source(t); render(); onChanged() }
                    }
                }
            }
            r.contentDescription = (sp.payee ?: "Payee not named") + ", " + fmt.format(Date(sp.date)) + ", " + (if (eye.shown) Rupees.show(sp.amount) else "amount hidden") + ". Tap to change its category."
            box.addView(r)
        }
        body.addView(box)
        body.addView(ui.text("Tap a spend to move its payee to another category. Every spend to that payee moves with it, and new ones follow.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }
}
