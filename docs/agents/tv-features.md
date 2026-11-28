# وكيل tv-features — ميزات نسخة التلفاز (4.7.0-tv)

## ما حلّلته
- `TvUpdater.java` (القديم): يفحص GitHub ويفتح رابط الـAPK في المتصفح فقط؛ رسائله تقول «نسخة السيارة»، وبصمة الملف تُعرض ولا يُتحقق منها.
- `Prayers.java:22` `next()` و`Prayers.java:77` `countdown()`، `HijriEvents.java:52` `hijri()` و`:143` `hijriLabel()` (تتوقع بداية اليوم وتضيف ١٢ ساعة بنفسها) — استُخدمت قراءةً فقط.
- `QuranTvPlayer.java:178` يحترم فقد التركيز المؤقت (`AUDIOFOCUS_LOSS_TRANSIENT` يوقف السورة ثم يستأنفها عند `GAIN`؛ الإذاعة تُعاد من جديد) ⇒ يكفي طلب تركيز مؤقت لإيقاف صوت سارة.
- لا يوجد في الشيفرة أي مصدر صوت للأذان (لا `res/raw` ولا رابط) ⇒ الأذان مرئي + إشعار فقط.
- `ReminderReceiver.java:61` ينبّه «قبل» الصلاة بدقائق؛ و`TvHome.PREF_PRAYER_BANNER` شريط ١٢ ثانية. ميزة الأذان الجديدة مستقلة عنهما (مستقبِل ورمز طلب وقناة مختلفة).
- الخط المضمّن `res/font/ui_regular.ttf` يغطي علامات الرسم العثماني (U+06DF، U+0670، U+0671، U+06E5…) — تحققت بـ fontTools.

## ما بنيته (ملفاتي الجديدة)
| الملف | الدور |
|---|---|
| `SaraTvUi.java` | هوية سارة للشاشة البعيدة: خلفية #120F2B→#3A1A4F مع توهج مرجاني/كوبالتي، بطاقات زجاجية، أزرار D-pad (حلقة ذهبية + تكبير عند التركيز)، حوار زجاجي RTL، أرقام هندية |
| `SaraAyat.java` | ١٩ آية قصيرة كاملة بالرسم العثماني مع السورة ورقم الآية |
| `SaraDream.java` | شاشة التوقف «سكينة» (DreamService) |
| `SaraAdhan.java` | منبّه دقيق عند دخول كل صلاة + إشعار + إعادة الجدولة (إقلاع/تحديث/وقت/منطقة زمنية) |
| `SaraAdhanOverlay.java` | شاشة الأذان الكاملة |
| `TvUpdater.java` (أعيدت كتابته) | OTA كامل |
| `SaraOtaJob.java` / `SaraOtaReceiver.java` | الفحص اليومي (JobScheduler) / نتيجة جلسة التثبيت |
| `SaraTvFeatures.java` | نقاط الدخول التي تستدعيها أسطر الربط |

### ١) «سكينة»
ساعة كبيرة بأرقام هندية (تحترم ١٢/٢٤ ساعة)، اليوم + التاريخ الهجري (أم القرى) + الميلادي، بطاقة زجاجية «الصلاة القادمة» بعدٍّ تنازلي ووقتها، آية تتبدّل كل ٩٠ ث بتلاشٍ هادئ ويُحفظ موضعها. كل دقيقة ينزاح العمود ±٥٪ أفقياً و±٦٪ رأسياً خلال ٤ ث (حماية من الاحتراق). من المغرب إلى الفجر: `setScreenBright(false)` وخلفية أعتم وشفافية ٠٫٥٥. غير تفاعلية: أي زر يوقظ التلفاز.

