import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.SpeechInputLogic.Attempt;
import io.github.asaso.mahami.SpeechInputLogic.FallbackSession;
import io.github.asaso.mahami.SpeechInputLogic.RetryDecision;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لبدائل لغة الكلام 0.6.16: تطبيع الوسوم، سلاسل بدائل اللغات الست والتلقائي ووسم
 * الجهاز بلا تكرار وتنتهي بلا تحديد لغة، أقرب مطابقة من لغات مدعومة مستعلمة، ترتيب خطة المحاولات
 * (offline أولاً ثم نفس الوسم عبر الشبكة ثم البدائل online)، وآلة قرار إعادة المحاولة عند 12/13
 * واستنفادها والإلغاء وبعد جاهزية/ جزئي.
 *
 * <p>حدود صريحة: لا جهاز سامسونج/محاكي هنا، فلا يُختبر SpeechRecognizer فعلي ولا استعلام
 * checkRecognitionSupport ولا بث اللغات القديم؛ يُختبر المنطق الخالص الذي يقود VoiceRecognizer في
 * تلك المسارات كلها.
 */
public class V0616VoiceLanguageFallbackTest {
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

    /** سلسلة بدائل كنص؛ null الأخير يظهر <unspecified>. */
    private static String chainText(String requested, String device) {
        StringBuilder out = new StringBuilder();
        for (String tag : SpeechInputLogic.languageFallbackChain(requested, device)) {
            if (out.length() > 0) out.append(',');
            out.append(tag == null ? "<unspecified>" : tag);
        }
        return out.toString();
    }

    private static String planText(List<Attempt> plan) {
        StringBuilder out = new StringBuilder();
        for (Attempt attempt : plan) {
            if (out.length() > 0) out.append(',');
            out.append(attempt);
        }
        return out.toString();
    }

    public static void main(String[] args) {
        testNormalize();
        testKnownRegionFallbacks();
        testChainsSixLanguages();
        testChainsAutoDeviceAndCorrupt();
        testClosestSupported();
        testAttemptPlanOrder();
        testAttemptPlanSupportedPromotion();
        testRetryWalkAndExhaustion();
        testRetryStopsAfterReadyPartialSpeech();
        testRetryCancelAndNonLanguage();
        System.out.println("V0616VoiceLanguageFallbackTest: " + passed + " فحصاً ناجحاً");
    }

    /** تطبيع صيغ الوسوم ورفض الفاسد أصلاً. */
    private static void testNormalize() {
        checkEq(SpeechInputLogic.normalizeSpeechTag("ar_EG"), "ar-EG", "شرطة سفلية");
        checkEq(SpeechInputLogic.normalizeSpeechTag("AR-eg"), "ar-EG", "حالة أحرف");
        checkEq(SpeechInputLogic.normalizeSpeechTag("EN_us"), "en-US", "إنجليزية أمريكية");
        checkEq(SpeechInputLogic.normalizeSpeechTag("  fr-FR  "), "fr-FR", "مسافات طرفية");
        checkEq(SpeechInputLogic.normalizeSpeechTag("zh-Hans-CN"), "zh-Hans-CN", "خط ومنطقة");
        checkEq(SpeechInputLogic.normalizeSpeechTag("ar-EG-u-nu-latn"), "ar-EG", "امتداد يُهمل");
        checkEq(SpeechInputLogic.normalizeSpeechTag("es-419"), "es-419", "منطقة رقمية");
        checkEq(SpeechInputLogic.normalizeSpeechTag("ar-X"), "ar", "وسم فرعي فاسد يقطع عند اللغة");
        checkEq(
                SpeechInputLogic.normalizeSpeechTag("de-DE"),
                "de-DE",
                "لغة خارج الست تبقى وسماً صالحاً للجهاز");
        checkEq(SpeechInputLogic.normalizeSpeechTag(null), null, "فارغ null");
        checkEq(SpeechInputLogic.normalizeSpeechTag(""), null, "نص فارغ");
        checkEq(SpeechInputLogic.normalizeSpeechTag("   "), null, "مسافات فقط");
        checkEq(SpeechInputLogic.normalizeSpeechTag("123"), null, "أرقام ليست لغة");
        checkEq(SpeechInputLogic.normalizeSpeechTag("a"), null, "حرف واحد");
        checkEq(SpeechInputLogic.normalizeSpeechTag("und"), null, "غير محددة");
        checkEq(SpeechInputLogic.normalizeSpeechTag("arabic"), null, "اسم لغة لا وسم");
    }

