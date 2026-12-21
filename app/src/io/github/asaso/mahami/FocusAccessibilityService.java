package io.github.asaso.mahami;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;

/**
 * خدمة إمكانية وصول لحظر التطبيقات المختارة أثناء مرحلة تركيز جارية.
 *
 * <p>الخصوصية: تراقب الخدمة اسم حزمة التطبيق الذي ينتقل إلى المقدمة فقط (حدث
 * TYPE_WINDOW_STATE_CHANGED)، ولا تقرأ محتوى الشاشة إطلاقاً (canRetrieveWindowContent=false في ملف
 * الإعدادات)، ولا تجمع أو ترسل أي بيانات. يفعّلها المستخدم بنفسه من إعدادات أندرويد، ويمكنه تعطيلها
 * من هناك في أي وقت — هذا مخرج الطوارئ الدائم حتى في الوضع الصارم.
 *
 * <p>الحظر لا يوقف التطبيق قسراً (أندرويد لا يسمح بذلك)؛ بل يعرض شاشة حظر كاملة فوقه حتى تنتهي
 * مرحلة التركيز.
 *
 * <p>«قفل على مهامي» (داخل الصارم، مستقل عن الحظر): أثناء مرحلة عمل مقفلة يعيد أي تطبيق آخر —
 * رئيسية/أخيرة/فتح غير مهامي — فوراً إلى شاشة المؤقّت، باستثناء مكالمة واردة وأسطح زر الطاقة
 * وإعدادات أندرويد (طريق مخرج الطوارئ: تعطيل هذه الخدمة نفسها). القرارات في LockOnAppLogic،
 * والتثبيت في LockOnApp.
 */
public class FocusAccessibilityService extends AccessibilityService {

