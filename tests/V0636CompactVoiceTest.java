import io.github.asaso.mahami.SoundLogic;
import io.github.asaso.mahami.SpeechInputLogic;
import io.github.asaso.mahami.VoiceSendLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لـ 0.6.36: اختصار شامل بعلامة تعجب (!) صغيرة ملاصقة في التطبيق كله، خلاط لا يظهر فيه
 * إلا صوت مختار/ مستخدم، سهم أخضر بعد التسجيل يرسل النص المفرّغ للذكاء فوراً مع حالة إرسال/تنفيذ،
 * وملخص دفعة نُفّذ/رُفض مع تراجع سريع. منطق نقي وربط مصدري فقط.
 */
public class V0636CompactVoiceTest {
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

    public static void main(String[] args) throws Exception {
        // ---------- الخلاط: المختار/المستخدم فقط ----------
        SoundLogic.Mix mix = SoundLogic.Mix.defaultMix();
        check(mix.mixerVisibleCount() == 0, "خلاط افتراضي بلا قنوات ظاهرة");
        mix.addChannel(SoundLogic.SOUND_RAIN);
        check(
                mix.mixerVisible(SoundLogic.SOUND_RAIN) && mix.mixerVisibleCount() == 1,
                "المختار من المنتقي يظهر");
        mix.setEnabled(SoundLogic.SOUND_RAIN, false);
        check(
                !mix.mixerVisible(SoundLogic.SOUND_RAIN)
                        && mix.isAdded(SoundLogic.SOUND_RAIN)
                        && mix.levelOf(SoundLogic.SOUND_RAIN) > 0,
                "المطفأ يختفي وضبطه محفوظ");
        mix.setEnabled(SoundLogic.SOUND_RAIN, true);
        check(mix.mixerVisible(SoundLogic.SOUND_RAIN), "إعادة الاختيار تُظهره بمستواه");
        mix.setLevel(SoundLogic.SOUND_RAIN, 0);
        check(!mix.mixerVisible(SoundLogic.SOUND_RAIN), "مستوى صفر يخفيه");
        mix.addChannel(SoundLogic.SOUND_CAFE);
        check(
                mix.mixerVisible(SoundLogic.SOUND_CAFE) && mix.levelOf(SoundLogic.SOUND_CAFE) > 0,
                "إضافة بعد صفر بمستوى افتراضي ظاهر");
        check(!mix.mixerVisible(-1) && !mix.mixerVisible(999), "معرّف خارج النطاق لا يظهر");

        String soundUi = source("app/src/io/github/asaso/mahami/SoundUi.java");
        check(
                soundUi.contains("if (!mix.mixerVisible(id)) continue;")
                        && soundUi.contains("mix.mixerVisibleCount() == 0")
                        && soundUi.contains("if (!enabled) continue;"),
                "الخلاط والمحلي: الظاهر المستخدم فقط");
        check(
                soundUi.contains("if (!now) a.rebuildFromSoundUi();")
                        && soundUi.contains("if (now == 0) a.rebuildFromSoundUi();"),
                "الإطفاء/الصفر يخفي الصف فوراً");
        String ambient = source("app/src/io/github/asaso/mahami/AmbientEngine.java");
        check(
                ambient.contains("mix.setLocalEnabled(id, true);"),
                "المحلي الجديد مشغّل فيظهر فوراً");

        // ---------- السهم الأخضر يرسل مباشرة ----------
        check(
                VoiceSendLogic.shouldSendDirectly(SpeechInputLogic.TARGET_ASSISTANT),
                "هدف المساعد إرسال مباشر");
        check(
                !VoiceSendLogic.shouldSendDirectly(SpeechInputLogic.TARGET_TASK)
                        && !VoiceSendLogic.shouldSendDirectly(0)
                        && !VoiceSendLogic.shouldSendDirectly(-1),
                "بقية الحقول مراجعة في الحقل");
        check(
                VoiceSendLogic.SENDING_STATUS_AR.contains("جارٍ الإرسال/التنفيذ"),
                "حالة إرسال/تنفيذ صريحة");

        String base = source("app/src/io/github/asaso/mahami/BaseActivity.java");
        check(
                base.contains("onVoiceTextAccepted(spoken, merge.text)")
                        && base.contains("VoiceSendLogic.shouldSendDirectly(target)"),
                "السهم يمر بخطّاف الإرسال المباشر");
        check(
                base.contains("b.setText(\"!\")") && base.contains("dp(30), dp(30)"),
                "علامة تعجب صغيرة 30dp");
        check(
                base.contains("statusNote(")
                        && base.contains("checkRowWithInfo(")
                        && base.contains("dynamicStatusRow(")
                        && base.contains("infoButtonDynamic("),
                "أدوات اختصار الحالة والخانات والديناميكي");

        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("protected boolean onVoiceTextAccepted")
                        && assistant.contains("VoiceSendLogic.SENDING_STATUS_AR")
                        && assistant.contains("looksLikeActionCommand(prompt)"),
                "المساعد يرسل المفرّغ فوراً بحالة ظاهرة");
        check(
                assistant.contains("showBatchSummary(")
                        && assistant.contains("pendingRejectedCount")
                        && assistant.contains("pendingPreviewTotal")
                        && assistant.contains("تراجع سريع"),
                "ملخص دفعة وتراجع سريع مربوطان");

        // ---------- ملخص الدفعة ----------
        String summary = VoiceSendLogic.batchSummaryAr(3, 5, 2);
        check(
                summary.contains("نُفّذ: 3")
                        && summary.contains("5 مهمة")
                        && summary.contains("رُفض: 2"),
                "ملخص نُفّذ/رُفض بأعداد صريحة");
        String zero = VoiceSendLogic.batchSummaryAr(0, 0, 0);
        check(zero.contains("نُفّذ: 0") && zero.contains("رُفض: 0"), "الصفر ظاهر لا مخفي");
        check(VoiceSendLogic.batchSummaryAr(-1, -2, -3).contains("نُفّذ: 0"), "السالب يُصفَّر");

        // ---------- اختصار شامل ----------
        String[] files = {
            "AppBlockActivity",
            "BlockActivity",
            "OnboardingActivity",
            "OrganizeActivity",
            "AssistantDialogs",
            "SyncActivity",
            "SettingsSectionActivity",
            "CustomSoundUi",
            "ExternalSyncUi",
            "FocusActivity",
            "SoundUi",
            "PermissionsPromptUi",
            "MainActivity"
        };
        int total = 0;
        for (String name : files) {
            String src = source("app/src/io/github/asaso/mahami/" + name + ".java");
            int n = 0;
            for (String needle :
                    new String[] {
                        "infoNote(",
                        "infoButton(",
                        "infoButtonRaw(",
                        "statusNote(",
                        "checkRowWithInfo(",
                        "dynamicStatusRow(",
                        "titleWithInfo("
                    }) {
                int at = 0;
                while ((at = src.indexOf(needle, at)) >= 0) {
                    n++;
                    at += needle.length();
                }
            }
            check(n > 0, "اختصار ! مستخدم في " + name);
            total += n;
        }
        check(total >= 80, "اختصار واسع في التطبيق كله: " + total);

        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\"")
                        && manifest.contains("package=\"io.github.asaso.mahami\""),
                "إصدار 0.6.88/96 بنفس الحزمة");

        System.out.println("V0636CompactVoiceTest: " + passed + " فحصاً ناجحاً");
    }
}