    /** بدائل منطقة معروفة لكل لغة من الست. */
    private static void testKnownRegionFallbacks() {
        checkEq(
                SpeechInputLogic.knownRegionFallbacks("ar").toString(),
                "[ar-SA, ar-EG]",
                "عربية سعودية ثم مصرية");
        checkEq(SpeechInputLogic.knownRegionFallbacks("en-US").toString(), "[en-US]", "إنجليزية");
        checkEq(SpeechInputLogic.knownRegionFallbacks("fr").toString(), "[fr-FR]", "فرنسية");
        checkEq(SpeechInputLogic.knownRegionFallbacks("es").toString(), "[es-ES]", "إسبانية");
        checkEq(SpeechInputLogic.knownRegionFallbacks("tr").toString(), "[tr-TR]", "تركية");
        checkEq(SpeechInputLogic.knownRegionFallbacks("ur").toString(), "[ur-PK]", "أردية");
        check(SpeechInputLogic.knownRegionFallbacks("de").isEmpty(), "خارج الست بلا بدائل معروفة");
        check(SpeechInputLogic.knownRegionFallbacks(null).isEmpty(), "فارغ بلا بدائل");
        check(SpeechInputLogic.knownRegionFallbacks("123").isEmpty(), "فاسد بلا بدائل");
    }

    /** سلاسل اللغات الست: مطلوب كاملاً، بدائل منطقة، جهاز، بلا تحديد. */
    private static void testChainsSixLanguages() {
        checkEq(chainText("ar", null), "ar,ar-SA,ar-EG,<unspecified>", "عربية وحدها");
        checkEq(chainText("ar-SA", null), "ar-SA,ar-EG,<unspecified>", "عربية سعودية بلا تكرار");
        checkEq(
                chainText("ar-EG", "ar-YE"),
                "ar-EG,ar-SA,ar-YE,<unspecified>",
                "مصرية ثم سعودية ثم جهاز");
        checkEq(
                chainText("ar_EG", "AR_sa"),
                "ar-EG,ar-SA,<unspecified>",
                "تطبيع وتكرار جهاز مع بديل");
        checkEq(chainText("en", null), "en,en-US,<unspecified>", "إنجليزية وحدها");
        checkEq(chainText("en-GB", "en-GB"), "en-GB,en-US,<unspecified>", "بريطانية ثم أمريكية");
        checkEq(chainText("fr", null), "fr,fr-FR,<unspecified>", "فرنسية");
        checkEq(chainText("fr-CA", "fr-FR"), "fr-CA,fr-FR,<unspecified>", "كندية ثم فرنسا");
        checkEq(chainText("es", null), "es,es-ES,<unspecified>", "إسبانية");
        checkEq(
                chainText("es-419", null),
                "es-419,es-ES,<unspecified>",
                "إسبانية أمريكا اللاتينية");
        checkEq(chainText("tr", null), "tr,tr-TR,<unspecified>", "تركية");
        checkEq(chainText("ur", null), "ur,ur-PK,<unspecified>", "أردية");
        checkEq(chainText("ur-PK", "ur-PK"), "ur-PK,<unspecified>", "أردية باكستانية بلا تكرار");
        checkEq(
                chainText("ar", "en-US"),
                "ar,ar-SA,ar-EG,en-US,<unspecified>",
                "جهاز بلغة أخرى بعد بدائل المطلوبة");
    }

