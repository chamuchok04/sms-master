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
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.data.Prefs

/**
 * Interface accent colours (spec 3). The official icon and logos never change colour; only the app's
 * own accents do. [CONTRAST] is used only by Large and simple and is not offered as an accent.
 */
enum class Theme(val key: String, val label: String, val accentL: Long, val accentD: Long, val flat: Boolean = false) {
    ROYAL("royal", "Royal Blue", 0xFF4169D8, 0xFFA0B4EB),
    TEAL("teal", "Teal", 0xFF168A80, 0xFF8AC4BF),
    LAVENDER("lavender", "Lavender", 0xFF8358C5, 0xFFC1ABE2),
    COPPER("copper", "Copper", 0xFFD07839, 0xFFE7BB9C),
    ROSE("rose", "Rose", 0xFFC34D76, 0xFFE1A6BA),
    SLATE("slate", "Slate", 0xFF66727F, 0xFFB2B8BF),
    CONTRAST("contrast", "High contrast", 0xFF000000, 0xFFFFE600, flat = true);

    companion object {
        val ACCENTS = listOf(ROYAL, TEAL, LAVENDER, COPPER, ROSE, SLATE)
        fun of(k: String?) = values().firstOrNull { it.key == k } ?: ROYAL
    }
}

/**
 * Colour tokens. Mode is light, dark or AMOLED (black); the accent is one of [Theme.ACCENTS].
 * Surfaces are flat with subtle tonal separation, as the spec asks.
 */
