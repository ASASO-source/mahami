import io.github.asaso.mahami.BackupManager;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.LockOnAppLogic;
import io.github.asaso.mahami.StrictLockLogic;

import java.util.HashMap;
import java.util.Map;

/**
 * اختبارات JVM لـ«قفل على مهامي» داخل الوضع الصارم: شرط التفعيل المستقل عن حظر التطبيقات، قرار
 * الإرجاع واستثناءاته (مكالمة واردة/زر طاقة/إعدادات الطوارئ/لوحة مفاتيح)، حارس الإطلاق الخارجي
 * (روابط/مشاركة/استيراد)، عدم تسرب مفاتيح الصرامة والقفل عبر استيراد النسخ الاحتياطي، وترجمة النصوص
 * الجديدة للغات الست.
 */
public class LockOnAppTest {
    static int checks = 0;

    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        String own = "io.github.asaso.mahami";
        long now = 1_000_000L;

        // شرط القفل: صارم + قفل + جلسة + عمل + بدأت + وقت متبقٍّ
        ok(LockOnAppLogic.isActive(true, true, true, true, true, 60000), "locked active");
        ok(!LockOnAppLogic.isActive(false, true, true, true, true, 60000), "not strict");
        ok(!LockOnAppLogic.isActive(true, false, true, true, true, 60000), "lock off");
        ok(!LockOnAppLogic.isActive(true, true, false, true, true, 60000), "no session");
        ok(!LockOnAppLogic.isActive(true, true, true, false, true, 60000), "break unlocked");
        ok(!LockOnAppLogic.isActive(true, true, true, true, false, 60000), "not started");
        ok(!LockOnAppLogic.isActive(true, true, true, true, true, 0), "time ended unlocks");
        // استقلال عن الحظر: الشرط لا يعرف blockEnabled/قائمة
        // محظورة أصلاً، وقفل التعديل الصارم القائم كما هو
        ok(StrictLockLogic.isEditLocked(true, true, true, true, 60000), "edit lock unchanged");

