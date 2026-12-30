package com.jrpetty.mcassistant.village;

/** [carry106] How many couriers a town has carrying for, from a day's looks at them (Couriers.measure). */
public final class CourierLoad {

    private CourierLoad() {}

    /**
     * The couriers it should have on its books, from so many looks: the sum over them of those carrying and the loads waiting, of those at
     * work, and of those on the books. A tenth over what was wanted at once, and as many more as are at any time off (breaks, meals).
     */
    public static double wanted(long looks, long carryingAndWaiting, long atWork, long onBooks) {
        if (looks <= 0) return -1;
        double at = Math.max(0.4, onBooks <= 0 ? 1.0 : Math.min(1.0, atWork / (double) onBooks));
        return carryingAndWaiting / (double) looks * 1.1 / at;
    }

    /** What that comes to for a town with so many workers out on plots: never over one to five of them, nor under one to fifteen, and one at least. */
    public static double hands(double measured, int producers) {
        double most = Math.max(1.0, Math.ceil(producers / 5.0));
        if (measured < 0) return most;
        return Math.min(most, Math.max(Math.max(1.0, Math.ceil(producers / 15.0)), Math.ceil(measured) + 1.0));
    }
}
