import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.LanguagePackLogic;
import io.github.asaso.mahami.LanguageRefreshLogic;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * اختبار انحدار اختيار اللغة (0.6.24) لبلاغ جهاز بعد 0.6.23: «لا وجود لأي تغير عندما اختار أي لغة».
 *
 * <p>يفشل إن لم يغيّر اختيار أي لغة — الست المدمجة و«حسب لغة الهاتف» والمضافة — توقيع لغة الشاشة
 * والنصوص المعروضة فعلياً: قيمة الحفظ وذهاب-إيابها (يصمد بعد الإغلاق)، اللغة الفعّالة، توقيع
 * الاختيار الكامل (وضع+فعّالة+ اتجاه+مراجعة حزمة)، قرار إعادة إنشاء شاشة في المكدس، نصوص عينة
 * معروضة بكل لغة ومتمايزة بين اللغات، الاتجاه، وLocale التواريخ/الأرقام. يشمل ثغرتي التوقيع القديم:
 * تبديل وضع بنفس اللغة الفعّالة، وإعادة استيراد حزمة معدّلة بنفس الوضع.
 *
 * <p>حدود صريحة: ضغط الصف نفسه وrecreate قبل الرسم وحفظ SharedPreferences على القرص سلوك Android
 * بنيوي في SettingsActivity/BaseActivity/AppPrefs لا يُقاس على JVM بلا جهاز؛ المُختبَر هنا كل قرار
 * يحرّك تلك الآلية، وإثبات الجهاز اختيار كل لغة من المنتقي على هاتف المستخدم.
 */
public class V0624LanguageSelectionTest {
    private static int passed = 0;

