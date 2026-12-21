# Mahami — مهامي

**Mahami** is a highly customizable task and focus app for Android, made for anyone, anywhere. Shape it your way: your language, your theme, your fonts, your backgrounds, your sounds, and even your focus clock.

**مهامي** تطبيق مهام وتركيز لأندرويد قابل للتخصيص بدرجة كبيرة، لأي شخص في العالم. شكّله على ذوقك: لغتك، ثيمك، خطوطك، خلفياتك، أصواتك، وحتى ساعة التركيز الخاصة بك.

## English

### Features

- **Tasks:** reminders, recurring tasks, subtasks, categories, tags, priorities, projects, habits, attachments, archive and trash, undo.
- **Focus:** Pomodoro timer with animated clock designs, optional app blocking, focus sounds and a sound mixer, productivity statistics.
- **Customization:** 16 complete visual themes (background, fonts, shapes, transitions and clock), per-section fonts and colors, free color picker, custom backgrounds and sounds, and clock templates you can save under your own name.
- **Languages:** Arabic, English, Français, Español, Türkçe and اردو built in, with automatic RTL/LTR. The optional AI assistant can create and add new languages.
- **Optional AI assistant:** works with your own API keys (Meta, Gemini, ChatGPT, Groq, OpenRouter, or any OpenAI-compatible provider). It can create tasks, change settings and themes, design focus clocks, and generate backgrounds and languages — always through safe, undoable actions. The app works fully without it.
- **Sync (optional):** through a single JSON file in your own Google Drive, plus optional Google Tasks / Microsoft To Do bridges.
- **Privacy:** no accounts, no analytics, no ads, no developer servers. API keys are stored encrypted on-device only and are never synced or exported.
- **Extras:** home-screen widget, calendar, PIN/biometric lock, voice input, quick add, morning plan and evening review, tablet two-column layout. Android 8 and newer.

### Build

Native Android in plain Java — no AndroidX, no Gradle, no external dependencies.

Requirements: JDK 17+ and Android SDK 36 (`platforms;android-36`, `build-tools;36.0.0`).

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # builds build/mahami-debug.apk
./run-tests.sh    # runs the JVM test suite
```

### License

Apache License 2.0 — see [LICENSE](LICENSE). Bundled fonts, backgrounds, sounds and tones are freely licensed and documented in [LICENSES/ASSETS.md](LICENSES/ASSETS.md). See also [PRIVACY.md](PRIVACY.md), [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md).

---

## العربية

### الميزات

- **المهام:** تذكيرات، مهام متكررة، مهام فرعية، تصنيفات، وسوم، أولويات، مشاريع، عادات، مرفقات، أرشفة وسلة محذوفات، وتراجع.
- **التركيز:** مؤقّت بومودورو بساعات متحركة، حظر تطبيقات اختياري، أصوات تركيز وخلاط أصوات، وإحصائيات إنتاجية.
- **التخصيص:** 16 ثيماً بصرياً كاملاً (خلفية وخطوط وأشكال وانتقالات وساعة)، خطوط وألوان لكل قسم، منتقي ألوان حر، خلفيات وأصوات خاصة، وقوالب ساعة تحفظها باسمك.
- **اللغات:** العربية وEnglish وFrançais وEspañol وTürkçe واردو مدمجة، باتجاه تلقائي RTL/LTR. ويستطيع مساعد الذكاء الاختياري إنشاء لغات جديدة وإضافتها.
- **مساعد ذكاء اختياري:** يعمل بمفاتيح API الخاصة بك (Meta أو Gemini أو ChatGPT أو Groq أو OpenRouter أو أي مزوّد متوافق مع OpenAI). ينشئ المهام، ويغيّر الإعدادات والثيمات، ويصمّم ساعات التركيز، ويولّد الخلفيات واللغات — دائماً بإجراءات آمنة قابلة للتراجع. والتطبيق يعمل كاملاً بدونه.
- **المزامنة (اختيارية):** عبر ملف JSON واحد في Google Drive الخاص بك، مع جسور اختيارية إلى Google Tasks وMicrosoft To Do.
- **الخصوصية:** لا حسابات، لا تحليلات، لا إعلانات، لا خوادم للمطوّر. مفاتيح API محفوظة مشفرة على الجهاز فقط ولا تُزامَن ولا تُصدَّر.
- **إضافات:** ودجت للشاشة الرئيسية، تقويم، قفل بـPIN أو بصمة/وجه، إدخال صوتي، إضافة سريعة، خطة صباحية ومراجعة مسائية، وتخطيط عمودين للألواح. يعمل على أندرويد 8 فأحدث.

### البناء

أندرويد أصلي بلغة Java فقط — بلا AndroidX وبلا Gradle وبلا تبعيات خارجية.

المتطلبات: JDK 17 أو أحدث وAndroid SDK 36 ‏(`platforms;android-36` و`build-tools;36.0.0`).

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # يبني build/mahami-debug.apk
./run-tests.sh    # يشغّل اختبارات JVM
```

### الترخيص

رخصة Apache 2.0 — انظر [LICENSE](LICENSE). الخطوط والخلفيات والأصوات والنغمات المدمجة حرة الترخيص وموثقة في [LICENSES/ASSETS.md](LICENSES/ASSETS.md). وانظر أيضاً [PRIVACY.md](PRIVACY.md) و[CHANGELOG.md](CHANGELOG.md) و[CONTRIBUTING.md](CONTRIBUTING.md) و[SECURITY.md](SECURITY.md).
