import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.VoiceLifecycleLogic;
import io.github.asaso.mahami.VoiceLifecycleLogic.AttemptPhase;
import io.github.asaso.mahami.VoiceLifecycleLogic.Connectivity;
import io.github.asaso.mahami.VoiceLifecycleLogic.EngineRef;
import io.github.asaso.mahami.VoiceLifecycleLogic.GenerationGuard;
import io.github.asaso.mahami.VoiceLifecycleLogic.NetworkDiagnosis;
import io.github.asaso.mahami.VoiceLifecycleLogic.ReleaseAction;
import io.github.asaso.mahami.VoiceLifecycleLogic.RetryAction;
import io.github.asaso.mahami.VoiceLifecycleLogic.RetryBudget;
import io.github.asaso.mahami.VoiceLifecycleLogic.TransientDecision;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لدورة حياة الصوت 0.6.17: لا offline افتراضياً مع بقاء بدائل لغة 0.6.16، إعادة عابرة
 * صامتة محدودة لشبكة/انشغال/خادم دون تكرار بعد كلام/جزئي، تحرير بحسب الحالة، ترتيب محركات بديلة بلا
 * تكرار، تشخيص اتصال فعلي، حارس أجيال للردود المتأخرة، ومحاكاة معرّفات وهمية تقودها قرارات المنطق
 * نفسها تثبت معرّفاً جديداً لكل محاولة وعدم إعادة استعمال محرَّر أبداً. فحوص مصدر VoiceRecognizer
 * تثبت ربط المنطق بالغلاف الفعلي (افتراضي offline، حذف إضافته، إنشاء/تحرير، فحص اتصال) وصلاحية
 * الشبكة القائمة.
 *
 * <p>حدود صريحة: لا جهاز سامسونج/محاكي هنا، فلا يُختبر SpeechRecognizer فعلي ولا خدمة سامسونج/جوجل
 * ولا استعلام دعم ولا بث لغات؛ يُختبر المنطق الخالص الذي يقود VoiceRecognizer وربطه بالمصدر.
 * التشغيل: toolchain/jdk/bin/javac -encoding UTF-8 -d /tmp/mahami-test \
 * app/src/io/github/asaso/mahami/SpeechInputLogic.java \ app/src/io/github/asaso/mahami/VoiceLifecycleLogic.java
 * \ tests/V0617VoiceLifecycleTest.java toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp
 * /tmp/mahami-test V0617VoiceLifecycleTest (من جذر المشروع حتى تجد فحوص المصدر ملفاتها.)
 */
