package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/**
 * واجهة صوت حركة الثواني وصوت الإشعار المخصصين (0.6.33) مشتركة بين قسم «الأصوات والتنبيهات» وشاشة
 * التركيز (الثواني فقط هناك): تشغيل/إيقاف ومستوى مستقل ومعاينة وإضافة من الجهاز عبر SAF وحذف ورجوع
 * للافتراضي، بنفس الحفظ المحلي في CustomSoundStore. اختيار الملف وإعادة بناء الشاشة المضيفة عبر
 * Host لأن رمز الطلب وموضع التمرير يخصان كل شاشة.
 *
 * <p>النصوص العربية مفاتيح I18n بست لغات؛ اسم ملف المستخدم بياناته لا يُترجم. كل الأزرار تلتف
 * لسطرين عند ترجمة طويلة/خط كبير، والاتجاه RTL/LTR من BaseActivity.
 */
public final class CustomSoundUi {
    private CustomSoundUi() {}

    /** مضيف الشاشة: منتقي SAF وإعادة بناء في المكان. */
    public interface Host {
        void pickCustomSound(int slot);

        void refreshCustomSoundUi();
    }

    // ---------- صوت حركة الثواني ----------

    public static View buildTickSection(final BaseActivity a, final Host host) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        CheckBox enabled = a.checkRow("صوت حركة الثواني", CustomSoundStore.tickEnabled(a));
        enabled.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        a.haptic(b);
                        CustomSoundStore.setTickEnabled(a, checked);
                    }
                });
        wrap.addView(enabled, a.lpMatch());

        wrap.addView(
                a.infoNote(
                        "صوت حركة الثواني",
                        "نبضة قصيرة كل ثانية أثناء العدّ فقط.",
                        "نبضة قصيرة كل ثانية أثناء العدّ التنازلي فقط، "
                                + "بمستوى صوت مستقل. لا تعمل خارج جلسة "
                                + "جارية، وتحترم الوضع الصامت و«عدم "
                                + "الإزعاج» ما لم تسمح بالتجاوز أدناه. "
                                + "الافتراضي «تنبيه قصير» الحقيقي، ويمكنك "
                                + "اختيار صوت قصير من جهازك (حتى ثانيتين "
                                + "و2MB) يُحفظ على هذا الجهاز فقط ولا "
                                + "يُزامَن. المعاينة تُسمع حتى في الصامت."),
                a.lpMatchTop(4));

        final TextView volumeCaption =
                oneLine(
                        a.text(
                                I18n.labelledUnitValue(
                                        a,
                                        "مستوى صوت الثواني",
                                        CustomSoundStore.tickVolume(a),
                                        "%"),
                                14,
                                a.ink,
                                false));
        wrap.addView(volumeCaption, a.lpMatchTop(10));
        SeekBar volumeBar = new SeekBar(a);
        volumeBar.setLayoutDirection(a.layoutDir());
        a.styleSeekBar(volumeBar);
        volumeBar.setMax(100);
        volumeBar.setMinHeight(a.dp(48));
        volumeBar.setProgress(CustomSoundStore.tickVolume(a));
        volumeBar.setContentDescription(I18n.t(a, "مستوى صوت الثواني"));
        volumeBar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        if (!fromUser) return;
                        CustomSoundStore.setTickVolume(a, progress);
                        volumeCaption.setText(
                                I18n.labelledUnitValue(a, "مستوى صوت الثواني", progress, "%"));
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        TickSoundService.previewTick(a);
                    }
                });
        wrap.addView(volumeBar, a.lpMatch());

        wrap.addView(statusText(a, CustomSoundLogic.SLOT_TICK), a.lpMatchTop(6));
        wrap.addView(actionRow(a, host, CustomSoundLogic.SLOT_TICK), a.lpMatchTop(6));

        LinearLayout overrideRow =
                a.checkRowWithInfo(
                        "تجاوز الصامت وعدم الإزعاج",
                        "السماح بصوت الثواني رغم الصامت و«عدم الإزعاج»",
                        CustomSoundStore.tickOverrideSilent(a));
        CheckBox override = (CheckBox) overrideRow.getTag();
        override.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        a.haptic(b);
                        CustomSoundStore.setTickOverrideSilent(a, checked);
                    }
                });
        wrap.addView(overrideRow, a.lpMatchTop(6));
        return wrap;
    }

    // ---------- صوت الإشعار المخصص ----------

    /**
     * صف الصوت المخصص تحت اختيار نغمة التذكير: حالته وأزرار الاختيار/المعاينة/الحذف/الرجوع لصوت
     * النظام. المستوى والاهتزاز هما القائمان لنغمة التذكير.
     */
    public static View buildNotificationSection(final BaseActivity a, final Host host) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());

        wrap.addView(
                a.infoNote(
                        "صوت إشعار مخصص",
                        "صوت قصير من جهازك لكل التذكيرات.",
                        "أو اختر صوت إشعار قصيراً من جهازك (حتى 5 "
                                + "ثوانٍ و2MB) لكل تذكيرات المهام، بنفس "
                                + "مستوى صوت النغمة واهتزازها أعلاه. "
                                + "يُحفظ على هذا الجهاز فقط ولا يُزامَن، "
                                + "ويحترم الوضع الصامت و«عدم الإزعاج» "
                                + "كبقية النغمات."),
                a.lpMatchTop(10));
        wrap.addView(statusText(a, CustomSoundLogic.SLOT_NOTIFICATION), a.lpMatchTop(6));
        wrap.addView(actionRow(a, host, CustomSoundLogic.SLOT_NOTIFICATION), a.lpMatchTop(6));
        return wrap;
    }

    // ---------- عناصر مشتركة ----------

    /** سطر حالة المصدر الحالي للخانة (اسم/مدة أو افتراضي). */
    private static TextView statusText(BaseActivity a, int slot) {
        boolean has = CustomSoundStore.hasCustom(a, slot);
        String text;
        if (has) {
            String name = CustomSoundStore.customName(a, slot);
            if (name.isEmpty()) {
                name = I18n.t(a, "صوت مخصص من جهازي");
            }
            double seconds = CustomSoundStore.customDurationMs(a, slot) / 1000.0;
            boolean selected =
                    slot == CustomSoundLogic.SLOT_NOTIFICATION
                            ? ReminderAlert.tone(a) == ReminderSoundLogic.TONE_CUSTOM
                            : CustomSoundStore.tickCustomSelected(a);
            text =
                    I18n.tf(
                            a,
                            selected
                                    ? "الصوت المخصص الحالي: %s (%s ثانية)"
                                    : "صوت مخصص محفوظ: %s (%s ثانية)",
                            name,
                            String.format(Locale.US, "%.1f", seconds));
        } else if (slot == CustomSoundLogic.SLOT_NOTIFICATION) {
            text = I18n.t(a, "لا صوت مخصص بعد — النغمة من القائمة أعلاه");
        } else {
            text =
                    I18n.tf(
                            a,
                            "المصدر الحالي: %s (الافتراضي)",
                            I18n.t(a, CustomSoundLogic.DEFAULT_TICK_NAME_AR));
        }
        TextView view = a.text(text, 13.5f, a.teal, true);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /**
     * أزرار الخانة: معاينة، اختيار/استبدال من الجهاز، ورجوع للافتراضي وحذف عند وجود مخصص. صفان
     * موزونان حتى لا تُقصّ ترجمة طويلة في نصف عرض.
     */
    private static View actionRow(final BaseActivity a, final Host host, final int slot) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(a.layoutDir());
        boolean has = CustomSoundStore.hasCustom(a, slot);

        LinearLayout first = buttonRow(a);
        Button preview = a.secondaryButton("معاينة", a.teal);
        preview.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        if (slot == CustomSoundLogic.SLOT_NOTIFICATION) {
                            ReminderAlert.previewCustom(a);
                        } else {
                            TickSoundService.previewTick(a);
                        }
                    }
                });
        first.addView(preview, weightedLp());
        Button pick = a.secondaryButton(has ? "استبدال الصوت" : "اختيار صوت", a.indigo);
        pick.setContentDescription(
                I18n.t(a, has ? "استبدال بصوت من جهازي" : "اختيار صوت من جهازي"));
        pick.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        host.pickCustomSound(slot);
                    }
                });
        LinearLayout.LayoutParams pickLp = weightedLp();
        pickLp.setMarginStart(a.dp(8));
        first.addView(pick, pickLp);
        wrap.addView(first, a.lpMatch());

        if (has) {
            LinearLayout second = buttonRow(a);
            boolean isDefault =
                    slot == CustomSoundLogic.SLOT_NOTIFICATION
                            ? ReminderAlert.tone(a) != ReminderSoundLogic.TONE_CUSTOM
                            : !CustomSoundStore.tickCustomSelected(a);
            Button useDefault =
                    a.secondaryButton(
                            slot == CustomSoundLogic.SLOT_NOTIFICATION
                                    ? "الرجوع لصوت النظام"
                                    : "الرجوع للصوت الافتراضي",
                            a.teal);
            useDefault.setEnabled(!isDefault);
            useDefault.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            CustomSoundStore.useDefault(a, slot);
                            a.toast(
                                    slot == CustomSoundLogic.SLOT_NOTIFICATION
                                            ? "عادت نغمة التذكير لصوت النظام"
                                            : "عاد صوت الثواني للافتراضي");
                            host.refreshCustomSoundUi();
                        }
                    });
            second.addView(useDefault, weightedLp());
            Button delete = a.secondaryButton("حذف الصوت المخصص", a.red);
            delete.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            confirmDelete(a, host, slot);
                        }
                    });
            LinearLayout.LayoutParams deleteLp = weightedLp();
            deleteLp.setMarginStart(a.dp(8));
            second.addView(delete, deleteLp);
            wrap.addView(second, a.lpMatchTop(8));

            if (isDefault) {
                Button useCustom = a.secondaryButton("استخدام الصوت المخصص المحفوظ", a.indigo);
                useCustom.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                a.haptic(v);
                                CustomSoundStore.selectCustom(a, slot);
                                if (slot == CustomSoundLogic.SLOT_NOTIFICATION) {
                                    ReminderAlert.previewCustom(a);
                                } else {
                                    TickSoundService.previewTick(a);
                                }
                                host.refreshCustomSoundUi();
                            }
                        });
                wrap.addView(useCustom, a.lpMatchTop(8));
            }
        }
        return wrap;
    }

    private static void confirmDelete(final BaseActivity a, final Host host, final int slot) {
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.t(a, "حذف الصوت المخصص؟"))
                        .setMessage(
                                I18n.t(
                                        a,
                                        slot == CustomSoundLogic.SLOT_NOTIFICATION
                                                ? "سيُحذف الملف من هذا الجهاز وترجع نغمة التذكير"
                                                      + " لصوت إشعارات النظام."
                                                : "سيُحذف الملف من هذا الجهاز ويرجع صوت الثواني"
                                                      + " للتنبيه القصير الافتراضي."))
                        .setPositiveButton(
                                I18n.t(a, "حذف"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        CustomSoundStore.deleteCustom(a, slot);
                                        a.toast("حُذف الصوت المخصص");
                                        host.refreshCustomSoundUi();
                                    }
                                })
                        .setNegativeButton(I18n.t(a, "إلغاء"), null));
    }

    /**
     * رسالة نتيجة استيراد بمفتاح عربي مترجم، تستعملها الشاشتان المضيفتان بعد نسخ SAF في خيط خلفي.
     */
    public static String importResultMessageAr(int slot, int result) {
        switch (result) {
            case CustomSoundLogic.IMPORT_OK:
                return slot == CustomSoundLogic.SLOT_NOTIFICATION
                        ? "حُفظ صوت الإشعار المخصص وطُبّق على التذكيرات"
                        : "حُفظ صوت الثواني المخصص وطُبّق";
            case CustomSoundLogic.IMPORT_TOO_LARGE:
                return "الصوت أكبر من 2MB — اختر ملفاً أصغر";
            case CustomSoundLogic.IMPORT_TOO_LONG:
                return slot == CustomSoundLogic.SLOT_NOTIFICATION
                        ? "صوت الإشعار أطول من 5 ثوانٍ — اختر صوتاً أقصر"
                        : "صوت الثواني أطول من ثانيتين — اختر صوتاً أقصر";
            case CustomSoundLogic.IMPORT_TOO_SHORT:
                return "الصوت قصير جداً — اختر صوتاً أوضح";
            case CustomSoundLogic.IMPORT_UNSUPPORTED:
                return "صيغة الصوت غير مدعومة على هذا الجهاز — جرّب MP3 أو M4A أو OGG أو WAV";
            default:
                return "تعذّر نسخ الصوت — لم يتغيّر شيء";
        }
    }

    private static LinearLayout buttonRow(BaseActivity a) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static LinearLayout.LayoutParams weightedLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }
}
