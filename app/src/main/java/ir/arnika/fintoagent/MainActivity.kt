package ir.arnika.fintoagent

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.*
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var history: TextView
    private lateinit var state: TextView
    private lateinit var runButton: Button
    private lateinit var lat: EditText; private lateinit var lon: EditText
    private lateinit var enter: EditText; private lateinit var exit: EditText
    private lateinit var enterDwell: EditText; private lateinit var exitDwell: EditText; private lateinit var accuracy: EditText
    private lateinit var auto: Switch; private lateinit var autoOpen: Switch
    private lateinit var learningStatus: TextView
    private val editable = mutableListOf<View>()
    private val selectors = linkedMapOf<Action, List<EditText>>()
    private val handler = Handler(Looper.getMainLooper())
    private var capture: LocationListener? = null
    private var startRequested = false
    private val refresh = object: Runnable { override fun run() { render(); handler.postDelayed(this, 1500L) } }
    private val blue = Color.rgb(18,104,196)
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun cardBg() = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Color.rgb(220,230,242)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); store = Store(this)
        if (!LocationMonitor.running && store.enabled) {
            store.p.edit().putBoolean("enabled", false).commit(); store.evidence(null)
            if (store.pending != null) store.review("برنامه دوباره اجرا شد؛ وضعیت فینتو را بررسی کنید")
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(Color.rgb(243,247,252)) }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(dp(16),dp(16),dp(16),dp(24)) }
        scroll.addView(body); setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 30) scroll.setOnApplyWindowInsetsListener { v, insets ->
            val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); v.setPadding(b.left,b.top,b.right,b.bottom); insets
        }
        label(body, "Finto Smart Agent", 25, true, blue)
        label(body, "پایش آفلاین موقعیت • نسخه آزمایشی ۰٫۳", 14)
        val dash = card("کنترل ایجنت")
        status = label(dash, "", 16, true)
        state = label(dash, "", 14)
        runButton = button(dash, "فعال‌سازی") { toggle() }
        button(dash, "باز کردن فینتو") { openFinto() }
        button(dash, "همگام‌سازی دستی وضعیت با فینتو") { chooseState() }
        label(dash,"ابتدا وضعیت واقعی ورود/خروج خود را در فینتو بررسی و همگام کنید. بدون آن هیچ ترددی ارسال نمی‌شود.",13)
        button(dash,"درخواست اصلاح تردد روزهای گذشته و مشاهده GPS") { startActivity(Intent(this, CorrectionActivity::class.java)) }
        label(dash,"ثبت GPS هنگام قفل بودن محلی است؛ ارسال نهایی بدون رابط رسمی فینتو امکان‌پذیر نیست.",13)
        val zone = card("۱. محدوده شرکت")
        lat = field(zone,"عرض جغرافیایی (Latitude)",store.p.getString("lat","")!!, true)
        lon = field(zone,"طول جغرافیایی (Longitude)",store.p.getString("lon","")!!, true)
        editable += button(zone,"ثبت مکان فعلی به‌عنوان مرکز شرکت") { captureCenter() }
        enter = field(zone,"شعاع ورود (متر)",store.p.getInt("enter",100).toString(),true)
        exit = field(zone,"شعاع خروج (متر)",store.p.getInt("exit",150).toString(),true)
        enterDwell = field(zone,"حداقل حضور برای ورود (ثانیه)",store.p.getInt("enterDwell",15).toString(),true)
        exitDwell = field(zone,"حداقل فاصله برای خروج (ثانیه)",store.p.getInt("exitDwell",30).toString(),true)
        accuracy = field(zone,"حداکثر خطای GPS (متر)",store.p.getInt("maxAccuracy",30).toString(),true)
        label(zone,"شعاع خروج باید حداقل ۲۰ متر بیشتر از ورود باشد. محاسبه با لحاظ خطای GPS انجام می‌شود.",13)
        val settings = card("۲. اتصال به فینتو")
        label(settings,"بسته هدف: $FINTO",13)
        label(settings,"حالت پیش‌فرض: فقط تشخیص و اعلان. ثبت خودکار فقط با مجوز شرکت، فعال‌سازی Accessibility و شناسایی دقیق عناصر صفحه ممکن است.",14)
        auto = Switch(this).apply { text="فشردن خودکار دکمه فینتو (آزمایشی)"; isChecked=store.auto; textSize=15f }; settings.addView(auto); editable += auto
        autoOpen = Switch(this).apply { text="تلاش برای باز کردن فینتو هنگام رویداد (فقط گوشی باز)"; isChecked=store.autoOpen; textSize=14f }; settings.addView(autoOpen); editable += autoOpen
        button(settings,"تنظیمات Accessibility اندروید") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        learningStatus = label(settings, "", 13, true, blue)
        editable += button(settings,"یادگیری ورود از فینتو") { beginLearning(Action.ENTRY) }
        editable += button(settings,"یادگیری خروج از فینتو") { beginLearning(Action.EXIT) }
        button(settings,"توقف یادگیری") { LocalLearning.cancel(); render() }
        label(settings,"یادگیری فقط مشاهده می‌کند؛ تردد واقعی را خودتان یک بار انجام دهید. هیچ تصویری یا رمز عبوری ذخیره نمی‌شود.",13)
        label(settings,"سرویس فقط رویدادهای بسته فینتو را دریافت می‌کند. رمز، عکس صفحه و اطلاعات دیگر برنامه‌ها را ذخیره نمی‌کند. اگر رابط فینتو قابل شناسایی نباشد، اقدام نمی‌کند.",13)
        val details = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE }; settings.addView(details)
        button(settings,"نمایش / مخفی کردن تنظیمات فنی اتصال") { details.visibility=if(details.visibility==View.VISIBLE) View.GONE else View.VISIBLE }
        for (a in Action.values()) {
            val s=store.selector(a); label(details,"تنظیمات ${a.fa()}",16,true,blue)
            selectors[a] = listOf(field(details,"متن ثابت صفحه ثبت تردد",s.anchor),field(details,"Resource ID کامل دکمه",s.id),field(details,"متن دقیق دکمه",s.label),field(details,"متن دقیق تأیید موفقیت ${a.fa()}",s.success)).onEach { editable.remove(it); it.isEnabled=false }
        }
        editable += button(settings,"ذخیره تنظیمات") { saveSettings() }
        val logs=card("۳. تاریخچه محلی")
        label(logs,"حداکثر ۱۰۰ رویداد، بدون ذخیره مسیر حرکت",13)
        history=label(logs,"",13)
        button(logs,"پاک کردن تاریخچه محلی") { AlertDialog.Builder(this).setMessage("تاریخچه فقط از این ایجنت حذف شود؟").setPositiveButton("حذف") { _,_->store.p.edit().remove("log").apply(); render() }.setNegativeButton("لغو",null).show() }
        render()
    }
    private fun card(title: String): LinearLayout = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(12),dp(14),dp(12)); background=cardBg()
        body.addView(this,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) }); label(this,title,18,true,blue)
    }
    private fun label(parent: LinearLayout, text:String, size:Int=14, bold:Boolean=false, color:Int=Color.rgb(37,52,73)):TextView = TextView(this).apply {
        this.text=text; textSize=size.toFloat(); setTextColor(color); if(bold) setTypeface(typeface,Typeface.BOLD); setPadding(0,dp(5),0,dp(5)); parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    private fun button(parent: LinearLayout, text:String, action:()->Unit):Button = Button(this).apply { this.text=text; isAllCaps=false; setOnClickListener{action()}; parent.addView(this,LinearLayout.LayoutParams(-1,-2)) }
    private fun field(parent:LinearLayout,title:String,value:String,number:Boolean=false):EditText {
        label(parent,title,13); return EditText(this).apply { setText(value); setSingleLine(true); textSize=15f
            inputType=if(number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED else InputType.TYPE_CLASS_TEXT
            if(number) textDirection=View.TEXT_DIRECTION_LTR; parent.addView(this,LinearLayout.LayoutParams(-1,-2)); editable+=this }
    }
    private fun normalized(s:String)=s.trim().map { c -> val d=Character.digit(c,10); if(d>=0) ('0'+d) else if(c=='\u066b') '.' else c }.joinToString("")
    private fun accessibilityEnabled(): Boolean {
        val component=ComponentName(this,FintoAccessibility::class.java)
        return Settings.Secure.getString(contentResolver,Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)?.split(':')?.mapNotNull{ComponentName.unflattenFromString(it)}?.contains(component)==true
    }
    private fun beginLearning(a: Action) {
        if (LocationMonitor.running || startRequested || store.enabled) return
        if (!accessibilityEnabled()) { toast("ابتدا Accessibility ایجنت را فعال کنید"); startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return }
        val v=fintoVersion(this)
        if(v<0){toast("فینتو نصب نیست");return}
        AlertDialog.Builder(this).setTitle("یادگیری ${a.fa()}").setMessage("فقط در نوبت تردد واقعی و مجاز خود ادامه دهید. در فینتو همان دکمه را مثل همیشه بزنید و پیام موفقیت را مشاهده کنید. تا سه دقیقه، ایجنت صرفاً عناصر لازم را مشاهده می‌کند و خودش هیچ کلیکی نمی‌کند.")
            .setPositiveButton("شروع و باز کردن فینتو"){_,_->LocalLearning.begin(a,v);openFinto()}.setNegativeButton("لغو",null).show()
    }
    private fun readSelectors() = selectors.mapValues{(_,v)->Selector(v[0].text.toString().trim(),v[1].text.toString().trim(),v[2].text.toString().trim(),v[3].text.toString().trim())}
    private fun learnedForCurrent(conf: Map<Action, Selector>, version: Long) = version >= 0 && conf.all { (a,s) -> s.validFor(a) && store.learnedVersion(a)==version && store.selector(a)==s }
    private fun saveSettings() {
        if(save()) toast("تنظیمات ذخیره شد")
    }
    private fun save():Boolean {
        if (LocationMonitor.running || startRequested || LocalLearning.current()!=null) { toast("ابتدا یادگیری یا پایش را متوقف کنید"); return false }
        val f=runCatching { Fence(normalized(lat.text.toString()).toDouble(),normalized(lon.text.toString()).toDouble(),normalized(enter.text.toString()).toInt(),normalized(exit.text.toString()).toInt(),normalized(enterDwell.text.toString()).toInt(),normalized(exitDwell.text.toString()).toInt(),normalized(accuracy.text.toString()).toInt()) }.getOrNull()
        if(f==null){toast("مختصات، شعاع‌ها، زمان‌ها و دقت را بررسی کنید");return false}
        val conf=readSelectors()
        val version=fintoVersion(this)
        val changed=conf.any{(a,s)->s!=store.selector(a)}
        val learned=learnedForCurrent(conf,version)
        val trusted=version>=0 && store.profileVersion==version && !changed
        if(auto.isChecked && (!conf.all{(a,s)->s.validFor(a)} || (!learned && !trusted))){toast("برای ثبت خودکار، هر دو جهت را از تردد واقعی در نسخه فعلی فینتو یاد بگیرید؛ تا آن زمان حالت اعلان فعال است");return false}
        val edit=store.p.edit().putString("lat",f.lat.toString()).putString("lon",f.lon.toString()).putInt("enter",f.enter).putInt("exit",f.exit).putInt("enterDwell",f.enterDwell).putInt("exitDwell",f.exitDwell).putInt("maxAccuracy",f.maxAccuracy).putBoolean("auto",auto.isChecked).putBoolean("autoOpen",auto.isChecked&&autoOpen.isChecked)
        edit.putLong("profileVersion", if(auto.isChecked && (learned || trusted)) version else if(changed) -1L else store.profileVersion)
        for((a,s) in conf){if(store.selector(a)!=s)edit.remove("${a.name}LearnedVersion");edit.putString("${a.name}Anchor",s.anchor).putString("${a.name}Id",s.id).putString("${a.name}Label",s.label).putString("${a.name}Success",s.success)}
        return edit.commit()
    }
    private fun toggle(){
        if(LocationMonitor.running || startRequested){store.stop(); stopService(Intent(this,LocationMonitor::class.java)); startRequested=false; getSystemService(NotificationManager::class.java)?.cancel(LocationMonitor.EVENT); render();return}
        if(!save()) return
        if(store.attendance==Attendance.UNKNOWN || store.pending!=null){toast("ابتدا وضعیت واقعی فینتو را همگام کنید"); chooseState(); return}
        if(packageManager.getLaunchIntentForPackage(FINTO)==null){toast("فینتو با شناسه مورد انتظار روی گوشی یافت نشد");return}
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),11);return}
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),12);return}
        if(getSystemService(NotificationManager::class.java)?.areNotificationsEnabled()!=true){toast("اعلان‌های ایجنت را فعال کنید");return}
        if(getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER)!=true){toast("GPS را روشن کنید");startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));return}
        if(store.auto){
            if(!accessibilityEnabled()){toast("ابتدا سرویس Accessibility ایجنت را فعال کنید");return}
            AlertDialog.Builder(this).setTitle("فعال‌سازی ثبت خودکار").setMessage("فقط در صورت مجاز بودن ثبت خودکار طبق مقررات شرکت و فینتو تأیید کنید. این نسخه آزمایشی است؛ نتیجه را در فینتو بررسی کنید. ایجنت موقعیت واقعی را استفاده می‌کند و قفل گوشی را باز نمی‌کند.").setPositiveButton("مجاز است؛ فعال کن"){_,_->startMonitor()}.setNegativeButton("لغو",null).show()
        }else startMonitor()
    }
    private fun startMonitor(){
        if(capture!=null){toast("ابتدا دریافت مختصات را کامل کنید");return}
        store.p.edit().putBoolean("enabled",true).putString("status","در انتظار GPS").commit(); startRequested=true
        try{startForegroundService(Intent(this,LocationMonitor::class.java));handler.postDelayed({startRequested=false;render()},3000L)}catch(_:Exception){startRequested=false;store.stop();toast("سرویس شروع نشد")};render()
    }
    private fun chooseState(){AlertDialog.Builder(this).setTitle("وضعیت واقعی در فینتو").setMessage("فقط پس از مشاهده آخرین وضعیت ثبت‌شده در فینتو انتخاب کنید. این دکمه خودش هیچ ترددی ثبت نمی‌کند.")
        .setPositiveButton("ورود ثبت شده"){_,_->reconcile(Attendance.IN)}.setNegativeButton("خروج ثبت شده"){_,_->reconcile(Attendance.OUT)}.setNeutralButton("لغو",null).show()}
    private fun reconcile(a:Attendance){
        // Force a new GPS dwell and explicit re-activation after manual reconciliation.
        if(LocationMonitor.running || startRequested){store.stop();stopService(Intent(this,LocationMonitor::class.java));startRequested=false}
        store.reconcile(a,"وضعیت واقعی فینتو به‌صورت دستی تأیید شد: ${a.fa()}");getSystemService(NotificationManager::class.java)?.cancel(LocationMonitor.EVENT);render()
    }
    private fun openFinto(){val intent=packageManager.getLaunchIntentForPackage(FINTO);if(intent==null)toast("فینتو نصب نیست یا شناسه متفاوت است") else runCatching{startActivity(intent)}.onFailure{toast("فینتو باز نشد")}}
    private fun captureCenter(){
        if(capture!=null||LocationMonitor.running)return
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),13);return}
        val lm=getSystemService(LocationManager::class.java)?:return
        if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){toast("GPS را روشن کنید");return}
        val listener=object:LocationListener{
            override fun onLocationChanged(l:Location){val mock=if(Build.VERSION.SDK_INT>=31)l.isMock else l.isFromMockProvider
                if(!mock && l.hasAccuracy() && l.accuracy in 0.1f..25f && Rules.fresh(SystemClock.elapsedRealtime(),l.elapsedRealtimeNanos/1_000_000L,20000L)){
                    lat.setText(String.format(Locale.US,"%.7f",l.latitude));lon.setText(String.format(Locale.US,"%.7f",l.longitude));stopCapture();toast("مختصات دریافت شد؛ تنظیمات را ذخیره کنید")}}
            override fun onProviderEnabled(provider:String){}; override fun onProviderDisabled(provider:String){stopCapture()};override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
        }
        capture=listener
        try{lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,listener,Looper.getMainLooper());toast("در انتظار GPS دقیق؛ بهتر است نزدیک فضای باز باشید");handler.postDelayed({if(capture===listener){stopCapture();toast("GPS دقیق دریافت نشد؛ مختصات را دستی وارد کنید")}},45000L)}catch(_:Exception){stopCapture();toast("دریافت موقعیت ممکن نشد")}
    }
    private fun stopCapture(){capture?.let{getSystemService(LocationManager::class.java)?.removeUpdates(it)};capture=null}
    private fun toast(msg:String)=Toast.makeText(this,msg,Toast.LENGTH_LONG).show()
    private fun render(){
        val active=LocationMonitor.running||startRequested
        LocalLearning.current()
        LocalLearning.takeResult()?.let { r ->
            if(r.version==fintoVersion(this)) {
                val s=r.selector
                selectors[r.action]?.zip(listOf(s.anchor,s.id,s.label,s.success))?.forEach{(field,value)->field.setText(value)}
                auto.isChecked=false;autoOpen.isChecked=false
            }
        }
        val version=fintoVersion(this)
        val learnedCount=if(version<0) 0 else Action.values().count{store.learnedVersion(it)==version}
        learningStatus.text="یادگیری اتصال: $learnedCount از ۲ جهت\n${LocalLearning.status}"
        runButton.text=if(active) "غیرفعال‌سازی ایجنت" else "فعال‌سازی ایجنت"
        status.text=if(active) "فعال | ${store.p.getString("status","در انتظار GPS")}" else "غیرفعال"
        status.setTextColor(if(active)Color.rgb(18,125,70)else Color.rgb(96,107,124))
        state.text="آخرین وضعیت همگام‌شده: ${store.attendance.fa()}\n"+(store.pending?.let{"رویداد ${it.action.fa()}: "+when(it.phase){Phase.READY->"در انتظار اقدام";Phase.ATTEMPTED->"در انتظار تأیید فینتو";Phase.REVIEW->"نیازمند بررسی دستی"}}?:"رویداد در انتظار وجود ندارد")
        editable.forEach{it.isEnabled=!active}; history.text=store.p.getString("log","")!!.ifBlank{"هنوز رویدادی وجود ندارد"}
    }
    override fun onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh)}
    override fun onPause(){handler.removeCallbacks(refresh);stopCapture();super.onPause()}
    override fun onDestroy(){handler.removeCallbacksAndMessages(null);stopCapture();super.onDestroy()}
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode in 11..13)toast("در صورت اعطای مجوز، دوباره دکمه موردنظر را بزنید")}
}
