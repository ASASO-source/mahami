import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.LanguagePackLogic;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * اختبارات حزم اللغات: تصدير الست وذهاب-إيابها، إكمال الناقص من العربية/الإنجليزية مع عدّه، ورفض
 * الزائد والخطير والضخم والمكرر وغير النصي ووسائط التنسيق المخالفة، وبحث قائمة اللغات، وتطبيق لغة
 * مضافة واتجاهها ورجوعها الآمن للعربية عند غياب الحزمة.
 */
public class LanguagePackTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void expectReject(String json, String name) {
        expectReject(json, json.getBytes(StandardCharsets.UTF_8).length, name);
    }

    private static void expectReject(String json, long bytes, String name) {
        try {
            LanguagePackLogic.parse(json, bytes);
        } catch (LanguagePackLogic.PackException e) {
            passed++;
            return;
        }
        throw new AssertionError("لم يُرفض: " + name);
    }

    private static String flat(Map<String, String> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(quote(e.getKey())).append(':').append(quote(e.getValue()));
        }
        return sb.append('}').toString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    public static void main(String[] args) throws Exception {
        // ذهاب-إياب كل لغة مدمجة: تصدير كامل ثم استيراد بلا نقص
        for (String lang : I18n.LANGUAGES) {
            String json = LanguagePackLogic.exportBuiltInJson(lang);
            check(json.contains("\"format\": \"mahami-language-pack\""), "ترويسة " + lang);
            LanguagePackLogic.Parsed parsed =
                    LanguagePackLogic.parse(json, json.getBytes(StandardCharsets.UTF_8).length);
            check(parsed.missingCount == 0, "لا نقص في " + lang);
            check(parsed.provided.size() == I18n.keyCount(), "كل المفاتيح في " + lang);
            check(lang.equals(parsed.suggestedCode), "رمز مقترح " + lang);
            check(parsed.suggestedRtl == I18n.isRtlLanguage(lang), "اتجاه مقترح " + lang);
            LanguagePackLogic.Pack pack =
                    parsed.build(
                            parsed.suggestedName, parsed.suggestedCode, parsed.suggestedRtl, "en");
            check(pack.filledCount == 0, "لا إكمال في " + lang);
            for (String key : I18n.keys()) {
                String want = "ar".equals(lang) ? key : I18n.translation(lang, key);
                check(want.equals(pack.strings.get(key)), "قيمة " + lang + " للمفتاح " + key);
            }
        }

        // ناقص: مفتاحان فقط + فارغ يُعدّ ناقصاً، إكمال عربي/إنجليزي
        Map<String, String> few = new LinkedHashMap<>();
        few.put("مهامي", "Meine Aufgaben");
        few.put("الإعدادات", "Einstellungen");
        few.put("التركيز", "   ");
        LanguagePackLogic.Parsed partial = LanguagePackLogic.parse(flat(few), 100);
        check(partial.provided.size() == 2, "مقدمان فقط");
        check(partial.missingCount == I18n.keyCount() - 2, "عدد الناقص");
        check(!partial.missingSample.isEmpty(), "عينة ناقص");
        LanguagePackLogic.Pack deEn = partial.build("Deutsch", "de", false, "en");
        check(
                deEn.translatedCount == 2 && deEn.filledCount == I18n.keyCount() - 2,
                "تقرير إكمال إنجليزي");
        check("Meine Aufgaben".equals(deEn.strings.get("مهامي")), "مترجم محفوظ");
        check(
                I18n.translation("en", "التركيز").equals(deEn.strings.get("التركيز")),
                "فارغ أُكمل من الإنجليزية");
        LanguagePackLogic.Pack deAr = partial.build("Deutsch", "de", false, "ar");
        check("التركيز".equals(deAr.strings.get("التركيز")), "فارغ أُكمل من العربية");

        // زائد: مفتاح غير معروف يرفض الحزمة كلها
        Map<String, String> extra = new LinkedHashMap<>(few);
        extra.put("مفتاح غير موجود", "x");
        expectReject(flat(extra), "مفتاح زائد");

        // خطير: أكواد وروابط تنفيذية ومحارف اتجاه وتحكم
        String[] dangerous = {
            "<script>alert(1)</script>",
            "javascript:alert(1)",
            "<a href=\"https://example.com\">x</a>",
            "intent://scan#Intent;scheme=zxing;end",
            "content://com.example/1",
            "file:///etc/passwd",
            "نص\u202Eمقلوب",
            "نص\u2066معزول",
            "نص\u0007جرس",
            "x\" onerror=\"alert(1)"
        };
        for (String value : dangerous) {
            Map<String, String> map = new LinkedHashMap<>();
            map.put("مهامي", value);
            expectReject(flat(map), "خطير: " + value);
        }

        // وسائط تنسيق: إسقاط %s أو تغيير نوعها أو % عارية
        Map<String, String> fmt = new LinkedHashMap<>();
        fmt.put("اللغة الحالية: %s", "Aktuelle Sprache");
        expectReject(flat(fmt), "إسقاط وسيط");
        fmt.put("اللغة الحالية: %s", "Sprache: %d");
        expectReject(flat(fmt), "تغيير نوع وسيط");
        fmt.clear();
        fmt.put("مهامي", "100% Aufgaben");
        expectReject(flat(fmt), "نسبة عارية");
        fmt.put("مهامي", "100%% Aufgaben");
        check(LanguagePackLogic.parse(flat(fmt), 100).provided.size() == 1, "نسبة مهربة مقبولة");

        // ضخم: بايتات فوق الحد، وقيمة فوق حد الطول
        expectReject("{\"مهامي\":\"x\"}", LanguagePackLogic.MAX_FILE_BYTES + 1L, "ملف ضخم");
        StringBuilder longValue = new StringBuilder();
        for (int i = 0; i < LanguagePackLogic.MAX_VALUE_CHARS + 1; i++) {
            longValue.append('x');
        }
        Map<String, String> huge = new LinkedHashMap<>();
        huge.put("مهامي", longValue.toString());
        expectReject(flat(huge), "قيمة ضخمة");

        // بنية: مكرر، غير نصي، فارغ، صيغة/إصدار غريبان، زائد بعد JSON
        expectReject("{\"مهامي\":\"a\",\"مهامي\":\"b\"}", "مكرر");
        expectReject("{\"مهامي\":42}", "غير نصي");
        expectReject("{\"مهامي\":null}", "قيمة null");
        expectReject("", "فارغ");
        expectReject("ليس json", "ليس JSON");
        expectReject("{\"مهامي\":\"a\"} زائد", "محتوى زائد");
        expectReject("{\"format\":\"other\",\"strings\":" + "{\"مهامي\":\"a\"}}", "صيغة غريبة");
        expectReject(
                "{\"format\":\"mahami-language-pack\","
                        + "\"version\":99,\"strings\":{\"مهامي\":\"a\"}}",
                "إصدار غير مدعوم");
        expectReject("{\"مهامي\":\"\"}", "بلا مترجم");

        // اسم/رمز غير صالحين عند الاعتماد
        try {
            partial.build("a/b", "de", false, "en");
            throw new AssertionError("لم يُرفض اسم بمسار");
        } catch (LanguagePackLogic.PackException e) {
            passed++;
        }
        try {
            partial.build("Deutsch", "deutsch!", false, "en");
            throw new AssertionError("لم يُرفض رمز غريب");
        } catch (LanguagePackLogic.PackException e) {
            passed++;
        }
        check(
                "pt-BR".equals(partial.build("Português", "pt-br", false, "en").code),
                "تطبيع رمز منطقة");

        // بحث القائمة: اسم أصلي/إنجليزي/رمز بلا همزات أو علامات
        check(
                LanguagePackLogic.matchesSearch("francais", "Français", "French", "fr"),
                "بحث بلا علامات");
        check(
                LanguagePackLogic.matchesSearch("العربيه", "العربية", "Arabic", "ar"),
                "بحث بلا همزة/تاء");
        check(LanguagePackLogic.matchesSearch("UR", "اردو", "Urdu", "ur"), "بحث رمز");
        check(
                !LanguagePackLogic.matchesSearch("deutsch", "Français", "French", "fr"),
                "بحث بلا مطابقة");
        check(LanguagePackLogic.matchesSearch("", "Français"), "بحث فارغ يعرض الكل");

        // تطبيق لغة مضافة: ترجمة واتجاه واسم، ثم غيابها = عربية
        LanguagePackLogic.Pack pack = partial.build("Deutsch", "de", false, "en");
        pack.id = LanguagePackLogic.idForName(pack.name);
        String mode = LanguagePackLogic.modeFor(pack.id, pack.rtl);
        check(LanguagePackLogic.isCustomMode(mode), "وضع مضافة");
        check(!I18n.isRtlLanguage(mode), "اتجاه LTR من الوضع");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, mode), "تخطيط LTR");
        check("مهامي".equals(I18n.translate(mode, "مهامي")), "قبل التسجيل رجوع عربي آمن");
        I18n.registerCustomPack(pack);
        check("Meine Aufgaben".equals(I18n.translate(mode, "مهامي")), "ترجمة مضافة");
        check("Deutsch".equals(I18n.nativeName(mode)), "اسم مضافة");
        check("de".equals(I18n.localeFor(mode).getLanguage()), "Locale من رمز الحزمة");
        check(
                I18n.format(mode, "اللغة الحالية: %s", "Deutsch").contains("Deutsch"),
                "قالب بلغة مضافة");
        I18n.unregisterCustomPack(pack.id);
        check("مهامي".equals(I18n.translate(mode, "مهامي")), "بعد الحذف رجوع عربي آمن");

        // لغة مضافة RTL باتجاهها في التخطيط رغم غياب التسجيل
        String rtlMode = LanguagePackLogic.modeFor("fa-x", true);
        check(I18n.isRtlLanguage(rtlMode), "اتجاه RTL من الوضع");
        check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, rtlMode), "تخطيط RTL");
        check(DisplayLogic.isRtl(DisplayLogic.DIR_RTL, mode), "فرض RTL يغلب");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_LTR, rtlMode), "فرض LTR يغلب");

        System.out.println(
                "LanguagePackTest: " + passed + " فحصاً ناجحاً، مفاتيح=" + I18n.keyCount());
    }
}
