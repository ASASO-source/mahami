package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Outline;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * واجهة مرفقات المهام (0.6.34): بلاطة مربعة ثابتة المقاس (مصغرة صورة تلقائية، أو أيقونة نوع بلون
 * وامتداد مختصر لبقية الأنواع)، صف محرر المهمة، وشريط بلاطات بطاقة المهمة. النقر: صورة تفتح العارض
 * ملء الشاشة، وغيرها يُفتح في عارض نظام عبر URI محتوى آمن مع إذن قراءة مؤقت ورسالة إن لا تطبيق
 * مناسب. المقاسات ثابتة قبل وصول المصغرة فلا قفز تمرير.
 */
final class AttachmentUi {

    /** رد الحذف المؤكد؛ المضيف يحذف من القاعدة ويعرض تراجعاً. */
    interface Host {
        void onDeleteConfirmed(TaskDb.Attachment att);

        /** نقر بلاطة «+N» في البطاقة: فتح محرر المهمة. */
        void onOverflow();
    }

    private AttachmentUi() {}

    static File fileOf(TaskDb.Attachment att) {
        if (att == null || att.localPath == null || att.localPath.isEmpty()) {
            return null;
        }
        return new File(att.localPath);
    }

    static int kindColor(BaseActivity activity, int kind) {
        switch (kind) {
            case AttachmentLogic.KIND_PDF:
                return 0xFFC62828;
            case AttachmentLogic.KIND_DOC:
                return 0xFF1565C0;
            case AttachmentLogic.KIND_AUDIO:
                return 0xFF6A1B9A;
            case AttachmentLogic.KIND_ARCHIVE:
                return 0xFF8D6E00;
            case AttachmentLogic.KIND_IMAGE:
                return activity.teal;
            default:
                return activity.muted;
        }
    }

    private static String kindGlyph(int kind) {
        switch (kind) {
            case AttachmentLogic.KIND_PDF:
                return "▤";
            case AttachmentLogic.KIND_DOC:
                return "≡";
            case AttachmentLogic.KIND_AUDIO:
                return "♪";
            case AttachmentLogic.KIND_ARCHIVE:
                return "▦";
            case AttachmentLogic.KIND_IMAGE:
                return "▣";
            default:
                return "▢";
        }
    }

