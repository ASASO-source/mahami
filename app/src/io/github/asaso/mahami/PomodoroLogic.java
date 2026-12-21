package io.github.asaso.mahami;

/**
 * منطق بومودورو الخالص (بلا اعتماد على أندرويد) حتى يُختبر على JVM: انتقالات المراحل، المدد، والبدء
 * التلقائي.
 */
public final class PomodoroLogic {

    public static final int MODE_POMODORO = 0;
    public static final int MODE_FREE = 1;

    public static final int PHASE_WORK = 0;
    public static final int PHASE_SHORT_BREAK = 1;
    public static final int PHASE_LONG_BREAK = 2;

    private PomodoroLogic() {}

    public static final class Settings {
        public int workMinutes = 25;
        public int shortBreakMinutes = 5;
        public int longBreakMinutes = 15;
        public int roundsBeforeLong = 4;
        public boolean autoStartBreak = true;
        public boolean autoStartWork = false;

        public Settings copy() {
            Settings s = new Settings();
            s.workMinutes = workMinutes;
            s.shortBreakMinutes = shortBreakMinutes;
            s.longBreakMinutes = longBreakMinutes;
            s.roundsBeforeLong = roundsBeforeLong;
            s.autoStartBreak = autoStartBreak;
            s.autoStartWork = autoStartWork;
            return s;
        }

        /** تقييد القيم لحدود آمنة مهما أدخل المستخدم. */
        public Settings sanitized() {
            Settings s = copy();
            s.workMinutes = clamp(s.workMinutes, 1, 480);
            s.shortBreakMinutes = clamp(s.shortBreakMinutes, 1, 120);
            s.longBreakMinutes = clamp(s.longBreakMinutes, 1, 240);
            s.roundsBeforeLong = clamp(s.roundsBeforeLong, 1, 12);
            return s;
        }
    }

    public static final class Transition {
        public int nextPhase;

        /** جولات العمل المكتملة في الدورة الحالية بعد الانتقال. */
        public int completedWorkRounds;

        public boolean autoStart;

        /** انتهت دورة كاملة (استراحة طويلة) وتبدأ دورة جديدة. */
        public boolean cycleCompleted;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static int durationMinutes(int phase, Settings settings) {
        Settings s = settings.sanitized();
        if (phase == PHASE_SHORT_BREAK) return s.shortBreakMinutes;
        if (phase == PHASE_LONG_BREAK) return s.longBreakMinutes;
        return s.workMinutes;
    }

    public static String phaseLabel(int phase) {
        if (phase == PHASE_SHORT_BREAK) return "استراحة قصيرة";
        if (phase == PHASE_LONG_BREAK) return "استراحة طويلة";
        return "تركيز";
    }

    public static boolean isBreak(int phase) {
        return phase == PHASE_SHORT_BREAK || phase == PHASE_LONG_BREAK;
    }

    /**
     * الانتقال بعد انتهاء مرحلة.
     *
     * @param finishedPhase المرحلة التي انتهت للتو
     * @param completedWorkRounds جولات العمل المكتملة في الدورة، بعد احتساب المرحلة المنتهية إن
     *     كانت عملاً
     */
    public static Transition afterPhase(
            int finishedPhase, int completedWorkRounds, Settings settings) {
        Settings s = settings.sanitized();
        Transition t = new Transition();
        if (finishedPhase == PHASE_WORK) {
            int done = Math.max(1, completedWorkRounds);
            t.completedWorkRounds = done;
            t.nextPhase = done >= s.roundsBeforeLong ? PHASE_LONG_BREAK : PHASE_SHORT_BREAK;
            t.autoStart = s.autoStartBreak;
            t.cycleCompleted = false;
        } else if (finishedPhase == PHASE_SHORT_BREAK) {
            t.completedWorkRounds = Math.max(0, completedWorkRounds);
            t.nextPhase = PHASE_WORK;
            t.autoStart = s.autoStartWork;
            t.cycleCompleted = false;
        } else { // استراحة طويلة: دورة جديدة
            t.completedWorkRounds = 0;
            t.nextPhase = PHASE_WORK;
            t.autoStart = s.autoStartWork;
            t.cycleCompleted = true;
        }
        return t;
    }

    /**
     * أقصى عدد مراحل يُلحق تلقائياً عند العودة بعد غياب طويل (دورة كاملة + مرحلة)، حتى لا تُحتسب
     * ساعات تركيز لم تحدث إن تُرك الهاتف والمؤقّت يعمل بالبدء التلقائي الكامل.
     */
    public static int maxCatchUpPhases(Settings settings) {
        return settings.sanitized().roundsBeforeLong * 2 + 1;
    }

    /** هل يُفعَّل «عدم الإزعاج» الآن؟ أثناء مرحلة عمل جارية فقط وبطلب المستخدم. */
    public static boolean dndShouldBeOn(boolean dndEnabled, int phase, boolean running) {
        return dndEnabled && running && phase == PHASE_WORK;
    }
}
