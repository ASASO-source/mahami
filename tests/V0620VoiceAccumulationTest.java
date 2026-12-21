import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.SpeechInputLogic.Dictation;
import io.github.asaso.mahami.SpeechInputLogic.SegmentCollector;
import io.github.asaso.mahami.VoiceLifecycleLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لتجميع كلام الميكروفون 0.6.20: بعد وقفة صمت وإكمال الكلام كان النص يبدأ من الصفر
 * ويستبدل ما قبل الصمت رغم بقاء الاستماع اليدوي، لأن حدّ المقطع لا يصل دائماً بنتيجة/خطأ يغلقانه:
 * خدمة تُبقي محاولة الاستماع نفسها مفتوحة بمهلات الصمت القصوى ثم تبدأ فرضية جزئية جديدة، أو تعيد
 * ضبط فرضيتها بصمت.
 *
 * <p>المحاكاة هنا تقود SegmentCollector كما يقوده VoiceRecognizer: جزئيات حية، حدّ مقطع عند انتهاء
 * الكلام/بدء كلام ثانٍ، نتائج مقطع، خطأ صمت يثبّت الحي، وإعادة ضبط صامتة بتوقيت رتيب. الثابت في كل
 * خطوة: المعروض/المسلَّم هو المجمّع الكامل من أول ضغطة حتى الإيقاف اليدوي، بلا استبدال وبلا تكرار
 * وصلة وبلا حذف كلمات جديدة.
 *
 * <p>حدود صريحة: لا جهاز هنا، فلا يُختبر سلوك خدمة سامسونج/جوجل الفعلي؛ يُختبر منطق التجميع وربط
 * المحرك بمصدره. التشغيل من جذر المشروع: toolchain/jdk/bin/javac -encoding UTF-8 -d
 * /tmp/mahami-test \ app/src/io/github/asaso/mahami/SpeechInputLogic.java \
 * app/src/io/github/asaso/mahami/VoiceLifecycleLogic.java \ tests/V0620VoiceAccumulationTest.java
 * toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp /tmp/mahami-test V0620VoiceAccumulationTest
 */
public class V0620VoiceAccumulationTest {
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

