package io.github.asaso.mahami;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsSeekBar;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/** أساس مشترك: عربية RTL + لوحة ألوان ليلية/نهارية + أدوات واجهة. */
public abstract class BaseActivity extends Activity {

    protected boolean dark;

    /** رمز لغة الواجهة: ar/en/fr/es/tr/ur (6.4-beta). */
    protected String lang = "ar";

    /** توافق قديم: true للإنجليزية فقط؛ للترجمة العامة استخدم lang/t(). */
    protected boolean english;

    private static Typeface fontRegular;
    private static Typeface fontBold;
    private static boolean fontTried;
    private static long lastBackgroundAt;
    private static long lastUnlockAt;
    private static int foregroundCount;
    private static boolean unlockedThisSession;
    protected int bg, surface, surfaceAlt, ink, muted, border;
    protected int titleInk;
    protected int teal, indigo, red, amber, blue;
    protected int headerFrom, headerTo;

    /** جذر الشاشة الحالي المسجّل في طبقة الحواف الموحّدة. */
    private View insetsRoot;

    private boolean imeVisibleNow;

    // إعادة تهيئة اللغة في كل الشاشات (0.6.14): توقيع اللغة/
    // الاتجاه الذي بُنيت به هذه النسخة؛ إن اختلف الحالي عند
    // العودة للمقدمة (رجوع/سحب/فتح من ودجت) تُعاد إعادة
    // الإنشاء قبل الرسم فلا تُرى شاشة بلغة قديمة أبداً.
    private String appliedLanguageSignature;
    private boolean languageRecreatePending;

    /** آخر توقيع حُدّثت به الأسطح الخارجية في هذه العملية. */
    private static String surfacesLanguageSignature;

    // مواضع تمرير عامة محفوظة عبر إعادة الإنشاء للشاشات التي
    // لا حارس تمرير خاصاً بها (ومع الحارس الخاص يبقى هو
    // الحاسم لأنه يستعيد بعدها بمرساة أدق).
    private int[] pendingVerticalScrolls;
    private int[] pendingHorizontalScrolls;
    private boolean pendingScrollRtl;
    private boolean pendingScrollScheduled;

    /** طلب إذن الميكروفون للشريط الصوتي داخل التطبيق (0.6.15). */
    private static final int REQUEST_VOICE_PERMISSION = 7102;

    private EditText pendingVoiceField;
    private int pendingVoiceTarget;
    private VoiceBarView voiceBar;
    private VoiceRecognizer voiceRecognizer;
    private EditText voiceField;
    private int voiceTarget;
    private SpeechInputLogic.Dictation voiceDictation;
    private boolean voiceStopRequested;
    private boolean voiceAcceptRequested;
    private boolean voiceFinalReady;
    // جاهزية الخدمة فعلاً (onReady): قبلها حالة تجهيز بلا
    // مؤقت/موجة كلام، والمؤقت يبدأ مرة واحدة عندها (0.6.16).
    private boolean voiceReady;
    private boolean voiceTimerStarted;
    // نص منطوق حُفظ أساساً عند إعادة محاولة/تغيير لغة كلام:
    // يبقى ظاهراً في الشريط مع الجزئي الجديد فلا يختفي.
    private String voicePreservedText = "";

    // حالة التنقل بالسحب بين الأقسام الرئيسية (6.12-beta):
    // تُسجَّل من buildBottomNav للشاشات الرئيسية الأربع فقط.
    private String swipeNavSection;
    private boolean swipeTracking;
    private boolean swipeEngaged;
    private boolean swipeExitPending;
    private float swipeDownRawX;
    private float swipeDownRawY;
    private VelocityTracker swipeVelocity;
    private TextView swipeIndicator;
    private String swipeIndicatorSection;

    // شريط تنقل ثابت ومؤشر منزلق (0.6.17): الشريط يُستخرج
    // في setContentView من شجرة المحتوى ويُثبَّت أسفل إطار
    // الشاشة، فانزلاق/تلاشي المحتوى (نقراً أو سحباً) لا
    // يحرّكه ولا يعيد بناءه. المؤشر حبّة واحدة تنزلق بين
    // التبويبات الأربعة بموضع كسري متزامن مع السحب والنقر.
    private View bottomNavWrap;

    /** حشوة لون السطح في منطقة شريط تنقل النظام (0.6.21). */
    private View bottomStripView;

    /** آخر ارتفاع محسوب لمنطقة شريط النظام (px) من الحواف. */
    private int lastSystemNavStripPx;

    private View navIndicatorPill;
    private LinearLayout navRow;
    private TextView[] navTabs;
    private int navCurrentIndex = -1;
    private float navFraction;
    private ValueAnimator navAnimator;

    /** محتوى الشاشة دون الشريط المثبّت (المنزلق وحده). */
    private View contentRootView;

    /** حركة دخول مجدولة لم تبدأ: لا يلغيها reset عند onResume. */
    private boolean navEnterPending;

    // بوابة دخول قسم محفوظة (0.6.22): استهلاك طلب الانتقال
    // لا يمحوه، بل يبقى حياً هنا حتى يُرسم الجذر المرئي
    // فعلاً وتكتمل الحركة. إعادة بناء الجذر قبل الرسم أو
    // أثناءه (تركيز خصوصاً) تعيد تطبيق التحويل على الجذر
    // الجديد بدل ضياعه على جذر مستبدل لم يُرسم قط.
    private final TransitionLogic.EnterGate navEnterGate = new TransitionLogic.EnterGate();
    private int navEnterFromIndex = -1;
    private int navEnterIndicatorFromIndex = -1;
    private int navEnterToIndex = -1;
    private int navEnterStyle;
    private int navEnterSign;

    /** جيل جذر المحتوى الحالي؛ كل setContentView جيل جديد. */
    private int contentGeneration;

    // انتقال معلّق بين قسمين رئيسيين: وجهة الشريط الجديد
    // تبدأ مؤشرها من قسم المصدر وتنزلقه لموضعه، بنفس هندسة
    // الشريط تماماً فيبدو الشريط ثابتاً والمؤشر وحده يتحرك.
    private static int pendingNavFromIndex = -1;
    private static String pendingNavTarget;
    private static long pendingNavAtMs;
    // وصول بسحب ملتزم: مؤشر المصدر أكمل انزلاقه أثناء
    // خروج المحتوى فلا يكرره، لكن محتوى الوجهة يدخل
    // بنفس النمط من الجهة المقابلة (0.6.22: كان تساوي
    // مؤشر البدء والهدف يلغي دخول المحتوى كله خطأً).
    private static boolean pendingNavViaSwipe;

    // انتقال شاشة معلّق (0.6.20): فتح شاشة فرعية (وجهة
    // محددة) أو رجوع منها (وجهة مفتوحة للشاشة المكشوفة).
    // يُسجَّل مركزياً في startActivity/finish هنا فتصل
    // الحركة كل الشاشات دون تعديلها، ويُستهلك مرة واحدة
    // قبل أول رسم للوجهة. إشارة الدخول فيزيائية محسوبة
    // لحظة الطلب باتجاه الواجهة الحالي.
    private static boolean pendingScreenActive;
    private static String pendingScreenTarget;
    private static int pendingScreenSign;
    private static long pendingScreenAtMs;

    /** حركة دخول شاشة مجدولة لم تبدأ: لا يلغيها reset. */
    private boolean screenEnterScheduled;

    // بوابة دخول شاشة فرعية/رجوع محفوظة بنفس قاعدة
    // الأقسام (0.6.22): إعادة بناء عند العودة (تركيز/
    // تنظيم/إعدادات) لا تضيّع الحركة على جذر مستبدل.
    private final TransitionLogic.EnterGate screenEnterGate = new TransitionLogic.EnterGate();
    private int screenEnterStyle;
    private int screenEnterSignValue;

    /** هل ظهرت هذه النسخة من قبل؟ الرجوع يكشف نسخة قائمة. */
    private boolean resumedBefore;

    @Override
    protected void attachBaseContext(Context newBase) {
        String code = AppPrefs.language(newBase);
        Locale locale = I18n.localeFor(code);
        // التواريخ/الأرقام المنسقة بـ Locale الافتراضي تتبع لغة الواجهة؛
        // الصيغ المخزنة (ISO في القاعدة والمزامنة) لا تمر من هنا.
        Locale.setDefault(locale);
        Configuration config = new Configuration(newBase.getResources().getConfiguration());
        config.setLocale(locale);
        // اتجاه التخطيط: RTL للعربية/الأردية وLTR للباقي، مع بقاء فرض
        // الاتجاه اليدوي من إعدادات المظهر غالباً على اللغة.
        boolean rtl = DisplayLogic.isRtl(UiPrefs.display(newBase).direction, code);
        config.setLayoutDirection(new Locale(rtl ? "ar" : "en"));
        super.attachBaseContext(newBase.createConfigurationContext(config));
    }

    /** تحديث حقلي اللغة من الإعدادات المحفوظة. */
    protected void refreshLanguage() {
        lang = AppPrefs.language(this);
        english = "en".equals(lang);
        // التواريخ/الأرقام المنسقة بـ Locale الافتراضي تتبع
        // لغة الواجهة الحالية حتى لو تأجلت إعادة إنشاء هذه
        // الشاشة (بثّ مساعد جارٍ مثلاً)؛ attachBaseContext
        // يضبطه عند الإنشاء وهذا يبقيه مواكباً عند العودة.
        Locale.setDefault(I18n.localeFor(lang));
    }

    // ---------- إعادة تهيئة اللغة في كل الشاشات (0.6.14) ----------
    // كان تغيير اللغة يعيد إنشاء شاشة الإعدادات وحدها وتبقى
    // بقية المكدس (مهامي أولها) بالنصوص القديمة حتى إعادة
    // إنشاء قسرية كزر الشمس. الآن: كل شاشة تسجّل توقيع لغتها
    // عند إنشائها، وعند عودتها للمقدمة (onStart/onResume/
    // onConfigurationChanged) إن قدم التوقيع تُعاد إنشاؤها
    // فوراً قبل الرسم — آلية المظهر نفسها (recreate) لكن على
    // كل شاشة. يشمل ذلك «حسب لغة الهاتف» عند تغيّر لغة النظام
    // (إعادة إنشاء النظام لعدم إعلان locale في configChanges،
    // وهذا الفحص شبكة أمان إن وصل التغيّر بطريق آخر) واستيراد
    // نسخة احتياطية غيّرت اللغة. الحوارات تُبنى عند فتحها
    // بالنصوص الحالية دائماً، فبعد إعادة تهيئة الشاشة يفتح أي
    // حوار باللغة الجديدة؛ وحوار مفتوح أثناء تغيير اللغة
    // مستحيل عملياً لأن التغيير يتطلب تفاعل شاشة الإعدادات.

    /**
     * توقيع اختيار اللغة الحالي كاملاً (0.6.24): الوضع المحفوظ (system/رمز/custom) واللغة الفعّالة
     * واتجاه التخطيط ومراجعة الحزمة المضافة. كان يضم الفعّالة والاتجاه فقط، فتبديل «حسب لغة
     * الهاتف»↔يدوي بنفس اللغة الفعّالة وإعادة استيراد حزمة معدّلة بنفس الوضع لا يغيّران التوقيع
     * وتبقى شاشات المكدس بنصوص قديمة.
     */
    protected final String currentLanguageSignature() {
        String mode = AppPrefs.languageMode(this);
        String code = AppPrefs.language(this);
        boolean rtl = DisplayLogic.isRtl(UiPrefs.display(this).direction, code);
        return LanguageRefreshLogic.selectionSignature(
                mode, code, rtl, I18n.customPackRevision(mode));
    }

    /** هل بُنيت هذه النسخة بلغة/اتجاه غير الحاليين؟ */
    protected final boolean isLanguageStale() {
        return LanguageRefreshLogic.isStale(appliedLanguageSignature, currentLanguageSignature());
    }

    /** هل طلبنا إعادة إنشاء للغة والنسخة الحالية مغادِرة؟ */
    protected final boolean isLanguageRecreatePending() {
        return languageRecreatePending;
    }

    /**
     * خطّاف أمان: شاشة بحالة جارية لا تحتمل إعادة الإنشاء الآن (بثّ مساعد مثلاً) تعيد false فتبقى
     * كما هي مؤقتاً، وتُعاد تهيئتها عند أول فحص بعد انتهاء الحالة.
     */
    protected boolean canRecreateForLanguage() {
        return true;
    }

    /**
     * إعادة إنشاء هذه الشاشة إن قدمت لغتها. يعيد true إن طُلبت إعادة الإنشاء (على المستدعي تجنّب
     * فتح حوارات أو معالجة روابط في النسخة المغادِرة؛ النسخة الجديدة تعالجها باللغة الجديدة).
     */
    protected final boolean recreateForLanguageIfStale() {
        if (!LanguageRefreshLogic.shouldRecreate(
                        appliedLanguageSignature,
                        currentLanguageSignature(),
                        isFinishing(),
                        isDestroyed(),
                        languageRecreatePending)
                || !canRecreateForLanguage()) {
            return false;
        }
        languageRecreatePending = true;
        refreshLanguageSurfaces(this);
        surfacesLanguageSignature = currentLanguageSignature();
        recreate();
        return true;
    }

    /**
     * تطبيق تغيير لغة حفظه المستدعي تواً في AppPrefs: تحديث الودجت والإشعارات القابلة للتحديث فوراً
     * وإعادة إنشاء الشاشة الحالية؛ بقية المكدس تُعاد تهيئتها عند عودتها قبل أن تُرى
     * (recreateForLanguageIfStale).
     */
    protected final void applyLanguageChange() {
        refreshLanguageSurfaces(this);
        surfacesLanguageSignature = currentLanguageSignature();
        languageRecreatePending = true;
        recreate();
    }

