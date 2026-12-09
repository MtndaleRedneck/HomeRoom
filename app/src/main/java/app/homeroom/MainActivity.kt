package app.homeroom

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Single-activity app: a connection screen until the device is enrolled, then
 * a tab bar (Chats, Files, Rules, Search, Settings) with room views pushed on
 * top. A light foreground poller keeps the visible screen fresh.
 */
class MainActivity : AppCompatActivity() {

    lateinit var session: Session
        private set
    lateinit var api: ApiClient
        private set
    val scope = lifecycleScope

    private lateinit var content: FrameLayout
    // Release layout (K0): floating GlassNav over a navFade gradient,
    // both overlaying the main column, which is also the backdrop-capture source.
    private lateinit var nav: GlassNav
    private lateinit var navFade: View
    private lateinit var header: LinearLayout
    private lateinit var headerBack: View
    private lateinit var headerTitle: android.widget.TextView
    private lateinit var headerMeta: LinearLayout
    private lateinit var headerSearch: View
    private var displayedRoom: Room? = null
    // Explicit pause-block for the backdrop capture: the
    // cover/FLAG_SECURE predicate alone cannot block a capture enqueued after
    // onPause when neither holds, so backgrounding is its own blocked state.
    private var captureSuspended = false

    private val tabScreens = mutableMapOf<Int, Screen>()
    private var currentTab: Int = R.id.nav_chats
    private var roomScreen: RoomScreen? = null
    private var roomCache: List<Room> = emptyList()
    private var polling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Release picks theme colors from the system night-mode flag.
        // Dark mode by default. Fixed dark until a
        // light appearance is qualified on real device pixels (dark-tuned palette
        // values would be exposed by a light mode as-is).
        Theme.applyTo(this)
        AccentStore.init(this)
        use24Hour = android.text.format.DateFormat.is24HourFormat(this)
        super.onCreate(savedInstanceState)
        session = Session(this)
        api = ApiClient(session)
        // AppLock registers an activity-result launcher in its constructor;
        // AndroidX requires registerForActivityResult before the lifecycle
        // reaches STARTED, so the lazy gate must be forced here, not first
        // touched in onResume (runtime crash: "attempting to register while
        // current state is STARTED", debug-smoke acd48bf).
        appLock

