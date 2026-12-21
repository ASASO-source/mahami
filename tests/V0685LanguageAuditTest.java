import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.VoiceSendLogic;

/** 0.6.85: تدقيق كامل لنصوص الواجهة الظاهرة وترجمتها للغات الست. */
public class V0685LanguageAuditTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static boolean hasArabic(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0600' && c <= '\u06FF') return true;
        }
        return false;
    }

    public static void main(String[] args) {
        check(I18n.keyCount() >= 3100, "مفاتيح بعد التدقيق الكامل: " + I18n.keyCount());
        String[] samples = {
            "كل نوع تعديل في صفحته المستقلة.",
            "التكلفة والمفتاح لدى المزوّد نفسه.",
            "حالة خدمة إمكانية الوصول.",
            "قالب مولّد: %s",
            "جديد 0.6.43: معرض صور داخلي",
            "إرفاق للذكاء الاصطناعي",
            "لغة الواجهة",
            "مصفوفة آيزنهاور",
            "جارٍ الإرسال/التنفيذ…"
        };
        String[] latin = {"en", "fr", "es", "tr"};
        for (String key : samples) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                check(
                        I18n.hasTranslation(I18n.LANGUAGES[i], key),
                        "ترجمة " + I18n.LANGUAGES[i] + ": " + key);
            }
            for (String lang : latin) {
                check(!hasArabic(I18n.translation(lang, key)), "لا عربي في " + lang + ": " + key);
            }
        }
        check(
                "Generated template: Soft rose theme"
                        .equals(I18n.format("en", "قالب مولّد: %s", I18n.translate("en", "ثيم وردي ناعم"))),
                "اسم قالب الثيم بالإنجليزية");
        check(
                VoiceSendLogic.batchSummary("en", 3, 5, 2).contains("Executed: 3"),
                "ملخص تنفيذ بالإنجليزية");
        check(
                VoiceSendLogic.batchSummaryAr(3, 5, 2).contains("نُفّذ: 3"),
                "ملخص تنفيذ بالعربية");
        System.out.println("V0685LanguageAuditTest: " + passed + " فحصاً ناجحاً");
    }
}
