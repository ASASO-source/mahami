# Security Policy — سياسة الأمان

## English

Only the latest published release is supported. Please update before reporting.

- Do not publish details of an unfixed vulnerability.
- Use GitHub **Private vulnerability reporting** if enabled, or open a brief public issue without exploit details and ask for a private channel.
- Include the version, reproduction steps, expected impact, and any safe proof of concept.

Security model in brief: API keys are encrypted on-device (Android Keystore) and are never synced or exported. Optional sync uses a file in the user's own Google Drive, so treat that file as sensitive. The PIN/biometric lock protects the app UI, not the database itself. The optional accessibility service (app blocking) is enabled manually and does not read screen content. There are no developer servers and no analytics.

---

## الإصدارات المدعومة

يُدعم أحدث إصدار منشور فقط (حالياً 6.0). حدّث دائماً لآخر إصدار قبل الإبلاغ.

## الإبلاغ عن ثغرة

- لا تنشر تفاصيل ثغرة غير مُصلحة علناً.
- استخدم خاصية **Private vulnerability reporting** في مستودع GitHub إن كانت
  مفعّلة، أو افتح Issue عاماً بوصف مقتضب دون تفاصيل استغلال واطلب قناة خاصة.
- اذكر: الإصدار، خطوات إعادة الإنتاج، الأثر المتوقع، وأي إثبات مفهوم آمن.

سنؤكد الاستلام ونعمل على إصلاح ونشر إصدار مصحّح، مع شكر المُبلِّغ إن رغب.

## نموذج الأمان باختصار

- مفاتيح API تُحفظ مشفرة على الجهاز (Android Keystore) ولا تُزامَن ولا تُصدَّر.
- المزامنة عبر ملف يختاره المستخدم في Drive الخاص به؛ أمان الملف من أمان حسابه
  وإعدادات مشاركته. عامل ملف المزامنة كبيانات حساسة: من يملك الوصول إليه يقرأ
  مهامك ومحادثتك ويستطيع تعديلهما، والتطبيق يدمج التعديلات بقواعد «الأحدث يفوز».
- قفل PIN/بصمة يحمي الواجهة على الجهاز، ولا يشفّر قاعدة البيانات بذاته؛ حماية
  الجهاز نفسه (قفل شاشة، تشفير أندرويد) هي خط الدفاع الأساسي.
- خدمة إمكانية الوصول (حظر التطبيقات) اختيارية وتُفعَّل يدوياً؛ لا تقرأ محتوى
  الشاشات. راجع الكود في `FocusAccessibilityService`.
- لا خوادم للمطوّر ولا تحليلات؛ سطح الهجوم الشبكي هو مزوّد الذكاء الذي يختاره
  المستخدم بمفتاحه، وGoogle Drive.
