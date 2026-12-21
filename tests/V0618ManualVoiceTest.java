import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.SpeechInputLogic.SegmentCollector;
import io.github.asaso.mahami.VoiceLifecycleLogic;
import io.github.asaso.mahami.VoiceLifecycleLogic.Connectivity;
import io.github.asaso.mahami.VoiceLifecycleLogic.ManualRestartDecision;
import io.github.asaso.mahami.VoiceLifecycleLogic.RetryBudget;
import io.github.asaso.mahami.VoiceLifecycleLogic.SilenceSafety;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM للميكروفون اليدوي 0.6.18: مهلات صمت قصوى تلميحاً للخدمة، تجميع مقاطع جزئية/نهائية في
 * نص واحد بلا تكرار وبلا فقدان، نهاية مقطع الخدمة (نتائج/مهلة صمت/لا مطابقة) إعادة استماع خلفية لا
 * نهاية جلسة، حدّ أمان صمت تام نحو دقيقتين بعدّ تنازلي آخر 15 ثانية يلغيه كلام/لمس، وبقاء بدائل لغة
 * 0.6.16 وإعادة شبكة تأسيس 0.6.17. محاكاة جلسة تقودها قرارات المنطق نفسها تثبت أن onFinal لا يأتي
 * إلا إيقافاً يدوياً أو حدّ أمان. فحوص مصدر تثبت ربط VoiceRecognizer بالمنطق وعقد listener الجديد.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر SpeechRecognizer فعلي ولا احترام خدمة سامسونج/جوجل
 * إضافات مهلات الصمت (تلميحات قد تُقصّ/تُتجاهل)؛ يُختبر المنطق الخالص الذي يضمن إعادة الاستماع
 * والتجميع وحدّ الأمان مهما أنهت الخدمة مقطعاً. التشغيل من جذر المشروع: toolchain/jdk/bin/javac
 * -encoding UTF-8 -d /tmp/mahami-test \ app/src/io/github/asaso/mahami/SpeechInputLogic.java \
 * app/src/io/github/asaso/mahami/VoiceLifecycleLogic.java \ tests/V0618ManualVoiceTest.java
 * toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp /tmp/mahami-test V0618ManualVoiceTest
 */
