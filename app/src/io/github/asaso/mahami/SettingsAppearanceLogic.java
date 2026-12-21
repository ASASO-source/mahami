package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * منطق «تناسق واستعادة» في المظهر والواجهة: لقطة مظهر كاملة، وتناسق تلقائي، وشكل أصلي افتراضي،
 * وتراجع واحد محفوظ. اللقطة تشمل كل ما في صفحات المظهر الداخلية (ثيم وألوان، خط ونص، خلفية وتعتيم،
 * انتقالات، بطاقات وعرض مهام، شريط وتنقل) ولا تشمل أبداً: المهام، مفاتيح المزوّدين، لغة الواجهة أو
 * الكلام، أيقونات التصنيفات المختارة، ملف الصورة المخصصة نفسه (نوع الخلفية فقط، فالاستعادة تخفيها
 * ولا تحذفها والتراجع يعيد عرضها)، ولا تخصيص الساعة (صفحته المستقلة في الوقت والتاريخ). الحساب
 * النقي (original/harmonize/encode/decode) بلا Android فيُختبر على JVM، والالتقاط/التطبيق غلاف رقيق
 * على واجهات AppPrefs/UiPrefs القائمة فقط.
 */
public final class SettingsAppearanceLogic {
    private SettingsAppearanceLogic() {}

    /** مفتاح لقطة التراجع في تفضيلات التطبيق المحلية. */
    static final String UNDO_KEY = "appearance_undo_v1";

    static final String UNDO_ACTION_KEY = "appearance_undo_action";

    /** إجراء التناسق التلقائي (لتمييز رسالة التراجع). */
    public static final String ACTION_HARMONY = "harmony";

    /** إجراء إعادة الشكل الأصلي. */
    public static final String ACTION_RESTORE = "restore";

    /**
     * لقطة قيم المظهر كاملة كما يراها المستخدم في صفحات المظهر الداخلية وشريط التنقل. القيم الخام
     * قبل أي تحويل dp، وclampSnapshot() يقيّدها كلها لمداها الآمن.
     */
    public static final class Snapshot {
        public boolean dark = true;
        public int themeDark = BackgroundLogic.THEME_DEFAULT;
        public int themeLight = BackgroundLogic.THEME_DEFAULT;
        public int accentDark = 0;
        public int accentLight = 0;
        // عرض الشاشة (DisplayLogic.Settings)
        public float fontScale = 1.0f;
        public int density = DisplayLogic.DENSITY_MEDIUM;
        public int cornerDp = 16;
        public int spacingPct = 100;
        public boolean navLabels = true;
        public int navSize = DisplayLogic.NAV_NORMAL;
        public int extraBottomDp = 0;
        public int extraTopDp = 0;
        public boolean fabVisible = true;
        public int fabSizeDp = 52;
        public int fabSide = DisplayLogic.FAB_END;
        public boolean headerCompact = false;
        public boolean statusLine = true;
        public int direction = DisplayLogic.DIR_AUTO;
        public int kanbanMode = DisplayLogic.KANBAN_HORIZONTAL;
        // انتقالات
        public int transitionStyle = TransitionLogic.STYLE_DEFAULT;
        public int transitionSpeed = TransitionLogic.SPEED_DEFAULT;
        // خلفية وتعتيم
        public int backgroundKind = BackgroundLogic.BG_NONE;
        public int scrimPct = BackgroundLogic.SCRIM_DEFAULT_PCT;
        public int softDimPct = BackgroundLogic.SOFT_DIM_DEFAULT_PCT;
        public int backgroundScreenMask = BackgroundLogic.defaultScreenMask();
        // بطاقات وطرق عرض
        public int tasksView = BackgroundLogic.TASKS_CARDS;
        public int organizeView = BackgroundLogic.ORG_KANBAN;
        public int organizeDensity = DisplayLogic.DENSITY_MEDIUM;
        public int statsView = BackgroundLogic.STATS_DETAILED;
        public int chatView = BackgroundLogic.CHAT_BUBBLES;
        public int chatFontPct = 100;

