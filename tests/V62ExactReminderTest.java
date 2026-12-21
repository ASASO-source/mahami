import io.github.asaso.mahami.ReminderLogic;

/**
 * اختبارات JVM لمنطق التذكير الدقيق الاختياري 6.2-beta: قرار دقيق/غير دقيق بحسب الخيار والإذن
 * وإصدار النظام، وصدق نص الحالة. الجدولة الفعلية (AlarmManager) خارج JVM وتُتحقق على الجهاز.
 */
public class V62ExactReminderTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        // الافتراضي متوقف: لا يتغير سلوك مستخدم قائم تلقائياً
        check(!ReminderLogic.DEFAULT_ENABLED, "الخيار متوقف افتراضياً");

        // حد الإذن: أندرويد 12 (API 31)
        check(ReminderLogic.EXACT_PERMISSION_SDK == 31, "حد الإذن API 31");
        check(!ReminderLogic.permissionRequired(26), "API 26 بلا إذن خاص");
        check(!ReminderLogic.permissionRequired(30), "API 30 بلا إذن خاص");
        check(ReminderLogic.permissionRequired(31), "API 31 يتطلب إذناً");
        check(ReminderLogic.permissionRequired(36), "API 36 يتطلب إذناً");

        // متوقف: غير دقيق دائماً مهما كان الإصدار/الإذن (السلوك القائم)
        int[] sdks = {26, 30, 31, 33, 36};
        for (int sdk : sdks) {
            check(
                    !ReminderLogic.useExactAlarm(false, sdk, true),
                    "متوقف+ممنوح غير دقيق API " + sdk);
            check(
                    !ReminderLogic.useExactAlarm(false, sdk, false),
                    "متوقف+غير ممنوح غير دقيق API " + sdk);
            check(
                    ReminderLogic.statusCode(false, sdk, true) == ReminderLogic.STATE_OFF,
                    "حالة متوقف API " + sdk);
            check(
                    !ReminderLogic.needsPermissionRequest(false, sdk, false),
                    "لا طلب إذن والخيار متوقف API " + sdk);
        }

        // مفعّل قبل أندرويد 12: دقيق فوراً، الإذن لا معنى له
        check(ReminderLogic.useExactAlarm(true, 26, false), "مفعّل API 26 دقيق بلا إذن");
        check(ReminderLogic.useExactAlarm(true, 30, false), "مفعّل API 30 دقيق بلا إذن");
        check(
                ReminderLogic.statusCode(true, 30, false) == ReminderLogic.STATE_EXACT_ACTIVE,
                "حالة دقيق فعّال قبل 12");
        check(!ReminderLogic.needsPermissionRequest(true, 30, false), "لا طلب إذن قبل 12");

        // مفعّل على 12+ والإذن ممنوح: دقيق
        check(ReminderLogic.useExactAlarm(true, 31, true), "مفعّل+ممنوح API 31 دقيق");
        check(ReminderLogic.useExactAlarm(true, 36, true), "مفعّل+ممنوح API 36 دقيق");
        check(
                ReminderLogic.statusCode(true, 36, true) == ReminderLogic.STATE_EXACT_ACTIVE,
                "حالة دقيق فعّال مع الإذن");
        check(!ReminderLogic.needsPermissionRequest(true, 36, true), "لا طلب إذن وهو ممنوح");

        // مفعّل على 12+ والإذن غير ممنوح/مرفوض/مسحوب: رجوع صادق لغير الدقيق
        check(!ReminderLogic.useExactAlarm(true, 31, false), "مفعّل بلا إذن API 31 غير دقيق");
        check(!ReminderLogic.useExactAlarm(true, 36, false), "مفعّل بلا إذن API 36 غير دقيق");
        check(
                ReminderLogic.statusCode(true, 36, false)
                        == ReminderLogic.STATE_ENABLED_NO_PERMISSION,
                "حالة مفعّل بلا إذن مميزة عن المتوقف والدقيق");
        check(ReminderLogic.needsPermissionRequest(true, 36, false), "يلزم عرض زر منح الإذن");

        // الحالات الثلاث متمايزة
        check(
                ReminderLogic.STATE_OFF != ReminderLogic.STATE_EXACT_ACTIVE
                        && ReminderLogic.STATE_OFF != ReminderLogic.STATE_ENABLED_NO_PERMISSION
                        && ReminderLogic.STATE_EXACT_ACTIVE
                                != ReminderLogic.STATE_ENABLED_NO_PERMISSION,
                "رموز الحالات متمايزة");

        // صدق نصوص الحالة العربية
        String off = ReminderLogic.statusTextArabic(false, 36, true);
        check(
                off.contains("متوقف") && off.contains("غير"),
                "نص المتوقف يذكر الإيقاف وعدم الدقة: " + off);
        check(off.contains("توفير الطاقة"), "نص المتوقف يحذر من تأخير توفير الطاقة");

        String exactGranted = ReminderLogic.statusTextArabic(true, 36, true);
        check(
                exactGranted.contains("مفعّل")
                        && exactGranted.contains("ممنوح")
                        && exactGranted.contains("المضبوطة"),
                "نص الدقيق الممنوح: " + exactGranted);

        String exactOld = ReminderLogic.statusTextArabic(true, 29, false);
        check(
                exactOld.contains("لا يحتاج إذناً خاصاً"),
                "نص ما قبل 12 يوضح غياب الإذن: " + exactOld);

        String noPerm = ReminderLogic.statusTextArabic(true, 36, false);
        check(
                noPerm.contains("مفعّل لكن")
                        && noPerm.contains("غير ممنوح")
                        && noPerm.contains("غير دقيق"),
                "نص مفعّل بلا إذن صادق أنه غير دقيق: " + noPerm);
        check(noPerm.contains("توفير الطاقة"), "نص بلا إذن يحذر من التأخير");

        // الشروح: إذن نظام خاص + احتمال التأخير بدونه
        check(ReminderLogic.EXPLANATION.contains("إذن نظام خاص"), "الشرح يذكر إذن النظام الخاص");
        check(ReminderLogic.EXPLANATION.contains("توفير الطاقة"), "الشرح يذكر تأخير توفير الطاقة");
        check(ReminderLogic.EXPLANATION.contains("أندرويد 12"), "الشرح يحدد أندرويد 12 فأحدث");
        check(
                ReminderLogic.PERMISSION_EXPLANATION.contains("إعدادات النظام"),
                "حوار الإذن يوجه لإعدادات النظام");
        check(
                ReminderLogic.PERMISSION_EXPLANATION.contains("غير دقيق"),
                "حوار الإذن صادق عن بديل الرفض");

        System.out.println("V62ExactReminderTest: " + passed + " اختباراً ناجحاً");
    }
}
