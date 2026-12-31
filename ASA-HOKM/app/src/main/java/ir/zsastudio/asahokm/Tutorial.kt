package ir.zsastudio.asahokm

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import ir.zsastudio.asahokm.engine.*

/**
 * ASA HOKM — Interactive multi-step tutorial + developer/creator info section.
 *
 * Tutorial has two halves:
 *  1) Six short illustrated lessons (what Hokm is, card strengths, hakem &
 *     trump, the golden follow-suit rule, how a trick is won, scoring & kut).
 *  2) A fully guided practice hand ("دست آموزشی"): the engine deals a fixed
 *     seed, a golden suggested card/suit is highlighted before every human
 *     action, wrong picks are coached (not punished), each finished trick is
 *     explained (who won and why), and the hand-end dialog teaches scoring.
 *
 * Developer section ("طراح و توسعه‌دهنده") shows ZSA Studio portfolio,
 * email and phone with real open/copy actions.
 */

// ---------- tutorial state ----------
var tutorialMode = false
var tutorialDone = false
var tutorialSuggestion: String? = null
var tutorialSuggestReason = ""
var tutorialSuit: Char? = null

// ---------- developer info ----------
const val DEV_SITE = "https://zsastudio.ir"
const val DEV_EMAIL = "hosseinzarec@gmail.com"
const val DEV_PHONE_DISPLAY = "۰۹۳۵۱۰۶۳۶۶۸"
const val DEV_PHONE_DIAL = "+989351063668"

data class Lesson(val icon: String, val title: String, val body: String)

fun tutorialLessons(): List<Lesson> = listOf(
    Lesson(
        "🃏", "حکم چیست؟",
        "حکم یکی از محبوب‌ترین بازی‌های کارتی ایرانی است.\n\n" +
        "• ۴ بازیکن، ۲ تیم دونفره: شما و بازیکنِ روبه‌رویی‌تان (یار) یک تیم هستید؛ دو نفر دیگر حریف‌اند.\n" +
        "• هر بازیکن ۱۳ کارت می‌گیرد.\n" +
        "• هدف: بردنِ بیشترِ دورها (حداقل ۷ دور از ۱۳ دور) و رساندن امتیاز تیم به هدف مسابقه."
    ),
    Lesson(
        "♠♥♦♣", "قدرت کارت‌ها",
        "در هر خال، قدرت کارت‌ها از زیاد به کم این‌گونه است:\n" +
        "آس (A) › شاه (K) › بی‌بی (Q) › سرباز (J) › ۱۰ › ۹ › … › ۲\n\n" +
        "چهار خال: پیک ♠ و گشنیز ♣ سیاه‌اند؛ دل ♥ و خشت ♦ قرمز. قبل از انتخاب حکم، همه خال‌ها هم‌ارزند."
    ),
    Lesson(
        "👑", "حاکم و خال حکم",
        "اول ۵ کارت به هر بازیکن داده می‌شود.\n\n" +
        "بازیکنی که «حاکم» است با دیدن همین ۵ کارت، یک خال را «حکم» انتخاب می‌کند — معمولاً بلندترین خال دستش را.\n\n" +
        "کارت‌های خالِ حکم از همهٔ کارت‌های خال‌های دیگر قوی‌ترند. بعد از انتخاب حکم، بقیهٔ ۸ کارت پخش می‌شود و حاکم دور اول را شروع می‌کند."
    ),
    Lesson(
        "🔄", "قانون طلایی: پیروی از خال",
        "بازی ساعت‌گرد و یکی‌یکی انجام می‌شود. اولین کارتِ هر دور، «خال خواسته‌شده» را مشخص می‌کند.\n\n" +
        "قانون طلایی: اگر کارتی از خال خواسته‌شده در دست دارید، باید همان خال را بازی کنید.\n" +
        "اگر آن خال را ندارید، هر کارتی مجاز است — حتی حکم!"
    ),
    Lesson(
        "🏆", "برندهٔ هر دور",
        "برندهٔ دور کسی است که:\n" +
        "• بالاترین کارت از خالِ خواسته‌شده را آورده باشد، یا\n" +
        "• با حکم، همه را شکسته باشد (حکم همه‌چیز را می‌شکند).\n\n" +
        "برندهٔ هر دور، دور بعدی را شروع می‌کند؛ دورها همین‌طور ادامه می‌یابند تا ۱۳ دور کامل شود."
    ),
    Lesson(
        "🎯", "امتیازها و کوت",
        "تیمی که اول به ۷ دور برسد، دست را برده و ۱ امتیاز می‌گیرد.\n\n" +
        "کوت (۷–۰):\n" +
        "• اگر تیم حاکم حریف را ۷–۰ ببرد ‹ ۲ امتیاز\n" +
        "• اگر حریفان تیم حاکم را ۷–۰ ببُرند ‹ ۳ امتیاز\n\n" +
        "مسابقه تا رسیدن به امتیاز هدف (پیش‌فرض ۷) ادامه دارد. آماده‌ای؟ بیا یک دست کامل با راهنما بازی کنیم!"
    ),
)

