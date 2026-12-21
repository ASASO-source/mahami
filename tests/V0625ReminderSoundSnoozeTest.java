import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.ReminderSoundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Calendar;
import java.util.TimeZone;

/**
 * اختبارات JVM لنغمة تذكير المهام واهتزازها والغفوة المرنة (0.6.25): اختيار النغمة/القناة، قرار
 * الصامت/الاهتزاز/عدم الإزعاج، حساب الغفوة عبر منتصف الليل والمناطق الزمنية والتوقيت الصيفي، ربط
 * الغفوة بالموعد الأصلي دون كتابته، اكتمال الترجمة بست لغات، وربط المصدر فعلياً. التشغيل الفعلي
 * (MediaPlayer/اهتزاز/إشعار) على الجهاز فقط.
 */
public class V0625ReminderSoundSnoozeTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static long at(TimeZone zone, int y, int mo, int d, int h, int mi) {
        Calendar cal = Calendar.getInstance(zone);
        cal.clear();
        cal.set(y, mo - 1, d, h, mi, 0);
        return cal.getTimeInMillis();
    }

    private static void checkLocal(
            long epoch, TimeZone zone, int y, int mo, int d, int h, int mi, String name) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(epoch);
        check(
                cal.get(Calendar.YEAR) == y
                        && cal.get(Calendar.MONTH) == mo - 1
                        && cal.get(Calendar.DAY_OF_MONTH) == d
                        && cal.get(Calendar.HOUR_OF_DAY) == h
                        && cal.get(Calendar.MINUTE) == mi
                        && cal.get(Calendar.SECOND) == 0,
                name);
    }

    public static void main(String[] args) throws Exception {
        testToneAndChannel();
        testAlertDecision();
        testSnoozeTargets();
        testSnoozeStorage();
        testI18n();
        testSourceWiring();
        System.out.println("V0625ReminderSoundSnoozeTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testToneAndChannel() throws Exception {
        // الافتراضيات تحفظ سلوك مستخدم قائم: صوت نظام، كامل
        // المستوى، بلا اهتزاز (القناة القديمة لم تهتز افتراضياً)
        check(
                ReminderSoundLogic.DEFAULT_TONE == ReminderSoundLogic.TONE_SYSTEM,
                "افتراضي صوت النظام");
        check(ReminderSoundLogic.DEFAULT_VOLUME == 100, "افتراضي مستوى كامل");
        check(
                ReminderSoundLogic.DEFAULT_VIBRATE == ReminderSoundLogic.VIBRATE_NONE,
                "افتراضي بلا اهتزاز");

        // تطبيع أي قيمة فاسدة واردة من حفظ قديم/تالف
        check(
                ReminderSoundLogic.sanitizeTone(-1) == ReminderSoundLogic.TONE_SYSTEM,
                "نغمة سالبة تُطبَّع");
        check(
                ReminderSoundLogic.sanitizeTone(99) == ReminderSoundLogic.TONE_SYSTEM,
                "نغمة زائدة تُطبَّع");
        check(
                ReminderSoundLogic.sanitizeVibrate(99) == ReminderSoundLogic.VIBRATE_NONE,
                "اهتزاز زائد يُطبَّع");
        check(
                ReminderSoundLogic.sanitizeSnooze(99) == ReminderSoundLogic.SNOOZE_1_HOUR,
                "غفوة زائدة تُطبَّع");
        check(
                ReminderSoundLogic.sanitizeVolume(-5) == 0
                        && ReminderSoundLogic.sanitizeVolume(250) == 100,
                "مستوى الصوت محصور 0..100");

        // كسب تربيعي متدرج: صفر صامت، وكامل عند 100
        check(ReminderSoundLogic.volumeGain(0) == 0f, "كسب صفر");
        check(ReminderSoundLogic.volumeGain(100) == 1f, "كسب كامل");
        check(
                ReminderSoundLogic.volumeGain(50) > 0f
                        && ReminderSoundLogic.volumeGain(50) < ReminderSoundLogic.volumeGain(80),
                "كسب متزايد مع المستوى");

        // كل نغمة تطبيق أصل حقيقي موجود فعلاً في assets،
        // وصوت النظام والصامت والمخصص (ملف جهاز، 0.6.33) بلا أصل
        check(
                ReminderSoundLogic.TONE_NAMES_AR.length == ReminderSoundLogic.TONE_COUNT,
                "أسماء النغمات كاملة");
        for (int tone = 0; tone < ReminderSoundLogic.TONE_COUNT; tone++) {
            String asset = ReminderSoundLogic.toneAsset(tone);
            if (tone == ReminderSoundLogic.TONE_SYSTEM
                    || tone == ReminderSoundLogic.TONE_SILENT
                    || tone == ReminderSoundLogic.TONE_CUSTOM) {
                check(asset == null, "لا أصل لنظام/صامت/مخصص " + tone);
            } else {
                check(asset != null && asset.startsWith("tones/"), "أصل نغمة " + tone);
                File f = new File("app/assets/" + asset);
                if (!f.isFile()) {
                    f = new File("workspace/android-tasks-app/" + "app/assets/" + asset);
                }
                check(f.isFile() && f.length() > 0, "ملف النغمة موجود: " + asset);
            }
        }

        // أنماط الاهتزاز: بلا نمط للعدم، وكل نمط يبدأ بلا انتظار
        check(
                ReminderSoundLogic.vibrationPattern(ReminderSoundLogic.VIBRATE_NONE) == null,
                "بلا اهتزاز بلا نمط");
        for (int p = 1; p < ReminderSoundLogic.VIBRATE_COUNT; p++) {
            long[] pattern = ReminderSoundLogic.vibrationPattern(p);
            check(
                    pattern != null && pattern.length >= 2 && pattern[0] == 0,
                    "نمط اهتزاز صالح " + p);
        }
        check(
                ReminderSoundLogic.vibrationPattern(ReminderSoundLogic.VIBRATE_DOUBLE).length == 4,
                "المزدوج نبضتان");

        // قناة واحدة صامتة جديدة، والقديمة تُحذف فقط إن لم
        // يخصّصها المستخدم في إعدادات النظام بأي وجه
        check(
                !ReminderSoundLogic.CHANNEL_ID.equals(ReminderSoundLogic.LEGACY_CHANNEL_ID),
                "قناة جديدة غير القديمة");
        check(
                ReminderSoundLogic.legacyChannelDeletable(true, true, false, false, false),
                "قديمة افتراضية تُحذف");
        check(
                !ReminderSoundLogic.legacyChannelDeletable(false, true, false, false, false),
                "أهمية معدّلة تبقى");
        check(
                !ReminderSoundLogic.legacyChannelDeletable(true, false, false, false, false),
                "صوت مخصّص يبقى");
        check(
                !ReminderSoundLogic.legacyChannelDeletable(true, true, true, false, false),
                "اهتزاز مفعّل نظامياً يبقى");
        check(
                !ReminderSoundLogic.legacyChannelDeletable(true, true, false, true, false),
                "تجاوز عدم إزعاج يبقى");
        check(
                !ReminderSoundLogic.legacyChannelDeletable(true, true, false, false, true),
                "إخفاء قفل يبقى");
    }

    private static void testAlertDecision() {
        int bell = ReminderSoundLogic.TONE_TING_BELL;
        int dbl = ReminderSoundLogic.VIBRATE_DOUBLE;
        int normal = ReminderSoundLogic.RINGER_NORMAL;
        int all = ReminderSoundLogic.FILTER_ALL;

        check(
                ReminderSoundLogic.alertDecision(bell, 80, dbl, normal, all, false)
                        == ReminderSoundLogic.ALERT_SOUND_AND_VIBRATE,
                "عادي: نغمة واهتزاز");
        check(
                ReminderSoundLogic.alertDecision(
                                bell, 80, ReminderSoundLogic.VIBRATE_NONE, normal, all, false)
                        == ReminderSoundLogic.ALERT_SOUND,
                "عادي بلا اهتزاز");
        check(
                ReminderSoundLogic.alertDecision(
                                ReminderSoundLogic.TONE_SILENT, 80, dbl, normal, all, false)
                        == ReminderSoundLogic.ALERT_VIBRATE,
                "نغمة صامتة: اهتزاز فقط");
        check(
                ReminderSoundLogic.alertDecision(bell, 0, dbl, normal, all, false)
                        == ReminderSoundLogic.ALERT_VIBRATE,
                "مستوى صفر: اهتزاز فقط");

        // الصامت يكتم الاثنين، ووضع الاهتزاز يكتم الصوت فقط
        check(
                ReminderSoundLogic.alertDecision(
                                bell, 80, dbl, ReminderSoundLogic.RINGER_SILENT, all, false)
                        == ReminderSoundLogic.ALERT_NONE,
                "صامت يكتم الكل");
        check(
                ReminderSoundLogic.alertDecision(
                                bell, 80, dbl, ReminderSoundLogic.RINGER_VIBRATE, all, false)
                        == ReminderSoundLogic.ALERT_VIBRATE,
                "وضع اهتزاز: اهتزاز بلا صوت");
        check(
                ReminderSoundLogic.alertDecision(
                                bell,
                                80,
                                ReminderSoundLogic.VIBRATE_NONE,
                                ReminderSoundLogic.RINGER_VIBRATE,
                                all,
                                false)
                        == ReminderSoundLogic.ALERT_NONE,
                "وضع اهتزاز وبلا نمط: صمت");

        // عدم الإزعاج (أي مرشح غير الكل/المجهول) يكتم، ما لم
        // يخوّل المستخدم القناة بتجاوزه من إعدادات النظام
        for (int filter = 2; filter <= 4; filter++) {
            check(
                    ReminderSoundLogic.alertDecision(bell, 80, dbl, normal, filter, false)
                            == ReminderSoundLogic.ALERT_NONE,
                    "عدم إزعاج يكتم " + filter);
            check(
                    ReminderSoundLogic.alertDecision(bell, 80, dbl, normal, filter, true)
                            == ReminderSoundLogic.ALERT_SOUND_AND_VIBRATE,
                    "قناة مخوّلة تتجاوز عدم الإزعاج " + filter);
        }
        check(
                ReminderSoundLogic.alertDecision(
                                bell, 80, dbl, normal, ReminderSoundLogic.FILTER_UNKNOWN, false)
                        == ReminderSoundLogic.ALERT_SOUND_AND_VIBRATE,
                "مرشح مجهول لا يصمت التذكير");
    }

    private static void testSnoozeTargets() {
        TimeZone aden = TimeZone.getTimeZone("Asia/Aden");
        TimeZone newYork = TimeZone.getTimeZone("America/New_York");

        // من الإشعار بعد الموعد: المدة من الآن
        long now = at(aden, 2026, 12, 19, 18, 0);
        long past = at(aden, 2026, 12, 19, 17, 55);
        check(
                ReminderSoundLogic.snoozeTarget(ReminderSoundLogic.SNOOZE_10_MIN, now, past, aden)
                        == now + 600000L,
                "غفوة 10 من الآن بعد الموعد");
        check(
                ReminderSoundLogic.snoozeTarget(ReminderSoundLogic.SNOOZE_1_HOUR, now, past, aden)
                        == now + 3600000L,
                "غفوة ساعة من الآن بعد الموعد");

        // من داخل التطبيق قبل الموعد: تأجيل الموعد نفسه،
        // فلا تتقدّم الغفوة بالتذكير أبداً
        long future = at(aden, 2026, 12, 20, 9, 0);
        check(
                ReminderSoundLogic.snoozeTarget(ReminderSoundLogic.SNOOZE_10_MIN, now, future, aden)
                        == future + 600000L,
                "غفوة 10 تؤجل الموعد القادم");
        checkLocal(
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, now, future, aden),
                aden,
                2026,
                12,
                21,
                8,
                0,
                "غداً صباحاً بعد يوم الموعد القادم");

        // عبور منتصف الليل: قبلها بدقيقة وبعدها بدقيقة،
        // و«غداً» حرفياً في الحالتين
        long beforeMidnight = at(aden, 2026, 12, 19, 23, 59);
        checkLocal(
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, beforeMidnight, past, aden),
                aden,
                2026,
                12,
                20,
                8,
                0,
                "غداً من قبل منتصف الليل");
        long afterMidnight = at(aden, 2026, 12, 20, 0, 1);
        checkLocal(
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, afterMidnight, past, aden),
                aden,
                2026,
                12,
                21,
                8,
                0,
                "غداً من بعد منتصف الليل");
        check(
                ReminderSoundLogic.snoozeTarget(
                                ReminderSoundLogic.SNOOZE_10_MIN, beforeMidnight, past, aden)
                        == beforeMidnight + 600000L,
                "10 دقائق تعبر منتصف الليل");

        // نهاية سنة وشهر كبيس
        long newYearEve = at(aden, 2026, 12, 31, 22, 0);
        checkLocal(
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, newYearEve, past, aden),
                aden,
                2027,
                1,
                1,
                8,
                0,
                "غداً عبر السنة");
        long leapEve = at(aden, 2028, 2, 28, 22, 0);
        checkLocal(
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, leapEve, past, aden),
                aden,
                2028,
                2,
                29,
                8,
                0,
                "غداً في سنة كبيسة");

        // توقيت صيفي أمريكي: تقديم الساعة ربيعاً يقصّر الليلة
        // ساعة مطلقة، وتأخيرها خريفاً يطيلها، و8:00 محلية ثابتة
        long springEve = at(newYork, 2026, 3, 7, 23, 30);
        long springTarget =
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING,
                        springEve,
                        springEve - 60000L,
                        newYork);
        checkLocal(springTarget, newYork, 2026, 3, 8, 8, 0, "غداً صباحاً يوم تقديم الساعة");
        check(springTarget - springEve == 7L * 3600000L + 1800000L, "ليلة التقديم 7.5 ساعة مطلقة");
        long fallEve = at(newYork, 2026, 10, 31, 23, 30);
        long fallTarget =
                ReminderSoundLogic.snoozeTarget(
                        ReminderSoundLogic.SNOOZE_TOMORROW_MORNING,
                        fallEve,
                        fallEve - 60000L,
                        newYork);
        checkLocal(fallTarget, newYork, 2026, 11, 1, 8, 0, "غداً صباحاً يوم تأخير الساعة");
        check(fallTarget - fallEve == 9L * 3600000L + 1800000L, "ليلة التأخير 9.5 ساعة مطلقة");

        // المنطقة نفسها تحكم: لحظة واحدة غداها يختلف باختلافها
        long same = at(aden, 2026, 12, 19, 23, 30);
        check(
                ReminderSoundLogic.snoozeTarget(
                                ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, same, past, aden)
                        != ReminderSoundLogic.snoozeTarget(
                                ReminderSoundLogic.SNOOZE_TOMORROW_MORNING, same, past, newYork),
                "غداً بحسب منطقة الجهاز");
    }

    private static void testSnoozeStorage() {
        long reminderAt = 1800000000000L;
        long until = reminderAt + 3600000L;
        String encoded = ReminderSoundLogic.encodeSnooze(until, reminderAt);
        long[] decoded = ReminderSoundLogic.decodeSnooze(encoded);
        check(
                decoded != null && decoded[0] == until && decoded[1] == reminderAt,
                "ترميز غفوة وفكّها");

        // فاسد/غائب لا ينهار ولا يخترع غفوة
        String[] bad = {
            null, "", "abc", "123", "|123", "123|", "0|123", "123|0", "-5|123", "12x|123"
        };
        for (String value : bad) {
            check(ReminderSoundLogic.decodeSnooze(value) == null, "غفوة فاسدة مرفوضة: " + value);
        }

        long now = reminderAt + 60000L;
        check(
                ReminderSoundLogic.effectiveReminderAt(reminderAt, encoded, now) == until,
                "غفوة سارية هي لحظة الجدولة");
        check(
                ReminderSoundLogic.effectiveReminderAt(reminderAt, null, now) == reminderAt,
                "بلا غفوة الموعد الأصلي");
        // تعديل الموعد يبطل الغفوة المربوطة بالأصل القديم
        check(
                ReminderSoundLogic.effectiveReminderAt(reminderAt + 86400000L, encoded, now)
                        == reminderAt + 86400000L,
                "موعد معدّل لا تطغى عليه غفوة قديمة");
        // غفوة مضت لا تُحيى
        check(
                ReminderSoundLogic.effectiveReminderAt(reminderAt, encoded, until + 1)
                        == reminderAt,
                "غفوة ماضية لا تُحيى");

        check(!ReminderSoundLogic.snoozeStale(reminderAt, encoded, now), "غفوة سارية ليست ميتة");
        check(!ReminderSoundLogic.snoozeStale(reminderAt, null, now), "غياب الغفوة ليس موتاً");
        check(ReminderSoundLogic.snoozeStale(reminderAt + 1, encoded, now), "غفوة موعد آخر ميتة");
        check(ReminderSoundLogic.snoozeStale(reminderAt, encoded, until), "غفوة منتهية ميتة");
        check(ReminderSoundLogic.snoozeStale(reminderAt, "تلف", now), "غفوة تالفة ميتة");
    }

    private static void testI18n() {
        String[] keys = {
            "نغمة التذكير",
            "صوت إشعارات النظام",
            "جرس معدني",
            "رنين قطار",
            "جرس أغوغو",
            "إشارة وقت",
            "تنبيه قصير",
            "صامت",
            "مستوى صوت نغمة التذكير",
            "اهتزاز التذكير",
            "بدون اهتزاز",
            "اهتزاز خفيف",
            "اهتزاز مزدوج",
            "اهتزاز قوي",
            "غفوة التذكير",
            "غفوة 10 دقائق",
            "غفوة ساعة",
            "غداً صباحاً",
            "سيذكّرك التطبيق في %s",
            "غفوة قائمة حتى %s؛ اختيار جديد يستبدلها. موعد التذكير الأصلي وتكرار المهمة لا يتغيّران"
                + " بالغفوة.",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(I18n.keys().contains(key), "مفتاح ترجمة: " + key);
            for (String lang : langs) {
                String translated = I18n.translate(lang, key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "ترجمة " + lang + " لـ: " + key);
            }
        }
        // الشرحان الطويلان في الإعدادات مترجمان كاملين أيضاً
        for (String key : I18n.keys()) {
            if (key.startsWith("اختر نغمة خفيفة") || key.startsWith("الغفوة من إشعار التذكير")) {
                for (String lang : langs) {
                    check(!I18n.translate(lang, key).equals(key), "شرح مترجم " + lang);
                }
            }
        }
    }

    private static String readProjectFile(String relative) throws Exception {
        File file = new File(relative);
        if (!file.isFile()) {
            file = new File("workspace/android-tasks-app/" + relative);
        }
        check(file.isFile(), "ملف مشروع موجود: " + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** ربط فعلي لا منطق ميت في المستقبِل والمجدول والإعدادات. */
    private static void testSourceWiring() throws Exception {
        String receiver = readProjectFile("app/src/io/github/asaso/mahami/ReminderReceiver.java");
        check(receiver.contains("ACTION_SNOOZE_10MIN"), "زر غفوة 10 دقائق في الإشعار");
        check(receiver.contains("ReminderAlert.playAlert"), "النغمة تُشغَّل عند وصول التذكير");
        check(receiver.contains("goAsync()"), "العملية تبقى حية أثناء النغمة");
        check(receiver.contains("ReminderAlert.ensureChannel"), "القناة الصامتة من ReminderAlert");

        String scheduler = readProjectFile("app/src/io/github/asaso/mahami/ReminderScheduler.java");
        check(scheduler.contains("effectiveReminderAt"), "الجدولة تحترم الغفوة");
        check(scheduler.contains("snoozeUuids"), "الغفوة تصمد بعد الإقلاع/المزامنة");
        int snoozeStart = scheduler.indexOf("public static long snooze(");
        check(snoozeStart >= 0, "دالة غفوة عامة موجودة");
        String snoozeBody = scheduler.substring(snoozeStart);
        check(!snoozeBody.contains("t.reminderAt ="), "الغفوة لا تكتب فوق الموعد الأصلي");
        check(!snoozeBody.contains("db.update"), "الغفوة لا تعدّل المهمة في القاعدة");

        String settings = readProjectFile("app/src/io/github/asaso/mahami/SettingsSectionActivity.java");
        check(settings.contains("ReminderAlert.preview"), "معاينة عند اختيار النغمة/المستوى");
        check(settings.contains("previewVibration"), "معاينة اهتزاز عند اختياره");
        check(
                settings.contains("TONE_NAMES_AR") && settings.contains("VIBRATE_NAMES_AR"),
                "خيارات النغمة والاهتزاز في الإعدادات");

        String main = readProjectFile("app/src/io/github/asaso/mahami/MainActivity.java");
        check(main.contains("ReminderSnoozeUi.show"), "غفوة من قائمة المهمة داخل التطبيق");

        String alert = readProjectFile("app/src/io/github/asaso/mahami/ReminderAlert.java");
        check(alert.contains("setSound(null, null)"), "القناة صامتة فعلاً");
        check(alert.contains("openFd"), "النغمة من أصل حقيقي مباشرة");
        check(!alert.contains("renderTone"), "لا صوت مولّد بديلاً عن الحقيقي");
    }
}
