import io.github.asaso.mahami.I18n;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * صفحات التكاملات المستقلة 0.6.31: عقد extra "integration_page" (drive/google/microsoft/bridge/
 * languages)، قائمة تكاملات عند الفتح دون extra، وجرد يثبت أن كل إجراء قائم موجود في صفحة تكامله
 * وحده دون فقد أو تكرار، وأن روابط settings_hint القديمة تصل لصفحة تكاملها. قراءة مصدر + ترجمات
 * I18n كما النمط القائم.
 *
 * <p>حدود: لا جهاز هنا؛ الفصل البصري والتمرير وOAuth وSAF الفعلية تحتاج اختباراً على الجهاز.
 */
public class V0631IntegrationPagesTest {
    private static int passed;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String src(String name) throws Exception {
        return new String(
                Files.readAllBytes(new File("app/src/io/github/asaso/mahami/" + name).toPath()),
                StandardCharsets.UTF_8);
    }

    private static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }

    /** مقطع مصدر بين علامتين (جسم صفحة عادة). */
    private static String segment(String s, String from, String to) {
        int a = s.indexOf(from);
        check(a >= 0, "علامة بداية موجودة: " + from);
        int b = s.indexOf(to, a + from.length());
        check(b > a, "علامة نهاية بعد البداية: " + to);
        return s.substring(a, b);
    }

    private static void containsAll(String s, String where, String[] labels) {
        for (String label : labels) {
            check(s.contains(label), where + " يحوي: " + label);
        }
    }

    private static void containsNone(String s, String where, String[] labels) {
        for (String label : labels) {
            check(!s.contains(label), where + " بلا: " + label);
        }
    }

    public static void main(String[] args) throws Exception {
        String sync = src("SyncActivity.java");
        String external = src("ExternalSyncUi.java");
        String bridge = src("TaskBridgeUi.java");

        // ---- عقد extra وقيم الصفحات ----
        containsAll(
                sync,
                "عقد الصفحات",
                new String[] {
                    "EXTRA_INTEGRATION_PAGE = \"integration_page\"",
                    "PAGE_DRIVE = \"drive\"",
                    "PAGE_GOOGLE = \"google\"",
                    "PAGE_MICROSOFT = \"microsoft\"",
                    "PAGE_BRIDGE = \"bridge\"",
                    "PAGE_LANGUAGES = \"languages\"",
                    "getStringExtra(EXTRA_INTEGRATION_PAGE)",
                    "pageForRequest(requested, hint)"
                });
        // روابط settings_hint القديمة تفتح صفحة تكاملها
        containsAll(
                sync,
                "تلميحات قديمة",
                new String[] {
                    "\"google_tasks\"", "\"microsoft_todo\"",
                    "\"external_periodic\"", "\"bridge_export\"",
                    "\"bridge_import\"", "\"drive_choose_file\"",
                    "\"drive_create_file\"", "\"sync_now\"",
                    "\"sync_force\"", "\"sync_unlink\"",
                    "\"sync_identity\"", "\"sync_log\"",
                    "\"auto_backup\"", "\"manual_alternatives\"",
                    "scrollToHint(hint)"
                });
        // قيمة غير صالحة/غياب extra: قائمة التكاملات
        check(sync.contains("return PAGE_HUB;"), "غياب extra يعرض القائمة");

        // ---- التوزيع: كل صفحة تبني محتواها وحده ----
        String dispatch =
                segment(
                        sync,
                        "private View buildPage(String page)",
                        "private String pageTitle(String page)");
        containsAll(
                dispatch,
                "توزيع الصفحات",
                new String[] {
                    "buildDrivePage(column)",
                    "buildGooglePage(column)",
                    "buildMicrosoftPage(column)",
                    "buildBridgePage(column)",
                    "buildLanguagesPage(column)",
                    "buildHubPage(column)",
                    "backButton()",
                    "pageTitle(page)",
                    "applyInsets(root)",
                    "layoutDir()",
                    "navigateBack()"
                });
        // عناوين واضحة لكل صفحة
        containsAll(
                sync,
                "عناوين الصفحات",
                new String[] {
                    "return \"Google Drive\"",
                    "return \"Google Tasks\"",
                    "return \"Microsoft To Do\"",
                    "return \"جسر تطبيقات المهام (JSON/CSV/Markdown)\"",
                    "return \"حزم اللغات\"",
                    "return \"الربط والتكاملات الخارجية\""
                });

        // ---- قائمة التكاملات: خمسة صفوف بملخص حالة ----
        String hub = segment(sync, "private void buildHubPage", "private void hubRow");
        containsAll(
                hub,
                "قائمة التكاملات",
                new String[] {
                    "hubRow(column, 0, \"Google Drive\", PAGE_DRIVE)",
                    "hubRow(column, 1, \"Google Tasks\", PAGE_GOOGLE)",
                    "hubRow(column, 2, \"Microsoft To Do\", PAGE_MICROSOFT)",
                    "PAGE_BRIDGE)",
                    "PAGE_LANGUAGES)",
                    "refreshHubSummaries()"
                });
        containsAll(
                sync,
                "ملخصات القائمة",
                new String[] {
                    "driveSummary()", "externalSummary(",
                    "bridgeSummary()", "languagesSummary()",
                    "المزامنة: مربوطة — %s", "المزامنة: غير مربوطة بعد",
                    "اللغة الحالية: %s"
                });
        // القائمة نفسها بلا أزرار إعداد أي تكامل
        containsNone(
                hub,
                "قائمة التكاملات",
                new String[] {
                    "اختيار ملف موجود", "اتصال بـ", "تصدير إلى ملف", "استيراد حزمة لغة", "فك الربط"
                });

        // ---- صفحة Google Drive: جرد كامل وحده ----
        String drive =
                segment(sync, "private void buildDrivePage", "private void buildLanguagesPage");
        containsAll(
                drive,
                "صفحة Drive",
                new String[] {
                    "إعادة محاولة المزامنة",
                    "هوية ملف المزامنة",
                    "نسخ تقرير مزامنة",
                    "اختبار ملف المزامنة",
                    "اختيار ملف موجود (الموصى به)",
                    "إنشاء ملف جديد في Drive",
                    "مزامنة الآن",
                    "كتابة قسرية عند «مزامنة الآن»",
                    "فك الربط",
                    "نسخة احتياطية",
                    "تصدير نسخة احتياطية",
                    "استيراد نسخة احتياطية",
                    "نسخ احتياطي تلقائي",
                    "معطّل",
                    "يومياً",
                    "أسبوعياً",
                    "اختيار ملف النسخ التلقائي",
                    "نسخ تلقائي الآن (إثبات الوجهة)",
                    "إيقاف النسخ التلقائي وحذف وجهته",
                    "سجل المزامنة",
                    "مشاركة السجل (تشخيص آمن)",
                    "بدائل يدوية",
                    "إرسال المهام إلى مساعدك (واتساب)",
                    "نسخ بيانات المزامنة",
                    "استيراد بيانات مهام (لصق JSON)"
                });
        containsNone(
                drive,
                "صفحة Drive",
                new String[] {
                    "ExternalSyncUi",
                    "TaskBridgeUi",
                    "CustomLanguageStore",
                    "اتصال بـ Google",
                    "اتصال بـ Microsoft",
                    "تصدير إلى ملف",
                    "استيراد حزمة لغة",
                    "حفظ معرّف العميل"
                });

        // ---- صفحتا Google/Microsoft: مزوّد واحد في كل صفحة ----
        String google =
                segment(sync, "private void buildGooglePage", "private void buildMicrosoftPage");
        containsAll(
                google,
                "صفحة Google",
                new String[] {"ExternalSyncUi.buildProvider", "ExternalSyncLogic.PROVIDER_GOOGLE"});
        containsNone(
                google,
                "صفحة Google",
                new String[] {
                    "PROVIDER_MICROSOFT", "TaskBridgeUi",
                    "CustomLanguageStore", "buildDrivePage"
                });
        String microsoft =
                segment(sync, "private void buildMicrosoftPage", "private void buildBridgePage");
        containsAll(
                microsoft,
                "صفحة Microsoft",
                new String[] {
                    "ExternalSyncUi.buildProvider", "ExternalSyncLogic.PROVIDER_MICROSOFT"
                });
        containsNone(
                microsoft,
                "صفحة Microsoft",
                new String[] {
                    "PROVIDER_GOOGLE", "TaskBridgeUi",
                    "CustomLanguageStore", "buildDrivePage"
                });

        // بطاقة مزوّد واحد فقط، وجرد خياراتها كاملاً
        check(count(external, "buildCard(column") == 1, "بطاقة مزوّد واحدة تبنى في الصفحة");
        check(!external.contains("ProviderCard[]"), "لا مصفوفة بطاقتين في صفحة واحدة");
        check(!external.contains("static ExternalSyncUi build("), "لا بناء مزدوج قديم");
        containsAll(
                external,
                "بطاقة المزوّد",
                new String[] {
                    "حفظ معرّف العميل",
                    "خطوات الإعداد في وحدة التحكم",
                    "نسخ قيم الإعداد (بصمة/إعادة توجيه)",
                    "اتجاه المزامنة",
                    "ثنائية",
                    "تنزيل فقط",
                    "رفع فقط",
                    "مزامنة دورية كل ~6 ساعات",
                    "اتصال بـ Google Tasks",
                    "اتصال بـ Microsoft To Do",
                    "مزامنة الآن",
                    "قطع الاتصال وحذف الرموز",
                    "مسح خريطة ربط المعرّفات",
                    "ExternalSyncManager.beginAuth",
                    "ExternalSyncManager.syncAsync",
                    "ExternalSyncManager.disconnectAsync",
                    "ExternalSyncManager.clearMappings",
                    "ExternalSyncManager.setClientId",
                    "ExternalSyncManager.setDirection",
                    "ExternalSyncManager.setPeriodicEnabled",
                    "ExternalSyncManager.statusTextAr"
                });
        check(count(external, "اتصال بـ Google Tasks") == 1, "زر اتصال Google واحد");
        check(count(external, "اتصال بـ Microsoft To Do") == 1, "زر اتصال Microsoft واحد");

        // ---- صفحة الجسر وحده ----
        String bridgePage =
                segment(sync, "private void buildBridgePage", "private void buildDrivePage");
        containsAll(bridgePage, "صفحة الجسر", new String[] {"TaskBridgeUi.build(this, column)"});
        containsNone(
                bridgePage,
                "صفحة الجسر",
                new String[] {"ExternalSyncUi", "CustomLanguageStore", "buildDrivePage"});
        containsAll(
                bridge,
                "الجسر",
                new String[] {
                    "\"JSON\"",
                    "\"CSV\"",
                    "\"Markdown\"",
                    "تصدير إلى ملف",
                    "مشاركة التصدير نصاً",
                    "استيراد من ملف (معاينة أولاً)",
                    "التراجع عن آخر استيراد جسر",
                    "statusView",
                    "TaskBridgeManager.launchExport",
                    "TaskBridgeManager.shareExport",
                    "TaskBridgeManager.launchImport",
                    "TaskBridgeManager.undoLastImportAsync"
                });
        containsNone(
                bridge,
                "الجسر",
                new String[] {
                    "ExternalSyncUi.buildProvider", "CustomLanguageStore",
                    "اختيار ملف موجود", "اتصال بـ"
                });
        check(count(bridge, "تصدير إلى ملف") == 1, "تصدير جسر واحد");
        check(count(bridge, "استيراد من ملف (معاينة أولاً)") == 1, "استيراد جسر واحد");

        // ---- صفحة حزم اللغات وحدها ----
        String languages =
                segment(sync, "private void buildLanguagesPage", "private String packJson");
        containsAll(
                languages,
                "صفحة اللغات",
                new String[] {
                    "languagesSummary()",
                    "تصدير لغة كملف JSON",
                    "استيراد حزمة لغة",
                    "تطبيق",
                    "حفظ كملف",
                    "مشاركة",
                    "حذف",
                    "CustomLanguageStore.list",
                    "LanguagePickerUi.applyChoice",
                    "showExportPackDialog()",
                    "launchImportPack()",
                    "confirmDeletePack(pack)"
                });
        containsNone(
                languages,
                "صفحة اللغات",
                new String[] {
                    "ExternalSyncUi", "TaskBridgeUi", "اختيار ملف موجود",
                    "اتصال بـ", "تصدير إلى ملف", "فك الربط"
                });
        // منطق الحزم المحروس كاملاً في الصفحة نفسها
        containsAll(
                sync,
                "منطق حزم اللغات",
                new String[] {
                    "LanguagePackLogic.exportBuiltInJson",
                    "LanguagePackLogic.exportJson",
                    "LanguagePackLogic.parse",
                    "CustomLanguageStore.save",
                    "CustomLanguageStore.delete",
                    "LanguagePackProvider.AUTHORITY",
                    "REQUEST_PACK_EXPORT",
                    "REQUEST_PACK_IMPORT",
                    "handlePackResult(requestCode, resultCode, data)",
                    "معاينة حزمة اللغة",
                    "اعتماد الحزمة",
                    "حذف لغة مضافة؟"
                });

        // ---- لا تكرار لأزرار قائمة ----
        check(count(sync, "اختيار ملف موجود (الموصى به)") == 1, "اختيار ملف Drive واحد");
        check(count(sync, "إنشاء ملف جديد في Drive") == 1, "إنشاء ملف Drive واحد");
        check(count(sync, "تصدير نسخة احتياطية") == 1, "تصدير نسخة احتياطية واحد في الصفحات");
        check(count(sync, "اختيار ملف النسخ التلقائي") == 1, "وجهة نسخ تلقائي واحدة");
        check(count(sync, "مشاركة السجل (تشخيص آمن)") == 1, "مشاركة سجل واحدة");
        check(count(sync, "نسخ بيانات المزامنة") == 1, "نسخ بيانات مزامنة واحد");
        check(count(sync, "استيراد حزمة لغة") == 1, "استيراد حزمة لغة واحد");

        // ---- رجوع وتمرير واتجاه ----
        containsAll(
                sync,
                "رجوع وتمرير",
                new String[] {
                    "public void onBackPressed()",
                    "cameFromHub",
                    "showPage(PAGE_HUB, false)",
                    "pageScrollY[pageIndex(currentPage)]",
                    "scroll.scrollTo(0, restoreY)",
                    "Gravity.START | Gravity.CENTER_VERTICAL"
                });
        // مزامنة Drive الأمامية لا تنطلق من صفحات أخرى
        check(sync.contains("!PAGE_HUB.equals(currentPage)"), "حارس مزامنة أمامية للصفحات الأخرى");
        // حالة كل صفحة تحدّث دون إعادة بناء (ثبات تمرير)
        containsAll(
                sync,
                "تحديث حالة",
                new String[] {
                    "refreshHubSummaries();", "externalSyncUi.refresh()", "taskBridgeUi.refresh()"
                });

        // ---- ترجمات المفاتيح القائمة بست لغات ----
        // (شرح القائمة الجديد مبلّغ للمنسق كمفتاح مطلوب؛
        // أسماء Google/Microsoft علامات لا تُترجم)
        String[] keys = {
            "الربط والتكاملات الخارجية",
            "حزم اللغات",
            "جسر تطبيقات المهام (JSON/CSV/Markdown)",
            "اللغة الحالية: %s",
            "المزامنة: مربوطة — %s",
            "المزامنة: غير مربوطة بعد",
            "التراجع عن آخر استيراد جسر",
            "لم يحدث بعد",
            "تصدير لغة كملف JSON",
            "استيراد حزمة لغة",
            "تطبيق",
            "حفظ كملف",
            "مشاركة",
            "حذف"
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(!key.equals(I18n.translate(lang, key)), "ترجمة " + lang + " " + key);
            }
        }

        System.out.println("V0631IntegrationPagesTest: " + passed + " فحصاً ناجحاً");
    }
}
