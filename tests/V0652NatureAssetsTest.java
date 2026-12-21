import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.SoundLogic;

import java.io.File;

public class V0652NatureAssetsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        check(
                BackgroundLogic.BG_COUNT == 19 && BackgroundLogic.BG_NAMES_AR.length == 19,
                "عشر خلفيات طبيعية جديدة");
        check(
                SoundLogic.SOUND_COUNT == 27 && SoundLogic.SOUND_NAMES_AR.length == 27,
                "عشرة أصوات جديدة");
        String[] bgs = {
            "mountain_lake",
            "waterfall",
            "meadow",
            "autumn",
            "snow",
            "bamboo",
            "beach_sunset",
            "canyon",
            "lavender",
            "starry_pines"
        };
        for (String bg : bgs) {
            check(
                    new File("app/assets/backgrounds/bg_" + bg + ".webp").length() > 1000,
                    "خلفية " + bg);
        }
        String[] sounds = {
            "birds_dawn",
            "owl_night",
            "bees",
            "waterfall",
            "thunder_rain",
            "gulls",
            "leaves_wind",
            "wolf_distant",
            "rain_tent",
            "jungle_night"
        };
        for (String snd : sounds) {
            check(
                    new File("app/assets/sounds/sound_" + snd + ".ogg").length() > 10000,
                    "صوت " + snd);
        }
        System.out.println("V0652NatureAssetsTest: " + passed + " فحصاً ناجحاً");
    }
}
