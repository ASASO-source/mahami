package io.github.asaso.mahami;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.Map;

/**
 * درج موحّد واحد للصفحات الأربع (0.6.28): نفس الهوية (عنوان «مهامي» + شارة تجريبي + عدّادات) ونفس
 * الوجهات والعدّادات وشاراتها الناعمة وقسم سفلي ثابت (إعدادات/مزامنة/نهاري-ليلي/لغة بفواصل) في
 * «مهامي/التركيز/المساعد/الإحصائيات»، من جهة البداية RTL/LTR، بفتح/إغلاق/سحب حافة. المنطق الخالص
 * كله في DrawerLogic (عناصر/وجهات/عدّادات/هندسة/تحكيم)؛ هنا العرض واللمس والتنقّل الافتراضي فقط،
 * فلا نسخة درج ثانية تنحرف عن الأولى.
 *
 * <p>تحكيم اللمس (لا كسر لسحب أقسام/مؤقت/بثّ): - مغلقاً: التتبع من شريط حافة البداية الضيق وحده
 * (DrawerLogic.canCaptureEdge) والالتقاط عند 12dp قبل عتبة سحب الأقسام 18dp مع إلغاء نظيف للمسة
 * المحتوى؛ خارج الشريط سحب الأقسام كامل في الاتجاهين، وإن تجاوزت لمسة قطرية عتبة الأقسام دون التقاط
 * تُترك لصاحبها نهائياً. - مفتوحاً: سحب أفقي غالب نحو الإغلاق يجرّ اللوحة، والتمرير العمودي داخلها
 * لا يُمس، وضغط الخلفية يغلق، وسحب الأقسام محظور عبر isSwipeNavBlocked() الذي يوصله المضيف في
 * isSwipeNavBlocked() عنده. - المضيف يحظر الفتح كله عند قفل صارم/قفل تطبيق، أو يمنع تفعيل وجهات
 * بعينها أثناء بثّ مساعد جارٍ (canActivateItem) فيبقى الدرج للعرض والمزامنة اليدوية دون مغادرة تقطع
 * البثّ أو إعادة إنشاء تبدّل الثيم/اللغة. مؤقت تركيز غير صارم لا يتوقف بفتح الدرج ولا بمزامنة يدوية
 * منه.
 *
 * <p>بنية اللوحة (0.6.29): ترويسة + تمرير بوزن 1 للعناصر الرئيسية الستة فقط + عمود سفلي ثابت خارج
 * التمرير بسقف نحو 45٪ من اللوحة يتمرّر داخلياً عند ضيق الارتفاع، فلا يفيض السفلي أسفلها كما كان
 * داخل التمرير الواحد مع فاصل مرن معطّل. حواف اللوحة من مستمع WindowInsets على الطبقة نفسها بلا IME
 * (BaseActivity.drawerInsetsFor) لا نسخاً من حشوة جذر المحتوى المتجمدة.
 *
 * <p>الوصل في كل Activity: حقل DrawerUi واحد، attach(root) بعد setContentView وكل إعادة بناء جذر،
 * menuButton() في الترويسة، dispatchTouchEvent عبر TouchFallback إلى super، handleBackPressed() قبل
 * الرجوع العادي وبعد/قبل البحث بحسب TopSearchLogic.backAction، isSwipeNavBlocked() داخل خطّاف
 * الشاشة، onResume()/onConfigurationChanged()/detach() في نظائرها. لا يعدّل هذا الملف أي Activity
 * بنفسه.
 */
public final class DrawerUi {

    /** مضيف الدرج: كل الدوال اختيارية بقيم افتراضية آمنة. */
    public interface Host {
        /**
         * عنصر العرض الحالي لتظليله (اليوم/الوارد في «مهامي» فقط عادة)، أو null في بقية الصفحات.
         */
        default String selectedItem() {
            return null;
        }

        /**
         * حظر فتح الدرج كله الآن (قفل صارم مقفل على التطبيق/حالة لا تحتمل طبقة فوقها). قفل التطبيق
         * نفسه يفحصه DrawerUi داخلياً أيضاً.
         */
        default boolean isDrawerBlocked() {
            return false;
        }

        /**
         * هل يجوز تفعيل عنصر الآن؟ بثّ مساعد جارٍ مثلاً يمنع الوجهات المغادِرة والثيم والإعدادات
         * واللغة ويبقي المزامنة اليدوية؛ الممنوع يظهر خافتاً ويبقى الدرج مفتوحاً عند ضغطه.
         */
        default boolean canActivateItem(String item) {
            return true;
        }

        /**
         * معالجة مضيف خاصة لعنصر (اليوم/الوارد داخل قائمة «مهامي» نفسها مثلاً)؛ true تعني عولج فلا
         * تنقّل افتراضي، ويغلق الدرج بعدها (بحركة لليوم/الوارد في «مهامي»، فوراً لغيرهما).
         */
        default boolean onDrawerItem(String item) {
            return false;
        }

        /** فُتح الدرج أو فُعّل عنصر وهو محظور؛ item null لحظر الفتح نفسه. رسالة المضيف هنا. */
        default void onDrawerBlocked(String item) {}

        /**
         * نتيجة مزامنة يدوية من الدرج (بعد تحديث عدّادات/حالة الدرج داخلياً): «مهامي» تحدّث قائمتها
         * إن تغيّر شيء، وغيرها قد يتجاهلها.
         */
        default void onSyncFinished(boolean success, String message, int changedCount) {}

