package bep.hax.util;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;

// 26.3 gave swing() an animation and a reset flag. The two-argument form of 26.2 is the same call
// with the default animation and no attack-strength reset, so only the v26_3 target re-spells it.
public final class BepCompat {
    private BepCompat() {
    }

    public static void swing(LivingEntity entity, InteractionHand hand) {
        entity.swing(hand, SwingAnimation.DEFAULT, false);
    }
}
