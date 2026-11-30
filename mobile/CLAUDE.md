# سارة هوم — نسخة الجوال (mobile/)

هذا المجلد خاص بنسخة **الجوال** وحدها (لانشر هاتف). الإصدار الحالي 3.15.1-phone، versionCode 81.
نسختا التلفاز والسيارة في جذر المستودع (`app/`) ولا تُلمسان من هنا، ولا يُنقل كود بين النسختين دون طلب صريح.

- المصدر: `mobile/app/src/main/java/com/example/duohome/` (Java بلا مكتبات خارجية، minSdk 26، targetSdk 35).
- **التسمية بلا تداخل مع نسخ الأجهزة الأخرى:**
  - اسم الحزمة `com.example.duohome.phone` (السيارة والتلفاز `com.example.duohome`)، فتُثبَّت مستقلة ولا تحلّ محل غيرها.
  - الإصدار ينتهي بـ `-phone` (مثل `3.15.0-phone`)، والوسم `v3.15.0-phone`، والملف `SaraHome-3.15.0-phone.apk`. لا تُستعمل `-car` ولا `-tv`.
  - versionCode يبدأ من 80 (آخر نسخة جوال قديمة، 3.14.2 بحزمة `.classic`، كانت 79).
  - البناء على GitHub: `.github/workflows/build-apk-phone.yml` (لا يلمس سير عمل السيارة). المفتاح من الأسرار `PHONEKEY` و`PHONEPASS` (أُضيفا في 2026-11-30، والمالك يحتفظ بنسخة من `sara-phone.keystore`؛ الاسم المستعار `sara-phone`). كل نسخة جوال تُوقَّع به، فتتحدّث فوق التي قبلها.
  - لا تُنشأ فروع `release/**` للجوال: سير عمل السيارة يبني منها.
- البناء: `mobile/build-apk.sh` (aapt2 + ecj + d8، SDK 35 وBuild Tools 35.0.0).
- الأصل: `SaraHome-source-v3.13.2.zip` من Google Drive. يوجد APK للإصدار 3.14.2 بلا مصدر، فهذا أحدث مصدر متاح.
- تقارير الوكلاء: `mobile/docs/agents/`.
- كل النصوص الظاهرة للمستخدم بالعربية، وكل تقرير بالعربية.

## الوكلاء
| الوكيل | الملف | الدور |
|---|---|---|
| mobile-dev | `.claude/agents/mobile-dev.md` | التطوير وتنفيذ الإصلاحات |
| mobile-design | `.claude/agents/mobile-design.md` | التصميم وتجربة المستخدم |
| mobile-analysis | `.claude/agents/mobile-analysis.md` | التحليل البرمجي والمعمارية والأداء |
| mobile-bugs | `.claude/agents/mobile-bugs.md` | اكتشاف الأخطاء |
| mobile-ideas | `.claude/agents/mobile-ideas.md` | الاقتراحات والميزات |
