import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.VoiceBarView;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لواجهة الصوت اليدوية 0.6.18 النقية: حالة انتظار صامت لا توحي بالتوقف (أزرار مفعّلة
 * وموجة هادئة حية)، عدّ تنبيه أمان الصمت (قصّ/ظهور/إعلان/صياغة)، بقاء النص الجزئي مع الانتظار
 * والتنبيه، ترجمة النصين الجديدين للغات الست مع بقاء %d، وفحوص مصدر تثبت ربط BaseActivity بعقد
 * المحرك (onWaitingForSpeech/ onSilenceCountdown/noteUserActivity) ولمس الشريط.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر رسم View فعلي ولا لمس ولا مؤقت جداري ولا خدمة تعرف؛
 * يُختبر المنطق الخالص نفسه الذي يقود VoiceBarView وربط المصدر. يحتاج android.jar على مسار الفئات
 * لأن VoiceBarView يرث LinearLayout: JAR=toolchain/android-sdk/platforms/android-36/android.jar
 * toolchain/jdk/bin/javac -encoding UTF-8 -cp $JAR \ -d /tmp/mahami-test \ $(find app/src build/gen
 * -name '*.java') \ tests/V0618VoiceBarManualTest.java toolchain/jdk/bin/java -Dfile.encoding=UTF-8
 * \ -cp /tmp/mahami-test:$JAR V0618VoiceBarManualTest (من جذر المشروع حتى تجد فحوص المصدر ملفاتها.)
 */
public class V0618VoiceBarManualTest {
    private static int passed = 0;

