package bep.hax.util.prox.emote;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmoteEffects {
    private static final float APPEAR_TICKS = 4.0F;
    private final EmotePropKind prop;
    private final boolean leftHand;
    private final boolean upright;
    private final Vector3f offset;
    private final Quaternionf rotation;
    private final float appearTick;
    private final int wispInterval;
    private final float litFrom;
    private final float litTo;
    private final float dropTick;
    private final Vector3f toss;
    private final float gravity;
    private final float spin;
    private final float grow;
    private final float vanish;
    private final List<EmoteEffects.Event> events;

    private EmoteEffects(
        EmotePropKind prop,
        boolean leftHand,
        boolean upright,
        Vector3f offset,
        Quaternionf rotation,
        float appearTick,
        int wispInterval,
        float litFrom,
        float litTo,
        float dropTick,
        Vector3f toss,
        float gravity,
        float spin,
        float grow,
        float vanish,
        List<EmoteEffects.Event> events
    ) {
        this.prop = prop;
        this.leftHand = leftHand;
        this.upright = upright;
        this.offset = offset;
        this.rotation = rotation;
        this.appearTick = appearTick;
        this.wispInterval = wispInterval;
        this.litFrom = litFrom;
        this.litTo = litTo;
        this.dropTick = dropTick;
        this.toss = toss;
        this.gravity = gravity;
        this.spin = spin;
        this.grow = grow;
        this.vanish = vanish;
        this.events = events;
    }

    public static EmoteEffects parse(JsonObject json) {
        EmotePropKind prop = null;
        if (json.has("prop")) {
            String name = json.get("prop").getAsString();
            prop = EmotePropKind.fromString(name);
            if (prop == null) {
                throw new IllegalArgumentException("unknown prop '" + name + "'");
            }
        }

        boolean left = json.has("hand") && json.get("hand").getAsString().equalsIgnoreCase("left");
        boolean upright = json.has("upright") ? json.get("upright").getAsBoolean() : prop != null && prop.upright;
        float[] off = json.has("offset")
            ? floats(json.getAsJsonArray("offset"), 3)
            : (prop == null ? new float[3] : new float[]{prop.offX, prop.offY, prop.offZ});
        float[] rot = json.has("rotation")
            ? floats(json.getAsJsonArray("rotation"), 3)
            : (prop == null ? new float[3] : new float[]{prop.pitch, prop.yaw, prop.roll});
        Quaternionf rotation = new Quaternionf().rotationZYX((float)Math.toRadians(rot[2]), (float)Math.toRadians(rot[1]), (float)Math.toRadians(rot[0]));
        float appear = json.has("appear") ? json.get("appear").getAsFloat() : -1.0F;
        int wisps = json.has("wisps") ? json.get("wisps").getAsInt() : (prop != null && prop.smokes ? 8 : 0);
        if (wisps < 0) {
            throw new IllegalArgumentException("wisps must be >= 0");
        } else {
            float litFrom = 0.0F;
            float litTo = Float.MAX_VALUE;
            if (json.has("lit")) {
                JsonElement lit = json.get("lit");
                if (lit.isJsonArray()) {
                    float[] range = floats(lit.getAsJsonArray(), 2);
                    litFrom = range[0];
                    litTo = range[1];
                } else {
                    litFrom = lit.getAsFloat();
                }
            }

            float drop = json.has("drop") ? json.get("drop").getAsFloat() : -1.0F;
            float[] toss = json.has("toss") ? floats(json.getAsJsonArray("toss"), 3) : new float[]{0.04F, 0.03F, 0.05F};
            float gravity = json.has("gravity") ? Math.clamp(json.get("gravity").getAsFloat(), -0.2F, 0.2F) : 0.05F;
            float spin = json.has("spin") ? Math.clamp(json.get("spin").getAsFloat(), -90.0F, 90.0F) : Float.NaN;
            float grow = json.has("grow") ? Math.clamp(json.get("grow").getAsFloat(), 0.0F, 1.0F) : 0.0F;
            float vanish = json.has("vanish") ? Math.max(json.get("vanish").getAsFloat(), 0.0F) : -1.0F;
            List<EmoteEffects.Event> events = new ArrayList<>();
            if (json.has("events")) {
                for (JsonElement element : json.getAsJsonArray("events")) {
                    JsonObject o = element.getAsJsonObject();
                    if (!o.has("tick")) {
                        throw new IllegalArgumentException("event without tick");
                    }

                    String sound = o.has("sound") ? o.get("sound").getAsString() : null;
                    float volume = Math.clamp(o.has("volume") ? o.get("volume").getAsFloat() : 1.0F, 0.0F, 1.0F);
                    float pitch = Math.clamp(o.has("pitch") ? o.get("pitch").getAsFloat() : 1.0F, 0.5F, 2.0F);
                    String particle = o.has("particle") ? o.get("particle").getAsString() : null;
                    events.add(
                        new EmoteEffects.Event(
                            o.get("tick").getAsFloat(),
                            Math.clamp(o.has("puff") ? o.get("puff").getAsInt() : 0L, 0, 64),
                            Math.clamp(o.has("cloud") ? o.get("cloud").getAsInt() : 0L, 0, 16),
                            sound,
                            volume,
                            pitch,
                            particle,
                            Math.clamp(o.has("count") ? o.get("count").getAsInt() : 0L, 0, 64),
                            o.has("swap") && o.get("swap").getAsBoolean()
                        )
                    );
                }
            }

            return new EmoteEffects(
                prop,
                left,
                upright,
                new Vector3f(off[0], off[1], off[2]),
                rotation,
                appear,
                wisps,
                litFrom,
                litTo,
                drop,
                new Vector3f(toss[0], toss[1], toss[2]),
                gravity,
                spin,
                grow,
                vanish,
                List.copyOf(events)
            );
        }
    }

    private static float[] floats(JsonArray array, int count) {
        if (array.size() != count) {
            throw new IllegalArgumentException("expected " + count + " numbers, got " + array.size());
        } else {
            float[] out = new float[count];

            for (int i = 0; i < count; i++) {
                out[i] = array.get(i).getAsFloat();
            }

            return out;
        }
    }

    public EmotePropKind prop() {
        return this.prop;
    }

    public boolean leftHand() {
        return this.leftHand;
    }

    public boolean upright() {
        return this.upright;
    }

    public int wispInterval() {
        return this.wispInterval;
    }

    public float dropTick() {
        return this.dropTick;
    }

    public Vector3f toss() {
        return this.toss;
    }

    public float gravity() {
        return this.gravity;
    }

    public float spin() {
        return this.spin;
    }

    public float grow() {
        return this.grow;
    }

    public float vanish() {
        return this.vanish;
    }

    public List<EmoteEffects.Event> events() {
        return this.events;
    }

    public Quaternionf rotation() {
        return this.rotation;
    }

    public Vector3f offsetFor() {
        return this.leftHand ? new Vector3f(-this.offset.x, this.offset.y, this.offset.z) : new Vector3f(this.offset);
    }

    public boolean isLit(float tick) {
        return this.prop != null && tick >= this.litFrom && tick <= this.litTo;
    }

    public boolean isShown(float tick) {
        return this.prop != null && tick >= this.appearTick;
    }

    public float appearScale(float tick) {
        return this.appearTick < 0.0F ? 1.0F : Math.clamp((tick - this.appearTick) / 4.0F, 0.0F, 1.0F);
    }

    public record Event(float tick, int puff, int cloud, String sound, float volume, float pitch, String particle, int count, boolean swap) {
    }
}
