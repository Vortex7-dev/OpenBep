package bep.hax.util.printer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

public final class PrinterTargetSearch {
    static final long TICK_BUDGET_NANOS = 3000000L;
    static final int WINDOW_CHUNKS = 64;
    private boolean active;
    private final List<PrinterTargetSearch.Entry> entries = new ArrayList<>();
    private int index;
    private Vec3 from;
    private double excludeSq;
    private int centerX;
    private int centerZ;
    private int loadedRadius;
    private PrinterTargetSearch.Filter filter;
    private PrinterTargetSearch.ColumnSkip columnSkip;
    private final MutableBlockPos pos = new MutableBlockPos();
    private BlockPos best;
    private double bestSq;
    private BlockPos pendingHint;
    private double pendingSq;
    private int pendingColumns;

    public PrinterTargetSearch() {
    }

    public boolean isActive() {
        return this.active;
    }

    public BlockPos target() {
        return this.best;
    }

    public BlockPos pendingHint() {
        return this.pendingHint;
    }

    public int pendingColumns() {
        return this.pendingColumns;
    }

    public void reset() {
        this.active = false;
        this.entries.clear();
        this.index = 0;
        this.from = null;
        this.filter = null;
        this.columnSkip = null;
        this.best = null;
        this.bestSq = Double.POSITIVE_INFINITY;
        this.pendingHint = null;
        this.pendingSq = Double.POSITIVE_INFINITY;
        this.pendingColumns = 0;
    }

    public void start(
        List<PrinterRegion> regions,
        Vec3 from,
        double excludeReach,
        int loadedRadius,
        PrinterTargetSearch.Filter filter,
        PrinterTargetSearch.ColumnSkip columnSkip
    ) {
        this.reset();
        Level world = MeteorClient.mc.level;
        if (world != null && !regions.isEmpty()) {
            this.from = from;
            this.excludeSq = excludeReach * excludeReach;
            this.filter = filter;
            this.columnSkip = columnSkip;
            this.loadedRadius = loadedRadius;
            BlockPos at = MeteorClient.mc.player.blockPosition();
            this.centerX = at.getX() >> 4;
            this.centerZ = at.getZ() >> 4;

            for (PrinterMaterialCount.Column c : PrinterMaterialCount.columns(
                regions, world.getMinY(), world.getMaxY(), this.centerX, this.centerZ, 64
            )) {
                this.entries.add(new PrinterTargetSearch.Entry(c, minDistanceSq(c.pieces, from)));
            }

            this.entries.sort(Comparator.comparingDouble(PrinterTargetSearch.Entry::minSq));
            this.active = true;
        }
    }

    public boolean tick() {
        if (!this.active) {
            return true;
        } else {
            Level world = MeteorClient.mc.level;
            if (world == null) {
                this.reset();
                return true;
            } else {
                long deadline = System.nanoTime() + 3000000L;

                while (this.index < this.entries.size()) {
                    PrinterTargetSearch.Entry e = this.entries.get(this.index);
                    if (e.minSq >= this.bestSq) {
                        break;
                    }

                    PrinterMaterialCount.Column c = e.column;
                    if (c.nextSection == Integer.MIN_VALUE && !this.resolve(world, c, e.minSq)) {
                        this.index++;
                    } else {
                        while (c.nextSection <= c.lastSection) {
                            this.searchSection(c, c.nextSection++);
                            if (System.nanoTime() >= deadline && c.nextSection <= c.lastSection) {
                                return false;
                            }
                        }

                        this.index++;
                        if (System.nanoTime() >= deadline) {
                            return false;
                        }
                    }
                }

                this.entries.clear();
                this.active = false;
                return true;
            }
        }
    }

