package app.homeroom

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// The exact release
// build themes every color (dark value, light value) and picks from the system
// night-mode flag. Colors below are the exact release values; muted vs disabled is a
// best-effort semantic mapping from usage context (both are themed grays).
object C {
    // 1.9 charcoal palette, dark-only: the same
    // charcoal family the other apps use, with the accent carried by AccentStore.
    val bg get() = Color.parseColor("#1B1B1E")
    val surface get() = Color.parseColor("#26262D")
    val surfaceAlt get() = Color.parseColor("#2E2E36")
    val text get() = Color.parseColor("#F5F5F7")
    val muted get() = Color.parseColor("#A0A0AA")
    val disabled get() = Color.parseColor("#6E6E78")
    val divider get() = Color.parseColor("#3A3A43")
    val amber get() = Color.parseColor("#FFBE3C")
    val green get() = Color.parseColor("#4CAF50")
    /** Error indicators (dots, fills, borders): ErrorRed. Text uses danger/dangerText (#FF8A8E). */
    val errorRed get() = Color.parseColor("#E5484D")
    val danger get() = Color.parseColor("#FF8A8E")
    /** Destructive text on a card: clears 4.5:1 on C.surface. */
    val dangerText get() = Color.parseColor("#FF8A8E")
    /** The picked accent (default sage). Dynamic: read per use, never cache. */
    val accent get() = AccentStore.current()
    /** Ink on the accent: the fixed dark, for every accent. */
    val onAccent get() = AccentStore.onAccent()
    /** The accent for TEXT/icon roles on dark surfaces: the accent lightened 30%, always. */
    val accentText get() = AccentStore.accentText()
    val teal get() = Color.parseColor("#35c2c9")
    val violet get() = Color.parseColor("#a08cff")
    val info get() = Color.parseColor("#2aabee")
    val themedPink get() = Color.parseColor("#e5577a")
    // The owner accent reuses the accent pair (release personColor
    // maps both owner ids to the same accent color).
    val owner get() = accent
}

/**
 * The accent picker: the standard eight swatches in the standard order (Sage first
 * and default, Burnt orange second); the pick persists locally and every
 * themed element (buttons, badges, links, rings) follows it. Display and
 * wording only - no server involvement.
 */
object AccentStore {
    private const val PREFS = "homeroom_ui"
    private const val KEY = "accent_color"
    /** Picker order: row one is the first four, row two the remaining four. */
    val swatches = listOf(
        "#6F9C7E" to "Sage",
        "#CC5500" to "Burnt orange",
        "#7BAFDB" to "Dusty blue",
        "#83A2A4" to "Gray-green",
        "#B8735C" to "Terracotta",
        "#B3838F" to "Mauve",
        "#8C8FC0" to "Indigo",
        "#A89A8C" to "Taupe",
    )
    private var appContext: Context? = null
    private var cached: Int? = null

    fun init(context: Context) { appContext = context.applicationContext }

    fun current(): Int {
        cached?.let { return it }
        val stored = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(KEY, null)
        val parsed = runCatching { Color.parseColor(stored ?: swatches[0].first) }
            .getOrElse { Color.parseColor(swatches[0].first) }
        // A saved pick the picker no longer offers (for example the dropped bright orange) migrates to the default.
        val value = if (swatches.any { Color.parseColor(it.first) == parsed }) parsed else Color.parseColor(swatches[0].first)
        cached = value
        return value
    }

    fun currentHex(): String {
        val now = current()
        return swatches.firstOrNull { Color.parseColor(it.first) == now }?.first ?: swatches[0].first
    }

    fun set(context: Context, hex: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, hex).apply()
        cached = Color.parseColor(hex)
    }

    private fun luminance(c: Int): Double {
        fun f(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * f(Color.red(c)) + 0.7152 * f(Color.green(c)) + 0.0722 * f(Color.blue(c))
    }

    private fun contrast(a: Int, b: Int): Double {
        var la = luminance(a); var lb = luminance(b)
        if (la < lb) { val t = la; la = lb; lb = t }
        return (la + 0.05) / (lb + 0.05)
    }

    /** Ink on accent buttons/badges: the fixed dark, for every accent. */
    fun onAccent(): Int = Color.parseColor("#0C0C0E")

    /** The accent as text/icons on dark surfaces: the accent lightened 30%, always. */
    fun accentText(): Int = androidx.core.graphics.ColorUtils.blendARGB(current(), Color.WHITE, 0.30f)

    /** Lighter shade of the accent for the top of primary-button gradients. */
    fun accentLight(): Int = androidx.core.graphics.ColorUtils.blendARGB(current(), Color.WHITE, 0.2f)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun View.dp(v: Int): Int = context.dp(v)

/** Card ombre: Card2 (#2E2E36) at the top fading to Card (#26262D) at the bottom. */
fun cardFill(context: Context, radiusDp: Int): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(C.surfaceAlt, C.surface)).apply { cornerRadius = context.dp(radiusDp).toFloat() }

