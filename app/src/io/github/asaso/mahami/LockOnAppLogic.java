package io.github.asaso.mahami;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * منطق «قفل على مهامي» الخالص (بلا أندرويد) حتى يُختبر على JVM.
 *
 * <p>مستوى داخل الوضع الصارم مستقل تماماً عن حظر التطبيقات المختارة: يعمل حتى لو كان الحظر متوقفاً
 * أو لم تُختر أي تطبيقات، وشرطه صارم + قفل مفعّل + جلسة + مرحلة عمل بدأت + وقت متبقٍّ — نفس شرط قفل
 * التعديل الصارم مضافاً إليه مفتاح القفل نفسه. مشتق من حالة الجلسة المحفوظة، فيصمد أمام إعادة تشغيل
 * العملية والتدوير، وينتهي بانتهاء مرحلة العمل (استراحة/انتهاء جلسة) تلقائياً.
 *
 * <p>الإرجاع: أي حزمة في المقدمة غير «مهامي» تُعاد فوراً إلى شاشة المؤقّت، بما فيها الرئيسية
 * (اللونشر) والأخيرة (Recents داخل SystemUI). الاستثناءات المقصودة فقط: - مكالمة واردة/جارية (حزم
 * الهاتف أثناء رنين/مكالمة فعلية). - زر الطاقة وأسطح النظام العابرة (SystemUI غير الأخيرة، قفل
 * الشاشة، مستوى الصوت، البصمة) وحوارات الأذونات ولوحة المفاتيح. - إعدادات أندرويد: الطريق الوحيد
 * لمخرج الطوارئ (تعطيل خدمة إمكانية الوصول)، فلا تُعاد؛ ومن دونها يستحيل الخروج الطارئ. - مكالمة
 * الطوارئ (حزمة الطوارئ دائماً).
 *
 * <p>حدّ صادق: التطبيق ليس مدير جهاز مالكاً (device owner)، فتثبيت الشاشة (startLockTask) تثبيت
 * عادي يمكن فكّه بإيماءة النظام، والإرجاع بخدمة إمكانية الوصول طبقة ثانية؛ وتعطيل الخدمة أو إيقاف
 * التطبيق قسراً أو مسح بياناته أو تغيير وقت الجهاز من إعدادات أندرويد يكسر القفل. لا ادعاء حبس
 * مطلق.
 */
public final class LockOnAppLogic {
    private LockOnAppLogic() {}

    /**
     * نص تأكيد بدء/تفعيل القفل (مفتاح ترجمة عربي في I18n): عدم الخروج حتى انتهاء مرحلة العمل،
     * الاستثناءات، مخرج الطوارئ الوحيد، وحدّ غياب مدير الجهاز المالك بصدق.
     */
    public static final String CONFIRM_MESSAGE_AR =
            "أثناء مرحلة التركيز لن تغادر «مهامي»: تُثبَّت الشاشة على التطبيق، وإن حاولت فتح"
                + " الرئيسية أو الأخيرة أو أي تطبيق آخر ستعود فوراً إلى المؤقّت، ولن تستطيع إيقاف"
                + " المؤقّت أو إنهاء الجلسة أو تعديل الحظر أو المؤقّت أو الصرامة أو هذا القفل حتى"
                + " تنتهي مرحلة العمل. الاستراحات غير مقفلة، ويعود القفل مع كل مرحلة عمل تالية في"
                + " الجلسة. المكالمات الواردة وزر الطاقة مستثنيان، وإعدادات أندرويد تبقى مفتوحة فقط"
                + " كطريق طوارئ. مخرج الطوارئ الوحيد: تعطيل خدمة «مهامي» من إعدادات أندرويد ←"
                + " إمكانية الوصول. بصدق: التطبيق ليس مدير جهاز مالكاً، فالتثبيت تثبيت شاشة عادي قد"
                + " يطلب النظام تأكيده ويمكن فكّه بإيماءة النظام، ثم تعيدك خدمة إمكانية الوصول؛"
                + " وإيقاف التطبيق قسراً أو مسح بياناته أو تغيير وقت الجهاز من إعدادات أندرويد يكسر"
                + " القفل.";

