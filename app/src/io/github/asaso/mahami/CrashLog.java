package io.github.asaso.mahami;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * سجل أعطال محلي اختياري (معطّل افتراضياً، 6.13-beta): يُحفظ على الجهاز فقط، بلا محتوى مهام وبلا
 * أسرار (تنقية AiLogic.redactSecrets عند الكتابة وعند القراءة/المشاركة معاً)، ولا يُرسل تلقائياً
 * لأي جهة أبداً؛ المستخدم يراجعه ويشاركه يدوياً بنفسه إن أراد.
 *
 * <p>التثبيت مرة واحدة لكل عملية: كان يُثبَّت مع كل شاشة فيتراكم المعالج وتتكرر الكتابة عند كل عطل.
 * وإيقاف الخيار يسري فوراً حتى دون إعادة تشغيل العملية (فحص عند العطل نفسه).
 */
public final class CrashLog {
    private static final int MAX_BYTES = 64 * 1024;
    private static volatile boolean installed = false;

    private CrashLog() {}

    public static void install(final Context context) {
        final Context app = context.getApplicationContext();
        if (!UiPrefs.crashLogEnabled(app) || installed) return;
        synchronized (CrashLog.class) {
            if (installed) return;
            installed = true;
        }
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override
                    public void uncaughtException(Thread t, Throwable e) {
                        try {
                            // إيقاف الخيار بعد التثبيت يوقف التسجيل فوراً
                            if (UiPrefs.crashLogEnabled(app)) append(app, e);
                        } catch (Exception ignored) {
                        }
                        if (previous != null) previous.uncaughtException(t, e);
                    }
                });
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "crash-log.txt");
    }

    private static void append(Context c, Throwable e) throws Exception {
        File f = file(c);
        if (f.exists() && f.length() > MAX_BYTES) {
            // قصّ بسيط: ابدأ من جديد حتى لا يكبر السجل بلا حد.
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        StringBuilder sb = new StringBuilder();
        sb.append("[").append(when).append("] ");
        // سلسلة الأسباب بسقف، ورسالة مقصوصة: رسالة استثناء قد
        // تحمل نصاً وارداً طويلاً أو عنواناً لا يلزم للتشخيص
        Throwable cause = e;
        for (int depth = 0; cause != null && depth < 4; depth++) {
            if (depth > 0) sb.append("Caused by: ");
            String message = String.valueOf(cause.getMessage());
            if (message.length() > 300) {
                message = message.substring(0, 300) + "…";
            }
            sb.append(cause.getClass().getName()).append(": ").append(message).append('\n');
            StackTraceElement[] trace = cause.getStackTrace();
            for (int i = 0; i < Math.min(12, trace.length); i++) {
                sb.append("  at ").append(trace[i].toString()).append('\n');
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        FileWriter w = new FileWriter(f, true);
        try {
            w.write(redact(sb.toString()));
        } finally {
            w.close();
        }
    }

    /** حجب أنماط الأسرار حتى لا تتسرب في سجل قابل للمشاركة. */
    public static String redact(String text) {
        return AiLogic.redactSecrets(text);
    }

    /**
     * قراءة السجل للمشاركة اليدوية: تُنقّى من جديد عند القراءة أيضاً، فحتى سجل قديم كُتب قبل توسيع
     * الأنماط لا يشارك سراً.
     */
    public static String read(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) return "";
            byte[] bytes = new byte[(int) Math.min(f.length(), MAX_BYTES)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int n = in.read(bytes);
                return n > 0 ? redact(new String(bytes, 0, n, "UTF-8")) : "";
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return "";
        }
    }

    public static void clear(Context c) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
    }
}
