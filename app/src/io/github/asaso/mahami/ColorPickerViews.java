package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** مربع تشبع/سطوع منتقي الألوان: لمس وسحب يختاران الدرجة. */
final class ColorSquareView extends View {
    interface Listener {
        void onColor(int color);
    }

    private final float[] hsv;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;

    ColorSquareView(Context context, float[] hsv) {
        super(context);
        this.hsv = hsv.clone();
    }

    void setOnColor(Listener listener) {
        this.listener = listener;
    }

    void setHue(float hue) {
        hsv[0] = hue;
        invalidate();
        emit();
    }

    void setHsv(float[] value) {
        System.arraycopy(value, 0, hsv, 0, 3);
        invalidate();
    }

    private void emit() {
        if (listener != null) listener.onColor(Color.HSVToColor(hsv));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float[] full = {hsv[0], 1f, 1f};
        paint.setShader(
                new LinearGradient(
                        0, 0, w, 0, Color.WHITE, Color.HSVToColor(full), Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(
                new LinearGradient(
                        0, 0, 0, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        float x = hsv[1] * w;
        float y = (1f - hsv[2]) * h;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4f);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y, 22f, paint);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(2f);
        canvas.drawCircle(x, y, 26f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN
                || event.getAction() == MotionEvent.ACTION_MOVE) {
            hsv[1] = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
            hsv[2] = 1f - Math.max(0f, Math.min(1f, event.getY() / Math.max(1, getHeight())));
            invalidate();
            emit();
            return true;
        }
        return super.onTouchEvent(event);
    }
}

/** شريط درجات لونية: لمس وسحب يغيّران Hue. */
final class HueBarView extends View {
    interface Listener {
        void onHue(float hue);
    }

    private float hue;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;

    HueBarView(Context context, float hue) {
        super(context);
        this.hue = hue;
    }

    void setOnHue(Listener listener) {
        this.listener = listener;
    }

    void setHue(float value) {
        hue = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int[] colors = new int[7];
        for (int i = 0; i < 7; i++) {
            colors[i] = Color.HSVToColor(new float[] {i * 60f, 1f, 1f});
        }
        paint.setShader(new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, w, h, h / 2f, h / 2f, paint);
        paint.setShader(null);
        float x = hue / 360f * w;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5f);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, h / 2f, h / 2f - 4f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN
                || event.getAction() == MotionEvent.ACTION_MOVE) {
            hue = Math.max(0f, Math.min(360f, event.getX() / Math.max(1, getWidth()) * 360f));
            invalidate();
            if (listener != null) listener.onHue(hue);
            return true;
        }
        return super.onTouchEvent(event);
    }
}
