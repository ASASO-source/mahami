package io.github.asaso.mahami;

/**
 * منطق التنقل بالسحب بين الأقسام الرئيسية الخالص (6.12-beta) بلا أي اعتماد على Android، قابل
 * للاختبار على JVM: ترتيب الأقسام كما في القائمة السفلية، الاتجاه المنطقي RTL/LTR، عتبتا المسافة
 * والسرعة، إلغاء الحركة العمودية الغالبة، وحدود الطرفين بلا التفاف. الربط باللمس والحركة والمؤشر في
 * BaseActivity (dispatchTouchEvent) حتى يشمل كل شاشة رئيسية تلقائياً دون تعديلها.
 *
 * <p>الاتجاه المنطقي: «التالي» هو القسم الذي يلي الحالي في ترتيب القائمة السفلية. في LTR يقع التالي
 * يميناً فيُسحب يساراً لجذبه (كما في ترقيم الصفحات)، وفي RTL يقع التالي يساراً فيُسحب يميناً. أي أن
 * إشارة الإزاحة المنطقية (موجبة = التالي) هي dx في RTL و-dx في LTR.
 */
public final class SwipeNavLogic {

    private SwipeNavLogic() {}

    /** الأقسام الرئيسية بترتيب القائمة السفلية نفسه. */
    public static final String[] SECTIONS = {"tasks", "focus", "assistant", "stats"};

    /** مفاتيح أسماء الأقسام العربية (تُترجم بـ t() عند العرض). */
    public static final String[] SECTION_LABEL_KEYS = {"مهامي", "التركيز", "المساعد", "الإحصائيات"};

    /**
     * وسم View لا يبدأ السحب فوقه تنقّلاً أبداً (بطاقة مهمة بسحب إكمال/حذف، القائمة السفلية، مؤشر
     * السحب نفسه).
     */
    public static final String NO_NAV_TAG = "mahami_no_swipe_nav";

    /**
     * وسم شريط التنقل السفلي نفسه (0.6.17): به يجده BaseActivity داخل شجرة الشاشة الرئيسية فيثبّته
     * خارج المحتوى المنزلق، فلا يتحرك مع انتقال المحتوى ولا يُعاد بناؤه مهتزاً. مميز عن NO_NAV_TAG
     * حتى لا تُستخرج بطاقة مهمة موسومة بمنع السحب.
     */
    public static final String BOTTOM_NAV_TAG = "mahami_bottom_nav";

    /** مدة انزلاق مؤشر التحديد بين تبويبين (مللي ثانية). */
    public static final long INDICATOR_SLIDE_MS = 260L;

    /** مدة انزلاق/تلاشي المحتوى عند الانتقال بين قسمين. */
    public static final long CONTENT_SLIDE_MS = 240L;

    /** إزاحة دخول المحتوى الجديد القصوى (dp) قبل الاستقرار. */
    public static final float CONTENT_ENTER_DP = 48f;

    /** شفافية المحتوى الداخل عند بدء الانتقال. */
    public static final float CONTENT_ENTER_ALPHA = 0.25f;

    /** أقصى عمر لانتقال معلّق بين نشاطين قبل تجاهله (ms). */
    public static final long PENDING_TRANSITION_MAX_MS = 2500L;

    /** بدء اعتبار الحركة سحباً أفقياً مقصوداً (dp). */
    public static final float ENGAGE_DISTANCE_DP = 18f;

    /** غلبة أفقية لازمة للبدء: |dx| >= النسبة × |dy|. */
    public static final float ENGAGE_RATIO = 1.6f;

    /** غلبة عمودية تُلغي التتبع لهذه اللمسة نهائياً (dp). */
    public static final float VERTICAL_CANCEL_DP = 18f;

    /** مسافة سحب كافية وحدها للتنقل عند الإفلات (dp). */
    public static final float COMMIT_DISTANCE_DP = 72f;

    /** مسافة أقصر تكفي مع سرعة قذف واضحة بنفس الاتجاه (dp). */
    public static final float FLING_MIN_DISTANCE_DP = 40f;

    /** سرعة قذف كافية مع المسافة الأقصر (dp/ثانية). */
    public static final float FLING_MIN_VELOCITY_DPS = 450f;

    /** نسبة غلبة أفقية لازمة عند الإفلات أيضاً. */
    public static final float COMMIT_RATIO = 1.4f;

    /** أقصى إزاحة مرئية للمحتوى أثناء السحب (dp). */
    public static final float MAX_TRANSLATION_DP = 56f;

