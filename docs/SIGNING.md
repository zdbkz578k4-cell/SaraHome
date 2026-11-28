# توقيع نسخة السيارة — سارة هوم

## الوضع الحالي (مهم)
- مفتاح نسخة السيارة `app/sara-car.keystore` **وكلمة مروره** كانا داخل ملف المصدر المضغوط (`SaraHome-source-v4.7.0-car.zip` وما قبله) وفي `app/build.gradle` نصًّا صريحًا.
- معنى ذلك: كل من حصل على المصدر يستطيع توقيع APK يُثبَّت **تحديثًا** فوق نسخة السيارة الموجودة عند المستخدمين، ويرث بياناتها وأذوناتها (الموقع، الإشعارات…).
- حذف كلمة المرور من الملفات (ما فُعل الآن) يمنع تسريبًا **جديدًا** فقط؛ لا يُلغي التسريب القديم. تغيير كلمة مرور الـ keystore لا يفيد كذلك، لأن الملف نفسه منسوخ مع كلمته القديمة. العلاج الحقيقي هو **تدوير المفتاح** (أدناه).

## من أين تُقرأ كلمات المرور الآن
بالترتيب، في `app/build.gradle` و`build-apk.sh` معًا:
1. متغيرات البيئة: `SARA_KEYSTORE_PASS`، `SARA_KEY_ALIAS`، `SARA_KEY_PASS` (واختياريًا `SARA_KEYSTORE_FILE`). هذه ما يستعمله GitHub Actions من الـ secrets.
2. ملف **غير متتبَّع** في جذر المشروع اسمه `keystore.properties` (موجود في `.gitignore`):

```properties
storePassword=...
keyAlias=sara-car
keyPassword=...
# storeFile=sara-car.keystore   (اختياري، نسبةً إلى مجلد app/)
```

- اكتب القيم بلا علامات اقتباس وبلا `\` (السكربت يقرأ السطر كما هو).
- إن غاب `keyPassword` تُستعمل كلمة الـ store. إن غاب `keyAlias` يأخذ السكربت الاسم الوحيد الموجود في الـ keystore.
- لا تضع هذا الملف في git ولا في أي ملف مضغوط تشاركه.

## ما لم يُغيَّر عمدًا
- المفتاح نفسه لم يُحذف ولم يُنقل ولم يُولَّد بديل له.
- `app/sara-car.keystore` ما زال **متتبَّعًا** في git (القاعدة `app/*.keystore` في `.gitignore` لا تؤثر على ملف متتبَّع). إزالته من التتبع تحذفه من نسخ العمل الأخرى عند الدمج، فتُرك القرار للمالك. الخطوات المقترحة:
  1. انسخ المفتاح نسختين احتياطيتين خارج المشروع (مثلًا مدير كلمات مرور + قرص مشفّر).
  2. `git rm --cached app/sara-car.keystore` ثم commit.
  3. إن كان المستودع قد رُفع إلى GitHub: نظّف التاريخ (`git filter-repo --path app/sara-car.keystore --invert-paths`) — ومع ذلك اعتبر المفتاح مكشوفًا نهائيًا.
  4. لا ترفع ملفات المصدر المضغوطة التي تحوي المفتاح إلى أي مكان بعد اليوم؛ احذف القديمة منها حيث أمكن.

## تدوير المفتاح بأمان (APK Signature Scheme v3)
منذ Android 9 (API 28) يدعم توقيع v3 «سلسلة نسب» (lineage): المفتاح القديم يشهد للمفتاح الجديد، فيقبل الجهاز التحديث الموقَّع بالجديد دون إلغاء التثبيت ودون فقد البيانات.

1. أنشئ مفتاحًا جديدًا **على جهازك أنت** وخارج المشروع (لا في المستودع):
   `keytool -genkeypair -keystore ~/keys/sara-car-2027.keystore -alias sara-car-2027 -keyalg RSA -keysize 4096 -validity 10000`
2. أنشئ ملف السلسلة (القديم يوقّع على الجديد):
   ```
   apksigner rotate --out sara-car.lineage \
     --old-signer --ks app/sara-car.keystore --ks-key-alias sara-car \
     --new-signer --ks ~/keys/sara-car-2027.keystore --ks-key-alias sara-car-2027
   ```
3. اسحب من المفتاح القديم كل الصلاحيات غير اللازمة، خصوصًا **rollback** (الافتراضي مُطفأ؛ تأكد ألا تشغّله)، كي لا يُقبل تحديث موقَّع بالقديم وحده بعد التدوير:
   ```
   apksigner lineage --in sara-car.lineage --out sara-car.lineage \
     --signer --ks app/sara-car.keystore --ks-key-alias sara-car --set-rollback false --set-shared-uid false
   apksigner lineage --in sara-car.lineage --print-certs   # للتحقق
   ```
4. وقّع كل إصدار بعدها بالاثنين معًا مع السلسلة:
   ```
   apksigner sign --ks app/sara-car.keystore --ks-key-alias sara-car \
     --next-signer --ks ~/keys/sara-car-2027.keystore --ks-key-alias sara-car-2027 \
     --lineage sara-car.lineage --rotation-min-sdk-version 28 \
     --out SaraHome.apk aligned.apk
   ```
   - `--rotation-min-sdk-version 28` ضروري: أدوات البناء الحديثة تجعل التدوير افتراضيًا لـ API 33+ فقط (v3.1)، فتبقى أجهزة Android 9–12 على المفتاح القديم.
   - توقيعات v1/v2 تبقى بالمفتاح القديم (ضروري لأجهزة Android 8)، وv3 بالجديد.
5. تحقق: `apksigner verify --verbose --print-certs SaraHome.apk` (يجب أن يظهر v3 بالمفتاح الجديد والسلسلة).
6. ثبّت التحديث على علبة السيارة وتأكد أنه حلّ فوق القديم والبيانات باقية.
7. حدّث GitHub: secret جديد للمفتاح الجديد (`SARA_KEYSTORE2_B64` وكلمته)، وارفع `sara-car.lineage` (ملف السلسلة ليس سرًّا)، ثم عدّل `build-apk.sh` ليمرر `--next-signer` و`--lineage` (لم يُفعل الآن لأن المهمة «بلا تغيير مفاتيح»).

## ماذا يعني هذا لأجهزة Android 8 (API 26–27)
- Android 8 لا يقرأ توقيع v3 إطلاقًا؛ يتحقق من v1/v2 فقط، وهما بالمفتاح **القديم المكشوف**.
- إذن على علبة بنظام Android 8: يبقى أي APK يوقّعه شخص آخر بالمفتاح المسرَّب قابلًا للتثبيت كتحديث، **والتدوير لا يحميها**.
- الحلول لهذه الأجهزة: (أ) ترقية نظام العلبة إلى Android 9+ إن أمكن، أو (ب) تغيير المعرّف `applicationId` إلى اسم جديد يُوقَّع بالمفتاح الجديد وحده، مع نقل البيانات يدويًا (النسخ الاحتياطي في الإعدادات `Backup.java`) ثم إلغاء تثبيت القديم. الخيار (ب) مناسب أيضًا لأن `com.example.*` لا يصلح للنشر أصلًا.
- نصيحة للمستخدم: لا تثبّت APK لسارة هوم إلا من مصدرك الرسمي (إصدارات GitHub الخاصة بك).
