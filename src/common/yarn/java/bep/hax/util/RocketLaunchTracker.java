package bep.hax.util;

import java.util.Set;

public final class RocketLaunchTracker {
    public static final int OBSERVATION_TIMEOUT_TICKS = 40;
    private Set<Integer> baseline = Set.of();
    private boolean pending;
    private boolean uncertain;
    private int age = -1;
    private int attempts;
    private int observed;

    public RocketLaunchTracker() {
    }

    public boolean begin(Set<Integer> attachedIds) {
        if (this.pending) {
            return false;
        } else {
            this.baseline = Set.copyOf(attachedIds);
            this.pending = true;
            this.uncertain = false;
            this.age = 0;
            this.attempts++;
            return true;
        }
    }

    public RocketLaunchTracker.Observation tick(Set<Integer> attachedIds) {
        if (!this.pending) {
            return RocketLaunchTracker.Observation.NONE;
        } else {
            if (this.age < Integer.MAX_VALUE) {
                this.age++;
            }

            if (attachedIds.stream().anyMatch(id -> !this.baseline.contains(id))) {
                this.observed++;
                this.clearPending();
                return RocketLaunchTracker.Observation.ATTACHED;
            } else if (this.age > 40) {
                this.clearPending();
                this.uncertain = true;
                return RocketLaunchTracker.Observation.UNCONFIRMED;
            } else {
                return RocketLaunchTracker.Observation.NONE;
            }
        }
    }

    public boolean pending() {
        return this.pending;
    }

    public boolean uncertain() {
        return this.uncertain;
    }

    public int age() {
        return this.age;
    }

    public int attempts() {
        return this.attempts;
    }

    public int observed() {
        return this.observed;
    }

    public void clearPending() {
        this.baseline = Set.of();
        this.pending = false;
        this.uncertain = false;
        this.age = -1;
    }

    public void reset() {
        this.clearPending();
        this.attempts = 0;
        this.observed = 0;
    }

    public static enum Observation {
        NONE,
        ATTACHED,
        UNCONFIRMED;

        private Observation() {
        }
    }
}
