import ir.arnika.fintoagent.*
import kotlin.math.abs
import java.time.LocalDate
import java.time.LocalTime

fun main() {
    var passed = 0
    fun test(name: String, run: () -> Unit) { run(); println("PASS $name"); passed++ }
    val f = Fence(0.0, 0.0, 100, 150, 15, 30, 30)
    fun sample(m: Double, time: Long, acc: Double = 10.0, mock: Boolean = false) = Sample(0.0, m / 111194.9266, acc, time, mock)
    fun ev(e: FenceEngine, m: Double, t: Long, acc: Double = 10.0) = e.accept(sample(m,t,acc),t)
    test("distance calculation") { check(abs(FenceEngine.distance(0.0,0.0,0.0,0.001)-111.195)<0.1) }
    test("invalid radius and coordinate rejected") { check(runCatching{f.copy(exit=100)}.isFailure); check(runCatching{f.copy(lat=91.0)}.isFailure) }
    test("entry only after dwell") { val e=FenceEngine(f);check(!ev(e,50.0,1000).stable);check(!ev(e,50.0,10000).stable);check(ev(e,50.0,16000).stable) }
    test("exit only after dwell") { val e=FenceEngine(f);check(!ev(e,180.0,1000).stable);check(!ev(e,180.0,16000).stable);check(ev(e,180.0,31000).stable) }
    test("dead band prevents boundary oscillation") { val e=FenceEngine(f);for(t in 1..8)check(ev(e,120.0,t*5000L).zone==Zone.UNCERTAIN) }
    test("accuracy margin for entry") { val e=FenceEngine(f);check(ev(e,95.0,1000).zone==Zone.UNCERTAIN) }
    test("accuracy margin for exit") { val e=FenceEngine(f);check(ev(e,155.0,1000).zone==Zone.UNCERTAIN) }
    test("bad accuracy resets dwell") { val e=FenceEngine(f);ev(e,50.0,1000);ev(e,50.0,10000);check(ev(e,50.0,15000,90.0).distance==null);check(!ev(e,50.0,21000).stable) }
    test("mock sample rejected") { val e=FenceEngine(f);check(e.accept(sample(0.0,1000,mock=true),1000).distance==null) }
    test("stale and future samples rejected") { val e=FenceEngine(f);check(e.accept(sample(0.0,1000),30000).distance==null);check(e.accept(sample(0.0,30000),1000).distance==null) }
    test("sample gap resets dwell") { val e=FenceEngine(f);ev(e,50.0,1000);check(!ev(e,50.0,45000).stable) }
    test("duplicate sample resets dwell") { val e=FenceEngine(f);ev(e,50.0,1000);check(e.accept(sample(50.0,1000),1001).distance==null) }
    test("zone change restarts dwell") { val e=FenceEngine(f);ev(e,50.0,1000);ev(e,120.0,12000);check(!ev(e,50.0,20000).stable) }
    val inside=Evidence(50.0,Zone.INSIDE,true,1000); val outside=Evidence(180.0,Zone.OUTSIDE,true,1000)
    test("unknown attendance does not act") { check(Rules.action(Attendance.UNKNOWN,inside)==null);check(Rules.action(Attendance.UNKNOWN,outside)==null) }
    test("no duplicate when attendance already matches") { check(Rules.action(Attendance.IN,inside)==null);check(Rules.action(Attendance.OUT,outside)==null) }
    test("valid entry and exit") {check(Rules.action(Attendance.OUT,inside)==Action.ENTRY);check(Rules.action(Attendance.IN,outside)==Action.EXIT)}
    test("unstable location cannot act") {check(Rules.action(Attendance.OUT,inside.copy(stable=false))==null)}
    fun attempt(enabled:Boolean=true, auto:Boolean=true, phase:Phase?=Phase.READY, now:Long=20000, created:Long=10000,evidenceAt:Long=19000,pending:Action?=Action.ENTRY, evidenceAction:Action?=Action.ENTRY)=Rules.canAttempt(enabled,auto,phase,now,created,evidenceAt,pending,evidenceAction)
    test("only active opt-in ready event can act") {check(attempt());check(!attempt(enabled=false));check(!attempt(auto=false));check(!attempt(phase=Phase.REVIEW));check(!attempt(phase=Phase.ATTEMPTED))}
    test("no stale replay or wrong direction") {check(!attempt(now=140001,evidenceAt=139000));check(!attempt(evidenceAt=-1));check(!attempt(evidenceAction=Action.EXIT));check(!attempt(now=40001));check(!attempt(created=20001));check(!attempt(pending=null))}
    test("observed Persian anchor recognized") { check(LearningRules.anchor("موقعيت مکانی"));check(!LearningRules.anchor("ورود به حساب"));check(!LearningRules.anchor("GPS")) }
    test("direction-specific buttons only") { check(LearningRules.button(Action.ENTRY,"ثبت ورود"));check(LearningRules.button(Action.EXIT,"خروج"));check(!LearningRules.button(Action.ENTRY,"ثبت خروج"));check(!LearningRules.button(Action.EXIT,"خروج به محل کار")) }
    test("success requires correct direction and affirmative complete text") { check(LearningRules.success(Action.ENTRY,"ورود با موفقیت ثبت شد!"));check(!LearningRules.success(Action.EXIT,"ورود با موفقیت ثبت شد"));check(!LearningRules.success(Action.ENTRY,"ثبت ورود ناموفق بود"));check(!LearningRules.success(Action.ENTRY,"ورود با موفقیت ثبت نشد"));check(!LearningRules.success(Action.ENTRY,"عملیات موفق")) }
    test("no arbitrary package or empty resource id") { check(LearningRules.resourceId("ir.finto.attendance:id/entry"));check(!LearningRules.resourceId("other.app:id/entry"));check(!LearningRules.resourceId("ir.finto.attendance:id/")) }
    test("localized normalization only in discovery") { check(LearningRules.normalize("  موقعيت\u200cمكاني ")=="موقعیت مکانی"); check(LearningRules.success(Action.EXIT,"ثبت خروج موفقیت‌آمیز بود")) }
    test("physical tracker archives both directions independent of server state") {
        val t = PhysicalTracker(Attendance.OUT); check(t.next(inside)==Action.ENTRY); t.committed(Action.ENTRY)
        check(t.next(inside)==null); check(t.next(outside)==Action.EXIT); t.committed(Action.EXIT); check(t.next(outside)==null)
    }
    test("physical tracker requires stable valid evidence") { val t=PhysicalTracker(Attendance.OUT); check(t.next(inside.copy(stable=false))==null); check(t.next(Evidence(null,Zone.UNCERTAIN,false,1000))==null) }
    test("physical tracker retries local persistence only until committed") { val t=PhysicalTracker(Attendance.OUT); check(t.next(inside)==Action.ENTRY); check(t.next(inside)==Action.ENTRY); t.committed(Action.ENTRY); check(t.next(inside)==null) }
    test("unknown physical baseline does not invent direction") { val t=PhysicalTracker();check(t.next(inside)==null);check(t.next(outside)==null) }
    val today=LocalDate.of(2026,12,4); val day=today.minusDays(1); val day2=today.minusDays(3); val time=LocalTime.of(8,15)
    fun prepare(ds:Collection<LocalDate> = listOf(day,day2), tm:LocalTime?=time, a:Action=Action.ENTRY, reason:String="Forgot to clock in", confirmed:Boolean=true)=CorrectionRules.prepare(ds,tm,a,reason,confirmed,today)
    test("nonconsecutive days sorted, one draft each") { val rows=prepare(listOf(day,day2,day));check(rows.size==2);check(rows.map{it.day}==listOf(day2,day));check(rows.all{it.time==time&&it.action==Action.ENTRY}) }
    test("exit and selected minute retained") { val rows=prepare(a=Action.EXIT,tm=LocalTime.of(17,42,19));check(rows.all{it.action==Action.EXIT&&it.time==LocalTime.of(17,42)}) }
    test("today and future rejected") {check(runCatching{prepare(listOf(today))}.isFailure);check(runCatching{prepare(listOf(day,today.plusDays(1)))}.isFailure)}
    test("missing time or no dates rejected") {check(runCatching{prepare(tm=null)}.isFailure);check(runCatching{prepare(emptyList())}.isFailure)}
    test("reason and attestation required") {check(runCatching{prepare(reason="   ")}.isFailure);check(runCatching{prepare(confirmed=false)}.isFailure);check(runCatching{prepare(reason="x".repeat(501))}.isFailure)}
    test("batch limit") {check(prepare((1..31).map{today.minusDays(it.toLong())}).size==31);check(runCatching{prepare((1..32).map{today.minusDays(it.toLong())})}.isFailure)}
    test("duplicate drafts merged; opposite direction retained") {val rows=prepare();check(CorrectionRules.merge(rows,rows)==rows);check(CorrectionRules.merge(rows,prepare(a=Action.EXIT)).size==4)}
    test("storage capacity guarded") {val rows=(1..500).map{CorrectionDraft(today.minusDays(it.toLong()),time,Action.ENTRY,"reason")};check(CorrectionRules.merge(rows,rows).size==500);check(runCatching{CorrectionRules.merge(rows,prepare(a=Action.EXIT))}.isFailure)}
    val target=CorrectionTarget("test", "1405/09/10", "08:15", Action.ENTRY,"Forgot to clock in")
    fun node(i:Int,label:String,value:String="",click:Boolean=false,edit:Boolean=false,checkable:Boolean=false,checked:Boolean=false)=UiNode(i,listOf(label),value,click,edit,checkable,checked)
    val blank=listOf(node(0,"درخواست تردد دستی"),node(1,"تاریخ تردد",edit=true),node(2,"ساعت تردد",edit=true),node(3,"دلیل درخواست",edit=true),node(4,"ورود",click=true,checkable=true),node(5,"خروج",click=true,checkable=true,checked=true),node(6,"ثبت درخواست",click=true))
    fun decide(nodes:List<UiNode>, a:CorrectionTarget=target,attempted:Boolean=false)=BatchRules.decide(nodes,a,attempted)
    fun field(nodes:List<UiNode>, index:Int,value:String)=nodes.map{if(it.index==index)it.copy(value=value)else it}
    val selectedEntry=blank.map{when(it.index){4->it.copy(checked=true);5->it.copy(checked=false);else->it}}
    val dateSet=field(selectedEntry,1,target.date)
    val timeSet=field(dateSet,2,target.time)
    val filled=field(timeSet,3,target.reason)
    test("preconfigured request list recognized only with unique labelled add control") {check(decide(listOf(node(0,"درخواست های من"),node(1,"تردد ها"),node(2,"درخواست جدید",click=true)))==UiDecision(UiOp.CLICK,2,step="new"))}
    test("unlabelled plus is not clicked") {check(decide(listOf(node(0,"درخواست های من"),node(1,"تردد ها"),node(2,"+",click=true))).op==UiOp.STOP)}
    test("candidate request type page opens only exact manual request") {check(decide(listOf(node(0,"نوع درخواست"),node(1,"تردد دستی",click=true),node(2,"مرخصی",click=true))).index==1)}
    test("correct entry radio chosen over existing exit") {check(decide(blank).index==4);check(decide(blank).step=="type")}
    test("correct exit radio selected for exit target") {check(decide(selectedEntry,target.copy(action=Action.EXIT)).index==5)}
    test("date time reason filled in order with exact target values") {check(decide(selectedEntry)==UiDecision(UiOp.SET_TEXT,1,target.date,"date"));check(decide(dateSet)==UiDecision(UiOp.SET_TEXT,2,target.time,"time"));check(decide(timeSet)==UiDecision(UiOp.SET_TEXT,3,target.reason,"reason"))}
    test("all fields and direction verified before submit") {check(decide(filled)==UiDecision(UiOp.SUBMIT,6,step="submit"))}
    test("Persian and Arabic digits read back correctly") {check(decide(field(field(filled,1,"۱۴۰۵/۰۹/۱۰"),2,"٠٨:١٥")).op==UiOp.SUBMIT)}
    test("wrong date time reason each prevent submission") {check(decide(field(filled,1,"1405/09/11")).step=="date");check(decide(field(filled,2,"08:16")).step=="time");check(decide(field(filled,3,"other")).step=="reason")}
    test("missing date or unknown picker fails closed") {check(decide(filled.filterNot{it.index==1}).op==UiOp.STOP);check(decide(filled.map{if(it.index==1)it.copy(editable=false,clickable=true)else it}).op==UiOp.STOP)}
    test("duplicate fields or submit buttons fail closed") {check(decide(filled+filled[1].copy(index=9)).op==UiOp.STOP);check(decide(filled+filled[6].copy(index=9)).op==UiOp.STOP)}
    test("ambiguous dual checked controls fail closed") {check(decide(filled.map{if(it.index==5)it.copy(checked=true)else it}).op==UiOp.STOP)}
    test("live clock and login controls never submitted by correction engine") {check(decide(listOf(node(0,"موقعیت مکانی"),node(1,"ورود",click=true))).op==UiOp.STOP);check(decide(filled+node(10,"رمز عبور")).op==UiOp.STOP)}
    test("unrecognized or generic success cannot acknowledge") {check(decide(listOf(node(0,"عملیات موفق")),attempted=true).op==UiOp.WAIT);check(decide(listOf(node(0,"درخواست تردد دستی ثبت نشد")),attempted=true).op==UiOp.WAIT)}
    test("specific acknowledgement accepted only after attempt") {val n=listOf(node(0,"درخواست تردد دستی با موفقیت ثبت شد"));check(decide(n,attempted=true).op==UiOp.ACK);check(decide(n).op==UiOp.WAIT);check(decide(listOf(node(0,"درخواست تردد دستی با موفقیت ثبت شد",edit=true)),attempted=true).op==UiOp.WAIT)}
    test("after submit no repeated click even if form unchanged") {check(decide(filled,attempted=true).op==UiOp.WAIT)}
    test("additional unknown controls or project forms prevent submission") {check(decide(filled+node(10,"انتخاب پروژه",click=true)).op==UiOp.STOP);check(decide(filled+node(10,"unknown",edit=true)).op==UiOp.STOP)}
    println("$passed tests passed")
}
