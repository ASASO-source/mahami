package io.github.asaso.mahami;

/**
 * حزمة الثيم البصرية الكاملة: اختيار ثيم يضبط معه الخلفية والخطوط والأشكال والانتقالات ونوع الساعة
 * بما يناسبه، فيتغير الجمال البصري كله لا الألوان وحدها. كل قيمة قابلة للتعديل يدوياً بعدها.
 */
public final class ThemeBundleLogic {
    private ThemeBundleLogic() {}

    public static final class Bundle {
        public final int backgroundKind;
        public final int scrimPct;
        public final String fontTitle;
        public final String fontBody;
        public final String fontMeta;
        public final int cornerDp;
        public final int density;
        public final int transitionStyle;
        public final int clockStyle;
        public final int clockDesign;
        public final int clockAnim;
        public final String[] navIcons;

        Bundle(
                int backgroundKind,
                int scrimPct,
                String fontTitle,
                String fontBody,
                String fontMeta,
                int cornerDp,
                int density,
                int transitionStyle,
                int clockStyle) {
            this(
                    backgroundKind, scrimPct, fontTitle, fontBody, fontMeta, cornerDp, density,
                    transitionStyle, clockStyle, 0, 0, new String[0]);
        }

        Bundle(
                int backgroundKind,
                int scrimPct,
                String fontTitle,
                String fontBody,
                String fontMeta,
                int cornerDp,
                int density,
                int transitionStyle,
                int clockStyle,
                int clockDesign,
                int clockAnim,
                String[] navIcons) {
            this.backgroundKind = backgroundKind;
            this.scrimPct = scrimPct;
            this.fontTitle = fontTitle;
            this.fontBody = fontBody;
            this.fontMeta = fontMeta;
            this.cornerDp = cornerDp;
            this.density = density;
            this.transitionStyle = transitionStyle;
            this.clockStyle = clockStyle;
            this.clockDesign = clockDesign;
            this.clockAnim = clockAnim;
            this.navIcons = navIcons;
        }
    }

    private static final int[] DESIGNS = {7, 3, 14, 9, 2, 7, 8, 14, 1, 18, 3, 10, 9, 14, 21, 4};
    private static final int[] ANIMS = {0, 1, 4, 0, 1, 0, 4, 4, 2, 2, 1, 0, 0, 4, 3, 0};
    private static final String[][] ICONS = {
        {"🏠", "🎯", "🤖", "📊"},
        {"🌑", "🌙", "✨", "⭐"},
        {"🌿", "🍃", "🦉", "🌱"},
        {"🏜️", "☀️", "🐪", "🌵"},
        {"🌌", "🔭", "🛰️", "🌠"},
        {"⬛", "⬜", "◼️", "◻️"},
        {"🌅", "🌇", "🧡", "🌞"},
        {"🌲", "🦌", "🍂", "🌳"},
        {"🌊", "🐚", "🐬", "⚓"},
        {"🌸", "💗", "🦋", "🌷"},
        {"👑", "💜", "🔮", "✨"},
        {"✨", "🏆", "💛", "👑"},
        {"☕", "🫘", "🤎", "📖"},
        {"🪻", "💜", "🦋", "🌙"},
        {"🌿", "💚", "🍃", "🌱"},
        {"🩶", "⚙️", "🔩", "📐"}
    };

    /** حزمة كل ثيم بترتيب BackgroundLogic.THEME_NAMES_AR. */
    public static Bundle bundle(int theme) {
        Bundle base = baseBundle(theme);
        int index = BackgroundLogic.clampTheme(theme);
        return new Bundle(
                base.backgroundKind, base.scrimPct, base.fontTitle, base.fontBody, base.fontMeta,
                base.cornerDp, base.density, base.transitionStyle, base.clockStyle,
                DESIGNS[index], ANIMS[index], ICONS[index]);
    }

