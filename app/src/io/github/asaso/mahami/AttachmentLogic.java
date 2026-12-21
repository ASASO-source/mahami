package io.github.asaso.mahami;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;

/**
 * منطق مرفقات نقي (0.6.34): تصنيف نوع الملف من MIME والامتداد، شارة امتداد مختصرة، بصمة محتوى
 * SHA-256 لمنع إرفاق الملف نفسه مرتين بالمهمة نفسها (بالمحتوى لا بالاسم)، وحسابات عيّنة فكّ الصور
 * وحدود التكبير/ الإزاحة في العارض. بلا أي اعتماد Android ليُختبر JVM.
 */
public final class AttachmentLogic {

    public static final int KIND_IMAGE = 0;
    public static final int KIND_PDF = 1;
    public static final int KIND_DOC = 2;
    public static final int KIND_AUDIO = 3;
    public static final int KIND_ARCHIVE = 4;
    public static final int KIND_OTHER = 5;

    /** أقصى بعد لمصغرة البطاقة/المحرر بالبكسل عند الفك. */
    public static final int THUMB_MAX_PX = 256;

    /** أقصى بعد لصورة العارض ملء الشاشة بالبكسل عند الفك. */
    public static final int VIEWER_MAX_PX = 2048;

    /** حدود تكبير العارض فوق مقاس الملاءمة. */
    public static final float MIN_ZOOM = 1f;

    public static final float MAX_ZOOM = 5f;
    public static final float DOUBLE_TAP_ZOOM = 2.5f;

    private AttachmentLogic() {}

    /** امتداد الملف بأحرف صغيرة بلا نقطة، أو فارغ. */
    public static String extensionOf(String name) {
        if (name == null) return "";
        String trimmed = name.trim();
        int dot = trimmed.lastIndexOf('.');
        if (dot <= 0 || dot == trimmed.length() - 1) return "";
        String ext = trimmed.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
        // امتداد حقيقي قصير أبجدي رقمي؛ غيره جزء من الاسم
        if (ext.length() > 8) return "";
        for (int i = 0; i < ext.length(); i++) {
            char c = ext.charAt(i);
            if (!Character.isLetterOrDigit(c)) return "";
        }
        return ext;
    }

    private static boolean isOneOf(String value, String... options) {
        for (String option : options) {
            if (option.equals(value)) return true;
        }
        return false;
    }

