package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.List;

/**
 * منطق نقي لتشكيل بطاقات المهام والشريط العلوي (0.6.28، مسار 2): حدود رفيعة (hairline) ومسافات
 * داخلية أخف، سطر ملخص واحد للمرفقات والخطوات والتصنيف والمشروع بدل تكدّس شريط تقدّم + معاينة خطوات
 * + سطر مرفقات، وشارات عدّاد ناعمة، وقياسات ترويسة أخف. بلا اعتماد على Android (الألوان ARGB خام
 * والقياسات dp) حتى يُختبر على JVM؛ البناء الفعلي للعروض في CardStyleUi، والوصل في MainActivity
 * خطوة دمج منفصلة (لا يغيّر هذا الملف أي سلوك قائم وحده).
 *
 * <p>ما كان مكدّساً قبلها في البطاقة التفصيلية (buildTaskCard): عنوان + ملاحظات سطرين + سطر بيانات
 * حتى سطرين (فيه التصنيف) + صف شريط تقدّم وعدّاد خطوات + معاينة حتى ٤ أسطر خطوات + سطر مشروع/مرفقات
 * بأسماء كاملة حتى سطرين. الملخص هنا يستبدل الصفوف الثلاثة الأخيرة بسطر واحد (سطرين فقط عند خط
 * كبير/عرض ضيق) وينقل التصنيف إليه اختيارياً حتى لا يتكرر في سطر البيانات.
 */
public final class CardStyleLogic {
    private CardStyleLogic() {}

    // ---------- أنواع مقاطع الملخص ----------
    public static final int SEG_CATEGORY = 0;
    public static final int SEG_STEPS = 1;
    public static final int SEG_ATTACHMENTS = 2;
    public static final int SEG_PROJECT = 3;

    /** فاصل المقاطع نفسه في سطر البيانات الحالي. */
    public static final String SEPARATOR = "  •  ";

    /**
     * مقطع ملخص واحد: نص العرض (معزول الاتجاه جاهز)، وبديل مضغوط عند ضيق العرض، ونص كامل لقارئ
     * الشاشة بلا عزل ولا اقتطاع. droppable يعني يُحذف أولاً عند الضيق (المشروع: معلومة سياق لا حالة
     * مهمة).
     */
    public static final class Segment {
        public final int kind;
        public final String text;
        public final String compactText;
        public final String fullText;
        public final boolean bold;
        public final boolean droppable;

        Segment(
                int kind,
                String text,
                String compactText,
                String fullText,
                boolean bold,
                boolean droppable) {
            this.kind = kind;
            this.text = text;
            this.compactText = compactText;
            this.fullText = fullText;
            this.bold = bold;
            this.droppable = droppable;
        }

        Segment compacted() {
            return compactText == null || compactText.equals(text)
                    ? this
                    : new Segment(kind, compactText, compactText, fullText, bold, droppable);
        }
    }

    // ---------- بناء الملخص ----------

    /**
     * مقاطع الملخص بترتيب ثابت: تصنيف، خطوات، مرفقات، مشروع. includeCategory=false إن بقي التصنيف
     * في سطر البيانات (MainSections.metaLine) حتى لا يتكرر؛ والتصميم المفضّل true مع حذف التصنيف من
     * سطر البيانات عند الدمج. قائمة فارغة = لا سطر ملخص أصلاً.
     */
    public static List<Segment> summarySegments(Task task, String lang, boolean includeCategory) {
        return summarySegments(task, lang, includeCategory, true);
    }

