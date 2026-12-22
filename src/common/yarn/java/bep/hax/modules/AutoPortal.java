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
import net.minecraft.util.Hand;
import net.minecraft.item.Items;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.ActionResult.Success;
import net.minecraft.util.ActionResult.SwingSource;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;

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
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How the box is rendered."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgGeneral
        .add(
            ((ColorSetting.Builder)new ColorSetting.Builder()
                    .name("side-color")).description("The side color.")
                .defaultValue(new SettingColor(100, 100, 255, 10))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgGeneral
        .add(
            ((ColorSetting.Builder)new ColorSetting.Builder()
                    .name("line-color")).description("The line color.")
                .defaultValue(new SettingColor(100, 100, 255, 255))
                .build()
        );
    private static final double REACH = 4.5;
    private static final int PLACE_CONFIRM_TICKS = 5;
    private static final int MAX_LIGHT_ATTEMPTS = 10;
    private static final int STUCK_TIMEOUT_TICKS = 200;
    private static final int BREAK_TIMEOUT_TICKS = 200;
    private static final int MAX_BREAK_ATTEMPTS = 3;
    private final List<BlockPos> portalBlocks = new ArrayList<>();
    private final List<BlockPos> interiorBlocks = new ArrayList<>();
    private final Map<BlockPos, Integer> placeCooldown = new HashMap<>();
    private final Map<BlockPos, Integer> breakAttempts = new HashMap<>();
    private int delay = 0;
    private int lightCooldown = 0;
    private int lightAttempts = 0;
    private int stuckTicks = 0;
    private BlockPos breakingPos;
    private int breakTicks;
    private boolean breakingThisTick;
    private ClientWorld portalLevel;

    public AutoPortal() {
        super(Bep.HUNT_CATEGORY, "auto-portal", "For the Base Hunter who has places to be. By Stash Hunt Addon (Jeff)");
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.world != null && this.mc.player.isAlive()) {
            this.portalLevel = this.mc.world;
            int obsidianCount = 0;

            for (int i = 0; i < 9; i++) {
                if (this.mc.player.getInventory().getStack(i).getItem() == Items.OBSIDIAN) {
                    obsidianCount += this.mc.player.getInventory().getStack(i).getCount();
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
                this.stuckTicks = 0;
                Direction forward = this.mc.player.getHorizontalFacing();
                Direction right = forward.rotateYClockwise();
                BlockPos standingPos = this.mc.player.getBlockPos();
                BlockPos blockBelow = standingPos.down();
                double blockHeight = this.mc
                    .world
                    .getBlockState(blockBelow)
                    .getCollisionShape(this.mc.world, blockBelow)
                    .getMax(Axis.Y);
                if (blockHeight < 1.0) {
                    standingPos = standingPos.up();
                }

                BlockPos base = standingPos.offset(forward, 2).offset(right, -1);
                int obsidianCheck = 0;
                List<BlockPos> checkPositions = List.of(
                    base.offset(right, 1),
                    base.offset(right, 2),
                    base.offset(right, 0).up(1),
                    base.offset(right, 0).up(2),
                    base.offset(right, 0).up(3),
                    base.offset(right, 3).up(1),
                    base.offset(right, 3).up(2),
                    base.offset(right, 3).up(3),
                    base.offset(right, 1).up(4),
                    base.offset(right, 2).up(4)
                );

                for (BlockPos checkPos : checkPositions) {
                    if (this.mc.world.getBlockState(checkPos).getBlock().asItem() == Items.OBSIDIAN) {
                        obsidianCheck++;
                    }
                }

                if (obsidianCheck >= checkPositions.size()) {
                    this.error("A portal already exists here!", new Object[0]);
                    this.toggle();
                } else {
                    this.portalBlocks.add(base.offset(right, 1));
                    this.portalBlocks.add(base.offset(right, 2));

                    for (int ix = 1; ix <= 3; ix++) {
                        this.portalBlocks.add(base.offset(right, 0).up(ix));
                    }

                    for (int ix = 1; ix <= 3; ix++) {
                        this.portalBlocks.add(base.offset(right, 3).up(ix));
                    }

                    this.portalBlocks.add(base.offset(right, 1).up(4));
                    this.portalBlocks.add(base.offset(right, 2).up(4));

                    for (int ix = 1; ix <= 3; ix++) {
                        this.interiorBlocks.add(base.offset(right, 1).up(ix));
                        this.interiorBlocks.add(base.offset(right, 2).up(ix));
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
        this.stuckTicks = 0;
    }

    private void tickBreaking() {
        this.breakingThisTick = this.breakingPos != null;
        if (this.breakingThisTick && this.mc.player != null && this.mc.world != null && this.mc.interactionManager != null) {
            BlockState state = this.mc.world.getBlockState(this.breakingPos);
            if (!state.isReplaceable() && !state.isOf(Blocks.OBSIDIAN)) {
                if (BepMine.isBreakableState(state) && ++this.breakTicks <= 200) {
                    if (!this.mc.player.isUsingItem()) {
                        BlockHitResult hit = PlacementUtils.getBlockHit(this.breakingPos, this.interactionRange());
                        if (hit != null) {
                            BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                            if (mine != null && mine.canDelegateMining() && !this.mc.player.isCreative() && !this.mc.player.isSpectator()) {
                                mine.mineBlock(this, this.breakingPos, hit.getSide());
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
                this.stuckTicks = 0;
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (!this.mc.player.isAlive() || this.portalLevel != this.mc.world) {
                this.toggle();
            } else if (this.mc.interactionManager != null && !this.portalBlocks.isEmpty()) {
                this.tickCooldowns();
                this.tickBreaking();
                if (this.isActive()) {
                    if (!this.breakingThisTick && this.breakingPos == null) {
                        List<BlockPos> missing = this.getMissingBlocks();
                        if (missing.isEmpty()) {
                            this.stuckTicks = 0;
                            this.tryFinishPortal();
                        } else if (++this.stuckTicks >= STUCK_TIMEOUT_TICKS) {
                            this.error("AutoPortal: no progress for 10 s, giving up.", new Object[0]);
                            this.toggle();
                            return;
                        } else {
                            this.delay++;
                            if (this.delay >= BepSettings.placeDelay()) {
                                for (BlockPos pos : missing) {
                                    if (!this.placeCooldown.containsKey(pos)) {
                                        if (!this.mc.world.getBlockState(pos).isReplaceable()) {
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
                                            && this.mc.world.getWorldBorder().contains(pos)
                                            && this.mc.world.getWorldBorder().contains(hit.getBlockPos())
                                            && this.mc
                                                .world
                                                .canPlace(Blocks.OBSIDIAN.getDefaultState(), pos, ShapeContext.ofPlacement(this.mc.player))) {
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
                                            this.stuckTicks = 0;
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
            if (this.mc.world.getBlockState(pos).getBlock() != Blocks.OBSIDIAN) {
                missing.add(pos);
            }
        }

        return missing;
    }

    private boolean hasObsidianSelected() {
        return this.mc.player.getMainHandStack().getItem() == Items.OBSIDIAN;
    }

    private boolean selectObsidian() {
        for (int i = 0; i < 9; i++) {
            if (this.mc.player.getInventory().getStack(i).getItem() == Items.OBSIDIAN) {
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
                    if (this.mc.player.getMainHandStack().getItem() == Items.FLINT_AND_STEEL) {
                        if (this.aimAt(hit, true, 35)) {
                            RotationUtils rotation = RotationUtils.getInstance();
                            Vec3d eye = this.mc.player.getEyePos();
                            Vec3d end = eye.add(
                                RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw()).multiply(this.interactionRange())
                            );
                            BlockHitResult sentHit = this.mc
                                .world
                                .raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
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
        return ScaffoldPlacementRules.reach(4.5, this.mc.player.getBlockInteractionRange());
    }

    private boolean aimAt(BlockHitResult hit, boolean requestRotation, int priority) {
        if (this.mc.player.getEyePos().squaredDistanceTo(hit.getPos()) > this.interactionRange() * this.interactionRange()) {
            return false;
        } else {
            RotationUtils rotation = RotationUtils.getInstance();
            if (!requestRotation) {
                if (rotation.isOwner(this)) {
                    rotation.clearRotations(this);
                }

                return true;
            } else if (this.mc.player.isGliding()
                || this.mc.player.isSwimming()
                || this.mc.player.hasVehicle()
                || this.mc.player.isUsingRiptide()
                || this.mc.player.isSprinting() && this.mc.player.isOnGround() && this.mc.options.jumpKey.isPressed()) {
                if (rotation.isOwner(this)) {
                    rotation.clearRotations(this);
                }

                return false;
            } else {
                float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), hit.getPos());
                return rotation.setRotationSilentInstant(this, priority, rotations[0], rotations[1])
                        && rotation.isRotating()
                        && rotation.isAlignedFor(this)
                    ? GrimUtils.sentAimHitsBlock(hit.getBlockPos(), this.interactionRange())
                    : false;
            }
        }
    }

    private BlockHitResult findIgnitionHit() {
        Vec3d eye = this.mc.player.getEyePos();
        double bestDistance = this.interactionRange() * this.interactionRange();
        BlockHitResult best = null;

        for (int i = 0; i < 2; i++) {
            BlockPos pos = this.portalBlocks.get(i);
            if (this.mc.world.getBlockState(pos).isOf(Blocks.OBSIDIAN) && this.mc.world.getBlockState(pos.up()).isReplaceable()) {
                Vec3d top = Vec3d.ofCenter(pos).add(0.0, 0.5, 0.0);
                if (!(eye.y <= top.y) && !(eye.squaredDistanceTo(top) > bestDistance)) {
                    BlockHitResult hit = this.mc
                        .world
                        .raycast(new RaycastContext(eye, top.add(0.0, -1.0E-4, 0.0), ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
                    if (this.isIgnitionHit(hit, pos) && !(eye.squaredDistanceTo(hit.getPos()) > bestDistance)) {
                        bestDistance = eye.squaredDistanceTo(hit.getPos());
                        best = hit;
                    }
                }
            }
        }

        return best;
    }

    private boolean isIgnitionHit(BlockHitResult hit, BlockPos pos) {
        Vec3d eye = this.mc.player.getEyePos();
        return hit.getType() == Type.BLOCK
            && hit.getBlockPos().equals(pos)
            && hit.getSide() == Direction.UP
            && ScaffoldPlacementRules.ignitionGeometry(eye.y, pos.getY() + 1, eye.squaredDistanceTo(hit.getPos()), this.interactionRange());
    }

    private boolean isPortalLit() {
        for (BlockPos pos : this.interiorBlocks) {
            if (this.mc.world.getBlockState(pos).getBlock() == Blocks.NETHER_PORTAL) {
                return true;
            }
        }

        return false;
    }

    private int findFlintAndSteel() {
        for (int i = 0; i < 9; i++) {
            if (this.mc.player.getInventory().getStack(i).getItem() == Items.FLINT_AND_STEEL) {
                return i;
            }
        }

        return -1;
    }

    private boolean placeObsidian(BlockHitResult hit, BlockPos pos) {
        return AirPlaceExecutor.place(hit, pos, Hand.MAIN_HAND, Blocks.OBSIDIAN.getDefaultState());
    }

    private void lightPortal(BlockHitResult hit) {
        if (this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hit) instanceof Success success
            && success.swingSource() == SwingSource.CLIENT) {
            this.mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((Boolean)this.render.get()) {
            for (BlockPos pos : this.portalBlocks) {
                if (this.mc.world == null || this.mc.world.getBlockState(pos).getBlock() != Blocks.OBSIDIAN) {
                    event.renderer.box(pos, (Color)this.sideColor.get(), (Color)this.lineColor.get(), (ShapeMode)this.shapeMode.get(), 0);
                }
            }
        }
    }
}
