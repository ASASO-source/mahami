package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * منتقي ألوان بصري باللمس (6.10-beta): مربع تشبّع/سطوع كبير (أفقياً من الأبيض للمشبع، عمودياً من
 * الساطع للأسود) وتحته شريط درجات لونية كامل، يُرسمان بـCanvas ويُسحبان بالإصبع مباشرة فلا تخمين
 * ولا منزلقات قنوات. الحالة الداخلية كسور HSV دقيقة لا قيماً مقربة، فالسحب سلس بلا قفزات، والإشعار
 * يخرج فقط عند تغيّر قيمة ARGB فعلاً.
 *
 * <p>التدرّجات فيزيائية الاتجاه دائماً (تشبع ودرجة من اليسار لليمين) كما في منتقيات الألوان
 * المعتادة، فيعمل العرض نفسه في RTL وLTR، ولا نص فيه فلا يتأثر بحجم الخط. قناة الألفا من setColor
 * تُحفظ كما هي ولا تُحرَّر هنا. أهداف اللمس: المربع كاملاً وشريط الدرجات بارتفاع لمس نحو 50dp. لوحة
 * المفاتيح: الأسهم للتشبع/السطوع وPageUp/PageDown للدرجة.
 */
public class ColorPickerView extends View {

    /** إشعار تغيّر اللون بلمس/سحب/لوحة مفاتيح المستخدم فقط. */
    public interface OnColorChangedListener {
        void onColorChanged(int color);
    }

    private static final int DEFAULT_COLOR = 0xFF2DD4BF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF svRect = new RectF();
    private final RectF hueRect = new RectF();
    private final Path clipPath = new Path();

    private float hue; // 0..360
    private float saturation; // 0..1
    private float value; // 0..1 (السطوع)
    private int alpha = 255;
    private int color = DEFAULT_COLOR;

    private int frameColor = 0xFF9CA3AF;
    private int accentColor = 0xFF0F766E;
    private OnColorChangedListener listener;

    private LinearGradient whiteGradient;
    private LinearGradient blackGradient;
    private LinearGradient hueGradient;

    private boolean draggingHue;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    public ColorPickerView(Context context) {
        super(context);
        init();
    }

    public ColorPickerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setFocusable(true);
        setClickable(true);
        applyColor(DEFAULT_COLOR, false);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ---------- الواجهة العامة ----------

    public void setOnColorChangedListener(OnColorChangedListener listener) {
        this.listener = listener;
    }

    /**
     * ضبط اللون برمجياً دون إشعار المستمع (حتى لا تدور حلقة تحديث). عند رمادي/أسود تُحفظ الدرجة
     * السابقة داخلياً فلا يقفز مربع الألوان، وقيمة getColor تعود كما أُدخلت حرفياً.
     */
    public void setColor(int newColor) {
        applyColor(newColor, false);
    }

    /** مثل setColor مع خيار إشعار المستمع إن تغيّرت القيمة. */
    public void setColor(int newColor, boolean notify) {
        applyColor(newColor, notify);
    }

    public int getColor() {
        return color;
    }

    /** الدرجة اللونية الحالية 0..360. */
    public float getHue() {
        return hue;
    }

    /** التشبع الحالي 0..1. */
    public float getSaturation() {
        return saturation;
    }

    /** السطوع الحالي 0..1. */
    public float getBrightness() {
        return value;
    }

    /** لون إطار المربع والشريط (من لوحة ثيم المضيف). */
    public void setFrameColor(int frameColor) {
        this.frameColor = frameColor;
        invalidate();
    }

    /** لون حلقة التركيز عند التنقل بلوحة المفاتيح. */
    public void setAccentColor(int accentColor) {
        this.accentColor = accentColor;
        invalidate();
    }

