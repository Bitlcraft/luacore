package com.luacore.runtime.dsl;

/**
 * Cross-loader fluid unit constants solving the NeoForge (1000 mB/bucket) vs Fabric (81000 droplets/bucket) mismatch.
 */
public final class FluidAmounts {
    private final boolean fabricDroplets;

    public FluidAmounts(boolean fabricDroplets) {
        this.fabricDroplets = fabricDroplets;
    }

    public boolean isFabricDroplets() {
        return fabricDroplets;
    }

    public long bucket() {
        return fabricDroplets ? 81_000L : 1_000L;
    }

    public long bottle() {
        return fabricDroplets ? 27_000L : 250L;
    }

    public long ingot() {
        return fabricDroplets ? 9_000L : 90L;
    }

    public long metalBlock() {
        return fabricDroplets ? 81_000L : 810L;
    }

    public long nugget() {
        return fabricDroplets ? 1_000L : 10L;
    }

    public long millibucket() {
        return fabricDroplets ? 81L : 1L;
    }

    public long fromMillibuckets(long mb) {
        return mb * millibucket();
    }
}