// ============================================================ lesson pages
fun MainActivity.showTutorialLessons(idx0: Int = 0) {
    var idx = idx0.coerceIn(0, tutorialLessons().lastIndex)
    currentScreen = "tutorial"
    val lessons = tutorialLessons()

    fun render() {
        val root = colLayout()
        root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
        val head = rowLayout(Gravity.CENTER_VERTICAL)
        head.setPadding(dp(12), dp(10), dp(12), dp(6))
        val back = ctaButton("‹ بازگشت", "navy", Palette.IVORY, 13f)
        back.elevation = 0f
        back.setOnClickListener { sfx("click"); showHome() }
        head.addView(back)
        val t = mkText("🎓 آموزش آسا حکم", 19f, Palette.GOLD, bold = true)
        t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(t)
        root.addView(head)

        val sv = ScrollView(this)
        val content = colLayout()
        content.setPadding(dp(18), dp(8), dp(18), dp(16))
        sv.addView(content)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val L = lessons[idx]
        content.addView(mkText("درس ${faNum(idx + 1)} از ${faNum(lessons.size)}", 13f, Palette.TURQ, bold = true))
        content.addView(mkText(L.icon, 36f, Palette.GOLD).apply { setPadding(0, dp(8), 0, 0) })
        content.addView(mkText(L.title, 23f, Palette.GOLD, bold = true))
        content.addView(mkText(L.body, 15.5f, Palette.IVORY, gravity = Gravity.START).apply {
            setPadding(0, dp(8), 0, dp(10)); setLineSpacing(dp(3).toFloat(), 1f)
        })
        content.addView(lessonVisual(idx))

        val dots = rowLayout(Gravity.CENTER)
        for (i in lessons.indices) {
            val d = View(this)
            val dl = LinearLayout.LayoutParams(dp(8), dp(8)); dl.setMargins(dp(3), dp(12), dp(3), dp(12))
            d.layoutParams = dl
            d.background = ovalBg(if (i == idx) Palette.GOLD else Palette.PANEL2, Palette.GOLD_DEEP, this)
            dots.addView(d)
        }
        content.addView(dots)

        val nav = rowLayout(Gravity.CENTER)
        val prev = ctaButton("‹ درس قبل", "navy", Palette.IVORY, 14f)
        prev.elevation = 0f; prev.isEnabled = idx > 0; prev.alpha = if (idx > 0) 1f else 0.5f
        prev.setOnClickListener { sfx("click"); if (idx > 0) { idx--; render() } }
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), 0, dp(4), 0)
        prev.layoutParams = lp
        nav.addView(prev)
        val next = if (idx < lessons.lastIndex) ctaButton("درس بعد ›", "gold", Palette.GOLD_TEXT_DARK, 14f) else ctaButton("🃏 شروع دست آموزشی", "green", Color.WHITE, 14f)
        next.setOnClickListener {
            sfx("click")
            if (idx < lessons.lastIndex) { idx++; render() } else startTutorialGame()
        }
        next.layoutParams = lp
        nav.addView(next)
        content.addView(nav)
        setContentView(root)
    }
    render()
}

