package io.github.asaso.mahami;

/**
 * منطق انتقالات الشاشات الخالص (0.6.20) بلا أي اعتماد على Android، قابل للاختبار على JVM: نمط
 * الانتقال وسرعته المحفوظان محلياً، احترام تقليل حركة النظام، اتجاه الدخول RTL/LTR للأمام والرجوع،
 * ومواصفة التحويل (إزاحة/شفافية/ تكبير/دوران ثلاثي الأبعاد حول المحور العمودي) التي يطبّقها
 * BaseActivity على محتوى الشاشة وحده — لا على شريط التنقل المثبّت ولا على التخطيط، فلا اهتزاز ولا
 * قفز تمرير ولا إعادة ترتيب أثناء الانتقال.
 *
 * <p>المكعب/القلب حقيقي لا وهمي: rotationY فعلي بمنظور (cameraDistance) ومحور عند حافة الدخول، يبدأ
 * من زاوية حادة وينتهي مستوياً. حدّه الصريح: وجه واحد في كل مرة، لأن كل قسم/شاشة نشاط مستقل ونافذته
 * بلا انتقال نظامي حتى يبقى الشريط السفلي ثابتاً؛ فلا يظهر وجهان متجاوران معاً كما في مكعب صفحات
 * داخل شاشة واحدة. أثناء السحب بالإصبع يدور المحتوى تدريجياً مع التقدم، وعند الالتزام يكمل دورانه
 * خارجاً ثم يدخل القسم الجديد من الزاوية المقابلة، فتتصل الحركتان كقلبة واحدة.
 */
public final class TransitionLogic {

    private TransitionLogic() {}

    // ---------- الأنماط والسرعات ----------

    /** انزلاق فقط بلا تلاشٍ. */
    public static final int STYLE_SLIDE = 0;

    /** تلاشٍ فقط بلا إزاحة. */
    public static final int STYLE_FADE = 1;

    /** تكبير خفيف من 94٪ مع تلاشٍ جزئي. */
    public static final int STYLE_SCALE = 2;

    /** انزلاق مع تلاشٍ (سلوك ما قبل 0.6.20، الافتراضي). */
    public static final int STYLE_SLIDE_FADE = 3;

    /** بلا حركة: ظهور فوري. */
    public static final int STYLE_NONE = 4;

    /** مكعب/قلب ثلاثي الأبعاد حول المحور العمودي. */
    public static final int STYLE_CUBE = 5;

    public static final int STYLE_COUNT = 6;
    public static final int STYLE_DEFAULT = STYLE_SLIDE_FADE;

    /** مفاتيح أسماء الأنماط العربية بترتيب الأنماط نفسه. */
    public static final String[] STYLE_LABEL_KEYS = {
        "انزلاق", "تلاشٍ", "تكبير خفيف",
        "انزلاق مع تلاشٍ", "بلا حركة", "مكعب ثلاثي الأبعاد"
    };

    public static final int SPEED_FAST = 0;
    public static final int SPEED_MEDIUM = 1;
    public static final int SPEED_SLOW = 2;
    public static final int SPEED_COUNT = 3;
    public static final int SPEED_DEFAULT = SPEED_MEDIUM;

    /** مفاتيح أسماء السرعات العربية بترتيب السرعات نفسه. */
    public static final String[] SPEED_LABEL_KEYS = {"سريعة", "متوسطة", "بطيئة"};

    /** حصر نمط محفوظ؛ قيمة فاسدة تعود للافتراضي لا لانهيار. */
    public static int clampStyle(int style) {
        return style >= 0 && style < STYLE_COUNT ? style : STYLE_DEFAULT;
    }

    /** حصر سرعة محفوظة؛ قيمة فاسدة تعود للمتوسطة. */
    public static int clampSpeed(int speed) {
        return speed >= 0 && speed < SPEED_COUNT ? speed : SPEED_DEFAULT;
    }

    /**
     * النمط الفعلي: «بلا حركة» أو تقليل حركة النظام (مقياس رسوم/انتقال صفر) يلغيان أي نمط مختار
     * فوراً، فيبقى الانتقال فورياً مهما كان الاختيار المحفوظ.
     */
    public static int effectiveStyle(int style, boolean reducedMotion) {
        int clamped = clampStyle(style);
        if (reducedMotion || clamped == STYLE_NONE) {
            return STYLE_NONE;
        }
        return clamped;
    }

