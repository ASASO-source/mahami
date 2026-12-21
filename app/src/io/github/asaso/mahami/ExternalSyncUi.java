package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * صفحة مزوّد مزامنة خارجية واحد (0.6.31): بطاقة الخدمة المطلوبة وحدها (Google Tasks أو Microsoft To
 * Do) بحالة صريحة وخطوات إعداد داخل التطبيق وحقل معرّف عميل واتجاه ودورية، دون أزرار الخدمة الأخرى
 * في الصفحة نفسها. بلا معرّف عميل الحالة «غير مفعّلة» ولا أزرار اتصال توهم بغير ذلك.
 */
final class ExternalSyncUi {

    private final SyncActivity activity;
    private ProviderCard card;

    private ExternalSyncUi(SyncActivity activity) {
        this.activity = activity;
    }

    /** يبني بطاقة مزوّد واحد فقط في صفحته المستقلة. */
    static ExternalSyncUi buildProvider(SyncActivity activity, LinearLayout column, int provider) {
        ExternalSyncUi ui = new ExternalSyncUi(activity);
        column.addView(
                activity.infoNote(
                        "المزامنة الخارجية",
                        "OAuth بمعرّف عميل من مشروعك أنت.",
                        "مزامنة رسمية عبر OAuth + PKCE في متصفح النظام، بنطاق مهام فقط. التفعيل"
                            + " يحتاج معرّف عميل OAuth من مشروعك أنت في Google Cloud أو Microsoft"
                            + " Entra/Azure — لا مفاتيح مضمّنة في التطبيق، وبدونه تبقى الخدمة «غير"
                            + " مفعّلة» دون أي طلبات. الرموز مشفرة على جهازك ولا تدخل مزامنة Drive"
                            + " ولا النسخ الاحتياطي. التعارض يُحسم بالأحدث ويُبلَّغ بعدده. الدورية"
                            + " كل ~6 ساعات بحدود النظام والبطارية، ليست فورية. إن فعّلت الخدمتين"
                            + " معاً فالمهام المنزّلة من إحداهما قد تُرفع إلى الأخرى كمهمة جديدة"
                            + " فيها."),
                activity.lpMatchTop(8));
        ui.card = ui.buildCard(column, provider);
        // ضمان وجود الجدولة الدورية بعد تحديث التطبيق/إعادة التشغيل
        ExternalSyncManager.schedulePeriodic(activity);
        ui.refresh();
        return ui;
    }

    void refresh() {
        if (card != null) card.refresh();
    }

    private final class ProviderCard {
        final int provider;
        final TextView statusView;
        final EditText clientIdField;
        final Button connectButton;
        final Button syncButton;
        final Button disconnectButton;
        final Button clearMappingsButton;
        final CheckBox periodicCheck;
        final TextView setupView;
        final LinearLayout setupBox;

        ProviderCard(
                int provider,
                TextView statusView,
                EditText clientIdField,
                Button connectButton,
                Button syncButton,
                Button disconnectButton,
                Button clearMappingsButton,
                CheckBox periodicCheck,
                TextView setupView,
                LinearLayout setupBox) {
            this.provider = provider;
            this.statusView = statusView;
            this.clientIdField = clientIdField;
            this.connectButton = connectButton;
            this.syncButton = syncButton;
            this.disconnectButton = disconnectButton;
            this.clearMappingsButton = clearMappingsButton;
            this.periodicCheck = periodicCheck;
            this.setupView = setupView;
            this.setupBox = setupBox;
        }

