package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.AllayAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ActionInput;
import bep.hax.util.RotationUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.passive.AbstractNautilusEntity;
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.passive.DonkeyEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.HorseEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.FlowerBlock;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.MathHelper;
import net.minecraft.entity.passive.OcelotEntity;
import net.minecraft.world.RaycastContext;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.ArmadilloEntity;
import net.minecraft.util.math.BlockPos.Mutable;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;

public class AutoBreed extends Module {
    private static final int LOVE_TICKS = 600;
    private static final int PARENT_COOLDOWN_TICKS = 6000;
    private static final double MATE_RANGE = 8.0;
    private static final double BABY_SCAN_RANGE = 16.0;
    private static final byte EVENT_IN_LOVE = 18;
    private static final int SWAP_RELEASE_TICKS = 3;
    private static final int ENGAGE_TIMEOUT = 40;
    private static final int NOTIFY_INTERVAL = 200;
    private static final Set<EntityType<?>> BREEDABLE = Set.of(
        EntityType.COW,
        EntityType.MOOSHROOM,
        EntityType.SHEEP,
        EntityType.PIG,
        EntityType.CHICKEN,
        EntityType.RABBIT,
        EntityType.TURTLE,
        EntityType.HORSE,
        EntityType.DONKEY,
        EntityType.LLAMA,
        EntityType.TRADER_LLAMA,
        EntityType.WOLF,
        EntityType.CAT,
        EntityType.OCELOT,
        EntityType.PANDA,
        EntityType.FOX,
        EntityType.BEE,
        EntityType.GOAT,
        EntityType.AXOLOTL,
        EntityType.STRIDER,
        EntityType.CAMEL,
        EntityType.SNIFFER,
        EntityType.FROG,
        EntityType.HOGLIN,
        EntityType.ARMADILLO,
        EntityType.NAUTILUS,
        EntityType.ALLAY
    );
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgMobs = this.settings.createGroup("Mobs");
    private final SettingGroup sgRotation = this.settings.createGroup("Rotation");
    private final SettingGroup sgTiming = this.settings.createGroup("Timing");
    private final Setting<Set<EntityType<?>>> entities = this.sgMobs
        .add(
            ((Builder)((Builder)new Builder().name("entities")).description("Which mobs to breed. Only mobs that can actually be bred are listed."))
                .defaultValue(BREEDABLE.toArray(new EntityType[0]))
                .filter(BREEDABLE::contains)
                .build()
        );
    private final Setting<Double> range = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("range"))
                    .description("Distance from your eyes to the mob's hitbox. The server rejects entity interactions past 3 blocks."))
                .defaultValue(3.0)
                .min(1.0)
                .max(3.0)
                .sliderRange(1.0, 3.0)
                .build()
        );
    private final Setting<Boolean> requireMate = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("require-mate"))
                        .description(
                            "Only feed a mob with a valid partner within 8 blocks, the range its breeding goal searches. Allays duplicate alone and ignore this."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> finishPairs = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("finish-pairs"))
                        .description("Feed the partner of an already loving mob first, so both love windows overlap instead of expiring one after the other."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> lineOfSight = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("line-of-sight"))
                        .description("Skip mobs with a block between you and the point you would click."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> feedBabies = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("feed-babies"))
                        .description("Also feed babies to speed up their growth. Costs one item per feed and never breeds anything."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> pandaBamboo = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("panda-bamboo"))
                        .description("Only feed pandas with bamboo within 8 blocks; without it their breeding goal refuses to run."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> notify = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("notify"))
                        .description("Warn in chat when a mob is skipped for a reason you can fix (scared armadillo, panda without bamboo)."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> rotate = this.sgRotation
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("rotate"))
                        .description("Aim at the mob with the shared server-side rotation before clicking. Off only feeds mobs your crosshair is already on."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> feedDelay = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("feed-delay"))
                        .description("Ticks between two feeds."))
                    .defaultValue(6))
                .min(1)
                .max(60)
                .sliderRange(1, 20)
                .build()
        );
    private final Setting<Integer> confirmTicks = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("confirm-timeout"))
                        .description("Ticks to wait for the server's love hearts before treating a feed as refused. Raise it on a high ping server."))
                    .defaultValue(12))
                .min(4)
                .max(60)
                .sliderRange(4, 30)
                .build()
        );
    private final Queue<EntityStatusS2CPacket> loveEvents = new ConcurrentLinkedQueue<>();
    private final Map<UUID, AutoBreed.Tracked> tracked = new HashMap<>();
    private final Map<String, Long> notified = new HashMap<>();
    private final Map<UUID, AutoBreed.BambooCheck> bambooChecks = new HashMap<>();
    private Set<Integer> knownBabies = new HashSet<>();
    private long tick;
    private ClientWorld activeLevel;
    private ClientPlayerEntity activePlayer;
    private AutoBreed.State state = AutoBreed.State.IDLE;
    private MobEntity target;
    private int delay;
    private int settleTicks;
    private int engageTicks;
    private int confirmWaited;
    private int feedSlot = -1;
    private Item feedItem;
    private int feedCount;
    private boolean feedStaged;

    public AutoBreed() {
        super(Bep.CATEGORY, "auto-breed", "Feeds every breedable mob in reach the moment it can actually breed.");
    }

    public void onActivate() {
        this.activeLevel = this.mc.world;
        this.activePlayer = this.mc.player;
        this.reset();
        this.tracked.clear();
        this.notified.clear();
        this.bambooChecks.clear();
        this.loveEvents.clear();
        this.knownBabies = this.currentBabies();
    }

    public void onDeactivate() {
        this.reset();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        this.clearAim();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.onDeactivate();
        this.loveEvents.clear();
        this.activeLevel = null;
        this.activePlayer = null;
    }

    private void reset() {
        this.state = AutoBreed.State.IDLE;
        this.target = null;
        this.delay = 0;
        this.settleTicks = 0;
        this.engageTicks = 0;
        this.confirmWaited = 0;
        this.feedSlot = -1;
        this.feedItem = null;
        this.feedCount = 0;
        this.feedStaged = false;
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (this.mc.getNetworkHandler() != null && event.connection == this.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof EntityStatusS2CPacket packet && packet.getStatus() == 18) {
                this.loveEvents.add(packet);
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.activeLevel != this.mc.world || this.activePlayer != this.mc.player) {
                this.onDeactivate();
                this.onActivate();
            }

            this.tick++;
            this.drainLoveEvents();
            this.trackBabies();
            this.prune();
            if (!ActionInput.pending() && !SwapManager.getInstance().isActionConflictTick() && !this.mc.player.isRiding()) {
                switch (this.state) {
                    case IDLE:
                        this.tickIdle();
                        break;
                    case ENGAGE:
                        this.tickEngage();
                        break;
                    case CONFIRM:
                        this.tickConfirm();
                }
            } else {
                this.clearAim();
                SwapManager.getInstance().releaseNow(this);
                if (this.state == AutoBreed.State.CONFIRM) {
                    this.tickConfirm();
                } else if (this.state == AutoBreed.State.ENGAGE) {
                    this.abort();
                }
            }
        } else {
            this.loveEvents.clear();
            this.clearAim();
            this.reset();
        }
    }

    private void tickIdle() {
        if (this.delay > 0) {
            this.delay--;
        } else {
            MobEntity picked = this.pickTarget();
            if (picked == null) {
                this.clearAim();
            } else {
                this.target = picked;
                this.state = AutoBreed.State.ENGAGE;
                this.settleTicks = 0;
                this.engageTicks = 0;
                if (BepSettings.debug()) {
                    this.info("Targeting %s.", new Object[]{this.name(picked)});
                }
            }
        }
    }

    private void tickEngage() {
        MobEntity mob = this.target;
        if (mob != null && this.isViable(mob)) {
            if (++this.engageTicks > 40) {
                this.skip(mob, 40);
                this.abort();
            } else {
                int slot = this.foodSlot(mob);
                if (!BepSettings.swapEnabled()) {
                    if (!this.isBreedingItem(mob, this.mc.player.getMainHandStack())) {
                        this.skip(mob, 100);
                        this.abort();
                        return;
                    }

                    slot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                }

                if (slot == -1) {
                    slot = DeepSwapManager.getInstance().reach(this, stack -> this.isBreedingItem(mob, stack), 2, 3, true);
                    if (slot == -1) {
                        if (this.hasFood(mob)) {
                            return;
                        }

                        this.skip(mob, 100);
                        this.abort();
                        return;
                    }
                }

                this.keepStage(slot);
                if (SwapManager.getInstance().hold(this, slot, 2, BepSettings.silentSwap(), 3)) {
                    if (this.canRotate()) {
                        Vec3d aim = this.aimPoint(mob);
                        float[] rotation = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), aim);
                        if (!RotationUtils.getInstance().setRotationSilent(this, 2, rotation[0], rotation[1], BepSettings.aimTurnSpeed())) {
                            return;
                        }

                        if (!RotationUtils.getInstance().isAlignedFor(this)) {
                            this.settleTicks = 0;
                            return;
                        }

                        if (this.settleTicks++ < 1) {
                            return;
                        }
                    }

                    Vec3d hit = this.aimHit(mob);
                    if (hit == null) {
                        if (!this.canRotate()) {
                            this.skip(mob, 40);
                            this.abort();
                        }
                    } else {
                        ItemStack food = this.mc.player.getInventory().getStack(slot);
                        this.feedSlot = slot;
                        this.feedItem = food.getItem();
                        this.feedCount = food.getCount();
                        this.feedStaged = slot == DeepSwapManager.getInstance().stagedSlot(this);
                        if (this.interact(mob, hit)) {
                            this.state = AutoBreed.State.CONFIRM;
                            this.confirmWaited = 0;
                            this.delay = (Integer)this.feedDelay.get();
                            if (BepSettings.debug()) {
                                this.info("Fed %s with %s.", new Object[]{this.name(mob), food.getName().getString()});
                            }
                        }
                    }
                }
            }
        } else {
            this.abort();
        }
    }

    private void tickConfirm() {
        MobEntity mob = this.target;
        if (mob != null && mob.isAlive()) {
            this.keepStage(this.feedSlot);
            if (mob.isBaby()) {
                if (!this.feedStaged || DeepSwapManager.getInstance().stagedSlot(this) == this.feedSlot) {
                    ItemStack now = this.mc.player.getInventory().getStack(this.feedSlot);
                    if (now.getItem() != this.feedItem || now.getCount() < this.feedCount) {
                        this.succeed(mob);
                        return;
                    }
                }
            } else {
                AutoBreed.Tracked entry = this.tracked.get(mob.getUuid());
                if (entry != null && entry.loveUntil > this.tick) {
                    this.succeed(mob);
                    return;
                }
            }

            if (++this.confirmWaited >= (Integer)this.confirmTicks.get()) {
                AutoBreed.Tracked entry = this.entry(mob.getUuid());
                entry.failures++;

                entry.readyAt = this.tick + switch (entry.failures) {
                    case 1 -> 100L;
                    case 2 -> 600L;
                    default -> 6000L;
                };
                if (BepSettings.debug()) {
                    this.info("%s refused the food (attempt %d).", new Object[]{this.name(mob), entry.failures});
                }

                this.endCycle();
            }
        } else {
            this.abort();
        }
    }

    private void succeed(MobEntity mob) {
        this.entry(mob.getUuid()).failures = 0;
        this.endCycle();
    }

    private void abort() {
        this.delay = Math.max(this.delay, (Integer)this.feedDelay.get());
        this.endCycle();
    }

    private void endCycle() {
        this.target = null;
        this.state = AutoBreed.State.IDLE;
        this.settleTicks = 0;
        this.engageTicks = 0;
        this.confirmWaited = 0;
        this.feedSlot = -1;
        this.feedItem = null;
        this.feedStaged = false;
        this.clearAim();
    }

    private void clearAim() {
        RotationUtils rotation = RotationUtils.getInstance();
        if (rotation.isOwner(this) || rotation.isOwnDecay(this)) {
            rotation.clearRotations(this);
        }
    }

    private boolean canRotate() {
        return (Boolean)this.rotate.get() && !this.mc.player.isGliding() && !this.mc.player.isSwimming() && !this.mc.player.hasVehicle();
    }

    private boolean interact(MobEntity mob, Vec3d hit) {
        if (this.mc.getNetworkHandler() == null) {
            return false;
        } else {
            Vec3d location = hit.subtract(mob.getX(), mob.getY(), mob.getZ());
            boolean sneaking = this.mc.player.isSneaking();
            this.mc.getNetworkHandler().sendPacket(PlayerInteractEntityC2SPacket.interactAt(mob, sneaking, Hand.MAIN_HAND, location));
            this.mc.getNetworkHandler().sendPacket(PlayerInteractEntityC2SPacket.interact(mob, sneaking, Hand.MAIN_HAND));
            return true;
        }
    }

    private Vec3d aimPoint(MobEntity mob) {
        Vec3d eye = this.mc.player.getEyePos();
        Box box = mob.getBoundingBox();
        if (box.contains(eye)) {
            return box.getCenter();
        } else {
            Box inner = box.contract(
                Math.min(0.25, box.getLengthX() * 0.3), Math.min(0.25, box.getLengthY() * 0.3), Math.min(0.25, box.getLengthZ() * 0.3)
            );
            Vec3d centre = box.getCenter();
            Vec3d closest = new Vec3d(
                MathHelper.clamp(eye.x, inner.minX, inner.maxX),
                MathHelper.clamp(eye.y, inner.minY, inner.maxY),
                MathHelper.clamp(eye.z, inner.minZ, inner.maxZ)
            );
            if (closest.squaredDistanceTo(eye) < 0.01) {
                return centre;
            } else if (!(Boolean)this.lineOfSight.get()) {
                return closest;
            } else {
                Vec3d head = new Vec3d(centre.x, inner.maxY, centre.z);

                for (Vec3d candidate : new Vec3d[]{closest, head, centre}) {
                    if (!this.blocked(eye, candidate)) {
                        return candidate;
                    }
                }

                return closest;
            }
        }
    }

    private Vec3d aimHit(MobEntity mob) {
        RotationUtils rotations = RotationUtils.getInstance();
        Vec3d eye = this.mc.player.getEyePos();
        double reach = Math.min((Double)this.range.get(), this.mc.player.getEntityInteractionRange());
        Box box = mob.getBoundingBox();
        if (box.contains(eye)) {
            return eye;
        } else {
            Vec3d hit = this.clip(box, eye, reach, rotations.getServerYaw(), rotations.getServerPitch());
            return hit != null && (!this.lineOfSight.get() || !this.blocked(eye, hit)) ? hit : null;
        }
    }

    private Vec3d clip(Box box, Vec3d eye, double reach, float yaw, float pitch) {
        Vec3d end = eye.add(RotationUtils.getRotationVector(pitch, yaw).multiply(reach));
        Optional<Vec3d> hit = box.raycast(eye, end);
        return hit.orElse(null);
    }

    private boolean blocked(Vec3d eye, Vec3d hit) {
        return this.mc.world.raycast(new RaycastContext(eye, hit, ShapeType.COLLIDER, FluidHandling.NONE, this.mc.player)).getType()
            != Type.MISS;
    }

    private MobEntity pickTarget() {
        MobEntity best = null;
        int bestScore = Integer.MIN_VALUE;
        double bestDistance = Double.MAX_VALUE;
        Vec3d eye = this.mc.player.getEyePos();
        double reach = Math.min((Double)this.range.get(), this.mc.player.getEntityInteractionRange());

        for (Entity entity : this.mc
            .world
            .getOtherEntities(
                this.mc.player,
                this.mc.player.getBoundingBox().expand(reach + 1.0),
                e -> e instanceof MobEntity mobx && this.isViable(mobx) && this.hasFood(mobx)
            )) {
            MobEntity mob = (MobEntity)entity;
            int score = this.score(mob);
            if (score >= 0) {
                double distance = mob.getBoundingBox().squaredMagnitude(eye);
                if (score > bestScore || score == bestScore && distance < bestDistance) {
                    best = mob;
                    bestScore = score;
                    bestDistance = distance;
                }
            }
        }

        return best;
    }

    private int score(MobEntity mob) {
        if (mob.isBaby()) {
            return 0;
        } else if (mob instanceof AllayEntity) {
            return 3;
        } else {
            boolean partnerInLove = false;
            boolean partnerReady = false;

            for (MobEntity other : this.mates(mob)) {
                AutoBreed.Tracked entry = this.tracked.get(other.getUuid());
                if (entry != null && entry.loveUntil > this.tick) {
                    partnerInLove = true;
                    break;
                }

                if (!partnerReady && (entry == null || entry.readyAt <= this.tick) && this.canBreedNow(other) && this.hasFood(other)) {
                    partnerReady = true;
                }
            }

            if (partnerInLove) {
                return this.finishPairs.get() ? 4 : 2;
            } else if (partnerReady) {
                return 2;
            } else {
                return this.requireMate.get() ? -1 : 1;
            }
        }
    }

    private List<MobEntity> mates(MobEntity mob) {
        List<MobEntity> result = new ArrayList<>();
        Class<?> group = this.mateGroup(mob);

        for (Entity entity : this.mc
            .world
            .getOtherEntities(
                mob,
                mob.getBoundingBox().expand(8.0),
                e -> {
                    if (!(e instanceof MobEntity other && !other.isBaby() && other.isAlive())) {
                        return false;
                    } else {
                        return this.mateGroup(other) == group && !(other.squaredDistanceTo(mob) > 64.0)
                            ? !(other instanceof TameableEntity tameable && (!tameable.isTamed() || tameable.isInSittingPose()))
                            : false;
                    }
                }
            )) {
            result.add((MobEntity)entity);
        }

        return result;
    }

    private Class<?> mateGroup(MobEntity mob) {
        if (mob instanceof HorseEntity || mob instanceof DonkeyEntity) {
            return AbstractHorseEntity.class;
        } else {
            return mob instanceof LlamaEntity ? LlamaEntity.class : mob.getClass();
        }
    }

    private boolean isViable(MobEntity mob) {
        if (mob.isAlive() && mob != this.mc.player.getVehicle()) {
            if (!((Set)this.entities.get()).contains(mob.getType())) {
                return false;
            } else {
                Vec3d eye = this.mc.player.getEyePos();
                double reach = Math.min((Double)this.range.get(), this.mc.player.getEntityInteractionRange());
                if (mob.getBoundingBox().squaredMagnitude(eye) > reach * reach) {
                    return false;
                } else {
                    AutoBreed.Tracked entry = this.tracked.get(mob.getUuid());
                    return entry == null || entry.loveUntil <= this.tick && entry.readyAt <= this.tick ? this.canBreedNow(mob) : false;
                }
            }
        } else {
            return false;
        }
    }

    private boolean canBreedNow(MobEntity mob) {
        if (mob instanceof AllayEntity allay) {
            return allay.isDancing() && ((AllayAccessor)allay).invokeCanDuplicate();
        } else if (!(mob instanceof AnimalEntity animal)) {
            return false;
        } else if (animal.isBaby()) {
            return (Boolean)this.feedBabies.get();
        } else if (!animal.canEat()) {
            if (animal instanceof ArmadilloEntity armadillo && armadillo.isEntityThreatening(this.mc.player)) {
                this.warn("armadillo", "An armadillo rolled up because you are sprinting or riding - it will not eat until it unrolls.");
            }

            return false;
        } else if (animal instanceof TameableEntity tameable && (!tameable.isTamed() || tameable.isInSittingPose())) {
            return false;
        } else if (animal instanceof OcelotEntity ocelot && !ocelot.isTrusting()) {
            return false;
        } else if ((animal instanceof WolfEntity || animal instanceof CatEntity || animal instanceof AbstractNautilusEntity)
            && animal.getHealth() < animal.getMaxHealth()) {
            return false;
        } else if (!(
            animal instanceof AbstractHorseEntity horse
                && (!horse.isTame() || horse.hasPassengers() || horse.hasVehicle() || horse.getHealth() < horse.getMaxHealth())
        )) {
            if (animal instanceof SnifferEntity sniffer) {
                SnifferEntity.State sniffing = sniffer.getState();
                if (sniffing != SnifferEntity.State.IDLING && sniffing != SnifferEntity.State.SCENTING && sniffing != SnifferEntity.State.FEELING_HAPPY) {
                    return false;
                }
            }

            if (animal instanceof PandaEntity panda) {
                if (panda.isSitting() || panda.isTouchingWater() || panda.getAskForBambooTicks() > 0) {
                    return false;
                }

                if ((Boolean)this.pandaBamboo.get() && !this.bambooNear(panda)) {
                    this.warn("panda", "No bamboo within 8 blocks of a panda - it eats the bamboo instead of breeding.");
                    return false;
                }
            }

            return !this.mc.player.isSneaking() || !(animal instanceof AbstractHorseEntity) && !(animal instanceof AbstractNautilusEntity);
        } else {
            return false;
        }
    }

    private boolean bambooNear(PandaEntity panda) {
        BlockPos origin = panda.getBlockPos();
        AutoBreed.BambooCheck cached = this.bambooChecks.get(panda.getUuid());
        if (cached != null && cached.expiresAt() > this.tick && cached.pos().equals(origin)) {
            return cached.found();
        } else {
            boolean found = false;
            Mutable pos = new Mutable();

            label42:
            for (int y = 0; y < 3 && !found; y++) {
                for (int x = -7; x <= 7; x++) {
                    for (int z = -7; z <= 7; z++) {
                        pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                        if (this.mc.world.getBlockState(pos).isOf(Blocks.BAMBOO)) {
                            found = true;
                            break label42;
                        }
                    }
                }
            }

            this.bambooChecks.put(panda.getUuid(), new AutoBreed.BambooCheck(origin, this.tick + 40L, found));
            return found;
        }
    }

    private int foodSlot(MobEntity mob) {
        for (int slot = 0; slot < 9; slot++) {
            if (this.isBreedingItem(mob, this.mc.player.getInventory().getStack(slot))) {
                return slot;
            }
        }

        return -1;
    }

    private boolean hasFood(MobEntity mob) {
        return this.foodSlot(mob) != -1 ? true : DeepSwapManager.getInstance().canReach(this, stack -> this.isBreedingItem(mob, stack));
    }

    private void keepStage(int slot) {
        if (slot != -1 && slot == DeepSwapManager.getInstance().stagedSlot(this)) {
            DeepSwapManager.getInstance().scheduleRestore(this, 3);
        }
    }

    private boolean isBreedingItem(MobEntity mob, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        } else if (mob instanceof AllayEntity) {
            return stack.isIn(ItemTags.DUPLICATES_ALLAYS);
        } else if (mob instanceof LlamaEntity) {
            return stack.isOf(Items.HAY_BLOCK);
        } else if (mob instanceof CamelEntity) {
            return stack.isOf(Items.CACTUS);
        } else if (!(mob instanceof AbstractHorseEntity)) {
            return !(mob instanceof AnimalEntity animal && animal.isBreedingItem(stack))
                ? false
                : !(animal instanceof BeeEntity)
                    || !(stack.getItem() instanceof BlockItem item && item.getBlock() instanceof FlowerBlock flower && flower.getContactEffect() != null);
        } else {
            return stack.isOf(Items.GOLDEN_CARROT) || stack.isOf(Items.GOLDEN_APPLE) || stack.isOf(Items.ENCHANTED_GOLDEN_APPLE);
        }
    }

    private void drainLoveEvents() {
        EntityStatusS2CPacket packet;
        while ((packet = this.loveEvents.poll()) != null) {
            if (packet.getEntity(this.mc.world) instanceof MobEntity mob) {
                AutoBreed.Tracked entry = this.entry(mob.getUuid());
                entry.loveUntil = this.tick + 600L;
                entry.failures = 0;
                if (BepSettings.debug()) {
                    this.info("%s is in love.", new Object[]{this.name(mob)});
                }
            }
        }
    }

    private void trackBabies() {
        Set<Integer> babies = new HashSet<>();
        List<MobEntity> fresh = new ArrayList<>();

        for (Entity entity : this.nearbyBabies()) {
            MobEntity mob = (MobEntity)entity;
            babies.add(mob.getId());
            if (!this.knownBabies.contains(mob.getId())) {
                fresh.add(mob);
            }
        }

        this.knownBabies = babies;

        for (MobEntity baby : fresh) {
            Class<?> group = this.mateGroup(baby);
            List<MobEntity> parents = new ArrayList<>();

            for (Entity entityx : this.mc.world.getOtherEntities(baby, baby.getBoundingBox().expand(8.0), e -> {
                if (!(e instanceof MobEntity adult && !adult.isBaby() && this.mateGroup(adult) == group)) {
                    return false;
                } else if (adult.squaredDistanceTo(baby) > 64.0) {
                    return false;
                } else {
                    AutoBreed.Tracked entryx = this.tracked.get(adult.getUuid());
                    return entryx != null && entryx.loveUntil > this.tick;
                }
            })) {
                parents.add((MobEntity)entityx);
            }

            parents.sort((a, b) -> Double.compare(a.squaredDistanceTo(baby), b.squaredDistanceTo(baby)));

            for (int i = 0; i < Math.min(2, parents.size()); i++) {
                AutoBreed.Tracked entry = this.entry(parents.get(i).getUuid());
                entry.loveUntil = 0L;
                entry.readyAt = this.tick + 6000L;
                if (BepSettings.debug()) {
                    this.info("%s bred - parked for 5 minutes.", new Object[]{this.name(parents.get(i))});
                }
            }
        }
    }

    private void skip(MobEntity mob, int ticks) {
        AutoBreed.Tracked entry = this.entry(mob.getUuid());
        entry.readyAt = Math.max(entry.readyAt, this.tick + ticks);
    }

    private AutoBreed.Tracked entry(UUID id) {
        return this.tracked.computeIfAbsent(id, key -> new AutoBreed.Tracked());
    }

    private void prune() {
        this.tracked
            .values()
            .removeIf(entry -> entry.loveUntil <= this.tick && entry.readyAt <= this.tick && (entry.failures == 0 || entry.readyAt + 6000L <= this.tick));
        this.bambooChecks.values().removeIf(check -> check.expiresAt() <= this.tick);
    }

    private List<Entity> nearbyBabies() {
        return this.mc.world != null && this.mc.player != null
            ? this.mc
                .world
                .getOtherEntities(this.mc.player, this.mc.player.getBoundingBox().expand(16.0), e -> e instanceof MobEntity mob && mob.isBaby())
            : List.of();
    }

    private Set<Integer> currentBabies() {
        Set<Integer> babies = new HashSet<>();

        for (Entity entity : this.nearbyBabies()) {
            babies.add(entity.getId());
        }

        return babies;
    }

    private void warn(String key, String message) {
        if ((Boolean)this.notify.get()) {
            Long last = this.notified.get(key);
            if (last == null || this.tick - last >= 200L) {
                this.notified.put(key, this.tick);
                this.warning(message, new Object[0]);
            }
        }
    }

    private String name(MobEntity mob) {
        return mob.getType().getName().getString();
    }

    public String getInfoString() {
        int loving = 0;

        for (AutoBreed.Tracked entry : this.tracked.values()) {
            if (entry.loveUntil > this.tick) {
                loving++;
            }
        }

        return String.valueOf(loving);
    }

    private record BambooCheck(BlockPos pos, long expiresAt, boolean found) {
    }

    private static enum State {
        IDLE,
        ENGAGE,
        CONFIRM;

        private State() {
        }
    }

    private static final class Tracked {
        long loveUntil;
        long readyAt;
        int failures;

        private Tracked() {
        }
    }
}