### ٢) الأذان على التلفاز (اختياري، مطفأ افتراضياً)
عند الوقت تماماً: إن كانت الشاشة تعمل تظهر شاشة كاملة (اسم الصلاة كبير، وقتها، «إن الصلاة كانت على المؤمنين كتاباً موقوتاً»، زر «تم» مركَّز). تُغلق بـ موافق/رجوع/Home/تشغيل-إيقاف، وتلقائياً بعد ٤ دقائق. تطلب `AUDIOFOCUS_GAIN_TRANSIENT` فيتوقف القرآن/الإذاعة ثم يستأنف عند الإغلاق (يُعطَّل بخيار). لا يوقظ التلفاز من الاستعداد أبداً (فحص `isInteractive`). التشغيل المباشر يعمل حين تكون سارة في الواجهة (وهي المشغّل)، وإلا عبر `fullScreenIntent` في الإشعار. تأخر المنبّه أكثر من ١٠ دقائق ⇒ لا يُعرض.

### ٣) OTA للتلفاز
- إصدارات GitHub التي يحمل وسمها `-tv` فقط (يُتجاهل المسودّات وما قبل الإصدار)، يفضَّل أصل APK يحمل اسمه `tv`.
- مهمة يومية (`NETWORK_TYPE_UNMETERED`، دائمة عبر الإقلاع) تفحص وتنزّل وتتحقق ثم تُشعر؛ عند العودة للرئيسية حوار «تحديث جاهز» (مرة لكل تشغيل، «لاحقاً» يؤجّل ٢٤ س).
- قبل التثبيت (وتُعاد عند التثبيت): SHA-256 للملف = `digest` الأصل في GitHub (إن غاب الـdigest يُرفض التحديث)، الحزمة `com.example.duohome.tv`، `versionCode` أعلى من المثبّت، وشهادات `getApkContentsSigners` مطابقة للمثبّت (بصمة SHA-256 لكل شهادة)، حجم ≤ ٩٦ م.ب.
- التثبيت بجلسة `PackageInstaller` مع `USER_ACTION_NOT_REQUIRED` على API 31+؛ عند `STATUS_PENDING_USER_ACTION` يُفتح تأكيد النظام ويُترك إشعار احتياطي. إن لم يُسمح «بتثبيت التطبيقات غير المعروفة» يُشرح ذلك ويُفتح الإعداد.
- **مطلوب:** مستودع إصدارات عام (`sultanmatar09-ui/SaraHome` أو مستودع إصدارات عام منفصل) — **لا رموز (tokens) في التطبيق إطلاقاً**؛ ويجب أن يرفع CI الـAPK كأصل إصدار ليولّد GitHub الـdigest.

## أسطر الربط خارج ملكيتي (٣ أسطر)
- `HomeActivity.onCreate` بعد `applyFullscreenWindow();`: `SaraTvFeatures.onHomeCreate(this); // [agent-tv-features] hook`
- `HomeActivity.onResume` بعد `tv.resume()`: `SaraTvFeatures.onHomeResume(this); // [agent-tv-features] hook`
- `SettingsActivity` بعد صف «طريقة الحساب»: `SaraTvFeatures.settings(this, today, prefs); // [agent-tv-features] hook` (يضيف: شاشة الأذان، إيقاف الصوت عند الأذان، التحديث التلقائي — يستخدم `toggle()` ذات الوصول الحزمي).

