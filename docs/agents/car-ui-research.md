# بحث واجهة السيارة والحركة — وكيل car-ui-research (نسخة السيارة)

الفرع: `ui-research`. ملفات جديدة فقط، ولا ربط في الملفات القائمة:
- `app/src/main/java/com/example/duohome/SaraMotion.java`: نظام الحركة.
- `app/src/main/java/com/example/duohome/SaraGlass.java`: الزجاج والخلفية المحيطة.
- هذا الملف.

فحص الصياغة: `tools/syntax-check.sh` = 0 أخطاء. لا يوجد SDK هنا، لذلك راجعت أسماء الواجهات البرمجية يدويًا، والترجمة الفعلية تتم في CI.

## ١. الاتجاهات 2025–2026 (مع المصادر)
| الاتجاه | الخلاصة لسارة | المصدر |
|---|---|---|
| Google للسيارات: الحركة «باعتدال» | الحركة تُستعمل لإظهار التسلسل والعلاقات فقط. حركة الخروج أقصر من الدخول. التبويبات المتجاورة تتحرك جانبيًا، والتفاصيل تتحرك في العمق (تكبير + تلاشٍ)، والإجراء الثانوي يصعد من الحافة الأقرب مع ستارة. لا توجد أرقام بالملّي ثانية | [AAOS Motion](https://developers.google.com/cars/design/automotive-os/design-system/motion) |
| جودة تطبيقات السيارة | SA-1: لا عناصر متحركة أثناء القيادة إلا ما يخدم القيادة وأنت متوقف. ST-1: لا نص يتمرّر تلقائيًا. UX-1/2: هدف اللمس ≥ 64dp وبينها 24dp. UX-3: الخط ≥ 24sp. DR-1: الاستجابة ≤ 2 ثانية. AC-1: المهمة في ≤ 5 شاشات | [Car app quality](https://developer.android.com/docs/quality-guidelines/car-app-quality) |
| تشتيت السائق في AAOS | النشاطات غير الموسومة `distractionOptimized` تُحجب أثناء القيود، والمراجعة يدوية في Play | [Driver distraction](https://source.android.com/docs/automotive/driver_distraction/guidelines) |
| Material 3 Expressive (أندرويد 16 QPR1) | حركة قائمة على نوابض فيزيائية، وأشكال وألوان أجرأ، وضبابية في النظام. انتبه: Google ستضيف خيارًا لإيقاف الضبابية لأسباب القراءة والبطارية | [9to5Google](https://9to5google.com/2025/05/13/android-16-material-3-expressive-redesign/)، [AA: blur toggle](https://www.androidauthority.com/android-getting-option-disable-background-blur-3590124) |
| أندرويد 17 | واجهات Views في وضع الصيانة والجديد يُبنى لـ Compose. في targetSdk 37 تُتجاهل قيود الاتجاه وتغيير الحجم على الشاشات ≥ 600dp، فيجب أن تتحمل الواجهة العريضة أي حجم. `onConfigurationChanged` صار افتراضيًا لتغيّرات الوضع الليلي واللمس، وتوجد حدود ذاكرة حسب RAM | [Android 17 blog](https://android-developers.googleblog.com/2026/06/Android-17.html) |
| ضبابية النوافذ | API 31+: ‏`setBackgroundBlurRadius` و`FLAG_BLUR_BEHIND` و`isCrossWindowBlurEnabled`. تُعطَّل على المعالجات الرسومية الضعيفة وفي توفير البطارية وأثناء الفيديو، لذلك لا بد من بديل بتعتيم أقوى | [Window blurs](https://source.android.com/docs/core/display/window-blurs) |
| AGSL / RenderEffect | ‏`RuntimeShader` يُستعمل كـ Paint shader في View مخصّصة، وهذا أرخص من `createRuntimeShaderEffect` على شجرة كاملة كما تقول الوثائق | [Using AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl) |
| CarPlay ‏(iOS 26) | زجاج سائل شفاف، وأدوات Widgets، ومكالمة مضغوطة لا تغطي الملاحة، وLive Activities «بنظرة». الفيديو للمتوقف فقط | [MacRumors](https://www.macrumors.com/2025/06/13/everything-new-for-carplay-on-ios-26/) |
| الشركات المصنّعة (Rivian/Geely/Ford/Volvo…) | مشاهد ثلاثية الأبعاد بـ Unreal أو Unity على معالجات Snapdragon Cockpit. لا تناسب صناديق AI الضعيفة، والمقال لا يتناول التشتيت أصلًا | [Unreal HMI](https://www.unrealengine.com/news/five-years-35-car-models-how-unreal-engine-is-accelerating-hmi-innovation) |
| Rive / Lottie | Rive يعلن أنه «سريع على معالجات السيارة» وبرخصة MIT، لكنه لا يذكر أرقامًا ولا مصنّعين في الإنتاج | [Rive automotive](https://rive.app/use-cases/automotive) |

## ٢. التصنيف
**(أ) متاح الآن بواجهات الإطار:**
- `PathInterpolator` لمنحنيات M3، و`ValueAnimator`/`ObjectAnimator`/`ViewPropertyAnimator` (API 26).
- نوابض محسوبة يدويًا: `SaraMotion.Spring`.
- `RenderEffect` للضبابية وفلتر اللون (31+)، وضبابية النوافذ (31+)، و`RuntimeShader` (33+).
- `AnimatedVectorDrawable` لأيقونات متحركة بلا مكتبات.
- ‏`OnBackAnimationCallback` (34+) للرجوع التنبّئي. يوجد اليوم `OnBackInvokedCallback` في HomeActivity.java:180، ويمكن ترقيته لتصغير البطاقة مع تقدّم الإيماءة.
- اللمس الاهتزازي: `performHapticFeedback(CONFIRM)` على 30+.
- الخطوط المتغيرة: `Typeface.Builder#setFontVariationSettings` و`Paint#setFontVariationSettings` (26+)، لوزن أعرض للساعة والسرعة بلا ملفات إضافية إن كان الخط متغيرًا.

**(ب) يحتاج مكتبة أو ترحيلًا:**
- Compose: هو الاتجاه الرسمي منذ أندرويد 17، والنوابض فيه جاهزة. التكلفة إعادة كتابة TvHome (أكثر من 4000 سطر) وإضافة AndroidX، فلا يُنصح به الآن، بل يُقيَّم كمشروع منفصل لاحقًا.
- Lottie وRive: قيمتهما في رسوم الترحيب والإشعارات الغنية، لكن تكلفتهما 1–3 ميغابايت، وتبعية جديدة، وحلقة رسم مستمرة. وكلاهما محظور أثناء القيادة (SA-1). القرار: لا.
- Media3 UI: لا، فالجلسة الإطارية `MediaSession` تكفي.

**(ج) يُتجنّب في السيارة:**
- الخلفيات الحية، والمشاهد ثلاثية الأبعاد، وفيديو الخلفية.
- النص المتمرّر تلقائيًا (ST-1).
- الضبابية المتحرّكة لكل إطار أثناء القيادة.
- `createRuntimeShaderEffect` على جذر الواجهة، فهو يعيد رسم كل شيء.
- الارتداد الكبير: `OvershootInterpolator(3f)` في CarUi.java:39 أكثر من اللازم.
- الحلقات اللانهائية (نبض التوهّج) أثناء الحركة.
- الظلال `elevation` تحت الزجاج.

## ٣. التوصيات مرتّبة (القيمة / الجهد / المخاطرة)
1. **قاعدة «حركة هادئة أثناء القيادة»**: ربط `SaraMotion.setDriving(DriveScreen.moving())`، وجعل `CarUi.still()` يرجع `SaraMotion.level()==OFF`، وإيقاف الحلقات عند CALM. القيمة عالية (سلامة واتساق مع SA-1)، والجهد سطران، والمخاطرة منخفضة.
2. **توحيد منحنيات الحركة**: استبدال `OvershootInterpolator`/`DecelerateInterpolator` في CarUi (squash/pulse/roll/bloom) بنوابض `EXPRESSIVE_FAST/DEFAULT` و`ENTER/EXIT`، ومرور كل المدد عبر `SaraMotion.cap()`. القيمة عالية (إحساس 2025 مع ارتداد محسوب)، والجهد منخفض، والمخاطرة منخفضة.
3. **خلفية `SaraGlass.AmbientView`**: ‏AGSL على 33+ بمعدل 15 إطارًا فقط في FULL، وتتوقف تمامًا أثناء القيادة، مع تشويش يمنع تدرّج الألوان على الشاشات الرخيصة. البديل تدرّجات ثابتة. القيمة عالية (هوية بصرية)، والجهد متوسط، والمخاطرة متوسطة لأن تعريفات GPU قد ترفض الـ shader، وهذا محمي بـ try/catch.
4. **بطاقة زجاج موحّدة `SaraGlass.apply()`**: ‏`GlassDrawable` ذات حالات (ضغط/تركيز/تحديد) تضيء الحافة بالمرجاني. تُستعمل في بطاقات Home، ويمكن مقارنتها بـ `CarBackdrops.createLiquidGlassDrawable` و`glassBox` (TvHome.java:937) ثم دمجهما. القيمة متوسطة إلى عالية، والجهد متوسط، والمخاطرة منخفضة.
5. **فن مُصقَّع خلف بطاقة القرآن والوسائط `frost()`**: ‏RenderEffect ثابت على 31+ (يُحسب مرة لأن الصورة ثابتة)، و`softBitmap` لما قبل 31. القيمة متوسطة، والجهد منخفض، والمخاطرة منخفضة.
6. **ورقة/حوار**: ‏`dimBehind()` يضبّب الخلفية 180ms في FULL فقط، وتعتيم فوري في غير ذلك، و`blurWindow()` يحترم `isCrossWindowBlurEnabled`. القيمة متوسطة، والجهد منخفض.
7. **الرجوع التنبّئي** على 34+ (تصغير الصفحة إلى 0.92 مع `BackEvent.getProgress()`) لصفحات الأخبار والراديو والمباريات وأنت متوقف. القيمة متوسطة، والجهد متوسط.
8. **(لاحقًا)** دراسة Compose كتطبيق تجريبي منفصل، لا كترحيل.

## ٤. مواصفة الحركة المقترحة لسارة السيارة
| الرمز | النابض (تخميد / صلابة) | المدة الفعلية تقريبًا | الاستعمال |
|---|---|---|---|
| EXPRESSIVE_FAST | 0.6 / 800 | ≈ 347ms، ارتداد ≈ 9.5% | تحرير الضغط، المفاتيح، المفضّلة |
| EXPRESSIVE_DEFAULT | 0.8 / 380 | ≈ 411ms | دخول البطاقات، التركيز (TV) |
| EXPRESSIVE_SLOW | 0.8 / 200 | ≈ 567ms | لوحات كبيرة (شاشة القيادة عند التوقف) |
| EFFECTS_FAST / DEFAULT | 1.0 / 3800 و1600 | ≈ 137 و211ms بلا ارتداد | ألفا، لون، وكل شيء في CALM |

القيم من MotionScheme في Material 3. لم أتمكّن من قراءتها مباشرة من الصفحة المرجعية، فيجب التحقق منها من `MotionTokens` في مصدر Compose. المدة تُحسب آليًا داخل `Spring` حتى يبقى الفرق أقل من 0.2%.

- **المنحنيات**: STANDARD `(0.2,0,0,1)`، ENTER `(0.05,0.7,0.1,1)`، EXIT `(0.3,0,0.8,0.15)`. الخروج 150ms، أي دائمًا أقصر من الدخول. التبديل المتقاطع: خروج 90ms ثم دخول 150ms.
- **الضغط**: تصغير إلى 0.96 خلال 90ms، ثم عودة بنابض. **التركيز**: تكبير إلى 1.06 مع رفع 6dp.
- **التتابع**: 40ms بين العناصر، وأقصاه 6 عناصر (240ms)، ولا تتابع في CALM.
- **قاعدة القيادة (CALM)**: تبدأ عندما يكون `DriveScreen.moving()` صحيحًا (أكثر من 15 كم/س لمدة 10 ثوانٍ). عندها:
  - كل حركة ≤ 200ms وبلا ارتداد، والإزاحة 8dp بدل 24dp.
  - لا حلقات ولا انجراف في الخلفية ولا ضبابية متحرّكة.
  - لا تأخيرات. أي تحديث بيانات (ساعة، سرعة، آية) يتم بتبديل متقاطع قصير أو بلا حركة.
- **OFF**: عندما تكون `ANIMATOR_DURATION_SCALE` = 0 أو `areAnimatorsEnabled()` = false، تُطبَّق الحالة النهائية فورًا. المدد لا تُضرب مرتين، فـ ValueAnimator يطبّق المقياس بنفسه.
- **ميزانية 60fps على المعالج الضعيف** (16.6ms للإطار، والهدف ≤ 8ms للرسم):
  - حرّك `alpha` و`translation` و`scale` فقط، لأنها خصائص RenderNode بلا layout. لا تحرّك العرض أو الهوامش.
  - لا أكثر من حركتين ثقيلتين معًا.
  - ‏`setLayerType(LAYER_TYPE_HARDWARE)` مؤقتًا أثناء تلاشي بطاقة معقّدة فقط، ثم يُعاد إلى NONE.
  - الخلفية تُرسم بـ 15fps.
  - الضبابية تُطبَّق على طبقات ثابتة فقط.
  - لا تُنشأ كائنات `Paint`/`Shader` داخل `onDraw`.
  - تحقّق بـ `adb shell dumpsys gfxinfo com.example.duohome framestats` على الصندوق الحقيقي.

## ٥. أين تُطبَّق (الشاشات القائمة)
- **HomeActivity / بطاقات Home**: ‏`SaraGlass.apply(card, 22)` و`SaraMotion.attachPress(card)` (فقط إن لم يكن على البطاقة OnTouchListener)، مع `enterChildren(row, EDGE_BOTTOM)` عند فتح الشاشة، و`AmbientView` كأول ابن في الجذر.
- **TvHome (TV)**: ‏`setOnFocusChangeListener(SaraMotion.focusListener(existing))` يحفظ المستمع القائم. `GlassDrawable` تضيء الحافة عند `state_focused`، وهذا يحل محل تمييز التركيز اليدوي حيث يلزم.
- **بطاقة القرآن**: صورة السورة أو الخلفية بـ `frost(img, 24)`. الانتقال للسورة التالية بـ `SaraMotion.swap(title, ...)` بدل `CarUi.roll` أثناء القيادة. نجمة المفضّلة (`QuranLibrary.java:271`, `TvHome.java:2986`) تبقى `pulse` عند التوقف فقط.
- **DriveScreen**: عند تغيّر `driving` في `onLocationChanged` (DriveScreen.java:143) تُستدعى `SaraMotion.setDriving(moving())`. لوحة القيادة نفسها بحركة CALM دائمًا. أزرار `CarUi.squash` (DriveScreen.java:248, 431) تمرّ عبر `cap()`.
- **لحظات CarUi**: ‏`squash` → `press`. ‏`bloom` → `enter`. ‏`coinFlip` و`ring` عند التوقف فقط. `RecitationBar`/`WormDots`/`SaveRing` تتحقق من `SaraMotion.level()` قبل حلقات الرسم.
- **الحوارات** (`CarUi.swipeDialog`): ‏`SaraGlass.blurWindow(dialog.getWindow(), px(24))` و`dimBehind(homeRoot, true)`.

## ٦. طريقة الربط (للمُدمِج — لم يُنفَّذ)
```java
// HomeActivity.onCreate, after setContentView:          // [agent-car-ui-research] hook
SaraMotion.watch(this);
// DriveScreen.onLocationChanged, after driving is updated:
SaraMotion.setDriving(driving);
// CarUi.still():
return SaraMotion.level() == SaraMotion.OFF;
// Background:
root.addView(new SaraGlass.AmbientView(this), 0, new FrameLayout.LayoutParams(-1, -1));
```

## ٧. مخاطر وملاحظات
- لم يُترجم الكود فعليًا. الأسماء التي راجعتها:
  - `RuntimeShader#setColorUniform`/`setFloatUniform` (33).
  - `RenderEffect.createChainEffect`/`createColorFilterEffect`/`createBlurEffect` (31).
  - `WindowManager#addCrossWindowBlurEnabledListener(Consumer<Boolean>)` (31).
  - `LayoutParams#setBlurBehindRadius` (31).
  - `View#setForeground` (23).
- صياغة AGSL مكتوبة بأنواع float صريحة، لكنها لم تُختبر على جهاز.
- `GlassDrawable` مصمّمة للوضع الداكن. الوضع النهاري (Daylight) يحتاج ألوانًا معكوسة، وهذا لم يُنفَّذ.
- `attachPress` يستبدل أي OnTouchListener قائم، فاستعمله على البطاقات البسيطة فقط.
- النابض لا يحفظ السرعة عند المقاطعة. هذا مقبول للحركات القصيرة.
- `frost` قبل 31 يعتّم فقط، والضبابية تتطلب استدعاء `softBitmap` يدويًا على الصورة.
- صناديق AI قد لا تدعم ضبابية النوافذ (`ro.surface_flinger.supports_background_blur`)، والبديل هو التعتيم.
