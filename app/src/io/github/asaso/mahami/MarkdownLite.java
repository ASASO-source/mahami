package io.github.asaso.mahami;

import android.graphics.Typeface;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.AlignmentSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * محلل Markdown خفيف وآمن لفقاعات محادثة المساعد: يحوّل ردود المزوّدين من نص خام فيه **عريض**
 * وروابط وقوائم إلى نص نظيف مع واصفات تنسيق (parse، منطق نقي قابل لاختبار JVM)، ثم إلى Spannable
 * للعرض (render). لا HTML إطلاقاً، ولا يُفسَّر أي وسم داخل النص؛ ما لا يُفهم يبقى حرفياً كما هو.
 *
 * <p>المدعوم: **عريض**، *مائل*، ***كلاهما***، ~~مشطوب~~، `كود` وكتل ```، عناوين # حتى ######، قوائم
 * نقطية (- أو * أو + وبما فيها خانات [ ]/[x]) ومرقمة (1. أو ١))، اقتباس >، فاصل ---، جداول بسيطة
 * تُسطَّح إلى «خلية • خلية»، روابط [نص](url) وصور ![بديل](url) تتحول لرابط بنص البديل، وروابط عارية
 * http(s):// وwww. وبريد إلكتروني.
 *
 * <p>الأمان والحدود: - مخططات الروابط المسموحة فقط: http/https/mailto/tel؛ غيرها (javascript:
 * مثلاً) يُعرض نصه دون رابط قابل للضغط. - علامة ناقصة/غير مغلقة تبقى حرفية ولا تبتلع بقية النص،
 * والتداخل محدود العمق، وعدد الواصفات وطول ما يُحلَّل محدودان حتى لا تُعلّق رسالة طويلة/خبيثة
 * الواجهة (ما زاد يظهر حرفياً). - لا دعم لـ _مائل_ (حتى لا تفسد معرّفات مثل due_date)، ولا روابط
 * مرجعية [نص][1]، ولا تنسيق يمتد عبر أسطر (العريض داخل السطر الواحد)، ولا HTML مضمّن. -
 * العربية/RTL: لا تُدخل أي محارف تحكم اتجاه؛ ترتيب العرض على خوارزمية Bidi في أندرويد، وعلامات
 * الترقيم العربية بعد رابط عارٍ لا تدخل في الرابط. - النسخ يبقى من النص الأصلي (المستدعي ينسخ
 * message.text)، فهذا المحلل للعرض فقط ولا يغيّر المحفوظ.
 */
public final class MarkdownLite {
    private MarkdownLite() {}

    public enum Kind {
        BOLD,
        ITALIC,
        STRIKE,
        CODE,
        CODE_BLOCK,
        LINK,
        HEADING,
        LIST,
        QUOTE,
        RULE
    }

    /** واصف تنسيق على مدى [start, end) من نص النتيجة. */
    public static final class Span {
        public final Kind kind;
        public final int start;
        public final int end;

        /** وجهة الرابط (LINK فقط، وإلا null). */
        public final String url;

        /** مستوى العنوان 1..6 أو عمق القائمة 0..4. */
        public final int level;

        Span(Kind kind, int start, int end, String url, int level) {
            this.kind = kind;
            this.start = start;
            this.end = end;
            this.url = url;
            this.level = level;
        }
    }

    /** نتيجة التحليل: نص نظيف للعرض + واصفاته. */
    public static final class Result {
        public final String text;
        public final List<Span> spans;

        Result(String text, List<Span> spans) {
            this.text = text;
            this.spans = Collections.unmodifiableList(spans);
        }

        public boolean hasLinks() {
            for (Span s : spans) if (s.kind == Kind.LINK) return true;
            return false;
        }

        /** واصفات نوع معين (للاختبارات والتشخيص). */
        public List<Span> ofKind(Kind kind) {
            List<Span> out = new ArrayList<>();
            for (Span s : spans) if (s.kind == kind) out.add(s);
            return out;
        }
    }

    /** أقصى طول يُحلَّل؛ ما زاد يُلحق حرفياً كما هو. */
    static final int MAX_PARSE_CHARS = 120000;

    /** أقصى عدد واصفات؛ بعدها بقية النص حرفية. */
    public static final int MAX_SPANS = 4000;

    /** أقصى امتداد لبحث علامة إغلاق داخل السطر. */
    private static final int MAX_INLINE_SPAN = 4000;

    private static final int MAX_DEPTH = 8;
    private static final int MAX_LIST_LEVEL = 4;

    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");
    private static final Pattern WWW_HOST =
            Pattern.compile("www\\.[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)+");

    // ================= التحليل (نقي) =================

    public static Result parse(String src) {
        if (src == null || src.isEmpty()) {
            return new Result("", new ArrayList<Span>());
        }
        String normalized = src.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.length() > MAX_PARSE_CHARS) {
            Result head = parseBlocks(normalized.substring(0, MAX_PARSE_CHARS));
            String text = head.text + normalized.substring(MAX_PARSE_CHARS);
            return new Result(text, new ArrayList<>(head.spans));
        }
        return parseBlocks(normalized);
    }

    private static Result parseBlocks(String src) {
        StringBuilder out = new StringBuilder(src.length());
        List<Span> spans = new ArrayList<>();
        String[] lines = src.split("\n", -1);
        boolean inFence = false;
        boolean firstLine = true;
        for (String line : lines) {
            String trimmed = line.trim();
            if (inFence) {
                if (isFenceLine(trimmed)) {
                    inFence = false;
                    continue;
                }
                if (!firstLine) out.append('\n');
                firstLine = false;
                int start = out.length();
                out.append(line);
                addSpan(spans, Kind.CODE_BLOCK, start, out.length(), null, 0);
                continue;
            }
            if (isFenceLine(trimmed)) {
                // ```نص``` في سطر واحد: محتواه كتلة كود مباشرة.
                String single = singleLineFenceContent(trimmed);
                if (single != null) {
                    if (!firstLine) out.append('\n');
                    firstLine = false;
                    int start = out.length();
                    out.append(single);
                    addSpan(spans, Kind.CODE_BLOCK, start, out.length(), null, 0);
                } else {
                    inFence = true;
                }
                continue;
            }
            if (!firstLine) out.append('\n');
            firstLine = false;
            parseBlockLine(line, trimmed, out, spans);
        }
        // قصّ الأسطر الفارغة الطرفية (فقاعة مضغوطة) مع إزاحة الواصفات.
        int start = 0;
        int end = out.length();
        while (start < end && out.charAt(start) == '\n') start++;
        while (end > start && out.charAt(end - 1) == '\n') end--;
        if (start == 0 && end == out.length()) {
            return new Result(out.toString(), spans);
        }
        List<Span> shifted = new ArrayList<>();
        for (Span s : spans) {
            int ns = Math.max(start, s.start) - start;
            int ne = Math.min(end, s.end) - start;
            if (ne > ns) {
                shifted.add(new Span(s.kind, ns, ne, s.url, s.level));
            }
        }
        return new Result(out.substring(start, end), shifted);
    }

    private static boolean isFenceLine(String trimmed) {
        return trimmed.startsWith("```") || trimmed.startsWith("~~~");
    }

    /** محتوى ```...``` في سطر واحد، أو null إن كان فتح كتلة متعددة. */
    private static String singleLineFenceContent(String trimmed) {
        if (trimmed.length() > 6 && trimmed.startsWith("```") && trimmed.endsWith("```")) {
            String inner = trimmed.substring(3, trimmed.length() - 3);
            if (!inner.contains("```")) return inner.trim();
        }
        return null;
    }

    private static void parseBlockLine(
            String line, String trimmed, StringBuilder out, List<Span> spans) {
        if (trimmed.isEmpty()) return;
        if (spans.size() > MAX_SPANS) {
            out.append(line);
            return;
        }

        // فاصل أفقي أو سطر فصل جدول |---|---|
        if (isRuleLine(trimmed)) {
            int start = out.length();
            out.append("────────────");
            addSpan(spans, Kind.RULE, start, out.length(), null, 0);
            return;
        }

        // عنوان: # حتى ###### متبوعة بمسافة (حتى لا يصير #وسم عنواناً)
        int hashes = 0;
        while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') hashes++;
        if (hashes >= 1
                && hashes <= 6
                && hashes < trimmed.length()
                && (trimmed.charAt(hashes) == ' ' || trimmed.charAt(hashes) == '\t')) {
            String content = trimmed.substring(hashes).trim();
            // إزالة ### ختامية مفصولة بمسافة فقط (لا C# مثلاً)
            content = content.replaceAll("\\s+#+$", "");
            int start = out.length();
            parseInline(content, 0, content.length(), out, spans, 0, false);
            addSpan(spans, Kind.HEADING, start, out.length(), null, hashes);
            return;
        }

        // اقتباس
        if (trimmed.startsWith(">")) {
            String content = trimmed.substring(1).trim();
            int start = out.length();
            parseInline(content, 0, content.length(), out, spans, 0, false);
            addSpan(spans, Kind.QUOTE, start, out.length(), null, 0);
            return;
        }

        // جدول بسيط: | خلية | خلية | تُسطَّح إلى «خلية • خلية»
        if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.length() > 2) {
            String[] cells = trimmed.substring(1, trimmed.length() - 1).split("\\|", -1);
            boolean wrote = false;
            for (String cell : cells) {
                String c = cell.trim();
                if (c.isEmpty()) continue;
                if (wrote) out.append(" • ");
                parseInline(c, 0, c.length(), out, spans, 0, false);
                wrote = true;
            }
            if (wrote) return;
            out.append(line);
            return;
        }

        int indent = leadingIndent(line);
        int level = Math.min(MAX_LIST_LEVEL, indent / 2);
        String body = line.substring(Math.min(indent, line.length()));

        // قائمة نقطية: - أو * أو + ثم مسافة (لا *مائل* في أول السطر)
        if (body.length() > 2
                && (body.charAt(0) == '-' || body.charAt(0) == '*' || body.charAt(0) == '+')
                && (body.charAt(1) == ' ' || body.charAt(1) == '\t')) {
            String content = body.substring(2).trim();
            int start = out.length();
            String prefix = "• ";
            if (content.startsWith("[ ] ")) {
                prefix = "☐ ";
                content = content.substring(4).trim();
            } else if (content.startsWith("[x] ") || content.startsWith("[X] ")) {
                prefix = "☑ ";
                content = content.substring(4).trim();
            }
            out.append(prefix);
            parseInline(content, 0, content.length(), out, spans, 0, false);
            addSpan(spans, Kind.LIST, start, out.length(), null, level);
            return;
        }

        // قائمة مرقمة: 1. أو 1) أو ١. (حتى 3 أرقام)
        int numEnd = 0;
        while (numEnd < body.length() && numEnd < 3 && isDigitAny(body.charAt(numEnd))) numEnd++;
        if (numEnd >= 1
                && numEnd + 2 < body.length()
                && (body.charAt(numEnd) == '.' || body.charAt(numEnd) == ')')
                && (body.charAt(numEnd + 1) == ' ' || body.charAt(numEnd + 1) == '\t')) {
            String content = body.substring(numEnd + 2).trim();
            int start = out.length();
            out.append(body.substring(0, numEnd)).append(". ");
            parseInline(content, 0, content.length(), out, spans, 0, false);
            addSpan(spans, Kind.LIST, start, out.length(), null, level);
            return;
        }

        parseInline(line, 0, line.length(), out, spans, 0, false);
    }

    private static boolean isRuleLine(String trimmed) {
        if (trimmed.length() < 3) return false;
        char c = trimmed.charAt(0);
        if (c != '-' && c != '*' && c != '_' && c != '|') return false;
        int marks = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '-' || ch == '*' || ch == '_') marks++;
            else if (ch != ' ' && ch != '|' && ch != ':') return false;
        }
        return marks >= 3;
    }

    private static int leadingIndent(String line) {
        int n = 0;
        while (n < line.length()) {
            char c = line.charAt(n);
            if (c == ' ') n++;
            else if (c == '\t') n += 2;
            else break;
        }
        return Math.min(n, line.length());
    }

    private static boolean isDigitAny(char c) {
        return (c >= '0' && c <= '9') || (c >= '٠' && c <= '٩') || (c >= '۰' && c <= '۹');
    }

    // ---------- التنسيق داخل السطر ----------

    private static void parseInline(
            String s,
            int from,
            int to,
            StringBuilder out,
            List<Span> spans,
            int depth,
            boolean inLink) {
        int i = from;
        while (i < to) {
            if (spans.size() > MAX_SPANS || depth > MAX_DEPTH) {
                out.append(s, i, to);
                return;
            }
            char c = s.charAt(i);

            // هروب: \* \[ \` إلخ تعني الحرف نفسه حرفياً
            if (c == '\\' && i + 1 < to && isEscapable(s.charAt(i + 1))) {
                out.append(s.charAt(i + 1));
                i += 2;
                continue;
            }

            // كود داخل السطر: `...` أو ``...``
            if (c == '`') {
                int run = countRun(s, i, to, '`');
                int close = findRun(s, i + run, to, '`', run);
                if (close > i + run) {
                    String content = s.substring(i + run, close);
                    if (content.length() > 2
                            && content.startsWith(" ")
                            && content.endsWith(" ")
                            && !content.trim().isEmpty()) {
                        content = content.substring(1, content.length() - 1);
                    }
                    int start = out.length();
                    out.append(content);
                    addSpan(spans, Kind.CODE, start, out.length(), null, 0);
                    i = close + run;
                } else {
                    out.append(s, i, i + run);
                    i += run;
                }
                continue;
            }

            // رابط [نص](url) أو صورة ![بديل](url)؛ لا روابط متداخلة
            if (!inLink && (c == '[' || (c == '!' && i + 1 < to && s.charAt(i + 1) == '['))) {
                int next = tryParseLink(s, i, to, out, spans, depth);
                if (next > i) {
                    i = next;
                    continue;
                }
                out.append(c);
                i++;
                continue;
            }

            // رابط عارٍ أو بريد عند حد كلمة (أو ملتصقاً بحرف عربي
            // كـ«وhttps://…» الشائعة في النص العربي)
            if (!inLink
                    && (isWordBoundaryBefore(s, from, i) || prevIsArabicLetter(s, from, i))
                    && (c == 'h' || c == 'w' || Character.isLetterOrDigit(c))) {
                int next = tryParseBareUrl(s, i, to, out, spans);
                if (next > i) {
                    i = next;
                    continue;
                }
            }

            // عريض/مائل/مشطوب
            if (c == '*' || (c == '~' && i + 1 < to && s.charAt(i + 1) == '~')) {
                int next = tryParseEmphasis(s, i, to, out, spans, depth, inLink);
                if (next > i) {
                    i = next;
                    continue;
                }
                // فشلت العلامة: تُكتب سلسلتها كاملة حرفياً حتى لا
                // تُعاد قراءة بقاياها كعلامة أخرى (** ناقصة كمائل)
                int run = c == '~' ? 2 : countRun(s, i, to, '*');
                out.append(s, i, i + run);
                i += run;
                continue;
            }

            out.append(c);
            i++;
        }
    }

    private static boolean isEscapable(char c) {
        return "\\`*_[]()#+-.!>|~".indexOf(c) >= 0;
    }

    private static int countRun(String s, int from, int to, char c) {
        int n = 0;
        while (from + n < to && s.charAt(from + n) == c) n++;
        return n;
    }

    /** موضع سلسلة من run محرفاً بالضبط (لا أطول)، أو -1. */
    private static int findRun(String s, int from, int to, char c, int run) {
        int limit = Math.min(to, from + MAX_INLINE_SPAN);
        for (int i = from; i < limit; i++) {
            if (s.charAt(i) != c) continue;
            int n = countRun(s, i, to, c);
            if (n == run) return i;
            i += n - 1;
        }
        return -1;
    }

    private static boolean prevIsArabicLetter(String s, int from, int i) {
        if (i <= from) return false;
        char prev = s.charAt(i - 1);
        return prev >= '؀' && prev <= 'ۿ' && Character.isLetter(prev);
    }

    private static boolean isWordBoundaryBefore(String s, int from, int i) {
        if (i <= from) return true;
        char prev = s.charAt(i - 1);
        return !Character.isLetterOrDigit(prev)
                && prev != '/'
                && prev != '.'
                && prev != '@'
                && prev != '_'
                && prev != '-';
    }

    /** يعيد موضع ما بعد الرابط إن نجح، وإلا -1 دون كتابة شيء. */
    private static int tryParseLink(
            String s, int i, int to, StringBuilder out, List<Span> spans, int depth) {
        int textStart = s.charAt(i) == '!' ? i + 2 : i + 1;
        int limit = Math.min(to, i + MAX_INLINE_SPAN);
        int bracketDepth = 1;
        int textEnd = -1;
        for (int j = textStart; j < limit; j++) {
            char c = s.charAt(j);
            if (c == '\\' && j + 1 < to) {
                j++;
                continue;
            }
            if (c == '[') bracketDepth++;
            else if (c == ']' && --bracketDepth == 0) {
                textEnd = j;
                break;
            }
        }
        if (textEnd < 0 || textEnd + 1 >= to || s.charAt(textEnd + 1) != '(') return -1;
        int urlStart = textEnd + 2;
        int parenDepth = 1;
        int urlEnd = -1;
        for (int j = urlStart; j < limit; j++) {
            char c = s.charAt(j);
            if (c == '\\' && j + 1 < to) {
                j++;
                continue;
            }
            if (c == '(') parenDepth++;
            else if (c == ')' && --parenDepth == 0) {
                urlEnd = j;
                break;
            }
        }
        if (urlEnd < 0) return -1;
        String inside = s.substring(urlStart, urlEnd).trim();
        String url;
        if (inside.startsWith("<")) {
            int gt = inside.indexOf('>');
            url = gt > 1 ? inside.substring(1, gt) : "";
        } else {
            int space = indexOfWhitespace(inside);
            url = space >= 0 ? inside.substring(0, space) : inside;
        }
        url = url.replace("\\(", "(").replace("\\)", ")");
        boolean safe = isSafeUrl(url);
        int start = out.length();
        if (textEnd > textStart) {
            parseInline(s, textStart, textEnd, out, spans, depth + 1, true);
        } else if (safe) {
            out.append(url);
        }
        if (safe) {
            addSpan(spans, Kind.LINK, start, out.length(), url, 0);
        }
        return urlEnd + 1;
    }

    private static int indexOfWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    /** مخططات آمنة فقط؛ بلا مخطط أو بمخطط آخر لا يصير رابطاً. */
    public static boolean isSafeUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase(java.util.Locale.US);
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return url.length() > lower.indexOf("://") + 3 && indexOfWhitespace(url) < 0;
        }
        if (lower.startsWith("mailto:") || lower.startsWith("tel:")) {
            return url.length() > lower.indexOf(':') + 1 && indexOfWhitespace(url) < 0;
        }
        return false;
    }

    /** رابط عارٍ http(s):// أو www. أو بريد؛ -1 إن لم يكن. */
    private static int tryParseBareUrl(
            String s, int i, int to, StringBuilder out, List<Span> spans) {
        boolean http = s.startsWith("https://", i) || s.startsWith("http://", i);
        boolean www = !http && s.startsWith("www.", i);
        if (http || www) {
            int j = i;
            while (j < to && isUrlChar(s.charAt(j))) j++;
            int end = trimUrlEnd(s, i, j);
            if (end <= i) return -1;
            String text = s.substring(i, end);
            if (www) {
                Matcher m = WWW_HOST.matcher(text);
                if (!m.lookingAt()) return -1;
                // لا نلتهم مساراً بعد مضيف غير مكتمل الصيغة
                end = i + Math.max(m.end(), end - i);
                text = s.substring(i, end);
            } else {
                int hostStart = text.indexOf("://") + 3;
                if (hostStart >= text.length()) return -1;
            }
            int start = out.length();
            out.append(text);
            addSpan(spans, Kind.LINK, start, out.length(), www ? "https://" + text : text, 0);
            return end;
        }
        // بريد إلكتروني عارٍ
        Matcher m = EMAIL.matcher(s);
        m.region(i, to);
        if (m.lookingAt()) {
            int start = out.length();
            out.append(s, i, m.end());
            addSpan(spans, Kind.LINK, start, out.length(), "mailto:" + s.substring(i, m.end()), 0);
            return m.end();
        }
        return -1;
    }

    private static boolean isUrlChar(char c) {
        if (c <= ' ' || c == '<' || c == '>' || c == '"' || c == '\'' || c == '`' || c == '|'
                || c == '^' || c == '\\' || c == '{' || c == '}' || c == '*') return false;
        // ترقيم عربي/عام ينهي الرابط ولا يدخل فيه
        if ("،؛؟«»…".indexOf(c) >= 0) return false;
        return true;
    }

    /** قصّ ترقيم لاحق وأقواس إغلاق غير متوازنة من آخر الرابط. */
    private static int trimUrlEnd(String s, int start, int end) {
        while (end > start) {
            char last = s.charAt(end - 1);
            if (".,;:!?…'\"»".indexOf(last) >= 0) {
                end--;
                continue;
            }
            if (last == ')' || last == ']') {
                char open = last == ')' ? '(' : '[';
                int opens = 0;
                int closes = 0;
                for (int k = start; k < end; k++) {
                    if (s.charAt(k) == open) opens++;
                    else if (s.charAt(k) == last) closes++;
                }
                if (closes > opens) {
                    end--;
                    continue;
                }
            }
            break;
        }
        return end;
    }

    /**
     * **عريض** و*مائل* و***كلاهما*** و~~مشطوب~~. يعيد موضع ما بعد العلامة الختامية، أو -1 إن لم
     * تُغلق (حينها تبقى العلامة حرفية ويتابع التحليل بعدها).
     */
    private static int tryParseEmphasis(
            String s,
            int i,
            int to,
            StringBuilder out,
            List<Span> spans,
            int depth,
            boolean inLink) {
        if (s.charAt(i) == '~') {
            if (!validOpener(s, i + 2, to)) return -1;
            int close = findCloser(s, i + 2, to, "~~");
            if (close < 0) return -1;
            int start = out.length();
            parseInline(s, i + 2, close, out, spans, depth + 1, inLink);
            addSpan(spans, Kind.STRIKE, start, out.length(), null, 0);
            return close + 2;
        }
        int run = countRun(s, i, to, '*');
        if (run > 3) return -1;
        // مائل مفرد داخل أرقام (2*3*4) عملية حسابية لا تنسيق
        if (run == 1 && i > 0 && Character.isDigit(s.charAt(i - 1))) {
            return -1;
        }
        if (!validOpener(s, i + run, to)) return -1;
        int close;
        if (run == 1) {
            close = findItalicCloser(s, i + 1, to);
        } else {
            close = findCloser(s, i + run, to, run == 3 ? "***" : "**");
        }
        if (close < 0) return -1;
        int start = out.length();
        parseInline(s, i + run, close, out, spans, depth + 1, inLink);
        if (run >= 2) {
            addSpan(spans, Kind.BOLD, start, out.length(), null, 0);
        }
        if (run == 1 || run == 3) {
            addSpan(spans, Kind.ITALIC, start, out.length(), null, 0);
        }
        return close + run;
    }

    /** فاتحة صالحة: يليها محرف غير فراغ وغير علامة الإغلاق نفسها. */
    private static boolean validOpener(String s, int after, int to) {
        return after < to && !Character.isWhitespace(s.charAt(after));
    }

    /** أول إغلاق يسبقه محرف غير فراغ وبمحتوى غير فارغ. */
    private static int findCloser(String s, int from, int to, String delim) {
        int limit = Math.min(to, from + MAX_INLINE_SPAN);
        int idx = s.indexOf(delim, from);
        while (idx >= 0 && idx < limit) {
            if (idx > from && !Character.isWhitespace(s.charAt(idx - 1))) {
                return idx;
            }
            idx = s.indexOf(delim, idx + 1);
        }
        return -1;
    }

    /** إغلاق مائل مفرد، متخطياً أزواج ** ليعمل **داخل** المائل. */
    private static int findItalicCloser(String s, int from, int to) {
        int limit = Math.min(to, from + MAX_INLINE_SPAN);
        for (int j = from; j < limit; j++) {
            if (s.charAt(j) != '*') continue;
            if (j + 1 < to && s.charAt(j + 1) == '*') {
                j++; // زوج عريض داخلي، ليس إغلاقاً للمائل
                continue;
            }
            if (j == from || Character.isWhitespace(s.charAt(j - 1))) {
                continue;
            }
            if (j + 1 < to && Character.isDigit(s.charAt(j + 1))) {
                continue;
            }
            return j;
        }
        return -1;
    }

    private static void addSpan(
            List<Span> spans, Kind kind, int start, int end, String url, int level) {
        if (end > start && spans.size() <= MAX_SPANS) {
            spans.add(new Span(kind, start, end, url, level));
        }
    }

    // ================= العرض (Spannable) =================

    /**
     * تحويل نتيجة التحليل إلى Spannable للعرض في TextView. density: بكسل لكل dp (لهوامش
     * القوائم/الاقتباس). الروابط URLSpan: على المستدعي ضبط LinkMovementMethod ولون الروابط على الـ
     * TextView حتى تُضغط وتتلون.
     */
    public static CharSequence render(
            Result result, float density, int codeBackground, int mutedColor) {
        return render(result, density, codeBackground, mutedColor, mutedColor);
    }

    /**
     * عرض بألوان اللوحة: accentColor لعناوين الأقسام وشريط الاقتباس، حتى يتدرج الرد بصرياً (عنوان
     * مميز، اقتباس بهامش وشريط، فاصل متمركز) بدل كتلة نص واحدة.
     */
    public static CharSequence render(
            Result result, float density, int codeBackground, int mutedColor, int accentColor) {
        SpannableStringBuilder ssb = new SpannableStringBuilder(result.text);
        int len = result.text.length();
        for (Span s : result.spans) {
            int start = Math.max(0, Math.min(s.start, len));
            int end = Math.max(start, Math.min(s.end, len));
            if (end <= start) continue;
            int flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE;
            switch (s.kind) {
                case BOLD:
                    ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, flags);
                    break;
                case ITALIC:
                    ssb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, flags);
                    break;
                case STRIKE:
                    ssb.setSpan(new StrikethroughSpan(), start, end, flags);
                    break;
                case CODE:
                case CODE_BLOCK:
                    ssb.setSpan(new TypefaceSpan("monospace"), start, end, flags);
                    ssb.setSpan(new BackgroundColorSpan(codeBackground), start, end, flags);
                    ssb.setSpan(new RelativeSizeSpan(0.92f), start, end, flags);
                    break;
                case LINK:
                    if (s.url != null) {
                        ssb.setSpan(new URLSpan(s.url), start, end, flags);
                    }
                    break;
                case HEADING:
                    ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, flags);
                    ssb.setSpan(new RelativeSizeSpan(headingScale(s.level)), start, end, flags);
                    ssb.setSpan(new ForegroundColorSpan(accentColor), start, end, flags);
                    break;
                case LIST:
                    {
                        int first = Math.round(s.level * 14f * density);
                        int rest = first + Math.round(16f * density);
                        ssb.setSpan(new LeadingMarginSpan.Standard(first, rest), start, end, flags);
                        break;
                    }
                case QUOTE:
                    {
                        int margin = Math.round(14f * density);
                        ssb.setSpan(
                                new android.text.style.QuoteSpan(accentColor), start, end, flags);
                        ssb.setSpan(
                                new LeadingMarginSpan.Standard(margin, margin), start, end, flags);
                        ssb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, flags);
                        ssb.setSpan(new ForegroundColorSpan(mutedColor), start, end, flags);
                        break;
                    }
                case RULE:
                    ssb.setSpan(new ForegroundColorSpan(mutedColor), start, end, flags);
                    ssb.setSpan(new RelativeSizeSpan(0.8f), start, end, flags);
                    ssb.setSpan(
                            new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                            start,
                            end,
                            flags);
                    break;
            }
        }
        return ssb;
    }

    /** تحليل + عرض في خطوة واحدة. */
    public static CharSequence render(
            String src, float density, int codeBackground, int mutedColor) {
        return render(parse(src), density, codeBackground, mutedColor);
    }

    /** تحليل + عرض بألوان اللوحة في خطوة واحدة. */
    public static CharSequence render(
            String src, float density, int codeBackground, int mutedColor, int accentColor) {
        return render(parse(src), density, codeBackground, mutedColor, accentColor);
    }

    private static float headingScale(int level) {
        switch (level) {
            case 1:
                return 1.35f;
            case 2:
                return 1.25f;
            case 3:
                return 1.15f;
            default:
                return 1.05f;
        }
    }
}
