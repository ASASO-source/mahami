package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * منطق خالص لالتقاط المشاركة (5.0): استخراج عنوان مقترح وروابط من نص مشارك (ACTION_SEND) وبناء
 * ملاحظات المهمة ونص مهيأ للمساعد. بلا أي اعتماد على أندرويد حتى يُختبر على JVM
 * (tests/V5CaptureTest.java).
 */
public final class CaptureLogic {
    private CaptureLogic() {}

    public static final int MAX_TITLE_LENGTH = 120;

    private static final Pattern LINK_PATTERN =
            Pattern.compile("(?i)\\b(?:https?://|www\\.)[^\\s<>\"'()\\[\\]]+");

    /** كل الروابط في النص بترتيب ظهورها ودون تكرار، مع تنظيف ذيل الترقيم. */
    public static List<String> extractLinks(String text) {
        List<String> links = new ArrayList<>();
        if (text == null) return links;
        Matcher m = LINK_PATTERN.matcher(text);
        while (m.find()) {
            String link = trimLinkTail(m.group());
            if (!link.isEmpty() && !links.contains(link)) links.add(link);
        }
        return links;
    }

    private static String trimLinkTail(String link) {
        // ترقيم لاصق بنهاية الرابط من الجملة المحيطة (عربي/إنجليزي) ليس جزءاً منه
        while (!link.isEmpty()) {
            char last = link.charAt(link.length() - 1);
            if (".,;:!?،؛؟…\"'»".indexOf(last) >= 0) {
                link = link.substring(0, link.length() - 1);
            } else {
                break;
            }
        }
        return link;
    }

    /** النص بعد حذف الروابط وطيّ الفراغات، لاستخراج عنوان بشري. */
    public static String stripLinks(String text) {
        if (text == null) return "";
        String stripped = LINK_PATTERN.matcher(text).replaceAll(" ");
        return stripped.replaceAll("[ \\t]+", " ").trim();
    }

    /**
     * عنوان مقترح قابل للتحرير: 1) موضوع المشاركة إن وُجد وله معنى، 2) أول سطر غير فارغ بعد حذف
     * الروابط وعلامات القوائم، 3) إن كان النص رابطاً فقط: «رابط من <نطاق>»، 4) صورة بلا نص: «مهمة
     * من صورة مشاركة»، وإلا «مهمة جديدة».
     */
    public static String extractTitle(String subject, String text, boolean hasImage) {
        return extractTitle(subject, text, hasImage, "ar");
    }

    public static String extractTitle(String subject, String text, boolean hasImage, String lang) {
        String fromSubject = cleanLine(stripLinks(subject));
        if (isMeaningful(fromSubject)) return truncate(fromSubject);

        if (text != null) {
            for (String rawLine : text.split("\\r?\\n")) {
                String line = cleanLine(stripLinks(rawLine));
                if (isMeaningful(line)) return truncate(line);
            }
        }

        List<String> links = extractLinks(text);
        if (!links.isEmpty()) {
            String host = hostOf(links.get(0));
            return host.isEmpty()
                    ? I18n.translate(lang, "مهمة من رابط")
                    : String.format(I18n.localeFor(lang), I18n.translate(lang, "رابط من %s"), host);
        }
        if (hasImage) return I18n.translate(lang, "مهمة من صورة مشاركة");
        return I18n.translate(lang, "مهمة جديدة");
    }

    /** سطر نظيف: بلا علامات قوائم/ترقيم بادئة وبلا فراغات زائدة. */
    static String cleanLine(String line) {
        if (line == null) return "";
        String s = line.trim();
        // علامات قوائم وترقيم شائعة في النصوص المشاركة: • - * 1. 1)
        s = s.replaceFirst("^[•·\\-*–—]+\\s*", "");
        s = s.replaceFirst("^[0-9٠-٩]+[.)\\-]\\s*", "");
        s = s.replaceAll("\\s+", " ").trim();
        // فواصل يتيمة بقيت بعد حذف رابط في أول السطر أو آخره
        s = s.replaceFirst("^[|:：،,؛;\\-]+\\s*", "");
        s = s.replaceFirst("\\s*[|:：،,؛;\\-]+$", "");
        return s.trim();
    }

