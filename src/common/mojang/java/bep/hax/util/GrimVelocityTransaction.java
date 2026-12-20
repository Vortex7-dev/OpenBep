package bep.hax.util;

public final class GrimVelocityTransaction {
    private GrimVelocityTransaction.Phase phase = GrimVelocityTransaction.Phase.IDLE;
    private int armedTick;
    private int pingId;

    public GrimVelocityTransaction() {
    }

    public void arm(int tick) {
        this.phase = GrimVelocityTransaction.Phase.AWAITING_PING;
        this.armedTick = tick;
    }

    public void pingReceived(int id) {
        if (this.phase == GrimVelocityTransaction.Phase.AWAITING_PING) {
            this.pingId = id;
            this.phase = GrimVelocityTransaction.Phase.AWAITING_PONG;
        }
    }

    public void pongDispatched(int id) {
        if (this.phase == GrimVelocityTransaction.Phase.AWAITING_PONG && this.pingId == id) {
            this.phase = GrimVelocityTransaction.Phase.DISPATCHED;
        }
    }

    public boolean awaitingPong() {
        return this.phase == GrimVelocityTransaction.Phase.AWAITING_PONG;
    }

    public boolean mayDischarge() {
        return this.phase == GrimVelocityTransaction.Phase.DISPATCHED;
    }

    public boolean pingOverdue(int tick) {
        return this.phase == GrimVelocityTransaction.Phase.AWAITING_PING && tick - this.armedTick > 1;
    }

    public void reset() {
        this.phase = GrimVelocityTransaction.Phase.IDLE;
    }

    private static enum Phase {
        IDLE,
        AWAITING_PING,
        AWAITING_PONG,
        DISPATCHED;

        private Phase() {
        }
    }
}