/** Small illustration per lesson, built from the real card assets. */
fun MainActivity.lessonVisual(idx: Int): View {
    val box = colLayout()
    box.background = panelBg()
    box.setPadding(dp(12), dp(12), dp(12), dp(12))
    when (idx) {
        0 -> {
            box.addView(mkText("تیم شما", 13f, Palette.GOLD, bold = true))
            val mine = rowLayout(Gravity.CENTER)
            mine.addView(avatarView("🙂", 44, Palette.TURQ_DARK, 18f))
            mine.addView(avatarView("🛡️", 44, Palette.TURQ_DARK, 18f).apply { setPadding(dp(6), 0, 0, 0) })
            mine.addView(mkText("شما + یار شما (روبه‌رو)", 13f, Palette.IVORY).apply { setPadding(dp(8), 0, 0, 0) })
            box.addView(mine)
            box.addView(mkText("تیم حریف", 13f, Palette.CARD_RED, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            val theirs = rowLayout(Gravity.CENTER)
            theirs.addView(avatarView("🤖", 44, Palette.BURGUNDY, 18f))
            theirs.addView(avatarView("🤖", 44, Palette.BURGUNDY, 18f).apply { setPadding(dp(6), 0, 0, 0) })
            theirs.addView(mkText("حریف چپ + حریف راست", 13f, Palette.IVORY).apply { setPadding(dp(8), 0, 0, 0) })
            box.addView(theirs)
        }
        1 -> {
            val cards = rowLayout(Gravity.CENTER)
            for (c in listOf("AS", "KS", "QS", "JS", "10S")) {
                cards.addView(miniTutorialCard(c))
                if (c != "10S") cards.addView(mkText("›", 16f, Palette.GOLD, bold = true).apply { setPadding(dp(4), 0, dp(4), 0) })
            }
            box.addView(cards)
            box.addView(mkText("آس قوی‌ترین، ۲ ضعیف‌ترین — در همهٔ خال‌ها", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(8), 0, 0) })
            box.addView(mkText("♠ پیک · ♥ دل · ♦ خشت · ♣ گشنیز", 17f, Palette.IVORY, bold = true).apply { setPadding(0, dp(6), 0, 0) })
        }
        2 -> {
            val hand = rowLayout(Gravity.CENTER)
            for (c in listOf("KS", "9S", "AS", "4H", "2C")) hand.addView(miniTutorialCard(c).apply { setPadding(dp(3), 0, dp(3), 0) })
            box.addView(hand)
            val pick = rowLayout(Gravity.CENTER)
            val ring = TextView(this)
            ring.layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            val d = GradientDrawable(); d.shape = GradientDrawable.OVAL
            d.setColor(Palette.IVORY); d.setStroke(dp(3), Palette.GOLD)
            ring.background = d; ring.gravity = Gravity.CENTER
            ring.text = "♠"; ring.textSize = 26f; ring.setTextColor(Palette.CARD_BLACK
            )
            ring.typeface = Fonts.bold(this)
            pick.addView(ring)
            pick.addView(mkText("«حکم» = پیک؛ چون ۳ کارت پیک داریم (بلندترین خال)", 12.5f, Palette.GOLD, bold = true).apply { setPadding(dp(10), 0, 0, 0) })
            box.addView(pick)
        }
        3 -> {
            val seats = rowLayout(Gravity.CENTER)
            for ((n, fill) in listOf("۱" to Palette.GOLD, "۲" to Palette.PANEL2, "۳" to Palette.GOLD, "۴" to Palette.PANEL2)) {
                seats.addView(avatarView(n, 46, fill, 19f).apply { setPadding(dp(5), 0, dp(5), 0) })
            }
            box.addView(seats)
            box.addView(mkText("نوبت‌ها ساعت‌گرد می‌چرخند: هر بازیکن یک کارت می‌گذارد؛ ۴ کارت = یک «دور»", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(8), 0, 0) })
        }
        4 -> {
            val trick = rowLayout(Gravity.CENTER)
            trick.addView(miniTutorialCard("5H").apply { setPadding(dp(3), 0, dp(3), 0) })
            trick.addView(miniTutorialCard("QH").apply { setPadding(dp(3), 0, dp(3), 0) })
            trick.addView(miniTutorialCard("KH", glow = true).apply { setPadding(dp(3), 0, dp(3), 0) })
            box.addView(trick)
            box.addView(mkText("دور با شاهِ دل برده شد — بالاترین کارتِ خال خواسته‌شده (دل) ✨", 12.5f, Palette.GOLD, bold = true).apply { setPadding(0, dp(8), 0, 0) })
            box.addView(mkText("اگر کسی حکم می‌آورد، حکم همه را می‌شکند و دور را می‌برد!", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(4), 0, 0) })
        }
        else -> {
            val score = rowLayout(Gravity.CENTER)
            fun plate(label: String, value: String, gold: Boolean): LinearLayout {
                val p = colLayout(); p.gravity = Gravity.CENTER_HORIZONTAL
                p.background = if (gold) goldPanelBg() else panelBg()
                p.setPadding(dp(18), dp(10), dp(18), dp(10))
                p.addView(mkText(label, 12f, Palette.TEXT_SUB))
                p.addView(mkText(value, 30f, if (gold) Palette.GOLD else Palette.IVORY, bold = true))
                return p
            }
            score.addView(plate("تیم شما", "۷", true))
            score.addView(mkText("ـ", 22f, Palette.TEXT_SUB).apply { setPadding(dp(8), dp(14), dp(8), 0) })
            score.addView(plate("تیم حریف", "۰", false))
            box.addView(score)
            box.addView(mkText("کوت! 🔥 بردن ۷–۰ امتیاز ویژه دارد (۲ یا ۳ امتیاز)", 13f, Palette.CARD_RED, bold = true).apply { setPadding(0, dp(10), 0, 0) })
        }
    }
    return box
}

