# سارة هوم — نسخة الجوال (mobile/)

هذا المجلد خاص بنسخة **الجوال** وحدها (لانشر هاتف، الإصدار 3.13.2، versionCode 45).
نسختا التلفاز والسيارة في جذر المستودع (`app/`) ولا تُلمسان من هنا، ولا يُنقل كود بين النسختين دون طلب صريح.

- المصدر: `mobile/app/src/main/java/com/example/duohome/` (Java بلا مكتبات خارجية، minSdk 26، targetSdk 35).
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
