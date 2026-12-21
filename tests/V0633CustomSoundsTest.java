import io.github.asaso.mahami.CustomSoundLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.ReminderSoundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لصوت حركة الثواني وصوت الإشعار المخصصين (0.6.33، مسار 2): سقوف الاستيراد، قرار
 * النبضة (جلسة جارية فقط + صامت/عدم إزعاج/تجاوز صريح/مكالمة)، محاذاة حدّ الثانية، رجوع المخصص
 * الغائب للافتراضي/النظام، اكتمال الترجمة بست لغات، وربط المصدر فعلياً (SAF، خدمة أمامية، تذكيرات،
 * لا مزامنة لملفات الصوت). التشغيل الفعلي (MediaPlayer/خدمة/SAF) على الجهاز فقط.
 */
public class V0633CustomSoundsTest {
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
        testImportLimits();
        testTickDecision();
        testTickTimingAndFallback();
        testNotificationCustom();
        testI18n();
        testSourceWiring();
        System.out.println("V0633CustomSoundsTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testImportLimits() {
        int tick = CustomSoundLogic.SLOT_TICK;
        int notif = CustomSoundLogic.SLOT_NOTIFICATION;
        long max = CustomSoundLogic.MAX_CUSTOM_BYTES;
        check(max == 2L * 1024 * 1024, "سقف الحجم 2MiB");
        check(
                CustomSoundLogic.validateImport(tick, 1000, 640) == CustomSoundLogic.IMPORT_OK,
                "ثوانٍ صالحة");
        check(
                CustomSoundLogic.validateImport(tick, max, 2000) == CustomSoundLogic.IMPORT_OK,
                "حدّا الثواني مقبولان");
        check(
                CustomSoundLogic.validateImport(notif, max, 5000) == CustomSoundLogic.IMPORT_OK,
                "حدّا الإشعار مقبولان");
        check(
                CustomSoundLogic.validateImport(tick, max + 1, 640)
                        == CustomSoundLogic.IMPORT_TOO_LARGE,
                "حجم زائد يُرفض");
        check(
                CustomSoundLogic.validateImport(tick, 1000, 2001)
                        == CustomSoundLogic.IMPORT_TOO_LONG,
                "ثوانٍ أطول من ثانيتين تُرفض");
        check(
                CustomSoundLogic.validateImport(notif, 1000, 5001)
                        == CustomSoundLogic.IMPORT_TOO_LONG,
                "إشعار أطول من 5 ثوانٍ يُرفض");
        check(
                CustomSoundLogic.validateImport(notif, 1000, 3000) == CustomSoundLogic.IMPORT_OK,
                "إشعار 3 ثوانٍ مقبول ولو رُفض للثواني");
        check(
                CustomSoundLogic.validateImport(tick, 1000, 49)
                        == CustomSoundLogic.IMPORT_TOO_SHORT,
                "قصير جداً يُرفض");
        check(
                CustomSoundLogic.validateImport(tick, 1000, 0)
                        == CustomSoundLogic.IMPORT_UNSUPPORTED,
                "مدة مجهولة تُرفض");
        check(
                CustomSoundLogic.validateImport(tick, 0, 640)
                        == CustomSoundLogic.IMPORT_UNSUPPORTED,
                "ملف فارغ يُرفض");
        check(
                CustomSoundLogic.validateImport(99, 1000, 640) == CustomSoundLogic.IMPORT_ERROR,
                "خانة فاسدة تُرفض");
        check(
                CustomSoundLogic.maxDurationMs(tick) == 2000
                        && CustomSoundLogic.maxDurationMs(notif) == 5000,
                "حدّا المدة لكل خانة");
    }

    private static boolean tick(
            boolean enabled,
            int volume,
            boolean hasSession,
            boolean running,
            long remaining,
            int ringer,
            int filter,
            boolean override,
            boolean inCall) {
        return CustomSoundLogic.shouldTick(
                enabled, volume, hasSession, running, remaining, ringer, filter, override, inCall);
    }

