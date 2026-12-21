import io.github.asaso.mahami.AttachmentLogic;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لعارض المرفقات (0.6.34): تصنيف النوع من MIME والامتداد، شارة الامتداد، MIME الفتح،
 * بصمة محتوى SHA-256 ومنع التكرار بالمحتوى لا الاسم، عيّنة فكّ المصغرات/العارض، حدود تكبير وإزاحة
 * العارض، وأسماء ملفات آمنة لمزوّد URI. الشكل واللمس الفعلي على الجهاز فقط بعد تسجيل المزوّد في
 * المانيفست.
 */
public class V0634AttachmentViewerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        testKinds();
        testBadgesAndMime();
        testFingerprintDuplicates();
        testSamplingAndZoom();
        testSafeNamesAndSizes();
        testSourceShape();
        System.out.println("V0634AttachmentViewerTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testKinds() {
        check(
                AttachmentLogic.kindOf("image/jpeg", "x.bin") == AttachmentLogic.KIND_IMAGE,
                "MIME صورة يغلب");
        check(
                AttachmentLogic.kindOf("", "photo.HEIC") == AttachmentLogic.KIND_IMAGE,
                "امتداد صورة بلا MIME");
        check(
                AttachmentLogic.kindOf("application/octet-stream", "report.pdf")
                        == AttachmentLogic.KIND_PDF,
                "PDF بالامتداد عند MIME عام");
        check(
                AttachmentLogic.kindOf("application/pdf", "x") == AttachmentLogic.KIND_PDF,
                "PDF بـMIME");
        check(AttachmentLogic.kindOf("", "notes.docx") == AttachmentLogic.KIND_DOC, "مستند docx");
        check(AttachmentLogic.kindOf("text/plain", "a") == AttachmentLogic.KIND_DOC, "نص مستند");
        check(
                AttachmentLogic.kindOf("audio/mpeg", "a") == AttachmentLogic.KIND_AUDIO,
                "صوت بـMIME");
        check(
                AttachmentLogic.kindOf("", "voice.m4a") == AttachmentLogic.KIND_AUDIO,
                "صوت بالامتداد");
        check(
                AttachmentLogic.kindOf("", "backup.zip") == AttachmentLogic.KIND_ARCHIVE,
                "أرشيف zip");
        check(
                AttachmentLogic.kindOf("application/x-7z-compressed", "a")
                        == AttachmentLogic.KIND_ARCHIVE,
                "أرشيف 7z بـMIME");
        check(AttachmentLogic.kindOf("", "data.xyzq") == AttachmentLogic.KIND_OTHER, "نوع آخر");
        check(AttachmentLogic.kindOf(null, null) == AttachmentLogic.KIND_OTHER, "فارغ لا يسقط");
        check(AttachmentLogic.isImage("image/png; charset=binary", "x"), "MIME بمعاملات يُنظَّف");
    }

    private static void testBadgesAndMime() {
        check("PDF".equals(AttachmentLogic.badgeLabel("", "report.pdf")), "شارة PDF");
        check("DOCX".equals(AttachmentLogic.badgeLabel("", "a.docx")), "شارة DOCX");
        check("MP3".equals(AttachmentLogic.badgeLabel("audio/mpeg", "song.mp3")), "شارة MP3");
        check("JPEG".equals(AttachmentLogic.badgeLabel("", "a.jpeg")), "شارة بأربعة أحرف كحد أقصى");
        check("FILE".equals(AttachmentLogic.badgeLabel("", "noext")), "بلا امتداد FILE");
        check(
                "AUD".equals(AttachmentLogic.badgeLabel("audio/mpeg", "noext")),
                "صوت بلا امتداد AUD");
        check(
                "application/pdf"
                        .equals(AttachmentLogic.mimeFor("application/octet-stream", "r.pdf")),
                "MIME فتح PDF من الامتداد");
        check("image/jpeg".equals(AttachmentLogic.mimeFor("", "p.jpg")), "MIME صورة من الامتداد");
        check(
                "image/png".equals(AttachmentLogic.mimeFor("image/png", "p.jpg")),
                "MIME مخزّن محدد يبقى");
        check(
                "application/octet-stream".equals(AttachmentLogic.mimeFor("", "x.xyzq")),
                "مجهول عام لا فارغ");
        check(
                "صورة".equals(AttachmentLogic.kindLabelKey(AttachmentLogic.KIND_IMAGE)),
                "مفتاح اسم الصورة");
        check(
                "ملف PDF".equals(AttachmentLogic.kindLabelKey(AttachmentLogic.KIND_PDF)),
                "مفتاح اسم PDF");
    }

    private static void testFingerprintDuplicates() throws Exception {
        String a =
                AttachmentLogic.sha256Hex(
                        new ByteArrayInputStream("same-content".getBytes(StandardCharsets.UTF_8)));
        String b =
                AttachmentLogic.sha256Hex(
                        new ByteArrayInputStream("same-content".getBytes(StandardCharsets.UTF_8)));
        String c =
                AttachmentLogic.sha256Hex(
                        new ByteArrayInputStream("other-content".getBytes(StandardCharsets.UTF_8)));
        check(a.length() == 64, "بصمة SHA-256 كاملة");
        check(a.equals(b), "نفس المحتوى نفس البصمة ولو اختلف الاسم");
        check(!a.equals(c), "محتوى مختلف بصمة مختلفة");
        List<String> existing = Arrays.asList(c, "", a);
        check(AttachmentLogic.duplicateIndex(existing, b) == 2, "تكرار المحتوى يُكتشف بموضعه");
        check(AttachmentLogic.duplicateIndex(existing, c) == 0, "أول مطابقة");
        check(AttachmentLogic.duplicateIndex(existing, "") == -1, "بصمة فارغة لا تُطابَق");
        check(
                AttachmentLogic.duplicateIndex(Arrays.asList("", ""), a) == -1,
                "ملفات مفقودة لا تمنع الإرفاق");
        check(AttachmentLogic.duplicateIndex(null, a) == -1, "قائمة فارغة آمنة");
    }

    private static void testSamplingAndZoom() {
        check(
                AttachmentLogic.sampleSize(4000, 3000, AttachmentLogic.THUMB_MAX_PX) >= 8,
                "مصغرة صورة كبيرة تُعيَّن بقوة");
        check(
                AttachmentLogic.sampleSize(200, 150, AttachmentLogic.THUMB_MAX_PX) == 1,
                "صورة صغيرة بلا عيّنة");
        check(
                AttachmentLogic.sampleSize(8000, 500, AttachmentLogic.VIEWER_MAX_PX) >= 2,
                "بعد طويل شديد لا يبقى ضخماً");
        check(AttachmentLogic.sampleSize(0, 0, 256) == 1, "أبعاد صفر آمنة");
        check(AttachmentLogic.clampZoom(0.5f) == AttachmentLogic.MIN_ZOOM, "تكبير أدنى");
        check(AttachmentLogic.clampZoom(99f) == AttachmentLogic.MAX_ZOOM, "تكبير أقصى");
        check(AttachmentLogic.clampZoom(Float.NaN) == AttachmentLogic.MIN_ZOOM, "NaN آمن");
        // صورة أصغر من العرض تُوسَّط
        check(AttachmentLogic.clampPan(0f, 400f, 1000f) == 300f, "توسيط صورة أصغر");
        // صورة أكبر: لا فراغ عند الحواف
        check(AttachmentLogic.clampPan(50f, 2000f, 1000f) == 0f, "حافة أولى لا فراغ");
        check(AttachmentLogic.clampPan(-1500f, 2000f, 1000f) == -1000f, "حافة أخيرة لا فراغ");
        check(AttachmentLogic.clampPan(-500f, 2000f, 1000f) == -500f, "إزاحة داخلية تبقى");
    }

    private static void testSafeNamesAndSizes() {
        check(AttachmentLogic.isSafeFileName("123_photo.jpg"), "اسم مخزّن آمن");
        check(!AttachmentLogic.isSafeFileName("../secret"), "تسلل مسار مرفوض");
        check(!AttachmentLogic.isSafeFileName("a/b.jpg"), "شرطة مائلة مرفوضة");
        check(!AttachmentLogic.isSafeFileName("a\\b.jpg"), "شرطة عكسية مرفوضة");
        check(!AttachmentLogic.isSafeFileName(""), "فارغ مرفوض");
        check(!AttachmentLogic.isSafeFileName(null), "null مرفوض");
        check("512 B".equals(AttachmentLogic.sizeLabel(512)), "حجم بايت");
        check("1.5 KB".equals(AttachmentLogic.sizeLabel(1536)), "حجم كيلوبايت");
        check("2 MB".equals(AttachmentLogic.sizeLabel(2L * 1024 * 1024)), "حجم ميغابايت");
        check("".equals(AttachmentLogic.sizeLabel(-1)), "حجم سالب فارغ");
        check("jpg".equals(AttachmentLogic.extensionOf("A.JPG")), "امتداد صغير الأحرف");
        check("".equals(AttachmentLogic.extensionOf(".hidden")), "ملف مخفي بلا امتداد");
        check("".equals(AttachmentLogic.extensionOf("a.")), "نقطة أخيرة بلا امتداد");
    }

    /** شكل المصدر: عارض/بلاطات/مزوّد/تراجع موصولة فعلاً. */
    private static void testSourceShape() throws Exception {
        Path base = Paths.get("app/src/io/github/asaso/mahami");
        String ui = read(base.resolve("AttachmentUi.java"));
        String viewer = read(base.resolve("AttachmentViewer.java"));
        String thumbs = read(base.resolve("AttachmentThumbs.java"));
        String provider = read(base.resolve("AttachmentProvider.java"));
        String main = read(base.resolve("MainActivity.java"));
        check(
                ui.contains("ACTION_VIEW") && ui.contains("FLAG_GRANT_READ_URI_PERMISSION"),
                "فتح نظامي بـURI آمن وإذن قراءة");
        check(ui.contains("لا يوجد تطبيق مناسب لفتح هذا الملف"), "رسالة لا تطبيق مناسب");
        check(ui.contains("cardStrip") && ui.contains("editorRow"), "شريط بطاقة وصف محرر");
        check(
                viewer.contains("ScaleGestureDetector") && viewer.contains("onDoubleTap"),
                "قرص ونقر مزدوج في العارض");
        check(viewer.contains("onApplyWindowInsets"), "حواف نظام في العارض");
        check(thumbs.contains("LruCache") && thumbs.contains("CACHE_BYTES"), "ذاكرة مصغرات محدودة");
        check(
                provider.contains("getCanonicalPath") && provider.contains("MODE_READ_ONLY"),
                "مزوّد قراءة فقط بلا تسلل");
        check(
                main.contains("cardAttachmentStrip")
                        && main.contains("duplicateIndex")
                        && main.contains("deleteAttachmentWithUndo"),
                "وصل البطاقات والتكرار والتراجع في MainActivity");
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