        /** تغيّرت حالة الفتح المستقرة (فتح/إغلاق كامل). */
        default void onDrawerStateChanged(boolean open) {}
    }

    /**
     * تمرير لمسة لصاحبها الأصلي (super.dispatchTouchEvent في الـ Activity): الدرج يسبق سحب الأقسام
     * عند الحافة وحدها ويرسل إلغاءً نظيفاً عند الالتقاط، وكل ما عداه يمر كما كان حرفياً.
     */
    public interface TouchFallback {
        boolean dispatch(MotionEvent event);
    }

    private final BaseActivity activity;
    private final String section;
    private final Host host;
    private TaskDb db;

    private FrameLayout overlay;
    private View scrim;
    private LinearLayout panel;
    private LinearLayout headerView;
    private TextView countersView;
    private TextView syncStatusView;
    private Button syncButton;
    private ScrollView drawerScroll;
    private ScrollView footerScroll;
    private LinearLayout footerColumn;

    /** آخر حواف درج بلا IME وصلت من مستمع الطبقة. */
    private DisplayLogic.Insets drawerInsets;

    /** إعادة فتح بعد تبديل ثيم (recreate) بنفس القسم وموضع تمرير رئيسي قدر الإمكان (0.6.29). */
    private static String themeReopenSection;

    private static int themeReopenScrollY;
    private int panelWidthDp;
    private float fraction;
    private boolean open;
    private ValueAnimator animator;

    private final Map<String, TextView> countBadges = new HashMap<>();
    private final Map<String, View> itemRows = new HashMap<>();
    private final Map<String, TextView> itemLabels = new HashMap<>();
    private final Map<String, TextView> itemGlyphs = new HashMap<>();

    private boolean tracking;
    private boolean engaged;
    private float downRawX;
    private float downRawY;
    private float startFraction;
    private VelocityTracker velocity;

    public DrawerUi(BaseActivity activity, String section, Host host) {
        this.activity = activity;
        this.section = section;
        this.host = host != null ? host : new Host() {};
    }

    // ---------- الإرفاق ودورة الحياة ----------

