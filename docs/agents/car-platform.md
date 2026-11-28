# تقرير الوكيل car-platform — نسخة السيارة (الفرع `platform`)

## ما حُلِّل
`app/build.gradle`، `build-apk.sh`، `.github/workflows/build-apk.yml`، `.gitignore`، `AndroidManifest.xml`، `res/xml/network_security_config.xml`، `QuranTvPlayer.java` (المشغل + جلسة الوسائط + تركيز الصوت)، `RadioPage.java`، `AudioCaps.java`، `ReminderReceiver.java` (قراءة فقط)، ومطابقة سلوك Android 14–17 لتطبيق Home.

## المشاكل التي وُجدت
1. **حرِج — كلمة مرور المفتاح صريحة**: `app/build.gradle:18,20` (storePassword/keyPassword)، و`build-apk.sh` يقرؤها من هناك؛ والمفتاح `app/sara-car.keystore` متتبَّع في git وموجود في المصدر المضغوط.
2. **حرِج على Android 17 — الصوت خلف الخريطة**: لا foreground service. «تقوية الصوت في الخلفية» في Android 17 تُسكت التشغيل وترفض `requestAudioFocus` لتطبيق بلا نشاط ظاهر ولا FGS، ولمن يستهدف API 37 (نحن) يجب أن يكون الـ FGS بقدرة while-in-use. النتيجة المتوقعة: القرآن/الإذاعة يصمتان حين تكون الخريطة أمام اللانشر، والانتقال للسورة التالية في الخلفية يفشل.
3. `QuranTvPlayer.handleStreamFailure` كان يستدعي `notifyChanged()` قبل `scheduleReconnect()`، فلا تعرف الجلسة أن محاولة إعادة اتصال قادمة (أول انقطاع في نفق يظهر «متوقف»).
4. خفض الصوت (duck): `setVolume(0.2)` يدويًا لكل الأوضاع، بينما النظام (8+) يخفض الموسيقى (FM) تلقائيًا ⇒ خفض مزدوج للإذاعة. (الكلام CONTENT_TYPE_SPEECH لا يخفضه النظام، فالخفض اليدوي صحيح للقرآن.)
5. بيانات «يعمل الآن»: الفنان كان «القارئ: …» / «المفضلة ٢ من ٥» بدل اسم القارئ/بلد المحطة؛ لا `setSessionActivity`.
6. مستقبل `AUDIO_BECOMING_NOISY` يُسجَّل بلا علم تصدير (`QuranTvPlayer` registerNoisy).
7. المنبّهات الدقيقة: `SCHEDULE_EXACT_ALARM` مرفوض افتراضيًا على Android 14+ للتثبيت الجديد، ولا مسار لطلبه ⇒ تنبيهات الصلاة تنزل إلى `setAndAllowWhileIdle` غير الدقيق؛ ولا إعادة جدولة حين يمنح المستخدم الإذن.
8. إذن `ACCESS_WIFI_STATE` غير مستعمل (فحص الواي فاي في `TvHome.isWifiConnected` عبر ConnectivityManager).

## ما أُصلح / بُني
- **التوقيع** (commit 269f1d7): حذف كلمات المرور من `app/build.gradle`؛ Gradle و`build-apk.sh` يقرآن `SARA_KEYSTORE_PASS`/`SARA_KEY_ALIAS`/`SARA_KEY_PASS` (+`SARA_KEYSTORE_FILE`) ثم `keystore.properties` غير المتتبَّع في جذر المشروع. CI بلا تغيير (secrets). `.gitignore`: `app/*.keystore`، `*.jks`، `local.properties`. المفتاح لم يُلمس. شرح كامل بالعربية في `docs/SIGNING.md` (التسريب، التدوير بـ `apksigner rotate` وسلسلة v3 مع `--rotation-min-sdk-version 28`، وأثره على Android 8).
- **الوسائط** (commit 6cda8a3):
  - `SaraMediaService.java` جديد: FGS من نوع `mediaPlayback` بإشعار `Notification.MediaStyle` مربوط بجلسة `MediaSession` الموجودة. يعيش ما دام الصوت «حيًّا»: تشغيل، تحميل، إيقاف مؤقت بسبب مكالمة/تنبيه ملاحة، أو انتظار إعادة اتصال؛ ويتوقف عند إيقاف السائق، فقد التركيز الدائم، أو نهاية التشغيل (كما توصي Google). لا يُستدعى `stopService` أبدًا: الخدمة توقف نفسها بعد `startForeground` لتجنّب استثناء «لم يستدعِ startForeground في الوقت».
  - زر التشغيل من المقود/الشاشة (`onPlay`): يبدأ الخدمة أولًا ثم يشغّل حين تصبح في المقدمة (أو بعد ثانيتين كحد أقصى) — مفاتيح الوسائط من جهاز خارجي تمنح while-in-use.
  - الجلسة: العنوان = السورة/المحطة، الفنان = القارئ/بلد المحطة (`Station.note`)، ALBUM وDISPLAY_*، و`setSessionActivity` يفتح اللانشر.
  - الخفض اليدوي للكلام فقط؛ إعادة ترتيب `scheduleReconnect` قبل `notifyChanged` مع علم `reconnectScheduled`؛ `RECEIVER_NOT_EXPORTED` لمستقبل الضجيج على 33+.
  - منطق `skip` و`MediaPlayer` لم يتغيرا.
