package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.List;

/**
 * منطق الصوت الخالص (6.6-beta، وُسّع في 6.8-beta) بلا اعتماد على أندرويد حتى يُختبر على JVM: أنواع
 * أصوات الخلفية، المزج والمستويات وحالة تشغيل كل قناة مستقلة عن مستواها، قنوات محلية من ملفات
 * الجهاز، وصفات مزج، حفظ/تحليل المزيج واختيارات النغمات (بما فيها نغمة محلية)، توليد العيّنات،
 * نغمات المراحل، وقرارات الإيقاف التلقائي وتركيز الصوت. البثّ والفكّ في AmbientEngine.
 *
 * <p>الأسماء العربية هنا مفاتيح ترجمة: الواجهة تمرّرها على I18n.t. أسماء الأصوات المحلية والوصفات
 * التي يكتبها المستخدم بيانات مستخدم لا تُترجم أبداً.
 */
public final class SoundLogic {

    private SoundLogic() {}

    // ---------- أصوات الخلفية ----------

    public static final int SOUND_RAIN = 0;
    public static final int SOUND_WIND = 1;
    public static final int SOUND_WAVES = 2;
    public static final int SOUND_FIRE = 3;
    public static final int SOUND_CAFE = 4;
    public static final int SOUND_WHITE = 5;
    public static final int SOUND_PINK = 6;
    public static final int SOUND_BROWN = 7;
    // أصوات مساعدة أُضيفت في 0.6.33 بعد الموجودة دون إعادة
    // ترقيمها، فمزيج محفوظ قديم (8 مستويات/بتات) يُفكّ كما هو
    // والقنوات الجديدة صفر مطفأة. كلها تسجيلات حقيقية CC0/ملك
    // عام موثقة في LICENSES/ASSETS.md عدا العد التنازلي الذي
    // يعيد استخدام إشارة الوقت الموثقة أصلاً بلا ملف مكرر.
    public static final int SOUND_STREAM = 8;
    public static final int SOUND_LIBRARY = 9;
    public static final int SOUND_FROGS = 10;
    public static final int SOUND_CRICKETS = 11;
    public static final int SOUND_CLASSROOM = 12;
    public static final int SOUND_FOREST = 13;
    public static final int SOUND_METRONOME = 14;
    public static final int SOUND_TICKTOCK = 15;
    public static final int SOUND_COUNTDOWN = 16;
    // 0.6.52: عشرة أصوات طبيعة وحيوانات جديدة
    public static final int SOUND_BIRDS_DAWN = 17;
    public static final int SOUND_OWL = 18;
    public static final int SOUND_BEES = 19;
    public static final int SOUND_WATERFALL = 20;
    public static final int SOUND_THUNDER_RAIN = 21;
    public static final int SOUND_GULLS = 22;
    public static final int SOUND_LEAVES_WIND = 23;
    public static final int SOUND_WOLF = 24;
    public static final int SOUND_RAIN_TENT = 25;
    public static final int SOUND_JUNGLE_NIGHT = 26;
    public static final int SOUND_COUNT = 27;

    /** أسماء الأصوات بالعربية (مفاتيح I18n) بترتيب المعرّفات. */
    public static final String[] SOUND_NAMES_AR = {
        "مطر",
        "رياح",
        "أمواج",
        "نار هادئة",
        "مقهى",
        "ضوضاء بيضاء",
        "ضوضاء وردية",
        "ضوضاء بنية",
        "جدول ماء",
        "مكتبة",
        "ضفادع ليلاً",
        "صراصير ليل",
        "قاعة دراسية",
        "طبيعة برية",
        "مترونوم",
        "تيك توك",
        "عد تنازلي",
        "طيور الفجر",
        "بوم الليل",
        "نحل المرج",
        "شلال",
        "مطر ورعد",
        "نوارس البحر",
        "حفيف الأوراق",
        "ذئب بعيد",
        "مطر على خيمة",
        "أدغال الليل"
    };

    public static String soundNameAr(int soundId) {
        if (soundId < 0 || soundId >= SOUND_COUNT) return SOUND_NAMES_AR[0];
        return SOUND_NAMES_AR[soundId];
    }

    // ---------- أحداث النغمات واختياراتها ----------

    public static final int EVENT_FOCUS_START = 0;
    public static final int EVENT_SHORT_BREAK = 1;
    public static final int EVENT_LONG_BREAK = 2;
    public static final int EVENT_COMPLETE = 3;
    public static final int EVENT_COUNT = 4;

    /** أسماء الأحداث بالعربية (مفاتيح I18n) بترتيب المعرّفات. */
    public static final String[] EVENT_NAMES_AR = {
        "بدء التركيز", "استراحة قصيرة", "استراحة طويلة", "إتمام الجلسة"
    };

    public static String eventNameAr(int event) {
        if (event < 0 || event >= EVENT_COUNT) return EVENT_NAMES_AR[0];
        return EVENT_NAMES_AR[event];
    }

    public static final int CHOICE_MUTE = 0;
    public static final int CHOICE_VIBRATE = 1;
    public static final int TONE_BELL = 2;
    public static final int TONE_CHIME = 3;
    public static final int TONE_SOFT = 4;
    public static final int TONE_DOUBLE = 5;
    public static final int TONE_RISE = 6;
    public static final int CHOICE_COUNT = 7;

    /** أسماء اختيارات النغمة بالعربية (مفاتيح I18n). */
    public static final String[] CHOICE_NAMES_AR = {
        "كتم", "اهتزاز فقط", "جرس", "رنين لطيف", "نغمة هادئة", "نبضتان", "نغمة صاعدة"
    };

    public static String choiceNameAr(int choice) {
        if (choice < 0 || choice >= CHOICE_COUNT) return CHOICE_NAMES_AR[0];
        return CHOICE_NAMES_AR[choice];
    }

    public static int clampChoice(int choice) {
        return clamp(choice, 0, CHOICE_COUNT - 1);
    }

    /** اختيار افتراضي لكل حدث عند أول تشغيل. */
    public static int defaultChoiceForEvent(int event) {
        switch (event) {
            case EVENT_SHORT_BREAK:
                return TONE_SOFT;
            case EVENT_LONG_BREAK:
                return TONE_BELL;
            case EVENT_COMPLETE:
                return TONE_CHIME;
            default:
                return TONE_RISE;
        }
    }

    public static int[] defaultToneChoices() {
        int[] choices = new int[EVENT_COUNT];
        for (int i = 0; i < EVENT_COUNT; i++) choices[i] = defaultChoiceForEvent(i);
        return choices;
    }

    // ---------- الإيقاف التلقائي لصوت الخلفية ----------

    public static final int AUTO_STOP_NEVER = 0;
    public static final int AUTO_STOP_AT_BREAK = 1;
    public static final int AUTO_STOP_AT_SESSION_END = 2;

    /** أسماء خيارات الإيقاف التلقائي بالعربية (مفاتيح I18n). */
    public static final String[] AUTO_STOP_NAMES_AR = {
        "لا إيقاف تلقائي", "عند بدء الاستراحة", "عند انتهاء الجلسة"
    };

    public static String autoStopNameAr(int mode) {
        if (mode < 0 || mode >= AUTO_STOP_NAMES_AR.length) {
            return AUTO_STOP_NAMES_AR[0];
        }
        return AUTO_STOP_NAMES_AR[mode];
    }

    public static int clampAutoStop(int mode) {
        return clamp(mode, AUTO_STOP_NEVER, AUTO_STOP_AT_SESSION_END);
    }

    /** ما يفعله صوت الخلفية عند انتقال مرحلة. */
    public static final int AMBIENT_KEEP = 0;

    /** إيقاف مؤقت أثناء الاستراحة مع استئناف عند عودة العمل. */
    public static final int AMBIENT_PAUSE_FOR_BREAK = 1;

    /** إيقاف كامل (انتهت الجلسة/الدورة). */
    public static final int AMBIENT_STOP = 2;

    /** استئناف بعد إيقاف مؤقت للاستراحة (عمل بدأ تلقائياً). */
    public static final int AMBIENT_RESUME = 3;

    /**
     * قرار صوت الخلفية عند انتقال مرحلة.
     *
     * @param sessionFinished انتهت الجلسة (مؤقّت حر) أو الدورة كاملة
     * @param nextPhase المرحلة التالية (PomodoroLogic)
     * @param nextAutoStarted المرحلة التالية بدأت تلقائياً فعلاً
     */
    public static int ambientActionOnTransition(
            int autoStopMode, boolean sessionFinished, int nextPhase, boolean nextAutoStarted) {
        int mode = clampAutoStop(autoStopMode);
        if (sessionFinished) {
            return mode == AUTO_STOP_NEVER ? AMBIENT_KEEP : AMBIENT_STOP;
        }
        if (PomodoroLogic.isBreak(nextPhase)) {
            return mode == AUTO_STOP_AT_BREAK ? AMBIENT_PAUSE_FOR_BREAK : AMBIENT_KEEP;
        }
        // مرحلة عمل تالية: استئناف إن كان الإيقاف للاستراحة وبدأت
        // تلقائياً؛ إن كانت بانتظار المستخدم يستأنف عند ضغطه بدء.
        if (mode == AUTO_STOP_AT_BREAK && nextAutoStarted) return AMBIENT_RESUME;
        return AMBIENT_KEEP;
    }