fun MainActivity.miniTutorialCard(cardId: String, glow: Boolean = false): FrameLayout {
    val wrap = FrameLayout(this)
    wrap.layoutParams = LinearLayout.LayoutParams(dp(46), dp(66))
    val iv = ImageView(this)
    iv.setImageResource(cardResId(cardId))
    iv.scaleType = ImageView.ScaleType.FIT_XY
    iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    wrap.addView(iv)
    if (glow) wrap.background = roundedBg(Color.TRANSPARENT, Palette.GOLD, 3, 10, this)
    return wrap
}

// ============================================================ guided practice hand
fun MainActivity.startTutorialGame() {
    tutorialMode = true
    driveToken++
    highlightTrick = null
    countedResultKey = ""
    val players = listOf(
        PlayerCfg("you", "شما", isHuman = true),
        PlayerCfg("ai1", "حریف چپ", isAI = true, aiLevel = 2),
        PlayerCfg("ai2", "یار شما", isAI = true, aiLevel = 2),
        PlayerCfg("ai3", "حریف راست", isAI = true, aiLevel = 2),
    )
    // Fixed seed + human is always the hakem → a reproducible teaching hand.
    game = HokmGame(players, Rules(targetScore = 7, firstHakemSeat = 0), "tutorial-match")
    game!!.startMatch("asa-tutorial-v1")
    mode = MainActivity.Mode.OFFLINE
    currentScreen = "game"
    buildGameView()
    setContentView(gameRoot)
    sfx("deal")
    renderOffline()
    stepOffline(driveToken)
    toast("🎓 حالت آموزش: کارت/خال پیشنهادیِ طلایی ⭐ را بازی کنید")
}

/**
 * Computes the golden suggestion for the human (trump suit during trump
 * selection, else the taught card for the current trick position) together
 * with a short Persian reason shown in the table banner.
 */
