package bep.hax.gui.theme.style;

public final class Palette {
    public final Rgba accent;
    public final Rgba accent2;
    public final Rgba checkOn;
    public final Rgba checkOff;
    public final Rgba plus;
    public final Rgba minus;
    public final Rgba favorite;
    public final Rgba text;
    public final Rgba textDim;
    public final Rgba textHighlight;
    public final Rgba title;
    public final Rgba loggedIn;
    public final Rgba placeholder;
    public final Rgba window;
    public final Rgba header;
    public final Rgba control;
    public final Rgba controlHover;
    public final Rgba controlPress;
    public final Rgba rowHover;
    public final Rgba rowActive;
    public final Rgba shadow;
    public final Rgba outline;
    public final Rgba outlineHover;
    public final Rgba outlinePress;
    public final Rgba sepText;
    public final Rgba sepCenter;
    public final Rgba sepEdge;
    public final Rgba scrollbar;
    public final Rgba scrollbarHover;
    public final Rgba scrollbarPress;
    public final Rgba handle;
    public final Rgba handleHover;
    public final Rgba handlePress;
    public final Rgba sliderLeft;
    public final Rgba sliderRight;
    public final Rgba ssText;
    public final Rgba ssBraces;
    public final Rgba ssParenthesis;
    public final Rgba ssDots;
    public final Rgba ssCommas;
    public final Rgba ssOperators;
    public final Rgba ssStrings;
    public final Rgba ssNumbers;
    public final Rgba ssKeywords;
    public final Rgba ssAccessed;

    private Palette(Palette.Builder b) {
        this.accent = need(b.accent, "accent");
        this.accent2 = need(b.accent2, "accent2");
        this.checkOn = need(b.checkOn, "checkOn");
        this.checkOff = need(b.checkOff, "checkOff");
        this.plus = need(b.plus, "plus");
        this.minus = need(b.minus, "minus");
        this.favorite = need(b.favorite, "favorite");
        this.text = need(b.text, "text");
        this.textDim = need(b.textDim, "textDim");
        this.textHighlight = need(b.textHighlight, "textHighlight");
        this.title = need(b.title, "title");
        this.loggedIn = need(b.loggedIn, "loggedIn");
        this.placeholder = need(b.placeholder, "placeholder");
        this.window = need(b.window, "window");
        this.header = need(b.header, "header");
        this.control = need(b.control, "control");
        this.controlHover = need(b.controlHover, "controlHover");
        this.controlPress = need(b.controlPress, "controlPress");
        this.rowHover = need(b.rowHover, "rowHover");
        this.rowActive = need(b.rowActive, "rowActive");
        this.shadow = need(b.shadow, "shadow");
        this.outline = need(b.outline, "outline");
        this.outlineHover = need(b.outlineHover, "outlineHover");
        this.outlinePress = need(b.outlinePress, "outlinePress");
        this.sepText = need(b.sepText, "sepText");
        this.sepCenter = need(b.sepCenter, "sepCenter");
        this.sepEdge = need(b.sepEdge, "sepEdge");
        this.scrollbar = need(b.scrollbar, "scrollbar");
        this.scrollbarHover = need(b.scrollbarHover, "scrollbarHover");
        this.scrollbarPress = need(b.scrollbarPress, "scrollbarPress");
        this.handle = need(b.handle, "handle");
        this.handleHover = need(b.handleHover, "handleHover");
        this.handlePress = need(b.handlePress, "handlePress");
        this.sliderLeft = need(b.sliderLeft, "sliderLeft");
        this.sliderRight = need(b.sliderRight, "sliderRight");
        this.ssText = need(b.ssText, "ssText");
        this.ssBraces = need(b.ssBraces, "ssBraces");
        this.ssParenthesis = need(b.ssParenthesis, "ssParenthesis");
        this.ssDots = need(b.ssDots, "ssDots");
        this.ssCommas = need(b.ssCommas, "ssCommas");
        this.ssOperators = need(b.ssOperators, "ssOperators");
        this.ssStrings = need(b.ssStrings, "ssStrings");
        this.ssNumbers = need(b.ssNumbers, "ssNumbers");
        this.ssKeywords = need(b.ssKeywords, "ssKeywords");
        this.ssAccessed = need(b.ssAccessed, "ssAccessed");
    }