    /** إيقاف كامل عند إنهاء الجلسة يدوياً إن فعّل المستخدم أي إيقاف تلقائي. */
    public static boolean stopAmbientOnManualSessionEnd(int autoStopMode) {
        return clampAutoStop(autoStopMode) != AUTO_STOP_NEVER;
    }

    // ---------- ربط الأحداث بانتقالات المراحل ----------

    /**
     * حدث النغمة لانتقال مرحلة منتهية. الانتقال يُعلن المرحلة التالية: عمل→قصيرة نغمة الاستراحة
     * القصيرة، عمل→طويلة نغمة الطويلة، استراحة→عمل نغمة بدء التركيز، وإتمام المؤقّت الحر أو الدورة
     * نغمة الإتمام.
     */
    public static int eventForTransition(
            int mode, int finishedPhase, int nextPhase, boolean cycleCompleted) {
        if (mode == PomodoroLogic.MODE_FREE || cycleCompleted) {
            return EVENT_COMPLETE;
        }
        if (nextPhase == PomodoroLogic.PHASE_SHORT_BREAK) return EVENT_SHORT_BREAK;
        if (nextPhase == PomodoroLogic.PHASE_LONG_BREAK) return EVENT_LONG_BREAK;
        return EVENT_FOCUS_START;
    }

    /**
     * حدث النغمة عند بدء يدوي، أو -1 إن لا نغمة: الاستئناف بعد إيقاف مؤقت لا ينغّم، وبدء مرحلة
     * بانتظار المستخدم بعد انتقال نغّم أصلاً عند الانتقال فلا تكرار. البدء الطازج (جلسة جديدة/
     * إعادة تعيين/تخطي استراحة) ينغّم حسب المرحلة.
     */
    public static int eventForManualStart(int phase, boolean wasStarted, boolean finishedPending) {
        if (wasStarted || finishedPending) return -1;
        if (phase == PomodoroLogic.PHASE_SHORT_BREAK) return EVENT_SHORT_BREAK;
        if (phase == PomodoroLogic.PHASE_LONG_BREAK) return EVENT_LONG_BREAK;
        return EVENT_FOCUS_START;
    }

    // ---------- فعل التنبيه (نغمة/اهتزاز) ----------

    public static final int ALERT_NONE = 0;
    public static final int ALERT_TONE = 1;
    public static final int ALERT_VIBRATE = 2;
    public static final int ALERT_TONE_AND_VIBRATE = 3;

    /**
     * يجمع اختيار الحدث مع علمَي الإعدادات القديمين (صوت/اهتزاز انتقال المراحل) كقاطع رئيسي: كتم
     * يعني لا شيء، اهتزاز فقط يعني اهتزازاً صريحاً حتى لو أُطفئ الاهتزاز العام، ونغمة تُسمع فقط إن
     * كان الصوت العام مفعّلاً ويصاحبها اهتزاز إن كان الاهتزاز العام مفعّلاً.
     */
    public static int alertAction(int choice, boolean globalSound, boolean globalVibrate) {
        int c = clampChoice(choice);
        if (c == CHOICE_MUTE) return ALERT_NONE;
        if (c == CHOICE_VIBRATE) return ALERT_VIBRATE;
        if (!globalSound) return globalVibrate ? ALERT_VIBRATE : ALERT_NONE;
        return globalVibrate ? ALERT_TONE_AND_VIBRATE : ALERT_TONE;
    }

    public static boolean alertPlaysTone(int action) {
        return action == ALERT_TONE || action == ALERT_TONE_AND_VIBRATE;
    }

    public static boolean alertVibrates(int action) {
        return action == ALERT_VIBRATE || action == ALERT_TONE_AND_VIBRATE;
    }

    // ---------- تركيز الصوت (AudioFocus) ----------

    // قيم تعكس AudioManager حتى يمرّرها المحرك كما هي.
    public static final int FOCUS_GAIN = 1;
    public static final int FOCUS_LOSS = -1;
    public static final int FOCUS_LOSS_TRANSIENT = -2;
    public static final int FOCUS_LOSS_TRANSIENT_CAN_DUCK = -3;

    public static final int FOCUS_ACTION_NONE = 0;

    /** إيقاف مؤقت مع استئناف عند عودة التركيز (مكالمة/تنبيه). */
    public static final int FOCUS_ACTION_PAUSE_RESUMABLE = 1;

    /** إيقاف مؤقت دون استئناف تلقائي (تطبيق وسائط آخر أخذ التركيز). */
    public static final int FOCUS_ACTION_PAUSE_MANUAL = 2;

    /** خفض المستوى مؤقتاً بدل الإيقاف. */
    public static final int FOCUS_ACTION_DUCK = 3;

    /** عودة التركيز: استئناف/رفع الخفض. */
    public static final int FOCUS_ACTION_RESTORE = 4;

    public static int focusAction(int focusChange, boolean wasPlaying) {
        switch (focusChange) {
            case FOCUS_GAIN:
                return FOCUS_ACTION_RESTORE;
            case FOCUS_LOSS:
                return wasPlaying ? FOCUS_ACTION_PAUSE_MANUAL : FOCUS_ACTION_NONE;
            case FOCUS_LOSS_TRANSIENT:
                return wasPlaying ? FOCUS_ACTION_PAUSE_RESUMABLE : FOCUS_ACTION_NONE;
            case FOCUS_LOSS_TRANSIENT_CAN_DUCK:
                return wasPlaying ? FOCUS_ACTION_DUCK : FOCUS_ACTION_NONE;
            default:
                return FOCUS_ACTION_NONE;
        }
    }

    // ---------- المزيج والمستويات ----------

    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static int clampLevel(int level) {
        return clamp(level, 0, 100);
    }

    /** مستوى منزلق 0..100 إلى كسب خطي بمنحنى إدراكي (تربيعي). */
    public static double levelToGain(int level) {
        double x = clampLevel(level) / 100.0;
        return x * x;
    }

    /** مستوى قناة عند تشغيلها أول مرة وهي صفر (لا صمت مفاجئ). */
    public static final int DEFAULT_CHANNEL_LEVEL = 60;

    /** قناة صوت محلي داخل المزيج: معرّف ملف ومستوى وحالة تشغيل. */
    public static final class LocalChannel {
        public final String id;
        public int level;
        public boolean enabled;

        public LocalChannel(String id, int level, boolean enabled) {
            this.id = sanitizeLocalId(id);
            this.level = clampLevel(level);
            this.enabled = enabled;
        }

        public LocalChannel copy() {
            return new LocalChannel(id, level, enabled);
        }
    }

    /**
     * مزيج صوت الخلفية (6.8-beta): مستوى عام، ولكل قناة مدمجة أو محلية مستوى وحالة تشغيل مستقلة
     * عنه. فصل «مطفأة» عن «مستواها صفر» هو إصلاح جذر ملاحظة «القنوات 0٪ رغم عمل الصوت»: في 6.7 كان
     * الصفر هو حالة الإطفاء الوحيدة، فإطفاء قناة يمحو مستواها، وكانت ثلاث نسخ للحالة (المحفوظة،
     * ونسخة الواجهة، ونسخة محرك البث) بلا مصالحة بينها. الآن المستوى يبقى محفوظاً عند الإطفاء،
     * والمنزلق والنسبة يعرضانه دائماً، وزر القناة يعرض حالة تشغيلها، والمصدر الموحّد في
     * AmbientEngine.
     *
     * <p>ومن 0.6.34 حالة ثالثة مستقلة: «مضافة» (added). الخلاط لا يعرض قنوات ثابتة افتراضية
     * (مطر/رياح/أمواج/نار/مقهى أو غيرها)؛ القناة تظهر فيه فقط إن أُضيفت فعلاً من منتقي الأصوات أو
     * من وصفة مزج، وتبقى ظاهرة مطفأةً حتى تُزال صراحة بزر الإزالة. الإطفاء وخفض المستوى للصفر لا
     * يزيلانها، والإزالة تطفئها وتحفظ مستواها لإعادة إضافتها لاحقاً.
     *
     * <p>نسخ دفاعية؛ التعديل عبر الحقول/الدوال ثم copy() عند الحفظ/البث حتى لا تتغير نسخة قيد
     * التشغيل.
     */
    public static final class Mix {
        public int master = 70;
        public final int[] levels = new int[SOUND_COUNT];
        public final boolean[] enabled = new boolean[SOUND_COUNT];

        /** قنوات أُضيفت للخلاط فعلاً (منتقٍ/وصفة) فتظهر فيه. */
        public final boolean[] added = new boolean[SOUND_COUNT];

        public final List<LocalChannel> locals = new ArrayList<>();

        /** true إن فُكّ هذا المزيج من صيغة 6.7 (v1) ورُحّل. */
        public boolean migratedFromV1 = false;

        public Mix() {
            // مزيج نظيف: لا قناة مضافة ولا مسموعة افتراضياً
            // (0.6.34)؛ لا مطر ثابت يظهر أو يعمل قبل أن يضيف
            // المستخدم صوتاً من المنتقي أو وصفة.
            // توافق API ما قبل 6.8: ضبط levels[] مباشرة كان يعني
            // التشغيل، فالعلم مفعّل افتراضياً والقناة صامتة
            // بمستواها الصفر حتى يُرفع، ورفعه مباشرة يجعلها
            // مضافة ضمناً (isAdded). العرض/السمع يميّزان
            // «مسموعة» (isAudible) عن العلم الخام، وكل مسارات
            // الحفظ/الفكّ والواجهة تضبط العلم صراحة.
            for (int i = 0; i < SOUND_COUNT; i++) enabled[i] = true;
        }

