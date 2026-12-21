package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * تخزين محلي لحالة وكيل الذكاء (6.0): صلاحيات كل مزوّد، سجل النشاط، الروتينات المجدولة، قوالب
 * المستخدم وفلاتره المحفوظة. كلها محلية فقط: لا تُزامَن ولا تدخل النسخ الاحتياطي، ولا تحوي مفاتيح.
 */
public final class AgentStore {

    private AgentStore() {}

    private static SharedPreferences prefs(Context context) {
        return AppPrefs.get(context);
    }

    // ---------- صلاحيات الوكيل لكل مزوّد ----------

    public static AgentActions.PermissionLevel permission(Context context, String provider) {
        String saved = prefs(context).getString("agent_perm_" + provider, null);
        return AgentActions.permissionFromSetting(saved);
    }

    public static void setPermission(
            Context context, String provider, AgentActions.PermissionLevel level) {
        prefs(context)
                .edit()
                .putString("agent_perm_" + provider, AgentActions.permissionToSetting(level))
                .apply();
    }

    // ---------- سجل نشاط الوكيل ----------

    public static List<AgentActivityLog.Entry> activityLog(Context context) {
        String json = prefs(context).getString("agent_activity_log", "");
        if (json == null || json.isEmpty()) {
            return new ArrayList<AgentActivityLog.Entry>();
        }
        return AgentActivityLog.parseJson(json);
    }

    public static void appendActivity(Context context, List<AgentActivityLog.Entry> additions) {
        List<AgentActivityLog.Entry> log = activityLog(context);
        AgentActivityLog.appendCapped(log, additions, AgentActivityLog.DEFAULT_CAP);
        prefs(context).edit().putString("agent_activity_log", AgentActivityLog.toJson(log)).apply();
    }

    public static void markBatchUndone(Context context, String batchId, long now) {
        List<AgentActivityLog.Entry> log = activityLog(context);
        AgentActivityLog.markBatchUndone(log, batchId, now);
        prefs(context).edit().putString("agent_activity_log", AgentActivityLog.toJson(log)).apply();
    }

    public static void clearActivityLog(Context context) {
        prefs(context).edit().remove("agent_activity_log").apply();
    }

    // ---------- روتينات الذكاء المجدولة ----------

    public static List<AgentRoutines.Routine> routines(Context context) {
        String json = prefs(context).getString("agent_routines", "");
        if (json == null || json.isEmpty()) {
            return new ArrayList<AgentRoutines.Routine>();
        }
        return AgentRoutines.parseJson(json);
    }

    public static void saveRoutines(Context context, List<AgentRoutines.Routine> routines) {
        prefs(context).edit().putString("agent_routines", AgentRoutines.toJson(routines)).apply();
    }

    /** إجراءات روتين بانتظار موافقة المستخدم (وضع المعاينة). */
    public static void setPendingRoutineActions(Context context, String json, String provider) {
        prefs(context)
                .edit()
                .putString("agent_pending_actions", json == null ? "" : json)
                .putString("agent_pending_provider", provider == null ? "" : provider)
                .apply();
    }

    public static String pendingRoutineActions(Context context) {
        return prefs(context).getString("agent_pending_actions", "");
    }

    public static String pendingRoutineProvider(Context context) {
        return prefs(context).getString("agent_pending_provider", "");
    }

    public static void clearPendingRoutineActions(Context context) {
        prefs(context)
                .edit()
                .remove("agent_pending_actions")
                .remove("agent_pending_provider")
                .apply();
    }

    // ---------- قوالب وفلاتر المستخدم ----------

    public static List<TemplatesLogic.Template> userTemplates(Context context) {
        String json = prefs(context).getString("user_templates", "");
        if (json == null || json.isEmpty()) {
            return new ArrayList<TemplatesLogic.Template>();
        }
        return TemplatesLogic.fromJson(json).templates;
    }

    public static void saveUserTemplates(Context context, List<TemplatesLogic.Template> list) {
        prefs(context).edit().putString("user_templates", TemplatesLogic.toJson(list)).apply();
    }

    public static List<SmartFilters.SmartFilter> userFilters(Context context) {
        String json = prefs(context).getString("user_smart_filters", "");
        if (json == null || json.isEmpty()) {
            return new ArrayList<SmartFilters.SmartFilter>();
        }
        return SmartFilters.fromJson(json).filters;
    }

    public static void saveUserFilters(Context context, List<SmartFilters.SmartFilter> list) {
        prefs(context).edit().putString("user_smart_filters", SmartFilters.toJson(list)).apply();
    }

    // ---------- أنماط أيقونات التصنيف/المشروع (0.6.28) ----------
    // خريطة (نوع+اسم) -> أيقونة/لون؛ محلية أساساً وتُزامَن
    // اختيارياً كحقل أعلى مستوى، ولا تدخل مهاماً ولا مفاتيح.

    public static Map<String, CategoryIconLogic.Style> iconStyles(Context context) {
        String json = prefs(context).getString("category_icon_styles", "");
        if (json == null || json.isEmpty()) {
            return new java.util.LinkedHashMap<>();
        }
        return CategoryIconLogic.stylesFromJson(json).styles;
    }

    public static void saveIconStyles(
            Context context, Map<String, CategoryIconLogic.Style> styles) {
        prefs(context)
                .edit()
                .putString("category_icon_styles", CategoryIconLogic.stylesToJson(styles))
                .apply();
    }
}