        public Snapshot copy() {
            Snapshot s = new Snapshot();
            s.dark = dark;
            s.themeDark = themeDark;
            s.themeLight = themeLight;
            s.accentDark = accentDark;
            s.accentLight = accentLight;
            s.fontScale = fontScale;
            s.density = density;
            s.cornerDp = cornerDp;
            s.spacingPct = spacingPct;
            s.navLabels = navLabels;
            s.navSize = navSize;
            s.extraBottomDp = extraBottomDp;
            s.extraTopDp = extraTopDp;
            s.fabVisible = fabVisible;
            s.fabSizeDp = fabSizeDp;
            s.fabSide = fabSide;
            s.headerCompact = headerCompact;
            s.statusLine = statusLine;
            s.direction = direction;
            s.kanbanMode = kanbanMode;
            s.transitionStyle = transitionStyle;
            s.transitionSpeed = transitionSpeed;
            s.backgroundKind = backgroundKind;
            s.scrimPct = scrimPct;
            s.softDimPct = softDimPct;
            s.backgroundScreenMask = backgroundScreenMask;
            s.tasksView = tasksView;
            s.organizeView = organizeView;
            s.organizeDensity = organizeDensity;
            s.statsView = statsView;
            s.chatView = chatView;
            s.chatFontPct = chatFontPct;
            return s;
        }

        /** مقارنة قيمة بقيمة (الخط بدقة الألف كما يُحفظ). */
        public boolean sameAs(Snapshot other) {
            if (other == null) return false;
            return encode().equals(other.encode());
        }

        /** إعدادات العرض داخل اللقطة بلون تمييز الوضع الحالي. */
        public DisplayLogic.Settings toDisplaySettings() {
            DisplayLogic.Settings d = new DisplayLogic.Settings();
            d.fontScale = fontScale;
            d.density = density;
            d.cornerDp = cornerDp;
            d.spacingPct = spacingPct;
            d.navLabels = navLabels;
            d.navSize = navSize;
            d.extraBottomDp = extraBottomDp;
            d.extraTopDp = extraTopDp;
            d.fabVisible = fabVisible;
            d.fabSizeDp = fabSizeDp;
            d.fabSide = fabSide;
            d.headerCompact = headerCompact;
            d.statusLine = statusLine;
            d.direction = direction;
            d.kanbanMode = kanbanMode;
            d.accent = dark ? accentDark : accentLight;
            return d;
        }

        /** ترميز ثابت الترتيب للتراجع المحفوظ (v1). */
        public String encode() {
            StringBuilder out = new StringBuilder("v1");
            int[] values = {
                dark ? 1 : 0,
                themeDark,
                themeLight,
                accentDark,
                accentLight,
                Math.round(fontScale * 1000f),
                density,
                cornerDp,
                spacingPct,
                navLabels ? 1 : 0,
                navSize,
                extraBottomDp,
                extraTopDp,
                fabVisible ? 1 : 0,
                fabSizeDp,
                fabSide,
                headerCompact ? 1 : 0,
                statusLine ? 1 : 0,
                direction,
                kanbanMode,
                transitionStyle,
                transitionSpeed,
                backgroundKind,
                scrimPct,
                softDimPct,
                backgroundScreenMask,
                tasksView,
                organizeView,
                organizeDensity,
                statsView,
                chatView,
                chatFontPct
            };
            for (int value : values) {
                out.append('|').append(value);
            }
            return out.toString();
        }
    }

    /** عدد قيم الترميز بعد وسم الإصدار. */
    private static final int ENCODED_COUNT = 32;

    /**
     * فك ترميز لقطة تراجع: أي فساد (إصدار/عدد/رقم) يرجع null فيختفي زر التراجع بدل تطبيق قيم
     * مشبوهة، وكل قيمة صالحة الشكل تُقيَّد لمداها الآمن قبل الاستعمال.
     */
    public static Snapshot decode(String raw) {
        if (raw == null) return null;
        String[] parts = raw.trim().split("\\|", -1);
        if (parts.length != ENCODED_COUNT + 1 || !"v1".equals(parts[0])) {
            return null;
        }
        int[] v = new int[ENCODED_COUNT];
        try {
            for (int i = 0; i < ENCODED_COUNT; i++) {
                v[i] = Integer.parseInt(parts[i + 1].trim());
            }
        } catch (NumberFormatException e) {
            return null;
        }
        Snapshot s = new Snapshot();
        s.dark = v[0] != 0;
        s.themeDark = v[1];
        s.themeLight = v[2];
        s.accentDark = v[3];
        s.accentLight = v[4];
        s.fontScale = v[5] / 1000f;
        s.density = v[6];
        s.cornerDp = v[7];
        s.spacingPct = v[8];
        s.navLabels = v[9] != 0;
        s.navSize = v[10];
        s.extraBottomDp = v[11];
        s.extraTopDp = v[12];
        s.fabVisible = v[13] != 0;
        s.fabSizeDp = v[14];
        s.fabSide = v[15];
        s.headerCompact = v[16] != 0;
        s.statusLine = v[17] != 0;
        s.direction = v[18];
        s.kanbanMode = v[19];
        s.transitionStyle = v[20];
        s.transitionSpeed = v[21];
        s.backgroundKind = v[22];
        s.scrimPct = v[23];
        s.softDimPct = v[24];
        s.backgroundScreenMask = v[25];
        s.tasksView = v[26];
        s.organizeView = v[27];
        s.organizeDensity = v[28];
        s.statsView = v[29];
        s.chatView = v[30];
        s.chatFontPct = v[31];
        return clampSnapshot(s);
    }

