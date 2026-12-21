package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * بحث «مهامي» وحده داخل صف ترويستها نفسه (0.6.29): قائمة | حقل بوزن 1 ومسح متراكب داخله | ميكروفون
 * | إغلاق | 🔍، بلا صف بحث أسفل الترويسة وبلا بحث في التركيز/المساعد/الإحصائيات (درجها يبقى).
 * العنوان يختفي عند الفتح ويعود عند الإغلاق بكل المسارات عبر مزامنة مركزية في applyState بمرجع
 * عنوان اختياري (bindTitle)، وارتفاع الصف ثابت 48dp فلا قفز. الحالة والانتقالات في TopSearchLogic
 * الخالص؛ هنا الربط بالحقل ولوحة المفاتيح وزر الميكروفون القائم في BaseActivity (شريط صوتي داخل
 * التطبيق، النتيجة تُدرج للمراجعة ولا تُرسل تلقائياً).
 *
 * <p>الفلترة فورية عند المضيف (onQueryChanged)؛ زر بحث لوحة المفاتيح يخفيها فقط فلا توجيه من صفحة
 * أخرى. الإغلاق يمسح النص دائماً فلا فلتر خفي؛ المسح يبقي البحث مفتوحاً مركّزاً وزرّه INVISIBLE بلا
 * نص فلا يتغيّر عرض الحقل أبداً.
 *
 * <p>الوصل في MainActivity: حقل TopSearchUi واحد، view() داخل صف الترويسة بين العنوان وزر البحث،
 * bindTitle(title)، searchButton() آخر الصف، handleBackPressed() بعد الدرج وقبل الرجوع العادي
 * (TopSearchLogic.backAction).
 */
public final class TopSearchUi {

    /** مضيف البحث: كل الدوال اختيارية بقيم افتراضية آمنة. */
    public interface Host {
        /** نص تغيّر (كتابة/مسح/إغلاق/ميكروفون). */
        default void onQueryChanged(String query) {}

        /** فُتح البحث بزر الترويسة/برمجياً. */
        default void onSearchOpened() {}

        /** أُغلق البحث (ونصه مُسح قبل هذا الإشعار). */
        default void onSearchClosed() {}

        /**
         * هل يجوز فتح البحث الآن؟ حالة لا تحتمل حقلاً ولوحة مفاتيح تعيد false فيبقى مطوياً ولا
         * يُسرق تركيز.
         */
        default boolean canOpenSearch() {
            return true;
        }

        /** فُتح البحث وهو محظور: رسالة المضيف التوضيحية. */
        default void onSearchBlocked() {}

        /** مفتاح تلميح الحقل العربي (يُترجم عند العرض). */
        default String hintKey() {
            return "ابحث عن مهمة…";
        }
    }

    /** ارتفاع ثابت لصف البحث داخل الترويسة (dp). */
    public static final int ROW_HEIGHT_DP = 48;

    private final BaseActivity activity;
    private final Host host;
    private final TopSearchLogic.State state;

    private LinearLayout row;
    private EditText field;
    private Button clearButton;
    private Button micButton;
    private Button closeButton;
    private Button headerButton;

    /** عنوان الترويسة: يختفي مفتوحاً ويعود مغلقاً. */
    private View titleView;

    /** لون أيقونات الترويسة (أبيض فوق تدرّج عادة). */
    private int headerTextColor;

    private boolean suppressWatcher;

    public TopSearchUi(BaseActivity activity, Host host, String initialQuery) {
        this.activity = activity;
        this.host = host != null ? host : new Host() {};
        this.headerTextColor = activity.ink;
        this.state = new TopSearchLogic.State(initialQuery);
        buildRow();
        applyState(false);
    }

    public TopSearchUi(BaseActivity activity, Host host) {
        this(activity, host, "");
    }

    // ---------- بناء صف الترويسة وزر البحث ----------