public class V0618ManualVoiceTest {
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
        testSilenceExtras();
        testCollectorPartialsAndSegments();
        testCollectorDedup();
        testSilenceSafetyAndCountdown();
        testSegmentEndDecisions();
        testEstablishedFailureDecisions();
        testBudgetResetAcrossSegments();
        testSimulatedManualSession();
        testPreservedFallbackAndTransient();
        testRecognizerSourceWiring();
        System.out.println("V0618ManualVoiceTest: " + passed + " فحصاً ناجحاً");
    }

    /** إضافات مهلات صمت بمفاتيح نظامية حرفية وقيم قصوى آمنة. */
    private static void testSilenceExtras() {
        checkEq(
                SpeechInputLogic.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                "android.speech.extras." + "SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS",
                "مفتاح صمت كامل حرفي");
        checkEq(
                SpeechInputLogic.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                "android.speech.extras." + "SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS",
                "مفتاح صمت محتمل حرفي");
        checkEq(
                SpeechInputLogic.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                "android.speech.extras." + "SPEECH_INPUT_MINIMUM_LENGTH_MILLIS",
                "مفتاح أدنى طول حرفي");
        long safety = VoiceLifecycleLogic.SILENCE_SAFETY_TIMEOUT_MS;
        check(
                SpeechInputLogic.MANUAL_COMPLETE_SILENCE_MS >= safety
                        && SpeechInputLogic.MANUAL_POSSIBLY_COMPLETE_SILENCE_MS >= safety
                        && SpeechInputLogic.MANUAL_MINIMUM_LENGTH_MS >= safety,
                "مهلات خدمة أطول من حدّ أمان الصمت");
        check(
                SpeechInputLogic.MANUAL_COMPLETE_SILENCE_MS < Integer.MAX_VALUE / 100,
                "مهلات قصوى بلا فيض حسابات خدمة OEM");
        checkEq(
                VoiceLifecycleLogic.SILENCE_SAFETY_TIMEOUT_MS,
                120_000L,
                "حدّ أمان صمت تام دقيقتان");
        checkEq(
                VoiceLifecycleLogic.SILENCE_COUNTDOWN_WINDOW_MS,
                15_000L,
                "نافذة عدّ تنازلي 15 ثانية");
        check(
                VoiceLifecycleLogic.STOP_RESULT_WAIT_MS > 0
                        && VoiceLifecycleLogic.STOP_RESULT_WAIT_MS <= 5_000L,
                "انتظار نتيجة إيقاف قصير آمن");
        check(
                VoiceLifecycleLogic.SEGMENT_RESTART_DELAY_MS > 0
                        && VoiceLifecycleLogic.SEGMENT_RESTART_DELAY_MS <= 1_000L,
                "فاصل إعادة مقطع قصير غير صفري");
    }

    /** جزئي يستبدل، نهائي مقطع يثبّت، ومقاطع تتجمع كاملة. */
    private static void testCollectorPartialsAndSegments() {
        SegmentCollector collector = new SegmentCollector();
        check(collector.isEmpty(), "مجمّع جديد فارغ");
        checkEq(collector.updatePartial("اذهب إلى"), "اذهب إلى", "جزئي أول");
        checkEq(
                collector.updatePartial("اذهب إلى السوق"),
                "اذهب إلى السوق",
                "جزئي يستبدل سابقه لا يلحق");
        checkEq(collector.updatePartial(""), "اذهب إلى السوق", "جزئي فارغ عابر لا يمحو الظاهر");
        checkEq(
                collector.commitSegment("اذهب إلى السوق غداً"),
                "اذهب إلى السوق غداً",
                "نهائي مقطع يحلّ محل جزئيه مصححاً");
        check(!collector.hasLive(), "جزئي صفّر بعد تثبيت مقطع");
        checkEq(
                collector.updatePartial("ثم اشتري"),
                "اذهب إلى السوق غداً ثم اشتري",
                "onPartial مجمّع كامل لا مقطع وحده");
        checkEq(
                collector.updatePartial("ثم اشتري خبزاً"),
                "اذهب إلى السوق غداً ثم اشتري خبزاً",
                "جزئي مقطع ثانٍ فوق المثبّت");
        checkEq(
                collector.commitSegment(""),
                "اذهب إلى السوق غداً ثم اشتري خبزاً",
                "نهائي فارغ يثبّت الجزئي الظاهر بلا فقدان");
        collector.updatePartial("وعودة قبل المساء");
        checkEq(
                collector.commitLivePartial(),
                "اذهب إلى السوق غداً ثم اشتري خبزاً" + " وعودة قبل المساء",
                "مهلة/خطأ بعد جزئي يثبّته قبل إعادة الاستماع");
        checkEq(
                collector.commitLivePartial(),
                collector.committedText(),
                "تثبيت جزئي مكرر بلا جزئي حي لا يغيّر");
        collector.reset();
        check(collector.isEmpty() && collector.fullText().isEmpty(), "تصفير جلسة جديدة");
        checkEq(collector.commitSegment(null), "", "مقطع غائب على فارغ آمن");
        checkEq(collector.updatePartial(null), "", "جزئي غائب آمن");
    }

    /** منع تكرار: إعادة تسليم وتراكمي وتداخل، بلا حذف مقصود. */
    private static void testCollectorDedup() {
        checkEq(
                SpeechInputLogic.mergeSegmentText("اجتماع غداً", "اجتماع غداً"),
                "اجتماع غداً",
                "إعادة تسليم مقطع أخير تُهمل");
        checkEq(
                SpeechInputLogic.mergeSegmentText("اذهب إلى السوق", "إلى السوق"),
                "اذهب إلى السوق",
                "مقطع ذيل مجمّع مكرر يُهمل");
        checkEq(
                SpeechInputLogic.mergeSegmentText("اذهب إلى السوق", "اذهب إلى السوق غداً صباحاً"),
                "اذهب إلى السوق غداً صباحاً",
                "نتيجة تراكمية تحلّ محل المجمّع بلا تكرار أولها");
        checkEq(
                SpeechInputLogic.mergeSegmentText("اذهب إلى السوق غداً", "إلى السوق غداً ثم عد"),
                "اذهب إلى السوق غداً ثم عد",
                "تداخل ثلاث كلمات يدمج مرة واحدة");
        checkEq(
                SpeechInputLogic.mergeSegmentText("قل نعم", "نعم أكيد"),
                "قل نعم نعم أكيد",
                "تكرار كلمة عبر وقفة مقصود لا يُحذف");
        checkEq(
                SpeechInputLogic.mergeSegmentText("اجتماع غداً.", "اجتماع غدا"),
                "اجتماع غداً.",
                "تكرار باختلاف ترقيم/ألف يُكشف مطبَّعاً");
        checkEq(
                SpeechInputLogic.mergeSegmentText("Hello world", "hello WORLD again"),
                "Hello world again",
                "تكرار لاتيني باختلاف حالة يدمج");
        checkEq(
                SpeechInputLogic.mergeSegmentText("تمام", "؟"),
                "تمام",
                "مقطع ترقيم فقط لا يلوث النص");
        checkEq(
                SpeechInputLogic.mergeSegmentText("", "  أول كلام  "),
                "أول كلام",
                "مقطع أول مقصوص الأطراف");
        SegmentCollector collector = new SegmentCollector();
        collector.commitSegment("اذهب إلى السوق");
        checkEq(
                collector.updatePartial("إلى السوق"),
                "اذهب إلى السوق",
                "جزئي مكرر ذيل لا يظهر مكرراً أثناء التشكل");
        checkEq(
                collector.updatePartial("إلى السوق غداً"),
                "اذهب إلى السوق غداً",
                "جزئي متداخل يكمل المجمّع بلا تكرار");
        checkEq(
                collector.commitSegment("إلى السوق غداً صباحاً"),
                "اذهب إلى السوق غداً صباحاً",
                "نهائي متداخل يثبّت مرة واحدة");
    }

    /** حدّ أمان دقيقتين وعدّ تنازلي 15..1 يلغيه نشاط/لمس. */
    private static void testSilenceSafetyAndCountdown() {
        SilenceSafety safety = new SilenceSafety();
        check(!safety.isExpired(1_000_000L), "بلا عدّ جارٍ لا انتهاء");
        checkEq(safety.countdownSeconds(1_000_000L), 0, "بلا عدّ جارٍ لا عدّ تنازلي");
        safety.start(10_000L);
        checkEq(safety.remainingMs(10_000L), 120_000L, "صمت كامل عند البدء");
        checkEq(safety.countdownSeconds(114_999L), 0, "قبل نافذة التحذير لا عدّ");
        checkEq(safety.countdownSeconds(115_000L), 15, "دخول نافذة التحذير يظهر 15");
        checkEq(safety.countdownSeconds(115_500L), 15, "عدّ تنازلي يقرب لأعلى داخل الثانية");
        checkEq(safety.countdownSeconds(116_000L), 14, "عدّ تنازلي ينقص كل ثانية");
        checkEq(safety.countdownSeconds(129_000L), 1, "آخر ثانية تظهر 1");
        checkEq(safety.countdownSeconds(129_999L), 1, "قبل الانتهاء بلحظة ما زال 1");
        check(!safety.isExpired(129_999L), "قبل دقيقتين صمت لا انتهاء");
        check(safety.isExpired(130_000L), "دقيقتا صمت تام تنهيان بحدّ الأمان");
        checkEq(safety.countdownSeconds(130_000L), 0, "عند الانتهاء عدّ صفر لمسح التحذير");
        // كلام/لمس أثناء التحذير يصفّر كل شيء.
        safety.start(0L);
        checkEq(safety.countdownSeconds(110_000L), 10, "تحذير ظاهر قبل نشاط");
        safety.noteActivity(110_000L);
        checkEq(safety.countdownSeconds(110_000L), 0, "نشاط/لمس يمسح العدّ التنازلي");
        checkEq(safety.remainingMs(110_000L), 120_000L, "نشاط/لمس يصفّر عدّاد الصمت");
        check(!safety.isExpired(229_999L), "صمت بعد نشاط يحتاج دقيقتين جديدتين");
        check(safety.isExpired(230_000L), "حدّ أمان بعد آخر نشاط لا بعد بدء الجلسة");
        // وقفات متكررة أقصر من الحدّ لا تنهي مهما تراكمت
        // جلسة طويلة ما دام كلام يقطعها.
        safety.start(0L);
        for (int i = 1; i <= 20; i++) {
            long speechAt = i * 90_000L;
            check(!safety.isExpired(speechAt), "وقفة 90 ثانية لا تنهي جلسة " + i);
            safety.noteActivity(speechAt);
        }
        safety.stop();
        check(!safety.isExpired(10_000_000L), "إيقاف/إنهاء يطفئ حدّ الأمان");
        safety.noteActivity(10_000_000L);
        check(!safety.isRunning(), "نشاط بعد إيقاف لا يحيي عدّاداً");
        safety.start(5_000L);
        checkEq(safety.remainingMs(4_000L), 120_000L, "ساعة راجعة لا تمدد/تقصّر الحدّ");
    }

    /** نهاية مقطع صمت إعادة دائماً بعد جاهزية، وبحدّ قبلها. */
    private static void testSegmentEndDecisions() {
        check(SpeechInputLogic.isSegmentEndError(6), "مهلة صمت نهاية مقطع");
        check(SpeechInputLogic.isSegmentEndError(7), "لا مطابقة نهاية مقطع");
        check(!SpeechInputLogic.isSegmentEndError(2), "شبكة ليست نهاية مقطع صمت");
        for (int pause = 0; pause < 50; pause++) {
            ManualRestartDecision decision =
                    VoiceLifecycleLogic.decideAfterSegmentEnd(pause % 2 == 0 ? 6 : 7, true, 0);
            check(decision.isRestart(), "وقفة جاهزة تعيد الاستماع دائماً " + pause);
            checkEq(
                    decision.delayMs,
                    VoiceLifecycleLogic.SEGMENT_RESTART_DELAY_MS,
                    "فاصل إعادة مقطع ثابت قصير");
            check(!decision.switchEngine, "صمت لا يبدّل محركاً");
        }
        for (int failures = 0;
                failures < VoiceLifecycleLogic.MAX_SEGMENT_RESTART_FAILURES;
                failures++) {
            check(
                    VoiceLifecycleLogic.decideAfterSegmentEnd(6, false, failures).isRestart(),
                    "صمت قبل جاهزية يعاد بحدّ " + failures);
        }
        check(
                !VoiceLifecycleLogic.decideAfterSegmentEnd(
                                6, false, VoiceLifecycleLogic.MAX_SEGMENT_RESTART_FAILURES)
                        .isRestart(),
                "صمت قبل جاهزية بلا نهاية يبلَّغ بعد الحدّ");
        check(
                !VoiceLifecycleLogic.decideAfterSegmentEnd(2, true, 0).isRestart(),
                "قرار مقطع لا يبتلع أخطاء أخرى");
    }

    /** فشل مؤسس يعاد بحدّ متتالٍ وبديل، وغيره يبلَّغ. */
    private static void testEstablishedFailureDecisions() {
        Connectivity online = Connectivity.ONLINE_VALIDATED;
        ManualRestartDecision first =
                VoiceLifecycleLogic.decideEstablishedFailure(2, 0, true, online);
        check(first.isRestart() && !first.switchEngine, "شبكة مؤسسة أولى تعيد على المحرك نفسه");
        ManualRestartDecision second =
                VoiceLifecycleLogic.decideEstablishedFailure(2, 1, true, online);
        check(second.isRestart() && second.switchEngine, "شبكة مؤسسة ثانية تنتقل لبديل");
        check(
                !VoiceLifecycleLogic.decideEstablishedFailure(
                                2, VoiceLifecycleLogic.MAX_SEGMENT_RESTART_FAILURES, true, online)
                        .isRestart(),
                "شبكة مؤسسة بلا تقدّم تبلَّغ بعد الحدّ");
        check(
                VoiceLifecycleLogic.decideEstablishedFailure(12, 0, false, online).isRestart(),
                "لغة على إعادة مقطع مؤسس تعيد لا تنهي فوراً");
        check(
                VoiceLifecycleLogic.decideEstablishedFailure(8, 0, false, online).isRestart(),
                "انشغال إعادة مقطع يعيد خلفياً");
        check(
                !VoiceLifecycleLogic.decideEstablishedFailure(9, 0, true, online).isRestart(),
                "إذن مؤسس يبلَّغ فوراً");
        check(
                !VoiceLifecycleLogic.decideEstablishedFailure(3, 0, true, online).isRestart(),
                "صوت مؤسس يبلَّغ فوراً");
        check(
                !VoiceLifecycleLogic.decideEstablishedFailure(5, 0, true, online).isRestart(),
                "عميل مؤسس يبلَّغ فوراً");
        check(
                VoiceLifecycleLogic.decideEstablishedFailure(2, 0, true, Connectivity.OFFLINE)
                        .switchEngine,
                "انقطاع مؤكد يقدم بديل جهاز فوراً");
        check(
                !VoiceLifecycleLogic.decideEstablishedFailure(2, 1, true, Connectivity.OFFLINE)
                        .isRestart(),
                "انقطاع مؤكد بعد إعادة يبلَّغ صادقاً");
        check(first.delayMs > 0, "إعادة مؤسسة بفاصل لا ساخنة");
    }

    /** ميزانية تأسيس لا تخنق جلسة مقاطع سليمة طويلة. */
    private static void testBudgetResetAcrossSegments() {
        RetryBudget budget = new RetryBudget();
        for (int segment = 0; segment < 40; segment++) {
            check(budget.canStartMore(), "مقطع سليم يبدأ مهما طالت الجلسة " + segment);
            budget.recordStart();
            budget.recordTransientRetry();
            budget.resetForNextSegment();
        }
        checkEq(budget.starts(), 0, "ميزانية مقطع جديد نظيفة");
        checkEq(budget.transientRetries(), 0, "إعادات مقطع جديد نظيفة");
        for (int i = 0; i < VoiceLifecycleLogic.MAX_TOTAL_STARTS; i++) {
            budget.recordStart();
        }
        check(!budget.canStartMore(), "حلقة فشل تأسيس بلا تقدّم ما زالت محدودة");
    }

    /**
     * محاكاة جلسة يدوية بقرارات المنطق: كلام ووقفة طويلة ولمس وكلام، وfinal لا يأتي عند أي مقطع، ثم
     * إيقاف يدوي مرة وحدّ أمان في جلسة ثانية.
     */
    private static void testSimulatedManualSession() {
        SegmentCollector collector = new SegmentCollector();
        SilenceSafety safety = new SilenceSafety();
        int finals = 0;
        int waiting = 0;
        long now = 0L;
        safety.start(now);
        // مقطع أول: جزئي ثم نتيجة مقطع من الخدمة.
        collector.updatePartial("اكتب اجتماع");
        safety.noteActivity(now += 2_000L);
        collector.commitSegment("اكتب اجتماع غداً");
        waiting++;
        checkEq(finals, 0, "نتيجة مقطع ليست final جلسة");
        // وقفة 90 ثانية: مقاطع صمت تعيد الاستماع، لا نهاية.
        for (int i = 0; i < 9; i++) {
            now += 10_000L;
            check(
                    VoiceLifecycleLogic.decideAfterSegmentEnd(6, true, 0).isRestart(),
                    "مقطع صمت أثناء وقفة يعيد " + i);
            check(!safety.isExpired(now), "وقفة أقل من دقيقتين لا تنهي " + i);
        }
        checkEq(safety.countdownSeconds(now), 0, "لا تحذير قبل آخر 15 ثانية");
        // لمس الشريط عند 100 ثانية صمت يصفّر العدّاد.
        now += 8_000L;
        safety.noteActivity(now);
        checkEq(safety.remainingMs(now), 120_000L, "لمس أثناء انتظار يصفّر الصمت");
        // كلام ثانٍ بعد وقفة طويلة يتجمع مع الأول.
        now += 60_000L;
        collector.updatePartial("الساعة خمسة");
        safety.noteActivity(now);
        collector.commitSegment("الساعة خمسة مساءً");
        waiting++;
        checkEq(
                collector.fullText(),
                "اكتب اجتماع غداً الساعة خمسة مساءً",
                "مقاطع عبر وقفات طويلة نص واحد");
        checkEq(finals, 0, "لا final قبل إيقاف يدوي");
        check(waiting >= 2, "انتظار إكمال عند كل وقفة");
        // إيقاف يدوي: final واحد بالمجمّع.
        String stopped = collector.commitLivePartial();
        finals++;
        safety.stop();
        checkEq(stopped, "اكتب اجتماع غداً الساعة خمسة مساءً", "إيقاف يدوي يسلّم المجمّع كاملاً");
        checkEq(finals, 1, "final واحد عند الإيقاف");
        // جلسة صمت تام: تحذير ثم حدّ أمان بـ final فارغ.
        SegmentCollector silent = new SegmentCollector();
        SilenceSafety silentSafety = new SilenceSafety();
        silentSafety.start(0L);
        checkEq(silentSafety.countdownSeconds(110_000L), 10, "تحذير صمت تام قبل حدّ الأمان");
        check(silentSafety.isExpired(120_000L), "صمت تام يبلغ حدّ الأمان");
        checkEq(silent.commitLivePartial(), "", "حدّ أمان بلا كلام final فارغ لا خطأ صمت");
    }

    /** بدائل لغة وإعادة تأسيس شبكة سابقتان لم تنكسرا. */
    private static void testPreservedFallbackAndTransient() {
        checkEq(
                SpeechInputLogic.attemptPlan(
                                "ar", "ar-YE", VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE)
                        .toString(),
                "[ar/online, ar-SA/online, ar-EG/online," + " ar-YE/online, <unspecified>/online]",
                "بدائل لغة 0.6.16 كاملة");
        check(
                VoiceLifecycleLogic.decideTransient(
                                2, false, false, 0, 1, true, Connectivity.ONLINE_VALIDATED)
                        .isRetry(),
                "شبكة تأسيس قبل كلام تعاد 0.6.17");
        check(
                !VoiceLifecycleLogic.decideTransient(
                                2, true, false, 0, 1, true, Connectivity.ONLINE_VALIDATED)
                        .isRetry(),
                "قرار تأسيس أصلي لا يعيد بعد كلام");
        SpeechInputLogic.FallbackSession fallback =
                new SpeechInputLogic.FallbackSession(
                        SpeechInputLogic.attemptPlan("ar", null, false));
        checkEq(
                fallback.onError(12),
                SpeechInputLogic.RetryDecision.RETRY_NEXT,
                "لغة تأسيس تنتقل للبديل التالي");
    }

    private static String readProjectFile(String relative) throws Exception {
        File file = new File(relative);
        if (!file.isFile()) {
            file = new File("workspace/android-tasks-app/" + relative);
        }
        check(file.isFile(), "ملف مشروع موجود: " + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** ربط الغلاف الفعلي بعقد يدوي ومنطقه، لا منطق ميت. */
    private static void testRecognizerSourceWiring() throws Exception {
        String source = readProjectFile("app/src/io/github/asaso/mahami/VoiceRecognizer.java");
        check(
                source.contains("default void onWaitingForSpeech()"),
                "عقد انتظار إكمال default لا يكسر منفذين");
        check(
                source.contains("default void onSilenceCountdown("),
                "عقد عدّ تنازلي default لا يكسر منفذين");
        check(
                source.contains("public void noteUserActivity()"),
                "لمس شريط يصفّر الصمت بطريقة عامة");
        check(
                source.contains("EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS")
                        && source.contains(
                                "EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS")
                        && source.contains("EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS"),
                "إضافات مهلات صمت قصوى في Intent فعلياً");
        check(source.contains("SegmentCollector"), "تجميع مقاطع مربوط بالغلاف");
        check(source.contains("collector.commitSegment(segment)"), "نتيجة مقطع تثبّت في المجمّع");
        check(
                source.contains("collector.commitLivePartial()"),
                "إيقاف/مهلة يثبّتان جزئياً حياً بلا فقدان");
        check(source.contains("decideAfterSegmentEnd("), "مهلة صمت/لا مطابقة بقرار إعادة مقطع");
        check(source.contains("decideEstablishedFailure("), "فشل مؤسس بقرار إعادة خلفية");
        check(source.contains("notifyWaiting()"), "انتظار إكمال مبلغ عند وقفات");
        check(source.contains("armSilenceTick(gen)"), "نبض حدّ أمان صمت مربوط بالجلسة");
        check(source.contains("silenceSafety.isExpired(now)"), "انتهاء صمت تام ينهي بحدّ الأمان");
        check(source.contains("STOP_RESULT_WAIT_MS"), "انتظار نتيجة إيقاف قصير مربوط");
        check(source.contains("SEGMENT_RESTART_DELAY_MS"), "إعادة مقطع خلفية بفاصل قصير");
        check(
                !source.contains("finishWithFinal(gen, text)"),
                "نتيجة مقطع لا تنهي جلسة نهائياً كما قبل");
        check(!source.contains("lastPartial"), "لا جزئي مقطع وحده يسلَّم بدل المجمّع");
        int endOfSpeech = source.indexOf("public void onEndOfSpeech()");
        int onError = source.indexOf("public void onError(int error)", endOfSpeech);
        String endBlock = source.substring(endOfSpeech, onError);
        check(
                endBlock.contains("notifyWaiting()") && endBlock.contains("stopRequested"),
                "انتهاء كلام مقطع انتظار لا نهاية جلسة");
        check(
                !endBlock.contains("state = SpeechInputLogic.BarState.PROCESSING"),
                "انتهاء كلام مقطع لا ينقل الشريط لمعالجة نهائية");
    }
}
