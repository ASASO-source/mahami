import io.github.asaso.mahami.VoiceBarView;

/**
 * اختبارات JVM لمنطق شريط الصوت البصري 0.6.15 النقي: تطبيع RMS بالـ dB، تنعيم الموجة واضمحلالها،
 * تاريخ الأعمدة، كسور ارتفاع الأعمدة في الاستماع والمعالجة، تنسيق المؤقت، وقواعد تمكين الأزرار حسب
 * الحالة.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر رسم View فعلي ولا لمس ولا قارئ شاشة؛ يُختبر المنطق
 * الخالص نفسه الذي يقود VoiceBarView. لأن المكوّن يرث LinearLayout يحتاج التشغيل android.jar على
 * مسار الفئات (مثل V4BackupTest): JAR=toolchain/android-sdk/platforms/android-36/android.jar
 * toolchain/jdk/bin/javac -encoding UTF-8 -cp $JAR \ -d /tmp/mahami-test \ $(find app/src build/gen
 * -name '*.java') \ tests/V0615VoiceBarTest.java toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp
 * /tmp/mahami-test:$JAR V0615VoiceBarTest
 */
public class V0615VoiceBarTest {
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
        testNormalizeRmsDb();
        testClampLevel();
        testSmoothAndDecay();
        testPushHistory();
        testBarFractionListening();
        testBarFractionProcessing();
        testFormatElapsed();
        testStateRules();
        System.out.println("V0615VoiceBarTest: " + passed + " فحصاً ناجحاً");
    }

    /** صمت المتعرف صفر، وعاليه واحد، وبينهما صعود رتيب. */
    private static void testNormalizeRmsDb() {
        checkNear(VoiceBarView.normalizeRmsDb(-2f), 0f, "صمت صفر");
        checkNear(VoiceBarView.normalizeRmsDb(-10f), 0f, "تحت الصمت صفر");
        checkNear(VoiceBarView.normalizeRmsDb(10f), 1f, "عالٍ واحد");
        checkNear(VoiceBarView.normalizeRmsDb(25f), 1f, "فوق العالي واحد");
        float previous = -1f;
        for (float db = -2f; db <= 10f; db += 0.5f) {
            float level = VoiceBarView.normalizeRmsDb(db);
            check(level > previous && level >= 0f && level <= 1f, "صعود رتيب عند " + db);
            previous = level;
        }
        // منحنى إدراكي: كلام هادئ عند 0dB يظهر بوضوح لا يذوب
        check(VoiceBarView.normalizeRmsDb(0f) > 0.25f, "كلام هادئ ظاهر");
        check(
                VoiceBarView.normalizeRmsDb(4f) > 0.55f && VoiceBarView.normalizeRmsDb(4f) < 0.75f,
                "كلام متوسط في المنتصف العلوي");
        checkNear(VoiceBarView.normalizeRmsDb(Float.NaN), 0f, "NaN صفر");
        checkNear(VoiceBarView.normalizeRmsDb(Float.NEGATIVE_INFINITY), 0f, "سالب لانهاية صفر");
        checkNear(VoiceBarView.normalizeRmsDb(Float.POSITIVE_INFINITY), 1f, "موجب لانهاية واحد");
    }

    private static void testClampLevel() {
        checkNear(VoiceBarView.clampLevel(0.5f), 0.5f, "وسط كما هو");
        checkNear(VoiceBarView.clampLevel(-0.5f), 0f, "سالب صفر");
        checkNear(VoiceBarView.clampLevel(1.5f), 1f, "زائد واحد");
        checkNear(VoiceBarView.clampLevel(Float.NaN), 0f, "NaN صفر");
        checkNear(VoiceBarView.clampLevel(Float.POSITIVE_INFINITY), 1f, "لانهاية واحد");
        checkNear(VoiceBarView.clampLevel(Float.NEGATIVE_INFINITY), 0f, "سالب لانهاية صفر");
    }

    /** صعود أسرع من هبوط، وتقارب للهدف، واضمحلال للصمت. */
    private static void testSmoothAndDecay() {
        float rise = VoiceBarView.smoothLevel(0f, 1f);
        float fall = 1f - VoiceBarView.smoothLevel(1f, 0f);
        check(rise > fall, "صعود أسرع من هبوط");
        checkNear(VoiceBarView.smoothLevel(0.5f, 0.5f), 0.5f, "ثبات عند الهدف");
        float level = 0f;
        for (int i = 0; i < 30; i++) {
            level = VoiceBarView.smoothLevel(level, 0.8f);
        }
        checkNear(level, 0.8f, "تقارب صاعد للهدف");
        for (int i = 0; i < 60; i++) {
            level = VoiceBarView.smoothLevel(level, 0f);
        }
        check(level < 0.01f, "تقارب هابط للصمت");
        checkNear(VoiceBarView.smoothLevel(Float.NaN, 1f), rise, "NaN حالي يعامل صفراً");
        checkNear(
                VoiceBarView.smoothLevel(0.5f, Float.NaN),
                VoiceBarView.smoothLevel(0.5f, 0f),
                "NaN هدف يعامل صفراً");

        float decayed = 1f;
        for (int i = 0; i < 20; i++) {
            decayed = VoiceBarView.decayLevel(decayed);
        }
        check(decayed > 0.3f && decayed < 0.4f, "اضمحلال ثانية نحو الثلث: " + decayed);
        checkNear(VoiceBarView.decayLevel(0f), 0f, "صفر يبقى صفراً");
        checkNear(VoiceBarView.decayLevel(Float.NaN), 0f, "اضمحلال NaN صفر");
    }

    /** الأحدث في النهاية، والإزاحة تحفظ الترتيب والطول. */
    private static void testPushHistory() {
        float[] history = new float[4];
        VoiceBarView.pushHistory(history, 0.1f);
        VoiceBarView.pushHistory(history, 0.2f);
        VoiceBarView.pushHistory(history, 0.3f);
        checkNear(history[0], 0f, "أقدم فارغ بعد ثلاث دفعات");
        checkNear(history[1], 0.1f, "ترتيب أول");
        checkNear(history[2], 0.2f, "ترتيب ثانٍ");
        checkNear(history[3], 0.3f, "الأحدث في النهاية");
        VoiceBarView.pushHistory(history, 2f);
        checkNear(history[0], 0.1f, "إزاحة تخرج الأقدم");
        checkNear(history[3], 1f, "دفع زائد يُقصّ لواحد");
        VoiceBarView.pushHistory(history, Float.NaN);
        checkNear(history[3], 0f, "دفع NaN صفر");
        check(VoiceBarView.pushHistory(null, 0.5f) == null, "تاريخ خالٍ آمن");
        float[] empty = new float[0];
        check(VoiceBarView.pushHistory(empty, 0.5f) == empty, "تاريخ فارغ آمن");
        float[] single = new float[1];
        VoiceBarView.pushHistory(single, 0.7f);
        checkNear(single[0], 0.7f, "عمود وحيد");
    }

    /** صمت بحد أدنى مرئي، وارتفاع رتيب مع المستوى، وغلاف وسط. */
    private static void testBarFractionListening() {
        int count = VoiceBarView.WAVE_BAR_COUNT;
        check(count >= 16, "أعمدة كافية للموجة");
        for (int i = 0; i < count; i++) {
            float silent = VoiceBarView.barFraction(0f, i, count, 0f, false);
            check(silent > 0f && silent <= 0.2f, "صمت بحد أدنى مرئي " + i);
            float loud = VoiceBarView.barFraction(1f, i, count, 0f, false);
            check(loud > silent && loud <= 1f, "عالٍ أعلى من صامت " + i);
        }
        float previous = -1f;
        for (float level = 0f; level <= 1.001f; level += 0.1f) {
            float fraction = VoiceBarView.barFraction(level, count / 2, count, 0f, false);
            check(fraction >= previous, "ارتفاع رتيب مع المستوى");
            previous = fraction;
        }
        float middle = VoiceBarView.barFraction(1f, count / 2, count, 0f, false);
        float edge = VoiceBarView.barFraction(1f, 0, count, 0f, false);
        check(middle > edge, "غلاف يرفع الوسط عن الطرف");
        checkNear(
                VoiceBarView.barFraction(Float.NaN, 3, count, 0f, false),
                VoiceBarView.barFraction(0f, 3, count, 0f, false),
                "NaN مستوى كالصمت");
        check(VoiceBarView.barFraction(1f, -1, count, 0f, false) > 0f, "مؤشر سالب آمن");
        check(VoiceBarView.barFraction(1f, count, count, 0f, false) > 0f, "مؤشر زائد آمن");
        check(VoiceBarView.barFraction(1f, 0, 0, 0f, false) > 0f, "عدد صفر آمن");
    }

    /** معالجة: موجة مسافرة بلا صوت، ضمن حدود، وتتحرك بالطور. */
    private static void testBarFractionProcessing() {
        int count = VoiceBarView.WAVE_BAR_COUNT;
        for (float phase = 0f; phase < 2f; phase += 0.25f) {
            for (int i = 0; i < count; i++) {
                float fraction = VoiceBarView.barFraction(0f, i, count, phase, true);
                check(fraction >= 0.1f && fraction <= 0.7f, "معالجة ضمن حدود " + i + "/" + phase);
                checkNear(
                        VoiceBarView.barFraction(1f, i, count, phase, true),
                        fraction,
                        "معالجة لا تعتمد على الصوت");
            }
        }
        float atPhase0 = VoiceBarView.barFraction(0f, 5, count, 0f, true);
        float atPhaseHalf = VoiceBarView.barFraction(0f, 5, count, 0.5f, true);
        check(Math.abs(atPhase0 - atPhaseHalf) > 0.1f, "موجة المعالجة تتحرك بالطور");
        checkNear(
                VoiceBarView.barFraction(0f, 5, count, Float.NaN, true),
                0.38f,
                "طور NaN قيمة وسطى آمنة");
    }

    private static void testFormatElapsed() {
        checkEq(VoiceBarView.formatElapsed(0), "0:00", "صفر");
        checkEq(VoiceBarView.formatElapsed(999), "0:00", "تحت ثانية");
        checkEq(VoiceBarView.formatElapsed(7000), "0:07", "سبع ثوانٍ");
        checkEq(VoiceBarView.formatElapsed(754000), "12:34", "دقائق وثوانٍ");
        checkEq(VoiceBarView.formatElapsed(3599000), "59:59", "قبل الساعة");
        checkEq(VoiceBarView.formatElapsed(3723000), "1:02:03", "ساعة ودقائق وثوانٍ");
        checkEq(VoiceBarView.formatElapsed(-5000), "0:00", "سالب صفر");
    }

    /** إلغاء دائماً، وإيقاف/اعتماد للاستماع، وإعادة للخطأ. */
    private static void testStateRules() {
        checkEq(
                VoiceBarView.clampState(VoiceBarView.STATE_LISTENING),
                VoiceBarView.STATE_LISTENING,
                "استماع صالح");
        checkEq(
                VoiceBarView.clampState(VoiceBarView.STATE_PROCESSING),
                VoiceBarView.STATE_PROCESSING,
                "معالجة صالحة");
        checkEq(
                VoiceBarView.clampState(VoiceBarView.STATE_ERROR),
                VoiceBarView.STATE_ERROR,
                "خطأ صالح");
        checkEq(VoiceBarView.clampState(99), VoiceBarView.STATE_LISTENING, "فاسد يرجع للاستماع");
        checkEq(VoiceBarView.clampState(-1), VoiceBarView.STATE_LISTENING, "سالب يرجع للاستماع");

        check(VoiceBarView.isStopEnabled(VoiceBarView.STATE_LISTENING), "إيقاف في الاستماع");
        check(!VoiceBarView.isStopEnabled(VoiceBarView.STATE_PROCESSING), "لا إيقاف في المعالجة");
        check(!VoiceBarView.isStopEnabled(VoiceBarView.STATE_ERROR), "لا إيقاف في الخطأ");
        check(VoiceBarView.isAcceptEnabled(VoiceBarView.STATE_LISTENING), "اعتماد في الاستماع");
        check(
                !VoiceBarView.isAcceptEnabled(VoiceBarView.STATE_PROCESSING),
                "لا اعتماد في المعالجة");
        check(!VoiceBarView.isAcceptEnabled(VoiceBarView.STATE_ERROR), "لا اعتماد في الخطأ");
        for (int state :
                new int[] {
                    VoiceBarView.STATE_LISTENING,
                    VoiceBarView.STATE_PROCESSING,
                    VoiceBarView.STATE_ERROR,
                    99
                }) {
            check(VoiceBarView.isCancelEnabled(state), "إلغاء دائماً " + state);
        }
        check(VoiceBarView.isRetryEnabled(VoiceBarView.STATE_ERROR), "إعادة في الخطأ");
        check(!VoiceBarView.isRetryEnabled(VoiceBarView.STATE_LISTENING), "لا إعادة في الاستماع");
        check(!VoiceBarView.isRetryEnabled(VoiceBarView.STATE_PROCESSING), "لا إعادة في المعالجة");
        check(VoiceBarView.MIN_TOUCH_DP >= 48, "هدف لمس 48 على الأقل");
    }
}
