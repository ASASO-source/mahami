package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * تنفيذ إجراءات وكيل الذكاء على قاعدة البيانات (6.0) — مشترك بين شاشة المساعد وروتينات الخلفية.
 * يطبّق AgentActions ذرّياً على نسخة الذاكرة، يكتب المتأثر فقط، يسجّل النشاط، ويحفظ لقطة قبل
 * التنفيذ لتراجع لاحق من سجل النشاط (آخر دفعات فقط، محلياً، بلا مفاتيح).
 */
public final class AgentExecutor {

    private AgentExecutor() {}

    public static final class Outcome {
        public boolean ok;
        public boolean needsApproval;
        public boolean rejected;
        public String summaryAr = "";
        public AgentActions.ParseResult parse;
        public AgentActions.ApplyResult applied;
    }

    /** تحليل رد النموذج مقابل المهام الحالية دون تنفيذ. */
    public static AgentActions.ParseResult parseReply(Context context, String reply) {
        TaskDb db = new TaskDb(context);
        try {
            return AgentActions.parse(
                    reply,
                    db.getAllForSync(),
                    System.currentTimeMillis(),
                    AppPrefs.language(context));
        } finally {
            db.close();
        }
    }

    /**
     * تنفيذ إجراءات مختارة (بعد موافقة أو في الوضع المباشر). يعيد نتيجة التطبيق أو null عند الفشل
     * الذرّي.
     */
    public static AgentActions.ApplyResult execute(
            Context context, String provider, List<AgentActions.Action> actions) {
        long now = System.currentTimeMillis();
        // فحص وسيط مسبق كامل قبل أي تغيير (قفل/وجود/صلاحية)
        List<AgentActions.Action> broker = AgentBrokerExecutor.brokerActions(actions);
        String preflight = AgentBrokerExecutor.preflight(context, broker);
        if (preflight != null) {
            AgentActions.ApplyResult rejected = new AgentActions.ApplyResult();
            rejected.batchId = java.util.UUID.randomUUID().toString();
            rejected.appliedAt = now;
            rejected.errors.add(preflight);
            return rejected;
        }
        String domainSnapshotId = java.util.UUID.randomUUID().toString();
        AgentBrokerExecutor.saveDomainSnapshot(context, domainSnapshotId, broker);
        TaskDb db = new TaskDb(context);
        AgentActions.ApplyResult result;
        List<Task> tasks;
        try {
            tasks = db.getAllForSync();
            result = AgentActions.apply(tasks, actions, now, AppPrefs.language(context));
            if (!result.ok) return result;
            for (Task t : tasks) {
                if (result.affectedUuids.contains(t.uuid) || result.createdUuids.contains(t.uuid)) {
                    db.upsertFromSync(t);
                }
            }
        } finally {
            db.close();
        }
        for (Task t : tasks) {
            if (result.affectedUuids.contains(t.uuid) || result.createdUuids.contains(t.uuid)) {
                ReminderScheduler.schedule(context, t);
            }
        }
        // تنفيذ الوسيط بعد المهام؛ فشله يعوّض الكل من اللقطات
        AgentBrokerExecutor.moveSnapshot(context, domainSnapshotId, result.batchId);
        String brokerError = AgentBrokerExecutor.execute(context, broker);
        if (brokerError != null) {
            AgentBrokerExecutor.restoreDomainSnapshot(context, result.batchId);
            rollbackTasks(context, result);
            result.ok = false;
            result.errors.add(brokerError);
            return result;
        }
        saveSnapshot(context, result);
        AgentStore.appendActivity(
                context,
                AgentActivityLog.fromApplyResult(result, providerLabel(context, provider)));
        TaskActions.afterLocalChange(context);
        if (SyncManager.isLinked(context)) {
            SyncManager.syncNowAsync(context, null);
        }
        return result;
    }

    /**
     * مسار الروتينات: تحليل + قرار صلاحية + تنفيذ أو تعليق للموافقة. في وضع المعاينة تُحفظ
     * الإجراءات معلّقة ليراجعها المستخدم في المساعد.
     */
    public static Outcome executeReply(Context context, String provider, String reply) {
        Outcome outcome = new Outcome();
        AgentActions.ParseResult parse = parseReply(context, reply);
        outcome.parse = parse;
        if (parse.actions.isEmpty()) {
            outcome.summaryAr = I18n.t(context, "لا إجراءات صالحة في الرد، فلم يُنفَّذ شيء.");
            return outcome;
        }
        AgentActions.PermissionLevel level = AgentStore.permission(context, provider);
        int affected =
                AgentActions.countAffected(
                        currentTasks(context), parse.actions, System.currentTimeMillis());
        AgentActions.Decision decision = AgentActions.decideBatch(level, parse.actions, affected);
        if (decision == AgentActions.Decision.REJECTED) {
            outcome.rejected = true;
            outcome.summaryAr =
                    I18n.t(context, "صلاحية هذا المزوّد «قراءة فقط»، فلم يُنفَّذ أي تعديل.");
            return outcome;
        }
        if (decision == AgentActions.Decision.PREVIEW_APPROVE) {
            outcome.needsApproval = true;
            AgentStore.setPendingRoutineActions(context, reply, provider);
            outcome.summaryAr =
                    I18n.tf(
                            context,
                            "إجراءات مقترحة بانتظار موافقتك في شاشة المساعد (%s).",
                            parse.actions.size());
            return outcome;
        }
        AgentActions.ApplyResult applied = execute(context, provider, parse.actions);
        outcome.applied = applied;
        outcome.ok = applied != null && applied.ok;
        outcome.summaryAr =
                outcome.ok
                        ? applied.summary(AppPrefs.language(context))
                        : I18n.t(context, "تعذّر تنفيذ الإجراءات، فلم يتغير شيء.");
        return outcome;
    }

