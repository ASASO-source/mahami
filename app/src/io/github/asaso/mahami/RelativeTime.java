package io.github.asaso.mahami;

import java.util.Calendar;
import java.util.Locale;

/**
 * صياغة زمن موحدة بست لغات الواجهة عبر I18n (منطق نقي، الوقت الحالي يُمرَّر صراحة، قابل لاختبار
 * JVM):
 *
 * <p>- dayLabel: بفارق أيام تقويمية محلية: «اليوم/أمس/قبل يومين/ قبل N أيام» و«غداً/بعد N أيام» —
 * لا «قبل 0 يوم» أبداً. - deletedLabel: لسلة المهملات: «حُذفت اليوم/أمس/قبل N …»، وطابع مجهول (<=0)
 * يعيد «وقت الحذف غير معروف»، وطابع مستقبلي (انحراف ساعة) يعامل كاليوم. - relative: زمن منقضٍ
 * (دقائق/ساعات/أيام) لحالة المزامنة ونحوها، بصيغ مفرد/مثنى/جمع عربية معقولة (3–10 أيام، 11–99
 * يوماً، 100+ يوم) وترجمات بقية اللغات من قاموس I18n. الإنجليزية تبقى مختصرة كما كانت (just now / 5
 * min ago / 3 d ago) حتى لا يتغير سطر الحالة المألوف.
 *
 * <p>الأرقام بأرقام غربية كما بقية عدّادات التطبيق.
 */
public final class RelativeTime {
    private RelativeTime() {}

    /**
     * فارق الأيام التقويمية المحلية من at إلى now: 0 اليوم نفسه، 1 أمس، -1 غداً. يُحسب من حقول
     * التاريخ لا من 24 ساعة، فحذف 23:59 وفتح 00:01 تالياً «أمس» لا «قبل 0 يوم».
     */
    public static long calendarDayDiff(long atMs, long nowMs) {
        return epochDay(nowMs) - epochDay(atMs);
    }

    private static long epochDay(long ms) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ms);
        return daysFromCivil(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
    }

    /** أيام منذ 1970-01-01 لتاريخ مدني (خوارزمية Hinnant). */
    static long daysFromCivil(int y, int m, int d) {
        int yy = m <= 2 ? y - 1 : y;
        int era = (yy >= 0 ? yy : yy - 399) / 400;
        int yoe = yy - era * 400;
        int mp = m > 2 ? m - 3 : m + 9;
        int doy = (153 * mp + 2) / 5 + d - 1;
        int doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097L + doe - 719468L;
    }

    /** «اليوم/أمس/قبل N …/غداً/بعد N …» أو "" لطابع مجهول. */
    public static String dayLabel(long atMs, long nowMs, String lang) {
        if (atMs <= 0) return "";
        long diff = calendarDayDiff(atMs, nowMs);
        if (diff == 0) return tr(lang, "اليوم");
        if (diff == 1) return tr(lang, "أمس");
        if (diff == 2) return tr(lang, "قبل يومين");
        if (diff > 2) return fmt(lang, daysAgoKey(diff), diff);
        if (diff == -1) return tr(lang, "غداً");
        if (diff == -2) return tr(lang, "بعد يومين");
        return fmt(lang, daysLaterKey(-diff), -diff);
    }

    /** سطر سلة المهملات: «حُذفت اليوم/أمس/قبل N …». */
    public static String deletedLabel(long deletedAtMs, long nowMs, String lang) {
        if (deletedAtMs <= 0) return tr(lang, "وقت الحذف غير معروف");
        long diff = calendarDayDiff(deletedAtMs, nowMs);
        if (diff <= 0) return tr(lang, "حُذفت اليوم");
        if (diff == 1) return tr(lang, "حُذفت أمس");
        if (diff == 2) return tr(lang, "حُذفت قبل يومين");
        return fmt(lang, deletedDaysAgoKey(diff), diff);
    }

    /**
     * زمن منقضٍ من at حتى now (المستقبل يعامل كلحظات). at<=0 يعيد «قبل لحظات» كما سلوك
     * MainTaskFormat السابق؛ من يحتاج تمييز المجهول يفحص الطابع قبل النداء.
     */
    public static String relative(long atMs, long nowMs, String lang) {
        String code = I18n.normalizeLanguage(lang);
        long diffSec = Math.max(0, (nowMs - atMs) / 1000);
        if ("en".equals(code)) {
            if (diffSec < 60) return "just now";
            if (diffSec < 3600) return (diffSec / 60) + " min ago";
            if (diffSec < 86400) return (diffSec / 3600) + " h ago";
            return (diffSec / 86400) + " d ago";
        }
        if (diffSec < 60) return tr(code, "قبل لحظات");
        if (diffSec < 3600) {
            long m = diffSec / 60;
            if (m == 1) return tr(code, "قبل دقيقة");
            if (m == 2) return tr(code, "قبل دقيقتين");
            return fmt(code, m <= 10 ? "قبل %d دقائق" : "قبل %d دقيقة", m);
        }
        if (diffSec < 86400) {
            long h = diffSec / 3600;
            if (h == 1) return tr(code, "قبل ساعة");
            if (h == 2) return tr(code, "قبل ساعتين");
            return fmt(code, h <= 10 ? "قبل %d ساعات" : "قبل %d ساعة", h);
        }
        long d = diffSec / 86400;
        if (d == 1) return tr(code, "قبل يوم");
        if (d == 2) return tr(code, "قبل يومين");
        return fmt(code, daysAgoKey(d), d);
    }

    /** «قبل يوم/يومين/N أيام/يوماً/يوم» بالعربية (days<=0: اليوم). */
    public static String daysAgoAr(long days) {
        if (days <= 0) return "اليوم";
        if (days == 1) return "قبل يوم";
        if (days == 2) return "قبل يومين";
        return String.format(Locale.US, daysAgoKey(days), days);
    }

    // مفاتيح قوالب %d؛ صيغة الجمع العربية تختار المفتاح، وترجمات
    // بقية اللغات متطابقة بينها فلا تتأثر بالقاعدة العربية.
    private static String daysAgoKey(long n) {
        if (n >= 3 && n <= 10) return "قبل %d أيام";
        if (n >= 11 && n <= 99) return "قبل %d يوماً";
        return "قبل %d يوم";
    }

    private static String daysLaterKey(long n) {
        if (n >= 3 && n <= 10) return "بعد %d أيام";
        if (n >= 11 && n <= 99) return "بعد %d يوماً";
        return "بعد %d يوم";
    }

    private static String deletedDaysAgoKey(long n) {
        if (n >= 3 && n <= 10) return "حُذفت قبل %d أيام";
        if (n >= 11 && n <= 99) return "حُذفت قبل %d يوماً";
        return "حُذفت قبل %d يوم";
    }

    private static String tr(String lang, String arabicKey) {
        return I18n.translate(lang, arabicKey);
    }

    private static String fmt(String lang, String templateKey, long n) {
        return String.format(Locale.US, tr(lang, templateKey), n);
    }
}
