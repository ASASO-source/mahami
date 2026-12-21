package io.github.asaso.mahami;

import android.Manifest;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * واجهة صوت التركيز (6.8-beta) قسمان مستقلان لشاشة التركيز القابلة للطي: خلاط (تشغيل/إيقاف وإزالة
 * سريعة لكل قناة مضافة فعلاً من منتقي الأصوات أو وصفة مزج — لا قنوات ثابتة افتراضية من 0.6.34 —
 * ووصفات مزج وحفظها وإعادة ضبط نظيفة، وأصوات محلية من الجهاز) ونغمات مراحل (صف متوازن لكل مرحلة مع
 * زر معاينة واضح). حالة صوت الخلفية تظهر مرة واحدة في ترويسة قسم «أصوات التركيز» لا مكررة هنا.
 *
 * <p>مصدر الحالة واحد: AmbientEngine.loadMix/saveMix الموحّد؛ كل منزلق ونسبة وزر قناة يُبنى من قيمه
 * الحالية ويكتب فيه فوراً، والخدمة تقرأه عند كل بدء/استئناف — فلا تعرض الواجهة 0٪ بينما يعمل صوت
 * بمزيج آخر (ملاحظة 6.7). إطفاء قناة لا يمحو مستواها؛ المنزلق يبقى على قيمته وزرها يبين أنها مطفأة.
 *
 * <p>النصوص العربية مفاتيح I18n؛ أسماء الأصوات المحلية والوصفات التي كتبها المستخدم بياناته ولا
 * تُترجم. التخطيط يتبع RTL/LTR والعناوين تلتف عند خط كبير والمنزلقات بعرض كامل 48dp.
 */
public final class SoundUi {

    private SoundUi() {}

    private static final int REQUEST_NOTIFICATIONS = 43;

    /** توافق قديم: القسمان مكدّسين في بطاقة واحدة. */
    public static View build(final FocusActivity a) {
        LinearLayout card = a.card();
        card.setLayoutDirection(a.layoutDir());
        card.addView(buildMixer(a), a.lpMatch());
        LinearLayout.LayoutParams dividerLp = a.lpMatch();
        dividerLp.topMargin = a.dp(14);
        card.addView(a.divider(), dividerLp);
        card.addView(buildTones(a), a.lpMatchTop(12));
        return card;
    }

    // ---------- قسم الخلاط ----------

