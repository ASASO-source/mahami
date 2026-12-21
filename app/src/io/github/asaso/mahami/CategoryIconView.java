package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * أيقونة تصنيف/مشروع مرسومة برمجياً (0.6.28، مسار 3؛ صُقّلت 0.6.31 ثم 0.6.32: خط outline نحيف بارز
 * بلا تعبئة ممتلئة، تباين حبر ٤٫٥:١، ومربع مستقل بحواف ناعمة): خطوط Canvas بسماكة موحدة رفيعة
 * ونهايات مستديرة على شبكة ٢٤، بلا emoji وبلا موارد صور وبلا نص وبلا أي تعبئة لجسم الأيقونة (النقاط
 * وحدها نقاط صغيرة بوزن الخط). تحل محل رمز المجلد النصي في بطاقة المهمة والرقائق والدرج والتنظيم،
 * بشكل موحد عبر الأجهزة والخطوط (emoji يختلف رسمه وحجمه من جهاز لآخر).
 *
 * <p>العقد مع المضيف: - مربعة دائماً؛ المضيف يحدد الحجم بالتخطيط (شارة بطاقة ~36dp، رقاقة/درج
 * ~28dp، خلية منتقٍ 44dp هدف لمس). - setStyle(resolved, surfaceArgb) أو setIconKey/setColorArgb +
 * setSurfaceArgb؛ الخلفية الخفيفة والحبر المقروء يُشتقان من CategoryIconLogic فلا يحسبهما كل موضع
 * وحده. - وصف المحتوى مسؤولية المضيف (اسم التصنيف مترجماً)؛ الأيقونة زخرفية بجانب اسم ظاهر عادة،
 * فلا تكرر نطقه. - لا حالة تفاعل داخلية: النقر/الاختيار عند المضيف، وsetSelected ترسم حلقة فقط
 * لخلايا المنتقي. كل الدوال على خيط الواجهة.
 */
public class CategoryIconView extends View {

    public static final int SHAPE_ROUNDED_SQUARE = 0;
    public static final int SHAPE_CIRCLE = 1;

    /** بلا خلفية: الأيقونة وحدها (داخل رقاقة ملوّنة أصلاً). */
    public static final int SHAPE_NONE = 2;

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    private String iconKey = CategoryIconLogic.ICON_GENERAL;
    private int colorArgb = CategoryIconLogic.colorArgb("teal");
    private int surfaceArgb = 0xFF1F2937;
    private int shape = SHAPE_ROUNDED_SQUARE;
    private boolean selected;

    /** انكماش المربع داخل حدود العرض (فراغ بين خلايا المنتقي). */
    private float tileInsetFraction;

    public CategoryIconView(Context context) {
        super(context);
        init();
    }

    public CategoryIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** تطبيق نتيجة CategoryIconLogic.resolve دفعة واحدة. */
    public void setStyle(CategoryIconLogic.Resolved resolved, int surface) {
        if (resolved != null) {
            iconKey = CategoryIconLogic.drawableIconKey(resolved.iconKey);
            if (resolved.colorArgb != 0) colorArgb = resolved.colorArgb;
        }
        surfaceArgb = surface;
        invalidate();
    }

    public void setIconKey(String key) {
        iconKey = CategoryIconLogic.drawableIconKey(key);
        invalidate();
    }

    public String iconKey() {
        return iconKey;
    }

    public void setColorArgb(int argb) {
        if (argb != 0) colorArgb = argb;
        invalidate();
    }

    /** سطح البطاقة/الرقاقة الحالي لاشتقاق الخلفية الخفيفة. */
    public void setSurfaceArgb(int argb) {
        surfaceArgb = argb;
        invalidate();
    }

    public void setShape(int shape) {
        this.shape = shape == SHAPE_CIRCLE || shape == SHAPE_NONE ? shape : SHAPE_ROUNDED_SQUARE;
        invalidate();
    }

    /**
     * انكماش مربع الخلفية/الإطار داخل حدود العرض بنسبة من الضلع (0 = ملء كامل كمواضع العرض؛ المنتقي
     * يمرر TILE_INSET_FRACTION فتنفصل المربعات بفراغ واضح مع بقاء هدف اللمس كاملاً). لا يغيّر
     * القياس/الموضع.
     */
    public void setTileInsetFraction(float fraction) {
        tileInsetFraction = Math.max(0f, Math.min(0.2f, fraction));
        invalidate();
    }

