package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.BlockUpdateEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

public class CaveAirESP extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgDetection = this.settings.createGroup("Detection");
    private final SettingGroup sgCaveAir = this.settings.createGroup("Cave Air Render");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<Boolean> overworld = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("overworld")).description("Scan in the Overworld")).defaultValue(true)).build());
    private final Setting<Boolean> nether = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("nether")).description("Scan in the Nether")).defaultValue(true)).build());
    private final Setting<Boolean> end = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("end")).description("Scan in the End")).defaultValue(false)).build());
    private final Setting<Integer> minY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("min-y"))
                        .description("Minimum Y level to scan"))
                    .defaultValue(-60))
                .sliderRange(-64, 320)
                .build()
        );
    private final Setting<Integer> maxY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-y"))
                        .description("Maximum Y level to scan"))
                    .defaultValue(128))
                .sliderRange(-64, 320)
                .build()
        );
    private final Setting<Integer> renderDistance = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("render-distance"))
                        .description("Maximum distance to render"))
                    .defaultValue(128))
                .sliderRange(16, 256)
                .build()
        );
    private final Setting<Boolean> highlightAllAirInCave = this.sgDetection
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("highlight-all-air-in-cave"))
                        .description("Highlight every regular AIR block that is inside a CAVE_AIR region"))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> maxPortalWidth = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-portal-width"))
                        .description("Maximum portal width (outer frame). Vanilla and AutoPortal portals are exactly 4; raise only for custom-built portals."))
                    .defaultValue(4))
                .sliderRange(4, 23)
                .build()
        );
    private final Setting<Integer> maxPortalHeight = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-portal-height"))
                        .description("Maximum portal height (outer frame). Vanilla and AutoPortal portals are exactly 5; raise only for custom-built portals."))
                    .defaultValue(5))
                .sliderRange(5, 23)
                .build()
        );
    private final Setting<Boolean> pondSandwichCheck = this.sgDetection
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("pond-sandwich-check"))
                        .description("Require cave air or solid blocks on both faces of the plane, rejecting walls between regular caves and cave-air ponds."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> maxOpenFaces = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("max-open-faces"))
                            .description("Percent of plane cells allowed to have regular air in front/behind (tolerates mined access tunnels)"))
                        .defaultValue(15))
                    .sliderRange(0, 100)
                    .visible(this.pondSandwichCheck::get))
                .build()
        );
    private final Setting<Boolean> floorCheck = this.sgDetection
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("floor-check"))
                        .description(
                            "Require solid support under the bottom row. Only for naturally generated portals; keep off for air-placed player portals."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> minFloorPercent = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-floor-percent"))
                            .description("Percent of bottom-row cells that must have a solid block below"))
                        .defaultValue(75))
                    .sliderRange(0, 100)
                    .visible(this.floorCheck::get))
                .build()
        );
    private final Setting<Boolean> showAllCaveAir = this.sgCaveAir
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("show-all-cave-air")).description("Render all cave air blocks (merged into large boxes)"))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> caveAirRenderDist = this.sgCaveAir
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("cave-air-render-distance"))
                            .description("Max distance to render cave air"))
                        .defaultValue(64))
                    .sliderRange(16, 256)
                    .visible(this.showAllCaveAir::get))
                .build()
        );
    private final Setting<SettingColor> caveAirFillColor = this.sgCaveAir
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("cave-air-fill"))
                        .description("Fill color for cave air"))
                    .defaultValue(new SettingColor(50, 150, 255, 30))
                    .visible(this.showAllCaveAir::get))
                .build()
        );
    private final Setting<SettingColor> caveAirLineColor = this.sgCaveAir
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("cave-air-line"))
                        .description("Outline color for cave air"))
                    .defaultValue(new SettingColor(50, 150, 255, 80))
                    .visible(this.showAllCaveAir::get))
                .build()
        );
    private final Setting<ShapeMode> caveAirShapeMode = this.sgCaveAir
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("cave-air-shape"))
                            .description("How to render cave air boxes"))
                        .defaultValue(ShapeMode.Both))
                    .visible(this.showAllCaveAir::get))
                .build()
        );
    private final Setting<SettingColor> disturbanceColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("disturbance-color"))
                    .description("Color for detected disturbances"))
                .defaultValue(new SettingColor(255, 50, 50, 150))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("line-color"))
                    .description("Outline color for disturbances"))
                .defaultValue(new SettingColor(255, 100, 100, 255))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How to render disturbance boxes"))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<Boolean> renderBeacon = this.sgRender
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("beacon")).description("Draw vertical beacon line above portal detections")).defaultValue(true))
                .build()
        );
    private final Setting<Integer> beaconHeight = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("beacon-height"))
                            .description("Height of beacon line"))
                        .defaultValue(64))
                    .sliderRange(8, 128)
                    .visible(this.renderBeacon::get))
                .build()
        );
    private final Setting<Boolean> portalDetectionSound = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("portal-detection-sound"))
                        .description("Play a sound when a portal-shaped disturbance is detected"))
                    .defaultValue(true))
                .build()
        );
    private final Map<Long, CaveAirESP.ChunkData> chunkCache = new ConcurrentHashMap<>();
    private final Set<Long> pendingChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> processingChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> notifiedPortals = ConcurrentHashMap.newKeySet();
    private final Long2LongMap lastScanMs = new Long2LongOpenHashMap();
    private static final long RESCAN_MIN_MS = 5000L;
    private ExecutorService scanExecutor;
    private volatile int scanGeneration;
    private int tick;
    private volatile List<CaveAirESP.RenderCluster> renderClusters = Collections.emptyList();
    private volatile List<CaveAirESP.RenderBox> renderCaveAir = Collections.emptyList();
    private volatile List<CaveAirESP.RenderBox> renderAirInCave = Collections.emptyList();
    private static final int[][] OFFSETS = new int[][]{{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};
    private static final int[][] NEIGHBOR_CHUNKS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final byte PROBE_YES = 1;
    private static final byte PROBE_NO = 2;
    private static final byte PROBE_NO_UNLOADED = 3;
    private static final int SCANS_PER_PASS = 4;

    public CaveAirESP() {
        super(Bep.HUNT_CATEGORY, "cave-air", "Detects portal-shaped disturbances in cave air");
    }

    private boolean isDimensionEnabled() {
        if (this.mc.level == null) {
            return false;
        } else {
            ResourceKey<Level> key = this.mc.level.dimension();
            if (key == Level.OVERWORLD) {
                return (Boolean)this.overworld.get();
            } else if (key == Level.NETHER) {
                return (Boolean)this.nether.get();
            } else {
                return key == Level.END ? (Boolean)this.end.get() : false;
            }
        }
    }

    public void onActivate() {
        this.scanGeneration++;
        this.chunkCache.clear();
        this.pendingChunks.clear();
        this.processingChunks.clear();
        this.notifiedPortals.clear();
        this.lastScanMs.clear();
        this.renderClusters = Collections.emptyList();
        this.renderCaveAir = Collections.emptyList();
        this.renderAirInCave = Collections.emptyList();
        this.tick = 0;
        this.scanExecutor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "CaveAirESP-Scan");
            t.setDaemon(true);
            t.setPriority(1);
            return t;
        });
        if (BepSettings.debug()) {
            this.info("CaveAirESP activated", new Object[0]);
        }
    }

    public void onDeactivate() {
        this.scanGeneration++;
        if (this.scanExecutor != null) {
            this.scanExecutor.shutdownNow();
            this.scanExecutor = null;
        }

        this.chunkCache.clear();
        this.pendingChunks.clear();
        this.processingChunks.clear();
        this.notifiedPortals.clear();
        this.lastScanMs.clear();
        this.renderClusters = Collections.emptyList();
        this.renderCaveAir = Collections.emptyList();
        this.renderAirInCave = Collections.emptyList();
    }

    private void rebuildClusterCache() {
        if (this.mc.player != null) {
            Vec3 playerPos = this.mc.player.getEyePosition();
            int rdist = (Integer)this.renderDistance.get();
            int rdistSq = rdist * rdist;
            List<CaveAirESP.RenderCluster> newClusters = new ArrayList<>();
            List<CaveAirESP.RenderBox> newAirInCave = new ArrayList<>();

            for (Long key : this.chunkCache.keySet()) {
                CaveAirESP.ChunkData data = this.chunkCache.get(key);
                if (data != null) {
                    double chunkCenterX = data.chunkX * 16 + 8;
                    double chunkCenterZ = data.chunkZ * 16 + 8;
                    double chunkDistSq = (playerPos.x - chunkCenterX) * (playerPos.x - chunkCenterX)
                        + (playerPos.z - chunkCenterZ) * (playerPos.z - chunkCenterZ);
                    if (!(chunkDistSq > rdistSq * 4)) {
                        if (data.clusters != null) {
                            for (CaveAirESP.DisturbanceCluster cluster : data.clusters) {
                                double distSq = this.nearestPointDistanceSq(playerPos, cluster.bounds);
                                if (distSq <= rdistSq) {
                                    newClusters.add(new CaveAirESP.RenderCluster(cluster));
                                }
                            }
                        }

                        if ((Boolean)this.highlightAllAirInCave.get() && data.allAirInCave != null) {
                            for (CaveAirESP.MergedBox box : data.allAirInCave) {
                                double distSq = this.nearestPointDistanceSq(playerPos, box);
                                if (distSq <= rdistSq) {
                                    newAirInCave.add(new CaveAirESP.RenderBox(box));
                                }
                            }
                        }
                    }
                }
            }

            this.renderClusters = newClusters;
            this.renderAirInCave = newAirInCave;
        }
    }

    private void rebuildCaveAirCache() {
        if (this.mc.player != null && (Boolean)this.showAllCaveAir.get()) {
            Vec3 playerPos = this.mc.player.getEyePosition();
            int caRdist = (Integer)this.caveAirRenderDist.get();
            int bufferedDist = caRdist + caRdist / 10 + 8;
            int bufferedDistSq = bufferedDist * bufferedDist;
            List<CaveAirESP.RenderBox> newCaveAir = new ArrayList<>();

            for (Long key : this.chunkCache.keySet()) {
                CaveAirESP.ChunkData data = this.chunkCache.get(key);
                if (data != null && data.caveAirBoxes != null) {
                    double chunkCenterX = data.chunkX * 16 + 8;
                    double chunkCenterZ = data.chunkZ * 16 + 8;
                    double chunkDistSq = (playerPos.x - chunkCenterX) * (playerPos.x - chunkCenterX)
                        + (playerPos.z - chunkCenterZ) * (playerPos.z - chunkCenterZ);
                    if (!(chunkDistSq > bufferedDistSq * 4)) {
                        for (CaveAirESP.MergedBox box : data.caveAirBoxes) {
                            double distSq = this.nearestPointDistanceSq(playerPos, box);
                            if (distSq <= bufferedDistSq) {
                                newCaveAir.add(new CaveAirESP.RenderBox(box));
                            }
                        }
                    }
                }
            }

            this.renderCaveAir = newCaveAir;
        } else {
            this.renderCaveAir = Collections.emptyList();
        }
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (this.isDimensionEnabled()) {
            ChunkAccess chunk = event.chunk();
            long key = chunk.getPos().toLong();
            this.pendingChunks.add(key);
            int cx = chunk.getPos().x;
            int cz = chunk.getPos().z;

            for (int[] n : NEIGHBOR_CHUNKS) {
                int ncx = cx + n[0];
                int ncz = cz + n[1];
                if (this.mc.level != null && this.mc.level.getChunkSource().hasChunk(ncx, ncz)) {
                    long nk = ChunkPos.asLong(ncx, ncz);
                    this.pendingChunks.add(nk);
                }
            }
        }
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        if (this.isDimensionEnabled()) {
            if (event.oldState.isAir()
                || event.newState.isAir()
                || event.oldState.getFluidState().isEmpty() != event.newState.getFluidState().isEmpty()) {
                BlockPos pos = event.pos;
                int cx = pos.getX() >> 4;
                int cz = pos.getZ() >> 4;
                long key = ChunkPos.asLong(cx, cz);
                this.pendingChunks.add(key);
                int lx = pos.getX() & 15;
                int lz = pos.getZ() & 15;
                long xk = ChunkPos.asLong(lx < 8 ? cx - 1 : cx + 1, cz);
                long zk = ChunkPos.asLong(cx, lz < 8 ? cz - 1 : cz + 1);
                this.pendingChunks.add(xk);
                this.pendingChunks.add(zk);
            }
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.mc.player != null && this.mc.level != null && this.isDimensionEnabled()) {
            this.tick++;
            if (this.tick % 3 == 0) {
                this.processPendingChunks();
            }

            if (this.tick % 2 == 0) {
                this.rebuildClusterCache();
            }

            if (this.tick % 10 == 0) {
                this.rebuildCaveAirCache();
            }

            if (this.tick % 20 == 0) {
                this.evictDistantChunks();
            }

            if (this.tick >= 1200) {
                this.tick = 0;
            }
        }
    }

    private void processPendingChunks() {
        if (!this.pendingChunks.isEmpty() && this.scanExecutor != null && !this.scanExecutor.isShutdown()) {
            if (this.mc.player != null && this.mc.level != null) {
                int playerChunkX = this.mc.player.chunkPosition().x;
                int playerChunkZ = this.mc.player.chunkPosition().z;
                int radius = this.cacheRadiusChunks();
                int radiusSq = radius * radius;
                long[] keys = new long[4];
                int[] dists = new int[4];
                int count = 0;
                long now = System.currentTimeMillis();
                Iterator<Long> it = this.pendingChunks.iterator();

                while (it.hasNext()) {
                    long key = it.next();
                    int cx = ChunkPos.getX(key);
                    int cz = ChunkPos.getZ(key);
                    if (!this.mc.level.getChunkSource().hasChunk(cx, cz)) {
                        it.remove();
                    } else {
                        int dx = cx - playerChunkX;
                        int dz = cz - playerChunkZ;
                        int d = dx * dx + dz * dz;
                        if (d <= radiusSq && !this.processingChunks.contains(key) && now - this.lastScanMs.get(key) >= 5000L) {
                            int i;
                            if (count < 4) {
                                i = count++;
                            } else {
                                if (d >= dists[3]) {
                                    continue;
                                }

                                i = 3;
                            }

                            while (i > 0 && dists[i - 1] > d) {
                                dists[i] = dists[i - 1];
                                keys[i] = keys[i - 1];
                                i--;
                            }

                            dists[i] = d;
                            keys[i] = key;
                        }
                    }
                }

                int generation = this.scanGeneration;
                ClientLevel level = this.mc.level;

                for (int n = 0; n < count; n++) {
                    long key = keys[n];
                    if (this.processingChunks.add(key)) {
                        this.pendingChunks.remove(key);
                        this.lastScanMs.put(key, now);
                        int cx = ChunkPos.getX(key);
                        int cz = ChunkPos.getZ(key);
                        this.scanExecutor.submit(() -> {
                            try {
                                this.scanChunk(cx, cz, generation, level);
                            } finally {
                                if (this.scanGeneration == generation) {
                                    this.processingChunks.remove(key);
                                }
                            }
                        });
                    }
                }
            }
        }
    }

    private void scanChunk(int cx, int cz, int generation, ClientLevel level) {
        if (level != null && this.mc.level == level) {
            ChunkAccess chunk;
            try {
                if (!level.getChunkSource().hasChunk(cx, cz)) {
                    return;
                }

                chunk = level.getChunk(cx, cz);
            } catch (Exception var28) {
                return;
            }

            if (chunk != null) {
                int baseX = cx << 4;
                int baseZ = cz << 4;
                int minYVal = (Integer)this.minY.get();
                int maxYVal = (Integer)this.maxY.get();
                boolean collectCaveAir = (Boolean)this.showAllCaveAir.get();
                boolean collectAllAir = (Boolean)this.highlightAllAirInCave.get();
                Set<Long> disturbancePositions = new HashSet<>();
                Set<Long> caveAirPositions = new HashSet<>();
                Set<Long> allAirInCavePositions = new HashSet<>();
                MutableBlockPos pos = new MutableBlockPos();
                MutableBlockPos neighborPos = new MutableBlockPos();

                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int wx = baseX + lx;
                        int wz = baseZ + lz;

                        for (int y = minYVal; y <= maxYVal; y++) {
                            pos.set(wx, y, wz);
                            BlockState state = chunk.getBlockState(pos);
                            Block block = state.getBlock();
                            if (block == Blocks.CAVE_AIR) {
                                if (collectCaveAir) {
                                    caveAirPositions.add(this.packPos(wx, y, wz));
                                }
                            } else if (block == Blocks.AIR) {
                                int caveAirMask = 0;

                                for (int i = 0; i < OFFSETS.length; i++) {
                                    int[] offset = OFFSETS[i];
                                    neighborPos.set(wx + offset[0], y + offset[1], wz + offset[2]);
                                    BlockState neighborState = this.getBlockStateSafe(neighborPos);
                                    if (neighborState != null && neighborState.getBlock() == Blocks.CAVE_AIR) {
                                        caveAirMask |= 1 << i;
                                    }
                                }

                                if (caveAirMask != 0) {
                                    disturbancePositions.add(this.packPos(wx, y, wz));
                                }

                                if (collectAllAir) {
                                    boolean enclosedY = (caveAirMask & 3) == 3;
                                    boolean enclosedZ = (caveAirMask & 12) == 12;
                                    boolean enclosedX = (caveAirMask & 48) == 48;
                                    if (enclosedY || enclosedZ || enclosedX) {
                                        allAirInCavePositions.add(this.packPos(wx, y, wz));
                                    }
                                }
                            }
                        }
                    }
                }

                CaveAirESP.DisturbanceProbe probe = new CaveAirESP.DisturbanceProbe();

                for (long p : disturbancePositions) {
                    probe.memo.put(p, (byte)1);
                }

                List<CaveAirESP.DisturbanceCluster> clusters = this.clusterDisturbances(disturbancePositions, cx, cz, probe);
                List<CaveAirESP.MergedBox> caveAirBoxes = this.greedyMesh(caveAirPositions);
                List<CaveAirESP.MergedBox> allAirInCaveBoxes = this.greedyMesh(allAirInCavePositions);
                if (this.scanGeneration == generation && this.mc.level == level) {
                    long key = ChunkPos.asLong(cx, cz);
                    if (clusters.isEmpty() && caveAirBoxes.isEmpty() && allAirInCaveBoxes.isEmpty()) {
                        this.chunkCache.remove(key);
                    } else {
                        this.chunkCache.put(key, new CaveAirESP.ChunkData(cx, cz, clusters, caveAirBoxes, allAirInCaveBoxes));

                        for (CaveAirESP.DisturbanceCluster cluster : clusters) {
                            long portalKey = this.packPos(cluster.bounds.minX, cluster.bounds.minY, cluster.bounds.minZ);
                            if (this.notifiedPortals.add(portalKey)) {
                                if ((Boolean)this.portalDetectionSound.get() && this.mc.player != null) {
                                    this.mc.execute(() -> {
                                        if (this.mc.player != null && this.isActive() && this.scanGeneration == generation) {
                                            this.mc.player.playSound((SoundEvent)SoundEvents.NOTE_BLOCK_PLING.value(), 1.0F, 1.5F);
                                        }
                                    });
                                }

                                if (BepSettings.debug()) {
                                    this.info(
                                        "Portal detected at " + cluster.bounds.minX + ", " + cluster.bounds.minY + ", " + cluster.bounds.minZ, new Object[0]
                                    );
                                }
                            }
                        }

                        if (BepSettings.debug()) {
                            this.info(
                                "Chunk " + cx + "," + cz + ": " + clusters.size() + " portals, " + allAirInCavePositions.size() + " air blocks", new Object[0]
                            );
                        }
                    }
                }
            }
        }
    }

    private long packPos(int x, int y, int z) {
        return (long)(x & 67108863) << 38 | (long)(y & 4095) << 26 | z & 67108863;
    }

    private int unpackX(long packed) {
        return (int)(packed >> 38);
    }

    private int unpackY(long packed) {
        return (int)(packed >> 26 & 4095L) << 20 >> 20;
    }

    private int unpackZ(long packed) {
        return (int)(packed & 67108863L) << 6 >> 6;
    }

    private List<CaveAirESP.DisturbanceCluster> clusterDisturbances(Set<Long> seeds, int scanCx, int scanCz, CaveAirESP.DisturbanceProbe probe) {
        List<CaveAirESP.DisturbanceCluster> clusters = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        int maxW = (Integer)this.maxPortalWidth.get();
        int maxH = (Integer)this.maxPortalHeight.get();
        int MIN_W = 4;
        int MIN_H = 5;
        int cap = maxW * maxH;

        for (long pos : seeds) {
            if (!visited.contains(pos)) {
                probe.truncated = false;
                List<Long> cluster = new ArrayList<>();
                Queue<Long> queue = new LinkedList<>();
                queue.add(pos);
                visited.add(pos);
                int minX = Integer.MAX_VALUE;
                int minY = Integer.MAX_VALUE;
                int minZ = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE;
                int maxY = Integer.MIN_VALUE;
                int maxZ = Integer.MIN_VALUE;
                boolean oversized = false;

                while (!queue.isEmpty()) {
                    long current = queue.poll();
                    cluster.add(current);
                    if (cluster.size() > cap) {
                        oversized = true;
                        break;
                    }

                    int cx = this.unpackX(current);
                    int cy = this.unpackY(current);
                    int cz = this.unpackZ(current);
                    minX = Math.min(minX, cx);
                    minY = Math.min(minY, cy);
                    minZ = Math.min(minZ, cz);
                    maxX = Math.max(maxX, cx);
                    maxY = Math.max(maxY, cy);
                    maxZ = Math.max(maxZ, cz);

                    for (int[] offset : OFFSETS) {
                        int nx = cx + offset[0];
                        int ny = cy + offset[1];
                        int nz = cz + offset[2];
                        long neighbor = this.packPos(nx, ny, nz);
                        if (!visited.contains(neighbor) && probe.isDisturbance(nx, ny, nz)) {
                            visited.add(neighbor);
                            queue.add(neighbor);
                        }
                    }
                }

                if (!oversized && !probe.truncated) {
                    int blockCount = cluster.size();
                    int widthX = maxX - minX + 1;
                    int height = maxY - minY + 1;
                    int widthZ = maxZ - minZ + 1;
                    boolean facesX = widthX == 1;
                    boolean facesZ = widthZ == 1;
                    if (facesX || facesZ) {
                        int W = facesX ? widthZ : widthX;
                        if (W >= 4 && height >= 5 && W <= maxW && height <= maxH) {
                            boolean validDimensions = this.isValidPortalDimensions(W, height, blockCount);
                            if (validDimensions) {
                                Set<Long> cells = new HashSet<>(cluster);
                                boolean validShape = this.isValidPortalShape(cells, minX, minY, minZ, W, height, blockCount, facesX, probe);
                                if (validShape && this.validatePortalContext(cells, minY, facesX, probe)) {
                                    int ownerCx = minX >> 4;
                                    int ownerCz = minZ >> 4;
                                    if (ownerCx == scanCx && ownerCz == scanCz) {
                                        CaveAirESP.MergedBox bounds = new CaveAirESP.MergedBox(minX, minY, minZ, maxX, maxY, maxZ);
                                        clusters.add(new CaveAirESP.DisturbanceCluster(bounds, this.greedyMesh(cells)));
                                    } else {
                                        this.pendingChunks.add(ChunkPos.asLong(ownerCx, ownerCz));
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return clusters;
    }

    private boolean validatePortalContext(Set<Long> cells, int minY, boolean facesX, CaveAirESP.DisturbanceProbe probe) {
        if ((Boolean)this.pondSandwichCheck.get()) {
            int open = 0;

            for (long p : cells) {
                int x = this.unpackX(p);
                int y = this.unpackY(p);
                int z = this.unpackZ(p);
                BlockState a = facesX ? probe.stateAt(x - 1, y, z) : probe.stateAt(x, y, z - 1);
                BlockState b = facesX ? probe.stateAt(x + 1, y, z) : probe.stateAt(x, y, z + 1);
                if (a != null && a.getBlock() == Blocks.AIR || b != null && b.getBlock() == Blocks.AIR) {
                    open++;
                }
            }

            if (open * 100 > cells.size() * (Integer)this.maxOpenFaces.get()) {
                return false;
            }
        }

        if ((Boolean)this.floorCheck.get()) {
            int bottom = 0;
            int supported = 0;

            for (long px : cells) {
                if (this.unpackY(px) == minY) {
                    bottom++;
                    BlockState below = probe.stateAt(this.unpackX(px), minY - 1, this.unpackZ(px));
                    if (below != null && !below.isAir() && below.getFluidState().isEmpty()) {
                        supported++;
                    }
                }
            }

            if (supported * 100 < bottom * (Integer)this.minFloorPercent.get()) {
                return false;
            }
        }

        return true;
    }

    private boolean isValidPortalDimensions(int W, int H, int blockCount) {
        int filledRect = W * H;
        int noCorners = filledRect - 4;
        return blockCount == filledRect || blockCount == noCorners;
    }

    private boolean isValidPortalShape(
        Set<Long> positions, int minX, int minY, int minZ, int W, int H, int blockCount, boolean facesX, CaveAirESP.DisturbanceProbe probe
    ) {
        int filledRect = W * H;
        int noCorners = filledRect - 4;
        if (blockCount == filledRect) {
            return this.validateFilledRectangle(positions, minX, minY, minZ, W, H, facesX);
        } else {
            return blockCount == noCorners ? this.validateFrameWithoutCorners(positions, minX, minY, minZ, W, H, facesX, probe) : false;
        }
    }

    private boolean validateFilledRectangle(Set<Long> positions, int minX, int minY, int minZ, int W, int H, boolean facesX) {
        if (facesX) {
            int x = minX;
            int maxZcoord = minZ + W - 1;
            int maxYcoord = minY + H - 1;

            for (int y = minY; y <= maxYcoord; y++) {
                for (int z = minZ; z <= maxZcoord; z++) {
                    if (!positions.contains(this.packPos(x, y, z))) {
                        return false;
                    }
                }
            }
        } else {
            int zx = minZ;
            int maxXcoord = minX + W - 1;
            int maxYcoord = minY + H - 1;

            for (int y = minY; y <= maxYcoord; y++) {
                for (int x = minX; x <= maxXcoord; x++) {
                    if (!positions.contains(this.packPos(x, y, zx))) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private boolean validateFrameWithoutCorners(
        Set<Long> positions, int minX, int minY, int minZ, int W, int H, boolean facesX, CaveAirESP.DisturbanceProbe probe
    ) {
        if (facesX) {
            int x = minX;
            int maxZcoord = minZ + W - 1;
            int maxYcoord = minY + H - 1;

            for (int y = minY; y <= maxYcoord; y++) {
                boolean isTopOrBottom = y == minY || y == maxYcoord;

                for (int z = minZ; z <= maxZcoord; z++) {
                    boolean isLeftOrRight = z == minZ || z == maxZcoord;
                    boolean isCorner = isTopOrBottom && isLeftOrRight;
                    boolean hasBlock = positions.contains(this.packPos(x, y, z));
                    if (isCorner) {
                        if (hasBlock) {
                            return false;
                        }

                        BlockState corner = probe.stateAt(x, y, z);
                        if (corner != null && corner.getBlock() == Blocks.AIR) {
                            return false;
                        }
                    } else if (!hasBlock) {
                        return false;
                    }
                }
            }
        } else {
            int zx = minZ;
            int maxXcoord = minX + W - 1;
            int maxYcoord = minY + H - 1;

            for (int y = minY; y <= maxYcoord; y++) {
                boolean isTopOrBottom = y == minY || y == maxYcoord;

                for (int x = minX; x <= maxXcoord; x++) {
                    boolean isLeftOrRight = x == minX || x == maxXcoord;
                    boolean isCorner = isTopOrBottom && isLeftOrRight;
                    boolean hasBlock = positions.contains(this.packPos(x, y, zx));
                    if (isCorner) {
                        if (hasBlock) {
                            return false;
                        }

                        BlockState corner = probe.stateAt(x, y, zx);
                        if (corner != null && corner.getBlock() == Blocks.AIR) {
                            return false;
                        }
                    } else if (!hasBlock) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private List<CaveAirESP.MergedBox> greedyMesh(Set<Long> positions) {
        if (positions.isEmpty()) {
            return Collections.emptyList();
        } else {
            List<CaveAirESP.MergedBox> boxes = new ArrayList<>();
            Set<Long> remaining = new HashSet<>(positions);
            List<Long> sorted = new ArrayList<>(positions);
            sorted.sort((a, b) -> {
                int ay = this.unpackY(a);
                int by = this.unpackY(b);
                if (ay != by) {
                    return Integer.compare(ay, by);
                } else {
                    int az = this.unpackZ(a);
                    int bz = this.unpackZ(b);
                    return az != bz ? Integer.compare(az, bz) : Integer.compare(this.unpackX(a), this.unpackX(b));
                }
            });

            for (long start : sorted) {
                if (remaining.contains(start)) {
                    remaining.remove(start);
                    int startX = this.unpackX(start);
                    int startY = this.unpackY(start);
                    int startZ = this.unpackZ(start);
                    int endX = startX;

                    while (remaining.contains(this.packPos(endX + 1, startY, startZ))) {
                        remaining.remove(this.packPos(++endX, startY, startZ));
                    }

                    int endZ = startZ;
                    boolean canExpandZ = true;

                    while (canExpandZ) {
                        for (int x = startX; x <= endX; x++) {
                            if (!remaining.contains(this.packPos(x, startY, endZ + 1))) {
                                canExpandZ = false;
                                break;
                            }
                        }

                        if (canExpandZ) {
                            endZ++;

                            for (int xx = startX; xx <= endX; xx++) {
                                remaining.remove(this.packPos(xx, startY, endZ));
                            }
                        }
                    }

                    int endY = startY;
                    boolean canExpandY = true;

                    while (canExpandY) {
                        for (int xx = startX; xx <= endX; xx++) {
                            for (int z = startZ; z <= endZ; z++) {
                                if (!remaining.contains(this.packPos(xx, endY + 1, z))) {
                                    canExpandY = false;
                                    break;
                                }
                            }

                            if (!canExpandY) {
                                break;
                            }
                        }

                        if (canExpandY) {
                            endY++;

                            for (int xx = startX; xx <= endX; xx++) {
                                for (int zx = startZ; zx <= endZ; zx++) {
                                    remaining.remove(this.packPos(xx, endY, zx));
                                }
                            }
                        }
                    }

                    boxes.add(new CaveAirESP.MergedBox(startX, startY, startZ, endX, endY, endZ));
                }
            }

            return boxes;
        }
    }

    private BlockState getBlockStateSafe(BlockPos pos) {
        if (this.mc.level == null) {
            return null;
        } else {
            try {
                return this.mc.level.getBlockState(pos);
            } catch (Exception var3) {
                return null;
            }
        }
    }

    private int cacheRadiusChunks() {
        int wanted = (Integer)this.renderDistance.get();
        if ((Boolean)this.showAllCaveAir.get()) {
            wanted = Math.max(wanted, (Integer)this.caveAirRenderDist.get());
        }

        int radius = wanted / 16 + 2;
        if (this.mc.options != null) {
            radius = Math.min(radius, (Integer)this.mc.options.renderDistance().get() + 1);
        }

        return radius;
    }

    private void evictDistantChunks() {
        if (this.mc.player != null) {
            int px = this.mc.player.chunkPosition().x;
            int pz = this.mc.player.chunkPosition().z;
            int dist = this.cacheRadiusChunks();
            int distSq = dist * dist;
            int removed = 0;
            Iterator<Entry<Long, CaveAirESP.ChunkData>> it = this.chunkCache.entrySet().iterator();

            while (it.hasNext()) {
                CaveAirESP.ChunkData data = it.next().getValue();
                int dx = data.chunkX - px;
                int dz = data.chunkZ - pz;
                if (dx * dx + dz * dz > distSq) {
                    it.remove();
                    removed++;
                }
            }

            this.notifiedPortals.removeIf(p -> {
                int dxx = (this.unpackX(p) >> 4) - px;
                int dzx = (this.unpackZ(p) >> 4) - pz;
                return dxx * dxx + dzx * dzx > distSq;
            });
            long stale = System.currentTimeMillis() - 60000L;
            this.lastScanMs.long2LongEntrySet().removeIf(e -> e.getLongValue() < stale);
            if (BepSettings.debug() && removed > 0) {
                this.info("Evicted " + removed + " distant chunks", new Object[0]);
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.player != null && this.isDimensionEnabled()) {
            List<CaveAirESP.RenderCluster> clusters = this.renderClusters;
            List<CaveAirESP.RenderBox> caveAir = this.renderCaveAir;
            List<CaveAirESP.RenderBox> airInCave = this.renderAirInCave;
            ShapeMode shape = (ShapeMode)this.shapeMode.get();
            boolean beacon = (Boolean)this.renderBeacon.get();
            int bHeight = (Integer)this.beaconHeight.get();
            SettingColor fillColor = (SettingColor)this.disturbanceColor.get();
            SettingColor outlineColor = (SettingColor)this.lineColor.get();
            int i = 0;

            for (int n = clusters.size(); i < n; i++) {
                CaveAirESP.RenderCluster c = clusters.get(i);
                int j = 0;

                for (int m = c.boxes.size(); j < m; j++) {
                    CaveAirESP.RenderBox b = c.boxes.get(j);
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, fillColor, outlineColor, shape, 0);
                }

                if (beacon) {
                    event.renderer.line(c.centerX, c.maxY, c.centerZ, c.centerX, c.maxY + bHeight, c.centerZ, outlineColor);
                }
            }

            if ((Boolean)this.highlightAllAirInCave.get()) {
                i = 0;

                for (int n = airInCave.size(); i < n; i++) {
                    CaveAirESP.RenderBox b = airInCave.get(i);
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, fillColor, outlineColor, shape, 0);
                }
            }

            if ((Boolean)this.showAllCaveAir.get()) {
                ShapeMode caShape = (ShapeMode)this.caveAirShapeMode.get();
                SettingColor caveAirFill = (SettingColor)this.caveAirFillColor.get();
                SettingColor caveAirLine = (SettingColor)this.caveAirLineColor.get();
                int ix = 0;

                for (int n = caveAir.size(); ix < n; ix++) {
                    CaveAirESP.RenderBox b = caveAir.get(ix);
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, caveAirFill, caveAirLine, caShape, 0);
                }
            }
        }
    }

    private double nearestPointDistanceSq(Vec3 point, CaveAirESP.MergedBox box) {
        double dx = Math.max(0.0, Math.max(box.minX - point.x, point.x - (box.maxX + 1)));
        double dy = Math.max(0.0, Math.max(box.minY - point.y, point.y - (box.maxY + 1)));
        double dz = Math.max(0.0, Math.max(box.minZ - point.z, point.z - (box.maxZ + 1)));
        return dx * dx + dy * dy + dz * dz;
    }

    private static class ChunkData {
        final int chunkX;
        final int chunkZ;
        final List<CaveAirESP.DisturbanceCluster> clusters;
        final List<CaveAirESP.MergedBox> caveAirBoxes;
        final List<CaveAirESP.MergedBox> allAirInCave;

        ChunkData(
            int cx, int cz, List<CaveAirESP.DisturbanceCluster> clusters, List<CaveAirESP.MergedBox> caveAirBoxes, List<CaveAirESP.MergedBox> allAirInCave
        ) {
            this.chunkX = cx;
            this.chunkZ = cz;
            this.clusters = clusters;
            this.caveAirBoxes = caveAirBoxes;
            this.allAirInCave = allAirInCave;
        }
    }

    private static class DisturbanceCluster {
        final CaveAirESP.MergedBox bounds;
        final List<CaveAirESP.MergedBox> cellBoxes;

        DisturbanceCluster(CaveAirESP.MergedBox bounds, List<CaveAirESP.MergedBox> cellBoxes) {
            this.bounds = bounds;
            this.cellBoxes = cellBoxes;
        }
    }

    private class DisturbanceProbe {
        final Map<Long, Byte> memo = new HashMap<>();
        final Map<Long, Boolean> loadedChunks = new HashMap<>();
        final MutableBlockPos pos = new MutableBlockPos();
        boolean truncated;

        private DisturbanceProbe() {
        }

        boolean chunkLoaded(int cx, int cz) {
            return this.loadedChunks.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> {
                if (CaveAirESP.this.mc.level == null) {
                    return false;
                } else {
                    try {
                        return CaveAirESP.this.mc.level.getChunkSource().hasChunk(cx, cz);
                    } catch (Exception var5) {
                        return false;
                    }
                }
            });
        }

        BlockState stateAt(int x, int y, int z) {
            if (!this.chunkLoaded(x >> 4, z >> 4)) {
                this.truncated = true;
                return null;
            } else {
                this.pos.set(x, y, z);
                return CaveAirESP.this.getBlockStateSafe(this.pos);
            }
        }

        boolean isDisturbance(int x, int y, int z) {
            long key = CaveAirESP.this.packPos(x, y, z);
            Byte cached = this.memo.get(key);
            if (cached != null) {
                if (cached == 3) {
                    this.truncated = true;
                }

                return cached == 1;
            } else if (!this.chunkLoaded(x >> 4, z >> 4)) {
                this.memo.put(key, (byte)3);
                this.truncated = true;
                return false;
            } else {
                this.pos.set(x, y, z);
                BlockState state = CaveAirESP.this.getBlockStateSafe(this.pos);
                if (state != null && state.getBlock() == Blocks.AIR) {
                    boolean unknownNeighbor = false;

                    for (int[] offset : CaveAirESP.OFFSETS) {
                        int nx = x + offset[0];
                        int nz = z + offset[2];
                        if (!this.chunkLoaded(nx >> 4, nz >> 4)) {
                            unknownNeighbor = true;
                        } else {
                            this.pos.set(nx, y + offset[1], nz);
                            BlockState neighborState = CaveAirESP.this.getBlockStateSafe(this.pos);
                            if (neighborState != null && neighborState.getBlock() == Blocks.CAVE_AIR) {
                                this.memo.put(key, (byte)1);
                                return true;
                            }
                        }
                    }

                    if (unknownNeighbor) {
                        this.memo.put(key, (byte)3);
                        this.truncated = true;
                    } else {
                        this.memo.put(key, (byte)2);
                    }

                    return false;
                } else {
                    this.memo.put(key, (byte)2);
                    return false;
                }
            }
        }
    }

    private static class MergedBox {
        final int minX;
        final int minY;
        final int minZ;
        final int maxX;
        final int maxY;
        final int maxZ;

        MergedBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }
    }

    private static class RenderBox {
        final int minX;
        final int minY;
        final int minZ;
        final int maxX;
        final int maxY;
        final int maxZ;

        RenderBox(CaveAirESP.MergedBox b) {
            this.minX = b.minX;
            this.minY = b.minY;
            this.minZ = b.minZ;
            this.maxX = b.maxX + 1;
            this.maxY = b.maxY + 1;
            this.maxZ = b.maxZ + 1;
        }
    }

    private static class RenderCluster {
        final int maxY;
        final double centerX;
        final double centerZ;
        final List<CaveAirESP.RenderBox> boxes;

        RenderCluster(CaveAirESP.DisturbanceCluster cluster) {
            CaveAirESP.MergedBox b = cluster.bounds;
            this.maxY = b.maxY + 1;
            this.centerX = (b.minX + b.maxX + 1) / 2.0;
            this.centerZ = (b.minZ + b.maxZ + 1) / 2.0;
            this.boxes = new ArrayList<>(cluster.cellBoxes.size());

            for (CaveAirESP.MergedBox cellBox : cluster.cellBoxes) {
                this.boxes.add(new CaveAirESP.RenderBox(cellBox));
            }
        }
    }
}
