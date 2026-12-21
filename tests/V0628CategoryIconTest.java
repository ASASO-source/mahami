import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.CategoryIconLogic;
import io.github.asaso.mahami.Task;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * اختبارات JVM لنظام أيقونات التصنيف/المشروع (0.6.28، مسار 3): مفاتيح مستقرة ولوحة خفيفة مقروءة،
 * استنتاج عربي/إنجليزي بمطابقة كلمات لا ابتلاع جزئي، تطبيع أسماء، ترميز/فك اختيار آمن ومتوافق
 * رجعياً (مجهول من إصدار أحدث يُحفظ ويُرسم عاماً)، خريطة JSON متسامحة، دمج LWW بشواهد حذف، إعادة
 * تسمية، سقف حجم، وحل شارة المهمة. رسم Canvas واللمس على الجهاز فقط؛ هنا فحص مصدر يثبت غياب emoji
 * وسماكة موحدة.
 */
public class V0628CategoryIconTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void eq(Object actual, Object expected, String name) {
        check(
                expected == null ? actual == null : expected.equals(actual),
                name + " (فعلي=" + actual + " متوقع=" + expected + ")");
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testIconAndColorCatalog();
        testInferenceArabic();
        testInferenceEnglishAndTraps();
        testNormalizeAndLookup();
        testEncodeDecode();
        testResolve();
        testStylesJson();
        testMergeRenameCap();
        testBadgeForTask();
        testViewSource();
        System.out.println("V0628CategoryIconTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testIconAndColorCatalog() {
        check(
                CategoryIconLogic.ICON_KEYS.length == CategoryIconLogic.ICON_LABELS_AR.length,
                "لكل أيقونة تسمية");
        check(
                CategoryIconLogic.COLOR_KEYS.length == CategoryIconLogic.COLOR_ARGB.length
                        && CategoryIconLogic.COLOR_KEYS.length
                                == CategoryIconLogic.COLOR_LABELS_AR.length,
                "لكل لون قيمة وتسمية");
        String[] required = {
            "education",
            "medical",
            "work",
            "finance",
            "code",
            "personal",
            "health",
            "home",
            "travel",
            "shopping",
            "sport",
            "general"
        };
        for (String key : required) {
            check(CategoryIconLogic.isKnownIcon(key), "أيقونة مطلوبة موجودة: " + key);
            check(
                    CategoryIconLogic.isPaletteColor(CategoryIconLogic.defaultColorKey(key)),
                    "لون افتراضي من اللوحة: " + key);
        }
        eq(
                CategoryIconLogic.defaultIconKey(CategoryIconLogic.KIND_CATEGORY),
                "general",
                "افتراضي التصنيف عام");
        eq(
                CategoryIconLogic.defaultIconKey(CategoryIconLogic.KIND_PROJECT),
                "folder",
                "افتراضي المشروع مجلد");
        eq(CategoryIconLogic.drawableIconKey("rocket"), "general", "مجهول يُرسم عاماً");
        eq(CategoryIconLogic.drawableIconKey(null), "general", "null يُرسم عاماً");
        // كل لون لوحة مقروء حبراً فوق صبغته على سطحين نموذجيين
        int[] surfaces = {0xFF111827, 0xFFFFFFFF};
        for (int surface : surfaces) {
            for (String key : CategoryIconLogic.COLOR_KEYS) {
                int argb = CategoryIconLogic.colorArgb(key);
                int ink = CategoryIconLogic.readableInkArgb(argb, surface);
                int bg = CategoryIconLogic.softBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, bg) >= 3.0,
                        "تباين " + key + " على سطح " + Integer.toHexString(surface));
            }
        }
        // لون مخصص شبه أبيض على سطح أبيض يُغمَّق للقراءة فقط
        int pale = 0xFFFEF9C3;
        int ink = CategoryIconLogic.readableInkArgb(pale, 0xFFFFFFFF);
        check(ink != pale, "حبر فاتح جداً يُعدَّل");
        check(
                BackgroundLogic.contrastRatio(
                                ink, CategoryIconLogic.softBackgroundArgb(pale, 0xFFFFFFFF))
                        >= 3.0,
                "الحبر المعدَّل مقروء");
        eq(CategoryIconLogic.colorArgb("#0f766e"), 0xFF0F766E, "لون مخصص يُقرأ");
        check(CategoryIconLogic.colorArgb("#xyz") == 0, "لون تالف صفر");
        check(CategoryIconLogic.colorArgb("futurecolor") == 0, "لون مستقبلي مجهول صفر هنا");
    }

    private static void testInferenceArabic() {
        int cat = CategoryIconLogic.KIND_CATEGORY;
        eq(CategoryIconLogic.inferIconKey(cat, "دراسة"), "education", "دراسة تعليم");
        eq(
                CategoryIconLogic.inferIconKey(cat, "الدِّرَاسَة"),
                "education",
                "تشكيل وأل لا يكسران الاستنتاج");
        eq(CategoryIconLogic.inferIconKey(cat, "شغل"), "work", "قيمة التصنيف القائمة شغل عمل");
        eq(CategoryIconLogic.inferIconKey(cat, "صحة"), "health", "صحة صحة لا طب");
        eq(CategoryIconLogic.inferIconKey(cat, "مواعيد الطبيب"), "medical", "طبيب طب رغم مواعيد");
        eq(
                CategoryIconLogic.inferIconKey(cat, "ميزانية البيت"),
                "finance",
                "ميزانية مالية قبل بيت");
        eq(CategoryIconLogic.inferIconKey(cat, "برمجة التطبيق"), "code", "برمجة");
        eq(CategoryIconLogic.inferIconKey(cat, "شخصي"), "personal", "شخصي");
        eq(CategoryIconLogic.inferIconKey(cat, "ترتيب المنزل"), "home", "منزل");
        eq(CategoryIconLogic.inferIconKey(cat, "تحضير سفر"), "travel", "سفر");
        eq(CategoryIconLogic.inferIconKey(cat, "مشتريات الأسبوع"), "shopping", "مشتريات تسوق");
        eq(CategoryIconLogic.inferIconKey(cat, "رياضة وتمارين"), "sport", "رياضة");
        eq(CategoryIconLogic.inferIconKey(cat, "بالعمل"), "work", "بادئة ب+أل تُجرَّد");
        eq(CategoryIconLogic.inferIconKey(cat, "أخرى"), "general", "أخرى عام");
        eq(CategoryIconLogic.inferIconKey(cat, ""), "general", "فارغ عام للتصنيف");
        eq(
                CategoryIconLogic.inferIconKey(CategoryIconLogic.KIND_PROJECT, ""),
                "folder",
                "فارغ مجلد للمشروع");
        eq(CategoryIconLogic.inferIconKey(cat, "مشروع غامض ٤٢"), "general", "مجهول عام لا تخمين");
    }

    private static void testInferenceEnglishAndTraps() {
        int cat = CategoryIconLogic.KIND_CATEGORY;
        eq(CategoryIconLogic.inferIconKey(cat, "Study plan"), "education", "study");
        eq(CategoryIconLogic.inferIconKey(cat, "Books"), "education", "جمع إنجليزي");
        eq(CategoryIconLogic.inferIconKey(cat, "Work"), "work", "work");
        eq(CategoryIconLogic.inferIconKey(cat, "Hospital visits"), "medical", "hospital");
        eq(CategoryIconLogic.inferIconKey(cat, "Budget 2026"), "finance", "budget");
        eq(CategoryIconLogic.inferIconKey(cat, "Android app"), "code", "android/app");
        eq(CategoryIconLogic.inferIconKey(cat, "Gym"), "sport", "gym");
        eq(CategoryIconLogic.inferIconKey(cat, "Home cleaning"), "home", "home");
        // فخاخ ابتلاع جزئي: كلمة كاملة فقط
        eq(CategoryIconLogic.inferIconKey(cat, "عملات رقمية"), "finance", "عملات مالية لا عمل");
        eq(CategoryIconLogic.inferIconKey(cat, "مطبخ جديد"), "home", "مطبخ منزل لا طب");
        eq(CategoryIconLogic.inferIconKey(cat, "Workshop"), "general", "workshop لا تبتلع work");
        eq(CategoryIconLogic.inferIconKey(cat, "Homework"), "education", "homework تعليم لا منزل");
    }

    private static void testNormalizeAndLookup() {
        eq(
                CategoryIconLogic.normalizeName("  الدِّراسة  الجامعية "),
                "الدراسه الجامعيه",
                "تطبيع تشكيل ومسافات وتاء");
        eq(CategoryIconLogic.normalizeName("Study"), "study", "لاتيني صغير");
        eq(CategoryIconLogic.normalizeName(null), "", "null فارغ");
        eq(
                CategoryIconLogic.styleKey(CategoryIconLogic.KIND_PROJECT, "إطلاق الموقع"),
                "project:اطلاق الموقع",
                "مفتاح مشروع مُطبَّع");
        Map<String, CategoryIconLogic.Style> styles = new LinkedHashMap<>();
        styles =
                CategoryIconLogic.withStyle(
                        styles,
                        CategoryIconLogic.KIND_CATEGORY,
                        "عمل",
                        new CategoryIconLogic.Style("work", "blue", 0),
                        100);
        check(
                CategoryIconLogic.lookup(styles, CategoryIconLogic.KIND_CATEGORY, "العمل") != null,
                "بحث بديل أل");
        check(
                CategoryIconLogic.lookup(styles, CategoryIconLogic.KIND_PROJECT, "عمل") == null,
                "النوعان منفصلان رغم الاسم نفسه");
        check(
                CategoryIconLogic.lookup(styles, CategoryIconLogic.KIND_CATEGORY, "دراسة") == null,
                "غياب إدخال تلقائي");
        check(
                CategoryIconLogic.lookup(null, CategoryIconLogic.KIND_CATEGORY, "عمل") == null,
                "خريطة null آمنة");
    }

    private static void testEncodeDecode() {
        eq(
                CategoryIconLogic.encodeStyle(new CategoryIconLogic.Style("education", "blue", 5)),
                "education|blue",
                "ترميز كامل");
        eq(
                CategoryIconLogic.encodeStyle(new CategoryIconLogic.Style("work", "", 5)),
                "work",
                "ترميز أيقونة فقط");
        eq(
                CategoryIconLogic.encodeStyle(new CategoryIconLogic.Style("", "rose", 5)),
                "|rose",
                "ترميز لون فقط");
        eq(
                CategoryIconLogic.encodeStyle(new CategoryIconLogic.Style("", "", 5)),
                "",
                "تلقائي فارغ");
        eq(CategoryIconLogic.encodeStyle(null), "", "null فارغ");

        CategoryIconLogic.Style decoded = CategoryIconLogic.decodeStyle("education|blue", 9);
        eq(decoded.icon, "education", "فك أيقونة");
        eq(decoded.color, "blue", "فك لون");
        check(decoded.updatedAt == 9, "فك طابع");
        eq(CategoryIconLogic.decodeStyle("work", 0).icon, "work", "اسم قديم وحده");
        eq(CategoryIconLogic.decodeStyle("|#0f766e", 0).color, "#0F766E", "لون مخصص يُطبَّع");
        check(CategoryIconLogic.decodeStyle("!!|@@", 0).isAuto(), "تالف يصير تلقائياً لا استثناء");
        check(CategoryIconLogic.decodeStyle(null, 0).isAuto(), "null تلقائي");
        check(CategoryIconLogic.decodeStyle("", 0).isAuto(), "فارغ تلقائي");
        // توافق إصدار أحدث: مجهول سليم الصيغة يُحفظ كما هو
        CategoryIconLogic.Style future = CategoryIconLogic.decodeStyle("rocket|sunset", 3);
        eq(future.icon, "rocket", "أيقونة مستقبلية محفوظة");
        eq(future.color, "sunset", "لون مستقبلي محفوظ");
        eq(CategoryIconLogic.encodeStyle(future), "rocket|sunset", "إعادة كتابة بلا فقدان");
        eq(CategoryIconLogic.sanitizeIcon(" Work "), "work", "تنظيف حالة ومسافات");
        eq(CategoryIconLogic.sanitizeIcon("a b"), "", "مسافة داخلية تالفة");
        eq(CategoryIconLogic.sanitizeColor("#12345"), "", "لون قصير تالف");
    }

    private static void testResolve() {
        int cat = CategoryIconLogic.KIND_CATEGORY;
        // بلا أي إدخال: استنتاج + لون افتراضي (توافق رجعي)
        CategoryIconLogic.Resolved auto = CategoryIconLogic.resolve(cat, "دراسة", null);
        eq(auto.iconKey, "education", "حل تلقائي أيقونة");
        eq(auto.colorKey, "indigo", "حل تلقائي لون");
        check(!auto.explicitIcon && !auto.explicitColor, "تلقائي غير صريح");
        check(auto.colorArgb != 0, "لون محلول غير صفر");

        Map<String, CategoryIconLogic.Style> styles = new LinkedHashMap<>();
        styles =
                CategoryIconLogic.withStyle(
                        styles, cat, "دراسة", new CategoryIconLogic.Style("star", "rose", 0), 10);
        CategoryIconLogic.Resolved chosen = CategoryIconLogic.resolve(cat, "الدراسة", styles);
        eq(chosen.iconKey, "star", "اختيار صريح يفوز على الاستنتاج");
        eq(chosen.colorKey, "rose", "لون صريح يفوز");
        check(chosen.explicitIcon && chosen.explicitColor, "صراحة معلّمة");

        // لون فقط: أيقونة مستنتجة بلون مختار
        styles =
                CategoryIconLogic.withStyle(
                        styles, cat, "دراسة", new CategoryIconLogic.Style("", "green", 0), 11);
        CategoryIconLogic.Resolved colorOnly = CategoryIconLogic.resolve(cat, "دراسة", styles);
        eq(colorOnly.iconKey, "education", "لون فقط يبقي الاستنتاج");
        eq(colorOnly.colorKey, "green", "لون فقط مطبق");

        // إلغاء صريح (شاهد) يعود للاستنتاج
        styles =
                CategoryIconLogic.withStyle(
                        styles, cat, "دراسة", new CategoryIconLogic.Style("", "", 0), 12);
        eq(
                CategoryIconLogic.resolve(cat, "دراسة", styles).iconKey,
                "education",
                "شاهد حذف استنتاج");
        check(
                CategoryIconLogic.lookup(styles, cat, "دراسة") != null,
                "الشاهد محفوظ لا محذوف المفتاح");

        // أيقونة مستقبلية مجهولة: تُرسم عاماً وتبقى صريحة
        styles =
                CategoryIconLogic.withStyle(
                        styles,
                        cat,
                        "دراسة",
                        new CategoryIconLogic.Style("rocket", "sunset", 0),
                        13);
        CategoryIconLogic.Resolved future = CategoryIconLogic.resolve(cat, "دراسة", styles);
        eq(future.iconKey, "general", "مستقبلية تُرسم عاماً");
        check(future.explicitIcon, "مستقبلية صريحة رغم الرسم");
        eq(future.colorKey, "teal", "لون مستقبلي يرجع لافتراضي الأيقونة المرسومة");
    }

    private static void testStylesJson() {
        Map<String, CategoryIconLogic.Style> styles = new LinkedHashMap<>();
        styles =
                CategoryIconLogic.withStyle(
                        styles,
                        CategoryIconLogic.KIND_CATEGORY,
                        "دراسة",
                        new CategoryIconLogic.Style("education", "indigo", 0),
                        100);
        styles =
                CategoryIconLogic.withStyle(
                        styles,
                        CategoryIconLogic.KIND_PROJECT,
                        "إطلاق \"الموقع\"",
                        new CategoryIconLogic.Style("code", "#0F766E", 0),
                        200);
        styles =
                CategoryIconLogic.withStyle(
                        styles,
                        CategoryIconLogic.KIND_CATEGORY,
                        "قديم",
                        new CategoryIconLogic.Style("", "", 0),
                        300);
        String json = CategoryIconLogic.stylesToJson(styles);
        CategoryIconLogic.ParseResult parsed = CategoryIconLogic.stylesFromJson(json);
        check(parsed.errors.isEmpty(), "JSON سليم بلا أخطاء: " + parsed.errors);
        eq(parsed.styles, styles, "ذهاب وعودة JSON كاملاً بشاهد");
        eq(CategoryIconLogic.stylesToJson(parsed.styles), json, "كتابة حتمية ثابتة");

        check(CategoryIconLogic.stylesFromJson(null).styles.isEmpty(), "null فارغ بلا خطأ");
        check(CategoryIconLogic.stylesFromJson("").styles.isEmpty(), "فارغ فارغ");
        CategoryIconLogic.ParseResult broken = CategoryIconLogic.stylesFromJson("{ليس json");
        check(
                broken.styles.isEmpty() && !broken.errors.isEmpty(),
                "تالف كلياً خطأ مبلغ لا استثناء");
        CategoryIconLogic.ParseResult mixed =
                CategoryIconLogic.stylesFromJson(
                        "{\"version\":9,\"styles\":{"
                                + "\"category:دراسه\":{\"icon\":\"education\","
                                + "\"color\":\"blue\",\"updated_at\":5},"
                                + "\"bad:key\":{\"icon\":\"work\"},"
                                + "\"category:عمل\":\"work|rose\","
                                + "\"category:تالف\":42}}");
        check(mixed.styles.size() == 2, "عناصر سليمة تنجو من مختلط: " + mixed.styles.keySet());
        eq(mixed.styles.get("category:عمل").icon, "work", "قيمة مضغوطة مقبولة");
        check(mixed.styles.get("category:دراسه").updatedAt == 5, "طابع مقروء");
        check(!mixed.errors.isEmpty(), "أخطاء العناصر مبلغة");
        check(!CategoryIconLogic.isValidStyleKey("category:"), "مفتاح بلا اسم مرفوض");
        check(!CategoryIconLogic.isValidStyleKey("other:عمل"), "بادئة مجهولة مرفوضة");
        check(!CategoryIconLogic.isValidStyleKey("category:عمل "), "مفتاح غير مُطبَّع مرفوض");
    }

    private static void testMergeRenameCap() {
        int cat = CategoryIconLogic.KIND_CATEGORY;
        Map<String, CategoryIconLogic.Style> local = new LinkedHashMap<>();
        local =
                CategoryIconLogic.withStyle(
                        local, cat, "عمل", new CategoryIconLogic.Style("work", "blue", 0), 100);
        Map<String, CategoryIconLogic.Style> remote = new LinkedHashMap<>();
        remote =
                CategoryIconLogic.withStyle(
                        remote, cat, "عمل", new CategoryIconLogic.Style("star", "rose", 0), 90);
        remote =
                CategoryIconLogic.withStyle(
                        remote, cat, "دراسة", new CategoryIconLogic.Style("education", "", 0), 90);
        Map<String, CategoryIconLogic.Style> merged = CategoryIconLogic.mergeStyles(local, remote);
        eq(CategoryIconLogic.lookup(merged, cat, "عمل").icon, "work", "الأحدث محلياً يفوز");
        check(CategoryIconLogic.lookup(merged, cat, "دراسة") != null, "جديد بعيد يُضم");
        check(local.size() == 1 && remote.size() == 2, "الدمج لا يلمس المدخلتين");

        // شاهد أحدث يلغي اختياراً أقدم من جهاز آخر
        Map<String, CategoryIconLogic.Style> cancelled =
                CategoryIconLogic.withStyle(
                        new LinkedHashMap<>(),
                        cat,
                        "عمل",
                        new CategoryIconLogic.Style("", "", 0),
                        200);
        Map<String, CategoryIconLogic.Style> afterCancel =
                CategoryIconLogic.mergeStyles(local, cancelled);
        check(
                CategoryIconLogic.lookup(afterCancel, cat, "عمل").isAuto(),
                "شاهد أحدث يلغي ولا يُبعث الاختيار");
        // تعادل الطابع: حسم حتمي متماثل بالاتجاهين
        Map<String, CategoryIconLogic.Style> a =
                CategoryIconLogic.withStyle(
                        new LinkedHashMap<>(),
                        cat,
                        "عمل",
                        new CategoryIconLogic.Style("work", "", 0),
                        100);
        Map<String, CategoryIconLogic.Style> b =
                CategoryIconLogic.withStyle(
                        new LinkedHashMap<>(),
                        cat,
                        "عمل",
                        new CategoryIconLogic.Style("star", "", 0),
                        100);
        eq(
                CategoryIconLogic.mergeStyles(a, b),
                CategoryIconLogic.mergeStyles(b, a),
                "تعادل يتقارب بالاتجاهين");

        // إعادة تسمية تنقل النمط وتشهد على القديم
        Map<String, CategoryIconLogic.Style> renamed =
                CategoryIconLogic.renameStyle(local, cat, "عمل", "شغل الشركة", 300);
        eq(
                CategoryIconLogic.lookup(renamed, cat, "شغل الشركة").icon,
                "work",
                "نمط منقول للاسم الجديد");
        check(CategoryIconLogic.lookup(renamed, cat, "عمل").isAuto(), "الاسم القديم شاهد");
        eq(
                CategoryIconLogic.renameStyle(local, cat, "عمل", "العمل", 300).size(),
                local.size(),
                "إعادة تسمية لنفس الهوية لا شيء");

        // سقف: شواهد أقدم تُسقط قبل أنماط حقيقية
        Map<String, CategoryIconLogic.Style> many = new LinkedHashMap<>();
        for (int i = 0; i < CategoryIconLogic.MAX_STYLES + 5; i++) {
            many =
                    CategoryIconLogic.withStyle(
                            many, cat, "تصنيف" + i, new CategoryIconLogic.Style("star", "", 0), i);
        }
        check(many.size() == CategoryIconLogic.MAX_STYLES, "سقف الحجم مطبق");
    }

    private static void testBadgeForTask() {
        Task task = new Task();
        task.category = "دراسة";
        task.project = "";
        eq(CategoryIconLogic.badgeName(task), "دراسة", "شارة تصنيف عند غياب مشروع");
        check(
                CategoryIconLogic.badgeKind(task) == CategoryIconLogic.KIND_CATEGORY,
                "نوع شارة تصنيف");
        task.project = "إطلاق الموقع";
        eq(
                CategoryIconLogic.badgeName(task),
                "إطلاق الموقع",
                "مشروع يقدَّم على تصنيف كالبطاقة اليوم");
        eq(CategoryIconLogic.resolveForTask(task, null).iconKey, "code", "مشروع موقع يستنتج برمجة");
        Task empty = new Task();
        empty.category = "";
        empty.project = "  ";
        eq(CategoryIconLogic.badgeName(empty), "", "بلا مشروع ولا تصنيف لا شارة");
        eq(CategoryIconLogic.badgeName(null), "", "مهمة null آمنة");
    }

    private static void testViewSource() throws Exception {
        String view = source("app/src/io/github/asaso/mahami/" + "CategoryIconView.java");
        check(!view.contains("📁") && !view.contains("🏷"), "لا emoji في رسم الأيقونة");
        check(view.contains("strokeWidthPx"), "سماكة خط موحدة واحدة لكل الأيقونات");
        check(
                view.contains("Paint.Cap.ROUND") && view.contains("Paint.Join.ROUND"),
                "نهايات ووصلات مستديرة موحدة");
        for (String key : CategoryIconLogic.ICON_KEYS) {
            if ("general".equals(key)) continue;
            check(
                    view.contains("ICON_" + key.toUpperCase().replace("EDUCATION", "EDUCATION")),
                    "رسم موجود: " + key);
        }
        String logic = source("app/src/io/github/asaso/mahami/" + "CategoryIconLogic.java");
        check(!logic.contains("import android"), "المنطق نقي بلا أندرويد");
        String picker = source("app/src/io/github/asaso/mahami/" + "CategoryIconPicker.java");
        check(picker.contains("dp(context, 44)"), "هدف لمس خلايا المنتقي 44dp");
    }
}
