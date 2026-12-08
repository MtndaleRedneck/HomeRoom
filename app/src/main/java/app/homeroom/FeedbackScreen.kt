// RECONSTRUCTED Nov 23, 2026: not original source. Behavior recovered from
// the exact private12 release build (APK sha256
// f6b7e5890377582005618b91ca08d2eaa228fb3163a0bd8ee467ded9d21a0a4d). The
// release organized this UI differently; file layout here is reconstructed
// as a standalone screen. Requires fresh review and tests before any
// release or equivalence claim.
package app.homeroom

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.UUID

/** Settings > Feedback & bugs: compose a report; the preview shows exactly what leaves the phone. */
class FeedbackScreen(context:Context):Screen(context) {
    private var message=""
    companion object {
        // HomeRoom's own private feedback form (responses go to the owner's private sheet).
        const val FORM_URL="https://docs.google.com/forms/d/e/1FAIpQLSc6II7JLbc_kdHX3ELMnIB_YmfN2Trxh-zUbgqG60lzeUFuvg/viewform"
        const val MAX_MESSAGE=1000
        const val ENTRY_MESSAGE="entry.1658269790"
        const val ENTRY_MODEL="entry.490457509"
        const val ENTRY_ANDROID="entry.1177615215"
        const val ENTRY_APP_VERSION="entry.954364603"
        fun phoneModel():String {
            val maker=android.os.Build.MANUFACTURER.orEmpty().trim();val model=android.os.Build.MODEL.orEmpty().trim()
            return if(model.startsWith(maker,true)) model else "$maker $model".trim()
        }
        /** Hard cap on typed text; LengthFilter never splits a surrogate pair, so an emoji at the limit is dropped whole. */
        fun messageFilter():android.text.InputFilter=android.text.InputFilter.LengthFilter(MAX_MESSAGE)
        const val PREVIEW_HEADER="What will be sent:\n"
        /** The exact block shown in the preview. */
        fun previewBlock(msg:String,appVersion:String,android:String,model:String,display:String=""):String {
            val body=if(msg.isBlank()) "(nothing written yet)" else msg.trim()
            return PREVIEW_HEADER+body+"\nApp version "+appVersion+" · Android "+android+" · "+model+(if(display.isEmpty()) "" else "\nDisplay "+display)+"\nNothing else: no name, server or account."
        }
        /** What GitHub body, Copy-adjacent room payload and preview carry: the preview minus its header. */
        fun outgoingText(msg:String,appVersion:String,android:String,model:String,display:String=""):String =
            previewBlock(msg,appVersion,android,model,display).removePrefix(PREVIEW_HEADER).trim()
        fun githubUrl(msg:String,appVersion:String,android:String,model:String,display:String=""):String =
            "https://github.com/MtndaleRedneck/HomeRoom/issues/new?title="+URLEncoder.encode("Feedback","UTF-8")+"&body="+URLEncoder.encode(outgoingText(msg,appVersion,android,model,display),"UTF-8")
        /** Prefilled viewform address. The reply-email entry is left empty on purpose. */
        fun formUrl(message:String,model:String,android:String,appVersion:String):String =
            FORM_URL+"?usp=pp_url&"+ENTRY_MESSAGE+"="+URLEncoder.encode(message,"UTF-8")+"&"+ENTRY_MODEL+"="+URLEncoder.encode(model,"UTF-8")+
                "&"+ENTRY_ANDROID+"="+URLEncoder.encode(android,"UTF-8")+"&"+ENTRY_APP_VERSION+"="+URLEncoder.encode(appVersion,"UTF-8")
    }
    private var editRef:EditText?=null
    /** The typed text, kept across a system recreation (font size, language) by MainActivity. */
    var draft:String
        get()=editRef?.text?.toString().orEmpty()
        set(v) {editRef?.setText(v)}
    init {
        val body=column(context)
        body.setPadding(dp(16),0,dp(16),dp(16))
        addView(ScrollView(context).apply {addView(body)},LayoutParams(-1,-1))
        fun gap()=LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(14)}
        // Same cards as BingeMote's Feedback page: message, what will be sent, GitHub issue, Private form (titles inside the card).
        val messageCard=sectionCard(context)
        body.addView(messageCard,LinearLayout.LayoutParams(-1,-2))
        messageCard.addView(text(context,"Tell us what is on your mind: a bug, an idea, or general feedback. Reports may become public issues on GitHub, so leave out personal details.",12f,C.muted),LinearLayout.LayoutParams(-1,-2).apply {bottomMargin=dp(10)})
        val edit=input(context,"Your message")
        editRef=edit
        edit.minLines=4
        edit.gravity=Gravity.TOP
        styleField(edit,14)
        // TYPE_CLASS_TEXT | TYPE_TEXT_FLAG_MULTI_LINE | TYPE_TEXT_FLAG_CAP_SENTENCES
        edit.inputType=147457
        // Hard cap (MAX_MESSAGE): the field accepts no more than that, typed or pasted, and there is no counter. The preview, GitHub body, form field and the private room all carry exactly the text in the field, so nothing is cut after it is accepted.
        edit.filters=arrayOf(messageFilter())
        messageCard.addView(edit,LinearLayout.LayoutParams(-1,-2))
        val previewCard=sectionCard(context,"What will be sent")
        val preview=text(context,previewOf("").removePrefix(PREVIEW_HEADER),12f,C.muted)
        previewCard.addView(preview,LinearLayout.LayoutParams(-1,-2))
        body.addView(previewCard,gap())
        edit.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
            override fun afterTextChanged(s:Editable) {message=s.toString();preview.text=previewOf(message).removePrefix(PREVIEW_HEADER)}
        })
        val githubCard=sectionCard(context,"GitHub issue")
        githubCard.addView(text(context,"Public and easiest to follow up.",12f,C.muted),LinearLayout.LayoutParams(-1,-2).apply {bottomMargin=dp(10)})
        githubCard.addView(actionButton(context,"Open GitHub issue",true) {openGithubIssue()},LinearLayout.LayoutParams(-1,dp(48)))
        body.addView(githubCard,gap())
        val formCard=sectionCard(context,"Private form")
        formCard.addView(text(context,"No name needed. A reply email is optional.",12f,C.muted),LinearLayout.LayoutParams(-1,-2).apply {bottomMargin=dp(10)})
        formCard.addView(actionButton(context,"Open private form",true) {openForm()},LinearLayout.LayoutParams(-1,dp(48)))
        body.addView(formCard,gap())
        if(host.api.hasFeature("owner_room_management")) {
            val roomCard=sectionCard(context,"Private Feedback room")
            roomCard.addView(actionButton(context,"Send to private Feedback room",true) {send(edit)},LinearLayout.LayoutParams(-1,dp(48)))
            body.addView(roomCard,gap())
        }
    }
    /** The exact block shown in the preview; the server receives it minus the "What will be sent:" header. */
    private fun previewOf(msg:String):String {
        return previewBlock(msg,BuildConfig.VERSION_NAME,android.os.Build.VERSION.RELEASE,phoneModel(),displayInfo())
    }
    /** Screen size, density and font scale, e.g. "1080 x 2340 px · 420 dpi · font 1.0x". */
    private fun displayInfo():String {
        val m=context.resources.displayMetrics
        return "${m.widthPixels} x ${m.heightPixels} px · ${m.densityDpi} dpi · font ${context.resources.configuration.fontScale}x"
    }
    private fun composed():String = outgoingText(message,BuildConfig.VERSION_NAME,android.os.Build.VERSION.RELEASE,phoneModel(),displayInfo())
    private fun guard():Boolean {
        if(message.isBlank()) {snack(this,"Write your message first.");return false}
        return true
    }
    private fun openUrl(url:String) {
        try {host.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
        catch(_:ActivityNotFoundException) {snack(this,"No browser is available.")}
    }
    private fun openGithubIssue() {
        if(!guard())return
        openUrl(githubUrl(message,BuildConfig.VERSION_NAME,android.os.Build.VERSION.RELEASE,phoneModel(),displayInfo()))
    }
    private fun openForm() {
        if(!guard())return
        openUrl(formUrl(message.trim(),phoneModel(),android.os.Build.VERSION.RELEASE,BuildConfig.VERSION_NAME))
    }
    /** One id per report: the same text after an unconfirmed send keeps its id (a retry replays); new text or a confirmed send gets a fresh one. Kept in memory across a recreation. */
    // Policy: text edited after an unconfirmed send is a new report (new id). The failure message already tells the user to check the Feedback room first, since the server has no dedupe we can rely on.
    private fun clientIdFor(text:String):String {
        val r=host.retained
        val kept=r.feedbackClientId
        if(kept!=null && r.feedbackSentText==text)return kept
        return UUID.randomUUID().toString().also {r.feedbackClientId=it;r.feedbackSentText=text}
    }
    private fun send(edit:EditText) {
        if(!guard())return
        val text=composed()
        val sentMessage=message
        val clientId=clientIdFor(text)
        screenScope.launch {
            try {
                host.api.sendFeedback(text,clientId)
                // Only this confirmed report's identity is retired, and the box is cleared only if the user did not edit while it was in flight.
                if(host.retained.feedbackSentText==text) {host.retained.feedbackClientId=null;host.retained.feedbackSentText=null}
                if(message==sentMessage) edit.setText("")
                snack(this@FeedbackScreen,"Saved in your private Feedback room.")
            } catch(e:SessionEndedException) {host.onSessionEnded(e)
            } catch(_:Exception) {snack(this@FeedbackScreen,"Couldn't confirm. Check your Feedback room before trying again.")}
        }
    }
}
