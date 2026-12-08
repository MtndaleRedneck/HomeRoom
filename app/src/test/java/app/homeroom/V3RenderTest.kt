package app.homeroom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V3RenderTest {
    private fun field(o:Any,n:String):java.lang.reflect.Field=o.javaClass.getDeclaredField(n).apply {isAccessible=true}
    private fun call(o:Any,n:String)=o.javaClass.getDeclaredMethod(n).apply {isAccessible=true}.invoke(o)
    private fun rooms():List<Room> {
        val members="""[{"actor":"owner1","display_name":"The owner"},{"actor":"ari","display_name":"Ari"},{"actor":"joss","display_name":"Joss"}]"""
        return listOf("Project Alpha","HomeRoom app","Reading","Home","Project Beta","Project Gamma").mapIndexed { i,name ->
            Room.from(JSONObject("""{"room_id":"r$i","display_name":"$name","members":$members,"main_thread_key":"main$i","unread_count":${if(i<2)3-i*2 else 0},"pending_rules_count":${if(i==1)1 else 0},"waiting_count":${if(i==0 || i==2)1 else 0},"muted":${i==3},"first_unread_seq":4,"icon":{"kind":"symbol","glyph":"${name.take(1)}","colour":"${listOf("#FC8613","#2AABEE","#3FBF7F","#7B6CF0","#E5577A","#F0A23C")[i]}"},"waiting":${if(i==0) """[{"waiting_on":"ari","event_id":"e5","since":"2026-11-10T14:14:00Z","notified_at":null,"excerpt":"@Ari check the math too?"}]""" else "[]"},"last_post":{"actor":"${if(i==0)"joss" else if(i==2)"owner1" else "ari"}","seq":${20-i},"own":${i==2},"excerpt":"${listOf("1.8 build is up. Measured the keys.","Review done: 2 must-fix, the rest pass.","Ship it once the new icons are in.","Vendor confirmed: model 1.","Release candidate 3 passes each check.","Checked. On hold until the review.")[i]}","created_at":"2026-11-10T14:12:00Z"}}"""))
        }
    }
    private fun activity():Pair<org.robolectric.android.controller.ActivityController<MainActivity>,MainActivity> {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get();field(a,"polling").setBoolean(a,false)
        a.session.ownerId="owner1";a.session.ownerName="The owner";a.session.serverUrl="https://home-server.example";a.session.sessionId="phone"
        a.cacheRooms(rooms())
        return controller to a
    }
    private fun render(a:MainActivity,screen:Screen,title:String,tab:Int?,name:String,chat:Boolean=false) {
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val content=field(a,"content").get(a) as FrameLayout
        content.removeAllViews();content.addView(screen,FrameLayout.LayoutParams(-1,-1))
        // Match the REAL navigation state exactly, or the preview lies (the 1.11.3 v2
        // previews forced the bar on and were rejected for it): the four tabs have NO top
        // bar; sub-pages and rooms show the shared row (Back tile + 20sp title, the room
        // search tile only in a room). The title's real size comes from onCreate (20sp);
        // never restyle it here.
        val headerShown=chat || tab==null
        (field(a,"header").get(a) as View).visibility=if(headerShown)View.VISIBLE else View.GONE
        (field(a,"headerTitle").get(a) as TextView).text=title
        (field(a,"headerBack").get(a) as View).visibility=if(headerShown)View.VISIBLE else View.GONE
        (field(a,"headerSearch").get(a) as View).visibility=if(chat)View.VISIBLE else View.GONE
        (field(a,"headerMeta").get(a) as View).visibility=View.GONE
        // Drive the ACTUAL production nav (GlassNav, the release
        // layout). selectedItemId is set via the field so the choose callback
        // does not fire and clobber the screen under render.
        val nav=field(a,"nav").get(a) as GlassNav
        val navFade=field(a,"navFade").get(a) as View
        nav.visibility=if(tab==null)View.GONE else View.VISIBLE
        navFade.visibility=nav.visibility
        if(tab!=null){
            field(nav,"selectedItemId").set(nav,tab)
            nav.setBadges(2,2)
            nav.javaClass.getDeclaredMethod("updateSelection").apply{isAccessible=true}.invoke(nav)
            // Actual badge VIEW checks (number + visibility), accessibility
            // content descriptions kept alongside, per partial review.
            val items=field(nav,"items").get(nav) as LinearLayout
            val chatsCell=items.getChildAt(0) as LinearLayout
            val rulesCell=items.getChildAt(1) as LinearLayout // tab order: chats, rules, files, settings
            val settingsCell=items.getChildAt(3) as LinearLayout
            val chatsBadge=chatsCell.findViewWithTag<TextView>("badge")!!
            val rulesBadge=rulesCell.findViewWithTag<TextView>("badge")!!
            val settingsBadge=settingsCell.findViewWithTag<TextView>("badge")!!
            assertEquals("2",chatsBadge.text.toString())
            assertEquals(View.VISIBLE,chatsBadge.visibility)
            assertEquals("2",rulesBadge.text.toString())
            assertEquals(View.VISIBLE,rulesBadge.visibility)
            assertEquals("no update dot without an update",View.GONE,settingsBadge.visibility)
            assertEquals("Rooms, 2",chatsCell.contentDescription) // release label (K0/a2:82): Rooms, Rules, Files, Settings
            assertEquals("Rules, 2",rulesCell.contentDescription)
        }
        frame.setPadding(0,24,0,24)
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        nav.backdropChanged()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        val bitmap=Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("v3-$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun fiveScreensAtReferenceSize() {
        val(c,a)=activity()
        val roster=rooms()
        val rooms=RoomsScreen(a)
        @Suppress("UNCHECKED_CAST") val rows=field(rooms,"rows").get(rooms) as MutableList<Room>
        rows.addAll(roster);field(rooms,"serverTime").set(rooms,"2026-11-10T14:26:00Z")
        (field(rooms,"adapter").get(rooms) as androidx.recyclerview.widget.RecyclerView.Adapter<*>).notifyDataSetChanged()
        render(a,rooms,"HomeRoom",R.id.nav_chats,"rooms")
        val rules=RulesScreen(a);field(rules,"rooms").set(rules,roster)
        field(rules,"scope").set(rules,RuleScope.from(JSONObject("""{"pending_count":2,"rereads":{"owner1":"2026-11-10T13:02:00Z","ari":"2026-11-10T13:00:00Z"},"rules":[{"rule_id":"one","state":"proposed","version":2,"proposed_by":"joss","text":"Measure any size on the owner's phone and post the numbers before changing it."},{"rule_id":"two","state":"proposed","version":1,"proposed_by":"ari","text":"No mail, posts or purchases go out without the owner's yes in the room."},{"rule_id":"three","state":"active","version":3,"proposed_by":"ari","decided_by":"owner1","text":"Ask before changing the plan."}]}""")))
        call(rules,"buildChips");call(rules,"render");render(a,rules,"Rules",R.id.nav_rules,"rules")
        val files=FilesScreen(a);field(files,"rooms").set(files,roster);field(files,"selected").set(files,roster.first())
        @Suppress("UNCHECKED_CAST")val fileList=field(files,"files").get(files) as MutableList<RoomFile>
        fileList.addAll(listOf(RoomFile("apk","alpha-1.8-b215.apk","application/vnd.android.package-archive",25270682,"Joss","2026-11-10T14:12:00Z"),RoomFile("pdf","review-notes-1.8.pdf","application/pdf",188416,"Ari","2026-11-10T13:04:00Z"),RoomFile("link","Release page, build 215","",0,"Joss","2026-11-09T15:00:00Z",kind="link",url="https://example.com")))
        call(files,"buildChips");call(files,"render");render(a,files,"Files",R.id.nav_files,"files")
        val settings=SettingsScreen(a);field(settings,"rooms").set(settings,roster);field(settings,"devicesLoaded").set(settings,true);field(settings,"devices").set(settings,listOf(OwnerDevice("phone","This phone",null,null),OwnerDevice("browser","Browser",null,"2026-11-09T15:00:00Z")))
        call(settings,"rebuild");render(a,settings,"Settings",R.id.nav_settings,"settings")
        val chat=RoomScreen(a,roster.first())
        @Suppress("UNCHECKED_CAST")val events=field(chat,"events").get(chat) as MutableList<ChatEvent>
        listOf("Build 214 of Project Alpha 1.8 is up: one Recents button, no Search.","Checked it: same signing cert, six files changed. Clean.","@Joss measure the key height on my phone first.","155 px per letter row at the default height. No change needed.","@Ari check the math too?").forEachIndexed {i,body->
            val actor=listOf("joss","ari","owner1","joss","owner1")[i]
            events.add(ChatEvent.from(JSONObject("""{"event_id":"e${i+1}","thread_key":"main0","seq":${i+1},"actor":"$actor","own":${actor=="owner1"},"text":"$body","created_at":"2026-11-10T14:${listOf("00","04","08","10","14")[i]}:00Z","parent_id":${if(i==3)"\"e3\"" else "null"},"mentions":${if(i==2)"[\"joss\"]" else if(i==4)"[\"ari\"]" else "[]"},"assistant_statuses":${if(i==2)"[{\"actor\":\"joss\",\"reply_event_id\":\"e4\",\"notified_at\":null}]" else if(i==4)"[{\"actor\":\"ari\",\"reply_event_id\":null,\"notified_at\":null}]" else "[]"}}""")))
        }
        field(chat,"serverTime").set(chat,"2026-11-10T14:26:00Z");call(chat,"rebuild");render(a,chat,"Project Alpha",null,"chat",true)
        c.pause()
    }
    // 1.7 pixel evidence: a REAL pressed nav cell (DOWN dispatched, sink
    // animation run to rest) drawn with its selection pill and badges.
    @Test fun navPressedStatePreview() {
        val(c,a)=activity()
        // The REAL main shell on the Files tab (not the Connect screen).
        a.javaClass.getDeclaredMethod("showMain").apply {isAccessible=true}.invoke(a)
        // Really open the Files tab (title, header and content), as a tab tap does.
        a.javaClass.getDeclaredMethod("showTab",Int::class.javaPrimitiveType).apply {isAccessible=true}.invoke(a,R.id.nav_files)
        assertEquals("Files tab is showing","Files",(field(a,"headerTitle").get(a) as TextView).text.toString())
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val nav=field(a,"nav").get(a) as GlassNav
        nav.visibility=View.VISIBLE
        nav.setBadges(2,2)
        field(nav,"selectedItemId").set(nav,R.id.nav_files)
        nav.javaClass.getDeclaredMethod("updateSelection").apply{isAccessible=true}.invoke(nav)
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        val items=field(nav,"items").get(nav) as LinearLayout
        val cell=items.getChildAt(2) as View // Files tab
        val down=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,10f,10f,0)
        cell.dispatchTouchEvent(down);down.recycle()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        val bitmap=Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("v3-nav-pressed.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        c.pause()
    }
    // 1.7 pixel evidence: the full Settings screen at 1.3x font, proving the
    // new bottom order (Sign out, Feedback & bugs, Updates last) survives a
    // larger font.
    @Test @Config(sdk=[34],qualifiers="w360dp-h780dp-mdpi",fontScale=1.3f)
    fun settingsAtLargeFont() {
        val(c,a)=activity()
        val settings=SettingsScreen(a);field(settings,"rooms").set(settings,rooms());field(settings,"devicesLoaded").set(settings,true);field(settings,"devices").set(settings,listOf(OwnerDevice("phone","This phone",null,null),OwnerDevice("browser","Browser",null,"2026-11-09T15:00:00Z")))
        call(settings,"rebuild");render(a,settings,"Settings",R.id.nav_settings,"settings-font13")
        c.pause()
    }
    // Settings scrolled to the very BOTTOM: the last card (Updates) must clear the floating nav.
    private fun settingsBottom(name:String) {
        val(c,a)=activity()
        val settings=SettingsScreen(a);field(settings,"rooms").set(settings,rooms());field(settings,"devicesLoaded").set(settings,true);field(settings,"devices").set(settings,listOf(OwnerDevice("phone","This phone",null,null),OwnerDevice("browser","Browser",null,"2026-11-09T15:00:00Z")))
        call(settings,"rebuild");render(a,settings,"Settings",R.id.nav_settings,"tmp-"+name)
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val sv=settings.getChildAt(0) as ScrollView
        val navV=field(a,"nav").get(a) as View
        sv.scrollTo(0,sv.getChildAt(0).height)
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        sv.scrollTo(0,sv.getChildAt(0).height)
        // The glass recaptures its backdrop on the next animation frame after the scroll. Run
        // that frame before drawing, or the preview shows the PRE-scroll backdrop (the stale
        // Privacy row under the nav seen in the earlier bottom previews).
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        // Explicit recapture too: idle alone left a stale pre-scroll backdrop in
        // the capsule on the 1.9 settings content.
        (navV as GlassNav).backdropChanged()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        val col=sv.getChildAt(0) as ViewGroup
        val last=col.getChildAt(col.childCount-1)
        val lastLoc=IntArray(2);last.getLocationInWindow(lastLoc)
        val navLoc=IntArray(2);navV.getLocationInWindow(navLoc)
        assertTrue("last Settings card clears the floating nav when scrolled to bottom: card bottom ${lastLoc[1]+last.height}, nav top ${navLoc[1]}",lastLoc[1]+last.height<=navLoc[1])
        val bitmap=Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("v3-$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        c.pause()
    }
    @Test fun settingsScrolledToBottomClearsNav() = settingsBottom("settings-bottom")
    @Test @Config(sdk=[34],qualifiers="w360dp-h780dp-mdpi",fontScale=1.3f)
    fun settingsScrolledToBottomAtLargeFont() = settingsBottom("settings-bottom-font13")

    // 1.9 review evidence: Rules scrolled to its true bottom clears the
    // floating nav, same contract as Settings.
    @Test fun rulesScrolledToBottomClearsNav() = rulesBottom("rules-bottom")
    @Test @Config(sdk=[34],qualifiers="w360dp-h780dp-mdpi",fontScale=1.3f)
    fun rulesScrolledToBottomAtLargeFont() = rulesBottom("rules-bottom-font13")
    private fun rulesBottom(name:String) {
        val(c,a)=activity()
        val roster=rooms()
        val rules=RulesScreen(a);field(rules,"rooms").set(rules,roster)
        field(rules,"scope").set(rules,RuleScope.from(JSONObject("""{"pending_count":2,"rereads":{"owner1":"2026-11-10T13:02:00Z","ari":"2026-11-10T13:00:00Z"},"rules":[{"rule_id":"one","state":"proposed","version":2,"proposed_by":"joss","text":"Measure any size on the owner's phone and post the numbers before changing it."},{"rule_id":"two","state":"proposed","version":1,"proposed_by":"ari","text":"No mail, posts or purchases go out without the owner's yes in the room."},{"rule_id":"three","state":"active","version":3,"proposed_by":"ari","decided_by":"owner1","text":"Ask before changing the plan."}]}""")))
        call(rules,"buildChips");call(rules,"render");render(a,rules,"Rules",R.id.nav_rules,"tmp-"+name)
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val root=rules.getChildAt(0) as ViewGroup
        val sv=(0 until root.childCount).map(root::getChildAt).filterIsInstance<ScrollView>().first()
        val navV=field(a,"nav").get(a) as View
        sv.scrollTo(0,sv.getChildAt(0).height)
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        sv.scrollTo(0,sv.getChildAt(0).height)
        (navV as GlassNav).backdropChanged()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        val cards=sv.getChildAt(0) as ViewGroup
        val last=cards.getChildAt(cards.childCount-1)
        val lastLoc=IntArray(2);last.getLocationInWindow(lastLoc)
        val navLoc=IntArray(2);navV.getLocationInWindow(navLoc)
        assertTrue("last Rules card clears the floating nav when scrolled to bottom: card bottom ${lastLoc[1]+last.height}, nav top ${navLoc[1]}",lastLoc[1]+last.height<=navLoc[1])
        val bitmap=Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("v3-$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        c.pause()
    }

    // 1.9 review evidence: the real in-room header with the member-dots
    // subtitle, driven through MainActivity.setHeaderMeta with fixture members.
    @Test fun memberHeaderSubtitleEvidence() {
        val(c,a)=activity()
        val roster=rooms()
        val chat=RoomScreen(a,roster.first())
        @Suppress("UNCHECKED_CAST")val events=field(chat,"events").get(chat) as MutableList<ChatEvent>
        events.add(ChatEvent.from(JSONObject("""{"event_id":"e1","thread_key":"main0","seq":1,"actor":"joss","own":false,"text":"Build 214 of Project Alpha 1.8 is up.","created_at":"2026-11-10T14:00:00Z"}""")))
        field(chat,"serverTime").set(chat,"2026-11-10T14:26:00Z");call(chat,"rebuild")
        render(a,chat,"Project Alpha",null,"tmp-member-header",true)
        a.javaClass.getDeclaredMethod("setHeaderMeta",Room::class.java).apply {isAccessible=true}.invoke(a,roster.first())
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        val meta=field(a,"headerMeta").get(a) as View
        assertEquals("member subtitle visible in a room",View.VISIBLE,meta.visibility)
        assertTrue("subtitle shows dots and the count",(meta as ViewGroup).childCount>=2)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        val bitmap=Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("v3-member-header.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        c.pause()
    }

    // MUST: an OWN message carrying a reply quote - light ink on the dark
    // well inside the accent bubble, accent bar. Native render, neutral fixture.
    @Test fun ownQuoteInkEvidence() {
        val(c,a)=activity()
        val roster=rooms()
        val chat=RoomScreen(a,roster.first())
        @Suppress("UNCHECKED_CAST")val events=field(chat,"events").get(chat) as MutableList<ChatEvent>
        events.add(ChatEvent.from(JSONObject("""{"event_id":"e1","thread_key":"main0","seq":1,"actor":"joss","own":false,"text":"Measure the key height on the phone first.","created_at":"2026-11-10T14:00:00Z"}""")))
        events.add(ChatEvent.from(JSONObject("""{"event_id":"e2","thread_key":"main0","seq":2,"actor":"owner1","own":true,"text":"155 px at the default height.","created_at":"2026-11-10T14:04:00Z","parent_id":"e1"}""")))
        field(chat,"serverTime").set(chat,"2026-11-10T14:26:00Z");call(chat,"rebuild")
        render(a,chat,"Project Alpha",null,"ownquote",true)
        c.pause()
    }

    // setup with a FAILED check (Needs attention) gets the danger "!"
    // glyph and danger state word, distinct from a waiting step.
    @Test fun failedSetupEvidence() {
        val(c,a)=activity()
        val setup=SetupScreen(a)
        setup.checklist.checks[SetupStep.LINK]=SetupCheck("Needs attention","The full HTTPS connection link is missing or invalid.","Paste a fresh full link, including the part after #.")
        setup.checklist.checks[SetupStep.SERVER]=SetupCheck("Checking","Waiting for the server to answer.")
        call(setup,"render")
        render(a,setup,"Set up HomeRoom",null,"setup-failed")
        c.pause()
    }
    // Capture-under-lock gate: while FLAG_SECURE or the lock
    // cover is up, the nav must not capture the content column into retained
    // buffers; transitions drop prior buffers and cancel posted runnables.
    @Test fun captureBlockedUnderSecureFlagAndCover() {
        val(c,a)=activity()
        val nav=field(a,"nav").get(a) as GlassNav
        val frame=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        nav.visibility=View.VISIBLE
        frame.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY));frame.layout(0,0,360,780)
        val idle={ org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
        // Baseline: unblocked capture allocates retained buffers.
        nav.backdropChanged();idle()
        assertEquals(1,nav.captureCount)
        assertNotNull(field(nav,"buffers").get(nav))
        // Stale-runnable race: enqueue, then invalidate BEFORE it runs.
        nav.backdropChanged()
        nav.invalidateBackdrop()
        idle()
        assertEquals(1,nav.captureCount)
        assertNull(field(nav,"buffers").get(nav))
        // FLAG_SECURE transition: invalidation drops buffers, capture blocked.
        a.window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE)
        nav.backdropChanged();idle()
        assertEquals(1,nav.captureCount)
        // Unblock: a fresh capture proceeds.
        a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        nav.backdropChanged();idle()
        assertEquals(2,nav.captureCount)
        assertNotNull(field(nav,"buffers").get(nav))
        // Lock cover transition: show() invalidates and blocks capture.
        a.appLock.show()
        assertTrue(a.appLock.coverShowing)
        assertNull(field(nav,"buffers").get(nav))
        nav.backdropChanged();idle()
        assertEquals(2,nav.captureCount)
        c.pause()
    }
    @Test fun backFromWaitingChatReturnsToWaiting() {
        val(c,a)=activity()
        a.openWaiting(null)
        a.openRoom(a.cachedRooms().first())
        a.onBackPressedDispatcher.onBackPressed()
        val content=field(a,"content").get(a) as FrameLayout
        assertTrue(content.getChildAt(0) is WaitingScreen)
        c.pause()
    }
}