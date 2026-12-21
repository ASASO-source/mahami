package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * منطق اختيار التطبيقات المحظورة الخالص (بلا أندرويد) حتى يُختبر على JVM: تصنيف تقديري
 * (ألعاب/متصفحات/شبكات اجتماعية/الأكثر تشتيتاً)، بحث، تحديد جماعي/عكس، أعمدة الشبكة وهوامشها.
 *
 * <p>حدود التصنيف صادقة ومقصودة: لا إذن إحصاءات استخدام (PACKAGE_USAGE_STATS) ولا
 * QUERY_ALL_PACKAGES في التطبيق، لذا لا نعرف مدة الاستخدام الفعلية إطلاقاً. الإشارات المتاحة فقط:
 * فئة التطبيق التي يعلنها مطوّره للنظام (ApplicationInfo.category، API 26+، وقد تكون غير محددة أو
 * غير دقيقة)، ونية المتصفح (ACTION_MAIN + CATEGORY_APP_BROWSER) ونية اللونشر (ACTION_MAIN +
 * CATEGORY_HOME) كما يراهما مدير الحزم ضمن رؤية الحزم الحالية، وقوائم حزم معروفة صغيرة أدناه.
 * النتيجة تقدير يراجعه المستخدم، لا حقيقة عن استعماله.
 */
public final class AppSelectLogic {

    private AppSelectLogic() {}

    // ---------- فئات النظام (قيم ApplicationInfo.category) ----------

    public static final int CAT_UNDEFINED = -1;
    public static final int CAT_GAME = 0;
    public static final int CAT_AUDIO = 1;
    public static final int CAT_VIDEO = 2;
    public static final int CAT_IMAGE = 3;
    public static final int CAT_SOCIAL = 4;
    public static final int CAT_NEWS = 5;
    public static final int CAT_MAPS = 6;
    public static final int CAT_PRODUCTIVITY = 7;

    // ---------- أنواع التحديد التلقائي السريع ----------

    public static final int KIND_GAMES = 0;
    public static final int KIND_BROWSERS = 1;
    public static final int KIND_SOCIAL = 2;

    /** اتحاد الألعاب والاجتماعية والمتصفحات والفيديو: تقدير تشتيت، لا قياس استخدام. */
    public static final int KIND_DISTRACTING = 3;

    public static final int KIND_COUNT = 4;

    // ---------- عمليات التحديد الجماعي ----------

    public static final int OP_SELECT_ALL = 0;
    public static final int OP_CLEAR = 1;
    public static final int OP_INVERT = 2;

    /** بيانات تطبيق واحدة كما يجمعها النشاط من مدير الحزم. */
    public static final class AppInfo {
        public final String pkg;
        public final String label;

        /** ApplicationInfo.category أو CAT_UNDEFINED. */
        public final int category;

        /** ظهر في استعلام نية المتصفح (CATEGORY_APP_BROWSER). */
        public final boolean browserIntent;

        /** ظهر في استعلام نية اللونشر (CATEGORY_HOME): لا يُحدَّد أبداً. */
        public final boolean homeIntent;

        public AppInfo(
                String pkg, String label, int category, boolean browserIntent, boolean homeIntent) {
            this.pkg = pkg == null ? "" : pkg;
            this.label = label == null ? this.pkg : label;
            this.category = category;
            this.browserIntent = browserIntent;
            this.homeIntent = homeIntent;
        }
    }

    // ---------- قوائم حزم معروفة (احتياط عند غياب الفئة/النية) ----------

    private static final Set<String> BROWSER_PACKAGES =
            setOf(
                    "com.android.chrome",
                    "com.chrome.beta",
                    "com.chrome.dev",
                    "com.google.android.apps.chrome",
                    "org.mozilla.firefox",
                    "org.mozilla.firefox_beta",
                    "org.mozilla.focus",
                    "org.mozilla.fenix",
                    "com.opera.browser",
                    "com.opera.mini.native",
                    "com.opera.touch",
                    "com.opera.gx",
                    "com.brave.browser",
                    "com.microsoft.emmx",
                    "com.sec.android.app.sbrowser",
                    "com.duckduckgo.mobile.android",
                    "com.vivaldi.browser",
                    "com.yandex.browser",
                    "com.UCMobile.intl",
                    "com.uc.browser.en",
                    "org.torproject.torbrowser",
                    "com.kiwibrowser.browser",
                    "com.ecosia.android",
                    "com.qwant.liberty",
                    "mark.via.gp",
                    "com.huawei.browser",
                    "com.mi.globalbrowser",
                    "com.vivo.browser",
                    "com.heytap.browser",
                    "com.coloros.browser",
                    "com.samsung.android.sbrowser");

