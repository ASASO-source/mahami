package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * عرض ساعة مؤقّت التركيز (6.9-beta): ثلاثة عشر شكلاً (حلقة كلاسيكية/أرقام كبيرة/شريط قوسي/عدّاد
 * مبسّط من 6.8، وحلقة مزدوجة/قوس عريض/عدّاد رقمي ضخم/ساعة رملية/نبض وموجة/قطاع زاوي/رقمية
 * صناعية/خطي أفقي وعمودي)، كل شكل بملف إعدادات مستقل من ClockDisplayLogic (حجم ونسبة وسُمك وأطراف
 * واستدارة ومسافة ومؤشر وأرقام أحادية العرض وثوانٍ جانبية/مدمجة/مخفية وحركة وسرعتها). لا منطق مؤقّت
 * هنا: الشاشة تمرّر الحالة عبر setTimerState ومرحلة اللون عبر setColorPhase، والألوان من بروفيل لون
 * الشكل نفسه (ClockStore) لا من ثيم التطبيق، والعرض يستكمل بين التحديثات من مرساة زمنية حتى تبقى
 * الحركة السلسة سلسة ولو حدّثت الشاشة مرة بالثانية.
 *
 * <p>دلالة الجولات: round عدد الجولات المكتملة (0..totalRounds). يعمل فوق الخلفيات والتعتيم
 * بقرص/لوحة قراءة شبه معتمة بعتمة قابلة للضبط لا تحجب الخلفية كلياً، ويقيس نفسه ويرسم بلا قص في
 * RTL/LTR وخط كبير (الهندسة مقيّدة في computeLayout)، وله وصف محتوى لإمكانية الوصول بالنص الكامل
 * دائماً يتحدث عند تغيّر الثانية المعروضة. إعادة الرسم الذاتية محدودة: أثناء الجريان فقط، وتتوقف
 * عند الإيقاف أو الإخفاء أو الفصل.
 */
public class TimerClockView extends View {

    private ClockDisplayLogic.Settings settings = ClockDisplayLogic.defaults();

