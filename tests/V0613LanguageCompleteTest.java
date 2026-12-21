import io.github.asaso.mahami.I18n;

/**
 * اختبارات اكتمال الترجمة واللغة التلقائية (0.6.13): كل مفتاح مترجم للغات الخمس، ولا حروف عربية في
 * قيم الإنجليزية/الفرنسية/الإسبانية/التركية، وحلّ لغة الهاتف إلى لغة مدعومة أو العربية.
 */
public class V0613LanguageCompleteTest {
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
        check(I18n.keyCount() >= 1000, "مفاتيح موسعة بعد التدقيق الكامل");
        String[] latin = {"en", "fr", "es", "tr"};
        for (String key : I18n.keys()) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                String value = I18n.translation(lang, key);
                check(
                        value != null && !value.trim().isEmpty(),
                        "ترجمة " + lang + " للمفتاح: " + key);
            }
            for (String lang : latin) {
                String value = I18n.translation(lang, key);
                check(!hasArabic(value), "لا عربي في " + lang + " للمفتاح: " + key + " = " + value);
            }
            // عدد وسائط %s متطابق بين العربية وكل ترجمة
            int want = countPercentS(key);
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String value = I18n.translation(I18n.LANGUAGES[i], key);
                check(
                        countPercentS(value) == want,
                        "وسائط %s متطابقة " + I18n.LANGUAGES[i] + " للمفتاح: " + key);
            }
        }

        // اللغة التلقائية: حلّ لغة الهاتف
        check("en".equals(I18n.resolveSystemLanguage("en-US")), "en-US");
        check("fr".equals(I18n.resolveSystemLanguage("fr_FR")), "fr_FR");
        check("es".equals(I18n.resolveSystemLanguage("es-419")), "es-419");
        check("tr".equals(I18n.resolveSystemLanguage("tr")), "tr");
        check("ur".equals(I18n.resolveSystemLanguage("ur-PK")), "ur-PK");
        check("ar".equals(I18n.resolveSystemLanguage("ar-YE")), "ar-YE");
        check("ar".equals(I18n.resolveSystemLanguage("de-DE")), "غير مدعومة تعود للعربية");
        check("ar".equals(I18n.resolveSystemLanguage(null)), "null عربية");
        check("ar".equals(I18n.resolveSystemLanguage("")), "فارغة عربية");
        check(I18n.isSystemMode("system"), "وضع تلقائي");
        check(I18n.isSystemMode(" SYSTEM "), "وضع تلقائي بحالة أحرف");
        check(!I18n.isSystemMode("ar"), "العربية ليست تلقائية");
        check(!I18n.isSystemMode(null), "null ليست تلقائية");
        check("حسب لغة الهاتف".equals(I18n.translate("ar", "حسب لغة الهاتف")), "مفتاح تلقائي عربي");
        for (int i = 1; i < I18n.LANGUAGES.length; i++) {
            check(
                    I18n.hasTranslation(I18n.LANGUAGES[i], "حسب لغة الهاتف"),
                    "مفتاح تلقائي مترجم " + I18n.LANGUAGES[i]);
        }

        System.out.println(
                "V0613LanguageCompleteTest: "
                        + passed
                        + " فحصاً ناجحاً، مفاتيح="
                        + I18n.keyCount());
    }

    private static int countPercentS(String s) {
        if (s == null) return 0;
        int n = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '%' && s.charAt(i + 1) == 's') n++;
        }
        return n;
    }
}
