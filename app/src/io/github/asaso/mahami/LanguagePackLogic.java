package io.github.asaso.mahami;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * حزم اللغات القابلة للتصدير/الاستيراد (منطق نقي، JVM):
 *
 * <p>صيغة الملف JSON واحد منظم: ترويسة (format/version/language) ثم "strings" قاموس مفتاحه النص
 * العربي الأصلي كما في I18n وقيمته الترجمة، فيصلح للتعديل اليدوي أو الترجمة للغة جديدة بتغيير القيم
 * فقط. يُقبل عند الاستيراد أيضاً قاموس مسطح {مفتاح: قيمة} بلا ترويسة.
 *
 * <p>الفحص صارم لأن الملف قد يأتي من غير المستخدم: حد حجم، مفاتيح زائدة تُرفض، قيم غير نصية/مكررة
 * تُرفض، نصوص خطيرة (أكواد HTML/JS، روابط intent/content/file، محارف تحكم واتجاه خادعة، وسائط تنسيق
 * % لا تطابق الأصل) تُرفض، والمفاتيح الناقصة أو الفارغة تُكمل من العربية أو الإنجليزية مع تقرير
 * بعددها. لا تنفيذ لأي محتوى وارد: النصوص تُعرض في TextView فقط بعد هذا الفحص.
 */
public final class LanguagePackLogic {

    private LanguagePackLogic() {}

    public static final String FORMAT = "mahami-language-pack";
    public static final int FORMAT_VERSION = 1;

    /** حد حجم ملف وارد بالبايت (التصدير الكامل أصغر بكثير). */
    public static final int MAX_FILE_BYTES = 4 * 1024 * 1024;

    public static final int MAX_VALUE_CHARS = 8000;
    public static final int MAX_NAME_CHARS = 60;
    public static final int MAX_CODE_CHARS = 12;

    private static final String CUSTOM_PREFIX = "custom:";

    /** خطأ فحص حزمة: مفتاح عربي للترجمة + تفصيل اختياري. */
    public static final class PackException extends Exception {
        public final String messageKeyAr;
        public final String detail;

        PackException(String messageKeyAr, String detail) {
            super(messageKeyAr + (detail == null ? "" : " " + detail));
            this.messageKeyAr = messageKeyAr;
            this.detail = detail;
        }
    }

    /** حزمة لغة كاملة بعد الإكمال، جاهزة للحفظ والتطبيق. */
    public static final class Pack {
        public String id;
        public String name;
        public String code;
        public boolean rtl;
        public String fallback; // "ar" أو "en"

        /** كل مفاتيح I18n بقيمها (مترجمة أو مكملة). */
        public final Map<String, String> strings = new LinkedHashMap<>();

        public int translatedCount;
        public int filledCount;
    }

    /** نتيجة تحليل ملف وارد قبل اعتماد المستخدم (معاينة). */
    public static final class Parsed {
        public String suggestedName;
        public String suggestedCode;
        public boolean suggestedRtl;
        public String suggestedFallback = "en";

        /** القيم المقدمة الصالحة فقط (بلا ناقص/فارغ). */
        public final Map<String, String> provided = new LinkedHashMap<>();

        public int totalKeys;
        public int missingCount;
        public final List<String> missingSample = new ArrayList<>();

        /** بناء حزمة كاملة باسم/اتجاه/إكمال يختارها المستخدم. */
        public Pack build(String name, String code, boolean rtl, String fallback)
                throws PackException {
            Pack pack = new Pack();
            pack.name = validateName(name);
            pack.code = validateCode(code);
            pack.rtl = rtl;
            pack.fallback = "ar".equals(fallback) ? "ar" : "en";
            for (String key : I18n.keys()) {
                String value = provided.get(key);
                if (value != null) {
                    pack.strings.put(key, value);
                    pack.translatedCount++;
                } else {
                    pack.strings.put(key, fallbackValue(pack.fallback, key));
                    pack.filledCount++;
                }
            }
            return pack;
        }
    }

    private static String fallbackValue(String fallback, String key) {
        if ("ar".equals(fallback)) return key;
        String en = I18n.translation("en", key);
        return en != null ? en : key;
    }

    // ---------- وضع اللغة المضافة ----------

    /** وضع لغة مضافة محفوظ في تفضيل اللغة: custom:rtl:id */
    public static String modeFor(String id, boolean rtl) {
        return CUSTOM_PREFIX + (rtl ? "rtl:" : "ltr:") + id;
    }

