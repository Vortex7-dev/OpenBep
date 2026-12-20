package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.EnemyManager;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.combat.PistonPushPlanner;
import bep.hax.util.combat.PistonPushSequence;
import bep.hax.util.printer.AirPlaceExecutor;
import bep.hax.util.printer.PlacementContextSim;
import bep.hax.util.printer.PlacementSolver;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class PistonPush extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgPlacement = this.settings.createGroup("Placement");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<Double> targetRange = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("target-range")).description("Search range for players to push."))
                .defaultValue(6.0)
                .min(1.0)
                .sliderRange(1.0, 8.0)
                .build()
        );
    private final Setting<SortPriority> priority = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("priority"))
                        .description("Target order within the same shelter priority."))
                    .defaultValue(SortPriority.LowestDistance))
                .build()
        );
    private final Setting<Boolean> preferPhased = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("prefer-phased"))
                        .description("Try players intersecting solid blocks before other targets."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> onlyPhased = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("only-phased"))
                        .description("Only push players whose body intersects a solid block."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> enemiesOnly = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("enemies-only"))
                        .description("Only target players in the enemy list. Friends are always excluded."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> autoDisable = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-disable"))
                        .description("Disable after the target actually moves into the planned exit."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> targetCooldown = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("target-cooldown"))
                            .description("Ticks before pushing the same player again after a push."))
                        .defaultValue(10))
                    .min(0)
                    .sliderRange(0, 60)
                    .visible(() -> !(Boolean)this.autoDisable.get()))
                .build()
        );
    private final Setting<Double> placeRange = this.sgPlacement
        .add(
            ((Builder)((Builder)new Builder().name("place-range"))
                    .description(
                        "Reach to each block, eye to the nearest point of the clicked block as Grim's FarPlace measures it, so the same number reaches farther than AutoTrap's. With allow-air-place off the aimed ray must fit inside it too. Capped by your interaction range."
                    ))
                .defaultValue(4.5)
                .min(1.0)
                .sliderRange(1.0, 4.5)
                .build()
        );
    private final Setting<Integer> pushTimeout = this.sgPlacement
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("timeout"))
                        .description(
                            "Ticks for the piston to fire and move the target before another push is tried; lining a placement up gets twice this. Raised automatically for your ping."
                        ))
                    .defaultValue(10))
                .min(4)
                .sliderRange(4, 40)
                .build()
        );
    private final Setting<Boolean> render = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render"))
                        .description("Show the piston, power block and expected exit."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How to render the plan."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> pistonColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("piston-color"))
                    .description("Piston placement color."))
                .defaultValue(new SettingColor(255, 175, 45, 180))
                .build()
        );
    private final Setting<SettingColor> powerColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("power-color"))
                    .description("Redstone block placement color."))
                .defaultValue(new SettingColor(255, 65, 65, 180))
                .build()
        );
    private final Setting<SettingColor> exitColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("exit-color"))
                    .description("Expected exposed body position."))
                .defaultValue(new SettingColor(70, 230, 190, 180))
                .build()
        );
    private static final Predicate<ItemStack> PISTONS = s -> s.is(Items.PISTON) || s.is(Items.STICKY_PISTON);
    private static final Predicate<ItemStack> REDSTONE = s -> s.is(Items.REDSTONE_BLOCK);
    private static final long QUARANTINE_MS = 3000L;
    private final Map<BlockPos, Integer> failedPositions = new HashMap<>();
    private final Map<UUID, Integer> pushedTargets = new HashMap<>();
    private final Map<BlockPos, PistonPush.Prediction> unconfirmed = new HashMap<>();
    private net.minecraft.client.multiplayer.ClientLevel context;
    private Player target;
    private PistonPushPlanner.Plan plan;
    private PistonPushSequence sequence;
    private Vec3 start;
    private int tick;
    private int lastPlaceTick = -100;
    private String status = "Searching";

    public PistonPush() {
        super(Bep.CATEGORY, "piston-push", "Pushes phased or sheltered players into open space with a piston and redstone block.");
    }

    public void onActivate() {
        if (this.context != this.mc.level) {
            this.unconfirmed.clear();
        }

        this.context = this.mc.level;
        this.failedPositions.clear();
        this.pushedTargets.clear();
        this.tick = 0;
        this.lastPlaceTick = -100;
        this.clearPlan();
        this.status = "Searching";
    }

    public void onDeactivate() {
        this.clearPlan();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.clearPlan();
        this.unconfirmed.clear();
        this.context = null;
    }

    @EventHandler(
        priority = 100
    )
    private void onTick(Pre event) {
        this.tick++;
        if (this.mc.player == null || this.mc.level == null || this.mc.gameMode == null || !this.mc.player.isAlive()) {
            this.clearPlan();
        } else if (this.context != this.mc.level) {
            this.onActivate();
        } else {
            this.failedPositions.values().removeIf(until -> until <= this.tick);
            this.pushedTargets.values().removeIf(until -> until <= this.tick);
            long now = System.currentTimeMillis();
            this.unconfirmed
                .entrySet()
                .removeIf(e -> !this.mc.level.getBlockState(e.getKey()).equals(e.getValue().state()) || now - e.getValue().at() > 3000L);
            if (this.mc.player.isSpectator()
                || this.mc.getCameraEntity() != this.mc.player
                || this.mc.gui.screen() != null
                || this.mc.player.isUsingItem()
                || this.mc.player.containerMenu != this.mc.player.inventoryMenu) {
                this.releaseControls();
                this.status = "Paused";
            } else if (this.sequence != null || this.acquirePlan()) {
                if (!this.validTarget(this.target)) {
                    this.abandon("Target unavailable");
                } else {
                    this.sequence.tick(this.tick, this.timeout(), this.targetExited());
                    switch (this.sequence.stage()) {
                        case Complete:
                            if (BepSettings.debug()) {
                                this.info("Pushed %s.", new Object[]{this.target.getName().getString()});
                            }

                            this.pushedTargets.put(this.target.getUUID(), this.tick + (Integer)this.targetCooldown.get());
                            this.clearPlan();
                            this.status = "Pushed";
                            if ((Boolean)this.autoDisable.get()) {
                                this.toggle();
                            }
                            break;
                        case Failed:
                            this.abandon(this.sequence.failure());
                            break;
                        case AwaitPush:
                            this.releaseControls();
                            this.status = "Pushing";
                            break;
                        default:
                            this.status = this.sequence.stage() == PistonPushSequence.Stage.Power ? "Powering" : "Placing piston";
                            if (this.place()) {
                                this.place();
                            }
                    }
                }
            }
        }
    }

    private boolean place() {
        PistonPush.ClientWorld world = new PistonPush.ClientWorld(this.target, true, true, new HashMap<>());
        if (!PistonPushPlanner.stillValid(world, this.plan, this.target.getBoundingBox())) {
            this.abandon("Exit or target moved");
            return false;
        } else {
            boolean powering = this.sequence.stage() == PistonPushSequence.Stage.Power;
            BlockPos pos = powering ? this.plan.power() : this.plan.piston();
            if (!world.canPlace(pos)) {
                this.abandon("Placement space occupied");
                return false;
            } else {
                if (powering && !this.sequence.pistonPlaced() && BepSettings.allowAirPlace()) {
                    PistonPush.Placement piston = this.solve(
                        this.plan.piston(), this.plan.direction(), new ItemStack(Items.PISTON), this.plan.power()
                    );
                    if (piston != null) {
                        this.aim(new float[]{piston.yaw(), piston.pitch()});
                    }
                }

                if (this.tick - this.lastPlaceTick < BepSettings.placeDelay()) {
                    return false;
                } else {
                    FindItemResult item = this.findItem(powering ? REDSTONE : PISTONS);
                    if (!item.found()) {
                        if (this.tick != this.lastPlaceTick) {
                            this.releaseControls();
                        }

                        this.status = powering ? "Need redstone blocks" : "Need pistons";
                        return false;
                    } else {
                        ItemStack stack = item.isOffhand() ? this.mc.player.getOffhandItem() : this.mc.player.getInventory().getItem(item.slot());
                        Direction facing = powering ? null : this.plan.direction();
                        PistonPush.Placement placement = this.solve(pos, facing, stack, this.plan.power());
                        if (placement == null) {
                            this.abandon("No reachable placement angle");
                            return false;
                        } else {
                            if (placement.aimed()) {
                                this.aim(new float[]{placement.yaw(), placement.pitch()});
                            }

                            InteractionHand hand = item.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                            BlockHitResult hit = this.confirmedHit(placement, pos, facing, stack, hand);
                            if (hit == null) {
                                return false;
                            } else if (this.unconfirmed.containsKey(hit.getBlockPos())) {
                                return false;
                            } else if (!this.hold(item)) {
                                return false;
                            } else {
                                BlockState desired = this.desired(stack, facing);
                                if (!AirPlaceExecutor.place(hit, pos, hand, desired)) {
                                    return false;
                                } else {
                                    this.unconfirmed.put(pos, new PistonPush.Prediction(desired, System.currentTimeMillis()));
                                    this.sequence.sent(this.tick);
                                    this.lastPlaceTick = this.tick;
                                    if (this.sequence.stage() == PistonPushSequence.Stage.AwaitPush) {
                                        this.start = this.target.position();
                                        this.plan = this.plan.from(this.target.getBoundingBox());
                                    }

                                    return this.sequence.stage() == PistonPushSequence.Stage.Piston;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean acquirePlan() {
        boolean pistons = this.hasItem(PISTONS);
        boolean redstone = this.hasItem(REDSTONE);
        if (!pistons && !redstone) {
            this.status = "Need pistons and redstone blocks";
            return false;
        } else {
            List<Entity> candidates = new ArrayList<>();
            TargetUtils.getList(
                candidates,
                e -> e instanceof Player p
                    && this.validTarget(p)
                    && !this.pushedTargets.containsKey(p.getUUID())
                    && (!(Boolean)this.onlyPhased.get() || this.phased(p)),
                (SortPriority)this.priority.get(),
                12
            );
            if ((Boolean)this.preferPhased.get()) {
                candidates.sort(Comparator.comparing(e -> !this.phased((Player)e)));
            }

            Map<PistonPush.CostKey, Double> costs = new HashMap<>();

            for (Entity entity : candidates) {
                Player player = (Player)entity;
                PistonPushPlanner.Plan candidate = PistonPushPlanner.find(new PistonPush.ClientWorld(player, pistons, redstone, costs), player.getBoundingBox());
                if (candidate != null) {
                    this.target = player;
                    this.plan = candidate;
                    this.start = player.position();
                    boolean placed = PistonPushSequence.matchesPiston(this.mc.level.getBlockState(this.plan.piston()), this.plan.direction());
                    this.sequence = new PistonPushSequence(this.plan.piston(), this.plan.power(), this.plan.direction(), placed, this.tick);
                    if (BepSettings.debug()) {
                        this.info(
                            "Pushing %s %s from %s%s.",
                            new Object[]{
                                player.getName().getString(),
                                this.plan.direction().getName(),
                                this.plan.piston().toShortString(),
                                this.plan.power() == null ? ", already powered" : ""
                            }
                        );
                    }

                    return true;
                }
            }

            this.status = candidates.isEmpty() ? "No target" : (!pistons ? "Need pistons" : (!redstone ? "Need redstone blocks" : "No clear push"));
            return false;
        }
    }

    private boolean validTarget(Player player) {
        return player != null
            && player != this.mc.player
            && !player.isRemoved()
            && player.isAlive()
            && !player.isDeadOrDying()
            && !player.isSpectator()
            && !player.getAbilities().instabuild
            && !player.isPassenger()
            && this.mc.player.distanceToSqr(player) <= this.targetReach(player) * this.targetReach(player)
            && Friends.get().shouldAttack(player)
            && (!(Boolean)this.enemiesOnly.get() || EnemyManager.get().isEnemy(player));
    }

    private double targetReach(Player player) {
        return (Double)this.targetRange.get()
            + (player == this.target && this.sequence != null && this.sequence.stage() == PistonPushSequence.Stage.AwaitPush ? 1.1 : 0.0);
    }

    private boolean phased(Player player) {
        return !this.mc.level.noBlockCollision(player, player.getBoundingBox().deflate(1.0E-4));
    }

    private boolean targetExited() {
        double required = Math.max(0.005, this.plan.distance() - Math.min(0.12, this.plan.distance() * 0.25));
        return PistonPushPlanner.progress(this.start, this.target.position(), this.plan.direction()) >= required
            && this.target.getBoundingBox().intersects(this.plan.destination().inflate(0.15))
            && !this.phased(this.target);
    }

    private void abandon(String reason) {
        if (this.plan != null) {
            this.failedPositions.put(this.plan.piston(), this.tick + 2 * this.timeout());
            if (BepSettings.debug()) {
                this.info("Push abandoned: %s.", new Object[]{reason});
            }
        }

        this.clearPlan();
        this.status = reason;
    }

    private void clearPlan() {
        this.releaseControls();
        DeepSwapManager.getInstance().restoreNow(this);
        this.target = null;
        this.plan = null;
        this.sequence = null;
        this.start = null;
    }

    private void releaseControls() {
        RotationUtils.getInstance().release(this);
        SwapManager.getInstance().releaseNow(this);
    }

    private int timeout() {
        PlayerInfo info = this.mc.getConnection() == null ? null : this.mc.getConnection().getPlayerInfo(this.mc.player.getUUID());
        return Math.max((Integer)this.pushTimeout.get(), info == null ? 0 : (int)Math.ceil(info.getLatency() / 50.0) + 8);
    }

    private double reach() {
        return ScaffoldPlacementRules.reach((Double)this.placeRange.get(), this.mc.player.blockInteractionRange());
    }

    private void aim(float[] look) {
        if (!this.mc.player.isFallFlying()
            && !this.mc.player.isSwimming()
            && !this.mc.player.isPassenger()
            && !this.mc.player.isAutoSpinAttack()
            && (!this.mc.player.isSprinting() || !this.mc.player.onGround() || !this.mc.options.keyJump.isDown())) {
            RotationUtils rot = RotationUtils.getInstance();
            double cap = BepSettings.aimTurnSpeed();
            if (!BepSettings.snapPlaceAim()) {
                rot.setRotationSilent(this, 35, look[0], look[1], cap);
            } else if (Math.abs(Mth.wrapDegrees(look[0] - rot.getServerYaw())) <= cap && Math.abs(look[1] - rot.getServerPitch()) <= cap) {
                rot.setRotationSilentInstant(this, 35, look[0], look[1]);
            } else {
                rot.setRotationSilentDirect(this, 35, look[0], look[1], cap);
            }
        }
    }

    private float[] pistonLook(Direction facing, BlockHitResult hit) {
        float[] at = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), hit.getLocation());
        return PistonPushPlanner.facingLook(facing, at[0], at[1]);
    }

    private BlockHitResult airHit(BlockPos pos) {
        double reach = this.reach();
        BlockHitResult hit = PlacementUtils.getAirPlaceHit(pos, reach + 1.0);
        return hit != null
                && !(GrimUtils.closestEyeDistanceSqTo(this.mc.player, new AABB(pos)) > reach * reach)
                && this.mc.player.isWithinBlockInteractionRange(pos, 1.0)
            ? new BlockHitResult(hit.getLocation(), hit.getDirection(), hit.getBlockPos(), false)
            : null;
    }

    private boolean hasItem(Predicate<ItemStack> predicate) {
        return InvUtils.findInHotbar(predicate).found() || BepSettings.deepSwap() && InvUtils.find(predicate).found();
    }

    private FindItemResult findItem(Predicate<ItemStack> predicate) {
        FindItemResult item = InvUtils.findInHotbar(predicate);
        if (!BepSettings.deepSwap()) {
            return item;
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            if (!item.found() || !item.isOffhand() && deep.stagedSlot(this) == item.slot()) {
                int slot = deep.reach(this, predicate, 35, 20, true);
                return slot < 0 ? item : new FindItemResult(slot, this.mc.player.getInventory().getItem(slot).getCount());
            } else {
                return item;
            }
        }
    }

    private boolean hold(FindItemResult item) {
        if (item.isOffhand()) {
            return !SwapManager.getInstance().isForeignSession(this, 35);
        } else {
            return item.isHotbar()
                    && (BepSettings.swapEnabled() || item.slot() == ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot())
                ? SwapManager.getInstance().hold(this, item.slot(), 35, BepSettings.silentSwap(), 2)
                : false;
        }
    }

    private BlockState desired(ItemStack stack, Direction facing) {
        BlockState state = ((BlockItem)stack.getItem()).getBlock().defaultBlockState();
        return facing == null ? state : (BlockState)state.setValue(PistonBaseBlock.FACING, facing);
    }

    private PistonPush.Placement solve(BlockPos pos, Direction facing, ItemStack stack, BlockPos placedFirst) {
        if (!BepSettings.allowAirPlace()) {
            PlacementSolver.Solution strict = PlacementSolver.solve(pos, this.desired(stack, facing), stack, this.reach(), true, false);
            return strict == null ? null : new PistonPush.Placement(strict.hit(), strict.yaw(), strict.pitch(), true, strict);
        } else {
            BlockHitResult air = this.airHit(pos);
            if (air == null) {
                return null;
            } else if (facing == null) {
                return new PistonPush.Placement(air, 0.0F, 0.0F, false, null);
            } else {
                Vec3 eye = this.mc.player.getEyePosition();
                PistonPushPlanner.Aim aim = placedFirst == null ? null : PistonPushPlanner.aimedClick(eye, pos, facing, this.reach(), placedFirst);
                if (aim == null) {
                    aim = PistonPushPlanner.aimedClick(eye, pos, facing, this.reach(), null);
                }

                if (aim != null) {
                    return new PistonPush.Placement(new BlockHitResult(aim.point(), aim.face(), pos, false), aim.yaw(), aim.pitch(), true, null);
                } else {
                    float[] look = this.pistonLook(facing, air);
                    return new PistonPush.Placement(air, look[0], look[1], true, null);
                }
            }
        }
    }

    private BlockHitResult confirmedHit(PistonPush.Placement placement, BlockPos pos, Direction facing, ItemStack stack, InteractionHand hand) {
        RotationUtils rot = RotationUtils.getInstance();
        if (facing != null && !PistonPushPlanner.rotationsFace(facing, rot.getServerYaw(), rot.getServerPitch(), rot.getSentYaw(), rot.getSentPitch())) {
            return null;
        } else {
            BlockState desired = this.desired(stack, facing);
            if (placement.strict() != null) {
                PlacementSolver.Solution prepared = PlacementSolver.prepareSent(placement.strict(), pos, desired, stack, this.reach());
                return prepared == null ? null : prepared.hit();
            } else {
                float[][] prepared = new float[][]{{rot.getServerYaw(), rot.getServerPitch()}, {rot.getSentYaw(), rot.getSentPitch()}};
                int var9 = prepared.length;
                int var10 = 0;

                while (var10 < var9) {
                    float[] look = prepared[var10];
                    PlacementContextSim ctx = new PlacementContextSim(this.mc.player, hand, stack, placement.hit(), look[0], look[1]);
                    if (ctx.canPlace() && ctx.getClickedPos().equals(pos)) {
                        BlockState result = ((BlockItem)stack.getItem()).getBlock().getStateForPlacement(ctx);
                        if (result != null && result.equals(desired)) {
                            var10++;
                            continue;
                        }

                        return null;
                    }

                    return null;
                }

                return placement.hit();
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onPacket(Receive event) {
        if (!event.isCancelled()) {
            Packet<?> packet = event.packet;
            if (packet instanceof ClientboundBlockUpdatePacket || packet instanceof ClientboundSectionBlocksUpdatePacket || packet instanceof ClientboundBlockEventPacket || packet instanceof ClientboundPlayerPositionPacket) {
                net.minecraft.client.multiplayer.ClientLevel level = this.context;
                PistonPushSequence attempt = this.sequence;
                this.mc
                    .execute(
                        () -> {
                            if (this.isActive()
                                && this.context == level
                                && this.mc.level == level
                                && this.mc.getConnection() != null
                                && event.connection == this.mc.getConnection().getConnection()) {
                                if (packet instanceof ClientboundPlayerPositionPacket) {
                                    if (this.sequence != null) {
                                        this.abandon("Position corrected");
                                    }
                                } else if (packet instanceof ClientboundBlockUpdatePacket update) {
                                    this.observe(attempt, update.getPos(), update.getBlockState());
                                } else if (packet instanceof ClientboundSectionBlocksUpdatePacket update) {
                                    update.runUpdates((pos, state) -> this.observe(attempt, pos, state));
                                } else if (packet instanceof ClientboundBlockEventPacket blockEvent
                                    && blockEvent.getB0() == 0
                                    && (blockEvent.getBlock() == Blocks.PISTON || blockEvent.getBlock() == Blocks.STICKY_PISTON)) {
                                    this.unconfirmed.remove(blockEvent.getPos());
                                    if (this.sequence != null && this.sequence == attempt) {
                                        this.sequence
                                            .observeExtension(blockEvent.getPos(), Direction.from3DDataValue(blockEvent.getB1() & 7), this.tick);
                                    }
                                }
                            }
                        }
                    );
            }
        }
    }

    private void observe(PistonPushSequence attempt, BlockPos pos, BlockState state) {
        this.unconfirmed.computeIfPresent(pos, (p, prediction) -> (PistonPush.Prediction)(prediction.state().equals(state) ? null : prediction));
        if (this.sequence != null && this.sequence == attempt) {
            this.sequence.observe(pos, state, this.tick);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((Boolean)this.render.get() && this.plan != null) {
            this.renderBox(event, new AABB(this.plan.piston()), (SettingColor)this.pistonColor.get());
            if (this.plan.power() != null) {
                this.renderBox(event, new AABB(this.plan.power()), (SettingColor)this.powerColor.get());
            }

            this.renderBox(event, this.plan.destination(), (SettingColor)this.exitColor.get());
        }
    }

    private void renderBox(Render3DEvent event, AABB box, SettingColor color) {
        event.renderer.box(box, new SettingColor(color.r, color.g, color.b, Math.min(35, color.a)), color, (ShapeMode)this.shapeMode.get(), 0);
    }

    public String getInfoString() {
        return this.target == null ? Lang.tr(this.status) : this.target.getName().getString() + " | " + Lang.tr(this.status);
    }

    private final class ClientWorld implements PistonPushPlanner.World {
        private final Player victim;
        private final boolean havePistons;
        private final boolean haveRedstone;
        private final Map<PistonPush.CostKey, Double> costs;

        private ClientWorld(Player victim, boolean havePistons, boolean haveRedstone, Map<PistonPush.CostKey, Double> costs) {
            this.victim = victim;
            this.havePistons = havePistons;
            this.haveRedstone = haveRedstone;
            this.costs = costs;
        }

        private boolean loaded(BlockPos pos) {
            return PistonPush.this.mc.level.isLoaded(pos) && PistonPush.this.mc.level.getWorldBorder().isWithinBounds(pos);
        }

        private boolean canPlace(BlockPos pos) {
            return this.loaded(pos)
                && !PistonPush.this.unconfirmed.containsKey(pos)
                && PistonPush.this.mc.level.getBlockState(pos).canBeReplaced()
                && PistonPush.this.mc.level.isUnobstructed(Blocks.REDSTONE_BLOCK.defaultBlockState(), pos, CollisionContext.empty());
        }

        @Override
        public boolean headClear(BlockPos pos) {
            return this.loaded(pos) && PistonPush.this.mc.level.getBlockState(pos).isAir();
        }

        @Override
        public boolean pistonAvailable(BlockPos pos, Direction facing) {
            if (this.loaded(pos) && !PistonPush.this.failedPositions.containsKey(pos) && !PistonPush.this.unconfirmed.containsKey(pos)) {
                BlockState state = PistonPush.this.mc.level.getBlockState(pos);
                return PistonPushSequence.matchesPiston(state, facing)
                    ? !(Boolean)state.getValue(PistonBaseBlock.EXTENDED) && !this.powered(pos, facing)
                    : this.havePistons && this.canPlace(pos);
            } else {
                return false;
            }
        }

        @Override
        public boolean powerAvailable(BlockPos pos) {
            return this.haveRedstone && this.canPlace(pos);
        }

        @Override
        public boolean clearOfOtherEntities(AABB box) {
            if (!PistonPush.this.mc.level.getWorldBorder().isWithinBounds(box)) {
                return false;
            } else {
                for (BlockPos pos : BlockPos.betweenClosed(
                    BlockPos.containing(box.minX, box.minY, box.minZ),
                    BlockPos.containing(box.maxX, box.maxY, box.maxZ)
                )) {
                    if (!this.loaded(pos)) {
                        return false;
                    }
                }

                return PistonPush.this.mc
                    .level
                    .getEntities(this.victim, box, e -> !e.isSpectator() && e.isAlive() && (e instanceof LivingEntity || e instanceof EndCrystal))
                    .isEmpty();
            }
        }

        @Override
        public List<AABB> collisions(AABB box) {
            List<AABB> obstacles = new ArrayList<>();
            PistonPush.this.mc.level.getBlockCollisions(this.victim, box).forEach(shape -> obstacles.addAll(shape.toAabbs()));
            return obstacles;
        }

        @Override
        public double placementCost(BlockPos pos, Direction facing, BlockPos placedFirst) {
            if (!BepSettings.allowAirPlace() && placedFirst != null) {
                double own = this.placementCost(pos, facing, null);
                if (Double.isFinite(own)) {
                    return own;
                }
            }

            return this.costs.computeIfAbsent(new PistonPush.CostKey(pos, facing, placedFirst), key -> this.cost(pos, facing, placedFirst));
        }

        private double cost(BlockPos pos, Direction facing, BlockPos placedFirst) {
            if (facing != null && PistonPushSequence.matchesPiston(PistonPush.this.mc.level.getBlockState(pos), facing)) {
                return 0.0;
            } else {
                Vec3 eye = PistonPush.this.mc.player.getEyePosition();
                double distance = eye.distanceTo(Vec3.atCenterOf(pos)) * 0.1;
                if (BepSettings.allowAirPlace()) {
                    if (PistonPush.this.airHit(pos) == null) {
                        return Double.POSITIVE_INFINITY;
                    } else if (facing == null) {
                        return 1.0 + distance;
                    } else if (PistonPushPlanner.aimedClick(eye, pos, facing, PistonPush.this.reach(), placedFirst) != null) {
                        return 1.0 + distance;
                    } else {
                        return placedFirst != null && PistonPushPlanner.aimedClick(eye, pos, facing, PistonPush.this.reach(), null) != null
                            ? 1.5 + distance
                            : 2.5 + distance;
                    }
                } else if (placedFirst == null) {
                    ItemStack probe = new ItemStack(facing == null ? Items.REDSTONE_BLOCK : Items.PISTON);
                    return PistonPush.this.solve(pos, facing, probe, null) != null ? 1.0 + distance : Double.POSITIVE_INFINITY;
                } else {
                    Direction side = Direction.getApproximateNearest(Vec3.atCenterOf(pos).subtract(Vec3.atCenterOf(placedFirst)));
                    Vec3 hit = Vec3.atCenterOf(placedFirst).add(Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(0.5));
                    float[] look = RotationUtils.getRotationsTo(eye, hit);
                    if (!(eye.distanceToSqr(hit) > PistonPush.this.reach() * PistonPush.this.reach())
                        && PlacementSolver.faceVisible(eye, hit, side)
                        && PistonPushPlanner.rotationsFace(facing, look[0], look[1], look[0], look[1])) {
                        HitResult traced = PistonPush.this.mc
                            .level
                            .clip(new ClipContext(eye, hit, Block.OUTLINE, Fluid.NONE, PistonPush.this.mc.player));
                        return traced.getType() == Type.MISS ? 2.0 + distance : Double.POSITIVE_INFINITY;
                    } else {
                        return Double.POSITIVE_INFINITY;
                    }
                }
            }
        }

        @Override
        public double exposure(AABB destination, BlockPos piston, BlockPos head, BlockPos power) {
            BlockPos feet = BlockPos.containing(destination.getCenter().x, destination.minY, destination.getCenter().z);
            List<BlockPos> built = power == null ? List.of(piston, head) : List.of(piston, head, power);
            double score = 0.0;

            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos lane = feet.relative(direction);
                if (this.loaded(lane) && !built.contains(lane) && PistonPush.this.mc.level.getBlockState(lane).isAir()) {
                    score += 0.5;
                    BlockState base = PistonPush.this.mc.level.getBlockState(lane.below());
                    if ((base.is(Blocks.OBSIDIAN) || base.is(Blocks.BEDROCK))
                        && PistonPush.this.mc.level.getBlockState(lane.above()).isAir()
                        && !built.contains(lane.above())
                        && !new AABB(lane).intersects(destination)) {
                        score += 3.0;
                    }
                }
            }

            return score - PistonPush.this.mc.player.position().distanceTo(destination.getCenter()) * 0.15;
        }

        @Override
        public boolean powered(BlockPos pos, Direction facing) {
            for (Direction side : Direction.values()) {
                if (side != facing && this.signal(pos.relative(side), side)) {
                    return true;
                }
            }

            if (this.signal(pos, Direction.DOWN)) {
                return true;
            } else {
                for (Direction sidex : Direction.values()) {
                    if (sidex != Direction.DOWN && this.signal(pos.above().relative(sidex), sidex)) {
                        return true;
                    }
                }

                return false;
            }
        }

        private boolean signal(BlockPos source, Direction side) {
            return !PistonPush.this.unconfirmed.containsKey(source) && PistonPush.this.mc.level.hasSignal(source, side);
        }
    }

    private record CostKey(BlockPos pos, Direction facing, BlockPos support) {
    }

    private record Placement(BlockHitResult hit, float yaw, float pitch, boolean aimed, PlacementSolver.Solution strict) {
    }

    private record Prediction(BlockState state, long at) {
    }
}