        // From the exact release source (K0 root):
        // a FrameLayout stacking the main column (header + content), the navFade
        // gradient (110dp, bottom, transparent -> 0xb3 -> opaque bg, release
        // colors 0x00/0xb3/0xff of the theme background), and the floating
        // 256x64dp GlassNav centered 28dp off the bottom. The backdrop capture
        // source is the whole main column, matching the release's a2 source.
        val root = FrameLayout(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.setBackgroundColor(C.bg)

        header = LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            // Design file shared header row: 16dp sides, 12dp top, 48dp row, 8dp bottom. Shown only on sub-pages and in a room (the four tabs have no top bar).
            setPadding(dp(16), dp(12), dp(16), dp(8))
            setBackgroundColor(C.bg)
        }
        headerBack = iconButton(this, R.drawable.ic_arrow_back, C.text, "Back") { onBackPressedDispatcher.onBackPressed() }
        headerBack.background = rounded(0xff232328.toInt(), 10.67f * resources.displayMetrics.density)
        headerTitle = android.widget.TextView(this).apply {
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
            textSize = 20f
            setPadding(0, 0, 0, 0)
            setTextColor(C.text)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        // Release K0.a0: 48dp header search, "Search messages". Click (K0.l2):
        // on the Files tab with no open room, reveal Files' own inline search;
        // otherwise push a Search route scoped to the displayed room.
        headerSearch = android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(C.text)
            background = rounded(0xff232328.toInt(), 10.67f * resources.displayMetrics.density)
            contentDescription = "Search messages"
            setOnClickListener {
                if (currentTab == R.id.nav_files && roomScreen == null && currentPage == null) {
                    (tabScreens[R.id.nav_files] as? FilesScreen)?.showSearch()
                } else {
                    openPage("Search", SearchScreen(this@MainActivity, displayedRoom?.id))
                }
            }
        }
        header.addView(headerBack, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(8) })
        // 1.9: in a room, the title carries a small
        // member-dots row beneath it (existing Room.members data only).
        headerMeta = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 0); visibility = View.GONE }
        val titleWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        // In a room the header (title + member row) opens Room info: rename and delete.
        titleWrap.contentDescription = "Room info"
        androidx.core.view.ViewCompat.setAccessibilityDelegate(titleWrap, object : androidx.core.view.AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info); info.className = "android.widget.Button"
            }
        })
        titleWrap.setOnClickListener { val r = roomScreen; val room = displayedRoom; if (r != null && room != null && currentPage == null) openPage("Room info", RoomInfoScreen(this, room)) }
        titleWrap.addView(headerTitle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        titleWrap.addView(headerMeta, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        header.addView(titleWrap, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(headerSearch, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(8) })
        column.addView(header, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        content = FrameLayout(this)
        column.addView(content, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(column, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        navFade = View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(C.bg and 0x00ffffff, (C.bg and 0x00ffffff) or 0xb3000000.toInt(), C.bg)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(navFade, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(110), android.view.Gravity.BOTTOM))

        // Release K0.p: nav taps choose a tab. Wired BEFORE attach so the
        // first capture on attach already respects the capture-under-lock gate.
        nav = GlassNav(this, column) { id -> showTab(id) }
        nav.captureBlocked = {
            captureSuspended || appLock.coverShowing ||
                (window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0
        }
        // 1.9: the floating bar drops to
        // 54dp tall and sits 16dp above the system bar (was 64dp at 28dp).
        root.addView(nav, FrameLayout.LayoutParams(navWidthPx(), navHeightFor(resources.displayMetrics.density, resources.configuration.fontScale), android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) })
        setContentView(root)

        // The settings-tab update dot rides the release's update-state hook.
        // Progress callbacks come from the download thread: the whole listener (nav view and tab map) runs on main.
        setUpdateListener {
            runOnUiThread {
                if (::nav.isInitialized) nav.setUpdateAvailable(UpdateCheck.hasUpdate())
                (tabScreens[R.id.nav_settings] as? SettingsScreen)?.onUpdateChanged()
            }
        }
        nav.setUpdateAvailable(UpdateCheck.hasUpdate())

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            // Release back contract (exact release source): the visible
            // screen first (its onBack hook, e.g. dismissing transient UI),
            // then pop the route stack, then fall back to the Chats tab, then
            // the system default. Rooms are routes too: with the pushRoute
            // openRoom below, Back from a room returns to whatever was pushed
            // beneath it (e.g. Waiting), not unconditionally to Chats.
            override fun handleOnBackPressed() {
                if ((content.getChildAt(0) as? Screen)?.onBack() == true) {
                    // consumed by the visible screen
                } else if (closePage()) {
                    // consumed - popped a pushed route (page, Waiting, or tab root)
                } else if (roomScreen != null) closeRoom()
                else if (currentTab != R.id.nav_chats) {
                    nav.selectedItemId = R.id.nav_chats
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        // Consume (and always clear) the draft kept across a system recreation, whatever the session state.
        val restoredDraft = retained.feedbackDraft
        retained.feedbackDraft = null
        if (session.enrolled) {
            showMain()
            // System recreation (font size change): put the Feedback page and its typed draft back.
            restoredDraft?.let {draft ->
                nav.selectedItemId = R.id.nav_settings
                openPage("Feedback", FeedbackScreen(this).also {it.draft=draft})
            }
            UpdateCheck.checkInBackground(scope)
            syncPush()
        } else {
            showSetup(null)
            PushTokenDeletion.retryOnStart(applicationContext)
        }
        startPoller()
        registerConnectivity()
        onConnectIntent(intent)
        onShareIntent(intent)
        onRoomIntent(intent)
        // A share queued behind the lock survives a recreation (memory only; the Uri, never bytes or names).
        if (retained.pendingShare != null && session.enrolled) { appLock.gate(); runWhenUnlocked { deliverPendingShare() } }
    }

    // From the release build (MainActivity.K /
    // P / Q and the K0.y1 handoff value): a homeroom://connect VIEW intent is
    // validated by ConnectionHandoff (same checks as the release), confirmed
    // with the user when it names a different server, then fills the setup
    // screen's link and starts connecting.
    private var pendingHandoff: ConnectionHandoff? = null

    // Public to match the release's MainActivity.onNewIntent (and so tests
    // can drive the notification route); the framework override is protected.
    public override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        onConnectIntent(intent)
        onShareIntent(intent)
        onRoomIntent(intent)
    }

    // From the exact release source (MainActivity.J
    // ROOM_ID block + R): a notification tap carrying a room id consumes the
    // extra, requires enrollment, unwinds whatever is showing to the Chats
    // tab root (showTab clears the route stack - Back from the opened room
    // must land on Chats, never on a stale room or page), refreshes the rooms
    // screen, and opens the room once it is in the cache. The release calls
    // R() only from J, so an uncached room never opened; here cacheRooms
    // retries the pending open, which is the refresh completion point.
    private var pendingOpenRoomId: String? = null

    // The floating nav is 256dp wide at normal font. It widens in step with the
    // system font size (never past the screen minus 12dp each side) so the
    // labels keep following the user's font setting and "Settings" stays whole.
    // screenSize/screenLayout are handled without recreating the activity
    // (manifest), so a rotation or split-screen resize must refit the nav.
    // In-memory only, kept by the ViewModelStore across a configuration recreation (font size) and dropped when
    // the activity really finishes or the process dies. Nothing is written to preferences, files or a saved-state Bundle.
    internal val retained by lazy { androidx.lifecycle.ViewModelProvider(this)[RetainedUiState::class.java] }
    override fun onDestroy() {
        if (isChangingConfigurations) (currentPage as? FeedbackScreen)?.let { retained.feedbackDraft = it.draft }
        super.onDestroy()
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::nav.isInitialized) {
            val dm = resources.displayMetrics
            val w = navWidthFor(dm.widthPixels, dm.density, newConfig.fontScale)
            val h = navHeightFor(dm.density, newConfig.fontScale)
            (nav.layoutParams as? FrameLayout.LayoutParams)?.let { if (it.width != w || it.height != h) { it.width = w; it.height = h; nav.layoutParams = it } }
        }
    }
    private fun navWidthPx():Int = navWidthFor(resources.displayMetrics.widthPixels, resources.displayMetrics.density, resources.configuration.fontScale)
    private fun onRoomIntent(intent: android.content.Intent?) {
        val roomId = intent?.getStringExtra(HomeRoomMessagingService.EXTRA_ROOM_ID) ?: return
        intent.removeExtra(HomeRoomMessagingService.EXTRA_ROOM_ID)
        if (!session.enrolled) return
        pendingOpenRoomId = roomId
        showTab(R.id.nav_chats)
        if (nav.selectedItemId != R.id.nav_chats) nav.selectedItemId = R.id.nav_chats
        (tabScreens[R.id.nav_chats] as? RoomsScreen)?.load(showSpinner = false)
        tryOpenPendingRoom()
    }

    private fun tryOpenPendingRoom() {
        val roomId = pendingOpenRoomId ?: return
        val room = roomCache.firstOrNull { it.id == roomId } ?: return
        pendingOpenRoomId = null
        openRoom(room)
    }

    // From the release build (MainActivity.J):
    // ACTION_SEND with a content:// stream opens a "Review shared file in
    // room" picker over the non-archived rooms and hands the pick to the
    // attachment composer (which stages a private copy immediately, so the
    // transient read grant is enough). Guards mirror the release: unenrolled
    // or no rooms loaded -> toast; unreadable share -> toast. The intent is
    // consumed after reading so rotation does not retrigger it. The release's
    // busy-deferral copy and the homeroom_test_alert / approval_page extras
    // In J are NOT in this tree (noted in docs/SOURCE-GAPS.md).
    private fun onShareIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEND ||
            !intent.hasExtra(android.content.Intent.EXTRA_STREAM)) return
        val uri: android.net.Uri? = try {
            if (android.os.Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
        } catch (e: Exception) { null }
        intent.action = null
        intent.removeExtra(android.content.Intent.EXTRA_STREAM)
        if (!session.enrolled) {
            android.widget.Toast.makeText(this, "Connect HomeRoom before sharing a file.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (uri != null && uri.scheme == "content") {
            // Queue the Uri only; the room picker is built after unlock (and dropped on a session reset).
            retained.pendingShare = uri
            appLock.gate()
            runWhenUnlocked { deliverPendingShare() }
        } else {
            android.widget.Toast.makeText(this, "This shared file couldn't be read.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun deliverPendingShare() {
        val uri = retained.pendingShare ?: return
        retained.pendingShare = null
        if (!session.enrolled) return
        val rooms = roomCache.filter { !it.archived }
        if (rooms.isEmpty()) {
            android.widget.Toast.makeText(this, "Open your room list before sharing a file.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val names = rooms.map { it.name }.toTypedArray()
        android.app.AlertDialog.Builder(this,R.style.Theme_HomeRoom_Dialog)
            .setTitle("Review shared file in room")
            .setItems(names) { _, which ->
                openPage("Review shared file in room", AttachmentComposer(this, rooms[which], uri))
            }
            .setNegativeButton("Cancel", null)
            .showTracked()
    }

    private fun onConnectIntent(intent: android.content.Intent?) {
        if (!ConnectionHandoff.matches(intent)) return
        intent!!
        val handoff = ConnectionHandoff.from(intent)
        // Consume the intent so rotation/re-create does not retrigger it
        // (release clears data and extras the same way).
        intent.data = null
        intent.removeExtra("server_origin")
        intent.removeExtra("enrollment_code")
        if (handoff == null) {
            android.widget.Toast.makeText(this, "That connection link isn't valid.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        pendingHandoff = handoff
        consumeHandoff()
    }

    private fun consumeHandoff() {
        val handoff = pendingHandoff ?: return
        pendingHandoff = null
        if (session.enrolled) {
            val saved = session.serverUrl?.trimEnd('/')
            val msg = if (saved == handoff.origin) "Already signed in to this server."
                else "Sign out first before connecting to a different server."
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        // Local hardening (deliberate divergence from the
        // release's same-origin auto-connect, review finding): while NOT enrolled,
        // a remembered destination is not permission. A failed or cancelled
        // earlier attempt leaves session.serverUrl saved, so auto-connecting on
        // origin match would bypass consent. Every handoff in this state gets an
        // explicit enrollment decision showing the verified destination host.
        val host = try { java.net.URI(handoff.origin).host } catch (e: Exception) { handoff.origin }
        android.app.AlertDialog.Builder(this,R.style.Theme_HomeRoom_Dialog)
            .setTitle("Connect to this server?")
            .setMessage(host.toString() + "\n\nOnly continue if this is your intended HomeRoom server.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Connect") { _, _ -> fillHandoff(handoff) }
            .showTracked()
    }

    private fun fillHandoff(handoff: ConnectionHandoff) {
        showSetup(null)
        (content.getChildAt(0) as? SetupScreen)?.acceptHandoff(handoff, auto = true)
    }

    // Connectivity surface from the release
    // build — the activity tracks the validated-network flag,
    // tells the visible screen, and signals a refresh when connectivity returns.
    var online: Boolean = true
        private set

    private fun refreshOnline() {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val was = online
        val network = cm.activeNetwork
        online = network != null && (cm.getNetworkCapabilities(network)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
        val screen = currentPage ?: roomScreen
        screen?.onConnectivity(online)
        if (online && !was) screen?.onShow()
    }

    private fun registerConnectivity() {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { runOnUiThread { refreshOnline() } }
            override fun onLost(network: android.net.Network) { runOnUiThread { refreshOnline() } }
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) { runOnUiThread { refreshOnline() } }
        })
        refreshOnline()
    }

    // Page back-stack from the release
    // build (push current page state, swap content, show back,
    // hide nav, onShow; back pops and restores). Like the release, the saved
    // state also carries header-search visibility; the release's header-icon
    // slot has no counterpart here (tracked gap).
    private data class PageState(val screen: Screen, val title: String, val backVisible: Int, val navVisible: Int, val searchVisible: Int, val room: RoomScreen?)

    // navFade mirrors nav visibility (release K0.m2), kept in lockstep at
    // every assignment instead of via the release's layout listener.
    private fun setNavVisible(visibility: Int) {
        nav.visibility = visibility
        if (::navFade.isInitialized) navFade.visibility = visibility
    }

    // Capture-under-lock transitions: pause, privacy-flag and
    // lock-cover transitions drop retained backdrop state; unblocking paths
    // request a fresh capture.
    fun invalidateNavBackdrop() { if (::nav.isInitialized) nav.invalidateBackdrop() }
    fun refreshNavBackdrop() { if (::nav.isInitialized) nav.backdropChanged() }

    /** 1.9: the accent pick changed in Settings - recolor the bar and let the
     * visible screens repaint anything that baked the old accent in. */
    fun onAccentChanged() {
        if (::nav.isInitialized) nav.refreshColors()
        tabScreens.values.forEach { it.onAccentChanged() }
        currentPage?.onAccentChanged()
        roomScreen?.onAccentChanged()
    }
    private val pageStack = java.util.ArrayDeque<PageState>()
    private var currentPage: Screen? = null
    // Retained transient dialog slot: screens register activity-level dialogs
    // here so session reset (showSetup) can dismiss them .
    internal var transientDialog: android.app.Dialog? = null

    // Deferred actions that must not run beneath the app-lock cover (
    // focused check,): the cover blocks touches but not coroutines,
    // so side-effecting work started from a page's onShow waits for a
    // genuine unlock. Threading: the
    // unlock callback arrives on the main executor and page onShow runs on
    // the main thread, but rather than relying on every caller, any
    // off-main call is marshalled to the main looper, so the cover check and
    // the queue add are always same-thread with the drain.
    private val afterUnlockActions = mutableListOf<() -> Unit>()

    fun runWhenUnlocked(action: () -> Unit) {
        // Bound to the session generation at SUBMISSION (finite
        // review): the reset clears afterUnlockActions, but an off-main call
        // posted to the main looper has not entered the queue yet - without
        // this epoch check it could execute into the NEW session after a
        // reset. The generation captured here is re-checked when the posted
        // runnable actually runs. (Reachability: the only production caller
        // today is AttachmentComposer.onShow on the main thread; the off-main
        // branch is defensive and now structurally safe.)
        val gen = session.authSnapshot().generation
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { runWhenUnlockedGenerationBound(gen, action) }
            return
        }
        runWhenUnlockedGenerationBound(gen, action)
    }

    private fun runWhenUnlockedGenerationBound(gen: Long, action: () -> Unit) {
        if (session.authSnapshot().generation != gen) return // session reset since submission: drop the stale action
        if (!appLock.coverShowing) action() else synchronized(afterUnlockActions) { afterUnlockActions.add(action) }
    }

    private fun drainAfterUnlock() {
        val pending = synchronized(afterUnlockActions) { afterUnlockActions.toList().also { afterUnlockActions.clear() } }
        pending.forEach { runCatching { it() } }
    }

    /** The shared header row shows only where there is a Back button (sub-pages and rooms); the four tabs have none. */
    private fun syncHeader() {
        if (!::header.isInitialized) return
        header.visibility = if (headerBack.visibility == View.VISIBLE) View.VISIBLE else View.GONE
    }

    fun openPage(title: String, screen: Screen) {
        val current = content.getChildAt(0) as? Screen
        if (current != null) {
            current.onHide()
            pageStack.addLast(PageState(current, headerTitle.text.toString(), headerBack.visibility, nav.visibility, headerSearch.visibility, roomScreen))
        }
        roomScreen = null
        content.removeAllViews()
        content.addView(screen, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        currentPage = screen
        headerTitle.text = title
        headerBack.visibility = View.VISIBLE
        headerSearch.visibility = View.GONE
        setHeaderMeta(null)
        syncHeader()
        setNavVisible(View.GONE)
        screen.onShow()
    }

    // Historical entry points (release evidence,
    // parsed as data), riding the release GlassNav overlay layout.
    // openWaiting rides the current page-stack navigation, which already
    // carries the same contract (pushed route, full-content screen, back
    // shown, nav hidden, onShow) as the historical body.
    fun openWaiting(room: String?) { openPage("Waiting", WaitingScreen(this, room)) }
    // Historical updateBadges forwarded to the GlassNav badge API
    // (chats = unread, rules = pending); the settings update dot is wired to
    // UpdateCheck.hasUpdate() via the update listener in onCreate.
    fun updateBadges(unread: Int, pending: Int) {
        // Historical badge contract on the GlassNav: chats = unread,
        // rules = pending; the settings update dot rides setUpdateAvailable.
        nav.setBadges(unread, pending)
    }

    private fun closePage(): Boolean {
        val state = pageStack.pollLast() ?: return false
        (content.getChildAt(0) as? Screen)?.onHide()
        content.removeAllViews()
        content.addView(state.screen, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // A popped route can be a tab ROOT (openRoom pushRoutes the tab root
        // it was opened over). Keep the invariant currentPage == null at a
        // tab root: only non-tab screens count as a pushed page.
        currentPage = state.screen.takeUnless { tabScreens.containsValue(it) }
        roomScreen = state.room
        setHeaderMeta(if (state.room != null) displayedRoom else null)
        // A rename from Room info lands while the room route is on the stack: prefer the live name over the saved title.
        headerTitle.text = if (state.room != null && displayedRoom != null) displayedRoom!!.name else state.title
        headerBack.visibility = state.backVisible
        headerSearch.visibility = state.searchVisible
        setNavVisible(state.navVisible)
        syncHeader()
        state.screen.onShow()
        return true
    }

    private fun showSetup(message: String?) {
        pendingOpenRoomId = null
        displayedRoom = null
        // Session reset drops retained stale-session actions (focused
        // check): a pending picker result, an open room-tools dialog or a
        // queued after-unlock action must not survive into the new session.
        pickImageCallback = null
        transientDialog?.dismiss()
        transientDialog = null
        synchronized(afterUnlockActions) { afterUnlockActions.clear() }
        retained.pendingShare = null
        retained.feedbackClientId = null
        retained.feedbackSentText = null
        pendingShowMain = false
        // Reset contract: entering Setup discards pushed pages
        // too - an unconsumed Back on SetupScreen falls to closePage(), which
        // must NOT re-show a pre-reset page (old room/page over a new or
        // absent session). Every page-carrying entry bumps the session
        // generation first (endSession/clear), so a re-shown page's guards
        // would reject anyway; discarding makes the contract structural.
        pageStack.clear()
        currentPage = null
        // Nav-state reset: entering Setup from
        // a non-default tab (e.g. sign-out from Settings) otherwise retained
        // that tab, and an unconsumed Back on SetupScreen fell to the
        // tab-switch branch and replaced Setup with main UI over a reset
        // session. Resetting the tab makes Back fall through to the system
        // default instead. Stale-session NAVIGATION only - no auth/data
        // access was proved beyond it.
        currentTab = R.id.nav_chats
        setNavVisible(View.GONE)
        header.visibility = View.GONE
        roomScreen = null
        val setup = SetupScreen(this)
        if (message != null) {
            setup.post {
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        content.removeAllViews()
        content.addView(setup, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun showMain() {
        setNavVisible(View.VISIBLE)
        // No header decision here: showTab below hides the bar for the tab root
        // (the four tabs have no top bar); only openPage/openRoom show it.
        content.removeAllViews()
        tabScreens.clear()
        showTab(R.id.nav_chats)
    }

    /** Enrolled start/enrolment: a failed earlier token deletion is retried first (its completion registers the fresh token); otherwise register now. */
    private fun syncPush() {
        // retryOnStart loads the persisted retry flag and starts (or joins) the deletion; its outcome resyncs from the process (PushTokenDeletion.finish).
        // While a deletion runs, sync is a no-op; otherwise it registers a fresh token.
        PushTokenDeletion.retryOnStart(applicationContext)
        PushRegistration.sync(scope, session, api)
    }

    // Enrollment finished while the app was in the background: show Main on the next resume.
    @Volatile private var pendingShowMain = false

    fun onEnrolled() {
        // Pre-checklist signature: the release renewed features/session
        // before showing main.
        scope.launch {
            try { api.renewOnOpen() }
            catch (e: SessionEndedException) { onSessionEnded(e); return@launch }
            catch (_: Exception) { snack(window.decorView, "Connected. Feature status couldn't refresh yet.") }
            syncPush()
            if (!isForeground) { pendingShowMain = true; return@launch }
            showMain()
            UpdateCheck.checkInBackground(scope)
        }
    }

    fun onSessionEnded(e: SessionEndedException) {
        // Attributed invalidating teardown: a stale response from before
        // sign-out/re-enroll must not tear down the NEW session, and the
        // teardown itself bumps the generation under stateLock so in-flight
        // old-generation responses can no longer restore the cookie.
        if (!session.endSession(e.opGeneration)) return
        api = ApiClient(session)
        showSetup("Session ended. Ask for a new connection link.")
    }

    fun onSignedOut() {
        api = ApiClient(session)
        showSetup(null)
    }

    private fun tabFor(id: Int): Screen = tabScreens.getOrPut(id) {
        when (id) {
            R.id.nav_files -> FilesScreen(this)
            R.id.nav_rules -> RulesScreen(this)
            R.id.nav_settings -> SettingsScreen(this)
            else -> RoomsScreen(this)
        }
    }

    private fun showTab(id: Int) {
        currentTab = id
        currentPage = null
        displayedRoom = null
        pageStack.clear()
        val screen = tabFor(id)
        content.removeAllViews()
        content.addView(screen, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        headerBack.visibility = View.GONE
        // Header search shows on the rooms and
        // files tabs only; the title is the app name on the rooms tab.
        headerSearch.visibility = if (id == R.id.nav_chats || id == R.id.nav_files) View.VISIBLE else View.GONE
        setHeaderMeta(null)
        syncHeader()
        headerTitle.text = when (id) {
            R.id.nav_files -> "Files"
            R.id.nav_rules -> "Rules"
            R.id.nav_settings -> "Settings"
            else -> "HomeRoom"
        }
        screen.onShow()
    }

    // The release persists the open room ("last_room_id") and
    // opens at an event by setting the room anchor before showing the room.
    fun openRoomAt(room: Room, eventId: String) {
        session.setAnchor(room.id, eventId)
        openRoom(room)
    }

    // The release's
    // openRoom pushes the current route first (the same pushRoute openPage and
    // openWaiting use), so Back from a room returns to whatever was beneath it
    // (Waiting, a page, or the tab root). An earlier version cleared
    // the page stack here, which dropped the Waiting route and sent Back to
    // the Chats tab instead.
    fun openRoom(room: Room) {
        session.lastRoomId = room.id
        displayedRoom = room
        val current = content.getChildAt(0) as? Screen
        if (current != null) {
            current.onHide()
            pageStack.addLast(PageState(current, headerTitle.text.toString(), headerBack.visibility, nav.visibility, headerSearch.visibility, roomScreen))
        }
        val screen = RoomScreen(this, room)
        roomScreen = screen
        currentPage = null
        content.removeAllViews()
        content.addView(screen, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        headerBack.visibility = View.VISIBLE
        headerTitle.text = room.name
        setHeaderMeta(room)
        syncHeader()
        // Release: the header search stays visible in a room, scoped to it.
        headerSearch.visibility = View.VISIBLE
        setNavVisible(View.GONE)
        screen.onShow()
    }

    private fun closeRoom() {
        val closing = roomScreen
        roomScreen = null
        displayedRoom = null
        closing?.onHide()
        setHeaderMeta(null)
        setNavVisible(View.VISIBLE)
        showTab(currentTab)
    }

    /** 1.9: member dots + count under the in-room title; hidden everywhere else. */
    private fun setHeaderMeta(room: Room?) {
        if (!::headerMeta.isInitialized) return
        headerMeta.removeAllViews()
        if (room == null) { headerMeta.visibility = View.GONE; return }
        headerMeta.visibility = View.VISIBLE
        headerMeta.contentDescription = "Members: " + room.members.take(6).joinToString(", ") { it.second.ifBlank { it.first } } + (if (room.members.size > 6) ", +" + (room.members.size - 6) + " more" else "")
        for (member in room.members.take(6)) {
            headerMeta.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(personColor(member.first, session.ownerId)) }
            }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { rightMargin = dp(3) })
        }
        val count = room.members.size
        headerMeta.addView(android.widget.TextView(this).apply {
            text = if (count == 1) "1 member" else "$count members"
            textSize = 11f
            setTextColor(C.muted)
            setPadding(dp(5), 0, 0, 0)
        })
    }

    fun cacheRooms(rooms: List<Room>) {
        roomCache = rooms
        tryOpenPendingRoom()
    }

    /** RoomInfoScreen rename: keep the header, the open room and the cached list in step. */
    fun onRoomRenamed(room: Room) {
        roomCache = roomCache.map { if (it.id == room.id) room else it }
        if (displayedRoom?.id == room.id) {
            displayedRoom = room
            if (roomScreen != null && currentPage == null) headerTitle.text = room.name
            else if (currentPage is RoomInfoScreen) headerTitle.text = "Room info"
        }
    }

    /** RoomInfoScreen delete: drop the room, pop the info page and close the room. */
    fun onRoomDeleted(roomId: String) {
        roomCache = roomCache.filterNot { it.id == roomId }
        if (currentPage is RoomInfoScreen) closePage()
        if (displayedRoom?.id == roomId) closeRoom()
        RoomManage.forget(this, session, roomId)
    }

    fun cachedRooms(): List<Room> = roomCache

    private fun startPoller() {
        if (polling) return
        polling = true
        scope.launch {
            while (isActive) {
                delay(4000)
                if (!polling) break
                val screen = roomScreen ?: tabScreens[currentTab]
                screen?.poll()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        polling = false
        // Dialog-window-over-cover: an AlertDialog keeps its own
        // window above the lock overlay, so pause dismisses the registered
        // transient dialog before the cover goes up.
        transientDialog?.dismiss()
        transientDialog = null
        // Every other dialog of this app has its own window above the cover too: with the lock on, close them before the cover goes up.
        if (PrivacyPrefs.locked(this)) DialogRegistry.dismissAll()
        // Capture-under-lock: backgrounding drops the retained
        // backdrop buffers; AppLock.onPause re-locks so the cover - and the
        // capture block - are up before the next resume. The callback review
        // found this call missing: authenticated stayed true across pauses.
        captureSuspended = true
        if (::nav.isInitialized) nav.invalidateBackdrop()
        appLock.onPause()
    }

    override fun onStop() {
        // Background means stopped, not paused: a biometric, permission or picker prompt pauses the activity while it stays visible.
        isForeground = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // The release's onResume applied privacy, gated on the app lock,
        // then resumed
        // content; resumeContent renewed features/session when enrolled.
        captureSuspended = false
        applyPrivacy()
        if (appLock.gate()) return
        refreshNavBackdrop()
        resumeContent()
    }

    // Historical resumeContent: poller, visible screen poll,
    // enrolled renew. Its live-updates/server-bar helpers (startLiveUpdates/
    // updateServerBar) are NOT in this tree.
    // review fix: also invoked from the app-lock unlock callback below -
    // with the lock gate, a locked resume returns before starting the
    // poller/renew, and the previously no-op callback would have stalled them
    // until the next onResume.
    private fun resumeContent() {
        isForeground = true
        if (pendingShowMain && session.enrolled) {
            pendingShowMain = false
            showMain()
            UpdateCheck.checkInBackground(scope)
        }
        startPoller()
        val screen = roomScreen ?: tabScreens[currentTab]
        screen?.poll()
        if (session.enrolled) {
            scope.launch {
                try { api.renewOnOpen() }
                catch (e: SessionEndedException) { onSessionEnded(e) }
                catch (_: Exception) { }
            }
        }
    }

    // Image picking for the profile avatar and
    // outbox draining. Standard activity-result picker; the release's exact
    // picker contract is not verified (registered gap).
    private var pickImageCallback: ((android.net.Uri?) -> Unit)? = null
    private val pickImageLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
            val cb = pickImageCallback; pickImageCallback = null; cb?.invoke(uri)
        }

    fun pickImage(callback: (android.net.Uri?) -> Unit) {
        pickImageCallback = callback
        runCatching { pickImageLauncher.launch("image/*") }.onFailure { pickImageCallback = null; callback(null) }
    }

    // Release parity (K0/A3 case 2 via L.H): the in-room "Attach photo or
    // file" entry opens the picker with */*, not image/*.
    fun pickFile(callback: (android.net.Uri?) -> Unit) {
        pickImageCallback = callback
        runCatching { pickImageLauncher.launch("*/*") }.onFailure { pickImageCallback = null; callback(null) }
    }

    // Save a text document (room export) via SAF.
    private var saveDocumentCallback: ((Boolean) -> Unit)? = null
    private var saveDocumentPayload: String? = null
    private val saveDocumentLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val payload = saveDocumentPayload; saveDocumentPayload = null
            val cb = saveDocumentCallback; saveDocumentCallback = null
            val ok = if (uri != null && payload != null) runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) } != null
            }.getOrDefault(false) else false
            cb?.invoke(ok)
        }

    fun saveDocument(filename: String, contents: String, mimeType: String = "application/json", done: ((Boolean) -> Unit)? = null) {
        saveDocumentPayload = contents
        saveDocumentCallback = done
        runCatching { saveDocumentLauncher.launch(filename) }.onFailure {
            saveDocumentPayload = null; saveDocumentCallback = null; done?.invoke(false)
        }
    }

    // App lock gate and privacy flags (blur in recents, secret
    // notification previews) applied activity-wide.
    val appLock: AppLock by lazy { AppLock(this) { resumeContent(); drainAfterUnlock() } }

    fun applyPrivacy() {
        if (PrivacyPrefs.hideRecents(this)) {
            window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE)
            // Drop anything captured before the flag went on.
            invalidateNavBackdrop()
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            refreshNavBackdrop()
        }
    }

    fun openMutedRooms() { openPage("Muted rooms", MutedRoomsScreen(this)) }
    // Android 13+ notification permission prompt.
    private val notificationPermissionLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}

    fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            runCatching { notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    fun sendQueued() {
        scope.launch {
            try { Outbox(session).drain(api) }
            catch (e: SessionEndedException) { onSessionEnded(e) }
            catch (_: Exception) {}
        }
    }

    companion object {
        // Foreground flag so push notifications do not duplicate
        // what the poller already shows.
        @Volatile var isForeground: Boolean = false; private set

        // The release notifies the activity when update state
        // changes so the update banner can refresh. The banner UI is not yet
        // present (registered gap); the hook keeps the call surface exact.
        private var updateListener: (() -> Unit)? = null
        fun setUpdateListener(listener: (() -> Unit)?) { updateListener = listener }
        fun onUpdateChanged() { updateListener?.invoke() }
    }
}

/**
 * Width of the floating nav in px: 256dp at normal font, growing with the font
 * scale, never wider than the screen minus 12dp per side, never narrower than
 * 256dp unless the screen itself is narrower (then the full screen width).
 */
internal fun navWidthFor(screenPx:Int, density:Float, fontScale:Float):Int {
    val base=(256*density).toInt()
    val wanted=(base*maxOf(1f,fontScale)).toInt()
    return minOf(wanted,screenPx-(24*density).toInt()).coerceAtLeast(minOf(base,screenPx))
}

/**
 * Height of the floating nav in px: 54dp at normal font, growing past 1.0 by
 * the label's extra line height (10.5sp at ~1.2 line factor) so the labels
 * stay whole at larger system font sizes. The fixed 54dp clipped every label
 * at the capsule bottom at 1.3x (found on the v3-rules-bottom-font13 pixels).
 */
internal fun navHeightFor(density:Float, fontScale:Float):Int {
    val base=(54*density).toInt()
    val extra=(10.5f*1.2f*maxOf(0f,fontScale-1f)*density).toInt()
    return base+extra
}
