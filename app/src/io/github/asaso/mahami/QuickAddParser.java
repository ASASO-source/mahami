package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * محلّل الإضافة السريعة بالعربية الفصحى والعامية (منطق خالص بلا أندرويد، قابل للاختبار على JVM).
 *
 * <p>يفهم أمثلة مثل: «اجتماع بكرة 5 مساءً أولوية عالية» «رياضة كل يوم 7 صباحاً» «اتصال بأحمد بعد
 * ساعة» «تسليم المشروع يوم الاثنين القادم الساعة ٩:٣٠ صباحاً تصنيف شغل» «فكرني أشتري حليب بكره
 * العصر» / «موعد سبعة إلا ربع المغرب» «اجتماع نهاية الأسبوع» / «دفع الإيجار آخر الشهر» / «رياضة كل
 * جمعة الصبح»
 *
 * <p>parse(text, now) يعيد مهمة جاهزة + قائمة «ما فُهم» للعرض + علم عدم تأكد (وقت بلا صباح/مساء،
 * وقت تقريبي كـ«العصر»، نهاية أسبوع غامضة…) حتى تعرض الواجهة معاينة قبل الحفظ. الأرقام العربية
 * المشرقية (٠١٢٣٤٥٦٧٨٩) والفارسية مدعومة.
 *
 * <p>قرارات موثقة للصيغ الغامضة (5.0): - «نهاية الأسبوع» = أقرب يوم جمعة (شاملاً اليوم إن كان
 * جمعة)، و«نهاية الأسبوع الجاي» = جمعة الأسبوع التالي (+7 فوق الأقرب). تُعلَّم غير مؤكدة لأن تعريف
 * عطلة نهاية الأسبوع يختلف بين البلدان. - «الأسبوع الجاي/القادم» = بعد 7 أيام من اليوم (نفس يوم
 * الأسبوع)، وتُعلَّم غير مؤكدة لاحتمال قصد بداية الأسبوع التالي. - «الشهر الجاي» = نفس اليوم من
 * الشهر التالي (مع قصّ آخر الشهر). - «أول/بداية الشهر» = أول الشهر التالي (أو اليوم إن كان اليوم
 * أوله)، و«آخر/نهاية الشهر» = آخر يوم في الشهر الحالي (أو التالي مع «الجاي»). - «كل جمعة» ونحوها:
 * النموذج الحالي لا يحمل حقل يوم أسبوع مستقلاً، لذا تُترجم إلى تكرار أسبوعي (weekly) يبدأ من أقرب
 * يوم مطابق (شاملاً اليوم)؛ وتقدّم التكرار الأسبوعي 7 أيام يحفظ يوم الأسبوع. - أوقات أجزاء اليوم
 * تقريبية وتُعلَّم غير مؤكدة: الصبح/الصباح 09:00، الظهر 12:00، بعد الظهر 13:00، آخر النهار 17:30،
 * العصر 16:00، المغرب 18:00، العشا 20:00، بعد العشا 20:30، الليلة 21:00، الفجر 05:00، بدري 07:00،
 * نص الليل 00:00. - «واحدة/اتنين/تلاتة/أربعة بالليل» تُفهم فجراً (01–04) لا عصراً، و«اتناشر بالليل»
 * = منتصف الليل 00:00.
 */
public final class QuickAddParser {

    private QuickAddParser() {}

    public static class Result {
        public Task task;

        /** ملخصات عربية لما استُخرج، مثل «التاريخ: غداً» و«أولوية عالية». */
        public final List<String> understood = new ArrayList<>();

        /** true عند غموض يستحق معاينة قبل الحفظ. */
        public boolean uncertain;

        /** سبب عدم التأكد بالعربية، أو null. */
        public String uncertainty;
    }

    // حدود كلمة عربية: لا حرف قبل/بعد (Java \b لا يكفي مع العربية افتراضياً)
    private static final String LB = "(?<![\\p{L}\\p{N}])";
    private static final String RB = "(?![\\p{L}\\p{N}])";

    private static final String NUM_WORDS =
            "اتناشر|تنعشر|حداشر|احداشر|حدعشر"
                    + "|واحدة|واحده|وحدة|وحده|واحد"
                    + "|اثنتين|اثنين|اتنين|اتنتين|تنتين|تنين"
                    + "|ثلاثة|تلاتة|تلاته|ثلاث|تلات"
                    + "|أربعة|اربعة|أربع|اربع"
                    + "|خمسة|خمسه|خمس|ستة|سته|ست|سبعة|سبعه|سبع"
                    + "|ثمانية|تمانية|تمانيه|ثماني|ثمان|تسعة|تسعه|تسع|عشرة|عشره|عشر";
    private static final String NUM = "(\\d+|" + NUM_WORDS + ")";

    // أسماء الأيام: بصيغة «ال» وبصيغة مجردة (بعد «يوم» أو «كل»)
    private static final String[] WEEKDAY_NAMES = {
        "السبت|سبت",
        "الأحد|الاحد|أحد|احد",
        "الاثنين|الإثنين|اثنين",
        "الثلاثاء|ثلاثاء",
        "الأربعاء|الاربعاء|أربعاء|اربعاء",
        "الخميس|خميس",
        "الجمعة|الجمعه|جمعة|جمعه"
    };
    private static final String[] WEEKDAY_LABELS = {
        "السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة"
    };
    private static final int[] WEEKDAY_DOW = {
        Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY,
        Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
        Calendar.FRIDAY
    };