    // بروفيل لون الشكل الحالي: مصدر الألوان الوحيد (تقدّم
    // لكل مرحلة/مسار/حدود/أرقام/نصوص/مؤشر/طبقة تباين/
    // تدرّج/توهّج)، يُحمَّل من ClockStore عند كل إعادة قراءة
    // للإعدادات فلكل شكل ألوانه المستقلة عن الثيم العام.
    private ClockColorLogic.Profile colors =
            ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING);
    private int colorPhase = ClockColorLogic.PHASE_FOCUS;

    private String phaseLabel = "";
    private long remainingMs;
    private long totalMs;
    private long elapsedMs;
    private boolean running;
    private int completedRounds;
    private int totalRounds;

    // مرساة الاستكمال: آخر حالة موثوقة ووقتها على ساعة النظام الرتيبة
    private long anchorAtMs;
    private long anchorRemainingMs;
    private long anchorElapsedMs;

    private boolean attached;
    private boolean frameScheduled;
    private String lastContentDescription = "";

    // حالة رسم الإطار الحالي (تُحسب في onDraw وتقرأها دوال الأشكال)
    private ClockDisplayLogic.Layout layout;
    private float fraction;
    private float secondsFraction;
    private ClockDisplayLogic.TimeParts parts;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();
    private final Path path = new Path();

    private static Typeface fontRegular;
    private static Typeface fontBold;
    private static boolean fontTried;
    private static final Typeface[][] digitFonts =
            new Typeface[ClockDisplayLogic.DIGIT_STYLE_COUNT][ClockDisplayLogic.WEIGHT_COUNT];

    private final Runnable frameRunnable =
            new Runnable() {
                @Override
                public void run() {
                    frameScheduled = false;
                    if (running && attached && getVisibility() == VISIBLE) {
                        invalidate();
                    }
                }
            };

    public TimerClockView(Context context) {
        super(context);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        reloadClockPrefs();
        updateContentDescription(true);
    }

    /**
     * حالة المؤقّت الحالية. phaseLabel مترجمة جاهزة من الشاشة، وround جولات مكتملة. أثناء الجريان
     * تُرسى القيم على SystemClock.elapsedRealtime فيستكمل العرض بين تحديثات الشاشة دون أن يسبق
     * الانتهاء أو يتجاوز الصفر.
     */
    public void setTimerState(
            String phaseLabel,
            long remainingMs,
            long totalMs,
            long elapsedMs,
            boolean running,
            int round,
            int totalRounds) {
        this.phaseLabel = phaseLabel == null ? "" : phaseLabel;
        this.remainingMs = Math.max(0L, remainingMs);
        this.totalMs = Math.max(0L, totalMs);
        this.elapsedMs = Math.max(0L, elapsedMs);
        this.running = running;
        this.completedRounds = Math.max(0, round);
        this.totalRounds = Math.max(0, totalRounds);
        anchorAtMs = SystemClock.elapsedRealtime();
        anchorRemainingMs = this.remainingMs;
        anchorElapsedMs = this.elapsedMs;
        updateContentDescription(false);
        if (running) {
            scheduleFrame();
        } else {
            stopFrames();
        }
        invalidate();
    }

    /**
     * توافق قديم فقط: ألوان الثيم لم تعد تُفرض على الساعة؛ بروفيل لون الشكل المحفوظ هو المصدر
     * دائماً. تُبقى الدالة حتى لا ينكسر أي مستدعٍ قديم، ولا أثر لها.
     */
    public void setClockColors(int accent, int track, int text, int muted, int surface) {
        // لا شيء: انظر ClockStore.loadColors
    }

    /**
     * مرحلة اللون الحالية (ترقيم بومودورو: 0 عمل، 1 قصيرة، 2 طويلة) حتى يأخذ التقدّم والتوهّج لون
     * مرحلته من بروفيل الشكل. المؤقّت الحر يمرّر 0 فيأخذ لون التركيز.
     */
    public void setColorPhase(int pomodoroPhase) {
        int phase = ClockIntegrationLogic.colorPhase(pomodoroPhase);
        if (phase != colorPhase) {
            colorPhase = phase;
            invalidate();
        }
    }

    /** لون التقدّم عند الكسر الحالي: تدرّج إن فُعّل وإلا لون المرحلة. */
    private int progressColor() {
        return colors.progressColorAt(colorPhase, fraction);
    }

    private int progressColorAt(float at) {
        return colors.progressColorAt(colorPhase, at);
    }

    /** لون مرحلة نشط بلا تدرّج (اسم مرحلة/نقاط جولات). */
    private int activeColor() {
        return colors.activeColor(colorPhase);
    }

    /** لون لوحة القراءة معتماً (هالة مؤشر/فاصل) من طبقة التباين. */
    private int backingOpaqueColor() {
        return ClockColorLogic.withAlpha(colors.overlayColor, 255);
    }

    /**
     * لون لوحة/قرص القراءة جاهزاً: طبقة تباين البروفيل فوق عتمة قرص الهندسة (الأعلى منهما)،
     * فالأرقام البيضاء الافتراضية مقروءة فوق أي خلفية أو صورة.
     */
    private int backingColor() {
        return ClockColorLogic.withAlpha(
                colors.overlayColor,
                ClockIntegrationLogic.backingAlpha(
                        profile().discOpacityPct, colors.overlayAlphaPct));
    }

    /** إعادة قراءة إعدادات الساعة المحفوظة وتطبيقها فوراً. */
    /** معاينة قالب بعينه في الذاكرة فقط، كما سيظهر نهائياً. */
    public void setPreviewTemplate(ClockTemplateLogic.Template template) {
        reloadClockPrefs();
        if (template != null) {
            int style = ClockIntegrationLogic.styleIndex(template.styleId);
            if (style >= 0) {
                settings.style = style;
                settings.profile =
                        ClockIntegrationLogic.profileFromGeometry(template.geometry, style);
                colors = template.colors.copy();
                Object scene = template.geometry.get("scene_code");
                generatedSceneCode = scene instanceof Number ? ((Number) scene).intValue() : 0;
                Object design = template.geometry.get("design_code");
                generatedDesignCode = design instanceof Number ? ((Number) design).intValue() : 0;
                Object anim = template.geometry.get("anim_code");
                generatedAnimCode = anim instanceof Number ? ((Number) anim).intValue() : 0;
            }
        }
        setTimerState(I18n.t(getContext(), "تركيز"), 25L * 60 * 1000, 25L * 60 * 1000, 0, false, 1, 4);
        invalidate();
    }

    public void reloadClockPrefs() {
        settings = ClockDisplayLogic.load(getContext());
        colors = ClockStore.loadColors(getContext(), settings.style);
        // طبقة قالب مولّد (0.6.37): في الذاكرة فقط، بلا كتابة
        // فوق هندسة/ألوان النمط المدمج المحفوظة.
        generatedSceneCode = 0;
        generatedDesignCode = 0;
        generatedAnimCode = 0;
        ClockTemplateLogic.Template generated = ClockStore.appliedGeneratedTemplate(getContext());
        if (generated != null) {
            int style = ClockIntegrationLogic.styleIndex(generated.styleId);
            if (style >= 0) {
                settings.style = style;
                settings.profile =
                        ClockIntegrationLogic.profileFromGeometry(generated.geometry, style);
                colors = generated.colors.copy();
                Object scene = generated.geometry.get("scene_code");
                if (scene instanceof Number) {
                    generatedSceneCode = ((Number) scene).intValue();
                }
                Object design = generated.geometry.get("design_code");
                if (design instanceof Number) {
                    generatedDesignCode = ((Number) design).intValue();
                }
                Object anim = generated.geometry.get("anim_code");
                if (anim instanceof Number) {
                    generatedAnimCode = ((Number) anim).intValue();
                }
            }
        }
        requestLayout();
        updateContentDescription(true);
        if (running) scheduleFrame();
        invalidate();
    }

    private ClockDisplayLogic.StyleProfile profile() {
        return settings.activeProfile();
    }

    // ---------- دورة الحياة وإعادة الرسم المحدودة ----------

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (running) scheduleFrame();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        stopFrames();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            if (running) scheduleFrame();
        } else {
            stopFrames();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            if (running) scheduleFrame();
        } else {
            stopFrames();
        }
    }

    /**
     * جدولة إطار واحد فقط في كل مرة: سلس/نبض/موجة حسب سرعة الحركة، وخطوة الثانية حتى حدّ الثانية
     * التالي. لا سلسلة مكررة مهما تكرر setTimerState، ولا شيء عند الإيقاف.
     */
    private void scheduleFrame() {
        if (!running || !attached || frameScheduled || getVisibility() != VISIBLE) {
            return;
        }
        int delay = ClockDisplayLogic.frameDelayMs(settings, true, currentRemainingMs());
        if (delay <= 0) return;
        frameScheduled = true;
        postDelayed(frameRunnable, delay);
    }

    private void stopFrames() {
        frameScheduled = false;
        removeCallbacks(frameRunnable);
    }

    // ---------- القيم اللحظية المستكمَلة ----------

    private long currentRemainingMs() {
        if (!running) return remainingMs;
        long drift = SystemClock.elapsedRealtime() - anchorAtMs;
        return Math.max(0L, anchorRemainingMs - Math.max(0L, drift));
    }

    private long currentElapsedMs() {
        if (!running) return elapsedMs;
        long drift = SystemClock.elapsedRealtime() - anchorAtMs;
        long value = anchorElapsedMs + Math.max(0L, drift);
        return totalMs > 0 ? Math.min(value, totalMs) : value;
    }

    // ---------- القياس الذاتي بلا قص ----------

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int[] desired = ClockDisplayLogic.desiredSizeDp(settings.style, profile(), fontFactor());
        int desiredW = dp(desired[0]) + getPaddingLeft() + getPaddingRight();
        int desiredH = dp(desired[1]) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec));
    }

    /** مضاعف خط فعّال: خط ملف النمط × خط التطبيق × خط النظام. */
    private float fontFactor() {
        float system = getResources().getConfiguration().fontScale;
        float app = UiPrefs.fontScale(getContext());
        float clock = profile().fontPct / 100f;
        return ClockDisplayLogic.clampFloat(system * app * clock, 0.6f, 2.6f, 1f);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float dpF(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    // ---------- الرسم ----------

    private int generatedSceneCode;
    private int generatedDesignCode;
    private int generatedAnimCode;

    /** زخرفة مشهد قالب مولّد حول الساعة (شمس/أشجار/قمر...). */
    private void drawGeneratedScene(Canvas canvas, float cx, float cy, float radius) {
        if (generatedSceneCode <= 0) return;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int accent = colors == null ? 0xFF14B8A6 : colors.focusColor;
        switch (generatedSceneCode) {
            case 1:
                { // شمس: أشعة حول الحلقة
                    paint.setColor(accent);
                    paint.setStrokeWidth(Math.max(3f, radius * 0.035f));
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6;
                        float x1 = cx + (float) Math.cos(a) * radius * 1.04f;
                        float y1 = cy + (float) Math.sin(a) * radius * 1.04f;
                        float x2 = cx + (float) Math.cos(a) * radius * 1.18f;
                        float y2 = cy + (float) Math.sin(a) * radius * 1.18f;
                        canvas.drawLine(x1, y1, x2, y2, paint);
                    }
                    break;
                }
            case 2:
                { // أشجار أسفل الساعة
                    for (int i = -2; i <= 2; i++) {
                        float tx = cx + i * radius * 0.42f;
                        float base = cy + radius * 1.12f;
                        float th = radius * (0.34f + 0.06f * (2 - Math.abs(i)));
                        paint.setColor(0xFF8D6E63);
                        canvas.drawRect(
                                tx - radius * 0.025f,
                                base - th * 0.3f,
                                tx + radius * 0.025f,
                                base,
                                paint);
                        paint.setColor(accent);
                        android.graphics.Path tree = new android.graphics.Path();
                        tree.moveTo(tx, base - th);
                        tree.lineTo(tx - radius * 0.16f, base - th * 0.25f);
                        tree.lineTo(tx + radius * 0.16f, base - th * 0.25f);
                        tree.close();
                        canvas.drawPath(tree, paint);
                    }
                    break;
                }
            case 3:
                { // قمر ونجوم
                    paint.setColor(0xFFFDE68A);
                    float mx = cx + radius * 0.95f;
                    float my = cy - radius * 0.95f;
                    canvas.drawCircle(mx, my, radius * 0.16f, paint);
                    paint.setColor(0xFF0B1220);
                    canvas.drawCircle(
                            mx + radius * 0.07f, my - radius * 0.04f, radius * 0.14f, paint);
                    drawSceneStars(canvas, cx, cy, radius);
                    break;
                }
            case 4:
                drawSceneStars(canvas, cx, cy, radius);
                break;
            case 5:
                { // موجات أسفل
                    paint.setColor(accent);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(3f, radius * 0.03f));
                    for (int row = 0; row < 3; row++) {
                        android.graphics.Path wave = new android.graphics.Path();
                        float baseY = cy + radius * (0.98f + row * 0.13f);
                        wave.moveTo(cx - radius, baseY);
                        for (int x = 0; x <= 40; x++) {
                            float px = cx - radius + x * radius * 2f / 40f;
                            wave.lineTo(
                                    px, baseY + (float) Math.sin(x / 4.0 + row) * radius * 0.045f);
                        }
                        canvas.drawPath(wave, paint);
                    }
                    break;
                }
            case 6:
                { // جبال
                    paint.setColor(accent);
                    android.graphics.Path peaks = new android.graphics.Path();
                    float base = cy + radius * 1.14f;
                    peaks.moveTo(cx - radius * 1.1f, base);
                    peaks.lineTo(cx - radius * 0.55f, cy + radius * 0.55f);
                    peaks.lineTo(cx - radius * 0.15f, cy + radius * 0.9f);
                    peaks.lineTo(cx + radius * 0.35f, cy + radius * 0.45f);
                    peaks.lineTo(cx + radius * 1.1f, base);
                    peaks.close();
                    canvas.drawPath(peaks, paint);
                    break;
                }
            case 7:
                { // غروب: نصف شمس أسفل
                    paint.setColor(0xFFF59E0B);
                    canvas.drawArc(
                            cx - radius * 0.5f,
                            cy + radius * 0.55f,
                            cx + radius * 0.5f,
                            cy + radius * 1.55f,
                            180,
                            180,
                            true,
                            paint);
                    break;
                }
            case 8:
                { // طير يرفرف حول الساعة
                    float flap = (float) Math.sin(System.currentTimeMillis() / 140.0);
                    float bx = cx + radius * 0.82f;
                    float by = cy - radius * 0.92f + flap * radius * 0.05f;
                    paint.setColor(accent);
                    canvas.drawOval(
                            bx - radius * 0.17f,
                            by - radius * 0.1f,
                            bx + radius * 0.17f,
                            by + radius * 0.1f,
                            paint);
                    canvas.drawCircle(
                            bx + radius * 0.17f, by - radius * 0.08f, radius * 0.09f, paint);
                    paint.setColor(0xFFF59E0B);
                    android.graphics.Path beak = new android.graphics.Path();
                    beak.moveTo(bx + radius * 0.25f, by - radius * 0.09f);
                    beak.lineTo(bx + radius * 0.36f, by - radius * 0.05f);
                    beak.lineTo(bx + radius * 0.25f, by - radius * 0.01f);
                    beak.close();
                    canvas.drawPath(beak, paint);
                    paint.setColor(accent);
                    android.graphics.Path wing = new android.graphics.Path();
                    wing.moveTo(bx - radius * 0.05f, by);
                    wing.quadTo(
                            bx - radius * 0.34f,
                            by - radius * (0.3f + flap * 0.22f),
                            bx - radius * 0.42f,
                            by + radius * 0.08f);
                    wing.quadTo(bx - radius * 0.18f, by + radius * 0.1f, bx - radius * 0.05f, by);
                    wing.close();
                    canvas.drawPath(wing, paint);
                    paint.setColor(Color.WHITE);
                    canvas.drawCircle(
                            bx + radius * 0.19f, by - radius * 0.1f, radius * 0.025f, paint);
                    postInvalidateDelayed(80);
                    break;
                }
            case 9:
                { // زهور حول الأسفل
                    for (int i = -2; i <= 2; i++) {
                        float fx = cx + i * radius * 0.44f;
                        float fy = cy + radius * 1.02f;
                        paint.setColor(0xFF2F9E44);
                        paint.setStrokeWidth(Math.max(3f, radius * 0.03f));
                        canvas.drawLine(fx, fy + radius * 0.22f, fx, fy, paint);
                        paint.setColor(i % 2 == 0 ? accent : 0xFFF59E0B);
                        for (int petal = 0; petal < 6; petal++) {
                            double a = petal * Math.PI / 3;
                            canvas.drawCircle(
                                    fx + (float) Math.cos(a) * radius * 0.09f,
                                    fy + (float) Math.sin(a) * radius * 0.09f,
                                    radius * 0.075f,
                                    paint);
                        }
                        paint.setColor(0xFFFFF3C4);
                        canvas.drawCircle(fx, fy, radius * 0.06f, paint);
                    }
                    break;
                }
            case 10:
                { // صاروخ ولهب
                    float rx = cx + radius * 0.95f;
                    float ry = cy - radius * 0.72f;
                    paint.setColor(Color.WHITE);
                    canvas.drawOval(
                            rx - radius * 0.13f,
                            ry - radius * 0.34f,
                            rx + radius * 0.13f,
                            ry + radius * 0.18f,
                            paint);
                    paint.setColor(accent);
                    canvas.drawCircle(rx, ry - radius * 0.12f, radius * 0.07f, paint);
                    android.graphics.Path fin = new android.graphics.Path();
                    fin.moveTo(rx - radius * 0.12f, ry + radius * 0.05f);
                    fin.lineTo(rx - radius * 0.3f, ry + radius * 0.3f);
                    fin.lineTo(rx - radius * 0.05f, ry + radius * 0.18f);
                    fin.close();
                    canvas.drawPath(fin, paint);
                    android.graphics.Path fin2 = new android.graphics.Path();
                    fin2.moveTo(rx + radius * 0.12f, ry + radius * 0.05f);
                    fin2.lineTo(rx + radius * 0.3f, ry + radius * 0.3f);
                    fin2.lineTo(rx + radius * 0.05f, ry + radius * 0.18f);
                    fin2.close();
                    canvas.drawPath(fin2, paint);
                    paint.setColor(0xFFF59E0B);
                    android.graphics.Path flame = new android.graphics.Path();
                    flame.moveTo(rx - radius * 0.09f, ry + radius * 0.18f);
                    flame.lineTo(rx, ry + radius * 0.48f);
                    flame.lineTo(rx + radius * 0.09f, ry + radius * 0.18f);
                    flame.close();
                    canvas.drawPath(flame, paint);
                    break;
                }
            default:
                break;
        }
    }

    private void drawSceneStars(Canvas canvas, float cx, float cy, float radius) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFDE68A);
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 26; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float r = radius * (1.05f + random.nextFloat() * 0.25f);
            canvas.drawCircle(
                    cx + (float) Math.cos(a) * r,
                    cy + (float) Math.sin(a) * r,
                    Math.max(2f, radius * 0.018f),
                    paint);
        }
    }

    /**
     * تصميم مؤقت كامل من الصفر (0.6.45): وجه جديد كلياً لا تعديل طفيف على النمط المدمج، مع قوس
     * تقدّم وأرقام.
     */
    private void drawAiDesign(Canvas canvas, float cx, float cy, int width, int height) {
        // إطار كامل حول الشكل بلا قصّ (0.6.50) وحجم
        // قابل للتعديل من الخصائص.
        float sizeFactor = Math.max(0.6f, Math.min(1.15f, profile().sizePct / 100f));
        float radius = Math.min(width, height) * 0.40f * sizeFactor;
        // الإطار مخفي (0.6.51): حدود داخلية فقط تمنع
        // قصّ الشكل دون أي خط ظاهر.
        int accent = colors.activeColor(colorPhase);
        int gradA = colors.gradientStartColor;
        int gradB = colors.gradientEndColor;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        long now = System.currentTimeMillis();
        float spin = (now % 60000L) / 60000f * 360f;
        // حركة الشكل كما طلبها المستخدم (0.6.51)
        int animSave = canvas.save();
        double phase = now / 1000.0;
        switch (generatedAnimCode) {
            case 1:
                canvas.rotate((float) (phase * 30 % 360), cx, cy);
                break;
            case 2:
                {
                    float sc = 1f + (float) Math.sin(phase * 3.2) * 0.045f;
                    canvas.scale(sc, sc, cx, cy);
                    break;
                }
            case 3:
                canvas.translate(0, -(float) Math.abs(Math.sin(phase * 3.6)) * radius * 0.09f);
                break;
            case 4:
                canvas.translate(0, (float) Math.sin(phase * 1.8) * radius * 0.05f);
                break;
            case 5:
                canvas.rotate((float) Math.sin(phase * 2.2) * 7f, cx, cy - radius);
                break;
            default:
                break;
        }
        if (generatedAnimCode > 0) postInvalidateDelayed(50);

        // قرص أساسي متدرج
        paint.setShader(
                new android.graphics.RadialGradient(
                        cx,
                        cy - radius * 0.3f,
                        radius * 1.5f,
                        new int[] {withAlpha(gradB, 90), withAlpha(colors.overlayColor, 235)},
                        null,
                        android.graphics.Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);

        switch (generatedDesignCode) {
            case 1:
                { // مدار كواكب
                    paint.setStyle(Paint.Style.STROKE);
                    for (int i = 0; i < 3; i++) {
                        float rr = radius * (0.55f + i * 0.2f);
                        paint.setColor(withAlpha(i == 1 ? gradB : accent, 120));
                        paint.setStrokeWidth(Math.max(2f, radius * 0.012f));
                        int save = canvas.save();
                        canvas.rotate(-18 + i * 14, cx, cy);
                        canvas.drawOval(cx - rr, cy - rr * 0.42f, cx + rr, cy + rr * 0.42f, paint);
                        canvas.restoreToCount(save);
                        double a = Math.toRadians(spin * (1 + i * 0.6) + i * 130);
                        float px = cx + (float) Math.cos(a) * rr;
                        float py = cy + (float) Math.sin(a) * rr * 0.42f;
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(i == 0 ? gradA : i == 1 ? accent : gradB);
                        canvas.drawCircle(px, py, radius * (0.045f + i * 0.015f), paint);
                        paint.setStyle(Paint.Style.STROKE);
                    }
                    break;
                }
            case 2:
                { // شفق قطبي
                    int save = canvas.save();
                    android.graphics.Path clip = new android.graphics.Path();
                    clip.addCircle(cx, cy, radius, android.graphics.Path.Direction.CW);
                    canvas.clipPath(clip);
                    for (int band = 0; band < 4; band++) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(radius * 0.16f);
                        paint.setColor(withAlpha(band % 2 == 0 ? accent : gradB, 70));
                        android.graphics.Path wave = new android.graphics.Path();
                        float baseY = cy - radius * 0.55f + band * radius * 0.3f;
                        wave.moveTo(cx - radius, baseY);
                        for (int x = 0; x <= 20; x++) {
                            float fx = cx - radius + x * radius / 10f;
                            float fy =
                                    baseY
                                            + (float) Math.sin(x * 0.7 + now / 900.0 + band)
                                                    * radius
                                                    * 0.12f;
                            wave.lineTo(fx, fy);
                        }
                        canvas.drawPath(wave, paint);
                    }
                    canvas.restoreToCount(save);
                    break;
                }
            case 3:
                { // مجرة حلزونية
                    java.util.Random random = new java.util.Random(42);
                    for (int i = 0; i < 220; i++) {
                        float t = random.nextFloat();
                        double a =
                                t * Math.PI * 5 + (i % 2) * Math.PI + Math.toRadians(spin * 0.4f);
                        float rr = radius * 0.95f * t;
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(
                                withAlpha(
                                        i % 3 == 0 ? Color.WHITE : i % 3 == 1 ? accent : gradB,
                                        90 + (int) (140 * (1 - t))));
                        canvas.drawCircle(
                                cx + (float) Math.cos(a) * rr,
                                cy + (float) Math.sin(a) * rr * 0.82f,
                                Math.max(1.5f, radius * 0.02f * (1 - t * 0.6f)),
                                paint);
                    }
                    break;
                }
            case 4:
                { // هندسي سداسي
                    paint.setStyle(Paint.Style.STROKE);
                    for (int layer = 0; layer < 3; layer++) {
                        float rr = radius * (0.98f - layer * 0.18f);
                        paint.setColor(withAlpha(layer == 1 ? gradB : accent, 170));
                        paint.setStrokeWidth(Math.max(2f, radius * 0.02f));
                        android.graphics.Path hex = new android.graphics.Path();
                        for (int i = 0; i < 6; i++) {
                            double a =
                                    Math.toRadians(
                                            i * 60 + spin * (layer % 2 == 0 ? 0.25f : -0.25f));
                            float px = cx + (float) Math.cos(a) * rr;
                            float py = cy + (float) Math.sin(a) * rr;
                            if (i == 0) hex.moveTo(px, py);
                            else hex.lineTo(px, py);
                        }
                        hex.close();
                        canvas.drawPath(hex, paint);
                    }
                    break;
                }
            case 5:
                { // سائل عضوي
                    android.graphics.Path blob = new android.graphics.Path();
                    for (int i = 0; i <= 60; i++) {
                        double a = i * Math.PI * 2 / 60;
                        float rr = radius * (0.92f + 0.08f * (float) Math.sin(a * 3 + now / 700.0));
                        float px = cx + (float) Math.cos(a) * rr;
                        float py = cy + (float) Math.sin(a) * rr;
                        if (i == 0) blob.moveTo(px, py);
                        else blob.lineTo(px, py);
                    }
                    blob.close();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.LinearGradient(
                                    cx - radius,
                                    cy - radius,
                                    cx + radius,
                                    cy + radius,
                                    new int[] {withAlpha(gradA, 190), withAlpha(gradB, 190)},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawPath(blob, paint);
                    paint.setShader(null);
                    paint.setColor(withAlpha(colors.overlayColor, 200));
                    canvas.drawCircle(cx, cy, radius * 0.62f, paint);
                    break;
                }
            case 6:
                { // نيون مربعات دوّارة
                    paint.setStyle(Paint.Style.STROKE);
                    for (int i = 0; i < 3; i++) {
                        float half = radius * (0.95f - i * 0.2f);
                        paint.setColor(withAlpha(i == 1 ? gradB : accent, 200));
                        paint.setStrokeWidth(Math.max(3f, radius * 0.03f));
                        paint.setShadowLayer(radius * 0.06f, 0, 0, i == 1 ? gradB : accent);
                        int save = canvas.save();
                        canvas.rotate(spin * (i % 2 == 0 ? 0.3f : -0.3f) + i * 15, cx, cy);
                        canvas.drawRoundRect(
                                cx - half,
                                cy - half,
                                cx + half,
                                cy + half,
                                radius * 0.18f,
                                radius * 0.18f,
                                paint);
                        canvas.restoreToCount(save);
                    }
                    paint.clearShadowLayer();
                    break;
                }
            case 7:
                { // حلقات عصرية بسيطة
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    for (int i = 0; i < 3; i++) {
                        float rr = radius * (0.98f - i * 0.16f);
                        paint.setColor(withAlpha(colors.trackColor, 160));
                        paint.setStrokeWidth(Math.max(3f, radius * 0.035f));
                        canvas.drawCircle(cx, cy, rr, paint);
                        paint.setColor(i == 0 ? accent : i == 1 ? gradB : gradA);
                        float sweep =
                                360f * Math.max(0f, Math.min(1f, fraction)) * (1f - i * 0.18f);
                        canvas.drawArc(
                                cx - rr,
                                cy - rr,
                                cx + rr,
                                cy + rr,
                                -90 + i * 24,
                                sweep,
                                false,
                                paint);
                    }
                    break;
                }
            case 8:
                { // قرص أفق وغروب
                    int save = canvas.save();
                    android.graphics.Path clip = new android.graphics.Path();
                    clip.addCircle(cx, cy, radius, android.graphics.Path.Direction.CW);
                    canvas.clipPath(clip);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.LinearGradient(
                                    cx,
                                    cy - radius,
                                    cx,
                                    cy + radius,
                                    new int[] {
                                        withAlpha(gradB, 220),
                                        withAlpha(gradA, 220),
                                        withAlpha(0xFFF59E0B, 220)
                                    },
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawCircle(cx, cy, radius, paint);
                    paint.setShader(null);
                    paint.setColor(0xFFFFF3C4);
                    canvas.drawCircle(cx, cy + radius * 0.25f, radius * 0.34f, paint);
                    paint.setColor(withAlpha(colors.overlayColor, 235));
                    canvas.drawRect(
                            cx - radius, cy + radius * 0.42f, cx + radius, cy + radius, paint);
                    canvas.restoreToCount(save);
                    break;
                }
            case 9:
                { // ساعة حجرية أثرية
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.RadialGradient(
                                    cx - radius * 0.3f,
                                    cy - radius * 0.4f,
                                    radius * 1.6f,
                                    new int[] {0xFF8A7D6B, 0xFF4A4036, 0xFF2B251E},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawCircle(cx, cy, radius, paint);
                    paint.setShader(null);
                    // شقوق حجرية
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(withAlpha(0xFF1E1913, 200));
                    paint.setStrokeWidth(Math.max(2f, radius * 0.014f));
                    java.util.Random stoneRandom = new java.util.Random(9);
                    for (int i = 0; i < 9; i++) {
                        double a = stoneRandom.nextDouble() * Math.PI * 2;
                        float x1 = cx + (float) Math.cos(a) * radius * 0.35f;
                        float y1 = cy + (float) Math.sin(a) * radius * 0.35f;
                        android.graphics.Path crack = new android.graphics.Path();
                        crack.moveTo(x1, y1);
                        for (int step = 1; step <= 4; step++) {
                            float rr = radius * (0.35f + step * 0.16f);
                            double aa = a + (stoneRandom.nextDouble() - 0.5) * 0.35;
                            crack.lineTo(
                                    cx + (float) Math.cos(aa) * rr, cy + (float) Math.sin(aa) * rr);
                        }
                        canvas.drawPath(crack, paint);
                    }
                    // نقوش/علامات أثرية حول الحافة
                    paint.setColor(0xFFD8C39A);
                    paint.setStrokeWidth(Math.max(3f, radius * 0.03f));
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6;
                        float x1 = cx + (float) Math.cos(a) * radius * 0.8f;
                        float y1 = cy + (float) Math.sin(a) * radius * 0.8f;
                        float x2 = cx + (float) Math.cos(a) * radius * 0.92f;
                        float y2 = cy + (float) Math.sin(a) * radius * 0.92f;
                        canvas.drawLine(x1, y1, x2, y2, paint);
                        if (i % 3 == 0) {
                            canvas.drawCircle(
                                    cx + (float) Math.cos(a) * radius * 0.68f,
                                    cy + (float) Math.sin(a) * radius * 0.68f,
                                    radius * 0.03f,
                                    paint);
                        }
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(withAlpha(0xFFD8C39A, 130));
                    paint.setStrokeWidth(Math.max(2f, radius * 0.016f));
                    canvas.drawCircle(cx, cy, radius * 0.62f, paint);
                    canvas.drawCircle(cx, cy, radius * 0.96f, paint);
                    break;
                }
            case 10:
                { // اسطرلاب فلكي نحاسي
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.RadialGradient(
                                    cx - radius * 0.3f,
                                    cy - radius * 0.4f,
                                    radius * 1.6f,
                                    new int[] {0xFF3D2E17, 0xFF1D160B, 0xFF0E0B06},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawCircle(cx, cy, radius, paint);
                    paint.setShader(null);
                    int brass = 0xFFC9A227;
                    paint.setStyle(Paint.Style.STROKE);
                    for (int ring = 0; ring < 4; ring++) {
                        float rr = radius * (0.98f - ring * 0.17f);
                        paint.setColor(withAlpha(brass, 220 - ring * 25));
                        paint.setStrokeWidth(Math.max(2f, radius * (ring == 0 ? 0.035f : 0.016f)));
                        canvas.drawCircle(cx, cy, rr, paint);
                    }
                    // أضلع شعاعية ودرجات
                    paint.setStrokeWidth(Math.max(1.5f, radius * 0.01f));
                    for (int i = 0; i < 24; i++) {
                        double a = i * Math.PI / 12;
                        float inner = i % 6 == 0 ? radius * 0.3f : radius * 0.8f;
                        canvas.drawLine(
                                cx + (float) Math.cos(a) * inner,
                                cy + (float) Math.sin(a) * inner,
                                cx + (float) Math.cos(a) * radius * 0.96f,
                                cy + (float) Math.sin(a) * radius * 0.96f,
                                paint);
                    }
                    // شبكة عنكبوتية دوّارة (rete)
                    int save = canvas.save();
                    canvas.rotate(spin * 0.5f, cx, cy);
                    paint.setColor(withAlpha(0xFFE8C766, 200));
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        float px = cx + (float) Math.cos(a) * radius * 0.55f;
                        float py = cy + (float) Math.sin(a) * radius * 0.55f;
                        canvas.drawCircle(px, py, radius * 0.2f, paint);
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawCircle(
                                cx + (float) Math.cos(a) * radius * 0.74f,
                                cy + (float) Math.sin(a) * radius * 0.74f,
                                radius * 0.035f,
                                paint);
                        paint.setStyle(Paint.Style.STROKE);
                    }
                    canvas.restoreToCount(save);
                    // مسطرة قطرية
                    int save2 = canvas.save();
                    canvas.rotate(-35 + spin * 0.2f, cx, cy);
                    paint.setColor(withAlpha(brass, 230));
                    paint.setStrokeWidth(Math.max(3f, radius * 0.028f));
                    canvas.drawLine(cx - radius * 0.95f, cy, cx + radius * 0.95f, cy, paint);
                    canvas.restoreToCount(save2);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(brass);
                    canvas.drawCircle(cx, cy, radius * 0.045f, paint);
                    break;
                }
            case 11:
                { // منزل
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(withAlpha(gradB, 235));
                    canvas.drawRect(
                            cx - radius * 0.78f,
                            cy - radius * 0.05f,
                            cx + radius * 0.78f,
                            cy + radius * 0.92f,
                            paint);
                    paint.setColor(accent);
                    android.graphics.Path roof = new android.graphics.Path();
                    roof.moveTo(cx - radius * 0.98f, cy - radius * 0.02f);
                    roof.lineTo(cx, cy - radius * 0.95f);
                    roof.lineTo(cx + radius * 0.98f, cy - radius * 0.02f);
                    roof.close();
                    canvas.drawPath(roof, paint);
                    paint.setColor(0xFFFFF3C4);
                    canvas.drawCircle(cx, cy - radius * 0.38f, radius * 0.13f, paint);
                    paint.setColor(withAlpha(colors.overlayColor, 220));
                    canvas.drawRect(
                            cx - radius * 0.62f,
                            cy + radius * 0.18f,
                            cx + radius * 0.62f,
                            cy + radius * 0.8f,
                            paint);
                    break;
                }
            case 12:
                { // قلب
                    android.graphics.Path heart = new android.graphics.Path();
                    heart.moveTo(cx, cy + radius * 0.9f);
                    heart.cubicTo(
                            cx - radius * 1.25f,
                            cy + radius * 0.05f,
                            cx - radius * 0.72f,
                            cy - radius * 0.95f,
                            cx,
                            cy - radius * 0.32f);
                    heart.cubicTo(
                            cx + radius * 0.72f,
                            cy - radius * 0.95f,
                            cx + radius * 1.25f,
                            cy + radius * 0.05f,
                            cx,
                            cy + radius * 0.9f);
                    heart.close();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.LinearGradient(
                                    cx,
                                    cy - radius,
                                    cx,
                                    cy + radius,
                                    new int[] {accent, gradB},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawPath(heart, paint);
                    paint.setShader(null);
                    break;
                }
            case 13:
                { // نجمة
                    android.graphics.Path star = new android.graphics.Path();
                    for (int i = 0; i < 10; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 5;
                        float rr = i % 2 == 0 ? radius : radius * 0.52f;
                        float px = cx + (float) Math.cos(a) * rr;
                        float py = cy + (float) Math.sin(a) * rr;
                        if (i == 0) star.moveTo(px, py);
                        else star.lineTo(px, py);
                    }
                    star.close();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.RadialGradient(
                                    cx,
                                    cy,
                                    radius,
                                    new int[] {0xFFFFF3C4, accent},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawPath(star, paint);
                    paint.setShader(null);
                    break;
                }
            case 14:
                { // شجرة
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFF7A4A21);
                    canvas.drawRect(
                            cx - radius * 0.12f,
                            cy + radius * 0.35f,
                            cx + radius * 0.12f,
                            cy + radius * 0.98f,
                            paint);
                    paint.setColor(accent);
                    canvas.drawCircle(cx, cy - radius * 0.42f, radius * 0.58f, paint);
                    paint.setColor(gradB);
                    canvas.drawCircle(
                            cx - radius * 0.5f, cy - radius * 0.02f, radius * 0.42f, paint);
                    canvas.drawCircle(
                            cx + radius * 0.5f, cy - radius * 0.02f, radius * 0.42f, paint);
                    paint.setColor(0xFFFFF3C4);
                    java.util.Random fruit = new java.util.Random(14);
                    for (int i = 0; i < 14; i++) {
                        double a = fruit.nextDouble() * Math.PI * 2;
                        float rr = radius * (0.25f + fruit.nextFloat() * 0.55f);
                        canvas.drawCircle(
                                cx + (float) Math.cos(a) * rr,
                                cy - radius * 0.25f + (float) Math.sin(a) * rr * 0.7f,
                                radius * 0.035f,
                                paint);
                    }
                    break;
                }
            case 15:
                { // قطة
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(withAlpha(gradB, 240));
                    android.graphics.Path earL = new android.graphics.Path();
                    earL.moveTo(cx - radius * 0.72f, cy - radius * 0.42f);
                    earL.lineTo(cx - radius * 0.82f, cy - radius * 0.98f);
                    earL.lineTo(cx - radius * 0.28f, cy - radius * 0.72f);
                    earL.close();
                    canvas.drawPath(earL, paint);
                    android.graphics.Path earR = new android.graphics.Path();
                    earR.moveTo(cx + radius * 0.72f, cy - radius * 0.42f);
                    earR.lineTo(cx + radius * 0.82f, cy - radius * 0.98f);
                    earR.lineTo(cx + radius * 0.28f, cy - radius * 0.72f);
                    earR.close();
                    canvas.drawPath(earR, paint);
                    canvas.drawOval(
                            cx - radius * 0.88f,
                            cy - radius * 0.78f,
                            cx + radius * 0.88f,
                            cy + radius * 0.88f,
                            paint);
                    paint.setColor(accent);
                    canvas.drawCircle(
                            cx - radius * 0.34f, cy - radius * 0.28f, radius * 0.09f, paint);
                    canvas.drawCircle(
                            cx + radius * 0.34f, cy - radius * 0.28f, radius * 0.09f, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(2f, radius * 0.02f));
                    for (int side = -1; side <= 1; side += 2) {
                        for (int i = 0; i < 3; i++) {
                            canvas.drawLine(
                                    cx + side * radius * 0.45f,
                                    cy + radius * (0.05f + i * 0.12f),
                                    cx + side * radius * 0.98f,
                                    cy + radius * (-0.05f + i * 0.16f),
                                    paint);
                        }
                    }
                    break;
                }
            case 16:
                { // شمس
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(accent);
                    paint.setStrokeWidth(Math.max(3f, radius * 0.045f));
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    for (int i = 0; i < 12; i++) {
                        double a = Math.toRadians(spin * 0.5 + i * 30);
                        canvas.drawLine(
                                cx + (float) Math.cos(a) * radius * 0.72f,
                                cy + (float) Math.sin(a) * radius * 0.72f,
                                cx + (float) Math.cos(a) * radius * 0.98f,
                                cy + (float) Math.sin(a) * radius * 0.98f,
                                paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(
                            new android.graphics.RadialGradient(
                                    cx,
                                    cy,
                                    radius * 0.7f,
                                    new int[] {0xFFFFF3C4, accent},
                                    null,
                                    android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawCircle(cx, cy, radius * 0.68f, paint);
                    paint.setShader(null);
                    break;
                }
            case 17:
                { // قمر
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFFFF3C4);
                    canvas.drawCircle(cx, cy, radius * 0.85f, paint);
                    paint.setColor(withAlpha(colors.overlayColor, 255));
                    canvas.drawCircle(
                            cx + radius * 0.42f, cy - radius * 0.28f, radius * 0.72f, paint);
                    paint.setColor(accent);
                    java.util.Random stars = new java.util.Random(17);
                    for (int i = 0; i < 16; i++) {
                        canvas.drawCircle(
                                cx + (stars.nextFloat() - 0.5f) * radius * 1.9f,
                                cy + (stars.nextFloat() - 0.5f) * radius * 1.9f,
                                radius * 0.03f,
                                paint);
                    }
                    break;
                }
            case 18:
                { // زهرة
                    paint.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.toRadians(spin * 0.4 + i * 45);
                        paint.setColor(i % 2 == 0 ? accent : gradB);
                        canvas.drawOval(
                                cx + (float) Math.cos(a) * radius * 0.58f - radius * 0.3f,
                                cy + (float) Math.sin(a) * radius * 0.58f - radius * 0.3f,
                                cx + (float) Math.cos(a) * radius * 0.58f + radius * 0.3f,
                                cy + (float) Math.sin(a) * radius * 0.58f + radius * 0.3f,
                                paint);
                    }
                    paint.setColor(0xFFFFF3C4);
                    canvas.drawCircle(cx, cy, radius * 0.42f, paint);
                    break;
                }
            case 19:
                { // صاروخ
                    float bob = (float) Math.sin(now / 300.0) * radius * 0.04f;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(accent);
                    android.graphics.Path finL = new android.graphics.Path();
                    finL.moveTo(cx - radius * 0.3f, cy + radius * 0.3f + bob);
                    finL.lineTo(cx - radius * 0.72f, cy + radius * 0.85f + bob);
                    finL.lineTo(cx - radius * 0.25f, cy + radius * 0.8f + bob);
                    finL.close();
                    canvas.drawPath(finL, paint);
                    android.graphics.Path finR = new android.graphics.Path();
                    finR.moveTo(cx + radius * 0.3f, cy + radius * 0.3f + bob);
                    finR.lineTo(cx + radius * 0.72f, cy + radius * 0.85f + bob);
                    finR.lineTo(cx + radius * 0.25f, cy + radius * 0.8f + bob);
                    finR.close();
                    canvas.drawPath(finR, paint);
                    paint.setColor(withAlpha(gradB, 245));
                    android.graphics.Path body = new android.graphics.Path();
                    body.moveTo(cx, cy - radius * 0.98f + bob);
                    body.cubicTo(
                            cx + radius * 0.42f,
                            cy - radius * 0.4f + bob,
                            cx + radius * 0.38f,
                            cy + radius * 0.5f + bob,
                            cx + radius * 0.3f,
                            cy + radius * 0.82f + bob);
                    body.lineTo(cx - radius * 0.3f, cy + radius * 0.82f + bob);
                    body.cubicTo(
                            cx - radius * 0.38f,
                            cy + radius * 0.5f + bob,
                            cx - radius * 0.42f,
                            cy - radius * 0.4f + bob,
                            cx,
                            cy - radius * 0.98f + bob);
                    body.close();
                    canvas.drawPath(body, paint);
                    paint.setColor(0xFFFFB020);
                    android.graphics.Path flame = new android.graphics.Path();
                    float flick = radius * (0.25f + 0.1f * (float) Math.abs(Math.sin(now / 120.0)));
                    flame.moveTo(cx - radius * 0.2f, cy + radius * 0.85f + bob);
                    flame.lineTo(cx, cy + radius * 0.85f + flick + bob);
                    flame.lineTo(cx + radius * 0.2f, cy + radius * 0.85f + bob);
                    flame.close();
                    canvas.drawPath(flame, paint);
                    break;
                }
            case 20:
                { // طير
                    float flap = (float) Math.sin(now / 160.0);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(accent);
                    android.graphics.Path wingL = new android.graphics.Path();
                    wingL.moveTo(cx - radius * 0.15f, cy);
                    wingL.quadTo(
                            cx - radius * 0.7f,
                            cy - radius * (0.45f + flap * 0.3f),
                            cx - radius * 0.98f,
                            cy - radius * (0.1f + flap * 0.45f));
                    wingL.quadTo(
                            cx - radius * 0.55f,
                            cy + radius * 0.18f,
                            cx - radius * 0.15f,
                            cy + radius * 0.22f);
                    wingL.close();
                    canvas.drawPath(wingL, paint);
                    android.graphics.Path wingR = new android.graphics.Path();
                    wingR.moveTo(cx + radius * 0.15f, cy);
                    wingR.quadTo(
                            cx + radius * 0.7f,
                            cy - radius * (0.45f + flap * 0.3f),
                            cx + radius * 0.98f,
                            cy - radius * (0.1f + flap * 0.45f));
                    wingR.quadTo(
                            cx + radius * 0.55f,
                            cy + radius * 0.18f,
                            cx + radius * 0.15f,
                            cy + radius * 0.22f);
                    wingR.close();
                    canvas.drawPath(wingR, paint);
                    paint.setColor(withAlpha(gradB, 245));
                    canvas.drawOval(
                            cx - radius * 0.34f,
                            cy - radius * 0.55f,
                            cx + radius * 0.34f,
                            cy + radius * 0.72f,
                            paint);
                    paint.setColor(0xFFFFB020);
                    android.graphics.Path beak = new android.graphics.Path();
                    beak.moveTo(cx - radius * 0.1f, cy - radius * 0.28f);
                    beak.lineTo(cx + radius * 0.1f, cy - radius * 0.28f);
                    beak.lineTo(cx, cy - radius * 0.08f);
                    beak.close();
                    canvas.drawPath(beak, paint);
                    break;
                }
            case 21:
                { // موجة
                    for (int layer = 0; layer < 3; layer++) {
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(withAlpha(layer == 1 ? gradB : accent, 150 + layer * 45));
                        android.graphics.Path wave = new android.graphics.Path();
                        float baseY = cy + radius * (-0.15f + layer * 0.32f);
                        wave.moveTo(cx - radius, cy + radius);
                        for (int i = 0; i <= 24; i++) {
                            float x = cx - radius + i * radius * 2f / 24f;
                            float y =
                                    baseY
                                            + (float) Math.sin(i * 0.7 + now / 420.0 + layer)
                                                    * radius
                                                    * 0.16f;
                            wave.lineTo(x, y);
                        }
                        wave.lineTo(cx + radius, cy + radius);
                        wave.close();
                        canvas.drawPath(wave, paint);
                    }
                    break;
                }
            default:
                break;
        }

        canvas.restoreToCount(animSave);
        // قوس التقدّم فوق التصميم
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(
                Math.max(
                        3f,
                        radius
                                * 0.055f
                                * Math.max(0.5f, Math.min(2f, profile().thicknessPct / 100f))));
        paint.setColor(withAlpha(colors.trackColor, 150));
        canvas.drawCircle(cx, cy, radius * 1.04f, paint);
        paint.setColor(accent);
        canvas.drawArc(
                cx - radius * 1.04f,
                cy - radius * 1.04f,
                cx + radius * 1.04f,
                cy + radius * 1.04f,
                -90,
                360f * Math.max(0f, Math.min(1f, fraction)),
                false,
                paint);
        // أرقام وكتابة مدمجة في التصميم نفسه بلا لوحة
        // سوداء تغطيه (0.6.47)، بظل خفيف للمقروئية.
        textPaint.setShadowLayer(radius * 0.03f, 0, radius * 0.012f, 0xAA000000);
        drawTextBlock(canvas, cx, cy, radius * 1.55f, radius * 1.25f, radius * 0.44f);
        textPaint.clearShadowLayer();
        postInvalidateDelayed(90);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0 || height <= 0) return;
        float cx = getPaddingLeft() + width / 2f;
        float cy = getPaddingTop() + height / 2f;

        ClockDisplayLogic.StyleProfile p = profile();
        layout = ClockDisplayLogic.computeLayout(settings.style, p, width, height, density());
        long remaining = currentRemainingMs();
        long elapsed = currentElapsedMs();
        fraction = ClockDisplayLogic.motionFraction(p.motion, remaining, totalMs);
        long shownRemaining =
                p.motion == ClockDisplayLogic.MOTION_SECOND_STEP
                        ? ClockDisplayLogic.secondStepRemainingMs(remaining)
                        : remaining;
        secondsFraction =
                ClockDisplayLogic.minuteSecondsFraction(
                        settings.countDirection, shownRemaining, totalMs, elapsed);
        parts =
                ClockDisplayLogic.formatParts(
                        settings.countDirection, remaining, totalMs, elapsed, p.secondsMode);
        updateContentDescription(false);
        drawGeneratedScene(canvas, cx, cy, Math.min(width, height) * 0.36f);

        strokePaint.setStrokeCap(
                p.capStyle == ClockDisplayLogic.CAP_FLAT ? Paint.Cap.BUTT : Paint.Cap.ROUND);

        int save = canvas.save();
        // نبض المقياس لكل الأشكال عدا الموجة (موجتها تنبض بنفسها)
        if (p.motion == ClockDisplayLogic.MOTION_PULSE
                && running
                && settings.style != ClockDisplayLogic.STYLE_PULSE_WAVE) {
            float scale =
                    ClockDisplayLogic.pulseScale(
                            SystemClock.elapsedRealtime(), true, p.motionSpeedPct);
            canvas.scale(scale, scale, cx, cy);
        }
        if (generatedDesignCode > 0) {
            drawAiDesign(canvas, cx, cy, width, height);
        } else
            switch (settings.style) {
                case ClockDisplayLogic.STYLE_DIGITS:
                    drawDigits(canvas, cx, cy, false);
                    break;
                case ClockDisplayLogic.STYLE_HUGE_DIGITS:
                    drawDigits(canvas, cx, cy, true);
                    break;
                case ClockDisplayLogic.STYLE_ARC_BAR:
                case ClockDisplayLogic.STYLE_WIDE_ARC:
                    drawArc(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_MINIMAL:
                    drawMinimal(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_DOUBLE_RING:
                    drawDoubleRing(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_HOURGLASS:
                    drawHourglass(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_PULSE_WAVE:
                    drawPulseWave(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_PIE_SECTOR:
                    drawPieSector(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_INDUSTRIAL:
                    drawIndustrial(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_LINEAR_H:
                    drawLinearH(canvas, cx, cy);
                    break;
                case ClockDisplayLogic.STYLE_LINEAR_V:
                    drawLinearV(canvas, cx, cy);
                    break;
                default:
                    drawRing(canvas, cx, cy);
                    break;
            }
        canvas.restoreToCount(save);

        // الإطار التالي من هنا فقط: سلسلة واحدة محدودة بالجريان
        if (running) scheduleFrame();
    }

    // ---------- عناصر مشتركة ----------

    /**
     * لوحة قراءة مستديرة خلف الشكل كله: طبقة تباين البروفيل (لوناً، والعتمة الأعلى منها ومن عتمة
     * القرص) وحدّ بلون حدود البروفيل، وتوهّج خارجي خفيف إن فُعّل.
     */
    private void drawPanel(Canvas canvas, float cx, float cy) {
        arcRect.set(
                cx - layout.boxW / 2f,
                cy - layout.boxH / 2f,
                cx + layout.boxW / 2f,
                cy + layout.boxH / 2f);
        int glow = colors.effectiveGlowColor(colorPhase);
        if (ClockColorLogic.alpha(glow) > 0) {
            strokePaint.setColor(glow);
            strokePaint.setStrokeWidth(dpF(7));
            canvas.drawRoundRect(
                    arcRect, layout.cornerRadiusPx, layout.cornerRadiusPx, strokePaint);
        }
        fillPaint.setColor(backingColor());
        canvas.drawRoundRect(arcRect, layout.cornerRadiusPx, layout.cornerRadiusPx, fillPaint);
        strokePaint.setColor(colors.borderColor);
        strokePaint.setStrokeWidth(Math.max(1f, dpF(1.5f)));
        canvas.drawRoundRect(arcRect, layout.cornerRadiusPx, layout.cornerRadiusPx, strokePaint);
    }

    /** قرص قراءة دائري داخل حلقة/قوس/قطاع بطبقة التباين نفسها. */
    private void drawDisc(Canvas canvas, float cx, float cy, float radius) {
        if (radius <= 0f) return;
        fillPaint.setColor(backingColor());
        canvas.drawCircle(cx, cy, radius, fillPaint);
        strokePaint.setColor(colors.borderColor);
        strokePaint.setStrokeWidth(Math.max(1f, dpF(1.5f)));
        canvas.drawCircle(cx, cy, radius, strokePaint);
    }

    /**
     * قوس تقدّم بتوهّج تحته وتدرّج على طوله إن فُعّلا: التدرّج مقاطع صغيرة بلون progressColorAt عند
     * موضع كل مقطع من الكسر الكلي، وبلا تدرّج قوس واحد بلون المرحلة. arcRect يجب أن يكون مضبوطاً
     * على القوس قبل الاستدعاء.
     */
    private void drawProgressArc(Canvas canvas, float startDeg, float sweepTotalDeg, float stroke) {
        if (fraction <= 0f || sweepTotalDeg <= 0f) return;
        int glow = colors.effectiveGlowColor(colorPhase);
        if (ClockColorLogic.alpha(glow) > 0) {
            strokePaint.setStrokeWidth(stroke + dpF(7));
            strokePaint.setColor(glow);
            canvas.drawArc(arcRect, startDeg, sweepTotalDeg * fraction, false, strokePaint);
        }
        strokePaint.setStrokeWidth(stroke);
        if (!colors.gradientEnabled) {
            strokePaint.setColor(activeColor());
            canvas.drawArc(arcRect, startDeg, sweepTotalDeg * fraction, false, strokePaint);
            return;
        }
        int segments = 48;
        float segSweep = sweepTotalDeg * fraction / segments;
        for (int i = 0; i < segments; i++) {
            float at = fraction * (i + 0.5f) / segments;
            strokePaint.setColor(progressColorAt(at));
            canvas.drawArc(arcRect, startDeg + segSweep * i, segSweep + 0.6f, false, strokePaint);
        }
    }

    /**
     * خط تقدّم مستقيم بتوهّج وتدرّج على طوله كما في القوس. (x1,y1) بداية التقدّم و(x2,y2) نهايته
     * الكلية.
     */
    private void drawProgressLine(
            Canvas canvas, float x1, float y1, float x2, float y2, float stroke) {
        if (fraction <= 0f) return;
        float endX = x1 + (x2 - x1) * fraction;
        float endY = y1 + (y2 - y1) * fraction;
        int glow = colors.effectiveGlowColor(colorPhase);
        if (ClockColorLogic.alpha(glow) > 0) {
            strokePaint.setStrokeWidth(stroke + dpF(7));
            strokePaint.setColor(glow);
            canvas.drawLine(x1, y1, endX, endY, strokePaint);
        }
        strokePaint.setStrokeWidth(stroke);
        if (!colors.gradientEnabled) {
            strokePaint.setColor(activeColor());
            canvas.drawLine(x1, y1, endX, endY, strokePaint);
            return;
        }
        int segments = 40;
        for (int i = 0; i < segments; i++) {
            float t0 = fraction * i / segments;
            float t1 = fraction * (i + 1) / segments;
            strokePaint.setColor(progressColorAt((t0 + t1) / 2f));
            canvas.drawLine(
                    x1 + (x2 - x1) * t0,
                    y1 + (y2 - y1) * t0,
                    x1 + (x2 - x1) * t1,
                    y1 + (y2 - y1) * t1,
                    strokePaint);
        }
    }

    /** علامات تدريج شعاعية حول قوس/حلقة. */
    private void drawTicks(
            Canvas canvas,
            float cx,
            float cy,
            float radius,
            float stroke,
            float startDeg,
            float sweepDeg) {
        int count = profile().tickCount;
        if (count <= 0 || radius <= 0f) return;
        strokePaint.setColor(withAlpha(colors.borderColor, 170));
        strokePaint.setStrokeWidth(Math.max(1f, dpF(2)));
        float inner = radius - stroke / 2f + dpF(2);
        float outer = radius + stroke / 2f - dpF(2);
        if (outer <= inner) {
            inner = radius - dpF(3);
            outer = radius + dpF(3);
        }
        for (int i = 0; i < count; i++) {
            float t =
                    sweepDeg >= 360f
                            ? i / (float) count
                            : (count == 1 ? 0f : i / (float) (count - 1));
            double angle = Math.toRadians(startDeg + sweepDeg * t);
            canvas.drawLine(
                    cx + (float) Math.cos(angle) * inner,
                    cy + (float) Math.sin(angle) * inner,
                    cx + (float) Math.cos(angle) * outer,
                    cy + (float) Math.sin(angle) * outer,
                    strokePaint);
        }
    }

    /**
     * مؤشر قوسي حسب موضعه: نقطة ممتلئة متحركة مع التقدّم، أو علامة ثابتة عند البداية/النهاية، أو لا
     * شيء.
     */
    private void drawArcMarker(
            Canvas canvas,
            float cx,
            float cy,
            float radius,
            float stroke,
            float startDeg,
            float sweepDeg) {
        int mode = profile().markerMode;
        if (mode == ClockDisplayLogic.MARKER_NONE || radius <= 0f) {
            return;
        }
        float angleDeg;
        if (mode == ClockDisplayLogic.MARKER_START) {
            angleDeg = startDeg;
        } else if (mode == ClockDisplayLogic.MARKER_END) {
            angleDeg = startDeg + sweepDeg;
        } else {
            angleDeg = startDeg + sweepDeg * fraction;
        }
        double angle = Math.toRadians(angleDeg);
        float x = cx + (float) Math.cos(angle) * radius;
        float y = cy + (float) Math.sin(angle) * radius;
        if (mode == ClockDisplayLogic.MARKER_MOVING_DOT) {
            float dotR = Math.min(stroke * 0.55f, dpF(16));
            fillPaint.setColor(backingOpaqueColor());
            canvas.drawCircle(x, y, dotR, fillPaint);
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(x, y, dotR * 0.76f, fillPaint);
        } else {
            strokePaint.setColor(colors.indicatorColor);
            strokePaint.setStrokeWidth(Math.max(1.5f, dpF(2.5f)));
            float inner = radius - stroke * 0.6f;
            float outer = radius + stroke * 0.5f;
            canvas.drawLine(
                    cx + (float) Math.cos(angle) * inner,
                    cy + (float) Math.sin(angle) * inner,
                    cx + (float) Math.cos(angle) * outer,
                    cy + (float) Math.sin(angle) * outer,
                    strokePaint);
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(x, y, Math.max(dpF(2.5f), stroke * 0.22f), fillPaint);
        }
    }

    /** مؤشر على خط مستقيم من (x1,y1) إلى (x2,y2) باتجاه التقدّم. */
    private void drawLinearMarker(
            Canvas canvas, float x1, float y1, float x2, float y2, float stroke) {
        int mode = profile().markerMode;
        if (mode == ClockDisplayLogic.MARKER_NONE) return;
        float t =
                mode == ClockDisplayLogic.MARKER_START
                        ? 0f
                        : mode == ClockDisplayLogic.MARKER_END ? 1f : fraction;
        float x = x1 + (x2 - x1) * t;
        float y = y1 + (y2 - y1) * t;
        if (mode == ClockDisplayLogic.MARKER_MOVING_DOT) {
            float dotR = Math.min(stroke * 0.62f, dpF(15));
            fillPaint.setColor(backingOpaqueColor());
            canvas.drawCircle(x, y, dotR, fillPaint);
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(x, y, dotR * 0.78f, fillPaint);
        } else {
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(x, y, Math.max(dpF(3), stroke * 0.34f), fillPaint);
            strokePaint.setColor(backingOpaqueColor());
            strokePaint.setStrokeWidth(Math.max(1f, dpF(1.5f)));
            canvas.drawCircle(x, y, Math.max(dpF(3), stroke * 0.34f), strokePaint);
        }
    }

    // ---------- الأشكال الدائرية ----------

    private void drawRing(Canvas canvas, float cx, float cy) {
        float radius = layout.radius;
        float stroke = layout.strokePx;
        drawDisc(canvas, cx, cy, layout.discRadius);
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        strokePaint.setStrokeWidth(stroke);
        strokePaint.setColor(colors.trackColor);
        canvas.drawArc(arcRect, 0, 360, false, strokePaint);
        drawTicks(canvas, cx, cy, radius, stroke, -90f, 360f);
        drawProgressArc(canvas, -90f, 360f, stroke);
        drawArcMarker(canvas, cx, cy, radius, stroke, -90f, 360f);
        float textWidth = Math.max(dpF(40), layout.discRadius * 1.84f);
        drawTextBlock(
                canvas,
                cx,
                cy,
                textWidth,
                layout.discRadius * 1.7f,
                Math.min(layout.boxW, layout.boxH) * 0.20f * fontFactor());
    }

    private void drawDoubleRing(Canvas canvas, float cx, float cy) {
        float radius = layout.radius;
        float stroke = layout.strokePx;
        float innerRadius = layout.innerRadius;
        float innerStroke = Math.max(dpF(3), stroke * 0.55f);
        float discR = Math.max(0f, innerRadius - innerStroke / 2f - layout.gapPx * 0.4f);
        drawDisc(canvas, cx, cy, discR);

        // الحلقة الخارجية: تقدّم الجلسة كلها
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        strokePaint.setStrokeWidth(stroke);
        strokePaint.setColor(colors.trackColor);
        canvas.drawArc(arcRect, 0, 360, false, strokePaint);
        drawTicks(canvas, cx, cy, radius, stroke, -90f, 360f);
        drawProgressArc(canvas, -90f, 360f, stroke);
        drawArcMarker(canvas, cx, cy, radius, stroke, -90f, 360f);

        // الحلقة الداخلية: ثواني الدقيقة الحالية بلون أهدأ
        if (innerRadius > dpF(12)) {
            arcRect.set(cx - innerRadius, cy - innerRadius, cx + innerRadius, cy + innerRadius);
            strokePaint.setStrokeWidth(innerStroke);
            strokePaint.setColor(withAlpha(colors.trackColor, 170));
            canvas.drawArc(arcRect, 0, 360, false, strokePaint);
            if (secondsFraction > 0f) {
                strokePaint.setColor(withAlpha(colors.indicatorColor, 165));
                canvas.drawArc(arcRect, -90, 360f * secondsFraction, false, strokePaint);
            }
        }
        float textWidth = Math.max(dpF(40), discR * 1.84f);
        drawTextBlock(
                canvas,
                cx,
                cy,
                textWidth,
                discR * 1.7f,
                Math.min(layout.boxW, layout.boxH) * 0.17f * fontFactor());
    }

    private void drawArc(Canvas canvas, float cx, float cy) {
        ClockDisplayLogic.StyleProfile p = profile();
        float radius = layout.radius;
        float stroke = layout.strokePx;
        float sweep = p.sweepDeg;
        float start = ClockDisplayLogic.arcStartDeg(p.sweepDeg);
        // قوس مفتوح من الأسفل: المركز أخفض قليلاً لتوازن بصري
        float centerY = sweep >= 360f ? cy : cy + radius * 0.10f;
        centerY = Math.min(centerY, cy + layout.boxH / 2f - radius * 0.55f);
        drawDisc(canvas, cx, centerY, layout.discRadius);
        arcRect.set(cx - radius, centerY - radius, cx + radius, centerY + radius);
        strokePaint.setStrokeWidth(stroke);
        strokePaint.setColor(colors.trackColor);
        canvas.drawArc(arcRect, start, sweep, false, strokePaint);
        drawTicks(canvas, cx, centerY, radius, stroke, start, sweep);
        drawProgressArc(canvas, start, sweep, stroke);
        drawArcMarker(canvas, cx, centerY, radius, stroke, start, sweep);
        float textWidth = Math.max(dpF(40), layout.discRadius * 1.84f);
        drawTextBlock(
                canvas,
                cx,
                centerY,
                textWidth,
                layout.discRadius * 1.7f,
                Math.min(layout.boxW, layout.boxH) * 0.19f * fontFactor());
    }

    private void drawPieSector(Canvas canvas, float cx, float cy) {
        ClockDisplayLogic.StyleProfile p = profile();
        float radius = layout.radius + layout.strokePx / 2f;
        float start = ClockDisplayLogic.arcStartDeg(p.sweepDeg);
        // القطاع المتبقي باهت والمكتمل ملوّن، بحدّ خارجي واضح
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        fillPaint.setColor(withAlpha(colors.trackColor, 90));
        canvas.drawArc(arcRect, start, p.sweepDeg, true, fillPaint);
        if (fraction > 0f) {
            // قطاع مكتمل بمقاطع تدرّج وتوهّج على حافته
            int glow = colors.effectiveGlowColor(colorPhase);
            if (ClockColorLogic.alpha(glow) > 0) {
                strokePaint.setColor(glow);
                strokePaint.setStrokeWidth(dpF(7));
                canvas.drawArc(
                        arcRect,
                        start,
                        ClockDisplayLogic.sweepAngleDeg(fraction, p.sweepDeg),
                        false,
                        strokePaint);
            }
            int segments = colors.gradientEnabled ? 40 : 1;
            float segSweep = ClockDisplayLogic.sweepAngleDeg(fraction, p.sweepDeg) / segments;
            for (int i = 0; i < segments; i++) {
                float at = fraction * (i + 0.5f) / segments;
                fillPaint.setColor(withAlpha(progressColorAt(at), 195));
                canvas.drawArc(arcRect, start + segSweep * i, segSweep + 0.6f, true, fillPaint);
            }
        }
        strokePaint.setColor(colors.borderColor);
        strokePaint.setStrokeWidth(Math.max(1f, dpF(1.5f)));
        canvas.drawArc(arcRect, start, p.sweepDeg, true, strokePaint);
        drawTicks(canvas, cx, cy, layout.radius, layout.strokePx, start, p.sweepDeg);
        drawArcMarker(canvas, cx, cy, layout.radius, layout.strokePx, start, p.sweepDeg);
        // قرص مركزي يحفظ مقروئية الأرقام فوق القطاع
        float discR = Math.max(dpF(30), radius * 0.56f - layout.gapPx * 0.3f);
        drawDisc(canvas, cx, cy, discR);
        drawTextBlock(
                canvas,
                cx,
                cy,
                discR * 1.84f,
                discR * 1.7f,
                Math.min(layout.boxW, layout.boxH) * 0.18f * fontFactor());
    }

    // ---------- أشكال رقمية ولوحية ----------

    private void drawDigits(Canvas canvas, float cx, float cy, boolean huge) {
        drawPanel(canvas, cx, cy);
        float maxWidth = layout.boxW - dpF(28);
        float desired =
                huge ? layout.boxW * 0.30f * fontFactor() : layout.boxH * 0.42f * fontFactor();
        float textCy = huge ? cy - layout.boxH * 0.06f : cy;
        drawTextBlock(canvas, cx, textCy, maxWidth, layout.boxH * (huge ? 0.72f : 0.86f), desired);
        if (huge) {
            // شريط تقدّم رفيع أسفل الأرقام الضخمة
            float barW = layout.boxW - dpF(48);
            float barY = cy + layout.boxH / 2f - dpF(20);
            float barH = Math.max(dpF(3), layout.strokePx * 0.45f);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float startX = rtl ? cx + barW / 2f : cx - barW / 2f;
            float endX = rtl ? cx - barW / 2f : cx + barW / 2f;
            strokePaint.setStrokeWidth(barH);
            strokePaint.setColor(colors.trackColor);
            canvas.drawLine(cx - barW / 2f, barY, cx + barW / 2f, barY, strokePaint);
            drawProgressLine(canvas, startX, barY, endX, barY, barH);
            drawLinearMarker(canvas, startX, barY, endX, barY, barH * 2f);
        }
    }

    private void drawMinimal(Canvas canvas, float cx, float cy) {
        drawPanel(canvas, cx, cy);
        drawTextBlock(
                canvas,
                cx,
                cy - layout.boxH * 0.10f,
                layout.boxW - dpF(28),
                layout.boxH * 0.68f,
                layout.boxH * 0.34f * fontFactor());
        float barW = layout.boxW - dpF(48);
        float barY = cy + layout.boxH / 2f - dpF(18);
        float barH = Math.max(dpF(3), layout.strokePx * 0.5f);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float startX = rtl ? cx + barW / 2f : cx - barW / 2f;
        float endX = rtl ? cx - barW / 2f : cx + barW / 2f;
        strokePaint.setStrokeWidth(barH);
        strokePaint.setColor(colors.trackColor);
        canvas.drawLine(cx - barW / 2f, barY, cx + barW / 2f, barY, strokePaint);
        drawProgressLine(canvas, startX, barY, endX, barY, barH);
        drawLinearMarker(canvas, startX, barY, endX, barY, barH * 2f);
    }

    private void drawIndustrial(Canvas canvas, float cx, float cy) {
        drawPanel(canvas, cx, cy);
        // براغي زوايا صغيرة بطابع صناعي
        float inset = dpF(12);
        float screwR = dpF(3.5f);
        fillPaint.setColor(withAlpha(colors.borderColor, 200));
        float left = cx - layout.boxW / 2f + inset;
        float right = cx + layout.boxW / 2f - inset;
        float top = cy - layout.boxH / 2f + inset;
        float bottom = cy + layout.boxH / 2f - inset;
        canvas.drawCircle(left, top, screwR, fillPaint);
        canvas.drawCircle(right, top, screwR, fillPaint);
        canvas.drawCircle(left, bottom, screwR, fillPaint);
        canvas.drawCircle(right, bottom, screwR, fillPaint);

        drawTextBlock(
                canvas,
                cx,
                cy - layout.boxH * 0.10f,
                layout.boxW - dpF(40),
                layout.boxH * 0.62f,
                layout.boxH * 0.36f * fontFactor());

        // شريط مقسّم لقطع منفصلة كما في العدّادات الصناعية
        int segments = 24;
        float barW = layout.boxW - dpF(48);
        float segGap = dpF(3);
        float segW = (barW - segGap * (segments - 1)) / segments;
        float segH = Math.max(dpF(6), layout.strokePx * 0.8f);
        float barY = cy + layout.boxH / 2f - dpF(24);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int filled = Math.round(fraction * segments);
        for (int i = 0; i < segments; i++) {
            float x =
                    rtl
                            ? cx + barW / 2f - (i + 1) * segW - i * segGap
                            : cx - barW / 2f + i * (segW + segGap);
            // كل قطعة بلون تدرّج موضعها، وتوهّج خلف الممتلئة
            fillPaint.setColor(
                    i < filled
                            ? progressColorAt((i + 0.5f) / segments)
                            : withAlpha(colors.trackColor, 170));
            arcRect.set(x, barY - segH / 2f, x + segW, barY + segH / 2f);
            float corner = Math.min(segW, segH) * 0.25f;
            canvas.drawRoundRect(arcRect, corner, corner, fillPaint);
        }
    }

    private void drawHourglass(Canvas canvas, float cx, float cy) {
        ClockDisplayLogic.StyleProfile p = profile();
        drawPanel(canvas, cx, cy);
        float pad = dpF(16);
        float glassH = layout.boxH * 0.64f;
        float glassTop = cy - layout.boxH / 2f + pad;
        float glassBottom = glassTop + glassH;
        float neckY = glassTop + glassH / 2f;
        float bulbH = glassH / 2f;
        // عرض البصلة من العنصر الثانوي، مقيّداً داخل اللوحة
        float bulbHalf =
                Math.min(
                        layout.boxW / 2f - pad,
                        layout.boxW * 0.20f + layout.boxW * 0.22f * p.secondaryPct / 100f);
        float neckHalf = Math.max(dpF(4), bulbHalf * 0.14f);

        // رمل علوي متبقٍ: شبه منحرف يضيق نحو العنق
        float topFrac = ClockDisplayLogic.hourglassTopFraction(fraction);
        if (topFrac > 0.005f) {
            float surfaceY = neckY - bulbH * topFrac;
            float surfaceHalf = neckHalf + (bulbHalf - neckHalf) * topFrac;
            path.reset();
            path.moveTo(cx - surfaceHalf, surfaceY);
            path.lineTo(cx + surfaceHalf, surfaceY);
            path.lineTo(cx + neckHalf, neckY);
            path.lineTo(cx - neckHalf, neckY);
            path.close();
            fillPaint.setColor(withAlpha(progressColorAt(0f), 205));
            canvas.drawPath(path, fillPaint);
        }
        // كومة سفلية تنمو مع التقدّم
        float pileH = bulbH * 0.88f * fraction;
        if (pileH > dpF(1)) {
            float pileTop = glassBottom - pileH;
            float pileHalf = neckHalf + (bulbHalf - neckHalf) * Math.min(1f, fraction * 1.15f);
            path.reset();
            path.moveTo(cx - bulbHalf * 0.96f, glassBottom);
            path.lineTo(cx - pileHalf * 0.35f, pileTop);
            path.lineTo(cx + pileHalf * 0.35f, pileTop);
            path.lineTo(cx + bulbHalf * 0.96f, glassBottom);
            path.close();
            fillPaint.setColor(withAlpha(progressColor(), 205));
            canvas.drawPath(path, fillPaint);
        }
        // خيط رمل سائل أثناء الجريان فقط
        if (ClockDisplayLogic.hourglassStreaming(fraction, running)) {
            strokePaint.setColor(withAlpha(colors.indicatorColor, 190));
            strokePaint.setStrokeWidth(Math.max(1f, dpF(2)));
            canvas.drawLine(cx, neckY, cx, glassBottom - pileH, strokePaint);
        }
        // هيكل زجاجي وقاعدتان
        path.reset();
        path.moveTo(cx - bulbHalf, glassTop);
        path.lineTo(cx + bulbHalf, glassTop);
        path.lineTo(cx + neckHalf, neckY);
        path.lineTo(cx + bulbHalf, glassBottom);
        path.lineTo(cx - bulbHalf, glassBottom);
        path.lineTo(cx - neckHalf, neckY);
        path.close();
        strokePaint.setColor(colors.borderColor);
        strokePaint.setStrokeWidth(Math.max(dpF(2), layout.strokePx * 0.32f));
        canvas.drawPath(path, strokePaint);
        strokePaint.setColor(activeColor());
        strokePaint.setStrokeWidth(Math.max(dpF(4), layout.strokePx * 0.55f));
        canvas.drawLine(
                cx - bulbHalf - dpF(8), glassTop, cx + bulbHalf + dpF(8), glassTop, strokePaint);
        canvas.drawLine(
                cx - bulbHalf - dpF(8),
                glassBottom,
                cx + bulbHalf + dpF(8),
                glassBottom,
                strokePaint);

        float textAreaH = layout.boxH - glassH - pad * 1.6f;
        float textCy = glassBottom + pad * 0.4f + textAreaH / 2f;
        drawTextBlock(
                canvas,
                cx,
                textCy,
                layout.boxW - dpF(24),
                textAreaH,
                layout.boxH * 0.115f * fontFactor());
    }

    private void drawPulseWave(Canvas canvas, float cx, float cy) {
        ClockDisplayLogic.StyleProfile p = profile();
        drawPanel(canvas, cx, cy);
        drawTextBlock(
                canvas,
                cx,
                cy - layout.boxH * 0.20f,
                layout.boxW - dpF(28),
                layout.boxH * 0.52f,
                layout.boxH * 0.30f * fontFactor());

        float padX = dpF(24);
        float left = cx - layout.boxW / 2f + padX;
        float right = cx + layout.boxW / 2f - padX;
        float waveY = cy + layout.boxH * 0.26f;
        float amplitude =
                Math.min(
                        layout.boxH * 0.20f,
                        layout.boxH * 0.10f + layout.boxH * 0.16f * p.secondaryPct / 100f);
        float phase;
        if (p.motion == ClockDisplayLogic.MOTION_SECOND_STEP) {
            phase = (elapsedMs / 1000L % 4L) / 4f;
        } else {
            phase =
                    ClockDisplayLogic.wavePhase(
                            SystemClock.elapsedRealtime(), running, p.motionSpeedPct);
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int steps = 72;
        // مسار كامل بلون المسار، ثم توهّج، ثم جزء مكتمل
        // بمقاطع تدرّج حتى كسر التقدّم
        for (int pass = 0; pass < 3; pass++) {
            float upto = pass == 0 ? 1f : fraction;
            if (pass > 0 && upto <= 0f) break;
            int glow = colors.effectiveGlowColor(colorPhase);
            if (pass == 1 && ClockColorLogic.alpha(glow) <= 0) {
                continue;
            }
            int limit = Math.max(1, Math.round(steps * upto));
            if (pass < 2 || !colors.gradientEnabled) {
                path.reset();
                for (int i = 0; i <= limit; i++) {
                    float t = i / (float) steps;
                    float x = rtl ? right - (right - left) * t : left + (right - left) * t;
                    float y = waveY + ClockDisplayLogic.waveOffsetY(t, phase, amplitude);
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                strokePaint.setColor(
                        pass == 0
                                ? withAlpha(colors.trackColor, 200)
                                : pass == 1 ? glow : activeColor());
                strokePaint.setStrokeWidth(
                        pass == 0
                                ? Math.max(dpF(2), layout.strokePx * 0.4f)
                                : pass == 1
                                        ? Math.max(dpF(3), layout.strokePx * 0.62f) + dpF(7)
                                        : Math.max(dpF(3), layout.strokePx * 0.62f));
                canvas.drawPath(path, strokePaint);
            } else {
                strokePaint.setStrokeWidth(Math.max(dpF(3), layout.strokePx * 0.62f));
                for (int i = 0; i < limit; i++) {
                    float t0 = i / (float) steps;
                    float t1 = (i + 1) / (float) steps;
                    float x0 = rtl ? right - (right - left) * t0 : left + (right - left) * t0;
                    float x1 = rtl ? right - (right - left) * t1 : left + (right - left) * t1;
                    strokePaint.setColor(progressColorAt((t0 + t1) / 2f));
                    canvas.drawLine(
                            x0,
                            waveY + ClockDisplayLogic.waveOffsetY(t0, phase, amplitude),
                            x1,
                            waveY + ClockDisplayLogic.waveOffsetY(t1, phase, amplitude),
                            strokePaint);
                }
            }
        }
        float markerX = rtl ? right - (right - left) * fraction : left + (right - left) * fraction;
        float markerY = waveY + ClockDisplayLogic.waveOffsetY(fraction, phase, amplitude);
        // مؤشر الموجة عند نقطة التقدّم على المنحنى نفسه
        int mode = p.markerMode;
        if (mode == ClockDisplayLogic.MARKER_MOVING_DOT) {
            fillPaint.setColor(backingOpaqueColor());
            canvas.drawCircle(markerX, markerY, dpF(7), fillPaint);
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(markerX, markerY, dpF(5), fillPaint);
        } else if (mode != ClockDisplayLogic.MARKER_NONE) {
            float t = mode == ClockDisplayLogic.MARKER_START ? 0f : 1f;
            float x = rtl ? right - (right - left) * t : left + (right - left) * t;
            float y = waveY + ClockDisplayLogic.waveOffsetY(t, phase, amplitude);
            fillPaint.setColor(colors.indicatorColor);
            canvas.drawCircle(x, y, dpF(4.5f), fillPaint);
        }
    }

    private void drawLinearH(Canvas canvas, float cx, float cy) {
        drawPanel(canvas, cx, cy);
        drawTextBlock(
                canvas,
                cx,
                cy - layout.boxH * 0.14f,
                layout.boxW - dpF(28),
                layout.boxH * 0.60f,
                layout.boxH * 0.36f * fontFactor());
        float barW = layout.boxW - dpF(56);
        float barY = cy + layout.boxH * 0.30f;
        float barH = Math.min(layout.boxH * 0.20f, Math.max(dpF(6), layout.strokePx * 1.15f));
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float startX = rtl ? cx + barW / 2f : cx - barW / 2f;
        float endX = rtl ? cx - barW / 2f : cx + barW / 2f;
        strokePaint.setStrokeWidth(barH);
        strokePaint.setColor(colors.trackColor);
        canvas.drawLine(cx - barW / 2f, barY, cx + barW / 2f, barY, strokePaint);
        // علامات تدريج عمودية صغيرة فوق الشريط
        int ticks = profile().tickCount;
        if (ticks > 1) {
            strokePaint.setColor(withAlpha(colors.borderColor, 190));
            strokePaint.setStrokeWidth(Math.max(1f, dpF(2)));
            for (int i = 0; i < ticks; i++) {
                float x = cx - barW / 2f + barW * i / (ticks - 1f);
                canvas.drawLine(
                        x, barY - barH / 2f - dpF(7), x, barY - barH / 2f - dpF(2), strokePaint);
            }
        }
        drawProgressLine(canvas, startX, barY, endX, barY, barH);
        drawLinearMarker(canvas, startX, barY, endX, barY, barH);
    }

    private void drawLinearV(Canvas canvas, float cx, float cy) {
        drawPanel(canvas, cx, cy);
        float textAreaH = layout.boxH * 0.30f;
        drawTextBlock(
                canvas,
                cx,
                cy - layout.boxH / 2f + textAreaH / 2f + dpF(6),
                layout.boxW - dpF(20),
                textAreaH,
                layout.boxW * 0.30f * fontFactor());
        float barTop = cy - layout.boxH / 2f + textAreaH + dpF(14);
        float barBottom = cy + layout.boxH / 2f - dpF(22);
        float barH = Math.max(dpF(20), barBottom - barTop);
        barTop = barBottom - barH;
        float barW = Math.min(layout.boxW * 0.30f, Math.max(dpF(8), layout.strokePx * 1.15f));
        strokePaint.setStrokeWidth(barW);
        strokePaint.setColor(colors.trackColor);
        canvas.drawLine(cx, barTop, cx, barBottom, strokePaint);
        int ticks = profile().tickCount;
        if (ticks > 1) {
            strokePaint.setColor(withAlpha(colors.borderColor, 190));
            strokePaint.setStrokeWidth(Math.max(1f, dpF(2)));
            for (int i = 0; i < ticks; i++) {
                float y = barTop + barH * i / (ticks - 1f);
                canvas.drawLine(
                        cx + barW / 2f + dpF(4), y, cx + barW / 2f + dpF(10), y, strokePaint);
            }
        }
        // الامتلاء من الأسفل إلى الأعلى كعمود يرتفع
        drawProgressLine(canvas, cx, barBottom, cx, barTop, barW);
        drawLinearMarker(canvas, cx, barBottom, cx, barTop, barW);
    }

    // ---------- كتلة النصوص والأرقام أحادية العرض ----------

    /**
     * مرحلة (إن فُعّلت) فوق الوقت ووصف ونقاط جولات تحته، كلها متمركزة ومصغّرة لتناسب العرض
     * والارتفاع المتاحين فلا تُقص أبداً. الأرقام تُرسم LTR ضمنياً في الاتجاهين، والثواني الجانبية
     * على جهة النهاية (يساراً في RTL).
     */
    /** حدّ نص محيط مزدوج: يفصل الحروف والأرقام عن أي خلفية. */
    private void drawOutlinedText(Canvas canvas, String text, float x, float y, Paint paint) {
        drawOutlinedText(canvas, text, x, y, paint, false);
    }

    private void drawOutlinedText(
            Canvas canvas, String text, float x, float y, Paint paint, boolean digits) {
        int fill = paint.getColor();
        float size = paint.getTextSize();
        double lum =
                (0.299 * android.graphics.Color.red(fill)
                                + 0.587 * android.graphics.Color.green(fill)
                                + 0.114 * android.graphics.Color.blue(fill))
                        / 255.0;
        int customOutline =
                digits
                        ? UiPrefs.digitsOutlineColor(getContext())
                        : UiPrefs.textOutlineColor(getContext());
        int outline =
                customOutline != 0
                        ? customOutline
                        : lum > 0.45 ? 0xFF14100C : 0xFFF5EFE6;
        Paint.Style oldStyle = paint.getStyle();
        float oldWidth = paint.getStrokeWidth();
        Paint.Join oldJoin = paint.getStrokeJoin();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setShadowLayer(0f, 0f, 0f, 0);
        paint.setColor(withAlpha(outline, 170));
        paint.setStrokeWidth(Math.max(2f, size * 0.22f));
        canvas.drawText(text, x, y, paint);
        paint.setColor(outline);
        paint.setStrokeWidth(Math.max(1.2f, size * 0.11f));
        canvas.drawText(text, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawText(text, x, y, paint);
        paint.setStyle(oldStyle);
        paint.setStrokeWidth(oldWidth);
        paint.setStrokeJoin(oldJoin);
    }

    private void drawTextBlock(
            Canvas canvas,
            float cx,
            float cy,
            float maxWidth,
            float maxHeight,
            float desiredTimeSizePx) {
        ClockDisplayLogic.StyleProfile p = profile();
        float font = fontFactor();
        boolean showDots = ClockDisplayLogic.shouldShowRoundDots(p.showRounds, totalRounds);
        boolean showPhase = p.showPhase && !phaseLabel.isEmpty();
        boolean showDesc = p.showDescription;
        float phaseSize = dpF(15) * font;
        float descSize = dpF(13) * font;
        float dotsHeight = showDots ? dpF(18) * font : 0f;
        float phaseHeight = showPhase ? phaseSize * 1.45f : 0f;
        float descHeight = showDesc ? descSize * 1.45f : 0f;

        float fittedTime = fitTimeSize(desiredTimeSizePx, maxWidth);
        float blockH = phaseHeight + fittedTime * 1.12f + descHeight + dotsHeight;
        float scale = 1f;
        if (maxHeight > 0f && blockH > maxHeight) {
            scale = Math.max(0.5f, maxHeight / blockH);
            fittedTime *= scale;
            phaseSize *= scale;
            descSize *= scale;
            phaseHeight *= scale;
            descHeight *= scale;
            dotsHeight *= scale;
            blockH = phaseHeight + fittedTime * 1.12f + descHeight + dotsHeight;
        }
        float top = cy - blockH / 2f;

        if (showPhase) {
            float fittedPhase = fitPlainTextSize(phaseLabel, phaseSize, maxWidth, false);
            textPaint.setTypeface(appFont(false));
            textPaint.setFakeBoldText(false);
            textPaint.setFontFeatureSettings("");
            textPaint.setTextSize(fittedPhase);
            textPaint.setColor(activeColor());
            textPaint.setTextAlign(Paint.Align.CENTER);
            drawOutlinedText(canvas, phaseLabel, cx, top + fittedPhase, textPaint);
        }

        float timeBaseline = top + phaseHeight + fittedTime;
        drawTimeText(canvas, cx, timeBaseline, fittedTime);

        float cursor = timeBaseline + fittedTime * 0.12f;
        if (showDesc) {
            String desc =
                    I18n.t(getContext(), "اكتمل")
                            + " "
                            + I18n.tf(
                                    getContext(), "%s٪", ClockDisplayLogic.percentValue(fraction));
            float fittedDesc = fitPlainTextSize(desc, descSize, maxWidth, false);
            textPaint.setTypeface(appFont(false));
            textPaint.setFakeBoldText(false);
            textPaint.setFontFeatureSettings("");
            textPaint.setTextSize(fittedDesc);
            textPaint.setColor(colors.textColor);
            textPaint.setTextAlign(Paint.Align.CENTER);
            drawOutlinedText(canvas, desc, cx, cursor + fittedDesc, textPaint);
            cursor += descHeight;
        }
        if (showDots) {
            drawRoundDots(canvas, cx, cursor + dotsHeight * 0.62f, maxWidth);
        }
    }

    /**
     * نقاط الجولات: ممتلئة للمكتملة، وحلقة للجارية، وباهتة للباقية. في RTL يبدأ الامتلاء من اليمين.
     */
    private void drawRoundDots(Canvas canvas, float cx, float cy, float maxWidth) {
        int count = ClockDisplayLogic.roundDotCount(totalRounds);
        if (count <= 0) return;
        int filled = ClockDisplayLogic.filledRoundDots(completedRounds, totalRounds);
        int current = ClockDisplayLogic.currentRoundDot(completedRounds, totalRounds);
        float font = fontFactor();
        float dotR = dpF(4.5f) * font;
        float gap = dpF(16) * font;
        float totalW = gap * (count - 1);
        if (totalW > maxWidth && count > 1) {
            gap = maxWidth / (count - 1);
            dotR = Math.min(dotR, gap * 0.32f);
            totalW = gap * (count - 1);
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int outer = UiPrefs.dotOuterColor(getContext());
        int inner = UiPrefs.dotInnerColor(getContext());
        if (outer == 0) outer = 0xFF14100C;
        if (inner == 0) inner = 0xFFF5EFE6;
        for (int i = 0; i < count; i++) {
            float offset = i * gap - totalW / 2f;
            float x = rtl ? cx - offset : cx + offset;
            strokePaint.setColor(outer);
            strokePaint.setStrokeWidth(Math.max(1.4f, dpF(1.8f)));
            canvas.drawCircle(x, cy, dotR + dpF(1f), strokePaint);
            strokePaint.setColor(inner);
            strokePaint.setStrokeWidth(Math.max(1f, dpF(1.1f)));
            canvas.drawCircle(x, cy, dotR, strokePaint);
            if (i < filled) {
                fillPaint.setColor(activeColor());
                canvas.drawCircle(x, cy, dotR * 0.82f, fillPaint);
            } else if (i == current) {
                strokePaint.setColor(colors.indicatorColor);
                strokePaint.setStrokeWidth(Math.max(1.2f, dpF(1.6f)));
                canvas.drawCircle(x, cy, dotR * 0.62f, strokePaint);
            } else {
                fillPaint.setColor(withAlpha(colors.borderColor, 190));
                canvas.drawCircle(x, cy, dotR * 0.55f, fillPaint);
            }
        }
    }

    /** تجهيز قلم الأرقام: خط ووزن وميزة tabular وحجم ولون. */
    private void prepareDigitPaint(float sizePx, int color) {
        ClockDisplayLogic.StyleProfile p = profile();
        textPaint.setTypeface(digitTypeface(p.digitStyle, p.digitWeight));
        textPaint.setFakeBoldText(p.digitWeight == ClockDisplayLogic.WEIGHT_EXTRA);
        textPaint.setFontFeatureSettings(p.tabular ? "tnum" : "");
        textPaint.setTextSize(sizePx);
        textPaint.setColor(color);
        textPaint.setTextAlign(Paint.Align.CENTER);
        // توهّج الأرقام ظلٌّ بلون توهّج المرحلة إن فُعّل
        int glow = colors.effectiveGlowColor(colorPhase);
        if (ClockColorLogic.alpha(glow) > 0) {
            textPaint.setShadowLayer(dpF(6), 0f, 0f, glow);
        } else {
            textPaint.setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    /**
     * عرض نص رقمي: بالأحادي مجموع خانات ثابتة (أثخن رقم لكل خانة) فلا اهتزاز، وبدونه قياس الخط
     * الطبيعي.
     */
    private float measureDigitText(String text, float sizePx) {
        prepareDigitPaint(sizePx, colors.digitsColor);
        if (!profile().tabular) {
            return textPaint.measureText(text);
        }
        float digitAdvance = 0f;
        for (char c = '0'; c <= '9'; c++) {
            digitAdvance = Math.max(digitAdvance, textPaint.measureText(String.valueOf(c)));
        }
        float colonAdvance = textPaint.measureText(":");
        return ClockDisplayLogic.tabularTextWidth(text, digitAdvance, colonAdvance, digitAdvance);
    }

    /** رسم نص رقمي متمركزاً حول cx، خانة خانة إن كان أحادياً. */
    private void drawDigitText(
            Canvas canvas, String text, float cx, float baseline, float sizePx, int color) {
        prepareDigitPaint(sizePx, color);
        if (!profile().tabular) {
            drawOutlinedText(canvas, text, cx, baseline, textPaint, true);
            return;
        }
        float digitAdvance = 0f;
        for (char c = '0'; c <= '9'; c++) {
            digitAdvance = Math.max(digitAdvance, textPaint.measureText(String.valueOf(c)));
        }
        float colonAdvance = textPaint.measureText(":");
        float totalW =
                ClockDisplayLogic.tabularTextWidth(text, digitAdvance, colonAdvance, digitAdvance);
        float startX = cx - totalW / 2f;
        for (int i = 0; i < text.length(); i++) {
            float center =
                    startX
                            + ClockDisplayLogic.tabularCharCenterOffset(
                                    text, i, digitAdvance, colonAdvance, digitAdvance);
            drawOutlinedText(canvas, String.valueOf(text.charAt(i)), center, baseline, textPaint, true);
        }
    }

    /** عرض الوقت كاملاً مع ثوانيه الجانبية إن وجدت. */
    private float measureTimeWidth(float mainSizePx) {
        float mainW = measureDigitText(parts.main, mainSizePx);
        if (!parts.hasSideSeconds()) return mainW;
        float secSize = mainSizePx * 0.42f;
        float secW = measureDigitText(parts.seconds, secSize);
        return mainW + mainSizePx * 0.14f + secW;
    }

    /** تصغير حجم الوقت حتى يناسب العرض؛ لا قصّ ولا تجاوز أبداً. */
    private float fitTimeSize(float desiredPx, float maxWidth) {
        float size = Math.max(dpF(11), desiredPx);
        if (maxWidth <= 0f) return size;
        float measured = measureTimeWidth(size);
        if (measured > maxWidth) {
            size = Math.max(dpF(11), size * maxWidth / measured);
            // قياس ثانٍ بعد التصغير لاختلاف تقريب الخطوط
            measured = measureTimeWidth(size);
            if (measured > maxWidth) {
                size = Math.max(dpF(9), size * maxWidth / measured);
            }
        }
        return size;
    }

    /** رسم الوقت: رئيسي كبير وثوانٍ جانبية صغيرة على جهة النهاية. */
    private void drawTimeText(Canvas canvas, float cx, float baseline, float mainSizePx) {
        if (!parts.hasSideSeconds()) {
            drawDigitText(canvas, parts.main, cx, baseline, mainSizePx, colors.digitsColor);
            return;
        }
        float secSize = mainSizePx * 0.42f;
        float mainW = measureDigitText(parts.main, mainSizePx);
        float secW = measureDigitText(parts.seconds, secSize);
        float gap = mainSizePx * 0.14f;
        float totalW = mainW + gap + secW;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float mainCx = rtl ? cx + (gap + secW) / 2f : cx - (gap + secW) / 2f;
        float secCx = rtl ? cx - totalW / 2f + secW / 2f : cx + totalW / 2f - secW / 2f;
        drawDigitText(canvas, parts.main, mainCx, baseline, mainSizePx, colors.digitsColor);
        // الثواني الجانبية بلون المؤشر وأصغر، على خط الأساس نفسه
        drawDigitText(canvas, parts.seconds, secCx, baseline, secSize, colors.indicatorColor);
    }

    /** تصغير نص عادي (مرحلة/وصف) حتى يناسب العرض. */
    private float fitPlainTextSize(String text, float desiredPx, float maxWidth, boolean bold) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) {
            return desiredPx;
        }
        textPaint.setTypeface(appFont(bold));
        textPaint.setFakeBoldText(false);
        textPaint.setFontFeatureSettings("");
        textPaint.setShadowLayer(0f, 0f, 0f, 0);
        float size = desiredPx;
        textPaint.setTextSize(size);
        float measured = textPaint.measureText(text);
        if (measured > maxWidth) {
            size = Math.max(dpF(9), size * maxWidth / measured);
        }
        return size;
    }

    // ---------- إمكانية الوصول ----------

    /**
     * وصف محتوى يلخّص الشكل والمرحلة والوقت الكامل (حتى لو أُخفيت الثواني بصرياً) ونسبة الإنجاز
     * والجولات، يُحدَّث فقط عند تغيّر النص فلا يزعج قارئ الشاشة كل إطار.
     */
    private void updateContentDescription(boolean force) {
        long remaining = currentRemainingMs();
        long elapsed = currentElapsedMs();
        String timeText =
                ClockDisplayLogic.formatDisplay(
                        settings.countDirection, remaining, totalMs, elapsed);
        float done = ClockDisplayLogic.progressFraction(remaining, totalMs);
        StringBuilder sb = new StringBuilder();
        sb.append(I18n.t(getContext(), ClockDisplayLogic.styleNameAr(settings.style)));
        sb.append(' ');
        if (!phaseLabel.isEmpty()) sb.append(phaseLabel).append(' ');
        sb.append(
                I18n.t(
                        getContext(),
                        settings.countDirection == ClockDisplayLogic.COUNT_UP
                                ? "المنقضي"
                                : "المتبقي"));
        sb.append(' ').append(timeText);
        sb.append(' ').append(I18n.t(getContext(), "اكتمل"));
        sb.append(' ').append(I18n.tf(getContext(), "%s٪", ClockDisplayLogic.percentValue(done)));
        if (totalRounds > 0) {
            sb.append(' ').append(I18n.t(getContext(), "الجولات المكتملة"));
            sb.append(' ').append(ClockDisplayLogic.filledRoundDots(completedRounds, totalRounds));
            sb.append('/').append(ClockDisplayLogic.roundDotCount(totalRounds));
        }
        String description = sb.toString();
        if (force || !description.equals(lastContentDescription)) {
            lastContentDescription = description;
            setContentDescription(description);
        }
    }

    // ---------- أدوات ----------

    private static int withAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** خط التطبيق العربي إن توفر، وإلا خط النظام. */
    private Typeface appFont(boolean bold) {
        if (!fontTried) {
            fontTried = true;
            try {
                fontRegular =
                        Typeface.createFromAsset(
                                getContext().getAssets(), "fonts/NotoKufiArabic-Regular.ttf");
                fontBold =
                        Typeface.createFromAsset(
                                getContext().getAssets(), "fonts/NotoKufiArabic-Bold.ttf");
            } catch (Exception ignored) {
                fontRegular = null;
                fontBold = null;
            }
        }
        Typeface f = bold ? fontBold : fontRegular;
        if (f != null) return f;
        return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    /** خط أرقام حسب نمط ووزن الملف، مخزّناً بعد أول إنشاء. */
    private Typeface digitTypeface(int digitStyle, int weight) {
        int style = ClockDisplayLogic.normalizeDigitStyle(digitStyle);
        int w = ClockDisplayLogic.normalizeDigitWeight(weight);
        Typeface cached = digitFonts[style][w];
        if (cached != null) return cached;
        boolean bold = w != ClockDisplayLogic.WEIGHT_REGULAR;
        Typeface created;
        switch (style) {
            case ClockDisplayLogic.DIGIT_STYLE_MONO:
                created =
                        Typeface.create(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
                break;
            case ClockDisplayLogic.DIGIT_STYLE_SANS:
                created =
                        Typeface.create(
                                Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
                break;
            case ClockDisplayLogic.DIGIT_STYLE_CONDENSED:
                created =
                        Typeface.create(
                                "sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL);
                break;
            default:
                created = appFont(bold);
                break;
        }
        if (created == null) {
            created = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
        digitFonts[style][w] = created;
        return created;
    }
}