fun MainActivity.computeTutorialSuggestion() {
    tutorialSuggestion = null
    tutorialSuit = null
    tutorialSuggestReason = ""
    if (!tutorialMode) return
    val g = game ?: return
    val st = g.state

    if (st.phase == "trump_selection") {
        if (st.hakemIndex == 0) {
            var best: Char? = null
            var bestScore = -1
            var bestCount = 0
            for (s in st.hands[0].map { suitOf(it) }.distinct()) {
                val cards = st.hands[0].filter { suitOf(it) == s }
                val score = cards.size * 100 + cards.sumOf { valueOf(it) }
                if (score > bestScore) { bestScore = score; best = s; bestCount = cards.size }
            }
            if (best != null) {
                tutorialSuit = best
                val def = SUIT_BY_ID[best]!!
                tutorialSuggestReason = "خال ${def.fa} ${def.symbol} را حکم کنید — ${faNum(bestCount)} کارت از این خال دارید (بلندترین خال دست شما)"
            }
        }
        return
    }

    if (st.phase != "playing" || st.currentPlayer != 0) return
    val hand = st.hands[0]
    val plays = st.currentTrick?.plays ?: return
    val trump = st.trumpSuit

    if (plays.isEmpty()) {
        // Leading: strongest card of the longest non-trump suit.
        val suitsAvail = hand.map { suitOf(it) }.distinct().filter { it != trump }
        val pick = suitsAvail.maxByOrNull { s -> hand.count { suitOf(it) == s } } ?: hand.map { suitOf(it) }.distinct().firstOrNull()
        val card = pick?.let { p -> hand.filter { suitOf(it) == p }.maxByOrNull { valueOf(it) } }
        if (card != null) {
            tutorialSuggestion = card
            tutorialSuggestReason = "شروع‌کنندهٔ دور هستید؛ کارت قوی از خال بلندتان (${SUIT_BY_ID[suitOf(card)]?.fa}) را بریزید"
        }
        return
    }

    val led = suitOf(plays[0].cardId)
    val winnerSeat = trickWinnerSeat(plays, trump) ?: return
    if (winnerSeat % 2 == 0) {
        // Partner is winning this trick → dump the cheapest card, but the
        // suggestion must still obey follow-suit: restrict to legal moves.
        val legal = g.legalMoves(0)
        val nonTrump = legal.filter { suitOf(it) != trump }
        val card = (if (nonTrump.isNotEmpty()) nonTrump else legal).minByOrNull { valueOf(it) }
        if (card != null) {
            tutorialSuggestion = card
            tutorialSuggestReason = "یار شما در حال بردن این دور است؛ کم‌ارزش‌ترین کارت را بدهید و کارت‌های قوی را نگه دارید"
        }
        return
    }

    val followers = hand.filter { suitOf(it) == led }
    if (followers.isNotEmpty()) {
        val winning = followers.filter { trickWinnerSeat(plays + Play(0, it), trump) == 0 }
        val card = winning.minByOrNull { valueOf(it) }
        if (card != null) {
            tutorialSuggestion = card
            tutorialSuggestReason = "با این کارت از برندهٔ فعلی جلو می‌زنید و دور را می‌برید — ارزان‌ترین کارتِ برنده را انتخاب کنید"
            return
        }
        val low = followers.minByOrNull { valueOf(it) }
        tutorialSuggestion = low
        tutorialSuggestReason = "خال خواسته‌شده (${SUIT_BY_ID[led]?.fa}) را دارید و باید همان را بازی کنید؛ این دور قابل برد نیست — کم‌ارزش‌ترینش را بریزید"
        return
    }

    // Void in the led suit: win with the cheapest trump if possible.
    if (trump != null && hand.any { suitOf(it) == trump }) {
        val trumps = hand.filter { suitOf(it) == trump }
        val winning = trumps.filter { trickWinnerSeat(plays + Play(0, it), trump) == 0 }
        val card = winning.minByOrNull { valueOf(it) }
        if (card != null) {
            tutorialSuggestion = card
            tutorialSuggestReason = "خال خواسته‌شده تمام شد؛ با حکم (${SUIT_BY_ID[trump]?.fa}) دور را بقاپید! حکم همهٔ خال‌ها را می‌شکند"
            return
        }
    }

    val legal = g.legalMoves(0)
    val pool = legal.filter { suitOf(it) != trump }.ifEmpty { legal }
    val card = pool.minByOrNull { valueOf(it) }
    if (card != null) {
        tutorialSuggestion = card
        tutorialSuggestReason = "این دور را نمی‌توانید ببرید؛ کم‌ارزش‌ترین کارت را دور بیندازید و حکم را نگه دارید"
    }
}

