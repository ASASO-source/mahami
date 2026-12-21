package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * مساعد JSON صغير مشترك لمنطق 6.0 (قوالب وفلاتر محفوظة): تحليل متسامح وكتابة آمنة، بلا مكتبات وبلا
 * أندرويد، قابل للاختبار على JVM.
 *
 * <p>التحليل يعيد: Map&lt;String,Object&gt; / List&lt;Object&gt; / String / Double / Boolean /
 * null. أي خلل بنيوي يرمي IllegalArgumentException برسالة عربية؛ المستدعي يقرر التسامح على مستوى
 * العناصر.
 *
 * <p>حدود حماية: طول النص، وعمق التداخل، وعدد عناصر المصفوفة/الكائن.
 */
final class V6Json {

    private V6Json() {}

    static final int MAX_TEXT_LENGTH = 512 * 1024;
    static final int MAX_DEPTH = 12;
    static final int MAX_ITEMS = 10000;

    // ================= الكتابة =================

    /** نص JSON مقتبس ومهرب؛ null يعيد {@code null} حرفياً. */
    static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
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
                    if (ch < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
            }
        }
        return sb.append('"').toString();
    }

    // ================= التحليل =================

    static Object parse(String text) {
        return parse(text, "ar");
    }

    static Object parse(String text, String lang) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException(I18n.translate(lang, "JSON فارغ"));
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(I18n.translate(lang, "JSON أطول من الحد المسموح"));
        }
        Parser parser = new Parser(text, lang);
        Object value = parser.parseValue(0);
        parser.skipWhitespace();
        if (parser.pos != text.length()) {
            throw new IllegalArgumentException(
                    AgentActionFormat.f(lang, "محتوى زائد بعد JSON عند الموضع %s", parser.pos));
        }
        return value;
    }

    private static class Parser {
        private final String text;
        private final String lang;
        private int pos;

        Parser(String text) {
            this(text, "ar");
        }

        Parser(String text, String lang) {
            this.text = text;
            this.lang = lang;
        }

        private IllegalArgumentException fail(String message) {
            return new IllegalArgumentException(
                    AgentActionFormat.f(
                            lang, "%s عند الموضع %s", I18n.translate(lang, message), pos));
        }

        private String f(String template, Object... args) {
            return AgentActionFormat.f(lang, template, args);
        }

        Object parseValue(int depth) {
            if (depth > MAX_DEPTH) throw fail("تداخل JSON أعمق من المسموح");
            skipWhitespace();
            if (pos >= text.length()) throw fail("نهاية مفاجئة");
            char c = text.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't') return parseLiteral("true", Boolean.TRUE);
            if (c == 'f') return parseLiteral("false", Boolean.FALSE);
            if (c == 'n') return parseLiteral("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return parseNumber();
            throw fail(f("رمز غير متوقع '%s'", c));
        }

        private Map<String, Object> parseObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (consume('}')) return map;
            while (true) {
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw fail("مفتاح كائن غير نصي");
                }
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue(depth + 1);
                if (map.containsKey(key)) throw fail(f("مفتاح مكرر: %s", key));
                map.put(key, value);
                if (map.size() > MAX_ITEMS) throw fail("كائن أكبر من المسموح");
                skipWhitespace();
                if (consume('}')) return map;
                expect(',');
            }
        }

        private List<Object> parseArray(int depth) {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (consume(']')) return list;
            while (true) {
                list.add(parseValue(depth + 1));
                if (list.size() > MAX_ITEMS) throw fail("مصفوفة أكبر من المسموح");
                skipWhitespace();
                if (consume(']')) return list;
                expect(',');
            }
        }

        private String parseString() {
            StringBuilder sb = new StringBuilder();
            pos++; // "
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw fail("رمز تحكم غير مهرب في نص");
                if (c == '\\') {
                    if (pos >= text.length()) break;
                    char esc = text.charAt(pos++);
                    switch (esc) {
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
                            if (pos + 4 > text.length()) {
                                throw fail("هروب \\u ناقص");
                            }
                            String hex = text.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw fail("هروب \\u غير صالح");
                            }
                            pos += 4;
                            break;
                        default:
                            throw fail(f("هروب غير صالح: \\%s", esc));
                    }
                } else {
                    sb.append(c);
                }
            }
            throw fail("نص غير منتهٍ");
        }

        private Double parseNumber() {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') pos++;
            if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                throw fail("عدد غير صالح");
            }
            if (text.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && text.charAt(pos) == '.') {
                pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw fail("عدد غير صالح");
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-'))
                    pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw fail("عدد غير صالح");
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            try {
                return Double.valueOf(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw fail("عدد غير صالح");
            }
        }

        private Object parseLiteral(String literal, Object value) {
            if (text.regionMatches(pos, literal, 0, literal.length())) {
                pos += literal.length();
                return value;
            }
            throw fail("قيمة غير صالحة");
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++;
                else break;
            }
        }

        private boolean consume(char c) {
            if (pos < text.length() && text.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char c) {
            if (!consume(c)) throw fail(f("توقعت '%s'", c));
        }
    }

    // ================= قراءة متسامحة للحقول =================

    @SuppressWarnings("unchecked")
    static Map<String, Object> asObject(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    static List<Object> asArray(Object value) {
        return value instanceof List ? (List<Object>) value : null;
    }

    /** نص الحقل أو fallback إن غاب/لم يكن نصاً. */
    static String str(Map<String, Object> map, String key, String fallback) {
        if (map == null) return fallback;
        Object value = map.get(key);
        return value instanceof String ? (String) value : fallback;
    }

    /** عدد صحيح الحقل أو fallback إن غاب/لم يكن عدداً. */
    static int integer(Map<String, Object> map, String key, int fallback) {
        if (map == null) return fallback;
        Object value = map.get(key);
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return fallback;
            long rounded = Math.round(d);
            if (rounded > Integer.MAX_VALUE) return Integer.MAX_VALUE;
            if (rounded < Integer.MIN_VALUE) return Integer.MIN_VALUE;
            return (int) rounded;
        }
        return fallback;
    }

    static boolean bool(Map<String, Object> map, String key, boolean fallback) {
        if (map == null) return fallback;
        Object value = map.get(key);
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    /** قصّ نص إلى حد أقصى مع تحمل null (يعيد ""). */
    static String clamp(String value, int maxLength) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }
}
