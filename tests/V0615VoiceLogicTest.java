import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.SpeechInputLogic.BarEvent;
import io.github.asaso.mahami.SpeechInputLogic.BarState;
import io.github.asaso.mahami.SpeechInputLogic.BarStateMachine;
import io.github.asaso.mahami.SpeechInputLogic.Dictation;
import io.github.asaso.mahami.SpeechInputLogic.ErrorKind;
import io.github.asaso.mahami.SpeechInputLogic.Merge;

/**
 * اختبارات JVM لمنطق محرك التعرف داخل التطبيق 0.6.15: آلة حالة شريط الاستماع، تحويل RMS لمستوى موجة
 * منعم، تنسيق مؤقت mm:ss، جلسة إملاء جزئي/نهائي عند المؤشر دون فقدان المكتوب، تصنيف أخطاء خدمة
 * التعرف لمفاتيح ترجمة، وسْم Locale ومواصفة داخل التطبيق، مع بقاء مواصفة المنبثق النظامي القديمة
 * كما هي.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر SpeechRecognizer فعلي ولا إذن ميكروفون ولا خدمة
 * تعرف؛ يُختبر المنطق الخالص الذي يقود VoiceRecognizer وشريط الاستماع.
 */
public class V0615VoiceLogicTest {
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
        testBarStateMachine();
        testWaveLevel();
        testWaveBars();
        testFormatElapsed();
        testDictationPartialFinal();
        testDictationPreservesWritten();
        testDictationCancelAndEmpty();
        testErrorClassification();
        testErrorKeysAndRetry();
        testLocaleTagAndInAppSpec();
        System.out.println("V0615VoiceLogicTest: " + passed + " فحصاً ناجحاً");
    }

    /** دورة الشريط الكاملة وانتقالات لا معنى لها بأمان. */
    private static void testBarStateMachine() {
        BarStateMachine bar = new BarStateMachine();
        checkEq(bar.state(), BarState.IDLE, "يبدأ خاملاً");
        check(!bar.isActive(), "خامل غير نشط");
        check(SpeechInputLogic.canStart(bar.state()), "يصح البدء");
        check(!SpeechInputLogic.canStop(bar.state()), "لا إيقاف في الخمول");
        checkEq(bar.onEvent(BarEvent.STOP), BarState.IDLE, "إيقاف خامل لا يغيّر");
        checkEq(bar.onEvent(BarEvent.FINAL), BarState.IDLE, "نهائي متأخر خامل لا يغيّر");
        checkEq(bar.onEvent(BarEvent.START), BarState.LISTENING, "بدء للاستماع");
        check(bar.isActive(), "استماع نشط");
        check(!SpeechInputLogic.canStart(bar.state()), "لا بدء مزدوج");
        check(SpeechInputLogic.canStop(bar.state()), "يصح الإيقاف");
        checkEq(bar.onEvent(BarEvent.START), BarState.LISTENING, "بدء أثناء الاستماع لا يغيّر");
        checkEq(bar.onEvent(BarEvent.STOP), BarState.PROCESSING, "إيقاف للمعالجة");
        check(bar.isActive(), "معالجة نشطة");
        checkEq(bar.onEvent(BarEvent.STOP), BarState.PROCESSING, "إيقاف مزدوج لا يغيّر");
        checkEq(bar.onEvent(BarEvent.FINAL), BarState.IDLE, "نهائي للخمول");
        // صمت تلقائي: استماع ← معالجة ← خطأ ← إعادة بدء
        bar.onEvent(BarEvent.START);
        checkEq(bar.onEvent(BarEvent.SPEECH_ENDED), BarState.PROCESSING, "انتهاء كلام للمعالجة");
        checkEq(bar.onEvent(BarEvent.ERROR), BarState.ERROR, "خطأ بعد المعالجة");
        check(!bar.isActive(), "خطأ غير نشط");
        check(SpeechInputLogic.canStart(bar.state()), "إعادة بعد خطأ تصح");
        checkEq(bar.onEvent(BarEvent.START), BarState.LISTENING, "إعادة بدء من الخطأ");
        checkEq(bar.onEvent(BarEvent.ERROR), BarState.ERROR, "خطأ أثناء الاستماع");
        checkEq(bar.onEvent(BarEvent.DISMISS), BarState.IDLE, "إغلاق الخطأ للخمول");
        // إلغاء من أي حالة نشطة
        bar.onEvent(BarEvent.START);
        checkEq(bar.onEvent(BarEvent.CANCEL), BarState.IDLE, "إلغاء استماع للخمول");
        bar.onEvent(BarEvent.START);
        bar.onEvent(BarEvent.STOP);
        checkEq(bar.onEvent(BarEvent.CANCEL), BarState.IDLE, "إلغاء معالجة للخمول");
        // نهائي مباشر من الاستماع (خدمة سريعة) وفاسد آمن
        bar.onEvent(BarEvent.START);
        checkEq(bar.onEvent(BarEvent.FINAL), BarState.IDLE, "نهائي من الاستماع للخمول");
        checkEq(
                SpeechInputLogic.transition(null, BarEvent.START),
                BarState.LISTENING,
                "حالة فارغة كالخمول");
        checkEq(
                SpeechInputLogic.transition(BarState.LISTENING, null),
                BarState.LISTENING,
                "حدث فارغ لا يغيّر");
        bar.onEvent(BarEvent.START);
        bar.reset();
        checkEq(bar.state(), BarState.IDLE, "تصفير قسري للخمول");
    }

    /** RMS ديسيبل لمستوى 0..1 مقصوص ومنعم بلا ارتجاف. */
    private static void testWaveLevel() {
        checkNear(SpeechInputLogic.waveLevel(-2f), 0f, "صمت صفر");
        checkNear(SpeechInputLogic.waveLevel(10f), 1f, "عالٍ كامل");
        checkNear(SpeechInputLogic.waveLevel(4f), 0.5f, "وسط نصف");
        checkNear(SpeechInputLogic.waveLevel(-30f), 0f, "تحت الحد يُقصّ لصفر");
        checkNear(SpeechInputLogic.waveLevel(40f), 1f, "فوق الحد يُقصّ لكامل");
        checkNear(SpeechInputLogic.waveLevel(Float.NaN), 0f, "فاسد صفر");
        checkNear(SpeechInputLogic.waveLevel(Float.POSITIVE_INFINITY), 1f, "لانهاية كامل");
        checkNear(SpeechInputLogic.waveLevel(Float.NEGATIVE_INFINITY), 0f, "سالب لانهاية صفر");
        // تنعيم: صعود أسرع من هبوط، ودائماً داخل 0..1
        float up = SpeechInputLogic.smoothWaveLevel(0f, 10f);
        checkNear(up, 0.55f, "صعود منعم سريع");
        float down = SpeechInputLogic.smoothWaveLevel(1f, -2f);
        checkNear(down, 0.82f, "هبوط منعم بطيء");
        check(up > 1f - down, "الصعود أسرع من الهبوط");
        float level = 0f;
        for (int i = 0; i < 30; i++) {
            level = SpeechInputLogic.smoothWaveLevel(level, 10f);
        }
        check(level > 0.99f && level <= 1f, "يستقر عند الكامل");
        for (int i = 0; i < 60; i++) {
            level = SpeechInputLogic.smoothWaveLevel(level, -2f);
        }
        check(level >= 0f && level < 0.01f, "يستقر عند الصفر");
        checkNear(SpeechInputLogic.smoothWaveLevel(Float.NaN, 4f), 0.275f, "سابق فاسد كصفر");
        checkNear(SpeechInputLogic.smoothWaveLevel(5f, 10f), 1f, "سابق فوق الحد يُضبط");
        checkNear(SpeechInputLogic.smoothWaveLevel(-1f, -2f), 0f, "سابق تحت الحد يُضبط");
    }

    /** أعمدة موجة متفاوتة حتمياً والأوسط أعلى. */
    private static void testWaveBars() {
        int count = 9;
        float center = SpeechInputLogic.waveBarLevel(1f, 4, count);
        float edge = SpeechInputLogic.waveBarLevel(1f, 0, count);
        check(center > edge, "الأوسط أعلى من الطرف");
        check(edge > 0f, "الطرف لا يختفي عند الكلام");
        for (int i = 0; i < count; i++) {
            float bar = SpeechInputLogic.waveBarLevel(0.7f, i, count);
            check(bar >= 0f && bar <= 0.7f, "عمود داخل المستوى " + i);
            checkNear(bar, SpeechInputLogic.waveBarLevel(0.7f, i, count), "حتمي بلا عشوائية " + i);
        }
        checkNear(SpeechInputLogic.waveBarLevel(0f, 4, count), 0f, "صمت أعمدة صفر");
        checkNear(SpeechInputLogic.waveBarLevel(0.5f, 0, 1), 0.5f, "عمود وحيد كالمستوى");
        checkNear(SpeechInputLogic.waveBarLevel(0.5f, 9, count), 0.5f, "موضع فاسد كالمستوى");
        checkNear(SpeechInputLogic.waveBarLevel(Float.NaN, 4, count), 0f, "مستوى فاسد صفر");
        check(SpeechInputLogic.waveBarLevel(2f, 4, count) <= 1f, "مستوى فوق الحد يُقصّ");
    }

    /** مؤقت mm:ss ثابت العرض ولا يقفز مع اللغة. */
    private static void testFormatElapsed() {
        checkEq(SpeechInputLogic.formatElapsed(0), "00:00", "صفر");
        checkEq(SpeechInputLogic.formatElapsed(999), "00:00", "تحت ثانية");
        checkEq(SpeechInputLogic.formatElapsed(1000), "00:01", "ثانية");
        checkEq(SpeechInputLogic.formatElapsed(9000), "00:09", "ثوانٍ برقم واحد تُحشى");
        checkEq(SpeechInputLogic.formatElapsed(59_999), "00:59", "قبل الدقيقة");
        checkEq(SpeechInputLogic.formatElapsed(60_000), "01:00", "دقيقة");
        checkEq(SpeechInputLogic.formatElapsed(754_000), "12:34", "دقائق وثوانٍ");
        checkEq(SpeechInputLogic.formatElapsed(3_599_000), "59:59", "قبل الساعة");
        checkEq(SpeechInputLogic.formatElapsed(3_600_000), "60:00", "دقائق تتجاوز 59");
        checkEq(SpeechInputLogic.formatElapsed(7_503_000), "125:03", "دقائق بثلاثة أرقام");
        checkEq(SpeechInputLogic.formatElapsed(-5000), "00:00", "سالب صفر");
        checkEq(SpeechInputLogic.formatElapsedSeconds(75), "01:15", "ثوانٍ مباشرة");
        checkEq(SpeechInputLogic.formatElapsedSeconds(-1), "00:00", "ثوانٍ سالبة صفر");
    }

    /** جزئي يستبدل سابقه ونهائي يحل محله بلا تراكم. */
    private static void testDictationPartialFinal() {
        Dictation session = new Dictation("", 0, 0);
        checkEq(session.current().text, "", "يبدأ كالأصلي");
        checkEq(session.updatePartial("اجتماع").text, "اجتماع", "جزئي أول");
        checkEq(session.updatePartial("اجتماع بكرة").text, "اجتماع بكرة", "جزئي يستبدل لا يلحق");
        checkEq(session.updatePartial("اجتماع بكرة خمسة").text, "اجتماع بكرة خمسة", "جزئي أطول");
        checkEq(session.spokenText(), "اجتماع بكرة خمسة", "المنطوق الحالي");
        Merge done = session.commitFinal("اجتماع بكرة الساعة خمسة");
        checkEq(done.text, "اجتماع بكرة الساعة خمسة", "نهائي يحل محل الجزئي");
        checkEq(done.cursor, done.text.length(), "مؤشر بعد النهائي");
        check(session.isCommitted(), "مثبت بعد النهائي");
        checkEq(session.updatePartial("متأخر").text, done.text, "جزئي بعد التثبيت يُهمل");
        // جزئي فارغ عابر لا يمحو الظاهر
        Dictation second = new Dictation("مسودة", 5, 5);
        second.updatePartial("تكملة");
        checkEq(second.updatePartial("").text, "مسودة تكملة", "جزئي فارغ لا يمحو");
        checkEq(second.updatePartial(null).text, "مسودة تكملة", "جزئي فارغ القيمة لا يمحو");
        checkEq(
                second.updatePartial("  تكملة أطول  ").text,
                "مسودة تكملة أطول",
                "جزئي يُقصّ أطرافه");
    }

    /** المكتوب حول المؤشر محفوظ في كل مراحل الإملاء. */
    private static void testDictationPreservesWritten() {
        Dictation middle = new Dictation("قبل بعد", 3, 3);
        checkEq(middle.updatePartial("وسط").text, "قبل وسط بعد", "جزئي وسطاً بمسافتين");
        Merge done = middle.commitFinal("في الوسط");
        checkEq(done.text, "قبل في الوسط بعد", "نهائي وسطاً يحفظ الطرفين");
        checkEq(done.cursor, "قبل في الوسط".length(), "مؤشر بعد النهائي الوسطي");
        // تحديد مظلل يُستبدل وحده
        Dictation selection = new Dictation("اجتماع الاثنين صباحاً", 7, 14);
        checkEq(
                selection.updatePartial("الثلاثاء").text,
                "اجتماع الثلاثاء صباحاً",
                "جزئي يستبدل التحديد");
        checkEq(
                selection.commitFinal("الأربعاء").text,
                "اجتماع الأربعاء صباحاً",
                "نهائي يستبدل التحديد");
        // بلا مؤشر: إلحاق بالنهاية، وترقيم ملتصق بلا مسافة زائدة
        Dictation append = new Dictation("مرحبا.", -1, -1);
        checkEq(append.commitFinal("أهلاً").text, "مرحبا. أهلاً", "إلحاق بعد ترقيم بمسافة");
        Dictation beforePunct = new Dictation("مرحبا.", 5, 5);
        checkEq(beforePunct.commitFinal("أهلاً").text, "مرحبا أهلاً.", "قبل ترقيم ملتصق");
        // حدود فاسدة/معكوسة آمنة ولا تفقد النص
        Dictation wild = new Dictation("أ ب ج", 99, -99);
        Merge wildDone = wild.commitFinal("س");
        check(
                wildDone.text.contains("أ ب ج") && wildDone.text.contains("س"),
                "حدود فاسدة تحفظ النص");
        Dictation reversed = new Dictation("أ ب ج", 4, 2);
        Merge reversedDone = reversed.commitFinal("س");
        check(
                reversedDone.cursor >= 0 && reversedDone.cursor <= reversedDone.text.length(),
                "تحديد معكوس مؤشره آمن");
        Dictation nullBase = new Dictation(null, 0, 0);
        checkEq(nullBase.commitFinal("نص").text, "نص", "أصلي فارغ القيمة");
    }

    /** إلغاء يعيد الأصلي، ونهائي فارغ لا يضيع الجزئي. */
    private static void testDictationCancelAndEmpty() {
        Dictation session = new Dictation("مسودة مهمة", 5, 5);
        session.updatePartial("جزئي ظاهر");
        Merge cancelled = session.cancel();
        checkEq(cancelled.text, "مسودة مهمة", "إلغاء يزيل الجزئي ويعيد الأصلي");
        checkEq(cancelled.cursor, 5, "إلغاء يعيد موضع المؤشر");
        checkEq(session.spokenText(), "", "إلغاء يصفر المنطوق");
        check(!session.isCommitted(), "إلغاء غير مثبت");
        // نهائي فارغ مع جزئي: الجزئي يبقى
        Dictation salvage = new Dictation("", 0, 0);
        salvage.updatePartial("كلام تشكل");
        checkEq(salvage.commitFinal("").text, "كلام تشكل", "نهائي فارغ يبقي الجزئي");
        Dictation salvageNull = new Dictation("قبل", 3, 3);
        salvageNull.updatePartial("بعد");
        checkEq(salvageNull.commitFinal(null).text, "قبل بعد", "نهائي فارغ القيمة يبقي الجزئي");
        // فارغ بلا جزئي: الحقل كما كان
        Dictation empty = new Dictation("كما هو", 2, 2);
        checkEq(empty.commitFinal("  ").text, "كما هو", "فارغ بلا جزئي لا يغيّر");
        check(empty.isCommitted(), "فارغ بلا جزئي مثبت شكلياً");
    }

    /** كل رمز نظامي لنوعه، والخاص بالتطبيق لغير المتاح. */
    private static void testErrorClassification() {
        // قيم SpeechRecognizer الحرفية نفسها
        checkEq(SpeechInputLogic.ERROR_NETWORK_TIMEOUT, 1, "رمز مهلة شبكة");
        checkEq(SpeechInputLogic.ERROR_NETWORK, 2, "رمز شبكة");
        checkEq(SpeechInputLogic.ERROR_AUDIO, 3, "رمز صوت");
        checkEq(SpeechInputLogic.ERROR_SERVER, 4, "رمز خادم");
        checkEq(SpeechInputLogic.ERROR_CLIENT, 5, "رمز عميل");
        checkEq(SpeechInputLogic.ERROR_SPEECH_TIMEOUT, 6, "رمز صمت");
        checkEq(SpeechInputLogic.ERROR_NO_MATCH, 7, "رمز لا مطابقة");
        checkEq(SpeechInputLogic.ERROR_RECOGNIZER_BUSY, 8, "رمز مشغول");
        checkEq(SpeechInputLogic.ERROR_INSUFFICIENT_PERMISSIONS, 9, "رمز إذن");
        checkEq(SpeechInputLogic.ERROR_TOO_MANY_REQUESTS, 10, "رمز طلبات كثيرة");
        checkEq(SpeechInputLogic.ERROR_SERVER_DISCONNECTED, 11, "رمز انقطاع خادم");
        checkEq(SpeechInputLogic.ERROR_LANGUAGE_NOT_SUPPORTED, 12, "رمز لغة غير مدعومة");
        checkEq(SpeechInputLogic.ERROR_LANGUAGE_UNAVAILABLE, 13, "رمز لغة غير متاحة");
        check(SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE < 0, "رمز غياب الخدمة خاص سالب");
        for (int code : new int[] {1, 2, 4, 10, 11}) {
            checkEq(SpeechInputLogic.classifyError(code), ErrorKind.NETWORK, "شبكة للرمز " + code);
        }
        for (int code : new int[] {6, 7}) {
            checkEq(SpeechInputLogic.classifyError(code), ErrorKind.NO_SPEECH, "صمت للرمز " + code);
        }
        checkEq(
                SpeechInputLogic.classifyError(SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE),
                ErrorKind.UNAVAILABLE,
                "غياب خدمة");
        checkEq(
                SpeechInputLogic.classifyError(SpeechInputLogic.ERROR_CANNOT_CHECK_SUPPORT),
                ErrorKind.UNAVAILABLE,
                "تعذر فحص الدعم");
        checkEq(SpeechInputLogic.classifyError(9), ErrorKind.PERMISSION, "إذن");
        checkEq(SpeechInputLogic.classifyError(8), ErrorKind.BUSY, "مشغول");
        for (int code : new int[] {12, 13}) {
            checkEq(SpeechInputLogic.classifyError(code), ErrorKind.LANGUAGE, "لغة للرمز " + code);
        }
        for (int code : new int[] {3, 5, 0, 99, -99}) {
            checkEq(SpeechInputLogic.classifyError(code), ErrorKind.OTHER, "أخرى للرمز " + code);
        }
    }

    /** مفاتيح عربية مميزة لكل نوع وقواعد إعادة/إبقاء جزئي. */
    private static void testErrorKeysAndRetry() {
        checkEq(
                SpeechInputLogic.errorMessageKey(ErrorKind.UNAVAILABLE),
                "لا توجد خدمة تعرف على الكلام على هذا الجهاز، فلا يعمل الإدخال الصوتي. يمكنك"
                    + " الكتابة كالمعتاد.",
                "مفتاح غياب الخدمة مترجم بست لغات");
        java.util.Set<String> keys = new java.util.HashSet<String>();
        for (ErrorKind kind : ErrorKind.values()) {
            String key = SpeechInputLogic.errorMessageKey(kind);
            check(key != null && !key.trim().isEmpty(), "مفتاح غير فارغ " + kind);
            check(keys.add(key), "مفتاح مميز " + kind);
            check(SpeechInputLogic.keepPartialOnError(kind), "جزئي يبقى عند " + kind);
        }
        checkEq(
                SpeechInputLogic.errorMessageKey(null),
                SpeechInputLogic.errorMessageKey(ErrorKind.OTHER),
                "نوع فارغ كأخرى");
        checkEq(
                SpeechInputLogic.errorMessageKeyForCode(2),
                SpeechInputLogic.errorMessageKey(ErrorKind.NETWORK),
                "مفتاح من رمز شبكة");
        checkEq(
                SpeechInputLogic.errorMessageKeyForCode(7),
                SpeechInputLogic.errorMessageKey(ErrorKind.NO_SPEECH),
                "مفتاح من رمز صمت");
        check(SpeechInputLogic.isRetryable(ErrorKind.NETWORK), "شبكة تعاد");
        check(SpeechInputLogic.isRetryable(ErrorKind.NO_SPEECH), "صمت يعاد");
        check(SpeechInputLogic.isRetryable(ErrorKind.BUSY), "مشغول يعاد");
        check(SpeechInputLogic.isRetryable(ErrorKind.OTHER), "أخرى تعاد");
        check(!SpeechInputLogic.isRetryable(ErrorKind.PERMISSION), "إذن لا يعاد عبثاً");
        check(!SpeechInputLogic.isRetryable(ErrorKind.UNAVAILABLE), "غياب خدمة لا يعاد عبثاً");
        check(!SpeechInputLogic.isRetryable(ErrorKind.LANGUAGE), "لغة لا تعاد عبثاً");
        check(!SpeechInputLogic.isRetryable(null), "فارغ لا يعاد");
    }

    /** وسْم Locale كامل ومواصفة داخل تطبيق مقابل المنبثق. */
    private static void testLocaleTagAndInAppSpec() {
        checkEq(SpeechInputLogic.localeTag("ar"), "ar", "عربية وحدها");
        checkEq(SpeechInputLogic.localeTag("ar-EG"), "ar-EG", "منطقة عربية تبقى");
        checkEq(SpeechInputLogic.localeTag("EN_us"), "en-US", "حالة وشرطة سفلية تطبع");
        checkEq(SpeechInputLogic.localeTag("fr-FR"), "fr-FR", "فرنسية بمنطقة");
        checkEq(SpeechInputLogic.localeTag("es-419"), "es-419", "منطقة رقمية تبقى");
        checkEq(
                SpeechInputLogic.localeTag("ar-EG-u-nu-latn"),
                "ar-EG",
                "امتدادات بعد المنطقة تهمل");
        checkEq(SpeechInputLogic.localeTag("ar-X"), "ar", "منطقة فاسدة تسقط");
        checkEq(SpeechInputLogic.localeTag("de-DE"), "ar", "غير مدعومة للعربية بلا منطقة غريبة");
        checkEq(SpeechInputLogic.localeTag(null), "ar", "فارغة للعربية");
        checkEq(SpeechInputLogic.localeTag("  "), "ar", "مسافات للعربية");
        SpeechInputLogic.Spec inApp =
                SpeechInputLogic.buildInAppSpec("ar-EG", SpeechInputLogic.TARGET_ASSISTANT);
        check(inApp.inApp, "مواصفة داخل التطبيق");
        check(inApp.partialResults, "جزئي حي داخل التطبيق");
        check(inApp.preferOffline, "تفضيل offline داخل التطبيق");
        checkEq(inApp.language, "ar-EG", "لغة كاملة الوسم");
        checkEq(inApp.languagePreference, "ar-EG", "تفضيل لغة كامل الوسم");
        checkEq(inApp.languageModel, "free_form", "نموذج حر");
        checkEq(inApp.maxResults, 3, "بدائل قصوى");
        checkEq(
                SpeechInputLogic.EXTRA_PREFER_OFFLINE,
                "android.speech.extra.PREFER_OFFLINE",
                "مفتاح تفضيل offline حرفي");
        // المنبثق القديم لم يتغير سلوكه
        SpeechInputLogic.Spec popup =
                SpeechInputLogic.buildSpec("ar-EG", SpeechInputLogic.TARGET_TASK);
        check(!popup.inApp, "منبثق ليس داخل التطبيق");
        check(!popup.partialResults, "منبثق بلا جزئي كما كان");
        check(!popup.preferOffline, "منبثق بلا تفضيل offline");
        checkEq(popup.language, "ar", "منبثق بلغة مختصرة كما كان");
    }
}