    private static boolean isMeaningful(String s) {
        // سطر من حرف أو حرفين (أو ترقيم فقط) لا يصلح عنواناً
        return s != null && s.replaceAll("[^\\p{L}\\p{N}]", "").length() >= 3;
    }

    public static String truncate(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= MAX_TITLE_LENGTH) return t;
        String cut = t.substring(0, MAX_TITLE_LENGTH - 1);
        int lastSpace = cut.lastIndexOf(' ');
        if (lastSpace > MAX_TITLE_LENGTH / 2) cut = cut.substring(0, lastSpace);
        return cut.trim() + "…";
    }

    /** نطاق الرابط دون www، أو "" إن تعذّر. */
    public static String hostOf(String link) {
        if (link == null) return "";
        String s = link.trim();
        int scheme = s.indexOf("://");
        if (scheme >= 0) s = s.substring(scheme + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        if (s.toLowerCase().startsWith("www.")) s = s.substring(4);
        return s.contains(".") ? s : "";
    }

    /**
     * ملاحظات المهمة المنشأة من مشاركة: النص الأصلي كاملاً (فيه الرابط) إن اختلف عن العنوان، ثم سطر
     * مرفق لكل صورة محفوظة محلياً. attachmentNotes: أسطر جاهزة مثل «مرفق محفوظ:
     * attachments/share-….jpg».
     */
    public static String buildNotes(String title, String text, List<String> attachmentNotes) {
        StringBuilder sb = new StringBuilder();
        String body = text == null ? "" : text.trim();
        if (!body.isEmpty() && !body.equals(title == null ? "" : title.trim())) {
            sb.append(body);
        } else {
            // العنوان مأخوذ من النص نفسه؛ أبقِ الرابط وحده في الملاحظات
            for (String link : extractLinks(text)) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(link);
            }
        }
        if (attachmentNotes != null) {
            for (String note : attachmentNotes) {
                if (note == null || note.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(note.trim());
            }
        }
        return sb.toString().trim();
    }

    /** نص مهيأ يُرسل للمساعد لاستخراج مهام من المحتوى المشارك. */
    public static String assistantPrompt(String subject, String text, boolean hasImage) {
        return assistantPrompt(subject, text, hasImage, "ar");
    }

    public static String assistantPrompt(
            String subject, String text, boolean hasImage, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(
                        I18n.translate(
                                lang,
                                "استخرج من المحتوى التالي الذي شاركته معك مهام واضحة قابلة للتنفيذ،"
                                    + " واستخرج الأولوية وتاريخ الاستحقاق إن ذُكرا. إن كان المحتوى"
                                    + " رابطاً فقط فاقترح مهمة لمتابعته بعنوان وصفي:"))
                .append("\n\n");
        String subj = subject == null ? "" : subject.trim();
        if (!subj.isEmpty()) {
            sb.append(
                            String.format(
                                    I18n.localeFor(lang),
                                    I18n.translate(lang, "العنوان: %s"),
                                    subj))
                    .append('\n');
        }
        String body = text == null ? "" : text.trim();
        if (!body.isEmpty()) sb.append(body).append('\n');
        if (hasImage) {
            sb.append(
                            I18n.translate(
                                    lang,
                                    "(مرفقة أيضاً صورة مشاركة محفوظة في التطبيق؛ "
                                            + "استخرج المهام من النص أعلاه إن وُجد.)"))
                    .append("\n");
        }
        return sb.toString().trim();
    }

    /** امتداد ملف آمن من نوع MIME لصورة، أو "jpg" افتراضياً. */
    public static String extensionForMime(String mimeType) {
        if (mimeType == null) return "jpg";
        String mime = mimeType.trim().toLowerCase();
        int semi = mime.indexOf(';');
        if (semi >= 0) mime = mime.substring(0, semi).trim();
        if ("image/jpeg".equals(mime) || "image/jpg".equals(mime)) return "jpg";
        if ("image/png".equals(mime)) return "png";
        if ("image/gif".equals(mime)) return "gif";
        if ("image/webp".equals(mime)) return "webp";
        if ("image/heic".equals(mime)) return "heic";
        if ("image/heif".equals(mime)) return "heif";
        if ("image/bmp".equals(mime)) return "bmp";
        if ("image/avif".equals(mime)) return "avif";
        return "jpg";
    }
}