    public static List<Segment> summarySegments(
            Task task, String lang, boolean includeCategory, boolean includeProject) {
        List<Segment> out = new ArrayList<>();
        if (task == null) return out;
        if (includeCategory && task.category != null && !task.category.trim().isEmpty()) {
            String name = I18n.translate(lang, task.category.trim());
            out.add(
                    new Segment(
                            SEG_CATEGORY,
                            DisplayLogic.isolateAuto(name),
                            DisplayLogic.isolateAuto(truncateText(name, 10)),
                            name,
                            true,
                            false));
        }
        int total = task.subtasks == null ? 0 : task.subtasks.size();
        if (total > 0) {
            int done = Math.max(0, Math.min(total, task.subtasksDone()));
            String fraction = done + "/" + total;
            String word = I18n.translate(lang, "خطوات");
            out.add(
                    new Segment(
                            SEG_STEPS,
                            DisplayLogic.isolateLtr(fraction) + " " + word,
                            DisplayLogic.isolateLtr(fraction),
                            fraction + " " + word,
                            true,
                            false));
        }
        List<String> attachments = DuplicateLogic.splitNames(task.attachmentNames);
        if (!attachments.isEmpty()) {
            if (attachments.size() == 1) {
                String name = attachments.get(0);
                out.add(
                        new Segment(
                                SEG_ATTACHMENTS,
                                DisplayLogic.isolateAuto(truncateFileName(name, 18)),
                                DisplayLogic.isolateLtr("1") + " " + I18n.translate(lang, "مرفق"),
                                I18n.translate(lang, "مرفق") + ": " + name,
                                false,
                                false));
            } else {
                String count = String.valueOf(attachments.size());
                String word = I18n.translate(lang, "مرفقات");
                out.add(
                        new Segment(
                                SEG_ATTACHMENTS,
                                DisplayLogic.isolateLtr(count) + " " + word,
                                DisplayLogic.isolateLtr(count),
                                count + " " + word + ": " + joinNames(attachments),
                                false,
                                false));
            }
        }
        if (includeProject && task.project != null && !task.project.trim().isEmpty()) {
            String name = task.project.trim();
            out.add(
                    new Segment(
                            SEG_PROJECT,
                            DisplayLogic.isolateAuto(truncateText(name, 16)),
                            DisplayLogic.isolateAuto(truncateText(name, 10)),
                            I18n.translate(lang, "مشروع") + ": " + name,
                            false,
                            true));
        }
        return out;
    }