        // إرجاع: رئيسية/أخيرة/أي تطبيق آخر
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.miui.home",
                        "com.miui.home.launcher.Launcher",
                        own,
                        null,
                        false,
                        0,
                        now),
                "home returns");
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.google.android.youtube",
                        "com.google.android.youtube.HomeActivity",
                        own,
                        null,
                        false,
                        0,
                        now),
                "other app returns");
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.android.systemui",
                        "com.android.systemui.recents.RecentsActivity",
                        own,
                        null,
                        false,
                        0,
                        now),
                "recents returns");
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.sec.android.app.launcher",
                        "com.android.quickstep.RecentsActivity",
                        own,
                        null,
                        false,
                        0,
                        now),
                "launcher recents returns");
        ok(
                !LockOnAppLogic.shouldReturn(false, "com.whatsapp", "X", own, null, false, 0, now),
                "inactive no return");
        ok(
                !LockOnAppLogic.shouldReturn(true, own, "FocusActivity", own, null, false, 0, now),
                "own app stays");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true, "com.whatsapp", "X", own, null, false, now - 100, now),
                "throttle");
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.whatsapp",
                        "X",
                        own,
                        null,
                        false,
                        now - LockOnAppLogic.RETURN_THROTTLE_MS,
                        now),
                "throttle elapsed");

        // استثناءات: طاقة/أسطح نظام، مكالمة، إعدادات طوارئ، IME
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.android.systemui",
                        "com.android.systemui.globalactions.GlobalActionsDialog",
                        own,
                        null,
                        false,
                        0,
                        now),
                "power menu exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "android",
                        "com.android.server.power.PowerManagerService",
                        own,
                        null,
                        false,
                        0,
                        now),
                "android power exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.android.incallui",
                        "com.android.incallui.InCallActivity",
                        own,
                        null,
                        true,
                        0,
                        now),
                "incoming call exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.google.android.dialer",
                        "com.google.android.dialer.main.MainActivity",
                        own,
                        null,
                        true,
                        0,
                        now),
                "dialer during call exempt");
        ok(
                LockOnAppLogic.shouldReturn(
                        true,
                        "com.google.android.dialer",
                        "com.google.android.dialer.main.MainActivity",
                        own,
                        null,
                        false,
                        0,
                        now),
                "manual dialer returns");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true, "com.android.emergency", "EmergencyDialer", own, null, false, 0, now),
                "emergency dialer exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.android.settings",
                        "com.android.settings.Settings",
                        own,
                        null,
                        false,
                        0,
                        now),
                "settings emergency route exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.google.android.inputmethod.latin",
                        "InputMethod",
                        own,
                        "com.google.android.inputmethod.latin",
                        false,
                        0,
                        now),
                "keyboard exempt");
        ok(
                !LockOnAppLogic.shouldReturn(
                        true,
                        "com.android.permissioncontroller",
                        "GrantPermissions",
                        own,
                        null,
                        false,
                        0,
                        now),
                "permission dialog exempt");
        ok(
                !LockOnAppLogic.shouldReturn(true, null, null, own, null, false, 0, now),
                "null package no fight");

        // تحليل حزمة لوحة المفاتيح
        ok(
                "com.example.ime"
                        .equals(LockOnAppLogic.parseImePackage("com.example.ime/.LatinIME")),
                "ime short form");
        ok(
                "com.example.ime"
                        .equals(
                                LockOnAppLogic.parseImePackage(
                                        "com.example.ime/com.example.ime.LatinIME")),
                "ime long");
        ok(LockOnAppLogic.parseImePackage(null) == null, "ime null");
        ok(LockOnAppLogic.parseImePackage("garbage") == null, "ime garbage");

        // حارس الإطلاق الخارجي من داخل التطبيق
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.VIEW", "https://example.com"),
                "link blocked");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.SEND", null),
                "share blocked");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.CHOOSER", null),
                "chooser blocked");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.OPEN_DOCUMENT", null),
                "import picker blocked");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.CREATE_DOCUMENT", null),
                "export picker blocked");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, "com.whatsapp", own, "android.intent.action.MAIN", null),
                "other component blocked");
        ok(
                !LockOnAppLogic.shouldBlockExternalLaunch(
                        true, own, own, "android.intent.action.MAIN", null),
                "own component allowed");
        ok(
                !LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.settings.ACCESSIBILITY_SETTINGS", null),
                "accessibility settings allowed");
        ok(
                !LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.DIAL", "tel:112"),
                "emergency dial allowed");
        ok(
                LockOnAppLogic.shouldBlockExternalLaunch(
                        true, null, own, "android.intent.action.DIAL", "tel:5551234"),
                "ordinary dial blocked");
        ok(
                !LockOnAppLogic.shouldBlockExternalLaunch(
                        false, null, own, "android.intent.action.VIEW", "https://example.com"),
                "inactive launch allowed");

        // استيراد نسخة: مفاتيح الصرامة/القفل لا تمر قائمة السماح
        Map<String, Object> raw = new HashMap<>();
        raw.put("focus_strict", Boolean.FALSE);
        raw.put("focus_lock_on_app", Boolean.FALSE);
        raw.put("block_enabled", Boolean.FALSE);
        Map<String, Object> clean = BackupManager.sanitizeSettings(raw);
        ok(!clean.containsKey("focus_strict"), "import cannot clear strict");
        ok(!clean.containsKey("focus_lock_on_app"), "import cannot clear lock");
        ok(clean.containsKey("block_enabled"), "block setting still sanitized through");

        // نصوص جديدة مترجمة للغات الخمس غير العربية
        String[] keys = {
            "قفل على مهامي (داخل الوضع الصارم)",
            "مستوى مستقل عن حظر التطبيقات المختارة: يعمل حتى لو كان الحظر متوقفاً أو لم تختر"
                + " تطبيقات. أثناء مرحلة عمل صارمة تُثبَّت الشاشة على مهامي ويعيدك التطبيق فوراً إن"
                + " حاولت فتح غيره.",
            "تفعيل القفل على مهامي الآن؟",
            "تفعيل القفل على مهامي",
            "بدء جلسة مقفلة على مهامي؟",
            "بدء الجلسة المقفلة",
            LockOnAppLogic.CONFIRM_MESSAGE_AR,
            "القفل على مهامي مفعّل: لن تغادر التطبيق حتى تنتهي مرحلة التركيز، ولا إيقاف أو إنهاء أو"
                + " تعديل. المكالمات الواردة وزر الطاقة مستثنيان. مخرج الطوارئ الوحيد: تعطيل خدمة"
                + " «مهامي» من إعدادات أندرويد ← إمكانية الوصول.",
            "القفل على مهامي مفعّل: لا مغادرة حتى تنتهي مرحلة التركيز",
            "القفل على مهامي يحتاج خدمة إمكانية الوصول: فعّل خدمة «مهامي» ليعيدك التطبيق فوراً إن"
                + " حاولت فتح غيره أثناء مرحلة عمل صارمة.",
            "خدمة إمكانية الوصول مفعّلة في الإعدادات لكنها لا تعمل الآن، فالقفل على مهامي ناقص: أعد"
                + " تفعيلها من إعدادات أندرويد ← إمكانية الوصول.",
            "القفل على مهامي جاهز: خدمة إمكانية الوصول عاملة، وسيُثبَّت التطبيق ويعيدك إليه أثناء"
                + " مرحلة عمل صارمة.",
            "قفل على مهامي داخل الوضع الصارم",
            LockOnAppLogic.HELP_BODY_AR,
        };
        for (String key : keys) {
            for (String lang : new String[] {"en", "fr", "es", "tr", "ur"}) {
                ok(
                        I18n.hasTranslation(lang, key),
                        "translated " + lang + ": " + key.substring(0, Math.min(24, key.length())));
                ok(!I18n.translate(lang, key).equals(key), "not arabic fallback " + lang);
            }
        }
        // التأكيد يوثق مخرج الطوارئ وحد مدير الجهاز بالعربية
        ok(
                LockOnAppLogic.CONFIRM_MESSAGE_AR.contains("مخرج الطوارئ الوحيد"),
                "confirm emergency exit");
        ok(
                LockOnAppLogic.CONFIRM_MESSAGE_AR.contains("ليس مدير جهاز مالكاً"),
                "confirm device owner limit");
        ok(LockOnAppLogic.HELP_BODY_AR.contains("تعطيل خدمة «مهامي»"), "help emergency exit");

        System.out.println("LockOnAppTest: " + checks + " checks OK");
    }
}
