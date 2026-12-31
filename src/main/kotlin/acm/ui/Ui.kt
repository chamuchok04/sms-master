package `in`.acmpro.smsmaster.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.data.Prefs

/** One of the six colour themes. Each has a light and a dark set; [flat] themes get no gradient. */
enum class Theme(
    val key: String, val label: String,
    val accentL: Long, val accent2L: Long, val topL: Long, val bottomL: Long,
    val accentD: Long, val accent2D: Long, val topD: Long, val bottomD: Long,
    val flat: Boolean = false
) {
    // The default theme takes its blues from the SMS Master icon's gradient (#359FFA -> #1B58D6 -> #173DB1).
    OCEAN("ocean", "Ocean", 0xFF1B58D6, 0xFF359FFA, 0xFFE8F1FB, 0xFFE6EEFC, 0xFF5AA8FF, 0xFF8CC8FF, 0xFF0B1526, 0xFF0C1532),
    FOREST("forest", "Forest", 0xFF1F6B45, 0xFFB8901C, 0xFFECF3EC, 0xFFF7F2E2, 0xFF5CC28A, 0xFFE0C068, 0xFF0D1712, 0xFF17150C),
    SUNSET("sunset", "Sunset", 0xFFD85A12, 0xFF3A3F47, 0xFFFFF0E5, 0xFFF2F0EE, 0xFFFF9A55, 0xFFB0B6BF, 0xFF1B140F, 0xFF141516),
    ROYAL("royal", "Royal", 0xFF4338CA, 0xFF8B78E6, 0xFFEDECFB, 0xFFF4EEFC, 0xFF8E87F5, 0xFFC4B5FD, 0xFF100F22, 0xFF17122A),
    SLATE("slate", "Slate", 0xFF46607E, 0xFF1F9E7B, 0xFFEDF0F5, 0xFFE8F5F0, 0xFF8FA6C4, 0xFF5EDDB5, 0xFF11151B, 0xFF0E1A16),
    CONTRAST("contrast", "High contrast", 0xFF000000, 0xFFFFE600, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFE600, 0xFFFFE600, 0xFF000000, 0xFF000000, flat = true);

    companion object { fun of(k: String?) = values().firstOrNull { it.key == k } ?: OCEAN }
}

