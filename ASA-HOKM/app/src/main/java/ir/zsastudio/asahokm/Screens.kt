package ir.zsastudio.asahokm

import android.app.AlertDialog
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import ir.zsastudio.asahokm.engine.AiPlayer
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * All app screens as real interactive views (extensions on MainActivity).
 * Shared chrome: navy gradient backdrop, gold-trimmed panels, bottom tab bar.
 */
var mmStatusTv: TextView? = null
var mmTimerTv: TextView? = null
var mmStartMs: Long = 0

/** Root + content column inside a scroll view; header & bottom nav applied when requested. */
fun MainActivity.scaffold(tab: String?, title: String?): LinearLayout {
    roomRefreshHook = null
    val root = colLayout()
    root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
    if (title != null) {
        val head = rowLayout(Gravity.CENTER_VERTICAL)
        head.setPadding(dp(12), dp(10), dp(12), dp(6))
        val back = ctaButton("‹ بازگشت", "navy", Palette.IVORY, 13f)
        back.elevation = 0f
        back.setOnClickListener { sfx("click"); showHome() }
        val t = mkText(title, 19f, Palette.GOLD, bold = true)
        t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(back); head.addView(t)
        val gear = ctaButton("⚙️", "navy", Palette.IVORY, 15f)
        gear.elevation = 0f
        gear.setPadding(dp(10), dp(6), dp(10), dp(6))
        gear.setOnClickListener { sfx("click"); showSettings() }
        head.addView(gear)
        root.addView(head)
    }
    val sv = ScrollView(this)
    val content = colLayout()
    content.setPadding(dp(16), dp(10), dp(16), dp(18))
    sv.addView(content)
    root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    if (tab != null) root.addView(bottomNav(tab))
    setContentView(root)
    return content
}

fun MainActivity.bottomNav(selected: String): LinearLayout {
    val bar = rowLayout(Gravity.CENTER)
    bar.background = roundedBg(Palette.PANEL, Palette.GOLD_DEEP, 1, 0, this)
    bar.setPadding(dp(6), dp(6), dp(6), dp(8))
    val items = listOf(
        Triple("home", "🏠", "خانه"),
        Triple("leagues", "🏆", "لیگ‌ها"),
        Triple("friends", "👥", "دوستان"),
        Triple("groups", "🛡️", "گروه‌ها"),
        Triple("shop", "🛍️", "فروشگاه"),
    )
    for ((key, icon, label) in items) {
        val isSel = key == selected
        val cell = colLayout(); cell.gravity = Gravity.CENTER_HORIZONTAL
        cell.background = if (isSel) roundedBg(Color.parseColor("#26355C"), Palette.GOLD, 1, 14, this)
        else roundedBg(Color.TRANSPARENT, null, 0, 14, this)
        cell.setPadding(dp(4), dp(6), dp(4), dp(6))
        val ic = mkText(icon, 19f, if (isSel) Palette.GOLD_LIGHT else Palette.TEXT_SUB, bold = isSel)
        val lb = mkText(label, 11f, if (isSel) Palette.GOLD else Palette.TEXT_SUB, bold = isSel)
        cell.addView(ic); cell.addView(lb)
        cell.isClickable = true
        cell.setOnClickListener {
            sfx("click")
            when (key) {
                "home" -> showHome()
                "leagues" -> showLeagues()
                "friends" -> showFriends()
                "groups" -> showGroups()
                "shop" -> showShop()
            }
        }
        cell.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        bar.addView(cell)
    }
    return bar
}

fun MainActivity.homeTopBar(): LinearLayout {
    val bar = rowLayout(Gravity.CENTER_VERTICAL)
    bar.setPadding(0, 0, 0, dp(10))
    val av = avatarView(avatarEmoji, 50, Palette.TURQ_DARK, 22f)
    av.isClickable = true
    av.setOnClickListener { sfx("click"); showProfile() }
    bar.addView(av)
    val info = colLayout()
    info.setPadding(dp(8), 0, 0, 0)
    val name = mkText(playerDisplayName(), 16f, Palette.IVORY, bold = true, gravity = Gravity.START)
    val sub = mkText("${leagueOf(rating)} · سطح ${faNum(levelOf(rating))}", 12f, Palette.GOLD, gravity = Gravity.START)
    info.addView(name); info.addView(sub)
    bar.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val gemsPill = valuePill("💎", faGrouped(gems), Palette.TURQ)
    gemsPill.isClickable = true
    gemsPill.setOnClickListener { sfx("click"); showShop() }
    val coinsPill = valuePill("🪙", faGrouped(coins), Palette.GOLD)
    coinsPill.isClickable = true
    coinsPill.setOnClickListener { sfx("click"); showShop() }
    bar.addView(gemsPill); bar.addView(coinsPill.apply { setPadding(dp(14), dp(4), dp(10), dp(4)) })
    val gear = ctaButton("⚙️", "navy", Palette.IVORY, 15f)
    gear.elevation = 0f
    gear.setPadding(dp(10), dp(6), dp(10), dp(6))
    gear.setOnClickListener { sfx("click"); showSettings() }
    bar.addView(gear.apply { setPadding(dp(16), dp(6), dp(10), dp(6)) })
    return bar
}

fun MainActivity.navTile(emoji: String, label: String, sub: String, kind: String, onClick: () -> Unit): LinearLayout {
    val tile = colLayout(); tile.gravity = Gravity.CENTER_HORIZONTAL
    tile.background = panelBg()
    tile.setPadding(dp(8), dp(12), dp(8), dp(10))
    tile.addView(mkText(emoji, 26f, Palette.IVORY))
    tile.addView(mkText(label, 14.5f, when (kind) {
        "green" -> Palette.GREEN_TOP; "blue" -> Palette.BLUE_TOP; "purple" -> Palette.PURPLE_TOP; "red" -> Palette.RED_TOP; else -> Palette.GOLD
    }, bold = true))
    tile.addView(mkText(sub, 10.5f, Palette.TEXT_SUB))
    tile.isClickable = true
    tile.setOnClickListener { sfx("click"); onClick() }
    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    lp.setMargins(dp(4), dp(4), dp(4), dp(4))
    tile.layoutParams = lp
    return tile
}

// ============================================================ splash
fun MainActivity.showSplash() {
    currentScreen = "splash"
    mode = MainActivity.Mode.MENU
    val root = FrameLayout(this)
    root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
    val heroId = drawableId("hero_splash")
    if (heroId != 0) {
        val iv = ImageView(this)
        iv.setImageResource(heroId)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(iv)
    }
    val col = colLayout(); col.gravity = Gravity.CENTER_HORIZONTAL
    val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.gravity = Gravity.BOTTOM
    lp.setMargins(dp(24), 0, dp(24), dp(34))
    col.layoutParams = lp
    col.addView(mkText("آسا حکم", 42f, Palette.GOLD, bold = true))
    col.addView(mkText("ASA HOKM", 13f, Palette.TURQ, bold = true))
    col.addView(mkText("هنر سلطنتی حکم · The Royal Art of Hokm", 13f, Palette.IVORY))
    val bar = ProgressBar(this)
    try { bar.indeterminateTintList = android.content.res.ColorStateList.valueOf(Palette.GOLD) } catch (e: Exception) { }
    val barLp = LinearLayout.LayoutParams(dp(180), dp(6)); barLp.topMargin = dp(14); barLp.gravity = Gravity.CENTER_HORIZONTAL
    bar.layoutParams = barLp
    col.addView(bar)
    col.addView(mkText("در حال بارگذاری تخت جمشیدِ حکم…", 12f, Palette.TEXT_SUB).apply { setPadding(0, dp(8), 0, 0) })
    root.addView(col)
    setContentView(root)
    val advance = Runnable {
        if (currentScreen != "splash") return@Runnable
        startMusicIfEnabled()
        if (!online.token.isNullOrBlank()) {
            online.connect(serverUrlText.trim())
            showHome()
        } else showAuth()
    }
    root.setOnClickListener { handler.removeCallbacks(advance); advance.run() }
    handler.postDelayed(advance, 1800)
}