/** Overrides the table banner with the live tutorial instruction. */
fun MainActivity.updateTutorialBanner() {
    if (!tutorialMode || mode != MainActivity.Mode.OFFLINE || !tableReady()) return
    computeTutorialSuggestion()
    val st = game?.state
    val txt = when {
        tutorialSuggestReason.isNotBlank() -> "🎓 $tutorialSuggestReason"
        st?.phase == "trump_selection" -> "🎓 حاکم در حال انتخاب خال حکم…"
        else -> "🎓 آموزش فعال — قانون طلایی: خالِ خواسته‌شده را که داری، باید همان را بازی کنی"
    }
    tableMessageTv.text = txt
    tableMessageTv.visibility = View.VISIBLE
}

/**
 * Click gate for the guided hand. Returns true (with a coaching toast) when
 * the click deviates from the taught suggestion — the player then picks the
 * golden card. Illegal moves are still blocked by the engine itself.
 */
fun MainActivity.tutorialGate(cardId: String): Boolean {
    if (!tutorialMode) return false
    val st = game?.state ?: return false
    if (st.phase == "trump_selection") {
        if (st.hakemIndex != 0) return false
        val sug = tutorialSuit
        if (sug != null && suitOf(cardId) != sug) {
            toast("🎓 در آموزش: خال پیشنهادی ${SUIT_BY_ID[sug]?.fa} ${SUIT_BY_ID[sug]?.symbol} را حکم کنید — $tutorialSuggestReason")
            sfx("click")
            return true
        }
        return false
    }
    if (st.phase == "playing" && st.currentPlayer == 0) {
        val sug = tutorialSuggestion
        if (sug != null && cardId != sug) {
            toast("🎓 در آموزش، کارت طلایی ⭐ را بازی کنید — $tutorialSuggestReason")
            sfx("click")
            return true
        }
    }
    return false
}

fun MainActivity.tutorialGateSuit(suit: Char): Boolean {
    if (!tutorialMode) return false
    val st = game?.state ?: return false
    if (st.phase != "trump_selection" || st.hakemIndex != 0) return false
    val sug = tutorialSuit ?: return false
    if (suit != sug) {
        toast("🎓 در آموزش: خال پیشنهادی ${SUIT_BY_ID[sug]?.fa} ${SUIT_BY_ID[sug]?.symbol} را انتخاب کنید — $tutorialSuggestReason")
        sfx("click")
        return true
    }
    return false
}

/** Explains who won the just-finished trick and why. */
fun MainActivity.tutorialExplainTrick(t: CompletedTrick) {
    if (!tutorialMode) return
    val winPlay = t.plays.firstOrNull { it.seat == t.winnerSeat } ?: return
    val trump = game?.state?.trumpSuit
    val viaTrump = trump != null && t.ledSuit != trump && suitOf(winPlay.cardId) == trump
    val why = if (viaTrump) "با حکم (${SUIT_BY_ID[trump]?.fa}) دور را بقاپید!"
              else "بالاترین کارت خال ${SUIT_BY_ID[t.ledSuit]?.fa} بود"
    val who = game?.state?.players?.getOrNull(t.winnerSeat)?.name ?: "بازیکن"
    toast("🎓 $who برندهٔ دور شد — $why")
}