    /** هل يتحرك المحتوى أصلاً بهذا النمط الفعلي؟ */
    public static boolean animates(int effectiveStyle) {
        return effectiveStyle != STYLE_NONE;
    }

    /**
     * مدة دخول المحتوى (ms) بحسب السرعة: سريعة 160، متوسطة 260 (قريبة من 240/260 قبل 0.6.20)، بطيئة
     * 430. صفر عند «بلا حركة»/تقليل الحركة.
     */
    public static long durationMs(int style, int speed, boolean reducedMotion) {
        if (!animates(effectiveStyle(style, reducedMotion))) {
            return 0L;
        }
        switch (clampSpeed(speed)) {
            case SPEED_FAST:
                return 160L;
            case SPEED_SLOW:
                return 430L;
            default:
                return 260L;
        }
    }

    /**
     * مدة خروج المحتوى عند التزام سحب: أقصر من الدخول (نحو ثلثيه) لأن الإصبع قطع جزءاً من الطريق
     * أصلاً، وبحد أدنى يبقى مرئياً عند السرعة السريعة.
     */
    public static long exitDurationMs(int style, int speed, boolean reducedMotion) {
        long enter = durationMs(style, speed, reducedMotion);
        if (enter <= 0) return 0L;
        return Math.max(90L, enter * 2 / 3);
    }

    /**
     * مدة انزلاق مؤشر الشريط السفلي: تتبع السرعة المختارة نفسها حتى لا يسبق المؤشر المحتوى أو يتخلف
     * عنه، وصفر عند تقليل الحركة/بلا حركة فيستقر فوراً.
     */
    public static long indicatorDurationMs(int style, int speed, boolean reducedMotion) {
        return durationMs(style, speed, reducedMotion);
    }

    /**
     * مدة حركة حوار: أقصر قليلاً من دخول شاشة كاملة حتى لا يبدو الحوار الصغير بطيئاً، بنفس ترتيب
     * السرعات.
     */
    public static long dialogDurationMs(int style, int speed, boolean reducedMotion) {
        long enter = durationMs(style, speed, reducedMotion);
        if (enter <= 0) return 0L;
        return Math.max(110L, enter * 5 / 6);
    }

    // ---------- الاتجاه ----------

    /**
     * إشارة إزاحة دخول المحتوى فيزيائياً (+1 من اليمين، -1 من اليسار): التقدم للأمام (فتح شاشة
     * فرعية/قسم تالٍ) يدخل من جهة النهاية — يساراً في RTL ويميناً في LTR — والرجوع من جهة البداية
     * عكسها تماماً.
     */
    public static int enterSign(boolean rtl, boolean forward) {
        int forwardSign = rtl ? -1 : 1;
        return forward ? forwardSign : -forwardSign;
    }

    /** إشارة خروج المحتوى المغادِر: عكس دخول الجديد. */
    public static int exitSign(boolean rtl, boolean forward) {
        return -enterSign(rtl, forward);
    }

    // ---------- مواصفة التحويل ----------

    /**
     * تحويل محتوى لحظي: إزاحة أفقية/عمودية (dp)، شفافية 0..1، مقياس موحّد، ودوران حول المحور
     * العمودي (درجات) بمحور أفقي كسري (0=الحافة اليسرى، 1=اليمنى، 0.5=المنتصف). الهوية هي الاستقرار
     * الكامل الذي تنتهي إليه كل حركة وتُصفَّر إليه عند الإلغاء.
     */
    public static final class Transform {
        public final float translationXDp;
        public final float translationYDp;
        public final float alpha;
        public final float scale;
        public final float rotationYDeg;
        public final float pivotXFraction;

        public Transform(
                float translationXDp,
                float translationYDp,
                float alpha,
                float scale,
                float rotationYDeg,
                float pivotXFraction) {
            this.translationXDp = translationXDp;
            this.translationYDp = translationYDp;
            this.alpha = alpha;
            this.scale = scale;
            this.rotationYDeg = rotationYDeg;
            this.pivotXFraction = pivotXFraction;
        }

        public boolean isIdentity() {
            return translationXDp == 0f
                    && translationYDp == 0f
                    && alpha == 1f
                    && scale == 1f
                    && rotationYDeg == 0f;
        }
    }