// ============================================================ auth
fun MainActivity.showAuth() {
    currentScreen = "auth"
    mode = MainActivity.Mode.MENU
    val content = scaffold(tab = null, title = null)
    val heroId = drawableId("hero_splash")
    if (heroId != 0) {
        val iv = ImageView(this)
        iv.setImageResource(heroId)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170))
        content.addView(iv)
    }
    content.addView(mkText("ورود به آسا حکم", 27f, Palette.GOLD, bold = true).apply { setPadding(0, dp(14), 0, dp(2)) })
    content.addView(mkText("دوستان، لیگ و تورنمنت آنلاین در انتظار شماست", 13f, Palette.TEXT_SUB).apply { setPadding(0, 0, 0, dp(12)) })

    val panel = colLayout()
    panel.background = panelBg(); panel.setPadding(dp(16), dp(14), dp(16), dp(14))
    panel.addView(mkText("نام کاربری", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
    panel.addView(mkEdit("نام کاربری", usernameText, ltr = true) { usernameText = it }, matchWrap())
    panel.addView(mkText("رمز عبور", 13f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    panel.addView(mkEdit("رمز عبور", passwordText, password = true, ltr = true) { passwordText = it }, matchWrap())
    panel.addView(mkText("نام نمایشی (اختیاری)", 13f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    panel.addView(mkEdit("مثلاً: پارسا", displayNameText) { displayNameText = it }, matchWrap())
    panel.addView(goldDivider())
    val bLogin = ctaButton("ورود", "green", Color.WHITE, 17f)
    bLogin.setOnClickListener { sfx("click"); onlineAuth("login") }
    val bReg = ctaButton("ثبت‌نام و ساخت حساب", "gold", Palette.GOLD_TEXT_DARK, 16f)
    bReg.setOnClickListener { sfx("click"); onlineAuth("register") }
    val bGuest = ctaButton("ورود مهمان (بدون ثبت‌نام)", "purple", Color.WHITE, 15f)
    bGuest.setOnClickListener { sfx("click"); onlineAuth("guest") }
    panel.addView(bLogin, matchWrap())
    panel.addView(bReg, matchWrap().apply { topMargin = dp(8) })
    panel.addView(bGuest, matchWrap().apply { topMargin = dp(8) })
    onlineStatusTv = mkText(if (online.token != null) "وارد شده‌اید ✔ (توکن ذخیره شده)" else "وضعیت: وارد نشده‌اید", 13f, Palette.TURQ, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) }
    panel.addView(onlineStatusTv)
    content.addView(panel, matchWrap().apply { topMargin = dp(6) })

    val serverBox = colLayout()
    serverBox.visibility = View.GONE
    serverBox.addView(mkText("آدرس سرور:", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
    serverBox.addView(mkEdit("https://api.zsastudio.ir", serverUrlText, ltr = true) { serverUrlText = it; prefs.edit().putString("server_url", it).apply() }, matchWrap())
    val toggle = mkText("⚙️ تنظیمات سرور ▾", 13.5f, Palette.GOLD, bold = true).apply { setPadding(0, dp(14), 0, dp(4)) }
    toggle.isClickable = true
    toggle.setOnClickListener { sfx("click"); serverBox.visibility = if (serverBox.visibility == View.GONE) View.VISIBLE else View.GONE }
    content.addView(toggle)
    content.addView(serverBox)

    val offlineBtn = ctaButton("ورود آفلاین و بازی با کامپیوتر ›", "navy", Palette.TURQ, 15f)
    offlineBtn.setOnClickListener { sfx("click"); showHome() }
    content.addView(offlineBtn, matchWrap().apply { topMargin = dp(14) })
    content.addView(mkText("ASA HOKM · Developed by ZSA Studio · نسخه ۱.۰.۰", 11.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(18), 0, 0) })
}

// ============================================================ home / lobby
fun MainActivity.showHome() {
    currentScreen = "home"
    mode = MainActivity.Mode.MENU
    mmActive = false
    if (!online.token.isNullOrBlank() && online.socket == null) {
        try { online.connect(serverUrlText.trim()) } catch (e: Exception) { }
    }
    val content = scaffold(tab = "home", title = null)
    content.addView(homeTopBar(), matchWrap())

    // cup banner
    val heroId = drawableId("hero_splash")
    val banner = FrameLayout(this)
    banner.background = goldPanelBg()
    val bLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150))
    bLp.bottomMargin = dp(10)
    banner.layoutParams = bLp
    banner.clipChildren = true
    if (heroId != 0) {
        val iv = ImageView(this)
        iv.setImageResource(heroId)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        banner.addView(iv)
    }
    val cap = colLayout()
    val capLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    capLp.gravity = Gravity.BOTTOM or Gravity.START
    capLp.setMargins(dp(14), 0, dp(14), dp(10))
    cap.layoutParams = capLp
    cap.addView(mkText("🏆 جام نوروزی آسا", 20f, Palette.GOLD_LIGHT, bold = true, gravity = Gravity.START))
    cap.addView(mkText("تورنمنت حذفی · جایزه ویژه · ثبت‌نام کنید!", 12.5f, Palette.IVORY, gravity = Gravity.START))
    banner.addView(cap)
    banner.isClickable = true
    banner.setOnClickListener { sfx("click"); showTournaments() }
    content.addView(banner)

    val quick = ctaButton("⚡ بازی سریع آنلاین", "gold", Palette.GOLD_TEXT_DARK, 19f)
    quick.setPadding(dp(16), dp(14), dp(16), dp(14))
    quick.setOnClickListener { sfx("click"); startMatchmaking() }
    content.addView(quick, matchWrap())

    val tutLabel = if (tutorialDone) "🎓 آموزش بازی" else "🎓 آموزش بازی — برای شروع پیشنهاد می‌شود"
    val tut = ctaButton(tutLabel, "green", Color.WHITE, 15.5f)
    tut.setPadding(dp(16), dp(11), dp(16), dp(11))
    tut.setOnClickListener { sfx("click"); showTutorialLessons(0) }
    content.addView(tut, matchWrap().apply { topMargin = dp(8) })

    val row1 = rowLayout()
    row1.addView(navTile("👥", "دوستانه", "میز با دوستان", "blue") { showFriends() })
    row1.addView(navTile("🤖", "بازی آفلاین", "با کامپیوتر", "green") { startOfflineNew() })
    row1.addView(navTile("🏆", "تورنمنت", "رقابت حذفی", "purple") { showTournaments() })
    content.addView(row1, matchWrap().apply { topMargin = dp(6) })

    val row2 = rowLayout()
    row2.addView(navTile("🔐", "اتاق خصوصی", "با کد دعوت", "red") { showRoom() })
    row2.addView(navTile("🏅", "لیگ‌ها", "صعود کنید", "gold") { showLeagues() })
    row2.addView(navTile("🛍️", "فروشگاه", "ظاهر سلطنتی", "navy") { showShop() })
    content.addView(row2, matchWrap())

    if (hasSave()) {
        val resume = ctaButton("↩  ادامه بازی ذخیره‌شده", "navy", Palette.GOLD, 15f)
        resume.setOnClickListener { sfx("click"); resumeOffline() }
        content.addView(resume, matchWrap().apply { topMargin = dp(8) })
    }

    // daily missions
    content.addView(sectionTitle("مأموریت‌های امروز 🎁"))
    val missionsBox = colLayout()
    missionsBox.background = panelBg(); missionsBox.setPadding(dp(14), dp(10), dp(14), dp(10))
    for (m in missions()) {
        val claimed = m.id in claimedMissions
        val prog = minOf(m.progress(), m.goal)
        val rowM = rowLayout(Gravity.CENTER_VERTICAL)
        val info = colLayout()
        info.addView(mkText(m.title, 14f, Palette.IVORY, bold = true, gravity = Gravity.START))
        info.addView(mkText("پیشرفت: ${faNum(prog)}/${faNum(m.goal)} · پاداش: ${faNum(m.reward)} سکه", 11.5f, Palette.TEXT_SUB, gravity = Gravity.START))
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = m.goal; bar.progress = prog
        try { bar.progressTintList = android.content.res.ColorStateList.valueOf(Palette.GOLD) } catch (e: Exception) { }
        val barLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)); barLp.topMargin = dp(3)
        bar.layoutParams = barLp
        info.addView(bar)
        rowM.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (claimed) {
            rowM.addView(mkText("✔ دریافت شد", 13f, Palette.TURQ, bold = true))
        } else {
            val claim = ctaButton("دریافت 🎁", "gold", Palette.GOLD_TEXT_DARK, 13f)
            claim.isEnabled = prog >= m.goal
            claim.elevation = 0f
            claim.setOnClickListener {
                coins += m.reward; claimedMissions.add(m.id); savePrefs(); sfx("win")
                toast("🎁 ${faNum(m.reward)} سکه آسا دریافت کردید!")
                showHome()
            }
            rowM.addView(claim)
        }
        missionsBox.addView(rowM, matchWrap().apply { topMargin = dp(8) })
    }
    missionsBox.addView(mkText("سکه آسا ارز مجازی بازی است و قابل تبدیل به پول واقعی نیست.", 11f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(8), 0, 0) })
    content.addView(missionsBox, matchWrap().apply { topMargin = dp(4) })

    val links = rowLayout()
    val bRules = ctaButton("📜 قوانین", "navy", Palette.GOLD, 13f)
    bRules.setOnClickListener { showRulesDialog() }
    val bLb = ctaButton("🏆 جدول امتیاز", "navy", Palette.GOLD, 13f)
    bLb.setOnClickListener { sfx("click"); showLeaderboard() }
    val bProfile = ctaButton("👤 پروفایل", "navy", Palette.GOLD, 13f)
    bProfile.setOnClickListener { sfx("click"); showProfile() }
    for (b in listOf(bRules, bLb, bProfile)) {
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        b.layoutParams = lp; links.addView(b)
    }
    content.addView(links, matchWrap().apply { topMargin = dp(10) })
    val footer = mkText("ASA HOKM · Developed by ZSA Studio", 11.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(14), 0, 0) }
    footer.isClickable = true
    footer.setOnClickListener { sfx("click"); showDeveloperDialog() }
    content.addView(footer)

    // First-run nudge: offer the interactive tutorial to brand-new players.
    if (!prefs.getBoolean("tutorial_prompted", false) && handsPlayed == 0) {
        prefs.edit().putBoolean("tutorial_prompted", true).apply()
        AlertDialog.Builder(this)
            .setTitle("🎓 اولین بار حکم بازی می‌کنید؟")
            .setMessage("آموزش تعاملی ما ۶ درس کوتاه + یک دست کاملِ هدایت‌شده دارد. چند دقیقه وقت بگذارید تا همهٔ قوانین را یاد بگیرید و از بازی لذت ببرید!")
            .setPositiveButton("شروع آموزش 🎓") { _, _ -> showTutorialLessons(0) }
            .setNegativeButton("بلدم، بعداً") { _, _ -> }
            .show()
    }
}

// ============================================================ matchmaking
fun MainActivity.startMatchmaking() {
    if (online.token.isNullOrBlank()) {
        toast("برای بازی سریع آنلاین ابتدا وارد حساب شوید")
        showAuth()
        return
    }
    currentScreen = "matchmaking"
    mmActive = true
    quickPolls = 0
    mmStartMs = System.currentTimeMillis()
    val root = colLayout()
    root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
    root.gravity = Gravity.CENTER_HORIZONTAL
    root.setPadding(dp(24), dp(24), dp(24), dp(24))
    val emblem = avatarView("🏆", 86, Palette.PANEL2, 40f)
    root.addView(emblem)
    val pulse = Runnable {
        if (!mmActive || currentScreen != "matchmaking") return@Runnable
        emblem.animate().scaleX(1.08f).scaleY(1.08f).setDuration(650).withEndAction {
            if (mmActive) emblem.animate().scaleX(1f).scaleY(1f).setDuration(650).start()
        }.start()
    }
    handler.postDelayed(object : Runnable {
        override fun run() {
            if (!mmActive || currentScreen != "matchmaking") return
            pulse.run()
            handler.postDelayed(this, 1400)
        }
    }, 300)
    root.addView(mkText("در جستجوی بازیکن…", 26f, Palette.GOLD, bold = true).apply { setPadding(0, dp(16), 0, 0) })
    root.addView(mkText("هم‌سطح لیگ شما: ${leagueOf(rating)}", 14f, Palette.TEXT_SUB))
    val avRow = rowLayout(Gravity.CENTER)
    avRow.addView(avatarView(avatarEmoji, 56, Palette.TURQ_DARK, 24f))
    for (i in 1..3) {
        val a = avatarView("؟", 56, Palette.PANEL, 22f)
        a.setPadding(dp(10), 0, dp(10), 0)
        avRow.addView(a.apply { val lp = LinearLayout.LayoutParams(dp(56), dp(56)); lp.setMargins(dp(6), 0, dp(6), 0); layoutParams = lp })
    }
    avRow.setPadding(0, dp(16), 0, 0)
    root.addView(avRow)
    mmTimerTv = mkText("۰:۰۰", 30f, Palette.GOLD_LIGHT, bold = true).apply { setPadding(0, dp(12), 0, 0) }
    root.addView(mmTimerTv)
    mmStatusTv = mkText("در صف بازی سریع…", 15f, Palette.IVORY)
    root.addView(mmStatusTv)
    root.addView(mkText("منتظر ماندن طولانی؟ اتاق خصوصی بسازید یا آفلاین بازی کنید.", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(6), 0, dp(16)) })
    val cancel = ctaButton("لغو جستجو ✕", "red", Color.WHITE, 16f)
    cancel.setOnClickListener { sfx("click"); mmActive = false; showHome() }
    val cLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    cancel.layoutParams = cLp
    root.addView(cancel)
    setContentView(root)

    handler.postDelayed(object : Runnable {
        override fun run() {
            if (!mmActive || currentScreen != "matchmaking") return
            val s = ((System.currentTimeMillis() - mmStartMs) / 1000).toInt()
            mmTimerTv?.text = "${faNum(s / 60)}:${faNum(s % 60).padStart(2, '۰')}"
            handler.postDelayed(this, 500)
        }
    }, 500)

    fun poll() {
        if (!mmActive) return
        onlineQuickPlayOnce { room, queued ->
            if (!mmActive) return@onlineQuickPlayOnce
            if (room != null) {
                mmActive = false
                mmStatusTv?.text = "میز ${onlineRoomCode} پیدا شد!"
                if (myUserId.isNotBlank() && myUserId == onlineHostId) {
                    onlineStartMatch()
                } else {
                    toast("میز آماده است — منتظر شروع میزبان بمانید")
                    showRoom()
                }
            } else if (queued) {
                mmStatusTv?.text = "در صف بازی سریع… (${faNum((quickPolls++))})"
                if (quickPolls < 40) handler.postDelayed({ poll() }, 3000)
                else { mmActive = false; toast("بازیکنی پیدا نشد؛ اتاق خصوصی بسازید یا آفلاین بازی کنید"); showHome() }
            } else {
                if (quickPolls++ < 8) handler.postDelayed({ poll() }, 4000)
                else { mmActive = false; showHome() }
            }
        }
    }
    poll()
}