/** Raised unselected tile ombre: #383842 at the top fading to #2E2E36 (Card2) at the bottom. */
fun raisedFill(context: Context, radiusDp: Int = 14): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#383842"), C.surfaceAlt)).apply { cornerRadius = context.dp(radiusDp).toFloat() }

/** Keyboard/D-pad focus: a 2dp #F5F5F7 ring drawn over the view only while it holds focus. */
fun View.focusRing(radiusDp: Int = 14) {
    isFocusable = true
    val ring = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(dp(2), C.text); cornerRadius = dp(radiusDp).toFloat() }
    foreground = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), ring)
        addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
    }
}

/** Text field per spec: dark surface, muted placeholder, #4A4A52 border unfocused, accent border and cursor focused. */
fun styleField(edit: EditText, radiusDp: Int = 14) {
    val ctx = edit.context
    fun paint(focused: Boolean) {
        edit.background = rounded(C.surfaceAlt, ctx.dp(radiusDp).toFloat(), if (focused) C.accent else Color.parseColor("#4A4A52"), 1f)
    }
    paint(edit.hasFocus())
    edit.setHintTextColor(C.muted)
    edit.setTextColor(C.text)
    edit.setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
    edit.setOnFocusChangeListener { _, f -> paint(f) }
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        edit.textCursorDrawable?.mutate()?.setTint(C.accent)
        edit.highlightColor = (C.accent and 0x00ffffff) or 0x55000000
    }
}

fun rounded(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 1f): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp
        if (strokeColor != null) setStroke(strokeDp.toInt().coerceAtLeast(1), strokeColor)
    }

fun ViewGroup.lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(w, h)

fun column(context: Context): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

fun text(context: Context, value: CharSequence, sp: Float = 15f, color: Int = C.text, bold: Boolean = false): TextView =
    TextView(context).apply {
        text = value
        textSize = sp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

/** Accessibility-only heading for the tab pages (the tabs have no top bar):
 *  a 1px heading node TalkBack can jump to; visually invisible. */
fun tabHeading(context: Context, label: String): TextView =
    text(context, label, 1f, C.text, false).apply {
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }

fun button(context: Context, label: CharSequence, primary: Boolean = true, radiusDp: Float = 18f, onClick: () -> Unit): Button =
    Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        minHeight = context.dp(48)
        minimumHeight = context.dp(48)
        stateListAnimator = null
        setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        setTextColor(if (primary) C.onAccent else C.accentText)
        background = if (primary) accentFill(context, radiusDp) else raisedFill(context, 14)
        if (primary) elevation = context.dp(6).toFloat() // ombre: 6dp shadow at rest, 2dp pressed (see pressIn)
        pressIn()
        focusRing(if (primary) radiusDp.toInt() else 14)
        setOnClickListener { onClick() }
    }

/** Add a child to a vertical page body with the standard 8dp gap above it (or the given params). */
fun LinearLayout.addStacked(v: View, lp: LinearLayout.LayoutParams? = null) {
    addView(v, lp ?: LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
}

/** Card for a page body, with the standard 12dp gap below it. */
fun LinearLayout.addCard(card: View) {
    addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dp(14) })
}

/** Centered muted message inside a card, used for empty and loading states. */
fun emptyState(context: Context, message: String): LinearLayout =
    sectionCard(context).apply {
        setPadding(context.dp(16), context.dp(28), context.dp(16), context.dp(28))
        addView(text(context, message, 12f, C.muted).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
    }

/** One label/value line inside a card: muted label above, value below. */
fun infoRow(context: Context, label: String, value: String, valueColor: Int = C.text): LinearLayout =
    column(context).apply {
        setPadding(0, context.dp(6), 0, context.dp(6))
        addView(text(context, label, 12f, C.muted))
        addView(text(context, value, 14f, valueColor), LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(2) })
    }

/** Text field with a visible outline, for dialogs (hint stays muted, text is full contrast). */
fun outlinedInput(context: Context, hint: String): EditText = input(context, hint).apply {
    styleField(this, 14)
    minHeight = context.dp(48)
    textSize = 15f
}