    private static void testTickDecision() {
        int normal = ReminderSoundLogic.RINGER_NORMAL;
        int silent = ReminderSoundLogic.RINGER_SILENT;
        int vibrate = ReminderSoundLogic.RINGER_VIBRATE;
        int all = ReminderSoundLogic.FILTER_ALL;
        int dnd = 2; // INTERRUPTION_FILTER_PRIORITY
        int unknown = ReminderSoundLogic.FILTER_UNKNOWN;

        check(!CustomSoundLogic.DEFAULT_TICK_ENABLED, "الثواني مطفأة افتراضياً");
        check(!CustomSoundLogic.DEFAULT_TICK_OVERRIDE, "لا تجاوز صامت افتراضياً");
        check(
                CustomSoundLogic.DEFAULT_TICK_VOLUME > 0
                        && CustomSoundLogic.DEFAULT_TICK_VOLUME < 100,
                "مستوى ابتدائي خفيف");
        check(tick(true, 35, true, true, 60000, normal, all, false, false), "نبضة أثناء عدّ جارٍ");
        check(!tick(false, 35, true, true, 60000, normal, all, false, false), "مطفأة لا تنبض");
        check(!tick(true, 0, true, true, 60000, normal, all, false, false), "مستوى صفر لا ينبض");
        check(!tick(true, 35, false, true, 60000, normal, all, false, false), "خارج جلسة لا تنبض");
        check(
                !tick(true, 35, true, false, 60000, normal, all, false, false),
                "جلسة موقوفة لا تنبض");
        check(!tick(true, 35, true, true, 0, normal, all, false, false), "عدّ منتهٍ لا ينبض");
        check(
                !tick(true, 35, true, true, 60000, silent, all, false, false),
                "الصامت يكتم بلا تجاوز");
        check(
                !tick(true, 35, true, true, 60000, vibrate, all, false, false),
                "وضع الاهتزاز يكتم بلا تجاوز");
        check(
                !tick(true, 35, true, true, 60000, normal, dnd, false, false),
                "عدم الإزعاج يكتم بلا تجاوز");
        check(
                tick(true, 35, true, true, 60000, silent, dnd, true, false),
                "تجاوز صريح يُسمع رغم الصامت وDND");
        check(
                !tick(true, 35, true, true, 60000, normal, all, true, true),
                "مكالمة تكتم حتى مع التجاوز");
        check(
                tick(true, 35, true, true, 60000, normal, unknown, false, false),
                "مرشح مجهول لا يكتم بلا سبب");

        check(
                CustomSoundLogic.tickServiceShouldRun(true, 35, true, true, 60000),
                "خدمة تقوم أثناء العدّ");
        check(
                !CustomSoundLogic.tickServiceShouldRun(false, 35, true, true, 60000),
                "خدمة لا تقوم مطفأة");
        check(
                !CustomSoundLogic.tickServiceShouldRun(true, 35, true, false, 60000),
                "خدمة لا تقوم موقوفة");
        check(
                !CustomSoundLogic.tickServiceShouldRun(true, 0, true, true, 60000),
                "خدمة لا تقوم بمستوى صفر");
    }

    private static void testTickTimingAndFallback() throws Exception {
        check(CustomSoundLogic.nextTickDelayMs(10300) == 300, "محاذاة حدّ الثانية التالي");
        check(CustomSoundLogic.nextTickDelayMs(10000) == 1000, "حدّ مضبوط ينتظر ثانية");
        check(CustomSoundLogic.nextTickDelayMs(999) == 999, "آخر ثانية تنبض عند نهايتها");
        check(CustomSoundLogic.nextTickDelayMs(0) == 1000, "منتهٍ بلا نبضة فورية");
        check(
                CustomSoundLogic.sanitizeVolume(-5) == 0
                        && CustomSoundLogic.sanitizeVolume(250) == 100,
                "مستوى الثواني محصور");
        check(
                CustomSoundLogic.volumeGain(0) == 0f
                        && CustomSoundLogic.volumeGain(100) == 1f
                        && CustomSoundLogic.volumeGain(35) > 0f,
                "كسب مستوى الثواني");

        check(CustomSoundLogic.useCustomTick(true, true), "مخصص مختار موجود يُستعمل");
        check(!CustomSoundLogic.useCustomTick(true, false), "مخصص محذوف يرجع للافتراضي");
        check(
                !CustomSoundLogic.useCustomTick(false, true),
                "رجوع للافتراضي يبقي الملف بلا استعمال");

        // الافتراضي تسجيل حقيقي قائم موثق الترخيص، لا مولّد
        check(
                "tones/tone_beep.ogg".equals(CustomSoundLogic.DEFAULT_TICK_ASSET),
                "افتراضي الثواني التنبيه القصير الحقيقي");
        File asset = new File("app/assets/" + CustomSoundLogic.DEFAULT_TICK_ASSET);
        if (!asset.isFile()) {
            asset =
                    new File(
                            "workspace/android-tasks-app/app/assets/"
                                    + CustomSoundLogic.DEFAULT_TICK_ASSET);
        }
        check(
                asset.isFile()
                        && asset.length() > 0
                        && asset.length() <= CustomSoundLogic.MAX_CUSTOM_BYTES,
                "ملف الافتراضي موجود وقصير");
        String licenses = read("LICENSES/ASSETS.md");
        check(
                licenses.contains("tone_beep.ogg") && licenses.contains("CC0"),
                "ترخيص الافتراضي موثق CC0");
    }

