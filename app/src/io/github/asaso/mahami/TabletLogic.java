package io.github.asaso.mahami;

/** منطق تخطيط الألواح: عمودان عند العرض الكافي. */
public final class TabletLogic {
    public static final int TWO_PANE_MIN_DP = 840;

    private TabletLogic() {}

    public static boolean twoPane(int widthDp) {
        return widthDp >= TWO_PANE_MIN_DP;
    }
}
