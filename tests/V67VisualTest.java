import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.DisplayLogic;

/**
 * اختبارات JVM للمسار البصري 6.7-beta: تباين كل ألوان النص في كل ثيم ووضع على الخلفية والسطح والسطح
 * البديل، أبيض الترويسة، وضوح الحدود، خلط الألوان وصبغات الشارات، وتعتيم لون التمييز الليلي لطرف
 * الترويسة، ورموز الزوايا.
 */
public class V67VisualTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            for (int mode = 0; mode < 2; mode++) {
                boolean dark = mode == 0;
                BackgroundLogic.Palette p = BackgroundLogic.palette(theme, dark);
                String label = BackgroundLogic.THEME_NAMES_AR[theme] + (dark ? " ليلي" : " نهاري");
                int[] textColors = {p.ink, p.muted, p.teal, p.indigo, p.red, p.amber, p.blue};
                String[] names = {"حبر", "باهت", "تمييز", "نيلي", "أحمر", "كهرماني", "أزرق"};
                int[] grounds = {p.bg, p.surface, p.surfaceAlt};
                String[] groundNames = {"خلفية", "سطح", "سطح بديل"};
                for (int i = 0; i < textColors.length; i++) {
                    for (int j = 0; j < grounds.length; j++) {
                        double ratio = BackgroundLogic.contrastRatio(textColors[i], grounds[j]);
                        check(
                                ratio >= 4.5,
                                "تباين "
                                        + names[i]
                                        + "/"
                                        + groundNames[j]
                                        + " "
                                        + label
                                        + ": "
                                        + ratio);
                    }
                    // صبغة شارة بلون النص فوق السطح تبقى مقروءة
                    double tintRatio =
                            BackgroundLogic.contrastRatio(
                                    textColors[i],
                                    BackgroundLogic.tintOn(textColors[i], p.surface));
                    check(
                            tintRatio >= 4.5,
                            "تباين صبغة " + names[i] + " " + label + ": " + tintRatio);
                }
                check(
                        BackgroundLogic.contrastRatio(0xFFFFFFFF, p.headerFrom) >= 4.5,
                        "أبيض/طرف ترويسة أول " + label);
                check(
                        BackgroundLogic.contrastRatio(0xFFFFFFFF, p.headerTo) >= 4.5,
                        "أبيض/طرف ترويسة ثانٍ " + label);
                check(
                        BackgroundLogic.contrastRatio(p.border, p.bg) >= 1.35,
                        "وضوح حد/خلفية "
                                + label
                                + ": "
                                + BackgroundLogic.contrastRatio(p.border, p.bg));
                check(
                        BackgroundLogic.contrastRatio(p.border, p.surface) >= 1.35,
                        "وضوح حد/سطح " + label);
                // نص داكن فوق تعبئة التمييز الساطعة ليلاً، وأبيض
                // فوقها نهاراً (اختيار textOn في BaseActivity)
                if (dark) {
                    check(
                            BackgroundLogic.contrastRatio(BackgroundLogic.ON_ACCENT_DARK, p.teal)
                                    >= 4.5,
                            "نص داكن/تمييز " + label);
                } else {
                    check(
                            BackgroundLogic.contrastRatio(0xFFFFFFFF, p.teal) >= 4.5,
                            "أبيض/تمييز " + label);
                }
            }
        }

        // خلط الألوان: طرفان ووسط وتقييد النسبة
        check(BackgroundLogic.mix(0xFF102030, 0xFFF0E0D0, 0) == 0xFF102030, "خلط 0٪ = الأول");
        check(BackgroundLogic.mix(0xFF102030, 0xFFF0E0D0, 100) == 0xFFF0E0D0, "خلط 100٪ = الثاني");
        check(
                BackgroundLogic.mix(0xFF000000, 0xFFFFFFFF, 50) == 0xFF808080,
                "خلط أسود/أبيض للنصف رمادي");
        check(BackgroundLogic.mix(0xFF000000, 0xFFFFFFFF, -20) == 0xFF000000, "خلط سالب يُقيّد");
        check(BackgroundLogic.mix(0xFF000000, 0xFFFFFFFF, 500) == 0xFFFFFFFF, "خلط زائد يُقيّد");
        check(
                BackgroundLogic.tintOn(0xFF000000, 0xFFFFFFFF)
                        == BackgroundLogic.mix(0xFF000000, 0xFFFFFFFF, 90),
                "صبغة = 10٪ لون فوق السطح");

        // تعتيم ألوان التمييز الليلية الساطعة لطرف الترويسة:
        // الأبيض فوقها بعد الخلط بالنصف مع الأسود >= 4.5
        int[] brightAccents = {
            0xFF2DD4BF,
            0xFFA78BFA,
            0xFFFB923C,
            0xFFF472B6,
            0xFF38BDF8,
            0xFF4ADE80,
            0xFFFACC15,
            0xFFF87171
        };
        for (int accent : brightAccents) {
            int header = BackgroundLogic.mix(accent, 0xFF000000, 50);
            check(
                    BackgroundLogic.contrastRatio(0xFFFFFFFF, header) >= 4.5,
                    "أبيض/ترويسة تمييز معتّم " + Integer.toHexString(accent));
        }

        // رموز الزوايا الموحّدة واحترام إعداد المستخدم
        check(
                DisplayLogic.RADIUS_CARD == 18
                        && DisplayLogic.RADIUS_BUBBLE == 18
                        && DisplayLogic.RADIUS_CONTROL == 14
                        && DisplayLogic.RADIUS_PILL == 999,
                "رموز زوايا 6.7");
        check(
                DisplayLogic.scaledCorner(DisplayLogic.RADIUS_CARD, 16) == 18,
                "زاوية بطاقة افتراضية");
        check(
                DisplayLogic.scaledCorner(DisplayLogic.RADIUS_CARD, 0) == 0,
                "زوايا حادة باختيار المستخدم");
        check(
                DisplayLogic.scaledCorner(DisplayLogic.RADIUS_PILL, 0) == 999,
                "الدائري يبقى دائرياً");

        System.out.println("V67VisualTest: " + passed + " اختباراً ناجحاً");
    }
}