    private static Rgba need(Rgba value, String name) {
        if (value == null) {
            throw new IllegalStateException("palette." + name + " is not set");
        } else {
            return value;
        }
    }

    public static final class Builder {
        public Rgba accent = new Rgba(6, 182, 212);
        public Rgba accent2;
        public Rgba checkOn = new Rgba(6, 182, 212);
        public Rgba checkOff;
        public Rgba plus = new Rgba(52, 211, 153);
        public Rgba minus = new Rgba(248, 113, 113);
        public Rgba favorite = new Rgba(251, 191, 36);
        public Rgba text;
        public Rgba textDim;
        public Rgba textHighlight = new Rgba(6, 182, 212, 90);
        public Rgba title = Rgba.grey(255);
        public Rgba loggedIn = new Rgba(52, 211, 153);
        public Rgba placeholder;
        public Rgba window;
        public Rgba header;
        public Rgba control;
        public Rgba controlHover;
        public Rgba controlPress;
        public Rgba rowHover;
        public Rgba rowActive;
        public Rgba shadow;
        public Rgba outline;
        public Rgba outlineHover;
        public Rgba outlinePress = new Rgba(6, 182, 212);
        public Rgba sepText;
        public Rgba sepCenter;
        public Rgba sepEdge;
        public Rgba scrollbar;
        public Rgba scrollbarHover;
        public Rgba scrollbarPress;
        public Rgba handle;
        public Rgba handleHover = Rgba.grey(255);
        public Rgba handlePress;
        public Rgba sliderLeft = new Rgba(6, 182, 212);
        public Rgba sliderRight;
        public Rgba ssText = new Rgba(169, 183, 198);
        public Rgba ssBraces = Rgba.grey(150);
        public Rgba ssParenthesis = new Rgba(169, 183, 198);
        public Rgba ssDots = new Rgba(169, 183, 198);
        public Rgba ssCommas = new Rgba(169, 183, 198);
        public Rgba ssOperators = new Rgba(169, 183, 198);
        public Rgba ssStrings = new Rgba(106, 135, 89);
        public Rgba ssNumbers = new Rgba(104, 141, 187);
        public Rgba ssKeywords = new Rgba(204, 120, 50);
        public Rgba ssAccessed = new Rgba(152, 118, 170);

        Builder() {
        }

        Builder(Palette p) {
            this.accent = p.accent;
            this.accent2 = p.accent2;
            this.checkOn = p.checkOn;
            this.checkOff = p.checkOff;
            this.plus = p.plus;
            this.minus = p.minus;
            this.favorite = p.favorite;
            this.text = p.text;
            this.textDim = p.textDim;
            this.textHighlight = p.textHighlight;
            this.title = p.title;
            this.loggedIn = p.loggedIn;
            this.placeholder = p.placeholder;
            this.window = p.window;
            this.header = p.header;
            this.control = p.control;
            this.controlHover = p.controlHover;
            this.controlPress = p.controlPress;
            this.rowHover = p.rowHover;
            this.rowActive = p.rowActive;
            this.shadow = p.shadow;
            this.outline = p.outline;
            this.outlineHover = p.outlineHover;
            this.outlinePress = p.outlinePress;
            this.sepText = p.sepText;
            this.sepCenter = p.sepCenter;
            this.sepEdge = p.sepEdge;
            this.scrollbar = p.scrollbar;
            this.scrollbarHover = p.scrollbarHover;
            this.scrollbarPress = p.scrollbarPress;
            this.handle = p.handle;
            this.handleHover = p.handleHover;
            this.handlePress = p.handlePress;
            this.sliderLeft = p.sliderLeft;
            this.sliderRight = p.sliderRight;
            this.ssText = p.ssText;
            this.ssBraces = p.ssBraces;
            this.ssParenthesis = p.ssParenthesis;
            this.ssDots = p.ssDots;
            this.ssCommas = p.ssCommas;
            this.ssOperators = p.ssOperators;
            this.ssStrings = p.ssStrings;
            this.ssNumbers = p.ssNumbers;
            this.ssKeywords = p.ssKeywords;
            this.ssAccessed = p.ssAccessed;
        }

        Palette build() {
            return new Palette(this);
        }
    }
}
