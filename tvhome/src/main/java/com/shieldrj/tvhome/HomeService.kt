package com.shieldrj.tvhome

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import com.shieldrj.myday.Data
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/**
 * Shows the drive-in over Google's home screen, which keeps running underneath and finds what to watch. The remote still
 * works Google's page: this only follows the highlight, steps it around the ads, and takes the pictures. If that ever fails,
 * the older panel goes over the ad banner instead. One remote button belongs to the receiver. It reads only Google's home
 * screen, and sends nothing it reads anywhere.
 */
class HomeService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val denon = Denon()
    private val prefs by lazy { getSharedPreferences("panel", Context.MODE_PRIVATE) }
    private lateinit var data: Data
    private lateinit var windows2: WindowManager

    private lateinit var panel: Panel
    private var lot: LotView? = null
    private lateinit var projector: Projector
    /** False once the drive-in could not be shown. The Home button gives it another try. */
    private var driving = true
    private var bill: Bill? = null
    private var firstRowName = ""
    private var highlighted: AccessibilityNodeInfo? = null
    private var onHomePage = true
    private var onHomeTab = true
    /** The menu was asked for with the up or back button, so leave the highlight there. */
    private var menuWanted = false
    private lateinit var said: TextView
    private val covers = mutableListOf<View>()
    private var asleep = false
    private var look = Look()
    private var firstRow: AccessibilityNodeInfo? = null
    private var sound: Sound? = null
    private var refresh: Job? = null
    private var switching: Job? = null
    private var ate = 0
    private var down = true
    private var lastSkip = 0L
    private var lookAt = 0L
    private var homePressedAt = -10_000L
    /** Until then Google's home screen may still be opening, so look often. */
    private var openingUntil = 0L
    /** Until then the panel was put up on trust, before the home screen could be read. */
    private var trustUntil = 0L
    private var lastTop: Look? = null
    private var oddKey = 0
    private var oddKeyAt = 0L
    private var atHome = true

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            asleep = intent.action == Intent.ACTION_SCREEN_OFF || intent.action == Intent.ACTION_DREAMING_STARTED
            lookSoon(0)
        }
    }

    override fun onServiceConnected() {
        // Data.kt keeps the place it reads the weather for here. The TV cannot tell where it is, so it is told.
        if (BuildConfig.PLACE.isNotEmpty()) getSharedPreferences("card", Context.MODE_PRIVATE).edit().putString("place", BuildConfig.PLACE).apply()
        data = Data(this)
        windows2 = getSystemService(WindowManager::class.java)
        panel = Panel(this).apply { visibility = View.INVISIBLE }
        windows2.addView(panel, place(Box(0, 0, 1920, 1080)))
        projector = Projector(this, scope, { bill }, ::fresh, { page }, { lot?.play(it) }, { showApps() }) { driving = false; Log.w(TAG, "No pictures of the page. The panel takes over."); lookSoon(0) }
        lot = runCatching { LotView(this).apply { visibility = View.INVISIBLE } }.onFailure { driving = false; Log.w(TAG, "No drive-in", it) }.getOrNull()
        lot?.let { windows2.addView(it, place(Box(0, 0, 1920, 1080)).apply { flags = flags or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED }) }
        said = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 38f)
            setPadding(44, 22, 44, 22)
            background = GradientDrawable().apply { setColor(0xF01D1430.toInt()); cornerRadius = 48f }
            visibility = View.INVISIBLE
        }
        windows2.addView(said, place(Box(0, 60, 0, 0)).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        })
        registerReceiver(screen, IntentFilter().apply {
            listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_DREAMING_STARTED, Intent.ACTION_DREAMING_STOPPED).forEach(::addAction)
        }, Context.RECEIVER_NOT_EXPORTED)
        scope.launch { paint(); data.fetch(Instant.now()); sound = denon.sound(); paint() }
        lookSoon(0)
        Log.i(TAG, "Ready. Sound button: ${prefs.getInt(BUTTON, 0)}")
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        if (::panel.isInitialized) (covers + panel + said + listOfNotNull(lot)).forEach { runCatching { windows2.removeView(it) } }
        scope.cancel()
        super.onDestroy()
    }

    private fun place(b: Box) = WindowManager.LayoutParams(
        b.width, b.height, b.left, b.top, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.LEFT; title = "TV Home Panel" }

    // --- What is on the screen --------------------------------------------------------------------

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            learn(event.packageName?.toString().orEmpty())
            if (event.packageName == GOOGLE_HOME) {
                val page = event.className?.toString().orEmpty()
                if (page.endsWith("Activity")) onHomePage = page.endsWith("HomeActivity")
                if (!atHome) opening()
            }
        }
        lookSoon(if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) 0 else 40)
    }

    /** The Home button always lands at the top of the page, so the panel can go up as it was before the ad is seen. */
    private fun opening() {
        val now = SystemClock.uptimeMillis()
        openingUntil = now + 1500
        if (asleep || now - homePressedAt > 2500) return
        if (driving && lot != null && bill != null) {
            trustUntil = now + 1500
            onHomePage = true
            onHomeTab = true
            return lotOn(true)
        }
        val top = lastTop ?: return
        trustUntil = now + 900
        show(top.panelBottom, top.holes)
    }

    private val looking = Runnable { looked() }

    private fun lookSoon(wait: Long) {
        val at = SystemClock.uptimeMillis() + wait
        if (main.hasCallbacks(looking) && lookAt <= at) return
        main.removeCallbacks(looking)
        main.postDelayed(looking, wait)
        lookAt = at
    }

    /** The window Google's home page is in, or -1. */
    private var page = -1
    private var reading = false
    private var again = false

    /** Reading the page takes the TV longer than a frame, so it is done to one side. */
    private fun looked() {
        if (reading) { again = true; return }
        reading = true
        scope.launch {
            val found = mutableListOf<AccessibilityNodeInfo>()
            val nodes = mutableListOf<Node>()
            val root = if (asleep) null else withContext(Dispatchers.Default) {
                rootInActiveWindow?.also { if (it.packageName == GOOGLE_HOME) read(it, -1, nodes, found) }
            }
            reading = false
            looked(if (asleep) null else root, nodes, found)
            if (again) { again = false; lookSoon(0) }
        }
    }

    /** The page as it is this moment. Google slides its rows without saying so, and Android then remembers the old places. */
    private suspend fun fresh(): Bill? = withContext(Dispatchers.Default) {
        clearCache()
        val nodes = mutableListOf<Node>()
        rootInActiveWindow?.takeIf { it.packageName == GOOGLE_HOME }?.let { read(it, -1, nodes, mutableListOf()) }
        DriveIn.read(nodes)
    }

    private fun looked(root: AccessibilityNodeInfo?, nodes: List<Node>, found: List<AccessibilityNodeInfo>) {
        val home = root?.packageName == GOOGLE_HOME
        if (home != atHome) {
            atHome = home
            // Other apps send a flood of changes. Away from home, only a change of window matters.
            serviceInfo = serviceInfo.apply {
                eventTypes = if (home) AccessibilityEvent.TYPES_ALL_MASK else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            }
        }
        page = if (home) root!!.windowId else -1
        val now = SystemClock.uptimeMillis()
        if (root == null || !home) {
            look = Look(); firstRow = null
            if (!asleep && now < openingUntil) lookSoon(40)
            if (asleep || now >= trustUntil) { show(null); lotOn(false) }
            cover(emptyList())
            return
        }
        val before = look
        look = HomeScreen.read(nodes)
        // Google slides its rows about without saying so. Look again until nothing has moved, and now and then after.
        if (look.panelBottom != null) { lastTop = look; trustUntil = 0 }
        if (now < openingUntil && look.panelBottom == null) lookSoon(40)
        if (look.panelBottom != null) lookSoon(if (look == before) 2000 else 60)
        firstRow = look.firstRow?.let(found::get)
        if (driving && lot != null && drive(nodes, found, now)) return
        lotOn(false)
        // On the banner the panel stays where it is while the highlight is moved off it.
        if (!look.onAd && (look.panelBottom != null || now >= trustUntil)) show(look.panelBottom, look.holes)
        cover(look.cards)
        if (look.onAd || look.onCard) skip()
    }

    /** Shows the drive-in if this is the home page. False means it is some other page of Google's. */
    private fun drive(nodes: List<Node>, found: List<AccessibilityNodeInfo>, now: Long): Boolean {
        DriveIn.tab(nodes)?.let { onHomeTab = it == "Home" }
        val page = if (onHomePage && onHomeTab) DriveIn.read(nodes) else null
        if (page == null) {
            val wait = onHomePage && onHomeTab && now < maxOf(openingUntil, trustUntil)
            if (wait) lookSoon(40)
            return wait
        }
        trustUntil = 0
        show(null)
        cover(emptyList())
        if (look.onAd || look.onCard) { lotOn(true); skip(HomeScreen.beyond(nodes, down)?.let(found::get)); lookSoon(60); return true }
        val moved = nodes.indexOfFirst { it.focused }.takeIf { it >= 0 }?.let(found::get)
        val change = moved != null && moved != highlighted
        if (moved != null) highlighted = moved
        if (page.dim) firstRowName = page.shelf?.name.orEmpty()
        val old = bill
        bill = page
        if (change) projector.moved(old, page, lastKey)
        lotOn(true)
        lot?.tabs(if (menuWanted) page.menu else emptyList())
        if (!page.onApps) lot?.say(if (projector.waiting) "" to "" else DriveIn.caption(page, firstRowName))
        showApps()
        projector.run(page)
        // Land on the first suggestion, once the apps have been seen: only the top of the page shows them whole.
        if (page.dim && old?.dim != true) dimSince = now
        if (page.dim && !menuWanted && (projector.knows(page) || now - dimSince > 1200)) toSuggestions()
        lookSoon(if (page != old) 60 else if (page.dim && !menuWanted) 100 else 1000)
        return true
    }

    private fun showApps() {
        val row = bill?.apps ?: return
        lampFirst = DriveIn.lamps(row.cards.size, row.at, lampFirst)
        lot?.lamps(row.cards.drop(lampFirst).take(6).map { it.words to projector.icon(it.words) }, if (row.at < 0) -1 else row.at - lampFirst)
    }
    private var lampFirst = 0
    private var dimSince = 0L
    private var lastKey = 0

    private fun lotOn(on: Boolean) {
        val v = lot ?: return
        if (on == (v.visibility == View.VISIBLE)) return
        v.visibility = if (on) View.VISIBLE else View.INVISIBLE
        if (!on) projector.stop()
        keepFresh(on)
    }

    private fun read(n: AccessibilityNodeInfo, parent: Int, nodes: MutableList<Node>, found: MutableList<AccessibilityNodeInfo>) {
        if (nodes.size > 600) return
        val r = Rect().also(n::getBoundsInScreen)
        val at = nodes.size
        nodes += Node(
            n.className?.toString()?.substringAfterLast('.').orEmpty(), n.viewIdResourceName.orEmpty(),
            (n.text ?: n.contentDescription)?.toString().orEmpty(), Box(r.left, r.top, r.right, r.bottom), n.isFocused, n.isSelected, parent
        )
        found += n
        for (i in 0 until n.childCount) n.getChild(i)?.let { if (it.isVisibleToUser) read(it, at, nodes, found) }
    }

    /** Steps off an ad, straight onto the row [beyond] it when that is on the page. */
    private fun skip(beyond: AccessibilityNodeInfo? = null) {
        val now = SystemClock.uptimeMillis()
        if (now - lastSkip < 350) { lookSoon(360); return }
        lastSkip = now
        if (look.onAd && down && toSuggestions()) return
        if (look.onCard && beyond != null && focus(beyond)) return
        performGlobalAction(if (look.onAd && !down) GLOBAL_ACTION_HOME else if (down) GLOBAL_ACTION_DPAD_DOWN else GLOBAL_ACTION_DPAD_UP)
    }

    /** Moves the highlight straight to the first suggestion. */
    private fun toSuggestions(): Boolean {
        val row = firstRow ?: return false
        for (i in 0 until row.childCount) if (row.getChild(i)?.let(::focus) == true) return true
        return false
    }

    private fun focus(n: AccessibilityNodeInfo): Boolean =
        (n.isFocusable && n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) || (0 until n.childCount).any { i -> n.getChild(i)?.let(::focus) == true }

    // --- The panel --------------------------------------------------------------------------------

    private fun show(bottom: Int?, holes: Holes = Holes()) {
        val on = bottom != null
        if (on) panel.fit(bottom!!, holes)
        if (on == (panel.visibility == View.VISIBLE)) return
        panel.visibility = if (on) View.VISIBLE else View.INVISIBLE
        keepFresh(on)
    }

    private fun keepFresh(on: Boolean) {
        refresh?.cancel()
        if (on) refresh = scope.launch {
            paint()
            launch { sound = denon.sound(); paint() }
            launch { while (isActive) { delay(12_000); lot?.turnSign() } }
            while (isActive) {
                if (data.fetch(Instant.now())) paint()
                delay(20_000)
                // The receiver wakes after the TV does, so one question at the start is not enough.
                if (switching?.isActive != true) sound = denon.sound()
                paint()
            }
        }
    }

    private suspend fun paint() {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val old = panel.visibility == View.VISIBLE
        val (sign, picture) = withContext(Dispatchers.Default) {
            val weather = data.weather()
            val sky = weather?.now(now, data.reading())?.let { data.sky(weather, it, now, zone) }
            val alert = data.alerts(now)?.firstOrNull()?.event
            val (lat, lon) = BuildConfig.PLACE.ifEmpty { "34.05,-118.24" }.split(",").map { it.trim().toDouble() }
            val board = Board.of(now, zone, sky, alert, weather, data.events(now), data.game(), sound)
            val sun = Sun.at(now, lat, lon)
            Sign.of(now, zone, board, data.game()) to if (old) Scene.draw(board, sun) to Scene.ground(board, sun) else null
        }
        lot?.post(sign)
        picture?.let { (scene, ground) -> panel.paint(scene, ground) }
    }

    private fun cover(cards: List<Box>) {
        while (covers.size < cards.size) covers += View(this).apply {
            background = GradientDrawable().apply { setColor(0xFF15131C.toInt()); cornerRadius = 56f }
            visibility = View.INVISIBLE
            windows2.addView(this, place(Box(0, 0, 1, 1)))
        }
        covers.forEachIndexed { i, v ->
            val b = cards.getOrNull(i)
            if (b != null) {
                val p = v.layoutParams as WindowManager.LayoutParams
                if (p.x != b.left || p.y != b.top || p.width != b.width || p.height != b.height)
                    windows2.updateViewLayout(v, p.apply { x = b.left; y = b.top; width = b.width; height = b.height })
            }
            v.visibility = if (b != null) View.VISIBLE else View.INVISIBLE
        }
    }

    // --- The remote ------------------------------------------------------------------------------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val press = event.action == KeyEvent.ACTION_DOWN
        if (!press) {
            val mine = ate == code
            if (mine) ate = 0
            return mine
        }
        if (code == KeyEvent.KEYCODE_HOME) { homePressedAt = SystemClock.uptimeMillis(); menuWanted = false; driving = lot != null; lookSoon(300) }
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) { down = true; trustUntil = 0; menuWanted = false }
        if (code == KeyEvent.KEYCODE_BACK && lot?.visibility == View.VISIBLE) menuWanted = true
        if (code == KeyEvent.KEYCODE_DPAD_UP && look.onFirstRow) menuWanted = true
        lastKey = code
        if (code == KeyEvent.KEYCODE_DPAD_UP) down = false
        val took = when {
            code == prefs.getInt(BUTTON, 0) -> { if (event.repeatCount == 0) switchSound(); true }
            code == KeyEvent.KEYCODE_DPAD_DOWN && look.onMenu -> toSuggestions()
            code == KeyEvent.KEYCODE_DPAD_UP && look.onFirstRow -> performGlobalAction(GLOBAL_ACTION_HOME)
            else -> false
        }
        if (took) ate = code
        else if (event.repeatCount == 0 && code !in ORDINARY) {
            oddKey = code
            oddKeyAt = SystemClock.uptimeMillis()
            Log.i(TAG, "Unusual button ${KeyEvent.keyCodeToString(code)}, scan ${event.scanCode}")
        }
        return took
    }

    /** The Crunchyroll button gives itself away the first time: Crunchyroll, or its page in the store, opens right after it. */
    private fun learn(opened: String) {
        if (oddKey == 0 || prefs.getInt(BUTTON, 0) != 0 || SystemClock.uptimeMillis() - oddKeyAt > 5000) return
        if (opened != CRUNCHYROLL && opened != STORE) return
        prefs.edit().putInt(BUTTON, oddKey).apply()
        Log.i(TAG, "Learned the sound button: ${KeyEvent.keyCodeToString(oddKey)}")
        performGlobalAction(GLOBAL_ACTION_BACK)
        tell("This button now switches the Denon", 5000)
    }

    private fun switchSound() {
        if (switching?.isActive == true) return
        switching = scope.launch {
            tell("Denon…", 6000)
            val now = denon.switch()
            Log.i(TAG, "Sound button pressed. Now: ${now?.words}")
            sound = now
            tell(if (now == null) "The Denon is not answering" else "Denon: ${now.words}", 2500)
            if (panel.visibility == View.VISIBLE || lot?.visibility == View.VISIBLE) paint()
        }
    }

    private val hush = Runnable { said.visibility = View.INVISIBLE }

    private fun tell(words: String, millis: Long) {
        said.text = words
        said.visibility = View.VISIBLE
        main.removeCallbacks(hush)
        main.postDelayed(hush, millis)
    }

    companion object {
        private const val TAG = "TvHome"
        private const val BUTTON = "soundButton"
        const val GOOGLE_HOME = "com.google.android.apps.tv.launcherx"
        private const val CRUNCHYROLL = "com.crunchyroll.crunchyroid"
        private const val STORE = "com.android.vending"

        /** Buttons that already have a job here, so they can never be learned by accident. */
        private val ORDINARY: Set<Int> = ((KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) + (KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_POWER) + listOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE,
            KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_TV_INPUT,
            KeyEvent.KEYCODE_VIDEO_APP_1, KeyEvent.KEYCODE_VIDEO_APP_2, KeyEvent.KEYCODE_FEATURED_APP_1, KeyEvent.KEYCODE_BUTTON_8,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        )).toSet()
    }
}
