package app.homeroom

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlinx.coroutines.launch

/** What the owner's own picture looks like, shared between Settings and this page. */
object OwnerProfileState {
    @Volatile var avatar:AiAvatar?=null
}

/** Settings > your name card: change what you show up as, and your picture. Both are presentation only. */
class ProfileScreen(context:Context):Screen(context) {
    private val body=column(context)
    private var busy=false
    private var loaded=false
    private var shownName=""
    private var typedName:String?=null
    init {body.setPadding(dp(16),0,dp(16),dp(16));addView(ScrollView(context).apply {addView(body)},LayoutParams(-1,-1))}
    override fun onShow() {
        shownName=host.session.ownerName ?: ""
        render()
        screenScope.launch {
            try {val (name,avatar)=host.api.ownerProfile();shownName=name;OwnerProfileState.avatar=avatar;loaded=true;render()}
            catch(e:SessionEndedException) {host.onSessionEnded(e)}
            catch(_:Exception) {snack(this@ProfileScreen,"Couldn't load your profile.")}
        }
    }
    override fun onAccentChanged() {render()}
    private fun render() {
        body.removeAllViews()
        val card=column(context).apply {background=cardFill(context,20);setPadding(dp(16),dp(16),dp(16),dp(16))}
        // 1.9: square avatar tile with a camera badge
        // on the corner; name field is a pill. Wording kept from 1.8.
        val picWrap=android.widget.FrameLayout(context)
        val pic=Avatars.view(context,screenScope,host.api,shownName.ifBlank {"You"},C.owner,96,OwnerProfileState.avatar,square=true).apply {
            contentDescription="Change your picture";setOnClickListener {host.pickImage {uri -> if(uri!=null) setPicture(uri)}}}
        picWrap.addView(pic,android.widget.FrameLayout.LayoutParams(dp(96),dp(96),Gravity.CENTER))
        val badge=android.widget.FrameLayout(context).apply {
            background=rounded(C.accent,dp(14).toFloat(),C.surface,dp(2).toFloat())
            addView(iconView(context,R.drawable.ic_pencil,C.onAccent,14),android.widget.FrameLayout.LayoutParams(dp(14),dp(14),Gravity.CENTER))
            setOnClickListener {host.pickImage {uri -> if(uri!=null) setPicture(uri)}}
            contentDescription="Change your picture"
        }
        picWrap.addView(badge,android.widget.FrameLayout.LayoutParams(dp(28),dp(28),Gravity.BOTTOM or Gravity.END).apply {rightMargin=dp(-2);bottomMargin=dp(-2)})
        card.addView(picWrap,LinearLayout.LayoutParams(dp(100),dp(100)).apply {gravity=Gravity.CENTER_HORIZONTAL})
        card.addView(text(context,"Change picture",14f,C.accentText,true).apply {gravity=Gravity.CENTER;setPadding(0,dp(12),0,dp(4));setOnClickListener {host.pickImage {uri -> if(uri!=null) setPicture(uri)}}},LinearLayout.LayoutParams(-1,-2))
        if(OwnerProfileState.avatar!=null) card.addView(text(context,"Remove picture",13.5f,C.danger,true).apply {gravity=Gravity.CENTER;setPadding(0,dp(8),0,dp(4));setOnClickListener {setPicture(null)}},LinearLayout.LayoutParams(-1,-2))
        card.addView(text(context,"Name",12f,C.muted,true),LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(16)})
        val name=input(context,"Your name").apply {
            styleField(this,14);setText(typedName ?: shownName);maxLines=1
            addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,d:Int) {}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,d:Int) {}
                override fun afterTextChanged(s:android.text.Editable?) {typedName=s.toString()}
            })
        }
        card.addView(name,LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(8)})
        card.addView(text(context,"This is the name your AIs and rooms show for you. It doesn't change how you sign in.",12f,C.muted),LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(6)})
        card.addStacked(button(context,"Save name",true,14f) {saveName(name.text.toString())},LinearLayout.LayoutParams(-1,dp(48)).apply {topMargin=dp(12)})
        body.addView(card,LinearLayout.LayoutParams(-1,-2))
        // Server card: shows where this phone is connected; changing it signs out first.
        val serverCard=column(context).apply {background=cardFill(context,20);setPadding(dp(16),dp(16),dp(16),dp(16))}
        val serverHost=try {java.net.URI(host.session.serverUrl.orEmpty()).host ?: "HomeRoom"} catch(_:Exception) {"HomeRoom"}
        val serverTitle=text(context,"Server",16f,C.text,true)
        androidx.core.view.ViewCompat.setAccessibilityHeading(serverTitle,true)
        serverCard.addView(serverTitle,LinearLayout.LayoutParams(-1,-2).apply {bottomMargin=dp(10)})
        serverCard.addView(text(context,"Connected to "+serverHost,14f,C.text),LinearLayout.LayoutParams(-1,-2))
        serverCard.addView(text(context,"Changing the server signs this phone out. You connect again with a new connection link from your server's connect page.",12f,C.muted),LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(6)})
        serverCard.addStacked(button(context,"Change server",false,14f) {confirmChangeServer(serverHost)},LinearLayout.LayoutParams(-1,dp(48)).apply {topMargin=dp(12)})
        body.addView(serverCard,LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(14)})
    }
    private fun confirmChangeServer(serverHost:String) {
        android.app.AlertDialog.Builder(context,R.style.Theme_HomeRoom_Dialog).setTitle("Change server?").setMessage("This signs this phone out of "+serverHost+" and erases any unsent staged attachments. To connect again you will need a new connection link from your server's connect page.").setNegativeButton("Cancel",null).setPositiveButton("Sign out") {_,_->
            host.scope.launch {
                host.session.fcmRegisteredToken?.let {token->try {host.api.unregisterPushToken(token)}catch(_:Exception) {}}
                try {host.api.logout()}catch(_:Exception) {}
                PushTokenDeletion.request(host.applicationContext)
                host.session.clear();host.onSignedOut()
            }
        }.showTracked()
    }
    private fun saveName(raw:String) {
        val value=raw.trim()
        if(!validName(value)) {snack(this,"Use 1 to 80 characters, with no line breaks.");return}
        if(busy)return
        busy=true
        screenScope.launch {
            try {
                val saved=host.api.setOwnerName(value)
                shownName=saved;typedName=null;host.session.ownerName=saved
                snack(this@ProfileScreen,"Name saved.");render()
            }
            catch(e:SessionEndedException) {host.onSessionEnded(e)}
            catch(e:ApiException) {snack(this@ProfileScreen,if(e.status==400) "That name can't be used." else "Couldn't save the name.")}
            catch(_:Exception) {snack(this@ProfileScreen,"Couldn't confirm. Check your name before trying again.")}
            finally {busy=false}
        }
    }
    private fun setPicture(uri:android.net.Uri?) {
        if(busy)return
        busy=true
        screenScope.launch {
            try {
                val upload=if(uri==null) null else (Avatars.prepare(context,uri) ?: run {snack(this@ProfileScreen,"That picture can't be used. Try a different one.");busy=false;return@launch})
                OwnerProfileState.avatar=host.api.setOwnerAvatar(upload)
                snack(this@ProfileScreen,if(uri==null) "Picture removed." else "Picture saved.");render()
            }
            catch(e:SessionEndedException) {host.onSessionEnded(e)}
            catch(e:ApiException) {snack(this@ProfileScreen,if(e.code=="bad_avatar") "That picture can't be used. Try a different one." else "Couldn't save the picture.")}
            catch(_:Exception) {snack(this@ProfileScreen,"Couldn't confirm the picture.")}
            finally {busy=false}
        }
    }
    companion object {
        /** 1 to 80 characters after trimming, no control characters. The server checks again. */
        fun validName(v:String):Boolean = v.isNotBlank() && v.trim().length<=80 && v.none {it.isISOControl()}
    }
}