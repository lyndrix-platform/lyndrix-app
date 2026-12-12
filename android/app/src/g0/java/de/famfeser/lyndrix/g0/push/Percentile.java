package de.famfeser.lyndrix.g0.push;

import java.util.Arrays;

/** Nearest-rank percentile (rank = ceil(p * n)), the definition that never invents a value between samples. */
public final class Percentile {

    /** Stands for a sample that never completed (lost wake, failed fetch); sorts after every real value. */
    public static final long NEVER = Long.MAX_VALUE;

    private Percentile() {
    }

    /** @return the p-quantile (0 &lt; p &lt;= 1) of the values, or -1 for an empty list */
    public static long of(long[] values, double p) {
        if (values.length == 0) {
            return -1;
        }
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int rank = (int) Math.ceil(p * sorted.length - 1e-9);
        rank = Math.max(1, Math.min(sorted.length, rank));
        return sorted[rank - 1];
    }
}
