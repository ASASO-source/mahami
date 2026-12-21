import io.github.asaso.mahami.CardStyleLogic;
import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.Task;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * اختبارات JVM لتشكيل بطاقات المهام والشريط العلوي (0.6.28، مسار 2): سطر ملخص واحد للمرفقات
 * والخطوات والتصنيف والمشروع (ترتيب، عزل اتجاه RTL/LTR، اقتطاع أسماء الملفات، ملاءمة عرض/خط كبير
 * بحذف وضغط تدريجيين، وصف قارئ شاشة كامل)، حدود رفيعة بالبكسل وألوان أنعم، مسافات أخف من الحالية
 * وفاصل بطاقات، شارة عدّاد ناعمة، وقياسات ترويسة أخف مع بقاء لمس 48dp. الشكل الفعلي واللمس على
 * الجهاز فقط بعد وصل MainActivity.
 */
public class V0628CardStyleTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static Task task() {
        Task t = new Task();
        t.title = "مهمة";
        t.category = "";
        t.project = "";
        t.attachmentNames = "";
        return t;
    }

    private static void addSteps(Task t, int total, int done) {
        for (int i = 0; i < total; i++) {
            t.subtasks.add(new Task.Subtask("s" + i, "خطوة " + i, i < done));
        }
    }

    public static void main(String[] args) throws Exception {
        testSummarySegments();
        testSummaryBidiAndLanguages();
        testFitSummary();
        testTruncation();
        testStrokeAndColors();
        testSpacingLighter();
        testBadgeAndHeader();
        testSourceShape();
        System.out.println("V0628CardStyleTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testSummarySegments() {
        // فارغة: لا سطر ملخص
        check(
                CardStyleLogic.summarySegments(task(), "ar", true).isEmpty(),
                "مهمة بلا بيانات = لا ملخص");
        check(CardStyleLogic.summaryText(null).isEmpty(), "نص ملخص فارغ بأمان");
        check(CardStyleLogic.summarySegments(null, "ar", true).isEmpty(), "مهمة null بأمان");

        Task t = task();
        t.category = "شغل";
        t.project = "إطلاق التطبيق";
        t.attachmentNames = "عقد.pdf, صورة.png، ملاحظات.txt";
        addSteps(t, 5, 2);
        List<CardStyleLogic.Segment> segs = CardStyleLogic.summarySegments(t, "ar", true);
        check(segs.size() == 4, "أربعة مقاطع كاملة");
        check(
                segs.get(0).kind == CardStyleLogic.SEG_CATEGORY
                        && segs.get(1).kind == CardStyleLogic.SEG_STEPS
                        && segs.get(2).kind == CardStyleLogic.SEG_ATTACHMENTS
                        && segs.get(3).kind == CardStyleLogic.SEG_PROJECT,
                "ترتيب ثابت: تصنيف، خطوات، مرفقات، مشروع");
        String text = CardStyleLogic.summaryText(segs);
        check(text.contains("2/5") && text.contains("خطوات"), "كسر خطوات مع كلمته");
        check(text.contains("3") && text.contains("مرفقات"), "عدّاد مرفقات لا أسماء مكدّسة");
        check(!text.contains("عقد.pdf"), "أسماء المرفقات لا تكدّس السطر");
        check(
                segs.get(3).droppable
                        && !segs.get(0).droppable
                        && !segs.get(1).droppable
                        && !segs.get(2).droppable,
                "المشروع وحده قابل للحذف عند الضيق");

        // بلا تصنيف: لبقاء التصنيف في سطر البيانات دون تكرار
        List<CardStyleLogic.Segment> noCat = CardStyleLogic.summarySegments(t, "ar", false);
        check(
                noCat.size() == 3 && noCat.get(0).kind == CardStyleLogic.SEG_STEPS,
                "includeCategory=false يحذف التصنيف فقط");

        // مرفق واحد: اسمه أنفع من عدّاد ١
        Task one = task();
        one.attachmentNames = "تقرير-نهائي.pdf";
        String oneText =
                CardStyleLogic.summaryText(CardStyleLogic.summarySegments(one, "ar", true));
        check(oneText.contains("تقرير-نهائي.pdf"), "مرفق واحد يعرض اسمه");

        // خطوات مكتملة
        Task done = task();
        addSteps(done, 3, 3);
        check(CardStyleLogic.stepsComplete(done), "خطوات مكتملة تُكتشف");
        check(!CardStyleLogic.stepsComplete(t), "خطوات ناقصة ليست مكتملة");
        check(
                CardStyleLogic.showProgressTrack(true, t)
                        && !CardStyleLogic.showProgressTrack(false, t)
                        && !CardStyleLogic.showProgressTrack(true, task()),
                "مسار التقدّم تفصيلي فقط ومع خطوات");

        // وصف قارئ الشاشة: كامل بلا عزل ولا اقتطاع
        String desc = CardStyleLogic.summaryDescription(segs);
        check(
                desc.contains("عقد.pdf")
                        && desc.contains("صورة.png")
                        && desc.contains("إطلاق التطبيق")
                        && desc.contains("2/5"),
                "وصف كامل بالأسماء والمشروع");
        check(
                desc.indexOf(DisplayLogic.FSI) < 0
                        && desc.indexOf(DisplayLogic.LRI) < 0
                        && desc.indexOf(DisplayLogic.PDI) < 0,
                "وصف بلا علامات عزل");
    }

    private static void testSummaryBidiAndLanguages() {
        Task t = task();
        t.category = "شغل";
        t.project = "Website Redesign 2026";
        t.attachmentNames = "invoice-2026.pdf";
        addSteps(t, 4, 1);
        String ar = CardStyleLogic.summaryText(CardStyleLogic.summarySegments(t, "ar", true));
        check(ar.indexOf(DisplayLogic.FSI) >= 0, "نص مستخدم معزول FSI في عربي");
        check(
                ar.contains(DisplayLogic.LRI + "1/4" + DisplayLogic.PDI),
                "كسر الخطوات معزول LTR فلا ينقلب");
        String en = CardStyleLogic.summaryText(CardStyleLogic.summarySegments(t, "en", true));
        check(en.contains("steps") && en.contains("Work"), "ترجمة إنجليزية للخطوات والتصنيف");
        check(!en.contains("خطوات"), "لا عربي متبقٍّ في إنجليزي");
        // فاصل موحّد مع سطر البيانات الحالي
        check(ar.contains(CardStyleLogic.SEPARATOR), "فاصل • نفسه في سطر البيانات");
    }

    private static void testFitSummary() {
        Task t = task();
        t.category = "دراسة";
        t.project = "مشروع طويل الاسم جداً للتجربة";
        t.attachmentNames = "a.pdf, b.pdf, c.pdf";
        addSteps(t, 10, 7);
        List<CardStyleLogic.Segment> segs = CardStyleLogic.summarySegments(t, "ar", true);

        // عرض واسع وخط عادي: الكل يبقى
        List<CardStyleLogic.Segment> wide = CardStyleLogic.fitSummary(segs, 600, 1.0f);
        check(wide.size() == 4, "عرض واسع يبقي المقاطع كلها");

        // عرض ضيق: المشروع يُحذف أولاً، والباقي لا يختفي
        List<CardStyleLogic.Segment> narrow = CardStyleLogic.fitSummary(segs, 150, 1.0f);
        boolean hasProject = false;
        boolean hasSteps = false;
        for (CardStyleLogic.Segment s : narrow) {
            if (s.kind == CardStyleLogic.SEG_PROJECT) {
                hasProject = true;
            }
            if (s.kind == CardStyleLogic.SEG_STEPS) hasSteps = true;
        }
        check(!hasProject && hasSteps, "ضيق العرض يحذف المشروع ويبقي الخطوات");
        check(segs.size() == 4, "الملاءمة لا تعدّل القائمة الأصلية");

        // خط كبير جداً: ضغط المرفقات لعدّاد وكلمة الخطوات تسقط
        List<CardStyleLogic.Segment> bigFont = CardStyleLogic.fitSummary(segs, 170, 1.6f);
        String bigText = CardStyleLogic.summaryText(bigFont);
        check(bigText.contains("7/10"), "كسر الخطوات ينجو عند خط كبير");
        check(!bigText.contains("مرفقات"), "المرفقات تُضغط لعدّاد عند خط كبير");

        // أسطر: واحد عادة، اثنان عند خط كبير/ضيق
        check(CardStyleLogic.summaryMaxLines(300, 1.0f) == 1, "سطر واحد عند خط عادي");
        check(CardStyleLogic.summaryMaxLines(300, 1.3f) == 2, "سطران عند خط كبير");
        check(CardStyleLogic.summaryMaxLines(150, 1.0f) == 2, "سطران عند عرض ضيق");

        // عرض متاح: قائمة أوسع من شبكة، وحدود دنيا آمنة
        check(
                CardStyleLogic.summaryAvailableWidthDp(400, false)
                        > CardStyleLogic.summaryAvailableWidthDp(400, true),
                "بطاقة قائمة أوسع من بطاقة شبكة");
        check(
                CardStyleLogic.summaryAvailableWidthDp(200, false) >= 120,
                "حد أدنى آمن لعرض القائمة");
        check(
                CardStyleLogic.estimateTextWidthDp("", 1.0f) == 0
                        && CardStyleLogic.estimateTextWidthDp("نص أطول بكثير من غيره", 1.0f)
                                > CardStyleLogic.estimateTextWidthDp("نص", 1.0f),
                "تقدير عرض متناسب مع الطول");
        check(
                CardStyleLogic.estimateTextWidthDp("نص", 1.6f)
                        > CardStyleLogic.estimateTextWidthDp("نص", 1.0f),
                "تقدير العرض يكبر مع الخط");
    }

    private static void testTruncation() {
        check("قصير".equals(CardStyleLogic.truncateText("قصير", 10)), "نص قصير لا يُمسّ");
        String longText = CardStyleLogic.truncateText("اسم مشروع طويل جداً يتجاوز الحد", 10);
        check(
                longText.endsWith("…") && longText.codePointCount(0, longText.length()) <= 10,
                "اقتطاع نص بحدّ و…");
        String file = CardStyleLogic.truncateFileName("تقرير-المبيعات-السنوي-الكامل.pdf", 18);
        check(
                file.endsWith(".pdf")
                        && file.contains("…")
                        && file.codePointCount(0, file.length()) <= 18,
                "اقتطاع ملف يحفظ الامتداد");
        check("a.pdf".equals(CardStyleLogic.truncateFileName("a.pdf", 18)), "ملف قصير لا يُمسّ");
        check(
                CardStyleLogic.truncateText(null, 5).isEmpty()
                        && CardStyleLogic.truncateFileName(null, 5).isEmpty(),
                "null بأمان في الاقتطاع");
        // إيموجي لا ينكسر زوجاً بديلاً
        String emoji = CardStyleLogic.truncateText("🎯🎯🎯🎯🎯🎯🎯🎯", 4);
        check(
                emoji.codePointCount(0, emoji.length()) <= 4
                        && !Character.isHighSurrogate(emoji.charAt(emoji.length() - 2)),
                "اقتطاع لا يكسر إيموجي");
    }

    private static void testStrokeAndColors() {
        // hairline: بكسل واحد أدنى، وأرفع من 1dp الحالية
        check(CardStyleLogic.strokePx(1.0f, false) == 1, "حدّ رفيع عند كثافة 1 = بكسل");
        check(CardStyleLogic.strokePx(2.625f, false) == 2, "حدّ رفيع عند 2.625 = بكسلان (كان 3)");
        check(CardStyleLogic.strokePx(3.5f, false) == 3, "حدّ رفيع عند 3.5 = 3 (كان 4)");
        check(CardStyleLogic.strokePx(2.625f, true) == 4, "حدّ محددة أوضح (كان 5 عند 2dp)");
        check(
                CardStyleLogic.strokePx(0f, false) >= 1 && CardStyleLogic.strokePx(-1f, true) >= 1,
                "كثافة شاذة لا تخفي الحدّ");
        check(
                CardStyleLogic.strokePx(2.625f, true) > CardStyleLogic.strokePx(2.625f, false),
                "المحددة أسمك من العادية دائماً");

        int border = 0xFF888888;
        int surface = 0xFFFFFFFF;
        int soft = CardStyleLogic.softBorderColor(border, surface, false);
        int softDark = CardStyleLogic.softBorderColor(border, 0xFF111111, true);
        check(
                ((soft >> 16) & 0xFF) > 0x88 && ((soft >> 16) & 0xFF) < 0xFF,
                "حدّ نهاري أنعم بين الحدّ والسطح");
        check(
                ((softDark >> 16) & 0xFF) < 0x88 && ((softDark >> 16) & 0xFF) > 0x11,
                "حدّ ليلي أنعم دون أن يذوب");
        int accent = 0xFF0F766E;
        int sel = CardStyleLogic.selectedBorderColor(accent, surface);
        check(sel != accent && sel != surface, "حدّ تحديد مخفف قليلاً لا ممسوح");
    }

    private static void testSpacingLighter() {
        int medium = DisplayLogic.DENSITY_MEDIUM;
        // أخف من الحالي عند كثافة متوسطة وتباعد 100٪
        check(CardStyleLogic.cardPadStartDp(medium, 100) == 10, "حشوة بداية 10 بدل 12");
        check(CardStyleLogic.cardPadEndDp() == 4, "حشوة نهاية 4 بدل 6");
        check(CardStyleLogic.cardPadVDp(false, medium, 100) == 8, "حشوة عمودية تفصيلية 8 بدل 10");
        check(CardStyleLogic.cardPadVDp(true, medium, 100) == 4, "حشوة مدمجة تبقى 4");
        check(
                CardStyleLogic.gridPadVDp() == 7 && CardStyleLogic.gridMinHeightDp() == 92,
                "شبكة أخف: 7 عمودياً وارتفاع 92");
        check(
                CardStyleLogic.metaTopMarginDp() == 3
                        && CardStyleLogic.summaryTopMarginDp() == 4
                        && CardStyleLogic.progressTrackHeightDp() == 3,
                "هوامش صفوف أخف ومسار 3dp بدل 5");
        // فاصل بطاقات: لم يكن موجوداً في القائمة
        check(CardStyleLogic.cardGapDp(medium, 100) == 8, "فاصل بطاقات 8 بدل صفر ملتصق");
        check(
                CardStyleLogic.cardGapDp(DisplayLogic.DENSITY_COMPACT, 70) >= 6
                        && CardStyleLogic.cardGapDp(DisplayLogic.DENSITY_COMFY, 140) <= 12,
                "فاصل مقيد 6..12 مهما كانت الكثافة");
        // إعدادات المستخدم ما زالت تؤثر
        check(
                CardStyleLogic.cardPadVDp(false, DisplayLogic.DENSITY_COMFY, 100)
                        > CardStyleLogic.cardPadVDp(false, DisplayLogic.DENSITY_COMPACT, 100),
                "كثافة المستخدم تحكم الحشوة");
    }

    private static void testBadgeAndHeader() {
        check(
                "0".equals(CardStyleLogic.countBadgeText(0))
                        && "0".equals(CardStyleLogic.countBadgeText(-3))
                        && "7".equals(CardStyleLogic.countBadgeText(7))
                        && "99+".equals(CardStyleLogic.countBadgeText(150)),
                "عدّاد شارة مقيد 0..99+");
        check(
                CardStyleLogic.BADGE_TEXT_SP < 11.5f
                        && CardStyleLogic.BADGE_PAD_H_DP < 8
                        && CardStyleLogic.BADGE_BORDER_MIX_PCT < 45,
                "شارة أنعم من badge الحالي بكل قياساتها");
        int badgeBorder = CardStyleLogic.badgeBorderColor(0xFF0F766E, 0xFFCCCCCC);
        check(
                badgeBorder != 0xFF0F766E && badgeBorder != 0xFFCCCCCC,
                "حدّ شارة مشتق بين لونها والحدّ");

        check(
                CardStyleLogic.headerPadHDp() == 6
                        && CardStyleLogic.headerPadTopDp(false) == 4
                        && CardStyleLogic.headerPadBottomDp(false) == 6
                        && CardStyleLogic.headerPadTopDp(true) == 2
                        && CardStyleLogic.headerPadBottomDp(true) == 2,
                "حشوة ترويسة أخف من 8 و6/8");
        check(
                CardStyleLogic.headerTitleSp(false) == 20f
                        && CardStyleLogic.headerTitleSp(true) == 17.5f
                        && CardStyleLogic.headerTitleMarginStartDp() == 2,
                "عنوان ترويسة أخف بهامش أقل");
        check(CardStyleLogic.headerIconTouchDp() == 48, "هدف لمس أيقونات الترويسة يبقى 48dp");
    }

    /** شكل المصدر: واجهة تبني بالقياسات ولا تمسّ الدرج. */
    private static void testSourceShape() throws Exception {
        String ui =
                new String(
                        Files.readAllBytes(
                                new File("app/src/io/github/asaso/mahami/CardStyleUi.java").toPath()),
                        StandardCharsets.UTF_8);
        check(
                ui.contains("strokePx")
                        && ui.contains("summaryLine")
                        && ui.contains("softBadge")
                        && ui.contains("applyHeaderPadding"),
                "واجهة البطاقة/الشارة/الترويسة موجودة");
        check(!ui.contains("DrawerLogic"), "لا تداخل مع مسار الدرج");
        String logic =
                new String(
                        Files.readAllBytes(
                                new File("app/src/io/github/asaso/mahami/CardStyleLogic.java").toPath()),
                        StandardCharsets.UTF_8);
        check(!logic.contains("import android"), "منطق نقي بلا Android");
    }
}
