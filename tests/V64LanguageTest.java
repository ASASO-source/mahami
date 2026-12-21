import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.I18n;

import java.util.Locale;

/**
 * اختبارات JVM للغات الواجهة الست (6.4-beta): اكتمال مفاتيح الترجمة لكل لغة، اتجاه كل لغة مع فرض
 * الاتجاه اليدوي، وتطبيع قيم اللغة (منطق AppPrefs.language/setLanguage النقي في
 * I18n.normalizeLanguage). لا تعتمد على Android: تُجمَّع مع I18n وDisplayLogic فقط.
 */
public class V64LanguageTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        // اللغات الست وأسماؤها الأصلية بترتيب العرض
        check(I18n.LANGUAGES.length == 6, "ست لغات");
        check(I18n.NATIVE_NAMES.length == 6, "ستة أسماء أصلية");
        String[] expectedCodes = {"ar", "en", "fr", "es", "tr", "ur"};
        String[] expectedNames = {"العربية", "English", "Français", "Español", "Türkçe", "اردو"};
        for (int i = 0; i < expectedCodes.length; i++) {
            check(expectedCodes[i].equals(I18n.LANGUAGES[i]), "رمز اللغة " + i);
            check(
                    expectedNames[i].equals(I18n.NATIVE_NAMES[i]),
                    "الاسم الأصلي " + expectedCodes[i]);
            check(
                    expectedNames[i].equals(I18n.nativeName(expectedCodes[i])),
                    "nativeName " + expectedCodes[i]);
        }

        // اكتمال الترجمة: كل مفتاح عربي له ترجمة غير فارغة في اللغات الخمس
        check(I18n.keyCount() == I18n.keys().size(), "عدد المفاتيح متسق");
        check(I18n.keyCount() >= 400, "مفاتيح موسعة (كانت 110)");
        for (String key : I18n.keys()) {
            check(key != null && !key.trim().isEmpty(), "مفتاح غير فارغ");
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                String value = I18n.translation(lang, key);
                check(
                        value != null && !value.trim().isEmpty(),
                        "ترجمة " + lang + " للمفتاح: " + key);
                check(I18n.hasTranslation(lang, key), "hasTranslation " + lang + ": " + key);
            }
        }

        // مفاتيح رئيسية مترجمة فعلاً (لا تعود العربية) في كل لغة
        String[] mainKeys = {
            "مهامي",
            "التركيز",
            "الإعدادات",
            "إضافة مهمة",
            "التقويم",
            "تنظيم",
            "الإحصائيات",
            "اللغة",
            "حفظ",
            "إلغاء"
        };
        for (String key : mainKeys) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                check(
                        !key.equals(I18n.translate(I18n.LANGUAGES[i], key)),
                        "ترجمة فعلية " + I18n.LANGUAGES[i] + ": " + key);
            }
            check(key.equals(I18n.translate("ar", key)), "العربية تعيد الأصل: " + key);
        }
        check("My Tasks".equals(I18n.translate("en", "مهامي")), "إنجليزية مهامي كما كانت");
        check("Mes tâches".equals(I18n.translate("fr", "مهامي")), "فرنسية مهامي");
        check("Mis tareas".equals(I18n.translate("es", "مهامي")), "إسبانية مهامي");
        check("Görevlerim".equals(I18n.translate("tr", "مهامي")), "تركية مهامي");
        check("میرے کام".equals(I18n.translate("ur", "مهامي")), "أردية مهامي");

        // نص بلا ترجمة يبقى كما هو في كل لغة، وnull يبقى null
        String unknown = "نص شرح طويل غير مترجم إطلاقاً";
        for (String lang : I18n.LANGUAGES) {
            check(unknown.equals(I18n.translate(lang, unknown)), "غير المترجم يبقى " + lang);
            check(
                    !I18n.hasTranslation(lang, unknown) || "ar".equals(lang),
                    "لا ترجمة وهمية " + lang);
        }
        check(I18n.translate("fr", null) == null, "null يبقى null");
        check(I18n.translation("fr", null) == null, "translation null");
        check(I18n.hasTranslation("مهامي"), "hasTranslation القديمة (en)");

        // اتجاه كل لغة: RTL للعربية والأردية، LTR للباقي
        check(I18n.isRtlLanguage("ar"), "العربية RTL");
        check(I18n.isRtlLanguage("ur"), "الأردية RTL");
        check(!I18n.isRtlLanguage("en"), "الإنجليزية LTR");
        check(!I18n.isRtlLanguage("fr"), "الفرنسية LTR");
        check(!I18n.isRtlLanguage("es"), "الإسبانية LTR");
        check(!I18n.isRtlLanguage("tr"), "التركية LTR");
        for (String lang : I18n.LANGUAGES) {
            check(
                    DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, lang) == I18n.isRtlLanguage(lang),
                    "اتجاه تلقائي متسق " + lang);
            // فرض الاتجاه اليدوي يغلب اللغة دائماً
            check(DisplayLogic.isRtl(DisplayLogic.DIR_RTL, lang), "فرض RTL يغلب " + lang);
            check(!DisplayLogic.isRtl(DisplayLogic.DIR_LTR, lang), "فرض LTR يغلب " + lang);
        }
        // توافق التوقيع القديم boolean
        check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, false), "قديم: غير إنجليزي RTL");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, true), "قديم: إنجليزي LTR");
        check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, "ur-PK"), "ur-PK أردية RTL");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, "fr_FR"), "fr_FR فرنسية LTR");
        check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, (String) null), "لغة فارغة = عربية RTL");

        // تطبيع قيم اللغة: توافق القديم وصيغ واردة ومجهول يعود للعربية
        check("ar".equals(I18n.normalizeLanguage("ar")), "ar تبقى");
        check("en".equals(I18n.normalizeLanguage("en")), "en تبقى");
        check("fr".equals(I18n.normalizeLanguage("fr")), "fr تبقى");
        check("es".equals(I18n.normalizeLanguage("es")), "es تبقى");
        check("tr".equals(I18n.normalizeLanguage("tr")), "tr تبقى");
        check("ur".equals(I18n.normalizeLanguage("ur")), "ur تبقى");
        check("en".equals(I18n.normalizeLanguage("en-US")), "en-US");
        check("fr".equals(I18n.normalizeLanguage("FR_fr")), "FR_fr");
        check("ur".equals(I18n.normalizeLanguage(" ur-PK ")), "ur-PK بمسافات");
        check("es".equals(I18n.normalizeLanguage("Español")), "اسم إسباني");
        check("tr".equals(I18n.normalizeLanguage("Türkçe")), "اسم تركي");
        check("ur".equals(I18n.normalizeLanguage("اردو")), "اسم أردي");
        check("ar".equals(I18n.normalizeLanguage(null)), "null عربية");
        check("ar".equals(I18n.normalizeLanguage("")), "فارغ عربية");
        check("ar".equals(I18n.normalizeLanguage("de")), "مجهول عربية");
        check("ar".equals(I18n.normalizeLanguage("xx-YY")), "مجهول بمنطقة عربية");

        // Locale كل لغة للتواريخ/الأرقام
        for (String lang : I18n.LANGUAGES) {
            Locale locale = I18n.localeFor(lang);
            check(lang.equals(locale.getLanguage()), "Locale " + lang);
        }
        check("ar".equals(I18n.localeFor("de").getLanguage()), "Locale مجهول عربي");

        System.out.println(
                "V64LanguageTest: "
                        + passed
                        + " اختباراً ناجحاً"
                        + " (مفاتيح: "
                        + I18n.keyCount()
                        + ")");
    }
}
