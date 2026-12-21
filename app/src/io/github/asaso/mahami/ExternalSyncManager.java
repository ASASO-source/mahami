package io.github.asaso.mahami;

import android.app.Activity;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * مزامنة Google Tasks / Microsoft To Do (6.12-beta): OAuth رسمي + PKCE في متصفح النظام، عميل REST
 * بلا مكتبات، دمج «الأحدث يفوز» مع خريطة معرّفات خارجية محلية.
 *
 * <p>خصوصية صارمة: - لا معرّف عميل مضمّن؛ بدونه الخدمة «غير مفعّلة» بلا أخطاء وهمية. - رموز
 * الوصول/التحديث وcode_verifier المعلّق مشفرة عبر {@link SecureKeyStore} (Android Keystore) فقط،
 * ولا تدخل مزامنة Drive ولا النسخ الاحتياطي (allowBackup=false أصلاً). - خريطة المعرّفات وحالة
 * المزامنة في تفضيلات خاصة منفصلة (mahami_external_sync) لا تُصدَّر ولا تُزامَن. - النطاقات مهام
 * فقط (انظر {@link ExternalSyncLogic}).
 *
 * <p>الدورية عبر JobScheduler كل ~6 ساعات بشرط شبكة وبمرونة ساعة: حدود نظام/بطارية، ليست فورية ولا
 * يُدّعى أنها كذلك.
 */
public final class ExternalSyncManager {

    private ExternalSyncManager() {}

    private static String lang(Context context) {
        return AppPrefs.language(context);
    }

    private static String tr(Context context, String arabic) {
        return I18n.t(context, arabic);
    }

    private static String tf(Context context, String template, Object... args) {
        return I18n.tf(context, template, args);
    }

    private static final String PREFS = "mahami_external_sync";
    static final int PERIODIC_JOB_ID = 6121;
    private static final long PERIODIC_INTERVAL_MS = 6L * 60 * 60 * 1000;
    private static final long PERIODIC_FLEX_MS = 60L * 60 * 1000;
    private static final long PENDING_AUTH_TTL_MS = 10L * 60 * 1000;
    private static final int MAX_HTTP_BYTES = 4 * 1024 * 1024;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<Integer> RUNNING = new HashSet<>();

    public interface Callback {
        void onResult(boolean success, String message);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(int provider, String suffix) {
        return ExternalSyncLogic.providerKey(provider) + "_" + suffix;
    }

    // ================= الإعداد والحالة =================

    public static String clientId(Context context, int provider) {
        String id = prefs(context).getString(key(provider, "client_id"), "");
        return id == null ? "" : id.trim();
    }

    public static void setClientId(Context context, int provider, String id) {
        prefs(context)
                .edit()
                .putString(key(provider, "client_id"), id == null ? "" : id.trim())
                .apply();
    }

    public static boolean isConfigured(Context context, int provider) {
        return ExternalSyncLogic.clientIdError(provider, clientId(context, provider), lang(context))
                == null;
    }

    public static boolean isConnected(Context context, int provider) {
        return SecureKeyStore.hasKey(
                context, "extsync_" + ExternalSyncLogic.providerKey(provider) + "_refresh");
    }

    public static int direction(Context context, int provider) {
        return prefs(context).getInt(key(provider, "direction"), ExternalSyncLogic.DIR_TWO_WAY);
    }

    public static void setDirection(Context context, int provider, int dir) {
        prefs(context).edit().putInt(key(provider, "direction"), dir).apply();
    }

    public static boolean periodicEnabled(Context context, int provider) {
        return prefs(context).getBoolean(key(provider, "periodic"), true);
    }

    public static void setPeriodicEnabled(Context context, int provider, boolean enabled) {
        prefs(context).edit().putBoolean(key(provider, "periodic"), enabled).apply();
        schedulePeriodic(context);
    }

    public static long lastSyncAt(Context context, int provider) {
        return prefs(context).getLong(key(provider, "last_sync_at"), 0);
    }

    public static String lastStatus(Context context, int provider) {
        String s = prefs(context).getString(key(provider, "last_status"), "");
        return s == null ? "" : s;
    }

    public static boolean isSyncing(int provider) {
        synchronized (RUNNING) {
            return RUNNING.contains(provider);
        }
    }

    /** سطر حالة صادق للواجهة: غير مفعّلة/غير متصلة/متصلة + آخر مزامنة. */
    public static String statusTextAr(Context context, int provider) {
        String name = ExternalSyncLogic.providerNameAr(provider);
        if (!isConfigured(context, provider)) {
            return tf(
                    context,
                    provider == ExternalSyncLogic.PROVIDER_GOOGLE
                            ? "%s: غير مفعّلة — أدخل معرّف عميل OAuth من مشروعك في Google Cloud"
                                  + " لتفعيلها. بلا معرّف لا تُرسل أي طلبات."
                            : "%s: غير مفعّلة — أدخل معرّف عميل OAuth من مشروعك في Microsoft"
                                  + " Entra/Azure لتفعيلها. بلا معرّف لا تُرسل أي طلبات.",
                    name);
        }
        if (!isConnected(context, provider)) {
            return tf(
                    context,
                    "%s: مهيأة بمعرّف عميل، غير متصلة بعد. اضغط «اتصال» لتفويض نطاق المهام فقط في"
                        + " متصفح النظام.",
                    name);
        }
        StringBuilder sb = new StringBuilder();
        long last = lastSyncAt(context, provider);
        sb.append(
                tf(
                        context,
                        "%s: متصلة ✓ — الاتجاه: %s\nآخر مزامنة ناجحة: %s",
                        name,
                        directionLabel(direction(context, provider), lang(context)),
                        last > 0 ? formatWhen(last) : tr(context, "لم تحدث بعد")));
        String status = lastStatus(context, provider);
        if (!status.isEmpty()) sb.append("\n").append(status);
        if (isSyncing(provider)) {
            sb.append("\n").append(tr(context, "جارٍ المزامنة الآن…"));
        }
        return sb.toString();
    }

    public static String directionLabelAr(int direction) {
        return directionLabel(direction, "ar");
    }

    public static String directionLabel(int direction, String lang) {
        if (direction == ExternalSyncLogic.DIR_PULL_ONLY) {
            return I18n.translate(lang, "تنزيل فقط");
        }
        if (direction == ExternalSyncLogic.DIR_PUSH_ONLY) {
            return I18n.translate(lang, "رفع فقط");
        }
        return I18n.translate(lang, "ثنائية (الأحدث يفوز عند التعارض)");
    }