    /**
     * إرفاق طبقة الدرج فوق الشاشة كلها (decor: تغطي الشريط السفلي المثبّت كما الدرج المعتاد). حواف
     * اللوحة من مستمع WindowInsets على الطبقة نفسها بلا IME، لا من جذر المحتوى (root يبقى لتوافق
     * الوصل فقط). يُستدعى بعد setContentView وبعد كل إعادة بناء جذر (تركيز/إحصائيات): آمن التكرار،
     * يعيد الطبقة للأمام ويطلب الحواف دون تغيير كسر الفتح، ويعيد فتح الدرج بعد تبديل ثيم إن كان
     * مفتوحاً عند التبديل بنفس القسم.
     */
    public void attach(View root) {
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (!(decor instanceof ViewGroup)) return;
        if (overlay == null) buildOverlay();
        if (overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
        ((ViewGroup) decor)
                .addView(
                        overlay,
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
        WindowInsets rootInsets = decor.getRootWindowInsets();
        if (rootInsets != null) {
            applyDrawerInsets(activity.drawerInsetsFor(rootInsets));
        }
        overlay.requestApplyInsets();
        applyFraction(fraction);
        refresh();
        if (themeReopenSection != null) {
            boolean sameSection = themeReopenSection.equals(section);
            final int restoreY = themeReopenScrollY;
            themeReopenSection = null;
            themeReopenScrollY = 0;
            if (sameSection && open(false) && drawerScroll != null && restoreY > 0) {
                drawerScroll.post(
                        new Runnable() {
                            @Override
                            public void run() {
                                if (drawerScroll != null) {
                                    drawerScroll.scrollTo(0, restoreY);
                                }
                            }
                        });
            }
        }
    }

    /** عودة للمقدمة: قفل مطلوب يغلق فوراً، ثم تحديث. */
    public void onResume() {
        if (activity.isLockRequiredNow()) close(false);
        refresh();
    }

    /** تدوير/تغيّر حجم: عرض لوحة جديد وكسر فتح ثابت. */
    public void onConfigurationChanged(Configuration newConfig) {
        if (panel == null) return;
        panelWidthDp = DrawerLogic.panelWidthDp(activity.screenWidthDp());
        ViewGroup.LayoutParams lp = panel.getLayoutParams();
        if (lp != null) {
            lp.width = activity.dp(panelWidthDp);
            panel.setLayoutParams(lp);
        }
        applyFraction(fraction);
    }

    /** فكّ نهائي في onDestroy: حركة/لمس/طبقة/قاعدة. */
    public void detach() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        resetGesture();
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
        overlay = null;
        panel = null;
        scrim = null;
        drawerScroll = null;
        footerScroll = null;
        footerColumn = null;
        headerView = null;
        if (db != null) {
            db.close();
            db = null;
        }
    }

    // ---------- زر القائمة والحالة ----------

    /**
     * زر قائمة الترويسة الخفيف (48dp بلا صندوق مربع): textColor أبيض فوق تدرّج أو ink فوق سطح.
     * الطريق المضمون للدرج بجانب سحب الحافة (إيماءة رجوع النظام قد تسبق الحافة على بعض الأجهزة).
     */
    public Button menuButton(int textColor) {
        Button b = new Button(activity);
        b.setText("☰");
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setContentDescription(activity.t("فتح القائمة"));
        b.setLayoutParams(new LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        open(true);
                    }
                });
        return b;
    }

    public boolean isOpen() {
        return open;
    }

    /** مفتوح أو يُسحب أو في منتصف حركة فتح/إغلاق. */
    public boolean isVisibleOrDragging() {
        return DrawerLogic.blocksSectionSwipe(open, fraction, engaged);
    }

    /**
     * خطّاف منع سحب الأقسام: يوصله المضيف داخل isSwipeNavBlocked() عنده (مع شروطه الخاصة: تحديد
     * متعدد في «مهامي» مثلاً).
     */
    public boolean isSwipeNavBlocked() {
        return isVisibleOrDragging();
    }

    /** فتح الدرج بعد تحديث هويته وعدّاداته وحالته. */
    public boolean open(boolean animate) {
        if (overlay == null || activity.isLockRequiredNow() || host.isDrawerBlocked()) {
            if (overlay != null) host.onDrawerBlocked(null);
            return false;
        }
        refresh();
        hideKeyboard();
        boolean wasOpen = open;
        if (!wasOpen && drawerScroll != null) {
            // فتح جديد: الرئيسي من الأعلى دائماً (0.6.29)
            drawerScroll.scrollTo(0, 0);
        }
        if (overlay != null) {
            overlay.requestApplyInsets();
            overlay.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (overlay != null) {
                                overlay.requestApplyInsets();
                            }
                        }
                    });
        }
        open = true;
        animateTo(1f, animate);
        if (!wasOpen) host.onDrawerStateChanged(true);
        return true;
    }

    /** إغلاق الدرج (خلفية/رجوع/سحب/وجهة). */
    public void close(boolean animate) {
        boolean wasOpen = open;
        open = false;
        animateTo(0f, animate);
        if (wasOpen) host.onDrawerStateChanged(false);
    }

    public void toggle(boolean animate) {
        if (open || fraction > 0f) close(animate);
        else open(animate);
    }

    /**
     * زر الرجوع: درج مفتوح/يتحرك يُغلق ويُستهلك قبل مغادرة الشاشة (وترتيبه مع البحث العلوي بحسب
     * TopSearchLogic.backAction عند المنسّق).
     */
    public boolean handleBackPressed() {
        if (!open && fraction <= 0f) return false;
        close(true);
        return true;
    }

    // ---------- بناء الطبقة واللوحة ----------

    private void buildOverlay() {
        panelWidthDp = DrawerLogic.panelWidthDp(activity.screenWidthDp());

        overlay = new FrameLayout(activity);
        overlay.setLayoutDirection(activity.layoutDir());
        overlay.setVisibility(View.GONE);
        overlay.setTag(SwipeNavLogic.NO_NAV_TAG);

        scrim = new View(activity);
        scrim.setBackgroundColor(Color.BLACK);
        scrim.setAlpha(0f);
        scrim.setClickable(true);
        scrim.setFocusable(true);
        scrim.setContentDescription(activity.t("إغلاق القائمة"));
        scrim.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        close(true);
                    }
                });
        overlay.addView(
                scrim,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(activity.layoutDir());
        panel.setBackgroundColor(activity.surface);
        panel.setElevation(activity.dp(12));
        panel.setClickable(true);
        FrameLayout.LayoutParams panelLp =
                new FrameLayout.LayoutParams(
                        activity.dp(panelWidthDp), ViewGroup.LayoutParams.MATCH_PARENT);
        // جهة البداية فيزيائياً: يمين RTL ويسار LTR.
        panelLp.gravity = (activity.rtl() ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP;
        overlay.addView(panel, panelLp);

        // هوية واحدة: عنوان + شارة تجريبي + عدّادات.
        headerView = new LinearLayout(activity);
        headerView.setOrientation(LinearLayout.VERTICAL);
        headerView.setLayoutDirection(activity.layoutDir());
        headerView.setBackground(activity.headerGradient());
        headerView.setPadding(activity.dp(16), activity.dp(14), activity.dp(16), activity.dp(12));
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(activity.layoutDir());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = activity.text("مهامي", 20, Color.WHITE, true);
        title.setSingleLine(false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams betaLp = activity.lpWrap();
        betaLp.setMarginStart(activity.dp(8));
        titleRow.addView(activity.betaBadge(), betaLp);
        headerView.addView(titleRow, activity.lpMatch());
        countersView = activity.text("", 12, Color.WHITE, false);
        countersView.setSingleLine(false);
        countersView.setMaxLines(2);
        countersView.setEllipsize(TextUtils.TruncateAt.END);
        headerView.addView(countersView, activity.lpMatchTop(2));
        panel.addView(headerView, activity.lpMatch());

        // بنية 0.6.29: تمرير بوزن 1 للرئيسية الستة
        // فقط، ثم عمود سفلي ثابت خارج التمرير بسقف
        // ~45٪ من اللوحة (CappedFooterScrollView)
        // يتمرّر داخلياً عند ضيق الارتفاع وحده، فالسفلي
        // ظاهر دائماً ولا يفيض أسفل اللوحة.
        ScrollView scroll = new ScrollView(activity);
        drawerScroll = scroll;
        scroll.setLayoutDirection(activity.layoutDir());
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(activity.layoutDir());
        column.setPadding(activity.dp(8), activity.dp(8), activity.dp(8), activity.dp(8));
        for (String item : DrawerLogic.PRIMARY_ITEMS) {
            column.addView(buildItem(item), activity.lpMatch());
        }
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        footerScroll = new CappedFooterScrollView();
        footerScroll.setLayoutDirection(activity.layoutDir());
        footerColumn = new LinearLayout(activity);
        footerColumn.setOrientation(LinearLayout.VERTICAL);
        footerColumn.setLayoutDirection(activity.layoutDir());
        footerColumn.setPadding(activity.dp(8), 0, activity.dp(8), activity.dp(8));
        for (String item : DrawerLogic.FOOTER_ITEMS) {
            if (DrawerLogic.dividerBefore(item)) {
                LinearLayout.LayoutParams dividerLp = activity.lpMatch();
                dividerLp.setMargins(
                        activity.dp(8), activity.dp(4), activity.dp(8), activity.dp(4));
                footerColumn.addView(activity.divider(), dividerLp);
            }
            footerColumn.addView(buildItem(item), activity.lpMatch());
            if (DrawerLogic.ITEM_SYNC.equals(item)) {
                // حالة مضغوطة (0.6.29): سطر واحد مقصوص
                // وزر مزامنة صغير في صفها، لا زر ضخم
                // أسفلها يطيل القسم السفلي.
                LinearLayout syncRow = new LinearLayout(activity);
                syncRow.setOrientation(LinearLayout.HORIZONTAL);
                syncRow.setLayoutDirection(activity.layoutDir());
                syncRow.setGravity(Gravity.CENTER_VERTICAL);
                syncRow.setMinimumHeight(activity.dp(48));
                syncStatusView = activity.text("", 12.5f, activity.muted, false);
                syncStatusView.setSingleLine(true);
                syncStatusView.setMaxLines(1);
                syncStatusView.setEllipsize(TextUtils.TruncateAt.END);
                syncRow.addView(
                        syncStatusView,
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                syncButton = activity.smallButton("مزامنة الآن", activity.teal);
                syncButton.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                manualSync();
                            }
                        });
                LinearLayout.LayoutParams syncBtnLp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, activity.dp(48));
                syncBtnLp.setMarginStart(activity.dp(8));
                syncRow.addView(syncButton, syncBtnLp);
                LinearLayout.LayoutParams syncRowLp = activity.lpMatch();
                syncRowLp.setMarginStart(activity.dp(52));
                syncRowLp.setMarginEnd(activity.dp(12));
                footerColumn.addView(syncRow, syncRowLp);
            }
        }
        footerScroll.addView(
                footerColumn,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(
                footerScroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // حواف اللوحة بلا IME من الطبقة نفسها: تحديث
        // عند تغيّر حواف النظام ولو الدرج مفتوح، ولا
        // نسخ لحشوة جذر محتوى تشمل لوحة المفاتيح.
        overlay.setOnApplyWindowInsetsListener(
                new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                        applyDrawerInsets(activity.drawerInsetsFor(insets));
                        return insets;
                    }
                });
        overlay.requestApplyInsets();
    }

    /**
     * تمرير القسم السفلي بسقف DrawerLogic.footerCapDp (~45٪ اللوحة مع حجز منفذ رئيسي): محتواه
     * كاملاً إن اتسع، وإلا منفذ مسقوف يتمرّر داخلياً فلا يخنق الرئيسي ولا يفيض أسفل اللوحة (أفقي/خط
     * كبير). القياس من مواصفة ارتفاع اللوحة نفسها فلا قفزة تخطيط بعد أول رسم.
     */
    private final class CappedFooterScrollView extends ScrollView {
        CappedFooterScrollView() {
            super(activity);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int panelPx =
                    mode == MeasureSpec.UNSPECIFIED ? 0 : MeasureSpec.getSize(heightMeasureSpec);
            if (panelPx > 0) {
                float density = activity.getResources().getDisplayMetrics().density;
                // مواصفة القياس هنا المتاح بعد الترويسة؛
                // ارتفاع اللوحة الحقيقي من الشاشة (لوحة
                // بكامل الارتفاع) مع حجز منفذ رئيسي من
                // المتاح نفسه لنوافذ متعددة أضيق.
                int panelDp =
                        Math.round(
                                activity.getResources().getDisplayMetrics().heightPixels / density);
                int headerDp =
                        headerView == null
                                ? 0
                                : Math.round(headerView.getMeasuredHeight() / density);
                int capPx = Math.round(DrawerLogic.footerCapDp(panelDp, headerDp) * density);
                int reservePx =
                        Math.min(activity.dp(DrawerLogic.PRIMARY_MIN_VIEWPORT_DP), panelPx / 3);
                capPx = Math.min(capPx, Math.max(0, panelPx - reservePx));
                heightMeasureSpec =
                        MeasureSpec.makeMeasureSpec(Math.max(0, capPx), MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    /**
     * تطبيق حواف بلا IME: علوي الترويسة = حالة/قصّة + هامش علوي + تنفّسها، وسفلي اللوحة =
     * تنقّل/قصّة + هامش سفلي، وجانب البداية من حوافه. تُحفظ آخر قيمة فتُعاد عند الإرفاق/الفتح بلا
     * تجمّد.
     */
    private void applyDrawerInsets(DisplayLogic.Insets insets) {
        if (insets == null || panel == null) return;
        drawerInsets = insets;
        int sideInset = activity.rtl() ? insets.right : insets.left;
        panel.setPadding(
                activity.rtl() ? 0 : sideInset, 0, activity.rtl() ? sideInset : 0, insets.bottom);
        if (headerView != null) {
            headerView.setPadding(
                    activity.dp(16),
                    insets.top + activity.dp(14),
                    activity.dp(16),
                    activity.dp(12));
        }
    }

    /**
     * صف عنصر واحد: رمز/أيقونة تصنيف + تسمية + شارة عدّاد. تناسق تلقائي (0.6.32): أيقونة وعرض رمز
     * وحشوة عمودية تكبر بحدّ مع الخط الفعّال، وتسمية موزونة بسطرين ونقاط مع اسم كامل وصفاً، وشارة
     * بعرض أدنى ثابت الشكل؛ فلا يدخل نص/شكل في إطار الصف المحدد بأي خط/لغة.
     */
    private View buildItem(final String item) {
        int index = DrawerLogic.indexOf(item);
        float scale = activity.effectiveFontScale();
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(activity.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(activity.dp(DrawerLogic.isFooterItem(item) ? 48 : 52));
        int padV =
                activity.dp(
                        CategoryIconLogic.textClearanceVDp(
                                CategoryIconLogic.CHIP_TEXT_SP, scale, activity.lang));
        row.setPaddingRelative(activity.dp(12), padV, activity.dp(12), padV);
        row.setClickable(true);
        row.setFocusable(true);

        if (DrawerLogic.ITEM_PROJECTS.equals(item) || DrawerLogic.ITEM_FILTERS.equals(item)) {
            CategoryIconView icon = new CategoryIconView(activity);
            boolean projects = DrawerLogic.ITEM_PROJECTS.equals(item);
            icon.setStyle(
                    CategoryIconLogic.resolve(
                            projects
                                    ? CategoryIconLogic.KIND_PROJECT
                                    : CategoryIconLogic.KIND_CATEGORY,
                            projects ? "المشاريع" : "فلاتر ذكية",
                            AgentStore.iconStyles(activity)),
                    activity.surface);
            icon.setIconKey(projects ? CategoryIconLogic.ICON_FOLDER : CategoryIconLogic.ICON_IDEA);
            icon.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
            int iconDp = CategoryIconLogic.rowIconDp(32, scale);
            LinearLayout.LayoutParams iconLp =
                    new LinearLayout.LayoutParams(activity.dp(iconDp), activity.dp(iconDp));
            iconLp.setMarginStart(activity.dp(4));
            iconLp.setMarginEnd(activity.dp(4));
            row.addView(icon, iconLp);
        } else {
            TextView glyph = activity.text(DrawerLogic.GLYPHS[index], 18, activity.ink, false);
            glyph.setGravity(Gravity.CENTER);
            glyph.setSingleLine(true);
            // عرض خانة الرمز يكبر مع الخط حتى لا يُقصّ
            // الرمز أو يلتصق بالتسمية عند خط نظام كبير
            row.addView(
                    glyph,
                    new LinearLayout.LayoutParams(
                            activity.dp(CategoryIconLogic.rowIconDp(40, scale)),
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            itemGlyphs.put(item, glyph);
        }

        TextView label = activity.text(DrawerLogic.LABEL_KEYS[index], 15.5f, activity.ink, false);
        label.setSingleLine(false);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.setMarginStart(activity.dp(4));
        row.addView(label, labelLp);
        itemLabels.put(item, label);

        if (DrawerLogic.countFor(item, new DrawerLogic.Counts()) >= 0) {
            // شارة ناعمة: صبغة لون العنصر فوق السطح
            // وحدّ مشتق منه (BaseActivity.badge)، صفرها
            // خافت وسقفها 99+ فلا تزاحم التسمية.
            TextView badge = activity.badge("0", itemAccent(item));
            // عرض أدنى يكبر بحدّ مع الخط: شارة «99+» تبقى
            // داخل إطارها ولا تسحق التسمية الموزونة
            badge.setMinWidth(activity.dp(CategoryIconLogic.rowIconDp(28, scale)));
            LinearLayout.LayoutParams badgeLp = activity.lpWrap();
            badgeLp.setMarginStart(activity.dp(8));
            row.addView(badge, badgeLp);
            countBadges.put(item, badge);
        }
        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        activate(item);
                    }
                });
        itemRows.put(item, row);
        return row;
    }

    /** لون شارة/تمييز عنصر من لوحة الثيم الحالي. */
    private int itemAccent(String item) {
        if (DrawerLogic.ITEM_TODAY.equals(item)) {
            return activity.teal;
        }
        if (DrawerLogic.ITEM_INBOX.equals(item)) {
            return activity.indigo;
        }
        if (DrawerLogic.ITEM_PROJECTS.equals(item)) {
            return activity.blue;
        }
        if (DrawerLogic.ITEM_CALENDAR.equals(item)) {
            return activity.blue;
        }
        if (DrawerLogic.ITEM_FILTERS.equals(item)) {
            return activity.indigo;
        }
        if (DrawerLogic.ITEM_TRASH.equals(item)) {
            return activity.red;
        }
        return activity.teal;
    }

    // ---------- تحديث الهوية والعدّادات والحالة ----------

    /**
     * تحديث واحد للهوية والعدّادات وحالة المزامنة وتمييز العرض الحالي وإتاحة العناصر: استعلام مهام
     * واحد + فلاتر ذكية، بنفس أرقام «مهامي» حرفياً في الصفحات الأربع. يُستدعى عند الفتح والعودة
     * للمقدمة وبعد مزامنة يدوية، ويستطيع المضيف استدعاءه بعد تغيير بياناته.
     */
    public void refresh() {
        if (overlay == null) return;
        if (db == null) db = new TaskDb(activity);
        String today = MainTaskFormat.todayString(System.currentTimeMillis());
        DrawerLogic.Counts counts = db.drawerCounts(today);
        counts.filters =
                SmartFilters.builtInFilters().size() + AgentStore.userFilters(activity).size();
        String counters = MainTaskFormat.countersText(db.counts(today), activity.lang);
        boolean showStatus = activity.display().statusLine;
        if (countersView != null) {
            countersView.setText(counters);
            countersView.setContentDescription(counters);
            countersView.setVisibility(
                    showStatus && !counters.isEmpty() ? View.VISIBLE : View.GONE);
        }
        String sync = syncStatusText();
        if (syncStatusView != null) {
            syncStatusView.setText(sync);
            syncStatusView.setContentDescription(sync);
            syncStatusView.setVisibility(showStatus && !sync.isEmpty() ? View.VISIBLE : View.GONE);
        }
        String selected = host.selectedItem();
        for (String item : DrawerLogic.ITEMS) {
            int count = DrawerLogic.countFor(item, counts);
            TextView badge = countBadges.get(item);
            if (badge != null && count >= 0) {
                badge.setText(DrawerLogic.badgeText(count));
                badge.setAlpha(DrawerLogic.badgeMuted(count) ? 0.62f : 1f);
            }
            View row = itemRows.get(item);
            TextView label = itemLabels.get(item);
            TextView glyph = itemGlyphs.get(item);
            if (row == null || label == null) continue;
            boolean isSelected = item.equals(selected);
            boolean enabled = host.canActivateItem(item);
            row.setBackground(
                    isSelected
                            ? activity.rounded(
                                    BackgroundLogic.tintOn(activity.teal, activity.surface),
                                    DisplayLogic.RADIUS_CONTROL)
                            : null);
            row.setAlpha(enabled ? 1f : 0.45f);
            label.setTextColor(isSelected ? activity.teal : activity.ink);
            label.setTypeface(activity.appFont(isSelected));
            String labelKey = DrawerLogic.labelKey(item);
            if (DrawerLogic.ITEM_THEME.equals(item)) {
                labelKey = activity.dark ? "التبديل إلى الوضع النهاري" : "التبديل إلى الوضع الليلي";
                label.setText(activity.t(labelKey));
                if (glyph != null) {
                    glyph.setText(activity.dark ? "☀️" : "🌙");
                }
            }
            if (DrawerLogic.ITEM_LANGUAGE.equals(item)) {
                // «اللغة: الاسم • رمز» بالوضع الحالي
                label.setText(LanguagePickerUi.drawerLabel(activity));
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
            }
            String description =
                    DrawerLogic.ITEM_LANGUAGE.equals(item)
                            ? LanguagePickerUi.drawerLabel(activity)
                            : activity.t(labelKey);
            if (count >= 0) {
                description = description + " (" + count + ")";
            }
            row.setContentDescription(description);
            row.setTooltipText(description);
            row.setSelected(isSelected);
        }
        if (syncButton != null && syncButton.isEnabled()) {
            syncButton.setAlpha(host.canActivateItem(DrawerLogic.ITEM_SYNC) ? 1f : 0.45f);
        }
    }

    /** نص حالة المزامنة نفسه في «مهامي» (0.6.27). */
    private String syncStatusText() {
        StringBuilder sb = new StringBuilder();
        if (SyncManager.isLinked(activity)) {
            sb.append(activity.t("المزامنة مربوطة"));
            long last = AppPrefs.lastSyncAt(activity);
            sb.append(" • ")
                    .append(
                            last > 0
                                    ? activity.t("مزامنة")
                                            + " "
                                            + MainTaskFormat.relativeTime(
                                                    last, System.currentTimeMillis(), activity.lang)
                                    : activity.t("بلا مزامنة بعد"));
            if (AppPrefs.syncPending(activity)) {
                sb.append(" • ").append(activity.t("بانتظار الرفع"));
            }
            String error = AppPrefs.lastSyncError(activity);
            if (error != null && !error.trim().isEmpty()) {
                String shortError = error.trim();
                if (shortError.length() > 40) {
                    shortError = shortError.substring(0, 40) + "…";
                }
                sb.append(" • ").append(I18n.tf(activity, "خطأ: %s", shortError));
            }
        } else {
            sb.append(activity.t("مزامنة المهام غير مربوطة — اضغط 🔗"));
        }
        return sb.toString();
    }

    // ---------- تفعيل العناصر والتنقّل الافتراضي ----------

    private void activate(String item) {
        if (!host.canActivateItem(item)) {
            host.onDrawerBlocked(item);
            return;
        }
        if (host.onDrawerItem(item)) {
            boolean sameList =
                    DrawerLogic.SECTION_TASKS.equals(section)
                            && (DrawerLogic.ITEM_TODAY.equals(item)
                                    || DrawerLogic.ITEM_INBOX.equals(item));
            close(sameList);
            return;
        }
        if (DrawerLogic.ITEM_THEME.equals(item)) {
            // ثيم يعيد إنشاء الشاشة: احفظ فتح الدرج
            // وموضع تمريره الرئيسي ليعاد فتحه في مكانه
            // قدر الإمكان بدل إغلاق خاطئ (0.6.29).
            if (open || fraction > 0f) {
                themeReopenSection = section;
                themeReopenScrollY = drawerScroll == null ? 0 : drawerScroll.getScrollY();
            }
            AppPrefs.setDark(activity, !activity.dark);
            activity.recreate();
            return;
        }
        close(false);
        if (DrawerLogic.ITEM_LANGUAGE.equals(item)) {
            // أغلق الدرج ثم افتح منتقي اللغة المشترك
            // نفسه الذي تستدعيه الإعدادات (0.6.29).
            LanguagePickerUi.show(activity);
        } else if (DrawerLogic.ITEM_TODAY.equals(item) || DrawerLogic.ITEM_INBOX.equals(item)) {
            // عرض داخل قائمة «مهامي»: من صفحة أخرى
            // يُطلب بـ extra يقرأه MainActivity بعد
            // فحص القفل (DrawerLogic.mainLaunchItem).
            Intent intent = new Intent(activity, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(DrawerLogic.EXTRA_DRAWER_ITEM, item);
            activity.startActivity(intent);
        } else if (DrawerLogic.organizeTabFor(item) >= 0) {
            Intent intent = new Intent(activity, OrganizeActivity.class);
            intent.putExtra(DrawerLogic.EXTRA_ORGANIZE_TAB, DrawerLogic.organizeTabFor(item));
            if (DrawerLogic.ITEM_PROJECTS.equals(item)) {
                intent.putExtra(DrawerLogic.EXTRA_ORGANIZE_BY_PROJECT, true);
            }
            activity.startActivity(intent);
        } else if (DrawerLogic.ITEM_CALENDAR.equals(item)) {
            activity.startActivity(new Intent(activity, CalendarActivity.class));
        } else if (DrawerLogic.ITEM_SYNC.equals(item)) {
            activity.startActivity(new Intent(activity, SyncActivity.class));
        } else if (DrawerLogic.ITEM_SETTINGS.equals(item)) {
            activity.startActivity(new Intent(activity, SettingsActivity.class));
        }
    }

    /**
     * مزامنة يدوية من الدرج: مربوطة تُزامن فوراً بمسار شاشة المزامنة نفسه دون إغلاق الدرج (حالة
     * وعدّادات تتحدث في مكانها)، وغير مربوطة تفتح شاشة المزامنة للربط. محظورة المضيف لا تبدأ.
     */
    private void manualSync() {
        if (!host.canActivateItem(DrawerLogic.ITEM_SYNC)) {
            host.onDrawerBlocked(DrawerLogic.ITEM_SYNC);
            return;
        }
        if (!SyncManager.isLinked(activity)) {
            close(false);
            activity.startActivity(new Intent(activity, SyncActivity.class));
            return;
        }
        if (syncButton != null) {
            syncButton.setEnabled(false);
            syncButton.setText(activity.t("جارٍ المزامنة…"));
        }
        SyncManager.syncManualAsync(
                activity,
                new SyncManager.Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changedCount) {
                        if (overlay == null || activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }
                        if (syncButton != null) {
                            syncButton.setEnabled(true);
                            syncButton.setText(activity.t("مزامنة الآن"));
                        }
                        refresh();
                        host.onSyncFinished(success, message, changedCount);
                        if (message != null && !message.trim().isEmpty()) {
                            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }

    // ---------- الحركة وكسر الفتح ----------

    private void animateTo(float target, boolean animate) {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        long duration =
                SwipeNavLogic.motionDurationMs(DrawerLogic.ANIMATION_MS, activity.reducedMotion());
        if (!animate || duration <= 0 || fraction == target || overlay == null) {
            applyFraction(target);
            return;
        }
        ValueAnimator valueAnimator = ValueAnimator.ofFloat(fraction, target);
        valueAnimator.setDuration(duration);
        valueAnimator.setInterpolator(new DecelerateInterpolator());
        valueAnimator.addUpdateListener(
                new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator animation) {
                        applyFraction((Float) animation.getAnimatedValue());
                    }
                });
        animator = valueAnimator;
        valueAnimator.start();
    }

    /**
     * تطبيق كسر الفتح: إزاحة اللوحة من حافة البداية، تعتيم الخلفية، وإخفاء الطبقة عند الإغلاق
     * الكامل. حواف اللوحة وحدها في applyDrawerInsets من مستمع الطبقة بلا IME، لا من جذر المحتوى.
     */
    private void applyFraction(float newFraction) {
        fraction = DrawerLogic.clampFraction(newFraction);
        if (overlay == null || panel == null) return;
        overlay.setVisibility(fraction > 0f ? View.VISIBLE : View.GONE);
        float density = activity.getResources().getDisplayMetrics().density;
        panel.setTranslationX(
                DrawerLogic.translationDp(fraction, panelWidthDp, activity.rtl()) * density);
        if (scrim != null) {
            scrim.setAlpha(DrawerLogic.scrimAlpha(fraction));
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm =
                (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && overlay != null && overlay.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
        }
    }

    // ---------- لمس الحافة والإغلاق ----------

    /**
     * توزيع لمسة الشاشة: الدرج يسبق سحب الأقسام عند حافة البداية وحدها أو وهو مفتوح، وكل لمسة أخرى
     * تمر إلى fallback كما كانت (أقسام/بطاقة/مؤقت/ بثّ/تمرير). عند الالتقاط يُرسل ACTION_CANCEL
     * نظيف عبر fallback فيعود أي سحب بدأ عند الحافة لوضعه بلا نقرة ولا تنقّل.
     */
    public boolean dispatchTouchEvent(MotionEvent event, TouchFallback fallback) {
        if (overlay == null
                || fallback == null
                || activity.isLockRequiredNow()
                || (!open && fraction <= 0f && host.isDrawerBlocked())) {
            return fallback != null && fallback.dispatch(event);
        }
        float density = activity.getResources().getDisplayMetrics().density;
        float widthDp = activity.getWindow().getDecorView().getWidth() / density;
        if (widthDp <= 0) widthDp = activity.screenWidthDp();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                {
                    resetGesture();
                    if (event.getPointerCount() != 1) {
                        return fallback.dispatch(event);
                    }
                    float xDp = event.getRawX() / density;
                    boolean start =
                            open
                                    || fraction > 0f
                                    || DrawerLogic.canCaptureEdge(
                                            section,
                                            xDp,
                                            widthDp,
                                            activity.rtl(),
                                            host.isDrawerBlocked());
                    if (!start) return fallback.dispatch(event);
                    tracking = true;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startFraction = fraction;
                    velocity = VelocityTracker.obtain();
                    velocity.addMovement(event);
                    return fallback.dispatch(event);
                }
            case MotionEvent.ACTION_POINTER_DOWN:
                {
                    boolean wasEngaged = engaged;
                    if (wasEngaged) settleAfterDrag(0f);
                    resetGesture();
                    return wasEngaged || fallback.dispatch(event);
                }
            case MotionEvent.ACTION_MOVE:
                {
                    if (!tracking) return fallback.dispatch(event);
                    if (velocity != null) {
                        velocity.addMovement(event);
                    }
                    float dxDp = (event.getRawX() - downRawX) / density;
                    float dyDp = (event.getRawY() - downRawY) / density;
                    if (!engaged) {
                        boolean engage =
                                open
                                        ? DrawerLogic.shouldEngageClose(dxDp, dyDp, activity.rtl())
                                        : DrawerLogic.shouldEngageOpen(dxDp, dyDp, activity.rtl());
                        if (!engage) {
                            if (DrawerLogic.shouldAbandonEdgeTracking(dxDp, dyDp, activity.rtl())) {
                                // ليست سحب درج: اللمسة تبقى
                                // لصاحبها (قسم/بطاقة/تمرير)
                                // بلا سرقة متأخرة.
                                resetGesture();
                            }
                            return fallback.dispatch(event);
                        }
                        engaged = true;
                        if (animator != null) {
                            animator.cancel();
                            animator = null;
                        }
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        fallback.dispatch(cancel);
                        cancel.recycle();
                        if (!open) {
                            // سحب فتح بدأ: هوية/عدّادات حديثة،
                            // رئيسي من الأعلى، ولوحة مفاتيح
                            // مخفية تحت اللوحة.
                            refresh();
                            if (drawerScroll != null) {
                                drawerScroll.scrollTo(0, 0);
                            }
                            if (overlay != null) {
                                overlay.requestApplyInsets();
                            }
                            hideKeyboard();
                        }
                    }
                    applyFraction(
                            DrawerLogic.fractionForDrag(
                                    startFraction, dxDp, panelWidthDp, activity.rtl()));
                    return true;
                }
            case MotionEvent.ACTION_UP:
                {
                    if (!tracking) return fallback.dispatch(event);
                    boolean wasEngaged = engaged;
                    float velocityTowardOpen = 0f;
                    if (wasEngaged && velocity != null) {
                        velocity.addMovement(event);
                        velocity.computeCurrentVelocity(1000);
                        velocityTowardOpen =
                                DrawerLogic.openSign(activity.rtl())
                                        * velocity.getXVelocity()
                                        / density;
                    }
                    resetGesture();
                    if (!wasEngaged) {
                        return fallback.dispatch(event);
                    }
                    settleAfterDrag(velocityTowardOpen);
                    return true;
                }
            case MotionEvent.ACTION_CANCEL:
                {
                    boolean wasEngaged = engaged;
                    resetGesture();
                    if (!wasEngaged) {
                        return fallback.dispatch(event);
                    }
                    settleAfterDrag(0f);
                    return true;
                }
            default:
                return fallback.dispatch(event);
        }
    }

    private void resetGesture() {
        tracking = false;
        engaged = false;
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private void settleAfterDrag(float velocityTowardOpenDps) {
        // حظر ظهر أثناء السحب (قفل صارم/تطبيق) لا يترك
        // اللوحة معلّقة في المنتصف: إغلاق حتمي.
        if (DrawerLogic.settleOpen(fraction, velocityTowardOpenDps)
                && !activity.isLockRequiredNow()
                && !host.isDrawerBlocked()) {
            open(true);
        } else {
            close(true);
        }
    }
}
