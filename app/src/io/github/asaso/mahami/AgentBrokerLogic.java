package io.github.asaso.mahami;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * وسيط أوامر الوكيل (Action Broker) — منطق نقي (0.6.37): أوامر مصرحة بمخطط ثابت لما يستطيع المستخدم
 * فعله داخل التطبيق فقط، بلا كود حر ولا تعديل ملفات أساسية. كل أمر يُتحقق من حقوله بقائمة بيضاء
 * ونطاقات آمنة هنا، وينفّذه كود التطبيق (AgentBrokerExecutor) ضمن معاملة محلية مع لقطة تراجع.
 * المدمّر يحتاج تأكيداً صريحاً دائماً.
 */
public final class AgentBrokerLogic {

    private AgentBrokerLogic() {}

    /** إعدادات مسموحة للوكيل: مفتاح ← نوع القيمة. */
    public static final Map<String, String> SETTING_TYPES = new LinkedHashMap<>();

    static {
        SETTING_TYPES.put("language", "string");
        SETTING_TYPES.put("morning_enabled", "boolean");
        SETTING_TYPES.put("evening_enabled", "boolean");
        SETTING_TYPES.put("haptics", "boolean");
        SETTING_TYPES.put("ai_attach_tasks", "boolean");
        SETTING_TYPES.put("quiet_hours", "boolean");
        SETTING_TYPES.put("font_scale", "number");
        SETTING_TYPES.put("background_kind", "number");
        SETTING_TYPES.put("background_scrim", "number");
        SETTING_TYPES.put("speech_language", "string");
        SETTING_TYPES.put("text_color", "string");
        SETTING_TYPES.put("text_color_title", "string");
        SETTING_TYPES.put("text_color_body", "string");
        SETTING_TYPES.put("text_color_meta", "string");
        SETTING_TYPES.put("font_family_title", "string");
        SETTING_TYPES.put("font_family_body", "string");
        SETTING_TYPES.put("font_family_meta", "string");
        SETTING_TYPES.put("font_family_language", "string");
        SETTING_TYPES.put("theme", "any");
        SETTING_TYPES.put("text_outline_color", "string");
        SETTING_TYPES.put("digits_outline_color", "string");
        SETTING_TYPES.put("shape_outline_color", "string");
        SETTING_TYPES.put("dot_outer_color", "string");
        SETTING_TYPES.put("dot_inner_color", "string");
    }

    public static boolean isBrokerType(AgentActions.ActionType type) {
        return type != null && type.ordinal() >= AgentActions.ActionType.TRASH_EMPTY.ordinal();
    }

    /** مدمّر: تأكيد صريح دائماً حتى في وضع التنفيذ المباشر. */
    public static boolean isDestructive(AgentActions.Action action) {
        if (action == null || action.type == null) return true;
        switch (action.type) {
            case TRASH_EMPTY:
            case DELETE_TASKS:
            case BACKUP_RESTORE:
            case LANGUAGE_DELETE:
            case MEDIA_CLEAR:
            case CLOCK_DELETE:
                return true;
            case POMODORO:
                {
                    String op = str(action, "op");
                    // بدء/استئناف قد يقفل الوضع الصارم: تأكيد دائماً
                    return "start".equals(op)
                            || "resume".equals(op)
                            || "stop".equals(op)
                            || "end".equals(op);
                }
            default:
                return false;
        }
    }

