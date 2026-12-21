import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.PermissionsPromptLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لقائمة الصلاحيات المنبثقة (0.6.34): حقبة الإصدار الكبرى وحراس العرض التلقائي
 * (معالج/قفل/ قفل صارم/رابط وارد/اكتمال)، محفّزات الصفوف، حالة كل صف وفعله عبر إصدارات أندرويد
 * والرفض الدائم، ربط المصدر (Base/Settings/حوار بلا أذونات واسعة)، واكتمال ترجمة المفاتيح الجديدة
 * بست لغات. منح الأذونات فعلياً والعودة من صفحات النظام على الجهاز فقط.
 */
public class V0634PermissionsPromptTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String read(String path) throws Exception {
        File f = new File(path);
        if (!f.isFile()) {
            f = new File("workspace/android-tasks-app/" + path);
        }
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testEpoch();
        System.out.println("epoch ok: " + passed);
        testShouldPrompt();
        System.out.println("shouldPrompt ok: " + passed);
        testRowStatesAndActions();
        System.out.println("rows ok: " + passed);
        testSourceWiring();
        System.out.println("wiring ok: " + passed);
        testI18n();
        System.out.println("V0634PermissionsPromptTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testEpoch() {
        check(PermissionsPromptLogic.epochForVersionName("0.6.34") == 6, "حقبة 0.6.34");
        check(
                PermissionsPromptLogic.epochForVersionName("0.6.35") == 6,
                "إصلاح صغير لا حقبة جديدة");
        check(PermissionsPromptLogic.epochForVersionName("0.7.0") == 7, "ترقية كبرى 0.7");
        check(PermissionsPromptLogic.epochForVersionName("1.0") == 100, "حقبة 1.0");
        check(PermissionsPromptLogic.epochForVersionName("1.2.3") == 102, "حقبة 1.2");
        check(
                PermissionsPromptLogic.epochForVersionName("0.6.34-beta") == 6,
                "لاحقة لا تكسر الحقبة");
        check(PermissionsPromptLogic.epochForVersionName(null) == 0, "اسم غائب حقبة صفر");
        check(PermissionsPromptLogic.epochForVersionName("") == 0, "اسم فارغ حقبة صفر");
        check(PermissionsPromptLogic.epochForVersionName("beta") == 0, "اسم غير رقمي حقبة صفر");
    }

    /** عرض أساسي صالح: أول مرة، معالج منتهٍ، صلاحية ناقصة. */
    private static boolean basePrompt() {
        return PermissionsPromptLogic.shouldPrompt(-1, 6, true, false, false, false, 1, false);
    }