    /** تلقائي/فاسد/غير مدعوم: جهاز ثم بدائل منطقته ثم بلا تحديد. */
    private static void testChainsAutoDeviceAndCorrupt() {
        checkEq(
                chainText(null, "ar-YE"),
                "ar-YE,ar-SA,ar-EG,<unspecified>",
                "تلقائي جهاز عربي يمني");
        checkEq(chainText("", "en-GB"), "en-GB,en-US,<unspecified>", "تلقائي جهاز بريطاني");
        checkEq(chainText(null, "de-DE"), "de-DE,<unspecified>", "تلقائي جهاز خارج الست");
        checkEq(chainText(null, null), "<unspecified>", "تلقائي بلا جهاز: بلا تحديد فقط");
        checkEq(
                chainText("de-DE", "en-US"),
                "en-US,<unspecified>",
                "مطلوب غير مدعوم لا يلوث السلسلة");
        checkEq(chainText("123", "fr-FR"), "fr-FR,<unspecified>", "مطلوب فاسد كتلقائي");
        checkEq(chainText("ar", "123"), "ar,ar-SA,ar-EG,<unspecified>", "جهاز فاسد يُهمل");
        checkEq(chainText("und", "und"), "<unspecified>", "غير محدد في الطرفين");
        // آخر عنصر null فعلاً لا نص بديل.
        List<String> chain = SpeechInputLogic.languageFallbackChain("ar", null);
        check(chain.get(chain.size() - 1) == null, "الأخير null بمعنى بلا تحديد");
    }

