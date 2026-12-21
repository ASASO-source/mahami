import io.github.asaso.mahami.DrawerLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SwipeNavLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM للقائمة الجانبية وتخفيف شاشة «مهامي» (0.6.27): عناصر الدرج ووجهاتها القائمة
 * وعدّاداتها، نقل أزرار الترويسة الخمسة وسطر الحالة والشارة دون فقدان وظيفة، صندوق الوارد المشتق،
 * هندسة سحب الحافة وتمييزه عن سحب الأقسام، تبويبات «تنظيم» وextras، ترجمة النصوص الجديدة بست لغات،
 * وربط المصدر فعلياً (درج/بحث قابل للطي/صف رقائق/رجوع/قفل). الشكل واللمس على الجهاز فقط.
 */
public class V0627DrawerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(float actual, float expected, String name) {
        check(
                Math.abs(actual - expected) < 0.001f,
                name + " (فعلي=" + actual + " متوقع=" + expected + ")");
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ").replace("\" + \" ", " ").replace("\" + \"", "").replace("( ", "(").replace(" )", ")");
    }

    public static void main(String[] args) throws Exception {
        testItemsAndDestinations();
        testHeaderMovedWithoutLoss();
        testInboxAndCounts();
        testEdgeGestureGeometry();
        testOrganizeTabs();
        testTranslations();
        testSourceWiring();
        System.out.println("V0627DrawerTest: " + passed + " فحصاً ناجحاً");
    }

    /** العناصر العشرة بترتيبها ووجهات قائمة لا مخترعة. */
    private static void testItemsAndDestinations() {
        String[] expectedItems = {
            "today",
            "inbox",
            "projects",
            "calendar",
            "filters",
            "trash",
            "sync",
            "settings",
            "theme",
            "language"
        };
        String[] expectedDestinations = {
            "main:filter_today", "main:inbox_unorganized",
            "organize:kanban_by_project", "calendar",
            "organize:filters", "organize:trash",
            "sync:status_manual_and_screen", "settings",
            "theme_toggle", "language_picker"
        };
        check(DrawerLogic.ITEMS.length == expectedItems.length, "عدد عناصر الدرج");
        check(DrawerLogic.LABEL_KEYS.length == expectedItems.length, "تسمية لكل عنصر");
        check(DrawerLogic.GLYPHS.length == expectedItems.length, "رمز لكل عنصر");
        check(DrawerLogic.DESTINATIONS.length == expectedItems.length, "وجهة لكل عنصر");
        for (int i = 0; i < expectedItems.length; i++) {
            check(expectedItems[i].equals(DrawerLogic.ITEMS[i]), "ترتيب عنصر " + i);
            check(
                    expectedDestinations[i].equals(DrawerLogic.destination(expectedItems[i])),
                    "وجهة " + expectedItems[i]);
            check(
                    DrawerLogic.labelKey(expectedItems[i]) != null
                            && !DrawerLogic.labelKey(expectedItems[i]).isEmpty(),
                    "مفتاح تسمية " + expectedItems[i]);
        }
        check(DrawerLogic.destination("nope") == null, "عنصر مجهول بلا وجهة");
        check(DrawerLogic.labelKey(null) == null, "عنصر فارغ بلا تسمية");
        check(!DrawerLogic.isItem("organize"), "تنظيم ليست عنصراً مستقلاً (تبويباتها عناصر)");
    }

    /** كل ما أُزيل من الترويسة انتقل لوظيفة قائمة في الدرج. */
    private static void testHeaderMovedWithoutLoss() {
        String[] removed = {
            "organize_button",
            "calendar_button",
            "sync_button",
            "settings_button",
            "theme_button",
            "status_line",
            "beta_badge"
        };
        check(DrawerLogic.HEADER_REMOVED.length == removed.length, "جرد المزال من الترويسة كامل");
        check(DrawerLogic.HEADER_MOVED_TO.length == removed.length, "وجهة نقل لكل مزال");
        for (String control : removed) {
            String moved = DrawerLogic.movedTo(control);
            check(moved != null && !moved.isEmpty(), "نقل " + control);
            check(
                    DrawerLogic.isItem(moved) || "drawer_header".equals(moved),
                    "وجهة نقل قائمة ل" + control + ": " + moved);
        }
        check(
                DrawerLogic.ITEM_PROJECTS.equals(DrawerLogic.movedTo("organize_button")),
                "تنظيم تفتحها المشاريع على تبويبها");
        check(
                DrawerLogic.ITEM_THEME.equals(DrawerLogic.movedTo("theme_button")),
                "تبديل ليلي/نهاري باقٍ في الدرج");
        check(
                DrawerLogic.ITEM_SYNC.equals(DrawerLogic.movedTo("status_line")),
                "سطر الحالة صار حالة مزامنة الدرج");
        check(DrawerLogic.movedTo("unknown") == null, "مزال مجهول بلا نقل");
    }

    /** صندوق الوارد المشتق وعدّاد كل عنصر يناسبه. */
    private static void testInboxAndCounts() {
        check(DrawerLogic.isInboxTask(false, false, "", null), "وارد: مفتوحة بلا مشروع وبلا موعد");
        check(DrawerLogic.isInboxTask(false, false, null, ""), "وارد: فارغات تعني بلا تنظيم");
        check(!DrawerLogic.isInboxTask(true, false, "", null), "مكتملة ليست وارداً");
        check(!DrawerLogic.isInboxTask(false, true, "", null), "محذوفة ليست وارداً");
        check(!DrawerLogic.isInboxTask(false, false, "شغل", null), "بمشروع ليست وارداً");
        check(!DrawerLogic.isInboxTask(false, false, "", "2026-12-20"), "بموعد ليست وارداً");

        DrawerLogic.Counts counts = new DrawerLogic.Counts();
        counts.today = 3;
        counts.inbox = 5;
        counts.projects = 7;
        counts.calendar = 11;
        counts.filters = 4;
        counts.trash = 2;
        check(DrawerLogic.countFor(DrawerLogic.ITEM_TODAY, counts) == 3, "عدّاد اليوم");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_INBOX, counts) == 5, "عدّاد الوارد");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_PROJECTS, counts) == 7, "عدّاد المشاريع");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_CALENDAR, counts) == 11, "عدّاد التقويم");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_FILTERS, counts) == 4, "عدّاد الفلاتر");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_TRASH, counts) == 2, "عدّاد المهملات");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_SYNC, counts) == -1, "المزامنة بلا عدّاد مهام");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_SETTINGS, counts) == -1, "الإعدادات بلا عدّاد");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_THEME, counts) == -1, "الثيم بلا عدّاد");
        counts.today = -4;
        check(DrawerLogic.countFor(DrawerLogic.ITEM_TODAY, counts) == 0, "عدّاد سالب يُحصر لصفر");
        check(DrawerLogic.countFor(DrawerLogic.ITEM_TODAY, null) == -1, "بلا عدّادات لا عدّاد");

        check(DrawerLogic.isSelected(DrawerLogic.ITEM_TODAY, true, false), "اليوم محدد بفلتره");
        check(
                !DrawerLogic.isSelected(DrawerLogic.ITEM_TODAY, true, true),
                "الوارد يسبق اليوم عند الاجتماع");
        check(DrawerLogic.isSelected(DrawerLogic.ITEM_INBOX, false, true), "الوارد محدد بعرضه");
        check(
                !DrawerLogic.isSelected(DrawerLogic.ITEM_PROJECTS, true, true),
                "وجهة خارجية لا حالة عرض");
    }

    /** حافة ضيقة والتقاط أسبق من سحب الأقسام واستقرار. */
    private static void testEdgeGestureGeometry() {
        // الحافة جهة البداية: يمين RTL ويسار LTR
        check(DrawerLogic.startsAtEdge(355f, 360f, true), "RTL حافة يمين");
        check(!DrawerLogic.startsAtEdge(5f, 360f, true), "RTL يسار ليست حافة درج");
        check(DrawerLogic.startsAtEdge(5f, 360f, false), "LTR حافة يسار");
        check(!DrawerLogic.startsAtEdge(355f, 360f, false), "LTR يمين ليست حافة درج");
        check(!DrawerLogic.startsAtEdge(180f, 360f, true), "وسط الشاشة ليس حافة");
        check(DrawerLogic.EDGE_WIDTH_DP <= 24f, "حافة ضيقة لا تبتلع سحب البطاقات");
        // الالتقاط قبل عتبة سحب الأقسام عند الحافة وحدها
        check(
                DrawerLogic.ENGAGE_DISTANCE_DP < SwipeNavLogic.ENGAGE_DISTANCE_DP,
                "التقاط الدرج أسبق من سحب الأقسام");
        check(
                DrawerLogic.openSign(true) == -1 && DrawerLogic.openSign(false) == 1,
                "اتجاه الفتح نحو الداخل");
        // من «مهامي» أول الأقسام اتجاه فتح الدرج هو اتجاه
        // «لا قسم سابق» فلا تنقّل يُسرق
        check(
                SwipeNavLogic.targetFor("tasks", DrawerLogic.openSign(true) * 80f, true) == null,
                "RTL فتح الدرج لا يسرق قسماً سابقاً");
        check(
                SwipeNavLogic.targetFor("tasks", DrawerLogic.openSign(false) * 80f, false) == null,
                "LTR فتح الدرج لا يسرق قسماً سابقاً");
        check(DrawerLogic.shouldEngageOpen(-12f, 4f, true), "RTL سحب فتح غالب");
        check(!DrawerLogic.shouldEngageOpen(12f, 4f, true), "RTL سحب عكسي لا يفتح");
        check(DrawerLogic.shouldEngageOpen(12f, 4f, false), "LTR سحب فتح غالب");
        check(!DrawerLogic.shouldEngageOpen(-12f, 12f, true), "قطري متردد لا يلتقط");
        check(DrawerLogic.shouldEngageClose(12f, 4f, true), "RTL سحب إغلاق عكس الفتح");
        check(DrawerLogic.shouldEngageClose(-12f, 4f, false), "LTR سحب إغلاق عكس الفتح");
        check(DrawerLogic.verticalDominant(4f, 24f), "عمودي غالب يلغي التتبع");
        check(!DrawerLogic.verticalDominant(24f, 4f), "أفقي غالب لا يلغي");

        checkEq(
                DrawerLogic.fractionForDrag(0f, -150f, 300f, true),
                0.5f,
                "كسر سحب RTL يتبع الإصبع");
        checkEq(
                DrawerLogic.fractionForDrag(0f, 150f, 300f, false),
                0.5f,
                "كسر سحب LTR يتبع الإصبع");
        checkEq(DrawerLogic.fractionForDrag(1f, 90f, 300f, true), 0.7f, "سحب إغلاق من مفتوح");
        checkEq(
                DrawerLogic.fractionForDrag(0f, -900f, 300f, true),
                1f,
                "كسر محصور عند الفتح الكامل");
        checkEq(DrawerLogic.fractionForDrag(0.5f, 900f, 300f, true), 0f, "كسر محصور عند الإغلاق");
        check(DrawerLogic.settleOpen(0.5f, 0f), "نصف فتح يستقر مفتوحاً");
        check(!DrawerLogic.settleOpen(0.49f, 0f), "أقل من نصف يغلق بلا قذف");
        check(DrawerLogic.settleOpen(0.2f, 600f), "قذف فتح سريع يستقر مفتوحاً");
        check(!DrawerLogic.settleOpen(0.9f, -600f), "قذف إغلاق يردّ مهما كان الكسر");
        checkEq(DrawerLogic.translationDp(0f, 300f, true), 300f, "RTL مغلق خارج اليمين");
        checkEq(DrawerLogic.translationDp(0f, 300f, false), -300f, "LTR مغلق خارج اليسار");
        checkEq(DrawerLogic.translationDp(1f, 300f, true), 0f, "مفتوح بلا إزاحة");
        checkEq(DrawerLogic.scrimAlpha(1f), DrawerLogic.SCRIM_MAX_ALPHA, "تعتيم كامل");
        checkEq(DrawerLogic.scrimAlpha(0f), 0f, "بلا تعتيم مغلقاً");
        check(DrawerLogic.isOverPanel(340f, 360f, 300f, true), "RTL فوق اللوحة يميناً");
        check(!DrawerLogic.isOverPanel(30f, 360f, 300f, true), "RTL خلفية يساراً للضغط المغلق");
        check(DrawerLogic.isOverPanel(30f, 360f, 300f, false), "LTR فوق اللوحة يساراً");

        check(
                DrawerLogic.panelWidthDp(360) >= 240 && DrawerLogic.panelWidthDp(360) <= 320,
                "عرض لوحة هاتف معقول");
        check(360 - DrawerLogic.panelWidthDp(360) >= 56, "خلفية ظاهرة للضغط خارجها");
        check(DrawerLogic.panelWidthDp(800) == 320, "سقف عرض اللوحة أفقياً");
        check(280 - DrawerLogic.panelWidthDp(280) >= 56, "أضيق شاشة تبقي خلفية ظاهرة");
    }

    /** تبويبات تنظيم من مصدر واحد وحصر extras. */
    private static void testOrganizeTabs() {
        check(
                DrawerLogic.organizeTabFor(DrawerLogic.ITEM_PROJECTS)
                        == DrawerLogic.ORGANIZE_TAB_KANBAN,
                "المشاريع كانبان");
        check(
                DrawerLogic.organizeTabFor(DrawerLogic.ITEM_FILTERS)
                        == DrawerLogic.ORGANIZE_TAB_FILTERS,
                "الفلاتر تبويبها");
        check(
                DrawerLogic.organizeTabFor(DrawerLogic.ITEM_TRASH)
                        == DrawerLogic.ORGANIZE_TAB_TRASH,
                "المهملات تبويبها");
        check(DrawerLogic.organizeTabFor(DrawerLogic.ITEM_TODAY) == -1, "اليوم ليست تنظيم");
        check(
                DrawerLogic.clampOrganizeTab(99, DrawerLogic.ORGANIZE_TAB_KANBAN)
                        == DrawerLogic.ORGANIZE_TAB_KANBAN,
                "تبويب وارد كبير يُحصر للاحتياطي");
        check(
                DrawerLogic.clampOrganizeTab(-2, DrawerLogic.ORGANIZE_TAB_TRASH)
                        == DrawerLogic.ORGANIZE_TAB_TRASH,
                "تبويب وارد سالب يُحصر للاحتياطي");
        check(
                DrawerLogic.clampOrganizeTab(DrawerLogic.ORGANIZE_TAB_EISENHOWER, 0)
                        == DrawerLogic.ORGANIZE_TAB_EISENHOWER,
                "تبويب صالح يمر كما هو");
    }

    /** كل نص جديد مترجم للغات الخمس غير العربية. */
    private static void testTranslations() {
        String[] keys = {
            "فتح القائمة",
            "إغلاق القائمة",
            "صندوق الوارد",
            "سلة المهملات",
            "صندوق الوارد فارغ.\nكل مهامك منظمة بمشروع أو موعد.",
            "إظهار حالة المزامنة في القائمة الجانبية",
            "جديد 0.6.27: قائمة جانبية وشاشة مهامي أخف"
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " ل" + key);
                check(!key.equals(I18n.translate(lang, key)), "ترجمة فعلية " + lang + " ل" + key);
            }
        }
        for (String item : DrawerLogic.ITEMS) {
            String key = DrawerLogic.labelKey(item);
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة تسمية " + item + " " + lang);
            }
        }
    }

    /** ربط المصدر فعلياً: درج وبحث ورقائق ورجوع وقفل. */
    private static void testSourceWiring() throws Exception {
        String main = source("app/src/io/github/asaso/mahami/MainActivity.java");
        String drawer = source("app/src/io/github/asaso/mahami/DrawerUi.java");
        String search = source("app/src/io/github/asaso/mahami/TopSearchUi.java");
        String[] wiring = {
            "new DrawerUi",
            "drawerUi.attach",
            "drawerUi.menuButton",
            "new TopSearchUi",
            "topSearchUi.searchButton",
            "onBackPressed()",
            "DrawerLogic.isInboxTask",
            "buildBottomNav(\"tasks\")"
        };
        for (String w : wiring) {
            check(main.contains(w), "ربط مهامي: " + w);
        }
        String[] drawerWiring = {
            "DrawerLogic.canCaptureEdge",
            "DrawerLogic.shouldEngageOpen",
            "DrawerLogic.shouldEngageClose",
            "MotionEvent.ACTION_CANCEL",
            "isLockRequiredNow()) close(false)",
            "db.drawerCounts(today)",
            "SyncManager.syncManualAsync",
            "EXTRA_ORGANIZE_BY_PROJECT",
            "activity.betaBadge()",
            "countersView",
            "syncStatusView"
        };
        for (String w : drawerWiring) {
            check(drawer.contains(w), "ربط درج موحد: " + w);
        }
        check(search.contains("SpeechInputLogic.TARGET_SEARCH"), "ميكروفون بحث علوي");
        check(
                main.contains("SpeechInputLogic.TARGET_TASK") || main.contains("quickAdd"),
                "ميكروفون إضافة سريعة باقٍ");
        check(!main.contains("iconsRow"), "صف الأزرار الخمسة أُزيل");
        check(!main.contains("statusView"), "سطر حالة الترويسة أُزيل");
        check(!main.contains("headerNeedsTwoRows"), "لا صف ترويسة ثانٍ");
        int filterChips = main.indexOf("FILTER_LABELS[i]");
        int sortChip = main.indexOf("sortChip = MainSections.chip");
        check(filterChips >= 0 && sortChip > filterChips, "فرز بعد رقائق الفلترة في الصف نفسه");
        check(main.contains("drawerUi.isSwipeNavBlocked()"), "لا سحب أقسام والدرج مفتوح");

        String organize = source("app/src/io/github/asaso/mahami/OrganizeActivity.java");
        check(organize.contains("DrawerLogic.EXTRA_ORGANIZE_TAB"), "تنظيم يقرأ تبويب الدرج");
        check(organize.contains("DrawerLogic.EXTRA_ORGANIZE_BY_PROJECT"), "تنظيم يقرأ وضع المشروع");
        check(organize.contains("DrawerLogic.ORGANIZE_TAB_KANBAN"), "ثوابت تبويبات من مصدر واحد");

        String db = source("app/src/io/github/asaso/mahami/TaskDb.java");
        check(db.contains("drawerCounts(String today)"), "استعلام عدّادات الدرج");
        check(db.contains("(project IS NULL OR project='')"), "شرط وارد بلا مشروع في الاستعلام");
        check(db.contains("(due_date IS NULL OR due_date='')"), "شرط وارد بلا موعد في الاستعلام");
        check(db.contains("deleted=1"), "عدّاد مهملات المحذوفة ناعماً");

        String help = source("app/src/io/github/asaso/mahami/HelpActivity.java");
        check(help.contains("جديد 0.6.27: قائمة جانبية وشاشة مهامي أخف"), "قسم مساعدة 0.6.27");
        String readme = source("README.md");
        check(readme.contains("## جديد 0.6.27:"), "قسم README 0.6.27");
        check(readme.contains("إيماءة رجوع"), "حد حافة الدرج موثق في README");
    }
}
