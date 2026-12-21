package io.github.asaso.mahami;

import java.util.Locale;

/**
 * قفل التعديل في الوضع الصارم (6.13-beta) — منطق خالص قابل للاختبار.
 *
 * <p>أثناء مرحلة تركيز (عمل) صارمة بدأت ولم تنتهِ تُقفل قائمة التطبيقات المحظورة وإعدادات الحظر
 * والمؤقّت ومدد المراحل من التعديل. القفل مشتق كلياً من حالة الجلسة المحفوظة محلياً
 * (FocusStore/AppPrefs)، فيصمد أمام إعادة فتح التطبيق وتدويره وإعادة تشغيل عمليته، وينتهي تلقائياً
 * بانتهاء مرحلة العمل (استراحة/انتهاء جلسة) وفق منطق المراحل القائم — لا حالة قفل منفصلة قد تعلق أو
 * تتباعد.
 */
public final class StrictLockLogic {
    private StrictLockLogic() {}

    /**
     * هل التعديل مقفل الآن؟ نفس شرط منع الإيقاف/الإنهاء القائم (FocusStore.strictLocked): وضع صارم
     * + جلسة + مرحلة عمل بدأت + وقت متبقٍّ. الإيقاف المؤقت لا يفك القفل (لا إيقاف أصلاً في الصارم،
     * ولو فُعّل الصارم أثناء إيقاف سابق بقي مقفلاً حتى الاستئناف وانتهاء المرحلة).
     */
    public static boolean isEditLocked(
            boolean strictMode,
            boolean hasSession,
            boolean workPhase,
            boolean started,
            long remainingMs) {
        return strictMode && hasSession && workPhase && started && remainingMs > 0;
    }

    /** الوقت المتبقي بصيغة mm:ss أو h:mm:ss (تقريب لأعلى ثانية). */
    public static String formatRemaining(long millis) {
        long totalSeconds = Math.max(0, (millis + 999) / 1000);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }
}
