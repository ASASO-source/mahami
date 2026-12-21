package io.github.asaso.mahami;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * معالج إعداد أول مرة: خطوات اختيارية كلها قابلة للتخطي، بحالة حية لكل خطوة (تم ✓ / لاحقاً). عند
 * الإنهاء أو تخطي الكل يُحفظ onboardingDone ونعود للرئيسية. قابل لإعادة الفتح من الإعدادات (extra
 * "reopen") دون تصفير شيء.
 */
public class OnboardingActivity extends BaseActivity {

    private static final int REQUEST_NOTIFICATIONS = 301;
    private static final int STEP_COUNT = 7;

    private int step = 0;
    private boolean reopen = false;
    private boolean welcomeSeen = false;
    private boolean widgetSeen = false;
    private LinearLayout content;

    /**
     * ثبات التمرير (6.12-beta): خطوة جديدة تبدأ من الأعلى قصداً، والعودة لنفس الخطوة من شاشة فرعية
     * أو بعد إذن تحفظ الموضع والمرساة؛ تغيير اللغة (recreate) يحفظه عبر Bundle. كان المحتوى يُستبدل
     * والتمرير يبقى حيث كان فيبدأ كل خطوة من منتصفها.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private boolean resumedOnce = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        reopen = getIntent() != null && getIntent().getBooleanExtra("reopen", false);
        if (savedInstanceState != null) {
            step = savedInstanceState.getInt("step", 0);
            welcomeSeen = savedInstanceState.getBoolean("welcomeSeen", false);
            widgetSeen = savedInstanceState.getBoolean("widgetSeen", false);
        }
        scrollKeeper.restoreState(savedInstanceState, "onboardingScroll");
        setContentView(buildUi());
        // استعادة محفوظة (لغة/إعادة إنشاء): نفس الخطوة وموضعها
        showStep(scrollKeeper.hasSaved());
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("step", step);
        outState.putBoolean("welcomeSeen", welcomeSeen);
        outState.putBoolean("widgetSeen", widgetSeen);
        scrollKeeper.saveState(outState, "onboardingScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        // العودة من شاشة خطوة (مزامنة/حظر/مساعد/إعدادات):
        // حدّث الحالة في مكانها بموضع محفوظ. أول ظهور بعد
        // onCreate محتواه طازج فلا إعادة بناء ولا وميض.
        if (!resumedOnce) {
            resumedOnce = true;
        } else if (content != null) {
            showStep(true);
        }
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(layoutDir());
        content.setGravity(Gravity.TOP);
        content.setPadding(dp(16), dp(12), dp(16), dp(32));
        scroll.addView(
                content,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scrollKeeper.attach(scroll, content);
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // شريط التنقل بين الخطوات
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(layoutDir());
        nav.setBackgroundColor(surface);
        nav.setPadding(dp(8), dp(6), dp(8), dp(6));

        Button prev = oneLine(secondaryButton("السابق", muted));
        prev.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (step > 0) {
                            step--;
                            showStep(false);
                        }
                    }
                });
        nav.addView(prev, weightLp());

        Button skip = oneLine(secondaryButton("تخطي", muted));
        skip.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        advance();
                    }
                });
        nav.addView(skip, weightLp());

        Button next = oneLine(primaryButton("التالي"));
        next.setId(1001);
        next.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        advance();
                    }
                });
        nav.addView(next, weightLp());

        root.addView(nav, lpMatch());
        applyInsets(root);
        return root;
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        return lp;
    }

    private void advance() {
        if (step == 0) welcomeSeen = true;
        if (step >= STEP_COUNT - 1) {
            finishWizard();
        } else {
            step++;
            showStep(false);
        }
    }

    private void finishWizard() {
        AppPrefs.setOnboardingDone(this, true);
        if (reopen) {
            finish();
        } else {
            Intent main = new Intent(this, MainActivity.class);
            main.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(main);
            finish();
        }
    }

    /**
     * عرض الخطوة الحالية. preservePosition=true عند تحديث نفس الخطوة (عودة/إذن/حالة) فيبقى الموضع
     * والمرساة؛ وfalse عند الانتقال لخطوة جديدة فتبدأ من الأعلى.
     */
    private void showStep(boolean preservePosition) {
        scrollKeeper.beginRebuild(content);
        content.removeAllViews();

        // رأس: العنوان + تخطي الكل + التقدم
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = oneLine(text("معالج الإعداد", 21, ink, true));
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button skipAll = smallButton(reopen ? "إغلاق" : "تخطي الكل", muted);
        skipAll.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finishWizard();
                    }
                });
        header.addView(skipAll, lpWrap());
        content.addView(header, lpMatch());

        TextView progress =
                oneLine(
                        text(
                                I18n.tf(this, "خطوة %s من %s", step + 1, STEP_COUNT)
                                        + "  "
                                        + progressDots(),
                                12.5f,
                                muted,
                                false));
        content.addView(progress, lpMatchTop(4));

        content.addView(
                infoNote(
                        "الإعداد الأول",
                        "كل الخطوات اختيارية.",
                        "كل الخطوات اختيارية وتُكمل لاحقاً من الإعدادات. «تم» = جاهزة فعلاً،"
                            + " و«لاحقاً» = لم تُفعَّل بعد."),
                lpMatchTop(6));

        switch (step) {
            case 0:
                stepWelcome();
                break;
            case 1:
                stepDrive();
                break;
            case 2:
                stepNotifications();
                break;
            case 3:
                stepBlock();
                break;
            case 4:
                stepAiKey();
                break;
            case 5:
                stepWidget();
                break;
            default:
                stepLock();
                break;
        }

        // تحديث نص زر التالي في آخر خطوة
        View root = content.getRootView();
        Button next = root == null ? null : (Button) root.findViewById(1001);
        if (next != null) {
            next.setText(t(step >= STEP_COUNT - 1 ? "إنهاء" : "التالي"));
        }
        scrollKeeper.endRebuild(!preservePosition, false);
    }

    private String progressDots() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < STEP_COUNT; i++) {
            if (i > 0) sb.append(' ');
            sb.append(i == step ? "●" : "○");
        }
        return sb.toString();
    }

    /** بطاقة خطوة: عنوان + حالة (تم/لاحقاً) + شرح. يعيد البطاقة لإضافة أزرار. */
    private LinearLayout stepCard(String title, boolean done, String statusText, String body) {
        LinearLayout card = card();
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(layoutDir());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        // شرح الخطوة الكامل خلف (!) بجانب عنوانها (0.6.36)
        titleRow.addView(infoButton(title, body));
        titleRow.addView(
                oneLine(text(title, 16, ink, true)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chip = badge(done ? "تم ✓" : "لاحقاً", done ? teal : amber);
        titleRow.addView(chip, lpWrap());
        card.addView(titleRow, lpMatch());

        if (statusText != null && !statusText.isEmpty()) {
            card.addView(oneLine(text(statusText, 14, done ? teal : muted, false)), lpMatchTop(6));
        }

        content.addView(card, lpMatchTop(10));
        return card;
    }

    /** تسمية سطر واحد مع قصّ … بدل كسر النص وتضخيم الارتفاع. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private Button actionButton(LinearLayout card, String label, View.OnClickListener listener) {
        Button b = primaryButton(label);
        b.setOnClickListener(listener);
        card.addView(b, lpMatchTop(10));
        return b;
    }

    // ---------- الخطوات ----------

    private void stepWelcome() {
        LinearLayout card =
                stepCard(
                        "أهلاً بك في «مهامي»",
                        true,
                        "مهامك وتركيزك ومساعدك في مكان واحد",
                        "«مهامي» تطبيق مهام عربي يعمل على جهازك: مهام بمواعيد وتذكيرات وتكرار"
                            + " وخطوات فرعية ومشاريع ومرفقات، عادات وخطة يومية، مؤقّت بومودورو مع"
                            + " حظر اختياري للتطبيقات المشتّتة، ومساعد ذكي.\n\n"
                            + "بياناتك محلية على جهازك أصلاً؛ ومزامنة مهامك عبر ملف في Google Drive"
                            + " الخاص بك إن رغبت. هذا المعالج يجهّز الاختيارات المهمة في دقائق، وكل"
                            + " خطوة قابلة للتخطي.");
        // اختيار لغة الواجهة من بداية المعالج (6.4-beta): أسماء أصلية،
        // تطبيق فوري بإعادة الإنشاء مع بقاء خطوة المعالج محفوظة.
        card.addView(oneLine(text("اللغة", 15, ink, true)), lpMatchTop(12));
        boolean sysSelected = I18n.SYSTEM.equals(AppPrefs.languageMode(this));
        Button sysBtn =
                oneLine(
                        sysSelected
                                ? primaryButton("حسب لغة الهاتف")
                                : secondaryButton("حسب لغة الهاتف", ink));
        if (sysSelected) sysBtn.setText("✓ " + sysBtn.getText());
        sysBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!I18n.SYSTEM.equals(AppPrefs.languageMode(OnboardingActivity.this))) {
                            AppPrefs.setLanguage(OnboardingActivity.this, I18n.SYSTEM);
                            applyLanguageChange();
                        }
                    }
                });
        card.addView(sysBtn, lpMatchTop(8));
        for (int rowStart = 0; rowStart < I18n.LANGUAGES.length; rowStart += 3) {
            LinearLayout langRow = new LinearLayout(this);
            langRow.setOrientation(LinearLayout.HORIZONTAL);
            langRow.setLayoutDirection(layoutDir());
            for (int i = rowStart; i < Math.min(rowStart + 3, I18n.LANGUAGES.length); i++) {
                final String code = I18n.LANGUAGES[i];
                boolean selected = code.equals(AppPrefs.languageMode(this));
                Button langBtn =
                        oneLine(
                                selected
                                        ? primaryButton(I18n.NATIVE_NAMES[i])
                                        : secondaryButton(I18n.NATIVE_NAMES[i], ink));
                if (selected) langBtn.setText("✓ " + langBtn.getText());
                langBtn.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (!code.equals(AppPrefs.languageMode(OnboardingActivity.this))) {
                                    AppPrefs.setLanguage(OnboardingActivity.this, code);
                                    applyLanguageChange();
                                }
                            }
                        });
                LinearLayout.LayoutParams lp = weightLp();
                langRow.addView(langBtn, lp);
            }
            card.addView(langRow, lpMatchTop(8));
        }

        Button help = secondaryButton("مساعدة وحول", teal);
        help.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(OnboardingActivity.this, HelpActivity.class));
                    }
                });
        card.addView(help, lpMatchTop(10));
    }

    private void stepDrive() {
        boolean linked = SyncManager.isLinked(this);
        LinearLayout card =
                stepCard(
                        "مزامنة المهام عبر Drive",
                        linked,
                        linked
                                ? I18n.tf(this, "مربوط: %s", SyncManager.linkedFileName(this))
                                : "غير مربوط بعد",
                        I18n.tf(
                                this,
                                "اربط ملف %s في Google Drive الخاص بك لمزامنة مهامك بين أجهزتك"
                                    + " ونسخها احتياطياً. الربط بإذنك عبر منتقي ملفات أندرويد — لا"
                                    + " كلمة مرور داخل التطبيق.\n\n"
                                    + "تنبيه صادق: المزامنة ليست لحظية دائماً؛ التطبيق يكتب الملف"
                                    + " ويتحقق منه ويزامن في الخلفية دورياً، لكن رفع Drive الفعلي"
                                    + " بيد تطبيق Drive وقد يتأخر. شاشة المزامنة فيها حالة تفصيلية"
                                    + " وسجل تشخيص ومزامنة قسرية.",
                                SyncManager.SYNC_FILE_NAME));
        actionButton(
                card,
                linked ? "فتح شاشة الربط والمزامنة" : "ربط Drive الآن",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(OnboardingActivity.this, SyncActivity.class));
                    }
                });
    }

    private boolean notificationsGranted() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void stepNotifications() {
        boolean granted = notificationsGranted();
        LinearLayout card =
                stepCard(
                        "إشعارات التذكيرات",
                        granted,
                        Build.VERSION.SDK_INT < 33
                                ? "جهازك لا يحتاج إذناً خاصاً للإشعارات"
                                : granted ? "الإذن ممنوح — ستصلك التذكيرات" : "الإذن غير ممنوح بعد",
                        "تذكيرات المهام وانتقال مراحل التركيز والخطة الصباحية/المراجعة المسائية"
                            + " الاختيارية تصلك كإشعارات. على أندرويد 13 فأحدث يحتاج التطبيق إذنك"
                            + " الصريح؛ بدونه تعمل المهام والمؤقّت لكن بلا تنبيهات.\n\n"
                            + "إن فعّلت قفل التطبيق مع إخفاء العناوين، تعرض الإشعارات «مهمة» دون"
                            + " عنوانها.");
        if (Build.VERSION.SDK_INT >= 33 && !granted) {
            actionButton(
                    card,
                    "طلب إذن الإشعارات",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            requestPermissions(
                                    new String[] {Manifest.permission.POST_NOTIFICATIONS},
                                    REQUEST_NOTIFICATIONS);
                        }
                    });
        }
        Button settings = secondaryButton("إعدادات إشعارات التطبيق", teal);
        settings.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(intent);
                        } catch (Exception e) {
                            toast("افتح إعدادات أندرويد ← التطبيقات ← مهامي ← الإشعارات");
                        }
                    }
                });
        card.addView(settings, lpMatchTop(8));
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS) {
            if (notificationsGranted()) {
                toast("مُنح إذن الإشعارات");
            } else {
                toast("لم يُمنح الإذن — يمكنك منحه لاحقاً من إعدادات التطبيق");
            }
            showStep(true);
        }
    }

    /** كشف تفعيل خدمة إمكانية الوصول (نفس طريقة AppBlockActivity). */
    private boolean isAccessibilityServiceEnabled() {
        String setting =
                Settings.Secure.getString(
                        getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (setting == null || setting.isEmpty()) return false;
        String flatFull = "io.github.asaso.mahami/io.github.asaso.mahami.FocusAccessibilityService";
        String flatShort = "io.github.asaso.mahami/.FocusAccessibilityService";
        for (String part : setting.split(":")) {
            if (flatFull.equals(part) || flatShort.equals(part)) return true;
            ComponentName component = ComponentName.unflattenFromString(part);
            if (component != null
                    && "io.github.asaso.mahami".equals(component.getPackageName())
                    && "io.github.asaso.mahami.FocusAccessibilityService"
                            .equals(component.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private void stepBlock() {
        boolean serviceOn = isAccessibilityServiceEnabled();
        int chosen = AppPrefs.blockedPackages(this).size();
        LinearLayout card =
                stepCard(
                        "حظر التطبيقات أثناء التركيز",
                        serviceOn,
                        serviceOn
                                ? (chosen > 0
                                        ? I18n.tf(
                                                this,
                                                "خدمة إمكانية الوصول مفعّلة — %s تطبيق مختار للحظر",
                                                chosen)
                                        : "خدمة إمكانية الوصول مفعّلة — اختر التطبيقات المحظورة")
                                : (chosen > 0
                                        ? I18n.tf(
                                                this,
                                                "الخدمة غير مفعّلة بعد (%s تطبيق مختار)",
                                                chosen)
                                        : "الخدمة غير مفعّلة بعد"),
                        "أثناء مرحلة تركيز جارية يعرض التطبيق شاشة «وقت التركيز» فوق التطبيقات التي"
                            + " تختارها. أندرويد لا يسمح بإيقاف التطبيقات الأخرى قسراً، فالحظر"
                            + " تذكير قوي لا قفل قسري.\n\n"
                            + "يعمل عبر خدمة إمكانية وصول تفعّلها أنت بنفسك من إعدادات أندرويد."
                            + " تراقب اسم حزمة التطبيق في المقدمة فقط، ولا تقرأ محتوى الشاشة ولا"
                            + " تجمع بيانات.");
        actionButton(
                card,
                "اختيار التطبيقات وتفعيل الحظر",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(OnboardingActivity.this, AppBlockActivity.class));
                    }
                });
    }

    private void stepAiKey() {
        boolean hasKey =
                SecureKeyStore.hasKey(this, AiLogic.PROVIDER_META)
                        || SecureKeyStore.hasKey(this, AiLogic.PROVIDER_GEMINI)
                        || SecureKeyStore.hasKey(this, AiLogic.PROVIDER_OPENAI);
        LinearLayout card =
                stepCard(
                        "مساعد ذكي (اختياري)",
                        hasKey,
                        hasKey
                                ? "يوجد مفتاح API محفوظ على الجهاز"
                                : "اختياري — أضف مفتاحاً لردود فورية",
                        "المحادثة داخل التطبيق مع مزوّدي ذكاء بمفاتيحك الخاصة.\n\n"
                            + "إن أردت ردوداً فورية داخل التطبيق من Meta AI أو Gemini أو ChatGPT أو"
                            + " أي مزوّد مخصص متوافق مع OpenAI API، أضف مفتاحك من شاشة المساعد"
                            + " (Gemini له طبقة مجانية بمفتاح AI Studio دون بطاقة؛ OpenAI وMeta"
                            + " مدفوعان؛ توجد قوالب"
                            + " OpenRouter/Groq/DeepSeek/Mistral/Together/Ollama/LM Studio)."
                            + " المفاتيح مشفّرة على جهازك، لا تدخل المزامنة ولا النسخة الاحتياطية،"
                            + " وتُرسل لمزوّدها فقط عند طلبك.");
        actionButton(
                card,
                "فتح المساعد الذكي",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(OnboardingActivity.this, AssistantActivity.class));
                    }
                });
    }

    private void stepWidget() {
        LinearLayout card =
                stepCard(
                        "ودجت الشاشة الرئيسية",
                        widgetSeen,
                        widgetSeen ? "تمام — أضفه متى شئت" : "يُضاف يدوياً من الشاشة الرئيسية",
                        "لودجت «مهامي» الأكبر يعرض حتى 5 مهام اليوم ويتيح إكمالها بضغطة وإضافة مهمة"
                            + " أو إدخالاً صوتياً أو بدء تركيز من الشاشة الرئيسية.\n\n"
                            + "لإضافته: اضغط مطوّلاً على مكان فارغ في الشاشة الرئيسية ← الودجت"
                            + " (Widgets) ← اختر «مهامي» واسحبه إلى مكانه. لا يستطيع التطبيق إضافته"
                            + " بنفسه — هذا قرارك في مشغّل الشاشة.\n\n"
                            + "إن فعّلت قفل التطبيق مع إخفاء العناوين، يخفي الودجت عناوين المهام"
                            + " أيضاً.");
        Button understood = secondaryButton("فهمت", teal);
        understood.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        widgetSeen = true;
                        showStep(true);
                    }
                });
        card.addView(understood, lpMatchTop(10));
    }

    private void stepLock() {
        boolean locked = AppPrefs.lockEnabled(this);
        LinearLayout card =
                stepCard(
                        "قفل التطبيق (اختياري)",
                        locked,
                        locked ? "القفل مفعّل" : "غير مفعّل — يمكنك تفعيله لاحقاً",
                        "احمِ مهامك برقم سري (4-8 أرقام) وبصمة/وجه إن توفّرا، مع مهلة قفل وإخفاء"
                            + " اختياري لعناوين المهام في الودجت والإشعارات.\n\n"
                            + "تنبيه مهم: لا استرجاع للرقم إن نسيته (لا باب خلفي). الحل عندها حذف"
                            + " بيانات التطبيق — ومهامك المزامنة في Drive تبقى وتعود بعد إعادة"
                            + " الربط.");
        actionButton(
                card,
                locked ? "إعدادات القفل" : "إعداد القفل من الإعدادات",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(OnboardingActivity.this, SettingsActivity.class));
                    }
                });
        card.addView(
                infoNote(
                        "انتهى الإعداد",
                        "جرّب بقية المزايا من الإعدادات.",
                        "بهذا ينتهي الإعداد. جرّب لاحقاً العادات والمشاريع والخطة اليومية من"
                            + " الإعدادات، ومواعيد تقويم الجهاز من شاشة التقويم بصلاحية اختيارية."
                            + " كل ما تخطيته متاح لاحقاً من «الإعدادات»، ويمكنك إعادة فتح هذا"
                            + " المعالج منها."),
                lpMatchTop(10));
    }
}
