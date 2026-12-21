import io.github.asaso.mahami.PomodoroLogic;
import io.github.asaso.mahami.SoundLogic;

/**
 * اختبارات JVM لصوت التركيز المولّد (6.6-beta): المزج والمستويات وحفظ/تحليل المزيج والنغمات، توليد
 * العيّنات لكل صوت، نغمات المراحل، ربط الأحداث بالانتقالات، الإيقاف التلقائي، وتركيز الصوت. منطق
 * نقي في SoundLogic (+ ثوابت PomodoroLogic) فقط.
 */
public class V66SoundTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkNear(double actual, double expected, double tolerance, String name) {
        check(
                Math.abs(actual - expected) <= tolerance,
                name + " (actual=" + actual + " expected=" + expected + ")");
    }

    private static SoundLogic.Mix onlySound(int soundId, int level, int master) {
        SoundLogic.Mix mix = new SoundLogic.Mix();
        for (int i = 0; i < SoundLogic.SOUND_COUNT; i++) mix.levels[i] = 0;
        mix.levels[soundId] = level;
        mix.master = master;
        return mix;
    }

    /** RMS وذروة ثوانٍ من المزيج بعد ثانية إحماء للمرشحات والتلاشي. */
    private static double[] rmsAndPeak(SoundLogic.Mix mix, long seed) {
        SoundLogic.Mixer mixer = new SoundLogic.Mixer(44100, seed, mix);
        mixer.setTargetOverall(1.0);
        double sum = 0;
        double peak = 0;
        boolean inRange = true;
        int warm = 44100;
        int total = 44100 * 6;
        for (int i = 0; i < total; i++) {
            double s = mixer.nextSample();
            if (s < -1.0 || s > 1.0) inRange = false;
            if (i >= warm) {
                sum += s * s;
                peak = Math.max(peak, Math.abs(s));
            }
        }
        check(inRange, "كل العيّنات ضمن [-1,1]");
        return new double[] {Math.sqrt(sum / (total - warm)), peak};
    }

    public static void main(String[] args) {
        // ---------- الأصوات والأحداث والاختيارات ----------
        // 0.6.33: أُضيفت تسع قنوات مساعدة بعد الثمانية الأصلية
        check(SoundLogic.SOUND_COUNT == 27, "سبعة عشر صوت خلفية");
        check(SoundLogic.SOUND_NAMES_AR.length == SoundLogic.SOUND_COUNT, "اسم عربي لكل صوت");
        String[] expectedSounds = {
            "مطر", "رياح", "أمواج", "نار هادئة", "مقهى", "ضوضاء بيضاء", "ضوضاء وردية", "ضوضاء بنية"
        };
        for (int i = 0; i < expectedSounds.length; i++) {
            check(expectedSounds[i].equals(SoundLogic.soundNameAr(i)), "اسم الصوت " + i);
        }
        check(SoundLogic.EVENT_COUNT == 4, "أربعة أحداث نغمة");
        check(SoundLogic.CHOICE_COUNT == 7, "كتم واهتزاز وخمس نغمات");
        check(
                SoundLogic.defaultChoiceForEvent(SoundLogic.EVENT_FOCUS_START)
                        == SoundLogic.TONE_RISE,
                "افتراضي بدء التركيز صاعدة");
        check(
                SoundLogic.defaultChoiceForEvent(SoundLogic.EVENT_SHORT_BREAK)
                        == SoundLogic.TONE_SOFT,
                "افتراضي القصيرة هادئة");
        check(
                SoundLogic.defaultChoiceForEvent(SoundLogic.EVENT_LONG_BREAK)
                        == SoundLogic.TONE_BELL,
                "افتراضي الطويلة جرس");
        check(
                SoundLogic.defaultChoiceForEvent(SoundLogic.EVENT_COMPLETE)
                        == SoundLogic.TONE_CHIME,
                "افتراضي الإتمام رنين");

        // ---------- المستويات والمزج ----------
        checkNear(SoundLogic.levelToGain(0), 0, 1e-9, "مستوى صفر صامت");
        checkNear(SoundLogic.levelToGain(100), 1, 1e-9, "مستوى كامل واحد");
        check(
                SoundLogic.levelToGain(50) < 0.5 && SoundLogic.levelToGain(50) > 0.2,
                "منحنى إدراكي تحت الخطي في المنتصف");
        check(SoundLogic.levelToGain(-5) == 0 && SoundLogic.levelToGain(500) == 1, "تقييد المستوى");
        double previous = -1;
        for (int level = 0; level <= 100; level += 5) {
            double gain = SoundLogic.levelToGain(level);
            check(gain > previous, "كسب متزايد عند " + level);
            previous = gain;
        }

        SoundLogic.Mix mix = new SoundLogic.Mix();
        check(
                mix.activeCount() == 0 && mix.isSilent() && mix.addedCount() == 0,
                "الافتراضي خلاط نظيف بلا قناة (0.6.34)");
        mix.levels[SoundLogic.SOUND_RAIN] = 60;
        check(mix.activeCount() == 1 && !mix.isSilent(), "مطر مضاف واحد غير صامت");
        checkNear(mix.normalizationGain(), 1.0, 1e-9, "صوت واحد بلا تخفيف مزج");
        mix.levels[SoundLogic.SOUND_WIND] = 50;
        mix.levels[SoundLogic.SOUND_FIRE] = 50;
        check(mix.activeCount() == 3, "مزج ثلاثة أصوات");
        check(
                mix.normalizationGain() < 0.6 && mix.normalizationGain() > 0.4,
                "تخفيف مزج ثلاثة أصوات");
        check(
                mix.gainFor(SoundLogic.SOUND_RAIN) > mix.gainFor(SoundLogic.SOUND_WIND),
                "مستوى أعلى كسب أعلى داخل المزيج");
        check(mix.gainFor(-1) == 0 && mix.gainFor(99) == 0, "معرّف صوت خارج النطاق صامت");
        SoundLogic.Mix silent = onlySound(SoundLogic.SOUND_RAIN, 0, 70);
        check(silent.isSilent(), "كل المستويات صفر صامت");
        check(
                onlySound(SoundLogic.SOUND_RAIN, 80, 0).isSilent(),
                "مستوى عام صفر صامت رغم صوت مرتفع");

        // ---------- حفظ/تحليل المزيج ----------
        SoundLogic.Mix original = new SoundLogic.Mix();
        original.master = 55;
        original.levels[SoundLogic.SOUND_RAIN] = 70;
        original.levels[SoundLogic.SOUND_WAVES] = 35;
        original.levels[SoundLogic.SOUND_BROWN] = 100;
        String encoded = original.encode();
        check("v1:55:70,0,35,0,0,0,0,100".equals(encoded), "صيغة حفظ المزيج: " + encoded);
        SoundLogic.Mix decoded = SoundLogic.Mix.decode(encoded);
        check(
                decoded.master == 55
                        && decoded.levels[SoundLogic.SOUND_RAIN] == 70
                        && decoded.levels[SoundLogic.SOUND_WAVES] == 35
                        && decoded.levels[SoundLogic.SOUND_BROWN] == 100
                        && decoded.activeCount() == 3,
                "تحليل المزيج يعيد القيم");
        check(SoundLogic.Mix.decode(null).activeCount() == 0, "مزيج null يعيد الافتراضي النظيف");
        check(SoundLogic.Mix.decode("فساد").master == 70, "مزيج فاسد يعيد الافتراضي");
        check(SoundLogic.Mix.decode("v9:1:2").master == 70, "إصدار مزيج مجهول يعيد الافتراضي");
        SoundLogic.Mix clamped = SoundLogic.Mix.decode("v1:250:300,-4,50");
        check(
                clamped.master == 100
                        && clamped.levels[0] == 100
                        && clamped.levels[1] == 0
                        && clamped.levels[2] == 50
                        && clamped.levels[7] == 0,
                "تحليل المزيج يقيّد ويكمل الناقص صفراً");
        SoundLogic.Mix copy = original.copy();
        copy.levels[SoundLogic.SOUND_RAIN] = 1;
        check(original.levels[SoundLogic.SOUND_RAIN] == 70, "نسخ المزيج دفاعي");

        // ---------- حفظ/تحليل اختيارات النغمات ----------
        int[] choices = {
            SoundLogic.TONE_BELL,
            SoundLogic.CHOICE_MUTE,
            SoundLogic.CHOICE_VIBRATE,
            SoundLogic.TONE_DOUBLE
        };
        String encodedChoices = SoundLogic.encodeToneChoices(choices);
        check("v1:2,0,1,5".equals(encodedChoices), "صيغة حفظ النغمات: " + encodedChoices);
        int[] decodedChoices = SoundLogic.decodeToneChoices(encodedChoices);
        for (int i = 0; i < choices.length; i++) {
            check(decodedChoices[i] == choices[i], "تحليل نغمة الحدث " + i);
        }
        int[] defaults = SoundLogic.decodeToneChoices(null);
        for (int i = 0; i < SoundLogic.EVENT_COUNT; i++) {
            check(
                    defaults[i] == SoundLogic.defaultChoiceForEvent(i),
                    "نغمات افتراضية عند غياب الحفظ " + i);
        }
        int[] clampedChoices = SoundLogic.decodeToneChoices("v1:99,-3");
        check(
                clampedChoices[0] == SoundLogic.CHOICE_COUNT - 1
                        && clampedChoices[1] == SoundLogic.CHOICE_MUTE
                        && clampedChoices[2] == SoundLogic.defaultChoiceForEvent(2),
                "تحليل النغمات يقيّد ويكمل الافتراضي");
        check(
                SoundLogic.decodeToneChoices("x")[0] == SoundLogic.defaultChoiceForEvent(0),
                "نغمات فاسدة تعيد الافتراضي");

        // ---------- توليد عيّنات الخلفية ----------
        double[] silence = rmsAndPeak(onlySound(SoundLogic.SOUND_RAIN, 0, 100), 7L);
        check(silence[0] < 0.001 && silence[1] < 0.01, "مزيج صامت يولّد صمتاً");
        // التوليد الإجرائي للثمانية الأصلية فقط؛ قنوات 0.6.33
        // تسجيلات حقيقية بلا بديل مولّد (تُختبر في V0633)
        for (int id = 0; id < 8; id++) {
            double[] stats = rmsAndPeak(onlySound(id, 100, 100), 12345L);
            check(
                    stats[0] > 0.08 && stats[0] < 0.55,
                    "RMS معقول لصوت " + SoundLogic.soundNameAr(id) + " = " + stats[0]);
            check(
                    stats[1] > stats[0] && stats[1] <= 1.0,
                    "ذروة بلا قصّ لصوت " + SoundLogic.soundNameAr(id));
        }
        // مستوى عام أخفض = صوت أخفض فعلاً (استقلال المستويات)
        double[] loud = rmsAndPeak(onlySound(SoundLogic.SOUND_RAIN, 100, 100), 42L);
        double[] quiet = rmsAndPeak(onlySound(SoundLogic.SOUND_RAIN, 100, 40), 42L);
        check(
                quiet[0] < loud[0] * 0.35,
                "المستوى العام يخفض الخلفية: " + quiet[0] + " < " + loud[0]);
        // مزج الكل بأقصى مستوى لا يتشبع بعنف
        SoundLogic.Mix all = new SoundLogic.Mix();
        all.master = 100;
        for (int i = 0; i < SoundLogic.SOUND_COUNT; i++) all.levels[i] = 100;
        double[] allStats = rmsAndPeak(all, 999L);
        check(
                allStats[0] > 0.05 && allStats[0] < 0.45 && allStats[1] <= 1.0,
                "مزج الثمانية بأقصى مستوى مضبوط RMS=" + allStats[0]);
        // حتمية البذرة: نفس البذرة نفس العيّنات (قابلية اختبار)
        SoundLogic.Mixer a =
                new SoundLogic.Mixer(44100, 314L, onlySound(SoundLogic.SOUND_FIRE, 80, 80));
        SoundLogic.Mixer b =
                new SoundLogic.Mixer(44100, 314L, onlySound(SoundLogic.SOUND_FIRE, 80, 80));
        a.setTargetOverall(1);
        b.setTargetOverall(1);
        boolean identical = true;
        for (int i = 0; i < 20000; i++) {
            if (a.nextSample() != b.nextSample()) identical = false;
        }
        check(identical, "مولّد حتمي بنفس البذرة");
        // الوردية/البنية أنعم من البيضاء: ارتباط ذاتي أعلى بفارق عيّنة
        check(
                autocorrelation(SoundLogic.SOUND_PINK)
                        > autocorrelation(SoundLogic.SOUND_WHITE) + 0.2,
                "الوردية أنعم من البيضاء");
        check(
                autocorrelation(SoundLogic.SOUND_BROWN) > autocorrelation(SoundLogic.SOUND_PINK),
                "البنية أنعم من الوردية");
        // التلاشي: هدف صفر يصل لصمت فعلي، وهدف واحد يعود
        SoundLogic.Mixer fade =
                new SoundLogic.Mixer(44100, 5L, onlySound(SoundLogic.SOUND_RAIN, 100, 100));
        fade.setTargetOverall(1);
        for (int i = 0; i < 44100; i++) fade.nextSample();
        check(!fade.isFadedOut(), "أثناء التشغيل ليس متلاشياً");
        fade.setTargetOverall(0);
        double tailPeak = 0;
        for (int i = 0; i < 44100; i++) {
            double s = fade.nextSample();
            if (i > 22050) tailPeak = Math.max(tailPeak, Math.abs(s));
        }
        check(fade.isFadedOut() && tailPeak < 0.02, "تلاشي الإيقاف يصل لصمت بلا طقطقة");
        checkNear(SoundLogic.Mixer.softClip(0), 0, 1e-9, "تشبع ناعم عند صفر");
        check(
                Math.abs(SoundLogic.Mixer.softClip(10)) < 1.0
                        && SoundLogic.Mixer.softClip(0.5) > 0.3,
                "تشبع ناعم يحدّ الذروة ويمرر الصغير");

        // ---------- نغمات المراحل ----------
        check(
                SoundLogic.renderTone(SoundLogic.CHOICE_MUTE, 44100, 100).length == 0,
                "الكتم بلا عيّنات");
        check(
                SoundLogic.renderTone(SoundLogic.CHOICE_VIBRATE, 44100, 100).length == 0,
                "الاهتزاز فقط بلا عيّنات");
        check(SoundLogic.toneDurationMs(SoundLogic.CHOICE_MUTE) == 0, "مدة الكتم صفر");
        for (int choice = SoundLogic.TONE_BELL; choice < SoundLogic.CHOICE_COUNT; choice++) {
            float[] tone = SoundLogic.renderTone(choice, 44100, 100);
            int duration = SoundLogic.toneDurationMs(choice);
            check(
                    duration >= 500 && duration <= 2000,
                    "مدة نغمة معقولة " + SoundLogic.choiceNameAr(choice));
            check(
                    Math.abs(tone.length - duration * 44.1) < 100,
                    "طول عيّنات النغمة يطابق مدتها " + SoundLogic.choiceNameAr(choice));
            double peak = 0;
            boolean toneInRange = true;
            for (float sample : tone) {
                if (sample < -1f || sample > 1f) toneInRange = false;
                peak = Math.max(peak, Math.abs(sample));
            }
            check(toneInRange, "عيّنات النغمة ضمن النطاق");
            check(
                    peak > 0.3 && peak < 0.95,
                    "ذروة نغمة مسموعة بلا قصّ " + SoundLogic.choiceNameAr(choice) + " = " + peak);
            // بداية ونهاية ناعمتان (لا طقطقة)
            check(Math.abs(tone[0]) < 0.05, "بداية نغمة ناعمة");
            check(Math.abs(tone[tone.length - 1]) < 0.08, "نهاية نغمة متلاشية");
        }
        float[] quietTone = SoundLogic.renderTone(SoundLogic.TONE_BELL, 44100, 30);
        float[] loudTone = SoundLogic.renderTone(SoundLogic.TONE_BELL, 44100, 100);
        check(peakOf(quietTone) < peakOf(loudTone) * 0.25, "مستوى النغمة مستقل ويخفضها فعلاً");
        check(
                peakOf(SoundLogic.renderTone(SoundLogic.TONE_BELL, 44100, 0)) == 0,
                "مستوى نغمة صفر صامت");
        // تردد النغمة الهادئة ~659 هرتز بعدّ عبور الصفر
        float[] soft = SoundLogic.renderTone(SoundLogic.TONE_SOFT, 44100, 100);
        int crossings = 0;
        for (int i = 1; i < 22050; i++) {
            if ((soft[i - 1] < 0 && soft[i] >= 0) || (soft[i - 1] > 0 && soft[i] <= 0)) crossings++;
        }
        double estimatedHz = crossings / 2.0 / 0.5;
        check(
                estimatedHz > 580 && estimatedHz < 750,
                "تردد النغمة الهادئة قريب من 659: " + estimatedHz);
        check(
                SoundLogic.vibrationPattern(SoundLogic.EVENT_COMPLETE).length
                        > SoundLogic.vibrationPattern(SoundLogic.EVENT_FOCUS_START).length,
                "اهتزاز الإتمام أطول من بدء التركيز");

        // ---------- فعل التنبيه ----------
        check(
                SoundLogic.alertAction(SoundLogic.CHOICE_MUTE, true, true) == SoundLogic.ALERT_NONE,
                "كتم يعني لا شيء");
        check(
                SoundLogic.alertAction(SoundLogic.CHOICE_VIBRATE, false, false)
                        == SoundLogic.ALERT_VIBRATE,
                "اهتزاز فقط صريح حتى مع إطفاء العام");
        check(
                SoundLogic.alertAction(SoundLogic.TONE_BELL, true, true)
                        == SoundLogic.ALERT_TONE_AND_VIBRATE,
                "نغمة مع اهتزاز عام");
        check(
                SoundLogic.alertAction(SoundLogic.TONE_BELL, true, false) == SoundLogic.ALERT_TONE,
                "نغمة بلا اهتزاز عام");
        check(
                SoundLogic.alertAction(SoundLogic.TONE_BELL, false, true)
                        == SoundLogic.ALERT_VIBRATE,
                "صوت عام مطفأ يحوّل النغمة لاهتزاز");
        check(
                SoundLogic.alertAction(SoundLogic.TONE_BELL, false, false) == SoundLogic.ALERT_NONE,
                "الكل مطفأ يعني صمتاً");
        check(
                SoundLogic.alertPlaysTone(SoundLogic.ALERT_TONE_AND_VIBRATE)
                        && SoundLogic.alertVibrates(SoundLogic.ALERT_TONE_AND_VIBRATE)
                        && !SoundLogic.alertPlaysTone(SoundLogic.ALERT_VIBRATE),
                "تفكيك فعل التنبيه");

        // ---------- ربط الأحداث بالانتقالات ----------
        check(
                SoundLogic.eventForTransition(
                                PomodoroLogic.MODE_POMODORO,
                                PomodoroLogic.PHASE_WORK,
                                PomodoroLogic.PHASE_SHORT_BREAK,
                                false)
                        == SoundLogic.EVENT_SHORT_BREAK,
                "عمل إلى قصيرة ينغّم القصيرة");
        check(
                SoundLogic.eventForTransition(
                                PomodoroLogic.MODE_POMODORO,
                                PomodoroLogic.PHASE_WORK,
                                PomodoroLogic.PHASE_LONG_BREAK,
                                false)
                        == SoundLogic.EVENT_LONG_BREAK,
                "عمل إلى طويلة ينغّم الطويلة");
        check(
                SoundLogic.eventForTransition(
                                PomodoroLogic.MODE_POMODORO,
                                PomodoroLogic.PHASE_SHORT_BREAK,
                                PomodoroLogic.PHASE_WORK,
                                false)
                        == SoundLogic.EVENT_FOCUS_START,
                "استراحة إلى عمل ينغّم بدء التركيز");
        check(
                SoundLogic.eventForTransition(
                                PomodoroLogic.MODE_POMODORO,
                                PomodoroLogic.PHASE_LONG_BREAK,
                                PomodoroLogic.PHASE_WORK,
                                true)
                        == SoundLogic.EVENT_COMPLETE,
                "إتمام الدورة ينغّم الإتمام");
        check(
                SoundLogic.eventForTransition(
                                PomodoroLogic.MODE_FREE,
                                PomodoroLogic.PHASE_WORK,
                                PomodoroLogic.PHASE_WORK,
                                false)
                        == SoundLogic.EVENT_COMPLETE,
                "إتمام المؤقت الحر ينغّم الإتمام");
        check(
                SoundLogic.eventForManualStart(PomodoroLogic.PHASE_WORK, false, false)
                        == SoundLogic.EVENT_FOCUS_START,
                "بدء طازج ينغّم التركيز");
        check(
                SoundLogic.eventForManualStart(PomodoroLogic.PHASE_WORK, true, false) == -1,
                "استئناف بعد إيقاف مؤقت لا ينغّم");
        check(
                SoundLogic.eventForManualStart(PomodoroLogic.PHASE_SHORT_BREAK, false, true) == -1,
                "بدء استراحة منتظرة لا يكرر نغمة الانتقال");
        check(
                SoundLogic.eventForManualStart(PomodoroLogic.PHASE_LONG_BREAK, false, false)
                        == SoundLogic.EVENT_LONG_BREAK,
                "بدء طويلة طازج ينغّم الطويلة");

        // ---------- الإيقاف التلقائي ----------
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_NEVER, false,
                                PomodoroLogic.PHASE_SHORT_BREAK, true)
                        == SoundLogic.AMBIENT_KEEP,
                "بلا إيقاف تلقائي يستمر في الاستراحة");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_BREAK, false,
                                PomodoroLogic.PHASE_SHORT_BREAK, true)
                        == SoundLogic.AMBIENT_PAUSE_FOR_BREAK,
                "إيقاف عند الاستراحة يوقف مؤقتاً");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_BREAK, false,
                                PomodoroLogic.PHASE_WORK, true)
                        == SoundLogic.AMBIENT_RESUME,
                "عودة عمل تلقائية تستأنف بعد الاستراحة");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_BREAK, false,
                                PomodoroLogic.PHASE_WORK, false)
                        == SoundLogic.AMBIENT_KEEP,
                "عمل منتظر لا يستأنف قبل ضغط المستخدم");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_SESSION_END, false,
                                PomodoroLogic.PHASE_SHORT_BREAK, true)
                        == SoundLogic.AMBIENT_KEEP,
                "إيقاف عند انتهاء الجلسة فقط يستمر في الاستراحة");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_SESSION_END, true,
                                PomodoroLogic.PHASE_WORK, false)
                        == SoundLogic.AMBIENT_STOP,
                "انتهاء الجلسة يوقف كلياً");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_AT_BREAK, true,
                                PomodoroLogic.PHASE_WORK, false)
                        == SoundLogic.AMBIENT_STOP,
                "إيقاف الاستراحة يوقف كلياً عند انتهاء الجلسة أيضاً");
        check(
                SoundLogic.ambientActionOnTransition(
                                SoundLogic.AUTO_STOP_NEVER, true,
                                PomodoroLogic.PHASE_WORK, false)
                        == SoundLogic.AMBIENT_KEEP,
                "بلا إيقاف تلقائي يستمر بعد الجلسة");
        check(
                !SoundLogic.stopAmbientOnManualSessionEnd(SoundLogic.AUTO_STOP_NEVER)
                        && SoundLogic.stopAmbientOnManualSessionEnd(SoundLogic.AUTO_STOP_AT_BREAK),
                "إنهاء يدوي يوقف فقط مع إيقاف تلقائي مفعّل");
        check(
                SoundLogic.clampAutoStop(99) == SoundLogic.AUTO_STOP_AT_SESSION_END
                        && SoundLogic.clampAutoStop(-1) == SoundLogic.AUTO_STOP_NEVER,
                "تقييد وضع الإيقاف التلقائي");

        // ---------- تركيز الصوت ----------
        check(
                SoundLogic.focusAction(SoundLogic.FOCUS_LOSS_TRANSIENT, true)
                        == SoundLogic.FOCUS_ACTION_PAUSE_RESUMABLE,
                "مقاطعة عابرة إيقاف قابل للاستئناف");
        check(
                SoundLogic.focusAction(SoundLogic.FOCUS_LOSS_TRANSIENT_CAN_DUCK, true)
                        == SoundLogic.FOCUS_ACTION_DUCK,
                "طلب خفض يخفض لا يوقف");
        check(
                SoundLogic.focusAction(SoundLogic.FOCUS_LOSS, true)
                        == SoundLogic.FOCUS_ACTION_PAUSE_MANUAL,
                "فقدان كامل إيقاف دون استئناف تلقائي");
        check(
                SoundLogic.focusAction(SoundLogic.FOCUS_GAIN, false)
                        == SoundLogic.FOCUS_ACTION_RESTORE,
                "عودة التركيز تستعيد");
        check(
                SoundLogic.focusAction(SoundLogic.FOCUS_LOSS, false)
                        == SoundLogic.FOCUS_ACTION_NONE,
                "فقدان أثناء توقف لا فعل");
        check(
                SoundLogic.focusAction(12345, true) == SoundLogic.FOCUS_ACTION_NONE,
                "تغيّر مجهول لا فعل");

        System.out.println("V66SoundTest: نجح " + passed + " فحصاً");
    }

    private static double peakOf(float[] samples) {
        double peak = 0;
        for (float sample : samples) peak = Math.max(peak, Math.abs(sample));
        return peak;
    }

    /** ارتباط ذاتي بفارق عيّنة واحدة: الأعلى أنعم/أخفض تردداً. */
    private static double autocorrelation(int soundId) {
        SoundLogic.Mixer mixer = new SoundLogic.Mixer(44100, 2718L, onlySound(soundId, 100, 100));
        mixer.setTargetOverall(1);
        double previous = 0;
        double numerator = 0;
        double denominator = 0;
        int total = 44100 * 4;
        for (int i = 0; i < total; i++) {
            double s = mixer.nextSample();
            if (i > 44100) {
                numerator += s * previous;
                denominator += s * s;
            }
            previous = s;
        }
        return denominator == 0 ? 0 : numerator / denominator;
    }
}
