import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.DisplayLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SettingsAppearanceLogic;
import io.github.asaso.mahami.SettingsInventoryLogic;
import io.github.asaso.mahami.TransitionLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * اختبارات JVM لمسار B في 0.6.32: تقسيم «المظهر والواجهة» لسبع صفحات داخلية بحسب النوع بلا حذف أي
 * عنصر (جرد آلي بمكان كل عنصر الجديد)، وزرّا «تناسق تلقائي» و«إعادة الشكل الأصلي» وتراجعهما على
 * منطق لقطة نقي، وترجمة النصوص الجديدة بست لغات، وربط المصدر فعلياً. الشكل واللمس على الجهاز فقط.
 */
public class V0632AppearanceGroupsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ").replace("\" + \" ", " ").replace("\" + \"", "").replace("( ", "(").replace(" )", ")");
    }

    public static void main(String[] args) throws Exception {
        testGroupsInventory();
        testOriginalDefaults();
        testHarmony();
        testSnapshotCodecAndUndo();
        testI18nComplete();
        testSourceWiring();
        System.out.println("V0632AppearanceGroupsTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * المكان الجديد المتوقع لكل عنصر مظهر مستقلاً عن الجرد نفسه: نقل عنصر لمجموعة أخرى أو حذفه
     * يُفشل هنا.
     */
    private static Map<String, String> expectedGroups() {
        Map<String, String> m = new LinkedHashMap<>();
        String theme = SettingsInventoryLogic.GROUP_THEME;
        String font = SettingsInventoryLogic.GROUP_FONT;
        String bg = SettingsInventoryLogic.GROUP_BACKGROUND;
        String trans = SettingsInventoryLogic.GROUP_TRANSITIONS;
        String cards = SettingsInventoryLogic.GROUP_CARDS;
        String bar = SettingsInventoryLogic.GROUP_BAR;
        String harmony = SettingsInventoryLogic.GROUP_CARDS;
        String fonts = SettingsInventoryLogic.GROUP_FONTS;
        m.put("appearance.dark_light", theme);
        m.put("appearance.theme", theme);
        m.put("appearance.accent_color", theme);
        m.put("appearance.language", font);
        m.put("appearance.speech_language", font);
        m.put("appearance.language_packs_link", font);
        m.put("appearance.font_scale", fonts);
        m.put("appearance.font_colors", fonts);
        m.put("appearance.font_families", fonts);
        m.put("appearance.font_external", fonts);
        m.put("appearance.direction", font);
        m.put("appearance.chat_font_size", font);
        m.put("appearance.background_kind", bg);
        m.put("appearance.background_scrim", bg);
        m.put("appearance.background_soft_dim", bg);
        m.put("appearance.background_screens", bg);
        m.put("appearance.custom_background", bg);
        m.put("appearance.transition_style", trans);
        m.put("appearance.transition_speed", trans);
        m.put("appearance.density", cards);
        m.put("appearance.corner_radius", cards);
        m.put("appearance.spacing", cards);
        m.put("appearance.kanban_mode", cards);
        m.put("appearance.tasks_view", cards);
        m.put("appearance.organize_view", cards);
        m.put("appearance.organize_density", cards);
        m.put("appearance.stats_view", cards);
        m.put("appearance.chat_view", cards);
        m.put("appearance.fab_visible", bar);
        m.put("appearance.fab_size", bar);
        m.put("appearance.fab_side", bar);
        m.put("appearance.header_compact", bar);
        m.put("appearance.status_line", bar);
        m.put("appearance.auto_harmony", harmony);
        m.put("appearance.restore_original", harmony);
        m.put("appearance.undo_appearance", harmony);
        return m;
    }

    private static void testGroupsInventory() {
        check(
                SettingsInventoryLogic.validate().isEmpty(),
                "جرد سليم بلا مشاكل: " + SettingsInventoryLogic.validate());
        SettingsInventoryLogic.AppearanceGroup[] groups = SettingsInventoryLogic.appearanceGroups();
        check(groups.length == 7, "سبع صفحات مظهر مع الخطوط");
        String[] order = {
            SettingsInventoryLogic.GROUP_THEME,
            SettingsInventoryLogic.GROUP_FONT,
            SettingsInventoryLogic.GROUP_FONTS,
            SettingsInventoryLogic.GROUP_BACKGROUND,
            SettingsInventoryLogic.GROUP_TRANSITIONS,
            SettingsInventoryLogic.GROUP_CARDS,
            SettingsInventoryLogic.GROUP_BAR
        };
        String[] titles = {
            "ثيم وألوان",
            "اللغة",
            "الخطوط",
            "خلفية وتعتيم",
            "انتقالات الشاشات",
            "بطاقات وعرض المهام",
            "الشريط والتنقل"
        };
        for (int i = 0; i < order.length; i++) {
            check(order[i].equals(groups[i].id), "ترتيب مجموعة " + i);
            check(titles[i].equals(groups[i].titleKeyAr), "عنوان مجموعة " + i);
            check(groups[i].icon != null && !groups[i].icon.isEmpty(), "أيقونة مجموعة " + i);
            check(SettingsInventoryLogic.isAppearanceGroup(order[i]), "مجموعة صالحة " + order[i]);
        }
        check(!SettingsInventoryLogic.isAppearanceGroup("nope"), "مجموعة مجهولة مرفوضة");
        check(!SettingsInventoryLogic.isAppearanceGroup(null), "مجموعة فارغة مرفوضة");
        // معاينة مثبتة حيث تحتاج: الكل عدا الانتقالات
        // بمعاينتها المتحركة داخل بطاقتها، والقائمة نفسها.
        check(SettingsInventoryLogic.appearanceGroupHasPinnedPreview(null), "معاينة قائمة المظهر");
        for (String id : order) {
            boolean expected =
                    !SettingsInventoryLogic.GROUP_TRANSITIONS.equals(id)
                            && !SettingsInventoryLogic.GROUP_FONT.equals(id)
                            && !SettingsInventoryLogic.GROUP_BACKGROUND.equals(id)
;
            check(
                    SettingsInventoryLogic.appearanceGroupHasPinnedPreview(id) == expected,
                    "معاينة مثبتة " + id);
        }
        // كل عنصر مظهر في مكانه الجديد، ولا عنصر خارج
        // المظهر يحمل مجموعة
        Map<String, String> expected = expectedGroups();
        check(expected.size() == 36, "36 عنصر مظهر متوقعاً");
        int appearanceCount = 0;
        for (SettingsInventoryLogic.Entry e : SettingsInventoryLogic.entries()) {
            if (SettingsInventoryLogic.APPEARANCE.equals(e.sectionId)) {
                appearanceCount++;
                check(expected.containsKey(e.id), "عنصر مظهر متوقع: " + e.id);
                check(
                        expected.get(e.id).equals(e.groupId),
                        "مكان جديد صحيح: " + e.id + " -> " + e.groupId);
                check(
                        expected.get(e.id).equals(SettingsInventoryLogic.appearanceGroupOf(e.id)),
                        "appearanceGroupOf: " + e.id);
            } else {
                check(e.groupId == null, "بلا مجموعة خارج المظهر: " + e.id);
            }
        }
        check(appearanceCount == 36, "عناصر المظهر 36");
        Map<String, Integer> counts = SettingsInventoryLogic.countsByAppearanceGroup();
        check(counts.get(SettingsInventoryLogic.GROUP_THEME) == 3, "ثيم وألوان 3");
        check(counts.get(SettingsInventoryLogic.GROUP_FONT) == 5, "خط ونص ولغة 5");
        check(counts.get(SettingsInventoryLogic.GROUP_BACKGROUND) == 5, "خلفية وتعتيم 5");
        check(counts.get(SettingsInventoryLogic.GROUP_TRANSITIONS) == 2, "انتقالات 2");
        check(counts.get(SettingsInventoryLogic.GROUP_CARDS) == 12, "بطاقات وتناسق 12");
        check(counts.get(SettingsInventoryLogic.GROUP_BAR) == 5, "شريط وتنقل 5");
        // شريط التنقل القائم لم يُبتلع: عناصره في قسمه
        check(
                SettingsInventoryLogic.entriesIn(SettingsInventoryLogic.NAV).size() == 5,
                "قسم شريط التنقل باقٍ بخمسة عناصره");
        // سهم الصفوف ينعكس RTL/LTR كما في الرئيسية
        check("‹".equals(SettingsInventoryLogic.chevron(true)), "سهم مجموعة RTL");
        check("›".equals(SettingsInventoryLogic.chevron(false)), "سهم مجموعة LTR");
    }

    private static void testOriginalDefaults() {
        SettingsAppearanceLogic.Snapshot o = SettingsAppearanceLogic.original();
        check(o.dark, "أصلي: ليلي افتراضياً");
        check(
                o.themeDark == BackgroundLogic.THEME_DEFAULT
                        && o.themeLight == BackgroundLogic.THEME_DEFAULT,
                "أصلي: ثيم افتراضي للوضعين");
        check(o.accentDark == 0 && o.accentLight == 0, "أصلي: تمييز فيروزي للوضعين");
        check(
                o.fontScale == 1.0f
                        && o.density == DisplayLogic.DENSITY_MEDIUM
                        && o.cornerDp == 16
                        && o.spacingPct == 100,
                "أصلي: خط وكثافة وزوايا وتباعد افتراضية");
        check(
                o.navLabels
                        && o.navSize == DisplayLogic.NAV_NORMAL
                        && o.extraBottomDp == 0
                        && o.extraTopDp == 0,
                "أصلي: تنقل وهوامش افتراضية");
        check(
                o.fabVisible
                        && o.fabSizeDp == 52
                        && o.fabSide == DisplayLogic.FAB_END
                        && !o.headerCompact
                        && o.statusLine
                        && o.direction == DisplayLogic.DIR_AUTO
                        && o.kanbanMode == DisplayLogic.KANBAN_HORIZONTAL,
                "أصلي: شريط واتجاه وكانبان افتراضية");
        check(
                o.transitionStyle == TransitionLogic.STYLE_DEFAULT
                        && o.transitionSpeed == TransitionLogic.SPEED_DEFAULT,
                "أصلي: انتقالات افتراضية");
        check(
                o.backgroundKind == BackgroundLogic.BG_NONE
                        && o.scrimPct == BackgroundLogic.SCRIM_DEFAULT_PCT
                        && o.softDimPct == BackgroundLogic.SOFT_DIM_DEFAULT_PCT
                        && o.backgroundScreenMask == BackgroundLogic.defaultScreenMask(),
                "أصلي: بلا خلفية وتعتيم وشاشات افتراضية");
        check(
                o.tasksView == BackgroundLogic.TASKS_CARDS
                        && o.organizeView == BackgroundLogic.ORG_KANBAN
                        && o.organizeDensity == DisplayLogic.DENSITY_MEDIUM
                        && o.statsView == BackgroundLogic.STATS_DETAILED
                        && o.chatView == BackgroundLogic.CHAT_BUBBLES
                        && o.chatFontPct == 100,
                "أصلي: طرق عرض وخط محادثة افتراضية");
        check(SettingsAppearanceLogic.isHarmonious(o), "الأصلي متناسق أصلاً");
    }

    /** لقطة فوضوية مخصصة بالكامل لاختبار الزرّين. */
    private static SettingsAppearanceLogic.Snapshot messy() {
        SettingsAppearanceLogic.Snapshot s = new SettingsAppearanceLogic.Snapshot();
        s.dark = false;
        s.themeDark = BackgroundLogic.THEME_OLED;
        s.themeLight = BackgroundLogic.THEME_DESERT;
        s.accentDark = 6;
        s.accentLight = 3;
        s.fontScale = 1.27f;
        s.density = DisplayLogic.DENSITY_COMFY;
        s.cornerDp = 28;
        s.spacingPct = 140;
        s.navLabels = false;
        s.navSize = DisplayLogic.NAV_LARGE;
        s.extraBottomDp = 64;
        s.extraTopDp = 48;
        s.fabVisible = false;
        s.fabSizeDp = 72;
        s.fabSide = DisplayLogic.FAB_START;
        s.headerCompact = true;
        s.statusLine = false;
        s.direction = DisplayLogic.DIR_RTL;
        s.kanbanMode = DisplayLogic.KANBAN_VERTICAL;
        s.transitionStyle = 0;
        s.transitionSpeed = 2;
        s.backgroundKind = BackgroundLogic.BG_CUSTOM;
        s.scrimPct = 80;
        s.softDimPct = 45;
        s.backgroundScreenMask = 0x1F;
        s.tasksView = BackgroundLogic.TASKS_GRID;
        s.organizeView = BackgroundLogic.ORG_TIMELINE;
        s.organizeDensity = DisplayLogic.DENSITY_COMPACT;
        s.statsView = BackgroundLogic.STATS_SUMMARY;
        s.chatView = BackgroundLogic.CHAT_COMPACT;
        s.chatFontPct = 130;
        return SettingsAppearanceLogic.clampSnapshot(s);
    }

    private static void testHarmony() {
        SettingsAppearanceLogic.Snapshot before = messy();
        SettingsAppearanceLogic.Snapshot h = SettingsAppearanceLogic.harmonize(before);
        // المضبوط: خط وكثافة وزوايا وتباعد وهوامش فقط
        check(h.fontScale == 1.10f, "تناسق: خط كبير يُخفَّض لسقف مريح لا يُفرض 100");
        check(
                h.density == DisplayLogic.DENSITY_MEDIUM
                        && h.organizeDensity == DisplayLogic.DENSITY_MEDIUM,
                "تناسق: كثافة متوسطة");
        check(h.cornerDp == 16, "تناسق: زوايا تصميمية");
        check(h.spacingPct == 95, "تناسق: تباعد يعوّض الخط الكبير");
        check(h.extraTopDp == 8 && h.extraBottomDp == 12, "تناسق: هوامش لسقف صغير آمن");
        // غير المضبوط حرفياً كما اختاره المستخدم
        check(
                h.dark == before.dark
                        && h.themeDark == before.themeDark
                        && h.themeLight == before.themeLight
                        && h.accentDark == before.accentDark
                        && h.accentLight == before.accentLight,
                "تناسق: ثيم وألوان بلا مساس");
        check(
                h.backgroundKind == before.backgroundKind
                        && h.scrimPct == before.scrimPct
                        && h.softDimPct == before.softDimPct
                        && h.backgroundScreenMask == before.backgroundScreenMask,
                "تناسق: خلفية وتعتيم بلا مساس");
        check(
                h.transitionStyle == before.transitionStyle
                        && h.transitionSpeed == before.transitionSpeed,
                "تناسق: انتقالات بلا مساس");
        check(
                h.tasksView == before.tasksView
                        && h.organizeView == before.organizeView
                        && h.statsView == before.statsView
                        && h.chatView == before.chatView
                        && h.chatFontPct == before.chatFontPct,
                "تناسق: طرق عرض وخط محادثة بلا مساس");
        check(
                h.fabVisible == before.fabVisible
                        && h.fabSizeDp == before.fabSizeDp
                        && h.fabSide == before.fabSide
                        && h.headerCompact == before.headerCompact
                        && h.statusLine == before.statusLine
                        && h.direction == before.direction
                        && h.kanbanMode == before.kanbanMode
                        && h.navLabels == before.navLabels
                        && h.navSize == before.navSize,
                "تناسق: شريط واتجاه وتنقل بلا مساس");
        // خط صغير: أرضية مريحة وتباعد أوسع، وخط متوسط
        // يُقرَّب لدرجة 5٪
        SettingsAppearanceLogic.Snapshot small = messy();
        small.fontScale = 0.80f;
        SettingsAppearanceLogic.Snapshot hs = SettingsAppearanceLogic.harmonize(small);
        check(
                hs.fontScale == 0.95f && hs.spacingPct == 105,
                "تناسق: خط صغير لأرضية مريحة وتباعد أوسع");
        SettingsAppearanceLogic.Snapshot mid = messy();
        mid.fontScale = 1.03f;
        mid.extraTopDp = 4;
        mid.extraBottomDp = 6;
        SettingsAppearanceLogic.Snapshot hm = SettingsAppearanceLogic.harmonize(mid);
        check(hm.fontScale == 1.05f && hm.spacingPct == 100, "تناسق: تقريب خط لدرجة 5٪");
        check(hm.extraTopDp == 4 && hm.extraBottomDp == 6, "تناسق: هوامش صغيرة مقصودة تبقى");
        // ثبات عند التكرار
        check(SettingsAppearanceLogic.isHarmonious(h), "تناسق: النتيجة متناسقة");
        check(SettingsAppearanceLogic.harmonize(h).sameAs(h), "تناسق: تكراره لا يغيّر شيئاً");
        check(!SettingsAppearanceLogic.isHarmonious(before), "تناسق: الفوضوي ليس متناسقاً");
    }

    private static void testSnapshotCodecAndUndo() {
        SettingsAppearanceLogic.Snapshot before = messy();
        // ترميز/فك بلا فقدان (تراجع محفوظ عبر إعادة إنشاء)
        SettingsAppearanceLogic.Snapshot decoded = SettingsAppearanceLogic.decode(before.encode());
        check(decoded != null && decoded.sameAs(before), "لقطة: ترميز وفك بلا فقدان");
        // محاكاة التراجع بعد الزرّين: لقطة ما قبل محفوظة
        // مرمزة تعيد الحالة كاملة بعد التناسق أو الأصلي
        String undoAfterHarmony = before.encode();
        SettingsAppearanceLogic.Snapshot harmonized = SettingsAppearanceLogic.harmonize(before);
        check(!harmonized.sameAs(before), "تراجع: التناسق غيّر فعلاً");
        check(
                SettingsAppearanceLogic.decode(undoAfterHarmony).sameAs(before),
                "تراجع: ما قبل التناسق يعود كاملاً");
        String undoAfterRestore = before.encode();
        check(!SettingsAppearanceLogic.original().sameAs(before), "تراجع: الأصلي غيّر فعلاً");
        check(
                SettingsAppearanceLogic.decode(undoAfterRestore).sameAs(before),
                "تراجع: ما قبل الاستعادة يعود كاملاً");
        // صورة مخصصة مختارة تبقى في اللقطة (تُخفى لا تُحذف)
        check(
                decoded.backgroundKind == BackgroundLogic.BG_CUSTOM,
                "لقطة: نوع صورة مخصصة محفوظ للتراجع");
        // فساد الترميز: لا لقطة ولا تطبيق مشبوه
        check(SettingsAppearanceLogic.decode(null) == null, "لقطة فاسدة: فارغ");
        check(SettingsAppearanceLogic.decode("") == null, "لقطة فاسدة: نص فارغ");
        check(SettingsAppearanceLogic.decode("garbage") == null, "لقطة فاسدة: قمامة");
        check(
                SettingsAppearanceLogic.decode(before.encode().replaceFirst("v1", "v9")) == null,
                "لقطة فاسدة: إصدار مجهول");
        check(
                SettingsAppearanceLogic.decode(before.encode() + "|7") == null,
                "لقطة فاسدة: عدد زائد");
        check(
                SettingsAppearanceLogic.decode(before.encode().replace("|28|", "|x|")) == null,
                "لقطة فاسدة: غير رقمي");
        // قيم خارج المدى تُقيَّد لمداها الآمن لا تُطبق خاماً
        SettingsAppearanceLogic.Snapshot wild = messy();
        wild.cornerDp = 999;
        wild.spacingPct = 999;
        wild.accentDark = 99;
        wild.backgroundScreenMask = 0xFF;
        SettingsAppearanceLogic.Snapshot clamped = SettingsAppearanceLogic.decode(wild.encode());
        check(
                clamped != null
                        && clamped.cornerDp <= 28
                        && clamped.spacingPct <= 140
                        && clamped.accentDark <= 7
                        && clamped.backgroundScreenMask == 0x1F,
                "لقطة: قيم شاذة مقيدة لمداها الآمن");
    }

    private static void testI18nComplete() {
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        String[] keys = {
            "ثيم وألوان",
            "اللغة",
            "الخطوط",
            "خلفية وتعتيم",
            "بطاقات وعرض المهام",
            "الشريط والتنقل",
            "تناسق تلقائي",
            "إعادة الشكل الأصلي",
            "تراجع عن آخر تغيير مظهر",
            "تراجع متاح",
            "زر الإضافة العائم مخفي",
            "اختر نوع التعديل: كل نوع صفحته المستقلة بملخص قيمته الحالية، والمعاينة الثابتة أعلى"
                + " الصفحة تعكس اختيارك أثناء التمرير.",
            "التناسق التلقائي يضبط الخط والكثافة والزوايا والتباعد والهوامش لقيم متناسقة آمنة بضغطة"
                + " واحدة، دون تغيير الثيم أو الخلفية أو الانتقالات. إعادة الشكل الأصلي تعيد المظهر"
                + " الافتراضي كاملاً دون مساس بمهامك أو مفاتيحك أو لغتك أو أيقوناتك المختارة. بعد"
                + " أيٍّ منهما يمكنك التراجع من هذه الصفحة.",
            "سيعود المظهر كاملاً للافتراضي الأصلي: الوضع الليلي والثيم والألوان والخط والخلفية"
                + " والتعتيم والانتقالات والبطاقات وطرق العرض والشريط والتنقل. لن تتغيّر مهامك ولا"
                + " مفاتيحك ولا لغتك ولا أيقونات تصنيفاتك المختارة، ولن تُحذف صورتك المخصصة بل"
                + " تُخفى فقط. يمكنك التراجع بعدها من هذه الصفحة.",
            "طُبّق التناسق التلقائي — يمكنك التراجع من هذه الصفحة",
            "عاد الشكل الأصلي — يمكنك التراجع من هذه الصفحة",
            "تراجعت عن آخر تغيير مظهر",
            "لا يوجد تغيير مظهر للتراجع عنه بعد.",
            "تسميات القائمة السفلية وحجمها وهوامش حواف النظام في قسم شريط التنقل."
        };
        for (String key : keys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "نص مسار B مترجم " + lang + ": " + key);
            }
        }
        // عناوين المجموعات والعناصر الجديدة من الجرد نفسه
        for (SettingsInventoryLogic.AppearanceGroup g : SettingsInventoryLogic.appearanceGroups()) {
            for (String lang : langs) {
                check(
                        I18n.hasTranslation(lang, g.titleKeyAr),
                        "عنوان مجموعة مترجم " + lang + ": " + g.titleKeyAr);
            }
        }
    }

    private static void testSourceWiring() throws Exception {
        String section = source("app/src/io/github/asaso/mahami/SettingsSectionActivity.java");
        String[] wired = {
            "EXTRA_APPEARANCE_GROUP",
            "appearanceGroupIntent",
            "buildAppearanceHub",
            "appearanceGroupRow",
            "appearanceGroupSummary",
            "buildHarmonyRestore",
            "showRestoreOriginalDialog",
            "buildBarNavLink",
            "SettingsAppearanceLogic.applyHarmony",
            "SettingsAppearanceLogic.applyOriginal",
            "SettingsAppearanceLogic.undo",
            "SettingsAppearanceLogic.hasUndo",
            "inGroup(SettingsInventoryLogic.GROUP_THEME)",
            "inGroup(SettingsInventoryLogic.GROUP_FONT)",
            "inGroup(SettingsInventoryLogic.GROUP_BACKGROUND)",
            "inGroup(SettingsInventoryLogic.GROUP_TRANSITIONS)",
            "inGroup(SettingsInventoryLogic.GROUP_CARDS)",
            "inGroup(SettingsInventoryLogic.GROUP_BAR)",
            "inGroup(SettingsInventoryLogic.GROUP_HARMONY)",
            "appearanceGroupHasPinnedPreview",
            "scrollStateKey"
        };
        for (String w : wired) {
            check(section.contains(w), "ربط صفحة المظهر: " + w);
        }
        // كل تحكم قائم باقٍ في صفحته الداخلية بنفس حفظه
        String[] kept = {
            "AppPrefs.setDark",
            "showLanguagePickerDialog",
            "UiPrefs.setSpeechLanguage",
            "integrationLinkButton(\"حزم اللغات\"",
            "sliderRow(\"حجم خط التطبيق\"",
            "choiceRow(\"كثافة الواجهة\"",
            "sliderRow(\"استدارة الزوايا\"",
            "sliderRow(\"تباعد العناصر\"",
            "displayCheck(\"إظهار زر الإضافة العائم\"",
            "sliderRow(\"حجم الزر العائم\"",
            "choiceRow(\"موضع الزر العائم\"",
            "displayCheck(\"ترويسة مضغوطة\"",
            "إظهار حالة المزامنة في القائمة الجانبية",
            "choiceRow(\"عرض أعمدة الكانبان\"",
            "UiPrefs.setAccent",
            "choiceRow(\"اتجاه الواجهة\"",
            "UiPrefs.setTransitionStyle",
            "UiPrefs.setTransitionSpeed",
            "UiPrefs.setTheme",
            "UiPrefs.setBackgroundKind",
            "scrimSlider()",
            "softDimSlider()",
            "UiPrefs.setBackgroundOnScreen",
            "REQUEST_CUSTOM_BG",
            "viewModeButton(\"طريقة عرض المهام\"",
            "viewModeButton(\"طريقة عرض تنظيم\"",
            "viewModeButton(\"كثافة بطاقات تنظيم\"",
            "viewModeButton(\"طريقة عرض الإحصائيات\"",
            "viewModeButton(\"طريقة عرض المحادثة\"",
            "viewModeButton(\"حجم خط المحادثة\""
        };
        for (String k : kept) {
            check(section.contains(k), "تحكم مظهر باقٍ: " + k);
        }
        // منطق الزرّين لا يقترب من مهام/مفاتيح/لغة/أيقونات
        String logic = source("app/src/io/github/asaso/mahami/SettingsAppearanceLogic.java");
        String[] forbidden = {
            "setLanguage",
            "languageMode",
            "setSpeechLanguage",
            "SecureKeyStore",
            "CategoryIcon",
            "TaskDb",
            "deleteCustomBackground",
            "aiProvider",
            "hideTitlesWhenLocked"
        };
        for (String f : forbidden) {
            check(!logic.contains(f), "زرّا المظهر بلا مساس: " + f);
        }
        String[] logicWired = {
            "applyHarmony",
            "applyOriginal",
            "saveUndo",
            "undoSnapshot",
            "clearUndo",
            "capture",
            "apply"
        };
        for (String w : logicWired) {
            check(logic.contains(w), "منطق تناسق/استعادة: " + w);
        }
    }
}