/** End-of-tutorial dialog: teaches scoring and hands the player off to free play. */
fun MainActivity.showTutorialEnd(r: HandResult) {
    tutorialDone = true
    prefs.edit().putBoolean("tutorial_done", true).apply()
    val won = r.winnerTeam == 0
    val content = colLayout()
    content.setPadding(dp(22), dp(10), dp(22), dp(6))
    content.addView(mkText("🎓 آموزش کامل شد!", 24f, Palette.GOLD, bold = true))
    content.addView(mkText("تبریک! یک دست کامل حکم را با راهنما بازی کردید.", 15f, Palette.IVORY))
    content.addView(mkText(
        "دورها: شما ${faNum(r.tricks[0])} ـ حریف ${faNum(r.tricks[1])} — تیم ${if (won) "شما" else "حریف"} دست را برد و ${faNum(r.points)} امتیاز گرفت.",
        14f, Palette.IVORY, gravity = Gravity.START
    ).apply { setPadding(0, dp(8), 0, dp(4)) })
    content.addView(mkText(
        "یادآوری: تیمی که اول به ۷ دور برسد دست را می‌برد (۱ امتیاز). کوت ۷–۰ برای تیم حاکم ۲ امتیاز و علیه آن ۳ امتیاز دارد. مسابقه تا امتیاز هدف ادامه دارد.",
        13f, Palette.TEXT_SUB, gravity = Gravity.START
    ).apply { setPadding(0, dp(4), 0, dp(6)) })
    content.addView(mkText("حالا همه‌چیز را می‌دانید — بازی واقعی را شروع کنید و لذت ببرید! 🔥", 14.5f, Palette.TURQ, bold = true))
    val builder = AlertDialog.Builder(this).setView(content).setCancelable(false)
    builder.setPositiveButton("🔥 شروع بازی واقعی") { d, _ ->
        d.dismiss(); tutorialMode = false; startOfflineNew()
    }
    builder.setNeutralButton("دست بعدی (آزاد)") { d, _ ->
        d.dismiss(); tutorialMode = false
        try {
            game?.nextHand("offline-${System.currentTimeMillis()}")
            sfx("deal"); renderOffline(); stepOffline(driveToken)
        } catch (e: Exception) { startOfflineNew() }
    }
    builder.setNegativeButton("منوی اصلی") { d, _ -> d.dismiss(); tutorialMode = false; quitToMenu() }
    builder.show()
    sfx("win")
}

/** Small in-game hub for the tutorial (🎓 button). */
fun MainActivity.showTutorialMenu() {
    val items = arrayOf("📖 درس‌های آموزش (۶ درس کوتاه)", "🃏 دست آموزشی راهنما (بازی هدایت‌شده)", "⏭ پایان حالت آموزش (بازی آزاد)")
    AlertDialog.Builder(this)
        .setTitle("🎓 آموزش آسا حکم")
        .setItems(items) { d, which ->
            sfx("click")
            when (which) {
                0 -> showTutorialLessons(0)
                1 -> startTutorialGame()
                else -> {
                    tutorialMode = false
                    toast("حالت آموزش پایان یافت — از این پس آزاد بازی کنید")
                    d.dismiss()
                }
            }
        }
        .setNegativeButton("بستن") { d, _ -> d.dismiss() }
        .show()
}

// ============================================================ developer info
fun MainActivity.openDevSite() {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DEV_SITE))) }
    catch (e: Exception) { toast("مرورگر در دسترس نیست — آدرس: zsastudio.ir") }
}

fun MainActivity.copyToClipboard(text: String, what: String) {
    try {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(what, text))
        toast("📋 کپی شد: $text")
    } catch (e: Exception) { toast("کپی ممکن نشد") }
}

fun MainActivity.devActionRow(label: String, value: String, icon: String, actions: List<Pair<String, () -> Unit>>): LinearLayout {
    val row = rowLayout(Gravity.CENTER_VERTICAL)
    row.background = panelBg()
    row.setPadding(dp(12), dp(8), dp(12), dp(8))
    val ic = mkText(icon, 20f, Palette.GOLD)
    ic.layoutParams = LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT)
    row.addView(ic)
    val col = colLayout()
    col.addView(mkText(label, 14f, Palette.IVORY, bold = true, gravity = Gravity.START))
    col.addView(mkText(value, 12.5f, Palette.TEXT_SUB, gravity = Gravity.START))
    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    for ((actionLabel, action) in actions) {
        val b = ctaButton(actionLabel, "navy", Palette.GOLD, 12f)
        b.elevation = 0f
        b.setOnClickListener { sfx("click"); action() }
        row.addView(b)
    }
    return row
}

