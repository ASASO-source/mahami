package io.github.asaso.mahami;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Layout;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * شريط صوتي بصري داخل الشاشة (0.6.15) بأسلوب أشرطة التسجيل الحديثة: حاوية داكنة مستديرة جداً فيها
 * زر إلغاء/حذف، نقطة تسجيل نابضة ومؤقت، موجة أعمدة متحركة تستجيب لمستوى الصوت، زر إيقاف مربع، وزر
 * اعتماد/إرسال دائري بسهم، وتحتها النص الجزئي الحي أو رسالة الحالة. لا يسجّل ولا يتعرّف بنفسه؛
 * المضيف يقود التعرف ويغذّي المستوى والنص والحالة، والمكوّن يعرض ويُشعر بالنقرات فقط.
 *
 * <p>الألوان مشتقة من ثيم التطبيق الحالي (UiPrefs/BackgroundLogic) لكن بلوحة الثيم الداكنة دائماً
 * حتى في الوضع النهاري، فيبقى الشريط داكناً متناسقاً مع أي ثيم ولون تمييز. كل النصوص وأوصاف المحتوى
 * تأتي من الخارج عبر Labels (لا نصوص مضمّنة هنا) حتى تترجم بـ I18n عند الربط. كل الدوال على خيط
 * الواجهة.
 *
 * <p>الحالات: STATE_PREPARING (0.6.16: تجهيز/تبديل بدائل لغة صامت قبل جاهزية الخدمة؛ موجة نابضة
 * هادئة، مؤقت واقف عند الصفر، الإيقاف والاعتماد معطّلان بصرياً بوضوح لا باهتين، الإلغاء مفعّل)،
 * STATE_LISTENING (موجة حية تستجيب RMS ومؤقت يعمل — يبدأهما المضيف من onReady لا من فتح الشريط)،
 * STATE_PROCESSING (موجة نابضة، الإيقاف والاعتماد معطّلان، الإلغاء مفعّل)، STATE_WAITING (0.6.18:
 * صمت أثناء جلسة يدوية؛ الشريط مفتوح والمؤقت يعمل والموجة هادئة حية والأزرار الثلاثة مفعّلة، مع عدّ
 * تنازلي مرئي قبل إيقاف أمان الصمت يلغيه لمس الشريط)، STATE_ERROR (رسالة عملية وأزرار إجراءات
 * يختارها المضيف بقناع: لغة كلام/إعدادات جهاز/إعادة/كتابة، والنص الجزئي يبقى ظاهراً تحت الرسالة لا
 * يضيع). المكوّن لا يغيّر حالته بنفسه عند النقر؛ المضيف يقرر في مستمعه.
 */
public class VoiceBarView extends LinearLayout {

    public static final int STATE_LISTENING = 0;
    public static final int STATE_PROCESSING = 1;
    public static final int STATE_ERROR = 2;

    /** تجهيز قبل جاهزية الخدمة فعلاً (0.6.16). */
    public static final int STATE_PREPARING = 3;

    /**
     * انتظار صامت أثناء جلسة يدوية (0.6.18): ما زال يستمع بانتظار إكمال الكلام؛ مؤقت يعمل وأزرار
     * مفعّلة وموجة هادئة حية، لا حالة توقف.
     */
    public static final int STATE_WAITING = 4;

    // قناع أزرار إجراءات حالة الخطأ (showError بقناع).
    public static final int ACTION_CHOOSE_LANGUAGE = 1;
    public static final int ACTION_VOICE_SETTINGS = 2;
    public static final int ACTION_RETRY = 4;
    public static final int ACTION_TYPE = 8;

    /** عدد أعمدة الموجة. */
    public static final int WAVE_BAR_COUNT = 28;

    /** هدف لمس أدنى لكل زر بالـ dp. */
    public static final int MIN_TOUCH_DP = 48;

    private static final long FRAME_MS = 50;
    private static final long TIMER_MS = 200;
    private static final float MIN_BAR_FRACTION = 0.10f;

    /** نقرات الأزرار الثلاثة؛ المضيف يقود الحالة بعدها. */
    public interface Listener {
        /** إيقاف الاستماع مع إبقاء النص للمراجعة/المعالجة. */
        void onStop();

        /** إلغاء/حذف الجلسة كلها. */
        void onCancel();

        /** اعتماد النص/إرساله مباشرة. */
        void onAccept();

        /**
         * لمس أي موضع في الشريط (0.6.18، ACTION_DOWN حتى فوق الأزرار): المضيف يصفّر صمت أمان المحرك
         * (noteUserActivity) ويخفي عدّ التنبيه. لا يستهلك اللمس؛ النقرات تعمل كالمعتاد.
         */
        default void onBarTouched() {}
    }

    /**
     * كل نصوص المكوّن من الخارج (مترجمة جاهزة): أوصاف محتوى الأزرار الثلاثة، نص زر إعادة المحاولة،
     * تلميح الاستماع (يظهر ما دام لا نص جزئياً)، ونص المعالجة. أي حقل فارغ أو null يخفي ما يخصه
     * (إعادة المحاولة تحتاج نصاً ومستمعاً).
     */
    public static final class Labels {
        public String stop;
        public String cancel;
        public String accept;
        public String retry;
        public String listening;
        public String processing;

        /** نص حالة التجهيز قبل الجاهزية (0.6.16). */
        public String preparing;

        /** حالة الانتظار الصامت (0.6.18). */
        public String waiting;

        /**
         * قالب تنبيه إيقاف أمان الصمت (0.6.18) بصيغة %d للثواني المتبقية، مع إرشاد لمس الشريط
         * للمتابعة.
         */
        public String silenceWarning;

        /** أزرار إجراءات الخطأ (0.6.16). */
        public String chooseLanguage;

        public String voiceSettings;
        public String typeInstead;

        public Labels() {}

        public Labels(
                String stop,
                String cancel,
                String accept,
                String retry,
                String listening,
                String processing) {
            this.stop = stop;
            this.cancel = cancel;
            this.accept = accept;
            this.retry = retry;
            this.listening = listening;
            this.processing = processing;
        }
    }

    private static final int ICON_CANCEL = 0;
    private static final int ICON_STOP = 1;
    private static final int ICON_ACCEPT = 2;

    private final IconButton cancelButton;
    private final View dotView;
    private final TextView timerView;
    private final WaveView waveView;
    private final IconButton stopButton;
    private final IconButton acceptButton;
    private final LinearLayout warningRow;
    private final TextView warningView;
    private final LinearLayout bottomRow;
    private final TextView statusView;
    private final Button retryButton;
    private final LinearLayout actionsColumn;
    private final LinearLayout actionsRowTop;
    private final LinearLayout actionsRowBottom;
    private final Button languageButton;
    private final Button voiceSettingsButton;
    private final Button typeButton;

    private Listener listener;
    private Runnable retryListener;
    private Runnable chooseLanguageListener;
    private Runnable voiceSettingsListener;
    private Runnable typeListener;
    private int errorActions = ACTION_RETRY;
    private Labels labels = new Labels();
    private int state = STATE_LISTENING;

    /** ثواني عدّ أمان الصمت المتبقية؛ صفر يعني لا تنبيه. */
    private int silenceSecondsRemaining;