    private void applyColor(int newColor, boolean notify) {
        float[] hsv = ClockColorLogic.rgbToHsv(newColor);
        alpha = ClockColorLogic.alpha(newColor);
        // رمادي: درجته اصطلاحية صفر، فأبقِ درجتنا حتى يبقى
        // المربع ملوّناً وجاهزاً؛ أسود: أبقِ التشبع أيضاً.
        if (hsv[1] > 0.001f) hue = hsv[0];
        if (hsv[2] > 0.001f) saturation = hsv[1];
        value = hsv[2];
        boolean changed = newColor != color;
        color = newColor;
        invalidate();
        if (notify && changed && listener != null) {
            listener.onColorChanged(color);
        }
    }

    /** إعادة حساب اللون من HSV بعد لمس/مفتاح وإشعار عند تغيّره. */
    private void commitHsv() {
        int newColor = ClockColorLogic.hsvToArgb(alpha, hue, saturation, value);
        boolean changed = newColor != color;
        color = newColor;
        invalidate();
        if (changed && listener != null) {
            listener.onColorChanged(color);
        }
    }

    // ---------- القياس والهندسة ----------

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredWidth = dp(320);
        int width = resolveSize(desiredWidth, widthMeasureSpec);
        int widthDp = Math.round(width / getResources().getDisplayMetrics().density);
        int svHeightDp = Math.max(170, Math.min(250, Math.round(widthDp * 0.68f)));
        int desiredHeight =
                dp(17 + svHeightDp + 16 + 36 + 8) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(width, resolveSize(desiredHeight, heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float inset = dp(17);
        float hueHeight = dp(36);
        float hueBottom = h - getPaddingBottom() - dp(8);
        hueRect.set(
                getPaddingLeft() + inset,
                hueBottom - hueHeight,
                w - getPaddingRight() - inset,
                hueBottom);
        svRect.set(
                getPaddingLeft() + inset,
                getPaddingTop() + inset,
                w - getPaddingRight() - inset,
                hueRect.top - dp(16));
        if (svRect.width() <= 0 || svRect.height() <= 0 || hueRect.width() <= 0) {
            whiteGradient = null;
            blackGradient = null;
            hueGradient = null;
            return;
        }
        whiteGradient =
                new LinearGradient(
                        svRect.left,
                        0,
                        svRect.right,
                        0,
                        0xFFFFFFFF,
                        0x00FFFFFF,
                        Shader.TileMode.CLAMP);
        blackGradient =
                new LinearGradient(
                        0,
                        svRect.top,
                        0,
                        svRect.bottom,
                        0x00000000,
                        0xFF000000,
                        Shader.TileMode.CLAMP);
        int[] hueStops = new int[13];
        float[] huePositions = new float[13];
        for (int i = 0; i < 13; i++) {
            hueStops[i] = ClockColorLogic.hsvToRgb(i * 30f, 1f, 1f);
            huePositions[i] = i / 12f;
        }
        hueGradient =
                new LinearGradient(
                        hueRect.left,
                        0,
                        hueRect.right,
                        0,
                        hueStops,
                        huePositions,
                        Shader.TileMode.CLAMP);
    }

    // ---------- الرسم ----------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (whiteGradient == null) return;
        float corner = dp(14);

        // مربع التشبع/السطوع: قاعدة الدرجة الصافية، ثم أبيض
        // يتلاشى أفقياً، ثم أسود يتكثف عمودياً = مستوى SV كامل.
        clipPath.reset();
        clipPath.addRoundRect(svRect, corner, corner, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(ClockColorLogic.hsvToRgb(hue, 1f, 1f));
        canvas.drawRect(svRect, paint);
        paint.setShader(whiteGradient);
        canvas.drawRect(svRect, paint);
        paint.setShader(blackGradient);
        canvas.drawRect(svRect, paint);
        paint.setShader(null);
        canvas.restore();
        drawFrame(canvas, svRect, corner);

        // شريط الدرجات اللونية
        float hueCorner = hueRect.height() / 2f;
        clipPath.reset();
        clipPath.addRoundRect(hueRect, hueCorner, hueCorner, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(hueGradient);
        canvas.drawRect(hueRect, paint);
        paint.setShader(null);
        canvas.restore();
        drawFrame(canvas, hueRect, hueCorner);

        // المؤشران: حلقة بيضاء وحدّ داكن حتى يُريا فوق أي لون
        float svX = svRect.left + saturation * svRect.width();
        float svY = svRect.top + (1f - value) * svRect.height();
        drawThumb(canvas, svX, svY, dp(14), ClockColorLogic.withAlpha(color, 255));
        float hueX = hueRect.left + (hue / 360f) * hueRect.width();
        drawThumb(canvas, hueX, hueRect.centerY(), dp(15), ClockColorLogic.hsvToRgb(hue, 1f, 1f));

        if (isFocused()) {
            RectF focus = new RectF(dp(2), dp(2), getWidth() - dp(2), getHeight() - dp(2));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(accentColor);
            canvas.drawRoundRect(focus, corner, corner, paint);
        }
    }

    private void drawFrame(Canvas canvas, RectF rect, float corner) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(frameColor);
        canvas.drawRoundRect(rect, corner, corner, paint);
    }

    private void drawThumb(Canvas canvas, float cx, float cy, float radius, int fill) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55000000);
        canvas.drawCircle(cx, cy + dp(2), radius + dp(1), paint);
        paint.setColor(fill);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(cx, cy, radius - dp(1.5f), paint);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(0xAA000000);
        canvas.drawCircle(cx, cy, radius, paint);
    }

    // ---------- اللمس والسحب ----------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || whiteGradient == null) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                {
                    activePointerId = event.getPointerId(0);
                    // منتصف الفجوة حدّ فاصل: فوقه مربع، تحته شريط
                    float boundary = (svRect.bottom + hueRect.top) / 2f;
                    draggingHue = event.getY() >= boundary;
                    ViewParent parent = getParent();
                    if (parent != null) {
                        parent.requestDisallowInterceptTouchEvent(true);
                    }
                    updateFromTouch(event.getX(), event.getY());
                    return true;
                }
            case MotionEvent.ACTION_MOVE:
                {
                    int index = event.findPointerIndex(activePointerId);
                    if (index >= 0) {
                        updateFromTouch(event.getX(index), event.getY(index));
                    }
                    return true;
                }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                {
                    if (event.getPointerId(event.getActionIndex()) == activePointerId) {
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                        releaseParentIntercept();
                        performClick();
                    }
                    return true;
                }
            case MotionEvent.ACTION_CANCEL:
                {
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    releaseParentIntercept();
                    return true;
                }
            default:
                return super.onTouchEvent(event);
        }
    }

    private void releaseParentIntercept() {
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(false);
        }
    }

    /** قصّ الإحداثيات لحدود المنطقة فيلتصق المؤشر بالحافة بسلاسة. */
    private void updateFromTouch(float x, float y) {
        if (draggingHue) {
            float fraction = (x - hueRect.left) / hueRect.width();
            hue = ClockColorLogic.clampFraction(fraction) * 360f;
            if (hue >= 360f) hue = 0f;
        } else {
            saturation = ClockColorLogic.clampFraction((x - svRect.left) / svRect.width());
            value = 1f - ClockColorLogic.clampFraction((y - svRect.top) / svRect.height());
        }
        commitHsv();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    // ---------- لوحة المفاتيح ----------

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        float step = event.isShiftPressed() ? 0.1f : 0.02f;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                saturation = ClockColorLogic.clampFraction(saturation - step);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                saturation = ClockColorLogic.clampFraction(saturation + step);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                value = ClockColorLogic.clampFraction(value + step);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                value = ClockColorLogic.clampFraction(value - step);
                break;
            case KeyEvent.KEYCODE_PAGE_UP:
                hue = ClockColorLogic.normalizeHue(hue + 6f);
                break;
            case KeyEvent.KEYCODE_PAGE_DOWN:
                hue = ClockColorLogic.normalizeHue(hue - 6f);
                break;
            default:
                return super.onKeyDown(keyCode, event);
        }
        commitHsv();
        return true;
    }
}
