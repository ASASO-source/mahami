import io.github.asaso.mahami.SoundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * اختبارات JVM لمسار «خلاط نظيف» في 0.6.34: لا قنوات ثابتة افتراضية في الخلاط (مطر/رياح/أمواج/نار
 * هادئة/مقهى أو غيرها)، القناة تظهر فقط إن أُضيفت من منتقي الأصوات أو وصفة مزج، إزالة سريعة لكل
 * قناة مضافة، وصفات (مطر هادئ، مطر ونار، أمواج ورياح، مقهى ومطر، حفظ مزيج) تضيف قنواتها، إعادة ضبط
 * نظيفة بلا قنوات فارغة، ومزيج محفوظ قائم (v1/v2) لا يضيع عند الترقية ويظهر قنواته المهيأة. منطق
 * نقي وربط مصدر الواجهة (سطر حالة واحد، RTL، ثبات تمرير) فقط؛ المظهر الفعلي يُثبت على الجهاز.
 */
public class V0634CleanMixerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        String[] roots = {"", "../", "android-tasks-app/"};
        for (String root : roots) {
            File f = new File(root + path);
            if (f.isFile()) {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)
                        .replaceAll("\\s+", " ")
                        .replace("\" + \" ", " ")
                        .replace("\" + \"", "")
                        .replace("( ", "(")
                        .replace(" )", ")");
            }
        }
        throw new AssertionError("مصدر مفقود: " + path);
    }

    private static int count(String text, String needle) {
        int n = 0;
        int at = 0;
        while ((at = text.indexOf(needle, at)) >= 0) {
            n++;
            at += needle.length();
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        testCleanDefault();
        testPickerAddRemove();
        testRecipes();
        testReset();
        testUpgradeMigration();
        testSourceWiring();
        System.out.println("V0634CleanMixerTest: " + passed + " فحصاً ناجحاً");
    }

    /** لا قناة ثابتة افتراضية: مزيج جديد/افتراضي/فاسد نظيف. */
    private static void testCleanDefault() {
        int[] fixed = {
            SoundLogic.SOUND_RAIN,
            SoundLogic.SOUND_WIND,
            SoundLogic.SOUND_WAVES,
            SoundLogic.SOUND_FIRE,
            SoundLogic.SOUND_CAFE
        };
        SoundLogic.Mix clean = SoundLogic.Mix.defaultMix();
        check(
                clean.master == 70
                        && clean.addedCount() == 0
                        && clean.activeCount() == 0
                        && clean.isSilent(),
                "الافتراضي نظيف: لا مضافة ولا مسموعة");
        for (int id : fixed) {
            check(
                    !clean.isAdded(id)
                            && !clean.isAudible(id)
                            && clean.levelOf(id) == 0
                            && clean.gainFor(id) == 0,
                    "لا قناة ثابتة افتراضية " + id);
        }
        check(
                SoundLogic.Mix.decode(null).addedCount() == 0
                        && SoundLogic.Mix.decode(null).isSilent(),
                "لا حفظ سابق = خلاط فارغ لا مطر افتراضي");
        check(
                SoundLogic.Mix.decode("فساد").addedCount() == 0
                        && SoundLogic.Mix.decode("فساد").master == 70
                        && SoundLogic.Mix.decode("v9:1:2").addedCount() == 0,
                "حفظ فاسد/مجهول = نظيف بلا قناة شبحية");
    }

    /** إضافة من المنتقي، إطفاء يبقيها، إزالة سريعة تخفيها. */
    private static void testPickerAddRemove() {
        boolean[] draft = new boolean[SoundLogic.SOUND_COUNT];
        draft[SoundLogic.SOUND_RAIN] = true;
        draft[SoundLogic.SOUND_CAFE] = true;
        SoundLogic.Mix added = SoundLogic.applyPickerSelection(SoundLogic.Mix.defaultMix(), draft);
        check(
                added.addedCount() == 2
                        && added.isAdded(SoundLogic.SOUND_RAIN)
                        && added.isAdded(SoundLogic.SOUND_CAFE)
                        && added.isAudible(SoundLogic.SOUND_RAIN)
                        && added.levelOf(SoundLogic.SOUND_RAIN) == SoundLogic.DEFAULT_CHANNEL_LEVEL,
                "تأكيد المنتقي يضيف المختارة فقط ويشغّلها");
        check(
                !added.isAdded(SoundLogic.SOUND_WIND)
                        && !added.isAdded(SoundLogic.SOUND_WAVES)
                        && !added.isAdded(SoundLogic.SOUND_FIRE),
                "غير المختارة لا تظهر قنوات ثابتة");

        // إلغاء اختيار مطر في المنتقي: تُطفأ وتبقى مضافة بمستواها
        added.setLevel(SoundLogic.SOUND_RAIN, 55);
        boolean[] draft2 = SoundLogic.pickerSelection(added);
        draft2[SoundLogic.SOUND_RAIN] = false;
        SoundLogic.Mix muted = SoundLogic.applyPickerSelection(added, draft2);
        check(
                !muted.isAudible(SoundLogic.SOUND_RAIN)
                        && muted.isAdded(SoundLogic.SOUND_RAIN)
                        && muted.levelOf(SoundLogic.SOUND_RAIN) == 55
                        && muted.gainFor(SoundLogic.SOUND_RAIN) == 0,
                "إلغاء اختيار يطفئ ويحفظ المستوى والقناة مضافة");
        // تأكيد منتقٍ بلا تغيير لا يزيل قناة مضافة مطفأة
        SoundLogic.Mix confirmed =
                SoundLogic.applyPickerSelection(muted, SoundLogic.pickerSelection(muted));
        check(
                confirmed.isAdded(SoundLogic.SOUND_RAIN)
                        && !confirmed.isAudible(SoundLogic.SOUND_RAIN)
                        && confirmed.isAudible(SoundLogic.SOUND_CAFE),
                "تأكيد بلا تغيير يبقي المضافة المطفأة");

        // إطفاء زر القناة وخفض منزلقها للصفر لا يزيلانها
        SoundLogic.Mix toggled = added.copy();
        toggled.setEnabled(SoundLogic.SOUND_CAFE, false);
        check(
                toggled.isAdded(SoundLogic.SOUND_CAFE) && !toggled.isAudible(SoundLogic.SOUND_CAFE),
                "إطفاء القناة يبقيها ظاهرة في الخلاط");
        toggled.setLevel(SoundLogic.SOUND_CAFE, 0);
        check(
                toggled.isAdded(SoundLogic.SOUND_CAFE)
                        && toggled.levelOf(SoundLogic.SOUND_CAFE) == 0,
                "منزلق صفر يبقي القناة مضافة");
        toggled.setEnabled(SoundLogic.SOUND_CAFE, true);
        check(
                toggled.isAudible(SoundLogic.SOUND_CAFE)
                        && toggled.levelOf(SoundLogic.SOUND_CAFE)
                                == SoundLogic.DEFAULT_CHANNEL_LEVEL,
                "إعادة تشغيل صفرية المستوى ترفعها للافتراضي");

        // إزالة سريعة: تختفي وتُطفأ ويبقى مستواها لإعادة الإضافة
        SoundLogic.Mix removed = muted.copy();
        check(
                removed.removeChannel(SoundLogic.SOUND_RAIN)
                        && !removed.isAdded(SoundLogic.SOUND_RAIN)
                        && !removed.isAudible(SoundLogic.SOUND_RAIN)
                        && removed.gainFor(SoundLogic.SOUND_RAIN) == 0
                        && removed.levelOf(SoundLogic.SOUND_RAIN) == 55
                        && removed.addedCount() == 1,
                "إزالة سريعة تخفي القناة وتصمتها وتحفظ مستواها");
        check(!removed.removeChannel(SoundLogic.SOUND_WIND), "إزالة قناة غير مضافة لا تفعل شيئاً");
        boolean[] draft3 = new boolean[SoundLogic.SOUND_COUNT];
        draft3[SoundLogic.SOUND_RAIN] = true;
        draft3[SoundLogic.SOUND_CAFE] = true;
        SoundLogic.Mix readded = SoundLogic.applyPickerSelection(removed, draft3);
        check(
                readded.isAdded(SoundLogic.SOUND_RAIN)
                        && readded.isAudible(SoundLogic.SOUND_RAIN)
                        && readded.levelOf(SoundLogic.SOUND_RAIN) == 55,
                "إعادة إضافة من المنتقي تعيد المستوى المحفوظ");
    }

    /** وصفات جاهزة ومحفوظة تضيف قنواتها وحدها عند اختيارها. */
    private static void testRecipes() {
        List<SoundLogic.Recipe> presets = SoundLogic.builtInRecipes();
        check(presets.size() == 5, "خمس وصفات جاهزة كما كانت");
        String[] names = {"مطر هادئ", "مطر ونار", "أمواج ورياح", "مقهى ومطر", "تركيز عميق"};
        for (int i = 0; i < names.length; i++) {
            check(names[i].equals(presets.get(i).name), "وصفة جاهزة " + names[i]);
            SoundLogic.Mix recipeMix = presets.get(i).mix;
            check(
                    recipeMix.addedCount() == recipeMix.activeCount()
                            && recipeMix.addedCount() >= 1,
                    "قنوات الوصفة مضافة مسموعة فقط " + names[i]);
        }
        check(
                presets.get(0).mix.isAdded(SoundLogic.SOUND_RAIN)
                        && presets.get(0).mix.addedCount() == 1,
                "مطر هادئ يضيف مطراً فقط");
        check(
                presets.get(1).mix.isAdded(SoundLogic.SOUND_RAIN)
                        && presets.get(1).mix.isAdded(SoundLogic.SOUND_FIRE)
                        && presets.get(1).mix.addedCount() == 2,
                "مطر ونار يضيف قناتيه");
        check(
                presets.get(2).mix.isAdded(SoundLogic.SOUND_WAVES)
                        && presets.get(2).mix.isAdded(SoundLogic.SOUND_WIND)
                        && presets.get(2).mix.addedCount() == 2,
                "أمواج ورياح يضيف قناتيه");
        check(
                presets.get(3).mix.isAdded(SoundLogic.SOUND_CAFE)
                        && presets.get(3).mix.isAdded(SoundLogic.SOUND_RAIN)
                        && presets.get(3).mix.addedCount() == 2,
                "مقهى ومطر يضيف قناتيه");

        // تطبيق وصفة على خلاط فيه قناة إضافية: تختفي الإضافية
        SoundLogic.Mix current = SoundLogic.Mix.defaultMix();
        current.addChannel(SoundLogic.SOUND_CAFE);
        current.setLevel(SoundLogic.SOUND_CAFE, 45);
        SoundLogic.Mix applied = SoundLogic.applyRecipe(current, presets.get(0), new String[0]);
        check(
                applied.addedCount() == 1
                        && applied.isAudible(SoundLogic.SOUND_RAIN)
                        && !applied.isAdded(SoundLogic.SOUND_CAFE)
                        && !applied.isAudible(SoundLogic.SOUND_CAFE)
                        && applied.gainFor(SoundLogic.SOUND_CAFE) == 0,
                "اختيار وصفة يضيف قنواتها ويزيل ما ليس فيها");
        check(
                SoundLogic.mixMatchesRecipe(applied, presets.get(0)),
                "رقاقة الوصفة المطبقة مميزة كمفعّلة");
        // مستوى محفوظ لقناة مزالة لا يكسر مطابقة الوصفة
        applied.levels[SoundLogic.SOUND_CAFE] = 45;
        check(
                SoundLogic.mixMatchesRecipe(applied, presets.get(0)),
                "مستوى قناة مزالة لا يكسر مطابقة وصفة");

        // حفظ مزيج كوصفة: قناة مضافة مطفأة تبقى في الوصفة
        SoundLogic.Mix toSave = SoundLogic.Mix.defaultMix();
        toSave.master = 66;
        toSave.addChannel(SoundLogic.SOUND_WAVES);
        toSave.setLevel(SoundLogic.SOUND_WAVES, 40);
        toSave.addChannel(SoundLogic.SOUND_WIND);
        toSave.setLevel(SoundLogic.SOUND_WIND, 30);
        toSave.setEnabled(SoundLogic.SOUND_WIND, false);
        List<SoundLogic.Recipe> user = SoundLogic.upsertUserRecipe(null, "وصفتي", toSave);
        String encoded = SoundLogic.encodeUserRecipes(user);
        check(encoded.contains("\tv3:"), "وصفة محفوظة بصيغة v3 تحمل حالة الإضافة");
        List<SoundLogic.Recipe> decoded = SoundLogic.decodeUserRecipes(encoded);
        check(
                decoded.size() == 1
                        && decoded.get(0).mix.isAdded(SoundLogic.SOUND_WIND)
                        && !decoded.get(0).mix.isAudible(SoundLogic.SOUND_WIND)
                        && decoded.get(0).mix.levelOf(SoundLogic.SOUND_WIND) == 30
                        && decoded.get(0).mix.isAudible(SoundLogic.SOUND_WAVES)
                        && decoded.get(0).mix.master == 66,
                "حفظ مزيج يعيد قنواته المضافة ولو مطفأة");
        SoundLogic.Mix appliedUser =
                SoundLogic.applyRecipe(SoundLogic.Mix.defaultMix(), decoded.get(0), new String[0]);
        check(
                appliedUser.addedCount() == 2
                        && SoundLogic.mixMatchesRecipe(appliedUser, decoded.get(0)),
                "تطبيق وصفة محفوظة يضيف قنواتها");

        // وصفة محفوظة قديمة بصيغة v2 تُفكّ بترحيل الإضافة
        List<SoundLogic.Recipe> oldUser =
                SoundLogic.decodeUserRecipes(
                        "قديمة\tv2:70:60,30,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0" + ":10000000000000000:");
        check(
                oldUser.size() == 1
                        && oldUser.get(0).mix.isAdded(SoundLogic.SOUND_RAIN)
                        && oldUser.get(0).mix.isAdded(SoundLogic.SOUND_WIND)
                        && !oldUser.get(0).mix.isAudible(SoundLogic.SOUND_WIND)
                        && oldUser.get(0).mix.addedCount() == 2,
                "وصفة v2 قديمة تظهر قنواتها المهيأة");
    }

    /** إعادة ضبط نظيفة: لا قنوات ثابتة فارغة، والمحلي يبقى. */
    private static void testReset() {
        SoundLogic.Mix current =
                SoundLogic.applyRecipe(
                        SoundLogic.Mix.defaultMix(),
                        SoundLogic.builtInRecipes().get(1),
                        new String[] {"local_a"});
        current.ensureLocal("local_a");
        current.setLocalLevel("local_a", 70);
        SoundLogic.Mix reset =
                SoundLogic.applyRecipe(
                        current,
                        new SoundLogic.Recipe("", SoundLogic.Mix.defaultMix(), true),
                        new String[] {"local_a"});
        check(
                reset.master == 70
                        && reset.addedCount() == 0
                        && reset.activeCount() == 0
                        && reset.isSilent(),
                "إعادة ضبط بلا أي قناة مدمجة مضافة أو مسموعة");
        check(
                !reset.isAdded(SoundLogic.SOUND_RAIN)
                        && !reset.isAdded(SoundLogic.SOUND_FIRE)
                        && reset.levelOf(SoundLogic.SOUND_RAIN) == 0,
                "إعادة ضبط لا تعيد مطراً/ناراً ثابتة فارغة");
        check(
                reset.localById("local_a") != null
                        && !reset.localById("local_a").enabled
                        && reset.localById("local_a").level == 70,
                "إعادة ضبط تبقي القناة المحلية مطفأة بمستواها");
    }

    /** مزيج محفوظ قائم لا يضيع عند ترقية ويظهر قنواته. */
    private static void testUpgradeMigration() {
        // v2 قائم: مطر60 مشغّل، رياح30 مطفأة مهيأة، أمواج35
        // مشغّلة، مقهى صفر ببتّ تشغيل، وقناة محلية مشغّلة
        SoundLogic.Mix old =
                SoundLogic.Mix.decode(
                        "v2:81:60,30,35,0,0,0,0,0,0,0,0,0,0,0,0,0,0"
                                + ":10101000000000000:local_a=55:1");
        check(old.master == 81 && old.activeCount() == 3, "مزيج v2 قائم يبقى مسموعاً كما كان");
        check(
                old.isAdded(SoundLogic.SOUND_RAIN)
                        && old.isAdded(SoundLogic.SOUND_WAVES)
                        && old.isAudible(SoundLogic.SOUND_RAIN)
                        && old.levelOf(SoundLogic.SOUND_WAVES) == 35,
                "قنوات v2 المشغّلة تظهر في الخلاط");
        check(
                old.isAdded(SoundLogic.SOUND_WIND)
                        && !old.isAudible(SoundLogic.SOUND_WIND)
                        && old.levelOf(SoundLogic.SOUND_WIND) == 30,
                "قناة v2 مطفأة بمستوى تظهر مطفأة بمستواها");
        check(
                !old.isAdded(SoundLogic.SOUND_CAFE)
                        && !old.isAdded(SoundLogic.SOUND_FIRE)
                        && old.addedCount() == 3,
                "قنوات v2 صفرية لا تظهر صفوفاً ثابتة فارغة");
        check(
                old.localById("local_a") != null
                        && old.localById("local_a").enabled
                        && old.localById("local_a").level == 55,
                "قناة محلية قائمة لا تضيع عند الترقية");

        // ذهاب وعودة v3 يحفظ الإضافة ولو مطفأة والمحلية
        String v3 = old.encodeV3();
        check(v3.startsWith("v3:81:"), "حفظ جديد بصيغة v3");
        SoundLogic.Mix roundTrip = SoundLogic.Mix.decode(v3);
        check(
                roundTrip.addedCount() == 3
                        && roundTrip.isAdded(SoundLogic.SOUND_WIND)
                        && !roundTrip.isAudible(SoundLogic.SOUND_WIND)
                        && roundTrip.levelOf(SoundLogic.SOUND_WIND) == 30
                        && roundTrip.localById("local_a") != null
                        && roundTrip.encodeV3().equals(v3),
                "v3 ذهاب وعودة ثابت بقنواته المضافة");

        // قناة أُزيلت (مستوى محفوظ، غير مضافة) لا تعود بعد الحفظ
        SoundLogic.Mix removed = roundTrip.copy();
        removed.removeChannel(SoundLogic.SOUND_WIND);
        SoundLogic.Mix removedBack = SoundLogic.Mix.decode(removed.encodeV3());
        check(
                !removedBack.isAdded(SoundLogic.SOUND_WIND)
                        && removedBack.levelOf(SoundLogic.SOUND_WIND) == 30
                        && removedBack.addedCount() == 2,
                "قناة مزالة لا تعود صفّاً بعد إعادة التشغيل");

        // v1 أقدم: المهيأة بمستوى تظهر، والصفرية لا تظهر
        SoundLogic.Mix v1 = SoundLogic.Mix.decode("v1:81:60,0,35,0,0,0,0,0");
        check(
                v1.migratedFromV1
                        && v1.addedCount() == 2
                        && v1.isAdded(SoundLogic.SOUND_RAIN)
                        && v1.isAdded(SoundLogic.SOUND_WAVES)
                        && !v1.isAdded(SoundLogic.SOUND_WIND)
                        && v1.activeCount() == 2,
                "مزيج v1 قائم يظهر قنواته المهيأة فقط");

        // صيغة v2 للتوافق تبقى حرفياً قابلة للفكّ
        String v2 = old.encodeV2();
        check(
                v2.startsWith("v2:81:") && SoundLogic.Mix.decode(v2).activeCount() == 3,
                "encodeV2 توافقية كما كانت");
    }

    /** ربط الواجهة: صفوف مضافة فقط، سطر حالة واحد، RTL، تمرير. */
    private static void testSourceWiring() throws Exception {
        String soundUi = source("app/src/io/github/asaso/mahami/SoundUi.java");
        String focus = source("app/src/io/github/asaso/mahami/FocusActivity.java");
        String engine = source("app/src/io/github/asaso/mahami/AmbientEngine.java");

        check(
                soundUi.contains("if (!mix.mixerVisible(id)) continue;"),
                "الخلاط يعرض القنوات المضافة فقط");
        check(
                soundUi.contains("mix.mixerVisibleCount() == 0")
                        && soundUi.contains("لا قنوات في الخلاط بعد — أضف صوتاً من منتقي "),
                "حالة خلاط فارغ توجه للمنتقي/الوصفات");
        check(
                soundUi.contains("\"إزالة\"")
                        && soundUi.contains("removeChannel(soundId)")
                        && soundUi.contains("أُزيلت القناة من الخلاط"),
                "زر إزالة سريع لكل قناة مدمجة مضافة");
        check(
                soundUi.contains("confirmDeleteLocal(a, meta)"),
                "قناة محلية تبقى بحذف ملفها المؤكد كما كانت");
        check(
                soundUi.contains("showSoundPicker(a)")
                        && soundUi.contains("applyPickerSelection(")
                        && soundUi.contains("builtInRecipes()")
                        && soundUi.contains("showSaveRecipeDialog(a)")
                        && soundUi.contains("Mix.defaultMix()"),
                "منتقٍ ووصفات وحفظ مزيج وإعادة ضبط باقية");
        check(
                soundUi.contains("أضف صوتاً من منتقي الأصوات أو اختر وصفة مزج أولاً"),
                "تشغيل خلاط فارغ يوجه لإضافة صوت أولاً");

        // سطر «صوت الخلفية متوقف» مرة واحدة: ترويسة القسم فقط
        check(
                count(soundUi, "\"صوت الخلفية متوقف\"") == 0 && !soundUi.contains("statusTextAr()"),
                "لا سطر حالة مكرر داخل الخلاط");
        check(
                count(focus, "\"صوت الخلفية متوقف\"") == 1
                        && focus.contains("void refreshSoundSummary()")
                        && soundUi.contains("a.refreshSoundSummary()"),
                "سطر الحالة الوحيد في الترويسة ويُحدَّث في موضعه");

        // حفظ v3 وترحيل v1/v2 فقط دون كتابة فوق صيغة مجهولة
        check(
                engine.contains("authoritativeMix.encodeV3()")
                        && engine.contains("decoded.encodeV3()")
                        && engine.contains("startsWith(\"v1:\")")
                        && engine.contains("startsWith(\"v2:\")"),
                "حفظ v3 وترحيل لمرة واحدة من v1/v2");

        // RTL/LTR وثبات تمرير عند الإزالة/إعادة البناء
        check(
                soundUi.contains("setLayoutDirection(a.layoutDir())")
                        && soundUi.contains("setMarginStart(a.dp(4))"),
                "صف القناة وزر الإزالة باتجاه وفواصل منطقية");
        check(
                soundUi.contains("a.rebuildFromSoundUi()")
                        && focus.contains("scrollView.getScrollY()")
                        && focus.contains("target.scrollTo(0,"),
                "إزالة/وصفة تعيد البناء مع حفظ موضع التمرير");
    }
}