    /** أقصى إزاحة عند الطرف بلا قسم تالٍ/سابق (مقاومة، dp). */
    public static final float EDGE_TRANSLATION_DP = 18f;

    /** موضع قسم في الترتيب، أو -1 إن لم يكن قسماً رئيسياً. */
    public static int indexOf(String section) {
        if (section == null) return -1;
        for (int i = 0; i < SECTIONS.length; i++) {
            if (SECTIONS[i].equals(section)) return i;
        }
        return -1;
    }

    public static boolean isMainSection(String section) {
        return indexOf(section) >= 0;
    }

    /** القسم عند موضع، أو null خارج الحدود (بلا التفاف). */
    public static String sectionAt(int index) {
        return index >= 0 && index < SECTIONS.length ? SECTIONS[index] : null;
    }

    /**
     * قسم شاشة رئيسية من اسم كلاسها البسيط، أو null لغيرها. بهذا لا يفعّل buildBottomNav السحب في
     * شاشات فرعية تستعير القائمة السفلية (تنظيم/تقويم/إعدادات/مساعدة/ إنتاجية) رغم تمريرها اسم قسم
     * للتلوين.
     */
    public static String sectionForActivity(String simpleClassName) {
        if ("MainActivity".equals(simpleClassName)) return "tasks";
        if ("FocusActivity".equals(simpleClassName)) return "focus";
        if ("AssistantActivity".equals(simpleClassName)) {
            return "assistant";
        }
        if ("StatsActivity".equals(simpleClassName)) return "stats";
        return null;
    }

    /**
     * هل يظهر شريط التنقل السفلي في هذه الشاشة؟ (0.6.17) الأقسام الأربعة الرئيسية فقط؛ الإعدادات
     * والمزامنة والحظر وتخصيص الساعة وتنظيم والتقويم والمساعدة والإعداد الأولي والإنتاجية والمشاركة
     * والقفل والحظر الجاري وعودة المزامنة الخارجية وكل شاشة فرعية أو غير معروفة: لا شريط (إغلاق آمن
     * عند الشك)، ولها زر رجوع واضح ومساحة محتوى كاملة بدلاً منه.
     */
    public static boolean showsBottomNav(String simpleClassName) {
        return sectionForActivity(simpleClassName) != null;
    }

    /**
     * هل تحتاج الشاشة زر رجوع ظاهراً لأن لا شريط تنقل فيها؟ الشاشات الفرعية القابلة للرجوع منها
     * نعم؛ الإعداد الأولي (تخطٍّ/التالي) والقفل والحظر الجاري والمشاركة الواردة وعودة OAuth لها
     * مسارات خروجها الخاصة فلا زر رجوع إضافي، والأقسام الرئيسية لا تحتاجه.
     */
    public static boolean needsBackButton(String simpleClassName) {
        if (simpleClassName == null || showsBottomNav(simpleClassName)) {
            return false;
        }
        return "SettingsActivity".equals(simpleClassName)
                || "SettingsSectionActivity".equals(simpleClassName)
                || "SyncActivity".equals(simpleClassName)
                || "AppBlockActivity".equals(simpleClassName)
                || "ClockCustomizeActivity".equals(simpleClassName)
                || "OrganizeActivity".equals(simpleClassName)
                || "CalendarActivity".equals(simpleClassName)
                || "HelpActivity".equals(simpleClassName)
                || "ProductivityActivity".equals(simpleClassName);
    }

    /** مفتاح اسم قسم عربياً، أو null لقسم غير رئيسي. */
    public static String labelKey(String section) {
        int index = indexOf(section);
        return index >= 0 ? SECTION_LABEL_KEYS[index] : null;
    }

    /**
     * إزاحة منطقية: موجبة تعني نحو القسم التالي في الترتيب، سالبة نحو السابق، بحسب اتجاه التخطيط
     * الحالي.
     */
    public static float logicalDx(float dxDp, boolean rtl) {
        return rtl ? dxDp : -dxDp;
    }

    /** خطوة الترتيب (+1 تالٍ / -1 سابق / 0 لا حركة) لإزاحة. */
    public static int deltaFor(float dxDp, boolean rtl) {
        float logical = logicalDx(dxDp, rtl);
        if (logical > 0) return 1;
        if (logical < 0) return -1;
        return 0;
    }

