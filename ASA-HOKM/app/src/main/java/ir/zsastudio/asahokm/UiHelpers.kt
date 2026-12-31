package ir.zsastudio.asahokm

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared design system — "Royal Persian Gaming":
 * deep navy surfaces, Persian gold trim, turquoise accents, ivory text,
 * Vazirmatn typography, gradient pill CTAs, ornate gold-ring panels.
 */
object Palette {
    val NAVY = Color.parseColor("#10182B")
    val NAVY2 = Color.parseColor("#182238")
    val PANEL = Color.parseColor("#141E36")
    val PANEL2 = Color.parseColor("#1B2745")
    val PANEL_LINE = Color.parseColor("#2E4470")
    val GOLD = Color.parseColor("#D6AD55")
    val GOLD_LIGHT = Color.parseColor("#F3D27A")
    val GOLD_DEEP = Color.parseColor("#9A7420")
    val GOLD_DARK = Color.parseColor("#8A6D2C")
    val GOLD_TEXT_DARK = Color.parseColor("#2A1D05")
    val TURQ = Color.parseColor("#22B8A7")
    val TURQ_DARK = Color.parseColor("#147D70")
    val GREEN_TOP = Color.parseColor("#2FBF71")
    val GREEN_BOTTOM = Color.parseColor("#0E7A4C")
    val BLUE_TOP = Color.parseColor("#3E9BE9")
    val BLUE_BOTTOM = Color.parseColor("#1D63C8")
    val PURPLE_TOP = Color.parseColor("#9B6BE3")
    val PURPLE_BOTTOM = Color.parseColor("#6D3FC4")
    val RED_TOP = Color.parseColor("#E85D75")
    val RED_BOTTOM = Color.parseColor("#B3232F")
    val IVORY = Color.parseColor("#F2E6CD")
    val BURGUNDY = Color.parseColor("#842D3A")
    val TEXT_SUB = Color.parseColor("#9DB4D8")
    val CARD_RED = Color.parseColor("#B3232F")
    val CARD_BLACK = Color.parseColor("#22252E")
    val TABLE_GREEN_TOP = Color.parseColor("#22614C")
    val TABLE_GREEN_BOTTOM = Color.parseColor("#0B211A")
    val TABLE_BURGUNDY_TOP = Color.parseColor("#5E2A3C")
    val TABLE_BURGUNDY_BOTTOM = Color.parseColor("#240D16")
    val TABLE_TEAL_TOP = Color.parseColor("#17655F")
    val TABLE_TEAL_BOTTOM = Color.parseColor("#072A28")
    val ONLINE_GREEN = Color.parseColor("#3DDC84")
}

object Fonts {
    private var regular: Typeface? = null
    private var medium: Typeface? = null
    private var semibold: Typeface? = null
    private var bold: Typeface? = null
    private var loaded = false

    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            regular = Typeface.createFromAsset(ctx.assets, "fonts/vazirmatn-regular.ttf")
            medium = Typeface.createFromAsset(ctx.assets, "fonts/vazirmatn-medium.ttf")
            semibold = Typeface.createFromAsset(ctx.assets, "fonts/vazirmatn-semibold.ttf")
            bold = Typeface.createFromAsset(ctx.assets, "fonts/vazirmatn-bold.ttf")
        } catch (e: Exception) { /* fall back to platform typefaces */ }
    }

    fun regular(ctx: Context): Typeface { load(ctx); return regular ?: Typeface.DEFAULT }
    fun medium(ctx: Context): Typeface { load(ctx); return medium ?: Typeface.DEFAULT }
    fun semibold(ctx: Context): Typeface { load(ctx); return semibold ?: Typeface.DEFAULT }
    fun bold(ctx: Context): Typeface { load(ctx); return bold ?: Typeface.DEFAULT_BOLD }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

fun faNum(n: Any): String {
    val digits = "۰۱۲۳۴۵۶۷۸۹"
    return n.toString().map { c -> if (c.isDigit()) digits[c.digitToInt()] else c }.joinToString("")
}

