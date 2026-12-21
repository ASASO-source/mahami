package io.github.asaso.mahami;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * منطق حظر التطبيقات الخالص (بلا أندرويد) حتى يُختبر على JVM. الحظر لا «يوقف» التطبيق قسراً —
 * أندرويد لا يسمح بذلك — بل يعرض شاشة حظر فوقه أثناء مرحلة تركيز جارية، عبر خدمة إمكانية وصول
 * يفعّلها المستخدم بنفسه وتراقب اسم الحزمة في المقدمة فقط.
 */
public final class BlockLogic {

    private BlockLogic() {}

    /** تطبيقات تواصل شائعة للاختيار السريع: {حزمة، اسم عربي}. */
    public static final String[][] SOCIAL_APPS = {
        {"com.google.android.youtube", "يوتيوب"},
        {"com.instagram.android", "إنستغرام"},
        {"com.zhiliaoapp.musically", "تيك توك"},
        {"com.ss.android.ugc.trill", "تيك توك"},
        {"com.twitter.android", "إكس (تويتر)"},
        {"com.facebook.katana", "فيسبوك"},
        {"com.snapchat.android", "سناب شات"},
        {"com.reddit.frontpage", "ريديت"},
        {"org.telegram.messenger", "تيليغرام"},
        {"com.whatsapp", "واتساب"},
    };

    /** حزم لا تُحظر أبداً: النظام والإعدادات والهاتف والطوارئ. */
    private static final Set<String> NEVER_BLOCK = new HashSet<>();

    static {
        NEVER_BLOCK.add("com.android.settings");
        NEVER_BLOCK.add("com.android.systemui");
        NEVER_BLOCK.add("com.android.phone");
        NEVER_BLOCK.add("com.android.server.telecom");
        NEVER_BLOCK.add("com.android.emergency");
        NEVER_BLOCK.add("com.google.android.dialer");
        NEVER_BLOCK.add("com.samsung.android.dialer");
        NEVER_BLOCK.add("com.android.dialer");
        NEVER_BLOCK.add("com.android.incallui");
        NEVER_BLOCK.add("com.google.android.apps.nexuslauncher");
        NEVER_BLOCK.add("com.sec.android.app.launcher");
        NEVER_BLOCK.add("com.miui.home");
        NEVER_BLOCK.add("com.oppo.launcher");
        NEVER_BLOCK.add("com.vivo.launcher");
        NEVER_BLOCK.add("com.huawei.android.launcher");
        NEVER_BLOCK.add("android");
    }