    /**
     * بلاطة مرفق مربعة: صورة بمصغرة كسولة داخل المربع، وغيرها أيقونة نوع وامتداد. المقاس ثابت
     * دائماً.
     */
    static View tile(
            final BaseActivity activity,
            final TaskDb.Attachment att,
            int sizeDp,
            boolean clickable,
            final Host host) {
        int kind = AttachmentLogic.kindOf(att.mime, att.name);
        int color = kindColor(activity, kind);
        FrameLayout box = new FrameLayout(activity);
        box.setLayoutDirection(activity.layoutDir());
        box.setBackground(
                activity.roundedBorder(
                        BackgroundLogic.tintOn(color, activity.surface),
                        BackgroundLogic.mix(color, activity.border, 45),
                        DisplayLogic.RADIUS_CONTROL));
        box.setClipToOutline(true);
        final int radiusPx = activity.dp(DisplayLogic.RADIUS_CONTROL);
        box.setOutlineProvider(
                new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
                    }
                });

        // أيقونة النوع والامتداد: ظاهرة لغير الصور،
        // وعنصر نائب للصورة حتى تصل مصغرتها.
        LinearLayout placeholder = new LinearLayout(activity);
        placeholder.setOrientation(LinearLayout.VERTICAL);
        placeholder.setGravity(Gravity.CENTER);
        TextView glyph =
                activity.text(kindGlyph(kind), Math.max(14f, sizeDp * 0.34f), color, false);
        glyph.setGravity(Gravity.CENTER);
        glyph.setIncludeFontPadding(false);
        placeholder.addView(
                glyph,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView badge =
                activity.text(
                        AttachmentLogic.badgeLabel(att.mime, att.name),
                        Math.max(9f, sizeDp * 0.2f),
                        color,
                        true);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setIncludeFontPadding(false);
        activity.applyLabelAutoSize(
                badge, Math.max(9f, sizeDp * 0.2f) * UiPrefs.fontScale(activity));
        placeholder.addView(
                badge,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(
                placeholder,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        File file = fileOf(att);
        if (kind == AttachmentLogic.KIND_IMAGE && file != null && file.isFile()) {
            ImageView image = new ImageView(activity);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setContentDescription(null);
            box.addView(
                    image,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
            AttachmentThumbs.loadInto(image, file, activity.dp(sizeDp));
        }

        String description =
                I18n.tf(activity, "مرفق: %s", att.name)
                        + " ("
                        + activity.t(AttachmentLogic.kindLabelKey(kind))
                        + ")";
        box.setContentDescription(description);
        box.setTooltipText(att.name);
        if (clickable) {
            box.setClickable(true);
            box.setFocusable(true);
            box.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            open(activity, att, host);
                        }
                    });
        }
        box.setLayoutParams(
                new LinearLayout.LayoutParams(activity.dp(sizeDp), activity.dp(sizeDp)));
        return box;
    }

    /**
     * شريط بلاطات بطاقة: حتى maxTiles ثم بلاطة «+N»، بارتفاع ثابت ومقاس ثابت فلا يتغير تخطيط
     * البطاقة عند وصول المصغرات. يعيد null بلا مرفقات محلية.
     */
    static View cardStrip(
            BaseActivity activity,
            List<TaskDb.Attachment> atts,
            int tileDp,
            int maxTiles,
            boolean clickable,
            final Host host) {
        if (atts == null || atts.isEmpty()) return null;
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(activity.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        int shown = Math.min(atts.size(), Math.max(1, maxTiles));
        for (int i = 0; i < shown; i++) {
            View tile = tile(activity, atts.get(i), tileDp, clickable, host);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tile.getLayoutParams();
            if (i > 0) lp.setMarginStart(activity.dp(6));
            row.addView(tile, lp);
        }
        if (atts.size() > shown) {
            TextView more = activity.text("+" + (atts.size() - shown), 13, activity.teal, true);
            more.setGravity(Gravity.CENTER);
            more.setBackground(
                    activity.roundedBorder(
                            activity.surfaceAlt, activity.border, DisplayLogic.RADIUS_CONTROL));
            more.setContentDescription(I18n.tf(activity, "و%s مرفقات أخرى", atts.size() - shown));
            if (clickable && host != null) {
                more.setClickable(true);
                more.setFocusable(true);
                more.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                host.onOverflow();
                            }
                        });
            }
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(activity.dp(tileDp), activity.dp(tileDp));
            lp.setMarginStart(activity.dp(6));
            row.addView(more, lp);
        }
        LinearLayout.LayoutParams rowLp = activity.lpMatch();
        rowLp.topMargin = activity.dp(6);
        row.setLayoutParams(rowLp);
        return row;
    }

    /**
     * صف مرفق في محرر المهمة: بلاطة 52dp، اسم بسطرين كحد أقصى، نوع وحجم، وزر حذف بهدف لمس 48dp. نقر
     * الصف يفتح العارض/عارض النظام كالبلاطة.
     */
    static View editorRow(
            final BaseActivity activity, final TaskDb.Attachment att, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(activity.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(activity.dp(60));
        row.setPadding(0, activity.dp(4), 0, activity.dp(4));

        row.addView(tile(activity, att, 52, false, host));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(activity.layoutDir());
        TextView name = activity.text(att.name, 14, activity.ink, false);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setContentDescription(att.name);
        name.setTooltipText(att.name);
        texts.addView(name, activity.lpMatch());
        int kind = AttachmentLogic.kindOf(att.mime, att.name);
        File file = fileOf(att);
        String meta = activity.t(AttachmentLogic.kindLabelKey(kind));
        if (file != null && file.isFile()) {
            meta += " • " + DisplayLogic.isolateLtr(AttachmentLogic.sizeLabel(file.length()));
        } else {
            meta += " • " + activity.t("الملف غير موجود على الجهاز");
        }
        TextView metaView = activity.text(meta, 12, activity.muted, false);
        metaView.setSingleLine(true);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(metaView, activity.lpMatch());
        LinearLayout.LayoutParams textsLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.setMarginStart(activity.dp(10));
        row.addView(texts, textsLp);

        Button delete = activity.smallButton("حذف", activity.red);
        delete.setContentDescription(I18n.tf(activity, "حذف المرفق «%s»", att.name));
        delete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        confirmDelete(
                                activity,
                                att,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (host != null) {
                                            host.onDeleteConfirmed(att);
                                        }
                                    }
                                });
                    }
                });
        row.addView(delete);

        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(I18n.tf(activity, "مرفق: %s", att.name));
        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        open(activity, att, host);
                    }
                });
        return row;
    }

    /** فتح مرفق: صورة في العارض الداخلي، وغيرها نظامياً. */
    static void open(final BaseActivity activity, final TaskDb.Attachment att, final Host host) {
        File file = fileOf(att);
        if (file == null || !file.isFile()) {
            activity.toast("ملف المرفق غير موجود على هذا الجهاز");
            return;
        }
        if (AttachmentLogic.isImage(att.mime, att.name)) {
            AttachmentViewer.show(
                    activity,
                    att,
                    new AttachmentViewer.Callbacks() {
                        @Override
                        public void onShare(TaskDb.Attachment a) {
                            share(activity, a);
                        }

                        @Override
                        public void onOpenExternal(TaskDb.Attachment a) {
                            openExternal(activity, a);
                        }

                        @Override
                        public void onDeleteConfirmed(TaskDb.Attachment a) {
                            if (host != null) {
                                host.onDeleteConfirmed(a);
                            }
                        }
                    });
        } else {
            openExternal(activity, att);
        }
    }

    /**
     * فتح في عارض نظام عبر URI محتوى من مزوّد المرفقات مع إذن قراءة مؤقت؛ رسالة واضحة إن لا تطبيق
     * مناسب.
     */
    static void openExternal(BaseActivity activity, TaskDb.Attachment att) {
        File file = fileOf(att);
        if (file == null || !file.isFile()) {
            activity.toast("ملف المرفق غير موجود على هذا الجهاز");
            return;
        }
        Uri uri = AttachmentProvider.uriFor(file);
        if (uri == null) {
            activity.toast("تعذّر فتح الملف");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, AttachmentLogic.mimeFor(att.mime, att.name));
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri(att.name, uri));
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            activity.toast("لا يوجد تطبيق مناسب لفتح هذا الملف");
        } catch (SecurityException e) {
            activity.toast("تعذّر فتح الملف");
        }
    }

    /** مشاركة المرفق عبر URI محتوى آمن وإذن قراءة مؤقت. */
    static void share(BaseActivity activity, TaskDb.Attachment att) {
        File file = fileOf(att);
        if (file == null || !file.isFile()) {
            activity.toast("ملف المرفق غير موجود على هذا الجهاز");
            return;
        }
        Uri uri = AttachmentProvider.uriFor(file);
        if (uri == null) {
            activity.toast("تعذّر فتح الملف");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(AttachmentLogic.mimeFor(att.mime, att.name));
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_TITLE, att.name);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(att.name, uri));
        try {
            activity.startActivity(Intent.createChooser(send, activity.t("مشاركة المرفق")));
        } catch (ActivityNotFoundException e) {
            activity.toast("لا يوجد تطبيق مناسب لفتح هذا الملف");
        } catch (SecurityException e) {
            activity.toast("تعذّر فتح الملف");
        }
    }

    /** تأكيد حذف مرفق قبل تنفيذه (محرر وعارض). */
    static void confirmDelete(
            BaseActivity activity, TaskDb.Attachment att, final Runnable onConfirmed) {
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(activity.t("حذف المرفق؟"))
                .setMessage(
                        I18n.tf(
                                activity,
                                "سيُحذف «%s» من هذه المهمة. " + "يمكنك التراجع بعد الحذف مباشرة.",
                                att.name))
                .setPositiveButton(
                        activity.t("حذف"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                if (onConfirmed != null) {
                                    onConfirmed.run();
                                }
                            }
                        })
                .setNegativeButton(activity.t("إلغاء"), null)
                .show();
    }
}
