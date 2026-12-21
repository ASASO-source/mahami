import io.github.asaso.mahami.FocusAlarmLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SoundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لمسار 1 في 0.6.33: اعتمادية أصوات مؤقّت التركيز عند انطفاء الشاشة — قرار جدولة
 * المنبّه الدقيق/ غير الدقيق، تأخير معالج الخدمة الأمامية، عدم تكرار النغمة من مسارين بمفتاح معرّف
 * المرحلة، مهلة WakeLock المؤقت، ترجمة شرح الإذن/البطارية/حدود الأجهزة بست لغات، وربط المصدر فعلياً
 * (خدمة/مستقبِل/مانيفست/واجهة). الصوت الفعلي عند انطفاء الشاشة يُثبت على الجهاز فقط.
 */
public class V0633FocusAlarmTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testAlarmKind();
        testHandlerSchedule();
        testNoDuplicateTone();
        testWakeLockTimeout();
        testStatusTexts();
        testI18nComplete();
        testSourceWiring();
        System.out.println("V0633FocusAlarmTest: " + passed + " فحصاً ناجحاً");
    }

    /** جدولة المنبّه الاحتياطي: دقيق متى سُمح، وإلا غير دقيق لا سقوط. */
    private static void testAlarmKind() {
        long end = 1_000_000L;
        // قبل أندرويد 12: لا إذن خاص، الدقيق دائماً
        check(
                FocusAlarmLogic.alarmKind(26, false, end) == FocusAlarmLogic.ALARM_EXACT,
                "API26 دقيق بلا إذن");
        check(
                FocusAlarmLogic.alarmKind(30, false, end) == FocusAlarmLogic.ALARM_EXACT,
                "API30 دقيق بلا إذن");
        // أندرويد 12+: بالإذن دقيق، وبدونه غير دقيق (لا إسقاط)
        check(
                FocusAlarmLogic.alarmKind(31, true, end) == FocusAlarmLogic.ALARM_EXACT,
                "API31 بالإذن دقيق");
        check(
                FocusAlarmLogic.alarmKind(36, true, end) == FocusAlarmLogic.ALARM_EXACT,
                "API36 بالإذن دقيق");
        check(
                FocusAlarmLogic.alarmKind(31, false, end) == FocusAlarmLogic.ALARM_INEXACT,
                "API31 بلا إذن غير دقيق لا سقوط");
        check(
                FocusAlarmLogic.alarmKind(36, false, end) == FocusAlarmLogic.ALARM_INEXACT,
                "API36 بلا إذن غير دقيق لا سقوط");
        // بلا نهاية مرحلة لا منبّه أصلاً
        check(
                FocusAlarmLogic.alarmKind(36, true, 0) == FocusAlarmLogic.ALARM_NONE,
                "نهاية صفر لا منبّه");
        check(
                FocusAlarmLogic.alarmKind(36, true, -5) == FocusAlarmLogic.ALARM_NONE,
                "نهاية سالبة لا منبّه");
        // نهاية ماضية تُجدول فوراً بنفس النوع للإلحاق
        check(
                FocusAlarmLogic.alarmKind(36, true, 1) == FocusAlarmLogic.ALARM_EXACT,
                "نهاية ماضية دقيق فوري");
        check(!FocusAlarmLogic.exactPermissionRequired(30), "الإذن غير مطلوب قبل 31");
        check(FocusAlarmLogic.exactPermissionRequired(31), "الإذن مطلوب من 31");
    }

    /** معالج الخدمة الأمامية: تأخير صحيح وإلحاق فوري عند الاستحقاق. */
    private static void testHandlerSchedule() {
        check(FocusAlarmLogic.shouldScheduleHandler(true, 5000), "جارٍ بنهاية يُجدول");
        check(!FocusAlarmLogic.shouldScheduleHandler(false, 5000), "متوقف لا يُجدول");
        check(!FocusAlarmLogic.shouldScheduleHandler(true, 0), "بلا نهاية لا يُجدول");
        check(FocusAlarmLogic.handlerDelayMs(10000, 4000) == 6000, "تأخير حتى النهاية");
        check(FocusAlarmLogic.handlerDelayMs(4000, 4000) == 0, "مستحق الآن فوراً");
        check(FocusAlarmLogic.handlerDelayMs(3000, 4000) == 0, "ماضٍ إلحاق فوري لا سالب");
        check(FocusAlarmLogic.handlerDelayMs(0, 4000) == 0, "بلا نهاية تأخير صفر");
        // مرحلة عمل طويلة: التأخير كامل بلا سقف يقصّه مبكراً
        check(
                FocusAlarmLogic.handlerDelayMs(8L * 3600 * 1000, 0) == 8L * 3600 * 1000,
                "تأخير مرحلة طويلة كامل");
    }

    /**
     * عدم التكرار: مساران (معالج خدمة + منبّه) بالمفتاح نفسه ينغّمان مرة واحدة، وبدء المرحلة
     * ونهايتها لا يحجبان بعضهما، والمرحلة التالية تنغّم من جديد.
     */
    private static void testNoDuplicateTone() {
        String recent = "";
        String breakKey = FocusAlarmLogic.alertKey(1001, SoundLogic.EVENT_SHORT_BREAK);
        // المسار الأول ينغّم ويسجّل قبل التشغيل
        check(FocusAlarmLogic.shouldAlert(recent, breakKey), "أول وصول ينغّم");
        recent = FocusAlarmLogic.recordAlert(recent, breakKey);
        // المسار الثاني بالمفتاح نفسه يُرفض
        check(!FocusAlarmLogic.shouldAlert(recent, breakKey), "ثاني وصول بالمفتاح نفسه لا يكرر");
        check(
                FocusAlarmLogic.recordAlert(recent, breakKey).equals(recent),
                "تسجيل المكرر لا يغيّر القائمة");
        // حدث آخر للمرحلة نفسها (بدء/نهاية) لا يُحجب
        String startKey = FocusAlarmLogic.alertKey(1001, SoundLogic.EVENT_FOCUS_START);
        check(FocusAlarmLogic.shouldAlert(recent, startKey), "حدث آخر لنفس المرحلة ينغّم");
        recent = FocusAlarmLogic.recordAlert(recent, startKey);
        // المرحلة التالية بنفس الحدث تنغّم من جديد
        String nextBreakKey = FocusAlarmLogic.alertKey(1002, SoundLogic.EVENT_SHORT_BREAK);
        check(FocusAlarmLogic.shouldAlert(recent, nextBreakKey), "مرحلة تالية تنغّم من جديد");
        // مفتاح فارغ/معدوم: لا حجب (معاينة/مسار بلا مرحلة)
        check(FocusAlarmLogic.shouldAlert(recent, null), "مفتاح معدوم لا يحجب");
        check(FocusAlarmLogic.shouldAlert(recent, ""), "مفتاح فارغ لا يحجب");
        check(FocusAlarmLogic.recordAlert(recent, null).equals(recent), "تسجيل معدوم لا يغيّر");
        // سقف القائمة: الأقدم يسقط فقط بعد ثمانية مفاتيح أحدث،
        // والأحدث يبقى محجوباً عن التكرار
        String capped = "";
        for (int i = 0; i < FocusAlarmLogic.RECENT_ALERT_KEYS_MAX + 1; i++) {
            capped =
                    FocusAlarmLogic.recordAlert(
                            capped, FocusAlarmLogic.alertKey(2000 + i, SoundLogic.EVENT_COMPLETE));
        }
        check(
                capped.split(",").length == FocusAlarmLogic.RECENT_ALERT_KEYS_MAX,
                "قائمة المفاتيح بسقفها");
        check(
                FocusAlarmLogic.shouldAlert(
                        capped, FocusAlarmLogic.alertKey(2000, SoundLogic.EVENT_COMPLETE)),
                "الأقدم سقط من القائمة");
        check(
                !FocusAlarmLogic.shouldAlert(
                        capped,
                        FocusAlarmLogic.alertKey(
                                2000 + FocusAlarmLogic.RECENT_ALERT_KEYS_MAX,
                                SoundLogic.EVENT_COMPLETE)),
                "الأحدث ما زال محمياً من التكرار");
    }

    /** WakeLock أثناء النغمة فقط: مهلة محدودة بسقف صارم. */
    private static void testWakeLockTimeout() {
        check(FocusAlarmLogic.wakeLockTimeoutMs(0) == 5000, "مهلة دنيا آمنة");
        check(FocusAlarmLogic.wakeLockTimeoutMs(-100) == 5000, "مدة سالبة مهلة دنيا");
        check(FocusAlarmLogic.wakeLockTimeoutMs(4000) == 9000, "نغمة مدمجة + هامش فكّ");
        check(FocusAlarmLogic.wakeLockTimeoutMs(6000) == 11000, "نغمة محلية قصوى + هامش");
        check(FocusAlarmLogic.wakeLockTimeoutMs(60000) == 25000, "سقف صارم لا احتجاز طويل");
        check(FocusAlarmLogic.receiverWakeLockTimeoutMs() == 30000, "مهلة مستقبِل المنبّه محدودة");
        check(
                FocusAlarmLogic.receiverWakeLockTimeoutMs() <= 30000,
                "المستقبِل لا يحتجز الجهاز طويلاً");
    }

    /** نصوص الحالة صادقة ومتمايزة لكل وضع إذن/بطارية. */
    private static void testStatusTexts() {
        String pre31 = FocusAlarmLogic.exactStatusArabic(30, false);
        String granted = FocusAlarmLogic.exactStatusArabic(36, true);
        String denied = FocusAlarmLogic.exactStatusArabic(36, false);
        check(
                !pre31.equals(granted) && !granted.equals(denied) && !pre31.equals(denied),
                "حالات الإذن الثلاث متمايزة");
        check(denied.contains("غير ممنوح"), "غياب الإذن معلن بصدق");
        check(!FocusAlarmLogic.needsExactPermission(30, false), "لا زر منح قبل أندرويد 12");
        check(!FocusAlarmLogic.needsExactPermission(36, true), "لا زر منح والإذن ممنوح");
        check(FocusAlarmLogic.needsExactPermission(36, false), "زر المنح عند غياب الإذن");
        check(
                !FocusAlarmLogic.batteryStatusArabic(true)
                        .equals(FocusAlarmLogic.batteryStatusArabic(false)),
                "حالتا البطارية متمايزتان");
        check(
                FocusAlarmLogic.EXPLANATION_AR.contains("إيقاف التطبيق"),
                "الشرح يذكر حد الإيقاف القسري");
        check(
                FocusAlarmLogic.EXPLANATION_AR.contains("الشركة المصنّعة"),
                "الشرح يذكر حدود الشركة المصنّعة");
    }

    /** كل نص جديد مترجم فعلاً للغات الخمس غير العربية. */
    private static void testI18nComplete() {
        String[] arabic = {
            FocusAlarmLogic.TITLE_AR,
            FocusAlarmLogic.EXPLANATION_AR,
            FocusAlarmLogic.exactStatusArabic(30, false),
            FocusAlarmLogic.exactStatusArabic(36, true),
            FocusAlarmLogic.exactStatusArabic(36, false),
            FocusAlarmLogic.batteryStatusArabic(true),
            FocusAlarmLogic.batteryStatusArabic(false),
            "منح إذن المنبّه الدقيق من إعدادات النظام",
            "جعل بطارية «مهامي» غير مقيدة من إعدادات النظام",
            "تعذّر فتح إعدادات النظام الآن",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String text : arabic) {
            for (String lang : langs) {
                String translated = I18n.translate(lang, text);
                check(
                        translated != null && !translated.isEmpty() && !translated.equals(text),
                        "ترجمة "
                                + lang
                                + " موجودة: "
                                + text.substring(0, Math.min(24, text.length())));
            }
        }
    }

    /** ربط المصدر: كل طبقة موجودة في مكانها الصحيح فعلاً. */
    private static void testSourceWiring() throws Exception {
        String base = "app/src/io/github/asaso/mahami/";
        String store = source(base + "FocusStore.java");
        check(store.contains("setExactAndAllowWhileIdle"), "FocusStore منبّه دقيق");
        check(store.contains("setAndAllowWhileIdle"), "FocusStore احتياطي غير دقيق");
        check(store.contains("FocusAlarmLogic.alarmKind"), "قرار الجدولة من المنطق النقي");
        check(store.contains("refreshPhaseSchedule"), "تسليح المنبّه يحدّث معالج الخدمة");
        check(store.contains("finishedPhaseId"), "معرّف المرحلة المنتهية لعدم التكرار");
        check(store.contains("rescheduleIfRunning"), "إعادة جدولة بعد إقلاع/منح إذن");

        String service = source(base + "FocusSoundService.java");
        check(service.contains("phaseTransitionRunnable"), "معالج انتقال داخل الخدمة الأمامية");
        check(service.contains("FocusStore.advanceIfDue"), "معالج الخدمة ينتقل مركزياً");
        check(service.contains("cancelPhaseTransition"), "إلغاء معالج الخدمة عند توقفها");

        String engine = source(base + "AmbientEngine.java");
        check(engine.contains("PARTIAL_WAKE_LOCK"), "WakeLock جزئي للنغمة");
        check(engine.contains("acquireToneWakeLock"), "احتجاز WakeLock أثناء النغمة");
        check(engine.contains("releaseToneWakeLock"), "تحرير WakeLock بعد النغمة");
        check(engine.contains("recordAlert"), "تسجيل مفتاح عدم التكرار قبل التشغيل");
        check(
                engine.contains("alertKey(result.finishedPhaseId"),
                "مفتاح الانتقال من معرّف المرحلة المنتهية");

        String receiver = source(base + "FocusAlarmReceiver.java");
        check(receiver.contains("goAsync()"), "مستقبِل المنبّه لا يعود فوراً");
        check(receiver.contains("CountDownLatch"), "المستقبِل ينتظر اكتمال النغمة");
        check(receiver.contains("pending.finish()"), "المستقبِل ينهي نظيفاً");

        String manifest = source("app/AndroidManifest.xml");
        check(manifest.contains("android.permission.WAKE_LOCK"), "إذن WAKE_LOCK معلن");
        check(
                !manifest.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS\""),
                "لا إذن استثناء بطارية مقيد");
        check(manifest.contains("SCHEDULE_EXACT_ALARM"), "إذن المنبّه الدقيق القائم مستخدم");

        String soundUi = source(base + "SoundUi.java");
        check(soundUi.contains("FocusAlarmLogic.TITLE_AR"), "شرح الاعتمادية في واجهة النغمات");
        check(soundUi.contains("exactAlarmSettingsIntent"), "زر منح إذن المنبّه الدقيق");
        check(soundUi.contains("batterySettingsIntent"), "زر استثناء البطارية");

        String boot = source(base + "BootReceiver.java");
        check(
                boot.contains("FocusStore.rescheduleIfRunning"),
                "إعادة جدولة المؤقّت بعد الإقلاع/منح الإذن");
    }
}
