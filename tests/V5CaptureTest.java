import io.github.asaso.mahami.CaptureLogic;
import io.github.asaso.mahami.LocationReminder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * اختبارات JVM لمنطق التقاط المشاركة وتذكير الموقع داخل التطبيق (5.0). التشغيل: javac -encoding
 * UTF-8 -d /tmp/v5test \ app/src/io/github/asaso/mahami/CaptureLogic.java \
 * app/src/io/github/asaso/mahami/LocationReminder.java tests/V5CaptureTest.java ثم: java -cp /tmp/v5test
 * V5CaptureTest
 */
public class V5CaptureTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    public static void main(String[] args) {
        // --- استخراج الروابط ---
        List<String> links =
                CaptureLogic.extractLinks(
                        "شوف هذا https://example.com/a?x=1، وبعده www.test.org/page.");
        check(links.size() == 2, "رابطان مستخرجان: " + links);
        check(
                "https://example.com/a?x=1".equals(links.get(0)),
                "ذيل الترقيم العربي محذوف من الرابط");
        check("www.test.org/page".equals(links.get(1)), "نقطة نهاية الجملة محذوفة");
        check(
                CaptureLogic.extractLinks("https://a.com https://a.com").size() == 1,
                "لا تكرار للرابط نفسه");
        check(CaptureLogic.extractLinks(null).isEmpty(), "null بلا روابط");
        check(CaptureLogic.extractLinks("نص بلا روابط").isEmpty(), "نص عادي بلا روابط");

        // --- العنوان المستخرج ---
        check(
                "اجتماع الغد"
                        .equals(
                                CaptureLogic.extractTitle(
                                        "اجتماع الغد", "تفاصيل https://x.com", false)),
                "الموضوع يسبق النص");
        check(
                "راجع التقرير المالي"
                        .equals(
                                CaptureLogic.extractTitle(
                                        "",
                                        "راجع التقرير المالي\nhttps://example.com/report",
                                        false)),
                "أول سطر عنواناً والرابط ليس منه");
        check(
                "اشترِ حليباً".equals(CaptureLogic.extractTitle(null, "• اشترِ حليباً", false)),
                "علامة القائمة محذوفة من العنوان");
        check(
                "ادفع الفاتورة".equals(CaptureLogic.extractTitle(null, "1. ادفع الفاتورة", false)),
                "ترقيم القائمة محذوف من العنوان");
        check(
                "رابط من example.com"
                        .equals(
                                CaptureLogic.extractTitle(
                                        "", "https://www.example.com/some/page", false)),
                "رابط فقط: عنوان من النطاق");
        check("مهمة من صورة مشاركة".equals(CaptureLogic.extractTitle("", "", true)), "صورة بلا نص");
        check("مهمة جديدة".equals(CaptureLogic.extractTitle("", "  ", false)), "فارغ تماماً");
        check(
                "عنوان حقيقي".equals(CaptureLogic.extractTitle("x", "عنوان حقيقي", false)),
                "موضوع من حرف واحد يُتجاهل");
        String longLine = "كلمة ".repeat(60).trim();
        String truncated = CaptureLogic.extractTitle("", longLine, false);
        check(
                truncated.length() <= CaptureLogic.MAX_TITLE_LENGTH && truncated.endsWith("…"),
                "عنوان طويل مقصوص بعلامة حذف");

        // --- الملاحظات ---
        String notes =
                CaptureLogic.buildNotes(
                        "راجع التقرير", "راجع التقرير\nhttps://example.com/r", null);
        check(notes.contains("https://example.com/r"), "الرابط محفوظ في الملاحظات");
        String linkOnly =
                CaptureLogic.buildNotes("رابط من example.com", "https://example.com/r", null);
        check("https://example.com/r".equals(linkOnly), "رابط فقط يذهب للملاحظات كما هو");
        String sameAsTitle = CaptureLogic.buildNotes("اشترِ حليباً", "اشترِ حليباً", null);
        check(sameAsTitle.isEmpty(), "لا تكرار العنوان في الملاحظات");
        String withAttachment =
                CaptureLogic.buildNotes(
                        "صورة", "", Arrays.asList("مرفق محفوظ: attachments/share-1.jpg"));
        check(
                "مرفق محفوظ: attachments/share-1.jpg".equals(withAttachment),
                "سطر المرفق في الملاحظات");
        check(
                CaptureLogic.buildNotes("t", null, Collections.<String>emptyList()).isEmpty(),
                "ملاحظات فارغة عند غياب كل شيء");

