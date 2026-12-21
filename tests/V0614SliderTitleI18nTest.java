import io.github.asaso.mahami.I18n;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات 0.6.14 لعناوين المنزلقات والنصوص المركبة: التسمية+القيمة+الوحدة قالب مترجم للغات الست
 * (لا تسمية عربية خام في الإنجليزية وغيرها)، وموضع % وdp والنقطتين صحيح لكل لغة، وقوالب التعتيم لا
 * تحمل % مفردة تُسقط التنسيق، ولا دمج خام باقٍ في ملفات المنزلقات.
 */
public class V0614SliderTitleI18nTest {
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

    private static String source(String name) throws Exception {
        String[] roots = {
            "app/src/io/github/asaso/mahami/",
            "../app/src/io/github/asaso/mahami/",
            "android-tasks-app/app/src/io/github/asaso/mahami/"
        };
        for (String root : roots) {
            File f = new File(root + name);
            if (f.isFile()) {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("فشل: لم يوجد مصدر " + name);
    }

    public static void main(String[] args) throws Exception {
        // منزلقات إعدادات المظهر الستة كما في SettingsActivity
        String[][] sliders = {
            {"حجم خط التطبيق", "%", "92"},
            {"استدارة الزوايا", "dp", "16"},
            {"تباعد العناصر", "%", "100"},
            {"هامش سفلي إضافي فوق أزرار النظام", "dp", "8"},
            {"هامش علوي إضافي لشريط الحالة/النوتش", "dp", "4"},
            {"حجم الزر العائم", "dp", "52"},
        };
        String[] latin = {"en", "fr", "es", "tr"};
        for (String[] slider : sliders) {
            String labelAr = slider[0];
            String unit = slider[1];
            int value = Integer.parseInt(slider[2]);
            for (String lang : I18n.LANGUAGES) {
                check(I18n.hasTranslation(lang, labelAr), "تسمية مترجمة " + lang + ": " + labelAr);
                String title = I18n.labelledUnitValue(lang, labelAr, value, unit);
                check(
                        title.contains(I18n.translation(lang, labelAr)),
                        "العنوان يحمل التسمية المترجمة " + lang + ": " + title);
                check(title.contains(slider[2]), "العنوان يحمل القيمة " + lang + ": " + title);
                check(!title.contains("%s"), "لا وسيط متبقٍ " + lang + ": " + title);
                if ("%".equals(unit)) {
                    if ("ar".equals(lang) || "ur".equals(lang)) {
                        check(title.endsWith(value + "٪"), "٪ بعد الرقم " + lang + ": " + title);
                    } else if ("tr".equals(lang)) {
                        check(title.endsWith("%" + value), "% قبل الرقم تركياً: " + title);
                    } else if ("fr".equals(lang) || "es".equals(lang)) {
                        check(title.endsWith(value + " %"), "% بمسافة " + lang + ": " + title);
                    } else {
                        check(title.endsWith(value + "%"), "% ملتصقة إنجليزياً: " + title);
                    }
                } else {
                    if ("fr".equals(lang) || "es".equals(lang)) {
                        check(title.endsWith(value + " dp"), "dp بمسافة " + lang + ": " + title);
                    } else {
                        check(title.endsWith(value + "dp"), "dp ملتصقة " + lang + ": " + title);
                    }
                }
            }
            for (String lang : latin) {
                String title = I18n.labelledUnitValue(lang, labelAr, value, unit);
                check(!hasArabic(title), "لا عربي في عنوان " + lang + ": " + title);
            }
        }

        // صيغ دقيقة متوقعة
        check(
                "حجم خط التطبيق: 92٪"
                        .equals(I18n.labelledUnitValue("ar", "حجم خط التطبيق", 92, "%")),
                "عربي دقيق");
        check(
                "App font size: 92%"
                        .equals(I18n.labelledUnitValue("en", "حجم خط التطبيق", 92, "%")),
                "إنجليزي دقيق");
        check(
                "Taille de police de l'appli : 92 %"
                        .equals(I18n.labelledUnitValue("fr", "حجم خط التطبيق", 92, "%")),
                "فرنسي دقيق");
        check(
                "Uygulama yazı boyutu: %92"
                        .equals(I18n.labelledUnitValue("tr", "حجم خط التطبيق", 92, "%")),
                "تركي دقيق");
        check(
                "Corner radius: 16dp"
                        .equals(I18n.labelledUnitValue("en", "استدارة الزوايا", 16, "dp")),
                "dp إنجليزي");
        check(
                "Arrondi des coins : 16 dp"
                        .equals(I18n.labelledUnitValue("fr", "استدارة الزوايا", 16, "dp")),
                "dp فرنسي");

        // قيمة بوحدة وحدها (شارات الساعة/الصوت)
        check("42٪".equals(I18n.unitValue("ar", 42, "%")), "شارة عربية");
        check("42%".equals(I18n.unitValue("en", 42, "%")), "شارة إنجليزية");
        check("42 %".equals(I18n.unitValue("fr", 42, "%")), "شارة فرنسية");
        check("42 %".equals(I18n.unitValue("es", 42, "%")), "شارة إسبانية");
        check("%42".equals(I18n.unitValue("tr", 42, "%")), "شارة تركية");
        check("42٪".equals(I18n.unitValue("ur", 42, "%")), "شارة أردية");
        check("16dp".equals(I18n.unitValue("en", 16, "dp")), "شارة dp");
        check("16 dp".equals(I18n.unitValue("es", 16, "dp")), "شارة dp إسبانية");
        check("270°".equals(I18n.unitValue("fr", 270, "°")), "درجة ملتصقة");
        check("12".equals(I18n.unitValue("tr", 12, "")), "بلا وحدة");
        check("12".equals(I18n.unitValue("tr", 12, null)), "وحدة null");

        // اكتمال القوالب المركبة الجديدة وقوالب التعتيم
        String[] templates = {
            "%s: %s",
            "%s: %s ▾",
            "%s: %s٪",
            "%s: %sdp",
            "%sdp",
            "خطوة %s من %s",
            "تعتيم الخلفية: %s٪",
            "تعتيم ناعم إضافي: %s٪",
        };
        for (String template : templates) {
            for (String lang : I18n.LANGUAGES) {
                check(I18n.hasTranslation(lang, template), "قالب مترجم " + lang + ": " + template);
            }
        }
        // التعتيم يُنسَّق فعلاً في كل لغة (لا % مفردة تُسقطه)
        for (String lang : I18n.LANGUAGES) {
            for (String template : new String[] {"تعتيم الخلفية: %s٪", "تعتيم ناعم إضافي: %s٪"}) {
                String out = I18n.format(lang, template, 35);
                check(out.contains("35") && !out.contains("%s"), "تعتيم منسق " + lang + ": " + out);
            }
        }
        check(
                "Background dimming: 35%".equals(I18n.format("en", "تعتيم الخلفية: %s٪", 35)),
                "تعتيم إنجليزي دقيق");
        check(
                "Arka plan karartma: %35".equals(I18n.format("tr", "تعتيم الخلفية: %s٪", 35)),
                "تعتيم تركي دقيق");

        // نسب الإحصائيات: التركية تسبق العلامة الرقم أيضاً
        check("%42".equals(I18n.format("tr", "%s٪", 42)), "نسبة تركية");
        check(
                "3 / 10 (%30)".equals(I18n.format("tr", "%s من %s (%s٪)", 3, 10, 30)),
                "نسبة مركبة تركية");
        check("Étape 2 sur 4".equals(I18n.format("fr", "خطوة %s من %s", 2, 4)), "خطوة فرنسية");
        check(
                "View: Cards ▾".equals(I18n.format("en", "%s: %s ▾", "View", "Cards")),
                "زر عرض إنجليزي");
        check(
                "Affichage : Cartes ▾".equals(I18n.format("fr", "%s: %s ▾", "Affichage", "Cartes")),
                "زر عرض فرنسي");

        // لا دمج خام باقٍ في ملفات المنزلقات/الشارات
        String[][] banned = {
            {"SettingsActivity.java", "label + \": \""},
            {"SettingsActivity.java", "+ suffix"},
            {"SoundUi.java", "+ \"%\""},
            {"ClockCustomizeUi.java", "value + unit"},
            {"ClockCustomizeUi.java", "v + unit"},
            {"ClockDisplayLogic.java", "v + unit"},
            {"FocusActivity.java", "t(labelAr) + \": \""},
        };
        for (String[] pair : banned) {
            check(!source(pair[0]).contains(pair[1]), "لا دمج خام في " + pair[0] + ": " + pair[1]);
        }
        check(
                source("SettingsSectionActivity.java").contains("I18n.labelledUnitValue"),
                "منزلق الإعدادات يستخدم القالب");

        System.out.println("V0614SliderTitleI18nTest: " + passed + " فحصاً ناجحاً");
    }
}
