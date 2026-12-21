import io.github.asaso.mahami.DrawerLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SwipeNavLogic;
import io.github.asaso.mahami.TopSearchLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لأساس الدرج الموحّد وبحث مهامي (0.6.28 أساساً، محدّثة 0.6.29): تقسيم رئيسي/سفلي
 * بفواصل وشارات ناعمة، تحكيم سحب الحافة مع سحب الأقسام، حالة بحث فتح/مسح/إغلاق/ميكروفون/ إرسال،
 * وربط مصدر DrawerUi/TopSearchUi فعلياً. وصل الـ Activities والشكل واللمس على الجهاز عند
 * المنسّق/المستخدم، لا هنا.
 */
public class V0628DrawerSearchFoundationTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testDrawerGroupingAndBadges();
        testEdgeArbitration();
        testTopSearchState();
        testTranslationsReused();
        testSourceWiring();
        System.out.println("V0628DrawerSearchFoundationTest: " + passed + " فحصاً ناجحاً");
    }

    /** رئيسي علوي وقسم سفلي إعدادات/مزامنة/ثيم/لغة بفواصل. */
    private static void testDrawerGroupingAndBadges() {
        String[] primary = {"today", "inbox", "projects", "calendar", "filters", "trash"};
        String[] footer = {"settings", "sync", "theme", "language"};
        check(DrawerLogic.PRIMARY_ITEMS.length == primary.length, "عدد الوجهات الرئيسية");
        check(DrawerLogic.FOOTER_ITEMS.length == footer.length, "عدد عناصر القسم السفلي");
        for (int i = 0; i < primary.length; i++) {
            check(primary[i].equals(DrawerLogic.PRIMARY_ITEMS[i]), "ترتيب رئيسي " + i);
            check(DrawerLogic.isPrimaryItem(primary[i]), "رئيسي " + primary[i]);
            check(!DrawerLogic.isFooterItem(primary[i]), "ليس سفلياً " + primary[i]);
            check(!DrawerLogic.dividerBefore(primary[i]), "لا فاصل بين الرئيسي " + primary[i]);
        }
        for (int i = 0; i < footer.length; i++) {
            check(
                    footer[i].equals(DrawerLogic.FOOTER_ITEMS[i]),
                    "ترتيب سفلي إعدادات/مزامنة/ثيم/لغة " + i);
            check(DrawerLogic.isFooterItem(footer[i]), "سفلي " + footer[i]);
            check(DrawerLogic.dividerBefore(footer[i]), "فاصل قبل سفلي " + footer[i]);
        }
        // التقسيم يغطي الجرد الكنسي كله بلا تكرار/فقدان
        check(
                primary.length + footer.length == DrawerLogic.ITEMS.length,
                "تقسيم يغطي عناصر الدرج كلها");
        for (String item : DrawerLogic.ITEMS) {
            check(
                    DrawerLogic.isPrimaryItem(item) != DrawerLogic.isFooterItem(item),
                    "عنصر في قسم واحد فقط " + item);
            check(DrawerLogic.destination(item) != null, "وجهة قائمة " + item);
        }
        // شارات ناعمة: صفر خافت ثابت الموضع وسقف 99+
        check("0".equals(DrawerLogic.badgeText(0)), "شارة صفر");
        check(DrawerLogic.badgeMuted(0), "صفر خافت");
        check("7".equals(DrawerLogic.badgeText(7)), "شارة عدد صغير");
        check(!DrawerLogic.badgeMuted(7), "عدد ظاهر غير خافت");
        check("99".equals(DrawerLogic.badgeText(99)), "شارة 99");
        check("99+".equals(DrawerLogic.badgeText(100)), "سقف شارة 99+");
        check("0".equals(DrawerLogic.badgeText(-3)), "سالب شارة صفر");
        // extra اليوم/الوارد فقط يعبر عبر مهامي
        check(
                DrawerLogic.ITEM_TODAY.equals(DrawerLogic.mainLaunchItem("today")),
                "extra اليوم صالح");
        check(
                DrawerLogic.ITEM_INBOX.equals(DrawerLogic.mainLaunchItem("inbox")),
                "extra الوارد صالح");
        check(DrawerLogic.mainLaunchItem("settings") == null, "إعدادات لا تعبر عبر مهامي");
        check(DrawerLogic.mainLaunchItem(null) == null, "extra فارغ مرفوض");
        check(DrawerLogic.mainLaunchItem("bogus") == null, "extra مجهول مرفوض");
    }

    /** حافة ضيقة للدرج وسحب أقسام كامل خارجها. */
    private static void testEdgeArbitration() {
        String[] sections = {"tasks", "focus", "assistant", "stats"};
        for (String section : sections) {
            check(DrawerLogic.isMainSection(section), "صفحة رئيسية " + section);
            // RTL: حافة البداية يمين؛ LTR: يسار
            check(
                    DrawerLogic.canCaptureEdge(section, 355f, 360f, true, false),
                    "التقاط حافة RTL " + section);
            check(
                    DrawerLogic.canCaptureEdge(section, 5f, 360f, false, false),
                    "التقاط حافة LTR " + section);
            // خارج الشريط لا تتبع درج: سحب الأقسام حر
            check(
                    !DrawerLogic.canCaptureEdge(section, 180f, 360f, true, false),
                    "وسط الشاشة للأقسام RTL " + section);
            check(
                    !DrawerLogic.canCaptureEdge(section, 180f, 360f, false, false),
                    "وسط الشاشة للأقسام LTR " + section);
            check(
                    !DrawerLogic.canCaptureEdge(section, 5f, 360f, true, false),
                    "حافة النهاية ليست درجاً RTL " + section);
            // مضيف محظور (قفل صارم/بثّ): لا تتبع أصلاً
            check(
                    !DrawerLogic.canCaptureEdge(section, 355f, 360f, true, true),
                    "حظر مضيف يمنع الحافة " + section);
        }
        check(!DrawerLogic.isMainSection("settings"), "إعدادات ليست صفحة رئيسية");
        check(
                !DrawerLogic.canCaptureEdge("settings", 355f, 360f, true, false),
                "لا درج حافة في شاشة فرعية");
        // اتجاه الفتح هو اتجاه السابق عدا مهامي أولها
        check(!DrawerLogic.edgeDirectionIsPrevious("tasks"), "مهامي بلا قسم سابق يتعارض");
        check(DrawerLogic.edgeDirectionIsPrevious("focus"), "تركيز: حافة الدرج اتجاه سابق");
        check(DrawerLogic.edgeDirectionIsPrevious("assistant"), "مساعد: حافة الدرج اتجاه سابق");
        check(DrawerLogic.edgeDirectionIsPrevious("stats"), "إحصائيات: حافة الدرج اتجاه سابق");
        // التقاط الدرج قبل عتبة الأقسام عند الحافة وحدها
        check(
                DrawerLogic.ENGAGE_DISTANCE_DP < SwipeNavLogic.ENGAGE_DISTANCE_DP,
                "التقاط درج أسبق من أقسام");
        check(DrawerLogic.shouldEngageOpen(-12f, 3f, true), "RTL فتح غالب يلتقط");
        check(DrawerLogic.shouldEngageOpen(12f, 3f, false), "LTR فتح غالب يلتقط");
        // هجر نهائي: عمودي/عكسي/قطرية بلغت عتبة أقسام
        check(DrawerLogic.shouldAbandonEdgeTracking(-4f, 24f, true), "عمودي غالب يُهجر");
        check(DrawerLogic.shouldAbandonEdgeTracking(14f, 3f, true), "عكسي RTL قسم تالٍ يُهجر");
        check(DrawerLogic.shouldAbandonEdgeTracking(-14f, 3f, false), "عكسي LTR قسم تالٍ يُهجر");
        check(
                DrawerLogic.shouldAbandonEdgeTracking(-19f, 15f, true),
                "قطرية بلغت عتبة أقسام تُترك لها");
        check(!DrawerLogic.shouldAbandonEdgeTracking(-12f, 3f, true), "فتح غالب لا يُهجر بل يلتقط");
        check(!DrawerLogic.shouldAbandonEdgeTracking(-6f, 4f, true), "حركة صغيرة تبقى متتبعة");
        // درج مفتوح/يُسحب يمنع سحب الأقسام كلياً
        check(DrawerLogic.blocksSectionSwipe(true, 1f, false), "مفتوح يمنع أقسام");
        check(DrawerLogic.blocksSectionSwipe(false, 0.3f, false), "منتصف حركة يمنع أقسام");
        check(DrawerLogic.blocksSectionSwipe(false, 0f, true), "يُسحب يمنع أقسام");
        check(!DrawerLogic.blocksSectionSwipe(false, 0f, false), "مغلق يحرر أقسام");
    }

    /** حالة بحث واحدة: فتح/مسح/إغلاق/ميكروفون/إرسال. */
    private static void testTopSearchState() {
        TopSearchLogic.State state = new TopSearchLogic.State();
        check(!state.isExpanded(), "بحث مطوي افتراضاً");
        check(state.query().isEmpty(), "نص فارغ افتراضاً");
        check(!state.clearVisible(), "لا مسح مطوياً");
        check(!state.micVisible(), "لا ميكروفون مطوياً");
        check(!state.closeVisible(), "لا إغلاق مطوياً");

        check(state.open(), "فتح يغيّر الحالة");
        check(!state.open(), "فتح ثانٍ بلا تغيير");
        check(state.micVisible(), "ميكروفون داخل المفتوح");
        check(state.closeVisible(), "إغلاق داخل المفتوح");
        check(!state.clearVisible(), "لا مسح بلا نص");

        check(state.setQuery("اجتماع"), "كتابة نص");
        check(!state.setQuery("اجتماع"), "نص نفسه بلا تغيير");
        check(state.clearVisible(), "مسح ظاهر مع نص");
        check(state.isExpanded(), "كتابة لا تطوي الصف");

        check(state.clear(), "مسح يفرّغ");
        check(state.query().isEmpty(), "نص فارغ بعد مسح");
        check(state.isExpanded(), "مسح يبقي الصف مفتوحاً");
        check(!state.clear(), "مسح فارغ بلا تغيير");

        // إغلاق يمسح دائماً في الواجهة: لا فلتر خفي
        state.setQuery("سرّي");
        check(state.close(true), "إغلاق يغيّر الحالة");
        check(!state.isExpanded(), "مطوي بعد إغلاق");
        check(state.query().isEmpty(), "إغلاق مسح النص فلا فلتر خفي");
        // طيّ بزر الترويسة يمسح أيضاً
        state.open();
        state.setQuery("أ");
        check(state.toggle(), "طيّ بزر ترويسة");
        check(state.query().isEmpty(), "طيّ مسح النص");
        check(state.toggle(), "فتح بزر ترويسة");
        check(state.isExpanded(), "مفتوح بعد طيّ/فتح");

        // استعادة/وارد: نص غير فارغ يظهر مفتوحاً دائماً
        TopSearchLogic.State restored = new TopSearchLogic.State("مهمة");
        check(restored.isExpanded(), "نص مستعاد يفتح ظاهراً");
        check("مهمة".equals(restored.query()), "نص مستعاد محفوظ");
        restored.restore("ب", false);
        check(restored.isExpanded(), "استعادة مطوية بنص تفتح ظاهراً");
        restored.restore("", false);
        check(!restored.isExpanded(), "استعادة فارغة مطوية");
        restored.restore("وارد", true);
        check(
                "وارد".equals(restored.query()) && restored.isExpanded(),
                "مستعاد ظاهر في بحث الترويسة");
        check("".equals(TopSearchLogic.normalize(null)), "null يطبع فارغاً");

        // لا توجيه بحث من صفحات أخرى (0.6.29): البحث
        // لمهامي وحدها وفلترته فورية عند المضيف
        check(state.isExpanded(), "بحث مهامي يبقى ظاهراً للفلترة الفورية");

        // رجوع: درج أولاً ثم بحث ثم عادي
        check("drawer".equals(TopSearchLogic.backAction(true, true)), "رجوع يغلق درجاً أولاً");
        check("search".equals(TopSearchLogic.backAction(false, true)), "رجوع يغلق بحثاً ثانياً");
        check(TopSearchLogic.backAction(false, false) == null, "رجوع عادي بلا درج/بحث");
    }

    /** لا نصوص واجهة جديدة غير مترجمة في الأساس. */
    private static void testTranslationsReused() {
        String[] keys = {
            "بحث",
            "مسح البحث",
            "إغلاق",
            "ابحث عن مهمة…",
            "فتح القائمة",
            "إغلاق القائمة",
            "مزامنة الآن",
            "جارٍ المزامنة…"
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " ل" + key);
            }
        }
    }

    /** ربط مصدر المكوّنين فعلياً لا واجهات فارغة. */
    private static void testSourceWiring() throws Exception {
        String drawer = source("app/src/io/github/asaso/mahami/DrawerUi.java");
        String[] drawerWiring = {
            "class DrawerUi",
            "interface Host",
            "interface TouchFallback",
            "DrawerLogic.PRIMARY_ITEMS",
            "DrawerLogic.FOOTER_ITEMS",
            "DrawerLogic.dividerBefore",
            "DrawerLogic.badgeText",
            "DrawerLogic.canCaptureEdge",
            "shouldAbandonEdgeTracking(",
            "DrawerLogic.EXTRA_DRAWER_ITEM",
            "DrawerLogic.EXTRA_ORGANIZE_TAB",
            "db.drawerCounts(today)",
            "db.counts(today)",
            "SmartFilters.builtInFilters()",
            "AgentStore.userFilters(activity)",
            "SyncManager.syncManualAsync",
            "AppPrefs.setDark(activity, !activity.dark)",
            "activity.isLockRequiredNow()",
            "host.canActivateItem(item)",
            "host.isDrawerBlocked()",
            "MotionEvent.ACTION_CANCEL",
            "betaBadge()",
            "headerGradient()",
            "CappedFooterScrollView",
            "DrawerLogic.footerCapDp",
            "LanguagePickerUi.show(activity)",
            "LanguagePickerUi.drawerLabel(activity)",
            "drawerInsetsFor(insets)",
            "Gravity.RIGHT",
            "Gravity.LEFT",
            "setMarginStart",
            "setMarginEnd"
        };
        for (String w : drawerWiring) {
            check(drawer.contains(w), "ربط درج: " + w);
        }
        String search = source("app/src/io/github/asaso/mahami/TopSearchUi.java");
        String[] searchWiring = {
            "class TopSearchUi",
            "interface Host",
            "TopSearchLogic.State",
            "bindTitle(View title)",
            "View.INVISIBLE",
            "setPaddingRelative",
            "SpeechInputLogic.TARGET_SEARCH",
            "speechMicButton(field",
            "IME_ACTION_SEARCH",
            "host.canOpenSearch()",
            "host.onQueryChanged(state.query())",
            "state.close(true)",
            "SwipeNavLogic.NO_NAV_TAG",
            "setMarginStart",
            "layoutDir()",
            "textDir()"
        };
        for (String w : searchWiring) {
            check(search.contains(w), "ربط بحث: " + w);
        }
        check(
                !drawer.contains("footerSpacer") && !search.contains("EXTRA_QUERY"),
                "لا فاصل مرن ولا توجيه بحث قديم");
        // الأساس لا يلمس شاشات المسارات الأخرى بنفسه
        check(
                !drawer.contains("FocusActivity.class")
                        && !drawer.contains("AssistantActivity.class")
                        && !drawer.contains("StatsActivity.class"),
                "درج لا يفرض وجهات أقسام مخترعة");
    }
}