    public static boolean isNeverBlocked(String pkg, String ownPackage) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(ownPackage)) return true;
        return NEVER_BLOCK.contains(pkg);
    }

    /**
     * كما فوق مع حزم لونشر اكتشفها النشاط من نية HOME على هذا الجهاز (قائمة NEVER_BLOCK الثابتة لا
     * تعرف لونشر كل مصنّع): حظر اللونشر يحبس المستخدم خارج شاشته الرئيسية.
     */
    public static boolean isNeverBlocked(
            String pkg, String ownPackage, Collection<String> homePackages) {
        if (isNeverBlocked(pkg, ownPackage)) return true;
        return homePackages != null && homePackages.contains(pkg);
    }

    /**
     * تنقية تحديد محفوظ من حزم لا تُحظر أبداً (تطبيقنا/النظام/ اللونشر) — قد تكون دخلته من إصدار
     * أقدم أو لونشر تغيّر. تعيد مجموعة جديدة ولا تعدّل الأصلية؛ صيغة الحفظ نفسها (مجموعة حزم) لا
     * تتغير.
     */
    public static LinkedHashSet<String> pruneNeverBlocked(
            Collection<String> blocked, String ownPackage, Collection<String> homePackages) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (blocked == null) return result;
        for (String pkg : blocked) {
            if (!isNeverBlocked(pkg, ownPackage, homePackages)) {
                result.add(pkg);
            }
        }
        return result;
    }

    public static boolean isSocialApp(String pkg) {
        if (pkg == null) return false;
        for (String[] app : SOCIAL_APPS) {
            if (app[0].equals(pkg)) return true;
        }
        return false;
    }

    public static String socialLabel(String pkg) {
        if (pkg != null) {
            for (String[] app : SOCIAL_APPS) {
                if (app[0].equals(pkg)) return app[1];
            }
        }
        return null;
    }

    // ---------- صحة خدمة إمكانية الوصول (تشخيص) ----------

    public static final int SERVICE_OK = 0;
    public static final int SERVICE_NOT_ENABLED = 1;

    /** مفعّلة في إعدادات النظام لكنها ليست عاملة الآن (قتل/توفير طاقة). */
    public static final int SERVICE_ENABLED_NOT_RUNNING = 2;

    public static final int SERVICE_BLOCK_OFF = 3;
    public static final int SERVICE_NO_APPS = 4;

    /**
     * هل خدمتنا مذكورة في قيمة ENABLED_ACCESSIBILITY_SERVICES؟ صيغ مقبولة: pkg/pkg.Class
     * وpkg/.Class، مفصولة بـ«:».
     */
    public static boolean isServiceListed(
            String enabledServicesSetting, String packageName, String className) {
        if (enabledServicesSetting == null
                || enabledServicesSetting.isEmpty()
                || packageName == null
                || className == null) {
            return false;
        }
        String full = packageName + "/" + className;
        String shortForm =
                className.startsWith(packageName + ".")
                        ? packageName + "/." + className.substring(packageName.length() + 1)
                        : null;
        for (String part : enabledServicesSetting.split(":")) {
            String entry = part.trim();
            if (full.equals(entry) || entry.equals(shortForm)) return true;
        }
        return false;
    }

    /**
     * حالة الخدمة للتشخيص: enabledInSettings من إعدادات النظام، runningNow من قائمة الخدمات العاملة
     * فعلياً (AccessibilityManager). اختلافهما = أوقفها النظام/توفير الطاقة بعد تفعيلها، وتحتاج
     * إعادة تفعيل يدوية من الإعدادات — لا يستطيع التطبيق إعادة تشغيلها بنفسه.
     */
    public static int serviceHealth(
            boolean enabledInSettings, boolean runningNow, boolean blockEnabled, int blockedCount) {
        if (!enabledInSettings) return SERVICE_NOT_ENABLED;
        if (!runningNow) return SERVICE_ENABLED_NOT_RUNNING;
        if (!blockEnabled) return SERVICE_BLOCK_OFF;
        if (blockedCount <= 0) return SERVICE_NO_APPS;
        return SERVICE_OK;
    }

    /** نص تشخيص عربي واضح لكل حالة خدمة. */
    public static String serviceHealthTextAr(int health) {
        switch (health) {
            case SERVICE_OK:
                return "الحالة: الخدمة مفعّلة وعاملة ✓ — الحظر جاهز أثناء التركيز";
            case SERVICE_ENABLED_NOT_RUNNING:
                return "الحالة: الخدمة مفعّلة في إعدادات أندرويد لكنها لا تعمل "
                        + "الآن — غالباً أوقفها النظام أو توفير الطاقة. "
                        + "أعد تفعيلها: افتح الإعدادات، أطفئ «مهامي» ثم "
                        + "شغّلها، واجعل بطارية التطبيق «غير مقيدة» إن تكرر.";
            case SERVICE_BLOCK_OFF:
                return "الحالة: الخدمة عاملة، لكن «تفعيل الحظر أثناء "
                        + "التركيز» متوقف — لن تظهر شاشة الحظر.";
            case SERVICE_NO_APPS:
                return "الحالة: الخدمة عاملة والحظر مفعّل، لكن لم تُختر " + "تطبيقات محظورة بعد.";
            case SERVICE_NOT_ENABLED:
            default:
                return "الحالة: الخدمة غير مفعّلة — الحظر لن يعمل حتى "
                        + "تفعّلها من إعدادات إمكانية الوصول.";
        }
    }

    /**
     * قرار الحظر: فقط إن كان الحظر مفعّلاً، ومرحلة عمل جارية الآن (لا استراحة ولا إيقاف مؤقت)،
     * والحزمة مختارة وغير مستثناة، ومرّت مهلة منع التكرار منذ آخر شاشة حظر.
     */
    public static boolean shouldBlock(
            String foregroundPackage,
            Set<String> blocked,
            boolean blockEnabled,
            boolean workPhaseRunning,
            String ownPackage,
            long lastBlockLaunchMs,
            long nowMs) {
        if (!blockEnabled || !workPhaseRunning) return false;
        if (blocked == null || foregroundPackage == null) return false;
        if (isNeverBlocked(foregroundPackage, ownPackage)) return false;
        if (!blocked.contains(foregroundPackage)) return false;
        return nowMs - lastBlockLaunchMs >= 1500;
    }
}
