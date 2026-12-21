package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * شاشة «المساعد الذكي»: محادثة داخلية بمزوّدي API فقط. أُلغي مزوّد «مساعدي» عبر ملف مزامنة Drive
 * لعدم موثوقية تأخر رفع/تنزيل Drive؛ المحادثة مع المساعد الشخصي تستمر عبر واتساب، ومزامنة المهام
 * عبر Drive باقية، وسجل محادثة مساعدي القديم محفوظ محلياً غير معروض.
 *
 * <p>- Meta AI / Gemini / ChatGPT: ربط مباشر بمفتاح API من حساب المستخدم، محفوظ مشفراً على الجهاز
 * فقط (SecureKeyStore)، مع بثّ تدريجي للرد وسجل محادثة محفوظ لكل مزوّد (provider:
 * meta/gemini/openai). - مزوّدون مخصصون (5.0): أي خدمة متوافقة مع OpenAI API من CustomProviders
 * (قوالب OpenRouter/Groq/DeepSeek/Mistral/ Together/Ollama/LM Studio أو عنوان يدوي)، برقائق بجانب
 * المدمجين وزر «+ مزوّد»، وسجل مستقل لكل مزوّد (provider: custom:<id>)، ومفتاح مشفر لكل مزوّد لا
 * يدخل المزامنة/النسخ الاحتياطي أبداً. https دائماً إلا مضيفاً محلياً بموافقة صريحة
 * (CustomProviders).
 *
 * <p>سياق المهام المرفق اختياري: عناوين/أولويات/تواريخ/حالة فقط، دون ملاحظات. المشاركة الخارجية
 * خيار ثانوي صغير داخل قسم الإعدادات فقط.
 */
public class AssistantActivity extends BaseActivity {

    /**
     * عقد فتح صفحة إعدادات إضافة الذكاء مباشرة (0.6.31): ضغط «الذكاء الاصطناعي» في الإعدادات
     * الرئيسية يصل هنا فيُفتح حوار إعدادات المزوّد (اختيار مزوّد/نموذج/ مفتاح/مزوّد مخصص/وكيل)
     * فوراً بلا صفحة وسيطة.
     */
    public static final String EXTRA_OPEN_AI_SETTINGS = "open_ai_settings";

    /** نية فتح صفحة إعدادات الذكاء مباشرة من الإعدادات. */
    public static Intent aiSettingsIntent(android.content.Context context) {
        Intent intent = new Intent(context, AssistantActivity.class);
        intent.putExtra(EXTRA_OPEN_AI_SETTINGS, true);
        return intent;
    }

    /** المدمجون القابلون للاختيار: Meta/Gemini/ChatGPT فقط (بلا مساعدي). */
    private static final String[] PROVIDERS = AiLogic.builtinApiProviders();

    private static final int HISTORY_LOAD = 200;

    private String provider;
    private boolean busy = false; // بثّ جارٍ أو اختبار اتصال
    private boolean resumed = false;
    private boolean settingsOpen = false;
    private List<ChatMessage> messages = new ArrayList<>();

    // نافذة عرض المحادثة الطويلة (6.2): تُبنى فقاعات آخر shownMessages
    // رسالة فقط، و«تحميل الأقدم» يوسّعها. تُصفَّر عند تبديل المزوّد أو
    // مسح المحادثة، وتبقى موسّعة أثناء الإرسال/البثّ حتى لا يقفز العرض.
    private int shownMessages = ChatFormat.PAGE_SIZE;
    private String windowProvider;

    private final AssistantUi.BubbleListener bubbleListener =
            new AssistantUi.BubbleListener() {
                @Override
                public void onReviewActions(String text) {
                    handleAssistantActions(text);
                }

                @Override
                public void onAddTasks(String text) {
                    handleProposedTasks(text);
                }

                @Override
                public void onCopy(String text) {
                    copyText(text);
                }

                @Override
                public void onRetry() {
                    retryLastRequest();
                }

                @Override
                public void onRetryButton(Button retry) {
                    registerBusySensitive(retry);
                }
            };

    // حالة البثّ الجاري
    private AiClient.RequestHandle streamHandle;
    private TextView streamingText;
    private String streamingPartial = "";
    private boolean streamingSaved = true;
    private boolean streamExpectTasks = false;
    private boolean streamExpectActions = false;
    private boolean retryExpectActions = false;
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean retryExpectTasks = false;

    private View rootView;

