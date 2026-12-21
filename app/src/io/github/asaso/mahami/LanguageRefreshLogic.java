package io.github.asaso.mahami;

/**
 * منطق إعادة تهيئة اللغة (0.6.14): قرار نقي قابل لاختبار JVM يحدّد هل الشاشة المعروضة بُنيت
 * بلغة/اتجاه غير الحاليين فيجب إعادة إنشائها قبل أن تُرى، وهل تُحدَّث الأسطح الخارجية
 * (الودجت/الإشعارات) وهل يصلح استعادة مواضع التمرير المحفوظة.
 *
 * <p>السبب الجذري الذي يعالجه: تغيير اللغة في الإعدادات كان يعيد إنشاء شاشة الإعدادات وحدها
 * (recreate محلي)، وبقية الشاشات في مكدس الرجوع (مهامي أولها) تبقى مبنية بالنصوص والاتجاه القديمين؛
 * onResume كان يحدّث حقل lang فقط ولا يعيد بناء أي عنصر، فلا تتغيّر اللغة إلا بإعادة إنشاء قسرية
 * كزر الشمس (تبديل المظهر). الحل: توقيع لغة لكل شاشة عند إنشائها، ومقارنته بالحالي عند كل عودة
 * للمقدمة/تغيّر إعدادات، فتُعاد تهيئة أي شاشة قديمة قبل رسمها — نفس آلية المظهر (recreate) لكن
 * مطبّقة على كل شاشة لا على الحالية فقط.
 */
public final class LanguageRefreshLogic {

    private LanguageRefreshLogic() {}

    /**
     * توقيع اللغة الفعّالة واتجاه التخطيط معاً: تغيير اللغة أو فرض اتجاه معاكس من إعدادات المظهر
     * كلاهما يجعل الشاشة المبنية قديمة. رمز فارغ/مجهول يُطبَّع للعربية (الأصل).
     */
    public static String signature(String effectiveLang, boolean rtl) {
        String code =
                effectiveLang == null
                        ? ""
                        : effectiveLang.trim().toLowerCase(java.util.Locale.ROOT);
        if (code.isEmpty()) code = "ar";
        return code + "|" + (rtl ? "rtl" : "ltr");
    }

    // ---------- اختيار اللغة من المنتقي (0.6.24) ----------
    // بلاغ جهاز بعد 0.6.23: «لا وجود لأي تغير عندما اختار
    // أي لغة». تتبّع المسار أظهر ثلاث ثغرات تجعل الاختيار
    // يبدو ميتاً ولو وصل الضغط: (1) توقيع اللغة كان يضم
    // اللغة الفعّالة والاتجاه فقط، فالتبديل بين «حسب لغة
    // الهاتف» ويدوي بنفس اللغة الفعّالة، وإعادة استيراد
    // حزمة معدّلة بنفس الاسم/الوضع، ينتجان التوقيع نفسه
    // فتُعدّ شاشات المكدس طازجة بنصوصها القديمة؛ (2) ضغط
    // اللغة الحالية كان يعود فوراً بلا أي أثر مرئي، وحالة
    // واجهة قديمة لأي سبب لا يشفيها اختيار اللغة نفسها؛
    // (3) الحفظ كان apply() غير متزامن فلا ضمان بقائه على
    // القرص إن أُغلق التطبيق/قُتلت عمليته فور الاختيار.
    // الدوال النقية أدناه هي قرار الاختيار كله وتُختبر على
    // JVM: قيمة الحفظ، اللغة الفعّالة، وتوقيع يضم الوضع
    // والفعّالة والاتجاه ومراجعة الحزمة المضافة.

    /**
     * القيمة التي تُحفظ في AppPrefs عند اختيار وضع من المنتقي: "system" للتلقائي، وضع الحزمة
     * المضافة كما هو (custom:rtl:id)، ورمز مطبّع للست المدمجة. إعادة تطبيقها على نفسها ثابتة
     * (ذهاب-إياب الحفظ/الفتح).
     */
    public static String savedValueForChoice(String choice) {
        if (I18n.isSystemMode(choice)) return I18n.SYSTEM;
        if (LanguagePackLogic.isCustomMode(choice)) {
            return choice.trim();
        }
        return I18n.normalizeLanguage(choice);
    }

    /**
     * اللغة الفعّالة لاختيار ما: التلقائي يُحلّ من وسم لغة الهاتف لمدعومة أو العربية، والمضافة
     * وضعها نفسه، والمدمجة رمزها المطبّع.
     */
    public static String effectiveForChoice(String choice, String systemTag) {
        String saved = savedValueForChoice(choice);
        if (I18n.SYSTEM.equals(saved)) {
            return I18n.resolveSystemLanguage(systemTag);
        }
        return saved;
    }

    /** هل يغيّر الاختيار الوضع المحفوظ الحالي فعلاً؟ */
    public static boolean choiceChangesMode(String currentMode, String choice) {
        return !savedValueForChoice(choice).equals(savedValueForChoice(currentMode));
    }