    private static final String WAITING_KEY = "ما زال يستمع — بانتظار إكمال كلامك…";
    private static final String WARNING_KEY =
            "سيتوقف الاستماع بعد %d ثانية من الصمت — تكلّم أو المس الشريط للمتابعة";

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
        testWaitingStateRules();
        testSilenceCountdownLogic();
        testWaitingTextKeepsPartial();
        testWaitingWave();
        testNewStringsTranslated();
        testSourceWiring();
        System.out.println("V0618VoiceBarManualTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * انتظار = استماع نشط: إيقاف مربع واعتماد وحذف مفعّلة، لا إعادة محاولة، ولا تجميد مؤقت بينه
     * وبين الاستماع (قاعدة isActiveListening التي يقودها setState).
     */
    private static void testWaitingStateRules() {
        int waiting = VoiceBarView.STATE_WAITING;
        checkEq(VoiceBarView.clampState(waiting), waiting, "انتظار حالة صالحة");
        check(VoiceBarView.isActiveListening(waiting), "انتظار استماع نشط");
        check(VoiceBarView.isActiveListening(VoiceBarView.STATE_LISTENING), "استماع نشط");
        check(!VoiceBarView.isActiveListening(VoiceBarView.STATE_PREPARING), "تجهيز غير نشط");
        check(!VoiceBarView.isActiveListening(VoiceBarView.STATE_PROCESSING), "معالجة غير نشطة");
        check(!VoiceBarView.isActiveListening(VoiceBarView.STATE_ERROR), "خطأ غير نشط");
        check(VoiceBarView.isStopEnabled(waiting), "إيقاف مربع مفعّل أثناء الانتظار");
        check(VoiceBarView.isAcceptEnabled(waiting), "اعتماد مفعّل أثناء الانتظار");
        check(VoiceBarView.isCancelEnabled(waiting), "حذف مفعّل أثناء الانتظار");
        check(!VoiceBarView.isRetryEnabled(waiting), "لا إعادة أثناء الانتظار");
        check(
                !VoiceBarView.isActionVisible(
                        waiting, VoiceBarView.ACTION_RETRY, VoiceBarView.ACTION_RETRY, true, true),
                "أزرار خطأ مخفية أثناء الانتظار");
        // حالات قديمة لم تنكسر بإضافة الانتظار.
        check(
                !VoiceBarView.isStopEnabled(VoiceBarView.STATE_PREPARING),
                "إيقاف معطّل في التجهيز كما كان");
        check(
                !VoiceBarView.isAcceptEnabled(VoiceBarView.STATE_PROCESSING),
                "اعتماد معطّل في المعالجة كما كان");
        checkEq(
                VoiceBarView.clampState(99),
                VoiceBarView.STATE_LISTENING,
                "فاسد يرجع للاستماع كما كان");
    }

    /** عدّ الصمت: قصّ، ظهور في الانتظار فقط، إعلان مقتصد. */
    private static void testSilenceCountdownLogic() {
        checkEq(VoiceBarView.clampSilenceSeconds(15), 15, "15 كما هي");
        checkEq(VoiceBarView.clampSilenceSeconds(1), 1, "1 كما هي");
        checkEq(VoiceBarView.clampSilenceSeconds(0), 0, "صفر مسح");
        checkEq(VoiceBarView.clampSilenceSeconds(-3), 0, "سالب مسح");
        checkEq(VoiceBarView.clampSilenceSeconds(99999), 3600, "سقف ساعة");

        int waiting = VoiceBarView.STATE_WAITING;
        check(VoiceBarView.countdownVisible(waiting, 15), "تنبيه ظاهر في الانتظار");
        check(VoiceBarView.countdownVisible(waiting, 1), "تنبيه ظاهر عند ثانية");
        check(!VoiceBarView.countdownVisible(waiting, 0), "صفر يخفي التنبيه");
        check(
                !VoiceBarView.countdownVisible(VoiceBarView.STATE_LISTENING, 15),
                "لا تنبيه في الاستماع العادي");
        check(
                !VoiceBarView.countdownVisible(VoiceBarView.STATE_PROCESSING, 15),
                "لا تنبيه في المعالجة");
        check(!VoiceBarView.countdownVisible(VoiceBarView.STATE_ERROR, 15), "لا تنبيه في الخطأ");
        check(
                !VoiceBarView.countdownVisible(VoiceBarView.STATE_PREPARING, 15),
                "لا تنبيه في التجهيز");

        check(VoiceBarView.shouldAnnounceCountdown(0, 15), "إعلان عند بدء العدّ");
        check(!VoiceBarView.shouldAnnounceCountdown(15, 14), "لا إعلان كل ثانية");
        check(!VoiceBarView.shouldAnnounceCountdown(6, 6), "لا إعلان مكرر");
        check(VoiceBarView.shouldAnnounceCountdown(6, 5), "إعلان عند خمس ثوانٍ");
        check(VoiceBarView.shouldAnnounceCountdown(15, 5), "إعلان عند قفزة لخمس");
        check(!VoiceBarView.shouldAnnounceCountdown(5, 4), "لا إعلان بعد الخمس");
        check(!VoiceBarView.shouldAnnounceCountdown(5, 0), "لا إعلان عند المسح");

        String formatted = VoiceBarView.formatSilenceWarning(WARNING_KEY, 12);
        check(
                formatted.contains("12") && !formatted.contains("%d"),
                "صياغة الثواني في القالب: " + formatted);
        check(VoiceBarView.formatSilenceWarning(WARNING_KEY, 0).isEmpty(), "صفر بلا نص تنبيه");
        check(VoiceBarView.formatSilenceWarning(WARNING_KEY, -1).isEmpty(), "سالب بلا نص تنبيه");
        check(VoiceBarView.formatSilenceWarning(null, 9).isEmpty(), "قالب خالٍ يخفي");
        check(VoiceBarView.formatSilenceWarning("", 9).isEmpty(), "قالب فارغ يخفي");
        checkEq(
                VoiceBarView.formatSilenceWarning("تنبيه", 9),
                "تنبيه 9",
                "قالب بلا موضع يلحق العدد");
        checkEq(VoiceBarView.formatSilenceWarning("%d", 99999), "3600", "صياغة بعد القصّ");
    }

    /** النص الجزئي لا يضيع مع حالة الانتظار أو غياب التسمية. */
    private static void testWaitingTextKeepsPartial() {
        String partial = "اجتماع غداً الساعة الخامسة";
        String both = VoiceBarView.waitingStatusText(partial, WAITING_KEY);
        check(
                both.startsWith(WAITING_KEY) && both.contains(partial),
                "حالة انتظار ثم نص كامل: " + both);
        checkEq(VoiceBarView.waitingStatusText("", WAITING_KEY), WAITING_KEY, "انتظار بلا نص بعد");
        checkEq(VoiceBarView.waitingStatusText(partial, ""), partial, "نص وحده بلا تسمية");
        checkEq(VoiceBarView.waitingStatusText(null, null), "", "خالٍ آمن");
        checkEq(VoiceBarView.waitingStatusText(partial, null), partial, "تسمية خالية آمنة");
        // تنبيه العدّ مستقل عن النص فلا يحل محله.
        String warning = VoiceBarView.formatSilenceWarning(WARNING_KEY, 7);
        check(!warning.contains(partial) && both.contains(partial), "تنبيه ونص منفصلان بلا فقدان");

        VoiceBarView.Labels labels = new VoiceBarView.Labels();
        labels.waiting = WAITING_KEY;
        labels.silenceWarning = WARNING_KEY;
        checkEq(labels.waiting, WAITING_KEY, "حقل تسمية انتظار");
        checkEq(labels.silenceWarning, WARNING_KEY, "حقل قالب تنبيه");
    }

    /**
     * موجة الانتظار في الصمت هادئة لكن حية متحركة بالطور، وترتفع مع مستوى صوت فعلي، وآمنة مع طور
     * فاسد.
     */
    private static void testWaitingWave() {
        int count = VoiceBarView.WAVE_BAR_COUNT;
        float min = 1f;
        float max = 0f;
        for (float phase = 0f; phase < 2f; phase += 0.1f) {
            for (int i = 0; i < count; i++) {
                float fraction = VoiceBarView.barFraction(0f, i, count, phase, false, false, true);
                check(
                        fraction >= 0.10f && fraction <= 0.35f,
                        "موجة انتظار صامتة هادئة " + i + "/" + phase + ": " + fraction);
                min = Math.min(min, fraction);
                max = Math.max(max, fraction);
            }
        }
        check(max - min > 0.08f, "موجة انتظار حية متحركة لا ساكنة: " + min + ".." + max);
        float quiet = VoiceBarView.barFraction(0f, count / 2, count, 0f, false, false, true);
        float loud = VoiceBarView.barFraction(1f, count / 2, count, 0f, false, false, true);
        check(loud > quiet + 0.3f && loud <= 1f, "موجة انتظار تستجيب صوتاً فعلياً");
        float nan = VoiceBarView.barFraction(0f, 3, count, Float.NaN, false, false, true);
        check(nan >= 0.10f && nan <= 0.35f, "طور فاسد آمن");
        // موجات الحالات القديمة لم تنكسر بالحمل الجديد.
        float listening = VoiceBarView.barFraction(0f, 3, count, 0f, false);
        check(listening <= 0.2f, "استماع صامت كما كان");
        float preparing = VoiceBarView.barFraction(0f, 3, count, 0.5f, false, true);
        check(preparing >= 0.10f && preparing <= 1f, "تجهيز كما كان");
    }

    /** النصان الجديدان مترجمان للغات الست و%d باقٍ في الكل. */
    private static void testNewStringsTranslated() {
        String[] keys = {WAITING_KEY, WARNING_KEY};
        for (String key : keys) {
            checkEq(I18n.translate("ar", key), key, "عربي أصل: " + key);
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                String translated = I18n.translate(lang, key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "مترجم " + lang + ": " + key);
            }
        }
        for (String lang : I18n.LANGUAGES) {
            String warning = I18n.translate(lang, WARNING_KEY);
            check(warning.contains("%d"), "%d باقٍ في تنبيه " + lang);
            String formatted = VoiceBarView.formatSilenceWarning(warning, 15);
            check(
                    formatted.contains("15") && !formatted.contains("%d"),
                    "تنبيه مصاغ " + lang + ": " + formatted);
        }
        check(I18n.isRtlLanguage("ar") && I18n.isRtlLanguage("ur"), "عربي/أردي RTL");
        check(
                !I18n.isRtlLanguage("en")
                        && !I18n.isRtlLanguage("fr")
                        && !I18n.isRtlLanguage("es")
                        && !I18n.isRtlLanguage("tr"),
                "بقية اللغات LTR");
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
     * ربط المصدر: BaseActivity يستقبل عقد المحرك حرفياً ويمرره للشريط، ولمس الشريط يصفّر الصمت
     * ويخفي التنبيه، وتسميتا الانتظار/التنبيه من I18n.
     */
    private static void testSourceWiring() throws Exception {
        String base = readProjectFile("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(base.contains("public void onWaitingForSpeech()"), "ربط onWaitingForSpeech");
        check(base.contains("voiceBar.showWaiting()"), "انتظار يصل الشريط");
        check(base.contains("public void onSilenceCountdown("), "ربط onSilenceCountdown");
        check(base.contains("voiceBar.setSilenceCountdown(secondsRemaining)"), "عدّ يصل الشريط");
        check(base.contains("voiceRecognizer.noteUserActivity()"), "لمس يصفّر صمت المحرك");
        check(base.contains("bar.clearSilenceCountdown()"), "لمس يخفي التنبيه");
        check(base.contains("voiceLabels.waiting"), "تسمية انتظار مربوطة");
        check(base.contains("voiceLabels.silenceWarning"), "قالب تنبيه مربوط");
        check(base.contains(WAITING_KEY), "مفتاح انتظار في القاعدة");
        check(base.contains(WARNING_KEY), "مفتاح تنبيه في القاعدة");

        String bar = readProjectFile("app/src/io/github/asaso/mahami/VoiceBarView.java");
        check(bar.contains("STATE_WAITING = 4"), "حالة انتظار في الشريط");
        check(bar.contains("dispatchTouchEvent"), "لمس الشريط ملتقط");
        check(bar.contains("listener.onBarTouched()"), "لمس يصل المضيف");
        check(bar.contains("default void onBarTouched()"), "لمس اختياري لا يكسر مستمعين قائمين");
        check(bar.contains("warningRow.setVisibility"), "رقاقة تنبيه تظهر وتختفي");
    }
}