        /** مزيج افتراضي نظيف بلا أي قناة (إعادة الضبط السريعة). */
        public static Mix defaultMix() {
            return new Mix();
        }

        public Mix copy() {
            Mix m = new Mix();
            m.master = clampLevel(master);
            for (int i = 0; i < SOUND_COUNT; i++) {
                m.levels[i] = clampLevel(levels[i]);
                m.enabled[i] = enabled[i];
                // تثبيت «مضافة» الضمنية للمسموعة فعلاً حتى لا
                // تضيع قناة تعمل عند الحفظ بصيغة v3
                m.added[i] = added[i] || (enabled[i] && m.levels[i] > 0);
            }
            m.locals.clear();
            for (LocalChannel local : locals) {
                if (local != null && !local.id.isEmpty()) {
                    m.locals.add(local.copy());
                }
            }
            m.migratedFromV1 = migratedFromV1;
            return m;
        }

        // ----- قنوات مدمجة -----

        public boolean isEnabled(int soundId) {
            return soundId >= 0 && soundId < SOUND_COUNT && enabled[soundId];
        }

        /**
         * مضافة للخلاط فتظهر قناتها فيه: أُضيفت صراحة من منتقٍ/ وصفة، أو مسموعة فعلاً (توافق ضبط
         * المستوى مباشرة وفكّ مزيج قديم) فلا تعمل قناة خفية لا صفّ لها.
         */
        public boolean isAdded(int soundId) {
            return soundId >= 0 && soundId < SOUND_COUNT && (added[soundId] || isAudible(soundId));
        }

        /** عدد القنوات المدمجة المضافة الظاهرة في الخلاط. */
        public int addedCount() {
            int n = 0;
            for (int i = 0; i < SOUND_COUNT; i++) {
                if (isAdded(i)) n++;
            }
            return n;
        }

        /**
         * إضافة قناة للخلاط وتشغيلها (منتقٍ/وصفة): بمستواها المحفوظ، أو الافتراضي إن كان صفراً حتى
         * لا تكون «مضافة صامتة» عند أول إضافة.
         */
        public boolean addChannel(int soundId) {
            if (soundId < 0 || soundId >= SOUND_COUNT) return false;
            added[soundId] = true;
            return setEnabled(soundId, true);
        }

        /**
         * إزالة قناة من الخلاط سريعاً: تختفي من القائمة وتُطفأ فوراً فلا صوت خفي، ويبقى مستواها
         * محفوظاً إن أُعيدت إضافتها من المنتقي. يعيد true إن كانت مضافة فعلاً.
         */
        public boolean removeChannel(int soundId) {
            if (!isAdded(soundId)) return false;
            added[soundId] = false;
            enabled[soundId] = false;
            return true;
        }

        /**
         * ظاهرة في الخلاط (0.6.36): المختارة/المستخدمة فقط — مشغّلة بمستوى فوق الصفر. المضافة
         * المطفأة أو الصفرية لا تظهر حتى تُختار من منتقي الأصوات مجدداً، ومستواها وإضافتها محفوظان
         * فلا يضيع ضبطها.
         */
        public boolean mixerVisible(int soundId) {
            return isAudible(soundId);
        }

        /** عدد القنوات الظاهرة في الخلاط الآن. */
        public int mixerVisibleCount() {
            int n = 0;
            for (int i = 0; i < SOUND_COUNT; i++) {
                if (mixerVisible(i)) n++;
            }
            return n;
        }

        /** مسموعة فعلاً الآن: مشغّلة ومستواها فوق الصفر. */
        public boolean isAudible(int soundId) {
            return isEnabled(soundId) && levelOf(soundId) > 0;
        }

        public int levelOf(int soundId) {
            if (soundId < 0 || soundId >= SOUND_COUNT) return 0;
            return clampLevel(levels[soundId]);
        }

        /**
         * ضبط مستوى قناة من منزلقها: فوق الصفر يشغّلها ويضيفها ضمناً، وصفر يطفئها دون إزالتها من
         * الخلاط (الإزالة صريحة وحدها؛ يبقى إطفاء الزر حافظاً للمستوى).
         */
        public void setLevel(int soundId, int level) {
            if (soundId < 0 || soundId >= SOUND_COUNT) return;
            levels[soundId] = clampLevel(level);
            enabled[soundId] = levels[soundId] > 0;
            if (enabled[soundId]) added[soundId] = true;
        }

        /**
         * تشغيل/إطفاء قناة دون مسح مستواها. التشغيل يضيفها للخلاط ضمناً ويرفع مستواها الصفر
         * للافتراضي حتى لا تكون «مشغّلة صامتة»؛ الإطفاء يبقيها مضافة ظاهرة. يعيد حالة التشغيل
         * الجديدة.
         */
        public boolean setEnabled(int soundId, boolean on) {
            if (soundId < 0 || soundId >= SOUND_COUNT) return false;
            enabled[soundId] = on;
            if (on) {
                added[soundId] = true;
                if (levels[soundId] <= 0) {
                    levels[soundId] = DEFAULT_CHANNEL_LEVEL;
                }
            }
            return enabled[soundId];
        }

        public boolean toggle(int soundId) {
            return setEnabled(soundId, !isEnabled(soundId));
        }

        // ----- قنوات محلية -----

        public LocalChannel localById(String id) {
            String clean = sanitizeLocalId(id);
            for (LocalChannel local : locals) {
                if (local.id.equals(clean)) return local;
            }
            return null;
        }

        /** إضافة/تحديث قناة محلية بسقف MAX_LOCAL_SOUNDS. */
        public LocalChannel ensureLocal(String id) {
            LocalChannel existing = localById(id);
            if (existing != null) return existing;
            if (locals.size() >= MAX_LOCAL_SOUNDS) return null;
            LocalChannel created = new LocalChannel(id, DEFAULT_CHANNEL_LEVEL, false);
            if (created.id.isEmpty()) return null;
            locals.add(created);
            return created;
        }

        public boolean removeLocal(String id) {
            LocalChannel existing = localById(id);
            return existing != null && locals.remove(existing);
        }

        public void setLocalLevel(String id, int level) {
            LocalChannel local = ensureLocal(id);
            if (local == null) return;
            local.level = clampLevel(level);
            local.enabled = local.level > 0;
        }

        public boolean setLocalEnabled(String id, boolean on) {
            LocalChannel local = ensureLocal(id);
            if (local == null) return false;
            local.enabled = on;
            if (on && local.level <= 0) {
                local.level = DEFAULT_CHANNEL_LEVEL;
            }
            return local.enabled;
        }

        public boolean toggleLocal(String id) {
            LocalChannel local = localById(id);
            return setLocalEnabled(id, local == null || !local.enabled);
        }

        // ----- حسابات المزيج -----

        /** قنوات مسموعة فعلاً: مشغّلة ومستواها فوق الصفر. */
        public int activeCount() {
            int n = 0;
            for (int i = 0; i < SOUND_COUNT; i++) {
                if (enabled[i] && clampLevel(levels[i]) > 0) n++;
            }
            for (LocalChannel local : locals) {
                if (local.enabled && clampLevel(local.level) > 0) n++;
            }
            return n;
        }

        public boolean isSilent() {
            return clampLevel(master) == 0 || activeCount() == 0;
        }

        /**
         * تخفيف تلقائي عند مزج أصوات عدة حتى لا يتضخم المجموع ويتشبع: صوت واحد بكسب كامل، وكل صوت
         * إضافي يخفف الكل تدريجياً (ألطف من القسمة على العدد).
         */
        public double normalizationGain() {
            int n = activeCount();
            if (n <= 1) return 1.0;
            return 1.0 / (1.0 + 0.45 * (n - 1));
        }

        public double gainFor(int soundId) {
            if (!isEnabled(soundId)) return 0;
            return levelToGain(levels[soundId]) * normalizationGain();
        }

        public double localGainFor(int localIndex) {
            if (localIndex < 0 || localIndex >= locals.size()) return 0;
            LocalChannel local = locals.get(localIndex);
            if (!local.enabled) return 0;
            return levelToGain(local.level) * normalizationGain();
        }

        public double masterGain() {
            return levelToGain(master);
        }

        /**
         * صيغة 6.7 القديمة v1:master:l0,...,l7 — تبقى للتوافق والاختبارات القديمة فقط وبقنواتها
         * الثماني الأصلية حرفياً؛ الحفظ الفعلي encodeV3 حتى لا تضيع حالة التشغيل والقنوات المضافة
         * والمحلية والجديدة (0.6.33).
         */
        public String encode() {
            StringBuilder sb = new StringBuilder("v1:");
            sb.append(clampLevel(master)).append(':');
            for (int i = 0; i < 8; i++) {
                if (i > 0) sb.append(',');
                sb.append(clampLevel(levels[i]));
            }
            return sb.toString();
        }

        /**
         * صيغة 6.8: v2:master:levels:enabledBits:locals حيث locals = id=level:0|1 مفصولة بـ ;
         * (فارغة إن لا محلي). المعرّفات منقّاة [A-Za-z0-9_-] فلا تعارض مع الفواصل. تبقى حرفياً
         * للتوافق/الاختبارات؛ الحفظ الفعلي encodeV3 لأن v2 لا تحمل حالة «مضافة» (0.6.34).
         */
        public String encodeV2() {
            return encodeVersion(false);
        }