    public static void main(String[] args) throws Exception {
        testCanonicalPauseBoundary();
        testCanonicalPauseSilentReset();
        testCanonicalPauseSegmentResult();
        testManySegmentsMixedBoundaries();
        testPartialSelfCorrection();
        testFinalCorrectionAfterBoundary();
        testTailRedeliveryAndOverlap();
        testDisjointFinalKeepsLive();
        testIntentionalRepeatAndNewWords();
        testEmptyBoundaryAndReset();
        testDictationFieldIntegration();
        testPreservedLanguageAndSilenceSafety();
        testRecognizerSourceWiring();
        System.out.println("V0620VoiceAccumulationTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * الحالة المؤكدة حرفياً: «اجتماع بكرة» صمت «الساعة خمسة» داخل المحاولة نفسها (انتهاء كلام ثم
     * جزئيات مقطع تالٍ بلا نتيجة مقطع بينهما).
     */
    private static void testCanonicalPauseBoundary() {
        SegmentCollector collector = new SegmentCollector();
        checkEq(collector.updatePartial("اجتماع", 1_000L), "اجتماع", "جزئي قبل الوقفة 1");
        checkEq(collector.updatePartial("اجتماع بكرة", 1_400L), "اجتماع بكرة", "جزئي قبل الوقفة 2");
        // وقفة صمت: انتهاء كلام المقطع يغلقه، والعرض
        // يبقى النص الكامل أثناء الانتظار.
        checkEq(collector.markSegmentBoundary(), "اجتماع بكرة", "حدّ مقطع لا يغيّر المعروض");
        check(collector.isLiveClosed(), "حي مغلق بعد الوقفة");
        checkEq(
                collector.updatePartial("الساعة", 6_000L),
                "اجتماع بكرة الساعة",
                "أول جزئي بعد الصمت يُلحق لا يستبدل");
        checkEq(
                collector.updatePartial("الساعة خمسة", 6_400L),
                "اجتماع بكرة الساعة خمسة",
                "جزئي حي يعرض المجمّع كاملاً دائماً");
        checkEq(
                collector.commitSegment("الساعة خمسة"),
                "اجتماع بكرة الساعة خمسة",
                "نهائي مقطع بعد وقفة يكمل السابق");
        checkEq(
                collector.commitLivePartial(),
                "اجتماع بكرة الساعة خمسة",
                "إيقاف يدوي يسلّم النص المتسلسل كاملاً");
    }

    /** إعادة ضبط صامتة: لا انتهاء كلام ولا نتيجة ولا خطأ، فقط فجوة صمت ثم فرضية منفصلة من الصفر. */
    private static void testCanonicalPauseSilentReset() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع", 1_000L);
        collector.updatePartial("اجتماع بكرة", 1_400L);
        checkEq(
                collector.updatePartial("الساعة", 5_000L),
                "اجتماع بكرة الساعة",
                "إعادة ضبط صامتة بعد وقفة تُلحق");
        checkEq(
                collector.updatePartial("الساعة خمسة", 5_400L),
                "اجتماع بكرة الساعة خمسة",
                "إكمال بعد إعادة ضبط يعرض الكل");
        checkEq(
                collector.commitLivePartial(),
                "اجتماع بكرة الساعة خمسة",
                "اعتماد نهائي بعد إعادة ضبط كامل");
        // فجوة أقصر من حدّ الوقفة مع انفصال: تصحيح
        // سريع أثناء الكلام، يستبدل ولا يلحق.
        SegmentCollector rapid = new SegmentCollector();
        rapid.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(
                rapid.updatePartial("الساعة خمسة", 1_300L),
                "الساعة خمسة",
                "انفصال سريع بلا وقفة تصحيح لا مقطع جديد");
        check(
                SpeechInputLogic.PARTIAL_RESET_GAP_MS > 0
                        && SpeechInputLogic.PARTIAL_RESET_GAP_MS <= 2_000L,
                "حدّ فجوة إعادة ضبط معقول");
    }

