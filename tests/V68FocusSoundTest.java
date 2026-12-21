import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.SoundLogic;

import java.util.ArrayList;
import java.util.List;

/**
 * اختبارات JVM لمنطق 6.8-beta (مسار أ): ترحيل مزيج 6.7 إلى v2 بحالة تشغيل مستقلة عن المستوى (إصلاح
 * «القنوات 0٪»)، قنوات محلية وسقوفها وبياناتها، وصفات مزج جاهزة ومحفوظة، رموز نغمات تشمل صوتاً
 * محلياً مع بقاء كتم/اهتزاز، تعتيم ناعم إضافي وضبابية تقريبية، وتلاشٍ متقاطع لحلقة محلية. منطق نقي
 * فقط.
 */
public class V68FocusSoundTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkNear(double actual, double expected, double tolerance, String name) {
        check(
                Math.abs(actual - expected) <= tolerance,
                name + " (actual=" + actual + " expected=" + expected + ")");
    }

    public static void main(String[] args) {
        // ---------- ترحيل مزيج 6.7 (v1) ----------
        // حالة المستخدم المبلّغة: مستوى عام 81 وقنوات بمستويات
        SoundLogic.Mix migrated = SoundLogic.Mix.decode("v1:81:60,0,35,0,0,0,0,0");
        check(migrated.migratedFromV1, "v1 يُعلَّم مرحّلاً");
        check(migrated.master == 81, "المستوى العام 81 يبقى كما هو");
        check(
                migrated.levelOf(SoundLogic.SOUND_RAIN) == 60
                        && migrated.isEnabled(SoundLogic.SOUND_RAIN),
                "مطر 60 مشغّل بعد الترحيل");
        check(
                migrated.levelOf(SoundLogic.SOUND_WAVES) == 35
                        && migrated.isEnabled(SoundLogic.SOUND_WAVES),
                "أمواج 35 مشغّلة بعد الترحيل");
        check(
                migrated.levelOf(SoundLogic.SOUND_WIND) == 0
                        && !migrated.isEnabled(SoundLogic.SOUND_WIND),
                "رياح صفر مطفأة بعد الترحيل");
        check(migrated.activeCount() == 2 && !migrated.isSilent(), "قناتان مسموعتان بعد الترحيل");
        check(
                migrated.gainFor(SoundLogic.SOUND_RAIN) > 0
                        && migrated.gainFor(SoundLogic.SOUND_WIND) == 0,
                "كسب المشغّلة موجب والمطفأة صفر");

        // كل القنوات صفر مع مستوى عام مرتفع: لا اختراع مستويات،
        // لكن تشغيل قناة واحدة يعيدها لمستوى افتراضي مسموع فوراً
        SoundLogic.Mix allZero = SoundLogic.Mix.decode("v1:81:0,0,0,0,0,0,0,0");
        check(
                allZero.master == 81 && allZero.isSilent() && allZero.activeCount() == 0,
                "كلها صفر صامتة بصدق بعد الترحيل");
        check(
                allZero.setEnabled(SoundLogic.SOUND_RAIN, true)
                        && allZero.levelOf(SoundLogic.SOUND_RAIN)
                                == SoundLogic.DEFAULT_CHANNEL_LEVEL
                        && !allZero.isSilent(),
                "تشغيل قناة صفر يرفعها للافتراضي فتُسمع");

        // إطفاء قناة لا يمحو مستواها (جذر ملاحظة 0٪)
        SoundLogic.Mix mix = new SoundLogic.Mix();
        mix.setLevel(SoundLogic.SOUND_FIRE, 45);
        check(mix.isEnabled(SoundLogic.SOUND_FIRE), "رفع المستوى يشغّل القناة ضمناً");
        mix.setEnabled(SoundLogic.SOUND_FIRE, false);
        check(
                mix.levelOf(SoundLogic.SOUND_FIRE) == 45
                        && !mix.isEnabled(SoundLogic.SOUND_FIRE)
                        && mix.gainFor(SoundLogic.SOUND_FIRE) == 0,
                "الإطفاء يحفظ المستوى 45 ويصمت الكسب");
        mix.setEnabled(SoundLogic.SOUND_FIRE, true);
        check(
                mix.levelOf(SoundLogic.SOUND_FIRE) == 45 && mix.gainFor(SoundLogic.SOUND_FIRE) > 0,
                "إعادة التشغيل تعيد المستوى المحفوظ نفسه");

        // ---------- صيغة v2 مع قنوات محلية ----------
        SoundLogic.Mix v2 = new SoundLogic.Mix();
        v2.master = 81;
        v2.setLevel(SoundLogic.SOUND_RAIN, 60);
        v2.setEnabled(SoundLogic.SOUND_WIND, false);
        v2.levels[SoundLogic.SOUND_WIND] = 30;
        v2.ensureLocal("local_abc");
        v2.setLocalLevel("local_abc", 55);
        v2.ensureLocal("local_xyz");
        v2.setLocalEnabled("local_xyz", false);
        v2.localById("local_xyz").level = 40;
        String encoded = v2.encodeV2();
        check(encoded.startsWith("v2:81:"), "صيغة v2: " + encoded);
        SoundLogic.Mix decoded = SoundLogic.Mix.decode(encoded);
        check(!decoded.migratedFromV1, "v2 لا يُعلَّم مرحّلاً");
        check(
                decoded.master == 81
                        && decoded.levelOf(SoundLogic.SOUND_RAIN) == 60
                        && decoded.isEnabled(SoundLogic.SOUND_RAIN),
                "v2 يحفظ العام والمدمجة");
        check(
                decoded.levelOf(SoundLogic.SOUND_WIND) == 30
                        && !decoded.isEnabled(SoundLogic.SOUND_WIND),
                "v2 يحفظ مستوى قناة مطفأة وحالتها");
        check(
                decoded.locals.size() == 2
                        && decoded.localById("local_abc").level == 55
                        && decoded.localById("local_abc").enabled
                        && decoded.localById("local_xyz").level == 40
                        && !decoded.localById("local_xyz").enabled,
                "v2 يحفظ القنوات المحلية بمستوياتها وحالاتها");
        check(decoded.activeCount() == 2, "المسموع: مطر + محلي مشغّل فقط");
        check(
                decoded.localGainFor(0) > 0
                        && decoded.localGainFor(1) == 0
                        && decoded.localGainFor(9) == 0,
                "كسب محلي حسب التشغيل وخارج النطاق صفر");
        check(decoded.encodeV2().equals(encoded), "v2 ذهاب وعودة ثابت");
        // صيغة v1 القديمة من encode() تبقى قابلة للفكّ
        check(SoundLogic.Mix.decode(v2.encode()).master == 81, "encode القديم v1 ما زال يُفكّ");
        // فساد v2 لا ينهار
        check(SoundLogic.Mix.decode("v2:فساد").master == 70, "v2 فاسد يعيد الافتراضي");
        check(
                SoundLogic.Mix.decode("v2:50:10,20:101").activeCount() >= 0,
                "v2 ناقص يُفكّ متسامحاً");

        // تبديل قناة محلية يحفظ مستواها كالمدمجة
        decoded.toggleLocal("local_abc");
        check(
                !decoded.localById("local_abc").enabled
                        && decoded.localById("local_abc").level == 55,
                "إطفاء محلي يحفظ المستوى");
        decoded.toggleLocal("local_abc");
        check(
                decoded.localById("local_abc").enabled
                        && decoded.localById("local_abc").level == 55,
                "تشغيل محلي يعيد المستوى");

        // ---------- سقوف وبيانات الأصوات المحلية ----------
        check(
                SoundLogic.MAX_LOCAL_SOUNDS == 12
                        && SoundLogic.MAX_LOCAL_FILE_BYTES == 16L * 1024 * 1024
                        && SoundLogic.MAX_LOCAL_TOTAL_BYTES == 64L * 1024 * 1024
                        && SoundLogic.MAX_LOCAL_LOOP_SECONDS == 120
                        && SoundLogic.MAX_LOCAL_TONE_SECONDS == 6,
                "سقوف محلية موثقة: 12 / 16MB / 64MB / 120ث / 6ث");
        check(
                SoundLogic.isLocalFileSizeAllowed(1)
                        && SoundLogic.isLocalFileSizeAllowed(SoundLogic.MAX_LOCAL_FILE_BYTES)
                        && !SoundLogic.isLocalFileSizeAllowed(0)
                        && !SoundLogic.isLocalFileSizeAllowed(SoundLogic.MAX_LOCAL_FILE_BYTES + 1),
                "سقف حجم الملف الواحد صارم");
        check(
                SoundLogic.canAddLocalSound(0, 0, 1024)
                        && !SoundLogic.canAddLocalSound(12, 0, 1024)
                        && !SoundLogic.canAddLocalSound(
                                1, SoundLogic.MAX_LOCAL_TOTAL_BYTES - 10, 1024)
                        && SoundLogic.canAddLocalSound(
                                1, SoundLogic.MAX_LOCAL_TOTAL_BYTES - 2048, 1024),
                "سقفا العدد والمجموع معاً");
        check(
                "local_abc-1".equals(SoundLogic.sanitizeLocalId("local_abc-1!@#"))
                        && "".equals(SoundLogic.sanitizeLocalId(null))
                        && "".equals(SoundLogic.sanitizeLocalId("!!!")),
                "تنقية معرّف محلي");
        check(
                "مطر بيتي".equals(SoundLogic.sanitizeLocalName("  مطر|بيتي\n")),
                "تنقية اسم محلي من الفواصل");

        List<SoundLogic.LocalSoundMeta> metas = new ArrayList<>();
        metas.add(new SoundLogic.LocalSoundMeta("local_a", "مطر بيتي", 1024, 60000));
        metas.add(new SoundLogic.LocalSoundMeta("local_b", "Night", 2048, 0));
        String metasEncoded = SoundLogic.encodeLocalSounds(metas);
        List<SoundLogic.LocalSoundMeta> metasDecoded = SoundLogic.decodeLocalSounds(metasEncoded);
        check(
                metasDecoded.size() == 2
                        && "مطر بيتي".equals(metasDecoded.get(0).name)
                        && metasDecoded.get(0).bytes == 1024
                        && metasDecoded.get(0).durationMs == 60000
                        && SoundLogic.totalLocalBytes(metasDecoded) == 3072,
                "بيانات محلية ذهاب وعودة ومجموعها");
        check(
                SoundLogic.decodeLocalSounds("فساد\nlocal_a|أ|1|2\nlocal_a|مكرر|3|4").size() == 1,
                "بيانات محلية فاسدة/مكررة تُتخطى");
        check(SoundLogic.decodeLocalSounds(null).isEmpty(), "بيانات محلية فارغة قائمة فارغة");

        // ---------- وصفات المزج ----------
        List<SoundLogic.Recipe> presets = SoundLogic.builtInRecipes();
        check(presets.size() == 5, "خمس وصفات جاهزة");
        for (SoundLogic.Recipe preset : presets) {
            check(
                    preset.builtIn
                            && !preset.name.isEmpty()
                            && !preset.mix.isSilent()
                            && preset.mix.activeCount() >= 1,
                    "وصفة جاهزة مسموعة: " + preset.name);
        }
        check(
                presets.get(0).mix.isEnabled(SoundLogic.SOUND_RAIN)
                        && presets.get(0).mix.activeCount() == 1,
                "مطر هادئ قناة واحدة");

        // تطبيق وصفة يحفظ القنوات المحلية الموجودة مطفأة بمستواها
        SoundLogic.Mix current = new SoundLogic.Mix();
        current.ensureLocal("local_a");
        current.setLocalLevel("local_a", 70);
        SoundLogic.Mix applied =
                SoundLogic.applyRecipe(current, presets.get(2), new String[] {"local_a"});
        check(
                applied.isEnabled(SoundLogic.SOUND_WAVES)
                        && applied.isEnabled(SoundLogic.SOUND_WIND)
                        && !applied.isEnabled(SoundLogic.SOUND_RAIN),
                "تطبيق أمواج ورياح يبدّل المدمجة");
        check(
                applied.localById("local_a") != null
                        && !applied.localById("local_a").enabled
                        && applied.localById("local_a").level == 70,
                "قناة محلية تبقى مطفأة بمستواها بعد الوصفة");
        // وصفة تشير لمحلي محذوف تُنقّى
        SoundLogic.Mix withDead = new SoundLogic.Mix();
        withDead.ensureLocal("local_dead");
        withDead.setLocalLevel("local_dead", 50);
        SoundLogic.Mix cleaned =
                SoundLogic.applyRecipe(
                        current,
                        new SoundLogic.Recipe("x", withDead, false),
                        new String[] {"local_a"});
        check(
                cleaned.localById("local_dead") == null && cleaned.localById("local_a") != null,
                "محلي محذوف يُسقط والموجود يبقى");
        // إعادة ضبط = وصفة افتراضية بنفس الحفظ
        SoundLogic.Mix reset =
                SoundLogic.applyRecipe(
                        current,
                        new SoundLogic.Recipe("", SoundLogic.Mix.defaultMix(), true),
                        new String[] {"local_a"});
        check(
                reset.master == 70
                        && reset.levelOf(SoundLogic.SOUND_RAIN) == 0
                        && reset.activeCount() == 0
                        && reset.localById("local_a") != null,
                "إعادة ضبط نظيفة بلا قناة مع بقاء المحلي");

        // وصفات مستخدم: حفظ/استبدال/حذف/سقف
        List<SoundLogic.Recipe> user = SoundLogic.upsertUserRecipe(null, "وصفتي", current);
        check(
                user != null && user.size() == 1 && "وصفتي".equals(user.get(0).name),
                "حفظ وصفة مستخدم");
        user = SoundLogic.upsertUserRecipe(user, "وصفتي", SoundLogic.Mix.defaultMix());
        check(
                user != null && user.size() == 1 && user.get(0).mix.activeCount() == 0,
                "نفس الاسم يستبدل لا يكرر");
        String userEncoded = SoundLogic.encodeUserRecipes(user);
        List<SoundLogic.Recipe> userDecoded = SoundLogic.decodeUserRecipes(userEncoded);
        check(
                userDecoded.size() == 1
                        && "وصفتي".equals(userDecoded.get(0).name)
                        && SoundLogic.mixMatchesRecipe(userDecoded.get(0).mix, user.get(0)),
                "وصفات مستخدم ذهاب وعودة");
        check(SoundLogic.removeUserRecipe(user, "وصفتي").isEmpty(), "حذف وصفة مستخدم");
        check(SoundLogic.upsertUserRecipe(user, "  ", current) == null, "اسم وصفة فارغ مرفوض");
        List<SoundLogic.Recipe> full = new ArrayList<>();
        for (int i = 0; i < SoundLogic.MAX_USER_RECIPES; i++) {
            full = SoundLogic.upsertUserRecipe(full, "وصفة " + i, current);
        }
        check(
                full != null
                        && full.size() == SoundLogic.MAX_USER_RECIPES
                        && SoundLogic.upsertUserRecipe(full, "جديدة", current) == null
                        && SoundLogic.upsertUserRecipe(full, "وصفة 0", current) != null,
                "سقف وصفات 12 والاستبدال مسموح عند الامتلاء");

        // ---------- رموز نغمات المراحل ----------
        String[] migratedTokens = SoundLogic.decodeToneTokens("v1:6,4,2,0");
        check(
                "tone:6".equals(migratedTokens[0])
                        && "tone:4".equals(migratedTokens[1])
                        && "tone:2".equals(migratedTokens[2])
                        && SoundLogic.TOKEN_MUTE.equals(migratedTokens[3]),
                "ترحيل نغمات 6.7 لرموز مكافئة");
        String[] vibrateTokens = SoundLogic.decodeToneTokens("v1:1,1,1,1");
        check(SoundLogic.TOKEN_VIBRATE.equals(vibrateTokens[0]), "اهتزاز فقط يبقى اهتزازاً فقط");
        String[] tokens = SoundLogic.defaultToneTokens();
        tokens[SoundLogic.EVENT_COMPLETE] = SoundLogic.toneTokenForLocal("local_a");
        tokens[SoundLogic.EVENT_SHORT_BREAK] = SoundLogic.TOKEN_MUTE;
        String tokensEncoded = SoundLogic.encodeToneTokens(tokens);
        String[] tokensDecoded = SoundLogic.decodeToneTokens(tokensEncoded);
        check(
                SoundLogic.isLocalToneToken(tokensDecoded[SoundLogic.EVENT_COMPLETE])
                        && "local_a"
                                .equals(
                                        SoundLogic.localIdFromToneToken(
                                                tokensDecoded[SoundLogic.EVENT_COMPLETE])),
                "نغمة محلية ذهاب وعودة");
        check(
                SoundLogic.builtInChoiceFromToken(tokensDecoded[SoundLogic.EVENT_COMPLETE]) == -1
                        && SoundLogic.builtInChoiceFromToken(
                                        tokensDecoded[SoundLogic.EVENT_FOCUS_START])
                                == SoundLogic.TONE_RISE,
                "تمييز محلي عن مدمج في الرمز");
        check(
                SoundLogic.TOKEN_MUTE.equals(SoundLogic.sanitizeToneToken("فساد"))
                        && SoundLogic.TOKEN_MUTE.equals(SoundLogic.sanitizeToneToken("tone:99"))
                        && SoundLogic.TOKEN_MUTE.equals(SoundLogic.sanitizeToneToken("local:!!!")),
                "رمز فاسد كتم آمن");
        check(
                SoundLogic.alertActionForToken(SoundLogic.TOKEN_MUTE, true, true)
                                == SoundLogic.ALERT_NONE
                        && SoundLogic.alertActionForToken(SoundLogic.TOKEN_VIBRATE, true, false)
                                == SoundLogic.ALERT_VIBRATE
                        && SoundLogic.alertActionForToken("local:local_a", true, true)
                                == SoundLogic.ALERT_TONE_AND_VIBRATE
                        && SoundLogic.alertActionForToken("local:local_a", false, true)
                                == SoundLogic.ALERT_VIBRATE,
                "فعل تنبيه الرموز كقواعد 6.7");

        // ---------- خلاط بقناة محلية ----------
        SoundLogic.Mix localMix = new SoundLogic.Mix();
        for (int i = 0; i < SoundLogic.SOUND_COUNT; i++) {
            localMix.levels[i] = 0;
            localMix.enabled[i] = false;
        }
        localMix.master = 100;
        localMix.ensureLocal("local_a");
        localMix.setLocalLevel("local_a", 100);
        SoundLogic.Mixer mixer = new SoundLogic.Mixer(44100, 7L, localMix);
        mixer.setTargetOverall(1.0);
        double sumSq = 0;
        int total = 44100 * 3;
        for (int i = 0; i < total; i++) {
            double sample = mixer.nextSample(null, new double[] {0.5});
            if (i >= 44100) sumSq += sample * sample;
        }
        check(Math.sqrt(sumSq / (total - 44100)) > 0.05, "قناة محلية مشغّلة مسموعة في الخلاط");
        localMix.setLocalEnabled("local_a", false);
        SoundLogic.Mixer mutedMixer = new SoundLogic.Mixer(44100, 7L, localMix);
        mutedMixer.setTargetOverall(1.0);
        double mutedSum = 0;
        for (int i = 0; i < total; i++) {
            double sample = mutedMixer.nextSample(null, new double[] {0.5});
            if (i >= 44100) mutedSum += sample * sample;
        }
        check(Math.sqrt(mutedSum / (total - 44100)) < 0.001, "قناة محلية مطفأة صامتة رغم عيّناتها");
        // عيّنة NaN (فشل فكّ) لا تسمم المزيج
        SoundLogic.Mixer nanMixer = new SoundLogic.Mixer(44100, 7L, SoundLogic.Mix.defaultMix());
        nanMixer.setTargetOverall(1.0);
        boolean finite = true;
        for (int i = 0; i < 44100; i++) {
            double sample = nanMixer.nextSample(null, new double[] {Double.NaN});
            if (Double.isNaN(sample) || Double.isInfinite(sample)) {
                finite = false;
            }
        }
        check(finite, "عيّنة محلية NaN لا تفسد المخرجات");

        // ---------- تلاشٍ متقاطع لحلقة محلية ----------
        float[] loop = new float[1000];
        for (int i = 0; i < loop.length; i++) loop[i] = i / 1000f;
        float[] faded = SoundLogic.applyLoopCrossfade(loop, 100);
        check(faded.length == 900, "طول الحلقة بعد التلاشي");
        check(faded[0] > 0.85f && faded[0] < 0.95f, "بداية الحلقة مزج من ذيلها: " + faded[0]);
        checkNear(faded[500], 0.5, 0.001, "وسط الحلقة كما هو");
        check(
                SoundLogic.applyLoopCrossfade(new float[10], 100).length == 10,
                "حلقة قصيرة تبقى كما هي");
        check(SoundLogic.applyLoopCrossfade(null, 100) == null, "حلقة null آمنة");

        // ---------- تعتيم ناعم إضافي ----------
        check(
                BackgroundLogic.clampSoftDimPct(-5) == 0
                        && BackgroundLogic.clampSoftDimPct(30) == 30
                        && BackgroundLogic.clampSoftDimPct(500) == BackgroundLogic.SOFT_DIM_MAX_PCT,
                "تقييد تعتيم ناعم 0..60");
        check(
                BackgroundLogic.softDimAlpha(0) == 0
                        && BackgroundLogic.softDimAlpha(60) > 140
                        && BackgroundLogic.softDimAlpha(60) < 200,
                "شفافية ناعمة عند السقف بلا عتامة كاملة");
        check(
                BackgroundLogic.softBlurSampleFactor(0) == 1
                        && BackgroundLogic.softBlurSampleFactor(30) > 4
                        && BackgroundLogic.softBlurSampleFactor(60)
                                > BackgroundLogic.softBlurSampleFactor(30),
                "عامل ضبابية يكبر مع التعتيم الناعم");
        int baseOnly =
                BackgroundLogic.combinedScrimAlpha(
                        42, BackgroundLogic.STRENGTH_FULL, BackgroundLogic.BG_RAIN, true, 0);
        int withSoft =
                BackgroundLogic.combinedScrimAlpha(
                        42, BackgroundLogic.STRENGTH_FULL, BackgroundLogic.BG_RAIN, true, 40);
        check(
                baseOnly
                        == BackgroundLogic.scrimAlpha(
                                42, BackgroundLogic.STRENGTH_FULL, BackgroundLogic.BG_RAIN, true),
                "بلا ناعم المركّب هو الأساسي");
        check(withSoft > baseOnly && withSoft <= 255, "الناعم يزيد التعتيم المركّب بلا تجاوز");
        check(
                BackgroundLogic.combinedScrimAlpha(
                                0, BackgroundLogic.STRENGTH_NONE, BackgroundLogic.BG_NONE, true, 60)
                        == 255,
                "بلا خلفية معتم تماماً مهما كان الناعم");
        // حد أدنى تباين المشاهد المتعارضة لا ينكسر بالناعم
        check(
                BackgroundLogic.combinedScrimAlpha(
                                0,
                                BackgroundLogic.STRENGTH_FULL,
                                BackgroundLogic.BG_GEO_LIGHT,
                                true,
                                0)
                        >= BackgroundLogic.scrimAlpha(65, BackgroundLogic.STRENGTH_FULL),
                "حد أدنى تعتيم النمط الفاتح ليلياً محفوظ");

        System.out.println("V68FocusSoundTest: " + passed + " فحصاً ناجحاً");
    }
}