public class V0617VoiceLifecycleTest {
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
        testNoOfflineByDefault();
        testTransientClassificationAndDelays();
        testTransientDecisionMatrix();
        testRetryBudgetCaps();
        testReleaseActionMatrix();
        testConnectivityAndDiagnosis();
        testEngineOrdering();
        testGenerationGuard();
        testFakeLifecycleNoReuse();
        testRecognizerSourceWiring();
        System.out.println("V0617VoiceLifecycleTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * لا offline افتراضياً وإضافته لا تُرسل عند false، وسلسلة بدائل اللغة كاملة بلا محاولة offline
     * مكررة، وطلب offline الصريح يبقى بخطة 0.6.16 نفسها.
     */
    private static void testNoOfflineByDefault() {
        check(!VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE, "offline متوقف افتراضياً");
        check(!VoiceLifecycleLogic.shouldSendPreferOffline(false), "إضافة offline تُحذف عند false");
        check(
                VoiceLifecycleLogic.shouldSendPreferOffline(true),
                "إضافة offline تُرسل بطلب صريح فقط");
        List<SpeechInputLogic.Attempt> plan =
                SpeechInputLogic.attemptPlan(
                        "ar", "ar-YE", VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE);
        checkEq(
                plan.toString(),
                "[ar/online, ar-SA/online, ar-EG/online," + " ar-YE/online, <unspecified>/online]",
                "بدائل لغة كاملة online افتراضياً");
        for (SpeechInputLogic.Attempt attempt : plan) {
            check(!attempt.preferOffline, "لا محاولة offline افتراضية: " + attempt);
        }
        checkEq(
                SpeechInputLogic.attemptPlan("ar", null, true).toString(),
                "[ar/offline, ar/online, ar-SA/online," + " ar-EG/online, <unspecified>/online]",
                "offline الصريح بخطة 0.6.16 محفوظة");
    }

    /** تصنيف عابر/شبكي وفواصل إعادة قصيرة متصاعدة. */
    private static void testTransientClassificationAndDelays() {
        int[] transientCodes = {1, 2, 4, 8, 10, 11};
        for (int code : transientCodes) {
            check(VoiceLifecycleLogic.isTransientError(code), "عابر: " + code);
        }
        int[] reportCodes = {3, 5, 6, 7, 9, 12, 13, 14, -1};
        for (int code : reportCodes) {
            check(!VoiceLifecycleLogic.isTransientError(code), "يُبلَّغ فوراً: " + code);
        }
        check(VoiceLifecycleLogic.isNetworkishError(2), "شبكة شبكي");
        check(VoiceLifecycleLogic.isNetworkishError(4), "خادم شبكي");
        check(!VoiceLifecycleLogic.isNetworkishError(8), "انشغال ليس شبكياً");
        checkEq(VoiceLifecycleLogic.retryDelayMs(8, 0), 600L, "انشغال أول ينتظر تحرير الخدمة");
        check(
                VoiceLifecycleLogic.retryDelayMs(2, 0) < VoiceLifecycleLogic.retryDelayMs(2, 1)
                        && VoiceLifecycleLogic.retryDelayMs(2, 1)
                                < VoiceLifecycleLogic.retryDelayMs(2, 2),
                "فواصل شبكة متصاعدة قصيرة");
        check(VoiceLifecycleLogic.retryDelayMs(10, 0) >= 2_000L, "كثرة طلبات تنتظر أطول");
        check(
                VoiceLifecycleLogic.READY_TIMEOUT_MS >= 5_000L
                        && VoiceLifecycleLogic.READY_TIMEOUT_MS <= 15_000L,
                "مهلة جاهزية معقولة للعالق");
    }

    private static TransientDecision decide(
            int code,
            boolean speech,
            boolean partial,
            int retries,
            int starts,
            boolean nextEngine,
            Connectivity connectivity) {
        return VoiceLifecycleLogic.decideTransient(
                code, speech, partial, retries, starts, nextEngine, connectivity);
    }

    /**
     * مصفوفة قرار عابر: أولى نفس المحرك بمعرّف نظيف، ثانية محرك بديل، لا إعادة بعد كلام/جزئي، حدود
     * صارمة، وانقطاع حقيقي إعادة واحدة ببديل فوراً.
     */
    private static void testTransientDecisionMatrix() {
        Connectivity online = Connectivity.ONLINE_VALIDATED;
        checkEq(
                decide(2, false, false, 0, 1, true, online).action,
                RetryAction.RETRY_SAME_ENGINE,
                "شبكة أولى: نفس المحرك نظيفاً");
        checkEq(
                decide(2, false, false, 1, 2, true, online).action,
                RetryAction.RETRY_NEXT_ENGINE,
                "شبكة ثانية: محرك بديل");
        checkEq(
                decide(8, false, false, 1, 2, false, online).action,
                RetryAction.RETRY_SAME_ENGINE,
                "انشغال بلا بديل: نظيف على نفسه");
        checkEq(
                decide(4, false, false, 2, 3, false, online).action,
                RetryAction.RETRY_SAME_ENGINE,
                "خادم ثالثة ضمن الحدّ");
        checkEq(
                decide(2, false, false, 3, 4, true, online).action,
                RetryAction.REPORT,
                "استنفاد الإعادات العابرة");
        checkEq(
                decide(2, true, false, 0, 1, true, online).action,
                RetryAction.REPORT,
                "لا إعادة بعد بدء كلام");
        checkEq(
                decide(2, false, true, 0, 1, true, online).action,
                RetryAction.REPORT,
                "لا إعادة بعد جزئي (يُنقذ كنهائي)");
        checkEq(
                decide(12, false, false, 0, 1, true, online).action,
                RetryAction.REPORT,
                "لغة ليست عابرة (مسار بدائلها)");
        checkEq(
                decide(6, false, false, 0, 1, true, online).action,
                RetryAction.REPORT,
                "صمت يُبلَّغ");
        checkEq(
                decide(2, false, false, 0, VoiceLifecycleLogic.MAX_TOTAL_STARTS, true, online)
                        .action,
                RetryAction.REPORT,
                "حدّ بدايات الجلسة الكلي");
        // انقطاع حقيقي مؤكد.
        checkEq(
                decide(2, false, false, 0, 1, true, Connectivity.OFFLINE).action,
                RetryAction.RETRY_NEXT_ENGINE,
                "انقطاع: بديل على الجهاز فوراً إن وُجد");
        checkEq(
                decide(2, false, false, 0, 1, false, Connectivity.OFFLINE).action,
                RetryAction.RETRY_SAME_ENGINE,
                "انقطاع بلا بديل: إعادة واحدة لعودة الاتصال");
        checkEq(
                decide(2, false, false, 1, 2, true, Connectivity.OFFLINE).action,
                RetryAction.REPORT,
                "انقطاع مؤكد بعد إعادة: إبلاغ صادق");
        checkEq(
                decide(8, false, false, 1, 2, true, Connectivity.OFFLINE).action,
                RetryAction.RETRY_NEXT_ENGINE,
                "انشغال لا يوقفه انقطاع الشبكة");
        checkEq(
                decide(2, false, false, 1, 2, true, Connectivity.UNKNOWN).action,
                RetryAction.RETRY_NEXT_ENGINE,
                "اتصال مجهول لا يحكم بانقطاع");
        check(decide(2, false, false, 0, 1, true, online).delayMs > 0, "إعادة بفاصل لا فورية");
        checkEq(decide(2, true, false, 0, 1, true, online).delayMs, 0L, "إبلاغ بلا فاصل");
    }

    /** ميزانية بدايات/إعادات توقف أي حلقة صامتة. */
    private static void testRetryBudgetCaps() {
        RetryBudget budget = new RetryBudget();
        check(budget.canStartMore(), "ميزانية جديدة تسمح");
        for (int i = 0; i < VoiceLifecycleLogic.MAX_TOTAL_STARTS; i++) {
            budget.recordStart();
        }
        checkEq(budget.starts(), VoiceLifecycleLogic.MAX_TOTAL_STARTS, "تسجيل البدايات");
        check(!budget.canStartMore(), "حدّ البدايات يوقف");
        budget.recordTransientRetry();
        budget.recordTransientRetry();
        checkEq(budget.transientRetries(), 2, "تسجيل الإعادات");
        check(
                VoiceLifecycleLogic.MAX_TRANSIENT_RETRIES >= 2
                        && VoiceLifecycleLogic.MAX_TRANSIENT_RETRIES <= 3,
                "حدّ إعادات عابرة واضح صغير");
    }

    /** تحرير بحسب الحالة: حي إلغاء+تدمير، منتهٍ تدمير فقط. */
    private static void testReleaseActionMatrix() {
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.NONE, false),
                ReleaseAction.NONE,
                "لا معرّف لا فعل");
        checkEq(
                VoiceLifecycleLogic.releaseAction(null, false),
                ReleaseAction.NONE,
                "مرحلة غائبة آمنة");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.QUERYING_SUPPORT, false),
                ReleaseAction.DESTROY_ONLY,
                "استعلام دعم يدمَّر فقط ولا يُعاد استعماله");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.PREPARING, false),
                ReleaseAction.CANCEL_THEN_DESTROY,
                "تجهيز حي يلغى ثم يدمَّر");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.LISTENING, false),
                ReleaseAction.CANCEL_THEN_DESTROY,
                "استماع حي يلغى ثم يدمَّر");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.PROCESSING, false),
                ReleaseAction.CANCEL_THEN_DESTROY,
                "معالجة عالقة/ملغاة تلغى ثم تدمَّر");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.TERMINAL, true),
                ReleaseAction.DESTROY_ONLY,
                "بعد نتيجة/خطأ تدمير فقط");
        checkEq(
                VoiceLifecycleLogic.releaseAction(AttemptPhase.LISTENING, true),
                ReleaseAction.DESTROY_ONLY,
                "ردّ نهائي يغلب مرحلة الاستماع");
    }

    /** تصنيف اتصال فعلي وتشخيص عطل خدمة رغم الإنترنت. */
    private static void testConnectivityAndDiagnosis() {
        checkEq(
                VoiceLifecycleLogic.classifyConnectivity(true, true, true, false),
                Connectivity.ONLINE_VALIDATED,
                "إنترنت محقق");
        checkEq(
                VoiceLifecycleLogic.classifyConnectivity(true, true, false, false),
                Connectivity.ONLINE_UNVALIDATED,
                "بوابة أسيرة غير محققة");
        checkEq(
                VoiceLifecycleLogic.classifyConnectivity(false, false, false, false),
                Connectivity.OFFLINE,
                "لا شبكة نشطة");
        checkEq(
                VoiceLifecycleLogic.classifyConnectivity(true, false, false, false),
                Connectivity.OFFLINE,
                "شبكة بلا قدرة إنترنت");
        checkEq(
                VoiceLifecycleLogic.classifyConnectivity(true, true, true, true),
                Connectivity.UNKNOWN,
                "فشل فحص ليس انقطاعاً");
        checkEq(
                VoiceLifecycleLogic.diagnoseNetworkError(2, Connectivity.ONLINE_VALIDATED),
                NetworkDiagnosis.SERVICE_SIDE,
                "شبكة رغم إنترنت محقق: عطل خدمة");
        checkEq(
                VoiceLifecycleLogic.diagnoseNetworkError(4, Connectivity.OFFLINE),
                NetworkDiagnosis.DEVICE_OFFLINE,
                "خادم مع انقطاع مؤكد");
        checkEq(
                VoiceLifecycleLogic.diagnoseNetworkError(2, Connectivity.ONLINE_UNVALIDATED),
                NetworkDiagnosis.INDETERMINATE,
                "غير محقق لا حكم قاطع");
        checkEq(
                VoiceLifecycleLogic.diagnoseNetworkError(8, Connectivity.OFFLINE),
                NetworkDiagnosis.NOT_NETWORK,
                "انشغال ليس تشخيص شبكة");
    }

    /**
     * ترتيب محركات: افتراضية أولاً، بدائل بلا تكرار لها أو لبعضها، Google قبل غيره بين البدائل، حدّ
     * أقصى، وجهاز بلا بديل بالافتراضية وحدها.
     */
    private static void testEngineOrdering() {
        List<EngineRef> discovered =
                Arrays.asList(
                        new EngineRef(
                                "com.samsung.android.bixby.agent",
                                "com.samsung.VoiceService",
                                false),
                        new EngineRef(
                                "com.google.android.googlequicksearchbox",
                                "com.google.SpeechService",
                                false),
                        new EngineRef(
                                "com.samsung.android.bixby.agent",
                                "com.samsung.VoiceService",
                                false),
                        new EngineRef(null, null, false),
                        new EngineRef("com.example.voice", "com.example.Service", false));
        List<EngineRef> ordered =
                VoiceLifecycleLogic.orderEngines(
                        "com.samsung.android.bixby.agent", "com.samsung.VoiceService", discovered);
        checkEq(ordered.size(), 3, "تكرار وفاسد يُحذفان");
        check(
                ordered.get(0).systemDefault
                        && ordered.get(0).packageName.startsWith("com.samsung."),
                "الافتراضية أولاً ولو سامسونج");
        check(ordered.get(1).packageName.startsWith("com.google."), "Google أول البدائل");
        checkEq(ordered.get(2).packageName, "com.example.voice", "بقية البدائل بترتيب اكتشافها");
        check(VoiceLifecycleLogic.hasNextEngine(0, 3), "يوجد بديل بعد الافتراضية");
        checkEq(VoiceLifecycleLogic.nextEngineIndex(0, 3), 1, "التالي الأول");
        checkEq(VoiceLifecycleLogic.nextEngineIndex(2, 3), -1, "آخر محرك لا التفاف لمعطوب");
        check(!VoiceLifecycleLogic.hasNextEngine(0, 1), "جهاز بلا بديل");
        List<EngineRef> onlyDefault = VoiceLifecycleLogic.orderEngines(null, null, null);
        checkEq(onlyDefault.size(), 1, "بلا اكتشاف: افتراضية وحدها لا كسر");
        check(
                onlyDefault.get(0).systemDefault && onlyDefault.get(0).packageName == null,
                "افتراضية مجهولة المكوّن تنشأ افتراضياً");
        List<EngineRef> many = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            many.add(new EngineRef("com.example.v" + i, "com.example.S" + i, false));
        }
        checkEq(
                VoiceLifecycleLogic.orderEngines("com.def", "com.def.S", many).size(),
                VoiceLifecycleLogic.MAX_ENGINES,
                "حدّ محركات الجلسة");
        check(
                new EngineRef("com.a", "com.a.S", true)
                        .equals(new EngineRef("com.a", "com.a.S", false)),
                "هوية محرك بمكوّنه لا بصفة الافتراضية");
    }

    /** أجيال: ردّ متأخر بعد تبديل/إلغاء ميت دائماً. */
    private static void testGenerationGuard() {
        GenerationGuard guard = new GenerationGuard();
        int session = guard.beginSession();
        int attempt = guard.beginAttempt();
        check(guard.isCurrent(session, attempt), "جيل جارٍ حي");
        check(guard.isSessionCurrent(session), "جلسة جارية");
        guard.invalidateAttempt();
        check(!guard.isCurrent(session, attempt), "ردّ محاولة مبدّلة متأخر يموت");
        check(guard.isSessionCurrent(session), "تبديل محاولة لا يقتل الجلسة");
        int attempt2 = guard.beginAttempt();
        check(guard.isCurrent(session, attempt2), "محاولة جديدة حية");
        guard.invalidateSession();
        check(
                !guard.isCurrent(session, attempt2) && !guard.isSessionCurrent(session),
                "إلغاء/تدمير يقتل الجلسة ومحاولاتها");
        int session2 = guard.beginSession();
        check(session2 != session && !guard.isSessionCurrent(session), "جلسة جديدة لا تحيي قديمة");
    }

    /** معرّف وهمي يسجل بدءه وتحريره لإثبات عدم إعادة الاستعمال. */
    private static final class FakeRecognizer {
        final int id;
        final int engineIndex;
        int starts;
        int cancels;
        int destroys;

        FakeRecognizer(int id, int engineIndex) {
            this.id = id;
            this.engineIndex = engineIndex;
        }

        void startListening() {
            if (destroys > 0) {
                throw new AssertionError("إعادة استعمال معرّف محرَّر " + id);
            }
            starts++;
        }

        void release(AttemptPhase phase, boolean terminal) {
            ReleaseAction action = VoiceLifecycleLogic.releaseAction(phase, terminal);
            if (action == ReleaseAction.CANCEL_THEN_DESTROY) {
                cancels++;
            }
            if (action != ReleaseAction.NONE) destroys++;
        }
    }

    /**
     * محاكاة جلسة كاملة بقرارات المنطق: استعلام دعم يدمَّر ولا يستمع، خطأ شبكة يعيد بنظيف على
     * المحرك نفسه، خطأ شبكة ثانٍ ينتقل لبديل، نتيجة نهائية تدمير فقط، وإلغاء أثناء استماع
     * إلغاء+تدمير. كل محاولة معرّف جديد يبدأ مرة واحدة ويحرَّر مرة واحدة.
     */
    private static void testFakeLifecycleNoReuse() {
        List<FakeRecognizer> created = new ArrayList<>();
        RetryBudget budget = new RetryBudget();
        int engineIndex = 0;
        int engineCount = 2;

        // استعلام دعم: معرّف مخصص يدمَّر ولا يُستعمل للاستماع.
        FakeRecognizer query = new FakeRecognizer(created.size(), engineIndex);
        created.add(query);
        budget.recordStart();
        query.release(AttemptPhase.QUERYING_SUPPORT, false);
        checkEq(query.starts, 0, "معرّف استعلام لا يستمع");
        checkEq(query.cancels, 0, "استعلام بلا إلغاء");
        checkEq(query.destroys, 1, "استعلام يدمَّر مرة");

        int[] errorsThenSuccess = {2, 2, 0};
        for (int step = 0; step < errorsThenSuccess.length; step++) {
            FakeRecognizer fake = new FakeRecognizer(created.size(), engineIndex);
            created.add(fake);
            budget.recordStart();
            fake.startListening();
            int error = errorsThenSuccess[step];
            if (error == 0) {
                fake.release(AttemptPhase.TERMINAL, true);
                checkEq(fake.cancels, 0, "نتيجة نهائية بلا إلغاء بعدها");
                checkEq(fake.destroys, 1, "نهائي يدمَّر مرة");
            } else {
                TransientDecision decision =
                        decide(
                                error,
                                false,
                                false,
                                budget.transientRetries(),
                                budget.starts(),
                                VoiceLifecycleLogic.hasNextEngine(engineIndex, engineCount),
                                Connectivity.ONLINE_VALIDATED);
                check(decision.isRetry(), "خطأ شبكة يعاد صامتاً خطوة " + step);
                budget.recordTransientRetry();
                fake.release(AttemptPhase.TERMINAL, true);
                if (decision.action == RetryAction.RETRY_NEXT_ENGINE) {
                    engineIndex = VoiceLifecycleLogic.nextEngineIndex(engineIndex, engineCount);
                }
            }
        }
        checkEq(engineIndex, 1, "انتقل لبديل بعد شبكة ثانية");
        checkEq(created.get(1).engineIndex, 0, "محاولة أولى على الافتراضية");
        checkEq(created.get(2).engineIndex, 0, "إعادة أولى نظيفة على المحرك نفسه");
        checkEq(created.get(3).engineIndex, 1, "إعادة ثانية على البديل");
        for (FakeRecognizer fake : created) {
            check(fake.starts <= 1, "معرّف يبدأ مرة على الأكثر " + fake.id);
            checkEq(fake.destroys, 1, "معرّف يحرَّر مرة بالضبط " + fake.id);
        }

        // إلغاء أثناء استماع حي ومهلة عالقة أثناء تجهيز.
        FakeRecognizer listening = new FakeRecognizer(99, 0);
        listening.startListening();
        listening.release(AttemptPhase.LISTENING, false);
        checkEq(listening.cancels, 1, "إلغاء حي يلغي مرة");
        checkEq(listening.destroys, 1, "إلغاء حي يدمَّر مرة");
        FakeRecognizer stuck = new FakeRecognizer(100, 0);
        stuck.startListening();
        stuck.release(AttemptPhase.PREPARING, false);
        checkEq(stuck.cancels, 1, "عالق يلغى قبل التدمير");
        checkEq(stuck.destroys, 1, "عالق يدمَّر مرة");
    }

    private static String readProjectFile(String relative) throws Exception {
        File file = new File(relative);
        if (!file.isFile()) {
            file = new File("workspace/android-tasks-app/" + relative);
        }
        check(file.isFile(), "ملف مشروع موجود: " + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * ربط الغلاف الفعلي بالمنطق: افتراضي offline متوقف في مدخلي البدء، حذف إضافته عند false، لا
     * إعادة استعمال معرّف استعلام، إنشاء بمكوّن بديل، فحص اتصال، وصلاحية/رؤية خدمات قائمة في
     * المانيفست.
     */
    private static void testRecognizerSourceWiring() throws Exception {
        String source = readProjectFile("app/src/io/github/asaso/mahami/VoiceRecognizer.java");
        check(
                source.contains("VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE"),
                "مداخل البدء بلا offline افتراضياً");
        check(
                !source.contains("start(localeTag, true)")
                        && !source.contains("requestedTag, deviceTag, true)"),
                "لا true افتراضية قديمة في البدء");
        check(
                source.contains("shouldSendPreferOffline(offline)"),
                "إضافة offline محروسة بطلب صريح");
        check(!source.contains("reuseRecognizer"), "لا إعادة استعمال معرّف استعلام/محاولة");
        check(
                source.contains(
                                "createSpeechRecognizer(\n"
                                        + "                        appContext, "
                                        + "new ComponentName(")
                        || source.contains("new ComponentName("),
                "إنشاء بمكوّن محرك بديل صريح");
        check(source.contains("RecognitionService.SERVICE_INTERFACE"), "اكتشاف خدمات تعرف الجهاز");
        check(
                source.contains("\"voice_recognition_service\""),
                "قراءة محرك النظام الافتراضي بمفتاح إعداده");
        check(source.contains("NET_CAPABILITY_VALIDATED"), "فحص إنترنت محقق فعلياً");
        check(source.contains("decideTransient("), "إعادة عابرة بقرار المنطق");
        check(source.contains("|| stopRequested"), "لا إعادة عابرة بعد إيقاف/اعتماد صريح");
        check(source.contains("READY_TIMEOUT_MS"), "مهلة جاهزية للخدمة العالقة");
        check(source.contains("releaseAction("), "تحرير بحسب الحالة بقرار المنطق");
        check(
                source.contains("taken.recognizer.cancel()")
                        && source.contains("taken.recognizer.destroy()"),
                "إلغاء/تدمير المعرّف الملتقط بعينه");
        String manifest = readProjectFile("app/AndroidManifest.xml");
        check(
                manifest.contains("android.permission.ACCESS_NETWORK_STATE"),
                "صلاحية حالة شبكة قائمة بلا إذن جديد");
        check(
                manifest.contains("android.speech.RecognitionService"),
                "رؤية خدمات التعرف معلنة في queries");
        check(manifest.contains("android.permission.RECORD_AUDIO"), "إذن ميكروفون قائم كما هو");
    }
}