    /** إطار اختيار قوي لخلايا المنتقي (لا يغيّر الحجم/الموضع). */
    public void setSelectedRing(boolean selected) {
        if (this.selected != selected) {
            this.selected = selected;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int fallback = Math.round(36 * getResources().getDisplayMetrics().density);
        int width = resolveSize(fallback, widthSpec);
        int height = resolveSize(fallback, heightSpec);
        int side = Math.min(width, height);
        setMeasuredDimension(side, side);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side = Math.min(getWidth(), getHeight());
        if (side <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        // حدود المربع/الدائرة الفعلية بعد انكماش خلية المنتقي
        float inset = side * tileInsetFraction;
        float tile = side - inset * 2f;
        float left = (getWidth() - tile) / 2f;
        float top = (getHeight() - tile) / 2f;
        float radius = tile * CategoryIconLogic.TILE_CORNER_FRACTION;

        int ink = CategoryIconLogic.readableInkArgb(colorArgb, surfaceArgb);
        if (shape != SHAPE_NONE) {
            fillPaint.setColor(CategoryIconLogic.tileBackgroundArgb(colorArgb, surfaceArgb));
            if (shape == SHAPE_CIRCLE) {
                canvas.drawCircle(left + tile / 2f, top + tile / 2f, tile / 2f, fillPaint);
            } else {
                rect.set(left, top, left + tile, top + tile);
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
                if (!selected) {
                    // حدّ شعري خفيف يعرّف المربع المستقل عن
                    // السطح دون منافسة خط الأيقونة النحيف؛
                    // الإطار القوي يحل محله عند الاختيار
                    float hairline = Math.max(1f, density * 0.75f);
                    strokePaint.setColor(BackgroundLogic.mix(ink, surfaceArgb, 72));
                    strokePaint.setStrokeWidth(hairline);
                    float hi = hairline / 2f;
                    rect.set(left + hi, top + hi, left + tile - hi, top + tile - hi);
                    canvas.drawRoundRect(rect, radius, radius, strokePaint);
                }
            }
        }
        if (selected) {
            // إطار نشط قوي واضح بلون الحبر المقروء؛ بقية
            // الخيارات تبقى بكامل وضوحها (لا تعتيم/طمس)
            float frameWidth = CategoryIconLogic.selectedFrameWidthPx(tile, density);
            strokePaint.setColor(ink);
            strokePaint.setStrokeWidth(frameWidth);
            float fi = frameWidth / 2f;
            if (shape == SHAPE_CIRCLE) {
                canvas.drawCircle(left + tile / 2f, top + tile / 2f, tile / 2f - fi, strokePaint);
            } else {
                rect.set(left + fi, top + fi, left + tile - fi, top + tile - fi);
                canvas.drawRoundRect(rect, radius, radius, strokePaint);
            }
        }

        // صندوق الأيقونة: حشوة أكبر فوق خلفية حتى لا تلتصق
        // الخطوط بالحافة، وأصغر بلا خلفية لملء الرقاقة.
        float box = CategoryIconLogic.iconBoxPx(tile, shape != SHAPE_NONE);
        float pad = (tile - box) / 2f;
        float unit = box / 24f;
        strokePaint.setColor(ink);
        // سماكة موحدة رفيعة لكل الأيقونات (0.6.32: ١٫٠٥ وحدة
        // شبكة) يعوّضها تباين حبر ٤٫٥:١ وصندوق أكبر، فتبدو
        // outline بارزة لا ممتلئة في المنتقي والشارة معاً
        strokePaint.setStrokeWidth(CategoryIconLogic.strokeWidthPx(box));
        fillPaint.setColor(ink);
        canvas.save();
        canvas.translate(left + pad, top + pad);
        canvas.scale(unit, unit);
        drawIcon(canvas);
        canvas.restore();
    }

    // ---- أدوات رسم على شبكة ٢٤ (إحداثيات منطقية) ----

    private void line(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, strokePaint);
    }

    private void circle(Canvas c, float cx, float cy, float r) {
        c.drawCircle(cx, cy, r, strokePaint);
    }

    private void dot(Canvas c, float cx, float cy) {
        // نقطة صغيرة ثابتة الوزن (لا كتلة ممتلئة): نصف قطرها
        // من المنطق بوحدات الشبكة، وهي التعبئة الوحيدة في
        // جسم أي أيقونة
        c.drawCircle(cx, cy, CategoryIconLogic.DOT_RADIUS_UNITS, fillPaint);
    }

    private void roundRect(Canvas c, float l, float t, float r, float b, float radius) {
        rect.set(l, t, r, b);
        c.drawRoundRect(rect, radius, radius, strokePaint);
    }

    private void arc(Canvas c, float l, float t, float r, float b, float start, float sweep) {
        rect.set(l, t, r, b);
        c.drawArc(rect, start, sweep, false, strokePaint);
    }

    private void poly(Canvas c, boolean close, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) {
            path.lineTo(points[i], points[i + 1]);
        }
        if (close) path.close();
        c.drawPath(path, strokePaint);
    }

