import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.SwipeNavLogic;

import java.util.Arrays;
import java.util.Collections;

/**
 * اختبارات JVM لميكروفون الكلام والتنقل بالسحب 6.12-beta: اتجاه منطقي RTL/LTR، عتبتا المسافة
 * والسرعة، إلغاء الحركة العمودية، حدود الطرفين بلا التفاف، اختيار القسم التالي/ السابق، بناء مواصفة
 * Intent الكلام منطقياً، ودمج النص المنطوق في الحقل للمراجعة دون إرسال تلقائي.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر تعرف نظامي فعلي ولا لمس View حقيقي؛ يُختبر المنطق
 * الخالص نفسه الذي يقود BaseActivity (dispatchTouchEvent/المؤشر/الإدراج).
 */
public class V612SpeechSwipeTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(Object actual, Object expected, String name) {
        check(
                expected == null ? actual == null : expected.equals(actual),
                name + ": " + actual + " != " + expected);
    }

    private static void checkNear(float actual, float expected, String name) {
        check(Math.abs(actual - expected) < 0.001f, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testSectionsAndActivities();
        testLogicalDirection();
        testEngageAndVerticalCancel();
        testDecideThresholds();
        testEdgesNoWrap();
        testTranslationAndProgress();
        testSpeechSpec();
        testSpeechLanguage();
        testPickTranscript();
        testMergeTranscript();
        System.out.println("V612SpeechSwipeTest: " + passed + " فحصاً ناجحاً");
    }

    /** ترتيب الأقسام كالقائمة السفلية، والشاشات الفرعية خارجها. */
    private static void testSectionsAndActivities() {
        String[] expected = {"tasks", "focus", "assistant", "stats"};
        checkEq(SwipeNavLogic.SECTIONS.length, 4, "عدد الأقسام");
        for (int i = 0; i < expected.length; i++) {
            checkEq(SwipeNavLogic.SECTIONS[i], expected[i], "قسم بترتيبه " + i);
            checkEq(SwipeNavLogic.indexOf(expected[i]), i, "موضع " + expected[i]);
            check(SwipeNavLogic.labelKey(expected[i]) != null, "اسم قسم " + expected[i]);
        }
        checkEq(SwipeNavLogic.indexOf("organize"), -1, "تنظيم ليس قسماً رئيسياً");
        checkEq(SwipeNavLogic.indexOf(null), -1, "قسم فارغ");
        checkEq(SwipeNavLogic.sectionAt(-1), null, "قبل الأول");
        checkEq(SwipeNavLogic.sectionAt(4), null, "بعد الأخير");
        checkEq(SwipeNavLogic.sectionForActivity("MainActivity"), "tasks", "شاشة مهامي");
        checkEq(SwipeNavLogic.sectionForActivity("FocusActivity"), "focus", "شاشة التركيز");
        checkEq(SwipeNavLogic.sectionForActivity("AssistantActivity"), "assistant", "شاشة المساعد");
        checkEq(SwipeNavLogic.sectionForActivity("StatsActivity"), "stats", "شاشة الإحصائيات");
        // شاشات فرعية تستعير القائمة السفلية: لا سحب تنقّل منها
        for (String sub :
                new String[] {
                    "OrganizeActivity",
                    "CalendarActivity",
                    "SettingsActivity",
                    "HelpActivity",
                    "ProductivityActivity",
                    "ClockCustomizeActivity",
                    "LockActivity"
                }) {
            checkEq(SwipeNavLogic.sectionForActivity(sub), null, "فرعية بلا سحب: " + sub);
        }
        checkEq(SwipeNavLogic.sectionForActivity(null), null, "كلاس فارغ");
    }

    /**
     * الاتجاه المنطقي: في RTL التالي يساراً فيُجذب بسحب يميناً (dx موجب)، وفي LTR التالي يميناً
     * فيُجذب بسحب يساراً (dx سالب)؛ والسابق عكس ذلك تماماً.
     */
    private static void testLogicalDirection() {
        checkNear(SwipeNavLogic.logicalDx(80, true), 80, "RTL موجب");
        checkNear(SwipeNavLogic.logicalDx(80, false), -80, "LTR موجب");
        checkEq(SwipeNavLogic.deltaFor(80, true), 1, "RTL يميناً تالٍ");
        checkEq(SwipeNavLogic.deltaFor(-80, true), -1, "RTL يساراً سابق");
        checkEq(SwipeNavLogic.deltaFor(-80, false), 1, "LTR يساراً تالٍ");
        checkEq(SwipeNavLogic.deltaFor(80, false), -1, "LTR يميناً سابق");
        checkEq(SwipeNavLogic.deltaFor(0, true), 0, "بلا إزاحة");
        // اختيار التالي/السابق من قسم وسطي في الاتجاهين
        checkEq(SwipeNavLogic.targetFor("focus", 30, true), "assistant", "RTL من التركيز للتالي");
        checkEq(SwipeNavLogic.targetFor("focus", -30, true), "tasks", "RTL من التركيز للسابق");
        checkEq(SwipeNavLogic.targetFor("focus", -30, false), "assistant", "LTR من التركيز للتالي");
        checkEq(SwipeNavLogic.targetFor("focus", 30, false), "tasks", "LTR من التركيز للسابق");
        checkEq(SwipeNavLogic.targetFor("focus", 0, true), null, "هدف بلا إزاحة");
        checkEq(SwipeNavLogic.targetFor("nope", 30, true), null, "هدف لقسم فاسد");
    }

    /** بدء السحب: مسافة وغلبة أفقية؛ وعمودي غالب يُلغي. */
    private static void testEngageAndVerticalCancel() {
        check(!SwipeNavLogic.shouldEngage(10, 0), "أقصر من البدء");
        check(
                !SwipeNavLogic.shouldEngage(SwipeNavLogic.ENGAGE_DISTANCE_DP - 1, 0),
                "تحت عتبة البدء بقليل");
        check(SwipeNavLogic.shouldEngage(SwipeNavLogic.ENGAGE_DISTANCE_DP, 0), "عند عتبة البدء");
        check(SwipeNavLogic.shouldEngage(-30, 10), "أفقي غالب يساراً");
        check(!SwipeNavLogic.shouldEngage(30, 25), "قطري متردد لا يبدأ");
        check(!SwipeNavLogic.shouldEngage(0, 60), "عمودي لا يبدأ");
        check(SwipeNavLogic.verticalDominant(5, 40), "تمرير عمودي يُلغي");
        check(SwipeNavLogic.verticalDominant(-20, -25), "عمودي غالب صعوداً يُلغي");
        check(!SwipeNavLogic.verticalDominant(60, 20), "أفقي غالب لا يُلغى");
        check(!SwipeNavLogic.verticalDominant(2, 10), "اهتزاز صغير لا يُلغي بعد");
    }

    /** قرار الإفلات: مسافة، أو قذف سريع، وردّ عكسي يُلغي. */
    private static void testDecideThresholds() {
        float commit = SwipeNavLogic.COMMIT_DISTANCE_DP;
        // مسافة كاملة وحدها تكفي في الاتجاهين المنطقيين
        checkEq(
                SwipeNavLogic.decide("tasks", commit, 0, 0, true),
                "focus",
                "RTL مسافة كاملة للتالي");
        checkEq(
                SwipeNavLogic.decide("tasks", -commit, 0, 0, false),
                "focus",
                "LTR مسافة كاملة للتالي");
        checkEq(
                SwipeNavLogic.decide("focus", -commit, 10, 0, true),
                "tasks",
                "RTL مسافة كاملة للسابق");
        // تحت المسافة بلا قذف: بقاء
        checkEq(SwipeNavLogic.decide("tasks", commit - 1, 0, 0, true), null, "تحت عتبة المسافة");
        checkEq(SwipeNavLogic.decide("tasks", 20, 0, 900, true), null, "قذف بلا مسافة دنيا");
        // قذف سريع بنفس الاتجاه مع مسافة أقصر: تنقّل
        checkEq(
                SwipeNavLogic.decide(
                        "tasks",
                        SwipeNavLogic.FLING_MIN_DISTANCE_DP,
                        0,
                        SwipeNavLogic.FLING_MIN_VELOCITY_DPS,
                        true),
                "focus",
                "قذف عند العتبتين");
        checkEq(SwipeNavLogic.decide("tasks", 50, 0, 449, true), null, "قذف أبطأ من العتبة");
        checkEq(
                SwipeNavLogic.decide("assistant", -50, 0, -900, false),
                "stats",
                "LTR قذف يساراً للتالي");
        // ردّ قوي عكس السحب عند الإفلات: تراجع لا تنقّل
        checkEq(SwipeNavLogic.decide("tasks", 100, 0, -900, true), null, "ردّ عكسي يُلغي");
        // غلبة عمودية عند الإفلات تمنع رغم المسافة
        checkEq(
                SwipeNavLogic.decide("tasks", 100, 90, 0, true),
                null,
                "قطري عمودي الغلبة عند الإفلات");
        checkEq(SwipeNavLogic.decide("tasks", 100, 60, 0, true), "focus", "أفقي غالب عند الإفلات");
        checkEq(SwipeNavLogic.decide("nope", 100, 0, 0, true), null, "قسم فاسد لا يتنقل");
        checkEq(SwipeNavLogic.decide(null, 100, 0, 0, true), null, "قسم فارغ لا يتنقل");
    }

    /** الطرفان حدّان صلبان: لا التفاف من الأول للأخير أو عكسه. */
    private static void testEdgesNoWrap() {
        checkEq(
                SwipeNavLogic.decide("tasks", -120, 0, -900, true),
                null,
                "RTL قبل الأول لا التفاف");
        checkEq(SwipeNavLogic.decide("tasks", 120, 0, 900, false), null, "LTR قبل الأول لا التفاف");
        checkEq(SwipeNavLogic.decide("stats", 120, 0, 900, true), null, "RTL بعد الأخير لا التفاف");
        checkEq(
                SwipeNavLogic.decide("stats", -120, 0, -900, false),
                null,
                "LTR بعد الأخير لا التفاف");
        checkEq(SwipeNavLogic.targetFor("tasks", -30, true), null, "مؤشر قبل الأول فارغ");
        checkEq(SwipeNavLogic.targetFor("stats", 30, true), null, "مؤشر بعد الأخير فارغ");
        // ومن الطرف نحو الداخل يعمل كالمعتاد
        checkEq(
                SwipeNavLogic.decide("stats", -120, 0, 0, true),
                "assistant",
                "RTL من الأخير للسابق");
        checkEq(SwipeNavLogic.decide("tasks", 120, 0, 0, true), "focus", "RTL من الأول للتالي");
    }

    /** إزاحة مرئية مخففة بسقف، ومقاومة أشد عند الطرف. */
    private static void testTranslationAndProgress() {
        checkNear(SwipeNavLogic.translationDp("focus", 100, true), 35f, "تتبع مخفف");
        checkNear(
                SwipeNavLogic.translationDp("focus", 1000, true),
                SwipeNavLogic.MAX_TRANSLATION_DP,
                "سقف الإزاحة");
        checkNear(
                SwipeNavLogic.translationDp("focus", -1000, true),
                -SwipeNavLogic.MAX_TRANSLATION_DP,
                "سقف الإزاحة يساراً");
        checkNear(
                SwipeNavLogic.translationDp("tasks", -1000, true),
                -SwipeNavLogic.EDGE_TRANSLATION_DP,
                "مقاومة طرف أول");
        checkNear(
                SwipeNavLogic.translationDp("stats", 1000, true),
                SwipeNavLogic.EDGE_TRANSLATION_DP,
                "مقاومة طرف أخير");
        check(
                SwipeNavLogic.translationDp("tasks", -100, true)
                        > SwipeNavLogic.translationDp("focus", -100, true),
                "الطرف يقاوم أكثر من الوسط");
        checkNear(SwipeNavLogic.progress(0), 0f, "تقدم صفر");
        checkNear(
                SwipeNavLogic.progress(SwipeNavLogic.COMMIT_DISTANCE_DP),
                1f,
                "تقدم كامل عند العتبة");
        checkNear(SwipeNavLogic.progress(1000), 1f, "تقدم لا يتجاوز");
        check(
                SwipeNavLogic.progress(36) > 0.4f && SwipeNavLogic.progress(36) < 0.6f,
                "تقدم منتصف الطريق");
    }

    /** مواصفة Intent الكلام: عقد نظامي حرفي لكل هدف. */
    private static void testSpeechSpec() {
        SpeechInputLogic.Spec task = SpeechInputLogic.buildSpec("ar", SpeechInputLogic.TARGET_TASK);
        checkEq(task.action, "android.speech.action.RECOGNIZE_SPEECH", "فعل التعرف النظامي");
        checkEq(task.languageModel, "free_form", "نموذج حر");
        checkEq(task.language, "ar", "لغة مهمة عربية");
        checkEq(task.languagePreference, "ar", "تفضيل لغة المهمة");
        checkEq(task.promptKey, "قل مهمتك… مثال: اجتماع بكرة خمسة مساءً", "توجيه المهمة");
        checkEq(task.maxResults, 3, "بدائل قصوى");
        check(!task.partialResults, "لا نتائج جزئية");
        checkEq(
                SpeechInputLogic.buildSpec("en", SpeechInputLogic.TARGET_SEARCH).promptKey,
                "قل كلمة البحث…",
                "توجيه البحث");
        checkEq(
                SpeechInputLogic.buildSpec("en", SpeechInputLogic.TARGET_ASSISTANT).promptKey,
                "قل رسالتك…",
                "توجيه المساعد");
        checkEq(
                SpeechInputLogic.buildSpec("en", 99).promptKey,
                task.promptKey,
                "هدف فاسد يرجع للمهمة");
        checkEq(
                SpeechInputLogic.descriptionKey(SpeechInputLogic.TARGET_TASK),
                "إدخال صوتي",
                "وصف ميكروفون المهمة");
        checkEq(
                SpeechInputLogic.descriptionKey(SpeechInputLogic.TARGET_SEARCH),
                "إدخال صوتي للبحث",
                "وصف ميكروفون البحث");
        checkEq(
                SpeechInputLogic.descriptionKey(SpeechInputLogic.TARGET_ASSISTANT),
                "إدخال صوتي للرسالة",
                "وصف ميكروفون المساعد");
        // مفاتيح الإضافات تطابق RecognizerIntent حرفياً
        checkEq(
                SpeechInputLogic.EXTRA_LANGUAGE_MODEL,
                "android.speech.extra.LANGUAGE_MODEL",
                "مفتاح النموذج");
        checkEq(SpeechInputLogic.EXTRA_LANGUAGE, "android.speech.extra.LANGUAGE", "مفتاح اللغة");
        checkEq(
                SpeechInputLogic.EXTRA_LANGUAGE_PREFERENCE,
                "android.speech.extra.LANGUAGE_PREFERENCE",
                "مفتاح تفضيل اللغة");
        checkEq(SpeechInputLogic.EXTRA_PROMPT, "android.speech.extra.PROMPT", "مفتاح التوجيه");
        checkEq(
                SpeechInputLogic.EXTRA_MAX_RESULTS,
                "android.speech.extra.MAX_RESULTS",
                "مفتاح البدائل");
        checkEq(
                SpeechInputLogic.EXTRA_PARTIAL_RESULTS,
                "android.speech.extra.PARTIAL_RESULTS",
                "مفتاح الجزئي");
        checkEq(SpeechInputLogic.EXTRA_RESULTS, "android.speech.extra.RESULTS", "مفتاح النتائج");
    }

    /** لغة الكلام من لغة الواجهة: الست مدعومة والفاسد للعربية. */
    private static void testSpeechLanguage() {
        for (String lang : new String[] {"ar", "en", "fr", "es", "tr", "ur"}) {
            checkEq(SpeechInputLogic.languageTag(lang), lang, "لغة مدعومة " + lang);
            checkEq(
                    SpeechInputLogic.buildSpec(lang, SpeechInputLogic.TARGET_ASSISTANT).language,
                    lang,
                    "مواصفة بلغة " + lang);
        }
        checkEq(SpeechInputLogic.languageTag("ar-EG"), "ar", "منطقة عربية تُختصر");
        checkEq(SpeechInputLogic.languageTag("EN_us"), "en", "حالة وشرطة سفلية تُطبَّع");
        checkEq(SpeechInputLogic.languageTag("de"), "ar", "غير مدعومة ترجع للعربية");
        checkEq(SpeechInputLogic.languageTag(null), "ar", "فارغة ترجع للعربية");
        checkEq(SpeechInputLogic.languageTag("  "), "ar", "مسافات ترجع للعربية");
        checkEq(SpeechInputLogic.languageTag(""), "ar", "خالية ترجع للعربية");
    }

    /** اختيار أول بديل صالح من نتائج الخدمة. */
    private static void testPickTranscript() {
        checkEq(
                SpeechInputLogic.pickTranscript(Arrays.asList("اجتماع بكرة", "اجتماع بكرا")),
                "اجتماع بكرة",
                "أول بديل");
        checkEq(
                SpeechInputLogic.pickTranscript(Arrays.asList("", "  ", "  نص صالح  ")),
                "نص صالح",
                "تخطي الفارغ وقص الأطراف");
        checkEq(
                SpeechInputLogic.pickTranscript(Arrays.asList(null, "ثانٍ")),
                "ثانٍ",
                "تخطي الفارغ القيمي");
        checkEq(
                SpeechInputLogic.pickTranscript(Collections.<String>emptyList()),
                null,
                "قائمة خالية");
        checkEq(SpeechInputLogic.pickTranscript(null), null, "قائمة فارغة القيمة");
        checkEq(SpeechInputLogic.pickTranscript(Arrays.asList("", " ")), null, "كلها فارغة");
    }

    /**
     * الدمج في الحقل: حفظ المكتوب، مسافة عند الحاجة فقط، استبدال التحديد، ومؤشر بعد المنطوق
     * للمراجعة/التعديل.
     */
    private static void testMergeTranscript() {
        SpeechInputLogic.Merge empty = SpeechInputLogic.mergeTranscript("", "اجتماع بكرة", 0, 0);
        checkEq(empty.text, "اجتماع بكرة", "إدراج في فارغ");
        checkEq(empty.cursor, "اجتماع بكرة".length(), "مؤشر بعد المنطوق");
        SpeechInputLogic.Merge append = SpeechInputLogic.mergeTranscript("تذكير", "بالدواء", 5, 5);
        checkEq(append.text, "تذكير بالدواء", "إلحاق بمسافة فاصلة");
        SpeechInputLogic.Merge spaced = SpeechInputLogic.mergeTranscript("تذكير ", "بالدواء", 6, 6);
        checkEq(spaced.text, "تذكير بالدواء", "لا مسافة مزدوجة");
        SpeechInputLogic.Merge middle = SpeechInputLogic.mergeTranscript("قبل بعد", "وسط", 3, 3);
        checkEq(middle.text, "قبل وسط بعد", "إدراج وسطاً بمسافتين");
        checkEq(middle.cursor, "قبل وسط".length(), "مؤشر بعد وسط المدرج");
        SpeechInputLogic.Merge punct = SpeechInputLogic.mergeTranscript("مرحبا.", "أهلاً", 6, 6);
        checkEq(punct.text, "مرحبا. أهلاً", "بعد ترقيم مسافة");
        SpeechInputLogic.Merge beforePunct =
                SpeechInputLogic.mergeTranscript("مرحبا.", "أهلاً", 5, 5);
        checkEq(beforePunct.text, "مرحبا أهلاً.", "قبل ترقيم ملتصق بلا مسافة زائدة");
        SpeechInputLogic.Merge replace =
                SpeechInputLogic.mergeTranscript("اجتماع الاثنين", "الثلاثاء", 7, 14);
        checkEq(replace.text, "اجتماع الثلاثاء", "استبدال التحديد");
        SpeechInputLogic.Merge noCursor =
                SpeechInputLogic.mergeTranscript("مسودة", "تكملة", -1, -1);
        checkEq(noCursor.text, "مسودة تكملة", "بلا مؤشر يلحق بالنهاية");
        SpeechInputLogic.Merge blank = SpeechInputLogic.mergeTranscript("كما هو", "  ", 2, 2);
        checkEq(blank.text, "كما هو", "منطوق فارغ لا يغيّر");
        SpeechInputLogic.Merge nulls = SpeechInputLogic.mergeTranscript(null, "نص", 99, -99);
        checkEq(nulls.text, "نص", "حدود فاسدة تُضبط");
        SpeechInputLogic.Merge reversed = SpeechInputLogic.mergeTranscript("أ ب ج", "س", 4, 2);
        check(
                reversed.text.contains("س")
                        && reversed.cursor >= 0
                        && reversed.cursor <= reversed.text.length(),
                "تحديد معكوس آمن");
    }
}