/** Colour tokens for the chosen theme, light or dark. */
class Palette(val dark: Boolean, val theme: Theme = Theme.OCEAN, val large: Boolean = false, val compact: Boolean = false) {
    private val hc = theme == Theme.CONTRAST
    val accent: Int = (if (dark) theme.accentD else theme.accentL).toInt()
    val accent2: Int = (if (dark) theme.accent2D else theme.accent2L).toInt()
    /** Text and icons drawn on top of [accent]. */
    val onAccent: Int = when {
        hc && dark -> 0xFF000000.toInt()
        hc -> 0xFFFFE600.toInt()
        dark -> 0xFF0B0D14.toInt()
        else -> 0xFFFFFFFF.toInt()
    }
    val bg: Int = if (hc) (if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()) else (if (dark) theme.topD else theme.topL).toInt()
    private val bgBottom: Int = (if (dark) theme.bottomD else theme.bottomL).toInt()
    val surface = if (hc) bg else if (dark) 0xFF1A1D29.toInt() else 0xFFFFFFFF.toInt()
    val surface2 = if (hc) (if (dark) 0xFF1E1E1E.toInt() else 0xFFF0F0F0.toInt()) else if (dark) 0xFF242838.toInt() else 0xFFF1F2F6.toInt()
    val text = if (dark) (if (hc) 0xFFFFFFFF.toInt() else 0xFFECEEF5.toInt()) else (if (hc) 0xFF000000.toInt() else 0xFF151826.toInt())
    val muted = if (hc) (if (dark) 0xFFE0E0E0.toInt() else 0xFF222222.toInt()) else if (dark) 0xFFA3A8BA.toInt() else 0xFF5E6475.toInt()
    val line = if (hc) text else if (dark) 0xFF2C3142.toInt() else 0xFFE4E6EE.toInt()
    val divider = if (hc) (if (dark) 0xFF666666.toInt() else 0xFF888888.toInt()) else if (dark) 0xFF262A3A.toInt() else 0xFFEEF0F4.toInt()
    val off = if (dark) 0xFF4A4F63.toInt() else 0xFFCDD1DC.toInt()
    val accentSoft = if (hc) (if (dark) 0xFF3A3400.toInt() else 0xFFFFE600.toInt()) else (accent and 0x00FFFFFF) or (if (dark) 0x40000000 else 0x1F000000)
    /** The live OTP row: a slightly different shade from the cards around it. */
    val live = if (hc) (if (dark) 0xFF3A3400.toInt() else 0xFFFFF59A.toInt()) else (accent2 and 0x00FFFFFF) or (if (dark) 0x33000000 else 0x24000000)
    val green = 0xFF0E9F77.toInt()
    val greenText = if (dark) 0xFF5EE0B5.toInt() else 0xFF0B7A5C.toInt()
    val greenSoft = if (dark) 0xFF123B30.toInt() else 0xFFE3F6EF.toInt()
    val amber = 0xFFF2B01E.toInt()
    val amberSoft = if (dark) 0xFF3A2F10.toInt() else 0xFFFFF3D1.toInt()
    val amberText = if (dark) 0xFFFFD57A.toInt() else 0xFF6B4A00.toInt()
    val warnSoft = if (dark) 0xFF3A2C12.toInt() else 0xFFFFF6E5.toInt()
    val warnText = if (dark) 0xFFFFD57A.toInt() else 0xFF6B4A00.toInt()
    val red = if (dark) 0xFFFF8A8A.toInt() else 0xFFC0362C.toInt()
    val redSoft = if (dark) 0xFF3A1616.toInt() else 0xFFFDE8E6.toInt()
    val inkChip = if (hc) accent else if (dark) 0xFFECEEF5.toInt() else 0xFF151826.toInt()
    val onInkChip = if (hc) onAccent else if (dark) 0xFF151826.toInt() else 0xFFFFFFFF.toInt()
    val bubbleIn = surface
    val ripple = if (dark) 0x33FFFFFF else 0x1F151826
    /** Text size factor: Large and simple makes everything about a quarter bigger. */
    val scale: Float = if (large) 1.25f else 1f
    /** High contrast and Large and simple stay flat; every other theme gets a soft gradient. */
    val flat: Boolean = theme.flat || large

    /** Screen background: a subtle top-to-bottom gradient in the theme's two tints. */
    fun background(): Drawable = if (flat) ColorDrawable(bg) else {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(bg, mix(bg, bgBottom, 0.5f), bgBottom))
        if (dark) Cosmic(g, accent, accent2) else g
    }

    companion object {
        const val INDIGO = 0xFF4F46E5.toInt()
        val TILE = intArrayOf(0xFF8B5CF6.toInt(), 0xFF0E9F77.toInt(), 0xFF1F84E0.toInt(), 0xFFEA7A1A.toInt(), 0xFFD9467A.toInt(), 0xFF5E6475.toInt())

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(sh: Int) = (((a shr sh) and 0xFF) * (1 - t) + ((b shr sh) and 0xFF) * t).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun isDark(ctx: Context): Boolean = when (Prefs(ctx).theme) {
            "light" -> false
            "dark" -> true
            else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

        fun of(ctx: Context): Palette {
            val pr = Prefs(ctx)
            val large = pr.largeMode
            val theme = if (large) Theme.CONTRAST else Theme.of(pr.colorTheme)
            return Palette(isDark(ctx), theme, large, !large && pr.density == "compact")
        }

        /** Accent for notifications, which sit on the system's own background. */
        fun notifColor(ctx: Context): Int {
            val t = Theme.of(Prefs(ctx).colorTheme)
            return if (t == Theme.CONTRAST) 0xFF000000.toInt() else t.accentL.toInt()
        }
    }
}

