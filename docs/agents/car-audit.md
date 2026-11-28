# car-audit — تدقيق ثابت وإصلاحات موثوقية (إصدار السيارة)

الفرع: `audit` · الأساس: 4.7.0-car · لا ملفات خارج ملكيتي ما عدا ملف جديد واحد: `Net.java`.

## ما حلّلته
Matches, MatchPage, Standings, TeamStanding, SportsDay, NewsFeed, NewsPage, NewsSources, NewsVoice, Weather,
PrayerTimes, Prayers, HijriEvents, ReminderReceiver, Backup, RadioStations, TileArt, ArabicText, Folders,
CustomIcons, Fonts, Glyphs. بحثت عن: شبكة/قرص على الخيط الرئيسي، `new Thread`، catch فارغة، مهلات، قراءات
بلا حد، تسرّب اتصالات/مراجع Activity، أخطاء التوقيت والمنطقة الزمنية، المنبهات الدقيقة (Android 12–14+)،
مشاكل bidi، وفنّ البلاطات الإنجليزي.

## النتائج (السطر حسب الأساس قبل التعديل)
1. **قراءة شبكة بلا حد**: `NewsFeed.java:80-95` يمرّر تدفق RSS مباشرة للمحلل بلا سقف حجم.
2. **اقتطاع صامت**: `Matches.java:250-270`, `Weather.java:227/319`, `SportsDay.java:139`, `NewsPage.java:214`
   كانت تقطع الرد عند السقف بصمت فتنتج JSON مكسورًا يُعامل كفشل غامض. خمس نسخ مكررة من نفس كود HttpURLConnection.
   `Weather.download/fetch` لا تفحص رمز الاستجابة.
3. **خيوط خام**: `ReminderReceiver.java:195,358` (`new Thread` داخل `goAsync`).
4. **المنبّه الدقيق**: الفحص `canScheduleExactAlarms()` موجود (85,127,174) لكن مكرر ثلاث مرات ولا يلتقط
   `SecurityException` إن سُحب الإذن بين الفحص والاستدعاء ⇒ يضيع تنبيه الصلاة/المباراة كله.
5. **فحص الطقس**: `ReminderReceiver.java:366` فشل توقع الغبار يُسقط تنبيه المطر أيضًا.
6. **catch فارغة تخفي أعطالًا**: `ReminderReceiver.java:491-504` (منها try فارغ ميت)، `SportsDay.java:108-129`،
   `Folders.java:49` (قيمة مجلدات تالفة ⇒ قائمة فارغة ثم الحفظ التالي يمحوها نهائيًا دون أي أثر)، `Matches.java:470,492`،
   `HijriEvents.java:63,116,151`، `TileArt.java:125,179,239`، `NewsVoice.java:45`، `MatchPage.java:204,357`.
7. **التوقيت الصيفي**: `PrayerTimes.java:127-137` يبدأ من منتصف الليل المحلي ويضيف إزاحة الظهيرة، فتنحرف
   أوقات ما قبل لحظة تغيير الساعة ساعةً كاملة في يومَي التغيير (مناطق DST: أوروبا/أمريكا/…).
8. **HijriEvents.upcoming** (`:116`) عند استثناء ICU يعيد قائمة جزئية غير مرتبة وغير مقصوصة.
9. **تذكير العشية** (`ReminderReceiver.java:524-528`) لا يصفّر الثواني/الميلي ثانية.
10. **الترتيب**: `MatchPage.java:352-365` + `Standings.store` يخزّن ردًا فارغًا فوق آخر جدول جيد، وعند الفشل
    بلا مخزون يبقى الحوار على «جارٍ التحميل…» للأبد.
11. **bidi**: نص «إذاعة مباشرة 24 ساعة» (`RadioPage.java:365`، ليس من ملفاتي) بأرقام غربية داخل العربية ينقلب
    في عرض LTR؛ لا يوجد مساعد عام للعزل أو الأرقام الهندية (توجد نسخ محلية في NewsFeed وReminderReceiver).
12. **فنّ البلاطات**: `TileArt.drawableToBitmap` يمطّ أي drawable غير مربع داخل مربع 144، فلافتة (banner) إنجليزية
    مثل «SYSTEM TRACING» تظهر مضغوطة؛ وتعليق رأس الملف يدّعي أن اللافتات تُحفظ كما هي (لم يعد صحيحًا).
13. **http**: محطتان `aswat` (infomaniak) و`tunisie` (tanitweb).
14. لا شبكة على الخيط الرئيسي في ملفاتي (كل الجلب عبر `home.background`/`inBackground`). Backup يعمل في الخلفية ويُرجع
    الإعدادات عند الفشل (جيد).

## ما أصلحته (4 commits)
- **`Net.java` جديد**: `text/bytes/bytesOrNull/fetch` بمهلات، فحص 200، رفض الرد إن تجاوز السقف (بدل الاقتطاع)،
  الترميز من Content-Type وإلا UTF-8، إغلاق الاتصال دائمًا، User-Agent موحد؛ `Net.IO` مجمّع 3 خيوط خلفية
  (أولوية background، تنتهي عند الخمول)؛ `Net.warn` يسجّل بوسم `SaraHome`.