    public static final Transform IDENTITY = new Transform(0f, 0f, 1f, 1f, 0f, 0.5f);

    /** إزاحة دخول الانزلاق الخالص (dp). */
    public static final float SLIDE_ENTER_DP = 64f;

    /** إزاحة دخول الانزلاق مع تلاشٍ (dp، كما قبل 0.6.20). */
    public static final float SLIDE_FADE_ENTER_DP = 48f;

    /** شفافية بدء الانزلاق مع تلاشٍ. */
    public static final float SLIDE_FADE_ENTER_ALPHA = 0.25f;

    /** مقياس بدء التكبير الخفيف. */
    public static final float SCALE_ENTER = 0.94f;

    /** شفافية بدء التكبير الخفيف. */
    public static final float SCALE_ENTER_ALPHA = 0.35f;

    /** زاوية بدء وجه المكعب الداخل (درجات، حادة لا مستوية). */
    public static final float CUBE_ENTER_DEG = 68f;

    /** إزاحة مرافقة لدخول المكعب نحو جهته (dp). */
    public static final float CUBE_ENTER_DP = 28f;

    /** شفافية بدء دخول المكعب. */
    public static final float CUBE_ENTER_ALPHA = 0.45f;

    /**
     * تحويل بدء دخول محتوى جديد. sign إشارة جهة الدخول الفيزيائية من enterSign أو SwipeNavLogic.
     * النمط الفعلي «بلا حركة» يعيد الهوية دائماً فلا وميض إزاحة.
     */
    public static Transform enterFrom(int effectiveStyle, int sign) {
        int s = sign > 0 ? 1 : (sign < 0 ? -1 : 0);
        switch (effectiveStyle) {
            case STYLE_SLIDE:
                return new Transform(s * SLIDE_ENTER_DP, 0f, 1f, 1f, 0f, 0.5f);
            case STYLE_FADE:
                return new Transform(0f, 0f, 0f, 1f, 0f, 0.5f);
            case STYLE_SCALE:
                return new Transform(0f, 0f, SCALE_ENTER_ALPHA, SCALE_ENTER, 0f, 0.5f);
            case STYLE_SLIDE_FADE:
                return new Transform(
                        s * SLIDE_FADE_ENTER_DP, 0f, SLIDE_FADE_ENTER_ALPHA, 1f, 0f, 0.5f);
            case STYLE_CUBE:
                // محور عند حافة جهة الدخول، ودوران يعرض
                // الوجه مائلاً نحو تلك الحافة ثم يستوي.
                return new Transform(
                        s * CUBE_ENTER_DP,
                        0f,
                        CUBE_ENTER_ALPHA,
                        1f,
                        -s * CUBE_ENTER_DEG,
                        s > 0 ? 1f : 0f);
            default:
                return IDENTITY;
        }
    }

    /** إزاحة خروج الانزلاق عند التزام سحب (dp على الأقل). */
    public static final float SLIDE_EXIT_DP = 180f;

    /** شفافية نهاية خروج الانزلاق مع تلاشٍ. */
    public static final float SLIDE_FADE_EXIT_ALPHA = 0.3f;

    /** مقياس نهاية خروج التكبير الخفيف. */
    public static final float SCALE_EXIT = 0.94f;

    /** زاوية نهاية وجه المكعب الخارج (درجات). */
    public static final float CUBE_EXIT_DEG = 68f;

    /**
     * تحويل نهاية خروج محتوى مغادِر عند التزام سحب. exitSign جهة الخروج الفيزيائية (اتجاه السحب
     * نفسه). الانزلاق يخرج بعيداً باتجاه الإصبع، والتلاشي/ التكبير يذوبان في مكانهما، والمكعب يدور
     * حول حافة جهة الخروج حتى يقترب من الاستواء الجانبي.
     */
    public static Transform exitTo(int effectiveStyle, int exitSign) {
        int s = exitSign > 0 ? 1 : (exitSign < 0 ? -1 : 0);
        switch (effectiveStyle) {
            case STYLE_SLIDE:
                return new Transform(s * SLIDE_EXIT_DP, 0f, 1f, 1f, 0f, 0.5f);
            case STYLE_FADE:
                return new Transform(0f, 0f, 0f, 1f, 0f, 0.5f);
            case STYLE_SCALE:
                return new Transform(0f, 0f, 0f, SCALE_EXIT, 0f, 0.5f);
            case STYLE_SLIDE_FADE:
                return new Transform(s * SLIDE_EXIT_DP, 0f, SLIDE_FADE_EXIT_ALPHA, 1f, 0f, 0.5f);
            case STYLE_CUBE:
                return new Transform(
                        s * CUBE_ENTER_DP,
                        0f,
                        CUBE_ENTER_ALPHA,
                        1f,
                        s * CUBE_EXIT_DEG,
                        s > 0 ? 1f : 0f);
            default:
                return IDENTITY;
        }
    }