    /**
     * القسم المستهدف بإزاحة حالية أثناء السحب (للمؤشر)، أو null عند الطرف/بلا إزاحة. لا يشترط بلوغ
     * عتبة الإفلات.
     */
    public static String targetFor(String current, float dxDp, boolean rtl) {
        int index = indexOf(current);
        int delta = deltaFor(dxDp, rtl);
        if (index < 0 || delta == 0) return null;
        return sectionAt(index + delta);
    }

    /**
     * هل بدأت حركة أفقية مقصودة تستحق أخذ اللمسة من المحتوى؟ مسافة دنيا وغلبة أفقية واضحة، فلا
     * تُسرق نقرة ولا بداية تمرير عمودي ولا سحب قطري متردد.
     */
    public static boolean shouldEngage(float dxDp, float dyDp) {
        float ax = Math.abs(dxDp);
        return ax >= ENGAGE_DISTANCE_DP && ax >= ENGAGE_RATIO * Math.abs(dyDp);
    }

    /**
     * هل غلبت الحركة العمودية بحيث تُلغى إمكانية التنقل لهذه اللمسة نهائياً (تمرير قائمة/رسائل) فلا
     * يفاجئ إفلات أفقي لاحق بتنقّل؟
     */
    public static boolean verticalDominant(float dxDp, float dyDp) {
        float ay = Math.abs(dyDp);
        return ay >= VERTICAL_CANCEL_DP && ay >= Math.abs(dxDp);
    }

    /**
     * قرار الإفلات: القسم الذي يُنتقل إليه أو null للبقاء. يلزم اتجاه أفقي غالب ومسافة كافية، أو
     * مسافة أقصر مع قذف سريع بنفس اتجاه الإزاحة؛ قذف عكسي قوي عند الإفلات (سحب ثم ردّ) يلغي،
     * والطرفان لا يلتفّان.
     */
    public static String decide(
            String current, float dxDp, float dyDp, float velocityXDps, boolean rtl) {
        int index = indexOf(current);
        if (index < 0) return null;
        float ax = Math.abs(dxDp);
        if (ax < COMMIT_RATIO * Math.abs(dyDp)) return null;
        boolean byDistance = ax >= COMMIT_DISTANCE_DP;
        boolean sameDirectionVelocity =
                velocityXDps != 0 && Math.signum(velocityXDps) == Math.signum(dxDp);
        boolean byFling =
                ax >= FLING_MIN_DISTANCE_DP
                        && sameDirectionVelocity
                        && Math.abs(velocityXDps) >= FLING_MIN_VELOCITY_DPS;
        if (!byDistance && !byFling) return null;
        // ردّ قوي عكس السحب عند الإفلات: نية تراجع لا تنقّل.
        if (!sameDirectionVelocity && Math.abs(velocityXDps) >= FLING_MIN_VELOCITY_DPS) {
            return null;
        }
        int delta = deltaFor(dxDp, rtl);
        if (delta == 0) return null;
        return sectionAt(index + delta);
    }

    /**
     * إزاحة المحتوى المرئية أثناء السحب (dp، بإشارة dx الفيزيائية): تتبع الإصبع مخففةً بسقف،
     * وبمقاومة أشد عند طرف لا قسم بعده حتى يُحسّ الحد دون قفزة.
     */
    public static float translationDp(String current, float dxDp, boolean rtl) {
        boolean hasTarget = targetFor(current, dxDp, rtl) != null;
        float cap = hasTarget ? MAX_TRANSLATION_DP : EDGE_TRANSLATION_DP;
        float factor = hasTarget ? 0.35f : 0.12f;
        float moved = dxDp * factor;
        if (moved > cap) return cap;
        if (moved < -cap) return -cap;
        return moved;
    }

    /** تقدم السحب نحو عتبة الالتزام (0..1) لشفافية المؤشر: يبلغ 1 عند مسافة الالتزام الكاملة. */
    public static float progress(float dxDp) {
        float p = Math.abs(dxDp) / COMMIT_DISTANCE_DP;
        if (p < 0f) return 0f;
        return Math.min(1f, p);
    }

    // ---------- مؤشر التحديد المنزلق والحركة (0.6.17) ----------
    // موضع المؤشر كسرٌ في ترتيب الأقسام (0=مهامي .. 3=
    // الإحصائيات) لا بكسلات: التحويل لموضع فيزيائي يراعي
    // RTL/LTR في physicalSlot، فلا ينعكس المؤشر عن تبويبه.

