package bep.hax.util;

public final class NoSlowItemPolicy {
    private NoSlowItemPolicy() {
    }

    public static boolean permitsOverride(boolean gliding, boolean disableOnElytra, boolean dutyCycle, boolean usingItem, boolean unslowed, int bedDecision) {
        return (!gliding || !disableOnElytra) && bedDecision >= 0 ? !dutyCycle || !usingItem || unslowed || bedDecision > 0 : false;
    }
}