fun input(context: Context, hint: String): EditText = EditText(context).apply {
    setHint(hint)
    setHintTextColor(C.muted)
    setTextColor(C.text)
    setBackgroundColor(Color.TRANSPARENT)
    textSize = 16f
}

fun pad(v: View, hDp: Int, vDp: Int) {
    val h = v.dp(hDp); val t = v.dp(vDp)
    v.setPadding(h, t, h, t)
}

fun spacer(context: Context, hDp: Int): View = View(context).apply {
    layoutParams = LinearLayout.LayoutParams(1, context.dp(hDp))
}

fun divider(context: Context): View = View(context).apply {
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
    setBackgroundColor(C.divider)
}

/** 1.9: primary-button fill - a soft vertical gradient of the accent (light top, base bottom). */
fun accentFill(context: Context, radiusDp: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(AccentStore.accentLight(), C.accent)).apply {
        cornerRadius = context.dp(radiusDp.toInt()).toFloat()
    }

// 1.7: shared
// press feedback, matching the BingeMote spec - taps buzz (gated by the saved
// "Vibrate on press" setting), and pressed views sink to 0.94 and dim ~15%,
// 90 ms down / 120 ms up.
object Haptics {
    private const val PREFS = "homeroom_ui"
    private const val KEY_VIBRATE = "vibrate_on_press"
    fun on(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_VIBRATE, true)
    fun set(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_VIBRATE, value).apply()
    }
}

fun tapHaptic(view: View) {
    if (Haptics.on(view.context)) view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
}

/**
 * Press-in feedback: the view sinks to 0.94 and a 15% black overlay lies over
 * its background while held (a view with no background dims 15% instead),
 * easing back on release or cancel. The haptic fires on the down, like BingeMote's
 * PressTile. Returns false from the touch listener so clicks still land.
 */
private val pressAttachListeners = java.util.WeakHashMap<View, View.OnAttachStateChangeListener>()

fun View.pressIn(haptic:Boolean=true) {
    // Installing twice on one view replaces the first install completely.
    pressAttachListeners.remove(this)?.let { removeOnAttachStateChangeListener(it) }
    // The view's resting alpha (a disabled button sits at 0.6). It is read only
    // when no press or release animation is in flight, so a quick second tap
    // during the 120 ms release cannot adopt an in-between alpha as "resting".
    var baseAlpha=1f
    var pressed=false
    var releasing=false
    fun release(v:View) {
        if(!pressed) return
        pressed=false
        releasing=true
        v.background?.clearColorFilter()
        v.animate().scaleX(1f).scaleY(1f).alpha(baseAlpha).translationZ(0f).setDuration(120).withEndAction { releasing=false }.start()
    }
    setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                // Disabled (busy) views never buzz or sink.
                if (v.isEnabled) {
                    if (releasing) { v.animate().cancel(); releasing=false } else if (!pressed) baseAlpha=v.alpha
                    pressed=true
                    if (haptic) tapHaptic(v)
                    // 15% black over the drawn background (follows its rounded shape); no background: dim 15%.
                    val dimAlpha = if (v.background != null) {
                        v.background.mutate().colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.argb(38, 0, 0, 0), android.graphics.PorterDuff.Mode.SRC_ATOP)
                        baseAlpha
                    } else baseAlpha * 0.85f
                    v.animate().scaleX(0.94f).scaleY(0.94f).alpha(dimAlpha).translationZ(if (v.elevation>0f) -v.dp(4).toFloat() else 0f).setDuration(90).start()
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> release(v)
        }
        false
    }
    // A view that is rebuilt, hidden or detached mid-hold never gets its UP:
    // snap it back so it cannot stay shrunk or dimmed.
    val l=object: View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v:View) {}
        override fun onViewDetachedFromWindow(v:View) {
            if(pressed || releasing) {pressed=false;releasing=false;v.animate().cancel();v.background?.clearColorFilter();v.scaleX=1f;v.scaleY=1f;v.translationZ=0f;v.alpha=baseAlpha}
        }
    }
    pressAttachListeners[this]=l
    addOnAttachStateChangeListener(l)
}

