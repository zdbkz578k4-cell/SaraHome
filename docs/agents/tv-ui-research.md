# بحث واجهة وحركة التلفاز — سارة هوم (نسخة TV) · وكيل tv-ui-research

> التاريخ: ٢٨ نوفمبر ٢٠٢٦ · الفرع `ui-research` · ملفات جديدة فقط، ولم أربطها بأي ملف موجود.
> الملفات: `SaraTvMotion.java` و`SaraTvGlass.java` و`docs/agents/tv-ui-research.md`

## ١) ما قرأته وما يحدث في المنصات (٢٠٢٥–٢٠٢٦)
- **نظام التركيز الرسمي من Google** ([Focus system](https://developer.android.com/design/ui/tv/guides/styles/focus-system)):
  - قيم التكبير الافتراضية **1.025 / 1.05 / 1.1** وتتغير حسب حجم العنصر.
  - التوهج (glow) يوحي بالارتفاع من **2dp إلى 32dp**، ولونه يتبع الصورة أو لون الهوية.
  - يمكن الجمع بين الحد (border) والإطار الخارجي (outline) وتغيير لون السطح.
  - لا يتركّز إلا عنصر واحد في كل مرة. والضغط حالة منفصلة.
- **شبكة التخطيط** ([TV layouts](https://developer.android.com/design/ui/tv/guides/styles/layouts)):
  - اللوحة 960×540dp، وفيها 12 عموداً عرض كل منها 52dp مع فراغ 20dp بينها.
  - الهامش الجانبي **58dp**، والهامش العلوي والسفلي **28dp** (منطقة آمنة من الـ overscan).
  - يجب ترك مكان لزيادة حجم العنصر المركّز حتى لا تتداخل البطاقات.
- **الذاكرة** ([TV memory](https://developer.android.com/training/tv/playback/memory)):
  - أجهزة شائعة فيها **1GB**، وواجهتها 720p، و`isLowRamDevice()=true`.
  - الهدف: الرسوميات **30–40MB**، والمجموع الموصى به ≤ **200MB** والحد الأقصى **280MB**.
  - لا تُحمَّل صور بدقة أعلى من دقة الواجهة.
  - ويُستعمل `ActivityManager.isLowRamDevice()` بدل تخمين حجم الذاكرة.
- **جودة تطبيقات TV** ([TV app quality](https://developer.android.com/docs/quality-guidelines/tv-app-quality)):
  - TV-DP: كل شيء يعمل بأزرار الاتجاه الخمسة.
  - TV-OV: لا نص مقطوع عند حواف الشاشة.
  - TV-ME: احترام حدود الذاكرة.
  - TV-BP: يُستحسن استعمال Baseline Profiles لتقليل التقطّع.
- **Compose for TV**:
  - مستقر: `tv-material 1.1.0` و`tv-foundation 1.0.0` (٦ مايو ٢٠٢٦)، وأُزيلت قوائم Tv Lazy ([الإصدارات](https://developer.android.com/jetpack/androidx/releases/tv)).
  - **Leanback صار مهملاً رسمياً**: «Use Compose for TV instead» ([leanback](https://developer.android.com/jetpack/androidx/releases/leanback)).
- **Google TV**:
  - إعادة تصميم الشاشة الرئيسية (سبتمبر–نوفمبر ٢٠٢٥) كانت في الأساس إعادة ترتيب: شريط علوي من ٣ تبويبات (Home/Live/Apps) وأيقونات للبحث والشاشة الحالمة والإعدادات ([9to5Google](https://9to5google.com/2025/11/13/google-tv-homescreen-redesign-2025/)).
  - تطبيق Google TV أخذ لغة Material 3 Expressive ([9to5Google](https://9to5google.com/2025/08/23/google-tv-app-material-3-expressive/)).
- **Android 16 للتلفاز** ([release notes](https://developer.android.com/tv/release/16)): الجديد MediaQuality وIAMF وتحسينات CEC والنواة 64-bit. **لا تغييرات** في التركيز أو الحركة أو الـ launcher.
- **Apple tvOS 26**:
  - مادة **Liquid Glass** تعكس ما حولها وتكسره بالرسم الآني، لكنها **تحتاج Apple TV 4K من الجيل الثاني أو أحدث** ([Apple Newsroom](https://www.apple.com/newsroom/2025/06/apple-tv-brings-a-beautiful-redesign-and-enhanced-home-entertainment-experience)، [MacStories](https://www.macstories.net/news/tvos-26-the-macstories-overview/)).
  - الدرس لنا: Apple نفسها تحصر الزجاج الحقيقي في العتاد القوي.
- **Samsung**: صار One UI يغطي Tizen، فاقتربت الأيقونات من شكل أيقونات الهاتف ([SamMobile](https://www.sammobile.com/news/our-full-tour-of-2025-samsung-tv-experience-with-improved-one-ui/)). الاتجاه العام عند الجميع: واجهة أبسط وأقل تبويبات وزجاج خفيف.
- **AGSL / RenderEffect**:
  - `RenderEffect` (API 31) **أغلى من الرسم المخصص**، ويطمس محتوى الـ View نفسه فقط، ولا يطمس ما خلفه ([AGSL guide](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl)، [Blurring the lines](https://medium.com/androiddevelopers/blurring-the-lines-4fd33821b83c)).
  - نصف قطر الطمس 0 غير مقبول؛ لإزالة الطمس نمرّر `null`.
- **Rive**: حجم التشغيل على أندرويد نحو **2.4MB تنزيلاً و7MB تثبيتاً** لكل ABI ([Rive sizes](https://rive.app/docs/runtimes/runtime-sizes.md)). وLottie مكتبة خارجية كذلك.
- **تنبيه**: قيم نوابض M3 (stiffness/damping) لم أجدها منشورة في الصفحات التي فتحتها. القيم في الكود مضبوطة يدوياً وقريبة من رموز Compose المعروفة (نحو 0.9/700 للحركة القياسية و0.8/380 للحركة التعبيرية).

## ٢) التصنيف
**(أ) يمكن استعماله الآن بواجهات النظام (مع بدائل للأجهزة الأقدم)**
1. تكبير + `translationZ` + حلقة توهج متدرجة (مرجاني إلى كوبالتي) عند التركيز. ظل ملوّن عبر `setOutlineSpotShadowColor` من API 28، ودونه حلقة فقط.
2. نابض مكتوب يدوياً (`Spring` يعمل كـ TimeInterpolator) و`PathInterpolator` بمنحنيات M3.
3. تمرير الصفوف إلى خط ارتكاز ثابت (keyline) على طريقة Google TV، مع تسريع عند الضغط المستمر.
4. زجاج «رخيص» بـ `GlassDrawable` يعمل على كل الإصدارات. وزجاج مُطمَّس حقيقي بنسخة صغيرة مطموسة مرة واحدة (`softwareBlur`) مع `FrostedDrawable`.
5. طمس المحتوى خلف الحوارات بـ `RenderEffect` من API 31 (وتعتيم فقط دون ذلك أو على أجهزة low-RAM).
6. خلفية متوهجة متحركة بـ AGSL `RuntimeShader` من API 33، وبديلها `LinearGradient` + `RadialGradient`. معها dither يمنع ظهور الشرائط اللونية في البنفسجي الداكن.
7. ميلان خفيف (parallax tilt) بمقدار 3° يأتي من جهة الدخول ثم يستقر. يُطفأ على low-RAM ومع تقليل الحركة.
8. احترام `ANIMATOR_DURATION_SCALE` و`ValueAnimator.areAnimatorsEnabled()`، ومراقب للإطارات يخفّف التأثيرات تلقائياً عند التقطّع.
9. إزاحة بكسلات لمنع الاحتراق في «سكينة».

**(ب) يحتاج مكتبة أو ترحيلاً (لا يُنصح به الآن)**
- **Compose for TV**:
  - الفائدة: تركيز جاهز، وبطاقات وImmersiveList (بنموذج يُبنى يدوياً)، والاتجاه الرسمي.
  - الكلفة: Kotlin وAndroidX وCompose كاملاً، وبناء غير متصل يحتاج مستودع Maven.
  - الذاكرة: يزيد ذاكرة البداية على أجهزة 1GB.
  - الحجم: إعادة كتابة TvHome (٤٢٥٦ سطراً).
  - **الحكم**: يؤجَّل، ويُعاد النظر فيه إذا سمح البناء بـ AndroidX.
- **Leanback**: مهمل رسمياً. **لا**.
- **Lottie / Rive**: الفائدة رسوم مصممين جاهزة. الكلفة مكتبة وملفات .so بـ 2–7MB. AnimatedVectorDrawable المدمج يكفي للأيقونات الصغيرة (مؤشر البث المباشر، الأذان). **لا الآن**.

**(ج) يُتجنَّب على التلفاز**
- طمس آني لكل بطاقة أو لخلفية تتحرك، على الأجهزة الضعيفة: offscreen pass في كل إطار.
- تكبير فوق 1.1، أو تكبير بطاقات نصية عريضة أكثر من 1.04 (ضبابية في النص وتداخل).
- ميلان فوق 4°، أو parallax يتبع كل ضغطة، أو حركة دائمة سريعة (دوار الحركة على مسافة ٣ أمتار).
- عناصر ونصوص داخل الهامش الآمن (58dp/28dp)، وتمرير يتأخر عن ضغطة الزر الممسوكة.
- حلقات رسوم لانهائية مخفية تواصل العمل، وصور خلفية بدقة 4K على واجهة 720p أو 1080p.
- ظلال شفافة كبيرة متراكبة فوق بعضها (overdraw).

## ٣) التوصيات مرتبة
1. **توحيد التركيز** عبر `SaraTvMotion.attachFocus`:
   - التكبير حسب النوع (الأيقونات 1.10، البطاقات 1.08، البطاقات العريضة والنصية 1.04، الأزرار 1.05).
   - حلقة مرجانية إلى كوبالتية، ونابض خفيف.
   - يحل محل `Metrics.animateFocus` وحلقة اللون الذهبي المكررة في TvHome.
2. **تمرير الصفوف إلى keyline**: `KeylineHorizontalScrollView`، يكون فيها العنصر المركّز عند 58dp من حافة البداية (اليمين في RTL)، وبمدة 90ms عند الضغط المستمر.
3. **تحويل البطاقات إلى زجاج «رخيص»** (`GlassDrawable`)، والزجاج المطموس الحقيقي فقط فوق خلفية ثابتة (`softwareBlur` + `FrostedDrawable`).
4. **خلفية حية للشاشة الرئيسية و«سكينة»** بـ `AmbientGlowView`:
   - AGSL على API 33+، وتدرّج ثابت على الأجهزة الضعيفة.
   - الشاشة الرئيسية: 15fps وشدة 0.35. «سكينة»: 24fps وشدة 0.6.
   - مع إزاحة منع الاحتراق.
5. **سياسة حركة واحدة**:
   - `reduceMotion()` و`lowRam()` و`FrameBudget` تحدد كل تأثير زخرفي.
   - طمس الحوارات بـ `setOverlayBlur` على API 31+ فقط.

## ٤) مواصفات الحركة والتركيز في سارة
| العنصر | القيمة |
|---|---|
| التكبير | أيقونات 1.10 · بطاقات 1.08 · بطاقات عريضة ونصية 1.04 · أزرار 1.05 |
| الارتفاع | translationZ من 8 إلى 10dp (4dp على low-RAM)، وظل ملوّن من API 28 |
| حلقة التركيز | 2.5dp متدرجة (#FF7A6B إلى #4C6FFF) + هالة داخلية شفافيتها 18% |
| الدخول | نابض (ζ=0.82، k=520) ≈ 330ms، وتجاوز ≈ 1.5% · أو 180ms بمنحنى emphasized-decelerate (0.05,0.7,0.1,1) |
| الخروج | 130ms بمنحنى emphasized-accelerate (0.3,0,0.8,0.15) |
| الضغط | انخفاض إلى 0.96 خلال 90ms ثم العودة خلال 180ms |
| الميلان | ‎±3° rotationY من جهة الدخول، ويستقر خلال المدة نفسها. للبطاقات فقط |
| تمرير الصف | 220ms بمنحنى standard (0.2,0,0,1). وعند الضغط المستمر (أقل من 140ms بين الضغطات): 90ms خطي |
| تمرير عمودي | الصف المركّز يصعد إلى keyline علوي ثابت (مقترح 96dp) |
| انتقال الصفحات | تلاشٍ مع انزلاق 24dp خلال 250–300ms (القرآن والراديو) |
| ميزانية الإطار | 16.6ms (60Hz). يُخفَّف تلقائياً إذا تجاوز أكثر من 25% من الإطارات 1.5× الميزانية خلال 2 ثانية |
| تقليل الحركة | `ANIMATOR_DURATION_SCALE=0`: تغيير فوري، بلا ميلان ولا انجراف (الإزاحة ضد الاحتراق تبقى) |

## ٥) أين تُطبَّق
- **صفوف الشاشة الرئيسية وبطاقاتها**: `Spec.card` + `GlassDrawable` + `KeylineHorizontalScrollView`. ويُعطى `setClipToPadding(false)` حتى لا تُقص البطاقة عند تكبيرها.
- **شبكة التطبيقات والمجلدات**: `Spec.icon`. يُستبدل بها `focusGrow` و`M.animateFocus` في TvHome (قرب السطر ١٧٤٧) وفي مربعات المجلد (قرب السطر ٢١١٣). لا ميلان في الشبكة.
- **صفحات القرآن والراديو والأخبار**:
  - `Spec.wide` للبطاقات و`Spec.button` لأزرار التشغيل.
  - `setOverlayBlur(content, true, 24dp)` عند فتح قائمة السور أو حوار.
  - مؤشر «مباشر» بـ AnimatedVectorDrawable.
- **«سكينة» (الشاشة الحالمة)**:
  - `AmbientGlowView` بـ 24fps وشدة 0.6، ونص أبيض كبير.
  - `startBurnInShift(clock, 4dp, 45000)`.
  - لا حركة سريعة.

## ٦) طريقة الربط (لم أفعلها، ملفاتي جديدة فقط)
```java
// في TvHome.focusGrow بدل جسمه:
SaraTvMotion.Spec s = isGridTile ? SaraTvMotion.Spec.icon(home) : SaraTvMotion.Spec.card(home);
s.radiusDp = cornerRadiusPx / home.getResources().getDisplayMetrics().density;
SaraTvMotion.attachFocus(target, s);   // يحتفظ بأي مستمع تركيز سابق ويستدعيه أولاً
// المستمع الحالي (lastFocusedId وscrollTileIntoView) يُضبط قبل attachFocus كي يُسلسَل.

// الخلفية:
SaraTvGlass.AmbientGlowView bg = new SaraTvGlass.AmbientGlowView(home, 0.35f, 15);
root.addView(bg, 0, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

// في onResume وonPause في HomeActivity:
SaraTvMotion.FrameBudget.start(this);
SaraTvMotion.FrameBudget.stop();
```
- `attachFocus` يضع `setForeground(FocusRing)`، فيجب حذف `v.setForeground(ring)` القديم من المستمع المسلسل حتى لا يكتب فوق الحلقة الجديدة.
- `GlassDrawable` يأخذ مستوى التركيز تلقائياً إذا كان هو خلفية الـ View.

## ٧) المخاطر
- لم يُترجَم الكود مع android.jar هنا. فحص ecj لم يُظهر غير أخطاء الرموز غير المحلولة، والتحقق الحقيقي في CI.
- كل الواجهات المستعملة موجودة في API 26 أو محمية بفحص الإصدار، والكود الخاص بـ API 31 و33 معزول في صنفَي `Api31` و`Api33`.
- ترجمة AGSL تتم وقت التشغيل، وعند فشلها يُستعمل التدرّج البديل تلقائياً (try/catch). يجب تجربتها على جهاز API 33 حقيقي.
- `FrostedDrawable` لا يعيد الرسم وحده عند التمرير، فيجب استدعاء `invalidate()` من `OnScrollChangeListener`.
- `FrameBudget` يقيس تأخر الـ Choreographer في الخيط الرئيسي (تقريب)، ويتوقف بعد 20 ثانية لتوفير الطاقة.
- الميلان يحتاج `clipChildren=false` في الأب حتى لا يُقص، ويُترك مطفأً في الشبكة الكثيفة.