## XML يدمجه المنسّق في AndroidManifest.xml
```xml
<!-- [agent-tv-features] permissions -->
<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>
<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT"/>
<!-- inside <application> -->
<service android:name=".SaraDream" android:exported="true" android:label="سكينة — سارة هوم"
    android:permission="android.permission.BIND_DREAM_SERVICE">
  <intent-filter><action android:name="android.service.dreams.DreamService"/><category android:name="android.intent.category.DEFAULT"/></intent-filter>
</service>
<activity android:name=".SaraAdhanOverlay" android:exported="false" android:launchMode="singleTask"
    android:taskAffinity="com.example.duohome.tv.adhan" android:excludeFromRecents="true" android:noHistory="true"
    android:screenOrientation="landscape" android:theme="@android:style/Theme.DeviceDefault.NoActionBar.Fullscreen"/>
<receiver android:name=".SaraAdhan" android:exported="false">
  <intent-filter>
    <action android:name="android.intent.action.BOOT_COMPLETED"/>
    <action android:name="android.intent.action.MY_PACKAGE_REPLACED"/>
    <action android:name="android.intent.action.TIME_SET"/>
    <action android:name="android.intent.action.TIMEZONE_CHANGED"/>
  </intent-filter>
</receiver>
<service android:name=".SaraOtaJob" android:exported="false" android:permission="android.permission.BIND_JOB_SERVICE"/>
<receiver android:name=".SaraOtaReceiver" android:exported="false"/>
```
لا حاجة لأي ملف في `res/` (الواجهات برمجية، والنص عربي مضمّن كبقية المشروع). اختياري لاحقاً: `strings.xml` لاسم «سكينة».

## ملاحظات للدمج
- `Backup.java` (ليس لي): استبعد من النسخ الاحتياطي المفاتيح `ota_ready_tag` و`ota_ready_path` و`ota_ready_sha` و`ota_snooze_until` (مسار ملف محلي وحالة لحظية)؛ `ota_auto` و`sara_adhan_*` تُحفظ.
- `SettingsActivity.java:247` (ليس لي) نصّه «لنسخة السيارة» — يُستحسن «لنسخة التلفاز»؛ `TvUpdater.checkNow(Activity, SharedPreferences)` بقي بنفس التوقيع.
- القناة `sara_adhan` بلا صوت (`setSound(null)`) عمداً.

## مقترحات لاحقة (مرتبة بالقيمة ÷ الجهد)
1. **الهاتف كجهاز تحكم عبر QR** (قيمة عالية / جهد متوسط): خادم HTTP محلي صغير (`ServerSocket`) برمز لمرة واحدة يُعرض كـQR؛ صفحة ويب على الهاتف للكتابة بالعربية والبحث في المصحف/الإذاعات بدل لوحة المفاتيح على الشاشة. بلا سحابة.
2. **«الختمة العائلية» على التلفاز** (قيمة عالية / جهد منخفض-متوسط): تقسيم الأجزاء الثلاثين على أفراد الأسرة، بطاقة تقدم في الرئيسية وفي «سكينة»، تذكير بعد العشاء؛ يعيد استعمال ختمة `QuranTvPlayer` الحالية.
3. **صف «قنوات مباشرة»** (قيمة متوسطة-عالية / جهد متوسط): قنوات القرآن والسنة والأخبار عبر `TvContract`/روابط تطبيقات القنوات المثبتة بدل بث روابط غير مرخّصة؛ يعمل بالـD-pad.
4. (لاحقاً) **ملفات عائلية** بقفل للأطفال: جهد أعلى لأنه يلمس الإعدادات كلها.

## المخاطر
- **النص القرآني:** كتبتُ الآيات بالرسم العثماني بعناية، لكن يجب مراجعتها حرفاً حرفاً على مصحف المدينة (مثل Tanzil Uthmani) قبل النشر.
- **التثبيت الصامت:** `USER_ACTION_NOT_REQUIRED` يُحترم فقط إن كانت سارة «مثبّت السجل» لنفسها وأذونها مكتملة؛ أول تحديث بعد التثبيت اليدوي سيطلب غالباً تأكيداً (مُعالج). تدوير مفتاح التوقيع سيُرفض بالتحقق الحالي (عمداً).
- **USE_FULL_SCREEN_INTENT** على API 34+ قد لا يُمنح تلقائياً؛ حينها يظهر الأذان فقط إن كانت سارة في الواجهة، وإلا إشعار.
- طلب تركيز صوتي مؤقت يوقف أيضاً تطبيقات الفيديو الأخرى — لذلك الميزة اختيارية مع خيار منفصل للصوت.
- لم يُترجم شيء فعلياً هنا (لا SDK)؛ فحص الصياغة نجح وواجهات API راجعتها يدوياً.