    /**
     * نوع المرفق للعرض: MIME أولاً إن كان محدداً، وإلا الامتداد (مرفقات قديمة قد تحمل MIME فارغاً
     * أو عاماً).
     */
    public static int kindOf(String mime, String name) {
        String m = mime == null ? "" : mime.trim().toLowerCase(Locale.ROOT);
        int semi = m.indexOf(';');
        if (semi >= 0) m = m.substring(0, semi).trim();
        if (m.startsWith("image/")) return KIND_IMAGE;
        if (m.equals("application/pdf")) return KIND_PDF;
        if (m.startsWith("audio/")) return KIND_AUDIO;
        if (isOneOf(
                m,
                "application/zip",
                "application/x-zip-compressed",
                "application/x-rar-compressed",
                "application/vnd.rar",
                "application/x-7z-compressed",
                "application/x-tar",
                "application/gzip",
                "application/x-gzip",
                "application/x-bzip2",
                "application/x-xz")) {
            return KIND_ARCHIVE;
        }
        if (m.startsWith("text/")
                || m.contains("word")
                || m.contains("document")
                || m.contains("spreadsheet")
                || m.contains("presentation")
                || m.contains("opendocument")
                || m.contains("ms-excel")
                || m.contains("ms-powerpoint")
                || m.contains("rtf")) {
            return KIND_DOC;
        }
        String ext = extensionOf(name);
        if (isOneOf(
                ext, "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")) {
            return KIND_IMAGE;
        }
        if (ext.equals("pdf")) return KIND_PDF;
        if (isOneOf(ext, "mp3", "wav", "ogg", "oga", "m4a", "aac", "flac", "opus", "amr", "3gp")) {
            return KIND_AUDIO;
        }
        if (isOneOf(ext, "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "apk")) {
            return KIND_ARCHIVE;
        }
        if (isOneOf(
                ext, "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "md",
                "rtf", "csv", "epub")) {
            return KIND_DOC;
        }
        return KIND_OTHER;
    }

    public static boolean isImage(String mime, String name) {
        return kindOf(mime, name) == KIND_IMAGE;
    }

    /**
     * شارة الامتداد داخل مربع الأيقونة: حتى 4 أحرف كبيرة (PDF/DOCX/MP3/ZIP)، وبلا امتداد يعيد اسم
     * النوع المختصر بالإنجليزية المحايدة (FILE) ليُترجم خارجه.
     */
    public static String badgeLabel(String mime, String name) {
        String ext = extensionOf(name);
        if (!ext.isEmpty()) {
            String up = ext.toUpperCase(Locale.ROOT);
            return up.length() > 4 ? up.substring(0, 4) : up;
        }
        switch (kindOf(mime, name)) {
            case KIND_PDF:
                return "PDF";
            case KIND_AUDIO:
                return "AUD";
            case KIND_ARCHIVE:
                return "ZIP";
            case KIND_DOC:
                return "DOC";
            case KIND_IMAGE:
                return "IMG";
            default:
                return "FILE";
        }
    }

    /** مفتاح عربي لاسم النوع يُترجم عبر I18n.t عند العرض. */
    public static String kindLabelKey(int kind) {
        switch (kind) {
            case KIND_IMAGE:
                return "صورة";
            case KIND_PDF:
                return "ملف PDF";
            case KIND_AUDIO:
                return "ملف صوتي";
            case KIND_ARCHIVE:
                return "أرشيف مضغوط";
            case KIND_DOC:
                return "مستند";
            default:
                return "ملف";
        }
    }

    /**
     * MIME صالح للفتح/المشاركة: المخزّن إن كان محدداً، وإلا من الامتداد، وإلا عام. لا يعيد فارغاً
     * أبداً.
     */
    public static String mimeFor(String mime, String name) {
        String m = mime == null ? "" : mime.trim().toLowerCase(Locale.ROOT);
        int semi = m.indexOf(';');
        if (semi >= 0) m = m.substring(0, semi).trim();
        if (!m.isEmpty() && !m.equals("*/*") && !m.equals("application/octet-stream")) {
            return m;
        }
        String ext = extensionOf(name);
        if (isOneOf(ext, "jpg", "jpeg")) return "image/jpeg";
        if (ext.equals("png")) return "image/png";
        if (ext.equals("gif")) return "image/gif";
        if (ext.equals("webp")) return "image/webp";
        if (ext.equals("bmp")) return "image/bmp";
        if (ext.equals("heic")) return "image/heic";
        if (ext.equals("heif")) return "image/heif";
        if (ext.equals("svg")) return "image/svg+xml";
        if (ext.equals("pdf")) return "application/pdf";
        if (ext.equals("mp3")) return "audio/mpeg";
        if (ext.equals("wav")) return "audio/wav";
        if (isOneOf(ext, "ogg", "oga", "opus")) return "audio/ogg";
        if (ext.equals("m4a")) return "audio/mp4";
        if (ext.equals("aac")) return "audio/aac";
        if (ext.equals("flac")) return "audio/flac";
        if (ext.equals("zip")) return "application/zip";
        if (ext.equals("rar")) return "application/vnd.rar";
        if (ext.equals("7z")) return "application/x-7z-compressed";
        if (ext.equals("tar")) return "application/x-tar";
        if (ext.equals("gz")) return "application/gzip";
        if (ext.equals("doc")) return "application/msword";
        if (ext.equals("docx")) {
            return "application/vnd.openxmlformats-officedocument" + ".wordprocessingml.document";
        }
        if (ext.equals("xls")) return "application/vnd.ms-excel";
        if (ext.equals("xlsx")) {
            return "application/vnd.openxmlformats-officedocument" + ".spreadsheetml.sheet";
        }
        if (ext.equals("ppt")) return "application/vnd.ms-powerpoint";
        if (ext.equals("pptx")) {
            return "application/vnd.openxmlformats-officedocument" + ".presentationml.presentation";
        }
        if (ext.equals("txt") || ext.equals("md")) return "text/plain";
        if (ext.equals("csv")) return "text/csv";
        if (ext.equals("rtf")) return "application/rtf";
        if (ext.equals("epub")) return "application/epub+zip";
        if (ext.equals("apk")) {
            return "application/vnd.android.package-archive";
        }
        return m.isEmpty() ? "application/octet-stream" : m;
    }

    /** بصمة محتوى SHA-256 سداسية؛ يستهلك التيار ولا يغلقه. */
    public static String sha256Hex(InputStream in) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (n > 0) digest.update(buf, 0, n);
        }
        return toHex(digest.digest());
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xf, 16));
            sb.append(Character.forDigit(b & 0xf, 16));
        }
        return sb.toString();
    }

    /**
     * فهرس أول بصمة مطابقة في قائمة بصمات مرفقات المهمة، أو -1. البصمات الفارغة (ملف مفقود) لا
     * تُطابَق أبداً.
     */
    public static int duplicateIndex(List<String> fingerprints, String fingerprint) {
        if (fingerprints == null || fingerprint == null || fingerprint.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < fingerprints.size(); i++) {
            if (fingerprint.equals(fingerprints.get(i))) return i;
        }
        return -1;
    }

    /**
     * عامل عيّنة قوة-2 لفكّ صورة بحيث يبقى أكبر بعد قريباً من الحد دون تجاوزه كثيراً (ذاكرة خفيفة).
     */
    public static int sampleSize(int width, int height, int maxPx) {
        if (width <= 0 || height <= 0 || maxPx <= 0) return 1;
        int sample = 1;
        while (width / (sample * 2) >= maxPx || height / (sample * 2) >= maxPx) {
            sample *= 2;
            if (sample >= 64) break;
        }
        // صورة شديدة الاستطالة: لا نترك البعد الطويل ضخماً
        while (Math.max(width, height) / sample > maxPx * 2 && sample < 64) {
            sample *= 2;
        }
        return sample;
    }

    /** حجم مقروء مختصر (B/KB/MB) بأرقام لاتينية معزولة خارجياً. */
    public static String sizeLabel(long bytes) {
        if (bytes < 0) return "";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return trimNum(kb) + " KB";
        return trimNum(kb / 1024.0) + " MB";
    }

    private static String trimNum(double value) {
        if (value >= 100) return String.valueOf(Math.round(value));
        String s = String.format(Locale.US, "%.1f", value);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    /** تثبيت تكبير العارض ضمن [MIN_ZOOM, MAX_ZOOM]. */
    public static float clampZoom(float zoom) {
        if (Float.isNaN(zoom)) return MIN_ZOOM;
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
    }

    /**
     * تثبيت إزاحة محور واحد: إن كانت الصورة أصغر من العرض تُوسَّط، وإن أكبر لا تترك فراغاً عند
     * الحواف. الإزاحة هي موضع حافة الصورة الأولى نسبة لبداية العرض.
     */
    public static float clampPan(float offset, float scaledSize, float viewSize) {
        if (scaledSize <= viewSize) {
            return (viewSize - scaledSize) / 2f;
        }
        return Math.max(viewSize - scaledSize, Math.min(0f, offset));
    }

    /** هل اسم ملف آمن داخل مجلدة المرفقات (بلا تسلل مسار)؟ */
    public static boolean isSafeFileName(String name) {
        if (name == null || name.isEmpty()) return false;
        if (name.contains("/")
                || name.contains("\\")
                || name.contains("..")
                || name.indexOf('\0') >= 0) {
            return false;
        }
        return !name.equals(".") && !name.equals("..");
    }
}
