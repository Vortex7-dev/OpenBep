package bep.hax.modules;

import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult.Type;

final class StashMoverPlacementCheck {
    private StashMoverPlacementCheck() {
    }

    static boolean sameFace(BlockHitResult expected, BlockHitResult actual) {
        return actual.getType() == Type.BLOCK
            && !actual.isInsideBlock()
            && actual.getBlockPos().equals(expected.getBlockPos())
            && actual.getSide() == expected.getSide();
    }
}