        void refresh() {
            statusView.setText(ExternalSyncManager.statusTextAr(activity, provider));
            boolean configured = ExternalSyncManager.isConfigured(activity, provider);
            boolean connected = ExternalSyncManager.isConnected(activity, provider);
            boolean syncing = ExternalSyncManager.isSyncing(provider);
            connectButton.setVisibility(configured && !connected ? View.VISIBLE : View.GONE);
            syncButton.setVisibility(connected ? View.VISIBLE : View.GONE);
            syncButton.setEnabled(!syncing);
            disconnectButton.setVisibility(connected ? View.VISIBLE : View.GONE);
            int mappings = ExternalSyncManager.mappingCount(activity, provider);
            clearMappingsButton.setVisibility(mappings > 0 ? View.VISIBLE : View.GONE);
            clearMappingsButton.setText(
                    activity.t("مسح خريطة ربط المعرّفات") + " (" + mappings + ")");
            periodicCheck.setVisibility(connected ? View.VISIBLE : View.GONE);
            if (periodicCheck.isChecked()
                    != ExternalSyncManager.periodicEnabled(activity, provider)) {
                periodicCheck.setChecked(ExternalSyncManager.periodicEnabled(activity, provider));
            }
            setupView.setText(setupText(provider));
        }
    }

    private ProviderCard buildCard(LinearLayout column, final int provider) {
        LinearLayout card = activity.card();
        // عنوان الصفحة اسم الخدمة، وسطر الحالة يسميها أيضاً؛
        // لا عنوان مكرر داخل البطاقة
        final TextView statusView = activity.text("", 13, activity.ink, false);
        statusView.setLineSpacing(0, 1.3f);
        card.addView(statusView, activity.lpMatch());

        final EditText clientIdField =
                activity.inputField(
                        provider == ExternalSyncLogic.PROVIDER_GOOGLE
                                ? "معرّف عميل Google (…apps.googleusercontent.com)"
                                : "معرّف تطبيق Microsoft (GUID)",
                        false,
                        false);
        clientIdField.setText(ExternalSyncManager.clientId(activity, provider));
        clientIdField.setSingleLine(true);
        card.addView(clientIdField, activity.lpMatchTop(10));

        Button saveButton = activity.secondaryButton("حفظ معرّف العميل", activity.teal);
        saveButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String id = clientIdField.getText().toString().trim();
                        ExternalSyncManager.setClientId(activity, provider, id);
                        String error =
                                ExternalSyncLogic.clientIdError(
                                        provider, id, AppPrefs.language(activity));
                        Toast.makeText(
                                        activity,
                                        error == null
                                                ? activity.t(
                                                        "حُفظ معرّف العميل؛ يمكنك الاتصال الآن")
                                                : error,
                                        Toast.LENGTH_LONG)
                                .show();
                        refresh();
                    }
                });
        card.addView(saveButton, activity.lpMatchTop(8));

        // خطوات الإعداد: مخفية افتراضياً حتى لا تطول الشاشة
        final LinearLayout setupBox = new LinearLayout(activity);
        setupBox.setOrientation(LinearLayout.VERTICAL);
        setupBox.setLayoutDirection(activity.layoutDir());
        setupBox.setVisibility(View.GONE);
        final TextView setupView = activity.text("", 12.5f, activity.muted, false);
        setupView.setLineSpacing(0, 1.35f);
        setupView.setTextIsSelectable(true);
        setupBox.addView(setupView, activity.lpMatchTop(6));
        Button copySetupButton =
                activity.secondaryButton("نسخ قيم الإعداد (بصمة/إعادة توجيه)", activity.indigo);
        copySetupButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        copyText(
                                setupValuesText(provider),
                                I18n.tf(
                                        activity,
                                        "نُسخت قيم إعداد %s",
                                        ExternalSyncLogic.providerNameAr(provider)));
                    }
                });
        setupBox.addView(copySetupButton, activity.lpMatchTop(8));

        Button setupToggle =
                activity.secondaryButton("خطوات الإعداد في وحدة التحكم", activity.indigo);
        setupToggle.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        setupBox.setVisibility(
                                setupBox.getVisibility() == View.VISIBLE
                                        ? View.GONE
                                        : View.VISIBLE);
                    }
                });
        card.addView(setupToggle, activity.lpMatchTop(8));
        card.addView(setupBox, activity.lpMatch());

        // الاتجاه: ثنائية / تنزيل فقط / رفع فقط
        TextView directionLabel = activity.text("اتجاه المزامنة", 13, activity.ink, true);
        card.addView(directionLabel, activity.lpMatchTop(10));
        LinearLayout directionRow = new LinearLayout(activity);
        directionRow.setOrientation(LinearLayout.HORIZONTAL);
        directionRow.setLayoutDirection(activity.layoutDir());
        directionRow.addView(
                directionButton(provider, "ثنائية", ExternalSyncLogic.DIR_TWO_WAY), lpWeight());
        directionRow.addView(
                directionButton(provider, "تنزيل فقط", ExternalSyncLogic.DIR_PULL_ONLY),
                lpWeight());
        directionRow.addView(
                directionButton(provider, "رفع فقط", ExternalSyncLogic.DIR_PUSH_ONLY), lpWeight());
        card.addView(directionRow, activity.lpMatchTop(4));
        card.addView(
                activity.infoNote(
                        "حل التعارض",
                        "الأحدث يفوز دائماً.",
                        "حل التعارض: الأحدث يفوز دائماً ضمن الاتجاه المختار، ويظهر عدد التعارضات في"
                            + " نتيجة المزامنة. الحذف ينتشر فقط من حذف صريح، وغياب مهام كثيرة فجأة"
                            + " لا يحذف محلياً (حارس حساب مختلف)."),
                activity.lpMatchTop(6));

        LinearLayout periodicRow =
                activity.checkRowWithInfo(
                        "مزامنة دورية كل ~6 ساعات",
                        "مزامنة دورية كل ~6 ساعات (بحدود النظام، ليست فورية)",
                        ExternalSyncManager.periodicEnabled(activity, provider));
        final CheckBox periodicCheck = (CheckBox) periodicRow.getTag();
        periodicCheck.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        ExternalSyncManager.setPeriodicEnabled(activity, provider, checked);
                    }
                });
        card.addView(periodicRow, activity.lpMatchTop(4));

        final Button connectButton =
                activity.primaryButton(
                        provider == ExternalSyncLogic.PROVIDER_GOOGLE
                                ? "اتصال بـ Google Tasks"
                                : "اتصال بـ Microsoft To Do");
        connectButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // احفظ ما في الحقل أولاً حتى لا يضيع تعديل غير محفوظ
                        ExternalSyncManager.setClientId(
                                activity, provider, clientIdField.getText().toString().trim());
                        String error = ExternalSyncManager.beginAuth(activity, provider);
                        if (error != null) {
                            Toast.makeText(activity, error, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(
                                            activity,
                                            activity.t(
                                                    "أكمل التفويض في المتصفح ثم ستعود إلى التطبيق"),
                                            Toast.LENGTH_LONG)
                                    .show();
                        }
                        refresh();
                    }
                });
        card.addView(connectButton, activity.lpMatchTop(10));

        final Button syncButton = activity.secondaryButton("مزامنة الآن", activity.teal);
        syncButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        syncButton.setEnabled(false);
                        ExternalSyncManager.syncAsync(
                                activity,
                                provider,
                                new ExternalSyncManager.Callback() {
                                    @Override
                                    public void onResult(boolean success, String message) {
                                        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                                        refresh();
                                    }
                                });
                        refresh();
                    }
                });
        card.addView(syncButton, activity.lpMatchTop(8));

        final Button disconnectButton =
                activity.secondaryButton("قطع الاتصال وحذف الرموز", activity.red);
        disconnectButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDisconnect(provider);
                    }
                });
        card.addView(disconnectButton, activity.lpMatchTop(8));

        final Button clearMappingsButton =
                activity.secondaryButton("مسح خريطة ربط المعرّفات", activity.amber);
        clearMappingsButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmClearMappings(provider);
                    }
                });
        card.addView(clearMappingsButton, activity.lpMatchTop(8));

        column.addView(card, activity.lpMatchTop(10));
        return new ProviderCard(
                provider,
                statusView,
                clientIdField,
                connectButton,
                syncButton,
                disconnectButton,
                clearMappingsButton,
                periodicCheck,
                setupView,
                setupBox);
    }

    private LinearLayout.LayoutParams lpWeight() {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(activity.dp(3));
        lp.setMarginEnd(activity.dp(3));
        return lp;
    }

    private Button directionButton(final int provider, String label, final int direction) {
        Button button = activity.secondaryButton(label, activity.indigo);
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ExternalSyncManager.setDirection(activity, provider, direction);
                        Toast.makeText(
                                        activity,
                                        I18n.tf(
                                                activity,
                                                "الاتجاه: %s",
                                                ExternalSyncManager.directionLabel(
                                                        direction, AppPrefs.language(activity))),
                                        Toast.LENGTH_SHORT)
                                .show();
                        refresh();
                    }
                });
        return button;
    }

    private void confirmDisconnect(final int provider) {
        activity.showSafeDialog(
                new AlertDialog.Builder(activity, activity.dialogTheme())
                        .setTitle(activity.t("قطع الاتصال؟"))
                        .setMessage(
                                I18n.tf(
                                        activity,
                                        "ستُحذف رموز %s من هذا الجهاز وتتوقف مزامنتها. مهامك"
                                            + " المحلية وخريطة ربط المعرّفات تبقى، حتى لا تتكرر"
                                            + " المهام عند إعادة الاتصال بالحساب نفسه.",
                                        ExternalSyncLogic.providerNameAr(provider)))
                        .setPositiveButton(
                                activity.t("قطع الاتصال"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        ExternalSyncManager.disconnectAsync(
                                                activity,
                                                provider,
                                                new ExternalSyncManager.Callback() {
                                                    @Override
                                                    public void onResult(
                                                            boolean success, String message) {
                                                        Toast.makeText(
                                                                        activity,
                                                                        message,
                                                                        Toast.LENGTH_LONG)
                                                                .show();
                                                        refresh();
                                                    }
                                                });
                                    }
                                })
                        .setNegativeButton(activity.t("إلغاء"), null));
    }

    private void confirmClearMappings(final int provider) {
        activity.showSafeDialog(
                new AlertDialog.Builder(activity, activity.dialogTheme())
                        .setTitle(activity.t("مسح خريطة الربط؟"))
                        .setMessage(
                                I18n.tf(
                                        activity,
                                        "الخريطة تربط مهامك المحلية بمعرّفاتها لدى %s. مسحها يعني"
                                            + " أن المزامنة التالية قد تعامل المهام الخارجية كجديدة"
                                            + " فتتكرر محلياً، وترفع المحلية كجديدة فتتكرر خارجياً."
                                            + " امسحها فقط إن بدّلت الحساب أو أردت بداية نظيفة"
                                            + " واعياً.",
                                        ExternalSyncLogic.providerNameAr(provider)))
                        .setPositiveButton(
                                activity.t("مسح الخريطة"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        ExternalSyncManager.clearMappings(activity, provider);
                                        Toast.makeText(
                                                        activity,
                                                        activity.t("مُسحت خريطة الربط"),
                                                        Toast.LENGTH_SHORT)
                                                .show();
                                        refresh();
                                    }
                                })
                        .setNegativeButton(activity.t("إلغاء"), null));
    }

    private void copyText(String text, String toast) {
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(activity, activity.t("تعذّر الوصول إلى الحافظة"), Toast.LENGTH_LONG)
                    .show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("mahami-external-sync-setup", text));
        Toast.makeText(activity, toast, Toast.LENGTH_SHORT).show();
    }

    /** قيم جاهزة للصق في وحدة التحكم. */
    private String setupValuesText(int provider) {
        if (provider == ExternalSyncLogic.PROVIDER_GOOGLE) {
            return "package: io.github.asaso.mahami\n"
                    + "SHA-1: "
                    + ExternalSyncManager.sha1Fingerprint(activity)
                    + "\nredirect_uri: "
                    + ExternalSyncLogic.GOOGLE_REDIRECT_URI
                    + "\nscope: "
                    + ExternalSyncLogic.GOOGLE_SCOPE;
        }
        return "package: io.github.asaso.mahami\n"
                + "signature hash: "
                + ExternalSyncManager.signatureHashBase64(activity)
                + "\nredirect_uri: "
                + ExternalSyncManager.redirectUri(activity, provider)
                + "\nscopes: "
                + ExternalSyncLogic.MICROSOFT_SCOPE;
    }

    private String setupText(int provider) {
        if (provider == ExternalSyncLogic.PROVIDER_GOOGLE) {
            return I18n.tf(
                    activity,
                    "إعداد Google (مرة واحدة، في مشروعك):\n"
                        + "1) Google Cloud Console: أنشئ مشروعاً وفعّل Google Tasks API.\n"
                        + "2) OAuth consent screen: نوع External، اسم التطبيق، وأضف النطاق %s فقط."
                        + " في وضع Testing أضف حسابك مستخدمَ اختبار (تنبيه: رموز التحديث في وضع"
                        + " الاختبار تنتهي بعد 7 أيام؛ للنشر العام قد تطلب Google تحققاً من النطاق"
                        + " الحساس).\n"
                        + "3) Credentials ← Create credentials ← OAuth client ID ← نوع Android:"
                        + " الحزمة io.github.asaso.mahami وبصمة SHA-1 لمفتاح توقيع هذه النسخة:\n"
                        + "%s\n"
                        + "4) افتح العميل ← Advanced Settings ← فعّل Enable Custom URI scheme واحفظ"
                        + " (قد يحتاج دقائق ليسري). إعادة التوجيه التي يستخدمها التطبيق: %s\n"
                        + "5) انسخ Client ID والصقه في الحقل أعلاه واحفظ، ثم «اتصال» ووافق على نطاق"
                        + " المهام في المتصفح.\n"
                        + "ملاحظة: تغيير مفتاح التوقيع يغيّر SHA-1 فيلزم تحديث العميل. حدود: Google"
                        + " لا يعرف أولوية ولا تذكيراً ولا تصنيفاً؛ تبقى محلياً ولا تُرفع."
                        + " الاستحقاق تاريخ فقط.",
                    ExternalSyncLogic.GOOGLE_SCOPE,
                    ExternalSyncManager.sha1Fingerprint(activity),
                    ExternalSyncLogic.GOOGLE_REDIRECT_URI);
        }
        return I18n.tf(
                activity,
                "إعداد Microsoft (مرة واحدة، في حسابك):\n"
                    + "1) Microsoft Entra admin center ← App registrations ← New registration: اسم،"
                    + " وأنواع حسابات مدعومة تشمل الحسابات الشخصية إن أردت To Do الشخصي (Any org +"
                    + " personal)، دون redirect مبدئياً.\n"
                    + "2) Authentication ← Add a platform ← Android: الحزمة io.github.asaso.mahami وبصمة"
                    + " التوقيع (signature hash):\n"
                    + "%s\n"
                    + "سيولّد Azure إعادة التوجيه، تأكد أنها:\n"
                    + "%s\n"
                    + "3) Authentication ← Advanced settings: Allow public client flows = Yes.\n"
                    + "4) API permissions ← Microsoft Graph ← Delegated: أضف Tasks.ReadWrite"
                    + " وoffline_access فقط (موافقة مسؤول إن طلبتها منظمتك؛ الحساب الشخصي يوافق عند"
                    + " الاتصال).\n"
                    + "5) Overview: انسخ Application (client) ID والصقه في الحقل أعلاه واحفظ، ثم"
                    + " «اتصال».\n"
                    + "حدود: خطوات To Do الفرعية (checklist) وتكرارها لا تُزامَن في هذا الإصدار؛"
                    + " العنوان/الملاحظات/الأولوية/الاستحقاق/الوسوم/التذكير/الإكمال تُزامَن.",
                ExternalSyncManager.signatureHashBase64(activity),
                ExternalSyncManager.redirectUri(activity, provider));
    }
}
