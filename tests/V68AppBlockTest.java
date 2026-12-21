import io.github.asaso.mahami.AppSelectLogic;
import io.github.asaso.mahami.BlockLogic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * اختبارات JVM لمسار حظر التطبيقات 6.8-beta: تصنيف تقديري بلا أذونات جديدة (فئة النظام/نية
 * المتصفح/حزم معروفة)، بحث عربي مطبّع، تحديد جماعي/عكس على نطاق البحث أو الكل، أعمدة شبكة تتكيف مع
 * العرض والخط، هوامش حواف لا تقصّ، وتنقية اللونشر.
 */
public class V68AppBlockTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static AppSelectLogic.AppInfo app(String pkg, String label, int category) {
        return new AppSelectLogic.AppInfo(pkg, label, category, false, false);
    }

    public static void main(String[] args) {
        // ---------- التصنيف بفئة النظام ----------
        AppSelectLogic.AppInfo gameByCat =
                app("com.example.quest", "مغامرة", AppSelectLogic.CAT_GAME);
        AppSelectLogic.AppInfo socialByCat =
                app("com.example.chat", "دردشة", AppSelectLogic.CAT_SOCIAL);
        AppSelectLogic.AppInfo videoByCat =
                app("com.example.watch", "مشاهدة", AppSelectLogic.CAT_VIDEO);
        AppSelectLogic.AppInfo productivity =
                app("com.example.notes", "ملاحظات", AppSelectLogic.CAT_PRODUCTIVITY);
        AppSelectLogic.AppInfo undefined =
                app("com.example.mystery", "غامض", AppSelectLogic.CAT_UNDEFINED);
        check(AppSelectLogic.isGame(gameByCat), "لعبة بفئة النظام");
        check(AppSelectLogic.isSocial(socialByCat), "اجتماعي بفئة النظام");
        check(AppSelectLogic.isVideo(videoByCat), "فيديو بفئة النظام");
        check(!AppSelectLogic.isDistracting(productivity), "إنتاجية ليست مشتتة");
        check(!AppSelectLogic.isDistracting(undefined), "غير محدد الفئة لا يُخمَّن مشتتاً");
        check(
                !AppSelectLogic.isGame(null)
                        && !AppSelectLogic.isBrowser(null)
                        && !AppSelectLogic.isSocial(null),
                "null لا يصنَّف");

        // ---------- التصنيف بالحزم المعروفة ونية المتصفح ----------
        check(
                AppSelectLogic.isGame(
                        app("com.supercell.clashofclans", "كلاش", AppSelectLogic.CAT_UNDEFINED)),
                "لعبة ببادئة ناشر معروف");
        check(
                AppSelectLogic.isGame(
                        app("com.roblox.client", "روبلوكس", AppSelectLogic.CAT_UNDEFINED)),
                "لعبة بحزمة معروفة");
        check(
                !AppSelectLogic.isGame(
                        app("com.supercellx.fake", "مزيف", AppSelectLogic.CAT_UNDEFINED)),
                "بادئة بلا نقطة لا تطابق");
        check(
                AppSelectLogic.isBrowser(
                        app("com.android.chrome", "كروم", AppSelectLogic.CAT_UNDEFINED)),
                "متصفح بحزمة معروفة");
        check(
                AppSelectLogic.isBrowser(
                        new AppSelectLogic.AppInfo(
                                "com.example.surf",
                                "تصفح",
                                AppSelectLogic.CAT_UNDEFINED,
                                true,
                                false)),
                "متصفح بنية CATEGORY_APP_BROWSER");
        check(
                !AppSelectLogic.isBrowser(
                        app("com.example.notes", "ملاحظات", AppSelectLogic.CAT_PRODUCTIVITY)),
                "ملاحظات ليست متصفحاً");
        check(
                AppSelectLogic.isSocial(
                        app("com.whatsapp", "واتساب", AppSelectLogic.CAT_UNDEFINED)),
                "واتساب من قائمة BlockLogic الأصلية");
        check(
                AppSelectLogic.isSocial(
                        app("com.facebook.orca", "ماسنجر", AppSelectLogic.CAT_UNDEFINED)),
                "ماسنجر من القائمة الإضافية");
        check(
                AppSelectLogic.isVideo(
                        app("com.netflix.mediaclient", "نتفليكس", AppSelectLogic.CAT_UNDEFINED)),
                "بث معروف فيديو");
        check(
                !AppSelectLogic.isSocial(
                        app("com.netflix.mediaclient", "نتفليكس", AppSelectLogic.CAT_UNDEFINED)),
                "نتفليكس ليست شبكة اجتماعية");

        // ---------- الأكثر تشتيتاً = اتحاد، واللونشر مستثنى ----------
        AppSelectLogic.AppInfo home =
                new AppSelectLogic.AppInfo(
                        "com.example.launcher", "الرئيسية", AppSelectLogic.CAT_SOCIAL, true, true);
        check(
                !AppSelectLogic.matchesKind(home, AppSelectLogic.KIND_DISTRACTING),
                "لونشر لا يدخل أي تحديد تلقائي ولو طابق");
        check(!AppSelectLogic.matchesKind(gameByCat, 99), "نوع مجهول لا يطابق");

        List<AppSelectLogic.AppInfo> apps =
                new ArrayList<>(
                        Arrays.asList(
                                gameByCat,
                                socialByCat,
                                videoByCat,
                                productivity,
                                app("com.android.chrome", "كروم", AppSelectLogic.CAT_UNDEFINED),
                                app("com.whatsapp", "واتساب", AppSelectLogic.CAT_UNDEFINED),
                                home));
        check(AppSelectLogic.countKind(apps, AppSelectLogic.KIND_GAMES) == 1, "عدّ الألعاب");
        check(AppSelectLogic.countKind(apps, AppSelectLogic.KIND_BROWSERS) == 1, "عدّ المتصفحات");
        check(AppSelectLogic.countKind(apps, AppSelectLogic.KIND_SOCIAL) == 2, "عدّ الاجتماعية");
        Set<String> distracting = AppSelectLogic.selectKind(apps, AppSelectLogic.KIND_DISTRACTING);
        check(
                distracting.size() == 5
                        && !distracting.contains("com.example.notes")
                        && !distracting.contains("com.example.launcher"),
                "المشتتة اتحاد بلا إنتاجية ولا لونشر");
        check(
                AppSelectLogic.selectKind(null, AppSelectLogic.KIND_GAMES).isEmpty(),
                "قائمة null فارغة لا تنهار");

        // ---------- البحث المطبّع ----------
        List<AppSelectLogic.AppInfo> searchable =
                new ArrayList<>(
                        Arrays.asList(
                                app("com.instagram.android", "إنستغرام", AppSelectLogic.CAT_SOCIAL),
                                app("com.example.game", "لعبة المغامرة", AppSelectLogic.CAT_GAME),
                                app("com.android.chrome", "Chrome", AppSelectLogic.CAT_UNDEFINED)));
        check(
                AppSelectLogic.filter(searchable, "انستغرام").size() == 1,
                "بحث بلا همزة يجد إنستغرام");
        check(AppSelectLogic.filter(searchable, "لعبه").size() == 1, "بحث بهاء يجد تاء مربوطة");
        check(
                AppSelectLogic.filter(searchable, "CHROME").size() == 1,
                "بحث لاتيني بلا حساسية حالة");
        check(AppSelectLogic.filter(searchable, "instagram").size() == 1, "بحث باسم الحزمة");
        check(AppSelectLogic.filter(searchable, "").size() == 3, "بحث فارغ يعيد الكل");
        check(AppSelectLogic.filter(searchable, "  ").size() == 3, "بحث مسافات يعيد الكل");
        check(AppSelectLogic.filter(searchable, "غيرموجود").isEmpty(), "بحث بلا نتيجة فارغ");
        check("انستغرام".equals(AppSelectLogic.normalize("إِنستغرام")), "تطبيع همزة وتشكيل");
        check("".equals(AppSelectLogic.normalize(null)), "تطبيع null فارغ");

        // ---------- التحديد الجماعي على نطاق ----------
        Set<String> current = new LinkedHashSet<>(Arrays.asList("a", "outside"));
        Set<String> scope = new LinkedHashSet<>(Arrays.asList("a", "b"));
        Set<String> all = AppSelectLogic.applyBulk(current, scope, AppSelectLogic.OP_SELECT_ALL);
        check(
                all.equals(new LinkedHashSet<>(Arrays.asList("a", "outside", "b"))),
                "تحديد الكل يضيف النطاق ويبقي الخارج");
        Set<String> cleared = AppSelectLogic.applyBulk(current, scope, AppSelectLogic.OP_CLEAR);
        check(
                cleared.equals(new LinkedHashSet<>(Arrays.asList("outside"))),
                "إلغاء التحديد يمسح النطاق فقط");
        Set<String> inverted = AppSelectLogic.applyBulk(current, scope, AppSelectLogic.OP_INVERT);
        check(
                inverted.equals(new LinkedHashSet<>(Arrays.asList("outside", "b"))),
                "عكس يقلب النطاق فقط");
        check(
                current.equals(new LinkedHashSet<>(Arrays.asList("a", "outside"))),
                "العملية لا تعدّل المجموعة الأصلية");
        check(
                AppSelectLogic.applyBulk(current, null, AppSelectLogic.OP_CLEAR).equals(current),
                "نطاق null لا يغير شيئاً");
        check(
                AppSelectLogic.countSelectedInScope(
                                Arrays.asList("a", "a", "outside"), Arrays.asList("a", "b", "a"))
                        == 1,
                "عدّ المحدد في النطاق بلا تكرار");
        check(
                AppSelectLogic.packagesOf(apps).size() == apps.size() - 1,
                "حزم النطاق تستثني اللونشر");

        // ---------- أعمدة الشبكة والخلية ----------
        int phoneAvail = 360 - 2 * AppSelectLogic.PAGE_SIDE_DP;
        check(AppSelectLogic.gridColumns(phoneAvail, 1.0f) == 4, "هاتف 360 خط عادي: 4 أعمدة");
        check(AppSelectLogic.gridColumns(phoneAvail, 1.3f) == 3, "هاتف خط 1.3: 3 أعمدة");
        check(
                AppSelectLogic.gridColumns(phoneAvail, 1.6f) == 2,
                "هاتف خط 1.6: عمودان لا قصّ أسماء");
        check(
                AppSelectLogic.gridColumns(800, 1.0f)
                        > AppSelectLogic.gridColumns(phoneAvail, 1.0f),
                "أفقي/لوحي أعمدة أكثر");
        check(AppSelectLogic.gridColumns(4000, 1.0f) == AppSelectLogic.MAX_COLUMNS, "سقف أعمدة");
        check(AppSelectLogic.gridColumns(120, 1.0f) == AppSelectLogic.MIN_COLUMNS, "أرضية أعمدة");
        check(
                AppSelectLogic.gridColumns(0, 1.0f) == 4
                        && AppSelectLogic.gridColumns(-5, 1.0f) == 4,
                "عرض مجهول افتراضي آمن");
        check(
                AppSelectLogic.gridColumns(phoneAvail, 0f) == 4
                        && AppSelectLogic.gridColumns(phoneAvail, Float.NaN) == 4,
                "خط شاذ يعامل كعادي");
        check(
                AppSelectLogic.cellMinWidthDp(1.6f) > AppSelectLogic.cellMinWidthDp(1.0f),
                "خلية أدنى تكبر مع الخط");
        int cellW = AppSelectLogic.cellWidthDp(phoneAvail, 4);
        check(
                cellW * 4 + AppSelectLogic.GRID_GAP_DP * 3 <= phoneAvail,
                "عرض الخلايا والفجوات داخل المتاح");
        check(AppSelectLogic.cellHeightDp(120, 1.0f) == 120, "خلية واسعة مربعة الارتفاع");
        check(
                AppSelectLogic.cellHeightDp(cellW, 1.6f) > AppSelectLogic.cellHeightDp(cellW, 1.0f),
                "ارتفاع الخلية يكبر مع الخط بدل قصّ الاسم");

        // ---------- هوامش الحواف ----------
        check(
                AppSelectLogic.topPaddingDp(0) == AppSelectLogic.PAGE_TOP_DP,
                "علوي بلا حافة = الأساس");
        check(
                AppSelectLogic.topPaddingDp(28) == AppSelectLogic.PAGE_TOP_DP + 28,
                "علوي يضيف شريط الحالة كاملاً");
        check(
                AppSelectLogic.bottomPaddingDp(56) == AppSelectLogic.PAGE_BOTTOM_DP + 56,
                "سفلي يضيف شريط التنقل كاملاً فوق الخلوص");
        check(
                AppSelectLogic.bottomPaddingDp(0) == AppSelectLogic.PAGE_BOTTOM_DP,
                "سفلي إيماءات صفرية يبقي خلوصاً");
        check(
                AppSelectLogic.topPaddingDp(-20) == AppSelectLogic.PAGE_TOP_DP
                        && AppSelectLogic.bottomPaddingDp(9999)
                                == AppSelectLogic.PAGE_BOTTOM_DP + 400,
                "حواف سالبة/شاذة مقيدة لا تنقص الحشوة");

        // ---------- استثناء اللونشر وتنقية المحفوظ ----------
        Set<String> homes = new LinkedHashSet<>(Arrays.asList("com.example.launcher"));
        check(
                BlockLogic.isNeverBlocked("com.example.launcher", "io.github.asaso.mahami", homes),
                "لونشر مكتشف لا يُحظر");
        check(
                BlockLogic.isNeverBlocked("io.github.asaso.mahami", "io.github.asaso.mahami", homes),
                "تطبيقنا لا يُحظر");
        check(
                BlockLogic.isNeverBlocked("com.android.settings", "io.github.asaso.mahami", homes),
                "إعدادات النظام لا تُحظر");
        check(
                !BlockLogic.isNeverBlocked("com.whatsapp", "io.github.asaso.mahami", homes),
                "واتساب قابل للحظر");
        Set<String> saved =
                new LinkedHashSet<>(
                        Arrays.asList(
                                "com.whatsapp", "com.example.launcher",
                                "io.github.asaso.mahami", "com.android.settings"));
        Set<String> pruned = BlockLogic.pruneNeverBlocked(saved, "io.github.asaso.mahami", homes);
        check(
                pruned.equals(new LinkedHashSet<>(Arrays.asList("com.whatsapp"))),
                "تنقية المحفوظ تبقي القابل للحظر فقط");
        check(saved.size() == 4, "التنقية لا تعدّل الأصلية");
        check(
                BlockLogic.pruneNeverBlocked(null, "io.github.asaso.mahami", homes).isEmpty(),
                "تنقية null فارغة");
        // سلوك الحظر الأصلي كما هو: مختار أثناء عمل يُحظر،
        // وتطبيقنا لا يُحظر ولو كان في المجموعة
        check(
                BlockLogic.shouldBlock(
                        "com.whatsapp",
                        new LinkedHashSet<>(Arrays.asList("com.whatsapp")),
                        true,
                        true,
                        "io.github.asaso.mahami",
                        0,
                        100000),
                "مختار أثناء مرحلة عمل يُحظر كما قبل");
        check(
                !BlockLogic.shouldBlock(
                        "io.github.asaso.mahami",
                        new LinkedHashSet<>(Arrays.asList("io.github.asaso.mahami")),
                        true,
                        true,
                        "io.github.asaso.mahami",
                        0,
                        100000),
                "تطبيقنا لا يُحظر أبداً");

        System.out.println("V68AppBlockTest: " + passed + " اختباراً ناجحاً");
    }
}
