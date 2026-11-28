# وكيل tv-audit — تدقيق نسخة التلفاز (الفرع `audit`)

## ما الذي حلّلته
الملفات المملوكة: Matches, MatchPage, Standings, TeamStanding, SportsDay, NewsFeed, NewsPage, NewsSources,
NewsVoice, Weather, PrayerTimes, Prayers, HijriEvents, ReminderReceiver, Backup, RadioStations, TileArt,
ArabicText, Folders, CustomIcons, Fonts, Glyphs (+ قراءة Places و HomeActivity و TvHome للسياق فقط).
المحاور: شبكة/قرص على الخيط الرئيسي، خيوط خام، catch يبتلع كل شيء، المهل، التسرّب، الصلاة/الهجري/المناطق
الزمنية، المنبّهات الدقيقة على أندرويد 12+، وحالات التلفاز (لا GPS، تطبيقات leanback، bidi، صور البلاطات).

## المشكلات المكتشفة (file:line في خط الأساس d87c4b7)
1. **التلفاز بلا موقع = الرياض بصمت**: `HomeActivity.java:155-159` (ترحيل car_gps_v463) يضبط
   `tv_city_chosen=true` في كل تثبيت جديد، فلا يظهر سؤال المدينة الأول (`TvHome.java:1915`) أبداً، والمواقيت
   والطقس يتبعان «موقع السيارة» الذي لا يأتي على التلفاز → الرياض دون أي تنبيه.
2. **المدن كلها سعودية والمنطقة الزمنية ثابتة**: `PrayerTimes.java:35` و`Places.java:104` (`zone()` تعيد
   Asia/Riyadh لأي مدينة) و`Places.country` تعيد "SA" دائماً بلا fix → مستخدم تلفاز في القاهرة لا يجد مدينته.
3. **تطبيقات التلفاز فقط (LEANBACK_LAUNCHER) لا تظهر**: `HomeActivity.java:383` يستعلم CATEGORY_LAUNCHER فقط،
   والبانرات لا تُحمَّل (`HomeActivity.java:903`)، فتطبيق له بانر بلا أيقونة يُفقد أو يظهر بلا صورة.
4. **TileArt**: يرسم أي Drawable مربعاً 144px فيُعصَر البانر 16:9؛ ولا بديل عند غياب الأيقونة
   (`TileArt.java:207-222`). ملاحظة: البلاطة المولّدة نفسها لا تكتب نصاً إنجليزياً؛ «SYSTEM TRACING» هو بانر
   تطبيق traceur نفسه، وهو مُرشَّح أصلاً في `TvHome.java:1425`.
5. **خيوط خام في المستقبِل**: `ReminderReceiver.java:195,358` `new Thread` مع goAsync؛ وcatch فارغة تبتلع
   أخطاء الشبكة والجدولة (`:221,229,374,378,486-500`) بما فيها كتلة `try {}` فارغة متبقية (`:497`).
6. **المنبّه الدقيق**: الفحص `canScheduleExactAlarms()` موجود، لكن سحب الإذن بين الفحص والاستدعاء يرمي
   SecurityException تُبتلع فيضيع التنبيه كله (`ReminderReceiver.java:85-90,127-132,174-179`).
7. **HTTP مكرر في 5 ملفات** (Matches:250,643 · SportsDay:139 · NewsFeed:80 · NewsPage:214 · Weather:227,319):
   لا مهلة كلية (خادم يقطّر البايتات يحجز الخيط)، حدّ الحجم **يقطع** JSON بصمت بدل أن يفشل، Weather لا يفحص
   رمز الاستجابة، وHttpURLConnection لا يتبع تحويل http↔https.
8. **جدول الترتيب**: `MatchPage.java:353-363` إجابة فارغة تمسح آخر جدول جيد، ودون اتصال ودون كاش يبقى
   «جارٍ التحميل…» للأبد.
