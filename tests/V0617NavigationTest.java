import io.github.asaso.mahami.SwipeNavLogic;

/**
 * اختبارات JVM لتنقّل 0.6.17: شريط سفلي ثابت بمؤشر تحديد منزلق بين الأقسام الأربعة فقط، يختفي في كل
 * الشاشات الفرعية مع زر رجوع واضح، وحركة انتقال تحترم RTL/LTR وتقليل حركة النظام، ومؤشر متزامن مع
 * السحب بالإصبع.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر لمس View حقيقي ولا رسم الشريط؛ يُختبر المنطق الخالص
 * نفسه الذي يقود BaseActivity (buildBottomNav/التثبيت/السحب/الدخول).
 */
public class V0617NavigationTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkNear(float actual, float expected, String name) {
        check(Math.abs(actual - expected) < 0.001f, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testBottomNavVisibility();
        testBackButtonRule();
        testIndicatorSwipeSync();
        testIndicatorBetweenAndPhysicalSlot();
        testContentSlideDirection();
        testReducedMotion();
        testPendingTransition();
        System.out.println("V0617NavigationTest: " + passed + " فحصاً ناجحاً");
    }

    /** الشريط في الأقسام الأربعة فقط، لا في أي شاشة فرعية. */
    private static void testBottomNavVisibility() {
        String[] mains = {"MainActivity", "FocusActivity", "AssistantActivity", "StatsActivity"};
        for (String main : mains) {
            check(SwipeNavLogic.showsBottomNav(main), "شريط ظاهر في " + main);
        }
        String[] subs = {
            "SettingsActivity",
            "SyncActivity",
            "AppBlockActivity",
            "ClockCustomizeActivity",
            "OrganizeActivity",
            "CalendarActivity",
            "HelpActivity",
            "OnboardingActivity",
            "ProductivityActivity",
            "ShareCaptureActivity",
            "LockActivity",
            "BlockActivity",
            "ExternalSyncRedirectActivity"
        };
        for (String sub : subs) {
            check(!SwipeNavLogic.showsBottomNav(sub), "لا شريط في " + sub);
        }
        // إغلاق آمن: شاشة مستقبلية/غير معروفة بلا شريط.
        check(!SwipeNavLogic.showsBottomNav("FutureActivity"), "لا شريط في شاشة غير معروفة");
        check(!SwipeNavLogic.showsBottomNav(null), "لا شريط لاسم فارغ");
        check(!SwipeNavLogic.showsBottomNav(""), "لا شريط لاسم خالٍ");
    }

    /** زر رجوع واضح حيث لا شريط، إلا مسارات الخروج الخاصة. */
    private static void testBackButtonRule() {
        String[] backs = {
            "SettingsActivity",
            "SyncActivity",
            "AppBlockActivity",
            "ClockCustomizeActivity",
            "OrganizeActivity",
            "CalendarActivity",
            "HelpActivity",
            "ProductivityActivity"
        };
        for (String back : backs) {
            check(SwipeNavLogic.needsBackButton(back), "زر رجوع في " + back);
            check(!SwipeNavLogic.showsBottomNav(back), "رجوع بلا شريط في " + back);
        }
        String[] noBack = {
            "MainActivity",
            "FocusActivity",
            "AssistantActivity",
            "StatsActivity",
            "OnboardingActivity",
            "ShareCaptureActivity",
            "LockActivity",
            "BlockActivity",
            "ExternalSyncRedirectActivity"
        };
        for (String name : noBack) {
            check(!SwipeNavLogic.needsBackButton(name), "لا زر رجوع إضافي في " + name);
        }
        check(!SwipeNavLogic.needsBackButton(null), "لا زر رجوع لاسم فارغ");
    }

