package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import java.util.List;

/**
 * منتقي لغة واحد مشترك (0.6.29) يستدعيه إعدادات «المظهر واللغة» وعنصر اللغة في القائمة الجانبية
 * معاً، فلا نسختان تنحرفان: بحث بالاسم الأصلي/ الإنجليزي/الرمز، «حسب لغة الهاتف» والست المدمجة
 * والحزم المضافة، علامة ✓ للحالية، حفظ متزامن وتأكيد باللغة المختارة نفسها ثم
 * BaseActivity.applyLanguageChange يعيد تهيئة كل الشاشات باتجاهها. الاستخراج من
 * SettingsSectionActivity دون تغيير سلوك.
 */
public final class LanguagePickerUi {

    private LanguagePickerUi() {}

    /** اتجاه لغة بصيغة العرض المترجمة. */
    public static String directionLabel(BaseActivity activity, boolean rtl) {
        return activity.t(rtl ? "من اليمين لليسار (RTL)" : "من اليسار لليمين (LTR)");
    }

    /** سطر تعريف لغة: الاسم بلغتها • الرمز • الاتجاه. */
    public static String displayLine(BaseActivity activity, String mode) {
        if (I18n.SYSTEM.equals(mode)) {
            String effective = AppPrefs.language(activity);
            return activity.t("حسب لغة الهاتف")
                    + " • "
                    + I18n.nativeName(effective)
                    + " • "
                    + effective
                    + " • "
                    + directionLabel(activity, I18n.isRtlLanguage(effective));
        }
        if (LanguagePackLogic.isCustomMode(mode)) {
            LanguagePackLogic.Pack pack = I18n.customPack(mode);
            if (pack == null) return I18n.nativeName("ar");
            String code =
                    pack.code == null || pack.code.isEmpty() ? activity.t("لغة مضافة") : pack.code;
            return pack.name + " • " + code + " • " + directionLabel(activity, pack.rtl);
        }
        String code = I18n.normalizeLanguage(mode);
        return I18n.nativeName(code)
                + " • "
                + code
                + " • "
                + directionLabel(activity, I18n.isRtlLanguage(code));
    }

    /**
     * تسمية عنصر اللغة في الدرج: «اللغة: الاسم • رمز» بالوضع الحالي (حسب الهاتف باسمه، والمضافة
     * باسمها ورمزها، والمدمجة باسمها الأصلي ورمزها).
     */
    public static String drawerLabel(BaseActivity activity) {
        String mode = AppPrefs.languageMode(activity);
        String name;
        String code;
        if (I18n.SYSTEM.equals(mode)) {
            name = activity.t("حسب لغة الهاتف");
            code = AppPrefs.language(activity);
        } else if (LanguagePackLogic.isCustomMode(mode)) {
            LanguagePackLogic.Pack pack = I18n.customPack(mode);
            if (pack == null) {
                name = I18n.nativeName("ar");
                code = "ar";
            } else {
                name = pack.name;
                code =
                        pack.code == null || pack.code.isEmpty()
                                ? activity.t("لغة مضافة")
                                : pack.code;
            }
        } else {
            code = I18n.normalizeLanguage(mode);
            name = I18n.nativeName(code);
        }
        return DisplayLogic.protectUnits(
                DrawerLogic.languageLabel(activity.t("اللغة"), name, code));
    }

    /**
     * حفظ اختيار لغة وتأكيده مرئياً باللغة المختارة نفسها. لا عودة مبكرة عند اختيار الحالية
     * (0.6.24): كان الضغط عليها ينتهي بلا أثر فيبدو المنتقي ميتاً. الحفظ متزامن في AppPrefs فيصمد
     * بعد الإغلاق، والتأكيد بسياق التطبيق فينجو من إعادة إنشاء الشاشة التالية له.
     */
    public static void saveChoice(BaseActivity activity, String mode) {
        AppPrefs.setLanguage(activity, mode);
        Toast.makeText(
                        activity.getApplicationContext(),
                        DisplayLogic.protectUnits(
                                I18n.tf(
                                        activity,
                                        "اللغة الحالية: %s",
                                        displayLine(activity, AppPrefs.languageMode(activity)))),
                        Toast.LENGTH_SHORT)
                .show();
    }

    /** حفظ ثم إعادة تهيئة كل الشاشات باللغة الجديدة. */
    public static void applyChoice(BaseActivity activity, String mode) {
        saveChoice(activity, mode);
        activity.applyLanguageChange();
    }

