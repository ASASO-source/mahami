import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.BlockLogic;
import io.github.asaso.mahami.PomodoroLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** اختبارات JVM لمنطق 3.0: بومودورو + ذكاء اصطناعي + حظر (انظر README). */
public class V3LogicTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task task(String title, int priority, String due, boolean done) {
        Task t = new Task();
        t.uuid = "u-" + title;
        t.title = title;
        t.notes = "ملاحظة سرية لا يجب أن تخرج";
        t.priority = priority;
        t.dueDate = due;
        t.done = done;
        t.createdAt = 1000;
        t.updatedAt = 2000;
        return t;
    }

    public static void main(String[] args) {
        pomodoroTests();
        aiTests();
        blockTests();
        System.out.println("\nنجحت كل اختبارات 3.0: " + passed);
    }

    private static void pomodoroTests() {
        PomodoroLogic.Settings s = new PomodoroLogic.Settings();
        check(
                s.workMinutes == 25
                        && s.shortBreakMinutes == 5
                        && s.longBreakMinutes == 15
                        && s.roundsBeforeLong == 4,
                "pomo defaults 25/5/15/4");
        check(
                PomodoroLogic.durationMinutes(PomodoroLogic.PHASE_WORK, s) == 25,
                "pomo work duration");
        check(
                PomodoroLogic.durationMinutes(PomodoroLogic.PHASE_SHORT_BREAK, s) == 5,
                "pomo short duration");
        check(
                PomodoroLogic.durationMinutes(PomodoroLogic.PHASE_LONG_BREAK, s) == 15,
                "pomo long duration");

        // عمل -> قصيرة (جولات 1..3)، عمل رابع -> طويلة
        for (int round = 1; round <= 3; round++) {
            PomodoroLogic.Transition t =
                    PomodoroLogic.afterPhase(PomodoroLogic.PHASE_WORK, round, s);
            check(
                    t.nextPhase == PomodoroLogic.PHASE_SHORT_BREAK
                            && t.completedWorkRounds == round
                            && t.autoStart,
                    "work " + round + " -> short break auto");
        }
        PomodoroLogic.Transition t4 = PomodoroLogic.afterPhase(PomodoroLogic.PHASE_WORK, 4, s);
        check(t4.nextPhase == PomodoroLogic.PHASE_LONG_BREAK, "work 4 -> long break");

        // قصيرة -> عمل (لا بدء تلقائي افتراضياً)، طويلة -> عمل ودورة جديدة
        PomodoroLogic.Transition ts =
                PomodoroLogic.afterPhase(PomodoroLogic.PHASE_SHORT_BREAK, 2, s);
        check(
                ts.nextPhase == PomodoroLogic.PHASE_WORK
                        && !ts.autoStart
                        && ts.completedWorkRounds == 2
                        && !ts.cycleCompleted,
                "short -> work waits");
        PomodoroLogic.Transition tl =
                PomodoroLogic.afterPhase(PomodoroLogic.PHASE_LONG_BREAK, 4, s);
        check(
                tl.nextPhase == PomodoroLogic.PHASE_WORK
                        && tl.completedWorkRounds == 0
                        && tl.cycleCompleted,
                "long -> work, cycle reset");

        // بدء تلقائي كامل
        PomodoroLogic.Settings auto = s.copy();
        auto.autoStartWork = true;
        check(
                PomodoroLogic.afterPhase(PomodoroLogic.PHASE_SHORT_BREAK, 1, auto).autoStart,
                "auto work when enabled");
        PomodoroLogic.Settings manual = s.copy();
        manual.autoStartBreak = false;
        check(
                !PomodoroLogic.afterPhase(PomodoroLogic.PHASE_WORK, 1, manual).autoStart,
                "manual break waits");

        // دورة كاملة متسلسلة: محاكاة انتقالات الغياب
        int phase = PomodoroLogic.PHASE_WORK;
        int rounds = 0;
        List<Integer> sequence = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            if (phase == PomodoroLogic.PHASE_WORK) rounds++;
            PomodoroLogic.Transition t = PomodoroLogic.afterPhase(phase, rounds, auto);
            rounds = t.completedWorkRounds;
            phase = t.nextPhase;
            sequence.add(phase);
        }
        int[] expected = {
            PomodoroLogic.PHASE_SHORT_BREAK, PomodoroLogic.PHASE_WORK,
            PomodoroLogic.PHASE_SHORT_BREAK, PomodoroLogic.PHASE_WORK,
            PomodoroLogic.PHASE_SHORT_BREAK, PomodoroLogic.PHASE_WORK,
            PomodoroLogic.PHASE_LONG_BREAK, PomodoroLogic.PHASE_WORK
        };
        boolean seqOk = sequence.size() == expected.length;
        for (int i = 0; seqOk && i < expected.length; i++) {
            seqOk = sequence.get(i) == expected[i];
        }
        check(seqOk, "full cycle sequence work/short x3/long/work");
        check(rounds == 0, "rounds reset after long break in sequence");
        check(PomodoroLogic.maxCatchUpPhases(s) == 9, "catch-up cap = cycle+1");

        // تقييد الإعدادات الشاذة
        PomodoroLogic.Settings weird = new PomodoroLogic.Settings();
        weird.workMinutes = 0;
        weird.roundsBeforeLong = 99;
        PomodoroLogic.Settings clean = weird.sanitized();
        check(clean.workMinutes == 1 && clean.roundsBeforeLong == 12, "settings sanitized");

        // عدم الإزعاج: عمل جارٍ فقط
        check(
                PomodoroLogic.dndShouldBeOn(true, PomodoroLogic.PHASE_WORK, true),
                "dnd on during work");
        check(
                !PomodoroLogic.dndShouldBeOn(true, PomodoroLogic.PHASE_SHORT_BREAK, true),
                "dnd off during break");
        check(
                !PomodoroLogic.dndShouldBeOn(true, PomodoroLogic.PHASE_WORK, false),
                "dnd off when paused");
        check(
                !PomodoroLogic.dndShouldBeOn(false, PomodoroLogic.PHASE_WORK, true),
                "dnd off when disabled");
    }

    private static void aiTests() {
        // نقاط النهاية والمفاتيح لا تظهر في الروابط
        check(
                AiLogic.endpoint(AiLogic.PROVIDER_META, "muse-spark-1.3")
                        .equals("https://api.meta.ai/v1/chat/completions"),
                "meta endpoint");
        check(
                AiLogic.endpoint(AiLogic.PROVIDER_OPENAI, "gpt-5-mini")
                        .equals("https://api.openai.com/v1/chat/completions"),
                "openai endpoint");
        String geminiUrl = AiLogic.endpoint(AiLogic.PROVIDER_GEMINI, "gemini-2.5-flash");
        check(
                geminiUrl.equals(
                        "https://generativelanguage.googleapis.com/v1beta/models/"
                                + "gemini-2.5-flash:generateContent"),
                "gemini endpoint");
        check(!geminiUrl.contains("key="), "gemini key not in URL");
        check(
                "muse-ember-1.1".equals(AiLogic.defaultModel(AiLogic.PROVIDER_META)),
                "meta default model");
        check(
                !AiLogic.needsApiKey(AiLogic.PROVIDER_ASSISTANT_SYNC)
                        && AiLogic.needsApiKey(AiLogic.PROVIDER_GEMINI),
                "key requirements");

        // أجسام الطلبات
        String metaBody =
                AiLogic.buildRequestBody(
                        AiLogic.PROVIDER_META, "muse-spark-1.3", "نظام", "مرحبا \"بك\"");
        check(
                metaBody.contains("\"model\":\"muse-spark-1.3\"")
                        && metaBody.contains("\"role\":\"system\"")
                        && metaBody.contains("مرحبا \\\"بك\\\""),
                "meta/openai body escapes");
        String geminiBody =
                AiLogic.buildRequestBody(
                        AiLogic.PROVIDER_GEMINI, "gemini-2.5-flash", "نظام", "سؤال");
        check(
                geminiBody.contains("\"systemInstruction\"")
                        && geminiBody.contains("\"contents\"")
                        && geminiBody.contains("\"text\":\"سؤال\""),
                "gemini body");

        // تحليل ردود المزوّدين الثلاثة
        String openAiLike =
                "{\"choices\":[{\"message\":{\"role\":\"assistant\","
                        + "\"content\":\"خطتك لليوم جاهزة\"}}]}";
        check(
                "خطتك لليوم جاهزة"
                        .equals(AiLogic.parseResponseText(AiLogic.PROVIDER_META, openAiLike)),
                "meta response parse");
        check(
                "خطتك لليوم جاهزة"
                        .equals(AiLogic.parseResponseText(AiLogic.PROVIDER_OPENAI, openAiLike)),
                "openai response parse");
        String gemini =
                "{\"candidates\":[{\"content\":{\"parts\":"
                        + "[{\"text\":\"أولاً \"},{\"text\":\"ثانياً\"}]}}]}";
        check(
                "أولاً ثانياً".equals(AiLogic.parseResponseText(AiLogic.PROVIDER_GEMINI, gemini)),
                "gemini response parse parts");
        boolean emptyThrew = false;
        try {
            AiLogic.parseResponseText(AiLogic.PROVIDER_OPENAI, "{\"choices\":[]}");
        } catch (IllegalArgumentException e) {
            emptyThrew = true;
        }
        check(emptyThrew, "empty response rejected");

        // أخطاء عربية بلا تسريب مفتاح
        String fakeKey = "sk-SECRETKEY123456";
        String err401 =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        401,
                        "{\"error\":{\"message\":\"Incorrect API key provided\"}}");
        check(err401.contains("المفتاح") && !err401.contains(fakeKey), "401 arabic, no key");
        check(
                AiLogic.errorMessage(AiLogic.PROVIDER_GEMINI, 429, "{}")
                        .contains("حدّ الطبقة المجانية"),
                "429 arabic");
        check(
                AiLogic.errorMessage(AiLogic.PROVIDER_META, 404, "{}").contains("muse-ember-1.1"),
                "404 suggests default model");
        check(
                AiLogic.errorMessage(AiLogic.PROVIDER_OPENAI, 500, "not json")
                        .contains("غير متاحة"),
                "500 arabic, raw body hidden");

        // سياق المهام: بلا ملاحظات
        List<Task> tasks = new ArrayList<>();
        tasks.add(task("مراجعة البريد", 2, "2026-12-20", false));
        tasks.add(task("رياضة", 0, null, true));
        String context = AiLogic.buildTasksContext(tasks);
        check(
                context.contains("مراجعة البريد")
                        && context.contains("عالية")
                        && context.contains("2026-12-20")
                        && context.contains("مكتملة"),
                "context fields");
        check(!context.contains("ملاحظة سرية"), "context excludes notes");

        // استخراج مهام من رد ملوث (شرح + أسوار كود)
        String polluted =
                "إليك الخطة:\n```json\n{\"tasks\":["
                        + "{\"title\":\"كتابة التقرير\",\"notes\":\"صفحة واحدة\",\"priority\":2,"
                        + "\"due_date\":\"2026-12-21\"},"
                        + "{\"title\":\"اتصال بالعميل\",\"priority\":\"منخفضة\",\"due_date\":null},"
                        + "{\"title\":\"\",\"priority\":1},"
                        + "\"مهمة نصية بسيطة\""
                        + "]}\n```\nبالتوفيق!";
        List<Task> proposed = AiLogic.parseProposedTasks(polluted, 123456L);
        check(proposed.size() == 3, "proposed tasks count (empty title skipped)");
        check(
                proposed.get(0).priority == 2 && "2026-12-21".equals(proposed.get(0).dueDate),
                "proposed priority/due");
        check(
                proposed.get(1).priority == 0 && proposed.get(1).dueDate == null,
                "proposed arabic priority");
        check("مهمة نصية بسيطة".equals(proposed.get(2).title), "proposed string task");

        // قائمة مباشرة دون غلاف
        List<Task> bare =
                AiLogic.parseProposedTasks(
                        "[{\"title\":\"مهمة\",\"priority\":5,\"due_date\":\"غداً\"}]", 1L);
        check(
                bare.size() == 1 && bare.get(0).priority == 2 && bare.get(0).dueDate == null,
                "bare array, clamped priority, bad date dropped");

        boolean noTasksThrew = false;
        try {
            AiLogic.parseProposedTasks("لا توجد مهام هنا، مجرد نص.", 1L);
        } catch (IllegalArgumentException e) {
            noTasksThrew = true;
        }
        check(noTasksThrew, "no tasks in reply rejected");

        // المفاتيح لا تدخل JSON المزامنة أبداً
        String exported = SyncJson.exportJson(tasks, 999L);
        check(
                !exported.contains(fakeKey)
                        && !exported.toLowerCase().contains("api_key")
                        && !exported.toLowerCase().contains("apikey"),
                "sync json has no api keys");
    }

    private static void blockTests() {
        Set<String> blocked = new HashSet<>();
        blocked.add("com.instagram.android");
        blocked.add("com.whatsapp");
        String own = "io.github.asaso.mahami";

        check(
                BlockLogic.shouldBlock(
                        "com.instagram.android", blocked, true, true, own, 0, 100000),
                "block: chosen app during work");
        check(
                !BlockLogic.shouldBlock(
                        "com.instagram.android", blocked, true, false, own, 0, 100000),
                "no block during break/pause");
        check(
                !BlockLogic.shouldBlock(
                        "com.instagram.android", blocked, false, true, own, 0, 100000),
                "no block when disabled");
        check(
                !BlockLogic.shouldBlock("com.example.other", blocked, true, true, own, 0, 100000),
                "no block for unchosen app");
        check(
                !BlockLogic.shouldBlock(own, blocked, true, true, own, 0, 100000),
                "never block own app");
        check(
                !BlockLogic.shouldBlock(
                        "com.android.settings", blocked, true, true, own, 0, 100000),
                "never block settings (emergency exit)");
        check(
                !BlockLogic.shouldBlock(
                        "com.android.systemui", blocked, true, true, own, 0, 100000),
                "never block systemui");
        check(
                !BlockLogic.shouldBlock(
                        "com.google.android.dialer", blocked, true, true, own, 0, 100000),
                "never block dialer");
        check(
                !BlockLogic.shouldBlock(
                        "com.instagram.android", blocked, true, true, own, 100000, 100500),
                "throttle repeat launches");
        check(
                BlockLogic.shouldBlock(
                        "com.instagram.android", blocked, true, true, own, 100000, 102000),
                "block again after throttle");
        check(
                BlockLogic.isSocialApp("com.whatsapp")
                        && "واتساب".equals(BlockLogic.socialLabel("com.whatsapp")),
                "social quick-pick labels");
        check(BlockLogic.isNeverBlocked(null, own), "null package never blocked");
    }
}