fun snack(host: View, msg: CharSequence) {
    com.google.android.material.snackbar.Snackbar.make(host, msg, com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show()
}

// Behavior from the release build
// (12/24h-aware time pattern; today -> time, yesterday ->
// "Yesterday " + time, older -> "MMM d, time"; blank in/parse failure -> input).
fun formatTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val t = parseRoomInstant(iso) ?: return iso
    val today = java.time.LocalDate.now()
    return when (t.toLocalDate()) {
        today -> t.format(java.time.format.DateTimeFormatter.ofPattern(roomTimePattern()))
        today.minusDays(1) -> "Yesterday " + t.format(java.time.format.DateTimeFormatter.ofPattern(roomTimePattern()))
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, " + roomTimePattern()))
    }
}

fun dayLabel(iso: String?, now: java.time.LocalDate = java.time.LocalDate.now()): String {
    if (iso.isNullOrBlank()) return ""
    val d = runCatching { java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.getOrNull() ?: return ""
    // Release uses "EEE, MMM d" (year appended when not current year).
    return when (d) {
        now -> "Today"
        now.minusDays(1) -> "Yesterday"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern(if (d.year == now.year) "EEE, MMM d" else "EEE, MMM d, yyyy"))
    }
}
// Time formatting from the release
// build: 24h flag from
// DateFormat.is24HourFormat (set by MainActivity), time pattern "H:mm"/"h:mm a".
// Original-lineage names (actual source read): the 24h
// flag is use24Hour and the pattern helper is the no-arg clockPattern().
@Volatile var use24Hour = true

fun clockPattern(): String = if (use24Hour) "H:mm" else "h:mm a"

private fun roomTimePattern(): String = clockPattern()

private fun parseRoomInstant(iso: String): java.time.ZonedDateTime? =
    runCatching { java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault()) }.getOrNull()

fun formatRoomTime(iso: String): String {
    val t = parseRoomInstant(iso) ?: return ""
    val days = java.time.temporal.ChronoUnit.DAYS.between(t.toLocalDate(), java.time.LocalDate.now())
    return when {
        days == 0L -> t.format(java.time.format.DateTimeFormatter.ofPattern(roomTimePattern()))
        days == 1L -> "Yesterday"
        days in 2..6 -> t.format(java.time.format.DateTimeFormatter.ofPattern("EEE"))
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
    }
}

fun formatBubbleTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val t = parseRoomInstant(iso) ?: return iso
    val today = java.time.LocalDate.now()
    return when (t.toLocalDate()) {
        today -> t.format(java.time.format.DateTimeFormatter.ofPattern(roomTimePattern()))
        today.minusDays(1) -> "Yesterday " + t.format(java.time.format.DateTimeFormatter.ofPattern(roomTimePattern()))
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, " + roomTimePattern()))
    }
}


// Error card with retry, from the release
// build (surface card, message in text color, "Retry" in the
// info color, 48dp min touch height).
fun errorCard(context: Context, message: String, onRetry: () -> Unit): LinearLayout {
    val card = sectionCard(context)
    card.addView(text(context, message, 15f, C.text, true))
    card.addView(text(context, "Check your connection, then try again.", 12f, C.muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(2) })
    card.addView(actionButton(context, "Retry", primary = false) { onRetry() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(12) })
    return card
}

// Person color, from the exact
// Release build (ai_ actors hash into a six-color palette; named
// special cases; everyone else muted).
fun personColor(actor: String?, ownerId: String?): Int {
    if (actor != null && actor.startsWith("ai_")) {
        val palette = intArrayOf(C.teal, C.violet, C.green, C.themedPink, C.info, C.amber)
        return palette[Math.floorMod(actor.hashCode(), 6)]
    }
    // The signed-in owner's own actor id is the one the saved session holds, not a literal in source.
    if (actor != null && !ownerId.isNullOrEmpty() && actor.equals(ownerId, ignoreCase = true)) return C.accent
    return when (actor?.lowercase()) {
        "instinct" -> C.violet
        "owner" -> C.accent
        "tab" -> C.teal
        else -> C.muted
    }
}

// 1.8 shared components. One header glyph set, one card, one row, one button style
// for every screen (no text-character icons).
fun iconView(context: Context, res: Int, tint: Int, sizeDp: Int = 24, desc: String? = null): android.widget.ImageView =
    android.widget.ImageView(context).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        if (desc != null) contentDescription = desc else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(context.dp(sizeDp), context.dp(sizeDp))
    }

/** Icon-only button with a 48dp touch target and a spoken label. */
fun iconButton(context: Context, res: Int, tint: Int, desc: String, onClick: () -> Unit): android.widget.ImageButton =
    android.widget.ImageButton(context).apply {
        setImageResource(res)
        setColorFilter(tint)
        background = null
        contentDescription = desc
        scaleType = android.widget.ImageView.ScaleType.CENTER
        setOnClickListener { onClick() }
    }