// ============================================================ private room
fun MainActivity.showRoom() {
    currentScreen = "room"
    val content = scaffold(tab = null, title = "اتاق خصوصی")
    content.addView(mkText("میز دوستانه با کد دعوت", 14f, Palette.TEXT_SUB).apply { setPadding(0, 0, 0, dp(8)) })

    val codeTv = mkText(if (onlineRoomCode.isBlank()) "— — —" else onlineRoomCode.replace("(?i)(.)".toRegex(), "$1 "), 34f, Palette.GOLD, bold = true)
    val codeBox = colLayout(); codeBox.gravity = Gravity.CENTER_HORIZONTAL
    codeBox.background = goldPanelBg(); codeBox.setPadding(dp(16), dp(12), dp(16), dp(12))
    codeBox.addView(mkText("کد اتاق", 12.5f, Palette.TEXT_SUB))
    codeBox.addView(codeTv)
    content.addView(codeBox, matchWrap())

    val shareRow = rowLayout()
    val bCopy = ctaButton("📋 کپی کد", "navy", Palette.GOLD, 14f)
    bCopy.setOnClickListener {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ASA HOKM room", onlineRoomCode))
        toast("کد اتاق کپی شد ✔")
    }
    val bShare = ctaButton("📤 اشتراک‌گذاری", "navy", Palette.GOLD, 14f)
    bShare.setOnClickListener {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "بیا حکم آسا بازی کنیم! کد اتاق: $onlineRoomCode")
            }
            startActivity(Intent.createChooser(intent, "دعوت به بازی"))
        } catch (e: Exception) { toast("اشتراک‌گذاری در دسترس نیست") }
    }
    for (b in listOf(bCopy, bShare)) {
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        b.layoutParams = lp; shareRow.addView(b)
    }
    content.addView(shareRow, matchWrap().apply { topMargin = dp(6) })

    content.addView(sectionTitle("بازیکنان میز 🃏"))
    val seatsBox = colLayout()
    seatsBox.background = panelBg(); seatsBox.setPadding(dp(12), dp(8), dp(12), dp(8))
    content.addView(seatsBox, matchWrap())

    val swFill = Switch(this); swFill.text = "پرکردن صندلی خالی با هوش مصنوعی"; swFill.setTextColor(Palette.IVORY); swFill.textSize = 14f; swFill.typeface = Fonts.medium(this); swFill.isChecked = onlineFillAi
    swFill.setOnCheckedChangeListener { _, v -> onlineFillAi = v }
    content.addView(swFill.apply { setPadding(0, dp(10), 0, 0) })

    val startBtn = ctaButton("▶ شروع مسابقه", "gold", Palette.GOLD_TEXT_DARK, 18f)
    startBtn.setPadding(dp(16), dp(13), dp(16), dp(13))
    startBtn.setOnClickListener { sfx("click"); onlineStartMatch() }
    content.addView(startBtn, matchWrap().apply { topMargin = dp(10) })
    val hostHint = mkText("", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(6), 0, 0) }
    content.addView(hostHint)

    fun refresh() {
        codeTv.text = if (onlineRoomCode.isBlank()) "— — —" else onlineRoomCode.replace("(?i)(.)".toRegex(), "$1 ")
        seatsBox.removeAllViews()
        val isHost = myUserId.isNotBlank() && myUserId == onlineHostId
        startBtn.isEnabled = onlineRoomCode.isNotBlank() && isHost
        startBtn.alpha = if (startBtn.isEnabled) 1f else 0.5f
        hostHint.text = when {
            onlineRoomCode.isBlank() -> "ابتدا اتاقی بسازید یا با کد وارد شوید."
            isHost -> "شما میزبان هستید ✔ می‌توانید مسابقه را شروع کنید."
            else -> "فقط میزبان می‌تواند شروع کند؛ منتظر میزبان بمانید."
        }
        for (i in 0..3) {
            val name = onlineSeatNames.getOrElse(i) { "بازیکن" }
            val empty = name == "جای خالی"
            val row = rowLayout(Gravity.CENTER_VERTICAL)
            row.addView(avatarView(when { empty -> "○"; i == mySeat -> avatarEmoji; name.contains("هوش") -> "🤖"; else -> "👤" }, 44, if (i == mySeat) Palette.TURQ_DARK else Palette.PANEL2, 19f))
            val col = colLayout(); col.setPadding(dp(10), 0, 0, 0)
            col.addView(mkText(name, 15f, if (empty) Palette.TEXT_SUB else Palette.IVORY, bold = !empty, gravity = Gravity.START))
            val seatLabel = when {
                empty -> "صندلی ${faNum(i + 1)} · خالی" + if (onlineFillAi) " (با AI پر می‌شود)" else ""
                i == mySeat -> "صندلی ${faNum(i + 1)} · شما ⭐"
                else -> "صندلی ${faNum(i + 1)}"
            }
            col.addView(mkText(seatLabel, 11.5f, Palette.TEXT_SUB, gravity = Gravity.START))
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (isHost && i == mySeat) row.addView(mkText("👑 میزبان", 13f, Palette.GOLD, bold = true))
            seatsBox.addView(row, matchWrap().apply { topMargin = dp(6); bottomMargin = dp(6) })
        }
    }
    roomRefreshHook = { refresh() }

    val bCreate = ctaButton("ساخت اتاق جدید", "green", Color.WHITE, 16f)
    bCreate.setOnClickListener { sfx("click"); onlineCreateRoom { ok -> if (ok) refresh() } }
    content.addView(bCreate, matchWrap().apply { topMargin = dp(14) })

    val joinRow = rowLayout()
    val codeEt = mkEdit("کد اتاق (۶ حرف)", roomCodeText) { roomCodeText = it.trim().uppercase() }
    joinRow.addView(codeEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val bJoin = ctaButton("ورود به اتاق", "blue", Color.WHITE, 15f)
    bJoin.setOnClickListener { sfx("click"); onlineJoinRoom(roomCodeText.trim().uppercase()) { ok -> if (ok) refresh() } }
    joinRow.addView(bJoin.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp })
    content.addView(joinRow, matchWrap().apply { topMargin = dp(8) })

    val bQuick = ctaButton("⚡ بازی سریع به‌جای اتاق خصوصی؟", "navy", Palette.GOLD, 14f)
    bQuick.setOnClickListener { sfx("click"); startMatchmaking() }
    content.addView(bQuick, matchWrap().apply { topMargin = dp(8) })

    refresh()
    if (online.token == null) toast("برای اتاق آنلاین ابتدا وارد حساب شوید (ورود مهمان هم کافی است)")
}

