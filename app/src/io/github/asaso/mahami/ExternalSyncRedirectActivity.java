package io.github.asaso.mahami;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * مستقبِل إعادة توجيه OAuth (6.12-beta): يلتقط عودة متصفح النظام من Google/Microsoft، يسلّم الرابط
 * لـ {@link ExternalSyncManager} للتحقق من state وتبادل الرمز بـ PKCE في الخلفية، ثم يعيد المستخدم
 * لشاشة المزامنة. لا واجهة ولا عرض لبيانات هنا؛ وشاشة المزامنة نفسها خلف قفل التطبيق كالمعتاد
 * (BaseActivity).
 *
 * <p>إدخالات المانيفست المطلوبة (يدمجها المسؤول عن المانيفست):
 *
 * <pre>
 * &lt;activity
 *     android:name=".ExternalSyncRedirectActivity"
 *     android:exported="true"
 *     android:launchMode="singleTop"
 *     android:excludeFromRecents="true"
 *     android:theme="@android:style/Theme.Translucent.NoTitleBar"&gt;
 *     &lt;intent-filter&gt;
 *         &lt;action android:name="android.intent.action.VIEW" /&gt;
 *         &lt;category android:name="android.intent.category.DEFAULT" /&gt;
 *         &lt;category android:name="android.intent.category.BROWSABLE" /&gt;
 *         &lt;data android:scheme="io.github.asaso.mahami" /&gt;
 *     &lt;/intent-filter&gt;
 *     &lt;intent-filter&gt;
 *         &lt;action android:name="android.intent.action.VIEW" /&gt;
 *         &lt;category android:name="android.intent.category.DEFAULT" /&gt;
 *         &lt;category android:name="android.intent.category.BROWSABLE" /&gt;
 *         &lt;data android:scheme="msauth"
 *               android:host="io.github.asaso.mahami" /&gt;
 *     &lt;/intent-filter&gt;
 * &lt;/activity&gt;
 * </pre>
 *
 * مخطط Google هو reverse-DNS للحزمة (redirect_uri: io.github.asaso.mahami:/oauth2redirect) ويُتحقق من
 * المسار/state في الكود؛ ومخطط Microsoft هو msauth القياسي من Azure.
 */
public class ExternalSyncRedirectActivity extends Activity {

    private boolean handled = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent intent) {
        // قفل على مهامي: رابط OAuth وارد أثناء مرحلة مقفلة لا
        // يُعالج الآن؛ عودة للمؤقّت وإعادة المحاولة بعد انتهائها.
        if (LockOnApp.redirectEntryIfLocked(this)) return;
        if (handled) {
            finish();
            return;
        }
        handled = true;
        Uri data = intent == null ? null : intent.getData();
        if (data == null) {
            finish();
            return;
        }
        final String uriString = data.toString();
        ExternalSyncManager.handleRedirectAsync(
                this,
                uriString,
                new ExternalSyncManager.Callback() {
                    @Override
                    public void onResult(boolean success, String message) {
                        Toast.makeText(
                                        ExternalSyncRedirectActivity.this,
                                        message,
                                        Toast.LENGTH_LONG)
                                .show();
                    }
                });
        // العودة لشاشة المزامنة فوراً؛ تبادل الرمز والمزامنة الأولى
        // يكملان في الخلفية وتُحدّث الحالة عند onResume.
        Intent sync = new Intent(this, SyncActivity.class);
        // 0.6.31: العودة لصفحة المزوّد المستقلة نفسها لا لقائمة
        // التكاملات؛ msauth لمايكروسوفت ومخطط الحزمة لجوجل.
        sync.putExtra(
                "integration_page", "msauth".equals(data.getScheme()) ? "microsoft" : "google");
        sync.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(sync);
        finish();
    }
}