    /**
     * تحويل المحتوى أثناء سحب بالإصبع بين الأقسام: progress تقدم نحو عتبة الالتزام 0..1، وdragTxDp
     * إزاحة الإصبع المخففة المحسوبة في SwipeNavLogic. كل نمط يتبع الإصبع بلغته: الانزلاق يتحرك معه،
     * التلاشي يذوب، التكبير يصغر، المكعب يدور حول حافة جهة السحب، و«بلا حركة» يبقى ثابتاً تماماً
     * (المؤشر وحده يتبع الإصبع لأنه تغذية راجعة مباشرة لا حركة مبرمجة). عند الطرف بلا هدف يبقى
     * progress صغيراً فتكون المقاومة محسوسة في كل نمط.
     */
    public static Transform dragTransform(int effectiveStyle, float progress, float dragTxDp) {
        float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        switch (effectiveStyle) {
            case STYLE_SLIDE:
                return new Transform(dragTxDp, 0f, 1f, 1f, 0f, 0.5f);
            case STYLE_FADE:
                return new Transform(dragTxDp * 0.3f, 0f, 1f - 0.55f * p, 1f, 0f, 0.5f);
            case STYLE_SCALE:
                return new Transform(dragTxDp * 0.3f, 0f, 1f - 0.35f * p, 1f - 0.05f * p, 0f, 0.5f);
            case STYLE_SLIDE_FADE:
                return new Transform(dragTxDp, 0f, 1f - 0.4f * p, 1f, 0f, 0.5f);
            case STYLE_CUBE:
                {
                    int s = dragTxDp > 0 ? 1 : (dragTxDp < 0 ? -1 : 0);
                    return new Transform(
                            dragTxDp * 0.35f, 0f, 1f - 0.3f * p, 1f, s * 42f * p, s > 0 ? 1f : 0f);
                }
            default:
                return IDENTITY;
        }
    }

    /** إزاحة عمودية لدخول حوار منزلق من الأسفل (dp). */
    public static final float DIALOG_SLIDE_DP = 36f;

    /** زاوية قلب حوار المكعب حول منتصفه (درجات). */
    public static final float DIALOG_CUBE_DEG = 52f;

    /**
     * تحويل بدء دخول حوار: الانزلاق من الأسفل (اتجاه طبيعي لنافذة عائمة لا يمين/يسار)، والمكعب قلب
     * حول المحور العمودي من المنتصف. يُستخدم للحوارات عبر المسار المركزي في BaseActivity؛ الحوارات
     * المباشرة تأخذ حركة نافذة من ثيم الحوار بنفس النمط/السرعة (عدا المكعب فيأخذ تلاشي نافذة، لأن
     * حركة نافذة Android لا تدعم الدوران ثلاثي الأبعاد).
     */
    public static Transform dialogEnterFrom(int effectiveStyle, boolean rtl) {
        switch (effectiveStyle) {
            case STYLE_SLIDE:
                return new Transform(0f, DIALOG_SLIDE_DP, 1f, 1f, 0f, 0.5f);
            case STYLE_FADE:
                return new Transform(0f, 0f, 0f, 1f, 0f, 0.5f);
            case STYLE_SCALE:
                return new Transform(0f, 0f, SCALE_ENTER_ALPHA, SCALE_ENTER, 0f, 0.5f);
            case STYLE_SLIDE_FADE:
                return new Transform(0f, DIALOG_SLIDE_DP * 0.7f, 0f, 1f, 0f, 0.5f);
            case STYLE_CUBE:
                return new Transform(
                        0f, 0f, CUBE_ENTER_ALPHA, 1f, (rtl ? 1 : -1) * DIALOG_CUBE_DEG, 0.5f);
            default:
                return IDENTITY;
        }
    }

