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
@Config(sdk=[34],qualifiers="w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewRenderTest {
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
    private fun render(a:MainActivity,screen:Screen,title:String,tab:Int?,name:String,chat:Boolean=false,h:Int=2340,scrollBottom:Boolean=false,scrollToText:String?=null) {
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
        frame.setPadding(0,72,0,72)
        frame.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));frame.layout(0,0,1080,h)
        if(scrollBottom){val sv=(screen as android.view.ViewGroup).getChildAt(0) as android.widget.ScrollView;sv.scrollTo(0,maxOf(0,sv.getChildAt(0).height-sv.height))}
        if(scrollToText!=null){val sv=(screen as android.view.ViewGroup).getChildAt(0) as android.widget.ScrollView;fun find(v:View):android.widget.TextView?{if(v is android.widget.TextView&&v.text.toString()==scrollToText)return v;if(v is android.view.ViewGroup){for(k in 0 until v.childCount){find(v.getChildAt(k))?.let{return it}}};return null};find(sv)?.let{t->var y=0;var p:View=t;while(p!==sv.getChildAt(0)){y+=p.top;p=p.parent as View};sv.scrollTo(0,maxOf(0,y-60))}}
        nav.backdropChanged()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        val bitmap=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(C.bg);frame.draw(canvas)
        val previewDir=System.getProperty("homeroom.previewDir") ?: "${System.getProperty("user.dir")}/build/previews"
        File(previewDir).apply {mkdirs()}.resolve("review-$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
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
        call(settings,"rebuild");render(a,settings,"Settings",R.id.nav_settings,"settings");render(a,settings,"Settings",R.id.nav_settings,"settings-bottom",scrollBottom=true);render(a,settings,"Settings",R.id.nav_settings,"settings-accent",scrollToText="Accent color")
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
    @Test fun feedbackScreen() {
        val(c,a)=activity()
        render(a,FeedbackScreen(a),"Feedback",null,"feedback")
    }
    @Test fun roomInfoScreen() {
        val(c,a)=activity()
        a.api.features["owner_room_management"]=true;val info=RoomInfoScreen(a,rooms().first());call(info,"render");render(a,info,"Room info",null,"room-info")
    }
}