    /** تقييد كل قيمة في اللقطة لمداها الآمن القائم. */
    public static Snapshot clampSnapshot(Snapshot in) {
        Snapshot s = in == null ? new Snapshot() : in.copy();
        s.themeDark = BackgroundLogic.clampTheme(s.themeDark);
        s.themeLight = BackgroundLogic.clampTheme(s.themeLight);
        s.accentDark = DisplayLogic.clampInt(s.accentDark, 0, 7, 0);
        s.accentLight = DisplayLogic.clampInt(s.accentLight, 0, 7, 0);
        DisplayLogic.Settings d = DisplayLogic.clamp(s.toDisplaySettings());
        s.fontScale = d.fontScale;
        s.density = d.density;
        s.cornerDp = d.cornerDp;
        s.spacingPct = d.spacingPct;
        s.navSize = d.navSize;
        s.extraBottomDp = d.extraBottomDp;
        s.extraTopDp = d.extraTopDp;
        s.fabSizeDp = d.fabSizeDp;
        s.fabSide = d.fabSide;
        s.direction = d.direction;
        s.kanbanMode = d.kanbanMode;
        s.transitionStyle = TransitionLogic.clampStyle(s.transitionStyle);
        s.transitionSpeed = TransitionLogic.clampSpeed(s.transitionSpeed);
        s.backgroundKind = BackgroundLogic.clampBackground(s.backgroundKind);
        s.scrimPct = BackgroundLogic.clampScrimPct(s.scrimPct);
        s.softDimPct = BackgroundLogic.clampSoftDimPct(s.softDimPct);
        // بتّات الشاشات الخمس فقط (تركيز..مساعد)
        s.backgroundScreenMask &= 0x1F;
        s.tasksView = BackgroundLogic.clampTasksView(s.tasksView);
        s.organizeView = BackgroundLogic.clampOrgView(s.organizeView);
        s.organizeDensity = BackgroundLogic.clampOrgDensity(s.organizeDensity);
        s.statsView = BackgroundLogic.clampStatsView(s.statsView);
        s.chatView = BackgroundLogic.clampChatView(s.chatView);
        s.chatFontPct = BackgroundLogic.clampChatFontPct(s.chatFontPct);
        return s;
    }

    /**
     * الشكل الأصلي الافتراضي كاملاً: قيم أول تشغيل نفسها (ليلي، ثيم افتراضي للوضعين، تمييز فيروزي،
     * عرض DisplayLogic.defaults، انتقال انزلاق مع تلاشٍ متوسط، بلا خلفية وتعتيم افتراضي وشاشات
     * افتراضية، وبطاقات مهام وكانبان تنظيم وإحصائيات تفصيلية وفقاعات محادثة بخط افتراضي). لا لغة
     * ولا بيانات هنا أصلاً.
     */
    public static Snapshot original() {
        return clampSnapshot(new Snapshot());
    }

