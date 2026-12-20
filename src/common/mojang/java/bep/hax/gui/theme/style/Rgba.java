package bep.hax.gui.theme.style;

public record Rgba(int r, int g, int b, int a) {
    public Rgba(int r, int g, int b, int a) {
        channel(r, "r");
        channel(g, "g");
        channel(b, "b");
        channel(a, "a");
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
    }

    public Rgba(int r, int g, int b) {
        this(r, g, b, 255);
    }

    public static Rgba grey(int v) {
        return new Rgba(v, v, v, 255);
    }

    public static Rgba white(int a) {
        return new Rgba(255, 255, 255, a);
    }

    public static Rgba black(int a) {
        return new Rgba(0, 0, 0, a);
    }

    public Rgba alpha(int a) {
        return new Rgba(this.r, this.g, this.b, a);
    }

    private static void channel(int value, String name) {
        if (value < 0 || value > 255) {
            throw new IllegalArgumentException(name + " = " + value + " is outside 0..255");
        }
    }
}
