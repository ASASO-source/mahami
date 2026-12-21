package io.github.asaso.mahami;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;

public class TaskDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "tasks.db";
    private static final int DB_VERSION = 7;

    public static final int FILTER_ALL = 0;
    public static final int FILTER_TODAY = 1;
    public static final int FILTER_UPCOMING = 2;
    public static final int FILTER_DONE = 3;

    /**
     * سياق التطبيق لقراءة حالة تنبيهات «اليوم» المحلية (غفوة/تكرار/افتراضي مبكر) عند الاستعلام
     * والعدّ؛ التعريف نفسه في TodayLogic وحده.
     */
    private final Context appContext;

    public TaskDb(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
        Context app = context == null ? null : context.getApplicationContext();
        appContext = app != null ? app : context;
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        // WAL يقلّل تعارض القفل بين الواجهة وخيط المزامنة الخلفي.
        db.enableWriteAheadLogging();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE tasks ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "uuid TEXT,"
                        + "title TEXT NOT NULL,"
                        + "notes TEXT,"
                        + "priority INTEGER NOT NULL DEFAULT 1,"
                        + "due_date TEXT,"
                        + "done INTEGER NOT NULL DEFAULT 0,"
                        + "deleted INTEGER NOT NULL DEFAULT 0,"
                        + "focus_minutes INTEGER NOT NULL DEFAULT 0,"
                        + "created_at INTEGER NOT NULL,"
                        + "updated_at INTEGER NOT NULL DEFAULT 0,"
                        + "completed_at INTEGER NOT NULL DEFAULT 0,"
                        + "reminder_at INTEGER NOT NULL DEFAULT 0,"
                        + "reminder_advance_minutes INTEGER NOT NULL DEFAULT -1,"
                        + "recurrence TEXT NOT NULL DEFAULT 'none',"
                        + "recurrence_interval INTEGER NOT NULL DEFAULT 1,"
                        + "category TEXT NOT NULL DEFAULT '',"
                        + "tags TEXT NOT NULL DEFAULT '',"
                        + "subtasks TEXT NOT NULL DEFAULT '',"
                        + "sort_order INTEGER NOT NULL DEFAULT 0,"
                        + "project TEXT NOT NULL DEFAULT '',"
                        + "attachment_names TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE UNIQUE INDEX idx_tasks_uuid ON tasks(uuid)");
        createFocusSessions(db);
        createChat(db);
        createV5(db);
    }

    private static void createChat(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS chat_messages ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "uuid TEXT NOT NULL,"
                        + "provider TEXT NOT NULL,"
                        + "role TEXT NOT NULL,"
                        + "text TEXT NOT NULL,"
                        + "created_at INTEGER NOT NULL,"
                        + "is_read INTEGER NOT NULL DEFAULT 1,"
                        + "cancelled INTEGER NOT NULL DEFAULT 0,"
                        + "hidden INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_chat_uuid ON chat_messages(uuid)");
        db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_chat_provider ON chat_messages(provider,"
                    + " created_at)");
    }

    private static void createFocusSessions(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS focus_sessions ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "task_uuid TEXT,"
                        + "task_title TEXT,"
                        + "minutes INTEGER NOT NULL,"
                        + "phase INTEGER NOT NULL DEFAULT 0,"
                        + "ended_at INTEGER NOT NULL,"
                        + "day TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_focus_day ON focus_sessions(day)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // ترحيل آمن من 1.0: إضافة أعمدة المزامنة والتركيز دون فقدان أي مهمة.
            db.execSQL("ALTER TABLE tasks ADD COLUMN uuid TEXT");
            db.execSQL("ALTER TABLE tasks ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tasks ADD COLUMN focus_minutes INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tasks ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0");
            Cursor c =
                    db.query(
                            "tasks",
                            new String[] {"id", "created_at"},
                            null,
                            null,
                            null,
                            null,
                            null);
            while (c.moveToNext()) {
                ContentValues v = new ContentValues();
                v.put("uuid", UUID.randomUUID().toString());
                long created = c.getLong(1);
                v.put("updated_at", created > 0 ? created : System.currentTimeMillis());
                db.update("tasks", v, "id=?", new String[] {String.valueOf(c.getLong(0))});
            }
            c.close();
            db.execSQL("CREATE UNIQUE INDEX idx_tasks_uuid ON tasks(uuid)");
        }
        if (oldVersion < 4) {
            // 4.0: تذكيرات/تكرار/تصنيفات/خطوات فرعية/ترتيب + جدول المحادثة.
            String[] cols = {
                "ALTER TABLE tasks ADD COLUMN reminder_at INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE tasks ADD COLUMN recurrence TEXT NOT NULL DEFAULT 'none'",
                "ALTER TABLE tasks ADD COLUMN recurrence_interval INTEGER NOT NULL DEFAULT 1",
                "ALTER TABLE tasks ADD COLUMN category TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE tasks ADD COLUMN tags TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE tasks ADD COLUMN subtasks TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE tasks ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0",
            };
            for (String sql : cols) {
                try {
                    db.execSQL(sql);
                } catch (Exception ignored) {
                    /* عمود موجود */
                }
            }
            createChat(db);
        }
        if (oldVersion < 3) {
            // 3.0: وقت الإكمال للإحصائيات + جدول جلسات التركيز، دون مساس بالمهام.
            try {
                db.execSQL("ALTER TABLE tasks ADD COLUMN completed_at INTEGER NOT NULL DEFAULT 0");
            } catch (Exception ignored) {
                /* عمود موجود */
            }
            createFocusSessions(db);
        }
        if (oldVersion < 5) {
            // 5.0: مشاريع ومرفقات وصفية + عادات ومرفقات محلية، دون مساس بالمهام.
            String[] cols5 = {
                "ALTER TABLE tasks ADD COLUMN project TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE tasks ADD COLUMN attachment_names TEXT NOT NULL DEFAULT ''",
            };
            for (String sql : cols5) {
                try {
                    db.execSQL(sql);
                } catch (Exception ignored) {
                    /* عمود موجود */
                }
            }
            createV5(db);
        }
        if (oldVersion < 7) {
            // 0.6.25: تنبيه مبكر اختياري لكل مهمة؛ -1 = حسب العام.
            try {
                db.execSQL(
                        "ALTER TABLE tasks ADD COLUMN "
                                + "reminder_advance_minutes INTEGER NOT NULL DEFAULT -1");
            } catch (Exception ignored) {
                /* عمود موجود */
            }
        }
        if (oldVersion < 6) {
            // 6.3: إلغاء طلب رد مساعدي وإخفاء رد وصل رغم الإيقاف.
            createChat(db);
            String[] cols6 = {
                "ALTER TABLE chat_messages ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE chat_messages ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0",
            };
            for (String sql : cols6) {
                try {
                    db.execSQL(sql);
                } catch (Exception ignored) {
                    /* عمود موجود */
                }
            }
        }
    }

    private static void createV5(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS habits ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "uuid TEXT NOT NULL,"
                        + "title TEXT NOT NULL,"
                        + "created_at INTEGER NOT NULL,"
                        + "archived INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_habits_uuid ON habits(uuid)");
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS habit_logs ("
                        + "habit_uuid TEXT NOT NULL,"
                        + "day TEXT NOT NULL,"
                        + "done INTEGER NOT NULL DEFAULT 1,"
                        + "PRIMARY KEY (habit_uuid, day))");
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS attachments ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "task_uuid TEXT NOT NULL,"
                        + "name TEXT NOT NULL,"
                        + "mime TEXT NOT NULL DEFAULT '',"
                        + "local_path TEXT NOT NULL DEFAULT '',"
                        + "uri TEXT NOT NULL DEFAULT '',"
                        + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_attach_task ON attachments(task_uuid)");
    }

    private ContentValues values(Task t) {
        ContentValues v = new ContentValues();
        v.put("uuid", t.uuid);
        v.put("title", t.title);
        v.put("notes", t.notes == null ? "" : t.notes);
        v.put("priority", t.priority);
        if (t.dueDate == null) v.putNull("due_date");
        else v.put("due_date", t.dueDate);
        v.put("done", t.done ? 1 : 0);
        v.put("deleted", t.deleted ? 1 : 0);
        v.put("focus_minutes", t.focusMinutes);
        v.put("created_at", t.createdAt);
        v.put("updated_at", t.updatedAt);
        v.put("completed_at", t.completedAt);
        v.put("reminder_at", t.reminderAt);
        v.put(
                "reminder_advance_minutes",
                ReminderTimingLogic.sanitizeTaskAdvance(t.reminderAdvanceMinutes));
        v.put("recurrence", t.recurrence == null ? "none" : t.recurrence);
        v.put("recurrence_interval", Math.max(1, t.recurrenceInterval));
        v.put("category", t.category == null ? "" : t.category);
        v.put("tags", t.tags == null ? "" : t.tags);
        v.put("subtasks", SyncJson.subtasksToJson(t.subtasks));
        v.put("sort_order", t.sortOrder);
        v.put("project", t.project == null ? "" : t.project);
        v.put("attachment_names", t.attachmentNames == null ? "" : t.attachmentNames);
        return v;
    }

    public long insert(Task t) {
        long now = System.currentTimeMillis();
        if (t.uuid == null || t.uuid.isEmpty()) t.uuid = UUID.randomUUID().toString();
        if (t.createdAt <= 0) t.createdAt = now;
        if (t.updatedAt <= 0) t.updatedAt = now;
        t.id = getWritableDatabase().insert("tasks", null, values(t));
        return t.id;
    }

    public void update(Task t) {
        t.updatedAt = System.currentTimeMillis();
        getWritableDatabase()
                .update("tasks", values(t), "id=?", new String[] {String.valueOf(t.id)});
    }

    /** حذف ناعم: يبقى سجل tombstone حتى ينتشر الحذف عبر المزامنة. */
    public void delete(long id) {
        ContentValues v = new ContentValues();
        v.put("deleted", 1);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("tasks", v, "id=?", new String[] {String.valueOf(id)});
    }

    /**
     * تفريغ سلة المحذوفات فعلياً (0.6.37، بتأكيد صريح فقط): حذف صفوف deleted=1 بمعاملة واحدة؛ يعيد
     * عددها. التراجع بلقطة الدفعة يعيد إدراجها بمعرّفاتها نفسها.
     */
    public int purgeTrash() {
        android.database.sqlite.SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            int count = db.delete("tasks", "deleted=1", null);
            db.setTransactionSuccessful();
            return count;
        } finally {
            db.endTransaction();
        }
    }

    public void setDone(long id, boolean done) {
        ContentValues v = new ContentValues();
        v.put("done", done ? 1 : 0);
        v.put("completed_at", done ? System.currentTimeMillis() : 0);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("tasks", v, "id=?", new String[] {String.valueOf(id)});
    }

    public void setDoneByUuid(String uuid, boolean done) {
        ContentValues v = new ContentValues();
        v.put("done", done ? 1 : 0);
        v.put("completed_at", done ? System.currentTimeMillis() : 0);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("tasks", v, "uuid=?", new String[] {uuid});
    }

    /** يضيف دقائق تركيز منجزة؛ يعيد المجموع الجديد أو -1 إن لم توجد المهمة. */
    public int addFocusMinutes(String uuid, int minutes) {
        if (uuid == null || minutes <= 0) return -1;
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL(
                "UPDATE tasks SET focus_minutes = focus_minutes + ?, updated_at = ? WHERE uuid = ?",
                new Object[] {minutes, System.currentTimeMillis(), uuid});
        Task t = getByUuid(uuid);
        return t == null ? -1 : t.focusMinutes;
    }

    private Task fromCursor(Cursor c) {
        Task t = new Task();
        t.id = c.getLong(c.getColumnIndexOrThrow("id"));
        t.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        t.title = c.getString(c.getColumnIndexOrThrow("title"));
        t.notes = c.getString(c.getColumnIndexOrThrow("notes"));
        t.priority = c.getInt(c.getColumnIndexOrThrow("priority"));
        t.dueDate = c.getString(c.getColumnIndexOrThrow("due_date"));
        t.done = c.getInt(c.getColumnIndexOrThrow("done")) != 0;
        t.deleted = c.getInt(c.getColumnIndexOrThrow("deleted")) != 0;
        t.focusMinutes = c.getInt(c.getColumnIndexOrThrow("focus_minutes"));
        t.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        t.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
        t.completedAt = optLong(c, "completed_at");
        t.reminderAt = optLong(c, "reminder_at");
        t.reminderAdvanceMinutes =
                c.getColumnIndex("reminder_advance_minutes") < 0
                        ? -1
                        : ReminderTimingLogic.sanitizeTaskAdvance(
                                (int) optLong(c, "reminder_advance_minutes"));
        t.recurrence = optString(c, "recurrence", "none");
        t.recurrenceInterval = Math.max(1, (int) optLong(c, "recurrence_interval"));
        t.category = optString(c, "category", "");
        t.tags = optString(c, "tags", "");
        t.subtasks = SyncJson.subtasksFromJson(optString(c, "subtasks", ""));
        t.sortOrder = optLong(c, "sort_order");
        t.project = optString(c, "project", "");
        t.attachmentNames = optString(c, "attachment_names", "");
        return t;
    }

    private static long optLong(Cursor c, String column) {
        int i = c.getColumnIndex(column);
        return i < 0 || c.isNull(i) ? 0 : c.getLong(i);
    }

    private static String optString(Cursor c, String column, String fallback) {
        int i = c.getColumnIndex(column);
        if (i < 0 || c.isNull(i)) return fallback;
        String v = c.getString(i);
        return v == null ? fallback : v;
    }

    public Task getById(long id) {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                "id=?",
                                new String[] {String.valueOf(id)},
                                null,
                                null,
                                null);
        Task t = c.moveToFirst() ? fromCursor(c) : null;
        c.close();
        return t;
    }

    public Task getByUuid(String uuid) {
        if (uuid == null) return null;
        Cursor c =
                getReadableDatabase()
                        .query("tasks", null, "uuid=?", new String[] {uuid}, null, null, null);
        Task t = c.moveToFirst() ? fromCursor(c) : null;
        c.close();
        return t;
    }

    /** كل المهام بما فيها المحذوفة (tombstones) لأغراض المزامنة. */
    public List<Task> getAllForSync() {
        Cursor c =
                getReadableDatabase()
                        .query("tasks", null, null, null, null, null, "created_at ASC, id ASC");
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        return out;
    }

    /**
     * إصلاح سلامة محلي: مهام بلا uuid (فهرس فريد يسمح بعدة NULL في SQLite، وتصديرها كان سيولّد
     * معرّفاً جديداً كل مرة فيصنع مكررات على الجهاز الآخر) تأخذ معرّفاً ثابتاً محفوظاً، وطوابع
     * صفرية تُستكمل من الطابع الآخر ثم الآن. يعيد عدد الصفوف المُصلحة.
     */
    public int repairMissingIdentity(long now) {
        int repaired = 0;
        SQLiteDatabase db = getWritableDatabase();
        Cursor c =
                db.query(
                        "tasks",
                        new String[] {"id", "uuid", "created_at", "updated_at"},
                        "uuid IS NULL OR TRIM(uuid)='' OR created_at<=0" + " OR updated_at<=0",
                        null,
                        null,
                        null,
                        null);
        try {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String uuid = c.isNull(1) ? null : c.getString(1);
                long created = c.getLong(2);
                long updated = c.getLong(3);
                ContentValues v = new ContentValues();
                if (uuid == null || uuid.trim().isEmpty()) {
                    v.put("uuid", UUID.randomUUID().toString());
                }
                long fixedUpdated = SyncJson.repairUpdatedAt(updated, created, 0, now);
                long fixedCreated = created > 0 ? created : fixedUpdated;
                if (fixedUpdated < fixedCreated) fixedUpdated = fixedCreated;
                v.put("created_at", fixedCreated);
                v.put("updated_at", fixedUpdated);
                db.update("tasks", v, "id=?", new String[] {String.valueOf(id)});
                repaired++;
            }
        } finally {
            c.close();
        }
        return repaired;
    }

    /** إدراج أو تحديث مهمة واردة من المزامنة مع الحفاظ على طوابعها الزمنية. */
    public void upsertFromSync(Task t) {
        if (t.uuid == null || t.uuid.trim().isEmpty()) {
            t.uuid = UUID.randomUUID().toString();
        }
        long now = System.currentTimeMillis();
        t.updatedAt = SyncJson.repairUpdatedAt(t.updatedAt, t.createdAt, 0, now);
        if (t.createdAt <= 0) t.createdAt = t.updatedAt;
        SQLiteDatabase db = getWritableDatabase();
        Task existing = getByUuid(t.uuid);
        if (existing == null) {
            t.id = db.insert("tasks", null, values(t));
        } else {
            t.id = existing.id;
            db.update("tasks", values(t), "uuid=?", new String[] {t.uuid});
        }
    }

    // ---------- «اليوم» الموحّد (TodayLogic) ----------
    // الفلتر وعدّاد الدرج وعدّادات الترويسة والودجت كلها
    // من تعريف TodayLogic وحده: مفتوحة غير محذوفة
    // (متأخرة أو مستحقة اليوم أو تنبيهها اليوم ولو
    // استحقاقها لاحقاً). هنا فقط جمع المرشحين وحالة
    // التنبيهات المحلية (غفوة/تكرار/تأجيل/افتراضي مبكر)
    // وتمريرها للتقييم، فلا شرط SQL ثانٍ ينحرف عنه.

    /** حالة تنبيهات محلية مجمعة لاستعلام/عدّ واحد. */
    private static final class TodayAlerts {
        final Map<String, TodayLogic.AlertState> byUuid = new HashMap<>();
        int defaultAdvanceMinutes;
    }

    private TodayAlerts loadTodayAlerts() {
        TodayAlerts alerts = new TodayAlerts();
        if (appContext == null) return alerts;
        alerts.defaultAdvanceMinutes = ReminderTimingStore.defaultAdvanceMinutes(appContext);
        for (Map.Entry<String, long[]> entry :
                ReminderScheduler.snoozeStates(appContext).entrySet()) {
            TodayLogic.AlertState state = alerts.byUuid.get(entry.getKey());
            if (state == null) {
                state = new TodayLogic.AlertState();
                alerts.byUuid.put(entry.getKey(), state);
            }
            state.snoozeUntil = entry.getValue()[0];
            state.snoozeBaseReminderAt = entry.getValue()[1];
        }
        for (Map.Entry<String, ReminderTimingStore.State> entry :
                ReminderTimingStore.statesByUuid(appContext).entrySet()) {
            TodayLogic.AlertState state = alerts.byUuid.get(entry.getKey());
            if (state == null) {
                state = new TodayLogic.AlertState();
                alerts.byUuid.put(entry.getKey(), state);
            }
            ReminderTimingStore.State chain = entry.getValue();
            state.nextRepeatAt = chain.nextRepeatAt;
            state.deferredAt = chain.deferredAt;
            state.stateBaseReminderAt = chain.baseReminderAt;
        }
        return alerts;
    }

    /** وسم مهام بأسباب «اليوم» من التقييم نفسه للبطاقة. */
    private void annotateToday(List<Task> tasks, String today, TodayAlerts alerts) {
        TimeZone zone = TimeZone.getDefault();
        for (Task task : tasks) {
            TodayLogic.annotate(
                    task,
                    today,
                    zone,
                    TodayLogic.alertStateFor(task, alerts.byUuid, alerts.defaultAdvanceMinutes));
        }
    }

    /**
     * مرشحو «اليوم» من القاعدة قبل التقييم الدقيق: استحقاق اليوم أو قبله، أو تذكير أساسي من بداية
     * اليوم حتى نهاية اليوم مضافاً أقصى تنبيه مبكر (مبكره قد يقع اليوم)، أو مهمة لها غفوة/سلسلة
     * محفوظة مهما كان موعدها. التقييم في TodayLogic وحده يقرر العضوية والسبب، فالمرشح الزائد
     * يُستبعد ولا مرشح ناقص يضيع مهمة تنبيهها اليوم.
     */
    private List<Task> todayCandidates(
            String today,
            String extraWhere,
            List<String> extraArgs,
            TodayAlerts alerts,
            String order) {
        long start = TodayLogic.dayStartMs(today, TimeZone.getDefault());
        long end = TodayLogic.dayEndMs(today, TimeZone.getDefault());
        long reminderUntil = end + ReminderTimingLogic.MAX_ADVANCE_MINUTES * 60000L;
        StringBuilder where =
                new StringBuilder(
                        "deleted=0 AND done=0 AND ("
                                + "(due_date IS NOT NULL AND due_date<>''"
                                + " AND due_date<=?)"
                                + " OR (reminder_at>=? AND reminder_at<?)");
        List<String> args = new ArrayList<>();
        args.add(today);
        args.add(String.valueOf(start));
        args.add(String.valueOf(reminderUntil));
        if (!alerts.byUuid.isEmpty()) {
            where.append(" OR uuid IN (");
            boolean first = true;
            for (String uuid : alerts.byUuid.keySet()) {
                if (!first) where.append(',');
                where.append('?');
                args.add(uuid);
                first = false;
            }
            where.append(')');
        }
        where.append(')');
        if (extraWhere != null && !extraWhere.isEmpty()) {
            where.append(" AND (").append(extraWhere).append(')');
            args.addAll(extraArgs);
        }
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                where.toString(),
                                args.toArray(new String[0]),
                                null,
                                null,
                                order);
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        return out;
    }

    /**
     * عدّاد «اليوم» الصارم نفسه في كل الأسطح: رقاقة القائمة وعدّاد الدرج وسطر عدّادات
     * الترويسة (مهام اليوم فقط مكتملة أو لا، بلا متأخرات) حتى لا يظهر رقمان مختلفان لليوم.
     */
    private int strictTodayCount(String today) {
        Cursor c =
                getReadableDatabase()
                        .query("tasks", null, "deleted=0", null, null, null, null);
        java.util.List<Task> tasks = new java.util.ArrayList<>();
        while (c.moveToNext()) tasks.add(fromCursor(c));
        c.close();
        return TodayLogic.countStrictToday(tasks, today, TimeZone.getDefault());
    }

    /** ترتيب SQL القائم لكل وضع فرز صريح. */
    private static String orderForSort(int sort) {
        switch (sort) {
            case SORT_PRIORITY:
                return "done ASC, priority DESC,"
                        + " (due_date IS NULL) ASC, due_date ASC,"
                        + " created_at DESC";
            case SORT_DATE:
                return "done ASC, (due_date IS NULL) ASC,"
                        + " due_date ASC, reminder_at ASC,"
                        + " priority DESC";
            case SORT_NEWEST:
                return "done ASC, created_at DESC";
            case SORT_MANUAL:
                return "done ASC, sort_order ASC," + " created_at DESC";
            default:
                return "done ASC, (due_date IS NULL) ASC,"
                        + " due_date ASC, priority DESC,"
                        + " created_at DESC";
        }
    }

    /**
     * إعادة ترتيب نتيجة «اليوم» بفرز صريح اختاره المستخدم بدل الترتيب الافتراضي، بنفس مفاتيح
     * orderForSort حتى لا يتغير معنى الفرز داخل اليوم.
     */
    private static void sortExplicit(final int sort, List<Task> tasks) {
        java.util.Collections.sort(
                tasks,
                new java.util.Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        int done = Boolean.compare(a.done, b.done);
                        if (done != 0) return done;
                        switch (sort) {
                            case SORT_PRIORITY:
                                {
                                    int priority = b.priority - a.priority;
                                    if (priority != 0) return priority;
                                    int due = compareDue(a, b);
                                    if (due != 0) return due;
                                    return Long.compare(b.createdAt, a.createdAt);
                                }
                            case SORT_DATE:
                                {
                                    int due = compareDue(a, b);
                                    if (due != 0) return due;
                                    int reminder = Long.compare(a.reminderAt, b.reminderAt);
                                    if (reminder != 0) return reminder;
                                    return b.priority - a.priority;
                                }
                            case SORT_NEWEST:
                                return Long.compare(b.createdAt, a.createdAt);
                            case SORT_MANUAL:
                                {
                                    int manual = Long.compare(a.sortOrder, b.sortOrder);
                                    if (manual != 0) return manual;
                                    return Long.compare(b.createdAt, a.createdAt);
                                }
                            default:
                                return 0;
                        }
                    }

                    private int compareDue(Task a, Task b) {
                        if (a.dueDate == null && b.dueDate == null) {
                            return 0;
                        }
                        if (a.dueDate == null) return 1;
                        if (b.dueDate == null) return -1;
                        return a.dueDate.compareTo(b.dueDate);
                    }
                });
    }

    public List<Task> query(int filter, String search, String today, String tomorrow) {
        return queryInternal(filter, search, today, tomorrow, null, SORT_SMART, false);
    }

    /**
     * استعلام القائمة الموحّد: «اليوم» و«القادمة» بتعريف TodayLogic (القادمة تستبعد مهام اليوم فلا
     * تظهر مهمة التذكير اليوم في الرقاقتين)، وبقية الفلاتر بشرطها القائم، وكل نتيجة موسومة بأسباب
     * «اليوم» لبطاقتها. extendedSearch يوسّع البحث للوسوم/التصنيف كما في الصيغة ذات الفرز.
     */
    private List<Task> queryInternal(
            int filter,
            String search,
            String today,
            String tomorrow,
            String category,
            int sort,
            boolean extendedSearch) {
        StringBuilder extra = new StringBuilder();
        List<String> extraArgs = new ArrayList<>();
        if (category != null && !category.isEmpty()) {
            extra.append("category=?");
            extraArgs.add(category);
        }
        if (search != null && !search.trim().isEmpty()) {
            if (extra.length() > 0) extra.append(" AND ");
            String like = "%" + search.trim() + "%";
            if (extendedSearch) {
                extra.append(
                        "(title LIKE ? OR notes LIKE ?"
                                + " OR tags LIKE ?"
                                + " OR category LIKE ?)");
                extraArgs.add(like);
                extraArgs.add(like);
                extraArgs.add(like);
                extraArgs.add(like);
            } else {
                extra.append("(title LIKE ? OR notes LIKE ?)");
                extraArgs.add(like);
                extraArgs.add(like);
            }
        }
        TodayAlerts alerts = loadTodayAlerts();
        String order = orderForSort(sort);
        if (filter == FILTER_TODAY) {
            // «اليوم» الصارم: مهام اليوم فقط مكتملة أو لا،
            // بلا متأخرات أمس (طلب المستخدم 0.6.59)
            StringBuilder whereToday = new StringBuilder("deleted=0");
            List<String> argsToday = new ArrayList<>();
            if (extra.length() > 0) {
                whereToday.append(" AND (").append(extra).append(')');
                argsToday.addAll(extraArgs);
            }
            Cursor c =
                    getReadableDatabase()
                            .query(
                                    "tasks",
                                    null,
                                    whereToday.toString(),
                                    argsToday.toArray(new String[0]),
                                    null,
                                    null,
                                    order);
            List<Task> selected = new ArrayList<>();
            TimeZone zone = TimeZone.getDefault();
            while (c.moveToNext()) {
                Task task = fromCursor(c);
                if (TodayLogic.isStrictToday(task, today, zone)) {
                    selected.add(task);
                }
            }
            c.close();
            annotateToday(selected, today, alerts);
            if (sort != SORT_SMART) {
                sortExplicit(sort, selected);
            }
            return selected;
        }
        StringBuilder where = new StringBuilder("deleted=0");
        List<String> args = new ArrayList<>();
        if (filter == FILTER_UPCOMING) {
            where.append(" AND done=0");
        } else if (filter == FILTER_DONE) {
            where.append(" AND done=1");
        }
        if (extra.length() > 0) {
            where.append(" AND (").append(extra).append(')');
            args.addAll(extraArgs);
        }
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                where.toString(),
                                args.toArray(new String[0]),
                                null,
                                null,
                                order);
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        if (filter == FILTER_UPCOMING) {
            List<Task> upcoming = new ArrayList<>();
            TimeZone zone = TimeZone.getDefault();
            for (Task task : out) {
                if (TodayLogic.isUpcoming(
                        task,
                        today,
                        zone,
                        TodayLogic.alertStateFor(
                                task, alerts.byUuid, alerts.defaultAdvanceMinutes))) {
                    upcoming.add(task);
                }
            }
            out = upcoming;
        }
        annotateToday(out, today, alerts);
        return out;
    }

    /**
     * يعيد: [المتبقية, المكتملة, مهام «اليوم»] حيث اليوم صارم (مهام اليوم فقط) فيطابق عدّاد
     * الترويسة رقاقة «اليوم» وعدّاد الدرج حرفياً.
     */
    public int[] counts(String today) {
        int[] result = new int[3];
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT "
                                        + "SUM(CASE WHEN done=0 THEN 1 ELSE 0 END), "
                                        + "SUM(CASE WHEN done=1 THEN 1 ELSE 0 END) "
                                        + "FROM tasks WHERE deleted=0",
                                null);
        if (c.moveToFirst()) {
            for (int i = 0; i < 2; i++) {
                result[i] = c.isNull(i) ? 0 : c.getInt(i);
            }
        }
        c.close();
        result[2] = strictTodayCount(today);
        return result;
    }

    /**
     * عدّادات القائمة الجانبية (0.6.27): اليوم بالتعريف الموحّد نفسه كفلتر «اليوم» حرفياً
     * (TodayLogic)، والوارد بنفس DrawerLogic.isInboxTask (مفتوحة بلا مشروع وبلا موعد)، والمشاريع
     * مفتوحة داخل مشروع، والتقويم مفتوحة لها موعد، والمهملات المحذوفة ناعماً كما TrashLogic. عدّاد
     * الفلاتر ليس من المهام فيُملأ في الواجهة من SmartFilters/AgentStore.
     */
    public DrawerLogic.Counts drawerCounts(String today) {
        DrawerLogic.Counts counts = new DrawerLogic.Counts();
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT SUM(CASE WHEN deleted=0 AND done=0 AND (project IS NULL OR"
                                    + " project='') AND (due_date IS NULL OR due_date='') THEN 1"
                                    + " ELSE 0 END), SUM(CASE WHEN deleted=0 AND done=0 AND project"
                                    + " IS NOT NULL AND project<>'' THEN 1 ELSE 0 END), SUM(CASE"
                                    + " WHEN deleted=0 AND done=0 AND due_date IS NOT NULL AND"
                                    + " due_date<>'' THEN 1 ELSE 0 END), SUM(CASE WHEN deleted=1"
                                    + " THEN 1 ELSE 0 END) FROM tasks",
                                null);
        if (c.moveToFirst()) {
            counts.inbox = c.isNull(0) ? 0 : c.getInt(0);
            counts.projects = c.isNull(1) ? 0 : c.getInt(1);
            counts.calendar = c.isNull(2) ? 0 : c.getInt(2);
            counts.trash = c.isNull(3) ? 0 : c.getInt(3);
        }
        c.close();
        // عدّاد درج «اليوم» موحّد مع رقاقة اليوم الصارمة
        // (مهام اليوم فقط، بلا متأخرات) بطلب المستخدم.
        counts.today = strictTodayCount(today);
        return counts;
    }

    // ---------- جلسات التركيز والإحصائيات (3.0) ----------

    /** يسجّل مرحلة تركيز منجزة (عمل فقط، لا استراحات) للإحصائيات. */
    public void recordFocusSession(
            String taskUuid, String taskTitle, int minutes, int phase, long endedAt, String day) {
        if (minutes <= 0) return;
        ContentValues v = new ContentValues();
        v.put("task_uuid", taskUuid);
        v.put("task_title", taskTitle == null ? "" : taskTitle);
        v.put("minutes", minutes);
        v.put("phase", phase);
        v.put("ended_at", endedAt);
        v.put("day", day);
        getWritableDatabase().insert("focus_sessions", null, v);
    }

    private int sumFocus(String where, String[] args) {
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT COALESCE(SUM(minutes),0) FROM focus_sessions WHERE "
                                        + where,
                                args);
        int total = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return total;
    }

    public int focusMinutesOn(String day) {
        return sumFocus("day=?", new String[] {day});
    }

    /** مجموع دقائق التركيز من يوم إلى يوم (شاملاً، yyyy-MM-dd). */
    public int focusMinutesBetween(String fromDay, String toDay) {
        return sumFocus("day>=? AND day<=?", new String[] {fromDay, toDay});
    }

    /** عدد جولات العمل المنجزة في يوم. */
    public int focusRoundsOn(String day) {
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT COUNT(*) FROM focus_sessions WHERE day=? AND phase=?",
                                new String[] {day, String.valueOf(PomodoroLogic.PHASE_WORK)});
        int total = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return total;
    }

    /** أحدث جلسات التركيز: كل عنصر [العنوان، الدقائق، اليوم]. */
    public List<String[]> recentFocusSessions(int limit) {
        List<String[]> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .query(
                                "focus_sessions",
                                new String[] {"task_title", "minutes", "day"},
                                null,
                                null,
                                null,
                                null,
                                "ended_at DESC",
                                String.valueOf(limit));
        while (c.moveToNext()) {
            out.add(
                    new String[] {
                        c.getString(0) == null ? "" : c.getString(0),
                        String.valueOf(c.getInt(1)),
                        c.getString(2)
                    });
        }
        c.close();
        return out;
    }

    /** مهام أُكملت من هذا الجهاز منذ بداية اليوم (epoch-ms). */
    public int completedSince(long sinceMs) {
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT COUNT(*) FROM tasks WHERE deleted=0 AND done=1 AND"
                                    + " completed_at>=?",
                                new String[] {String.valueOf(sinceMs)});
        int total = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return total;
    }

    /** المهام غير المحذوفة (للسياق والاختيار)، المفتوحة أولاً. */
    public List<Task> getVisibleTasks() {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                "deleted=0",
                                null,
                                null,
                                null,
                                "done ASC, (due_date IS NULL) ASC, due_date ASC, priority DESC,"
                                    + " created_at DESC");
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        annotateToday(
                out,
                TodayLogic.todayString(System.currentTimeMillis(), TimeZone.getDefault()),
                loadTodayAlerts());
        return out;
    }

    // ---------- 4.0: فرز/تصنيف/تقويم/تذكيرات/محادثة ----------

    public static final int SORT_SMART = 0;
    public static final int SORT_PRIORITY = 1;
    public static final int SORT_DATE = 2;
    public static final int SORT_NEWEST = 3;
    public static final int SORT_MANUAL = 4;

    /**
     * صيغة الفرز/التصنيف من الاستعلام الموحّد نفسه: «اليوم» بتعريف TodayLogic وترتيبه الافتراضي عند
     * الفرز الذكي، وفرز صريح آخر يبقى بمعناه داخلها.
     */
    public List<Task> query(
            int filter, String search, String today, String tomorrow, String category, int sort) {
        return queryInternal(filter, search, today, tomorrow, category, sort, true);
    }

    public List<String> categories() {
        List<String> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT DISTINCT category FROM tasks WHERE deleted=0 AND"
                                    + " category<>'' ORDER BY category",
                                null);
        while (c.moveToNext()) out.add(c.getString(0));
        c.close();
        return out;
    }

    public void setSortOrder(String uuid, long order) {
        ContentValues v = new ContentValues();
        v.put("sort_order", order);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("tasks", v, "uuid=?", new String[] {uuid});
    }

    /** مهام يوم محدد (غير محذوفة) للتقويم. */
    public List<Task> tasksForDay(String day) {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                "deleted=0 AND due_date=?",
                                new String[] {day},
                                null,
                                null,
                                "done ASC, priority DESC, created_at ASC");
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        return out;
    }

    /** عدد المهام المفتوحة لكل يوم في نطاق (للتقويم): خريطة يوم->عدد. */
    public java.util.Map<String, Integer> openCountsByDay(String fromDay, String toDay) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT due_date, COUNT(*) FROM tasks WHERE deleted=0 AND done=0 "
                                        + "AND due_date>=? AND due_date<=? GROUP BY due_date",
                                new String[] {fromDay, toDay});
        while (c.moveToNext()) out.put(c.getString(0), c.getInt(1));
        c.close();
        return out;
    }

    /** مهام مفتوحة لها تذكير مستقبلي (لجدولة المنبّهات). */
    public List<Task> tasksWithFutureReminders(long now) {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                "deleted=0 AND done=0 AND reminder_at>?",
                                new String[] {String.valueOf(now)},
                                null,
                                null,
                                "reminder_at ASC");
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        return out;
    }

    /**
     * مهام مفتوحة موعد تذكيرها مضى (مرشحو فوات التذكير 0.6.25): العتبة وسقف العمر والاستثناءات في
     * MissedReminderLogic.
     */
    public List<Task> tasksWithPastReminders(long now) {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "tasks",
                                null,
                                "deleted=0 AND done=0 AND reminder_at>0 AND reminder_at<?",
                                new String[] {String.valueOf(now)},
                                null,
                                null,
                                "reminder_at ASC");
        List<Task> out = new ArrayList<>();
        while (c.moveToNext()) out.add(fromCursor(c));
        c.close();
        return out;
    }

    /** استبدال كامل للمهام (استيراد نسخة احتياطية بوضع الاستبدال). */
    public void replaceAllTasks(List<Task> tasks) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("tasks", null, null);
            for (Task t : tasks) {
                if (t.uuid == null || t.uuid.isEmpty()) t.uuid = UUID.randomUUID().toString();
                db.insert("tasks", null, values(t));
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ---------- المحادثة ----------

    public void insertChat(ChatMessage m) {
        if (m.uuid == null || m.uuid.isEmpty()) m.uuid = UUID.randomUUID().toString();
        if (m.createdAt <= 0) m.createdAt = System.currentTimeMillis();
        ContentValues v = new ContentValues();
        v.put("uuid", m.uuid);
        v.put("provider", m.provider);
        v.put("role", m.role);
        v.put("text", m.text == null ? "" : m.text);
        v.put("created_at", m.createdAt);
        v.put("is_read", m.read ? 1 : 0);
        v.put("cancelled", m.cancelled ? 1 : 0);
        v.put("hidden", m.hidden ? 1 : 0);
        m.id =
                getWritableDatabase()
                        .insertWithOnConflict(
                                "chat_messages", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public List<ChatMessage> chatFor(String provider, int limit) {
        Cursor c =
                getReadableDatabase()
                        .query(
                                "chat_messages",
                                null,
                                "provider=?",
                                new String[] {provider},
                                null,
                                null,
                                "created_at DESC, id DESC",
                                String.valueOf(Math.max(1, limit)));
        List<ChatMessage> out = new ArrayList<>();
        while (c.moveToNext()) out.add(chatFromCursor(c));
        c.close();
        java.util.Collections.reverse(out);
        return out;
    }

    private ChatMessage chatFromCursor(Cursor c) {
        ChatMessage m = new ChatMessage();
        m.id = c.getLong(c.getColumnIndexOrThrow("id"));
        m.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        m.provider = c.getString(c.getColumnIndexOrThrow("provider"));
        m.role = c.getString(c.getColumnIndexOrThrow("role"));
        m.text = c.getString(c.getColumnIndexOrThrow("text"));
        m.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        m.read = optLong(c, "is_read") != 0;
        m.cancelled = optLong(c, "cancelled") != 0;
        m.hidden = optLong(c, "hidden") != 0;
        return m;
    }

    public void clearChat(String provider) {
        getWritableDatabase().delete("chat_messages", "provider=?", new String[] {provider});
    }

    public int unreadAssistantChat() {
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT COUNT(*) FROM chat_messages WHERE provider='claude' AND"
                                    + " role='assistant' AND is_read=0",
                                null);
        int n = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return n;
    }

    public void markAssistantChatRead() {
        ContentValues v = new ContentValues();
        v.put("is_read", 1);
        getWritableDatabase().update("chat_messages", v, "provider='claude' AND is_read=0", null);
    }

    /** يدمج رسائل مساعدي واردة من ملف المزامنة (اتحاد)؛ يعيد عدد الجديد. */
    public int mergeAssistantChat(List<ChatMessage> incoming) {
        return mergeAssistantChat(incoming, null);
    }

    /**
     * 6.3: دمج محادثة + إلغاءاتها. الرسائل الجديدة تُدخل، والقائمة cancelledIds تعلّم رسائلها
     * cancelled حتى لو كانت موجودة محلياً أصلاً (إلغاء من جهاز/ملف آخر). الإخفاء المحلي لا يُمسّ
     * أبداً. يعيد عدد الرسائل الجديدة فعلاً.
     */
    public int mergeAssistantChat(
            List<ChatMessage> incoming, java.util.Collection<String> cancelledIds) {
        int added = 0;
        if (incoming != null)
            for (ChatMessage m : incoming) {
                m.provider = "claude";
                if (cancelledIds != null && m.uuid != null && cancelledIds.contains(m.uuid)) {
                    m.cancelled = true;
                }
                long before = m.id;
                insertChat(m);
                if (m.id > 0 && m.id != before) added++;
            }
        if (cancelledIds != null)
            for (String uuid : cancelledIds) {
                markChatCancelled(uuid);
            }
        return added;
    }

    /** تعليم رسالة بأن طلب ردها أُلغي (لا يحذفها ولا يخفيها). */
    public void markChatCancelled(String uuid) {
        if (uuid == null || uuid.isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("cancelled", 1);
        getWritableDatabase().update("chat_messages", v, "uuid=?", new String[] {uuid});
    }

    /** إخفاء رد وصل قبل وصول الإلغاء — محلياً فقط، يبقى في الملف. */
    public void hideChatMessage(String uuid) {
        if (uuid == null || uuid.isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("hidden", 1);
        getWritableDatabase().update("chat_messages", v, "uuid=?", new String[] {uuid});
    }

    /** معرّفات رسائل مساعدي الملغاة محلياً (لتصدير chat_cancelled). */
    public java.util.List<String> cancelledChatIds() {
        java.util.List<String> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .query(
                                "chat_messages",
                                new String[] {"uuid"},
                                "provider='claude' AND cancelled=1",
                                null,
                                null,
                                null,
                                "created_at ASC, id ASC");
        while (c.moveToNext()) {
            String uuid = c.getString(0);
            if (uuid != null && !uuid.isEmpty()) out.add(uuid);
        }
        c.close();
        return out;
    }

    // ---------- 5.0: عادات ومشاريع ومرفقات ----------

    public static class Habit {
        public long id;
        public String uuid;
        public String title;
        public long createdAt;
        public boolean archived;
    }

    public Habit addHabit(String title) {
        Habit h = new Habit();
        h.uuid = UUID.randomUUID().toString();
        h.title = title == null ? "" : title.trim();
        h.createdAt = System.currentTimeMillis();
        ContentValues v = new ContentValues();
        v.put("uuid", h.uuid);
        v.put("title", h.title);
        v.put("created_at", h.createdAt);
        v.put("archived", 0);
        h.id = getWritableDatabase().insert("habits", null, v);
        return h;
    }

    public List<Habit> habits() {
        List<Habit> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .query("habits", null, "archived=0", null, null, null, "created_at ASC");
        while (c.moveToNext()) {
            Habit h = new Habit();
            h.id = c.getLong(c.getColumnIndexOrThrow("id"));
            h.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
            h.title = c.getString(c.getColumnIndexOrThrow("title"));
            h.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
            h.archived = optLong(c, "archived") != 0;
            out.add(h);
        }
        c.close();
        return out;
    }

    public void archiveHabit(String uuid) {
        ContentValues v = new ContentValues();
        v.put("archived", 1);
        getWritableDatabase().update("habits", v, "uuid=?", new String[] {uuid});
    }

    public void setHabitDone(String habitUuid, String day, boolean done) {
        SQLiteDatabase db = getWritableDatabase();
        if (done) {
            ContentValues v = new ContentValues();
            v.put("habit_uuid", habitUuid);
            v.put("day", day);
            v.put("done", 1);
            db.insertWithOnConflict("habit_logs", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        } else {
            db.delete("habit_logs", "habit_uuid=? AND day=?", new String[] {habitUuid, day});
        }
    }

    public java.util.Set<String> habitDoneDays(String habitUuid) {
        java.util.Set<String> out = new java.util.HashSet<>();
        Cursor c =
                getReadableDatabase()
                        .query(
                                "habit_logs",
                                new String[] {"day"},
                                "habit_uuid=? AND done=1",
                                new String[] {habitUuid},
                                null,
                                null,
                                null);
        while (c.moveToNext()) out.add(c.getString(0));
        c.close();
        return out;
    }

    public List<String> projects() {
        List<String> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT DISTINCT project FROM tasks WHERE deleted=0 AND project<>''"
                                    + " ORDER BY project",
                                null);
        while (c.moveToNext()) out.add(c.getString(0));
        c.close();
        return out;
    }

    public static class Attachment {
        public long id;
        public String taskUuid;
        public String name;
        public String mime;
        public String localPath;
        public String uri;
        public long createdAt;
    }

    public Attachment addAttachment(
            String taskUuid, String name, String mime, String localPath, String uri) {
        Attachment a = new Attachment();
        a.taskUuid = taskUuid;
        a.name = name == null ? "مرفق" : name;
        a.mime = mime == null ? "" : mime;
        a.localPath = localPath == null ? "" : localPath;
        a.uri = uri == null ? "" : uri;
        a.createdAt = System.currentTimeMillis();
        ContentValues v = new ContentValues();
        v.put("task_uuid", a.taskUuid);
        v.put("name", a.name);
        v.put("mime", a.mime);
        v.put("local_path", a.localPath);
        v.put("uri", a.uri);
        v.put("created_at", a.createdAt);
        a.id = getWritableDatabase().insert("attachments", null, v);
        refreshAttachmentNames(taskUuid);
        return a;
    }

    public List<Attachment> attachmentsFor(String taskUuid) {
        List<Attachment> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .query(
                                "attachments",
                                null,
                                "task_uuid=?",
                                new String[] {taskUuid},
                                null,
                                null,
                                "created_at ASC");
        while (c.moveToNext()) {
            Attachment a = new Attachment();
            a.id = c.getLong(c.getColumnIndexOrThrow("id"));
            a.taskUuid = c.getString(c.getColumnIndexOrThrow("task_uuid"));
            a.name = c.getString(c.getColumnIndexOrThrow("name"));
            a.mime = optString(c, "mime", "");
            a.localPath = optString(c, "local_path", "");
            a.uri = optString(c, "uri", "");
            a.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
            out.add(a);
        }
        c.close();
        return out;
    }

    /**
     * مرفقات عدة مهام باستعلام واحد لبلاطات البطاقات (0.6.34) بدل استعلام لكل بطاقة عند كل تحديث
     * قائمة. المفاتيح uuid المهمة، والقيم بترتيب الإنشاء.
     */
    public Map<String, List<Attachment>> attachmentsForTasks(List<String> taskUuids) {
        Map<String, List<Attachment>> out = new HashMap<>();
        if (taskUuids == null || taskUuids.isEmpty()) return out;
        StringBuilder placeholders = new StringBuilder();
        List<String> args = new ArrayList<>();
        for (String uuid : taskUuids) {
            if (uuid == null || uuid.isEmpty() || out.containsKey(uuid)) {
                continue;
            }
            out.put(uuid, new ArrayList<Attachment>());
            if (placeholders.length() > 0) placeholders.append(',');
            placeholders.append('?');
            args.add(uuid);
        }
        if (args.isEmpty()) return out;
        Cursor c =
                getReadableDatabase()
                        .query(
                                "attachments",
                                null,
                                "task_uuid IN (" + placeholders + ")",
                                args.toArray(new String[0]),
                                null,
                                null,
                                "created_at ASC, id ASC");
        while (c.moveToNext()) {
            Attachment a = new Attachment();
            a.id = c.getLong(c.getColumnIndexOrThrow("id"));
            a.taskUuid = c.getString(c.getColumnIndexOrThrow("task_uuid"));
            a.name = c.getString(c.getColumnIndexOrThrow("name"));
            a.mime = optString(c, "mime", "");
            a.localPath = optString(c, "local_path", "");
            a.uri = optString(c, "uri", "");
            a.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
            List<Attachment> list = out.get(a.taskUuid);
            if (list != null) list.add(a);
        }
        c.close();
        return out;
    }

    /**
     * إعادة مرفق محذوف كما كان (تراجع 0.6.34): نفس الحقول ووقت الإنشاء فيعود لموضعه في الترتيب،
     * بمعرّف صف جديد. الملف المحلي مسؤولية المستدعي.
     */
    public Attachment restoreAttachment(Attachment deleted) {
        Attachment a = new Attachment();
        a.taskUuid = deleted.taskUuid;
        a.name = deleted.name == null ? "مرفق" : deleted.name;
        a.mime = deleted.mime == null ? "" : deleted.mime;
        a.localPath = deleted.localPath == null ? "" : deleted.localPath;
        a.uri = deleted.uri == null ? "" : deleted.uri;
        a.createdAt = deleted.createdAt > 0 ? deleted.createdAt : System.currentTimeMillis();
        ContentValues v = new ContentValues();
        v.put("task_uuid", a.taskUuid);
        v.put("name", a.name);
        v.put("mime", a.mime);
        v.put("local_path", a.localPath);
        v.put("uri", a.uri);
        v.put("created_at", a.createdAt);
        a.id = getWritableDatabase().insert("attachments", null, v);
        refreshAttachmentNames(a.taskUuid);
        return a;
    }

    public void deleteAttachment(long id, String taskUuid) {
        getWritableDatabase().delete("attachments", "id=?", new String[] {String.valueOf(id)});
        refreshAttachmentNames(taskUuid);
    }

    /**
     * نقل صفوف مرفقات مهمة إلى أخرى عند دمج مكررات (الملفات المحلية تبقى مرتبطة بالباقية بدل أن
     * تصبح يتيمة). يعيد معرّفات الصفوف المنقولة ليستطيع التراجع إعادتها. لا يحدّث attachment_names:
     * المستدعي يضع اتحاد الأسماء (يشمل أسماء واردة بالمزامنة بلا صفوف محلية) حتى لا يمحوها تحديث من
     * الصفوف وحدها.
     */
    public List<Long> moveAttachments(String fromUuid, String toUuid) {
        List<Long> ids = new ArrayList<>();
        if (fromUuid == null || toUuid == null || fromUuid.equals(toUuid)) {
            return ids;
        }
        for (Attachment a : attachmentsFor(fromUuid)) ids.add(a.id);
        moveAttachmentsByIds(ids, toUuid);
        return ids;
    }

    public void moveAttachmentsByIds(List<Long> ids, String toUuid) {
        if (ids == null || ids.isEmpty() || toUuid == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("task_uuid", toUuid);
        for (Long id : ids) {
            if (id != null) {
                db.update("attachments", v, "id=?", new String[] {String.valueOf(id)});
            }
        }
    }

    /** أسماء المرفقات الوصفية فقط تدخل المزامنة؛ الملفات نفسها محلية. */
    private void refreshAttachmentNames(String taskUuid) {
        StringBuilder sb = new StringBuilder();
        for (Attachment a : attachmentsFor(taskUuid)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(a.name);
        }
        ContentValues v = new ContentValues();
        v.put("attachment_names", sb.toString());
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("tasks", v, "uuid=?", new String[] {taskUuid});
    }

    /** جلسات تركيز خام للإحصائيات الأعمق: [ended_at, minutes]. */
    public List<long[]> focusSessionsRaw() {
        List<long[]> out = new ArrayList<>();
        Cursor c =
                getReadableDatabase()
                        .query(
                                "focus_sessions",
                                new String[] {"ended_at", "minutes"},
                                null,
                                null,
                                null,
                                null,
                                "ended_at ASC");
        while (c.moveToNext()) out.add(new long[] {c.getLong(0), c.getInt(1)});
        c.close();
        return out;
    }
}