    public static boolean isCustomMode(String mode) {
        if (mode == null) return false;
        String v = mode.trim();
        return (v.startsWith(CUSTOM_PREFIX + "rtl:") || v.startsWith(CUSTOM_PREFIX + "ltr:"))
                && v.length() > CUSTOM_PREFIX.length() + 4;
    }

    public static boolean modeRtl(String mode) {
        return mode != null && mode.trim().startsWith(CUSTOM_PREFIX + "rtl:");
    }

    public static String modeId(String mode) {
        if (!isCustomMode(mode)) return null;
        return mode.trim().substring(CUSTOM_PREFIX.length() + 4);
    }

    // ---------- التصدير ----------

    /**
     * JSON منظم قابل للقراءة والتعديل اليدوي: كل مفاتيح التطبيق مرتبة كما في I18n، بلا أي بيانات
     * مستخدم.
     */
    public static String exportJson(
            String name, String code, boolean rtl, String fallback, Map<String, String> strings) {
        StringBuilder sb = new StringBuilder(512 * 1024);
        sb.append("{\n");
        sb.append("  \"format\": ").append(quote(FORMAT)).append(",\n");
        sb.append("  \"version\": ").append(FORMAT_VERSION).append(",\n");
        sb.append("  \"instructions\": ")
                .append(
                        quote(
                                "Edit the values in \"strings\" only; do not change "
                                        + "the Arabic keys. To translate into a new language, "
                                        + "replace every value, set language.name/code/"
                                        + "direction, then import the file in Settings. "
                                        + "Missing or empty values are filled from Arabic "
                                        + "or English on import. Keep %s/%d placeholders "
                                        + "exactly as in the key; write %% for a percent sign."))
                .append(",\n");
        sb.append("  \"language\": {\n");
        sb.append("    \"name\": ").append(quote(name)).append(",\n");
        sb.append("    \"code\": ").append(quote(code)).append(",\n");
        sb.append("    \"direction\": ").append(quote(rtl ? "rtl" : "ltr")).append(",\n");
        sb.append("    \"fallback\": ")
                .append(quote("ar".equals(fallback) ? "ar" : "en"))
                .append("\n  },\n");
        sb.append("  \"strings\": {\n");
        boolean first = true;
        for (String key : I18n.keys()) {
            String value = strings == null ? null : strings.get(key);
            if (value == null) value = key;
            if (!first) sb.append(",\n");
            first = false;
            sb.append("    ").append(quote(key)).append(": ").append(quote(value));
        }
        sb.append("\n  }\n}\n");
        return sb.toString();
    }

    /** تصدير لغة مدمجة من الست بقيمها الكاملة. */
    public static String exportBuiltInJson(String lang) {
        String code = I18n.normalizeLanguage(lang);
        Map<String, String> strings = new LinkedHashMap<>();
        for (String key : I18n.keys()) {
            String value = I18n.translation(code, key);
            strings.put(key, value != null ? value : key);
        }
        return exportJson(I18n.nativeName(code), code, I18n.isRtlLanguage(code), "en", strings);
    }

    public static String exportFileName(String codeOrName) {
        String slug = slug(codeOrName);
        return "mahami-language-" + (slug.isEmpty() ? "pack" : slug) + ".json";
    }

    /** معرّف ملف آمن من اسم اللغة + بصمة قصيرة للتمييز. */
    public static String idForName(String name) {
        String slug = slug(name);
        if (slug.isEmpty()) slug = "language";
        if (slug.length() > 40) slug = slug.substring(0, 40);
        int hash = name == null ? 0 : name.trim().hashCode();
        return slug + "-" + Integer.toHexString(hash & 0xfffff);
    }

