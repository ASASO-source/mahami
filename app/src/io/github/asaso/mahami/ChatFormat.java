package io.github.asaso.mahami;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * تنسيق/تصنيف نصوص المحادثة ونافذة عرضها (نُقل حرفياً من AssistantActivity في 6.2-beta؛ منطق نقي
 * قابل لاختبار JVM).
 *
 * <p>نافذة العرض: تُبنى فقاعات آخر PAGE_SIZE رسالة فقط بدل كل السجل (كان حتى HISTORY_LOAD=200 فقاعة
 * دفعة واحدة)، وزر «تحميل الأقدم» يوسّع النافذة دفعة PAGE_SIZE كل مرة حتى بداية السجل المحمّل.
 */
public final class ChatFormat {
    private ChatFormat() {}

    /** عدد الفقاعات المبنية ابتداءً وكل دفعة «تحميل الأقدم». */
    public static final int PAGE_SIZE = 60;

    /** فهرس أول رسالة معروضة من total عند عرض shown رسالة أخيرة. */
    public static int windowStart(int total, int shown) {
        if (total <= 0) return 0;
        return Math.max(0, total - Math.max(1, shown));
    }

    /** عدد الرسائل الأقدم غير المعروضة بعد (0 = الكل معروض). */
    public static int olderCount(int total, int shown) {
        return windowStart(total, shown);
    }

    /** حجم النافذة بعد دفعة «تحميل الأقدم» التالية. */
    public static int nextShown(int total, int shown) {
        return Math.min(Math.max(total, 0), Math.max(1, shown) + PAGE_SIZE);
    }

    /** توقيع كامل للقائمة: أي رسالة جديدة/ملغاة/مخفية في أي موضع تغيّره، لا الأخيرة فقط. */
    public static String messagesSignature(List<ChatMessage> list) {
        if (list == null || list.isEmpty()) return "0";
        long hash = list.size();
        for (ChatMessage m : list) {
            if (m == null) continue;
            hash = hash * 31L + String.valueOf(m.uuid).hashCode();
            hash = hash * 31L + String.valueOf(m.role).hashCode();
            hash = hash * 31L + m.createdAt;
            hash = hash * 31L + (m.text == null ? 0 : m.text.hashCode());
            hash = hash * 31L + (m.cancelled ? 1 : 0);
            hash = hash * 31L + (m.hidden ? 1 : 0);
            hash = hash * 31L + (m.read ? 1 : 0);
        }
        return list.size() + ":" + hash;
    }

    /** آخر وقت رسالة مساعد في قائمة (0 إن لا رد) — توافق/حفظ هوية قراءة. */
    public static long latestAssistantAt(List<ChatMessage> list) {
        long latest = 0L;
        if (list != null)
            for (ChatMessage m : list) {
                if (m != null && !"user".equals(m.role)) {
                    latest = Math.max(latest, m.createdAt);
                }
            }
        return latest;
    }

    public static boolean looksLikeProposedTasks(String textValue) {
        if (textValue == null || textValue.length() > 30000) return false;
        String trimmed = textValue.trim();
        if (!trimmed.contains("\"tasks\"") && !trimmed.startsWith("[")) {
            return false;
        }
        try {
            AiLogic.parseProposedTasks(textValue, System.currentTimeMillis());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static String formatMessageTime(long at, long nowMs) {
        return formatMessageTime(at, nowMs, "ar");
    }

    public static String formatMessageTime(long at, long nowMs, String lang) {
        if (at <= 0) return "";
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(at);
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMs);
        boolean sameDay =
                then.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                        && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        String pattern =
                sameDay
                        ? "HH:mm"
                        : ("ar".equals(lang) || "ur".equals(lang)
                                ? "d MMMM، HH:mm"
                                : "d MMMM, HH:mm");
        return new SimpleDateFormat(pattern, I18n.localeFor(lang)).format(new Date(at));
    }

    /** هل تبدو الرسالة أمر تعديل على المهام لا سؤالاً عاماً؟ */
    public static boolean looksLikeActionCommand(String prompt) {
        if (prompt == null) return false;
        String[] verbs = {
            "أضف",
            "اضف",
            "أضيف",
            "احذف",
            "أحذف",
            "عدّل",
            "عدل",
            "غيّر",
            "غير",
            "أجّل",
            "اجل",
            "أكمل",
            "اكمل",
            "أنهِ",
            "انه",
            "رتّب",
            "رتب",
            "انقل",
            "قسّم",
            "قسم",
            "ادمج",
            "أعد جدولة",
            "جدول",
            "ذكّرني",
            "ذكرني",
            "استعد",
            "كرّر",
            "كرر",
            "أنشئ مهمة",
            "انشئ مهمة",
            "انشأ",
            "أنشأ",
            "انشئ",
            "أنشئ",
            "مهمه",
            "مهمة",
            "ثيم",
            "شكل الساعة",
            "أشكال",
            "حدّ النص",
            "حد النص",
            "النقاط",
            "خطوط",
            "لون",
            "ألوان",
            "تخصيص",
            "theme",
            "add task",
            "delete",
            "postpone",
            "reschedule",
            "complete",
            "move",
            "merge",
            "split",
            "edit task",
            "create task",
            "بومودورو",
            "تركيز",
            "سلة",
            "فرّغ",
            "فرغ",
            "لغة",
            "ترجم الواجهة",
            "خلفية",
            "صوت الإشعار",
            "قالب ساعة",
            "ساعة التركيز",
            "إعدادات",
            "استعادة نسخة",
            "pomodoro",
            "background",
            "language pack",
            "clock template",
            "empty trash"
        };
        String lower = prompt.toLowerCase(java.util.Locale.US);
        for (String verb : verbs) {
            if (lower.contains(verb)) return true;
        }
        return false;
    }

    public static String todayString(long nowMs) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(nowMs));
    }
}