    /** كتالوج الثيمات كاملاً للذكاء: الاسم وكل خصائص الحزمة. */
    public static String catalog() {
        StringBuilder out = new StringBuilder("THEMES (use setting theme=<index or Arabic name>):");
        for (int i = 0; i < BackgroundLogic.THEME_COUNT; i++) {
            Bundle b = bundle(i);
            out.append("\n")
                    .append(i)
                    .append("=")
                    .append(BackgroundLogic.THEME_NAMES_AR[i])
                    .append(" [bg=")
                    .append(b.backgroundKind)
                    .append(" scrim=")
                    .append(b.scrimPct)
                    .append(" fonts=")
                    .append(b.fontTitle)
                    .append("/")
                    .append(b.fontBody)
                    .append("/")
                    .append(b.fontMeta)
                    .append(" corner=")
                    .append(b.cornerDp)
                    .append(" density=")
                    .append(b.density)
                    .append(" transition=")
                    .append(b.transitionStyle)
                    .append(" clockStyle=")
                    .append(b.clockStyle)
                    .append(" clockDesign=")
                    .append(b.clockDesign)
                    .append(" clockAnim=")
                    .append(b.clockAnim)
                    .append(" icons=")
                    .append(String.join("", b.navIcons))
                    .append("]");
        }
        return out.toString();
    }

    /** تطبيق الثيم كاملاً: ألوان وخلفية وخطوط وأشكال وانتقال وساعة خاصة وأيقونات. */
    public static void apply(android.content.Context context, int theme, boolean dark) {
        Bundle bundle = bundle(theme);
        UiPrefs.setTheme(context, dark, theme);
        UiPrefs.setBackgroundKind(context, bundle.backgroundKind);
        UiPrefs.setScrimPct(context, bundle.scrimPct);
        UiPrefs.setFontFamily(context, UiPrefs.TEXT_SECTION_TITLE, bundle.fontTitle);
        UiPrefs.setFontFamily(context, UiPrefs.TEXT_SECTION_BODY, bundle.fontBody);
        UiPrefs.setFontFamily(context, UiPrefs.TEXT_SECTION_META, bundle.fontMeta);
        for (int section = 0; section < 3; section++) {
            UiPrefs.setFontFile(context, section, "");
            UiPrefs.setTextSectionColor(context, section, 0);
        }
        // الثيم يضبط حدود النص والأرقام والأشكال والنقاط بما يناسبه
        {
            BackgroundLogic.Palette p0 = BackgroundLogic.palette(theme, dark);
            UiPrefs.setTextSectionColor(context, 3, dark ? 0xFF14100C : 0xFFF5EFE6);
            UiPrefs.setTextSectionColor(context, 4, dark ? 0xFF14100C : 0xFFF5EFE6);
            UiPrefs.setTextSectionColor(context, 5, p0.teal);
            UiPrefs.setTextSectionColor(context, 6, dark ? 0xFF14100C : 0xFFF5EFE6);
            UiPrefs.setTextSectionColor(context, 7, p0.teal);
        }
        DisplayLogic.Settings d = UiPrefs.display(context);
        d.cornerDp = bundle.cornerDp;
        d.density = bundle.density;
        UiPrefs.saveDisplay(context, d);
        UiPrefs.setTransitionStyle(context, bundle.transitionStyle);
        ClockDisplayLogic.selectStyle(context, bundle.clockStyle);
        BackgroundLogic.Palette palette = BackgroundLogic.palette(theme, dark);
        java.util.LinkedHashMap<String, Object> geometry = new java.util.LinkedHashMap<>();
        geometry.put("design_code", (double) bundle.clockDesign);
        geometry.put("anim_code", (double) bundle.clockAnim);
        ClockColorLogic.Profile colors =
                ClockColorLogic.defaultProfile(ClockColorLogic.styleIds()[bundle.clockStyle]);
        colors.focusColor = palette.teal;
        colors.digitsColor = palette.ink;
        colors.textColor = palette.muted;
        colors.gradientStartColor = palette.headerFrom;
        colors.gradientEndColor = palette.headerTo;
        colors.gradientEnabled = true;
        String clockName = "ثيم " + BackgroundLogic.THEME_NAMES_AR[BackgroundLogic.clampTheme(theme)];
        ClockTemplateLogic.Template clock =
                new ClockTemplateLogic.Template(
                        clockName, ClockColorLogic.styleIds()[bundle.clockStyle], geometry, colors);
        ClockStore.saveGeneratedTemplates(
                context,
                ClockTemplateLogic.add(ClockStore.loadGeneratedTemplates(context), clock, true));
        ClockStore.setGeneratedAppliedName(context, clockName);
    }