    public static List<Task> currentTasks(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            return db.getAllForSync();
        } finally {
            db.close();
        }
    }

    public static String providerLabel(Context context, String provider) {
        String customId = AiLogic.customIdFromSetting(provider);
        if (customId != null) {
            CustomProviders.Provider custom = CustomProviders.find(context, customId);
            if (custom != null && custom.name != null && !custom.name.trim().isEmpty()) {
                return custom.name.trim();
            }
            return I18n.t(context, "المزوّد المخصص");
        }
        return AiLogic.providerLabel(provider, AppPrefs.language(context));
    }

    // ---------- لقطات التراجع من سجل النشاط ----------

    private static void saveSnapshot(Context context, AgentActions.ApplyResult result) {
        if (result.batchId == null || result.snapshotBefore == null) return;
        SharedPreferences prefs = AppPrefs.get(context);
        String json =
                SyncJson.exportJson(
                        result.snapshotBefore, new ArrayList<ChatMessage>(), result.appliedAt);
        String ids = prefs.getString("agent_snapshot_ids", "");
        List<String> list = new ArrayList<String>();
        if (ids != null && !ids.isEmpty()) {
            for (String id : ids.split(",")) {
                if (!id.isEmpty() && !id.equals(result.batchId)) list.add(id);
            }
        }
        list.add(result.batchId);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString("agent_snapshot_" + result.batchId, json);
        editor.putString("agent_created_" + result.batchId, join(result.createdUuids));
        while (list.size() > 5) {
            String old = list.remove(0);
            editor.remove("agent_snapshot_" + old);
            editor.remove("agent_created_" + old);
        }
        editor.putString("agent_snapshot_ids", join(list));
        editor.apply();
        AgentBrokerExecutor.pruneSnapshots(context, list);
    }

    /** تعويض مهام دفعة فشل وسيطها: استعادة اللقطة كاملة. */
    private static void rollbackTasks(Context context, AgentActions.ApplyResult result) {
        long now = System.currentTimeMillis();
        TaskDb db = new TaskDb(context);
        try {
            for (Task t : result.snapshotBefore) {
                Task restore = t.copy();
                restore.updatedAt = Math.max(now, t.updatedAt + 1);
                db.upsertFromSync(restore);
                ReminderScheduler.schedule(context, restore);
            }
            for (String uuid : result.createdUuids) {
                Task t = db.getByUuid(uuid);
                if (t != null && !t.deleted) {
                    t.deleted = true;
                    t.updatedAt = Math.max(now, t.updatedAt + 1);
                    db.upsertFromSync(t);
                }
            }
        } finally {
            db.close();
        }
    }

    public static boolean canUndoBatch(Context context, String batchId) {
        return batchId != null && AppPrefs.get(context).contains("agent_snapshot_" + batchId);
    }

    /** تراجع دفعة كاملة من سجل النشاط؛ المهام المنشأة تصبح محذوفة ناعماً. */
    public static boolean undoBatch(Context context, String batchId) {
        SharedPreferences prefs = AppPrefs.get(context);
        String json = prefs.getString("agent_snapshot_" + batchId, null);
        if (json == null) return false;
        List<Task> snapshot;
        try {
            snapshot = SyncJson.parseSync(json, System.currentTimeMillis()).tasks;
        } catch (Exception e) {
            return false;
        }
        long now = System.currentTimeMillis();
        TaskDb db = new TaskDb(context);
        try {
            for (Task t : snapshot) {
                Task current = db.getByUuid(t.uuid);
                if (current == null) {
                    // صف مُفرَّغ من السلة: إعادة إدراج بمعرّفه
                    Task restore = t.copy();
                    restore.updatedAt = Math.max(now, t.updatedAt + 1);
                    db.upsertFromSync(restore);
                    ReminderScheduler.schedule(context, restore);
                } else if (!current.sameContent(t)) {
                    Task restore = t.copy();
                    restore.updatedAt = Math.max(now, current.updatedAt + 1);
                    db.upsertFromSync(restore);
                    ReminderScheduler.schedule(context, restore);
                }
            }
            String created = prefs.getString("agent_created_" + batchId, "");
            if (created != null && !created.isEmpty()) {
                for (String uuid : created.split(",")) {
                    Task t = db.getByUuid(uuid);
                    if (t != null && !t.deleted) {
                        t.deleted = true;
                        t.updatedAt = Math.max(now, t.updatedAt + 1);
                        db.upsertFromSync(t);
                        ReminderScheduler.schedule(context, t);
                    }
                }
            }
        } finally {
            db.close();
        }
        AgentBrokerExecutor.restoreDomainSnapshot(context, batchId);
        AgentStore.markBatchUndone(context, batchId, now);
        TaskActions.afterLocalChange(context);
        if (SyncManager.isLinked(context)) {
            SyncManager.syncNowAsync(context, null);
        }
        return true;
    }

    private static String join(List<String> values) {
        StringBuilder sb = new StringBuilder();
        for (String v : values) {
            if (sb.length() > 0) sb.append(',');
            sb.append(v);
        }
        return sb.toString();
    }
}
