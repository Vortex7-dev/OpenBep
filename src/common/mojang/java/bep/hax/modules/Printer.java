package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.accessor.InputAccessor;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.GrimUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import bep.hax.util.printer.PlacementRules;
import bep.hax.util.printer.PlacementSolver;
import bep.hax.util.printer.PrinterNavigator;
import bep.hax.util.printer.PrinterRegion;
import bep.hax.util.printer.PrinterTargetSearch;
import bep.hax.util.printer.SchematicAccess;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class Printer extends Module {
    private static final boolean LITEMATICA = FabricLoader.getInstance().isModLoaded("litematica");
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgTiming = this.settings.createGroup("Timing");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<Printer.Mode> mode = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("mode"))
                        .description("Auto: real face when trivial, else air-place. AirPlace: always air-place. Legit: only against real faces."))
                    .defaultValue(Printer.Mode.Auto))
                .build()
        );
    private final Setting<Printer.OnMove> onMove = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("on-move"))
                        .description(
                            "Free: keep printing while you move, camera and movement stay yours. Pause: stop placing while moving. Sync: keep placing, steer by the spoofed aim."
                        ))
                    .defaultValue(Printer.OnMove.Free))
                .build()
        );
    private final Setting<Double> range = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("range"))
                    .description("Max placement distance from your eyes. Keep at or below 4.5 to satisfy Grim's reach check."))
                .defaultValue(4.5)
                .min(1.0)
                .max(6.0)
                .sliderMax(6.0)
                .build()
        );
    private final Setting<Boolean> onlySelected = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("only-selected-placement"))
                        .description("Build only the selected Litematica placement. Off: build every enabled placement in the schematic world."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> autoWalk = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-walk"))
                        .description(
                            "When nothing in reach can be placed, walk with Baritone to the nearest block of the schematic you have the material for and keep building from there. Baritone's own breaking and placing are off while it walks; your own movement keys pause it."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> pauseOnUse = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("pause-on-use"))
                        .description("Pause printing while you are using an item (eating, drawing a bow, etc.)."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<List<Block>> ignoredBlocks = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                        .name("ignored-blocks"))
                    .description(
                        "Schematic blocks the printer never places. Defaults to creative-only and unobtainable blocks (end portal frames, spawners, infested blocks)."
                    ))
                .defaultValue(
                    new Block[]{
                        Blocks.END_PORTAL_FRAME,
                        Blocks.END_PORTAL,
                        Blocks.NETHER_PORTAL,
                        Blocks.END_GATEWAY,
                        Blocks.BEDROCK,
                        Blocks.BARRIER,
                        Blocks.LIGHT,
                        Blocks.COMMAND_BLOCK,
                        Blocks.CHAIN_COMMAND_BLOCK,
                        Blocks.REPEATING_COMMAND_BLOCK,
                        Blocks.STRUCTURE_BLOCK,
                        Blocks.STRUCTURE_VOID,
                        Blocks.JIGSAW,
                        Blocks.TEST_BLOCK,
                        Blocks.TEST_INSTANCE_BLOCK,
                        Blocks.SPAWNER,
                        Blocks.TRIAL_SPAWNER,
                        Blocks.VAULT,
                        Blocks.REINFORCED_DEEPSLATE,
                        Blocks.BUDDING_AMETHYST,
                        Blocks.SUSPICIOUS_SAND,
                        Blocks.SUSPICIOUS_GRAVEL,
                        Blocks.INFESTED_STONE,
                        Blocks.INFESTED_COBBLESTONE,
                        Blocks.INFESTED_STONE_BRICKS,
                        Blocks.INFESTED_MOSSY_STONE_BRICKS,
                        Blocks.INFESTED_CRACKED_STONE_BRICKS,
                        Blocks.INFESTED_CHISELED_STONE_BRICKS,
                        Blocks.INFESTED_DEEPSLATE,
                        Blocks.PETRIFIED_OAK_SLAB,
                        Blocks.FARMLAND,
                        Blocks.DIRT_PATH,
                        Blocks.FROSTED_ICE,
                        Blocks.CHORUS_PLANT
                    }
                )
                .build()
        );
    private final Setting<Integer> rotationHold = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("rotation-hold"))
                        .description(
                            "Ticks to keep aiming at a block after placing it so Grim's line-of-sight check passes. Raise if blocks fail or misplace when going fast."
                        ))
                    .defaultValue(2))
                .min(0)
                .max(10)
                .build()
        );
    private final Setting<Integer> replaceCooldown = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("replace-cooldown"))
                        .description(
                            "Ticks before a placed position is re-checked. Raise on high-ping servers so blocks are not placed twice before the server confirms them."
                        ))
                    .defaultValue(20))
                .min(1)
                .max(100)
                .build()
        );
    private final Setting<Double> alignTolerance = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("align-tolerance"))
                    .description("How closely the aim must match the target before placing (degrees)."))
                .defaultValue(3.0)
                .min(0.1)
                .max(15.0)
                .sliderMax(15.0)
                .build()
        );
    private final Setting<Boolean> render = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render"))
                        .description("Render blocks queued for placement."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("shape-mode")).description("How the shapes are rendered.")).defaultValue(ShapeMode.Both))
                    .visible(this.render::get))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Side color of queued blocks."))
                    .defaultValue(new SettingColor(45, 225, 150, 40))
                    .visible(this.render::get))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Line color of queued blocks."))
                    .defaultValue(new SettingColor(45, 225, 150, 255))
                    .visible(this.render::get))
                .build()
        );
    private final Setting<SettingColor> targetColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("target-color"))
                        .description("Color of the block currently being placed."))
                    .defaultValue(new SettingColor(255, 200, 0, 255))
                    .visible(this.render::get))
                .build()
        );
    private static final int ALIGN_TIMEOUT = 40;
    private static final IntegerProperty[] COUNT_PROPERTIES = new IntegerProperty[]{
        BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.SEGMENT_AMOUNT
    };
    private Printer.Phase phase = Printer.Phase.SCAN;
    private BlockPos target;
    private BlockState targetState;
    private PlacementSolver.Solution solution;
    private int timer;
    private int alignTicks;
    private boolean readyToPlace;
    private int materialSlot = -1;
    private boolean ownedMaterial;
    private long latticeClickTick = -1L;
    private int latticeClickK;
    private float latticeClickPitch;
    private Object contextPlayer;
    private Object contextLevel;
    private long tick;
    private BlockPos lastAbandoned;
    private int repeatAbandons;
    private long lastMissingWarnTick = -1000L;
    private long lastSignPlaceTick = -1000L;
    private static final int SIGN_EDITOR_WINDOW = 60;
    private String lastDebugMsg;
    private long lastDebugTick;
    private long lastIdleLogTick;
    private static final int WATCHDOG_TICKS = 200;
    private long lastProgressTick;
    private boolean sawWork;
    private int consecutiveResets;
    private final Map<BlockPos, Long> cooldown = new HashMap<>();
    private final List<BlockPos> preview = new ArrayList<>();
    private final Color targetSide = new Color();
    private List<PrinterRegion> regions;
    private static final int WALK_IDLE_TICKS = 10;
    private static final int WALK_ARRIVE_GRACE = 60;
    private static final int WALK_SKIP_TICKS = 1200;
    private static final int WALK_RESEARCH_GAP = 100;
    private PrinterNavigator nav;
    private final PrinterTargetSearch walkSearch = new PrinterTargetSearch();
    private BlockPos walkTarget;
    private boolean walkToChunk;
    private int walkIdleTicks;
    private int walkGraceTicks;
    private int walkSearchGap;
    private final Map<BlockPos, Long> walkSkip = new HashMap<>();
    private final Map<Long, Long> walkSkipColumns = new HashMap<>();
    private final Map<BlockState, Boolean> walkMaterial = new HashMap<>();
    private Set<Block> walkIgnored = Set.of();
    private boolean walkMissingMaterial;
    private long lastWalkWarnTick = -1000L;
    private long lastWalkIdleLogTick = -1000L;
    private static final int T_COOLED = 0;
    private static final int T_OBSTRUCTED = 1;
    private static final int T_GONE = 2;

    public Printer() {
        super(Bep.CATEGORY, "printer", "Builds the selected Litematica schematic with Grim-safe placement and correct block orientation.");
    }

    public void onActivate() {
        if (!LITEMATICA) {
            this.error("Litematica is not installed - the Printer needs Litematica + malilib.", new Object[0]);
            this.toggle();
        } else {
            this.reset();
        }
    }

    public void onDeactivate() {
        this.reset();
        this.contextPlayer = null;
        this.contextLevel = null;
        RotationUtils.getInstance().clearRotations(this);
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.reset();
        this.contextPlayer = null;
        this.contextLevel = null;
        RotationUtils.getInstance().clearRotations(this);
    }

    private void reset() {
        this.phase = Printer.Phase.SCAN;
        this.target = null;
        this.targetState = null;
        this.solution = null;
        this.timer = 0;
        this.alignTicks = 0;
        this.readyToPlace = false;
        this.materialSlot = -1;
        this.ownedMaterial = false;
        this.latticeClickTick = -1L;
        this.lastSignPlaceTick = -1000L;
        this.cooldown.clear();
        this.preview.clear();
        this.lastAbandoned = null;
        this.repeatAbandons = 0;
        this.regions = null;
        this.lastDebugMsg = null;
        this.lastProgressTick = this.tick;
        this.sawWork = false;
        this.consecutiveResets = 0;
        this.endWalk();
        this.walkIdleTicks = 0;
        this.walkSearchGap = 0;
        this.walkSkip.clear();
        this.walkSkipColumns.clear();
    }

    private void debug(String msg) {
        if (BepSettings.debug()) {
            if (!msg.equals(this.lastDebugMsg) || this.tick - this.lastDebugTick >= 20L) {
                this.lastDebugMsg = msg;
                this.lastDebugTick = this.tick;
                this.info("(highlight)[debug](default) " + msg, new Object[0]);
            }
        }
    }

    @EventHandler
    private void onTickPre(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (this.contextPlayer != this.mc.player || this.contextLevel != this.mc.level || !this.mc.player.isAlive()) {
                this.reset();
                RotationUtils.getInstance().clearRotations(this);
                SwapManager.getInstance().releaseNow(this);
                DeepSwapManager.getInstance().restoreNow(this);
                this.contextPlayer = this.mc.player;
                this.contextLevel = this.mc.level;
                if (!this.mc.player.isAlive()) {
                    return;
                }
            }

            if (!LITEMATICA) {
                this.toggle();
            } else {
                this.tick++;
                this.cooldown.values().removeIf(exp -> exp <= this.tick);
                this.walkSkip.values().removeIf(exp -> exp <= this.tick);
                this.walkSkipColumns.values().removeIf(exp -> exp <= this.tick);
                if (this.onlySelected.get() ? SchematicAccess.hasActivePlacement() : SchematicAccess.hasEnabledPlacement()) {
                    this.regions = this.onlySelected.get() ? SchematicAccess.getSelectedRegions() : null;
                    if ((this.phase == Printer.Phase.ALIGN || this.phase == Printer.Phase.HOLD) && (this.solution == null || this.target == null)) {
                        this.phase = Printer.Phase.SCAN;
                    }

                    if (this.sawWork && this.tick - this.lastProgressTick >= 200L) {
                        this.abandonTarget("watchdog reset");
                        this.cooldown.clear();
                        RotationUtils.getInstance().clearRotations(this);
                        SwapManager.getInstance().releaseNow(this);
                        DeepSwapManager.getInstance().restoreNow(this);
                        this.phase = Printer.Phase.SCAN;
                        this.lastAbandoned = null;
                        this.repeatAbandons = 0;
                        this.lastProgressTick = this.tick;
                        this.sawWork = false;
                        String msg = "no placement for 10s despite pending work - printer state reset";
                        if (this.consecutiveResets++ == 0) {
                            this.info(msg, new Object[0]);
                        } else {
                            this.debug(msg);
                        }
                    }

                    RotationUtils rotation = RotationUtils.getInstance();
                    if (this.solution == null && rotation.isOwner(this) && rotation.isOffsetRotation()) {
                        rotation.clearRotations(this);
                    }

                    if (this.phase == Printer.Phase.ALIGN && this.readyToPlace) {
                        this.tryPlace();
                    }

                    Printer.Acquire acquired = null;
                    switch (this.phase) {
                        case SCAN:
                            if (!this.holdFire()) {
                                acquired = this.acquireTarget();
                            } else {
                                this.debug("paused: " + this.holdFireReason());
                            }
                            break;
                        case ALIGN:
                            if (this.holdFire()) {
                                this.abandonTarget(this.holdFireReason());
                                return;
                            }

                            if (++this.alignTicks > 40) {
                                this.abandonTarget(20, "align timeout (aim or slot held by another module?)");
                                return;
                            }

                            if (!this.inBuildSet(this.target)) {
                                this.abandonTarget("left the build set");
                                return;
                            }

                            if (!this.solution.anyRotation() && this.rotationUnsafe()) {
                                this.abandonTarget("rotation unsafe (gliding/swimming/riding/sprint-jump)");
                                return;
                            }

                            if (this.onMove.get() == Printer.OnMove.Free
                                && !this.solution.anyRotation()
                                && this.solution.latticeK() == null
                                && this.hasMovementInput()) {
                                this.abandonTarget("movement started, re-solving on lattice");
                                return;
                            }

                            ItemStack required = SchematicAccess.getRequiredItem(this.targetState, this.target);
                            if (!this.hasItem(required)) {
                                this.warnMissing(required);
                                this.abandonTarget(20, "material no longer available");
                                return;
                            }

                            if (!this.selectItem(required)) {
                                this.debug("align: swap hold refused - retrying");
                                return;
                            }

                            PlacementSolver.Solution s = PlacementSolver.revalidate(
                                this.solution,
                                this.target,
                                this.targetState,
                                required,
                                this.placementReach(),
                                this.mc.player.isSprinting(),
                                this.slowedInput()
                            );
                            if (s == null) {
                                this.abandonTarget(10, "revalidate failed (drifted out of reach/occluded)");
                                return;
                            }

                            this.solution = s;
                            this.assertAim();
                            break;
                        case HOLD:
                            if (!this.solution.anyRotation() && this.solution.latticeK() == null) {
                                float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), this.solution.hit().getLocation());
                                this.solution = new PlacementSolver.Solution(
                                    this.solution.hit(), this.solution.hand(), rot[0], rot[1], this.solution.predicted(), null, false
                                );
                            }

                            this.assertAim();
                            break;
                        case DELAY:
                            if (--this.timer <= 0) {
                                this.phase = Printer.Phase.SCAN;
                                if (!this.holdFire()) {
                                    acquired = this.acquireTarget();
                                } else {
                                    this.debug("paused: " + this.holdFireReason());
                                }
                            }
                    }

                    this.tickWalk(acquired);
                } else {
                    this.preview.clear();
                    this.regions = null;
                    this.abandonTarget("no active placement");
                    this.endWalk();
                    this.debug("idle: no schematic placement selected/enabled in Litematica");
                }
            }
        }
    }

    private boolean holdFire() {
        if (!(Boolean)this.pauseOnUse.get() || !this.mc.player.isUsingItem() && !this.mc.options.keyUse.isDown()) {
            return this.walking() ? true : this.onMove.get() == Printer.OnMove.Pause && this.hasMovementInput();
        } else {
            return true;
        }
    }

    private String holdFireReason() {
        if (!(Boolean)this.pauseOnUse.get() || !this.mc.player.isUsingItem() && !this.mc.options.keyUse.isDown()) {
            return this.walking() ? "walking to " + this.walkTarget.toShortString() + " (auto-walk)" : "moving (Pause mode)";
        } else {
            return "using an item (pause-on-use)";
        }
    }

    private boolean walking() {
        return this.nav != null && this.nav.isTravelling();
    }

    private boolean userSteering() {
        return this.mc.options.keyUp.isDown()
            || this.mc.options.keyDown.isDown()
            || this.mc.options.keyLeft.isDown()
            || this.mc.options.keyRight.isDown();
    }

    private PrinterNavigator nav() {
        if (this.nav == null) {
            this.nav = new PrinterNavigator();
        }

        return this.nav;
    }

    private void tickWalk(Printer.Acquire acquired) {
        if ((Boolean)this.autoWalk.get() && BaritoneHelper.isAvailable()) {
            boolean placing = this.phase == Printer.Phase.ALIGN || this.phase == Printer.Phase.HOLD;
            if (placing || acquired == Printer.Acquire.RETRY) {
                this.walkIdleTicks = 0;
                if (placing) {
                    this.endWalk();
                } else {
                    this.walkSearch.reset();
                }
            } else if (!this.userSteering() && !(this.mc.gui.screen() instanceof AbstractContainerScreen)) {
                if (!this.walking() && this.walkGraceTicks == 0 && this.nav().externalPathing()) {
                    this.walkSearch.reset();
                    this.walkIdleTicks = 0;
                } else {
                    if (acquired == Printer.Acquire.NONE) {
                        this.walkIdleTicks++;
                    }

                    if (this.walking()) {
                        this.lastProgressTick = this.tick;
                        if (this.walkToChunk && this.tick % 10L == 0L && this.columnResolved(this.walkTarget)) {
                            this.debug("walk: the part at " + this.walkTarget.toShortString() + " has loaded - searching it");
                            this.endWalk();
                            this.walkIdleTicks = 10;
                        } else if (!this.walkToChunk && this.tick % 10L == 0L && !this.walkTargetStillBuildable()) {
                            this.debug("walk: " + this.walkTarget.toShortString() + " no longer needs building - re-searching");
                            this.endWalk();
                        } else {
                            switch (this.nav.travel()) {
                                case TRAVELLING:
                                default:
                                    break;
                                case ARRIVED:
                                    if (this.walkToChunk) {
                                        this.walkSkipColumns.put(columnKey(this.walkTarget), this.tick + 1200L);
                                        this.debug("walk: reached the unloaded part at " + this.walkTarget.toShortString());
                                        this.endWalk();
                                        this.walkIdleTicks = 10;
                                    } else {
                                        this.walkGraceTicks = 60;
                                        this.debug("walk: arrived at a spot for " + this.walkTarget.toShortString());
                                    }
                                    break;
                                case UNREACHABLE:
                                    this.skipWalkTarget(this.nav.failure());
                            }
                        }
                    } else if (this.walkGraceTicks > 0) {
                        if (acquired == Printer.Acquire.NONE && --this.walkGraceTicks == 0) {
                            this.skipWalkTarget("nothing placeable from the spot reached");
                        }
                    } else if (this.walkSearchGap > 0) {
                        this.walkSearchGap--;
                    } else if (this.walkIdleTicks >= 10) {
                        if (!this.walkSearch.isActive()) {
                            this.startWalkSearch();
                            if (!this.walkSearch.isActive()) {
                                this.walkSearchGap = 100;
                                return;
                            }
                        }

                        if (this.walkSearch.tick()) {
                            BlockPos best = this.walkSearch.target();
                            BlockPos hint = this.walkSearch.pendingHint();
                            int pending = this.walkSearch.pendingColumns();
                            this.walkSearch.reset();
                            this.walkMaterial.clear();
                            if (best != null || hint != null) {
                                this.sawWork = false;
                                this.lastProgressTick = this.tick;
                            }

                            if (best == null && this.walkMissingMaterial) {
                                hint = null;
                            }

                            if (best != null) {
                                this.walkTarget = best;
                                this.walkToChunk = false;
                                this.nav().start(best, false, this.placementReach());
                                this.debug("walk: nearest buildable block " + best.toShortString() + " - walking to a spot for it");
                            } else if (hint != null) {
                                this.walkTarget = hint;
                                this.walkToChunk = true;
                                this.nav().start(hint, true, this.placementReach());
                                this.debug(
                                    "walk: nothing buildable in the loaded part, " + pending + " columns unloaded - walking toward " + hint.toShortString()
                                );
                            } else {
                                this.walkSearchGap = 100;
                                if (this.tick - this.lastWalkIdleLogTick >= 600L) {
                                    this.lastWalkIdleLogTick = this.tick;
                                    this.info("Nothing left to build that you have the material for.", new Object[0]);
                                }
                            }
                        }
                    }
                }
            } else {
                if (this.walking()) {
                    this.debug("walk: paused, you are steering");
                }

                this.endWalk();
                this.walkIdleTicks = 0;
            }
        } else {
            if (this.walking() || this.walkSearch.isActive() || this.walkTarget != null) {
                this.endWalk();
            }
        }
    }

    private void startWalkSearch() {
        this.walkMaterial.clear();
        this.walkMissingMaterial = false;
        this.walkIgnored = new HashSet<>((Collection<? extends Block>)this.ignoredBlocks.get());
        List<PrinterRegion> searchRegions = this.regions != null ? this.regions : SchematicAccess.getEnabledRegions();
        this.walkSearch
            .start(
                searchRegions,
                this.mc.player.getEyePosition(),
                this.placementReach(),
                (Integer)this.mc.options.renderDistance().get() + 1,
                this::walkBuildable,
                (cx, cz) -> this.walkSkipColumns.containsKey(columnKey(cx, cz))
            );
    }

    private boolean walkBuildable(BlockPos pos, BlockState ts, BlockState ws) {
        if (this.walkSkip.containsKey(pos)) {
            return false;
        } else if (this.walkIgnored.contains(ts.getBlock()) || placedByPartner(ts)) {
            return false;
        } else if (!ws.canBeReplaced() && !isMergeCandidate(ws, ts)) {
            return false;
        } else if (PlacementSolver.statesMatch(ts, ws, pos)) {
            return false;
        } else {
            Boolean cached = this.walkMaterial.get(ts);
            if (cached == null) {
                cached = this.materialAvailable(ts, pos);
                this.walkMaterial.put(ts, cached);
            }

            if (!cached) {
                this.walkMissingMaterial = true;
            }

            return cached;
        }
    }

    private boolean materialAvailable(BlockState ts, BlockPos pos) {
        ItemStack required = SchematicAccess.getRequiredItem(ts, pos);
        return required != null && !required.isEmpty() && this.hasItem(required);
    }

    private boolean walkTargetStillBuildable() {
        if (!this.inBuildSet(this.walkTarget)) {
            return false;
        } else {
            BlockState ts = SchematicAccess.getTargetState(this.walkTarget);
            if (ts != null && !ts.isAir()) {
                BlockState ws = this.mc.level.getBlockState(this.walkTarget);
                if (this.walkIgnored.contains(ts.getBlock()) || placedByPartner(ts)) {
                    return false;
                } else if (!ws.canBeReplaced() && !isMergeCandidate(ws, ts)) {
                    return false;
                } else {
                    return PlacementSolver.statesMatch(ts, ws, this.walkTarget) ? false : this.materialAvailable(ts, this.walkTarget);
                }
            } else {
                return false;
            }
        }
    }

    private void skipWalkTarget(String reason) {
        if (this.walkTarget != null) {
            if (this.walkToChunk) {
                this.walkSkipColumns.put(columnKey(this.walkTarget), this.tick + 1200L);
            } else {
                this.walkSkip.put(this.walkTarget, this.tick + 1200L);
            }

            String msg = "Auto-walk skips " + this.walkTarget.toShortString() + ": " + reason;
            if (this.tick - this.lastWalkWarnTick >= 200L) {
                this.lastWalkWarnTick = this.tick;
                this.warning(msg, new Object[0]);
            } else {
                this.debug(msg);
            }
        }

        this.endWalk();
        this.walkIdleTicks = 10;
    }

    private void endWalk() {
        if (this.nav != null) {
            this.nav.stop();
        }

        this.walkTarget = null;
        this.walkToChunk = false;
        this.walkGraceTicks = 0;
        this.walkSearch.reset();
        this.walkMaterial.clear();
    }

    private boolean columnResolved(BlockPos pos) {
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        return this.mc.level.getChunkSource().getChunkNow(cx, cz) != null && SchematicAccess.getSchematicChunk(cx, cz) != null;
    }

    private static long columnKey(BlockPos pos) {
        return columnKey(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static long columnKey(int chunkX, int chunkZ) {
        return (long)chunkX << 32 | chunkZ & 4294967295L;
    }

    private boolean rotationUnsafe() {
        if (!this.mc.player.isFallFlying() && !this.mc.player.isSwimming() && !this.mc.player.isAutoSpinAttack() && !this.mc.player.isPassenger()) {
            return !this.mc.player.isSprinting()
                    || !this.mc.player.onGround()
                    || !this.mc.options.keyJump.isDown() && !this.mc.player.input.keyPresses.jump()
                ? this.onMove.get() == Printer.OnMove.Pause && this.hasMovementInput()
                : true;
        } else {
            return true;
        }
    }

    private boolean hasMovementInput() {
        if (!this.mc.options.keyUp.isDown()
            && !this.mc.options.keyDown.isDown()
            && !this.mc.options.keyLeft.isDown()
            && !this.mc.options.keyRight.isDown()) {
            return !(this.mc.player.input instanceof InputAccessor in)
                ? false
                : Math.abs(in.getMovementForward()) > 1.0E-4F || Math.abs(in.getMovementSideways()) > 1.0E-4F;
        } else {
            return true;
        }
    }

    private boolean slowedInput() {
        return this.mc.player.isUsingItem() || this.mc.player.isMovingSlowly();
    }

    private double placementReach() {
        return ScaffoldPlacementRules.reach((Double)this.range.get(), this.mc.player.blockInteractionRange());
    }

    private boolean reachableAfterMove() {
        BlockHitResult hit = this.solution.hit();
        double reach = this.placementReach();
        return GrimUtils.closestEyeDistanceSqTo(this.mc.player, new AABB(hit.getBlockPos())) > reach * reach
            ? false
            : this.mc.player.isPassenger() || PlacementSolver.faceVisible(this.mc.player.getEyePosition(), hit.getLocation(), hit.getDirection());
    }

    private void assertAim() {
        if (!this.solution.anyRotation()) {
            if (this.tick != this.latticeClickTick
                || this.solution.latticeK() != null && this.solution.latticeK() == this.latticeClickK && this.solution.pitch() == this.latticeClickPitch) {
                RotationUtils rot = RotationUtils.getInstance();
                boolean ok;
                if (this.solution.latticeK() != null) {
                    ok = rot.setRotationOffset(this, 35, this.solution.latticeK(), this.solution.pitch());
                } else {
                    boolean sync = this.onMove.get() == Printer.OnMove.Sync || this.phase == Printer.Phase.HOLD && this.hasMovementInput();
                    if (sync) {
                        ok = rot.setRotationFull(this, 35, this.solution.yaw(), this.solution.pitch(), BepSettings.aimTurnSpeed());
                    } else if (BepSettings.snapPlaceAim()) {
                        ok = rot.setRotationSilentDirect(this, 35, this.solution.yaw(), this.solution.pitch(), BepSettings.aimTurnSpeed());
                    } else {
                        ok = rot.setRotationSilent(this, 35, this.solution.yaw(), this.solution.pitch(), BepSettings.aimTurnSpeed());
                    }
                }

                if (!ok) {
                    this.debug("aim claim refused (rotation owned by a higher-priority module)");
                }
            }
        }
    }

    private void abandonTarget(String reason) {
        this.abandonTarget(0, reason);
    }

    private void abandonTarget(int cooldownTicks, String reason) {
        if (this.target != null) {
            int cd = cooldownTicks;
            if (this.target.equals(this.lastAbandoned)) {
                if (++this.repeatAbandons >= 3) {
                    cd = Math.max(cooldownTicks, 20);
                }
            } else {
                this.lastAbandoned = this.target.immutable();
                this.repeatAbandons = 1;
            }

            if (cd > 0) {
                this.cooldown.put(this.target.immutable(), this.tick + cd);
            }

            this.debug("abandon " + this.target.toShortString() + ": " + reason + (cd > 0 ? " (retry in " + cd + "t)" : ""));
        }

        if (this.solution != null) {
            RotationUtils.getInstance().clearRotations(this);
        }

        this.solution = null;
        this.target = null;
        this.targetState = null;
        this.readyToPlace = false;
        this.materialSlot = -1;
        this.alignTicks = 0;
        if (this.phase == Printer.Phase.ALIGN || this.phase == Printer.Phase.HOLD) {
            this.phase = Printer.Phase.SCAN;
        }
    }

    @EventHandler
    private void onTickPost(Post event) {
        this.readyToPlace = false;
        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive() && this.solution != null && this.target != null) {
            if (this.phase == Printer.Phase.HOLD) {
                if (this.timer-- <= 0) {
                    this.completePlacement();
                }
            } else if (this.phase == Printer.Phase.ALIGN && !this.holdFire()) {
                RotationUtils rot = RotationUtils.getInstance();
                if (this.solution.anyRotation() || rot.isRotating() && rot.isAlignedFor(this, (Double)this.alignTolerance.get())) {
                    if (this.solution.latticeK() != null
                        || this.solution.hit().isInside()
                        || GrimUtils.sentAimHitsBlock(this.solution.hit().getBlockPos(), this.placementReach())) {
                        this.readyToPlace = this.reachableAfterMove();
                    }
                }
            }
        }
    }

    private void tryPlace() {
        this.readyToPlace = false;
        if (!this.holdFire() && this.inBuildSet(this.target) && this.reachableAfterMove()) {
            if (!this.solution.anyRotation() && this.rotationUnsafe()) {
                this.abandonTarget("rotation unsafe before click");
            } else if (this.solution.latticeK() == null
                || PlacementRules.allowsLattice(this.solution.latticeK(), this.mc.player.isSprinting(), this.slowedInput())) {
                RotationUtils rot = RotationUtils.getInstance();
                if (this.solution.anyRotation() || rot.isRotating() && rot.isAlignedFor(this, (Double)this.alignTolerance.get())) {
                    ItemStack required = SchematicAccess.getRequiredItem(this.targetState, this.target);
                    SwapManager swaps = SwapManager.getInstance();
                    int serverSlot = swaps.getServerSlot();
                    ItemStack held = serverSlot >= 0 && serverSlot < 9 ? this.mc.player.getInventory().getItem(serverSlot) : ItemStack.EMPTY;
                    if (!PlacementRules.materialReady(
                        this.materialSlot,
                        serverSlot,
                        ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot(),
                        this.ownedMaterial,
                        swaps.isHolding(this),
                        required != null && !required.isEmpty() && held.is(required.getItem()),
                        held.getCount()
                    )) {
                        this.debug("material hold changed - retrying next tick");
                    } else {
                        PlacementSolver.Solution prepared = PlacementSolver.prepareSent(
                            this.solution, this.target, this.targetState, held, this.placementReach()
                        );
                        if (prepared == null) {
                            this.debug("sent ray or placement state changed - deferring click");
                        } else {
                            this.solution = prepared;
                            if (!AirPlaceExecutor.place(this.solution.hit(), this.target, this.solution.hand(), this.solution.predicted())) {
                                this.debug("placement was not dispatched - retrying next tick");
                            } else {
                                if (this.solution.predicted().getBlock() instanceof StandingSignBlock) {
                                    this.lastSignPlaceTick = this.tick;
                                }

                                if (this.solution.latticeK() != null) {
                                    this.latticeClickTick = this.tick;
                                    this.latticeClickK = this.solution.latticeK();
                                    this.latticeClickPitch = this.solution.pitch();
                                }

                                int hold = !this.solution.anyRotation() && this.solution.latticeK() == null ? (Integer)this.rotationHold.get() : 0;
                                this.debug("placed " + this.target.toShortString() + (hold > 0 ? " (holding aim " + hold + "t)" : ""));
                                if (hold > 0) {
                                    this.preview.remove(this.target);
                                    this.phase = Printer.Phase.HOLD;
                                    this.timer = hold;
                                } else {
                                    this.completePlacement();
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void completePlacement() {
        this.lastAbandoned = null;
        this.repeatAbandons = 0;
        this.lastProgressTick = this.tick;
        this.consecutiveResets = 0;
        this.cooldown.put(this.target.immutable(), this.tick + ((Integer)this.replaceCooldown.get()).intValue());
        this.preview.remove(this.target);
        this.finishTarget();
    }

    private Printer.Acquire acquireTarget() {
        boolean allowAir = this.mode.get() != Printer.Mode.Legit && BepSettings.allowAirPlace();
        boolean allowFace = this.mode.get() != Printer.Mode.AirPlace || !allowAir;
        int[] tally = new int[3];
        int unsolvable = 0;
        int noMaterial = 0;
        List<BlockPos> candidates = this.scan();
        this.sawWork = false;

        for (BlockPos c : candidates) {
            BlockState ts = this.candidateState(c, tally);
            if (ts != null) {
                ItemStack required = SchematicAccess.getRequiredItem(ts, c);
                if (!this.hasMaterial(c, required)) {
                    noMaterial++;
                } else {
                    this.sawWork = true;
                    PlacementSolver.Solution s = allowAir ? PlacementSolver.solveAnyRotation(c, ts, required, this.placementReach()) : null;
                    if (s == null && !this.rotationUnsafe()) {
                        boolean lattice = this.onMove.get() == Printer.OnMove.Free && this.hasMovementInput();
                        s = lattice
                            ? PlacementSolver.solveMoving(
                                c, ts, required, this.placementReach(), allowFace, allowAir, this.mc.player.isSprinting(), this.slowedInput()
                            )
                            : PlacementSolver.solve(c, ts, required, this.placementReach(), allowFace, allowAir);
                    }

                    if (s != null) {
                        if (!this.selectItem(required)) {
                            this.debug("swap hold refused (conflict tick, higher-priority session, or staging) - retrying next tick");
                            this.target = null;
                            return Printer.Acquire.RETRY;
                        }

                        this.target = c;
                        this.targetState = ts;
                        this.solution = s;
                        this.phase = Printer.Phase.ALIGN;
                        this.alignTicks = 0;
                        this.assertAim();
                        this.debug("target " + c.toShortString() + " -> " + describeSolution(s));
                        return Printer.Acquire.TARGET;
                    }

                    this.cooldown.put(c, this.tick + 20L);
                    unsolvable++;
                }
            }
        }

        this.target = null;
        if (this.tick - this.lastIdleLogTick >= 20L) {
            this.lastIdleLogTick = this.tick;
            if (candidates.isEmpty()) {
                this.debug(
                    this.regions != null && this.regions.isEmpty()
                        ? "idle: selected placement has no enabled sub-regions"
                        : "idle: no mismatched blocks in range (finished, out of reach, or hidden by render layers)"
                );
            } else {
                this.debug(
                    "idle: "
                        + candidates.size()
                        + " candidates ("
                        + tally[0]
                        + " cooling down, "
                        + tally[1]
                        + " blocked by an entity, "
                        + tally[2]
                        + " gone/occupied, "
                        + unsolvable
                        + " unsolvable from here, "
                        + noMaterial
                        + " missing material)"
                );
            }
        }

        return Printer.Acquire.NONE;
    }

    private static String describeSolution(PlacementSolver.Solution s) {
        if (s.anyRotation()) {
            return "any-rotation";
        } else {
            return s.latticeK() != null ? "lattice k=" + s.latticeK() : String.format("aim %.1f/%.1f", s.yaw(), s.pitch());
        }
    }

    private BlockState candidateState(BlockPos c, int[] tally) {
        if (this.cooldown.containsKey(c)) {
            tally[0]++;
            return null;
        } else {
            BlockState ts = SchematicAccess.getTargetState(c);
            if (ts != null && !ts.isAir()) {
                if (!this.mc.level.isUnobstructed(ts, c, CollisionContext.empty())) {
                    this.cooldown.put(c, this.tick + 10L);
                    tally[1]++;
                    return null;
                } else {
                    BlockState ws = this.mc.level.getBlockState(c);
                    if (!ws.canBeReplaced() && !isMergeCandidate(ws, ts)) {
                        this.cooldown.put(c, this.tick + 10L);
                        tally[2]++;
                        return null;
                    } else if (PlacementSolver.statesMatch(ts, ws, c)) {
                        this.cooldown.put(c, this.tick + 10L);
                        tally[2]++;
                        return null;
                    } else {
                        return ts;
                    }
                }
            } else {
                this.cooldown.put(c, this.tick + 10L);
                tally[2]++;
                return null;
            }
        }
    }

    private boolean hasMaterial(BlockPos c, ItemStack required) {
        if (required == null || required.isEmpty()) {
            this.cooldown.put(c, this.tick + 20L);
            return false;
        } else if (!this.hasItem(required)) {
            this.cooldown.put(c, this.tick + 20L);
            this.warnMissing(required);
            return false;
        } else {
            return true;
        }
    }

    private boolean hasItem(ItemStack required) {
        if (required == null || required.isEmpty()) {
            return false;
        } else if (!BepSettings.swapEnabled()) {
            return this.mc.player.getMainHandItem().is(required.getItem());
        } else {
            return InvUtils.find(stack -> stack.is(required.getItem()), 0, 8).found()
                ? true
                : DeepSwapManager.getInstance().canReach(this, stack -> stack.is(required.getItem()));
        }
    }

    private void finishTarget() {
        this.phase = BepSettings.placeDelay() > 0 ? Printer.Phase.DELAY : Printer.Phase.SCAN;
        this.timer = BepSettings.placeDelay();
        this.alignTicks = 0;
        this.readyToPlace = false;
        this.materialSlot = -1;
        this.solution = null;
        this.target = null;
        this.targetState = null;
    }

    private boolean selectItem(ItemStack required) {
        if (required == null || required.isEmpty()) {
            return false;
        } else if (!BepSettings.swapEnabled()) {
            int selected = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
            return !this.mc.player.getInventory().getItem(selected).is(required.getItem()) ? false : this.holdMaterial(selected);
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            int selectedSlot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
            int slot = this.mc.player.getInventory().getItem(selectedSlot).is(required.getItem()) ? selectedSlot : -1;
            if (slot == -1) {
                FindItemResult res = InvUtils.find(stack -> stack.is(required.getItem()), 0, 8);
                slot = res.found() ? res.slot() : -1;
            }

            if (slot == -1 || slot == deep.stagedSlot(this)) {
                slot = deep.reach(this, stack -> stack.is(required.getItem()), 35, 4, true);
            }

            return slot == -1 ? false : this.holdMaterial(slot);
        }
    }

    private boolean holdMaterial(int slot) {
        SwapManager swaps = SwapManager.getInstance();
        if (!swaps.hold(this, slot, 35, BepSettings.silentSwap(), 4)) {
            return false;
        } else {
            this.materialSlot = slot;
            this.ownedMaterial = swaps.isHolding(this);
            return swaps.getServerSlot() == slot;
        }
    }

    private void warnMissing(ItemStack required) {
        if (required != null && !required.isEmpty()) {
            if (this.tick - this.lastMissingWarnTick >= 100L) {
                if (!this.hasItem(required)) {
                    this.info("Missing material: %s", new Object[]{required.getHoverName().getString()});
                    this.lastMissingWarnTick = this.tick;
                }
            }
        }
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof ClientboundOpenSignEditorPacket) {
            if (this.tick - this.lastSignPlaceTick <= 60L) {
                event.cancel();
            }
        }
    }

    private List<BlockPos> scan() {
        this.preview.clear();
        List<BlockPos> out = new ArrayList<>();
        Vec3 eye = this.mc.player.getEyePosition();
        BlockPos origin = BlockPos.containing(eye);
        int r = (int)Math.ceil(this.placementReach()) + 1;
        double reachSq = this.placementReach() * this.placementReach();
        MutableBlockPos pos = new MutableBlockPos();
        Set<Block> ignored = new HashSet<>((Collection<? extends Block>)this.ignoredBlocks.get());

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    pos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (this.inBuildSet(pos)) {
                        BlockState ts = SchematicAccess.getTargetState(pos);
                        if (ts != null && !ts.isAir() && !ignored.contains(ts.getBlock()) && !placedByPartner(ts)) {
                            BlockState ws = this.mc.level.getBlockState(pos);
                            if ((ws.canBeReplaced() || isMergeCandidate(ws, ts))
                                && !PlacementSolver.statesMatch(ts, ws, pos)
                                && !(eye.distanceToSqr(Vec3.atCenterOf(pos)) > reachSq)) {
                                out.add(pos.immutable());
                            }
                        }
                    }
                }
            }
        }

        out.sort(Comparator.comparingDouble(p -> eye.distanceToSqr(Vec3.atCenterOf(p))));
        if ((Boolean)this.render.get()) {
            this.preview.addAll(out);
        }

        return out;
    }

    private boolean inBuildSet(BlockPos pos) {
        if (!SchematicAccess.isWithinRenderLayers(pos)) {
            return false;
        } else if (this.regions == null) {
            return true;
        } else {
            for (PrinterRegion r : this.regions) {
                if (r.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    return true;
                }
            }

            return false;
        }
    }

    private static boolean placedByPartner(BlockState ts) {
        if (ts.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && ts.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return true;
        } else {
            return ts.hasProperty(BlockStateProperties.BED_PART) && ts.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD
                ? true
                : ts.is(Blocks.PISTON_HEAD) || ts.is(Blocks.MOVING_PISTON);
        }
    }

    private static boolean isMergeCandidate(BlockState ws, BlockState ts) {
        if (ws.getBlock() != ts.getBlock()) {
            return false;
        } else if (!ws.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            for (IntegerProperty p : COUNT_PROPERTIES) {
                if (ws.hasProperty(p)) {
                    return (Integer)ts.getValue(p) > (Integer)ws.getValue(p);
                }
            }

            if (PlacementSolver.faceDefinedByPlacement(ts)) {
                boolean missing = false;

                for (Direction d : Direction.values()) {
                    BooleanProperty px = MultifaceBlock.getFaceProperty(d);
                    if (px != null && ws.hasProperty(px) && ts.hasProperty(px)) {
                        boolean have = (Boolean)ws.getValue(px);
                        boolean want = (Boolean)ts.getValue(px);
                        if (have && !want) {
                            return false;
                        }

                        if (!have && want) {
                            missing = true;
                        }
                    }
                }

                return missing;
            } else {
                return false;
            }
        } else {
            return ts.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE && ws.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((Boolean)this.render.get()) {
            for (BlockPos p : this.preview) {
                event.renderer.box(p, (Color)this.sideColor.get(), (Color)this.lineColor.get(), (ShapeMode)this.shapeMode.get(), 0);
            }

            BlockPos pursued = this.target != null ? this.target : (this.walkToChunk ? null : this.walkTarget);
            if (pursued != null) {
                SettingColor tc = (SettingColor)this.targetColor.get();
                this.targetSide.set(tc.r, tc.g, tc.b, ((SettingColor)this.sideColor.get()).a);
                event.renderer.box(pursued, this.targetSide, tc, (ShapeMode)this.shapeMode.get(), 0);
            }
        }
    }

    private static enum Acquire {
        TARGET,
        RETRY,
        NONE;

        private Acquire() {
        }
    }

    public static enum Mode {
        Auto,
        AirPlace,
        Legit;

        private Mode() {
        }
    }

    public static enum OnMove {
        Free,
        Pause,
        Sync;

        private OnMove() {
        }
    }

    private static enum Phase {
        SCAN,
        ALIGN,
        HOLD,
        DELAY;

        private Phase() {
        }
    }
}
