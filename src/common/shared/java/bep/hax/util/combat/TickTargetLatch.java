package bep.hax.util.combat;

public final class TickTargetLatch {
    private boolean latched;
    private int entityId;

    public TickTargetLatch() {
    }

    public void reset() {
        this.latched = false;
    }

    public boolean admits(int id) {
        return !this.latched || this.entityId == id;
    }

    public void record(int id) {
        this.latched = true;
        this.entityId = id;
    }
}
