import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SwipeNavLogic;
import io.github.asaso.mahami.TransitionLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لإصلاح انتقالات صفحة التركيز 0.6.22.
 *
 * <p>السبب الجذري الموثق: إنشاء FocusActivity جديداً كان يبني الشاشة مرتين قبل أول رسم —
 * setContentView الأول يستهلك طلب الانتقال ويجدول الحركة على غلافه، ثم tick() يرى lastPhase=-1
 * فيعيد البناء بجذر جديد هوية التحويل ومؤشر مستقر على الهدف، ومستمع ما قبل الرسم عالق على الغلاف
 * الأول غير المرفق فلا يطلق أبداً. ونفس النمط يهدد عودة التركيز القائم (إعادة بناء في onResume)
 * وتغيّر مرحلته أثناء الحركة، وأي قسم/فرعية تعيد بناء جذرها بعد جدولة الدخول.
 *
 * <p>الإصلاح المختبر هنا: بوابة دخول محفوظة (TransitionLogic.EnterGate) يقودها BaseActivity؛
 * استهلاك الطلب لا يمحوه بل يعيد تطبيقه على كل جذر جديد حتى يُرسم المرئي فعلاً. المحاكاة أدناه تقود
 * البوابة نفسها بمسارات التركيز الستة دخولاً وخروجاً × الأنماط الستة × السرعات الثلاث × ضغط/سحب ×
 * إنشاء/عودة/إعادة بناء قبل الرسم وأثناء الحركة، وتفشل إن استُهلك طلب دون تطبيق على جذر مرئي. فحوص
 * مصدر تثبت ربط BaseActivity/FocusActivity بها.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا فلا يُرسم View حقيقي؛ الإثبات البصري ضغط مهامي↔تركيز
 * ومساعد↔تركيز على هاتف المستخدم بكل نمط.
 */
