package io.github.asaso.mahami;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * قائمة صلاحيات منظمة منبثقة (0.6.34): حالة حية لكل صلاحية يحتاجها التطبيق فعلاً وزر تفعيل مباشر،
 * بشرح صادق لما تفعله وما يحدث بدونها. قابلة للتخطي/الإغلاق دون حجب التطبيق، وتُعاد فتحها من
 * الإعدادات في أي وقت.
 *
 * <p>الصفوف: إشعارات، تنبيهات دقيقة، تجاهل تحسين البطارية، ميكروفون، ملفات/وسائط (بلا إذن عام:
 * منتقي نظام SAF)، وإمكانية وصول اختيارية للحظر فقط. لا إذن تخزين عام ولا طلب استثناء بطارية مباشر
 * ولا أي صلاحية لا يحتاجها التطبيق؛ تقويم الجهاز مثلاً يبقى يُطلب عند حاجته في شاشته ولا يدخل هذه
 * القائمة.
 *
 * <p>الظهور التلقائي مرة لكل حقبة إصدار كبرى بعد معالج الإعداد الأول (PermissionsPromptLogic)،
 * والتحديث عند العودة من إعدادات النظام أو نتيجة طلب إذن يعيد بناء الصفوف في مكانها بموضع تمرير
 * محفوظ.
 */
public final class PermissionsPromptUi {
    private PermissionsPromptUi() {}

    /** طلبا إذن القائمة؛ 7102 للشريط الصوتي القائم. */
    static final int REQUEST_NOTIFICATIONS = 7201;

    static final int REQUEST_MICROPHONE = 7202;

    private static final String PREFS = "permissions_prompt";
    private static final String KEY_SHOWN_EPOCH = "shown_epoch";
    private static final String KEY_NOTIFICATIONS_ASKED = "notifications_asked";
    private static final String KEY_MICROPHONE_ASKED = "microphone_asked";

    // حوار واحد قائم في العملية كلها؛ يُمسح عند إغلاقه أو
    // تدمير شاشته المضيفة فلا يتسرب ولا يتضاعف.
    private static AlertDialog dialog;
    private static BaseActivity host;
    private static LinearLayout rowsColumn;
    private static ScrollView rowsScroll;
    private static boolean fromSettings;