    private static String slug(String raw) {
        if (raw == null) return "";
        String v =
                Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
                        .replaceAll("\\p{M}+", "");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            } else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '-') {
                sb.append('-');
            }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') {
            sb.deleteCharAt(sb.length() - 1);
        }
        return sb.toString();
    }

    // ---------- الاستيراد والفحص ----------

    /**
     * تحليل وفحص ملف وارد. يرمي PackException عند أي رفض؛ الناقص/الفارغ لا يرفض بل يُعدّ ليُكمل عند
     * البناء.
     */
    public static Parsed parse(String text, long byteLength) throws PackException {
        if (byteLength > MAX_FILE_BYTES || (text != null && text.length() > MAX_FILE_BYTES)) {
            throw new PackException(
                    "ملف حزمة اللغة أكبر من الحد المسموح (%s)",
                    String.valueOf(MAX_FILE_BYTES / (1024 * 1024)) + "MB");
        }
        if (text == null || text.trim().isEmpty()) {
            throw new PackException("ملف حزمة اللغة فارغ أو ليس JSON صالحاً", null);
        }
        Object root = new JsonParser(text).parseRoot();
        if (!(root instanceof Map)) {
            throw new PackException("صيغة ملف حزمة اللغة غير معروفة", null);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> top = (Map<String, Object>) root;

        Parsed parsed = new Parsed();
        Map<String, Object> stringsMap;
        if (top.containsKey("strings") || top.containsKey("format")) {
            Object format = top.get("format");
            if (format != null && !FORMAT.equals(format)) {
                throw new PackException("صيغة ملف حزمة اللغة غير معروفة", null);
            }
            Object version = top.get("version");
            if (version != null) {
                if (!(version instanceof Number)
                        || ((Number) version).intValue() != FORMAT_VERSION) {
                    throw new PackException(
                            "إصدار حزمة اللغة غير مدعوم: %s", String.valueOf(version));
                }
            }
            Object strings = top.get("strings");
            if (!(strings instanceof Map)) {
                throw new PackException("صيغة ملف حزمة اللغة غير معروفة", null);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) strings;
            stringsMap = cast;
            Object language = top.get("language");
            if (language instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> meta = (Map<String, Object>) language;
                parsed.suggestedName = asString(meta.get("name"));
                parsed.suggestedCode = asString(meta.get("code"));
                parsed.suggestedRtl = "rtl".equalsIgnoreCase(asString(meta.get("direction")));
                if ("ar".equalsIgnoreCase(asString(meta.get("fallback")))) {
                    parsed.suggestedFallback = "ar";
                }
            }
        } else {
            // قاموس مسطح {مفتاح عربي: ترجمة}
            stringsMap = top;
        }

        List<String> extra = new ArrayList<>();
        for (Map.Entry<String, Object> e : stringsMap.entrySet()) {
            String key = e.getKey() == null ? "" : e.getKey().trim();
            if (!I18n.keys().contains(key)) {
                extra.add(key);
                continue;
            }
            if (!(e.getValue() instanceof String)) {
                throw new PackException("قيمة غير نصية في حزمة اللغة للمفتاح: %s", shorten(key));
            }
            String value = (String) e.getValue();
            if (value.trim().isEmpty()) continue; // ناقص يُكمل
            validateValue(key, value);
            parsed.provided.put(key, value);
        }
        if (!extra.isEmpty()) {
            StringBuilder sample = new StringBuilder();
            for (int i = 0; i < Math.min(3, extra.size()); i++) {
                if (i > 0) sample.append("، ");
                sample.append(shorten(extra.get(i)));
            }
            throw new PackException(
                    "مفاتيح زائدة غير معروفة في حزمة اللغة (%s): %s",
                    extra.size() + "\u0001" + sample);
        }
        if (parsed.provided.isEmpty()) {
            throw new PackException("حزمة اللغة بلا نصوص مترجمة", null);
        }
        parsed.totalKeys = I18n.keyCount();
        for (String key : I18n.keys()) {
            if (!parsed.provided.containsKey(key)) {
                parsed.missingCount++;
                if (parsed.missingSample.size() < 5) {
                    parsed.missingSample.add(key);
                }
            }
        }
        return parsed;
    }

    private static String asString(Object v) {
        return v instanceof String ? ((String) v).trim() : null;
    }

    private static String shorten(String s) {
        if (s == null) return "";
        String v = s.replace('\n', ' ').trim();
        return v.length() > 60 ? v.substring(0, 60) + "…" : v;
    }

    /** اسم لغة يختاره المستخدم: ظاهر وآمن كاسم ملف. */
    public static String validateName(String raw) throws PackException {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()
                || name.length() > MAX_NAME_CHARS
                || hasDangerousChars(name)
                || name.matches(".*[/\\\\:*?\"<>|].*")
                || name.startsWith(".")) {
            throw new PackException("اسم اللغة غير صالح", null);
        }
        return name;
    }

    /** رمز لغة اختياري مثل de أو pt-BR؛ فارغ مقبول. */
    public static String validateCode(String raw) throws PackException {
        String code = raw == null ? "" : raw.trim();
        if (code.isEmpty()) return "";
        if (code.length() > MAX_CODE_CHARS || !code.matches("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?")) {
            throw new PackException("رمز اللغة غير صالح", null);
        }
        int dash = code.indexOf('-');
        if (dash < 0) return code.toLowerCase(Locale.ROOT);
        return code.substring(0, dash).toLowerCase(Locale.ROOT)
                + "-"
                + code.substring(dash + 1).toUpperCase(Locale.ROOT);
    }

    private static void validateValue(String key, String value) throws PackException {
        if (value.length() > MAX_VALUE_CHARS) {
            throw new PackException("نص طويل جداً في حزمة اللغة للمفتاح: %s", shorten(key));
        }
        if (hasDangerousChars(value) || hasDangerousCode(value)) {
            throw new PackException("نص خطير أو غير صالح في حزمة اللغة للمفتاح: %s", shorten(key));
        }
        if (!formatSpecs(key).equals(formatSpecs(value)) || hasBarePercent(value)) {
            throw new PackException("وسائط التنسيق لا تطابق الأصل للمفتاح: %s", shorten(key));
        }
    }

    /**
     * محارف تحكم (عدا سطر/جدولة) ومحارف اتجاه خادعة (تضمين/تجاوز/عزل ثنائي الاتجاه وعلامات اتجاه)
     * وBOM. ZWJ/ZWNJ مسموحان: تحتاجهما لغات كالأردية والفارسية.
     */
    static boolean hasDangerousChars(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\t') continue;
            if (c < 0x20 || c == 0x7F) return true;
            if (c >= '\u202A' && c <= '\u202E') return true;
            if (c >= '\u2066' && c <= '\u2069') return true;
            if (c == '\u200E' || c == '\u200F' || c == '\uFEFF') {
                return true;
            }
        }
        return false;
    }

    /** أكواد وروابط تنفيذية لا مكان لها في نص واجهة. */
    static boolean hasDangerousCode(String s) {
        String v = s.toLowerCase(Locale.ROOT);
        String[] needles = {
            "<script",
            "</script",
            "<iframe",
            "<object",
            "<embed",
            "<form",
            "<input",
            "<button",
            "<a ",
            "<a>",
            "javascript:",
            "vbscript:",
            "data:text/html",
            "intent://",
            "content://",
            "file://",
            "onerror=",
            "onclick=",
            "onload="
        };
        for (String needle : needles) {
            if (v.contains(needle)) return true;
        }
        return false;
    }

    /**
     * وسائط تنسيق مرتبة كما تظهر (حرف التحويل فقط)، مع تجاهل %% الحرفية. المقارنة بالأصل تمنع إسقاط
     * الشاشة أو تغيير نوع الوسيط عند String.format.
     */
    static List<Character> formatSpecs(String s) {
        List<Character> specs = new ArrayList<>();
        if (s == null) return specs;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '%') continue;
            int j = i + 1;
            if (j < s.length() && s.charAt(j) == '%') {
                i = j;
                continue;
            }
            // %2$s أو %-10.2f ونحوها
            while (j < s.length() && "0123456789$.-+ #,(".indexOf(s.charAt(j)) >= 0) {
                j++;
            }
            if (j < s.length() && Character.isLetter(s.charAt(j))) {
                specs.add(s.charAt(j));
                i = j;
            }
        }
        return specs;
    }

    /** % لا تتبعها صيغة صالحة ولا %%: تُكتب %% حرفياً. */
    static boolean hasBarePercent(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '%') continue;
            int j = i + 1;
            if (j < s.length() && s.charAt(j) == '%') {
                i = j;
                continue;
            }
            while (j < s.length() && "0123456789$.-+ #,(".indexOf(s.charAt(j)) >= 0) {
                j++;
            }
            if (j >= s.length() || !Character.isLetter(s.charAt(j))) {
                return true;
            }
            i = j;
        }
        return false;
    }

    // ---------- بحث قائمة اللغات ----------

    /**
     * مطابقة بحث بالاسم الأصلي أو الإنجليزي أو الرمز، بلا حساسية لحالة الأحرف أو الهمزات/التشكيل
     * العربي أو علامات اللاتينية (francais تطابق Français).
     */
    public static boolean matchesSearch(String query, String... fields) {
        String q = normalizeSearch(query);
        if (q.isEmpty()) return true;
        if (fields == null) return false;
        for (String field : fields) {
            if (field != null && normalizeSearch(field).contains(q)) {
                return true;
            }
        }
        return false;
    }

    static String normalizeSearch(String raw) {
        if (raw == null) return "";
        String v =
                Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
                        .replaceAll("\\p{M}+", "");
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            switch (c) {
                case 'إ':
                case 'أ':
                case 'آ':
                    c = 'ا';
                    break;
                case 'ة':
                    c = 'ه';
                    break;
                case 'ى':
                    c = 'ي';
                    break;
                case 'ؤ':
                    c = 'و';
                    break;
                case 'ئ':
                    c = 'ي';
                    break;
                default:
                    break;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // ---------- JSON صارم صغير ----------

    static String quote(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /**
     * محلل JSON صارم لهذا الاستعمال: كائنات ونصوص وأرقام ومنطقيات وقوائم، يرفض المفاتيح المكررة
     * والمحارف الخام والهروب غير الصالح والمحتوى الزائد والتداخل العميق. القيم غير النصية داخل
     * strings تُرفض لاحقاً برسالة أوضح.
     */
    private static final class JsonParser {
        private final String text;
        private int pos;

        JsonParser(String text) {
            this.text = text;
        }

        Object parseRoot() throws PackException {
            skipWs();
            // BOM في أول الملف مقبول من محررات ويندوز
            if (pos < text.length() && text.charAt(pos) == '\uFEFF') {
                pos++;
                skipWs();
            }
            Object value = parseValue(0);
            skipWs();
            if (pos != text.length()) throw invalid();
            return value;
        }

        private PackException invalid() {
            return new PackException("ملف حزمة اللغة فارغ أو ليس JSON صالحاً", null);
        }

        private void skipWs() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private Object parseValue(int depth) throws PackException {
            if (depth > 8 || pos >= text.length()) throw invalid();
            char c = text.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't' && text.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (c == 'f' && text.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            if (c == 'n' && text.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                return parseNumber();
            }
            throw invalid();
        }

        private Map<String, Object> parseObject(int depth) throws PackException {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWs();
            if (pos < text.length() && text.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw invalid();
                }
                String key = parseString();
                if (map.containsKey(key)) {
                    throw new PackException("مفتاح مكرر في حزمة اللغة: %s", shorten(key));
                }
                skipWs();
                if (pos >= text.length() || text.charAt(pos) != ':') {
                    throw invalid();
                }
                pos++;
                skipWs();
                map.put(key, parseValue(depth + 1));
                skipWs();
                if (pos >= text.length()) throw invalid();
                char c = text.charAt(pos++);
                if (c == '}') return map;
                if (c != ',') throw invalid();
            }
        }

        private List<Object> parseArray(int depth) throws PackException {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWs();
            if (pos < text.length() && text.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                skipWs();
                list.add(parseValue(depth + 1));
                if (list.size() > 10000) throw invalid();
                skipWs();
                if (pos >= text.length()) throw invalid();
                char c = text.charAt(pos++);
                if (c == ']') return list;
                if (c != ',') throw invalid();
            }
        }

        private String parseString() throws PackException {
            pos++; // "
            StringBuilder sb = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw invalid();
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (pos >= text.length()) throw invalid();
                char e = text.charAt(pos++);
                switch (e) {
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    case '/':
                        sb.append('/');
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        sb.append(parseUnicode());
                        break;
                    default:
                        throw invalid();
                }
            }
            throw invalid();
        }

        private String parseUnicode() throws PackException {
            int unit = hex4();
            if (unit >= 0xD800 && unit <= 0xDBFF) {
                if (pos + 1 < text.length()
                        && text.charAt(pos) == '\\'
                        && text.charAt(pos + 1) == 'u') {
                    pos += 2;
                    int low = hex4();
                    if (low < 0xDC00 || low > 0xDFFF) {
                        throw invalid();
                    }
                    return new String(
                            Character.toChars(Character.toCodePoint((char) unit, (char) low)));
                }
                throw invalid();
            }
            if (unit >= 0xDC00 && unit <= 0xDFFF) throw invalid();
            return String.valueOf((char) unit);
        }

        private int hex4() throws PackException {
            if (pos + 4 > text.length()) throw invalid();
            int value = 0;
            for (int i = 0; i < 4; i++) {
                int digit = Character.digit(text.charAt(pos++), 16);
                if (digit < 0) throw invalid();
                value = (value << 4) | digit;
            }
            return value;
        }

        private Number parseNumber() throws PackException {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') pos++;
            while (pos < text.length() && "0123456789.eE+-".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            try {
                return Double.valueOf(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw invalid();
            }
        }
    }

    /** عينة مفاتيح ناقصة للعرض (غير قابلة للتعديل). */
    public static List<String> sampleOf(List<String> list) {
        return Collections.unmodifiableList(list);
    }
}