    /** نص قسم المساعدة عن القفل (مفتاح ترجمة عربي في I18n). */
    public static final String HELP_BODY_AR =
            "• «قفل على مهامي» مستوى داخل الوضع الصارم مستقل عن حظر التطبيقات المختارة: يعمل حتى لو"
                + " كان الحظر متوقفاً أو لم تختر تطبيقات. فعّله من إعدادات التركيز أو صفحة حظر"
                + " التطبيقات، وسيظهر تأكيد قبل بدء جلسة مقفلة يشرح كل شيء.\n"
                + "• أثناء مرحلة عمل مقفلة تُثبَّت الشاشة على «مهامي»، وإن فتحت الرئيسية أو الأخيرة"
                + " أو أي تطبيق آخر تعيدك خدمة إمكانية الوصول فوراً إلى المؤقّت. لا إيقاف ولا إنهاء"
                + " مبكر ولا تعديل للحظر أو المؤقّت أو الصرامة أو القفل نفسه، وروابط ومشاركة"
                + " واستيراد من داخل التطبيق لا تخرج بك. الاستراحات غير مقفلة، ويعود القفل مع كل"
                + " مرحلة عمل تالية.\n"
                + "• المكالمات الواردة وزر الطاقة مستثنيان. مخرج الطوارئ الوحيد: تعطيل خدمة «مهامي»"
                + " من إعدادات أندرويد ← إمكانية الوصول، لذلك تبقى إعدادات أندرويد مفتوحة كطريق"
                + " طوارئ فقط.\n"
                + "• بصدق: التطبيق ليس مدير جهاز مالكاً، فتثبيت الشاشة عادي قد يطلب النظام تأكيده"
                + " ويمكن فكّه بإيماءة النظام ثم تعيدك الخدمة؛ وإيقاف التطبيق قسراً أو مسح بياناته"
                + " أو تغيير وقت الجهاز يكسر القفل. انتهاء مرحلة العمل يفك القفل ويوقف التثبيت"
                + " تلقائياً، وإعادة تشغيل العملية أو التدوير لا تفكه.";

    /** مهلة منع تكرار الإرجاع حتى لا تتصارع الأحداث المتتالية. */
    public static final long RETURN_THROTTLE_MS = 700L;

    /** حزم الهاتف/المكالمة: مستثناة فقط أثناء رنين/مكالمة فعلية. */
    private static final Set<String> CALL_PACKAGES = new HashSet<>();

    static {
        CALL_PACKAGES.add("com.android.incallui");
        CALL_PACKAGES.add("com.android.phone");
        CALL_PACKAGES.add("com.android.server.telecom");
        CALL_PACKAGES.add("com.google.android.dialer");
        CALL_PACKAGES.add("com.samsung.android.dialer");
        CALL_PACKAGES.add("com.android.dialer");
        CALL_PACKAGES.add("com.samsung.android.incallui");
        CALL_PACKAGES.add("com.miui.incallui");
    }

    /** حوارات أذونات النظام: موافقة/رفض فقط، ليست مغادرة. */
    private static final Set<String> PERMISSION_PACKAGES = new HashSet<>();

    static {
        PERMISSION_PACKAGES.add("com.android.permissioncontroller");
        PERMISSION_PACKAGES.add("com.google.android.permissioncontroller");
        PERMISSION_PACKAGES.add("com.samsung.android.permissioncontroller");
    }

    /** هل القفل على مهامي فعّال الآن؟ */
    public static boolean isActive(
            boolean strictMode,
            boolean lockOnApp,
            boolean hasSession,
            boolean workPhase,
            boolean started,
            long remainingMs) {
        return strictMode && lockOnApp && hasSession && workPhase && started && remainingMs > 0;
    }

    /** هل صنف النافذة شاشة «الأخيرة» داخل SystemUI/اللونشر؟ */
    public static boolean isRecentsClass(String className) {
        if (className == null) return false;
        String c = className.toLowerCase(Locale.US);
        return c.contains("recents") || c.contains("overview");
    }

    public static boolean isCallPackage(String pkg) {
        return pkg != null && CALL_PACKAGES.contains(pkg);
    }

