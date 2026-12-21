package io.github.asaso.mahami;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * منطق المزامنة الخارجية الخالص (6.12-beta): Google Tasks و Microsoft To Do عبر OAuth 2.0 رسمي +
 * PKCE (S256)، بلا أي اعتماد على أندرويد حتى يُختبر على JVM مباشرة. الشبكة والتخزين والواجهة في
 * {@link ExternalSyncManager} و{@link ExternalSyncUi}.
 *
 * <p>لا مفاتيح مضمّنة إطلاقاً: معرّف العميل (Client ID) يأتي من مشروع المستخدم نفسه (Google Cloud /
 * Microsoft Entra) ويدخله في الشاشة. بدونه الخدمة «غير مفعّلة» ولا تُبنى أي طلبات.
 *
 * <p>إعادة التوجيه (تُفتح في متصفح النظام، لا WebView): - Google: عميل من نوع Android (حزمة
 * io.github.asaso.mahami + بصمة SHA-1 لمفتاح التوقيع) مع تفعيل Custom URI scheme من Advanced Settings،
 * وredirect_uri هو {@code io.github.asaso.mahami:/oauth2redirect} (مخطط reverse-DNS بصيغة
 * com.example.app:/path الموثقة لدى Google). - Microsoft: تسجيل تطبيق عام (public client) مع منصة
 * Android (اسم الحزمة + signature hash) فيولّد Azure إعادة التوجيه {@code
 * msauth://io.github.asaso.mahami/<signature-hash-url-encoded>} ويعرضها التطبيق جاهزة للنسخ من بصمة توقيعه
 * الفعلية.
 *
 * <p>النطاقات أضيق ما يمكن: مهام فقط. Google: https://www.googleapis.com/auth/tasks Microsoft:
 * Tasks.ReadWrite offline_access (الثاني لرمز تحديث).
 */
public final class ExternalSyncLogic {

    private ExternalSyncLogic() {}

    public static final int PROVIDER_GOOGLE = 0;
    public static final int PROVIDER_MICROSOFT = 1;

    public static final int DIR_TWO_WAY = 0;
    public static final int DIR_PULL_ONLY = 1;
    public static final int DIR_PUSH_ONLY = 2;

    public static final String GOOGLE_SCOPE = "https://www.googleapis.com/auth/tasks";
    public static final String MICROSOFT_SCOPE = "Tasks.ReadWrite offline_access";

    public static final String GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    public static final String GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
    public static final String GOOGLE_REVOKE_URL = "https://oauth2.googleapis.com/revoke";
    public static final String GOOGLE_API_BASE = "https://tasks.googleapis.com/tasks/v1";

    public static final String MICROSOFT_AUTH_URL =
            "https://login.microsoftonline.com/common/oauth2/v2.0/authorize";
    public static final String MICROSOFT_TOKEN_URL =
            "https://login.microsoftonline.com/common/oauth2/v2.0/token";
    public static final String MICROSOFT_API_BASE = "https://graph.microsoft.com/v1.0";

    public static final String GOOGLE_REDIRECT_URI = "io.github.asaso.mahami:/oauth2redirect";
    public static final String MICROSOFT_REDIRECT_PREFIX = "msauth://io.github.asaso.mahami/";

    /** سقوف حماية لجولة مزامنة واحدة (تُذكر للمستخدم بصراحة). */
    public static final int MAX_LISTS = 50;

    public static final int MAX_TASKS_PER_LIST = 2000;
    public static final int MAX_TASKS_TOTAL = 5000;
    public static final int MAX_PUSH_PER_RUN = 500;
    public static final int MAX_TITLE_CHARS = 1024; // حد Google Tasks
    public static final int MAX_NOTES_CHARS = 8192; // حد Google Tasks

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    public static String providerNameAr(int provider) {
        return provider == PROVIDER_GOOGLE ? "Google Tasks" : "Microsoft To Do";
    }

    public static String providerKey(int provider) {
        return provider == PROVIDER_GOOGLE ? "google" : "microsoft";
    }

    public static String scopeFor(int provider) {
        return provider == PROVIDER_GOOGLE ? GOOGLE_SCOPE : MICROSOFT_SCOPE;
    }

    // ================= PKCE وstate =================

    private static final char[] B64URL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();

    /** base64url بلا حشوة (RFC 7636). */
    public static String base64Url(byte[] bytes) {
        StringBuilder sb = new StringBuilder((bytes.length * 4 + 2) / 3);
        int i = 0;
        while (i + 3 <= bytes.length) {
            int v =
                    ((bytes[i] & 0xff) << 16)
                            | ((bytes[i + 1] & 0xff) << 8)
                            | (bytes[i + 2] & 0xff);
            sb.append(B64URL[(v >> 18) & 63])
                    .append(B64URL[(v >> 12) & 63])
                    .append(B64URL[(v >> 6) & 63])
                    .append(B64URL[v & 63]);
            i += 3;
        }
        int rem = bytes.length - i;
        if (rem == 1) {
            int v = (bytes[i] & 0xff) << 16;
            sb.append(B64URL[(v >> 18) & 63]).append(B64URL[(v >> 12) & 63]);
        } else if (rem == 2) {
            int v = ((bytes[i] & 0xff) << 16) | ((bytes[i + 1] & 0xff) << 8);
            sb.append(B64URL[(v >> 18) & 63])
                    .append(B64URL[(v >> 12) & 63])
                    .append(B64URL[(v >> 6) & 63]);
        }
        return sb.toString();
    }

    /** code_verifier: 32 بايتاً عشوائياً آمناً => 43 حرفاً (الحد الأدنى RFC). */
    public static String generateVerifier(SecureRandom random) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return base64Url(bytes);
    }

    /** state ضد CSRF: 24 بايتاً عشوائياً. */
    public static String generateState(SecureRandom random) {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return base64Url(bytes);
    }

    /** code_challenge بطريقة S256 فقط (لا plain أبداً). */
    public static String challengeS256(String verifier) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return base64Url(digest.digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 غير متاح", e);
        }
    }

    public static boolean isValidVerifier(String verifier) {
        if (verifier == null || verifier.length() < 43 || verifier.length() > 128) return false;
        for (int i = 0; i < verifier.length(); i++) {
            char c = verifier.charAt(i);
            boolean ok =
                    (c >= 'A' && c <= 'Z')
                            || (c >= 'a' && c <= 'z')
                            || (c >= '0' && c <= '9')
                            || c == '-'
                            || c == '.'
                            || c == '_'
                            || c == '~';
            if (!ok) return false;
        }
        return true;
    }

    /** مقارنة ثابتة الزمن تقريباً لقيمة state العائدة. */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        int diff = a.length() ^ b.length();
        int n = Math.max(a.length(), b.length());
        for (int i = 0; i < n; i++) {
            char ca = i < a.length() ? a.charAt(i) : 0;
            char cb = i < b.length() ? b.charAt(i) : 0;
            diff |= ca ^ cb;
        }
        return diff == 0;
    }

    // ================= معرّف العميل وإعادة التوجيه =================

    /**
     * تحقق شكلي من معرّف عميل أدخله المستخدم. يعيد رسالة خطأ عربية أو null إن بدا سليماً. لا يتحقق
     * من وجوده لدى المزوّد (ذلك عند أول تفويض) ولا يقبل سرّ عميل (client secret) ملصوقاً بالخطأ.
     */
    public static String clientIdErrorAr(int provider, String clientId) {
        return clientIdError(provider, clientId, "ar");
    }

    public static String clientIdError(int provider, String clientId, String lang) {
        String id = clientId == null ? "" : clientId.trim();
        if (id.isEmpty()) return tr(lang, "أدخل معرّف العميل أولاً");
        if (id.length() > 200 || id.indexOf(' ') >= 0 || id.indexOf('\n') >= 0) {
            return tr(
                    lang,
                    "معرّف العميل يبدو غير صالح (طويل أو يحوي مسافات). الصق المعرّف وحده، لا سرّ"
                        + " العميل");
        }
        if (provider == PROVIDER_GOOGLE) {
            if (!id.endsWith(".apps.googleusercontent.com")) {
                return tr(
                        lang,
                        "معرّف عميل Google ينتهي عادة بـ .apps.googleusercontent.com — تأكد أنك"
                            + " نسخت معرّف عميل Android من Google Cloud Console");
            }
            String head = id.substring(0, id.length() - ".apps.googleusercontent.com".length());
            if (head.length() < 10 || !head.matches("[A-Za-z0-9-]+")) {
                return tr(lang, "معرّف عميل Google يبدو ناقصاً أو مشوّهاً");
            }
            return null;
        }
        if (!id.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
                        + "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            return tr(
                    lang,
                    "معرّف تطبيق Microsoft (Application/client ID) يكون بصيغة GUID مثل"
                        + " 00000000-0000-0000-0000-000000000000");
        }
        return null;
    }

    /** إعادة توجيه Microsoft من بصمة التوقيع (base64 SHA-1) كما يولّدها Azure. */
    public static String microsoftRedirectUri(String signatureHashBase64) {
        return MICROSOFT_REDIRECT_PREFIX
                + pctEncode(signatureHashBase64 == null ? "" : signatureHashBase64.trim());
    }

    public static String redirectUriFor(int provider, String signatureHashBase64) {
        return provider == PROVIDER_GOOGLE
                ? GOOGLE_REDIRECT_URI
                : microsoftRedirectUri(signatureHashBase64);
    }

    // ================= بناء الروابط والنماذج =================

    public static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return "";
        }
    }

    /** ترميز مئوي صارم لمقاطع المسار (لا + للمسافة). */
    public static String pctEncode(String value) {
        StringBuilder sb = new StringBuilder();
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            int c = b & 0xff;
            boolean unreserved =
                    (c >= 'A' && c <= 'Z')
                            || (c >= 'a' && c <= 'z')
                            || (c >= '0' && c <= '9')
                            || c == '-'
                            || c == '_'
                            || c == '.'
                            || c == '~';
            if (unreserved) sb.append((char) c);
            else sb.append('%').append(String.format(Locale.US, "%02X", c));
        }
        return sb.toString();
    }

    public static String pctDecode(String value) {
        if (value == null) return "";
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    /** رابط التفويض الذي يُفتح في متصفح النظام. */
    public static String buildAuthUrl(
            int provider, String clientId, String redirectUri, String state, String codeChallenge) {
        StringBuilder sb =
                new StringBuilder(
                        provider == PROVIDER_GOOGLE ? GOOGLE_AUTH_URL : MICROSOFT_AUTH_URL);
        sb.append("?client_id=").append(urlEncode(clientId.trim()));
        sb.append("&response_type=code");
        sb.append("&redirect_uri=").append(urlEncode(redirectUri));
        sb.append("&scope=").append(urlEncode(scopeFor(provider)));
        sb.append("&state=").append(urlEncode(state));
        sb.append("&code_challenge=").append(urlEncode(codeChallenge));
        sb.append("&code_challenge_method=S256");
        if (provider == PROVIDER_GOOGLE) {
            // offline + consent: بدونهما قد لا يصل refresh token
            sb.append("&access_type=offline&prompt=consent");
        } else {
            sb.append("&response_mode=query&prompt=select_account");
        }
        return sb.toString();
    }

    /** جسم application/x-www-form-urlencoded لطلب الرمز/التحديث. */
    public static String buildTokenForm(
            int provider,
            String clientId,
            String redirectUri,
            String code,
            String codeVerifier,
            String refreshToken) {
        StringBuilder sb = new StringBuilder();
        sb.append("client_id=").append(urlEncode(clientId.trim()));
        if (refreshToken != null && !refreshToken.isEmpty()) {
            sb.append("&grant_type=refresh_token");
            sb.append("&refresh_token=").append(urlEncode(refreshToken));
            if (provider == PROVIDER_MICROSOFT) {
                sb.append("&scope=").append(urlEncode(MICROSOFT_SCOPE));
            }
        } else {
            sb.append("&grant_type=authorization_code");
            sb.append("&code=").append(urlEncode(code));
            sb.append("&redirect_uri=").append(urlEncode(redirectUri));
            sb.append("&code_verifier=").append(urlEncode(codeVerifier));
            if (provider == PROVIDER_MICROSOFT) {
                sb.append("&scope=").append(urlEncode(MICROSOFT_SCOPE));
            }
        }
        return sb.toString();
    }

    /**
     * تحليل معلمات إعادة التوجيه العائدة (code/state/error) من نص الرابط كاملاً، دون اعتماد على
     * android.net.Uri.
     */
    public static Map<String, String> parseRedirectParams(String uri) {
        Map<String, String> out = new LinkedHashMap<>();
        if (uri == null) return out;
        int q = uri.indexOf('?');
        int hash = uri.indexOf('#');
        String query = null;
        if (q >= 0) query = uri.substring(q + 1, hash > q ? hash : uri.length());
        else if (hash >= 0) query = uri.substring(hash + 1);
        if (query == null || query.isEmpty()) return out;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = pctDecode(pair.substring(0, eq));
            String value;
            try {
                value = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
            } catch (Exception e) {
                value = pair.substring(eq + 1);
            }
            out.put(key, value);
        }
        return out;
    }

    /** هل هذا الرابط إعادة توجيه تخصّنا لهذا المزوّد؟ */
    public static boolean isOurRedirect(int provider, String uri) {
        if (uri == null) return false;
        if (provider == PROVIDER_GOOGLE) {
            return uri.startsWith("io.github.asaso.mahami:/oauth2redirect")
                    || uri.startsWith("io.github.asaso.mahami://oauth2redirect");
        }
        return uri.startsWith(MICROSOFT_REDIRECT_PREFIX);
    }

    // ================= JSON محدود =================

    /**
     * محلّل JSON صغير بحدود (عمق/عناصر/طول نص) لاستجابات المزوّدين وملفات الجسر، حتى لا تُسقط
     * استجابة شاذة التطبيق. يعيد Map/List/String/Double/Boolean/null ويرمي
     * IllegalArgumentException.
     */
    public static Object parseJson(String text) {
        return parseJson(text, "ar");
    }

    public static Object parseJson(String text, String lang) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "JSON فارغ"));
        }
        if (text.length() > 8 * 1024 * 1024) {
            throw new IllegalArgumentException(tr(lang, "JSON أطول من الحد المسموح"));
        }
        JsonParser parser = new JsonParser(text, lang);
        Object value = parser.parseValue(0);
        parser.skipWs();
        if (parser.pos != text.length()) {
            throw new IllegalArgumentException(
                    f(lang, "محتوى زائد بعد JSON عند الموضع %s", parser.pos));
        }
        return value;
    }

    private static final class JsonParser {
        private static final int MAX_DEPTH = 40;
        private static final int MAX_ITEMS = 200000;
        private static final int MAX_STRING = 1024 * 1024;
        private final String s;
        private final String lang;
        private int pos;
        private int items;

        JsonParser(String s) {
            this(s, "ar");
        }

        JsonParser(String s, String lang) {
            this.s = s;
            this.lang = lang;
        }

        private IllegalArgumentException fail(String msg) {
            return new IllegalArgumentException(f(lang, "%s عند الموضع %s", tr(lang, msg), pos));
        }

        private String f(String template, Object... args) {
            return ExternalSyncLogic.f(lang, template, args);
        }

        void skipWs() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
                else break;
            }
        }

        Object parseValue(int depth) {
            if (depth > MAX_DEPTH) throw fail("تداخل JSON أعمق من المسموح");
            if (++items > MAX_ITEMS) throw fail("عناصر JSON أكثر من المسموح");
            skipWs();
            if (pos >= s.length()) throw fail("نهاية مفاجئة");
            char c = s.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't') {
                expect("true");
                return Boolean.TRUE;
            }
            if (c == 'f') {
                expect("false");
                return Boolean.FALSE;
            }
            if (c == 'n') {
                expect("null");
                return null;
            }
            return parseNumber();
        }

        private void expect(String literal) {
            if (!s.regionMatches(pos, literal, 0, literal.length())) {
                throw fail("قيمة غير متوقعة");
            }
            pos += literal.length();
        }

        private Map<String, Object> parseObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipWs();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != '"') {
                    throw fail("مفتاح كائن غير نصي");
                }
                String key = parseString();
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != ':') throw fail("ينقص ':'");
                pos++;
                map.put(key, parseValue(depth + 1));
                skipWs();
                if (pos >= s.length()) throw fail("نهاية مفاجئة في كائن");
                char c = s.charAt(pos++);
                if (c == '}') return map;
                if (c != ',') throw fail("ينقص ',' أو '}'");
            }
        }

        private List<Object> parseArray(int depth) {
            List<Object> list = new ArrayList<>();
            pos++;
            skipWs();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue(depth + 1));
                skipWs();
                if (pos >= s.length()) throw fail("نهاية مفاجئة في قائمة");
                char c = s.charAt(pos++);
                if (c == ']') return list;
                if (c != ',') throw fail("ينقص ',' أو ']'");
            }
        }

        private String parseString() {
            StringBuilder sb = new StringBuilder();
            pos++; // "
            while (true) {
                if (pos >= s.length()) throw fail("نص غير منتهٍ");
                if (sb.length() > MAX_STRING) throw fail("نص JSON أطول من المسموح");
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= s.length()) throw fail("هروب غير مكتمل");
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            if (pos + 4 > s.length()) throw fail("\\u غير مكتمل");
                            try {
                                sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw fail("\\u غير صالح");
                            }
                            pos += 4;
                            break;
                        default:
                            throw fail(f("هروب غير معروف \\%s", e));
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Double parseNumber() {
            int start = pos;
            while (pos < s.length() && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) pos++;
            if (start == pos) throw fail("قيمة غير متوقعة");
            try {
                return Double.valueOf(s.substring(start, pos));
            } catch (NumberFormatException e) {
                throw fail("رقم غير صالح");
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asList(Object value) {
        return value instanceof List ? (List<Object>) value : null;
    }

    public static String asString(Object value) {
        return value instanceof String ? (String) value : null;
    }

    public static String str(Map<String, Object> map, String key) {
        return map == null ? null : asString(map.get(key));
    }

    public static boolean bool(Map<String, Object> map, String key) {
        Object v = map == null ? null : map.get(key);
        return v instanceof Boolean && (Boolean) v;
    }

    // ================= الرموز =================

    public static final class TokenSet {
        public String accessToken;
        public String refreshToken; // قد يغيب عند تحديث Google
        public long expiresInSeconds;
        public String scope;
        public String error;
        public String errorDescription;

        public boolean ok() {
            return accessToken != null && !accessToken.isEmpty();
        }
    }

    public static TokenSet parseTokenResponse(String json) {
        return parseTokenResponse(json, "ar");
    }

    public static TokenSet parseTokenResponse(String json, String lang) {
        TokenSet out = new TokenSet();
        Map<String, Object> map = asMap(parseJson(json, lang));
        if (map == null) {
            throw new IllegalArgumentException(tr(lang, "استجابة رمز غير متوقعة"));
        }
        out.accessToken = str(map, "access_token");
        out.refreshToken = str(map, "refresh_token");
        out.scope = str(map, "scope");
        Object expires = map.get("expires_in");
        out.expiresInSeconds = expires instanceof Number ? ((Number) expires).longValue() : 3600L;
        out.error = str(map, "error");
        out.errorDescription = str(map, "error_description");
        return out;
    }

    /** رسالة خطأ API مختصرة آمنة للعرض (بلا رموز ولا محتوى مهام). */
    public static String apiErrorAr(int provider, int httpCode, String body) {
        return apiError(provider, httpCode, body, "ar");
    }

    public static String apiError(int provider, int httpCode, String body, String lang) {
        String detail = "";
        try {
            Map<String, Object> map = asMap(parseJson(body, lang));
            if (map != null) {
                Map<String, Object> err = asMap(map.get("error"));
                if (err != null) {
                    String msg = str(err, "message");
                    String code = str(err, "code");
                    if (msg != null) detail = msg;
                    else if (code != null) detail = code;
                } else if (str(map, "error") != null) {
                    detail = str(map, "error");
                    String desc = str(map, "error_description");
                    if (desc != null) detail += ": " + desc;
                }
            }
        } catch (Exception ignored) {
            // جسم غير JSON: نكتفي برمز HTTP
        }
        detail = AiLogic.redactSecrets(detail);
        if (detail.length() > 220) detail = detail.substring(0, 220) + "…";
        String base;
        if (httpCode == 401 || httpCode == 403) {
            base =
                    f(
                            lang,
                            "رفض %s التفويض (%s). قد يكون النطاق غير ممنوح أو الرمز منتهياً؛ أعد"
                                + " الاتصال",
                            providerNameAr(provider),
                            httpCode);
        } else if (httpCode == 404) {
            base =
                    f(
                            lang,
                            "لم يجد %s القائمة/المهمة (404)؛ ربما حُذفت من هناك",
                            providerNameAr(provider));
        } else if (httpCode == 429) {
            base = f(lang, "حدّ معدل الطلبات لدى %s (429)؛ حاول لاحقاً", providerNameAr(provider));
        } else if (httpCode >= 500) {
            base = f(lang, "خطأ خادم لدى %s (%s)؛ حاول لاحقاً", providerNameAr(provider), httpCode);
        } else {
            base = f(lang, "خطأ من %s (%s)", providerNameAr(provider), httpCode);
        }
        return detail.isEmpty() ? base : base + " — " + detail;
    }

    // ================= التواريخ =================

    /** تنسيق لحظة RFC3339 UTC بمللي ثانية. */
    public static String formatInstantUtc(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(epochMs));
    }

    /**
     * تحليل لحظة ISO/RFC3339: مع Z أو إزاحة، أو بلا منطقة فتُفسَّر في tzIdIfNoOffset (حقل timeZone
     * لدى Microsoft) وإلا UTC. يعيد 0 عند الفشل.
     */
    public static long parseInstant(String text, String tzIdIfNoOffset) {
        if (text == null) return 0;
        String s = text.trim();
        if (s.length() < 19) return 0;
        try {
            String datePart = s.substring(0, 10);
            String timePart = s.substring(11, 19);
            long fractionMs = 0;
            int idx = 19;
            if (idx < s.length() && s.charAt(idx) == '.') {
                int end = idx + 1;
                while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
                String frac = s.substring(idx + 1, end);
                if (!frac.isEmpty()) {
                    String padded = (frac + "000").substring(0, 3);
                    fractionMs = Long.parseLong(padded);
                }
                idx = end;
            }
            String offset = idx < s.length() ? s.substring(idx).trim() : "";
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            f.setLenient(false);
            if (offset.isEmpty()) {
                TimeZone tz =
                        tzIdIfNoOffset == null
                                ? TimeZone.getTimeZone("UTC")
                                : TimeZone.getTimeZone(tzIdIfNoOffset);
                f.setTimeZone(tz);
                return f.parse(datePart + " " + timePart).getTime() + fractionMs;
            }
            if (offset.equals("Z") || offset.equals("z")) {
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                return f.parse(datePart + " " + timePart).getTime() + fractionMs;
            }
            // ±HH:MM أو ±HHMM أو ±HH
            String sign = offset.substring(0, 1);
            String digits = offset.substring(1).replace(":", "");
            if (digits.length() == 2) digits += "00";
            if (digits.length() != 4) return 0;
            int oh = Integer.parseInt(digits.substring(0, 2));
            int om = Integer.parseInt(digits.substring(2, 4));
            long offsetMs = (oh * 60L + om) * 60000L;
            if ("-".equals(sign)) offsetMs = -offsetMs;
            else if (!"+".equals(sign)) return 0;
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(datePart + " " + timePart).getTime() + fractionMs - offsetMs;
        } catch (Exception e) {
            return 0;
        }
    }

    public static boolean isValidDueDate(String dueDate) {
        if (dueDate == null || !dueDate.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return false;
        }
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            f.parse(dueDate);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** تاريخ الاستحقاق من قيمة due لدى Google (تاريخ فقط، الوقت يُهمل). */
    public static String dueDateFromGoogle(String due) {
        if (due == null || due.length() < 10) return null;
        String date = due.substring(0, 10);
        return isValidDueDate(date) ? date : null;
    }

    // ================= نموذج المهمة الخارجية =================

    public static final class RemoteList {
        public String id;
        public String title;
        public boolean isDefault;
    }

    public static final class RemoteTask {
        public String listId;
        public String listTitle;
        public String remoteId;
        public String title = "";
        public String notes = "";
        public boolean done;
        public boolean deleted;
        public String dueDate; // yyyy-MM-dd أو null
        public int priority = -1; // -1 = المزوّد لا يعرفها (Google)
        public String tags = ""; // Microsoft categories
        public boolean hasReminder; // Microsoft فقط
        public long reminderAt;
        public long completedAt;
        public long createdAt;
        public long updatedAt;
    }

    public static final class ListPage {
        public final List<RemoteList> lists = new ArrayList<>();
        public String nextPageToken; // Google
        public String nextLink; // Microsoft
    }

    public static final class TaskPage {
        public final List<RemoteTask> tasks = new ArrayList<>();
        public String nextPageToken;
        public String nextLink;
    }

    // ---------- Google ----------

    public static ListPage parseGoogleLists(String json) {
        return parseGoogleLists(json, "ar");
    }

    public static ListPage parseGoogleLists(String json, String lang) {
        ListPage page = new ListPage();
        Map<String, Object> root = asMap(parseJson(json, lang));
        if (root == null) {
            throw new IllegalArgumentException(tr(lang, "استجابة قوائم غير متوقعة"));
        }
        page.nextPageToken = str(root, "nextPageToken");
        List<Object> items = asList(root.get("items"));
        if (items != null) {
            for (Object item : items) {
                Map<String, Object> m = asMap(item);
                if (m == null || str(m, "id") == null) continue;
                RemoteList list = new RemoteList();
                list.id = str(m, "id");
                list.title = str(m, "title") == null ? "" : str(m, "title");
                page.lists.add(list);
            }
        }
        if (!page.lists.isEmpty()) page.lists.get(0).isDefault = true;
        return page;
    }

    public static TaskPage parseGoogleTasks(String json, String listId, String listTitle) {
        return parseGoogleTasks(json, listId, listTitle, "ar");
    }

    public static TaskPage parseGoogleTasks(
            String json, String listId, String listTitle, String lang) {
        TaskPage page = new TaskPage();
        Map<String, Object> root = asMap(parseJson(json, lang));
        if (root == null) {
            throw new IllegalArgumentException(tr(lang, "استجابة مهام غير متوقعة"));
        }
        page.nextPageToken = str(root, "nextPageToken");
        List<Object> items = asList(root.get("items"));
        if (items != null) {
            for (Object item : items) {
                Map<String, Object> m = asMap(item);
                if (m == null || str(m, "id") == null) continue;
                RemoteTask t = new RemoteTask();
                t.listId = listId;
                t.listTitle = listTitle;
                t.remoteId = str(m, "id");
                t.title = str(m, "title") == null ? "" : str(m, "title");
                t.notes = str(m, "notes") == null ? "" : str(m, "notes");
                t.done = "completed".equals(str(m, "status"));
                t.deleted = bool(m, "deleted");
                t.dueDate = dueDateFromGoogle(str(m, "due"));
                t.completedAt = parseInstant(str(m, "completed"), "UTC");
                t.updatedAt = parseInstant(str(m, "updated"), "UTC");
                t.createdAt = t.updatedAt;
                page.tasks.add(t);
            }
        }
        return page;
    }

    /** جسم إنشاء/تحديث مهمة Google (PATCH جزئي لكنه كامل الحقول المعروفة). */
    public static String buildGoogleTaskJson(Task task) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"title\":")
                .append(
                        SyncJson.quote(
                                clip(
                                        task.title == null ? "" : task.title.trim(),
                                        MAX_TITLE_CHARS)));
        sb.append(",\"notes\":")
                .append(
                        SyncJson.quote(
                                clip(task.notes == null ? "" : task.notes, MAX_NOTES_CHARS)));
        sb.append(",\"status\":").append(SyncJson.quote(task.done ? "completed" : "needsAction"));
        if (task.dueDate != null && isValidDueDate(task.dueDate)) {
            sb.append(",\"due\":").append(SyncJson.quote(task.dueDate + "T00:00:00.000Z"));
        } else {
            sb.append(",\"due\":null");
        }
        if (task.done && task.completedAt > 0) {
            sb.append(",\"completed\":").append(SyncJson.quote(formatInstantUtc(task.completedAt)));
        } else if (!task.done) {
            sb.append(",\"completed\":null");
        }
        return sb.append('}').toString();
    }

    // ---------- Microsoft ----------

    public static ListPage parseMicrosoftLists(String json) {
        return parseMicrosoftLists(json, "ar");
    }

    public static ListPage parseMicrosoftLists(String json, String lang) {
        ListPage page = new ListPage();
        Map<String, Object> root = asMap(parseJson(json, lang));
        if (root == null) {
            throw new IllegalArgumentException(tr(lang, "استجابة قوائم غير متوقعة"));
        }
        page.nextLink = str(root, "@odata.nextLink");
        List<Object> items = asList(root.get("value"));
        if (items != null) {
            for (Object item : items) {
                Map<String, Object> m = asMap(item);
                if (m == null || str(m, "id") == null) continue;
                RemoteList list = new RemoteList();
                list.id = str(m, "id");
                list.title = str(m, "displayName") == null ? "" : str(m, "displayName");
                list.isDefault = "defaultList".equals(str(m, "wellknownListName"));
                page.lists.add(list);
            }
        }
        boolean anyDefault = false;
        for (RemoteList l : page.lists) if (l.isDefault) anyDefault = true;
        if (!anyDefault && !page.lists.isEmpty()) {
            page.lists.get(0).isDefault = true;
        }
        return page;
    }

    public static TaskPage parseMicrosoftTasks(String json, String listId, String listTitle) {
        return parseMicrosoftTasks(json, listId, listTitle, "ar");
    }

    public static TaskPage parseMicrosoftTasks(
            String json, String listId, String listTitle, String lang) {
        TaskPage page = new TaskPage();
        Map<String, Object> root = asMap(parseJson(json, lang));
        if (root == null) {
            throw new IllegalArgumentException(tr(lang, "استجابة مهام غير متوقعة"));
        }
        page.nextLink = str(root, "@odata.nextLink");
        List<Object> items = asList(root.get("value"));
        if (items != null) {
            for (Object item : items) {
                Map<String, Object> m = asMap(item);
                if (m == null || str(m, "id") == null) continue;
                RemoteTask t = new RemoteTask();
                t.listId = listId;
                t.listTitle = listTitle;
                t.remoteId = str(m, "id");
                t.title = str(m, "title") == null ? "" : str(m, "title");
                Map<String, Object> body = asMap(m.get("body"));
                String content = body == null ? null : str(body, "content");
                String contentType = body == null ? null : str(body, "contentType");
                t.notes =
                        content == null
                                ? ""
                                : ("html".equalsIgnoreCase(contentType)
                                        ? stripHtml(content)
                                        : content);
                t.done = "completed".equals(str(m, "status"));
                String importance = str(m, "importance");
                t.priority = "high".equals(importance) ? 2 : "low".equals(importance) ? 0 : 1;
                Map<String, Object> due = asMap(m.get("dueDateTime"));
                if (due != null) {
                    String dt = str(due, "dateTime");
                    if (dt != null && dt.length() >= 10 && isValidDueDate(dt.substring(0, 10))) {
                        t.dueDate = dt.substring(0, 10);
                    }
                }
                List<Object> categories = asList(m.get("categories"));
                if (categories != null) {
                    StringBuilder tags = new StringBuilder();
                    for (Object c : categories) {
                        if (c instanceof String && !((String) c).trim().isEmpty()) {
                            if (tags.length() > 0) tags.append(',');
                            tags.append(((String) c).trim());
                        }
                    }
                    t.tags = tags.toString();
                }
                t.hasReminder = true;
                Map<String, Object> reminder = asMap(m.get("reminderDateTime"));
                if (bool(m, "isReminderOn") && reminder != null) {
                    t.reminderAt =
                            parseInstant(str(reminder, "dateTime"), str(reminder, "timeZone"));
                }
                Map<String, Object> completed = asMap(m.get("completedDateTime"));
                if (completed != null) {
                    t.completedAt =
                            parseInstant(str(completed, "dateTime"), str(completed, "timeZone"));
                }
                t.createdAt = parseInstant(str(m, "createdDateTime"), "UTC");
                t.updatedAt = parseInstant(str(m, "lastModifiedDateTime"), "UTC");
                if (t.updatedAt <= 0) t.updatedAt = t.createdAt;
                page.tasks.add(t);
            }
        }
        return page;
    }

    /** إزالة وسوم HTML أساسية من ملاحظات To Do (نص فقط، لا تنفيذ). */
    public static String stripHtml(String html) {
        if (html == null) return "";
        String text =
                html.replaceAll("(?i)<br\\s*/?>", "\n")
                        .replaceAll("(?i)</p\\s*>", "\n")
                        .replaceAll("<[^>]+>", "");
        text =
                text.replace("&nbsp;", " ")
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&quot;", "\"")
                        .replace("&#39;", "'")
                        .replace("&amp;", "&");
        return text.trim();
    }

    /**
     * جسم إنشاء/تحديث مهمة Microsoft Graph. tzId منطقة الجهاز حتى يظهر تاريخ الاستحقاق/التذكير كما
     * كتبه المستخدم محلياً.
     */
    public static String buildMicrosoftTaskJson(Task task, String tzId) {
        String tz = tzId == null || tzId.isEmpty() ? "UTC" : tzId;
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"title\":")
                .append(
                        SyncJson.quote(
                                clip(
                                        task.title == null ? "" : task.title.trim(),
                                        MAX_TITLE_CHARS)));
        sb.append(",\"body\":{\"contentType\":\"text\",\"content\":")
                .append(SyncJson.quote(clip(task.notes == null ? "" : task.notes, MAX_NOTES_CHARS)))
                .append('}');
        sb.append(",\"status\":").append(SyncJson.quote(task.done ? "completed" : "notStarted"));
        sb.append(",\"importance\":")
                .append(
                        SyncJson.quote(
                                task.priority >= 2
                                        ? "high"
                                        : task.priority <= 0 ? "low" : "normal"));
        if (task.dueDate != null && isValidDueDate(task.dueDate)) {
            sb.append(",\"dueDateTime\":{\"dateTime\":")
                    .append(SyncJson.quote(task.dueDate + "T00:00:00.0000000"))
                    .append(",\"timeZone\":")
                    .append(SyncJson.quote(tz))
                    .append('}');
        } else {
            sb.append(",\"dueDateTime\":null");
        }
        sb.append(",\"categories\":[");
        List<String> tags = splitTags(task.tags);
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(SyncJson.quote(tags.get(i)));
        }
        sb.append(']');
        if (task.reminderAt > 0 && !task.done) {
            sb.append(",\"isReminderOn\":true,\"reminderDateTime\":{\"dateTime\":")
                    .append(SyncJson.quote(formatLocalDateTime(task.reminderAt, tz)))
                    .append(",\"timeZone\":")
                    .append(SyncJson.quote(tz))
                    .append('}');
        } else {
            sb.append(",\"isReminderOn\":false,\"reminderDateTime\":null");
        }
        return sb.append('}').toString();
    }

    public static String formatLocalDateTime(long epochMs, String tzId) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSSSSS", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(tzId == null || tzId.isEmpty() ? "UTC" : tzId));
        return f.format(new Date(epochMs));
    }

    public static List<String> splitTags(String tags) {
        List<String> out = new ArrayList<>();
        if (tags == null) return out;
        for (String part : tags.split("[,،]")) {
            String clean = part.trim();
            if (!clean.isEmpty() && !out.contains(clean)) out.add(clean);
        }
        return out;
    }

    public static String clip(String text, int maxChars) {
        if (text == null) return "";
        return text.length() <= maxChars ? text : text.substring(0, maxChars);
    }

    // ================= التطبيق على مهمة محلية =================

    /**
     * يطبّق حقول المهمة الخارجية على نسخة محلية مع الحفاظ على الحقول المحلية فقط
     * (مشروع/خطوات/تكرار/تركيز/مرفقات، وأولوية وتصنيف وتذكير حيث لا يعرفها المزوّد). لا يغيّر uuid
     * ولا id.
     */
    public static void applyRemoteToLocal(int provider, RemoteTask remote, Task local) {
        local.title =
                remote.title == null || remote.title.trim().isEmpty()
                        ? local.title
                        : remote.title.trim();
        local.notes = remote.notes == null ? "" : remote.notes;
        local.done = remote.done;
        local.deleted = false;
        local.dueDate = remote.dueDate;
        if (remote.priority >= 0) local.priority = remote.priority;
        if (provider == PROVIDER_MICROSOFT) {
            // وسوم Microsoft مرجعها الخادم، بما فيها مسحها كلها
            local.tags = remote.tags == null ? "" : remote.tags;
        } else if (remote.tags != null && !remote.tags.isEmpty()) {
            local.tags = remote.tags;
        }
        if (remote.hasReminder) local.reminderAt = remote.reminderAt;
        local.completedAt =
                remote.done ? (remote.completedAt > 0 ? remote.completedAt : local.completedAt) : 0;
        if ((local.category == null || local.category.trim().isEmpty())
                && remote.listTitle != null
                && !remote.listTitle.trim().isEmpty()) {
            local.category = remote.listTitle.trim();
        }
        if (remote.createdAt > 0 && (local.createdAt <= 0 || remote.createdAt < local.createdAt)) {
            local.createdAt = remote.createdAt;
        }
        if (remote.updatedAt > 0) local.updatedAt = remote.updatedAt;
    }

    /** مهمة محلية جديدة من مهمة خارجية (أول تنزيل). */
    public static Task localFromRemote(RemoteTask remote, String uuid, long now) {
        Task t = new Task();
        t.uuid = uuid;
        t.title =
                remote.title == null || remote.title.trim().isEmpty()
                        ? "مهمة بلا عنوان"
                        : remote.title.trim();
        t.notes = remote.notes == null ? "" : remote.notes;
        t.priority = remote.priority >= 0 ? remote.priority : 1;
        t.dueDate = remote.dueDate;
        t.done = remote.done;
        t.deleted = false;
        t.createdAt = remote.createdAt > 0 ? remote.createdAt : now;
        t.updatedAt = remote.updatedAt > 0 ? remote.updatedAt : t.createdAt;
        t.completedAt = remote.done ? remote.completedAt : 0;
        t.reminderAt = remote.hasReminder ? remote.reminderAt : 0;
        t.recurrence = "none";
        t.recurrenceInterval = 1;
        t.category = remote.listTitle == null ? "" : remote.listTitle.trim();
        t.tags = remote.tags == null ? "" : remote.tags;
        t.project = "";
        t.attachmentNames = "";
        t.subtasks = new ArrayList<>();
        return t;
    }

    // ================= بصمة المحتوى وكشف التغيّر =================

    /** بصمة الحقول القابلة للمزامنة لدى المزوّد (لكشف تغيّر فعلي). */
    public static String contentHash(
            int provider,
            String title,
            String notes,
            boolean done,
            String dueDate,
            int priority,
            String tags,
            long reminderAt) {
        StringBuilder sb = new StringBuilder();
        sb.append(title == null ? "" : title.trim()).append('\u0001');
        sb.append(notes == null ? "" : notes).append('\u0001');
        sb.append(done ? '1' : '0').append('\u0001');
        sb.append(dueDate == null ? "" : dueDate).append('\u0001');
        if (provider == PROVIDER_MICROSOFT) {
            sb.append(priority).append('\u0001');
            sb.append(tags == null ? "" : tags).append('\u0001');
            sb.append(done ? 0 : reminderAt);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                hex.append(String.format(Locale.US, "%02x", hash[i] & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(sb.toString().hashCode());
        }
    }

    public static String localHash(int provider, Task task) {
        return contentHash(
                provider,
                task.title,
                task.notes,
                task.done,
                task.dueDate,
                task.priority,
                task.tags,
                task.reminderAt);
    }

    public static String remoteHash(int provider, RemoteTask remote) {
        return contentHash(
                provider,
                remote.title,
                remote.notes,
                remote.done,
                remote.dueDate,
                Math.max(0, remote.priority),
                remote.tags,
                remote.hasReminder ? remote.reminderAt : 0);
    }

    // ================= قرار التعارض: الأحدث يفوز =================

    public static final int ACTION_NONE = 0;
    public static final int ACTION_PULL = 1; // طبّق الخارجي محلياً
    public static final int ACTION_PUSH = 2; // ادفع المحلي خارجياً
    public static final int ACTION_DELETE_REMOTE = 3; // حذف محلي ينتشر
    public static final int ACTION_DELETE_LOCAL = 4; // حذف خارجي ينتشر
    public static final int ACTION_RECREATE_REMOTE = 5; // أُعيد إنشاؤها خارجياً
    public static final int ACTION_DROP_MAPPING = 6; // محذوفة من الطرفين

    public static final class Decision {
        public final int action;
        public final boolean conflict;

        Decision(int action, boolean conflict) {
            this.action = action;
            this.conflict = conflict;
        }
    }

    /**
     * قرار مزامنة مهمة واحدة مربوطة. «تغيّر» يُحسب بالبصمة والطابع معاً حتى لا يضيع تعديل بساعة
     * خادم متأخرة. عند تغيّر الطرفين يفوز الأحدث طابعاً (تعادل: الخارجي، لأنه مرجع الخادم) ويُعدّ
     * تعارضاً يُبلَّغ للمستخدم بعدده لا صامتاً.
     */
    public static Decision decide(
            int direction,
            boolean localDeleted,
            boolean localChanged,
            long localUpdatedAt,
            boolean remoteDeletedOrAbsent,
            boolean remoteChanged,
            long remoteUpdatedAt) {
        if (localDeleted && remoteDeletedOrAbsent) {
            return new Decision(ACTION_DROP_MAPPING, false);
        }
        if (localDeleted) {
            if (direction == DIR_PULL_ONLY) {
                // تنزيل فقط: الحذف المحلي لا ينتشر، والخارجية تعود
                return new Decision(ACTION_PULL, false);
            }
            if (remoteChanged && remoteUpdatedAt > localUpdatedAt) {
                return new Decision(ACTION_PULL, true); // إحياء بالأحدث
            }
            return new Decision(ACTION_DELETE_REMOTE, remoteChanged);
        }
        if (remoteDeletedOrAbsent) {
            if (direction == DIR_PUSH_ONLY) {
                return new Decision(ACTION_RECREATE_REMOTE, false);
            }
            if (localChanged && localUpdatedAt > remoteUpdatedAt) {
                return new Decision(ACTION_RECREATE_REMOTE, true);
            }
            return new Decision(ACTION_DELETE_LOCAL, localChanged);
        }
        if (!localChanged && !remoteChanged) {
            return new Decision(ACTION_NONE, false);
        }
        if (localChanged && !remoteChanged) {
            return new Decision(direction == DIR_PULL_ONLY ? ACTION_NONE : ACTION_PUSH, false);
        }
        if (remoteChanged && !localChanged) {
            return new Decision(direction == DIR_PUSH_ONLY ? ACTION_NONE : ACTION_PULL, false);
        }
        // تغيّر الطرفان: تعارض، الأحدث يفوز ضمن حدود الاتجاه
        if (direction == DIR_PULL_ONLY) return new Decision(ACTION_PULL, true);
        if (direction == DIR_PUSH_ONLY) return new Decision(ACTION_PUSH, true);
        return new Decision(remoteUpdatedAt >= localUpdatedAt ? ACTION_PULL : ACTION_PUSH, true);
    }

    /**
     * حارس حذف جماعي: غياب أكثر من نصف المربوطات (وبحد أدنى 6) يعني غالباً حساباً مختلفاً أو قائمة
     * محذوفة أو جلباً ناقصاً، فلا تُحذف مهام محلية بناءً على الغياب في هذه الجولة.
     */
    public static boolean massAbsenceSuspect(int mappedCount, int absentCount) {
        return absentCount >= 6 && absentCount * 2 > mappedCount;
    }

    // ================= خريطة المعرّفات الخارجية =================

    /**
     * ربط مهمة محلية (uuid) بمهمة خارجية (listId+remoteId) مع بصمتي وطابعي آخر مزامنة ناجحة. تُحفظ
     * في تفضيلات خاصة بالتطبيق فقط: لا تدخل مزامنة Drive ولا النسخ الاحتياطي، ولا تغيّر مخطط قاعدة
     * البيانات.
     */
    public static final class Mapping {
        public String uuid;
        public String listId;
        public String remoteId;
        public long baseLocalUpdatedAt;
        public long baseRemoteUpdatedAt;
        public String baseLocalHash = "";
        public String baseRemoteHash = "";

        public Mapping() {}

        public Mapping(String uuid, String listId, String remoteId) {
            this.uuid = uuid;
            this.listId = listId;
            this.remoteId = remoteId;
        }
    }

    /** ترميز الخريطة نصاً: سطر لكل ربط، حقول مفصولة بـ tab ومرمّزة مئوياً. */
    public static String encodeMappings(List<Mapping> mappings) {
        StringBuilder sb = new StringBuilder();
        if (mappings != null) {
            for (Mapping m : mappings) {
                if (m == null || m.uuid == null || m.remoteId == null) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(pctEncode(m.uuid))
                        .append('\t')
                        .append(pctEncode(m.listId))
                        .append('\t')
                        .append(pctEncode(m.remoteId))
                        .append('\t')
                        .append(m.baseLocalUpdatedAt)
                        .append('\t')
                        .append(m.baseRemoteUpdatedAt)
                        .append('\t')
                        .append(pctEncode(m.baseLocalHash))
                        .append('\t')
                        .append(pctEncode(m.baseRemoteHash));
            }
        }
        return sb.toString();
    }

    public static List<Mapping> decodeMappings(String encoded) {
        List<Mapping> out = new ArrayList<>();
        if (encoded == null || encoded.trim().isEmpty()) return out;
        for (String line : encoded.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length < 3) continue;
            Mapping m = new Mapping();
            m.uuid = pctDecode(parts[0]);
            m.listId = pctDecode(parts[1]);
            m.remoteId = pctDecode(parts[2]);
            if (m.uuid.isEmpty() || m.remoteId.isEmpty()) continue;
            m.baseLocalUpdatedAt = parseLong(parts, 3);
            m.baseRemoteUpdatedAt = parseLong(parts, 4);
            m.baseLocalHash = parts.length > 5 ? pctDecode(parts[5]) : "";
            m.baseRemoteHash = parts.length > 6 ? pctDecode(parts[6]) : "";
            out.add(m);
        }
        return out;
    }

    private static long parseLong(String[] parts, int index) {
        if (index >= parts.length) return 0;
        try {
            return Long.parseLong(parts[index].trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
