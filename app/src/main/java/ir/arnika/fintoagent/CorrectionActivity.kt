package ir.arnika.fintoagent

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.os.Build
import android.widget.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Date

/** Multi-date real correction requests with local drafts and a guarded experimental UI adapter. */
class CorrectionActivity : Activity() {
    private val locale = ULocale("fa_IR@calendar=persian")
    private val month = Calendar.getInstance(locale)
    private val selected = sortedSetOf<LocalDate>()
    private var time: LocalTime? = null
    private lateinit var store: CorrectionStore
    private lateinit var root: LinearLayout
    private lateinit var days: LinearLayout
    private lateinit var monthTitle: TextView
    private lateinit var selectedLabel: TextView
    private lateinit var next: Button
    private lateinit var type: Spinner
    private lateinit var hour: Button
    private lateinit var reason: EditText
    private lateinit var attestation: CheckBox
    private lateinit var savedList: LinearLayout
    private lateinit var batchStatus: TextView
    private lateinit var observedList: LinearLayout
    private val blue = Color.rgb(18,104,196)
    private val zone get() = ZoneId.systemDefault()
    private val today get() = LocalDate.now(zone)
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun date(cal: Calendar) = Instant.ofEpochMilli(cal.timeInMillis).atZone(zone).toLocalDate()
    private fun formatDay(d: LocalDate): String = SimpleDateFormat("yyyy/MM/dd", locale).format(Date.from(d.atTime(12,0).atZone(zone).toInstant()))
    private fun formatTime(t: LocalTime) = t.format(DateTimeFormatter.ofPattern("HH:mm"))
    private fun text(parent: LinearLayout, value: String, size: Float = 14f): TextView = TextView(this).apply {
        text = value; textSize = size; setTextColor(Color.rgb(37,52,73)); setPadding(dp(4),dp(6),dp(4),dp(6)); parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    private fun button(parent: LinearLayout, value: String, cb: () -> Unit): Button = Button(this).apply {
        text = value; isAllCaps = false; setOnClickListener { cb() }; parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); store = CorrectionStore(this)
        month.timeInMillis = today.atTime(12,0).atZone(zone).toInstant().toEpochMilli(); month.set(Calendar.DAY_OF_MONTH,1)
        savedInstanceState?.let { b ->
            b.getStringArrayList("selected")?.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }?.filter { it.isBefore(today) }?.let { selected.addAll(it) }
            time = b.getString("time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            if(b.containsKey("month")) month.timeInMillis = b.getLong("month")
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(dp(14),dp(12),dp(14),dp(24)) }
        scroll.addView(root); setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 30) scroll.setOnApplyWindowInsetsListener { v, insets ->
            val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); v.setPadding(b.left,b.top,b.right,b.bottom); insets
        }
        button(root,"بازگشت") { finish() }
        text(root,"اصلاح تردد روزهای گذشته",22f).setTextColor(blue)
        text(root,"این فرم درخواست واقعی را ذخیره می‌کند. ارسال خودکار آزمایشی فقط در صورت شناسایی قطعی فرم فینتو انجام می‌شود؛ تأیید مدیر جداگانه است.")
        text(root,"نوع تردد")
        type = Spinner(this).apply { adapter = ArrayAdapter(this@CorrectionActivity,android.R.layout.simple_spinner_dropdown_item,listOf("ورود","خروج")); root.addView(this,LinearLayout.LayoutParams(-1,-2)); setSelection(savedInstanceState?.getInt("type",0) ?: 0) }
        hour = button(root, time?.let { "ساعت: ${formatTime(it)}" } ?: "انتخاب ساعت") {
            val start = time ?: LocalTime.of(8,0)
            TimePickerDialog(this,{ _, h, m -> time = LocalTime.of(h,m); hour.text="ساعت: ${formatTime(time!!)}" },start.hour,start.minute,true).show()
        }
        text(root,"تقویم شمسی (تا ۳۱ روز غیرمتوالی یا متوالی)",16f)
        val nav = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        fun navBtn(label: String, cb: ()->Unit) = Button(this).apply { text=label; isAllCaps=false; textSize=12f; setPadding(0,0,0,0); setOnClickListener { cb() }; nav.addView(this,LinearLayout.LayoutParams(dp(76),-2)) }
        navBtn("ماه قبل") { month.add(Calendar.MONTH,-1); renderCalendar() }
        monthTitle = TextView(this).apply { gravity=Gravity.CENTER; textSize=16f; nav.addView(this,LinearLayout.LayoutParams(0,-2,1f)) }
        next = navBtn("ماه بعد") { month.add(Calendar.MONTH,1); renderCalendar() }
        days = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        selectedLabel = text(root,"")
        button(root,"پاک کردن انتخاب روزها") { selected.clear(); renderCalendar() }
        text(root,"دلیل درخواست")
        reason = EditText(this).apply { hint="مثلاً فراموشی ثبت تردد"; minLines=2; maxLines=4; filters=arrayOf(InputFilter.LengthFilter(500)); setText(savedInstanceState?.getString("reason") ?: ""); root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        attestation = CheckBox(this).apply { text="تأیید می‌کنم زمان‌های انتخابی مطابق حضور واقعی من هستند."; isChecked=savedInstanceState?.getBoolean("confirmed") ?: false; root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        button(root,"بررسی و ذخیره پیش‌نویس‌ها") { prepare() }
        button(root,"ارسال گروهی آزمایشی به فینتو") { prepare(send=true) }
        batchStatus=text(root,store.batchMessage())
        button(root,"توقف ارسال گروهی") { BatchSession.cancel(); store.setBatchMessage("ارسال به درخواست کاربر متوقف شد؛ موارد اقدام‌شده را بررسی کنید."); renderSaved() }
        text(root,"درخواست‌های ذخیره‌شده و وضعیت ارسال",18f).setTextColor(blue)
        button(root,"اشتراک متن درخواست‌ها با مسئول حضور و غیاب") { share() }
        savedList = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        text(root,"مشاهده‌های واقعی GPS (نه ثبت در فینتو)",18f).setTextColor(blue)
        text(root,"آخرین ۳۰ مشاهده؛ برای استفاده از یک زمان واقعی گذشته در فرم، آن را لمس کنید.")
        button(root,"به‌روزرسانی مشاهده‌ها") { renderObserved() }
        observedList = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        renderCalendar(); renderSaved(); renderObserved()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putStringArrayList("selected",ArrayList(selected.map { it.toString() })); outState.putString("time",time?.toString()); outState.putLong("month",month.timeInMillis); outState.putInt("type",type.selectedItemPosition); outState.putString("reason",reason.text.toString()); outState.putBoolean("confirmed",attestation.isChecked)
    }
    private fun renderCalendar() {
        days.removeAllViews()
        monthTitle.text=SimpleDateFormat("MMMM yyyy",locale).format(month.time)
        val later = month.clone() as Calendar; later.add(Calendar.MONTH,1); next.isEnabled = !date(later).isAfter(today)
        fun row() = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; days.addView(this,LinearLayout.LayoutParams(-1,-2)) }
        val header=row(); listOf("ش","ی","د","س","چ","پ","ج").forEach { day -> header.addView(TextView(this).apply { text=day; gravity=Gravity.CENTER },LinearLayout.LayoutParams(0,dp(28),1f)) }
        val offset=month.get(Calendar.DAY_OF_WEEK)%7
        val count=month.getActualMaximum(Calendar.DAY_OF_MONTH)
        var line=row()
        for (i in 0 until ((offset+count+6)/7)*7) {
            if (i>0 && i%7==0) line=row()
            val day=i-offset+1
            if(day !in 1..count) { line.addView(View(this),LinearLayout.LayoutParams(0,dp(45),1f)); continue }
            val c=month.clone() as Calendar; c.set(Calendar.DAY_OF_MONTH,day); val d=date(c)
            val b=Button(this).apply {
                text=day.toString().map { ('۰'.code + (it-'0')).toChar() }.joinToString(""); textSize=13f; isAllCaps=false; minWidth=0; minimumWidth=0; setPadding(0,0,0,0)
                contentDescription=formatDay(d) + if(d in selected) " انتخاب شده" else ""
                isEnabled=d.isBefore(today); backgroundTintList=ColorStateList.valueOf(if(d in selected) blue else Color.rgb(226,235,246)); setTextColor(if(d in selected) Color.WHITE else Color.rgb(37,52,73)); alpha=if(isEnabled) 1f else .38f
                setOnClickListener { if(d in selected) selected.remove(d) else if(selected.size<CorrectionRules.MAX_BATCH) selected.add(d) else toast("حداکثر ۳۱ روز"); renderCalendar() }
            }
            line.addView(b,LinearLayout.LayoutParams(0,dp(45),1f).apply { setMargins(dp(1),0,dp(1),0) })
        }
        selectedLabel.text="${selected.size} روز انتخاب شده" + if(selected.isNotEmpty()) "\n"+selected.joinToString("، "){formatDay(it)} else ""
    }
    override fun onResume() {
        super.onResume()
        if(::savedList.isInitialized) {
            if(BatchSession.current!=null) { BatchSession.cancel(); store.setBatchMessage("بازگشت به ایجنت؛ ارسال متوقف شد. موارد اقدام‌شده را بررسی کنید.") }
            renderSaved()
        }
    }
    private fun prepare(send:Boolean=false) {
        val action=if(type.selectedItemPosition==0)Action.ENTRY else Action.EXIT
        val items=try { CorrectionRules.prepare(selected,time,action,reason.text.toString(),attestation.isChecked,today) } catch(e: IllegalArgumentException) { toast(e.message ?: "اطلاعات نامعتبر"); return }
        val summary=items.joinToString("\n") { "${formatDay(it.day)} | ${it.action.fa()} | ${formatTime(it.time)}" }
        val title=if(send) "تأیید ارسال ${items.size} درخواست واقعی" else "تأیید پیش‌نویس ${items.size} روز"
        val message=summary+"\n\nدلیل: ${items.first().reason}\n\n"+if(send) "این درخواست‌ها از طریق حساب مجاز خودتان و با حفظ تأیید مدیر ارسال می‌شوند. در صورت ناشناخته بودن فرم یا پاسخ نامشخص، ایجنت متوقف می‌شود. از قبل ثبت نشده بودن موارد را بررسی کرده‌ام." else "این موارد فقط روی گوشی ذخیره می‌شوند؛ در فینتو ثبت نشده‌اند."
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton(if(send) "تأیید و ارسال" else "ذخیره") { _,_->
            runCatching { store.save(items) }.onSuccess { n ->
                if(send) startBatch(items) else toast("$n پیش‌نویس جدید ذخیره شد؛ موارد تکراری اضافه نشدند")
                selected.clear(); attestation.isChecked=false; renderCalendar(); renderSaved()
            }.onFailure { toast("ذخیره ناموفق: ${it.message}") }
        }.setNegativeButton("لغو",null).show()
    }
    private fun startBatch(items:List<CorrectionDraft>) {
        if(!FintoAccessibility.available) { toast("سرویس Accessibility ایجنت فعال نیست؛ درخواست‌ها فقط ذخیره شدند."); return }
        if(Store(this).pending?.phase==Phase.ATTEMPTED || LocalLearning.current()!=null) { toast("ابتدا نتیجه تردد یا یادگیری در جریان را بررسی کنید؛ ارسال شروع نشد."); return }
        val version=fintoVersion(this)
        val intent=packageManager.getLaunchIntentForPackage(FINTO)
        if(version<0 || intent==null) { toast("فینتو نصب نیست یا قابل باز کردن نیست.");return }
        val saved=store.drafts().associateBy{it.key}
        val rows=items.filter { store.isPending(it.key) && saved[it.key]==it }
        if(rows.size!=items.size) { toast("برخی درخواست‌ها قبلاً اقدام شده‌اند یا با پیش‌نویس موجود متفاوت‌اند؛ هیچ‌کدام ارسال نشد.");return }
        val targets=rows.map{CorrectionTarget(it.key,BatchRules.digits(formatDay(it.day)),formatTime(it.time),it.action,it.reason)}
        if(!BatchSession.begin(targets,version)) { toast("ارسال دیگری فعال است یا دسته معتبر نیست.");return }
        store.setBatchMessage("در حال اتصال آزمایشی؛ گوشی باز و فینتو در پیش‌زمینه بماند.")
        runCatching{ startActivity(intent) }.onFailure{BatchSession.cancel();store.setBatchMessage("باز کردن فینتو ناموفق؛ هیچ درخواست جدیدی ارسال نشد.");toast("باز کردن فینتو ناموفق")}
    }
    private fun renderSaved() {
        savedList.removeAllViews()
        batchStatus.text=store.batchMessage()
        val items=runCatching { store.drafts() }.getOrElse { toast("خواندن پیش‌نویس‌ها ناموفق بود"); return }
        if(items.isEmpty())text(savedList,"پیش‌نویسی وجود ندارد")
        items.sortedWith(compareByDescending<CorrectionDraft>{it.day}.thenByDescending{it.time}).forEach { d ->
            val receipt=store.receipt(d.key)
            val state=when(receipt){"UI_ACK"->"پیام ثبت درخواست در رابط مشاهده شد / تأیید مدیر نامشخص";"REVIEW"->"اقدام‌شده / نتیجه نامشخص؛ تکرار خودکار ممنوع";else->"محلی / ارسال نشده"}
            text(savedList,"${formatDay(d.day)} | ${d.action.fa()} | ${formatTime(d.time)}\n${d.reason}\nوضعیت: $state")
            if(receipt=="DRAFT") button(savedList,"حذف پیش‌نویس") { AlertDialog.Builder(this).setMessage("این پیش‌نویس محلی حذف شود؟").setPositiveButton("حذف") { _,_-> if(runCatching{store.delete(d.key)}.getOrDefault(false))renderSaved() else toast("حذف ناموفق بود") }.setNegativeButton("لغو",null).show() }
        }
    }
    private fun renderObserved() {
        observedList.removeAllViews()
        val rows=runCatching { store.observations().takeLast(30).asReversed() }.getOrElse { toast("خواندن مشاهده‌ها ناموفق بود"); return }
        if(rows.isEmpty()) text(observedList,"هنوز مشاهده‌ای وجود ندارد")
        rows.forEach { o ->
            val dt=Instant.ofEpochMilli(o.wall).atZone(runCatching { ZoneId.of(o.zoneId) }.getOrDefault(zone))
            button(observedList,"${o.action.fa()} | ${formatDay(dt.toLocalDate())} | ${formatTime(dt.toLocalTime())} | ${if(o.locked) "قفل/صفحه خاموش" else "باز"}") {
                if(!dt.toLocalDate().isBefore(today)) { toast("این فرم برای روزهای گذشته است"); return@button }
                selected.clear(); selected.add(dt.toLocalDate()); time=dt.toLocalTime().withSecond(0).withNano(0); type.setSelection(if(o.action==Action.ENTRY)0 else 1); hour.text="ساعت: ${formatTime(time!!)}"
                month.timeInMillis=dt.toLocalDate().atTime(12,0).atZone(zone).toInstant().toEpochMilli(); month.set(Calendar.DAY_OF_MONTH,1); attestation.isChecked=false; renderCalendar(); toast("زمان مشاهده GPS انتخاب شد؛ صحت درخواست را بررسی و تأیید کنید")
            }
        }
    }
    private fun share() {
        val rows=runCatching { store.drafts().filter{store.isPending(it.key)} }.getOrElse { toast("خواندن پیش‌نویس‌ها ناموفق بود"); return }
        if(rows.isEmpty()) { toast("پیش‌نویسی وجود ندارد"); return }
        val message="درخواست اصلاح تردد (نیازمند بررسی و تأیید)\n\n" + rows.sortedBy { it.day }.joinToString("\n") { "${formatDay(it.day)} | ${it.action.fa()} | ${formatTime(it.time)} | دلیل: ${it.reason}" }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,message),"اشتراک درخواست اصلاح تردد"))
    }
    private fun toast(msg: String) = Toast.makeText(this,msg,Toast.LENGTH_LONG).show()
}