    private static void testNotificationCustom() {
        check(ReminderSoundLogic.TONE_COUNT == 8, "خمس نغمات ونظام وصامت ومخصص");
        check(
                ReminderSoundLogic.TONE_NAMES_AR.length == 8
                        && "صوت مخصص من جهازي"
                                .equals(
                                        ReminderSoundLogic.toneNameAr(
                                                ReminderSoundLogic.TONE_CUSTOM)),
                "اسم خيار المخصص بجانب النغمات");
        check(
                ReminderSoundLogic.toneAsset(ReminderSoundLogic.TONE_CUSTOM) == null,
                "المخصص ملف جهاز لا أصل assets");
        check(
                ReminderSoundLogic.sanitizeTone(ReminderSoundLogic.TONE_CUSTOM)
                        == ReminderSoundLogic.TONE_CUSTOM,
                "اختيار المخصص يصمد للتطبيع");
        check(
                CustomSoundLogic.resolveNotificationTone(ReminderSoundLogic.TONE_CUSTOM, true)
                        == ReminderSoundLogic.TONE_CUSTOM,
                "مخصص موجود يُشغَّل");
        check(
                CustomSoundLogic.resolveNotificationTone(ReminderSoundLogic.TONE_CUSTOM, false)
                        == ReminderSoundLogic.TONE_SYSTEM,
                "مخصص غائب يرجع لصوت النظام لا صمت");
        check(
                CustomSoundLogic.resolveNotificationTone(ReminderSoundLogic.TONE_TING_BELL, false)
                        == ReminderSoundLogic.TONE_TING_BELL,
                "بقية النغمات كما هي");
        // قرار التنبيه القائم يشمل المخصص بمستواه واهتزازه
        int decision =
                ReminderSoundLogic.alertDecision(
                        ReminderSoundLogic.TONE_CUSTOM,
                        80,
                        ReminderSoundLogic.VIBRATE_DOUBLE,
                        ReminderSoundLogic.RINGER_NORMAL,
                        ReminderSoundLogic.FILTER_ALL,
                        false);
        check(
                decision == ReminderSoundLogic.ALERT_SOUND_AND_VIBRATE,
                "مخصص يرن ويهتز بالمستوى القائم");
        check(
                ReminderSoundLogic.alertDecision(
                                ReminderSoundLogic.TONE_CUSTOM,
                                80,
                                ReminderSoundLogic.VIBRATE_NONE,
                                ReminderSoundLogic.RINGER_SILENT,
                                ReminderSoundLogic.FILTER_ALL,
                                false)
                        == ReminderSoundLogic.ALERT_NONE,
                "مخصص يحترم الصامت");
    }

    private static void testI18n() {
        String[] keys = {
            "صوت مخصص من جهازي",
            "صوت حركة الثواني",
            "يعمل أثناء العدّ التنازلي فقط",
            "إيقاف صوت الثواني",
            "نبضة كل ثانية أثناء عدّ التركيز التنازلي",
            "مستوى صوت الثواني",
            "السماح بصوت الثواني رغم الصامت و«عدم الإزعاج»",
            "الصوت المخصص الحالي: %s (%s ثانية)",
            "صوت مخصص محفوظ: %s (%s ثانية)",
            "لا صوت مخصص بعد — النغمة من القائمة أعلاه",
            "المصدر الحالي: %s (الافتراضي)",
            "اختيار صوت من جهازي",
            "استبدال بصوت من جهازي",
            "الرجوع لصوت النظام",
            "الرجوع للصوت الافتراضي",
            "حذف الصوت المخصص",
            "حذف الصوت المخصص؟",
            "استخدام الصوت المخصص المحفوظ",
            "عادت نغمة التذكير لصوت النظام",
            "عاد صوت الثواني للافتراضي",
            "حُذف الصوت المخصص",
            "حُفظ صوت الإشعار المخصص وطُبّق على التذكيرات",
            "حُفظ صوت الثواني المخصص وطُبّق",
            "الصوت أكبر من 2MB — اختر ملفاً أصغر",
            "صوت الإشعار أطول من 5 ثوانٍ — اختر صوتاً أقصر",
            "صوت الثواني أطول من ثانيتين — اختر صوتاً أقصر",
            "الصوت قصير جداً — اختر صوتاً أوضح",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(I18n.translate("ar", key).equals(key), "عربي أصل: " + key);
            for (String lang : langs) {
                String translated = I18n.translate(lang, key);
                check(
                        translated != null && !translated.isEmpty() && !translated.equals(key),
                        "مترجم " + lang + ": " + key);
            }
        }
        check(I18n.isRtlLanguage("ar") && I18n.isRtlLanguage("ur"), "عربي وأردو RTL");
        check(
                !I18n.isRtlLanguage("en")
                        && !I18n.isRtlLanguage("fr")
                        && !I18n.isRtlLanguage("es")
                        && !I18n.isRtlLanguage("tr"),
                "بقية اللغات LTR");
    }