        /**
         * صيغة 0.6.34: v3:master:levels:enabledBits:addedBits: locals — كـv2 مع بتّات القنوات
         * المضافة للخلاط، حتى تبقى قناة مضافة مطفأة ظاهرة بعد إعادة التشغيل، وقناة أُزيلت لا تعود
         * صفّاً ثابتاً. الحفظ الفعلي للمزيج ووصفات المستخدم بهذه الصيغة.
         */
        public String encodeV3() {
            return encodeVersion(true);
        }

        private String encodeVersion(boolean withAdded) {
            StringBuilder sb = new StringBuilder(withAdded ? "v3:" : "v2:");
            sb.append(clampLevel(master)).append(':');
            for (int i = 0; i < SOUND_COUNT; i++) {
                if (i > 0) sb.append(',');
                sb.append(clampLevel(levels[i]));
            }
            sb.append(':');
            for (int i = 0; i < SOUND_COUNT; i++) {
                sb.append(enabled[i] ? '1' : '0');
            }
            if (withAdded) {
                sb.append(':');
                for (int i = 0; i < SOUND_COUNT; i++) {
                    sb.append(isAdded(i) ? '1' : '0');
                }
            }
            sb.append(':');
            boolean first = true;
            for (LocalChannel local : locals) {
                if (local == null || local.id.isEmpty()) continue;
                if (!first) sb.append(';');
                first = false;
                sb.append(local.id)
                        .append('=')
                        .append(clampLevel(local.level))
                        .append(':')
                        .append(local.enabled ? '1' : '0');
            }
            return sb.toString();
        }

        /**
         * تحليل متسامح لصيغ v1 وv2 وv3. ترحيل v1 (6.7): القناة مشغّلة إن كان مستواها فوق الصفر —
         * وهو بالضبط ما كان مسموعاً — والمستوى العام والقنوات كما هي بلا اختراع قيم. وترحيل v1/v2
         * إلى «مضافة» (0.6.34): كل قناة مستواها فوق الصفر قناة مهيأة فعلاً في المزيج المحفوظ فتظهر
         * في الخلاط بحالتها (مشغّلة أو مطفأة بمستواها)، وصفرية المستوى لا تظهر صفّاً ثابتاً فارغاً
         * — فمزيج قائم لا يضيع عند الترقية ولا تُخترع له قنوات. أي فساد يعيد مزيجاً نظيفاً بلا
         * قنوات أو يقيّد القيم.
         */
        public static Mix decode(String encoded) {
            Mix mix = new Mix();
            if (encoded == null) return mix;
            try {
                String text = encoded.trim();
                if (text.startsWith("v3:")) return decodeV2V3(text, true);
                if (text.startsWith("v2:")) return decodeV2V3(text, false);
                String[] parts = text.split(":");
                if (parts.length != 3 || !"v1".equals(parts[0])) {
                    return mix;
                }
                mix.master = clampLevel(Integer.parseInt(parts[1].trim()));
                String[] raw = parts[2].split(",");
                for (int i = 0; i < SOUND_COUNT; i++) {
                    mix.levels[i] =
                            i < raw.length ? clampLevel(Integer.parseInt(raw[i].trim())) : 0;
                    mix.enabled[i] = mix.levels[i] > 0;
                    mix.added[i] = mix.levels[i] > 0;
                }
                mix.migratedFromV1 = true;
                return mix;
            } catch (RuntimeException e) {
                return new Mix();
            }
        }

        private static Mix decodeV2V3(String text, boolean v3) {
            Mix mix = new Mix();
            // locals قد تحوي ':' داخل كل عنصر، فالقصّ بحدّ أجزاء
            // الصيغة: v2 خمسة وv3 ستة (بتّات مضافة قبل المحلية)
            String[] parts = text.split(":", v3 ? 6 : 5);
            if (parts.length < 4) return mix;
            mix.master = clampLevel(Integer.parseInt(parts[1].trim()));
            String[] raw = parts[2].split(",");
            for (int i = 0; i < SOUND_COUNT; i++) {
                mix.levels[i] = i < raw.length ? clampLevel(Integer.parseInt(raw[i].trim())) : 0;
            }
            String bits = parts[3].trim();
            for (int i = 0; i < SOUND_COUNT; i++) {
                mix.enabled[i] = i < bits.length() && bits.charAt(i) == '1';
            }
            if (v3 && parts.length > 4) {
                String addedBits = parts[4].trim();
                for (int i = 0; i < SOUND_COUNT; i++) {
                    mix.added[i] = i < addedBits.length() && addedBits.charAt(i) == '1';
                }
            } else {
                // ترحيل v2: قناة بمستوى فوق الصفر مهيأة فعلاً
                for (int i = 0; i < SOUND_COUNT; i++) {
                    mix.added[i] = mix.levels[i] > 0;
                }
            }
            int localsIndex = v3 ? 5 : 4;
            if (parts.length > localsIndex && !parts[localsIndex].trim().isEmpty()) {
                for (String item : parts[localsIndex].split(";")) {
                    if (mix.locals.size() >= MAX_LOCAL_SOUNDS) break;
                    String[] kv = item.trim().split("=", 2);
                    if (kv.length != 2) continue;
                    String[] levelOn = kv[1].split(":", 2);
                    int level = clampLevel(Integer.parseInt(levelOn[0].trim()));
                    boolean on = levelOn.length > 1 && "1".equals(levelOn[1].trim());
                    LocalChannel local = new LocalChannel(kv[0], level, on);
                    if (!local.id.isEmpty() && mix.localById(local.id) == null) {
                        mix.locals.add(local);
                    }
                }
            }
            return mix;
        }
    }

    // ---------- منتقي أصوات التركيز (0.6.33) ----------
    // المنتقي يحرّر مسودة اختيار فقط؛ التأكيد وحده يطبّقها على
    // المزيج المحفوظ، والإلغاء لا يمسّ شيئاً. الاختيار الابتدائي
    // هو القنوات المسموعة فعلاً (مشغّلة ومستواها فوق الصفر) حتى
    // يطابق ما يعرضه الخلاط ويسمعه المستخدم.

    /** اختيار المنتقي الابتدائي من مزيج حالي، بترتيب المعرّفات. */
    public static boolean[] pickerSelection(Mix mix) {
        boolean[] selected = new boolean[SOUND_COUNT];
        if (mix == null) return selected;
        for (int id = 0; id < SOUND_COUNT; id++) {
            selected[id] = mix.isAudible(id);
        }
        return selected;
    }

    /** عدد المختار في مسودة منتقٍ (مصفوفة أقصر/أطول تُقيَّد). */
    public static int pickerSelectedCount(boolean[] selected) {
        int n = 0;
        if (selected != null) {
            for (int i = 0; i < Math.min(selected.length, SOUND_COUNT); i++) {
                if (selected[i]) n++;
            }
        }
        return n;
    }

    /**
     * تطبيق مسودة المنتقي عند التأكيد على نسخة من المزيج (سلوك 0.6.33 محفوظ): المختارة تُضاف للخلاط
     * وتُشغَّل (بمستواها المحفوظ، أو الافتراضي إن كان صفراً)، وغير المختارة تُطفأ دون مسح مستواها
     * ودون إزالتها إن كانت مضافة أصلاً — إزالتها بزر الإزالة في الخلاط وحده — والمستوى العام
     * والقنوات المحلية كما هي. تأكيد مسودة بلا تغيير لا يزيل قناة مضافة مطفأة. الأصلي لا يتغيّر.
     */
    public static Mix applyPickerSelection(Mix current, boolean[] selected) {
        Mix out = current == null ? new Mix() : current.copy();
        for (int id = 0; id < SOUND_COUNT; id++) {
            boolean on = selected != null && id < selected.length && selected[id];
            if (on) out.addChannel(id);
            else out.setEnabled(id, false);
        }
        return out;
    }

    // ---------- مصغرات منتقي الأصوات وشارتها (0.6.35) ----------
    // إصلاح قصّ شارة الصح: كانت مرسومة على حافة الدائرة فتخرج
    // عن حدود العرض وتُقصّ من الأسفل/الجوانب. الآن هندسة آمنة
    // محسوبة هنا نقيةً: الشارة كاملة داخل إطار العرض بهامش،
    // والدائرة منكمشة قليلاً لترك مكانها، فلا قصّ بأي اتجاه.
    // ولكل صوت رمز مميز وموضع قصّ مختلف من خلفيته حتى لا
    // تتكرر صورة واحدة على أصوات مختلفة.

    /** نصف قطر شارة الصح نسبة لحجم المصغرة. */
    public static float pickerBadgeRadius(float size) {
        return Math.max(0f, size) * 0.16f;
    }

    /** نصف قطر دائرة الصورة بعد ترك هامش آمن للشارة. */
    public static float pickerCircleRadius(float size) {
        float safe = Math.max(0f, size);
        return Math.max(0f, safe / 2f - pickerBadgeRadius(safe) * 0.62f - 2f);
    }

    /** مركز الشارة أفقياً: كاملة داخل العرض في RTL وLTR. */
    public static float pickerBadgeCenterX(float size, boolean rtl) {
        float safe = Math.max(0f, size);
        float r = pickerBadgeRadius(safe);
        return rtl ? r + 2f : safe - r - 2f;
    }

    /** مركز الشارة عمودياً: كاملة داخل العرض من الأعلى. */
    public static float pickerBadgeCenterY(float size) {
        return pickerBadgeRadius(Math.max(0f, size)) + 2f;
    }

