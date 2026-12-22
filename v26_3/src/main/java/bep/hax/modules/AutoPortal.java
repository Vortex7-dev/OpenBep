package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.InteractionResult.SwingSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class AutoPortal extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> rotate = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("rotate"))
                        .description(
                            "Aim at each block before placing it. Only satisfies anticheats that demand line of sight and costs several ticks per block. Off is fast."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> render = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("render")).description("Renders the portal frame as it's being placed.")).defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How the box is rendered."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                    .name("side-color"))
                .defaultValue(new SettingColor(100, 100, 255, 10))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                    .name("line-color"))
                .defaultValue(new SettingColor(100, 100, 255, 255))
                .build()
        );
    private static final double REACH = 4.5;
    private static final int PLACE_CONFIRM_TICKS = 5;
    private static final int MAX_LIGHT_ATTEMPTS = 10;
    private static final int BREAK_TIMEOUT_TICKS = 200;
    private static final int MAX_BREAK_ATTEMPTS = 3;
    private final List<BlockPos> portalBlocks = new ArrayList<>();
    private final List<BlockPos> interiorBlocks = new ArrayList<>();
    private final Map<BlockPos, Integer> placeCooldown = new HashMap<>();
    private final Map<BlockPos, Integer> breakAttempts = new HashMap<>();
    private int delay = 0;
    private int lightCooldown = 0;
    private int lightAttempts = 0;
    private BlockPos breakingPos;
    private int breakTicks;
    private boolean breakingThisTick;
    private ClientLevel portalLevel;

    public AutoPortal() {
        super(Bep.HUNT_CATEGORY, "auto-portal", "For the Base Hunter who has places to be. By Stash Hunt Addon (Jeff)");
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive()) {
            this.portalLevel = this.mc.level;
            int obsidianCount = 0;

            for (int i = 0; i < 9; i++) {
                if (this.mc.player.getInventory().getItem(i).getItem() == Items.OBSIDIAN) {
                    obsidianCount += this.mc.player.getInventory().getItem(i).getCount();
                }
            }

            if (obsidianCount < 10) {
                this.error("Not enough obsidian in the hotbar to build the portal (need at least 10)!", new Object[0]);
                this.toggle();
            } else if (this.findFlintAndSteel() == -1) {
                this.error("No flint and steel in the hotbar to light the portal!", new Object[0]);
                this.toggle();
            } else {
                this.portalBlocks.clear();
                this.interiorBlocks.clear();
                this.placeCooldown.clear();
                this.breakAttempts.clear();
                this.breakingPos = null;
                this.breakTicks = 0;
                this.breakingThisTick = false;
                this.delay = 0;
                this.lightCooldown = 0;
                this.lightAttempts = 0;
                Direction forward = this.mc.player.getDirection();
                Direction right = forward.getClockWise();
                BlockPos standingPos = this.mc.player.blockPosition();
                BlockPos blockBelow = standingPos.below();
                double blockHeight = this.mc
                    .level
                    .getBlockState(blockBelow)
                    .getCollisionShape(this.mc.level, blockBelow)
                    .max(Axis.Y);
                if (blockHeight < 1.0) {
                    standingPos = standingPos.above();
                }

                BlockPos base = standingPos.relative(forward, 2).relative(right, -1);
                int obsidianCheck = 0;
                List<BlockPos> checkPositions = List.of(
                    base.relative(right, 1),
                    base.relative(right, 2),
                    base.relative(right, 0).above(1),
                    base.relative(right, 0).above(2),
                    base.relative(right, 0).above(3),
                    base.relative(right, 3).above(1),
                    base.relative(right, 3).above(2),
                    base.relative(right, 3).above(3),
                    base.relative(right, 1).above(4),
                    base.relative(right, 2).above(4)
                );

                for (BlockPos checkPos : checkPositions) {
                    if (this.mc.level.getBlockState(checkPos).getBlock().asItem() == Items.OBSIDIAN) {
                        obsidianCheck++;
                    }
                }

                if (obsidianCheck >= checkPositions.size()) {
                    this.error("A portal already exists here!", new Object[0]);
                    this.toggle();
                } else {
                    this.portalBlocks.add(base.relative(right, 1));
                    this.portalBlocks.add(base.relative(right, 2));

                    for (int ix = 1; ix <= 3; ix++) {
                        this.portalBlocks.add(base.relative(right, 0).above(ix));
                    }

                    for (int ix = 1; ix <= 3; ix++) {
                        this.portalBlocks.add(base.relative(right, 3).above(ix));
                    }

                    this.portalBlocks.add(base.relative(right, 1).above(4));
                    this.portalBlocks.add(base.relative(right, 2).above(4));

                    for (int ix = 1; ix <= 3; ix++) {
                        this.interiorBlocks.add(base.relative(right, 1).above(ix));
                        this.interiorBlocks.add(base.relative(right, 2).above(ix));
                    }
                }
            }
        } else {
            this.toggle();
        }
    }

    public void onDeactivate() {
        BepMine mine = (BepMine)Modules.get().get(BepMine.class);
        if (mine != null) {
            mine.cancelMining(this);
        }

        MiningInput.getInstance().release(this);
        this.portalBlocks.clear();
        this.interiorBlocks.clear();
        this.placeCooldown.clear();
        this.breakAttempts.clear();
        this.breakingPos = null;
        this.breakTicks = 0;
        this.breakingThisTick = false;
        SwapManager.getInstance().releaseNow(this);
        RotationUtils rotation = RotationUtils.getInstance();
        if (rotation.isOwner(this)) {
            rotation.clearRotations(this);
        }

        this.portalLevel = null;
        this.delay = 0;
        this.lightCooldown = 0;
        this.lightAttempts = 0;
    }

    private void tickBreaking() {
        this.breakingThisTick = this.breakingPos != null;
        if (this.breakingThisTick && this.mc.player != null && this.mc.level != null && this.mc.gameMode != null) {
            BlockState state = this.mc.level.getBlockState(this.breakingPos);
            if (!state.canBeReplaced() && !state.is(Blocks.OBSIDIAN)) {
                if (BepMine.isBreakableState(state) && ++this.breakTicks <= 200) {
                    if (!this.mc.player.isUsingItem()) {
                        BlockHitResult hit = PlacementUtils.getBlockHit(this.breakingPos, this.interactionRange());
                        if (hit != null) {
                            BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                            if (mine != null && mine.canDelegateMining() && !this.mc.player.isCreative() && !this.mc.player.isSpectator()) {
                                mine.mineBlock(this, this.breakingPos, hit.getDirection());
                            } else if (mine == null || !mine.cancelMining(this)) {
                                if (PlacementUtils.isBreakFaceVisible(this.breakingPos, BlockUtils.getDirection(this.breakingPos))) {
                                    int slot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                                    double bestDelta = BlockUtils.getBreakDelta(slot, state);

                                    for (int i = 0; i < 9; i++) {
                                        double delta = BlockUtils.getBreakDelta(i, state);
                                        if (delta > bestDelta) {
                                            bestDelta = delta;
                                            slot = i;
                                        }
                                    }

                                    MiningInput.getInstance().mine(this, this.breakingPos, slot);
                                }
                            }
                        }
                    }
                } else {
                    this.error("Cannot clear portal obstruction at %s.", new Object[]{this.breakingPos.toShortString()});
                    this.toggle();
                }
            } else {
                BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                if (mine != null) {
                    mine.cancelMining(this);
                }

                MiningInput.getInstance().release(this);
                this.breakingPos = null;
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.mc.player.isAlive() || this.portalLevel != this.mc.level) {
                this.toggle();
            } else if (this.mc.gameMode != null && !this.portalBlocks.isEmpty()) {
                this.tickCooldowns();
                this.tickBreaking();
                if (this.isActive()) {
                    if (!this.breakingThisTick && this.breakingPos == null) {
                        List<BlockPos> missing = this.getMissingBlocks();
                        if (missing.isEmpty()) {
                            this.tryFinishPortal();
                        } else {
                            this.delay++;
                            if (this.delay >= BepSettings.placeDelay()) {
                                for (BlockPos pos : missing) {
                                    if (!this.placeCooldown.containsKey(pos)) {
                                        if (!this.mc.level.getBlockState(pos).canBeReplaced()) {
                                            if (this.breakAttempts.merge(pos, 1, Integer::sum) > 3) {
                                                this.error("Portal obstruction at %s keeps returning.", new Object[]{pos.toShortString()});
                                                this.toggle();
                                                return;
                                            }

                                            this.breakingPos = pos;
                                            this.breakTicks = 0;
                                            return;
                                        }

                                        double reach = this.interactionRange();
                                        BlockHitResult hit = PlacementUtils.getSupportHit(pos, reach, Blocks.OBSIDIAN);
                                        if (hit == null && BepSettings.allowAirPlace()) {
                                            hit = PlacementUtils.getAirPlaceHit(pos, reach);
                                        }

                                        if (hit != null
                                            && this.mc.level.getWorldBorder().isWithinBounds(pos)
                                            && this.mc.level.getWorldBorder().isWithinBounds(hit.getBlockPos())
                                            && this.mc
                                                .level
                                                .isUnobstructed(Blocks.OBSIDIAN.defaultBlockState(), pos, CollisionContext.placementContext(this.mc.player))) {
                                            if (!this.selectObsidian()) {
                                                return;
                                            }

                                            if (!this.aimAt(hit, (Boolean)this.rotate.get(), 35)) {
                                                return;
                                            }

                                            if (!this.placeObsidian(hit, pos)) {
                                                return;
                                            }

                                            this.placeCooldown.put(pos, 5);
                                            this.delay = 0;
                                            return;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void tickCooldowns() {
        Iterator<Entry<BlockPos, Integer>> it = this.placeCooldown.entrySet().iterator();

        while (it.hasNext()) {
            Entry<BlockPos, Integer> e = it.next();
            int v = e.getValue() - 1;
            if (v <= 0) {
                it.remove();
            } else {
                e.setValue(v);
            }
        }
    }

    private List<BlockPos> getMissingBlocks() {
        List<BlockPos> missing = new ArrayList<>();

        for (BlockPos pos : this.portalBlocks) {
            if (this.mc.level.getBlockState(pos).getBlock() != Blocks.OBSIDIAN) {
                missing.add(pos);
            }
        }

        return missing;
    }

    private boolean hasObsidianSelected() {
        return this.mc.player.getMainHandItem().getItem() == Items.OBSIDIAN;
    }

    private boolean selectObsidian() {
        for (int i = 0; i < 9; i++) {
            if (this.mc.player.getInventory().getItem(i).getItem() == Items.OBSIDIAN) {
                if (!SwapManager.getInstance().hold(this, i, 35, false, 2)) {
                    return false;
                }

                this.mc.player.getInventory().setSelectedSlot(i);
                return this.hasObsidianSelected();
            }
        }

        this.error("Ran out of obsidian!", new Object[0]);
        this.toggle();
        return false;
    }

    private void tryFinishPortal() {
        if (this.isPortalLit()) {
            this.info("Portal complete. AutoPortal disabled.", new Object[0]);
            this.toggle();
        } else if (this.lightCooldown > 0) {
            this.lightCooldown--;
        } else if (this.lightAttempts >= 10) {
            this.error("Failed to light the portal (interior may be obstructed).", new Object[0]);
            this.toggle();
        } else {
            int slot = this.findFlintAndSteel();
            if (slot == -1) {
                this.error("No flint and steel in the hotbar to light the portal!", new Object[0]);
                this.toggle();
            } else {
                BlockHitResult hit = this.findIgnitionHit();
                if (hit == null) {
                    RotationUtils rotation = RotationUtils.getInstance();
                    if (rotation.isOwner(this)) {
                        rotation.clearRotations(this);
                    }

                    this.lightAttempts++;
                    this.lightCooldown = 5;
                } else if (SwapManager.getInstance().hold(this, slot, 35, false, 2)) {
                    this.mc.player.getInventory().setSelectedSlot(slot);
                    if (this.mc.player.getMainHandItem().getItem() == Items.FLINT_AND_STEEL) {
                        if (this.aimAt(hit, true, 35)) {
                            RotationUtils rotation = RotationUtils.getInstance();
                            Vec3 eye = this.mc.player.getEyePosition();
                            Vec3 end = eye.add(
                                RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw()).scale(this.interactionRange())
                            );
                            BlockHitResult sentHit = this.mc
                                .level
                                .clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, this.mc.player));
                            if (this.isIgnitionHit(sentHit, hit.getBlockPos())) {
                                this.lightPortal(sentHit);
                                this.lightAttempts++;
                                this.lightCooldown = 5;
                            }
                        }
                    }
                }
            }
        }
    }

    private double interactionRange() {
        return ScaffoldPlacementRules.reach(4.5, this.mc.player.blockInteractionRange());
    }

    private boolean aimAt(BlockHitResult hit, boolean requestRotation, int priority) {
        if (this.mc.player.getEyePosition().distanceToSqr(hit.getLocation()) > this.interactionRange() * this.interactionRange()) {
            return false;
        } else {
            RotationUtils rotation = RotationUtils.getInstance();
            if (!requestRotation) {
                if (rotation.isOwner(this)) {
                    rotation.clearRotations(this);
                }

                return true;
            } else if (this.mc.player.isFallFlying()
                || this.mc.player.isSwimming()
                || this.mc.player.isPassenger()
                || this.mc.player.isAutoSpinAttack()
                || this.mc.player.isSprinting() && this.mc.player.onGround() && this.mc.options.keyJump.isDown()) {
                if (rotation.isOwner(this)) {
                    rotation.clearRotations(this);
                }

                return false;
            } else {
                float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), hit.getLocation());
                return rotation.setRotationSilent(this, priority, rotations[0], rotations[1], BepSettings.aimTurnSpeed())
                        && rotation.isRotating()
                        && rotation.isAlignedFor(this)
                    ? GrimUtils.sentAimHitsBlock(hit.getBlockPos(), this.interactionRange())
                    : false;
            }
        }
    }

    private BlockHitResult findIgnitionHit() {
        Vec3 eye = this.mc.player.getEyePosition();
        double bestDistance = this.interactionRange() * this.interactionRange();
        BlockHitResult best = null;

        for (int i = 0; i < 2; i++) {
            BlockPos pos = this.portalBlocks.get(i);
            if (this.mc.level.getBlockState(pos).is(Blocks.OBSIDIAN) && this.mc.level.getBlockState(pos.above()).canBeReplaced()) {
                Vec3 top = Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0);
                if (!(eye.y <= top.y) && !(eye.distanceToSqr(top) > bestDistance)) {
                    BlockHitResult hit = this.mc
                        .level
                        .clip(new ClipContext(eye, top.add(0.0, -1.0E-4, 0.0), Block.OUTLINE, Fluid.NONE, this.mc.player));
                    if (this.isIgnitionHit(hit, pos) && !(eye.distanceToSqr(hit.getLocation()) > bestDistance)) {
                        bestDistance = eye.distanceToSqr(hit.getLocation());
                        best = hit;
                    }
                }
            }
        }

        return best;
    }

    private boolean isIgnitionHit(BlockHitResult hit, BlockPos pos) {
        Vec3 eye = this.mc.player.getEyePosition();
        return hit.getType() == Type.BLOCK
            && hit.getBlockPos().equals(pos)
            && hit.getDirection() == Direction.UP
            && ScaffoldPlacementRules.ignitionGeometry(eye.y, pos.getY() + 1, eye.distanceToSqr(hit.getLocation()), this.interactionRange());
    }

    private boolean isPortalLit() {
        for (BlockPos pos : this.interiorBlocks) {
            if (this.mc.level.getBlockState(pos).getBlock() == Blocks.NETHER_PORTAL) {
                return true;
            }
        }

        return false;
    }

    private int findFlintAndSteel() {
        for (int i = 0; i < 9; i++) {
            if (this.mc.player.getInventory().getItem(i).getItem() == Items.FLINT_AND_STEEL) {
                return i;
            }
        }

        return -1;
    }

    private boolean placeObsidian(BlockHitResult hit, BlockPos pos) {
        return AirPlaceExecutor.place(hit, pos, InteractionHand.MAIN_HAND, Blocks.OBSIDIAN.defaultBlockState());
    }

    private void lightPortal(BlockHitResult hit) {
        if (this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit) instanceof Success success
            && success.swingSource() == SwingSource.PREDICTED) {
            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((Boolean)this.render.get()) {
            for (BlockPos pos : this.portalBlocks) {
                if (this.mc.level == null || this.mc.level.getBlockState(pos).getBlock() != Blocks.OBSIDIAN) {
                    event.renderer.box(pos, (Color)this.sideColor.get(), (Color)this.lineColor.get(), (ShapeMode)this.shapeMode.get(), 0);
                }
            }
        }
    }
}