    /** نصوص معروضة فعلاً في الإعدادات والأقسام. */
    private static final String[] SAMPLE_KEYS = {
        "مهامي", "الإعدادات", "التركيز", "اختيار اللغة", "المظهر واللغة", "حزم اللغات"
    };

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String signatureFor(String choice, String systemTag) {
        String saved = LanguageRefreshLogic.savedValueForChoice(choice);
        String effective = LanguageRefreshLogic.effectiveForChoice(choice, systemTag);
        boolean rtl = DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, effective);
        return LanguageRefreshLogic.selectionSignature(
                saved, effective, rtl, I18n.customPackRevision(saved));
    }

    private static void checkTexts(String effective, String label) {
        for (String key : SAMPLE_KEYS) {
            String shown = I18n.translate(effective, key);
            check(shown != null && !shown.trim().isEmpty(), label + " نص معروض للمفتاح " + key);
            if ("ar".equals(effective)) {
                check(key.equals(shown), label + " عربي كما هو " + key);
            } else {
                check(!key.equals(shown), label + " تغيّر فعلاً عن العربية " + key + " = " + shown);
                check(
                        shown.equals(I18n.translation(effective, key)),
                        label + " ترجمة القاموس " + key);
            }
        }
        // قالب اللغة الحالية (سطر الإعدادات وتأكيد الاختيار)
        String line = I18n.format(effective, "اللغة الحالية: %s", "X");
        check(line != null && line.contains("X"), label + " قالب اللغة الحالية");
        if (!"ar".equals(effective)) {
            check(!line.startsWith("اللغة الحالية"), label + " قالب مترجم لا عربي");
        }
    }

    public static void main(String[] args) throws Exception {
        String arabicSignature = signatureFor("ar", "ar-YE");

        // الست المدمجة: حفظ ثابت، فعّالة، توقيع، نصوص، اتجاه
        Set<String> settingsTitles = new HashSet<>();
        Set<String> signatures = new HashSet<>();
        for (String code : I18n.LANGUAGES) {
            String saved = LanguageRefreshLogic.savedValueForChoice(code);
            check(code.equals(saved), "قيمة حفظ " + code);
            check(
                    saved.equals(LanguageRefreshLogic.savedValueForChoice(saved)),
                    "ذهاب-إياب الحفظ " + code);
            check(
                    code.equals(LanguageRefreshLogic.effectiveForChoice(code, "de-DE")),
                    "فعّالة يدوية لا تتبع الهاتف " + code);
            String signature = signatureFor(code, "ar-YE");
            check(signatures.add(signature), "توقيع مميز " + code + " = " + signature);
            if (!"ar".equals(code)) {
                check(!signature.equals(arabicSignature), "توقيع " + code + " يختلف عن العربية");
                check(
                        LanguageRefreshLogic.shouldRecreate(
                                arabicSignature, signature, false, false, false),
                        "شاشة عربية تُعاد تهيئتها بعد " + code);
                check(
                        LanguageRefreshLogic.choiceChangesMode("ar", code),
                        "اختيار " + code + " يغيّر الوضع");
            }
            checkTexts(code, code);
            settingsTitles.add(I18n.translate(code, "الإعدادات"));
            boolean rtl = "ar".equals(code) || "ur".equals(code);
            check(I18n.isRtlLanguage(code) == rtl, "اتجاه لغة " + code);
            check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, code) == rtl, "اتجاه تخطيط " + code);
            check(code.equals(I18n.localeFor(code).getLanguage()), "Locale تاريخ/أرقام " + code);
        }
        check(
                settingsTitles.size() == I18n.LANGUAGES.length,
                "عنوان الإعدادات متمايز في الست: " + settingsTitles);
        check(
                !LanguageRefreshLogic.choiceChangesMode("ar", "ar"),
                "نفس الوضع لا يغيّر الوضع (والتطبيق الفوري " + "في الشاشة يشفي أي واجهة قديمة)");

        // حسب لغة الهاتف: يُحلّ من وسم النظام، وتوقيعه يختلف
        // عن اليدوي بنفس اللغة الفعّالة (ثغرة التوقيع القديم)
        String[][] systemCases = {
            {"ar-YE", "ar"}, {"en-US", "en"},
            {"fr-FR", "fr"}, {"es-419", "es"},
            {"tr-TR", "tr"}, {"ur-PK", "ur"},
            {"de-DE", "ar"}, {null, "ar"}
        };
        for (String[] c : systemCases) {
            check(
                    I18n.SYSTEM.equals(LanguageRefreshLogic.savedValueForChoice(I18n.SYSTEM)),
                    "قيمة حفظ التلقائي");
            check(
                    c[1].equals(LanguageRefreshLogic.effectiveForChoice(I18n.SYSTEM, c[0])),
                    "تلقائي من هاتف " + c[0] + " = " + c[1]);
            checkTexts(c[1], "system/" + c[0]);
            String systemSignature = signatureFor(I18n.SYSTEM, c[0]);
            check(
                    !systemSignature.equals(signatureFor(c[1], c[0])),
                    "توقيع تلقائي يختلف عن يدوي " + c[1]);
            check(
                    LanguageRefreshLogic.shouldRecreate(
                            signatureFor(c[1], c[0]), systemSignature, false, false, false),
                    "تبديل يدوي " + c[1] + " إلى تلقائي يعيد التهيئة");
        }
        // تغيّر لغة الهاتف أثناء التلقائي يغيّر التوقيع
        check(
                !signatureFor(I18n.SYSTEM, "ar-YE").equals(signatureFor(I18n.SYSTEM, "en-US")),
                "تغيّر لغة الهاتف يغيّر التوقيع");
        check(
                LanguageRefreshLogic.choiceChangesMode("ar", I18n.SYSTEM),
                "عربية يدوية إلى تلقائي تغيير وضع");

        // لغة مضافة: تطبيق واتجاه ونصوص وتوقيع ومراجعة
        LanguagePackLogic.Parsed parsed =
                LanguagePackLogic.parse(
                        "{\"مهامي\":\"Meine Aufgaben\","
                                + "\"الإعدادات\":\"Einstellungen\","
                                + "\"التركيز\":\"Fokus\","
                                + "\"اختيار اللغة\":\"Sprache wählen\"}",
                        200);
        LanguagePackLogic.Pack pack = parsed.build("Deutsch", "de", false, "en");
        pack.id = LanguagePackLogic.idForName(pack.name);
        String mode = LanguagePackLogic.modeFor(pack.id, pack.rtl);
        check(
                mode.equals(LanguageRefreshLogic.savedValueForChoice(mode)),
                "قيمة حفظ المضافة كما هي");
        check(
                mode.equals(LanguageRefreshLogic.effectiveForChoice(mode, "ar-YE")),
                "فعّالة المضافة وضعها");
        I18n.registerCustomPack(pack);
        try {
            check("Meine Aufgaben".equals(I18n.translate(mode, "مهامي")), "نص مضافة معروض");
            check("Einstellungen".equals(I18n.translate(mode, "الإعدادات")), "عنوان إعدادات مضافة");
            check(
                    !I18n.isRtlLanguage(mode) && !DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, mode),
                    "اتجاه مضافة LTR");
            check("de".equals(I18n.localeFor(mode).getLanguage()), "Locale مضافة من رمزها");
            String packSignature = signatureFor(mode, "ar-YE");
            check(!packSignature.equals(arabicSignature), "توقيع مضافة يختلف عن العربية");
            check(
                    LanguageRefreshLogic.shouldRecreate(
                            arabicSignature, packSignature, false, false, false),
                    "شاشة عربية تُعاد بعد اختيار مضافة");

            // إعادة استيراد حزمة معدّلة بنفس الاسم/الوضع:
            // المراجعة والتوقيع يتغيّران فلا تبقى نصوص قديمة
            LanguagePackLogic.Parsed edited =
                    LanguagePackLogic.parse(
                            "{\"مهامي\":\"Meine Aufgaben NEU\","
                                    + "\"الإعدادات\":\"Einstellungen\"}",
                            200);
            LanguagePackLogic.Pack editedPack = edited.build("Deutsch", "de", false, "en");
            editedPack.id = pack.id;
            I18n.registerCustomPack(editedPack);
            check(
                    "Meine Aufgaben NEU".equals(I18n.translate(mode, "مهامي")),
                    "نص حزمة معدّلة معروض");
            check(
                    !signatureFor(mode, "ar-YE").equals(packSignature),
                    "توقيع حزمة معدّلة يختلف بنفس الوضع");
            check(
                    LanguageRefreshLogic.shouldRecreate(
                            packSignature, signatureFor(mode, "ar-YE"), false, false, false),
                    "شاشات المكدس تُعاد بعد حزمة معدّلة");
        } finally {
            I18n.unregisterCustomPack(pack.id);
        }
        // حذف المستعملة: رجوع آمن للعربية وتوقيع مختلف
        check("مهامي".equals(I18n.translate(mode, "مهامي")), "بعد حذف المضافة رجوع عربي");
        check("missing".equals(I18n.customPackRevision(mode)), "مراجعة غياب الحزمة مميزة");

        // تواريخ وأرقام بـ Locale كل لغة فعلاً لا افتراضياً
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.set(2026, Calendar.DECEMBER, 19, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        String enNumber = NumberFormat.getNumberInstance(I18n.localeFor("en")).format(1234.5);
        String arNumber = NumberFormat.getNumberInstance(I18n.localeFor("ar")).format(1234.5);
        check(
                !enNumber.equals(arNumber),
                "أرقام عربية تختلف عن إنجليزية: " + arNumber + " / " + enNumber);
        for (String code : I18n.LANGUAGES) {
            Locale locale = I18n.localeFor(code);
            String number = NumberFormat.getNumberInstance(locale).format(1234.5);
            check(number != null && !number.isEmpty(), "رقم منسق " + code);
            DateFormat df = DateFormat.getDateInstance(DateFormat.LONG, locale);
            df.setTimeZone(TimeZone.getTimeZone("UTC"));
            String date = df.format(cal.getTime());
            check(date != null && !date.isEmpty(), "تاريخ منسق " + code + " = " + date);
        }
        DateFormat enDf = DateFormat.getDateInstance(DateFormat.LONG, I18n.localeFor("en"));
        DateFormat frDf = DateFormat.getDateInstance(DateFormat.LONG, I18n.localeFor("fr"));
        enDf.setTimeZone(TimeZone.getTimeZone("UTC"));
        frDf.setTimeZone(TimeZone.getTimeZone("UTC"));
        check(
                !enDf.format(cal.getTime()).equals(frDf.format(cal.getTime())),
                "تاريخ فرنسي يختلف عن إنجليزي");

        // قسم مساعدة الإصدار مترجم فعلاً بكل لغة (مفتاحه
        // في HelpActivity حرفياً كما هنا)
        String helpTitle = "جديد 0.6.24: إصلاح اختيار اللغة";
        for (int i = 1; i < I18n.LANGUAGES.length; i++) {
            String code = I18n.LANGUAGES[i];
            check(
                    I18n.hasTranslation(code, helpTitle)
                            && !helpTitle.equals(I18n.translate(code, helpTitle)),
                    "عنوان مساعدة 0.6.24 مترجم " + code);
        }

        System.out.println(
                "V0624LanguageSelectionTest: "
                        + passed
                        + " فحصاً ناجحاً، مفاتيح="
                        + I18n.keyCount());
    }
}