    /** اجتماعية/مراسلة إضافية فوق BlockLogic.SOCIAL_APPS الأصلية. */
    private static final Set<String> SOCIAL_EXTRA_PACKAGES =
            setOf(
                    "com.facebook.orca",
                    "com.facebook.lite",
                    "com.facebook.mlite",
                    "com.instagram.lite",
                    "com.instagram.barcelona", // Threads
                    "com.whatsapp.w4b",
                    "org.telegram.messenger.web",
                    "org.thunderdog.challegram", // Telegram X
                    "com.linkedin.android",
                    "com.pinterest",
                    "com.tumblr",
                    "com.discord",
                    "com.viber.voip",
                    "com.skype.raider",
                    "com.imo.android.imoim",
                    "org.thoughtcrime.securesms",
                    "com.zhiliaoapp.musically.go",
                    "com.ss.android.ugc.aweme",
                    "xyz.blueskyweb.app",
                    "com.x.android");

    /** ألعاب معروفة لا تعلن فئتها دائماً. */
    private static final Set<String> GAME_PACKAGES =
            setOf(
                    "com.roblox.client",
                    "com.mojang.minecraftpe",
                    "com.tencent.ig",
                    "com.pubg.krmobile",
                    "com.dts.freefireth",
                    "com.dts.freefiremax",
                    "com.activision.callofduty.shooter",
                    "com.activision.callofduty.warzone",
                    "com.epicgames.fortnite",
                    "com.miHoYo.GenshinImpact",
                    "com.HoYoverse.Nap",
                    "com.nianticlabs.pokemongo",
                    "com.ea.gp.fifamobile",
                    "com.ea.gp.fifa",
                    "com.garena.game.codm",
                    "com.mobile.legends",
                    "com.levelinfinite.hotta.gp");

    /** بادئات ناشري ألعاب معروفين (تطابق بداية الحزمة فقط). */
    private static final String[] GAME_PREFIXES = {
        "com.supercell.", "com.king.", "com.zynga.",
        "com.playrix.", "com.miniclip.", "com.rovio.",
        "com.gameloft.", "com.outfit7.", "com.halfbrick.",
        "com.kiloo.", "com.imangi.", "com.voodoo.",
        "com.ketchapp.", "com.amanotes.", "com.yodo1.",
    };

    /** فيديو/بث معروف (يدخل «الأكثر تشتيتاً» فقط، لا الاجتماعية). */
    private static final Set<String> VIDEO_PACKAGES =
            setOf(
                    "com.google.android.youtube",
                    "com.google.android.apps.youtube.kids",
                    "app.rvx.android.youtube",
                    "com.netflix.mediaclient",
                    "tv.twitch.android.app",
                    "com.amazon.avod.thirdpartyclient",
                    "com.disney.disneyplus",
                    "com.hbo.hbonow",
                    "com.hulu.plus",
                    "com.shahid.mbc",
                    "com.osn.go");

    private static Set<String> setOf(String... values) {
        Set<String> set = new HashSet<>();
        for (String value : values) set.add(value);
        return set;
    }

    // ---------- التصنيف ----------

    public static boolean isGame(AppInfo app) {
        if (app == null) return false;
        if (app.category == CAT_GAME) return true;
        if (GAME_PACKAGES.contains(app.pkg)) return true;
        for (String prefix : GAME_PREFIXES) {
            if (app.pkg.startsWith(prefix)) return true;
        }
        return false;
    }

    public static boolean isBrowser(AppInfo app) {
        if (app == null) return false;
        return app.browserIntent || BROWSER_PACKAGES.contains(app.pkg);
    }

    public static boolean isSocial(AppInfo app) {
        if (app == null) return false;
        return app.category == CAT_SOCIAL
                || BlockLogic.isSocialApp(app.pkg)
                || SOCIAL_EXTRA_PACKAGES.contains(app.pkg);
    }

    public static boolean isVideo(AppInfo app) {
        if (app == null) return false;
        return app.category == CAT_VIDEO || VIDEO_PACKAGES.contains(app.pkg);
    }

