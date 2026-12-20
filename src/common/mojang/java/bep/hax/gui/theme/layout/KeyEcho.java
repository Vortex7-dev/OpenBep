package bep.hax.gui.theme.layout;

public final class KeyEcho {
    private boolean armed;
    private int key;

    public KeyEcho() {
    }

    public void repeated(int key) {
        this.armed = true;
        this.key = key;
    }

    public boolean pressed(int key) {
        boolean echo = this.armed && key == this.key;
        this.armed = false;
        return echo;
    }

    public void released() {
        this.armed = false;
    }
}
