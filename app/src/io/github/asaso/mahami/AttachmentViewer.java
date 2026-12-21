package io.github.asaso.mahami;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;

/**
 * عارض صورة مرفق ملء الشاشة (0.6.34): قرص للتكبير، نقر مزدوج بين الملاءمة و2.5x حول نقطة النقر، سحب
 * للإزاحة عند التكبير، نقر مفرد لإظهار/إخفاء الأشرطة، وأزرار إغلاق/مشاركة/عارض نظام/حذف (بتأكيد،
 * والتراجع عند المستدعي). الحواف: الأشرطة داخل حواف النظام والقصّ، والصورة وحدها تمتد خلفها. فكّ
 * الصورة خلفي بحد أقصى للبعد فلا تتجمد الواجهة ولا تنفد الذاكرة.
 */
final class AttachmentViewer {

    interface Callbacks {
        void onShare(TaskDb.Attachment att);

        void onOpenExternal(TaskDb.Attachment att);

        /** حذف مؤكد من المستخدم؛ المستدعي يحذف ويعرض تراجعاً. */
        void onDeleteConfirmed(TaskDb.Attachment att);
    }

    private AttachmentViewer() {}

    static void show(
            final BaseActivity activity, final TaskDb.Attachment att, final Callbacks callbacks) {
        final File file = att.localPath == null ? null : new File(att.localPath);
        final Dialog dialog =
                new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(activity);
        root.setLayoutDirection(activity.layoutDir());
        root.setBackgroundColor(Color.BLACK);

        final ZoomImageView image = new ZoomImageView(activity);
        image.setContentDescription(activity.t("صورة") + ": " + att.name);
        root.addView(
                image,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final ProgressBar progress = new ProgressBar(activity);
        FrameLayout.LayoutParams progressLp =
                new FrameLayout.LayoutParams(activity.dp(48), activity.dp(48), Gravity.CENTER);
        root.addView(progress, progressLp);

        final TextView error =
                activity.text("تعذّر عرض هذه الصورة داخل التطبيق.", 14, Color.WHITE, false);
        error.setGravity(Gravity.CENTER);
        error.setPadding(activity.dp(24), activity.dp(12), activity.dp(24), activity.dp(12));
        error.setVisibility(View.GONE);
        FrameLayout.LayoutParams errorLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER);
        root.addView(error, errorLp);

        // الشريط العلوي: إغلاق + اسم الملف
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setLayoutDirection(activity.layoutDir());
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(0xB3000000);
        topBar.setPadding(activity.dp(4), activity.dp(4), activity.dp(12), activity.dp(4));
        Button close = barButton(activity, "✕", Color.WHITE);
        close.setTextSize(18);
        close.setContentDescription(activity.t("إغلاق"));
        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        dialog.dismiss();
                    }
                });
        topBar.addView(close, new LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)));
        TextView title = activity.text(att.name, 14, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setContentDescription(att.name);
        title.setTooltipText(att.name);
        topBar.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams topLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP);
        root.addView(topBar, topLp);

        // الشريط السفلي: مشاركة / عارض نظام / حذف
        LinearLayout bottomBar = new LinearLayout(activity);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setLayoutDirection(activity.layoutDir());
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(0xB3000000);
        bottomBar.setPadding(activity.dp(8), activity.dp(6), activity.dp(8), activity.dp(6));
        Button share = barButton(activity, "مشاركة", Color.WHITE);
        share.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        if (callbacks != null) callbacks.onShare(att);
                    }
                });
        Button external = barButton(activity, "فتح في عارض النظام", Color.WHITE);
        external.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        if (callbacks != null) {
                            callbacks.onOpenExternal(att);
                        }
                    }
                });
        Button delete = barButton(activity, "حذف", 0xFFFF8A80);
        delete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        AttachmentUi.confirmDelete(
                                activity,
                                att,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        dialog.dismiss();
                                        if (callbacks != null) {
                                            callbacks.onDeleteConfirmed(att);
                                        }
                                    }
                                });
                    }
                });
        bottomBar.addView(share, weighted());
        bottomBar.addView(external, weighted());
        bottomBar.addView(delete, weighted());
        FrameLayout.LayoutParams bottomLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM);
        root.addView(bottomBar, bottomLp);

        // نقر مفرد على الصورة يبدّل الأشرطة
        image.setOnSingleTap(
                new Runnable() {
                    @Override
                    public void run() {
                        int visibility =
                                topBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE;
                        topBar.setVisibility(visibility);
                        bottomBar.setVisibility(visibility);
                    }
                });

        // حواف النظام والقصّ: حشوة للأشرطة فقط،
        // والصورة تبقى ملء الشاشة خلفها.
        final int topPad = topBar.getPaddingTop();
        final int bottomPad = bottomBar.getPaddingBottom();
        root.setOnApplyWindowInsetsListener(
                new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                        int top;
                        int bottom;
                        int left;
                        int right;
                        if (Build.VERSION.SDK_INT >= 30) {
                            android.graphics.Insets bars =
                                    insets.getInsets(
                                            WindowInsets.Type.systemBars()
                                                    | WindowInsets.Type.displayCutout());
                            top = bars.top;
                            bottom = bars.bottom;
                            left = bars.left;
                            right = bars.right;
                        } else {
                            top = insets.getSystemWindowInsetTop();
                            bottom = insets.getSystemWindowInsetBottom();
                            left = insets.getSystemWindowInsetLeft();
                            right = insets.getSystemWindowInsetRight();
                        }
                        topBar.setPadding(
                                activity.dp(4) + left,
                                topPad + top,
                                activity.dp(12) + right,
                                topPad);
                        bottomBar.setPadding(
                                activity.dp(8) + left,
                                bottomPad,
                                activity.dp(8) + right,
                                bottomPad + bottom);
                        return insets;
                    }
                });

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setBackgroundDrawableResource(android.R.color.black);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(attrs);
            }
        }
        dialog.show();
        root.requestApplyInsets();

        if (file == null || !file.isFile()) {
            progress.setVisibility(View.GONE);
            error.setVisibility(View.VISIBLE);
            return;
        }
        AttachmentThumbs.runBackground(
                new Runnable() {
                    @Override
                    public void run() {
                        final Bitmap bitmap =
                                AttachmentThumbs.decodeBounded(file, AttachmentLogic.VIEWER_MAX_PX);
                        AttachmentThumbs.postMain(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        progress.setVisibility(View.GONE);
                                        if (bitmap == null) {
                                            error.setVisibility(View.VISIBLE);
                                        } else if (dialog.isShowing()) {
                                            image.setBitmap(bitmap);
                                        }
                                    }
                                });
                    }
                });
    }

    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static Button barButton(BaseActivity activity, String label, int color) {
        Button b = new Button(activity);
        b.setText(I18n.t(activity, label));
        b.setTextColor(color);
        b.setTextSize(14);
        b.setTypeface(activity.appFont(false));
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setMinHeight(activity.dp(48));
        b.setMinimumHeight(activity.dp(48));
        b.setPadding(activity.dp(8), activity.dp(6), activity.dp(8), activity.dp(6));
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    /**
     * صورة قابلة للتكبير بالقرص والنقر المزدوج والسحب. التحويل: مقاس ملاءمة أساسي × zoom + إزاحة،
     * مع تثبيت الإزاحة بحيث لا فراغ حول الصورة المكبرة وتوسيطها إن صغرت عن العرض (AttachmentLogic).
     */
    static final class ZoomImageView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final ScaleGestureDetector scaleDetector;
        private final GestureDetector gestureDetector;
        private Bitmap bitmap;
        private float zoom = AttachmentLogic.MIN_ZOOM;
        private float offsetX;
        private float offsetY;
        private float lastTouchX;
        private float lastTouchY;
        private boolean dragging;
        private Runnable onSingleTap;

        ZoomImageView(BaseActivity activity) {
            super(activity);
            setBackgroundColor(Color.BLACK);
            scaleDetector =
                    new ScaleGestureDetector(
                            activity,
                            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                @Override
                                public boolean onScale(ScaleGestureDetector detector) {
                                    float focusX = detector.getFocusX();
                                    float focusY = detector.getFocusY();
                                    float oldZoom = zoom;
                                    zoom =
                                            AttachmentLogic.clampZoom(
                                                    zoom * detector.getScaleFactor());
                                    float ratio = zoom / oldZoom;
                                    offsetX = focusX - (focusX - offsetX) * ratio;
                                    offsetY = focusY - (focusY - offsetY) * ratio;
                                    clampOffsets();
                                    invalidate();
                                    return true;
                                }
                            });
            gestureDetector =
                    new GestureDetector(
                            activity,
                            new GestureDetector.SimpleOnGestureListener() {
                                @Override
                                public boolean onDoubleTap(MotionEvent e) {
                                    toggleZoom(e.getX(), e.getY());
                                    return true;
                                }

                                @Override
                                public boolean onSingleTapConfirmed(MotionEvent e) {
                                    if (onSingleTap != null) {
                                        onSingleTap.run();
                                    }
                                    return true;
                                }
                            });
        }

        void setOnSingleTap(Runnable runnable) {
            onSingleTap = runnable;
        }

        void setBitmap(Bitmap value) {
            bitmap = value;
            zoom = AttachmentLogic.MIN_ZOOM;
            clampOffsets();
            invalidate();
        }

        private float fitScale() {
            if (bitmap == null || getWidth() == 0 || getHeight() == 0) {
                return 1f;
            }
            return Math.min(
                    (float) getWidth() / bitmap.getWidth(),
                    (float) getHeight() / bitmap.getHeight());
        }

        private float scaledWidth() {
            return bitmap == null ? 0 : bitmap.getWidth() * fitScale() * zoom;
        }

        private float scaledHeight() {
            return bitmap == null ? 0 : bitmap.getHeight() * fitScale() * zoom;
        }

        private void clampOffsets() {
            offsetX = AttachmentLogic.clampPan(offsetX, scaledWidth(), getWidth());
            offsetY = AttachmentLogic.clampPan(offsetY, scaledHeight(), getHeight());
        }

        private void toggleZoom(float focusX, float focusY) {
            float oldZoom = zoom;
            zoom =
                    zoom > AttachmentLogic.MIN_ZOOM + 0.01f
                            ? AttachmentLogic.MIN_ZOOM
                            : AttachmentLogic.DOUBLE_TAP_ZOOM;
            float ratio = zoom / oldZoom;
            offsetX = focusX - (focusX - offsetX) * ratio;
            offsetY = focusY - (focusY - offsetY) * ratio;
            clampOffsets();
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            clampOffsets();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (bitmap == null) return false;
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    dragging = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (dragging
                            && !scaleDetector.isInProgress()
                            && event.getPointerCount() == 1
                            && zoom > AttachmentLogic.MIN_ZOOM) {
                        offsetX += event.getX() - lastTouchX;
                        offsetY += event.getY() - lastTouchY;
                        clampOffsets();
                        invalidate();
                    }
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
                default:
                    break;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap == null) return;
            RectF dest =
                    new RectF(offsetX, offsetY, offsetX + scaledWidth(), offsetY + scaledHeight());
            canvas.drawBitmap(bitmap, null, dest, paint);
        }
    }
}
