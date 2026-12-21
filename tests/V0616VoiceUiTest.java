import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.UiPrefs;
import io.github.asaso.mahami.VoiceBarView;

/**
 * اختبارات JVM لواجهة/منطق الصوت 0.6.16 النقي: اختيار لغة كلام يدوي مستقل عن لغة الواجهة (تطبيع/حلّ
 * وسم)، حالة تجهيز الشريط قبل الجاهزية (قواعد أزرار وموجة نابضة لا ساكنة)، قناع أزرار إجراءات خطأ
 * اللغة، وترجمة كل نصوص الواجهة الجديدة للغات الست.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُختبر رسم View فعلي ولا سامسونج ولا خدمة تعرف؛ يُختبر
 * المنطق الخالص نفسه الذي يقود الواجهة. يحتاج android.jar على مسار الفئات:
 * JAR=toolchain/android-sdk/platforms/android-36/android.jar toolchain/jdk/bin/javac -encoding
 * UTF-8 -cp $JAR \ -d /tmp/mahami-test \ $(find app/src build/gen -name '*.java') \
 * tests/V0616VoiceUiTest.java toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp
 * /tmp/mahami-test:$JAR V0616VoiceUiTest
 */
public class V0616VoiceUiTest {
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

    public static void main(String[] args) {
        testSpeechLanguageChoice();
        testPreparingStateRules();
        testErrorActionMask();
        testNewStringsTranslated();
        System.out.println("V0616VoiceUiTest: " + passed + " فحصاً ناجحاً");
    }

    /** تلقائي افتراضي، ويدوي بوسوم منطقة، وفاسد يرجع تلقائياً. */
    private static void testSpeechLanguageChoice() {
        checkEq(UiPrefs.normalizeSpeechLanguage(null), UiPrefs.SPEECH_LANG_AUTO, "فارغ تلقائي");
        checkEq(UiPrefs.normalizeSpeechLanguage(""), UiPrefs.SPEECH_LANG_AUTO, "خالٍ تلقائي");
        checkEq(UiPrefs.normalizeSpeechLanguage("auto"), UiPrefs.SPEECH_LANG_AUTO, "auto تلقائي");
        checkEq(
                UiPrefs.normalizeSpeechLanguage("system"),
                UiPrefs.SPEECH_LANG_AUTO,
                "system تلقائي");
        checkEq(
                UiPrefs.normalizeSpeechLanguage("de-DE"),
                UiPrefs.SPEECH_LANG_AUTO,
                "غير مدعومة تلقائي");
        String[] expected = {"ar-SA", "en-US", "fr-FR", "es-ES", "tr-TR", "ur-PK"};
        check(UiPrefs.SPEECH_LANG_TAGS.length == I18n.LANGUAGES.length, "وسم لكل لغة واجهة");
        for (int i = 0; i < expected.length; i++) {
            checkEq(UiPrefs.SPEECH_LANG_TAGS[i], expected[i], "وسم " + I18n.LANGUAGES[i]);
            checkEq(
                    UiPrefs.normalizeSpeechLanguage(I18n.LANGUAGES[i]),
                    expected[i],
                    "رمز وحده يوسّع لمنطقة " + I18n.LANGUAGES[i]);
        }
        checkEq(
                UiPrefs.normalizeSpeechLanguage("EN_gb"),
                "en-US",
                "منطقة أخرى تُقنّن للوسم اليدوي");
        checkEq(UiPrefs.normalizeSpeechLanguage(" ar-EG "), "ar-SA", "مسافات ومنطقة عربية تُقنّن");
        // الحلّ: يدوي يغلب الواجهة، وتلقائي يتبعها.
        checkEq(UiPrefs.resolveSpeechTag("en-US", "ar"), "en-US", "يدوي مستقل عن واجهة عربية");
        checkEq(UiPrefs.resolveSpeechTag("auto", "ur"), "ur-PK", "تلقائي يتبع واجهة أردية");
        checkEq(UiPrefs.resolveSpeechTag(null, "fr"), "fr-FR", "بلا اختيار يتبع الواجهة");
        checkEq(UiPrefs.resolveSpeechTag("auto", "de"), "ar-SA", "واجهة غير مدعومة ترجع العربية");
        checkEq(UiPrefs.speechTagForUiLanguage("tr"), "tr-TR", "وسم واجهة تركية");
    }

