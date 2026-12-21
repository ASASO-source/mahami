package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * منطق الإدخال الصوتي الخالص بلا أي اعتماد على Android، قابل للاختبار على JVM:
 *
 * <p>- 6.12-beta: مواصفة Intent التعرف النظامي المنبثق (RecognizerIntent) ودمج النص النهائي في
 * الحقل عند المؤشر دون إرسال/إضافة تلقائية (المعاينة والتعديل قبل المتابعة). - 0.6.15: منطق محرك
 * التعرف داخل التطبيق (VoiceRecognizer): آلة حالة شريط الاستماع، تحويل RMS لمستوى موجة منعم، تنسيق
 * مؤقت mm:ss، جلسة إملاء تستبدل النص الجزئي عند المؤشر دون فقدان المكتوب، وتصنيف أخطاء خدمة التعرف
 * لأنواع ومفاتيح ترجمة عربية. - 0.6.16: بدائل لغة الكلام عند خطأ 12/13 (لغة غير مدعومة/ غير متاحة،
 * ظهر فوراً على سامسونج بوسم بلا منطقة مع تفضيل offline): سلسلة وسوم مرتبة بلا تكرار تنتهي بلا
 * تحديد لغة، اختيار أقرب مطابقة من لغات مدعومة تستعلمها الخدمة، خطة محاولات تسقط offline قبل تبديل
 * اللغة، وآلة قرار إعادة محاولة لا تعيد بعد جاهزية/جزئي/إلغاء. - 0.6.20: إصلاح استبدال ما قبل
 * الوقفة: حدّ مقطع صريح داخل المحاولة نفسها وكشف إعادة ضبط فرضية صامتة بعد صمت، فكل مقطع بعد وقفة
 * يُلحق بالمجمّع السابق والجزئي الحي يعرض الكل دائماً. - 0.6.18: ميكروفون يدوي لا ينهيه صمت الخدمة:
 * إضافات مهلات صمت قصوى تلميحاً للخدمة، ومجمّع مقاطع (SegmentCollector) يضم جزئي/نهائي كل مقطع
 * تنهيه الخدمة إلى نص واحد بلا تكرار وبلا فقدان، حتى يوقف المستخدم بنفسه أو يبلغ الصمت التام حدّ
 * الأمان.
 *
 * <p>التطبيق نفسه لا يسجّل صوتاً ولا يحفظه في الحالتين؛ التعرف يجري في خدمة تعرف الجهاز. داخل
 * التطبيق يحتاج إذن RECORD_AUDIO وقت التشغيل (يطلبه المستدعي قبل البدء). قيم الثوابت هنا تطابق
 * ثوابت android.speech.RecognizerIntent وandroid.speech.SpeechRecognizer حرفياً حتى يبقى هذا الملف
 * خالياً من Android وقابلاً لاختبار JVM.
 */
public final class SpeechInputLogic {

    private SpeechInputLogic() {}

    // أهداف الإدخال الصوتي: إضافة مهمة / بحث / رسالة مساعد.
    public static final int TARGET_TASK = 0;
    public static final int TARGET_SEARCH = 1;
    public static final int TARGET_ASSISTANT = 2;

    // قيم RecognizerIntent الحرفية (لا تُغيَّر: عقد نظامي).
    public static final String ACTION_RECOGNIZE_SPEECH = "android.speech.action.RECOGNIZE_SPEECH";
    public static final String LANGUAGE_MODEL_FREE_FORM = "free_form";
    public static final String EXTRA_LANGUAGE_MODEL = "android.speech.extra.LANGUAGE_MODEL";
    public static final String EXTRA_LANGUAGE = "android.speech.extra.LANGUAGE";
    public static final String EXTRA_LANGUAGE_PREFERENCE =
            "android.speech.extra.LANGUAGE_PREFERENCE";
    public static final String EXTRA_PROMPT = "android.speech.extra.PROMPT";
    public static final String EXTRA_MAX_RESULTS = "android.speech.extra.MAX_RESULTS";
    public static final String EXTRA_PARTIAL_RESULTS = "android.speech.extra.PARTIAL_RESULTS";
    public static final String EXTRA_RESULTS = "android.speech.extra.RESULTS";

    /** تفضيل التعرف دون اتصال إن توفرت حزمة اللغة (تلميح فقط). */
    public static final String EXTRA_PREFER_OFFLINE = "android.speech.extra.PREFER_OFFLINE";

    // قيم RecognizerIntent الحرفية لمهلات الصمت (0.6.18).
    /** صمت كامل بعد كلام قبل اعتبار المقطع منتهياً. */
    public static final String EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS =
            "android.speech.extras." + "SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS";

    /** صمت قد يكون نهاية كلام قبل إنهاء المقطع. */
    public static final String EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS =
            "android.speech.extras." + "SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS";

    /** أدنى طول لجلسة تعرف الخدمة الواحدة. */
    public static final String EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS =
            "android.speech.extras.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS";

    /**
     * مهلات صمت الميكروفون اليدوي (0.6.18): عشر دقائق لكل إضافة، أطول بكثير من حدّ أمان الصمت التام
     * (دقيقتان في VoiceLifecycleLogic) حتى لا تنهي الخدمة المقطع عند وقفة تفكير قصيرة أو طويلة إن
     * احترمت التلميح. هذه الإضافات تلميحات نظامية قد تقصّها الخدمة أو تتجاهلها كلياً (سامسونج/جوجل
     * يفعلان أحياناً)، فليست الضمان: الضمان إعادة الاستماع الخلفية وتجميع المقاطع في
     * VoiceRecognizer مهما أنهت الخدمة مقطعاً. لا تُستعمل Integer.MAX_VALUE حتى لا تفيض حسابات مهلة
     * داخل خدمة OEM فتتصرف عكس المقصود.
     */
    public static final int MANUAL_COMPLETE_SILENCE_MS = 600_000;

    public static final int MANUAL_POSSIBLY_COMPLETE_SILENCE_MS = 600_000;
    public static final int MANUAL_MINIMUM_LENGTH_MS = 600_000;

    /** لغات الواجهة الست المدعومة (I18n) كلغات كلام. */
    private static final String[] SUPPORTED = {"ar", "en", "fr", "es", "tr", "ur"};

    /** لغة الكلام الافتراضية عند غياب/فساد لغة الواجهة. */
    public static final String DEFAULT_LANGUAGE = "ar";

    /** أقصى بدائل مطلوبة؛ يُدرج أول بديل غير فارغ للمراجعة. */
    public static final int MAX_RESULTS = 3;

    /** مواصفة Intent التعرف كاملة قبل تحويلها إلى Intent فعلي. */
    public static final class Spec {
        public final String action;
        public final String languageModel;
        public final String language;
        public final String languagePreference;

        /** مفتاح عربي لنص التوجيه، يُترجم بـ t() عند الربط. */
        public final String promptKey;

        public final int maxResults;

        /**
         * المنبثق: لا نتائج جزئية، النص يصل مرة واحدة للمراجعة. داخل التطبيق: نتائج جزئية حية أثناء
         * الكلام.
         */
        public final boolean partialResults;

        /** تفضيل offline إن أمكن (داخل التطبيق فقط؛ تلميح لا ضمان). */
        public final boolean preferOffline;

        /** true لمواصفة محرك داخل التطبيق، false للمنبثق النظامي. */
        public final boolean inApp;

        Spec(String language, String promptKey) {
            this(language, promptKey, false, false, false);
        }

