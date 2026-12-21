package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * منطق نقي لتنبيه فوات التذكير (0.6.25): متى يُعدّ تذكير لم يصل «فائتاً» يستحق العرض على المستخدم،
 * ومتى هو مجرد تأخر بسيط طبيعي (توفير طاقة/منبّه غير دقيق)، ومنع التكرار بعد التجاهل أو إعادة
 * الجدولة، وحساب موعدي إعادة الجدولة. بلا اعتماد على Android حتى يُختبر على JVM؛ التخزين والكشف
 * والإشعار والبطاقة في MissedReminders وMainActivity.
 *
 * <p>عتبة الفوات: 15 دقيقة. تأخر ≤ 15 دقيقة طبيعي مع المنبّه غير الدقيق وتوفير الطاقة فلا يُعرض
 * كفوات (وإن وصل المنبّه متأخراً ضمنها ظهر إشعاره المعتاد). تجاوزها دون تسليم يعني غالباً إيقاف
 * هاتف أو قمع طاقة شديد أو تأخر منبّه حقيقي فيُعرض. سقف العمر 7 أيام: أقدم من ذلك لا يُبعث كفائت
 * (استيراد/مزامنة قديمة لا تُغرق المستخدم)؛ يبقى موعده الماضي في المهمة كما هو.
 *
 * <p>هوية الفائت مفتاح «uuid@reminderAt»: تغيير الموعد (غفوة/ إعادة جدولة/تعديل) هوية جديدة، فتجاهل
 * موعد لا يحجب موعداً آخر لنفس المهمة، وإكمال المهمة أو حذفها يُسقطها من الكشف.
 */
public final class MissedReminderLogic {
    private MissedReminderLogic() {}

    /** عتبة الفوات: تأخر أكثر من 15 دقيقة دون تسليم = فائت. */
    public static final long MISSED_THRESHOLD_MS = 15L * 60L * 1000L;

    /** أقدم فوات يُعرض: 7 أيام؛ الأقدم يُترك صامتاً. */
    public static final long MAX_MISSED_AGE_MS = 7L * 24L * 60L * 60L * 1000L;

    /** احتفاظ بسجلات التسليم/التجاهل/الإشعار: 30 يوماً ثم تنقية. */
    public static final long RETENTION_MS = 30L * 24L * 60L * 60L * 1000L;

    /** ساعة صباح الغد لإعادة الجدولة (09:00 محلياً). */
    public static final int TOMORROW_MORNING_HOUR = 9;

    // تصنيف موعد تذكير بالنسبة للآن
    public static final int CLASS_NONE = 0; // لا تذكير/مكتملة/محذوفة
    public static final int CLASS_FUTURE = 1; // لم يحن بعد
    public static final int CLASS_LATE_NORMAL = 2; // تأخر بسيط طبيعي
    public static final int CLASS_MISSED = 3; // فوات حقيقي
    public static final int CLASS_STALE = 4; // أقدم من سقف العرض

    /** مفتاح هوية تذكير بعينه: المهمة وموعدها الأصلي. */
    public static String key(String uuid, long reminderAt) {
        if (uuid == null || uuid.isEmpty() || reminderAt <= 0) return null;
        return uuid + "@" + reminderAt;
    }

    /** uuid من مفتاح، أو null إن كان المفتاح تالفاً. */
    public static String keyUuid(String key) {
        if (key == null) return null;
        int at = key.lastIndexOf('@');
        if (at <= 0 || at == key.length() - 1) return null;
        return key.substring(0, at);
    }

    /** الموعد الأصلي من مفتاح، أو 0 إن كان المفتاح تالفاً. */
    public static long keyReminderAt(String key) {
        if (key == null) return 0;
        int at = key.lastIndexOf('@');
        if (at <= 0 || at == key.length() - 1) return 0;
        try {
            long value = Long.parseLong(key.substring(at + 1));
            return value > 0 ? value : 0;
        } catch (NumberFormatException bad) {
            return 0;
        }
    }

    public static boolean isValidKey(String key) {
        return keyUuid(key) != null && keyReminderAt(key) > 0;
    }

    /**
     * تصنيف موعد مهمة الآن دون النظر لسجل التسليم/التجاهل: مكتملة/محذوفة/بلا موعد لا تُصنّف فائتة
     * أبداً.
     */
    public static int classify(long reminderAt, boolean done, boolean deleted, long now) {
        if (reminderAt <= 0 || done || deleted) return CLASS_NONE;
        long delay = now - reminderAt;
        if (delay < 0) return CLASS_FUTURE;
        if (delay <= MISSED_THRESHOLD_MS) return CLASS_LATE_NORMAL;
        if (delay <= MAX_MISSED_AGE_MS) return CLASS_MISSED;
        return CLASS_STALE;
    }