    /** إغلاق بسبب تدمير الشاشة (لغة) لا يُحسب تخطياً. */
    private static boolean suppressMarkOnDismiss;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static int currentEpoch(Context context) {
        String versionName = "";
        try {
            versionName =
                    context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0)
                            .versionName;
        } catch (Exception ignored) {
            // اسم إصدار غير مقروء: حقبة 0، والعرض مرة واحدة
            // ثم يُحفظ فلا يتكرر حتى حقبة معروفة أعلى.
        }
        return PermissionsPromptLogic.epochForVersionName(versionName);
    }

    /** حفظ حقبة العرض: إغلاق/تخطٍّ واحد يكفي لكل حقبة. */
    private static void markShown(Context context) {
        prefs(context).edit().putInt(KEY_SHOWN_EPOCH, currentEpoch(context)).commit();
    }

    // ---------- قراءة الحالات الحية من النظام ----------

    private static boolean notificationsGranted(BaseActivity a) {
        return Build.VERSION.SDK_INT < PermissionsPromptLogic.NOTIFICATIONS_PERMISSION_SDK
                || a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean microphoneGranted(BaseActivity a) {
        return a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean accessibilityEnabled(BaseActivity a) {
        String setting =
                Settings.Secure.getString(
                        a.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return BlockLogic.isServiceListed(
                setting, a.getPackageName(), a.getPackageName() + ".FocusAccessibilityService");
    }

    private static boolean notificationsAsked(BaseActivity a) {
        return prefs(a).getBoolean(KEY_NOTIFICATIONS_ASKED, false);
    }

    /**
     * هل طُلب الميكروفون من قبل؟ من القائمة أو من الشريط الصوتي القائم (مفتاحه في تفضيلات "voice")،
     * حتى يبقى كشف الرفض الدائم متسقاً بين المسارين.
     */
    private static boolean microphoneAsked(BaseActivity a) {
        return prefs(a).getBoolean(KEY_MICROPHONE_ASKED, false)
                || a.getSharedPreferences("voice", Context.MODE_PRIVATE)
                        .getBoolean("mic_asked", false);
    }

    /** عدد الصلاحيات الأساسية الناقصة الآن (محفّزات فقط). */
    static int missingTriggerCount(BaseActivity a) {
        return PermissionsPromptLogic.missingTriggerCount(
                PermissionsPromptLogic.notificationsMissing(
                        Build.VERSION.SDK_INT, notificationsGranted(a)),
                PermissionsPromptLogic.exactMissing(
                        Build.VERSION.SDK_INT, ReminderScheduler.exactPermissionGranted(a)),
                !FocusStore.ignoringBatteryOptimizations(a),
                !microphoneGranted(a));
    }

    /** ملخص صف الإعدادات: قيمة حية مترجمة جاهزة للعرض. */
    public static String summaryForSettings(BaseActivity a) {
        int missing = missingTriggerCount(a);
        if (missing <= 0) {
            return a.t("كل الصلاحيات الأساسية مفعّلة");
        }
        return I18n.tf(a, "%s من الصلاحيات الأساسية غير مفعّلة بعد", missing);
    }

    // ---------- الظهور ----------

    /**
     * عرض تلقائي عند أول تشغيل بعد تثبيت/ترقية كبرى: من الرئيسية فقط، بعد معالج الإعداد، وبلا قفل
     * تطبيق أو قفل صارم أو رابط وارد مشغول، وإن نقصت صلاحية أساسية. يُستدعى من
     * BaseActivity.onResume بعد فحص القفل.
     */
    public static void maybeShowOnLaunch(BaseActivity a) {
        if (a == null || a.isFinishing()) return;
        if (!"MainActivity".equals(a.getClass().getSimpleName())) {
            return;
        }
        Intent intent = a.getIntent();
        boolean entryBusy =
                intent != null && intent.getExtras() != null && !intent.getExtras().isEmpty();
        boolean show =
                PermissionsPromptLogic.shouldPrompt(
                        prefs(a).getInt(KEY_SHOWN_EPOCH, -1),
                        currentEpoch(a),
                        AppPrefs.onboardingDone(a),
                        a.isLockRequiredNow(),
                        LockOnApp.isActiveNow(a),
                        entryBusy,
                        missingTriggerCount(a),
                        dialog != null && dialog.isShowing());
        if (show) show(a, false);
    }

    /** إعادة فتح يدوية من الإعدادات: دائماً، ولو اكتملت. */
    public static void showFromSettings(BaseActivity a) {
        if (a == null || a.isFinishing()) return;
        if (dialog != null && dialog.isShowing()) return;
        show(a, true);
    }

    /** تحديث الصفوف عند عودة الشاشة المضيفة للمقدمة. */
    public static void refreshIfShowing(BaseActivity a) {
        if (dialog != null && dialog.isShowing() && host == a) {
            rebuildRows();
        }
    }

    /** نتيجة طلب إذن من القائمة: تحديث فوري للصفوف. يعيد true إن كان الطلب لنا. */
    public static boolean handlePermissionResult(BaseActivity a, int requestCode) {
        if (requestCode != REQUEST_NOTIFICATIONS && requestCode != REQUEST_MICROPHONE) {
            return false;
        }
        refreshIfShowing(a);
        return true;
    }

    /**
     * تدمير الشاشة المضيفة (إعادة إنشاء لغة مثلاً): إغلاق بلا حفظ علامة، فتظهر القائمة باللغة
     * الجديدة عند عودة الرئيسية بدل بقائها بلغة قديمة أو تسرب نافذتها.
     */
    public static void dismissFor(BaseActivity a) {
        if (dialog != null && host == a) {
            suppressMarkOnDismiss = true;
            dialog.dismiss();
        }
    }

    private static void show(final BaseActivity a, boolean fromSettingsUi) {
        fromSettings = fromSettingsUi;
        host = a;
        suppressMarkOnDismiss = false;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(a.layoutDir());
        root.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(12));

        TextView title = a.text("صلاحيات التطبيق", 20, a.ink, true);
        root.addView(title, a.lpMatch());

        // 0.6.35: ملخص قصير + ⓘ بدل شرح ممتد؛ النص الكامل
        // خلف الأيقونة دون حذف حرف.
        root.addView(
                a.infoNote(
                        "صلاحيات التطبيق",
                        "كلها اختيارية؛ فعّل ما تحتاجه فقط.",
                        "كل صلاحية هنا اختيارية، ويعمل «مهامي» بدونها؛ فعّل ما تحتاجه فقط. يمكنك"
                            + " تخطي القائمة الآن وإعادة فتحها من الإعدادات في أي وقت."),
                a.lpMatchTop(6));

        rowsScroll = new ScrollView(a);
        rowsScroll.setLayoutDirection(a.layoutDir());
        rowsScroll.setClipToPadding(false);
        rowsColumn = new LinearLayout(a);
        rowsColumn.setOrientation(LinearLayout.VERTICAL);
        rowsColumn.setLayoutDirection(a.layoutDir());
        rowsColumn.setPadding(0, a.dp(2), 0, a.dp(4));
        rowsScroll.addView(
                rowsColumn,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(
                rowsScroll,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // شريط سفلي ثابت خارج التمرير: تخطٍّ/إغلاق + تم
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setLayoutDirection(a.layoutDir());
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, a.dp(10), 0, 0);
        Button skip = a.secondaryButton(fromSettings ? "إغلاق" : "تخطي الآن", a.muted);
        skip.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        if (dialog != null) dialog.dismiss();
                    }
                });
        footer.addView(skip, weightLp(a));
        Button done = a.primaryButton("تم");
        done.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        if (dialog != null) dialog.dismiss();
                    }
                });
        footer.addView(done, weightLp(a));
        root.addView(footer, a.lpMatch());

        rebuildRows();

        AlertDialog.Builder builder =
                new AlertDialog.Builder(a, a.dialogTheme()).setView(root).setCancelable(true);
        dialog = a.showSafeDialog(builder);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface d) {
                        if (!suppressMarkOnDismiss) {
                            markShown(a);
                            // ملخصات الشاشة المضيفة (صف
                            // الإعدادات) تتحدث فوراً بحالات
                            // ما بعد القائمة
                            a.onPermissionsPromptClosed();
                        }
                        if (dialog == d) {
                            dialog = null;
                            host = null;
                            rowsColumn = null;
                            rowsScroll = null;
                        }
                        suppressMarkOnDismiss = false;
                    }
                });
        applyDialogSize(a);
    }

    /**
     * حجم حوار عائم بهامش آمن من شريطي النظام: عرض لا يتجاوز 94٪ وارتفاع 92٪ بسقف، فالصفوف تتمّرر
     * والأزرار ثابتة فوق شريط التنقل عمودياً وأفقياً. يُعاد عند التدوير حتى لا يبقى ارتفاع عمودي
     * مقصوصاً في الوضع الأفقي (configChanges بلا إعادة إنشاء).
     */
    private static void applyDialogSize(BaseActivity a) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        int width =
                Math.min(
                        a.dp(560),
                        (int) (a.getResources().getDisplayMetrics().widthPixels * 0.94f));
        int height =
                PermissionsPromptLogic.dialogHeightPx(
                        a.getResources().getDisplayMetrics().heightPixels, a.dp(760));
        window.setLayout(width, height);
    }

    /** تدوير/تغيّر حجم أثناء فتح القائمة: إعادة تحجيم. */
    public static void resizeIfShowing(BaseActivity a) {
        if (dialog != null && dialog.isShowing() && host == a) {
            applyDialogSize(a);
            rebuildRows();
        }
    }

    private static LinearLayout.LayoutParams weightLp(BaseActivity a) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(a.dp(4));
        lp.setMarginEnd(a.dp(4));
        return lp;
    }

    /** إعادة بناء الصفوف بحالات حية وبموضع تمرير محفوظ. */
    private static void rebuildRows() {
        if (host == null || rowsColumn == null) return;
        final int scrollY = rowsScroll == null ? 0 : rowsScroll.getScrollY();
        rowsColumn.removeAllViews();
        for (int row = 0; row < PermissionsPromptLogic.ROW_COUNT; row++) {
            rowsColumn.addView(
                    buildRow(host, row), row == 0 ? host.lpMatchTop(8) : host.lpMatchTop(10));
        }
        host.applyTextSafety(rowsColumn);
        if (rowsScroll != null && scrollY > 0) {
            rowsScroll.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (rowsScroll != null) {
                                rowsScroll.scrollTo(0, scrollY);
                            }
                        }
                    });
        }
    }

    // ---------- الصفوف ----------

    private static View buildRow(final BaseActivity a, int row) {
        String title;
        String explanation;
        String statusLine = null;
        int state;
        int action;
        String buttonLabel = null;
        boolean buttonPrimary = true;

        switch (row) {
            case PermissionsPromptLogic.ROW_NOTIFICATIONS:
                {
                    title = "إشعارات التذكيرات";
                    explanation =
                            "تصلك بها تذكيرات المهام وتنبيه انتهاء مراحل التركيز. بدونها تعمل"
                                + " المهام والمؤقّت، لكن لا يظهر أي تنبيه.";
                    boolean granted = notificationsGranted(a);
                    state =
                            granted
                                    ? PermissionsPromptLogic.STATE_ON
                                    : PermissionsPromptLogic.STATE_OFF;
                    if (Build.VERSION.SDK_INT
                            < PermissionsPromptLogic.NOTIFICATIONS_PERMISSION_SDK) {
                        statusLine = "جهازك لا يحتاج إذناً خاصاً للإشعارات";
                    }
                    action =
                            PermissionsPromptLogic.runtimeAction(
                                    granted,
                                    notificationsAsked(a),
                                    a.shouldShowRequestPermissionRationale(
                                            Manifest.permission.POST_NOTIFICATIONS));
                    if (action == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME) {
                        buttonLabel = "طلب إذن الإشعارات";
                    } else if (action == PermissionsPromptLogic.ACTION_OPEN_SYSTEM) {
                        buttonLabel = "إعدادات إشعارات التطبيق";
                    }
                    break;
                }
            case PermissionsPromptLogic.ROW_EXACT_ALERTS:
                {
                    title = "التنبيهات الدقيقة";
                    explanation =
                            "يجعل التذكير ومنبّه انتهاء التركيز يرنّان في وقتهما المضبوط تماماً بدل"
                                + " تأخير محتمل مع توفير الطاقة. على أندرويد 12 فأحدث يمنحه النظام"
                                + " من صفحته الخاصة، وبدونه تعمل التنبيهات غير الدقيقة.";
                    boolean granted = ReminderScheduler.exactPermissionGranted(a);
                    boolean toggleOn = ReminderScheduler.isExactEnabled(a);
                    state =
                            PermissionsPromptLogic.exactState(
                                    Build.VERSION.SDK_INT, granted, toggleOn);
                    if (state == PermissionsPromptLogic.STATE_GRANTED_BUT_OFF) {
                        statusLine =
                                "إذن النظام ممنوح، وخيار التذكير الدقيق متوقف. فعّله من الزر أدناه"
                                    + " أو من إعدادات التذكيرات.";
                    }
                    action =
                            PermissionsPromptLogic.exactAction(
                                    Build.VERSION.SDK_INT, granted, toggleOn);
                    if (action == PermissionsPromptLogic.ACTION_OPEN_SYSTEM) {
                        buttonLabel = "تفعيل التنبيهات الدقيقة من إعدادات النظام";
                    } else if (action == PermissionsPromptLogic.ACTION_ENABLE_EXACT_TOGGLE) {
                        buttonLabel = "تفعيل التذكير الدقيق";
                    }
                    break;
                }
            case PermissionsPromptLogic.ROW_BATTERY:
                {
                    title = "تجاهل تحسين البطارية";
                    explanation =
                            "بعض الأجهزة تؤخّر التذكيرات ونغمات التركيز عند انطفاء الشاشة توفيراً"
                                + " للطاقة، وجعل بطارية «مهامي» غير مقيدة يقلّل هذا التأخير. لا"
                                + " يطلب التطبيق الاستثناء مباشرة؛ يفتح قائمة النظام وأنت تختار"
                                + " «مهامي» وتجعلها غير مقيدة.";
                    boolean ignoring = FocusStore.ignoringBatteryOptimizations(a);
                    state = PermissionsPromptLogic.batteryState(ignoring);
                    action = PermissionsPromptLogic.batteryAction(ignoring);
                    if (action != PermissionsPromptLogic.ACTION_NONE) {
                        buttonLabel = "فتح قائمة البطارية في النظام";
                    }
                    break;
                }
            case PermissionsPromptLogic.ROW_MICROPHONE:
                {
                    title = "إذن الميكروفون";
                    explanation =
                            "للكلام بدل الكتابة داخل التطبيق فقط. لا يحفظ «مهامي» تسجيلاً ولا يرسل"
                                + " الصوت بنفسه؛ التعرف بخدمة نظام جهازك وقد تعالجه على الجهاز أو"
                                + " عبر شبكتها بحسب الخدمة. بدون الإذن تعمل الكتابة كالمعتاد.";
                    boolean granted = microphoneGranted(a);
                    state =
                            granted
                                    ? PermissionsPromptLogic.STATE_ON
                                    : PermissionsPromptLogic.STATE_OFF;
                    action =
                            PermissionsPromptLogic.runtimeAction(
                                    granted,
                                    microphoneAsked(a),
                                    a.shouldShowRequestPermissionRationale(
                                            Manifest.permission.RECORD_AUDIO));
                    if (action == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME) {
                        buttonLabel = "السماح بالميكروفون";
                    } else if (action == PermissionsPromptLogic.ACTION_OPEN_SYSTEM) {
                        buttonLabel = "فتح إعدادات التطبيق";
                    }
                    break;
                }
            case PermissionsPromptLogic.ROW_FILES:
                {
                    title = "الملفات والوسائط";
                    explanation =
                            "لا يطلب «مهامي» إذن تخزين أو وسائط عاماً. عند إرفاق صورة أو ملف أو"
                                + " استيراد نسخة أو ربط ملف المزامنة يفتح منتقي ملفات النظام،"
                                + " فتختار أنت الملف بعينه ولا يصل التطبيق إلا إليه.";
                    state = PermissionsPromptLogic.filesState();
                    action = PermissionsPromptLogic.ACTION_NONE;
                    break;
                }
            default:
                { // ROW_ACCESSIBILITY
                    title = "إمكانية الوصول (للحظر فقط)";
                    explanation =
                            "اختيارية تماماً وتُستخدم فقط لعرض شاشة التركيز فوق التطبيقات التي"
                                + " تختار حظرها أثناء جلسة التركيز. تراقب اسم حزمة التطبيق في"
                                + " المقدمة فقط، ولا تقرأ محتوى الشاشة ولا تجمع بيانات. فعّلها"
                                + " بنفسك من إعدادات أندرويد إن أردت الحظر، وعطّلها من هناك متى"
                                + " شئت.";
                    boolean enabled = accessibilityEnabled(a);
                    state = PermissionsPromptLogic.accessibilityState(enabled);
                    action = PermissionsPromptLogic.accessibilityAction();
                    buttonLabel = "فتح إعدادات إمكانية الوصول";
                    // مفعّلة أصلاً: الزر للإدارة/التعطيل لا للتفعيل
                    buttonPrimary = !enabled;
                    break;
                }
        }

        LinearLayout card = a.card();
        card.setLayoutDirection(a.layoutDir());

        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(a.layoutDir());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = a.text(title, 16, a.ink, true);
        titleView.setMaxLines(2);
        // شرح الصلاحية الكامل خلف (!) ملاصقة لعنوانها (0.6.36)
        titleRow.addView(a.infoButton(title, explanation));
        titleRow.addView(
                titleView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chip = a.badge(badgeLabel(state), badgeColor(a, state));
        LinearLayout.LayoutParams chipLp = a.lpWrap();
        chipLp.setMarginStart(a.dp(8));
        titleRow.addView(chip, chipLp);
        card.addView(titleRow, a.lpMatch());
        card.setContentDescription(a.t(title) + "، " + a.t(badgeLabel(state)));

        if (statusLine != null) {
            TextView status =
                    a.text(
                            statusLine,
                            13.5f,
                            state == PermissionsPromptLogic.STATE_ON ? a.teal : a.amber,
                            false);
            status.setLineSpacing(0, 1.3f);
            card.addView(status, a.lpMatchTop(6));
        }

        if (buttonLabel != null && action != PermissionsPromptLogic.ACTION_NONE) {
            final int rowFinal = row;
            final int actionFinal = action;
            Button button =
                    buttonPrimary
                            ? a.primaryButton(buttonLabel)
                            : a.secondaryButton(buttonLabel, a.teal);
            button.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            onRowAction(a, rowFinal, actionFinal);
                        }
                    });
            card.addView(button, a.lpMatchTop(10));
        }
        return card;
    }

    private static String badgeLabel(int state) {
        switch (state) {
            case PermissionsPromptLogic.STATE_ON:
                return "مفعّلة";
            case PermissionsPromptLogic.STATE_NOT_NEEDED:
                return "لا إذن مطلوب";
            case PermissionsPromptLogic.STATE_GRANTED_BUT_OFF:
                return "الإذن ممنوح";
            default:
                return "غير مفعّلة";
        }
    }

    private static int badgeColor(BaseActivity a, int state) {
        return state == PermissionsPromptLogic.STATE_ON
                        || state == PermissionsPromptLogic.STATE_NOT_NEEDED
                ? a.teal
                : a.amber;
    }

    // ---------- أفعال الأزرار ----------

    private static void onRowAction(BaseActivity a, int row, int action) {
        // مرحلة صارمة بدأت والحوار مفتوح: لا مغادرة لصفحة
        // نظام ولا طلب إذن ولا تغيير خيار حتى تنتهي، فيبقى
        // القفل على «مهامي» كاملاً والقائمة قابلة للإغلاق فقط
        if (LockOnApp.isActiveNow(a)) {
            a.toast("القفل على مهامي مفعّل: لا مغادرة حتى تنتهي مرحلة التركيز");
            return;
        }
        switch (row) {
            case PermissionsPromptLogic.ROW_NOTIFICATIONS:
                if (action == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME) {
                    prefs(a).edit().putBoolean(KEY_NOTIFICATIONS_ASKED, true).commit();
                    a.requestPermissions(
                            new String[] {Manifest.permission.POST_NOTIFICATIONS},
                            REQUEST_NOTIFICATIONS);
                } else {
                    openNotificationSettings(a);
                }
                break;
            case PermissionsPromptLogic.ROW_EXACT_ALERTS:
                if (action == PermissionsPromptLogic.ACTION_ENABLE_EXACT_TOGGLE) {
                    // إذن قائم (أو لا إذن لازماً): تفعيل فوري
                    // وإعادة جدولة بالمسار الدقيق من المجدول
                    ReminderScheduler.setExactEnabled(a, true);
                    rebuildRows();
                } else {
                    // بضغطة التفعيل نفسها: فتح صفحة النظام
                    // وتفعيل خيار التطبيق حتى يكتمل التفعيل
                    // برحلة واحدة عند المنح؛ إن غابت الصفحة
                    // يبقى الخيار كما كان ويُقال ذلك بصدق.
                    try {
                        a.startActivity(ReminderScheduler.exactAlarmSettingsIntent(a));
                        ReminderScheduler.setExactEnabled(a, true);
                    } catch (Exception e) {
                        a.toast("تعذّر فتح إعدادات النظام الآن");
                    }
                }
                break;
            case PermissionsPromptLogic.ROW_BATTERY:
                // قائمة استثناءات النظام أولاً، وصفحة بيانات
                // التطبيق احتياطاً إن غابت القائمة على الجهاز
                try {
                    a.startActivity(FocusStore.batterySettingsIntent());
                } catch (Exception missing) {
                    try {
                        a.startActivity(FocusStore.appDetailsSettingsIntent(a));
                    } catch (Exception e) {
                        a.toast("تعذّر فتح إعدادات النظام الآن");
                    }
                }
                break;
            case PermissionsPromptLogic.ROW_MICROPHONE:
                if (action == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME) {
                    // مزامنة علامة الطلب مع الشريط الصوتي حتى
                    // لا يعيد طلبه كأنه لم يُطلب قط
                    prefs(a).edit().putBoolean(KEY_MICROPHONE_ASKED, true).commit();
                    a.getSharedPreferences("voice", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("mic_asked", true)
                            .commit();
                    a.requestPermissions(
                            new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
                } else {
                    openAppDetails(a);
                }
                break;
            case PermissionsPromptLogic.ROW_ACCESSIBILITY:
                try {
                    a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    a.toast("تعذّر فتح إعدادات إمكانية الوصول");
                }
                break;
            default:
                // الملفات: لا زر ولا إذن، منتقي النظام عند الحاجة
                break;
        }
    }

    private static void openNotificationSettings(BaseActivity a) {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
            a.startActivity(intent);
        } catch (Exception e) {
            openAppDetails(a);
        }
    }

    private static void openAppDetails(BaseActivity a) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + a.getPackageName()));
            a.startActivity(intent);
        } catch (Exception e) {
            a.toast("افتح إعدادات أندرويد ← التطبيقات ← مهامي ← الإشعارات");
        }
    }
}
