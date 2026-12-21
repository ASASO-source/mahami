# Mahami — مهامي

**Mahami** is a highly customizable task and focus app for Android, made for anyone, anywhere. Shape it your way: your language, your theme, your fonts, your backgrounds, your sounds, and even your focus clock.

**مهامي** تطبيق مهام وتركيز لأندرويد قابل للتخصيص بدرجة كبيرة، لأي شخص في العالم. شكّله على ذوقك: لغتك، ثيمك، خطوطك، خلفياتك، أصواتك، وحتى ساعة التركيز الخاصة بك.

**Mahami** est une application de tâches et de concentration pour Android, hautement personnalisable, pour tout le monde, partout. Façonnez-la à votre goût : votre langue, votre thème, vos polices, vos arrière-plans, vos sons, et même votre horloge de concentration.

**Mahami** es una aplicación de tareas y concentración para Android, altamente personalizable, para cualquier persona en cualquier lugar. Dale tu forma: tu idioma, tu tema, tus fuentes, tus fondos, tus sonidos e incluso tu reloj de concentración.

**Mahami**, herkes için, her yerde kullanılabilen, yüksek düzeyde özelleştirilebilir bir Android görev ve odaklanma uygulamasıdır. Kendi tarzınıza göre şekillendirin: diliniz, temanız, yazı tipleriniz, arka planlarınız, sesleriniz ve hatta odak saatiniz.

**مہامی** اینڈرائیڈ کے لیے کاموں اور توجہ کی ایک انتہائی حسبِ منشا ایپ ہے، دنیا میں ہر کسی کے لیے۔ اسے اپنے انداز میں ڈھالیں: آپ کی زبان، آپ کی تھیم، آپ کے فونٹس، آپ کے پس منظر، آپ کی آوازیں، اور حتیٰ کہ آپ کی توجہ کی گھڑی۔

---

## Screenshots — لقطات الشاشة

| Tasks — المهام | Focus — التركيز | Assistant — المساعد | Stats — الإحصائيات |
|---|---|---|---|
| ![Tasks](fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg) | ![Focus](fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg) | ![Assistant](fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg) | ![Stats](fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg) |
| ![المهام](fastlane/metadata/android/ar/images/phoneScreenshots/1.jpg) | ![التركيز](fastlane/metadata/android/ar/images/phoneScreenshots/2.jpg) | ![المساعد](fastlane/metadata/android/ar/images/phoneScreenshots/3.jpg) | ![الإحصائيات](fastlane/metadata/android/ar/images/phoneScreenshots/4.jpg) |

---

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

Native Android in plain Java — no AndroidX, no Gradle, no external dependencies. Requirements: JDK 17+ and Android SDK 36.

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

أندرويد أصلي بلغة Java فقط — بلا AndroidX وبلا Gradle وبلا تبعيات خارجية. المتطلبات: JDK 17 أو أحدث وAndroid SDK 36.

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # يبني build/mahami-debug.apk
./run-tests.sh    # يشغّل اختبارات JVM
```

### الترخيص

رخصة Apache 2.0 — انظر [LICENSE](LICENSE). الخطوط والخلفيات والأصوات والنغمات المدمجة حرة الترخيص وموثقة في [LICENSES/ASSETS.md](LICENSES/ASSETS.md). وانظر أيضاً [PRIVACY.md](PRIVACY.md) و[CHANGELOG.md](CHANGELOG.md) و[CONTRIBUTING.md](CONTRIBUTING.md) و[SECURITY.md](SECURITY.md).

---

## Français

### Fonctionnalités

- **Tâches :** rappels, tâches récurrentes, sous-tâches, catégories, étiquettes, priorités, projets, habitudes, pièces jointes, archives et corbeille, annulation.
- **Concentration :** minuteur Pomodoro avec des horloges animées, blocage d'applications optionnel, sons de concentration et mixeur de sons, statistiques de productivité.
- **Personnalisation :** 16 thèmes visuels complets (arrière-plan, polices, formes, transitions et horloge), polices et couleurs par section, sélecteur de couleur libre, arrière-plans et sons personnalisés, et modèles d'horloge à enregistrer sous votre nom.
- **Langues :** arabe, English, Français, Español, Türkçe et اردو intégrés, avec direction RTL/LTR automatique. L'assistant IA optionnel peut créer et ajouter de nouvelles langues.
- **Assistant IA optionnel :** fonctionne avec vos propres clés API (Meta, Gemini, ChatGPT, Groq, OpenRouter ou tout fournisseur compatible OpenAI). Il peut créer des tâches, changer les réglages et les thèmes, concevoir des horloges de concentration et générer arrière-plans et langues — toujours par des actions sûres et annulables. L'application fonctionne entièrement sans lui.
- **Synchronisation (optionnelle) :** par un seul fichier JSON dans votre propre Google Drive, plus des passerelles optionnelles vers Google Tasks et Microsoft To Do.
- **Confidentialité :** aucun compte, aucune analyse, aucune publicité, aucun serveur du développeur. Les clés API sont chiffrées sur l'appareil uniquement et ne sont jamais synchronisées ni exportées.
- **Extras :** widget d'écran d'accueil, calendrier, verrouillage PIN/biométrique, saisie vocale, ajout rapide, plan du matin et bilan du soir, disposition en deux colonnes sur tablette. Android 8 et plus récent.

### Compilation

Android natif en Java pur — sans AndroidX, sans Gradle, sans dépendances externes. Prérequis : JDK 17+ et Android SDK 36.

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # compile build/mahami-debug.apk
./run-tests.sh    # lance les tests JVM
```

