package io.github.asaso.mahami;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * خدمة المزامنة الدورية (5.0): JobScheduler كل ~6 ساعات بمرونة ساعة، تُجدول من
 * SyncManager.schedulePeriodicSync عند الربط/الفتح/تفعيل النسخ التلقائي وتُلغى عند فك الربط وتعطيل
 * النسخ.
 *
 * <p>بلا شرط شبكة صارم عمداً: ملف المزامنة SAF محلي عبر مزوّد Google Drive، فقراءته وكتابته والتحقق
 * منه والنسخ الاحتياطي كلها ممكنة دون اتصال، وتطبيق Drive نفسه يرفع/ينزّل عند عودة الشبكة. اشتراط
 * NETWORK_TYPE_ANY كان سيؤجل حتى الكتابة المحلية وإثبات الحياة.
 *
 * <p>الدمج المطلوب في AndroidManifest (داخل application):
 *
 * <pre>
 * &lt;service
 *     android:name=".SyncJobService"
 *     android:exported="true"
 *     android:permission="android.permission.BIND_JOB_SERVICE" /&gt;
 * </pre>
 *
 * لا أذونات جديدة: RECEIVE_BOOT_COMPLETED موجود أصلاً (لـ setPersisted) وPOST_NOTIFICATIONS موجود
 * (إشعار الفشل المتكرر اختياري).
 */
public class SyncJobService extends JobService {

    private volatile Thread worker;
    private volatile boolean stopped = false;

    @Override
    public boolean onStartJob(final JobParameters params) {
        stopped = false;
        worker =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                boolean syncOk = true;
                                boolean backupOk = true;
                                try {
                                    // مزامنة عادية بلا قسر: تكتب إن وجدت معلقات/اختلافاً،
                                    // وتقرأ تحديثات مساعدي حتى والتطبيق مغلق منذ مدة.
                                    syncOk =
                                            SyncManager.syncBlocking(
                                                    SyncJobService.this, false, "دورية");
                                    backupOk =
                                            SyncManager.maybeAutoBackupBlocking(
                                                    SyncJobService.this);
                                } catch (Exception ignored) {
                                    syncOk = false;
                                }
                                if (!stopped) {
                                    // إعادة جدولة بتراجع النظام عند الفشل فقط؛ الدورية
                                    // نفسها مستمرة في الحالتين (setPeriodic).
                                    jobFinished(params, !(syncOk && backupOk));
                                }
                            }
                        },
                        "mahami-sync-job");
        worker.start();
        return true; // عمل غير متزامن على خيط خلفي
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        stopped = true;
        // لا نقاطع كتابة ملف جارية قسراً؛ نطلب إعادة الجدولة بتراجع
        // النظام، والمزامنة نفسها آمنة عند التكرار (دمج + تحقق).
        return true;
    }
}