    /**
     * «الأكثر تشتيتاً» تقديراً: ألعاب أو اجتماعية أو متصفح أو فيديو/بث. لا علاقة له بمدة الاستخدام
     * الفعلية (لا إذن لها).
     */
    public static boolean isDistracting(AppInfo app) {
        return isGame(app) || isSocial(app) || isBrowser(app) || isVideo(app);
    }

    public static boolean matchesKind(AppInfo app, int kind) {
        if (app == null || app.homeIntent || app.pkg.isEmpty()) {
            return false;
        }
        switch (kind) {
            case KIND_GAMES:
                return isGame(app);
            case KIND_BROWSERS:
                return isBrowser(app);
            case KIND_SOCIAL:
                return isSocial(app);
            case KIND_DISTRACTING:
                return isDistracting(app);
            default:
                return false;
        }
    }

    /** حزم النوع من القائمة المعروضة، بترتيب القائمة وبلا تكرار. */
    public static LinkedHashSet<String> selectKind(List<AppInfo> apps, int kind) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (apps == null) return result;
        for (AppInfo app : apps) {
            if (matchesKind(app, kind)) result.add(app.pkg);
        }
        return result;
    }

    public static int countKind(List<AppInfo> apps, int kind) {
        return selectKind(apps, kind).size();
    }

    // ---------- البحث ----------

    /**
     * تطبيع للبحث: حروف صغيرة، إزالة التشكيل والتطويل، وتوحيد صور الألف والياء والتاء المربوطة حتى
     * يجد «انستغرام» «إنستغرام» و«لعبه» «لعبة».
     */
    public static String normalize(String value) {
        if (value == null) return "";
        String lower = value.trim().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c >= 'ً' && c <= 'ٟ') continue; // تشكيل
            if (c == 'ٰ' || c == 'ـ') continue; // ألف خنجرية/تطويل
            switch (c) {
                case 'إ':
                case 'أ':
                case 'آ':
                case 'ٱ':
                    c = 'ا';
                    break;
                case 'ى':
                case 'ئ':
                    c = 'ي';
                    break;
                case 'ة':
                    c = 'ه';
                    break;
                case 'ؤ':
                    c = 'و';
                    break;
                default:
                    break;
            }
            out.append(c);
        }
        return out.toString();
    }

    public static boolean matchesSearch(AppInfo app, String query) {
        String q = normalize(query);
        if (q.isEmpty()) return true;
        if (app == null) return false;
        return normalize(app.label).contains(q) || normalize(app.pkg).contains(q);
    }

    /** نتيجة البحث الحالية بترتيب القائمة الأصلي. */
    public static List<AppInfo> filter(List<AppInfo> apps, String query) {
        List<AppInfo> result = new ArrayList<>();
        if (apps == null) return result;
        for (AppInfo app : apps) {
            if (matchesSearch(app, query)) result.add(app);
        }
        return result;
    }

    // ---------- التحديد الجماعي ----------

    /**
     * تطبيق عملية جماعية على نطاق محدد (نتائج البحث أو الكل) دون المساس بتحديد خارج النطاق ودون
     * تعديل المجموعة الأصلية. العكس يقلب كل حزمة داخل النطاق فقط.
     */
    public static LinkedHashSet<String> applyBulk(
            Collection<String> current, Collection<String> scope, int op) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (current != null) result.addAll(current);
        if (scope == null) return result;
        for (String pkg : scope) {
            if (pkg == null || pkg.isEmpty()) continue;
            switch (op) {
                case OP_SELECT_ALL:
                    result.add(pkg);
                    break;
                case OP_CLEAR:
                    result.remove(pkg);
                    break;
                case OP_INVERT:
                    if (!result.remove(pkg)) result.add(pkg);
                    break;
                default:
                    break;
            }
        }
        return result;
    }

    /** كم محدداً داخل النطاق الحالي (لعدّاد واضح بجانب الكلي). */
    public static int countSelectedInScope(Collection<String> selected, Collection<String> scope) {
        if (selected == null || scope == null) return 0;
        Set<String> selectedSet =
                selected instanceof Set ? (Set<String>) selected : new HashSet<>(selected);
        int count = 0;
        Set<String> seen = new HashSet<>();
        for (String pkg : scope) {
            if (pkg != null && seen.add(pkg) && selectedSet.contains(pkg)) {
                count++;
            }
        }
        return count;
    }

    /** حزم قائمة تطبيقات بترتيبها وبلا تكرار (نطاق الأزرار الجماعية). */
    public static LinkedHashSet<String> packagesOf(List<AppInfo> apps) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (apps == null) return result;
        for (AppInfo app : apps) {
            if (app != null && !app.pkg.isEmpty() && !app.homeIntent) {
                result.add(app.pkg);
            }
        }
        return result;
    }

    // ---------- الشبكة والهوامش ----------

    /** حشوة الصفحة الجانبية/العلوية/السفلية الأساسية قبل حواف النظام. */
    public static final int PAGE_SIDE_DP = 16;

    public static final int PAGE_TOP_DP = 12;

    /** خلوص سفلي بعد آخر عنصر فوق حشوة شريط التنقل التي تضيفها الحواف. */
    public static final int PAGE_BOTTOM_DP = 32;

    /** فجوة مضغوطة بين خلايا الشبكة. */
    public static final int GRID_GAP_DP = 6;

    public static final int MIN_COLUMNS = 2;
    public static final int MAX_COLUMNS = 8;

    private static float clampFont(float fontScale) {
        if (Float.isNaN(fontScale) || fontScale <= 0f) return 1f;
        return Math.max(0.85f, Math.min(1.8f, fontScale));
    }

    /**
     * أدنى عرض خلية مقروء: أيقونة واسم بسطرين. يكبر مع الخط حتى تقل الأعمدة بدل قصّ الأسماء عند خط
     * كبير.
     */
    public static int cellMinWidthDp(float fontScale) {
        return Math.round(74f * clampFont(fontScale));
    }

    /**
     * أعمدة الشبكة لعرض متاح (بعد حشوة الصفحة والحواف الجانبية): هاتف ~360dp بخط عادي = 4، خط 1.3 =
     * 3، خط 1.6 = 2-3، أفقي/لوحي أكثر حتى سقف MAX_COLUMNS. عرض مجهول (<=0) يرجع لافتراضي هاتف آمن.
     */
    public static int gridColumns(int availableWidthDp, float fontScale) {
        if (availableWidthDp <= 0) return 4;
        int cell = cellMinWidthDp(fontScale);
        int columns = (availableWidthDp + GRID_GAP_DP) / (cell + GRID_GAP_DP);
        return Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, columns));
    }

    /** عرض الخلية الفعلي بعد توزيع الفجوات بالتساوي. */
    public static int cellWidthDp(int availableWidthDp, int columns) {
        int cols = Math.max(1, columns);
        if (availableWidthDp <= 0) return cellMinWidthDp(1f);
        int width = (availableWidthDp - GRID_GAP_DP * (cols - 1)) / cols;
        return Math.max(1, width);
    }

    /**
     * ارتفاع الخلية: مربع بقدر الإمكان (يساوي عرضها) لكن لا ينقص عن أيقونة 40dp واسم بسطرين وحشوة،
     * فيكبر عند خط كبير بدل قصّ الاسم.
     */
    public static int cellHeightDp(int cellWidthDp, float fontScale) {
        // أيقونة 40 + حشوتها 6، واسم بسطرين ~30×الخط، وحشوة خلية 12
        int content = Math.round(58f + 30f * clampFont(fontScale));
        return Math.max(Math.max(1, cellWidthDp), content);
    }

    /**
     * حشوة علوية نهائية للمحتوى: الأساس + حافة النظام كاملة (شريط حالة/قصّة) فلا بقايا مقصوصة تحت
     * الشريط. القيم السالبة/الشاذة تُقيَّد بدل أن تنقص الحشوة.
     */
    public static int topPaddingDp(int systemInsetTopDp) {
        return PAGE_TOP_DP + clampInsetDp(systemInsetTopDp);
    }

    /**
     * حشوة سفلية نهائية: خلوص PAGE_BOTTOM_DP + حافة النظام كاملة (شريط تنقل/إيماءات/لوحة مفاتيح)
     * فلا يتداخل آخر عنصر مع شريط التنقل السفلي.
     */
    public static int bottomPaddingDp(int systemInsetBottomDp) {
        return PAGE_BOTTOM_DP + clampInsetDp(systemInsetBottomDp);
    }

    private static int clampInsetDp(int insetDp) {
        return Math.max(0, Math.min(400, insetDp));
    }
}
