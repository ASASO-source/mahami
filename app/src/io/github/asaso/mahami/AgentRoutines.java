package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * روتينات وكيل مجدولة 6.0: نموذج نقي (بلا Android) لتعليمات دورية ينفّذها الوكيل (مثل «كل صباح رتّب
 * مهام اليوم»). المنسّق يجدول المنبّهات/المهام الدورية ويستدعي الوكيل؛ هنا فقط النموذج وحساب
 * الاستحقاق والتسلسل JSON.
 *
 * <p>الصيغة: {"version":1,"routines":[{id,name,instructions,provider,
 * hour,minute,recurrence,weekday,enabled,lastRunAt,createdAt, updatedAt}, ...]} — weekday بصيغة
 * Calendar: 1=الأحد .. 7=السبت (للأسبوعي فقط؛ 0 لليومي).
 */
public final class AgentRoutines {
    private AgentRoutines() {}

    public static final int VERSION = 1;
    public static final int MAX_ROUTINES = 50;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_INSTRUCTIONS_LENGTH = 2000;
    public static final int MAX_PROVIDER_LENGTH = 80;

    /** فات موعده بأكثر من هذا يُعدّ «فائتاً» لا «مستحقاً الآن». */
    public static final long DEFAULT_GRACE_MS = 2L * 60 * 60 * 1000;

    public enum Recurrence {
        DAILY,
        WEEKLY
    }

    public static class Routine {
        public String id;
        public String name = "";
        public String instructions = "";

        /** إعداد مزوّد كما في AiLogic (مثل gemini/custom:...) أو "". */
        public String provider = "";

        public int hour; // 0..23 محلي
        public int minute; // 0..59
        public Recurrence recurrence = Recurrence.DAILY;
        public int weekday; // Calendar 1..7 للأسبوعي، 0 لليومي
        public boolean enabled = true;
        public long lastRunAt;
        public long createdAt;
        public long updatedAt;

        public Routine copy() {
            Routine r = new Routine();
            r.id = id;
            r.name = name;
            r.instructions = instructions;
            r.provider = provider;
            r.hour = hour;
            r.minute = minute;
            r.recurrence = recurrence;
            r.weekday = weekday;
            r.enabled = enabled;
            r.lastRunAt = lastRunAt;
            r.createdAt = createdAt;
            r.updatedAt = updatedAt;
            return r;
        }

        public String timeLabel() {
            return String.format(Locale.US, "%02d:%02d", hour, minute);
        }

        public String describeAr() {
            return describe("ar");
        }

        public String describe(String lang) {
            StringBuilder sb = new StringBuilder(name == null ? "" : name);
            sb.append(" — ");
            if (recurrence == Recurrence.WEEKLY) {
                sb.append(
                        String.format(
                                I18n.localeFor(lang),
                                I18n.translate(lang, "كل %s"),
                                weekdayName(weekday, lang)));
            } else {
                sb.append(I18n.translate(lang, "يومياً"));
            }
            sb.append(" ").append(timeLabel());
            if (!enabled) sb.append(I18n.translate(lang, " (معطّل)"));
            return sb.toString();
        }
    }

    /** روتين جديد بمعرّف مولّد وطوابع زمنية. */
    public static Routine newRoutine(
            String name,
            String instructions,
            String provider,
            int hour,
            int minute,
            Recurrence recurrence,
            int weekday,
            long now) {
        Routine r = new Routine();
        r.id = UUID.randomUUID().toString();
        r.name = name == null ? "" : name.trim();
        r.instructions = instructions == null ? "" : instructions.trim();
        r.provider = provider == null ? "" : provider.trim();
        r.hour = hour;
        r.minute = minute;
        r.recurrence = recurrence == null ? Recurrence.DAILY : recurrence;
        r.weekday = r.recurrence == Recurrence.WEEKLY ? weekday : 0;
        r.enabled = true;
        r.createdAt = now;
        r.updatedAt = now;
        return r;
    }

