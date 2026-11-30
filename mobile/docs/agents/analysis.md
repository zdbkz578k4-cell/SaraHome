# تقرير التحليل البرمجي: سارة هوم للجوال (3.13.2، versionCode 45)

- **النطاق:** `mobile/` وحده. لم يُعدَّل أي كود.
- **التاريخ:** 2026-11-30
- **المصدر:** `mobile/app/src/main/java/com/example/duohome/` (62 ملف Java، نحو 30.7 ألف سطر)
- قراءة يدوية للمصدر والمانيفست؛ لم يُبنَ شيء ولم يُجرَّب على جهاز.

**مقياس الخطورة:** عالية = عطل أو فقدان بيانات أو ANR محتمل. متوسطة = أداء أو ذاكرة أو توافق قادم. منخفضة = صيانة أو تنظيف.

## الخلاصة

الكود ناضج في جوانب كثيرة: جميع الـ PendingIntent صريحة الهدف و`FLAG_IMMUTABLE`، والشبكة كلها HTTPS ولكل اتصال مهلة، والمستقبِلات الديناميكية تُسجَّل بـ `RECEIVER_NOT_EXPORTED`، وهوامش edge-to-edge مطبّقة، والمنبّهات الدقيقة تتحقق من `canScheduleExactAlarms()`.

المخاطر الحقيقية خمسة:
1. توقيع APK بمفتاح debug يتولّد في كل بناء CI.
2. ذاكرة تخزين مؤقت للخلفيات بلا حد.
3. فك صور على الخيط الرئيسي في محرر القفل.
4. مستقبِل goAsync يجري طلبات شبكة متتابعة قد تتجاوز مهلة البث.
5. ملف `HomeActivity` عملاق.

## 1) البنية والحجم والاعتماديات

### 1.1 الكائن الإلهي HomeActivity
- **الموضع:** `mobile/app/src/main/java/com/example/duohome/HomeActivity.java:1` (11,575 سطرًا، قرابة 400 دالة و157 حقلًا).
- **الشرح:** 38% من الكود كله. يجمع الشبكة والأخبار (`:8695`)، والمباريات والطقس، والمجلدات والبحث والبطاقات، ووضع الأطفال والبصمة، ومؤشرات البطارية والشبكة (`:10351`، `:10429`)، وتحميل التطبيقات (`:840`، `:896`). وتستقبل `AppDrawer` و`ControlCenter` و`NotificationPanel` و`MatchPage` و`HijriMonth` و`Tasbeeh` و`TvHome` كائن `HomeActivity` كاملًا وتصل إلى حقوله، فالاعتمادية دائرية.
- **الخطورة:** متوسطة.
- **العلاج:** تفكيك تدريجي بلا تغيير في السلوك إلى وحدات لها دورة حياة بسيطة (`onResume`/`onPause`) تُمرَّر إليها واجهات ضيقة: `NewsController`، و`StatusController` (`:10340–10520`)، و`AppsRepository`.

### 1.2 كود التلفاز داخل نسخة الجوال
- **الموضع:** `TvHome.java:105` (498 سطرًا)، `HomeActivity.java:476-486`، `AndroidManifest.xml:35-36` و`:40` و`:47` (`banner`) و`:61` (`LEANBACK_LAUNCHER`).
- **الشرح:** نسختا التلفاز والسيارة في `app/` بالجذر، ومع ذلك تحمل نسخة الجوال واجهة تلفاز كاملة؛ كود ميت وظيفيًا على الهاتف.
- **الخطورة:** منخفضة.
- **العلاج:** قرار منتج: الإبقاء مع التوثيق، أو الحذف بطلب صريح.

### 1.3 ملفات بناء متعارضة
- **الموضع:** `mobile/app/build.gradle:1`، `mobile/build.gradle:1`، `mobile/gradle.properties:5` (`android.useAndroidX=true` بلا AndroidX).
- **الشرح:** البناء الفعلي بـ `build-apk.sh`، وملفات Gradle غير مستعملة، ولا يوجد wrapper. والإصدار مكرر في `app/build.gradle:10-11` و`build-apk.sh:8-9` و`BUILD_VERSION.txt`.
- **الخطورة:** منخفضة.
- **العلاج:** مصدر واحد للإصدار يقرؤه السكربت، وحذف ملفات Gradle أو وسمها بأنها غير مستعملة.