    /**
     * تحديث ما يعيش خارج الشاشات بلغة الواجهة الحالية: كل نسخ الودجت، إشعار صوت التركيز الجاري إن
     * وُجد، وأسماء/ أوصاف قنوات الإشعارات المنشأة أصلاً. الإشعارات المرسلة وانتهت (تذكير/انتقال
     * مرحلة) لقطات لا تُعاد حتى لا يتكرر تنبيهها؛ والقادمة تُبنى بلغة وقت إرسالها أصلاً.
     */
    public static void refreshLanguageSurfaces(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        try {
            TasksWidgetProvider.refreshAll(app);
        } catch (Exception ignored) {
            // ودجت لا يجب أن يعطّل تغيير اللغة
        }
        try {
            FocusSoundService.refreshNotificationLanguage();
            TickSoundService.refreshNotificationLanguage();
        } catch (Exception ignored) {
            // كما الودجت
        }
        try {
            NotificationManager nm =
                    (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            for (LanguageRefreshLogic.ChannelSpec spec : LanguageRefreshLogic.CHANNELS) {
                // القائمة فقط: إعادة الإنشاء بنفس المعرّف
                // تحدّث الاسم/الوصف وتبقي الأهمية وإعدادات
                // المستخدم؛ غير المنشأة لا تظهر في النظام مبكراً.
                if (nm.getNotificationChannel(spec.id) == null) continue;
                NotificationChannel channel =
                        new NotificationChannel(
                                spec.id,
                                I18n.t(app, spec.nameKeyAr),
                                NotificationManager.IMPORTANCE_DEFAULT);
                if (spec.descriptionKeyAr != null) {
                    channel.setDescription(I18n.t(app, spec.descriptionKeyAr));
                }
                nm.createNotificationChannel(channel);
            }
        } catch (Exception ignored) {
            // أسماء القنوات تجميلية؛ لا تعطّل تغيير اللغة
        }
    }

    /** ترجمة نص رئيسي حسب لغة الواجهة (العربية هي الأصل). */
    public String t(String arabic) {
        return I18n.t(this, arabic);
    }

    protected DisplayLogic.Settings display() {
        return UiPrefs.display(this);
    }

    protected boolean rtl() {
        return DisplayLogic.isRtl(display().direction, lang);
    }

    protected int layoutDir() {
        return rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
    }

    protected int textDir() {
        return rtl() ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR;
    }

    /** شارة النسخة التجريبية هادئة بجانب العناوين (صبغة كهرمانية). */
    protected TextView betaBadge() {
        TextView badge = text("تجريبي", 10.5f, amber, true);
        badge.setSingleLine(true);
        badge.setGravity(Gravity.CENTER);
        // حشوة عمودية تكبر مع الخط وتصغير تلقائي عند ضيق
        // الصف، بدل قصّ العلامات أو انقسام الكلمة.
        int padV = dp(DisplayLogic.labelPadVDp(2, 10.5f, effectiveFontScale(), lang));
        badge.setPadding(dp(7), padV, dp(7), padV);
        applyLabelAutoSize(badge, 10.5f * UiPrefs.fontScale(this));
        badge.setBackground(
                roundedBorder(
                        BackgroundLogic.tintOn(amber, surface),
                        BackgroundLogic.mix(amber, border, 45),
                        DisplayLogic.RADIUS_PILL));
        badge.setContentDescription(t("نسخة تجريبية"));
        return badge;
    }

    protected Typeface appFont(boolean bold) {
        if (!fontTried) {
            fontTried = true;
            try {
                fontRegular =
                        Typeface.createFromAsset(getAssets(), "fonts/NotoKufiArabic-Regular.ttf");
                fontBold = Typeface.createFromAsset(getAssets(), "fonts/NotoKufiArabic-Bold.ttf");
            } catch (Exception ignored) {
                fontRegular = null;
                fontBold = null;
            }
        }
        Typeface f = bold ? fontBold : fontRegular;
        if (f != null) return f;
        return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    private final java.util.Map<Integer, Typeface> sectionFonts = new java.util.HashMap<>();

    /** خط قسم: ملف خارجي إن وُجد، وإلا عائلة مدمجة مختارة. */
    protected Typeface sectionFont(int section, boolean bold) {
        Typeface cached = sectionFonts.get(section * 2 + (bold ? 1 : 0));
        if (cached != null) return cached;
        Typeface result = null;
        String file = UiPrefs.fontFile(this, section);
        if (file != null && !file.isEmpty()) {
            try {
                result =
                        Typeface.createFromFile(
                                new java.io.File(new java.io.File(getFilesDir(), "fonts"), file));
                if (bold) result = Typeface.create(result, Typeface.BOLD);
            } catch (Exception ignored) {
                result = null;
            }
        }
        if (result == null) {
            String langFamily = UiPrefs.langFontFamily(this, AppPrefs.language(this));
            String family =
                    langFamily != null && !langFamily.isEmpty()
                            ? langFamily
                            : UiPrefs.fontFamily(this, section);
            if ("sans".equals(family)) {
                result = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
            } else if ("serif".equals(family)) {
                result = Typeface.create(Typeface.SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
            } else if ("mono".equals(family)) {
                result =
                        Typeface.create(
                                Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
            } else if ("condensed".equals(family)
                    || "light".equals(family)
                    || "cursive".equals(family)
                    || "rounded".equals(family)) {
                String name =
                        "condensed".equals(family)
                                ? "sans-serif-condensed"
                                : "light".equals(family)
                                        ? "sans-serif-light"
                                        : "cursive".equals(family) ? "cursive" : "sans-serif";
                result = Typeface.create(name, bold ? Typeface.BOLD : Typeface.NORMAL);
            } else {
                result = appFont(bold);
            }
        }
        sectionFonts.put(section * 2 + (bold ? 1 : 0), result);
        return result;
    }

    /** اهتزاز لمسي خفيف (قابل للإيقاف من الإعدادات). */
    protected void haptic(View view) {
        if (view != null && AppPrefs.haptics(this)) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    // ---------- قفل التطبيق ----------
    // يُفحص عند عودة أي شاشة للمقدمة؛ شاشة القفل نفسها مستثناة بالاسم حتى
    // لا تعتمد الطبقة الأساسية على كلاس لم يُبنَ بعد في ترتيب التجميع.

    @Override
    protected void onResume() {
        super.onResume();
        // نسخة مغادِرة لإعادة تهيئة اللغة: لا قفل ولا حواف
        // هنا؛ النسخة الجديدة باللغة الجديدة تتولى كل شيء.
        if (languageRecreatePending) return;
        // فحص ثانٍ بعد onStart: حالة كانت تمنع إعادة الإنشاء
        // وانتهت، أو لغة تغيّرت أثناء بقاء الشاشة في المقدمة
        // (استيراد نسخة احتياطية مثلاً).
        if (recreateForLanguageIfStale()) return;
        // ثيم/مظهر تغيّر في شاشة أخرى: هذه الشاشة في المكدس
        // تحمل لوحة قديمة، فتُعاد تهيئتها فور عودتها للمقدمة
        // في كل الواجهات دون خروج وعودة يدويين
        if (appliedVisualSignature != null
                && !appliedVisualSignature.equals(currentVisualSignature())) {
            appliedVisualSignature = currentVisualSignature();
            recreate();
            return;
        }
        // عودة لقسم غادرناه بسحب: إزاحة/شفافية الخروج لا تبقى.
        resetSwipeContentTransform();
        // قسم رئيسي قائم في المكدس كُشف بـ CLEAR_TOP عند ضغط
        // تبويبه (مهامي/المساعد لا يعيدان setContentView عند
        // العودة): حركة الدخول والمؤشر تُجدولان هنا وإلا لم
        // يتحركا أبداً في هذا الاتجاه (0.6.21). أول ظهور مرّ
        // بـ setContentView فلا جدولة مضاعفة، والاستهلاك مرة
        // واحدة داخل scheduleNavEnterTransition.
        String resumeSection = SwipeNavLogic.sectionForActivity(getClass().getSimpleName());
        if (resumeSection != null
                && TransitionLogic.shouldAnimateExistingSectionReturn(
                        pendingNavTarget,
                        resumeSection,
                        pendingNavAtMs,
                        System.currentTimeMillis(),
                        resumedBefore)) {
            scheduleNavEnterTransition(getWindow().getDecorView(), resumeSection);
        }
        // رجوع من شاشة فرعية أُغلقت للتو: دخول عكسي على
        // المحتوى القائم نفسه (يُطبَّق قبل أول رسم، وبعد أي
        // إعادة بناء متزامنة في onResume للشاشة الفرعية).
        scheduleScreenEnterTransition(true);
        resumedBefore = true;
        refreshLanguage();
        // العودة من حوار/تطبيق آخر/تغيّر أزرار النظام: إعادة طلب
        // الحواف حتى لا تبقى حشوة قديمة من وضع سابق.
        refreshInsets();
        applyLockWindowFlag();
        // قفل على مهامي: تثبيت الشاشة عند بدء مرحلة مقفلة
        // وفكّه عند انتهاء الوقت، من أي شاشة في التطبيق.
        LockOnApp.applyPinning(this);
        if (getClass().getSimpleName().equals("LockActivity")) return;
        if (isLockRequiredNow()) {
            unlockedThisSession = false;
            Intent lock = new Intent();
            lock.setClassName(this, "io.github.asaso.mahami.LockActivity");
            lock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(lock);
        } else {
            // قائمة الصلاحيات (0.6.34): تحديث صفوفها عند
            // العودة من إعدادات النظام، وعرضها التلقائي مرة
            // لكل حقبة إصدار كبرى من الرئيسية بعد معالج
            // الإعداد — أبداً فوق قفل مطلوب أو قفل صارم،
            // وحراسها الكاملة في PermissionsPromptLogic.
            PermissionsPromptUi.refreshIfShowing(this);
            PermissionsPromptUi.maybeShowOnLaunch(this);
        }
    }

    @Override
    protected void onPause() {
        // مغادرة الشاشة (تنقّل/تعرف صوتي/خلفية) تنهي أي سحب
        // تنقّل جارٍ فلا يبقى مؤشر أو إزاحة محتوى عند العودة،
        // وتلغي انتقال خروج لم يكتمل حتى لا يحدث في الخلفية.
        swipeExitPending = false;
        // دخول مجدول لم يُرسم بعد لا يحجب جدولة عودة لاحقة؛
        // مستمعه القائم يتحقق من صلاحية الطلب عند رسمه.
        screenEnterScheduled = false;
        resetSwipeNavGesture(true);
        // مغادرة الشاشة أو مكالمة تنهي جلسة الصوت بنظافة
        // دون إدراج نص لم يعتمده المستخدم.
        dismissVoiceBar(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        dismissVoiceBar(false);
        // حوار صلاحيات على شاشة تُدمَّر (لغة) يُغلق بلا
        // تسرب نافذة وبلا احتسابه تخطياً من المستخدم
        PermissionsPromptUi.dismissFor(this);
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        foregroundCount++;
        // أبكر نقطة عند العودة من المكدس (رجوع/سحب/رابط ودجت):
        // إعادة التهيئة قبل onResume والرسم فلا وميض لغة قديمة.
        recreateForLanguageIfStale();
    }

    /**
     * حفظ مواضع تمرير الشاشة كلها عبر إعادة الإنشاء (لغة/ مظهر/تدوير نظامي) حتى للشاشات بلا حارس
     * تمرير خاص؛ الشاشات ذات الحارس تستدعي super أولاً كالمعتاد فيُحفظ موضعها بمرساة الحارس الأدق
     * أيضاً وتستعيده بعد العام. حالة الأقسام القابلة للطي محفوظة أصلاً في مواضعها (تركيز: AppPrefs،
     * مساعدة/تنظيم: حالة محفوظة).
     */
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        View content = findViewById(android.R.id.content);
        if (content == null) return;
        ArrayList<ScrollView> vertical = new ArrayList<ScrollView>();
        ArrayList<HorizontalScrollView> horizontal = new ArrayList<HorizontalScrollView>();
        collectScrollViews(content, vertical, horizontal);
        int[] verticalY = new int[vertical.size()];
        for (int i = 0; i < vertical.size(); i++) {
            verticalY[i] = vertical.get(i).getScrollY();
        }
        int[] horizontalX = new int[horizontal.size()];
        for (int i = 0; i < horizontal.size(); i++) {
            horizontalX[i] = horizontal.get(i).getScrollX();
        }
        outState.putIntArray("baseScrollY", verticalY);
        outState.putIntArray("baseScrollX", horizontalX);
        outState.putBoolean("baseScrollRtl", rtl());
    }

    private void collectScrollViews(
            View view, ArrayList<ScrollView> vertical, ArrayList<HorizontalScrollView> horizontal) {
        if (view == null) return;
        if (view instanceof ScrollView) {
            vertical.add((ScrollView) view);
        } else if (view instanceof HorizontalScrollView) {
            horizontal.add((HorizontalScrollView) view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectScrollViews(group.getChildAt(i), vertical, horizontal);
            }
        }
    }

    /**
     * جدولة استعادة مواضع التمرير المحفوظة بعد أول تخطيط وقبل أول رسم، فلا قفز ولا اهتزاز. تُستدعى
     * من setContentView مرة واحدة؛ إن اختلف عدد مناطق التمرير عن المحفوظ لا تُستعاد (بنية مختلفة لا
     * تقابل بعضها).
     */
    private void scheduleScrollRestore(final View root) {
        if (root == null
                || pendingScrollScheduled
                || (pendingVerticalScrolls == null && pendingHorizontalScrolls == null)) {
            return;
        }
        pendingScrollScheduled = true;
        root.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                root.getViewTreeObserver().removeOnPreDrawListener(this);
                                restoreScrollPositions(root);
                                return true;
                            }
                        });
    }

    private void restoreScrollPositions(View root) {
        int[] savedY = pendingVerticalScrolls;
        int[] savedX = pendingHorizontalScrolls;
        boolean savedRtl = pendingScrollRtl;
        pendingVerticalScrolls = null;
        pendingHorizontalScrolls = null;
        ArrayList<ScrollView> vertical = new ArrayList<ScrollView>();
        ArrayList<HorizontalScrollView> horizontal = new ArrayList<HorizontalScrollView>();
        collectScrollViews(root, vertical, horizontal);
        if (savedY != null
                && LanguageRefreshLogic.canRestoreScrolls(savedY.length, vertical.size())) {
            for (int i = 0; i < savedY.length; i++) {
                ScrollView scroll = vertical.get(i);
                int max =
                        scroll.getChildCount() == 0
                                ? 0
                                : Math.max(
                                        0,
                                        scroll.getChildAt(0).getHeight()
                                                - scroll.getHeight()
                                                + scroll.getPaddingTop()
                                                + scroll.getPaddingBottom());
                int target = LanguageRefreshLogic.clampPosition(savedY[i], max);
                scroll.scrollTo(0, target);
                // قتل أي انزلاق جارٍ فوق الموضع المستعاد.
                scroll.smoothScrollTo(0, target);
            }
        }
        if (savedX != null
                && LanguageRefreshLogic.canRestoreScrolls(savedX.length, horizontal.size())) {
            boolean rtlNow = rtl();
            for (int i = 0; i < savedX.length; i++) {
                HorizontalScrollView row = horizontal.get(i);
                int max =
                        row.getChildCount() == 0
                                ? 0
                                : Math.max(
                                        0,
                                        row.getChildAt(0).getWidth()
                                                - row.getWidth()
                                                + row.getPaddingLeft()
                                                + row.getPaddingRight());
                int x = savedX[i];
                // انعكاس الاتجاه مع اللغة: ما كان عند جهة
                // البداية يبقى عند جهة البداية.
                if (rtlNow != savedRtl) {
                    x = ScrollStabilityLogic.mirrorHorizontal(x, max);
                }
                x = LanguageRefreshLogic.clampPosition(x, max);
                row.scrollTo(x, 0);
                row.smoothScrollTo(x, 0);
            }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        foregroundCount = Math.max(0, foregroundCount - 1);
        // يُحسب الغياب فقط عند مغادرة التطبيق فعلياً، لا عند التنقل
        // الداخلي ولا التدوير/تغيير الإعدادات: التدوير لا يفتح قفلاً
        // مطلوباً ولا يقفل جلسة مفتوحة (الحالة كما هي تماماً).
        if (foregroundCount == 0 && !isChangingConfigurations()) {
            lastBackgroundAt = System.currentTimeMillis();
        }
    }

    /**
     * هل القفل مطلوب الآن؟ تستخدمه الشاشات لتأجيل أي محتوى وارد من خارج التطبيق (رابط ودجت/إشعار)
     * حتى ينجح الفتح، فلا يظهر حوار مهمة أو لوحة مفاتيح فوق/تحت شاشة القفل.
     */
    /**
     * أُغلقت قائمة الصلاحيات من هذه الشاشة (0.6.34): خطّاف تحديث ملخصات تعتمد على حالات الصلاحيات،
     * كصف الإعدادات، دون مغادرة الشاشة والعودة إليها.
     */
    protected void onPermissionsPromptClosed() {}

    protected boolean isLockRequiredNow() {
        return PinLogic.shouldRequireLock(
                AppPrefs.lockEnabled(this),
                unlockedThisSession,
                lastBackgroundAt,
                lastUnlockAt,
                AppPrefs.lockTimeoutSeconds(this) * 1000L,
                System.currentTimeMillis());
    }

    /**
     * عند تفعيل القفل + إخفاء العناوين: FLAG_SECURE يمنع لقطة «التطبيقات الحديثة» ولقطات الشاشة من
     * تسريب عناوين المهام.
     */
    private void applyLockWindowFlag() {
        try {
            if (AppPrefs.lockEnabled(this) && AppPrefs.hideTitlesWhenLocked(this)) {
                getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Exception ignored) {
            // نافذة غير جاهزة بعد؛ يُعاد التطبيق في onResume التالي
        }
    }

    public static void markUnlocked() {
        unlockedThisSession = true;
        lastUnlockAt = System.currentTimeMillis();
        lastBackgroundAt = 0;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        dark = AppPrefs.isDark(this);
        refreshLanguage();
        // توقيع لغة هذه النسخة ومواضع تمرير النسخة السابقة؛
        // وأسطح خارجية قديمة إن تغيّرت اللغة والعملية ميتة
        // (لغة نظام جديدة مثلاً) تُحدَّث مرة واحدة هنا.
        appliedLanguageSignature = currentLanguageSignature();
        if (savedInstanceState != null) {
            pendingVerticalScrolls = savedInstanceState.getIntArray("baseScrollY");
            pendingHorizontalScrolls = savedInstanceState.getIntArray("baseScrollX");
            pendingScrollRtl = savedInstanceState.getBoolean("baseScrollRtl", rtl());
        }
        if (LanguageRefreshLogic.shouldRefreshSurfaces(
                surfacesLanguageSignature, appliedLanguageSignature)) {
            refreshLanguageSurfaces(this);
            surfacesLanguageSignature = appliedLanguageSignature;
        }
        setTheme(dark ? R.style.AppThemeDark : R.style.AppThemeLight);
        super.onCreate(savedInstanceState);
        applyPalette();
        appliedVisualSignature = currentVisualSignature();
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
        CrashLog.install(this);
        DailyReview.reschedule(this);
        // طبقة حواف موحّدة: المحتوى يمتد خلف شريطي النظام دائماً
        // (edge-to-edge صريح لا مفروض فقط على أندرويد 15+ مع
        // targetSdk 36)، وapplyInsets يضيف حشوة آمنة كاملة فوق
        // الجذر. قبل هذا كان السلوك يختلف باختلاف إصدار النظام
        // وجهاز سامسونج، فتارة تُحسب الحواف وتارة تتداخل.
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        // منطقة شريط تنقل النظام أسفل الشاشة (0.6.21): حيث
        // آخر الشاشة شريط سطحي (الأقسام الأربع/الإعداد
        // الأولي) لون النافذة الاحتياطي هو سطح القائمة نفسه
        // والحشوة المرسومة داخل الشاشة (setContentView) هي
        // الضمان الفعلي حيث يتجاهل النظام لون النافذة مع
        // edge-to-edge (أندرويد 15+/سامسونج). بقية الشاشات
        // شفافة فتمتد خلفيتها/مشهدها حتى الحافة بلا شريط
        // لوني منفصل. فرض تباين النظام ملغي أدناه فلا تعتيم
        // خاص به فوق لوننا الموحّد.
        BackgroundLogic.Palette stripPalette =
                BackgroundLogic.palette(UiPrefs.theme(this, dark), dark);
        int bottomStripColor =
                BackgroundLogic.bottomStripColor(getClass().getSimpleName(), stripPalette);
        window.setNavigationBarColor(
                BackgroundLogic.paintsBottomStrip(getClass().getSimpleName())
                        ? bottomStripColor
                        : Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        flags |=
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        // أيقونات شريط الحالة بحسب وضع الشاشة، وأيقونات
        // شريط التنقل بحسب لون منطقته الموحّد فعلياً (سطح
        // القائمة أو خلفية الشاشة) لا بافتراض الوضع وحده،
        // فتبقى مقروءة في كل ثيم وخلفية (0.6.21).
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (BackgroundLogic.darkSystemIconsFor(bottomStripColor)) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
        WindowManager.LayoutParams attrs = window.getAttributes();
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attrs);
        }
    }

    /**
     * التدوير/تغيّر الحجم دون إعادة إنشاء (configChanges في المانيفست) يحفظ حالة الشاشة والمحادثة
     * والحوار، لكن الحواف تتغير (نوتش جانبي، شريط تنقل جانبي): نعيد طلبها ونعيد التخطيط فوراً بدل
     * بقاء حشوة الوضع العمودي.
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // تغيّر لغة نظام وصل كتغيّر إعدادات بدل إعادة إنشاء
        // نظامية (بعض الأجهزة/أوضاع لغة التطبيق): إعادة تهيئة
        // فورية باللغة الجديدة بدل بقاء نصوص قديمة.
        if (recreateForLanguageIfStale()) return;
        refreshInsets();
        // قائمة صلاحيات مفتوحة عند التدوير: حجمها يتبع
        // الوضع الجديد فلا تُقص أزرارها أسفل الشاشة
        PermissionsPromptUi.resizeIfShowing(this);
        View content = findViewById(android.R.id.content);
        if (content != null) content.requestLayout();
    }

    /** إعادة طلب حواف النظام للجذر المسجّل (إصلاح عرض/عودة/تدوير). */
    protected void refreshInsets() {
        if (insetsRoot != null) insetsRoot.requestApplyInsets();
        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        if (decor != null) decor.requestApplyInsets();
    }

    protected boolean imeVisible() {
        return imeVisibleNow;
    }

    /** خطّاف: تغيّرت رؤية لوحة المفاتيح (إخفاء صفوف ثانوية مثلاً). */
    protected void onImeVisibilityChanged(boolean visible) {}

    /**
     * لوحة الألوان من ثيم 6.6-beta المحفوظ لهذا الوضع (ليلي/نهاري كلٌّ على حدة)؛ الافتراضي يطابق
     * ألوان ما قبل 6.6 حرفياً. لون التمييز المختار يلوّن التمييز والترويسة فوق أي ثيم، ويُحفظ هو
     * أيضاً لكل وضع.
     */
    private String appliedVisualSignature;

    /** بصمة كل ما يغيّر شكل الشاشة: ثيم وخلفية وخطوط وأشكال. */
    private String currentVisualSignature() {
        DisplayLogic.Settings d = UiPrefs.display(this);
        return AppPrefs.isDark(this)
                + "|"
                + UiPrefs.theme(this, AppPrefs.isDark(this))
                + "|"
                + UiPrefs.backgroundKind(this)
                + "|"
                + UiPrefs.scrimPct(this)
                + "|"
                + UiPrefs.accent(this, AppPrefs.isDark(this))
                + "|"
                + UiPrefs.fontFamily(this, 0)
                + UiPrefs.fontFamily(this, 1)
                + UiPrefs.fontFamily(this, 2)
                + "|"
                + UiPrefs.textSectionColor(this, 0)
                + ","
                + UiPrefs.textSectionColor(this, 1)
                + ","
                + UiPrefs.textSectionColor(this, 2)
                + "|"
                + d.cornerDp
                + ","
                + d.density
                + ","
                + d.fontScale
                + "|"
                + UiPrefs.langFontFamily(this, AppPrefs.language(this));
    }

    private void applyPalette() {
        BackgroundLogic.Palette palette = BackgroundLogic.palette(UiPrefs.theme(this, dark), dark);
        bg = palette.bg;
        surface = palette.surface;
        surfaceAlt = palette.surfaceAlt;
        ink = palette.ink;
        muted = palette.muted;
        int bodyColor = UiPrefs.textSectionColor(this, UiPrefs.TEXT_SECTION_BODY);
        if (bodyColor != 0) ink = bodyColor;
        int metaColor = UiPrefs.textSectionColor(this, UiPrefs.TEXT_SECTION_META);
        if (metaColor != 0) muted = metaColor;
        else if (bodyColor != 0) muted = bodyColor;
        int titleColor = UiPrefs.textSectionColor(this, UiPrefs.TEXT_SECTION_TITLE);
        titleInk = titleColor != 0 ? titleColor : ink;
        border = palette.border;
        teal = palette.teal;
        indigo = palette.indigo;
        red = palette.red;
        amber = palette.amber;
        blue = palette.blue;
        headerFrom = palette.headerFrom;
        headerTo = palette.headerTo;
        int chosenAccent = UiPrefs.accent(this, dark);
        if (chosenAccent != 0) {
            int acc = UiPrefs.accentColor(chosenAccent, dark);
            teal = acc;
            // طرف الترويسة: التمييز الليلي ساطع ليناسب النص على
            // الداكن، لكن عنوان الترويسة أبيض فكان يذوب فوقه
            // (ذهبي/أخضر بتباين ~1.5). يُعتَّم للنصف فيبقى لونه
            // ويتجاوز الأبيض فوقه 5.5؛ النهاري غامق أصلاً.
            headerFrom = dark ? BackgroundLogic.mix(acc, 0xFF000000, 50) : acc;
        }
    }

    /**
     * حقن الخلفية مركزياً (6.6-beta): كل شاشة تُغلَّف بإطار فيه ProceduralBackground خلف المحتوى
     * ممتدة خلف أشرطة النظام، والمحتوى فوقها بخلفية شفافة وحوافه الموحّدة كما هي تماماً
     * (applyInsets على جذر المحتوى لا على الإطار). هكذا تصل الخلفية الكاملة لشاشة التركيز والطبقة
     * الخفيفة لمهامي/ تنظيم/إحصائيات دون تعديل كل شاشة، وبقية الشاشات ترى لون الثيم الصلب نفسه كما
     * قبل. إعادة البناء (setContentView جديد) تعيد الحقن بالقيم المحفوظة الحالية.
     */
    @Override
    public void setContentView(View view) {
        if (view == null) {
            super.setContentView(view);
            return;
        }
        int screen = BackgroundLogic.screenForActivity(getClass().getSimpleName());
        int strength = UiPrefs.backgroundStrength(this, screen);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setLayoutDirection(layoutDir());
        wrapper.setBackgroundColor(bg);
        ProceduralBackground background = new ProceduralBackground(this);
        background.configure(
                UiPrefs.backgroundKind(this), strength, UiPrefs.scrimPct(this), bg, dark);
        wrapper.addView(
                background,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        // جذر المحتوى كان يرسم لون الثيم الصلب؛ الشفافية تُظهر
        // الخلفية/التعتيم خلفه، والبطاقات والقائمة السفلية تبقى
        // معتمة كما هي لضمان التباين.
        view.setBackgroundColor(Color.TRANSPARENT);
        // شريط تنقل ثابت (0.6.17): في الأقسام الأربعة يُستخرج
        // الشريط من شجرة المحتوى ويُثبَّت أسفل الإطار، وهامش
        // المحتوى السفلي بارتفاعه يحجز مكانه فلا يتداخل مع
        // المحتوى/الزر العائم/حقل الإدخال، وانزلاق المحتوى
        // عند الانتقال لا يحرّكه أبداً. موضعه فوق حواف النظام
        // كما كان داخل العمود تماماً (هامش سفلي = الحافة
        // الموحّدة نفسها). الشاشات الفرعية بلا شريط أصلاً.
        contentRootView = view;
        // جيل جديد: بوابتا الدخول تعرفان أن الجذر المرئي
        // تبدّل فتعيدان التطبيق عليه في نهاية هذه الدالة
        // إن كانتا حيتين، بدل بقاء الحركة على جذر مهجور.
        contentGeneration++;
        navEnterGate.markVisibleGeneration(contentGeneration);
        screenEnterGate.markVisibleGeneration(contentGeneration);
        View pinnedNav = null;
        String section = SwipeNavLogic.sectionForActivity(getClass().getSimpleName());
        if (section != null) {
            pinnedNav = findBottomNav(view);
        }
        if (pinnedNav != null && pinnedNav.getParent() instanceof ViewGroup) {
            ((ViewGroup) pinnedNav.getParent()).removeView(pinnedNav);
        } else {
            pinnedNav = null;
        }
        bottomNavWrap = pinnedNav;
        wrapper.addView(
                view,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // حشوة منطقة شريط تنقل النظام (0.6.21): حيث آخر
        // الشاشة شريط سطحي مرفوع فوق حواف النظام (الأقسام
        // الأربع، خطوات الإعداد الأولي) تُرسم تحتَه حشوة
        // بلون سطحه نفسه بارتفاع منطقة النظام والهامش
        // اليدوي، فيبدو الشريط والمنطقة امتداداً واحداً لا
        // شريطاً لونياً منفصلاً من خلفية/مشهد الشاشة. هندسة
        // المحتوى والقائمة والزر العائم والتمرير لا تتغير
        // إطلاقاً: الحشوة خلف القائمة وفي فراغ الحافة فقط.
        // بقية الشاشات بلا حشوة: خلفيتها ممتدة للحافة أصلاً.
        bottomStripView = null;
        if (BackgroundLogic.paintsBottomStrip(getClass().getSimpleName())) {
            bottomStripView = makeBottomStrip(surface);
            wrapper.addView(
                    bottomStripView,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            Math.max(0, lastSystemNavStripPx),
                            Gravity.BOTTOM));
        }
        if (pinnedNav != null) {
            pinBottomNav(wrapper, view, pinnedNav);
        } else if (bottomStripView != null) {
            // إعداد أولي: لا قائمة مثبّتة تستقبل الحواف هنا،
            // فالإطار نفسه يحدّث ارتفاع الحشوة دون استهلاك.
            final View strip = bottomStripView;
            wrapper.setOnApplyWindowInsetsListener(
                    new View.OnApplyWindowInsetsListener() {
                        @Override
                        public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                            unifiedInsetsFor(insets);
                            updateBottomStripHeight(strip);
                            return insets;
                        }
                    });
            wrapper.requestApplyInsets();
        }
        super.setContentView(wrapper);
        // استعادة تمرير النسخة السابقة قبل أول رسم (0.6.14)؛
        // حارس تمرير الشاشة الخاص إن وُجد يستعيد بعده بمرساته.
        scheduleScrollRestore(wrapper);
        // دخول من قسم رئيسي آخر بنمط الانتقال المختار مع
        // انزلاق المؤشر، والشريط نفسه ثابت لا يتحرك ولا
        // يتلاشى؛ وإلا دخول شاشة فرعية/رجوع بنفس النمط.
        if (!scheduleNavEnterTransition(wrapper, section)) {
            scheduleScreenEnterTransition(false);
        }
    }

    /**
     * حشوة صامتة بلون سطح الشريط السفلي لمنطقة شريط تنقل النظام: لا لمس ولا إمكانية وصول ولا محتوى،
     * لون فقط حتى تبدو المنطقة امتداداً للشريط (0.6.21).
     */
    private View makeBottomStrip(int color) {
        View strip = new View(this);
        strip.setBackgroundColor(color);
        strip.setClickable(false);
        strip.setFocusable(false);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return strip;
    }

    /** ضبط ارتفاع حشوة منطقة النظام من آخر حواف محسوبة. */
    private void updateBottomStripHeight(View strip) {
        if (strip == null) return;
        ViewGroup.LayoutParams lp = strip.getLayoutParams();
        if (lp != null && lp.height != lastSystemNavStripPx) {
            lp.height = Math.max(0, lastSystemNavStripPx);
            strip.setLayoutParams(lp);
        }
    }

    /** إيجاد شريط التنقل الموسوم داخل شجرة محتوى الشاشة. */
    private View findBottomNav(View view) {
        if (view == null) return null;
        if (SwipeNavLogic.BOTTOM_NAV_TAG.equals(view.getTag())) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findBottomNav(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * تثبيت الشريط أسفل إطار الشاشة: حشوة الإطار السفلية تتبع ارتفاعه الظاهر (تنهار عند إخفائه
     * للوحة المفاتيح في مهامي/المساعد فلا فراغ)، وهامشه السفلي يتبع الحافة الموحّدة (أزرار
     * نظام/لوحة مفاتيح/هامش إضافي) كما كان موضعه داخل عمود المحتوى قبل الاستخراج حرفياً.
     */
    private void pinBottomNav(final FrameLayout wrapper, final View content, final View nav) {
        final FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM);
        wrapper.addView(nav, lp);
        // حجز مكان الشريط بهامش سفلي للمحتوى وحده لا بحشوة
        // الإطار، فتبقى الخلفية ممتدة خلف الشريط وحواف
        // النظام كما قبل، وينهار الحجز عند إخفاء الشريط
        // للوحة المفاتيح فلا فراغ فوقها.
        // مستمعا تخطيط: الشريط نفسه عند تغيّر ارتفاعه،
        // والإطار عند إخفائه/إظهاره للوحة المفاتيح (GONE قد
        // لا يطلق مستمع تخطيط الشريط نفسه فيبقى حجز وهمي).
        View.OnLayoutChangeListener reserveListener =
                new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            View v,
                            int left,
                            int top,
                            int right,
                            int bottom,
                            int oldLeft,
                            int oldTop,
                            int oldRight,
                            int oldBottom) {
                        int reserve = nav.getVisibility() == View.VISIBLE ? nav.getHeight() : 0;
                        ViewGroup.LayoutParams contentLp = content.getLayoutParams();
                        if (contentLp instanceof ViewGroup.MarginLayoutParams) {
                            ViewGroup.MarginLayoutParams marginLp =
                                    (ViewGroup.MarginLayoutParams) contentLp;
                            if (marginLp.bottomMargin != reserve) {
                                marginLp.bottomMargin = reserve;
                                content.setLayoutParams(marginLp);
                            }
                        }
                    }
                };
        nav.addOnLayoutChangeListener(reserveListener);
        wrapper.addOnLayoutChangeListener(reserveListener);
        wrapper.setOnApplyWindowInsetsListener(
                new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                        int bottom = unifiedInsetsFor(insets).bottom;
                        if (lp.bottomMargin != bottom) {
                            lp.bottomMargin = bottom;
                            nav.setLayoutParams(lp);
                        }
                        // حشوة لون السطح تحت القائمة تتبع منطقة
                        // شريط النظام وحدها (لا لوحة المفاتيح):
                        // عند فتح اللوحة تغطي هي المنطقة، وعند
                        // إغلاقها تعود الحشوة امتداداً للقائمة.
                        if (bottomStripView != null) {
                            updateBottomStripHeight(bottomStripView);
                        }
                        // لا استهلاك: جذر المحتوى يستقبل حوافه
                        // كاملة كما قبل الاستخراج.
                        return insets;
                    }
                });
        wrapper.requestApplyInsets();
    }

