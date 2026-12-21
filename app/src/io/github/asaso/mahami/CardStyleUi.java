package io.github.asaso.mahami;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * عروض تشكيل البطاقات والشريط العلوي (0.6.28، مسار 2) فوق قياسات ومنطق CardStyleLogic النقي: خلفية
 * بطاقة بحدّ رفيع (hairline بالبكسل، لا يستطيع roundedBorder التعبير عنه لأنه يقبل dp صحيحاً)، حشوة
 * أخف، سطر ملخص واحد ملوّن المقاطع، مسار تقدّم رفيع اختياري، وشارة عدّاد ناعمة. لا يُستدعى من أي
 * شاشة بعد؛ الوصل في MainActivity خطوة دمج لاحقة موثقة في تقرير المسار، ولا يمسّ الدرج.
 */
final class CardStyleUi {
    private CardStyleUi() {}

    /**
     * خلفية بطاقة: نفس سطح وزاوية cardBackground الحاليين (RADIUS_CARD عبر scaledCorner فيحترم
     * إعداد استدارة المستخدم) لكن حدّ أنعم لوناً وأرفع سماكة، والمحددة بسطح بديل وحدّ تمييز أسمك
     * نسبياً حتى تُقرأ من الشكل لا من اللون وحده كما اليوم.
     */
    static GradientDrawable cardBackground(BaseActivity a, boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(selected ? a.surfaceAlt : a.surface);
        d.setCornerRadius(
                a.dp(DisplayLogic.scaledCorner(DisplayLogic.RADIUS_CARD, a.display().cornerDp)));
        float density = a.getResources().getDisplayMetrics().density;
        d.setStroke(
                CardStyleLogic.strokePx(density, selected),
                selected
                        ? CardStyleLogic.selectedBorderColor(a.teal, a.surface)
                        : CardStyleLogic.softBorderColor(a.border, a.surface, a.dark));
        return d;
    }

    /**
     * حشوة بطاقة قائمة أخف، نسبية البداية/النهاية فتعمل في RTL وLTR معاً (النهاية أضيق عند زر ⋮ كما
     * اليوم). تُستدعى بدل setPaddingRelative الحالي في buildTaskCard.
     */
    static void applyCardPadding(BaseActivity a, LinearLayout card, boolean compact) {
        DisplayLogic.Settings cd = a.display();
        int padV = a.dp(CardStyleLogic.cardPadVDp(compact, cd.density, cd.spacingPct));
        card.setPaddingRelative(
                a.dp(CardStyleLogic.cardPadStartDp(cd.density, cd.spacingPct)),
                padV,
                a.dp(CardStyleLogic.cardPadEndDp()),
                padV);
    }

    /** حشوة بطاقة شبكة أخف (10 أفقياً، 7 عمودياً). */
    static void applyGridCardPadding(BaseActivity a, LinearLayout card) {
        card.setPadding(
                a.dp(CardStyleLogic.gridPadHDp()),
                a.dp(CardStyleLogic.gridPadVDp()),
                a.dp(CardStyleLogic.gridPadHDp()),
                a.dp(CardStyleLogic.gridPadVDp()));
        card.setMinimumHeight(a.dp(CardStyleLogic.gridMinHeightDp()));
    }

    /**
     * هامش فاصل بين البطاقات: يُمرَّر LayoutParams لغلاف السحب (wrapSwipe) عند إضافته
     * للقائمة/المجمّعة، first=true لأول بطاقة فلا هامش علوي زائد.
     */
    static LinearLayout.LayoutParams cardGapLp(BaseActivity a, boolean first) {
        LinearLayout.LayoutParams lp = a.lpMatch();
        if (!first) {
            DisplayLogic.Settings cd = a.display();
            lp.topMargin = a.dp(CardStyleLogic.cardGapDp(cd.density, cd.spacingPct));
        }
        return lp;
    }

    /**
     * سطر الملخص الواحد: تصنيف ملوّن بلون تصنيفه، خطوات (تمييز عند الاكتمال)، مرفقات، مشروع —
     * مملاءم لعرض البطاقة والخط الفعّال قبل البناء، سطر واحد أو سطرا التفاف عند خط كبير، ووصف كامل
     * لقارئ الشاشة. يعيد null إن لا مقاطع. يستبدل عند الدمج: صف شريط التقدّم والعدّاد + معاينة
     * الخطوات + سطر المشروع/المرفقات، ومع includeCategory=true يُحذف التصنيف من metaLine.
     */
    static TextView summaryLine(BaseActivity a, Task task, boolean includeCategory, boolean grid) {
        return summaryLine(a, task, includeCategory, true, grid);
    }