### Licence

Licence Apache 2.0 — voir [LICENSE](LICENSE). Les polices, arrière-plans, sons et tonalités intégrés sont sous licences libres, documentées dans [LICENSES/ASSETS.md](LICENSES/ASSETS.md). Voir aussi [PRIVACY.md](PRIVACY.md), [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) et [SECURITY.md](SECURITY.md).

---

## Español

### Funciones

- **Tareas:** recordatorios, tareas recurrentes, subtareas, categorías, etiquetas, prioridades, proyectos, hábitos, adjuntos, archivo y papelera, deshacer.
- **Concentración:** temporizador Pomodoro con relojes animados, bloqueo opcional de aplicaciones, sonidos de concentración y mezclador de sonidos, estadísticas de productividad.
- **Personalización:** 16 temas visuales completos (fondo, fuentes, formas, transiciones y reloj), fuentes y colores por sección, selector de color libre, fondos y sonidos personalizados, y plantillas de reloj que puedes guardar con tu nombre.
- **Idiomas:** árabe, English, Français, Español, Türkçe y اردو integrados, con dirección RTL/LTR automática. El asistente de IA opcional puede crear y añadir idiomas nuevos.
- **Asistente de IA opcional:** funciona con tus propias claves API (Meta, Gemini, ChatGPT, Groq, OpenRouter o cualquier proveedor compatible con OpenAI). Puede crear tareas, cambiar ajustes y temas, diseñar relojes de concentración y generar fondos e idiomas, siempre con acciones seguras y reversibles. La aplicación funciona por completo sin él.
- **Sincronización (opcional):** mediante un único archivo JSON en tu propio Google Drive, además de puentes opcionales a Google Tasks y Microsoft To Do.
- **Privacidad:** sin cuentas, sin analíticas, sin anuncios, sin servidores del desarrollador. Las claves API se guardan cifradas solo en el dispositivo y nunca se sincronizan ni se exportan.
- **Extras:** widget de pantalla de inicio, calendario, bloqueo con PIN/biometría, entrada de voz, añadido rápido, plan de mañana y revisión de noche, diseño de dos columnas en tableta. Android 8 y posterior.

### Compilación

Android nativo en Java puro: sin AndroidX, sin Gradle y sin dependencias externas. Requisitos: JDK 17+ y Android SDK 36.

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # compila build/mahami-debug.apk
./run-tests.sh    # ejecuta las pruebas JVM
```

### Licencia

Licencia Apache 2.0: consulta [LICENSE](LICENSE). Las fuentes, fondos, sonidos y tonos integrados tienen licencias libres documentadas en [LICENSES/ASSETS.md](LICENSES/ASSETS.md). Consulta también [PRIVACY.md](PRIVACY.md), [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) y [SECURITY.md](SECURITY.md).

---

## Türkçe

### Özellikler

- **Görevler:** hatırlatıcılar, yinelenen görevler, alt görevler, kategoriler, etiketler, öncelikler, projeler, alışkanlıklar, ekler, arşiv ve çöp kutusu, geri alma.
- **Odaklanma:** animasyonlu saat tasarımlarıyla Pomodoro zamanlayıcısı, isteğe bağlı uygulama engelleme, odak sesleri ve ses mikseri, üretkenlik istatistikleri.
- **Özelleştirme:** 16 eksiksiz görsel tema (arka plan, yazı tipleri, şekiller, geçişler ve saat), bölüm başına yazı tipi ve renkler, serbest renk seçici, özel arka planlar ve sesler, kendi adınızla kaydedebileceğiniz saat şablonları.
- **Diller:** Arapça, English, Français, Español, Türkçe ve اردو yerleşik, otomatik RTL/LTR yönüyle. İsteğe bağlı yapay zekâ asistanı yeni diller oluşturup ekleyebilir.
- **İsteğe bağlı yapay zekâ asistanı:** kendi API anahtarlarınızla çalışır (Meta, Gemini, ChatGPT, Groq, OpenRouter veya OpenAI uyumlu herhangi bir sağlayıcı). Görev oluşturabilir, ayarları ve temaları değiştirebilir, odak saatleri tasarlayabilir, arka planlar ve diller üretebilir — her zaman güvenli ve geri alınabilir eylemlerle. Uygulama onsuz da eksiksiz çalışır.
- **Eşitleme (isteğe bağlı):** kendi Google Drive'ınızdaki tek bir JSON dosyası üzerinden, ayrıca isteğe bağlı Google Tasks / Microsoft To Do köprüleri.
- **Gizlilik:** hesap yok, analiz yok, reklam yok, geliştirici sunucusu yok. API anahtarları yalnızca cihazda şifreli saklanır; asla eşitlenmez veya dışa aktarılmaz.
- **Ekstralar:** ana ekran widget'ı, takvim, PIN/biyometrik kilit, sesli giriş, hızlı ekleme, sabah planı ve akşam değerlendirmesi, tablette iki sütunlu düzen. Android 8 ve sonrası.

### Derleme

Saf Java ile yerel Android — AndroidX yok, Gradle yok, harici bağımlılık yok. Gereksinimler: JDK 17+ ve Android SDK 36.

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # build/mahami-debug.apk derler
./run-tests.sh    # JVM testlerini çalıştırır
```

