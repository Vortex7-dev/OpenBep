package bep.hax.modules;

final class MiningLease {
    private Object owner;
    private int tick;
    private int refreshed;
    private int released = -1;

    MiningLease() {
    }

    void beginTick() {
        this.tick++;
    }

    boolean claim(Object candidate) {
        if (candidate != null && this.released != this.tick && (this.owner == null || this.owner == candidate)) {
            this.owner = candidate;
            this.refreshed = this.tick;
            return true;
        } else {
            return false;
        }
    }

    boolean release(Object candidate) {
        if (this.owner != candidate) {
            return false;
        } else {
            this.owner = null;
            this.released = this.tick;
            return true;
        }
    }

    Object staleOwner() {
        return this.refreshed < this.tick ? this.owner : null;
    }

    Object owner() {
        return this.owner;
    }

    void reset() {
        this.owner = null;
        this.tick = this.refreshed = 0;
        this.released = -1;
    }
}
