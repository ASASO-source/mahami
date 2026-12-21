package io.github.asaso.mahami;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ثبات التمرير الشامل (6.12-beta): لا قفز ولا اهتزاز عند لمس زر/مفتاح/منزلق/اختيار في أي شاشة.
 *
 * <p>السبب الجذري الذي عولج: كانت الشاشات تعيد بناء نفسها بـ setContentView(buildUi()) عند كل
 * تفاعل، فيولد ScrollView جديد عند الموضع صفر، وتُستبدل الخلفية، وينتقل التركيز لأول عنصر فيمرّر
 * النظام إليه — فيعود العرض للأعلى مهتزاً. النمط هنا:
 *
 * <p>1) هيكل الشاشة (الجذر + ScrollView + العمود + القائمة السفلية) يُبنى مرة واحدة ولا يُستبدل؛
 * التحديث يعيد ملء العمود في مكانه فقط (أو يحدّث العنصر نفسه حيث يكفي). 2) قبل أي إعادة ملء يلتقط
 * {@link Keeper} موضع التمرير و«مرساة» أعلى الشاشة: أول عنصر مباشر ظاهر جزئياً في العمود وإزاحة
 * التمرير داخله، ومواضع الصفوف الأفقية. 3) بعد إعادة الملء والتخطيط (قبل الرسم، OnPreDraw) يُعاد
 * التمرير بحيث تعود المرساة نفسها لموضعها البصري تماماً، مع تعويض أي نمو/انكماش فوقها وتدرّج
 * الإزاحة داخلها إن تغيّر ارتفاعها (خط/كثافة). فلا يتحرك ما تحت إصبع المستخدم ولا ما حوله. 4)
 * التركيز: إن كان العنصر المركّز داخل الجزء المُزال، يُحجب تركيز الأحفاد مؤقتاً حتى لا يقفز التركيز
 * (ومعه التمرير) لأول زر في الأعلى؛ وإن كان خارجه (بحث/تبويبات/ تنقّل) لا يُمسّ إطلاقاً. 5) إعادة
 * الإنشاء الحقيقية (ثيم/لغة/خلفية) تحفظ الموضع والمرساة والصفوف الأفقية وحالة الأقسام في
 * onSaveInstanceState وتستعيدها بعد البناء.
 *
 * <p>المنطق الحسابي نقي وقابل لاختبار JVM (tests/V612ScrollStabilityTest.java)؛ وKeeper هو الغلاف
 * الرقيق حول View. لتطبيقه على شاشة أخرى: ابنِ الهيكل مرة، attach(scroll, column)، وحول كل إعادة
 * ملء: keeper.beginRebuild(column); ... إعادة الملء ...; keeper.endRebuild(false); ومع recreate
 * احفظ/استعد الحالة.
 */
public final class ScrollStabilityLogic {

    private ScrollStabilityLogic() {}

    // ---------- منطق نقي: حدود التمرير والمرساة ----------

    /** أقصى تمرير ممكن لمحتوى بارتفاع معيّن داخل منفذ عرض. */
    public static int maxScroll(int contentHeight, int viewportHeight) {
        return Math.max(0, contentHeight - Math.max(0, viewportHeight));
    }

    /** حصر موضع تمرير ضمن [0, maxScroll]. */
    public static int clampScroll(int y, int contentHeight, int viewportHeight) {
        if (y <= 0) return 0;
        return Math.min(y, maxScroll(contentHeight, viewportHeight));
    }

    /**
     * مرساة أعلى الشاشة: أول عنصر مباشر قاعه أسفل موضع التمرير (ظاهر ولو جزئياً). -1 إن لا عناصر أو
     * التمرير بعد آخر عنصر (عندها يُستعاد الموضع المطلق محصوراً).
     */
    public static int chooseAnchor(int[] tops, int[] bottoms, int scrollY) {
        if (tops == null || bottoms == null) return -1;
        int n = Math.min(tops.length, bottoms.length);
        for (int i = 0; i < n; i++) {
            if (bottoms[i] > scrollY) return i;
        }
        return -1;
    }

