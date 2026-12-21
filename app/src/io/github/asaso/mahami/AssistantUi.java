package io.github.asaso.mahami;

import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * بناء فقاعات المحادثة ورقائق المزوّدين والأزرار السريعة (نُقل حرفياً من AssistantActivity في
 * 6.2-beta؛ نفس النصوص والألوان والمقاسات). النشاط يمرّر نفسه لعناصر القاعدة (BaseActivity)
 * والألوان، والأحداث تعود إليه عبر BubbleListener/QuickActionsListener دون تغيير سلوك.
 */
final class AssistantUi {
    private AssistantUi() {}

    /** أحداث فقاعات المحادثة والتنبيه، ينفّذها AssistantActivity. */
    interface BubbleListener {
        void onReviewActions(String text);

        void onAddTasks(String text);

        void onCopy(String text);

        void onRetry();

        void onRetryButton(Button retry);
    }

    /** أحداث صف الأزرار السريعة، ينفّذها AssistantActivity. */
    interface QuickActionsListener {
        void onQuickAction(int index);

        void onRegister(View view);
    }

    static View buildEmptyState(
            AssistantActivity a, String label, String hintText, final EditText inputField) {
        LinearLayout card = a.card();
        TextView welcome = a.text(I18n.tf(a, "مرحباً! هذه محادثتك مع %s", label), 16, a.ink, true);
        welcome.setMaxLines(2);
        welcome.setEllipsize(TextUtils.TruncateAt.END);
        welcome.setIncludeFontPadding(false);
        card.addView(welcome, a.lpMatch());
        TextView hint = note(a, hintText);
        hint.setMaxLines(3);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(hint, a.lpMatchTop(6));
        String[] examples = {
            "خطّط ليومي بناءً على مهامي الحالية",
            "ما أهم ثلاث مهام أبدأ بها اليوم؟",
            "ساعدني في ترتيب أولوياتي لهذا الأسبوع",
        };
        for (final String example : examples) {
            Button b = a.secondaryButton(example, a.teal);
            b.setTextSize(13.5f);
            b.setSingleLine(false);
            b.setMaxLines(3);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setMinHeight(a.dp(48));
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            inputField.setText(I18n.t(a, example));
                            inputField.setSelection(I18n.t(a, example).length());
                            inputField.requestFocus();
                        }
                    });
            card.addView(b, a.lpMatchTop(8));
        }
        TextView foot = note(a, "اضغط مطوّلاً على أي رسالة لنسخها. السجل محفوظ لكل مزوّد على حدة.");
        foot.setMaxLines(2);
        foot.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(foot, a.lpMatchTop(10));
        return card;
    }

    static LinearLayout bubbleRow(AssistantActivity a, boolean fromUser) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        // في RTL ينعكس END/START تلقائياً: رسائل المستخدم في جهة،
        // والمساعد في المقابلة، وفي LTR العكس — كما تطبيقات المحادثة.
        row.setGravity(fromUser ? Gravity.END : Gravity.START);
        return row;
    }

    static int bubbleMaxWidth(AssistantActivity a) {
        int screen = a.getResources().getDisplayMetrics().widthPixels;
        return Math.max(a.dp(180), (int) (screen * 0.82f) - a.dp(32));
    }

    /** فقاعة رسالة محادثة مزوّد API. */
    /**
     * عرض رد الأوامر بلا JSON خام (0.6.39): رسالة النموذج البشرية فقط مع علامة تنفيذ؛ الأصل يبقى
     * للنسخ/المراجعة.
     */
    static String displayText(String text) {
        if (text == null) return "";
        if (!text.contains("\"actions\"")) return text;
        try {
            String json = AgentJson.extractJson(text);
            Object root = new AgentJson.JsonParser(json).parse();
            if (root instanceof java.util.Map) {
                Object message = ((java.util.Map<?, ?>) root).get("message");
                if (message instanceof String && !((String) message).trim().isEmpty()) {
                    return "⚙ " + ((String) message).trim();
                }
            }
        } catch (Exception ignored) {
        }
        return "⚙ أوامر منفّذة — التفاصيل في ملخص التنفيذ وسجل الوكيل.";
    }

    static View buildBubble(
            AssistantActivity a, final ChatMessage message, final BubbleListener listener) {
        final boolean fromUser = "user".equals(message.role);
        // 6.6-beta: عرض مضغوط (بلا فقاعة، عرض كامل، تسمية دور)
        // وحجم خط محادثة مستقل عن خط الواجهة.
        final boolean compact = UiPrefs.chatView(a) == BackgroundLogic.CHAT_COMPACT;
        final float chatScale = UiPrefs.chatFontScale(a);
        LinearLayout row = compact ? new LinearLayout(a) : bubbleRow(a, fromUser);
        if (compact) {
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(a.layoutDir());
        }
        LinearLayout bubble = new LinearLayout(a);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setLayoutDirection(a.layoutDir());
        int userBg = a.teal;
        if (compact) {
            bubble.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
            bubble.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            int roleColor = fromUser ? a.teal : a.indigo;
            TextView role = a.badge(fromUser ? "أنت" : "المساعد", roleColor);
            bubble.addView(role, a.lpWrap());
        } else {
            bubble.setPadding(a.dp(15), a.dp(11), a.dp(15), a.dp(9));
            bubble.setBackground(
                    fromUser
                            ? a.roundedBorder(
                                    userBg,
                                    BackgroundLogic.mix(userBg, a.border, 35),
                                    DisplayLogic.RADIUS_BUBBLE)
                            : a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_BUBBLE));
            a.applyCardElevation(bubble);
        }

        // ردود المزوّدين تُعرض بتنسيق MarkdownLite (عريض/قوائم/روابط
        // قابلة للضغط)؛ رسائل المستخدم حرفية كما كتبها. النسخ
        // بالضغط المطوّل يبقى من message.text الأصلي دائماً.
        TextView body =
                a.text(
                        fromUser ? (message.text == null ? "" : message.text) : "",
                        14.5f * chatScale,
                        fromUser && !compact ? a.textOn(userBg) : a.ink,
                        false);
        if (!fromUser) {
            float density = a.getResources().getDisplayMetrics().density;
            body.setText(
                    MarkdownLite.render(
                            displayText(message.text), density, a.surfaceAlt, a.muted, a.teal));
            body.setLinkTextColor(a.teal);
            body.setMovementMethod(LinkMovementMethod.getInstance());
        }
        if (message.aiImages != null && !message.aiImages.isEmpty()) {
            LinearLayout thumbs = new LinearLayout(a);
            thumbs.setOrientation(LinearLayout.HORIZONTAL);
            thumbs.setLayoutDirection(a.layoutDir());
            for (final String image64 : message.aiImages) {
                android.widget.ImageView thumb = new android.widget.ImageView(a);
                try {
                    byte[] bytes = android.util.Base64.decode(image64, android.util.Base64.DEFAULT);
                    thumb.setImageBitmap(
                            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
                } catch (Exception ignored) {
                }
                thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                thumb.setContentDescription(a.t("عرض الصورة"));
                thumb.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                a.haptic(v);
                                AiAttachUi.showImage(a, a.t("صورة مرفقة"), image64);
                            }
                        });
                LinearLayout.LayoutParams thumbLp =
                        new LinearLayout.LayoutParams(a.dp(120), a.dp(120));
                thumbLp.setMarginEnd(a.dp(8));
                thumbLp.bottomMargin = a.dp(8);
                thumbs.addView(thumb, thumbLp);
            }
            bubble.addView(thumbs, a.lpWrap());
        }
        body.setLineSpacing(0, 1.3f);
        body.setIncludeFontPadding(false);
        if (!compact) body.setMaxWidth(bubbleMaxWidth(a));
        bubble.addView(body, compact ? a.lpMatch() : a.lpWrap());

        TextView meta =
                a.text(
                        ChatFormat.formatMessageTime(
                                message.createdAt,
                                System.currentTimeMillis(),
                                AppPrefs.language(a)),
                        11,
                        fromUser && !compact
                                ? BackgroundLogic.withAlpha(a.textOn(userBg), 232)
                                : a.muted,
                        false);
        LinearLayout.LayoutParams metaLp = a.lpWrap();
        metaLp.topMargin = a.dp(4);
        metaLp.gravity = Gravity.END;
        bubble.addView(meta, metaLp);

        // إن كان الرد إجراءات/قائمة مهام JSON (من «حوّل/قسّم»)
        // نعرض زر مراجعتها/إضافتها بمعاينة.
        if (!fromUser && message.text != null && message.text.contains("\"actions\"")) {
            Button act = a.smallButton("مراجعة الإجراءات المقترحة", a.teal);
            act.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            listener.onReviewActions(message.text);
                        }
                    });
            bubble.addView(act, a.lpWrap());
        }
        if (!fromUser && ChatFormat.looksLikeProposedTasks(message.text)) {
            Button add = a.smallButton("إضافة المهام المقترحة", a.teal);
            add.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            listener.onAddTasks(message.text);
                        }
                    });
            bubble.addView(add, a.lpWrap());
        }

        View.OnLongClickListener copy =
                new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        listener.onCopy(message.text);
                        return true;
                    }
                };
        bubble.setOnLongClickListener(copy);
        body.setOnLongClickListener(copy);
        row.addView(bubble, compact ? a.lpMatch() : a.lpWrap());
        return row;
    }

    /** فقاعة تنبيه مؤقتة (خطأ/نتيجة اختبار) لا تُحفظ في السجل. */
    static View noticeBubble(
            AssistantActivity a,
            String notice,
            final boolean withRetry,
            final BubbleListener listener) {
        LinearLayout row = bubbleRow(a, false);
        LinearLayout bubble = new LinearLayout(a);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setLayoutDirection(a.layoutDir());
        bubble.setPadding(a.dp(15), a.dp(11), a.dp(15), a.dp(11));
        bubble.setBackground(
                a.roundedBorder(
                        BackgroundLogic.tintOn(a.amber, a.surface),
                        BackgroundLogic.mix(a.amber, a.border, 45),
                        DisplayLogic.RADIUS_BUBBLE));
        TextView tv = a.text(notice, 13.5f * UiPrefs.chatFontScale(a), a.ink, false);
        tv.setLineSpacing(0, 1.3f);
        tv.setIncludeFontPadding(false);
        tv.setMaxWidth(bubbleMaxWidth(a));
        bubble.addView(tv, a.lpWrap());
        if (withRetry) {
            Button retry = a.smallButton("إعادة المحاولة", a.teal);
            retry.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            listener.onRetry();
                        }
                    });
            listener.onRetryButton(retry);
            bubble.addView(retry, a.lpWrap());
        }
        row.addView(bubble, a.lpWrap());
        return row;
    }

    static Button providerChip(AssistantActivity a, String label, String description) {
        Button chip = new Button(a);
        chip.setText(DisplayLogic.protectUnits(label));
        chip.setTextSize(13);
        chip.setAllCaps(false);
        chip.setTypeface(a.appFont(false));
        a.applyTextDefaults(chip, DisplayLogic.TEXT_LABEL);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        // سقف 85% من الشاشة (لا 280 ثابتة على شاشة ضيقة) مع
        // تصغير تلقائي قبل القصّ؛ الصف يتمرّر أفقياً.
        int maxW = Math.min(280, Math.max(120, Math.round(a.screenWidthDp() * 0.85f)));
        chip.setMaxWidth(a.dp(maxW));
        int minW = a.dp(Math.min(maxW, DisplayLogic.chipMinWidthDp(label, a.effectiveFontScale())));
        chip.setMinWidth(minW);
        chip.setMinimumWidth(minW);
        chip.setMinHeight(a.dp(48));
        chip.setMinimumHeight(a.dp(48));
        a.applyLabelAutoSize(chip, 13f);
        int padV = a.dp(DisplayLogic.labelPadVDp(4, 13f, a.effectiveFontScale(), a.lang));
        chip.setPadding(a.dp(12), padV, a.dp(12), padV);
        chip.setContentDescription(description);
        return chip;
    }

    static void styleChip(AssistantActivity a, Button chip, boolean selected) {
        if (selected) {
            chip.setBackground(a.rounded(a.teal, DisplayLogic.RADIUS_PILL));
            chip.setTextColor(a.textOn(a.teal));
            chip.setTypeface(a.appFont(true));
        } else {
            chip.setBackground(a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_PILL));
            chip.setTextColor(a.ink);
            chip.setTypeface(a.appFont(false));
        }
    }

    static View buildQuickActions(AssistantActivity a, final QuickActionsListener listener) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        String[] labels = {
            "خطّط يومي",
            "رتّب أولوياتي",
            "قسّم مهمة إلى خطوات",
            "حوّل نصاً إلى مهام",
            "إجراءات على مهامي",
            "صلاحيات الوكيل",
            "سجل الوكيل",
            "روتينات الذكاء",
            "🔊 قراءة آخر رد",
        };
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button b = a.secondaryButton(labels[i], a.ink);
            b.setTextSize(13.5f);
            b.setSingleLine(false);
            b.setMaxLines(2);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setIncludeFontPadding(false);
            b.setMinHeight(a.dp(48));
            b.setMinimumHeight(a.dp(48));
            b.setMinWidth(a.dp(DisplayLogic.chipMinWidthDp(labels[i], a.effectiveFontScale())));
            b.setPadding(a.dp(14), a.dp(4), a.dp(14), a.dp(4));
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            listener.onQuickAction(index);
                        }
                    });
            listener.onRegister(b);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(a.dp(8));
            row.addView(b, lp);
        }
        // هوامش طرفية: أول/آخر زر اقتراح كامل عند طرفي التمرير.
        row.setPaddingRelative(a.dp(2), a.dp(2), a.dp(12), a.dp(2));
        return a.horizontalScrollRow(row, 0);
    }

    static TextView note(AssistantActivity a, String value) {
        return a.text(value, 12.5f, a.muted, false);
    }

    static TextView fieldLabel(AssistantActivity a, String value) {
        return a.text(value, 14, a.ink, true);
    }
}
