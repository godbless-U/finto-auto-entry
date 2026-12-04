package android.view.accessibility
import android.os.Bundle
/** Minimal deterministic Android test double, not an Android implementation. */
class AccessibilityNodeInfo(var text:CharSequence?=null,var packageName:CharSequence?="ir.finto.attendance") {
    var contentDescription:CharSequence?=null;var hintText:CharSequence?=null;var labeledBy:AccessibilityNodeInfo?=null
    var isVisibleToUser=true;var isEnabled=true;var isPassword=false;var isEditable=false;var isShowingHintText=false
    var isCheckable=false;var isChecked=false;var isClickable=false;var refreshed=true;var actionResult=true
    val children=mutableListOf<AccessibilityNodeInfo>();val childCount get()=children.size
    var clicks=0;var writes=0;var onClick:(()->Unit)?=null
    fun getChild(i:Int)=children.getOrNull(i);fun recycle(){};fun refresh()=refreshed
    fun performAction(a:Int,b:Bundle?=null):Boolean {
        if(a==ACTION_CLICK){clicks++;if(actionResult)onClick?.invoke();return actionResult}
        if(a==ACTION_SET_TEXT){writes++;if(actionResult){text=b?.getCharSequence(ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE);isShowingHintText=false};return actionResult}
        error("Unexpected action $a")
    }
    companion object { const val ACTION_CLICK=16;const val ACTION_SET_TEXT=2097152;const val ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE="ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE";fun obtain(n:AccessibilityNodeInfo)=n }
}