    private boolean resolve(Level world, PrinterMaterialCount.Column c, double minSq) {
        boolean inWindow = Math.abs(c.chunkX - this.centerX) <= this.loadedRadius && Math.abs(c.chunkZ - this.centerZ) <= this.loadedRadius;
        c.chunk = inWindow ? world.getChunkSource().getChunkNow(c.chunkX, c.chunkZ) : null;
        c.schematic = c.chunk == null ? null : SchematicAccess.getSchematicChunk(c.chunkX, c.chunkZ);
        if (c.chunk != null && c.schematic != null) {
            int minY = Integer.MAX_VALUE;
            int maxY = Integer.MIN_VALUE;

            for (PrinterRegion p : c.pieces) {
                minY = Math.min(minY, p.minY());
                maxY = Math.max(maxY, p.maxY());
            }

            c.nextSection = minY >> 4;
            c.lastSection = maxY >> 4;
            return true;
        } else if (this.columnSkip.skip(c.chunkX, c.chunkZ)) {
            return false;
        } else {
            this.pendingColumns++;
            if (minSq < this.pendingSq) {
                this.pendingSq = minSq;
                this.pendingHint = closestPoint(c.pieces, this.from);
            }

            return false;
        }
    }

    private void searchSection(PrinterMaterialCount.Column column, int sectionY) {
        int y0 = sectionY << 4;
        int y1 = y0 + 15;
        LevelChunkSection target = column.schematic.getSection(column.schematic.getSectionIndex(y0));
        if (!target.hasOnlyAir()) {
            LevelChunkSection actual = column.chunk.getSection(column.chunk.getSectionIndex(y0));
            List<PrinterRegion> pieces = column.pieces;

            for (int i = 0; i < pieces.size(); i++) {
                PrinterRegion b = pieces.get(i);

                for (int y = Math.max(b.minY(), y0); y <= Math.min(b.maxY(), y1); y++) {
                    for (int z = b.minZ(); z <= b.maxZ(); z++) {
                        for (int x = b.minX(); x <= b.maxX(); x++) {
                            BlockState ts = target.getBlockState(x & 15, y & 15, z & 15);
                            if (!ts.isAir()) {
                                double dSq = this.from.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
                                if (!(dSq <= this.excludeSq) && !(dSq >= this.bestSq) && (i <= 0 || !PrinterMaterialCount.coveredBefore(pieces, i, x, y, z))) {
                                    this.pos.set(x, y, z);
                                    if (SchematicAccess.isWithinRenderLayers(this.pos)
                                        && this.filter.buildable(this.pos, ts, actual.getBlockState(x & 15, y & 15, z & 15))) {
                                        this.best = this.pos.immutable();
                                        this.bestSq = dSq;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    static double minDistanceSq(List<PrinterRegion> pieces, Vec3 from) {
        double best = Double.POSITIVE_INFINITY;

        for (PrinterRegion p : pieces) {
            best = Math.min(best, boxDistanceSq(p, from));
        }

        return best;
    }

    static double boxDistanceSq(PrinterRegion p, Vec3 from) {
        double dx = Math.max(Math.max(p.minX() - from.x, 0.0), from.x - (p.maxX() + 1));
        double dy = Math.max(Math.max(p.minY() - from.y, 0.0), from.y - (p.maxY() + 1));
        double dz = Math.max(Math.max(p.minZ() - from.z, 0.0), from.z - (p.maxZ() + 1));
        return dx * dx + dy * dy + dz * dz;
    }

    static BlockPos closestPoint(List<PrinterRegion> pieces, Vec3 from) {
        PrinterRegion nearest = pieces.get(0);
        double nearestSq = Double.POSITIVE_INFINITY;

        for (PrinterRegion p : pieces) {
            double d = boxDistanceSq(p, from);
            if (d < nearestSq) {
                nearestSq = d;
                nearest = p;
            }
        }

        int x = (int)Math.floor(Math.max((double)nearest.minX(), Math.min(from.x, nearest.maxX() + 0.999)));
        int z = (int)Math.floor(Math.max((double)nearest.minZ(), Math.min(from.z, nearest.maxZ() + 0.999)));
        return new BlockPos(x, (int)Math.floor(from.y), z);
    }

    public interface ColumnSkip {
        boolean skip(int chunkX, int chunkZ);
    }

    record Entry(PrinterMaterialCount.Column column, double minSq) {
    }

    public interface Filter {
        boolean buildable(BlockPos targetPos, BlockState required, BlockState actual);
    }
}
