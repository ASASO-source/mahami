package io.github.asaso.mahami;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * تجزئة PIN مملّحة (SHA-256 مع ملح عشوائي وتكرار) — منطق خالص قابل للاختبار. لا يُخزَّن الرقم نفسه
 * أبداً، ولا يدخل المزامنة أو النسخة الاحتياطية.
 *
 * <p>صيغة السجل (6.13-beta): hashB64 الجديد «v2$<rounds>$<base64>» بتكرار أعلى؛ القديم base64 خام
 * بتكرار 20000 ويبقى قابلاً للتحقق كما هو (لا فقدان PIN عند التحديث)، ويُرقّى تلقائياً عند أول فتح
 * ناجح (needsUpgrade).
 */
public final class PinLogic {
    private PinLogic() {}

    private static final int LEGACY_ROUNDS = 20000;
    private static final int ROUNDS = 120000;
    private static final int MAX_ROUNDS = 1000000;

    public static class PinRecord {
        public final String saltB64;
        public final String hashB64;

        public PinRecord(String saltB64, String hashB64) {
            this.saltB64 = saltB64;
            this.hashB64 = hashB64;
        }
    }

    public static boolean isValidPin(String pin) {
        return pin != null && pin.matches("\\d{4,8}");
    }

    /** مهلة سماح بعد فتح ناجح حتى لا تُعاد حلقة القفل عند «فوراً». */
    public static final long UNLOCK_GRACE_MS = 2000L;

    /**
     * قرار طلب القفل عند عودة شاشة للمقدمة (نقي للاختبار): - قفل معطّل: لا طلب أبداً. - لم يُفتح في
     * هذه العملية (بدء/قتل نظام/إعادة إنشاء): طلب دائماً. - فُتح ثم غاب التطبيق فعلياً
     * (lastBackgroundAt>0) مدة >= المهلة: طلب. مهلة 0 = فوراً عند أي غياب فعلي. - تنقّل داخلي أو
     * تدوير (لا غياب فعلي مسجل): لا طلب ولا تجاوز — حالة القفل كما هي قبل التدوير تماماً. - فتح
     * ناجح قبل أقل من ثانيتين: سماح حتى لا تحلّق الشاشات.
     */
    public static boolean shouldRequireLock(
            boolean lockEnabled,
            boolean unlockedThisSession,
            long lastBackgroundAt,
            long lastUnlockAt,
            long timeoutMs,
            long now) {
        if (!lockEnabled) return false;
        if (lastUnlockAt > 0 && now - lastUnlockAt < UNLOCK_GRACE_MS && unlockedThisSession) {
            return false;
        }
        if (!unlockedThisSession) return true;
        return lastBackgroundAt > 0 && now - lastBackgroundAt >= Math.max(0L, timeoutMs);
    }

    public static PinRecord create(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return new PinRecord(encode(salt), "v2$" + ROUNDS + "$" + encode(hash(pin, salt, ROUNDS)));
    }

    /** هل السجل بصيغة قديمة/تكرار أقل ويستحق الترقية عند فتح ناجح؟ */
    public static boolean needsUpgrade(String hashB64) {
        return roundsOf(hashB64) < ROUNDS;
    }

    private static int roundsOf(String hashB64) {
        if (hashB64 == null || !hashB64.startsWith("v2$")) {
            return LEGACY_ROUNDS;
        }
        try {
            int end = hashB64.indexOf('$', 3);
            if (end < 0) return LEGACY_ROUNDS;
            int rounds = Integer.parseInt(hashB64.substring(3, end));
            return rounds > 0 && rounds <= MAX_ROUNDS ? rounds : LEGACY_ROUNDS;
        } catch (NumberFormatException e) {
            return LEGACY_ROUNDS;
        }
    }

    public static boolean verify(String pin, String saltB64, String hashB64) {
        if (pin == null || saltB64 == null || hashB64 == null) return false;
        try {
            String raw = hashB64;
            if (raw.startsWith("v2$")) {
                int end = raw.indexOf('$', 3);
                if (end < 0) return false;
                raw = raw.substring(end + 1);
            }
            byte[] expected = decode(raw);
            byte[] actual = hash(pin, decode(saltB64), roundsOf(hashB64));
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] hash(String pin, byte[] salt, int rounds) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] data = concat(salt, pin.getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < rounds; i++) {
                md.reset();
                data = md.digest(concat(data, salt));
            }
            return data;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    // Base64 متوافق مع JVM وأندرويد (java.util.Base64 متاح من API 26).
    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] decode(String s) {
        return Base64.getDecoder().decode(s);
    }
}
