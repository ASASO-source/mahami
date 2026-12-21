import io.github.asaso.mahami.AiAttachmentLogic;
import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.ChatMessage;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لـ 0.6.38: إرفاق صور وملفات وتصوير للذكاء الاصطناعي — تصنيف وحدود، نص ملف مؤطر
 * كبيانات، وصور base64 في أجسام Gemini وOpenAI-compatible.
 */
public class V0638AiAttachmentsTest {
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
        check(
                AiAttachmentLogic.kindFor("image/png", "x") == AiAttachmentLogic.KIND_IMAGE,
                "صورة بـMIME");
        check(
                AiAttachmentLogic.kindFor("", "photo.JPG") == AiAttachmentLogic.KIND_IMAGE,
                "صورة بامتداد");
        check(
                AiAttachmentLogic.kindFor("application/pdf", "a") == AiAttachmentLogic.KIND_PDF,
                "PDF");
        check(AiAttachmentLogic.kindFor("text/plain", "a") == AiAttachmentLogic.KIND_TEXT, "نصي");
        check(AiAttachmentLogic.kindFor("", "notes.md") == AiAttachmentLogic.KIND_TEXT, "ماركداون");
        check(
                AiAttachmentLogic.kindFor("application/octet-stream", "app.apk") == -1,
                "ثنائي غير مدعوم");

        StringBuilder big = new StringBuilder();
        for (int i = 0; i < AiAttachmentLogic.MAX_TEXT_CHARS + 10; i++) {
            big.append('x');
        }
        check(
                AiAttachmentLogic.clipText(big.toString()).length()
                        == AiAttachmentLogic.MAX_TEXT_CHARS,
                "قصّ نص الملف");

        AiAttachmentLogic.Item text = new AiAttachmentLogic.Item();
        text.name = "notes.txt";
        text.kind = AiAttachmentLogic.KIND_TEXT;
        text.textContent = "محتوى الملف";
        AiAttachmentLogic.Item image = new AiAttachmentLogic.Item();
        image.name = "p.jpg";
        image.kind = AiAttachmentLogic.KIND_IMAGE;
        image.imageBase64.add("QUJD");
        List<AiAttachmentLogic.Item> items = Arrays.asList(text, image);
        String prompt = AiAttachmentLogic.promptWithAttachments("لخّص", items);
        check(
                prompt.contains("محتوى الملف")
                        && prompt.contains("بيانات للقراءة فقط")
                        && prompt.contains("1 صورة"),
                "نص الرسالة يؤطر الملف ويذكر الصورة");
        check(AiAttachmentLogic.namesLine(items).contains("notes.txt"), "سطر أسماء للسجل");
        check(AiAttachmentLogic.allImages(items).size() == 1, "جمع الصور");

        ChatMessage msg = new ChatMessage(null, "meta", "user", prompt, 0);
        msg.aiImages = AiAttachmentLogic.allImages(items);
        List<ChatMessage> history = new ArrayList<>();
        history.add(msg);
        String gemini = AiLogic.buildChatRequestBody("gemini", "gemini-test", "", history, false);
        check(
                gemini.contains("inline_data")
                        && gemini.contains("QUJD")
                        && gemini.contains("image/jpeg"),
                "جسم Gemini بصورة inline_data");
        String openai = AiLogic.buildChatRequestBody("openai", "gpt-test", "", history, false);
        check(
                openai.contains("image_url") && openai.contains("data:image/jpeg;base64,QUJD"),
                "جسم OpenAI بصورة image_url");
        ChatMessage plain = new ChatMessage(null, "meta", "user", "مرحبا", 0);
        List<ChatMessage> plainHistory = new ArrayList<>();
        plainHistory.add(plain);
        String plainBody =
                AiLogic.buildChatRequestBody("openai", "gpt-test", "", plainHistory, false);
        check(
                !plainBody.contains("image_url") && plainBody.contains("\"content\":\"مرحبا\""),
                "بلا مرفقات الجسم نصي كما كان");

        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("showAttachOptions")
                        && assistant.contains("ACTION_IMAGE_CAPTURE")
                        && assistant.contains("ACTION_OPEN_DOCUMENT"),
                "زر إرفاق: معرض وتصوير وملف");
        check(
                assistant.contains("renderAttachmentChips")
                        && assistant.contains("pendingAiAttachments"),
                "رقائق مرفقات قابلة للإزالة");
        String store = source("app/src/io/github/asaso/mahami/AiAttachmentStore.java");
        check(
                store.contains("PdfRenderer") && store.contains("MAX_PDF_PAGES"),
                "PDF صفحات صوراً بحد");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\"")
                        && manifest.contains("io.github.asaso.mahami"),
                "إصدار 0.6.88/96 بنفس الحزمة");

        System.out.println("V0638AiAttachmentsTest: " + passed + " فحصاً ناجحاً");
    }
}
