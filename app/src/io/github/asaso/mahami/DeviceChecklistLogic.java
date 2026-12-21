package io.github.asaso.mahami;

/**
 * قائمة فحص اختبار على جهاز حقيقي (6.13-beta): نص خالص بست لغات الواجهة يُعرض في مساعدة التطبيق
 * ليجرّب المستخدم ما لا يمكن التحقق منه على JVM (تذكيرات/توفير طاقة، ودجت، بصمة، حظر، سحب بين
 * الأقسام، ميكروفون) ويرسل لقطات شاشة بالنتيجة.
 *
 * <p>ملف مستقل عمداً: HelpActivity يضيف قسماً واحداً بعنوان {@link #title(String)} وجسم {@link
 * #body(String)} حسب لغة الواجهة، فلا يتشابك النص الطويل مع منطق الشاشة. لغة مجهولة تعود للعربية
 * (أصل الواجهة) عبر I18n.normalizeLanguage.
 */
public final class DeviceChecklistLogic {

    private DeviceChecklistLogic() {}

    // الترتيب يطابق I18n.LANGUAGES: ar, en, fr, es, tr, ur
    private static final String[] TITLES = {
        "قائمة فحص على جهازك — جرّب وأرسل لقطات",
        "Device checklist — try it and send screenshots",
        "Liste de contrôle sur votre appareil — essayez et envoyez des captures",
        "Lista de comprobación en tu dispositivo — pruébala y envía capturas",
        "Cihazınızda kontrol listesi — deneyin ve ekran görüntüsü gönderin",
        "آپ کے آلے پر جانچ کی فہرست — آزمائیں اور اسکرین شاٹ بھیجیں",
    };