    /**
     * إزاحة التمرير داخل المرساة بعد تغيّر ارتفاعها: تُدرَّج بنفس النسبة (خط أكبر/أصغر، كثافة)
     * وتُحصر داخل حدودها حتى لا تنزلق الشاشة لقسم آخر إن انكمشت المرساة (طيّ). إزاحة سالبة
     * (فجوة/هامش فوق المرساة) تبقى كما هي.
     */
    public static int scaledOffset(int offset, int oldHeight, int newHeight) {
        if (offset <= 0) return offset;
        if (oldHeight <= 0 || newHeight <= 0) {
            return Math.min(offset, Math.max(0, newHeight));
        }
        long scaled = Math.round((double) offset * newHeight / oldHeight);
        if (scaled > newHeight) scaled = newHeight;
        return (int) Math.max(0, scaled);
    }

    /**
     * هدف استعادة التمرير بعد إعادة بناء المحتوى: - عند الأعلى أصلاً: يبقى أعلى (لا تعويض يخترع
     * حركة). - مرساة صالحة وعدد عناصر العمود لم يتغيّر: تعود المرساة لموضعها البصري نفسه مهما
     * نما/انكمش ما فوقها. - تغيّر عدد العناصر (حذف/إضافة بطاقة): الموضع المطلق المحصور، فينزاح
     * المحتوى طبيعياً كما في القوائم.
     */
    public static int restoreTarget(
            int savedY,
            int anchorIndex,
            int anchorOffset,
            int anchorOldHeight,
            int savedChildCount,
            int[] newTops,
            int[] newBottoms,
            int contentHeight,
            int viewportHeight) {
        if (savedY <= 0) return 0;
        if (newTops != null
                && newBottoms != null
                && anchorIndex >= 0
                && anchorIndex < newTops.length
                && anchorIndex < newBottoms.length
                && savedChildCount == newTops.length) {
            int newHeight = newBottoms[anchorIndex] - newTops[anchorIndex];
            int target =
                    newTops[anchorIndex] + scaledOffset(anchorOffset, anchorOldHeight, newHeight);
            return clampScroll(target, contentHeight, viewportHeight);
        }
        return clampScroll(savedY, contentHeight, viewportHeight);
    }

    /**
     * تعويض إزاحة لتغيّر في المكان (طيّ قسم/تحديث حالة دون إعادة بناء): إن تحرّكت المرساة بسبب
     * نمو/انكماش فوقها، يتحرّك التمرير بالمقدار نفسه فتبقى ثابتة بصرياً.
     */
    public static int compensatedTarget(
            int currentY,
            int anchorTopBefore,
            int anchorTopAfter,
            int contentHeight,
            int viewportHeight) {
        return clampScroll(
                currentY + (anchorTopAfter - anchorTopBefore), contentHeight, viewportHeight);
    }

    /**
     * عكس موضع صف أفقي عند انعكاس اتجاه الواجهة (RTL↔LTR): ما كان عند جهة البداية يبقى عند جهة
     * البداية.
     */
    public static int mirrorHorizontal(int x, int maxX) {
        if (maxX <= 0) return 0;
        int mirrored = maxX - x;
        if (mirrored < 0) return 0;
        return Math.min(mirrored, maxX);
    }

    // ---------- ترميز حالة صغيرة للحفظ في Bundle ----------

    private static final String KEY_SEP = "\u001f";
    private static final String RECORD_SEP = "\u001e";

    /** ترميز قائمة مفاتيح نصية (أقسام مطوية مثلاً). */
    public static String encodeKeys(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        if (keys != null) {
            for (String key : keys) {
                if (key == null || key.isEmpty()) continue;
                if (sb.length() > 0) sb.append(KEY_SEP);
                sb.append(key.replace(KEY_SEP, " ").replace(RECORD_SEP, " "));
            }
        }
        return sb.toString();
    }

    /** فك ترميز {@link #encodeKeys}؛ المدخل الفاسد يُتجاهل. */
    public static List<String> decodeKeys(String encoded) {
        List<String> out = new ArrayList<String>();
        if (encoded == null || encoded.isEmpty()) return out;
        for (String part : encoded.split(KEY_SEP, -1)) {
            if (!part.isEmpty()) out.add(part);
        }
        return out;
    }

    /** ترميز مواضع الصفوف الأفقية. */
    public static String encodeInts(int[] values) {
        StringBuilder sb = new StringBuilder();
        if (values != null) {
            for (int value : values) {
                if (sb.length() > 0) sb.append(',');
                sb.append(value);
            }
        }
        return sb.toString();
    }