    private static String joinNames(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String name : names) {
            if (sb.length() > 0) sb.append("، ");
            sb.append(name);
        }
        return sb.toString();
    }

    /** نص الملخص المعروض بسطر واحد (أو فارغ إن لا مقاطع). */
    public static String summaryText(List<Segment> segments) {
        StringBuilder sb = new StringBuilder();
        if (segments != null) {
            for (Segment s : segments) {
                if (sb.length() > 0) sb.append(SEPARATOR);
                sb.append(s.text);
            }
        }
        return sb.toString();
    }

    /** وصف كامل لقارئ الشاشة: بلا عزل اتجاه ولا اقتطاع. */
    public static String summaryDescription(List<Segment> segments) {
        StringBuilder sb = new StringBuilder();
        if (segments != null) {
            for (Segment s : segments) {
                if (sb.length() > 0) sb.append(" • ");
                sb.append(s.fullText);
            }
        }
        return sb.toString();
    }

    public static boolean stepsComplete(Task task) {
        return task != null
                && task.subtasks != null
                && !task.subtasks.isEmpty()
                && task.subtasksDone() >= task.subtasks.size();
    }

    // ---------- ملاءمة العرض والخط الكبير ----------

    /** حجم خط سطر الملخص (نفس سطر البيانات الحالي). */
    public static final float SUMMARY_TEXT_SP = 12f;

    /**
     * عرض متاح تقديري لسطر الملخص داخل بطاقة قائمة: الشاشة ناقص حشوة القائمة (12×2) وخانة الإكمال
     * (40) وزر ⋮ (48) وحشوة البطاقة وهامش المحتوى (~16). في الشبكة: نصف العرض ناقص حشواته. تقدير
     * محافظ للملاءمة فقط؛ القصّ الفعلي عند العرض بيد TextView.
     */
    public static int summaryAvailableWidthDp(int screenWidthDp, boolean grid) {
        int screen = Math.max(200, screenWidthDp);
        if (grid) return Math.max(90, (screen - 24 - 8) / 2 - 20);
        return Math.max(120, screen - 128);
    }

    /** سطر واحد عادة، وسطرا التفاف عند خط كبير أو عرض ضيق. */
    public static int summaryMaxLines(int availableWidthDp, float effectiveFontScale) {
        float scale = DisplayLogic.clampFloat(effectiveFontScale, 0.8f, 2.0f, 1.0f);
        return (scale >= 1.3f || availableWidthDp < 200) ? 2 : 1;
    }

    /**
     * عرض تقديري بالـ dp لنص ملخص عند خطه الفعّال. معامل الحرف محافظ (عربي Kufi أعرض) والإيموجي زوج
     * بديل فيُحسب حرفين تقريباً، وعلامات العزل لا عرض لها.
     */
    public static int estimateTextWidthDp(String text, float effectiveFontScale) {
        if (text == null) return 0;
        float scale = DisplayLogic.clampFloat(effectiveFontScale, 0.8f, 2.0f, 1.0f);
        int visible = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == DisplayLogic.LRI || c == DisplayLogic.FSI || c == DisplayLogic.PDI) continue;
            visible++;
        }
        return (int) Math.ceil(visible * SUMMARY_TEXT_SP * scale * 0.58f);
    }

    /**
     * ملاءمة تدريجية بلا تكدّس ولا قصّ عشوائي من المنتصف: إن اتسع الكل بقي كما هو؛ وإلا حُذف
     * المشروع أولاً، ثم ضُغطت المرفقات لعدّاد، ثم التصنيف، ثم كلمة «خطوات»، ثم المشروع إن بقي. ما
     * زاد بعدها يلتف لسطر ثانٍ أو يُقصّ بعلامة … عند العرض، والوصف الكامل محفوظ. لا تُعدَّل القائمة
     * الممررة.
     */
    public static List<Segment> fitSummary(
            List<Segment> segments, int availableWidthDp, float effectiveFontScale) {
        List<Segment> out = new ArrayList<>();
        if (segments != null) out.addAll(segments);
        if (fits(out, availableWidthDp, effectiveFontScale)) return out;
        // ١) حذف القابل للحذف (المشروع)
        List<Segment> kept = new ArrayList<>();
        for (Segment s : out) if (!s.droppable) kept.add(s);
        out = kept;
        if (fits(out, availableWidthDp, effectiveFontScale)) return out;
        // ٢) ضغط بالترتيب: مرفقات، تصنيف، خطوات
        int[] order = {SEG_ATTACHMENTS, SEG_CATEGORY, SEG_STEPS};
        for (int kind : order) {
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).kind == kind) {
                    out.set(i, out.get(i).compacted());
                }
            }
            if (fits(out, availableWidthDp, effectiveFontScale)) {
                return out;
            }
        }
        return out;
    }

    private static boolean fits(
            List<Segment> segments, int availableWidthDp, float effectiveFontScale) {
        return estimateTextWidthDp(summaryText(segments), effectiveFontScale)
                <= Math.max(0, availableWidthDp);
    }

    // ---------- اقتطاع آمن ----------

    /** اقتطاع بنقاط ترميز مع …، دون كسر زوج بديل (إيموجي). */
    public static String truncateText(String value, int maxChars) {
        if (value == null) return "";
        String v = value.trim();
        int max = Math.max(2, maxChars);
        if (v.codePointCount(0, v.length()) <= max) return v;
        int end = v.offsetByCodePoints(0, max - 1);
        return v.substring(0, end).trim() + "…";
    }

    /** اقتطاع اسم ملف مع حفظ امتداده القصير إن وجد. */
    public static String truncateFileName(String name, int maxChars) {
        if (name == null) return "";
        String v = name.trim();
        int max = Math.max(4, maxChars);
        if (v.codePointCount(0, v.length()) <= max) return v;
        int dot = v.lastIndexOf('.');
        String ext = dot > 0 && v.length() - dot <= 6 ? v.substring(dot) : "";
        int baseBudget = max - ext.length() - 1; // … واحدة
        if (baseBudget < 2) return truncateText(v, max);
        String base = v.substring(0, dot > 0 ? dot : v.length());
        int end =
                base.offsetByCodePoints(
                        0, Math.min(baseBudget, base.codePointCount(0, base.length())));
        return base.substring(0, end).trim() + "…" + ext;
    }

    // ---------- حدود رفيعة وألوان ناعمة ----------

    /** سماكة حدّ البطاقة العادية بالـ dp (كانت 1dp كاملة). */
    public static final float STROKE_HAIRLINE_DP = 0.75f;

    /** سماكة حدّ البطاقة المحددة (كانت 2dp؛ تبقى أوضح شكلاً). */
    public static final float STROKE_SELECTED_DP = 1.5f;

    /**
     * سماكة الحدّ بالبكسل: رفيعة لكن لا تختفي أبداً (بكسل واحد أدنى). roundedBorder الحالي يقبل dp
     * صحيحاً فقط فلا يستطيع التعبير عن أقل من 1dp؛ لذا يبني CardStyleUi الخلفية مباشرة بهذه القيمة.
     */
    public static int strokePx(float densityPxPerDp, boolean selected) {
        float density = densityPxPerDp > 0 ? densityPxPerDp : 1f;
        float dp = selected ? STROKE_SELECTED_DP : STROKE_HAIRLINE_DP;
        return Math.max(1, Math.round(dp * density));
    }

    /**
     * لون حدّ أنعم: خلط لون الحدّ نحو سطح البطاقة (أقوى نهاراً حيث الظل الخفيف يعرّف البطاقة أيضاً،
     * وأخف ليلاً حيث الحدّ وحده يعرّفها فلا يذوب).
     */
    public static int softBorderColor(int border, int surface, boolean dark) {
        return BackgroundLogic.mix(border, surface, dark ? 18 : 28);
    }

    /** حدّ التحديد: لون التمييز مخففاً قليلاً نحو السطح. */
    public static int selectedBorderColor(int accent, int surface) {
        return BackgroundLogic.mix(accent, surface, 12);
    }

    // ---------- مسافات البطاقة الأخف ----------
    // القيم الأساسية قبل scaledPadding (كثافة/تباعد المستخدم):
    // بداية 12→10، نهاية 6 ثابتة→4، عمودي تفصيلي 10→8
    // (المدمج 4 يبقى)، شبكة 10/8→10/7 وارتفاع أدنى 96→92،
    // وسطر بيانات بهامش علوي 4→3. أهداف اللمس (خانة 40×48
    // وزر ⋮ ‏48×48) لا تُمسّ.

    public static int cardPadStartDp(int density, int spacingPct) {
        return DisplayLogic.scaledPadding(10, density, spacingPct);
    }

    public static int cardPadEndDp() {
        return 4;
    }

    public static int cardPadVDp(boolean compact, int density, int spacingPct) {
        return DisplayLogic.scaledPadding(compact ? 4 : 8, density, spacingPct);
    }

    public static int gridPadHDp() {
        return 10;
    }

    public static int gridPadVDp() {
        return 7;
    }

    public static int gridMinHeightDp() {
        return 92;
    }

    /**
     * فاصل بين بطاقتين متتاليتين في القائمة/المجمّعة: كان صفراً (بطاقات ملتصقة بحدود مزدوجة) بينما
     * صفوف الشبكة 8dp. الآن 8 أساسية مقيدة 6..12 بعد الكثافة/التباعد، تُطبَّق هامشاً علوياً على كل
     * بطاقة عدا الأولى.
     */
    public static int cardGapDp(int density, int spacingPct) {
        int scaled = DisplayLogic.scaledPadding(8, density, spacingPct);
        return Math.max(6, Math.min(12, scaled));
    }

    public static int metaTopMarginDp() {
        return 3;
    }

    public static int summaryTopMarginDp() {
        return 4;
    }

    public static int notesTopMarginDp() {
        return 2;
    }

    /**
     * مسار تقدّم خطوات اختياري تحت الملخص في العرض التفصيلي فقط: 3dp بدل شريط 5dp بهامش 6، أو يُحذف
     * كلياً لأن كسر «2/5» في الملخص يعبّر عنه.
     */
    public static int progressTrackHeightDp() {
        return 3;
    }

    public static int progressTrackTopMarginDp() {
        return 4;
    }

    public static boolean showProgressTrack(boolean detailed, Task task) {
        return detailed && task != null && task.subtasks != null && !task.subtasks.isEmpty();
    }

    // ---------- شارات عدّاد ناعمة ----------
    // أخف من BaseActivity.badge الحالي (11.5sp، حشوة 8، حدّ
    // خلط 45٪ بسماكة 1dp): 11sp، حشوة 7، حدّ خلط 30٪
    // بسماكة hairline، ونفس صبغة tintOn حتى يبقى تباين
    // النص كما هو محسوباً في الثيمات.

    public static final float BADGE_TEXT_SP = 11f;
    public static final int BADGE_PAD_H_DP = 7;
    public static final int BADGE_BORDER_MIX_PCT = 30;

    /** نص عدّاد شارة: سالب يصير صفراً، وفوق 99 يُختصر. */
    public static String countBadgeText(int count) {
        if (count <= 0) return "0";
        return count > 99 ? "99+" : String.valueOf(count);
    }

    public static int badgeBorderColor(int color, int border) {
        return BackgroundLogic.mix(color, border, BADGE_BORDER_MIX_PCT);
    }

    // ---------- الشريط العلوي الأخف ----------
    // الحالي: حشوة 8 أفقياً و6/8 عمودياً (مضغوط 2/4)، عنوان
    // 21sp (مضغوط 18) بهامش بداية 4، أيقونات لمس 48dp
    // برمز 20dip. الأخف أدناه يبقي هدف اللمس 48 كما هو.

    public static int headerPadHDp() {
        return 6;
    }

    public static int headerPadTopDp(boolean compact) {
        return compact ? 2 : 4;
    }

    public static int headerPadBottomDp(boolean compact) {
        return compact ? 2 : 6;
    }

    public static float headerTitleSp(boolean compact) {
        return compact ? 17.5f : 20f;
    }

    public static int headerTitleMarginStartDp() {
        return 2;
    }

    public static int headerIconTouchDp() {
        return 48;
    }

    public static int headerIconGlyphDip() {
        return 19;
    }
}
