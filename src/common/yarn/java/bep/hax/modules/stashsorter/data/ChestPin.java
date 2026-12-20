package bep.hax.modules.stashsorter.data;

import net.minecraft.util.math.BlockPos;

public class ChestPin {
    public int x;
    public int y;
    public int z;
    public String dimension;
    public String groupKey;

    public ChestPin() {
    }

    public ChestPin(BlockPos pos, String dimension, String groupKey) {
        this.x = pos.getX();
        this.y = pos.getY();
        this.z = pos.getZ();
        this.dimension = dimension;
        this.groupKey = groupKey;
    }

    public BlockPos pos() {
        return new BlockPos(this.x, this.y, this.z);
    }

    public boolean matches(BlockPos pos, String dim) {
        return this.x == pos.getX() && this.y == pos.getY() && this.z == pos.getZ() && this.dimension.equals(dim);
    }
}