    private String partialText = "";
    private String errorMessage = "";

    // ألوان مشتقة في refreshTheme من لوحة الثيم الداكنة.
    private int barFill, barBorder, ink, muted, accent, red, amber, onAccent;

    // الموجة: هدف من setLevel، وقيمة ملساء، وتاريخ أعمدة.
    private final float[] history = new float[WAVE_BAR_COUNT];
    private float targetLevel;
    private float smoothedLevel;
    private float phase;
    private boolean animationsEnabled = true;
    private boolean frameScheduled;

    // المؤقت الذاتي الاختياري (أو setElapsedMillis من المضيف).
    private boolean timerRunning;
    private boolean timerScheduled;
    private long timerAccumulatedMs;
    private long timerStartUptimeMs;
    private long displayedElapsedMs = -1;

    private final Runnable frameRunnable =
            new Runnable() {
                @Override
                public void run() {
                    frameScheduled = false;
                    if (!shouldAnimate()) return;
                    phase += 0.045f;
                    if (phase > 1000f) phase -= 1000f;
                    smoothedLevel = smoothLevel(smoothedLevel, targetLevel);
                    targetLevel = decayLevel(targetLevel);
                    pushHistory(history, smoothedLevel);
                    if (state == STATE_WAITING) {
                        // نبض أهدأ وأبطأ: حية لا متوقفة ولا ملحّة.
                        dotView.setAlpha(0.70f + 0.30f * (float) Math.sin(phase * 3.14159f));
                    } else if (state == STATE_LISTENING || state == STATE_PREPARING) {
                        dotView.setAlpha(0.55f + 0.45f * (float) Math.sin(phase * 6.28318f));
                    }
                    waveView.invalidate();
                    ensureLoops();
                }
            };

    private final Runnable timerRunnable =
            new Runnable() {
                @Override
                public void run() {
                    timerScheduled = false;
                    if (!timerRunning || !isShown()) return;
                    showElapsed(
                            timerAccumulatedMs + (SystemClock.uptimeMillis() - timerStartUptimeMs));
                    ensureLoops();
                }
            };

    public VoiceBarView(Context context) {
        super(context);
        cancelButton = new IconButton(context, ICON_CANCEL);
        dotView = new View(context);
        timerView = new TextView(context);
        waveView = new WaveView(context);
        stopButton = new IconButton(context, ICON_STOP);
        acceptButton = new IconButton(context, ICON_ACCEPT);
        warningRow = new LinearLayout(context);
        warningView = new TextView(context);
        bottomRow = new LinearLayout(context);
        statusView = new TextView(context);
        retryButton = new Button(context);
        actionsColumn = new LinearLayout(context);
        actionsRowTop = new LinearLayout(context);
        actionsRowBottom = new LinearLayout(context);
        languageButton = new Button(context);
        voiceSettingsButton = new Button(context);
        typeButton = new Button(context);
        init(context);
    }