/** Persian digits with thousands grouping, e.g. 12٬500 */
fun faGrouped(n: Int): String {
    val neg = n < 0
    val digits = kotlin.math.abs(n).toString()
    val sb = StringBuilder()
    for (i in digits.indices) {
        if (i > 0 && (digits.length - i) % 3 == 0) sb.append("٬")
        sb.append(digits[i])
    }
    return (if (neg) "-" else "") + faNum(sb.toString())
}

fun roundedBg(fill: Int, stroke: Int? = null, strokeWidthDp: Int = 2, radiusDp: Int = 12, ctx: Context): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = ctx.dp(radiusDp).toFloat()
    d.setColor(fill)
    if (stroke != null) d.setStroke(ctx.dp(strokeWidthDp), stroke)
    return d
}

fun pillBg(fill: Int, stroke: Int? = null, strokeWidthDp: Int = 1, ctx: Context): GradientDrawable =
    roundedBg(fill, stroke, strokeWidthDp, 999, ctx)

fun gradientBg(top: Int, bottom: Int, radiusDp: Int = 0, ctx: Context): GradientDrawable {
    val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = ctx.dp(radiusDp).toFloat()
    return d
}

fun verticalGradientBg(top: Int, bottom: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1, ctx: Context): GradientDrawable {
    val d = gradientBg(top, bottom, radiusDp, ctx)
    if (stroke != null) d.setStroke(ctx.dp(strokeDp), stroke)
    return d
}

fun ovalBg(fill: Int, stroke: Int, ctx: Context): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.OVAL
    d.setColor(fill)
    d.setStroke(ctx.dp(2), stroke)
    return d
}

/** Ornate panel: navy fill, thin gold trim, soft elevation baked via padding-friendly radius. */
fun Context.panelBg(fill: Int = Palette.PANEL): GradientDrawable =
    roundedBg(fill, Palette.PANEL_LINE, 1, 18, this)

fun Context.goldPanelBg(fill: Int = Palette.PANEL2): GradientDrawable =
    roundedBg(fill, Palette.GOLD, 1, 18, this)

fun Context.mkText(
    text: String,
    sizeSp: Float = 15f,
    color: Int = Palette.IVORY,
    bold: Boolean = false,
    serif: Boolean = false,
    gravity: Int = Gravity.CENTER,
): TextView {
    val tv = TextView(this)
    tv.text = text
    tv.textSize = sizeSp
    tv.setTextColor(color)
    tv.gravity = gravity
    tv.typeface = when {
        serif || bold -> Fonts.bold(this)
        else -> Fonts.medium(this)
    }
    tv.includeFontPadding = false
    return tv
}

/** Gradient pill CTA. [kind]: gold|green|blue|purple|red|navy */
fun Context.ctaButton(text: String, kind: String = "navy", fg: Int = Color.WHITE, sizeSp: Float = 16f, bold: Boolean = true): Button {
    val b = Button(this)
    b.text = text
    b.textSize = sizeSp
    b.isAllCaps = false
    b.typeface = if (bold) Fonts.bold(this) else Fonts.semibold(this)
    b.includeFontPadding = false
    b.stateListAnimator = null
    val (top, bottom, stroke, textColor) = when (kind) {
        "gold" -> Quad(Palette.GOLD_LIGHT, Palette.GOLD_DEEP, Palette.GOLD_TEXT_DARK, Palette.GOLD_TEXT_DARK)
        "green" -> Quad(Palette.GREEN_TOP, Palette.GREEN_BOTTOM, Color.WHITE, Color.WHITE)
        "blue" -> Quad(Palette.BLUE_TOP, Palette.BLUE_BOTTOM, Color.WHITE, Color.WHITE)
        "purple" -> Quad(Palette.PURPLE_TOP, Palette.PURPLE_BOTTOM, Color.WHITE, Color.WHITE)
        "red" -> Quad(Palette.RED_TOP, Palette.RED_BOTTOM, Color.WHITE, Color.WHITE)
        else -> Quad(Palette.PANEL2, Palette.NAVY2, Palette.GOLD, fg)
    }
    b.setTextColor(textColor)
    b.background = verticalGradientBg(top, bottom, 999, stroke.takeIf { kind == "navy" } ?: if (kind == "gold") Palette.GOLD_DEEP else null, 1, this)
    b.setPadding(dp(16), dp(11), dp(16), dp(11))
    b.elevation = dp(4).toFloat()
    return b
}

