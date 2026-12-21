import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.PinLogic;
import io.github.asaso.mahami.StrictLockLogic;
import io.github.asaso.mahami.SyncJson;

/** 6.13: قفل تعديل صارم + أمان (PIN، تنقية أسرار، حدود JSON). */
public class V613StrictSecurityTest {
    static int checks = 0;

    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        // شرط القفل: صارم + جلسة + عمل + بدأت + وقت متبقٍّ
        ok(StrictLockLogic.isEditLocked(true, true, true, true, 60000), "locked");
        ok(!StrictLockLogic.isEditLocked(false, true, true, true, 60000), "not strict");
        ok(!StrictLockLogic.isEditLocked(true, false, true, true, 60000), "no session");
        ok(!StrictLockLogic.isEditLocked(true, true, false, true, 60000), "break phase");
        ok(!StrictLockLogic.isEditLocked(true, true, true, false, 60000), "not started");
        ok(!StrictLockLogic.isEditLocked(true, true, true, true, 0), "finished");
        ok("01:30".equals(StrictLockLogic.formatRemaining(90000)), "mm:ss");
        ok("1:01:01".equals(StrictLockLogic.formatRemaining(3661000)), "h:mm:ss");
        ok("00:00".equals(StrictLockLogic.formatRemaining(0)), "zero");

        // PIN جديد v2 وترقية القديم دون فقدان
        PinLogic.PinRecord rec = PinLogic.create("1234");
        ok(rec.hashB64.startsWith("v2$120000$"), "pin v2 iterations");
        ok(PinLogic.verify("1234", rec.saltB64, rec.hashB64), "pin verify");
        ok(!PinLogic.verify("9999", rec.saltB64, rec.hashB64), "pin reject");
        ok(!PinLogic.needsUpgrade(rec.hashB64), "v2 no upgrade");
        ok(PinLogic.needsUpgrade("b2xkSGFzaA=="), "legacy needs upgrade");

        // تنقية الأسرار
        String dirty =
                "key=sk-abcdefghijklmnopqrstuvwx token ya29.abcDEF123 "
                        + "access_token=zzz123 content://com.example/1 ghp_abcdefghij1234567890";
        String clean = AiLogic.redactSecrets(dirty);
        ok(!clean.contains("sk-abcdefghijklmnopqrstuvwx"), "redact sk");
        ok(!clean.contains("ya29.abcDEF123"), "redact oauth");
        ok(!clean.contains("zzz123"), "redact access_token");
        ok(!clean.contains("content://com.example/1"), "redact content uri");
        ok(!clean.contains("ghp_abcdefghij1234567890"), "redact ghp");

        // محلّل JSON يرفض التعشيش العميق نظيفاً لا بسقوط
        StringBuilder deep = new StringBuilder("{\"tasks\":");
        for (int i = 0; i < 200; i++) deep.append('[');
        for (int i = 0; i < 200; i++) deep.append(']');
        deep.append('}');
        boolean rejected = false;
        try {
            SyncJson.parseSync(deep.toString(), System.currentTimeMillis());
        } catch (RuntimeException e) {
            rejected = true;
        }
        ok(rejected, "deep json rejected cleanly");

        System.out.println("V613StrictSecurityTest: " + checks + " checks OK");
    }
}