    /** تقليل حركة النظام (مقياس رسوم/انتقال صفر). */
    protected boolean reducedMotion() {
        try {
            float animator =
                    Settings.Global.getFloat(
                            getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            float transition =
                    Settings.Global.getFloat(
                            getContentResolver(), Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
            return SwipeNavLogic.reducedMotion(animator, transition);
        } catch (Exception ignored) {
            return false;
        }
    }

    // ---------- محرك انتقالات الشاشات الموحّد (0.6.20) ----------
    // نمط وسرعة من الإعدادات (محليان) يطبَّقان على محتوى
    // الشاشة وحده بتحويلات رسم فقط (إزاحة/شفافية/مقياس/
    // دوران ثلاثي الأبعاد): لا تخطيط ولا تمرير ولا حواف
    // تتغير أثناء الحركة، وشريط التنقل المثبّت خارج المحتوى
    // فلا يتحرك أبداً ومؤشره وحده ينزلق. تقليل حركة النظام
    // أو نمط «بلا حركة» يعني ظهوراً فورياً في كل المسارات.

    /** النمط الفعلي بعد تقليل حركة النظام. */
    protected int effectiveTransitionStyle() {
        return TransitionLogic.effectiveStyle(UiPrefs.transitionStyle(this), reducedMotion());
    }

    /** مدة دخول محتوى بالنمط والسرعة الحاليين. */
    protected long transitionDurationMs() {
        return TransitionLogic.durationMs(
                UiPrefs.transitionStyle(this), UiPrefs.transitionSpeed(this), reducedMotion());
    }

    /**
     * تطبيق تحويل لحظي على محتوى: محور الدوران عند الحافة المطلوبة من عرضه الحالي، ومنظور كاميرا
     * ثابت يجعل قلب المكعب حقيقي العمق لا سحقاً مسطحاً.
     */
    protected void applyTransitionTransform(View view, TransitionLogic.Transform transform) {
        if (view == null || transform == null) return;
        float density = getResources().getDisplayMetrics().density;
        if (view.getWidth() > 0) {
            view.setPivotX(transform.pivotXFraction * view.getWidth());
        }
        if (view.getHeight() > 0) {
            view.setPivotY(view.getHeight() / 2f);
        }
        view.setCameraDistance(density * 4500f);
        view.setTranslationX(transform.translationXDp * density);
        view.setTranslationY(transform.translationYDp * density);
        view.setAlpha(transform.alpha);
        view.setScaleX(transform.scale);
        view.setScaleY(transform.scale);
        view.setRotationY(transform.rotationYDeg);
    }

    /** تصفير كل تحويلات محتوى فوراً (إلغاء/استقرار). */
    protected void resetTransitionTransform(View view) {
        if (view == null) return;
        view.animate().cancel();
        applyTransitionTransform(view, TransitionLogic.IDENTITY);
    }

    /** تحريك محتوى من تحويله الحالي إلى الاستقرار الكامل. */
    private void animateTransitionToIdentity(View view, long durationMs) {
        if (view == null) return;
        if (durationMs <= 0) {
            resetTransitionTransform(view);
            return;
        }
        view.animate()
                .translationX(0)
                .translationY(0)
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .rotationY(0)
                .setDuration(durationMs)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    /**
     * معاينة فورية في الإعدادات: نفس مواصفة دخول الشاشات والمدة نفسها على بطاقة المعاينة، فما يراه
     * المستخدم عند الاختيار هو ما سيحدث عند التنقل. «بلا حركة»/ تقليل الحركة: استقرار فوري بلا أي
     * حركة.
     */
    protected void playTransitionPreview(final View preview) {
        if (preview == null) return;
        int style = effectiveTransitionStyle();
        long duration = transitionDurationMs();
        preview.animate().cancel();
        if (!TransitionLogic.animates(style) || duration <= 0) {
            resetTransitionTransform(preview);
            return;
        }
        int sign = TransitionLogic.enterSign(rtl(), true);
        applyTransitionTransform(preview, TransitionLogic.enterFrom(style, sign));
        // محور المكعب يحتاج العرض النهائي: يُصحَّح قبل الرسم
        // ثم تبدأ الحركة، فلا قفزة محور في أول إطار.
        preview.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                preview.getViewTreeObserver().removeOnPreDrawListener(this);
                                applyTransitionTransform(
                                        preview,
                                        TransitionLogic.enterFrom(
                                                effectiveTransitionStyle(),
                                                TransitionLogic.enterSign(rtl(), true)));
                                animateTransitionToIdentity(preview, transitionDurationMs());
                                return true;
                            }
                        });
    }

