import io.github.asaso.mahami.SyncLogic;

import java.util.List;

/**
 * اختبارات JVM لمنطق المزامنة المحسّنة 5.0 (SyncLogic الخالص): تراجع أسي، تصنيف أخطاء، قرار
 * كتابة/مقدمة، عدّادات معلقة، تحقق بصمة، سجل منقّى مقصوص، تنسيق حالة، واستحقاق نسخ تلقائي. التشغيل:
 * javac مع بقية المصادر ثم java V5SyncTest (انظر README).
 */
public class V5SyncTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    public static void main(String[] args) {
        // ---------- تراجع أسي بسقف ----------
        check(SyncLogic.backoffDelayMs(0) == 0, "backoff 0 = 0");
        check(SyncLogic.backoffDelayMs(1) == 15000L, "backoff 1 = 15s");
        check(SyncLogic.backoffDelayMs(2) == 30000L, "backoff 2 = 30s");
        check(SyncLogic.backoffDelayMs(3) == 60000L, "backoff 3 = 60s");
        check(SyncLogic.backoffDelayMs(4) == 120000L, "backoff 4 = 2m");
        check(SyncLogic.backoffDelayMs(6) == 480000L, "backoff 6 = 8m");
        check(SyncLogic.backoffDelayMs(7) == SyncLogic.BACKOFF_CAP_MS, "backoff capped at 15m");
        check(
                SyncLogic.backoffDelayMs(100) == SyncLogic.BACKOFF_CAP_MS,
                "backoff huge failures still capped");
        check(SyncLogic.shouldAutoRetry(1, SyncLogic.ERROR_DRIVE), "retry drive failure");
        check(
                SyncLogic.shouldAutoRetry(SyncLogic.MAX_AUTO_RETRIES, SyncLogic.ERROR_UNKNOWN),
                "retry unknown up to limit");
        check(
                !SyncLogic.shouldAutoRetry(SyncLogic.MAX_AUTO_RETRIES + 1, SyncLogic.ERROR_DRIVE),
                "no retry beyond limit");
        check(
                !SyncLogic.shouldAutoRetry(1, SyncLogic.ERROR_PERMISSION),
                "no auto-retry permission (needs user)");
        check(
                !SyncLogic.shouldAutoRetry(1, SyncLogic.ERROR_CORRUPT),
                "no auto-retry corrupt (needs user)");
        check(!SyncLogic.shouldAutoRetry(0, SyncLogic.ERROR_DRIVE), "no retry without failure");

        // ---------- تصنيف أخطاء ----------
        check(
                SyncLogic.classifyError(true, false, false, null).kind
                        == SyncLogic.ERROR_PERMISSION,
                "classify security = permission");
        check(
                SyncLogic.classifyError(false, true, false, null).kind
                        == SyncLogic.ERROR_FILE_MISSING,
                "classify fnf = missing");
        check(
                SyncLogic.classifyError(false, false, true, null).kind == SyncLogic.ERROR_CORRUPT,
                "classify corrupt");
        check(
                SyncLogic.classifyError(false, false, false, "IOException network timeout").kind
                        == SyncLogic.ERROR_DRIVE,
                "classify network = drive");
        check(
                SyncLogic.classifyError(false, false, false, "لم تظهر الكتابة عند التحقق منها").kind
                        == SyncLogic.ERROR_DRIVE,
                "classify verify-stale = drive");
        check(
                SyncLogic.classifyError(false, false, false, "???").kind == SyncLogic.ERROR_UNKNOWN,
                "classify unknown");
        check(
                SyncLogic.classifyError(true, true, true, "json").kind
                        == SyncLogic.ERROR_PERMISSION,
                "classify priority permission first");
        SyncLogic.ErrorInfo perm = SyncLogic.errorInfo(SyncLogic.ERROR_PERMISSION);
        check(perm.action == SyncLogic.ACTION_REBIND, "permission fix = rebind");
        check(perm.messageAr().contains("سليمة"), "error message reassures local data");
        check(
                SyncLogic.errorInfo(SyncLogic.ERROR_DRIVE).action == SyncLogic.ACTION_OPEN_DRIVE,
                "drive fix = open drive");
        check(
                SyncLogic.errorInfo(SyncLogic.ERROR_CORRUPT).action == SyncLogic.ACTION_OPEN_DRIVE,
                "corrupt fix = open drive");
        check(
                SyncLogic.classifyMessage("أُلغي إذن الوصول إلى الملف").kind
                        == SyncLogic.ERROR_PERMISSION,
                "classify legacy Arabic permission");
        check(SyncLogic.classifyMessage("").kind == SyncLogic.ERROR_NONE, "classify empty = none");
        check(!SyncLogic.isRetryable(SyncLogic.ERROR_FILE_MISSING), "missing not retryable");
        check(SyncLogic.isRetryable(SyncLogic.ERROR_DRIVE), "drive retryable");