    /**
     * تناسق تلقائي: يضبط الخط والكثافة والزوايا والتباعد والهوامش فقط لقيم متناسقة آمنة، ويترك كل
     * ما عداها (ثيم/ألوان/خلفية/انتقالات/طرق عرض/زر عائم/اتجاه) كما اختاره المستخدم حرفياً. الخط
     * يُقرَّب لدرجات 5٪ داخل نطاق مريح 95–110٪ بدل فرض 100٪ على من يحتاج خطاً أكبر، والتباعد يعوّض
     * الخط الكبير/الصغير قليلاً، والكثافة متوسطة (وتنظيم مثلها)، والزوايا 16dp التصميمية، والهوامش
     * الإضافية تُخفَّض لسقف صغير يحفظ إصلاح جهاز بعينه ولا يبتلع الشاشة (حواف النظام نفسها محفوظة
     * دائماً بطبقة الحواف الموحدة).
     */
    public static Snapshot harmonize(Snapshot in) {
        Snapshot s = clampSnapshot(in);
        float font = DisplayLogic.clampFloat(s.fontScale, 0.95f, 1.10f, 1.0f);
        s.fontScale = Math.round(font * 20f) / 20f;
        s.density = DisplayLogic.DENSITY_MEDIUM;
        s.organizeDensity = DisplayLogic.DENSITY_MEDIUM;
        s.cornerDp = 16;
        s.spacingPct = s.fontScale > 1.05f ? 95 : s.fontScale < 0.97f ? 105 : 100;
        s.extraTopDp = Math.min(s.extraTopDp, 8);
        s.extraBottomDp = Math.min(s.extraBottomDp, 12);
        return clampSnapshot(s);
    }

    /** هل اللقطة متناسقة أصلاً (التناسق لا يغيّرها)؟ */
    public static boolean isHarmonious(Snapshot in) {
        return clampSnapshot(in).sameAs(harmonize(in));
    }

    // ---------- التقاط/تطبيق على الجهاز ----------

    /** لقطة المظهر الحالي من واجهات التفضيلات القائمة. */
    public static Snapshot capture(Context c) {
        Snapshot s = new Snapshot();
        s.dark = AppPrefs.isDark(c);
        s.themeDark = UiPrefs.theme(c, true);
        s.themeLight = UiPrefs.theme(c, false);
        s.accentDark = UiPrefs.accent(c, true);
        s.accentLight = UiPrefs.accent(c, false);
        DisplayLogic.Settings d = UiPrefs.display(c);
        s.fontScale = d.fontScale;
        s.density = d.density;
        s.cornerDp = d.cornerDp;
        s.spacingPct = d.spacingPct;
        s.navLabels = d.navLabels;
        s.navSize = d.navSize;
        s.extraBottomDp = d.extraBottomDp;
        s.extraTopDp = d.extraTopDp;
        s.fabVisible = d.fabVisible;
        s.fabSizeDp = d.fabSizeDp;
        s.fabSide = d.fabSide;
        s.headerCompact = d.headerCompact;
        s.statusLine = d.statusLine;
        s.direction = d.direction;
        s.kanbanMode = d.kanbanMode;
        s.transitionStyle = UiPrefs.transitionStyle(c);
        s.transitionSpeed = UiPrefs.transitionSpeed(c);
        // النوع الخام: صورة مخصصة مختارة تبقى قابلة للتراجع
        // حتى لو حُذف ملفها لاحقاً (العرض الفعلي يرجع لبدون).
        s.backgroundKind = UiPrefs.backgroundKindRaw(c);
        s.scrimPct = UiPrefs.scrimPct(c);
        s.softDimPct = AppPrefs.focusSoftDimPct(c);
        s.backgroundScreenMask = UiPrefs.backgroundScreenMask(c);
        s.tasksView = UiPrefs.tasksView(c);
        s.organizeView = UiPrefs.organizeView(c);
        s.organizeDensity = UiPrefs.organizeDensity(c);
        s.statsView = UiPrefs.statsView(c);
        s.chatView = UiPrefs.chatView(c);
        s.chatFontPct = UiPrefs.chatFontPct(c);
        return clampSnapshot(s);
    }

