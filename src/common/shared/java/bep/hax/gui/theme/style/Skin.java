package bep.hax.gui.theme.style;

public final class Skin {
    public final Skin.Header header;
    public final Skin.Control control;
    public final Skin.Toggle toggle;
    public final Skin.Row row;
    public final Skin.Separator separator;
    public final Skin.Tab tab;
    public final int bodyLift;
    public final boolean topLine;
    public final boolean bloom;
    public final boolean iconTile;
    public final boolean wash;
    public final boolean titleLeft;

    private Skin(Skin.Builder b) {
        this.header = need(b.header, "header");
        this.control = need(b.control, "control");
        this.toggle = need(b.toggle, "toggle");
        this.row = need(b.row, "row");
        this.separator = need(b.separator, "separator");
        this.tab = need(b.tab, "tab");
        this.bodyLift = b.bodyLift;
        this.topLine = b.topLine;
        this.bloom = b.bloom;
        this.iconTile = b.iconTile;
        this.wash = b.wash;
        this.titleLeft = b.titleLeft;
    }

    private static <T> T need(T value, String name) {
        if (value == null) {
            throw new IllegalStateException("skin." + name + " is not set");
        } else {
            return value;
        }
    }

    public static final class Builder {
        public Skin.Header header;
        public Skin.Control control;
        public Skin.Toggle toggle;
        public Skin.Row row;
        public Skin.Separator separator;
        public Skin.Tab tab;
        public int bodyLift;
        public boolean topLine;
        public boolean bloom;
        public boolean iconTile;
        public boolean wash;
        public boolean titleLeft = true;

        Builder() {
        }

        Builder(Skin s) {
            this.header = s.header;
            this.control = s.control;
            this.toggle = s.toggle;
            this.row = s.row;
            this.separator = s.separator;
            this.tab = s.tab;
            this.bodyLift = s.bodyLift;
            this.topLine = s.topLine;
            this.bloom = s.bloom;
            this.iconTile = s.iconTile;
            this.wash = s.wash;
            this.titleLeft = s.titleLeft;
        }

        Skin build() {
            return new Skin(this);
        }
    }

    public static enum Control {
        Outlined,
        Filled,
        Underlined;

        private Control() {
        }
    }

    public static enum Header {
        TintStrip,
        Solid,
        Flat,
        Bare;

        private Header() {
        }
    }

    public static enum Row {
        Tint,
        Rule;

        private Row() {
        }
    }

    public static enum Separator {
        LabelRule,
        Fade;

        private Separator() {
        }
    }

    public static enum Tab {
        PlateUnderline,
        Underline,
        SideBar,
        Rule,
        Segment;

        private Tab() {
        }
    }

    public static enum Toggle {
        Switch,
        Box;

        private Toggle() {
        }
    }
}
