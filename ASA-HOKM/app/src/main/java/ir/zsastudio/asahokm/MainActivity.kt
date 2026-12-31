package ir.zsastudio.asahokm

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import ir.zsastudio.asahokm.engine.*
import org.json.JSONObject
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * ASA HOKM — Android app (native Kotlin UI, Persian RTL, Royal Persian design system).
 * Offline: full game vs AI on-device (engine/, 5 levels), save/resume, missions, shop cosmetics.
 * Online: REST + Socket.IO to the ASA HOKM server (OnlineClient); server is authoritative.
 * All screens (splash, auth, lobby, matchmaking, room, table, result, leagues, shop,
 * friends, groups, profile, leaderboard, settings) are real interactive views — see Screens.kt.
 */
class MainActivity : Activity() {
    // ---------- persisted settings & stats (SharedPreferences) ----------
    lateinit var prefs: SharedPreferences
    var aiLevel = 2
    var speedMs = 550
    var targetScore = 7
    var soundOn = true
    var musicOn = true
    var musicVol = 60
    var sfxVol = 80
    var timerOn = true
    var quality = "high"                 // high | low
    var cardBackKey = "royal"            // royal | burgundy | teal | purple | emerald
    var tableThemeKey = "navy"           // navy(green felt) | burgundy | teal
    var avatarEmoji = "🦁"
    var ownedBacks = mutableSetOf("royal")
    var ownedTables = mutableSetOf("navy")
    var coins = 100
    var gems = 12
    var rating = 1500
    var handsPlayed = 0
    var handsWon = 0
    var matchesPlayed = 0
    var matchesWon = 0
    var kutes = 0
    var claimedMissions = mutableSetOf<String>()
    var registeredTournaments = mutableSetOf<String>()
    var displayNamePref = ""
    var lastFreePackDate = ""
    // online inputs kept across screen rebuilds
    var serverUrlText = "https://api.zsastudio.ir"
    var usernameText = ""
    var passwordText = ""
    var displayNameText = ""
    var roomCodeText = ""
    var onlineFillAi = true

    val handler = Handler(Looper.getMainLooper())
    var soundPool: SoundPool? = null
    val soundIds = mutableMapOf<String, Int>()
    var mediaPlayer: MediaPlayer? = null

    enum class Mode { MENU, OFFLINE, ONLINE }
    var mode = Mode.MENU

    // ---------- offline game ----------
    var game: HokmGame? = null
    var driveToken = 0
    var highlightTrick: CompletedTrick? = null
    var countedResultKey = ""
    var timerRunnable: Runnable? = null
    var timerKey = ""
    var lastMatchReward = 0

    // ---------- online game ----------
    val online = OnlineClient()
    var mySeat = -1
    var myUserId = ""
    var onlineRoomCode = ""
    var onlineHostId = ""
    var onlineSeatNames = mutableListOf("شما", "حریف چپ", "یار شما", "حریف راست")
    var onlineSnap: TableSnapshot? = null
    var onlinePrevTrickCount = 0
    var onlineHighlightPlays: List<Play>? = null
    var onlineHighlightWinner = -1
    var onlineDialogForHand = -1
    var onlineDialogForMatch = false
    val chatLog = StringBuilder()
    var quickPolls = 0
    var mmActive = false
    var roomRefreshHook: (() -> Unit)? = null

    // ---------- navigation ----------
    var currentScreen = "splash"

    // ---------- game view refs ----------
    lateinit var scoreMineTv: TextView
    lateinit var scoreTheirsTv: TextView
    lateinit var handLabelTv: TextView
    lateinit var tricksLabelTv: TextView
    lateinit var timerBar: ProgressBar
    lateinit var trumpBadgeTv: TextView
    lateinit var tableFrame: FrameLayout
    lateinit var tableMessageTv: TextView
    lateinit var trumpPicker: LinearLayout
    lateinit var handContainer: FrameLayout
    lateinit var bubbleTv: TextView
    lateinit var gameRoot: LinearLayout

    class SeatViews(
        val avatar: TextView, val name: TextView, val info: TextView, val backs: LinearLayout
    )
    val seatViews = mutableListOf<SeatViews>()
    val slotImages = arrayOfNulls<ImageView>(4)
    val slotFrames = arrayOfNulls<FrameLayout>(4)
    val slotWasVisible = BooleanArray(4)
    var handClickHandler: (String) -> Unit = {}
    var trumpPickHandler: (Char) -> Unit = {}

    data class TableSnapshot(
        var phase: String = "waiting",
        var scores: List<Int> = listOf(0, 0),
        var tricksWon: List<Int> = listOf(0, 0),
        var handNumber: Int = 1,
        var trumpSuit: Char? = null,
        var hakemIndex: Int = -1,
        var currentPlayer: Int? = null,
        var playerNames: List<String> = listOf("شما", "حریف چپ", "یار شما", "حریف راست"),
        var handCounts: List<Int> = listOf(0, 0, 0, 0),
        var ownHand: List<String> = emptyList(),
        var mySeat: Int = 0,
        var playsBySeat: Map<Int, String> = emptyMap(),
        var highlightPlays: List<Play>? = null,
        var highlightWinner: Int = -1,
        var legalCards: Set<String> = emptySet(),
        var interactive: Boolean = false,
        var trumpPickInteractive: Boolean = false,
        var lastResult: HandResult? = null,
        var winnerTeam: Int? = null,
        var matchScores: List<Int> = listOf(0, 0),
        var extraInfo: String = "",
    )