    private static final String[] BODIES = {
        // ar
        "جرّب كل بند على هاتفك، وأرسل لقطة شاشة مع: طراز الجهاز "
                + "وإصدار أندرويد، وما توقعته وما حدث فعلاً. "
                + "لا تُظهر مفاتيح API ولا رقم القفل في أي لقطة.\n"
                + "1) التذكيرات وتوفير الطاقة: أنشئ مهمة بتذكير بعد "
                + "دقيقتين، اقفل الهاتف وانتظر. إن تأخر التذكير تحقق "
                + "من إذن الإشعارات ومن بطارية التطبيق (غير مقيدة)، "
                + "وجرّب «تذكير دقيق بالساعة» إن فعّلته. لقطة: "
                + "الإشعار أو إعدادات البطارية.\n"
                + "2) الودجت: أضف ودجت «مهامي» للشاشة الرئيسية، "
                + "تحقق من مهام اليوم، أكمل مهمة منه وغيّر حجمه. "
                + "لقطة: الشاشة الرئيسية بالودجت.\n"
                + "3) البصمة: فعّل قفل التطبيق برقم سري وبصمة، "
                + "أغلق التطبيق وأعد فتحه وافتح بالبصمة، وجرّب "
                + "الرجوع للرقم السري. لقطة: شاشة القفل دون إظهار الرقم.\n"
                + "4) الحظر: فعّل حظر التطبيقات أثناء التركيز، ابدأ "
                + "جلسة تركيز وافتح تطبيقاً محظوراً؛ يجب أن تظهر "
                + "شاشة «وقت التركيز»، وبعد إنهاء الجلسة يعود "
                + "التطبيق متاحاً. لقطة: شاشة الحظر.\n"
                + "5) السحب بين الأقسام: اسحب يميناً ويساراً للتنقل "
                + "بين الأقسام الرئيسية، وتأكد أن تمرير القوائم "
                + "والكانبان أفقياً لا ينقلك لقسم آخر بالخطأ. "
                + "لقطة: أي قفز أو تداخل تلاحظه.\n"
                + "6) الميكروفون: اضغط زر الميكروفون في المساعد أو "
                + "الإضافة السريعة أو البحث وقل جملة؛ يجب أن يُدرج "
                + "النص للمراجعة ولا يُرسل تلقائياً. لقطة: النص المُدرج.",
        // en
        "Try each item on your phone and send a screenshot with: "
                + "device model and Android version, what you "
                + "expected, and what actually happened. Never show "
                + "API keys or your lock PIN in a screenshot.\n"
                + "1) Reminders & battery saving: create a task with "
                + "a reminder in 2 minutes, lock the phone and wait. "
                + "If it is late, check the notification permission "
                + "and the app battery setting (unrestricted), and "
                + "try the exact-reminder option if you enabled it. "
                + "Screenshot: the notification or battery settings.\n"
                + "2) Widget: add the Mahami widget to your home "
                + "screen, check today's tasks, complete one from "
                + "the widget and resize it. Screenshot: home "
                + "screen with the widget.\n"
                + "3) Fingerprint: enable the app lock with a PIN "
                + "and fingerprint, close and reopen the app, unlock "
                + "with your fingerprint, and try falling back to "
                + "the PIN. Screenshot: the lock screen without "
                + "showing the PIN.\n"
                + "4) App blocking: enable blocking during focus, "
                + "start a focus session and open a blocked app; "
                + "the focus screen should appear, and after ending "
                + "the session the app should work again. "
                + "Screenshot: the blocking screen.\n"
                + "5) Swipe between sections: swipe left and right "
                + "to move between the main sections, and make sure "
                + "scrolling lists or the kanban sideways does not "
                + "switch sections by mistake. Screenshot: any jump "
                + "or overlap you notice.\n"
                + "6) Microphone: tap the microphone button in the "
                + "assistant, quick add or search and say a "
                + "sentence; the text should be inserted for review, "
                + "not sent automatically. Screenshot: the inserted text.",
        // fr
        "Essayez chaque point sur votre téléphone et envoyez une "
                + "capture avec : le modèle de l'appareil et la "
                + "version d'Android, ce que vous attendiez et ce "
                + "qui s'est passé. Ne montrez jamais vos clés API "
                + "ni votre code de verrouillage.\n"
                + "1) Rappels et économie de batterie : créez une "
                + "tâche avec un rappel dans 2 minutes, verrouillez "
                + "le téléphone et attendez. En cas de retard, "
                + "vérifiez l'autorisation de notification et la "
                + "batterie de l'application (sans restriction). "
                + "Capture : la notification ou les réglages batterie.\n"
                + "2) Widget : ajoutez le widget Mahami à l'écran "
                + "d'accueil, vérifiez les tâches du jour, terminez-en "
                + "une depuis le widget et redimensionnez-le. "
                + "Capture : l'écran d'accueil avec le widget.\n"
                + "3) Empreinte digitale : activez le verrouillage "
                + "avec code et empreinte, fermez et rouvrez "
                + "l'application, déverrouillez par empreinte, puis "
                + "essayez le retour au code. Capture : l'écran de "
                + "verrouillage sans montrer le code.\n"
                + "4) Blocage d'applications : activez le blocage "
                + "pendant la concentration, démarrez une session et "
                + "ouvrez une application bloquée ; l'écran de "
                + "concentration doit apparaître, puis l'application "
                + "doit refonctionner après la session. Capture : "
                + "l'écran de blocage.\n"
                + "5) Balayage entre sections : balayez à gauche et "
                + "à droite pour changer de section principale, et "
                + "vérifiez que le défilement des listes ou du "
                + "kanban ne change pas de section par erreur. "
                + "Capture : tout saut ou chevauchement remarqué.\n"
                + "6) Microphone : touchez le bouton microphone dans "
                + "l'assistant, l'ajout rapide ou la recherche et "
                + "dites une phrase ; le texte doit s'insérer pour "
                + "relecture, sans envoi automatique. Capture : le "
                + "texte inséré.",
        // es
        "Prueba cada punto en tu teléfono y envía una captura "
                + "con: modelo del dispositivo y versión de Android, "
                + "lo que esperabas y lo que ocurrió. Nunca muestres "
                + "claves API ni tu PIN de bloqueo.\n"
                + "1) Recordatorios y ahorro de batería: crea una "
                + "tarea con recordatorio en 2 minutos, bloquea el "
                + "teléfono y espera. Si llega tarde, revisa el "
                + "permiso de notificaciones y la batería de la app "
                + "(sin restricciones). Captura: la notificación o "
                + "los ajustes de batería.\n"
                + "2) Widget: añade el widget de Mahami a la "
                + "pantalla de inicio, revisa las tareas de hoy, "
                + "completa una desde el widget y cambia su tamaño. "
                + "Captura: pantalla de inicio con el widget.\n"
                + "3) Huella dactilar: activa el bloqueo con PIN y "
                + "huella, cierra y reabre la app, desbloquea con la "
                + "huella y prueba volver al PIN. Captura: pantalla "
                + "de bloqueo sin mostrar el PIN.\n"
                + "4) Bloqueo de apps: activa el bloqueo durante la "
                + "concentración, inicia una sesión y abre una app "
                + "bloqueada; debe aparecer la pantalla de "
                + "concentración y, al terminar la sesión, la app "
                + "debe funcionar de nuevo. Captura: pantalla de bloqueo.\n"
                + "5) Deslizar entre secciones: desliza a izquierda "
                + "y derecha para moverte entre las secciones "
                + "principales y comprueba que desplazar listas o "
                + "el kanban no cambia de sección por error. "
                + "Captura: cualquier salto o solapamiento.\n"
                + "6) Micrófono: toca el botón de micrófono en el "
                + "asistente, la adición rápida o la búsqueda y di "
                + "una frase; el texto debe insertarse para "
                + "revisarlo, no enviarse automáticamente. Captura: "
                + "el texto insertado.",
        // tr
        "Her maddeyi telefonunuzda deneyin ve şunları içeren bir "
                + "ekran görüntüsü gönderin: cihaz modeli ve Android "
                + "sürümü, beklediğiniz ve gerçekten olan. API "
                + "anahtarlarınızı veya kilit PIN'inizi asla göstermeyin.\n"
                + "1) Hatırlatıcılar ve pil tasarrufu: 2 dakika "
                + "sonrasına hatırlatıcısı olan bir görev oluşturun, "
                + "telefonu kilitleyip bekleyin. Gecikirse bildirim "
                + "iznini ve uygulama pil ayarını (kısıtlamasız) "
                + "kontrol edin. Ekran görüntüsü: bildirim veya pil ayarları.\n"
                + "2) Widget: Mahami widget'ını ana ekrana ekleyin, "
                + "bugünün görevlerini kontrol edin, widget'tan bir "
                + "görevi tamamlayın ve boyutunu değiştirin. Ekran "
                + "görüntüsü: widget'lı ana ekran.\n"
                + "3) Parmak izi: PIN ve parmak iziyle uygulama "
                + "kilidini açın, uygulamayı kapatıp yeniden açın, "
                + "parmak iziyle kilidi açın ve PIN'e dönmeyi "
                + "deneyin. Ekran görüntüsü: PIN görünmeden kilit ekranı.\n"
                + "4) Uygulama engelleme: odaklanma sırasında "
                + "engellemeyi açın, bir odaklanma oturumu başlatın "
                + "ve engellenen bir uygulamayı açın; odaklanma "
                + "ekranı görünmeli, oturum bitince uygulama yeniden "
                + "çalışmalıdır. Ekran görüntüsü: engelleme ekranı.\n"
                + "5) Bölümler arasında kaydırma: ana bölümler "
                + "arasında sola ve sağa kaydırın; listeleri veya "
                + "kanban'ı yana kaydırmanın yanlışlıkla bölüm "
                + "değiştirmediğini kontrol edin. Ekran görüntüsü: "
                + "fark ettiğiniz sıçrama veya çakışma.\n"
                + "6) Mikrofon: asistan, hızlı ekleme veya aramadaki "
                + "mikrofon düğmesine dokunup bir cümle söyleyin; "
                + "metin gözden geçirmek için eklenmeli, otomatik "
                + "gönderilmemelidir. Ekran görüntüsü: eklenen metin.",
        // ur
        "ہر نکتہ اپنے فون پر آزمائیں اور اسکرین شاٹ بھیجیں جس میں "
                + "ہو: آلے کا ماڈل اور اینڈرائیڈ ورژن، آپ کی توقع اور "
                + "اصل میں جو ہوا۔ API کلیدیں یا لاک PIN کبھی نہ دکھائیں۔\n"
                + "1) یاد دہانیاں اور بیٹری بچت: 2 منٹ بعد یاد دہانی "
                + "والا کام بنائیں، فون لاک کر کے انتظار کریں۔ دیر ہو "
                + "تو اطلاع کی اجازت اور ایپ کی بیٹری ترتیب (بغیر "
                + "پابندی) دیکھیں۔ اسکرین شاٹ: اطلاع یا بیٹری ترتیبات۔\n"
                + "2) ویجٹ: مہامی ویجٹ ہوم اسکرین پر شامل کریں، آج "
                + "کے کام دیکھیں، ویجٹ سے ایک کام مکمل کریں اور اس "
                + "کا سائز بدلیں۔ اسکرین شاٹ: ویجٹ والی ہوم اسکرین۔\n"
                + "3) فنگر پرنٹ: PIN اور فنگر پرنٹ سے ایپ لاک فعال "
                + "کریں، ایپ بند کر کے دوبارہ کھولیں، فنگر پرنٹ سے "
                + "کھولیں اور PIN پر واپسی آزمائیں۔ اسکرین شاٹ: PIN "
                + "دکھائے بغیر لاک اسکرین۔\n"
                + "4) ایپ بلاک کرنا: توجہ کے دوران بلاک فعال کریں، "
                + "توجہ کا سیشن شروع کر کے بلاک شدہ ایپ کھولیں؛ توجہ "
                + "کی اسکرین آنی چاہیے اور سیشن ختم ہونے پر ایپ دوبارہ "
                + "چلنی چاہیے۔ اسکرین شاٹ: بلاک اسکرین۔\n"
                + "5) حصوں کے درمیان سوائپ: مرکزی حصوں کے درمیان "
                + "دائیں بائیں سوائپ کریں اور دیکھیں کہ فہرست یا "
                + "کانبان کو پہلو میں کھسکانے سے حصہ غلطی سے نہیں "
                + "بدلتا۔ اسکرین شاٹ: کوئی اچھال یا اوورلیپ نظر آئے تو وہ۔\n"
                + "6) مائیکروفون: اسسٹنٹ، فوری اضافے یا تلاش میں "
                + "مائیکروفون بٹن دبا کر ایک جملہ کہیں؛ متن جائزے کے "
                + "لیے شامل ہونا چاہیے، خودکار نہیں بھیجا جانا چاہیے۔ "
                + "اسکرین شاٹ: شامل شدہ متن۔",
    };

    private static int indexFor(String lang) {
        String code = I18n.normalizeLanguage(lang);
        for (int i = 0; i < I18n.LANGUAGES.length && i < TITLES.length; i++) {
            if (I18n.LANGUAGES[i].equals(code)) return i;
        }
        return 0;
    }

    /** عنوان قسم قائمة الفحص بلغة الواجهة (العربية عند لغة مجهولة). */
    public static String title(String lang) {
        return TITLES[indexFor(lang)];
    }

    /** جسم قائمة الفحص: مقدمة + ستة بنود مرقمة بلغة الواجهة. */
    public static String body(String lang) {
        return BODIES[indexFor(lang)];
    }
}
