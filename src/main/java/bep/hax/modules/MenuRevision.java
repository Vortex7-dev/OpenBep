package bep.hax.modules;

public final class MenuRevision {
    private int revision;
    private int received;
    private boolean full;

    public MenuRevision(int revision) {
        this.revision = revision;
    }

    public synchronized void observe(int revision, boolean full) {
        if (newer(revision, this.revision)) {
            this.revision = revision;
            this.received++;
            this.full |= full;
        }
    }

    public synchronized boolean applied(int revision, int required) {
        return this.applied(revision, required, true);
    }

    public synchronized boolean applied(int revision, int required, boolean expectedResult) {
        return expectedResult && (this.full || this.received >= required) && (revision == this.revision || newer(revision, this.revision));
    }

    static boolean newer(int revision, int previous) {
        int delta = revision - previous & 32767;
        return delta > 0 && delta < 16384;
    }
}
