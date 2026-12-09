package app.homeroom

import android.app.NotificationManager
import android.content.Context
import org.json.JSONObject

/** Outcome of a room delete as the screen must treat it. [Deleted] is only returned when the server said so or a fresh room list no longer has the room. */
enum class DeleteResult { Deleted, Conflict, Failed }

/** Outcome of a rename. [Conflict] means the room changed on the server since it was opened. */
sealed class RenameResult {
    data class Saved(val room: Room) : RenameResult()
    object Conflict : RenameResult()
    object Failed : RenameResult()
}

/** Room info actions, kept out of the screen so the failure handling is testable. */
object RoomManage {
    /** Delete and rename need the owner room management capability; an older server without it shows neither. */
    fun available(api: ApiClient): Boolean = api.hasFeature("owner_room_management")

    /**
     * Delete the room. A 403 or 404 does not prove success on its own: 404 is also what a server without the delete route answers and
     * 403 can be a real denial. So after those two, the room list is fetched again and the room counts as deleted only when it is gone from it.
     * A repeat call after a successful delete lands here too (403 not_member) and heals the same way.
     * [SessionEndedException] is not caught.
     */
    suspend fun delete(api: ApiClient, room: Room): DeleteResult {
        try {
            api.roomMutation(room.id, "delete", JSONObject().put("metadata_version", room.metadataVersion))
            return DeleteResult.Deleted
        } catch (e: SessionEndedException) { throw e
        } catch (e: ApiException) {
            if (e.status == 409) return DeleteResult.Conflict
            if (e.status != 403 && e.status != 404) return DeleteResult.Failed
        } catch (_: Exception) { return DeleteResult.Failed }
        return try {
            val rooms = api.rooms()
            val present = (0 until rooms.length()).any { rooms.optJSONObject(it)?.optString("room_id") == room.id }
            if (present) DeleteResult.Failed else DeleteResult.Deleted
        } catch (e: SessionEndedException) { throw e
        } catch (_: Exception) { DeleteResult.Failed }
    }

    /** Rename. The new metadata_version comes from the server's answer, not from a local +1. */
    suspend fun rename(api: ApiClient, room: Room, name: String): RenameResult {
        return try {
            val out = api.roomMutation(room.id, "rename", JSONObject().put("display_name", name).put("metadata_version", room.metadataVersion))
            // No local guess: without the server's version the next change would carry a stale one, so a bare answer counts as failed.
            if (!out.has("metadata_version")) RenameResult.Failed
            else RenameResult.Saved(room.copy(name = name, metadataVersion = out.getInt("metadata_version")))
        } catch (e: SessionEndedException) { throw e
        } catch (e: ApiException) { if (e.status == 409) RenameResult.Conflict else RenameResult.Failed
        } catch (_: Exception) { RenameResult.Failed }
    }

    /** Everything this phone keeps for a room that no longer exists. */
    fun forget(context: Context, session: Session, roomId: String) {
        if (session.lastRoomId == roomId) session.lastRoomId = null
        session.setAnchor(roomId, null)
        session.saveComposerDraft(roomId, "")
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(roomId, HomeRoomMessagingService.ID_MESSAGES)
    }
}