    private static Bundle baseBundle(int theme) {
        switch (BackgroundLogic.clampTheme(theme)) {
            case BackgroundLogic.THEME_OLED:
                return new Bundle(
                        BackgroundLogic.BG_STARRY_PINES, 70, "sans", "sans", "light",
                        12, 1, TransitionLogic.STYLE_FADE, 1);
            case BackgroundLogic.THEME_EMERALD:
                return new Bundle(
                        BackgroundLogic.BG_BAMBOO, 55, "serif", "kufi", "sans",
                        20, 1, TransitionLogic.STYLE_SLIDE_FADE, 2);
            case BackgroundLogic.THEME_DESERT:
                return new Bundle(
                        BackgroundLogic.BG_CANYON, 50, "serif", "serif", "sans",
                        10, 1, TransitionLogic.STYLE_SLIDE, 3);
            case BackgroundLogic.THEME_NIGHT_BLUE:
                return new Bundle(
                        BackgroundLogic.BG_STARRY_PINES, 60, "sans", "sans", "mono",
                        16, 1, TransitionLogic.STYLE_SCALE, 4);
            case BackgroundLogic.THEME_HIGH_CONTRAST:
                return new Bundle(
                        BackgroundLogic.BG_NONE, 0, "sans", "sans", "sans",
                        6, 0, TransitionLogic.STYLE_NONE, 0);
            case BackgroundLogic.THEME_SUNSET:
                return new Bundle(
                        BackgroundLogic.BG_BEACH_SUNSET, 45, "cursive", "rounded", "sans",
                        24, 2, TransitionLogic.STYLE_SLIDE_FADE, 5);
            case BackgroundLogic.THEME_FOREST:
                return new Bundle(
                        BackgroundLogic.BG_AUTUMN, 55, "serif", "kufi", "sans",
                        18, 1, TransitionLogic.STYLE_FADE, 6);
            case BackgroundLogic.THEME_OCEAN:
                return new Bundle(
                        BackgroundLogic.BG_MOUNTAIN_LAKE, 50, "rounded", "sans", "light",
                        22, 1, TransitionLogic.STYLE_CUBE, 7);
            case BackgroundLogic.THEME_ROSE:
                return new Bundle(
                        BackgroundLogic.BG_MEADOW, 45, "cursive", "rounded", "sans",
                        26, 2, TransitionLogic.STYLE_SCALE, 8);
            case BackgroundLogic.THEME_VIOLET:
                return new Bundle(
                        BackgroundLogic.BG_STARRY_PINES, 60, "serif", "sans", "light",
                        18, 1, TransitionLogic.STYLE_CUBE, 9);
            case BackgroundLogic.THEME_GOLD:
                return new Bundle(
                        BackgroundLogic.BG_CANYON, 55, "serif", "serif", "sans",
                        8, 1, TransitionLogic.STYLE_FADE, 10);
            case BackgroundLogic.THEME_COFFEE:
                return new Bundle(
                        BackgroundLogic.BG_AUTUMN, 55, "serif", "kufi", "sans",
                        14, 2, TransitionLogic.STYLE_SLIDE, 11);
            case BackgroundLogic.THEME_LAVENDER:
                return new Bundle(
                        BackgroundLogic.BG_LAVENDER, 45, "rounded", "sans", "light",
                        24, 2, TransitionLogic.STYLE_SLIDE_FADE, 12);
            case BackgroundLogic.THEME_MINT:
                return new Bundle(
                        BackgroundLogic.BG_WATERFALL, 50, "rounded", "sans", "sans",
                        20, 1, TransitionLogic.STYLE_SCALE, 0);
            case BackgroundLogic.THEME_GRAPHITE:
                return new Bundle(
                        BackgroundLogic.BG_SNOW, 65, "condensed", "sans", "mono",
                        10, 0, TransitionLogic.STYLE_SLIDE, 1);
            default:
                return new Bundle(
                        BackgroundLogic.BG_NONE, 40, "kufi", "kufi", "sans",
                        16, 1, TransitionLogic.STYLE_SLIDE_FADE, 0);
        }
    }
}