    // ---------- أي الشاشات تنتقل وأيها لا ----------

    /**
     * شاشات لا تُحرَّك أبداً مهما كان النمط: القفل والحظر الجاري (أمان/قفل صارم يجب أن يظهرا فوراً
     * كاملين)، الإعداد الأولي والمشاركة الواردة وعودة المزامنة الخارجية (مسارات دخول خاصة لا تنقّل
     * داخلي). إغلاق آمن: اسم فارغ/غير معروف لا يُحرَّك.
     */
    public static boolean isExcludedScreen(String simpleClassName) {
        if (simpleClassName == null || simpleClassName.isEmpty()) {
            return true;
        }
        return "LockActivity".equals(simpleClassName)
                || "BlockActivity".equals(simpleClassName)
                || "OnboardingActivity".equals(simpleClassName)
                || "ShareCaptureActivity".equals(simpleClassName)
                || "ExternalSyncRedirectActivity".equals(simpleClassName);
    }

    /**
     * هل يستحق فتح شاشة داخلية من أخرى حركة دخول؟ يلزم مصدر ووجهة غير مستثنيين ومختلفين. الانتقال
     * بين قسمين رئيسيين له مساره الخاص بمؤشر الشريط، لكنه يمر بنفس مواصفة التحويل هنا.
     */
    public static boolean shouldAnimateOpen(String fromClass, String toClass) {
        if (fromClass == null || toClass == null || fromClass.equals(toClass)) {
            return false;
        }
        return !isExcludedScreen(fromClass) && !isExcludedScreen(toClass);
    }

    /**
     * هل يستحق إغلاق هذه الشاشة (رجوع/زر رجوع) حركة دخول عكسية في الشاشة المكشوفة خلفها؟ الأقسام
     * الرئيسية إغلاقها خروج من التطبيق فلا، والمستثناة لا، وبقية الفرعيات نعم.
     */
    public static boolean shouldAnimateReturn(String fromClass) {
        if (fromClass == null || isExcludedScreen(fromClass)) {
            return false;
        }
        return !SwipeNavLogic.showsBottomNav(fromClass);
    }

    // ---------- ضغط تبويبات الأربع ونسخة قائمة (0.6.21) ----------
    // سبب جذري لعدم تحرك بعض الصفحات عند الضغط في 0.6.20:
    // الانتقال بين الأقسام بـ CLEAR_TOP|SINGLE_TOP، فالوجهة
    // الموجودة أصلاً في المكدس لا تُنشأ من جديد بل تُكشف
    // بـ onNewIntent/onResume دون setContentView — وحركة
    // الدخول كانت تُجدول من setContentView فقط. التركيز
    // والإحصائيات يعيدان البناء عند العودة فظهرت حركتهما،
    // ومهامي والمساعد يحدّثان محتواهما القائم فلا حركة ولا
    // انزلاق مؤشر عند العودة إليهما بالضغط (ولا بالسحب).
    // القاعدة الآن: طلب انتقال قسم صالح يُستهلك عند وصول
    // الوجهة أياً كان طريقها — إنشاء جديد عبر setContentView
    // أو كشف نسخة قائمة عبر onResume — فيتحرك المحتوى
    // والمؤشر في الاتجاهات الاثني عشر كلها بنفس النمط.

    /**
     * هل ضغطة تبويب من قسم لقسم آخر تستحق حركة دخول؟ قسمان رئيسيان مختلفان فقط؛ نفس القسم لا حركة،
     * ومصدر/وجهة غير رئيسيين لهما مسار الفرعيات.
     */
    public static boolean shouldAnimateSectionTap(String fromSection, String toSection) {
        return SwipeNavLogic.isMainSection(fromSection)
                && SwipeNavLogic.isMainSection(toSection)
                && !fromSection.equals(toSection);
    }