    private void drawIcon(Canvas c) {
        String icon = iconKey;
        if (CategoryIconLogic.ICON_FOLDER.equals(icon)) {
            poly(c, false, 3, 7, 3, 18.5f, 21, 18.5f, 21, 8.5f, 11, 8.5f, 9, 6, 4.5f, 6);
            line(c, 3, 7, 4.5f, 6);
        } else if (CategoryIconLogic.ICON_EDUCATION.equals(icon)) {
            // كتاب مفتوح
            poly(c, false, 12, 6.5f, 9.5f, 5, 5, 5, 5, 18, 9.5f, 18, 12, 19.5f);
            poly(c, false, 12, 6.5f, 14.5f, 5, 19, 5, 19, 18, 14.5f, 18, 12, 19.5f);
            line(c, 12, 6.5f, 12, 19.5f);
        } else if (CategoryIconLogic.ICON_MEDICAL.equals(icon)) {
            circle(c, 12, 12, 8.5f);
            line(c, 12, 8, 12, 16);
            line(c, 8, 12, 16, 12);
        } else if (CategoryIconLogic.ICON_WORK.equals(icon)) {
            roundRect(c, 3.5f, 8, 20.5f, 19, 2);
            poly(c, false, 9, 8, 9, 6, 15, 6, 15, 8);
            line(c, 3.5f, 13, 20.5f, 13);
        } else if (CategoryIconLogic.ICON_FINANCE.equals(icon)) {
            roundRect(c, 3.5f, 6.5f, 20.5f, 18, 2.5f);
            line(c, 3.5f, 10.5f, 20.5f, 10.5f);
            dot(c, 16.5f, 14.5f);
        } else if (CategoryIconLogic.ICON_CODE.equals(icon)) {
            poly(c, false, 8.5f, 7, 4.5f, 12, 8.5f, 17);
            poly(c, false, 15.5f, 7, 19.5f, 12, 15.5f, 17);
            line(c, 13.5f, 5.5f, 10.5f, 18.5f);
        } else if (CategoryIconLogic.ICON_PERSONAL.equals(icon)) {
            circle(c, 12, 8.5f, 3.8f);
            arc(c, 5, 14, 19, 26, 180, 180);
        } else if (CategoryIconLogic.ICON_HEALTH.equals(icon)) {
            // قلب outline وحده: خط النبض الداخلي كان يجعله
            // يبدو ممتلئاً في الأحجام الصغيرة
            path.reset();
            path.moveTo(12, 19.5f);
            path.cubicTo(5, 15, 4, 11.5f, 4.5f, 8.5f);
            path.cubicTo(5, 5.5f, 8.5f, 4.5f, 12, 8);
            path.cubicTo(15.5f, 4.5f, 19, 5.5f, 19.5f, 8.5f);
            path.cubicTo(20, 11.5f, 19, 15, 12, 19.5f);
            c.drawPath(path, strokePaint);
        } else if (CategoryIconLogic.ICON_HOME.equals(icon)) {
            poly(c, false, 4, 11, 12, 4, 20, 11);
            poly(c, false, 6, 9.5f, 6, 20, 18, 20, 18, 9.5f);
            poly(c, false, 10, 20, 10, 15, 14, 15, 14, 20);
        } else if (CategoryIconLogic.ICON_TRAVEL.equals(icon)) {
            // طائرة ورقية (خطية أوضح من طائرة ممتلئة بحجم صغير)
            poly(c, true, 20.5f, 3.5f, 3.5f, 11, 10, 13.5f, 12.5f, 20.5f);
            line(c, 20.5f, 3.5f, 10, 13.5f);
        } else if (CategoryIconLogic.ICON_SHOPPING.equals(icon)) {
            poly(c, false, 5.5f, 8, 18.5f, 8, 17.5f, 20, 6.5f, 20, 5.5f, 8);
            arc(c, 8.5f, 4, 15.5f, 11, 180, 180);
        } else if (CategoryIconLogic.ICON_SPORT.equals(icon)) {
            line(c, 7.5f, 12, 16.5f, 12);
            line(c, 5, 9, 5, 15);
            line(c, 7.5f, 7.5f, 7.5f, 16.5f);
            line(c, 16.5f, 7.5f, 16.5f, 16.5f);
            line(c, 19, 9, 19, 15);
        } else if (CategoryIconLogic.ICON_FAMILY.equals(icon)) {
            circle(c, 9, 9, 3.4f);
            arc(c, 3, 14.5f, 15, 25, 180, 180);
            circle(c, 16.5f, 10, 2.7f);
            arc(c, 13.5f, 14.5f, 21.5f, 24, 180, 150);
        } else if (CategoryIconLogic.ICON_FOOD.equals(icon)) {
            poly(c, false, 7, 3.5f, 7, 9, 10, 9, 10, 3.5f);
            line(c, 8.5f, 9, 8.5f, 20.5f);
            poly(c, false, 16.5f, 3.5f, 14.5f, 8, 14.5f, 11, 16.5f, 11);
            line(c, 16.5f, 3.5f, 16.5f, 20.5f);
        } else if (CategoryIconLogic.ICON_CAR.equals(icon)) {
            poly(c, false, 4, 16, 5.5f, 10, 8, 6.5f, 16, 6.5f, 18.5f, 10, 20, 16);
            line(c, 3.5f, 16, 20.5f, 16);
            circle(c, 7.5f, 18, 1.9f);
            circle(c, 16.5f, 18, 1.9f);
        } else if (CategoryIconLogic.ICON_CALENDAR.equals(icon)) {
            roundRect(c, 4, 5.5f, 20, 20, 2);
            line(c, 4, 10, 20, 10);
            line(c, 8, 3.5f, 8, 7.5f);
            line(c, 16, 3.5f, 16, 7.5f);
            dot(c, 8.5f, 14);
            dot(c, 12, 14);
            dot(c, 15.5f, 14);
        } else if (CategoryIconLogic.ICON_STAR.equals(icon)) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double angle = -Math.PI / 2 + i * Math.PI / 5;
                float radius = i % 2 == 0 ? 8.5f : 3.6f;
                float x = 12 + radius * (float) Math.cos(angle);
                float y = 12.5f + radius * (float) Math.sin(angle);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, strokePaint);
        } else if (CategoryIconLogic.ICON_IDEA.equals(icon)) {
            circle(c, 12, 10, 6);
            line(c, 9.5f, 17.5f, 14.5f, 17.5f);
            line(c, 10.5f, 20.5f, 13.5f, 20.5f);
        } else if (CategoryIconLogic.ICON_MUSIC.equals(icon)) {
            poly(c, false, 9.5f, 18, 9.5f, 6, 18, 4, 18, 16);
            circle(c, 6.8f, 18, 2.7f);
            circle(c, 15.3f, 16, 2.7f);
        } else if (CategoryIconLogic.ICON_NATURE.equals(icon)) {
            path.reset();
            path.moveTo(19.5f, 4.5f);
            path.cubicTo(11, 4.5f, 5.5f, 9, 5, 16);
            path.cubicTo(4.8f, 18.5f, 6, 19.5f, 8.5f, 19.2f);
            path.cubicTo(15, 18.5f, 19.5f, 13, 19.5f, 4.5f);
            c.drawPath(path, strokePaint);
            poly(c, false, 5, 19.5f, 10, 14, 15.5f, 8.5f);
        } else if (CategoryIconLogic.ICON_DOCUMENT.equals(icon)) {
            poly(c, false, 7, 3.5f, 14, 3.5f, 18, 7.5f, 18, 20.5f, 7, 20.5f, 7, 3.5f);
            poly(c, false, 14, 3.5f, 14, 7.5f, 18, 7.5f);
            line(c, 9.5f, 12.5f, 15.5f, 12.5f);
            line(c, 9.5f, 16, 15.5f, 16);
        } else {
            // عام: وسم (tag) — الافتراضي والبديل لأي مفتاح مجهول
            poly(c, true, 4, 4, 12.5f, 4, 20, 11.5f, 12.5f, 20, 4, 11.5f);
            dot(c, 8.5f, 8.5f);
        }
    }
}
