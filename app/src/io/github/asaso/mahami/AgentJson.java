package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * استخراج JSON من رد النموذج وتحليله الصارم واقتباسه (نُقل حرفياً من AgentActions في 6.2-beta؛ منطق
 * نقي بلا Android). الأنواع AgentActions.JsonException/JsonNumber تبقى في AgentActions توافقاً مع
 * AgentActivityLog/AgentRoutines، والمحلّل ينتجها كما كان.
 */
final class AgentJson {
    private AgentJson() {}

    /**
     * استخراج أول JSON من رد قد يحوي أسوار ``` أو نصاً محيطاً. الأسوار أولاً؛ وإلا أول {/[ حتى قوس
     * الإغلاق المتوازن المقابل (مع تجاهل الأقواس داخل النصوص).
     */
    static String extractJson(String reply) {
        if (reply == null) return null;
        int fence = reply.indexOf("```");
        if (fence >= 0) {
            int lineEnd = reply.indexOf('\n', fence);
            int close = lineEnd < 0 ? -1 : reply.indexOf("```", lineEnd + 1);
            if (lineEnd >= 0 && close > lineEnd) {
                String inside = reply.substring(lineEnd + 1, close).trim();
                if (!inside.isEmpty()) return inside;
            }
        }
        int objStart = reply.indexOf('{');
        int arrStart = reply.indexOf('[');
        int start;
        if (objStart < 0 && arrStart < 0) return null;
        if (arrStart < 0 || (objStart >= 0 && objStart < arrStart)) {
            start = objStart;
        } else {
            start = arrStart;
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < reply.length(); i++) {
            char c = reply.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) return reply.substring(start, i + 1);
                if (depth < 0) return null;
            }
        }
        return null;
    }

    /** اقتباس نص JSON آمن (للتسلسل في السجل/الروتينات). */
    static String quoteJson(String text) {
        if (text == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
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
                    break;
            }
        }
        return sb.append('"').toString();
    }

    static class JsonParser {
        private final String text;
        private final String lang;
        private int pos;

        JsonParser(String text) {
            this(text, "ar");
        }

        JsonParser(String text, String lang) {
            this.text = text == null ? "" : text;
            this.lang = lang;
        }

        private String tr(String arabic) {
            return I18n.translate(lang, arabic);
        }

        private String f(String template, Object... args) {
            return AgentActionFormat.f(lang, template, args);
        }

        Object parse() throws AgentActions.JsonException {
            Object value = parseValue(0);
            skipWhitespace();
            if (pos != text.length()) {
                throw new AgentActions.JsonException(f("محتوى زائد بعد JSON عند الموضع %s", pos));
            }
            return value;
        }

        private Object parseValue(int depth) throws AgentActions.JsonException {
            if (depth > 12) throw new AgentActions.JsonException(tr("تداخل JSON أعمق من المسموح"));
            skipWhitespace();
            if (pos >= text.length()) throw new AgentActions.JsonException(tr("نهاية مفاجئة"));
            char c = text.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't') return parseLiteral("true", Boolean.TRUE);
            if (c == 'f') return parseLiteral("false", Boolean.FALSE);
            if (c == 'n') return parseLiteral("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return parseNumber();
            throw new AgentActions.JsonException(f("رمز غير متوقع '%s' عند الموضع %s", c, pos));
        }

        private Map<String, Object> parseObject(int depth) throws AgentActions.JsonException {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipWhitespace();
            if (consume('}')) return map;
            while (true) {
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw new AgentActions.JsonException(
                            f("مفتاح كائن غير نصي عند الموضع %s", pos));
                }
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue(depth + 1);
                if (map.containsKey(key)) {
                    throw new AgentActions.JsonException(f("مفتاح مكرر: %s", key));
                }
                map.put(key, value);
                skipWhitespace();
                if (consume('}')) return map;
                expect(',');
            }
        }

        private List<Object> parseArray(int depth) throws AgentActions.JsonException {
            List<Object> list = new ArrayList<>();
            pos++;
            skipWhitespace();
            if (consume(']')) return list;
            while (true) {
                list.add(parseValue(depth + 1));
                skipWhitespace();
                if (consume(']')) return list;
                expect(',');
            }
        }

        private String parseString() throws AgentActions.JsonException {
            StringBuilder sb = new StringBuilder();
            pos++;
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new AgentActions.JsonException(tr("رمز تحكم غير مهرب في نص"));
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
                                throw new AgentActions.JsonException(tr("هروب \\u ناقص"));
                            }
                            String hex = text.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new AgentActions.JsonException(tr("هروب \\u غير صالح"));
                            }
                            pos += 4;
                            break;
                        default:
                            throw new AgentActions.JsonException(f("هروب غير صالح: \\%s", esc));
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new AgentActions.JsonException(tr("نص غير منتهٍ"));
        }

        private AgentActions.JsonNumber parseNumber() throws AgentActions.JsonException {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') pos++;
            if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                throw new AgentActions.JsonException(f("عدد غير صالح عند الموضع %s", start));
            }
            if (text.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && text.charAt(pos) == '.') {
                pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw new AgentActions.JsonException(f("عدد غير صالح عند الموضع %s", start));
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-'))
                    pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw new AgentActions.JsonException(f("عدد غير صالح عند الموضع %s", start));
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            return new AgentActions.JsonNumber(text.substring(start, pos));
        }

        private Object parseLiteral(String literal, Object value)
                throws AgentActions.JsonException {
            if (text.regionMatches(pos, literal, 0, literal.length())) {
                pos += literal.length();
                return value;
            }
            throw new AgentActions.JsonException(f("قيمة غير صالحة عند الموضع %s", pos));
        }

        private void skipWhitespace() {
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

        private void expect(char c) throws AgentActions.JsonException {
            if (!consume(c)) {
                throw new AgentActions.JsonException(f("توقعت '%s' عند الموضع %s", c, pos));
            }
        }
    }
}
