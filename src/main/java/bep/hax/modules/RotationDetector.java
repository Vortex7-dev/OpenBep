package bep.hax.modules;

import bep.hax.Bep;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public class RotationDetector extends Module {
    private final SettingGroup sgBlocks = this.settings.getDefaultGroup();
    private final SettingGroup sgFilters = this.settings.createGroup("Filters");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final SettingGroup sgPerformance = this.settings.createGroup("Performance");
    private final Setting<Boolean> detectLogs = this.sgBlocks
        .add(((Builder)((Builder)((Builder)new Builder().name("logs")).description("Trees only generate vertical logs.")).defaultValue(true)).build());
    private final Setting<Boolean> detectBasalt = this.sgBlocks
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("basalt")).description("Basalt deltas/pillars only generate vertical.")).defaultValue(true))
                .build()
        );
    private final Setting<Boolean> detectPurpur = this.sgBlocks
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("purpur-pillars")).description("End cities only generate vertical purpur pillars."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> detectHayBlocks = this.sgBlocks
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("hay-blocks")).description("Village hay bales only generate vertical.")).defaultValue(true))
                .build()
        );
    private final Setting<Integer> minY = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("min-y"))
                        .description("Minimum Y level to scan."))
                    .defaultValue(-64))
                .sliderRange(-64, 320)
                .build()
        );
    private final Setting<Integer> maxY = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-y"))
                        .description("Maximum Y level to scan."))
                    .defaultValue(320))
                .sliderRange(-64, 320)
                .build()
        );
    private final Setting<Boolean> ignoreNearAir = this.sgFilters
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("ignore-near-air")).description("Ignore blocks with air above. Filters surface builds."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> airCheckDistance = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("air-check-distance"))
                            .description("Blocks above to check for air."))
                        .defaultValue(5))
                    .min(1)
                    .sliderRange(1, 20)
                    .visible(this.ignoreNearAir::get))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How the shapes are rendered."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("side-color"))
                    .description("Side color for detected blocks."))
                .defaultValue(new SettingColor(255, 0, 0, 40))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("line-color"))
                    .description("Line color for detected blocks."))
                .defaultValue(new SettingColor(255, 0, 0, 200))
                .build()
        );
    private final Setting<Integer> renderDistance = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("render-distance"))
                        .description("Maximum render distance."))
                    .defaultValue(256))
                .min(16)
                .sliderRange(16, 512)
                .build()
        );
    private final Setting<Integer> chunksPerTick = this.sgPerformance
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("chunks-per-tick"))
                        .description("Chunks to scan per tick."))
                    .defaultValue(4))
                .min(1)
                .sliderRange(1, 16)
                .build()
        );
    private final Setting<Integer> maxCacheSize = this.sgPerformance
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-cache-size"))
                        .description("Maximum cached chunks."))
                    .defaultValue(4000))
                .min(100)
                .sliderRange(100, 10000)
                .build()
        );
    private final Map<Long, Set<BlockPos>> chunkCache = new ConcurrentHashMap<>();
    private final Set<Long> pendingChunks = Collections.synchronizedSet(new LinkedHashSet<>());
    private int totalDetected = 0;
    private ClientLevel cacheLevel;

    public RotationDetector() {
        super(Bep.HUNT_CATEGORY, "rotation-detector", "Detects horizontal blocks that only spawn vertical naturally.");
    }

    public void onActivate() {
        this.chunkCache.clear();
        this.pendingChunks.clear();
        this.totalDetected = 0;
        this.cacheLevel = this.mc.level;
        if (this.mc.level != null && this.mc.player != null) {
            int viewDist = (Integer)this.mc.options.renderDistance().get();
            ChunkPos playerChunk = ChunkPos.containing(this.mc.player.blockPosition());

            for (int dx = -viewDist; dx <= viewDist; dx++) {
                for (int dz = -viewDist; dz <= viewDist; dz++) {
                    int cx = playerChunk.x() + dx;
                    int cz = playerChunk.z() + dz;
                    if (this.mc.level.getChunk(cx, cz, ChunkStatus.FULL, false) != null) {
                        this.pendingChunks.add(ChunkPos.pack(cx, cz));
                    }
                }
            }
        }
    }

    public void onDeactivate() {
        this.chunkCache.clear();
        this.pendingChunks.clear();
        this.totalDetected = 0;
        this.cacheLevel = null;
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        this.syncLevel();
        long key = ChunkPos.pack(event.chunk().getPos().x(), event.chunk().getPos().z());
        this.chunkCache.remove(key);
        this.pendingChunks.add(key);
    }

    @EventHandler
    private void onTick(Post event) {
        this.syncLevel();
        if (this.mc.level != null && this.mc.player != null && !this.pendingChunks.isEmpty()) {
            int processed = 0;
            Iterator<Long> iter = this.pendingChunks.iterator();

            while (iter.hasNext() && processed < this.chunksPerTick.get()) {
                long key = iter.next();
                iter.remove();
                ChunkAccess chunk = this.mc.level.getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), ChunkStatus.FULL, false);
                if (chunk != null) {
                    Set<BlockPos> detected = this.scanChunk(chunk);
                    if (!detected.isEmpty()) {
                        this.chunkCache.put(key, detected);
                    } else {
                        this.chunkCache.remove(key);
                    }

                    processed++;
                }
            }

            this.enforceCacheLimit();
            this.updateCount();
        }
    }

    private Set<BlockPos> scanChunk(ChunkAccess chunk) {
        Set<BlockPos> detected = new HashSet<>();
        if (this.mc.level == null) {
            return detected;
        } else {
            ChunkPos chunkPos = chunk.getPos();
            int startX = chunkPos.getMinBlockX();
            int startZ = chunkPos.getMinBlockZ();
            int scanMinY = Math.max((Integer)this.minY.get(), this.mc.level.getMinY());
            int scanMaxY = Math.min((Integer)this.maxY.get(), this.mc.level.getMaxY());
            MutableBlockPos pos = new MutableBlockPos();

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = scanMinY; y <= scanMaxY; y++) {
                        pos.set(startX + x, y, startZ + z);
                        BlockState state = chunk.getBlockState(pos);
                        if (!state.isAir() && this.isHorizontalUnnatural(state) && (!(Boolean)this.ignoreNearAir.get() || !this.hasAirAbove(pos))) {
                            detected.add(pos.immutable());
                        }
                    }
                }
            }

            return detected;
        }
    }

    private boolean isHorizontalUnnatural(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.AXIS)) {
            return false;
        } else {
            Axis axis = (Axis)state.getValue(BlockStateProperties.AXIS);
            if (axis == Axis.Y) {
                return false;
            } else {
                Block block = state.getBlock();
                if ((Boolean)this.detectLogs.get() && this.isLog(block)) {
                    return true;
                } else if ((Boolean)this.detectBasalt.get() && this.isBasalt(block)) {
                    return true;
                } else {
                    return this.detectPurpur.get() && block == Blocks.PURPUR_PILLAR
                        ? true
                        : (Boolean)this.detectHayBlocks.get() && block == Blocks.HAY_BLOCK;
                }
            }
        }
    }

    private boolean isLog(Block block) {
        return block == Blocks.SPRUCE_LOG
            || block == Blocks.BIRCH_LOG
            || block == Blocks.JUNGLE_LOG
            || block == Blocks.ACACIA_LOG
            || block == Blocks.DARK_OAK_LOG
            || block == Blocks.MANGROVE_LOG
            || block == Blocks.CHERRY_LOG
            || block == Blocks.PALE_OAK_LOG
            || block == Blocks.CRIMSON_STEM
            || block == Blocks.WARPED_STEM;
    }

    private boolean isBasalt(Block block) {
        return block == Blocks.BASALT || block == Blocks.POLISHED_BASALT;
    }

    private boolean hasAirAbove(BlockPos pos) {
        if (this.mc.level == null) {
            return false;
        } else {
            MutableBlockPos check = new MutableBlockPos();
            int distance = (Integer)this.airCheckDistance.get();

            for (int dy = 1; dy <= distance; dy++) {
                check.set(pos.getX(), pos.getY() + dy, pos.getZ());
                if (this.mc.level.getBlockState(check).isAir()) {
                    return true;
                }
            }

            return false;
        }
    }

    private double chunkDistSq(long key, double px, double pz) {
        double dx = ChunkPos.getX(key) * 16 + 8 - px;
        double dz = ChunkPos.getZ(key) * 16 + 8 - pz;
        return dx * dx + dz * dz;
    }

    private void enforceCacheLimit() {
        int excess = this.chunkCache.size() - (Integer)this.maxCacheSize.get();
        if (excess > 0) {
            if (this.mc.player == null) {
                for (Iterator<Long> iter = this.chunkCache.keySet().iterator(); excess > 0 && iter.hasNext(); excess--) {
                    iter.next();
                    iter.remove();
                }
            } else {
                double px = this.mc.player.getX();
                double pz = this.mc.player.getZ();
                PriorityQueue<Long> farthest = new PriorityQueue<>(Comparator.comparingDouble(keyx -> this.chunkDistSq(keyx, px, pz)));

                for (long key : this.chunkCache.keySet()) {
                    if (farthest.size() < excess) {
                        farthest.add(key);
                    } else if (this.chunkDistSq(key, px, pz) > this.chunkDistSq(farthest.peek(), px, pz)) {
                        farthest.poll();
                        farthest.add(key);
                    }
                }

                for (long keyx : farthest) {
                    this.chunkCache.remove(keyx);
                }
            }
        }
    }

    private void syncLevel() {
        if (this.mc.level != this.cacheLevel) {
            this.cacheLevel = this.mc.level;
            this.chunkCache.clear();
            this.pendingChunks.clear();
            this.totalDetected = 0;
        }
    }

    private void updateCount() {
        this.totalDetected = 0;

        for (Set<BlockPos> blocks : this.chunkCache.values()) {
            this.totalDetected = this.totalDetected + blocks.size();
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        this.syncLevel();
        if (this.mc.level != null && this.mc.player != null) {
            double maxDistSq = (Integer)this.renderDistance.get() * (Integer)this.renderDistance.get();
            double chunkCullDist = (Integer)this.renderDistance.get() + 16;
            double chunkCullDistSq = chunkCullDist * chunkCullDist;
            double px = this.mc.player.getX();
            double py = this.mc.player.getY();
            double pz = this.mc.player.getZ();
            Color side = new Color((Color)this.sideColor.get());
            Color line = new Color((Color)this.lineColor.get());

            for (Entry<Long, Set<BlockPos>> entry : this.chunkCache.entrySet()) {
                if (!(this.chunkDistSq(entry.getKey(), px, pz) > chunkCullDistSq)) {
                    for (BlockPos pos : entry.getValue()) {
                        double dx = pos.getX() + 0.5 - px;
                        double dy = pos.getY() + 0.5 - py;
                        double dz = pos.getZ() + 0.5 - pz;
                        if (!(dx * dx + dy * dy + dz * dz > maxDistSq)) {
                            event.renderer.box(pos, side, line, (ShapeMode)this.shapeMode.get(), 0);
                        }
                    }
                }
            }
        }
    }

    public String getInfoString() {
        return String.valueOf(this.totalDetected);
    }
}