- نُقلت إليه: `Matches.get/download`، `Weather.download/fetch`، `SportsDay.get`، `NewsFeed.fetch` (سقف 4MB، المحلل
  ما زال يقرأ ترميز XML من التصريح)، `NewsPage.loadPicture` (+ حماية حلقة `width<=0`).
- **ReminderReceiver**: `Net.IO` بدل `new Thread`؛ `arm()` واحد للمنبهات الدقيقة مع fallback لـ`setAndAllowWhileIdle`
  عند الرفض أو SecurityException؛ `exactAlarmsAllowed(Context)` جاهزة للإعدادات؛ فشل الغبار لا يلغي تنبيه المطر؛
  تسجيل بدل الابتلاع؛ حذف try الفارغ؛ تصفير الثواني.
- **PrayerTimes**: الحساب من منتصف ليل UTC للتاريخ المحلي (مطابق تمامًا للقديم في الأيام العادية، صحيح في أيام DST).
- **HijriEvents**: تسجيل أخطاء ICU، والقائمة الجزئية تُرتب وتُقص.
- **ArabicText**: `display()` (أرقام هندية + عزل LTR لمقاطع اللاتينية مثل MBC FM/F1 مع إبقاء أرقامها + عزل RTL
  للكل، idempotent، و`normalize()` يعطي نفس النتيجة قبل/بعد فلا يتأثر البحث)، و`easternDigits/isolate/ltr/hasArabic`.
  اختُبرت على JDK: «إذاعة مباشرة 24 ساعة» ← «⁧إذاعة مباشرة ٢٤ ساعة⁩».
- **TileArt**: أي drawable بشكل لافتة (العرض > 4/3 الارتفاع) يُستبدل بأيقونة التطبيق `getApplicationIcon`، وما بقي غير
  مربع يُرسم بنسبته داخل المربع؛ `CACHE_VERSION` ← 9 (تُعاد رسم البلاطات مرة واحدة).
- **Standings/MatchPage**: لا يُخزَّن رد فارغ؛ الحوار يقول «تعذّر تحميل الترتيب الآن، تحقّق من الاتصال» بدل التحميل الأبدي.
- تسجيل بدل الابتلاع في Folders وNewsFeed.load وNewsVoice وTeamStanding وتفاصيل المباراة وSportsDay.
- **RadioStations**: `aswat` إلى https (نفس مزوّد `mazajfm.ice.infomaniak.ch` الذي يعمل بـhttps)؛ `tunisie` بقي http مع تعليق.

## على المُدمِج / المقترح (لم أنفّذه لأنه خارج ملكيتي)
- `RadioPage.java:365`: استبدال النص بـ `ArabicText.display("إذاعة مباشرة 24 ساعة")` أو كتابته «٢٤» مباشرة.
- يمكن تمرير أسماء المحطات/العناوين المختلطة عبر `ArabicText.display()` عند العرض فقط (لا في البيانات).
- **Manifest**: إضافة `android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` و`android.intent.action.TIME_SET`
  إلى فلتر ReminderReceiver (الكود يعيد الجدولة لأي إجراء غير معروف، فلا يلزم تعديل Java).
- **Settings**: إن كان `!ReminderReceiver.exactAlarmsAllowed(ctx)` اعرض سطرًا يفتح
  `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` (على 14+ الإذن مرفوض افتراضيًا للتثبيت الجديد، فتنبيه الصلاة قد يتأخر دقائق).
- **network_security_config**: بعد التأكد من https لـaswat على جهاز، احذف `broadcast.ice.infomaniak.ch` من الاستثناءات.
- HomeActivity: `executor` ثابت 3 خيوط ولا يُستبدل؛ يمكن لاحقًا توحيده مع `Net.IO`.

## مخاطر متبقية
- `TileArt.tileFor` و`CustomIcons.load` يفكّان PNG من القرص على الخيط الرئيسي (صغير ~320×180، و`warm()` يملأ الذاكرة مسبقًا).
- `NewsPage.loadPicture` و`MatchPage` يمسكان `TvHome/HomeActivity` في عمل خلفي حتى 20 ث (تسرّب قصير، ليس دائمًا).
- `watch()`/`checkWeather()` داخل `goAsync`: أسوأ حالة ≈ عدد الدوريات × 2 × 21 ث؛ عادة دوري أو اثنان (< 60 ث للبث الخلفي).
  يُستحسن لاحقًا مهلة إجمالية.
- `HijriEvents.isRamadan` يستخدم منطقة الجهاز لا `Places.zone` (فرق نادر قرب منتصف الليل عند السفر).
- تغيير سلوك: رد أكبر من السقف أصبح خطأ صريحًا (كان اقتطاعًا يفشل لاحقًا)؛ الأيقونات غير المربعة تُرسم بنسبتها لا ممطوطة.
- https لـaswat غير مُتحقق منه شبكيًا هنا.
