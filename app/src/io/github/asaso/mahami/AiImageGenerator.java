package io.github.asaso.mahami;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * توليد صورة حقيقية عبر مزوّد المستخدم (0.6.39): Gemini بنموذج صور (inlineData) وOpenAI بنقطة
 * images/generations. يُستدعى من خيط خلفي فقط، والمفتاح في الترويسة فقط. عند أي فشل يعيد null فيرسم
 * التطبيق مشهد Canvas طبيعياً بدل لون مجرد.
 */
public final class AiImageGenerator {

    private AiImageGenerator() {}

    public static Bitmap generate(String provider, String apiKey, String prompt) {
        if (provider == null
                || apiKey == null
                || apiKey.trim().isEmpty()
                || prompt == null
                || prompt.trim().isEmpty()) {
            return null;
        }
        try {
            if (AiLogic.PROVIDER_GEMINI.equals(provider)) {
                return gemini(apiKey.trim(), prompt.trim());
            }
            if (AiLogic.PROVIDER_OPENAI.equals(provider)) {
                return openAi(apiKey.trim(), prompt.trim());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Bitmap gemini(String key, String prompt) throws Exception {
        // Nano Banana هو الاسم الشائع لـ
        // gemini-2.5-flash-image؛ نجرب الأحدث فالأقدم.
        String[] models = {
            "gemini-3-pro-image-preview",
            "gemini-2.5-flash-image",
            "gemini-2.0-flash-preview-image-generation"
        };
        for (String model : models) {
            String url =
                    "https://generativelanguage.googleapis.com"
                            + "/v1beta/models/"
                            + model
                            + ":generateContent";
            String body =
                    "{\"contents\":[{\"parts\":[{\"text\":"
                            + SyncJson.quote(prompt + " Vertical phone wallpaper, no text.")
                            + "}]}],\"generationConfig\":"
                            + "{\"responseModalities\":[\"IMAGE\"]}}";
            String response = post(url, body, "x-goog-api-key", key);
            Bitmap bitmap = bitmapFromGemini(response);
            if (bitmap != null) return bitmap;
        }
        return null;
    }

    private static Bitmap bitmapFromGemini(String response) {
        Object parsed = parseJson(response);
        String data = findInlineData(parsed);
        return data == null ? null : decodeBase64(data);
    }

    @SuppressWarnings("unchecked")
    private static String findInlineData(Object node) {
        if (node instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) node;
            Object inline = map.get("inlineData");
            if (inline == null) inline = map.get("inline_data");
            if (inline instanceof Map) {
                Object data = ((Map<String, Object>) inline).get("data");
                if (data instanceof String) return (String) data;
            }
            for (Object value : map.values()) {
                String found = findInlineData(value);
                if (found != null) return found;
            }
        } else if (node instanceof List) {
            for (Object value : (List<Object>) node) {
                String found = findInlineData(value);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Bitmap openAi(String key, String prompt) throws Exception {
        String body =
                "{\"model\":\"gpt-image-1\",\"prompt\":"
                        + SyncJson.quote(prompt + " Vertical phone wallpaper, no text.")
                        + ",\"size\":\"1024x1536\"}";
        String response =
                post(
                        "https://api.openai.com/v1/images/generations",
                        body,
                        "Authorization",
                        "Bearer " + key);
        Object parsed = parseJson(response);
        String data = findB64Json(parsed);
        return data == null ? null : decodeBase64(data);
    }

    @SuppressWarnings("unchecked")
    private static String findB64Json(Object node) {
        if (node instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) node;
            Object data = map.get("b64_json");
            if (data instanceof String) return (String) data;
            for (Object value : map.values()) {
                String found = findB64Json(value);
                if (found != null) return found;
            }
        } else if (node instanceof List) {
            for (Object value : (List<Object>) node) {
                String found = findB64Json(value);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Object parseJson(String text) {
        if (text == null) return null;
        try {
            return new AgentJson.JsonParser(text).parse();
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap decodeBase64(String data) {
        try {
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    private static String post(String url, String body, String header, String value)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(120000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty(header, value);
            OutputStream out = conn.getOutputStream();
            out.write(body.getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.close();
            int status = conn.getResponseCode();
            InputStream in =
                    status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in == null) return null;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(chunk)) > 0) {
                total += read;
                if (total > 24L * 1024 * 1024) return null;
                buffer.write(chunk, 0, read);
            }
            in.close();
            if (status < 200 || status >= 300) return null;
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }
}