    /**
     * توقيع اختيار كامل لشاشة مبنية: الوضع المحفوظ (system/ رمز/custom) + اللغة الفعّالة + اتجاه
     * التخطيط + مراجعة الحزمة المضافة (I18n.customPackRevision). أي اختلاف في أي منها — تبديل وضع
     * بنفس الفعّالة، تغيّر لغة الهاتف، إعادة استيراد حزمة معدّلة، حذف المستعملة — يجعل الشاشة قديمة
     * فتُعاد تهيئتها عند عودتها.
     */
    public static String selectionSignature(
            String mode, String effectiveLang, boolean rtl, String revision) {
        return savedValueForChoice(mode)
                + "|"
                + signature(effectiveLang, rtl)
                + "|"
                + (revision == null ? "" : revision);
    }

    /** هل بُنيت الشاشة بتوقيع غير الحالي؟ غياب التوقيع = قديمة. */
    public static boolean isStale(String appliedSignature, String currentSignature) {
        if (currentSignature == null) return false;
        return !currentSignature.equals(appliedSignature);
    }

    /**
     * قرار إعادة الإنشاء: فقط عند قدم التوقيع، ولا إعادة لشاشة تنتهي/دُمّرت، ولا إعادة مكررة أثناء
     * إعادة جارية (منع حلقة عند وصول onStart/onResume للنسخة المغادِرة نفسها).
     */
    public static boolean shouldRecreate(
            String appliedSignature,
            String currentSignature,
            boolean finishing,
            boolean destroyed,
            boolean recreatePending) {
        if (finishing || destroyed || recreatePending) return false;
        return isStale(appliedSignature, currentSignature);
    }

    /**
     * هل تُحدَّث الأسطح الخارجية (ودجت/إشعار جارٍ/أسماء قنوات)؟ عند أول تشغيل للعملية (لا توقيع
     * محفوظ) وعند كل تغيّر فعلي، لا عند كل إنشاء شاشة بنفس اللغة.
     */
    public static boolean shouldRefreshSurfaces(
            String lastRefreshedSignature, String currentSignature) {
        if (currentSignature == null) return false;
        return !currentSignature.equals(lastRefreshedSignature);
    }

    /**
     * استعادة مواضع تمرير محفوظة بالترتيب لا تصلح إلا إن تطابق عدد مناطق التمرير قبل إعادة الإنشاء
     * وبعدها؛ اختلاف العدد يعني بنية مختلفة (لوحة فتحت/أغلقت) فالمواضع لا تقابل بعضها وتُترك الشاشة
     * تبدأ طبيعياً بدل قفز خاطئ.
     */
    public static boolean canRestoreScrolls(int savedCount, int currentCount) {
        return savedCount > 0 && savedCount == currentCount;
    }

    /** حصر موضع تمرير مستعاد ضمن [0, max] مهما تغيّر المحتوى. */
    public static int clampPosition(int position, int max) {
        if (position <= 0 || max <= 0) return 0;
        return Math.min(position, max);
    }

    /** قناة إشعارات قائمة يُحدَّث اسمها/وصفها عند تغيير اللغة. */
    public static final class ChannelSpec {
        public final String id;
        public final String nameKeyAr;
        public final String descriptionKeyAr;

        ChannelSpec(String id, String nameKeyAr, String descriptionKeyAr) {
            this.id = id;
            this.nameKeyAr = nameKeyAr;
            this.descriptionKeyAr = descriptionKeyAr;
        }
    }

    /**
     * كل قنوات إشعارات التطبيق (المعرّفات ومفاتيح الأسماء كما تُنشأ في
     * FocusStore/ReminderReceiver/DailyReview/ SyncManager/FocusSoundService). إعادة إنشاء قناة
     * قائمة بنفس المعرّف تحدّث الاسم والوصف فقط وتبقي أهمية القناة وإعدادات المستخدم كما هي؛ القناة
     * غير المنشأة بعد لا تُنشأ هنا حتى لا تظهر في إعدادات النظام قبل أول استخدام.
     */
    public static final ChannelSpec[] CHANNELS = {
        new ChannelSpec("focus_timer", "مؤقّت التركيز", "تنبيه عند انتهاء مرحلة تركيز أو استراحة"),
        // 0.6.25: قناة صامتة واحدة (النغمة من التطبيق نفسه)
        new ChannelSpec(
                ReminderSoundLogic.CHANNEL_ID, "تذكيرات المهام", "تنبيه عند وقت تذكير مهمة"),
        new ChannelSpec("daily_review", "الخطة اليومية", null),
        new ChannelSpec("sync_status", "حالة المزامنة", "تنبيه عند تكرار فشل مزامنة ملف Drive"),
        new ChannelSpec("focus_sound", "صوت التركيز", "صوت خلفية مولّد أثناء التركيز"),
    };
}