    // ============================================================ lifecycle
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        prefs = getSharedPreferences("asa_hokm", MODE_PRIVATE)
        loadPrefs()
        initSounds()
        initMusic()
        online.token = prefs.getString("online_token", null)
        online.refreshToken = prefs.getString("online_refresh_token", null)
        myUserId = prefs.getString("online_user_id", "") ?: ""
        serverUrlText = prefs.getString("server_url", serverUrlText) ?: serverUrlText
        online.onEvent = { ev, data -> runOnUiThread { handleOnlineEvent(ev, data) } }
        online.onTokenRefreshed = { newToken, newRefresh ->
            prefs.edit().putString("online_token", newToken).putString("online_refresh_token", newRefresh ?: "").apply()
        }
        showSplash()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        online.disconnect()
        soundPool?.release()
        try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (e: Exception) { }
        mediaPlayer = null
    }

    @Suppress("DEPRECATION", "OVERRIDING_DEPRECATED_MEMBER")
    override fun onBackPressed() {
        when {
            mode == Mode.OFFLINE -> { persistOffline(); quitToMenu() }
            mode == Mode.ONLINE -> leaveOnlineToMenu()
            mmActive -> { mmActive = false; showHome() }
            currentScreen == "home" || currentScreen == "splash" -> super.onBackPressed()
            else -> showHome()
        }
    }

    // ============================================================ prefs
    fun loadPrefs() {
        aiLevel = prefs.getInt("aiLevel", 2)
        speedMs = prefs.getInt("speedMs", 550)
        targetScore = prefs.getInt("targetScore", 7)
        soundOn = prefs.getBoolean("sound", true)
        musicOn = prefs.getBoolean("musicOn", true)
        musicVol = prefs.getInt("musicVol", 60)
        sfxVol = prefs.getInt("sfxVol", 80)
        timerOn = prefs.getBoolean("timer", true)
        quality = prefs.getString("quality", "high") ?: "high"
        cardBackKey = prefs.getString("cardBack", "royal") ?: "royal"
        tableThemeKey = prefs.getString("tableTheme", "navy") ?: "navy"
        avatarEmoji = prefs.getString("avatarEmoji", "🦁") ?: "🦁"
        ownedBacks = (prefs.getString("ownedBacks", "royal") ?: "royal").split(",").filter { it.isNotBlank() }.toMutableSet()
        ownedTables = (prefs.getString("ownedTables", "navy") ?: "navy").split(",").filter { it.isNotBlank() }.toMutableSet()
        coins = prefs.getInt("coins", 100)
        gems = prefs.getInt("gems", 12)
        rating = prefs.getInt("rating", 1500)
        handsPlayed = prefs.getInt("handsPlayed", 0)
        handsWon = prefs.getInt("handsWon", 0)
        matchesPlayed = prefs.getInt("matchesPlayed", 0)
        matchesWon = prefs.getInt("matchesWon", 0)
        kutes = prefs.getInt("kutes", 0)
        claimedMissions = (prefs.getString("claimedMissions", "") ?: "").split(",").filter { it.isNotBlank() }.toMutableSet()
        registeredTournaments = (prefs.getString("registeredTournaments", "") ?: "").split(",").filter { it.isNotBlank() }.toMutableSet()
        displayNamePref = prefs.getString("display_name", "") ?: ""
        lastFreePackDate = prefs.getString("free_pack_date", "") ?: ""
        tutorialDone = prefs.getBoolean("tutorial_done", false)
    }

    fun savePrefs() {
        prefs.edit()
            .putInt("aiLevel", aiLevel).putInt("speedMs", speedMs).putInt("targetScore", targetScore)
            .putBoolean("sound", soundOn).putBoolean("musicOn", musicOn)
            .putInt("musicVol", musicVol).putInt("sfxVol", sfxVol)
            .putBoolean("timer", timerOn).putString("quality", quality)
            .putString("cardBack", cardBackKey).putString("tableTheme", tableThemeKey)
            .putString("avatarEmoji", avatarEmoji)
            .putString("ownedBacks", ownedBacks.joinToString(","))
            .putString("ownedTables", ownedTables.joinToString(","))
            .putInt("coins", coins).putInt("gems", gems).putInt("rating", rating)
            .putInt("handsPlayed", handsPlayed).putInt("handsWon", handsWon)
            .putInt("matchesPlayed", matchesPlayed).putInt("matchesWon", matchesWon).putInt("kutes", kutes)
            .putString("claimedMissions", claimedMissions.joinToString(","))
            .putString("registeredTournaments", registeredTournaments.joinToString(","))
            .putString("display_name", displayNamePref)
            .putString("free_pack_date", lastFreePackDate)
            .apply()
    }

    fun persistOffline() {
        val g = game ?: return
        // Tutorial hands are teaching aids, not savable progress.
        if (tutorialMode) { prefs.edit().remove("save_game").apply(); return }
        if (g.state.phase != "match_complete") prefs.edit().putString("save_game", g.serialize()).apply()
        else prefs.edit().remove("save_game").apply()
    }

    fun hasSave(): Boolean = prefs.getString("save_game", null) != null

    fun playerDisplayName(): String =
        displayNamePref.ifBlank { usernameText }.ifBlank { if (online.token != null) "بازیکن آسا" else "مهمان آسا" }

    // ============================================================ sound & music
    fun initSounds() {
        try {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            soundPool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build()
            for (name in listOf("click", "deal", "play", "win", "lose", "trick_win")) {
                val id = resources.getIdentifier(name, "raw", packageName)
                if (id != 0) soundIds[name] = soundPool!!.load(this, id, 1)
            }
        } catch (e: Exception) { soundPool = null }
    }

    fun sfx(name: String) {
        if (!soundOn) return
        try {
            val v = (sfxVol / 100f).coerceIn(0f, 1f) * 0.9f
            soundIds[name]?.let { soundPool?.play(it, v, v, 1, 0, 1f) }
        } catch (e: Exception) { }
    }

    fun initMusic() {
        try {
            val id = resources.getIdentifier("music", "raw", packageName)
            if (id != 0) {
                mediaPlayer = MediaPlayer.create(this, id)
                mediaPlayer?.isLooping = true
                applyMusicVolume()
            }
        } catch (e: Exception) { mediaPlayer = null }
    }

    fun applyMusicVolume() {
        try { val v = (musicVol / 100f).coerceIn(0f, 1f) * 0.55f; mediaPlayer?.setVolume(v, v) } catch (e: Exception) { }
    }

    fun startMusicIfEnabled() {
        try {
            if (musicOn) { applyMusicVolume(); if (mediaPlayer?.isPlaying != true) mediaPlayer?.start() }
            else if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
        } catch (e: Exception) { }
    }

    fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    // ============================================================ progression helpers
    fun leagueOf(r: Int): String {
        val leagues = listOf(2850 to "جاودانه", 2600 to "اسطوره", 2400 to "رویال", 2200 to "گرانداستاد", 2000 to "استاد", 1800 to "الماس", 1600 to "پلاتینیوم", 1400 to "طلا", 1200 to "نقره", 0 to "برنز")
        return leagues.first { r >= it.first }.second
    }

    /** League ladder: (minRating, faName, enName, rewardText) ascending. */
    fun leagueLadder(): List<Triple<Int, String, String>> = listOf(
        Triple(0, "برنز", "Bronze"),
        Triple(1200, "نقره", "Silver"),
        Triple(1400, "طلا", "Gold"),
        Triple(1600, "پلاتینیوم", "Platinum"),
        Triple(1800, "الماس", "Diamond"),
        Triple(2000, "استاد", "Master"),
        Triple(2200, "گرانداستاد", "Grandmaster"),
        Triple(2400, "رویال", "Royal"),
        Triple(2600, "اسطوره", "Legend"),
        Triple(2850, "جاودانه", "Immortal"),
    )

    fun levelOf(r: Int): Int = max(1, r / 100)

    data class Mission(val id: String, val title: String, val reward: Int, val progress: () -> Int, val goal: Int)
    fun missions(): List<Mission> = listOf(
        Mission("hand1", "انجام یک دست کامل", 20, { handsPlayed }, 1),
        Mission("win1", "بردن یک دست با یار", 50, { handsWon }, 1),
        Mission("win3", "بردن ۳ دست", 120, { handsWon }, 3),
        Mission("match1", "بردن یک مسابقه کامل", 200, { matchesWon }, 1),
        Mission("kut1", "کوت کردن حریف (۷–۰)", 150, { kutes }, 1),
    )

    fun watchEdit(et: EditText, setter: (String) -> Unit) {
        et.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { setter(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    fun mkEdit(hint: String, initial: String, password: Boolean = false, ltr: Boolean = false, onChange: (String) -> Unit): EditText {
        val et = EditText(this)
        et.hint = hint
        et.setText(initial)
        et.textSize = 15f
        et.typeface = Fonts.medium(this)
        et.setTextColor(Palette.IVORY)
        et.setHintTextColor(Color.parseColor("#7E93B8"))
        et.background = roundedBg(Palette.PANEL2, Palette.PANEL_LINE, 1, 12, this)
        et.setPadding(dp(12), dp(10), dp(12), dp(10))
        et.maxLines = 1
        if (password) et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        if (ltr) et.textDirection = View.TEXT_DIRECTION_LTR
        watchEdit(et, onChange)
        return et
    }

    fun chipRow(options: List<Pair<String, Int>>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = rowLayout()
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        for ((label, value) in options) {
            val chip = mkChip(label, value == selected) { savePrefs(); onPick(value) }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            chip.layoutParams = lp
            row.addView(chip)
        }
        return row
    }

    fun matchWrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    // ============================================================ online panel / actions
    var onlineStatusTv: TextView? = null
    var chatInputEt: EditText? = null
    var chatLogTv: TextView? = null

    fun setOnlineStatus(s: String) { onlineStatusTv?.text = s }

    fun onlineAuth(kind: String) {
        val base = serverUrlText.trim()
        if (base.isBlank()) { toast("آدرس سرور را وارد کنید"); return }
        setOnlineStatus("در حال اتصال…")
        if (kind == "guest") {
            online.request("POST", base, "/api/v1/auth/guest", JSONObject()) { code, json -> authResult(code, json) }
            return
        }
        if (usernameText.isBlank() || passwordText.isBlank()) { setOnlineStatus("نام کاربری و رمز را وارد کنید"); return }
        val body = JSONObject().put("username", usernameText.trim()).put("password", passwordText)
        if (kind == "register") body.put("displayName", displayNameText.trim().ifBlank { usernameText.trim() })
        online.request("POST", base, if (kind == "register") "/api/v1/auth/register" else "/api/v1/auth/login", body) { code, json -> authResult(code, json) }
    }

    fun authResult(code: Int, json: JSONObject?) {
        runOnUiThread {
            val token = json?.optString("accessToken") ?: ""
            if (code in 200..299 && token.isNotBlank()) {
                online.token = token
                online.refreshToken = json?.optString("refreshToken") ?: null
                val user = json?.optJSONObject("user")
                myUserId = user?.optString("id") ?: ""
                val dn = user?.optString("displayName") ?: ""
                if (dn.isNotBlank() && !dn.startsWith("guest")) displayNamePref = dn
                prefs.edit()
                    .putString("online_token", token)
                    .putString("online_refresh_token", online.refreshToken ?: "")
                    .putString("online_user_id", myUserId)
                    .putString("server_url", serverUrlText)
                    .apply()
                savePrefs()
                setOnlineStatus("وارد شدید ✔ در حال اتصال به سرور بازی…")
                online.connect(serverUrlText.trim())
                sfx("win")
                if (currentScreen == "auth") showHome()
            } else {
                val msg = json?.optString("message") ?: json?.optString("error") ?: "سرور در دسترس نیست؛ آدرس و اینترنت را بررسی کنید"
                setOnlineStatus("خطا در ورود (${faNum(code)}): $msg")
                toast("ورود ناموفق — پیام وضعیت را ببینید")
            }
        }
    }

    fun ensureOnlineToken(): Boolean {
        return if (online.token.isNullOrBlank()) { toast("ابتدا وارد حساب آنلاین شوید"); showAuth(); false } else true
    }

    fun onlineCreateRoom(cb: (Boolean) -> Unit = {}) {
        if (!ensureOnlineToken()) { cb(false); return }
        val body = JSONObject().put("fillAI", onlineFillAi).put("aiLevel", aiLevel).put("targetScore", targetScore)
        online.request("POST", serverUrlText.trim(), "/api/v1/rooms", body) { code, json ->
            runOnUiThread {
                val room = json?.optJSONObject("room")
                if (code in 200..299 && room != null) {
                    onlineRoomCode = room.optString("code")
                    roomCodeText = onlineRoomCode
                    mySeat = 0
                    onlineSeatNames = parseSeatNames(room)
                    hostIdFromRoom(room)
                    online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
                    sfx("win")
                    cb(true)
                } else { setOnlineStatus("ساخت اتاق ناموفق (${faNum(code)})"); cb(false) }
            }
        }
    }

    fun onlineJoinRoom(codeStr: String, cb: (Boolean) -> Unit = {}) {
        if (!ensureOnlineToken()) { cb(false); return }
        if (codeStr.length != 6) { toast("کد اتاق ۶ حرفی را کامل وارد کنید"); cb(false); return }
        val body = JSONObject().put("code", codeStr)
        online.request("POST", serverUrlText.trim(), "/api/v1/rooms/join", body) { code, json ->
            runOnUiThread {
                val room = json?.optJSONObject("room")
                if (code in 200..299 && room != null) {
                    onlineRoomCode = room.optString("code")
                    mySeat = json.optInt("seat", findMySeat(room))
                    onlineSeatNames = parseSeatNames(room)
                    hostIdFromRoom(room)
                    online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
                    sfx("win")
                    cb(true)
                } else { toast("ورود به اتاق ناموفق (${faNum(code)}): ${json?.optString("message") ?: "اتاقی با این کد نیست یا پر است"}"); cb(false) }
            }
        }
    }

    /** One quick-match attempt. Result: (room?, queued). */
    fun onlineQuickPlayOnce(cb: (JSONObject?, Boolean) -> Unit) {
        if (!ensureOnlineToken()) { cb(null, false); return }
        val body = JSONObject().put("fillAI", true).put("aiLevel", aiLevel).put("targetScore", targetScore)
        online.request("POST", serverUrlText.trim(), "/api/v1/rooms/quick", body) { code, json ->
            runOnUiThread {
                val room = json?.optJSONObject("room")
                if (code in 200..299 && room != null) {
                    onlineRoomCode = room.optString("code")
                    mySeat = json.optInt("seat", findMySeat(room))
                    onlineSeatNames = parseSeatNames(room)
                    hostIdFromRoom(room)
                    online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
                    cb(room, false)
                } else if (json?.optBoolean("queued") == true) {
                    cb(null, true)
                } else {
                    cb(null, false)
                    toast("بازی سریع ناموفق (${faNum(code)}) — سرور آنلاین است؟")
                }
            }
        }
    }

    fun onlineStartMatch(cb: (Boolean) -> Unit = {}) {
        if (!ensureOnlineToken()) { cb(false); return }
        if (onlineRoomCode.isBlank()) { toast("ابتدا اتاق بسازید یا وارد اتاق شوید"); cb(false); return }
        online.request("POST", serverUrlText.trim(), "/api/v1/rooms/${onlineRoomCode}/start", JSONObject()) { code, json ->
            runOnUiThread {
                if (code in 200..299) {
                    enterOnlineGame()
                    cb(true)
                } else {
                    val m = json?.optString("message") ?: json?.optString("error") ?: ""
                    setOnlineStatus("شروع مسابقه ناموفق (${faNum(code)}): $m")
                    cb(false)
                }
            }
        }
    }

    fun onlineSendChat() {
        val text = chatInputEt?.text?.toString()?.trim() ?: ""
        if (text.isEmpty() || onlineRoomCode.isBlank()) return
        online.emit("chat:message", JSONObject().put("code", onlineRoomCode).put("text", text))
        chatInputEt?.setText("")
    }

    fun parseSeatNames(room: JSONObject): MutableList<String> {
        val names = MutableList(4) { "بازیکن ${faNum(it + 1)}" }
        val seats = room.optJSONArray("seats") ?: return names
        for (i in 0 until min(seats.length(), 4)) {
            val s = seats.optJSONObject(i) ?: continue
            names[i] = when {
                s.optBoolean("isAI") -> s.optString("name").ifBlank { "هوش مصنوعی" }
                s.optString("userId").isNotBlank() -> s.optString("name").ifBlank { "بازیکن" }
                else -> "جای خالی"
            }
        }
        hostIdFromRoom(room)
        return names
    }

    fun hostIdFromRoom(room: JSONObject) { onlineHostId = room.optString("hostId") }

    fun findMySeat(room: JSONObject): Int {
        val seats = room.optJSONArray("seats") ?: return 0
        for (i in 0 until seats.length()) {
            if (seats.optJSONObject(i)?.optString("userId") == myUserId) return i
        }
        return 0
    }

    fun enterOnlineGame() {
        mode = Mode.ONLINE
        currentScreen = "game"
        buildGameView()
        setContentView(gameRoot)
        onlineSnap?.let { renderSnapshot(it) }
        online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
    }

    fun leaveOnlineToMenu() {
        val code = onlineRoomCode
        if (code.isNotBlank() && online.token != null) {
            online.request("POST", serverUrlText.trim(), "/api/v1/rooms/$code/leave", JSONObject()) { _, _ -> }
        }
        online.disconnect()
        onlineRoomCode = ""
        onlineSnap = null
        onlineDialogForMatch = false
        onlineDialogForHand = -1
        mode = Mode.MENU
        showHome()
    }

    fun handleOnlineEvent(ev: String, data: JSONObject?) {
        when (ev) {
            "connect" -> {
                setOnlineStatus("متصل به سرور ✔")
                if (onlineRoomCode.isNotBlank()) online.emit("room:join_room", JSONObject().put("code", onlineRoomCode))
            }
            "connect_error", "disconnect", "http_error" -> {
                val msg = data?.optString("message") ?: ""
                // Access JWT may have expired (~2h): refresh once (background
                // thread — never blocking HTTP) and reconnect.
                if (ev == "connect_error" && msg.contains("UNAUTHORIZED", ignoreCase = true) &&
                    online.refreshToken != null) {
                    Thread {
                        try {
                            if (online.refresh(serverUrlText.trim())) {
                                runOnUiThread { online.connect(serverUrlText.trim()) }
                            }
                        } catch (e: Exception) { /* stay disconnected; user sees status text */ }
                    }.start()
                    return
                }
                if (mode == Mode.MENU) setOnlineStatus("اتصال برقرار نشد — سرور آنلاین راه‌اندازی شده؟ $msg")
                if (mode == Mode.ONLINE) toast("اتصال قطع شد؛ در حال حفظ وضعیت مسابقه روی سرور…")
            }
            "room:joined", "room:matched" -> {
                val room = data?.optJSONObject("room") ?: data
                if (room != null) {
                    onlineRoomCode = room.optString("code", onlineRoomCode)
                    if (data?.has("seat") == true) mySeat = data.optInt("seat")
                    if (myUserId.isNotBlank()) { val fs = findMySeat(room); if (fs in 0..3) mySeat = fs }
                    onlineSeatNames = parseSeatNames(room)
                    roomRefreshHook?.invoke()
                    if (ev == "room:matched") {
                        val isHost = myUserId.isNotBlank() && myUserId == onlineHostId
                        if (currentScreen == "matchmaking") {
                            mmActive = false
                            if (isHost) onlineStartMatch()
                            else { toast("میز ${onlineRoomCode} پیدا شد! منتظر شروع میزبان…"); showRoom() }
                        } else if (isHost) onlineStartMatch()
                    }
                }
            }
            "room:player_joined", "room:player_left" -> {
                data?.optJSONObject("room")?.let { onlineSeatNames = parseSeatNames(it); roomRefreshHook?.invoke() }
                if (mode == Mode.ONLINE) onlineSnap?.let { renderSnapshot(it) }
            }
            "game:started" -> {
                if (mode != Mode.ONLINE) { mmActive = false; enterOnlineGame() }
            }
            "game:state" -> {
                if (data == null) return
                val snap = parseOnlineState(data)
                val prevTricks = onlineSnap?.tricksWon?.sum() ?: onlinePrevTrickCount
                onlinePrevTrickCount = snap.tricksWon.sum()
                if (prevTricks > 0 && snap.tricksWon.sum() > prevTricks && snap.highlightPlays != null) {
                    onlineHighlightPlays = snap.highlightPlays
                    onlineHighlightWinner = snap.highlightWinner
                    snap.highlightPlays = onlineHighlightPlays
                    snap.highlightWinner = onlineHighlightWinner
                }
                onlineSnap = snap
                if (mode != Mode.ONLINE) enterOnlineGame() else renderSnapshot(snap)
                if (onlineHighlightPlays != null) {
                    handler.postDelayed({
                        onlineHighlightPlays = null
                        if (mode == Mode.ONLINE) onlineSnap?.let { it.highlightPlays = null; renderSnapshot(it) }
                    }, 850)
                }
            }
            "game:hand_finished" -> checkOnlineEndDialogs()
            "game:finished" -> checkOnlineEndDialogs(forceMatch = true)
            "game:error" -> {
                val msg = data?.optString("message") ?: data?.optString("code") ?: "حرکت نامعتبر"
                toast("⚠️ $msg"); sfx("click")
            }
            "chat:message" -> {
                val name = data?.optString("name") ?: "بازیکن"
                val text = data?.optString("text") ?: ""
                chatLog.append("$name: $text\n")
                chatLogTv?.text = chatLog.toString()
                if (::bubbleTv.isInitialized && mode == Mode.ONLINE && text.isNotBlank()) {
                    bubbleTv.text = "$name: $text"
                    bubbleTv.visibility = View.VISIBLE
                    handler.postDelayed({ if (::bubbleTv.isInitialized) bubbleTv.visibility = View.GONE }, 2600)
                }
            }
            "player:disconnected" -> toast("🔌 یک بازیکن قطع شد؛ وضعیت مسابقه حفظ می‌شود")
            "player:reconnected" -> toast("✔ یک بازیکن برگشت")
            "player:temp_ai" -> toast("🤖 بازیکن غایب موقتاً با هوش مصنوعی بازی می‌کند")
        }
    }

    fun onlineCardClicked(cardId: String) {
        val snap = onlineSnap ?: return
        if (snap.phase == "trump_selection" && snap.hakemIndex == snap.mySeat) {
            trumpPickHandler(suitOf(cardId))
            return
        }
        if (snap.phase != "playing" || snap.currentPlayer != snap.mySeat) return
        if (cardId !in snap.legalCards) {
            val first = snap.playsBySeat.values.firstOrNull()
            toast(if (first != null) "⚠️ باید از خال ${SUIT_BY_ID[suitOf(first)]?.fa} پیروی کنید" else "⚠️ این کارت را نمی‌توانید بازی کنید")
            sfx("click")
            return
        }
        online.emit("game:play_card", JSONObject().put("code", onlineRoomCode).put("cardId", cardId).put("moveId", UUID.randomUUID().toString()))
        sfx("play")
    }

    fun parseOnlineState(data: JSONObject): TableSnapshot {
        val snap = TableSnapshot()
        snap.phase = data.optString("phase", "playing")
        snap.handNumber = data.optInt("handNumber", 1)
        snap.hakemIndex = data.optInt("hakemIndex", -1)
        snap.currentPlayer = if (data.has("currentPlayer") && !data.isNull("currentPlayer")) data.optInt("currentPlayer") else null
        snap.trumpSuit = if (!data.isNull("trumpSuit")) data.optString("trumpSuit").firstOrNull() else null
        val scores = data.optJSONArray("scores")
        if (scores != null && scores.length() >= 2) snap.scores = listOf(scores.optInt(0), scores.optInt(1))
        val counts = data.optJSONArray("handCounts")
        if (counts != null) snap.handCounts = (0 until min(counts.length(), 4)).map { counts.optInt(it) }
        val hands = data.optJSONArray("hands")
        if (hands != null && hands.length() > mySeat.coerceAtLeast(0)) {
            val my = hands.optJSONArray(mySeat.coerceAtLeast(0))
            if (my != null) snap.ownHand = (0 until my.length()).map { my.optString(it) }
        }
        snap.mySeat = mySeat.coerceAtLeast(0)
        snap.playerNames = onlineSeatNames.toList()
        val trick = data.optJSONObject("currentTrick")
        val plays = trick?.optJSONArray("plays")
        val playsMap = mutableMapOf<Int, String>()
        val playList = mutableListOf<Play>()
        if (plays != null) for (i in 0 until plays.length()) {
            val p = plays.optJSONObject(i) ?: continue
            val seat = p.optInt("seat"); val card = p.optString("cardId")
            playsMap[seat] = card; playList.add(Play(seat, card))
        }
        snap.playsBySeat = playsMap
        val tricks = data.optJSONArray("tricks")
        var tw0 = 0; var tw1 = 0
        if (tricks != null) {
            for (i in 0 until tricks.length()) {
                val wt = tricks.optJSONObject(i)?.optInt("winnerTeam", -1) ?: -1
                if (wt == 0) tw0++ else if (wt == 1) tw1++
            }
            val myTeamCount = if (snap.mySeat % 2 == 0) tw0 else tw1
            val oppCount = if (snap.mySeat % 2 == 0) tw1 else tw0
            snap.tricksWon = listOf(myTeamCount, oppCount)
            if (playsMap.isEmpty() && tricks.length() > 0) {
                val last = tricks.optJSONObject(tricks.length() - 1)
                val lp = last?.optJSONArray("plays")
                val hl = mutableListOf<Play>()
                if (lp != null) for (i in 0 until lp.length()) {
                    val p = lp.optJSONObject(i) ?: continue
                    hl.add(Play(p.optInt("seat"), p.optString("cardId")))
                }
                if (hl.size == 4) { snap.highlightPlays = hl; snap.highlightWinner = last?.optInt("winnerSeat", -1) ?: -1 }
            }
        }
        val isMyTurn = snap.phase == "playing" && snap.currentPlayer == snap.mySeat
        snap.interactive = isMyTurn
        snap.trumpPickInteractive = snap.phase == "trump_selection" && snap.hakemIndex == snap.mySeat
        if (isMyTurn) snap.legalCards = legalLocal(snap.ownHand, playsMap.values.firstOrNull()).toSet()
        val myTeam = snap.mySeat % 2
        snap.matchScores = snap.scores
        snap.scores = listOf(snap.scores[myTeam], snap.scores[1 - myTeam])
        snap.winnerTeam = if (!data.isNull("winnerTeam")) data.optInt("winnerTeam") else null
        val lr = data.optJSONObject("lastHandResult")
        if (lr != null) {
            val trArr = lr.optJSONArray("tricks")
            val tr = if (trArr != null && trArr.length() >= 2) listOf(trArr.optInt(0), trArr.optInt(1)) else listOf(0, 0)
            val wt = lr.optInt("winnerTeam", -1)
            snap.lastResult = HandResult(wt, lr.optInt("points", 0), lr.optString("kind", "normal"), tr, lr.optInt("hakemIndex", snap.hakemIndex), snap.trumpSuit)
        }
        snap.extraInfo = if (data.has("commitment") && !data.isNull("commitment")) "commitment" else ""
        return snap
    }

    fun legalLocal(hand: List<String>, firstCard: String?): List<String> {
        if (firstCard == null) return hand
        val led = suitOf(firstCard)
        val follow = hand.filter { suitOf(it) == led }
        return if (follow.isNotEmpty()) follow else hand
    }

    fun checkOnlineEndDialogs(forceMatch: Boolean = false) {
        val snap = onlineSnap ?: return
        if (mode != Mode.ONLINE) return
        if (forceMatch || snap.phase == "match_complete") {
            if (!onlineDialogForMatch) {
                onlineDialogForMatch = true
                val wt = snap.winnerTeam ?: -1
                val won = wt == snap.mySeat % 2
                matchesPlayed++
                if (won) { matchesWon++; coins += 30; gems += 2; rating += 16; lastMatchReward = 30 }
                else { coins += 10; rating -= 12; lastMatchReward = 10 }
                if (rating < 100) rating = 100
                savePrefs()
                showResultScreen(won, snap.matchScores, snap.mySeat % 2, isOnlineMode = true)
            }
        } else if (snap.phase == "hand_complete" && snap.handNumber != onlineDialogForHand) {
            onlineDialogForHand = snap.handNumber
            val r = snap.lastResult
            if (r != null) {
                handsPlayed++
                if (r.winnerTeam == snap.mySeat % 2) handsWon++
                if (r.kind != "normal") kutes++
                savePrefs()
                showHandEndDialog(r, snap.mySeat % 2, isOnlineMode = true)
            }
        }
    }

    // ============================================================ offline game flow
    fun startOfflineNew() {
        driveToken++
        highlightTrick = null
        countedResultKey = ""
        val players = listOf(
            PlayerCfg("you", "شما", isHuman = true),
            PlayerCfg("ai1", "حریف چپ", isAI = true, aiLevel = aiLevel),
            PlayerCfg("ai2", "یار شما", isAI = true, aiLevel = aiLevel),
            PlayerCfg("ai3", "حریف راست", isAI = true, aiLevel = aiLevel),
        )
        game = HokmGame(players, Rules(targetScore = targetScore), "offline-${System.currentTimeMillis()}")
        game!!.startMatch("offline-${System.currentTimeMillis()}-${Random.nextInt(1_000_000)}")
        mode = Mode.OFFLINE
        currentScreen = "game"
        buildGameView()
        setContentView(gameRoot)
        sfx("deal")
        persistOffline()
        renderOffline()
        stepOffline(driveToken)
    }

    fun resumeOffline() {
        val json = prefs.getString("save_game", null) ?: run { toast("بازی ذخیره‌شده‌ای یافت نشد"); return }
        try {
            game = HokmGame.fromJson(json)
            game!!.state.players = game!!.state.players.mapIndexed { i, p -> if (p.isAI) p.copy(aiLevel = aiLevel) else p }.toMutableList()
            driveToken++
            highlightTrick = null
            countedResultKey = "${game!!.state.matchId}-${game!!.state.handNumber}-${game!!.state.phase}-${game!!.state.scores.joinToString()}"
            mode = Mode.OFFLINE
            currentScreen = "game"
            buildGameView()
            setContentView(gameRoot)
            sfx("deal")
            renderOffline()
            stepOffline(driveToken)
            toast("↩ بازی ذخیره‌شده ادامه یافت")
        } catch (e: Exception) {
            toast("⚠️ فایل ذخیره سالم نیست و حذف شد")
            prefs.edit().remove("save_game").apply()
        }
    }

    fun snapshotOffline(): TableSnapshot {
        val g = game!!
        val st = g.state
        val snap = TableSnapshot()
        snap.phase = st.phase
        snap.scores = listOf(st.scores[0], st.scores[1])
        snap.matchScores = snap.scores
        snap.tricksWon = g.tricksWon()
        snap.handNumber = st.handNumber
        snap.trumpSuit = st.trumpSuit
        snap.hakemIndex = st.hakemIndex
        snap.currentPlayer = st.currentPlayer
        snap.playerNames = st.players.map { it.name }
        snap.handCounts = st.hands.map { it.size }
        snap.ownHand = st.hands[0].toList()
        snap.mySeat = 0
        val plays = highlightTrick?.plays ?: st.currentTrick?.plays ?: run {
            if (st.currentTrick == null && st.tricks.isNotEmpty()) st.tricks.last().plays else emptyList()
        }
        snap.playsBySeat = plays.associate { it.seat to it.cardId }
        if (highlightTrick != null) {
            snap.highlightPlays = highlightTrick!!.plays
            snap.highlightWinner = highlightTrick!!.winnerSeat
        } else if (st.currentTrick == null && st.tricks.isNotEmpty() && plays.size == 4) {
            snap.highlightWinner = trickWinnerSeat(plays, st.trumpSuit) ?: -1
        }
        val myTurn = st.phase == "playing" && st.currentPlayer == 0
        snap.interactive = myTurn
        snap.legalCards = if (myTurn) g.legalMoves(0).toSet() else emptySet()
        snap.trumpPickInteractive = st.phase == "trump_selection" && st.hakemIndex == 0
        snap.lastResult = st.lastHandResult
        snap.winnerTeam = st.winnerTeam
        return snap
    }

    fun renderOffline() {
        if (mode != Mode.OFFLINE || game == null) return
        val snap = snapshotOffline()
        renderSnapshot(snap)
        manageTimer(snap)
        val st = game!!.state
        if (st.phase == "hand_complete" || st.phase == "match_complete") {
            val key = "${st.matchId}-${st.handNumber}-${st.phase}-${st.scores.joinToString()}"
            if (key != countedResultKey) {
                countedResultKey = key
                val r = st.lastHandResult
                if (r != null && !tutorialMode) {
                    handsPlayed++; if (r.winnerTeam == 0) handsWon++; if (r.kind != "normal") kutes++
                    if (st.phase == "match_complete") {
                        matchesPlayed++
                        if (st.winnerTeam == 0) { matchesWon++; coins += 30; gems += 2; rating += 16; lastMatchReward = 30 }
                        else { coins += 10; rating -= 12; lastMatchReward = 10 }
                        if (rating < 100) rating = 100
                    }
                    savePrefs()
                }
                handler.postDelayed({
                    if (mode != Mode.OFFLINE) return@postDelayed
                    if (game!!.state.phase == "match_complete") showResultScreen(game!!.state.winnerTeam == 0, game!!.state.scores, 0, isOnlineMode = false)
                    else game!!.state.lastHandResult?.let {
                        if (tutorialMode) showTutorialEnd(it)
                        else showHandEndDialog(it, 0, isOnlineMode = false)
                    }
                }, 500)
            }
        }
    }

    fun stepOffline(token: Int) {
        handler.postDelayed({
            if (token != driveToken || mode != Mode.OFFLINE || game == null) return@postDelayed
            val g = game!!
            val st = g.state
            when (st.phase) {
                "trump_selection" -> {
                    val h = st.hakemIndex
                    if (h != 0) {
                        val suit = AiPlayer.chooseTrump(g.publicStateFor(h), h, aiLevel, Random.Default)
                        if (suit != null) {
                            g.selectTrump(h, suit)
                            sfx("deal")
                            toast("👑 ${st.players[h].name} خال ${SUIT_BY_ID[suit]?.fa} ${SUIT_BY_ID[suit]?.symbol} را حکم کرد")
                            persistOffline(); renderOffline(); stepOffline(token)
                        }
                    } else renderOffline()
                }
                "playing" -> {
                    val seat = st.currentPlayer!!
                    if (seat != 0) {
                        val tricksBefore = st.tricks.size
                        val card = AiPlayer.chooseCard(g.publicStateFor(seat), seat, aiLevel, Random.Default)
                        if (card != null) {
                            g.playCard(seat, card)
                            sfx("play"); persistOffline()
                            if (st.tricks.size > tricksBefore) {
                                highlightTrick = st.tricks.last()
                                renderOffline()
                                sfx(if (highlightTrick!!.winnerTeam == 0) "trick_win" else "click")
                                if (tutorialMode) tutorialExplainTrick(highlightTrick!!)
                                handler.postDelayed({
                                    if (token != driveToken || mode != Mode.OFFLINE) return@postDelayed
                                    highlightTrick = null; renderOffline(); stepOffline(token)
                                }, 850)
                            } else { renderOffline(); stepOffline(token) }
                        }
                    } else renderOffline()
                }
                else -> renderOffline()
            }
        }, speedMs.toLong())
    }

    fun humanPlayOffline(cardId: String) {
        if (mode != Mode.OFFLINE || game == null) return
        val g = game!!
        val st = g.state
        try {
            if (tutorialGate(cardId)) return
            if (st.phase == "trump_selection") {
                if (st.hakemIndex != 0) return
                val suit = suitOf(cardId)
                g.selectTrump(0, suit)
                sfx("deal"); persistOffline()
                toast("👑 خال ${SUIT_BY_ID[suit]?.fa} حکم شد")
                renderOffline(); stepOffline(driveToken)
                return
            }
            if (st.phase != "playing" || st.currentPlayer != 0) return
            val tricksBefore = st.tricks.size
            g.playCard(0, cardId)
            sfx("play"); persistOffline()
            if (st.tricks.size > tricksBefore) {
                highlightTrick = st.tricks.last()
                renderOffline()
                sfx(if (highlightTrick!!.winnerTeam == 0) "trick_win" else "click")
                if (tutorialMode) tutorialExplainTrick(highlightTrick!!)
                val token = driveToken
                handler.postDelayed({
                    if (token != driveToken || mode != Mode.OFFLINE) return@postDelayed
                    highlightTrick = null; renderOffline(); stepOffline(token)
                }, 850)
            } else {
                renderOffline(); stepOffline(driveToken)
            }
        } catch (e: HokmException) {
            toast("⚠️ ${e.message}"); sfx("click")
        }
    }

    fun manageTimer(snap: TableSnapshot) {
        val myTurn = mode == Mode.OFFLINE && snap.phase == "playing" && snap.currentPlayer == 0 && highlightTrick == null
        if (!myTurn || !timerOn) { cancelTimer(); if (::timerBar.isInitialized) timerBar.visibility = View.GONE; return }
        timerBar.visibility = View.VISIBLE
        val key = "t${snap.tricksWon.sum()}-${snap.playsBySeat.size}-${snap.ownHand.size}"
        if (key == timerKey) return
        timerKey = key
        cancelTimer()
        var leftMs = 30_000L
        timerBar.max = 1000
        timerBar.progress = 1000
        val r = object : Runnable {
            override fun run() {
                if (mode != Mode.OFFLINE || game == null || game!!.state.currentPlayer != 0 || game!!.state.phase != "playing") { cancelTimer(); return }
                leftMs -= 250
                timerBar.progress = max(0, (leftMs * 1000 / 30_000).toInt())
                if (leftMs <= 0) {
                    cancelTimer()
                    val legal = game!!.legalMoves(0)
                    if (legal.isNotEmpty()) { toast("⏰ زمان تمام شد — کارت خودکار بازی شد"); humanPlayOffline(legal[0]) }
                    return
                }
                handler.postDelayed(this, 250)
            }
        }
        timerRunnable = r
        handler.postDelayed(r, 250)
    }

    fun cancelTimer() {
        timerRunnable?.let { handler.removeCallbacks(it) }
        timerRunnable = null
        timerKey = ""
    }

    fun quitToMenu() {
        driveToken++
        tutorialMode = false
        cancelTimer()
        if (mode == Mode.OFFLINE) persistOffline()
        game = null
        mode = Mode.MENU
        showHome()
    }

    fun displayMenu() { mode = Mode.MENU; cancelTimer(); showHome() }

    // ============================================================ game view construction
    fun tableReady(): Boolean = ::tableFrame.isInitialized

    fun tableBgDrawable(): GradientDrawable {
        val (top, bottom) = when (tableThemeKey) {
            "burgundy" -> Palette.TABLE_BURGUNDY_TOP to Palette.TABLE_BURGUNDY_BOTTOM
            "teal" -> Palette.TABLE_TEAL_TOP to Palette.TABLE_TEAL_BOTTOM
            else -> Palette.TABLE_GREEN_TOP to Palette.TABLE_GREEN_BOTTOM
        }
        val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        d.cornerRadius = dp(26).toFloat()
        d.setStroke(dp(3), Palette.GOLD)
        return d
    }

    fun buildSeatViewsOnce(parent: FrameLayout) {
        seatViews.clear()
        repeat(4) { seatViews.add(SeatViews(TextView(this), TextView(this), TextView(this), LinearLayout(this))) }
        for (seat in 1..3) {
            val sv = seatViews[seat]
            val box = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            when (seat) {
                1 -> { box.gravity = Gravity.CENTER_VERTICAL or Gravity.START; box.setMargins(dp(6), 0, 0, 0) }
                2 -> { box.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; box.setMargins(0, dp(8), 0, 0) }
                else -> { box.gravity = Gravity.CENTER_VERTICAL or Gravity.END; box.setMargins(0, 0, dp(6), 0) }
            }
            val container = colLayout(); container.gravity = Gravity.CENTER_HORIZONTAL
            container.background = roundedBg(Color.parseColor("#B310182B"), Palette.GOLD_DEEP, 1, 14, this)
            container.setPadding(dp(8), dp(6), dp(8), dp(6))
            sv.avatar.layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            sv.avatar.background = ovalBg(Palette.PANEL2, Palette.GOLD, this)
            sv.avatar.gravity = Gravity.CENTER
            sv.avatar.setTextColor(Color.WHITE); sv.avatar.textSize = 20f; sv.avatar.typeface = Fonts.bold(this)
            sv.name.setTextColor(Palette.IVORY); sv.name.textSize = 12.5f; sv.name.typeface = Fonts.semibold(this); sv.name.gravity = Gravity.CENTER
            sv.info.setTextColor(Palette.TEXT_SUB); sv.info.textSize = 10.5f; sv.info.gravity = Gravity.CENTER; sv.info.typeface = Fonts.medium(this)
            sv.backs.gravity = Gravity.CENTER
            container.addView(sv.avatar); container.addView(sv.name); container.addView(sv.info); container.addView(sv.backs)
            parent.addView(container, box)
        }
    }

    fun buildGameView() {
        cancelTimer()
        handClickHandler = { cardId ->
            if (mode == Mode.OFFLINE) humanPlayOffline(cardId) else onlineCardClicked(cardId)
        }
        trumpPickHandler = { suit ->
            if (mode == Mode.OFFLINE) {
                if (!tutorialGateSuit(suit)) {
                    try {
                        game?.selectTrump(0, suit)
                        sfx("deal"); persistOffline()
                        toast("👑 خال ${SUIT_BY_ID[suit]?.fa} حکم شد")
                        renderOffline(); stepOffline(driveToken)
                    } catch (e: HokmException) { toast("⚠️ ${e.message}") }
                }
            } else {
                online.emit("game:select_trump", JSONObject().put("code", onlineRoomCode).put("suit", suit.toString()).put("moveId", UUID.randomUUID().toString()))
                sfx("deal")
            }
        }
        val root = colLayout()
        root.background = gradientBg(Palette.NAVY2, Palette.NAVY, 0, this)
        gameRoot = root

        // top bar: score plates + hand info + trump badge
        val top = rowLayout(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(10), dp(8), dp(10), dp(2))
        fun scoreBox(label: String): Pair<LinearLayout, TextView> {
            val box = colLayout(); box.gravity = Gravity.CENTER_HORIZONTAL
            box.background = goldPanelBg(Color.parseColor("#131E35"))
            box.setPadding(dp(8), dp(5), dp(8), dp(5))
            val l = mkText(label, 11.5f, Palette.TEXT_SUB)
            val v = mkText("۰", 21f, Palette.GOLD, bold = true)
            box.addView(l); box.addView(v)
            return box to v
        }
        val (mineBox, mineTv) = scoreBox("شما و یار 🤝")
        val (theirsBox, theirsTv) = scoreBox("حریفان 🃏")
        scoreMineTv = mineTv; scoreTheirsTv = theirsTv
        mineBox.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        theirsBox.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        val mid = colLayout(); mid.gravity = Gravity.CENTER_HORIZONTAL
        handLabelTv = mkText("دست ۱", 14f, Palette.GOLD, bold = true)
        tricksLabelTv = mkText("", 11.5f, Palette.TEXT_SUB)
        timerBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        timerBar.max = 1000; timerBar.progress = 1000
        timerBar.visibility = View.GONE
        val timerLp = LinearLayout.LayoutParams(dp(150), dp(6)); timerLp.topMargin = dp(3)
        timerBar.layoutParams = timerLp
        mid.addView(handLabelTv); mid.addView(tricksLabelTv); mid.addView(timerBar)
        mid.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)

        trumpBadgeTv = TextView(this)
        trumpBadgeTv.layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        trumpBadgeTv.background = ovalBg(Palette.IVORY, Palette.GOLD, this)
        trumpBadgeTv.gravity = Gravity.CENTER
        trumpBadgeTv.textSize = 27f
        trumpBadgeTv.typeface = Fonts.bold(this)
        trumpBadgeTv.text = "؟"
        val trumpCol = colLayout(); trumpCol.gravity = Gravity.CENTER_HORIZONTAL
        trumpCol.addView(trumpBadgeTv)
        trumpCol.addView(mkText("حکم 👑", 10.5f, Palette.GOLD, bold = true))

        top.addView(mineBox); top.addView(mid); top.addView(theirsBox); top.addView(trumpCol)
        root.addView(top)

        val btnRow = rowLayout(Gravity.CENTER)
        val btnSound = mkButton(if (soundOn) "🔊 صدا" else "🔇 صدا", Palette.NAVY2, Palette.IVORY, 12.5f)
        btnSound.elevation = 0f
        btnSound.setOnClickListener { soundOn = !soundOn; savePrefs(); btnSound.text = if (soundOn) "🔊 صدا" else "🔇 صدا"; if (soundOn) sfx("click") }
        val btnTut = mkButton("🎓", Palette.NAVY2, Palette.IVORY, 14f)
        btnTut.elevation = 0f
        btnTut.setOnClickListener { sfx("click"); showTutorialMenu() }
        val btnChat = mkButton("💬 چت", Palette.NAVY2, Palette.IVORY, 12.5f)
        btnChat.elevation = 0f
        btnChat.setOnClickListener {
            sfx("click")
            if (mode == Mode.ONLINE) showInGameChat()
            else toast("چت فقط در بازی آنلاین فعال است")
        }
        val btnExit = mkButton(if (mode == Mode.ONLINE) "🚪 خروج از اتاق" else "💾 ذخیره و منو", Palette.BURGUNDY, Color.WHITE, 12.5f)
        btnExit.elevation = 0f
        btnExit.setOnClickListener { sfx("click"); if (mode == Mode.ONLINE) leaveOnlineToMenu() else quitToMenu() }
        for (b in listOf(btnSound, btnTut, btnChat, btnExit)) {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins(dp(4), dp(2), dp(4), dp(2))
            b.layoutParams = lp; btnRow.addView(b)
        }
        btnRow.setPadding(dp(10), 0, dp(10), 0)
        root.addView(btnRow)

        // table
        tableFrame = FrameLayout(this)
        tableFrame.background = tableBgDrawable()
        tableFrame.clipChildren = true
        val tableLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        tableLp.setMargins(dp(10), dp(4), dp(10), dp(2))
        tableFrame.layoutParams = tableLp
        root.addView(tableFrame)

        // subtle geometric pattern layer (quality-gated)
        val patId = drawableId("bg_pattern")
        if (patId != 0 && quality == "high") {
            val pat = ImageView(this)
            pat.setImageResource(patId)
            pat.scaleType = ImageView.ScaleType.FIT_XY
            pat.alpha = 0.16f
            pat.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            tableFrame.addView(pat)
        }
        // gold oval ring decorations (double ring, ornate frame like the design refs)
        val ring = View(this)
        val ringD = GradientDrawable(); ringD.shape = GradientDrawable.OVAL
        ringD.setColor(Color.TRANSPARENT); ringD.setStroke(dp(2), Color.parseColor("#80D6AD55"))
        ring.background = ringD
        val ringLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        ringLp.setMargins(dp(52), dp(40), dp(52), dp(40)); ringLp.gravity = Gravity.CENTER
        ring.layoutParams = ringLp
        tableFrame.addView(ring)
        val ring2 = View(this)
        val ring2D = GradientDrawable(); ring2D.shape = GradientDrawable.OVAL
        ring2D.setColor(Color.TRANSPARENT); ring2D.setStroke(dp(1), Color.parseColor("#4DD6AD55"))
        ring2.background = ring2D
        val ring2Lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        ring2Lp.setMargins(dp(62), dp(48), dp(62), dp(48)); ring2Lp.gravity = Gravity.CENTER
        ring2.layoutParams = ring2Lp
        tableFrame.addView(ring2)

        buildSeatViewsOnce(tableFrame)

        // center slots
        val slotGravity = mapOf(
            2 to (Gravity.TOP or Gravity.CENTER_HORIZONTAL),
            0 to (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL),
            1 to (Gravity.CENTER_VERTICAL or Gravity.START),
            3 to (Gravity.CENTER_VERTICAL or Gravity.END),
        )
        for (seat in 0..3) {
            val frame = FrameLayout(this)
            val lp = FrameLayout.LayoutParams(dp(80), dp(118))
            lp.gravity = slotGravity[seat]!!
            when (slotGravity[seat]) {
                Gravity.TOP or Gravity.CENTER_HORIZONTAL -> lp.topMargin = dp(70)
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL -> lp.bottomMargin = dp(10)
                Gravity.CENTER_VERTICAL or Gravity.START -> lp.leftMargin = dp(86)
                else -> lp.rightMargin = dp(86)
            }
            frame.layoutParams = lp
            // Rotate cards toward their owner like a real table (north upside-down, sides sideways).
            if (seat == 2) frame.rotation = 180f // north player's card faces them
            frame.background = roundedBg(Color.TRANSPARENT, Color.TRANSPARENT, 0, 10, this)
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.FIT_XY
            iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            frame.addView(iv)
            slotImages[seat] = iv; slotFrames[seat] = frame
            tableFrame.addView(frame)
        }

        tableMessageTv = mkText("", 15f, Palette.GOLD, bold = true)
        tableMessageTv.background = roundedBg(Color.parseColor("#CC10182B"), Palette.GOLD, 1, 999, this)
        tableMessageTv.setPadding(dp(16), dp(8), dp(16), dp(8))
        tableMessageTv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER }
        tableMessageTv.visibility = View.GONE
        tableFrame.addView(tableMessageTv)

        trumpPicker = rowLayout(Gravity.CENTER)
        trumpPicker.background = roundedBg(Color.parseColor("#D90D1526"), Palette.GOLD, 1, 18, this)
        trumpPicker.setPadding(dp(12), dp(10), dp(12), dp(10))
        trumpPicker.visibility = View.GONE
        trumpPicker.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; bottomMargin = dp(126)
        }
        tableFrame.addView(trumpPicker)

        // south zone
        val south = colLayout(); south.gravity = Gravity.CENTER_HORIZONTAL
        val mySeatRow = rowLayout(Gravity.CENTER_VERTICAL)
        val myAvatar = seatViews[0].avatar
        myAvatar.layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        myAvatar.background = ovalBg(Palette.TURQ_DARK, Palette.GOLD, this)
        myAvatar.gravity = Gravity.CENTER; myAvatar.setTextColor(Color.WHITE); myAvatar.textSize = 19f; myAvatar.typeface = Fonts.bold(this)
        mySeatRow.addView(myAvatar)
        val myInfo = colLayout()
        mySeatRow.addView(myInfo)
        seatViews[0].name.setTextColor(Palette.IVORY); seatViews[0].name.textSize = 13.5f; seatViews[0].name.typeface = Fonts.semibold(this)
        seatViews[0].info.setTextColor(Palette.TEXT_SUB); seatViews[0].info.textSize = 10.5f; seatViews[0].info.typeface = Fonts.medium(this)
        myInfo.addView(seatViews[0].name); myInfo.addView(seatViews[0].info)
        bubbleTv = mkText("", 12.5f, Palette.IVORY, bold = true)
        bubbleTv.background = roundedBg(Palette.IVORY, Palette.GOLD, 1, 12, this)
        bubbleTv.setTextColor(Color.parseColor("#2A2118"))
        bubbleTv.setPadding(dp(10), dp(4), dp(10), dp(4))
        bubbleTv.visibility = View.GONE
        mySeatRow.addView(bubbleTv.apply { setPadding(dp(8), 0, 0, 0) })
        south.addView(mySeatRow)

        val emoteRow = rowLayout(Gravity.CENTER)
        for ((emoji, label) in listOf("😄" to "😄 سلام!", "👍" to "👍 کارت خوب!", "👑" to "👑 حکم من!", "🎉" to "🎉 آفرین!")) {
            val b = mkButton(emoji, Palette.NAVY2, Palette.IVORY, 16f)
            b.elevation = 0f
            b.setOnClickListener {
                sfx("click")
                bubbleTv.text = label; bubbleTv.visibility = View.VISIBLE
                handler.postDelayed({ bubbleTv.visibility = View.GONE }, 2200)
                if (mode == Mode.ONLINE && onlineRoomCode.isNotBlank()) {
                    online.emit("chat:message", JSONObject().put("code", onlineRoomCode).put("text", label))
                }
            }
            val lp = LinearLayout.LayoutParams(dp(46), dp(34)); lp.setMargins(dp(3), dp(2), dp(3), dp(2))
            b.layoutParams = lp
            emoteRow.addView(b)
        }
        south.addView(emoteRow)

        handContainer = FrameLayout(this)
        handContainer.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(134))
        south.addView(handContainer)
        root.addView(south)
    }

    fun renderSnapshot(snap: TableSnapshot) {
        if (!::gameRoot.isInitialized) return
        scoreMineTv.text = faNum(snap.scores.getOrElse(0) { 0 })
        scoreTheirsTv.text = faNum(snap.scores.getOrElse(1) { 0 })
        handLabelTv.text = "دست ${faNum(snap.handNumber)} · هدف ${faNum(targetScore)}"
        tricksLabelTv.text = "دورها: شما ${faNum(snap.tricksWon.getOrElse(0) { 0 })} ـ حریف ${faNum(snap.tricksWon.getOrElse(1) { 0 })} (از ۱۳)"
        if (snap.trumpSuit != null) {
            val s = SUIT_BY_ID[snap.trumpSuit]!!
            trumpBadgeTv.text = s.symbol
            trumpBadgeTv.setTextColor(if (s.red) Palette.CARD_RED else Palette.CARD_BLACK)
        } else {
            trumpBadgeTv.text = "؟"
            trumpBadgeTv.setTextColor(Palette.TEXT_SUB)
        }
        // seats
        for (seat in 0..3) {
            val sv = seatViews[seat]
            val name = snap.playerNames.getOrElse(seat) { "بازیکن ${faNum(seat + 1)}" }
            val isHakem = snap.hakemIndex == seat && snap.trumpSuit != null
            val isTurn = snap.currentPlayer == seat && snap.phase == "playing"
            sv.avatar.text = when (seat) {
                snap.mySeat -> avatarEmoji
                (snap.mySeat + 2) % 4 -> "🛡️"
                else -> "🤖"
            }
            sv.avatar.background = ovalBg(if (isTurn) Palette.TURQ_DARK else if (seat == snap.mySeat) Palette.TURQ_DARK else Palette.PANEL2, if (isTurn) Palette.TURQ else Palette.GOLD, this)
            sv.name.text = (if (isHakem) "👑 " else "") + name + if (isTurn) " ⭐" else ""
            sv.name.setTextColor(if (isTurn) Palette.GOLD_LIGHT else Palette.IVORY)
            val levelTxt = if (seat == snap.mySeat) "شما · ${leagueOf(rating)}" else if (mode == Mode.ONLINE) "آنلاین" else AiPlayer.LEVEL_NAMES_FA[aiLevel]
            sv.info.text = if (seat == snap.mySeat) levelTxt else "$levelTxt · ${faNum(snap.handCounts.getOrElse(seat) { 0 })} کارت"
            sv.backs.removeAllViews()
            if (seat != snap.mySeat) {
                val n = min(snap.handCounts.getOrElse(seat) { 0 }, 13)
                for (i in 0 until n) {
                    val iv = ImageView(this)
                    iv.setImageResource(backResId(cardBackKey))
                    iv.scaleType = ImageView.ScaleType.FIT_XY
                    val lp = LinearLayout.LayoutParams(dp(16), dp(24))
                    lp.leftMargin = if (i == 0) 0 else -dp(8)
                    iv.layoutParams = lp
                    sv.backs.addView(iv)
                }
            }
        }
        // slots
        val playsToShow: Map<Int, String> = snap.highlightPlays?.associate { it.seat to it.cardId } ?: snap.playsBySeat
        for (seat in 0..3) {
            val iv = slotImages[seat] ?: continue
            val card = playsToShow[seat]
            val wasVisible = slotWasVisible[seat]
            if (card != null) {
                iv.setImageResource(cardResId(card))
                iv.visibility = View.VISIBLE
                iv.contentDescription = card
                slotWasVisible[seat] = true
                if (!wasVisible && quality == "high") {
                    iv.animate().scaleX(0.75f).scaleY(0.75f).alpha(0f).setDuration(0).start()
                    iv.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(170).start()
                }
            } else {
                iv.setImageBitmap(null); iv.visibility = View.INVISIBLE
                slotWasVisible[seat] = false
            }
            val isWinner = snap.highlightPlays != null && snap.highlightWinner == seat
            slotFrames[seat]?.background = if (isWinner) roundedBg(Color.TRANSPARENT, Palette.GOLD, 3, 10, this)
            else roundedBg(Color.TRANSPARENT, Color.TRANSPARENT, 0, 10, this)
        }
        // message + trump picker
        val msg = when {
            snap.trumpPickInteractive -> "👑 خال حکم را انتخاب کنید"
            snap.phase == "trump_selection" && snap.hakemIndex >= 0 -> "در حال انتخاب خال حکم…"
            snap.interactive -> "⭐ نوبت شماست — کارت انتخاب کنید"
            snap.phase == "playing" && snap.currentPlayer != null && snap.currentPlayer != snap.mySeat -> "در حال بازی…"
            snap.phase == "waiting" -> "در انتظار وضعیت سرور…"
            else -> ""
        }
        if (msg.isBlank()) tableMessageTv.visibility = View.GONE
        else { tableMessageTv.text = msg; tableMessageTv.visibility = View.VISIBLE }
        if (tutorialMode) updateTutorialBanner()

        trumpPicker.removeAllViews()
        if (snap.trumpPickInteractive) {
            trumpPicker.visibility = View.VISIBLE
            val suitsPresent = snap.ownHand.map { suitOf(it) }.distinct()
            for (s in suitsPresent) {
                val def = SUIT_BY_ID[s]!!
                val b = Button(this)
                b.text = def.symbol
                b.textSize = 27f
                b.typeface = Fonts.bold(this)
                b.setTextColor(if (def.red) Palette.CARD_RED else Palette.CARD_BLACK)
                val isTutSuggested = tutorialMode && s == tutorialSuit
                val bd = GradientDrawable()
                bd.shape = GradientDrawable.OVAL
                bd.setColor(Palette.IVORY)
                bd.setStroke(dp(if (isTutSuggested) 4 else 2), if (isTutSuggested) Palette.GOLD else Palette.GOLD)
                b.background = bd
                if (isTutSuggested) {
                    b.contentDescription = "خال حکم پیشنهادی آموزش"
                    b.animate().scaleX(1.12f).scaleY(1.12f).setDuration(220).start()
                }
                b.layoutParams = LinearLayout.LayoutParams(dp(58), dp(58)).apply { setMargins(dp(5), 0, dp(5), 0) }
                b.contentDescription = def.fa
                b.setOnClickListener { trumpPickHandler(s) }
                trumpPicker.addView(b)
            }
            trumpPicker.addView(mkText("حکم", 13f, Palette.GOLD, bold = true).apply { setPadding(dp(4), 0, 0, 0) })
        } else trumpPicker.visibility = View.GONE

        renderHand(snap)
        if (mode == Mode.ONLINE) checkOnlineEndDialogs()
    }

    fun renderHand(snap: TableSnapshot) {
        handContainer.removeAllViews()
        val hand = snap.ownHand
        if (hand.isEmpty()) return
        val screenW = resources.displayMetrics.widthPixels
        val cardW = dp(70); val cardH = dp(104)
        val avail = screenW - dp(16)
        val n = hand.size
        val step = if (n <= 1) 0 else max(dp(21), min(dp(60), (avail - cardW) / (n - 1)))
        val totalW = cardW + step * (n - 1)
        var x = (avail - totalW) / 2
        handContainer.layoutDirection = View.LAYOUT_DIRECTION_LTR
        var idx = 0
        for (cardId in hand) {
            val legal = snap.legalCards.contains(cardId)
            val interactive = snap.interactive || snap.trumpPickInteractive
            val wrap = FrameLayout(this)
            val lp = FrameLayout.LayoutParams(cardW + dp(6), cardH + dp(6))
            lp.leftMargin = x
            lp.topMargin = if (legal && snap.interactive) dp(0) else if (snap.trumpPickInteractive) dp(4) else dp(12)
            // Subtle fan arc like the reference design: cards rotate slightly and
            // the outer cards sit a touch lower, forming an elegant curve.
            val rel = idx - (n - 1) / 2f
            lp.topMargin += (kotlin.math.abs(rel) * dp(1.2f)).toInt()
            wrap.rotation = rel * 1.5f
            wrap.layoutParams = lp
            val isSuggestion = tutorialMode && (tutorialSuggestion == cardId || (snap.trumpPickInteractive && tutorialSuit == suitOf(cardId)))
            wrap.background = when {
                isSuggestion -> roundedBg(Color.TRANSPARENT, Palette.GOLD, 3, 10, this)
                legal && snap.interactive -> roundedBg(Color.TRANSPARENT, Palette.TURQ, 2, 10, this)
                snap.trumpPickInteractive -> roundedBg(Color.TRANSPARENT, Palette.GOLD, 2, 10, this)
                else -> roundedBg(Color.TRANSPARENT, Color.TRANSPARENT, 0, 10, this)
            }
            if (!legal && snap.interactive) wrap.alpha = 0.62f
            val iv = ImageView(this)
            iv.setImageResource(cardResId(cardId))
            iv.scaleType = ImageView.ScaleType.FIT_XY
            iv.contentDescription = cardId
            val ivLp = FrameLayout.LayoutParams(cardW, cardH)
            ivLp.setMargins(dp(3), dp(3), dp(3), dp(3))
            iv.layoutParams = ivLp
            wrap.addView(iv)
            if (isSuggestion) {
                val star = mkText("⭐", 13f, Palette.GOLD_LIGHT, bold = true)
                star.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                }
                wrap.addView(star)
            }
            if (interactive) {
                wrap.isClickable = true
                wrap.setOnClickListener { handClickHandler(cardId) }
            }
            handContainer.addView(wrap)
            x += step
            idx++
        }
    }

    // ============================================================ dialogs
    fun showRulesDialog() {
        val tv = mkText(
            "قوانین حکم آسا (نسخه رسمی ۱)\n\n" +
            "• چهار بازیکن، دو تیم: یارها روبه‌روی هم.\n" +
            "• هر بازیکن ۱۳ کارت از دسته ۵۲ کارتی می‌گیرد.\n" +
            "• حاکم با دیدن پنج کارت اول، خال حکم را انتخاب می‌کند؛ سپس بقیه کارت‌ها پخش می‌شود.\n" +
            "• حاکم دور اول را شروع می‌کند؛ برنده هر دور، دور بعدی را آغاز می‌کند.\n" +
            "• پیروی از خال اجباری است: اگر کارت خالِ خواسته‌شده را دارید باید همان را بازی کنید؛ وگرنه می‌توانید حکم بیاورید.\n" +
            "• قدرت کارت‌ها: آس، شاه، بی‌بی، سرباز، ۱۰ تا ۲. هر حکم از خال‌های دیگر قوی‌تر است.\n" +
            "• تیم برنده دست، تیمی است که حداقل ۷ دور از ۱۳ دور را بگیرد و ۱ امتیاز می‌گیرد.\n" +
            "• کوت (۷–۰): برد تیم حاکم ۲ امتیاز؛ باخت ۷–۰ تیم حاکم برابر حریف ۳ امتیاز.\n" +
            "• مسابقه تا رسیدن به امتیاز هدف ادامه دارد. حاکم هر دست یک نفر جلو می‌رود.",
            15f, Palette.IVORY, gravity = Gravity.START
        )
        tv.setPadding(dp(18), dp(14), dp(18), dp(6))
        val scroll = ScrollView(this); scroll.addView(tv)
        AlertDialog.Builder(this)
            .setTitle("📜 قوانین حکم آسا")
            .setView(scroll)
            .setPositiveButton("متوجه شدم ✔") { d, _ -> d.dismiss() }
            .show()
        sfx("click")
    }

    fun handEndText(kind: String): String = when (kind) {
        "kut_hakem" -> "🔥 کوت! تیم حاکم هر ۱۳ دور را گرفت!"
        "kut_against_hakem" -> "🔥 کوت علیه تیم حاکم! حریفان ۷–۰ بردند!"
        else -> "تیم برنده، اکثریت دورها را گرفت."
    }

    fun showHandEndDialog(r: HandResult, myTeam: Int, isOnlineMode: Boolean) {
        val won = r.winnerTeam == myTeam
        val myTricks = r.tricks.getOrElse(myTeam) { 0 }
        val oppTricks = r.tricks.getOrElse(1 - myTeam) { 0 }
        val scoresNow = if (isOnlineMode) onlineSnap?.matchScores ?: listOf(0, 0) else game?.state?.scores ?: listOf(0, 0)
        val content = colLayout()
        content.setPadding(dp(20), dp(8), dp(20), dp(4))
        content.addView(mkText(if (won) "🏆 دست را بردید!" else "🃏 دست را حریف برد", 24f, Palette.GOLD, bold = true))
        content.addView(mkText(handEndText(r.kind), 15f, Palette.IVORY))
        content.addView(mkText("دورها: شما ${faNum(myTricks)} ـ حریف ${faNum(oppTricks)}", 16f, Palette.IVORY, bold = true))
        content.addView(mkText("امتیاز این دست: +${faNum(r.points)} برای ${if (won) "شما و یار" else "حریفان"}", 15f, Palette.TURQ))
        content.addView(mkText("نتیجه مسابقه: شما ${faNum(scoresNow.getOrElse(myTeam) { 0 })} ـ حریف ${faNum(scoresNow.getOrElse(1 - myTeam) { 0 })}", 15f, Palette.IVORY))
        val builder = AlertDialog.Builder(this).setView(content).setCancelable(false)
        if (isOnlineMode) {
            val isHost = myUserId.isNotBlank() && myUserId == onlineHostId
            builder.setPositiveButton("دست بعدی ➜", null)
            builder.setNegativeButton("خروج به منو") { _, _ -> leaveOnlineToMenu() }
            val dlg = builder.create()
            dlg.setOnShowListener {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    online.emit("game:next_hand", JSONObject().put("code", onlineRoomCode).put("moveId", UUID.randomUUID().toString()))
                    onlineDialogForHand = -1
                    dlg.dismiss()
                    toast(if (isHost) "دست بعدی شروع شد" else "درخواست دست بعدی فرستاده شد؛ منتظر میزبان…")
                }
                if (!isHost) dlg.getButton(AlertDialog.BUTTON_POSITIVE).text = "شروع دست بعدی (میزبان)"
            }
            dlg.show()
        } else {
            builder.setPositiveButton("دست بعدی ➜") { d, _ -> 
                d.dismiss()
                val g = game ?: return@setPositiveButton
                g.nextHand("offline-${System.currentTimeMillis()}-${Random.nextInt(1_000_000)}")
                sfx("deal"); persistOffline(); renderOffline(); stepOffline(driveToken)
            }
            builder.setNegativeButton("خروج به منو") { d, _ -> d.dismiss(); quitToMenu() }
            builder.show()
        }
        sfx(if (won) "win" else "lose")
    }
}
