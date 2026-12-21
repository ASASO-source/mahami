import io.github.asaso.mahami.ExternalSyncLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;
import io.github.asaso.mahami.TaskBridgeLogic;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM للمزامنة الخارجية والجسر (6.12-beta): PKCE وروابط OAuth، تحليل استجابات
 * Google/Microsoft، قرارات التعارض بالأحدث، خريطة المعرّفات، وJSON/CSV/Markdown ذهاباً وإياباً مع
 * معاينة/دمج/تراجع ورفض الملفات الخطيرة/الضخمة.
 *
 * <p>حدود صريحة: لا شبكة ولا حسابات حقيقية هنا؛ التفويض وREST الفعليان يحتاجان معرّف عميل المستخدم
 * وجهازاً للتحقق النهائي.
 */
public class V612ExternalSyncBridgeTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(Object actual, Object expected, String name) {
        check(
                expected == null ? actual == null : expected.equals(actual),
                name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testPkce();
        testAuthUrlsAndRedirects();
        testClientIdValidation();
        testTokenAndErrorParsing();
        testGoogleParsingAndBody();
        testMicrosoftParsingAndBody();
        testConflictDecisions();
        testMappingsRoundTrip();
        testApplyRemotePreservesLocalOnly();
        testBridgeJson();
        testBridgeCsvRoundTrip();
        testBridgeMarkdownRoundTrip();
        testBridgeMergePreviewUndo();
        testDangerousAndHuge();
        System.out.println("V612ExternalSyncBridgeTest: " + passed + " فحصاً ناجحاً");
    }

    // ================= PKCE وOAuth =================