    /** فك ترميز {@link #encodeInts}؛ القيم الفاسدة تُتخطى. */
    public static int[] decodeInts(String encoded) {
        if (encoded == null || encoded.isEmpty()) return new int[0];
        List<Integer> out = new ArrayList<Integer>();
        for (String part : encoded.split(",", -1)) {
            try {
                out.add(Integer.valueOf(part.trim()));
            } catch (NumberFormatException ignored) {
                // قيمة فاسدة واحدة لا تُسقط بقية المواضع
            }
        }
        int[] result = new int[out.size()];
        for (int i = 0; i < out.size(); i++) result[i] = out.get(i);
        return result;
    }

    /**
     * سجل حالة الأقسام القابلة للطي: مفتاح ثابت لكل قسم (عنوانه أو معرّفه)، قيمة افتراضية عند أول
     * ظهور، وحفظ/ استعادة كاملة عبر إعادة الإنشاء حتى لا يفقد المستخدم ما طواه أو فتحه عند أي
     * تحديث.
     */
    public static final class SectionState {
        private final Map<String, Boolean> expanded = new LinkedHashMap<String, Boolean>();

        public boolean isExpanded(String key, boolean defaultExpanded) {
            Boolean value = key == null ? null : expanded.get(key);
            return value != null ? value.booleanValue() : defaultExpanded;
        }

        public void setExpanded(String key, boolean value) {
            if (key != null && !key.isEmpty()) {
                expanded.put(key, Boolean.valueOf(value));
            }
        }

        /** تبديل وإرجاع الحالة الجديدة. */
        public boolean toggle(String key, boolean defaultExpanded) {
            boolean next = !isExpanded(key, defaultExpanded);
            setExpanded(key, next);
            return next;
        }

        public int size() {
            return expanded.size();
        }