9. **تنبيهات الغبار/المطر للرياض** على تلفاز لم يحدد موقعه (`ReminderReceiver.java:363`).
10. **bidi**: «إذاعة مباشرة 24 ساعة» بأرقام لاتينية في `RadioPage.java:365` و`QuranTvPlayer.java:450`
    (ليست ملفاتي)، ولا توجد أداة مشتركة لعزل الاتجاه.

## ما أصلحته (5 commits)
- **Net.java (جديد)**: `Net.get/getText` — مهلة اتصال 8ث/قراءة 12ث + مهلة كلية 25ث، حدّ حجم يرمي IOException
  (لا قطع صامت)، UTF-8، User-Agent التطبيق، تتبّع حتى 4 تحويلات http↔https، فحص الرمز 200.
  `Net.IO` مجمّع خيطين خلفيين (daemon، أولوية خلفية، تموت الخاملة بعد 30ث)، و`Net.warn` لتسجيل سطر واحد.
- ترحيل HTTP في Matches/SportsDay/NewsFeed/NewsPage/Weather إلى Net (السلوك نفسه، الحدود نفسها تقريباً؛
  الأخبار حدّها 4MB، Weather 500KB) وحذف الاستيرادات غير المستعملة.
- **ReminderReceiver**: `arm()` واحدة: دقيق إن سُمح، وإلا أو عند SecurityException غير دقيق مع تسجيل.
  الخيوط الخام → `Net.IO`. كل catch مهم صار يسجّل. حُذفت كتلة try الفارغة. تخطّي تنبيهات الطقس حين
  «يتبع الجهاز» ولا يوجد أي fix.
- **الصلاة دون GPS**: `PrayerTimes.City` صار يحمل `zone` و`country`؛ أُضيفت 19 مدينة خليجية وعربية
  (الكويت، الدوحة، المنامة، دبي، أبوظبي، مسقط، صنعاء، عمّان، بغداد، دمشق، بيروت، القاهرة، الإسكندرية،
  الخرطوم، طرابلس، تونس، الجزائر، الدار البيضاء) — المدن السعودية أولاً كما كانت. `Prayers.zone()` و`method()`
  يأخذان منطقة المدينة وبلدها بدل الرياض/SA. اختُبر الحساب بـ javac: القاهرة ٢٨ نوفمبر فجر 05:00 مغرب 16:55.
- **سؤال المدينة**: `Prayers.shouldAskCity()` — إن كانت المواقيت تتبع الجهاز ولا يوجد fix إطلاقاً، ولا مزوّد
  موقع حيّ (أو مرّت دقيقتان دون fix رغم وجوده)، يُعرض تنبيه عربي (`Prayers.NO_LOCATION_HINT`) ثم منتقي المدن
  الموجود `tv.openCityPicker(true)`، مرة كل 3 أيام على الأكثر.
- **TileArt**: البانر 16:9 يملأ البلاطة كاملاً دون قصّ (letterbox)؛ تطبيق بلا أيقونة ولا بانر يأخذ حرفاً أول
  (يتخطى «ال») في دائرة كوبالت→مرجاني، بلا أي نص إنجليزي. `TileArt.loadBanner()`؛ CACHE_VERSION 8→9.
- **ArabicText**: `rtl()`/`ltr()` (عزل RLI/LRI…PDI)، `arabicDigits()`، و`LIVE_24H` = «إذاعة مباشرة ٢٤ ساعة»
  معزولة. البحث لا يتأثر (normalize يتجاهل محارف FORMAT).
- **MatchPage**: لا يُخزَّن جدول فارغ؛ دون اتصال ودون كاش تظهر رسالة عربية بدل التحميل الأبدي؛ الأخطاء تُسجَّل.