    private static int numValue(String s) {
        if (s == null) return -1;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            // كلمة عددية عربية
        }
        switch (s) {
            case "واحد":
            case "واحدة":
            case "واحده":
            case "وحدة":
            case "وحده":
                return 1;
            case "اثنين":
            case "اثنتين":
            case "اتنين":
            case "اتنتين":
            case "تنتين":
            case "تنين":
                return 2;
            case "ثلاث":
            case "ثلاثة":
            case "تلات":
            case "تلاتة":
            case "تلاته":
                return 3;
            case "أربع":
            case "أربعة":
            case "اربع":
            case "اربعة":
                return 4;
            case "خمس":
            case "خمسة":
            case "خمسه":
                return 5;
            case "ست":
            case "ستة":
            case "سته":
                return 6;
            case "سبع":
            case "سبعة":
            case "سبعه":
                return 7;
            case "ثمان":
            case "ثماني":
            case "ثمانية":
            case "تمانية":
            case "تمانيه":
                return 8;
            case "تسع":
            case "تسعة":
            case "تسعه":
                return 9;
            case "عشر":
            case "عشرة":
            case "عشره":
                return 10;
            case "حداشر":
            case "احداشر":
            case "حدعشر":
                return 11;
            case "اتناشر":
            case "تنعشر":
                return 12;
            default:
                return -1;
        }
    }

    /** تحويل الأرقام المشرقية/الفارسية إلى لاتينية وتوحيد بعض العلامات. */
    static String normalizeDigits(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '٠' && c <= '٩') sb.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') sb.append((char) ('0' + (c - '۰')));
            else if (c == '٫' || c == '،') sb.append(c == '،' ? ' ' : '.');
            else sb.append(c);
        }
        return sb.toString();
    }

    /** حالة التحليل الجارية: النص المتبقي بعد اقتطاع ما فُهم. */
    private static class Work {
        String text;

        Work(String text) {
            this.text = text;
        }

        /** يبحث عن نمط؛ عند وجوده يقتطعه من النص ويعيد المطابقة، وإلا null. */
        Matcher take(String regex) {
            Matcher m = Pattern.compile(regex).matcher(text);
            if (!m.find()) return null;
            text = text.substring(0, m.start()) + " " + text.substring(m.end());
            return m;
        }
    }

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String tf(String lang, String template, Object... args) {
        String translated = tr(lang, template);
        try {
            return String.format(I18n.localeFor(lang), translated, args);
        } catch (Exception e) {
            return translated;
        }
    }

    public static Result parse(String rawText, long now) {
        return parse(rawText, now, "ar");
    }

    /** كما parse لكن تسميات المعاينة (understood/uncertainty) بلغة الواجهة. */
    public static Result parse(String rawText, long now, String lang) {
        Result result = new Result();
        Task task = new Task();
        task.title = "";
        task.notes = "";
        task.priority = 1;
        task.recurrence = RecurrenceLogic.NONE;
        task.recurrenceInterval = 1;
        task.category = "";
        task.tags = "";
        task.createdAt = now;
        task.updatedAt = now;
        result.task = task;

        String original = rawText == null ? "" : rawText.trim();
        Work w = new Work(normalizeDigits(original));

        Calendar nowCal = Calendar.getInstance();
        nowCal.setTimeInMillis(now);

        Calendar explicitDate = null; // تاريخ استحقاق صريح (منتصف الليل)
        String dateLabel = null;
        long offsetMs = 0; // «بعد ساعة» ونحوها
        String offsetLabel = null;
        int timeHour = -1; // وقت يوم صريح أو تقريبي
        int timeMinute = 0;
        boolean timeUncertain = false;
        boolean bareTime = false;
        boolean approxPartOfDay = false;
        String partLabel = null;
        int rawHour12 = -1; // ساعة 1-12 بلا صباح/مساء (للحسم لاحقاً)
        int pendingPartHour = -1; // وقت ضمني من «الليلة» إن لم يوجد وقت صريح
        int pendingPartMinute = 0;
        List<String> uncertaintyReasons = new ArrayList<>();

        // ---------- 1) التكرار (قبل «كل يوم» حتى لا يُلتهم كتاريخ) ----------
        Matcher m;
        if ((m = w.take(LB + "كل\\s+" + NUM + "\\s*(?:أيام|ايام|يوم)" + RB)) != null) {
            int n = Math.max(1, numValue(m.group(1)));
            task.recurrence = RecurrenceLogic.EVERY_N;
            task.recurrenceInterval = n;
            result.understood.add(
                    tf(lang, "تكرار: %s", RecurrenceLogic.label(task.recurrence, n, lang)));
        } else if (w.take(LB + "كل\\s+يومين" + RB) != null) {
            task.recurrence = RecurrenceLogic.EVERY_N;
            task.recurrenceInterval = 2;
            result.understood.add(
                    tf(lang, "تكرار: %s", RecurrenceLogic.label(task.recurrence, 2, lang)));
        } else if ((m = takeEveryWeekday(w)) != null) {
            // «كل جمعة» / «كل يوم سبت»: أسبوعي يبدأ من أقرب يوم مطابق
            int idx = weekdayIndexOf(m.group(1));
            task.recurrence = RecurrenceLogic.WEEKLY;
            explicitDate = nearestWeekday(nowCal, WEEKDAY_DOW[idx]);
            dateLabel = tf(lang, "كل %s", tr(lang, WEEKDAY_LABELS[idx]));
            result.understood.add(
                    tf(
                            lang,
                            "تكرار: أسبوعياً كل %s (أول مرة %s)",
                            tr(lang, WEEKDAY_LABELS[idx]),
                            RecurrenceLogic.formatDate(explicitDate)));
            if ("أحد".equals(m.group(1)) || "احد".equals(m.group(1))) {
                uncertaintyReasons.add(tr(lang, "«كل أحد» فُسّرت كل يوم أحد — تحقق"));
            }
        } else if (w.take(LB + "(?:كل\\s+يوم|يومياً|يوميا|يومي)" + RB) != null) {
            task.recurrence = RecurrenceLogic.DAILY;
            result.understood.add(tf(lang, "تكرار: %s", tr(lang, "يومياً")));
        } else if (w.take(LB + "كل\\s+(?:أسبوعين|اسبوعين)" + RB) != null) {
            // لا حقل فترة للأسبوعي، فكل 14 يوماً مكافئ تماماً
            task.recurrence = RecurrenceLogic.EVERY_N;
            task.recurrenceInterval = 14;
            result.understood.add(tf(lang, "تكرار: %s", tr(lang, "كل أسبوعين")));
        } else if (w.take(LB + "(?:كل\\s+أسبوع|كل\\s+اسبوع|أسبوعياً|اسبوعياً|أسبوعي|اسبوعي)" + RB)
                != null) {
            task.recurrence = RecurrenceLogic.WEEKLY;
            result.understood.add(tf(lang, "تكرار: %s", tr(lang, "أسبوعياً")));
        } else if (w.take(LB + "(?:كل\\s+شهر|شهرياً|شهريا|شهري)" + RB) != null) {
            task.recurrence = RecurrenceLogic.MONTHLY;
            result.understood.add(tf(lang, "تكرار: %s", tr(lang, "شهرياً")));
        }

        // ---------- 2) إزاحة نسبية: بعد/كمان ساعة/يوم/أسبوع… ----------
        String after = "(?:بعد|كمان)";
        if (w.take(LB + after + "\\s+(?:نصف|نص)\\s+ساعة" + RB) != null) {
            offsetMs = 30L * 60000L;
            offsetLabel = tr(lang, "بعد نصف ساعة");
        } else if (w.take(LB + after + "\\s+ربع\\s+ساعة" + RB) != null) {
            offsetMs = 15L * 60000L;
            offsetLabel = tr(lang, "بعد ربع ساعة");
        } else if (w.take(LB + after + "\\s+ساعة\\s+و(?:نصف|نص)" + RB) != null) {
            offsetMs = 90L * 60000L;
            offsetLabel = tr(lang, "بعد ساعة ونصف");
        } else if (w.take(LB + after + "\\s+ساعتين" + RB) != null) {
            offsetMs = 2L * 3600000L;
            offsetLabel = tr(lang, "بعد ساعتين");
        } else if (w.take(LB + after + "\\s+ساعة" + RB) != null) {
            offsetMs = 3600000L;
            offsetLabel = tr(lang, "بعد ساعة");
        } else if ((m = w.take(LB + after + "\\s+" + NUM + "\\s*(?:ساعات|ساعة)" + RB)) != null) {
            int n = numValue(m.group(1));
            if (n > 0) {
                offsetMs = n * 3600000L;
                offsetLabel = tf(lang, "بعد %s ساعة", n);
            }
        } else if ((m = w.take(LB + after + "\\s+" + NUM + "\\s*(?:دقائق|دقايق|دقيقة|دقيقه)" + RB))
                != null) {
            int n = numValue(m.group(1));
            if (n > 0) {
                offsetMs = n * 60000L;
                offsetLabel = tf(lang, "بعد %s دقيقة", n);
            }
        } else if (explicitDate == null && w.take(LB + after + "\\s+يومين" + RB) != null) {
            explicitDate = dayOffset(nowCal, 2);
            dateLabel = tr(lang, "بعد يومين");
        } else if (explicitDate == null
                && (m = w.take(LB + after + "\\s+" + NUM + "\\s*(?:أيام|ايام|يوم)" + RB)) != null) {
            int n = numValue(m.group(1));
            if (n > 0) {
                explicitDate = dayOffset(nowCal, n);
                dateLabel = tf(lang, "بعد %s أيام", n);
            }
        } else if (explicitDate == null
                && w.take(LB + after + "\\s+(?:أسبوعين|اسبوعين)" + RB) != null) {
            explicitDate = dayOffset(nowCal, 14);
            dateLabel = tr(lang, "بعد أسبوعين");
        } else if (explicitDate == null
                && w.take(LB + after + "\\s+(?:أسبوع|اسبوع)" + RB) != null) {
            explicitDate = dayOffset(nowCal, 7);
            dateLabel = tr(lang, "بعد أسبوع");
        } else if (explicitDate == null && w.take(LB + after + "\\s+شهرين" + RB) != null) {
            explicitDate = addMonths(nowCal, 2);
            dateLabel = tr(lang, "بعد شهرين");
        } else if (explicitDate == null && w.take(LB + after + "\\s+شهر" + RB) != null) {
            explicitDate = addMonths(nowCal, 1);
            dateLabel = tr(lang, "بعد شهر");
        } else if (explicitDate == null && w.take(LB + after + "\\s+يوم" + RB) != null) {
            explicitDate = dayOffset(nowCal, 1);
            dateLabel = tr(lang, "بعد يوم");
        }

        // ---------- 3) تواريخ نسبية وعامية وأسماء أيام ----------
        if (explicitDate == null && offsetMs == 0) {
            String nextSuffix =
                    "(\\s+(?:الجاي|الجاية|القادم|القادمة|القادمه"
                            + "|المقبل|المقبلة|اللي\\s+جاي|اللي\\s+جاية))?";
            if (w.take(
                            LB
                                    + "(?:بعد\\s+بكرة|بعد\\s+بكرا|بعد\\s+بكره"
                                    + "|بعد\\s+غداً|بعد\\s+غدا|بعد\\s+غد)"
                                    + RB)
                    != null) {
                explicitDate = dayOffset(nowCal, 2);
                dateLabel = tr(lang, "بعد غد");
            } else if ((m =
                                    w.take(
                                            LB
                                                    + "(?:نهاية|آخر|اخر)\\s+(?:الأسبوع|الاسبوع)"
                                                    + nextSuffix
                                                    + RB))
                            != null
                    || (m = w.take(LB + "(?:الويكند|الويك\\s+إند|الويك\\s+اند)" + nextSuffix + RB))
                            != null) {
                // نهاية الأسبوع = أقرب جمعة (قرار موثق في ترويسة الملف)
                explicitDate = nearestWeekday(nowCal, Calendar.FRIDAY);
                if (m.group(1) != null) explicitDate.add(Calendar.DAY_OF_MONTH, 7);
                dateLabel = tr(lang, "نهاية الأسبوع (الجمعة)");
                uncertaintyReasons.add(tr(lang, "نهاية الأسبوع فُسّرت أقرب جمعة — تحقق"));
            } else if ((m = w.take(LB + "(?:أول|اول|بداية|بدايه)\\s+الشهر" + nextSuffix + RB))
                    != null) {
                boolean next = m.group(1) != null;
                explicitDate = firstOfMonth(nowCal, next);
                dateLabel = tr(lang, "أول الشهر");
            } else if ((m = w.take(LB + "(?:آخر|اخر|نهاية|نهايه)\\s+الشهر" + nextSuffix + RB))
                    != null) {
                boolean next = m.group(1) != null;
                explicitDate = lastOfMonth(nowCal, next ? 1 : 0);
                dateLabel = tr(lang, "آخر الشهر");
            } else if (w.take(
                            LB
                                    + "(?:الأسبوع|الاسبوع)\\s+"
                                    + "(?:الجاي|القادم|المقبل|اللي\\s+جاي)"
                                    + RB)
                    != null) {
                explicitDate = dayOffset(nowCal, 7);
                dateLabel = tr(lang, "الأسبوع الجاي");
                uncertaintyReasons.add(
                        tr(lang, "الأسبوع الجاي فُسّر بعد 7 أيام — تحقق إن قصدت بداية الأسبوع"));
            } else if (w.take(LB + "الشهر\\s+" + "(?:الجاي|القادم|المقبل|اللي\\s+جاي)" + RB)
                    != null) {
                explicitDate = addMonths(nowCal, 1);
                dateLabel = tr(lang, "الشهر الجاي");
            } else if (w.take(
                            LB
                                    + "(?:السنة|السنه)\\s+"
                                    + "(?:الجاية|الجايه|القادمة|القادمه|المقبلة)"
                                    + RB)
                    != null) {
                explicitDate = addMonths(nowCal, 12);
                dateLabel = tr(lang, "السنة الجاية");
            } else if (w.take(LB + "(?:الليلة|الليله)" + RB) != null) {
                explicitDate = dayOffset(nowCal, 0);
                dateLabel = tr(lang, "الليلة");
                pendingPartHour = 21;
                pendingPartMinute = 0;
            } else if (w.take(LB + "(?:بكرة|بكرا|بكره|غداً|غدا|الغد|غدوة|غدوه)" + RB) != null) {
                explicitDate = dayOffset(nowCal, 1);
                dateLabel = tr(lang, "غداً");
            } else if (w.take(LB + "(?:اليوم|النهارده|النهاردة|النهار\\s+دا)" + RB) != null) {
                explicitDate = dayOffset(nowCal, 0);
                dateLabel = tr(lang, "اليوم");
            } else {
                // أسماء الأيام: «يوم الاثنين» / «الجمعة القادمة» / «السبت الجاي»
                for (int i = 0; i < WEEKDAY_NAMES.length && explicitDate == null; i++) {
                    Matcher wm =
                            w.take(
                                    LB
                                            + "(?:يوم\\s+)?(?:"
                                            + WEEKDAY_NAMES[i]
                                            + ")"
                                            + "(\\s+(?:القادم|القادمة|القادمه|المقبل|المقبلة"
                                            + "|الجاي|الجاية|الجايه|اللي\\s+جاي|اللي\\s+جاية))?"
                                            + RB);
                    if (wm != null) {
                        boolean next = wm.group(1) != null;
                        int todayDow = nowCal.get(Calendar.DAY_OF_WEEK);
                        int delta = (WEEKDAY_DOW[i] - todayDow + 7) % 7;
                        if (delta == 0 && next) delta = 7;
                        explicitDate = dayOffset(nowCal, delta);
                        dateLabel =
                                next
                                        ? tf(lang, "%s القادم", tr(lang, WEEKDAY_LABELS[i]))
                                        : tr(lang, WEEKDAY_LABELS[i]);
                    }
                }
            }
        }

        // ---------- 4) الوقت الصريح ----------
        // «الساعة 5 مساءً» / «الساعة خمسة ونص» / «سبعة إلا ربع المغرب» /
        // «5:30 مساءً» / «17:30» / «على خمسة وربع»
        String meridiem =
                "(صباحاً|صباحا|الصباح|الصبح|صباح"
                        + "|مساءً|مساءا|المساء|المسا|مساء"
                        + "|ظهراً|ظهرا|الظهر|الضهر|ظهر"
                        + "|عصراً|عصرا|العصر|عصر"
                        + "|المغرب|مغرباً|مغربا"
                        + "|بالليل|الليل|ليلاً|ليلا|ليل"
                        + "|فجراً|فجرا|الفجر|فجر)";
        String hourPat = "(\\d{1,2}|" + NUM_WORDS + ")";
        // مجموعة الدقائق كلها في قوس واحد: :MM أو و<كسر> أو إلا <كسر>
        String minutePat =
                "((?::\\d{2})"
                        + "|(?:\\s+و\\s*(?:نصف|النصف|نص|ربع|تلت|ثلث|خمسة|خمسه|عشرة|عشره))"
                        + "|(?:\\s+(?:إلا|الا)\\s+(?:ربع|تلت|ثلث|خمسة|خمسه|عشرة|عشره)))?";
        Matcher tm =
                w.take(
                        LB
                                + "(?:(?:على|في)\\s+)?(?:الساعة|الساعه)\\s+"
                                + hourPat
                                + minutePat
                                + "(?:\\s+"
                                + meridiem
                                + ")?"
                                + RB);
        if (tm == null) {
            // ساعة مجردة مع كسر دقائق عامي: «خمسة ونص» / «سبعة إلا ربع»
            tm =
                    w.take(
                            LB
                                    + "(?:على\\s+)?"
                                    + hourPat
                                    + "((?::\\d{2})"
                                    + "|(?:\\s+و\\s*(?:نصف|النصف|نص|ربع|تلت|ثلث|خمسة|خمسه|عشرة|عشره))"
                                    + "|(?:\\s+(?:إلا|الا)\\s+(?:ربع|تلت|ثلث|خمسة|خمسه|عشرة|عشره)))"
                                    + "(?:\\s+"
                                    + meridiem
                                    + ")?"
                                    + RB);
        }
        if (tm == null) {
            tm = w.take(LB + hourPat + minutePat + "\\s+" + meridiem + RB);
        }
        if (tm == null) {
            // وقت رقمي مجرد بصيغة H:MM
            tm = w.take(LB + "(\\d{1,2}):(\\d{2})" + RB);
            bareTime = tm != null;
            if (tm != null) {
                int h = Integer.parseInt(tm.group(1));
                int min = Integer.parseInt(tm.group(2));
                if (h <= 23 && min <= 59) {
                    timeHour = h;
                    timeMinute = min;
                    timeUncertain = h >= 1 && h <= 12;
                    if (timeUncertain) rawHour12 = h;
                } else {
                    tm = null;
                    bareTime = false;
                }
            }
        }
        if (tm != null && timeHour < 0) {
            int h = numValue(tm.group(1));
            String minutePhrase = tm.group(2);
            String mer = tm.groupCount() >= 3 ? tm.group(3) : null;
            int min = 0;
            boolean was24 = h > 12;
            if (minutePhrase != null) {
                String mp = minutePhrase.trim();
                if (mp.startsWith(":")) {
                    min = Integer.parseInt(mp.substring(1));
                } else if (mp.startsWith("إلا") || mp.startsWith("الا")) {
                    int delta = fractionMinutes(mp);
                    min = 60 - delta;
                    h = h - 1;
                    if (h == 0) h = 12; // واحدة إلا ربع = 12:45
                    else if (h < 0) h = 23;
                } else {
                    min = fractionMinutes(mp);
                }
            }
            if (h >= 0 && h <= 23 && min <= 59) {
                if (mer != null && h >= 1 && h <= 12 && !was24) {
                    timeHour = applyMeridiem(h, mer);
                } else if (mer != null || was24 || h == 0) {
                    timeHour = h; // ساعة 24: نثق بالرقم
                } else if (h >= 1 && h <= 12) {
                    // غامض: نخمّن أقرب وقوع قادم ونعلّم عدم التأكد
                    rawHour12 = h;
                    timeHour = guessHour(h, nowCal, explicitDate);
                    timeUncertain = true;
                }
                timeMinute = min;
            } else {
                uncertaintyReasons.add(tr(lang, "وقت غير صالح في النص — تحقق من الموعد"));
            }
        }

        // ---------- 4ب) جزء اليوم: العصر/المغرب/بعد العشا/الصبح… ----------
        if (offsetMs == 0) {
            PartOfDay part = takePartOfDay(w);
            if (part != null) {
                partLabel = tr(lang, part.label);
                if (timeHour < 0) {
                    timeHour = part.hour;
                    timeMinute = part.minute;
                    timeUncertain = true;
                    approxPartOfDay = true;
                } else if (rawHour12 > 0) {
                    // «بكره العصر الساعة خمسة»: جزء اليوم يحسم صباح/مساء
                    timeHour = applyMeridiem(rawHour12, part.meridiemKey);
                    rawHour12 = -1;
                    timeUncertain = false;
                }
                // وإلا فهو زائد بعد وقت محسوم، واقتطاعه ينظّف العنوان
            } else if (timeHour < 0 && pendingPartHour >= 0) {
                timeHour = pendingPartHour;
                timeMinute = pendingPartMinute;
                timeUncertain = true;
                approxPartOfDay = true;
                partLabel = tr(lang, "الليلة");
            } else if (rawHour12 > 0 && pendingPartHour >= 0) {
                // «الليلة الساعة تسعة»: الليلة تحسم صباح/مساء
                timeHour = applyMeridiem(rawHour12, "ليل");
                rawHour12 = -1;
                timeUncertain = false;
            }
        }

        // ---------- 5) الأولوية ----------
        if (w.take(LB + "(?:مش|مو|غير)\\s+(?:مهم|مستعجل|مستعجلة|ضروري|عاجل)" + RB) != null) {
            task.priority = 0;
            result.understood.add(tr(lang, "أولوية منخفضة"));
        } else if (w.take(LB + "(?:أولوية|اولويه|أولويه)\\s+عالية" + "(?:\\s+(?:جداً|جدا))?" + RB)
                        != null
                || w.take(LB + "عالية\\s+(?:الأولوية|الاولويه)" + RB) != null
                || w.take(
                                LB
                                        + "(?:مهم|ضروري|عاجل|مستعجل|مستعجلة)"
                                        + "(?:\\s+(?:جداً|جدا|أوي|اوي|كتير|كثير|خالص))?"
                                        + RB)
                        != null
                || w.take(LB + "أهم\\s+(?:حاجة|حاجه|شيء|شي)" + RB) != null
                || w.take(LB + "(?:فوراً|فورا|بأسرع\\s+وقت)" + RB) != null) {
            task.priority = 2;
            result.understood.add(tr(lang, "أولوية عالية"));
        } else if (w.take(LB + "(?:أولوية|اولويه|أولويه)\\s+متوسطة" + RB) != null
                || w.take(LB + "متوسطة\\s+(?:الأولوية|الاولويه)" + RB) != null) {
            task.priority = 1;
            result.understood.add(tr(lang, "أولوية متوسطة"));
        } else if (w.take(LB + "(?:أولوية|اولويه|أولويه)\\s+منخفضة" + RB) != null
                || w.take(LB + "منخفضة\\s+(?:الأولوية|الاولويه)" + RB) != null) {
            task.priority = 0;
            result.understood.add(tr(lang, "أولوية منخفضة"));
        }

        // ---------- 6) التصنيف بصيغة واضحة + الوسوم ----------
        String[] categories = {"شغل", "دراسة", "شخصي", "صحة"};
        for (String cat : categories) {
            if (w.take(LB + "(?:تصنيف|قسم)\\s*[:：]?\\s*" + cat + RB) != null
                    || w.take("#\\s*" + cat + RB) != null) {
                task.category = cat;
                result.understood.add(tf(lang, "تصنيف: %s", tr(lang, cat)));
                break;
            }
        }
        // وسوم #كلمة المتبقية
        List<String> tags = new ArrayList<>();
        Matcher tagMatcher = Pattern.compile("#([\\p{L}\\p{N}_-]+)").matcher(w.text);
        StringBuffer cleaned = new StringBuffer();
        while (tagMatcher.find()) {
            tags.add(tagMatcher.group(1));
            tagMatcher.appendReplacement(cleaned, " ");
        }
        tagMatcher.appendTail(cleaned);
        if (!tags.isEmpty()) {
            w.text = cleaned.toString();
            StringBuilder sb = new StringBuilder();
            for (String tag : tags) {
                if (sb.length() > 0) sb.append(' ');
                sb.append('#').append(tag);
            }
            task.tags = sb.toString();
            result.understood.add(tf(lang, "وسوم: %s", task.tags));
        }

        // ---------- 7) تركيب التاريخ/التذكير ----------
        if (offsetMs > 0) {
            task.reminderAt = now + offsetMs;
            task.dueDate = RecurrenceLogic.formatDate(calOf(task.reminderAt));
            result.understood.add(
                    0, tf(lang, "تذكير %s (%s)", offsetLabel, timeLabel(task.reminderAt)));
        } else if (timeHour >= 0) {
            Calendar when =
                    explicitDate != null ? (Calendar) explicitDate.clone() : dayOffset(nowCal, 0);
            when.set(Calendar.HOUR_OF_DAY, timeHour);
            when.set(Calendar.MINUTE, timeMinute);
            when.set(Calendar.SECOND, 0);
            when.set(Calendar.MILLISECOND, 0);
            if (explicitDate == null && when.getTimeInMillis() <= now) {
                when.add(Calendar.DAY_OF_MONTH, 1);
                if (dateLabel == null) dateLabel = tr(lang, "غداً");
            }
            task.reminderAt = when.getTimeInMillis();
            task.dueDate = RecurrenceLogic.formatDate(when);
            String label =
                    (dateLabel != null
                                    ? dateLabel + " "
                                    : (partLabel != null ? partLabel + " " : ""))
                            + String.format(Locale.US, "%02d:%02d", timeHour, timeMinute)
                            + (approxPartOfDay ? " " + tr(lang, "تقريباً") : "");
            result.understood.add(0, tf(lang, "الموعد: %s", label));
        } else if (explicitDate != null) {
            task.dueDate = RecurrenceLogic.formatDate(explicitDate);
            result.understood.add(0, tf(lang, "التاريخ: %s (%s)", dateLabel, task.dueDate));
        }
        if (task.isRecurring() && task.dueDate == null) {
            // مهمة متكررة بلا تاريخ تبدأ اليوم حتى تتولد النسخة التالية عند الإكمال
            task.dueDate = RecurrenceLogic.formatDate(dayOffset(nowCal, 0));
        }

        // ---------- 8) العنوان النظيف ----------
        stripReminderVerbs(w);
        String title = cleanTitle(w.text);
        if (title.isEmpty()) {
            title = normalizeDigits(original);
            uncertaintyReasons.add(0, tr(lang, "لم يتبقَّ عنوان واضح بعد استخراج التفاصيل"));
        }
        task.title = title;

        if (timeUncertain) {
            uncertaintyReasons.add(
                    tr(
                            lang,
                            bareTime
                                    ? "وقت بلا صباح/مساء — تحقق من الموعد"
                                    : approxPartOfDay
                                            ? "الوقت تقريبي من جزء اليوم — تحقق من الموعد"
                                            : "الوقت بلا صباح/مساء — تحقق من الموعد"));
        }
        if (!uncertaintyReasons.isEmpty()) {
            result.uncertain = true;
            StringBuilder sb = new StringBuilder();
            for (String reason : uncertaintyReasons) {
                if (sb.length() > 0) sb.append(I18n.isRtlLanguage(lang) ? "؛ " : "; ");
                sb.append(reason);
            }
            result.uncertainty = sb.toString();
        }
        return result;
    }

    /** «كل جمعة» / «كل يوم سبت» — يعيد المطابقة ومجموعتها 1 اسم اليوم. */
    private static Matcher takeEveryWeekday(Work w) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < WEEKDAY_NAMES.length; i++) {
            if (i > 0) names.append('|');
            names.append(WEEKDAY_NAMES[i]);
        }
        return w.take(LB + "كل\\s+(?:يوم\\s+)?(" + names + ")" + RB);
    }

    private static int weekdayIndexOf(String name) {
        if (name.contains("سبت")) return 0;
        if (name.contains("أحد") || name.contains("احد")) return 1;
        if (name.contains("اثنين")) return 2;
        if (name.contains("ثلاثاء")) return 3;
        if (name.contains("أربعاء") || name.contains("اربعاء")) return 4;
        if (name.contains("خميس")) return 5;
        return 6; // جمعة
    }

    /** دقائق كسر عامي: ربع 15، تلت/ثلث 20، نص/نصف 30، خمسة 5، عشرة 10. */
    private static int fractionMinutes(String phrase) {
        if (phrase.contains("ربع")) return 15;
        if (phrase.contains("تلت") || phrase.contains("ثلث")) return 20;
        if (phrase.contains("نصف") || phrase.contains("نص")) return 30;
        if (phrase.contains("عشر")) return 10;
        if (phrase.contains("خمس")) return 5;
        return 0;
    }

    /** جزء يوم تقريبي: ساعة/دقيقة + مفتاح صباح/مساء لحسم ساعة صريحة. */
    private static class PartOfDay {
        final int hour;
        final int minute;
        final String label;
        final String meridiemKey;

        PartOfDay(int hour, int minute, String label, String meridiemKey) {
            this.hour = hour;
            this.minute = minute;
            this.label = label;
            this.meridiemKey = meridiemKey;
        }
    }

    private static PartOfDay takePartOfDay(Work w) {
        // الترتيب: الأطول/الأخص أولاً حتى لا يلتهم «العشا» من «بعد العشا»
        Object[][] table = {
            {"بعد\\s+(?:العشا|العشاء)", 20, 30, "بعد العشا", "ليل"},
            {"قبل\\s+(?:العشا|العشاء)", 19, 30, "قبل العشا", "مساء"},
            {"بعد\\s+المغرب", 18, 30, "بعد المغرب", "مساء"},
            {"قبل\\s+المغرب", 17, 30, "قبل المغرب", "مساء"},
            {"بعد\\s+العصر", 16, 30, "بعد العصر", "مساء"},
            {"بعد\\s+(?:الظهر|الضهر)", 13, 0, "بعد الظهر", "مساء"},
            {"قبل\\s+(?:الظهر|الضهر)", 11, 0, "قبل الظهر", "صباح"},
            {"(?:آخر|اخر)\\s+(?:النهار|اليوم)", 17, 30, "آخر النهار", "مساء"},
            {"(?:أول|اول)\\s+النهار", 9, 0, "أول النهار", "صباح"},
            {"(?:الصبح|الصباح)\\s+بدري|بدري\\s+(?:الصبح|الصباح)", 7, 0, "الصبح بدري", "صباح"},
            {"بعد\\s+الفجر", 6, 0, "بعد الفجر", "فجر"},
            {"(?:نص|منتصف)\\s+الليل", 0, 0, "نص الليل", "ليل"},
            {"الليلة|الليله", 21, 0, "الليلة", "ليل"},
            {"العصر|عصراً|عصرا", 16, 0, "العصر", "مساء"},
            {"المغرب", 18, 0, "المغرب", "مساء"},
            {"العشا|العشاء", 20, 0, "العشا", "ليل"},
            {"الظهر|الضهر|ظهراً|ظهرا", 12, 0, "الظهر", "ظهر"},
            {"الصبح|الصباح|صباحاً|صباحا", 9, 0, "الصبح", "صباح"},
            {"المسا|المساء|مساءً|مساءا", 18, 0, "المسا", "مساء"},
            {"بالليل|الليل|ليلاً|ليلا", 21, 0, "الليل", "ليل"},
            {"الفجر|فجراً|فجرا", 5, 0, "الفجر", "فجر"},
            {"بدري", 7, 0, "بدري", "صباح"},
        };
        for (Object[] row : table) {
            if (w.take(LB + "(?:" + row[0] + ")" + RB) != null) {
                return new PartOfDay(
                        (Integer) row[1], (Integer) row[2], (String) row[3], (String) row[4]);
            }
        }
        return null;
    }

    /**
     * حذف أفعال التذكير العامية أينما وقعت بعد استخراج التفاصيل: ذكرني/فكرني/نبهني/ما
     * تنساش/متنساش/لا تنسى + رابط اختياري (بـ/ب ملتصقة/أن/إني). لا يحذف باء «بكره» إن بقيت في النص.
     */
    private static void stripReminderVerbs(Work w) {
        String verb =
                "(?:ذكّرني|ذكرني|ذكّريني|ذكريني|فكّرني|فكرني"
                        + "|نبّهني|نبهني|ما\\s+تنساش|متنساش|ما\\s+تنسى|لا\\s+تنسى"
                        + "|اوعى\\s+تنسى|إياك\\s+تنسى)";
        // رابط ملتصق (بشراء) أو منفصل (أن/إني/ب) أو لا رابط
        String connector =
                "(?:\\s*بـ"
                        + "|\\s*ب(?!(?:كرة|كرا|كره))(?=[\\p{L}])"
                        + "|\\s+(?:أن|ان|إني|اني|إنّي|ب)(?![\\p{L}\\p{N}])"
                        + "|(?![\\p{L}\\p{N}]))";
        for (int i = 0; i < 3; i++) {
            if (w.take(LB + verb + connector) == null) break;
        }
    }

    private static Calendar calOf(long epochMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        return cal;
    }

    private static Calendar dayOffset(Calendar nowCal, int days) {
        Calendar cal = (Calendar) nowCal.clone();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, days);
        return cal;
    }

    /** أقرب يوم أسبوع مطابق شاملاً اليوم (منتصف الليل). */
    private static Calendar nearestWeekday(Calendar nowCal, int dow) {
        int delta = (dow - nowCal.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        return dayOffset(nowCal, delta);
    }

    /** أول الشهر التالي، أو اليوم إن كان اليوم أوله ولم يُطلب «الجاي». */
    private static Calendar firstOfMonth(Calendar nowCal, boolean next) {
        Calendar cal = dayOffset(nowCal, 0);
        if (next || cal.get(Calendar.DAY_OF_MONTH) != 1) {
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.add(Calendar.MONTH, 1);
        }
        return cal;
    }

    /** آخر يوم في الشهر الحالي (monthsAhead=0) أو التالي (1). */
    private static Calendar lastOfMonth(Calendar nowCal, int monthsAhead) {
        Calendar cal = dayOffset(nowCal, 0);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.add(Calendar.MONTH, monthsAhead);
        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
        return cal;
    }

    /** إضافة أشهر مع قصّ اليوم لآخر الشهر عند الحاجة (31 يناير + شهر = 28 فبراير). */
    private static Calendar addMonths(Calendar nowCal, int months) {
        Calendar cal = dayOffset(nowCal, 0);
        cal.add(Calendar.MONTH, months);
        return cal;
    }

    private static int applyMeridiem(int hour12, String meridiem) {
        if (meridiem.contains("صباح") || meridiem.contains("صبح") || meridiem.contains("فجر")) {
            return hour12 == 12 ? 0 : hour12;
        }
        if (meridiem.contains("ظهر") || meridiem.contains("ضهر")) {
            return hour12 == 12 ? 12 : hour12 + 12;
        }
        if (meridiem.contains("ليل")) {
            // اتناشر بالليل = منتصف الليل، وواحدة–أربعة بالليل فجراً
            if (hour12 == 12) return 0;
            if (hour12 <= 4) return hour12;
            return hour12 + 12;
        }
        // مساء/المسا/عصر/مغرب
        return hour12 == 12 ? 12 : hour12 + 12;
    }

    /**
     * تخمين ساعة 1-12 بلا صباح/مساء: أقرب وقوع قادم اليوم، أو مساءً إن كان التاريخ صريحاً في يوم
     * آخر (الغالب في الاستعمال).
     */
    private static int guessHour(int hour12, Calendar nowCal, Calendar explicitDate) {
        if (explicitDate != null) {
            Calendar today = dayOffset(nowCal, 0);
            if (explicitDate.getTimeInMillis() != today.getTimeInMillis()) {
                return hour12 == 12 ? 12 : hour12 + 12;
            }
        }
        int nowHour = nowCal.get(Calendar.HOUR_OF_DAY);
        int am = hour12 == 12 ? 0 : hour12;
        int pm = hour12 == 12 ? 12 : hour12 + 12;
        if (am > nowHour) return am;
        if (pm > nowHour) return pm;
        return am; // كلاهما مضى: سيُرحَّل لليوم التالي في التركيب
    }

    private static String timeLabel(long epochMs) {
        Calendar cal = calOf(epochMs);
        return String.format(
                Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
    }

    /** تنظيف العنوان: فواصل زائدة وكلمات ربط يتيمة في الأطراف وبادئات أمر. */
    static String cleanTitle(String text) {
        String t = text == null ? "" : text;
        t = t.replaceAll("[\\s]+", " ").trim();
        // بادئات أمر شائعة: «ذكرني بـ…» / «فكرني…» / «أضف/ضيف مهمة …»
        t =
                t.replaceFirst(
                        "^(?:ذكّرني|ذكرني|ذكّريني|ذكريني|فكّرني|فكرني"
                                + "|نبّهني|نبهني|ما\\s+تنساش|متنساش|لا\\s+تنسى)"
                                + "\\s*(?:بـ|ب|أن|ان|إني|اني)?\\s*",
                        "");
        t = t.replaceFirst("^(?:أضف|اضف|ضيف|سجّل|سجل)\\s+(?:مهمة\\s+)?", "");
        // علامات ترقيم وفواصل في الأطراف
        t = t.replaceAll("^[\\s\\-–—:：،,؛;.]+", "");
        t = t.replaceAll("[\\s\\-–—:：،,؛;.]+$", "");
        // كلمات ربط يتيمة في النهاية بعد اقتطاع التفاصيل (في/يوم/الساعة…)
        boolean changed = true;
        while (changed) {
            changed = false;
            String stripped =
                    t.replaceAll(
                            "\\s+(?:في|على|يوم|الساعة|الساعه|عند|قبل|بعد|تصنيف|أولوية|اولويه)$",
                            "");
            if (!stripped.equals(t)) {
                t = stripped.trim();
                changed = true;
            }
        }
        t = t.replaceAll("^[\\s\\-–—:：،,؛;.]+", "");
        t = t.replaceAll("[\\s\\-–—:：،,؛;.]+$", "");
        return t.trim();
    }
}
