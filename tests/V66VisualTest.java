import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM للمسار البصري 6.6-beta: خلفيات إجرائية، ثيمات وتباينها، تعتيم، طرق عرض الشاشات
 * الأربع، تجميع وجدول زمني، التزام الإحصائيات، واكتمال ترجمات النصوص البصرية باللغات الست. حفظ
 * التفضيلات نفسه في UiPrefs (Android) ويعتمد على حدود BackgroundLogic النقية المختبرة هنا.
 */
public class V66VisualTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static Task task(String title, int priority, String project, String due, boolean done) {
        Task t = new Task();
        t.title = title;
        t.priority = priority;
        t.project = project;
        t.dueDate = due;
        t.done = done;
        return t;
    }

    public static void main(String[] args) {
        // ---------- الخلفيات ----------
        check(BackgroundLogic.BG_COUNT == 19, "تسع خلفيات مع المخصصة وبدون");
        check(BackgroundLogic.BG_NAMES_AR.length == BackgroundLogic.BG_COUNT, "اسم لكل خلفية");
        check(
                BackgroundLogic.clampBackground(-5) == BackgroundLogic.BG_NONE,
                "خلفية سالبة تعود لبدون");
        check(
                BackgroundLogic.clampBackground(99) == BackgroundLogic.BG_STARRY_PINES,
                "خلفية زائدة تُقيّد");
        check(
                BackgroundLogic.effectiveBackground(BackgroundLogic.BG_CUSTOM, false)
                        == BackgroundLogic.BG_NONE,
                "مخصصة بلا ملف تعود لبدون خلفية");
        check(
                BackgroundLogic.effectiveBackground(BackgroundLogic.BG_CUSTOM, true)
                        == BackgroundLogic.BG_CUSTOM,
                "مخصصة بملف تبقى");
        check(BackgroundLogic.isCustomSizeAllowed(BackgroundLogic.MAX_CUSTOM_BYTES), "8MB مسموح");
        check(
                !BackgroundLogic.isCustomSizeAllowed(BackgroundLogic.MAX_CUSTOM_BYTES + 1),
                "فوق 8MB مرفوض");
        check(!BackgroundLogic.isCustomSizeAllowed(0), "صفر مرفوض");
        check(BackgroundLogic.customSampleSize(800, 600) == 1, "صورة صغيرة بلا تصغير");
        check(BackgroundLogic.customSampleSize(8000, 6000) >= 4, "صورة ضخمة تُصغّر بقوة 2");
        check(
                8000 / BackgroundLogic.customSampleSize(8000, 6000)
                        <= BackgroundLogic.CUSTOM_MAX_DIM * 3 / 2,
                "البُعد بعد التصغير ضمن حد معقول");
        check(BackgroundLogic.customSampleSize(0, -1) == 1, "أبعاد فاسدة تعيد 1");

        // قوة الخلفية لكل شاشة
        int mask = BackgroundLogic.defaultScreenMask();
        check(
                BackgroundLogic.screenEnabled(mask, BackgroundLogic.SCREEN_FOCUS),
                "تركيز مفعّل افتراضياً");
        check(
                !BackgroundLogic.screenEnabled(mask, BackgroundLogic.SCREEN_ASSISTANT),
                "مساعد غير مفعّل افتراضياً");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_FOCUS,
                                BackgroundLogic.BG_AURORA,
                                mask,
                                false)
                        == BackgroundLogic.STRENGTH_FULL,
                "تركيز خلفية كاملة");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_TASKS, BackgroundLogic.BG_RAIN, mask, false)
                        == BackgroundLogic.STRENGTH_LIGHT,
                "مهامي طبقة خفيفة");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_ORGANIZE,
                                BackgroundLogic.BG_FOREST,
                                mask,
                                false)
                        == BackgroundLogic.STRENGTH_LIGHT,
                "تنظيم طبقة خفيفة");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_STATS, BackgroundLogic.BG_WAVES, mask, false)
                        == BackgroundLogic.STRENGTH_LIGHT,
                "إحصائيات طبقة خفيفة");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_ASSISTANT,
                                BackgroundLogic.BG_RAIN,
                                mask,
                                false)
                        == BackgroundLogic.STRENGTH_NONE,
                "مساعد بلا خلفية افتراضياً");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_OTHER, BackgroundLogic.BG_RAIN, mask, false)
                        == BackgroundLogic.STRENGTH_NONE,
                "بقية الشاشات بلا خلفية");
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_FOCUS, BackgroundLogic.BG_NONE, mask, false)
                        == BackgroundLogic.STRENGTH_NONE,
                "بدون خلفية تعني لا شيء");
        int maskOff = BackgroundLogic.withScreenEnabled(mask, BackgroundLogic.SCREEN_TASKS, false);
        check(
                BackgroundLogic.strengthFor(
                                BackgroundLogic.SCREEN_TASKS,
                                BackgroundLogic.BG_RAIN,
                                maskOff,
                                false)
                        == BackgroundLogic.STRENGTH_NONE,
                "إيقاف شاشة يخفي خلفيتها");
        check(
                BackgroundLogic.screenForActivity("FocusActivity") == BackgroundLogic.SCREEN_FOCUS,
                "اسم نشاط التركيز");
        check(
                BackgroundLogic.screenForActivity("MainActivity") == BackgroundLogic.SCREEN_TASKS,
                "اسم نشاط مهامي");
        check(
                BackgroundLogic.screenForActivity("SettingsActivity")
                        == BackgroundLogic.SCREEN_OTHER,
                "إعدادات شاشة أخرى");
        check(
                BackgroundLogic.screenForActivity(null) == BackgroundLogic.SCREEN_OTHER,
                "null شاشة أخرى");

        // ---------- التعتيم ----------
        check(BackgroundLogic.clampScrimPct(-10) == 0, "تعتيم لا سالب");
        check(BackgroundLogic.clampScrimPct(500) == BackgroundLogic.SCRIM_MAX_PCT, "تعتيم بسقف 90");
        int fullAlpha =
                BackgroundLogic.scrimAlpha(
                        BackgroundLogic.SCRIM_DEFAULT_PCT, BackgroundLogic.STRENGTH_FULL);
        int lightAlpha =
                BackgroundLogic.scrimAlpha(
                        BackgroundLogic.SCRIM_DEFAULT_PCT, BackgroundLogic.STRENGTH_LIGHT);
        check(fullAlpha > 60 && fullAlpha < 160, "تعتيم كامل افتراضي معقول: " + fullAlpha);
        check(lightAlpha > fullAlpha, "الطبقة الخفيفة تُعتَّم أكثر");
        check(lightAlpha <= 235, "تعتيم خفيف لا يخفي المشهد كلياً");
        check(
                BackgroundLogic.scrimAlpha(90, BackgroundLogic.STRENGTH_LIGHT) <= 235,
                "سقف تعتيم الخفيفة 92٪");
        check(BackgroundLogic.scrimAlpha(0, BackgroundLogic.STRENGTH_FULL) == 0, "تعتيم صفر شفاف");
        check(
                BackgroundLogic.minScrimPct(BackgroundLogic.BG_GEO_LIGHT, true) == 65,
                "هندسي فاتح في ليلي له حد تعتيم");
        check(
                BackgroundLogic.minScrimPct(BackgroundLogic.BG_GEO_LIGHT, false) == 0,
                "هندسي فاتح في نهاري بلا حد");
        check(
                BackgroundLogic.scrimAlpha(
                                0, BackgroundLogic.STRENGTH_FULL, BackgroundLogic.BG_AURORA, false)
                        > BackgroundLogic.scrimAlpha(0, BackgroundLogic.STRENGTH_FULL),
                "شفق في نهاري لا يبتلع الخط");
        check(
                BackgroundLogic.withAlpha(0xFF112233, 128) == 0x80112233,
                "استبدال الشفافية يحفظ اللون");

        // ---------- الثيمات والتباين ----------
        check(BackgroundLogic.THEME_NAMES_AR.length == BackgroundLogic.THEME_COUNT, "اسم لكل ثيم");
        check(BackgroundLogic.clampTheme(99) == BackgroundLogic.THEME_GRAPHITE, "ثيم يُقيّد");
        BackgroundLogic.Palette defDark =
                BackgroundLogic.palette(BackgroundLogic.THEME_DEFAULT, true);
        check(
                defDark.bg == 0xFF0A101D
                        && defDark.surface == 0xFF141E2E
                        && defDark.ink == 0xFFF4F7FC,
                "الثيم الافتراضي الليلي داكن عميق 6.7");
        BackgroundLogic.Palette defLight =
                BackgroundLogic.palette(BackgroundLogic.THEME_DEFAULT, false);
        check(
                defLight.bg == 0xFFF5F7FA
                        && defLight.surface == 0xFFFFFFFF
                        && defLight.ink == 0xFF101828,
                "الثيم الافتراضي النهاري نظيف 6.7");
        check(
                BackgroundLogic.palette(BackgroundLogic.THEME_OLED, true).bg == 0xFF000000,
                "OLED أسود حقيقي");
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            for (int mode = 0; mode < 2; mode++) {
                boolean dark = mode == 0;
                BackgroundLogic.Palette p = BackgroundLogic.palette(theme, dark);
                String label = BackgroundLogic.THEME_NAMES_AR[theme] + (dark ? " ليلي" : " نهاري");
                check(
                        BackgroundLogic.contrastRatio(p.ink, p.bg) >= 4.5,
                        "تباين الحبر/الخلفية "
                                + label
                                + ": "
                                + BackgroundLogic.contrastRatio(p.ink, p.bg));
                check(
                        BackgroundLogic.contrastRatio(p.ink, p.surface) >= 4.5,
                        "تباين الحبر/البطاقة " + label);
                check(
                        BackgroundLogic.contrastRatio(p.muted, p.bg) >= 4.5,
                        "تباين الباهت/الخلفية "
                                + label
                                + ": "
                                + BackgroundLogic.contrastRatio(p.muted, p.bg));
                check(
                        BackgroundLogic.contrastRatio(p.muted, p.surface) >= 4.5,
                        "تباين الباهت/البطاقة " + label);
            }
        }
        check(
                BackgroundLogic.contrastRatio(0xFF000000, 0xFFFFFFFF) > 20,
                "تباين أسود/أبيض قريب من 21");
        check(
                Math.abs(BackgroundLogic.contrastRatio(0xFF123456, 0xFF123456) - 1.0) < 0.001,
                "تباين اللون مع نفسه 1");

        // ---------- طرق عرض مهامي ----------
        check(
                BackgroundLogic.clampTasksView(99) == BackgroundLogic.TASKS_GROUP_PRIORITY,
                "عرض مهامي يُقيّد");
        check(
                BackgroundLogic.clampTasksView(-1) == BackgroundLogic.TASKS_COMPACT,
                "عرض مهامي سالب يُقيّد");
        check(BackgroundLogic.gridColumns(390, 1.0f) == 2, "شبكة عمودين على شاشة واسعة");
        check(BackgroundLogic.gridColumns(320, 1.0f) == 1, "شبكة عمود واحد على شاشة ضيقة");
        check(BackgroundLogic.gridColumns(390, 1.4f) == 1, "خط كبير يعيد الشبكة لعمود واحد");

        List<Task> tasks = new ArrayList<Task>();
        tasks.add(task("أ", 2, "مشروع١", "2026-12-20", false));
        tasks.add(task("ب", 0, "", "2026-12-18", false));
        tasks.add(task("ج", 2, "مشروع١", null, false));
        tasks.add(task("د", 1, "مشروع٢", "2026-12-19", true));
        Map<String, List<Task>> byProject = BackgroundLogic.groupTasks(tasks, true);
        check(byProject.size() == 3, "ثلاث مجموعات مشروع");
        check(byProject.get("مشروع١").size() == 2, "مهام المشروع الأول");
        List<String> projectKeys = new ArrayList<String>(byProject.keySet());
        check("".equals(projectKeys.get(projectKeys.size() - 1)), "بدون مشروع أخيراً");
        Map<String, List<Task>> byPriority = BackgroundLogic.groupTasks(tasks, false);
        check(
                new ArrayList<String>(byPriority.keySet()).get(0).equals("2"),
                "الأولوية العالية أولاً");
        check(
                byPriority.get("2").size() == 2
                        && byPriority.get("1").size() == 1
                        && byPriority.get("0").size() == 1,
                "أعداد الأولويات");
        check(BackgroundLogic.groupTasks(null, true).isEmpty(), "تجميع null فارغ");
        check(
                BackgroundLogic.groupTasks(new ArrayList<Task>(), false).isEmpty(),
                "تجميع فارغ بلا مجموعات وهمية");

        // ---------- طرق عرض تنظيم ----------
        check(BackgroundLogic.clampOrgView(9) == BackgroundLogic.ORG_UNIFIED, "عرض تنظيم يُقيّد");
        check(
                BackgroundLogic.clampOrgDensity(9) == DisplayLogic.DENSITY_COMFY,
                "كثافة تنظيم تُقيّد");
        String today = "2026-12-18";
        String tomorrow = "2026-12-19";
        String weekEnd = "2026-12-25";
        check(
                BackgroundLogic.timelineBucket("2026-12-17", false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_OVERDUE,
                "متأخرة");
        check(
                BackgroundLogic.timelineBucket("2026-12-17", true, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_TODAY,
                "مكتملة قديمة لا تُسمى متأخرة");
        check(
                BackgroundLogic.timelineBucket(today, false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_TODAY,
                "اليوم");
        check(
                BackgroundLogic.timelineBucket(tomorrow, false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_TOMORROW,
                "غداً");
        check(
                BackgroundLogic.timelineBucket("2026-12-24", false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_WEEK,
                "خلال أسبوع");
        check(
                BackgroundLogic.timelineBucket("2027-01-10", false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_LATER,
                "لاحقاً");
        check(
                BackgroundLogic.timelineBucket(null, false, today, tomorrow, weekEnd)
                        == BackgroundLogic.BUCKET_NONE,
                "بلا تاريخ");
        List<Task> sorted = BackgroundLogic.sortedForTimeline(tasks);
        check(sorted.size() == 4, "الجدول الزمني يشمل الكل");
        check("ب".equals(sorted.get(0).title), "الأقرب موعداً أولاً في القائمة الموحدة");
        check(
                sorted.get(sorted.size() - 1).done || sorted.get(sorted.size() - 1).dueDate == null,
                "المكتملة/بلا تاريخ أخيراً");

        // ---------- طرق عرض الإحصائيات ----------
        check(
                BackgroundLogic.clampStatsView(9) == BackgroundLogic.STATS_DETAILED,
                "عرض إحصائيات يُقيّد");
        int[] week = {60, 30, 90, 0, 60, 120, 45};
        check(BackgroundLogic.adherencePct(week, 60) == 57, "التزام أسبوعي 4 من 7");
        check(BackgroundLogic.adherencePct(week, 0) == 0, "هدف صفر بلا التزام وهمي");
        check(BackgroundLogic.adherencePct(null, 60) == 0, "لا بيانات بلا التزام");
        check(BackgroundLogic.averageMinutes(week) == 58, "متوسط يومي");
        check(BackgroundLogic.bestDayIndex(week) == 5, "أفضل يوم");
        check(BackgroundLogic.bestDayIndex(new int[] {0, 0}) == -1, "لا أفضل يوم بلا تركيز");
        check(
                BackgroundLogic.goalStreak(new int[] {60, 60, 10, 60, 60, 60}, 60) == 3,
                "سلسلة ثلاثة أيام");
        check(
                BackgroundLogic.goalStreak(new int[] {60, 60, 60, 10}, 60) == 3,
                "اليوم الجاري لا يكسر السلسلة");
        check(BackgroundLogic.goalStreak(new int[] {10, 10}, 60) == 0, "لا سلسلة بلا بلوغ");
        check(BackgroundLogic.barFraction(0, 100) == 0f, "عمود صفر");
        check(BackgroundLogic.barFraction(50, 100) == 0.5f, "عمود نصف");
        check(BackgroundLogic.barFraction(1, 1000) >= 0.04f, "عمود صغير يبقى مرئياً");
        check(BackgroundLogic.barFraction(200, 100) == 1f, "عمود لا يتجاوز الكامل");

        // ---------- طرق عرض المساعد ----------
        check(
                BackgroundLogic.clampChatView(9) == BackgroundLogic.CHAT_COMPACT,
                "عرض محادثة يُقيّد");
        check(BackgroundLogic.clampChatFontPct(10) == 85, "خط محادثة أدنى 85");
        check(BackgroundLogic.clampChatFontPct(999) == 130, "خط محادثة أقصى 130");
        check(BackgroundLogic.chatFontScale(115) == 1.15f, "مقياس خط المحادثة");

        // ---------- ترجمات النصوص البصرية باللغات الست ----------
        List<String> visualKeys = new ArrayList<String>();
        for (String name : BackgroundLogic.BG_NAMES_AR) visualKeys.add(name);
        for (String name : BackgroundLogic.THEME_NAMES_AR) {
            visualKeys.add(name);
        }
        for (String name : BackgroundLogic.TASKS_VIEW_NAMES_AR) {
            visualKeys.add(name);
        }
        for (String name : BackgroundLogic.ORG_VIEW_NAMES_AR) {
            visualKeys.add(name);
        }
        for (String name : BackgroundLogic.STATS_VIEW_NAMES_AR) {
            visualKeys.add(name);
        }
        for (String name : BackgroundLogic.CHAT_VIEW_NAMES_AR) {
            visualKeys.add(name);
        }
        for (String name : BackgroundLogic.BUCKET_NAMES_AR) {
            visualKeys.add(name);
        }
        String[] extraKeys = {
            "الخلفيات والثيمات",
            "الخلفية",
            "تعتيم الخلفية",
            "إظهار الخلفية على",
            "التركيز (كاملة)",
            "مهامي (خفيفة)",
            "تنظيم (خفيفة)",
            "الإحصائيات (خفيفة)",
            "المساعد (خفيفة)",
            "الثيم",
            "طرق العرض",
            "العرض",
            "طريقة عرض المهام",
            "طريقة عرض تنظيم",
            "طريقة عرض الإحصائيات",
            "طريقة عرض المحادثة",
            "كثافة البطاقات",
            "كثافة بطاقات تنظيم",
            "حجم خط المحادثة",
            "خط محادثة صغير",
            "خط محادثة افتراضي",
            "خط محادثة كبير",
            "خط محادثة أكبر",
            "أنت",
            "خطوات",
            "فيروزي",
            "بنفسجي",
            "برتقالي",
            "وردي",
            "أزرق",
            "أخضر",
            "ذهبي",
            "أحمر",
            "اختيار صورة من الجهاز",
            "استبدال الصورة المخصصة",
            "حذف الصورة المخصصة",
            "الصورة أكبر من 8MB — اختر صورة أصغر",
            "رسم التركيز الأسبوعي",
            "رسم التركيز الشهري",
            "الالتزام بالهدف",
            "متوسط التركيز اليومي",
            "سلسلة أيام بلوغ الهدف",
            "أفضل يوم تركيز"
        };
        for (String key : extraKeys) visualKeys.add(key);
        for (String key : visualKeys) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                check(
                        I18n.hasTranslation(I18n.LANGUAGES[i], key),
                        "ترجمة " + I18n.LANGUAGES[i] + " للمفتاح البصري: " + key);
            }
        }

        System.out.println("V66VisualTest: " + passed + " اختباراً ناجحاً");
    }
}