    /** حصر موضع مؤشر كسري داخل حدود الأقسام الأربعة. */
    public static float clampIndicator(float fraction) {
        if (Float.isNaN(fraction)) return 0f;
        if (fraction < 0f) return 0f;
        return Math.min(SECTIONS.length - 1f, fraction);
    }

    /**
     * موضع المؤشر أثناء سحب جارٍ: يتحرك من القسم الحالي نحو المستهدف بمقدار تقدم السحب نحو عتبة
     * الالتزام، ويقف عند الطرف بمقاومة (لا يتجاوز أول/آخر تبويب) فلا يوحي بقسم غير موجود.
     */
    public static float indicatorForSwipe(String current, float dxDp, boolean rtl) {
        int index = indexOf(current);
        if (index < 0) return 0f;
        int delta = deltaFor(dxDp, rtl);
        if (delta == 0) return index;
        float moved = index + delta * progress(dxDp);
        // عند الطرف لا هدف: حركة مقاومة صغيرة فقط.
        if (sectionAt(index + delta) == null) {
            moved = index + delta * progress(dxDp) * 0.18f;
        }
        return clampIndicator(moved);
    }

    /**
     * موضع المؤشر أثناء انتقال مبرمج (نقر/إفلات ملتزم): استيفاء خطي من قسم لقسم؛ منحنى التسارع
     * يطبّقه المحرّك على progress قبل تمريره هنا.
     */
    public static float indicatorBetween(int fromIndex, int toIndex, float progress) {
        float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        return clampIndicator(fromIndex + (toIndex - fromIndex) * p);
    }

    /**
     * الخانة الفيزيائية (0=أقصى اليسار) لموضع مؤشر منطقي: في LTR الترتيب من اليسار، وفي RTL أول قسم
     * أقصى اليمين فينعكس الموضع حول المنتصف.
     */
    public static float physicalSlot(float fraction, boolean rtl) {
        float clamped = clampIndicator(fraction);
        return rtl ? (SECTIONS.length - 1f - clamped) : clamped;
    }

    /**
     * إشارة إزاحة دخول المحتوى الجديد فيزيائياً (+1 يميناً/ -1 يساراً/0 بلا انتقال): القسم التالي
     * يقع يساراً في RTL فيدخل محتواه من اليسار، ويميناً في LTR فيدخل من اليمين؛ والسابق عكسه. خروج
     * المحتوى القديم عكسها تماماً (يُدفع نحو جهة القسم المغادَر).
     */
    public static int contentEnterSign(int fromIndex, int toIndex, boolean rtl) {
        if (fromIndex < 0 || toIndex < 0 || fromIndex == toIndex) {
            return 0;
        }
        int step = toIndex > fromIndex ? 1 : -1;
        return rtl ? -step : step;
    }

    /** إشارة خروج المحتوى القديم: عكس دخول الجديد. */
    public static int contentExitSign(int fromIndex, int toIndex, boolean rtl) {
        return -contentEnterSign(fromIndex, toIndex, rtl);
    }

    /**
     * تقليل الحركة من النظام: مقياس مدة الرسوم أو الانتقال صفر يعني أن المستخدم أوقف الحركة
     * (إمكانية وصول/ خيارات مطوّر) فيُلغى الانزلاق والتلاشي معاً ويبقى الانتقال فورياً. لا إعداد
     * مقابل داخل التطبيق حالياً. قيمة سالبة/NaN تعني غير مضبوطة فلا تُعدّ تقليلاً.
     */
    public static boolean reducedMotion(float animatorScale, float transitionScale) {
        return animatorScale == 0f || transitionScale == 0f;
    }

    /** مدة حركة فعلية: صفر عند تقليل الحركة. */
    public static long motionDurationMs(long baseMs, boolean reducedMotion) {
        return reducedMotion ? 0L : Math.max(0L, baseMs);
    }

    /**
     * هل ما زال انتقال معلّق بين نشاطين صالحاً لتشغيل حركة الدخول/المؤشر في الوجهة؟ يلزم تطابق
     * الوجهة وحداثة الطلب؛ انتقال قديم (عودة من خلفية/رابط) لا يحرّك شاشة لم يطلبها المستخدم الآن.
     */
    public static boolean pendingTransitionValid(
            String pendingTarget, String arrivingSection, long requestedAtMs, long nowMs) {
        if (pendingTarget == null || !pendingTarget.equals(arrivingSection)) {
            return false;
        }
        long age = nowMs - requestedAtMs;
        return age >= 0 && age <= PENDING_TRANSITION_MAX_MS;
    }
}
