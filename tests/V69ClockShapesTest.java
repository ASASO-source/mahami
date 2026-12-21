import io.github.asaso.mahami.ClockDisplayLogic;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * اختبارات JVM لأشكال ساعة التركيز 6.9-beta: الأنماط الجديدة ومعرّفاتها الثابتة، ملف إعدادات لكل
 * نمط (حفظ/استرجاع بالترميز النقي)، ترحيل إعدادات 6.8، حدود الهندسة بلا قص، الأرقام أحادية العرض
 * tabular، أوضاع الثواني، وسرعة الحركة.
 */
public class V69ClockShapesTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkClose(float actual, float expected, String name) {
        check(Math.abs(actual - expected) < 0.001f, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        // ---------- الأنماط والمعرّفات الثابتة ----------
        check(ClockDisplayLogic.STYLE_COUNT == 13, "13 نمطاً");
        check(
                ClockDisplayLogic.STYLE_RING == 0
                        && ClockDisplayLogic.STYLE_DIGITS == 1
                        && ClockDisplayLogic.STYLE_ARC_BAR == 2
                        && ClockDisplayLogic.STYLE_MINIMAL == 3,
                "أرقام أنماط 6.8 كما هي");
        String[] expectedIds = {
            "ring",
            "digits",
            "arc_bar",
            "minimal",
            "double_ring",
            "wide_arc",
            "huge_digits",
            "hourglass",
            "pulse_wave",
            "pie_sector",
            "industrial",
            "linear_h",
            "linear_v",
        };
        Set<String> seenIds = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            check(
                    expectedIds[i].equals(ClockDisplayLogic.styleId(i)),
                    "معرّف ثابت " + expectedIds[i]);
            check(
                    ClockDisplayLogic.styleFromId(expectedIds[i]) == i,
                    "استرجاع نمط من معرّفه " + expectedIds[i]);
            check(seenIds.add(ClockDisplayLogic.styleId(i)), "معرّف فريد " + expectedIds[i]);
            check(seenNames.add(ClockDisplayLogic.styleNameAr(i)), "اسم عربي فريد للنمط " + i);
            check(
                    ClockDisplayLogic.profileKey(i).startsWith("clock_"),
                    "مفتاح ملف مسبوق clock_ للنمط " + i);
            check(
                    ClockDisplayLogic.profileKey(i).endsWith(expectedIds[i]),
                    "مفتاح ملف ينتهي بالمعرّف " + expectedIds[i]);
        }
        check(
                ClockDisplayLogic.allStyleIds().length == ClockDisplayLogic.STYLE_COUNT,
                "قائمة المعرّفات كاملة");
        check(
                ClockDisplayLogic.allStyles().length == ClockDisplayLogic.STYLE_COUNT,
                "قائمة الأنماط كاملة");
        check(
                ClockDisplayLogic.styleFromId("مجهول") == ClockDisplayLogic.STYLE_RING,
                "معرّف مجهول يعود للحلقة");
        check(
                ClockDisplayLogic.styleFromId(null) == ClockDisplayLogic.STYLE_RING,
                "معرّف فارغ يعود للحلقة");
        check(!ClockDisplayLogic.isValidStyleId("double-ring"), "معرّف بشرطة غير صالح");
        check(ClockDisplayLogic.isValidStyleId("double_ring"), "معرّف double_ring صالح");
        check(
                ClockDisplayLogic.normalizeStyle(ClockDisplayLogic.STYLE_LINEAR_V)
                        == ClockDisplayLogic.STYLE_LINEAR_V,
                "آخر نمط يبقى");
        check(
                ClockDisplayLogic.normalizeStyle(13) == ClockDisplayLogic.STYLE_RING,
                "نمط مستقبلي يعود للحلقة");