    /**
     * هل الحزمة في المقدمة مستثناة من الإرجاع؟ callActive يعني رنيناً أو مكالمة جارية فعلاً (وضع
     * الصوت)، لا مجرد فتح الهاتف يدوياً — فتح المتصل يدوياً أثناء القفل يُعاد. imePackage حزمة لوحة
     * المفاتيح الافتراضية الحالية.
     */
    public static boolean isExemptForeground(
            String pkg,
            String className,
            String ownPackage,
            String imePackage,
            boolean callActive) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(ownPackage)) return true;
        if (imePackage != null && pkg.equals(imePackage)) return true;
        // طريق مخرج الطوارئ الوحيد: إعدادات أندرويد ← إمكانية
        // الوصول ← تعطيل خدمة «مهامي». إعادتها تجعل الخروج
        // الطارئ مستحيلاً، فتُستثنى بوعي وموثقة للمستخدم.
        if ("com.android.settings".equals(pkg)) return true;
        if ("com.android.emergency".equals(pkg)) return true;
        if (PERMISSION_PACKAGES.contains(pkg)) return true;
        if ("com.android.systemui".equals(pkg) || "android".equals(pkg)) {
            // زر الطاقة/قفل الشاشة/الصوت/البصمة/الإشعارات أسطح
            // نظام عابرة؛ «الأخيرة» وحدها تُعاد فوراً.
            return !isRecentsClass(className);
        }
        if (isCallPackage(pkg)) {
            if (callActive) return true;
            // شاشة مكالمة واردة بصنفها ولو تأخر وضع الصوت
            return className != null && className.toLowerCase(Locale.US).contains("incall");
        }
        return false;
    }

    /** قرار الإرجاع الفوري إلى واجهة مهامي/المؤقّت. */
    public static boolean shouldReturn(
            boolean lockActive,
            String foregroundPackage,
            String className,
            String ownPackage,
            String imePackage,
            boolean callActive,
            long lastReturnMs,
            long nowMs) {
        if (!lockActive) return false;
        if (isExemptForeground(foregroundPackage, className, ownPackage, imePackage, callActive)) {
            return false;
        }
        return nowMs - lastReturnMs >= RETURN_THROTTLE_MS;
    }

    /**
     * حارس الإطلاق الخارجي من داخل التطبيق أثناء القفل: روابط ومشاركة ومنتقيات ملفات
     * (استيراد/صور/أصوات) وتقويم وكل نشاط بحزمة أخرى تُمنع قبل فتحها، فلا تكون تجاوزاً. تُسمح شاشات
     * إعدادات أندرويد (طريق الطوارئ) واتصال الطوارئ فقط. componentPackage null لنية ضمنية،
     * وdataString بياناتها.
     */
    public static boolean shouldBlockExternalLaunch(
            boolean lockActive,
            String componentPackage,
            String ownPackage,
            String action,
            String dataString) {
        if (!lockActive) return false;
        if (componentPackage != null) {
            return !componentPackage.equals(ownPackage);
        }
        if (action != null && action.startsWith("android.settings.")) {
            return false;
        }
        if ("android.intent.action.DIAL".equals(action)
                || "android.intent.action.CALL".equals(action)) {
            return !isEmergencyNumber(dataString);
        }
        return true;
    }

    /** رقم طوارئ في بيانات tel: (أرقام فقط بعد التنقية). */
    public static boolean isEmergencyNumber(String dataString) {
        if (dataString == null) return false;
        String digits = dataString.replaceAll("[^0-9]", "");
        return "911".equals(digits)
                || "112".equals(digits)
                || "999".equals(digits)
                || "997".equals(digits)
                || "998".equals(digits)
                || "110".equals(digits)
                || "119".equals(digits)
                || "000".equals(digits);
    }

    /**
     * حزمة لوحة المفاتيح الافتراضية من قيمة Settings.Secure.DEFAULT_INPUT_METHOD بصيغة pkg/.Service
     * أو pkg/pkg.Service؛ null عند غيابها/فسادها.
     */
    public static String parseImePackage(String flattenedComponent) {
        if (flattenedComponent == null) return null;
        String v = flattenedComponent.trim();
        int slash = v.indexOf('/');
        if (slash <= 0) return null;
        String pkg = v.substring(0, slash).trim();
        return pkg.isEmpty() ? null : pkg;
    }
}
