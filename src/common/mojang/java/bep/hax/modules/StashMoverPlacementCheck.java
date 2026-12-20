package bep.hax.modules;

import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;

final class StashMoverPlacementCheck {
    private StashMoverPlacementCheck() {
    }

    static boolean sameFace(BlockHitResult expected, BlockHitResult actual) {
        return actual.getType() == Type.BLOCK
            && !actual.isInside()
            && actual.getBlockPos().equals(expected.getBlockPos())
            && actual.getDirection() == expected.getDirection();
    }
}