    /** المؤشر يتبع السحب نحو الهدف ويقف بمقاومة عند الطرف. */
    private static void testIndicatorSwipeSync() {
        float commit = SwipeNavLogic.COMMIT_DISTANCE_DP;
        // بلا سحب: على تبويب القسم الحالي تماماً.
        checkNear(SwipeNavLogic.indicatorForSwipe("focus", 0, true), 1f, "مؤشر ساكن RTL");
        checkNear(SwipeNavLogic.indicatorForSwipe("focus", 0, false), 1f, "مؤشر ساكن LTR");
        // RTL: سحب يميناً نحو التالي، نصف العتبة نصف الطريق.
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", commit / 2, true),
                1.5f,
                "مؤشر نصف الطريق RTL للتالي");
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", commit, true),
                2f,
                "مؤشر عند العتبة RTL على الهدف");
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", -commit / 2, true),
                0.5f,
                "مؤشر نصف الطريق RTL للسابق");
        // LTR معكوس فيزيائياً، نفسه منطقياً.
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", -commit / 2, false),
                1.5f,
                "مؤشر نصف الطريق LTR للتالي");
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", commit / 2, false),
                0.5f,
                "مؤشر نصف الطريق LTR للسابق");
        // سحب أطول من العتبة لا يتجاوز الهدف.
        checkNear(
                SwipeNavLogic.indicatorForSwipe("focus", commit * 4, true),
                2f,
                "مؤشر لا يتجاوز الهدف");
        // الطرفان: مقاومة صغيرة فقط، لا قسم وهمي.
        float edgeStart = SwipeNavLogic.indicatorForSwipe("tasks", -commit, true);
        check(edgeStart >= 0f && edgeStart < 0.2f, "مقاومة مؤشر عند أول قسم: " + edgeStart);
        float edgeEnd = SwipeNavLogic.indicatorForSwipe("stats", commit, true);
        check(edgeEnd <= 3f && edgeEnd > 2.8f, "مقاومة مؤشر عند آخر قسم: " + edgeEnd);
        checkNear(
                SwipeNavLogic.indicatorForSwipe("tasks", -commit * 10, false),
                1f,
                "من أول قسم LTR يساراً للتالي كاملاً");
        // قسم غير رئيسي لا مؤشر له.
        checkNear(
                SwipeNavLogic.indicatorForSwipe("settings", commit, true), 0f, "لا مؤشر لقسم فرعي");
    }

    /** استيفاء المؤشر وخانته الفيزيائية RTL/LTR. */
    private static void testIndicatorBetweenAndPhysicalSlot() {
        checkNear(SwipeNavLogic.indicatorBetween(0, 3, 0f), 0f, "بداية انزلاق بعيد");
        checkNear(SwipeNavLogic.indicatorBetween(0, 3, 0.5f), 1.5f, "منتصف انزلاق بعيد");
        checkNear(SwipeNavLogic.indicatorBetween(0, 3, 1f), 3f, "نهاية انزلاق بعيد");
        checkNear(SwipeNavLogic.indicatorBetween(3, 0, 0.25f), 2.25f, "انزلاق راجع");
        checkNear(SwipeNavLogic.indicatorBetween(1, 2, -1f), 1f, "تقدم سالب محصور");
        checkNear(SwipeNavLogic.indicatorBetween(1, 2, 2f), 2f, "تقدم زائد محصور");
        checkNear(SwipeNavLogic.clampIndicator(-5f), 0f, "حصر مؤشر أسفل");
        checkNear(SwipeNavLogic.clampIndicator(99f), 3f, "حصر مؤشر أعلى");
        checkNear(SwipeNavLogic.clampIndicator(Float.NaN), 0f, "مؤشر NaN آمن");
        // LTR: الترتيب من اليسار. RTL: أول قسم أقصى اليمين.
        checkNear(SwipeNavLogic.physicalSlot(0f, false), 0f, "خانة أول قسم LTR يساراً");
        checkNear(SwipeNavLogic.physicalSlot(3f, false), 3f, "خانة آخر قسم LTR يميناً");
        checkNear(SwipeNavLogic.physicalSlot(0f, true), 3f, "خانة أول قسم RTL يميناً");
        checkNear(SwipeNavLogic.physicalSlot(3f, true), 0f, "خانة آخر قسم RTL يساراً");
        checkNear(SwipeNavLogic.physicalSlot(1.5f, true), 1.5f, "منتصف الشريط ثابت بالاتجاهين");
        checkNear(SwipeNavLogic.physicalSlot(1f, true), 2f, "ثاني قسم RTL ثالث خانة فيزيائياً");
    }

    /** اتجاه انزلاق المحتوى دخولاً وخروجاً بحسب الاتجاه. */
    private static void testContentSlideDirection() {
        // للتالي (0→1): RTL يدخل من اليسار، LTR من اليمين.
        check(SwipeNavLogic.contentEnterSign(0, 1, true) == -1, "دخول التالي RTL من اليسار");
        check(SwipeNavLogic.contentEnterSign(0, 1, false) == 1, "دخول التالي LTR من اليمين");
        // للسابق (2→1) عكسه.
        check(SwipeNavLogic.contentEnterSign(2, 1, true) == 1, "دخول السابق RTL من اليمين");
        check(SwipeNavLogic.contentEnterSign(2, 1, false) == -1, "دخول السابق LTR من اليسار");
        // قفزة بعيدة بنفس قاعدة الاتجاه.
        check(SwipeNavLogic.contentEnterSign(0, 3, true) == -1, "دخول قفزة RTL");
        check(SwipeNavLogic.contentEnterSign(3, 0, false) == -1, "دخول قفزة راجعة LTR");
        // الخروج عكس الدخول دائماً.
        for (int from = 0; from < 4; from++) {
            for (int to = 0; to < 4; to++) {
                for (boolean rtl : new boolean[] {true, false}) {
                    check(
                            SwipeNavLogic.contentExitSign(from, to, rtl)
                                    == -SwipeNavLogic.contentEnterSign(from, to, rtl),
                            "خروج عكس دخول " + from + "→" + to);
                }
            }
        }
        check(SwipeNavLogic.contentEnterSign(1, 1, true) == 0, "لا انزلاق لنفس القسم");
        check(SwipeNavLogic.contentEnterSign(-1, 1, true) == 0, "لا انزلاق من مصدر غير رئيسي");
    }

    /** تقليل حركة النظام يلغي مدد الانزلاق والتلاشي. */
    private static void testReducedMotion() {
        check(!SwipeNavLogic.reducedMotion(1f, 1f), "حركة عادية بمقياس 1");
        check(SwipeNavLogic.reducedMotion(0f, 1f), "إيقاف رسوم النظام تقليل حركة");
        check(SwipeNavLogic.reducedMotion(1f, 0f), "إيقاف انتقالات النظام تقليل حركة");
        check(SwipeNavLogic.reducedMotion(0f, 0f), "إيقاف الاثنين تقليل حركة");
        check(!SwipeNavLogic.reducedMotion(0.5f, 2f), "مقياس مخفف/مسرّع ليس إيقافاً");
        check(!SwipeNavLogic.reducedMotion(-1f, Float.NaN), "قيم غير مضبوطة ليست تقليلاً");
        check(
                SwipeNavLogic.motionDurationMs(SwipeNavLogic.INDICATOR_SLIDE_MS, true) == 0L,
                "مدة مؤشر صفر عند التقليل");
        check(
                SwipeNavLogic.motionDurationMs(SwipeNavLogic.CONTENT_SLIDE_MS, true) == 0L,
                "مدة محتوى صفر عند التقليل");
        check(
                SwipeNavLogic.motionDurationMs(SwipeNavLogic.INDICATOR_SLIDE_MS, false)
                        == SwipeNavLogic.INDICATOR_SLIDE_MS,
                "مدة مؤشر كاملة بلا تقليل");
        check(SwipeNavLogic.motionDurationMs(-50L, false) == 0L, "مدة سالبة محصورة");
    }

    /** انتقال معلّق صالح فقط لوجهته وحديثاً. */
    private static void testPendingTransition() {
        long now = 100000L;
        check(
                SwipeNavLogic.pendingTransitionValid("focus", "focus", now - 300, now),
                "انتقال حديث لوجهته");
        check(
                !SwipeNavLogic.pendingTransitionValid("focus", "stats", now - 300, now),
                "انتقال لوجهة أخرى لا يحرّكها");
        check(
                !SwipeNavLogic.pendingTransitionValid(
                        "focus", "focus", now - SwipeNavLogic.PENDING_TRANSITION_MAX_MS - 1, now),
                "انتقال قديم منتهٍ");
        check(
                SwipeNavLogic.pendingTransitionValid(
                        "focus", "focus", now - SwipeNavLogic.PENDING_TRANSITION_MAX_MS, now),
                "انتقال عند حد الحداثة");
        check(!SwipeNavLogic.pendingTransitionValid(null, "focus", now, now), "لا انتقال معلّق");
        check(
                !SwipeNavLogic.pendingTransitionValid("focus", "focus", now + 1000, now),
                "طابع مستقبلي مرفوض");
    }
}
