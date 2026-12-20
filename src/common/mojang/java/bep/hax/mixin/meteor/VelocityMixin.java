package bep.hax.mixin.meteor;

import bep.hax.mixin.accessor.AccessorClientWorld;
import bep.hax.mixin.accessor.EntityVelocityUpdateS2CPacketAccessor;
import bep.hax.mixin.accessor.ExplosionS2CPacketAccessor;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.mixin.accessor.LocalPlayerAccessor;
import bep.hax.modules.BepMine;
import bep.hax.util.GrimVelocityTransaction;
import bep.hax.util.InventoryManager;
import bep.hax.util.PositionUtil;
import bep.hax.util.PushFluidsEvent;
import bep.hax.util.PushOutOfBlocksEvent;
import bep.hax.util.VelocityFreeze;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.mixininterface.IClientboundExplodePacket;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.Velocity;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {Velocity.class},
    remap = false
)
public abstract class VelocityMixin extends Module {
    @Shadow
    @Final
    public Setting<Boolean> knockback;
    @Shadow
    @Final
    public Setting<Double> knockbackHorizontal;
    @Shadow
    @Final
    public Setting<Double> knockbackVertical;
    @Shadow
    @Final
    public Setting<Boolean> explosions;
    @Shadow
    @Final
    public Setting<Double> explosionsHorizontal;
    @Shadow
    @Final
    public Setting<Double> explosionsVertical;
    @Shadow
    @Final
    public Setting<Double> liquidsHorizontal;
    @Shadow
    @Final
    public Setting<Double> liquidsVertical;
    @Unique
    private SettingGroup bephax$sgAdvancedModes;
    @Unique
    private Setting<InventoryManager.VelocityMode> bephax$mode;
    @Unique
    private Setting<Boolean> bephax$conceal;
    @Unique
    private Setting<Boolean> bephax$wallsGroundOnly;
    @Unique
    private Setting<Boolean> bephax$wallsTrapped;
    @Unique
    private Setting<Boolean> bephax$pushBlocks;
    @Unique
    private Setting<Boolean> bephax$pushLiquids;
    @Unique
    private Setting<Boolean> bephax$pushFishhook;
    @Unique
    private Setting<Integer> bephax$skipFreezeTicks;
    @Unique
    private Setting<Boolean> bephax$skipInWall;
    @Unique
    private Setting<Boolean> bephax$skipDebug;
    @Unique
    private volatile boolean bephax$concealVelocity = false;
    @Unique
    private final AtomicInteger bephax$freezeTicksLeft = new AtomicInteger();
    @Unique
    private int bephax$frozenTicks = 0;
    @Unique
    private final AtomicInteger bephax$teleportRefuseTicks = new AtomicInteger();
    @Unique
    private volatile boolean bephax$skipExempt = false;
    @Unique
    private volatile boolean bephax$skipHold = false;
    @Unique
    private volatile int bephax$clientTick = 0;
    @Unique
    private volatile Object bephax$trackedPlayer;
    @Unique
    private volatile Object bephax$trackedWorld;
    @Unique
    private volatile int bephax$lastPositionTick = Integer.MIN_VALUE;
    @Unique
    private final Object bephax$pendingLock = new Object();
    @Unique
    private boolean bephax$pending = false;
    @Unique
    private Vec3 bephax$pendingSet = null;
    @Unique
    private Vec3 bephax$pendingAdd = Vec3.ZERO;
    @Unique
    private boolean bephax$pendingApplyNow = false;
    @Unique
    private final GrimVelocityTransaction bephax$transaction = new GrimVelocityTransaction();
    @Unique
    private static final Random RANDOM = new Random();
    @Unique
    private static final Direction[] HORIZONTALS = new Direction[]{
        Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH
    };
    @Unique
    private static final float STANDING_HEIGHT = 1.8F;
    @Unique
    private static final int FREEZE_CAP_TICKS = 10;
    @Unique
    private static final int TELEPORT_REFUSE_TICKS = 2;