    /** المسار القديم السليم يبقى: نتيجة مقطع ثم إعادة. */
    private static void testCanonicalPauseSegmentResult() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(collector.commitSegment("اجتماع بكرة"), "اجتماع بكرة", "نتيجة مقطع أول تثبّت");
        checkEq(
                collector.updatePartial("الساعة", 6_000L),
                "اجتماع بكرة الساعة",
                "جزئي بعد إعادة استماع يلحق بالمثبّت");
        checkEq(
                collector.updatePartial("الساعة خمسة", 6_400L),
                "اجتماع بكرة الساعة خمسة",
                "مجمّع كامل بعد إعادة استماع");
        // خطأ صمت/مهلة يثبّت الحي قبل إعادة الاستماع.
        SegmentCollector timedOut = new SegmentCollector();
        timedOut.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(timedOut.commitLivePartial(), "اجتماع بكرة", "مهلة صمت تثبّت الحي");
        checkEq(
                timedOut.updatePartial("الساعة خمسة", 6_000L),
                "اجتماع بكرة الساعة خمسة",
                "إكمال بعد مهلة صمت يلحق");
    }

    /** مقاطع كثيرة بحدود مختلطة الأنواع في جلسة واحدة. */
    private static void testManySegmentsMixedBoundaries() {
        SegmentCollector collector = new SegmentCollector();
        long now = 0L;
        collector.updatePartial("اشتري خبزاً", now += 400L);
        collector.markSegmentBoundary(); // انتهاء كلام
        checkEq(
                collector.updatePartial("وحليباً", now += 5_000L),
                "اشتري خبزاً وحليباً",
                "مقطع ثانٍ بعد حدّ صريح");
        collector.commitSegment("وحليباً وبيضاً");
        checkEq(
                collector.fullText(),
                "اشتري خبزاً وحليباً وبيضاً",
                "نهائي مقطع ثانٍ مصححاً فوق الأول");
        // إعادة ضبط صامتة لمقطع ثالث.
        checkEq(
                collector.updatePartial("قبل", now += 6_000L),
                "اشتري خبزاً وحليباً وبيضاً قبل",
                "مقطع ثالث بإعادة ضبط صامتة");
        checkEq(
                collector.updatePartial("قبل المساء", now += 400L),
                "اشتري خبزاً وحليباً وبيضاً قبل المساء",
                "جزئي ثالث يعرض الكل");
        collector.commitLivePartial(); // خطأ/مهلة/إعادة
        checkEq(
                collector.updatePartial("وعد إلى البيت", now += 5_000L),
                "اشتري خبزاً وحليباً وبيضاً قبل المساء" + " وعد إلى البيت",
                "مقطع رابع بعد تثبيت حي");
        checkEq(
                collector.commitSegment("وعد إلى البيت مباشرة"),
                "اشتري خبزاً وحليباً وبيضاً قبل المساء" + " وعد إلى البيت مباشرة",
                "اعتماد نهائي متسلسل من أول ضغطة");
    }

    /** جزئي يصحح نفسه داخل مقطعه: استبدال لا إلحاق. */
    private static void testPartialSelfCorrection() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع", 1_000L);
        collector.updatePartial("اجتماع بكرة", 1_400L);
        checkEq(
                collector.updatePartial("اجتماع غداً", 1_800L),
                "اجتماع غداً",
                "تصحيح ذيل يستبدل داخل المقطع");
        checkEq(
                collector.updatePartial("اجتماع غداً الساعة خمسة", 2_200L),
                "اجتماع غداً الساعة خمسة",
                "إكمال بعد تصحيح بلا تكرار");
        // تصحيح أول كلمة سريعاً: كلمات مواضع مشتركة.
        SegmentCollector firstWord = new SegmentCollector();
        firstWord.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(firstWord.updatePartial("لقاء بكرة", 1_400L), "لقاء بكرة", "تصحيح أول كلمة يستبدل");
        // تصحيح قريب بعد فجوة أطول ما زال تصحيحاً:
        // قرابة الكلمات تمنع عدّه مقطعاً جديداً.
        SegmentCollector slow = new SegmentCollector();
        slow.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(
                slow.updatePartial("اجتماع غداً", 5_000L),
                "اجتماع غداً",
                "تصحيح قريب بعد فجوة لا يلحق بنفسه");
        checkEq(
                slow.updatePartial("لقاء غداً", 9_000L),
                "لقاء غداً",
                "تصحيح أول كلمة بعد فجوة بمواضع مشتركة");
        // انكماش فرضية ثم إكمالها.
        SegmentCollector shrink = new SegmentCollector();
        shrink.updatePartial("الساعة خمسة مساءً", 1_000L);
        checkEq(shrink.updatePartial("الساعة خمسة", 1_400L), "الساعة خمسة", "انكماش جزئي يستبدل");
        checkEq(shrink.commitSegment("الساعة ستة مساءً"), "الساعة ستة مساءً", "نهائي يصحح جزئيه");
    }

    /**
     * نهائي المقطع المغلق يصحّحه، وجزئي تراكمي بعد حدّ يكمله، وجزئي مقطع جديد يبدأ كسابقه يُلحق.
     */
    private static void testFinalCorrectionAfterBoundary() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع بكرة", 1_000L);
        collector.markSegmentBoundary();
        checkEq(
                collector.commitSegment("اجتماع غداً"),
                "اجتماع غداً",
                "نهائي بعد حدّ يصحح مقطعه لا يلحق به");
        SegmentCollector cumulative = new SegmentCollector();
        cumulative.updatePartial("اجتماع بكرة", 1_000L);
        cumulative.markSegmentBoundary();
        checkEq(
                cumulative.updatePartial("اجتماع بكرة الساعة خمسة", 6_000L),
                "اجتماع بكرة الساعة خمسة",
                "تراكمي بعد حدّ يكمل بلا تكرار أوله");
        checkEq(
                cumulative.updatePartial("اجتماع بكرة الساعة ستة", 6_400L),
                "اجتماع بكرة الساعة ستة",
                "تصحيح بعد تراكمي داخل المقطع المفتوح");
        // كلام جديد بعد وقفة يبدأ بنفس الكلمة: حدّ
        // صريح يعني إلحاقاً ولو تشابه البدء، بلا حذف.
        SegmentCollector repeatedStart = new SegmentCollector();
        repeatedStart.updatePartial("اجتماع بكرة", 1_000L);
        repeatedStart.markSegmentBoundary();
        checkEq(
                repeatedStart.updatePartial("اجتماع غداً", 6_000L),
                "اجتماع بكرة اجتماع غداً",
                "مقطع جديد ببدء مشابه بعد حدّ لا يحذف السابق");
    }

    /** إعادة تسليم ذيل وتداخل وصلة: مرة واحدة فقط. */
    private static void testTailRedeliveryAndOverlap() {
        SegmentCollector collector = new SegmentCollector();
        collector.commitSegment("اذهب إلى السوق");
        checkEq(
                collector.updatePartial("إلى السوق", 5_000L),
                "اذهب إلى السوق",
                "جزئي ذيل معاد لا يظهر مكرراً");
        checkEq(
                collector.updatePartial("إلى السوق غداً", 5_400L),
                "اذهب إلى السوق غداً",
                "ذيل معاد مع جديد يدمج مرة واحدة");
        checkEq(
                collector.commitSegment("إلى السوق غداً صباحاً"),
                "اذهب إلى السوق غداً صباحاً",
                "نهائي متداخل يثبّت مرة واحدة");
        // إعادة تسليم المقطع الأخير كاملاً بعد وقفة.
        SegmentCollector redelivered = new SegmentCollector();
        redelivered.updatePartial("اجتماع بكرة", 1_000L);
        redelivered.markSegmentBoundary();
        checkEq(
                redelivered.updatePartial("اجتماع بكرة", 6_000L),
                "اجتماع بكرة",
                "إعادة تسليم بعد حدّ لا تكرر النص");
        checkEq(redelivered.commitSegment("اجتماع بكرة"), "اجتماع بكرة", "نهائي معاد لا يكرر");
        // تداخل كلمتين فأكثر عند وصلة مقطع جديد.
        checkEq(
                SpeechInputLogic.mergeSegmentText("اجتماع بكرة الساعة", "بكرة الساعة خمسة"),
                "اجتماع بكرة الساعة خمسة",
                "تداخل وصلتين يدمج مرة واحدة");
    }

    /** نهائي منفصل عن الحي لا يرمي كلام ما قبل الوقفة. */
    private static void testDisjointFinalKeepsLive() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(
                collector.commitSegment("الساعة خمسة"),
                "اجتماع بكرة الساعة خمسة",
                "نهائي مقطع تالٍ وحده يلحق بالحي السابق");
        SegmentCollector closed = new SegmentCollector();
        closed.updatePartial("اجتماع بكرة", 1_000L);
        closed.markSegmentBoundary();
        checkEq(
                closed.commitSegment("الساعة خمسة"),
                "اجتماع بكرة الساعة خمسة",
                "نهائي منفصل بعد حدّ يلحق بالمغلق");
        // نهائي فارغ بعد حدّ يثبّت المغلق كما هو.
        SegmentCollector emptyFinal = new SegmentCollector();
        emptyFinal.updatePartial("اجتماع بكرة", 1_000L);
        emptyFinal.markSegmentBoundary();
        checkEq(emptyFinal.commitSegment(""), "اجتماع بكرة", "نهائي فارغ يثبّت المغلق بلا فقدان");
        checkEq(
                emptyFinal.updatePartial("الساعة خمسة", 6_000L),
                "اجتماع بكرة الساعة خمسة",
                "إكمال بعد نهائي فارغ يلحق");
    }

    /** تكرار مقصود وكلمات جديدة عند الوصلة لا تُحذف. */
    private static void testIntentionalRepeatAndNewWords() {
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("قل نعم", 1_000L);
        collector.markSegmentBoundary();
        checkEq(
                collector.updatePartial("نعم أكيد", 6_000L),
                "قل نعم نعم أكيد",
                "تكرار كلمة عبر وقفة مقصود يبقى");
        checkEq(
                SpeechInputLogic.mergeSegmentText("قل نعم", "نعم أكيد"),
                "قل نعم نعم أكيد",
                "تداخل كلمة واحدة لا يحذف جديداً");
        SegmentCollector words = new SegmentCollector();
        words.updatePartial("اجتماع بكرة", 1_000L);
        words.markSegmentBoundary();
        checkEq(
                words.updatePartial("بكرة الساعة خمسة", 6_000L),
                "اجتماع بكرة بكرة الساعة خمسة",
                "كلمات جديدة بعد وقفة لا تحذف ولو تكررت كلمة");
    }

    /** فارغ وحدّ مكرر وتصفير جلسة لا يكسرون التجميع. */
    private static void testEmptyBoundaryAndReset() {
        SegmentCollector collector = new SegmentCollector();
        checkEq(collector.markSegmentBoundary(), "", "حدّ بلا حي آمن");
        collector.updatePartial("اجتماع بكرة", 1_000L);
        collector.markSegmentBoundary();
        collector.markSegmentBoundary();
        checkEq(collector.updatePartial("", 6_000L), "اجتماع بكرة", "جزئي فارغ بعد حدّ لا يمحو");
        checkEq(collector.updatePartial(null, 6_100L), "اجتماع بكرة", "جزئي غائب بعد حدّ لا يمحو");
        check(collector.isLiveClosed(), "فارغ لا يفتح مقطعاً مغلقاً");
        checkEq(
                collector.updatePartial("الساعة خمسة", 6_400L),
                "اجتماع بكرة الساعة خمسة",
                "إكمال بعد فارغ وحدّ مكرر يلحق");
        collector.reset();
        check(collector.isEmpty() && !collector.isLiveClosed(), "تصفير يزيل حدّاً وتوقيتاً");
        checkEq(
                collector.updatePartial("الساعة خمسة", 6_800L),
                "الساعة خمسة",
                "جلسة جديدة لا تلحق بجلسة سابقة");
        // ساعة راجعة/غياب توقيت: لا إعادة ضبط مخترعة.
        SegmentCollector untimed = new SegmentCollector();
        untimed.updatePartial("اجتماع بكرة");
        checkEq(
                untimed.updatePartial("الساعة خمسة"),
                "الساعة خمسة",
                "بلا توقيت ولا حدّ يبقى الاستبدال القديم");
    }

    /**
     * تكامل حقل الإملاء: onPartial بالمجمّع الكامل والنهائي الكامل يدرجان حول المكتوب دون فقدانه.
     */
    private static void testDictationFieldIntegration() {
        Dictation dictation = new Dictation("مهمة:", 5, 5);
        SegmentCollector collector = new SegmentCollector();
        collector.updatePartial("اجتماع بكرة", 1_000L);
        checkEq(
                dictation.updatePartial(collector.fullText()).text,
                "مهمة: اجتماع بكرة",
                "حقل يعرض قبل الوقفة");
        collector.markSegmentBoundary();
        String gathered = collector.updatePartial("الساعة خمسة", 6_000L);
        checkEq(
                dictation.updatePartial(gathered).text,
                "مهمة: اجتماع بكرة الساعة خمسة",
                "حقل يعرض المجمّع كاملاً بعد الوقفة");
        checkEq(
                dictation.commitFinal(collector.commitLivePartial()).text,
                "مهمة: اجتماع بكرة الساعة خمسة",
                "اعتماد نهائي في الحقل كامل متسلسل");
    }

    /** بدائل لغة وحدّ أمان صمت وإعادة شبكة لم تنكسر. */
    private static void testPreservedLanguageAndSilenceSafety() {
        checkEq(
                SpeechInputLogic.attemptPlan(
                                "ar", "ar-YE", VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE)
                        .toString(),
                "[ar/online, ar-SA/online, ar-EG/online," + " ar-YE/online, <unspecified>/online]",
                "بدائل لغة محفوظة");
        checkEq(VoiceLifecycleLogic.SILENCE_SAFETY_TIMEOUT_MS, 120_000L, "حدّ أمان صمت محفوظ");
        check(
                VoiceLifecycleLogic.decideAfterSegmentEnd(6, true, 0).isRestart(),
                "نهاية مقطع صمت تعيد الاستماع");
        check(
                VoiceLifecycleLogic.decideEstablishedFailure(
                                2, 0, true, VoiceLifecycleLogic.Connectivity.ONLINE_VALIDATED)
                        .isRestart(),
                "إعادة شبكة مؤسسة محفوظة");
        check(
                SpeechInputLogic.MANUAL_COMPLETE_SILENCE_MS
                        >= VoiceLifecycleLogic.SILENCE_SAFETY_TIMEOUT_MS,
                "مهلات صمت يدوية قصوى محفوظة");
    }

    private static String readProjectFile(String relative) throws Exception {
        File file = new File(relative);
        if (!file.isFile()) {
            file = new File("workspace/android-tasks-app/" + relative);
        }
        check(file.isFile(), "ملف مشروع موجود: " + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** ربط المحرك الفعلي بحدود المقاطع والتوقيت. */
    private static void testRecognizerSourceWiring() throws Exception {
        String source = readProjectFile("app/src/io/github/asaso/mahami/VoiceRecognizer.java");
        int beginning = source.indexOf("public void onBeginningOfSpeech()");
        int rms = source.indexOf("public void onRmsChanged", beginning);
        String beginningBlock = source.substring(beginning, rms);
        check(
                beginningBlock.contains("collector.markSegmentBoundary()")
                        && beginningBlock.contains("speechBegunInAttempt"),
                "بدء كلام ثانٍ داخل المحاولة حدّ مقطع");
        int end = source.indexOf("public void onEndOfSpeech()");
        int error = source.indexOf("public void onError(int error)", end);
        String endBlock = source.substring(end, error);
        check(endBlock.contains("collector.markSegmentBoundary()"), "انتهاء كلام يغلق مقطع الحي");
        int partial = source.indexOf("public void onPartialResults(Bundle partialResults)");
        String partialBlock = source.substring(partial);
        check(
                partialBlock.contains("collector.markSegmentBoundary()")
                        && partialBlock.contains("endOfSpeechSeen"),
                "جزئي بعد انتهاء كلام مقطع تالٍ يلحق");
        check(
                partialBlock.contains("collector.updatePartial(text, nowMs())"),
                "جزئي موقّت لكشف إعادة ضبط صامتة");
        check(
                partialBlock.contains("listener.onPartial(gathered)"),
                "onPartial يحمل المجمّع الكامل");
        int retry = source.indexOf("private void scheduleRetry(");
        int finish = source.indexOf("private void finishWithFinal(", retry);
        String retryBlock = source.substring(retry, finish);
        check(
                retryBlock.contains("collector.commitLivePartial()"),
                "أي إعادة استماع تثبّت الحي قبلها");
        check(source.contains("collector.commitSegment(segment)"), "نهائي مقطع يثبّت في المجمّع");
        check(source.contains("speechBegunInAttempt = false"), "بدء كلام يتصفّر كل محاولة جديدة");
    }
}