    /**
     * هل الخدمة عاملة فعلياً الآن (لا مجرد مفعّلة في الإعدادات)؟ من قائمة AccessibilityManager
     * للخدمات المتصلة؛ اختلافها عن إعداد ENABLED_ACCESSIBILITY_SERVICES يعني قتل نظام/توفير طاقة.
     */
    public static boolean isRunningNow(android.content.Context context) {
        try {
            android.view.accessibility.AccessibilityManager manager =
                    (android.view.accessibility.AccessibilityManager)
                            context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
            if (manager == null) return false;
            java.util.List<android.accessibilityservice.AccessibilityServiceInfo> running =
                    manager.getEnabledAccessibilityServiceList(
                            android.accessibilityservice.AccessibilityServiceInfo
                                    .FEEDBACK_ALL_MASK);
            if (running == null) return false;
            String own = context.getPackageName();
            for (android.accessibilityservice.AccessibilityServiceInfo info : running) {
                if (info != null
                        && info.getResolveInfo() != null
                        && info.getResolveInfo().serviceInfo != null
                        && own.equals(info.getResolveInfo().serviceInfo.packageName)
                        && FocusAccessibilityService.class
                                .getName()
                                .equals(info.getResolveInfo().serviceInfo.name)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            // تشخيص فقط؛ غياب الجواب يعامل كغير عاملة ليعرض الإرشاد
        }
        return false;
    }

    /** هل الخدمة مفعّلة في إعدادات النظام (بصرف النظر عن عملها الآن)؟ */
    public static boolean isEnabledInSettings(android.content.Context context) {
        String setting =
                android.provider.Settings.Secure.getString(
                        context.getContentResolver(),
                        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return BlockLogic.isServiceListed(
                setting, context.getPackageName(), FocusAccessibilityService.class.getName());
    }

    /** وقت آخر إطلاق لشاشة الحظر (مهلة منع التكرار في BlockLogic). */
    private long lastLaunchMs = 0;

    /** وقت آخر إرجاع لقفل مهامي (مهلة LockOnAppLogic). */
    private long lastReturnMs = 0;

    /**
     * آخر حزمة/صنف في المقدمة لفحص دوري يلتقط بدء مرحلة مقفلة تلقائياً أثناء بقاء المستخدم في تطبيق
     * آخر.
     */
    private String lastForegroundPackage;

    private String lastForegroundClass;
    private final Handler lockHandler = new Handler(Looper.getMainLooper());
    private final Runnable lockTicker =
            new Runnable() {
                @Override
                public void run() {
                    checkLockReturn();
                    lockHandler.postDelayed(this, 3000L);
                }
            };

    /** آخر نبض محفوظ (خنق كتابة التفضيلات لدقيقة). */
    private long lastHeartbeatMs = 0;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        lastHeartbeatMs = System.currentTimeMillis();
        AppPrefs.recordBlockServiceSeen(this);
        lockHandler.removeCallbacks(lockTicker);
        lockHandler.postDelayed(lockTicker, 3000L);
    }

    @Override
    public void onDestroy() {
        lockHandler.removeCallbacks(lockTicker);
        // قد لا تُستدعى عند قتل النظام؛ التشخيص يعتمد قائمة الخدمات
        // العاملة فعلياً، والنبض مجرد آخر ظهور معروف.
        AppPrefs.recordBlockServiceSeen(this);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        long heartbeatNow = System.currentTimeMillis();
        if (heartbeatNow - lastHeartbeatMs >= 60_000L) {
            lastHeartbeatMs = heartbeatNow;
            AppPrefs.recordBlockServiceSeen(this);
        }
        if (event == null) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkgChars = event.getPackageName();
        if (pkgChars == null) return;
        String foregroundPackage = pkgChars.toString();
        CharSequence classChars = event.getClassName();
        lastForegroundPackage = foregroundPackage;
        lastForegroundClass = classChars == null ? null : classChars.toString();
        String ownPackage = getPackageName();
        if (foregroundPackage.equals(ownPackage)) return;

        // قفل على مهامي أولاً ومستقلاً عن الحظر: إرجاع فوري
        // لشاشة المؤقّت من الرئيسية/الأخيرة/أي تطبيق آخر.
        if (AppPrefs.lockOnApp(this)
                && maybeReturnToFocus(foregroundPackage, lastForegroundClass)) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        boolean block =
                BlockLogic.shouldBlock(
                        foregroundPackage,
                        AppPrefs.blockedPackages(this),
                        AppPrefs.blockEnabled(this),
                        FocusStore.isWorkPhaseRunning(this),
                        ownPackage,
                        lastLaunchMs,
                        nowMs);
        if (!block) return;

        lastLaunchMs = nowMs;
        Intent intent = new Intent(this, BlockActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("blocked_package", foregroundPackage);
        intent.putExtra("blocked_label", labelFor(foregroundPackage));
        startActivity(intent);
    }

    /**
     * فحص دوري خفيف: مرحلة عمل مقفلة بدأت تلقائياً (بعد استراحة) والمستخدم في تطبيق آخر بلا حدث
     * نافذة جديد، أو حدث فاتنا. بلا قفل مفعّل لا عمل إلا إعادة الجدولة.
     */
    private void checkLockReturn() {
        if (!AppPrefs.lockOnApp(this)) return;
        if (lastForegroundPackage == null || lastForegroundPackage.equals(getPackageName())) {
            return;
        }
        maybeReturnToFocus(lastForegroundPackage, lastForegroundClass);
    }

    /** true إن أُعيد المستخدم الآن إلى شاشة المؤقّت. */
    private boolean maybeReturnToFocus(String foregroundPackage, String className) {
        long nowMs = System.currentTimeMillis();
        boolean active = LockOnApp.isActiveNow(this);
        if (!LockOnAppLogic.shouldReturn(
                active,
                foregroundPackage,
                className,
                getPackageName(),
                imePackage(),
                callActive(),
                lastReturnMs,
                nowMs)) {
            return false;
        }
        lastReturnMs = nowMs;
        Intent intent = new Intent(this, FocusActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        return true;
    }

    /** حزمة لوحة المفاتيح الافتراضية الحالية (مستثناة دائماً). */
    private String imePackage() {
        try {
            return LockOnAppLogic.parseImePackage(
                    android.provider.Settings.Secure.getString(
                            getContentResolver(),
                            android.provider.Settings.Secure.DEFAULT_INPUT_METHOD));
        } catch (Exception ignored) {
            return null;
        }
    }

    /** رنين/مكالمة فعلية من وضع الصوت، بلا إذن هاتف جديد. */
    private boolean callActive() {
        try {
            AudioManager audio =
                    (AudioManager) getSystemService(android.content.Context.AUDIO_SERVICE);
            if (audio == null) return false;
            int mode = audio.getMode();
            return mode == AudioManager.MODE_RINGTONE
                    || mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** اسم التطبيق المعروض: من PackageManager، وإلا الاسم العربي المعروف، وإلا الحزمة. */
    private String labelFor(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(info);
            if (label != null && label.length() > 0) return label.toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            // نكمل بالبدائل أدناه
        }
        String social = BlockLogic.socialLabel(pkg);
        return social != null ? I18n.t(this, social) : pkg;
    }

    @Override
    public void onInterrupt() {
        // لا شيء: الخدمة لا تنطق ولا تعرض تغذية راجعة.
    }
}