    /**
     * حركة دخول قسم رئيسي وصلنا إليه بنقر تبويب أو سحب: المحتوى وحده ينتقل بنمط الإعدادات من جهة
     * القسم الجديد، ومؤشر الشريط الثابت ينزلق من قسم المصدر بنفس السرعة. يعيد true إن استهلك
     * انتقالاً معلّقاً أو أعاد تطبيق دخول محفوظ على جذر جديد. «بلا حركة»/تقليل الحركة أو وصول بلا
     * انتقال معلّق (رجوع/رابط/إعادة بناء) يعني ظهوراً فورياً.
     *
     * <p>إصلاح 0.6.22 الجذري: الاستهلاك يحوّل الطلب لبوابة محفوظة (navEnterGate) لا يمحوه. إن
     * استُبدل جذر المحتوى قبل أول رسم أو أثناء الحركة — إنشاء تركيز جديد كان يبني مرتين قبل الرسم
     * فيضيع الطلب على الغلاف الأول غير المرفق، وعودته تعيد البناء في onResume، وتغيّر مرحلته يعيد
     * البناء أثناء الحركة — تعيد setContentView استدعاء هذه الدالة فتُطبَّق الحركة على الجذر المرئي
     * فعلاً بالمتبقي من مدتها وتحويلها عند تقدمها، والمؤشر يكمل من موضعه.
     */
    private boolean scheduleNavEnterTransition(final View wrapper, String section) {
        if (section == null || contentRootView == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        boolean valid =
                SwipeNavLogic.pendingTransitionValid(
                        pendingNavTarget, section, pendingNavAtMs, now);
        if (valid) {
            final int fromIndex = pendingNavFromIndex;
            final int toIndex = SwipeNavLogic.indexOf(section);
            // يُستهلك الطلب المعلّق مرة واحدة لكنه يعيش في
            // البوابة حتى يُرسم الجذر المرئي وتكتمل الحركة.
            boolean viaSwipe = pendingNavViaSwipe;
            pendingNavTarget = null;
            pendingNavFromIndex = -1;
            pendingNavViaSwipe = false;
            final int style = effectiveTransitionStyle();
            screenEnterGate.cancel();
            screenEnterScheduled = false;
            if (!TransitionLogic.animates(style)
                    || fromIndex < 0
                    || toIndex < 0
                    || fromIndex == toIndex) {
                navEnterGate.cancel();
                navEnterPending = false;
                resetTransitionTransform(contentRootView);
                setNavFraction(toIndex);
                return true;
            }
            navEnterFromIndex = fromIndex;
            navEnterIndicatorFromIndex = viaSwipe ? toIndex : fromIndex;
            navEnterToIndex = toIndex;
            navEnterStyle = style;
            navEnterSign = SwipeNavLogic.contentEnterSign(fromIndex, toIndex, rtl());
            if (!navEnterGate.begin(now, transitionDurationMs())) {
                navEnterPending = false;
                resetTransitionTransform(contentRootView);
                setNavFraction(toIndex);
                return true;
            }
        } else if (!navEnterGate.shouldApplyOnRebuild(now)
                || navEnterToIndex != SwipeNavLogic.indexOf(section)) {
            // لا طلب جديد ولا بوابة حية لهذا القسم: ظهور
            // فوري، وبوابة منتهية/قديمة أُغلقت في الفحص.
            if (!navEnterGate.isActive()) navEnterPending = false;
            return false;
        }
        // تطبيق فوري على الجذر الحالي (قبل الرسم فلا وميض
        // موضع نهائي) بتحويل تقدم البوابة: بدايته قبل
        // الرسم، وموضعه المستوفى إن أُعيد البناء أثناءه.
        final View content = contentRootView;
        final int generation = contentGeneration;
        final int fromIndex = navEnterIndicatorFromIndex;
        final int toIndex = navEnterToIndex;
        final int style = navEnterStyle;
        final int sign = navEnterSign;
        content.animate().cancel();
        applyTransitionTransform(
                content, TransitionLogic.enterTransformAt(style, sign, navEnterGate.progress(now)));
        navEnterGate.markApplied(generation);
        if (!navEnterGate.isStarted()) setNavFraction(fromIndex);
        navEnterPending = true;
        final View anchor = wrapper != null ? wrapper : getWindow().getDecorView();
        anchor.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                anchor.getViewTreeObserver().removeOnPreDrawListener(this);
                                // جذر أحدث حلّ محل هذا قبل الرسم:
                                // جدولة جيله الجديد هي المسؤولة، وهذه
                                // لا تسرق الحركة ولا تطبقها على مهجور.
                                if (generation != contentGeneration || !navEnterGate.isActive()) {
                                    return true;
                                }
                                navEnterPending = false;
                                View current = contentRootView != null ? contentRootView : content;
                                if (isFinishing() || isDestroyed()) {
                                    navEnterGate.cancel();
                                    resetTransitionTransform(current);
                                    setNavFraction(toIndex);
                                    return true;
                                }
                                long drawNow = System.currentTimeMillis();
                                boolean wasStarted = navEnterGate.isStarted();
                                long remaining = navEnterGate.startAtDraw(generation, drawNow);
                                if (remaining <= 0) {
                                    navEnterGate.cancel();
                                    resetTransitionTransform(current);
                                    setNavFraction(toIndex);
                                    return true;
                                }
                                if (!wasStarted) {
                                    setNavFraction(fromIndex);
                                    applyTransitionTransform(
                                            current, TransitionLogic.enterFrom(style, sign));
                                }
                                animateTransitionToIdentity(current, remaining);
                                animateNavFraction(toIndex, remaining);
                                scheduleEnterGateClear(
                                        navEnterGate, navEnterGate.startedAtMs(), remaining);
                                return true;
                            }
                        });
        return true;
    }

    /**
     * إغلاق بوابة دخول بعد اكتمال مدتها حتى لا تحرّك إعادة بناء لاحقة لا علاقة لها بالانتقال. الرمز
     * طابع بدء الرسم: بوابة أحدث بنفس النسخة لا تُغلق بمؤقّت بوابة سابقة.
     */
    private void scheduleEnterGateClear(
            final TransitionLogic.EnterGate gate, final long startedAtMs, long remainingMs) {
        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        if (decor == null) return;
        decor.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        if (gate.isActive() && gate.startedAtMs() == startedAtMs) {
                            gate.finishIfElapsed(System.currentTimeMillis());
                            if (!gate.isActive()) {
                                navEnterPending = false;
                                screenEnterScheduled = false;
                            }
                        }
                    }
                },
                remainingMs + 60L);
    }

    /**
     * جدولة دخول شاشة فرعية أو رجوع منها بنمط الإعدادات، ببوابة محفوظة كالأقسام (0.6.22): إعادة
     * بناء متزامنة في onResume للشاشة المكشوفة (تركيز/تنظيم/إعدادات) أو أثناء الحركة تستبدل جذر
     * المحتوى فيُحرَّك الجذر الجديد المرئي بالمتبقي، لا القديم المهجور، وموضع التمرير المستعاد لا
     * يتأثر لأن التحويل رسم فقط.
     */
    private void scheduleScreenEnterTransition(boolean fromResume) {
        long now = System.currentTimeMillis();
        boolean consumedNew = false;
        if (pendingScreenActive) {
            String arriving = getClass().getSimpleName();
            // طلب رجوع مفتوح الوجهة يكشف نسخة قائمة فقط،
            // فلا يحرّك شاشة فُتحت طازجة من ودجت/مشغّل.
            boolean openReturn = pendingScreenTarget == null;
            if ((!openReturn || (fromResume && resumedBefore))
                    && TransitionLogic.pendingValid(
                            pendingScreenTarget, arriving,
                            pendingScreenAtMs, now)) {
                if (!TransitionLogic.animates(effectiveTransitionStyle())) {
                    pendingScreenActive = false;
                    pendingScreenTarget = null;
                    screenEnterGate.cancel();
                    screenEnterScheduled = false;
                    return;
                }
                screenEnterStyle = effectiveTransitionStyle();
                screenEnterSignValue = pendingScreenSign;
                pendingScreenActive = false;
                pendingScreenTarget = null;
                consumedNew = screenEnterGate.begin(now, transitionDurationMs());
                if (!consumedNew) {
                    screenEnterScheduled = false;
                    return;
                }
            }
        }
        if (!consumedNew && !screenEnterGate.shouldApplyOnRebuild(now)) {
            if (!screenEnterGate.isActive()) {
                screenEnterScheduled = false;
            }
            return;
        }
        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        View content = swipeContentView();
        if (decor == null || content == null) return;
        final int generation = contentGeneration;
        final int style = screenEnterStyle;
        final int sign = screenEnterSignValue;
        content.animate().cancel();
        applyTransitionTransform(
                content,
                TransitionLogic.enterTransformAt(style, sign, screenEnterGate.progress(now)));
        screenEnterGate.markApplied(generation);
        screenEnterScheduled = true;
        decor.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                                if (generation != contentGeneration
                                        || !screenEnterGate.isActive()) {
                                    return true;
                                }
                                screenEnterScheduled = false;
                                if (isFinishing() || isDestroyed()) {
                                    screenEnterGate.cancel();
                                    return true;
                                }
                                View current = swipeContentView();
                                if (current == null) {
                                    screenEnterGate.cancel();
                                    return true;
                                }
                                long drawNow = System.currentTimeMillis();
                                boolean wasStarted = screenEnterGate.isStarted();
                                long remaining = screenEnterGate.startAtDraw(generation, drawNow);
                                if (remaining <= 0) {
                                    screenEnterGate.cancel();
                                    resetTransitionTransform(current);
                                    return true;
                                }
                                if (!wasStarted) {
                                    applyTransitionTransform(
                                            current, TransitionLogic.enterFrom(style, sign));
                                }
                                animateTransitionToIdentity(current, remaining);
                                scheduleEnterGateClear(
                                        screenEnterGate, screenEnterGate.startedAtMs(), remaining);
                                return true;
                            }
                        });
    }

    /**
     * تسجيل فتح شاشة داخلية لحركة دخولها، وإعادة هل هو داخلي يستحق كتم انتقال نافذة النظام (حركتنا
     * على المحتوى وحده حتى لا يتحرك شريط/خلفية مع النافذة). روابط خارجية/منتقيات/إعدادات نظام: لا
     * تسجيل ولا كتم، فتبقى حركة النظام كما هي. القفل/الحظر مستثنيان فيظهران فوراً كاملين مهما كان
     * النمط.
     */
    private boolean recordScreenOpen(Intent intent) {
        if (intent == null
                || intent.getComponent() == null
                || !getPackageName().equals(intent.getComponent().getPackageName())) {
            return false;
        }
        String className = intent.getComponent().getClassName();
        int dot = className.lastIndexOf('.');
        String toClass = dot >= 0 ? className.substring(dot + 1) : className;
        String fromClass = getClass().getSimpleName();
        String fromSection = SwipeNavLogic.sectionForActivity(fromClass);
        String toSection = SwipeNavLogic.sectionForActivity(toClass);
        if (fromSection != null && toSection != null && !fromSection.equals(toSection)) {
            // قسم لقسم: مسار المؤشر المنزلق. طلب navigateToSection
            // القائم (سحب أكمل مؤشره) لا يُستبدل، وفتح مباشر
            // بلا طلب يُسجَّل من قسم المصدر فينزلق المؤشر أيضاً.
            if (!SwipeNavLogic.pendingTransitionValid(
                    pendingNavTarget, toSection, pendingNavAtMs, System.currentTimeMillis())) {
                pendingNavFromIndex = SwipeNavLogic.indexOf(fromSection);
                pendingNavTarget = toSection;
                pendingNavViaSwipe = false;
                pendingNavAtMs = System.currentTimeMillis();
            }
            return true;
        }
        if (!TransitionLogic.shouldAnimateOpen(fromClass, toClass)) {
            return false;
        }
        pendingScreenActive = true;
        pendingScreenTarget = toClass;
        pendingScreenSign = TransitionLogic.enterSign(rtl(), true);
        pendingScreenAtMs = System.currentTimeMillis();
        return true;
    }

    @Override
    public void startActivity(Intent intent) {
        // قفل على مهامي: روابط/مشاركة/منتقيات ملفات من داخل
        // التطبيق لا تخرج بالمستخدم أثناء مرحلة مقفلة.
        if (LockOnApp.blockExternalLaunch(this, intent)) return;
        boolean internal = recordScreenOpen(intent);
        super.startActivity(intent);
        if (internal) overridePendingTransition(0, 0);
    }

    @Override
    public void startActivity(Intent intent, Bundle options) {
        // قفل على مهامي: روابط/مشاركة/منتقيات ملفات من داخل
        // التطبيق لا تخرج بالمستخدم أثناء مرحلة مقفلة.
        if (LockOnApp.blockExternalLaunch(this, intent)) return;
        boolean internal = recordScreenOpen(intent);
        super.startActivity(intent, options);
        if (internal) overridePendingTransition(0, 0);
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode) {
        // قفل على مهامي: روابط/مشاركة/منتقيات ملفات من داخل
        // التطبيق لا تخرج بالمستخدم أثناء مرحلة مقفلة.
        if (LockOnApp.blockExternalLaunch(this, intent)) return;
        boolean internal = recordScreenOpen(intent);
        super.startActivityForResult(intent, requestCode);
        if (internal) overridePendingTransition(0, 0);
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        // قفل على مهامي: روابط/مشاركة/منتقيات ملفات من داخل
        // التطبيق لا تخرج بالمستخدم أثناء مرحلة مقفلة.
        if (LockOnApp.blockExternalLaunch(this, intent)) return;
        boolean internal = recordScreenOpen(intent);
        super.startActivityForResult(intent, requestCode, options);
        if (internal) overridePendingTransition(0, 0);
    }

    /**
     * إغلاق شاشة فرعية (زر رجوع/رجوع نظام/إنهاء برمجي): الشاشة المكشوفة تدخل عكسياً بنفس النمط.
     * إغلاق قسم رئيسي خروج من التطبيق، والقفل/الحظر/الإعداد الأولي مسارات خاصة، فكلها بلا تسجيل
     * وبحركة نظامها الأصلية. لا تأخير للإغلاق نفسه أبداً: الحركة على المكشوفة لا على المغادِرة، فلا
     * يتعطل قفل صارم ولا رجوع سريع.
     */
    @Override
    public void finish() {
        if (!languageRecreatePending
                && TransitionLogic.shouldAnimateReturn(getClass().getSimpleName())) {
            pendingScreenActive = true;
            pendingScreenTarget = null;
            pendingScreenSign = TransitionLogic.enterSign(rtl(), false);
            pendingScreenAtMs = System.currentTimeMillis();
            super.finish();
            overridePendingTransition(0, 0);
            return;
        }
        super.finish();
    }

    /**
     * زر رجوع موحّد واضح للشاشات الفرعية (0.6.17): لا شريط تنقل فيها، فالرجوع بسهم يتبع اتجاه اللغة
     * (نص مترجم قائم «→ رجوع» ينعكس في LTR ويبقى في الأردية RTL) وهدف لمس 48dp من smallButton ووصف
     * صوتي «رجوع».
     */
    protected Button backButton() {
        Button back = smallButton("→ رجوع", teal);
        back.setGravity(Gravity.START);
        back.setContentDescription(t("رجوع"));
        back.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        finish();
                    }
                });
        return back;
    }

    /** اختيار طريقة عرض من قائمة مترجمة (يُحفظ محلياً بالمستدعي). */
    public interface ViewModeChoice {
        void onChosen(int index);
    }

    protected void showViewModeDialog(
            String titleAr, String[] labelsAr, int current, final ViewModeChoice choice) {
        String[] labels = new String[labelsAr.length];
        for (int i = 0; i < labelsAr.length; i++) labels[i] = t(labelsAr[i]);
        // عبر showSafeDialog حتى يمر بطبقة أمان النص (عزل
        // الوحدات/منع انقسام الكلمة في العنوان والخيارات والأزرار).
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t(titleAr))
                        .setSingleChoiceItems(
                                labels,
                                Math.max(0, Math.min(labels.length - 1, current)),
                                new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(
                                            android.content.DialogInterface d, int which) {
                                        d.dismiss();
                                        choice.onChosen(which);
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    protected int accent() {
        return UiPrefs.accentColor(UiPrefs.accent(this, dark), dark);
    }

    /**
     * ثيم حوار عائم حقيقي. كان dialogTheme يعيد ثيم النشاط (NoActionBar غير عائم) فأصبح كل
     * AlertDialog نافذة كاملة الشاشة بلا حواف: العنوان تحت شريط الحالة وأزرار إلغاء/حفظ تحت أزرار
     * نظام سامسونج. الثيم العائم يجعل النظام يضع الحوار داخل المنطقة الآمنة دائماً.
     */
    /**
     * ثيم حوار بنمط وسرعة انتقالات الإعدادات (0.6.20): حركة نافذة من الثيم تصل كل حوار يستخدمه،
     * مباشراً كان أو عبر showSafeDialog، دخولاً وخروجاً. المكعب هنا تلاشي نافذة لأن حركة نافذة
     * Android لا تدعم الدوران ثلاثي الأبعاد، ويُضاف قلبه الحقيقي على محتوى الحوار في المسار المركزي
     * أدناه. «بلا حركة»/ تقليل حركة النظام: ثيم فوري بلا أي حركة نافذة.
     */
    protected int dialogTheme() {
        int style = effectiveTransitionStyle();
        if (!TransitionLogic.animates(style)) {
            return dark ? R.style.AppDialogThemeDarkNone : R.style.AppDialogThemeLightNone;
        }
        int speed = UiPrefs.transitionSpeed(this);
        int[][] darkThemes = {
            {
                R.style.AppDialogThemeDarkSlideFast,
                R.style.AppDialogThemeDarkSlideMedium,
                R.style.AppDialogThemeDarkSlideSlow
            },
            {
                R.style.AppDialogThemeDarkFadeFast,
                R.style.AppDialogThemeDarkFadeMedium,
                R.style.AppDialogThemeDarkFadeSlow
            },
            {
                R.style.AppDialogThemeDarkScaleFast,
                R.style.AppDialogThemeDarkScaleMedium,
                R.style.AppDialogThemeDarkScaleSlow
            },
            {
                R.style.AppDialogThemeDarkSlideFadeFast,
                R.style.AppDialogThemeDarkSlideFadeMedium,
                R.style.AppDialogThemeDarkSlideFadeSlow
            },
            {
                R.style.AppDialogThemeDarkNone,
                R.style.AppDialogThemeDarkNone,
                R.style.AppDialogThemeDarkNone
            },
            {
                R.style.AppDialogThemeDarkCubeFast,
                R.style.AppDialogThemeDarkCubeMedium,
                R.style.AppDialogThemeDarkCubeSlow
            },
        };
        int[][] lightThemes = {
            {
                R.style.AppDialogThemeLightSlideFast,
                R.style.AppDialogThemeLightSlideMedium,
                R.style.AppDialogThemeLightSlideSlow
            },
            {
                R.style.AppDialogThemeLightFadeFast,
                R.style.AppDialogThemeLightFadeMedium,
                R.style.AppDialogThemeLightFadeSlow
            },
            {
                R.style.AppDialogThemeLightScaleFast,
                R.style.AppDialogThemeLightScaleMedium,
                R.style.AppDialogThemeLightScaleSlow
            },
            {
                R.style.AppDialogThemeLightSlideFadeFast,
                R.style.AppDialogThemeLightSlideFadeMedium,
                R.style.AppDialogThemeLightSlideFadeSlow
            },
            {
                R.style.AppDialogThemeLightNone,
                R.style.AppDialogThemeLightNone,
                R.style.AppDialogThemeLightNone
            },
            {
                R.style.AppDialogThemeLightCubeFast,
                R.style.AppDialogThemeLightCubeMedium,
                R.style.AppDialogThemeLightCubeSlow
            },
        };
        return (dark ? darkThemes : lightThemes)[style][speed];
    }

    /**
     * قلب مكعب حقيقي لمحتوى حوار عبر المسار المركزي: rotationY بمنظور حول المنتصف قبل أول رسم، فوق
     * تلاشي نافذته من الثيم. بقية الأنماط تكفيها حركة النافذة فلا تحويل محتوى مضاعف. خروج الحوار
     * بحركة نافذته فقط لأن إغلاقه لا يمر من هنا.
     */
    private void animateDialogCubeEnter(AlertDialog dialog) {
        if (dialog == null || effectiveTransitionStyle() != TransitionLogic.STYLE_CUBE) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) return;
        final View decor = window.getDecorView();
        decor.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                                applyTransitionTransform(
                                        decor,
                                        TransitionLogic.dialogEnterFrom(
                                                TransitionLogic.STYLE_CUBE, rtl()));
                                animateTransitionToIdentity(
                                        decor,
                                        TransitionLogic.dialogDurationMs(
                                                UiPrefs.transitionStyle(BaseActivity.this),
                                                UiPrefs.transitionSpeed(BaseActivity.this),
                                                reducedMotion()));
                                return true;
                            }
                        });
    }

    /**
     * عرض حوار عائم آمن الحواف: عرض لا يتجاوز الشاشة بهوامش، وadjustResize حتى يبقى الحقل والأزرار
     * فوق لوحة المفاتيح. يُستخدم للحوارات ذات الحقول/المحتوى الطويل؛ الحوارات النصية البسيطة يكفيها
     * ثيم الحوار العائم نفسه.
     */
    protected AlertDialog showSafeDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.show();
        prepareFloatingDialog(dialog);
        animateDialogCubeEnter(dialog);
        return dialog;
    }

    /**
     * عرض حوار مبني مسبقاً (صفوفه تحتاج مرجعه قبل الإنشاء، كمنتقي اللغة) بنفس تهيئة showSafeDialog
     * تماماً: عرض آمن، لوحة مفاتيح مخفية حتى يلمس المستخدم حقلاً، adjustResize، سطح الثيم، أمان نص،
     * وحركة مكعب. كان منتقي اللغة (0.6.23) يعرض بـ dialog.show() الخام وحده فيأخذ حقل البحث التركيز
     * واللوحة فوق الصفوف.
     */
    protected AlertDialog showPreparedDialog(AlertDialog dialog) {
        if (dialog == null) return null;
        dialog.show();
        prepareFloatingDialog(dialog);
        animateDialogCubeEnter(dialog);
        return dialog;
    }

    protected void prepareFloatingDialog(AlertDialog dialog) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        int width =
                Math.min(dp(560), (int) (getResources().getDisplayMetrics().widthPixels * 0.94f));
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        // سطح الحوار من لوحة الثيم الحالي بزوايا البطاقة نفسها،
        // بدل لون ثيم XML الثابت الذي لا يتبع الثيم المختار.
        window.setBackgroundDrawable(roundedBorder(surface, border, DisplayLogic.RADIUS_CARD));
        applyTextSafety(window.getDecorView());
    }

    /**
     * أمان نص الحوارات/القوائم السفلية: يمشي شجرة العرض فيعزل وحدات dp/% عن انقلاب الاتجاه، ويمنع
     * كسر الكلمات الطويلة نصفين (توازن أسطر بلا وصلات)، ويصغّر أزرار الحوار تلقائياً عند ضيق العرض
     * بدل قصّها. النصوص المزخرفة (Spanned كماركداون المحادثة) لا تُلمس حتى لا تضيع زخارفها، وحقول
     * الإدخال لا تُعدَّل أبداً.
     */
    protected void applyTextSafety(View view) {
        if (view == null) return;
        if (view instanceof TextView && !(view instanceof EditText)) {
            TextView tv = (TextView) view;
            tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
            tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            CharSequence current = tv.getText();
            if (current instanceof String) {
                String safe = DisplayLogic.protectUnits((String) current);
                if (!safe.equals(current)) tv.setText(safe);
            }
            if (view instanceof Button) {
                float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
                if (scaledDensity > 0) {
                    applyLabelAutoSize(tv, tv.getTextSize() / scaledDensity);
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyTextSafety(group.getChildAt(i));
            }
        }
    }

    /**
     * حوار شبه كامل الشاشة (تعديل مهمة): النافذة كاملة لكن جذر المحتوى يمر بطبقة الحواف الموحّدة
     * نفسها، فيبقى العنوان تحت شريط الحالة والأزرار فوق أزرار النظام ولوحة المفاتيح، والمحتوى
     * الأوسط وحده يتمرّر.
     */
    protected AlertDialog showFullScreenDialog(AlertDialog.Builder builder, View contentRoot) {
        AlertDialog dialog = builder.create();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(attrs);
            }
            // منطقة شريط تنقل النظام تحت صف أزرار الحوار
            // (0.6.21): نفس قاعدة الشاشات — لون سطح صف
            // الأزرار يمتد عبرها حشوةً مرسومة ولون نافذة
            // احتياطياً، بلا تعتيم تباين نظامي، وأيقونات
            // نظام بتباين اللون نفسه. الحوارات العائمة لا
            // تصل لمنطقة النظام أصلاً فلا تحتاج شيئاً.
            window.setNavigationBarColor(surface);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                window.setNavigationBarContrastEnforced(false);
            }
            View decor = window.getDecorView();
            int dialogFlags = decor.getSystemUiVisibility();
            if (BackgroundLogic.darkSystemIconsFor(surface)) {
                dialogFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                dialogFlags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(dialogFlags);
            if (decor instanceof FrameLayout) {
                final View strip = makeBottomStrip(surface);
                ((FrameLayout) decor)
                        .addView(
                                strip,
                                new FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        Math.max(0, lastSystemNavStripPx),
                                        Gravity.BOTTOM));
                strip.setOnApplyWindowInsetsListener(
                        new View.OnApplyWindowInsetsListener() {
                            @Override
                            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                                unifiedInsetsFor(insets);
                                updateBottomStripHeight(strip);
                                return insets;
                            }
                        });
                strip.requestApplyInsets();
            }
        }
        if (contentRoot != null) applyInsets(contentRoot, false);
        if (window != null) applyTextSafety(window.getDecorView());
        animateDialogCubeEnter(dialog);
        return dialog;
    }

    /**
     * صف أفقي مرن موحّد (رقائق/اقتراحات/أيقونات): تمرير أفقي بهوامش طرفية لا تُقصّ
     * (clipToPadding=false) ويبدأ من جهة البداية في RTL وLTR معاً بدل منتصف الصف.
     */
    protected HorizontalScrollView horizontalScrollRow(View row, int padDp) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(padDp), dp(2), dp(padDp), dp(2));
        if (row.getParent() instanceof ViewGroup) {
            ((ViewGroup) row.getParent()).removeView(row);
        }
        scroll.addView(row);
        scrollToRowStart(scroll);
        return scroll;
    }

    /**
     * تمرير صف أفقي لبدايته فوراً قبل الرسم (6.12): fullScroll المتحرك كان يجعل الرقائق تنزلق من
     * موضعها عند كل إعادة بناء فيبدو العرض مهتزاً؛ scrollTo فوري في أول تخطيط بلا حركة.
     */
    protected void scrollToRowStart(final HorizontalScrollView scroll) {
        if (scroll == null) return;
        scroll.getViewTreeObserver()
                .addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                                View child =
                                        scroll.getChildCount() > 0 ? scroll.getChildAt(0) : null;
                                int max =
                                        child == null
                                                ? 0
                                                : Math.max(
                                                        0,
                                                        child.getWidth()
                                                                - scroll.getWidth()
                                                                + scroll.getPaddingLeft()
                                                                + scroll.getPaddingRight());
                                scroll.scrollTo(rtl() ? max : 0, 0);
                                return true;
                            }
                        });
    }

    /** عرض الشاشة الحالي بالـ dp (لقرارات تخطيط مرنة). */
    protected int screenWidthDp() {
        return Math.round(
                getResources().getDisplayMetrics().widthPixels
                        / getResources().getDisplayMetrics().density);
    }

    protected int screenHeightDp() {
        return Math.round(
                getResources().getDisplayMetrics().heightPixels
                        / getResources().getDisplayMetrics().density);
    }

    /** مضاعف الخط الفعّال: خط النظام × خط التطبيق. */
    protected float effectiveFontScale() {
        return getResources().getConfiguration().fontScale * UiPrefs.fontScale(this);
    }

    protected int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    protected GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(DisplayLogic.scaledCorner(radiusDp, display().cornerDp)));
        return d;
    }

    protected GradientDrawable roundedBorder(int fill, int stroke, int radiusDp) {
        return roundedBorder(fill, stroke, radiusDp, 1);
    }

    protected GradientDrawable roundedBorder(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable d = rounded(fill, radiusDp);
        d.setStroke(Math.max(1, dp(strokeDp)), stroke);
        return d;
    }

    /**
     * خلفية بطاقة موحّدة (6.7-beta): زاوية البطاقة وحدّها، والمحددة بسطح بديل وحدّ تمييز أسمك (2dp)
     * حتى تُقرأ حالتها من الشكل لا من اللون وحده.
     */
    protected GradientDrawable cardBackground(boolean selected) {
        return selected
                ? roundedBorder(surfaceAlt, teal, DisplayLogic.RADIUS_CARD, 2)
                : roundedBorder(surface, border, DisplayLogic.RADIUS_CARD);
    }

    /** ظل بطاقة متناسق: خفيف نهاراً، ولا ظل ليلاً (الحدّ يعرّفها). */
    protected void applyCardElevation(View card) {
        card.setElevation(dark ? 0 : dp(1));
    }

    /** فاصل أفقي رفيع بلون حدّ مخفف نحو الخلفية. */
    protected View divider() {
        View line = new View(this);
        line.setBackgroundColor(BackgroundLogic.mix(border, bg, 35));
        line.setLayoutParams(
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return line;
    }

    /**
     * شارة عدّاد/حالة صغيرة: صبغة من لونها فوق السطح وحدّ مشتق منه، بنفس زاوية الرقائق وحشوتها في
     * كل الشاشات.
     */
    protected TextView badge(String label, int color) {
        TextView badge = text(label, 11.5f, color, true);
        badge.setSingleLine(true);
        badge.setEllipsize(android.text.TextUtils.TruncateAt.END);
        badge.setGravity(Gravity.CENTER);
        int padV = dp(DisplayLogic.labelPadVDp(2, 11.5f, effectiveFontScale(), lang));
        badge.setPadding(dp(8), padV, dp(8), padV);
        applyLabelAutoSize(badge, 11.5f * UiPrefs.fontScale(this));
        badge.setBackground(
                roundedBorder(
                        BackgroundLogic.tintOn(color, surface),
                        BackgroundLogic.mix(color, border, 45),
                        DisplayLogic.RADIUS_PILL));
        return badge;
    }

    /** تلوين منزلق من اللوحة (كان يرث لون ثيم XML الثابت). */
    protected void styleSeekBar(SeekBar bar) {
        android.content.res.ColorStateList accent =
                android.content.res.ColorStateList.valueOf(teal);
        bar.setProgressTintList(accent);
        bar.setThumbTintList(accent);
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(surfaceAlt));
    }

    /** تلوين شريط تقدّم من اللوحة بلون مقصود ومسار سطح بديل. */
    protected void styleProgressBar(ProgressBar bar, int color) {
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(surfaceAlt));
        bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(color));
    }

    protected GradientDrawable headerGradient() {
        // «من» عند جهة البداية دائماً: يميناً في RTL ويساراً في LTR.
        return new GradientDrawable(
                rtl()
                        ? GradientDrawable.Orientation.RIGHT_LEFT
                        : GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {headerFrom, headerTo});
    }

    /**
     * قواعد نص موحّدة لكل الطبقة المشتركة: تباعد سطر تلقائي بحسب اللغة والدور وحجم الخط الفعّال
     * (DisplayLogic)، توازن أسطر بلا وصلات حتى لا تنقسم كلمة طويلة نصفين عند أول فرصة، وإلغاء حشوة
     * خط Noto Kufi الزائدة (صعوده 1.282em) مع تعويضها بحشوة عمودية محسوبة في التسميات المغلّفة بدل
     * تضخيم كل سطر.
     */
    protected void applyTextDefaults(TextView tv, int role) {
        if (tv == null) return;
        tv.setIncludeFontPadding(false);
        tv.setLineSpacing(0, DisplayLogic.lineSpacingMultiplier(lang, role, effectiveFontScale()));
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
    }

    /**
     * تصغير تلقائي لتسمية مقيّدة العرض (تبويب/رقاقة/شارة/زر حوار): كلمة مفردة طويلة فرنسية/تركية
     * تتسع كاملة بتصغير محدود بدل انقسامها نصفين أو قصّها. في العرض الحر (wrap/scroll) لا يغيّر
     * شيئاً. baseSp الحجم النهائي المطلوب بعد مضاعف خط التطبيق.
     */
    protected void applyLabelAutoSize(TextView tv, float baseSp) {
        if (tv == null || baseSp <= 0) return;
        // واجهة أندرويد تقبل حدوداً صحيحة بالـ sp فقط؛ السقف
        // يُقرَّب لأسفل حتى لا يكبر النص عن حجمه المصمم أبداً.
        int max = (int) Math.floor(baseSp);
        int min = (int) Math.floor(DisplayLogic.autoSizeMinSp(baseSp));
        if (min >= max || max <= 0) return;
        tv.setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, TypedValue.COMPLEX_UNIT_SP);
    }

    protected TextView text(String value, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        // عزل وحدات dp/% داخل النص المعروض أياً كان مصدره
        // (قالب مترجم أو عنوان مهمة) فلا تنقلب جهتها.
        tv.setText(DisplayLogic.protectUnits(I18n.t(this, value)));
        tv.setTextSize(sizeSp * UiPrefs.fontScale(this));
        tv.setTextColor(bold && color == ink ? titleInk : color);
        tv.setTypeface(
                sectionFont(
                        bold
                                ? UiPrefs.TEXT_SECTION_TITLE
                                : color == muted
                                        ? UiPrefs.TEXT_SECTION_META
                                        : UiPrefs.TEXT_SECTION_BODY,
                        bold));
        applyTextDefaults(tv, DisplayLogic.TEXT_BODY);
        tv.setLayoutDirection(layoutDir());
        tv.setTextDirection(textDir());
        return tv;
    }

    /** لون نص مقروء فوق لون مملوء (أبيض أو داكن حسب التباين). */
    protected int textOn(int filledColor) {
        return BackgroundLogic.contrastRatio(Color.WHITE, filledColor)
                        >= BackgroundLogic.contrastRatio(
                                BackgroundLogic.ON_ACCENT_DARK, filledColor)
                ? Color.WHITE
                : BackgroundLogic.ON_ACCENT_DARK;
    }

    /** زر أساسي مملوء. */
    protected Button primaryButton(String label) {
        Button b = new Button(this);
        b.setText(DisplayLogic.protectUnits(I18n.t(this, label)));
        b.setTextSize(15 * UiPrefs.fontScale(this));
        b.setTextColor(textOn(headerFrom));
        b.setTypeface(appFont(true));
        applyTextDefaults(b, DisplayLogic.TEXT_LABEL);
        // التفاف لسطرين بدل قصّ النص عند خط كبير/ترجمة طويلة،
        // وارتفاع أدنى لا ثابت فيتسع الزر لسطريه كاملين.
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setMinHeight(dp(48));
        b.setAllCaps(false);
        int padV = dp(DisplayLogic.labelPadVDp(8, 15f, effectiveFontScale(), lang));
        b.setPadding(dp(14), padV, dp(14), padV);
        GradientDrawable bgd = headerGradient();
        bgd.setCornerRadius(
                dp(DisplayLogic.scaledCorner(DisplayLogic.RADIUS_CONTROL, display().cornerDp)));
        b.setBackground(bgd);
        return b;
    }

    /** زر ثانوي بإطار. */
    protected Button secondaryButton(String label, int color) {
        Button b = new Button(this);
        b.setText(DisplayLogic.protectUnits(I18n.t(this, label)));
        b.setTextSize(15 * UiPrefs.fontScale(this));
        b.setTextColor(color);
        b.setTypeface(appFont(false));
        applyTextDefaults(b, DisplayLogic.TEXT_LABEL);
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setMinHeight(dp(48));
        int padV = dp(DisplayLogic.labelPadVDp(8, 15f, effectiveFontScale(), lang));
        b.setPadding(dp(12), padV, dp(12), padV);
        b.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        return b;
    }

    protected Button smallButton(String label, int color) {
        Button b = new Button(this);
        b.setText(DisplayLogic.protectUnits(I18n.t(this, label)));
        b.setTextSize(13 * UiPrefs.fontScale(this));
        b.setTextColor(color);
        // خط التطبيق نفسه كبقية الأزرار (كان يرث خط الثيم
        // فاختلف تباعده وارتفاعه عن جيرانه في الصف نفسه).
        b.setTypeface(appFont(false));
        applyTextDefaults(b, DisplayLogic.TEXT_LABEL);
        b.setAllCaps(false);
        b.setBackgroundColor(Color.TRANSPARENT);
        int padV = dp(DisplayLogic.labelPadVDp(6, 13f, effectiveFontScale(), lang));
        b.setPadding(dp(8), padV, dp(8), padV);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return b;
    }

    /**
     * طبقة الحواف الموحّدة لكل شاشة وحوار كامل الشاشة: statusBars + navigationBars + displayCutout
     * + ime معاً، بلا سقف يقتطع شريطاً حقيقياً، وفوق حشوة الجذر الأصلية لا بدلاً منها. تُستدعى مرة
     * على جذر الشاشة؛ إعادة البناء (setContentView جديد) تستدعيها على الجذر الجديد، والعودة/
     * التدوير/إصلاح العرض يعيدون طلبها عبر refreshInsets. إن بلّغ النظام صفراً (بعض أجهزة
     * سامسونج/أوضاع) نرجع لارتفاعات موارد النظام كحد أدنى حتى لا يلتصق المحتوى بشريط الحالة أو
     * أزرار التنقل أبداً.
     */
    protected void applyInsets(final View root) {
        applyInsets(root, true);
    }

    /**
     * register=false لحوار كامل الشاشة: حوافه تُحسب لكنه لا يسرق تسجيل جذر الشاشة خلفه ولا يطلق
     * خطّاف لوحة مفاتيحها.
     */
    protected void applyInsets(final View root, final boolean register) {
        if (root == null) return;
        if (register) insetsRoot = root;
        final int baseLeft = root.getPaddingLeft();
        final int baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight();
        final int baseBottom = root.getPaddingBottom();
        unclipScrollPadding(root);
        root.setOnApplyWindowInsetsListener(
                new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                        DisplayLogic.Insets safe = unifiedInsetsFor(insets);
                        v.setPadding(
                                baseLeft + safe.left,
                                baseTop + safe.top,
                                baseRight + safe.right,
                                baseBottom + safe.bottom);
                        if (register && safe.imeVisible != imeVisibleNow) {
                            imeVisibleNow = safe.imeVisible;
                            onImeVisibilityChanged(imeVisibleNow);
                        }
                        return insets;
                    }
                });
        root.requestApplyInsets();
    }

    /**
     * حساب الحواف الموحّد من حواف نافذة واحدة (مستخرج 0.6.17 دون تغيير قيم): يستخدمه جذر المحتوى
     * والشريط السفلي المثبّت معاً حتى يبقى الشريط في موضعه السابق تماماً فوق أزرار النظام/لوحة
     * المفاتيح والهامش الإضافي.
     */
    /**
     * حواف لوحة الدرج وحدها (0.6.29): شريط حالة وقصّة وهامش علوي في الأعلى، وشريط تنقل وقصّة وهامش
     * سفلي في الأسفل، بلا لوحة مفاتيح أبداً. كانت اللوحة تنسخ حشوة جذر المحتوى فتشمل IME وتتجمد عند
     * فتح الدرج بلوحة مفاتيح مفتوحة؛ الآن مستمع WindowInsets على طبقة الدرج نفسها يحدّثها عند تغيّر
     * الحواف ولو كان الدرج مفتوحاً.
     */
    protected DisplayLogic.Insets drawerInsetsFor(WindowInsets insets) {
        return unifiedInsetsFor(insets, false);
    }

    private DisplayLogic.Insets unifiedInsetsFor(WindowInsets insets) {
        return unifiedInsetsFor(insets, true);
    }

    private DisplayLogic.Insets unifiedInsetsFor(WindowInsets insets, boolean includeIme) {
        DisplayLogic.Settings d = display();
        float density = getResources().getDisplayMetrics().density;
        int statusTop = 0;
        int navBottom = 0;
        int barsLeft = 0;
        int barsRight = 0;
        int cutLeft = 0;
        int cutTop = 0;
        int cutRight = 0;
        int cutBottom = 0;
        int imeBottom = 0;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            android.graphics.Insets cutout = insets.getInsets(WindowInsets.Type.displayCutout());
            android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
            statusTop = bars.top;
            navBottom = bars.bottom;
            barsLeft = bars.left;
            barsRight = bars.right;
            cutLeft = cutout.left;
            cutTop = cutout.top;
            cutRight = cutout.right;
            cutBottom = cutout.bottom;
            // الدرج بلا IME: لوحة المفاتيح لا ترفع لوحته
            // ولا تتجمد حشوتها عند فتحه فوقها (0.6.29).
            imeBottom = includeIme ? ime.bottom : 0;
        } else {
            // قبل 30: adjustResize يعيد تحجيم النافذة فوق
            // لوحة المفاتيح، فحشوة النظام وحدها تكفي ولا
            // نضيف IME حتى لا تُحسب مرتين.
            statusTop = insets.getSystemWindowInsetTop();
            navBottom = insets.getSystemWindowInsetBottom();
            barsLeft = insets.getSystemWindowInsetLeft();
            barsRight = insets.getSystemWindowInsetRight();
        }
        if (statusTop <= 0 && cutTop <= 0) {
            statusTop = systemBarHeightPx("status_bar_height");
        }
        if (navBottom <= 0 && imeBottom <= 0) {
            navBottom = navigationBarFallbackPx();
        }
        // ارتفاع منطقة شريط النظام الواجب تلوينها بلون
        // الشريط السطحي (0.6.21): شريط تنقل/قصّة + هامش
        // يدوي، بلا لوحة مفاتيح لأنها تغطي المنطقة بنفسها.
        lastSystemNavStripPx =
                BackgroundLogic.systemNavStripHeightPx(
                        navBottom, cutBottom, d.extraBottomDp, density);
        return DisplayLogic.unifiedInsets(
                statusTop,
                navBottom,
                barsLeft,
                barsRight,
                cutLeft,
                cutTop,
                cutRight,
                cutBottom,
                imeBottom,
                dp(80),
                d.extraTopDp,
                d.extraBottomDp,
                density);
    }

    /** ارتفاع مورد نظام (status_bar_height) أو 0 إن غاب. */
    private int systemBarHeightPx(String name) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    /**
     * حد أدنى لشريط التنقل عند غياب إبلاغ النظام: ارتفاع مورد النظام إن وُجد شريط تنقل أصلاً، وإلا
     * هامش إيماءات صغير. لا نبالغ حتى لا تطفو القائمة السفلية فوق فراغ كبير.
     */
    private int navigationBarFallbackPx() {
        int configId = getResources().getIdentifier("config_showNavigationBar", "bool", "android");
        boolean hasBar = configId > 0 && getResources().getBoolean(configId);
        if (!hasBar) return dp(12);
        int height = systemBarHeightPx("navigation_bar_height");
        return height > 0 ? height : dp(48);
    }

    /**
     * منع قصّ حشوة أي منطقة تمرير داخل الجذر: بلا هذا تُقطع أول/آخر رقاقة وآخر فقرة عند حافة الحشوة
     * رغم وجودها.
     */
    private void unclipScrollPadding(View view) {
        if (view instanceof ScrollView || view instanceof HorizontalScrollView) {
            ((ViewGroup) view).setClipToPadding(false);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                unclipScrollPadding(group.getChildAt(i));
            }
        }
    }

    // ---------- أدوات واجهة مشتركة (3.0) ----------

    protected LinearLayout.LayoutParams lpMatch() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    protected LinearLayout.LayoutParams lpWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    protected LinearLayout.LayoutParams lpMatchTop(int topDp) {
        LinearLayout.LayoutParams lp = lpMatch();
        lp.topMargin = dp(topDp);
        return lp;
    }

    protected void toast(String message) {
        Toast.makeText(this, DisplayLogic.protectUnits(I18n.t(this, message)), Toast.LENGTH_SHORT)
                .show();
    }

    protected TextView sectionTitle(String value) {
        TextView tv = text(value, 16, ink, true);
        applyTextDefaults(tv, DisplayLogic.TEXT_TITLE);
        LinearLayout.LayoutParams lp = lpWrap();
        lp.topMargin = dp(DisplayLogic.scaledMarginDp(18, effectiveFontScale()));
        tv.setLayoutParams(lp);
        return tv;
    }

    // ---------- شرح مختصر + علامة تعجب (0.6.35، صُغّرت 0.6.36) ----------
    // النمط الموحّد في التطبيق كله: عنوان/ملخص قصير جداً
    // وبجانبه مباشرة علامة تعجب (!) صغيرة؛ النقر يفتح الشرح
    // الكامل في نافذة
    // منبثقة قابلة للتمرير بزر إغلاق واضح. لا يُحذف أي شرح ولا
    // إعداد؛ يتغيّر موضع العرض فقط. الصف يتبع RTL/LTR تلقائياً
    // لأن اتجاه التخطيط موروث من layoutDir.

    /** نافذة شرح منبثقة: عنوان + نص كامل ممرَّر + زر إغلاق. */
    protected void showInfoDialog(String titleAr, String bodyAr) {
        showInfoDialogText(t(InfoNoteLogic.dialogTitle(titleAr)), bodyAr == null ? "" : t(bodyAr));
    }

    /** كما showInfoDialog لكن بنص جاهز للعرض (مترجم/مُنسَّق/بيانات مستخدم). */
    protected void showInfoDialogText(String title, String body) {
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        TextView bodyView = new TextView(this);
        bodyView.setText(DisplayLogic.protectUnits(body == null ? "" : body));
        bodyView.setTextSize(14.5f * UiPrefs.fontScale(this));
        bodyView.setTextColor(ink);
        bodyView.setTypeface(appFont(false));
        applyTextDefaults(bodyView, DisplayLogic.TEXT_BODY);
        bodyView.setLineSpacing(0, 1.35f);
        bodyView.setLayoutDirection(layoutDir());
        bodyView.setTextDirection(textDir());
        bodyView.setTextIsSelectable(true);
        bodyView.setPadding(dp(20), dp(16), dp(20), dp(8));
        scroll.addView(
                bodyView,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(DisplayLogic.protectUnits(title == null ? t("شرح") : title))
                        .setView(scroll)
                        .setPositiveButton(t("إغلاق"), null));
    }

    /** علامة تعجب (!) دائرية صغيرة تفتح الشرح الكامل عند النقر. */
    protected Button infoButton(String titleAr, String bodyAr) {
        final String title = InfoNoteLogic.dialogTitle(titleAr);
        final String body = bodyAr == null ? "" : bodyAr;
        Button b = infoButtonShell(title);
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showInfoDialog(title, body);
                    }
                });
        return b;
    }

    /** علامة تعجب (!) بنص جاهز للعرض (ملاحظات مهمة، بلا ترجمة). */

    /** مصدر نص شرح متغيّر يُقرأ لحظة النقر لا لحظة البناء. */
    protected interface InfoBodySupplier {
        String body();
    }

    /** علامة (!) لشرح ديناميكي (حالة تتغيّر بعد بناء الصف). */
    protected Button infoButtonDynamic(String titleAr, final InfoBodySupplier supplier) {
        final String title = InfoNoteLogic.dialogTitle(titleAr);
        Button b = infoButtonShell(title);
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        String body = supplier == null ? "" : supplier.body();
                        showInfoDialog(title, body == null ? "" : body);
                    }
                });
        return b;
    }

    protected Button infoButtonRaw(String title, String body) {
        final String safeTitle = title == null ? t("شرح") : title;
        final String safeBody = body == null ? "" : body;
        Button b = infoButtonShell(safeTitle);
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showInfoDialogText(safeTitle, safeBody);
                    }
                });
        return b;
    }

    private Button infoButtonShell(String titleForDescription) {
        Button b = new Button(this);
        b.setText("!");
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        b.setTextColor(teal);
        b.setTypeface(appFont(true));
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(
                roundedBorder(
                        BackgroundLogic.tintOn(teal, surface),
                        BackgroundLogic.mix(teal, border, 45),
                        DisplayLogic.RADIUS_PILL));
        b.setContentDescription(t("شرح") + ": " + titleForDescription);
        // صغيرة فعلاً (30dp) ملاصقة للعنوان/الملخص، لا دائرة
        // كبيرة في طرف الصف المقابل كما ظهرت في 0.6.35
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * صف عنوان مختصر وعلامة (!) ملاصقة لبدايته منطقياً (يميناً في RTL ويساراً في LTR) فلا تبتعد عنه
     * أبداً.
     */
    protected LinearLayout titleWithInfo(
            String titleAr, String bodyAr, float sizeSp, int color, boolean bold) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(InfoNoteLogic.dialogTitle(titleAr), sizeSp, color, bold);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(infoButton(titleAr, bodyAr));
        row.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /**
     * ملاحظة مختصرة بدل شرح ممتد: (!) + عنوان، وتحته ملخص قصير جداً إن أُعطي. الشرح الكامل خلف
     * الأيقونة دون حذف حرف.
     */
    protected LinearLayout compactNote(String titleAr, String shortAr, String bodyAr) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.addView(titleWithInfo(titleAr, bodyAr, 14, ink, true), lpMatch());
        if (shortAr != null && !shortAr.trim().isEmpty()) {
            String shownShort = shortAr;
            if (!"ar".equals(AppPrefs.language(this)) && t(shownShort).equals(shownShort)) {
                String bodyShown = bodyAr == null ? "" : t(bodyAr);
                if (!bodyShown.equals(bodyAr) && !bodyShown.trim().isEmpty()) {
                    int cut = bodyShown.indexOf(". ");
                    shownShort = cut > 10 ? bodyShown.substring(0, cut + 1) : bodyShown;
                } else {
                    String titleShown = InfoNoteLogic.dialogTitle(titleAr);
                    shownShort = t(titleShown).equals(titleShown) ? t("شرح") : titleShown;
                }
            }
            TextView summary = text(shownShort, 12.5f, muted, false);
            summary.setMaxLines(2);
            summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            summary.setLineSpacing(0, 1.3f);
            wrap.addView(summary, lpMatchTop(2));
        }
        return wrap;
    }

    /**
     * سطر شرح مختصر واحد وعلامة (!) ملاصقة لبدايته: الملخص القصير جداً ظاهر، والشرح الكامل خلف
     * العلامة. يُستخدم تحت عنوان قائم أصلاً حتى لا يتكرر العنوان.
     */
    protected LinearLayout infoNote(String titleAr, String shortAr, String bodyAr) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        String shown =
                shortAr != null && !shortAr.trim().isEmpty()
                        ? shortAr
                        : InfoNoteLogic.dialogTitle(titleAr);
        // ملخص عربي بلا ترجمة لا يبقى عربياً في لغة أخرى:
        // يُعرض عنوان الشرح المترجم بدلاً منه.
        if (!"ar".equals(AppPrefs.language(this)) && t(shown).equals(shown)) {
            String bodyShown = bodyAr == null ? "" : t(bodyAr);
            if (!bodyShown.equals(bodyAr) && !bodyShown.trim().isEmpty()) {
                int cut = bodyShown.indexOf(". ");
                shown = cut > 10 ? bodyShown.substring(0, cut + 1) : bodyShown;
            } else {
                String titleShown = InfoNoteLogic.dialogTitle(titleAr);
                shown = t(titleShown).equals(titleShown) ? t("شرح") : titleShown;
            }
        }
        TextView summary = text(shown, 13, muted, false);
        summary.setMaxLines(2);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary.setLineSpacing(0, 1.25f);
        row.addView(infoButton(titleAr, bodyAr));
        row.addView(
                summary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /**
     * سطر حالة مختصر ملوّن وعلامة (!) ملاصقة: الحالة القصيرة ظاهرة بلونها، وتفصيلها الكامل خلف
     * العلامة (0.6.36). bodyAr قد يكون نصاً جاهزاً مترجماً/منسّقاً؛ t() عليه بلا أثر إن لم يكن
     * مفتاحاً.
     */
    protected LinearLayout statusNote(String titleAr, String shortAr, String bodyAr, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        String shownStatus = shortAr;
        if (!"ar".equals(AppPrefs.language(this)) && t(shownStatus).equals(shownStatus)) {
            String bodyShown = bodyAr == null ? "" : t(bodyAr);
            if (!bodyShown.equals(bodyAr) && !bodyShown.trim().isEmpty()) {
                int cut = bodyShown.indexOf(". ");
                shownStatus = cut > 10 ? bodyShown.substring(0, cut + 1) : bodyShown;
            } else {
                shownStatus = t(titleAr).equals(titleAr) ? t("شرح") : titleAr;
            }
        }
        TextView summary = text(shownStatus, 13.5f, color, true);
        summary.setMaxLines(2);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary.setLineSpacing(0, 1.25f);
        row.addView(infoButton(titleAr, bodyAr));
        row.addView(
                summary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /**
     * خانة اختيار بتسمية قصيرة وعلامة (!) لشرحها الكامل، بدل تسمية طويلة تلتف على سطرين (0.6.36).
     * يعيد الصف؛ الخانة نفسها في [0] عبر وسم الصف.
     */
    protected LinearLayout checkRowWithInfo(String shortLabelAr, String bodyAr, boolean checked) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox box = checkRow(shortLabelAr, checked);
        box.setMaxLines(2);
        row.addView(box, lpWrap());
        Button info = infoButton(shortLabelAr, bodyAr);
        LinearLayout.LayoutParams infoLp = (LinearLayout.LayoutParams) info.getLayoutParams();
        infoLp.setMarginStart(dp(2));
        infoLp.setMarginEnd(0);
        row.addView(info);
        row.setTag(box);
        return row;
    }

    /**
     * صف حالة ديناميكية مختصر: (!) يفتح نص الحالة الكامل الحالي لحظة النقر، وبجانبه النص نفسه
     * مقصوصاً بسطرين.
     */
    protected LinearLayout dynamicStatusRow(String titleAr, final TextView view) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        view.setMaxLines(2);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(
                infoButtonDynamic(
                        titleAr,
                        new InfoBodySupplier() {
                            @Override
                            public String body() {
                                CharSequence text = view.getText();
                                return text == null ? "" : text.toString();
                            }
                        }));
        row.addView(
                view, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** يضيف خانة قصيرة التسمية مع (!) لأبيها ويعيد الخانة. */
    protected CheckBox addCheckWithInfo(
            LinearLayout parent,
            String shortLabelAr,
            String bodyAr,
            boolean checked,
            LinearLayout.LayoutParams lp) {
        LinearLayout row = checkRowWithInfo(shortLabelAr, bodyAr, checked);
        parent.addView(row, lp);
        return (CheckBox) row.getTag();
    }

    protected LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(layoutDir());
        DisplayLogic.Settings d = display();
        int padH = DisplayLogic.scaledPadding(12, d.density, d.spacingPct);
        int padV = DisplayLogic.scaledPadding(10, d.density, d.spacingPct);
        c.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        c.setBackground(cardBackground(false));
        applyCardElevation(c);
        return c;
    }

    protected EditText inputField(String hint, boolean multiline, boolean password) {
        EditText field = new EditText(this);
        field.setHint(DisplayLogic.protectUnits(I18n.t(this, hint)));
        field.setTypeface(appFont(false));
        field.setTextSize(15);
        field.setTextColor(ink);
        field.setHintTextColor(muted);
        field.setLayoutDirection(layoutDir());
        field.setTextDirection(textDir());
        int padV = dp(DisplayLogic.labelPadVDp(10, 15f, effectiveFontScale(), lang));
        field.setPadding(dp(14), padV, dp(14), padV);
        applyTextDefaults(field, DisplayLogic.TEXT_BODY);
        field.setMinHeight(dp(48));
        field.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        if (password) {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            field.setSingleLine(true);
        } else if (multiline) {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            field.setMinLines(3);
            field.setGravity(Gravity.TOP | Gravity.START);
        } else {
            field.setSingleLine(true);
        }
        return field;
    }

    protected CheckBox checkRow(String label, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(DisplayLogic.protectUnits(I18n.t(this, label)));
        box.setTypeface(appFont(false));
        box.setMinHeight(dp(48));
        box.setTextSize(15);
        box.setTextColor(ink);
        box.setChecked(checked);
        box.setMaxLines(3);
        box.setEllipsize(android.text.TextUtils.TruncateAt.END);
        applyTextDefaults(box, DisplayLogic.TEXT_LABEL);
        box.setLayoutDirection(layoutDir());
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(teal));
        int padV = dp(DisplayLogic.labelPadVDp(4, 15f, effectiveFontScale(), lang));
        box.setPadding(dp(4), padV, dp(4), padV);
        return box;
    }

    // ---------- شريط صوتي داخل التطبيق (0.6.15) ----------
    // زر ميكروفون موحّد للإضافة والبحث والمساعد يفتح شريطاً
    // صوتياً داخل الشاشة بموجة حية ونص جزئي (SpeechRecognizer
    // نظامي بلا صفحة منبثقة)، والنص المعتمد يُدرج في الحقل
    // عند المؤشر للمراجعة/التعديل فقط — لا إرسال ولا إضافة
    // ولا تنفيذ تلقائي أبداً.

    /** زر ميكروفون 48dp يدرج الكلام في الحقل المعطى. */
    protected Button speechMicButton(final EditText field, final int target) {
        Button mic = new Button(this);
        mic.setText("🎤");
        mic.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        mic.setAllCaps(false);
        mic.setIncludeFontPadding(false);
        mic.setPadding(0, 0, 0, 0);
        mic.setMinWidth(0);
        mic.setMinimumWidth(0);
        mic.setMinHeight(0);
        mic.setMinimumHeight(0);
        mic.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        mic.setContentDescription(t(SpeechInputLogic.descriptionKey(target)));
        mic.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startSpeechInput(field, target);
                    }
                });
        return mic;
    }

    /**
     * بدء إدخال صوتي داخل التطبيق (0.6.15): شريط صوتي عصري أسفل الشاشة بموجة حية ونص جزئي، بلا صفحة
     * منبثقة. إذن الميكروفون يُطلب عند أول استخدام فقط بعد شرح، ورفضه يعيد الكتابة برسالة صادقة
     * وخيار الإعدادات.
     */
    protected void startSpeechInput(EditText field, int target) {
        if (field == null) return;
        refreshLanguage();
        if (!VoiceRecognizer.hasRecognitionEngine(this)) {
            toast(
                    t(
                            "لا توجد خدمة تعرف على الكلام على هذا الجهاز، فلا يعمل الإدخال الصوتي."
                                + " يمكنك الكتابة كالمعتاد."));
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingVoiceField = field;
            pendingVoiceTarget = target;
            boolean askedBefore =
                    getSharedPreferences("voice", MODE_PRIVATE).getBoolean("mic_asked", false);
            if (!askedBefore
                    || shouldShowRequestPermissionRationale(
                            android.Manifest.permission.RECORD_AUDIO)) {
                showSafeDialog(
                        new AlertDialog.Builder(this, dialogTheme())
                                .setTitle(t("إذن الميكروفون"))
                                .setMessage(
                                        t(
                                                "للكلام بدل الكتابة يحتاج «مهامي» إذن الميكروفون."
                                                    + " يُطلب عند أول استخدام فقط، ويعمل التعرف على"
                                                    + " الكلام بخدمة نظام جهازك داخل التطبيق. لا"
                                                    + " يحفظ التطبيق أي تسجيل ولا يرسل الصوت بنفسه؛"
                                                    + " وقد تعالج خدمة النظام الصوت بحسب مزوّدها."))
                                .setPositiveButton(
                                        t("السماح بالميكروفون"),
                                        new android.content.DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(
                                                    android.content.DialogInterface d, int which) {
                                                requestVoicePermission();
                                            }
                                        })
                                .setNegativeButton(t("ليس الآن"), null));
            } else {
                showVoicePermissionDenied();
            }
            return;
        }
        showVoiceBar(field, target);
    }

    private void requestVoicePermission() {
        getSharedPreferences("voice", MODE_PRIVATE).edit().putBoolean("mic_asked", true).apply();
        requestPermissions(
                new String[] {android.Manifest.permission.RECORD_AUDIO}, REQUEST_VOICE_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // طلبا قائمة الصلاحيات (إشعارات/ميكروفون) يحدّثان
        // صفوفها فقط، ولا يمسان مسار الشريط الصوتي
        if (PermissionsPromptUi.handlePermissionResult(this, requestCode)) {
            return;
        }
        if (requestCode != REQUEST_VOICE_PERMISSION) return;
        boolean granted =
                grantResults.length > 0
                        && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        EditText field = pendingVoiceField;
        int target = pendingVoiceTarget;
        pendingVoiceField = null;
        if (granted && field != null) {
            showVoiceBar(field, target);
        } else if (!granted) {
            showVoicePermissionDenied();
        }
    }

    private void showVoicePermissionDenied() {
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("رُفض إذن الميكروفون"))
                        .setMessage(
                                t(
                                        "بدون إذن الميكروفون لا يعمل الإدخال الصوتي، وبقية التطبيق"
                                            + " تعمل كالمعتاد. يمكنك منح الإذن من إعدادات التطبيق"
                                            + " ثم المحاولة مجدداً."))
                        .setPositiveButton(
                                t("فتح إعدادات التطبيق"),
                                new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(
                                            android.content.DialogInterface d, int which) {
                                        Intent intent =
                                                new Intent(
                                                        android.provider.Settings
                                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        android.net.Uri.parse(
                                                                "package:" + getPackageName()));
                                        try {
                                            startActivity(intent);
                                        } catch (Exception ignored) {
                                        }
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    private void showVoiceBar(final EditText field, final int target) {
        dismissVoiceBar(false);
        voiceField = field;
        voiceTarget = target;
        voiceDictation =
                new SpeechInputLogic.Dictation(
                        field.getText().toString(),
                        field.getSelectionStart(),
                        field.getSelectionEnd());
        voiceStopRequested = false;
        voiceAcceptRequested = false;
        voiceFinalReady = false;
        voicePreservedText = "";

        final VoiceBarView bar = new VoiceBarView(this);
        voiceBar = bar;
        VoiceBarView.Labels voiceLabels =
                new VoiceBarView.Labels(
                        t("إيقاف الاستماع"),
                        t("إلغاء الإدخال الصوتي"),
                        t(
                                target == SpeechInputLogic.TARGET_ASSISTANT
                                        ? "إرسال النص"
                                        : "اعتماد النص"),
                        t("إعادة المحاولة"),
                        t("تكلّم الآن…"),
                        t("جارٍ تحويل الكلام إلى نص…"));
        voiceLabels.preparing = t("جارٍ تجهيز التعرف على الكلام…");
        voiceLabels.waiting = t("ما زال يستمع — بانتظار إكمال كلامك…");
        voiceLabels.silenceWarning =
                t("سيتوقف الاستماع بعد %d ثانية من الصمت — تكلّم أو المس الشريط للمتابعة");
        voiceLabels.chooseLanguage = t("اختيار لغة الكلام");
        voiceLabels.voiceSettings = t("إعدادات إدخال الصوت في الجهاز");
        voiceLabels.typeInstead = t("الكتابة بدلاً من الكلام");
        bar.setLabels(voiceLabels);
        bar.setListener(
                new VoiceBarView.Listener() {
                    @Override
                    public void onStop() {
                        if (voiceFinalReady) return;
                        voiceStopRequested = true;
                        bar.showProcessing();
                        if (voiceRecognizer != null) {
                            voiceRecognizer.stop();
                        }
                    }

                    @Override
                    public void onCancel() {
                        dismissVoiceBar(true);
                    }

                    @Override
                    public void onBarTouched() {
                        // لمس الشريط أثناء جلسة نشطة يصفّر صمت
                        // أمان المحرك ويخفي عدّ التنبيه فوراً
                        // (0.6.18) دون إنهاء الجلسة أو مسّ النص؛
                        // خارجها (تجهيز/معالجة/خطأ/نهائي) لا أثر.
                        if (voiceReady
                                && !voiceFinalReady
                                && !voiceStopRequested
                                && !voiceAcceptRequested
                                && VoiceBarView.isActiveListening(bar.getState())) {
                            if (voiceRecognizer != null) {
                                voiceRecognizer.noteUserActivity();
                            }
                            bar.clearSilenceCountdown();
                        }
                    }

                    @Override
                    public void onAccept() {
                        if (voiceFinalReady) {
                            commitVoiceText();
                        } else {
                            voiceAcceptRequested = true;
                            bar.showProcessing();
                            if (voiceRecognizer != null) {
                                voiceRecognizer.stop();
                            } else {
                                commitVoiceText();
                            }
                        }
                    }
                });
        bar.setOnRetryListener(
                new Runnable() {
                    @Override
                    public void run() {
                        startVoiceSession();
                    }
                });
        // إجراءات خطأ عملية (0.6.16): اختيار لغة كلام دون
        // إغلاق الشريط أو فقدان النص، إعدادات جهاز، وكتابة
        // تحفظ الجزئي الظاهر في الحقل قبل التركيز عليه.
        bar.setOnChooseLanguageListener(
                new Runnable() {
                    @Override
                    public void run() {
                        showSpeechLanguagePicker();
                    }
                });
        bar.setOnVoiceSettingsListener(
                new Runnable() {
                    @Override
                    public void run() {
                        openVoiceInputSettings();
                    }
                });
        bar.setOnTypeListener(
                new Runnable() {
                    @Override
                    public void run() {
                        typeInsteadOfVoice();
                    }
                });

        FrameLayout decor = (FrameLayout) getWindow().getDecorView();
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM);
        int side = dp(12);
        lp.setMargins(side, 0, side, dp(12) + navBarInsetPx());
        decor.addView(bar, lp);
        hideKeyboard(field);
        startVoiceSession();
    }

    private int navBarInsetPx() {
        View root = getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30 && root.getRootWindowInsets() != null) {
            return root.getRootWindowInsets().getInsets(WindowInsets.Type.navigationBars()).bottom;
        }
        return 0;
    }

    private void hideKeyboard(View view) {
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                        getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && view != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    /**
     * بدء/إعادة جلسة تعرف (0.6.16): الشريط يدخل حالة تجهيز واضحة بلا مؤقت ولا موجة كلام حتى onReady
     * فعلاً، لأن المحرك قد يبدّل بدائل لغة بصمت قبل الجاهزية؛ رسالة خطأ لا تظهر إلا عند استنفاد
     * البدائل (onError). نص جزئي سابق يُحفظ أساساً للجلسة الجديدة فلا يمحوه جزئي جديد عند إعادة
     * المحاولة أو تغيير لغة الكلام.
     */
    private void startVoiceSession() {
        if (voiceBar == null || voiceField == null) return;
        voiceStopRequested = false;
        voiceAcceptRequested = false;
        voiceFinalReady = false;
        voiceReady = false;
        voiceTimerStarted = false;
        if (voiceDictation != null && !voiceDictation.spokenText().isEmpty()) {
            SpeechInputLogic.Merge kept = voiceDictation.current();
            voicePreservedText = joinVoiceText(voicePreservedText, voiceDictation.spokenText());
            voiceDictation = new SpeechInputLogic.Dictation(kept.text, kept.cursor, kept.cursor);
        }
        voiceBar.reset();
        voiceBar.setPartialText(voiceSpokenDisplay());
        voiceBar.showPreparing();
        if (voiceRecognizer != null) {
            voiceRecognizer.destroy();
        }
        voiceRecognizer =
                new VoiceRecognizer(
                        this,
                        new VoiceRecognizer.Listener() {
                            @Override
                            public void onPreparing() {
                                // تبديل بدائل/إعادة عابرة صامتة قبل أي كلام:
                                // عد للتجهيز فيبدأ المؤقت من صفر عند
                                // الجاهزية التالية ولا يتكلم المستخدم في
                                // فجوة إعادة المحاولة. أما إعادة استماع
                                // داخلية أثناء جلسة يدوية فيها كلام/انتظار
                                // (0.6.18) فلا تُظهر تجهيزاً ولا تصفّر
                                // المؤقت: الشريط يبقى مفتوحاً مستمعاً/منتظراً
                                // ونصه ظاهراً حتى يكمل المستخدم كلامه.
                                if (voiceBar != null
                                        && !voiceFinalReady
                                        && voiceBar.getState() != VoiceBarView.STATE_WAITING
                                        && voiceSpokenDisplay().isEmpty()) {
                                    voiceReady = false;
                                    voiceTimerStarted = false;
                                    voiceBar.showPreparing();
                                }
                            }

                            @Override
                            public void onReady() {
                                markVoiceReady();
                            }

                            @Override
                            public void onPartial(String text) {
                                if (voiceBar == null || voiceDictation == null) {
                                    return;
                                }
                                // جزئي وصل يعني الخدمة تسمع فعلاً حتى لو
                                // سبق onReady على جهاز ما. النص المجمع
                                // الكامل يصل هنا (0.6.18)؛ تغيّره أثناء
                                // الانتظار يعني عودة الكلام فيخرج الشريط
                                // من الانتظار ويمسح عدّ الصمت، وإعادة
                                // إرسال النص نفسه عند إعادة استماع داخلية
                                // تبقي حالة الانتظار والتنبيه كما هما.
                                markVoiceReady();
                                String beforePartial = voiceSpokenDisplay();
                                voiceDictation.updatePartial(text);
                                String afterPartial = voiceSpokenDisplay();
                                if (voiceBar.getState() == VoiceBarView.STATE_WAITING
                                        && !afterPartial.equals(beforePartial)) {
                                    voiceBar.showListening();
                                }
                                voiceBar.setPartialText(afterPartial);
                            }

                            @Override
                            public void onWaitingForSpeech() {
                                // صمت أثناء جلسة يدوية (0.6.18): الشريط
                                // يبقى مفتوحاً والمؤقت يعمل والأزرار مفعّلة
                                // مع حالة «ما زال يستمع» حتى يكمل المستخدم
                                // أو يوقف/يعتمد/يحذف بنفسه.
                                if (voiceBar == null
                                        || voiceFinalReady
                                        || voiceStopRequested
                                        || voiceAcceptRequested
                                        || voiceBar.getState() == VoiceBarView.STATE_ERROR
                                        || voiceBar.getState() == VoiceBarView.STATE_PROCESSING) {
                                    return;
                                }
                                markVoiceReady();
                                voiceBar.showWaiting();
                            }

                            @Override
                            public void onSilenceCountdown(int secondsRemaining) {
                                // تنبيه قبل إيقاف أمان الصمت (0.6.18):
                                // موجب يعرض الثواني المتبقية في الشريط
                                // (ويدخله الانتظار)، وصفر يمسح التنبيه.
                                // لمس الشريط يلغيه عبر noteUserActivity.
                                if (voiceBar == null
                                        || voiceFinalReady
                                        || voiceStopRequested
                                        || voiceAcceptRequested
                                        || voiceBar.getState() == VoiceBarView.STATE_ERROR
                                        || voiceBar.getState() == VoiceBarView.STATE_PROCESSING) {
                                    return;
                                }
                                if (secondsRemaining > 0) {
                                    markVoiceReady();
                                }
                                voiceBar.setSilenceCountdown(secondsRemaining);
                            }

                            @Override
                            public void onRms(float level) {
                                // الموجة تستجيب كلاماً فعلياً بعد الجاهزية
                                // فقط، لا نقاطاً ساكنة قبلها ولا ضجيج تجهيز.
                                if (voiceBar != null && voiceReady) {
                                    voiceBar.setLevelNormalized(level);
                                }
                            }

                            @Override
                            public void onEnd() {
                                // معالجة عند إنهاء يدوي فقط (0.6.18): نهاية
                                // مقطع داخلية أثناء الصمت/إعادة الاستماع لا
                                // تعطّل الأزرار ولا توحي بالتوقف؛ النهائي
                                // يأتي عند الإيقاف اليدوي أو أمان الصمت.
                                if (voiceBar != null
                                        && !voiceFinalReady
                                        && (voiceStopRequested || voiceAcceptRequested)) {
                                    voiceBar.showProcessing();
                                }
                            }

                            @Override
                            public void onFinal(String text) {
                                if (voiceBar == null || voiceDictation == null) {
                                    return;
                                }
                                voiceDictation.commitFinal(text);
                                voiceBar.setPartialText(voiceSpokenDisplay());
                                if (voiceAcceptRequested) {
                                    commitVoiceText();
                                } else {
                                    // إيقاف يدوي أو نهاية طبيعية: النص يبقى في
                                    // الشريط للمراجعة، والاعتماد يدرجه بالحقل.
                                    voiceFinalReady = true;
                                    voiceBar.stopTimer();
                                    voiceBar.showListening();
                                }
                            }

                            @Override
                            public void onError(int code, SpeechInputLogic.ErrorKind kind) {
                                if (voiceBar == null) return;
                                voiceBar.stopTimer();
                                showVoiceError(kind, code);
                            }
                        });
        String requestedTag = UiPrefs.resolveSpeechTag(UiPrefs.speechLanguage(this), lang);
        boolean started = startVoiceRecognizer(requestedTag, systemSpeechTag(requestedTag));
        if (!started && voiceBar != null && voiceBar.getState() == VoiceBarView.STATE_PREPARING) {
            showVoiceError(SpeechInputLogic.ErrorKind.UNAVAILABLE, 0);
        }
    }

    /** النص المنطوق الكلي الظاهر: محفوظ سابق + جزئي حالي. */
    private String voiceSpokenDisplay() {
        String current = voiceDictation == null ? "" : voiceDictation.spokenText();
        return joinVoiceText(voicePreservedText, current);
    }

    private static String joinVoiceText(String first, String second) {
        String a = first == null ? "" : first.trim();
        String b = second == null ? "" : second.trim();
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a + " " + b;
    }

    /**
     * الجاهزية الفعلية: استماع + بدء مؤقت مرة واحدة. جاهزية إعادة استماع أثناء الانتظار (0.6.18)
     * تبقي حالة الانتظار والمؤقت الجاري كما هما.
     */
    private void markVoiceReady() {
        if (voiceBar == null || voiceFinalReady) return;
        voiceReady = true;
        if (voiceBar.getState() == VoiceBarView.STATE_PREPARING) {
            voiceBar.showListening();
        }
        if (!voiceTimerStarted) {
            voiceTimerStarted = true;
            voiceBar.startTimer();
        }
    }

    /**
     * رسالة خطأ عملية بعد استنفاد بدائل المحرك (0.6.16): خطأ لغة يعرض اختيار لغة كلام يدوياً
     * وإعدادات إدخال صوت الجهاز وإعادة وكتابة؛ بقية الأنواع تعرض ما ينفعها فعلاً. النص الجزئي يبقى
     * ظاهراً تحت الرسالة.
     */
    private void showVoiceError(SpeechInputLogic.ErrorKind kind, int code) {
        if (voiceBar == null) return;
        if (kind == null) kind = SpeechInputLogic.ErrorKind.OTHER;
        int actions = VoiceBarView.ACTION_TYPE;
        String message;
        switch (kind) {
            case LANGUAGE:
                message =
                        t(
                                "لم تعمل لغة الكلام الحالية على خدمة التعرف في هذا الجهاز رغم"
                                    + " المحاولات التلقائية. اختر لغة كلام أخرى، أو افتح إعدادات"
                                    + " إدخال الصوت في الجهاز لتنزيل حزمة اللغة، أو حاول مجدداً، أو"
                                    + " اكتب النص.");
                actions |=
                        VoiceBarView.ACTION_CHOOSE_LANGUAGE
                                | VoiceBarView.ACTION_VOICE_SETTINGS
                                | VoiceBarView.ACTION_RETRY;
                break;
            case PERMISSION:
            case UNAVAILABLE:
                message = t(SpeechInputLogic.errorMessageKey(kind));
                actions |= VoiceBarView.ACTION_VOICE_SETTINGS;
                if (kind == SpeechInputLogic.ErrorKind.UNAVAILABLE) {
                    actions |= VoiceBarView.ACTION_RETRY;
                }
                break;
            case NETWORK:
                // إنترنت محقق وخطأ شبكة بعد الإعادات الصامتة
                // يعني خدمة التعرف لا تستجيب، لا انقطاعاً.
                if (VoiceRecognizer.hasValidatedInternet(this)) {
                    message =
                            t(
                                    "خدمة التعرف على الكلام لا تستجيب رغم وجود اتصال بالإنترنت."
                                        + " حاول مجدداً أو اكتب النص.");
                } else {
                    message = t(SpeechInputLogic.errorMessageKey(kind));
                }
                actions |= VoiceBarView.ACTION_RETRY;
                break;
            default:
                message = t(SpeechInputLogic.errorMessageKey(kind));
                if (SpeechInputLogic.isRetryable(kind)) {
                    actions |= VoiceBarView.ACTION_RETRY;
                }
                break;
        }
        voiceBar.showError(message, actions);
    }

    /**
     * نقطة ربط المحرك بالضبط (0.6.16): الواجهة تمرّر وسم لغة الكلام المطلوب (يدوي محفوظ أو تلقائي
     * حسب الواجهة، مثل ar-SA) ووسم لغة نظام الجهاز معاً إلى بدء المحرك ببدائل اللغة، فيجرب البدائل
     * صامتاً (onPreparing) ولا يبلّغ onError إلا عند استنفادها. هذا هو الموضع الوحيد الذي ينادي بدء
     * المحرك من الواجهة.
     */
    private boolean startVoiceRecognizer(String requestedTag, String systemTag) {
        return voiceRecognizer.startWithLanguageFallback(requestedTag, systemTag);
    }

    /**
     * وسم لغة نظام الجهاز من موارد النظام لا Locale الافتراضي (التطبيق يبدّله للغة الواجهة في
     * attachBaseContext)، فيصل المحرك وسم نظام حقيقي كبديل تلقائي. غيابه يرجع الوسم المطلوب.
     */
    private String systemSpeechTag(String fallback) {
        try {
            android.content.res.Configuration sys =
                    android.content.res.Resources.getSystem().getConfiguration();
            if (!sys.getLocales().isEmpty()) {
                String tag = sys.getLocales().get(0).toLanguageTag();
                if (tag != null && !tag.trim().isEmpty() && !"und".equals(tag)) {
                    return tag;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return fallback;
    }

    /**
     * اختيار لغة كلام من داخل الشريط (0.6.16): حوار فوق الشريط لا يغلقه ولا يمس النص
     * الجزئي/المكتوب؛ اختيار جديد يُحفظ محلياً ويعيد الجلسة فوراً، وإلغاء الحوار يبقي حالة الخطأ
     * ونصها كما هما.
     */
    private void showSpeechLanguagePicker() {
        if (voiceBar == null) return;
        final String[] choices = new String[I18n.LANGUAGES.length + 1];
        final String[] values = new String[choices.length];
        choices[0] = t("تلقائي (حسب لغة الواجهة)");
        values[0] = UiPrefs.SPEECH_LANG_AUTO;
        for (int i = 0; i < I18n.LANGUAGES.length; i++) {
            choices[i + 1] = I18n.NATIVE_NAMES[i] + " (" + UiPrefs.SPEECH_LANG_TAGS[i] + ")";
            values[i + 1] = UiPrefs.SPEECH_LANG_TAGS[i];
        }
        String current = UiPrefs.speechLanguage(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) checked = i;
        }
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("اختيار لغة الكلام"))
                        .setSingleChoiceItems(
                                choices,
                                checked,
                                new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(
                                            android.content.DialogInterface d, int which) {
                                        d.dismiss();
                                        UiPrefs.setSpeechLanguage(BaseActivity.this, values[which]);
                                        if (voiceBar != null) {
                                            startVoiceSession();
                                        }
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    /**
     * فتح إعدادات تعرف/إدخال الصوت في الجهاز بسلسلة Intent آمنة (0.6.16): إعدادات إدخال الصوت، ثم
     * طرق الإدخال، ثم إعدادات التطبيق، ثم إعدادات النظام؛ كل خطوة محاولة محروسة، وغياب الكل رسالة
     * صادقة بلا انهيار. النص الجزئي يُحفظ في الحقل قبل المغادرة (انظر أدناه).
     */
    private void openVoiceInputSettings() {
        Intent[] intents =
                new Intent[] {
                    new Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS),
                    new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS),
                    new Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + getPackageName())),
                    new Intent(android.provider.Settings.ACTION_SETTINGS),
                };
        for (Intent intent : intents) {
            try {
                startActivity(intent);
                // مغادرة الشاشة تغلق الشريط في onPause:
                // جزئي ظاهر يُدرج في الحقل فلا يضيع، وعند
                // العودة يضغط الميكروفون مجدداً إن أراد.
                // فشل كل البدائل يبقي الشريط كما هو.
                preserveVoiceTextIntoField();
                return;
            } catch (Exception ignored) {
                // جرّب البديل التالي؛ بعض الأجهزة لا تعرض
                // شاشة إدخال صوت مستقلة أصلاً.
            }
        }
        toast(t("تعذّر فتح إعدادات إدخال الصوت على هذا الجهاز."));
    }

    /**
     * الكتابة بدل الكلام (0.6.16): جزئي ظاهر يُدرج في الحقل أولاً فلا يضيع، ثم يُغلق الشريط ويُركّز
     * الحقل وتُفتح لوحة المفاتيح للتحرير الفوري.
     */
    /**
     * إدراج النص المنطوق الظاهر (محفوظ + جزئي) في الحقل وإغلاق الشريط، بلا فقدان. يرجع الحقل أو
     * null. بلا نص منطوق يغلق الشريط فقط ولا يمس الحقل.
     */
    private EditText preserveVoiceTextIntoField() {
        EditText field = voiceField;
        SpeechInputLogic.Merge merge = voiceDictation == null ? null : voiceDictation.current();
        boolean hasSpoken = !voiceSpokenDisplay().isEmpty();
        dismissVoiceBar(false);
        if (field != null && merge != null && hasSpoken) {
            field.setText(merge.text);
            field.setSelection(Math.max(0, Math.min(merge.cursor, field.getText().length())));
        }
        return field;
    }

    private void typeInsteadOfVoice() {
        EditText field = preserveVoiceTextIntoField();
        if (field == null) return;
        field.requestFocus();
        field.post(
                new Runnable() {
                    @Override
                    public void run() {
                        android.view.inputmethod.InputMethodManager imm =
                                (android.view.inputmethod.InputMethodManager)
                                        getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.showSoftInput(
                                    field,
                                    android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        }
                    }
                });
    }

    /**
     * خطّاف شاشة المساعد (0.6.36): السهم الأخضر بعد إيقاف التسجيل يرسل النص المفرّغ (مع ما كان في
     * الحقل) إلى الذكاء فوراً. يعيد true إن قُبل الإرسال فعلاً؛ عندها لا يُدرج النص في الحقل.
     * الافتراضي: لا إرسال مباشر.
     */
    protected boolean onVoiceTextAccepted(String spoken, String mergedText) {
        return false;
    }

    private void commitVoiceText() {
        EditText field = voiceField;
        SpeechInputLogic.Merge merge = voiceDictation == null ? null : voiceDictation.current();
        int target = voiceTarget;
        // النص يُلتقط قبل الإغلاق: dismissVoiceBar يصفّر
        // الإملاء، وقراءته بعده كانت ترجع فارغاً دائماً.
        String spoken = voiceSpokenDisplay();
        dismissVoiceBar(false);
        if (field == null || merge == null) return;
        if (spoken.trim().isEmpty()) {
            toast(t("لم أسمع شيئاً واضحاً — حاول مجدداً"));
            return;
        }
        if (VoiceSendLogic.shouldSendDirectly(target) && onVoiceTextAccepted(spoken, merge.text)) {
            return;
        }
        field.setText(merge.text);
        field.setSelection(Math.max(0, Math.min(merge.cursor, field.getText().length())));
        field.requestFocus();
        toast(t("أُدرج النص في الحقل — راجعه وعدّله قبل المتابعة"));
    }

    /** إغلاق الشريط الصوتي وإلغاء أي جلسة جارية بنظافة. */
    protected void dismissVoiceBar(boolean restoreFocus) {
        if (voiceRecognizer != null) {
            voiceRecognizer.destroy();
            voiceRecognizer = null;
        }
        if (voiceBar != null) {
            ViewGroup parent = (ViewGroup) voiceBar.getParent();
            if (parent != null) parent.removeView(voiceBar);
            voiceBar = null;
        }
        EditText field = voiceField;
        voiceField = null;
        voiceDictation = null;
        voiceFinalReady = false;
        voiceReady = false;
        voiceTimerStarted = false;
        voicePreservedText = "";
        if (restoreFocus && field != null) {
            field.requestFocus();
        }
    }

    /**
     * توافق مع الشاشات التي كانت تستقبل نتيجة المنبثق: لم يعد هناك منبثق، فالنتيجة لا تخصنا أبداً.
     */
    protected boolean handleSpeechResult(int requestCode, int resultCode, Intent data) {
        return false;
    }

    // ---------- تنقّل بالسحب بين الأقسام الرئيسية (6.12-beta) ----------
    // يعمل من هنا لكل شاشة رئيسية تسجّل قسمها في
    // buildBottomNav (مهامي/تركيز/مساعد/إحصائيات) دون تعديل
    // الشاشات نفسها. لا يبدأ فوق: بطاقة مهمة بسحب إكمال/حذف
    // (وسم NO_NAV_TAG)، تمرير أفقي (رقائق/كانبان/اقتراحات)،
    // منزلق، حقل نص، قائمة منسدلة، زر/خانة، نص قابل للتحديد،
    // أو القائمة السفلية؛ والحوارات نافذة مستقلة فلا تصلها
    // لمسات النشاط أصلاً. حركة عمودية غالبة تُلغي التتبع،
    // ولوحة مفاتيح ظاهرة أو تحديد متعدد (خطّاف الشاشة) يمنعانه.

    /** خطّاف شاشة: true لمنع سحب التنقل الآن (تحديد متعدد في مهامي مثلاً). الافتراضي السماح. */
    protected boolean isSwipeNavBlocked() {
        return false;
    }

    private boolean swipeNavSuppressed() {
        if (swipeNavSection == null || imeVisible() || isSwipeNavBlocked()) {
            return true;
        }
        // قبل أندرويد 30 لا تصل حواف IME فلا تُكشف اللوحة من
        // insets؛ حقل مركّز عندها قرينة كافية للمنع احتياطاً.
        return android.os.Build.VERSION.SDK_INT < 30 && getCurrentFocus() instanceof EditText;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (swipeNavSection == null) {
            return super.dispatchTouchEvent(event);
        }
        float density = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // لمس أثناء خروج سحب ملتزم لا يلغي خروجه ولا
                // يبدأ سحباً ثانياً فوقه (السرعة البطيئة تطيل
                // النافذة)؛ الانتقال نفسه على وشك الحدوث.
                if (swipeExitPending) return true;
                resetSwipeNavGesture(true);
                if (event.getPointerCount() != 1
                        || swipeNavSuppressed()
                        || swipeDownExcluded(event.getRawX(), event.getRawY())) {
                    return super.dispatchTouchEvent(event);
                }
                swipeTracking = true;
                swipeDownRawX = event.getRawX();
                swipeDownRawY = event.getRawY();
                swipeVelocity = VelocityTracker.obtain();
                swipeVelocity.addMovement(event);
                return super.dispatchTouchEvent(event);
            case MotionEvent.ACTION_POINTER_DOWN:
                {
                    boolean wasEngaged = swipeEngaged;
                    resetSwipeNavGesture(true);
                    return wasEngaged ? true : super.dispatchTouchEvent(event);
                }
            case MotionEvent.ACTION_MOVE:
                {
                    if (!swipeTracking) {
                        return super.dispatchTouchEvent(event);
                    }
                    if (swipeVelocity != null) {
                        swipeVelocity.addMovement(event);
                    }
                    float dxDp = (event.getRawX() - swipeDownRawX) / density;
                    float dyDp = (event.getRawY() - swipeDownRawY) / density;
                    if (!swipeEngaged) {
                        if (SwipeNavLogic.verticalDominant(dxDp, dyDp) || swipeNavSuppressed()) {
                            resetSwipeNavGesture(false);
                            return super.dispatchTouchEvent(event);
                        }
                        if (!SwipeNavLogic.shouldEngage(dxDp, dyDp)) {
                            return super.dispatchTouchEvent(event);
                        }
                        // سحب أفقي مقصود: نأخذ اللمسة من المحتوى
                        // بإلغاء نظيف حتى لا تنطلق نقرة/ضغط مطوّل.
                        swipeEngaged = true;
                        View content = swipeContentView();
                        if (content != null) content.animate().cancel();
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                    updateSwipeNavVisual(dxDp);
                    return true;
                }
            case MotionEvent.ACTION_UP:
                {
                    if (!swipeTracking) {
                        return super.dispatchTouchEvent(event);
                    }
                    if (!swipeEngaged) {
                        resetSwipeNavGesture(false);
                        return super.dispatchTouchEvent(event);
                    }
                    float dxPx = event.getRawX() - swipeDownRawX;
                    float dxDp = dxPx / density;
                    float dyDp = (event.getRawY() - swipeDownRawY) / density;
                    float velocityXDps = 0f;
                    if (swipeVelocity != null) {
                        swipeVelocity.addMovement(event);
                        swipeVelocity.computeCurrentVelocity(1000);
                        velocityXDps = swipeVelocity.getXVelocity() / density;
                    }
                    String target =
                            SwipeNavLogic.decide(swipeNavSection, dxDp, dyDp, velocityXDps, rtl());
                    if (target == null) {
                        resetSwipeNavGesture(true);
                    } else {
                        haptic(getWindow().getDecorView());
                        animateSwipeNavExit(target, dxPx);
                    }
                    return true;
                }
            case MotionEvent.ACTION_CANCEL:
                {
                    boolean wasEngaged = swipeEngaged;
                    resetSwipeNavGesture(true);
                    return wasEngaged ? true : super.dispatchTouchEvent(event);
                }
            default:
                return super.dispatchTouchEvent(event);
        }
    }

    /** إنهاء تتبع السحب وإخفاء المؤشر وإرجاع المحتوى لمكانه. */
    private void resetSwipeNavGesture(boolean animateBack) {
        boolean wasEngaged = swipeEngaged;
        swipeTracking = false;
        swipeEngaged = false;
        if (swipeVelocity != null) {
            swipeVelocity.recycle();
            swipeVelocity = null;
        }
        hideSwipeIndicator();
        if (wasEngaged) {
            View content = swipeContentView();
            long duration =
                    TransitionLogic.exitDurationMs(
                            UiPrefs.transitionStyle(this),
                            UiPrefs.transitionSpeed(this),
                            reducedMotion());
            boolean animate = animateBack && duration > 0;
            if (content != null) {
                if (animate) {
                    animateTransitionToIdentity(content, duration);
                } else {
                    resetTransitionTransform(content);
                }
            }
            // مؤشر التحديد يعود مع المحتوى لتبويب القسم الحالي.
            if (navCurrentIndex >= 0) {
                if (animate) {
                    animateNavFraction(navCurrentIndex, duration);
                } else {
                    setNavFraction(navCurrentIndex);
                }
            }
        }
    }

    /**
     * خروج بنمط الانتقال المختار باتجاه السحب ثم الانتقال: الحركة على المحتوى نفسه ويكملها دخول
     * القسم الجديد بنفس النمط من الجهة المقابلة، متماثلة في الاتجاهين. المكعب يكمل دورانه حول حافة
     * جهة السحب، والتلاشي/ التكبير يذوبان في مكانهما، والانزلاق يخرج بعيداً.
     */
    private void animateSwipeNavExit(final String target, final float dxPx) {
        swipeTracking = false;
        swipeEngaged = false;
        if (swipeVelocity != null) {
            swipeVelocity.recycle();
            swipeVelocity = null;
        }
        hideSwipeIndicator();
        View content = swipeContentView();
        int style = effectiveTransitionStyle();
        long duration =
                TransitionLogic.exitDurationMs(
                        UiPrefs.transitionStyle(this),
                        UiPrefs.transitionSpeed(this),
                        reducedMotion());
        if (content == null || !TransitionLogic.animates(style) || duration <= 0) {
            // بلا حركة/تقليل حركة: انتقال فوري، والمؤشر
            // يستقر على الهدف في الشاشة الجديدة.
            if (content != null) {
                resetTransitionTransform(content);
            }
            navigateToSection(target, dxPx);
            return;
        }
        swipeExitPending = true;
        // المؤشر يكمل انزلاقه للهدف أثناء خروج المحتوى
        // بنفس المدة، والشريط نفسه ثابت طوال الانتقال.
        animateNavFraction(SwipeNavLogic.indexOf(target), duration);
        int exitSign = dxPx > 0 ? 1 : -1;
        TransitionLogic.Transform exit = TransitionLogic.exitTo(style, exitSign);
        float density = getResources().getDisplayMetrics().density;
        float exitTx = exit.translationXDp * density;
        if (style == TransitionLogic.STYLE_SLIDE || style == TransitionLogic.STYLE_SLIDE_FADE) {
            // خروج انزلاقي بعيد بنسبة من عرض الشاشة كما قبل،
            // لا مسافة ثابتة قصيرة على الشاشات العريضة.
            float far = Math.max(content.getWidth() * 0.4f, dp(160));
            exitTx = exitSign * far;
        }
        // محور دوران المكعب عند حافة جهة الخروج قبل الحركة.
        if (content.getWidth() > 0) {
            content.setPivotX(exit.pivotXFraction * content.getWidth());
            content.setPivotY(content.getHeight() / 2f);
        }
        content.setCameraDistance(density * 4500f);
        content.animate()
                .translationX(exitTx)
                .translationY(exit.translationYDp * density)
                .alpha(exit.alpha)
                .scaleX(exit.scale)
                .scaleY(exit.scale)
                .rotationY(exit.rotationYDeg)
                .setDuration(duration)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(
                        new Runnable() {
                            @Override
                            public void run() {
                                if (swipeExitPending && !isFinishing()) {
                                    swipeExitPending = false;
                                    navigateToSection(target, dxPx);
                                }
                            }
                        })
                .start();
    }

    /** إعادة محتوى الشاشة لاستقراره الكامل فوراً. */
    private void resetSwipeContentTransform() {
        hideSwipeIndicator();
        // حركة دخول مجدولة قبل أول رسم ليست بقايا خروج:
        // onResume يسبق الرسم فلا يلغيها.
        if (navEnterPending
                || screenEnterScheduled
                || navEnterGate.isActive()
                || screenEnterGate.isActive()) return;
        View content = swipeContentView();
        if (content != null) {
            resetTransitionTransform(content);
        }
        if (navCurrentIndex >= 0) setNavFraction(navCurrentIndex);
    }

    /**
     * المحتوى المُزاح أثناء السحب/الانتقال: جذر الشاشة دون الشريط المثبّت (0.6.17) فلا يتحرك الشريط
     * معه أبداً؛ بلا تثبيت (شاشة فرعية) غلاف الخلفية كما قبل.
     */
    private View swipeContentView() {
        if (contentRootView != null) return contentRootView;
        View content = findViewById(android.R.id.content);
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            return ((ViewGroup) content).getChildAt(0);
        }
        return content;
    }

    /**
     * حركة انتقال ناعمة أثناء السحب: المحتوى يتبع الإصبع بلغة النمط المختار مخففاً (ومقاوماً عند
     * الطرف) — انزلاقاً أو تلاشياً أو تصغيراً أو دوران مكعب، وثابتاً تماماً عند «بلا حركة»/تقليل
     * الحركة — وحبّة مؤشر فوق القائمة السفلية تسمّي القسم المستهدف بسهم اتجاه السحب وتزداد وضوحاً
     * كلما اقترب من عتبة الالتزام.
     */
    private void updateSwipeNavVisual(float dxDp) {
        View content = swipeContentView();
        if (content != null) {
            applyTransitionTransform(
                    content,
                    TransitionLogic.dragTransform(
                            effectiveTransitionStyle(),
                            SwipeNavLogic.progress(dxDp),
                            SwipeNavLogic.translationDp(swipeNavSection, dxDp, rtl())));
        }
        // مؤشر التحديد يتبع الإصبع نحو التبويب المستهدف
        // متزامناً مع المحتوى، ويقف بمقاومة عند الطرفين.
        if (navAnimator != null) {
            navAnimator.cancel();
            navAnimator = null;
        }
        setNavFraction(SwipeNavLogic.indicatorForSwipe(swipeNavSection, dxDp, rtl()));
        String target = SwipeNavLogic.targetFor(swipeNavSection, dxDp, rtl());
        if (target == null) {
            hideSwipeIndicator();
            return;
        }
        TextView indicator = ensureSwipeIndicator();
        if (indicator == null) return;
        if (!target.equals(swipeIndicatorSection)) {
            swipeIndicatorSection = target;
            indicator.setText((dxDp > 0 ? "→ " : "← ") + t(SwipeNavLogic.labelKey(target)));
        }
        float progress = SwipeNavLogic.progress(dxDp);
        indicator.setAlpha(0.35f + 0.65f * progress);
        float scale = 0.92f + 0.08f * progress;
        indicator.setScaleX(scale);
        indicator.setScaleY(scale);
        indicator.setVisibility(View.VISIBLE);
    }

    private TextView ensureSwipeIndicator() {
        if (swipeIndicator != null) return swipeIndicator;
        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        if (!(decor instanceof ViewGroup)) return null;
        TextView indicator = text("", 13.5f, textOn(teal), true);
        indicator.setSingleLine(true);
        indicator.setEllipsize(android.text.TextUtils.TruncateAt.END);
        indicator.setGravity(Gravity.CENTER);
        int indPadV = dp(DisplayLogic.labelPadVDp(8, 13.5f, effectiveFontScale(), lang));
        indicator.setPadding(dp(16), indPadV, dp(16), indPadV);
        applyLabelAutoSize(indicator, 13.5f * UiPrefs.fontScale(this));
        indicator.setBackground(rounded(teal, DisplayLogic.RADIUS_PILL));
        indicator.setElevation(dp(6));
        indicator.setTag(SwipeNavLogic.NO_NAV_TAG);
        indicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.setMargins(dp(16), dp(16), dp(16), dp(88));
        ((ViewGroup) decor).addView(indicator, lp);
        swipeIndicator = indicator;
        return indicator;
    }

    private void hideSwipeIndicator() {
        swipeIndicatorSection = null;
        if (swipeIndicator != null) {
            swipeIndicator.setVisibility(View.GONE);
        }
    }

    /**
     * هل بدأت اللمسة فوق عنصر يملك الحركة الأفقية أو تفاعلاً لا يجب سرقته؟ فحص إصابة لأعمق View تحت
     * الإصبع ثم صعود سلسلة الآباء.
     */
    private boolean swipeDownExcluded(float rawX, float rawY) {
        View root = findViewById(android.R.id.content);
        if (root == null) return true;
        View hit = deepestHitView(root, rawX, rawY);
        if (hit == null) return true;
        for (View view = hit;
                view != null;
                view = view.getParent() instanceof View ? (View) view.getParent() : null) {
            if (SwipeNavLogic.NO_NAV_TAG.equals(view.getTag())
                    || SwipeNavLogic.BOTTOM_NAV_TAG.equals(view.getTag())) {
                return true;
            }
            if (view instanceof HorizontalScrollView
                    || view instanceof AbsSeekBar
                    || view instanceof EditText
                    || view instanceof Spinner
                    || view instanceof Button
                    || "ColorPickerView".equals(view.getClass().getSimpleName())) {
                return true;
            }
            if (view instanceof TextView && ((TextView) view).isTextSelectable()) {
                return true;
            }
            if (view == root) break;
        }
        return false;
    }

    /** أعمق View مرئي يحتوي نقطة الشاشة، أو null خارج الكل. */
    private View deepestHitView(View view, float rawX, float rawY) {
        if (view.getVisibility() != View.VISIBLE) return null;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        if (rawX < location[0]
                || rawX >= location[0] + view.getWidth()
                || rawY < location[1]
                || rawY >= location[1] + view.getHeight()) {
            return null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View childHit = deepestHitView(group.getChildAt(i), rawX, rawY);
                if (childHit != null) return childHit;
            }
        }
        return view;
    }

    /**
     * الانتقال لقسم رئيسي (نقر تبويب أو سحب): نفس أعلام القائمة السفلية. بلا انتقال نافذة نظامي
     * (0,0) حتى لا يتلاشى/ينزلق الشريط الثابت مع النافذة؛ الحركة كلها داخل الشاشة الجديدة: محتواها
     * ينزلق ويتلاشى للداخل ومؤشر شريطها (بنفس الهندسة والموضع) ينزلق من قسم المصدر. بالسحب أكمل
     * المؤشر انزلاقه أثناء الخروج فيبدأ من الهدف نفسه بلا تكرار.
     */
    protected void navigateToSection(String section, float physicalDx) {
        // خروج سحب جارٍ (خصوصاً بسرعة بطيئة): نقر تبويب
        // ثانٍ لا يسبقه ولا يبدّل وجهته؛ فعل نهاية الخروج
        // يصفّر العلم قبل استدعائه هنا فيمر وحده.
        if (swipeExitPending) return;
        String fromSection = SwipeNavLogic.sectionForActivity(getClass().getSimpleName());
        if (section == null || section.equals(fromSection)) {
            return;
        }
        Class<?> target;
        if ("focus".equals(section)) target = FocusActivity.class;
        else if ("assistant".equals(section)) {
            target = AssistantActivity.class;
        } else if ("stats".equals(section)) target = StatsActivity.class;
        else if ("tasks".equals(section)) target = MainActivity.class;
        else return;
        // المصدر دائماً لحساب إشارة دخول المحتوى؛ السحب
        // وحده يجعل مؤشر الوجهة يبدأ من الهدف لأنه أكمل
        // انزلاقه أثناء خروج محتوى المصدر.
        pendingNavFromIndex = SwipeNavLogic.indexOf(fromSection);
        pendingNavTarget = section;
        pendingNavViaSwipe = physicalDx != 0;
        pendingNavAtMs = System.currentTimeMillis();
        Intent intent = new Intent(this, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        overridePendingTransition(0, 0);
    }

    /**
     * وضع مؤشر التحديد عند موضع كسري فوراً: الحبّة تنزلق بين حدود التبويبات الفعلية (RTL/LTR من
     * مواضعها الحقيقية لا من حساب اتجاه)، وألوان التبويبات تتدرج بحسب قربها من المؤشر فلا قفزة لون
     * عند الالتزام.
     */
    private void setNavFraction(float fraction) {
        navFraction = SwipeNavLogic.clampIndicator(fraction);
        if (navIndicatorPill == null || navTabs == null || navRow == null) {
            return;
        }
        int low = (int) Math.floor(navFraction);
        int high = Math.min(navTabs.length - 1, low + 1);
        float part = navFraction - low;
        TextView lowTab = navTabs[low];
        TextView highTab = navTabs[high];
        if (lowTab.getWidth() > 0) {
            float left =
                    navRow.getLeft()
                            + lowTab.getLeft()
                            + (highTab.getLeft() - lowTab.getLeft()) * part;
            float top =
                    navRow.getTop() + lowTab.getTop() + (highTab.getTop() - lowTab.getTop()) * part;
            ViewGroup.LayoutParams lp = navIndicatorPill.getLayoutParams();
            if (lp != null && (lp.width != lowTab.getWidth() || lp.height != lowTab.getHeight())) {
                lp.width = lowTab.getWidth();
                lp.height = lowTab.getHeight();
                navIndicatorPill.setLayoutParams(lp);
            }
            navIndicatorPill.setTranslationX(left);
            navIndicatorPill.setTranslationY(top);
            navIndicatorPill.setVisibility(View.VISIBLE);
        }
        for (int i = 0; i < navTabs.length; i++) {
            float closeness = Math.max(0f, 1f - Math.abs(i - navFraction));
            int color = BackgroundLogic.mix(muted, teal, Math.round(closeness * 100f));
            if (navTabs[i].getCurrentTextColor() != color) {
                navTabs[i].setTextColor(color);
            }
            // تغيير الخط يطلب تخطيطاً: فقط عند تبدّل الحالة
            // حتى لا يدور مستمع التخطيط على نفسه.
            Typeface desired = appFont(closeness > 0.5f);
            if (navTabs[i].getTypeface() != desired) {
                navTabs[i].setTypeface(desired);
            }
            navTabs[i].setSelected(i == Math.round(navFraction));
        }
    }

    /** انزلاق المؤشر لتبويب بمدة، أو فوراً بتقليل الحركة. */
    private void animateNavFraction(final int toIndex, long durationMs) {
        if (toIndex < 0) return;
        if (navAnimator != null) {
            navAnimator.cancel();
            navAnimator = null;
        }
        long duration = SwipeNavLogic.motionDurationMs(durationMs, reducedMotion());
        if (duration <= 0 || navFraction == toIndex) {
            setNavFraction(toIndex);
            return;
        }
        final float from = navFraction;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(
                new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator animation) {
                        float p = (Float) animation.getAnimatedValue();
                        // من الموضع الكسري الحالي لا من أقرب
                        // تبويب حتى لا يقفز المؤشر عند مقاطعة.
                        setNavFraction(from + (toIndex - from) * p);
                    }
                });
        navAnimator = animator;
        animator.start();
    }

    /**
     * تنقّل سفلي بين الأقسام الأربعة. current: tasks/focus/assistant/stats. يظهر فقط في الشاشات
     * الرئيسية الأربع (0.6.17): أي شاشة فرعية تستدعيه خطأً تحصل على View مخفي بارتفاع صفر فلا شريط
     * فيها أبداً، ولا سحب تنقّل منها. الشريط يُثبَّت خارج المحتوى في setContentView، ومؤشره حبّة
     * واحدة تنزلق خلف التبويبات بين الأربع.
     */
    protected View buildBottomNav(final String current) {
        String activitySection = SwipeNavLogic.sectionForActivity(getClass().getSimpleName());
        if (activitySection == null || !activitySection.equals(current)) {
            swipeNavSection = null;
            View hidden = new View(this);
            hidden.setVisibility(View.GONE);
            hidden.setLayoutParams(
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
            return hidden;
        }
        swipeNavSection = current;
        navCurrentIndex = SwipeNavLogic.indexOf(current);
        // وصول بانتقال معلّق: المؤشر يبدأ من قسم المصدر
        // وينزلق في scheduleNavEnterTransition؛ غير ذلك
        // يستقر على تبويب القسم الحالي فوراً بلا حركة.
        boolean arriving =
                SwipeNavLogic.pendingTransitionValid(
                                pendingNavTarget,
                                current,
                                pendingNavAtMs,
                                System.currentTimeMillis())
                        && pendingNavFromIndex >= 0;
        // إعادة بناء أثناء دخول محفوظ (0.6.22): المؤشر لا
        // يقفز للهدف؛ قبل الرسم يبدأ من المصدر، وأثناء
        // الحركة يكمل من موضعه الكسري الحالي.
        boolean gateArriving = navEnterGate.isActive() && navEnterToIndex == navCurrentIndex;
        navFraction =
                arriving
                        ? (pendingNavViaSwipe ? navCurrentIndex : pendingNavFromIndex)
                        : gateArriving
                                ? (navEnterGate.isStarted()
                                        ? navFraction
                                        : navEnterIndicatorFromIndex)
                                : navCurrentIndex;
        // فاصل علوي رفيع يفصل القائمة عن المحتوى/الخلفية،
        // وحبّة المؤشر بسطح بديل وحدّ مشتق من التمييز تنزلق
        // خلف التبويبات الشفافة.
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.setBackgroundColor(surface);
        // وسم الشريط نفسه: به يُستخرج ويُثبَّت، والسحب بدءاً
        // منه للتبويبات لا للتنقل (swipeDownExcluded).
        wrap.setTag(SwipeNavLogic.BOTTOM_NAV_TAG);
        wrap.addView(divider());
        final FrameLayout navFrame = new FrameLayout(this);
        // إطار فيزيائي الاتجاه: إحداثيات الحبّة من مواضع
        // التبويبات الحقيقية، وصف التبويبات نفسه باتجاه
        // الواجهة RTL/LTR.
        navFrame.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        View pill = new View(this);
        pill.setBackground(
                roundedBorder(
                        surfaceAlt,
                        BackgroundLogic.mix(teal, border, 45),
                        DisplayLogic.RADIUS_CONTROL));
        pill.setVisibility(View.INVISIBLE);
        navFrame.addView(pill, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(layoutDir());
        nav.setPadding(dp(6), dp(5), dp(6), dp(5));
        navFrame.addView(
                nav,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        navIndicatorPill = pill;
        navRow = nav;
        navTabs = new TextView[SwipeNavLogic.SECTIONS.length];
        // إعادة وضع الحبّة عند أي تغيّر حجم (تدوير/خط/حشوة)
        // بلا قفزة: نفس الموضع الكسري على حدود جديدة.
        navFrame.addOnLayoutChangeListener(
                new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            View v,
                            int left,
                            int top,
                            int right,
                            int bottom,
                            int oldLeft,
                            int oldTop,
                            int oldRight,
                            int oldBottom) {
                        setNavFraction(navFraction);
                    }
                });
        String[] themeIcons =
                ThemeBundleLogic.bundle(UiPrefs.theme(this, dark)).navIcons;
        String[][] items = {
            {"tasks", "مهامي", themeIcons.length > 0 ? themeIcons[0] : "🏠"},
            {"focus", "التركيز", themeIcons.length > 1 ? themeIcons[1] : "🎯"},
            {"assistant", "المساعد", themeIcons.length > 2 ? themeIcons[2] : "🤖"},
            {"stats", "الإحصائيات", themeIcons.length > 3 ? themeIcons[3] : "📊"},
        };
        DisplayLogic.Settings d = display();
        for (int index = 0; index < items.length; index++) {
            final String[] item = items[index];
            boolean selected = item[0].equals(current);
            String label = d.navLabels ? item[2] + " " + t(item[1]) : item[2];
            TextView tab =
                    text(
                            label,
                            DisplayLogic.navTextSp(d.navSize),
                            selected ? teal : muted,
                            selected);
            tab.setGravity(Gravity.CENTER);
            // التفاف لسطرين بدل قصّ التسمية عند خط كبير/لغة
            // طويلة، وتصغير تلقائي محدود حتى تتسع كلمة مفردة
            // طويلة (Statistiques/İstatistikler) كاملة في ربع
            // الشاشة بدل انقسامها نصفين أعلى/أسفل.
            tab.setSingleLine(false);
            tab.setMaxLines(2);
            tab.setEllipsize(android.text.TextUtils.TruncateAt.END);
            applyTextDefaults(tab, DisplayLogic.TEXT_LABEL);
            applyLabelAutoSize(tab, DisplayLogic.navTextSp(d.navSize) * UiPrefs.fontScale(this));
            tab.setMinHeight(dp(DisplayLogic.navTabHeightDp(d.navSize)));
            int tabPadV =
                    dp(
                            DisplayLogic.labelPadVDp(
                                    6,
                                    DisplayLogic.navTextSp(d.navSize),
                                    effectiveFontScale(),
                                    lang));
            tab.setPadding(dp(2), tabPadV, dp(2), tabPadV);
            // خلفية شفافة: حبّة المؤشر المنزلقة خلف التبويب
            // هي خلفية التحديد الوحيدة فلا تومض خلفيتان.
            tab.setBackgroundColor(Color.TRANSPARENT);
            tab.setSelected(selected);
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setContentDescription(t(item[1]));
            tab.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (item[0].equals(current)) return;
                            navigateToSection(item[0], 0);
                        }
                    });
            // ارتفاع موحّد لكل التبويبات (أطول تسمية) فلا
            // يتغير ارتفاع حبّة المؤشر أثناء انزلاقها.
            LinearLayout.LayoutParams tabLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            tabLp.setMarginStart(dp(2));
            tabLp.setMarginEnd(dp(2));
            nav.addView(tab, tabLp);
            navTabs[index] = tab;
        }
        wrap.addView(navFrame);
        return wrap;
    }

    protected static String formatMinutes(int minutes) {
        // Locale الافتراضي يُضبط من لغة الواجهة في attachBaseContext.
        String code = Locale.getDefault().getLanguage();
        if (code.isEmpty()) code = "ar";
        if (minutes < 60) {
            return String.format(
                    I18n.localeFor(code),
                    I18n.translate(code, "%s دقيقة"),
                    String.valueOf(minutes));
        }
        int h = minutes / 60;
        int m = minutes % 60;
        if (m == 0) {
            return String.format(
                    I18n.localeFor(code), I18n.translate(code, "%s ساعة"), String.valueOf(h));
        }
        return String.format(
                I18n.localeFor(code),
                I18n.translate(code, "%s ساعة و%s دقيقة"),
                String.valueOf(h),
                String.valueOf(m));
    }
}