        Spec(
                String language,
                String promptKey,
                boolean partialResults,
                boolean preferOffline,
                boolean inApp) {
            this.action = ACTION_RECOGNIZE_SPEECH;
            this.languageModel = LANGUAGE_MODEL_FREE_FORM;
            this.language = language;
            this.languagePreference = language;
            this.promptKey = promptKey;
            this.maxResults = MAX_RESULTS;
            this.partialResults = partialResults;
            this.preferOffline = preferOffline;
            this.inApp = inApp;
        }
    }

    /**
     * لغة الكلام من رمز لغة الواجهة: تُطبَّع (حالة/منطقة/شرطة سفلية) وتُقبل إن كانت من الست
     * المدعومة، وإلا العربية (أصل التطبيق) بدل تمرير رمز فاسد لخدمة التعرف.
     */
    public static String languageTag(String uiLanguage) {
        if (uiLanguage == null) return DEFAULT_LANGUAGE;
        String code = uiLanguage.trim().toLowerCase(java.util.Locale.US);
        int cut = code.length();
        int dash = code.indexOf('-');
        if (dash >= 0) cut = Math.min(cut, dash);
        int under = code.indexOf('_');
        if (under >= 0) cut = Math.min(cut, under);
        code = code.substring(0, cut);
        for (String supported : SUPPORTED) {
            if (supported.equals(code)) return code;
        }
        return DEFAULT_LANGUAGE;
    }

    /** مفتاح نص التوجيه العربي حسب الهدف (يُترجم عند الربط). */
    public static String promptKey(int target) {
        if (target == TARGET_SEARCH) return "قل كلمة البحث…";
        if (target == TARGET_ASSISTANT) return "قل رسالتك…";
        return "قل مهمتك… مثال: اجتماع بكرة خمسة مساءً";
    }

    /** مفتاح وصف زر الميكروفون العربي حسب الهدف. */
    public static String descriptionKey(int target) {
        if (target == TARGET_SEARCH) return "إدخال صوتي للبحث";
        if (target == TARGET_ASSISTANT) return "إدخال صوتي للرسالة";
        return "إدخال صوتي";
    }

    /** بناء مواصفة التعرف للغة واجهة وهدف معينين (المنبثق). */
    public static Spec buildSpec(String uiLanguage, int target) {
        return new Spec(languageTag(uiLanguage), promptKey(target));
    }

    /**
     * وسْم Locale كامل لخدمة التعرف داخل التطبيق: لغة مدعومة مع منطقة صالحة إن وُجدت
     * («ar-EG»/«EN_us» ← «ar-EG»/ «en-US»)، ولغة مدعومة وحدها عند غياب منطقة صالحة، والعربية عند
     * لغة غير مدعومة/فاسدة. المنطقة تُبقى لأن بعض خدمات التعرف تختار بها حزمة/لهجة أدق.
     */
    public static String localeTag(String uiLanguage) {
        String language = languageTag(uiLanguage);
        if (uiLanguage == null) return language;
        // لغة غير مدعومة رجعت للعربية: لا تلصق بها منطقة
        // لغتها الأصلية («de-DE» ليست «ar-DE»).
        String raw = uiLanguage.trim().toLowerCase(java.util.Locale.US);
        int rawCut = raw.length();
        int rawDash = raw.indexOf('-');
        if (rawDash >= 0) rawCut = Math.min(rawCut, rawDash);
        int rawUnder = raw.indexOf('_');
        if (rawUnder >= 0) rawCut = Math.min(rawCut, rawUnder);
        if (!language.equals(raw.substring(0, rawCut))) {
            return language;
        }
        String code = uiLanguage.trim().replace('_', '-');
        int dash = code.indexOf('-');
        if (dash < 0) return language;
        String region = code.substring(dash + 1);
        int next = region.indexOf('-');
        if (next >= 0) region = region.substring(0, next);
        if (region.length() == 2
                && Character.isLetter(region.charAt(0))
                && Character.isLetter(region.charAt(1))) {
            return language + "-" + region.toUpperCase(java.util.Locale.US);
        }
        if (region.length() == 3
                && Character.isDigit(region.charAt(0))
                && Character.isDigit(region.charAt(1))
                && Character.isDigit(region.charAt(2))) {
            return language + "-" + region;
        }
        return language;
    }

    /**
     * مواصفة محرك التعرف داخل التطبيق (0.6.15): نتائج جزئية حية وتفضيل offline، بلغة واجهة كاملة
     * الوسم. لا توجيه منبثقاً هنا؛ promptKey يبقى مفتاح نص الشريط إن احتاجه.
     */
    public static Spec buildInAppSpec(String uiLanguage, int target) {
        return new Spec(localeTag(uiLanguage), promptKey(target), true, true, true);
    }

    // ---------------------------------------------------------------
    // 0.6.16: بدائل لغة الكلام وخطة محاولات التعرف
    // ---------------------------------------------------------------

    /**
     * تطبيع وسم لغة BCP-47 لأي لغة (لا الست فقط، لأن وسم نظام الجهاز قد يكون غيرها):
     * «ar_EG»/«AR-eg» ← «ar-EG»، وخط/منطقة صالحان يُبقيان («zh-Hans-CN»)، وما بعد منطقة صالحة من
     * امتدادات يُهمل («ar-EG-u-nu-latn» ← «ar-EG»)، ووسم فرعي فاسد يقطع الوسم عند آخر جزء صالح
     * («ar-X» ← «ar» كما في localeTag). يرجع null لوسم فارغ/فاسد أصلاً («123»/«a»/«und») حتى لا
     * يلوث سلسلة البدائل.
     */
    public static String normalizeSpeechTag(String raw) {
        if (raw == null) return null;
        String code = raw.trim().replace('_', '-');
        if (code.isEmpty()) return null;
        String[] parts = code.split("-");
        if (parts.length == 0) return null;
        String language = parts[0].toLowerCase(java.util.Locale.US);
        if (language.length() < 2
                || language.length() > 3
                || !allLetters(language)
                || "und".equals(language)) {
            return null;
        }
        StringBuilder out = new StringBuilder(language);
        int i = 1;
        // خط اختياري: 4 حروف بصيغة Titlecase.
        if (i < parts.length && parts[i].length() == 4 && allLetters(parts[i])) {
            String script = parts[i].toLowerCase(java.util.Locale.US);
            out.append('-')
                    .append(Character.toUpperCase(script.charAt(0)))
                    .append(script.substring(1));
            i++;
        }
        // منطقة اختيارية: حرفان أو 3 أرقام (es-419).
        if (i < parts.length
                && ((parts[i].length() == 2 && allLetters(parts[i]))
                        || (parts[i].length() == 3 && allDigits(parts[i])))) {
            out.append('-').append(parts[i].toUpperCase(java.util.Locale.US));
        }
        return out.toString();
    }

