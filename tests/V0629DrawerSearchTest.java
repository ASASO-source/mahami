import io.github.asaso.mahami.DrawerLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.TopSearchLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لإصلاح 0.6.29: درج بقسم سفلي ثابت (إعدادات/مزامنة/ثيم/لغة) خارج تمرير الرئيسية الستة
 * بسقف ~45٪، حواف لوحة بلا IME، عنصر لغة بمنتقي مشترك ممنوع صارماً/أثناء بث، وبحث مهامي وحدها داخل
 * صف ترويستها بلا بحث/توجيه من الصفحات الأخرى. يفشل إن غاب عنصر سفلي أو بقي فاصل مرن/ تمدد قسري/نسخ
 * حشوة IME أو وُجد بحث خارج مهامي أو بحث مكرر أسفل ترويستها. الشكل واللمس على الجهاز عند
 * المنسّق/المستخدم، لا هنا.
 */
public class V0629DrawerSearchTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ").replace("\" + \" ", " ").replace("\" + \"", "").replace("( ", "(").replace(" )", ")");
    }

    private static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        testFooterItemsAndLanguage();
        testHeightMatrix();
        testDrawerStructureSource();
        testInsetsNoImeSource();
        testLanguagePickerSharedSource();
        testTasksOnlySearchSource();
        testSearchStateAndBack();
        testTranslationsAndVersion();
        System.out.println("V0629DrawerSearchTest: " + passed + " فحصاً ناجحاً");
    }

    /** سفلي كامل بترتيبه ولغة أخيرة بوجهتها ورمزها. */
    private static void testFooterItemsAndLanguage() {
        String[] footer = {"settings", "sync", "theme", "language"};
        check(DrawerLogic.FOOTER_ITEMS.length == footer.length, "أربعة عناصر سفلية");
        for (int i = 0; i < footer.length; i++) {
            check(
                    footer[i].equals(DrawerLogic.FOOTER_ITEMS[i]),
                    "ترتيب سفلي " + i + " " + footer[i]);
            check(DrawerLogic.isFooterItem(footer[i]), "سفلي " + footer[i]);
            check(DrawerLogic.dividerBefore(footer[i]), "فاصل قبل " + footer[i]);
            check(DrawerLogic.isItem(footer[i]), "في الجرد " + footer[i]);
            check(DrawerLogic.destination(footer[i]) != null, "وجهة " + footer[i]);
        }
        check("language".equals(DrawerLogic.ITEM_LANGUAGE), "ثابت عنصر اللغة");
        check("language_picker".equals(DrawerLogic.destination("language")), "وجهة منتقي اللغة");
        check("اللغة".equals(DrawerLogic.labelKey("language")), "مفتاح تسمية اللغة");
        int langIndex = DrawerLogic.indexOf("language");
        check(langIndex == DrawerLogic.ITEMS.length - 1, "اللغة آخر الجرد");
        check("🌐".equals(DrawerLogic.GLYPHS[langIndex]), "رمز اللغة 🌐");
        check(DrawerLogic.PRIMARY_ITEMS.length == 6, "ستة رئيسية فقط");
        check(
                DrawerLogic.PRIMARY_ITEMS.length + DrawerLogic.FOOTER_ITEMS.length
                        == DrawerLogic.ITEMS.length,
                "تقسيم يغطي الجرد بلا فقدان");
        check(
                DrawerLogic.countFor("language", new DrawerLogic.Counts()) == -1,
                "لا عدّاد مهام للغة");
        // تسمية ديناميكية «اللغة: الاسم • رمز»
        check(
                "اللغة: العربية • ar".equals(DrawerLogic.languageLabel("اللغة", "العربية", "ar")),
                "تسمية لغة مدمجة");
        check(
                "Language: English • en"
                        .equals(DrawerLogic.languageLabel("Language", "English", "en")),
                "تسمية لغة LTR");
        check(
                "اللغة: حسب لغة الهاتف • ur"
                        .equals(DrawerLogic.languageLabel("اللغة", "حسب لغة الهاتف", "ur")),
                "تسمية حسب الهاتف");
        check(
                "اللغة: حزمتي".equals(DrawerLogic.languageLabel("اللغة", "حزمتي", "")),
                "لا فاصل يتيم بلا رمز");
    }

    /** مصفوفة أحجام/خطوط: سفلي مرئي دائماً بسقف 45٪ ورئيسي موجب، وتمرير داخلي عند الضيق فقط. */
    private static void testHeightMatrix() {
        int[] panels = {240, 320, 360, 480, 640, 800, 1024};
        int[] headers = {64, 96, 128, 160};
        // محتوى سفلي: مضغوط/خط كبير/أكبر (صفوف+فواصل+مزامنة)
        int[] footers = {220, 284, 360, 460};
        for (int panel : panels) {
            for (int header : headers) {
                if (header >= panel) continue;
                for (int footer : footers) {
                    int cap = DrawerLogic.footerCapDp(panel, header);
                    int view = DrawerLogic.footerViewportDp(panel, header, footer);
                    int primary = DrawerLogic.primaryViewportDp(panel, header, footer);
                    String at = panel + "/" + header + "/" + footer;
                    check(view > 0, "سفلي مرئي " + at);
                    check(view <= Math.round(panel * 0.45f), "سفلي بسقف 45٪ " + at);
                    check(view <= cap, "سفلي ضمن سقفه " + at);
                    check(primary > 0, "رئيسي غير مخنوق " + at);
                    check(header + view + primary <= panel, "مجموع ضمن اللوحة " + at);
                    check(
                            DrawerLogic.footerNeedsScroll(panel, header, footer) == (footer > view),
                            "تمرير داخلي عند الضيق فقط " + at);
                    if (footer <= cap) {
                        check(view == footer, "سفلي كامل إن اتسع " + at);
                    }
                }
            }
        }
        // أفقي قصير: سفلي يتمرّر داخلياً ورئيسي يبقى
        check(DrawerLogic.footerNeedsScroll(360, 96, 284), "أفقي: سفلي داخلي التمرير");
        check(DrawerLogic.primaryViewportDp(360, 96, 284) >= 52, "أفقي: رئيسي محفوظ");
        // عمودي مريح: سفلي كامل بلا تمرير داخلي
        check(!DrawerLogic.footerNeedsScroll(800, 96, 284), "عمودي: سفلي كامل");
        check(DrawerLogic.footerViewportDp(800, 96, 284) == 284, "عمودي: ارتفاع سفلي كامل");
        // قيم شاذة لا تسقط ولا تنتج سالباً
        check(DrawerLogic.footerCapDp(0, 0) == 0, "لوحة صفر");
        check(DrawerLogic.footerViewportDp(-10, -5, -1) == 0, "سالب يصفَّر");
        check(DrawerLogic.primaryViewportDp(100, 200, 300) == 0, "ترويسة أطول من لوحة");
    }

    /** بنية اللوحة: رئيسي بوزن 1 وسفلي ثابت مسقوف. */
    private static void testDrawerStructureSource() throws Exception {
        String drawer = source("app/src/io/github/asaso/mahami/DrawerUi.java");
        String logic = source("app/src/io/github/asaso/mahami/DrawerLogic.java");
        String[] wiring = {
            "DrawerLogic.PRIMARY_ITEMS",
            "DrawerLogic.FOOTER_ITEMS",
            "CappedFooterScrollView",
            "DrawerLogic.footerCapDp(panelDp, headerDp)",
            "footerScroll",
            "footerColumn",
            "syncStatusView.setSingleLine(true)",
            "activity.smallButton(",
            "drawerScroll.scrollTo(0, 0)",
            "themeReopenSection",
            "LanguagePickerUi.show(activity)",
            "LanguagePickerUi.drawerLabel(activity)"
        };
        for (String w : wiring) {
            check(drawer.contains(w), "بنية درج: " + w);
        }
        // رئيسي بوزن 1 وسفلي خارجه: ترتيب الإضافة
        int primaryAdd = drawer.indexOf("panel.addView(scroll,");
        int footerAdd = drawer.indexOf("panel.addView(footerScroll,");
        check(primaryAdd >= 0 && footerAdd > primaryAdd, "سفلي بعد تمرير رئيسي خارجاً عنه");
        check(drawer.contains("ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f"), "رئيسي بوزن 1");
        // لا بقايا بنية الفيض القديمة
        for (String gone :
                new String[] {
                    "footerSpacer", "updateFooterSpacer",
                    "setFillViewport", "drawerColumn"
                }) {
            check(!drawer.contains(gone), "زال من الدرج: " + gone);
            check(!logic.contains(gone), "زال من المنطق: " + gone);
        }
        // كل عنصر سفلي يُبنى من FOOTER_ITEMS لا يدوياً
        check(count(drawer, "buildItem(item)") >= 2, "بناء رئيسي وسفلي من الجرد");
    }

    /** حواف بلا IME: مستمع طبقة لا نسخ حشوة جذر. */
    private static void testInsetsNoImeSource() throws Exception {
        String drawer = source("app/src/io/github/asaso/mahami/DrawerUi.java");
        String base = source("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(
                drawer.contains("overlay.setOnApplyWindowInsetsListener"),
                "مستمع حواف على طبقة الدرج");
        check(drawer.contains("drawerInsetsFor(insets)"), "قيمة حواف بلا IME");
        check(drawer.contains("overlay.requestApplyInsets()"), "طلب حواف عند إرفاق/فتح");
        check(drawer.contains("applyDrawerInsets("), "تطبيق حواف درج مركزي");
        check(!drawer.contains("contentRoot"), "لا نسخ حشوة جذر محتوى");
        check(
                !drawer.contains("getPaddingBottom()") && !drawer.contains("getPaddingTop()"),
                "لا حشوة منسوخة تشمل IME");
        check(
                base.contains("drawerInsetsFor(")
                        && base.contains("unifiedInsetsFor(insets, false)"),
                "nav-only في BaseActivity");
        check(
                base.contains("imeBottom = includeIme ? ime.bottom : 0"),
                "IME مستبعد من حواف الدرج صراحة");
    }

    /** منتقي مشترك واحد ومنع صارم/بث للغة. */
    private static void testLanguagePickerSharedSource() throws Exception {
        String picker = source("app/src/io/github/asaso/mahami/LanguagePickerUi.java");
        String settings = source("app/src/io/github/asaso/mahami/" + "SettingsSectionActivity.java");
        String focus = source("app/src/io/github/asaso/mahami/FocusActivity.java");
        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        String[] wiring = {
            "class LanguagePickerUi",
            "CustomLanguageStore.list(activity)",
            "LanguagePackLogic.matchesSearch",
            "I18n.SYSTEM",
            "AppPrefs.setLanguage(activity, mode)",
            "applyLanguageChange()",
            "showPreparedDialog(dialog)",
            "drawerLabel(BaseActivity activity)"
        };
        for (String w : wiring) {
            check(picker.contains(w), "منتقي مشترك: " + w);
        }
        check(settings.contains("LanguagePickerUi.show(this)"), "إعدادات تستدعي المنتقي المشترك");
        String sync = source("app/src/io/github/asaso/mahami/SyncActivity.java");
        check(
                sync.contains("LanguagePickerUi.applyChoice(SyncActivity.this, mode)"),
                "حزم لغات عبر المشترك في صفحتها (0.6.31)");
        check(!settings.contains("languageRow("), "لا نسخة منتقي ثانية في الإعدادات");
        check(focus.contains("DrawerLogic.ITEM_LANGUAGE.equals(item)"), "لغة ممنوعة صارماً صراحة");
        check(
                focus.contains("ITEM_SETTINGS.equals(item)")
                        && focus.contains("ITEM_THEME.equals(item)"),
                "منع لغة حيث ثيم/إعدادات");
        check(
                assistant.contains("DrawerLogic.ITEM_SYNC.equals(item)"),
                "بث: مزامنة فقط فاللغة ممنوعة");
    }

    /** بحث مهامي فقط داخل ترويستها بلا مكرر أسفل. */
    private static void testTasksOnlySearchSource() throws Exception {
        String[] noSearch = {"FocusActivity.java", "AssistantActivity.java", "StatsActivity.java"};
        for (String page : noSearch) {
            String s = source("app/src/io/github/asaso/mahami/" + page);
            check(!s.contains("TopSearch"), page + " بلا بحث كلياً");
            check(!s.contains("searchButton"), page + " بلا أيقونة بحث");
            check(
                    s.contains("new DrawerUi") && s.contains("drawerUi.menuButton"),
                    page + " درجها باقٍ");
            check(s.contains("drawerUi.handleBackPressed()"), page + " رجوع درج");
        }
        String main = source("app/src/io/github/asaso/mahami/MainActivity.java");
        check(count(main, "new TopSearchUi(this") == 1, "بحث واحد في مهامي");
        check(main.contains("topSearchUi.bindTitle(title)"), "عنوان مربوط ببحث الترويسة");
        check(
                main.contains("header.addView(searchView, " + "topSearchUi.layoutParams())"),
                "حقل داخل صف الترويسة");
        check(!main.contains("column.addView(searchView"), "لا بحث مكرر أسفل الترويسة");
        check(
                !main.contains("EXTRA_QUERY") && !main.contains("openWithQuery"),
                "لا توجيه بحث وارد لمهامي");
        // بوابة قفل ودرج ومهمة واردة كما هي
        check(
                main.contains("isLockRequiredNow()") && main.contains("pendingLockedIntent"),
                "بوابة قفل باقية");
        check(
                main.contains("DrawerLogic.EXTRA_DRAWER_ITEM") && main.contains("mainLaunchItem("),
                "drawerItem باقٍ");
        check(main.contains("\"open_task_uuid\""), "open_task_uuid باقٍ");
        String search = source("app/src/io/github/asaso/mahami/TopSearchUi.java");
        String[] wiring = {
            "SwipeNavLogic.NO_NAV_TAG",
            "SpeechInputLogic.TARGET_SEARCH",
            "speechMicButton(field",
            "setPaddingRelative(activity.dp(14), 0,",
            "activity.dp(44), 0)",
            "View.INVISIBLE",
            "titleView.setVisibility(expanded",
            "ROW_HEIGHT_DP = 48",
            "host.onQueryChanged(state.query())",
            "state.close(true)"
        };
        for (String w : wiring) {
            check(search.contains(w), "بحث ترويسة: " + w);
        }
        check(
                !search.contains("EXTRA_QUERY")
                        && !search.contains("shouldRouteToTasks")
                        && !search.contains("MainActivity.class"),
                "لا توجيه في مكوّن البحث");
        String logic = source("app/src/io/github/asaso/mahami/TopSearchLogic.java");
        check(
                !logic.contains("EXTRA_QUERY") && !logic.contains("shouldRouteToTasks"),
                "لا توجيه في منطق البحث");
    }

    /** حالة بحث: إغلاق يمسح ومسح يبقي ورجوع مرتب. */
    private static void testSearchStateAndBack() {
        TopSearchLogic.State state = new TopSearchLogic.State("اجتماع");
        check(state.isExpanded(), "مستعاد ظاهر");
        check(state.clearVisible(), "مسح ظاهر مع نص");
        check(state.clear(), "مسح يفرّغ");
        check(state.isExpanded(), "مسح يبقي مفتوحاً");
        check(!state.clearVisible(), "مسح مخفي بلا نص");
        state.setQuery("سرّي");
        check(state.close(true), "إغلاق يغيّر");
        check(!state.isExpanded() && state.query().isEmpty(), "إغلاق يمسح فلا فلتر خفي");
        check("drawer".equals(TopSearchLogic.backAction(true, true)), "رجوع درج أولاً");
        check("search".equals(TopSearchLogic.backAction(false, true)), "رجوع بحث ثانياً");
        check(TopSearchLogic.backAction(false, false) == null, "رجوع عادي أخيراً");
    }

    /** ترجمات جديدة ست لغات وإصدار 0.6.29/38. */
    private static void testTranslationsAndVersion() throws Exception {
        String[] keys = {
            "جديد 0.6.29: درج ثابت الأسفل وبحث مهامي فقط",
            "اللغة",
            "بحث",
            "مسح البحث",
            "إغلاق",
            "ابحث عن مهمة…",
            "مزامنة الآن"
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " ل" + key);
            }
        }
        String help = source("app/src/io/github/asaso/mahami/HelpActivity.java");
        check(help.contains("جديد 0.6.29: درج ثابت الأسفل وبحث مهامي فقط"), "قسم مساعدة 0.6.29");
        String readme = source("README.md");
        check(readme.contains("## جديد 0.6.29:"), "قسم README 0.6.29");
        check(readme.contains("**0.6.93**") && readme.contains("versionCode 45"), "إصدار README");
        String manifest = source("app/AndroidManifest.xml");
        check(manifest.contains("android:versionCode=\"102\""), "code 47");
        check(manifest.contains("android:versionName=\"0.6.93\""), "version 0.6.38");
        String build = source("build.sh");
        check(
                (build.contains("--version-code 45") && build.contains("--version-name 0.6.93"))
                        || (build.contains("android:versionCode")
                                && build.contains("android:versionName")),
                "build.sh 0.6.88/96 أو يقرأهما من المانيفست");
    }
}
