#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
اختبار ترحيل قاعدة بيانات «مهامي» الحقيقي (6.13-beta).

يبني قواعد SQLite بصيغ كل إصدار سابق ممكن (DB v1..v6 كما توثقها
تعليقات TaskDb.onUpgrade) مع بيانات غنية، ثم يطبّق عبارات SQL
المستخرجة حرفياً من TaskDb.java الحالي بترتيب onUpgrade وشروطه،
ويتحقق: لا فقدان لأي قيمة سابقة، uuid تُستكمل في v1، القيم
الافتراضية للأعمدة الجديدة، المخطط النهائي يطابق تثبيتاً جديداً
(onCreate)، وسلامة القاعدة (integrity_check).

حدّ صريح: هذا تنفيذ SQLite حقيقي لعبارات الترحيل، لكنه ليس
تشغيل SQLiteOpenHelper على جهاز أندرويد؛ منطق الشروط/الترتيب
مُحاكى هنا ويُحرس بتأكيدات على نص المصدر (العتبات وترتيبها،
غياب DROP/DELETE، غياب لمس SharedPreferences) حتى يفشل الاختبار
بصوت عالٍ إن تغيّر الترحيل دون تحديث هذا الملف.
التشغيل: python3 tests/db_migration_test.py
"""
import os
import re
import sqlite3
import sys
import time
import uuid as uuidlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TASKDB = os.path.join(ROOT, "app/src/io/github/asaso/mahami/TaskDb.java")

passed = 0


def check(cond, name):
    global passed
    if not cond:
        raise AssertionError("فشل: " + name)
    passed += 1
    print("✓ " + name)


# ---------- استخراج SQL من مصدر TaskDb.java ----------

def java_string_sequences(source):
    """سلاسل نصوص Java متصلة بـ + مجمّعة، بترتيب ظهورها."""
    literal = r'"((?:\\.|[^"\\])*)"'
    pattern = re.compile(literal + r'(?:\s*\+\s*' + literal + r')*')
    out = []
    for m in pattern.finditer(source):
        parts = re.findall(literal, m.group(0))
        out.append("".join(unescape(p) for p in parts))
    return out


def unescape(s):
    def repl(m):
        esc = m.group(1)
        return {"n": "\n", "t": "\t", "r": "\r", '"': '"',
                "\\": "\\", "'": "'"}.get(esc, esc)
    s = re.sub(r"\\u([0-9a-fA-F]{4})",
               lambda m: chr(int(m.group(1), 16)), s)
    return re.sub(r"\\(.)", repl, s)


def norm(sql):
    return re.sub(r"\s+", " ", sql).strip()


with open(TASKDB, encoding="utf-8") as f:
    SOURCE = f.read()

SQL = [norm(s) for s in java_string_sequences(SOURCE)
       if norm(s).upper().startswith(("CREATE ", "ALTER "))]


def find_sql(fragment):
    hits = [s for s in SQL if fragment in s]
    assert hits, "عبارة SQL غير موجودة في TaskDb.java: " + fragment
    return hits[0]


def alters(fragment):
    return find_sql("ALTER TABLE " + fragment)


# حراس على بنية الترحيل نفسها حتى لا تنحرف المحاكاة صامتاً
check("DB_VERSION = 7" in SOURCE, "DB_VERSION is 7")
thresholds = [int(n) for n in
              re.findall(r"if \(oldVersion < (\d+)\)", SOURCE)]
check(thresholds == [2, 4, 3, 5, 7, 6],
      "onUpgrade thresholds/order unchanged: %s" % thresholds)
upgrade_body = SOURCE[SOURCE.index("public void onUpgrade"):]
upgrade_body = upgrade_body[:upgrade_body.index("private static void createV5")]
check("DROP TABLE" not in upgrade_body.upper()
      and "DELETE FROM" not in upgrade_body.upper(),
      "onUpgrade has no DROP/DELETE (non-destructive)")
check("SharedPreferences" not in SOURCE and "AppPrefs" not in SOURCE,
      "migration never touches settings/prefs")
check("repairMissingIdentity" in SOURCE,
      "identity repair still present for post-migration safety")

CREATE_TASKS = find_sql("CREATE TABLE tasks")
IDX_UUID = find_sql("CREATE UNIQUE INDEX idx_tasks_uuid")
CREATE_CHAT = find_sql("CREATE TABLE IF NOT EXISTS chat_messages")
IDX_CHAT_UUID = find_sql("idx_chat_uuid")
IDX_CHAT_PROVIDER = find_sql("idx_chat_provider")
CREATE_FOCUS = find_sql("CREATE TABLE IF NOT EXISTS focus_sessions")
IDX_FOCUS = find_sql("idx_focus_day")
CREATE_HABITS = find_sql("CREATE TABLE IF NOT EXISTS habits")
IDX_HABITS = find_sql("idx_habits_uuid")
CREATE_HABIT_LOGS = find_sql("CREATE TABLE IF NOT EXISTS habit_logs")
CREATE_ATTACH = find_sql("CREATE TABLE IF NOT EXISTS attachments")
IDX_ATTACH = find_sql("idx_attach_task")

ALTER_V2 = [alters("tasks ADD COLUMN uuid"),
            alters("tasks ADD COLUMN deleted"),
            alters("tasks ADD COLUMN focus_minutes"),
            alters("tasks ADD COLUMN updated_at")]
ALTER_V4 = [alters("tasks ADD COLUMN reminder_at"),
            alters("tasks ADD COLUMN recurrence "),
            alters("tasks ADD COLUMN recurrence_interval"),
            alters("tasks ADD COLUMN category"),
            alters("tasks ADD COLUMN tags"),
            alters("tasks ADD COLUMN subtasks"),
            alters("tasks ADD COLUMN sort_order")]
ALTER_V3 = [alters("tasks ADD COLUMN completed_at")]
ALTER_V5 = [alters("tasks ADD COLUMN project"),
            alters("tasks ADD COLUMN attachment_names")]
ALTER_V6 = [alters("chat_messages ADD COLUMN cancelled"),
            alters("chat_messages ADD COLUMN hidden")]
ALTER_V7 = [alters("tasks ADD COLUMN reminder_advance_minutes")]
check(len(ALTER_V2) == 4 and len(ALTER_V4) == 7 and len(ALTER_V6) == 2
      and len(ALTER_V7) == 1,
      "all migration ALTER statements extracted from source")


def create_chat(db):
    for sql in (CREATE_CHAT, IDX_CHAT_UUID, IDX_CHAT_PROVIDER):
        db.execute(sql)


def create_focus(db):
    db.execute(CREATE_FOCUS)
    db.execute(IDX_FOCUS)


def create_v5(db):
    for sql in (CREATE_HABITS, IDX_HABITS, CREATE_HABIT_LOGS,
                CREATE_ATTACH, IDX_ATTACH):
        db.execute(sql)


def migrate(db, old_version):
    """محاكاة onUpgrade بنفس الشروط والترتيب وtry/catch الموثقة."""
    now_ms = int(time.time() * 1000)
    if old_version < 2:
        for sql in ALTER_V2:  # بلا try في Java: يجب أن تنجح كلها
            db.execute(sql)
        rows = db.execute(
            "SELECT id, created_at FROM tasks").fetchall()
        for row_id, created in rows:
            db.execute(
                "UPDATE tasks SET uuid=?, updated_at=? WHERE id=?",
                (str(uuidlib.uuid4()),
                 created if created and created > 0 else now_ms, row_id))
        db.execute(IDX_UUID)
    if old_version < 4:
        for sql in ALTER_V4:
            try:
                db.execute(sql)
            except sqlite3.OperationalError:
                pass  # عمود موجود (كما في Java)
        create_chat(db)
    if old_version < 3:
        try:
            db.execute(ALTER_V3[0])
        except sqlite3.OperationalError:
            pass
        create_focus(db)
    if old_version < 5:
        for sql in ALTER_V5:
            try:
                db.execute(sql)
            except sqlite3.OperationalError:
                pass
        create_v5(db)
    if old_version < 7:
        for sql in ALTER_V7:
            try:
                db.execute(sql)
            except sqlite3.OperationalError:
                pass
    if old_version < 6:
        create_chat(db)
        for sql in ALTER_V6:
            try:
                db.execute(sql)
            except sqlite3.OperationalError:
                pass
    db.execute("PRAGMA user_version=7")  # يضعه SQLiteOpenHelper
    db.commit()


# ---------- قواعد بصيغ الإصدارات السابقة ----------

# مخططات تاريخية كما توثقها تعليقات onUpgrade (v1 الأساس، وكل
# إصدار يضيف ما يذكره تعليقه؛ chat قبل v6 بلا cancelled/hidden).
TASKS_V1 = ("CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT,"
            "title TEXT NOT NULL,notes TEXT,"
            "priority INTEGER NOT NULL DEFAULT 1,due_date TEXT,"
            "done INTEGER NOT NULL DEFAULT 0,"
            "created_at INTEGER NOT NULL)")
CHAT_OLD = ("CREATE TABLE chat_messages ("
            "id INTEGER PRIMARY KEY AUTOINCREMENT,uuid TEXT NOT NULL,"
            "provider TEXT NOT NULL,role TEXT NOT NULL,"
            "text TEXT NOT NULL,created_at INTEGER NOT NULL,"
            "is_read INTEGER NOT NULL DEFAULT 1)")

NOW = 1797600000000
DAY = 24 * 3600 * 1000


def build_old_db(version, seed=True):
    db = sqlite3.connect(":memory:")
    db.execute(TASKS_V1)
    if version >= 2:
        for sql in ALTER_V2:
            db.execute(sql)
        db.execute(IDX_UUID)
    if version >= 3:
        db.execute(ALTER_V3[0])
        create_focus(db)
    if version >= 4:
        for sql in ALTER_V4:
            db.execute(sql)
        db.execute(CHAT_OLD)
        db.execute(IDX_CHAT_UUID)
        db.execute(IDX_CHAT_PROVIDER)
    if version >= 5:
        for sql in ALTER_V5:
            db.execute(sql)
        create_v5(db)
    if version >= 6:
        for sql in ALTER_V6:
            db.execute(sql)
    db.execute("PRAGMA user_version=%d" % version)
    if seed:
        seed_db(db, version)
    db.commit()
    return db


def seed_db(db, version):
    # مهمتان: غنية + حدّية (notes/due فارغة، created_at=0 في v1)
    cols = ["title", "notes", "priority", "due_date", "done", "created_at"]
    vals = ["مذاكرة \"رياضيات\" 😀", "ملاحظة\nبسطرين", 2,
            "2026-12-25", 1, NOW - 10 * DAY]
    if version >= 2:
        cols += ["uuid", "deleted", "focus_minutes", "updated_at"]
        vals += ["uuid-rich", 0, 135, NOW - DAY]
    if version >= 3:
        cols += ["completed_at"]
        vals += [NOW - DAY - 5000]
    if version >= 4:
        cols += ["reminder_at", "recurrence", "recurrence_interval",
                 "category", "tags", "subtasks", "sort_order"]
        vals += [NOW + DAY, "weekly", 2, "دراسة", "امتحان,عاجل",
                 '[{"id":"s1","title":"فصل ١","done":true}]', -7]
    if version >= 5:
        cols += ["project", "attachment_names"]
        vals += ["جامعة", "ملخص.pdf, تمارين.pdf"]
    db.execute("INSERT INTO tasks (%s) VALUES (%s)"
               % (",".join(cols), ",".join("?" * len(vals))), vals)

    cols2 = ["title", "notes", "priority", "due_date", "done", "created_at"]
    vals2 = ["مهمة حدّية", None, 0, None, 0,
             0 if version == 1 else NOW - 3 * DAY]
    if version >= 2:
        cols2 += ["uuid", "deleted", "focus_minutes", "updated_at"]
        vals2 += ["uuid-tomb", 1, 20, NOW - 2 * DAY]  # tombstone
    db.execute("INSERT INTO tasks (%s) VALUES (%s)"
               % (",".join(cols2), ",".join("?" * len(vals2))), vals2)

    if version >= 3:
        db.execute("INSERT INTO focus_sessions"
                   "(task_uuid,task_title,minutes,phase,ended_at,day)"
                   " VALUES (?,?,?,?,?,?)",
                   ("uuid-rich", "مذاكرة", 50, 0, NOW - DAY, "2026-12-17"))
    if version >= 4:
        db.execute("INSERT INTO chat_messages"
                   "(uuid,provider,role,text,created_at,is_read)"
                   " VALUES (?,?,?,?,?,?)",
                   ("chat-1", "claude", "user", "سؤال قديم", NOW - DAY, 0))
        db.execute("INSERT INTO chat_messages"
                   "(uuid,provider,role,text,created_at,is_read)"
                   " VALUES (?,?,?,?,?,?)",
                   ("chat-2", "gemini", "assistant", "جواب", NOW - DAY, 1))
    if version >= 5:
        db.execute("INSERT INTO habits(uuid,title,created_at,archived)"
                   " VALUES (?,?,?,?)",
                   ("habit-1", "قراءة", NOW - 30 * DAY, 0))
        db.execute("INSERT INTO habit_logs(habit_uuid,day,done)"
                   " VALUES (?,?,?)", ("habit-1", "2026-12-17", 1))
        db.execute("INSERT INTO attachments"
                   "(task_uuid,name,mime,local_path,uri,created_at)"
                   " VALUES (?,?,?,?,?,?)",
                   ("uuid-rich", "ملخص.pdf", "application/pdf",
                    "/local/ملخص.pdf", "", NOW - DAY))


def snapshot(db):
    snap = {}
    tables = [r[0] for r in db.execute(
        "SELECT name FROM sqlite_master WHERE type='table'"
        " AND name NOT LIKE 'sqlite_%'")]
    for table in tables:
        cur = db.execute("SELECT * FROM %s" % table)
        names = [d[0] for d in cur.description]
        snap[table] = (names, cur.fetchall())
    return snap


def schema(db):
    out = {}
    for (table,) in db.execute(
            "SELECT name FROM sqlite_master WHERE type='table'"
            " AND name NOT LIKE 'sqlite_%'"):
        out[table] = {(r[1], r[2].upper()) for r in
                      db.execute("PRAGMA table_info(%s)" % table)}
    indexes = {r[0] for r in db.execute(
        "SELECT name FROM sqlite_master WHERE type='index'"
        " AND name NOT LIKE 'sqlite_%'")}
    return out, indexes


def fresh_db():
    db = sqlite3.connect(":memory:")
    db.execute(CREATE_TASKS)
    db.execute(IDX_UUID)
    create_focus(db)
    create_chat(db)
    create_v5(db)
    db.execute("PRAGMA user_version=7")
    db.commit()
    return db


FRESH_SCHEMA, FRESH_INDEXES = schema(fresh_db())


def verify_migration(version, seed=True):
    label = "v%d%s" % (version, "" if seed else " empty")
    db = build_old_db(version, seed)
    before = snapshot(db)
    migrate(db, version)

    check(db.execute("PRAGMA integrity_check").fetchone()[0] == "ok",
          "%s: integrity_check ok" % label)
    check(db.execute("PRAGMA user_version").fetchone()[0] == 7,
          "%s: user_version -> 7" % label)

    # كل قيمة سابقة بقيت حرفياً (أعمدة قديمة من كل جدول/صف)
    preserved = True
    for table, (names, rows) in before.items():
        cur = db.execute("SELECT %s FROM %s"
                         % (",".join(names), table))
        if cur.fetchall() != rows:
            preserved = False
    check(preserved, "%s: every pre-existing value preserved" % label)

    tables, indexes = schema(db)
    check(tables == FRESH_SCHEMA,
          "%s: final schema matches fresh install" % label)
    check(indexes == FRESH_INDEXES,
          "%s: final indexes match fresh install" % label)

    if seed:
        count = db.execute("SELECT COUNT(*) FROM tasks").fetchone()[0]
        check(count == 2, "%s: task count preserved" % label)
        uuids = [r[0] for r in db.execute("SELECT uuid FROM tasks")]
        check(all(u and u.strip() for u in uuids)
              and len(set(uuids)) == 2,
              "%s: uuids present and unique" % label)
        if version == 1:
            row = db.execute(
                "SELECT updated_at, created_at FROM tasks"
                " WHERE title LIKE 'مذاكرة%'").fetchone()
            check(row[0] == row[1] and row[0] > 0,
                  "v1: updated_at backfilled from created_at")
            zero = db.execute(
                "SELECT updated_at FROM tasks WHERE created_at=0"
            ).fetchone()
            check(zero[0] > 0,
                  "v1: created_at=0 task gets positive updated_at")
            defaults = db.execute(
                "SELECT recurrence, category, project, deleted,"
                " focus_minutes FROM tasks WHERE title LIKE 'مذاكرة%'"
            ).fetchone()
            check(defaults == ("none", "", "", 0, 0),
                  "v1: new columns get safe defaults")
        if version >= 4:
            chat = db.execute(
                "SELECT cancelled, hidden, text FROM chat_messages"
                " ORDER BY id").fetchall()
            check(len(chat) == 2 and chat[0][0] == 0
                  and chat[0][1] == 0 and chat[0][2] == "سؤال قديم",
                  "%s: chat preserved, cancelled/hidden default 0"
                  % label)
        adv = [r[0] for r in db.execute(
            "SELECT reminder_advance_minutes FROM tasks")]
        check(adv == [-1, -1],
              "%s: reminder_advance_minutes defaults to -1 (general)" % label)
        if version >= 5:
            check(db.execute("SELECT COUNT(*) FROM habits").fetchone()[0] == 1
                  and db.execute(
                      "SELECT COUNT(*) FROM habit_logs").fetchone()[0] == 1
                  and db.execute(
                      "SELECT COUNT(*) FROM attachments").fetchone()[0] == 1,
                  "v5: habits/logs/attachments preserved")
    db.close()


def main():
    for version in (1, 2, 3, 4, 5, 6):
        verify_migration(version, seed=True)
    verify_migration(1, seed=False)
    verify_migration(6, seed=False)

    # تثبيت جديد: إدراج مهمة بكل الأعمدة وقراءتها
    db = fresh_db()
    db.execute(
        "INSERT INTO tasks(uuid,title,notes,priority,due_date,done,"
        "deleted,focus_minutes,created_at,updated_at,completed_at,"
        "reminder_at,recurrence,recurrence_interval,category,tags,"
        "subtasks,sort_order,project,attachment_names)"
        " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        ("u1", "جديدة", "ن", 2, "2026-12-25", 0, 0, 10, NOW, NOW, 0,
         NOW + DAY, "daily", 1, "دراسة", "وسم", "[]", 3, "جامعة",
         "a.pdf"))
    row = db.execute("SELECT title, project, attachment_names"
                     " FROM tasks WHERE uuid='u1'").fetchone()
    check(row == ("جديدة", "جامعة", "a.pdf"),
          "fresh install: full-column insert/read")
    # فهرس uuid الفريد يمنع صفين بنفس الهوية فعلاً
    dup_rejected = False
    try:
        db.execute("INSERT INTO tasks(uuid,title,created_at)"
                   " VALUES ('u1','مكررة',?)", (NOW,))
    except sqlite3.IntegrityError:
        dup_rejected = True
    check(dup_rejected, "fresh install: unique uuid index enforced")
    db.close()

    print("db_migration_test: %d passed" % passed)
    return 0


if __name__ == "__main__":
    sys.exit(main())