    /** حقول مسموحة لكل أمر وسيط (قائمة بيضاء صارمة). */
    public static Set<String> allowedFields(AgentActions.ActionType type) {
        Set<String> allowed = new HashSet<>();
        allowed.add("type");
        switch (type) {
            case TRASH_EMPTY:
            case CLOCK_REVERT:
                break;
            case DELETE_TASKS:
                allowed.add("taskIds");
                break;
            case POMODORO:
                allowed.addAll(Arrays.asList("op", "taskId", "minutes"));
                break;
            case SETTING:
                allowed.addAll(Arrays.asList("key", "value"));
                break;
            case LANGUAGE_CREATE:
                allowed.addAll(
                        Arrays.asList("name", "code", "direction", "fallback", "strings", "apply"));
                break;
            case LANGUAGE_APPLY:
                allowed.addAll(Arrays.asList("name", "code"));
                break;
            case LANGUAGE_DELETE:
                allowed.addAll(Arrays.asList("name", "code"));
                break;
            case MEDIA_GENERATE:
                allowed.addAll(
                        Arrays.asList(
                                "slot",
                                "name",
                                "color1",
                                "color2",
                                "angle",
                                "pattern",
                                "prompt",
                                "scene",
                                "frequency",
                                "durationMs",
                                "wave"));
                break;
            case MEDIA_CLEAR:
                allowed.addAll(Arrays.asList("slot", "mode"));
                break;
            case CLOCK_CREATE:
                allowed.addAll(
                        Arrays.asList(
                                "name",
                                "styleId",
                                "scene",
                                "design",
                                "animation",
                                "geometry",
                                "colors",
                                "apply"));
                break;
            case CLOCK_APPLY:
                allowed.addAll(
                        Arrays.asList("name", "styleId", "scene", "design", "geometry", "colors"));
                break;
            case CLOCK_DELETE:
                allowed.add("name");
                break;
            case BACKUP_RESTORE:
                allowed.addAll(Arrays.asList("backupJson", "replace"));
                break;
            default:
                break;
        }
        return allowed;
    }

    public static String str(AgentActions.Action a, String key) {
        Object v = a == null ? null : a.toolParams.get(key);
        return v instanceof String ? ((String) v).trim() : null;
    }