    static String formatWhen(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        return f.format(new Date(epochMs));
    }

    // ================= بصمة التوقيع (لإعداد وحدة التحكم) =================

    private static byte[] cachedCertBytes;
    private static boolean certCacheTried;

    private static byte[] signingCertBytes(Context context) {
        if (certCacheTried) return cachedCertBytes;
        certCacheTried = true;
        cachedCertBytes = readSigningCertBytes(context);
        return cachedCertBytes;
    }

    private static byte[] readSigningCertBytes(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (info.signingInfo != null) {
                    Signature[] sigs = info.signingInfo.getApkContentsSigners();
                    if (sigs != null && sigs.length > 0) {
                        return sigs[0].toByteArray();
                    }
                }
            }
            @SuppressWarnings("deprecation")
            PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
            if (info.signatures != null && info.signatures.length > 0) {
                return info.signatures[0].toByteArray();
            }
        } catch (Exception ignored) {
            // تُعرض قيمة فارغة مع شرح في الواجهة
        }
        return null;
    }

    /** بصمة SHA-1 بصيغة AA:BB:... كما تطلبها Google Cloud Console. */
    public static String sha1Fingerprint(Context context) {
        byte[] cert = signingCertBytes(context);
        if (cert == null) return "";
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(cert);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < hash.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format(Locale.US, "%02X", hash[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** signature hash بصيغة base64 كما تطلبها منصة Android في Azure. */
    public static String signatureHashBase64(Context context) {
        byte[] cert = signingCertBytes(context);
        if (cert == null) return "";
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(cert);
            return Base64.encodeToString(hash, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    public static String redirectUri(Context context, int provider) {
        return ExternalSyncLogic.redirectUriFor(provider, signatureHashBase64(context));
    }

    // ================= بدء التفويض ومعالجة العودة =================

    /**
     * يبدأ OAuth+PKCE في متصفح النظام. يعيد رسالة خطأ عربية أو null إن فُتح المتصفح. verifier/state
     * يُحفظان مشفرين حتى تعود إعادة التوجيه (10 دقائق كحد أقصى).
     */
    public static String beginAuth(Activity activity, int provider) {
        String clientId = clientId(activity, provider);
        String error = ExternalSyncLogic.clientIdError(provider, clientId, lang(activity));
        if (error != null) return error;
        SecureRandom random = new SecureRandom();
        String verifier = ExternalSyncLogic.generateVerifier(random);
        String state = ExternalSyncLogic.generateState(random);
        String redirect = redirectUri(activity, provider);
        String pending =
                "{"
                        + "\"provider\":"
                        + provider
                        + ",\"client_id\":"
                        + SyncJson.quote(clientId)
                        + ",\"redirect_uri\":"
                        + SyncJson.quote(redirect)
                        + ",\"verifier\":"
                        + SyncJson.quote(verifier)
                        + ",\"state\":"
                        + SyncJson.quote(state)
                        + ",\"at\":"
                        + System.currentTimeMillis()
                        + "}";
        try {
            SecureKeyStore.saveKey(activity, "extsync_pending", pending);
        } catch (Exception e) {
            return tr(activity, "تعذّر حفظ حالة التفويض مشفرة على الجهاز؛ لم يبدأ الاتصال");
        }
        String url;
        try {
            url =
                    ExternalSyncLogic.buildAuthUrl(
                            provider,
                            clientId,
                            redirect,
                            state,
                            ExternalSyncLogic.challengeS256(verifier));
        } catch (Exception e) {
            SecureKeyStore.deleteKey(activity, "extsync_pending");
            return tr(activity, "SHA-256 غير متاح");
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            activity.startActivity(intent);
            return null;
        } catch (Exception e) {
            SecureKeyStore.deleteKey(activity, "extsync_pending");
            return tr(activity, "لا يوجد متصفح نظام متاح لفتح صفحة التفويض");
        }
    }

    /**
     * معالجة إعادة توجيه OAuth العائدة إلى {@link ExternalSyncRedirectActivity}: تحقق state، تبادل
     * الرمز بـ PKCE، حفظ الرموز مشفرة، ثم مزامنة أولى.
     */
    public static void handleRedirectAsync(
            final Context context, final String uriString, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        String message;
                        boolean ok = false;
                        int provider = -1;
                        try {
                            Map<String, String> params =
                                    ExternalSyncLogic.parseRedirectParams(uriString);
                            String pendingJson = SecureKeyStore.getKey(app, "extsync_pending");
                            if (pendingJson == null) {
                                throw new IllegalStateException(
                                        tr(app, "لا تفويض معلّقاً؛ ابدأ الاتصال من شاشة المزامنة"));
                            }
                            Map<String, Object> pending =
                                    ExternalSyncLogic.asMap(
                                            ExternalSyncLogic.parseJson(pendingJson, lang(app)));
                            if (pending == null) {
                                throw new IllegalStateException(tr(app, "حالة تفويض تالفة"));
                            }
                            provider = (int) numberValue(pending.get("provider"), -1);
                            long at = (long) numberValue(pending.get("at"), 0);
                            if (System.currentTimeMillis() - at > PENDING_AUTH_TTL_MS) {
                                throw new IllegalStateException(
                                        tr(app, "انتهت مهلة التفويض (10 دقائق)؛ أعد الاتصال"));
                            }
                            if (!ExternalSyncLogic.isOurRedirect(provider, uriString)) {
                                throw new IllegalStateException(
                                        tr(app, "رابط عودة غير متوقع؛ أُهمل"));
                            }
                            String expectedState = ExternalSyncLogic.str(pending, "state");
                            if (!ExternalSyncLogic.constantTimeEquals(
                                    expectedState, params.get("state"))) {
                                throw new IllegalStateException(
                                        tr(
                                                app,
                                                "عدم تطابق state؛ أُلغي التفويض حمايةً من"
                                                    + " التزوير"));
                            }
                            String oauthError = params.get("error");
                            if (oauthError != null && !oauthError.isEmpty()) {
                                String desc = params.get("error_description");
                                if (desc != null) {
                                    desc = AiLogic.redactSecrets(desc);
                                    if (desc.length() > 160) {
                                        desc = desc.substring(0, 160) + "…";
                                    }
                                }
                                throw new IllegalStateException(
                                        desc == null
                                                ? tf(
                                                        app,
                                                        "رفض التفويض: %s",
                                                        AiLogic.redactSecrets(oauthError))
                                                : tf(
                                                        app,
                                                        "رفض التفويض: %s — %s",
                                                        AiLogic.redactSecrets(oauthError),
                                                        desc));
                            }
                            String code = params.get("code");
                            if (code == null || code.isEmpty()) {
                                throw new IllegalStateException(
                                        tr(app, "لم يصل رمز تفويض في العودة"));
                            }
                            String clientId = ExternalSyncLogic.str(pending, "client_id");
                            String redirect = ExternalSyncLogic.str(pending, "redirect_uri");
                            String verifier = ExternalSyncLogic.str(pending, "verifier");
                            if (!ExternalSyncLogic.isValidVerifier(verifier)) {
                                throw new IllegalStateException(tr(app, "code_verifier تالف"));
                            }
                            String tokenUrl =
                                    provider == ExternalSyncLogic.PROVIDER_GOOGLE
                                            ? ExternalSyncLogic.GOOGLE_TOKEN_URL
                                            : ExternalSyncLogic.MICROSOFT_TOKEN_URL;
                            HttpResult result =
                                    httpForm(
                                            app,
                                            tokenUrl,
                                            ExternalSyncLogic.buildTokenForm(
                                                    provider, clientId, redirect, code, verifier,
                                                    null));
                            ExternalSyncLogic.TokenSet tokens =
                                    ExternalSyncLogic.parseTokenResponse(result.body, lang(app));
                            if (!tokens.ok()) {
                                throw new IllegalStateException(
                                        ExternalSyncLogic.apiError(
                                                provider, result.code, result.body, lang(app)));
                            }
                            saveTokens(app, provider, tokens, null);
                            if (tokens.refreshToken == null || tokens.refreshToken.isEmpty()) {
                                // بلا رمز تحديث لا مزامنة دورية؛ نُبقي الاتصال
                                // الحالي ونصرّح بذلك بدل ادعاء اتصال دائم.
                                setLastStatus(
                                        app,
                                        provider,
                                        tr(
                                                app,
                                                provider == ExternalSyncLogic.PROVIDER_GOOGLE
                                                        ? "متصلة مؤقتاً بلا رمز تحديث؛ عند انتهاء"
                                                              + " رمز الوصول ستحتاج إعادة اتصال."
                                                              + " تأكد من access_type/prompt في"
                                                              + " إعداد العميل أو أعد الاتصال"
                                                        : "متصلة مؤقتاً بلا رمز تحديث؛ عند انتهاء"
                                                              + " رمز الوصول ستحتاج إعادة اتصال."
                                                              + " تأكد من منح offline_access"));
                            }
                            ok = true;
                            message =
                                    tf(
                                            app,
                                            "تم الاتصال بـ %s؛ تبدأ أول مزامنة الآن",
                                            ExternalSyncLogic.providerNameAr(provider));
                        } catch (Exception e) {
                            message =
                                    e.getMessage() == null
                                            ? tr(app, "فشل إتمام الاتصال")
                                            : e.getMessage();
                            if (provider >= 0) setLastStatus(app, provider, message);
                        } finally {
                            SecureKeyStore.deleteKey(app, "extsync_pending");
                        }
                        final boolean success = ok;
                        final String msg = message;
                        final int connectedProvider = provider;
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (callback != null) callback.onResult(success, msg);
                                    }
                                });
                        if (success && connectedProvider >= 0) {
                            schedulePeriodic(app);
                            syncAsync(app, connectedProvider, null);
                        }
                    }
                });
    }

    private static double numberValue(Object value, double fallback) {
        return value instanceof Number ? ((Number) value).doubleValue() : fallback;
    }

    private static void saveTokens(
            Context context,
            int provider,
            ExternalSyncLogic.TokenSet tokens,
            String previousRefresh)
            throws Exception {
        String base = "extsync_" + ExternalSyncLogic.providerKey(provider);
        SecureKeyStore.saveKey(context, base + "_access", tokens.accessToken);
        String refresh =
                tokens.refreshToken != null && !tokens.refreshToken.isEmpty()
                        ? tokens.refreshToken
                        : previousRefresh;
        if (refresh != null && !refresh.isEmpty()) {
            SecureKeyStore.saveKey(context, base + "_refresh", refresh);
        }
        long expiry = System.currentTimeMillis() + Math.max(60, tokens.expiresInSeconds) * 1000L;
        prefs(context).edit().putLong(key(provider, "access_expiry"), expiry).apply();
    }

    private static void clearTokens(Context context, int provider) {
        String base = "extsync_" + ExternalSyncLogic.providerKey(provider);
        SecureKeyStore.deleteKey(context, base + "_access");
        SecureKeyStore.deleteKey(context, base + "_refresh");
        prefs(context).edit().remove(key(provider, "access_expiry")).apply();
    }

    /**
     * قطع الاتصال: حذف الرموز من الجهاز (وإلغاء Google اختيارياً لدى الخادم بأفضل جهد). خريطة
     * المعرّفات تبقى عمداً حتى لا تتكرر المهام عند إعادة الاتصال بالحساب نفسه؛ مسحها زر مستقل.
     */
    public static void disconnectAsync(
            final Context context, final int provider, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        if (provider == ExternalSyncLogic.PROVIDER_GOOGLE) {
                            String refresh = SecureKeyStore.getKey(app, "extsync_google_refresh");
                            String access = SecureKeyStore.getKey(app, "extsync_google_access");
                            String token = refresh != null ? refresh : access;
                            if (token != null) {
                                try {
                                    httpForm(
                                            app,
                                            ExternalSyncLogic.GOOGLE_REVOKE_URL,
                                            "token=" + ExternalSyncLogic.urlEncode(token));
                                } catch (Exception ignored) {
                                    // الإلغاء لدى الخادم أفضل جهد؛ الحذف المحلي حتمي
                                }
                            }
                        }
                        clearTokens(app, provider);
                        setLastStatus(
                                app, provider, tr(app, "قُطع الاتصال وحُذفت الرموز من هذا الجهاز"));
                        schedulePeriodic(app);
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (callback != null) {
                                            callback.onResult(
                                                    true,
                                                    tf(
                                                            app,
                                                            "قُطع الاتصال بـ %s وحُذفت رموزه من"
                                                                + " الجهاز",
                                                            ExternalSyncLogic.providerNameAr(
                                                                    provider)));
                                        }
                                    }
                                });
                    }
                });
    }

    /** مسح خريطة المعرّفات (تحذير واجهة: إعادة الاتصال قد تكرّر). */
    public static void clearMappings(Context context, int provider) {
        prefs(context).edit().remove(key(provider, "mappings")).apply();
    }

    public static int mappingCount(Context context, int provider) {
        return loadMappings(context, provider).size();
    }

    private static final Map<Integer, String> MAPPING_CACHE_ENCODED = new HashMap<>();
    private static final Map<Integer, List<ExternalSyncLogic.Mapping>> MAPPING_CACHE =
            new HashMap<>();

    private static List<ExternalSyncLogic.Mapping> loadMappings(Context context, int provider) {
        String encoded = prefs(context).getString(key(provider, "mappings"), "");
        synchronized (MAPPING_CACHE) {
            if (encoded != null && encoded.equals(MAPPING_CACHE_ENCODED.get(provider))) {
                return new ArrayList<>(MAPPING_CACHE.get(provider));
            }
            List<ExternalSyncLogic.Mapping> decoded = ExternalSyncLogic.decodeMappings(encoded);
            MAPPING_CACHE_ENCODED.put(provider, encoded);
            MAPPING_CACHE.put(provider, decoded);
            return new ArrayList<>(decoded);
        }
    }

    private static void saveMappings(
            Context context, int provider, List<ExternalSyncLogic.Mapping> mappings) {
        prefs(context)
                .edit()
                .putString(key(provider, "mappings"), ExternalSyncLogic.encodeMappings(mappings))
                .apply();
    }

    private static void setLastStatus(Context context, int provider, String status) {
        prefs(context).edit().putString(key(provider, "last_status"), status).apply();
    }

    // ================= HTTP =================

    private static final class HttpResult {
        final int code;
        final String body;

        HttpResult(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }

    private static HttpResult httpForm(Context context, String url, String formBody)
            throws Exception {
        return http(context, "POST", url, null, formBody, "application/x-www-form-urlencoded");
    }

    private static HttpResult http(
            Context context,
            String method,
            String url,
            String accessToken,
            String body,
            String contentType)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod(method);
            // لا تتبع إعادة توجيه لطلبات تحمل رموز OAuth
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Mahami/6.12-beta");
            if (accessToken != null) {
                conn.setRequestProperty("Authorization", "Bearer " + accessToken);
            }
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", contentType);
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                conn.setRequestProperty("Content-Length", String.valueOf(bytes.length));
                OutputStream out = conn.getOutputStream();
                out.write(bytes);
                out.close();
            }
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = in == null ? "" : readCapped(context, in);
            return new HttpResult(code, text);
        } finally {
            conn.disconnect();
        }
    }

    private static String readCapped(Context context, InputStream in) throws Exception {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_HTTP_BYTES) {
                    throw new IllegalStateException(
                            tr(context, "استجابة الخادم أكبر من الحد المسموح"));
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }

    /** رمز وصول صالح، مع تحديث عند الانتهاء/الاقتراب منه. */
    private static String ensureAccessToken(Context context, int provider) throws Exception {
        String base = "extsync_" + ExternalSyncLogic.providerKey(provider);
        String access = SecureKeyStore.getKey(context, base + "_access");
        long expiry = prefs(context).getLong(key(provider, "access_expiry"), 0);
        if (access != null && expiry > System.currentTimeMillis() + 60000) {
            return access;
        }
        String refresh = SecureKeyStore.getKey(context, base + "_refresh");
        if (refresh == null || refresh.isEmpty()) {
            if (access != null && expiry > System.currentTimeMillis()) {
                return access;
            }
            throw new IllegalStateException(
                    tf(
                            context,
                            "غير متصل بـ %s؛ اضغط «اتصال» أولاً",
                            ExternalSyncLogic.providerNameAr(provider)));
        }
        String tokenUrl =
                provider == ExternalSyncLogic.PROVIDER_GOOGLE
                        ? ExternalSyncLogic.GOOGLE_TOKEN_URL
                        : ExternalSyncLogic.MICROSOFT_TOKEN_URL;
        HttpResult result =
                httpForm(
                        context,
                        tokenUrl,
                        ExternalSyncLogic.buildTokenForm(
                                provider, clientId(context, provider), null, null, null, refresh));
        ExternalSyncLogic.TokenSet tokens =
                ExternalSyncLogic.parseTokenResponse(result.body, lang(context));
        if (!tokens.ok()) {
            if ("invalid_grant".equals(tokens.error)) {
                clearTokens(context, provider);
                setLastStatus(
                        context,
                        provider,
                        tr(context, "انتهت الجلسة أو سُحب التفويض؛ أعد الاتصال"));
                throw new IllegalStateException(
                        tf(
                                context,
                                "انتهت جلسة %s أو سُحب تفويضها؛ أعد الاتصال من شاشة المزامنة",
                                ExternalSyncLogic.providerNameAr(provider)));
            }
            throw new IllegalStateException(
                    ExternalSyncLogic.apiError(provider, result.code, result.body, lang(context)));
        }
        saveTokens(context, provider, tokens, refresh);
        return tokens.accessToken;
    }

    // ================= الجلب من المزوّد =================

    private static final class PullResult {
        final List<ExternalSyncLogic.RemoteList> lists = new ArrayList<>();
        final List<ExternalSyncLogic.RemoteTask> tasks = new ArrayList<>();
        boolean truncated;
    }

    private static PullResult pullAll(Context context, int provider, String accessToken)
            throws Exception {
        PullResult pull = new PullResult();
        if (provider == ExternalSyncLogic.PROVIDER_GOOGLE) {
            String pageToken = null;
            do {
                String url =
                        ExternalSyncLogic.GOOGLE_API_BASE
                                + "/users/@me/lists?maxResults=100"
                                + (pageToken == null
                                        ? ""
                                        : "&pageToken=" + ExternalSyncLogic.urlEncode(pageToken));
                HttpResult r = http(context, "GET", url, accessToken, null, null);
                requireOk(context, provider, r);
                ExternalSyncLogic.ListPage page =
                        ExternalSyncLogic.parseGoogleLists(r.body, lang(context));
                pull.lists.addAll(page.lists);
                pageToken = page.nextPageToken;
            } while (pageToken != null
                    && !pageToken.isEmpty()
                    && pull.lists.size() < ExternalSyncLogic.MAX_LISTS);
            if (pull.lists.size() > ExternalSyncLogic.MAX_LISTS) {
                pull.lists.subList(ExternalSyncLogic.MAX_LISTS, pull.lists.size()).clear();
                pull.truncated = true;
            }
            for (ExternalSyncLogic.RemoteList list : pull.lists) {
                String token = null;
                int inList = 0;
                do {
                    String url =
                            ExternalSyncLogic.GOOGLE_API_BASE
                                    + "/lists/"
                                    + ExternalSyncLogic.pctEncode(list.id)
                                    + "/tasks?showCompleted=true&showDeleted=true"
                                    + "&maxResults=100"
                                    + (token == null
                                            ? ""
                                            : "&pageToken=" + ExternalSyncLogic.urlEncode(token));
                    HttpResult r = http(context, "GET", url, accessToken, null, null);
                    requireOk(context, provider, r);
                    ExternalSyncLogic.TaskPage page =
                            ExternalSyncLogic.parseGoogleTasks(
                                    r.body, list.id, list.title, lang(context));
                    pull.tasks.addAll(page.tasks);
                    inList += page.tasks.size();
                    token = page.nextPageToken;
                } while (token != null
                        && !token.isEmpty()
                        && inList < ExternalSyncLogic.MAX_TASKS_PER_LIST
                        && pull.tasks.size() < ExternalSyncLogic.MAX_TASKS_TOTAL);
                if (token != null && !token.isEmpty()) pull.truncated = true;
            }
        } else {
            String next = ExternalSyncLogic.MICROSOFT_API_BASE + "/me/todo/lists?$top=100";
            while (next != null && pull.lists.size() < ExternalSyncLogic.MAX_LISTS) {
                HttpResult r =
                        http(
                                context,
                                "GET",
                                checkedGraphUrl(context, next),
                                accessToken,
                                null,
                                null);
                requireOk(context, provider, r);
                ExternalSyncLogic.ListPage page =
                        ExternalSyncLogic.parseMicrosoftLists(r.body, lang(context));
                pull.lists.addAll(page.lists);
                next = page.nextLink;
            }
            if (next != null) pull.truncated = true;
            if (pull.lists.size() > ExternalSyncLogic.MAX_LISTS) {
                pull.lists.subList(ExternalSyncLogic.MAX_LISTS, pull.lists.size()).clear();
                pull.truncated = true;
            }
            String select =
                    "$select=id,title,body,status,importance,"
                            + "dueDateTime,categories,isReminderOn,reminderDateTime,"
                            + "completedDateTime,createdDateTime,lastModifiedDateTime";
            for (ExternalSyncLogic.RemoteList list : pull.lists) {
                String url =
                        ExternalSyncLogic.MICROSOFT_API_BASE
                                + "/me/todo/lists/"
                                + ExternalSyncLogic.pctEncode(list.id)
                                + "/tasks?$top=100&"
                                + select;
                int inList = 0;
                while (url != null
                        && inList < ExternalSyncLogic.MAX_TASKS_PER_LIST
                        && pull.tasks.size() < ExternalSyncLogic.MAX_TASKS_TOTAL) {
                    HttpResult r =
                            http(
                                    context,
                                    "GET",
                                    checkedGraphUrl(context, url),
                                    accessToken,
                                    null,
                                    null);
                    requireOk(context, provider, r);
                    ExternalSyncLogic.TaskPage page =
                            ExternalSyncLogic.parseMicrosoftTasks(
                                    r.body, list.id, list.title, lang(context));
                    pull.tasks.addAll(page.tasks);
                    inList += page.tasks.size();
                    url = page.nextLink;
                }
                if (url != null) pull.truncated = true;
            }
        }
        return pull;
    }

    /** لا نتبع nextLink إلا إلى Graph نفسه (حماية من إعادة توجيه خبيثة). */
    private static String checkedGraphUrl(Context context, String url) {
        if (url == null || !url.startsWith("https://graph.microsoft.com/")) {
            throw new IllegalStateException(
                    tr(context, "رابط تصفح غير متوقع من Microsoft؛ أُوقفت المزامنة"));
        }
        return url;
    }

    private static void requireOk(Context context, int provider, HttpResult result) {
        if (result.code < 200 || result.code >= 300) {
            throw new IllegalStateException(
                    ExternalSyncLogic.apiError(provider, result.code, result.body, lang(context)));
        }
    }

    // ================= الدفع إلى المزوّد =================

    private static String taskBody(int provider, Task task) {
        return provider == ExternalSyncLogic.PROVIDER_GOOGLE
                ? ExternalSyncLogic.buildGoogleTaskJson(task)
                : ExternalSyncLogic.buildMicrosoftTaskJson(task, TimeZone.getDefault().getID());
    }

    private static String createUrl(int provider, String listId) {
        return provider == ExternalSyncLogic.PROVIDER_GOOGLE
                ? ExternalSyncLogic.GOOGLE_API_BASE
                        + "/lists/"
                        + ExternalSyncLogic.pctEncode(listId)
                        + "/tasks"
                : ExternalSyncLogic.MICROSOFT_API_BASE
                        + "/me/todo/lists/"
                        + ExternalSyncLogic.pctEncode(listId)
                        + "/tasks";
    }

    private static String taskUrl(int provider, String listId, String remoteId) {
        return createUrl(provider, listId) + "/" + ExternalSyncLogic.pctEncode(remoteId);
    }

    /** معرّف وطابع تحديث من استجابة إنشاء/تحديث مهمة واحدة. */
    private static String[] parseCreatedRef(Context context, int provider, String json) {
        Map<String, Object> map =
                ExternalSyncLogic.asMap(ExternalSyncLogic.parseJson(json, lang(context)));
        if (map == null) return null;
        String id = ExternalSyncLogic.str(map, "id");
        if (id == null || id.isEmpty()) return null;
        long updated =
                provider == ExternalSyncLogic.PROVIDER_GOOGLE
                        ? ExternalSyncLogic.parseInstant(
                                ExternalSyncLogic.str(map, "updated"), "UTC")
                        : ExternalSyncLogic.parseInstant(
                                ExternalSyncLogic.str(map, "lastModifiedDateTime"), "UTC");
        return new String[] {id, String.valueOf(updated)};
    }

    private static ExternalSyncLogic.RemoteList ensureDefaultList(
            Context context, int provider, String accessToken, PullResult pull) throws Exception {
        for (ExternalSyncLogic.RemoteList list : pull.lists) {
            if (list.isDefault) return list;
        }
        if (!pull.lists.isEmpty()) return pull.lists.get(0);
        // لا قوائم إطلاقاً: أنشئ قائمة «مهامي» وجهةً للدفع
        String url;
        String body;
        if (provider == ExternalSyncLogic.PROVIDER_GOOGLE) {
            url = ExternalSyncLogic.GOOGLE_API_BASE + "/users/@me/lists";
            body = "{\"title\":" + SyncJson.quote(tr(context, "مهامي")) + "}";
        } else {
            url = ExternalSyncLogic.MICROSOFT_API_BASE + "/me/todo/lists";
            body = "{\"displayName\":" + SyncJson.quote(tr(context, "مهامي")) + "}";
        }
        HttpResult r = http(context, "POST", url, accessToken, body, "application/json");
        requireOk(context, provider, r);
        Map<String, Object> map =
                ExternalSyncLogic.asMap(ExternalSyncLogic.parseJson(r.body, lang(context)));
        ExternalSyncLogic.RemoteList list = new ExternalSyncLogic.RemoteList();
        list.id = map == null ? null : ExternalSyncLogic.str(map, "id");
        list.title = tr(context, "مهامي");
        list.isDefault = true;
        if (list.id == null) {
            throw new IllegalStateException(tr(context, "تعذّر إنشاء قائمة مهام افتراضية"));
        }
        pull.lists.add(list);
        return list;
    }

    // ================= محرك المزامنة =================

    public static void syncAsync(
            final Context context, final int provider, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        SyncOutcome outcome = syncBlocking(app, provider);
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (callback != null) {
                                            callback.onResult(outcome.success, outcome.message);
                                        }
                                    }
                                });
                    }
                });
    }

    public static final class SyncOutcome {
        public boolean success;
        public String message = "";
    }

    /**
     * جولة مزامنة كاملة (خيط خلفي): جلب كامل أولاً (فشل الجلب = لا كتابة إطلاقاً)، ثم قرار لكل مهمة
     * مربوطة، ثم دفع الجديد. الحذف بالغياب لا يعمل إلا بجلب كامل غير مقتطع وبعيداً عن شبهة الحذف
     * الجماعي.
     */
    public static SyncOutcome syncBlocking(Context context, int provider) {
        SyncOutcome outcome = new SyncOutcome();
        Context app = context.getApplicationContext();
        synchronized (RUNNING) {
            if (RUNNING.contains(provider)) {
                outcome.message =
                        tf(
                                app,
                                "مزامنة %s جارية أصلاً",
                                ExternalSyncLogic.providerNameAr(provider));
                return outcome;
            }
            RUNNING.add(provider);
        }
        try {
            if (!isConfigured(app, provider)) {
                outcome.message =
                        tf(
                                app,
                                "%s: غير مفعّلة (لا معرّف عميل)",
                                ExternalSyncLogic.providerNameAr(provider));
                return outcome;
            }
            if (!isConnected(app, provider)) {
                outcome.message =
                        tf(app, "%s: غير متصلة بعد", ExternalSyncLogic.providerNameAr(provider));
                return outcome;
            }
            String accessToken = ensureAccessToken(app, provider);
            PullResult pull = pullAll(app, provider, accessToken);
            int direction = direction(app, provider);
            long now = System.currentTimeMillis();

            TaskDb db = new TaskDb(app);
            int pulled = 0, pushed = 0, createdRemote = 0, deletedRemote = 0;
            int deletedLocal = 0, conflicts = 0, failures = 0, skipped = 0;
            boolean localChanged = false;
            List<String> warnings = new ArrayList<>();
            try {
                db.repairMissingIdentity(now);
                List<Task> localTasks = db.getAllForSync();
                Map<String, Task> localByUuid = new HashMap<>();
                for (Task t : localTasks) localByUuid.put(t.uuid, t);
                List<ExternalSyncLogic.Mapping> mappings = loadMappings(app, provider);
                Map<String, ExternalSyncLogic.Mapping> byRemoteId = new HashMap<>();
                Map<String, ExternalSyncLogic.Mapping> byUuid = new HashMap<>();
                for (ExternalSyncLogic.Mapping m : mappings) {
                    byRemoteId.put(m.remoteId, m);
                    byUuid.put(m.uuid, m);
                }
                Map<String, ExternalSyncLogic.RemoteTask> remoteById = new HashMap<>();
                for (ExternalSyncLogic.RemoteTask r : pull.tasks) {
                    remoteById.put(r.remoteId, r);
                }

                // غياب المربوطات عن الجلب: حذف خارجي محتمل بحذر
                int absent = 0;
                for (ExternalSyncLogic.Mapping m : mappings) {
                    if (!remoteById.containsKey(m.remoteId)) absent++;
                }
                boolean absenceTrusted =
                        !pull.truncated
                                && !ExternalSyncLogic.massAbsenceSuspect(mappings.size(), absent);
                if (absent > 0 && !absenceTrusted) {
                    warnings.add(
                            tf(
                                    app,
                                    pull.truncated
                                            ? "غابت %s مهمة مربوطة عن الجلب (جلب مقتطع بالسقوف) فلم"
                                                  + " يُحذف شيء محلي بناءً على الغياب"
                                            : "غابت %s مهمة مربوطة عن الجلب (نسبة كبيرة؛ حساب"
                                                  + " مختلف؟) فلم يُحذف شيء محلي بناءً على الغياب",
                                    absent));
                }

                List<ExternalSyncLogic.Mapping> keptMappings = new ArrayList<>();
                Set<String> handledRemoteIds = new HashSet<>();

                for (ExternalSyncLogic.Mapping mapping : mappings) {
                    Task local = localByUuid.get(mapping.uuid);
                    ExternalSyncLogic.RemoteTask remote = remoteById.get(mapping.remoteId);
                    if (local == null) {
                        // مهمة محلية اختفت من القاعدة (استبدال كامل؟):
                        // لا نحذف الخارجية؛ نسقط الربط فقط
                        continue;
                    }
                    boolean remoteAbsent = remote == null;
                    if (remoteAbsent && !absenceTrusted) {
                        keptMappings.add(mapping);
                        continue;
                    }
                    if (!remoteAbsent) handledRemoteIds.add(remote.remoteId);
                    boolean remoteDeleted = remoteAbsent || remote.deleted;
                    boolean localChangedSinceBase =
                            local.updatedAt > mapping.baseLocalUpdatedAt
                                    || !ExternalSyncLogic.localHash(provider, local)
                                            .equals(mapping.baseLocalHash);
                    boolean remoteChangedSinceBase =
                            !remoteDeleted
                                    && (remote.updatedAt > mapping.baseRemoteUpdatedAt
                                            || !ExternalSyncLogic.remoteHash(provider, remote)
                                                    .equals(mapping.baseRemoteHash));
                    long remoteUpdated =
                            remoteAbsent ? mapping.baseRemoteUpdatedAt : remote.updatedAt;
                    ExternalSyncLogic.Decision decision =
                            ExternalSyncLogic.decide(
                                    direction,
                                    local.deleted,
                                    localChangedSinceBase,
                                    local.updatedAt,
                                    remoteDeleted,
                                    remoteChangedSinceBase,
                                    remoteUpdated);
                    if (decision.conflict) conflicts++;
                    try {
                        switch (decision.action) {
                            case ExternalSyncLogic.ACTION_NONE:
                                keptMappings.add(mapping);
                                break;
                            case ExternalSyncLogic.ACTION_DROP_MAPPING:
                                break;
                            case ExternalSyncLogic.ACTION_PULL:
                                {
                                    Task updated = local.copy();
                                    ExternalSyncLogic.applyRemoteToLocal(provider, remote, updated);
                                    db.upsertFromSync(updated);
                                    localByUuid.put(updated.uuid, updated);
                                    mapping.listId = remote.listId;
                                    mapping.baseLocalUpdatedAt = updated.updatedAt;
                                    mapping.baseRemoteUpdatedAt = remote.updatedAt;
                                    mapping.baseLocalHash =
                                            ExternalSyncLogic.localHash(provider, updated);
                                    mapping.baseRemoteHash =
                                            ExternalSyncLogic.remoteHash(provider, remote);
                                    keptMappings.add(mapping);
                                    pulled++;
                                    localChanged = true;
                                    break;
                                }
                            case ExternalSyncLogic.ACTION_PUSH:
                                {
                                    HttpResult r =
                                            http(
                                                    app,
                                                    "PATCH",
                                                    taskUrl(
                                                            provider,
                                                            mapping.listId,
                                                            mapping.remoteId),
                                                    accessToken,
                                                    taskBody(provider, local),
                                                    "application/json");
                                    if (r.code == 404 && absenceTrusted) {
                                        // حُذفت خارجياً بين الجلب والدفع: أعد إنشاءها
                                        String[] ref =
                                                createRemote(
                                                        app,
                                                        provider,
                                                        accessToken,
                                                        mapping.listId,
                                                        local);
                                        mapping.remoteId = ref[0];
                                        mapping.baseRemoteUpdatedAt = Long.parseLong(ref[1]);
                                        createdRemote++;
                                    } else {
                                        requireOk(app, provider, r);
                                        String[] ref = parseCreatedRef(app, provider, r.body);
                                        if (ref != null) {
                                            mapping.baseRemoteUpdatedAt = Long.parseLong(ref[1]);
                                        }
                                        pushed++;
                                    }
                                    mapping.baseLocalUpdatedAt = local.updatedAt;
                                    mapping.baseLocalHash =
                                            ExternalSyncLogic.localHash(provider, local);
                                    mapping.baseRemoteHash = mapping.baseLocalHash;
                                    keptMappings.add(mapping);
                                    break;
                                }
                            case ExternalSyncLogic.ACTION_DELETE_REMOTE:
                                {
                                    HttpResult r =
                                            http(
                                                    app,
                                                    "DELETE",
                                                    taskUrl(
                                                            provider,
                                                            mapping.listId,
                                                            mapping.remoteId),
                                                    accessToken,
                                                    null,
                                                    null);
                                    if (r.code != 404) requireOk(app, provider, r);
                                    deletedRemote++;
                                    // الربط يسقط؛ tombstone المحلي يبقى
                                    break;
                                }
                            case ExternalSyncLogic.ACTION_DELETE_LOCAL:
                                {
                                    Task tombstone = local.copy();
                                    tombstone.deleted = true;
                                    tombstone.updatedAt = Math.max(now, remoteUpdated);
                                    db.upsertFromSync(tombstone);
                                    localByUuid.put(tombstone.uuid, tombstone);
                                    deletedLocal++;
                                    localChanged = true;
                                    break;
                                }
                            case ExternalSyncLogic.ACTION_RECREATE_REMOTE:
                                {
                                    ExternalSyncLogic.RemoteList target =
                                            ensureDefaultList(app, provider, accessToken, pull);
                                    String[] ref =
                                            createRemote(
                                                    app, provider, accessToken, target.id, local);
                                    mapping.listId = target.id;
                                    mapping.remoteId = ref[0];
                                    mapping.baseLocalUpdatedAt = local.updatedAt;
                                    mapping.baseRemoteUpdatedAt = Long.parseLong(ref[1]);
                                    mapping.baseLocalHash =
                                            ExternalSyncLogic.localHash(provider, local);
                                    mapping.baseRemoteHash = mapping.baseLocalHash;
                                    keptMappings.add(mapping);
                                    createdRemote++;
                                    break;
                                }
                            default:
                                keptMappings.add(mapping);
                        }
                    } catch (Exception e) {
                        failures++;
                        keptMappings.add(mapping);
                        if (warnings.size() < 3) {
                            warnings.add(
                                    e.getMessage() == null ? tr(app, "فشل عنصر") : e.getMessage());
                        }
                    }
                }

                // مهام خارجية جديدة غير مربوطة: تنزيل (ما لم يكن رفعاً فقط)
                if (direction != ExternalSyncLogic.DIR_PUSH_ONLY) {
                    for (ExternalSyncLogic.RemoteTask remote : pull.tasks) {
                        if (handledRemoteIds.contains(remote.remoteId)
                                || byRemoteId.containsKey(remote.remoteId)) {
                            continue;
                        }
                        if (remote.deleted) continue;
                        if (remote.title == null || remote.title.trim().isEmpty()) {
                            skipped++;
                            continue;
                        }
                        Task created =
                                ExternalSyncLogic.localFromRemote(
                                        remote, UUID.randomUUID().toString(), now);
                        db.upsertFromSync(created);
                        localByUuid.put(created.uuid, created);
                        ExternalSyncLogic.Mapping mapping =
                                new ExternalSyncLogic.Mapping(
                                        created.uuid, remote.listId, remote.remoteId);
                        mapping.baseLocalUpdatedAt = created.updatedAt;
                        mapping.baseRemoteUpdatedAt = remote.updatedAt;
                        mapping.baseLocalHash = ExternalSyncLogic.localHash(provider, created);
                        mapping.baseRemoteHash = ExternalSyncLogic.remoteHash(provider, remote);
                        keptMappings.add(mapping);
                        pulled++;
                        localChanged = true;
                    }
                }

                // مهام محلية جديدة غير مربوطة: رفع (ما لم يكن تنزيلاً فقط)
                if (direction != ExternalSyncLogic.DIR_PULL_ONLY) {
                    Set<String> mappedUuids = new HashSet<>();
                    for (ExternalSyncLogic.Mapping m : keptMappings) {
                        mappedUuids.add(m.uuid);
                    }
                    int pushesLeft = ExternalSyncLogic.MAX_PUSH_PER_RUN;
                    ExternalSyncLogic.RemoteList target = null;
                    for (Task local : localByUuid.values()) {
                        if (local.deleted || mappedUuids.contains(local.uuid)) {
                            continue;
                        }
                        if (local.title == null || local.title.trim().isEmpty()) continue;
                        if (pushesLeft <= 0) {
                            warnings.add(
                                    tf(
                                            app,
                                            "بلغ الرفع سقف الجولة (%s)؛ الباقي في جولة تالية",
                                            ExternalSyncLogic.MAX_PUSH_PER_RUN));
                            break;
                        }
                        try {
                            if (target == null) {
                                target = ensureDefaultList(app, provider, accessToken, pull);
                            }
                            String[] ref =
                                    createRemote(app, provider, accessToken, target.id, local);
                            ExternalSyncLogic.Mapping mapping =
                                    new ExternalSyncLogic.Mapping(local.uuid, target.id, ref[0]);
                            mapping.baseLocalUpdatedAt = local.updatedAt;
                            mapping.baseRemoteUpdatedAt = Long.parseLong(ref[1]);
                            mapping.baseLocalHash = ExternalSyncLogic.localHash(provider, local);
                            mapping.baseRemoteHash = mapping.baseLocalHash;
                            keptMappings.add(mapping);
                            createdRemote++;
                            pushesLeft--;
                        } catch (Exception e) {
                            failures++;
                            if (warnings.size() < 3) {
                                warnings.add(
                                        e.getMessage() == null
                                                ? tr(app, "فشل رفع مهمة")
                                                : e.getMessage());
                            }
                        }
                    }
                }

                saveMappings(app, provider, keptMappings);
            } finally {
                db.close();
            }

            if (localChanged) {
                TaskActions.refreshSystem(app);
                // الوارد الجديد يستحق الانتشار لملف Drive أيضاً
                SyncManager.markDirty(app);
            }
            StringBuilder msg = new StringBuilder();
            msg.append(
                    tf(
                            app,
                            "مزامنة %s: نُزّلت %s، رُفعت %s، حُذفت خارجياً %s، حُذفت محلياً %s",
                            ExternalSyncLogic.providerNameAr(provider),
                            pulled,
                            pushed + createdRemote,
                            deletedRemote,
                            deletedLocal));
            if (conflicts > 0) {
                msg.append(tf(app, "، تعارضات حُسمت بالأحدث: %s", conflicts));
            }
            if (skipped > 0) {
                msg.append(tf(app, "، تُخطّيت بلا عنوان: %s", skipped));
            }
            if (pull.truncated) {
                msg.append(tr(app, " — تنبيه: الجلب بلغ سقوف القوائم/المهام فهو جزئي"));
            }
            for (String warning : warnings) {
                msg.append("\n• ").append(warning);
            }
            if (failures > 0) {
                msg.append(tf(app, "\nفشل %s عنصر؛ سيُعاد في الجولة التالية", failures));
            }
            outcome.success = failures == 0;
            outcome.message = msg.toString();
            if (outcome.success) {
                prefs(app)
                        .edit()
                        .putLong(key(provider, "last_sync_at"), System.currentTimeMillis())
                        .apply();
            }
            setLastStatus(app, provider, outcome.message);
            return outcome;
        } catch (Exception e) {
            outcome.success = false;
            outcome.message =
                    e.getMessage() == null
                            ? tf(app, "فشلت مزامنة %s", ExternalSyncLogic.providerNameAr(provider))
                            : e.getMessage();
            setLastStatus(app, provider, outcome.message);
            return outcome;
        } finally {
            synchronized (RUNNING) {
                RUNNING.remove(provider);
            }
        }
    }

    private static String[] createRemote(
            Context context, int provider, String accessToken, String listId, Task local)
            throws Exception {
        HttpResult r =
                http(
                        context,
                        "POST",
                        createUrl(provider, listId),
                        accessToken,
                        taskBody(provider, local),
                        "application/json");
        requireOk(context, provider, r);
        String[] ref = parseCreatedRef(context, provider, r.body);
        if (ref == null) {
            throw new IllegalStateException(
                    tf(
                            context,
                            "استجابة إنشاء مهمة بلا معرّف من %s",
                            ExternalSyncLogic.providerNameAr(provider)));
        }
        return ref;
    }

    /** مزامنة كل المتصلين (للخدمة الدورية). يعيد هل نجح الكل. */
    public static boolean syncAllBlocking(Context context) {
        boolean ok = true;
        boolean any = false;
        for (int provider = 0; provider <= 1; provider++) {
            if (isConnected(context, provider) && periodicEnabled(context, provider)) {
                any = true;
                if (!syncBlocking(context, provider).success) ok = false;
            }
        }
        return !any || ok;
    }

    // ================= الجدولة الدورية =================

    /**
     * جدولة/إلغاء الدورية حسب الاتصال والتفعيل. شرط شبكة لأن المزامنة REST حقيقية (بعكس ملف Drive
     * المحلي)، ومرونة ساعة وبتراجع أسي: النظام قد يؤجلها للبطارية، فليست فورية.
     */
    public static boolean schedulePeriodic(Context context) {
        Context app = context.getApplicationContext();
        boolean needed = false;
        for (int provider = 0; provider <= 1; provider++) {
            if (isConnected(app, provider) && periodicEnabled(app, provider)) {
                needed = true;
            }
        }
        try {
            JobScheduler scheduler =
                    (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return false;
            if (!needed) {
                scheduler.cancel(PERIODIC_JOB_ID);
                return true;
            }
            JobInfo job =
                    new JobInfo.Builder(
                                    PERIODIC_JOB_ID,
                                    new ComponentName(app, ExternalSyncJobService.class))
                            .setPeriodic(PERIODIC_INTERVAL_MS, PERIODIC_FLEX_MS)
                            .setPersisted(true)
                            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                            .setBackoffCriteria(15L * 60 * 1000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                            .build();
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
        } catch (Exception e) {
            // غياب إعلان الخدمة في المانيفست قبل الدمج مثلاً
            return false;
        }
    }
}
