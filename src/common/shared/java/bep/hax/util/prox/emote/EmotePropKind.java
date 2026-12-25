package bep.hax.util.prox.emote;

import java.util.Locale;

public enum EmotePropKind {
    CIGARETTE(false, true, -1.0F, 8.5F, -2.0F, 37.9F, 80.7F, 0.0F, 0.0F, 0.0F, -2.6F, 0.0F),
    JOINT(false, true, -1.0F, 8.5F, -2.0F, 37.9F, 80.7F, 0.0F, 0.0F, 0.0F, -2.6F, 0.0F),
    BONG(true, true, -1.0F, 10.0F, 0.0F, -20.0F, 0.0F, 0.0F, -3.6F, -0.2F, -0.5F, 90.0F),
    HEART(true, false, 0.0F, 11.5F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F),
    MUG(true, true, 2.6F, 9.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -2.0F, 0.0F, 90.0F, true, 1),
    BELL(false, false, -1.0F, 9.0F, 0.0F, 75.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 90.0F, false, 1),
    GIFT(true, false, 4.2F, 9.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, 8);

    public final boolean upright;
    public final boolean smokes;
    public final float offX;
    public final float offY;
    public final float offZ;
    public final float pitch;
    public final float yaw;
    public final float roll;
    public final float emberX;
    public final float emberY;
    public final float emberZ;
    public final float lieRoll;
    public final boolean steam;
    public final int skins;

    private EmotePropKind(
        boolean upright,
        boolean smokes,
        float offX,
        float offY,
        float offZ,
        float pitch,
        float yaw,
        float roll,
        float emberX,
        float emberY,
        float emberZ,
        float lieRoll
    ) {
        this(upright, smokes, offX, offY, offZ, pitch, yaw, roll, emberX, emberY, emberZ, lieRoll, false, 1);
    }

    private EmotePropKind(
        boolean upright,
        boolean smokes,
        float offX,
        float offY,
        float offZ,
        float pitch,
        float yaw,
        float roll,
        float emberX,
        float emberY,
        float emberZ,
        float lieRoll,
        boolean steam,
        int skins
    ) {
        this.upright = upright;
        this.smokes = smokes;
        this.offX = offX;
        this.offY = offY;
        this.offZ = offZ;
        this.pitch = pitch;
        this.yaw = yaw;
        this.roll = roll;
        this.emberX = emberX;
        this.emberY = emberY;
        this.emberZ = emberZ;
        this.lieRoll = lieRoll;
        this.steam = steam;
        this.skins = skins;
    }

    public static EmotePropKind fromString(String name) {
        try {
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