    /** أخطاء تحقق عربية؛ فارغة تعني صالحاً. */
    public static List<String> validate(Routine r) {
        return validate(r, "ar");
    }

    public static List<String> validate(Routine r, String lang) {
        List<String> errors = new ArrayList<>();
        if (r == null) {
            errors.add(I18n.translate(lang, "الروتين فارغ"));
            return errors;
        }
        if (r.id == null
                || r.id.trim().isEmpty()
                || r.id.length() > 128
                || containsWhitespaceOrControl(r.id)) {
            errors.add(I18n.translate(lang, "معرّف الروتين غير صالح"));
        }
        if (r.name == null || r.name.trim().isEmpty()) {
            errors.add(I18n.translate(lang, "اسم الروتين مطلوب"));
        } else if (r.name.trim().length() > MAX_NAME_LENGTH || containsControl(r.name)) {
            errors.add(I18n.translate(lang, "اسم الروتين طويل أو فاسد"));
        }
        if (r.instructions == null || r.instructions.trim().isEmpty()) {
            errors.add(I18n.translate(lang, "تعليمات الروتين مطلوبة"));
        } else if (r.instructions.trim().length() > MAX_INSTRUCTIONS_LENGTH
                || containsControlExceptNewline(r.instructions)) {
            errors.add(I18n.translate(lang, "تعليمات الروتين طويلة أو فاسدة"));
        }
        if (r.provider != null
                && (r.provider.length() > MAX_PROVIDER_LENGTH
                        || containsWhitespaceOrControl(r.provider))) {
            errors.add(I18n.translate(lang, "مزوّد الروتين غير صالح"));
        }
        if (r.hour < 0 || r.hour > 23) errors.add(I18n.translate(lang, "الساعة خارج 0..23"));
        if (r.minute < 0 || r.minute > 59) errors.add(I18n.translate(lang, "الدقيقة خارج 0..59"));
        if (r.recurrence == null) {
            errors.add(I18n.translate(lang, "تكرار الروتين مطلوب"));
        } else if (r.recurrence == Recurrence.WEEKLY
                && (r.weekday < Calendar.SUNDAY || r.weekday > Calendar.SATURDAY)) {
            errors.add(I18n.translate(lang, "يوم الأسبوع خارج 1..7 (الأحد..السبت)"));
        }
        if (r.lastRunAt < 0) errors.add(I18n.translate(lang, "آخر تشغيل غير صالح"));
        return errors;
    }

    public static boolean isValid(Routine r) {
        return validate(r).isEmpty();
    }

    public static String weekdayNameAr(int weekday) {
        return weekdayName(weekday, "ar");
    }

    public static String weekdayName(int weekday, String lang) {
        String[] names = {
            "", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"
        };
        return I18n.translate(
                lang, weekday >= 1 && weekday <= 7 ? names[weekday] : "يوم غير معروف");
    }

    // ================= الاستحقاق =================

    /**
     * أحدث موعد مجدول ≤ now لم يُنفَّذ بعد (lastRunAt قبله)، أو 0 إن لا شيء مستحقاً/الروتين
     * معطّل/غير صالح. لا يرجع لأكثر من دورة واحدة للخلف: الفائت المتكرر يُنفَّذ مرة واحدة لا
     * متراكماً.
     */
    public static long dueSlotAt(Routine r, long now) {
        if (!isSchedulable(r)) return 0;
        long slot = slotAtOrBefore(r, now);
        if (slot <= 0) return 0;
        // روتين أُنشئ بعد موعد اليوم لا يستحق بأثر رجعي
        if (r.createdAt > slot && r.lastRunAt == 0) return 0;
        return r.lastRunAt < slot ? slot : 0;
    }

    public static boolean isDue(Routine r, long now) {
        return dueSlotAt(r, now) > 0;
    }

    /** مستحق وفات موعده بأكثر من مهلة السماح. */
    public static boolean isMissed(Routine r, long now, long graceMs) {
        long slot = dueSlotAt(r, now);
        return slot > 0 && now - slot > Math.max(0, graceMs);
    }

