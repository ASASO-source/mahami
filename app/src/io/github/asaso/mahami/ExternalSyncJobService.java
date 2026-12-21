package io.github.asaso.mahami;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * خدمة المزامنة الخارجية الدورية (6.12-beta): JobScheduler كل ~6 ساعات بمرونة ساعة وشرط شبكة،
 * تُجدول من {@link ExternalSyncManager#schedulePeriodic} عند الاتصال/ التفعيل وتُلغى عند قطع
 * الاتصال أو إيقاف الدورية. النظام قد يؤجلها للبطارية/الشبكة؛ ليست مزامنة فورية ولا تُقدَّم كذلك.
 *
 * <p>إدخال المانيفست المطلوب (يدمجه المسؤول عن المانيفست):
 *
 * <pre>
 * &lt;service
 *     android:name=".ExternalSyncJobService"
 *     android:exported="true"
 *     android:permission="android.permission.BIND_JOB_SERVICE" /&gt;
 * </pre>
 *
 * لا أذونات جديدة: INTERNET وACCESS_NETWORK_STATE و RECEIVE_BOOT_COMPLETED (لـ setPersisted) موجودة
 * أصلاً.
 */
public class ExternalSyncJobService extends JobService {

    private volatile boolean stopped = false;

    @Override
    public boolean onStartJob(final JobParameters params) {
        stopped = false;
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                boolean ok;
                                try {
                                    ok =
                                            ExternalSyncManager.syncAllBlocking(
                                                    ExternalSyncJobService.this);
                                } catch (Exception e) {
                                    ok = false;
                                }
                                if (!stopped) {
                                    // إعادة جدولة بتراجع النظام عند الفشل فقط
                                    jobFinished(params, !ok);
                                }
                            }
                        },
                        "mahami-external-sync-job")
                .start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        stopped = true;
        // لا نقاطع طلبات REST جارية قسراً؛ الدمج آمن عند التكرار
        return true;
    }
}