    private static boolean allLetters(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isLetter(s.charAt(i))) return false;
        }
        return !s.isEmpty();
    }

    private static boolean allDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return !s.isEmpty();
    }

    /** رمز اللغة وحده من وسم مطبَّع («ar-EG» ← «ar»). */
    private static String languageOf(String normalizedTag) {
        int dash = normalizedTag.indexOf('-');
        return dash < 0 ? normalizedTag : normalizedTag.substring(0, dash);
    }

    private static boolean isSupportedLanguage(String language) {
        for (String supported : SUPPORTED) {
            if (supported.equals(language)) return true;
        }
        return false;
    }

    /**
     * بدائل منطقة معروفة للغات الست بترتيب تجربتها: خدمات التعرف (سامسونج/جوجل) تدعم عادة وسوماً
     * بمنطقة وترفض اللغة وحدها أو منطقة غير منزلة الحزمة. مدخل غير مدعوم/ فاسد يرجع قائمة فارغة.
     * يقبل وسماً كاملاً أو رمز لغة.
     */
    public static List<String> knownRegionFallbacks(String tagOrLanguage) {
        String normalized = normalizeSpeechTag(tagOrLanguage);
        List<String> out = new ArrayList<>();
        if (normalized == null) return out;
        String language = languageOf(normalized);
        if ("ar".equals(language)) {
            out.add("ar-SA");
            out.add("ar-EG");
        } else if ("en".equals(language)) {
            out.add("en-US");
        } else if ("fr".equals(language)) {
            out.add("fr-FR");
        } else if ("es".equals(language)) {
            out.add("es-ES");
        } else if ("tr".equals(language)) {
            out.add("tr-TR");
        } else if ("ur".equals(language)) {
            out.add("ur-PK");
        }
        return out;
    }

    private static void addUnique(List<String> list, String tag) {
        if (!list.contains(tag)) list.add(tag);
    }

    /**
     * سلسلة بدائل لغة الكلام مرتبة بلا تكرار: الوسم المطلوب كاملاً (يدوي/واجهة؛ null/فارغ =
     * تلقائي)، ثم بدائل منطقة لغته المعروفة، ثم وسم لغة نظام الجهاز (أي لغة صالحة الوسم)، وأخيراً
     * null بمعنى «بلا تحديد لغة» تترك الاختيار لخدمة التعرف نفسها.
     *
     * <p>وسم مطلوب فاسد أو بلغة خارج الست لا يلوث السلسلة (لا يُفرض بديل عربي هنا كما في localeTag
     * القديم)؛ عندها يعامل كتلقائي: وسم الجهاز ثم بدائل منطقة لغته إن كانت من الست (جهاز ar-YE بلا
     * حزمة يجرّب ar-SA قبل ترك الاختيار للخدمة)، ثم null.
     */
    public static List<String> languageFallbackChain(String requestedTag, String deviceTag) {
        List<String> chain = new ArrayList<>();
        String requested = normalizeSpeechTag(requestedTag);
        boolean requestedUsable = requested != null && isSupportedLanguage(languageOf(requested));
        if (requestedUsable) {
            addUnique(chain, requested);
            for (String fallback : knownRegionFallbacks(requested)) {
                addUnique(chain, fallback);
            }
        }
        String device = normalizeSpeechTag(deviceTag);
        if (device != null) {
            addUnique(chain, device);
            if (!requestedUsable) {
                for (String fallback : knownRegionFallbacks(device)) {
                    addUnique(chain, fallback);
                }
            }
        }
        chain.add(null);
        return Collections.unmodifiableList(chain);
    }

    /**
     * أقرب مطابقة للغة مطلوبة من قائمة لغات مدعومة بلّغتها الخدمة: مطابقة كاملة أولاً، ثم بدائل
     * المنطقة المعروفة بترتيبها (ar تفضّل ar-SA على ar-EG ولو سبقتها في القائمة)، ثم أي وسم بنفس
     * اللغة بأي منطقة بترتيب القائمة، وإلا null. وسوم فاسدة في القائمة تُهمل، والناتج مطبَّع
     * دائماً.
     */
    public static String closestSupportedLanguage(
            String requestedTag, List<String> supportedLanguages) {
        String requested = normalizeSpeechTag(requestedTag);
        if (requested == null || supportedLanguages == null) {
            return null;
        }
        List<String> supported = new ArrayList<>();
        for (String raw : supportedLanguages) {
            String tag = normalizeSpeechTag(raw);
            if (tag != null) addUnique(supported, tag);
        }
        if (supported.contains(requested)) return requested;
        for (String fallback : knownRegionFallbacks(requested)) {
            if (supported.contains(fallback)) return fallback;
        }
        String language = languageOf(requested);
        for (String tag : supported) {
            if (languageOf(tag).equals(language)) return tag;
        }
        return null;
    }

    /**
     * محاولة تعرف واحدة: وسم لغة (null = بلا تحديد، تختار الخدمة) وتفضيل offline لتلك المحاولة
     * وحدها. تفضيل offline تلميح للخدمة لا ضمان محلية أبداً.
     */
    public static final class Attempt {
        public final String languageTag;
        public final boolean preferOffline;

        public Attempt(String languageTag, boolean preferOffline) {
            this.languageTag = languageTag;
            this.preferOffline = preferOffline;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Attempt)) return false;
            Attempt that = (Attempt) other;
            return preferOffline == that.preferOffline
                    && (languageTag == null
                            ? that.languageTag == null
                            : languageTag.equals(that.languageTag));
        }

        @Override
        public int hashCode() {
            return (languageTag == null ? 0 : languageTag.hashCode()) * 31
                    + (preferOffline ? 1 : 0);
        }

        @Override
        public String toString() {
            return (languageTag == null ? "<unspecified>" : languageTag)
                    + (preferOffline ? "/offline" : "/online");
        }
    }

    /**
     * خطة محاولات كاملة بترتيب تجربتها عند خطأ لغة 12/13: سلسلة البدائل، وأول محاولة كما طلبتها
     * الواجهة (preferOffline إن طلبته)، ثم نفس الوسم الأول بلا offline مباشرة حتى لا يبدّل غياب
     * حزمة لغةٍ اللغةَ كلها قبل تجربة الشبكة بنفسها، ثم بقية البدائل بلا offline. بلا تفضيل
     * offline: كل محاولة عبر الشبكة. كلفة الخطة محاولة إضافية واحدة على الأكثر (نفس الوسم online
     * ولو كان الخطأ 12 لا 13) مقابل ضمان ألا يسبب offline فشلاً نهائياً أو تبديل لغة.
     */
    public static List<Attempt> attemptPlan(
            String requestedTag, String deviceTag, boolean preferOffline) {
        return attemptPlan(requestedTag, deviceTag, preferOffline, null);
    }

    /**
     * خطة محاولات مع لغات مدعومة استُعلمت من الخدمة: أقرب مطابقة للغة المطلوبة (أو للغة الجهاز عند
     * تلقائي/غير مدعوم) تُقدَّم أول السلسلة، وبقية البدائل تبقى بعدها إن كذب الاستعلام أو فشلت
     * المطابقة عملياً. قائمة فارغة/ بلا مطابقة تترك الخطة كما هي دون استعلام.
     */
    public static List<Attempt> attemptPlan(
            String requestedTag,
            String deviceTag,
            boolean preferOffline,
            List<String> supportedLanguages) {
        List<String> chain = new ArrayList<>(languageFallbackChain(requestedTag, deviceTag));
        String requested = normalizeSpeechTag(requestedTag);
        String target =
                requested != null && isSupportedLanguage(languageOf(requested))
                        ? requested
                        : normalizeSpeechTag(deviceTag);
        String closest = closestSupportedLanguage(target, supportedLanguages);
        if (closest != null) {
            chain.remove(closest);
            chain.add(0, closest);
        }
        List<Attempt> plan = new ArrayList<>();
        for (int i = 0; i < chain.size(); i++) {
            String tag = chain.get(i);
            if (i == 0) {
                plan.add(new Attempt(tag, preferOffline));
                if (preferOffline) {
                    plan.add(new Attempt(tag, false));
                }
            } else {
                plan.add(new Attempt(tag, false));
            }
        }
        return Collections.unmodifiableList(plan);
    }

    /** هل رمز الخطأ خطأ لغة يبرر تجربة البديل التالي؟ */
    public static boolean isLanguageError(int errorCode) {
        return errorCode == ERROR_LANGUAGE_NOT_SUPPORTED || errorCode == ERROR_LANGUAGE_UNAVAILABLE;
    }

    /** قرار آلة بدائل اللغة عند وصول خطأ من محاولة. */
    public enum RetryDecision {
        /** جرّب المحاولة التالية صامتاً دون إبلاغ الواجهة. */
        RETRY_NEXT,
        /** أبلغ الواجهة بالخطأ؛ انتهت الجلسة. */
        REPORT_ERROR,
        /** تجاهل: إلغاء/تدمير/نهاية سابقة، لا callbacks. */
        IGNORE
    }

    /**
     * آلة قرار إعادة محاولة بدائل اللغة لجلسة واحدة فوق خطة محاولات: خطأ لغة 12/13 قبل أي جاهزية
     * فعلية أو نص جزئي أو بدء كلام ينتقل للمحاولة التالية صامتاً، واستنفاد الخطة وحده يبلّغ خطأ
     * لغة. بعد جاهزية/جزئي/ بدء كلام لا إعادة أبداً (قد يكون المستخدم تكلّم، وإعادة الاستماع
     * تكرر/تضيّع كلامه) فيُبلَّغ الخطأ. أخطاء غير اللغة تُبلَّغ فوراً، وبعد إلغاء أو نهاية مبلغة
     * تُهمل الأخطاء المتأخرة كلها.
     */
    public static final class FallbackSession {
        private final List<Attempt> plan;
        private int index;
        private boolean ready;
        private boolean partial;
        private boolean speechActivity;
        private boolean cancelled;
        private boolean finished;

        public FallbackSession(List<Attempt> plan) {
            this.plan =
                    plan == null || plan.isEmpty()
                            ? Collections.singletonList(new Attempt(null, false))
                            : new ArrayList<>(plan);
        }

        /** المحاولة الجارية الآن (الأخيرة بعد الاستنفاد). */
        public Attempt currentAttempt() {
            return plan.get(Math.min(index, plan.size() - 1));
        }

        public int attemptIndex() {
            return index;
        }

        public int attemptCount() {
            return plan.size();
        }

        public boolean isReady() {
            return ready;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public boolean isFinished() {
            return finished;
        }

        /** جاهزية فعلية من الخدمة؛ بعدها لا إعادة صامتة. */
        public void markReady() {
            ready = true;
        }

        /** نص جزئي ظاهر؛ بعده لا إعادة صامتة. */
        public void markPartial() {
            partial = true;
        }

        /** بدء كلام فعلي؛ بعده لا إعادة صامتة. */
        public void markSpeechActivity() {
            speechActivity = true;
        }

        /** إلغاء مستخدم/تدمير غلاف: أخطاء لاحقة تُهمل. */
        public void cancel() {
            cancelled = true;
        }

        /** نهاية مبلغة (نهائي/خطأ): أخطاء لاحقة تُهمل. */
        public void markFinished() {
            finished = true;
        }

        /**
         * قرار عند خطأ محاولة. RETRY_NEXT يتقدم بالمؤشر للمحاولة التالية قبل إرجاعه، وREPORT_ERROR
         * يختم الجلسة حتى لا يصل خطأ ثانٍ للواجهة.
         */
        public RetryDecision onError(int errorCode) {
            if (cancelled || finished) return RetryDecision.IGNORE;
            if (!isLanguageError(errorCode)
                    || ready
                    || partial
                    || speechActivity
                    || index >= plan.size() - 1) {
                finished = true;
                return RetryDecision.REPORT_ERROR;
            }
            index++;
            return RetryDecision.RETRY_NEXT;
        }
    }

    /**
     * أول بديل غير فارغ من نتائج التعرف (مرتبة بثقة الخدمة)، مقصوص الأطراف، أو null إن لا نص صالحاً
     * أصلاً.
     */
    public static String pickTranscript(List<String> results) {
        if (results == null) return null;
        for (String result : results) {
            if (result != null && !result.trim().isEmpty()) {
                return result.trim();
            }
        }
        return null;
    }

    /** نتيجة دمج النص الصوتي في الحقل: النص الكامل وموضع المؤشر. */
    public static final class Merge {
        public final String text;
        public final int cursor;

        Merge(String text, int cursor) {
            this.text = text;
            this.cursor = cursor;
        }
    }

    /**
     * إدراج النص المنطوق عند تحديد الحقل الحالي (يستبدل التحديد) مع مسافة فاصلة عند الحاجة فقط، فلا
     * يضيع ما كتبه المستخدم ولا يلتصق المنطوق بما حوله. حدود تحديد فاسدة تُضبط داخل النص، ونص منطوق
     * فارغ يترك الحقل كما هو.
     */
    public static Merge mergeTranscript(
            String existing, String spoken, int selectionStart, int selectionEnd) {
        String base = existing == null ? "" : existing;
        String insert = spoken == null ? "" : spoken.trim();
        // تحديد سالب (حقل بلا تركيز/مؤشر): إلحاق بنهاية النص.
        int start = selectionStart < 0 ? base.length() : clamp(selectionStart, 0, base.length());
        int end = selectionEnd < 0 ? base.length() : clamp(selectionEnd, 0, base.length());
        if (end < start) {
            int swap = start;
            start = end;
            end = swap;
        }
        if (insert.isEmpty()) return new Merge(base, end);
        String before = base.substring(0, start);
        String after = base.substring(end);
        StringBuilder out = new StringBuilder();
        out.append(before);
        if (needsSpace(before, true)) out.append(' ');
        out.append(insert);
        int cursor = out.length();
        if (needsSpace(after, false)) out.append(' ');
        out.append(after);
        return new Merge(out.toString(), cursor);
    }

    // ---------------------------------------------------------------
    // 0.6.15: آلة حالة شريط الاستماع
    // ---------------------------------------------------------------

    /** حالات شريط الإدخال الصوتي داخل التطبيق. */
    public enum BarState {
        IDLE,
        LISTENING,
        PROCESSING,
        ERROR
    }

    /** أحداث تقود شريط الاستماع بين حالاته. */
    public enum BarEvent {
        /** ضغط الميكروفون/بدء جلسة (من الخمول أو بعد خطأ: إعادة). */
        START,
        /** ضغط الإيقاف: اطلب النتيجة النهائية وانتظرها. */
        STOP,
        /** انتهى الكلام من تلقائه (صمت): المعالجة جارية. */
        SPEECH_ENDED,
        /** وصل نص نهائي: عودة للخمول. */
        FINAL,
        /** وقع خطأ مصنف: عرض الخطأ مع إبقاء الجزئي. */
        ERROR,
        /** إلغاء المستخدم: عودة للخمول دون نص جديد. */
        CANCEL,
        /** إغلاق/تصفير رسالة الخطأ: عودة للخمول. */
        DISMISS
    }

    /**
     * انتقال حالة الشريط. أحداث لا معنى لها في الحالة الحالية تُبقيها كما هي (ضغط مزدوج، نتيجة
     * متأخرة بعد إلغاء...) بدل كسر الواجهة؛ والخطأ/الإلغاء يعملان من أي حالة نشطة.
     */
    public static BarState transition(BarState state, BarEvent event) {
        if (state == null) state = BarState.IDLE;
        if (event == null) return state;
        switch (event) {
            case START:
                return state == BarState.IDLE || state == BarState.ERROR
                        ? BarState.LISTENING
                        : state;
            case STOP:
            case SPEECH_ENDED:
                return state == BarState.LISTENING ? BarState.PROCESSING : state;
            case FINAL:
                return state == BarState.LISTENING || state == BarState.PROCESSING
                        ? BarState.IDLE
                        : state;
            case ERROR:
                return state == BarState.LISTENING || state == BarState.PROCESSING
                        ? BarState.ERROR
                        : state;
            case CANCEL:
            case DISMISS:
                return BarState.IDLE;
            default:
                return state;
        }
    }

    /** هل الشريط في جلسة حية (استماع أو معالجة)؟ */
    public static boolean isActive(BarState state) {
        return state == BarState.LISTENING || state == BarState.PROCESSING;
    }

    /** هل يصح بدء جلسة الآن (خمول أو إعادة بعد خطأ)؟ */
    public static boolean canStart(BarState state) {
        return state == null || state == BarState.IDLE || state == BarState.ERROR;
    }

    /** هل يصح طلب الإيقاف/النتيجة الآن؟ */
    public static boolean canStop(BarState state) {
        return state == BarState.LISTENING;
    }

    /**
     * آلة حالة الشريط ككائن صغير للواجهة: حدث داخل، حالة حالية خارج. لا مؤقتات ولا Views هنا؛
     * الواجهة تقرأ state() بعد كل حدث وترسم على أساسها.
     */
    public static final class BarStateMachine {
        private BarState state = BarState.IDLE;

        public BarState state() {
            return state;
        }

        /** تطبيق حدث وإرجاع الحالة الجديدة. */
        public BarState onEvent(BarEvent event) {
            state = transition(state, event);
            return state;
        }

        public boolean isActive() {
            return SpeechInputLogic.isActive(state);
        }

        /** تصفير قسري للخمول (إغلاق الشاشة/تفكيك الشريط). */
        public void reset() {
            state = BarState.IDLE;
        }
    }

    // ---------------------------------------------------------------
    // 0.6.15: مستوى الموجة من RMS ومؤقت الاستماع
    // ---------------------------------------------------------------

    /**
     * حدود RMS بالديسيبل كما تبلّغها خدمة التعرف عادة (onRmsChanged): حول -2 صمت وحول 10 كلام عالٍ.
     * خارجها يُقصّ، فلا تتجاوز الموجة حدودها مهما بلّغت الخدمة.
     */
    public static final float RMS_MIN_DB = -2f;

    public static final float RMS_MAX_DB = 10f;

    /** تحويل RMS (ديسيبل) لمستوى موجة 0..1 دون تنعيم. */
    public static float waveLevel(float rmsDb) {
        if (Float.isNaN(rmsDb)) return 0f;
        float level = (rmsDb - RMS_MIN_DB) / (RMS_MAX_DB - RMS_MIN_DB);
        if (level < 0f) return 0f;
        if (level > 1f) return 1f;
        return level;
    }

    /**
     * مستوى موجة منعم: صعود سريع مع الكلام وهبوط أبطأ بعده حتى لا ترتجف الأعمدة مع كل عينة.
     * previous مستوى سابق 0..1 (فاسد يُضبط)، والناتج دائماً 0..1.
     */
    public static float smoothWaveLevel(float previous, float rmsDb) {
        float prev = Float.isNaN(previous) ? 0f : Math.max(0f, Math.min(1f, previous));
        float target = waveLevel(rmsDb);
        float alpha = target > prev ? 0.55f : 0.18f;
        return prev + (target - prev) * alpha;
    }

    /**
     * ارتفاع عمود واحد من موجة الشريط: مستوى عام 0..1 مع تفاوت ثابت حتمي بين الأعمدة (الأوسط أعلى)
     * حتى تبدو موجة لا كتلة واحدة، بلا عشوائية ترتجف كل إطار. index/count فاسدان يرجعان المستوى
     * نفسه مضبوطاً.
     */
    public static float waveBarLevel(float level, int index, int count) {
        float base = Float.isNaN(level) ? 0f : Math.max(0f, Math.min(1f, level));
        if (count <= 1 || index < 0 || index >= count) return base;
        double center = (count - 1) / 2.0;
        double distance = Math.abs(index - center) / center;
        double shape = 1.0 - 0.45 * distance;
        // تفاوت صغير متناوب يكسر التماثل الميكانيكي.
        double ripple = (index % 2 == 0) ? 1.0 : 0.82;
        float out = (float) (base * shape * ripple);
        return Math.max(0f, Math.min(1f, out));
    }

    /**
     * تنسيق زمن الاستماع mm:ss بأرقام لاتينية ثابتة العرض (لا تتغير مع لغة الواجهة حتى لا يقفز
     * الشريط). سالب/فاسد يصير 00:00، والدقائق تتجاوز 59 عند الحاجة (125:03).
     */
    public static String formatElapsed(long elapsedMs) {
        long totalSeconds = elapsedMs <= 0 ? 0 : elapsedMs / 1000L;
        return formatElapsedSeconds(totalSeconds);
    }

    /** تنسيق ثوانٍ كاملة بصيغة mm:ss نفسها. */
    public static String formatElapsedSeconds(long totalSeconds) {
        long seconds = Math.max(0L, totalSeconds);
        long minutes = seconds / 60L;
        long rest = seconds % 60L;
        StringBuilder out = new StringBuilder();
        if (minutes < 10) out.append('0');
        out.append(minutes).append(':');
        if (rest < 10) out.append('0');
        out.append(rest);
        return out.toString();
    }

    // ---------------------------------------------------------------
    // 0.6.15: جلسة إملاء جزئي/نهائي عند المؤشر
    // ---------------------------------------------------------------

    /**
     * جلسة إملاء واحدة فوق حقل موجود: تلتقط النص والتحديد لحظة البدء، ثم كل نتيجة جزئية تستبدل
     * الجزئي السابق في الموضع نفسه (لا تراكم ولا تكرار)، والنهائي يحل محله، والإلغاء يعيد النص
     * الأصلي كما كان. ما كتبه المستخدم حول المؤشر لا يُمسّ أبداً، والمسافات الفاصلة بقواعد
     * mergeTranscript نفسها.
     *
     * <p>استعمال الواجهة: عند البدء أنشئ الجلسة من نص الحقل وتحديده، وعند كل onPartial اعرض
     * updatePartial في الحقل، وعند onFinal اعرض commitFinal، وعند خطأ أبقِ current (الجزئي لا
     * يضيع)، وعند إلغاء صريح اعرض cancel. جلسة جديدة لكل ضغطة ميكروفون من موضع المؤشر الحالي.
     */
    public static final class Dictation {
        private final String base;
        private final int start;
        private final int end;
        private String spoken = "";
        private Merge current;
        private boolean committed;

        public Dictation(String existing, int selectionStart, int selectionEnd) {
            this.base = existing == null ? "" : existing;
            // تحديد سالب (بلا تركيز): إلحاق بنهاية النص، كالدمج.
            int s = selectionStart < 0 ? base.length() : clamp(selectionStart, 0, base.length());
            int e = selectionEnd < 0 ? base.length() : clamp(selectionEnd, 0, base.length());
            if (e < s) {
                int swap = s;
                s = e;
                e = swap;
            }
            this.start = s;
            this.end = e;
            this.current = new Merge(base, e);
        }

        /** النص الجزئي الحالي كما بلّغته الخدمة (مقصوصاً). */
        public String spokenText() {
            return spoken;
        }

        /** آخر دمج معروض (الأصلي قبل أي جزئي). */
        public Merge current() {
            return current;
        }

        /** هل ثُبّت نص نهائي في هذه الجلسة؟ */
        public boolean isCommitted() {
            return committed;
        }

        /** نتيجة جزئية جديدة تحل محل السابقة. جزئي فارغ عابر لا يمحو ما ظهر للمستخدم أصلاً. */
        public Merge updatePartial(String partial) {
            if (committed) return current;
            String next = partial == null ? "" : partial.trim();
            if (next.isEmpty()) return current;
            spoken = next;
            current = mergeTranscript(base, spoken, start, end);
            return current;
        }

        /**
         * تثبيت النهائي محل الجزئي. نهائي فارغ مع جزئي ظاهر يُبقي الجزئي (لا يضيع كلام سمعه
         * المستخدم يتشكل)، وفارغ بلا جزئي يترك الحقل كما كان.
         */
        public Merge commitFinal(String finalText) {
            String next = finalText == null ? "" : finalText.trim();
            if (!next.isEmpty()) spoken = next;
            committed = true;
            current = mergeTranscript(base, spoken, start, end);
            return current;
        }

        /** إلغاء صريح: إزالة الجزئي وإعادة الأصلي وتحديده. */
        public Merge cancel() {
            spoken = "";
            committed = false;
            current = new Merge(base, end);
            return current;
        }
    }

    // ---------------------------------------------------------------
    // 0.6.18: تجميع مقاطع الميكروفون اليدوي
    // ---------------------------------------------------------------

    /**
     * هل الخطأ نهاية مقطع صمت لا نهاية جلسة يدوية؟ مهلة صمت (6) ولا مطابقة (7) تنهيان مقطع خدمة
     * واحداً؛ الجلسة اليدوية تعيد الاستماع بعدهما في الخلفية حتى إيقاف المستخدم أو حدّ أمان الصمت
     * التام.
     */
    public static boolean isSegmentEndError(int errorCode) {
        return errorCode == ERROR_SPEECH_TIMEOUT || errorCode == ERROR_NO_MATCH;
    }

    /**
     * دمج مقطع جديد في نص مجمّع بلا تكرار وبلا فقدان: - مقطع فارغ/ترقيم فقط لا يغيّر شيئاً. - مقطع
     * تراكمي يبدأ بالنص المجمّع كله (بعض الخدمات تعيد الجلسة كلها بعد إعادة الاستماع) يُلحق جديده
     * وحده بصياغة المجمّع، فلا يتكرر أوله. - مقطع هو ذيل النص المجمّع حرفياً (إعادة تسليم مقطع أخير
     * من خدمة أعيد تشغيلها) يُهمل. - تداخل كلمتين فأكثر بين ذيل المجمّع وأول المقطع (الخدمة أعادت
     * سماع آخر كلمات ثم أكملت) يُدمج مرة واحدة. تداخل كلمة واحدة لا يُدمج عمداً: تكرار كلمة عبر
     * وقفة («نعم» ثم «نعم أكيد») كلام مقصود غالباً، وحذفه فقدان لا منع تكرار. - غير ذلك يُلحق
     * المقطع بمسافة واحدة. المقارنة مطبَّعة (حالة أحرف/ترقيم/تشكيل/صور ألف) والناتج يحتفظ بصياغة
     * الخدمة الأصلية للكلمات.
     */
    public static String mergeSegmentText(String committed, String segment) {
        String base = committed == null ? "" : committed.trim();
        String next = segment == null ? "" : segment.trim();
        if (next.isEmpty()) return base;
        if (base.isEmpty()) return next;
        List<String> baseWords = new ArrayList<>();
        List<String> baseNorm = normalizedWords(base, baseWords);
        List<String> nextWords = new ArrayList<>();
        List<String> nextNorm = normalizedWords(next, nextWords);
        if (nextNorm.isEmpty()) return base;
        if (baseNorm.isEmpty()) return next;
        if (endsWithWords(baseNorm, nextNorm)) return base;
        if (startsWithWords(nextNorm, baseNorm)) {
            // تراكمي: أبقِ صياغة المجمّع وألحق الجديد وحده.
            StringBuilder out = new StringBuilder(base);
            for (int i = baseNorm.size(); i < nextWords.size(); i++) {
                out.append(' ').append(nextWords.get(i));
            }
            return out.toString();
        }
        int maxOverlap = Math.min(baseNorm.size(), nextNorm.size() - 1);
        for (int overlap = maxOverlap; overlap >= 2; overlap--) {
            if (suffixEqualsPrefix(baseNorm, nextNorm, overlap)) {
                StringBuilder out = new StringBuilder(base);
                for (int i = overlap; i < nextWords.size(); i++) {
                    out.append(' ').append(nextWords.get(i));
                }
                return out.toString();
            }
        }
        return base + " " + next;
    }

    /** كلمات أصلية ومطبَّعة متوازية؛ ترقيم وحده يُهمل. */
    private static List<String> normalizedWords(String text, List<String> originalWords) {
        List<String> normalized = new ArrayList<>();
        for (String word : text.split("\\s+")) {
            String norm = normalizeWord(word);
            if (!norm.isEmpty()) {
                originalWords.add(word);
                normalized.add(norm);
            }
        }
        return normalized;
    }

    /**
     * تطبيع كلمة للمقارنة فقط: حالة صغيرة، حذف ترقيم وتشكيل وتطويل، وتوحيد صور الألف والألف
     * المقصورة حتى لا يفلت تكرار لمجرد اختلاف إملاء الخدمة له.
     */
    private static String normalizeWord(String word) {
        StringBuilder out = new StringBuilder();
        String lower = word.toLowerCase(java.util.Locale.US);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == 'إ' || c == 'أ' || c == 'آ') c = 'ا';
            if (c == 'ى') c = 'ي';
            if (Character.isLetterOrDigit(c)) out.append(c);
        }
        return out.toString();
    }

    private static boolean startsWithWords(List<String> words, List<String> prefix) {
        if (words.size() < prefix.size()) return false;
        for (int i = 0; i < prefix.size(); i++) {
            if (!words.get(i).equals(prefix.get(i))) return false;
        }
        return true;
    }

    private static boolean endsWithWords(List<String> words, List<String> suffix) {
        if (words.size() < suffix.size()) return false;
        int offset = words.size() - suffix.size();
        for (int i = 0; i < suffix.size(); i++) {
            if (!words.get(offset + i).equals(suffix.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean suffixEqualsPrefix(List<String> base, List<String> next, int overlap) {
        int offset = base.size() - overlap;
        for (int i = 0; i < overlap; i++) {
            if (!base.get(offset + i).equals(next.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * فجوة جزئيات تُعدّ وقفة عند كشف إعادة ضبط صامتة (0.6.20): بعض الخدمات تُبقي محاولة الاستماع
     * نفسها مفتوحة بمهلات الصمت اليدوية القصوى، ثم تبدأ بعد الوقفة فرضية جزئية جديدة من الصفر دون
     * onResults/ onError يغلقان المقطع السابق. جزئي منفصل تماماً عن سابقه بعد فجوة كهذه مقطع جديد
     * يُلحق لا تصحيح يستبدل؛ التصحيحات أثناء الكلام تصل عادة أسرع وتشارك سابقه كلمات/مواضع فتبقى
     * استبدالاً.
     */
    public static final long PARTIAL_RESET_GAP_MS = 800L;

    /**
     * هل فرضيتان لنفس المقطع (تصحيح/إكمال) لا مقطعان متتاليان؟ نعم إن بدأت إحداهما بالأخرى مطبَّعة
     * (تراكمي/انكماش)، أو اشتركتا في أول كلمة (تصحيح ذيل)، أو تطابقت كلماتهما في مواضعها بما يكفي
     * (تصحيح أول كلمة: «اجتماع بكرة» ← «لقاء بكرة»). تداخل ذيل/أول وحده ليس قرابة هنا: «اذهب إلى
     * السوق» ثم «إلى السوق غداً» وصلة مقطع يدمجها mergeSegmentText مرة واحدة بعد تثبيت السابق.
     */
    private static boolean sameSegmentHypothesis(String first, String second) {
        List<String> firstWords = new ArrayList<>();
        List<String> firstNorm = normalizedWords(first, firstWords);
        List<String> secondWords = new ArrayList<>();
        List<String> secondNorm = normalizedWords(second, secondWords);
        if (firstNorm.isEmpty() || secondNorm.isEmpty()) {
            return false;
        }
        if (startsWithWords(secondNorm, firstNorm) || startsWithWords(firstNorm, secondNorm)) {
            return true;
        }
        if (firstNorm.get(0).equals(secondNorm.get(0))) {
            return true;
        }
        int sharedPositions = 0;
        int compared = Math.min(firstNorm.size(), secondNorm.size());
        for (int i = 0; i < compared; i++) {
            if (firstNorm.get(i).equals(secondNorm.get(i))) {
                sharedPositions++;
            }
        }
        return sharedPositions >= Math.max(1, compared - 1)
                && Math.abs(firstNorm.size() - secondNorm.size()) <= 1;
    }

    /** هل الجديد تراكمي يبدأ بالمقطع الحي كله؟ */
    private static boolean startsWithLiveWords(String live, String next) {
        List<String> liveWords = new ArrayList<>();
        List<String> liveNorm = normalizedWords(live, liveWords);
        List<String> nextWords = new ArrayList<>();
        List<String> nextNorm = normalizedWords(next, nextWords);
        return !liveNorm.isEmpty() && startsWithWords(nextNorm, liveNorm);
    }

    /**
     * مجمّع نص جلسة يدوية واحدة: مقاطع مثبّتة ونص جزئي حي للمقطع الجاري وحده. الجزئي يستبدل سابقه
     * داخل مقطعه ولا يُلحق به، لكن حدّ مقطع صريح (markSegmentBoundary عند انتهاء كلام/بدء كلام جديد
     * داخل المحاولة نفسها، 0.6.20) يغلق الحي: أول جزئي بعده مقطع جديد يُلحق بنهاية المجمّع السابق
     * إلا إن كان تراكمياً يبدأ به كله، بينما نهائي المقطع المغلق نفسه ما زال يصحّحه إن كان قريباً
     * منه. وإعادة ضبط صامتة بلا أي callback حدودي تُكشف بفجوة زمنية وجزئي منفصل تماماً. نهائي منفصل
     * عن الحي لا يرمي الحي: يثبّته أولاً ثم يلحق النهائي، فلا يضيع كلام قبل وقفة مهما سلّمت الخدمة
     * المقطع التالي وحده. نهائي فارغ يثبّت الجزئي الظاهر، وخطأ/مهلة يثبّتانه قبل إعادة الاستماع.
     * fullText هو ما تحمله onPartial دائماً: المجمّع الكامل لا مقطعاً وحده، بقواعد mergeSegmentText
     * نفسها فلا تكرار عند الوصل ولا حذف كلمات جديدة. يُستعمل على الخيط الرئيسي فقط (callbacks
     * الخدمة).
     */
    public static final class SegmentCollector {
        private String committed = "";
        private String live = "";
        // الحي أغلقه انتهاء كلام مقطعه: جزئي تالٍ مقطع
        // جديد، ونهائي قريب منه تصحيح له لا إلحاق بعده.
        private boolean liveClosed;
        // آخر جزئي غير فارغ بساعة المستدعي الرتيبة،
        // لكشف إعادة ضبط صامتة؛ -1 بلا توقيت معروف.
        private long lastPartialAtMs = -1L;

        /** المقاطع المثبّتة وحدها دون الجزئي الحي. */
        public String committedText() {
            return committed;
        }

        /** جزئي المقطع الجاري كما بلّغته الخدمة أخيراً. */
        public String liveText() {
            return live;
        }

        /** النص المجمّع الكامل المعروض/المسلَّم. */
        public String fullText() {
            return mergeSegmentText(committed, live);
        }

        public boolean isEmpty() {
            return fullText().isEmpty();
        }

        public boolean hasLive() {
            return !live.isEmpty();
        }

        /** هل أُغلق الحي بحدّ مقطع ولم يبدأ مقطع تالٍ بعد؟ */
        public boolean isLiveClosed() {
            return liveClosed;
        }

        /**
         * حدّ مقطع داخل محاولة الاستماع نفسها (انتهاء كلام، أو بدء كلام جديد بعد وقفة): الحي الحالي
         * يصير مقطعاً سابقاً مغلقاً لا يستبدله جزئي المقطع التالي. لا يثبّته فوراً حتى يبقى نهائي
         * مقطعه القادم قادراً على تصحيحه؛ التثبيت يحدث عند أول جزئي مقطع جديد أو نهائي منفصل أو
         * commitLivePartial. بلا حي لا أثر، وتكراره آمن. يرجع المجمّع الكامل كما هو معروضاً.
         */
        public String markSegmentBoundary() {
            if (!live.isEmpty()) liveClosed = true;
            return fullText();
        }

        /** تثبيت الحي المغلق/الجاري في المجمّع وتصفيره. */
        private void freezeLive() {
            if (!live.isEmpty()) {
                committed = mergeSegmentText(committed, live);
                live = "";
            }
            liveClosed = false;
        }

        /**
         * جزئي جديد بلا توقيت معروف: يستبدل سابقه داخل مقطعه، ويُلحق بعد حدّ مقطع صريح. جزئي فارغ
         * عابر لا يمحو ما ظهر ولا يفتح مقطعاً مغلقاً. يرجع المجمّع الكامل دائماً.
         */
        public String updatePartial(String partial) {
            return updatePartial(partial, -1L);
        }

        /**
         * جزئي جديد بساعة رتيبة (elapsedRealtime عند المستدعي): بعد حدّ مقطع صريح يُلحق بنهاية
         * السابق إلا تراكمياً يبدأ به كله فيكمله؛ وبلا حدّ صريح، جزئي منفصل تماماً عن الحي بعد فجوة
         * وقفة إعادةُ ضبط صامتة من الخدمة فيُثبَّت السابق ويبدأ مقطع جديد، بينما تصحيح قريب
         * الكلمات/المواضع أو سريع الوصول يستبدل الحي كما قبل. يرجع المجمّع الكامل دائماً، فيعرض
         * الجزئي الحي كل ما قيل من أول ضغطة.
         */
        public String updatePartial(String partial, long nowMs) {
            String next = partial == null ? "" : partial.trim();
            if (next.isEmpty()) return fullText();
            if (!live.isEmpty() && liveClosed) {
                if (startsWithLiveWords(live, next)) {
                    // تراكمي يكمل المقطع المغلق نفسه.
                    liveClosed = false;
                } else {
                    freezeLive();
                }
            } else if (!live.isEmpty()
                    && nowMs >= 0L
                    && lastPartialAtMs >= 0L
                    && nowMs - lastPartialAtMs >= PARTIAL_RESET_GAP_MS
                    && !sameSegmentHypothesis(live, next)) {
                freezeLive();
            }
            live = next;
            if (nowMs >= 0L) lastPartialAtMs = nowMs;
            return fullText();
        }

        /**
         * تثبيت نهائي مقطع أنهته الخدمة وتصفير جزئيه: نهائي قريب من الحي تصحيح له يحلّ محله (ولو
         * بعد حدّ مقطع)، ونهائي منفصل عنه مقطع تالٍ سلّمته الخدمة وحده فيُثبَّت الحي أولاً ثم يُلحق
         * النهائي بلا تكرار وصلة وبلا رمي كلام قبل الوقفة. نهائي فارغ يثبّت الجزئي الظاهر. يرجع
         * المجمّع الكامل بعد التثبيت.
         */
        public String commitSegment(String segment) {
            String next = segment == null ? "" : segment.trim();
            if (next.isEmpty()) {
                freezeLive();
            } else if (!live.isEmpty() && !sameSegmentHypothesis(live, next)) {
                freezeLive();
                committed = mergeSegmentText(committed, next);
            } else {
                committed = mergeSegmentText(committed, next);
                live = "";
                liveClosed = false;
            }
            lastPartialAtMs = -1L;
            return committed;
        }

        /**
         * تثبيت الجزئي الحي كما هو عند خطأ/مهلة/إيقاف بلا نهائي مقطع، فلا يضيع كلام ظهر للمستخدم.
         * يرجع المجمّع الكامل بعد التثبيت.
         */
        public String commitLivePartial() {
            freezeLive();
            lastPartialAtMs = -1L;
            return committed;
        }

        /** تصفير كامل لجلسة جديدة. */
        public void reset() {
            committed = "";
            live = "";
            liveClosed = false;
            lastPartialAtMs = -1L;
        }
    }

    // ---------------------------------------------------------------
    // 0.6.15: تصنيف أخطاء خدمة التعرف
    // ---------------------------------------------------------------

    // رموز SpeechRecognizer الحرفية (عقد نظامي، لا تُغيَّر).
    public static final int ERROR_NETWORK_TIMEOUT = 1;
    public static final int ERROR_NETWORK = 2;
    public static final int ERROR_AUDIO = 3;
    public static final int ERROR_SERVER = 4;
    public static final int ERROR_CLIENT = 5;
    public static final int ERROR_SPEECH_TIMEOUT = 6;
    public static final int ERROR_NO_MATCH = 7;
    public static final int ERROR_RECOGNIZER_BUSY = 8;
    public static final int ERROR_INSUFFICIENT_PERMISSIONS = 9;
    public static final int ERROR_TOO_MANY_REQUESTS = 10;
    public static final int ERROR_SERVER_DISCONNECTED = 11;
    public static final int ERROR_LANGUAGE_NOT_SUPPORTED = 12;
    public static final int ERROR_LANGUAGE_UNAVAILABLE = 13;
    public static final int ERROR_CANNOT_CHECK_SUPPORT = 14;

    /**
     * رمز خاص بالتطبيق (ليس نظامياً): لا خدمة تعرف أصلاً أو محرك مدمر/غير قابل للبدء. سالب حتى لا
     * يصطدم برمز نظامي.
     */
    public static final int ERROR_SERVICE_UNAVAILABLE = -1;

    /** أنواع الخطأ المعروضة للمستخدم، لا رموز الخدمة الخام. */
    public enum ErrorKind {
        NETWORK,
        NO_SPEECH,
        UNAVAILABLE,
        PERMISSION,
        BUSY,
        LANGUAGE,
        OTHER
    }

    /** تصنيف رمز خطأ خدمة التعرف لنوع مفهوم. */
    public static ErrorKind classifyError(int errorCode) {
        switch (errorCode) {
            case ERROR_NETWORK_TIMEOUT:
            case ERROR_NETWORK:
            case ERROR_SERVER:
            case ERROR_SERVER_DISCONNECTED:
            case ERROR_TOO_MANY_REQUESTS:
                return ErrorKind.NETWORK;
            case ERROR_SPEECH_TIMEOUT:
            case ERROR_NO_MATCH:
                return ErrorKind.NO_SPEECH;
            case ERROR_SERVICE_UNAVAILABLE:
            case ERROR_CANNOT_CHECK_SUPPORT:
                return ErrorKind.UNAVAILABLE;
            case ERROR_INSUFFICIENT_PERMISSIONS:
                return ErrorKind.PERMISSION;
            case ERROR_RECOGNIZER_BUSY:
                return ErrorKind.BUSY;
            case ERROR_LANGUAGE_NOT_SUPPORTED:
            case ERROR_LANGUAGE_UNAVAILABLE:
                return ErrorKind.LANGUAGE;
            case ERROR_AUDIO:
            case ERROR_CLIENT:
            default:
                return ErrorKind.OTHER;
        }
    }

    /**
     * مفتاح عربي لرسالة الخطأ يُترجم بـ t() عند العرض. مفتاح UNAVAILABLE هو نفسه مفتاح 6.12 المترجم
     * أصلاً.
     */
    public static String errorMessageKey(ErrorKind kind) {
        if (kind == null) kind = ErrorKind.OTHER;
        switch (kind) {
            case NETWORK:
                return "تعذّر التعرف على الكلام بسبب الشبكة. تحقق من اتصالك ثم حاول مجدداً.";
            case NO_SPEECH:
                return "لم أسمع كلاماً — انتهت مهلة الاستماع. حاول مجدداً وتكلّم بعد ظهور مؤشر"
                           + " الاستماع.";
            case UNAVAILABLE:
                return "لا توجد خدمة تعرف على الكلام على هذا الجهاز، فلا يعمل الإدخال الصوتي. يمكنك"
                           + " الكتابة كالمعتاد.";
            case PERMISSION:
                return "بدون إذن الميكروفون لا يعمل الإدخال الصوتي، وبقية التطبيق تعمل كالمعتاد."
                           + " يمكنك منح الإذن من إعدادات التطبيق ثم المحاولة مجدداً.";
            case BUSY:
                return "خدمة التعرف على الكلام مشغولة الآن. انتظر لحظة ثم حاول مجدداً.";
            case LANGUAGE:
                return "لغة الكلام الحالية غير مدعومة في خدمة التعرف على هذا الجهاز. جرّب لغة واجهة"
                           + " أخرى أو اكتب النص.";
            case OTHER:
            default:
                return "تعذّر إتمام الإدخال الصوتي. حاول مجدداً أو اكتب النص.";
        }
    }

    /** مفتاح رسالة الخطأ من رمز الخدمة مباشرة. */
    public static String errorMessageKeyForCode(int errorCode) {
        return errorMessageKey(classifyError(errorCode));
    }

    /**
     * هل إعادة المحاولة فوراً معقولة؟ الشبكة/الصمت/الانشغال نعم؛ الإذن/غياب الخدمة/اللغة تحتاج
     * فعلاً من المستخدم أو تغيير إعداد أولاً فلا زر إعادة عبثي.
     */
    public static boolean isRetryable(ErrorKind kind) {
        return kind == ErrorKind.NETWORK
                || kind == ErrorKind.NO_SPEECH
                || kind == ErrorKind.BUSY
                || kind == ErrorKind.OTHER;
    }

    /**
     * هل يُبقى النص الجزئي الظاهر عند هذا الخطأ؟ دائماً نعم: كلام تشكّل أمام المستخدم لا يمحوه فشل
     * لاحق؛ الإلغاء الصريح وحده يزيله (Dictation.cancel).
     */
    public static boolean keepPartialOnError(ErrorKind kind) {
        return true;
    }

    /**
     * مسافة لازمة قبل الإدراج إن انتهى ما قبله بحرف غير مسافة، وبعده إن بدأ ما بعده بحرف غير مسافة
     * وعلامة ترقيم ملتصقة.
     */
    private static boolean needsSpace(String side, boolean isBefore) {
        if (side.isEmpty()) return false;
        char edge = isBefore ? side.charAt(side.length() - 1) : side.charAt(0);
        if (Character.isWhitespace(edge)) return false;
        if (!isBefore && ".,!?؟،؛:…".indexOf(edge) >= 0) return false;
        return true;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