    public VelocityMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void onInit(CallbackInfo ci) {
        this.bephax$sgAdvancedModes = this.settings.createGroup("Advanced Modes");
        this.bephax$mode = this.bephax$sgAdvancedModes
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("mode"))
                            .description(
                                "NORMAL and WALLS: stock Meteor anti-knockback, flagged by Grim. GRIM_SKIP: only eats a velocity on a tick Grim cannot verify, and takes the hit otherwise."
                            ))
                        .defaultValue(InventoryManager.VelocityMode.GRIM_SKIP))
                    .build()
            );
        this.bephax$conceal = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("conceal"))
                            .description("Fixes velocity on servers with excessive setbacks"))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$wallsGroundOnly = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("ground-only"))
                                .description("Only applies velocity in walls while on ground"))
                            .defaultValue(false))
                        .visible(() -> this.bephax$mode.get() == InventoryManager.VelocityMode.WALLS))
                    .build()
            );
        this.bephax$wallsTrapped = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("walls-trapped"))
                                .description("Applies velocity while player head is trapped in blocks"))
                            .defaultValue(false))
                        .visible(() -> this.bephax$mode.get() == InventoryManager.VelocityMode.WALLS))
                    .build()
            );
        this.bephax$pushBlocks = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("nopush-blocks"))
                            .description("Prevent being pushed out of blocks (can leave you stuck inside). Required by GRIM_SKIP's in-wall exemption."))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$pushLiquids = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("nopush-liquids"))
                            .description("Prevents being pushed by flowing liquids in NORMAL and WALLS. GRIM_SKIP keeps vanilla currents."))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$pushFishhook = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("nopush-fishhook"))
                            .description("Prevents being pulled by fishing rod hooks"))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$skipFreezeTicks = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("skip-freeze-ticks"))
                                .description("Ticks to hold still after eating a velocity. Grim needs one clean tick; more only adds margin."))
                            .defaultValue(2))
                        .min(1)
                        .max(10)
                        .sliderRange(1, 6)
                        .visible(() -> this.bephax$mode.get() == InventoryManager.VelocityMode.GRIM_SKIP))
                    .build()
            );
        this.bephax$skipInWall = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("skip-in-wall"))
                                .description(
                                    "Eat velocity while your box is inside a solid block with a free horizontal neighbour, the one condition Grim exempts. Needs nopush-blocks."
                                ))
                            .defaultValue(true))
                        .visible(() -> this.bephax$mode.get() == InventoryManager.VelocityMode.GRIM_SKIP))
                    .build()
            );
        this.bephax$skipDebug = this.bephax$sgAdvancedModes
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("skip-debug"))
                                .description("Log why each velocity was eaten, taken, held or applied late"))
                            .defaultValue(false))
                        .visible(() -> this.bephax$mode.get() == InventoryManager.VelocityMode.GRIM_SKIP))
                    .build()
            );
    }

    public void onActivate() {
        this.bephax$resetState();
    }

    public void onDeactivate() {
        this.bephax$applyPending("module disabled");
        this.bephax$resetState();
        this.bephax$trackedPlayer = null;
        this.bephax$trackedWorld = null;
    }

    @Unique
    private void bephax$resetState() {
        this.bephax$concealVelocity = false;
        this.bephax$freezeTicksLeft.set(0);
        this.bephax$frozenTicks = 0;
        VelocityFreeze.set(false);
        this.bephax$teleportRefuseTicks.set(0);
        this.bephax$skipExempt = false;
        this.bephax$skipHold = false;
        this.bephax$lastPositionTick = Integer.MIN_VALUE;
        this.bephax$trackedPlayer = this.mc.player;
        this.bephax$trackedWorld = this.mc.level;
        synchronized (this.bephax$pendingLock) {
            this.bephax$clearPendingLocked();
        }
    }

    @Inject(
        method = {"onPacketReceive"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void cancelMeteorHandler(Receive event, CallbackInfo ci) {
        if (this.bephax$mode.get() != InventoryManager.VelocityMode.NORMAL) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"getHorizontal"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$getHorizontal(Setting<Double> setting, CallbackInfoReturnable<Double> cir) {
        if (setting == this.explosionsHorizontal && this.bephax$ownsExplosionScaling() || setting == this.liquidsHorizontal && this.bephax$vanillaFluids()) {
            cir.setReturnValue(1.0);
        }
    }

    @Inject(
        method = {"getVertical"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$getVertical(Setting<Double> setting, CallbackInfoReturnable<Double> cir) {
        if (setting == this.explosionsVertical && this.bephax$ownsExplosionScaling() || setting == this.liquidsVertical && this.bephax$vanillaFluids()) {
            cir.setReturnValue(1.0);
        }
    }

    @Unique
    private boolean bephax$ownsExplosionScaling() {
        return this.bephax$mode != null && this.bephax$mode.get() != InventoryManager.VelocityMode.NORMAL;
    }

    @Unique
    @EventHandler(
        priority = 100
    )
    private void onReceivePacket(Receive event) {
        if (!event.isCancelled() && this.mc.player != null && this.mc.level != null) {
            if (this.mc.getConnection() != null && event.connection == this.mc.getConnection().getConnection()) {
                if (event.packet instanceof ClientboundPingPacket ping) {
                    this.bephax$onPingReceived(ping.getId());
                } else if (event.packet instanceof ClientboundPlayerPositionPacket) {
                    this.bephax$onTeleport();
                } else if (event.packet instanceof ClientboundSetEntityMotionPacket packet && (Boolean)this.knockback.get()) {
                    EntityVelocityUpdateS2CPacketAccessor accessor = (EntityVelocityUpdateS2CPacketAccessor)(Object)packet;
                    if (accessor.getEntityId() != this.mc.player.getId()) {
                        return;
                    }

                    Vec3 velocity = accessor.getVelocity();
                    Vec3 resolved = this.bephax$resolveKnockback(velocity);
                    if (resolved == null) {
                        event.cancel();
                    } else {
                        this.bephax$takeKnockback(packet, velocity, resolved);
                    }
                } else if (event.packet instanceof ClientboundExplodePacket packet && (Boolean)this.explosions.get()) {
                    Vec3 knockback = packet.playerKnockback().orElse(Vec3.ZERO);
                    Vec3 resolved = this.bephax$resolveExplosion(knockback);
                    if (resolved == null) {
                        event.cancel();
                        this.bephax$playExplosionSound(packet);
                    } else {
                        this.bephax$takeExplosion(packet, knockback, resolved);
                    }
                } else if (event.packet instanceof ClientboundEntityEventPacket packetx
                    && packetx.getEventId() == 31
                    && (Boolean)this.bephax$pushFishhook.get()
                    && packetx.getEntity(this.mc.level) instanceof FishingHook hook
                    && hook.getHookedIn() == this.mc.player) {
                    event.cancel();
                }
            }
        }
    }

    @Unique
    private Vec3 bephax$resolveKnockback(Vec3 velocity) {
        if (this.bephax$concealVelocity && this.bephax$isZero(velocity)) {
            this.bephax$concealVelocity = false;
            return velocity;
        } else {
            return switch ((InventoryManager.VelocityMode)this.bephax$mode.get()) {
                case NORMAL -> velocity;
                case WALLS -> this.bephax$wallsApplies()
                    ? this.bephax$scale(velocity, (Double)this.knockbackHorizontal.get(), (Double)this.knockbackVertical.get())
                    : velocity;
                case GRIM_SKIP -> {
                    if (!this.bephax$isZero(velocity) && this.bephax$canEatVelocity()) {
                        this.bephax$armPending(velocity, null);
                        yield null;
                    } else {
                        yield this.bephax$foldTaken(velocity, null) ? null : velocity;
                    }
                }
            };
        }
    }

    @Unique
    private Vec3 bephax$resolveExplosion(Vec3 knockback) {
        return switch ((InventoryManager.VelocityMode)this.bephax$mode.get()) {
            case NORMAL -> knockback;
            case WALLS -> this.bephax$isPhased()
                ? this.bephax$scale(knockback, (Double)this.explosionsHorizontal.get(), (Double)this.explosionsVertical.get())
                : knockback;
            case GRIM_SKIP -> {
                if (this.bephax$isZero(knockback)) {
                    yield knockback;
                } else if (this.bephax$canEatVelocity()) {
                    this.bephax$armPending(null, knockback);
                    yield null;
                } else {
                    yield this.bephax$foldTaken(null, knockback) ? Vec3.ZERO : knockback;
                }
            }
        };
    }

    @Unique
    private boolean bephax$isZero(Vec3 velocity) {
        return velocity.x == 0.0 && velocity.y == 0.0 && velocity.z == 0.0;
    }

    @Unique
    private Vec3 bephax$scale(Vec3 velocity, double horizontal, double vertical) {
        if (horizontal == 0.0 && vertical == 0.0) {
            return null;
        } else {
            return horizontal == 1.0 && vertical == 1.0
                ? velocity
                : new Vec3(velocity.x * horizontal, velocity.y * vertical, velocity.z * horizontal);
        }
    }

    @Unique
    private void bephax$takeKnockback(ClientboundSetEntityMotionPacket packet, Vec3 original, Vec3 resolved) {
        if (resolved != original) {
            ((meteordevelopment.meteorclient.mixin.ClientboundSetEntityMotionPacketAccessor)(Object)packet).meteor$setMovement(resolved);
        }
    }

    @Unique
    private void bephax$takeExplosion(ClientboundExplodePacket packet, Vec3 original, Vec3 resolved) {
        if (resolved != original) {
            IClientboundExplodePacket explosionPacket = (IClientboundExplodePacket)(Object)packet;
            explosionPacket.meteor$setVelocityX((float)resolved.x);
            explosionPacket.meteor$setVelocityY((float)resolved.y);
            explosionPacket.meteor$setVelocityZ((float)resolved.z);
        }
    }

    @Unique
    private void bephax$onTeleport() {
        if ((Boolean)this.bephax$conceal.get()) {
            this.bephax$concealVelocity = true;
        }

        boolean dropped;
        synchronized (this.bephax$pendingLock) {
            dropped = this.bephax$pending;
            this.bephax$clearPendingLocked();
        }

        if (dropped) {
            this.bephax$skipLog("Held velocity dropped: teleport");
        }

        this.bephax$teleportRefuseTicks.set(2);
        this.bephax$releaseFreeze("teleport");
    }

    @Unique
    private void bephax$playExplosionSound(ClientboundExplodePacket packet) {
        Vec3 center = ((ExplosionS2CPacketAccessor)(Object)packet).getCenter();
        ClientLevel world = this.mc.level;
        this.mc
            .executeIfPossible(
                () -> {
                    if (world != null && this.mc.level == world) {
                        ((AccessorClientWorld)world)
                            .hookPlaySound(
                                center.x,
                                center.y,
                                center.z,
                                (SoundEvent)SoundEvents.GENERIC_EXPLODE.value(),
                                SoundSource.BLOCKS,
                                4.0F,
                                (1.0F + (RANDOM.nextFloat() - RANDOM.nextFloat()) * 0.2F) * 0.7F,
                                false,
                                RANDOM.nextLong()
                            );
                    }
                }
            );
    }

    @Unique
    private boolean bephax$wallsApplies() {
        return this.bephax$isPhased() || this.bephax$wallsTrapped.get() && this.bephax$isWallsTrapped()
            ? !(Boolean)this.bephax$wallsGroundOnly.get() || this.mc.player.onGround()
            : false;
    }

    @Unique
    @EventHandler(
        priority = -200
    )
    private void onTick(Pre event) {
        this.bephax$clientTick++;
        if (this.mc.player != this.bephax$trackedPlayer || this.mc.level != this.bephax$trackedWorld) {
            this.bephax$resetState();
        }

        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive()) {
            this.bephax$concealVelocity = false;
            boolean skip = this.bephax$mode.get() == InventoryManager.VelocityMode.GRIM_SKIP;
            this.bephax$skipHold = skip && this.bephax$computeSkipHold();
            this.bephax$skipExempt = this.bephax$skipHold && this.bephax$computeSkipExemption();
            String applyReason = this.bephax$pendingApplyReason();
            if (applyReason != null) {
                this.bephax$applyPending(applyReason);
            }

            this.bephax$tickFreeze();
        } else {
            this.bephax$resetState();
        }
    }

    @Unique
    @EventHandler
    private void onTickPost(Post event) {
        this.bephax$teleportRefuseTicks.getAndUpdate(left -> Math.max(0, left - 1));
    }

    @Unique
    @EventHandler(
        priority = -200
    )
    private void onSentPacket(Sent event) {
        if (this.mc.getConnection() != null && event.connection == this.mc.getConnection().getConnection()) {
            if (event.packet instanceof ServerboundPongPacket pong) {
                this.bephax$onPongSent(pong.getId());
            } else if (event.packet instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
                this.bephax$onPositionSent();
            }
        }
    }

    @Unique
    @EventHandler
    private void onPushOutOfBlocks(PushOutOfBlocksEvent event) {
        if ((Boolean)this.bephax$pushBlocks.get()) {
            event.cancel();
        }
    }

    @Unique
    @EventHandler
    private void onPushFluids(PushFluidsEvent event) {
        if ((Boolean)this.bephax$pushLiquids.get() && !this.bephax$vanillaFluids()) {
            event.cancel();
        }
    }

    @Unique
    private boolean bephax$vanillaFluids() {
        return this.bephax$mode != null && this.bephax$mode.get() == InventoryManager.VelocityMode.GRIM_SKIP;
    }

    @Unique
    @EventHandler
    private void bephax$onGameLeft(GameLeftEvent event) {
        this.bephax$resetState();
        this.bephax$trackedPlayer = null;
        this.bephax$trackedWorld = null;
    }

    @Unique
    private boolean bephax$canEatVelocity() {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (this.mc.player != this.bephax$trackedPlayer || this.mc.level != this.bephax$trackedWorld) {
            return false;
        } else if (this.bephax$miningNeedsPosition()) {
            return this.bephax$refuse("mining requires position packets");
        } else if (this.mc.player.isPassenger()) {
            return this.bephax$refuse("in vehicle");
        } else if (this.bephax$teleportRefuseTicks.get() > 0) {
            return this.bephax$refuse("teleport - the ack sends a position packet and a setback velocity must be applied");
        } else if (!this.bephax$skipHold) {
            return this.bephax$refuse("airborne or gliding - the tick sends a position packet anyway");
        } else {
            return !this.bephax$skipExempt ? this.bephax$refuse("no exemption (pushing block / climbable / firework)") : true;
        }
    }

    @Unique
    private boolean bephax$computeSkipHold() {
        return !this.mc.player.isFallFlying() && !this.bephax$miningNeedsPosition()
            ? this.mc.player.onGround() || this.mc.player.onClimbable() && this.mc.player.isShiftKeyDown()
            : false;
    }

    @Unique
    private boolean bephax$miningNeedsPosition() {
        BepMine mine = (BepMine)Modules.get().get(BepMine.class);
        return mine != null && mine.needsMiningTickPacket();
    }

    @Unique
    private boolean bephax$computeSkipExemption() {
        if (this.bephax$hasAttachedFirework()) {
            return true;
        } else {
            return this.bephax$isNearClimbable()
                ? true
                : (Boolean)this.bephax$skipInWall.get() && (Boolean)this.bephax$pushBlocks.get() && this.bephax$grimWouldPushOutOfBlock();
        }
    }

    @Unique
    private boolean bephax$grimWouldPushOutOfBlock() {
        if (!this.mc.player.noPhysics && !this.mc.player.isPassenger()) {
            LocalPlayerAccessor last = (LocalPlayerAccessor)this.mc.player;
            double x = last.getXLast();
            double y = last.getYLast();
            double z = last.getZLast();
            float width = this.mc.player.getBbWidth();
            float height = this.mc.player.getBbHeight();
            return !this.bephax$pushesAt(x, y, z, width, height) ? false : height == 1.8F || this.bephax$pushesAt(x, y, z, width, 1.8F);
        } else {
            return false;
        }
    }

    @Unique
    private boolean bephax$pushesAt(double x, double y, double z, float width, float height) {
        double minY = y;
        double maxY = y + height;
        double off = width * 0.35;
        double[][] samples = new double[][]{{x - off, z + off}, {x - off, z - off}, {x + off, z - off}, {x + off, z + off}};

        for (double[] sample : samples) {
            int bx = Mth.floor(sample[0]);
            int bz = Mth.floor(sample[1]);
            if (this.bephax$grimSuffocatesOwn(bx, bz, minY, maxY)) {
                for (Direction dir : HORIZONTALS) {
                    if (!this.bephax$grimSuffocatesNeighbour(bx + dir.getStepX(), bz + dir.getStepZ(), minY, maxY)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    @Unique
    private boolean bephax$grimSuffocatesOwn(int bx, int bz, double minY, double maxY) {
        MutableBlockPos pos = new MutableBlockPos();

        for (int y = Mth.floor(minY + 1.0E-7); y < Mth.ceil(maxY - 1.0E-7); y++) {
            pos.set(bx, y, bz);
            BlockState state = this.mc.level.getBlockState(pos);
            if (state.isSuffocating(this.mc.level, pos) && state.isCollisionShapeFullBlock(this.mc.level, pos)) {
                return true;
            }
        }

        return false;
    }

    @Unique
    private boolean bephax$grimSuffocatesNeighbour(int nx, int nz, double minY, double maxY) {
        AABB column = new AABB(nx, minY, nz, nx + 1.0, maxY, nz + 1.0).deflate(1.0E-7);
        if (this.mc.level.collidesWithSuffocatingBlock(this.mc.player, column)) {
            return true;
        } else {
            MutableBlockPos pos = new MutableBlockPos();

            for (int y = Mth.floor(minY + 1.0E-7); y < Mth.ceil(maxY - 1.0E-7); y++) {
                pos.set(nx, y, nz);
                BlockState state = this.mc.level.getBlockState(pos);
                if (state.blocksMotion()
                    && state.isCollisionShapeFullBlock(this.mc.level, pos)
                    && !state.is(BlockTags.LEAVES)
                    && !state.is(BlockTags.IMPERMEABLE)) {
                    return true;
                }
            }

            return false;
        }
    }

    @Unique
    private boolean bephax$isNearClimbable() {
        return PositionUtil.getAllInBox(this.mc.player.getBoundingBox().move(0.0, -2.0E-4, 0.0))
            .stream()
            .anyMatch(
                blockPos -> {
                    BlockState state = this.mc.level.getBlockState(blockPos);
                    return state.is(BlockTags.CLIMBABLE)
                        || state.is(Blocks.POWDER_SNOW)
                            && this.mc.player.getItemBySlot(EquipmentSlot.FEET).is(Items.LEATHER_BOOTS);
                }
            );
    }

    @Unique
    private boolean bephax$hasAttachedFirework() {
        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity firework
                && firework.isAlive()
                && ((FireworkRocketEntityAccessor)firework).getAttachedToEntity() == this.mc.player) {
                return true;
            }
        }

        return false;
    }

    @Unique
    private boolean bephax$refuse(String reason) {
        this.bephax$skipLog("Took velocity: " + reason);
        return false;
    }

    @Unique
    private void bephax$skipLog(String message) {
        if ((Boolean)this.bephax$skipDebug.get()) {
            this.mc.executeIfPossible(() -> this.info(message, new Object[0]));
        }
    }

    @Unique
    private void bephax$armPending(Vec3 set, Vec3 add) {
        synchronized (this.bephax$pendingLock) {
            this.bephax$foldLocked(set, add);
            this.bephax$pendingApplyNow = false;
        }

        int ticks = (Integer)this.bephax$skipFreezeTicks.get();
        int held = this.bephax$freezeTicksLeft.updateAndGet(left -> Math.max(left, ticks));
        this.bephax$skipLog("Ate velocity, holding " + held + " tick(s)");
    }

    @Unique
    private boolean bephax$foldTaken(Vec3 set, Vec3 add) {
        synchronized (this.bephax$pendingLock) {
            if (!this.bephax$pending) {
                return false;
            }

            this.bephax$foldLocked(set, add);
            this.bephax$pendingApplyNow = true;
        }

        this.bephax$skipLog("Taken velocity folded into the held one");
        return true;
    }

    @Unique
    private void bephax$foldLocked(Vec3 set, Vec3 add) {
        if (set != null) {
            this.bephax$pendingSet = set;
            this.bephax$pendingAdd = Vec3.ZERO;
        } else {
            this.bephax$pendingAdd = this.bephax$pendingAdd.add(add);
        }

        this.bephax$pending = true;
        this.bephax$transaction.arm(this.bephax$clientTick);
    }

    @Unique
    private void bephax$clearPendingLocked() {
        this.bephax$pending = false;
        this.bephax$pendingSet = null;
        this.bephax$pendingAdd = Vec3.ZERO;
        this.bephax$pendingApplyNow = false;
        this.bephax$transaction.reset();
    }

    @Unique
    private void bephax$onPingReceived(int id) {
        synchronized (this.bephax$pendingLock) {
            if (this.bephax$pending) {
                this.bephax$transaction.pingReceived(id);
            }
        }
    }

    @Unique
    private void bephax$onPongSent(int id) {
        synchronized (this.bephax$pendingLock) {
            if (this.bephax$pending) {
                this.bephax$transaction.pongDispatched(id);
            }
        }
    }

    @Unique
    private boolean bephax$awaitingBreadPong() {
        synchronized (this.bephax$pendingLock) {
            return this.bephax$pending && this.bephax$transaction.awaitingPong();
        }
    }

    @Unique
    private void bephax$onPositionSent() {
        int tick = this.bephax$clientTick;
        boolean afterSilentTick = this.bephax$lastPositionTick != tick - 1;
        this.bephax$lastPositionTick = tick;
        boolean overdue = false;
        boolean discharged;
        synchronized (this.bephax$pendingLock) {
            discharged = this.bephax$pending && this.bephax$transaction.mayDischarge();
            if (discharged) {
                this.bephax$clearPendingLocked();
            } else if (this.bephax$pending && !this.bephax$pendingApplyNow && this.bephax$transaction.pingOverdue(tick)) {
                this.bephax$pendingApplyNow = true;
                overdue = true;
            }
        }

        if (discharged) {
            this.bephax$skipLog(
                afterSilentTick
                    ? "Position dispatched after a silent tick; local velocity window closed (server result unknown)"
                    : "Position dispatched on consecutive ticks; local velocity window closed without a silent predecessor"
            );
            this.bephax$releaseFreeze("velocity resolved");
        } else if (overdue) {
            this.bephax$skipLog("Position dispatched with no ping a full tick after the eat; applying the held velocity");
        }
    }

    @Unique
    private String bephax$pendingApplyReason() {
        synchronized (this.bephax$pendingLock) {
            if (!this.bephax$pending) {
                return null;
            } else if (this.bephax$pendingApplyNow) {
                return "taken velocity";
            } else if (!this.bephax$skipHold) {
                return "a position-less tick is no longer available";
            } else {
                return !this.bephax$skipExempt ? "exemption lost" : null;
            }
        }
    }

    @Unique
    private void bephax$applyPending(String reason) {
        Vec3 set;
        Vec3 add;
        synchronized (this.bephax$pendingLock) {
            if (!this.bephax$pending) {
                return;
            }

            set = this.bephax$pendingSet;
            add = this.bephax$pendingAdd;
            this.bephax$clearPendingLocked();
        }

        this.bephax$releaseFreeze(reason);
        if (this.mc.player != null && this.mc.player == this.bephax$trackedPlayer && this.mc.level == this.bephax$trackedWorld) {
            Vec3 base = set != null ? set : this.mc.player.getDeltaMovement();
            this.mc.player.setDeltaMovement(base.add(add));
            this.bephax$skipLog("Applied held velocity: " + reason);
        }
    }

    @Unique
    private void bephax$releaseFreeze(String reason) {
        VelocityFreeze.set(false);
        if (this.bephax$freezeTicksLeft.getAndSet(0) > 0) {
            this.bephax$skipLog("Freeze released (" + reason + ")");
        }
    }

    @Unique
    private void bephax$tickFreeze() {
        if (this.bephax$awaitingBreadPong()) {
            int ticks = (Integer)this.bephax$skipFreezeTicks.get();
            this.bephax$freezeTicksLeft.updateAndGet(left -> Math.max(left, ticks));
        }

        if (this.bephax$freezeTicksLeft.get() > 0 && this.bephax$frozenTicks >= 10) {
            this.bephax$frozenTicks = 0;
            this.bephax$applyPending("freeze capped");
            this.bephax$releaseFreeze("freeze capped");
        } else if (this.bephax$freezeTicksLeft.getAndUpdate(left -> Math.max(0, left - 1)) <= 0) {
            this.bephax$frozenTicks = 0;
            VelocityFreeze.set(false);
        } else {
            this.bephax$frozenTicks++;
            VelocityFreeze.set(true);
            Vec3 delta = this.mc.player.getDeltaMovement();
            this.mc.player.setDeltaMovement(0.0, this.mc.player.onGround() ? Math.min(delta.y, 0.0) : delta.y, 0.0);
        }
    }

    @Unique
    private boolean bephax$isWallsTrapped() {
        if (this.mc.player != null && this.mc.level != null) {
            BlockPos headPos = this.mc.player.blockPosition().above(this.mc.player.isVisuallyCrawling() ? 1 : 2);
            if (this.mc.level.getBlockState(headPos).canBeReplaced()) {
                return false;
            } else {
                List<BlockPos> surroundPos = this.bephax$getSurroundNoDown(this.mc.player.blockPosition());
                return surroundPos.stream()
                    .noneMatch(
                        blockPos -> this.mc.level.getBlockState(this.mc.player.isVisuallyCrawling() ? blockPos : blockPos.above()).canBeReplaced()
                    );
            }
        } else {
            return false;
        }
    }

    @Unique
    private List<BlockPos> bephax$getSurroundNoDown(BlockPos center) {
        List<BlockPos> positions = new ArrayList<>();
        positions.add(center.north());
        positions.add(center.south());
        positions.add(center.east());
        positions.add(center.west());
        return positions;
    }

    @Unique
    private boolean bephax$isPhased() {
        return this.mc.player != null && this.mc.level != null
            ? PositionUtil.getAllInBox(this.mc.player.getBoundingBox())
                .stream()
                .anyMatch(blockPos -> !this.mc.level.getBlockState(blockPos).canBeReplaced())
            : false;
    }
}