        // حسم النمط النشط: النصي أولاً ثم رقم 6.8
        check(
                ClockDisplayLogic.resolveActiveStyle(2, "hourglass")
                        == ClockDisplayLogic.STYLE_HOURGLASS,
                "المعرّف النصي يغلب الرقم");
        check(ClockDisplayLogic.resolveActiveStyle(2, null) == 2, "رقم 6.8 عند غياب النصي (ترحيل)");
        check(ClockDisplayLogic.resolveActiveStyle(2, "فساد") == 2, "نصي فاسد يعود لرقم 6.8");
        check(
                ClockDisplayLogic.resolveActiveStyle(99, null) == ClockDisplayLogic.STYLE_RING,
                "كلاهما فاسد يعود للحلقة");

        // ---------- افتراضيات كل شكل ----------
        ClockDisplayLogic.StyleProfile huge =
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_HUGE_DIGITS);
        check(
                huge.fontPct > 100
                        && huge.secondsMode == ClockDisplayLogic.SECONDS_SIDE
                        && huge.digitWeight == ClockDisplayLogic.WEIGHT_EXTRA,
                "ضخم: خط أكبر وثوانٍ جانبية ووزن أثقل");
        ClockDisplayLogic.StyleProfile wide =
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_WIDE_ARC);
        check(wide.thicknessPct >= 140 && wide.sweepDeg == 240, "قوس عريض: سُمك كبير ومسح 240");
        check(
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_INDUSTRIAL).digitStyle
                        == ClockDisplayLogic.DIGIT_STYLE_MONO,
                "صناعية: خط أحادي افتراضياً");
        check(
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_PULSE_WAVE).motion
                        == ClockDisplayLogic.MOTION_PULSE,
                "موجة: حركة نبض افتراضياً");
        check(
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_LINEAR_V).secondsMode
                        == ClockDisplayLogic.SECONDS_SIDE,
                "خطي عمودي: ثوانٍ جانبية");
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            ClockDisplayLogic.StyleProfile p = ClockDisplayLogic.defaultProfile(i);
            check(p.tabular, "tabular مفعّل افتراضياً للنمط " + i);
            check(p.sizePct == ClockDisplayLogic.SIZE_DEFAULT_PCT, "حجم افتراضي كامل للنمط " + i);
            int[] base = ClockDisplayLogic.baseSizeDp(i);
            check(base[0] >= 200 && base[1] >= 170, "أساس كبير للنمط " + i);
        }
        check(
                ClockDisplayLogic.baseSizeDp(ClockDisplayLogic.STYLE_LINEAR_V)[1]
                        > ClockDisplayLogic.baseSizeDp(ClockDisplayLogic.STYLE_LINEAR_V)[0],
                "خطي عمودي أطول من عرضه");
        check(
                ClockDisplayLogic.baseSizeDp(ClockDisplayLogic.STYLE_LINEAR_H)[0]
                        > ClockDisplayLogic.baseSizeDp(ClockDisplayLogic.STYLE_LINEAR_H)[1],
                "خطي أفقي أعرض من ارتفاعه");
        check(
                ClockDisplayLogic.isCircularStyle(ClockDisplayLogic.STYLE_PIE_SECTOR)
                        && !ClockDisplayLogic.isCircularStyle(ClockDisplayLogic.STYLE_HOURGLASS),
                "تصنيف دائري/لوحي");
        check(
                ClockDisplayLogic.needsContinuousFrames(ClockDisplayLogic.STYLE_PULSE_WAVE)
                        && !ClockDisplayLogic.needsContinuousFrames(ClockDisplayLogic.STYLE_RING),
                "إطارات مستمرة للموجة فقط من أمثالها");

        // ---------- تقييد ملف فاسد لحدوده ----------
        ClockDisplayLogic.StyleProfile raw = new ClockDisplayLogic.StyleProfile();
        raw.sizePct = 9999;
        raw.aspectPct = 1;
        raw.thicknessPct = -5;
        raw.fontPct = 9999;
        raw.capStyle = 7;
        raw.cornerPct = 500;
        raw.gapPct = -10;
        raw.markerMode = 99;
        raw.digitWeight = -1;
        raw.digitStyle = 42;
        raw.secondsMode = 9;
        raw.motion = 9;
        raw.motionSpeedPct = 10000;
        raw.discOpacityPct = 300;
        raw.secondaryPct = 1;
        raw.sweepDeg = 999;
        raw.tickCount = 999;
        ClockDisplayLogic.StyleProfile clean =
                ClockDisplayLogic.sanitizeProfile(ClockDisplayLogic.STYLE_RING, raw);
        check(
                clean.sizePct == ClockDisplayLogic.SIZE_MAX_PCT
                        && clean.aspectPct == ClockDisplayLogic.ASPECT_MIN_PCT
                        && clean.thicknessPct == ClockDisplayLogic.THICKNESS_MIN_PCT
                        && clean.fontPct == ClockDisplayLogic.FONT_MAX_PCT
                        && clean.capStyle == ClockDisplayLogic.CAP_ROUND
                        && clean.cornerPct == ClockDisplayLogic.CORNER_MAX_PCT
                        && clean.gapPct == ClockDisplayLogic.GAP_MIN_PCT
                        && clean.markerMode == ClockDisplayLogic.MARKER_MOVING_DOT
                        && clean.digitWeight == ClockDisplayLogic.WEIGHT_BOLD
                        && clean.digitStyle == ClockDisplayLogic.DIGIT_STYLE_APP
                        && clean.secondsMode == ClockDisplayLogic.SECONDS_INTEGRATED
                        && clean.motion == ClockDisplayLogic.MOTION_SMOOTH
                        && clean.motionSpeedPct == ClockDisplayLogic.SPEED_MAX_PCT
                        && clean.discOpacityPct == ClockDisplayLogic.DISC_MAX_PCT
                        && clean.secondaryPct == ClockDisplayLogic.SECONDARY_MIN_PCT
                        && clean.sweepDeg == ClockDisplayLogic.SWEEP_MAX_DEG
                        && clean.tickCount == ClockDisplayLogic.TICKS_MAX,
                "تقييد كل قيم الملف الفاسدة");
        check(raw.sizePct == 9999 && raw.sweepDeg == 999, "التنقية لا تعدّل أصل الملف");
        check(
                ClockDisplayLogic.sanitizeProfile(ClockDisplayLogic.STYLE_RING, null) != null,
                "ملف null يعطي قيماً آمنة");

        // ---------- حفظ/استرجاع لكل نمط بالترميز ----------
        Map<String, String> store = new HashMap<>();
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            ClockDisplayLogic.StyleProfile custom = ClockDisplayLogic.defaultProfile(i);
            custom.sizePct = 60 + i * 7; // مختلف لكل نمط
            custom.thicknessPct = 50 + i * 11;
            custom.secondsMode = i % 3;
            custom.markerMode = i % 4;
            custom.tabular = i % 2 == 0;
            custom.showDescription = i % 2 == 1;
            store.put(ClockDisplayLogic.profileKey(i), ClockDisplayLogic.encodeProfile(i, custom));
        }
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            ClockDisplayLogic.StyleProfile back =
                    ClockDisplayLogic.decodeProfile(store.get(ClockDisplayLogic.profileKey(i)), i);
            check(
                    back.sizePct == 60 + i * 7
                            && back.thicknessPct == 50 + i * 11
                            && back.secondsMode == i % 3
                            && back.markerMode == i % 4
                            && back.tabular == (i % 2 == 0)
                            && back.showDescription == (i % 2 == 1),
                    "استرجاع ملف النمط " + i + " كما حُفظ");
        }
        // تعديل نمط لا يمس غيره
        ClockDisplayLogic.StyleProfile edited =
                ClockDisplayLogic.decodeProfile(
                        store.get(ClockDisplayLogic.profileKey(ClockDisplayLogic.STYLE_RING)),
                        ClockDisplayLogic.STYLE_RING);
        edited.sizePct = 160;
        store.put(
                ClockDisplayLogic.profileKey(ClockDisplayLogic.STYLE_RING),
                ClockDisplayLogic.encodeProfile(ClockDisplayLogic.STYLE_RING, edited));
        check(
                ClockDisplayLogic.decodeProfile(
                                        store.get(
                                                ClockDisplayLogic.profileKey(
                                                        ClockDisplayLogic.STYLE_DIGITS)),
                                        ClockDisplayLogic.STYLE_DIGITS)
                                .sizePct
                        == 67,
                "تعديل حلقة لا يغيّر ملف الأرقام");

        // ترميز فاسد/مستقبلي يُتجاهل بأمان فوق الأساس
        ClockDisplayLogic.StyleProfile corrupt =
                ClockDisplayLogic.decodeProfile(
                        "1;size=abc;future=5;thick=180;broken;;", ClockDisplayLogic.STYLE_RING);
        check(
                corrupt.thicknessPct == 180
                        && corrupt.sizePct == ClockDisplayLogic.SIZE_DEFAULT_PCT,
                "فك ترميز فاسد جزئياً يطبّق الصالح فقط");
        check(
                ClockDisplayLogic.decodeProfile(null, ClockDisplayLogic.STYLE_WIDE_ARC)
                        .sameValues(
                                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_WIDE_ARC)),
                "ترميز فارغ يعطي افتراضيات الشكل");
        check(
                ClockDisplayLogic.decodeProfile("", ClockDisplayLogic.STYLE_RING)
                        .sameValues(ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_RING)),
                "ترميز خالٍ يعطي الافتراضيات");
        ClockDisplayLogic.StyleProfile seed =
                ClockDisplayLogic.migrateLegacyProfile(
                        ClockDisplayLogic.STYLE_RING,
                        175,
                        140,
                        false,
                        ClockDisplayLogic.MOTION_PULSE);
        ClockDisplayLogic.StyleProfile partial =
                ClockDisplayLogic.decodeProfile("1;size=120", ClockDisplayLogic.STYLE_RING, seed);
        check(
                partial.sizePct == 120
                        && partial.thicknessPct == 175
                        && partial.fontPct == 140
                        && !partial.showRounds
                        && partial.motion == ClockDisplayLogic.MOTION_PULSE,
                "حقول غائبة تبقى من بذرة الترحيل");

        // ---------- ترحيل 6.8 بلا فقدان ----------
        check(
                seed.thicknessPct == 175
                        && seed.fontPct == 140
                        && !seed.showRounds
                        && seed.motion == ClockDisplayLogic.MOTION_PULSE,
                "بذرة ترحيل ترث قيم 6.8 العامة");
        ClockDisplayLogic.Settings legacy = new ClockDisplayLogic.Settings();
        legacy.style = ClockDisplayLogic.STYLE_ARC_BAR;
        legacy.thicknessPct = 180;
        legacy.fontPct = 130;
        legacy.showRounds = false;
        legacy.motion = ClockDisplayLogic.MOTION_SECOND_STEP;
        legacy.countDirection = ClockDisplayLogic.COUNT_UP;
        ClockDisplayLogic.Settings migrated = legacy.sanitized();
        check(
                migrated.profile != null
                        && migrated.profile.thicknessPct == 180
                        && migrated.profile.fontPct == 130
                        && !migrated.profile.showRounds
                        && migrated.profile.motion == ClockDisplayLogic.MOTION_SECOND_STEP
                        && migrated.profile.sweepDeg == 240
                        && migrated.thicknessPct == 180
                        && migrated.countDirection == ClockDisplayLogic.COUNT_UP,
                "لقطة 6.8 تُرحَّل لملف نمطها مع مرآة مطابقة");
        // الملف مصدر الحقيقة والمرآة تتبعه
        ClockDisplayLogic.Settings withProfile = new ClockDisplayLogic.Settings();
        withProfile.style = ClockDisplayLogic.STYLE_DOUBLE_RING;
        withProfile.thicknessPct = 100;
        withProfile.profile = ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_DOUBLE_RING);
        withProfile.profile.thicknessPct = 190;
        withProfile.profile.fontPct = 90;
        ClockDisplayLogic.Settings synced = withProfile.sanitized();
        check(
                synced.thicknessPct == 190
                        && synced.fontPct == 90
                        && synced.motion == synced.profile.motion
                        && synced.showRounds == synced.profile.showRounds,
                "مرآة قديمة تتبع ملف النمط النشط");
        // نسخ اللقطة عميق: تعديل النسخة لا يمس الأصل
        ClockDisplayLogic.Settings copy = synced.copy();
        copy.profile.sizePct = 61;
        check(synced.profile.sizePct != 61, "نسخ عميق لملف اللقطة");

        // ---------- هندسة آمنة بلا قص مهما كانت القيم ----------
        float[][] avails = {
            {800, 800}, {1080, 600}, {300, 900}, {120, 120}, {40, 40}, {2000, 300}, {320, 320},
        };
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            for (int variant = 0; variant < 3; variant++) {
                ClockDisplayLogic.StyleProfile p = ClockDisplayLogic.defaultProfile(style);
                if (variant == 1) {
                    p.sizePct = ClockDisplayLogic.SIZE_MAX_PCT;
                    p.aspectPct = ClockDisplayLogic.ASPECT_MAX_PCT;
                    p.thicknessPct = ClockDisplayLogic.THICKNESS_MAX_PCT;
                    p.cornerPct = ClockDisplayLogic.CORNER_MAX_PCT;
                    p.gapPct = ClockDisplayLogic.GAP_MAX_PCT;
                    p.secondaryPct = ClockDisplayLogic.SECONDARY_MAX_PCT;
                } else if (variant == 2) {
                    p.sizePct = ClockDisplayLogic.SIZE_MIN_PCT;
                    p.aspectPct = ClockDisplayLogic.ASPECT_MIN_PCT;
                    p.thicknessPct = ClockDisplayLogic.THICKNESS_MIN_PCT;
                    p.cornerPct = 0;
                    p.gapPct = 0;
                    p.secondaryPct = ClockDisplayLogic.SECONDARY_MIN_PCT;
                }
                for (float[] avail : avails) {
                    ClockDisplayLogic.Layout l =
                            ClockDisplayLogic.computeLayout(style, p, avail[0], avail[1], 2.5f);
                    String tag =
                            "هندسة نمط "
                                    + style
                                    + " متغير "
                                    + variant
                                    + " متاح "
                                    + avail[0]
                                    + "x"
                                    + avail[1];
                    check(
                            l.boxW <= avail[0] + 0.01f && l.boxH <= avail[1] + 0.01f,
                            tag + ": صندوق داخل الحدود");
                    float minSide = Math.min(l.boxW, l.boxH);
                    check(
                            l.radius + l.strokePx / 2f <= minSide / 2f + 0.01f,
                            tag + ": حلقة بلا قص");
                    check(l.cornerRadiusPx <= minSide / 2f + 0.01f, tag + ": استدارة داخل الصندوق");
                    check(
                            l.innerRadius <= l.radius + 0.01f && l.discRadius <= l.radius + 0.01f,
                            tag + ": ثانوي وقرص داخل نصف القطر");
                    check(l.gapPx <= l.radius * 0.35f + 0.01f, tag + ": مسافة مقيّدة");
                    check(
                            l.strokePx >= 1f && l.strokePx <= minSide * 0.22f + 0.01f,
                            tag + ": سُمك مقيّد");
                    check(l.boxW > 0 && l.boxH > 0, tag + ": صندوق موجب");
                }
            }
        }
        ClockDisplayLogic.Layout empty =
                ClockDisplayLogic.computeLayout(ClockDisplayLogic.STYLE_RING, null, 0, 0, 2f);
        check(empty.boxW == 0 && empty.radius == 0, "متاح صفر يعطي هندسة صفرية آمنة");
        ClockDisplayLogic.Layout nanDensity =
                ClockDisplayLogic.computeLayout(
                        ClockDisplayLogic.STYLE_RING, null, 400, 400, Float.NaN);
        check(nanDensity.boxW > 0 && nanDensity.boxW <= 400, "كثافة NaN لا تكسر الهندسة");

        // الحجم المرغوب: حدود ونسبة وحجم
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            ClockDisplayLogic.StyleProfile p = ClockDisplayLogic.defaultProfile(style);
            p.sizePct = ClockDisplayLogic.SIZE_MAX_PCT;
            p.aspectPct = ClockDisplayLogic.ASPECT_MAX_PCT;
            int[] desired = ClockDisplayLogic.desiredSizeDp(style, p, 2.6f);
            check(
                    desired[0] >= 120
                            && desired[0] <= 460
                            && desired[1] >= 100
                            && desired[1] <= 560,
                    "حجم مرغوب مقيّد للنمط " + style);
        }
        ClockDisplayLogic.StyleProfile square =
                ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_RING);
        int[] squareSize =
                ClockDisplayLogic.desiredSizeDp(ClockDisplayLogic.STYLE_RING, square, 1f);
        square.aspectPct = ClockDisplayLogic.ASPECT_MAX_PCT;
        int[] widerSize = ClockDisplayLogic.desiredSizeDp(ClockDisplayLogic.STYLE_RING, square, 1f);
        check(
                widerSize[0] > squareSize[0] && widerSize[1] < squareSize[1],
                "نسبة أكبر تعني أعرض وأقصر");
        square.aspectPct = 100;
        square.sizePct = ClockDisplayLogic.SIZE_MIN_PCT;
        int[] smallerSize =
                ClockDisplayLogic.desiredSizeDp(ClockDisplayLogic.STYLE_RING, square, 1f);
        check(smallerSize[0] < squareSize[0], "حجم أصغر يعني مرغوباً أصغر");

        // ---------- أرقام أحادية العرض ----------
        float digitAdvance = 30f;
        float colonAdvance = 12f;
        checkClose(
                ClockDisplayLogic.tabularTextWidth(
                        "11:11", digitAdvance, colonAdvance, digitAdvance),
                ClockDisplayLogic.tabularTextWidth(
                        "88:88", digitAdvance, colonAdvance, digitAdvance),
                "عرض 11:11 يساوي 88:88 أحادياً");
        checkClose(
                ClockDisplayLogic.tabularTextWidth(
                        "25:00", digitAdvance, colonAdvance, digitAdvance),
                4 * digitAdvance + colonAdvance,
                "عرض أحادي محسوب");
        for (int i = 0; i < 5; i++) {
            checkClose(
                    ClockDisplayLogic.tabularCharCenterOffset(
                            "11:11", i, digitAdvance, colonAdvance, digitAdvance),
                    ClockDisplayLogic.tabularCharCenterOffset(
                            "88:88", i, digitAdvance, colonAdvance, digitAdvance),
                    "مركز خانة " + i + " ثابت مهما تغير الرقم");
        }
        checkClose(
                ClockDisplayLogic.tabularCharCenterOffset(
                        "25:00", 0, digitAdvance, colonAdvance, digitAdvance),
                digitAdvance / 2f,
                "مركز أول خانة");
        check(ClockDisplayLogic.tabularTextWidth(null, 30, 12, 30) == 0, "عرض نص فارغ صفر");
        check(
                ClockDisplayLogic.tabularCellWidth(':', 30, 12, 30) == 12
                        && ClockDisplayLogic.tabularCellWidth('7', 30, 12, 9) == 30,
                "خانة نقطتين وخانة رقم");

        // ---------- أوضاع الثواني ----------
        long remaining = 18L * 60 * 1000 + 24L * 1000; // 18:24
        long total = 25L * 60 * 1000;
        ClockDisplayLogic.TimeParts integrated =
                ClockDisplayLogic.formatParts(
                        ClockDisplayLogic.COUNT_DOWN,
                        remaining,
                        total,
                        0,
                        ClockDisplayLogic.SECONDS_INTEGRATED);
        check("18:24".equals(integrated.main) && !integrated.hasSideSeconds(), "ثوانٍ مدمجة 18:24");
        ClockDisplayLogic.TimeParts side =
                ClockDisplayLogic.formatParts(
                        ClockDisplayLogic.COUNT_DOWN,
                        remaining,
                        total,
                        0,
                        ClockDisplayLogic.SECONDS_SIDE);
        check(
                "18".equals(side.main) && "24".equals(side.seconds) && side.hasSideSeconds(),
                "ثوانٍ جانبية 18 + 24");
        ClockDisplayLogic.TimeParts hidden =
                ClockDisplayLogic.formatParts(
                        ClockDisplayLogic.COUNT_DOWN,
                        remaining,
                        total,
                        0,
                        ClockDisplayLogic.SECONDS_HIDDEN);
        check("18".equals(hidden.main) && !hidden.hasSideSeconds(), "ثوانٍ مخفية دقائق فقط");
        ClockDisplayLogic.TimeParts hourSide =
                ClockDisplayLogic.formatParts(
                        ClockDisplayLogic.COUNT_DOWN,
                        3723000L,
                        7200000L,
                        0,
                        ClockDisplayLogic.SECONDS_SIDE);
        check(
                "1:02".equals(hourSide.main) && "03".equals(hourSide.seconds),
                "جانبية مع ساعة 1:02 + 03");
        ClockDisplayLogic.TimeParts upSide =
                ClockDisplayLogic.formatParts(
                        ClockDisplayLogic.COUNT_UP,
                        1104000L,
                        total,
                        396000L,
                        ClockDisplayLogic.SECONDS_SIDE);
        check("06".equals(upSide.main) && "36".equals(upSide.seconds), "جانبية تصاعدياً 06 + 36");
        check(
                "18:24"
                        .equals(
                                ClockDisplayLogic.formatDisplay(
                                        ClockDisplayLogic.COUNT_DOWN, remaining, total, 0)),
                "نص كامل لإمكانية الوصول دائماً");

        // كسر ثواني الدقيقة ونسبة الإنجاز
        checkClose(
                ClockDisplayLogic.minuteSecondsFraction(
                        ClockDisplayLogic.COUNT_DOWN, 30000, total, 0),
                0.5f,
                "نصف دقيقة متبقية تنازلياً");
        checkClose(
                ClockDisplayLogic.minuteSecondsFraction(
                        ClockDisplayLogic.COUNT_UP, 0, total, 15000),
                0.25f,
                "ربع دقيقة منقضية تصاعدياً");
        check(
                "42%".equals(ClockDisplayLogic.percentText(0.42f))
                        && "0%".equals(ClockDisplayLogic.percentText(-1f))
                        && "100%".equals(ClockDisplayLogic.percentText(2f)),
                "نسبة إنجاز مقيّدة");

        // ---------- هندسة أشكال خاصة ----------
        checkClose(ClockDisplayLogic.arcStartDeg(360), -90f, "مسح كامل يبدأ من الأعلى");
        checkClose(ClockDisplayLogic.arcStartDeg(240), 150f, "مسح 240 يبدأ 150 كقوس 6.8");
        checkClose(ClockDisplayLogic.sweepAngleDeg(0.5f, 240), 120f, "زاوية نصف مسح");
        checkClose(ClockDisplayLogic.linearFillPx(200f, 0.25f), 50f, "امتلاء خطي ربع");
        checkClose(ClockDisplayLogic.linearFillPx(200f, 5f), 200f, "امتلاء خطي لا يتجاوز الطول");
        checkClose(ClockDisplayLogic.hourglassTopFraction(0f), 1f, "رمل علوي كامل عند البدء");
        checkClose(ClockDisplayLogic.hourglassTopFraction(1f), 0f, "رمل علوي فارغ عند الانتهاء");
        check(
                ClockDisplayLogic.hourglassStreaming(0.5f, true)
                        && !ClockDisplayLogic.hourglassStreaming(0.5f, false)
                        && !ClockDisplayLogic.hourglassStreaming(0f, true)
                        && !ClockDisplayLogic.hourglassStreaming(1f, true),
                "سيلان الرمل أثناء الجريان فقط");
        for (float x = 0f; x <= 1f; x += 0.05f) {
            float y = ClockDisplayLogic.waveOffsetY(x, 0.3f, 20f);
            check(y >= -20.01f && y <= 20.01f, "موجة داخل سعتها عند " + x);
        }
        check(ClockDisplayLogic.wavePhase(1000, false, 100) == 0f, "طور موجة متوقفة ثابت");
        float phase = ClockDisplayLogic.wavePhase(600, true, 100);
        check(phase > 0.2f && phase < 0.3f, "طور موجة ربع دورة");

        // ---------- سرعة الحركة والإطارات ----------
        check(
                ClockDisplayLogic.frameDelayMs(
                                ClockDisplayLogic.MOTION_SMOOTH, true, 60000, 100, false)
                        == ClockDisplayLogic.FRAME_DELAY_MS,
                "إطار سرعة 100% كما في 6.8");
        check(
                ClockDisplayLogic.frameDelayMs(
                                ClockDisplayLogic.MOTION_PULSE, true, 60000, 200, false)
                        == 20,
                "سرعة مضاعفة إطار أقصر");
        check(
                ClockDisplayLogic.frameDelayMs(
                                ClockDisplayLogic.MOTION_SMOOTH, true, 60000, 50, true)
                        == 80,
                "سرعة نصف إطار أطول لموجة");
        check(
                ClockDisplayLogic.frameDelayMs(
                                ClockDisplayLogic.MOTION_SECOND_STEP, true, 59200, 200, true)
                        == 200,
                "خطوة ثانية تنام لحدّها مهما كانت السرعة والشكل");
        check(
                ClockDisplayLogic.frameDelayMs(
                                ClockDisplayLogic.MOTION_SMOOTH, false, 60000, 200, true)
                        == 0,
                "متوقف بلا إطارات مهما كان الشكل");
        ClockDisplayLogic.Settings waveSettings = new ClockDisplayLogic.Settings();
        waveSettings.style = ClockDisplayLogic.STYLE_PULSE_WAVE;
        waveSettings.profile = ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_PULSE_WAVE);
        check(
                ClockDisplayLogic.frameDelayMs(waveSettings, true, 60000)
                        == ClockDisplayLogic.FRAME_DELAY_MS,
                "إطار من لقطة موجة كاملة");
        check(ClockDisplayLogic.pulseScale(600, true, 100) > 1.01f, "نبض عند ربع الدورة");
        checkClose(
                ClockDisplayLogic.pulseScale(300, true, 200),
                ClockDisplayLogic.pulseScale(600, true, 100),
                "سرعة نبض مضاعفة تصل الطور نفسه بنصف الزمن");
        checkClose(ClockDisplayLogic.pulseScale(600, false, 200), 1f, "نبض متوقف = 1 بأي سرعة");

        // أسماء خيارات الهندسة كلها موجودة
        check(
                ClockDisplayLogic.capStyleNameAr(ClockDisplayLogic.CAP_FLAT).length() > 0
                        && ClockDisplayLogic.markerModeNameAr(ClockDisplayLogic.MARKER_END).length()
                                > 0
                        && ClockDisplayLogic.digitWeightNameAr(ClockDisplayLogic.WEIGHT_EXTRA)
                                        .length()
                                > 0
                        && ClockDisplayLogic.digitStyleNameAr(ClockDisplayLogic.DIGIT_STYLE_MONO)
                                        .length()
                                > 0
                        && ClockDisplayLogic.secondsModeNameAr(ClockDisplayLogic.SECONDS_HIDDEN)
                                        .length()
                                > 0,
                "أسماء عربية لكل خيارات الهندسة");

        System.out.println("V69ClockShapesTest: " + passed + " اختباراً ناجحاً");
    }
}