### Lisans

Apache License 2.0 — bkz. [LICENSE](LICENSE). Yerleşik yazı tipleri, arka planlar, sesler ve tonlar özgür lisanslıdır ve [LICENSES/ASSETS.md](LICENSES/ASSETS.md) içinde belgelenmiştir. Ayrıca bkz. [PRIVACY.md](PRIVACY.md), [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) ve [SECURITY.md](SECURITY.md).

---

## اردو

### خصوصیات

- **کام:** یاد دہانیاں، دہرائے جانے والے کام، ذیلی کام، زمرے، ٹیگز، ترجیحات، منصوبے، عادات، منسلکات، آرکائیو اور کوڑے دان، واپس لیں۔
- **توجہ:** متحرک گھڑیوں کے ساتھ پومودورو ٹائمر، اختیاری ایپ بلاکنگ، توجہ کی آوازیں اور ساؤنڈ مکسر، پیداواری اعداد و شمار۔
- **حسبِ منشا:** 16 مکمل بصری تھیمز (پس منظر، فونٹس، اشکال، منتقلیاں اور گھڑی)، ہر حصے کے لیے فونٹس اور رنگ، آزاد رنگ منتخب کنندہ، اپنے پس منظر اور آوازیں، اور گھڑی کے سانچے جو آپ اپنے نام سے محفوظ کر سکتے ہیں۔
- **زبانیں:** عربی، English، Français، Español، Türkçe اور اردو شامل، خودکار RTL/LTR سمت کے ساتھ۔ اختیاری AI معاون نئی زبانیں بنا کر شامل کر سکتا ہے۔
- **اختیاری AI معاون:** آپ کی اپنی API کلیدوں کے ساتھ کام کرتا ہے (Meta، Gemini، ChatGPT، Groq، OpenRouter یا کوئی بھی OpenAI ہم آہنگ فراہم کنندہ)۔ یہ کام بنا سکتا ہے، ترتیبات اور تھیمز بدل سکتا ہے، توجہ کی گھڑیاں ڈیزائن کر سکتا ہے، اور پس منظر و زبانیں بنا سکتا ہے — ہمیشہ محفوظ اور واپس لیے جا سکنے والے اقدامات سے۔ ایپ اس کے بغیر بھی مکمل کام کرتی ہے۔
- **ہم آہنگی (اختیاری):** آپ کے اپنے Google Drive میں ایک JSON فائل کے ذریعے، نیز Google Tasks اور Microsoft To Do کے اختیاری پل۔
- **رازداری:** کوئی اکاؤنٹ نہیں، کوئی تجزیات نہیں، کوئی اشتہار نہیں، کوئی ڈویلپر سرور نہیں۔ API کلیدیں صرف ڈیوائس پر خفیہ محفوظ ہیں اور کبھی ہم آہنگ یا برآمد نہیں ہوتیں۔
- **اضافی:** ہوم اسکرین وِجٹ، کیلنڈر، PIN/بایومیٹرک لاک، صوتی ان پٹ، فوری اضافہ، صبح کا منصوبہ اور شام کا جائزہ، ٹیبلیٹ پر دو کالموں کی ترتیب۔ اینڈرائیڈ 8 اور بعد کے ورژن۔

### تعمیر

خالص Java میں مقامی اینڈرائیڈ — AndroidX نہیں، Gradle نہیں، کوئی بیرونی انحصار نہیں۔ تقاضے: JDK 17+ اور Android SDK 36۔

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk
./build.sh        # build/mahami-debug.apk بناتا ہے
./run-tests.sh    # JVM ٹیسٹ چلاتا ہے
```

### لائسنس

Apache License 2.0 — دیکھیں [LICENSE](LICENSE)۔ شامل فونٹس، پس منظر، آوازیں اور دھنیں آزاد لائسنس کے تحت ہیں اور [LICENSES/ASSETS.md](LICENSES/ASSETS.md) میں دستاویزی ہیں۔ یہ بھی دیکھیں [PRIVACY.md](PRIVACY.md)، [CHANGELOG.md](CHANGELOG.md)، [CONTRIBUTING.md](CONTRIBUTING.md) اور [SECURITY.md](SECURITY.md)۔
