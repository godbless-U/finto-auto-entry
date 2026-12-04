import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as N
import ir.arnika.fintoagent.*

fun main(){
    var count=0
    fun test(name:String,block:()->Unit){BatchSession.cancel();SystemClock.now=100000;block();println("PASS $name");count++}
    val one=CorrectionTarget("one","1405/09/10","08:15",Action.ENTRY,"Forgot")
    val two=CorrectionTarget("two","1405/09/11","17:30",Action.EXIT,"Forgot")
    class Fixture(val targets:List<CorrectionTarget> = listOf(one)){
        val store=CorrectionStore().apply{targets.forEach{states[it.key]="DRAFT"}}
        val adapter=CorrectionBatchAdapter(store)
        val date=N().apply{hintText="تاریخ تردد";isEditable=true}
        val time=N().apply{hintText="ساعت تردد";isEditable=true}
        val reason=N().apply{hintText="دلیل درخواست";isEditable=true}
        val entry=N("ورود").apply{isClickable=true;isCheckable=true}
        val exit=N("خروج").apply{isClickable=true;isCheckable=true}
        val send=N("ثبت درخواست").apply{isClickable=true}
        val form=N().apply{children.addAll(listOf(N("درخواست تردد دستی"),date,time,reason,entry,exit,send))}
        val success=N().apply{children.add(N("درخواست تردد دستی با موفقیت ثبت شد"))}
        var root:N?=form
        init{entry.onClick={entry.isChecked=true;exit.isChecked=false};exit.onClick={exit.isChecked=true;entry.isChecked=false};check(BatchSession.begin(targets,206))}
        fun tick(lock:Boolean=false,version:Long=206,delta:Long=1000,fresh:N?=root){SystemClock.now+=delta;adapter.tick(root,!lock,version){fresh}}
        fun fill(t:CorrectionTarget){entry.isChecked=t.action==Action.ENTRY;exit.isChecked=!entry.isChecked;date.text=t.date;time.text=t.time;reason.text=t.reason}
    }
    test("real adapter fills and submits two synthetic forms with separate receipts"){
        val f=Fixture(listOf(one,two));repeat(5){f.tick()};check(f.send.clicks==1);check(f.store.states[one.key]=="REVIEW");f.root=f.success;f.tick();check(f.store.states[one.key]=="UI_ACK");f.root=f.form;f.tick();repeat(5){f.tick()};check(f.send.clicks==2);check(f.store.states[two.key]=="REVIEW");f.root=f.success;f.tick();check(f.store.states[two.key]=="UI_ACK");check(BatchSession.current==null)
    }
    test("locked phone stops without writing or clicking"){val f=Fixture();f.tick(lock=true);check(f.send.clicks==0&&f.date.writes==0);check(BatchSession.current==null)}
    test("version change stops without click"){val f=Fixture();f.fill(one);f.tick(version=207);check(f.send.clicks==0);check(BatchSession.current==null)}
    test("unrelated package never touched"){val f=Fixture();f.root=N(packageName="other.app").apply{children.add(f.send)};f.tick();check(f.send.clicks==0);f.tick(delta=13000);check(BatchSession.current==null)}
    test("password field causes refusal"){val f=Fixture();f.fill(one);f.form.children.add(N().apply{isPassword=true});f.tick();check(f.send.clicks==0)}
    test("fresh window must match before submit"){val f=Fixture();f.fill(one);f.tick(fresh=N(packageName="other.app"));check(f.send.clicks==0);check(f.store.states[one.key]=="DRAFT");check(BatchSession.current==null)}
    test("failure to persist receipt prevents submit"){val f=Fixture();f.fill(one);f.store.saveOK=false;f.tick();check(f.send.clicks==0);check(BatchSession.current==null)}
    test("click failure leaves review receipt and no retries"){val f=Fixture();f.fill(one);f.send.actionResult=false;f.tick();check(f.send.clicks==1);check(f.store.states[one.key]=="REVIEW");f.tick();check(f.send.clicks==1)}
    test("no response after submit stops, never resubmits"){val f=Fixture();f.fill(one);f.tick();repeat(10){f.tick()};check(f.send.clicks==1);f.tick(delta=31000);check(BatchSession.current==null&&f.store.states[one.key]=="REVIEW")}
    test("preexisting success does not submit or acknowledge"){val f=Fixture();f.root=f.success;f.tick();check(f.store.states[one.key]=="DRAFT");f.tick(delta=13000);check(BatchSession.current==null)}
    test("already attempted receipt cannot be sent again"){val f=Fixture();f.fill(one);f.store.states[one.key]="REVIEW";f.tick();check(f.send.clicks==0);check(BatchSession.current==null)}
    test("interruption after submit preserves uncertain receipt"){val f=Fixture();f.fill(one);f.tick();f.adapter.stop("interrupted");check(f.store.states[one.key]=="REVIEW");f.tick();check(f.send.clicks==1)}
    test("unchanged field is not repeatedly written"){val f=Fixture();f.entry.isChecked=true;f.tick();check(f.date.writes==1);f.date.text="wrong";repeat(5){f.tick()};check(f.date.writes==1&&f.send.clicks==0)}
    test("leaving Finto cancels active session"){val f=Fixture();f.tick();f.root=N(packageName="other.app");f.tick();check(BatchSession.current==null&&f.send.clicks==0)}
    println("$count adapter simulation tests passed")
}