    private static void testPkce() {
        // متجه RFC 7636 الملحق B المعروف
        checkEq(
                ExternalSyncLogic.challengeS256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
                "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "تحدي S256 يطابق متجه RFC 7636");
        SecureRandom random = new SecureRandom();
        String verifier = ExternalSyncLogic.generateVerifier(random);
        checkEq(verifier.length(), 43, "طول verifier الأدنى");
        check(ExternalSyncLogic.isValidVerifier(verifier), "verifier مولّد صالح");
        check(!ExternalSyncLogic.isValidVerifier("قصير"), "verifier قصير مرفوض");
        check(
                !ExternalSyncLogic.isValidVerifier(verifier.substring(0, 42) + "+"),
                "verifier بحرف غير مسموح مرفوض");
        String state = ExternalSyncLogic.generateState(random);
        check(state.length() >= 32, "state طويل بما يكفي");
        check(ExternalSyncLogic.constantTimeEquals(state, state), "state متطابق");
        check(!ExternalSyncLogic.constantTimeEquals(state, state + "x"), "state مختلف مرفوض");
        check(!ExternalSyncLogic.constantTimeEquals(state, null), "state غائب مرفوض");
    }

    private static void testAuthUrlsAndRedirects() {
        String googleUrl =
                ExternalSyncLogic.buildAuthUrl(
                        ExternalSyncLogic.PROVIDER_GOOGLE,
                        "123456789012-abcdef.apps.googleusercontent.com",
                        ExternalSyncLogic.GOOGLE_REDIRECT_URI,
                        "state123",
                        "challenge456");
        check(
                googleUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"),
                "رابط تفويض Google رسمي");
        check(googleUrl.contains("response_type=code"), "Google code flow");
        check(googleUrl.contains("code_challenge_method=S256"), "Google PKCE S256");
        check(googleUrl.contains("code_challenge=challenge456"), "Google challenge حاضر");
        check(googleUrl.contains("access_type=offline"), "Google offline لرمز تحديث");
        check(googleUrl.contains("prompt=consent"), "Google consent");
        check(
                googleUrl.contains("scope=https%3A%2F%2Fwww.googleapis.com" + "%2Fauth%2Ftasks"),
                "نطاق Google مهام فقط");
        check(!googleUrl.contains("drive"), "لا نطاق Drive في تفويض Google");
        check(
                googleUrl.contains("redirect_uri=io.github.asaso.mahami%3A" + "%2Foauth2redirect"),
                "إعادة توجيه Google بالمخطط المخصص");

        String msRedirect = ExternalSyncLogic.microsoftRedirectUri("ab+cd/ef=");
        checkEq(
                msRedirect,
                "msauth://io.github.asaso.mahami/ab%2Bcd%2Fef%3D",
                "إعادة توجيه Microsoft مرمّزة مئوياً كـ Azure");
        String msUrl =
                ExternalSyncLogic.buildAuthUrl(
                        ExternalSyncLogic.PROVIDER_MICROSOFT,
                        "00000000-0000-0000-0000-000000000001",
                        msRedirect,
                        "state123",
                        "challenge456");
        check(
                msUrl.startsWith(
                        "https://login.microsoftonline.com/common/" + "oauth2/v2.0/authorize?"),
                "رابط تفويض Microsoft رسمي");
        check(
                msUrl.contains("scope=Tasks.ReadWrite+offline_access"),
                "نطاقا Microsoft مهام + تحديث فقط");
        check(!msUrl.contains("User.Read"), "لا نطاق ملف شخصي زائد");
        check(msUrl.contains("code_challenge_method=S256"), "Microsoft PKCE S256");

        Map<String, String> params =
                ExternalSyncLogic.parseRedirectParams(
                        "io.github.asaso.mahami:/oauth2redirect?code=abc%2F123"
                                + "&state=xyz&scope=tasks");
        checkEq(params.get("code"), "abc/123", "تحليل code من العودة");
        checkEq(params.get("state"), "xyz", "تحليل state من العودة");
        Map<String, String> error =
                ExternalSyncLogic.parseRedirectParams(
                        "msauth://io.github.asaso.mahami/hash?error=access_denied"
                                + "&error_description=User+cancelled&state=s");
        checkEq(error.get("error"), "access_denied", "تحليل خطأ العودة");
        check(
                ExternalSyncLogic.isOurRedirect(
                        ExternalSyncLogic.PROVIDER_GOOGLE,
                        "io.github.asaso.mahami:/oauth2redirect?code=x"),
                "عودة Google تُعرَف");
        check(
                !ExternalSyncLogic.isOurRedirect(
                        ExternalSyncLogic.PROVIDER_GOOGLE, "com.evil.app:/oauth2redirect?code=x"),
                "عودة غريبة لا تُقبل لـ Google");
        check(
                ExternalSyncLogic.isOurRedirect(
                        ExternalSyncLogic.PROVIDER_MICROSOFT,
                        "msauth://io.github.asaso.mahami/abc?code=x"),
                "عودة Microsoft تُعرَف");

        String form =
                ExternalSyncLogic.buildTokenForm(
                        ExternalSyncLogic.PROVIDER_GOOGLE,
                        "cid",
                        ExternalSyncLogic.GOOGLE_REDIRECT_URI,
                        "code1",
                        "verifier1",
                        null);
        check(form.contains("grant_type=authorization_code"), "نموذج تبادل الرمز");
        check(form.contains("code_verifier=verifier1"), "verifier في تبادل الرمز");
        String refreshForm =
                ExternalSyncLogic.buildTokenForm(
                        ExternalSyncLogic.PROVIDER_MICROSOFT, "cid", null, null, null, "refresh1");
        check(
                refreshForm.contains("grant_type=refresh_token")
                        && refreshForm.contains("refresh_token=refresh1")
                        && refreshForm.contains("scope=Tasks.ReadWrite"),
                "نموذج تحديث Microsoft");
    }

    private static void testClientIdValidation() {
        check(
                ExternalSyncLogic.clientIdErrorAr(ExternalSyncLogic.PROVIDER_GOOGLE, "") != null,
                "معرّف فارغ = غير مفعّلة");
        check(
                ExternalSyncLogic.clientIdErrorAr(
                                ExternalSyncLogic.PROVIDER_GOOGLE,
                                "123456789012-abcdef.apps.googleusercontent.com")
                        == null,
                "معرّف Google سليم الشكل");
        check(
                ExternalSyncLogic.clientIdErrorAr(
                                ExternalSyncLogic.PROVIDER_GOOGLE, "GOCSPX-secretvalue")
                        != null,
                "سر عميل ملصوق مرفوض");
        check(
                ExternalSyncLogic.clientIdErrorAr(
                                ExternalSyncLogic.PROVIDER_MICROSOFT,
                                "00000000-0000-0000-0000-000000000001")
                        == null,
                "معرّف Microsoft GUID سليم");
        check(
                ExternalSyncLogic.clientIdErrorAr(
                                ExternalSyncLogic.PROVIDER_MICROSOFT, "not-a-guid")
                        != null,
                "معرّف Microsoft غير GUID مرفوض");
    }

    private static void testTokenAndErrorParsing() {
        ExternalSyncLogic.TokenSet tokens =
                ExternalSyncLogic.parseTokenResponse(
                        "{\"access_token\":\"at\",\"refresh_token\""
                                + ":\"rt\",\"expires_in\":3599,\"scope\":\"tasks\"}");
        check(tokens.ok(), "رمز وصول مقروء");
        checkEq(tokens.refreshToken, "rt", "رمز تحديث مقروء");
        checkEq(tokens.expiresInSeconds, 3599L, "انتهاء الرمز مقروء");
        ExternalSyncLogic.TokenSet error =
                ExternalSyncLogic.parseTokenResponse(
                        "{\"error\":\"invalid_grant\"," + "\"error_description\":\"revoked\"}");
        check(!error.ok(), "خطأ رمز لا يُعد نجاحاً");
        checkEq(error.error, "invalid_grant", "نوع خطأ الرمز");
        String apiError =
                ExternalSyncLogic.apiErrorAr(
                        ExternalSyncLogic.PROVIDER_GOOGLE,
                        403,
                        "{\"error\":{\"code\":403,\"message\":"
                                + "\"Tasks API has not been used\"}}");
        check(apiError.contains("403") && apiError.contains("Tasks API"), "رسالة خطأ API مفهومة");
        boolean threw = false;
        try {
            ExternalSyncLogic.parseJson("{\"a\":[1,2,}");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "JSON تالف يرمي لا يبتلع");
    }

    // ================= Google / Microsoft =================

    private static Task sampleTask() {
        Task t = new Task();
        t.uuid = "uuid-1";
        t.title = "مهمة تجريبية";
        t.notes = "ملاحظات\nسطر ثانٍ";
        t.priority = 2;
        t.dueDate = "2026-12-20";
        t.done = false;
        t.createdAt = 1000;
        t.updatedAt = 2000;
        t.category = "شغل";
        t.tags = "عاجل,بيت";
        t.project = "مشروع";
        t.recurrence = "none";
        t.subtasks = new ArrayList<>();
        return t;
    }

    private static void testGoogleParsingAndBody() {
        ExternalSyncLogic.ListPage lists =
                ExternalSyncLogic.parseGoogleLists(
                        "{\"items\":[{\"id\":\"L1\",\"title\":\"مهامي\"},"
                                + "{\"id\":\"L2\",\"title\":\"عمل\"}],"
                                + "\"nextPageToken\":\"tok\"}");
        checkEq(lists.lists.size(), 2, "قوائم Google");
        checkEq(lists.nextPageToken, "tok", "تصفح Google");
        check(lists.lists.get(0).isDefault, "أول قائمة Google افتراضية");

        ExternalSyncLogic.TaskPage page =
                ExternalSyncLogic.parseGoogleTasks(
                        "{\"items\":[{\"id\":\"T1\",\"title\":\"شراء\","
                                + "\"notes\":\"حليب\",\"status\":\"completed\","
                                + "\"due\":\"2026-12-20T00:00:00.000Z\","
                                + "\"completed\":\"2026-12-18T10:00:00.000Z\","
                                + "\"updated\":\"2026-12-18T10:00:00.000Z\"},"
                                + "{\"id\":\"T2\",\"title\":\"محذوفة\","
                                + "\"status\":\"needsAction\",\"deleted\":true,"
                                + "\"updated\":\"2026-12-18T11:00:00.000Z\"}]}",
                        "L1",
                        "مهامي");
        checkEq(page.tasks.size(), 2, "مهام Google");
        ExternalSyncLogic.RemoteTask first = page.tasks.get(0);
        check(first.done, "حالة إكمال Google");
        checkEq(first.dueDate, "2026-12-20", "استحقاق Google تاريخ فقط");
        check(first.completedAt > 0 && first.updatedAt > 0, "طوابع Google");
        checkEq(first.priority, -1, "Google بلا أولوية");
        check(page.tasks.get(1).deleted, "tombstone Google");

        String body = ExternalSyncLogic.buildGoogleTaskJson(sampleTask());
        Map<String, Object> parsed = ExternalSyncLogic.asMap(ExternalSyncLogic.parseJson(body));
        checkEq(ExternalSyncLogic.str(parsed, "title"), "مهمة تجريبية", "جسم Google عنوان");
        checkEq(ExternalSyncLogic.str(parsed, "status"), "needsAction", "جسم Google حالة");
        checkEq(
                ExternalSyncLogic.str(parsed, "due"),
                "2026-12-20T00:00:00.000Z",
                "جسم Google استحقاق");
        check(
                parsed.containsKey("completed") && parsed.get("completed") == null,
                "جسم Google يمسح الإكمال عند إعادة الفتح");
    }

    private static void testMicrosoftParsingAndBody() {
        ExternalSyncLogic.ListPage lists =
                ExternalSyncLogic.parseMicrosoftLists(
                        "{\"value\":[{\"id\":\"A\","
                                + "\"displayName\":\"Tasks\","
                                + "\"wellknownListName\":\"defaultList\"},"
                                + "{\"id\":\"B\",\"displayName\":\"عمل\"}],"
                                + "\"@odata.nextLink\":"
                                + "\"https://graph.microsoft.com/v1.0/next\"}");
        checkEq(lists.lists.size(), 2, "قوائم Microsoft");
        check(lists.lists.get(0).isDefault, "قائمة Microsoft الافتراضية");
        check(lists.nextLink != null, "تصفح Microsoft");

        ExternalSyncLogic.TaskPage page =
                ExternalSyncLogic.parseMicrosoftTasks(
                        "{\"value\":[{\"id\":\"M1\","
                                + "\"title\":\"تقرير\",\"status\":\"notStarted\","
                                + "\"importance\":\"high\","
                                + "\"body\":{\"contentType\":\"html\","
                                + "\"content\":\"<p>سطر<br>ثانٍ &amp; أكثر</p>\"},"
                                + "\"dueDateTime\":{\"dateTime\":"
                                + "\"2026-12-21T00:00:00.0000000\","
                                + "\"timeZone\":\"Asia/Aden\"},"
                                + "\"categories\":[\"عاجل\",\"بيت\"],"
                                + "\"isReminderOn\":true,"
                                + "\"reminderDateTime\":{\"dateTime\":"
                                + "\"2026-12-21T09:00:00.0000000\","
                                + "\"timeZone\":\"UTC\"},"
                                + "\"createdDateTime\":\"2026-12-01T00:00:00Z\","
                                + "\"lastModifiedDateTime\":"
                                + "\"2026-12-18T08:30:00Z\"}]}",
                        "A",
                        "Tasks");
        ExternalSyncLogic.RemoteTask task = page.tasks.get(0);
        checkEq(task.priority, 2, "أهمية Microsoft عالية");
        checkEq(task.dueDate, "2026-12-21", "استحقاق Microsoft");
        checkEq(task.tags, "عاجل,بيت", "تصنيفات Microsoft وسوماً");
        check(
                task.notes.contains("سطر")
                        && task.notes.contains("& أكثر")
                        && !task.notes.contains("<p>"),
                "ملاحظات HTML تُنقّى نصاً");
        check(task.hasReminder && task.reminderAt > 0, "تذكير Microsoft");
        check(task.updatedAt > task.createdAt, "طوابع Microsoft");

        Task local = sampleTask();
        local.reminderAt = 1766000000000L;
        String body = ExternalSyncLogic.buildMicrosoftTaskJson(local, "Asia/Aden");
        Map<String, Object> parsed = ExternalSyncLogic.asMap(ExternalSyncLogic.parseJson(body));
        checkEq(ExternalSyncLogic.str(parsed, "importance"), "high", "جسم Microsoft أهمية");
        checkEq(ExternalSyncLogic.str(parsed, "status"), "notStarted", "جسم Microsoft حالة");
        Map<String, Object> due = ExternalSyncLogic.asMap(parsed.get("dueDateTime"));
        checkEq(
                ExternalSyncLogic.str(due, "timeZone"),
                "Asia/Aden",
                "جسم Microsoft منطقة الاستحقاق");
        check(ExternalSyncLogic.bool(parsed, "isReminderOn"), "جسم Microsoft تذكير مفعّل");
        List<Object> categories = ExternalSyncLogic.asList(parsed.get("categories"));
        checkEq(categories.size(), 2, "جسم Microsoft وسوم");
    }

    private static void testConflictDecisions() {
        int two = ExternalSyncLogic.DIR_TWO_WAY;
        checkEq(
                ExternalSyncLogic.decide(two, false, false, 100, false, false, 100).action,
                ExternalSyncLogic.ACTION_NONE,
                "لا تغيّر = لا عمل");
        checkEq(
                ExternalSyncLogic.decide(two, false, true, 200, false, false, 100).action,
                ExternalSyncLogic.ACTION_PUSH,
                "تغيّر محلي = رفع");
        checkEq(
                ExternalSyncLogic.decide(two, false, false, 100, false, true, 200).action,
                ExternalSyncLogic.ACTION_PULL,
                "تغيّر خارجي = تنزيل");
        ExternalSyncLogic.Decision conflictRemote =
                ExternalSyncLogic.decide(two, false, true, 200, false, true, 300);
        check(
                conflictRemote.action == ExternalSyncLogic.ACTION_PULL && conflictRemote.conflict,
                "تعارض: الخارجي الأحدث يفوز ويُبلَّغ");
        ExternalSyncLogic.Decision conflictLocal =
                ExternalSyncLogic.decide(two, false, true, 400, false, true, 300);
        check(
                conflictLocal.action == ExternalSyncLogic.ACTION_PUSH && conflictLocal.conflict,
                "تعارض: المحلي الأحدث يفوز ويُبلَّغ");
        checkEq(
                ExternalSyncLogic.decide(
                                ExternalSyncLogic.DIR_PULL_ONLY, false, true, 400, false, true, 300)
                        .action,
                ExternalSyncLogic.ACTION_PULL,
                "تنزيل فقط لا يرفع أبداً");
        checkEq(
                ExternalSyncLogic.decide(
                                ExternalSyncLogic.DIR_PUSH_ONLY, false, true, 200, false, true, 300)
                        .action,
                ExternalSyncLogic.ACTION_PUSH,
                "رفع فقط لا ينزّل أبداً");
        checkEq(
                ExternalSyncLogic.decide(two, true, true, 500, false, false, 100).action,
                ExternalSyncLogic.ACTION_DELETE_REMOTE,
                "حذف محلي ينتشر خارجياً");
        checkEq(
                ExternalSyncLogic.decide(two, true, true, 100, false, true, 500).action,
                ExternalSyncLogic.ACTION_PULL,
                "تعديل خارجي أحدث يُحيي المحذوفة محلياً");
        checkEq(
                ExternalSyncLogic.decide(two, false, false, 100, true, false, 500).action,
                ExternalSyncLogic.ACTION_DELETE_LOCAL,
                "حذف خارجي ينتشر محلياً");
        checkEq(
                ExternalSyncLogic.decide(two, false, true, 900, true, false, 500).action,
                ExternalSyncLogic.ACTION_RECREATE_REMOTE,
                "تعديل محلي أحدث من حذف خارجي يعيد الإنشاء");
        checkEq(
                ExternalSyncLogic.decide(two, true, true, 100, true, false, 100).action,
                ExternalSyncLogic.ACTION_DROP_MAPPING,
                "محذوفة من الطرفين: يسقط الربط");
        check(ExternalSyncLogic.massAbsenceSuspect(10, 6), "غياب جماعي مشتبه");
        check(!ExternalSyncLogic.massAbsenceSuspect(10, 3), "غياب قليل طبيعي");
        check(!ExternalSyncLogic.massAbsenceSuspect(4, 4), "غياب صغير العدد لا يفعّل الحارس");
    }

    private static void testMappingsRoundTrip() {
        ExternalSyncLogic.Mapping mapping =
                new ExternalSyncLogic.Mapping("uuid|with\ttabs", "list/id=", "remote+id=");
        mapping.baseLocalUpdatedAt = 111;
        mapping.baseRemoteUpdatedAt = 222;
        mapping.baseLocalHash = "abc";
        mapping.baseRemoteHash = "def";
        String encoded = ExternalSyncLogic.encodeMappings(Arrays.asList(mapping));
        List<ExternalSyncLogic.Mapping> decoded = ExternalSyncLogic.decodeMappings(encoded);
        checkEq(decoded.size(), 1, "خريطة واحدة ذهاب/إياب");
        checkEq(decoded.get(0).uuid, "uuid|with\ttabs", "معرّف محلي بفواصل ينجو الترميز");
        checkEq(decoded.get(0).remoteId, "remote+id=", "معرّف خارجي برموز ينجو الترميز");
        checkEq(decoded.get(0).baseRemoteUpdatedAt, 222L, "طابع الخريطة");
        check(ExternalSyncLogic.decodeMappings("").isEmpty(), "خريطة فارغة");
        check(ExternalSyncLogic.decodeMappings("سطر تالف").isEmpty(), "سطر خريطة تالف يُتخطى");
    }

    private static void testApplyRemotePreservesLocalOnly() {
        Task local = sampleTask();
        local.subtasks.add(new Task.Subtask("s1", "خطوة", false));
        local.focusMinutes = 45;
        ExternalSyncLogic.RemoteTask remote = new ExternalSyncLogic.RemoteTask();
        remote.title = "عنوان خارجي";
        remote.notes = "ملاحظات خارجية";
        remote.done = true;
        remote.dueDate = "2027-01-01";
        remote.priority = -1; // Google
        remote.listTitle = "قائمة";
        remote.updatedAt = 9999;
        ExternalSyncLogic.applyRemoteToLocal(ExternalSyncLogic.PROVIDER_GOOGLE, remote, local);
        checkEq(local.title, "عنوان خارجي", "تطبيق خارجي: عنوان");
        checkEq(local.priority, 2, "أولوية محلية تبقى مع Google");
        checkEq(local.category, "شغل", "تصنيف محلي لا يُستبدل باسم قائمة");
        checkEq(local.subtasks.size(), 1, "خطوات محلية تبقى");
        checkEq(local.focusMinutes, 45, "دقائق تركيز تبقى");
        checkEq(local.updatedAt, 9999L, "طابع خارجي يصبح المحلي");
    }

    // ================= الجسر =================

    private static List<Task> bridgeTasks() {
        Task a = sampleTask();
        a.uuid = "bridge-a";
        a.subtasks.add(new Task.Subtask("sub-1", "خطوة أولى", true));
        Task b = new Task();
        b.uuid = "bridge-b";
        b.title = "=صيغة خطيرة, مع \"اقتباس\"";
        b.notes = "ملاحظة, بفاصلة\nوسطر";
        b.priority = 0;
        b.done = true;
        b.completedAt = 3000;
        b.createdAt = 1500;
        b.updatedAt = 3500;
        b.category = "";
        b.tags = "وسم";
        b.project = "";
        b.recurrence = "none";
        b.subtasks = new ArrayList<>();
        return new ArrayList<>(Arrays.asList(a, b));
    }

    private static void testBridgeJson() {
        long now = 100000;
        String mahamiJson = SyncJson.exportJson(bridgeTasks(), now);
        TaskBridgeLogic.ImportData data =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_JSON, mahamiJson, now);
        checkEq(data.tasks.size(), 2, "JSON مهامي ذهاب/إياب");
        check(data.hasExplicitTimestamps, "JSON مهامي بطوابع صريحة");
        checkEq(data.tasks.get(0).subtasks.size(), 1, "خطوات JSON مهامي تبقى");

        String generic =
                "[{\"name\":\"من تطبيق آخر\","
                        + "\"description\":\"شرح\",\"due\":\"2026-12-25\","
                        + "\"status\":\"completed\",\"importance\":\"high\","
                        + "\"labels\":[\"بيت\",\"عاجل\"]},"
                        + "{\"title\":\"بلا تاريخ\",\"priority\":4}]";
        TaskBridgeLogic.ImportData genericData =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_JSON, generic, now);
        checkEq(genericData.tasks.size(), 2, "JSON عام مصفوفة");
        check(genericData.tasks.get(0).done, "JSON عام حالة إكمال");
        checkEq(genericData.tasks.get(0).priority, 2, "JSON عام أهمية");
        checkEq(genericData.tasks.get(0).tags, "بيت,عاجل", "JSON عام وسوم");
        checkEq(genericData.tasks.get(1).priority, 2, "أولوية Todoist 4 = عالية");
        // إعادة استيراد الملف نفسه: معرّفات حتمية لا تتغير
        TaskBridgeLogic.ImportData again =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_JSON, generic, now + 5000);
        checkEq(
                again.tasks.get(0).uuid,
                genericData.tasks.get(0).uuid,
                "معرّف حتمي ثابت عند إعادة الاستيراد");
    }

    private static void testBridgeCsvRoundTrip() {
        long now = 100000;
        String csv = TaskBridgeLogic.exportCsv(bridgeTasks());
        check(csv.contains("'=صيغة خطيرة"), "حقن صيغة CSV يُحيَّد ببادئة");
        TaskBridgeLogic.ImportData data =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_CSV, csv, now);
        checkEq(data.tasks.size(), 2, "CSV ذهاب/إياب عدد");
        Task first = data.tasks.get(0);
        checkEq(first.uuid, "bridge-a", "CSV معرّف يبقى");
        checkEq(first.title, "مهمة تجريبية", "CSV عنوان");
        checkEq(first.dueDate, "2026-12-20", "CSV استحقاق");
        checkEq(first.priority, 2, "CSV أولوية");
        Task second = data.tasks.get(1);
        checkEq(second.title, "=صيغة خطيرة, مع \"اقتباس\"", "CSV عنوان خطر يعود كما كان بلا تنفيذ");
        check(
                second.notes.contains("بفاصلة") && second.notes.contains("وسطر"),
                "CSV ملاحظات متعددة الأسطر بفاصلة");
        check(second.done, "CSV إكمال");

        String foreign =
                "Task;Due;Status\nشراء خبز;25/12/2026;completed\n" + "اتصال;2026-12-26;open\n";
        TaskBridgeLogic.ImportData foreignData =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_CSV, foreign, now);
        checkEq(foreignData.tasks.size(), 2, "CSV أجنبي بفاصلة منقوطة");
        checkEq(foreignData.tasks.get(0).dueDate, "2026-12-25", "تاريخ dd/MM/yyyy يُطبَّع");
        check(foreignData.tasks.get(0).done, "حالة CSV أجنبي");
    }

    private static void testBridgeMarkdownRoundTrip() {
        long now = 100000;
        String md = TaskBridgeLogic.exportMarkdown(bridgeTasks(), now);
        check(md.contains("- [ ] مهمة تجريبية 📅 2026-12-20 ⏫"), "Markdown سطر مهمة مقروء");
        check(md.contains("- [x]"), "Markdown مكتملة بعلامة");
        check(md.contains("  - [x] خطوة أولى"), "Markdown خطوة فرعية");
        TaskBridgeLogic.ImportData data =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_MARKDOWN, md, now);
        checkEq(data.tasks.size(), 2, "Markdown ذهاب/إياب عدد");
        Task first = data.tasks.get(0);
        checkEq(first.uuid, "bridge-a", "Markdown معرّف من التعليق الوصفي");
        checkEq(first.dueDate, "2026-12-20", "Markdown استحقاق");
        checkEq(first.priority, 2, "Markdown أولوية");
        checkEq(first.category, "شغل", "Markdown تصنيف من التعليق");
        checkEq(first.subtasks.size(), 1, "Markdown خطوات تعود");
        check(first.notes.contains("ملاحظات"), "Markdown ملاحظات مندرجة");
        check(data.tasks.get(1).done, "Markdown إكمال يعود");

        String obsidian =
                "# قائمة\n- [ ] مهمة أوبسيديان 📅 2027-01-05 "
                        + "⏫ #شغل #عاجل\n- [x] منجزة ✅ 2026-12-01\n"
                        + "- مهمة بلا مربع\n";
        TaskBridgeLogic.ImportData obs =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_MARKDOWN, obsidian, now);
        checkEq(obs.tasks.size(), 3, "Markdown أجنبي عدد");
        checkEq(obs.tasks.get(0).dueDate, "2027-01-05", "استحقاق Obsidian");
        checkEq(obs.tasks.get(0).priority, 2, "أولوية Obsidian");
        check(obs.tasks.get(0).tags.contains("شغل"), "وسوم Obsidian");
        check(obs.tasks.get(1).done, "إكمال Obsidian");
    }

    private static void testBridgeMergePreviewUndo() {
        long now = 100000;
        Task localExisting = sampleTask();
        localExisting.uuid = "keep-1";
        localExisting.updatedAt = 5000;
        Task localOnly = sampleTask();
        localOnly.uuid = "local-only";
        localOnly.title = "محلية فقط";
        List<Task> local = new ArrayList<>(Arrays.asList(localExisting, localOnly));

        // وارد بلا طوابع: لا يطغى على تعديل محلي، يضيف الجديد
        String csv =
                "title,notes,due_date,completed\n"
                        + "مهمة تجريبية,ملاحظة واردة,2026-12-20,false\n"
                        + "جديدة كلياً,,2027-02-01,false\n";
        TaskBridgeLogic.ImportData data =
                TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_CSV, csv, now);
        // طابق العنوان الحتمي للمحلية يدوياً كما لو حمل الملف معرّفها
        data.tasks.get(0).uuid = "keep-1";
        TaskBridgeLogic.MergeOutcome outcome = TaskBridgeLogic.mergeBridge(local, data, now);
        checkEq(outcome.preview.added, 1, "معاينة: جديدة واحدة");
        checkEq(outcome.preview.localOnlyKept, 1, "معاينة: محلية فقط تبقى (لا حذف صامت)");
        Task mergedExisting = find(outcome.merged, "keep-1");
        checkEq(
                mergedExisting.notes,
                localExisting.notes,
                "وارد بلا طابع لا يطغى على ملاحظات محلية");
        check(find(outcome.merged, "local-only") != null, "محلية غير واردة لم تُحذف");

        // وارد بطابع أحدث يفوز + tombstone أحدث يحذف ناعماً بمعاينة
        Task newer = sampleTask();
        newer.uuid = "keep-1";
        newer.title = "عنوان أحدث";
        newer.updatedAt = 9000;
        Task tombstone = sampleTask();
        tombstone.uuid = "local-only";
        tombstone.deleted = true;
        tombstone.updatedAt = 9000;
        TaskBridgeLogic.ImportData explicit = new TaskBridgeLogic.ImportData();
        explicit.tasks.addAll(Arrays.asList(newer, tombstone));
        explicit.hasExplicitTimestamps = true;
        explicit.sourceLabel = "JSON بصيغة «مهامي»";
        TaskBridgeLogic.MergeOutcome outcome2 = TaskBridgeLogic.mergeBridge(local, explicit, now);
        checkEq(find(outcome2.merged, "keep-1").title, "عنوان أحدث", "وارد أحدث يفوز");
        check(find(outcome2.merged, "local-only").deleted, "tombstone أحدث يحذف ناعماً");
        checkEq(outcome2.preview.incomingDeleted, 1, "معاينة تُظهر الحذف الوارد صراحة");
        checkEq(outcome2.undoSnapshots.size(), 2, "لقطات تراجع للمعدّلة والمحذوفة");

        // خطة التراجع ذهاب/إياب
        String planJson = TaskBridgeLogic.encodeUndoPlan(outcome, now);
        TaskBridgeLogic.UndoPlan plan = TaskBridgeLogic.decodeUndoPlan(planJson, now);
        checkEq(plan.addedUuids.size(), 1, "خطة تراجع: مضافة");
        checkEq(plan.at, now, "خطة تراجع: طابع");

        String previewText = TaskBridgeLogic.previewTextAr(data, outcome.preview);
        check(previewText.contains("لا حذف صامت"), "نص المعاينة يصرّح بعدم الحذف الصامت");
        check(previewText.contains("التراجع"), "نص المعاينة يذكر التراجع");
    }

    private static Task find(List<Task> tasks, String uuid) {
        for (Task t : tasks) if (uuid.equals(t.uuid)) return t;
        return null;
    }

    private static void testDangerousAndHuge() {
        check(TaskBridgeLogic.contentErrorAr(new byte[0]) != null, "ملف فارغ مرفوض");
        check(
                TaskBridgeLogic.contentErrorAr(new byte[] {'P', 'K', 3, 4, 1, 2}) != null,
                "ZIP مرفوض");
        check(
                TaskBridgeLogic.contentErrorAr("%PDF-1.7".getBytes(StandardCharsets.UTF_8)) != null,
                "PDF مرفوض");
        check(
                TaskBridgeLogic.contentErrorAr(new byte[] {'a', 0, 'b'}) != null,
                "ثنائي ببايت صفري مرفوض");
        byte[] huge = new byte[TaskBridgeLogic.MAX_IMPORT_BYTES + 1];
        Arrays.fill(huge, (byte) 'a');
        check(TaskBridgeLogic.contentErrorAr(huge) != null, "ملف ضخم مرفوض");
        check(
                TaskBridgeLogic.contentErrorAr("- [ ] مهمة".getBytes(StandardCharsets.UTF_8))
                        == null,
                "نص سليم مقبول");

        boolean threw = false;
        try {
            TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_CSV, "title\n\"غير مغلق", 1000);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "CSV باقتباس غير مغلق مرفوض");

        threw = false;
        try {
            StringBuilder many = new StringBuilder("title\n");
            for (int i = 0; i <= TaskBridgeLogic.MAX_IMPORT_TASKS; i++) {
                many.append("مهمة ").append(i).append('\n');
            }
            TaskBridgeLogic.parseImport(TaskBridgeLogic.FORMAT_CSV, many.toString(), 1000);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "عدد مهام فوق السقف مرفوض");

        // رموز تحكم في العناوين تُنقّى لا تُمرَّر
        TaskBridgeLogic.ImportData data =
                TaskBridgeLogic.parseImport(
                        TaskBridgeLogic.FORMAT_MARKDOWN, "- [ ] عنوان\u0007به جرس\u001b[31m", 1000);
        check(
                !data.tasks.get(0).title.contains("\u0007")
                        && !data.tasks.get(0).title.contains("\u001b"),
                "رموز تحكم واردة تُزال");
    }
}