    /**
     * هل تُجدول حركة دخول قسم عند عودة نسخة قائمة للمقدمة (onResume بعد CLEAR_TOP)؟ يلزم طلب انتقال
     * حديث لوجهة هذا القسم نفسه، وأن تكون النسخة ظهرت من قبل: أول ظهور يمر بـ setContentView في
     * onCreate فلا حركة مضاعفة، وعودة بلا طلب (رجوع من فرعية/خلفية/رابط) لا تتحرك. الاستهلاك مرة
     * واحدة في BaseActivity.
     */
    public static boolean shouldAnimateExistingSectionReturn(
            String pendingTarget,
            String arrivingSection,
            long requestedAtMs,
            long nowMs,
            boolean resumedBefore) {
        return resumedBefore
                && SwipeNavLogic.pendingTransitionValid(
                        pendingTarget, arrivingSection, requestedAtMs, nowMs);
    }

    /** أقصى عمر لطلب انتقال معلّق قبل تجاهله (ms). */
    public static final long PENDING_MAX_MS = 2500L;

    /**
     * صلاحية طلب انتقال معلّق: وجهة مطابقة (أو وجهة مفتوحة لطلب رجوع لا يعرف الشاشة المكشوفة)
     * وحداثة الطلب. طلب قديم من عودة خلفية/رابط لا يحرّك شاشة لم يطلبها المستخدم الآن.
     */
    public static boolean pendingValid(
            String pendingTarget, String arrivingClass, long requestedAtMs, long nowMs) {
        if (arrivingClass == null || isExcludedScreen(arrivingClass)) {
            return false;
        }
        if (pendingTarget != null && !pendingTarget.equals(arrivingClass)) {
            return false;
        }
        long age = nowMs - requestedAtMs;
        return age >= 0 && age <= PENDING_MAX_MS;
    }

    // ---------- دخول محفوظ عبر إعادة البناء (0.6.22) ----------
    // سبب جذري لبقاء انتقال التركيز مفقوداً بعد 0.6.21:
    // إنشاء FocusActivity جديد كان يبني الشاشة مرتين قبل
    // أول رسم — setContentView في onCreate يستهلك طلب
    // الانتقال ويجدول الحركة على غلافه الأول، ثم tick()
    // يرى lastPhase=-1 فيعيد البناء فوراً بجذر جديد هوية
    // التحويل ومؤشره مستقر على الهدف، ومستمع ما قبل الرسم
    // عالق على الغلاف الأول الذي لم يُرفق بالنافذة قط فلا
    // يُرسم ولا يطلق الحركة أبداً. ونفس النمط يهدد أي
    // شاشة تعيد بناء جذرها متزامناً بعد جدولة الدخول أو
    // أثناءه (تركيز عند العودة/تغيّر مرحلة، تنظيم/إعدادات
    // عند الرجوع من فرعية).
    // القاعدة الآن: استهلاك الطلب لا يمحوه؛ يتحول لبوابة
    // دخول محفوظة في نسخة الشاشة تعيد تطبيق التحويل على
    // كل جذر جديد حتى يُرسم الجذر المرئي فعلاً وتكتمل
    // الحركة أو تنتهي مهلتها. لا يُعدّ الانتقال منجزاً
    // إلا إذا طُبّق على جيل الجذر المرئي نفسه.

    /** تحويل دخول عند تقدم جزئي: استيفاء خطي للهوية. */
    public static Transform enterTransformAt(int effectiveStyle, int sign, float progress) {
        float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        Transform from = enterFrom(effectiveStyle, sign);
        if (p <= 0f) return from;
        if (p >= 1f) return IDENTITY;
        float keep = 1f - p;
        return new Transform(
                from.translationXDp * keep,
                from.translationYDp * keep,
                from.alpha + (1f - from.alpha) * p,
                from.scale + (1f - from.scale) * p,
                from.rotationYDeg * keep,
                from.pivotXFraction);
    }

    /** المتبقي من مدة دخول بدأت في startedAtMs (0=لم تبدأ). */
    public static long remainingEnterMs(long startedAtMs, long durationMs, long nowMs) {
        if (durationMs <= 0) return 0L;
        if (startedAtMs <= 0) return durationMs;
        long elapsed = nowMs - startedAtMs;
        if (elapsed <= 0) return durationMs;
        return Math.max(0L, durationMs - elapsed);
    }

