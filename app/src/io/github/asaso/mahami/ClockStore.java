package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * حفظ ألوان وقوالب ساعة التركيز محلياً (6.9-beta): بروفيل لون مستقل لكل شكل في AppPrefs بمفتاح
 * clock_color_<المعرّف الرسمي>، وقائمة القوالب كنص JSON واحد بمفتاح
 * ClockTemplateLogic.KEY_TEMPLATES. محلي فقط: لا مزامنة ولا نسخة احتياطية، كملفات الهندسة تماماً.
 *
 * <p>ترحيل ما قبل الدمج: بروفيل محفوظ بمفتاح بديل قديم (clock_color_big_digits/arc/simple) يُقرأ
 * مرة ويُكتب بالمفتاح الرسمي ويُحذف القديم، فلا يضيع ضبط ولا يبقى مفتاحان لشكل واحد. قوالب محفوظة
 * بمعرّف بديل تُطبَّع عند الاستيراد نفسه (Template يوحّد المعرّف).
 */
public final class ClockStore {
    private ClockStore() {}

    /** بروفيل لون شكل: المحفوظ إن صلح، وإلا افتراضياته. */
    public static ClockColorLogic.Profile loadColors(Context context, int style) {
        SharedPreferences prefs = AppPrefs.get(context);
        String key = ClockIntegrationLogic.colorStorageKey(style);
        String saved = prefs.getString(key, null);
        if (saved != null) {
            return ClockColorLogic.deserializeOrDefault(
                    saved, ClockIntegrationLogic.canonicalId(style));
        }
        String legacyKey = ClockIntegrationLogic.legacyColorStorageKey(style);
        if (legacyKey != null) {
            String legacy = prefs.getString(legacyKey, null);
            if (legacy != null) {
                ClockColorLogic.Profile migrated =
                        ClockColorLogic.deserializeOrDefault(
                                legacy, ClockIntegrationLogic.canonicalId(style));
                // ترحيل صريح مرة واحدة: رسمي يُكتب وبديل يُحذف
                prefs.edit()
                        .putString(key, ClockColorLogic.serialize(migrated))
                        .remove(legacyKey)
                        .apply();
                return migrated;
            }
        }
        return ClockColorLogic.defaultProfile(ClockIntegrationLogic.canonicalId(style));
    }

    /** حفظ بروفيل لون شكل فوراً؛ يعيد النسخة المنقّاة. */
    public static ClockColorLogic.Profile saveColors(
            Context context, int style, ClockColorLogic.Profile raw) {
        ClockColorLogic.Profile clean =
                raw == null
                        ? ClockColorLogic.defaultProfile(ClockIntegrationLogic.canonicalId(style))
                        : raw.sanitized();
        SharedPreferences.Editor editor = AppPrefs.get(context).edit();
        editor.putString(
                ClockIntegrationLogic.colorStorageKey(style), ClockColorLogic.serialize(clean));
        String legacyKey = ClockIntegrationLogic.legacyColorStorageKey(style);
        if (legacyKey != null) editor.remove(legacyKey);
        editor.apply();
        return clean;
    }

    /** إعادة ألوان شكل لافتراضياته وحفظها صراحة. */
    public static ClockColorLogic.Profile resetColors(Context context, int style) {
        return saveColors(
                context,
                style,
                ClockColorLogic.defaultProfile(ClockIntegrationLogic.canonicalId(style)));
    }

    /** هل لهذا الشكل بروفيل لون محفوظ صراحة؟ */
    public static boolean hasSavedColors(Context context, int style) {
        SharedPreferences prefs = AppPrefs.get(context);
        if (prefs.contains(ClockIntegrationLogic.colorStorageKey(style))) {
            return true;
        }
        String legacyKey = ClockIntegrationLogic.legacyColorStorageKey(style);
        return legacyKey != null && prefs.contains(legacyKey);
    }

    /**
     * قوالب محفوظة محلياً. نص فاسد/مجهول يعيد قائمة فارغة دون حذف المحفوظ (لا نمحو بيانات بقراءة
     * فاشلة)؛ الحفظ التالي الناجح وحده يستبدله.
     */
    public static List<ClockTemplateLogic.Template> loadTemplates(Context context) {
        String saved = AppPrefs.get(context).getString(ClockTemplateLogic.KEY_TEMPLATES, null);
        if (saved == null || saved.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return ClockTemplateLogic.importJson(saved);
        } catch (ClockTemplateLogic.TemplateException corrupt) {
            return new ArrayList<>();
        }
    }

    /** حفظ قائمة قوالب محلياً بصيغة التصدير نفسها. */
    public static void saveTemplates(Context context, List<ClockTemplateLogic.Template> templates) {
        AppPrefs.get(context)
                .edit()
                .putString(
                        ClockTemplateLogic.KEY_TEMPLATES, ClockTemplateLogic.exportJson(templates))
                .apply();
    }

    // ---------- قوالب مولّدة معزولة (0.6.37) ----------
    // قائمة مستقلة تماماً عن قوالب المستخدم والمدمجة؛ التطبيق
    // طبقة عرض في الذاكرة فقط ولا يكتب فوق ضبط أي نمط مدمج.

    public static final String KEY_GENERATED_TEMPLATES = "clock_generated_templates_json";
    public static final String KEY_GENERATED_APPLIED = "clock_generated_applied_name";

    public static List<ClockTemplateLogic.Template> loadGeneratedTemplates(Context context) {
        String saved = AppPrefs.get(context).getString(KEY_GENERATED_TEMPLATES, null);
        if (saved == null || saved.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return ClockTemplateLogic.importJson(saved);
        } catch (ClockTemplateLogic.TemplateException corrupt) {
            return new ArrayList<>();
        }
    }

    /** حد قوالب الذكاء: ستة فقط، والجديد يمسح الأقدم. */
    public static final int MAX_GENERATED_TEMPLATES = 6;

    public static void saveGeneratedTemplates(
            Context context, List<ClockTemplateLogic.Template> templates) {
        if (templates != null && templates.size() > MAX_GENERATED_TEMPLATES) {
            templates =
                    new java.util.ArrayList<>(
                            templates.subList(
                                    templates.size() - MAX_GENERATED_TEMPLATES, templates.size()));
        }
        AppPrefs.get(context)
                .edit()
                .putString(KEY_GENERATED_TEMPLATES, ClockTemplateLogic.exportJson(templates))
                .apply();
    }

    public static String generatedAppliedName(Context context) {
        String name = AppPrefs.get(context).getString(KEY_GENERATED_APPLIED, null);
        return name == null || name.trim().isEmpty() ? null : name;
    }

    public static void setGeneratedAppliedName(Context context, String name) {
        SharedPreferences.Editor editor = AppPrefs.get(context).edit();
        if (name == null || name.trim().isEmpty()) {
            editor.remove(KEY_GENERATED_APPLIED);
        } else {
            editor.putString(KEY_GENERATED_APPLIED, name.trim());
        }
        editor.apply();
    }

    /** القالب المولّد المطبَّق حالياً أو null. */
    public static ClockTemplateLogic.Template appliedGeneratedTemplate(Context context) {
        String name = generatedAppliedName(context);
        if (name == null) return null;
        return ClockTemplateLogic.find(loadGeneratedTemplates(context), name);
    }
}