// ============================================================ friends
fun MainActivity.showFriends() {
    currentScreen = "friends"
    val content = scaffold(tab = "friends", title = "دوستان")
    if (online.token.isNullOrBlank()) {
        val p = colLayout(); p.background = panelBg(); p.setPadding(dp(16), dp(14), dp(16), dp(14))
        p.addView(mkText("برای دوستان آنلاین، پیام و دعوت به میز، ابتدا وارد حساب شوید.", 15f, Palette.IVORY, gravity = Gravity.START))
        val b = ctaButton("ورود / ثبت‌نام", "green", Color.WHITE, 16f)
        b.setOnClickListener { sfx("click"); showAuth() }
        p.addView(b, matchWrap().apply { topMargin = dp(10) })
        content.addView(p, matchWrap())
        return
    }
    content.addView(sectionTitle("جستجوی بازیکن 🔎"))
    val searchEt = mkEdit("نام کاربری یا نام نمایشی…", "") { }
    val searchResults = colLayout()
    val bSearch = ctaButton("جستجو", "blue", Color.WHITE, 14f)
    bSearch.setOnClickListener {
        val q = searchEt.text.toString().trim()
        if (q.length < 2) { toast("حداقل ۲ حرف وارد کنید"); return@setOnClickListener }
        sfx("click")
        searchResults.removeAllViews()
        searchResults.addView(mkText("در حال جستجو…", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
        online.request("GET", serverUrlText.trim(), "/api/v1/users/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}", null) { code, json ->
            runOnUiThread {
                searchResults.removeAllViews()
                if (code !in 200..299) { searchResults.addView(mkText("سرور در دسترس نیست.", 13f, Palette.TEXT_SUB, gravity = Gravity.START)); return@runOnUiThread }
                val arr = json?.optJSONArray("users")
                if (arr == null || arr.length() == 0) { searchResults.addView(mkText("کسی پیدا نشد.", 13f, Palette.TEXT_SUB, gravity = Gravity.START)); return@runOnUiThread }
                for (i in 0 until arr.length()) {
                    val u = arr.optJSONObject(i) ?: continue
                    val row = rowLayout(Gravity.CENTER_VERTICAL)
                    row.addView(avatarView("👤", 42, Palette.PANEL2, 18f))
                    val col = colLayout(); col.setPadding(dp(8), 0, 0, 0)
                    col.addView(mkText(u.optString("displayName"), 15f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    col.addView(mkText("${u.optJSONObject("league")?.optString("fa") ?: leagueOf(u.optInt("rating", 1500))} · ${faNum(u.optInt("rating", 1500))} امتیاز${if (u.optBoolean("online")) " · ● آنلاین" else ""}", 11.5f, Palette.TEXT_SUB, gravity = Gravity.START))
                    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val add = ctaButton("＋ دوست", "gold", Palette.GOLD_TEXT_DARK, 12.5f)
                    add.elevation = 0f
                    add.setOnClickListener {
                        online.request("POST", serverUrlText.trim(), "/api/v1/friends/request", JSONObject().put("toUserId", u.optString("id"))) { c2, j2 ->
                            runOnUiThread {
                                if (c2 in 200..299) { toast("درخواست دوستی ارسال شد ✔"); sfx("win") }
                                else toast("ارسال نشد (${faNum(c2)}): ${j2?.optString("error") ?: ""}")
                            }
                        }
                    }
                    row.addView(add)
                    searchResults.addView(row, matchWrap().apply { topMargin = dp(8) })
                }
            }
        }
    }
    val sRow = rowLayout()
    sRow.addView(searchEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    sRow.addView(bSearch.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp })
    content.addView(sRow, matchWrap())
    content.addView(searchResults, matchWrap().apply { topMargin = dp(4) })

    val friendsBox = colLayout()
    val reqBox = colLayout()
    fun refreshFriends() {
        friendsBox.removeAllViews(); reqBox.removeAllViews()
        friendsBox.addView(mkText("در حال بارگذاری…", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
        online.request("GET", serverUrlText.trim(), "/api/v1/friends", null) { code, json ->
            runOnUiThread {
                friendsBox.removeAllViews(); reqBox.removeAllViews()
                if (code !in 200..299 || json == null) {
                    friendsBox.addView(mkText("سرور در دسترس نیست؛ اینترنت و آدرس سرور را بررسی کنید.", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
                    return@runOnUiThread
                }
                val incoming = json.optJSONArray("incoming")
                if (incoming != null && incoming.length() > 0) {
                    reqBox.addView(sectionTitle("درخواست‌های دوستی 📥"))
                    for (i in 0 until incoming.length()) {
                        val r = incoming.optJSONObject(i) ?: continue
                        val sender = r.optJSONObject("fromUser")?.optString("displayName")?.ifBlank { null } ?: storeUserName(r.optString("fromId"))
                        val row = rowLayout(Gravity.CENTER_VERTICAL)
                        row.addView(avatarView("👤", 42, Palette.PANEL2, 18f))
                        row.addView(mkText(sender, 15f, Palette.IVORY, bold = true, gravity = Gravity.START).apply {
                            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp
                        })
                        val acc = ctaButton("پذیرش ✓", "green", Color.WHITE, 12.5f); acc.elevation = 0f
                        val rej = ctaButton("رد ✗", "red", Color.WHITE, 12.5f); rej.elevation = 0f
                        acc.setOnClickListener { respondFriend(r.optString("id"), true) { refreshFriends() } }
                        rej.setOnClickListener { respondFriend(r.optString("id"), false) { refreshFriends() } }
                        row.addView(acc); row.addView(rej.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
                        reqBox.addView(row, matchWrap().apply { topMargin = dp(8) })
                    }
                }
                val friends = json.optJSONArray("friends")
                friendsBox.addView(sectionTitle("دوستان من 👥"))
                if (friends == null || friends.length() == 0) {
                    friendsBox.addView(mkText("هنوز دوستی ندارید؛ با جستجو، بازیکنی را پیدا و اضافه کنید.", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
                    return@runOnUiThread
                }
                for (i in 0 until friends.length()) {
                    val f = friends.optJSONObject(i) ?: continue
                    val u = f.optJSONObject("user") ?: continue
                    val uid = u.optString("id"); val nm = u.optString("displayName")
                    val onlineNow = f.optBoolean("online")
                    val row = rowLayout(Gravity.CENTER_VERTICAL)
                    row.addView(avatarView(if (onlineNow) "🟢" else "👤", 44, if (onlineNow) Palette.TURQ_DARK else Palette.PANEL2, 18f))
                    val col = colLayout(); col.setPadding(dp(8), 0, 0, 0)
                    col.addView(mkText(nm, 15f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    col.addView(mkText("${u.optJSONObject("league")?.optString("fa") ?: leagueOf(u.optInt("rating", 1500))} · ${faGrouped(u.optInt("rating", 1500))} امتیاز · ${if (onlineNow) "آنلاین" else "آفلاین"}", 11.5f, if (onlineNow) Palette.ONLINE_GREEN else Palette.TEXT_SUB, gravity = Gravity.START))
                    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val invite = ctaButton("🎴 دعوت", "gold", Palette.GOLD_TEXT_DARK, 12.5f); invite.elevation = 0f
                    val msg = ctaButton("💬 پیام", "blue", Color.WHITE, 12.5f); msg.elevation = 0f
                    invite.setOnClickListener { inviteFriend(uid, nm) }
                    msg.setOnClickListener { sfx("click"); showPmChat(uid, nm) }
                    row.addView(invite)
                    row.addView(msg.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
                    friendsBox.addView(row, matchWrap().apply { topMargin = dp(10) })
                }
            }
        }
    }
    content.addView(reqBox, matchWrap())
    content.addView(friendsBox, matchWrap().apply { topMargin = dp(6) })
    refreshFriends()
}

fun MainActivity.storeUserName(id: String): String = id.take(8).ifBlank { "بازیکن" }

fun MainActivity.respondFriend(reqId: String, accept: Boolean, done: () -> Unit) {
    online.request("POST", serverUrlText.trim(), "/api/v1/friends/request/$reqId/respond", JSONObject().put("accept", accept)) { code, _ ->
        runOnUiThread { if (code in 200..299) { toast(if (accept) "دوست جدید اضافه شد 🎉" else "رد شد"); sfx("win") }; done() }
    }
}

fun MainActivity.inviteFriend(userId: String, name: String) {
    online.request("POST", serverUrlText.trim(), "/api/v1/friends/invite", JSONObject().put("toUserId", userId)) { code, json ->
        runOnUiThread {
            val room = json?.optJSONObject("room")
            if (code in 200..299 && room != null) {
                onlineRoomCode = room.optString("code")
                mySeat = json?.optInt("seat", findMySeat(room)) ?: 0
                onlineSeatNames = parseSeatNames(room)
                online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
                toast("دعوت برای $name ارسال شد 🎴 اتاق ${onlineRoomCode}")
                sfx("win")
                showRoom()
            } else toast("دعوت ناموفق (${faNum(code)})")
        }
    }
}

// ============================================================ private chat
fun MainActivity.chatRoot(title: String, onBack: () -> Unit): Triple<LinearLayout, LinearLayout, LinearLayout> {
    val root = colLayout()
    root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
    val head = rowLayout(Gravity.CENTER_VERTICAL)
    head.setPadding(dp(12), dp(10), dp(12), dp(6))
    val back = ctaButton("‹ بازگشت", "navy", Palette.IVORY, 13f); back.elevation = 0f
    back.setOnClickListener { sfx("click"); onBack() }
    val t = mkText(title, 18f, Palette.GOLD, bold = true)
    t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    head.addView(back); head.addView(t)
    root.addView(head)
    val sv = ScrollView(this)
    val msgs = colLayout(); msgs.setPadding(dp(14), dp(8), dp(14), dp(8))
    sv.addView(msgs)
    root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    val inputRow = rowLayout(Gravity.CENTER_VERTICAL)
    inputRow.background = roundedBg(Palette.PANEL, Palette.GOLD_DEEP, 1, 0, this)
    inputRow.setPadding(dp(10), dp(8), dp(10), dp(10))
    root.addView(inputRow)
    setContentView(root)
    return Triple(root, msgs, inputRow)
}

fun MainActivity.bubble(parent: LinearLayout, text: String, mine: Boolean, caption: String = "") {
    val row = rowLayout()
    val b = colLayout()
    b.background = roundedBg(if (mine) Color.parseColor("#12392B") else Palette.PANEL2, if (mine) Palette.TURQ_DARK else Palette.PANEL_LINE, 1, 14, this)
    b.setPadding(dp(12), dp(8), dp(12), dp(8))
    b.addView(mkText(text, 14.5f, Palette.IVORY, gravity = Gravity.START))
    if (caption.isNotBlank()) b.addView(mkText(caption, 10.5f, Palette.TEXT_SUB, gravity = Gravity.START))
    row.gravity = Gravity.CENTER_HORIZONTAL
    if (mine) row.gravity = Gravity.END else row.gravity = Gravity.START
    row.addView(b)
    parent.addView(row, matchWrap().apply { topMargin = dp(6) })
}

fun MainActivity.showPmChat(userId: String, name: String) {
    currentScreen = "pmchat"
    val (_, msgs, inputRow) = chatRoot(name) { showFriends() }
    fun load() {
        online.request("GET", serverUrlText.trim(), "/api/v1/messages/$userId", null) { code, json ->
            runOnUiThread {
                msgs.removeAllViews()
                if (code !in 200..299) { msgs.addView(mkText("بارگذاری گفت‌وگو ممکن نشد.", 13f, Palette.TEXT_SUB)); return@runOnUiThread }
                val arr = json?.optJSONArray("messages")
                if (arr == null || arr.length() == 0) { msgs.addView(mkText("هنوز پیامی نیست؛ سلامی بفرستید 👋", 13f, Palette.TEXT_SUB)); return@runOnUiThread }
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    bubble(msgs, m.optString("text"), m.optString("fromId") == myUserId, m.optString("at").take(16).replace("T", " "))
                }
            }
        }
    }
    val et = mkEdit("پیام…", "") { }
    inputRow.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val refresh = ctaButton("↻", "navy", Palette.GOLD, 15f); refresh.elevation = 0f
    refresh.setOnClickListener { sfx("click"); load() }
    val send = ctaButton("ارسال ➤", "green", Color.WHITE, 14f); send.elevation = 0f
    send.setOnClickListener {
        val text = et.text.toString().trim()
        if (text.isEmpty()) return@setOnClickListener
        online.request("POST", serverUrlText.trim(), "/api/v1/messages/$userId", JSONObject().put("text", text)) { code, _ ->
            runOnUiThread { if (code in 200..299) { et.setText(""); load() } else toast("ارسال پیام ناموفق (${faNum(code)})") }
        }
    }
    inputRow.addView(refresh.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
    inputRow.addView(send.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
    load()
}

// ============================================================ groups
fun MainActivity.showGroups() {
    currentScreen = "groups"
    val content = scaffold(tab = "groups", title = "گروه‌ها و باشگاه‌ها")
    if (online.token.isNullOrBlank()) {
        val p = colLayout(); p.background = panelBg(); p.setPadding(dp(16), dp(14), dp(16), dp(16))
        p.addView(mkText("برای ساخت گروه، عضویت و چت گروهی ابتدا وارد حساب شوید.", 15f, Palette.IVORY, gravity = Gravity.START))
        val b = ctaButton("ورود / ثبت‌نام", "green", Color.WHITE, 16f)
        b.setOnClickListener { sfx("click"); showAuth() }
        p.addView(b, matchWrap().apply { topMargin = dp(10) })
        content.addView(p, matchWrap())
        return
    }
    content.addView(sectionTitle("ساخت گروه جدید 🛡️"))
    val createBox = colLayout(); createBox.background = panelBg(); createBox.setPadding(dp(14), dp(10), dp(14), dp(12))
    val gNameEt = mkEdit("نام گروه (مثلاً: باشگاه حکم پارسیان)", "") { }
    val gDescEt = mkEdit("توضیح کوتاه (اختیاری)", "") { }
    createBox.addView(gNameEt, matchWrap())
    createBox.addView(gDescEt, matchWrap().apply { topMargin = dp(6) })
    val listBox = colLayout()
    content.addView(createBox, matchWrap())
    content.addView(sectionTitle("همه گروه‌ها"))
    content.addView(listBox, matchWrap())

    fun refreshGroups() {
        listBox.removeAllViews()
        listBox.addView(mkText("در حال بارگذاری…", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
        online.request("GET", serverUrlText.trim(), "/api/v1/groups", null) { code, json ->
            runOnUiThread {
                listBox.removeAllViews()
                if (code !in 200..299) { listBox.addView(mkText("سرور در دسترس نیست.", 13f, Palette.TEXT_SUB, gravity = Gravity.START)); return@runOnUiThread }
                val arr = json?.optJSONArray("groups")
                if (arr == null || arr.length() == 0) { listBox.addView(mkText("هنوز گروهی ساخته نشده؛ اولین گروه را شما بسازید!", 13f, Palette.TEXT_SUB, gravity = Gravity.START)); return@runOnUiThread }
                for (i in 0 until arr.length()) {
                    val g = arr.optJSONObject(i) ?: continue
                    val gid = g.optString("id"); val gname = g.optString("name"); val isMember = g.optBoolean("isMember")
                    val card = colLayout(); card.background = panelBg(); card.setPadding(dp(14), dp(10), dp(14), dp(10))
                    val head = rowLayout(Gravity.CENTER_VERTICAL)
                    head.addView(avatarView("🛡️", 46, Palette.PANEL2, 20f))
                    val col = colLayout(); col.setPadding(dp(8), 0, 0, 0)
                    col.addView(mkText(gname, 16f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    col.addView(mkText("${faNum(g.optInt("memberCount"))} عضو${if (g.optString("description").isNotBlank()) " · " + g.optString("description") else ""}", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
                    head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    if (isMember) head.addView(mkText("✔ عضو", 12.5f, Palette.TURQ, bold = true))
                    card.addView(head)
                    val btn = ctaButton(if (isMember) "ورود به گروه 💬" else "عضویت در گروه", if (isMember) "blue" else "gold", if (isMember) Color.WHITE else Palette.GOLD_TEXT_DARK, 14f)
                    btn.setOnClickListener {
                        if (isMember) showGroupChat(gid, gname)
                        else online.request("POST", serverUrlText.trim(), "/api/v1/groups/$gid/join", JSONObject()) { c2, _ ->
                            runOnUiThread { if (c2 in 200..299) { toast("عضو گروه ${gname} شدید 🎉"); sfx("win"); showGroupChat(gid, gname) } else toast("عضویت ناموفق (${faNum(c2)})") }
                        }
                    }
                    card.addView(btn, matchWrap().apply { topMargin = dp(8) })
                    listBox.addView(card, matchWrap().apply { topMargin = dp(8) })
                }
            }
        }
    }
    refreshGroups()
    val bCreate = ctaButton("ساخت گروه", "green", Color.WHITE, 15f)
    bCreate.setOnClickListener {
        val nm = gNameEt.text.toString().trim()
        if (nm.isEmpty()) { toast("نام گروه را وارد کنید"); return@setOnClickListener }
        online.request("POST", serverUrlText.trim(), "/api/v1/groups", JSONObject().put("name", nm).put("description", gDescEt.text.toString().trim())) { code, _ ->
            runOnUiThread { if (code in 200..299) { toast("گروه ساخته شد 🎉"); sfx("win"); refreshGroups() } else toast("ساخت گروه ناموفق (${faNum(code)})") }
        }
    }
    createBox.addView(bCreate, matchWrap().apply { topMargin = dp(8) })
}

fun MainActivity.showGroupChat(groupId: String, groupName: String) {
    currentScreen = "groupchat"
    val (root, msgs, inputRow) = chatRoot(groupName) { showGroups() }
    val headRow = rowLayout(Gravity.CENTER)
    headRow.setPadding(dp(12), dp(2), dp(12), dp(6))
    val bTable = ctaButton("🎴 میز خصوصی گروه", "gold", Palette.GOLD_TEXT_DARK, 13.5f); bTable.elevation = 0f
    bTable.setOnClickListener {
        online.request("POST", serverUrlText.trim(), "/api/v1/groups/$groupId/table", JSONObject()) { code, json ->
            runOnUiThread {
                val room = json?.optJSONObject("room")
                if (code in 200..299 && room != null) {
                    onlineRoomCode = room.optString("code")
                    mySeat = json?.optInt("seat", findMySeat(room)) ?: 0
                    onlineSeatNames = parseSeatNames(room)
                    online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
                    toast("میز گروه ساخته شد: اتاق ${onlineRoomCode}")
                    showRoom()
                } else toast("ساخت میز گروه ناموفق (${faNum(code)})")
            }
        }
    }
    val bLeave = ctaButton("ترک گروه", "red", Color.WHITE, 13.5f); bLeave.elevation = 0f
    bLeave.setOnClickListener {
        online.request("POST", serverUrlText.trim(), "/api/v1/groups/$groupId/leave", JSONObject()) { code, _ ->
            runOnUiThread { if (code in 200..299) { toast("از گروه خارج شدید"); showGroups() } else toast("خروج ناموفق (${faNum(code)})") }
        }
    }
    for (b in listOf(bTable, bLeave)) {
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), 0, dp(4), 0)
        b.layoutParams = lp; headRow.addView(b)
    }
    root.addView(headRow, 1)

    fun load() {
        online.request("GET", serverUrlText.trim(), "/api/v1/groups/$groupId/messages", null) { code, json ->
            runOnUiThread {
                msgs.removeAllViews()
                if (code !in 200..299) { msgs.addView(mkText("بارگذاری ممکن نشد.", 13f, Palette.TEXT_SUB)); return@runOnUiThread }
                val arr = json?.optJSONArray("messages")
                if (arr == null || arr.length() == 0) { msgs.addView(mkText("گفت‌وگوی گروه خالی است؛ اولین پیام را بفرستید 👋", 13f, Palette.TEXT_SUB)); return@runOnUiThread }
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    val mine = m.optString("userId") == myUserId
                    bubble(msgs, m.optString("text"), mine, if (mine) "شما" else m.optString("senderName"))
                }
            }
        }
    }
    val et = mkEdit("پیام گروه…", "") { }
    inputRow.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val refresh = ctaButton("↻", "navy", Palette.GOLD, 15f); refresh.elevation = 0f
    refresh.setOnClickListener { sfx("click"); load() }
    val send = ctaButton("ارسال ➤", "green", Color.WHITE, 14f); send.elevation = 0f
    send.setOnClickListener {
        val text = et.text.toString().trim()
        if (text.isEmpty()) return@setOnClickListener
        online.request("POST", serverUrlText.trim(), "/api/v1/groups/$groupId/messages", JSONObject().put("text", text)) { code, _ ->
            runOnUiThread { if (code in 200..299) { et.setText(""); load() } else toast("ارسال ناموفق (${faNum(code)})") }
        }
    }
    inputRow.addView(refresh.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
    inputRow.addView(send.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
    load()
}

// ============================================================ leagues
fun MainActivity.showLeagues() {
    currentScreen = "leagues"
    val content = scaffold(tab = "leagues", title = "لیگ‌ها")
    val ladder = leagueLadder()
    val colors = listOf(
        Color.parseColor("#B07A4A"), Color.parseColor("#C0C8D8"), Color.parseColor("#E8C45A"), Color.parseColor("#7FE3D0"),
        Color.parseColor("#6EC6FF"), Color.parseColor("#B48CFF"), Color.parseColor("#FF8FA3"), Color.parseColor("#F3D27A"),
        Color.parseColor("#FF9E5A"), Color.parseColor("#FF5E7A")
    )
    val rewards = listOf("شروع سفر 👣", "۱۰۰ سکه 🪙", "۲۵۰ سکه 🪙", "۴۰۰ سکه 🪙", "۶۰۰ سکه 🪙", "۸۰۰ سکه 🪙", "۱۲۰۰ سکه 🪙", "۱۷۰۰ سکه 🪙", "۲۴۰۰ سکه 🪙", "۵۰۰۰ سکه 👑")
    val curIdx = ladder.indices.lastOrNull { rating >= ladder[it].first } ?: 0
    val curPanel = colLayout(); curPanel.background = goldPanelBg(); curPanel.setPadding(dp(16), dp(12), dp(16), dp(12))
    curPanel.addView(mkText("لیگ فعلی شما", 13f, Palette.TEXT_SUB))
    curPanel.addView(mkText("${ladder[curIdx].second} · ${ladder[curIdx].third}", 24f, Palette.GOLD, bold = true))
    curPanel.addView(mkText("امتیاز: ${faGrouped(rating)} · سطح ${faNum(levelOf(rating))}", 14f, Palette.IVORY))
    if (curIdx < ladder.lastIndex) {
        val nextMin = ladder[curIdx + 1].first
        val span = (nextMin - ladder[curIdx].first).coerceAtLeast(1)
        val pct = (((rating - ladder[curIdx].first) * 100) / span).coerceIn(0, 100)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100; bar.progress = pct
        try { bar.progressTintList = android.content.res.ColorStateList.valueOf(Palette.GOLD) } catch (e: Exception) { }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)); lp.topMargin = dp(8)
        bar.layoutParams = lp
        curPanel.addView(bar)
        curPanel.addView(mkText("تا لیگ بعدی (${ladder[curIdx + 1].second}): ${faNum(nextMin - rating)} امتیاز (${faNum(pct)}٪)", 12.5f, Palette.TEXT_SUB).apply { setPadding(0, dp(6), 0, 0) })
    } else {
        curPanel.addView(mkText("به بالاترین لیگ رسیده‌اید 👑", 13f, Palette.TURQ, bold = true).apply { setPadding(0, dp(6), 0, 0) })
    }
    content.addView(curPanel, matchWrap())

    content.addView(sectionTitle("نردبان لیگ‌ها 🏅"))
    val listBox = colLayout()
    for (i in ladder.indices) {
        val (minR, fa, en) = ladder[i]
        val maxR = if (i < ladder.lastIndex) ladder[i + 1].first - 1 else null
        val isCur = i == curIdx
        val row = colLayout()
        row.background = if (isCur) goldPanelBg() else panelBg()
        row.setPadding(dp(14), dp(10), dp(14), dp(10))
        val head = rowLayout(Gravity.CENTER_VERTICAL)
        val medal = avatarView(listOf("🥉", "🥈", "🏅", "💠", "💎", "⭐", "🌟", "👑", "🔥", "🏆")[i], 48, colors[i], 20f)
        head.addView(medal)
        val col = colLayout(); col.setPadding(dp(10), 0, 0, 0)
        col.addView(mkText("$fa · $en", 16.5f, if (isCur) Palette.GOLD else Palette.IVORY, bold = true, gravity = Gravity.START))
        col.addView(mkText("از ${faGrouped(minR)} امتیاز${if (maxR != null) " تا ${faGrouped(maxR)}" else " به بالا"} · جایزه صعود: ${rewards[i]}", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (isCur) head.addView(mkText("⭐ شما اینجایید", 13f, Palette.GOLD, bold = true))
        row.addView(head)
        listBox.addView(row, matchWrap().apply { topMargin = dp(8) })
    }
    content.addView(listBox, matchWrap())
    val lb = ctaButton("🏆 مشاهده جدول امتیاز", "gold", Palette.GOLD_TEXT_DARK, 16f)
    lb.setOnClickListener { sfx("click"); showLeaderboard() }
    content.addView(lb, matchWrap().apply { topMargin = dp(14) })
    content.addView(mkText("امتیاز لیگ از نتایج مسابقات آنلاین سرور و بازی‌های آفلاین شما حساب می‌شود؛ دستکاری امتیاز در سرور ممکن نیست.", 11.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
}

// ============================================================ leaderboard
fun MainActivity.showLeaderboard() {
    currentScreen = "leaderboard"
    val content = scaffold(tab = null, title = "جدول امتیاز")
    val periods = listOf("روز" to "day", "هفته" to "week", "ماه" to "month", "همه" to "all")
    var period = "day"
    val listBox = colLayout()
    val ownBox = colLayout()
    fun rowFor(rank: Int, name: String, league: String, value: String, mine: Boolean) {
        val row = colLayout()
        row.background = if (mine) goldPanelBg() else panelBg()
        row.setPadding(dp(12), dp(8), dp(12), dp(8))
        val h = rowLayout(Gravity.CENTER_VERTICAL)
        val medal = when (rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> null }
        h.addView(if (medal != null) mkText(medal, 22f, Palette.IVORY) else mkText(faNum(rank), 17f, Palette.GOLD, bold = true).apply { minWidth = dp(30); gravity = Gravity.CENTER })
        h.addView(avatarView(name.take(1).ifBlank { "؟" }, 40, if (mine) Palette.TURQ_DARK else Palette.PANEL2, 16f).apply { val lp = LinearLayout.LayoutParams(dp(40), dp(40)); lp.setMargins(dp(8), 0, dp(8), 0); layoutParams = lp })
        val col = colLayout()
        col.addView(mkText(name + if (mine) " (شما)" else "", 15.5f, Palette.IVORY, bold = true, gravity = Gravity.START))
        col.addView(mkText(league, 11.5f, Palette.TEXT_SUB, gravity = Gravity.START))
        h.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        h.addView(mkText(value, 16f, Palette.GOLD, bold = true))
        row.addView(h)
        listBox.addView(row, matchWrap().apply { topMargin = dp(6) })
    }
    fun load(periodKey: String) {
        listBox.removeAllViews(); ownBox.removeAllViews()
        listBox.addView(mkText("در حال بارگذاری جدول…", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
        if (online.token == null) {
            listBox.removeAllViews()
            listBox.addView(mkText("برای جدول جهانی ابتدا وارد حساب شوید.", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
            ownBox.addView(mkText("امتیاز محلی شما: ${faGrouped(rating)} (${leagueOf(rating)})\nدست‌های بازی‌شده: ${faNum(handsPlayed)} · برد: ${faNum(handsWon)} · برد مسابقه: ${faNum(matchesWon)} · کوت: ${faNum(kutes)}", 14f, Palette.IVORY, gravity = Gravity.START))
            return
        }
        online.request("GET", serverUrlText.trim(), "/api/v1/leaderboards?period=$periodKey", null) { code, json ->
            runOnUiThread {
                listBox.removeAllViews(); ownBox.removeAllViews()
                if (code !in 200..299 || json == null) {
                    listBox.addView(mkText("جدول آنلاین در دسترس نیست (سرور آنلاین؟)\nامتیاز محلی شما: ${faGrouped(rating)} (${leagueOf(rating)})", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
                    return@runOnUiThread
                }
                val arr = json.optJSONArray("leaderboard")
                var myRank = -1
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val u = arr.optJSONObject(i) ?: continue
                        val mine = u.optString("id") == myUserId
                        if (mine) myRank = i + 1
                        val value = if (periodKey == "all") faGrouped(u.optInt("rating")) else faGrouped(u.optInt("periodScore"))
                        rowFor(i + 1, u.optString("displayName"), u.optJSONObject("league")?.optString("fa") ?: leagueOf(u.optInt("rating", 1500)), value, mine)
                    }
                }
                if (arr == null || arr.length() == 0) listBox.addView(mkText("در این بازه هنوز نتیجه‌ای ثبت نشده؛ اولین مسابقه را شما بازی کنید!", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
                val msg = if (myRank > 0) "رتبه شما در این بازه: ${faNum(myRank)} 🎯" else "شما در این بازه نتیجه‌ای ندارید؛ امتیاز کلی شما: ${faGrouped(rating)} (${leagueOf(rating)})"
                ownBox.addView(mkText(msg, 14f, Palette.GOLD, bold = true, gravity = Gravity.START))
            }
        }
    }
    val tabs = rowLayout()
    for ((label, key) in periods) {
        val chip = mkChip(label, period == key) { }
        chip.tag = key
        chip.setOnClickListener {
            period = key; sfx("click")
            for (i in 0 until tabs.childCount) {
                val c = tabs.getChildAt(i) as? Button ?: continue
                val sel = c.tag == key
                c.text = periods.first { it.second == c.tag }.first
                c.background = if (sel) verticalGradientBg(Palette.GOLD_LIGHT, Palette.GOLD_DEEP, 999, null, 1, this)
                else verticalGradientBg(Palette.PANEL2, Palette.NAVY2, 999, Palette.PANEL_LINE, 1, this)
                c.setTextColor(if (sel) Palette.GOLD_TEXT_DARK else Palette.TEXT_SUB)
            }
            load(key)
        }
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        chip.layoutParams = lp
        tabs.addView(chip)
    }
    content.addView(tabs, matchWrap())
    content.addView(listBox, matchWrap().apply { topMargin = dp(8) })
    content.addView(ownBox, matchWrap().apply { topMargin = dp(10) })
    val lg = ctaButton("🏅 دیدن لیگ‌ها و صعود", "navy", Palette.GOLD, 15f)
    lg.setOnClickListener { sfx("click"); showLeagues() }
    content.addView(lg, matchWrap().apply { topMargin = dp(10) })
    load(period)
}

// ============================================================ tournaments
fun MainActivity.showTournaments() {
    currentScreen = "tournaments"
    val content = scaffold(tab = null, title = "تورنمنت‌ها")
    val banner = colLayout()
    banner.background = verticalGradientBg(Palette.PURPLE_TOP, Palette.PURPLE_BOTTOM, 18, Palette.GOLD, 1, this)
    banner.setPadding(dp(16), dp(14), dp(16), dp(14))
    banner.addView(mkText("🏆 جام نوروزی آسا", 22f, Color.WHITE, bold = true, gravity = Gravity.START))
    banner.addView(mkText("تورنمنت حذفی چهارنفره · جایزه قهرمان: ۵۰۰۰ سکه آسا و نشان رویال 👑", 13f, Palette.IVORY, gravity = Gravity.START))
    content.addView(banner, matchWrap())

    val listBox = colLayout()
    content.addView(sectionTitle("تورنمنت‌های در دسترس 🏅"))
    content.addView(listBox, matchWrap())

    content.addView(sectionTitle("نمودار حذفی شما 🌿"))
    val bracketBox = colLayout()
    bracketBox.background = panelBg(); bracketBox.setPadding(dp(14), dp(10), dp(14), dp(12))
    val myT = registeredTournaments.toList()
    if (myT.isEmpty()) {
        bracketBox.addView(mkText("هنوز در تورنمنتی ثبت‌نام نکرده‌اید؛ پس از ثبت‌نام، جایگاه شما این‌جا نمایش داده می‌شود.", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START))
    } else {
        bracketBox.addView(mkText("شما در ${faNum(myT.size)} تورنمنت ثبت شده‌اید ✔", 14.5f, Palette.TURQ, bold = true, gravity = Gravity.START))
        bracketBox.addView(mkText("دور بعد: پس از تکمیل ظرفیت و قرعه‌کشی سرور، حریف شما مشخص می‌شود. نتایج و جدول در همین‌جا به‌روز می‌شود.", 13f, Palette.IVORY, gravity = Gravity.START).apply { setPadding(0, dp(6), 0, 0) })
        val dots = rowLayout(Gravity.CENTER)
        dots.addView(mkText("شما ⭐ ➜", 14f, Palette.GOLD, bold = true))
        dots.addView(mkText("نیمه‌نهایی ➜", 13f, Palette.TEXT_SUB))
        dots.addView(mkText("فینال 🏆", 13f, Palette.TEXT_SUB))
        bracketBox.addView(dots.apply { setPadding(0, dp(8), 0, 0) })
    }
    content.addView(bracketBox, matchWrap())

    fun renderRows(items: List<Triple<String, String, Int>>) {
        listBox.removeAllViews()
        if (items.isEmpty()) { listBox.addView(mkText("تورنمنتی در دسترس نیست.", 14f, Palette.TEXT_SUB, gravity = Gravity.START)); return }
        for ((id, name, registeredCount) in items) {
            val row = colLayout(); row.background = panelBg(); row.setPadding(dp(14), dp(10), dp(14), dp(10))
            val head = rowLayout(Gravity.CENTER_VERTICAL)
            head.addView(avatarView("🏆", 46, Palette.PURPLE_BOTTOM, 20f))
            val info = colLayout(); info.setPadding(dp(10), 0, 0, 0)
            info.addView(mkText(name, 16f, Palette.IVORY, bold = true, gravity = Gravity.START))
            info.addView(mkText("ثبت‌نام‌شده‌ها: ${faNum(registeredCount)} نفر", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
            head.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(head)
            val done = id in registeredTournaments
            val btn = ctaButton(if (done) "✔ ثبت‌نام شما ثبت شد" else "ثبت‌نام در تورنمنت", if (done) "green" else "gold", if (done) Color.WHITE else Palette.GOLD_TEXT_DARK, 14f)
            btn.isEnabled = !done
            btn.setOnClickListener {
                if (online.token != null) {
                    online.request("POST", serverUrlText.trim(), "/api/v1/tournaments/$id/register", JSONObject()) { code, _ ->
                        runOnUiThread {
                            if (code in 200..299) { registeredTournaments.add(id); savePrefs(); sfx("win"); toast("🏅 در تورنمنت ثبت‌نام شدید!"); showTournaments() }
                            else toast("ثبت‌نام ناموفق (${faNum(code)}) — شاید ظرفیت تکمیل است")
                        }
                    }
                } else {
                    registeredTournaments.add(id); savePrefs(); sfx("win"); toast("🏅 ثبت‌نام محلی انجام شد؛ پس از ورود آنلاین دوباره ثبت کنید")
                    showTournaments()
                }
            }
            row.addView(btn, matchWrap().apply { topMargin = dp(8) })
            listBox.addView(row, matchWrap().apply { topMargin = dp(8) })
        }
    }
    val bundled = listOf(
        Triple("t-nowruz", "جام نوروزی آسا (حذفی)", 0),
        Triple("t-weekly", "لیگ هفتگی آسا", 0),
    )
    if (online.token != null) {
        listBox.addView(mkText("در حال بارگذاری از سرور…", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
        online.request("GET", serverUrlText.trim(), "/api/v1/tournaments", null) { code, json ->
            runOnUiThread {
                val arr = json?.optJSONArray("tournaments")
                if (code in 200..299 && arr != null && arr.length() > 0) {
                    val items = (0 until arr.length()).mapNotNull { i ->
                        val t = arr.optJSONObject(i) ?: return@mapNotNull null
                        Triple(t.optString("id"), t.optString("name"), t.optJSONArray("registered")?.length() ?: 0)
                    }
                    renderRows(items)
                } else renderRows(bundled)
            }
        }
    } else renderRows(bundled)
}

// ============================================================ shop
fun MainActivity.showShop() {
    currentScreen = "shop"
    val content = scaffold(tab = "shop", title = "فروشگاه")
    val wallet = rowLayout(Gravity.CENTER_VERTICAL)
    wallet.addView(mkText("کیف پول شما:", 14f, Palette.TEXT_SUB))
    wallet.addView(valuePill("🪙", faGrouped(coins), Palette.GOLD).apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp })
    wallet.addView(valuePill("💎", faGrouped(gems), Palette.TURQ).apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(6), 0, 0, 0); layoutParams = lp })
    content.addView(wallet, matchWrap())
    content.addView(mkText("همه اقلام فروشگاه فقط ظاهری‌اند و هیچ قدرت یا شانس رقابتی نمی‌سازند.", 12f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(6), 0, dp(4)) })

    var shopTab = "backs"
    val tabBox = colLayout()
    content.addView(tabBox, matchWrap())

    fun renderTab() {
        tabBox.removeAllViews()
        val tabs = rowLayout()
        for ((key, label) in listOf("backs" to "پشت کارت", "tables" to "میز", "avatars" to "آواتار", "packs" to "بسته‌ها")) {
            val chip = mkChip(label, shopTab == key) { }
            chip.setOnClickListener { shopTab = key; sfx("click"); renderTab() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            chip.layoutParams = lp
            tabs.addView(chip)
        }
        tabBox.addView(tabs, matchWrap())
        val body = colLayout()
        tabBox.addView(body, matchWrap().apply { topMargin = dp(10) })

        when (shopTab) {
            "backs" -> {
                val backs = listOf(
                    Triple("royal", "پشت کارت سلطنتی", 0),
                    Triple("burgundy", "پشت کارت شرابی", 50),
                    Triple("teal", "پشت کارت فیروزه‌ای", 150),
                    Triple("purple", "پشت کارت بنفش رویال", 300),
                    Triple("emerald", "پشت کارت زمردی", 300),
                )
                for ((key, name, price) in backs) {
                    val row = rowLayout(Gravity.CENTER_VERTICAL)
                    row.background = panelBg(); row.setPadding(dp(12), dp(8), dp(12), dp(8))
                    val iv = ImageView(this@showShop); iv.setImageResource(backResId(key)); iv.scaleType = ImageView.ScaleType.FIT_XY
                    iv.layoutParams = LinearLayout.LayoutParams(dp(44), dp(64))
                    row.addView(iv)
                    val info = colLayout(); info.setPadding(dp(10), 0, 0, 0)
                    info.addView(mkText(name, 15.5f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    info.addView(mkText(if (price == 0) "پیش‌فرض بازی" else "${faGrouped(price)} سکه آسا", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
                    row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val owned = key in ownedBacks
                    val selected = key == cardBackKey
                    val btn = ctaButton(
                        when { selected -> "✔ انتخاب شده"; owned -> "انتخاب کن"; else -> "خرید ${faNum(price)} 🪙" },
                        if (selected) "green" else "gold", if (selected) Color.WHITE else Palette.GOLD_TEXT_DARK, 13f
                    )
                    btn.elevation = 0f; btn.isEnabled = !selected
                    btn.setOnClickListener {
                        if (!owned) {
                            if (coins < price) { toast("سکه کافی ندارید؛ مأموریت‌های روزانه را کامل کنید"); return@setOnClickListener }
                            coins -= price; ownedBacks.add(key)
                        }
                        cardBackKey = key; savePrefs(); sfx("win")
                        toast("✨ پشت کارت «$name» انتخاب شد")
                        renderTab()
                    }
                    row.addView(btn)
                    body.addView(row, matchWrap().apply { topMargin = dp(8) })
                }
            }
            "tables" -> {
                val themes = listOf(
                    Triple("navy", "میز سبز سلطنتی", 0),
                    Triple("burgundy", "میز شرابی", 200),
                    Triple("teal", "میز فیروزه‌ای", 200),
                )
                for ((key, name, price) in themes) {
                    val row = rowLayout(Gravity.CENTER_VERTICAL)
                    row.background = panelBg(); row.setPadding(dp(12), dp(8), dp(12), dp(8))
                    val sw = View(this@showShop)
                    val (topC, botC) = when (key) {
                        "burgundy" -> Palette.TABLE_BURGUNDY_TOP to Palette.TABLE_BURGUNDY_BOTTOM
                        "teal" -> Palette.TABLE_TEAL_TOP to Palette.TABLE_TEAL_BOTTOM
                        else -> Palette.TABLE_GREEN_TOP to Palette.TABLE_GREEN_BOTTOM
                    }
                    sw.background = verticalGradientBg(topC, botC, 12, Palette.GOLD, 1, this@showShop)
                    sw.layoutParams = LinearLayout.LayoutParams(dp(84), dp(52))
                    row.addView(sw)
                    val info = colLayout(); info.setPadding(dp(10), 0, 0, 0)
                    info.addView(mkText(name, 15.5f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    info.addView(mkText(if (price == 0) "پیش‌فرض بازی" else "${faGrouped(price)} سکه آسا", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
                    row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val owned = key in ownedTables
                    val selected = key == tableThemeKey
                    val btn = ctaButton(
                        when { selected -> "✔ انتخاب شده"; owned -> "انتخاب کن"; else -> "خرید ${faNum(price)} 🪙" },
                        if (selected) "green" else "gold", if (selected) Color.WHITE else Palette.GOLD_TEXT_DARK, 13f
                    )
                    btn.elevation = 0f; btn.isEnabled = !selected
                    btn.setOnClickListener {
                        if (!owned) {
                            if (coins < price) { toast("سکه کافی ندارید؛ مأموریت‌های روزانه را کامل کنید"); return@setOnClickListener }
                            coins -= price; ownedTables.add(key)
                        }
                        tableThemeKey = key; savePrefs(); sfx("win")
                        toast("🎨 تم میز: $name")
                        if (tableReady()) tableFrame.background = tableBgDrawable()
                        renderTab()
                    }
                    row.addView(btn)
                    body.addView(row, matchWrap().apply { topMargin = dp(8) })
                }
            }
            "avatars" -> {
                body.addView(mkText("آواتار میز شما را انتخاب کنید:", 14f, Palette.TEXT_SUB, gravity = Gravity.START))
                val row = rowLayout(Gravity.CENTER)
                for (em in listOf("🦁", "🐯", "🦅", "👑", "🐺", "🦊")) {
                    val sel = em == avatarEmoji
                    val cell = avatarView(em, 58, if (sel) Palette.TURQ_DARK else Palette.PANEL2, 26f)
                    cell.background = ovalBg(if (sel) Palette.TURQ_DARK else Palette.PANEL2, if (sel) Palette.TURQ else Palette.GOLD, this@showShop)
                    val lp = LinearLayout.LayoutParams(dp(58), dp(58)); lp.setMargins(dp(5), dp(8), dp(5), 0)
                    cell.layoutParams = lp
                    cell.isClickable = true
                    cell.setOnClickListener { avatarEmoji = em; savePrefs(); sfx("click"); toast("آواتار شما: $em"); renderTab() }
                    row.addView(cell)
                }
                body.addView(row, matchWrap().apply { topMargin = dp(4) })
                body.addView(mkText("آواتار رایگان است و در لابی، پروفایل و میز بازی دیده می‌شود.", 12f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
            }
            else -> { // packs
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val claimedToday = lastFreePackDate == today
                val freeBox = colLayout(); freeBox.background = goldPanelBg(); freeBox.setPadding(dp(14), dp(10), dp(14), dp(12))
                freeBox.addView(mkText("🎁 بسته روزانه رایگان", 17f, Palette.GOLD, bold = true, gravity = Gravity.START))
                freeBox.addView(mkText("هر روز ${faNum(100)} سکه آسا رایگان بگیرید!", 13f, Palette.IVORY, gravity = Gravity.START))
                val claimBtn = ctaButton(if (claimedToday) "✔ امروز دریافت شد" else "دریافت ${faNum(100)} سکه", "gold", Palette.GOLD_TEXT_DARK, 15f)
                claimBtn.isEnabled = !claimedToday
                claimBtn.setOnClickListener {
                    coins += 100; lastFreePackDate = today; savePrefs(); sfx("win")
                    toast("🎁 ${faNum(100)} سکه به کیف پول شما اضافه شد!")
                    renderTab()
                }
                freeBox.addView(claimBtn, matchWrap().apply { topMargin = dp(8) })
                body.addView(freeBox, matchWrap())

                val bundle = colLayout(); bundle.background = verticalGradientBg(Palette.PURPLE_TOP, Palette.PURPLE_BOTTOM, 18, Palette.GOLD, 1, this@showShop)
                bundle.setPadding(dp(14), dp(12), dp(14), dp(12))
                bundle.addView(mkText("👑 بسته سلطنتی ویژه", 18f, Color.WHITE, bold = true, gravity = Gravity.START))
                bundle.addView(mkText("هر ۵ پشت کارت + هر ۳ میز بازی — همه اقلام ظاهری فروشگاه", 13f, Palette.IVORY, gravity = Gravity.START))
                val allOwned = ownedBacks.size >= 5 && ownedTables.size >= 3
                val bBtn = ctaButton(if (allOwned) "✔ همه اقلام را دارید" else "خرید بسته: ${faGrouped(500)} سکه 🪙", "gold", Palette.GOLD_TEXT_DARK, 15f)
                bBtn.isEnabled = !allOwned
                bBtn.setOnClickListener {
                    if (coins < 500) { toast("سکه کافی ندارید؛ مأموریت‌ها و بسته روزانه را فراموش نکنید"); return@setOnClickListener }
                    coins -= 500
                    ownedBacks.addAll(listOf("royal", "burgundy", "teal", "purple", "emerald"))
                    ownedTables.addAll(listOf("navy", "burgundy", "teal"))
                    savePrefs(); sfx("win")
                    toast("👑 بسته سلطنتی فعال شد!")
                    renderTab()
                }
                bundle.addView(bBtn, matchWrap().apply { topMargin = dp(8) })
                body.addView(bundle, matchWrap().apply { topMargin = dp(10) })

                body.addView(sectionTitle("بسته‌های سکه"))
                for ((title, amount, price) in listOf(Triple("بسته کوچک", "۱٬۰۰۰", "۱۹٬۰۰۰ تومان"), Triple("بسته متوسط", "۵٬۰۰۰", "۷۹٬۰۰۰ تومان"), Triple("بسته بزرگ", "۱۵٬۰۰۰", "۱۹۹٬۰۰۰ تومان"))) {
                    val row = rowLayout(Gravity.CENTER_VERTICAL)
                    row.background = panelBg(); row.setPadding(dp(12), dp(10), dp(12), dp(10))
                    val col = colLayout()
                    col.addView(mkText("$title · $amount سکه 🪙", 15f, Palette.IVORY, bold = true, gravity = Gravity.START))
                    col.addView(mkText("قیمت کافه بازار: $price", 12f, Palette.TEXT_SUB, gravity = Gravity.START))
                    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val buy = ctaButton("خرید", "navy", Palette.GOLD, 13f)
                    buy.elevation = 0f
                    buy.setOnClickListener { toast("پرداخت درون‌برنامه‌ای پس از انتشار در کافه بازار فعال می‌شود؛ فعلاً سکه از بازی و مأموریت به دست می‌آید.") }
                    row.addView(buy)
                    body.addView(row, matchWrap().apply { topMargin = dp(8) })
                }
                body.addView(mkText("سکه آسا فقط برای اقلام ظاهری است، قابل انتقال یا تبدیل به پول واقعی نیست و هیچ مزیت رقابتی نمی‌سازد.", 11.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
            }
        }
    }
    renderTab()
}

// ============================================================ settings
fun MainActivity.settingRow(label: String, control: View): LinearLayout {
    val row = rowLayout(Gravity.CENTER_VERTICAL)
    row.background = panelBg(); row.setPadding(dp(14), dp(10), dp(14), dp(10))
    val t = mkText(label, 15f, Palette.IVORY, bold = true, gravity = Gravity.START)
    t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    row.addView(t)
    row.addView(control)
    return row
}

fun MainActivity.showSettings() {
    currentScreen = "settings"
    val content = scaffold(tab = null, title = "تنظیمات")
    content.addView(sectionTitle("صدا و موسیقی 🎵"))
    val swMusic = Switch(this); swMusic.isChecked = musicOn
    swMusic.setOnCheckedChangeListener { _, v -> musicOn = v; savePrefs(); startMusicIfEnabled(); if (v) sfx("click") }
    content.addView(settingRow("موسیقی پس‌زمینه", swMusic), matchWrap().apply { topMargin = dp(6) })

    fun volRow(label: String, initial: Int, onChange: (Int) -> Unit): LinearLayout {
        val row = rowLayout(Gravity.CENTER_VERTICAL)
        row.background = panelBg(); row.setPadding(dp(14), dp(10), dp(14), dp(10))
        val lab = mkText("$label: ${faNum(initial)}٪", 14.5f, Palette.IVORY, bold = true, gravity = Gravity.START)
        lab.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val seek = SeekBar(this)
        seek.max = 100; seek.progress = initial
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { lab.text = "$label: ${faNum(p)}٪"; onChange(p); savePrefs() }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { onChange(seek.progress); savePrefs() }
        })
        seek.layoutParams = LinearLayout.LayoutParams(dp(170), ViewGroup.LayoutParams.WRAP_CONTENT)
        row.addView(lab); row.addView(seek)
        return row
    }
    content.addView(volRow("صدای موسیقی", musicVol) { musicVol = it; applyMusicVolume() }, matchWrap().apply { topMargin = dp(6) })
    val swSound = Switch(this); swSound.isChecked = soundOn
    swSound.setOnCheckedChangeListener { _, v -> soundOn = v; savePrefs(); if (v) sfx("click") }
    content.addView(settingRow("جلوه‌های صوتی", swSound), matchWrap().apply { topMargin = dp(6) })
    content.addView(volRow("صدای جلوه‌ها", sfxVol) { sfxVol = it }, matchWrap().apply { topMargin = dp(6) })

    content.addView(sectionTitle("بازی 🎴"))
    content.addView(mkText("سرعت بازی:", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START))
    content.addView(chipRow(listOf("آرام" to 950, "معمولی" to 550, "سریع" to 240), speedMs) { speedMs = it; savePrefs(); showSettings() }, matchWrap().apply { topMargin = dp(4) })
    content.addView(mkText("سطح هوش مصنوعی آفلاین:", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    content.addView(chipRow(AiPlayer.LEVEL_NAMES_FA.mapIndexed { i, n -> n to i }, aiLevel) { aiLevel = it; savePrefs(); showSettings() }, matchWrap().apply { topMargin = dp(4) })
    content.addView(mkText("امتیاز هدف مسابقه:", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    content.addView(chipRow(listOf("۷" to 7, "۱۰" to 10, "۱۵" to 15), targetScore) { targetScore = it; savePrefs(); showSettings() }, matchWrap().apply { topMargin = dp(4) })
    val swTimer = Switch(this); swTimer.isChecked = timerOn
    swTimer.setOnCheckedChangeListener { _, v -> timerOn = v; savePrefs() }
    content.addView(settingRow("زمان‌بندی نوبت (۳۰ ثانیه)", swTimer), matchWrap().apply { topMargin = dp(10) })
    content.addView(mkText("کیفیت گرافیک:", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    val qRow = rowLayout()
    for ((label, key) in listOf("بالا" to "high", "پایین (سبک‌تر)" to "low")) {
        val chip = mkChip(label, quality == key) { }
        chip.setOnClickListener { quality = key; savePrefs(); sfx("click"); toast("کیفیت: $label — در میز بعدی اعمال می‌شود"); showSettings() }
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        chip.layoutParams = lp; qRow.addView(chip)
    }
    content.addView(qRow, matchWrap().apply { topMargin = dp(4) })
    content.addView(mkText("زبان بازی:", 13.5f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(10), 0, 0) })
    val langRow = rowLayout()
    val faChip = mkChip("فارسی ✔", true) { }
    val lpFa = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lpFa.setMargins(dp(3), dp(3), dp(3), dp(3))
    faChip.layoutParams = lpFa
    langRow.addView(faChip)
    content.addView(langRow, matchWrap().apply { topMargin = dp(4) })

    content.addView(sectionTitle("حساب و سرور 🌐"))
    val accBox = colLayout(); accBox.background = panelBg(); accBox.setPadding(dp(14), dp(10), dp(14), dp(12))
    accBox.addView(mkText(if (online.token != null) "وارد شده‌اید ✔" else "وارد نشده‌اید", 14.5f, if (online.token != null) Palette.TURQ else Palette.TEXT_SUB, bold = true, gravity = Gravity.START))
    accBox.addView(mkText("آدرس سرور:", 13f, Palette.TEXT_SUB, gravity = Gravity.START).apply { setPadding(0, dp(8), 0, 0) })
    val urlEt = mkEdit("https://api.zsastudio.ir", serverUrlText, ltr = true) { serverUrlText = it }
    accBox.addView(urlEt, matchWrap())
    val bSaveUrl = ctaButton("ذخیره آدرس سرور", "navy", Palette.GOLD, 14f)
    bSaveUrl.setOnClickListener { prefs.edit().putString("server_url", serverUrlText).apply(); toast("آدرس سرور ذخیره شد ✔") }
    accBox.addView(bSaveUrl, matchWrap().apply { topMargin = dp(8) })
    if (online.token != null) {
        val bOut = ctaButton("خروج از حساب آنلاین", "red", Color.WHITE, 14f)
        bOut.setOnClickListener {
            online.token = null; online.refreshToken = null; myUserId = ""
            prefs.edit().remove("online_token").remove("online_refresh_token").remove("online_user_id").apply()
            online.disconnect()
            toast("از حساب آنلاین خارج شدید")
            showAuth()
        }
        accBox.addView(bOut, matchWrap().apply { topMargin = dp(8) })
    } else {
        val bIn = ctaButton("ورود / ثبت‌نام آنلاین", "green", Color.WHITE, 14f)
        bIn.setOnClickListener { sfx("click"); showAuth() }
        accBox.addView(bIn, matchWrap().apply { topMargin = dp(8) })
    }
    content.addView(accBox, matchWrap())

    content.addView(sectionTitle("پشتیبانی و درباره ℹ️"))
    val bTut = ctaButton("🎓 آموزش بازی (درس‌های گام‌به‌گام)", "green", Color.WHITE, 15f)
    bTut.setOnClickListener { showTutorialLessons(0) }
    content.addView(bTut, matchWrap())
    val bRules = ctaButton("📜 قوانین حکم آسا", "navy", Palette.GOLD, 15f)
    bRules.setOnClickListener { showRulesDialog() }
    content.addView(bRules, matchWrap().apply { topMargin = dp(8) })
    val bReport = ctaButton("🚩 گزارش مشکل یا تخلف", "navy", Palette.GOLD, 15f)
    bReport.setOnClickListener { showReportDialog() }
    content.addView(bReport, matchWrap().apply { topMargin = dp(8) })
    if (hasSave()) {
        val bDel = ctaButton("🗑️ حذف ذخیره بازی آفلاین", "red", Color.WHITE, 14f)
        bDel.setOnClickListener { prefs.edit().remove("save_game").apply(); toast("ذخیره آفلاین حذف شد"); showSettings() }
        content.addView(bDel, matchWrap().apply { topMargin = dp(8) })
    }
    val about = colLayout(); about.background = panelBg(); about.setPadding(dp(14), dp(10), dp(14), dp(12))
    about.addView(mkText("آسا حکم · ASA HOKM", 16f, Palette.GOLD, bold = true, gravity = Gravity.START))
    about.addView(mkText("نسخه ۱.۰.۰ · The Royal Art of Hokm", 13f, Palette.TEXT_SUB, gravity = Gravity.START))
    content.addView(about, matchWrap().apply { topMargin = dp(10) })

    addDeveloperSection(content)
}

// ============================================================ profile
fun MainActivity.showProfile() {
    currentScreen = "profile"
    val content = scaffold(tab = null, title = "پروفایل من")
    val head = colLayout(); head.gravity = Gravity.CENTER_HORIZONTAL
    head.background = goldPanelBg(); head.setPadding(dp(16), dp(16), dp(16), dp(14))
    head.addView(avatarView(avatarEmoji, 80, Palette.TURQ_DARK, 36f))
    head.addView(mkText(playerDisplayName(), 22f, Palette.GOLD, bold = true).apply { setPadding(0, dp(8), 0, 0) })
    head.addView(mkText("${leagueOf(rating)} · سطح ${faNum(levelOf(rating))} · ${faGrouped(rating)} امتیاز", 13.5f, Palette.IVORY))
    val pct = rating % 100
    val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
    bar.max = 100; bar.progress = pct
    try { bar.progressTintList = android.content.res.ColorStateList.valueOf(Palette.GOLD) } catch (e: Exception) { }
    val barLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)); barLp.setMargins(dp(16), dp(10), dp(16), 0)
    bar.layoutParams = barLp
    head.addView(bar)
    head.addView(mkText("پیشرفت سطح: ${faNum(pct)}٪ — تا سطح بعد ${faNum(100 - pct)} امتیاز", 12f, Palette.TEXT_SUB).apply { setPadding(0, dp(6), 0, 0) })
    content.addView(head, matchWrap())

    val editRow = rowLayout()
    val bEdit = ctaButton("✏️ ویرایش نام نمایشی", "blue", Color.WHITE, 13.5f); bEdit.elevation = 0f
    bEdit.setOnClickListener { editNameDialog(); }
    val bShare = ctaButton("📤 اشتراک‌گذاری پروفایل", "gold", Palette.GOLD_TEXT_DARK, 13.5f); bShare.elevation = 0f
    bShare.setOnClickListener {
        try {
            val txt = "من در آسا حکم (${leagueOf(rating)} · سطح ${faNum(levelOf(rating))}) بازی می‌کنم! رکورد: ${faNum(matchesWon)} برد از ${faNum(matchesPlayed)} مسابقه. بیا حکم بازی کنیم! 🏆"
            val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, txt) }
            startActivity(Intent.createChooser(intent, "اشتراک پروفایل"))
        } catch (e: Exception) { toast("اشتراک‌گذاری در دسترس نیست") }
    }
    for (b in listOf(bEdit, bShare)) {
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        b.layoutParams = lp; editRow.addView(b)
    }
    content.addView(editRow, matchWrap().apply { topMargin = dp(8) })

    content.addView(sectionTitle("آمار بازی 📊"))
    fun statBox(value: String, label: String): LinearLayout {
        val box = colLayout(); box.gravity = Gravity.CENTER_HORIZONTAL
        box.background = panelBg(); box.setPadding(dp(8), dp(10), dp(8), dp(10))
        box.addView(mkText(value, 19f, Palette.GOLD, bold = true))
        box.addView(mkText(label, 11.5f, Palette.TEXT_SUB))
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), dp(4), dp(4), dp(4))
        box.layoutParams = lp
        return box
    }
    val winRate = if (matchesPlayed > 0) (matchesWon * 100) / matchesPlayed else 0
    val r1 = rowLayout()
    r1.addView(statBox(faNum(handsPlayed), "دست بازی‌شده"))
    r1.addView(statBox(faNum(handsWon), "برد دست"))
    r1.addView(statBox(faNum(kutes), "کوت 🔥"))
    content.addView(r1, matchWrap())
    val r2 = rowLayout()
    r2.addView(statBox(faNum(matchesPlayed), "مسابقه"))
    r2.addView(statBox(faNum(matchesWon), "برد مسابقه"))
    r2.addView(statBox("${faNum(winRate)}٪", "نرخ برد"))
    content.addView(r2, matchWrap())

    content.addView(sectionTitle("دستاوردها و نشان‌ها 🏅"))
    val achs = listOf(
        Triple(matchesWon >= 1, "🏆", "اولین قهرمانی مسابقه"),
        Triple(kutes >= 1, "🔥", "کوت‌ساز آسا"),
        Triple(handsPlayed >= 100, "📜", "صاحب صد دست"),
        Triple(handsWon >= 10, "🎴", "یار وفادار (۱۰ برد دست)"),
        Triple(rating >= 2000, "👑", "استاد حکم (۲۰۰۰ امتیاز)"),
        Triple(registeredTournaments.isNotEmpty(), "🎖️", "تورنمنت‌رو"),
        Triple(coins >= 500, "🪙", "گنجینه‌دار (۵۰۰ سکه)"),
        Triple(online.token != null, "🌐", "بازیکن آنلاین"),
    )
    val achBox = colLayout()
    for ((unlocked, icon, label) in achs) {
        val row = rowLayout(Gravity.CENTER_VERTICAL)
        val box = colLayout(); box.gravity = Gravity.CENTER_HORIZONTAL
        box.background = roundedBg(if (unlocked) Color.parseColor("#2A2110") else Palette.PANEL, if (unlocked) Palette.GOLD else Palette.PANEL_LINE, 1, 12, this)
        box.setPadding(dp(10), dp(10), dp(10), dp(10))
        box.addView(mkText(icon, 24f, Palette.IVORY))
        box.addView(mkText(label, 11.5f, if (unlocked) Palette.GOLD else Palette.TEXT_SUB, bold = unlocked))
        box.alpha = if (unlocked) 1f else 0.55f
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), dp(4), dp(4), dp(4))
        box.layoutParams = lp
        row.addView(box)
        achBox.addView(row)
        // second column trick: put pairs on same row by grouping
    }
    // rebuild as 2-col grid for compactness
    achBox.removeAllViews()
    var i = 0
    while (i < achs.size) {
        val row = rowLayout()
        for (j in 0..1) {
            if (i + j >= achs.size) {
                val spacer = View(this); val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), dp(4), dp(4), dp(4)); spacer.layoutParams = lp
                row.addView(spacer); continue
            }
            val (unlocked, icon, label) = achs[i + j]
            val box = colLayout(); box.gravity = Gravity.CENTER_HORIZONTAL
            box.background = roundedBg(if (unlocked) Color.parseColor("#2A2110") else Palette.PANEL, if (unlocked) Palette.GOLD else Palette.PANEL_LINE, 1, 12, this)
            box.setPadding(dp(10), dp(10), dp(10), dp(10))
            box.addView(mkText(icon, 24f, Palette.IVORY))
            box.addView(mkText(label, 11.5f, if (unlocked) Palette.GOLD else Palette.TEXT_SUB, bold = unlocked))
            box.alpha = if (unlocked) 1f else 0.55f
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), dp(4), dp(4), dp(4))
            box.layoutParams = lp
            row.addView(box)
        }
        achBox.addView(row)
        i += 2
    }
    content.addView(achBox, matchWrap())

    val wallet = rowLayout()
    wallet.addView(valuePill("🪙", faGrouped(coins), Palette.GOLD))
    wallet.addView(valuePill("💎", faGrouped(gems), Palette.TURQ).apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp })
    content.addView(wallet.apply { setPadding(0, dp(12), 0, 0) }, matchWrap())
}

fun MainActivity.editNameDialog() {
    val et = mkEdit("نام نمایشی", playerDisplayName()) { }
    val box = colLayout(); box.setPadding(dp(18), dp(8), dp(18), dp(4)); box.addView(et, matchWrap())
    AlertDialog.Builder(this)
        .setTitle("✏️ نام نمایشی")
        .setView(box)
        .setPositiveButton("ذخیره") { d, _ ->
            val name = et.text.toString().trim()
            if (name.isNotBlank()) {
                displayNamePref = name.take(40); savePrefs()
                if (online.token != null) {
                    online.request("PATCH", serverUrlText.trim(), "/api/v1/profile", JSONObject().put("displayName", displayNamePref)) { code, _ ->
                        runOnUiThread { if (code in 200..299) toast("نام شما در سرور به‌روز شد ✔") }
                    }
                }
                toast("نام نمایشی ذخیره شد ✔")
                showProfile()
            }
            d.dismiss()
        }
        .setNegativeButton("انصراف") { d, _ -> d.dismiss() }
        .show()
}

fun MainActivity.showReportDialog(targetUserId: String? = null) {
    val et = mkEdit("مشکل یا تخلف را شرح دهید…", "") { }
    et.maxLines = 4
    val box = colLayout(); box.setPadding(dp(18), dp(8), dp(18), dp(4)); box.addView(et, matchWrap())
    AlertDialog.Builder(this)
        .setTitle("🚩 گزارش به پشتیبانی ZSA Studio")
        .setView(box)
        .setPositiveButton("ارسال گزارش") { d, _ ->
            val text = et.text.toString().trim()
            if (text.isBlank()) { toast("متن گزارش را بنویسید"); d.dismiss(); return@setPositiveButton }
            if (online.token != null) {
                val body = JSONObject().put("reason", text)
                if (targetUserId != null) body.put("targetUserId", targetUserId)
                online.request("POST", serverUrlText.trim(), "/api/v1/reports", body) { code, _ ->
                    runOnUiThread { toast(if (code in 200..299) "گزارش شما ثبت شد؛ ممنون از همراهی 🙏" else "ارسال گزارش ناموفق (${faNum(code)})") }
                }
            } else {
                toast("برای ارسال گزارش ابتدا وارد حساب شوید")
            }
            d.dismiss()
        }
        .setNegativeButton("انصراف") { d, _ -> d.dismiss() }
        .show()
}

// ============================================================ result screen
fun MainActivity.showResultScreen(won: Boolean, scores: List<Int>, myTeam: Int, isOnlineMode: Boolean) {
    currentScreen = "result"
    cancelTimer()
    val root = colLayout()
    root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
    root.gravity = Gravity.CENTER_HORIZONTAL
    root.setPadding(dp(24), dp(28), dp(24), dp(24))

    val heroId = drawableId(if (won) "hero_splash" else "hero_splash")
    if (heroId != 0) {
        val iv = ImageView(this)
        iv.setImageResource(heroId)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        val lp = LinearLayout.LayoutParams(dp(150), dp(110)); lp.bottomMargin = dp(6)
        iv.layoutParams = lp
        root.addView(iv)
    }
    root.addView(mkText(if (won) "🏆" else "🏁", 56f, Palette.GOLD))
    root.addView(mkText(if (won) "قهرمان مسابقه! 🎉" else "مسابقه تمام شد", 29f, Palette.GOLD, bold = true))
    root.addView(mkText(if (won) "شما و یار بردید!" else "حریفان برنده شدند؛ موفق باشید!", 16f, Palette.IVORY).apply { setPadding(0, dp(4), 0, dp(14)) })

    val scoreRow = rowLayout()
    fun plate(label: String, value: Int, gold: Boolean): LinearLayout {
        val box = colLayout(); box.gravity = Gravity.CENTER_HORIZONTAL
        box.background = if (gold) goldPanelBg() else panelBg()
        box.setPadding(dp(14), dp(12), dp(14), dp(12))
        box.addView(mkText(label, 13f, Palette.TEXT_SUB))
        box.addView(mkText(faNum(value), 34f, if (gold) Palette.GOLD_LIGHT else Palette.IVORY, bold = true))
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(5), 0, dp(5), 0)
        box.layoutParams = lp
        return box
    }
    val myScore = scores.getOrElse(myTeam) { 0 }
    val oppScore = scores.getOrElse(1 - myTeam) { 0 }
    scoreRow.addView(plate("شما و یار 🤝", myScore, won))
    scoreRow.addView(plate("حریفان 🃏", oppScore, !won))
    root.addView(scoreRow, matchWrap())

    val rewardText = if (won) "+${faNum(lastMatchReward)} سکه آسا 🪙 · +۲ الماس 💎" else "+${faNum(lastMatchReward)} سکه آسا 🪙"
    val rew = colLayout(); rew.gravity = Gravity.CENTER_HORIZONTAL
    rew.background = panelBg(); rew.setPadding(dp(14), dp(10), dp(14), dp(10))
    rew.addView(mkText("پاداش شما", 12.5f, Palette.TEXT_SUB))
    rew.addView(mkText(rewardText, 18f, Palette.TURQ, bold = true))
    rew.addView(mkText("امتیاز شما: ${faGrouped(rating)} (${leagueOf(rating)})", 13.5f, Palette.IVORY))
    root.addView(rew, matchWrap().apply { topMargin = dp(12) })

    val stats = mkText("دست‌های بازی‌شده: ${faNum(handsPlayed)} · برد دست: ${faNum(handsWon)} · برد مسابقه: ${faNum(matchesWon)}", 13f, Palette.TEXT_SUB).apply { setPadding(0, dp(12), 0, dp(6)) }
    root.addView(stats)

    val again = ctaButton("🔁 بازی دوباره", "gold", Palette.GOLD_TEXT_DARK, 19f)
    again.setPadding(dp(16), dp(14), dp(16), dp(14))
    again.setOnClickListener {
        sfx("click")
        if (isOnlineMode) {
            onlineDialogForMatch = false; onlineDialogForHand = -1
            onlineStartMatch()
        } else startOfflineNew()
    }
    root.addView(again, matchWrap())
    val menu = ctaButton("🏠 منوی اصلی", "navy", Palette.GOLD, 16f)
    menu.setOnClickListener {
        sfx("click")
        if (isOnlineMode) leaveOnlineToMenu() else quitToMenu()
    }
    root.addView(menu, matchWrap().apply { topMargin = dp(10) })
    setContentView(root)
    sfx(if (won) "win" else "lose")
    if (won) handler.postDelayed({ sfx("trick_win") }, 450)
}

// ============================================================ in-game chat dialog
fun MainActivity.showInGameChat() {
    val logTv = mkText(if (chatLog.isBlank()) "هنوز پیامی در اتاق نیست." else chatLog.toString().trim(), 14f, Palette.IVORY, gravity = Gravity.START)
    logTv.setPadding(dp(16), dp(8), dp(16), dp(8))
    val et = mkEdit("پیام به اتاق…", "") { }
    chatInputEt = et
    val inputRow = rowLayout()
    inputRow.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val send = ctaButton("ارسال", "green", Color.WHITE, 14f); send.elevation = 0f
    send.setOnClickListener {
        onlineSendChat()
        logTv.text = if (chatLog.isBlank()) "هنوز پیامی در اتاق نیست." else chatLog.toString().trim()
    }
    inputRow.addView(send.apply { val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(8), 0, 0, 0); layoutParams = lp })
    val box = colLayout(); box.setPadding(dp(14), dp(6), dp(14), dp(10))
    val sv = ScrollView(this); sv.addView(logTv)
    box.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)))
    box.addView(inputRow, matchWrap().apply { topMargin = dp(8) })
    chatLogTv = logTv
    AlertDialog.Builder(this)
        .setTitle("💬 گفت‌وگوی اتاق")
        .setView(box)
        .setPositiveButton("بستن") { d, _ -> d.dismiss() }
        .show()
}
