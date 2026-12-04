package ir.arnika.fintoagent

/** Public screenshots verify the request list, not the creation form. All candidate
 * form controls are fail-closed hypotheses, never claimed to be Finto selectors. */
data class CorrectionTarget(val key: String, val date: String, val time: String, val action: Action, val reason: String)
data class UiNode(val index: Int, val labels: List<String>, val value: String = "", val clickable: Boolean = false,
                  val editable: Boolean = false, val checkable: Boolean = false, val checked: Boolean = false)
enum class UiOp { CLICK, SET_TEXT, SUBMIT, WAIT, STOP, ACK }
data class UiDecision(val op: UiOp, val index: Int = -1, val value: String = "", val step: String = "")
object BatchRules {
    fun digits(s: String) = s.map { when(it) { in '\u06f0'..'\u06f9' -> '0'+(it-'\u06f0'); in '\u0660'..'\u0669' -> '0'+(it-'\u0660'); else -> it } }.joinToString("")
    private fun norm(s:String) = LearningRules.normalize(digits(s)).replace('\u200e'.toString(), "").replace('\u200f'.toString(), "")
    private fun UiNode.has(names:Set<String>) = labels.any { norm(it) in names }
    private val requestList = setOf("درخواست های من") // official screenshot
    private val listTabs = setOf("تردد ها", "ترددها")
    private val requestNav = setOf("درخواست های من", "کارتابل درخواست ها", "درخواست ها")
    private val newRequest = setOf("درخواست جدید", "ثبت درخواست جدید", "افزودن درخواست")
    private val typePage = setOf("نوع درخواست", "انتخاب نوع درخواست", "درخواست جدید", "ثبت درخواست جدید")
    private val manual = setOf("تردد دستی")
    private val form = setOf("درخواست تردد دستی", "ثبت تردد دستی", "تردد دستی", "درخواست اصلاح تردد")
    private val dates = setOf("تاریخ", "تاریخ تردد", "تاریخ درخواست")
    private val times = setOf("ساعت", "ساعت تردد", "زمان تردد")
    private val reasons = setOf("دلیل", "دلیل درخواست", "توضیحات", "شرح درخواست")
    private val submit = setOf("ثبت درخواست", "ارسال درخواست", "ثبت درخواست تردد دستی")
    private val success = setOf("درخواست تردد دستی با موفقیت ثبت شد", "درخواست اصلاح تردد با موفقیت ثبت شد", "درخواست تردد دستی شما ثبت شد")
    fun acknowledged(nodes: List<UiNode>) = nodes.any { !it.editable && !it.clickable && !it.checkable && it.has(success) }
    fun decide(nodes: List<UiNode>, target: CorrectionTarget, attempted: Boolean): UiDecision {
        fun stop() = UiDecision(UiOp.STOP, step="صفحه یا کنترل نامطمئن؛ ارسال متوقف شد")
        fun title(names:Set<String>) = nodes.any { !it.clickable && !it.editable && !it.checkable && it.has(names) }
        fun unique(names:Set<String>, test:(UiNode)->Boolean) = nodes.filter { it.has(names) && test(it) }.singleOrNull()
        fun click(n:UiNode?, step:String) = if(n==null) stop() else UiDecision(UiOp.CLICK,n.index,step=step)
        if(nodes.any{it.has(setOf("نام کاربری","رمز عبور","ورود به حساب","ورود به سامانه"))}) return stop()
        if(attempted) return if(acknowledged(nodes)) UiDecision(UiOp.ACK) else UiDecision(UiOp.WAIT)
        if(acknowledged(nodes)) return UiDecision(UiOp.WAIT)
        if(title(form)) {
            // Require distinct, explicit date/time/reason fields and both checked-state controls.
            val date=unique(dates){it.editable} ?: return stop()
            val time=unique(times){it.editable} ?: return stop()
            val reason=unique(reasons){it.editable} ?: return stop()
            val entry=unique(setOf("ورود")){it.checkable && it.clickable} ?: return stop()
            val exit=unique(setOf("خروج")){it.checkable && it.clickable} ?: return stop()
            val send=unique(submit){it.clickable && !it.editable && !it.checkable} ?: return stop()
            if(setOf(date.index,time.index,reason.index,entry.index,exit.index,send.index).size!=6) return stop()
            val understood=setOf(date.index,time.index,reason.index,entry.index,exit.index)
            if(nodes.any{(it.editable || it.checkable) && it.index !in understood}) return stop()
            if(nodes.any{it.has(setOf("انتخاب پرسنل","انتخاب کارمند","تردد دستی پروژه","انتخاب پروژه","انتخاب محل کار","انتخاب موقعیت مکانی"))}) return stop()
            if(entry.checked && exit.checked) return stop()
            val wanted=if(target.action==Action.ENTRY)entry else exit
            if(!wanted.checked) return click(wanted,"type")
            // Strict readback: never guess calendar widgets or alter phone clock/location.
            if(norm(date.value)!=norm(target.date)) return UiDecision(UiOp.SET_TEXT,date.index,target.date,"date")
            if(norm(time.value)!=norm(target.time)) return UiDecision(UiOp.SET_TEXT,time.index,target.time,"time")
            if(reason.value!=target.reason) return UiDecision(UiOp.SET_TEXT,reason.index,target.reason,"reason")
            return UiDecision(UiOp.SUBMIT,send.index,step="submit")
        }
        if(title(requestList) && nodes.any{it.has(listTabs)}) return click(unique(newRequest){it.clickable && !it.editable && !it.checkable},"new")
        if(title(typePage)) return click(unique(manual){it.clickable && !it.editable && !it.checkable},"manual")
        // Request navigation, not a generic '+' or a coordinate tap. Never touch login/attendance controls.
        val nav=unique(requestNav){it.clickable && !it.editable && !it.checkable}
        if(nav!=null) return click(nav,"requests")
        if(title(setOf("موقعیت مکانی")) && nodes.any { it.has(setOf("ورود","خروج")) })
            return click(unique(setOf("منو","منوی اصلی")){it.clickable && !it.editable && !it.checkable},"menu")
        return stop()
    }
}
