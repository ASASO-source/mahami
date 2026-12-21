package io.github.asaso.mahami;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * غلاف أندرويد لـ«قفل على مهامي»: تثبيت الشاشة (startLockTask) أثناء مرحلة عمل صارمة مقفلة، وفكّه
 * عند انتهاء الوقت، وحارس الإطلاق الخارجي من داخل التطبيق (روابط/مشاركة/منتقيات). الإرجاع عند فتح
 * تطبيق آخر في FocusAccessibilityService، والقرارات الخالصة في LockOnAppLogic.
 *
 * <p>التثبيت مرة واحدة لكل مرحلة عمل: إن فكّه المستخدم بإيماءة النظام (حدّ صادق: لسنا مدير جهاز
 * مالكاً) لا نعيد تثبيته في المرحلة نفسها حتى يبقى طريق مخرج الطوارئ عبر إعدادات أندرويد ← إمكانية
 * الوصول ممكناً، وتبقى طبقة الإرجاع عاملة. إعادة تشغيل العملية تنسى هذا الكبح فتثبّت من جديد،
 * والتدوير لا يغيّر شيئاً (النشاط لا يُعاد إنشاؤه أصلاً).
 */
public final class LockOnApp {
    private LockOnApp() {}

    /** مرحلة ثبّتنا فيها أو كُبحت إعادة تثبيتها (ذاكرة عملية). */
    private static long pinnedPhaseId = Long.MIN_VALUE;

    /** القفل فعّال بعد حسم أي انتقال مرحلة مستحق. */
    public static boolean isActiveNow(Context context) {
        FocusStore.advanceIfDue(context);
        return FocusStore.lockOnAppActive(context);
    }

    /**
     * يزامن تثبيت الشاشة مع حالة القفل: يثبّت عند بدء مرحلة مقفلة، ويوقف التثبيت الذي بدأناه فور
     * انتهاء الوقت/بدء الاستراحة. آمن للاستدعاء المتكرر (onResume ونبض المؤقّت).
     */
    public static void applyPinning(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        boolean active = isActiveNow(activity);
        ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        int mode = am == null ? ActivityManager.LOCK_TASK_MODE_NONE : am.getLockTaskModeState();
        if (active) {
            long phaseId = FocusStore.phaseId(activity);
            if (mode != ActivityManager.LOCK_TASK_MODE_NONE) {
                // مثبّت أصلاً (منا قبل إعادة العملية أو يدوياً):
                // نتبنّاه لنفكّه عند انتهاء الوقت.
                pinnedPhaseId = phaseId;
                if (!AppPrefs.lockPinStarted(activity)) {
                    AppPrefs.setLockPinStarted(activity, true);
                }
                return;
            }
            if (pinnedPhaseId == phaseId) return;
            pinnedPhaseId = phaseId;
            try {
                activity.startLockTask();
                AppPrefs.setLockPinStarted(activity, true);
            } catch (Exception ignored) {
                // جهاز/سياسة ترفض التثبيت: طبقة إمكانية الوصول
                // وحدها تعيد المستخدم، ولا ينكسر المؤقّت.
            }
        } else {
            pinnedPhaseId = Long.MIN_VALUE;
            if (AppPrefs.lockPinStarted(activity)) {
                AppPrefs.setLockPinStarted(activity, false);
                if (mode != ActivityManager.LOCK_TASK_MODE_NONE) {
                    try {
                        activity.stopLockTask();
                    } catch (Exception ignored) {
                        // فكّه المستخدم أصلاً بإيماءة النظام
                    }
                }
            }
        }
    }

    /**
     * true إن مُنع إطلاق خارجي أثناء القفل (رابط/مشاركة/منتقي ملفات/نشاط تطبيق آخر) مع تنبيه
     * للمستخدم. شاشات إعدادات أندرويد واتصال الطوارئ مسموحة (LockOnAppLogic).
     */
    public static boolean blockExternalLaunch(Activity activity, Intent intent) {
        if (activity == null || intent == null) return false;
        if (!AppPrefs.lockOnApp(activity)) return false;
        if (!isActiveNow(activity)) return false;
        ComponentName component = intent.getComponent();
        String componentPackage = component == null ? null : component.getPackageName();
        String data = intent.getDataString();
        if (!LockOnAppLogic.shouldBlockExternalLaunch(
                true, componentPackage, activity.getPackageName(), intent.getAction(), data)) {
            return false;
        }
        Toast.makeText(
                        activity,
                        I18n.t(
                                activity,
                                "القفل على مهامي مفعّل: لا مغادرة حتى تنتهي مرحلة التركيز"),
                        Toast.LENGTH_SHORT)
                .show();
        return true;
    }

    /**
     * دخول من خارج التطبيق (مشاركة/رابط OAuth) أثناء القفل: لا يُعالج المحتوى الوارد، بل يُعاد
     * المستخدم لشاشة المؤقّت. true إن تولّى القفل الأمر وعلى المستدعي الإنهاء.
     */
    public static boolean redirectEntryIfLocked(Activity activity) {
        if (activity == null || !AppPrefs.lockOnApp(activity)) {
            return false;
        }
        if (!isActiveNow(activity)) return false;
        Toast.makeText(
                        activity,
                        I18n.t(
                                activity,
                                "القفل على مهامي مفعّل: لا مغادرة حتى تنتهي مرحلة التركيز"),
                        Toast.LENGTH_SHORT)
                .show();
        Intent focus = new Intent(activity, FocusActivity.class);
        focus.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(focus);
        activity.finish();
        return true;
    }
}