        // ---------- قرار الكتابة ----------
        check(
                SyncLogic.shouldWrite(true, true, 0, false),
                "force writes even when identical (heartbeat)");
        check(!SyncLogic.shouldWrite(true, false, 0, false), "identical + no pending = no write");
        check(SyncLogic.shouldWrite(true, false, 3, false), "pending writes even when identical");
        check(SyncLogic.shouldWrite(false, false, 0, false), "remote differs = write");
        check(SyncLogic.shouldWrite(true, false, 0, true), "remote empty = write");

        // ---------- مزامنة المقدمة ----------
        long now = 1700000000000L;
        check(
                SyncLogic.shouldSyncOnForeground(now, now, 1),
                "foreground syncs immediately with pending");
        check(SyncLogic.shouldSyncOnForeground(now, 0, 0), "foreground syncs when never attempted");
        check(
                !SyncLogic.shouldSyncOnForeground(now, now - 30000, 0),
                "foreground skips within min interval");
        check(
                SyncLogic.shouldSyncOnForeground(
                        now, now - SyncLogic.FOREGROUND_MIN_INTERVAL_MS, 0),
                "foreground syncs after min interval");

        // ---------- عدّادات المعلقة ----------
        check(SyncLogic.pendingAfterChange(0) == 1, "pending increments");
        check(SyncLogic.pendingAfterChange(9999) == 9999, "pending capped");
        check(SyncLogic.pendingAfterUpload(3, 3) == 0, "upload settles all");
        check(SyncLogic.pendingAfterUpload(3, 5) == 2, "changes during sync stay pending");
        check(SyncLogic.pendingAfterUpload(5, 3) == 0, "settle never negative");
        check(SyncLogic.formatPendingAr(0).contains("لا تغييرات"), "pending label 0");
        check(SyncLogic.formatPendingAr(1).contains("واحد"), "pending label 1");
        check(SyncLogic.formatPendingAr(7).contains("7"), "pending label count");
        check(SyncLogic.shouldNotifyFailure(3, false), "notify at 3 failures");
        check(!SyncLogic.shouldNotifyFailure(3, true), "notify only once");
        check(!SyncLogic.shouldNotifyFailure(2, false), "no notify at 2");

        // ---------- بصمة وتحقق ----------
        String json = "{\"app\":\"mahami\",\"exported_at\":1700000001000," + "\"tasks\":[]}";
        check(SyncLogic.fingerprint(json).length() == 64, "fingerprint sha256 hex");
        check(
                SyncLogic.fingerprint(json).equals(SyncLogic.fingerprint(json)),
                "fingerprint stable");
        check(
                !SyncLogic.fingerprint(json).equals(SyncLogic.fingerprint(json + " ")),
                "fingerprint differs on change");
        check(SyncLogic.extractExportedAt(json) == 1700000001000L, "extract exported_at");
        check(
                SyncLogic.extractExportedAt("{\"tasks\":[]}") == -1,
                "extract missing exported_at = -1");
        check(SyncLogic.verifyWrite(json, json), "verify identical");
        check(
                SyncLogic.verifyWrite(json, "{ \"exported_at\" : 1700000001000, \"tasks\" : [] }"),
                "verify tolerates whitespace normalization");
        check(
                !SyncLogic.verifyWrite(json, "{\"exported_at\":1699999999000,\"tasks\":[]}"),
                "verify rejects stale read-back");
        check(!SyncLogic.verifyWrite(json, ""), "verify rejects empty read-back");
        check(!SyncLogic.verifyWrite(json, null), "verify rejects null read-back");