- **المانيفست** (commit 5a22f13): خدمة `.SaraMediaService` (exported=false, foregroundServiceType=mediaPlayback)، `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`، `USE_EXACT_ALARM`، إجراء `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` في `ReminderReceiver` (يمر إلى `schedule()` الموجود)، حذف `ACCESS_WIFI_STATE`.

## ما راجعته وهو سليم
- `ReminderReceiver` exported=false يستقبل BOOT_COMPLETED/MY_PACKAGE_REPLACED/TIMEZONE_CHANGED (بثّ نظام محمي) ✔. الكود يفحص `canScheduleExactAlarms()` ✔.
- `HomeActivity.registerSafeReceiver` يستعمل `RECEIVER_NOT_EXPORTED` ✔. `PendingIntent` بـ FLAG_IMMUTABLE في الجديد.
- `network_security_config`: النص الصريح لثلاثة مضيفين فقط ✔ (يُقترح إزالتها حين تتوفر https).
- `allowBackup=false` ✔. لا FGS يبدأ عند الإقلاع (Android 15 يمنع mediaPlayback من BOOT_COMPLETED) ✔ — لا تضيفوا تشغيلًا تلقائيًا من المستقبل.

## مقترحات لم تُنفَّذ
1. تدوير المفتاح فعليًا وإزالة `app/sara-car.keystore` من التتبع وتنظيف التاريخ (خطوات في `docs/SIGNING.md`). لم يُنفَّذ `git rm --cached` لأن الدمج سيحذف الملف من نسخ العمل الأخرى.
2. `setMediaButtonReceiver` + مستقبل صغير ليعمل زر «تشغيل» في المقود بعد توقف طويل والجلسة غير نشطة (اليوم يعمل ما دامت الجلسة نشطة: تشغيل/إيقاف مؤقت).
3. أزرار في الإشعار لأجهزة Android 8–12 (على 13+ يبني النظام الأزرار من الجلسة).
4. صورة غلاف (`METADATA_KEY_ART`) لشعار المحطة/القارئ لشاشة السيارة.
5. **لـ car-features**: `DriveScreen.playAyah` (~سطر 842) يشغّل `MediaPlayer` بلا طلب تركيز صوت ويتجاوز القرآن؛ يُقترح طلب `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` ثم تركه.
6. Android 16+ (API 36/37) يتجاهل `screenOrientation="landscape"` على الشاشات sw≥600dp، وAndroid 15+ يفرض edge-to-edge: يجب اختبار التخطيط العريض بلا افتراض اتجاه ثابت وبإزاحات insets.
7. طلب إذن الإشعارات حاليًا عند أول تشغيل مع الموقع (أثناء القيادة ربما): الأفضل طلبه سياقيًا حين يفعّل المستخدم تنبيه الصلاة/المباراة، مع شرح عربي قبل الحوار.
8. `USE_EXACT_ALARM` مقبول للتحميل الجانبي؛ قبل أي نشر على Play راجعوا السياسة (مسموح لتطبيقات المنبه/التقويم فقط).

## المخاطر
- لا SDK هنا: لم يُترجم الكود فعليًا؛ فُحصت أسماء الـ API يدويًا (`startForeground(int,Notification,int)` API 29، `ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK`، `Service.STOP_FOREGROUND_REMOVE`، `Context.RECEIVER_NOT_EXPORTED` 33). الترجمة الحقيقية في CI.
- بعد الدمج يحتاج البناء المحلي إلى `keystore.properties` (أو متغيرات البيئة) وإلا يتوقف `build-apk.sh` برسالة واضحة.
- سيظهر إشعار «التشغيل» أثناء التشغيل (قناة منخفضة الأهمية بلا صوت) — سلوك مطلوب لنظام Android.
- إن لم يبدأ الـ FGS (بدء من الخلفية بلا استثناء) يُبتلع الخطأ ويستمر التشغيل كما كان (يعمل ما دام اللانشر ظاهرًا).