    /** رموز مميزة لكل صوت بترتيب المعرّفات (لا تكرار). */
    private static final String[] PICKER_GLYPHS = {
        "🌧", "💨", "🌊", "🔥", "☕", "≋", "∿", "≈",
        "💧", "📚", "🐸", "🦗", "🏫", "🌲", "⏱", "🕰",
        "⏳", "🐦", "🦉", "🐝", "🏞", "⛈", "🕊", "🍃",
        "🐺", "⛺", "🌴"
    };

    /** رمز الصوت في مصغرته؛ خارج النطاق يعيد رمز الأول. */
    public static String pickerGlyph(int soundId) {
        if (soundId < 0 || soundId >= PICKER_GLYPHS.length) {
            return PICKER_GLYPHS[0];
        }
        return PICKER_GLYPHS[soundId];
    }

    /** موضع قصّ أفقي (0..1) مختلف لكل صوت من خلفيته. */
    public static float pickerCropFocusX(int soundId) {
        int id = Math.max(0, Math.min(soundId, SOUND_COUNT - 1));
        return (15 + (id * 37) % 70) / 100f;
    }

    /** موضع قصّ عمودي (0..1) مختلف لكل صوت من خلفيته. */
    public static float pickerCropFocusY(int soundId) {
        int id = Math.max(0, Math.min(soundId, SOUND_COUNT - 1));
        return (15 + (id * 53) % 70) / 100f;
    }

    // ---------- أصوات محلية من الجهاز (6.8-beta) ----------
    // تُنسخ عبر SAF إلى ملفات التطبيق الخاصة فقط: لا أذونات
    // تخزين، لا مزامنة، لا نسخ احتياطي (allowBackup=false أصلاً).
    // السقوف صارمة أثناء النسخ نفسه لا بالحجم المعلن فقط، وسقف
    // الفكّ يحمي الذاكرة لأن الحلقة تُفكّ PCM أحادياً في الذاكرة
    // (120 ثانية × 44100 × 4 بايت ≈ 21MB كحد أقصى للقناة الواحدة
    // قبل التخزين المؤقت المحدود في AmbientEngine).

    /** أقصى عدد أصوات محلية محفوظة. */
    public static final int MAX_LOCAL_SOUNDS = 12;

    /** سقف حجم الملف المحلي الواحد: 16MB. */
    public static final long MAX_LOCAL_FILE_BYTES = 16L * 1024 * 1024;

    /** سقف مجموع الأصوات المحلية: 64MB. */
    public static final long MAX_LOCAL_TOTAL_BYTES = 64L * 1024 * 1024;

    /** أقصى مدة تُفكّ لحلقة خلفية محلية (ثوانٍ)؛ الباقي لا يُشغّل. */
    public static final int MAX_LOCAL_LOOP_SECONDS = 120;

    /** أقصى مدة نغمة مرحلة محلية (ثوانٍ) مع تلاشٍ أخير. */
    public static final int MAX_LOCAL_TONE_SECONDS = 6;

    public static final int MAX_LOCAL_NAME_CHARS = 60;

