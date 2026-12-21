import io.github.asaso.mahami.I18n;

/** 0.6.93: ترجمة بقايا الشروح الطويلة ونصوص المساعدة والحوارات للغات الست. */
public class V0693LanguageRemainderTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        check(I18n.keyCount() >= 3130, "مفاتيح بعد إكمال البقايا: " + I18n.keyCount());
        String[] samples = {
            "Drive غير ظاهر",
            "✗ تعذّر الفحص:",
            "قسم تخصيص بلا بانٍ:",
            "مهامي الحالية:",
            "حزم لغات مضافة:",
            "قوالب ساعة مولّدة:"
        };
        for (String key : samples) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " لعينة بقايا");
                String tr = I18n.translation(lang, key);
                check(tr != null && !tr.trim().isEmpty() && !tr.equals(key),
                        "ترجمة غير فارغة ومختلفة " + lang);
            }
        }
        System.out.println("V0693LanguageRemainderTest: " + passed + " فحصاً ناجحاً");
    }
}
