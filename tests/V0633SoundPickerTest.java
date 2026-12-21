import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SoundLogic;

import java.io.File;

/**
 * اختبارات JVM لمسار 3 من 0.6.33: أصوات مساعدة جديدة بعد الثمانية الأصلية دون إعادة ترقيم، توافق
 * مزيج محفوظ قديم (v1/v2 بثماني قنوات)، منطق منتقي الأصوات (مسودة لا تطبَّق إلا بالتأكيد، حفظ
 * المستويات والمحليات)، وجود ملفات الأصول الجديدة بأحجام خفيفة، وترجمة الأسماء الجديدة للغات الست.
 * منطق نقي وملفات فقط.
 */
public class V0633SoundPickerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static File asset(String rel) {
        String[] roots = {"app/assets/", "../app/assets/", "android-tasks-app/app/assets/"};
        for (String root : roots) {
            File f = new File(root + rel);
            if (f.isFile()) return f;
        }
        return new File("app/assets/" + rel);
    }

    public static void main(String[] args) {
        // ---------- القنوات الجديدة بعد الأصلية ----------
        check(SoundLogic.SOUND_COUNT == 27, "17 قناة خلفية");
        check(
                SoundLogic.SOUND_RAIN == 0 && SoundLogic.SOUND_BROWN == 7,
                "معرّفات الأصلية لم تتغيّر");
        check(
                SoundLogic.SOUND_STREAM == 8
                        && SoundLogic.SOUND_LIBRARY == 9
                        && SoundLogic.SOUND_FROGS == 10
                        && SoundLogic.SOUND_CRICKETS == 11
                        && SoundLogic.SOUND_CLASSROOM == 12
                        && SoundLogic.SOUND_FOREST == 13
                        && SoundLogic.SOUND_METRONOME == 14
                        && SoundLogic.SOUND_TICKTOCK == 15
                        && SoundLogic.SOUND_COUNTDOWN == 16,
                "معرّفات جديدة متسلسلة بعد الأصلية");
        check(SoundLogic.SOUND_NAMES_AR.length == SoundLogic.SOUND_COUNT, "اسم لكل قناة");
        String[] newNames = {
            "جدول ماء",
            "مكتبة",
            "ضفادع ليلاً",
            "صراصير ليل",
            "قاعة دراسية",
            "طبيعة برية",
            "مترونوم",
            "تيك توك",
            "عد تنازلي"
        };
        for (int i = 0; i < newNames.length; i++) {
            check(
                    newNames[i].equals(SoundLogic.soundNameAr(8 + i)),
                    "اسم القناة الجديدة " + newNames[i]);
        }

        // ---------- توافق مزيج محفوظ قديم ----------
        SoundLogic.Mix oldV2 = SoundLogic.Mix.decode("v2:81:60,0,35,0,0,0,0,0:10100000:");
        check(
                oldV2.master == 81
                        && oldV2.isAudible(SoundLogic.SOUND_RAIN)
                        && oldV2.isAudible(SoundLogic.SOUND_WAVES)
                        && oldV2.activeCount() == 2,
                "مزيج v2 قديم يُفكّ كما كان");
        for (int id = 8; id < SoundLogic.SOUND_COUNT; id++) {
            check(
                    oldV2.levelOf(id) == 0 && !oldV2.isEnabled(id),
                    "قناة جديدة صفر مطفأة بعد فكّ قديم " + id);
        }
        SoundLogic.Mix oldV1 = SoundLogic.Mix.decode("v1:70:60,0,0,0,0,0,0,0");
        check(
                oldV1.activeCount() == 1 && !oldV1.isEnabled(SoundLogic.SOUND_STREAM),
                "مزيج v1 قديم لا يشغّل قنوات جديدة");
        // ذهاب وعودة بالصيغة الموسّعة
        SoundLogic.Mix expanded = SoundLogic.Mix.decode("v2:70:60,0,35,0,0,0,0,0:10100000:");
        expanded.setLevel(SoundLogic.SOUND_CRICKETS, 45);
        expanded.setLevel(SoundLogic.SOUND_METRONOME, 30);
        SoundLogic.Mix roundTrip = SoundLogic.Mix.decode(expanded.encodeV2());
        check(
                roundTrip.levelOf(SoundLogic.SOUND_CRICKETS) == 45
                        && roundTrip.isAudible(SoundLogic.SOUND_CRICKETS)
                        && roundTrip.levelOf(SoundLogic.SOUND_METRONOME) == 30
                        && roundTrip.activeCount() == 4,
                "ذهاب وعودة v2 بالقنوات الجديدة");

        // ---------- منطق المنتقي ----------
        SoundLogic.Mix current = new SoundLogic.Mix();
        current.master = 66;
        current.setLevel(SoundLogic.SOUND_RAIN, 55);
        current.setLevel(SoundLogic.SOUND_FOREST, 40);
        current.setEnabled(SoundLogic.SOUND_FOREST, false);
        current.ensureLocal("local_a");
        current.setLocalLevel("local_a", 70);
        boolean[] draft = SoundLogic.pickerSelection(current);
        check(
                draft.length == SoundLogic.SOUND_COUNT
                        && draft[SoundLogic.SOUND_RAIN]
                        && !draft[SoundLogic.SOUND_FOREST]
                        && SoundLogic.pickerSelectedCount(draft) == 1,
                "مسودة المنتقي من المسموع فعلاً فقط");
        draft[SoundLogic.SOUND_RAIN] = false;
        draft[SoundLogic.SOUND_FOREST] = true;
        draft[SoundLogic.SOUND_TICKTOCK] = true;
        // قبل التأكيد: المزيج الأصلي لم يتغيّر
        check(
                current.isAudible(SoundLogic.SOUND_RAIN)
                        && !current.isAudible(SoundLogic.SOUND_TICKTOCK),
                "المسودة لا تطبَّق قبل التأكيد");
        SoundLogic.Mix applied = SoundLogic.applyPickerSelection(current, draft);
        check(
                !applied.isEnabled(SoundLogic.SOUND_RAIN)
                        && applied.levelOf(SoundLogic.SOUND_RAIN) == 55,
                "إلغاء اختيار يطفئ ويحفظ المستوى");
        check(
                applied.isAudible(SoundLogic.SOUND_FOREST)
                        && applied.levelOf(SoundLogic.SOUND_FOREST) == 40,
                "اختيار قناة مطفأة يعيد مستواها المحفوظ");
        check(
                applied.isAudible(SoundLogic.SOUND_TICKTOCK)
                        && applied.levelOf(SoundLogic.SOUND_TICKTOCK)
                                == SoundLogic.DEFAULT_CHANNEL_LEVEL,
                "اختيار قناة صفر يرفعها للافتراضي");
        check(
                applied.master == 66
                        && applied.localById("local_a") != null
                        && applied.localById("local_a").enabled
                        && applied.localById("local_a").level == 70,
                "المستوى العام والمحليات كما هي بعد التأكيد");
        check(current.isAudible(SoundLogic.SOUND_RAIN), "التطبيق لا يعدّل المزيج الأصلي");
        // مسودة فارغة/قصيرة/معدومة آمنة
        check(
                SoundLogic.applyPickerSelection(current, null).activeCount() == 1,
                "مسودة معدومة تطفئ المدمجة وتبقي المحلية");
        check(
                SoundLogic.pickerSelectedCount(null) == 0
                        && SoundLogic.pickerSelection(null).length == SoundLogic.SOUND_COUNT,
                "مدخلات معدومة آمنة");

        // ---------- عيّنة خارجية لقناة جديدة وNaN صامت ----------
        SoundLogic.Mix streamMix = new SoundLogic.Mix();
        streamMix.master = 100;
        for (int i = 0; i < streamMix.levels.length; i++) {
            streamMix.levels[i] = 0;
            streamMix.enabled[i] = false;
        }
        streamMix.setLevel(SoundLogic.SOUND_STREAM, 100);
        double[] external = new double[SoundLogic.SOUND_COUNT];
        java.util.Arrays.fill(external, Double.NaN);
        external[SoundLogic.SOUND_STREAM] = 0.5;
        SoundLogic.Mixer mixer = new SoundLogic.Mixer(44100, 42L, streamMix);
        double peak = 0;
        for (int i = 0; i < 44100; i++) {
            peak = Math.max(peak, Math.abs(mixer.nextSample(external)));
        }
        check(peak > 0.05, "تسجيل جدول الماء مسموع عبر الخلاط");
        // بلا تسجيل (NaN) القناة الجديدة صامتة: لا بديل مولّد
        external[SoundLogic.SOUND_STREAM] = Double.NaN;
        SoundLogic.Mixer silent = new SoundLogic.Mixer(44100, 7L, streamMix);
        double silentPeak = 0;
        for (int i = 0; i < 44100; i++) {
            silentPeak = Math.max(silentPeak, Math.abs(silent.nextSample(external)));
        }
        check(silentPeak < 0.001, "قناة جديدة بلا تسجيل صامتة لا مولّدة");

        // ---------- ملفات الأصول الجديدة ----------
        String[] newSounds = {
            "sound_stream.ogg",
            "sound_library.ogg",
            "sound_frogs.ogg",
            "sound_crickets.ogg",
            "sound_classroom.ogg",
            "sound_forest.ogg",
            "sound_metronome.ogg",
            "sound_ticktock.ogg"
        };
        long newTotal = 0;
        for (String name : newSounds) {
            File f = asset("sounds/" + name);
            check(
                    f.isFile() && f.length() > 3000 && f.length() < 320000,
                    "أصل جديد خفيف " + name + " " + f.length());
            newTotal += f.length();
        }
        check(newTotal < 1100000, "مجموع الأصوات الجديدة خفيف " + newTotal);
        // العد التنازلي يعيد استخدام إشارة الوقت الموجودة
        check(
                asset("tones/tone_time_signal.ogg").isFile(),
                "إشارة الوقت للعد التنازلي موجودة بلا تكرار");
        String[] allSounds = {
            "sound_rain.ogg",
            "sound_wind.ogg",
            "sound_waves.ogg",
            "sound_fire_crackle.ogg",
            "sound_cafe.ogg",
            "sound_white_noise.ogg",
            "sound_pink_noise.ogg",
            "sound_stream.ogg",
            "sound_library.ogg",
            "sound_frogs.ogg",
            "sound_crickets.ogg",
            "sound_classroom.ogg",
            "sound_forest.ogg",
            "sound_metronome.ogg",
            "sound_ticktock.ogg"
        };
        long soundsTotal = 0;
        for (String name : allSounds) {
            soundsTotal += asset("sounds/" + name).length();
        }
        check(soundsTotal < 2600000, "مجموع أصوات الخلفية خفيف " + soundsTotal);

        // ---------- ترجمة الأسماء والمنتقي للغات الست ----------
        String[] pickerKeys = {
            "جدول ماء",
            "مكتبة",
            "ضفادع ليلاً",
            "صراصير ليل",
            "قاعة دراسية",
            "طبيعة برية",
            "مترونوم",
            "تيك توك",
            "عد تنازلي",
            "منتقي الأصوات",
            "منتقي أصوات التركيز",
            "مختار",
            "تأكيد الاختيار"
        };
        for (String key : pickerKeys) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String translated = I18n.translate(I18n.LANGUAGES[i], key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "ترجمة " + key + " إلى " + I18n.LANGUAGES[i]);
            }
        }

        System.out.println("V0633SoundPickerTest: " + passed + " فحصاً ناجحاً");
    }
}