        public String encode() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Boolean> entry : expanded.entrySet()) {
                if (sb.length() > 0) sb.append(RECORD_SEP);
                sb.append(entry.getKey().replace(KEY_SEP, " ").replace(RECORD_SEP, " "))
                        .append(KEY_SEP)
                        .append(entry.getValue().booleanValue() ? '1' : '0');
            }
            return sb.toString();
        }

        /** استعادة من {@link #encode}؛ السجلات الفاسدة تُتجاهل. */
        public void decode(String encoded) {
            expanded.clear();
            if (encoded == null || encoded.isEmpty()) return;
            for (String record : encoded.split(RECORD_SEP, -1)) {
                int sep = record.lastIndexOf(KEY_SEP);
                if (sep <= 0 || sep >= record.length() - 1) continue;
                String key = record.substring(0, sep);
                String value = record.substring(sep + 1);
                if ("1".equals(value)) {
                    expanded.put(key, Boolean.TRUE);
                } else if ("0".equals(value)) {
                    expanded.put(key, Boolean.FALSE);
                }
            }
        }
    }

    /**
     * حارس تمرير شاشة واحدة: يربط ScrollView بعمود محتواه، يلتقط الموضع والمرساة والصفوف الأفقية
     * قبل أي إعادة بناء، ويعيدها بعد التخطيط وقبل الرسم فلا تُرى قفزة.
     */
    public static final class Keeper {
        private ScrollView scroll;
        private LinearLayout content;
        private View horizontalRoot;

        private boolean hasSaved = false;
        private int savedY = 0;
        private int anchorIndex = -1;
        private int anchorOffset = 0;
        private int anchorHeight = 0;
        private int savedChildCount = -1;
        private int[] savedHorizontal = new int[0];
        private boolean savedRtl = false;

        private boolean focusBlocked = false;

        /**
         * استعادة من Bundle لم تُطبَّق بعد: الالتقاط ممنوع حتى لا يمسحها تحديث مبكر (render في
         * onResume قبل أول رسم والموضع ما يزال صفراً).
         */
        private boolean restorePending = false;

        private int generation = 0;

        /** ربط الحارس بهيكل الشاشة بعد بنائه. */
        public void attach(ScrollView scrollView, LinearLayout contentColumn) {
            attach(scrollView, contentColumn, null);
        }

        /**
         * كما السابق، مع جذر أوسع لالتقاط الصفوف الأفقية إن كانت خارج العمود (تبويبات فوق التمرير
         * مثلاً).
         */
        public void attach(
                ScrollView scrollView, LinearLayout contentColumn, View horizontalSearchRoot) {
            scroll = scrollView;
            content = contentColumn;
            horizontalRoot = horizontalSearchRoot;
        }

        public boolean hasSaved() {
            return hasSaved;
        }

        /** التقاط الموضع الحالي (قبل إعادة بناء أو حفظ حالة). */
        public void capture() {
            if (scroll == null || restorePending) return;
            savedY = scroll.getScrollY();
            anchorIndex = -1;
            anchorOffset = 0;
            anchorHeight = 0;
            savedChildCount = -1;
            if (content != null) {
                int count = content.getChildCount();
                int[] tops = new int[count];
                int[] bottoms = new int[count];
                for (int i = 0; i < count; i++) {
                    View child = content.getChildAt(i);
                    tops[i] = child.getTop();
                    bottoms[i] = child.getBottom();
                }
                savedChildCount = count;
                anchorIndex = chooseAnchor(tops, bottoms, savedY);
                if (anchorIndex >= 0) {
                    anchorOffset = savedY - tops[anchorIndex];
                    anchorHeight = bottoms[anchorIndex] - tops[anchorIndex];
                }
                savedRtl = content.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            }
            List<HorizontalScrollView> rows = horizontalRows();
            savedHorizontal = new int[rows.size()];
            for (int i = 0; i < rows.size(); i++) {
                savedHorizontal[i] = rows.get(i).getScrollX();
            }
            hasSaved = true;
        }

        /**
         * بدء إعادة بناء: التقط الموضع، وإن كان التركيز داخل جزء سيُزال احجبه مؤقتاً حتى لا يقفز
         * التركيز والتمرير لأول عنصر في الأعلى. تركيز خارج الأجزاء المُزالة (حقل بحث/تبويب/تنقّل
         * سفلي) لا يُمسّ.
         */
        public void beginRebuild(View... removedSubtrees) {
            capture();
            focusBlocked = false;
            if (content == null || removedSubtrees == null) return;
            View focused = content.findFocus();
            if (focused == null && horizontalRoot != null) {
                focused = horizontalRoot.findFocus();
            }
            if (focused == null) return;
            for (View removed : removedSubtrees) {
                if (removed != null && isDescendantOrSelf(focused, removed)) {
                    focused.clearFocus();
                    content.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                    focusBlocked = true;
                    return;
                }
            }
        }

        /** إنهاء إعادة بناء باستعادة الموضع والمرساة والصفوف الأفقية بعد التخطيط وقبل الرسم. */
        public void endRebuild(boolean resetToTop) {
            endRebuild(resetToTop, true);
        }

        /**
         * كما السابق؛ restoreHorizontal=false عند تبديل محتوى كامل (تبويب/خطوة معالج) حيث الصفوف
         * القديمة لا تقابل الجديدة.
         */
        public void endRebuild(final boolean resetToTop, final boolean restoreHorizontal) {
            if (scroll == null || content == null) {
                unblockFocus();
                return;
            }
            final int gen = ++generation;
            final boolean[] restored = {false};
            final Runnable restore =
                    new Runnable() {
                        @Override
                        public void run() {
                            if (restored[0] || gen != generation) return;
                            restored[0] = true;
                            doRestore(resetToTop, restoreHorizontal);
                            unblockFocus();
                        }
                    };
            // الأساسي: بعد التخطيط وقبل أول رسم للمحتوى الجديد
            // فلا تظهر أي قفزة ولو إطاراً واحداً.
            final ViewTreeObserver observer = content.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.addOnPreDrawListener(
                        new ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                if (observer.isAlive()) {
                                    observer.removeOnPreDrawListener(this);
                                }
                                restore.run();
                                return true;
                            }
                        });
            }
            // احتياطي: إن لم يطلب المحتوى تخطيطاً جديداً (تغيّر
            // نص بنفس الحجم) قد لا يأتي رسم؛ عندها نستعيد فوراً.
            // وإن كان التخطيط معلّقاً نترك الأمر لـ OnPreDraw
            // لأن مواضع العناصر لم تُحسم بعد.
            scroll.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (!content.isLayoutRequested()) restore.run();
                        }
                    });
        }

        /** استعادة محفوظة من Bundle بعد إعادة إنشاء الشاشة. */
        public void restoreAfterLayout() {
            if (hasSaved) endRebuild(false, true);
        }

        /** التمرير للأعلى قصداً (محتوى جديد كلياً) دون اهتزاز. */
        public void scrollToTop() {
            endRebuild(true, false);
        }

        private void doRestore(boolean resetToTop, boolean restoreHorizontal) {
            restorePending = false;
            if (scroll == null || content == null) return;
            if (resetToTop || !hasSaved) {
                scroll.scrollTo(0, 0);
                // قتل أي انزلاق (fling) جارٍ حتى لا يكمل حركته
                // فوق الموضع المستعاد فيبدو اهتزازاً.
                scroll.smoothScrollTo(0, 0);
                return;
            }
            int count = content.getChildCount();
            int[] tops = new int[count];
            int[] bottoms = new int[count];
            for (int i = 0; i < count; i++) {
                View child = content.getChildAt(i);
                tops[i] = child.getTop();
                bottoms[i] = child.getBottom();
            }
            int viewport = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
            int target =
                    restoreTarget(
                            savedY,
                            anchorIndex,
                            anchorOffset,
                            anchorHeight,
                            savedChildCount,
                            tops,
                            bottoms,
                            content.getHeight(),
                            viewport);
            scroll.scrollTo(0, target);
            scroll.smoothScrollTo(0, target);
            if (restoreHorizontal) restoreHorizontalRows();
        }

        private void restoreHorizontalRows() {
            List<HorizontalScrollView> rows = horizontalRows();
            boolean rtlNow =
                    content != null && content.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int n = Math.min(rows.size(), savedHorizontal.length);
            for (int i = 0; i < n; i++) {
                HorizontalScrollView row = rows.get(i);
                int x = savedHorizontal[i];
                if (rtlNow != savedRtl) {
                    x = mirrorHorizontal(x, maxHorizontal(row));
                }
                row.scrollTo(x, 0);
                // horizontalScrollRow في BaseActivity يجدول
                // fullScroll متحركاً لبداية الصف عند البناء؛
                // التمرير الفوري + smooth لنفس الهدف يقتل تلك
                // الحركة قبل أن تُرسم فلا ينزلق الصف عائداً.
                row.smoothScrollTo(x, 0);
            }
        }

        private int maxHorizontal(HorizontalScrollView row) {
            if (row.getChildCount() == 0) return 0;
            int childWidth = row.getChildAt(0).getWidth();
            int viewport = row.getWidth() - row.getPaddingLeft() - row.getPaddingRight();
            return Math.max(0, childWidth - viewport);
        }

        private List<HorizontalScrollView> horizontalRows() {
            List<HorizontalScrollView> out = new ArrayList<HorizontalScrollView>();
            View root = horizontalRoot != null ? horizontalRoot : content;
            collectHorizontal(root, out);
            return out;
        }

        private void collectHorizontal(View view, List<HorizontalScrollView> out) {
            if (view == null) return;
            if (view instanceof HorizontalScrollView) {
                out.add((HorizontalScrollView) view);
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    collectHorizontal(group.getChildAt(i), out);
                }
            }
        }

        private boolean isDescendantOrSelf(View view, View ancestor) {
            View current = view;
            while (current != null) {
                if (current == ancestor) return true;
                Object parent = current.getParent();
                current = parent instanceof View ? (View) parent : null;
            }
            return false;
        }

        private void unblockFocus() {
            if (focusBlocked && content != null) {
                content.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            }
            focusBlocked = false;
        }

        // ---------- حفظ/استعادة عبر إعادة الإنشاء ----------

        /** حفظ الموضع الحالي في Bundle (يلتقط أولاً إن أمكن). */
        public void saveState(Bundle out, String prefix) {
            if (out == null || prefix == null) return;
            capture();
            if (!hasSaved) return;
            out.putInt(prefix + ".y", savedY);
            out.putInt(prefix + ".anchor", anchorIndex);
            out.putInt(prefix + ".offset", anchorOffset);
            out.putInt(prefix + ".anchorHeight", anchorHeight);
            out.putInt(prefix + ".children", savedChildCount);
            out.putString(prefix + ".horizontal", encodeInts(savedHorizontal));
            out.putBoolean(prefix + ".rtl", savedRtl);
        }

        /** استعادة موضع محفوظ؛ تُطبَّق بـ restoreAfterLayout. */
        public void restoreState(Bundle saved, String prefix) {
            hasSaved = false;
            restorePending = false;
            if (saved == null || prefix == null || !saved.containsKey(prefix + ".y")) {
                return;
            }
            savedY = saved.getInt(prefix + ".y", 0);
            anchorIndex = saved.getInt(prefix + ".anchor", -1);
            anchorOffset = saved.getInt(prefix + ".offset", 0);
            anchorHeight = saved.getInt(prefix + ".anchorHeight", 0);
            savedChildCount = saved.getInt(prefix + ".children", -1);
            savedHorizontal = decodeInts(saved.getString(prefix + ".horizontal"));
            savedRtl = saved.getBoolean(prefix + ".rtl", false);
            hasSaved = true;
            restorePending = true;
        }
    }
}
