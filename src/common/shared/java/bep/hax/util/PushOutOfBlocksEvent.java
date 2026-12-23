package bep.hax.util;

public class PushOutOfBlocksEvent {
    private boolean canceled = false;

    public PushOutOfBlocksEvent() {
    }

    public boolean isCanceled() {
        return this.canceled;
    }

    public void cancel() {
        this.canceled = true;
    }
}