    /** تجهيز: لا إيقاف/اعتماد/إعادة، إلغاء مفعّل، موجة حية. */
    private static void testPreparingStateRules() {
        int preparing = VoiceBarView.STATE_PREPARING;
        checkEq(VoiceBarView.clampState(preparing), preparing, "تجهيز حالة صالحة");
        check(!VoiceBarView.isStopEnabled(preparing), "إيقاف معطّل قبل الجاهزية");
        check(!VoiceBarView.isAcceptEnabled(preparing), "اعتماد معطّل قبل الجاهزية");
        check(VoiceBarView.isCancelEnabled(preparing), "إلغاء مفعّل أثناء التجهيز");
        check(!VoiceBarView.isRetryEnabled(preparing), "لا إعادة أثناء التجهيز");
        check(
                VoiceBarView.isStopEnabled(VoiceBarView.STATE_LISTENING),
                "إيقاف مفعّل عند الاستماع فعلاً");
        // موجة التجهيز نابضة متغيرة لا نقاط ساكنة، وضمن حدّين.
        float a = VoiceBarView.barFraction(0f, 3, 28, 0.0f, false, true);
        float b = VoiceBarView.barFraction(0f, 3, 28, 0.5f, false, true);
        check(Math.abs(a - b) > 0.01f, "موجة تجهيز تتحرك");
        check(a >= 0.10f && a <= 1f && b >= 0.10f && b <= 1f, "موجة تجهيز ضمن الحدود");
        float nan = VoiceBarView.barFraction(0f, 3, 28, Float.NaN, false, true);
        check(nan >= 0.10f && nan <= 1f, "طور فاسد آمن");
        // موجة الاستماع ما تزال تستجيب التاريخ (RMS).
        float quiet = VoiceBarView.barFraction(0f, 14, 28, 0f, false, false);
        float loud = VoiceBarView.barFraction(1f, 14, 28, 0f, false, false);
        check(loud > quiet + 0.3f, "موجة استماع تستجيب المستوى");
    }

    /** أزرار خطأ اللغة الأربعة تظهر بقناعها في الخطأ فقط. */
    private static void testErrorActionMask() {
        int mask =
                VoiceBarView.ACTION_CHOOSE_LANGUAGE
                        | VoiceBarView.ACTION_VOICE_SETTINGS
                        | VoiceBarView.ACTION_RETRY
                        | VoiceBarView.ACTION_TYPE;
        int[] actions = {
            VoiceBarView.ACTION_CHOOSE_LANGUAGE,
            VoiceBarView.ACTION_VOICE_SETTINGS,
            VoiceBarView.ACTION_RETRY,
            VoiceBarView.ACTION_TYPE
        };
        for (int action : actions) {
            check(
                    VoiceBarView.isActionVisible(
                            VoiceBarView.STATE_ERROR, mask, action, true, true),
                    "إجراء ظاهر في الخطأ " + action);
            check(
                    !VoiceBarView.isActionVisible(
                            VoiceBarView.STATE_LISTENING, mask, action, true, true),
                    "إجراء مخفي في الاستماع " + action);
            check(
                    !VoiceBarView.isActionVisible(
                            VoiceBarView.STATE_PREPARING, mask, action, true, true),
                    "إجراء مخفي في التجهيز " + action);
        }
        check(
                !VoiceBarView.isActionVisible(
                        VoiceBarView.STATE_ERROR,
                        VoiceBarView.ACTION_RETRY,
                        VoiceBarView.ACTION_CHOOSE_LANGUAGE,
                        true,
                        true),
                "خارج القناع مخفي");
        check(
                !VoiceBarView.isActionVisible(
                        VoiceBarView.STATE_ERROR, mask, VoiceBarView.ACTION_RETRY, false, true),
                "بلا نص مخفي");
        check(
                !VoiceBarView.isActionVisible(
                        VoiceBarView.STATE_ERROR, mask, VoiceBarView.ACTION_RETRY, true, false),
                "بلا مستمع مخفي");
    }

    /** كل نص واجهة جديد مترجم فعلاً للغات الخمس غير العربية. */
    private static void testNewStringsTranslated() {
        String[] keys = {
            "لغة الكلام",
            "تلقائي (حسب لغة الواجهة)",
            "اختيار لغة الكلام",
            "إعدادات إدخال الصوت في الجهاز",
            "الكتابة بدلاً من الكلام",
            "جارٍ تجهيز التعرف على الكلام…",
            "لم تعمل لغة الكلام الحالية على خدمة التعرف في هذا الجهاز رغم المحاولات التلقائية. اختر"
                + " لغة كلام أخرى، أو افتح إعدادات إدخال الصوت في الجهاز لتنزيل حزمة اللغة، أو حاول"
                + " مجدداً، أو اكتب النص.",
            "لغة الكلام مستقلة عن لغة الواجهة: «تلقائي» يتبع لغة الواجهة، واختيارك اليدوي يبقى"
                + " محفوظاً على هذا الجهاز. إن لم تدعم خدمة تعرف جهازك اللغة المطلوبة يحاول التطبيق"
                + " بدائل تلقائية بصمت قبل إظهار أي خطأ. يفضّل التطبيق التعرف دون اتصال، لكنه تفضيل"
                + " لا ضمان: عند غياب حزمة لغة على الجهاز قد تعالج خدمة الجهاز الصوت عبر شبكتها.",
            "تعذّر فتح إعدادات إدخال الصوت على هذا الجهاز.",
            "جديد 0.6.16: لغة كلام مستقلة وبدائل تلقائية",
        };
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
    }
}