    public VoiceBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        cancelButton = new IconButton(context, ICON_CANCEL);
        dotView = new View(context);
        timerView = new TextView(context);
        waveView = new WaveView(context);
        stopButton = new IconButton(context, ICON_STOP);
        acceptButton = new IconButton(context, ICON_ACCEPT);
        warningRow = new LinearLayout(context);
        warningView = new TextView(context);
        bottomRow = new LinearLayout(context);
        statusView = new TextView(context);
        retryButton = new Button(context);
        actionsColumn = new LinearLayout(context);
        actionsRowTop = new LinearLayout(context);
        actionsRowBottom = new LinearLayout(context);
        languageButton = new Button(context);
        voiceSettingsButton = new Button(context);
        typeButton = new Button(context);
        init(context);
    }

    private void init(Context context) {
        setOrientation(VERTICAL);
        setMinimumHeight(dp(56));
        setElevation(dp(6));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(dp(6), dp(4), dp(6), dp(4));

        cancelButton.setOnClickListener(
                new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        if (listener != null) listener.onCancel();
                    }
                });
        topRow.addView(cancelButton, new LayoutParams(dp(MIN_TOUCH_DP), dp(MIN_TOUCH_DP)));

        dotView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams dotLp = new LayoutParams(dp(10), dp(10));
        dotLp.setMarginStart(dp(4));
        dotLp.setMarginEnd(dp(6));
        topRow.addView(dotView, dotLp);

        timerView.setSingleLine(true);
        timerView.setGravity(Gravity.CENTER);
        timerView.setMinWidth(dp(44));
        timerView.setTextDirection(TEXT_DIRECTION_LTR);
        timerView.setText(formatElapsed(0));
        topRow.addView(
                timerView,
                new LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        waveView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        waveView.setMinimumWidth(dp(64));
        LayoutParams waveLp = new LayoutParams(0, dp(40), 1f);
        waveLp.setMarginStart(dp(8));
        waveLp.setMarginEnd(dp(4));
        topRow.addView(waveView, waveLp);

        stopButton.setOnClickListener(
                new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        if (listener != null) listener.onStop();
                    }
                });
        topRow.addView(stopButton, new LayoutParams(dp(MIN_TOUCH_DP), dp(MIN_TOUCH_DP)));

        acceptButton.setOnClickListener(
                new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        if (listener != null) listener.onAccept();
                    }
                });
        topRow.addView(acceptButton, new LayoutParams(dp(MIN_TOUCH_DP), dp(MIN_TOUCH_DP)));

        addView(
                topRow,
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // تنبيه عدّ أمان الصمت (0.6.18): رقاقة كهرمانية
        // مستقلة فوق سطر الحالة/النص، تلتف بلا قصّ بخط
        // كبير وفي الاتجاهين، ولا تظهر إلا أثناء العدّ.
        // الشريط طبقة عائمة أسفل الشاشة فظهورها يطيله
        // لأعلى ولا يحرّك تمرير المحتوى خلفه.
        warningRow.setOrientation(HORIZONTAL);
        warningRow.setPadding(dp(16), 0, dp(16), dp(8));
        warningView.setSingleLine(false);
        warningView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        warningView.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        warningView.setLineSpacing(0, 1.15f);
        warningView.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        warningView.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        warningView.setPadding(dp(12), dp(8), dp(12), dp(8));
        warningView.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_NONE);
        warningRow.addView(
                warningView,
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        warningRow.setVisibility(GONE);
        addView(
                warningRow,
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        bottomRow.setOrientation(HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomRow.setPadding(dp(16), 0, dp(16), dp(8));

        // نص حر الالتفاف بلا سقف أسطر وبلا قص: خط كبير أو نص
        // جزئي طويل يتسع كاملاً ويطول الشريط بدل اقتطاعه.
        statusView.setSingleLine(false);
        statusView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        statusView.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        statusView.setLineSpacing(0, 1.15f);
        statusView.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        statusView.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        bottomRow.addView(statusView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // أزرار إجراءات الخطأ شبكة 2×2 (0.6.16) حتى لا
        // يطول الشريط عن الشاشة بخط كبير/وضع أفقي: خط
        // كبير/ترجمة طويلة تلتف داخل زرها بهدف لمس 48dp
        // على الأقل، بلا قصّ. زر وحيد في صفه يتمدد كاملاً.
        // ترتيبها: لغة الكلام، إعدادات الجهاز، إعادة، كتابة.
        actionsColumn.setOrientation(VERTICAL);
        actionsColumn.setPadding(dp(16), 0, dp(16), dp(10));
        setupActionButton(
                languageButton,
                new Runnable() {
                    @Override
                    public void run() {
                        if (chooseLanguageListener != null) {
                            chooseLanguageListener.run();
                        }
                    }
                });
        setupActionButton(
                voiceSettingsButton,
                new Runnable() {
                    @Override
                    public void run() {
                        if (voiceSettingsListener != null) {
                            voiceSettingsListener.run();
                        }
                    }
                });
        setupActionButton(
                retryButton,
                new Runnable() {
                    @Override
                    public void run() {
                        if (retryListener != null) retryListener.run();
                    }
                });
        setupActionButton(
                typeButton,
                new Runnable() {
                    @Override
                    public void run() {
                        if (typeListener != null) typeListener.run();
                    }
                });
        actionsRowTop.setOrientation(HORIZONTAL);
        actionsRowBottom.setOrientation(HORIZONTAL);
        actionsRowTop.addView(languageButton, actionLp());
        actionsRowTop.addView(voiceSettingsButton, actionLp());
        actionsRowBottom.addView(retryButton, actionLp());
        actionsRowBottom.addView(typeButton, actionLp());
        LayoutParams rowLp =
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsColumn.addView(actionsRowTop, rowLp);
        actionsColumn.addView(actionsRowBottom, rowLp);

        addView(
                bottomRow,
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(
                actionsColumn,
                new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refreshReducedMotion();
        refreshTheme();
        applyLabels();
        applyState(false);
        showElapsed(0);
    }

    /** زر إجراء خطأ: هدف لمس 48dp ونص ملتوي بلا قص. */
    private void setupActionButton(Button button, final Runnable action) {
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMinWidth(dp(MIN_TOUCH_DP));
        button.setMinimumWidth(dp(MIN_TOUCH_DP));
        button.setMinHeight(dp(MIN_TOUCH_DP));
        button.setMinimumHeight(dp(MIN_TOUCH_DP));
        button.setPadding(dp(14), dp(6), dp(14), dp(6));
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(
                new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        action.run();
                    }
                });
    }

    private LayoutParams actionLp() {
        LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.topMargin = dp(6);
        lp.setMarginStart(dp(3));
        lp.setMarginEnd(dp(3));
        return lp;
    }

    // ---------- الواجهة العامة ----------

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * لمس الشريط في أي موضع (حتى فوق زر) يُشعر المضيف فوراً عند ACTION_DOWN ليصفّر صمت الأمان ويخفي
     * التنبيه (0.6.18)، دون استهلاك اللمس أو تعطيل نقرة الزر التي تليه.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event != null
                && event.getActionMasked() == MotionEvent.ACTION_DOWN
                && listener != null) {
            listener.onBarTouched();
        }
        return super.dispatchTouchEvent(event);
    }

    /** مستمع إعادة المحاولة في حالة الخطأ (اختياري). */
    public void setOnRetryListener(Runnable retryListener) {
        this.retryListener = retryListener;
        updateStatus();
    }

    /** مستمع اختيار لغة الكلام من الشريط (خطأ لغة، 0.6.16). */
    public void setOnChooseLanguageListener(Runnable listener) {
        this.chooseLanguageListener = listener;
        updateStatus();
    }

    /** مستمع فتح إعدادات إدخال الصوت في الجهاز (0.6.16). */
    public void setOnVoiceSettingsListener(Runnable listener) {
        this.voiceSettingsListener = listener;
        updateStatus();
    }

    /** مستمع الكتابة بدل الكلام (0.6.16). */
    public void setOnTypeListener(Runnable listener) {
        this.typeListener = listener;
        updateStatus();
    }

    /** ضبط كل النصوص/الأوصاف دفعة واحدة (تُنسخ دفاعياً). */
    public void setLabels(Labels newLabels) {
        Labels copy = new Labels();
        if (newLabels != null) {
            copy.stop = newLabels.stop;
            copy.cancel = newLabels.cancel;
            copy.accept = newLabels.accept;
            copy.retry = newLabels.retry;
            copy.listening = newLabels.listening;
            copy.processing = newLabels.processing;
            copy.preparing = newLabels.preparing;
            copy.waiting = newLabels.waiting;
            copy.silenceWarning = newLabels.silenceWarning;
            copy.chooseLanguage = newLabels.chooseLanguage;
            copy.voiceSettings = newLabels.voiceSettings;
            copy.typeInstead = newLabels.typeInstead;
        }
        labels = copy;
        applyLabels();
    }

    /** صيغة مختصرة لـ setLabels بترتيب حقول Labels نفسه. */
    public void setLabels(
            String stop,
            String cancel,
            String accept,
            String retry,
            String listening,
            String processing) {
        setLabels(new Labels(stop, cancel, accept, retry, listening, processing));
    }

    /** الحالة الحالية: إحدى ثوابت STATE_*. */
    public int getState() {
        return state;
    }

    /**
     * تغيير الحالة. مغادرة الاستماع النشط (استماع/انتظار) إلى تجهيز/معالجة/خطأ تجمّد المؤقت الذاتي
     * إن كان يعمل وتمسح عدّ الصمت؛ التنقل بين الاستماع والانتظار لا يجمّد المؤقت أبداً (0.6.18).
     * قيم فاسدة ترجع للاستماع.
     */
    public void setState(int newState) {
        int clamped = clampState(newState);
        boolean changed = clamped != state;
        if (changed && isActiveListening(state) && !isActiveListening(clamped)) {
            freezeTimer();
        }
        if (clamped != STATE_WAITING) {
            silenceSecondsRemaining = 0;
        }
        state = clamped;
        applyState(changed);
        ensureLoops();
    }

    /**
     * حالة تجهيز (0.6.16): الخدمة لم تجهز بعد أو تبدّل بدائل لغة بصمت. المؤقت لا يعمل والموجة نابضة
     * هادئة؛ المضيف ينتقل للاستماع ويبدأ المؤقت عند onReady فقط.
     */
    public void showPreparing() {
        setState(STATE_PREPARING);
    }

    public void showListening() {
        setState(STATE_LISTENING);
    }

    /**
     * انتظار صامت (0.6.18): الشريط يبقى مفتوحاً والمؤقت يعمل والأزرار مفعّلة والنص الجزئي ظاهر مع
     * حالة «ما زال يستمع». لا يمسح عدّاً قائماً إن وصل قبله.
     */
    public void showWaiting() {
        setState(STATE_WAITING);
    }

    /**
     * عدّ أمان الصمت من المحرك (0.6.18): موجب يعرض الثواني المتبقية في رقاقة تنبيه ويدخل حالة
     * الانتظار إن كان مستمعاً، وصفر/سالب يخفي التنبيه (لمس/كلام). خارج الاستماع النشط يُتجاهل
     * الموجب فلا يظهر تنبيه فوق معالجة/خطأ. النص لا يُمسّ.
     */
    public void setSilenceCountdown(int secondsRemaining) {
        int clamped = clampSilenceSeconds(secondsRemaining);
        if (clamped <= 0) {
            if (silenceSecondsRemaining != 0) {
                silenceSecondsRemaining = 0;
                applyDot();
                updateStatus();
            }
            return;
        }
        if (!isActiveListening(state)) return;
        int previous = silenceSecondsRemaining;
        silenceSecondsRemaining = clamped;
        if (state != STATE_WAITING) {
            setState(STATE_WAITING);
        } else {
            applyDot();
            updateStatus();
        }
        if (isShown() && shouldAnnounceCountdown(previous, clamped)) {
            String warning = formatSilenceWarning(labels.silenceWarning, clamped);
            if (!warning.isEmpty()) {
                announceForAccessibility(warning);
            }
        }
        ensureLoops();
    }

    /** إخفاء تنبيه العدّ فوراً (لمس الشريط/عودة الكلام). */
    public void clearSilenceCountdown() {
        setSilenceCountdown(0);
    }

    /** ثواني عدّ الصمت المعروضة؛ صفر يعني لا تنبيه. */
    public int getSilenceSecondsRemaining() {
        return silenceSecondsRemaining;
    }

    public void showProcessing() {
        setState(STATE_PROCESSING);
    }

    /** حالة خطأ مع رسالتها (من الخارج، مترجمة جاهزة). */
    public void showError(String message) {
        showError(message, ACTION_RETRY);
    }

    /**
     * حالة خطأ عملية (0.6.16): رسالة + قناع أزرار إجراءات (ACTION_*) يعرض ما له نص ومستمع فعلاً.
     * النص الجزئي الظاهر يبقى تحت الرسالة فلا يضيع عند الخطأ.
     */
    public void showError(String message, int actionsMask) {
        errorMessage = message == null ? "" : message;
        errorActions = actionsMask;
        setState(STATE_ERROR);
    }

    /** ضبط رسالة الخطأ دون تغيير الحالة. */
    public void setErrorMessage(String message) {
        errorMessage = message == null ? "" : message;
        if (state == STATE_ERROR) updateStatus();
    }

    /**
     * النص الجزئي الحي كما يصل من التعرف؛ يعرض كاملاً ملتوياً بلا قص. فارغ يعيد تلميح الاستماع إن
     * مُرّر.
     */
    public void setPartialText(String text) {
        partialText = text == null ? "" : text;
        updateStatus();
    }

    /** آخر نص جزئي مُرّر (لا التلميح المعروض مكانه). */
    public String getPartialText() {
        return partialText;
    }

    /**
     * مستوى الصوت بوحدة dB كما يصل من SpeechRecognizer.onRmsChanged (نحو ‎-2 صمتاً إلى 10+ عالياً).
     * يُطبَّع ويُملَّس داخلياً؛ النداء المتكرر أثناء الاستماع يبقي الموجة حية ويعيد تشغيل حلقتها إن
     * توقفت بإخفاء.
     */
    public void setLevel(float rmsDb) {
        setLevelNormalized(normalizeRmsDb(rmsDb));
    }

    /** مستوى مطبّع جاهز 0..1 لمن لديه مصدر غير dB. */
    public void setLevelNormalized(float level) {
        targetLevel = clampLevel(level);
        if (!animationsEnabled) {
            smoothedLevel = targetLevel;
            pushHistory(history, smoothedLevel);
            waveView.invalidate();
        }
        ensureLoops();
    }

    /**
     * عرض زمن منقضٍ يقوده المضيف. إن كان المؤقت الذاتي يعمل يُعاد ضبط أساسه ليكمل من هذه القيمة.
     */
    public void setElapsedMillis(long elapsedMs) {
        long clamped = Math.max(0, elapsedMs);
        if (timerRunning) {
            timerAccumulatedMs = clamped;
            timerStartUptimeMs = SystemClock.uptimeMillis();
        }
        showElapsed(clamped);
    }

    /** بدء مؤقت ذاتي من الصفر (يجمّد عند مغادرة الاستماع). */
    public void startTimer() {
        timerAccumulatedMs = 0;
        timerStartUptimeMs = SystemClock.uptimeMillis();
        timerRunning = true;
        showElapsed(0);
        ensureLoops();
    }

    /** إيقاف المؤقت الذاتي مع إبقاء قيمته معروضة. */
    public void stopTimer() {
        freezeTimer();
    }

    /**
     * تصفير الجلسة بصرياً: حالة استماع، بلا نص جزئي/خطأ، موجة هادئة، مؤقت صفر متوقف. لا يمسّ
     * النصوص/المستمعين/ الرؤية؛ إظهار الشريط وإخفاؤه على المضيف.
     */
    public void reset() {
        partialText = "";
        errorMessage = "";
        targetLevel = 0;
        smoothedLevel = 0;
        for (int i = 0; i < history.length; i++) history[i] = 0;
        timerRunning = false;
        timerAccumulatedMs = 0;
        silenceSecondsRemaining = 0;
        errorActions = ACTION_RETRY;
        showElapsed(0);
        state = STATE_LISTENING;
        applyState(false);
        waveView.invalidate();
        ensureLoops();
    }

    /**
     * إعادة اشتقاق الألوان والخط من تفضيلات الثيم/التمييز/ حجم الخط الحالية. تُستدعى عند الإنشاء
     * وعند الإلحاق بالنافذة؛ ادعُها يدوياً إن تغيّر الثيم والشريط ظاهر.
     */
    public void refreshTheme() {
        Context context = getContext();
        boolean dark = AppPrefs.isDark(context);
        int theme = UiPrefs.theme(context, dark);
        // الشريط داكن دائماً: لوحة الثيم نفسه بوضعه الداكن،
        // فيتناسق مع الثيم المختار حتى في الوضع النهاري.
        BackgroundLogic.Palette palette = BackgroundLogic.palette(theme, true);
        barFill = palette.surfaceAlt;
        barBorder = palette.border;
        ink = palette.ink;
        muted = palette.muted;
        red = palette.red;
        amber = palette.amber;
        accent = UiPrefs.accentColor(UiPrefs.accent(context, dark), true);
        onAccent =
                BackgroundLogic.contrastRatio(Color.WHITE, accent)
                                >= BackgroundLogic.contrastRatio(
                                        BackgroundLogic.ON_ACCENT_DARK, accent)
                        ? Color.WHITE
                        : BackgroundLogic.ON_ACCENT_DARK;

        GradientDrawable bar = new GradientDrawable();
        bar.setShape(GradientDrawable.RECTANGLE);
        bar.setColor(barFill);
        bar.setCornerRadius(dp(28));
        bar.setStroke(Math.max(1, dp(1)), barBorder);
        setBackground(bar);

        float fontScale = UiPrefs.fontScale(context);
        timerView.setTextColor(ink);
        timerView.setTextSize(14f * fontScale);
        timerView.setTypeface(appFont(context, true));
        statusView.setTextSize(15f * fontScale);
        statusView.setTypeface(appFont(context, false));
        // رقاقة تنبيه الصمت: حشو كهرماني خفيف وحدّ كهرماني
        // واضح ونص حبري عريض، مقروءة على الشريط الداكن
        // في كل ثيم دون لون خطأ أحمر.
        warningView.setTextColor(ink);
        warningView.setTextSize(15f * fontScale);
        warningView.setTypeface(appFont(context, true));
        GradientDrawable warningChip = new GradientDrawable();
        warningChip.setShape(GradientDrawable.RECTANGLE);
        warningChip.setColor(withAlpha(amber, 0x33));
        warningChip.setCornerRadius(dp(16));
        warningChip.setStroke(Math.max(1, dp(1.5f)), amber);
        warningView.setBackground(warningChip);
        // أزرار الإجراءات: حدّ تمييز ظاهر وحشو خفيف ونص
        // حبري، فتُرى بوضوح على الشريط الداكن في كل ثيم.
        for (Button action :
                new Button[] {languageButton, voiceSettingsButton, retryButton, typeButton}) {
            action.setTextColor(ink);
            action.setTextSize(15f * fontScale);
            action.setTypeface(appFont(context, true));
            GradientDrawable chip = new GradientDrawable();
            chip.setShape(GradientDrawable.RECTANGLE);
            chip.setColor(withAlpha(accent, 0x26));
            chip.setCornerRadius(dp(24));
            chip.setStroke(Math.max(1, dp(1.5f)), accent);
            action.setBackground(rippleBackground(withAlpha(accent, 0x40), chip, dp(24)));
        }
        refreshStopBackground();

        cancelButton.applyColors(ink, muted, accent, red, onAccent);
        stopButton.applyColors(ink, muted, accent, red, onAccent);
        acceptButton.applyColors(ink, muted, accent, red, onAccent);
        applyDot();
        updateStatus();
        waveView.invalidate();
    }

    // ---------- منطق نقي قابل لاختبار JVM ----------

    /**
     * تطبيع مستوى RMS بالـ dB (‎-2..10 نموذجياً من متعرف النظام) إلى 0..1 بمنحنى إدراكي يرفع الكلام
     * الهادئ. NaN/‎-∞ صفر، و+∞ واحد، وخارج المدى يُقصّ.
     */
    public static float normalizeRmsDb(float rmsDb) {
        if (Float.isNaN(rmsDb) || rmsDb == Float.NEGATIVE_INFINITY) {
            return 0f;
        }
        if (rmsDb == Float.POSITIVE_INFINITY) return 1f;
        float t = clampLevel((rmsDb + 2f) / 12f);
        return (float) Math.pow(t, 0.65);
    }

    /** قصّ مستوى إلى 0..1؛ NaN واللانهاية السالبة صفر. */
    public static float clampLevel(float level) {
        if (!(level > 0f)) return 0f;
        if (level > 1f) return 1f;
        return level;
    }

    /**
     * تنعيم مستوى الموجة: صعود سريع يستجيب لبدء الكلام وهبوط أبطأ فلا ترتجف الأعمدة بين نبضات RMS.
     */
    public static float smoothLevel(float current, float target) {
        float from = clampLevel(current);
        float to = clampLevel(target);
        float coeff = to > from ? 0.55f : 0.16f;
        return clampLevel(from + (to - from) * coeff);
    }

    /** اضمحلال الهدف كل إطار حتى يهدأ الشريط إن توقف المصدر. */
    public static float decayLevel(float level) {
        return clampLevel(level) * 0.95f;
    }

    /**
     * إزاحة تاريخ الموجة وإلحاق مستوى جديد بآخره (الأحدث في النهاية) في المصفوفة نفسها. فارغة/خالية
     * تعود كما هي.
     */
    public static float[] pushHistory(float[] history, float level) {
        if (history == null || history.length == 0) return history;
        System.arraycopy(history, 1, history, 0, history.length - 1);
        history[history.length - 1] = clampLevel(level);
        return history;
    }

    /**
     * كسر ارتفاع عمود 0..1: في الاستماع من قيمة التاريخ مع غلاف خفيف يرفع الوسط، وفي المعالجة موجة
     * جيبية مسافرة بلا اعتماد على الصوت. حد أدنى مرئي دائماً فلا تختفي الأعمدة في الصمت.
     */
    public static float barFraction(
            float historyValue, int index, int count, float phase, boolean processing) {
        return barFraction(historyValue, index, count, phase, processing, false);
    }

    /**
     * كسر عمود مع حالة تجهيز (0.6.16): نبض هادئ مسافر يدل أن الخدمة تجهز/تبدّل بدائل، لا نقاط ساكنة
     * توحي بعطل ولا موجة كلام قبل الجاهزية فعلاً.
     */
    public static float barFraction(
            float historyValue,
            int index,
            int count,
            float phase,
            boolean processing,
            boolean preparing) {
        return barFraction(historyValue, index, count, phase, processing, preparing, false);
    }

    /**
     * كسر عمود مع حالة انتظار صامت (0.6.18): في الصمت موجة هادئة مسافرة منخفضة (نحو 0.11–0.29) تدل
     * أن الاستماع حي لا متوقف، وإن ارتفع مستوى صوت فعلي تجاوزتها موجة الكلام نفسها فتستجيب قبل وصول
     * نص.
     */
    public static float barFraction(
            float historyValue,
            int index,
            int count,
            float phase,
            boolean processing,
            boolean preparing,
            boolean waiting) {
        if (count <= 0 || index < 0 || index >= count) {
            return MIN_BAR_FRACTION;
        }
        if (preparing) {
            if (Float.isNaN(phase)) return 0.26f;
            float wave = 0.26f + 0.14f * (float) Math.sin(phase * 6.28318f - index * 0.45f);
            return Math.max(MIN_BAR_FRACTION, Math.min(1f, wave));
        }
        if (processing) {
            if (Float.isNaN(phase)) return 0.38f;
            float wave = 0.38f + 0.28f * (float) Math.sin(phase * 6.28318f - index * 0.55f);
            return Math.max(MIN_BAR_FRACTION, Math.min(1f, wave));
        }
        double envelope = 0.72 + 0.28 * Math.sin(Math.PI * (index + 0.5) / count);
        float fraction =
                MIN_BAR_FRACTION
                        + (1f - MIN_BAR_FRACTION) * clampLevel(historyValue) * (float) envelope;
        fraction = Math.max(MIN_BAR_FRACTION, Math.min(1f, fraction));
        if (waiting) {
            float gentle =
                    Float.isNaN(phase)
                            ? 0.20f
                            : 0.20f + 0.09f * (float) Math.sin(phase * 6.28318f - index * 0.35f);
            return Math.max(MIN_BAR_FRACTION, Math.min(1f, Math.max(gentle, fraction)));
        }
        return fraction;
    }

    /** زمن مؤقت التسجيل: ‎0:07 ثم ‎12:34 ثم ‎1:02:03. */
    public static String formatElapsed(long elapsedMs) {
        long totalSeconds = Math.max(0, elapsedMs) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    /** حالة صالحة أو الاستماع عند قيمة فاسدة. */
    public static int clampState(int state) {
        return state == STATE_PROCESSING
                        || state == STATE_ERROR
                        || state == STATE_PREPARING
                        || state == STATE_WAITING
                ? state
                : STATE_LISTENING;
    }

    /** استماع نشط (0.6.18): استماع أو انتظار صامت؛ بينهما لا يتجمد المؤقت ولا تتعطل الأزرار. */
    public static boolean isActiveListening(int state) {
        return state == STATE_LISTENING || state == STATE_WAITING;
    }

    /** الإيقاف المربع متاح أثناء الاستماع والانتظار. */
    public static boolean isStopEnabled(int state) {
        return isActiveListening(clampState(state));
    }

    /** الاعتماد/الإرسال متاح أثناء الاستماع والانتظار. */
    public static boolean isAcceptEnabled(int state) {
        return isActiveListening(clampState(state));
    }

    /** قصّ ثواني عدّ الصمت: سالب/صفر لا تنبيه، وسقف ساعة. */
    public static int clampSilenceSeconds(int seconds) {
        if (seconds <= 0) return 0;
        return Math.min(seconds, 3600);
    }

    /** هل يظهر تنبيه العدّ؟ في الانتظار وبثوانٍ موجبة فقط. */
    public static boolean countdownVisible(int state, int seconds) {
        return clampState(state) == STATE_WAITING && seconds > 0;
    }

    /** إعلان قارئ الشاشة للعدّ دون إزعاج كل ثانية: عند بدئه وعند بلوغ خمس ثوانٍ فقط. */
    public static boolean shouldAnnounceCountdown(int previous, int current) {
        return current > 0 && (previous <= 0 || (previous > 5 && current <= 5));
    }

    /**
     * صياغة تنبيه العدّ من قالب مترجم بصيغة %d؛ قالب بلا موضع يلحق به العدد، وفارغ/صفر ثوانٍ يعيد
     * فارغاً (إخفاء)، وصياغة فاسدة تعيد القالب كما هو.
     */
    public static String formatSilenceWarning(String template, int seconds) {
        int clamped = clampSilenceSeconds(seconds);
        if (clamped <= 0 || isEmpty(template)) return "";
        if (!template.contains("%d")) {
            return template + " " + clamped;
        }
        try {
            return String.format(Locale.US, template, clamped);
        } catch (RuntimeException e) {
            return template;
        }
    }

    /**
     * نص حالة الانتظار مع النص الجزئي (0.6.18): سطر «ما زال يستمع» أولاً ثم النص كاملاً تحته فلا
     * يضيع ولا يوحي بالتوقف؛ غياب أحدهما يعرض الآخر وحده.
     */
    public static String waitingStatusText(String partial, String waitingLabel) {
        String text = partial == null ? "" : partial;
        String label = waitingLabel == null ? "" : waitingLabel;
        if (label.isEmpty()) return text;
        if (text.isEmpty()) return label;
        return label + "\n" + text;
    }

    /** الإلغاء متاح دائماً: مخرج المستخدم من أي حالة. */
    public static boolean isCancelEnabled(int state) {
        return true;
    }

    /** إعادة المحاولة تخص حالة الخطأ وحدها. */
    public static boolean isRetryEnabled(int state) {
        return clampState(state) == STATE_ERROR;
    }

    /** هل يظهر زر إجراء خطأ؟ في حالة الخطأ فقط، وإن كان في القناع، وله نص ومستمع فعلاً (0.6.16). */
    public static boolean isActionVisible(
            int state, int mask, int action, boolean hasLabel, boolean hasListener) {
        return clampState(state) == STATE_ERROR && (mask & action) != 0 && hasLabel && hasListener;
    }

    // ---------- داخلي: حالة ونصوص ----------

    private void applyLabels() {
        cancelButton.setContentDescription(emptyToNull(labels.cancel));
        stopButton.setContentDescription(emptyToNull(labels.stop));
        acceptButton.setContentDescription(emptyToNull(labels.accept));
        retryButton.setText(labels.retry == null ? "" : labels.retry);
        retryButton.setContentDescription(emptyToNull(labels.retry));
        languageButton.setText(labels.chooseLanguage == null ? "" : labels.chooseLanguage);
        languageButton.setContentDescription(emptyToNull(labels.chooseLanguage));
        voiceSettingsButton.setText(labels.voiceSettings == null ? "" : labels.voiceSettings);
        voiceSettingsButton.setContentDescription(emptyToNull(labels.voiceSettings));
        typeButton.setText(labels.typeInstead == null ? "" : labels.typeInstead);
        typeButton.setContentDescription(emptyToNull(labels.typeInstead));
        updateStatus();
    }

    private void applyState(boolean announce) {
        boolean stopEnabled = isStopEnabled(state);
        boolean acceptEnabled = isAcceptEnabled(state);
        stopButton.setEnabled(stopEnabled);
        // زر الإيقاف لا يبهت أبداً (0.6.16): شفافيته كاملة
        // دائماً وحدوده/حشوه/أيقونته تتغير بالألوان فقط،
        // فلا يظهر مربعاً باهتاً في التجهيز/المعالجة/الخطأ.
        stopButton.setAlpha(1f);
        refreshStopBackground();
        acceptButton.setEnabled(acceptEnabled);
        acceptButton.setAlpha(acceptEnabled ? 1f : 0.55f);
        cancelButton.setEnabled(isCancelEnabled(state));
        cancelButton.setAlpha(1f);
        applyDot();
        updateStatus();
        waveView.invalidate();
        if (announce && isShown()) {
            if (state == STATE_WAITING
                    && silenceSecondsRemaining <= 0
                    && !isEmpty(labels.waiting)) {
                announceForAccessibility(labels.waiting);
            } else if (state == STATE_PREPARING && !isEmpty(labels.preparing)) {
                announceForAccessibility(labels.preparing);
            } else if (state == STATE_PROCESSING && !isEmpty(labels.processing)) {
                announceForAccessibility(labels.processing);
            } else if (state == STATE_ERROR && !isEmpty(errorMessage)) {
                announceForAccessibility(errorMessage);
            }
        }
    }

    /**
     * سطر الحالة السفلي + أزرار الإجراءات: تجهيز/استماع/ معالجة/خطأ، والنص الجزئي يبقى ظاهراً مع
     * التجهيز والمعالجة والخطأ فلا يضيع كلام تشكّل أمام المستخدم.
     */
    private void updateStatus() {
        String text;
        int color;
        if (state == STATE_ERROR) {
            text = withPartial(errorMessage);
            color = red;
        } else if (state == STATE_PREPARING) {
            String preparing = !isEmpty(labels.preparing) ? labels.preparing : labels.listening;
            text = withPartial(preparing == null ? "" : preparing);
            color = muted;
        } else if (state == STATE_PROCESSING) {
            text = withPartial(labels.processing == null ? "" : labels.processing);
            color = muted;
        } else if (state == STATE_WAITING) {
            String waiting = !isEmpty(labels.waiting) ? labels.waiting : labels.listening;
            text = waitingStatusText(partialText, waiting);
            color = partialText.isEmpty() ? accent : ink;
        } else if (!partialText.isEmpty()) {
            text = partialText;
            color = ink;
        } else {
            text = labels.listening == null ? "" : labels.listening;
            color = muted;
        }
        statusView.setText(text);
        statusView.setTextColor(color);
        String warning =
                countdownVisible(state, silenceSecondsRemaining)
                        ? formatSilenceWarning(labels.silenceWarning, silenceSecondsRemaining)
                        : "";
        warningView.setText(warning);
        warningRow.setVisibility(warning.isEmpty() ? GONE : VISIBLE);
        statusView.setAccessibilityLiveRegion(
                state == STATE_ERROR
                        ? ACCESSIBILITY_LIVE_REGION_POLITE
                        : ACCESSIBILITY_LIVE_REGION_NONE);
        boolean languageVisible =
                isActionVisible(
                        state,
                        errorActions,
                        ACTION_CHOOSE_LANGUAGE,
                        !isEmpty(labels.chooseLanguage),
                        chooseLanguageListener != null);
        boolean settingsVisible =
                isActionVisible(
                        state,
                        errorActions,
                        ACTION_VOICE_SETTINGS,
                        !isEmpty(labels.voiceSettings),
                        voiceSettingsListener != null);
        boolean retryVisible =
                isActionVisible(
                        state,
                        errorActions,
                        ACTION_RETRY,
                        !isEmpty(labels.retry),
                        retryListener != null);
        boolean typeVisible =
                isActionVisible(
                        state,
                        errorActions,
                        ACTION_TYPE,
                        !isEmpty(labels.typeInstead),
                        typeListener != null);
        languageButton.setVisibility(languageVisible ? VISIBLE : GONE);
        voiceSettingsButton.setVisibility(settingsVisible ? VISIBLE : GONE);
        retryButton.setVisibility(retryVisible ? VISIBLE : GONE);
        typeButton.setVisibility(typeVisible ? VISIBLE : GONE);
        boolean anyAction = languageVisible || settingsVisible || retryVisible || typeVisible;
        actionsRowTop.setVisibility(languageVisible || settingsVisible ? VISIBLE : GONE);
        actionsRowBottom.setVisibility(retryVisible || typeVisible ? VISIBLE : GONE);
        actionsColumn.setVisibility(anyAction ? VISIBLE : GONE);
        bottomRow.setVisibility(!text.isEmpty() ? VISIBLE : GONE);
    }

    /** رسالة حالة يتبعها النص الجزئي إن وُجد، بلا ضياع. */
    private String withPartial(String message) {
        String base = message == null ? "" : message;
        if (partialText.isEmpty()) return base;
        return base.isEmpty() ? partialText : base + "\n" + partialText;
    }

    /**
     * خلفية زر الإيقاف (0.6.16): رقاقة مستديرة بحشو معتم وحدّ 2dp واضح في كل حالة وثيم — أحمر بحبر
     * داكن عند التمكين، وحشو مخلوط بالمطفأ وحدّ مطفأ وأيقونة حبرية عند التعطيل، بلا شفافية باهتة
     * أبداً. هدف اللمس 48dp كاملاً ووصف المحتوى من Labels.stop.
     */
    private void refreshStopBackground() {
        boolean enabled = isStopEnabled(state);
        GradientDrawable chip = new GradientDrawable();
        chip.setShape(GradientDrawable.RECTANGLE);
        chip.setCornerRadius(dp(14));
        chip.setColor(enabled ? red : BackgroundLogic.mix(barFill, muted, 45));
        chip.setStroke(Math.max(1, dp(2)), enabled ? ink : muted);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(14));
        stopButton.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(withAlpha(ink, 0x40)),
                        new InsetDrawable(chip, dp(4)),
                        new InsetDrawable(mask, dp(4))));
        stopButton.invalidate();
    }

    private void applyDot() {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        // انتظار: حمراء كالتسجيل، وتتحول كهرمانية أثناء
        // عدّ تنبيه الصمت؛ تجهيز/معالجة بلون التمييز.
        dot.setColor(
                state == STATE_PROCESSING || state == STATE_PREPARING
                        ? accent
                        : state == STATE_WAITING && silenceSecondsRemaining > 0 ? amber : red);
        dotView.setBackground(dot);
        if ((state != STATE_LISTENING && state != STATE_PREPARING && state != STATE_WAITING)
                || !animationsEnabled) {
            dotView.setAlpha(1f);
        }
    }

    private void showElapsed(long elapsedMs) {
        long clamped = Math.max(0, elapsedMs);
        if (clamped / 1000 == displayedElapsedMs / 1000 && displayedElapsedMs >= 0) {
            displayedElapsedMs = clamped;
            return;
        }
        displayedElapsedMs = clamped;
        timerView.setText(formatElapsed(clamped));
    }

    private void freezeTimer() {
        if (!timerRunning) return;
        timerAccumulatedMs += SystemClock.uptimeMillis() - timerStartUptimeMs;
        timerRunning = false;
        showElapsed(timerAccumulatedMs);
    }

    // ---------- داخلي: حلقات الحركة ودورة الحياة ----------

    private boolean shouldAnimate() {
        return animationsEnabled
                && isShown()
                && (state == STATE_LISTENING
                        || state == STATE_WAITING
                        || state == STATE_PREPARING
                        || state == STATE_PROCESSING);
    }

    private void ensureLoops() {
        if (shouldAnimate() && !frameScheduled) {
            frameScheduled = true;
            postDelayed(frameRunnable, FRAME_MS);
        }
        if (timerRunning && isShown() && !timerScheduled) {
            timerScheduled = true;
            postDelayed(timerRunnable, TIMER_MS);
        }
    }

    private void stopLoops() {
        removeCallbacks(frameRunnable);
        removeCallbacks(timerRunnable);
        frameScheduled = false;
        timerScheduled = false;
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        if (visibility == VISIBLE) {
            ensureLoops();
        } else {
            stopLoops();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshReducedMotion();
        refreshTheme();
        ensureLoops();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoops();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            ensureLoops();
        } else {
            stopLoops();
        }
    }

    /** احترام إيقاف الحركات في النظام: موجة ثابتة بلا نبض. */
    private void refreshReducedMotion() {
        try {
            float scale =
                    Settings.Global.getFloat(
                            getContext().getContentResolver(),
                            Settings.Global.ANIMATOR_DURATION_SCALE,
                            1f);
            animationsEnabled = scale != 0f;
        } catch (Exception ignored) {
            animationsEnabled = true;
        }
    }

    private void haptic(View view) {
        if (AppPrefs.haptics(getContext())) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static boolean isEmpty(String text) {
        return text == null || text.isEmpty();
    }

    private static String emptyToNull(String text) {
        return isEmpty(text) ? null : text;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** تموّج لمس مقصوص بشكل مستدير؛ المحتوى قد يكون فارغاً. */
    private RippleDrawable rippleBackground(
            int rippleColor, GradientDrawable content, int cornerRadiusPx) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(cornerRadiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    // خط التطبيق نفسه كـ BaseActivity، بذاكرة ثابتة خاصة.
    private static Typeface fontRegular;
    private static Typeface fontBold;
    private static boolean fontTried;

    private static Typeface appFont(Context context, boolean bold) {
        if (!fontTried) {
            fontTried = true;
            try {
                fontRegular =
                        Typeface.createFromAsset(
                                context.getAssets(), "fonts/NotoKufiArabic-Regular.ttf");
                fontBold =
                        Typeface.createFromAsset(
                                context.getAssets(), "fonts/NotoKufiArabic-Bold.ttf");
            } catch (Exception ignored) {
                fontRegular = null;
                fontBold = null;
            }
        }
        Typeface font = bold ? fontBold : fontRegular;
        if (font != null) return font;
        return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    // ---------- داخلي: موجة الأعمدة ----------

    private final class WaveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF barRect = new RectF();

        WaveView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(resolveSize(dp(120), widthSpec), resolveSize(dp(40), heightSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            // شاشة ضيقة/خط كبير: أعمدة أقل من أحدث التاريخ
            // بدل انضغاطها متداخلة.
            int visibleCount = Math.max(12, Math.min(WAVE_BAR_COUNT, width / Math.max(1, dp(6))));
            int historyOffset = WAVE_BAR_COUNT - visibleCount;
            float slot = (float) width / visibleCount;
            float barWidth = Math.max(dp(2), Math.min(dp(4), slot * 0.55f));
            float maxBarHeight = Math.max(dp(6), height - dp(4));
            float centerY = height / 2f;
            boolean processing = state == STATE_PROCESSING;
            boolean preparing = state == STATE_PREPARING;
            boolean waiting = state == STATE_WAITING;
            for (int i = 0; i < visibleCount; i++) {
                float fraction =
                        barFraction(
                                history[historyOffset + i],
                                i,
                                visibleCount,
                                phase,
                                processing,
                                preparing,
                                waiting);
                if (state == STATE_ERROR) fraction *= 0.5f;
                float barHeight = Math.max(dp(3), fraction * maxBarHeight);
                // الأقدم عند جهة البداية والأحدث عند النهاية
                // في الاتجاهين، فتتدفق الموجة مع اتجاه القراءة.
                float slotLeft = rtl ? width - (i + 1) * slot : i * slot;
                float left = slotLeft + (slot - barWidth) / 2f;
                barRect.set(
                        left, centerY - barHeight / 2f, left + barWidth, centerY + barHeight / 2f);
                int waveTarget = waiting && silenceSecondsRemaining > 0 ? amber : accent;
                int color =
                        state == STATE_ERROR
                                ? muted
                                : BackgroundLogic.mix(
                                        muted, waveTarget, Math.round(fraction * 100f));
                paint.setColor(color);
                float radius = barWidth / 2f;
                canvas.drawRoundRect(barRect, radius, radius, paint);
            }
        }
    }

    // ---------- داخلي: أزرار أيقونية مرسومة ----------

    private final class IconButton extends View {
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private int iconInk, iconMuted, iconAccent, iconRed, iconOnAccent;

        IconButton(Context context, int kind) {
            super(context);
            this.kind = kind;
            setFocusable(true);
            setClickable(true);
        }

        void applyColors(
                int inkColor, int mutedColor, int accentColor, int redColor, int onAccentColor) {
            iconInk = inkColor;
            iconMuted = mutedColor;
            iconAccent = accentColor;
            iconRed = redColor;
            iconOnAccent = onAccentColor;
            if (kind == ICON_STOP) {
                // الخلفية المحدودة تُبنى في refreshStopBackground
                // بحسب الحالة؛ لا تمسحها هنا عند تحديث الثيم.
                refreshStopBackground();
            } else if (kind == ICON_ACCEPT) {
                GradientDrawable circle = new GradientDrawable();
                circle.setShape(GradientDrawable.OVAL);
                circle.setColor(iconAccent);
                GradientDrawable mask = new GradientDrawable();
                mask.setShape(GradientDrawable.OVAL);
                mask.setColor(Color.WHITE);
                setBackground(
                        new RippleDrawable(
                                ColorStateList.valueOf(withAlpha(iconOnAccent, 0x40)),
                                new InsetDrawable(circle, dp(2)),
                                new InsetDrawable(mask, dp(2))));
            } else {
                GradientDrawable mask = new GradientDrawable();
                mask.setShape(GradientDrawable.OVAL);
                mask.setColor(Color.WHITE);
                setBackground(
                        new RippleDrawable(
                                ColorStateList.valueOf(withAlpha(iconInk, 0x33)), null, mask));
            }
            invalidate();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(Button.class.getName());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (kind == ICON_CANCEL) {
                drawTrash(canvas, cx, cy);
            } else if (kind == ICON_STOP) {
                // مربع إيقاف كبير متباين فوق رقاقته المحدودة:
                // داكن على الأحمر مفعّلاً، وحبري على الحشو
                // المطفأ معطّلاً — واضح في الحالتين (0.6.16).
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(isEnabled() ? BackgroundLogic.ON_ACCENT_DARK : iconInk);
                float half = dp(8.5f);
                rect.set(cx - half, cy - half, cx + half, cy + half);
                canvas.drawRoundRect(rect, dp(3), dp(3), paint);
            } else {
                drawArrow(canvas, cx, cy);
            }
            if (isFocused() && isEnabled()) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1, dp(2)));
                paint.setColor(iconAccent);
                float radius = Math.min(getWidth(), getHeight()) / 2f - dp(1.5f);
                canvas.drawCircle(cx, cy, radius, paint);
            }
        }

        /** سلة حذف: غطاء ومقبض وجسم وخطان داخليان. */
        private void drawTrash(Canvas canvas, float cx, float cy) {
            paint.setColor(iconInk);
            paint.setStrokeWidth(Math.max(1, dp(2)));
            canvas.drawLine(cx - dp(9), cy - dp(6), cx + dp(9), cy - dp(6), paint);
            path.reset();
            path.moveTo(cx - dp(3), cy - dp(6));
            path.lineTo(cx - dp(3), cy - dp(8.5f));
            path.lineTo(cx + dp(3), cy - dp(8.5f));
            path.lineTo(cx + dp(3), cy - dp(6));
            canvas.drawPath(path, paint);
            path.reset();
            path.moveTo(cx - dp(7), cy - dp(3.5f));
            path.lineTo(cx + dp(7), cy - dp(3.5f));
            path.lineTo(cx + dp(5.5f), cy + dp(8.5f));
            path.lineTo(cx - dp(5.5f), cy + dp(8.5f));
            path.close();
            canvas.drawPath(path, paint);
            canvas.drawLine(cx - dp(2.5f), cy - dp(0.5f), cx - dp(2.5f), cy + dp(5.5f), paint);
            canvas.drawLine(cx + dp(2.5f), cy - dp(0.5f), cx + dp(2.5f), cy + dp(5.5f), paint);
        }

        /** سهم اعتماد يشير لجهة النهاية (ينعكس في RTL). */
        private void drawArrow(Canvas canvas, float cx, float cy) {
            float dir = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1f : 1f;
            paint.setColor(iconOnAccent);
            paint.setStrokeWidth(Math.max(1, dp(2.4f)));
            canvas.drawLine(cx - dir * dp(7), cy, cx + dir * dp(5), cy, paint);
            path.reset();
            path.moveTo(cx + dir * dp(2.5f), cy - dp(5.5f));
            path.lineTo(cx + dir * dp(8), cy);
            path.lineTo(cx + dir * dp(2.5f), cy + dp(5.5f));
            canvas.drawPath(path, paint);
        }
    }
}