    /** معرّف محلي آمن للملفات والصيغ: [A-Za-z0-9_-] حتى 48 حرفاً. */
    public static String sanitizeLocalId(String id) {
        if (id == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < id.length() && sb.length() < 48; i++) {
            char c = id.charAt(i);
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_'
                    || c == '-') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** اسم عرض محلي: قصّ الطرفين والفواصل الداخلية والسقف. */
    public static String sanitizeLocalName(String name) {
        if (name == null) return "";
        String clean = name.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim();
        if (clean.length() > MAX_LOCAL_NAME_CHARS) {
            clean = clean.substring(0, MAX_LOCAL_NAME_CHARS).trim();
        }
        return clean;
    }

    public static boolean isLocalFileSizeAllowed(long bytes) {
        return bytes > 0 && bytes <= MAX_LOCAL_FILE_BYTES;
    }

    /** هل يتسع المجموع الحالي لملف جديد ضمن سقفي العدد والحجم؟ */
    public static boolean canAddLocalSound(
            int currentCount, long currentTotalBytes, long newBytes) {
        return currentCount >= 0
                && currentCount < MAX_LOCAL_SOUNDS
                && isLocalFileSizeAllowed(newBytes)
                && currentTotalBytes >= 0
                && currentTotalBytes + newBytes <= MAX_LOCAL_TOTAL_BYTES;
    }

    /** بيانات صوت محلي محفوظ (الملف نفسه في AmbientEngine). */
    public static final class LocalSoundMeta {
        public final String id;
        public final String name;
        public final long bytes;
        public final long durationMs;

        public LocalSoundMeta(String id, String name, long bytes, long durationMs) {
            this.id = sanitizeLocalId(id);
            String cleanName = sanitizeLocalName(name);
            this.name = cleanName.isEmpty() ? this.id : cleanName;
            this.bytes = Math.max(0L, bytes);
            this.durationMs = Math.max(0L, durationMs);
        }
    }

    /**
     * حفظ قائمة الأصوات المحلية: سطر لكل صوت id|name|bytes|durationMs والاسم منقّى من الفواصل
     * أصلاً.
     */
    public static String encodeLocalSounds(List<LocalSoundMeta> metas) {
        StringBuilder sb = new StringBuilder();
        if (metas == null) return "";
        for (LocalSoundMeta meta : metas) {
            if (meta == null || meta.id.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(meta.id)
                    .append('|')
                    .append(meta.name)
                    .append('|')
                    .append(meta.bytes)
                    .append('|')
                    .append(meta.durationMs);
        }
        return sb.toString();
    }

    /** تحليل متسامح: أسطر فاسدة/مكررة تُتخطى وبسقف العدد. */
    public static List<LocalSoundMeta> decodeLocalSounds(String encoded) {
        List<LocalSoundMeta> out = new ArrayList<>();
        if (encoded == null || encoded.trim().isEmpty()) return out;
        for (String line : encoded.split("\n")) {
            if (out.size() >= MAX_LOCAL_SOUNDS) break;
            String[] parts = line.trim().split("\\|", 4);
            if (parts.length < 2) continue;
            long bytes = 0;
            long duration = 0;
            try {
                if (parts.length > 2) bytes = Long.parseLong(parts[2].trim());
                if (parts.length > 3) {
                    duration = Long.parseLong(parts[3].trim());
                }
            } catch (NumberFormatException ignored) {
                // أرقام فاسدة لا تمنع ظهور الصوت؛ الملف هو المرجع
            }
            LocalSoundMeta meta = new LocalSoundMeta(parts[0], parts[1], bytes, duration);
            boolean duplicate = false;
            for (LocalSoundMeta existing : out) {
                if (existing.id.equals(meta.id)) duplicate = true;
            }
            if (!meta.id.isEmpty() && !duplicate) out.add(meta);
        }
        return out;
    }

    public static long totalLocalBytes(List<LocalSoundMeta> metas) {
        long total = 0;
        if (metas != null) {
            for (LocalSoundMeta meta : metas) {
                if (meta != null) total += Math.max(0L, meta.bytes);
            }
        }
        return total;
    }

    // ---------- وصفات المزج (6.8-beta) ----------

    public static final int MAX_USER_RECIPES = 12;
    public static final int MAX_RECIPE_NAME_CHARS = 40;

    /** وصفة مزج: اسم (مفتاح ترجمة للجاهزة، بيانات مستخدم للمحفوظة). */
    public static final class Recipe {
        public final String name;
        public final Mix mix;
        public final boolean builtIn;

        public Recipe(String name, Mix mix, boolean builtIn) {
            this.name = builtIn ? (name == null ? "" : name.trim()) : sanitizeRecipeName(name);
            this.mix = mix == null ? new Mix() : mix.copy();
            this.builtIn = builtIn;
        }
    }

    public static String sanitizeRecipeName(String name) {
        if (name == null) return "";
        String clean = name.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
        if (clean.length() > MAX_RECIPE_NAME_CHARS) {
            clean = clean.substring(0, MAX_RECIPE_NAME_CHARS).trim();
        }
        return clean;
    }

    private static Mix presetMix(int master, int[] soundIds, int[] levels) {
        Mix mix = new Mix();
        mix.master = clampLevel(master);
        for (int i = 0; i < SOUND_COUNT; i++) {
            mix.levels[i] = 0;
            mix.enabled[i] = false;
            mix.added[i] = false;
        }
        // setLevel يضيف قنوات الوصفة للخلاط ويشغّلها، فتظهر
        // قنواتها عند اختيارها ولا تظهر غيرها
        for (int i = 0; i < soundIds.length; i++) {
            mix.setLevel(soundIds[i], levels[i]);
        }
        return mix;
    }

    /** وصفات جاهزة بضغطة واحدة؛ أسماؤها مفاتيح I18n. */
    public static List<Recipe> builtInRecipes() {
        List<Recipe> out = new ArrayList<>();
        out.add(
                new Recipe(
                        "مطر هادئ", presetMix(70, new int[] {SOUND_RAIN}, new int[] {65}), true));
        out.add(
                new Recipe(
                        "مطر ونار",
                        presetMix(70, new int[] {SOUND_RAIN, SOUND_FIRE}, new int[] {55, 40}),
                        true));
        out.add(
                new Recipe(
                        "أمواج ورياح",
                        presetMix(70, new int[] {SOUND_WAVES, SOUND_WIND}, new int[] {60, 35}),
                        true));
        out.add(
                new Recipe(
                        "مقهى ومطر",
                        presetMix(65, new int[] {SOUND_CAFE, SOUND_RAIN}, new int[] {45, 35}),
                        true));
        out.add(
                new Recipe(
                        "تركيز عميق",
                        presetMix(65, new int[] {SOUND_PINK, SOUND_BROWN}, new int[] {50, 35}),
                        true));
        return out;
    }

    /**
     * حفظ وصفات المستخدم: سطر لكل وصفة name\tmixV3 (الاسم منقّى من التبويب/السطر الجديد، وصيغة
     * المزيج بلا أي منهما) حتى تحمل الوصفة قنواتها المضافة ولو مطفأة. وصفات محفوظة بصيغة v2 قديمة
     * تُفكّ بترحيل «مضافة» في Mix.decode.
     */
    public static String encodeUserRecipes(List<Recipe> recipes) {
        StringBuilder sb = new StringBuilder();
        if (recipes == null) return "";
        int written = 0;
        for (Recipe recipe : recipes) {
            if (recipe == null
                    || recipe.builtIn
                    || recipe.name.isEmpty()
                    || written >= MAX_USER_RECIPES) {
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(recipe.name).append('\t').append(recipe.mix.encodeV3());
            written++;
        }
        return sb.toString();
    }

    public static List<Recipe> decodeUserRecipes(String encoded) {
        List<Recipe> out = new ArrayList<>();
        if (encoded == null || encoded.trim().isEmpty()) return out;
        for (String line : encoded.split("\n")) {
            if (out.size() >= MAX_USER_RECIPES) break;
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            String name = sanitizeRecipeName(line.substring(0, tab));
            if (name.isEmpty()) continue;
            out.add(new Recipe(name, Mix.decode(line.substring(tab + 1).trim()), false));
        }
        return out;
    }

    /**
     * إضافة/استبدال وصفة مستخدم بنفس الاسم (الأحدث يغلب) بسقف العدد؛ يعيد القائمة الجديدة أو null
     * إن امتلأت واسم جديد.
     */
    public static List<Recipe> upsertUserRecipe(List<Recipe> recipes, String name, Mix mix) {
        String clean = sanitizeRecipeName(name);
        if (clean.isEmpty() || mix == null) return null;
        List<Recipe> out = new ArrayList<>();
        boolean replaced = false;
        if (recipes != null) {
            for (Recipe recipe : recipes) {
                if (recipe == null || recipe.builtIn) continue;
                if (recipe.name.equals(clean)) {
                    out.add(new Recipe(clean, mix, false));
                    replaced = true;
                } else {
                    out.add(recipe);
                }
            }
        }
        if (!replaced) {
            if (out.size() >= MAX_USER_RECIPES) return null;
            out.add(new Recipe(clean, mix, false));
        }
        return out;
    }

    public static List<Recipe> removeUserRecipe(List<Recipe> recipes, String name) {
        List<Recipe> out = new ArrayList<>();
        String clean = sanitizeRecipeName(name);
        if (recipes != null) {
            for (Recipe recipe : recipes) {
                if (recipe != null && !recipe.builtIn && !recipe.name.equals(clean)) {
                    out.add(recipe);
                }
            }
        }
        return out;
    }

    /**
     * تطبيق وصفة على المزيج الحالي دون فقدان قنوات محلية: القنوات المضافة ومستوياتها/تشغيلها
     * والمستوى العام من الوصفة وحدها — قنواتها تظهر في الخلاط، وقنوات مضافة سابقة ليست فيها تختفي
     * وتُطفأ — والقنوات المحلية الموجودة فعلاً تبقى كلها ممثلة: ما في الوصفة بحالته، وما أُضيف بعد
     * حفظها مطفأً بمستواه الحالي، وقنوات وصفة حُذفت ملفاتها تُسقط. إعادة الضبط وصفة افتراضية نظيفة
     * بهذا المعنى نفسه: لا قناة مدمجة مضافة، والمحلية باقية مطفأة.
     */
    public static Mix applyRecipe(Mix current, Recipe recipe, String[] availableLocalIds) {
        Mix result = recipe == null ? new Mix() : recipe.mix.copy();
        List<String> available = new ArrayList<>();
        if (availableLocalIds != null) {
            for (String id : availableLocalIds) {
                String clean = sanitizeLocalId(id);
                if (!clean.isEmpty() && !available.contains(clean)) {
                    available.add(clean);
                }
            }
        }
        List<String> dead = new ArrayList<>();
        for (LocalChannel local : result.locals) {
            if (!available.contains(local.id)) dead.add(local.id);
        }
        for (String id : dead) result.removeLocal(id);
        for (String id : available) {
            if (result.localById(id) == null) {
                LocalChannel created = result.ensureLocal(id);
                LocalChannel before = current == null ? null : current.localById(id);
                if (created != null && before != null) {
                    created.level = clampLevel(before.level);
                }
                if (created != null) created.enabled = false;
            }
        }
        return result;
    }

    /**
     * هل يطابق المزيج الحالي وصفة (لتمييز الرقاقة المفعّلة)؟ مطابقة دلالية: المستوى العام، والقنوات
     * المضافة بمستوياتها وحالات تشغيلها، والقنوات المحلية — مستوى محفوظ لقناة أُزيلت من الخلاط لا
     * يكسر مطابقة وصفة مسموعة مطابقة.
     */
    public static boolean mixMatchesRecipe(Mix current, Recipe recipe) {
        if (current == null || recipe == null) return false;
        Mix other = recipe.mix;
        if (clampLevel(current.master) != clampLevel(other.master)) {
            return false;
        }
        for (int i = 0; i < SOUND_COUNT; i++) {
            if (current.isAdded(i) != other.isAdded(i)) return false;
            if (current.isAdded(i)
                    && (current.levelOf(i) != other.levelOf(i)
                            || current.isEnabled(i) != other.isEnabled(i))) {
                return false;
            }
        }
        if (current.locals.size() != other.locals.size()) return false;
        for (LocalChannel local : current.locals) {
            LocalChannel match = other.localById(local.id);
            if (match == null
                    || clampLevel(local.level) != clampLevel(match.level)
                    || local.enabled != match.enabled) {
                return false;
            }
        }
        return true;
    }

    // ---------- رموز نغمات المراحل (6.8-beta) ----------
    // رمز لكل حدث: "mute" كتم، "vibrate" اهتزاز فقط، "tone:N"
    // نغمة مدمجة (N من CHOICE_* النغمية)، "local:<id>" صوت محلي.
    // صيغة الحفظ v2:token,token,token,token؛ وv1 القديمة أعداد.

    public static final String TOKEN_MUTE = "mute";
    public static final String TOKEN_VIBRATE = "vibrate";

    public static String toneTokenForChoice(int choice) {
        int c = clampChoice(choice);
        if (c == CHOICE_MUTE) return TOKEN_MUTE;
        if (c == CHOICE_VIBRATE) return TOKEN_VIBRATE;
        return "tone:" + c;
    }

    public static String toneTokenForLocal(String localId) {
        String clean = sanitizeLocalId(localId);
        return clean.isEmpty() ? TOKEN_MUTE : "local:" + clean;
    }

    /** تنقية رمز وارد؛ الفاسد كتم آمن لا انهيار. */
    public static String sanitizeToneToken(String token) {
        if (token == null) return TOKEN_MUTE;
        String clean = token.trim();
        if (TOKEN_MUTE.equals(clean) || TOKEN_VIBRATE.equals(clean)) {
            return clean;
        }
        if (clean.startsWith("local:")) {
            return toneTokenForLocal(clean.substring(6));
        }
        if (clean.startsWith("tone:")) {
            try {
                int c = Integer.parseInt(clean.substring(5).trim());
                if (c >= TONE_BELL && c < CHOICE_COUNT) {
                    return "tone:" + c;
                }
            } catch (NumberFormatException ignored) {
                // يسقط للكتم أدناه
            }
        }
        return TOKEN_MUTE;
    }

    public static boolean isLocalToneToken(String token) {
        return sanitizeToneToken(token).startsWith("local:");
    }

    /** معرّف الصوت المحلي من رمز، أو "" إن لم يكن محلياً. */
    public static String localIdFromToneToken(String token) {
        String clean = sanitizeToneToken(token);
        return clean.startsWith("local:") ? clean.substring(6) : "";
    }

    /** اختيار مدمج من رمز، أو -1 إن كان محلياً. */
    public static int builtInChoiceFromToken(String token) {
        String clean = sanitizeToneToken(token);
        if (TOKEN_MUTE.equals(clean)) return CHOICE_MUTE;
        if (TOKEN_VIBRATE.equals(clean)) return CHOICE_VIBRATE;
        if (clean.startsWith("tone:")) {
            return clampChoice(Integer.parseInt(clean.substring(5)));
        }
        return -1;
    }

    public static String defaultToneTokenForEvent(int event) {
        return toneTokenForChoice(defaultChoiceForEvent(event));
    }

    public static String[] defaultToneTokens() {
        String[] tokens = new String[EVENT_COUNT];
        for (int i = 0; i < EVENT_COUNT; i++) {
            tokens[i] = defaultToneTokenForEvent(i);
        }
        return tokens;
    }

    public static String encodeToneTokens(String[] tokens) {
        StringBuilder sb = new StringBuilder("v2:");
        for (int i = 0; i < EVENT_COUNT; i++) {
            if (i > 0) sb.append(',');
            sb.append(
                    tokens != null && i < tokens.length
                            ? sanitizeToneToken(tokens[i])
                            : defaultToneTokenForEvent(i));
        }
        return sb.toString();
    }

    /**
     * تحليل رموز النغمات مع ترحيل v1 (6.7) تلقائياً: أعداد الاختيارات القديمة تصبح رموزاً مكافئة
     * تماماً، فيبقى كتم/ اهتزاز/نغمة كل مرحلة كما اختارها المستخدم.
     */
    public static String[] decodeToneTokens(String encoded) {
        String[] tokens = defaultToneTokens();
        if (encoded == null) return tokens;
        String text = encoded.trim();
        if (text.startsWith("v1:")) {
            int[] choices = decodeToneChoices(text);
            for (int i = 0; i < EVENT_COUNT; i++) {
                tokens[i] = toneTokenForChoice(choices[i]);
            }
            return tokens;
        }
        if (!text.startsWith("v2:")) return tokens;
        String[] raw = text.substring(3).split(",");
        for (int i = 0; i < EVENT_COUNT && i < raw.length; i++) {
            tokens[i] = sanitizeToneToken(raw[i]);
        }
        return tokens;
    }

    /** فعل التنبيه لرمز (محلي/مدمج/كتم/اهتزاز) بنفس قواعد 6.7. */
    public static int alertActionForToken(
            String token, boolean globalSound, boolean globalVibrate) {
        String clean = sanitizeToneToken(token);
        if (TOKEN_MUTE.equals(clean)) return ALERT_NONE;
        if (TOKEN_VIBRATE.equals(clean)) return ALERT_VIBRATE;
        if (!globalSound) {
            return globalVibrate ? ALERT_VIBRATE : ALERT_NONE;
        }
        return globalVibrate ? ALERT_TONE_AND_VIBRATE : ALERT_TONE;
    }

    /**
     * تلاشٍ متقاطع عند نقطة حلقة صوت محلي حتى لا تُسمع طقطقة عند العودة للبداية: آخر fade عيّنة
     * تُمزج مع أولها. يعيد مصفوفة جديدة بطول الأصل ناقص fade (الجزء الممزوج يصبح البداية)، أو الأصل
     * كما هو إن قصُر عن ضعف التلاشي.
     */
    public static float[] applyLoopCrossfade(float[] samples, int fadeSamples) {
        if (samples == null || fadeSamples <= 0 || samples.length <= fadeSamples * 2) {
            return samples;
        }
        int fade = Math.min(fadeSamples, samples.length / 2);
        float[] out = new float[samples.length - fade];
        for (int i = 0; i < fade; i++) {
            double w = (i + 1) / (double) (fade + 1);
            int tail = samples.length - fade + i;
            out[i] = (float) (samples[tail] * (1.0 - w) + samples[i] * w);
        }
        System.arraycopy(samples, fade, out, fade, samples.length - fade * 2);
        return out;
    }

    /** حفظ اختيارات النغمات: v1:c0,c1,c2,c3 بترتيب الأحداث. */
    public static String encodeToneChoices(int[] choices) {
        StringBuilder sb = new StringBuilder("v1:");
        for (int i = 0; i < EVENT_COUNT; i++) {
            if (i > 0) sb.append(',');
            int c =
                    choices != null && i < choices.length
                            ? clampChoice(choices[i])
                            : defaultChoiceForEvent(i);
            sb.append(c);
        }
        return sb.toString();
    }

    public static int[] decodeToneChoices(String encoded) {
        int[] choices = defaultToneChoices();
        if (encoded == null) return choices;
        try {
            String[] parts = encoded.trim().split(":");
            if (parts.length != 2 || !"v1".equals(parts[0])) return choices;
            String[] raw = parts[1].split(",");
            for (int i = 0; i < EVENT_COUNT && i < raw.length; i++) {
                choices[i] = clampChoice(Integer.parseInt(raw[i].trim()));
            }
            return choices;
        } catch (RuntimeException e) {
            return defaultToneChoices();
        }
    }

    // ---------- توليد عيّنات الخلفية ----------

    /**
     * مولّد عيّنات المزيج: كل صوت ضوضاء مرشحة/تعديل سعة بحالة مرشح خاصة، تُجمع بمستويات المزيج ثم
     * كسب عام ممهّد (تلاشٍ عند البدء/الإيقاف/الخفض بلا طقطقة) وتشبع ناعم أخير. حتمي ببذرة معطاة حتى
     * يُختبر؛ المحرك يبذره عشوائياً. ليس آمناً لخيوط عدة: خيط البث وحده ينادي nextSample، وتغيير
     * المزيج/الهدف عبر حقول volatile فقط.
     */
    public static final class Mixer {
        private final int sampleRate;
        private long rngState;
        private long sampleIndex;
        private volatile Mix mix;
        private volatile double targetOverall = 1.0;
        private double overallGain = 0.0;
        private final double[] smoothedGain = new double[SOUND_COUNT];
        private final double[] smoothedLocalGain = new double[MAX_LOCAL_SOUNDS];
        // حالة المرشحات لكل صوت: [0..3] أقطاب منخفضة التمرير/تكاملات
        private final double[][] state = new double[SOUND_COUNT][6];
        private double crackleEnv = 0;
        private double clinkEnv = 0;
        private double clinkPhase = 0;
        private double clinkFreq = 2800;
        private double cafeMurmur = 0.7;
        private double cafeLowPass = 0;
        private double cafeMurmurTarget = 0.7;
        private long cafeNextShift = 0;

        public Mixer(int sampleRate, long seed, Mix initialMix) {
            this.sampleRate = Math.max(8000, sampleRate);
            this.rngState = seed == 0 ? 0x9E3779B97F4A7C15L : seed;
            this.mix = initialMix == null ? new Mix() : initialMix.copy();
        }

        public void setMix(Mix newMix) {
            if (newMix != null) mix = newMix.copy();
        }

        public Mix mix() {
            return mix.copy();
        }

        /** هدف الكسب العام: 1 تشغيل، 0 إيقاف/تلاشٍ، وبينهما خفض. */
        public void setTargetOverall(double target) {
            targetOverall = Math.max(0.0, Math.min(1.0, target));
        }

        public double targetOverall() {
            return targetOverall;
        }

        /** تلاشى الكسب العام تماماً (آمن لإيقاف المسار مؤقتاً). */
        public boolean isFadedOut() {
            return targetOverall == 0.0 && overallGain < 0.001;
        }

        /** مولّد عشوائي سريع حتمي (xorshift64) في [-1,1). */
        private double noise() {
            long x = rngState;
            x ^= x << 13;
            x ^= x >>> 7;
            x ^= x << 17;
            rngState = x;
            return ((x >>> 11) * (1.0 / (1L << 53))) * 2.0 - 1.0;
        }

        private double lowPass(int id, int slot, double input, double alpha) {
            double y = state[id][slot] + alpha * (input - state[id][slot]);
            state[id][slot] = y;
            return y;
        }

        /** ضوضاء وردية بمرشح Paul Kellet، حالة في خانات الصوت. */
        private double pink(int id, double white) {
            double[] s = state[id];
            s[0] = 0.99886 * s[0] + white * 0.0555179;
            s[1] = 0.99332 * s[1] + white * 0.0750759;
            s[2] = 0.96900 * s[2] + white * 0.1538520;
            s[3] = 0.86650 * s[3] + white * 0.3104856;
            s[4] = 0.55000 * s[4] + white * 0.5329522;
            s[5] = -0.7616 * s[5] - white * 0.0168980;
            return (s[0] + s[1] + s[2] + s[3] + s[4] + s[5] + white * 0.5362) * 0.11;
        }

        /** ضوضاء بنية: تكامل متسرب لضوضاء بيضاء. */
        private double brown(int id, int slot, double white) {
            double y = (state[id][slot] + 0.02 * white) / 1.02;
            state[id][slot] = y;
            return y * 3.5;
        }

        private double seconds() {
            return sampleIndex / (double) sampleRate;
        }

        /** عيّنة صوت واحد قبل كسب مستواه، مضبوطة تقريباً لذروة < 1. */
        private double generate(int id) {
            double white = noise();
            double t = seconds();
            switch (id) {
                case SOUND_WHITE:
                    return white * 0.38;
                case SOUND_PINK:
                    return pink(id, white) * 0.85;
                case SOUND_BROWN:
                    return brown(id, 0, white) * 0.80;
                case SOUND_RAIN:
                    {
                        // مطر: ضوضاء في نطاق متوسط (منخفض ناقص أخفض)
                        // مع تموّج بطيء وطرقات قطرات متفرقة.
                        double band = lowPass(id, 0, white, 0.30) - lowPass(id, 1, white, 0.045);
                        double patter = 0;
                        if (Math.abs(noise()) > 0.9992) {
                            state[id][2] = 0.35 + 0.4 * Math.abs(noise());
                        }
                        if (state[id][2] > 0.001) {
                            patter = state[id][2] * noise();
                            state[id][2] *= 0.94;
                        }
                        double swell = 0.88 + 0.12 * Math.sin(2 * Math.PI * 0.05 * t);
                        return (band * 1.55 + patter * 0.35) * swell;
                    }
                case SOUND_WIND:
                    {
                        // رياح: بنية مرشحة بقطع وسعة يتنفسان ببطء (هبّات).
                        double gust =
                                0.55
                                        + 0.30 * Math.sin(2 * Math.PI * 0.07 * t)
                                        + 0.15 * Math.sin(2 * Math.PI * 0.013 * t + 1.7);
                        double alpha = 0.015 + 0.075 * Math.max(0.0, gust);
                        double body = lowPass(id, 0, brown(id, 1, white), alpha);
                        double hiss = lowPass(id, 2, white, 0.10) * 0.10 * Math.max(0.0, gust);
                        return (body * 1.15 + hiss) * (0.35 + 0.75 * Math.max(0.0, gust));
                    }
                case SOUND_WAVES:
                    {
                        // أمواج: اندفاع دوري ~11 ثانية فوق جسم منخفض
                        // ورغوة عالية التردد عند قمة الاندفاع.
                        double phase = 2 * Math.PI * t / 11.0;
                        double swell = Math.pow(0.5 + 0.5 * Math.sin(phase), 1.6);
                        double body = lowPass(id, 0, brown(id, 1, white), 0.06);
                        double foam = (white - lowPass(id, 2, white, 0.25)) * 0.30 * swell * swell;
                        return body * (0.25 + 0.95 * swell) + foam;
                    }
                case SOUND_FIRE:
                    {
                        // نار هادئة: هدير منخفض خفيف وطقطقة عشوائية
                        // (نبضات قصيرة متلاشية) وفرقعة نادرة أكبر.
                        double bed = lowPass(id, 0, brown(id, 1, white), 0.05) * 0.60;
                        double r = Math.abs(noise());
                        if (r > 0.99965) {
                            crackleEnv = 0.5 + 0.5 * Math.abs(noise());
                        } else if (r > 0.9990 && crackleEnv < 0.25) {
                            crackleEnv = 0.18 + 0.30 * Math.abs(noise());
                        }
                        double crackle = 0;
                        if (crackleEnv > 0.001) {
                            crackle = crackleEnv * (noise() - lowPass(id, 2, white, 0.4));
                            crackleEnv *= Math.exp(-1.0 / (0.006 * sampleRate));
                        }
                        return bed + crackle * 0.70;
                    }
                case SOUND_CAFE:
                    {
                        // مقهى تقريبي: همهمة دافئة منخفضة تتجول سعتها،
                        // ورنين كوب نادر جداً؛ بلا أصوات بشرية إطلاقاً.
                        if (sampleIndex >= cafeNextShift) {
                            cafeMurmurTarget = 0.45 + 0.55 * Math.abs(noise());
                            cafeNextShift =
                                    sampleIndex + (long) (sampleRate * (0.5 + Math.abs(noise())));
                        }
                        cafeMurmur += 0.00004 * (cafeMurmurTarget - cafeMurmur);
                        cafeLowPass += 0.10 * (pink(id, white) - cafeLowPass);
                        double murmur = cafeLowPass * 1.55 * cafeMurmur;
                        if (Math.abs(noise()) > 0.9999985 && clinkEnv < 0.01) {
                            clinkEnv = 0.10;
                            clinkFreq = 2300 + 1400 * Math.abs(noise());
                            clinkPhase = 0;
                        }
                        double clink = 0;
                        if (clinkEnv > 0.0005) {
                            clinkPhase += 2 * Math.PI * clinkFreq / sampleRate;
                            clink = clinkEnv * Math.sin(clinkPhase);
                            clinkEnv *= Math.exp(-1.0 / (0.22 * sampleRate));
                        }
                        return murmur + clink;
                    }
                default:
                    return 0;
            }
        }

        /** العيّنة التالية للمزيج كاملاً في [-1,1]. */
        public double nextSample() {
            return nextSample(null);
        }

        /**
         * كما nextSample لكن عيّنات خارجية حقيقية (6.7: تسجيلات CC0/ملك عام من assets/sounds) تحل
         * محل التوليد لكل صوت قيمته ليست NaN؛ البنية (مستويات/تلاشٍ/تشبع) كما هي. الضوضاء البنية
         * تبقى مولّدة لعدم وجود مورد حر موثق.
         */
        public double nextSample(double[] external) {
            return nextSample(external, null);
        }

        /**
         * كما أعلاه مع عيّنات قنوات محلية (6.8-beta) بترتيب mix.locals نفسه: كل قناة محلية بمستواها
         * وحالة تشغيلها وتلاشيها المستقل، وتدخل تخفيف المزج كالمدمجة. عيّنة NaN (ملف لم يُفكّ
         * بعد/فشل فكّه) صامتة لهذه القناة فقط ولا تُسقط بقية المزيج.
         */
        public double nextSample(double[] external, double[] externalLocal) {
            Mix current = mix;
            double sum = 0;
            for (int id = 0; id < SOUND_COUNT; id++) {
                double target = current.gainFor(id);
                smoothedGain[id] += 0.0012 * (target - smoothedGain[id]);
                if (target == 0 && smoothedGain[id] < 0.0004) continue;
                double sample =
                        external != null && id < external.length && !Double.isNaN(external[id])
                                ? external[id]
                                : generate(id);
                sum += smoothedGain[id] * sample;
            }
            int localCount = Math.min(current.locals.size(), MAX_LOCAL_SOUNDS);
            for (int i = 0; i < localCount; i++) {
                double target = current.localGainFor(i);
                smoothedLocalGain[i] += 0.0012 * (target - smoothedLocalGain[i]);
                if (target == 0 && smoothedLocalGain[i] < 0.0004) {
                    continue;
                }
                double sample =
                        externalLocal != null
                                        && i < externalLocal.length
                                        && !Double.isNaN(externalLocal[i])
                                ? externalLocal[i]
                                : 0;
                sum += smoothedLocalGain[i] * sample;
            }
            double overallTarget = targetOverall * current.masterGain();
            overallGain += 0.00035 * (overallTarget - overallGain);
            sampleIndex++;
            return softClip(sum * overallGain * 1.6);
        }

        /** تشبع ناعم يمنع القصّ الحاد عند مزج أصوات كثيرة عالية. */
        public static double softClip(double x) {
            return Math.tanh(x);
        }
    }

    // ---------- توليد نغمات المراحل ----------

    // كل نغمة: صفوف {تردد هرتز، بدء مللي ثانية، مدة مللي ثانية،
    // وزن توافقيات} بموجة جيبية وغلاف هجوم قصير وتلاشٍ أسي.
    private static final double[][][] TONE_NOTES = {
        null, // كتم
        null, // اهتزاز فقط
        {{880, 0, 1500, 0.55}}, // جرس
        {{1046.5, 0, 950, 0.35}, {1318.5, 150, 950, 0.35}, {1568, 300, 1100, 0.35}}, // رنين لطيف
        {{659.3, 0, 750, 0.12}}, // هادئة
        {{740, 0, 240, 0.20}, {880, 320, 340, 0.20}}, // نبضتان
        {{523.3, 0, 420, 0.18}, {659.3, 170, 420, 0.18}, {784, 340, 650, 0.18}}, // صاعدة
    };

    /** مدة النغمة بالمللي ثانية، أو 0 للكتم/الاهتزاز فقط. */
    public static int toneDurationMs(int choice) {
        double[][] notes = notesFor(choice);
        if (notes == null) return 0;
        int end = 0;
        for (double[] note : notes) {
            end = Math.max(end, (int) (note[1] + note[2]));
        }
        return end;
    }

    private static double[][] notesFor(int choice) {
        int c = clampChoice(choice);
        return c < TONE_NOTES.length ? TONE_NOTES[c] : null;
    }

    /**
     * يرسم النغمة عيّنات float في [-1,1] بمستوى 0..100 مستقل عن مستوى صوت الخلفية. الكتم/الاهتزاز
     * فقط يعيد مصفوفة فارغة.
     */
    public static float[] renderTone(int choice, int sampleRate, int volumeLevel) {
        double[][] notes = notesFor(choice);
        int rate = Math.max(8000, sampleRate);
        if (notes == null) return new float[0];
        int total = (int) Math.ceil(toneDurationMs(choice) * rate / 1000.0);
        float[] out = new float[total];
        double volume = levelToGain(volumeLevel) * 0.85 / Math.sqrt(notes.length);
        if (volume <= 0) return out;
        for (double[] note : notes) {
            double freq = note[0];
            int start = (int) (note[1] * rate / 1000.0);
            int length = (int) (note[2] * rate / 1000.0);
            double harmonics = note[3];
            for (int i = 0; i < length && start + i < total; i++) {
                double t = i / (double) rate;
                double attack = Math.min(1.0, i / (0.008 * rate));
                double decay = Math.exp(-3.2 * i / (double) length);
                double env = attack * decay;
                double wave =
                        Math.sin(2 * Math.PI * freq * t)
                                + harmonics * Math.sin(2 * Math.PI * freq * 2 * t)
                                + harmonics * 0.45 * Math.sin(2 * Math.PI * freq * 3 * t);
                out[start + i] += (float) (volume * env * wave / (1.0 + harmonics * 1.45));
            }
        }
        for (int i = 0; i < total; i++) {
            if (out[i] > 1f) out[i] = 1f;
            if (out[i] < -1f) out[i] = -1f;
        }
        return out;
    }

    /** نمط اهتزاز لكل حدث (مللي ثانية، يبدأ بتأخير صفر). */
    public static long[] vibrationPattern(int event) {
        switch (event) {
            case EVENT_SHORT_BREAK:
                return new long[] {0, 350, 180, 350};
            case EVENT_LONG_BREAK:
                return new long[] {0, 500, 200, 500, 200, 700};
            case EVENT_COMPLETE:
                return new long[] {0, 300, 150, 300, 150, 600};
            default:
                return new long[] {0, 200, 120, 200};
        }
    }
}
