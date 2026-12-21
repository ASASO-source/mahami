package io.github.asaso.mahami;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * خلفية طبيعية حقيقية من assets (6.7-beta، CC0 موثقة في LICENSES/ASSETS.md)؛ Canvas وتدرجات وأشكال،
 * صفر ملفات صور للمشاهد المدمجة. الرسم ثابت تماماً (لا أنيميشن يستهلك البطارية) ويُخزَّن في Bitmap
 * بحجم الشاشة مرة واحدة ثم يُعاد رسمه رخيصاً؛ بذرة عشوائية ثابتة لكل مشهد حتى لا يقفز الشكل بين
 * إعادة بناء وأخرى.
 *
 * <p>فوق المشهد طبقة تعتيم scrim بلون خلفية الثيم وشفافية يختارها المستخدم
 * (BackgroundLogic.scrimAlpha) تضمن تباين الخط العربي، وفوقها اختيارياً تعتيم ناعم إضافي (6.8-beta)
 * بضبابية تقريبية آمنة على API 26: المشهد يُرسم مصغّراً مرة واحدة ويُكبَّر بترشيح ثنائي الخطية بدل
 * RenderEffect (API 31+ فقط)، فتذوب التفاصيل الحادة خلف النص بلا كلفة رسم مستمرة ولا حواف شفافة.
 *
 * <p>الصورة المخصصة تُنسخ من SAF إلى ملفات التطبيق الخاصة بسقف 8MB (بلا أي صلاحية تخزين)، وتُفكّ
 * مصغّرة مع تصحيح اتجاه EXIF.
 */
public final class ProceduralBackground extends View {

    public static final int COPY_OK = 0;
    public static final int COPY_TOO_LARGE = 1;
    public static final int COPY_NOT_IMAGE = 2;
    public static final int COPY_ERROR = 3;

    private int kind = BackgroundLogic.BG_NONE;
    private int strength = BackgroundLogic.STRENGTH_NONE;
    private int scrimPct = BackgroundLogic.SCRIM_DEFAULT_PCT;
    private int softDimPct = BackgroundLogic.SOFT_DIM_DEFAULT_PCT;
    private boolean applySoftDim = true;
    private int baseBg = Color.BLACK;
    private boolean dark = true;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Bitmap sceneCache;
    private int cacheWidth;
    private int cacheHeight;
    private Bitmap softCache;
    private int softCacheWidth;
    private int softCacheHeight;
    private int softCacheKind = -1;
    private int softCacheFactor = 1;

