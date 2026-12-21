package io.github.asaso.mahami;

/**
 * منطق نقي لنمط «عنوان مختصر + أيقونة معلومات ⓘ» (0.6.35): الشروح الطويلة لا تُعرض ممتدة في
 * الإعدادات والتركيز وبطاقات المهام، بل تبقى كاملة خلف أيقونة تفتح نافذة منبثقة. لا يُحذف أي شرح؛
 * يتغيّر موضع عرضه فقط.
 */
public final class InfoNoteLogic {
    private InfoNoteLogic() {}

    /** حدّ اعتبار النص شرحاً طويلاً يستحق الإخفاء خلف ⓘ. */
    public static final int LONG_NOTE_CHARS = 90;

    /** هل النص طويل بما يكفي لعرضه منبثقاً بدل ممتداً؟ */
    public static boolean isLongNote(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        if (trimmed.length() > LONG_NOTE_CHARS) return true;
        int lines = 1;
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) == '\n') lines++;
        }
        return lines >= 3 && trimmed.length() > 45;
    }

    /** عنوان آمن لنافذة الشرح: العنوان المعطى أو «شرح». */
    public static String dialogTitle(String titleAr) {
        if (titleAr == null || titleAr.trim().isEmpty()) return "شرح";
        return titleAr.trim();
    }
}