    public static boolean isMissed(Routine r, long now) {
        return isMissed(r, now, DEFAULT_GRACE_MS);
    }

    /** أول موعد مجدول بعد now تماماً (لجدولة المنبّه)، أو 0 إن معطّل. */
    public static long nextScheduledAfter(Routine r, long now) {
        if (!isSchedulable(r)) return 0;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        setTimeOfDay(cal, r);
        if (r.recurrence == Recurrence.DAILY) {
            if (cal.getTimeInMillis() <= now) {
                cal.add(Calendar.DAY_OF_MONTH, 1);
            }
            return cal.getTimeInMillis();
        }
        // أسبوعي: تقدّم حتى يوم الأسبوع المطلوب ثم تجاوز now
        int guard = 0;
        while ((cal.get(Calendar.DAY_OF_WEEK) != r.weekday || cal.getTimeInMillis() <= now)
                && guard++ < 14) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    /**
     * الموعد التالي للعرض/التنفيذ: الموعد المستحق الفائت إن وجد (يُنفَّذ الآن)، وإلا أول موعد
     * مستقبلي. 0 إن معطّل/غير صالح.
     */
    public static long nextRunAt(Routine r, long now) {
        long due = dueSlotAt(r, now);
        return due > 0 ? due : nextScheduledAfter(r, now);
    }

    /** الروتينات المستحقة الآن من قائمة (بترتيبها). */
    public static List<Routine> dueRoutines(List<Routine> routines, long now) {
        List<Routine> due = new ArrayList<>();
        if (routines != null) {
            for (Routine r : routines) {
                if (isDue(r, now)) due.add(r);
            }
        }
        return due;
    }

    /** أقرب موعد قادم بين كل الروتينات المفعّلة (لمنبّه واحد)، أو 0. */
    public static long earliestNextRunAt(List<Routine> routines, long now) {
        long earliest = 0;
        if (routines != null) {
            for (Routine r : routines) {
                long next = nextScheduledAfter(r, now);
                if (next > 0 && (earliest == 0 || next < earliest)) {
                    earliest = next;
                }
            }
        }
        return earliest;
    }

    /** تعليم روتين كمُنفَّذ الآن (يحدّث lastRunAt/updatedAt في مكانه). */
    public static void markRun(Routine r, long now) {
        if (r == null) return;
        r.lastRunAt = now;
        r.updatedAt = now;
    }

    private static boolean isSchedulable(Routine r) {
        return r != null && r.enabled && isValid(r);
    }

    private static long slotAtOrBefore(Routine r, long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        setTimeOfDay(cal, r);
        if (r.recurrence == Recurrence.DAILY) {
            if (cal.getTimeInMillis() > now) {
                cal.add(Calendar.DAY_OF_MONTH, -1);
            }
            return cal.getTimeInMillis();
        }
        int guard = 0;
        while ((cal.get(Calendar.DAY_OF_WEEK) != r.weekday || cal.getTimeInMillis() > now)
                && guard++ < 14) {
            cal.add(Calendar.DAY_OF_MONTH, -1);
        }
        return cal.getTimeInMillis();
    }

    private static void setTimeOfDay(Calendar cal, Routine r) {
        cal.set(Calendar.HOUR_OF_DAY, r.hour);
        cal.set(Calendar.MINUTE, r.minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    // ================= JSON =================

    public static String toJson(List<Routine> routines) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":").append(VERSION).append(",\"routines\":[");
        boolean first = true;
        if (routines != null) {
            for (Routine r : routines) {
                if (r == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('{');
                appendField(sb, "id", r.id, true);
                appendField(sb, "name", r.name, false);
                appendField(sb, "instructions", r.instructions, false);
                appendField(sb, "provider", r.provider, false);
                sb.append(",\"hour\":").append(r.hour);
                sb.append(",\"minute\":").append(r.minute);
                appendField(
                        sb,
                        "recurrence",
                        r.recurrence == null ? "daily" : r.recurrence.name().toLowerCase(Locale.US),
                        false);
                sb.append(",\"weekday\":").append(r.weekday);
                sb.append(",\"enabled\":").append(r.enabled);
                sb.append(",\"lastRunAt\":").append(r.lastRunAt);
                sb.append(",\"createdAt\":").append(r.createdAt);
                sb.append(",\"updatedAt\":").append(r.updatedAt);
                sb.append('}');
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String key, String value, boolean first) {
        if (!first) sb.append(',');
        sb.append(AgentActions.quoteJson(key))
                .append(':')
                .append(AgentActions.quoteJson(value == null ? "" : value));
    }

    /**
     * تحليل روتينات محفوظة؛ الفاسدة فرادى تُتخطى، والمعرّفات المكررة يُحتفظ بأولها، والناتج مقصوص
     * لـ MAX_ROUTINES.
     */
    public static List<Routine> parseJson(String json) {
        List<Routine> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        Object root;
        try {
            root = AgentActions.parseJsonRaw(json.trim());
        } catch (AgentActions.JsonException e) {
            return out;
        }
        List<?> rawRoutines = null;
        if (root instanceof List) {
            rawRoutines = (List<?>) root;
        } else if (root instanceof Map) {
            Object routines = ((Map<?, ?>) root).get("routines");
            if (routines instanceof List) rawRoutines = (List<?>) routines;
        }
        if (rawRoutines == null) return out;
        Set<String> seenIds = new HashSet<>();
        for (Object raw : rawRoutines) {
            Routine routine = parseRoutine(raw);
            if (routine != null && seenIds.add(routine.id) && out.size() < MAX_ROUTINES) {
                out.add(routine);
            }
        }
        return out;
    }

    private static Routine parseRoutine(Object raw) {
        if (!(raw instanceof Map)) return null;
        Map<?, ?> map = (Map<?, ?>) raw;
        Routine r = new Routine();
        r.id = text(map, "id");
        r.name = text(map, "name");
        r.instructions = text(map, "instructions");
        r.provider = text(map, "provider");
        Long hour = number(map, "hour");
        Long minute = number(map, "minute");
        if (hour == null || minute == null) return null;
        r.hour = hour.intValue();
        r.minute = minute.intValue();
        String recurrence = text(map, "recurrence").toLowerCase(Locale.US);
        if ("weekly".equals(recurrence)) {
            r.recurrence = Recurrence.WEEKLY;
        } else if ("daily".equals(recurrence) || recurrence.isEmpty()) {
            r.recurrence = Recurrence.DAILY;
        } else {
            return null;
        }
        Long weekday = number(map, "weekday");
        r.weekday = r.recurrence == Recurrence.WEEKLY && weekday != null ? weekday.intValue() : 0;
        Object enabled = map.get("enabled");
        r.enabled = !Boolean.FALSE.equals(enabled);
        r.lastRunAt = orZero(number(map, "lastRunAt"));
        r.createdAt = orZero(number(map, "createdAt"));
        r.updatedAt = orZero(number(map, "updatedAt"));
        return isValid(r) ? r : null;
    }

    private static String text(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof String ? ((String) value).trim() : "";
    }

    private static Long number(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof AgentActions.JsonNumber)
                || !((AgentActions.JsonNumber) value).isIntegral()) {
            return null;
        }
        try {
            return ((AgentActions.JsonNumber) value).longValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static long orZero(Long value) {
        return value == null || value < 0 ? 0 : value;
    }

    private static boolean containsControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c == 0x7F) return true;
        }
        return false;
    }

    private static boolean containsControlExceptNewline(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c < 0x20 && c != '\n' && c != '\t') || c == 0x7F) return true;
        }
        return false;
    }

    private static boolean containsWhitespaceOrControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c < 0x20 || c == 0x7F) return true;
        }
        return false;
    }
}