    private void buildRow() {
        row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(activity.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        // وسم منع سحب الأقسام: الحقل وميكروفونه يملكان
        // اللمس، وسحب أفقي فوقهما لا ينقّل قسماً.
        row.setTag(SwipeNavLogic.NO_NAV_TAG);

        // حقل بوزن 1 ومسح متراكب داخله عند جهة النهاية:
        // حشوة نهاية ثابتة وزر INVISIBLE بلا نص فلا قفز
        // عرض عند ظهور المسح/اختفائه.
        FrameLayout fieldFrame = new FrameLayout(activity);
        fieldFrame.setLayoutDirection(activity.layoutDir());
        field = new EditText(activity);
        if (!state.query().isEmpty()) {
            field.setText(state.query());
            field.setSelection(state.query().length());
        }
        field.setHint(activity.t(host.hintKey()));
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setTextSize(14);
        field.setTypeface(activity.appFont(false));
        field.setTextColor(activity.ink);
        field.setHintTextColor(activity.muted);
        field.setLayoutDirection(activity.layoutDir());
        field.setTextDirection(activity.textDir());
        field.setIncludeFontPadding(false);
        field.setPaddingRelative(activity.dp(14), 0, activity.dp(44), 0);
        field.setBackground(
                activity.roundedBorder(
                        activity.surface, activity.border, DisplayLogic.RADIUS_CONTROL));
        field.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {
                        if (suppressWatcher) return;
                        if (state.setQuery(s.toString())) {
                            applyState(false);
                            host.onQueryChanged(state.query());
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        field.setOnEditorActionListener(
                new TextView.OnEditorActionListener() {
                    @Override
                    public boolean onEditorAction(
                            TextView v, int actionId, android.view.KeyEvent event) {
                        if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                            submit();
                            return true;
                        }
                        return false;
                    }
                });
        fieldFrame.addView(
                field,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(ROW_HEIGHT_DP)));

        clearButton = iconButton("✕", activity.t("مسح البحث"), activity.muted);
        clearButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        clear();
                    }
                });
        FrameLayout.LayoutParams clearLp =
                new FrameLayout.LayoutParams(activity.dp(40), activity.dp(ROW_HEIGHT_DP));
        clearLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        fieldFrame.addView(clearButton, clearLp);
        LinearLayout.LayoutParams frameLp =
                new LinearLayout.LayoutParams(0, activity.dp(ROW_HEIGHT_DP), 1f);
        frameLp.setMarginStart(activity.dp(2));
        row.addView(fieldFrame, frameLp);

        // ميكروفون البحث القائم: شريط صوتي داخل التطبيق
        // يدرج النص في الحقل للمراجعة (TARGET_SEARCH)،
        // بخلفية شفافة تناسب صف الترويسة.
        micButton = activity.speechMicButton(field, SpeechInputLogic.TARGET_SEARCH);
        micButton.setBackgroundColor(Color.TRANSPARENT);
        row.addView(micButton, sideButtonLp());

        closeButton = iconButton("⌃", activity.t("إغلاق"), headerTextColor);
        closeButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        close();
                    }
                });
        row.addView(closeButton, sideButtonLp());
    }

    private LinearLayout.LayoutParams sideButtonLp() {
        return new LinearLayout.LayoutParams(activity.dp(48), activity.dp(ROW_HEIGHT_DP));
    }

    private Button iconButton(String glyph, String description, int textColor) {
        Button b = new Button(activity);
        b.setText(glyph);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setContentDescription(description);
        return b;
    }

    /**
     * صف البحث لإدراجه داخل صف الترويسة نفسه بين العنوان وزر 🔍، بوزن 1 وارتفاع ثابت؛ مطوياً GONE
     * فيأخذ العنوان العرض كله.
     */
    public View view() {
        return row;
    }

    /** معاملات إدراج الصف في الترويسة: وزن 1 ثابت. */
    public LinearLayout.LayoutParams layoutParams() {
        return new LinearLayout.LayoutParams(0, activity.dp(ROW_HEIGHT_DP), 1f);
    }

    /**
     * ربط عنوان الترويسة: applyState المركزية تخفيه عند الفتح وتعيده عند الإغلاق بكل المسارات
     * (زر/إغلاق/مسح/رجوع/درج/استعادة ابتدائية).
     */
    public void bindTitle(View title) {
        titleView = title;
        applyState(false);
    }

    /**
     * زر بحث الترويسة الخفيف (48dp بلا صندوق مربع): textColor أبيض فوق تدرّج الترويسة، ويصبغ
     * ميكروفون/إغلاق الصف بلونه نفسه. ضغطه يطوي/يفتح البحث؛ وحالته البصرية تتبع الفتح.
     */
    public Button searchButton(int textColor) {
        headerTextColor = textColor;
        Button b = new Button(activity);
        b.setText("🔍");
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
        b.setContentDescription(activity.t("بحث"));
        b.setLayoutParams(new LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        toggle();
                    }
                });
        headerButton = b;
        applyState(false);
        return b;
    }

    /** حقل البحث نفسه (تركيز/اختبار/ميكروفون خارجي). */
    public EditText field() {
        return field;
    }

    // ---------- الحالة والانتقالات ----------

    public boolean isExpanded() {
        return state.isExpanded();
    }

    public String query() {
        return state.query();
    }

    /** طيّ/فتح بزر الترويسة: الطيّ يمسح النص دائماً. */
    public void toggle() {
        if (state.isExpanded()) close();
        else open(true);
    }

    /**
     * فتح البحث؛ showKeyboard يركّز الحقل ويظهر لوحة المفاتيح (فتح بزر الترويسة)، وبدونه يظهر فقط
     * (نص مستعاد لا يفرض لوحة مفاتيح). المحظور من المضيف لا يفتح ولا يسرق تركيزاً.
     */
    public boolean open(boolean showKeyboard) {
        if (!state.isExpanded() && !host.canOpenSearch()) {
            host.onSearchBlocked();
            return false;
        }
        boolean changed = state.open();
        applyState(showKeyboard);
        if (changed) host.onSearchOpened();
        return true;
    }

    /** إغلاق ومسح وإعادة عنوان: لا فلتر خفي أبداً. */
    public void close() {
        boolean hadQuery = !state.query().isEmpty();
        boolean changed = state.close(true);
        if (!changed) {
            applyState(false);
            return;
        }
        syncFieldFromState();
        applyState(false);
        hideKeyboard();
        if (hadQuery) host.onQueryChanged(state.query());
        host.onSearchClosed();
    }

    /** مسح النص مع بقاء البحث مفتوحاً مركّزاً. */
    public void clear() {
        if (!state.clear()) return;
        syncFieldFromState();
        applyState(true);
        host.onQueryChanged(state.query());
    }

    /** إرسال صريح: فلترة فورية قائمة، إخفاء لوحة فقط. */
    public void submit() {
        hideKeyboard();
    }

    /**
     * زر الرجوع: بحث مفتوح يُغلق (ويمسح ويعيد العنوان) ويُستهلك؛ الدرج المفتوح يسبقه عند المضيف
     * (TopSearchLogic.backAction).
     */
    public boolean handleBackPressed() {
        if (!state.isExpanded()) return false;
        close();
        return true;
    }

    /** إخفاء لوحة المفاتيح دون تغيير الحالة (فتح درج). */
    public void hideKeyboard() {
        InputMethodManager imm =
                (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && field.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
    }

    // ---------- تطبيق الحالة على الواجهة ----------

    private void syncFieldFromState() {
        if (state.query().equals(field.getText().toString())) {
            return;
        }
        suppressWatcher = true;
        field.setText(state.query());
        field.setSelection(state.query().length());
        suppressWatcher = false;
    }

    /**
     * مزامنة مركزية واحدة لكل مسارات الفتح/الإغلاق: صف البحث والعنوان متعاكسان دائماً، والمسح
     * INVISIBLE بلا نص فلا قفز عرض، وأيقونات الصف بلون الترويسة.
     */
    private void applyState(boolean focusAndKeyboard) {
        boolean expanded = state.isExpanded();
        row.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (titleView != null) {
            titleView.setVisibility(expanded ? View.GONE : View.VISIBLE);
        }
        clearButton.setVisibility(state.clearVisible() ? View.VISIBLE : View.INVISIBLE);
        if (micButton != null) {
            micButton.setTextColor(headerTextColor);
        }
        if (closeButton != null) {
            closeButton.setTextColor(headerTextColor);
        }
        if (headerButton != null) {
            headerButton.setAlpha(expanded ? 1f : 0.92f);
            headerButton.setSelected(expanded);
        }
        if (focusAndKeyboard && expanded) {
            field.requestFocus();
            field.setSelection(field.getText().length());
            InputMethodManager imm =
                    (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }
}