/** Small view-building kit. Everything is code: no layouts, no AndroidX. */
class Ui(val ctx: Context, val p: Palette) {
    fun dp(v: Number): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()
    fun dpf(v: Number): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics)

    fun font(weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, weight, false)
        else if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    fun rounded(color: Int, radiusDp: Number, strokeColor: Int = 0, strokeDp: Number = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dpf(radiusDp)
            if (strokeColor != 0) setStroke(dp(strokeDp).coerceAtLeast(1), strokeColor)
        }

    fun corners(color: Int, tl: Number, tr: Number, br: Number, bl: Number): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadii = floatArrayOf(dpf(tl), dpf(tl), dpf(tr), dpf(tr), dpf(br), dpf(br), dpf(bl), dpf(bl))
    }

    fun ripple(content: Drawable?, radiusDp: Number = 0): Drawable {
        val mask = rounded(Color.WHITE, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(p.ripple), content, mask)
    }

    fun text(s: CharSequence, sizeSp: Number = 14, weight: Int = 400, color: Int = p.text, lines: Int = 0): TextView =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat() * p.scale)
            typeface = font(weight)
            setTextColor(color)
            includeFontPadding = false
            setLineSpacing(dpf(sizeSp.toFloat() * p.scale * 0.28f), 1f)
            if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END }
        }

    fun icon(res: Int, color: Int, sizeDp: Number = 22): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(color)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun col(gapDp: Number = 0, padH: Number = 0, padV: Number = 0): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        if (gapDp.toFloat() > 0) { dividerDrawable = gap(gapDp); showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE }
    }

    fun row(gapDp: Number = 0, padH: Number = 0, padV: Number = 0, center: Boolean = true): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        if (center) gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        if (gapDp.toFloat() > 0) { dividerDrawable = gap(gapDp); showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE }
    }

    private fun gap(d: Number) = GradientDrawable().apply { setSize(dp(d), dp(d)); setColor(Color.TRANSPARENT) }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun wrap() = ViewGroup.LayoutParams.WRAP_CONTENT
    fun match() = ViewGroup.LayoutParams.MATCH_PARENT

    fun card(radius: Number = 20, pad: Number = 16, color: Int = p.surface): LinearLayout = col(0, pad, pad).apply {
        background = rounded(color, radius)
    }

    /** Coloured rounded square with a white line icon, as in the mock's message tiles. */
    fun tile(res: Int, color: Int, sizeDp: Number = 46, radius: Number = 14, iconColor: Int = Color.WHITE): FrameLayout =
        FrameLayout(ctx).apply {
            background = rounded(color, radius)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            val i = ImageView(ctx).apply { setImageResource(res); setColorFilter(iconColor) }
            val s = dp(sizeDp.toFloat() * 0.48f)
            addView(i, FrameLayout.LayoutParams(s, s, Gravity.CENTER))
        }

    fun avatar(initials: String, color: Int, sizeDp: Number = 46): TextView = text(initials, sizeDp.toFloat() / 2.9f, 800, Color.WHITE).apply {
        gravity = Gravity.CENTER
        background = rounded(color, sizeDp.toFloat() / 2)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun primaryButton(label: String, heightDp: Number = 52, onClick: () -> Unit): TextView = text(label, 15, 700, p.onAccent).apply {
        gravity = Gravity.CENTER
        background = ripple(rounded(p.accent, 16), 16)
        minHeight = dp(heightDp.toFloat() * p.scale)
        setPadding(dp(16), 0, dp(16), 0)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun outlineButton(label: String, heightDp: Number = 52, color: Int = p.text, border: Int = p.line, onClick: () -> Unit): TextView =
        text(label, 15, 700, color).apply {
            gravity = Gravity.CENTER
            background = ripple(rounded(p.surface, 16, border, 1.5), 16)
            minHeight = dp(heightDp.toFloat() * p.scale)
            setPadding(dp(16), 0, dp(16), 0)
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }

    fun softButton(label: String, onClick: () -> Unit): TextView = text(label, 13, 700, p.accent).apply {
        gravity = Gravity.CENTER
        background = ripple(rounded(p.accentSoft, 12), 12)
        minHeight = dp(40 * p.scale); minWidth = dp(48)
        setPadding(dp(14), 0, dp(14), 0)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun iconButton(res: Int, desc: String, color: Int = p.text, onClick: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        val i = ImageView(ctx).apply { setImageResource(res); setColorFilter(color); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        addView(i, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        background = ripple(null, 22)
        contentDescription = desc
        isClickable = true; isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener { onClick() }
    }

    fun pill(label: String, bg: Int, fg: Int, size: Number = 12, weight: Int = 700): TextView = text(label, size, weight, fg).apply {
        background = rounded(bg, 99)
        setPadding(dp(9), dp(4), dp(9), dp(4))
    }

    fun sectionTitle(s: String): TextView = text(s.uppercase(), 13, 800, p.muted).apply {
        letterSpacing = 0.05f
        setPadding(dp(4), dp(10), dp(4), 0)
    }

    fun h1(s: String, size: Number = 28): TextView = text(s, size, 800)

    fun divider(insetDp: Number = 16): View = View(ctx).apply {
        setBackgroundColor(p.divider)
        layoutParams = LinearLayout.LayoutParams(match(), dp(1)).apply { leftMargin = dp(insetDp); rightMargin = dp(insetDp) }
    }

    fun space(hDp: Number): View = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, dp(hDp)) }

    /** A switch drawn to match the mock (track 52x32, white knob). */
    @SuppressLint("ClickableViewAccessibility")
    fun toggle(on: Boolean, desc: String, onChange: (Boolean) -> Unit): FrameLayout {
        val f = FrameLayout(ctx)
        val knob = View(ctx).apply { background = rounded(Color.WHITE, 13) }
        f.addView(knob, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER_VERTICAL))
        f.setPadding(dp(3), dp(3), dp(3), dp(3))
        f.layoutParams = LinearLayout.LayoutParams(dp(52), dp(32))
        f.contentDescription = desc
        f.isClickable = true; f.isFocusable = true
        var state = on
        fun paint() {
            f.background = rounded(if (state) p.accent else p.off, 16)
            (knob.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER_VERTICAL or (if (state) Gravity.END else Gravity.START)
            knob.requestLayout()
            f.stateDescription(if (state) "On" else "Off")
        }
        paint()
        f.setOnClickListener { state = !state; paint(); onChange(state) }
        f.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Switch"; info.isCheckable = true; info.isChecked = state
            }
        }
        return f
    }

    private fun View.stateDescription(s: String) { if (Build.VERSION.SDK_INT >= 30) stateDescription = s }

    /** Segmented control (Off / Notification / Pop-up). */
    fun segmented(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit): LinearLayout {
        val r = row(4, 4, 4)
        r.background = rounded(p.surface2, 14)
        val views = ArrayList<TextView>()
        fun paint(sel: String) {
            for ((i, v) in views.withIndex()) {
                val on = options[i].first == sel
                v.background = if (on) rounded(p.surface, 11) else null
                if (Build.VERSION.SDK_INT >= 28) v.elevation = if (on) dpf(1) else 0f
                v.setTextColor(if (on) p.text else p.muted)
                v.isSelected = on
            }
        }
        for ((key, label) in options) {
            val t = text(label, 13, 700).apply {
                gravity = Gravity.CENTER; minHeight = dp(40 * p.scale)
                isClickable = true; isFocusable = true
                setOnClickListener { paint(key); onPick(key) }
            }
            views.add(t)
            r.addView(t, lp(0, dp(40 * p.scale), 1f))
        }
        paint(selected)
        return r
    }

    /** Settings-style row: optional tile, title + subtitle, trailing view or chevron. */
    fun listRow(title: String, sub: String?, tileRes: Int = 0, tileColor: Int = 0, trailing: View? = null, chevron: Boolean = false, onClick: (() -> Unit)? = null): LinearLayout {
        val r = row(12, 16, 12)
        r.minimumHeight = dp(56 * p.scale)
        if (tileRes != 0) r.addView(tile(tileRes, tileColor, 36, 11))
        val c = col(2)
        c.addView(text(title, 14, 700))
        if (sub != null) c.addView(text(sub, 12, 400, p.muted))
        r.addView(c, lp(0, wrap(), 1f))
        if (trailing != null) r.addView(trailing)
        if (chevron) r.addView(icon(R.drawable.ic_chevron, p.muted, 18))
        if (onClick != null) {
            r.background = ripple(null, 0)
            r.isClickable = true; r.isFocusable = true
            r.setOnClickListener { onClick() }
        }
        return r
    }

    fun progress(): ProgressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = false; max = 100
        progressTintList = ColorStateList.valueOf(p.green)
        progressBackgroundTintList = ColorStateList.valueOf(p.line)
        layoutParams = LinearLayout.LayoutParams(match(), dp(6))
    }

    fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetter() }
        return when {
            parts.isEmpty() -> "#"
            parts.size == 1 -> parts[0].take(1).uppercase()
            else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
        }
    }

    fun colorFor(key: String): Int = Palette.TILE[(key.hashCode() and 0x7fffffff) % (Palette.TILE.size - 1)]

    /** A hairline that fades out at both ends, for separating messages without boxing them in. */
    fun fadeLine(insetDp: Number = 16, heightDp: Number = 1): View = View(ctx).apply {
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(p.line and 0x00FFFFFF, p.line, p.line and 0x00FFFFFF))
        layoutParams = LinearLayout.LayoutParams(match(), dp(heightDp)).apply { leftMargin = dp(insetDp); rightMargin = dp(insetDp) }
    }

    /** A day heading with faded lines on both sides: ——  Today  —— */
    fun dayLabel(s: String): LinearLayout = row(10, 20, 0).apply {
        setPadding(dp(20), dp(14), dp(20), dp(6))
        fun side(rev: Boolean) = View(ctx).apply {
            val c = intArrayOf(p.line and 0x00FFFFFF, p.line)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, if (rev) c.reversedArray() else c)
        }
        addView(side(false), LinearLayout.LayoutParams(0, dp(1), 1f))
        addView(text(s, 12, 700, p.muted))
        addView(side(true), LinearLayout.LayoutParams(0, dp(1), 1f))
    }

    /** A filter chip like the inbox's: filled when selected. */
    fun chip(label: String, on: Boolean, onClick: () -> Unit): TextView = text(label, 13, 700, if (on) p.onInkChip else p.text).apply {
        background = ripple(rounded(if (on) p.inkChip else p.surface, 99, if (on) 0 else p.line, if (on) 0 else 1), 99)
        setPadding(dp(16), 0, dp(16), 0)
        gravity = Gravity.CENTER; minHeight = dp(if (p.large) 48 else 38)
        isClickable = true; isFocusable = true; isSelected = on
        contentDescription = if (on) "$label, selected" else label
        setOnClickListener { onClick() }
    }

    /**
     * The message text with its key parts picked out: amounts, OTPs, dates, card and reference numbers
     * in bold and colour, and words like debited or credited tinted red or green.
     */
    fun highlight(body: String, ref: Long = System.currentTimeMillis()): CharSequence {
        val hits = try { `in`.acmpro.smsmaster.core.KeyTerms.find(body, ref) } catch (_: Exception) { emptyList() }
        if (hits.isEmpty()) return body
        val s = android.text.SpannableString(body)
        val f = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        fun bold(r: IntRange) = s.setSpan(android.text.style.StyleSpan(Typeface.BOLD), r.first, r.last + 1, f)
        fun color(r: IntRange, c: Int) = s.setSpan(android.text.style.ForegroundColorSpan(c), r.first, r.last + 1, f)
        for (h in hits) {
            val r = h.range
            when (h.kind) {
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.AMOUNT -> { bold(r); color(r, p.accent) }
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.CODE -> {
                    bold(r); color(r, p.accent)
                    s.setSpan(android.text.style.TypefaceSpan("monospace"), r.first, r.last + 1, f)
                    s.setSpan(android.text.style.BackgroundColorSpan(p.accentSoft), r.first, r.last + 1, f)
                }
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.DATE -> { bold(r); color(r, p.amberText) }
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.ACCOUNT, `in`.acmpro.smsmaster.core.KeyTerms.Kind.REF -> bold(r)
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.GOOD -> { bold(r); color(r, p.greenText) }
                `in`.acmpro.smsmaster.core.KeyTerms.Kind.BAD -> { bold(r); color(r, p.red) }
            }
        }
        return s
    }
}


