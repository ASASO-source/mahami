import io.github.asaso.mahami.CategoryIconLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** تكامل 0.6.28: وصل الشاشات الأربع، بطاقات/أيقونات، مزامنة أنماط قديم/جديد. */
public class V0628IntegrationTest {
    private static int passed;

    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }

    private static String src(String name) throws Exception {
        return new String(
                Files.readAllBytes(new File("app/src/io/github/asaso/mahami/" + name).toPath()),
                StandardCharsets.UTF_8);
    }

    private static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        String[] pages = {
            "MainActivity.java",
            "FocusActivity.java",
            "AssistantActivity.java",
            "StatsActivity.java"
        };
        for (String page : pages) {
            String s = src(page);
            check(s.contains("new DrawerUi"), page + " درج");
            check(s.contains("drawerUi.attach"), page + " إرفاق درج");
            check(s.contains("menuButton"), page + " زر قائمة");
            // بحث مهامي فقط (0.6.29): درج الأربع باقٍ
            if ("MainActivity.java".equals(page)) {
                check(count(s, "new TopSearchUi(") == 1, page + " بحث واحد فقط");
                check(s.contains("searchButton"), page + " زر بحث");
            } else {
                check(!s.contains("TopSearch"), page + " بلا بحث");
            }
        }
        String main = src("MainActivity.java");
        check(main.contains("CardStyleUi.cardBackground"), "بطاقة خفيفة");
        check(main.contains("CardStyleUi.applyCardPadding"), "حشوة بطاقة");
        check(main.contains("CardStyleUi.applyGridCardPadding"), "حشوة شبكة");
        check(main.contains("CardStyleUi.cardGapLp"), "فواصل بطاقات");
        check(main.contains("CardStyleUi.countBadge"), "عدّاد مجموعة ناعم");
        check(main.contains("taskSummaryRow"), "سطر ملخص واحد");
        check(main.contains("taskBadgeRow"), "شارة أيقونة بطاقة");
        check(main.contains("categoryChip"), "رقاقة تصنيف بأيقونة");
        check(main.contains("CategoryIconPicker.build"), "منتقي أيقونة");
        check(main.contains("saveIconChoiceIfDirty"), "حفظ مشروط dirty");
        check(!main.contains("📁"), "لا مجلد تعبيري في مهامي");
        String drawer = src("DrawerUi.java");
        check(drawer.contains("ICON_FOLDER"), "درج مشاريع خطي");
        check(drawer.contains("ICON_IDEA"), "درج فلاتر خطي");
        String organize = src("OrganizeActivity.java");
        check(organize.contains("organizeIcon"), "أيقونات تنظيم");
        check(!organize.contains("📁"), "لا مجلد تعبيري في تنظيم");
        String meta = src("MainSections.java");
        check(!meta.contains("appendMeta(sb, a.t(task.category)"), "تصنيف لا يتكرر في meta");

        // ترجمات جديدة بست لغات
        String[] keys = {
            "مجلد",
            "تعليم",
            "طب",
            "مالية",
            "برمجة",
            "تلقائي",
            "لون تلقائي",
            "أيقونة ولون",
            "أيقونة المشروع",
            "أيقونة التصنيف",
            "جديد 0.6.28: بحث علوي ودرج موحد وأيقونات تصنيف"
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(!key.equals(I18n.translate(lang, key)), "ترجمة " + lang + " " + key);
            }
        }
        for (String label : CategoryIconLogic.ICON_LABELS_AR) {
            for (String lang : langs) {
                check(
                        !label.equals(I18n.translate(lang, label))
                                || "عمل".equals(label) && "tr".equals(lang)
                                || ("عام".equals(label) || "سفر".equals(label))
                                        && "ur".equals(lang),
                        "ترجمة أيقونة " + lang + " " + label);
            }
        }
        for (String label : CategoryIconLogic.COLOR_LABELS_AR) {
            for (String lang : langs) {
                check(
                        !label.equals(I18n.translate(lang, label)),
                        "ترجمة لون " + lang + " " + label);
            }
        }

        // مزامنة: ملف قديم بلا حقل، وجديد بحقل، ودمج LWW
        Task task = new Task();
        task.uuid = "u1";
        task.title = "اختبار";
        task.category = "دراسة";
        task.createdAt = 1;
        task.updatedAt = 2;
        List<Task> tasks = new ArrayList<>();
        tasks.add(task);
        String oldJson = SyncJson.exportJson(tasks, null, 3, 0, null, null);
        check(!oldJson.contains("category_icon_styles"), "تصدير بلا أنماط لا يكتب حقلاً");
        SyncJson.SyncData oldData = SyncJson.parseSync(oldJson, 1000);
        check(oldData.categoryIconStyles.isEmpty(), "ملف قديم أنماط فارغة");
        Map<String, CategoryIconLogic.Style> styles =
                CategoryIconLogic.withStyle(
                        new LinkedHashMap<String, CategoryIconLogic.Style>(),
                        CategoryIconLogic.KIND_CATEGORY,
                        "دراسة",
                        new CategoryIconLogic.Style("education", "blue", 0),
                        100);
        String newJson = SyncJson.exportJson(tasks, null, 4, 0, null, styles);
        check(newJson.contains("category_icon_styles"), "تصدير جديد يكتب أنماطاً");
        SyncJson.SyncData newData = SyncJson.parseSync(newJson, 1000);
        check(newData.categoryIconStyles.size() == 1, "قراءة أنماط مزامنة");
        CategoryIconLogic.Resolved resolved =
                CategoryIconLogic.resolve(
                        CategoryIconLogic.KIND_CATEGORY, "دراسة", newData.categoryIconStyles);
        check("education".equals(resolved.iconKey), "أيقونة مزامنة");
        check("blue".equals(resolved.colorKey), "لون مزامنة");
        Map<String, CategoryIconLogic.Style> newer =
                CategoryIconLogic.withStyle(
                        styles,
                        CategoryIconLogic.KIND_CATEGORY,
                        "دراسة",
                        new CategoryIconLogic.Style("code", "violet", 0),
                        200);
        Map<String, CategoryIconLogic.Style> merged = CategoryIconLogic.mergeStyles(styles, newer);
        check(
                "code"
                        .equals(
                                CategoryIconLogic.resolve(
                                                CategoryIconLogic.KIND_CATEGORY, "دراسة", merged)
                                        .iconKey),
                "دمج LWW أحدث يفوز");
        String backup = src("BackupManager.java");
        check(backup.contains("category_icon_styles"), "نسخ احتياطي أنماط");
        check(backup.contains("mergeStyles"), "نسخ يدمج لا يستبدل");
        String manifest =
                new String(
                        Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                        StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\""), "code 47");
        check(manifest.contains("android:versionName=\"0.6.93\""), "version 0.6.38");
        System.out.println("V0628IntegrationTest: " + passed + " فحصاً ناجحاً");
    }
}