class Palette(val dark: Boolean, val theme: Theme = Theme.ROYAL, val large: Boolean = false, val compact: Boolean = false,
              val amoled: Boolean = false, val spacious: Boolean = false, val msgSize: Int = 14) {
    private val hc = theme == Theme.CONTRAST
    val accent: Int = (if (dark) theme.accentD else theme.accentL).toInt()
    val accent2: Int = accent
    /** Text and icons drawn on top of [accent]. */
    val onAccent: Int = when {
        hc && dark -> 0xFF000000.toInt()
        hc -> 0xFFFFE600.toInt()
        dark -> 0xFF0B0D14.toInt()
        else -> 0xFFFFFFFF.toInt()
    }
    val bg: Int = when {
        hc -> if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        amoled -> 0xFF000000.toInt()
        dark -> 0xFF12151B.toInt()
        else -> 0xFFF6F7FA.toInt()
    }
    val surface = when { hc -> bg; amoled -> 0xFF13161A.toInt(); dark -> 0xFF1C222B.toInt(); else -> 0xFFFFFFFF.toInt() }
    val surface2 = when {
        hc -> if (dark) 0xFF1E1E1E.toInt() else 0xFFF0F0F0.toInt()
        amoled -> 0xFF1A1D22.toInt(); dark -> 0xFF232A35.toInt(); else -> 0xFFEDF1F8.toInt()
    }
    val text = if (dark) (if (hc) 0xFFFFFFFF.toInt() else 0xFFF1F4FA.toInt()) else (if (hc) 0xFF000000.toInt() else 0xFF182334.toInt())
    val muted = if (hc) (if (dark) 0xFFE0E0E0.toInt() else 0xFF222222.toInt()) else if (dark) 0xFFA9B4C4.toInt() else 0xFF627086.toInt()
    val line = when { hc -> text; amoled -> 0xFF272A30.toInt(); dark -> 0xFF303743.toInt(); else -> 0xFFE1E6EF.toInt() }
    val divider = if (hc) (if (dark) 0xFF666666.toInt() else 0xFF888888.toInt()) else if (dark) 0xFF262C36.toInt() else 0xFFEEF1F5.toInt()
    val off = if (dark) 0xFF4A4F63.toInt() else 0xFFCDD1DC.toInt()
    val accentSoft = if (hc) (if (dark) 0xFF3A3400.toInt() else 0xFFFFE600.toInt()) else mixA(accent, surface, if (dark) 0.22f else 0.13f)
    /** The active OTP card: the accent at 13% over the surface, as in the prototype. */
    val live = if (hc) (if (dark) 0xFF3A3400.toInt() else 0xFFFFF59A.toInt()) else mixA(accent, surface, if (dark) 0.18f else 0.13f)

    fun tag(t: Tag): Int = (if (dark) t.dark else t.light).toInt()
    fun tagSoft(t: Tag): Int = mixA((if (dark) t.light else t.light).toInt(), surface, if (dark) 0.24f else 0.09f)

    val green = tag(Tag.CREDIT)
    val greenText = tag(Tag.CREDIT)
    val greenSoft = tagSoft(Tag.CREDIT)
    val amber = 0xFFF2B01E.toInt()
    val amberSoft = tagSoft(Tag.BILL)
    val amberText = tag(Tag.BILL)
    val warnSoft = tagSoft(Tag.BILL)
    val warnText = tag(Tag.BILL)
    val red = tag(Tag.DEBIT)
    val redSoft = tagSoft(Tag.DEBIT)
    val inkChip = if (hc) accent else accent
    val onInkChip = onAccent
    val bubbleIn = surface
    val ripple = if (dark) 0x33FFFFFF else 0x1F151826
    /** Text size factor: Large and simple makes everything about a quarter bigger. */
    val scale: Float = if (large) 1.25f else 1f
    /** Surfaces are always flat now. */
    val flat: Boolean = true
    /** Vertical padding for message rows: compact, comfortable or spacious. */
    val rowPad: Int = when { compact -> 7; spacious -> 16; else -> 11 }

    fun background(): Drawable = ColorDrawable(bg)

    companion object {
        val TILE = intArrayOf(0xFF8358C5.toInt(), 0xFF168A80.toInt(), 0xFF4169D8.toInt(), 0xFFD07839.toInt(), 0xFFC34D76.toInt(), 0xFF66727F.toInt())

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(sh: Int) = (((a shr sh) and 0xFF) * (1 - t) + ((b shr sh) and 0xFF) * t).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        /** [a] laid over [base] at opacity [t]. */
        fun mixA(a: Int, base: Int, t: Float): Int = mix(base, a, t)

        /** system | light | dark | amoled */
        fun isDark(ctx: Context): Boolean = when (Prefs(ctx).theme) {
            "light" -> false
            "dark", "amoled" -> true
            else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

        fun of(ctx: Context): Palette {
            val pr = Prefs(ctx)
            val large = pr.largeMode
            val theme = if (large) Theme.CONTRAST else Theme.of(pr.colorTheme)
            return Palette(isDark(ctx), theme, large, !large && pr.density == "compact",
                pr.theme == "amoled", !large && pr.density == "spacious", pr.fontSize.coerceIn(12, 20))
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

    /** A message's semantic tag: symbol and label on a soft tint, so colour is never the only cue. */
    fun tagPill(t: Tag, size: Number = 11): TextView = text("${t.symbol} ${t.label}", size, 700, p.tag(t)).apply {
        background = rounded(p.tagSoft(t), 99)
        setPadding(dp(8), dp(3), dp(8), dp(3))
        contentDescription = t.label
    }

    /** Tag plus signed amount, for list rows: "↗ Debit  −₹2,450". */
    fun tagLine(t: Tag, amount: Long?, size: Number = 13): LinearLayout = row(8).apply {
        addView(tagPill(t))
        if (amount != null && amount > 0 && t != Tag.OTP && t != Tag.OFFER) {
            val shown = t.sign + `in`.acmpro.smsmaster.core.Rupees.show(amount)
            addView(text(shown, size, 700, p.tag(t)).apply {
                contentDescription = (when (t) { Tag.CREDIT, Tag.REFUND -> "plus "; Tag.DEBIT -> "minus "; else -> "" }) + `in`.acmpro.smsmaster.core.Rupees.show(amount)
            })
        }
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