    private static void testShouldPrompt() {
        check(basePrompt(), "أول عرض بعد تثبيت/ترقية مع نقص");
        check(
                !PermissionsPromptLogic.shouldPrompt(6, 6, true, false, false, false, 2, false),
                "نفس الحقبة بعد إغلاق: لا إزعاج كل فتح");
        check(
                PermissionsPromptLogic.shouldPrompt(6, 7, true, false, false, false, 1, false),
                "حقبة كبرى جديدة تعيد العرض عند النقص");
        check(
                !PermissionsPromptLogic.shouldPrompt(7, 6, true, false, false, false, 1, false),
                "رجوع إصدار لا يعيد العرض");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, false, false, false, false, 1, false),
                "قبل معالج الإعداد: تأجيل لا كسر للمعالج");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, true, true, false, false, 1, false),
                "قفل تطبيق مطلوب: لا حوار فوق القفل");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, true, false, true, false, 1, false),
                "قفل صارم على مهامي: تأجيل");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, true, false, false, true, 1, false),
                "رابط وارد مشغول: تأجيل");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, true, false, false, false, 0, false),
                "كل الأساسية مفعّلة: لا عرض");
        check(
                !PermissionsPromptLogic.shouldPrompt(-1, 6, true, false, false, false, 1, true),
                "حوار قائم: لا مضاعفة");

        // المحفّزات: أساسية أربعة، وصول/ملفات لا تحفّز وحدها
        check(
                PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_NOTIFICATIONS),
                "إشعارات تحفّز");
        check(
                PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_EXACT_ALERTS),
                "دقيق يحفّز");
        check(
                PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_BATTERY),
                "بطارية تحفّز");
        check(
                PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_MICROPHONE),
                "ميكروفون يحفّز");
        check(
                !PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_FILES),
                "ملفات لا تحفّز (بلا إذن)");
        check(
                !PermissionsPromptLogic.triggersPrompt(PermissionsPromptLogic.ROW_ACCESSIBILITY),
                "وصول اختياري لا يحفّز وحده");
        check(PermissionsPromptLogic.ROW_COUNT == 6, "ستة صفوف");

        check(
                PermissionsPromptLogic.missingTriggerCount(false, false, false, false) == 0,
                "لا نقص");
        check(PermissionsPromptLogic.missingTriggerCount(true, true, true, true) == 4, "نقص كامل");
        check(
                PermissionsPromptLogic.missingTriggerCount(true, false, true, false) == 2,
                "نقص جزئي");

        // نقص الإشعارات/الدقيق بحسب إصدار أندرويد
        check(!PermissionsPromptLogic.notificationsMissing(32, false), "قبل 13 لا إذن إشعارات");
        check(PermissionsPromptLogic.notificationsMissing(33, false), "13 بلا إذن ناقص");
        check(!PermissionsPromptLogic.notificationsMissing(33, true), "13 مع إذن كامل");
        check(!PermissionsPromptLogic.exactMissing(30, false), "قبل 12 لا إذن دقيق");
        check(PermissionsPromptLogic.exactMissing(31, false), "12 بلا إذن دقيق ناقص");
        check(!PermissionsPromptLogic.exactMissing(31, true), "12 مع إذن كامل");
    }

    private static void testRowStatesAndActions() {
        // إذن وقت تشغيل: طلب مباشر ثم إعدادات عند رفض دائم
        check(
                PermissionsPromptLogic.runtimeAction(true, false, false)
                        == PermissionsPromptLogic.ACTION_NONE,
                "ممنوح: لا زر");
        check(
                PermissionsPromptLogic.runtimeAction(false, false, false)
                        == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME,
                "لم يُطلب: طلب مباشر");
        check(
                PermissionsPromptLogic.runtimeAction(false, true, true)
                        == PermissionsPromptLogic.ACTION_REQUEST_RUNTIME,
                "رفض قابل لإعادة الطلب: طلب مباشر");
        check(
                PermissionsPromptLogic.runtimeAction(false, true, false)
                        == PermissionsPromptLogic.ACTION_OPEN_SYSTEM,
                "رفض دائم: إعدادات نظام لا طلب صامت");

        // دقيق: حالة صادقة لتركيبات الإذن/الخيار/الإصدار
        check(
                PermissionsPromptLogic.exactState(34, true, true)
                        == PermissionsPromptLogic.STATE_ON,
                "دقيق إذن+خيار: مفعّل");
        check(
                PermissionsPromptLogic.exactState(34, true, false)
                        == PermissionsPromptLogic.STATE_GRANTED_BUT_OFF,
                "دقيق إذن بلا خيار: ممنوح متوقف");
        check(
                PermissionsPromptLogic.exactState(34, false, true)
                        == PermissionsPromptLogic.STATE_OFF,
                "دقيق خيار بلا إذن: غير مفعّل");
        check(
                PermissionsPromptLogic.exactState(30, false, true)
                        == PermissionsPromptLogic.STATE_ON,
                "دقيق قبل 12 بخيار: مفعّل بلا إذن");
        check(
                PermissionsPromptLogic.exactState(30, false, false)
                        == PermissionsPromptLogic.STATE_GRANTED_BUT_OFF,
                "دقيق قبل 12 بلا خيار: متوقف فقط");
        check(
                PermissionsPromptLogic.exactAction(34, false, false)
                        == PermissionsPromptLogic.ACTION_OPEN_SYSTEM,
                "دقيق بلا إذن: صفحة نظام");
        check(
                PermissionsPromptLogic.exactAction(34, false, true)
                        == PermissionsPromptLogic.ACTION_OPEN_SYSTEM,
                "دقيق خيار بلا إذن: صفحة نظام");
        check(
                PermissionsPromptLogic.exactAction(34, true, false)
                        == PermissionsPromptLogic.ACTION_ENABLE_EXACT_TOGGLE,
                "دقيق إذن بلا خيار: تفعيل خيار مباشر");
        check(
                PermissionsPromptLogic.exactAction(30, false, false)
                        == PermissionsPromptLogic.ACTION_ENABLE_EXACT_TOGGLE,
                "دقيق قبل 12 بلا خيار: تفعيل مباشر");
        check(
                PermissionsPromptLogic.exactAction(34, true, true)
                        == PermissionsPromptLogic.ACTION_NONE,
                "دقيق مكتمل: لا زر");

        // بطارية/ملفات/وصول
        check(
                PermissionsPromptLogic.batteryState(true) == PermissionsPromptLogic.STATE_ON,
                "بطارية حرة");
        check(
                PermissionsPromptLogic.batteryState(false) == PermissionsPromptLogic.STATE_OFF,
                "بطارية مقيدة");
        check(
                PermissionsPromptLogic.batteryAction(true) == PermissionsPromptLogic.ACTION_NONE,
                "بطارية حرة: لا زر");
        check(
                PermissionsPromptLogic.batteryAction(false)
                        == PermissionsPromptLogic.ACTION_OPEN_SYSTEM,
                "بطارية مقيدة: قائمة نظام");
        check(
                PermissionsPromptLogic.filesState() == PermissionsPromptLogic.STATE_NOT_NEEDED,
                "ملفات بلا إذن مطلوب");
        check(
                PermissionsPromptLogic.accessibilityState(true) == PermissionsPromptLogic.STATE_ON,
                "وصول مفعّل");
        check(
                PermissionsPromptLogic.accessibilityState(false)
                        == PermissionsPromptLogic.STATE_OFF,
                "وصول متوقف");
        check(
                PermissionsPromptLogic.accessibilityAction()
                        == PermissionsPromptLogic.ACTION_OPEN_SYSTEM,
                "وصول دائماً من نظام (تفعيل/تعطيل)");

        // ارتفاع حوار بهامش آمن وسقف
        check(PermissionsPromptLogic.dialogHeightPx(2000, 3000) == 1840, "ارتفاع 92٪");
        check(PermissionsPromptLogic.dialogHeightPx(2000, 1500) == 1500, "ارتفاع بسقف");
        check(PermissionsPromptLogic.dialogHeightPx(0, 1500) == 1500, "ارتفاع بلا شاشة يعيد السقف");
    }

    private static void testSourceWiring() throws Exception {
        String base = read("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(
                base.contains("PermissionsPromptUi.maybeShowOnLaunch"),
                "عرض تلقائي مربوط بعودة الشاشة");
        check(base.contains("PermissionsPromptUi.refreshIfShowing"), "تحديث عند العودة من نظام");
        check(
                base.contains("PermissionsPromptUi.handlePermissionResult"),
                "نتيجة أذونات القائمة مربوطة");
        check(base.contains("PermissionsPromptUi.dismissFor"), "إغلاق آمن عند تدمير الشاشة");
        check(base.contains("REQUEST_VOICE_PERMISSION"), "مسار ميكروفون الشريط الصوتي باقٍ");

        String settings = read("app/src/io/github/asaso/mahami/SettingsActivity.java");
        check(settings.contains("PermissionsPromptUi.showFromSettings"), "إعادة فتح من الإعدادات");
        check(settings.contains("summaryForSettings"), "ملخص صلاحيات حي في الإعدادات");
        check(settings.contains("onPermissionsPromptClosed"), "ملخص يتحدث عند إغلاق القائمة");
        check(
                !settings.contains("SeekBar") && !settings.contains("CheckBox"),
                "رئيسية الإعدادات بلا منزلق/مفتاح جديد");

        String ui = read("app/src/io/github/asaso/mahami/PermissionsPromptUi.java");
        String[] rows = {
            "إشعارات التذكيرات", "التنبيهات الدقيقة",
            "تجاهل تحسين البطارية", "إذن الميكروفون",
            "الملفات والوسائط", "إمكانية الوصول (للحظر فقط)"
        };
        for (String row : rows) {
            check(ui.contains(row), "صف موجود: " + row);
        }
        check(
                ui.contains("POST_NOTIFICATIONS") && ui.contains("RECORD_AUDIO"),
                "طلبا إشعارات/ميكروفون مباشران");
        check(ui.contains("ACTION_APP_NOTIFICATION_SETTINGS"), "رفض دائم إشعارات يفتح إعداداتها");
        check(ui.contains("exactAlarmSettingsIntent"), "دقيق يفتح صفحة نظامه");
        check(ui.contains("batterySettingsIntent"), "بطارية تفتح قائمة النظام");
        check(ui.contains("ACTION_ACCESSIBILITY_SETTINGS"), "وصول يفتح إعدادات نظامه");
        check(ui.contains("منتقي ملفات النظام"), "ملفات عبر منتقي نظام موضحة");
        check(ui.contains("لا تقرأ محتوى الشاشة"), "حدود وصول صادقة");
        check(ui.contains("mic_asked"), "علامة طلب ميكروفون متسقة مع الشريط الصوتي");
        check(ui.contains("layoutDir()"), "اتجاه RTL/LTR في الحوار");
        check(ui.contains("dialogHeightPx"), "ارتفاع حوار آمن الحواف");

        // لا أذونات واسعة/مقيدة في الواجهة ولا المانيفست
        // READ_MEDIA_IMAGES مسموح منذ 0.6.43 للمعرض الداخلي
        // بإذن عند الحاجة، وREAD_EXTERNAL_STORAGE مقيد
        // بـmaxSdk 32 للأنظمة القديمة فقط.
        String[] banned = {
            "WRITE_EXTERNAL_STORAGE",
            "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_VIDEO",
            "READ_MEDIA_AUDIO",
            "ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
        };
        for (String perm : banned) {
            check(!ui.contains(perm), "لا إذن واسع في القائمة: " + perm);
        }
        String manifest = read("app/AndroidManifest.xml");
        for (String perm : banned) {
            check(
                    !manifest.contains(
                            "uses-permission android:name=\"android.permission." + perm + "\""),
                    "لا إذن واسع في المانيفست: " + perm);
        }
        check(
                !manifest.contains(
                        "uses-permission android:name=\"android.permission."
                                + "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS\""),
                "لا طلب استثناء بطارية مقيد");
    }

    private static void testI18n() {
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        // مفاتيح جديدة في 0.6.34 (يضيفها المنسق إلى I18n)
        String[] newKeys = {
            "صلاحيات التطبيق",
            "كل صلاحية هنا اختيارية، ويعمل «مهامي» بدونها؛ فعّل ما تحتاجه فقط. يمكنك تخطي القائمة"
                + " الآن وإعادة فتحها من الإعدادات في أي وقت.",
            "تخطي الآن",
            "مفعّلة",
            "غير مفعّلة",
            "لا إذن مطلوب",
            "الإذن ممنوح",
            "تصلك بها تذكيرات المهام وتنبيه انتهاء مراحل التركيز. بدونها تعمل المهام والمؤقّت، لكن"
                + " لا يظهر أي تنبيه.",
            "التنبيهات الدقيقة",
            "يجعل التذكير ومنبّه انتهاء التركيز يرنّان في وقتهما المضبوط تماماً بدل تأخير محتمل مع"
                + " توفير الطاقة. على أندرويد 12 فأحدث يمنحه النظام من صفحته الخاصة، وبدونه تعمل"
                + " التنبيهات غير الدقيقة.",
            "إذن النظام ممنوح، وخيار التذكير الدقيق متوقف. فعّله من الزر أدناه أو من إعدادات"
                + " التذكيرات.",
            "تفعيل التنبيهات الدقيقة من إعدادات النظام",
            "تفعيل التذكير الدقيق",
            "تجاهل تحسين البطارية",
            "بعض الأجهزة تؤخّر التذكيرات ونغمات التركيز عند انطفاء الشاشة توفيراً للطاقة، وجعل"
                + " بطارية «مهامي» غير مقيدة يقلّل هذا التأخير. لا يطلب التطبيق الاستثناء مباشرة؛"
                + " يفتح قائمة النظام وأنت تختار «مهامي» وتجعلها غير مقيدة.",
            "فتح قائمة البطارية في النظام",
            "للكلام بدل الكتابة داخل التطبيق فقط. لا يحفظ «مهامي» تسجيلاً ولا يرسل الصوت بنفسه؛"
                + " التعرف بخدمة نظام جهازك وقد تعالجه على الجهاز أو عبر شبكتها بحسب الخدمة. بدون"
                + " الإذن تعمل الكتابة كالمعتاد.",
            "الملفات والوسائط",
            "لا يطلب «مهامي» إذن تخزين أو وسائط عاماً. عند إرفاق صورة أو ملف أو استيراد نسخة أو ربط"
                + " ملف المزامنة يفتح منتقي ملفات النظام، فتختار أنت الملف بعينه ولا يصل التطبيق"
                + " إلا إليه.",
            "إمكانية الوصول (للحظر فقط)",
            "اختيارية تماماً وتُستخدم فقط لعرض شاشة التركيز فوق التطبيقات التي تختار حظرها أثناء"
                + " جلسة التركيز. تراقب اسم حزمة التطبيق في المقدمة فقط، ولا تقرأ محتوى الشاشة ولا"
                + " تجمع بيانات. فعّلها بنفسك من إعدادات أندرويد إن أردت الحظر، وعطّلها من هناك متى"
                + " شئت.",
            "%s من الصلاحيات الأساسية غير مفعّلة بعد",
            "كل الصلاحيات الأساسية مفعّلة"
        };
        for (String key : newKeys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "مفتاح جديد مترجم " + lang + ": " + key);
            }
        }
        // مفاتيح معاد استعمالها تبقى مترجمة
        String[] reused = {
            "إشعارات التذكيرات",
            "إذن الميكروفون",
            "إغلاق",
            "تم",
            "طلب إذن الإشعارات",
            "السماح بالميكروفون",
            "إعدادات إشعارات التطبيق",
            "فتح إعدادات التطبيق",
            "فتح إعدادات إمكانية الوصول",
            "جهازك لا يحتاج إذناً خاصاً للإشعارات",
            "تعذّر فتح إعدادات النظام الآن",
            "تعذّر فتح إعدادات إمكانية الوصول"
        };
        for (String key : reused) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "مفتاح معاد مترجم " + lang + ": " + key);
            }
        }
    }
}