    private DrawerUi drawerUi;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (drawerUi == null) return super.dispatchTouchEvent(event);
        return drawerUi.dispatchTouchEvent(
                event,
                new DrawerUi.TouchFallback() {
                    @Override
                    public boolean dispatch(android.view.MotionEvent ev) {
                        return dispatchToBase(ev);
                    }
                });
    }

    private boolean dispatchToBase(android.view.MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected boolean isSwipeNavBlocked() {
        return drawerUi != null && drawerUi.isSwipeNavBlocked();
    }

    @Override
    public void onBackPressed() {
        // لا بحث في المساعد (0.6.29): الدرج ثم الرجوع
        if (drawerUi != null && drawerUi.handleBackPressed()) return;
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drawerUi != null) drawerUi.onConfigurationChanged(newConfig);
    }

    private View bottomNavView;
    private View quickActionsView;
    private boolean imeCompact = false;
    private ScrollView messagesScroll;
    private LinearLayout messagesColumn;
    private TextView providerNote;
    // إعدادات المزوّد في حوار قابل للتمرير، لا لوحة داخل الشاشة:
    // اللوحة القديمة (340dp ثابتة) كانت تدفع المحادثة والإدخال خارج الشاشة.
    private AlertDialog settingsDialog;
    private LinearLayout settingsPanel;
    private String settingsBuiltFor;
    private TextView settingsStatus;
    private CheckBox attachCheck;
    private EditText inputField;
    private Button sendButton;
    // مرفقات الذكاء (0.6.38): معلّقة قبل الإرسال، وصادرة مع الطلب
    private final List<AiAttachmentLogic.Item> pendingAiAttachments = new ArrayList<>();
    private List<AiAttachmentLogic.Item> outgoingAiAttachments;
    private LinearLayout attachmentChipsRow;
    private java.io.File aiCameraFile;
    private static final int REQ_AI_IMAGE = 7301;
    private static final int REQ_AI_FILE = 7302;
    private static final int REQ_AI_CAMERA = 7303;
    private Button stopButton;
    private LinearLayout statusRow;
    private TextView statusText;

    // حقول إعدادات المزوّد الحالي (null عند إغلاق القسم قبل بنائه)
    private EditText keyField;
    private EditText modelField;
    private Button deleteKeyButton;

    // نموذج مزوّد مخصص قيد التحرير في حوار الإعدادات (null = لا نموذج؛
    // id فارغ = مزوّد جديد لم يُحفظ بعد). مستقل عن المزوّد الحالي حتى
    // يمكن تعديل مزوّد معطّل أو غير مختار دون تبديل المحادثة.
    private CustomProviders.Provider customDraft;
    private EditText customNameField;
    private EditText customBaseUrlField;
    private CheckBox customInsecureCheck;
    private CheckBox customEnabledCheck;

    private LinearLayout chipRow;
    private final List<Button> chipButtons = new ArrayList<>();
    private final List<String> chipProviders = new ArrayList<>();
    private final List<View> busySensitive = new ArrayList<>();
    private final List<View> settingsSensitive = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppPrefs.migrateLegacyAiModels(this); // ترحيل 4.2 لمرة واحدة
        provider = resolveSelectableProvider(AppPrefs.aiProvider(this));
        rememberProvider(provider);
        // إعادة إنشاء (لغة/مظهر): نافذة الرسائل المعروضة
        // ومسودة الإدخال كما تركها المستخدم، وموضع التمرير
        // يستعيده BaseActivity قبل أول رسم بدل قفز للأسفل.
        String inputDraft = null;
        if (savedInstanceState != null) {
            shownMessages =
                    Math.max(
                            ChatFormat.PAGE_SIZE,
                            savedInstanceState.getInt("shownMessages", ChatFormat.PAGE_SIZE));
            inputDraft = savedInstanceState.getString("inputDraft");
        }
        drawerUi =
                new DrawerUi(
                        this,
                        DrawerLogic.SECTION_ASSISTANT,
                        new DrawerUi.Host() {
                            @Override
                            public boolean canActivateItem(String item) {
                                // بث جارٍ: مزامنة فقط؛ لغة/ثيم/
                                // إعدادات وكل مغادرة ممنوعة (0.6.29)
                                return !busy || DrawerLogic.ITEM_SYNC.equals(item);
                            }

                            @Override
                            public void onDrawerBlocked(String item) {
                                toast("جارٍ استلام الرد…");
                            }
                        });
        setContentView(buildUi());
        drawerUi.attach(rootView);
        if (inputDraft != null && !inputDraft.isEmpty() && inputField != null) {
            inputField.setText(inputDraft);
            inputField.setSelection(inputDraft.length());
        }
        refreshChips();
        refreshProviderNote();
        loadMessages();
        renderMessages(savedInstanceState == null);
        updateIdleStatus();
        handlePrefillIntent(getIntent());
        openAiSettingsIfRequested(getIntent());
    }

    /**
     * فتح إعدادات الذكاء إن طلبتها النية، مرة واحدة: يُزال المعامل فوراً فلا يعيد فتحها تدوير/إعادة
     * إنشاء لغة بعد إغلاقها، وتبقى المحادثة خلفها كما هي.
     */
    private void openAiSettingsIfRequested(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_AI_SETTINGS, false)) {
            return;
        }
        intent.removeExtra(EXTRA_OPEN_AI_SETTINGS);
        // بعد إرفاق النافذة (وصول من onCreate) لا قبلها
        if (rootView != null) {
            rootView.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                openSettingsDialog();
                            }
                        }
                    });
        } else {
            openSettingsDialog();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("shownMessages", shownMessages);
        outState.putString("inputDraft", inputField == null ? "" : inputField.getText().toString());
    }

    /**
     * بثّ جارٍ لا تحتمل إعادة الإنشاء (فقاعة الرد وطلب الشبكة مربوطان بهذه النسخة): تبقى الشاشة
     * بلغتها حتى ينتهي البثّ ثم تُعاد تهيئتها فوراً من setBusy(false).
     */
    @Override
    protected boolean canRecreateForLanguage() {
        return !busy;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // لغة قديمة: إعادة تهيئة أولاً والجديدة تعالج النص
        // المشارك من getIntent؛ أثناء بثّ جارٍ يُعالج الآن
        // حتى لا يضيع النص المشارك.
        if (recreateForLanguageIfStale()) return;
        handlePrefillIntent(intent);
        openAiSettingsIfRequested(intent);
    }

    /** نص مشارك من تطبيق آخر (5.0): تعبئة أو استخراج مهام مباشرة. */
    private void handlePrefillIntent(Intent intent) {
        if (intent == null) return;
        String prefill = intent.getStringExtra("assistant_prefill_text");
        String action = intent.getStringExtra("assistant_action");
        intent.removeExtra("assistant_prefill_text");
        intent.removeExtra("assistant_action");
        if (prefill == null || prefill.trim().isEmpty()) return;
        if ("extract_tasks".equals(action)) {
            dispatch(prefill, true);
        } else if (inputField != null) {
            inputField.setText(prefill);
            inputField.setSelection(prefill.length());
            inputField.requestFocus();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        // نتيجة الكلام تُدرج في حقل الرسالة للمراجعة لا تُرسل.
        handleSpeechResult(requestCode, resultCode, data);
        handleAiAttachmentResult(requestCode, resultCode, data);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // نسخة مغادِرة لإعادة تهيئة اللغة: الجديدة تتولى.
        if (isLanguageRecreatePending()) return;
        resumed = true;
        if (drawerUi != null) drawerUi.onResume();
        if (rootView != null) rootView.requestApplyInsets();
        // مزوّد محفوظ ملغي (مساعدي) أو مخصص حُذف/عُطّل: رجوع آمن
        // لمزوّد API صالح دون شاشة فارغة.
        if (!busy && !isSelectableProvider(provider)) {
            provider = fallbackProvider();
            rememberProvider(provider);
            loadMessages();
            renderMessages(true);
        }
        refreshChips();
        refreshProviderNote();
        updateIdleStatus();
        checkPendingRoutineActions();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (settingsDialog != null) {
            settingsDialog.dismiss();
            settingsDialog = null;
        }
        // إن غادر المستخدم أثناء البثّ نحفظ ما وصل قبل الإيقاف.
        if (streamHandle != null
                && !streamingSaved
                && streamingPartial != null
                && !streamingPartial.trim().isEmpty()) {
            streamingSaved = true;
            insertChatMessage(provider, "assistant", streamingPartial.trim());
        }
        if (streamHandle != null) streamHandle.cancel();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        if (drawerUi != null) drawerUi.detach();
        super.onDestroy();
    }

    private static boolean isBuiltInProvider(String p) {
        for (String known : PROVIDERS) {
            if (known.equals(p)) return true;
        }
        return false;
    }

    /** مدمج، أو مخصص موجود ومفعّل (رقائقه ظاهرة وقابل للمحادثة). */
    private boolean isSelectableProvider(String p) {
        if (isBuiltInProvider(p)) return true;
        CustomProviders.Provider custom = customProviderFor(p);
        return custom != null && custom.enabled;
    }

    /**
     * مزوّد صالح للعرض من قيمة محفوظة: الصالح كما هو، وإلا آخر مزوّد API مستخدم (يُتتبَّع في
     * ai_last_api_provider منذ هذا الإصدار؛ قبله لا سجل له فلا يُخترع)، وإلا Gemini بمفتاحه، وإلا
     * مدمج بمفتاح، وإلا Meta — رقائق وإعدادات مفتاح ظاهرة دائماً.
     */
    private String resolveSelectableProvider(String saved) {
        if (isSelectableProvider(saved)) return saved;
        String last = AppPrefs.get(this).getString("ai_last_api_provider", null);
        if (!isSelectableProvider(last)) last = null;
        return AiLogic.resolveDefaultProvider(
                saved,
                last,
                SecureKeyStore.hasKey(this, AiLogic.PROVIDER_META),
                SecureKeyStore.hasKey(this, AiLogic.PROVIDER_GEMINI),
                SecureKeyStore.hasKey(this, AiLogic.PROVIDER_OPENAI));
    }

    /** بديل آمن عند حذف/تعطيل الحالي: نفس منطق الافتراضي أعلاه. */
    private String fallbackProvider() {
        return resolveSelectableProvider(null);
    }

    /** حفظ المزوّد الحالي وتذكّره كآخر مزوّد API مستخدم. */
    private void rememberProvider(String p) {
        if (p == null) return;
        AppPrefs.setAiProvider(this, p);
        if (isSelectableProvider(p)) {
            AppPrefs.get(this).edit().putString("ai_last_api_provider", p).apply();
        }
    }

    /** سجل المزوّد المخصص لقيمة إعداد، أو null للمدمجين/المحذوف. */
    private CustomProviders.Provider customProviderFor(String setting) {
        String id = AiLogic.customIdFromSetting(setting);
        return id == null ? null : CustomProviders.find(this, id);
    }

    private CustomProviders.Provider currentCustom() {
        return customProviderFor(provider);
    }

    /** اسم العرض: اسم المخصص كما كتبه المستخدم، وإلا اسم المدمج. */
    private String providerDisplayName(String setting) {
        CustomProviders.Provider custom = customProviderFor(setting);
        if (custom != null && custom.name != null && !custom.name.trim().isEmpty()) {
            return custom.name.trim();
        }
        return AiLogic.providerLabel(setting, AppPrefs.language(this));
    }

    /** اسم تخزين المفتاح المشفر لأي مزوّد (للمخصص: custom_<id>). */
    private static String keyStoreNameFor(String setting) {
        String id = AiLogic.customIdFromSetting(setting);
        return id == null ? setting : CustomProviders.keyStoreName(id);
    }

    private String chatProvider() {
        return AiLogic.chatProviderFor(provider);
    }

    // ---------- بناء الواجهة ----------

    /**
     * تخطيط ثابت مضمون الظهور: كل صف ثابت له ارتفاع dp محدد لا يتضخم مع خط النظام أو حشوة خط Noto
     * Kufi، ومنطقة الرسائل وحدها بوزن 1 تمتص الفرق. لا عنصر ثابت يستطيع دفع الإدخال خارج الشاشة،
     * والإعدادات حوار لا لوحة داخل العمود.
     */
    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setGravity(Gravity.TOP);
        root.setBackgroundColor(bg);
        rootView = root;
        applyInsets(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(14), dp(6), dp(14), dp(6));
        root.addView(
                column, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bottomNavView = buildBottomNav("assistant");
        root.addView(bottomNavView, lpMatch());

        // الترويسة المدمجة: عنوان سطر واحد + مسح/إعدادات بهدف لمس 48dp
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(drawerUi.menuButton(ink));
        TextView title = text("المساعد الذكي", CardStyleLogic.headerTitleSp(false), ink, true);
        title.setSingleLine(false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false);
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button viewButton = smallButton(t("العرض"), teal);
        viewButton.setContentDescription(t("طريقة عرض المحادثة"));
        viewButton.setSingleLine(true);
        viewButton.setEllipsize(TextUtils.TruncateAt.END);
        viewButton.setIncludeFontPadding(false);
        viewButton.setMinWidth(dp(52));
        viewButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showChatViewDialog();
                    }
                });
        LinearLayout.LayoutParams viewLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        viewLp.setMarginStart(dp(4));
        header.addView(viewButton, viewLp);
        Button clearButton = smallButton(t("مسح"), red);
        clearButton.setContentDescription(t("مسح المحادثة"));
        clearButton.setSingleLine(true);
        clearButton.setEllipsize(TextUtils.TruncateAt.END);
        clearButton.setIncludeFontPadding(false);
        clearButton.setMinWidth(dp(52));
        clearButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        confirmClearChat();
                    }
                });
        registerBusySensitive(clearButton);
        LinearLayout.LayoutParams clearLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearLp.setMarginStart(dp(4));
        header.addView(clearButton, clearLp);
        Button settingsButton = smallButton(t("الإعدادات"), teal);
        settingsButton.setContentDescription(t("الإعدادات"));
        settingsButton.setSingleLine(true);
        settingsButton.setEllipsize(TextUtils.TruncateAt.END);
        settingsButton.setIncludeFontPadding(false);
        settingsButton.setMinWidth(dp(52));
        settingsButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        toggleSettings();
                    }
                });
        LinearLayout.LayoutParams settingsBtnLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        settingsBtnLp.setMarginStart(dp(4));
        header.addView(settingsButton, settingsBtnLp);
        header.setMinimumHeight(dp(52));
        column.addView(header, lpMatch());
        // صف اختيار المزوّد ظاهر دائماً تحت الترويسة مباشرة، بارتفاع ثابت
        LinearLayout.LayoutParams chipsLp = lpMatch();
        chipsLp.topMargin = dp(6);
        column.addView(buildProviderChips(), chipsLp);

        // شارة حالة مختصرة: سطران كحد أقصى مع قصّ، والشرح الطويل في
        // حوار الإعدادات. الضغط عليها يفتح الإعدادات مباشرة.
        providerNote = AssistantUi.note(this, "");
        providerNote.setMaxLines(2);
        providerNote.setEllipsize(TextUtils.TruncateAt.END);
        providerNote.setIncludeFontPadding(false);
        providerNote.setPadding(dp(2), dp(4), dp(2), dp(4));
        providerNote.setMinHeight(dp(32));
        providerNote.setClickable(true);
        providerNote.setFocusable(true);
        providerNote.setContentDescription(t("حالة المزوّد الحالي، اضغط لفتح الإعدادات"));
        providerNote.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        openSettingsDialog();
                    }
                });
        column.addView(providerNote, lpMatchTop(2));

        // منطقة الرسائل: العنصر الوحيد بوزن 1، بين المزوّد والأزرار السريعة
        messagesColumn = new LinearLayout(this);
        messagesColumn.setOrientation(LinearLayout.VERTICAL);
        messagesColumn.setLayoutDirection(layoutDir());
        messagesColumn.setGravity(Gravity.TOP);
        messagesColumn.setPadding(dp(2), dp(6), dp(2), dp(16));
        messagesScroll = new ScrollView(this);
        messagesScroll.setLayoutDirection(layoutDir());
        messagesScroll.setFillViewport(true);
        messagesScroll.setClipToPadding(false);
        messagesScroll.addView(messagesColumn);
        LinearLayout.LayoutParams messagesLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        messagesLp.topMargin = dp(2);
        column.addView(messagesScroll, messagesLp);

        // أزرار سريعة: صف أفقي واحد قابل للتمرير بارتفاع ثابت
        quickActionsView = buildQuickActions();
        LinearLayout.LayoutParams quickLp = lpMatch();
        quickLp.topMargin = dp(6);
        column.addView(quickActionsView, quickLp);

        // إرفاق السياق: صف مدمج صغير بارتفاع ثابت ونص لا ينكسر
        attachCheck = checkRow("إرفاق مهامي كسياق", AppPrefs.aiAttachTasks(this));
        attachCheck.setTextSize(13.5f);
        attachCheck.setSingleLine(true);
        attachCheck.setEllipsize(TextUtils.TruncateAt.END);
        attachCheck.setIncludeFontPadding(false);
        attachCheck.setContentDescription(t("إرفاق مهامي كسياق"));
        attachCheck.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        AppPrefs.setAiAttachTasks(AssistantActivity.this, isChecked);
                    }
                });
        attachCheck.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams attachLp = lpMatch();
        attachLp.topMargin = dp(2);
        column.addView(attachCheck, attachLp);

        // سطر الحالة: يكتب… / جارٍ استلام الرد / زر إيقاف البث
        statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setLayoutDirection(layoutDir());
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(teal));
        statusRow.addView(progress, new LinearLayout.LayoutParams(dp(22), dp(22)));
        statusText = text("", 13, muted, false);
        statusText.setMaxLines(2);
        statusText.setEllipsize(TextUtils.TruncateAt.END);
        statusText.setIncludeFontPadding(false);
        LinearLayout.LayoutParams statusLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        statusLp.setMarginStart(dp(8));
        statusRow.addView(statusText, statusLp);
        stopButton = secondaryButton("إيقاف", red);
        stopButton.setTextSize(13.5f);
        stopButton.setSingleLine(true);
        stopButton.setIncludeFontPadding(false);
        stopButton.setMinWidth(dp(64));
        stopButton.setPadding(dp(14), dp(6), dp(14), dp(6));
        stopButton.setContentDescription(t("إيقاف الرد الجاري"));
        stopButton.setVisibility(View.GONE);
        stopButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        stopStreaming(v);
                    }
                });
        // ارتفاع حر: الثابت 40 كان يقصّ زر الإيقاف عند خط كبير
        statusRow.addView(
                stopButton,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        statusRow.setVisibility(View.GONE);
        statusRow.setMinimumHeight(dp(44));
        LinearLayout.LayoutParams statusRowLp = lpMatch();
        statusRowLp.topMargin = dp(4);
        column.addView(statusRow, statusRowLp);

        // حقل الإدخال + إرسال
        // الإدخال مثبّت أسفل العمود فوق التنقّل، وadjustResize + حشوة
        // لوحة المفاتيح في طبقة الحواف الموحّدة يبقيانه ظاهراً مع لوحة المفاتيح
        attachmentChipsRow = new LinearLayout(this);
        attachmentChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        attachmentChipsRow.setLayoutDirection(layoutDir());
        attachmentChipsRow.setVisibility(View.GONE);
        column.addView(attachmentChipsRow, lpMatchTop(6));
        renderAttachmentChips();

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setLayoutDirection(layoutDir());
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputField = new EditText(this);
        inputField.setHint(t("اكتب رسالتك…"));
        inputField.setTypeface(appFont(false));
        inputField.setTextSize(15);
        inputField.setTextColor(ink);
        inputField.setHintTextColor(muted);
        inputField.setLayoutDirection(layoutDir());
        inputField.setTextDirection(textDir());
        inputField.setIncludeFontPadding(false);
        inputField.setMinHeight(dp(48));
        inputField.setPadding(dp(14), dp(10), dp(14), dp(10));
        inputField.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_BUBBLE));
        inputField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        inputField.setMinLines(1);
        inputField.setMaxLines(3);
        inputField.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        inputRow.addView(
                inputField,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // ميكروفون رسالة (6.12-beta): النص المنطوق يُدرج في
        // الحقل للمراجعة/التعديل ولا يُرسل تلقائياً؛ يبقى
        // متاحاً أثناء البث لكتابة مسودة تالية بالصوت.
        Button attachButton = smallButton("📎", teal);
        attachButton.setContentDescription(t("إرفاق صورة أو ملف أو تصوير للذكاء"));
        attachButton.setTextSize(17);
        attachButton.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams aiAttachLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        aiAttachLp.setMarginStart(dp(8));
        attachButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showAttachOptions();
                    }
                });
        inputRow.addView(attachButton, aiAttachLp);
        Button micButton = speechMicButton(inputField, SpeechInputLogic.TARGET_ASSISTANT);
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        micLp.setMarginStart(dp(8));
        inputRow.addView(micButton, micLp);
        sendButton = primaryButton("إرسال");
        sendButton.setContentDescription(t("إرسال"));
        sendButton.setSingleLine(true);
        sendButton.setEllipsize(TextUtils.TruncateAt.END);
        sendButton.setIncludeFontPadding(false);
        sendButton.setMinWidth(dp(72));
        LinearLayout.LayoutParams sendLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sendLp.setMarginStart(dp(8));
        sendButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        sendCurrentMessage();
                    }
                });
        registerBusySensitive(sendButton);
        inputRow.addView(sendButton, sendLp);
        column.addView(inputRow, lpMatchTop(6));

        return root;
    }

    /**
     * لوحة المفاتيح عبر طبقة الحواف الموحّدة في BaseActivity (كانت هنا نسخة خاصة بسقوف مختلفة عن
     * بقية الشاشات): عند فتحها تُخفى الصفوف الثانوية فيبقى الترويسة والمزوّد والرسائل والإدخال
     * ظاهرين، وتعود عند إغلاقها.
     */
    @Override
    protected void onImeVisibilityChanged(boolean visible) {
        setImeCompact(visible);
        if (visible) scrollMessagesToBottom();
    }

    private void setImeCompact(boolean compact) {
        if (imeCompact == compact) return;
        imeCompact = compact;
        int visibility = compact ? View.GONE : View.VISIBLE;
        if (providerNote != null) providerNote.setVisibility(visibility);
        if (quickActionsView != null) quickActionsView.setVisibility(visibility);
        if (attachCheck != null) attachCheck.setVisibility(visibility);
        if (bottomNavView != null) bottomNavView.setVisibility(visibility);
    }

    /**
     * صف رقائق المزوّدين: المدمجون الثلاثة (Meta/Gemini/ChatGPT) ثم المخصصون المفعّلون بترتيبهم ثم
     * زر «+ مزوّد» واضح. قابل للتمرير أفقياً حتى لا تنضغط الرقائق مهما كثر المخصصون، بارتفاع ثابت
     * كسائر الصفوف.
     */
    private View buildProviderChips() {
        chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(layoutDir());
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        // هوامش طرفية داخل الصف: «+ مزوّد» وآخر رقاقة كاملان
        // عند طرف التمرير، والبداية من أول مزوّد في RTL/LTR.
        chipRow.setPadding(dp(2), dp(2), dp(12), dp(2));
        return horizontalScrollRow(chipRow, 0);
    }

    /** يعيد بناء الرقائق من القائمة الحالية ويظلّل المختار. */
    private void refreshChips() {
        if (chipRow == null) return;
        busySensitive.removeAll(chipButtons);
        chipButtons.clear();
        chipProviders.clear();
        chipRow.removeAllViews();
        List<String> settings = new ArrayList<>();
        for (String builtIn : PROVIDERS) settings.add(builtIn);
        for (CustomProviders.Provider custom :
                CustomProviders.enabledOnly(CustomProviders.load(this))) {
            settings.add(custom.settingValue());
        }
        for (int i = 0; i < settings.size(); i++) {
            final String setting = settings.get(i);
            String label = providerDisplayName(setting);
            Button chip =
                    AssistantUi.providerChip(this, label, I18n.tf(this, "اختيار مزوّد %s", label));
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            selectProvider(setting);
                        }
                    });
            AssistantUi.styleChip(this, chip, setting.equals(provider));
            chipButtons.add(chip);
            chipProviders.add(setting);
            registerBusySensitive(chip);
            chip.setMinimumHeight(dp(48));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(6));
            chipRow.addView(chip, lp);
        }
        Button add = AssistantUi.providerChip(this, t("+ مزوّد"), t("إضافة مزوّد ذكاء مخصص"));
        add.setTextColor(indigo);
        add.setBackground(roundedBorder(surface, indigo, 14));
        add.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        openAddCustomProvider();
                    }
                });
        registerBusySensitive(add);
        add.setMinimumHeight(dp(48));
        add.setMinWidth(dp(DisplayLogic.chipMinWidthDp(t("+ مزوّد"), effectiveFontScale())));
        LinearLayout.LayoutParams addLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.setMarginStart(dp(6));
        chipRow.addView(add, addLp);
    }

    /** «+ مزوّد»: نموذج إضافة فارغ بقوالب جاهزة داخل حوار الإعدادات. */
    private void openAddCustomProvider() {
        if (busy) return;
        customDraft = new CustomProviders.Provider(null, "", "", "");
        refreshSettingsPanel();
        openSettingsDialog();
    }

    private void registerBusySensitive(View view) {
        busySensitive.add(view);
        view.setEnabled(!busy);
        view.setAlpha(busy ? 0.55f : 1f);
    }

    private void registerSettingsSensitive(View view) {
        settingsSensitive.add(view);
        view.setEnabled(!busy);
        view.setAlpha(busy ? 0.55f : 1f);
    }

    // ---------- اختيار المزوّد وملاحظته ----------

    private void selectProvider(String p) {
        if (busy || p.equals(provider)) return;
        if (!isSelectableProvider(p)) return;
        customDraft = null;
        provider = p;
        rememberProvider(p);
        refreshChips();
        refreshProviderNote();
        if (settingsOpen) refreshSettingsPanel();
        loadMessages();
        renderMessages(true);
        updateIdleStatus();
    }

    /**
     * شارة حالة مختصرة (سطران كحد أقصى مع قصّ في التخطيط). الشرح الكامل موجود في حوار الإعدادات
     * والحالة الفارغة، حتى لا تلتهم الملاحظة الشاشة كما في التخطيط القديم.
     */
    private void refreshProviderNote() {
        if (providerNote == null) return;
        String label = providerDisplayName(provider);
        boolean hasKey = SecureKeyStore.hasKey(this, keyStoreNameFor(provider));
        CustomProviders.Provider custom = currentCustom();
        if (custom != null) {
            String model =
                    custom.model == null || custom.model.trim().isEmpty()
                            ? t("بلا نموذج مختار")
                            : custom.model.trim();
            if (hasKey) {
                providerNote.setText(
                        I18n.tf(this, "✓ %s (%s) — رد فوري داخل التطبيق.", label, model));
                providerNote.setTextColor(muted);
            } else if (custom.isLocal()) {
                providerNote.setText(I18n.tf(this, "%s (%s) — خادم محلي بلا مفتاح.", label, model));
                providerNote.setTextColor(muted);
            } else {
                providerNote.setText(I18n.tf(this, "%s بلا مفتاح API — اضغط هنا للإضافة.", label));
                providerNote.setTextColor(amber);
            }
            return;
        }
        providerNote.setText(
                hasKey
                        ? I18n.tf(this, "✓ %s — رد فوري داخل التطبيق.", label)
                        : I18n.tf(this, "%s بلا مفتاح API — اضغط هنا للإضافة.", label));
        providerNote.setTextColor(hasKey ? muted : amber);
    }

    // ---------- عرض المحادثة ----------

    private void loadMessages() {
        if (!chatProvider().equals(windowProvider)) {
            windowProvider = chatProvider();
            shownMessages = ChatFormat.PAGE_SIZE;
        }
        TaskDb db = new TaskDb(this);
        try {
            messages = db.chatFor(chatProvider(), HISTORY_LOAD);
        } finally {
            db.close();
        }
    }

    /** اختيار عرض المحادثة وحجم خطها المستقل (محفوظ محلياً). */
    private void showChatViewDialog() {
        final int[] fontPcts = {85, 100, 115, 130};
        String[] fontNames = {
            "خط محادثة صغير", "خط محادثة افتراضي", "خط محادثة كبير", "خط محادثة أكبر"
        };
        String[] items = new String[BackgroundLogic.CHAT_VIEW_COUNT + fontPcts.length];
        int currentView = UiPrefs.chatView(this);
        int currentFont = UiPrefs.chatFontPct(this);
        for (int i = 0; i < BackgroundLogic.CHAT_VIEW_COUNT; i++) {
            items[i] = (i == currentView ? "✓ " : "") + t(BackgroundLogic.CHAT_VIEW_NAMES_AR[i]);
        }
        for (int i = 0; i < fontPcts.length; i++) {
            items[BackgroundLogic.CHAT_VIEW_COUNT + i] =
                    (fontPcts[i] == currentFont ? "✓ " : "")
                            + I18n.tf(
                                    this, "%s (%s٪)", t(fontNames[i]), String.valueOf(fontPcts[i]));
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("طريقة عرض المحادثة"))
                .setItems(
                        items,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                if (w < BackgroundLogic.CHAT_VIEW_COUNT) {
                                    UiPrefs.setChatView(AssistantActivity.this, w);
                                } else {
                                    UiPrefs.setChatFontPct(
                                            AssistantActivity.this,
                                            fontPcts[w - BackgroundLogic.CHAT_VIEW_COUNT]);
                                }
                                renderMessages(false);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void renderMessages(boolean scrollToBottom) {
        messagesColumn.removeAllViews();
        streamingText = null;
        if (messages.isEmpty()) {
            String label = providerDisplayName(provider);
            String hint =
                    I18n.tf(
                            this,
                            currentCustom() != null && currentCustom().isLocal()
                                    ? "اكتب رسالتك بالأسفل وسيرد %s فوراً هنا من خادمك المحلي. جرّب"
                                          + " أحد الأمثلة:"
                                    : "اكتب رسالتك بالأسفل وسيرد %s فوراً هنا بمفتاحك. جرّب أحد"
                                          + " الأمثلة:",
                            label);
            messagesColumn.addView(
                    AssistantUi.buildEmptyState(this, label, hint, inputField), lpMatchTop(6));
        } else {
            int start = ChatFormat.windowStart(messages.size(), shownMessages);
            if (start > 0) {
                Button older =
                        secondaryButton(
                                I18n.tf(this, "تحميل الأقدم (%s)", String.valueOf(start)), teal);
                older.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                loadOlderMessages();
                            }
                        });
                messagesColumn.addView(older, lpMatchTop(6));
            }
            for (int i = start; i < messages.size(); i++) {
                ChatMessage message = messages.get(i);
                if (message.hidden) continue;
                messagesColumn.addView(
                        AssistantUi.buildBubble(this, message, bubbleListener),
                        lpMatchTop(UiPrefs.chatView(this) == BackgroundLogic.CHAT_COMPACT ? 2 : 8));
            }
        }
        if (scrollToBottom) scrollMessagesToBottom();
    }

    /**
     * توسيع نافذة العرض دفعة أقدم مع إبقاء موضع التمرير تقريباً: نعوّض فرق ارتفاع المحتوى بعد إعادة
     * البناء فوق الموضع الحالي.
     */
    private void loadOlderMessages() {
        // أثناء البثّ لا نعيد البناء حتى لا تختفي فقاعة الرد الجارية.
        if (busy) return;
        if (ChatFormat.olderCount(messages.size(), shownMessages) == 0) return;
        final int oldScrollY = messagesScroll == null ? 0 : messagesScroll.getScrollY();
        final int oldHeight = messagesColumn.getHeight();
        shownMessages = ChatFormat.nextShown(messages.size(), shownMessages);
        renderMessages(false);
        if (messagesScroll != null) {
            messagesScroll.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            int delta = messagesColumn.getHeight() - oldHeight;
                            messagesScroll.scrollTo(0, Math.max(0, oldScrollY + delta));
                        }
                    });
        }
    }

    /** فقاعة تنبيه مؤقتة (خطأ/نتيجة اختبار) لا تُحفظ في السجل. */
    private void addNoticeBubble(String notice, final boolean withRetry) {
        View row = AssistantUi.noticeBubble(this, notice, withRetry, bubbleListener);
        messagesColumn.addView(row, lpMatchTop(8));
        scrollMessagesToBottom();
    }

    private void scrollMessagesToBottom() {
        if (messagesScroll == null) return;
        messagesScroll.post(
                new Runnable() {
                    @Override
                    public void run() {
                        messagesScroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
    }

    private void copyText(String value) {
        if (value == null || value.trim().isEmpty()) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            toast("تعذّر الوصول إلى الحافظة على هذا الجهاز.");
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(t("رسالة المساعد الذكي"), value));
        toast("نُسخت الرسالة.");
    }

    // ---------- الحالة والانشغال ----------

    private void setBusy(boolean value) {
        busy = value;
        for (View view : busySensitive) {
            view.setEnabled(!value);
            view.setAlpha(value ? 0.55f : 1f);
        }
        for (View view : settingsSensitive) {
            view.setEnabled(!value);
            view.setAlpha(value ? 0.55f : 1f);
        }
        if (deleteKeyButton != null) {
            // زر حذف مفتاح النموذج المعروض: مدمج حالي أو مسودة مخصصة محفوظة.
            String keyOwner =
                    customDraft != null
                            ? (customDraft.id == null
                                    ? null
                                    : AiLogic.customSetting(customDraft.id))
                            : provider;
            boolean canDelete =
                    !value
                            && keyOwner != null
                            && AiLogic.needsApiKey(keyOwner)
                            && SecureKeyStore.hasKey(this, keyStoreNameFor(keyOwner));
            deleteKeyButton.setEnabled(canDelete);
            deleteKeyButton.setAlpha(canDelete ? 1f : 0.55f);
        }
        // انتهى بثّ كان يمنع إعادة تهيئة لغة قديمة: الآن فوراً.
        if (!value) recreateForLanguageIfStale();
    }

    private void showStatus(String value, boolean showStop) {
        statusText.setText(value);
        statusText.setTextColor(muted);
        stopButton.setVisibility(showStop ? View.VISIBLE : View.GONE);
        stopButton.setEnabled(showStop);
        statusRow.setVisibility(View.VISIBLE);
    }

    private void hideStatus() {
        statusRow.setVisibility(View.GONE);
        stopButton.setVisibility(View.GONE);
    }

    private void updateIdleStatus() {
        if (statusRow == null || busy) return;
        hideStatus();
    }

    // ---------- الإرسال ----------

    /**
     * السهم الأخضر بعد التسجيل الصوتي (0.6.36): النص المفرّغ يُرسل إلى الذكاء فوراً مع حالة
     * إرسال/تنفيذ ظاهرة، بدل نقله لحقل الإدخال فقط. المقطع الصوتي لا يُرفق (متعرّف النظام لا يسلّم
     * ملفاً وعميل المزوّدين نصّي). إن تعذّر الإرسال (انشغال/مفتاح) يبقى النص في الحقل فلا يضيع.
     */
    @Override
    protected boolean onVoiceTextAccepted(String spoken, String mergedText) {
        String prompt = mergedText == null ? "" : mergedText.trim();
        if (prompt.isEmpty()) return false;
        if (busy) {
            toast(t("جارٍ الإرسال/التنفيذ… انتظر انتهاء الرد الحالي"));
            return false;
        }
        showStatus(t(VoiceSendLogic.SENDING_STATUS_AR), true);
        if (dispatch(prompt, false, ChatFormat.looksLikeActionCommand(prompt))) {
            inputField.setText("");
            return true;
        }
        hideStatus();
        return false;
    }

    // ---------- مرفقات الذكاء: صور وملفات وتصوير (0.6.38) ----------

    private void showAttachOptions() {
        if (pendingAiAttachments.size() >= AiAttachmentLogic.MAX_ATTACHMENTS) {
            toast(
                    I18n.tf(
                            this,
                            "الحد الأقصى %s مرفقات للرسالة.",
                            String.valueOf(AiAttachmentLogic.MAX_ATTACHMENTS)));
            return;
        }
        AiAttachUi.showBottomSheet(
                this,
                new AiAttachUi.Listener() {
                    @Override
                    public void onGallery() {
                        openInternalGallery();
                    }

                    @Override
                    public void onCamera() {
                        captureAiPhoto();
                    }

                    @Override
                    public void onFile() {
                        pickAiAttachment(false);
                    }
                });
    }

    private static final int REQ_AI_GALLERY_PERMISSION = 7304;

    /** معرض داخلي شبكي؛ إذن الصور عند الحاجة فقط. */
    private void openInternalGallery() {
        if (hasGalleryPermission()) {
            showInternalGallery();
            return;
        }
        String[] permissions =
                Build.VERSION.SDK_INT >= 34
                        ? new String[] {
                            android.Manifest.permission.READ_MEDIA_IMAGES,
                            android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                        }
                        : Build.VERSION.SDK_INT >= 33
                                ? new String[] {android.Manifest.permission.READ_MEDIA_IMAGES}
                                : new String[] {android.Manifest.permission.READ_EXTERNAL_STORAGE};
        requestPermissions(permissions, REQ_AI_GALLERY_PERMISSION);
    }

    private boolean hasGalleryPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES)
                            == PackageManager.PERMISSION_GRANTED
                    || (Build.VERSION.SDK_INT >= 34
                            && checkSelfPermission(
                                            android.Manifest.permission
                                                    .READ_MEDIA_VISUAL_USER_SELECTED)
                                    == PackageManager.PERMISSION_GRANTED);
        }
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_AI_GALLERY_PERMISSION) return;
        if (hasGalleryPermission()) {
            showInternalGallery();
        } else {
            // رفض الإذن: منتقي النظام بلا إذن كالمعتاد
            pickAiAttachment(true);
        }
    }

    private void showInternalGallery() {
        int remaining = AiAttachmentLogic.MAX_ATTACHMENTS - pendingAiAttachments.size();
        AiAttachUi.showGallery(
                this,
                Math.max(1, remaining),
                new AiAttachUi.GalleryListener() {
                    @Override
                    public void onPicked(List<Uri> uris) {
                        if (!uris.isEmpty()) {
                            importAiAttachmentsInBackground(uris, null);
                        }
                    }

                    @Override
                    public void onCamera() {
                        captureAiPhoto();
                    }

                    @Override
                    public void onSystemPicker() {
                        pickAiAttachment(true);
                    }
                });
    }

    private void pickAiAttachment(boolean imageOnly) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(imageOnly ? "image/*" : "*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(intent, imageOnly ? REQ_AI_IMAGE : REQ_AI_FILE);
        } catch (ActivityNotFoundException e) {
            toast(t("لا تطبيق ملفات متاح على الجهاز."));
        }
    }

    private void captureAiPhoto() {
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "attachments");
            if (!dir.exists()) dir.mkdirs();
            aiCameraFile =
                    new java.io.File(dir, "ai-camera-" + System.currentTimeMillis() + ".jpg");
            Uri uri = AttachmentProvider.uriFor(aiCameraFile);
            Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri);
            intent.addFlags(
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("photo", uri));
            startActivityForResult(intent, REQ_AI_CAMERA);
        } catch (ActivityNotFoundException e) {
            toast(t("لا تطبيق كاميرا متاح على الجهاز."));
        }
    }

    private void handleAiAttachmentResult(int requestCode, int resultCode, Intent data) {
        if (resultCode != RESULT_OK) return;
        if (requestCode == REQ_AI_CAMERA) {
            final java.io.File file = aiCameraFile;
            if (file == null || !file.isFile() || file.length() == 0) {
                toast(t("لم تصل صورة من الكاميرا."));
                return;
            }
            importAiAttachmentsInBackground(new ArrayList<Uri>(), file);
            return;
        }
        if (requestCode != REQ_AI_IMAGE && requestCode != REQ_AI_FILE) {
            return;
        }
        List<Uri> uris = new ArrayList<>();
        if (data != null && data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data != null && data.getData() != null) {
            uris.add(data.getData());
        }
        if (!uris.isEmpty()) {
            importAiAttachmentsInBackground(uris, null);
        }
    }

    private void importAiAttachmentsInBackground(
            final List<Uri> uris, final java.io.File cameraFile) {
        showStatus(t("جارٍ تجهيز المرفقات…"), false);
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final List<AiAttachmentLogic.Item> added = new ArrayList<>();
                                final List<String> errors = new ArrayList<>();
                                if (cameraFile != null) {
                                    AiAttachmentStore.Result r =
                                            AiAttachmentStore.importCameraFile(cameraFile);
                                    if (r.item != null) added.add(r.item);
                                    else if (r.errorAr != null) errors.add(r.errorAr);
                                }
                                for (Uri uri : uris) {
                                    AiAttachmentStore.Result r =
                                            AiAttachmentStore.importUri(
                                                    AssistantActivity.this, uri);
                                    if (r.item != null) added.add(r.item);
                                    else if (r.errorAr != null) errors.add(r.errorAr);
                                }
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                hideStatus();
                                                for (AiAttachmentLogic.Item item : added) {
                                                    if (pendingAiAttachments.size()
                                                            < AiAttachmentLogic.MAX_ATTACHMENTS) {
                                                        pendingAiAttachments.add(item);
                                                    }
                                                }
                                                renderAttachmentChips();
                                                if (!errors.isEmpty()) {
                                                    toast(errors.get(0));
                                                } else if (!added.isEmpty()) {
                                                    toast(
                                                            I18n.tf(
                                                                    AssistantActivity.this,
                                                                    "أُرفق %s. اكتب سؤالك وأرسل.",
                                                                    String.valueOf(added.size())));
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void renderAttachmentChips() {
        if (attachmentChipsRow == null) return;
        attachmentChipsRow.removeAllViews();
        attachmentChipsRow.setVisibility(pendingAiAttachments.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < pendingAiAttachments.size(); i++) {
            final int index = i;
            final AiAttachmentLogic.Item item = pendingAiAttachments.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setLayoutDirection(layoutDir());
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(roundedBorder(surfaceAlt, border, 16));
            card.setPadding(dp(6), dp(6), dp(8), dp(6));
            if (!item.imageBase64.isEmpty()) {
                android.widget.ImageView thumb = new android.widget.ImageView(this);
                try {
                    byte[] bytes =
                            android.util.Base64.decode(
                                    item.imageBase64.get(0), android.util.Base64.DEFAULT);
                    thumb.setImageBitmap(
                            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
                } catch (Exception ignored) {
                }
                thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                thumb.setContentDescription(t("عرض الصورة") + ": " + item.name);
                thumb.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                AiAttachUi.showImage(
                                        AssistantActivity.this, item.name, item.imageBase64.get(0));
                            }
                        });
                card.addView(thumb, new LinearLayout.LayoutParams(dp(54), dp(54)));
            } else {
                TextView icon = text(item.chipLabel(), 20, teal, false);
                icon.setGravity(Gravity.CENTER);
                card.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(54)));
            }
            TextView name = text(item.name, 12, ink, false);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(dp(110));
            LinearLayout.LayoutParams nameLp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            nameLp.setMarginStart(dp(8));
            card.addView(name, nameLp);
            if (!item.imageBase64.isEmpty()) {
                card.setClickable(true);
                card.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                AiAttachUi.showImage(
                                        AssistantActivity.this, item.name, item.imageBase64.get(0));
                            }
                        });
                Button view = smallButton("👁", teal);
                view.setContentDescription(t("عرض الصورة") + ": " + item.name);
                view.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                AiAttachUi.showImage(
                                        AssistantActivity.this, item.name, item.imageBase64.get(0));
                            }
                        });
                card.addView(view, new LinearLayout.LayoutParams(dp(40), dp(40)));
            }
            Button remove = smallButton("✕", red);
            remove.setContentDescription(I18n.tf(this, "إزالة المرفق %s", item.name));
            remove.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            if (index < pendingAiAttachments.size()) {
                                pendingAiAttachments.remove(index);
                            }
                            renderAttachmentChips();
                        }
                    });
            card.addView(remove, new LinearLayout.LayoutParams(dp(40), dp(40)));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(4);
            attachmentChipsRow.addView(card, lp);
        }
    }

    /**
     * نسخة سجل للإرسال: آخر رسالة مستخدم تحمل نص الملفات وصور المرفقات؛ السجل المحفوظ يبقى بأسماء
     * المرفقات فقط.
     */
    private List<ChatMessage> historyWithAttachments() {
        if (outgoingAiAttachments == null || outgoingAiAttachments.isEmpty()) {
            return messages;
        }
        List<ChatMessage> history = new ArrayList<>(messages);
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage msg = history.get(i);
            if ("user".equals(msg.role)) {
                ChatMessage copy =
                        new ChatMessage(
                                msg.uuid,
                                msg.provider,
                                msg.role,
                                AiAttachmentLogic.promptWithAttachments(
                                        stripAttachmentNames(msg.text), outgoingAiAttachments),
                                msg.createdAt);
                copy.aiImages = AiAttachmentLogic.allImages(outgoingAiAttachments);
                history.set(i, copy);
                break;
            }
        }
        return history;
    }

    private String stripAttachmentNames(String text) {
        if (text == null) return "";
        int at = text.lastIndexOf("\n📎 ");
        return at >= 0 ? text.substring(0, at) : text;
    }

    private void sendCurrentMessage() {
        if (busy) return;
        String prompt = inputField.getText().toString().trim();
        if (prompt.isEmpty() && !pendingAiAttachments.isEmpty()) {
            prompt = t("حلّل المرفقات وأخبرني بما فيها.");
        }
        if (prompt.isEmpty()) {
            toast("اكتب رسالتك أولاً أو اختر أحد الأزرار السريعة.");
            inputField.requestFocus();
            return;
        }
        if (dispatch(prompt, false, ChatFormat.looksLikeActionCommand(prompt))) {
            inputField.setText("");
        }
    }

    /**
     * يوجّه رسالة المستخدم للمزوّد الحالي ويحفظها في سجله. يعيد false إن لم تُقبل (مفتاح
     * مفقود/مزوّد معطّل) ليبقى النص.
     */
    private boolean dispatch(String prompt, boolean expectTasks) {
        return dispatch(prompt, expectTasks, false);
    }

    private boolean dispatch(String prompt, boolean expectTasks, boolean expectActions) {
        streamExpectActions = expectActions;
        if (busy) return false;
        CustomProviders.Provider custom = currentCustom();
        if (AiLogic.isCustomSetting(provider) && (custom == null || !custom.enabled)) {
            addNoticeBubble(
                    "هذا المزوّد المخصص محذوف أو معطّل. اختر مزوّداً آخر أو فعّله من «الإعدادات».",
                    false);
            return false;
        }
        String key = resolveKey(provider, typedKeyForCurrent());
        boolean keyOptional = custom != null && custom.isLocal();
        if ((key == null || key.trim().isEmpty()) && !keyOptional) {
            addNoticeBubble(
                    I18n.tf(
                            this,
                            custom != null
                                    ? "لا يوجد مفتاح API محفوظ لـ%s. أضف مفتاحك في «الإعدادات»"
                                          + " واحفظه، أو استخدم خادماً محلياً قد يعمل بلا مفتاح."
                                    : "لا يوجد مفتاح API محفوظ لـ%s. أضف مفتاحك في «الإعدادات»"
                                          + " واحفظه، أو استخدم المشاركة الخارجية الصغيرة هناك دون"
                                          + " مفتاح.",
                            providerDisplayName(provider)),
                    false);
            openSettingsDialog();
            return false;
        }
        if (custom != null && resolveModel(provider, typedModelForCurrent()).trim().isEmpty()) {
            addNoticeBubble(
                    I18n.tf(
                            this,
                            "لم تختر نموذجاً لدى %s بعد. افتح «الإعدادات» واضغط «جلب النماذج» واختر"
                                + " نموذجاً أو اكتبه يدوياً ثم احفظ.",
                            providerDisplayName(provider)),
                    false);
            openSettingsDialog();
            return false;
        }
        outgoingAiAttachments =
                pendingAiAttachments.isEmpty() ? null : new ArrayList<>(pendingAiAttachments);
        String storedPrompt = prompt + AiAttachmentLogic.namesLine(outgoingAiAttachments);
        pendingAiAttachments.clear();
        renderAttachmentChips();
        insertChatMessage(provider, "user", storedPrompt);
        loadMessages();
        // صور المرفقات على فقاعة الرسالة للعرض الداخلي
        // (ذاكرة فقط؛ السجل المحفوظ بأسمائها)
        if (outgoingAiAttachments != null) {
            for (int i = messages.size() - 1; i >= 0; i--) {
                if ("user".equals(messages.get(i).role)) {
                    messages.get(i).aiImages = AiAttachmentLogic.allImages(outgoingAiAttachments);
                    break;
                }
            }
        }
        renderMessages(true);
        startApiStream(expectTasks);
        return true;
    }

    private void insertChatMessage(String providerSetting, String role, String text) {
        ChatMessage message =
                new ChatMessage(
                        null,
                        AiLogic.chatProviderFor(providerSetting),
                        role,
                        text,
                        System.currentTimeMillis());
        message.read = true;
        TaskDb db = new TaskDb(this);
        try {
            db.insertChat(message);
        } finally {
            db.close();
        }
    }

    private String tasksContext() {
        TaskDb db = new TaskDb(this);
        try {
            return AiLogic.buildTasksContext(db.getVisibleTasks());
        } finally {
            db.close();
        }
    }

    private String buildSystemPrompt(boolean expectTasks) {
        StringBuilder system = new StringBuilder(AiLogic.systemPrompt());
        if (attachCheck != null && attachCheck.isChecked()) {
            system.append("\n\nمهامي الحالية:\n").append(tasksContext());
        }
        if (expectTasks) {
            system.append("\n\n")
                    .append(
                            AiLogic.tasksJsonInstruction(
                                    ChatFormat.todayString(System.currentTimeMillis())));
        } else if (streamExpectActions) {
            system.append("\n\n").append(actionsInstruction());
        }
        return system.toString();
    }

    // ---------- بثّ مزوّدي API ----------

    private void startApiStream(final boolean expectTasks) {
        final String p = provider;
        final CustomProviders.Provider custom = currentCustom();
        String key = resolveKey(p, typedKeyForCurrent());
        boolean keyOptional = custom != null && custom.isLocal();
        if ((key == null || key.trim().isEmpty()) && !keyOptional) {
            addNoticeBubble(
                    I18n.tf(
                            this,
                            "لا يوجد مفتاح API متاح لـ%s — أضفه من «الإعدادات».",
                            providerDisplayName(p)),
                    false);
            return;
        }
        String model = resolveModel(p, typedModelForCurrent());
        streamExpectTasks = expectTasks;
        streamingPartial = "";
        streamingSaved = false;
        setBusy(true);

        // فقاعة مساعد مؤقتة يمتلئ نصها تدريجياً مع البثّ.
        LinearLayout row = AssistantUi.bubbleRow(this, false);
        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setLayoutDirection(layoutDir());
        boolean compactChat = UiPrefs.chatView(this) == BackgroundLogic.CHAT_COMPACT;
        bubble.setPadding(
                dp(compactChat ? 10 : 15),
                dp(compactChat ? 8 : 11),
                dp(compactChat ? 10 : 15),
                dp(compactChat ? 8 : 9));
        if (!compactChat) {
            bubble.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_BUBBLE));
            applyCardElevation(bubble);
        }
        streamingText = text("يكتب…", 14.5f * UiPrefs.chatFontScale(this), muted, false);
        streamingText.setLinkTextColor(teal);
        streamingText.setMovementMethod(LinkMovementMethod.getInstance());
        streamingText.setLineSpacing(0, 1.3f);
        streamingText.setIncludeFontPadding(false);
        if (!compactChat) {
            streamingText.setMaxWidth(AssistantUi.bubbleMaxWidth(this));
        }
        bubble.addView(streamingText, compactChat ? lpMatch() : lpWrap());
        row.addView(bubble, compactChat ? lpMatch() : lpWrap());
        messagesColumn.addView(row, lpMatchTop(8));
        scrollMessagesToBottom();
        showStatus(t(VoiceSendLogic.SENDING_STATUS_AR), true);

        AiClient.StreamCallback streamCallback =
                new AiClient.StreamCallback() {
                    @Override
                    public void onDelta(String fullTextSoFar) {
                        if (isDestroyed()) return;
                        streamingPartial = fullTextSoFar;
                        if (streamingText != null) {
                            // تنسيق حي أثناء البث؛ علامة لم تُغلق بعد
                            // تظهر حرفية حتى يصل إغلاقها ثم تتنسق.
                            float density = getResources().getDisplayMetrics().density;
                            streamingText.setText(
                                    MarkdownLite.render(
                                            fullTextSoFar, density, surfaceAlt, muted, teal));
                            streamingText.setTextColor(ink);
                        }
                        showStatus(t("جارٍ استلام الرد…"), true);
                        scrollMessagesToBottom();
                    }

                    @Override
                    public void onComplete(String fullText) {
                        if (isDestroyed()) return;
                        finishStream(fullText, null, false);
                    }

                    @Override
                    public void onError(String arabicMessage, String partialText) {
                        if (isDestroyed()) return;
                        finishStream(partialText, arabicMessage, true);
                    }

                    @Override
                    public void onCancelled(String partialText) {
                        if (isDestroyed()) return;
                        boolean hasPartial = partialText != null && !partialText.trim().isEmpty();
                        finishStream(
                                hasPartial ? partialText.trim() + t("\n\n[أُوقف]") : partialText,
                                hasPartial
                                        ? t("أُوقف الرد — حُفظ ما وصل منه موسوماً.")
                                        : t("أُوقف الرد قبل وصول أي نص."),
                                false);
                    }
                };
        List<ChatMessage> history = historyWithAttachments();
        if (custom != null) {
            // نسخة بالنموذج المكتوب في النموذج إن وُجد، دون مسّ المحفوظ.
            CustomProviders.Provider effective = custom.copy();
            effective.model = model;
            streamHandle =
                    AiClient.sendChatCustomAsync(
                            this,
                            effective,
                            key,
                            buildSystemPrompt(expectTasks),
                            history,
                            streamCallback);
        } else {
            streamHandle =
                    AiClient.sendChatAsync(
                            this,
                            p,
                            model,
                            key,
                            buildSystemPrompt(expectTasks),
                            history,
                            streamCallback);
        }
    }

    /**
     * هل نموذج الإعدادات المعروض يخص المزوّد الحالي فعلاً؟ (0.6.48) كان يطابق أي مزوّد مدمج، فتسرّب
     * مفتاح/نموذج مكتوبان غير محفوظين لمزوّد إلى طلب مزوّد آخر فتعارضا وظهر 401 رغم صحة مفتاح كل
     * منهما المحفوظ.
     */
    private boolean formMatchesCurrent() {
        if (settingsBuiltFor == null || !settingsBuiltFor.equals(provider)) {
            return false;
        }
        if (customDraft == null) {
            return !AiLogic.isCustomSetting(provider);
        }
        return customDraft.id != null && AiLogic.customSetting(customDraft.id).equals(provider);
    }

    /** مفتاح مكتوب غير محفوظ للمزوّد الحالي فقط، وإلا فارغ. */
    private String typedKeyForCurrent() {
        if (keyField == null || !formMatchesCurrent()) return "";
        return keyField.getText().toString();
    }

    private String typedModelForCurrent() {
        if (modelField == null || !formMatchesCurrent()) return "";
        return modelField.getText().toString();
    }

    private void finishStream(String text, String notice, boolean withRetry) {
        if (streamingSaved) return;
        streamingSaved = true;
        streamHandle = null;
        String clean = text == null ? "" : text.trim();
        if (!clean.isEmpty()) {
            insertChatMessage(provider, "assistant", clean);
        }
        boolean expectTasks = streamExpectTasks;
        boolean expectActions = streamExpectActions;
        retryExpectTasks = expectTasks;
        retryExpectActions = expectActions;
        setBusy(false);
        hideStatus();
        loadMessages();
        renderMessages(true);
        if (notice != null && !notice.isEmpty()) {
            addNoticeBubble(notice, withRetry);
        }
        if (expectTasks && !clean.isEmpty() && notice == null) {
            handleProposedTasks(clean);
        } else if (expectActions && !clean.isEmpty() && notice == null) {
            handleAssistantActions(clean);
        }
        updateIdleStatus();
    }

    /** زر «إيقاف»: يقطع بث مزوّد API ويحفظ ما وصل موسوماً «[أُوقف]». */
    private void stopStreaming(View view) {
        haptic(view);
        if (streamHandle == null) return;
        showStatus(t("جارٍ الإيقاف…"), false);
        streamHandle.cancel();
    }

    private void retryLastRequest() {
        if (busy) return;
        streamExpectActions = retryExpectActions;
        startApiStream(retryExpectTasks);
    }

    // ---------- مسح المحادثة ----------

    private void confirmClearChat() {
        if (busy) return;
        String message =
                I18n.tf(
                        this,
                        "ستُمسح محادثة %s المحفوظة على هذا الجهاز نهائياً. لا تتأثر محادثات"
                            + " المزوّدين الآخرين ولا مهامك، ولا سجل محادثة مساعدي القديم المحفوظ"
                            + " غير المعروض.",
                        providerDisplayName(provider));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("مسح المحادثة"))
                .setMessage(message)
                .setPositiveButton(
                        t("مسح"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                TaskDb db = new TaskDb(AssistantActivity.this);
                                try {
                                    db.clearChat(chatProvider());
                                } finally {
                                    db.close();
                                }
                                shownMessages = ChatFormat.PAGE_SIZE;
                                loadMessages();
                                renderMessages(true);
                                updateIdleStatus();
                                toast("مُسحت المحادثة.");
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- الأزرار السريعة ----------

    private View buildQuickActions() {
        return AssistantUi.buildQuickActions(
                this,
                new AssistantUi.QuickActionsListener() {
                    @Override
                    public void onQuickAction(int index) {
                        if (index == 0) planDay();
                        else if (index == 1) prioritize();
                        else if (index == 2) chooseTaskToSplit();
                        else if (index == 3) convertTextToTasks();
                        else if (index == 4) proposeActions();
                        else if (index == 5) showAgentPermissionDialog();
                        else if (index == 6) showAgentLogDialog();
                        else if (index == 7) showRoutinesDialog();
                        else speakLastReply();
                    }

                    @Override
                    public void onRegister(View view) {
                        registerBusySensitive(view);
                    }
                });
    }

    private void planDay() {
        ensureAttachOn();
        dispatch(
                t(
                        "خطّط يومي بناءً على مهامي الحالية: رتّب ما أفعله اليوم بترتيب عملي مع"
                            + " تقدير وقت لكل خطوة، وابدأ بالأهم، واقترح ما يمكن تأجيله إن كان"
                            + " اليوم مزدحماً."),
                false);
    }

    private void prioritize() {
        ensureAttachOn();
        dispatch(
                t(
                        "رتّب أولوياتي: صنّف مهامي الحالية من الأهم إلى الأقل أهمية مع سبب قصير لكل"
                            + " مهمة، واقترح ما يمكن تأجيله أو حذفه."),
                false);
    }

    private void ensureAttachOn() {
        if (!attachCheck.isChecked()) attachCheck.setChecked(true);
    }

    private void chooseTaskToSplit() {
        if (busy) return;
        TaskDb db = new TaskDb(this);
        List<Task> visible;
        try {
            visible = db.getVisibleTasks();
        } finally {
            db.close();
        }
        final List<Task> open = new ArrayList<>();
        for (Task t : visible) {
            if (!t.done) open.add(t);
        }
        if (open.isEmpty()) {
            toast("لا توجد مهام مفتوحة لتقسيمها. أضف مهمة أولاً من شاشة «مهامي».");
            return;
        }
        String[] labels = new String[open.size()];
        for (int i = 0; i < open.size(); i++) {
            Task t = open.get(i);
            String title =
                    t.title == null || t.title.trim().isEmpty()
                            ? t("مهمة بلا عنوان")
                            : t.title.trim();
            labels[i] =
                    t.dueDate == null ? title : I18n.tf(this, "%s  •  يستحق: %s", title, t.dueDate);
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("اختر مهمة لتقسيمها إلى خطوات"))
                .setItems(
                        labels,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                Task t = open.get(which);
                                String title = t.title == null ? "" : t.title.trim();
                                String priority =
                                        AiLogic.priorityLabel(
                                                t.priority,
                                                AppPrefs.language(AssistantActivity.this));
                                String prompt =
                                        t.dueDate == null
                                                ? I18n.tf(
                                                        AssistantActivity.this,
                                                        "قسّم المهمة التالية إلى خطوات عملية صغيرة"
                                                            + " قابلة للتنفيذ كمهام مستقلة، بترتيب"
                                                            + " منطقي:\n"
                                                            + "«%s»\n"
                                                            + "أولويتها: %s",
                                                        title,
                                                        priority)
                                                : I18n.tf(
                                                        AssistantActivity.this,
                                                        "قسّم المهمة التالية إلى خطوات عملية صغيرة"
                                                            + " قابلة للتنفيذ كمهام مستقلة، بترتيب"
                                                            + " منطقي:\n"
                                                            + "«%s»\n"
                                                            + "أولويتها: %s، وتستحق في: %s",
                                                        title,
                                                        priority,
                                                        t.dueDate);
                                dispatch(prompt, true);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void convertTextToTasks() {
        if (busy) return;
        String source = inputField.getText().toString().trim();
        if (source.isEmpty()) {
            toast("اكتب أو الصق النص في حقل الرسالة أولاً، ثم اضغط «حوّل نصاً إلى مهام».");
            inputField.requestFocus();
            return;
        }
        String prompt =
                I18n.tf(
                        this,
                        "حوّل النص التالي إلى مهام واضحة قابلة للتنفيذ، واستخرج الأولوية وتاريخ"
                            + " الاستحقاق إن ذُكرا:\n\n"
                            + "%s",
                        source);
        if (dispatch(prompt, true)) {
            inputField.setText("");
        }
    }

    // ---------- وكيل الذكاء المعدِّل للمهام (6.0) ----------

    private String actionsInstruction() {
        StringBuilder sb =
                new StringBuilder(
                        AgentActions.systemInstruction(
                                ChatFormat.todayString(System.currentTimeMillis())));
        sb.append("\n\nمهام المستخدم الحالية (استخدم id كما هو):\n");
        TaskDb db = new TaskDb(this);
        try {
            for (Task t : db.getVisibleTasks()) {
                sb.append("- id=")
                        .append(t.uuid)
                        .append(" | ")
                        .append(t.title == null ? "" : t.title)
                        .append(" | أولوية ")
                        .append(t.priority)
                        .append(t.done ? " | مكتملة" : " | مفتوحة")
                        .append(t.dueDate != null ? " | يستحق " + t.dueDate : "")
                        .append(
                                t.project != null && !t.project.isEmpty()
                                        ? " | مشروع " + t.project
                                        : "")
                        .append(
                                t.category != null && !t.category.isEmpty()
                                        ? " | تصنيف " + t.category
                                        : "")
                        .append("\n");
            }
        } finally {
            db.close();
        }
        // حالة الوسيط الحالية حتى لا يخترع النموذج قيماً
        sb.append("\nحالة التطبيق: لغة=").append(AppPrefs.languageMode(this));
        sb.append("، بومودورو=")
                .append(
                        FocusStore.hasSession(this)
                                ? (FocusStore.isRunning(this) ? "جارٍ" : "متوقف")
                                        + " متبقٍ "
                                        + (FocusStore.remainingMillis(this) / 1000)
                                        + "ث"
                                : "لا جلسة");
        if (FocusStore.editLocked(this)) {
            sb.append("، القفل الصارم فعّال (التعديل مرفوض)");
        }
        sb.append("\nحزم لغات مضافة:");
        for (LanguagePackLogic.Pack pack : CustomLanguageStore.list(this)) {
            sb.append(" ").append(pack.name).append("(").append(pack.code).append(")");
        }
        sb.append("\nقوالب ساعة مولّدة:");
        for (ClockTemplateLogic.Template template : ClockStore.loadGeneratedTemplates(this)) {
            sb.append(" ").append(template.name);
        }
        String appliedClock = ClockStore.generatedAppliedName(this);
        if (appliedClock != null) {
            sb.append(" (المطبَّق: ").append(appliedClock).append(")");
        }
        sb.append("\n");
        return sb.toString();
    }

    private void proposeActions() {
        if (busy) return;
        String extra = inputField.getText().toString().trim();
        String prompt =
                extra.isEmpty()
                        ? t(
                                "راجع مهامي الحالية واقترح إجراءات عملية عليها: تأجيل ما لا يناسب"
                                    + " اليوم، تقسيم الكبير، إعادة جدولة المتأخر، وإكمال ما يبدو"
                                    + " منجزاً.")
                        : extra;
        if (dispatch(prompt, false, true)) inputField.setText("");
    }

    /** إجراءات رُفضت في الدفعة الحالية (تحقق/عدم اختيار). */
    private int pendingRejectedCount;

    private void handleAssistantActions(String text) {
        final AgentActions.ParseResult result = AgentExecutor.parseReply(this, text);
        pendingRejectedCount = result.errors.size();
        if (result.actions.isEmpty()) {
            showBatchSummary(
                    0,
                    0,
                    Math.max(1, pendingRejectedCount),
                    I18n.tf(
                            this,
                            "وصل الرد لكن لا إجراءات صالحة فيه.\n%s",
                            result.previewText(null, AppPrefs.language(this))),
                    null);
            return;
        }
        AgentActions.PermissionLevel level = AgentStore.permission(this, provider);
        int affected =
                AgentActions.countAffected(
                        AgentExecutor.currentTasks(this),
                        result.actions,
                        System.currentTimeMillis());
        AgentActions.Decision decision = AgentActions.decideBatch(level, result.actions, affected);
        if (decision == AgentActions.Decision.REJECTED) {
            showBatchSummary(
                    0,
                    0,
                    result.actions.size() + pendingRejectedCount,
                    I18n.tf(
                            this,
                            "صلاحية %s عندك «قراءة فقط»، فلم يُنفَّذ أي تعديل. غيّرها من زر"
                                + " «صلاحيات الوكيل» إن أردت.",
                            providerDisplayName(provider)),
                    null);
            return;
        }
        if (decision == AgentActions.Decision.EXECUTE_DIRECT) {
            executeAgentActions(result.actions);
            return;
        }
        showActionsPreview(result);
    }

    private final AssistantDialogs.Host dialogsHost =
            new AssistantDialogs.Host() {
                @Override
                public String provider() {
                    return provider;
                }

                @Override
                public String providerDisplayName() {
                    return AssistantActivity.this.providerDisplayName(provider);
                }

                @Override
                public void executeActions(List<AgentActions.Action> chosen) {
                    // ما لم تختره في المعاينة يُحسب مرفوضاً في الملخص
                    if (pendingPreviewTotal > chosen.size()) {
                        pendingRejectedCount += pendingPreviewTotal - chosen.size();
                    }
                    pendingPreviewTotal = 0;
                    executeAgentActions(chosen);
                }

                @Override
                public void addProposedTasks(List<Task> proposed, List<CheckBox> boxes) {
                    AssistantActivity.this.addProposedTasks(proposed, boxes);
                }

                @Override
                public void runRoutine(
                        AgentRoutines.Routine routine, List<AgentRoutines.Routine> routines) {
                    // روتين قديم بمزوّد مساعدي الملغي/مخصص محذوف: يعمل
                    // بمزوّد API الافتراضي ويُحدَّث مزوّده المحفوظ إليه.
                    provider = resolveSelectableProvider(routine.provider);
                    if (!provider.equals(routine.provider)) {
                        routine.provider = provider;
                        AgentStore.saveRoutines(AssistantActivity.this, routines);
                        toast(
                                I18n.tf(
                                        AssistantActivity.this,
                                        "روتين بمزوّد ملغي: سيعمل الآن بـ%s.",
                                        AssistantActivity.this.providerDisplayName(provider)));
                    }
                    rememberProvider(provider);
                    refreshChips();
                    loadMessages();
                    renderMessages(true);
                    if (dispatch(routine.instructions, false, true)) {
                        routine.lastRunAt = System.currentTimeMillis();
                        AgentStore.saveRoutines(AssistantActivity.this, routines);
                    }
                }
            };

    private int pendingPreviewTotal;

    private void showActionsPreview(final AgentActions.ParseResult result) {
        pendingPreviewTotal = result.actions.size();
        AssistantDialogs.showActionsPreview(this, dialogsHost, result);
    }

    /**
     * ملخص مختصر بعد كل دفعة أوامر (0.6.36): ما نُفّذ وما رُفض بأعداد صريحة، وتفصيل تحته، وزر تراجع
     * سريع إن وُجدت دفعة منفّذة قابلة للتراجع.
     */
    private void showBatchSummary(
            int executed, int affected, int rejected, String detail, final String batchId) {
        String message =
                VoiceSendLogic.batchSummary(
                        AppPrefs.language(this), executed, affected, rejected);
        if (detail != null && !detail.trim().isEmpty()) {
            message += "\n\n" + detail.trim();
        }
        AlertDialog.Builder builder =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("ملخص تنفيذ الأوامر"))
                        .setMessage(message)
                        .setPositiveButton(t("تم"), null);
        if (batchId != null && !batchId.isEmpty()) {
            builder.setNegativeButton(
                    t("تراجع سريع"),
                    new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            if (AgentExecutor.undoBatch(AssistantActivity.this, batchId)) {
                                toast("تم التراجع عن الإجراءات.");
                            } else {
                                toast("تعذّر التراجع (لقطة غير متاحة).");
                            }
                        }
                    });
        }
        showSafeDialog(builder);
    }

    private void showAgentPermissionDialog() {
        AssistantDialogs.showAgentPermission(this, dialogsHost);
    }

    private void showAgentLogDialog() {
        AssistantDialogs.showAgentLog(this);
    }

    private void showRoutinesDialog() {
        AssistantDialogs.showRoutines(this, dialogsHost);
    }

    private void showAddRoutineDialog() {
        AssistantDialogs.showAddRoutine(this, dialogsHost);
    }

    private void showProposedTasksDialog(final List<Task> proposed) {
        AssistantDialogs.showProposedTasks(this, dialogsHost, proposed);
    }

    private void executeAgentActions(final List<AgentActions.Action> actions) {
        showStatus(t(VoiceSendLogic.SENDING_STATUS_AR), false);
        // تنفيذ في الخلفية: توليد الصور عبر المزوّد شبكي
        AgentBrokerExecutor.imageProvider = provider;
        AgentBrokerExecutor.imageApiKey = resolveKey(provider, typedKeyForCurrent());
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final AgentActions.ApplyResult applied =
                                        AgentExecutor.execute(
                                                AssistantActivity.this, provider, actions);
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                finishExecuteAgentActions(actions, applied);
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void finishExecuteAgentActions(
            List<AgentActions.Action> actions, AgentActions.ApplyResult applied) {
        hideStatus();
        if (applied == null || !applied.ok) {
            int rejected = actions == null ? 0 : actions.size();
            if (applied != null) rejected += applied.errors.size();
            showBatchSummary(
                    0,
                    0,
                    rejected,
                    t("تعذّر تنفيذ الإجراءات، فلم يتغير شيء.")
                            + (applied != null && !applied.errors.isEmpty()
                                    ? "\n" + android.text.TextUtils.join("\n", applied.errors)
                                    : ""),
                    null);
            pendingRejectedCount = 0;
            return;
        }
        showBatchSummary(
                actions == null ? 0 : actions.size(),
                applied.affectedCount(),
                pendingRejectedCount,
                I18n.tf(
                        this,
                        "%s\nسُجّلت في «سجل الوكيل» ويمكن التراجع عنها.",
                        applied.summary(AppPrefs.language(this))),
                applied.batchId);
        pendingRejectedCount = 0;
        maybeAutoTranslateLanguage(actions);
    }

    /**
     * إكمال ترجمة حزمة لغة مولّدة (0.6.39): النموذج لا يستطيع إرجاع آلاف المفاتيح دفعة واحدة، فيطلب
     * التطبيق ترجمتها على دفعات ويدمجها في الحزمة حتى تكتمل.
     */
    private String translationLanguageAtStart;

    private void maybeAutoTranslateLanguage(List<AgentActions.Action> actions) {
        if (actions == null) return;
        for (AgentActions.Action action : actions) {
            if (action.type != AgentActions.ActionType.LANGUAGE_CREATE) {
                continue;
            }
            String name = AgentBrokerLogic.str(action, "name");
            String code = AgentBrokerLogic.str(action, "code");
            LanguagePackLogic.Pack pack = null;
            for (LanguagePackLogic.Pack candidate : CustomLanguageStore.list(this)) {
                if ((name != null && name.equalsIgnoreCase(candidate.name))
                        || (code != null && code.equalsIgnoreCase(candidate.code))) {
                    pack = candidate;
                }
            }
            if (pack == null) return;
            java.util.Map<String, String> provided = new java.util.LinkedHashMap<>();
            Object strings = action.toolParams.get("strings");
            if (strings instanceof java.util.Map) {
                for (java.util.Map.Entry<?, ?> e : ((java.util.Map<?, ?>) strings).entrySet()) {
                    if (e.getKey() instanceof String && e.getValue() instanceof String) {
                        provided.put((String) e.getKey(), (String) e.getValue());
                    }
                }
            }
            List<String> missing = new ArrayList<>();
            for (String key : I18n.keys()) {
                if (!provided.containsKey(key)) missing.add(key);
            }
            if (missing.isEmpty()) return;
            translationLanguageAtStart = AppPrefs.language(this);
            addNoticeBubble(
                    I18n.tf(
                            this,
                            "جارٍ ترجمة واجهة «%s» على دفعات (%s نصاً)…",
                            pack.name,
                            String.valueOf(missing.size())),
                    false);
            boolean apply = AgentBrokerLogic.bool(action, "apply", false);
            for (AgentActions.Action other : actions) {
                if (other.type == AgentActions.ActionType.SETTING
                        && "language".equals(AgentBrokerLogic.str(other, "key"))) {
                    apply = true;
                }
                if (other.type == AgentActions.ActionType.LANGUAGE_APPLY) {
                    apply = true;
                }
            }
            translateLanguageChunk(pack, provided, missing, 0, apply);
            return;
        }
    }

    private void translateLanguageChunk(
            final LanguagePackLogic.Pack pack,
            final java.util.Map<String, String> provided,
            final List<String> missing,
            final int from,
            final boolean apply) {
        if (from >= missing.size()) {
            finishLanguageTranslation(pack, provided, apply);
            return;
        }
        final int to = Math.min(missing.size(), from + 70);
        StringBuilder prompt = new StringBuilder();
        prompt.append("Translate these app UI strings to ")
                .append(pack.name)
                .append(" (")
                .append(pack.code)
                .append(
                        "). Return ONLY a JSON object mapping "
                                + "each Arabic key exactly as given to its "
                                + "translation. Keep placeholders %s and %d "
                                + "exactly. No explanations.\n");
        for (int i = from; i < to; i++) {
            String key = missing.get(i);
            String en = I18n.translation("en", key);
            prompt.append(SyncJson.quote(key))
                    .append(" (EN: ")
                    .append(en == null ? key : en)
                    .append(")\n");
        }
        showStatus(
                I18n.tf(
                        this,
                        "ترجمة اللغة %s/%s…",
                        String.valueOf(from),
                        String.valueOf(missing.size())),
                false);
        AiClient.Callback callback =
                new AiClient.Callback() {
                    @Override
                    public void onSuccess(String text) {
                        try {
                            String json = AgentJson.extractJson(text);
                            Object root = new AgentJson.JsonParser(json).parse();
                            if (root instanceof java.util.Map) {
                                for (java.util.Map.Entry<?, ?> e :
                                        ((java.util.Map<?, ?>) root).entrySet()) {
                                    if (e.getKey() instanceof String
                                            && e.getValue() instanceof String
                                            && I18n.keys().contains(e.getKey())) {
                                        provided.put((String) e.getKey(), (String) e.getValue());
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                        saveTranslatedPack(pack, provided, apply);
                        translateLanguageChunk(pack, provided, missing, to, apply);
                    }

                    @Override
                    public void onError(String message) {
                        hideStatus();
                        saveTranslatedPack(pack, provided, apply);
                        addNoticeBubble(
                                I18n.tf(
                                        AssistantActivity.this,
                                        "توقفت ترجمة اللغة عند %s/%s: %s — "
                                                + "المترجم محفوظ والباقي بلغة الإكمال.",
                                        String.valueOf(from),
                                        String.valueOf(missing.size()),
                                        message),
                                false);
                    }
                };
        CustomProviders.Provider custom = currentCustom();
        String key = resolveKey(provider, typedKeyForCurrent());
        String model = resolveModel(provider, typedModelForCurrent());
        if (custom != null) {
            CustomProviders.Provider effective = custom.copy();
            effective.model = model;
            AiClient.sendCustomAsync(
                    this,
                    effective,
                    key,
                    "You are a precise UI translator.",
                    prompt.toString(),
                    callback);
        } else {
            AiClient.sendAsync(
                    this,
                    provider,
                    model,
                    key,
                    "You are a precise UI translator.",
                    prompt.toString(),
                    callback);
        }
    }

    private void saveTranslatedPack(
            LanguagePackLogic.Pack pack, java.util.Map<String, String> provided, boolean apply) {
        try {
            LanguagePackLogic.Parsed parsed = new LanguagePackLogic.Parsed();
            parsed.provided.putAll(provided);
            LanguagePackLogic.Pack built =
                    parsed.build(pack.name, pack.code, pack.rtl, pack.fallback);
            CustomLanguageStore.save(this, built);
            pack.id = built.id;
            // لا إعادة فرض اللغة مع كل دفعة (0.6.42):
            // التطبيق الأول حدث عند التنفيذ، وتغيير
            // المستخدم لغته أثناء الترجمة يُحترم دائماً.
        } catch (Exception ignored) {
        }
    }

    private void finishLanguageTranslation(
            LanguagePackLogic.Pack pack, java.util.Map<String, String> provided, boolean apply) {
        hideStatus();
        saveTranslatedPack(pack, provided, apply);
        boolean userChangedLanguage =
                translationLanguageAtStart != null
                        && !translationLanguageAtStart.equals(AppPrefs.language(this))
                        && !LanguagePackLogic.modeFor(pack.id, pack.rtl)
                                .equals(AppPrefs.language(this));
        boolean appliedNow = apply && !userChangedLanguage;
        if (appliedNow) {
            AppPrefs.setLanguage(this, LanguagePackLogic.modeFor(pack.id, pack.rtl));
        }
        addNoticeBubble(
                I18n.tf(
                        this,
                        "اكتملت ترجمة «%s» (%s نصاً)%s.",
                        pack.name,
                        String.valueOf(provided.size()),
                        appliedNow
                                ? t(" وطُبّقت على الواجهة")
                                : userChangedLanguage
                                        ? t(" — وأبقينا لغتك الحالية كما اخترتها")
                                        : ""),
                false);
        if (appliedNow) recreateForLanguageIfStale();
    }

    // ---------- صلاحيات الوكيل وسجلّه وروتيناته ----------

    private void checkPendingRoutineActions() {
        String pending = AgentStore.pendingRoutineActions(this);
        if (pending == null || pending.isEmpty() || busy) return;
        String pendingProvider = AgentStore.pendingRoutineProvider(this);
        AgentStore.clearPendingRoutineActions(this);
        if (pendingProvider != null && !pendingProvider.isEmpty()) {
            provider = resolveSelectableProvider(pendingProvider);
            rememberProvider(provider);
            refreshChips();
            refreshProviderNote();
            loadMessages();
            renderMessages(true);
        }
        addNoticeBubble(t("روتين ذكاء ترك إجراءات بانتظار موافقتك:"), false);
        handleAssistantActions(pending);
    }

    // ---------- قراءة صوتية (5.0) ----------

    private void speakLastReply() {
        if (tts != null && tts.isSpeaking()) {
            tts.stop();
            toast("أُوقفت القراءة.");
            return;
        }
        String last = null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (!"user".equals(messages.get(i).role)) {
                last = messages.get(i).text;
                break;
            }
        }
        if (last == null || last.trim().isEmpty()) {
            toast("لا رد لقراءته بعد.");
            return;
        }
        final String toSpeak = last.length() > 3000 ? last.substring(0, 3000) : last;
        if (tts == null) {
            tts =
                    new android.speech.tts.TextToSpeech(
                            this,
                            new android.speech.tts.TextToSpeech.OnInitListener() {
                                @Override
                                public void onInit(int status) {
                                    ttsReady = status == android.speech.tts.TextToSpeech.SUCCESS;
                                    if (ttsReady) {
                                        int r = tts.setLanguage(new java.util.Locale("ar"));
                                        if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA
                                                || r
                                                        == android.speech.tts.TextToSpeech
                                                                .LANG_NOT_SUPPORTED) {
                                            toast("لا صوت عربي متاحاً على هذا الجهاز.");
                                            return;
                                        }
                                        tts.speak(
                                                toSpeak,
                                                android.speech.tts.TextToSpeech.QUEUE_FLUSH,
                                                null,
                                                "mahami-reply");
                                    } else {
                                        toast("تعذّر تشغيل القراءة الصوتية على هذا الجهاز.");
                                    }
                                }
                            });
        } else if (ttsReady) {
            tts.speak(toSpeak, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "mahami-reply");
        }
    }

    // ---------- مهام مقترحة: معاينة وإضافة ----------

    private void handleProposedTasks(String text) {
        List<Task> proposed;
        try {
            proposed =
                    AiLogic.parseProposedTasks(
                            text, System.currentTimeMillis(), AppPrefs.language(this));
        } catch (IllegalArgumentException e) {
            addNoticeBubble(
                    "وصل الرد لكن لم يُفهم كقائمة مهام، فلم يُضف شيء. الرد محفوظ في المحادثة ويمكن"
                        + " نسخه بالضغط المطوّل.",
                    false);
            return;
        }
        showProposedTasksDialog(proposed);
    }

    private void addProposedTasks(List<Task> proposed, List<CheckBox> boxes) {
        int added = 0;
        TaskDb db = new TaskDb(this);
        try {
            for (int i = 0; i < proposed.size(); i++) {
                if (boxes.get(i).isChecked()) {
                    db.insert(proposed.get(i));
                    added++;
                }
            }
        } finally {
            db.close();
        }
        if (added == 0) {
            toast("لم تختر أي مهمة، فلم يُضف شيء.");
            return;
        }
        TaskActions.afterLocalChange(this); // يعلّم المزامنة بانتظار الرفع
        if (SyncManager.isLinked(this)) {
            SyncManager.syncNowAsync(this, null);
        }
        toast(
                added == 1
                        ? t("أُضيفت مهمة واحدة إلى مهامي.")
                        : I18n.tf(
                                this,
                                added <= 10
                                        ? "أُضيفت %s مهام إلى مهامي."
                                        : "أُضيفت %s مهمة إلى مهامي.",
                                String.valueOf(added)));
    }

    // ---------- إعدادات المزوّد في حوار ----------

    private void toggleSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        } else {
            openSettingsDialog();
        }
    }

    /**
     * الإعدادات حوار قابل للتمرير بحد أقصى 78% من ارتفاع الشاشة، فلا تدفع المحادثة أو الإدخال خارج
     * الشاشة أبداً مهما طال محتواها أو كبر خط النظام. اللوحة نفسها تُبنى مرة لكل مزوّد وتُعاد إعادة
     * تربيتها بالحوار، فيبقى مفتاح مكتوب غير محفوظ كما كان مع اللوحة المخفية سابقاً.
     */
    private void openSettingsDialog() {
        if (settingsDialog != null && settingsDialog.isShowing()) return;
        if (settingsPanel == null || !provider.equals(settingsBuiltFor)) {
            refreshSettingsPanel();
        }
        final int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.78f);
        ScrollView scroll =
                new ScrollView(this) {
                    @Override
                    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                        int capped = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
                        super.onMeasure(widthMeasureSpec, capped);
                    }
                };
        scroll.setLayoutDirection(layoutDir());
        scroll.setFillViewport(true);
        scroll.setPadding(dp(16), dp(8), dp(16), dp(8));
        scroll.setClipToPadding(false);
        if (settingsPanel.getParent() instanceof ViewGroup) {
            ((ViewGroup) settingsPanel.getParent()).removeView(settingsPanel);
        }
        scroll.addView(settingsPanel);

        settingsDialog =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("الإعدادات"))
                        .setView(scroll)
                        .setNegativeButton(t("إغلاق"), null)
                        .create();
        settingsDialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        settingsOpen = false;
                        settingsDialog = null;
                        // مسودة تحرير مزوّد غير الحالي لا تبقى لتفاجئ
                        // المستخدم عند فتح الإعدادات التالي.
                        if (customDraft != null && !formMatchesCurrent()) {
                            customDraft = null;
                            settingsBuiltFor = null;
                        }
                    }
                });
        settingsOpen = true;
        settingsDialog.show();
        prepareFloatingDialog(settingsDialog);
    }

    private void refreshSettingsPanel() {
        if (settingsPanel == null) {
            settingsPanel = new LinearLayout(this);
            settingsPanel.setOrientation(LinearLayout.VERTICAL);
            settingsPanel.setLayoutDirection(layoutDir());
            settingsPanel.setGravity(Gravity.TOP);
        }
        settingsPanel.removeAllViews();
        settingsSensitive.clear();
        keyField = null;
        modelField = null;
        deleteKeyButton = null;
        customNameField = null;
        customBaseUrlField = null;
        customInsecureCheck = null;
        customEnabledCheck = null;
        settingsBuiltFor = provider;
        // سطر نتيجة داخل الحوار (حفظ/اختبار/حذف) حتى لا تضيع النتيجة
        // خلف الحوار في فقاعة المحادثة وحدها.
        settingsStatus = AssistantUi.note(this, "");
        settingsStatus.setTextSize(13.5f);
        settingsStatus.setVisibility(View.GONE);
        settingsPanel.addView(settingsStatus, lpMatch());
        // اختيار المزوّد داخل صفحة الإعدادات نفسها: الواصل
        // من الإعدادات الرئيسية لا يحتاج إغلاقها لتبديله.
        buildProviderSelectCard();
        if (customDraft != null) {
            buildCustomSettings(customDraft);
        } else if (AiLogic.isCustomSetting(provider)) {
            CustomProviders.Provider current = currentCustom();
            if (current != null) {
                customDraft = current.copy();
                buildCustomSettings(customDraft);
            } else {
                provider = fallbackProvider();
                rememberProvider(provider);
                settingsBuiltFor = provider;
                buildApiSettings(provider);
            }
        } else {
            if (!AiLogic.isBuiltinApiProvider(provider)) {
                provider = fallbackProvider();
                rememberProvider(provider);
                settingsBuiltFor = provider;
            }
            buildApiSettings(provider);
        }
        // إدارة المزوّدين المخصصين متاحة من إعدادات أي مزوّد.
        buildCustomProvidersCard();
        // الوكيل وروتيناته وإرفاق السياق من داخل صفحة
        // الذكاء نفسها أيضاً (وتبقى أزرارها السريعة في
        // تبويب المساعد) فلا يضيع خيار بنقل الوجهة.
        buildAgentOptionsCard();
    }

    /**
     * رقائق اختيار المزوّد أعلى صفحة إعدادات الذكاء: المدمجون ثم المخصصون المفعّلون ثم «+ مزوّد»،
     * بتمرير أفقي واتجاه واجهة صحيح وهدف لمس 48dp. الاختيار يبدّل المحادثة ويعيد بناء النموذج أسفله
     * في مكانه.
     */
    private void buildProviderSelectCard() {
        LinearLayout card = card();
        card.addView(text("اختيار المزوّد والنموذج", 16, ink, true), lpWrap());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(2), dp(12), dp(2));
        List<String> settings = new ArrayList<>();
        for (String builtIn : PROVIDERS) settings.add(builtIn);
        for (CustomProviders.Provider custom :
                CustomProviders.enabledOnly(CustomProviders.load(this))) {
            settings.add(custom.settingValue());
        }
        for (int i = 0; i < settings.size(); i++) {
            final String setting = settings.get(i);
            String label = providerDisplayName(setting);
            Button chip =
                    AssistantUi.providerChip(this, label, I18n.tf(this, "اختيار مزوّد %s", label));
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            // الحالي نفسه: لا شيء، حتى لا تضيع مسودة
                            // تحرير مزوّد آخر بضغطة عابرة
                            if (!setting.equals(provider)) {
                                selectProvider(setting);
                            }
                        }
                    });
            AssistantUi.styleChip(this, chip, setting.equals(provider) && customDraft == null);
            chip.setMinimumHeight(dp(48));
            registerSettingsSensitive(chip);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(6));
            row.addView(chip, lp);
        }
        Button add = AssistantUi.providerChip(this, t("+ مزوّد"), t("إضافة مزوّد ذكاء مخصص"));
        add.setTextColor(indigo);
        add.setBackground(roundedBorder(surface, indigo, 14));
        add.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        openAddCustomProvider();
                    }
                });
        add.setMinimumHeight(dp(48));
        registerSettingsSensitive(add);
        LinearLayout.LayoutParams addLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.setMarginStart(dp(6));
        row.addView(add, addLp);
        card.addView(horizontalScrollRow(row, 0), lpMatchTop(8));
        settingsPanel.addView(card, lpMatchTop(8));
    }

    /**
     * خيارات الوكيل داخل صفحة إعدادات الذكاء: إرفاق المهام كسياق (نفس حفظ مفتاح تبويب المساعد
     * ويتزامن معه)، وصلاحيات الوكيل وسجل نشاطه وروتيناته بحواراتها القائمة نفسها. لا خيار يُفقد
     * بنقل وجهة الإعدادات.
     */
    private void buildAgentOptionsCard() {
        LinearLayout card = card();
        CheckBox attach = checkRow("إرفاق مهامي كسياق", AppPrefs.aiAttachTasks(this));
        attach.setMinimumHeight(dp(48));
        attach.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        AppPrefs.setAiAttachTasks(AssistantActivity.this, checked);
                        if (attachCheck != null && attachCheck.isChecked() != checked) {
                            attachCheck.setChecked(checked);
                        }
                    }
                });
        registerSettingsSensitive(attach);
        card.addView(attach, lpMatch());

        String[] labels = {"صلاحيات الوكيل", "سجل الوكيل", "روتينات الذكاء"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button row = secondaryButton(labels[i], teal);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(48));
            row.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            if (index == 0) showAgentPermissionDialog();
                            else if (index == 1) showAgentLogDialog();
                            else showRoutinesDialog();
                        }
                    });
            registerSettingsSensitive(row);
            card.addView(row, lpMatchTop(8));
        }
        settingsPanel.addView(card, lpMatchTop(8));
    }

    private void setSettingsStatus(String message, int color) {
        if (settingsStatus == null) return;
        settingsStatus.setText(message);
        settingsStatus.setTextColor(color);
        settingsStatus.setVisibility(View.VISIBLE);
    }

    private void buildApiSettings(final String p) {
        final String label = AiLogic.providerLabel(p, AppPrefs.language(this));
        boolean hasKey = SecureKeyStore.hasKey(this, p);

        LinearLayout card = card();
        card.addView(text(I18n.tf(this, "إعدادات %s", label), 16, ink, true), lpWrap());
        card.addView(
                infoNote(
                        "إرشادات المزوّد",
                        "التكلفة والمفتاح لدى المزوّد نفسه.",
                        AiLogic.providerGuidance(p, AppPrefs.language(this))),
                lpMatchTop(8));
        final String keyUrl = AiLogic.keyUrl(p);
        if (keyUrl != null) {
            Button openKeyPage = smallButton("فتح صفحة الحصول على المفتاح ↗", teal);
            openKeyPage.setContentDescription(I18n.tf(this, "فتح صفحة الحصول على مفتاح %s", label));
            openKeyPage.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl)));
                            } catch (ActivityNotFoundException e) {
                                toast(
                                        I18n.tf(
                                                AssistantActivity.this,
                                                "لا يوجد متصفح لفتح الرابط: %s",
                                                keyUrl));
                            }
                        }
                    });
            registerSettingsSensitive(openKeyPage);
            card.addView(openKeyPage, lpMatchTop(4));
            TextView urlView = AssistantUi.note(this, keyUrl);
            urlView.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            urlView.setTextDirection(View.TEXT_DIRECTION_LTR);
            card.addView(urlView, lpMatchTop(0));
        }

        TextView keyStatus =
                AssistantUi.note(
                        this,
                        hasKey
                                ? "✓ يوجد مفتاح محفوظ مشفراً على هذا الجهاز فقط، ولا يُزامَن أبداً."
                                : "لا يوجد مفتاح محفوظ بعد — الصقه بالأسفل ثم اضغط «حفظ"
                                      + " الإعدادات».");
        keyStatus.setTextColor(hasKey ? teal : amber);
        card.addView(keyStatus, lpMatchTop(8));
        card.addView(
                infoNote(
                        "الرد وسياق المهام",
                        "الرد فوري داخل التطبيق بمفتاحك.",
                        "الرد فوري داخل التطبيق بمفتاحك. سياق المهام (عناوين/أولويات/تواريخ/حالة،"
                            + " دون ملاحظات) يُرفق فقط إن فعّلت «إرفاق مهامي كسياق» في شاشة"
                            + " المساعد."),
                lpMatchTop(8));

        card.addView(AssistantUi.fieldLabel(this, t("مفتاح API")), lpMatchTop(14));
        final EditText keyInput =
                inputField(
                        hasKey
                                ? I18n.tf(
                                        this,
                                        "%s محفوظ — اتركه فارغاً للإبقاء عليه",
                                        SecureKeyStore.maskedKey(this, p))
                                : t("الصق مفتاح API هنا"),
                        false,
                        true);
        keyInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keyInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        keyField = keyInput;
        card.addView(keyInput, lpMatchTop(6));

        card.addView(AssistantUi.fieldLabel(this, t("النموذج")), lpMatchTop(14));
        final EditText modelInput =
                inputField(I18n.tf(this, "الافتراضي: %s", AiLogic.defaultModel(p)), false, false);
        modelInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        modelInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        modelInput.setText(AppPrefs.aiModel(this, p));
        modelField = modelInput;
        card.addView(modelInput, lpMatchTop(6));
        card.addView(
                AssistantUi.note(
                        this,
                        I18n.tf(
                                this,
                                "اترك النموذج كما هو إن لم تكن متأكداً؛ يمكنك تغييره لأي نموذج متاح"
                                    + " في حسابك لدى %s.",
                                label)),
                lpMatchTop(6));

        card.addView(
                AssistantUi.fieldLabel(
                        this,
                        I18n.tf(
                                this,
                                "نماذج مقترحة — اضغط للاختيار (تحقق %s)",
                                AiLogic.MODELS_VERIFIED_ON)),
                lpMatchTop(14));
        for (final AiLogic.ModelOption option :
                AiLogic.suggestedModels(p, AppPrefs.language(this))) {
            Button pick = secondaryButton(option.id + " — " + option.badge, teal);
            pick.setTextSize(14);
            pick.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            pick.setContentDescription(
                    I18n.tf(
                            this,
                            "اختيار النموذج %s، %s، %s",
                            option.id,
                            option.badge,
                            option.price));
            pick.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            modelInput.setText(option.id);
                            modelInput.setSelection(option.id.length());
                            setSettingsStatus(
                                    I18n.tf(
                                            AssistantActivity.this,
                                            "اخترت %s (%s). اضغط «حفظ الإعدادات» ثم «اختبار"
                                                + " الاتصال».",
                                            option.id,
                                            option.badge),
                                    teal);
                        }
                    });
            registerSettingsSensitive(pick);
            card.addView(pick, lpMatchTop(8));
            card.addView(
                    AssistantUi.note(
                            this,
                            I18n.tf(
                                    this,
                                    "%s — أسعار تقريبية قد تتغير لدى المزوّد.",
                                    option.price)),
                    lpMatchTop(2));
        }
        card.addView(
                infoNote(
                        "النموذج",
                        "الحقل قابل للتحرير يدوياً.",
                        "حقل النموذج أعلاه يبقى قابلاً للتحرير يدوياً لأي نموذج آخر متاح في"
                            + " حسابك."),
                lpMatchTop(6));

        Button save = primaryButton("حفظ الإعدادات");
        save.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        saveSettings(p, keyInput, modelInput);
                    }
                });
        registerSettingsSensitive(save);
        card.addView(save, lpMatchTop(16));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        Button test = secondaryButton("اختبار الاتصال", teal);
        test.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        testConnection(p, keyInput, modelInput);
                    }
                });
        registerSettingsSensitive(test);
        row.addView(test, chipParams(false));

        Button delete = secondaryButton("حذف المفتاح", red);
        delete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeleteKey(p);
                    }
                });
        registerSettingsSensitive(delete);
        deleteKeyButton = delete;
        if (!hasKey || busy) {
            delete.setEnabled(false);
            delete.setAlpha(0.55f);
        }
        row.addView(delete, chipParams(true));
        card.addView(row, lpMatchTop(10));

        Button share =
                smallButton(
                        I18n.tf(this, "مشاركة خارجية إلى %s دون مفتاح (اختياري)", label), indigo);
        share.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        shareToProviderApp(p);
                    }
                });
        registerSettingsSensitive(share);
        card.addView(share, lpMatchTop(8));

        String pkg = AiLogic.providerAppPackage(p);
        card.addView(
                AssistantUi.note(
                        this,
                        I18n.tf(
                                this,
                                "الاختبار يستخدم المفتاح المكتوب أو المحفوظ دون حفظه تلقائياً. %s",
                                pkg == null
                                        ? t(
                                                "المشاركة الخارجية تفتح منتقي المشاركة، ويصلك الرد"
                                                    + " هناك لا هنا.")
                                        : I18n.tf(
                                                this,
                                                "المشاركة الخارجية تفتح تطبيق %s إن كان مثبتاً وإلا"
                                                    + " منتقي المشاركة، ويصلك الرد هناك لا هنا.",
                                                label))),
                lpMatchTop(4));

        settingsPanel.addView(card, lpMatchTop(8));
    }

    // ---------- إعدادات مزوّد مخصص وإدارتهم (5.0) ----------

    /**
     * نموذج مزوّد مخصص (جديد أو تعديل) بنفس نمط إعدادات المدمجين المدمج: قوالب بضغطة،
     * اسم/عنوان/نموذج/مفتاح، موافقة http المحلي الصريحة، حفظ/اختبار/جلب نماذج/حذف مفتاح/حذف مزوّد.
     * المفتاح لا يُعرض بعد حفظه إلا مقنّعاً ولا يدخل أي مزامنة.
     */
    private void buildCustomSettings(final CustomProviders.Provider draft) {
        final boolean isNew = draft.id == null;
        final boolean hasKey = !isNew && CustomProviders.hasKey(this, draft.id);

        LinearLayout card = card();
        card.addView(
                text(
                        isNew
                                ? t("إضافة مزوّد ذكاء مخصص")
                                : I18n.tf(
                                        this,
                                        "إعدادات %s",
                                        providerDisplayName(draft.settingValue())),
                        16,
                        ink,
                        true),
                lpWrap());
        card.addView(
                infoNote(
                        "مزوّد مخصص",
                        "أي خدمة متوافقة مع OpenAI API.",
                        "أي خدمة متوافقة مع OpenAI API: اكتب عنوان الأساس واسم النموذج ومفتاحك من"
                            + " حسابك لديها، أو اختر قالباً جاهزاً يملأ الاسم والعنوان. الرد فوري"
                            + " داخل التطبيق، وسياق المهام والأزرار السريعة ومعاينة المهام المقترحة"
                            + " تعمل كما مع المزوّدين المدمجين."),
                lpMatchTop(8));
        card.addView(
                infoNote(
                        "الأسعار",
                        "لدى المزوّد نفسه وتتغير مع الوقت.",
                        CustomProviders.PRICING_NOTE),
                lpMatchTop(8));
        card.addView(
                infoNote(
                        "المزوّد المحلي",
                        "يحتاج تشغيل الخادم على جهازك أو شبكتك.",
                        CustomProviders.LOCAL_NOTE),
                lpMatchTop(8));

        card.addView(
                AssistantUi.fieldLabel(this, "قوالب جاهزة — اضغط لملء الاسم والعنوان"),
                lpMatchTop(14));
        for (final CustomProviders.Template template :
                CustomProviders.templates(AppPrefs.language(this))) {
            Button pick = secondaryButton(template.name + " — " + template.baseUrl, teal);
            pick.setTextSize(13.5f);
            pick.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            pick.setContentDescription(
                    I18n.tf(this, "قالب %s، العنوان %s", template.name, template.baseUrl));
            pick.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            if (customNameField != null) {
                                customNameField.setText(template.name);
                            }
                            if (customBaseUrlField != null) {
                                customBaseUrlField.setText(template.baseUrl);
                                customBaseUrlField.setSelection(template.baseUrl.length());
                            }
                            if (modelField != null
                                    && !template.defaultModel.isEmpty()) {
                                modelField.setText(template.defaultModel);
                            }
                            setSettingsStatus(
                                    I18n.tf(
                                            AssistantActivity.this,
                                            template.local
                                                    ? "مُلئ قالب %s. أضف مفتاحك (إن احتاجه) واختر"
                                                          + " نموذجاً بـ«جلب النماذج» أو اكتبه، ثم"
                                                          + " «حفظ». تنبيه: عنوان محلي — فعّل خانة"
                                                          + " الموافقة على http بالأسفل، وتأكد أن"
                                                          + " الخادم يعمل."
                                                    : "مُلئ قالب %s. أضف مفتاحك (إن احتاجه) واختر"
                                                          + " نموذجاً بـ«جلب النماذج» أو اكتبه، ثم"
                                                          + " «حفظ».",
                                            template.name),
                                    teal);
                        }
                    });
            registerSettingsSensitive(pick);
            card.addView(pick, lpMatchTop(8));
            card.addView(
                    infoNote(template.name, "ملاحظة عن هذا القالب.", template.hint), lpMatchTop(2));
        }

        card.addView(AssistantUi.fieldLabel(this, "اسم المزوّد"), lpMatchTop(14));
        customNameField = inputField(t("مثال: OpenRouter"), false, false);
        customNameField.setText(draft.name == null ? "" : draft.name);
        card.addView(customNameField, lpMatchTop(6));

        card.addView(AssistantUi.fieldLabel(this, "عنوان الأساس (Base URL)"), lpMatchTop(14));
        customBaseUrlField = inputField("https://openrouter.ai/api/v1", false, false);
        customBaseUrlField.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        customBaseUrlField.setTextDirection(View.TEXT_DIRECTION_LTR);
        customBaseUrlField.setText(draft.baseUrl == null ? "" : draft.baseUrl);
        card.addView(customBaseUrlField, lpMatchTop(6));
        card.addView(
                infoNote(
                        "عنوان الأساس",
                        "https دائماً، وhttp للمحلي فقط بموافقة.",
                        "https دائماً، ولا يُقبل http إلا لمضيف محلي (localhost أو شبكة خاصة)"
                            + " بموافقة صريحة بالأسفل؛ http العام مرفوض حتى لا يسافر مفتاحك بلا"
                            + " تشفير. إن انتهى العنوان بـ /v1 لم يتكرر، وإن لم ينتهِ أضافه التطبيق"
                            + " عند بناء الطلب (مثل DeepSeek)."),
                lpMatchTop(6));

        customInsecureCheck =
                checkRow("أوافق على http غير المشفر لمضيف محلي فقط", draft.allowInsecureHttp);
        customInsecureCheck.setTextSize(14);
        card.addView(customInsecureCheck, lpMatchTop(8));
        card.addView(
                infoNote(
                        "http المحلي",
                        "بلا تشفير داخل شبكتك.",
                        "تحذير: http المحلي بلا تشفير داخل شبكتك؛ فعّله فقط لخادم على جهازك/شبكتك"
                            + " الموثوقة (Ollama/LM Studio). لا أثر له مع عناوين https."),
                lpMatchTop(2));

        card.addView(AssistantUi.fieldLabel(this, t("النموذج")), lpMatchTop(14));
        final EditText modelInput = inputField(t("اسم النموذج كما لدى المزوّد"), false, false);
        modelInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        modelInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        modelInput.setText(draft.model == null ? "" : draft.model);
        modelField = modelInput;
        card.addView(modelInput, lpMatchTop(6));
        Button fetch = secondaryButton("جلب النماذج من المزوّد", indigo);
        fetch.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        fetchCustomModels(modelInput);
                    }
                });
        registerSettingsSensitive(fetch);
        card.addView(fetch, lpMatchTop(8));
        card.addView(
                infoNote(
                        "جلب النماذج",
                        "يطلب قائمة النماذج دون حفظ شيء.",
                        "«جلب النماذج» يطلب قائمة /models من العنوان المكتوب بالمفتاح المكتوب أو"
                            + " المحفوظ، دون حفظ شيء، ويعرضها للاختيار مع بحث. الحقل يبقى قابلاً"
                            + " للتحرير."),
                lpMatchTop(4));

        TextView keyStatus =
                AssistantUi.note(
                        this,
                        hasKey
                                ? "✓ يوجد مفتاح محفوظ مشفراً على هذا الجهاز فقط، ولا يُزامَن أبداً."
                                : draft.isLocal()
                                        ? "خادم محلي: المفتاح اختياري غالباً — اتركه فارغاً إن لم"
                                              + " يطلب خادمك مصادقة."
                                        : "لا يوجد مفتاح محفوظ بعد — الصقه بالأسفل ثم اضغط «حفظ».");
        keyStatus.setTextColor(hasKey ? teal : amber);
        card.addView(keyStatus, lpMatchTop(12));
        card.addView(AssistantUi.fieldLabel(this, t("مفتاح API")), lpMatchTop(10));
        final EditText keyInput =
                inputField(
                        hasKey
                                ? I18n.tf(
                                        this,
                                        "%s محفوظ — اتركه فارغاً للإبقاء عليه",
                                        SecureKeyStore.maskedKey(
                                                this, CustomProviders.keyStoreName(draft.id)))
                                : t("الصق مفتاح API هنا (اختياري للمحلي)"),
                        false,
                        true);
        keyInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keyInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        keyField = keyInput;
        card.addView(keyInput, lpMatchTop(6));

        LinearLayout enabledRow =
                checkRowWithInfo("مفعّل", "مفعّل (يظهر في رقائق المزوّدين)", draft.enabled);
        customEnabledCheck = (CheckBox) enabledRow.getTag();
        customEnabledCheck.setTextSize(14);
        card.addView(enabledRow, lpMatchTop(10));

        Button save = primaryButton(isNew ? "حفظ المزوّد" : "حفظ الإعدادات");
        save.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        saveCustomSettings(keyInput, modelInput);
                    }
                });
        registerSettingsSensitive(save);
        card.addView(save, lpMatchTop(16));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        Button test = secondaryButton("اختبار الاتصال", teal);
        test.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        testCustomConnection(keyInput, modelInput);
                    }
                });
        registerSettingsSensitive(test);
        row.addView(test, chipParams(false));
        if (!isNew) {
            Button deleteKey = secondaryButton("حذف المفتاح", red);
            deleteKey.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            confirmDeleteCustomKey(draft);
                        }
                    });
            registerSettingsSensitive(deleteKey);
            deleteKeyButton = deleteKey;
            if (!hasKey || busy) {
                deleteKey.setEnabled(false);
                deleteKey.setAlpha(0.55f);
            }
            row.addView(deleteKey, chipParams(true));
        }
        card.addView(row, lpMatchTop(10));
        card.addView(
                infoNote(
                        "اختبار الاتصال",
                        "دون حفظ ما كتبته تلقائياً.",
                        "الاختبار يستخدم العنوان والنموذج والمفتاح المكتوبة أو المحفوظة دون حفظها"
                            + " تلقائياً: يطلب /models أولاً، وإن لم يدعمه المزوّد أرسل طلباً"
                            + " صغيراً."),
                lpMatchTop(4));

        if (!isNew) {
            Button deleteProvider = smallButton("حذف هذا المزوّد…", red);
            deleteProvider.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            CustomProviders.Provider saved =
                                    CustomProviders.find(AssistantActivity.this, draft.id);
                            if (saved != null) confirmDeleteCustomProvider(saved);
                        }
                    });
            registerSettingsSensitive(deleteProvider);
            card.addView(deleteProvider, lpMatchTop(8));
        }

        settingsPanel.addView(card, lpMatchTop(8));
    }

    /** بطاقة إدارة كل المخصصين: تفعيل/ترتيب/تعديل/حذف/اختيار/إضافة. */
    private void buildCustomProvidersCard() {
        LinearLayout card = card();
        card.addView(text("المزوّدون المخصصون", 16, ink, true), lpWrap());
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        if (providers.isEmpty()) {
            card.addView(
                    infoNote(
                            "المزوّدون المخصصون",
                            "لا مزوّد مخصص بعد.",
                            "لا مزوّد مخصص بعد. أضف أي خدمة متوافقة مع OpenAI API"
                                + " (OpenRouter/Groq/DeepSeek/Mistral/Together) أو خادماً محلياً"
                                + " (Ollama/LM Studio) بمفتاحك من حسابك لديها."),
                    lpMatchTop(8));
        }
        for (int i = 0; i < providers.size(); i++) {
            final CustomProviders.Provider p = providers.get(i);
            final boolean first = i == 0;
            final boolean last = i == providers.size() - 1;
            String baseTitle =
                    p.name == null || p.name.trim().isEmpty() ? t("مزوّد مخصص") : p.name.trim();
            String title =
                    p.settingValue().equals(provider)
                            ? I18n.tf(this, "%s  ✓ الحالي", baseTitle)
                            : baseTitle;
            TextView nameView = text(title, 15, ink, true);
            nameView.setMaxLines(1);
            nameView.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(nameView, lpMatchTop(12));
            TextView detail =
                    AssistantUi.note(
                            this,
                            I18n.tf(
                                    this,
                                    CustomProviders.hasKey(this, p.id)
                                            ? "%s  •  %s  •  مفتاح محفوظ"
                                            : "%s  •  %s  •  بلا مفتاح",
                                    p.baseUrl,
                                    p.model == null || p.model.trim().isEmpty()
                                            ? t("بلا نموذج")
                                            : p.model.trim()));
            detail.setMaxLines(2);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(detail, lpMatchTop(2));

            CheckBox enabled = checkRow("مفعّل", p.enabled);
            enabled.setTextSize(14);
            enabled.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton button, boolean checked) {
                            setCustomEnabled(p.id, checked);
                        }
                    });
            registerSettingsSensitive(enabled);
            card.addView(enabled, lpMatchTop(2));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            row.addView(
                    customActionButton(
                            "اختيار",
                            teal,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    chooseCustomProvider(p.id);
                                }
                            }),
                    chipParams(false));
            row.addView(
                    customActionButton(
                            "تعديل",
                            indigo,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    CustomProviders.Provider saved =
                                            CustomProviders.find(AssistantActivity.this, p.id);
                                    if (saved != null) {
                                        customDraft = saved.copy();
                                        refreshSettingsPanel();
                                        setSettingsStatus(
                                                I18n.tf(
                                                        AssistantActivity.this,
                                                        "تعديل «%s» في النموذج بالأعلى.",
                                                        saved.name),
                                                muted);
                                    }
                                }
                            }),
                    chipParams(true));
            card.addView(row, lpMatchTop(6));

            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setLayoutDirection(layoutDir());
            Button up =
                    customActionButton(
                            "▲ لأعلى",
                            ink,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    moveCustomProvider(p.id, -1);
                                }
                            });
            up.setEnabled(!first && !busy);
            up.setAlpha(first ? 0.55f : 1f);
            row2.addView(up, chipParams(false));
            Button down =
                    customActionButton(
                            "▼ لأسفل",
                            ink,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    moveCustomProvider(p.id, 1);
                                }
                            });
            down.setEnabled(!last && !busy);
            down.setAlpha(last ? 0.55f : 1f);
            row2.addView(down, chipParams(true));
            Button delete =
                    customActionButton(
                            "حذف…",
                            red,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    CustomProviders.Provider saved =
                                            CustomProviders.find(AssistantActivity.this, p.id);
                                    if (saved != null) {
                                        confirmDeleteCustomProvider(saved);
                                    }
                                }
                            });
            row2.addView(delete, chipParams(true));
            card.addView(row2, lpMatchTop(6));
        }

        Button add = primaryButton("+ إضافة مزوّد مخصص");
        add.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        customDraft = new CustomProviders.Provider(null, "", "", "");
                        refreshSettingsPanel();
                        setSettingsStatus(
                                t("اختر قالباً جاهزاً بالأعلى أو اكتب الاسم والعنوان يدوياً."),
                                muted);
                    }
                });
        registerSettingsSensitive(add);
        card.addView(add, lpMatchTop(14));
        card.addView(
                infoNote(
                        "مفاتيح API",
                        "مشفرة على الجهاز فقط.",
                        "المفاتيح مشفرة على الجهاز فقط لكل مزوّد، ولا تدخل المزامنة ولا النسخ"
                            + " الاحتياطي ولا السجلات. لكل مزوّد سجل محادثة مستقل على هذا الجهاز."),
                lpMatchTop(6));
        settingsPanel.addView(card, lpMatchTop(8));
    }

    private Button customActionButton(String label, int color, View.OnClickListener listener) {
        Button b = secondaryButton(label, color);
        b.setTextSize(13.5f);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setIncludeFontPadding(false);
        b.setOnClickListener(listener);
        registerSettingsSensitive(b);
        return b;
    }

    /**
     * يبني مزوّداً مؤقتاً من حقول النموذج للاختبار/جلب النماذج دون حفظ، أو يعيد null بعد عرض سبب
     * الرفض في سطر حالة الحوار.
     */
    private CustomProviders.Provider customFromForm(EditText modelInput) {
        if (customDraft == null || customBaseUrlField == null) return null;
        boolean consent = customInsecureCheck != null && customInsecureCheck.isChecked();
        String baseUrl;
        try {
            baseUrl =
                    CustomProviders.validateBaseUrl(
                            customBaseUrlField.getText().toString(),
                            consent,
                            AppPrefs.language(this));
        } catch (IllegalArgumentException e) {
            setSettingsStatus(e.getMessage(), red);
            return null;
        }
        String name = customNameField == null ? "" : customNameField.getText().toString().trim();
        if (name.isEmpty()) name = CustomProviders.hostOf(baseUrl);
        CustomProviders.Provider temp =
                new CustomProviders.Provider(
                        customDraft.id,
                        name,
                        baseUrl,
                        modelInput == null ? "" : modelInput.getText().toString().trim());
        temp.enabled = customEnabledCheck == null || customEnabledCheck.isChecked();
        temp.allowInsecureHttp = consent;
        return temp;
    }

    /** مفتاح النموذج: المكتوب، وإلا المحفوظ لهذا المزوّد. */
    private String customFormKey(EditText keyInput) {
        String typed = keyInput == null ? "" : keyInput.getText().toString().trim();
        if (!typed.isEmpty()) return typed;
        if (customDraft != null && customDraft.id != null) {
            return CustomProviders.getKey(this, customDraft.id);
        }
        return null;
    }

    private void saveCustomSettings(EditText keyInput, EditText modelInput) {
        if (busy || customDraft == null) return;
        CustomProviders.Provider form = customFromForm(modelInput);
        if (form == null) return;
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        boolean isNew = form.id == null;
        if (isNew) {
            if (providers.size() >= CustomProviders.MAX_PROVIDERS) {
                setSettingsStatus(
                        I18n.tf(
                                this,
                                "بلغت حدّ المزوّدين المخصصين (%s) — احذف مزوّداً أولاً.",
                                String.valueOf(CustomProviders.MAX_PROVIDERS)),
                        red);
                return;
            }
            form.id = CustomProviders.newId();
            providers.add(form);
        } else {
            boolean replaced = false;
            for (int i = 0; i < providers.size(); i++) {
                if (form.id.equals(providers.get(i).id)) {
                    providers.set(i, form);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) providers.add(form);
        }
        String typedKey = keyInput == null ? "" : keyInput.getText().toString().trim();
        if (!typedKey.isEmpty()) {
            try {
                CustomProviders.saveKey(this, form.id, typedKey);
            } catch (Exception e) {
                setSettingsStatus(
                        t("تعذّر حفظ المفتاح مشفراً على الجهاز. لم يُحفظ شيء — جرّب مرة أخرى."),
                        red);
                return;
            }
        }
        CustomProviders.save(this, providers);
        boolean wasCurrent = form.settingValue().equals(provider);
        customDraft = null;
        String keySuffix =
                !typedKey.isEmpty()
                        ? t(" وحُفظ مفتاحه مشفراً.")
                        : CustomProviders.hasKey(this, form.id)
                                ? t(" وبقي مفتاحه المحفوظ كما هو.")
                                : form.isLocal()
                                        ? t(" بلا مفتاح (محلي).")
                                        : t(" — لم يُضف مفتاح بعد.");
        String modelSuffix =
                form.model == null || form.model.trim().isEmpty()
                        ? t(" اختر نموذجاً بـ«جلب النماذج» قبل المحادثة.")
                        : "";
        String result =
                I18n.tf(
                        this,
                        isNew ? "أُضيف المزوّد «%s»%s%s" : "حُفظت إعدادات «%s»%s%s",
                        form.name,
                        keySuffix,
                        modelSuffix);
        toast(result);
        if (form.enabled && (isNew || wasCurrent)) {
            // اختيار المزوّد المحفوظ مباشرة حتى يبدأ المستخدم به.
            provider = form.settingValue();
            rememberProvider(provider);
            loadMessages();
            renderMessages(true);
        } else if (!form.enabled && wasCurrent) {
            provider = fallbackProvider();
            rememberProvider(provider);
            loadMessages();
            renderMessages(true);
        }
        refreshChips();
        refreshProviderNote();
        refreshSettingsPanel();
        setSettingsStatus(result, teal);
        updateIdleStatus();
    }

    private void testCustomConnection(EditText keyInput, EditText modelInput) {
        if (busy) return;
        CustomProviders.Provider form = customFromForm(modelInput);
        if (form == null) return;
        String key = customFormKey(keyInput);
        setBusy(true);
        setSettingsStatus(I18n.tf(this, "جارٍ اختبار الاتصال بـ%s…", form.name), muted);
        showStatus(I18n.tf(this, "جارٍ اختبار الاتصال بـ%s…", form.name), false);
        AiClient.testCustomAsync(
                this,
                form,
                key,
                new AiClient.Callback() {
                    @Override
                    public void onSuccess(String text) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        hideStatus();
                        setSettingsStatus(text, teal);
                        addNoticeBubble(text, false);
                        updateIdleStatus();
                    }

                    @Override
                    public void onError(String arabicMessage) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        hideStatus();
                        String result =
                                I18n.tf(
                                        AssistantActivity.this,
                                        "✗ فشل اختبار الاتصال.\n%s",
                                        arabicMessage);
                        setSettingsStatus(result, red);
                        addNoticeBubble(result, false);
                        updateIdleStatus();
                    }
                });
    }

    private void fetchCustomModels(final EditText modelInput) {
        if (busy) return;
        CustomProviders.Provider form = customFromForm(modelInput);
        if (form == null) return;
        String key = customFormKey(keyField);
        setBusy(true);
        setSettingsStatus(I18n.tf(this, "جارٍ جلب النماذج من %s…", form.name), muted);
        AiClient.fetchModelsAsync(
                this,
                form,
                key,
                new AiClient.ModelsCallback() {
                    @Override
                    public void onModels(List<String> modelIds) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        setSettingsStatus(
                                I18n.tf(
                                        AssistantActivity.this,
                                        "وصلت قائمة نماذج %s (%s) — اختر نموذجاً ثم احفظ.",
                                        form.name,
                                        String.valueOf(modelIds.size())),
                                teal);
                        showModelPicker(form.name, modelIds, modelInput);
                    }

                    @Override
                    public void onError(String arabicMessage) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        setSettingsStatus(
                                I18n.tf(
                                        AssistantActivity.this,
                                        "✗ تعذّر جلب النماذج.\n%s",
                                        arabicMessage),
                                red);
                    }
                });
    }

    /** منتقي نماذج ببحث فوري؛ الضغط يملأ حقل النموذج دون حفظ تلقائي. */
    private void showModelPicker(
            String providerName, final List<String> models, final EditText modelInput) {
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setPadding(dp(16), dp(8), dp(16), dp(8));
        scroll.addView(column);

        final EditText search = inputField(t("ابحث في النماذج…"), false, false);
        search.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        search.setTextDirection(View.TEXT_DIRECTION_LTR);
        column.addView(search, lpMatch());
        final TextView count = AssistantUi.note(this, "");
        column.addView(count, lpMatchTop(6));
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setLayoutDirection(layoutDir());
        column.addView(results, lpMatchTop(6));

        final AlertDialog dialog =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(I18n.tf(this, "نماذج %s", providerName))
                        .setView(scroll)
                        .setNegativeButton(t("إغلاق"), null)
                        .create();

        final Runnable render =
                new Runnable() {
                    @Override
                    public void run() {
                        List<String> filtered =
                                CustomProviders.filterModels(models, search.getText().toString());
                        results.removeAllViews();
                        int shown = Math.min(filtered.size(), 200);
                        count.setText(
                                filtered.isEmpty()
                                        ? t("لا نموذج يطابق البحث.")
                                        : I18n.tf(
                                                AssistantActivity.this,
                                                "عرض %s من %s نموذجاً — اضغط للاختيار.",
                                                String.valueOf(shown),
                                                String.valueOf(filtered.size())));
                        for (int i = 0; i < shown; i++) {
                            final String modelId = filtered.get(i);
                            Button pick = secondaryButton(modelId, teal);
                            pick.setTextSize(13.5f);
                            pick.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                            pick.setContentDescription(
                                    I18n.tf(AssistantActivity.this, "اختيار النموذج %s", modelId));
                            pick.setOnClickListener(
                                    new View.OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            haptic(v);
                                            modelInput.setText(modelId);
                                            modelInput.setSelection(modelId.length());
                                            setSettingsStatus(
                                                    I18n.tf(
                                                            AssistantActivity.this,
                                                            "اخترت النموذج «%s». اضغط «حفظ» ثم"
                                                                + " «اختبار الاتصال».",
                                                            modelId),
                                                    teal);
                                            dialog.dismiss();
                                        }
                                    });
                            results.addView(pick, lpMatchTop(6));
                        }
                    }
                };
        search.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        render.run();
                    }
                });
        render.run();
        dialog.show();
        prepareFloatingDialog(dialog);
    }

    private void chooseCustomProvider(String id) {
        if (busy) return;
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        CustomProviders.Provider p = CustomProviders.findById(providers, id);
        if (p == null) return;
        if (!p.enabled) {
            p.enabled = true;
            CustomProviders.save(this, providers);
        }
        customDraft = null;
        provider = p.settingValue();
        rememberProvider(provider);
        refreshChips();
        refreshProviderNote();
        loadMessages();
        renderMessages(true);
        refreshSettingsPanel();
        setSettingsStatus(I18n.tf(this, "المزوّد الحالي الآن «%s».", p.name), teal);
        updateIdleStatus();
    }

    private void setCustomEnabled(String id, boolean enabled) {
        if (busy) return;
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        CustomProviders.Provider p = CustomProviders.findById(providers, id);
        if (p == null || p.enabled == enabled) return;
        p.enabled = enabled;
        CustomProviders.save(this, providers);
        boolean wasCurrent = p.settingValue().equals(provider);
        if (!enabled && wasCurrent) {
            provider = fallbackProvider();
            rememberProvider(provider);
            customDraft = null;
            loadMessages();
            renderMessages(true);
        }
        refreshChips();
        refreshProviderNote();
        if (!enabled && wasCurrent) {
            // نموذج المزوّد المعطّل لم يعد إعدادات الحالي: إعادة بناء.
            refreshSettingsPanel();
        }
        // غير ذلك لا نعيد بناء اللوحة حتى لا يقفز موضع التمرير أثناء
        // التبديل؛ الرقائق والشارة تحدّثتا وحالة الخانة ظاهرة كما هي.
        updateIdleStatus();
    }

    private void moveCustomProvider(String id, int delta) {
        if (busy) return;
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        if (!CustomProviders.move(providers, id, delta)) return;
        CustomProviders.save(this, providers);
        refreshChips();
        refreshSettingsPanel();
    }

    private void confirmDeleteCustomKey(final CustomProviders.Provider draft) {
        if (busy || draft.id == null) return;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(I18n.tf(this, "حذف مفتاح %s؟", draft.name))
                .setMessage(
                        t(
                                "سيُحذف المفتاح المشفر من هذا الجهاز نهائياً، ولن يعمل المزوّد حتى"
                                    + " تضيف مفتاحاً من جديد (الخادم المحلي قد يعمل بلا مفتاح)."
                                    + " تبقى محادثتك وإعدادات المزوّد كما هي."))
                .setPositiveButton(
                        t("حذف المفتاح"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                CustomProviders.deleteKey(AssistantActivity.this, draft.id);
                                String result =
                                        I18n.tf(
                                                AssistantActivity.this,
                                                "حُذف مفتاح «%s» من هذا الجهاز.",
                                                draft.name);
                                toast(result);
                                refreshSettingsPanel();
                                setSettingsStatus(result, amber);
                                refreshProviderNote();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    /**
     * حذف مزوّد مخصص: المفتاح المشفر يُمسح دائماً، وسجل المحادثة يبقى افتراضياً ولا يُحذف إلا بخانة
     * اختيار صريحة في الحوار (قرار موثق: الحذف لا يفاجئ المستخدم بمسح سجله، لكن سجلاً محفوظاً بلا
     * مزوّد لن يظهر في الواجهة ما لم يُحذف صراحة).
     */
    private void confirmDeleteCustomProvider(final CustomProviders.Provider target) {
        if (busy) return;
        final CheckBox deleteHistory = checkRow("حذف سجل محادثة هذا المزوّد أيضاً", false);
        deleteHistory.setTextSize(14.5f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(layoutDir());
        box.setPadding(dp(16), dp(4), dp(16), dp(4));
        box.addView(
                AssistantUi.note(
                        this,
                        I18n.tf(
                                this,
                                "سيُحذف المزوّد «%s» ومفتاحه المشفر من هذا الجهاز نهائياً. سجل"
                                    + " المحادثة يبقى محفوظاً على الجهاز افتراضياً لكنه لن يظهر في"
                                    + " الواجهة بعد حذف مزوّده؛ فعّل الخانة إن أردت مسحه أيضاً. لا"
                                    + " تتأثر مهامك ولا المزوّدون الآخرون.",
                                target.name)),
                lpMatch());
        box.addView(deleteHistory, lpMatchTop(8));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(I18n.tf(this, "حذف المزوّد «%s»؟", target.name))
                .setView(box)
                .setPositiveButton(
                        t("حذف المزوّد"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                deleteCustomProvider(target, deleteHistory.isChecked());
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void deleteCustomProvider(CustomProviders.Provider target, boolean deleteHistory) {
        List<CustomProviders.Provider> providers = CustomProviders.load(this);
        List<CustomProviders.Provider> kept = new ArrayList<>();
        for (CustomProviders.Provider p : providers) {
            if (!target.id.equals(p.id)) kept.add(p);
        }
        CustomProviders.save(this, kept);
        CustomProviders.deleteKey(this, target.id);
        if (deleteHistory) {
            TaskDb db = new TaskDb(this);
            try {
                db.clearChat(target.settingValue());
            } finally {
                db.close();
            }
        }
        if (customDraft != null && target.id.equals(customDraft.id)) {
            customDraft = null;
        }
        boolean wasCurrent = target.settingValue().equals(provider);
        if (wasCurrent) {
            provider = fallbackProvider();
            rememberProvider(provider);
            loadMessages();
            renderMessages(true);
        }
        String result =
                I18n.tf(
                        this,
                        deleteHistory
                                ? "حُذف المزوّد «%s» ومفتاحه وسجل محادثته."
                                : "حُذف المزوّد «%s» ومفتاحه. بقي سجل محادثته محفوظاً على الجهاز"
                                      + " دون أن يظهر في الواجهة.",
                        target.name);
        toast(result);
        refreshChips();
        refreshProviderNote();
        refreshSettingsPanel();
        setSettingsStatus(result, amber);
        updateIdleStatus();
    }

    private LinearLayout.LayoutParams chipParams(boolean second) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (second) lp.setMarginStart(dp(10));
        return lp;
    }

    private void saveSettings(String p, EditText keyInput, EditText modelInput) {
        if (busy) return;
        String typedKey = keyInput.getText().toString().trim();
        boolean hadKey = SecureKeyStore.hasKey(this, p);
        if (!typedKey.isEmpty()) {
            try {
                SecureKeyStore.saveKey(this, p, typedKey);
            } catch (Exception e) {
                toast("تعذّر حفظ المفتاح مشفراً على الجهاز. لم يُحفظ شيء — جرّب مرة أخرى.");
                return;
            }
        }
        String model = resolveModel(p, modelInput.getText().toString());
        AppPrefs.setAiModel(this, p, model);
        String result;
        if (!typedKey.isEmpty()) {
            result = t("حُفظ المفتاح مشفراً على الجهاز وحُفظ النموذج.");
        } else if (hadKey) {
            result = t("حُفظ النموذج، وبقي المفتاح المحفوظ كما هو.");
        } else {
            result = t("حُفظ النموذج. لم يُضف مفتاح بعد — الصقه ثم احفظ.");
        }
        toast(result);
        // إعادة البناء تمسح المفتاح المكتوب من الشاشة وتحدّث التلميح المقنّع.
        refreshSettingsPanel();
        setSettingsStatus(result, (!typedKey.isEmpty() || hadKey) ? teal : amber);
        refreshProviderNote();
    }

    private void confirmDeleteKey(final String p) {
        if (busy) return;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(
                        I18n.tf(
                                this,
                                "حذف مفتاح %s؟",
                                AiLogic.providerLabel(p, AppPrefs.language(this))))
                .setMessage(
                        t(
                                "سيُحذف المفتاح المشفر من هذا الجهاز نهائياً، ولن يعمل الرد الفوري"
                                    + " حتى تضيف مفتاحاً من جديد. تبقى محادثتك المحفوظة والمشاركة"
                                    + " الخارجية متاحتين."))
                .setPositiveButton(
                        t("حذف المفتاح"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                SecureKeyStore.deleteKey(AssistantActivity.this, p);
                                String result =
                                        I18n.tf(
                                                AssistantActivity.this,
                                                "حُذف مفتاح %s من هذا الجهاز.",
                                                AiLogic.providerLabel(
                                                        p,
                                                        AppPrefs.language(AssistantActivity.this)));
                                toast(result);
                                refreshSettingsPanel();
                                setSettingsStatus(result, amber);
                                refreshProviderNote();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void testConnection(final String p, EditText keyInput, EditText modelInput) {
        if (busy) return;
        String key = resolveKey(p, keyInput.getText().toString());
        if (key == null || key.trim().isEmpty()) {
            String result =
                    I18n.tf(
                            this,
                            "لا يوجد مفتاح لاختباره لدى %s. الصق مفتاحك في حقل المفتاح (أو احفظه"
                                + " أولاً) ثم اضغط «اختبار الاتصال».",
                            AiLogic.providerLabel(p, AppPrefs.language(this)));
            setSettingsStatus(result, amber);
            addNoticeBubble(result, false);
            return;
        }
        String model = resolveModel(p, modelInput.getText().toString());
        setBusy(true);
        setSettingsStatus(
                I18n.tf(
                        this,
                        "جارٍ اختبار الاتصال بـ%s…",
                        AiLogic.providerLabel(p, AppPrefs.language(this))),
                muted);
        showStatus(
                I18n.tf(
                        this,
                        "جارٍ اختبار الاتصال بـ%s…",
                        AiLogic.providerLabel(p, AppPrefs.language(this))),
                false);
        AiClient.sendAsync(
                this,
                p,
                model,
                key,
                "أجب بإيجاز شديد.",
                "رد بكلمة: جاهز",
                new AiClient.Callback() {
                    @Override
                    public void onSuccess(String text) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        hideStatus();
                        String result =
                                I18n.tf(
                                        AssistantActivity.this,
                                        "✓ نجح اختبار الاتصال بـ%s. الرد: %s",
                                        AiLogic.providerLabel(
                                                p, AppPrefs.language(AssistantActivity.this)),
                                        text);
                        setSettingsStatus(result, teal);
                        addNoticeBubble(result, false);
                        updateIdleStatus();
                    }

                    @Override
                    public void onError(String arabicMessage) {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false);
                        hideStatus();
                        String result =
                                I18n.tf(
                                        AssistantActivity.this,
                                        "✗ فشل اختبار الاتصال بـ%s.\n%s",
                                        AiLogic.providerLabel(
                                                p, AppPrefs.language(AssistantActivity.this)),
                                        arabicMessage);
                        setSettingsStatus(result, red);
                        addNoticeBubble(result, false);
                        updateIdleStatus();
                    }
                });
    }

    private String resolveModel(String p, String typed) {
        String model = typed == null ? "" : typed.trim();
        if (!model.isEmpty()) return model;
        CustomProviders.Provider custom = customProviderFor(p);
        if (custom != null) {
            return custom.model == null ? "" : custom.model.trim();
        }
        return AiLogic.defaultModel(p);
    }

    private String resolveKey(String p, String typed) {
        String key = typed == null ? "" : typed.trim();
        return key.isEmpty() ? SecureKeyStore.getKey(this, keyStoreNameFor(p)) : key;
    }

    // ---------- مشاركة خارجية ثانوية ----------

    private void shareToProviderApp(String p) {
        String prompt = inputField.getText().toString().trim();
        if (prompt.isEmpty()) {
            prompt = t("ساعدني في تنظيم مهامي وترتيب أولوياتي ووضع خطّة عملية لليوم.");
        }
        String text = AiLogic.shareText(prompt, attachCheck.isChecked() ? tasksContext() : null);
        shareTextToPackage(
                AiLogic.providerAppPackage(p),
                text,
                I18n.tf(this, "مشاركة إلى %s", AiLogic.providerLabel(p, AppPrefs.language(this))));
    }

    /**
     * مشاركة نص موجهة لحزمة تطبيق إن كانت مثبتة، وإلا منتقي عام، مع سقوط آمن عند غياب أي تطبيق
     * مشاركة.
     */
    private void shareTextToPackage(String packageName, String text, String chooserTitle) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, t("مهامي — المساعد الذكي"));
        send.putExtra(Intent.EXTRA_TEXT, text);
        if (packageName != null && isPackageInstalled(packageName)) {
            send.setPackage(packageName);
            try {
                startActivity(send);
                return;
            } catch (ActivityNotFoundException e) {
                send.setPackage(null); // سقوط آمن للمنتقي العام بالأسفل
            }
        }
        try {
            startActivity(Intent.createChooser(send, chooserTitle));
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق متاح للمشاركة على هذا الجهاز.");
        }
    }

    private boolean isPackageInstalled(String packageName) {
        try {
            getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