    static TextView summaryLine(
            BaseActivity a,
            Task task,
            boolean includeCategory,
            boolean includeProject,
            boolean grid) {
        java.util.List<CardStyleLogic.Segment> segments =
                CardStyleLogic.summarySegments(task, a.lang, includeCategory, includeProject);
        if (segments.isEmpty()) return null;
        int available = CardStyleLogic.summaryAvailableWidthDp(a.screenWidthDp(), grid);
        segments = CardStyleLogic.fitSummary(segments, available, a.effectiveFontScale());
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (CardStyleLogic.Segment s : segments) {
            int color;
            switch (s.kind) {
                case CardStyleLogic.SEG_CATEGORY:
                    color = MainSections.categoryColors(a, task.category.trim())[0];
                    break;
                case CardStyleLogic.SEG_STEPS:
                    color = CardStyleLogic.stepsComplete(task) ? a.teal : a.muted;
                    break;
                default:
                    color = a.muted;
            }
            MainSections.appendMeta(sb, s.text, color, s.bold);
        }
        TextView tv = a.text("", CardStyleLogic.SUMMARY_TEXT_SP, a.muted, false);
        tv.setText(sb);
        tv.setSingleLine(false);
        tv.setMaxLines(CardStyleLogic.summaryMaxLines(available, a.effectiveFontScale()));
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setContentDescription(
                CardStyleLogic.summaryDescription(
                        CardStyleLogic.summarySegments(
                                task, a.lang, includeCategory, includeProject)));
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.topMargin = a.dp(CardStyleLogic.summaryTopMarginDp());
        tv.setLayoutParams(lp);
        return tv;
    }

    /**
     * مسار تقدّم خطوات رفيع (3dp) تحت الملخص، للعرض التفصيلي فقط إن أراده الدمج؛ يعيد null بلا
     * خطوات. بلا عدّاد بجانبه لأن كسر الخطوات في الملخص نفسه.
     */
    static ProgressBar stepsTrack(BaseActivity a, Task task) {
        if (!CardStyleLogic.showProgressTrack(true, task)) {
            return null;
        }
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(task.subtasks.size());
        bar.setProgress(Math.max(0, Math.min(task.subtasks.size(), task.subtasksDone())));
        bar.setProgressTintList(ColorStateList.valueOf(a.teal));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(a.surfaceAlt));
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.height = a.dp(CardStyleLogic.progressTrackHeightDp());
        lp.topMargin = a.dp(CardStyleLogic.progressTrackTopMarginDp());
        bar.setLayoutParams(lp);
        return bar;
    }

    /**
     * شارة عدّاد ناعمة: أخف من badge الحالي (نص 11sp، حشوة أفقية 7، حدّ hairline بخلط 30٪) بنفس
     * صبغة tintOn وتصغير تلقائي وحشوة عمودية تكبر مع الخط، فلا تُقصّ علامات عربية عند خط كبير. تصلح
     * لعدّاد مجموعة (buildGrouped) أو عدّاد خطوات/مرفقات، ولا علاقة لها بشارات الدرج.
     */
    static TextView softBadge(BaseActivity a, String label, int color) {
        TextView badge = a.text(label, CardStyleLogic.BADGE_TEXT_SP, color, true);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setGravity(Gravity.CENTER);
        int padV =
                a.dp(
                        DisplayLogic.labelPadVDp(
                                1, CardStyleLogic.BADGE_TEXT_SP, a.effectiveFontScale(), a.lang));
        badge.setPadding(
                a.dp(CardStyleLogic.BADGE_PAD_H_DP),
                padV,
                a.dp(CardStyleLogic.BADGE_PAD_H_DP),
                padV);
        a.applyLabelAutoSize(badge, CardStyleLogic.BADGE_TEXT_SP * UiPrefs.fontScale(a));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BackgroundLogic.tintOn(color, a.surface));
        bg.setCornerRadius(a.dp(DisplayLogic.RADIUS_PILL));
        float density = a.getResources().getDisplayMetrics().density;
        bg.setStroke(
                CardStyleLogic.strokePx(density, false),
                CardStyleLogic.badgeBorderColor(color, a.border));
        badge.setBackground(bg);
        badge.setContentDescription(label);
        return badge;
    }

    /** شارة عدّاد برقم مقيد العرض (99+ كحد أقصى). */
    static TextView countBadge(BaseActivity a, int count, int color) {
        return softBadge(a, CardStyleLogic.countBadgeText(count), color);
    }

    /**
     * حشوة شريط علوي أخف (6 أفقياً، 4/6 عمودياً، مضغوط 2/2) بدل 8 و6/8 الحالية؛ أزرار الأيقونات
     * تبقى 48dp لمساً، وقيم العنوان/الرمز في CardStyleLogic تُطبَّق عند بنائهما في
     * buildHeader/headerIconButton.
     */
    static void applyHeaderPadding(BaseActivity a, LinearLayout header, boolean compact) {
        header.setPadding(
                a.dp(CardStyleLogic.headerPadHDp()),
                a.dp(CardStyleLogic.headerPadTopDp(compact)),
                a.dp(CardStyleLogic.headerPadHDp()),
                a.dp(CardStyleLogic.headerPadBottomDp(compact)));
    }
}