    /** أقرب مطابقة: كاملة، ثم منطقة معروفة، ثم نفس اللغة. */
    private static void testClosestSupported() {
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar-EG", Arrays.asList("ar-SA", "ar-EG")),
                "ar-EG",
                "مطابقة كاملة أولاً");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", Arrays.asList("ar-EG", "ar-SA")),
                "ar-SA",
                "منطقة معروفة بترتيبها لا ترتيب القائمة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar-EG", Arrays.asList("ar-SA")),
                "ar-SA",
                "بديل منطقة عند غياب المطلوبة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", Arrays.asList("ar-MA", "ar-EG")),
                "ar-EG",
                "معروفة قبل أي منطقة أخرى");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", Arrays.asList("en-US", "ar-MA")),
                "ar-MA",
                "نفس اللغة بأي منطقة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("en-GB", Arrays.asList("en-AU", "en-US")),
                "en-US",
                "أمريكية قبل أسترالية");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", Arrays.asList("ar")),
                "ar",
                "لغة وحدها مدعومة كما هي");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage(
                        "ar", Arrays.asList("123", "EN_us", "ar_EG")),
                "ar-EG",
                "فاسد يُهمل وتطبيع القائمة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", Arrays.asList("en-US", "fr-FR")),
                null,
                "لا مطابقة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("ar", new ArrayList<String>()),
                null,
                "قائمة فارغة");
        checkEq(SpeechInputLogic.closestSupportedLanguage("ar", null), null, "قائمة غائبة");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage(null, Arrays.asList("ar-SA")),
                null,
                "مطلوب غائب");
        checkEq(
                SpeechInputLogic.closestSupportedLanguage("de-DE", Arrays.asList("de-AT")),
                "de-AT",
                "لغة جهاز خارج الست تطابق بنفس اللغة");
    }

    /**
     * ترتيب المحاولات: أولى كما طلبت الواجهة، ثم نفس الوسم بلا offline، ثم البدائل online، وبلا
     * تحديد أخيراً.
     */
    private static void testAttemptPlanOrder() {
        checkEq(
                planText(SpeechInputLogic.attemptPlan("ar", null, true)),
                "ar/offline,ar/online,ar-SA/online,ar-EG/online," + "<unspecified>/online",
                "عربية offline ثم شبكة ثم بدائل");
        checkEq(
                planText(SpeechInputLogic.attemptPlan("ar", null, false)),
                "ar/online,ar-SA/online,ar-EG/online," + "<unspecified>/online",
                "بلا offline لا محاولة مكررة");
        checkEq(
                planText(SpeechInputLogic.attemptPlan("en-US", "en-US", true)),
                "en-US/offline,en-US/online,<unspecified>/online",
                "وسم واحد: offline لا يبدل اللغة قبل الشبكة");
        checkEq(
                planText(SpeechInputLogic.attemptPlan("ur-PK", "ar-YE", true)),
                "ur-PK/offline,ur-PK/online,ar-YE/online," + "<unspecified>/online",
                "أردية عبر الشبكة قبل لغة الجهاز");
        checkEq(
                planText(SpeechInputLogic.attemptPlan(null, "ar-YE", true)),
                "ar-YE/offline,ar-YE/online,ar-SA/online," + "ar-EG/online,<unspecified>/online",
                "تلقائي من وسم الجهاز");
        checkEq(
                planText(SpeechInputLogic.attemptPlan(null, null, true)),
                "<unspecified>/offline,<unspecified>/online",
                "بلا لغة: offline ثم شبكة بلا تحديد");
        checkEq(
                planText(SpeechInputLogic.attemptPlan(null, null, false)),
                "<unspecified>/online",
                "بلا لغة online فقط");
        checkEq(
                planText(SpeechInputLogic.attemptPlan("fr", "fr-FR", true)),
                "fr/offline,fr/online,fr-FR/online," + "<unspecified>/online",
                "فرنسية وجهاز مكرر مع بديل");
    }

    /** تقديم أقرب مطابقة مدعومة مع بقاء البدائل بعدها. */
    private static void testAttemptPlanSupportedPromotion() {
        checkEq(
                planText(
                        SpeechInputLogic.attemptPlan(
                                "ar", null, true, Arrays.asList("ar-EG", "en-US"))),
                "ar-EG/offline,ar-EG/online,ar/online,ar-SA/online," + "<unspecified>/online",
                "مصرية مدعومة تُقدَّم والبدائل تبقى");
        checkEq(
                planText(SpeechInputLogic.attemptPlan("ar", null, true, Arrays.asList("ar-MA"))),
                "ar-MA/offline,ar-MA/online,ar/online,ar-SA/online,"
                        + "ar-EG/online,<unspecified>/online",
                "منطقة مدعومة خارج السلسلة تُقدَّم");
        checkEq(
                planText(
                        SpeechInputLogic.attemptPlan(
                                "ar", null, false, Arrays.asList("en-US", "fr-FR"))),
                "ar/online,ar-SA/online,ar-EG/online," + "<unspecified>/online",
                "لا مطابقة: الخطة كما هي");
        checkEq(
                planText(SpeechInputLogic.attemptPlan(null, "de-DE", true, Arrays.asList("de-AT"))),
                "de-AT/offline,de-AT/online,de-DE/online," + "<unspecified>/online",
                "تلقائي يطابق لغة الجهاز");
        checkEq(
                planText(
                        SpeechInputLogic.attemptPlan(
                                "ar-SA", null, true, Arrays.asList("ar-SA", "ar-EG"))),
                "ar-SA/offline,ar-SA/online,ar-EG/online," + "<unspecified>/online",
                "مطابقة كاملة في المقدمة أصلاً بلا تكرار");
    }

    /** مشي إعادة المحاولة عند 12/13 عبر الخطة كلها حتى الاستنفاد وحده يبلّغ، وما بعده يُهمل. */
    private static void testRetryWalkAndExhaustion() {
        check(SpeechInputLogic.isLanguageError(12), "12 خطأ لغة");
        check(SpeechInputLogic.isLanguageError(13), "13 خطأ لغة");
        check(!SpeechInputLogic.isLanguageError(2), "2 شبكة لا لغة");
        check(!SpeechInputLogic.isLanguageError(14), "14 فحص دعم لا لغة محاولة");
        List<Attempt> plan = SpeechInputLogic.attemptPlan("ar", null, true);
        FallbackSession session = new FallbackSession(plan);
        List<String> visited = new ArrayList<>();
        int[] errors = {13, 12, 13, 12};
        for (int error : errors) {
            visited.add(session.currentAttempt().toString());
            checkEq(session.onError(error), RetryDecision.RETRY_NEXT, "إعادة صامتة عند " + error);
        }
        visited.add(session.currentAttempt().toString());
        checkEq(
                visited.toString(),
                "[ar/offline, ar/online, ar-SA/online, ar-EG/online," + " <unspecified>/online]",
                "ترتيب المحاولات المزارة بلا لغة أخيراً");
        checkEq(session.attemptIndex(), plan.size() - 1, "المؤشر عند آخر محاولة");
        checkEq(session.onError(12), RetryDecision.REPORT_ERROR, "الاستنفاد وحده يبلّغ خطأ لغة");
        check(session.isFinished(), "منتهية بعد الإبلاغ");
        checkEq(session.onError(13), RetryDecision.IGNORE, "خطأ متأخر بعد الإبلاغ يُهمل");
        // خطة فارغة دفاعياً: محاولة بلا تحديد واحدة.
        FallbackSession empty = new FallbackSession(null);
        checkEq(empty.currentAttempt().toString(), "<unspecified>/online", "خطة غائبة آمنة");
        checkEq(empty.onError(13), RetryDecision.REPORT_ERROR, "محاولة وحيدة تستنفد فوراً");
        // مساواة المحاولات.
        check(new Attempt("ar-SA", true).equals(new Attempt("ar-SA", true)), "محاولتان متساويتان");
        check(
                !new Attempt("ar-SA", true).equals(new Attempt("ar-SA", false)),
                "offline يفرّق المحاولة");
        check(
                new Attempt(null, false).hashCode() == new Attempt(null, false).hashCode(),
                "بصمة بلا تحديد ثابتة");
    }

    /** لا إعادة صامتة بعد جاهزية/جزئي/بدء كلام فعلي. */
    private static void testRetryStopsAfterReadyPartialSpeech() {
        FallbackSession ready = new FallbackSession(SpeechInputLogic.attemptPlan("ar", null, true));
        ready.markReady();
        checkEq(ready.onError(12), RetryDecision.REPORT_ERROR, "جاهزية فعلية ثم 12 يبلّغ لا يعيد");
        checkEq(ready.attemptIndex(), 0, "لا تقدم بعد جاهزية");

        FallbackSession partial =
                new FallbackSession(SpeechInputLogic.attemptPlan("en", null, true));
        checkEq(partial.onError(13), RetryDecision.RETRY_NEXT, "قبل الجزئي إعادة تصح");
        partial.markPartial();
        checkEq(
                partial.onError(13),
                RetryDecision.REPORT_ERROR,
                "جزئي ظاهر ثم 13 يبلّغ لا يكرر كلاماً");
        checkEq(partial.attemptIndex(), 1, "لا تقدم بعد جزئي");

        FallbackSession speech =
                new FallbackSession(SpeechInputLogic.attemptPlan("fr", null, false));
        speech.markSpeechActivity();
        checkEq(speech.onError(12), RetryDecision.REPORT_ERROR, "بدء كلام ثم 12 يبلّغ");
    }

    /** إلغاء أثناء البدائل وأخطاء غير اللغة تنهي فوراً. */
    private static void testRetryCancelAndNonLanguage() {
        FallbackSession cancelled =
                new FallbackSession(SpeechInputLogic.attemptPlan("ar", null, true));
        checkEq(cancelled.onError(13), RetryDecision.RETRY_NEXT, "بديل أول قبل الإلغاء");
        cancelled.cancel();
        check(cancelled.isCancelled(), "ملغاة");
        checkEq(
                cancelled.onError(13),
                RetryDecision.IGNORE,
                "إلغاء أثناء البدائل: خطأ متأخر يُهمل");
        checkEq(cancelled.attemptIndex(), 1, "لا تقدم بعد إلغاء");

        FallbackSession network =
                new FallbackSession(SpeechInputLogic.attemptPlan("ar", null, true));
        checkEq(
                network.onError(SpeechInputLogic.ERROR_NETWORK),
                RetryDecision.REPORT_ERROR,
                "خطأ شبكة يبلّغ فوراً بلا بدائل لغة");
        checkEq(network.attemptIndex(), 0, "لا تقدم لخطأ شبكة");
        checkEq(network.onError(13), RetryDecision.IGNORE, "لا إبلاغ ثانٍ");

        FallbackSession busy = new FallbackSession(SpeechInputLogic.attemptPlan("tr", null, false));
        checkEq(
                busy.onError(SpeechInputLogic.ERROR_RECOGNIZER_BUSY),
                RetryDecision.REPORT_ERROR,
                "مشغول يبلّغ فوراً");

        FallbackSession finished =
                new FallbackSession(SpeechInputLogic.attemptPlan("ur", null, false));
        finished.markFinished();
        checkEq(finished.onError(12), RetryDecision.IGNORE, "نهاية مبلغة تهمل خطأ متأخراً");
    }
}
