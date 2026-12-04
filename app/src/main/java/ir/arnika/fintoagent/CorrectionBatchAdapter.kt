package ir.arnika.fintoagent

import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Narrow provisional adapter. No coordinates, credential collection, GPS overrides,
 * or bypass of Finto approval. Only Finto's own visible form may be submitted. */
class CorrectionBatchAdapter(private val store: CorrectionStore) {
    private data class Snapshot(val models: List<UiNode>, val nodes: List<AccessibilityNodeInfo>) {
        fun close() { nodes.forEach { it.recycle() } }
    }
    private fun capture(root: AccessibilityNodeInfo): Snapshot? {
        if(root.packageName?.toString()!=FINTO) return null
        val models=mutableListOf<UiNode>(); val nodes=mutableListOf<AccessibilityNodeInfo>()
        var remaining=400; var incomplete=false
        fun visit(node:AccessibilityNodeInfo,depth:Int) {
            if(--remaining<0 || depth>30) { incomplete=true; return }
            if(node.packageName?.toString()!=FINTO) return
            if(node.isPassword) { incomplete=true; return }
            if(node.isVisibleToUser && node.isEnabled) {
                val labels=mutableListOf<String>()
                // Editable content is never interpreted as a label or navigation command.
                if(!node.isEditable) node.text?.toString()?.let{labels.add(it)}
                node.contentDescription?.toString()?.let{labels.add(it)}
                if(node.isEditable) {
                    node.hintText?.toString()?.let{labels.add(it)}
                    node.labeledBy?.let { label -> try {
                        if(label.packageName?.toString()==FINTO && !label.isPassword && label.isVisibleToUser) label.text?.toString()?.let{labels.add(it)}
                    } finally { label.recycle() } }
                }
                val index=nodes.size
                nodes.add(AccessibilityNodeInfo.obtain(node))
                models.add(UiNode(index,labels.distinct(),if(node.isEditable && !node.isShowingHintText) node.text?.toString().orEmpty() else "",node.isClickable,node.isEditable,node.isCheckable,node.isChecked))
            }
            for(i in 0 until node.childCount) {
                if(remaining<=0) { incomplete=true; break }
                val child=node.getChild(i)?:continue
                try { visit(child,depth+1) } finally { child.recycle() }
            }
        }
        try { visit(root,0) } catch(e:Exception) { incomplete=true }
        if(incomplete) { nodes.forEach{it.recycle()}; return null }
        return Snapshot(models,nodes)
    }
    fun stop(message:String) {
        if(BatchSession.current==null) return
        store.setBatchMessage(message); BatchSession.cancel()
    }
    fun tick(root:AccessibilityNodeInfo?,unlocked:Boolean,version:Long,currentRoot:()->AccessibilityNodeInfo?) {
        val session=BatchSession.current?:return
        val now=SystemClock.elapsedRealtime()
        if(!unlocked || version!=session.version || !Rules.fresh(now,session.start,600_000)) { stop("ارسال متوقف شد: قفل گوشی، تغییر نسخه یا پایان زمان مجاز. موارد اقدام‌شده نیازمند بررسی هستند."); return }
        val target=session.target?:run { stop("پایان ارسال؛ وضعیت هر درخواست را بررسی کنید."); return }
        val timeout=if(session.attempted)30_000L else 12_000L
        if(!Rules.fresh(now,session.lastActionAt,timeout)) { stop("پاسخ یا کنترل معتبر مشاهده نشد؛ ادامه متوقف شد. درخواست با نتیجه نامشخص تکرار نمی‌شود."); return }
        if(now-session.lastActionAt<700) return
        if(root==null) return
        if(root.packageName?.toString()!=FINTO) { if(session.seenFinto) stop("خروج از فینتو؛ ارسال متوقف شد."); return }
        session.seenFinto=true
        val snapshot=capture(root)?:return
        try {
            if(session.awaitingClear) {
                if(BatchRules.acknowledged(snapshot.models)) return
                session.awaitingClear=false; session.lastActionAt=now; return
            }
            val decision=BatchRules.decide(snapshot.models,target,session.attempted)
            if(decision.op==UiOp.WAIT || decision.op==UiOp.STOP) return // allow rendering, then timeout; never guess
            if(decision.op==UiOp.ACK) {
                if(!store.acknowledge(target.key)) { stop("ذخیره نتیجه ناموفق؛ درخواست تکرار نمی‌شود.");return }
                session.index++; session.attempted=false; session.steps.clear(); session.lastActionAt=now
                if(session.target==null) { stop("پیام ثبت درخواست‌های این دسته در رابط فینتو مشاهده شد؛ تأیید مدیر جداگانه است.");return }
                session.awaitingClear=true; store.setBatchMessage("${session.index} از ${session.targets.size} درخواست: پیام ثبت مشاهده شد؛ ادامه ارسال.");return
            }
            if(!session.steps.add(decision.step)) return // a failed or unchanged control is never repeatedly clicked
            // Refresh the *active* window, not a cached node from a previous screen.
            val freshRoot=currentRoot()?:run { stop("صفحه فعال در دسترس نیست");return }
            val check=try { capture(freshRoot) } finally { freshRoot.recycle() }
            if(check==null) { stop("صفحه تغییر کرد؛ ادامه متوقف شد");return }
            try {
                val confirmed=BatchRules.decide(check.models,target,false)
                if(confirmed.op!=decision.op || confirmed.step!=decision.step || confirmed.value!=decision.value) { stop("اطلاعات فرم تغییر کرد؛ ارسال متوقف شد");return }
                val node=check.nodes.getOrNull(confirmed.index)?:run { stop("کنترل معتبر یافت نشد");return }
                if(!node.refresh() || node.packageName?.toString()!=FINTO || !node.isVisibleToUser || !node.isEnabled || node.isPassword) { stop("صفحه تغییر کرد؛ ادامه متوقف شد");return }
                if(BatchSession.current!==session || !store.isPending(target.key)) { stop("پیش‌نویس دیگر قابل ارسال نیست");return }
                if(confirmed.op==UiOp.SUBMIT) {
                    if(!node.isClickable || !store.markAttempted(target.key)) { stop("ذخیره اقدام ناموفق؛ ارسال انجام نشد");return }
                    session.attempted=true; session.lastActionAt=now
                    if(!runCatching{node.performAction(AccessibilityNodeInfo.ACTION_CLICK)}.getOrDefault(false)) stop("پاسخ کلیک نامشخص؛ درخواست نیازمند بررسی است و تکرار نمی‌شود.")
                    return
                }
                val ok=when(confirmed.op) {
                    UiOp.CLICK -> node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    UiOp.SET_TEXT -> node.isEditable && node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,confirmed.value)})
                    else -> false
                }
                session.lastActionAt=now
                if(!ok) stop("کنترل فرم قابل اتوماسیون نبود؛ درخواست ارسال نشد.")
            } finally { check.close() }
        } catch(e:Exception) { stop("خطای رابط فینتو؛ درخواست اقدام‌شده تکرار نمی‌شود.") }
        finally { snapshot.close() }
    }
}