/** Full "طراح و توسعه‌دهنده" section with real open/copy actions. */
fun MainActivity.addDeveloperSection(content: LinearLayout) {
    content.addView(sectionTitle("طراح و توسعه‌دهنده 🎨"))
    val box = colLayout()
    box.addView(devActionRow("استودیو", "ZSA Studio — طراح و توسعه‌دهندهٔ آسا حکم", "🎨", listOf(
        "وب‌سایت" to { openDevSite() },
    )).apply { layoutParams = matchWrap().apply { bottomMargin = dp(6) } })
    box.addView(devActionRow("نمونه‌کارهای ما", "zsastudio.ir", "🌐", listOf(
        "مشاهده" to { openDevSite() },
        "کپی" to { copyToClipboard(DEV_SITE, "site") },
    )).apply { layoutParams = matchWrap().apply { bottomMargin = dp(6) } })
    box.addView(devActionRow("ایمیل", DEV_EMAIL, "✉️", listOf(
        "ارسال" to {
            try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$DEV_EMAIL"))) }
            catch (e: Exception) { copyToClipboard(DEV_EMAIL, "email") }
        },
        "کپی" to { copyToClipboard(DEV_EMAIL, "email") },
    )).apply { layoutParams = matchWrap().apply { bottomMargin = dp(6) } })
    box.addView(devActionRow("ارتباط با ما", DEV_PHONE_DISPLAY, "📞", listOf(
        "تماس" to {
            try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$DEV_PHONE_DIAL"))) }
            catch (e: Exception) { copyToClipboard(DEV_PHONE_DISPLAY, "phone") }
        },
        "کپی" to { copyToClipboard(DEV_PHONE_DISPLAY, "phone") },
    )).apply { layoutParams = matchWrap() })
    box.addView(mkText(
        "برای پیشنهادها، گزارش مشکلات و همکاری با استودیو در تماس باشید.",
        11.5f, Palette.TEXT_SUB, gravity = Gravity.START
    ).apply { setPadding(0, dp(8), 0, 0) })
    content.addView(box)
}

/** Compact developer dialog (home footer tap). */
fun MainActivity.showDeveloperDialog() {
    val content = colLayout()
    content.setPadding(dp(20), dp(10), dp(20), dp(4))
    content.addView(mkText("🎨 طراح و توسعه‌دهنده", 22f, Palette.GOLD, bold = true))
    content.addView(mkText("ZSA Studio — استودیوی خالق آسا حکم", 15.5f, Palette.IVORY))
    content.addView(mkText("بازی، سرور و طراحی بصری «هنر سلطنتی حکم» توسط ZSA Studio ساخته شده است.", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(4), 0, dp(10)) })
    val site = devActionRow("نمونه‌کارهای ما", "zsastudio.ir", "🌐", listOf("مشاهده" to { openDevSite() }, "کپی" to { copyToClipboard(DEV_SITE, "site") }))
    val mail = devActionRow("ایمیل", DEV_EMAIL, "✉️", listOf("ارسال" to {
        try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$DEV_EMAIL"))) }
        catch (e: Exception) { copyToClipboard(DEV_EMAIL, "email") }
    }))
    val phone = devActionRow("ارتباط با ما", DEV_PHONE_DISPLAY, "📞", listOf("تماس" to {
        try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$DEV_PHONE_DIAL"))) }
        catch (e: Exception) { copyToClipboard(DEV_PHONE_DISPLAY, "phone") }
    }))
    for (r in listOf(site, mail, phone)) {
        content.addView(r, matchWrap().apply { bottomMargin = dp(6) })
    }
    AlertDialog.Builder(this)
        .setView(content)
        .setPositiveButton("بستن") { d, _ -> d.dismiss() }
        .show()
}
