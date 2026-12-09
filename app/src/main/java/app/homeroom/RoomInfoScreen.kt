package app.homeroom

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Room header tap target: rename the room or delete it for good. Icon change needs a server route that does not exist yet. */
class RoomInfoScreen(context: Context, private var room: Room) : Screen(context) {
    private val body = column(context)
    private var busy = false
    init { body.setPadding(dp(16), 0, dp(16), dp(16)); addView(ScrollView(context).apply { addView(body) }, LayoutParams(-1, -1)) }
    override fun onShow() { render() }
    override fun onAccentChanged() { render() }
    private fun render() {
        body.removeAllViews()
        val card = column(context).apply { background = cardFill(context, 20); setPadding(dp(16), dp(16), dp(16), dp(16)) }
        card.addView(roomIcon(context, room, host.session.serverUrl, 96), LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        card.addView(text(context, room.name, 18f, C.text, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
        body.addView(card, LinearLayout.LayoutParams(-1, -2))
        if (!RoomManage.available(host.api)) {
            body.addView(text(context, "This server does not support renaming or deleting rooms yet.", 14f, C.muted).apply { setPadding(0, dp(14), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        val renameCard = sectionCard(context, "Rename room")
        val nameField = input(context, "Room name").apply { styleField(this, 14); setText(room.name); maxLines = 1 }
        renameCard.addView(nameField, LinearLayout.LayoutParams(-1, -2))
        renameCard.addStacked(button(context, "Save name", true, 14f) { saveName(nameField.text.toString()) }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        body.addView(renameCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        val delete = text(context, "Delete room", 14f, C.dangerText, true).apply {
            gravity = Gravity.CENTER
            background = raisedFill(context, 14)
            pressIn(); focusRing(14)
            setOnClickListener { confirmDelete() }
        }
        body.addView(delete, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
    }
    private fun saveName(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) { snack(this, "Write a name first."); return }
        if (busy) return
        busy = true
        screenScope.launch {
            try {
                when (val r = RoomManage.rename(host.api, room, value)) {
                    is RenameResult.Saved -> {
                        room = r.room
                        host.onRoomRenamed(room)
                        snack(this@RoomInfoScreen, "Name saved.")
                        host.onBackPressedDispatcher.onBackPressed()
                    }
                    RenameResult.Conflict -> snack(this@RoomInfoScreen, "The room changed. Leave the room, open it again and retry.")
                    RenameResult.Failed -> snack(this@RoomInfoScreen, "Couldn't save the name. Try again.")
                }
            }
            catch (e: SessionEndedException) { host.onSessionEnded(e) }
            finally { busy = false }
        }
    }
    private fun confirmDelete() {
        android.app.AlertDialog.Builder(context, R.style.Theme_HomeRoom_Dialog).setTitle("Delete ${room.name}?").setMessage("The room and its messages are deleted for everyone. This can't be undone.").setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
            if (busy) return@setPositiveButton
            busy = true
            screenScope.launch {
                try {
                    when (RoomManage.delete(host.api, room)) {
                        DeleteResult.Deleted -> host.onRoomDeleted(room.id)
                        DeleteResult.Conflict -> { snack(this@RoomInfoScreen, "The room changed. Leave the room, open it again and retry."); busy = false }
                        DeleteResult.Failed -> { snack(this@RoomInfoScreen, "Couldn't delete the room. Try again."); busy = false }
                    }
                }
                catch (e: SessionEndedException) { host.onSessionEnded(e) }
            }
        }.showTracked()
    }
}