public class V0622FocusTransitionTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        testFocusSixPathsAllStylesSpeeds();
        testAllTwelveDirectionsRebuild();
        testConsumedWithoutVisibleRootFails();
        testGateExpiryAndCompletion();
        testEnterTransformAtProgress();
        testSourceWiring();
        testTranslations();
        System.out.println("V0622FocusTransitionTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * محاكاة وصول قسم واحد كما يقوده BaseActivity: استهلاك الطلب في بوابة، تطبيق على جيل جذر، إعادة
     * بناء تستبدل الجيل قبل الرسم أو أثناء الحركة، ثم رسم الجيل المرئي. يعيد مدة الحركة عند الرسم.
     */
    private static long simulateArrival(
            int style, int speed, int sign, int rebuilds, boolean rebuildMidway, String where) {
        long now = 100000L;
        long duration = TransitionLogic.durationMs(style, speed, false);
        TransitionLogic.EnterGate gate = new TransitionLogic.EnterGate();
        if (style == TransitionLogic.STYLE_NONE) {
            check(duration == 0, where + " بلا حركة مدة صفر");
            check(!gate.begin(now, duration), where + " بلا حركة لا بوابة");
            check(
                    TransitionLogic.enterFrom(style, sign).isIdentity(),
                    where + " بلا حركة هوية فورية");
            return 0L;
        }
        check(duration > 0, where + " مدة موجبة");
        check(gate.begin(now, duration), where + " بوابة تبدأ");
        int generation = 1;
        gate.markVisibleGeneration(generation);
        gate.markApplied(generation);
        check(gate.appliedToVisibleRoot(), where + " مطبقة على الجذر الأول");
        check(!TransitionLogic.enterFrom(style, sign).isIdentity(), where + " تحويل دخول غير هوية");
        if (!rebuildMidway) {
            // إعادة بناء متزامنة قبل أول رسم (إنشاء تركيز
            // المزدوج/عودته): كل جيل جديد يجب أن تستعيد
            // البوابة تطبيقها عليه وإلا ضاع الانتقال.
            for (int i = 0; i < rebuilds; i++) {
                generation++;
                gate.markVisibleGeneration(generation);
                check(
                        !gate.appliedToVisibleRoot(),
                        where + " جذر مستبدل قبل إعادة التطبيق " + "يُكشف كضائع جيل " + generation);
                check(
                        gate.shouldApplyOnRebuild(now + 5),
                        where + " بوابة حية تعيد التطبيق جيل " + generation);
                gate.markApplied(generation);
                check(
                        gate.appliedToVisibleRoot(),
                        where + " أُعيد التطبيق على المرئي جيل " + generation);
            }
            long remaining = gate.startAtDraw(generation, now + 16);
            check(
                    remaining == duration,
                    where + " رسم أول يحرّك المدة كاملة: " + remaining + " != " + duration);
            check(gate.appliedToVisibleRoot(), where + " الحركة على الجذر المرئي عند الرسم");
            return remaining;
        }
        // رسم أول ثم إعادة بناء أثناء الحركة (تغيّر مرحلة
        // تركيز): المتبقي وحده يكمل، بلا قفز للبداية.
        long first = gate.startAtDraw(generation, now + 16);
        check(first == duration, where + " بدء كامل قبل المنتصف");
        long midway = now + 16 + duration / 2;
        float progress = gate.progress(midway);
        check(progress > 0.4f && progress < 0.6f, where + " تقدم منتصف تقريبي: " + progress);
        generation++;
        gate.markVisibleGeneration(generation);
        check(gate.shouldApplyOnRebuild(midway), where + " إعادة بناء أثناء الحركة تعيد التطبيق");
        TransitionLogic.Transform at = TransitionLogic.enterTransformAt(style, sign, progress);
        check(!at.isIdentity(), where + " تحويل منتصف غير هوية ولا بداية كاملة");
        gate.markApplied(generation);
        long remaining = gate.startAtDraw(generation, midway);
        check(
                remaining > 0 && remaining < duration,
                where + " متبقٍّ جزئي بعد إعادة البناء: " + remaining + "/" + duration);
        check(gate.appliedToVisibleRoot(), where + " إكمال على الجذر المرئي الجديد");
        return remaining;
    }

    /**
     * مسارات التركيز الستة: من مهامي/المساعد/الإحصائيات إليه ومنه إليها، ضغطاً وسحباً، إنشاءً
     * جديداً (بناء مزدوج قبل الرسم) وعودة قائمة (إعادة بناء واحدة) وإعادة بناء أثناء الحركة، × 6
     * أنماط × 3 سرعات × RTL/LTR.
     */
    private static void testFocusSixPathsAllStylesSpeeds() {
        int focus = SwipeNavLogic.indexOf("focus");
        check(focus >= 0, "قسم التركيز معروف");
        int paths = 0;
        for (int other = 0; other < SwipeNavLogic.SECTIONS.length; other++) {
            if (other == focus) continue;
            int[][] directions = {{other, focus}, {focus, other}};
            for (int[] direction : directions) {
                paths++;
                int from = direction[0];
                int to = direction[1];
                String path = SwipeNavLogic.SECTIONS[from] + "->" + SwipeNavLogic.SECTIONS[to];
                check(
                        TransitionLogic.shouldAnimateSectionTap(
                                SwipeNavLogic.SECTIONS[from], SwipeNavLogic.SECTIONS[to]),
                        path + " ضغطة قسم تستحق حركة");
                for (boolean rtl : new boolean[] {true, false}) {
                    int sign = SwipeNavLogic.contentEnterSign(from, to, rtl);
                    check(sign != 0, path + " إشارة دخول");
                    check(
                            sign == -SwipeNavLogic.contentEnterSign(to, from, rtl),
                            path + " عكس الاتجاه يعكس الإشارة");
                    for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
                        for (int speed = 0; speed < TransitionLogic.SPEED_COUNT; speed++) {
                            String where =
                                    path + " نمط " + style + " سرعة " + speed + " rtl=" + rtl;
                            // ضغط، إنشاء جديد ببناء مزدوج
                            simulateArrival(style, speed, sign, 1, false, where + " ضغط/إنشاء");
                            // ضغط، عودة قائمة تعيد البناء
                            simulateArrival(style, speed, sign, 1, false, where + " ضغط/عودة");
                            // سحب ملتزم: دخول وجهة بنفس
                            // النمط بعد خروج المصدر
                            simulateArrival(style, speed, sign, 2, false, where + " سحب");
                            // إعادة بناء أثناء الحركة
                            simulateArrival(style, speed, sign, 1, true, where + " أثناء");
                            // مؤشر: ضغط من المصدر للهدف،
                            // وسحب أكمله فلا تكرار
                            check(
                                    SwipeNavLogic.indicatorBetween(from, to, 0f) == from,
                                    where + " مؤشر ضغط من المصدر");
                            check(
                                    SwipeNavLogic.indicatorBetween(from, to, 1f) == to,
                                    where + " مؤشر ينتهي بالهدف");
                        }
                    }
                }
            }
        }
        check(paths == 6, "ستة مسارات تركيز دخولاً وخروجاً: " + paths);
    }

    /** الأقسام الأربعة كلها: لا يعود النمط في غير التركيز. */
    private static void testAllTwelveDirectionsRebuild() {
        int pairs = 0;
        for (int from = 0; from < SwipeNavLogic.SECTIONS.length; from++) {
            for (int to = 0; to < SwipeNavLogic.SECTIONS.length; to++) {
                if (from == to) continue;
                pairs++;
                int sign = SwipeNavLogic.contentEnterSign(from, to, true);
                for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
                    simulateArrival(
                            style,
                            TransitionLogic.SPEED_MEDIUM,
                            sign,
                            1,
                            false,
                            SwipeNavLogic.SECTIONS[from]
                                    + "->"
                                    + SwipeNavLogic.SECTIONS[to]
                                    + " نمط "
                                    + style);
                }
            }
        }
        check(pairs == 12, "اثنا عشر اتجاهاً بين الأربع");
    }

    /**
     * قلب الإصلاح: طلب مستهلَك بلا تطبيق على الجذر المرئي يجب أن يُكشف فشلاً لا نجاحاً صامتاً — وهو
     * سلوك ما قبل 0.6.22 حرفياً عند استبدال الجذر.
     */
    private static void testConsumedWithoutVisibleRootFails() {
        TransitionLogic.EnterGate gate = new TransitionLogic.EnterGate();
        long now = 50000L;
        check(gate.begin(now, 260L), "بوابة طلب مستهلَك");
        gate.markVisibleGeneration(1);
        gate.markApplied(1);
        check(gate.appliedToVisibleRoot(), "مطبقة على جذرها الأول");
        // استبدال الجذر دون إعادة تطبيق (السلوك القديم)
        gate.markVisibleGeneration(2);
        check(!gate.appliedToVisibleRoot(), "استهلاك دون تطبيق على مرئي = انتقال ضائع مكشوف");
        check(gate.shouldApplyOnRebuild(now + 10), "بوابة تفرض إعادة التطبيق على الجديد");
        gate.markApplied(2);
        check(gate.appliedToVisibleRoot(), "بعد إعادة التطبيق على المرئي تنجح");
    }

    /** بوابة منتهية/قديمة لا تحرّك إعادة بناء لاحقة. */
    private static void testGateExpiryAndCompletion() {
        long now = 80000L;
        TransitionLogic.EnterGate stale = new TransitionLogic.EnterGate();
        check(stale.begin(now, 260L), "بوابة قديمة تبدأ");
        check(
                !stale.shouldApplyOnRebuild(now + TransitionLogic.PENDING_MAX_MS + 1),
                "طلب لم يبدأ وقدم لا يعيد التطبيق");
        check(!stale.isActive(), "بوابة قديمة أُغلقت");

        TransitionLogic.EnterGate done = new TransitionLogic.EnterGate();
        check(done.begin(now, 260L), "بوابة اكتمال تبدأ");
        done.markApplied(1);
        check(done.startAtDraw(1, now + 16) == 260L, "رسم يبدأ المدة كاملة");
        check(done.shouldApplyOnRebuild(now + 100), "أثناء الحركة إعادة تطبيق");
        check(done.remainingMs(now + 100) == 176L, "متبقٍّ محسوب من الرسم لا الجدولة");
        check(!done.shouldApplyOnRebuild(now + 16 + 260), "بعد الاكتمال لا إعادة تطبيق");
        check(!done.isActive(), "بوابة مكتملة أُغلقت");
        check(done.appliedToVisibleRoot(), "بوابة مغلقة لا تدّعي انتقالاً ضائعاً");

        TransitionLogic.EnterGate cancelled = new TransitionLogic.EnterGate();
        check(cancelled.begin(now, 430L), "بوابة إلغاء تبدأ");
        cancelled.cancel();
        check(!cancelled.shouldApplyOnRebuild(now + 10), "ملغاة لا تعيد التطبيق");
        check(TransitionLogic.remainingEnterMs(0, 260, now) == 260L, "لم تبدأ متبقيها كامل");
        check(TransitionLogic.remainingEnterMs(now, 260, now + 999) == 0L, "منتهية متبقيها صفر");
    }

    /** تحويل التقدم: بداية كاملة، منتصف جزئي، نهاية هوية. */
    private static void testEnterTransformAtProgress() {
        for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
            TransitionLogic.Transform start = TransitionLogic.enterTransformAt(style, -1, 0f);
            TransitionLogic.Transform full = TransitionLogic.enterFrom(style, -1);
            check(
                    start.translationXDp == full.translationXDp
                            && start.alpha == full.alpha
                            && start.rotationYDeg == full.rotationYDeg,
                    "تقدم صفر = بدء كامل نمط " + style);
            check(
                    TransitionLogic.enterTransformAt(style, -1, 1f).isIdentity(),
                    "تقدم كامل = هوية نمط " + style);
            if (style != TransitionLogic.STYLE_NONE) {
                TransitionLogic.Transform mid = TransitionLogic.enterTransformAt(style, -1, 0.5f);
                check(!mid.isIdentity(), "منتصف غير هوية نمط " + style);
                check(
                        Math.abs(mid.translationXDp) <= Math.abs(full.translationXDp),
                        "منتصف إزاحة لا تتجاوز البدء نمط " + style);
                check(
                        mid.alpha >= full.alpha && mid.alpha <= 1f,
                        "منتصف شفافية بين البدء والهوية نمط " + style);
            }
        }
        check(
                TransitionLogic.enterTransformAt(TransitionLogic.STYLE_SLIDE_FADE, 1, Float.NaN)
                                .translationXDp
                        == TransitionLogic.SLIDE_FADE_ENTER_DP,
                "تقدم NaN يعامل كبداية آمنة");
    }

    private static String readProjectFile(String relative) throws Exception {
        File file = new File(relative);
        if (!file.isFile()) {
            file = new File("workspace/android-tasks-app/" + relative);
        }
        if (!file.isFile()) {
            file = new File("workspace/mahami-open-source/" + relative);
        }
        check(file.isFile(), "ملف مشروع موجود: " + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * ربط فعلي لا منطق ميت: BaseActivity يعيد التطبيق من setContentView عبر البوابة، وFocusActivity
     * لا يبني مرتين عند الإنشاء، ودخول السحب لا يلغيه تساوي مؤشر البدء والهدف.
     */
    private static void testSourceWiring() throws Exception {
        String base = readProjectFile("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(base.contains("navEnterGate"), "بوابة دخول قسم مربوطة في BaseActivity");
        check(base.contains("screenEnterGate"), "بوابة دخول فرعية مربوطة في BaseActivity");
        check(base.contains("shouldApplyOnRebuild"), "إعادة تطبيق عند إعادة البناء مربوطة");
        check(base.contains("contentGeneration++"), "جيل جذر جديد عند كل setContentView");
        check(base.contains("enterTransformAt"), "تحويل تقدم عند إعادة بناء أثناء الحركة");
        check(base.contains("pendingNavViaSwipe"), "وصول سحب مميز عن الضغط للمؤشر");
        check(
                base.contains("pendingNavFromIndex = SwipeNavLogic" + ".indexOf(fromSection)"),
                "مصدر السحب محفوظ لإشارة دخول الوجهة");
        check(
                !base.contains(
                        "physicalDx != 0\n"
                                + "                ? SwipeNavLogic"
                                + ".indexOf(section)"),
                "لا إلغاء دخول سحب بتساوي المؤشر والهدف");
        int setContent = base.indexOf("public void setContentView(View view)");
        int scheduleInSet =
                base.indexOf("scheduleNavEnterTransition(wrapper, section)", setContent);
        check(
                setContent >= 0 && scheduleInSet > setContent,
                "setContentView يعيد جدولة/تطبيق الدخول المحفوظ");

        String focus = readProjectFile("app/src/io/github/asaso/mahami/FocusActivity.java");
        int create = focus.indexOf("protected void onCreate");
        int initPhase = focus.indexOf("lastPhase = FocusStore.currentPhase(this)", create);
        int firstTick = focus.indexOf("tick();", create);
        check(
                create >= 0 && initPhase > create && firstTick > initPhase,
                "تهيئة مرحلة التركيز قبل أول tick فلا بناء مزدوج");
    }

    /** قسم مساعدة 0.6.22 مترجم فعلاً في اللغات الخمس. */
    private static void testTranslations() {
        String[] keys = {"جديد 0.6.22: انتقالات صفحة التركيز تعمل فعلاً"};
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(I18n.hasTranslation("ar", key), "مفتاح عربي قائم: " + key);
            for (String lang : langs) {
                String translated = I18n.translation(lang, key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "ترجمة " + lang + " لعنوان 0.6.22");
            }
        }
    }
}