    public static View buildMixer(final FocusActivity a) {
        AmbientEngine.ensureMigrated(a);
        final SoundLogic.Mix mix = AmbientEngine.loadMix(a);
        // قناة لكل صوت محلي محفوظ حتى لو أُزيلت من مزيج قديم
        boolean localsAdded = false;
        for (SoundLogic.LocalSoundMeta meta : AmbientEngine.localSounds(a)) {
            if (mix.localById(meta.id) == null) {
                mix.ensureLocal(meta.id);
                localsAdded = true;
            }
        }
        if (localsAdded) AmbientEngine.saveMix(a, mix);

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        final List<View> recipeChips = new ArrayList<>();
        final List<SoundLogic.Recipe> recipeList = new ArrayList<>();

        // لا سطر حالة هنا: «صوت الخلفية متوقف» وأخواته في
        // ترويسة القسم القابل للطي وحده، ويُحدَّث في موضعه
        // عند التبديل (FocusActivity.refreshSoundSummary)
        final Button toggle = a.secondaryButton(toggleLabelAr(), a.teal);
        toggle.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        boolean starting =
                                FocusSoundService.state() != FocusSoundService.STATE_PLAYING;
                        if (starting) {
                            requestNotificationPermissionIfNeeded(a);
                            // الحالة الفعلية المحفوظة الآن لا نسخة البناء
                            SoundLogic.Mix current = AmbientEngine.loadMix(a);
                            if (current.isSilent()) {
                                a.toast(
                                        current.addedCount() == 0 && current.locals.isEmpty()
                                                ? "أضف صوتاً من منتقي الأصوات أو اختر وصفة مزج"
                                                      + " أولاً"
                                                : "شغّل قناة واحدة على الأقل وارفع مستواها");
                                return;
                            }
                        }
                        FocusSoundService.toggleAmbient(a);
                        refreshToggle(a, toggle);
                        toggle.postDelayed(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshToggle(a, toggle);
                                    }
                                },
                                450);
                    }
                });
        wrap.addView(toggle, a.lpMatch());

        // منتقي الأصوات (0.6.33): اختيار بصري سريع يطبَّق على
        // الخلاط نفسه عند التأكيد؛ المنزلقات أسفل تبقى للمستويات.
        Button picker = a.secondaryButton("منتقي الأصوات", a.indigo);
        picker.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        showSoundPicker(a);
                    }
                });
        wrap.addView(picker, a.lpMatchTop(8));

        // المستوى العام (مستقل عن نغمة التنبيه)
        wrap.addView(
                sliderRow(
                        a,
                        "مستوى صوت الخلفية",
                        mix.master,
                        new LevelChange() {
                            @Override
                            public void onLevel(int level) {
                                SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                current.master = level;
                                saveAndApply(a, current);
                                refreshRecipeSelection(a, recipeChips, recipeList);
                            }
                        }),
                a.lpMatchTop(10));

        // وصفات المزج: جاهزة ومحفوظة، تبديل بضغطة. تمييز
        // الوصفة المفعّلة يُحدَّث فور أي تعديل يدوي للمزيج حتى
        // لا يبقى ✓ على وصفة لم تعد مطابقة.
        TextView recipesTitle = a.text(I18n.t(a, "وصفات المزج"), 14, a.ink, true);
        recipesTitle.setMaxLines(2);
        wrap.addView(recipesTitle, a.lpMatchTop(14));
        wrap.addView(recipesRow(a, mix, recipeChips, recipeList), a.lpMatchTop(6));
        LinearLayout recipeActions = new LinearLayout(a);
        recipeActions.setOrientation(LinearLayout.HORIZONTAL);
        recipeActions.setLayoutDirection(a.layoutDir());
        Button saveRecipe = a.smallButton("حفظ المزيج الحالي كوصفة", a.indigo);
        saveRecipe.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        showSaveRecipeDialog(a);
                    }
                });
        recipeActions.addView(saveRecipe, weightedLp());
        Button reset = a.smallButton("إعادة ضبط المزيج", a.amber);
        reset.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        SoundLogic.Mix fresh =
                                SoundLogic.applyRecipe(
                                        AmbientEngine.loadMix(a),
                                        new SoundLogic.Recipe(
                                                "", SoundLogic.Mix.defaultMix(), true),
                                        localIds(a));
                        saveAndApply(a, fresh);
                        a.toast("أُعيد ضبط المزيج");
                        a.rebuildFromSoundUi();
                    }
                });
        LinearLayout.LayoutParams resetLp = weightedLp();
        resetLp.setMarginStart(a.dp(8));
        recipeActions.addView(reset, resetLp);
        wrap.addView(recipeActions, a.lpMatchTop(4));
        if (!AmbientEngine.userRecipes(a).isEmpty()) {
            Button deleteRecipe = a.smallButton("حذف وصفة محفوظة", a.red);
            deleteRecipe.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            showDeleteRecipeDialog(a);
                        }
                    });
            wrap.addView(deleteRecipe, a.lpMatchTop(2));
        }

        // قنوات مدمجة مضافة فقط (0.6.34): لا صفوف ثابتة
        // افتراضية؛ القناة تظهر إن أُضيفت من منتقي الأصوات أو
        // وصفة مزج، ولكل قناة مضافة زر إزالة سريع بلا تأكيد
        TextView mixerTitle = a.text(I18n.t(a, "خلاط الأصوات"), 14, a.ink, true);
        mixerTitle.setMaxLines(2);
        wrap.addView(mixerTitle, a.lpMatchTop(14));
        // 0.6.36: لا يظهر في الخلاط إلا صوت مختار/مستخدم
        // فعلاً (مشغّل بمستوى فوق الصفر)؛ غير المستخدم يختفي
        // حتى يُختار من منتقي الأصوات، وضبطه محفوظ.
        wrap.addView(
                a.infoNote(
                        "خلاط الأصوات",
                        "تظهر الأصوات المختارة فقط.",
                        "شغّل أو أطفئ كل قناة وحدها وامزج ما تشاء؛ "
                                + "إطفاء قناة لا يمحو مستواها، لكنها تختفي "
                                + "من الخلاط حتى تختارها من منتقي الأصوات "
                                + "مجدداً. لا يظهر هنا أي صوت غير مستخدم."),
                a.lpMatchTop(2));

        if (mix.mixerVisibleCount() == 0) {
            wrap.addView(
                    a.infoNote(
                            "خلاط الأصوات",
                            "لا أصوات مختارة بعد.",
                            "لا قنوات في الخلاط بعد — أضف صوتاً من منتقي "
                                    + "الأصوات أو اختر وصفة مزج لتظهر "
                                    + "قنواتها هنا"),
                    a.lpMatchTop(8));
        }
        for (int id = 0; id < SoundLogic.SOUND_COUNT; id++) {
            if (!mix.mixerVisible(id)) continue;
            final int soundId = id;
            wrap.addView(
                    channelRow(
                            a,
                            I18n.t(a, SoundLogic.soundNameAr(id)),
                            mix.isAudible(id),
                            mix.levelOf(id),
                            new ChannelChange() {
                                @Override
                                public boolean onToggle(boolean on) {
                                    SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                    boolean now = current.setEnabled(soundId, on);
                                    saveAndApply(a, current);
                                    refreshRecipeSelection(a, recipeChips, recipeList);
                                    return now;
                                }

                                @Override
                                public int levelNow() {
                                    return AmbientEngine.loadMix(a).levelOf(soundId);
                                }

                                @Override
                                public void onLevel(int level) {
                                    SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                    current.setLevel(soundId, level);
                                    saveAndApply(a, current);
                                    refreshRecipeSelection(a, recipeChips, recipeList);
                                }
                            },
                            "إزالة",
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    a.haptic(v);
                                    SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                    if (current.removeChannel(soundId)) {
                                        saveAndApply(a, current);
                                        a.toast("أُزيلت القناة من الخلاط");
                                    }
                                    // إعادة بناء بثبات تمرير: الصف يختفي
                                    // وبقية الشاشة في موضعها
                                    a.rebuildFromSoundUi();
                                }
                            }),
                    a.lpMatchTop(8));
        }

        // قنوات محلية من الجهاز
        TextView localTitle = a.text(I18n.t(a, "أصوات محلية من جهازك"), 14, a.ink, true);
        localTitle.setMaxLines(2);
        wrap.addView(localTitle, a.lpMatchTop(16));
        wrap.addView(
                a.infoNote(
                        "أصوات محلية",
                        "تُنسخ لملفات التطبيق الخاصة فقط.",
                        I18n.t(
                                a,
                                "تُنسخ إلى ملفات التطبيق الخاصة فقط (حتى 12 صوتاً، "
                                        + "16MB للملف و64MB للمجموع) وتُشغّل أول "
                                        + "120 ثانية كحلقة. لا تُزامَن ولا تُنسخ "
                                        + "احتياطياً وبلا أي إذن تخزين.")),
                a.lpMatchTop(2));

        List<SoundLogic.LocalSoundMeta> metas = AmbientEngine.localSounds(a);
        boolean anyLocalVisible = false;
        for (SoundLogic.LocalSoundMeta meta : metas) {
            SoundLogic.LocalChannel ch = mix.localById(meta.id);
            if (ch != null && ch.enabled && ch.level > 0) {
                anyLocalVisible = true;
            }
        }
        if (!anyLocalVisible) {
            wrap.addView(
                    a.infoNote(
                            "أصوات محلية",
                            metas.isEmpty() ? "لا أصوات محلية بعد." : "لا صوت محلي مختار الآن.",
                            "لا أصوات محلية بعد — أضف صوتاً من جهازك "
                                    + "ليظهر هنا كقناة في الخلاط. الصوت "
                                    + "المحلي غير المستخدم لا يظهر حتى "
                                    + "تختاره وتشغّله."),
                    a.lpMatchTop(8));
        }
        for (final SoundLogic.LocalSoundMeta meta : metas) {
            SoundLogic.LocalChannel channel = mix.localById(meta.id);
            int level = channel == null ? SoundLogic.DEFAULT_CHANNEL_LEVEL : channel.level;
            boolean enabled = channel != null && channel.enabled && channel.level > 0;
            if (!enabled) continue;
            String subtitle = localSubtitle(a, meta);
            wrap.addView(
                    channelRow(
                            a,
                            meta.name,
                            enabled,
                            level,
                            new ChannelChange() {
                                @Override
                                public boolean onToggle(boolean on) {
                                    SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                    boolean now = current.setLocalEnabled(meta.id, on);
                                    saveAndApply(a, current);
                                    refreshRecipeSelection(a, recipeChips, recipeList);
                                    return now;
                                }

                                @Override
                                public int levelNow() {
                                    SoundLogic.LocalChannel current =
                                            AmbientEngine.loadMix(a).localById(meta.id);
                                    return current == null
                                            ? SoundLogic.DEFAULT_CHANNEL_LEVEL
                                            : current.level;
                                }

                                @Override
                                public void onLevel(int level) {
                                    SoundLogic.Mix current = AmbientEngine.loadMix(a);
                                    current.setLocalLevel(meta.id, level);
                                    saveAndApply(a, current);
                                    refreshRecipeSelection(a, recipeChips, recipeList);
                                }
                            },
                            "حذف",
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    a.haptic(v);
                                    confirmDeleteLocal(a, meta);
                                }
                            }),
                    a.lpMatchTop(8));
            if (!subtitle.isEmpty()) {
                TextView sub = a.text(subtitle, 11.5f, a.muted, false);
                sub.setMaxLines(2);
                wrap.addView(sub, a.lpMatchTop(1));
            }
        }

        Button addLocal = a.secondaryButton("إضافة صوت من الجهاز", a.teal);
        addLocal.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        a.pickLocalSound();
                    }
                });
        wrap.addView(addLocal, a.lpMatchTop(10));

        // الإيقاف التلقائي
        wrap.addView(
                choiceRow(
                        a,
                        "الإيقاف التلقائي لصوت الخلفية",
                        I18n.t(a, SoundLogic.autoStopNameAr(AmbientEngine.autoStopMode(a))),
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showAutoStopDialog(a);
                            }
                        }),
                a.lpMatchTop(12));

        wrap.addView(
                a.infoNote(
                        "أصوات التركيز",
                        "تسجيلات حقيقية بترخيص حر موثق.",
                        I18n.t(
                                a,
                                "كل الأصوات تسجيلات حقيقية بترخيص حر موثق (الضوضاء البنية مولّدة)."
                                    + " يستمر صوت الخلفية مع قفل الشاشة عبر إشعار تحكم، ويتوقف عند"
                                    + " إغلاق التطبيق. إعدادات الصوت محلية ولا تُزامَن.")),
                a.lpMatchTop(8));

        return wrap;
    }

    private static String[] localIds(FocusActivity a) {
        List<SoundLogic.LocalSoundMeta> metas = AmbientEngine.localSounds(a);
        String[] ids = new String[metas.size()];
        for (int i = 0; i < metas.size(); i++) ids[i] = metas.get(i).id;
        return ids;
    }

    private static String localSubtitle(FocusActivity a, SoundLogic.LocalSoundMeta meta) {
        StringBuilder sb = new StringBuilder();
        if (meta.durationMs > 0) {
            long seconds = meta.durationMs / 1000L;
            sb.append(String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60));
        }
        if (meta.bytes > 0) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append(String.format(Locale.US, "%.1f MB", meta.bytes / (1024.0 * 1024.0)));
        }
        if (meta.durationMs > SoundLogic.MAX_LOCAL_LOOP_SECONDS * 1000L) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append(I18n.t(a, "تُشغّل أول 120 ثانية كحلقة"));
        }
        return sb.toString();
    }

    private static View recipesRow(
            final FocusActivity a,
            SoundLogic.Mix current,
            List<View> chipsOut,
            List<SoundLogic.Recipe> recipesOut) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setPaddingRelative(a.dp(2), a.dp(2), a.dp(12), a.dp(2));
        List<SoundLogic.Recipe> all = SoundLogic.builtInRecipes();
        all.addAll(AmbientEngine.userRecipes(a));
        for (final SoundLogic.Recipe recipe : all) {
            boolean selected = SoundLogic.mixMatchesRecipe(current, recipe);
            String label = recipe.builtIn ? I18n.t(a, recipe.name) : recipe.name;
            TextView chip = a.text(label, 13.5f, a.ink, false);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(a.dp(48));
            chip.setMaxLines(2);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
            styleRecipeChip(a, chip, recipe, selected);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setContentDescription(label);
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            SoundLogic.Mix applied =
                                    SoundLogic.applyRecipe(
                                            AmbientEngine.loadMix(a), recipe, localIds(a));
                            saveAndApply(a, applied);
                            a.rebuildFromSoundUi();
                        }
                    });
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(a.dp(4));
            lp.setMarginEnd(a.dp(4));
            row.addView(chip, lp);
            chipsOut.add(chip);
            recipesOut.add(recipe);
        }
        return a.horizontalScrollRow(row, 0);
    }

    private static void styleRecipeChip(
            FocusActivity a, TextView chip, SoundLogic.Recipe recipe, boolean selected) {
        String label = recipe.builtIn ? I18n.t(a, recipe.name) : recipe.name;
        chip.setText(DisplayLogic.protectUnits((selected ? "✓ " : "") + label));
        chip.setTextColor(selected ? a.textOn(a.teal) : a.ink);
        chip.setTypeface(a.appFont(selected));
        chip.setBackground(
                selected
                        ? a.roundedBorder(
                                a.teal,
                                BackgroundLogic.mix(a.teal, a.border, 35),
                                DisplayLogic.RADIUS_PILL)
                        : a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_PILL));
    }

    /** إعادة تمييز الوصفة المطابقة للمزيج المحفوظ الحالي. */
    private static void refreshRecipeSelection(
            FocusActivity a, List<View> chips, List<SoundLogic.Recipe> recipes) {
        SoundLogic.Mix current = AmbientEngine.loadMix(a);
        for (int i = 0; i < chips.size() && i < recipes.size(); i++) {
            styleRecipeChip(
                    a,
                    (TextView) chips.get(i),
                    recipes.get(i),
                    SoundLogic.mixMatchesRecipe(current, recipes.get(i)));
        }
    }

    private static void showSaveRecipeDialog(final FocusActivity a) {
        final EditText field = a.inputField("اسم الوصفة", false, false);
        field.setSingleLine(true);
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(a.layoutDir());
        form.setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(8));
        form.addView(field, a.lpMatch());
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, "حفظ المزيج الحالي كوصفة"))
                        .setView(form)
                        .setPositiveButton(
                                I18n.t(a, "حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String name =
                                                SoundLogic.sanitizeRecipeName(
                                                        field.getText().toString());
                                        if (name.isEmpty()) {
                                            a.toast("اكتب اسماً للوصفة");
                                            return;
                                        }
                                        if (AmbientEngine.saveUserRecipe(a, name)) {
                                            a.toast("حُفظت الوصفة");
                                            a.rebuildFromSoundUi();
                                        } else {
                                            a.toast(
                                                    "بلغت سقف الوصفات المحفوظة (12) — احذف وصفة"
                                                        + " أولاً");
                                        }
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    private static void showDeleteRecipeDialog(final FocusActivity a) {
        final List<SoundLogic.Recipe> recipes = AmbientEngine.userRecipes(a);
        String[] labels = new String[recipes.size()];
        for (int i = 0; i < recipes.size(); i++) {
            labels[i] = recipes.get(i).name;
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, "حذف وصفة محفوظة"))
                        .setItems(
                                labels,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        AmbientEngine.deleteUserRecipe(a, recipes.get(which).name);
                                        a.toast("حُذفت الوصفة");
                                        a.rebuildFromSoundUi();
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    private static void confirmDeleteLocal(
            final FocusActivity a, final SoundLogic.LocalSoundMeta meta) {
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, "حذف الصوت المحلي؟"))
                        .setMessage(
                                meta.name
                                        + "\n"
                                        + I18n.t(
                                                a,
                                                "سيُحذف الملف من التطبيق وتُزال قناته من "
                                                        + "الخلاط والوصفات، وأي نغمة مرحلة "
                                                        + "تستخدمه تعود للكتم."))
                        .setPositiveButton(
                                I18n.t(a, "حذف"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        if (AmbientEngine.deleteLocalSound(a, meta.id)) {
                                            FocusSoundService.updateMix(
                                                    a, AmbientEngine.loadMix(a));
                                            a.toast("حُذف الصوت المحلي");
                                        }
                                        a.rebuildFromSoundUi();
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    // ---------- قسم نغمات المراحل ----------

    public static View buildTones(final FocusActivity a) {
        AmbientEngine.ensureMigrated(a);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        wrap.addView(
                a.infoNote(
                        "نغمات المراحل",
                        "نغمة لكل مرحلة، أو كتم أو اهتزاز فقط.",
                        I18n.t(
                                a,
                                "نغمة حقيقية لكل مرحلة، أو صوت محلي، أو كتم أو "
                                        + "اهتزاز فقط؛ زر المعاينة يُسمع اختيار "
                                        + "المرحلة الحالي")),
                a.lpMatch());

        for (int event = 0; event < SoundLogic.EVENT_COUNT; event++) {
            final int eventId = event;
            String token = AmbientEngine.toneToken(a, event);
            wrap.addView(
                    toneRow(
                            a,
                            I18n.t(a, SoundLogic.eventNameAr(event)),
                            toneTokenLabel(a, token),
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    a.haptic(v);
                                    AmbientEngine.previewToken(
                                            a, AmbientEngine.toneToken(a, eventId));
                                }
                            },
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    a.haptic(v);
                                    showToneDialog(a, eventId);
                                }
                            }),
                    a.lpMatchTop(10));
        }

        wrap.addView(
                sliderRow(
                        a,
                        "مستوى نغمة التنبيه",
                        AmbientEngine.toneVolume(a),
                        new LevelChange() {
                            @Override
                            public void onLevel(int level) {
                                AmbientEngine.setToneVolume(a, level);
                            }
                        }),
                a.lpMatchTop(12));

        CheckBox vibrate = a.checkRow("اهتزاز مع النغمة", AmbientEngine.vibrateWithTone(a));
        vibrate.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AmbientEngine.setVibrateWithTone(a, ((CheckBox) v).isChecked());
                    }
                });
        wrap.addView(vibrate, a.lpMatchTop(4));

        // صوت حركة الثواني (0.6.33): نفس بطاقة الإعدادات
        // بحفظها المحلي، داخل نغمات التركيز حيث يُستعمل
        TextView tickTitle = a.text(I18n.t(a, "صوت حركة الثواني"), 14, a.ink, true);
        wrap.addView(tickTitle, a.lpMatchTop(14));
        wrap.addView(
                CustomSoundUi.buildTickSection(
                        a,
                        new CustomSoundUi.Host() {
                            @Override
                            public void pickCustomSound(int slot) {
                                a.pickTickSound();
                            }

                            @Override
                            public void refreshCustomSoundUi() {
                                a.rebuildFromSoundUi();
                            }
                        }),
                a.lpMatchTop(4));

        // اعتمادية النغمات عند انطفاء الشاشة (0.6.33): شرح
        // وحالة فعلية وزرّا إعدادات نظام بفعل المستخدم فقط —
        // إذن المنبّه الدقيق واستثناء البطارية وحدود الأجهزة
        // بصدق، بدل وعد مطلق لا يملكه التطبيق.
        wrap.addView(a.divider(), a.lpMatchTop(14));
        TextView reliabilityTitle = a.text(FocusAlarmLogic.TITLE_AR, 14, a.ink, true);
        wrap.addView(reliabilityTitle, a.lpMatchTop(12));
        wrap.addView(
                a.infoNote(
                        "نغمات المراحل",
                        "لا تسقط عند انطفاء الشاشة.",
                        FocusAlarmLogic.EXPLANATION_AR),
                a.lpMatchTop(4));

        boolean exactGranted = FocusStore.exactAlarmGranted(a);
        wrap.addView(
                a.statusNote(
                        "المنبّه الدقيق",
                        "حالة إذن المنبّه الدقيق.",
                        FocusAlarmLogic.exactStatusArabic(Build.VERSION.SDK_INT, exactGranted),
                        exactGranted ? a.teal : a.amber),
                a.lpMatchTop(10));
        if (FocusAlarmLogic.needsExactPermission(Build.VERSION.SDK_INT, exactGranted)) {
            Button grantExact = a.secondaryButton("منح الإذن من إعدادات النظام", a.amber);
            grantExact.setContentDescription(I18n.t(a, "منح إذن المنبّه الدقيق من إعدادات النظام"));
            grantExact.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            try {
                                a.startActivity(ReminderScheduler.exactAlarmSettingsIntent(a));
                            } catch (Exception ignored) {
                                a.toast("تعذّر فتح إعدادات النظام الآن");
                            }
                        }
                    });
            wrap.addView(grantExact, a.lpMatchTop(8));
        }

        boolean batteryFree = FocusStore.ignoringBatteryOptimizations(a);
        wrap.addView(
                a.statusNote(
                        "بطارية مهامي",
                        "حالة تقييد البطارية.",
                        FocusAlarmLogic.batteryStatusArabic(batteryFree),
                        batteryFree ? a.teal : a.amber),
                a.lpMatchTop(10));
        if (!batteryFree) {
            Button batteryButton = a.secondaryButton("بطارية غير مقيدة من إعدادات النظام", a.amber);
            batteryButton.setContentDescription(
                    I18n.t(a, "جعل بطارية «مهامي» غير مقيدة من إعدادات النظام"));
            batteryButton.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            // قائمة استثناءات البطارية أولاً،
                            // وصفحة بيانات التطبيق احتياطاً إن
                            // غابت القائمة على هذا الجهاز
                            try {
                                a.startActivity(FocusStore.batterySettingsIntent());
                            } catch (Exception missing) {
                                try {
                                    a.startActivity(FocusStore.appDetailsSettingsIntent(a));
                                } catch (Exception ignored) {
                                    a.toast("تعذّر فتح إعدادات النظام الآن");
                                }
                            }
                        }
                    });
            wrap.addView(batteryButton, a.lpMatchTop(8));
        }
        return wrap;
    }

    /** اسم عرض رمز نغمة: مدمج مترجم، محلي باسم ملف المستخدم. */
    static String toneTokenLabel(FocusActivity a, String token) {
        String localId = SoundLogic.localIdFromToneToken(token);
        if (!localId.isEmpty()) {
            SoundLogic.LocalSoundMeta meta = AmbientEngine.localSound(a, localId);
            return meta == null ? I18n.t(a, "صوت محلي محذوف") : meta.name;
        }
        int choice = SoundLogic.builtInChoiceFromToken(token);
        return I18n.t(a, SoundLogic.choiceNameAr(choice < 0 ? SoundLogic.CHOICE_MUTE : choice));
    }

    /**
     * صف مرحلة متوازن: العنوان والاختيار الحالي في سطر يلتف، وزرا معاينة/تغيير متساويان تحته — لا
     * تكديس ولا قصّ عند خط كبير أو ترجمة طويلة.
     */
    private static View toneRow(
            FocusActivity a,
            String label,
            String value,
            View.OnClickListener onPreview,
            View.OnClickListener onChange) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());
        wrap.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
        wrap.setBackground(a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_CONTROL));

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.HORIZONTAL);
        texts.setLayoutDirection(a.layoutDir());
        texts.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = a.text(label, 14, a.ink, true);
        labelView.setMaxLines(2);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(
                labelView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView valueView = a.badge(value, a.teal);
        valueView.setMaxLines(2);
        LinearLayout.LayoutParams valueLp = a.lpWrap();
        valueLp.setMarginStart(a.dp(8));
        texts.addView(valueView, valueLp);
        wrap.addView(texts, a.lpMatch());

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(a.layoutDir());
        Button preview = a.smallButton("معاينة", a.teal);
        preview.setOnClickListener(onPreview);
        actions.addView(preview, weightedLp());
        Button change = a.smallButton("تغيير", a.indigo);
        change.setOnClickListener(onChange);
        LinearLayout.LayoutParams changeLp = weightedLp();
        changeLp.setMarginStart(a.dp(8));
        actions.addView(change, changeLp);
        wrap.addView(actions, a.lpMatchTop(4));
        return wrap;
    }

    private static void showToneDialog(final FocusActivity a, final int event) {
        final List<SoundLogic.LocalSoundMeta> metas = AmbientEngine.localSounds(a);
        final String[] tokens = new String[SoundLogic.CHOICE_COUNT + metas.size()];
        String[] labels = new String[tokens.length];
        for (int i = 0; i < SoundLogic.CHOICE_COUNT; i++) {
            tokens[i] = SoundLogic.toneTokenForChoice(i);
            labels[i] = I18n.t(a, SoundLogic.choiceNameAr(i));
        }
        for (int i = 0; i < metas.size(); i++) {
            tokens[SoundLogic.CHOICE_COUNT + i] = SoundLogic.toneTokenForLocal(metas.get(i).id);
            labels[SoundLogic.CHOICE_COUNT + i] =
                    metas.get(i).name + " (" + I18n.t(a, "محلي") + ")";
        }
        String current = AmbientEngine.toneToken(a, event);
        int checked = 0;
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].equals(current)) checked = i;
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, SoundLogic.eventNameAr(event)))
                        .setSingleChoiceItems(
                                labels,
                                checked,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        AmbientEngine.setToneToken(a, event, tokens[which]);
                                        AmbientEngine.previewToken(a, tokens[which]);
                                        dialog.dismiss();
                                        a.rebuildFromSoundUi();
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    private static void showAutoStopDialog(final FocusActivity a) {
        String[] labels = new String[SoundLogic.AUTO_STOP_NAMES_AR.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = I18n.t(a, SoundLogic.autoStopNameAr(i));
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, "الإيقاف التلقائي لصوت الخلفية"))
                        .setSingleChoiceItems(
                                labels,
                                AmbientEngine.autoStopMode(a),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        AmbientEngine.setAutoStopMode(a, which);
                                        dialog.dismiss();
                                        a.rebuildFromSoundUi();
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    // ---------- منتقي أصوات التركيز (0.6.33) ----------
    // حوار داكن دائماً (بطلب التصميم) بصور دائرية مصغرة من
    // الخلفيات الحرة الموجودة أصلاً في assets/backgrounds مع
    // تدرّج لوني مرسوم يميّز كل صوت — لا صور خارجية جديدة.
    // النقر يحرّر مسودة فقط؛ زر التأكيد الثابت أسفل الحوار
    // يطبّقها على مزيج الخلاط المحفوظ ويحدّث البث الجاري،
    // والإلغاء/الإغلاق لا يغيّر شيئاً.

    private static final int PICKER_BG = 0xFF141A22;
    private static final int PICKER_SURFACE = 0xFF1E2733;
    private static final int PICKER_BORDER = 0xFF334155;
    private static final int PICKER_TEXT = 0xFFF1F5F9;
    private static final int PICKER_MUTED = 0xFF94A3B8;

    /** خلفية مصغرة لكل صوت من الأصول الموجودة، بترتيب المعرّفات. */
    private static final String[] PICKER_THUMB_ASSETS = {
        "backgrounds/bg_rain.webp",
        "backgrounds/bg_desert.webp",
        "backgrounds/bg_waves.webp",
        "backgrounds/bg_desert.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_aurora.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_forest.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_aurora.webp",
        "backgrounds/bg_aurora.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_forest.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_geometric.webp",
        "backgrounds/bg_aurora.webp"
    };

    /** لون تمييز مرسوم فوق المصغرة لكل صوت، بترتيب المعرّفات. */
    private static final int[] PICKER_THUMB_TINTS = {
        0xFF2563EB, 0xFF0EA5E9, 0xFF0284C7, 0xFFEA580C,
        0xFF92400E, 0xFF64748B, 0xFFDB2777, 0xFF78350F,
        0xFF059669, 0xFFB45309, 0xFF16A34A, 0xFF1D4ED8,
        0xFF4F46E5, 0xFF15803D, 0xFF7C3AED, 0xFF475569,
        0xFFF59E0B
    };

    private static final Map<String, Bitmap> THUMB_CACHE = new HashMap<>();

    private static Bitmap pickerThumb(FocusActivity a, String path) {
        synchronized (THUMB_CACHE) {
            Bitmap cached = THUMB_CACHE.get(path);
            if (cached != null) return cached;
        }
        Bitmap decoded = null;
        InputStream in = null;
        try {
            in = a.getAssets().open(path);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 4;
            decoded = BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception ignored) {
            decoded = null; // المصغرة ترسم لونها فقط عند أي فشل
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
        if (decoded != null) {
            synchronized (THUMB_CACHE) {
                THUMB_CACHE.put(path, decoded);
            }
        }
        return decoded;
    }

    /** صورة دائرية مصغرة بحلقة اختيار وشارة ✓ عند الاختيار. */
    private static final class CircleThumbView extends View {
        private final Bitmap bitmap;
        private final int tint;
        private final int accent;
        private final boolean rtl;
        private final int soundId;
        private boolean selected;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();

        CircleThumbView(
                FocusActivity a,
                Bitmap bitmap,
                int tint,
                int accent,
                boolean selected,
                int soundId) {
            super(a);
            this.soundId = soundId;
            this.bitmap = bitmap;
            this.tint = tint;
            this.accent = accent;
            this.selected = selected;
            this.rtl = a.layoutDir() == View.LAYOUT_DIRECTION_RTL;
        }

        void setSelectedState(boolean on) {
            selected = on;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float size = Math.min(getWidth(), getHeight());
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            // 0.6.35: دائرة منكمشة بهامش آمن حتى تبقى شارة
            // الصح كاملة داخل الإطار بلا قصّ (SoundLogic).
            float radius = SoundLogic.pickerCircleRadius(size);
            clip.reset();
            clip.addCircle(cx, cy, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            if (bitmap != null && !bitmap.isRecycled()) {
                int bw = bitmap.getWidth();
                int bh = bitmap.getHeight();
                int side = Math.min(bw, bh);
                // قصّ بموضع مختلف لكل صوت حتى لا تتكرر الصورة
                // نفسها على أصوات تشارك الخلفية نفسها (0.6.35)
                int left = Math.round((bw - side) * SoundLogic.pickerCropFocusX(soundId));
                int top = Math.round((bh - side) * SoundLogic.pickerCropFocusY(soundId));
                Rect src = new Rect(left, top, left + side, top + side);
                RectF dst = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawBitmap(bitmap, src, dst, paint);
                paint.setColor(tint);
                paint.setAlpha(88);
                canvas.drawCircle(cx, cy, radius, paint);
                paint.setAlpha(255);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(tint);
                canvas.drawCircle(cx, cy, radius, paint);
            }
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(selected ? 3.5f : 1.5f);
            paint.setColor(selected ? accent : 0x66FFFFFF);
            canvas.drawCircle(cx, cy, radius, paint);
            // رمز مميز لكل صوت أسفل المصغرة داخل إطارها،
            // فيُعرف الصوت بصرياً ولو تشابهت الخلفيات
            float glyphR = size * 0.17f;
            float gx = cx;
            float gy = cy + radius - glyphR - 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC141A22);
            canvas.drawCircle(gx, gy, glyphR, paint);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(glyphR * 1.15f);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(
                    SoundLogic.pickerGlyph(soundId), gx, gy - (fm.ascent + fm.descent) / 2f, paint);
            if (selected) {
                float badgeR = SoundLogic.pickerBadgeRadius(size);
                float bx = SoundLogic.pickerBadgeCenterX(size, rtl) + (getWidth() - size) / 2f;
                float by = SoundLogic.pickerBadgeCenterY(size) + (getHeight() - size) / 2f;
                // حلقة بيضاء حول الشارة تفصلها عن الصورة
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(bx, by, badgeR + 2f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent);
                canvas.drawCircle(bx, by, badgeR, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.WHITE);
                Path check = new Path();
                check.moveTo(bx - badgeR * 0.45f, by);
                check.lineTo(bx - badgeR * 0.12f, by + badgeR * 0.38f);
                check.lineTo(bx + badgeR * 0.5f, by - badgeR * 0.4f);
                canvas.drawPath(check, paint);
            }
        }
    }

    private static void stylePickerCell(
            FocusActivity a,
            LinearLayout cell,
            CircleThumbView thumb,
            TextView pill,
            boolean selected) {
        cell.setBackground(
                a.roundedBorder(
                        selected ? BackgroundLogic.mix(a.teal, PICKER_BG, 22) : PICKER_SURFACE,
                        selected ? a.teal : PICKER_BORDER,
                        DisplayLogic.RADIUS_CONTROL));
        thumb.setSelectedState(selected);
        pill.setText(I18n.t(a, selected ? "مختار" : "اختيار") + (selected ? " ✓" : ""));
        pill.setTextColor(selected ? a.textOn(a.teal) : PICKER_TEXT);
        pill.setBackground(
                a.roundedBorder(
                        selected ? a.teal : PICKER_BG,
                        selected ? a.teal : PICKER_BORDER,
                        DisplayLogic.RADIUS_PILL));
    }

    private static void showSoundPicker(final FocusActivity a) {
        final boolean[] draft = SoundLogic.pickerSelection(AmbientEngine.loadMix(a));

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(a.layoutDir());
        root.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(16));
        root.setBackground(a.roundedBorder(PICKER_BG, PICKER_BORDER, DisplayLogic.RADIUS_CARD));

        // 0.6.35: عنوان + ⓘ بدل سطر شرح ممتد
        root.addView(
                a.titleWithInfo(
                        "منتقي أصوات التركيز",
                        "اختر الأصوات التي تريد مزجها ثم أكّد؛ مستوى كل قناة يبقى مضبوطاً من"
                            + " الخلاط.",
                        18,
                        PICKER_TEXT,
                        true),
                a.lpMatch());

        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(a.layoutDir());
        // حشوة سفلية آمنة حتى لا يُقصّ الصف الأخير عند نهاية
        // التمرير ولا يلتصق بشريط التأكيد (0.6.35)
        grid.setPadding(0, a.dp(2), 0, a.dp(14));
        grid.setClipToPadding(false);
        int columns = 3;
        for (int rowStart = 0; rowStart < SoundLogic.SOUND_COUNT; rowStart += columns) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(a.layoutDir());
            for (int col = 0; col < columns; col++) {
                int id = rowStart + col;
                LinearLayout.LayoutParams cellLp =
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) cellLp.setMarginStart(a.dp(8));
                if (id >= SoundLogic.SOUND_COUNT) {
                    row.addView(new View(a), cellLp);
                    continue;
                }
                final int soundId = id;
                String label = I18n.t(a, SoundLogic.soundNameAr(soundId));
                final LinearLayout cell = new LinearLayout(a);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setLayoutDirection(a.layoutDir());
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(a.dp(6), a.dp(12), a.dp(6), a.dp(10));
                cell.setClickable(true);
                cell.setFocusable(true);
                cell.setContentDescription(label);

                String thumbPath =
                        soundId < PICKER_THUMB_ASSETS.length ? PICKER_THUMB_ASSETS[soundId] : null;
                int tint =
                        soundId < PICKER_THUMB_TINTS.length ? PICKER_THUMB_TINTS[soundId] : a.teal;
                final CircleThumbView thumb =
                        new CircleThumbView(
                                a,
                                thumbPath == null ? null : pickerThumb(a, thumbPath),
                                tint,
                                a.teal,
                                draft[soundId],
                                soundId);
                LinearLayout.LayoutParams thumbLp =
                        new LinearLayout.LayoutParams(a.dp(68), a.dp(68));
                thumbLp.gravity = Gravity.CENTER_HORIZONTAL;
                cell.addView(thumb, thumbLp);

                TextView name = a.text(label, 13.5f, PICKER_TEXT, draft[soundId]);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(name, a.lpMatchTop(6));

                final TextView pill = a.text("", 13, PICKER_TEXT, true);
                pill.setGravity(Gravity.CENTER);
                pill.setMinHeight(a.dp(40));
                pill.setMaxLines(1);
                pill.setPadding(a.dp(10), a.dp(6), a.dp(10), a.dp(6));
                cell.addView(pill, a.lpMatchTop(6));

                stylePickerCell(a, cell, thumb, pill, draft[soundId]);
                cell.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                a.haptic(v);
                                draft[soundId] = !draft[soundId];
                                stylePickerCell(a, cell, thumb, pill, draft[soundId]);
                            }
                        });
                row.addView(cell, cellLp);
            }
            LinearLayout.LayoutParams rowLp = a.lpMatch();
            if (rowStart > 0) rowLp.topMargin = a.dp(8);
            grid.addView(row, rowLp);
        }
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(a.layoutDir());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, a.dp(6));
        scroll.addView(
                grid,
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        int scrollH = Math.min(a.dp(430), (int) (screenH * 0.55f));
        LinearLayout.LayoutParams scrollLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, scrollH);
        scrollLp.topMargin = a.dp(12);
        root.addView(scroll, scrollLp);

        // شريط تأكيد ثابت أسفل الحوار لا يتمرّر مع الشبكة
        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(a.layoutDir());
        final Button cancel = a.smallButton("إلغاء", PICKER_MUTED);
        cancel.setTextColor(PICKER_TEXT);
        cancel.setBackground(
                a.roundedBorder(PICKER_SURFACE, PICKER_BORDER, DisplayLogic.RADIUS_PILL));
        actions.addView(cancel, weightedLp());
        final Button confirm = a.smallButton("تأكيد الاختيار", a.teal);
        confirm.setTextColor(a.textOn(a.teal));
        confirm.setBackground(a.roundedBorder(a.teal, a.teal, DisplayLogic.RADIUS_PILL));
        LinearLayout.LayoutParams confirmLp = weightedLp();
        confirmLp.setMarginStart(a.dp(8));
        actions.addView(confirm, confirmLp);
        root.addView(actions, a.lpMatchTop(12));

        final AlertDialog dialog =
                new AlertDialog.Builder(a, a.dialogTheme()).setView(root).create();
        cancel.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                    }
                });
        confirm.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        SoundLogic.Mix applied =
                                SoundLogic.applyPickerSelection(AmbientEngine.loadMix(a), draft);
                        saveAndApply(a, applied);
                        dialog.dismiss();
                        a.toast("طُبّق اختيار الأصوات على الخلاط");
                        a.rebuildFromSoundUi();
                    }
                });
        a.showPreparedDialog(dialog);
        // سطح داكن ثابت للمنتقي مهما كان ثيم التطبيق
        if (dialog.getWindow() != null) {
            dialog.getWindow()
                    .setBackgroundDrawable(
                            a.roundedBorder(PICKER_BG, PICKER_BORDER, DisplayLogic.RADIUS_CARD));
        }
    }

    // ---------- صفوف مشتركة ----------

    private interface LevelChange {
        void onLevel(int level);
    }

    private interface ChannelChange {
        /** يعيد حالة التشغيل الفعلية بعد الحفظ. */
        boolean onToggle(boolean on);

        int levelNow();

        void onLevel(int level);
    }

    private static void saveAndApply(FocusActivity a, SoundLogic.Mix mix) {
        AmbientEngine.saveMix(a, mix);
        FocusSoundService.updateMix(a, AmbientEngine.loadMix(a));
    }

    private static LinearLayout.LayoutParams weightedLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static String toggleLabelAr() {
        return FocusSoundService.state() == FocusSoundService.STATE_PLAYING
                ? "إيقاف صوت الخلفية"
                : "تشغيل صوت الخلفية";
    }

    private static void refreshToggle(FocusActivity a, Button toggle) {
        toggle.setText(I18n.t(a, toggleLabelAr()));
        // سطر الحالة الوحيد في ترويسة القسم يُحدَّث في موضعه
        // بلا إعادة بناء ولا قفز تمرير
        a.refreshSoundSummary();
    }

    private static void requestNotificationPermissionIfNeeded(FocusActivity a) {
        if (Build.VERSION.SDK_INT >= 33
                && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(
                    new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    /**
     * صف قناة مضافة: زر تشغيل/إطفاء واسم ونسبة وزر إزالة/حذف سريع في سطر، ومنزلق مستوى بعرض كامل
     * تحته. المنزلق والنسبة يعرضان المستوى المحفوظ دائماً (حتى والقناة مطفأة)، والزر يعرض حالة
     * تشغيلها — الحالتان من المصدر الموحّد نفسه فلا تتناقضان. ترتيب العناصر يتبع RTL/LTR بفواصل
     * بداية منطقية، والاسم يلتف/يُقصّ عند خط كبير.
     */
    private static View channelRow(
            final FocusActivity a,
            String label,
            final boolean enabled,
            int level,
            final ChannelChange change,
            String removeLabelAr,
            View.OnClickListener onRemove) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        LinearLayout captionRow = new LinearLayout(a);
        captionRow.setOrientation(LinearLayout.HORIZONTAL);
        captionRow.setLayoutDirection(a.layoutDir());
        captionRow.setGravity(Gravity.CENTER_VERTICAL);

        final Button toggle =
                a.smallButton(enabled ? "مشغّلة" : "مطفأة", enabled ? a.teal : a.muted);
        styleChannelToggle(a, toggle, enabled);
        captionRow.addView(toggle, a.lpWrap());

        TextView caption = a.text(label, 14, a.ink, false);
        caption.setMaxLines(2);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams captionLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        captionLp.setMarginStart(a.dp(6));
        captionRow.addView(caption, captionLp);

        final TextView percent =
                a.badge(I18n.unitValue(a, SoundLogic.clampLevel(level), "%"), a.teal);
        LinearLayout.LayoutParams percentLp = a.lpWrap();
        percentLp.setMarginStart(a.dp(8));
        captionRow.addView(percent, percentLp);

        if (onRemove != null) {
            Button remove = a.smallButton(removeLabelAr, a.red);
            remove.setContentDescription(I18n.t(a, removeLabelAr) + " " + label);
            remove.setOnClickListener(onRemove);
            LinearLayout.LayoutParams removeLp = a.lpWrap();
            removeLp.setMarginStart(a.dp(4));
            captionRow.addView(remove, removeLp);
        }
        wrap.addView(captionRow, a.lpMatch());

        final boolean[] state = {enabled};
        final SeekBar bar = new SeekBar(a);
        bar.setLayoutDirection(a.layoutDir());
        a.styleSeekBar(bar);
        bar.setMax(100);
        bar.setProgress(SoundLogic.clampLevel(level));
        bar.setMinHeight(a.dp(48));
        bar.setContentDescription(I18n.t(a, label));
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        percent.setText(
                                DisplayLogic.protectUnits(I18n.unitValue(a, progress, "%")));
                        if (fromUser) change.onLevel(progress);
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {
                        change.onLevel(seekBar.getProgress());
                        // رفع المستوى يشغّل القناة ضمناً: حدّث
                        // الزر والنسبة من الحالة المحفوظة الفعلية
                        int now = change.levelNow();
                        state[0] = now > 0;
                        percent.setText(DisplayLogic.protectUnits(I18n.unitValue(a, now, "%")));
                        styleChannelToggle(a, toggle, now > 0);
                        toggle.setText(I18n.t(a, now > 0 ? "مشغّلة" : "مطفأة"));
                        // مستوى صفر = غير مستخدم: يختفي الصف
                        if (now == 0) a.rebuildFromSoundUi();
                    }
                });
        wrap.addView(bar, a.lpMatch());

        toggle.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        boolean now = change.onToggle(!state[0]);
                        state[0] = now;
                        styleChannelToggle(a, toggle, now);
                        toggle.setText(I18n.t(a, now ? "مشغّلة" : "مطفأة"));
                        // تشغيل قناة صفر يرفع مستواها: المنزلق يلحق فوراً
                        int levelNow = change.levelNow();
                        bar.setProgress(levelNow);
                        percent.setText(
                                DisplayLogic.protectUnits(I18n.unitValue(a, levelNow, "%")));
                        // إطفاء القناة يخفيها من الخلاط فوراً (0.6.36)
                        if (!now) a.rebuildFromSoundUi();
                    }
                });
        return wrap;
    }

    private static void styleChannelToggle(FocusActivity a, Button toggle, boolean enabled) {
        toggle.setTextColor(enabled ? a.textOn(a.teal) : a.muted);
        toggle.setBackground(
                enabled
                        ? a.roundedBorder(
                                a.teal,
                                BackgroundLogic.mix(a.teal, a.border, 35),
                                DisplayLogic.RADIUS_PILL)
                        : a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_PILL));
        toggle.setMinWidth(a.dp(76));
        toggle.setPadding(a.dp(12), a.dp(6), a.dp(12), a.dp(6));
    }

    /** صف منزلق بسيط: عنوان ونسبة ومنزلق بعرض كامل. */
    private static View sliderRow(
            final FocusActivity a, final String labelAr, int value, final LevelChange change) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        LinearLayout captionRow = new LinearLayout(a);
        captionRow.setOrientation(LinearLayout.HORIZONTAL);
        captionRow.setLayoutDirection(a.layoutDir());
        captionRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = a.text(I18n.t(a, labelAr), 14, a.ink, false);
        caption.setMaxLines(2);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        captionRow.addView(
                caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView percent =
                a.badge(I18n.unitValue(a, SoundLogic.clampLevel(value), "%"), a.teal);
        LinearLayout.LayoutParams percentLp = a.lpWrap();
        percentLp.setMarginStart(a.dp(8));
        captionRow.addView(percent, percentLp);
        wrap.addView(captionRow, a.lpMatch());

        SeekBar bar = new SeekBar(a);
        bar.setLayoutDirection(a.layoutDir());
        a.styleSeekBar(bar);
        bar.setMax(100);
        bar.setProgress(SoundLogic.clampLevel(value));
        bar.setMinHeight(a.dp(48));
        bar.setContentDescription(I18n.t(a, labelAr));
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        percent.setText(
                                DisplayLogic.protectUnits(I18n.unitValue(a, progress, "%")));
                        if (fromUser) change.onLevel(progress);
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {
                        change.onLevel(seekBar.getProgress());
                    }
                });
        wrap.addView(bar, a.lpMatch());
        return wrap;
    }

    /** صف اختيار: عنوان وقيمة حالية وزر تغيير، يلتف عند خط كبير. */
    private static View choiceRow(
            FocusActivity a, String labelAr, String value, View.OnClickListener onChange) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(a.layoutDir());
        TextView label = a.text(I18n.t(a, labelAr), 14, a.ink, false);
        label.setMaxLines(2);
        texts.addView(label, a.lpMatch());
        TextView valueView = a.text(value, 13, a.teal, true);
        valueView.setMaxLines(2);
        texts.addView(valueView, a.lpMatch());
        row.addView(
                texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button change = a.smallButton("تغيير", a.indigo);
        change.setOnClickListener(onChange);
        LinearLayout.LayoutParams changeLp = a.lpWrap();
        changeLp.setMarginStart(a.dp(8));
        row.addView(change, changeLp);
        return row;
    }
}