    /**
     * هل هذا التذكير فائت يستحق العرض؟ يلزم تجاوز العتبة ضمن سقف العمر، وألا يكون سُلّم فعلاً (ظهر
     * إشعاره ولو متأخراً) ولا عولج بقرار مستخدم سابق (تجاهل/إعادة جدولة).
     */
    public static boolean isMissed(
            String uuid,
            long reminderAt,
            boolean done,
            boolean deleted,
            long now,
            Set<String> deliveredKeys,
            Set<String> handledKeys) {
        if (classify(reminderAt, done, deleted, now) != CLASS_MISSED) {
            return false;
        }
        String key = key(uuid, reminderAt);
        if (key == null) return false;
        if (deliveredKeys != null && deliveredKeys.contains(key)) {
            return false;
        }
        return handledKeys == null || !handledKeys.contains(key);
    }

    /**
     * كشف الفائت من مرشحين (مهام بمواعيد ماضية عادة): يعيد مفاتيح الفائت مرتبة بالموعد الأصلي
     * تصاعدياً، بلا تكرار. المكتملة/المحذوفة/المسلّمة/المعالجة مستثناة دائماً.
     */
    public static List<String> detectMissedKeys(
            List<Task> candidates, long now, Set<String> deliveredKeys, Set<String> handledKeys) {
        List<Task> missed = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (candidates != null) {
            for (Task t : candidates) {
                if (t == null) continue;
                if (!isMissed(
                        t.uuid, t.reminderAt, t.done, t.deleted, now, deliveredKeys, handledKeys)) {
                    continue;
                }
                if (seen.add(key(t.uuid, t.reminderAt))) missed.add(t);
            }
        }
        Collections.sort(
                missed,
                new Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        if (a.reminderAt != b.reminderAt) {
                            return a.reminderAt < b.reminderAt ? -1 : 1;
                        }
                        return String.valueOf(a.uuid).compareTo(String.valueOf(b.uuid));
                    }
                });
        List<String> out = new ArrayList<>();
        for (Task t : missed) out.add(key(t.uuid, t.reminderAt));
        return out;
    }

    /**
     * دمج قائمة الانتظار (معروض ولم يُبتّ فيه) مع كشف جديد: يبقى المنتظر ما دام صالحاً (validKeys:
     * مهمته قائمة مفتوحة بنفس الموعد ولم تُسلّم/تُعالج)، ويُضاف الجديد، مرتباً بالموعد الأصلي.
     * إكمال/حذف/غفوة مهمة منتظرة تُسقطها هنا لأن مفتاحها يخرج من الصالحين، فلا تبقى بطاقة شبحية.
     */
    public static List<String> mergePending(
            List<String> pending, List<String> newlyDetected, Set<String> validKeys) {
        Set<String> out = new LinkedHashSet<>();
        if (pending != null) {
            for (String key : pending) {
                if (isValidKey(key) && validKeys != null && validKeys.contains(key)) {
                    out.add(key);
                }
            }
        }
        if (newlyDetected != null) {
            for (String key : newlyDetected) {
                if (isValidKey(key)) out.add(key);
            }
        }
        List<String> sorted = new ArrayList<>(out);
        Collections.sort(
                sorted,
                new Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        long ta = keyReminderAt(a);
                        long tb = keyReminderAt(b);
                        if (ta != tb) return ta < tb ? -1 : 1;
                        return a.compareTo(b);
                    }
                });
        return sorted;
    }

    /**
     * مفاتيح تستحق إشعار ملخص الآن: منتظرة ولم يُشعَر بها من قبل. كل فائت يُشعَر به مرة واحدة؛
     * بقاؤه في البطاقة حتى يختار المستخدم ليس إعادة إشعار.
     */
    public static List<String> keysToNotify(List<String> pending, Set<String> notifiedKeys) {
        List<String> out = new ArrayList<>();
        if (pending == null) return out;
        for (String key : pending) {
            if (!isValidKey(key)) continue;
            if (notifiedKeys != null && notifiedKeys.contains(key)) {
                continue;
            }
            if (!out.contains(key)) out.add(key);
        }
        return out;
    }

    /** إعادة جدولة بعد ساعة من لحظة القرار. */
    public static long rescheduleAfterOneHour(long now) {
        return now + 3600000L;
    }

    /**
     * غداً صباحاً 09:00 بالتوقيت المعطى (محلي الجهاز عادة): اليوم التالي تقويمياً مهما كانت ساعة
     * الآن، فلا يقع الموعد في الماضي ولا اليوم نفسه. Calendar يعالج التوقيت الصيفي.
     */
    public static long tomorrowMorning(long now, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(now);
        cal.add(Calendar.DAY_OF_YEAR, 1);
        cal.set(Calendar.HOUR_OF_DAY, TOMORROW_MORNING_HOUR);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /**
     * تنقية سجل مفاتيح (تسليم/معالجة/إشعار): تُحذف التالفة وما تجاوز موعده الأصلي مدة الاحتفاظ، فلا
     * ينمو التخزين بلا حد ولا يعود فائت قديم بعد تنقيته (تجاوز سقف العمر أصلاً فلا يُكشف من جديد).
     */
    public static Set<String> pruneKeys(Set<String> keys, long now) {
        Set<String> out = new LinkedHashSet<>();
        if (keys == null) return out;
        for (String key : keys) {
            if (!isValidKey(key)) continue;
            if (now - keyReminderAt(key) > RETENTION_MS) continue;
            out.add(key);
        }
        return out;
    }
}
