import io.github.asaso.mahami.SoundLogic;

import java.io.File;

/**
 * اختبارات 6.7-beta للموارد الحقيقية: وجود ملفات assets المنظمة (خلفيات/أصوات/نغمات) بأحجام معقولة،
 * وخلط العيّنات الخارجية الحقيقية عبر Mixer بنفس منطق المستويات والتلاشي، وعودة NaN للتوليد
 * (الضوضاء البنية).
 */
public class V67AssetsTest {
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
        String[] backgrounds = {
            "bg_rain.webp",
            "bg_forest.webp",
            "bg_waves.webp",
            "bg_aurora.webp",
            "bg_desert.webp",
            "bg_geometric.webp"
        };
        long bgTotal = 0;
        for (String name : backgrounds) {
            File f = asset("backgrounds/" + name);
            check(f.isFile() && f.length() > 10000 && f.length() < 400000, "خلفية " + name);
            bgTotal += f.length();
        }
        check(bgTotal < 1500000, "حجم الخلفيات الإجمالي " + bgTotal);

        String[] sounds = {
            "sound_rain.ogg",
            "sound_wind.ogg",
            "sound_waves.ogg",
            "sound_fire_crackle.ogg",
            "sound_cafe.ogg",
            "sound_white_noise.ogg",
            "sound_pink_noise.ogg"
        };
        long soundTotal = 0;
        for (String name : sounds) {
            File f = asset("sounds/" + name);
            check(f.isFile() && f.length() > 10000 && f.length() < 400000, "صوت " + name);
            soundTotal += f.length();
        }
        check(soundTotal < 2000000, "حجم الأصوات الإجمالي " + soundTotal);

        String[] tones = {
            "tone_ting_bell.ogg",
            "tone_agogo_bell.ogg",
            "tone_train_chime.ogg",
            "tone_time_signal.ogg",
            "tone_beep.ogg"
        };
        for (String name : tones) {
            File f = asset("tones/" + name);
            check(f.isFile() && f.length() > 1000 && f.length() < 150000, "نغمة " + name);
        }

        // خلط خارجي: مطر خارجي ثابت ينتج خرجاً غير صفري محدوداً،
        // والكتم الكامل يبقى صامتاً، وNaN يعود للتوليد بلا انهيار.
        SoundLogic.Mix mix = new SoundLogic.Mix();
        mix.master = 100;
        for (int i = 0; i < mix.levels.length; i++) mix.levels[i] = 0;
        mix.levels[SoundLogic.SOUND_RAIN] = 100;
        SoundLogic.Mixer mixer = new SoundLogic.Mixer(44100, 42L, mix);
        double[] external = new double[SoundLogic.SOUND_COUNT];
        java.util.Arrays.fill(external, Double.NaN);
        external[SoundLogic.SOUND_RAIN] = 0.5;
        double peak = 0;
        for (int i = 0; i < 44100; i++) {
            double s = mixer.nextSample(external);
            check(Math.abs(s) <= 1.0, "خرج محدود");
            peak = Math.max(peak, Math.abs(s));
        }
        check(peak > 0.05, "عيّنة خارجية مسموعة " + peak);

        SoundLogic.Mix muted = new SoundLogic.Mix();
        muted.master = 0;
        SoundLogic.Mixer silent = new SoundLogic.Mixer(44100, 7L, muted);
        double silentPeak = 0;
        for (int i = 0; i < 4410; i++) {
            silentPeak = Math.max(silentPeak, Math.abs(silent.nextSample(external)));
        }
        check(silentPeak < 0.001, "كتم كامل صامت " + silentPeak);

        System.out.println("V67AssetsTest: " + passed + " فحصاً ناجحاً");
    }
}