/** 1.9: rounded-square tile holding a small accent-tinted icon, leading a settings row. */
fun iconTile(context: Context, res: Int, tint: Int = C.accentText): android.widget.FrameLayout =
    android.widget.FrameLayout(context).apply {
        background = rounded(C.surfaceAlt, context.dp(10).toFloat())
        addView(iconView(context, res, tint, 20), android.widget.FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

/** Full-width 48dp raised search tile (replaces the old top-bar search button on the Rooms and Files tabs). */
fun searchTile(context: Context, label: String, onClick: () -> Unit): LinearLayout =
    LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(48)
        background = raisedFill(context, 14)
        setPadding(context.dp(14), 0, context.dp(14), 0)
        addView(iconView(context, R.drawable.ic_search, C.text, 20))
        addView(text(context, label, 14f, C.muted, true), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = context.dp(10) })
        contentDescription = label
        pressIn(); focusRing(14)
        setOnClickListener { onClick() }
    }

/** Section card: surface, 20dp corners, 16dp padding. Title is optional (16sp bold). */
fun sectionCard(context: Context, title: String? = null): LinearLayout =
    column(context).apply {
        // BingeMote's card: Card2 fading to Card (top to bottom), 20dp corners, 16dp padding, title inside the card.
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(C.surfaceAlt, C.surface)).apply { cornerRadius = context.dp(20).toFloat() }
        setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
        if (title != null) {
            // Section titles double as TalkBack headings (the tab pages have no top bar now).
            val tv = text(context, title, 16f, C.text, true)
            androidx.core.view.ViewCompat.setAccessibilityHeading(tv, true)
            addView(tv, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dp(10) })
        }
    }

/** Bottom padding that lets a scrolling page end just above the floating nav: nav height + its 16dp margin + one 14dp card gap. */
fun navClearancePx(context: Context): Int =
    navHeightFor(context.resources.displayMetrics.density, context.resources.configuration.fontScale) + context.dp(16) + context.dp(14)

/** Primary action: accent fill, dark label (the app accent, same as BingeMote's primary buttons). */
fun actionButton(context: Context, label: CharSequence, primary: Boolean = true, radiusDp: Float = 18f, onClick: () -> Unit): TextView =
    TextView(context).apply {
        text = label
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        minHeight = context.dp(48)
        setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        setTextColor(if (primary) C.onAccent else C.accentText)
        background = if (primary) accentFill(context, radiusDp) else raisedFill(context, 14)
        if (primary) elevation = context.dp(6).toFloat() // ombre: 6dp shadow at rest, 2dp pressed (see pressIn)
        pressIn()
        focusRing(if (primary) radiusDp.toInt() else 14)
        setOnClickListener { onClick() }
    }

/** Navigation row: label (+ optional subtitle) on the left, one 28dp chevron on the right. */
fun navRow(context: Context, label: String, subtitle: String = "", chevron: Boolean = true, onClick: (() -> Unit)? = null): LinearLayout =
    LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(48)
        setPadding(0, context.dp(4), 0, context.dp(4))
        val copy = column(context)
        copy.addView(text(context, label, 14f, C.text, true))
        if (subtitle.isNotEmpty()) copy.addView(text(context, subtitle, 12f, C.muted).apply { maxLines = 2 })
        addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        if (chevron) addView(iconView(context, R.drawable.ic_chevron_right, C.text, 28), LinearLayout.LayoutParams(context.dp(28), context.dp(28)))
        if (onClick != null) { pressIn(); focusRing(14); setOnClickListener { onClick() } }
    }

/**
 * Shared settings switch (same geometry and timing as BingeMote/Listen Later SettingToggle):
 * 52x32dp track, 24dp thumb with 4dp margin, gray track blending into the accent fill, dark thumb on / light thumb off,
 * 190ms FastOutSlowIn slide. Exposed to accessibility as a Switch.
 */
