import io.github.asaso.mahami.LanguageRefreshLogic;
import io.github.asaso.mahami.ScrollStabilityLogic;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * اختبارات JVM لإعادة تهيئة اللغة في كل الشاشات (0.6.14): توقيع اللغة/الاتجاه، قرار إعادة إنشاء
 * شاشة قديمة في المكدس وحرّاسه (منتهية/مدمّرة/إعادة جارية)، قرار تحديث الأسطح الخارجية، صلاحية
 * استعادة مواضع التمرير وحصرها، قنوات الإشعارات المحدَّثة، وترميز حالة التحديد/الأقسام عبر إعادة
 * الإنشاء.
 *
 * <p>حدود صريحة: سلوك Activity/View نفسه (recreate قبل الرسم، استعادة قبل أول رسم، تحديث ودجت/إشعار
 * فعلي) بنيوي في BaseActivity ولا يُقاس على JVM بلا جهاز؛ المُختبَر هنا كل قرار يحرّك تلك الآلية.
 */
public class V614LanguageRefreshTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testSignature();
        testStaleAndRecreateDecision();
        testSurfacesDecision();
        testScrollRestoreDecision();
        testChannels();
        testStateEncoding();
        System.out.println("V614LanguageRefreshTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testSignature() {
        check("ar|rtl".equals(LanguageRefreshLogic.signature("ar", true)), "توقيع عربية RTL");
        check("en|ltr".equals(LanguageRefreshLogic.signature("en", false)), "توقيع إنجليزية LTR");
        check("ur|rtl".equals(LanguageRefreshLogic.signature("ur", true)), "توقيع أردية RTL");
        // تطبيع: فراغات/حروف كبيرة/فارغ لا تصنع توقيعاً آخر
        check(
                LanguageRefreshLogic.signature(" EN ", false)
                        .equals(LanguageRefreshLogic.signature("en", false)),
                "تطبيع رمز اللغة");
        check(
                "ar|ltr".equals(LanguageRefreshLogic.signature(null, false)),
                "رمز غائب يرجع للعربية");
        check("ar|rtl".equals(LanguageRefreshLogic.signature("", true)), "رمز فارغ يرجع للعربية");
        // فرض اتجاه معاكس وحده يغيّر التوقيع
        check(
                !LanguageRefreshLogic.signature("ar", true)
                        .equals(LanguageRefreshLogic.signature("ar", false)),
                "الاتجاه جزء من التوقيع");
    }

    private static void testStaleAndRecreateDecision() {
        String ar = LanguageRefreshLogic.signature("ar", true);
        String en = LanguageRefreshLogic.signature("en", false);
        String fr = LanguageRefreshLogic.signature("fr", false);

        // شاشة مهامي بُنيت بالعربية ثم اختيرت الإنجليزية في
        // الإعدادات: قديمة وتُعاد تهيئتها عند عودتها.
        check(LanguageRefreshLogic.isStale(ar, en), "مهامي عربية بعد اختيار إنجليزية قديمة");
        check(
                LanguageRefreshLogic.shouldRecreate(ar, en, false, false, false),
                "إعادة إنشاء شاشة قديمة في المكدس");
        // نفس اللغة الفعّالة (حسب لغة الهاتف ثم يدوي بنفسها):
        // لا إعادة عبثية ولا فقد موضع تمرير.
        check(!LanguageRefreshLogic.isStale(en, en), "نفس التوقيع ليس قديماً");
        check(
                !LanguageRefreshLogic.shouldRecreate(en, en, false, false, false),
                "لا إعادة عند نفس اللغة الفعّالة");
        // تغيّر لغة نظام أثناء «حسب لغة الهاتف»: توقيع جديد.
        check(
                LanguageRefreshLogic.shouldRecreate(en, fr, false, false, false),
                "تغيّر لغة النظام يعيد التهيئة");
        // رجوع للغة الأصلية قبل العودة للشاشة: لا إعادة.
        check(
                !LanguageRefreshLogic.shouldRecreate(ar, ar, false, false, false),
                "عودة للغة الأصلية تلغي الحاجة");
        // حرّاس: منتهية/مدمّرة/إعادة جارية لا تُعاد.
        check(
                !LanguageRefreshLogic.shouldRecreate(ar, en, true, false, false),
                "لا إعادة لشاشة تنتهي");
        check(
                !LanguageRefreshLogic.shouldRecreate(ar, en, false, true, false),
                "لا إعادة لشاشة مدمّرة");
        check(
                !LanguageRefreshLogic.shouldRecreate(ar, en, false, false, true),
                "لا إعادة مكررة أثناء إعادة جارية");
        // توقيع مبني غائب (نسخة قبل الآلية) يُعامل قديماً،
        // وغياب الحالي لا يخترع إعادة.
        check(LanguageRefreshLogic.isStale(null, en), "توقيع غائب قديم");
        check(
                !LanguageRefreshLogic.shouldRecreate(ar, null, false, false, false),
                "لا إعادة بلا توقيع حالي");
    }

    private static void testSurfacesDecision() {
        String ar = LanguageRefreshLogic.signature("ar", true);
        String en = LanguageRefreshLogic.signature("en", false);
        check(
                LanguageRefreshLogic.shouldRefreshSurfaces(null, ar),
                "أول تشغيل للعملية يحدّث الودجت/الإشعارات");
        check(LanguageRefreshLogic.shouldRefreshSurfaces(ar, en), "تغيّر اللغة يحدّث الأسطح");
        check(
                !LanguageRefreshLogic.shouldRefreshSurfaces(en, en),
                "نفس اللغة لا تحديث متكرر عند كل شاشة");
        check(!LanguageRefreshLogic.shouldRefreshSurfaces(ar, null), "لا تحديث بلا توقيع حالي");
    }

    private static void testScrollRestoreDecision() {
        check(LanguageRefreshLogic.canRestoreScrolls(1, 1), "منطقة تمرير واحدة تقابل نفسها");
        check(LanguageRefreshLogic.canRestoreScrolls(3, 3), "مناطق متعددة بنفس العدد");
        check(!LanguageRefreshLogic.canRestoreScrolls(2, 3), "اختلاف العدد يمنع استعادة خاطئة");
        check(!LanguageRefreshLogic.canRestoreScrolls(0, 0), "لا محفوظ لا استعادة");
        check(!LanguageRefreshLogic.canRestoreScrolls(1, 0), "اختفاء المنطقة يمنع الاستعادة");

        checkEq(LanguageRefreshLogic.clampPosition(500, 800), 500, "موضع داخل المحتوى كما هو");
        checkEq(
                LanguageRefreshLogic.clampPosition(900, 800),
                800,
                "محتوى انكمش باللغة الجديدة يُحصر لآخره");
        checkEq(LanguageRefreshLogic.clampPosition(-5, 800), 0, "موضع سالب يرجع للأعلى");
        checkEq(LanguageRefreshLogic.clampPosition(500, 0), 0, "محتوى بلا تمرير يبقى أعلى");
        // انعكاس صف أفقي مع انعكاس الاتجاه: البداية تبقى بداية
        checkEq(ScrollStabilityLogic.mirrorHorizontal(0, 300), 300, "بداية RTL تقابل بداية LTR");
        checkEq(
                ScrollStabilityLogic.mirrorHorizontal(300, 300),
                0,
                "نهاية تقابل نهاية عند الانعكاس");
    }

    private static void testChannels() {
        Set<String> ids = new HashSet<String>();
        Set<String> expected =
                new HashSet<String>(
                        Arrays.asList(
                                "focus_timer",
                                "task_reminders_alert",
                                "daily_review",
                                "sync_status",
                                "focus_sound"));
        for (LanguageRefreshLogic.ChannelSpec spec : LanguageRefreshLogic.CHANNELS) {
            check(spec.id != null && !spec.id.isEmpty(), "معرّف قناة غير فارغ");
            check(ids.add(spec.id), "معرّف قناة مكرر: " + spec.id);
            check(
                    spec.nameKeyAr != null && !spec.nameKeyAr.trim().isEmpty(),
                    "مفتاح اسم قناة " + spec.id);
            check(
                    spec.descriptionKeyAr == null || !spec.descriptionKeyAr.trim().isEmpty(),
                    "مفتاح وصف قناة " + spec.id);
        }
        check(ids.equals(expected), "كل قنوات التطبيق الخمس محدَّثة اللغة");
    }

    private static void testStateEncoding() {
        // تحديد متعدد في مهامي عبر إعادة الإنشاء
        List<String> uuids = Arrays.asList("uuid-1", "uuid-2");
        check(
                ScrollStabilityLogic.decodeKeys(ScrollStabilityLogic.encodeKeys(uuids))
                        .equals(uuids),
                "معرّفات التحديد تنجو من إعادة الإنشاء");
        check(ScrollStabilityLogic.decodeKeys(null).isEmpty(), "حالة غائبة تفك لقائمة فارغة");
        // أقسام قابلة للطي (مساعدة) عبر إعادة الإنشاء
        ScrollStabilityLogic.SectionState sections = new ScrollStabilityLogic.SectionState();
        sections.setExpanded("قسم أ", false);
        sections.setExpanded("قسم ب", true);
        ScrollStabilityLogic.SectionState restored = new ScrollStabilityLogic.SectionState();
        restored.decode(sections.encode());
        check(!restored.isExpanded("قسم أ", true), "قسم مطوي يبقى مطوياً بعد تغيير اللغة");
        check(restored.isExpanded("قسم ب", false), "قسم مفتوح يبقى مفتوحاً بعد تغيير اللغة");
    }
}
