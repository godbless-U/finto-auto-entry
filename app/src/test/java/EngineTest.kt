import ir.arnika.fintoagent.*
import kotlin.math.abs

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
    println("$passed tests passed")
}
