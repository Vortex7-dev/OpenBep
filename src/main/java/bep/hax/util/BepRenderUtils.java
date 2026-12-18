package bep.hax.util;

import meteordevelopment.meteorclient.renderer.ShapeMode;

public class BepRenderUtils {
    public BepRenderUtils() {
    }

    /**
     * Maps the two booleans to Meteor's shape mode. Returns {@code null} when neither is on:
     * callers MUST null-check before handing the result to the renderer.
     */
    public static ShapeMode shapeMode(boolean fill, boolean outline) {
        if (fill && outline) {
            return ShapeMode.Both;
        } else if (fill) {
            return ShapeMode.Sides;
        } else {
            return outline ? ShapeMode.Lines : null;
        }
    }
}