### 1.4 خطافات اختبارات بلا اختبارات
- **الموضع:** `DotsService.java:39` (`override`)، `SaraWallpaper.java:385-388`.
- **الشرح:** يذكر `ANDROID_SKILLS_AUDIT.md` اختبارات، لكن لا يوجد `src/test` ولا `src/androidTest` في `mobile/`.
- **الخطورة:** منخفضة.
- **العلاج:** استعادة الاختبارات من الأصل، أو حذف الخطافات.

## 2) الخيط الرئيسي

### 2.1 فك عشر خلفيات على الخيط الرئيسي في محرر القفل
- **الموضع:** `LockEditorActivity.java:320` و`:326`، `Wallpapers.java:138-146`.
- **الشرح:** الحلقة تستدعي `Wallpapers.create` لكل مصغّرة، وهي تفك JPEG بحجم 1376×768 كاملًا عبر `decodeResource`: قرابة 42 ميغابايت على الخيط الرئيسي. للمقارنة، `SettingsActivity.java:1067-1076` يفعلها صحيحًا عبر `bgExecutor`.
- **الخطورة:** عالية.
- **العلاج:** نمط `SettingsActivity` (عنصر نائب ثم رسم في الخلفية)، مع `inSampleSize` بحسب حجم البلاطة.

### 2.2 فك شعارات الأندية على الخيط الرئيسي
- **الموضع:** `HomeActivity.java:6962-6972` (`crestFor`).
- **الشرح:** `decodeFile` على الخيط الرئيسي، والذاكرة المؤقتة `crests` من نوع `HashMap` بلا حد.
- **الخطورة:** منخفضة إلى متوسطة.
- **العلاج:** تحميل مسبق في `background()` و`LruCache`.

### 2.3 كثرة العمل في onResume
- **الموضع:** `HomeActivity.java:527-599`.
- **الشرح:** كل عودة للرئيسية تشغّل نحو عشرين خطوة متتالية، منها `refreshSuggestions` و`applyFilter` و`Haram.check` و`updateWidgets` و`renderNews` و`followLocation` و`SystemWallpaper.syncIfNeeded` و`notifyDataSetChanged` كاملًا.
- **الخطورة:** متوسطة.
- **العلاج:** قياس بـ `Trace`/Perfetto، ثم تأجيل غير المرئي إلى ما بعد أول إطار، وتحديث جزئي للمحوّل.

### 2.4 ملف تفضيلات واحد للإعدادات والذاكرات المؤقتة
- **الموضع:** `Matches.java:427`، `Standings.java:143`، `Usage.java:247`، `HomeActivity.java:437`.
- **الشرح:** الملف كله يُحمَّل في الذاكرة ويُعاد كتابته مع كل `apply()`. كل فتح تطبيق يعيد كتابة المباريات والجداول معه، وأول قراءة تحجب `onCreate`.
- **الخطورة:** متوسطة.
- **العلاج:** نقل الذاكرات المؤقتة إلى ملف تفضيلات منفصل أو إلى `cacheDir`.

## 3) الخيوط والتزامن

### 3.1 مستقبِل goAsync يتجاوز مهلة البث المحتملة
- **الموضع:** `ReminderReceiver.java:45` و`:200-240`، `Matches.java:281-293` و`:251-254`.
- **الشرح:** الجلب متتابع لكل دوري، بمحاولتين مهلتهما 9+12 ثانية، أي قرابة 42 ثانية لدوري واحد في أسوأ حالة. مع عدة دوريات يُتجاوز حد البث الخلفي (نحو 60 ثانية). وكذلك `checkWeather` في `:363-385`.
- **الخطورة:** عالية في الحالات الطرفية.
- **العلاج:** ميزانية زمنية كلية (نحو 25 ثانية) ثم `finish()`، أو `JobScheduler` مع `setRequiredNetworkType`.

### 3.2 تشتت آليات الخيوط
- **الموضع:** `HomeActivity.java:344-346` و`:7050` (`background()` على `newsExecutor`)، `Agenda.java:90`، `LockEditorActivity.java:71`، `Places.java:269`، `SystemWallpaper.java:80`، `ReminderReceiver.java:201` و`:364`.
- **الشرح:** بحث جهات الاتصال يتشارك ثلاثة خيوط مع ثمانية خلاصات أخبار بطيئة، والخيوط الخام بلا اسم ولا حد.
- **الخطورة:** متوسطة.
- **العلاج:** مجمّعان مسمّيان: `io` للشبكة و`local` للعمل المحلي.

