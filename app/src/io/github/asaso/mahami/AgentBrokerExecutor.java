package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;

/**
 * منفّذ أوامر الوسيط على الجهاز (0.6.37): فحص مسبق كامل قبل أي تغيير (قفل صارم/وجود لغة أو
 * قالب/نسخة صالحة)، لقطة مجالات قبل التنفيذ لتراجع سريع، وتنفيذ عبر واجهات التطبيق نفسها التي
 * يستخدمها المستخدم — لا كود حر، لا كتابة فوق أصول أساسية، والقوالب/اللغات/الوسائط المولّدة في
 * مخازنها المعزولة فقط.
 */
public final class AgentBrokerExecutor {

    private AgentBrokerExecutor() {}

    /** مزوّد/مفتاح توليد الصور يضعهما المساعد قبل التنفيذ. */
    public static volatile String imageProvider;

    public static volatile String imageApiKey;

    public static List<AgentActions.Action> brokerActions(List<AgentActions.Action> actions) {
        List<AgentActions.Action> out = new ArrayList<>();
        if (actions != null) {
            for (AgentActions.Action a : actions) {
                if (a != null
                        && AgentBrokerLogic.isBrokerType(a.type)
                        && a.type != AgentActions.ActionType.DELETE_TASKS) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    /** فحص مسبق: رسالة رفض بسبب واضح أو null إن صلح الكل. */
    public static String preflight(Context context, List<AgentActions.Action> broker) {
        for (AgentActions.Action a : broker) {
            String error = AgentBrokerLogic.validate(a);
            if (error != null) return error;
            switch (a.type) {
                case POMODORO:
                    {
                        String op = AgentBrokerLogic.str(a, "op");
                        boolean locked = FocusStore.editLocked(context);
                        if (locked
                                && ("pause".equals(op)
                                        || "stop".equals(op)
                                        || "end".equals(op)
                                        || "reset_phase".equals(op))) {
                            return "رفض البومودورو: التعديل مقفل بالوضع "
                                    + "الصارم"
                                    + (FocusStore.lockOnAppActive(context)
                                            ? " وقفل «على مهامي»"
                                            : "")
                                    + "، الوقت المتبقي "
                                    + StrictLockLogic.formatRemaining(
                                            FocusStore.editLockRemainingMillis(context));
                        }
                        if ("pause".equals(op) && !FocusStore.isRunning(context)) {
                            return "لا جلسة تركيز جارية للإيقاف المؤقت";
                        }
                        if ("skip_break".equals(op)
                                && FocusStore.currentPhase(context) == PomodoroLogic.PHASE_WORK) {
                            return "تخطي الاستراحة متاح في الاستراحة فقط";
                        }
                        break;
                    }
                case LANGUAGE_APPLY:
                    {
                        String code = AgentBrokerLogic.str(a, "code");
                        if (code != null && findPack(context, a) == null && !isBuiltIn(code)) {
                            return "لغة غير موجودة: " + code;
                        }
                        if (code == null && findPack(context, a) == null) {
                            return "حزمة لغة غير موجودة: " + AgentBrokerLogic.str(a, "name");
                        }
                        break;
                    }
                case LANGUAGE_DELETE:
                    if (findPack(context, a) == null) {
                        return "حزمة لغة غير موجودة للحذف";
                    }
                    break;
                case LANGUAGE_CREATE:
                    {
                        String error2 = languagePackError(a);
                        if (error2 != null) return error2;
                        break;
                    }
                case CLOCK_CREATE:
                    if (AgentBrokerLogic.buildClockTemplate(a) == null) {
                        return "قالب الساعة المولّد خارج الحدود الآمنة";
                    }
                    break;
                case CLOCK_APPLY:
                    // تطبيق اسم غير موجود ينشئه من وصفه
                    // تلقائياً (0.6.47) بدل الرفض.
                    break;
                case CLOCK_DELETE:
                    {
                        String name = AgentBrokerLogic.str(a, "name");
                        if (ClockTemplateLogic.find(
                                        ClockStore.loadGeneratedTemplates(context), name)
                                == null) {
                            return "قالب مولّد غير موجود (لا يلمس الوكيل "
                                    + "المدمجة أو قوالبك): "
                                    + name;
                        }
                        break;
                    }
                case BACKUP_RESTORE:
                    {
                        BackupManager.BackupData data =
                                BackupManager.parseBackup(
                                        AgentBrokerLogic.str(a, "backupJson"),
                                        System.currentTimeMillis());
                        if (data == null || !data.isBackupFile) {
                            return "ملف النسخة الاحتياطية غير صالح";
                        }
                        if (FocusStore.editLocked(context)) {
                            return "رفض الاستعادة: الوضع الصارم مقفل، "
                                    + "الوقت المتبقي "
                                    + StrictLockLogic.formatRemaining(
                                            FocusStore.editLockRemainingMillis(context));
                        }
                        break;
                    }
                case SETTING:
                    {
                        String key = AgentBrokerLogic.str(a, "key");
                        if ("language".equals(key)) {
                            String value = String.valueOf(a.toolParams.get("value"));
                            if (!isBuiltIn(value)
                                    && !LanguagePackLogic.isCustomMode(value)
                                    && findPack(context, value) == null
                                    && !createsLanguage(broker, value)) {
                                return "رمز لغة غير معروف: " + value;
                            }
                        }
                        break;
                    }
                default:
                    break;
            }
        }
        return null;
    }

    /** حزمة مولّدة برمزها أو اسمها. */
    static LanguagePackLogic.Pack findPack(Context context, String value) {
        if (value == null) return null;
        for (LanguagePackLogic.Pack pack : CustomLanguageStore.list(context)) {
            if (value.equalsIgnoreCase(pack.code) || value.equalsIgnoreCase(pack.name)) {
                return pack;
            }
        }
        return null;
    }

    private static boolean createsLanguage(List<AgentActions.Action> actions, String value) {
        if (actions == null || value == null) return false;
        for (AgentActions.Action action : actions) {
            if (action.type == AgentActions.ActionType.LANGUAGE_CREATE
                    && (value.equalsIgnoreCase(AgentBrokerLogic.str(action, "code"))
                            || value.equalsIgnoreCase(AgentBrokerLogic.str(action, "name")))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBuiltIn(String code) {
        return code != null
                && (code.equals("ar")
                        || code.equals("en")
                        || code.equals("fr")
                        || code.equals("es")
                        || code.equals("tr")
                        || code.equals("ur")
                        || I18n.isSystemMode(code));
    }

    private static LanguagePackLogic.Pack findPack(Context context, AgentActions.Action a) {
        String name = AgentBrokerLogic.str(a, "name");
        String code = AgentBrokerLogic.str(a, "code");
        for (LanguagePackLogic.Pack pack : CustomLanguageStore.list(context)) {
            if (name != null && name.equalsIgnoreCase(pack.name)) {
                return pack;
            }
            if (code != null && code.equalsIgnoreCase(pack.code)) {
                return pack;
            }
        }
        return null;
    }

    /** بناء حزمة اللغة عبر مسار الفحص الصارم نفسه (parse). */
    private static LanguagePackLogic.Pack buildPack(AgentActions.Action a) throws Exception {
        Map<?, ?> strings =
                a.toolParams.get("strings") instanceof Map
                        ? (Map<?, ?>) a.toolParams.get("strings")
                        : java.util.Collections.emptyMap();
        StringBuilder json = new StringBuilder();
        json.append("{\"format\":\"mahami-language-pack\"," + "\"version\":1,\"language\":{");
        json.append("\"name\":").append(quote(AgentBrokerLogic.str(a, "name"))).append(',');
        String code = AgentBrokerLogic.str(a, "code");
        json.append("\"code\":").append(quote(code == null ? "custom" : code)).append(',');
        String direction = AgentBrokerLogic.str(a, "direction");
        json.append("\"direction\":")
                .append(quote(direction == null ? "ltr" : direction))
                .append(',');
        String fallback = AgentBrokerLogic.str(a, "fallback");
        json.append("\"fallback\":").append(quote("ar".equals(fallback) ? "ar" : "en"));
        json.append("},\"strings\":{");
        boolean first = true;
        for (Map.Entry<?, ?> e : strings.entrySet()) {
            if (!first) json.append(',');
            first = false;
            json.append(quote(String.valueOf(e.getKey())))
                    .append(':')
                    .append(quote(String.valueOf(e.getValue())));
        }
        json.append("}}");
        String text = json.toString();
        LanguagePackLogic.Parsed parsed;
        if (strings.isEmpty()) {
            // بذرة حزمة بلا نصوص (0.6.41): تُبنى مكتملة
            // بلغة الإكمال ثم يترجمها التطبيق على دفعات؛
            // parse الصارم يرفض الفراغ فلا يمر هنا.
            parsed = new LanguagePackLogic.Parsed();
        } else {
            parsed = LanguagePackLogic.parse(text, text.getBytes(StandardCharsets.UTF_8).length);
        }
        return parsed.build(
                AgentBrokerLogic.str(a, "name"),
                code == null ? "custom" : code,
                "rtl".equals(direction),
                fallback);
    }

    private static String languagePackError(AgentActions.Action a) {
        try {
            buildPack(a);
            return null;
        } catch (Exception e) {
            return "حزمة اللغة مرفوضة: " + e.getMessage();
        }
    }

    private static String quote(String value) {
        if (value == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else sb.append(c);
        }
        return sb.append('"').toString();
    }

    // ---------- لقطة المجالات للتراجع ----------

    private static File undoDir(Context context) {
        return new File(context.getFilesDir(), "agent_undo");
    }

    /** حفظ حالة المجالات قبل التنفيذ؛ تُستدعى قبل أي تغيير. */
    public static void saveDomainSnapshot(
            Context context, String batchId, List<AgentActions.Action> broker) {
        if (batchId == null || broker.isEmpty()) return;
        try {
            File dir = new File(undoDir(context), batchId);
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            Properties p = new Properties();
            p.setProperty("language_mode", AppPrefs.languageMode(context));
            p.setProperty("bg_kind", String.valueOf(UiPrefs.backgroundKindRaw(context)));
            p.setProperty("bg_scrim", String.valueOf(UiPrefs.scrimPct(context)));
            p.setProperty("font_scale", String.valueOf(UiPrefs.fontScale(context)));
            p.setProperty("morning", String.valueOf(UiPrefs.morningEnabled(context)));
            p.setProperty("evening", String.valueOf(UiPrefs.eveningEnabled(context)));
            p.setProperty("haptics", String.valueOf(AppPrefs.haptics(context)));
            p.setProperty("ai_attach", String.valueOf(AppPrefs.aiAttachTasks(context)));
            p.setProperty("quiet", String.valueOf(ReminderTimingStore.quietEnabled(context)));
            p.setProperty("speech", UiPrefs.speechLanguage(context));
            String generated =
                    AppPrefs.get(context).getString(ClockStore.KEY_GENERATED_TEMPLATES, "");
            p.setProperty("generated_templates", generated == null ? "" : generated);
            String applied = ClockStore.generatedAppliedName(context);
            p.setProperty("generated_applied", applied == null ? "" : applied);
            copyIfExists(UiPrefs.customBackgroundFile(context), new File(dir, "background.img"));
            copyIfExists(
                    CustomSoundStore.customFile(context, CustomSoundLogic.SLOT_TICK),
                    new File(dir, "tick.audio"));
            copyIfExists(
                    CustomSoundStore.customFile(context, CustomSoundLogic.SLOT_NOTIFICATION),
                    new File(dir, "notification.audio"));
            p.setProperty(
                    "tick_name", CustomSoundStore.customName(context, CustomSoundLogic.SLOT_TICK));
            p.setProperty(
                    "notif_name",
                    CustomSoundStore.customName(context, CustomSoundLogic.SLOT_NOTIFICATION));
            p.setProperty(
                    "tick_selected", String.valueOf(CustomSoundStore.tickCustomSelected(context)));
            for (AgentActions.Action a : broker) {
                if (a.type == AgentActions.ActionType.LANGUAGE_CREATE
                        || a.type == AgentActions.ActionType.LANGUAGE_DELETE) {
                    LanguagePackLogic.Pack before = findPack(context, a);
                    p.setProperty(
                            "pack_name",
                            AgentBrokerLogic.str(a, "name") == null
                                    ? ""
                                    : AgentBrokerLogic.str(a, "name"));
                    if (before != null) {
                        writeText(
                                new File(dir, "pack.json"),
                                LanguagePackLogic.exportJson(
                                        before.name,
                                        before.code,
                                        before.rtl,
                                        before.fallback,
                                        before.strings));
                    }
                }
                if (a.type == AgentActions.ActionType.BACKUP_RESTORE) {
                    writeText(new File(dir, "backup.json"), BackupManager.exportJson(context));
                }
                if (a.type == AgentActions.ActionType.POMODORO) {
                    p.setProperty("pomodoro_op", AgentBrokerLogic.str(a, "op"));
                }
            }
            OutputStream out = new FileOutputStream(new File(dir, "state.properties"));
            try {
                p.store(out, "mahami agent domain snapshot");
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // فشل اللقطة لا يمنع التنفيذ؛ التراجع للمجالات يتعذر
        }
    }

    /** استعادة مجالات دفعة (تراجع سريع أو تعويض فشل). */
    public static boolean restoreDomainSnapshot(Context context, String batchId) {
        if (batchId == null) return false;
        File dir = new File(undoDir(context), batchId);
        File stateFile = new File(dir, "state.properties");
        if (!stateFile.isFile()) return false;
        try {
            Properties p = new Properties();
            InputStream in = new FileInputStream(stateFile);
            try {
                p.load(in);
            } finally {
                in.close();
            }
            File backup = new File(dir, "backup.json");
            if (backup.isFile()) {
                BackupManager.BackupData data =
                        BackupManager.parseBackup(readText(backup), System.currentTimeMillis());
                if (data != null) {
                    BackupManager.applyImport(context, data, true);
                }
            }
            AppPrefs.setLanguage(context, p.getProperty("language_mode", "ar"));
            UiPrefs.setBackgroundKind(context, Integer.parseInt(p.getProperty("bg_kind", "0")));
            UiPrefs.setScrimPct(context, Integer.parseInt(p.getProperty("bg_scrim", "40")));
            UiPrefs.setFontScale(context, Float.parseFloat(p.getProperty("font_scale", "1")));
            UiPrefs.setMorningEnabled(
                    context, Boolean.parseBoolean(p.getProperty("morning", "false")));
            UiPrefs.setEveningEnabled(
                    context, Boolean.parseBoolean(p.getProperty("evening", "false")));
            AppPrefs.setHaptics(context, Boolean.parseBoolean(p.getProperty("haptics", "true")));
            AppPrefs.setAiAttachTasks(
                    context, Boolean.parseBoolean(p.getProperty("ai_attach", "true")));
            ReminderTimingStore.setQuietEnabled(
                    context, Boolean.parseBoolean(p.getProperty("quiet", "false")));
            UiPrefs.setSpeechLanguage(context, p.getProperty("speech", "auto"));
            String generated = p.getProperty("generated_templates", "");
            AppPrefs.get(context)
                    .edit()
                    .putString(ClockStore.KEY_GENERATED_TEMPLATES, generated)
                    .apply();
            String applied = p.getProperty("generated_applied", "");
            ClockStore.setGeneratedAppliedName(context, applied.isEmpty() ? null : applied);
            restoreFile(new File(dir, "background.img"), UiPrefs.customBackgroundFile(context));
            ProceduralBackground.invalidateCustomCache();
            restoreSound(
                    context,
                    dir,
                    "tick.audio",
                    CustomSoundLogic.SLOT_TICK,
                    p.getProperty("tick_name", ""));
            restoreSound(
                    context,
                    dir,
                    "notification.audio",
                    CustomSoundLogic.SLOT_NOTIFICATION,
                    p.getProperty("notif_name", ""));
            if (!Boolean.parseBoolean(p.getProperty("tick_selected", "false"))) {
                CustomSoundStore.useDefault(context, CustomSoundLogic.SLOT_TICK);
            }
            String packName = p.getProperty("pack_name", "");
            if (!packName.isEmpty()) {
                File packFile = new File(dir, "pack.json");
                LanguagePackLogic.Pack current = null;
                for (LanguagePackLogic.Pack pack : CustomLanguageStore.list(context)) {
                    if (packName.equalsIgnoreCase(pack.name)) {
                        current = pack;
                    }
                }
                if (packFile.isFile()) {
                    String text = readText(packFile);
                    LanguagePackLogic.Parsed parsed =
                            LanguagePackLogic.parse(
                                    text, text.getBytes(StandardCharsets.UTF_8).length);
                    CustomLanguageStore.save(
                            context,
                            parsed.build(
                                    parsed.suggestedName,
                                    parsed.suggestedCode,
                                    parsed.suggestedRtl,
                                    parsed.suggestedFallback));
                } else if (current != null) {
                    CustomLanguageStore.delete(context, current.id);
                }
            }
            String pomodoroOp = p.getProperty("pomodoro_op", "");
            if ("start".equals(pomodoroOp) || "resume".equals(pomodoroOp)) {
                if (!FocusStore.editLocked(context)) {
                    FocusStore.pause(context);
                }
            } else if ("pause".equals(pomodoroOp)) {
                FocusStore.start(context);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void restoreSound(
            Context context, File dir, String fileName, int slot, String name) throws Exception {
        File saved = new File(dir, fileName);
        if (saved.isFile()) {
            byte[] bytes = readBytes(saved);
            CustomSoundStore.importCustomBytes(
                    context, slot, bytes, name.isEmpty() ? "مستعاد" : name);
        } else {
            CustomSoundStore.deleteCustom(context, slot);
        }
    }

    private static void copyIfExists(File from, File to) throws Exception {
        if (from == null || !from.isFile()) return;
        InputStream in = new FileInputStream(from);
        OutputStream out = new FileOutputStream(to);
        try {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            in.close();
            out.close();
        }
    }

    private static void restoreFile(File from, File to) throws Exception {
        if (from.isFile()) {
            File parent = to.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            copyIfExists(from, to);
        } else if (to.exists()) {
            to.delete();
        }
    }

    private static void writeText(File file, String text) throws Exception {
        OutputStream out = new FileOutputStream(file);
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
    }

    private static String readText(File file) throws Exception {
        return new String(readBytes(file), StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(File file) throws Exception {
        InputStream in = new FileInputStream(file);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** نقل لقطة مجالات لمعرّف الدفعة النهائي. */
    public static void moveSnapshot(Context context, String fromId, String toId) {
        if (fromId == null || toId == null || fromId.equals(toId)) return;
        File from = new File(undoDir(context), fromId);
        File to = new File(undoDir(context), toId);
        if (from.isDirectory() && !to.exists()) {
            from.renameTo(to);
        }
    }

    /** حذف لقطات مجالات أقدم من المحتفظ بها. */
    public static void pruneSnapshots(Context context, List<String> keepBatchIds) {
        File[] dirs = undoDir(context).listFiles();
        if (dirs == null) return;
        for (File dir : dirs) {
            if (!keepBatchIds.contains(dir.getName())) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) f.delete();
                }
                dir.delete();
            }
        }
    }

    // ---------- التنفيذ ----------

    /** تنفيذ أوامر الوسيط بعد فحصها؛ خطأ نصي أو null. */
    public static String execute(Context context, List<AgentActions.Action> broker) {
        for (AgentActions.Action a : broker) {
            try {
                String error = executeOne(context, a);
                if (error != null) return error;
            } catch (Exception e) {
                return "تعذّر تنفيذ «" + AgentBrokerLogic.describeAr(a) + "»: " + e.getMessage();
            }
        }
        return null;
    }

    private static String executeOne(Context context, AgentActions.Action a) throws Exception {
        switch (a.type) {
            case TRASH_EMPTY:
                {
                    TaskDb db = new TaskDb(context);
                    try {
                        db.purgeTrash();
                    } finally {
                        db.close();
                    }
                    return null;
                }
            case POMODORO:
                return executePomodoro(context, a);
            case SETTING:
                return executeSetting(context, a);
            case LANGUAGE_CREATE:
                {
                    LanguagePackLogic.Pack pack = buildPack(a);
                    CustomLanguageStore.save(context, pack);
                    if (AgentBrokerLogic.bool(a, "apply", false)) {
                        AppPrefs.setLanguage(context, LanguagePackLogic.modeFor(pack.id, pack.rtl));
                    }
                    return null;
                }
            case LANGUAGE_APPLY:
                {
                    LanguagePackLogic.Pack pack = findPack(context, a);
                    if (pack != null) {
                        AppPrefs.setLanguage(context, LanguagePackLogic.modeFor(pack.id, pack.rtl));
                    } else {
                        AppPrefs.setLanguage(context, AgentBrokerLogic.str(a, "code"));
                    }
                    return null;
                }
            case LANGUAGE_DELETE:
                {
                    LanguagePackLogic.Pack pack = findPack(context, a);
                    if (pack == null) return "حزمة اللغة غير موجودة";
                    boolean active =
                            LanguagePackLogic.modeFor(pack.id, pack.rtl)
                                    .equals(AppPrefs.languageMode(context));
                    CustomLanguageStore.delete(context, pack.id);
                    if (active) AppPrefs.setLanguage(context, "ar");
                    return null;
                }
            case MEDIA_GENERATE:
                return executeMediaGenerate(context, a);
            case MEDIA_CLEAR:
                {
                    String slot = AgentBrokerLogic.str(a, "slot");
                    boolean delete = "delete".equals(AgentBrokerLogic.str(a, "mode"));
                    if ("background".equals(slot)) {
                        if (delete) {
                            UiPrefs.deleteCustomBackground(context);
                        } else {
                            UiPrefs.setBackgroundKind(context, BackgroundLogic.BG_NONE);
                        }
                    } else {
                        int soundSlot =
                                "tick_sound".equals(slot)
                                        ? CustomSoundLogic.SLOT_TICK
                                        : CustomSoundLogic.SLOT_NOTIFICATION;
                        if (delete) {
                            CustomSoundStore.deleteCustom(context, soundSlot);
                        } else {
                            CustomSoundStore.useDefault(context, soundSlot);
                        }
                    }
                    return null;
                }
            case CLOCK_CREATE:
                {
                    ClockTemplateLogic.Template template = AgentBrokerLogic.buildClockTemplate(a);
                    if (template == null) {
                        return "قالب الساعة خارج الحدود الآمنة";
                    }
                    List<ClockTemplateLogic.Template> list =
                            ClockStore.loadGeneratedTemplates(context);
                    ClockStore.saveGeneratedTemplates(
                            context, ClockTemplateLogic.add(list, template, true));
                    if (AgentBrokerLogic.bool(a, "apply", false)) {
                        ClockStore.setGeneratedAppliedName(context, template.name);
                    }
                    return null;
                }
            case CLOCK_APPLY:
                {
                    String name = AgentBrokerLogic.str(a, "name");
                    if (ClockTemplateLogic.find(ClockStore.loadGeneratedTemplates(context), name)
                            == null) {
                        ClockTemplateLogic.Template created =
                                AgentBrokerLogic.buildClockTemplate(a);
                        if (created == null) {
                            return "قالب الساعة خارج الحدود الآمنة";
                        }
                        ClockStore.saveGeneratedTemplates(
                                context,
                                ClockTemplateLogic.add(
                                        ClockStore.loadGeneratedTemplates(context), created, true));
                    }
                    ClockStore.setGeneratedAppliedName(context, name);
                    return null;
                }
            case CLOCK_DELETE:
                {
                    String name = AgentBrokerLogic.str(a, "name");
                    ClockStore.saveGeneratedTemplates(
                            context,
                            ClockTemplateLogic.remove(
                                    ClockStore.loadGeneratedTemplates(context), name));
                    if (name.equalsIgnoreCase(ClockStore.generatedAppliedName(context))) {
                        ClockStore.setGeneratedAppliedName(context, null);
                    }
                    return null;
                }
            case CLOCK_REVERT:
                ClockStore.setGeneratedAppliedName(context, null);
                return null;
            case BACKUP_RESTORE:
                {
                    BackupManager.BackupData data =
                            BackupManager.parseBackup(
                                    AgentBrokerLogic.str(a, "backupJson"),
                                    System.currentTimeMillis());
                    if (data == null || !data.isBackupFile) {
                        return "ملف النسخة غير صالح";
                    }
                    BackupManager.applyImport(
                            context, data, AgentBrokerLogic.bool(a, "replace", true));
                    return null;
                }
            default:
                return "أمر وسيط غير معروف";
        }
    }

    private static String executePomodoro(Context context, AgentActions.Action a) {
        String op = AgentBrokerLogic.str(a, "op");
        if ("pause".equals(op)) {
            return FocusStore.pause(context) ? null : "تعذّر الإيقاف المؤقت (قفل صارم؟)";
        }
        if ("stop".equals(op) || "end".equals(op)) {
            int credited = FocusStore.endSessionEarly(context);
            if (credited < 0) {
                return "رفض الإنهاء: الوضع الصارم مقفل، المتبقي "
                        + StrictLockLogic.formatRemaining(
                                FocusStore.editLockRemainingMillis(context));
            }
            AmbientEngine.onSessionEnded(context);
            return null;
        }
        if ("skip_break".equals(op)) {
            return FocusStore.skipBreak(context) ? null : "لا استراحة لتخطيها";
        }
        if ("reset_phase".equals(op)) {
            return FocusStore.resetCurrentPhase(context)
                    ? null
                    : "رفض إعادة المرحلة: القفل الصارم فعّال";
        }
        // start / resume
        if (!FocusStore.hasSession(context)) {
            String taskId = AgentBrokerLogic.str(a, "taskId");
            String title = "";
            if (taskId != null) {
                TaskDb db = new TaskDb(context);
                try {
                    Task task = db.getByUuid(taskId);
                    if (task != null) title = task.title;
                } finally {
                    db.close();
                }
            }
            double minutes = AgentBrokerLogic.num(a, "minutes", 0);
            boolean created =
                    minutes > 0
                            ? FocusStore.newFreeSession(
                                    context, taskId, title, (int) Math.round(minutes * 60))
                            : FocusStore.newPomodoroSession(context, taskId, title);
            if (!created) {
                return "تعذّر إنشاء جلسة التركيز (قفل صارم؟)";
            }
        }
        int phase = FocusStore.currentPhase(context);
        boolean wasStarted = FocusStore.isStarted(context);
        boolean finishedPending = FocusStore.isFinishedPending(context);
        FocusStore.ensureChannel(context);
        if (!FocusStore.start(context)) {
            return "تعذّر بدء جلسة التركيز";
        }
        AmbientEngine.onManualStart(context, phase, wasStarted, finishedPending);
        return null;
    }

    private static String executeSetting(Context context, AgentActions.Action a) {
        String key = AgentBrokerLogic.str(a, "key");
        Object value = a.toolParams.get("value");
        switch (key) {
            case "language":
                {
                    String lang = String.valueOf(value);
                    if (!isBuiltIn(lang) && !LanguagePackLogic.isCustomMode(lang)) {
                        LanguagePackLogic.Pack pack = findPack(context, lang);
                        if (pack == null) {
                            return "رمز لغة غير معروف: " + lang;
                        }
                        lang = LanguagePackLogic.modeFor(pack.id, pack.rtl);
                    }
                    AppPrefs.setLanguage(context, lang);
                    return null;
                }
            case "morning_enabled":
                UiPrefs.setMorningEnabled(context, (Boolean) value);
                return null;
            case "evening_enabled":
                UiPrefs.setEveningEnabled(context, (Boolean) value);
                return null;
            case "haptics":
                AppPrefs.setHaptics(context, (Boolean) value);
                return null;
            case "ai_attach_tasks":
                AppPrefs.setAiAttachTasks(context, (Boolean) value);
                return null;
            case "quiet_hours":
                ReminderTimingStore.setQuietEnabled(context, (Boolean) value);
                return null;
            case "font_scale":
                UiPrefs.setFontScale(context, ((Number) value).floatValue());
                return null;
            case "background_kind":
                UiPrefs.setBackgroundKind(context, ((Number) value).intValue());
                return null;
            case "background_scrim":
                UiPrefs.setScrimPct(context, ((Number) value).intValue());
                return null;
            case "text_color":
                if ("default".equals(String.valueOf(value))) {
                    UiPrefs.setTextColor(context, 0);
                } else {
                    Integer color = AgentBrokerLogic.parseColor(String.valueOf(value));
                    if (color == null) return "لون خط غير صالح";
                    UiPrefs.setTextColor(context, color);
                }
                return null;
            case "text_color_title":
            case "text_color_body":
            case "text_color_meta": {
                int section =
                        key.endsWith("title")
                                ? UiPrefs.TEXT_SECTION_TITLE
                                : key.endsWith("meta")
                                        ? UiPrefs.TEXT_SECTION_META
                                        : UiPrefs.TEXT_SECTION_BODY;
                if ("default".equals(String.valueOf(value))) {
                    UiPrefs.setTextSectionColor(context, section, 0);
                } else {
                    Integer color = AgentBrokerLogic.parseColor(String.valueOf(value));
                    if (color == null) return "لون خط غير صالح";
                    UiPrefs.setTextSectionColor(context, section, color);
                }
                return null;
            }
            case "font_family_title":
            case "font_family_body":
            case "font_family_meta": {
                int section =
                        key.endsWith("title")
                                ? UiPrefs.TEXT_SECTION_TITLE
                                : key.endsWith("meta")
                                        ? UiPrefs.TEXT_SECTION_META
                                        : UiPrefs.TEXT_SECTION_BODY;
                UiPrefs.setFontFamily(context, section, String.valueOf(value));
                UiPrefs.setFontFile(context, section, "");
                return null;
            }
            case "font_family_language": {
                String spec = String.valueOf(value);
                int colon = spec.indexOf(':');
                if (colon <= 0) return "صيغة خط اللغة code:family";
                UiPrefs.setLangFontFamily(
                        context, spec.substring(0, colon), spec.substring(colon + 1));
                return null;
            }
            case "text_outline_color":
            case "digits_outline_color":
            case "shape_outline_color":
            case "dot_outer_color":
            case "dot_inner_color": {
                int outlineSection =
                        key.startsWith("text_outline")
                                ? 3
                                : key.startsWith("digits")
                                        ? 4
                                        : key.startsWith("shape")
                                                ? 5
                                                : key.contains("outer") ? 6 : 7;
                if ("default".equals(String.valueOf(value))) {
                    UiPrefs.setTextSectionColor(context, outlineSection, 0);
                } else {
                    Integer color = AgentBrokerLogic.parseColor(String.valueOf(value));
                    if (color == null) return "لون حدّ غير صالح";
                    UiPrefs.setTextSectionColor(context, outlineSection, color);
                }
                return null;
            }
            case "theme": {
                int themeIndex;
                if (value instanceof Number) {
                    themeIndex = ((Number) value).intValue();
                } else {
                    themeIndex = -1;
                    String wanted = String.valueOf(value).trim();
                    for (int i = 0; i < BackgroundLogic.THEME_COUNT; i++) {
                        if (BackgroundLogic.THEME_NAMES_AR[i].equals(wanted)
                                || BackgroundLogic.THEME_NAMES_AR[i].contains(wanted)) {
                            themeIndex = i;
                            break;
                        }
                    }
                    if (themeIndex < 0) return "ثيم غير معروف: " + wanted;
                }
                ThemeBundleLogic.apply(context, themeIndex, AppPrefs.isDark(context));
                return null;
            }
            case "speech_language":
                UiPrefs.setSpeechLanguage(context, String.valueOf(value));
                return null;
            default:
                return "إعداد غير مسموح: " + key;
        }
    }

    private static String executeMediaGenerate(Context context, AgentActions.Action a) {
        String slot = AgentBrokerLogic.str(a, "slot");
        if ("background".equals(slot)) {
            String prompt = AgentBrokerLogic.str(a, "prompt");
            Bitmap bitmap = null;
            if (prompt != null) {
                // صورة حقيقية عبر مزوّد المستخدم أولاً
                bitmap = AiImageGenerator.generate(imageProvider, imageApiKey, prompt);
            }
            if (bitmap == null) {
                Integer c1 = AgentBrokerLogic.parseColor(AgentBrokerLogic.str(a, "color1"));
                Integer c2 = AgentBrokerLogic.parseColor(AgentBrokerLogic.str(a, "color2"));
                int color1 = c1 == null ? 0xFF0F3D2E : c1;
                int color2 = c2 == null ? 0xFF7FB069 : c2;
                String pattern = AgentBrokerLogic.str(a, "scene");
                if (pattern == null) {
                    pattern = AgentBrokerLogic.str(a, "pattern");
                }
                if (pattern == null && prompt != null) {
                    pattern = sceneFromPrompt(prompt);
                }
                bitmap = renderBackground(color1, color2, pattern == null ? "forest" : pattern);
            }
            int result = ProceduralBackground.saveGeneratedBitmap(context, bitmap);
            bitmap.recycle();
            if (result != ProceduralBackground.COPY_OK) {
                return "تعذّر حفظ الخلفية المولّدة";
            }
            UiPrefs.setBackgroundKind(context, BackgroundLogic.BG_CUSTOM);
            UiPrefs.setBackgroundOnScreen(context, BackgroundLogic.SCREEN_FOCUS, true);
            return null;
        }
        int soundSlot =
                "tick_sound".equals(slot)
                        ? CustomSoundLogic.SLOT_TICK
                        : CustomSoundLogic.SLOT_NOTIFICATION;
        byte[] wav =
                AgentBrokerLogic.generateWav(
                        AgentBrokerLogic.num(a, "frequency", 880),
                        (int) AgentBrokerLogic.num(a, "durationMs", 300),
                        AgentBrokerLogic.str(a, "wave"));
        int result = CustomSoundStore.importCustomBytes(context, soundSlot, wav, "صوت مولّد");
        return result == CustomSoundLogic.IMPORT_OK ? null : "تعذّر وضع الصوت المولّد في خانته";
    }

    /** رسم خلفية مقيد بـCanvas: تدرج وأنماط هندسية فقط. */
    private static Bitmap renderBackground(int color1, int color2, String pattern) {
        int w = 1080;
        int h = 1600;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, w, h, color1, color2, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        Random random = new Random(42);
        if ("circles".equals(pattern)) {
            for (int i = 0; i < 26; i++) {
                paint.setColor(withAlpha(i % 2 == 0 ? color2 : color1, 36 + random.nextInt(50)));
                canvas.drawCircle(
                        random.nextInt(w), random.nextInt(h), 40 + random.nextInt(190), paint);
            }
        } else if ("waves".equals(pattern)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7f);
            for (int row = 0; row < 14; row++) {
                paint.setColor(withAlpha(color2, 60));
                android.graphics.Path path = new android.graphics.Path();
                float baseY = row * (h / 13f);
                path.moveTo(0, baseY);
                for (int x = 0; x <= w; x += 40) {
                    path.lineTo(x, baseY + (float) Math.sin(x / 130.0 + row) * 34f);
                }
                canvas.drawPath(path, paint);
            }
        } else if ("stars".equals(pattern) || "night".equals(pattern)) {
            paint.setColor(withAlpha(0xFFFFFFFF, 190));
            for (int i = 0; i < 220; i++) {
                float r = 1.5f + random.nextFloat() * 3.5f;
                canvas.drawCircle(random.nextInt(w), random.nextInt(h), r, paint);
            }
            paint.setColor(0xFFFDE68A);
            canvas.drawCircle(w * 0.78f, h * 0.16f, 70, paint);
            paint.setColor(color1);
            canvas.drawCircle(w * 0.78f + 34, h * 0.16f - 18, 62, paint);
            drawTreeLine(canvas, paint, w, h, 0xFF0B2E1F);
        } else if ("forest".equals(pattern) || "trees".equals(pattern)) {
            paint.setColor(0xFFFFF3C4);
            canvas.drawCircle(w * 0.76f, h * 0.15f, 84, paint);
            drawHills(canvas, paint, w, h, color2, color1);
            drawTreeLine(canvas, paint, w, h, 0xFF14532D);
            drawTreeLine(canvas, paint, w, (int) (h * 1.04f), 0xFF0B2E1F);
        } else if ("sunset".equals(pattern) || "sun".equals(pattern)) {
            paint.setColor(0xFFF59E0B);
            canvas.drawCircle(w / 2f, h * 0.58f, 190, paint);
            drawHills(canvas, paint, w, h, 0xFF7C2D12, 0xFF431407);
            drawTreeLine(canvas, paint, w, h, 0xFF2A1206);
        } else if ("mountains".equals(pattern)) {
            paint.setColor(0xFFFFF3C4);
            canvas.drawCircle(w * 0.2f, h * 0.14f, 66, paint);
            drawMountains(canvas, paint, w, h, color2);
            drawMountains(canvas, paint, w, (int) (h * 1.12f), color1);
            drawTreeLine(canvas, paint, w, h, 0xFF0B2E1F);
        } else if ("ocean".equals(pattern)) {
            paint.setColor(0xFFFFF3C4);
            canvas.drawCircle(w * 0.8f, h * 0.14f, 72, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(9f);
            for (int row = 0; row < 16; row++) {
                paint.setColor(withAlpha(0xFFFFFFFF, 50 + row * 6));
                android.graphics.Path wave = new android.graphics.Path();
                float baseY = h * 0.42f + row * h * 0.036f;
                wave.moveTo(0, baseY);
                for (int x = 0; x <= w; x += 36) {
                    wave.lineTo(x, baseY + (float) Math.sin(x / 110.0 + row * 1.7) * 22f);
                }
                canvas.drawPath(wave, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        } else if ("desert".equals(pattern)) {
            paint.setColor(0xFFF59E0B);
            canvas.drawCircle(w * 0.72f, h * 0.2f, 96, paint);
            drawHills(canvas, paint, w, h, 0xFFD97706, 0xFF92400E);
        }
        return bitmap;
    }

    private static String sceneFromPrompt(String prompt) {
        String v = prompt.toLowerCase(java.util.Locale.US);
        if (v.contains("tree")
                || v.contains("forest")
                || v.contains("شجر")
                || v.contains("غابة")
                || v.contains("طبيع")) return "forest";
        if (v.contains("sunset") || v.contains("غروب")) {
            return "sunset";
        }
        if (v.contains("mountain") || v.contains("جبال")) {
            return "mountains";
        }
        if (v.contains("ocean") || v.contains("sea") || v.contains("بحر")) return "ocean";
        if (v.contains("desert") || v.contains("صحراء")) {
            return "desert";
        }
        if (v.contains("night") || v.contains("moon") || v.contains("ليل") || v.contains("قمر")) {
            return "night";
        }
        return "forest";
    }

    private static void drawTreeLine(Canvas canvas, Paint paint, int w, int h, int color) {
        paint.setStyle(Paint.Style.FILL);
        Random random = new Random(color);
        for (int x = -40; x < w + 40; x += 64) {
            float treeH = h * (0.16f + random.nextFloat() * 0.14f);
            float base = h;
            paint.setColor(0xFF5D4037);
            canvas.drawRect(x - 7, base - treeH * 0.32f, x + 7, base, paint);
            paint.setColor(color);
            for (int layer = 0; layer < 3; layer++) {
                float layerBase = base - treeH * (0.22f + layer * 0.24f);
                float half = 58 - layer * 14;
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(x, layerBase - treeH * 0.42f);
                tri.lineTo(x - half, layerBase);
                tri.lineTo(x + half, layerBase);
                tri.close();
                canvas.drawPath(tri, paint);
            }
        }
    }

    private static void drawHills(Canvas canvas, Paint paint, int w, int h, int far, int near) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(far);
        android.graphics.Path hill = new android.graphics.Path();
        hill.moveTo(0, h * 0.72f);
        hill.quadTo(w * 0.3f, h * 0.56f, w * 0.62f, h * 0.7f);
        hill.quadTo(w * 0.85f, h * 0.8f, w, h * 0.74f);
        hill.lineTo(w, h);
        hill.lineTo(0, h);
        hill.close();
        canvas.drawPath(hill, paint);
        paint.setColor(near);
        android.graphics.Path hill2 = new android.graphics.Path();
        hill2.moveTo(0, h * 0.86f);
        hill2.quadTo(w * 0.4f, h * 0.72f, w, h * 0.88f);
        hill2.lineTo(w, h);
        hill2.lineTo(0, h);
        hill2.close();
        canvas.drawPath(hill2, paint);
    }

    private static void drawMountains(Canvas canvas, Paint paint, int w, int h, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        android.graphics.Path peaks = new android.graphics.Path();
        peaks.moveTo(0, h * 0.78f);
        peaks.lineTo(w * 0.24f, h * 0.42f);
        peaks.lineTo(w * 0.42f, h * 0.66f);
        peaks.lineTo(w * 0.64f, h * 0.36f);
        peaks.lineTo(w * 0.84f, h * 0.62f);
        peaks.lineTo(w, h * 0.5f);
        peaks.lineTo(w, h);
        peaks.lineTo(0, h);
        peaks.close();
        canvas.drawPath(peaks, paint);
        paint.setColor(0xFFFFFFFF);
        android.graphics.Path snow = new android.graphics.Path();
        snow.moveTo(w * 0.64f, h * 0.36f);
        snow.lineTo(w * 0.585f, h * 0.44f);
        snow.lineTo(w * 0.64f, h * 0.47f);
        snow.lineTo(w * 0.695f, h * 0.44f);
        snow.close();
        canvas.drawPath(snow, paint);
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}