    public ProceduralBackground(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * ضبط المشهد والقوة والتعتيم ولون قاعدة الثيم دفعة واحدة. التعتيم الناعم يُقرأ من AppPrefs هنا
     * حتى تصل قيمته لخلفية الشاشة الكاملة المحقونة مركزياً في BaseActivity دون تعديله.
     */
    public void configure(int kind, int strength, int scrimPct, int baseBg, boolean dark) {
        this.kind = BackgroundLogic.clampBackground(kind);
        this.strength = strength;
        this.scrimPct = BackgroundLogic.clampScrimPct(scrimPct);
        this.softDimPct = AppPrefs.focusSoftDimPct(getContext());
        this.baseBg = baseBg;
        this.dark = dark;
        dropCache();
        invalidate();
    }

    /** معاينة فورية للتعتيم الناعم أثناء سحب منزلقه (قبل الحفظ). */
    public void setSoftDimPct(int pct) {
        int clamped = BackgroundLogic.clampSoftDimPct(pct);
        if (clamped != softDimPct) {
            softDimPct = clamped;
            dropSoftCache();
            invalidate();
        }
    }

    public int softDimPct() {
        return softDimPct;
    }

    /** المصغّرات الصغيرة تعرض المشهد حاداً كما هو؛ التعتيم الناعم للخلفية الكاملة ومعاينتها فقط. */
    public void setApplySoftDim(boolean apply) {
        if (apply != applySoftDim) {
            applySoftDim = apply;
            dropSoftCache();
            invalidate();
        }
    }

    /** معاينة فورية لتعتيم scrim أثناء سحب منزلقه. */
    public void setScrimPct(int pct) {
        int clamped = BackgroundLogic.clampScrimPct(pct);
        if (clamped != scrimPct) {
            scrimPct = clamped;
            invalidate();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        dropCache();
        super.onDetachedFromWindow();
    }

    private void dropCache() {
        if (sceneCache != null) {
            sceneCache.recycle();
            sceneCache = null;
        }
        cacheWidth = 0;
        cacheHeight = 0;
        dropSoftCache();
    }

    private void dropSoftCache() {
        if (softCache != null) {
            softCache.recycle();
            softCache = null;
        }
        softCacheWidth = 0;
        softCacheHeight = 0;
        softCacheKind = -1;
        softCacheFactor = 1;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (kind == BackgroundLogic.BG_NONE || strength == BackgroundLogic.STRENGTH_NONE) {
            canvas.drawColor(baseBg);
            return;
        }
        int soft = applySoftDim ? BackgroundLogic.clampSoftDimPct(softDimPct) : 0;
        if (soft > 0) {
            drawSoftenedScene(canvas, w, h, soft);
        } else if (!renderSceneOnly(canvas, w, h, true)) {
            canvas.drawColor(baseBg);
            return;
        }
        // طبقة التعتيم فوق المشهد وتحت المحتوى (المحتوى أخٌ فوقنا
        // في BaseActivity) — هي ضمان التباين لا زخرفة.
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(
                BackgroundLogic.withAlpha(
                        baseBg, BackgroundLogic.scrimAlpha(scrimPct, strength, kind, dark)));
        canvas.drawRect(0, 0, w, h, paint);
        if (soft > 0) {
            // طبقة ناعمة إضافية + تدرّج سفلي خفيف يثبّت قراءة
            // أسفل الشاشة (أزرار/قائمة) فوق أي مشهد ساطع.
            int softAlpha = BackgroundLogic.softDimAlpha(soft);
            paint.setColor(BackgroundLogic.withAlpha(baseBg, softAlpha));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(
                    new LinearGradient(
                            0,
                            h * 0.55f,
                            0,
                            h,
                            BackgroundLogic.withAlpha(baseBg, 0),
                            BackgroundLogic.withAlpha(baseBg, Math.min(160, softAlpha)),
                            Shader.TileMode.CLAMP));
            canvas.drawRect(0, h * 0.55f, w, h, paint);
            paint.setShader(null);
        }
    }

    /**
     * ضبابية تقريبية: المشهد يُرسم مرة في Bitmap مصغّرة بعامل softBlurSampleFactor ثم تُكبَّر
     * بترشيح، فتذوب الحواف الحادة. التخزين المؤقت بحجم المصغّرة فقط (كيلوبايتات).
     */
    private void drawSoftenedScene(Canvas canvas, int w, int h, int soft) {
        int factor = BackgroundLogic.softBlurSampleFactor(soft);
        int smallW = Math.max(1, w / factor);
        int smallH = Math.max(1, h / factor);
        if (softCache == null
                || softCacheWidth != smallW
                || softCacheHeight != smallH
                || softCacheKind != kind
                || softCacheFactor != factor) {
            dropSoftCache();
            softCache = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888);
            softCacheWidth = smallW;
            softCacheHeight = smallH;
            softCacheKind = kind;
            softCacheFactor = factor;
            Canvas small = new Canvas(softCache);
            small.scale(smallW / (float) w, smallH / (float) h);
            if (!renderSceneOnly(small, w, h, false)) {
                small.drawColor(baseBg);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setFilterBitmap(true);
        canvas.drawBitmap(softCache, new Rect(0, 0, smallW, smallH), new RectF(0, 0, w, h), paint);
        paint.setFilterBitmap(false);
    }

    /** رسم المشهد وحده بلا تعتيم؛ false إن لا صورة مخصصة صالحة. */
    private boolean renderSceneOnly(Canvas canvas, int w, int h, boolean useCache) {
        if (kind == BackgroundLogic.BG_CUSTOM) {
            Bitmap custom = loadCustomBitmap(getContext());
            if (custom == null) return false;
            drawCenterCrop(canvas, custom, w, h);
            return true;
        }
        if (drawAssetScene(canvas, w, h)) return true;
        if (useCache) {
            if (sceneCache == null || cacheWidth != w || cacheHeight != h) {
                if (sceneCache != null) sceneCache.recycle();
                sceneCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                cacheWidth = w;
                cacheHeight = h;
                renderScene(new Canvas(sceneCache), w, h);
            }
            canvas.drawBitmap(sceneCache, 0, 0, null);
        } else {
            renderScene(canvas, w, h);
        }
        return true;
    }

    // ---------- مشاهد حقيقية من assets (6.7-beta) ----------
    // صور طبيعية CC0 موثقة في LICENSES/ASSETS.md؛ الرسم الإجرائي
    // أدناه احتياط فقط إن غاب الملف أو فسد فكّ ترميزه.
    private static final String[] ASSET_SCENES = {
        null,
        "backgrounds/bg_rain.webp",
        "backgrounds/bg_forest.webp",
        "backgrounds/bg_waves.webp",
        "backgrounds/bg_aurora.webp",
        "backgrounds/bg_desert.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_geometric.webp",
        null,
        "backgrounds/bg_mountain_lake.webp",
        "backgrounds/bg_waterfall.webp",
        "backgrounds/bg_meadow.webp",
        "backgrounds/bg_autumn.webp",
        "backgrounds/bg_snow.webp",
        "backgrounds/bg_bamboo.webp",
        "backgrounds/bg_beach_sunset.webp",
        "backgrounds/bg_canyon.webp",
        "backgrounds/bg_lavender.webp",
        "backgrounds/bg_starry_pines.webp"
    };
    private static final Bitmap[] ASSET_CACHE = new Bitmap[BackgroundLogic.BG_COUNT];

    private boolean drawAssetScene(Canvas canvas, int w, int h) {
        if (kind < 0 || kind >= ASSET_SCENES.length || ASSET_SCENES[kind] == null) return false;
        Bitmap bitmap = ASSET_CACHE[kind];
        if (bitmap == null) {
            try (InputStream in = getContext().getAssets().open(ASSET_SCENES[kind])) {
                bitmap = BitmapFactory.decodeStream(in);
            } catch (Exception e) {
                bitmap = null;
            }
            if (bitmap == null) return false;
            ASSET_CACHE[kind] = bitmap;
        }
        drawCenterCrop(canvas, bitmap, w, h);
        if (kind == BackgroundLogic.BG_GEO_DARK) {
            // النمط الحقيقي فاتح؛ طبقة داكنة تجعله النسخة الداكنة
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(0xB30A101D);
            canvas.drawRect(0, 0, w, h, paint);
        }
        return true;
    }

    private void drawCenterCrop(Canvas canvas, Bitmap bitmap, int w, int h) {
        float scale = Math.max(w / (float) bitmap.getWidth(), h / (float) bitmap.getHeight());
        float dw = bitmap.getWidth() * scale;
        float dh = bitmap.getHeight() * scale;
        RectF dst = new RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setFilterBitmap(true);
        canvas.drawBitmap(
                bitmap, new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight()), dst, paint);
        paint.setFilterBitmap(false);
    }

    // ---------- مولّد عشوائي حتمي (نفس المشهد كل مرة) ----------

    private static final class Rng {
        private long state;

        Rng(long seed) {
            state = seed == 0 ? 1 : seed;
        }

        float next() {
            state = state * 6364136223846793005L + 1442695040888963407L;
            return ((state >>> 33) & 0xFFFFFF) / (float) 0x1000000;
        }

        float range(float min, float max) {
            return min + next() * (max - min);
        }
    }

    // ---------- المشاهد ----------

    private void renderScene(Canvas c, int w, int h) {
        switch (kind) {
            case BackgroundLogic.BG_RAIN:
                drawRain(c, w, h);
                break;
            case BackgroundLogic.BG_FOREST:
                drawForest(c, w, h);
                break;
            case BackgroundLogic.BG_WAVES:
                drawWaves(c, w, h);
                break;
            case BackgroundLogic.BG_AURORA:
                drawAurora(c, w, h);
                break;
            case BackgroundLogic.BG_DESERT:
                drawDesert(c, w, h);
                break;
            case BackgroundLogic.BG_GEO_DARK:
                drawGeo(c, w, h, true);
                break;
            case BackgroundLogic.BG_GEO_LIGHT:
                drawGeo(c, w, h, false);
                break;
            default:
                c.drawColor(baseBg);
        }
    }

    private void gradient(Canvas c, int w, int h, int from, int to) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h, from, to, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void fill(Canvas c, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(color);
    }

    private void drawRain(Canvas c, int w, int h) {
        if (dark) gradient(c, w, h, 0xFF16222E, 0xFF0A121C);
        else gradient(c, w, h, 0xFFB9CBD8, 0xFF8FA9BC);
        Rng rng = new Rng(101);
        // هالات ضبابية ناعمة
        for (int i = 0; i < 14; i++) {
            float x = rng.next() * w;
            float y = rng.next() * h;
            float r = rng.range(0.10f, 0.30f) * w;
            int color = dark ? 0xFF7FB2C9 : 0xFFFFFFFF;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(
                    new RadialGradient(
                            x,
                            y,
                            r,
                            BackgroundLogic.withAlpha(color, dark ? 34 : 60),
                            BackgroundLogic.withAlpha(color, 0),
                            Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, paint);
        }
        paint.setShader(null);
        // خطوط مطر مائلة رفيعة
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 170; i++) {
            float x = rng.next() * (w + h * 0.2f);
            float y = rng.next() * h;
            float len = rng.range(0.02f, 0.055f) * h;
            int alpha = 40 + (int) (rng.next() * 110);
            paint.setColor(BackgroundLogic.withAlpha(dark ? 0xFFCFE8F5 : 0xFFFFFFFF, alpha));
            paint.setStrokeWidth(Math.max(1f, w * 0.0016f * rng.range(0.7f, 1.6f)));
            c.drawLine(x, y, x - len * 0.22f, y + len, paint);
        }
        // برك سفلية بإهليجيات شفافة
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 9; i++) {
            float x = rng.next() * w;
            float y = h * rng.range(0.88f, 0.99f);
            float rx = rng.range(0.06f, 0.16f) * w;
            paint.setColor(BackgroundLogic.withAlpha(dark ? 0xFF9FD4EA : 0xFFFFFFFF, 46));
            c.drawOval(new RectF(x - rx, y - rx * 0.16f, x + rx, y + rx * 0.16f), paint);
        }
    }

    private void pine(Canvas c, float x, float baseY, float height, int color) {
        fill(c, color);
        float trunkW = height * 0.05f;
        c.drawRect(x - trunkW / 2, baseY - height * 0.16f, x + trunkW / 2, baseY, paint);
        for (int layer = 0; layer < 3; layer++) {
            float layerBase = baseY - height * (0.12f + layer * 0.26f);
            float layerTop = layerBase - height * 0.42f;
            float half = height * (0.30f - layer * 0.07f);
            path.reset();
            path.moveTo(x - half, layerBase);
            path.lineTo(x + half, layerBase);
            path.lineTo(x, layerTop);
            path.close();
            c.drawPath(path, paint);
        }
    }

    private void ridge(Canvas c, int w, int h, float baseY, float amp, int color, long seed) {
        Rng rng = new Rng(seed);
        fill(c, color);
        path.reset();
        path.moveTo(0, h);
        path.lineTo(0, baseY);
        int steps = 7;
        for (int i = 1; i <= steps; i++) {
            float x = w * i / (float) steps;
            float y = baseY - rng.next() * amp;
            float prevX = w * (i - 1) / (float) steps;
            path.quadTo((prevX + x) / 2f, y - amp * 0.25f, x, y);
        }
        path.lineTo(w, h);
        path.close();
        c.drawPath(path, paint);
    }

    private void fogBand(Canvas c, int w, float y, float bandH, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(
                new LinearGradient(
                        0,
                        y,
                        0,
                        y + bandH,
                        new int[] {
                            0x00FFFFFF, BackgroundLogic.withAlpha(0xFFFFFFFF, alpha), 0x00FFFFFF
                        },
                        new float[] {0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
        c.drawRect(0, y, w, y + bandH, paint);
        paint.setShader(null);
    }

    private void drawForest(Canvas c, int w, int h) {
        if (dark) gradient(c, w, h, 0xFF0D2130, 0xFF07140F);
        else gradient(c, w, h, 0xFFDCEEE4, 0xFFA9CBB4);
        // قمر/شمس باهتة
        float sunX = w * 0.76f;
        float sunY = h * 0.16f;
        float sunR = w * 0.07f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(
                new RadialGradient(
                        sunX,
                        sunY,
                        sunR * 3.2f,
                        BackgroundLogic.withAlpha(dark ? 0xFFF5EFD0 : 0xFFFFF3C4, 110),
                        0x00FFFFFF,
                        Shader.TileMode.CLAMP));
        c.drawCircle(sunX, sunY, sunR * 3.2f, paint);
        paint.setShader(null);
        fill(c, BackgroundLogic.withAlpha(dark ? 0xFFF5EFD0 : 0xFFFFE9A8, 220));
        c.drawCircle(sunX, sunY, sunR, paint);

        ridge(c, w, h, h * 0.52f, h * 0.10f, dark ? 0xFF16382B : 0xFF7FA98C, 201);
        fogBand(c, w, h * 0.44f, h * 0.16f, dark ? 70 : 120);
        ridge(c, w, h, h * 0.68f, h * 0.09f, dark ? 0xFF0E2A1E : 0xFF527A5E, 202);
        fogBand(c, w, h * 0.62f, h * 0.14f, dark ? 55 : 100);

        Rng rng = new Rng(203);
        int treeColor = dark ? 0xFF061A11 : 0xFF2E5238;
        for (int i = 0; i < 26; i++) {
            float x = rng.next() * w;
            float baseY = h * rng.range(0.80f, 1.02f);
            float height = h * rng.range(0.14f, 0.30f);
            pine(c, x, baseY, height, treeColor);
        }
        fogBand(c, w, h * 0.80f, h * 0.12f, dark ? 40 : 80);
    }

    private void waveLayer(
            Canvas c,
            int w,
            int h,
            float baseY,
            float amp,
            float wavelength,
            float phase,
            int color) {
        fill(c, color);
        path.reset();
        path.moveTo(0, h);
        path.lineTo(0, baseY);
        int steps = Math.max(12, w / 24);
        for (int i = 1; i <= steps; i++) {
            float x = w * i / (float) steps;
            float y = baseY + (float) Math.sin((x / wavelength) * Math.PI * 2 + phase) * amp;
            path.lineTo(x, y);
        }
        path.lineTo(w, h);
        path.close();
        c.drawPath(path, paint);
    }

    private void drawWaves(Canvas c, int w, int h) {
        if (dark) gradient(c, w, h, 0xFF0B2A44, 0xFF04101F);
        else gradient(c, w, h, 0xFFBFE6F5, 0xFF5FA8C9);
        float sunX = w * 0.24f;
        float sunY = h * 0.15f;
        float sunR = w * 0.06f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(
                new RadialGradient(
                        sunX,
                        sunY,
                        sunR * 3.6f,
                        BackgroundLogic.withAlpha(0xFFFFE9A8, dark ? 70 : 130),
                        0x00FFFFFF,
                        Shader.TileMode.CLAMP));
        c.drawCircle(sunX, sunY, sunR * 3.6f, paint);
        paint.setShader(null);
        fill(c, BackgroundLogic.withAlpha(dark ? 0xFFF5EFD0 : 0xFFFFDF8A, 230));
        c.drawCircle(sunX, sunY, sunR, paint);

        int[] layers =
                dark
                        ? new int[] {0xFF0E3A5C, 0xFF0A2E4A, 0xFF072239, 0xFF041728}
                        : new int[] {0xFF7FC4DE, 0xFF4E9CC4, 0xFF2E7CA8, 0xFF1B5E86};
        for (int i = 0; i < layers.length; i++) {
            float baseY = h * (0.46f + i * 0.14f);
            waveLayer(
                    c,
                    w,
                    h,
                    baseY,
                    h * 0.018f,
                    w * (0.55f - i * 0.07f),
                    i * 1.7f,
                    BackgroundLogic.withAlpha(layers[i], 235));
            // خط زبد على قمة الموجة
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.2f, h * 0.0022f));
            paint.setColor(BackgroundLogic.withAlpha(0xFFFFFFFF, dark ? 70 : 130));
            path.reset();
            int steps = Math.max(12, w / 24);
            for (int s = 0; s <= steps; s++) {
                float x = w * s / (float) steps;
                float y =
                        baseY
                                + (float)
                                                Math.sin(
                                                        (x / (w * (0.55f - i * 0.07f)))
                                                                        * Math.PI
                                                                        * 2
                                                                + i * 1.7f)
                                        * h
                                        * 0.018f;
                if (s == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            c.drawPath(path, paint);
        }
    }

    private void drawAurora(Canvas c, int w, int h) {
        gradient(c, w, h, 0xFF03081A, 0xFF0A1B2E);
        Rng rng = new Rng(401);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 150; i++) {
            float x = rng.next() * w;
            float y = rng.next() * h * 0.72f;
            float r = Math.max(0.8f, w * 0.0018f * rng.range(0.5f, 1.8f));
            paint.setColor(BackgroundLogic.withAlpha(0xFFFFFFFF, 70 + (int) (rng.next() * 170)));
            c.drawCircle(x, y, r, paint);
        }
        // أشرطة الشفق: مسارات منحنية بتدرج أخضر/بنفسجي شفاف
        int[][] ribbons = {
            {0xFF34F5C5, 0xFF2DD4BF},
            {0xFF7C6CF0, 0xFF38BDF8},
            {0xFF34F5C5, 0xFFA78BFA}
        };
        for (int i = 0; i < ribbons.length; i++) {
            float top = h * (0.06f + i * 0.10f);
            float bandH = h * (0.20f - i * 0.03f);
            path.reset();
            path.moveTo(-w * 0.1f, top + bandH * 0.7f);
            path.cubicTo(
                    w * 0.25f, top - bandH * 0.5f, w * 0.55f, top + bandH * 1.1f, w * 1.1f, top);
            path.lineTo(w * 1.1f, top + bandH);
            path.cubicTo(
                    w * 0.55f,
                    top + bandH * 2.0f,
                    w * 0.25f,
                    top + bandH * 0.6f,
                    -w * 0.1f,
                    top + bandH * 1.6f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(
                    new LinearGradient(
                            0,
                            top,
                            0,
                            top + bandH * 2,
                            new int[] {
                                BackgroundLogic.withAlpha(ribbons[i][0], 0),
                                BackgroundLogic.withAlpha(ribbons[i][0], 120),
                                BackgroundLogic.withAlpha(ribbons[i][1], 26),
                                BackgroundLogic.withAlpha(ribbons[i][1], 0)
                            },
                            new float[] {0f, 0.35f, 0.75f, 1f},
                            Shader.TileMode.CLAMP));
            c.drawPath(path, paint);
        }
        paint.setShader(null);
        ridge(c, w, h, h * 0.86f, h * 0.10f, 0xFF050D18, 402);
        Rng trees = new Rng(403);
        for (int i = 0; i < 18; i++) {
            pine(
                    c,
                    trees.next() * w,
                    h * trees.range(0.94f, 1.02f),
                    h * trees.range(0.08f, 0.16f),
                    0xFF02070F);
        }
    }

    private void dune(Canvas c, int w, int h, float baseY, float rise, int color, float phase) {
        fill(c, color);
        path.reset();
        path.moveTo(0, h);
        path.lineTo(0, baseY);
        path.cubicTo(
                w * 0.30f, baseY - rise, w * 0.55f, baseY + rise * phase, w, baseY - rise * 0.45f);
        path.lineTo(w, h);
        path.close();
        c.drawPath(path, paint);
    }

    private void drawDesert(Canvas c, int w, int h) {
        if (dark) gradient(c, w, h, 0xFF2B1B3D, 0xFF7C3A2D);
        else gradient(c, w, h, 0xFFF7DCA8, 0xFFF2B879);
        float sunX = w * 0.70f;
        float sunY = h * 0.24f;
        float sunR = w * 0.10f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(
                new RadialGradient(
                        sunX,
                        sunY,
                        sunR * 3f,
                        BackgroundLogic.withAlpha(0xFFFFD27A, dark ? 90 : 140),
                        0x00FFFFFF,
                        Shader.TileMode.CLAMP));
        c.drawCircle(sunX, sunY, sunR * 3f, paint);
        paint.setShader(null);
        fill(c, dark ? 0xFFF2A65A : 0xFFFFC94D);
        c.drawCircle(sunX, sunY, sunR, paint);

        // جبال بعيدة ثم كثبان
        ridge(c, w, h, h * 0.52f, h * 0.13f, dark ? 0xFF4A2C3A : 0xFFC98A5E, 501);
        dune(c, w, h, h * 0.66f, h * 0.10f, dark ? 0xFF6E3B26 : 0xFFE0A35C, 0.4f);
        dune(c, w, h, h * 0.80f, h * 0.09f, dark ? 0xFF8A4B2A : 0xFFC97F3D, -0.3f);
        dune(c, w, h, h * 0.93f, h * 0.07f, dark ? 0xFF5C3018 : 0xFFA8642A, 0.5f);
        // طيور بعيدة: قوسان صغيران
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.2f, w * 0.003f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(BackgroundLogic.withAlpha(dark ? 0xFF1A0F14 : 0xFF6B4226, 190));
        Rng rng = new Rng(502);
        for (int i = 0; i < 5; i++) {
            float x = w * rng.range(0.10f, 0.55f);
            float y = h * rng.range(0.10f, 0.30f);
            float s = w * rng.range(0.014f, 0.024f);
            path.reset();
            path.moveTo(x - s, y);
            path.quadTo(x - s * 0.4f, y - s * 0.7f, x, y);
            path.quadTo(x + s * 0.4f, y - s * 0.7f, x + s, y);
            c.drawPath(path, paint);
        }
    }

    private void drawGeo(Canvas c, int w, int h, boolean geoDark) {
        c.drawColor(geoDark ? 0xFF0B0F17 : 0xFFF4F1EA);
        Rng rng = new Rng(geoDark ? 601 : 602);
        float cell = Math.max(36f, w / 7f);
        int[] palette =
                geoDark
                        ? new int[] {0xFF16202F, 0xFF1E2B3D, 0xFF123B36, 0xFF232946, 0xFF2B3C52}
                        : new int[] {0xFFE8E0CF, 0xFFDCE8E2, 0xFFF0DCC0, 0xFFE2E8F0, 0xFFD8E6F0};
        for (float y = -cell; y < h + cell; y += cell) {
            for (float x = -cell; x < w + cell; x += cell) {
                int color = palette[(int) (rng.next() * palette.length) % palette.length];
                fill(c, BackgroundLogic.withAlpha(color, geoDark ? 210 : 235));
                // مثلثان متقابلان داخل كل خلية باختيار حتمي
                boolean flip = rng.next() > 0.5f;
                path.reset();
                if (flip) {
                    path.moveTo(x, y + cell);
                    path.lineTo(x + cell, y + cell);
                    path.lineTo(x + cell, y);
                } else {
                    path.moveTo(x, y);
                    path.lineTo(x + cell, y);
                    path.lineTo(x, y + cell);
                }
                path.close();
                c.drawPath(path, paint);
                if (rng.next() > 0.72f) {
                    fill(c, BackgroundLogic.withAlpha(geoDark ? 0xFF2DD4BF : 0xFF0F766E, 90));
                    c.drawCircle(x + cell / 2f, y + cell / 2f, cell * 0.07f, paint);
                }
            }
        }
        // خطوط قطرية رفيعة فوق النمط
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, w * 0.0015f));
        paint.setColor(BackgroundLogic.withAlpha(geoDark ? 0xFF2DD4BF : 0xFF0F766E, 42));
        for (float x = -h; x < w; x += cell * 2) {
            c.drawLine(x, h, x + h, 0, paint);
        }
    }

    // ---------- الصورة المخصصة: نسخ وفكّ ----------

    private static Bitmap customCache;
    private static long customCacheStamp = -1L;

    public static synchronized void invalidateCustomCache() {
        if (customCache != null) {
            customCache.recycle();
            customCache = null;
        }
        customCacheStamp = -1L;
    }

    /**
     * فكّ الصورة المخصصة مصغّرة (أكبر بُعد ~1600) مع تصحيح EXIF، مخزّنة مؤقتاً ما دام الملف لم
     * يتغيّر. null إن لا ملف/فاسد.
     */
    public static synchronized Bitmap loadCustomBitmap(Context context) {
        File file = UiPrefs.customBackgroundFile(context);
        if (!file.isFile() || file.length() <= 0) return null;
        long stamp = file.lastModified() * 1000003L + file.length();
        if (customCache != null && stamp == customCacheStamp) {
            return customCache;
        }
        invalidateCustomCache();
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = BackgroundLogic.customSampleSize(bounds.outWidth, bounds.outHeight);
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (bitmap == null) return null;
            bitmap = applyExifRotation(file, bitmap);
            customCache = bitmap;
            customCacheStamp = stamp;
            return bitmap;
        } catch (OutOfMemoryError | Exception e) {
            return null;
        }
    }

    private static Bitmap applyExifRotation(File file, Bitmap bitmap) {
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation =
                    exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees = 0;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
                degrees = 90;
            } else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
                degrees = 180;
            } else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
                degrees = 270;
            }
            if (degrees == 0) return bitmap;
            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            Bitmap rotated =
                    Bitmap.createBitmap(
                            bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            return rotated;
        } catch (Exception e) {
            return bitmap;
        }
    }

    /**
     * نسخ صورة SAF إلى ملفات التطبيق الخاصة بسقف 8MB صارم أثناء النسخ نفسه (لا نثق بحجم مُعلن فقط)،
     * والتحقق أنها صورة قابلة للفكّ قبل استبدال القديمة. يُستدعى من خيط خلفي.
     */
    public static int copyCustomImage(Context context, Uri uri) {
        if (uri == null) return COPY_ERROR;
        long declared = queryDeclaredSize(context, uri);
        if (declared > BackgroundLogic.MAX_CUSTOM_BYTES) {
            return COPY_TOO_LARGE;
        }
        File target = UiPrefs.customBackgroundFile(context);
        File dir = target.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) return COPY_ERROR;
        File temp = new File(dir, target.getName() + ".tmp");
        InputStream in = null;
        OutputStream out = null;
        try {
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) return COPY_ERROR;
            out = new FileOutputStream(temp);
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > BackgroundLogic.MAX_CUSTOM_BYTES) {
                    closeQuietly(in);
                    closeQuietly(out);
                    temp.delete();
                    return COPY_TOO_LARGE;
                }
                out.write(buffer, 0, read);
            }
            out.flush();
            closeQuietly(out);
            out = null;
            closeQuietly(in);
            in = null;
            if (total <= 0) {
                temp.delete();
                return COPY_NOT_IMAGE;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                temp.delete();
                return COPY_NOT_IMAGE;
            }
            if (target.exists() && !target.delete()) {
                temp.delete();
                return COPY_ERROR;
            }
            if (!temp.renameTo(target)) {
                copyFile(temp, target);
                temp.delete();
            }
            invalidateCustomCache();
            return COPY_OK;
        } catch (Exception e) {
            temp.delete();
            return COPY_ERROR;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    /**
     * حفظ خلفية مولّدة بـCanvas داخل التطبيق في خانة الصورة المخصصة نفسها (tmp ثم تحقق ثم استبدال)
     * — 0.6.37.
     */
    public static int saveGeneratedBitmap(Context context, Bitmap bitmap) {
        if (bitmap == null) return COPY_ERROR;
        File target = UiPrefs.customBackgroundFile(context);
        File dir = target.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            return COPY_ERROR;
        }
        File temp = new File(dir, target.getName() + ".tmp");
        try {
            OutputStream out = new FileOutputStream(temp);
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    temp.delete();
                    return COPY_ERROR;
                }
                out.flush();
            } finally {
                out.close();
            }
            if (temp.length() <= 0 || temp.length() > BackgroundLogic.MAX_CUSTOM_BYTES) {
                temp.delete();
                return COPY_TOO_LARGE;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                temp.delete();
                return COPY_NOT_IMAGE;
            }
            if (target.exists() && !target.delete()) {
                temp.delete();
                return COPY_ERROR;
            }
            if (!temp.renameTo(target)) {
                copyFile(temp, target);
                temp.delete();
            }
            invalidateCustomCache();
            return COPY_OK;
        } catch (Exception e) {
            temp.delete();
            return COPY_ERROR;
        }
    }

    private static long queryDeclaredSize(Context context, Uri uri) {
        Cursor cursor = null;
        try {
            cursor =
                    context.getContentResolver()
                            .query(uri, new String[] {OpenableColumns.SIZE}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (Exception ignored) {
            // الحجم المعلن اختياري؛ السقف أثناء النسخ هو الحاسم
        } finally {
            if (cursor != null) cursor.close();
        }
        return -1L;
    }

    private static void copyFile(File from, File to) throws Exception {
        InputStream in = new FileInputStream(from);
        OutputStream out = new FileOutputStream(to);
        try {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            out.flush();
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
        }
    }
}
