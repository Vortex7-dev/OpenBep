package bep.hax.util;

import bep.hax.modules.ElytraBounce;
import bep.hax.modules.ElytraMace;
import meteordevelopment.meteorclient.systems.modules.Modules;

/**
 * Which sibling module currently owns the glide. Both ControlFly and GrimGlide have to stand aside for
 * ElytraBounce's auto-jump and for ElytraMace's dive: each of them decides the look and the look only, so
 * a second module steering the same tick would fight for the rotation owner and change what goes on the wire.
 */
public final class GlideOwnership {
    private GlideOwnership() {
    }

    public static boolean bounceOwnsGlide() {
        ElytraBounce bounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
        return bounce != null && bounce.isActive() && bounce.enabled() && bounce.shouldAutoJump();
    }

    public static boolean diveOwnsFlight() {
        ElytraMace mace = (ElytraMace)Modules.get().get(ElytraMace.class);
        return mace != null && mace.isActive() && mace.isFlying();
    }
}