private data class Quad(val a: Int, val b: Int, val c: Int, val d: Int)

/** Legacy-compatible button: maps the old solid fills to the new gradient CTAs. */
fun Context.mkButton(
    text: String,
    bg: Int = Palette.NAVY2,
    fg: Int = Palette.IVORY,
    sizeSp: Float = 15f,
    bold: Boolean = true,
): Button {
    val kind = when (bg) {
        Palette.GOLD -> "gold"
        Palette.TURQ_DARK -> "green"
        Palette.BURGUNDY -> "red"
        Palette.TABLE_TEAL_BOTTOM, Palette.TABLE_GREEN_BOTTOM, Palette.TABLE_BURGUNDY_BOTTOM -> "navy"
        else -> "navy"
    }
    val b = ctaButton(text, kind, fg, sizeSp, bold)
    if (bg == Palette.GOLD) b.setTextColor(Palette.GOLD_TEXT_DARK)
    return b
}

fun Context.mkChip(text: String, selected: Boolean, onClick: () -> Unit): Button {
    val b = if (selected) {
        ctaButton(text, "gold", Palette.GOLD_TEXT_DARK, 13.5f)
    } else {
        ctaButton(text, "navy", Palette.IVORY, 13.5f)
        // navy variant already gold-trimmed; soften text via caller color when unselected
    }
    if (!selected) b.setTextColor(Palette.TEXT_SUB)
    b.elevation = 0f
    b.setOnClickListener { onClick() }
    return b
}

fun Context.rowLayout(gravity: Int = Gravity.CENTER): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.HORIZONTAL
    l.gravity = gravity
    return l
}

fun Context.colLayout(): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.VERTICAL
    return l
}

fun ViewGroup.LayoutParams.weight(w: Float = 1f): ViewGroup.LayoutParams {
    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
    lp.weight = w
    return lp
}

/** Circular avatar medallion with an emoji/letter and gold ring. */
fun Context.avatarView(content: String, sizeDp: Int = 48, fill: Int = Palette.PANEL2, textSizeSp: Float = 20f): TextView {
    val tv = TextView(this)
    tv.text = content
    tv.gravity = Gravity.CENTER
    tv.textSize = textSizeSp
    tv.setTextColor(Color.WHITE)
    tv.typeface = Fonts.bold(this)
    tv.background = ovalBg(fill, Palette.GOLD, this)
    tv.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    tv.includeFontPadding = false
    return tv
}

fun Context.goldDivider(): View {
    val v = View(this)
    v.setBackgroundColor(Palette.GOLD)
    v.alpha = 0.45f
    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    lp.topMargin = dp(8); lp.bottomMargin = dp(8)
    v.layoutParams = lp
    return v
}

fun Context.sectionTitle(text: String): TextView {
    val tv = mkText("◆  $text", 16f, Palette.GOLD, bold = true, gravity = Gravity.START)
    tv.setPadding(0, dp(4), 0, dp(6))
    return tv
}

/** Small pill showing icon + value (coins/gems). */
fun Context.valuePill(icon: String, value: String, accent: Int = Palette.GOLD): LinearLayout {
    val pill = rowLayout(Gravity.CENTER_VERTICAL)
    pill.background = pillBg(Color.parseColor("#0E1730"), Palette.GOLD_DEEP, 1, this)
    pill.setPadding(dp(10), dp(4), dp(10), dp(4))
    val t = mkText("$icon ${faNum(value)}", 14f, accent, bold = true)
    pill.addView(t)
    return pill
}

fun Context.cardResId(cardId: String): Int {
    val name = "card_" + cardId.lowercase()
    val id = resources.getIdentifier(name, "drawable", packageName)
    return if (id != 0) id else resources.getIdentifier("card_back_royal", "drawable", packageName)
}

fun Context.backResId(backKey: String): Int {
    val name = when (backKey) {
        "burgundy" -> "card_back_burgundy"
        "teal" -> "card_back_teal"
        "purple" -> "card_back_purple"
        "emerald" -> "card_back_emerald"
        else -> "card_back_royal"
    }
    return resources.getIdentifier(name, "drawable", packageName)
}

fun Context.drawableId(name: String): Int =
    resources.getIdentifier(name, "drawable", packageName)
