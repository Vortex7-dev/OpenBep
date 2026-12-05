package bep.hax.util.printer;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class PrinterMaterialCount {
    static final long TICK_BUDGET_NANOS = 1000000L;
    static final int PASS_GAP_TICKS = 20;
    static final long PAUSE_NANOS = 5000000000L;
    private List<PrinterMaterial> remaining = List.of();
    private List<PrinterMaterial> restock = List.of();
    private boolean completed;
    private boolean placement;
    private boolean outsideHeight;
    private int countedChunks;
    private int pendingChunks;
    private WeakReference<Level> resultWorld = new WeakReference<>(null);
    private boolean passActive;
    private final ArrayDeque<PrinterMaterialCount.Column> pending = new ArrayDeque<>();
    private int passOutside;
    private final Object2IntOpenHashMap<BlockState> total = new Object2IntOpenHashMap();
    private final Object2IntOpenHashMap<BlockState> missing = new Object2IntOpenHashMap();
    private int passCounted;
    private int passPending;
    private WeakReference<Level> passWorld = new WeakReference<>(null);
    private List<PrinterRegion> lastRegions = List.of();
    private int gapTicks;
    private long lastTickNanos;

    public PrinterMaterialCount() {
    }

    public List<PrinterMaterial> remaining() {
        return this.remaining;
    }

    public List<PrinterMaterial> restock() {
        return this.restock;
    }

    public boolean completed() {
        return this.completed;
    }

    public boolean hasPlacement() {
        return this.placement;
    }

    public boolean outsideHeight() {
        return this.outsideHeight;
    }

    public int countedChunks() {
        return this.countedChunks;
    }

    public int pendingChunks() {
        return this.pendingChunks;
    }

    public void reset() {
        this.clearResults();
        this.placement = false;
        this.outsideHeight = false;
        this.abandonPass();
        this.lastRegions = List.of();
        this.gapTicks = 0;
        this.lastTickNanos = 0L;
    }

    public void tick() {
        Level world = MeteorClient.mc.level;
        if (world == null) {
            this.reset();
        } else {
            if (this.completed && this.resultWorld.get() != world) {
                this.clearResults();
            }

            long now = System.nanoTime();
            boolean paused = this.lastTickNanos != 0L && now - this.lastTickNanos > 5000000000L;
            this.lastTickNanos = now;
            List<PrinterRegion> regions = SchematicAccess.getCountRegions();
            if (paused || !regions.equals(this.lastRegions) || this.passActive && this.passWorld.get() != world) {
                this.abandonPass();
                this.clearResults();
                this.gapTicks = 0;
            }

            if (!this.passActive) {
                if (this.gapTicks > 0) {
                    this.gapTicks--;
                    return;
                }

                this.startPass(world, regions);
                if (!this.passActive) {
                    return;
                }
            }

            long deadline = System.nanoTime() + 1000000L;

            PrinterMaterialCount.Column column;
            while ((column = this.pending.peek()) != null && this.count(world, column, deadline)) {
                this.pending.poll();
                if (System.nanoTime() >= deadline) {
                    break;
                }
            }

            if (this.pending.isEmpty()) {
                this.finishPass(world);
            }
        }
    }

    private void startPass(Level world, List<PrinterRegion> regions) {
        this.lastRegions = regions;
        this.placement = !regions.isEmpty();
        this.outsideHeight = false;
        if (!this.placement) {
            this.gapTicks = 20;
        } else {
            BlockPos at = MeteorClient.mc.player.blockPosition();
            int px = at.getX() >> 4;
            int pz = at.getZ() >> 4;
            int radius = (Integer)MeteorClient.mc.options.renderDistance().get() + 1;
            List<PrinterMaterialCount.Column> columns = columns(regions, world.getMinY(), world.getMaxY(), px, pz, radius);
            int outside = columnsOutside(regions, world.getMinY(), world.getMaxY(), px, pz, radius);
            if (columns.isEmpty() && outside == 0) {
                this.outsideHeight = true;
                this.gapTicks = 20;
            } else {
                columns.sort(Comparator.comparingLong(c -> {
                    long dx = c.chunkX - px;
                    long dz = c.chunkZ - pz;
                    return dx * dx + dz * dz;
                }));
                this.pending.addAll(columns);
                this.passOutside = outside;
                this.passWorld = new WeakReference<>(world);
                this.passActive = true;
            }
        }
    }

    private void finishPass(Level world) {
        this.remaining = SchematicAccess.toMaterials(this.total, this.missing);
        List<PrinterMaterial> short_ = new ArrayList<>();

        for (PrinterMaterial m : this.remaining) {
            if (m.restock() > 0) {
                short_.add(m);
            }
        }

        short_.sort(Comparator.comparingInt(PrinterMaterial::restock).reversed());
        this.restock = List.copyOf(short_);
        this.countedChunks = this.passCounted;
        this.pendingChunks = this.passPending + this.passOutside;
        this.completed = true;
        this.resultWorld = new WeakReference<>(world);
        this.abandonPass();
        this.gapTicks = 20;
    }

    private void clearResults() {
        this.remaining = List.of();
        this.restock = List.of();
        this.completed = false;
        this.countedChunks = 0;
        this.pendingChunks = 0;
        this.resultWorld = new WeakReference<>(null);
    }

    private void abandonPass() {
        this.passActive = false;
        this.pending.clear();
        this.passOutside = 0;
        this.total.clear();
        this.missing.clear();
        this.passCounted = 0;
        this.passPending = 0;
        this.passWorld = new WeakReference<>(null);
    }

    private boolean count(Level world, PrinterMaterialCount.Column column, long deadline) {
        if (column.nextSection == Integer.MIN_VALUE) {
            column.chunk = world.getChunkSource().getChunkNow(column.chunkX, column.chunkZ);
            column.schematic = column.chunk == null ? null : SchematicAccess.getSchematicChunk(column.chunkX, column.chunkZ);
            if (column.chunk == null || column.schematic == null) {
                this.passPending++;
                return true;
            }

            this.passCounted++;
            int minY = Integer.MAX_VALUE;
            int maxY = Integer.MIN_VALUE;

            for (PrinterRegion p : column.pieces) {
                minY = Math.min(minY, p.minY());
                maxY = Math.max(maxY, p.maxY());
            }

            column.nextSection = minY >> 4;
            column.lastSection = maxY >> 4;
        }

        MutableBlockPos pos = new MutableBlockPos();

        while (column.nextSection <= column.lastSection) {
            this.countSection(column, column.nextSection++, pos);
            if (System.nanoTime() >= deadline && column.nextSection <= column.lastSection) {
                return false;
            }
        }

        return true;
    }

    private void countSection(PrinterMaterialCount.Column column, int sectionY, MutableBlockPos pos) {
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
                            if (i <= 0 || !coveredBefore(pieces, i, x, y, z)) {
                                BlockState ts = target.getBlockState(x & 15, y & 15, z & 15);
                                if (!ts.isAir()) {
                                    pos.set(x, y, z);
                                    BlockState key = ts.hasProperty(BlockStateProperties.WATERLOGGED) ? (BlockState)ts.setValue(BlockStateProperties.WATERLOGGED, false) : ts;
                                    if (this.total.addTo(key, 1) == 0) {
                                        SchematicAccess.getRequiredItem(key, pos);
                                    }

                                    if (!PlacementSolver.statesMatch(ts, actual.getBlockState(x & 15, y & 15, z & 15), pos)) {
                                        this.missing.addTo(key, 1);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    static boolean coveredBefore(List<PrinterRegion> pieces, int index, int x, int y, int z) {
        for (int j = 0; j < index; j++) {
            if (pieces.get(j).contains(x, y, z)) {
                return true;
            }
        }

        return false;
    }

    static long columnKey(int chunkX, int chunkZ) {
        return (long)chunkX << 32 | chunkZ & 4294967295L;
    }

    static List<PrinterMaterialCount.Column> columns(List<PrinterRegion> regions, int minY, int maxY, int centerX, int centerZ, int radius) {
        Map<Long, PrinterMaterialCount.Column> byColumn = new LinkedHashMap<>();

        for (PrinterRegion r : regions) {
            int lowY = Math.max(r.minY(), minY);
            int highY = Math.min(r.maxY(), maxY);
            if (lowY <= highY) {
                for (int cx = Math.max(r.minX() >> 4, centerX - radius); cx <= Math.min(r.maxX() >> 4, centerX + radius); cx++) {
                    for (int cz = Math.max(r.minZ() >> 4, centerZ - radius); cz <= Math.min(r.maxZ() >> 4, centerZ + radius); cz++) {
                        PrinterRegion piece = new PrinterRegion(
                            Math.max(r.minX(), cx << 4),
                            lowY,
                            Math.max(r.minZ(), cz << 4),
                            Math.min(r.maxX(), (cx << 4) + 15),
                            highY,
                            Math.min(r.maxZ(), (cz << 4) + 15)
                        );
                        int fx = cx;
                        int fz = cz;
                        byColumn.computeIfAbsent(columnKey(cx, cz), k -> new PrinterMaterialCount.Column(fx, fz, new ArrayList<>(1))).pieces.add(piece);
                    }
                }
            }
        }

        return new ArrayList<>(byColumn.values());
    }

    static int columnsOutside(List<PrinterRegion> regions, int minY, int maxY, int centerX, int centerZ, int radius) {
        long outside = 0L;

        for (PrinterRegion r : regions) {
            if (Math.max(r.minY(), minY) <= Math.min(r.maxY(), maxY)) {
                long all = (long)((r.maxX() >> 4) - (r.minX() >> 4) + 1) * ((r.maxZ() >> 4) - (r.minZ() >> 4) + 1);
                long insideX = Math.max(0, Math.min(r.maxX() >> 4, centerX + radius) - Math.max(r.minX() >> 4, centerX - radius) + 1);
                long insideZ = Math.max(0, Math.min(r.maxZ() >> 4, centerZ + radius) - Math.max(r.minZ() >> 4, centerZ - radius) + 1);
                outside += all - insideX * insideZ;
            }
        }

        return (int)Math.min(outside, 2147483647L);
    }

    static final class Column {
        static final int UNRESOLVED = Integer.MIN_VALUE;
        final int chunkX;
        final int chunkZ;
        final List<PrinterRegion> pieces;
        int nextSection = Integer.MIN_VALUE;
        int lastSection;
        LevelChunk chunk;
        LevelChunk schematic;

        Column(int chunkX, int chunkZ, List<PrinterRegion> pieces) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.pieces = pieces;
        }
    }
}