        // ---------- سجل: قص وتنقية وعرض ----------
        String encoded = "";
        for (int i = 0; i < 40; i++) {
            encoded =
                    SyncLogic.appendLog(
                            encoded,
                            new SyncLogic.LogEntry(
                                    now + i * 1000L, SyncLogic.LOG_SYNC, true, "حدث " + i));
        }
        List<SyncLogic.LogEntry> entries = SyncLogic.parseLog(encoded);
        check(entries.size() == SyncLogic.LOG_MAX_ENTRIES, "log trimmed to 30");
        check(entries.get(entries.size() - 1).detail.contains("39"), "log keeps newest");
        check(!entries.get(0).detail.contains("حدث 0"), "log drops oldest");
        String dirty =
                SyncLogic.sanitizeForLog(
                        "فشل content://com.google.android.apps.docs/document/abc123"
                                + " key sk-abcdefgh12345678\nسطر|ثانٍ");
        check(!dirty.contains("content://"), "log redacts content uri");
        check(!dirty.contains("sk-abcdefgh"), "log redacts api key pattern");
        check(!dirty.contains("\n") && !dirty.contains("|"), "log detail single line no separator");
        check(
                SyncLogic.sanitizeForLog("x".repeat(500)).length() <= SyncLogic.LOG_DETAIL_MAX + 1,
                "log detail length capped");
        String formatted = SyncLogic.formatLogAr(entries);
        check(formatted.contains("مزامنة ✓"), "log format type+result");
        check(formatted.indexOf("39") < formatted.indexOf("حدث 10"), "log format newest first");
        check(
                SyncLogic.formatLogAr(SyncLogic.parseLog("")).contains("لا أحداث"),
                "log format empty");
        check(
                SyncLogic.parseLog("garbage\n1|sync|1|ok").size() == 1,
                "log parse skips garbage lines");
        String roundtrip = SyncLogic.encodeLog(entries);
        check(SyncLogic.parseLog(roundtrip).size() == entries.size(), "log encode/parse roundtrip");

        // ---------- تنسيق حالة ----------
        check(SyncLogic.formatRelativeAr(now, 0).contains("لم يحدث"), "relative never");
        check(
                SyncLogic.formatRelativeAr(now, now - 30000).contains("أقل من دقيقة"),
                "relative seconds");
        check(
                SyncLogic.formatRelativeAr(now, now - 5 * 60000).contains("5 دقيقة"),
                "relative minutes");
        check(
                SyncLogic.formatRelativeAr(now, now - 3 * 3600000).contains("3 ساعة"),
                "relative hours");
        String status =
                SyncLogic.formatDetailedStatusAr(
                        now, true, now - 60000, now - 3600000, 2, 0, SyncLogic.ERROR_NONE);
        check(status.contains("آخر رفع"), "status shows upload separately");
        check(status.contains("آخر تنزيل"), "status shows download separately");
        check(status.contains("تغييران"), "status shows pending count");
        String failed =
                SyncLogic.formatDetailedStatusAr(now, true, 0, 0, 0, 4, SyncLogic.ERROR_DRIVE);
        check(failed.contains("فشل متتالٍ: 4"), "status shows failure streak");
        check(failed.contains("شبكة/Drive"), "status shows error kind");

        // ---------- نسخ تلقائي ----------
        long day = 24L * 3600000L;
        check(
                !SyncLogic.isAutoBackupDue(now, 0, SyncLogic.AUTO_BACKUP_OFF, true),
                "backup off never due");
        check(
                !SyncLogic.isAutoBackupDue(now, 0, SyncLogic.AUTO_BACKUP_DAILY, false),
                "backup without destination never due");
        check(
                SyncLogic.isAutoBackupDue(now, 0, SyncLogic.AUTO_BACKUP_DAILY, true),
                "backup first time due");
        check(
                !SyncLogic.isAutoBackupDue(
                        now, now - day + 1000, SyncLogic.AUTO_BACKUP_DAILY, true),
                "daily not due before day");
        check(
                SyncLogic.isAutoBackupDue(now, now - day, SyncLogic.AUTO_BACKUP_DAILY, true),
                "daily due at day");
        check(
                !SyncLogic.isAutoBackupDue(now, now - 6 * day, SyncLogic.AUTO_BACKUP_WEEKLY, true),
                "weekly not due at 6 days");
        check(
                SyncLogic.isAutoBackupDue(now, now - 7 * day, SyncLogic.AUTO_BACKUP_WEEKLY, true),
                "weekly due at 7 days");
        check(
                SyncLogic.sanitizeBackupIntervalDays(3) == SyncLogic.AUTO_BACKUP_OFF,
                "invalid interval sanitized to off");
        check(
                SyncLogic.backupIntervalLabelAr(SyncLogic.AUTO_BACKUP_WEEKLY).contains("أسبوعياً"),
                "backup interval label");

        System.out.println("\nكل اختبارات V5Sync نجحت: " + passed);
    }
}