    /** قائمة اختيار لغة مع بحث بالاسم الأصلي/الإنجليزي/الرمز. */
    public static void show(final BaseActivity activity) {
        final List<LanguagePackLogic.Pack> packs = CustomLanguageStore.list(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(activity.layoutDir());
        root.setPadding(activity.dp(16), activity.dp(8), activity.dp(16), activity.dp(8));
        final EditText search = activity.inputField("ابحث عن لغة بالاسم أو الرمز…", false, false);
        root.addView(search, activity.lpMatch());
        ScrollView scroll = new ScrollView(activity);
        scroll.setLayoutDirection(activity.layoutDir());
        final LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setLayoutDirection(activity.layoutDir());
        scroll.addView(
                rows,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(400)));

        final AlertDialog dialog =
                new AlertDialog.Builder(activity, activity.dialogTheme())
                        .setTitle(activity.t("اختيار اللغة"))
                        .setView(root)
                        .setNegativeButton(activity.t("إلغاء"), null)
                        .create();
        final Runnable fill =
                new Runnable() {
                    @Override
                    public void run() {
                        rows.removeAllViews();
                        String query = search.getText() == null ? "" : search.getText().toString();
                        String current = AppPrefs.languageMode(activity);
                        if (LanguagePackLogic.matchesSearch(
                                query,
                                activity.t("حسب لغة الهاتف"),
                                "system",
                                I18n.nativeName(AppPrefs.language(activity)))) {
                            rows.addView(
                                    languageRow(
                                            activity,
                                            dialog,
                                            I18n.SYSTEM,
                                            activity.t("حسب لغة الهاتف"),
                                            displayLine(activity, I18n.SYSTEM),
                                            I18n.SYSTEM.equals(current)),
                                    activity.lpMatchTop(6));
                        }
                        for (int i = 0; i < I18n.LANGUAGES.length; i++) {
                            String code = I18n.LANGUAGES[i];
                            if (!LanguagePackLogic.matchesSearch(
                                    query, I18n.NATIVE_NAMES[i], I18n.ENGLISH_NAMES[i], code)) {
                                continue;
                            }
                            rows.addView(
                                    languageRow(
                                            activity,
                                            dialog,
                                            code,
                                            I18n.NATIVE_NAMES[i],
                                            I18n.ENGLISH_NAMES[i]
                                                    + " • "
                                                    + code
                                                    + " • "
                                                    + directionLabel(
                                                            activity, I18n.isRtlLanguage(code)),
                                            code.equals(current)),
                                    activity.lpMatchTop(6));
                        }
                        for (LanguagePackLogic.Pack pack : packs) {
                            String mode = LanguagePackLogic.modeFor(pack.id, pack.rtl);
                            if (!LanguagePackLogic.matchesSearch(
                                    query, pack.name, pack.code, activity.t("لغة مضافة"))) {
                                continue;
                            }
                            rows.addView(
                                    languageRow(
                                            activity,
                                            dialog,
                                            mode,
                                            pack.name,
                                            displayLine(activity, mode)
                                                    + " • "
                                                    + activity.t("لغة مضافة"),
                                            mode.equals(current)),
                                    activity.lpMatchTop(6));
                        }
                    }
                };
        search.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        fill.run();
                    }
                });
        fill.run();
        // عبر المسار الآمن الموحّد لا dialog.show() الخام
        // (0.6.24): عرض آمن وadjustResize ولوحة مفاتيح
        // مخفية، فلا يسرق حقل البحث التركيز واللوحة فوق
        // صفوف اللغات عند الفتح؛ البحث يعمل عند لمسه.
        activity.showPreparedDialog(dialog);
        search.clearFocus();
    }

    private static Button languageRow(
            final BaseActivity activity,
            final AlertDialog dialog,
            final String mode,
            String name,
            String meta,
            boolean selected) {
        Button row =
                selected ? activity.primaryButton("") : activity.secondaryButton("", activity.ink);
        row.setText(DisplayLogic.protectUnits((selected ? "✓ " : "") + name + "\n" + meta));
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setContentDescription(name + "، " + meta);
        row.setMinHeight(activity.dp(56));
        row.setOnClickListener(
                new android.view.View.OnClickListener() {
                    @Override
                    public void onClick(android.view.View v) {
                        activity.haptic(v);
                        // الحفظ المتزامن والتأكيد أولاً، ثم إغلاق
                        // الحوار، ثم إعادة تهيئة الشاشات: لا يعتمد
                        // الاختيار على ما بعد إغلاق نافذة الحوار.
                        saveChoice(activity, mode);
                        dialog.dismiss();
                        activity.applyLanguageChange();
                    }
                });
        return row;
    }
}