class ToggleSwitch(context: Context) : android.view.View(context) {
    private val trackPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f
    private var animator: android.animation.ValueAnimator? = null
    var checked = false
        private set
    var onChange: ((Boolean) -> Unit)? = null
    private val trackOff = 0xff4a4a52.toInt()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener { toggle() }
    }

    fun setCheckedSilently(value: Boolean) {
        checked = value
        fraction = if (value) 1f else 0f
        invalidate()
    }

    fun toggle() {
        checked = !checked
        animator?.cancel()
        animator = android.animation.ValueAnimator.ofFloat(fraction, if (checked) 1f else 0f).apply {
            duration = 190
            interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { fraction = it.animatedValue as Float; invalidate() }
            start()
        }
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
        onChange?.invoke(checked)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dp(52), context.dp(32))

    override fun onDraw(c: android.graphics.Canvas) {
        val tw = width.toFloat(); val th = height.toFloat()
        trackPaint.shader = null
        trackPaint.color = trackOff
        c.drawRoundRect(0f, 0f, tw, th, th / 2, th / 2, trackPaint)
        // ON: accent ombre (accent +20% at the top, accent at the bottom), faded in with the slide.
        if (fraction > 0f) {
            trackPaint.color = Color.WHITE
            trackPaint.alpha = (fraction * 255).toInt()
            trackPaint.shader = android.graphics.LinearGradient(0f, 0f, 0f, th, AccentStore.accentLight(), C.accent, android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(0f, 0f, tw, th, th / 2, th / 2, trackPaint)
            trackPaint.shader = null
            trackPaint.alpha = 255
        }
        // Thumb: #F5F5F7 OFF, #1B1B1E ON.
        thumbPaint.color = androidx.core.graphics.ColorUtils.blendARGB(C.text, C.bg, fraction)
        val d = context.dp(24).toFloat(); val pad = context.dp(4).toFloat()
        val left = pad + (tw - pad * 2 - d) * fraction
        c.drawCircle(left + d / 2, th / 2, d / 2, thumbPaint)
        if (isFocused) {
            ringPaint.color = C.text
            c.drawRoundRect(1f, 1f, tw - 1f, th - 1f, th / 2, th / 2, ringPaint)
        }
    }
    private val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = context.dp(2).toFloat() }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = checked
    }
}

/** Dialogs of this app that must not outlive the lock cover: each has its own window above it. */
object DialogRegistry {
    private val dialogs = java.util.Collections.newSetFromMap(java.util.WeakHashMap<android.app.Dialog, Boolean>())
    fun track(d: android.app.Dialog) { synchronized(dialogs) { dialogs.add(d) } }
    fun dismissAll() {
        val open = synchronized(dialogs) { dialogs.toList().also { dialogs.clear() } }
        open.forEach { try { if (it.isShowing) it.dismiss() } catch (_: Exception) {} }
    }
}
fun <T : android.app.Dialog> T.showTracked(): T { DialogRegistry.track(this); show(); return this }
fun android.app.AlertDialog.Builder.showTracked(): android.app.AlertDialog = create().also { DialogRegistry.track(it); it.show(); styleDialogButtons(it) }

/** Shared dialog buttons: the confirm is the accent ombre with the fixed dark
 * label, the dismiss is a flat dark tile (replaces the fixed #FC8613 text buttons). */
private fun styleDialogButtons(d: android.app.AlertDialog) {
    val ctx = d.context
    val positive = d.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
    if (positive != null && positive.text.isNotEmpty()) {
        positive.background = accentFill(ctx, 14f)
        positive.setTextColor(C.onAccent)
        positive.setTypeface(positive.typeface, Typeface.BOLD)
        positive.isAllCaps = false
        positive.focusRing(14)
        positive.minHeight = ctx.dp(48)
        positive.setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
    }
    for (which in intArrayOf(android.app.AlertDialog.BUTTON_NEGATIVE, android.app.AlertDialog.BUTTON_NEUTRAL)) {
        val b = d.getButton(which) ?: continue
        if (b.text.isEmpty()) continue
        b.background = rounded(Color.parseColor("#232328"), ctx.dp(14).toFloat())
        b.setTextColor(C.text)
        b.setTypeface(b.typeface, Typeface.BOLD)
        b.isAllCaps = false
        b.focusRing(14)
        b.minHeight = ctx.dp(48)
        b.setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
    }
    // Buttons sit side by side with a gap, never touching; the first button keeps its edge.
    var first = true
    for (which in intArrayOf(android.app.AlertDialog.BUTTON_NEUTRAL, android.app.AlertDialog.BUTTON_NEGATIVE, android.app.AlertDialog.BUTTON_POSITIVE)) {
        val b = d.getButton(which) ?: continue
        if (b.text.isEmpty()) continue
        if (!first) (b.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { it.marginStart = ctx.dp(10); b.layoutParams = it }
        first = false
    }
}
