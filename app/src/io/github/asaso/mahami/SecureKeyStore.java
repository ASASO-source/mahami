package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * تخزين مفاتيح API ورموز OAuth مشفرة محلياً بـ Android Keystore (AES-256-GCM، واسم المزوّد بيانات
 * مصادقة إضافية AAD فلا يُبدَّل نص مشفر بين مزوّدين). المفاتيح لا تغادر الجهاز إلا إلى مزوّدها عند
 * الطلب، ولا تدخل JSON المزامنة ولا النسخ الاحتياطي (allowBackup=false). النصوص القديمة بلا AAD
 * تُقرأ بتوافق رجعي وتُعاد كتابتها بـ AAD عند أول حفظ تالٍ.
 */
public final class SecureKeyStore {

    private static final String PREFS = "mahami_secrets";
    private static final String KEY_ALIAS = "mahami_api_keys";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private SecureKeyStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean hasKey(Context context, String provider) {
        String stored = prefs(context).getString("key_" + provider, null);
        return stored != null && !stored.isEmpty();
    }

    /** عرض مقنّع فقط؛ لا نعرض المفتاح بعد حفظه. */
    public static String maskedKey(Context context, String provider) {
        return hasKey(context, provider) ? "••••••••••••" : "";
    }

    public static void saveKey(Context context, String provider, String apiKey) throws Exception {
        String trimmed = apiKey == null ? "" : apiKey.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException(I18n.t(context, "المفتاح فارغ"));
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        cipher.updateAAD(aad(provider));
        byte[] iv = cipher.getIV();
        byte[] cipherText = cipher.doFinal(trimmed.getBytes(StandardCharsets.UTF_8));
        String stored =
                Base64.encodeToString(iv, Base64.NO_WRAP)
                        + ":"
                        + Base64.encodeToString(cipherText, Base64.NO_WRAP);
        if (!prefs(context).edit().putString("key_" + provider, stored).commit()) {
            throw new IllegalStateException(I18n.t(context, "تعذّر حفظ المفتاح مشفراً على الجهاز"));
        }
    }

    /** يعيد المفتاح أو null إن لم يوجد/تعذّر فك التشفير. */
    public static String getKey(Context context, String provider) {
        String stored = prefs(context).getString("key_" + provider, null);
        if (stored == null || stored.isEmpty()) return null;
        try {
            String[] parts = stored.split(":", 2);
            if (parts.length != 2) return null;
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] cipherText = Base64.decode(parts[1], Base64.NO_WRAP);
            try {
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, iv));
                cipher.updateAAD(aad(provider));
                return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
            } catch (Exception aadFailed) {
                // توافق رجعي: نصوص ما قبل 6.13-beta بلا AAD
                Cipher legacy = Cipher.getInstance(TRANSFORMATION);
                legacy.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, iv));
                return new String(legacy.doFinal(cipherText), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] aad(String provider) {
        return ("mahami-secret:" + (provider == null ? "" : provider))
                .getBytes(StandardCharsets.UTF_8);
    }

    public static void deleteKey(Context context, String provider) {
        prefs(context).edit().remove("key_" + provider).commit();
    }

    private static SecretKey secretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }
        KeyGenerator generator =
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(
                new KeyGenParameterSpec.Builder(
                                KEY_ALIAS,
                                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build());
        return generator.generateKey();
    }
}