    /**
     * تطبيق لقطة كاملة عبر الواجهات القائمة فقط. ترتيب مقصود: الوضع الليلي أولاً ثم العرض (يكتب
     * تمييز الوضع الحالي) ثم تمييزا الوضعين بحيث يبقى مرآة المفتاح القديم لقيمة الوضع الحالي. لا
     * يمسّ لغة ولا مهام ولا مفاتيح ولا أيقونات ولا ملف صورة.
     */
    public static void apply(Context c, Snapshot raw) {
        Snapshot s = clampSnapshot(raw);
        AppPrefs.setDark(c, s.dark);
        UiPrefs.saveDisplay(c, s.toDisplaySettings());
        UiPrefs.setAccent(c, !s.dark, s.dark ? s.accentLight : s.accentDark);
        UiPrefs.setAccent(c, s.dark, s.dark ? s.accentDark : s.accentLight);
        UiPrefs.setTheme(c, true, s.themeDark);
        UiPrefs.setTheme(c, false, s.themeLight);
        UiPrefs.setTransitionStyle(c, s.transitionStyle);
        UiPrefs.setTransitionSpeed(c, s.transitionSpeed);
        UiPrefs.setBackgroundKind(c, s.backgroundKind);
        UiPrefs.setScrimPct(c, s.scrimPct);
        AppPrefs.setFocusSoftDimPct(c, s.softDimPct);
        for (int screen = BackgroundLogic.SCREEN_FOCUS;
                screen <= BackgroundLogic.SCREEN_ASSISTANT;
                screen++) {
            UiPrefs.setBackgroundOnScreen(
                    c, screen, BackgroundLogic.screenEnabled(s.backgroundScreenMask, screen));
        }
        UiPrefs.setTasksView(c, s.tasksView);
        UiPrefs.setOrganizeView(c, s.organizeView);
        UiPrefs.setOrganizeDensity(c, s.organizeDensity);
        UiPrefs.setStatsView(c, s.statsView);
        UiPrefs.setChatView(c, s.chatView);
        UiPrefs.setChatFontPct(c, s.chatFontPct);
    }

    /**
     * تناسق تلقائي بضغطة: يحفظ لقطة تراجع أولاً ثم يكتب قيم التناسق وحدها (عرض + كثافة تنظيم) فلا
     * يُعاد كتابة ثيم/خلفية/انتقالات المستخدم أصلاً.
     */
    public static Snapshot applyHarmony(Context c) {
        Snapshot before = capture(c);
        saveUndo(c, before, ACTION_HARMONY);
        Snapshot after = harmonize(before);
        UiPrefs.saveDisplay(c, after.toDisplaySettings());
        UiPrefs.setOrganizeDensity(c, after.organizeDensity);
        return after;
    }

    /** إعادة الشكل الأصلي مع لقطة تراجع محفوظة قبلها. */
    public static Snapshot applyOriginal(Context c) {
        saveUndo(c, capture(c), ACTION_RESTORE);
        Snapshot original = original();
        apply(c, original);
        return original;
    }

    /** حفظ لقطة التراجع الواحدة (تستبدل أي لقطة أقدم). */
    public static void saveUndo(Context c, Snapshot snapshot, String action) {
        SharedPreferences.Editor editor =
                AppPrefs.get(c).edit().putString(UNDO_KEY, clampSnapshot(snapshot).encode());
        if (ACTION_HARMONY.equals(action) || ACTION_RESTORE.equals(action)) {
            editor.putString(UNDO_ACTION_KEY, action);
        } else {
            editor.remove(UNDO_ACTION_KEY);
        }
        editor.apply();
    }

    /** لقطة التراجع المحفوظة أو null إن غابت/فسدت. */
    public static Snapshot undoSnapshot(Context c) {
        return decode(AppPrefs.get(c).getString(UNDO_KEY, null));
    }

    /** إجراء لقطة التراجع (harmony/restore) أو null. */
    public static String undoAction(Context c) {
        if (undoSnapshot(c) == null) return null;
        String action = AppPrefs.get(c).getString(UNDO_ACTION_KEY, null);
        return ACTION_HARMONY.equals(action) || ACTION_RESTORE.equals(action) ? action : null;
    }

    public static boolean hasUndo(Context c) {
        return undoSnapshot(c) != null;
    }

    /**
     * تراجع واحد: يعيد لقطة ما قبل التناسق/الاستعادة كاملة ويمسحها، فلا تراجع ثانٍ صامت لقيم أقدم.
     * يرجع false إن لم توجد لقطة صالحة (لا تغيير).
     */
    public static boolean undo(Context c) {
        Snapshot snapshot = undoSnapshot(c);
        if (snapshot == null) return false;
        apply(c, snapshot);
        clearUndo(c);
        return true;
    }

    public static void clearUndo(Context c) {
        AppPrefs.get(c).edit().remove(UNDO_KEY).remove(UNDO_ACTION_KEY).apply();
    }
}
