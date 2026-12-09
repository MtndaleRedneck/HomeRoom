package app.homeroom

import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Room info: delete and rename against faulted servers, local cleanup, and the header tap. */
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class RoomManageTest {
    private val room=Room.from(JSONObject("""{"room_id":"r1","display_name":"Project Alpha","metadata_version":4,"members":[]}"""))
    private fun fixture(test:suspend (MockWebServer,Session,ApiClient)->Unit)=runBlocking {
        val cert=HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val server=MockWebServer();server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(),false);server.start()
        val trust=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val session=Session(RuntimeEnvironment.getApplication());session.clear();session.serverUrl=server.url("/").toString().trimEnd('/');session.cookie="original";session.csrf="csrf";session.sessionId="session"
        val api=ApiClient(session) {it.sslSocketFactory(trust.sslSocketFactory(),trust.trustManager).readTimeout(2,TimeUnit.SECONDS)}
        try {test(server,session,api)}finally {server.shutdown();session.clear()}
    }
    private fun bootstrap(s:MockWebServer) {s.enqueue(MockResponse().setBody("""{"csrf":"csrf","session_id":"session"}"""))}
    private fun json(s:MockWebServer,code:Int,body:String) {s.enqueue(MockResponse().setResponseCode(code).setBody(body))}
    private val listWithRoom="""{"rooms":[{"room_id":"r1","display_name":"Project Alpha"}]}"""
    private val listWithout="""{"rooms":[{"room_id":"r2","display_name":"Other"}]}"""

    @Test fun deleteSuccessSendsConfirmAndVersion()=fixture {s,_,api->
        bootstrap(s);json(s,200,"""{"room_id":"r1","deleted":true,"events_removed":3,"files_removed":0}""")
        assertEquals(DeleteResult.Deleted,RoomManage.delete(api,room))
        s.takeRequest();val req=s.takeRequest()
        assertEquals("/homeroom/v1/owner/rooms/r1/delete",req.path)
        val b=JSONObject(req.body.readUtf8());assertTrue(b.getBoolean("confirm"));assertEquals(4,b.getInt("metadata_version"))
    }
    @Test fun notMemberAndRoomGoneFromListIsDeleted()=fixture {s,_,api->
        bootstrap(s);json(s,403,"""{"error":"not_member"}""");json(s,200,listWithout)
        assertEquals(DeleteResult.Deleted,RoomManage.delete(api,room))
    }
    @Test fun realDenialWhileRoomStillListedIsNotSuccess()=fixture {s,_,api->
        bootstrap(s);json(s,403,"""{"error":"forbidden"}""");json(s,200,listWithRoom)
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
    }
    @Test fun missingRouteOnOldServerIsNotSuccess()=fixture {s,_,api->
        bootstrap(s);json(s,404,"""{"error":"not_found"}""");json(s,200,listWithRoom)
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
    }
    @Test fun refetchFailureAfter404IsNotSuccess()=fixture {s,_,api->
        bootstrap(s);json(s,404,"""{"error":"not_found"}""");json(s,500,"""{"error":"boom"}""")
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
    }
    @Test fun versionConflictIsReportedAndNotRetried()=fixture {s,_,api->
        bootstrap(s);json(s,409,"""{"error":"room_version_conflict"}""")
        assertEquals(DeleteResult.Conflict,RoomManage.delete(api,room))
        assertEquals(2,s.requestCount)
    }
    @Test fun networkFailureIsFailed()=fixture {s,_,api->
        bootstrap(s);s.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
    }
    @Test fun serverErrorIsFailed()=fixture {s,_,api->
        bootstrap(s);json(s,500,"""{"error":"boom"}""")
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
    }
    @Test fun retryAfterSuccessfulDeleteHeals()=fixture {s,_,api->
        // First call: the server deleted the room but the answer was lost. Retry: 403 not_member, room absent from the list.
        bootstrap(s);s.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(DeleteResult.Failed,RoomManage.delete(api,room))
        json(s,403,"""{"error":"not_member"}""");json(s,200,listWithout)
        assertEquals(DeleteResult.Deleted,RoomManage.delete(api,room))
    }
    @Test fun renameUsesServerMetadataVersion()=fixture {s,_,api->
        bootstrap(s);json(s,200,"""{"room_id":"r1","display_name":"Beta","metadata_version":9}""")
        val r=RoomManage.rename(api,room,"Beta") as RenameResult.Saved
        assertEquals("Beta",r.room.name);assertEquals(9,r.room.metadataVersion)
        s.takeRequest();val b=JSONObject(s.takeRequest().body.readUtf8())
        assertEquals("Beta",b.getString("display_name"));assertEquals(4,b.getInt("metadata_version"))
    }
    @Test fun renameAnswerWithoutAServerVersionIsNotInventedSuccess()=fixture {s,_,api->
        bootstrap(s);json(s,200,"""{"room_id":"r1","display_name":"Beta"}""")
        assertTrue(RoomManage.rename(api,room,"Beta") is RenameResult.Failed)
    }
    @Test fun renameConflictAndFailureAreDistinct()=fixture {s,_,api->
        bootstrap(s);json(s,409,"""{"error":"room_version_conflict"}""");json(s,500,"""{"error":"boom"}""")
        assertTrue(RoomManage.rename(api,room,"Beta") is RenameResult.Conflict)
        assertTrue(RoomManage.rename(api,room,"Beta") is RenameResult.Failed)
    }
    @Test fun forgetClearsLocalStateForThatRoomOnly()=fixture {_,session,_->
        val ctx=RuntimeEnvironment.getApplication()
        session.lastRoomId="r1";session.setAnchor("r1","e9");session.saveComposerDraft("r1","half a message")
        session.setAnchor("r2","e5");session.saveComposerDraft("r2","keep me")
        RoomManage.forget(ctx,session,"r1")
        assertNull(session.lastRoomId);assertNull(session.anchor("r1"));assertEquals("",session.composerDraft("r1"))
        assertEquals("e5",session.anchor("r2"));assertEquals("keep me",session.composerDraft("r2"))
    }
    @Test fun capabilityGateFollowsServerFlag()=fixture {_,_,api->
        assertFalse(RoomManage.available(api))
        api.features["owner_room_management"]=true
        assertTrue(RoomManage.available(api))
    }

    private fun field(o:Any,n:String)=o.javaClass.getDeclaredField(n).apply {isAccessible=true}
    @Test fun headerTapOpensRoomInfoOnlyInsideAnOpenRoom() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get();field(a,"polling").setBoolean(a,false)
        a.session.ownerId="owner1";a.session.ownerName="Owner";a.session.serverUrl="https://home-server.example";a.session.sessionId="phone";a.session.cookie="test-cookie"
        val title=field(a,"headerTitle").get(a) as View
        val wrap=title.parent as View
        assertEquals("Room info",wrap.contentDescription)
        wrap.performClick()
        assertNull("no room open: tap does nothing",field(a,"currentPage").get(a))
        a.openRoom(room)
        wrap.performClick()
        val page=field(a,"currentPage").get(a)
        assertTrue("in a room: tap opens Room info",page is RoomInfoScreen)
        wrap.performClick()
        assertSame("on Room info: tap does not stack another page",page,field(a,"currentPage").get(a))
        controller.pause()
    }
}
