import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.MainTaskFormat;
import io.github.asaso.mahami.MarkdownLite;
import io.github.asaso.mahami.RelativeTime;
import io.github.asaso.mahami.SyncLogic;

import java.util.Calendar;
import java.util.List;

/**
 * اختبارات JVM لمحلل MarkdownLite (تنسيق فقاعات المحادثة) ولصياغة الزمن الموحدة RelativeTime بست
 * لغات: عربي/RTL، روابط آمنة وعارية، علامات ناقصة/متداخلة، قوائم وعناوين وكود وجداول، و«حُذفت
 * اليوم/أمس/قبل N» بدل «قبل 0 يوم». التحليل نقي؛ render/Spannable لا يُستدعى هنا (يحتاج أندرويد).
 */
public class MarkdownTimeTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void eq(String expected, String actual, String name) {
        check(
                expected.equals(actual),
                name + " | متوقع: [" + expected + "] فعلي: [" + actual + "]");
    }

    private static String spanText(MarkdownLite.Result r, MarkdownLite.Kind kind) {
        List<MarkdownLite.Span> spans = r.ofKind(kind);
        if (spans.isEmpty()) return null;
        MarkdownLite.Span s = spans.get(0);
        return r.text.substring(s.start, s.end);
    }

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar cal = Calendar.getInstance();
        cal.set(y, mo - 1, d, h, mi, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static void main(String[] args) {
        markdownBasics();
        markdownListsAndBlocks();
        markdownLinks();
        markdownSafety();
        relativeTime();
        System.out.println("MarkdownTimeTest: " + passed + " اختباراً ناجحاً");
    }

    private static void markdownBasics() {
        MarkdownLite.Result r = MarkdownLite.parse("**مهامي** اليوم");
        eq("مهامي اليوم", r.text, "عريض عربي نص نظيف");
        eq("مهامي", spanText(r, MarkdownLite.Kind.BOLD), "مدى العريض");

        r = MarkdownLite.parse("نص *مائل* و~~مشطوب~~ و***كلاهما***");
        eq("نص مائل ومشطوب وكلاهما", r.text, "مائل/مشطوب/كلاهما نص");
        eq("مائل", spanText(r, MarkdownLite.Kind.ITALIC), "مدى المائل");
        eq("مشطوب", spanText(r, MarkdownLite.Kind.STRIKE), "مدى المشطوب");
        check(
                r.ofKind(MarkdownLite.Kind.BOLD).size() == 1
                        && r.ofKind(MarkdownLite.Kind.ITALIC).size() == 2,
                "*** عريض ومائل معاً");

        r = MarkdownLite.parse("**عريض و*مائل* داخله**");
        eq("عريض ومائل داخله", r.text, "تداخل عريض/مائل نص");
        eq("عريض ومائل داخله", spanText(r, MarkdownLite.Kind.BOLD), "العريض الخارجي كامل");
        eq("مائل", spanText(r, MarkdownLite.Kind.ITALIC), "المائل الداخلي");

        r = MarkdownLite.parse("*مائل و**عريض** داخله*");
        eq("مائل وعريض داخله", r.text, "تداخل مائل/عريض نص");
        eq("مائل وعريض داخله", spanText(r, MarkdownLite.Kind.ITALIC), "المائل الخارجي كامل");
        eq("عريض", spanText(r, MarkdownLite.Kind.BOLD), "العريض الداخلي");

        r = MarkdownLite.parse("الحقل `due_date` مهم");
        eq("الحقل due_date مهم", r.text, "كود داخل السطر نص");
        eq("due_date", spanText(r, MarkdownLite.Kind.CODE), "مدى الكود");

        r = MarkdownLite.parse("`**ليس عريضاً**`");
        eq("**ليس عريضاً**", r.text, "داخل الكود حرفي");
        check(r.ofKind(MarkdownLite.Kind.BOLD).isEmpty(), "لا عريض داخل الكود");

        // علامات ناقصة/غير مغلقة تبقى حرفية ولا تبتلع النص
        r = MarkdownLite.parse("**نص بلا إغلاق");
        eq("**نص بلا إغلاق", r.text, "عريض غير مغلق حرفي");
        check(r.spans.isEmpty(), "لا واصفات لغير المغلق");
        r = MarkdownLite.parse("نص *واحدة و**أخرى");
        eq("نص *واحدة و**أخرى", r.text, "علامات ناقصة حرفية");
        r = MarkdownLite.parse("**نص *مائل* بلا إغلاق عريض");
        eq("**نص مائل بلا إغلاق عريض", r.text, "الناقص حرفي والداخلي السليم يتنسق");
        eq("مائل", spanText(r, MarkdownLite.Kind.ITALIC), "مائل سليم بعد عريض ناقص");

        // ما ليس تنسيقاً: حساب ومعرّفات ونجمة مفصولة بفراغ
        eq("2*3*4", MarkdownLite.parse("2*3*4").text, "ضرب حسابي حرفي");
        check(MarkdownLite.parse("2*3*4").spans.isEmpty(), "لا مائل في الحساب");
        eq("a_b_c", MarkdownLite.parse("a_b_c").text, "شرطة سفلية لا تنسق");
        eq("سعر * 5", MarkdownLite.parse("سعر * 5").text, "نجمة مفصولة حرفية");
        eq("#وسم", MarkdownLite.parse("#وسم").text, "وسم ليس عنواناً");
        check(
                MarkdownLite.parse("#وسم").ofKind(MarkdownLite.Kind.HEADING).isEmpty(),
                "لا عنوان بلا مسافة");

        // هروب صريح
        r = MarkdownLite.parse("\\**ليس عريضاً**");
        eq("**ليس عريضاً**", r.text, "هروب النجمة حرفي");
        check(r.spans.isEmpty(), "لا تنسيق بعد الهروب");

        // فقرات وأسطر فارغة محفوظة، والطرفية تُقصّ
        eq("أ\n\nب", MarkdownLite.parse("\nأ\n\nب\n").text, "فقرات محفوظة وطرف مقصوص");
        eq("", MarkdownLite.parse(null).text, "null فارغ");
        eq("", MarkdownLite.parse("").text, "فارغ فارغ");
        eq("سطر\nسطر", MarkdownLite.parse("سطر\r\nسطر").text, "CRLF يطبع");
    }

    private static void markdownListsAndBlocks() {
        MarkdownLite.Result r =
                MarkdownLite.parse("# عنوان رئيسي\n### فرعي ###\n## **عريض**\n# C#");
        eq("عنوان رئيسي\nفرعي\nعريض\nC#", r.text, "عناوين نص نظيف");
        List<MarkdownLite.Span> heads = r.ofKind(MarkdownLite.Kind.HEADING);
        check(
                heads.size() == 4
                        && heads.get(0).level == 1
                        && heads.get(1).level == 3
                        && heads.get(2).level == 2,
                "مستويات العناوين");
        eq("عريض", spanText(r, MarkdownLite.Kind.BOLD), "عريض داخل عنوان");

        r = MarkdownLite.parse("- أول\n- **ثانٍ**\n  - متداخلة\n* نجمة\n+ زائد");
        eq("• أول\n• ثانٍ\n• متداخلة\n• نجمة\n• زائد", r.text, "قائمة نقطية نص");
        List<MarkdownLite.Span> items = r.ofKind(MarkdownLite.Kind.LIST);
        check(
                items.size() == 5 && items.get(2).level == 1 && items.get(0).level == 0,
                "عمق القائمة المتداخلة");
        eq("ثانٍ", spanText(r, MarkdownLite.Kind.BOLD), "عريض داخل عنصر قائمة");

        r = MarkdownLite.parse("- [ ] مهمة\n- [x] منجزة");
        eq("☐ مهمة\n☑ منجزة", r.text, "خانات مهام");

        r = MarkdownLite.parse("1. أول\n2) ثانٍ\n٣. ثالث\n2026. سنة لا قائمة");
        eq("1. أول\n2. ثانٍ\n٣. ثالث\n2026. سنة لا قائمة", r.text, "قائمة مرقمة عربية/غربية");
        check(r.ofKind(MarkdownLite.Kind.LIST).size() == 3, "سنة بأربعة أرقام ليست قائمة");

        r = MarkdownLite.parse("> اقتباس **مهم**");
        eq("اقتباس مهم", r.text, "اقتباس نص");
        check(r.ofKind(MarkdownLite.Kind.QUOTE).size() == 1, "واصف اقتباس");

        r = MarkdownLite.parse("قبل\n---\nبعد");
        check(r.text.startsWith("قبل\n─") && r.text.endsWith("\nبعد"), "فاصل أفقي");
        check(r.ofKind(MarkdownLite.Kind.RULE).size() == 1, "واصف فاصل");

        r = MarkdownLite.parse("```java\nint x = **2**;\n```\nبعد");
        eq("int x = **2**;\nبعد", r.text, "كتلة كود حرفية");
        check(
                r.ofKind(MarkdownLite.Kind.CODE_BLOCK).size() == 1
                        && r.ofKind(MarkdownLite.Kind.BOLD).isEmpty(),
                "لا تنسيق داخل كتلة الكود");

        r = MarkdownLite.parse("```\nكود بلا إغلاق **نص**");
        eq("كود بلا إغلاق **نص**", r.text, "كتلة غير مغلقة حرفية للنهاية");

        r = MarkdownLite.parse("| الاسم | القيمة |\n|---|---|\n| أ | **1** |");
        check(
                r.text.startsWith("الاسم • القيمة\n─") && r.text.endsWith("\nأ • 1"),
                "جدول مسطح: " + r.text);
        eq("1", spanText(r, MarkdownLite.Kind.BOLD), "عريض داخل جدول");
    }

    private static void markdownLinks() {
        MarkdownLite.Result r = MarkdownLite.parse("زر [الموقع](https://example.com/path) الآن");
        eq("زر الموقع الآن", r.text, "رابط مسمى نص");
        List<MarkdownLite.Span> links = r.ofKind(MarkdownLite.Kind.LINK);
        check(
                links.size() == 1
                        && "https://example.com/path".equals(links.get(0).url)
                        && "الموقع".equals(spanText(r, MarkdownLite.Kind.LINK)),
                "رابط مسمى وجهة ومدى");
        check(r.hasLinks(), "hasLinks");

        r = MarkdownLite.parse("[**مهامي**](https://example.com)");
        eq("مهامي", r.text, "رابط عريض نص");
        eq("مهامي", spanText(r, MarkdownLite.Kind.BOLD), "عريض داخل رابط");
        eq("مهامي", spanText(r, MarkdownLite.Kind.LINK), "رابط حول عريض");

        r = MarkdownLite.parse("[نص](https://e.com \"عنوان\")");
        check(
                "https://e.com".equals(r.ofKind(MarkdownLite.Kind.LINK).get(0).url),
                "رابط بعنوان جانبي");

        r = MarkdownLite.parse("[نص [داخلي]](https://e.com)");
        eq("نص [داخلي]", r.text, "أقواس متداخلة في نص الرابط");
        check(r.hasLinks(), "رابط بأقواس متداخلة يعمل");

        r = MarkdownLite.parse("![شعار](https://example.com/logo.png)");
        eq("شعار", r.text, "صورة تصير رابطاً بنص البديل");
        check(r.hasLinks(), "رابط الصورة");

        // مخططات غير آمنة: نص فقط بلا رابط قابل للضغط
        r = MarkdownLite.parse("[اضغط](javascript:alert(1))");
        eq("اضغط", r.text, "javascript نص فقط");
        check(!r.hasLinks(), "لا رابط javascript");
        r = MarkdownLite.parse("[ملف](file:///etc/passwd) و[بيانات](data:text/html,x)");
        check(!r.hasLinks(), "لا رابط file/data");
        check(!MarkdownLite.isSafeUrl("JaVaScRiPt:alert(1)"), "isSafeUrl يرفض المخططات");
        check(
                MarkdownLite.isSafeUrl("mailto:a@b.com")
                        && MarkdownLite.isSafeUrl("tel:+967700000000"),
                "mailto/tel آمنة");

        // روابط عارية داخل عربية: الترقيم العربي لا يدخل الرابط
        r = MarkdownLite.parse("زر https://example.com/page?a=1، ثم عد");
        eq("زر https://example.com/page?a=1، ثم عد", r.text, "رابط عارٍ نص كامل");
        eq(
                "https://example.com/page?a=1",
                spanText(r, MarkdownLite.Kind.LINK),
                "الفاصلة العربية خارج الرابط");
        r = MarkdownLite.parse("(https://example.com) وhttps://e.com.");
        links = r.ofKind(MarkdownLite.Kind.LINK);
        check(
                links.size() == 2
                        && "https://example.com"
                                .equals(r.text.substring(links.get(0).start, links.get(0).end))
                        && "https://e.com"
                                .equals(r.text.substring(links.get(1).start, links.get(1).end)),
                "قوس ونقطة ختامية خارج الرابط العاري");
        r = MarkdownLite.parse("**https://example.com**");
        eq("https://example.com", r.text, "رابط عارٍ داخل عريض نص");
        check(
                r.hasLinks() && r.ofKind(MarkdownLite.Kind.BOLD).size() == 1,
                "رابط عارٍ داخل عريض يتنسقان");

        r = MarkdownLite.parse("الموقع www.example.com/x اليوم");
        links = r.ofKind(MarkdownLite.Kind.LINK);
        check(
                links.size() == 1 && "https://www.example.com/x".equals(links.get(0).url),
                "www تصير https");
        check(!MarkdownLite.parse("www.example").hasLinks(), "www بلا نطاق كامل ليست رابطاً");

        r = MarkdownLite.parse("راسلني a.b@example.com اليوم");
        links = r.ofKind(MarkdownLite.Kind.LINK);
        check(
                links.size() == 1 && "mailto:a.b@example.com".equals(links.get(0).url),
                "بريد عارٍ mailto");
    }

    private static void markdownSafety() {
        // نص طويل جداً: لا تعليق ولا استثناء، والفائض حرفي
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 20000; i++) big.append("**كلمة** ");
        MarkdownLite.Result r = MarkdownLite.parse(big.toString());
        check(r.text.length() > 100000, "نص طويل يحلل");
        check(r.spans.size() <= MarkdownLite.MAX_SPANS + 1, "عدد الواصفات محدود");

        StringBuilder pathological = new StringBuilder();
        for (int i = 0; i < 5000; i++) pathological.append("[نص](x ");
        r = MarkdownLite.parse(pathological.toString());
        check(r.text.length() > 0, "أقواس ناقصة كثيرة لا تعلق");

        StringBuilder stars = new StringBuilder();
        for (int i = 0; i < 5000; i++) stars.append("*أ ");
        r = MarkdownLite.parse(stars.toString());
        check(r.text.length() > 0, "نجوم ناقصة كثيرة لا تعلق");

        // HTML خام يبقى نصاً حرفياً (لا تفسير وسوم)
        r = MarkdownLite.parse("<b>ليس عريضاً</b> <script>x</script>");
        eq("<b>ليس عريضاً</b> <script>x</script>", r.text, "HTML حرفي لا يفسر");
        check(r.spans.isEmpty(), "لا واصفات من HTML");
    }

    private static void relativeTime() {
        long now = at(2026, 12, 18, 17, 0);

        // فارق تقويمي لا 24 ساعة
        check(
                RelativeTime.calendarDayDiff(at(2026, 12, 17, 23, 59), at(2026, 12, 18, 0, 1)) == 1,
                "دقيقتان عبر منتصف الليل = أمس");
        check(
                RelativeTime.calendarDayDiff(at(2026, 12, 31, 12, 0), at(2027, 1, 1, 12, 0)) == 1,
                "عبر السنة");
        check(
                RelativeTime.calendarDayDiff(at(2024, 2, 28, 12, 0), at(2024, 3, 1, 12, 0)) == 2,
                "سنة كبيسة");

        // سلة المهملات بالعربية: لا «قبل 0 يوم» أبداً
        eq(
                "حُذفت اليوم",
                RelativeTime.deletedLabel(at(2026, 12, 18, 9, 0), now, "ar"),
                "حذفت اليوم");
        eq(
                "حُذفت اليوم",
                RelativeTime.deletedLabel(at(2026, 12, 18, 23, 59), now, "ar"),
                "طابع مستقبلي اليوم نفسه");
        eq("حُذفت أمس", RelativeTime.deletedLabel(at(2026, 12, 17, 23, 59), now, "ar"), "حذفت أمس");
        eq(
                "حُذفت قبل يومين",
                RelativeTime.deletedLabel(at(2026, 12, 16, 9, 0), now, "ar"),
                "حذفت قبل يومين");
        eq(
                "حُذفت قبل 3 أيام",
                RelativeTime.deletedLabel(at(2026, 12, 15, 9, 0), now, "ar"),
                "حذفت قبل 3 أيام");
        eq(
                "حُذفت قبل 10 أيام",
                RelativeTime.deletedLabel(at(2026, 12, 8, 9, 0), now, "ar"),
                "حذفت قبل 10 أيام");
        eq(
                "حُذفت قبل 11 يوماً",
                RelativeTime.deletedLabel(at(2026, 12, 7, 9, 0), now, "ar"),
                "حذفت قبل 11 يوماً");
        eq(
                "حُذفت قبل 30 يوماً",
                RelativeTime.deletedLabel(at(2026, 11, 18, 9, 0), now, "ar"),
                "حذفت قبل 30 يوماً");
        eq(
                "حُذفت قبل 100 يوم",
                RelativeTime.deletedLabel(at(2026, 9, 9, 9, 0), now, "ar"),
                "حذفت قبل 100 يوم");
        eq("وقت الحذف غير معروف", RelativeTime.deletedLabel(0, now, "ar"), "حذف مجهول الوقت");

        // سلة المهملات ببقية اللغات
        eq(
                "Deleted today",
                RelativeTime.deletedLabel(at(2026, 12, 18, 9, 0), now, "en"),
                "deleted today en");
        eq(
                "Deleted yesterday",
                RelativeTime.deletedLabel(at(2026, 12, 17, 9, 0), now, "en"),
                "deleted yesterday en");
        eq(
                "Deleted 5 days ago",
                RelativeTime.deletedLabel(at(2026, 12, 13, 9, 0), now, "en"),
                "deleted 5d en");
        eq(
                "Supprimé aujourd'hui",
                RelativeTime.deletedLabel(at(2026, 12, 18, 9, 0), now, "fr"),
                "deleted today fr");
        eq(
                "Supprimé il y a 5 jours",
                RelativeTime.deletedLabel(at(2026, 12, 13, 9, 0), now, "fr"),
                "deleted 5d fr");
        eq(
                "Eliminado ayer",
                RelativeTime.deletedLabel(at(2026, 12, 17, 9, 0), now, "es"),
                "deleted yesterday es");
        eq(
                "5 gün önce silindi",
                RelativeTime.deletedLabel(at(2026, 12, 13, 9, 0), now, "tr"),
                "deleted 5d tr");
        eq(
                "آج حذف ہوا",
                RelativeTime.deletedLabel(at(2026, 12, 18, 9, 0), now, "ur"),
                "deleted today ur");
        eq("Deletion time unknown", RelativeTime.deletedLabel(0, now, "en"), "unknown en");

        // تسمية يوم عامة ماضٍ/مستقبل
        eq("اليوم", RelativeTime.dayLabel(now, now, "ar"), "اليوم");
        eq("أمس", RelativeTime.dayLabel(at(2026, 12, 17, 9, 0), now, "ar"), "أمس");
        eq("قبل 5 أيام", RelativeTime.dayLabel(at(2026, 12, 13, 9, 0), now, "ar"), "قبل 5 أيام");
        eq("غداً", RelativeTime.dayLabel(at(2026, 12, 19, 9, 0), now, "ar"), "غداً");
        eq("بعد يومين", RelativeTime.dayLabel(at(2026, 12, 20, 9, 0), now, "ar"), "بعد يومين");
        eq("بعد 5 أيام", RelativeTime.dayLabel(at(2026, 12, 23, 9, 0), now, "ar"), "بعد 5 أيام");
        eq("Yesterday", RelativeTime.dayLabel(at(2026, 12, 17, 9, 0), now, "en"), "yesterday en");
        eq("Hier", RelativeTime.dayLabel(at(2026, 12, 17, 9, 0), now, "fr"), "yesterday fr");
        eq("", RelativeTime.dayLabel(0, now, "ar"), "يوم مجهول فارغ");

        // زمن منقضٍ عربي بصيغ جمع
        eq("قبل لحظات", RelativeTime.relative(now - 5000, now, "ar"), "لحظات");
        eq("قبل دقيقة", RelativeTime.relative(now - 60000, now, "ar"), "دقيقة");
        eq("قبل دقيقتين", RelativeTime.relative(now - 120000, now, "ar"), "دقيقتين");
        eq("قبل 5 دقائق", RelativeTime.relative(now - 300000, now, "ar"), "5 دقائق");
        eq("قبل 15 دقيقة", RelativeTime.relative(now - 900000, now, "ar"), "15 دقيقة");
        eq("قبل ساعة", RelativeTime.relative(now - 3600000, now, "ar"), "ساعة");
        eq("قبل ساعتين", RelativeTime.relative(now - 7200000, now, "ar"), "ساعتين");
        eq("قبل 5 ساعات", RelativeTime.relative(now - 5 * 3600000L, now, "ar"), "5 ساعات");
        eq("قبل يوم", RelativeTime.relative(now - 86400000L, now, "ar"), "يوم");
        eq("قبل يومين", RelativeTime.relative(now - 2 * 86400000L, now, "ar"), "يومين");
        eq("قبل 3 أيام", RelativeTime.relative(now - 3 * 86400000L, now, "ar"), "3 أيام");
        eq("قبل 15 يوماً", RelativeTime.relative(now - 15 * 86400000L, now, "ar"), "15 يوماً");

        // إنجليزية مختصرة كما كانت + بقية اللغات
        eq("just now", RelativeTime.relative(now - 5000, now, "en"), "just now");
        eq("5 min ago", RelativeTime.relative(now - 300000, now, "en"), "5 min ago");
        eq("2 h ago", RelativeTime.relative(now - 7200000, now, "en"), "2 h ago");
        eq("3 d ago", RelativeTime.relative(now - 3 * 86400000L, now, "en"), "3 d ago");
        eq("Il y a 5 minutes", RelativeTime.relative(now - 300000, now, "fr"), "5 minutes fr");
        eq("Il y a 3 jours", RelativeTime.relative(now - 3 * 86400000L, now, "fr"), "3 jours fr");
        eq("Hace 5 minutos", RelativeTime.relative(now - 300000, now, "es"), "5 minutos es");
        eq("5 dakika önce", RelativeTime.relative(now - 300000, now, "tr"), "5 dakika tr");
        eq("5 منٹ پہلے", RelativeTime.relative(now - 300000, now, "ur"), "5 minutes ur");

        // توافق المسارات القائمة
        eq(
                "قبل ساعتين",
                MainTaskFormat.relativeTime(now - 7200000, now, false),
                "MainTaskFormat عربي");
        eq(
                "3 d ago",
                MainTaskFormat.relativeTime(now - 3 * 86400000L, now, true),
                "MainTaskFormat إنجليزي");
        eq(
                "Il y a 5 minutes",
                MainTaskFormat.relativeTime(now - 300000, now, "fr"),
                "MainTaskFormat فرنسي");
        check(
                SyncLogic.formatRelativeAr(now, now - 3 * 86400000L).contains("قبل 3 أيام"),
                "SyncLogic جمع أيام");
        check(
                SyncLogic.formatRelativeAr(now, now - 15 * 86400000L).contains("قبل 15 يوماً"),
                "SyncLogic 15 يوماً");

        // مفاتيح القوالب الجديدة مترجمة في كل اللغات
        String[] templateKeys = {
            "أمس",
            "حُذفت اليوم",
            "حُذفت قبل %d أيام",
            "قبل %d دقائق",
            "بعد %d أيام",
            "منها %d أقدم من %d يوماً",
            "مزامنة"
        };
        for (String key : templateKeys) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                check(
                        I18n.hasTranslation(I18n.LANGUAGES[i], key),
                        "ترجمة " + I18n.LANGUAGES[i] + ": " + key);
            }
        }
    }
}
