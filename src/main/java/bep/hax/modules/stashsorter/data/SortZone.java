package bep.hax.modules.stashsorter.data;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

public class SortZone {
    public String categoryId;
    public SortZone.ZoneRole role;
    public String dimension;
    public int x1;
    public int y1;
    public int z1;
    public int x2;
    public int y2;
    public int z2;

    public SortZone() {
    }

    public SortZone(String categoryId, SortZone.ZoneRole role, String dimension, BlockPos corner1, BlockPos corner2) {
        this.categoryId = categoryId;
        this.role = role;
        this.dimension = dimension;
        this.x1 = corner1.getX();
        this.y1 = corner1.getY();
        this.z1 = corner1.getZ();
        this.x2 = corner2.getX();
        this.y2 = corner2.getY();
        this.z2 = corner2.getZ();
    }

    public int minX() {
        return Math.min(this.x1, this.x2);
    }

    public int maxX() {
        return Math.max(this.x1, this.x2);
    }

    public int minZ() {
        return Math.min(this.z1, this.z2);
    }

    public int maxZ() {
        return Math.max(this.z1, this.z2);
    }

    public Box box(int worldMinY, int worldMaxY) {
        return new Box(this.minX(), worldMinY, this.minZ(), this.maxX() + 1.0, worldMaxY + 1.0, this.maxZ() + 1.0);
    }

    public boolean contains(BlockPos pos) {
        return pos.getX() >= this.minX() && pos.getX() <= this.maxX() && pos.getZ() >= this.minZ() && pos.getZ() <= this.maxZ();
    }

    public String footprint() {
        return this.maxX() - this.minX() + 1 + "x" + (this.maxZ() - this.minZ() + 1);
    }

    public String corners() {
        return this.minX() + ", " + this.minZ() + " -> " + this.maxX() + ", " + this.maxZ();
    }

    public static enum ZoneRole {
        SOURCE,
        DESTINATION;

        private ZoneRole() {
        }
    }
}