        // --- نص المساعد ---
        String prompt =
                CaptureLogic.assistantPrompt("عنوان", "اشترِ خبزاً https://example.com", false);
        check(
                prompt.contains("استخرج")
                        && prompt.contains("اشترِ خبزاً")
                        && prompt.contains("https://example.com"),
                "نص المساعد يحمل التعليمات والمحتوى");
        check(
                CaptureLogic.assistantPrompt("", "", true).contains("صورة"),
                "نص المساعد يذكر الصورة المرفقة");

        // --- امتدادات الصور ---
        check("jpg".equals(CaptureLogic.extensionForMime("image/jpeg")), "jpeg -> jpg");
        check(
                "png".equals(CaptureLogic.extensionForMime("image/png; charset=x")),
                "png مع معاملات");
        check("jpg".equals(CaptureLogic.extensionForMime(null)), "افتراضي jpg عند غياب النوع");
        check(
                "jpg".equals(CaptureLogic.extensionForMime("application/pdf")),
                "نوع غير صورة يعود للافتراضي الآمن");

        // --- تذكير الموقع داخل التطبيق (لا خلفية، لا صلاحيات) ---
        LocationReminder.SavedPlace home =
                new LocationReminder.SavedPlace("البيت", 15.3694, 44.1910, 200); // صنعاء تقريباً
        long now = 1_800_000_000_000L;
        check(
                LocationReminder.shouldRemindNow(home, 15.3695, 44.1911, 20, now, 0),
                "قرب المكان: ذكّر");
        check(
                !LocationReminder.shouldRemindNow(home, 15.5000, 44.3000, 20, now, 0),
                "بعيد عن المكان: لا تذكير");
        check(
                !LocationReminder.shouldRemindNow(home, 15.3695, 44.1911, 900, now, 0),
                "دقة موقع أسوأ من نصف القطر: لا تذكير");
        home.lastRemindedAt = now - 60_000;
        check(
                !LocationReminder.shouldRemindNow(home, 15.3695, 44.1911, 20, now, 0),
                "داخل فترة التهدئة: لا تكرار");
        home.lastRemindedAt = now - LocationReminder.DEFAULT_COOLDOWN_MS - 1;
        check(
                LocationReminder.shouldRemindNow(home, 15.3695, 44.1911, 20, now, 0),
                "بعد فترة التهدئة: ذكّر مجدداً");
        check(!LocationReminder.shouldRemindNow(home, 0, 0, 20, now, 0), "موقع (0,0) غير صالح");
        check(!LocationReminder.shouldRemindNow(null, 15.3695, 44.1911, 20, now, 0), "مكان غائب");
        double d = LocationReminder.distanceMeters(15.3694, 44.1910, 15.3695, 44.1911);
        check(d > 0 && d < 50, "مسافة هافرسين معقولة: " + d);
        check(LocationReminder.distanceMeters(91, 0, 0, 0) == -1, "إحداثي خارج النطاق مرفوض");
        LocationReminder.SavedPlace huge =
                new LocationReminder.SavedPlace("مدينة", 15.3694, 44.1910, 1_000_000);
        check(
                huge.effectiveRadiusMeters() == LocationReminder.MAX_RADIUS_METERS,
                "نصف القطر مقيّد بسقف");
        check(
                LocationReminder.reminderTextAr(home).contains("البيت"),
                "نص التذكير يذكر اسم المكان");

        System.out.println("\nكل الاختبارات نجحت: " + passed);
    }
}