### 3.3 سباق قراءة ثم كتابة على ذاكرة المباريات
- **الموضع:** `ReminderReceiver.java:216-227`، `HomeActivity.java:7093`، `match_told` في `ReminderReceiver.java:300`.
- **الشرح:** قد تضيع نتيجة أحدث، أو يتكرر إشعار هدف أو يضيع.
- **الخطورة:** منخفضة إلى متوسطة.
- **العلاج:** `synchronized (Matches.class)` حول الدمج والكتابة و`checkScores`.

## 4) الذاكرة

### 4.1 ذاكرة الخلفيات المؤقتة الثابتة بلا حد
- **الموضع:** `Wallpapers.java:120` و`:138-146`.
- **الشرح:** كل خلفية نحو 4.2 ميغابايت، فتبقى العشر قرابة 42 ميغابايت بعد فتح معرض الإعدادات (`SettingsActivity.java:1070`) أو المحرر. الخلفية الحية تُبقي العملية حية فلا تُستعاد الذاكرة، ولا يوجد `onTrimMemory` في المشروع.
- **الخطورة:** عالية.
- **العلاج:** `LruCache` بصورتين أو ثلاث، ومصغّرات بـ `inSampleSize` خارج الذاكرة المؤقتة، وتفريغ عند `onTrimMemory`.

### 4.2 دقة الخلفيات المضمّنة أفقية ومنخفضة للهاتف
- **الموضع:** `mobile/app/src/main/res/drawable-nodpi/wall_*.jpg` (كلها 1376×768).
- **الشرح:** الهاتف عمودي، فالصورة تُكبَّر قرابة ثلاث مرات وتظهر ضبابية مع كلفة 4.2 ميغابايت لكل صورة.
- **الخطورة:** متوسطة.
- **العلاج:** نسخ عمودية بنحو 1080×2340 بصيغة WebP، و`RGB_565`.

### 4.3 مراجع ثابتة للخدمات والمستمعين
- **الموضع:** `DotsService.java:31`، `LockService.java:18`.
- **الشرح:** `listener` يُسنَد في `onResume` (`HomeActivity.java:541`) ويُفرَّغ في `onPause` (`:651`)، فلا تسرّب فعليًا لكنه هش. و`instance` في `LockService` بلا `volatile`.
- **الخطورة:** منخفضة.
- **العلاج:** `WeakReference`، و`volatile`.

### 4.4 ما هو سليم
إلغاء التسجيل متوازن، والمجمّعات تُغلق في `onDestroy` (`HomeActivity.java:740-742`)، والمحركات في `WeakHashMap` (`SaraWallpaper.java:91`).

## 5) دورة الحياة

### 5.1 إعادة الإنشاء عند تغيّر الإعدادات
- **الموضع:** `HomeActivity.java:529-531`.
- **الشرح:** `recreate()` يعيد `loadAppsAsync` بلا ذاكرة للتطبيقات المحمّلة.
- **الخطورة:** منخفضة.
- **العلاج:** قائمة التطبيقات على مستوى العملية.

### 5.2 الاعتماد على onBackPressed المهجور
- **الموضع:** `HomeActivity.java:788`.
- **الشرح:** عند رفع الهدف إلى 36 (Android 16) يصبح الرجوع التنبؤي افتراضيًا ولا يُستدعى `onBackPressed`.
- **الخطورة:** متوسطة (توافق قادم).
- **العلاج:** `OnBackInvokedCallback` على API 33 فما فوق.

## 6) المانيفست والأذونات مقابل Android 14–16 وtargetSdk 35

| الموضع | الملاحظة | الخطورة | العلاج |
|---|---|---|---|
| `AndroidManifest.xml:26` | `SCHEDULE_EXACT_ALARM` مرفوض افتراضيًا على 14 فما فوق. التراجع صحيح (`ReminderReceiver.java:91`)، لكن لا أحد يستمع لـ `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`. | منخفضة | إضافته إلى فلتر `ReminderReceiver` (`:106-110`). |
| `AndroidManifest.xml:47` | `allowBackup=false` لا يمنع النقل من جهاز إلى جهاز على 31 فما فوق. | منخفضة | `dataExtractionRules`. |
| `AndroidManifest.xml:98-101` | `LockService` بقيمة `exported=false`، ويُتحقق منه على One UI. | منخفضة | التحقق على الجهاز. |
| `HomeActivity.java:10437` | `PhoneStateListener` مهجور منذ API 31. | منخفضة | `TelephonyCallback`. |
| `HomeActivity.java:2723-2724` و`:2742`، `SettingsActivity.java:106-107` و`:115`، `LockEditorActivity.java:90-91` | ألوان الأشرطة و`setSystemUiVisibility` بلا أثر أو مهجورة على Android 15. | منخفضة | الاعتماد على insets فقط. |
| `SystemWallpaper.java:48`، `Qibla.java:176` | `getDefaultDisplay` مهجور منذ API 30. | منخفضة | `getCurrentWindowMetrics`. |
| `AndroidManifest.xml:57` مع `HomeActivity.java:461` و`:601-604` | `twoPane` يُحسب في `onCreate` فقط، ومع `configChanges` لا يتكيف عند فتح الجهاز المطوي. | متوسطة | إعادة الحساب في `onConfigurationChanged`. |

