package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * شاشة الحظر الكاملة: تظهر فوق التطبيق المحظور أثناء مرحلة تركيز جارية. هادئة ومختصرة — تذكّر
 * بالمهمة والوقت المتبقي وتعيد المستخدم للتركيز. تُغلق تلقائياً فور انتهاء مرحلة العمل (بدء استراحة
 * أو انتهاء الجلسة).
 */
public class BlockActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * ثبات التمرير (6.12-beta): لا إعادة بناء هنا أصلاً؛ التحديث كل ثانية نصوص بسطر واحد وارتفاع
     * محجوز فلا يهتز المحتوى، والحارس يحفظ الموضع عبر إعادة الإنشاء عند خط نظام كبير يجعل الشاشة
     * قابلة للتمرير.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private TextView blockedAppView;
    private TextView taskView;
    private TextView phaseView;
    private TextView remainingView;

    /** يمنع رسالة «انتهت مرحلة التركيز» عند الإغلاق المقصود من المستخدم. */
    private boolean closingIntentionally = false;

    private final Runnable ticker =
            new Runnable() {
                @Override
                public void run() {
                    if (isFinishing()) return;
                    if (!FocusStore.isWorkPhaseRunning(BlockActivity.this)) {
                        if (!closingIntentionally) {
                            toast("انتهت مرحلة التركيز");
                        }
                        finish();
                        return;
                    }
                    refresh();
                    handler.postDelayed(this, 1000);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scrollKeeper.restoreState(savedInstanceState, "blockScroll");
        setContentView(buildUi());
        applyBlockedExtras(getIntent());
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveState(outState, "blockScroll");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyBlockedExtras(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // زر الرجوع لا يخرج إلى التطبيق المحظور؛ يعيد إلى شاشة التركيز.
        backToFocus();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        // توسيط مقصود، لكن بارتفاع محتوى: عند خط نظام كبير يتمرّر
        // المحتوى بدل أن يُحجب أعلاه (fillViewport يمدّده عند الفراغ).
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));
        scroll.addView(
                root,
                new ScrollView.LayoutParams(
                        ScrollView.LayoutParams.MATCH_PARENT,
                        ScrollView.LayoutParams.WRAP_CONTENT));
        scrollKeeper.attach(scroll, root);

        TextView title = oneLine(text("وقت التركيز", 26, ink, true));
        title.setGravity(Gravity.CENTER);
        root.addView(title, lpMatch());

        blockedAppView = oneLine(text("", 15, amber, true));
        blockedAppView.setMinLines(1);
        blockedAppView.setGravity(Gravity.CENTER);
        root.addView(blockedAppView, lpMatchTop(10));

        root.addView(
                infoNote(
                        "وقت التركيز",
                        "هذا التطبيق محظور حتى تنتهي المرحلة.",
                        "هذا التطبيق محظور حتى تنتهي مرحلة التركيز الحالية. سيعود متاحاً تلقائياً"
                            + " عند بدء الاستراحة."),
                lpMatchTop(8));

        LinearLayout card = card();
        taskView = oneLine(text("", 16, ink, true));
        taskView.setMinLines(1);
        taskView.setGravity(Gravity.CENTER);
        card.addView(taskView, lpMatch());

        phaseView = oneLine(text("", 14, teal, true));
        phaseView.setMinLines(1);
        phaseView.setGravity(Gravity.CENTER);
        card.addView(phaseView, lpMatchTop(8));

        remainingView = oneLine(text("", 40, ink, true));
        remainingView.setMinLines(1);
        remainingView.setTypeface(Typeface.MONOSPACE);
        remainingView.setGravity(Gravity.CENTER);
        card.addView(remainingView, lpMatchTop(4));

        TextView remainingLabel =
                oneLine(text("الوقت المتبقي في هذه المرحلة", 12.5f, muted, false));
        remainingLabel.setGravity(Gravity.CENTER);
        card.addView(remainingLabel, lpMatch());
        root.addView(card, lpMatchTop(16));

        Button back = primaryButton("عودة إلى التركيز");
        back.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        backToFocus();
                    }
                });
        root.addView(back, lpMatchTop(16));

        if (AppPrefs.strictMode(this)) {
            root.addView(
                    infoNote(
                            "الوضع الصارم",
                            "لا إنهاء مبكر من هنا.",
                            "الوضع الصارم مفعّل: لا إنهاء مبكر للجلسة من هنا ولا تعديل لإعدادات"
                                + " الحظر حتى تنتهي مرحلة التركيز. ومخرج الطوارئ دائماً ممكن: عطّل"
                                + " خدمة «مهامي» من إعدادات أندرويد ← إمكانية الوصول."),
                    lpMatchTop(10));
        } else {
            Button end = secondaryButton("إنهاء الجلسة", red);
            end.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmEndSession();
                        }
                    });
            root.addView(end, lpMatchTop(10));
        }

        applyInsets(scroll);
        return scroll;
    }

    /** تسمية سطر واحد مع قصّ … بدل كسر النص وتضخيم الارتفاع. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void applyBlockedExtras(Intent intent) {
        String label = intent != null ? intent.getStringExtra("blocked_label") : null;
        String pkg = intent != null ? intent.getStringExtra("blocked_package") : null;
        String shown = label != null && !label.isEmpty() ? label : (pkg != null ? pkg : "");
        blockedAppView.setText(shown.isEmpty() ? "" : tf("«%s» محظور الآن", t(shown)));
        refresh();
    }

    private void refresh() {
        // إخفاء العناوين مع قفل التطبيق يسري هنا أيضاً: شاشة
        // الحظر تظهر فوق تطبيقات أخرى قبل فتح القفل
        boolean hide = AppPrefs.lockEnabled(this) && AppPrefs.hideTitlesWhenLocked(this);
        String task = hide ? null : FocusStore.taskTitle(this);
        taskView.setText(task == null || task.trim().isEmpty() ? t("تركيز عام") : task.trim());
        phaseView.setText(t(PomodoroLogic.phaseLabel(FocusStore.currentPhase(this))));
        remainingView.setText(formatRemaining(FocusStore.remainingMillis(this)));
    }

    private static String formatRemaining(long millis) {
        long totalSeconds = Math.max(0, (millis + 999) / 1000);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private void backToFocus() {
        closingIntentionally = true;
        handler.removeCallbacks(ticker);
        Intent intent = new Intent(this, FocusActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void confirmEndSession() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("إنهاء الجلسة؟"))
                .setMessage(
                        t(
                                "ستنتهي جلسة التركيز الآن، وستُسجَّل الدقائق الكاملة التي أنجزتها،"
                                    + " ويرفع الحظر عن التطبيقات."))
                .setPositiveButton(
                        t("إنهاء الجلسة"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                closingIntentionally = true;
                                handler.removeCallbacks(ticker);
                                int minutes = FocusStore.endSessionEarly(BlockActivity.this);
                                toast(
                                        minutes > 0
                                                ? tf(
                                                        "انتهت الجلسة — سُجّلت %s",
                                                        formatMinutes(minutes))
                                                : "انتهت الجلسة");
                                finish();
                            }
                        })
                .setNegativeButton(t("متابعة التركيز"), null)
                .show();
    }
}