    private static void testSourceWiring() throws Exception {
        String logic = read("app/src/io/github/asaso/mahami/CustomSoundLogic.java");
        check(!logic.contains("import android"), "منطق نقي بلا Android");

        String store = read("app/src/io/github/asaso/mahami/CustomSoundStore.java");
        check(
                store.contains("custom_sounds") && store.contains("getFilesDir"),
                "ملفات خاصة بالتطبيق");
        check(
                store.contains("MAX_CUSTOM_BYTES")
                        && store.contains("probeDurationMs")
                        && store.contains("validateImport"),
                "سقف حجم أثناء النسخ وفحص مدة/صيغة");
        check(
                store.contains("deleteCustom")
                        && store.contains("useDefault")
                        && store.contains("selectCustom"),
                "حذف ورجوع للافتراضي واختيار");
        check(
                !store.contains("SyncManager") && !store.contains("BackupManager"),
                "لا مزامنة ولا نسخ احتياطي لملفات الصوت");
        String backup = read("app/src/io/github/asaso/mahami/BackupManager.java");
        String sync = read("app/src/io/github/asaso/mahami/SyncManager.java");
        check(
                !backup.contains("custom_sounds")
                        && !sync.contains("custom_sounds")
                        && !backup.contains("mahami_custom_sounds")
                        && !sync.contains("mahami_custom_sounds"),
                "النسخ والمزامنة لا يلمسان الأصوات المخصصة");

        String service = read("app/src/io/github/asaso/mahami/TickSoundService.java");
        check(
                service.contains("shouldTick")
                        && service.contains("advanceIfDue")
                        && service.contains("nextTickDelayMs"),
                "نبضة مشروطة بالجلسة ومحاذاة للعدّ");
        check(
                service.contains("startForegroundService")
                        && service.contains("FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK")
                        && service.contains("setTickEnabled(this, false)"),
                "خدمة أمامية بزر إيقاف يطفئ الخيار");
        check(
                service.contains("DEFAULT_TICK_ASSET") && service.contains("previewTick"),
                "افتراضي حقيقي ومعاينة");

        String focusStore = read("app/src/io/github/asaso/mahami/FocusStore.java");
        int syncs = focusStore.split("TickSoundService\\.sync").length - 1;
        check(syncs >= 3, "مزامنة الثواني عند بدء/إيقاف/انتقال الجلسة");

        String alert = read("app/src/io/github/asaso/mahami/ReminderAlert.java");
        check(
                alert.contains("TONE_CUSTOM")
                        && alert.contains("SLOT_NOTIFICATION")
                        && alert.contains("previewCustom")
                        && alert.contains("resolveNotificationTone"),
                "مخصص مربوط بتذكيرات فعلية ومعاينة ورجوع آمن");

        String settings = read("app/src/io/github/asaso/mahami/" + "SettingsSectionActivity.java");
        check(
                settings.contains("buildNotificationSection")
                        && settings.contains("buildTickSection")
                        && settings.contains("ACTION_OPEN_DOCUMENT")
                        && settings.contains("importCustom"),
                "قسم أصوات وتنبيهات فيه الخانتان وSAF");
        String focus = read("app/src/io/github/asaso/mahami/FocusActivity.java");
        String soundUi = read("app/src/io/github/asaso/mahami/SoundUi.java");
        check(
                soundUi.contains("buildTickSection")
                        && focus.contains("pickTickSound")
                        && focus.contains("REQUEST_TICK_SOUND"),
                "ثوانٍ في شاشة التركيز بمنتقي SAF");
        String ui = read("app/src/io/github/asaso/mahami/CustomSoundUi.java");
        check(
                ui.contains("layoutDir()")
                        && ui.contains("setTickVolume")
                        && ui.contains("previewTick")
                        && ui.contains("previewCustom")
                        && ui.contains("confirmDelete"),
                "واجهة باتجاه اللغة ومستوى ومعاينة وحذف");

        String manifest = read("app/AndroidManifest.xml");
        check(
                manifest.contains(".TickSoundService") && manifest.contains("mediaPlayback"),
                "خدمة الثواني في المانيفست");
    }
}
