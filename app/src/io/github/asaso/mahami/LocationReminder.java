package io.github.asaso.mahami;

/**
 * تذكير بالموقع (5.0) — قرار صريح: لا تنبيه قرب (proximity alert) في الخلفية.
 *
 * <p>لماذا أُجّل التنفيذ الكامل؟ - LocationManager.addProximityAlert دون Play Services يتطلب
 * ACCESS_FINE_LOCATION، وللعمل والتطبيق مغلق يتطلب أيضاً ACCESS_BACKGROUND_LOCATION (أندرويد 10+)
 * وهي صلاحية حساسة تُطلب من شاشة إعدادات النظام وتخضع لمراجعة متجر صارمة، مقابل ميزة لم يطلبها
 * المستخدم صراحة بعد. - موثوقيته ضعيفة عملياً: يعتمد على مزوّد GPS/الشبكة المتاح، ويتأخر أو لا
 * يُطلق مع توفير الطاقة وإيقاف الموقع، فلا يصح وعد المستخدم بتذكير عند الوصول. - لا توجد بعد واجهة
 * لحفظ أماكن ولا حقل موقع في المهمة (ملكية ملفات أخرى)، فأي مستقبِل قرب سيكون كوداً ميتاً بصلاحيات
 * ثقيلة في المانيفست. لذلك: لا صلاحيات موقع في المانيفست إطلاقاً في 5.0، ولا يُدّعى تنفيذها.
 *
 * <p>البديل المنفّذ هنا (منطق خالص قابل للاختبار، بلا صلاحيات): عند فتح التطبيق مستقبلاً يمكن لأي
 * شاشة تملك موقعاً حالياً بإذن المستخدم (مثلاً بعد ضغط زر «أماكن محفوظة») أن تسأل shouldRemindNow
 * عن مكان محفوظ يدوياً (اسم + إحداثيات + نصف قطر) فتُظهر تذكيراً داخل التطبيق فقط، مع فترة تهدئة
 * تمنع التكرار. هذا لا يعمل في الخلفية ولا يراقب الموقع، ويجب أن تصفه الواجهة للمستخدم بهذه الحدود
 * بالضبط.
 */
public final class LocationReminder {
    private LocationReminder() {}

    /** فترة تهدئة افتراضية بين تذكيرين لنفس المكان: 6 ساعات. */
    public static final long DEFAULT_COOLDOWN_MS = 6L * 60 * 60 * 1000;

    /** نصف قطر افتراضي معقول لمكان محفوظ يدوياً. */
    public static final double DEFAULT_RADIUS_METERS = 200;

    /** حدّ أقصى لنصف القطر حتى لا يتحول «قرب المكان» إلى «في المدينة». */
    public static final double MAX_RADIUS_METERS = 5000;

    /** مكان محفوظ يدوياً من المستخدم (لا يُجمع تلقائياً). */
    public static class SavedPlace {
        public String name;
        public double latitude;
        public double longitude;
        public double radiusMeters = DEFAULT_RADIUS_METERS;
        public long lastRemindedAt; // epoch-ms، 0 = لم يُذكَّر بعد

        public SavedPlace() {}

        public SavedPlace(String name, double latitude, double longitude, double radiusMeters) {
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
            this.radiusMeters = radiusMeters;
        }

        public boolean isValid() {
            return name != null && !name.trim().isEmpty() && isValidCoordinate(latitude, longitude);
        }

        public double effectiveRadiusMeters() {
            if (Double.isNaN(radiusMeters) || radiusMeters <= 0) {
                return DEFAULT_RADIUS_METERS;
            }
            return Math.min(radiusMeters, MAX_RADIUS_METERS);
        }
    }

    public static boolean isValidCoordinate(double latitude, double longitude) {
        return !Double.isNaN(latitude)
                && !Double.isNaN(longitude)
                && latitude >= -90
                && latitude <= 90
                && longitude >= -180
                && longitude <= 180
                && !(latitude == 0 && longitude == 0); // (0,0) = لا موقع عملياً
    }

    /** مسافة هافرسين بالمتر بين نقطتين، أو -1 عند إحداثيات غير صالحة. */
    public static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        if (!isValidCoordinate(lat1, lng1) || !isValidCoordinate(lat2, lng2)) {
            return -1;
        }
        double earthRadius = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a =
                Math.sin(dLat / 2) * Math.sin(dLat / 2)
                        + Math.cos(Math.toRadians(lat1))
                                * Math.cos(Math.toRadians(lat2))
                                * Math.sin(dLng / 2)
                                * Math.sin(dLng / 2);
        return 2 * earthRadius * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /**
     * هل نُظهر تذكير «أنت قرب <مكان>» الآن داخل التطبيق؟ يشترط: مكان صالح، موقع حالي صالح ودقّته
     * معقولة (accuracyMeters <= 0 تعني غير معروفة فتُقبل)، داخل نصف القطر، وانقضاء فترة التهدئة.
     */
    public static boolean shouldRemindNow(
            SavedPlace place,
            double currentLatitude,
            double currentLongitude,
            double accuracyMeters,
            long nowMs,
            long cooldownMs) {
        if (place == null || !place.isValid() || nowMs <= 0) return false;
        if (!isValidCoordinate(currentLatitude, currentLongitude)) return false;
        // موقع بدقة أسوأ من نصف القطر نفسه لا يثبت القرب
        if (accuracyMeters > 0 && accuracyMeters > place.effectiveRadiusMeters()) {
            return false;
        }
        double distance =
                distanceMeters(place.latitude, place.longitude, currentLatitude, currentLongitude);
        if (distance < 0 || distance > place.effectiveRadiusMeters()) return false;
        long cooldown = cooldownMs > 0 ? cooldownMs : DEFAULT_COOLDOWN_MS;
        return place.lastRemindedAt <= 0 || nowMs - place.lastRemindedAt >= cooldown;
    }

    /** نص التذكير داخل التطبيق بصياغة صادقة عن حدوده. */
    public static String reminderTextAr(SavedPlace place) {
        return reminderText(place, "ar");
    }

    public static String reminderText(SavedPlace place, String lang) {
        String name = place == null || place.name == null ? "" : place.name.trim();
        return name.isEmpty()
                ? I18n.translate(lang, "أنت قرب مكان محفوظ — راجع مهامك المرتبطة به.")
                : String.format(
                        I18n.localeFor(lang),
                        I18n.translate(lang, "أنت قرب «%s» — راجع مهامك المرتبطة بهذا المكان."),
                        name);
    }
}
