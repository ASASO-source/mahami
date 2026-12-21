package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.Executor;

/**
 * شاشة قفل التطبيق: PIN (4-8 أرقام) بلوحة أرقام، وبصمة/وجه اختيارياً عبر BiometricPrompt الإطاري
 * (API 28+) مع رجوع دائم للرقم.
 *
 * <p>محاولات خاطئة: رسالة واضحة، وتأخير متصاعد بعد 5 محاولات (يُحفظ عدّاده وموعد انتهائه في
 * التفضيلات فلا يصفّره إغلاق الشاشة). لا باب خلفي: نسيان الرقم = حذف بيانات التطبيق من إعدادات
 * أندرويد (شرح صريح في الشاشة).
 */
public class LockActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private static final String PREF_ATTEMPTS = "lock_failed_attempts";
    private static final String PREF_LOCKED_UNTIL = "lock_locked_until";

    private final StringBuilder entered = new StringBuilder();
    private TextView dotsView;
    private TextView messageView;
    private Button enterButton;
    private Button biometricButton;
    private final java.util.List<Button> padButtons = new java.util.ArrayList<>();
    private boolean verifying = false;
    private boolean lockoutMessageShown = false;
    private boolean biometricTried = false;
    private CancellationSignal biometricCancel;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable countdownTick =
            new Runnable() {
                @Override
                public void run() {
                    refreshLockout();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AppPrefs.lockEnabled(this)) {
            // لا قفل فعلياً (عُطّل من مكان آخر) — لا نحبس المستخدم.
            BaseActivity.markUnlocked();
            finish();
            return;
        }
        setContentView(buildUi());
        refreshDots();
        refreshLockout();
        if (AppPrefs.lockBiometric(this) && biometricAvailable()) {
            biometricButton.setVisibility(View.VISIBLE);
            // عرض البصمة تلقائياً مرة واحدة عند فتح الشاشة.
            handler.postDelayed(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (!biometricTried && !isFinishing()) showBiometricPrompt();
                        }
                    },
                    350);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(countdownTick);
        if (biometricCancel != null) biometricCancel.cancel();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // لا خروج بالرجوع: التطبيق يذهب للخلفية ويبقى مقفلاً.
        moveTaskToBack(true);
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(20), dp(20), dp(20), dp(20));
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = oneLine(text("قفل التطبيق", 21, ink, true));
        title.setGravity(Gravity.CENTER);
        column.addView(title, lpMatch());

        TextView subtitle = oneLine(text("أدخل الرقم السري لفتح «مهامي»", 14, muted, false));
        subtitle.setGravity(Gravity.CENTER);
        column.addView(subtitle, lpMatchTop(6));

        dotsView = oneLine(text("", 26, teal, true));
        dotsView.setGravity(Gravity.CENTER);
        dotsView.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        column.addView(dotsView, lpMatchTop(12));

        messageView = text("", 14, red, false);
        messageView.setGravity(Gravity.CENTER);
        messageView.setMaxLines(2);
        messageView.setEllipsize(TextUtils.TruncateAt.END);
        // ارتفاع محجوز لسطر واحد حتى لا تقفز اللوحة عند ظهور رسالة
        messageView.setMinHeight(dp(20));
        column.addView(messageView, lpMatchTop(8));

        // لوحة أرقام
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        String[][] rows = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"", "0", "⌫"},
        };
        for (String[] row : rows) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (final String key : row) {
                Button b = oneLine(secondaryButton(key, ink));
                b.setTextSize(19);
                if (key.isEmpty()) {
                    b.setVisibility(View.INVISIBLE);
                    b.setEnabled(false);
                } else {
                    b.setContentDescription("⌫".equals(key) ? t("حذف رقم") : key);
                    b.setOnClickListener(
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    haptic(v);
                                    onKey(key);
                                }
                            });
                    padButtons.add(b);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                line.addView(b, lp);
            }
            pad.addView(line, lpMatch());
        }
        LinearLayout.LayoutParams padLp = lpMatchTop(10);
        column.addView(pad, padLp);

        enterButton = primaryButton("فتح");
        enterButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        submitPin();
                    }
                });
        column.addView(enterButton, lpMatchTop(10));

        biometricButton = secondaryButton("البصمة / الوجه", teal);
        biometricButton.setVisibility(View.GONE);
        biometricButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showBiometricPrompt();
                    }
                });
        column.addView(biometricButton, lpMatchTop(8));

        Button forgot = smallButton("نسيت الرقم؟", muted);
        forgot.setGravity(Gravity.CENTER);
        forgot.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showForgotDialog();
                    }
                });
        column.addView(forgot, lpMatchTop(10));

        applyInsets(scroll);
        return scroll;
    }

    /** تسمية سطر واحد مع قصّ … بدل كسر النص وتضخيم الارتفاع. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void onKey(String key) {
        if (verifying || isLockedOut()) return;
        if ("⌫".equals(key)) {
            if (entered.length() > 0) entered.deleteCharAt(entered.length() - 1);
        } else if (entered.length() < 8) {
            entered.append(key);
        }
        messageView.setText("");
        refreshDots();
    }

    private void refreshDots() {
        int shown = Math.max(4, entered.length());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < entered.length() ? "●" : "○");
        }
        dotsView.setText(sb.toString());
        enterButton.setEnabled(
                entered.length() >= 4 && entered.length() <= 8 && !verifying && !isLockedOut());
    }

    private void submitPin() {
        if (verifying || isLockedOut()) return;
        final String pin = entered.toString();
        if (!PinLogic.isValidPin(pin)) {
            messageView.setText(t("الرقم من 4 إلى 8 أرقام"));
            return;
        }
        verifying = true;
        refreshDots();
        messageView.setTextColor(muted);
        messageView.setText(t("جارٍ التحقق…"));
        final String salt = AppPrefs.lockSalt(this);
        final String hash = AppPrefs.lockHash(this);
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = PinLogic.verify(pin, salt, hash);
                                if (ok && PinLogic.needsUpgrade(hash)) {
                                    // ترقية صامتة لتكرار التجزئة دون تغيير الرقم
                                    PinLogic.PinRecord upgraded = PinLogic.create(pin);
                                    AppPrefs.setLock(
                                            LockActivity.this, upgraded.saltB64, upgraded.hashB64);
                                }
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                verifying = false;
                                                if (ok) unlock();
                                                else onWrongPin();
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void unlock() {
        prefs().edit().remove(PREF_ATTEMPTS).remove(PREF_LOCKED_UNTIL).apply();
        BaseActivity.markUnlocked();
        finish();
    }

    private void onWrongPin() {
        entered.setLength(0);
        int attempts = prefs().getInt(PREF_ATTEMPTS, 0) + 1;
        SharedPreferences.Editor editor = prefs().edit().putInt(PREF_ATTEMPTS, attempts);
        if (attempts >= 5) {
            long delaySec = Math.min(60L, 5L << Math.min(4, attempts - 5));
            editor.putLong(PREF_LOCKED_UNTIL, System.currentTimeMillis() + delaySec * 1000L);
        }
        editor.apply();
        messageView.setTextColor(red);
        messageView.setText(tf("رقم غير صحيح (المحاولة %s)", attempts));
        refreshDots();
        refreshLockout();
        if (attempts >= 10) showForgotDialog();
    }

    private SharedPreferences prefs() {
        return AppPrefs.get(this);
    }

    private boolean isLockedOut() {
        return System.currentTimeMillis() < prefs().getLong(PREF_LOCKED_UNTIL, 0);
    }

    private void refreshLockout() {
        handler.removeCallbacks(countdownTick);
        long remaining = prefs().getLong(PREF_LOCKED_UNTIL, 0) - System.currentTimeMillis();
        boolean locked = remaining > 0;
        for (Button b : padButtons) b.setEnabled(!locked && !verifying);
        if (locked) {
            long sec = (remaining + 999) / 1000;
            messageView.setTextColor(amber);
            messageView.setText(tf("محاولات كثيرة خاطئة — انتظر %s ثانية", sec));
            lockoutMessageShown = true;
            handler.postDelayed(countdownTick, 500);
        } else if (lockoutMessageShown) {
            lockoutMessageShown = false;
            messageView.setText("");
        }
        refreshDots();
    }

    private void showForgotDialog() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("نسيت الرقم السري؟"))
                .setMessage(
                        t(
                                "لا يوجد باب خلفي ولا استرجاع للرقم — هذا مقصود لحمايتك.\n\n"
                                    + "الحل الوحيد: حذف بيانات التطبيق من إعدادات أندرويد"
                                    + " (التطبيقات ← مهامي ← التخزين ← حذف البيانات)، ثم فتح"
                                    + " التطبيق من جديد.\n\n"
                                    + "• مهامك المزامنة في ملف Drive تبقى كما هي، وتعود بعد إعادة"
                                    + " ربط الملف من «مزامنة المهام».\n"
                                    + "• ما لم يُزامَن بعد يُفقد، وكذلك مفاتيح API المحلية وإعدادات"
                                    + " الجهاز (ستعيد إدخالها).\n"
                                    + "• إن كان لديك ملف نسخة احتياطية، تستطيع استيراده بعدها."))
                .setPositiveButton(
                        t("فتح إعدادات التطبيق"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                try {
                                    Intent intent =
                                            new Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:" + getPackageName()));
                                    startActivity(intent);
                                } catch (Exception e) {
                                    toast("افتح إعدادات أندرويد ← التطبيقات ← مهامي");
                                }
                            }
                        })
                .setNegativeButton(t("رجوع"), null)
                .show();
    }

    // ---------- بصمة/وجه (إطاري، API 28+) ----------

    /** توفر البصمة/الوجه: BiometricManager من API 29، وقبلها فحص ميزة العتاد. */
    static boolean biometricAvailable(android.content.Context context) {
        if (Build.VERSION.SDK_INT < 28) return false;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                BiometricManager manager = context.getSystemService(BiometricManager.class);
                if (manager == null) return false;
                // بصمة/وجه قوي فقط حيث يمكن اشتراطه (API 30+)؛ وجه
                // ضعيف لا يفتح القفل. قبلها سلوك الإطار الافتراضي.
                if (Build.VERSION.SDK_INT >= 30) {
                    return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                            == BiometricManager.BIOMETRIC_SUCCESS;
                }
                return manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
            } catch (Exception e) {
                return false;
            }
        }
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
    }

    private boolean biometricAvailable() {
        return biometricAvailable(this);
    }

    private void showBiometricPrompt() {
        if (Build.VERSION.SDK_INT < 28 || isFinishing()) return;
        biometricTried = true;
        biometricCancel = new CancellationSignal();
        Executor executor =
                new Executor() {
                    @Override
                    public void execute(Runnable command) {
                        handler.post(command);
                    }
                };
        BiometricPrompt.Builder builder =
                new BiometricPrompt.Builder(this)
                        .setTitle(t("فتح «مهامي»"))
                        .setSubtitle(t("استخدم البصمة أو الوجه، أو الرقم السري"))
                        .setNegativeButton(
                                t("استخدام الرقم السري"),
                                executor,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        // رجوع صامت للوحة الأرقام
                                    }
                                });
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        }
        BiometricPrompt prompt = builder.build();
        prompt.authenticate(
                biometricCancel,
                executor,
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        unlock();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        // إلغاء المستخدم/زر الرقم: لا رسالة مزعجة، اللوحة جاهزة.
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                            return;
                        }
                        messageView.setTextColor(amber);
                        messageView.setText(t("تعذّرت البصمة/الوجه — أدخل الرقم السري"));
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        messageView.setTextColor(amber);
                        messageView.setText(
                                t("لم تُعرَف البصمة/الوجه — حاول مجدداً أو أدخل الرقم"));
                    }
                });
    }
}
