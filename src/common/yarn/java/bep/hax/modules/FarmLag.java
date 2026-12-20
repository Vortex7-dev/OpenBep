package bep.hax.modules;

import bep.hax.Bep;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class FarmLag extends Module {
    private static final int REPEAT_THRESHOLD = 3;
    private static final long ACTIVITY_HOLD_MS = 2000L;
    private static final long FLUSH_INTERVAL_MS = 500L;
    private static final int MAX_PENDING = 2048;
    private static FarmLag instance;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> adaptive = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("adaptive"))
                        .description(
                            "Only apply the reductions during farm activity: a burst of block updates, a flood of particles or many dropped items nearby. Normal play keeps particles, sounds and items."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> updateThreshold = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("update-threshold"))
                        .description("Block update requests per second that start farm mode in adaptive mode."))
                    .defaultValue(30))
                .min(1)
                .max(1000)
                .build()
        );
    private final Setting<Integer> particleThreshold = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("particle-threshold"))
                        .description("Particles per second that start farm mode in adaptive mode."))
                    .defaultValue(60))
                .min(1)
                .max(5000)
                .build()
        );
    private final Setting<Integer> itemThreshold = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("item-threshold"))
                        .description("Dropped items and experience orbs loaded that start farm mode in adaptive mode."))
                    .defaultValue(20))
                .min(1)
                .max(1000)
                .build()
        );
    private final Setting<Boolean> particles = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("particles"))
                        .description(
                            "Skip particles, both local and from the server (redstone dust, smoke, item pickup)."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> importantParticles = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("important-particles"))
                        .description("Keep important particles when skipping: totem, potions, explosions and fireworks."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> blockSounds = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("block-sounds"))
                        .description(
                            "Skip block sounds, local and from the server (pistons, dispensers, doors, note blocks)."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> playerSounds = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("player-sounds"))
                        .description("Also skip player-category sounds (bow, item use, footsteps) during farm activity."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> pistonAnimation = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("piston-animation"))
                        .description(
                            "Do not draw the moving piston blocks during extension and retraction; block states still update."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> blockUpdates = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("block-updates"))
                        .description(
                            "During a burst of block updates, rebuild each chunk section at most twice a second instead of every tick; block states still update at once."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hideItems = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("hide-items"))
                        .description("Do not draw dropped items and experience orbs."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hideBlockEntities = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("hide-block-entities"))
                        .description(
                            "Do not draw block entities: chests, hoppers, barrels, signs, banners, bells and beds; the blocks themselves stay visible."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hideFarmEntities = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("hide-farm-entities"))
                        .description("Do not draw falling blocks, minecarts and primed TNT."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> playerRadius = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("player-radius"))
                        .description("Dropped items, experience orbs and block entities within this many blocks of you stay drawn."))
                    .defaultValue(8))
                .min(0)
                .max(32)
                .build()
        );
    private final Setting<Boolean> freezeIdleItems = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("freeze-idle-items"))
                        .description(
                            "Stop the client tick of dropped items and experience orbs that are on the ground and not moving."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hud = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("hud"))
                        .description(
                            "Show a small stats panel: active state, particles and sounds skipped, deferred chunk rebuilds and idle ticks skipped."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Map<BlockPos, FarmLag.Pending> pending = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> posHits = new HashMap<>();
    private long rateWindowStart;
    private int rateCount;
    private long particleWindowStart;
    private int particleCount;
    private long lastFlush;
    private long busyUntil;
    private int itemScanTick;
    private boolean flushing;
    private long statWindowStart;
    private int statParticles;
    private int statSounds;
    private int statRerenders;
    private int statTicks;
    private int rateParticles;
    private int rateSounds;
    private int rateRerenders;
    private int rateTicks;

    public FarmLag() {
        super(
            Bep.CATEGORY,
            "farm-lag",
            "Cuts client-side lag in redstone and item farms: skips particles, block sounds and dropped item rendering."
        );
        instance = this;
    }

    private static boolean reducing(FarmLag module) {
        return module != null
            && module.isActive()
            && (!(Boolean)module.adaptive.get() || module.busyUntil > System.currentTimeMillis());
    }

    private static void markBusy(long now) {
        FarmLag module = instance;
        if (module != null) {
            module.busyUntil = Math.max(module.busyUntil, now + ACTIVITY_HOLD_MS);
        }
    }

    private static boolean isImportantParticle(ParticleEffect effect) {
        if (effect == null) {
            return false;
        }

        ParticleType<?> type = effect.getType();
        return type == ParticleTypes.TOTEM_OF_UNDYING
            || type == ParticleTypes.EFFECT
            || type == ParticleTypes.INSTANT_EFFECT
            || type == ParticleTypes.ENTITY_EFFECT
            || type == ParticleTypes.EXPLOSION
            || type == ParticleTypes.EXPLOSION_EMITTER
            || type == ParticleTypes.DRAGON_BREATH
            || type == ParticleTypes.SONIC_BOOM
            || type == ParticleTypes.FIREWORK;
    }

    public static boolean skipParticles(ParticleEffect effect) {
        FarmLag module = instance;
        if (module == null || !module.isActive()) {
            return false;
        }

        long now = System.currentTimeMillis();
        if (now - module.particleWindowStart >= 1000L) {
            module.particleWindowStart = now;
            module.particleCount = 0;
        }

        if ((Boolean)module.particles.get() && ++module.particleCount > (Integer)module.particleThreshold.get()) {
            markBusy(now);
        }

        if (!reducing(module) || !(Boolean)module.particles.get()) {
            return false;
        }

        if ((Boolean)module.importantParticles.get() && isImportantParticle(effect)) {
            return false;
        }

        module.statParticles++;
        return true;
    }

    public static boolean skipBlockSounds() {
        FarmLag module = instance;
        if (!reducing(module) || !(Boolean)module.blockSounds.get()) {
            return false;
        }

        module.statSounds++;
        return true;
    }

    public static boolean skipPlayerSounds() {
        FarmLag module = instance;
        if (!reducing(module) || !(Boolean)module.playerSounds.get()) {
            return false;
        }

        module.statSounds++;
        return true;
    }

    public static boolean skipPistonAnimation() {
        FarmLag module = instance;
        return reducing(module) && (Boolean)module.pistonAnimation.get();
    }

    public static boolean skipItems() {
        return skipItemsAt(Double.MAX_VALUE);
    }

    public static boolean skipItemsAt(double distanceSq) {
        FarmLag module = instance;
        if (!reducing(module) || !(Boolean)module.hideItems.get()) {
            return false;
        }

        double radius = (Integer)module.playerRadius.get();
        return distanceSq > radius * radius;
    }

    public static boolean skipBlockEntities() {
        return skipBlockEntitiesAt(null);
    }

    public static boolean skipBlockEntitiesAt(BlockPos pos) {
        FarmLag module = instance;
        if (!reducing(module) || !(Boolean)module.hideBlockEntities.get()) {
            return false;
        }

        if (module.mc.player == null || pos == null) {
            return true;
        }

        double radius = (Integer)module.playerRadius.get();
        return module.mc.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > radius * radius;
    }

    public static boolean skipFarmEntities() {
        FarmLag module = instance;
        return reducing(module) && (Boolean)module.hideFarmEntities.get();
    }

    public static boolean skipEntityTick(Entity entity) {
        FarmLag module = instance;
        if (!reducing(module) || !(Boolean)module.freezeIdleItems.get()) {
            return false;
        }

        if (!(entity instanceof ItemEntity) && !(entity instanceof ExperienceOrbEntity)) {
            return false;
        }

        if (!entity.isOnGround() || entity.hasPassengers() || entity.getVehicle() != null) {
            return false;
        }

        if (module.mc.player != null && entity.squaredDistanceTo(module.mc.player) < 16.0) {
            return false;
        }

        if (entity.getVelocity().lengthSquared() > 1.0E-6) {
            return false;
        }

        module.statTicks++;
        return true;
    }

    public static boolean deferBlockRerender(BlockPos pos, BlockState oldState, BlockState newState) {
        FarmLag module = instance;
        if (module == null || !module.isActive() || module.flushing) {
            return false;
        }

        long now = System.currentTimeMillis();
        if (now - module.rateWindowStart >= 1000L) {
            module.flush(now);
            module.rateWindowStart = now;
            module.rateCount = 0;
            module.posHits.clear();
        }

        BlockPos key = pos.toImmutable();
        int hits = module.posHits.merge(key, 1, Integer::sum);
        int threshold = (Integer)module.updateThreshold.get();
        if (++module.rateCount > threshold || hits > REPEAT_THRESHOLD && module.rateCount >= 3) {
            markBusy(now);
        }

        if ((module.rateCount <= threshold && hits <= REPEAT_THRESHOLD)
            || !reducing(module)
            || !(Boolean)module.blockUpdates.get()) {
            return false;
        }

        if (module.pending.size() >= MAX_PENDING
            || !module.pending.isEmpty() && now - module.lastFlush >= FLUSH_INTERVAL_MS) {
            module.flush(now);
        }

        module.pending.put(key, new FarmLag.Pending(oldState, newState));
        module.statRerenders++;
        return true;
    }

    public void onActivate() {
        this.reset(0L);
        this.busyUntil = 0L;
    }

    public void onDeactivate() {
        this.flush(System.currentTimeMillis());
        this.busyUntil = 0L;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        long now = System.currentTimeMillis();
        this.rollStats(now);
        if (!this.pending.isEmpty() && now - this.lastFlush >= FLUSH_INTERVAL_MS) {
            this.flush(now);
        }

        if ((Boolean)this.adaptive.get() && ++this.itemScanTick >= 10) {
            this.itemScanTick = 0;
            ClientWorld world = this.mc.world;
            if (world != null) {
                int items = 0;
                int limit = (Integer)this.itemThreshold.get();

                for (Entity entity : world.getEntities()) {
                    if (entity instanceof ItemEntity || entity instanceof ExperienceOrbEntity) {
                        if (++items > limit) {
                            markBusy(now);
                            break;
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if ((Boolean)this.hud.get() && this.mc.player != null && this.mc.world != null) {
            long now = System.currentTimeMillis();
            this.rollStats(now);
            boolean busy = this.busyUntil > now;
            boolean adaptiveOn = (Boolean)this.adaptive.get();
            String state = !adaptiveOn ? "ON" : busy ? "ON (farm active)" : "ON (idle)";
            int stateColor = !adaptiveOn || busy ? 0xFF55FF55 : 0xFFAAAAAA;
            String[] lines = new String[]{
                "FarmLag: " + state,
                "particles skipped: " + this.rateParticles + "/s",
                "sounds skipped: " + this.rateSounds + "/s",
                "rerenders deferred: " + this.rateRerenders + "/s (queued " + this.pending.size() + ")",
                "idle item ticks skipped: " + this.rateTicks + "/s"
            };
            DrawContext context = event.drawContext;
            int x = 4;
            int y = 4;
            int width = 0;
            for (String line : lines) {
                width = Math.max(width, this.mc.textRenderer.getWidth(line));
            }

            context.fill(x - 3, y - 3, x + width + 3, y + lines.length * 10 + 1, -2147483648);
            for (int i = 0; i < lines.length; i++) {
                context.drawTextWithShadow(this.mc.textRenderer, lines[i], x, y, i == 0 ? stateColor : -1);
                y += 10;
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.reset(0L);
        this.busyUntil = 0L;
    }

    private void reset(long now) {
        this.pending.clear();
        this.posHits.clear();
        this.rateWindowStart = now;
        this.rateCount = 0;
        this.particleWindowStart = now;
        this.particleCount = 0;
        this.lastFlush = now;
        this.itemScanTick = 0;
        this.statWindowStart = now;
        this.statParticles = 0;
        this.statSounds = 0;
        this.statRerenders = 0;
        this.statTicks = 0;
        this.rateParticles = 0;
        this.rateSounds = 0;
        this.rateRerenders = 0;
        this.rateTicks = 0;
    }

    private void rollStats(long now) {
        if (now - this.statWindowStart >= 1000L) {
            this.rateParticles = this.statParticles;
            this.rateSounds = this.statSounds;
            this.rateRerenders = this.statRerenders;
            this.rateTicks = this.statTicks;
            this.statParticles = 0;
            this.statSounds = 0;
            this.statRerenders = 0;
            this.statTicks = 0;
            this.statWindowStart = now;
        }
    }

    private void flush(long now) {
        this.lastFlush = now;
        if (this.pending.isEmpty()) {
            return;
        }

        Map<BlockPos, FarmLag.Pending> queued = new HashMap<>(this.pending);
        this.pending.clear();
        ClientWorld world = this.mc.world;
        if (world == null) {
            return;
        }

        this.flushing = true;

        try {
            for (Map.Entry<BlockPos, FarmLag.Pending> entry : queued.entrySet()) {
                world.scheduleBlockRerenderIfNeeded(
                    entry.getKey(), entry.getValue().oldState(), entry.getValue().newState()
                );
            }
        } finally {
            this.flushing = false;
        }
    }

    private record Pending(BlockState oldState, BlockState newState) {
    }
}
