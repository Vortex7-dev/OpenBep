package bep.hax.util;

public class PendingSignData {
    public final String[] text;
    public int ticksRemaining;

    public PendingSignData(String[] text, int ticksRemaining) {
        this.text = text;
        this.ticksRemaining = ticksRemaining;
    }
}