/**
 * Dark theme background: the theme's gradient with a faint nebula in its two accents and a scatter
 * of tiny, dim stars. Kept very low in contrast so text on top stays easy to read. Drawn once per
 * size, with fixed positions, so it never moves or flickers.
 */
class Cosmic(private val base: Drawable, private val a1: Int, private val a2: Int) : Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val density = android.content.res.Resources.getSystem().displayMetrics.density
    private var stars = FloatArray(0)     // x, y, radius, alpha per star

    override fun onBoundsChange(b: android.graphics.Rect) {
        base.bounds = b
        val rnd = java.util.Random(20261223L)
        val areaDp = (b.width() / density) * (b.height() / density)
        val n = (areaDp / 3400f).toInt().coerceIn(25, 120)
        stars = FloatArray(n * 4)
        for (i in 0 until n) {
            stars[i * 4] = b.left + rnd.nextFloat() * b.width()
            stars[i * 4 + 1] = b.top + rnd.nextFloat() * b.height()
            val big = rnd.nextFloat() < 0.12f
            stars[i * 4 + 2] = density * (if (big) 1.1f + rnd.nextFloat() * 0.5f else 0.5f + rnd.nextFloat() * 0.5f)
            stars[i * 4 + 3] = if (big) 50f + rnd.nextFloat() * 35f else 18f + rnd.nextFloat() * 30f
        }
    }

    private fun glow(c: android.graphics.Canvas, cx: Float, cy: Float, r: Float, color: Int, alpha: Int) {
        if (r <= 0f) return
        val inner = (color and 0x00FFFFFF) or (alpha shl 24)
        paint.shader = android.graphics.RadialGradient(cx, cy, r, intArrayOf(inner, inner and 0x00FFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, paint)
        paint.shader = null
    }

    override fun draw(c: android.graphics.Canvas) {
        base.draw(c)
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat(); val h = b.height().toFloat(); val big = Math.max(w, h)
        // faint nebula
        glow(c, b.left + w * 0.82f, b.top + h * 0.18f, big * 0.45f, a1, 0x1C)
        glow(c, b.left + w * 0.12f, b.top + h * 0.72f, big * 0.42f, a2, 0x16)
        glow(c, b.left + w * 0.55f, b.top + h * 0.48f, big * 0.25f, Palette.mix(a1, a2, 0.5f), 0x0C)
        // stars, slightly tinted toward the accent
        val tint = Palette.mix(0xFFFFFFFF.toInt(), a1, 0.15f)
        paint.color = tint
        var i = 0
        while (i < stars.size) {
            paint.alpha = stars[i + 3].toInt()
            c.drawCircle(stars[i], stars[i + 1], stars[i + 2], paint)
            i += 4
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Framework API") override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}
