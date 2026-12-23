package bep.hax.gui.theme.style;

public final class BepStyle {
    public final String id;
    public final Palette palette;
    public final Defaults defaults;
    public final Geometry geo;
    public final Skin skin;
    public final MotionSpec motion;

    private BepStyle(BepStyle.Builder b) {
        this.id = b.id;
        this.palette = b.palette.build();
        this.defaults = b.defaults.build();
        this.geo = b.geo.build();
        this.skin = b.skin.build();
        this.motion = b.motion.build();
    }

    public static BepStyle.Builder builder(String id) {
        return new BepStyle.Builder(id, new Palette.Builder(), new Defaults.Builder(), new Geometry.Builder(), new Skin.Builder(), new MotionSpec.Builder());
    }

    public BepStyle.Builder derive(String id) {
        return new BepStyle.Builder(
            id,
            new Palette.Builder(this.palette),
            new Defaults.Builder(this.defaults),
            new Geometry.Builder(this.geo),
            new Skin.Builder(this.skin),
            new MotionSpec.Builder(this.motion)
        );
    }

    public static final class Builder {
        public final String id;
        public final Palette.Builder palette;
        public final Defaults.Builder defaults;
        public final Geometry.Builder geo;
        public final Skin.Builder skin;
        public final MotionSpec.Builder motion;

        private Builder(String id, Palette.Builder palette, Defaults.Builder defaults, Geometry.Builder geo, Skin.Builder skin, MotionSpec.Builder motion) {
            if (id != null && !id.isEmpty()) {
                this.id = id;
                this.palette = palette;
                this.defaults = defaults;
                this.geo = geo;
                this.skin = skin;
                this.motion = motion;
            } else {
                throw new IllegalArgumentException("a style needs an id");
            }
        }

        public BepStyle build() {
            return new BepStyle(this);
        }
    }
}