    /**
     * بوابة دخول محفوظة: حالة انتقال واحد مستهلَك لم يكتمل بعد. تُبقيه حياً عبر استبدال جذر المحتوى
     * (أجيال متعاقبة) قبل الرسم وأثناء الحركة، وتنهيه عند اكتمال المدة أو قدم طلب لم يبدأ، فلا تعيد
     * تحريك شاشة عند إعادة بناء لاحقة لا علاقة لها بالانتقال (ضغط خيار بعد دقائق مثلاً).
     */
    public static final class EnterGate {
        private boolean active;
        private boolean started;
        private long requestedAtMs;
        private long startedAtMs;
        private long durationMs;
        private int appliedGeneration = -1;
        private int visibleGeneration = -1;

        /** بدء بوابة لطلب مستهلَك تواً؛ مدة صفر = لا حركة. */
        public boolean begin(long nowMs, long duration) {
            if (duration <= 0) {
                cancel();
                return false;
            }
            active = true;
            started = false;
            requestedAtMs = nowMs;
            startedAtMs = 0L;
            durationMs = duration;
            appliedGeneration = -1;
            return true;
        }

        public boolean isActive() {
            return active;
        }

        public boolean isStarted() {
            return active && started;
        }

        public long startedAtMs() {
            return startedAtMs;
        }

        public long durationMs() {
            return durationMs;
        }

        public void cancel() {
            active = false;
            started = false;
            requestedAtMs = 0L;
            startedAtMs = 0L;
            durationMs = 0L;
            appliedGeneration = -1;
        }

        /** جيل الجذر المرئي حالياً (كل setContentView جيل). */
        public void markVisibleGeneration(int generation) {
            visibleGeneration = generation;
        }

        /** طُبّق التحويل على هذا الجيل تحديداً. */
        public void markApplied(int generation) {
            appliedGeneration = generation;
            visibleGeneration = generation;
        }

        /**
         * هل الحركة مطبقة على الجذر المرئي نفسه؟ بوابة غير نشطة لا تدّعي شيئاً (true)، ونشطة بجذر
         * مستبدل لم تُعد تطبيقها عليه = انتقال ضائع.
         */
        public boolean appliedToVisibleRoot() {
            return !active || (appliedGeneration >= 0 && appliedGeneration == visibleGeneration);
        }

        /**
         * هل نعيد التطبيق على جذر جديد الآن؟ نعم ما دامت البوابة حية: لم تبدأ وطلبها حديث، أو بدأت
         * وبقي من مدتها شيء. المنتهية/القديمة تُغلق هنا فلا تحرّك إعادة بناء لاحقة بلا انتقال.
         */
        public boolean shouldApplyOnRebuild(long nowMs) {
            if (!active) return false;
            if (!started) {
                long age = nowMs - requestedAtMs;
                if (age < 0 || age > PENDING_MAX_MS) {
                    cancel();
                    return false;
                }
                return true;
            }
            if (remainingMs(nowMs) <= 0) {
                cancel();
                return false;
            }
            return true;
        }

        /** المتبقي الآن؛ كامل المدة قبل أول رسم. */
        public long remainingMs(long nowMs) {
            if (!active) return 0L;
            return remainingEnterMs(startedAtMs, durationMs, nowMs);
        }

        /** تقدم الحركة 0..1 (0 قبل الرسم، 1 عند الاكتمال). */
        public float progress(long nowMs) {
            if (!active || !started || durationMs <= 0) {
                return 0f;
            }
            long remaining = remainingMs(nowMs);
            return Math.max(0f, Math.min(1f, 1f - (float) remaining / (float) durationMs));
        }

        /**
         * أول رسم فعلي للجذر المرئي: يبدأ عدّ المدة من هنا لا من الجدولة، ويعيد المدة الواجب
         * تحريكها (كاملة أول مرة، والمتبقي عند إعادة بناء أثناء الحركة حتى لا تطول ولا تقفز
         * للبداية).
         */
        public long startAtDraw(int generation, long nowMs) {
            if (!active) return 0L;
            markApplied(generation);
            if (!started) {
                started = true;
                startedAtMs = nowMs;
                return durationMs;
            }
            return remainingMs(nowMs);
        }

        /** إغلاق إن اكتملت المدة؛ يعيد هل أُغلقت الآن. */
        public boolean finishIfElapsed(long nowMs) {
            if (active && started && remainingMs(nowMs) <= 0) {
                cancel();
                return true;
            }
            return false;
        }
    }
}