    public static boolean bool(AgentActions.Action a, String key, boolean fallback) {
        Object v = a == null ? null : a.toolParams.get(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    public static double num(AgentActions.Action a, String key, double fallback) {
        Object v = a == null ? null : a.toolParams.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }

    /**
     * تحقق نقي من معاملات أمر وسيط؛ يعيد رسالة خطأ عربية أو null. لا يلمس حالة الجهاز (القفل/الوجود
     * في المنفّذ).
     */
    public static String validate(AgentActions.Action a) {
        if (a == null || a.type == null) return "أمر وسيط بلا نوع";
        switch (a.type) {
            case TRASH_EMPTY:
            case CLOCK_REVERT:
                return null;
            case DELETE_TASKS:
                {
                    Object ids = a.toolParams.get("taskIds");
                    if (!(ids instanceof List)
                            || ((List<?>) ids).isEmpty()
                            || ((List<?>) ids).size() > 50) {
                        return "حذف مجموعة يحتاج taskIds من 1 إلى 50";
                    }
                    for (Object id : (List<?>) ids) {
                        if (!(id instanceof String)
                                || ((String) id).trim().isEmpty()
                                || ((String) id).length() > 128) {
                            return "معرّف مهمة غير صالح في حذف المجموعة";
                        }
                    }
                    return null;
                }
            case POMODORO:
                {
                    String op = str(a, "op");
                    if (!Arrays.asList(
                                    "start",
                                    "resume",
                                    "pause",
                                    "stop",
                                    "end",
                                    "skip_break",
                                    "reset_phase")
                            .contains(op)) {
                        return "عملية بومودورو غير معروفة: " + op;
                    }
                    double minutes = num(a, "minutes", 0);
                    if (minutes < 0 || minutes > 480) {
                        return "دقائق البومودورو خارج 0..480";
                    }
                    return null;
                }
            case SETTING:
                {
                    String key = str(a, "key");
                    String kind = SETTING_TYPES.get(key);
                    if (kind == null) {
                        return "إعداد غير مسموح للوكيل: " + key;
                    }
                    Object value = a.toolParams.get("value");
                    if ("boolean".equals(kind) && !(value instanceof Boolean)) {
                        return "قيمة الإعداد " + key + " يجب أن تكون منطقية";
                    }
                    if ("number".equals(kind) && !(value instanceof Number)) {
                        return "قيمة الإعداد " + key + " يجب أن تكون رقمية";
                    }
                    if ("any".equals(kind)
                            && !(value instanceof Number)
                            && !(value instanceof String)) {
                        return "قيمة الثيم رقم أو اسم";
                    }
                    if ("string".equals(kind)
                            && (!(value instanceof String) || ((String) value).length() > 60)) {
                        return "قيمة الإعداد " + key + " نص قصير فقط";
                    }
                    if (key.startsWith("text_color")
                            && parseColor(String.valueOf(value)) == null
                            && !"default".equals(String.valueOf(value))) {
                        return "لون الخط بصيغة #RRGGBB أو default";
                    }
                    if (key.startsWith("font_family_")
                            && !"kufi".equals(String.valueOf(value))
                            && !"sans".equals(String.valueOf(value))
                            && !"serif".equals(String.valueOf(value))
                            && !"mono".equals(String.valueOf(value))) {
                        return "عائلة خط غير معروفة";
                    }
                    if ("text_color".equals(key)
                            && parseColor(String.valueOf(value)) == null
                            && !"default".equals(String.valueOf(value))) {
                        return "لون الخط بصيغة #RRGGBB أو default";
                    }
                    if ("font_scale".equals(key)) {
                        double v = num(a, "value", 1);
                        if (v < 0.8 || v > 1.6) {
                            return "حجم الخط خارج 0.8..1.6";
                        }
                    }
                    if ("background_kind".equals(key)) {
                        double v = num(a, "value", 0);
                        if (v < 0 || v > 8 || v != Math.floor(v)) {
                            return "نوع الخلفية خارج 0..8";
                        }
                    }
                    if ("background_scrim".equals(key)) {
                        double v = num(a, "value", 0);
                        if (v < 0 || v > 90) return "التعتيم خارج 0..90";
                    }
                    return null;
                }
            case LANGUAGE_CREATE:
                {
                    String name = str(a, "name");
                    if (name == null || name.isEmpty() || name.length() > 60) {
                        return "اسم حزمة اللغة مفقود أو طويل";
                    }
                    String direction = str(a, "direction");
                    if (direction != null && !"rtl".equals(direction) && !"ltr".equals(direction)) {
                        return "اتجاه اللغة rtl أو ltr فقط";
                    }
                    Object strings = a.toolParams.get("strings");
                    // strings اختيارية (0.6.39): التطبيق نفسه يطلب
                    // ترجمة بقية المفاتيح من النموذج على دفعات.
                    if (strings != null && !(strings instanceof Map)) {
                        return "strings يجب أن تكون كائناً";
                    }
                    if (strings instanceof Map && ((Map<?, ?>) strings).size() > 2000) {
                        return "strings أكبر من الحد";
                    }
                    java.util.Set<?> entries =
                            strings instanceof Map
                                    ? ((Map<?, ?>) strings).entrySet()
                                    : java.util.Collections.emptySet();
                    for (Object entryObj : entries) {
                        Map.Entry<?, ?> e = (Map.Entry<?, ?>) entryObj;
                        if (!(e.getKey() instanceof String)
                                || !(e.getValue() instanceof String)
                                || ((String) e.getValue()).length() > 8000) {
                            return "قيمة ترجمة غير صالحة في الحزمة";
                        }
                    }
                    return null;
                }
            case LANGUAGE_APPLY:
            case LANGUAGE_DELETE:
                {
                    if (str(a, "name") == null && str(a, "code") == null) {
                        return "حدّد اسم اللغة أو رمزها";
                    }
                    return null;
                }
            case MEDIA_GENERATE:
                {
                    String slot = str(a, "slot");
                    if (!Arrays.asList("background", "tick_sound", "notification_sound")
                            .contains(slot)) {
                        return "خانة وسائط غير معروفة: " + slot;
                    }
                    if ("background".equals(slot)) {
                        String prompt = str(a, "prompt");
                        if (prompt != null && prompt.length() > 1000) {
                            return "وصف الصورة طويل جداً";
                        }
                        if (prompt == null
                                && (parseColor(str(a, "color1")) == null
                                        || parseColor(str(a, "color2")) == null)) {
                            return "الخلفية تحتاج prompt لوصف الصورة أو color1 وcolor2";
                        }
                        String pattern = str(a, "pattern");
                        if (pattern != null
                                && !Arrays.asList(
                                                "gradient",
                                                "circles",
                                                "waves",
                                                "stars",
                                                "forest",
                                                "sunset",
                                                "mountains",
                                                "ocean",
                                                "desert",
                                                "night")
                                        .contains(pattern)) {
                            return "نمط خلفية غير معروف: " + pattern;
                        }
                        String scene = str(a, "scene");
                        if (scene != null
                                && !Arrays.asList(
                                                "forest",
                                                "sunset",
                                                "mountains",
                                                "ocean",
                                                "desert",
                                                "night",
                                                "trees",
                                                "sun",
                                                "moon",
                                                "stars",
                                                "waves")
                                        .contains(scene)) {
                            return "مشهد خلفية غير معروف: " + scene;
                        }
                    } else {
                        double freq = num(a, "frequency", 880);
                        double dur = num(a, "durationMs", 300);
                        if (freq < 50 || freq > 8000) {
                            return "تردد الصوت خارج 50..8000";
                        }
                        double max = "tick_sound".equals(slot) ? 2000 : 5000;
                        if (dur < 50 || dur > max) {
                            return "مدة الصوت خارج حد الخانة";
                        }
                        String wave = str(a, "wave");
                        if (wave != null
                                && !Arrays.asList("sine", "chime", "noise").contains(wave)) {
                            return "موجة صوت غير معروفة: " + wave;
                        }
                    }
                    return null;
                }
            case MEDIA_CLEAR:
                {
                    String slot = str(a, "slot");
                    if (!Arrays.asList("background", "tick_sound", "notification_sound")
                            .contains(slot)) {
                        return "خانة وسائط غير معروفة: " + slot;
                    }
                    String mode = str(a, "mode");
                    if (mode != null && !"delete".equals(mode) && !"default".equals(mode)) {
                        return "وضع الإرجاع delete أو default";
                    }
                    return null;
                }
            case CLOCK_CREATE:
                {
                    String name = str(a, "name");
                    if (name == null || name.isEmpty() || name.length() > 40) {
                        return "اسم قالب الساعة مفقود أو طويل";
                    }
                    // styleId إبداعي مجهول (sun/trees...) لا يُرفض:
                    // يُحوَّل لمشهد مولّد فوق نمط أساسي (0.6.39)
                    // مشهد/تصميم غير معروف لا يُرفض (0.6.50):
                    // يُحوَّل لأقرب شكل معروف من اسمه ووصفه.
                    String scene = str(a, "scene");
                    Object geometry = a.toolParams.get("geometry");
                    if (geometry != null && !(geometry instanceof Map)) {
                        return "هندسة القالب يجب أن تكون كائناً";
                    }
                    Object colors = a.toolParams.get("colors");
                    if (colors != null && !(colors instanceof Map)) {
                        return "ألوان القالب يجب أن تكون كائناً";
                    }
                    return null;
                }
            case CLOCK_APPLY:
            case CLOCK_DELETE:
                {
                    String name = str(a, "name");
                    if (name == null || name.isEmpty()) {
                        return "اسم قالب الساعة المولّد مفقود";
                    }
                    return null;
                }
            case BACKUP_RESTORE:
                {
                    String json = str(a, "backupJson");
                    if (json == null || json.isEmpty() || json.length() > 39000) {
                        return "استعادة النسخة تحتاج backupJson ضمن حد الرد";
                    }
                    return null;
                }
            default:
                return "نوع وسيط غير معروف";
        }
    }

    /** لون #RRGGBB أو #AARRGGBB إلى ARGB، أو null. */
    public static Integer parseColor(String text) {
        if (text == null) return null;
        String v = text.trim();
        if (!v.startsWith("#")) return null;
        try {
            long parsed = Long.parseLong(v.substring(1), 16);
            if (v.length() == 7) return (int) (0xFF000000L | parsed);
            if (v.length() == 9) return (int) parsed;
            return null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * بناء قالب ساعة مولّد من معاملات الأمر: نمط مدمج أساس للرسم فقط، وهندسة/ألوان مقيدة بتحقق
     * ClockTemplateLogic. يعيد null عند فشل التحقق (الرسالة في validate/المنفّذ).
     */
    /** رمز مشهد ساعة مولّد؛ -1 مجهول. */
    /** تصميم مؤقت كامل من الصفر (0.6.45). */
    public static int designCode(String raw) {
        if (raw == null) return -1;
        switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "orbit":
            case "planet":
            case "planets":
                return 1;
            case "aurora":
                return 2;
            case "galaxy":
            case "spiral":
                return 3;
            case "geometric":
            case "geometry":
            case "hexagon":
                return 4;
            case "liquid":
            case "blob":
                return 5;
            case "neon":
                return 6;
            case "minimal":
            case "rings":
                return 7;
            case "horizon":
            case "sunset_disc":
                return 8;
            case "stone":
            case "ancient":
            case "rock":
                return 9;
            case "astrolabe":
                return 10;
            case "house":
            case "home":
                return 11;
            case "heart":
                return 12;
            case "star":
                return 13;
            case "tree":
                return 14;
            case "cat":
                return 15;
            case "sun":
                return 16;
            case "moon":
                return 17;
            case "flower":
                return 18;
            case "rocket":
                return 19;
            case "bird":
                return 20;
            case "wave":
            case "ocean":
                return 21;
            default:
                return -1;
        }
    }

    public static int designFromText(String raw) {
        if (raw == null) return -1;
        String v = raw.toLowerCase(java.util.Locale.ROOT);
        if (v.contains("orbit") || v.contains("مدار") || v.contains("كوكب") || v.contains("كواكب"))
            return 1;
        if (v.contains("aurora") || v.contains("شفق")) return 2;
        if (v.contains("galaxy") || v.contains("مجرة") || v.contains("حلزون")) return 3;
        if (v.contains("geometric") || v.contains("هندس") || v.contains("سداسي")) return 4;
        if (v.contains("liquid") || v.contains("سائل") || v.contains("قطرة")) return 5;
        if (v.contains("neon") || v.contains("نيون")) return 6;
        if (v.contains("minimal") || v.contains("حلقات")) return 7;
        if (v.contains("horizon") || v.contains("أفق")) return 8;
        if (v.contains("stone") || v.contains("حجر") || v.contains("أثري") || v.contains("قديمة"))
            return 9;
        if (v.contains("astrolabe") || v.contains("اسطرلاب") || v.contains("أسطرلاب")) return 10;
        if (v.contains("house") || v.contains("منزل") || v.contains("بيت")) return 11;
        if (v.contains("heart") || v.contains("قلب")) return 12;
        if (v.contains("star") || v.contains("نجمة") || v.contains("نجم")) return 13;
        if (v.contains("tree") || v.contains("شجرة")) return 14;
        if (v.contains("cat") || v.contains("قطة") || v.contains("قط")) return 15;
        if (v.contains("sun") || v.contains("شمس")) return 16;
        if (v.contains("moon") || v.contains("قمر")) return 17;
        if (v.contains("flower") || v.contains("زهرة") || v.contains("وردة")) return 18;
        if (v.contains("rocket") || v.contains("صاروخ")) return 19;
        if (v.contains("bird") || v.contains("طير") || v.contains("عصفور")) return 20;
        if (v.contains("wave") || v.contains("موجة") || v.contains("بحر")) return 21;
        return -1;
    }

    public static int sceneCode(String scene) {
        if (scene == null) return -1;
        switch (scene.trim().toLowerCase(java.util.Locale.US)) {
            case "sun":
            case "sunny":
            case "solar":
                return 1;
            case "trees":
            case "forest":
            case "nature":
                return 2;
            case "moon":
            case "night":
                return 3;
            case "stars":
            case "star":
                return 4;
            case "waves":
            case "ocean":
            case "sea":
                return 5;
            case "mountains":
            case "mountain":
                return 6;
            case "sunset":
                return 7;
            case "bird":
                return 8;
            case "flower":
            case "flowers":
                return 9;
            case "rocket":
                return 10;
            default:
                return -1;
        }
    }

    /** استنتاج مشهد من اسم/نمط إبداعي. */
    public static int sceneFromText(String text) {
        if (text == null) return -1;
        String v = text.toLowerCase(java.util.Locale.US);
        if (v.contains("sun") || v.contains("شمس")) return 1;
        if (v.contains("tree")
                || v.contains("forest")
                || v.contains("شجر")
                || v.contains("أشجار")
                || v.contains("اشجار")
                || v.contains("غابة")) return 2;
        if (v.contains("moon") || v.contains("قمر")) return 3;
        if (v.contains("night") || v.contains("sky") || v.contains("ليل") || v.contains("سماء"))
            return 4;
        if (v.contains("star") || v.contains("نجوم")) return 4;
        if (v.contains("wave") || v.contains("ocean") || v.contains("موج") || v.contains("بحر"))
            return 5;
        if (v.contains("mountain") || v.contains("جبال")) return 6;
        if (v.contains("sunset") || v.contains("غروب")) return 7;
        if (v.contains("bird") || v.contains("طير") || v.contains("طائر") || v.contains("عصفور")) {
            return 8;
        }
        if (v.contains("flower") || v.contains("زهر") || v.contains("ورد")) return 9;
        if (v.contains("rocket") || v.contains("صاروخ")) {
            return 10;
        }
        return -1;
    }

    /** حركة التصميم: 1 دوران 2 نبض 3 قفز 4 طفو 5 تأرجح. */
    public static int animationCode(String text) {
        if (text == null) return 0;
        String v = text.toLowerCase(java.util.Locale.US);
        if (v.contains("spin") || v.contains("rotate") || v.contains("دوران") || v.contains("يدور"))
            return 1;
        if (v.contains("pulse") || v.contains("نبض") || v.contains("ينبض")) return 2;
        if (v.contains("bounce") || v.contains("jump") || v.contains("قفز") || v.contains("يقفز"))
            return 3;
        if (v.contains("float") || v.contains("طفو") || v.contains("يطفو")) return 4;
        if (v.contains("swing")
                || v.contains("sway")
                || v.contains("تأرجح")
                || v.contains("يتمايل")) return 5;
        return 0;
    }

    public static ClockTemplateLogic.Template buildClockTemplate(AgentActions.Action a) {
        Map<String, Object> geometry = new LinkedHashMap<>();
        Object rawGeometry = a.toolParams.get("geometry");
        if (rawGeometry instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) rawGeometry).entrySet()) {
                if (e.getKey() instanceof String
                        && (e.getValue() instanceof Number || e.getValue() instanceof Boolean)) {
                    geometry.put((String) e.getKey(), e.getValue());
                }
            }
        }
        String styleId = str(a, "styleId");
        if (styleId == null || ClockColorLogic.canonicalStyleId(styleId) == null) {
            int scene = sceneCode(str(a, "scene"));
            if (scene < 0) {
                scene = sceneFromText(styleId);
            }
            if (scene < 0) {
                scene = sceneFromText(str(a, "name"));
            }
            if (scene > 0) {
                geometry.put("scene_code", (double) scene);
            }
            styleId = "ring";
        }
        int design = designCode(str(a, "design"));
        if (design < 0) design = designFromText(str(a, "styleId"));
        if (design < 0) design = designFromText(str(a, "name"));
        if (design > 0) {
            geometry.put("design_code", (double) design);
        }
        if (!geometry.containsKey("scene_code")) {
            int scene = sceneCode(str(a, "scene"));
            if (scene < 0) scene = sceneFromText(str(a, "scene"));
            if (scene > 0) {
                geometry.put("scene_code", (double) scene);
            }
        }
        int anim = animationCode(str(a, "animation"));
        if (anim == 0) anim = animationCode(str(a, "name"));
        if (anim > 0) geometry.put("anim_code", (double) anim);
        if (!geometry.containsKey("design_code")) {
            int fromScene = designFromText(str(a, "scene"));
            if (fromScene > 0) {
                geometry.put("design_code", (double) fromScene);
            }
        }
        ClockColorLogic.Profile colors = ClockColorLogic.defaultProfile(styleId);
        Object rawColors = a.toolParams.get("colors");
        if (rawColors instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) rawColors;
            colors.focusColor = colorOr(map, "focus", colors.focusColor);
            colors.shortBreakColor = colorOr(map, "shortBreak", colors.shortBreakColor);
            colors.longBreakColor = colorOr(map, "longBreak", colors.longBreakColor);
            colors.trackColor = colorOr(map, "track", colors.trackColor);
            colors.borderColor = colorOr(map, "border", colors.borderColor);
            colors.digitsColor = colorOr(map, "digits", colors.digitsColor);
            colors.textColor = colorOr(map, "text", colors.textColor);
            colors.indicatorColor = colorOr(map, "indicator", colors.indicatorColor);
            colors.gradientStartColor = colorOr(map, "gradientStart", colors.gradientStartColor);
            colors.gradientEndColor = colorOr(map, "gradientEnd", colors.gradientEndColor);
            if (map.get("gradient") instanceof Boolean) {
                colors.gradientEnabled = (Boolean) map.get("gradient");
            }
            if (map.get("glow") instanceof Boolean) {
                colors.glowEnabled = (Boolean) map.get("glow");
            }
        }
        ClockTemplateLogic.Template template =
                new ClockTemplateLogic.Template(str(a, "name"), styleId, geometry, colors);
        return ClockTemplateLogic.validate(template) == null ? template : null;
    }

    private static int colorOr(Map<?, ?> map, String key, int fallback) {
        Object v = map.get(key);
        Integer parsed = v instanceof String ? parseColor((String) v) : null;
        return parsed == null ? fallback : parsed;
    }

    /**
     * توليد WAV PCM16 أحادي مقيد داخل التطبيق (لا بايتات من النموذج): موجة جيبية/رنين/ضوضاء ناعمة
     * بمغلّف تلاشٍ.
     */
    public static byte[] generateWav(double frequency, int durationMs, String wave) {
        int sampleRate = 22050;
        int samples = Math.max(1, sampleRate * durationMs / 1000);
        byte[] out = new byte[44 + samples * 2];
        writeAscii(out, 0, "RIFF");
        writeIntLE(out, 4, 36 + samples * 2);
        writeAscii(out, 8, "WAVE");
        writeAscii(out, 12, "fmt ");
        writeIntLE(out, 16, 16);
        writeShortLE(out, 20, 1);
        writeShortLE(out, 22, 1);
        writeIntLE(out, 24, sampleRate);
        writeIntLE(out, 28, sampleRate * 2);
        writeShortLE(out, 32, 2);
        writeShortLE(out, 34, 16);
        writeAscii(out, 36, "data");
        writeIntLE(out, 40, samples * 2);
        long seed = 123456789L;
        double lastNoise = 0;
        for (int i = 0; i < samples; i++) {
            double t = i / (double) sampleRate;
            double envelope =
                    Math.min(1.0, i / (sampleRate * 0.01))
                            * Math.pow(1.0 - i / (double) samples, 1.5);
            double value;
            if ("noise".equals(wave)) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                double white = ((seed >>> 33) / (double) (1L << 31)) - 1.0;
                lastNoise = lastNoise * 0.85 + white * 0.15;
                value = lastNoise * 2.2;
            } else if ("chime".equals(wave)) {
                value =
                        Math.sin(2 * Math.PI * frequency * t) * 0.7
                                + Math.sin(2 * Math.PI * frequency * 2.76 * t) * 0.3;
            } else {
                value = Math.sin(2 * Math.PI * frequency * t);
            }
            int sample = (int) Math.round(Math.max(-1, Math.min(1, value * envelope)) * 28000);
            out[44 + i * 2] = (byte) (sample & 0xFF);
            out[44 + i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return out;
    }

    private static void writeAscii(byte[] out, int at, String text) {
        for (int i = 0; i < text.length(); i++) {
            out[at + i] = (byte) text.charAt(i);
        }
    }

    private static void writeIntLE(byte[] out, int at, int value) {
        out[at] = (byte) (value & 0xFF);
        out[at + 1] = (byte) ((value >> 8) & 0xFF);
        out[at + 2] = (byte) ((value >> 16) & 0xFF);
        out[at + 3] = (byte) ((value >> 24) & 0xFF);
    }

    private static void writeShortLE(byte[] out, int at, int value) {
        out[at] = (byte) (value & 0xFF);
        out[at + 1] = (byte) ((value >> 8) & 0xFF);
    }

    /** وصف عربي مختصر للمعاينة والسجل والملخص. */
    public static String describeAr(AgentActions.Action a) {
        if (a == null || a.type == null) return "أمر وسيط";
        switch (a.type) {
            case TRASH_EMPTY:
                return "تفريغ سلة المحذوفات نهائياً ⚠";
            case DELETE_TASKS:
                {
                    Object ids = a.toolParams.get("taskIds");
                    int n = ids instanceof List ? ((List<?>) ids).size() : 0;
                    return "حذف مجموعة مهام (" + n + ") إلى السلة ⚠";
                }
            case POMODORO:
                return "بومودورو: " + str(a, "op");
            case SETTING:
                return "تعديل إعداد " + str(a, "key") + " ← " + a.toolParams.get("value");
            case LANGUAGE_CREATE:
                return "إنشاء حزمة لغة «"
                        + str(a, "name")
                        + "»"
                        + (bool(a, "apply", false) ? " وتطبيقها" : "");
            case LANGUAGE_APPLY:
                return "تبديل اللغة إلى «"
                        + (str(a, "name") != null ? str(a, "name") : str(a, "code"))
                        + "»";
            case LANGUAGE_DELETE:
                return "حذف حزمة لغة «"
                        + (str(a, "name") != null ? str(a, "name") : str(a, "code"))
                        + "» ⚠";
            case MEDIA_GENERATE:
                return "توليد وتعيين " + slotAr(str(a, "slot"));
            case MEDIA_CLEAR:
                return ("delete".equals(str(a, "mode")) ? "حذف " : "إرجاع افتراضي ")
                        + slotAr(str(a, "slot"))
                        + " ⚠";
            case CLOCK_CREATE:
                return "إنشاء قالب ساعة مولّد «"
                        + str(a, "name")
                        + "»"
                        + (bool(a, "apply", false) ? " وتطبيقه" : "");
            case CLOCK_APPLY:
                return "تطبيق قالب ساعة مولّد «" + str(a, "name") + "»";
            case CLOCK_DELETE:
                return "حذف قالب ساعة مولّد «" + str(a, "name") + "» ⚠";
            case CLOCK_REVERT:
                return "الرجوع لقوالب الساعة الأساسية";
            case BACKUP_RESTORE:
                return "استعادة نسخة احتياطية ⚠";
            default:
                return "أمر وسيط";
        }
    }

    private static String slotAr(String slot) {
        if ("background".equals(slot)) return "خلفية مخصصة";
        if ("tick_sound".equals(slot)) return "صوت حركة الثواني";
        if ("notification_sound".equals(slot)) {
            return "صوت إشعار مخصص";
        }
        return String.valueOf(slot);
    }
}
