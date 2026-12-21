import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.InfoNoteLogic;
import io.github.asaso.mahami.SoundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * اختبارات JVM لـ 0.6.35: نمط «عنوان مختصر + أيقونة معلومات ⓘ» بدل الشروح الطويلة الممتدة (إعدادات
 * وصفحاتها الفرعية، ذكاء ومزامنة وربط خارجي، تركيز وخلاط وحظر وصارم، صلاحيات، بطاقات مهام) دون حذف
 * أي شرح أو إعداد، وإصلاح قصّ شارة صح منتقي أصوات التركيز وشبكته وتوحيد مصغراته برمز وقصّ مميز لكل
 * صوت. منطق نقي وربط مصدري فقط.
 */
public class V0635InfoNotePickerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String rel) throws Exception {
        String[] roots = {"", "../", "android-tasks-app/"};
        for (String root : roots) {
            File f = new File(root + rel);
            if (f.isFile()) {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("ملف مصدر مفقود: " + rel);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        int at = 0;
        while ((at = haystack.indexOf(needle, at)) >= 0) {
            n++;
            at += needle.length();
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        // ---------- حدّ الشرح الطويل ----------
        check(!InfoNoteLogic.isLongNote(null), "null ليس طويلاً");
        check(!InfoNoteLogic.isLongNote(""), "فارغ ليس طويلاً");
        check(!InfoNoteLogic.isLongNote("ملخص قصير جداً."), "قصير ليس طويلاً");
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 30; i++) longText.append("شرح ");
        check(InfoNoteLogic.isLongNote(longText.toString()), "نص فوق الحد طويل");
        check(
                InfoNoteLogic.isLongNote("سطر أول طويل نسبياً هنا\nسطر ثانٍ طويل نسبياً\nسطر ثالث"),
                "ثلاثة أسطر شرح طويل");
        check("شرح".equals(InfoNoteLogic.dialogTitle(null)), "عنوان افتراضي شرح");
        check("شرح".equals(InfoNoteLogic.dialogTitle("  ")), "عنوان فارغ يرجع شرح");
        check(
                "المزامنة".equals(InfoNoteLogic.dialogTitle(" المزامنة ")),
                "عنوان معطى يبقى مقصوص الطرفين");

        // ---------- ترجمة «شرح» للغات الست ----------
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String lang : langs) {
            String translated = I18n.translate(lang, "شرح");
            check(
                    translated != null && !translated.isEmpty() && !"شرح".equals(translated),
                    "شرح مترجمة إلى " + lang);
        }

        // ---------- هندسة شارة المنتقي: لا قصّ أبداً ----------
        float[] sizes = {40f, 68f, 96f, 136f, 200f};
        for (float size : sizes) {
            float r = SoundLogic.pickerBadgeRadius(size);
            check(r > 0, "نصف قطر شارة موجب " + size);
            for (boolean rtl : new boolean[] {true, false}) {
                float bx = SoundLogic.pickerBadgeCenterX(size, rtl);
                float by = SoundLogic.pickerBadgeCenterY(size);
                check(
                        bx - r >= 0 && bx + r <= size,
                        "شارة كاملة أفقياً size=" + size + " rtl=" + rtl);
                check(by - r >= 0 && by + r <= size, "شارة كاملة عمودياً size=" + size);
            }
            float circle = SoundLogic.pickerCircleRadius(size);
            check(circle > 0 && circle < size / 2f, "دائرة منكمشة بهامش آمن " + size);
            check(circle + r * 0.62f + 2f <= size / 2f + 0.01f, "هامش الشارة محفوظ " + size);
        }
        check(
                SoundLogic.pickerBadgeRadius(0) == 0 && SoundLogic.pickerCircleRadius(0) == 0,
                "حجم صفر آمن");

        // ---------- مصغرة مميزة لكل صوت ----------
        Set<String> glyphs = new HashSet<>();
        Set<String> crops = new HashSet<>();
        for (int id = 0; id < SoundLogic.SOUND_COUNT; id++) {
            String glyph = SoundLogic.pickerGlyph(id);
            check(glyph != null && !glyph.isEmpty(), "رمز للصوت " + id);
            glyphs.add(glyph);
            float fx = SoundLogic.pickerCropFocusX(id);
            float fy = SoundLogic.pickerCropFocusY(id);
            check(fx >= 0f && fx <= 1f && fy >= 0f && fy <= 1f, "قصّ ضمن النطاق " + id);
            crops.add(fx + "/" + fy);
        }
        check(glyphs.size() == SoundLogic.SOUND_COUNT, "رمز فريد لكل صوت بلا تكرار");
        check(crops.size() == SoundLogic.SOUND_COUNT, "موضع قصّ فريد لكل صوت بلا تكرار");

        // ---------- ربط الواجهة بالمصدر ----------
        String base = source("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(
                base.contains("showInfoDialog")
                        && base.contains("infoButton(")
                        && base.contains("infoNote(")
                        && base.contains("titleWithInfo(")
                        && base.contains("\"!\"")
                        && base.contains("setPositiveButton(t(\"إغلاق\")"),
                "نمط ⓘ المنبثق بزر إغلاق في القاعدة");

        String[] priorityFiles = {
            "SettingsSectionActivity",
            "SyncActivity",
            "AssistantActivity",
            "ExternalSyncUi",
            "TaskBridgeUi",
            "FocusActivity",
            "SoundUi",
            "CustomSoundUi",
            "PermissionsPromptUi",
            "OrganizeActivity"
        };
        int totalInfoNotes = 0;
        for (String name : priorityFiles) {
            String src = source("app/src/io/github/asaso/mahami/" + name + ".java");
            int n =
                    count(src, "infoNote(")
                            + count(src, "infoButton(")
                            + count(src, "titleWithInfo(");
            check(n > 0, "نمط ⓘ مستخدم في " + name);
            totalInfoNotes += n;
        }
        check(totalInfoNotes >= 60, "تحويل واسع للشروح الطويلة: " + totalInfoNotes);

        String main = source("app/src/io/github/asaso/mahami/MainActivity.java");
        check(
                main.contains("InfoNoteLogic.isLongNote(task.notes)")
                        && main.contains("infoButtonRaw("),
                "ملاحظات بطاقة المهمة الطويلة خلف ⓘ");

        String permissions = source("app/src/io/github/asaso/mahami/PermissionsPromptUi.java");
        check(
                permissions.contains("a.infoButton(title, explanation)"),
                "شرح كل صلاحية خلف ⓘ بجانب عنوانها");
        check(
                !permissions.contains("TextView body = a.text(explanation"),
                "لا شرح صلاحية ممتد بعد الآن");

        String soundUi = source("app/src/io/github/asaso/mahami/SoundUi.java");
        check(
                soundUi.contains("pickerBadgeCenterX")
                        && soundUi.contains("pickerCircleRadius")
                        && soundUi.contains("pickerGlyph(soundId)")
                        && soundUi.contains("pickerCropFocusX(soundId)"),
                "شارة ورمز وقصّ المصغرة من المنطق النقي");
        check(
                soundUi.contains("grid.setPadding(0, a.dp(2), 0, a.dp(14))")
                        && soundUi.contains("scroll.setClipToPadding(false)"),
                "حشوة سفلية آمنة لشبكة المنتقي");
        check(
                soundUi.contains("\"مختار\"") && soundUi.contains("\" ✓\""),
                "زر مختار ✓ باقٍ متناسقاً مع الشارة");

        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\"")
                        && manifest.contains("package=\"io.github.asaso.mahami\""),
                "إصدار 0.6.35/44 بنفس الحزمة");

        System.out.println("V0635InfoNotePickerTest: " + passed + " فحصاً ناجحاً");
    }
}