بقية الأذونات تُطلب وقت التشغيل عبر `Permissions.ask` (`Permissions.java:30`)، وكتلة `<queries>` محصورة بلا `QUERY_ALL_PACKAGES`. سليم.

## 7) الأمان

### 7.1 توقيع APK بمفتاح debug يتولّد في كل بناء CI
- **الموضع:** `mobile/build-apk.sh:64-70`، `mobile/.github/workflows/build-apk.yml:1`.
- **الشرح:**
  - **التوقيع:** مفتاح debug جديد مع كل تشغيل CI نظيف، فيرفض أندرويد التحديث (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`)، ويضطر المستخدم إلى إلغاء التثبيت وفقدان الإعدادات. وكلمة المرور `android` مكتوبة صراحة.
  - **مكان الـ workflow:** الملف في `mobile/.github` لا يعمل، فـ GitHub يقرأ الجذر فقط. ويشير إلى ملف zip واسم artifact قديمين (3.13).
- **الخطورة:** عالية.
- **العلاج:** مفتاح إصدار ثابت في GitHub Secrets، ونقل الـ workflow إلى جذر `.github/workflows/` مع `working-directory: mobile` و`paths: [mobile/**]`.

### 7.2 الاسم البديل المكشوف للمحرر
- **الموضع:** `AndroidManifest.xml:78-81`.
- **الشرح:** `LockWallpaperSettings` مكشوف، وهذا لازم لمنتقي الخلفيات ومقبول.
- **الخطورة:** منخفضة. **العلاج:** لا شيء.

### 7.3 ما هو سليم
لا HTTP صريح (`NewsSources.java:28-35`، `Matches.java:40`، `Weather.java:211` و`:330`)، وروابط الأخبار تُفلتر بـ `secureArticleUrl` (`HomeActivity.java:8737`)، والـ PendingIntent صريحة وثابتة.

## 8) الكود الميت والمكرر

| الموضع | الملاحظة | الخطورة | العلاج |
|---|---|---|---|
| `HomeActivity.java:452-470` | ترحيلات تفضيلات من 3.7 و3.9 تعمل في كل `onCreate`. | منخفضة | `migrate()` برقم نسخة مخزن. |
| `ReminderReceiver.java:67` و`:108` و`:152` و`:345` و`:388` | خمس نسخ من نمط جدولة المنبه نفسه. | منخفضة | دالة `arm()` واحدة. |
| `HomeActivity.java:8695-8785`، `Matches.java:251`، `Weather.java:241` و`:333` | أربعة مقاطع `HttpURLConnection` شبه متطابقة. | منخفضة | `Net.get()` واحدة. |
| `getSharedPreferences("duo_home", 0)` | مكتوبة نصًا في 17 ملفًا، 12 منها في `ReminderReceiver.java`. | منخفضة | `Prefs.of(context)` واحدة. |
| `TvHome.java` | انظر البند 1.2. | منخفضة | قرار منتج. |

## ترتيب العلاج المقترح

1. توقيع ثابت وworkflow في الجذر (7.1).
2. حد لذاكرة الخلفيات، و`onTrimMemory` (4.1).
3. مصغّرات المحرر في الخلفية (2.1).
4. ميزانية زمنية أو JobScheduler لـ `watch()` و`checkWeather()` (3.1).
5. فصل ذاكرات الشبكة عن الإعدادات (2.4)، والقفل على دمج المباريات (3.3).
6. توافق Android 16 (5.2)، و`TelephonyCallback`، و`WindowMetrics`.
7. تفكيك `HomeActivity` تدريجيًا (1.1).

> المسارات المختصرة كلها تحت `mobile/app/src/main/java/com/example/duohome/` أو `mobile/app/src/main/` للمانيفست.