## تعديلات خارج ملكيتي (hooks في HomeActivity.java فقط، كلها معلّمة `// [agent-tv-audit] hook`)
1. حقل `askCity` (Runnable) بعد `private boolean resumed;` يستدعي `Prayers.shouldAskCity` ثم `tv.openCityPicker(true)`.
2. في `onResume` بعد `refreshLocation(false);`: `mainHandler.removeCallbacks(askCity); mainHandler.postDelayed(askCity, 15000L);`
3. في `loadInstalledTvApps` بعد حلقة CATEGORY_LAUNCHER: حلقة على `CATEGORY_LEANBACK_LAUNCHER` تضيف التطبيقات
   الناقصة وتضع `added.banner = TileArt.loadBanner(pm, ri.activityInfo)`.

## مقترحات لم أنفّذها (لأصحابها)
- **tv-platform / المانيفست**: أضف `<intent><action MAIN/><category LEANBACK_LAUNCHER/></intent>` إلى `<queries>`،
  وإلا يعيد الاستعلام الجديد لا شيء على أندرويد 11+ لغير تطبيقات النظام.
- المانيفست: أضف `android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` إلى مرشّح ReminderReceiver
  (الفرع else في onReceive يعيد الجدولة تلقائياً). على أندرويد 14+ الإذن مرفوض افتراضياً للتثبيتات الجديدة؛
  إن أردتم تنبيه الصلاة دقيقاً اطلبوه من الإعدادات (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`) — قرار منتج.
- tv-platform: إلغاء `putBoolean(TvHome.PREF_CITY_CHOSEN, true)` من ترحيل car_gps_v463 في نسخة التلفاز،
  وتغيير «موقع السيارة (GPS)» إلى «موقع الجهاز» في `TvHome.java:836` و`SettingsActivity.java:416`، وإزالة
  `.putString("loc_country", "SA")` الثابتة عند اختيار مدينة (لم تعد تؤثر في المواقيت لكنها مضللة).
- مالكو RadioPage/QuranTvPlayer: استبدال النص الحرفي بـ `ArabicText.LIVE_24H`.
- `HomeActivity.refreshWeather` يبتلع الخطأ (`catch (Exception ignored)`) — استعملوا `Net.warn`.
- الخيوط الخام الباقية خارج ملكيتي: Places:288 (geocoder)، TvUpdater:40، SettingsActivity:339,584,675 → `Net.IO`.
- `ReminderReceiver.watch` قد يتجاوز ميزانية goAsync إن كانت الدوريات كثيرة (كل طلب حتى 25ث) — حدّ الدوريات
  أو JobScheduler لاحقاً.
- TileArt.tileFor يفك PNG من القرص على الخيط الرئيسي عند فراغ ذاكرة الكاش (warm يخفف ذلك) — نقلُه للخلفية
  مع placeholder يحتاج تعاوناً مع tv-platform.
- إشعارات التلفاز (Google TV) لا تظهر غالباً كـ heads-up؛ لافتة الصلاة داخل الشاشة هي الأساس على التلفاز.
- حساب الصلاة: يوم تغيير التوقيت الصيفي يأخذ إزاحة الظهر؛ وخطوط العرض العالية تُقصّ بصمت (clamp) — مقبول للمنطقة.
- سجلّ `Matches.java:270,283` (hilal=) سجلّ تصحيح متبقٍّ؛ يمكن خفضه إلى Log.d.

## المخاطر
- لا SDK هنا: الأسماء المستعملة مُراجَعة يدوياً (`PackageItemInfo.loadBanner` API 20، `LocationManager.PASSIVE_PROVIDER`،
  `AlarmManager.canScheduleExactAlarms` API 31). Net وArabicText تُرجما بـ javac مع stubs.
- تغيير CACHE_VERSION يعيد رسم كل البلاطات مرة واحدة بعد التحديث.
- الـ hook يستدعي `tv.openCityPicker(boolean)`؛ إن غيّر tv-platform اسمها أو توقيعها يجب تعديل السطر.
- NewsFeed يقرأ الآن الخلاصة كاملة إلى الذاكرة (حتى 4MB) قبل التحليل بدل البث المباشر.
- Net يتبع تحويلات http↔https؛ النص الصريح يبقى محكوماً بـ network_security_config.
