package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.behavior.IPathingBehavior;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.process.IMineProcess;
import baritone.api.schematic.FillSchematic;
import baritone.api.schematic.ISchematic;
import bep.hax.Bep;
import bep.hax.accessor.InputAccessor;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import bep.hax.util.ManagedPlaceMode;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import bep.hax.util.printer.PlacementSolver;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.systems.modules.world.Nuker;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class Miner extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRepair = this.settings.createGroup("Repair");
    private final SettingGroup sgSlots = this.settings.createGroup("Slots");
    private final SettingGroup sgThrowaway = this.settings.createGroup("Throwaway");
    private final SettingGroup sgToolSwap = this.settings.createGroup("Tool Swap");
    private final SettingGroup sgPlacement = this.settings.createGroup("Placement");
    private final Setting<ManagedPlaceMode> placeMode = this.sgPlacement
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("place-mode"))
                        .description(
                            "Legacy: the old placement path with a visible hotbar switch. Support: Grim-safe placement on real faces only. Air: Support plus air placing."
                        ))
                    .defaultValue(ManagedPlaceMode.Support))
                .build()
        );
    private final Setting<Miner.Mode> mode = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("tool-mode"))
                        .description("MENDING: repair the tool by mining XP ores. TOOL_SWAP: swap to fresh tools pulled from the inventory toolbox."))
                    .defaultValue(Miner.Mode.MENDING))
                .build()
        );
    private final Setting<Miner.MainTool> mainTool = this.sgToolSwap
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("main-tool"))
                            .description("Tool type to mine and refill with (e.g. SHOVEL to mine sand). SHEARS for leaves/wool, HOE for anything else."))
                        .defaultValue(Miner.MainTool.PICKAXE))
                    .visible(() -> this.mode.get() == Miner.Mode.TOOL_SWAP))
                .build()
        );
    private final Setting<Integer> toolsPerRefill = this.sgToolSwap
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("tools-per-refill"))
                            .description("How many tools to pull from the inventory toolbox into the hotbar each refill."))
                        .defaultValue(9))
                    .range(1, 9)
                    .sliderRange(1, 9)
                    .visible(() -> this.mode.get() == Miner.Mode.TOOL_SWAP))
                .build()
        );
    private final Setting<Double> replaceThreshold = this.sgToolSwap
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("replace-threshold"))
                        .description("Durability % at or below which a tool is considered spent and swapped out."))
                    .defaultValue(5.0)
                    .range(0.0, 99.0)
                    .sliderRange(0.0, 99.0)
                    .visible(() -> this.mode.get() == Miner.Mode.TOOL_SWAP))
                .build()
        );
    private final Setting<Boolean> disconnectNoTools = this.sgToolSwap
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("disconnect-no-tools"))
                            .description("Disconnect (and disable auto-reconnect) when no usable tools remain. Otherwise just turn the module off."))
                        .defaultValue(false))
                    .visible(() -> this.mode.get() == Miner.Mode.TOOL_SWAP))
                .build()
        );
    private final Setting<List<Block>> targetBlocks = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                        .name("target-blocks"))
                    .description("The blocks to mine."))
                .defaultValue(new Block[]{Blocks.ANCIENT_DEBRIS})
                .build()
        );
    private final Setting<List<Item>> targetItems = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
                        .name("target-items"))
                    .description("The items to collect and fill inventory with."))
                .defaultValue(new Item[]{Items.ANCIENT_DEBRIS})
                .build()
        );
    private final Setting<Integer> actionDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("action-delay"))
                        .description("Delay in ticks between major actions like placing/opening/breaking."))
                    .defaultValue(20))
                .min(0)
                .sliderRange(0, 20)
                .build()
        );
    private final Setting<Integer> minimumPlaceY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("minimum-place-y"))
                        .description("Minimum Y level for placing ender chest and shulkers. Will move to Y+2 above this value."))
                    .defaultValue(-64))
                .min(-64)
                .max(320)
                .sliderRange(-64, 128)
                .build()
        );
    private final Setting<Boolean> disconnectNoShulkers = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("disconnect-no-shulkers"))
                        .description("Disconnect and disable auto-reconnect if no empty shulkers remain in the ender chest."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> silkRecoverEC = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("silk-touch-recover"))
                        .description("Break the ender chest with a Silk Touch pickaxe and pick it back up instead of losing it to obsidian."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<List<Block>> repairBlocks = this.sgRepair
        .add(
            ((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                            .name("repair-blocks"))
                        .description("The blocks to mine for repair (ores that drop exp)."))
                    .defaultValue(new Block[]{Blocks.NETHER_QUARTZ_ORE})
                    .visible(() -> this.mode.get() == Miner.Mode.MENDING))
                .build()
        );
    private final Setting<Double> repairThreshold = this.sgRepair
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("repair-threshold"))
                        .description("The durability percentage at which to start repairing."))
                    .defaultValue(20.0)
                    .range(1.0, 99.0)
                    .sliderRange(1.0, 99.0)
                    .visible(() -> this.mode.get() == Miner.Mode.MENDING))
                .build()
        );
    private final Setting<Double> mineThreshold = this.sgRepair
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("mine-threshold"))
                        .description("The durability percentage at which to resume mining."))
                    .defaultValue(70.0)
                    .range(1.0, 99.0)
                    .sliderRange(1.0, 99.0)
                    .visible(() -> this.mode.get() == Miner.Mode.MENDING))
                .build()
        );
    private final Setting<Integer> toolHotbarSlot = this.sgSlots
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("tool-hotbar-slot"))
                        .description("The hotbar slot for the mining tool (0-8)."))
                    .defaultValue(0))
                .range(0, 8)
                .sliderRange(0, 8)
                .build()
        );
    private final Setting<Integer> shulkerHotbarSlot = this.sgSlots
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("shulker-hotbar-slot"))
                            .description("The hotbar slot for the shulker box (0-8)."))
                        .defaultValue(1))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Integer> enderChestHotbarSlot = this.sgSlots
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("enderchest-hotbar-slot"))
                            .description("Hotbar slot reserved for ender chests (0-8), kept out of the loot area so a stack is never miscounted or dropped."))
                        .defaultValue(2))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Boolean> enableThrowaway = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("enable-throwaway"))
                        .description("Enable the throwaway item feature."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Block> throwawayBlock = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.BlockSetting.Builder)((meteordevelopment.meteorclient.settings.BlockSetting.Builder)((meteordevelopment.meteorclient.settings.BlockSetting.Builder)new meteordevelopment.meteorclient.settings.BlockSetting.Builder()
                            .name("throwaway-block"))
                        .description("The block to use as throwaway item (e.g., cobblestone)."))
                    .defaultValue(Blocks.COBBLESTONE))
                .build()
        );
    private final Setting<List<Block>> throwawayMineBlocks = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                        .name("throwaway-mine-blocks"))
                    .description(
                        "Blocks to mine when refilling throwaway items. Empty = mine the throwaway block itself (e.g. deepslate for cobbled deepslate)."
                    ))
                .build()
        );
    private final Setting<Integer> throwawayHotbarSlot = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("throwaway-hotbar-slot"))
                            .description("The hotbar slot for the throwaway item (0-8)."))
                        .defaultValue(8))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Integer> throwawayStackMinimum = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("throwaway-stack-minimum"))
                        .description("Minimum stack size that triggers refill for throwaway items."))
                    .defaultValue(16))
                .range(1, 64)
                .sliderRange(1, 64)
                .build()
        );
    private final Setting<Integer> throwawayStackGoal = this.sgThrowaway
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("throwaway-stack-goal"))
                        .description("Target stack size to reach when refilling throwaway items."))
                    .defaultValue(64))
                .range(1, 320)
                .sliderRange(1, 320)
                .build()
        );
    private Miner.ModuleState state = Miner.ModuleState.MINING;
    private int timer;
    private BlockPos ecPos;
    private BlockPos shulkerPos;
    private BlockPos originalPos;
    private Direction originalFacing;
    private BlockPos clearFrom;
    private BlockPos clearTo;
    private Miner.ModuleState nextStateAfterClear;
    private BlockPos foundationPos;
    private Miner.ModuleState stateAfterFoundation;
    private boolean foundationFlagsForced;
    private boolean foundationSavedPlace;
    private boolean foundationSavedBreak;
    private int shulkerEnderSlot = -1;
    private boolean foundEmptyShulker;
    private int transferStep = 0;
    private int currentTransferSlot = 27;
    private int backTransferStep = 0;
    private boolean fillingPartialShulker = false;
    private int partialFillAttempts = 0;
    private int dispersionStep = 0;
    private int dropTimer = 0;
    private int dropCurrentSlot = 9;
    private int pickupTimeout = 0;
    private int centeringTimeout = 0;
    private int placementAttempts = 0;
    private int groundFailures = 0;
    private boolean savedAllowSprint;
    private boolean savedAllowBreak;
    private boolean savedAllowPlace;
    private double savedRandomLooking;
    private boolean miningThrowaway = false;
    private Miner.ModuleState stateBeforeThrowaway = Miner.ModuleState.MINING;
    private int throwawayCheckTimer = 0;
    private int startupDelay = 0;
    private boolean needsInit = true;
    private boolean wasNukerActive = false;
    private int currentToolSlot = 0;
    private boolean savedAutoTool;
    private boolean savedAllowInventory;
    private boolean baritoneSettingsSaved;
    private Object sessionPlayer;
    private Object sessionLevel;
    private final MinerInventoryActions inventory = new MinerInventoryActions(this::onInventoryFailure);
    private boolean handlingInventoryFailure;
    private boolean deactivating;
    private int refillMoved = 0;
    private int refillTimer = 0;
    private boolean refillingTools = false;
    private boolean toolboxEmptied;
    private int refillToolStep = 0;
    private int ecToolScanAttempts = 0;
    private int consecutiveToolFlows = 0;
    private int clearAreaTicks = 0;
    private int minYTicks = 0;
    private int foundationTicks = 0;
    private int pathWaitTicks = 0;
    private int repairSampleTimer = 0;
    private int repairLastDamage = -1;
    private int repairNoProgress = 0;
    private boolean savedMineScan;
    private int silkRestoreInvSlot = -1;
    private ItemStack silkOriginalTool = ItemStack.EMPTY;
    private ItemStack silkStagedTool = ItemStack.EMPTY;
    private int silkBreakTicks = 0;
    private boolean silkOnlyBlockSet;
    private int ecPickupTicks = 0;
    private int openRetries = 0;
    private boolean disableAfterBreak = false;
    private static final double PLACE_REACH = 4.5;
    private static final double PLACE_ALIGN_EPS = 3.0;
    private static final int PLACE_ALIGN_TIMEOUT = 40;
    private static final int PLACE_RELEASE_WAIT = 10;
    private static final int PLACE_RELEASE_TICKS = 2;
    private static final int PLACE_STAGE_TICKS = 20;
    private static final int PLACE_RETRY_TICKS = 6;
    private static final int AIR_ROLLBACK_LIMIT = 3;
    private static final int GROUND_RETRY_LIMIT = 5;
    private static final int TRANSFER_PAUSE = 1;
    private int alignTicks = 0;
    private boolean foundationDirect = false;
    private boolean foundationAir = false;
    private int airRollbacks = 0;
    private boolean airDemoted = false;

    public Miner() {
        super(Bep.CATEGORY, "miner", "Uses Baritone to mine selected blocks and stores in shulkers via ender chest.");
    }

    private void dbg(String message, Object... args) {
        if (BepSettings.debug()) {
            this.info(message, args);
        }
    }

    private void dwarn(String message, Object... args) {
        if (BepSettings.debug()) {
            this.warning(message, args);
        }
    }

    private boolean managedPlace() {
        return this.placeMode.get() != ManagedPlaceMode.Legacy;
    }

    private boolean managedSwap() {
        return BepSettings.swapEnabled();
    }

    private boolean deepManaged() {
        return this.managedSwap() && BepSettings.deepSwap();
    }

    private boolean airPlaceAllowed() {
        return this.placeMode.get() == ManagedPlaceMode.Air && !this.airDemoted && BepSettings.allowAirPlace();
    }

    private int managedSlot(int pinned, Predicate<ItemStack> match) {
        if (match.test(this.mc.player.getInventory().getItem(pinned))) {
            return pinned;
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            FindItemResult hotbar = InvUtils.findInHotbar(match);
            if (hotbar.found()) {
                if (hotbar.slot() == deep.stagedSlot(this)) {
                    deep.scheduleRestore(this, 20);
                }

                return hotbar.slot();
            } else {
                return !this.deepManaged() ? -1 : deep.reach(this, match, 35, 20, true);
            }
        }
    }

    private boolean takeSlot(int slot) {
        return SwapManager.getInstance().hold(this, slot, 35, this.managedSwap() && BepSettings.silentSwap(), 2);
    }

    private boolean aimedAt(float yaw, float pitch) {
        RotationUtils rot = RotationUtils.getInstance();
        return !rot.setRotationSilent(this, 35, yaw, pitch, BepSettings.aimTurnSpeed()) ? false : rot.isRotating() && rot.isAlignedFor(this, 3.0);
    }

    private boolean aimedAt(Vec3 point) {
        float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), point);
        return this.aimedAt(aim[0], aim[1]);
    }

    private void dropAim() {
        RotationUtils.getInstance().release(this);
        this.alignTicks = 0;
    }

    private boolean aimTimedOut() {
        return ++this.alignTicks > 40;
    }

    private boolean selfObstructs(BlockPos pos) {
        return this.mc.player.getBoundingBox().deflate(1.0E-7).intersects(new AABB(pos));
    }

    private List<BlockState> chestStates(Direction preferred) {
        List<BlockState> states = new ArrayList<>();
        states.add((BlockState)Blocks.ENDER_CHEST.defaultBlockState().setValue(EnderChestBlock.FACING, preferred));

        for (Direction dir : Plane.HORIZONTAL) {
            if (dir != preferred) {
                states.add((BlockState)Blocks.ENDER_CHEST.defaultBlockState().setValue(EnderChestBlock.FACING, dir));
            }
        }

        return states;
    }

    private boolean placeContainerManaged(BlockPos pos, int slot, List<BlockState> desired) {
        ItemStack stack = this.mc.player.getInventory().getItem(slot);
        PlacementSolver.Solution solution = null;
        BlockState want = null;

        for (BlockState state : desired) {
            solution = PlacementSolver.solve(pos, state, stack, 4.5, true, false);
            if (solution != null) {
                want = state;
                break;
            }
        }

        if (solution == null) {
            return false;
        } else if (!this.aimedAt(solution.yaw(), solution.pitch()) || !GrimUtils.sentAimHitsBlock(solution.hit().getBlockPos())) {
            return false;
        } else if (SwapManager.getInstance().isActionConflictTick()) {
            return false;
        } else if (!this.takeSlot(slot)) {
            return false;
        } else if (!PlacementSolver.confirmSent(solution, pos, want, stack)) {
            return false;
        } else if (!AirPlaceExecutor.silentPlace(solution.hit(), pos, solution.predicted(), solution.hand(), true)) {
            return false;
        } else {
            this.dropAim();
            return true;
        }
    }

    private boolean openContainerManaged(BlockPos pos) {
        SwapManager swap = SwapManager.getInstance();
        DeepSwapManager deep = DeepSwapManager.getInstance();
        if (swap.isHolding(this) || deep.stagedSlot(this) != -1) {
            swap.releaseNow(this);
            deep.restoreNow(this);
            if (this.alignTicks < 10) {
                return false;
            }
        }

        BlockHitResult face = PlacementUtils.getAirPlaceHit(pos, 4.5);
        if (face == null) {
            return false;
        } else {
            BlockHitResult hit = new BlockHitResult(face.getLocation(), face.getDirection(), pos, false);
            if (!this.aimedAt(hit.getLocation()) || !GrimUtils.sentAimHitsBlock(hit.getBlockPos())) {
                return false;
            } else if (swap.isActionConflictTick()) {
                return false;
            } else {
                AirPlaceExecutor.silentPlace(hit, pos, null, InteractionHand.MAIN_HAND, true);
                this.dropAim();
                return true;
            }
        }
    }

    private void noteAirRollback(boolean rolledBack) {
        if (!rolledBack) {
            this.airRollbacks = 0;
        } else if (!this.airDemoted && ++this.airRollbacks >= 3) {
            this.airDemoted = true;
            this.warning("The server rolled back %s air places in a row, placing against real faces only from now on", new Object[]{3});
        }
    }

    public void onActivate() {
        this.resetState();
        MiningInput.getInstance();
        this.airRollbacks = 0;
        this.airDemoted = false;
        this.needsInit = true;
        this.startupDelay = 60;
        this.saveBaritoneSettings();
        this.sessionPlayer = this.mc.player;
        this.sessionLevel = this.mc.level;
        if (this.shulkerHotbarSlot.get() == this.toolHotbarSlot.get()
            || this.enderChestHotbarSlot.get() == this.toolHotbarSlot.get()
            || this.enderChestHotbarSlot.get() == this.shulkerHotbarSlot.get()
            || (Boolean)this.enableThrowaway.get()
                && (
                    this.throwawayHotbarSlot.get() == this.toolHotbarSlot.get()
                        || this.throwawayHotbarSlot.get() == this.shulkerHotbarSlot.get()
                        || this.throwawayHotbarSlot.get() == this.enderChestHotbarSlot.get()
                )) {
            this.error("Hotbar slot settings collide (tool/shulker/enderchest/throwaway must be distinct), disabling.", new Object[0]);
            this.toggle();
        }
    }

    public void onDeactivate() {
        this.deactivating = true;

        try {
            try {
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
            } catch (Exception var5) {
                this.warning("Could not stop Baritone: %s", new Object[]{var5.getMessage()});
            }

            if (this.mc.player != null) {
                ((InputAccessor)this.mc.player.input).setMovementForward(0.0F);
                ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
                this.mc.options.keyUp.setDown(false);
                this.mc.options.keyDown.setDown(false);
                this.mc.options.keyLeft.setDown(false);
                this.mc.options.keyRight.setDown(false);
                this.mc.options.keySprint.setDown(false);
                this.mc.options.keyShift.setDown(false);
                this.mc.options.keyJump.setDown(false);
            }

            this.resetState();
            if (this.mc.player != null && this.mc.gui.screen() instanceof AbstractContainerScreen) {
                this.inventory.close();
            }

            this.inventory.whenIdle(() -> {
                this.restoreSilkSwap();
                this.inventory.whenIdle(this::restoreBaritoneSettings);
            });
        } finally {
            this.deactivating = false;
        }
    }

    private void onInventoryFailure(String message, boolean recoverable) {
        if (this.handlingInventoryFailure || this.deactivating || !this.isActive()) {
            this.error(message, new Object[0]);
        } else if (!recoverable) {
            this.error(message, new Object[0]);
            this.toggle();
        } else {
            this.warning(message, new Object[0]);
            if (this.mc.gui.screen() instanceof AbstractContainerScreen) {
                this.inventory.close();
            }

            this.inventory.whenIdle(this::resumeAfterInventoryFailure);
        }
    }

    private void resumeAfterInventoryFailure() {
        if (!this.deactivating && this.isActive()) {
            boolean outer = this.handlingInventoryFailure;
            this.handlingInventoryFailure = true;

            try {
                if (this.ecPos == null && this.shulkerPos == null) {
                    this.resetState();
                    this.needsInit = true;
                } else {
                    this.timer = (Integer)this.actionDelay.get();
                }
            } finally {
                this.handlingInventoryFailure = outer;
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && Utils.canUpdate()) {
            if (this.sessionPlayer != this.mc.player || this.sessionLevel != this.mc.level) {
                this.resetState();
                this.needsInit = true;
                this.sessionPlayer = this.mc.player;
                this.sessionLevel = this.mc.level;
            }

            if (!this.mc.player.isAlive()) {
                this.resetState();
                this.needsInit = true;
            } else {
                if (this.silkOnlyBlockSet && this.state != Miner.ModuleState.BREAK_EC_SILK) {
                    BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                    if (mine != null) {
                        mine.setSilkTouchOnlyBlock(null);
                    }

                    this.silkOnlyBlockSet = false;
                }

                if (!this.inventory.busy()) {
                    if (this.silkRestoreInvSlot != -1 && this.state != Miner.ModuleState.BREAK_EC_SILK && this.state != Miner.ModuleState.WAIT_EC_PICKUP) {
                        this.restoreSilkSwap();
                        if (this.inventory.busy()) {
                            return;
                        }
                    }

                    if (this.startupDelay > 0) {
                        this.startupDelay--;
                        if (this.startupDelay == 0) {
                            this.dbg("Starting miner...");
                        }
                    } else {
                        if (this.state != Miner.ModuleState.MINING
                            && this.state != Miner.ModuleState.DELAY_RESUME
                            && this.state != Miner.ModuleState.DISPERSION
                            && this.state != Miner.ModuleState.REPAIR_PICKAXE
                            && this.state != Miner.ModuleState.CHECK_THROWAWAY
                            && this.state != Miner.ModuleState.MINING_THROWAWAY
                            && this.state != Miner.ModuleState.REFILL_TOOLS) {
                            boolean needsReset = false;
                            if ((
                                    this.state == Miner.ModuleState.OPEN_EC
                                        || this.state == Miner.ModuleState.OPEN_EC_BACK
                                        || this.state == Miner.ModuleState.PLACE_EC
                                        || this.state == Miner.ModuleState.PREP_BREAK_EC
                                        || this.state == Miner.ModuleState.BREAK_EC_SILK
                                        || this.state == Miner.ModuleState.WAIT_EC_PICKUP
                                )
                                && this.ecPos == null) {
                                this.dwarn("EC position is null in state " + this.state + ", resetting");
                                needsReset = true;
                            }

                            if ((
                                    this.state == Miner.ModuleState.OPEN_SHULKER
                                        || this.state == Miner.ModuleState.PLACE_SHULKER
                                        || this.state == Miner.ModuleState.PREP_BREAK_SHULKER
                                )
                                && this.shulkerPos == null) {
                                this.dwarn("Shulker position is null in state " + this.state + ", resetting");
                                needsReset = true;
                            }

                            if (needsReset) {
                                this.resetState();
                                return;
                            }
                        }

                        if (this.needsInit) {
                            if (this.initializeMining()) {
                                this.needsInit = false;
                            }
                        } else {
                            if ((Boolean)this.enableThrowaway.get()
                                && !this.miningThrowaway
                                && this.mc.gui.screen() == null
                                && (this.state == Miner.ModuleState.MINING || this.state == Miner.ModuleState.REPAIR_PICKAXE)) {
                                this.throwawayCheckTimer++;
                                if (this.throwawayCheckTimer >= 40) {
                                    this.throwawayCheckTimer = 0;
                                    if (this.needsThrowawayRefill()) {
                                        this.stateBeforeThrowaway = this.state;
                                        this.state = Miner.ModuleState.CHECK_THROWAWAY;
                                    }
                                }
                            }

                            int syncId = this.mc.player.containerMenu.containerId;
                            KillAura killAura = (KillAura)Modules.get().get(KillAura.class);
                            boolean combatActive = killAura != null
                                && killAura.isActive()
                                && (killAura.getTarget() != null || killAura.attacking || killAura.swapped);
                            if (this.mc.level.getGameTime() % 100L == 0L) {
                                this.dbg("Current state: " + this.state.name());
                            }

                            if ((this.state == Miner.ModuleState.MINING || this.state == Miner.ModuleState.REPAIR_PICKAXE) && this.mc.gui.screen() == null) {
                                if (this.consolidateEnderChests()) {
                                    return;
                                }

                                if (this.dropTimer > 0) {
                                    this.dropTimer--;
                                    return;
                                }

                                if (this.dropCurrentSlot >= 36) {
                                    this.dropCurrentSlot = 9;
                                }

                                ItemStack stack = this.mc.player.getInventory().getItem(this.dropCurrentSlot);
                                boolean isThrowawayItem = (Boolean)this.enableThrowaway.get()
                                    && stack.getItem() == ((Block)this.throwawayBlock.get()).asItem();
                                if (isThrowawayItem && this.hotbarThrowawayCount() >= (Integer)this.throwawayStackGoal.get()) {
                                    isThrowawayItem = false;
                                }

                                if (!stack.isEmpty()
                                    && !this.isTargetItem(stack)
                                    && !isThrowawayItem
                                    && !this.isProtectedItem(stack)
                                    && (this.mode.get() != Miner.Mode.TOOL_SWAP || !this.isMainToolType(stack))) {
                                    if (!this.inventory.click(syncId, this.getHandlerSlot(this.dropCurrentSlot), 1, ContainerInput.THROW)) {
                                        return;
                                    }

                                    this.dropTimer = 1;
                                    this.dropCurrentSlot++;
                                    return;
                                }

                                this.dropCurrentSlot++;
                            }

                            int reservedToolboxSlots = 0;
                            int targetFreeSpace = 0;
                            boolean anyEmptySlot = false;
                            boolean anyJunkSlot = false;
                            boolean toolSwapMode = this.mode.get() == Miner.Mode.TOOL_SWAP;
                            boolean keepThrowawayReserve = (Boolean)this.enableThrowaway.get()
                                && this.hotbarThrowawayCount() < (Integer)this.throwawayStackGoal.get();

                            for (int i = 9; i < 36; i++) {
                                ItemStack stackx = this.mc.player.getInventory().getItem(i);
                                if (toolSwapMode && this.isMainToolType(stackx)) {
                                    reservedToolboxSlots++;
                                } else if (stackx.isEmpty()) {
                                    anyEmptySlot = true;
                                } else if (this.isTargetItem(stackx)) {
                                    targetFreeSpace += stackx.getMaxStackSize() - stackx.getCount();
                                } else if (keepThrowawayReserve && stackx.getItem() == ((Block)this.throwawayBlock.get()).asItem()) {
                                    reservedToolboxSlots++;
                                } else if (this.isProtectedItem(stackx)) {
                                    reservedToolboxSlots++;
                                } else {
                                    anyJunkSlot = true;
                                }
                            }

                            int managedSlots = 27 - reservedToolboxSlots;
                            boolean isInvFull = managedSlots > 0 && !anyEmptySlot && !anyJunkSlot && targetFreeSpace == 0;
                            if (this.state == Miner.ModuleState.MINING) {
                                if (!combatActive) {
                                    if (!isInvFull
                                        && (anyEmptySlot || targetFreeSpace > 0)
                                        && !InventoryManager.getInstance().isEating()
                                        && this.consolidateHotbarOverflow(syncId)) {
                                        this.dropTimer = 1;
                                    } else {
                                        if (this.mode.get() == Miner.Mode.MENDING) {
                                            ItemStack pick = this.mc.player.getMainHandItem();
                                            if (!pick.isEmpty() && pick.isDamageableItem()) {
                                                double toolPercentage = (double)(pick.getMaxDamage() - pick.getDamageValue()) / pick.getMaxDamage() * 100.0;
                                                if (toolPercentage < (Double)this.repairThreshold.get()) {
                                                    this.dbg("Tool durability low: %.1f%%, starting repair", toolPercentage);
                                                    BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                                    BaritoneAPI.getSettings().mineScanDroppedItems.value = false;
                                                    this.state = Miner.ModuleState.REPAIR_PICKAXE;
                                                    this.repairSampleTimer = 100;
                                                    this.repairLastDamage = -1;
                                                    this.repairNoProgress = 0;
                                                    this.mineRepairBlocks();
                                                    return;
                                                }
                                            }
                                        } else if (!InventoryManager.getInstance().isEating()) {
                                            int cfg = (Integer)this.toolHotbarSlot.get();
                                            if (!this.isUsableTool(this.mc.player.getInventory().getItem(cfg))) {
                                                int src = this.findUsableHotbarToolSlot();
                                                if (src == -1) {
                                                    this.dbg("Hotbar out of usable tools, refilling from toolbox");
                                                    BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                                    this.refillMoved = 0;
                                                    this.refillTimer = 0;
                                                    this.state = Miner.ModuleState.REFILL_TOOLS;
                                                    return;
                                                }

                                                if (!this.swapIntoConfigured(src) || this.inventory.busy()) {
                                                    return;
                                                }

                                                InvUtils.swap(cfg, false);
                                            }
                                        }

                                        if (isInvFull && !InventoryManager.getInstance().isEating()) {
                                            this.dbg("Inventory full of target items, starting shulker storage process");
                                            BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                            Nuker nuker = (Nuker)Modules.get().get(Nuker.class);
                                            this.wasNukerActive = nuker != null && nuker.isActive();
                                            if (this.wasNukerActive) {
                                                nuker.toggle();
                                            }

                                            this.placementAttempts = 0;
                                            this.state = Miner.ModuleState.PREP_PLACE_EC;
                                            this.timer = 0;
                                        } else {
                                            int countEmpty = 0;

                                            for (int ix = 9; ix < 36; ix++) {
                                                ItemStack s = this.mc.player.getInventory().getItem(ix);
                                                if (s.isEmpty()) {
                                                    countEmpty++;
                                                }
                                            }

                                            if (countEmpty > 0 && !InventoryManager.getInstance().isEating()) {
                                                boolean hasCompleteStack = false;

                                                for (int j = 9; j < 36; j++) {
                                                    ItemStack s = this.mc.player.getInventory().getItem(j);
                                                    if (this.isTargetItem(s) && s.getMaxStackSize() > 1 && s.getCount() >= s.getMaxStackSize()) {
                                                        hasCompleteStack = true;
                                                        break;
                                                    }
                                                }

                                                if (hasCompleteStack) {
                                                    BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                                    this.state = Miner.ModuleState.DISPERSION;
                                                    this.timer = 0;
                                                    this.dispersionStep = 0;
                                                    return;
                                                }
                                            }

                                            if (this.isBaritoneNotMining()) {
                                                this.mineTargetBlocks();
                                            }
                                        }
                                    }
                                }
                            } else if (this.state != Miner.ModuleState.REPAIR_PICKAXE) {
                                if (this.state == Miner.ModuleState.REFILL_TOOLS) {
                                    this.handleRefillTools();
                                } else if (this.timer > 0) {
                                    this.timer--;
                                } else {
                                    if (!this.isWaitState(this.state)) {
                                        BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                    }

                                    switch (this.state) {
                                        case PREP_PLACE_EC:
                                            this.handlePrepPlaceEC();
                                            break;
                                        case CENTER_FOR_EC:
                                            this.handleCenterForEC();
                                            break;
                                        case PLACE_EC:
                                            this.handlePlaceEC();
                                            break;
                                        case OPEN_EC:
                                            this.handleOpenEC();
                                            break;
                                        case TRANSFER_EC:
                                            this.handleTransferEC();
                                            break;
                                        case ROTATE_FOR_SHULKER:
                                            this.handleRotateForShulker();
                                            break;
                                        case PREP_PLACE_SHULKER:
                                            this.handlePrepPlaceShulker();
                                            break;
                                        case CENTER_FOR_SHULKER:
                                            this.handleCenterForShulker();
                                            break;
                                        case PLACE_SHULKER:
                                            this.handlePlaceShulker();
                                            break;
                                        case OPEN_SHULKER:
                                            this.handleOpenShulker();
                                            break;
                                        case TRANSFER_SHULKER:
                                            this.handleTransferShulker();
                                            break;
                                        case DELAY_AFTER_FILL:
                                            this.state = Miner.ModuleState.PREP_BREAK_SHULKER;
                                            break;
                                        case PREP_BREAK_SHULKER:
                                            this.handlePrepBreakShulker();
                                            break;
                                        case DELAY_AFTER_BREAK_SHULKER:
                                            this.state = Miner.ModuleState.PATH_TO_SHULKER_POSITION;
                                            break;
                                        case PATH_TO_SHULKER_POSITION:
                                            this.handlePathToShulker();
                                            break;
                                        case WAIT_PATH_TO_SHULKER:
                                            this.handleWaitPathToShulker();
                                            break;
                                        case WAIT_AT_SHULKER_POSITION:
                                            this.handleWaitAtShulker();
                                            break;
                                        case CHECK_SHULKER_PICKUP:
                                            this.handleCheckShulkerPickup();
                                            break;
                                        case MOVE_SHULKER_TO_HOTBAR:
                                            this.handleMoveShulkerToHotbar(syncId);
                                            break;
                                        case PATH_TO_EC_POSITION:
                                            this.handlePathToEC();
                                            break;
                                        case WAIT_PATH_TO_EC:
                                            this.handleWaitPathToEC();
                                            break;
                                        case ROTATE_BACK:
                                            this.handleRotateBack();
                                            break;
                                        case OPEN_EC_BACK:
                                            this.handleOpenECBack();
                                            break;
                                        case TRANSFER_EC_BACK:
                                            this.handleTransferECBack();
                                            break;
                                        case FILL_PARTIAL_SHULKER:
                                            this.handleFillPartialShulker();
                                            break;
                                        case PREP_BREAK_EC:
                                            this.handlePrepBreakEC();
                                            break;
                                        case BREAK_EC_SILK:
                                            this.handleBreakEcSilk();
                                            break;
                                        case WAIT_EC_PICKUP:
                                            this.handleWaitEcPickup();
                                            break;
                                        case DELAY_RESUME:
                                            this.handleDelayResume();
                                        case REPAIR_PICKAXE:
                                        default:
                                            break;
                                        case CLEAR_AREA:
                                            this.handleClearArea();
                                            break;
                                        case WAIT_CLEAR_AREA:
                                            this.handleWaitClearArea();
                                            break;
                                        case DISPERSION:
                                            this.handleDispersion(syncId);
                                            break;
                                        case MINING_THROWAWAY:
                                            this.handleMiningThrowaway();
                                            break;
                                        case CHECK_THROWAWAY:
                                            this.handleCheckThrowaway();
                                            break;
                                        case THROW_SLOT_ITEM:
                                            this.handleThrowSlotItem();
                                            break;
                                        case MOVE_TO_MIN_Y:
                                            this.handleMoveToMinY();
                                            break;
                                        case WAIT_MIN_Y:
                                            this.handleWaitMinY();
                                            break;
                                        case PLACE_FOUNDATION:
                                            this.handlePlaceFoundation();
                                            break;
                                        case WAIT_FOUNDATION:
                                            this.handleWaitFoundation();
                                    }
                                }
                            } else if (!combatActive) {
                                int cfg = (Integer)this.toolHotbarSlot.get();
                                if (!InventoryManager.getInstance().isEating()
                                    && ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != cfg) {
                                    InvUtils.swap(cfg, false);
                                }

                                ItemStack pick = this.mc.player.getInventory().getItem(cfg);
                                if (!pick.isEmpty() && pick.isDamageableItem()) {
                                    double toolPercentage = (double)(pick.getMaxDamage() - pick.getDamageValue()) / pick.getMaxDamage() * 100.0;
                                    if (toolPercentage > (Double)this.mineThreshold.get()) {
                                        this.dbg("Tool repaired to %.1f%%, resuming mining", toolPercentage);
                                        BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                                        BaritoneAPI.getSettings().mineScanDroppedItems.value = true;
                                        this.repairNoProgress = 0;
                                        this.state = Miner.ModuleState.MINING;
                                        this.mineTargetBlocks();
                                    } else {
                                        if (this.repairSampleTimer > 0) {
                                            this.repairSampleTimer--;
                                        } else {
                                            this.repairSampleTimer = 100;
                                            int dmg = pick.getDamageValue();
                                            if (this.repairLastDamage >= 0 && dmg >= this.repairLastDamage) {
                                                this.repairNoProgress++;
                                            } else {
                                                this.repairNoProgress = 0;
                                            }

                                            this.repairLastDamage = dmg;
                                            if (this.repairNoProgress >= 6) {
                                                this.error("Repair not progressing (no Mending or no XP ore reachable?), disabling.", new Object[0]);
                                                this.toggle();
                                                return;
                                            }
                                        }

                                        if (this.isBaritoneNotMining()) {
                                            this.mineRepairBlocks();
                                        }
                                    }
                                } else {
                                    this.error("Repair tool missing in slot %s, disabling.", new Object[]{cfg});
                                    this.toggle();
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean initializeMining() {
        try {
            this.saveBaritoneSettings();
            BaritoneAPI.getSettings().autoTool.value = false;
            BaritoneAPI.getSettings().allowInventory.value = false;
            if (this.mode.get() == Miner.Mode.TOOL_SWAP) {
                int cfg = (Integer)this.toolHotbarSlot.get();
                if (!this.isUsableTool(this.mc.player.getInventory().getItem(cfg))) {
                    int src = this.findUsableHotbarToolSlot();
                    if (src != -1 && (!this.swapIntoConfigured(src) || this.inventory.busy())) {
                        return false;
                    }
                }

                this.currentToolSlot = cfg;
                InvUtils.swap(cfg, false);
            } else {
                this.currentToolSlot = (Integer)this.toolHotbarSlot.get();
                InvUtils.swap((Integer)this.toolHotbarSlot.get(), false);
            }

            BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().mine(((List<Block>)this.targetBlocks.get()).toArray(new Block[0]));
            BaritoneAPI.getSettings().mineScanDroppedItems.value = true;
            return true;
        } catch (Exception var3) {
            this.error("Failed to initialize mining: %s", new Object[]{var3.getMessage()});
            this.toggle();
            return false;
        }
    }

    private TagKey<Item> toolTag() {
        return switch ((Miner.MainTool)this.mainTool.get()) {
            case SHOVEL -> ItemTags.SHOVELS;
            case AXE -> ItemTags.AXES;
            case HOE -> ItemTags.HOES;
            default -> ItemTags.PICKAXES;
        };
    }

    private boolean isMainToolType(ItemStack s) {
        if (s.isEmpty()) {
            return false;
        } else {
            return this.mainTool.get() == Miner.MainTool.SHEARS ? s.getItem() == Items.SHEARS : s.is(this.toolTag());
        }
    }

    private int toolTier(ItemStack s) {
        String n = s.getItem().toString().toLowerCase();
        if (n.contains("netherite")) {
            return 5;
        } else if (n.contains("diamond")) {
            return 4;
        } else if (n.contains("iron")) {
            return 3;
        } else if (n.contains("copper")) {
            return 2;
        } else {
            return n.contains("stone") ? 1 : 0;
        }
    }

    private boolean isUsableTool(ItemStack s) {
        if (!s.isEmpty() && this.isMainToolType(s) && s.isDamageableItem()) {
            double pct = (double)(s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage() * 100.0;
            return pct > (Double)this.replaceThreshold.get();
        } else {
            return false;
        }
    }

    private boolean isTargetItem(ItemStack s) {
        if (s.isEmpty()) {
            return false;
        } else {
            Item item = s.getItem();
            if (((List)this.targetItems.get()).contains(item)) {
                return true;
            } else {
                for (Block b : (List<Block>)(Object)this.targetBlocks.get()) {
                    if (b.asItem() == item) {
                        return true;
                    }
                }

                return false;
            }
        }
    }

    private boolean isReservedSlot(int slot) {
        if (slot == (Integer)this.shulkerHotbarSlot.get()) {
            return true;
        } else {
            return slot == this.enderChestHotbarSlot.get() ? true : (Boolean)this.enableThrowaway.get() && slot == (Integer)this.throwawayHotbarSlot.get();
        }
    }

    private boolean consolidateEnderChests() {
        int ecSlot = (Integer)this.enderChestHotbarSlot.get();
        ItemStack ecStack = this.mc.player.getInventory().getItem(ecSlot);
        if (ecStack.getItem() == Items.ENDER_CHEST && ecStack.getCount() >= ecStack.getMaxStackSize()) {
            return false;
        } else {
            for (int i = 0; i < 36; i++) {
                if (i != ecSlot) {
                    ItemStack source = this.mc.player.getInventory().getItem(i);
                    if (source.getItem() == Items.ENDER_CHEST
                        && (ecStack.getItem() != Items.ENDER_CHEST || ItemStack.isSameItemSameComponents(source, ecStack))) {
                        this.inventory.move(this.mc.player.containerMenu.containerId, this.getHandlerSlot(i), this.getHandlerSlot(ecSlot));
                        return true;
                    }
                }
            }

            return false;
        }
    }

    private boolean consolidateHotbarOverflow(int syncId) {
        int toolSlot = (Integer)this.toolHotbarSlot.get();
        int hotbarThrowaway = this.enableThrowaway.get() ? this.hotbarThrowawayCount() : 0;

        for (int i = 0; i < 9; i++) {
            if (i != toolSlot && i != this.currentToolSlot && (!(Boolean)this.enableThrowaway.get() || i != (Integer)this.throwawayHotbarSlot.get())) {
                ItemStack s = this.mc.player.getInventory().getItem(i);
                if (!s.isEmpty()
                    && this.isTargetItem(s)
                    && (
                        !(Boolean)this.enableThrowaway.get()
                            || s.getItem() != ((Block)this.throwawayBlock.get()).asItem()
                            || hotbarThrowaway - s.getCount() >= (Integer)this.throwawayStackGoal.get()
                    )
                    && this.mainCanTake(s)) {
                    this.inventory.click(syncId, this.getHandlerSlot(i), 0, ContainerInput.QUICK_MOVE);
                    return true;
                }
            }
        }

        return false;
    }

    private boolean mainCanTake(ItemStack stack) {
        for (int i = 9; i < 36; i++) {
            ItemStack s = this.mc.player.getInventory().getItem(i);
            if (s.isEmpty()) {
                return true;
            }

            if (s.getCount() < s.getMaxStackSize() && ItemStack.isSameItemSameComponents(s, stack)) {
                return true;
            }
        }

        return false;
    }

    private int findBestUsableSlot(int from, int to, boolean skipReserved) {
        int best = -1;
        int bestTier = -1;
        int bestDura = -1;

        for (int i = from; i <= to; i++) {
            if (!skipReserved || !this.isReservedSlot(i)) {
                ItemStack s = this.mc.player.getInventory().getItem(i);
                if (this.isUsableTool(s)) {
                    int tier = this.toolTier(s);
                    int dura = s.getMaxDamage() - s.getDamageValue();
                    if (tier > bestTier || tier == bestTier && dura > bestDura) {
                        best = i;
                        bestTier = tier;
                        bestDura = dura;
                    }
                }
            }
        }

        return best;
    }

    private int findUsableHotbarToolSlot() {
        return this.findBestUsableSlot(0, 8, true);
    }

    private int findUsableToolboxSlot() {
        return this.findBestUsableSlot(9, 35, false);
    }

    private int findFreeToolHotbarSlot() {
        for (int i = 0; i <= 8; i++) {
            if (!this.isReservedSlot(i)) {
                ItemStack s = this.mc.player.getInventory().getItem(i);
                if (s.isEmpty()) {
                    return i;
                }

                if (this.isMainToolType(s) && !this.isUsableTool(s)) {
                    return i;
                }
            }
        }

        return -1;
    }

    private boolean swapIntoConfigured(int src) {
        int cfg = (Integer)this.toolHotbarSlot.get();
        if (src != cfg && !this.inventory.click(this.mc.player.containerMenu.containerId, this.getHandlerSlot(src), cfg, ContainerInput.SWAP)) {
            return false;
        } else {
            this.currentToolSlot = cfg;
            return true;
        }
    }

    private int shulkerMenuSlot(int invSlot) {
        return invSlot < 9 ? 54 + invSlot : invSlot + 18;
    }

    private int findBrokenMainToolPlayerSlot() {
        for (int i = 0; i < 36; i++) {
            if (!this.isReservedSlot(i)) {
                ItemStack s = this.mc.player.getInventory().getItem(i);
                if (this.isMainToolType(s) && !this.isUsableTool(s)) {
                    return i;
                }
            }
        }

        return -1;
    }

    private int findFreeNonReservedPlayerSlot() {
        for (int i = 9; i < 36; i++) {
            if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                return i;
            }
        }

        for (int ix = 0; ix <= 8; ix++) {
            if (!this.isReservedSlot(ix) && this.mc.player.getInventory().getItem(ix).isEmpty()) {
                return ix;
            }
        }

        return -1;
    }

    private boolean shulkerHasUsableTool(ItemStack shulkerStack) {
        ItemContainerContents container = (ItemContainerContents)shulkerStack.get(DataComponents.CONTAINER);
        return container == null ? false : container.nonEmptyItemCopyStream().anyMatch(this::isUsableTool);
    }

    private void outOfTools() {
        if ((Boolean)this.disconnectNoTools.get()) {
            this.error("Miner: out of usable tools\u2014disconnecting.", new Object[0]);
            this.toggle();
            bep.hax.util.Utils.disableAutoReconnect();
            if (this.mc.getConnection() != null) {
                this.mc.getConnection().getConnection().disconnect(Component.literal(Lang.tr("[BepHax Miner] Out of usable tools")));
            }
        } else {
            this.dwarn("Miner: out of usable tools\u2014disabling.");
            this.toggle();
        }
    }

    private int selectToolForBreaking() {
        if (this.mode.get() != Miner.Mode.TOOL_SWAP) {
            return (Integer)this.toolHotbarSlot.get();
        } else {
            int cfg = (Integer)this.toolHotbarSlot.get();
            if (!this.isUsableTool(this.mc.player.getInventory().getItem(cfg))) {
                int src = this.findUsableHotbarToolSlot();
                if (src == -1) {
                    src = this.findUsableToolboxSlot();
                }

                if (src != -1 && (!this.swapIntoConfigured(src) || this.inventory.busy())) {
                    return -1;
                }
            }

            this.currentToolSlot = cfg;
            return cfg;
        }
    }

    private void handleRefillTools() {
        if (this.refillTimer > 0) {
            this.refillTimer--;
        } else {
            if (this.refillMoved < (Integer)this.toolsPerRefill.get()) {
                int invSlot = this.findUsableToolboxSlot();
                int hotbarSlot = this.findFreeToolHotbarSlot();
                if (invSlot != -1 && hotbarSlot != -1) {
                    if (!this.inventory.click(this.mc.player.containerMenu.containerId, this.getHandlerSlot(invSlot), hotbarSlot, ContainerInput.SWAP)) {
                        return;
                    }

                    this.refillMoved++;
                    this.refillTimer = BepSettings.containerClickDelay();
                    return;
                }
            }

            int slot = this.findUsableHotbarToolSlot();
            if (slot == -1) {
                int invSlot = this.findUsableToolboxSlot();
                if (invSlot != -1) {
                    if (!this.swapIntoConfigured(invSlot) || this.inventory.busy()) {
                        return;
                    }

                    slot = this.findUsableHotbarToolSlot();
                }
            }

            if (slot == -1) {
                this.consecutiveToolFlows++;
                if (this.consecutiveToolFlows > 3) {
                    this.consecutiveToolFlows = 0;
                    this.outOfTools();
                } else {
                    this.dbg("No usable tools in inventory, retrieving tool shulker from ender chest");
                    BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                    Nuker nuker = (Nuker)Modules.get().get(Nuker.class);
                    this.wasNukerActive = nuker != null && nuker.isActive();
                    if (this.wasNukerActive) {
                        nuker.toggle();
                    }

                    this.refillingTools = true;
                    this.toolboxEmptied = false;
                    this.refillToolStep = 0;
                    this.ecToolScanAttempts = 0;
                    this.currentTransferSlot = 0;
                    this.transferStep = 0;
                    this.placementAttempts = 0;
                    this.state = Miner.ModuleState.PREP_PLACE_EC;
                    this.timer = 0;
                }
            } else if (this.swapIntoConfigured(slot) && !this.inventory.busy()) {
                InvUtils.swap((Integer)this.toolHotbarSlot.get(), false);
                BaritoneAPI.getSettings().mineScanDroppedItems.value = true;
                this.consecutiveToolFlows = 0;
                this.state = Miner.ModuleState.MINING;
                this.mineTargetBlocks();
            }
        }
    }

    private void resetState() {
        this.groundFailures = 0;
        this.inventory.cancel();
        MiningInput.getInstance().release(this);
        if (this.silkOnlyBlockSet) {
            BepMine mine = (BepMine)Modules.get().get(BepMine.class);
            if (mine != null) {
                mine.setSilkTouchOnlyBlock(null);
            }

            this.silkOnlyBlockSet = false;
        }

        try {
            this.restoreFoundationFlags();
        } catch (Exception var3) {
        }

        try {
            this.restoreSilkSwap();
        } catch (Exception var2) {
        }

        this.state = Miner.ModuleState.MINING;
        this.timer = 0;
        this.ecPos = null;
        this.shulkerPos = null;
        this.originalPos = null;
        this.originalFacing = null;
        this.clearFrom = null;
        this.clearTo = null;
        this.nextStateAfterClear = null;
        this.foundationPos = null;
        this.stateAfterFoundation = null;
        this.shulkerEnderSlot = -1;
        this.foundEmptyShulker = false;
        this.transferStep = 0;
        this.currentTransferSlot = 27;
        this.backTransferStep = 0;
        this.fillingPartialShulker = false;
        this.partialFillAttempts = 0;
        this.dispersionStep = 0;
        this.dropTimer = 0;
        this.dropCurrentSlot = 9;
        this.pickupTimeout = 0;
        this.centeringTimeout = 0;
        this.placementAttempts = 0;
        this.miningThrowaway = false;
        this.stateBeforeThrowaway = Miner.ModuleState.MINING;
        this.throwawayCheckTimer = 0;
        this.wasNukerActive = false;
        this.currentToolSlot = (Integer)this.toolHotbarSlot.get();
        this.refillMoved = 0;
        this.refillTimer = 0;
        this.refillingTools = false;
        this.toolboxEmptied = false;
        this.refillToolStep = 0;
        this.ecToolScanAttempts = 0;
        this.consecutiveToolFlows = 0;
        this.clearAreaTicks = 0;
        this.minYTicks = 0;
        this.foundationTicks = 0;
        this.pathWaitTicks = 0;
        this.repairSampleTimer = 0;
        this.repairLastDamage = -1;
        this.repairNoProgress = 0;
        this.silkBreakTicks = 0;
        this.ecPickupTicks = 0;
        this.openRetries = 0;
        this.disableAfterBreak = false;
        this.foundationDirect = false;
        this.foundationAir = false;
        this.dropAim();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
    }

    private void handleDispersion(int syncId) {
        if (this.mc.gui.screen() == null) {
            this.mc.gui.setScreen(new InventoryScreen(this.mc.player));
            this.timer = (Integer)this.actionDelay.get();
        } else if (this.mc.gui.screen() instanceof InventoryScreen) {
            if (this.dispersionStep == 0) {
                int countEmpty = 0;

                for (int i = 9; i < 36; i++) {
                    ItemStack s = this.mc.player.getInventory().getItem(i);
                    if (s.isEmpty()) {
                        countEmpty++;
                    }
                }

                int targetSlot = -1;
                int maxCount = 0;

                for (int j = 9; j < 36; j++) {
                    ItemStack s = this.mc.player.getInventory().getItem(j);
                    if (this.isTargetItem(s) && s.getCount() > maxCount) {
                        maxCount = s.getCount();
                        targetSlot = j;
                    }
                }

                int toDistribute = Math.min(countEmpty, maxCount - 1);
                if (targetSlot != -1 && toDistribute > 0) {
                    if (!this.inventory.disperse(syncId, targetSlot, toDistribute)) {
                        return;
                    }

                    this.dispersionStep = 1;
                } else {
                    this.inventory.close();
                    this.state = Miner.ModuleState.MINING;
                    this.mineTargetBlocks();
                }
            } else {
                this.inventory.close();
                this.state = Miner.ModuleState.MINING;
                this.mineTargetBlocks();
                this.dispersionStep = 0;
            }
        }
    }

    private void handleDelayResume() {
        if (this.disableAfterBreak) {
            this.disableAfterBreak = false;
            this.error("No empty shulkers left in the ender chest, disabling.", new Object[0]);
            this.toggle();
        } else {
            this.refillingTools = false;
            this.toolboxEmptied = false;
            this.transferStep = 0;
            this.currentTransferSlot = 27;
            this.backTransferStep = 0;
            int toolSlot = this.selectToolForBreaking();
            if (toolSlot != -1) {
                InvUtils.swap(toolSlot, false);
                if (this.wasNukerActive) {
                    Nuker nuker = (Nuker)Modules.get().get(Nuker.class);
                    if (nuker != null && !nuker.isActive()) {
                        nuker.toggle();
                    }

                    this.wasNukerActive = false;
                }

                this.state = Miner.ModuleState.MINING;
                this.mineTargetBlocks();
            }
        }
    }

    private void handlePathToShulker() {
        BlockPos targetPos = this.shulkerPos;
        ItemEntity targetEntity = null;
        AABB searchBox = new AABB(this.shulkerPos).inflate(16.0);

        for (ItemEntity itemEntity : this.mc.level.getEntitiesOfClass(ItemEntity.class, searchBox, Entity::isAlive)) {
            ItemStack stack = itemEntity.getItem();
            if (this.isFilledShulker(stack)) {
                targetEntity = itemEntity;
                break;
            }
        }

        if (targetEntity != null) {
            int ex = (int)Math.floor(targetEntity.getX());
            int ey = (int)Math.floor(targetEntity.getY());
            int ez = (int)Math.floor(targetEntity.getZ());
            targetPos = new BlockPos(ex, ey, ez);
        }

        BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(new GoalNear(targetPos, 0));
        this.state = Miner.ModuleState.WAIT_PATH_TO_SHULKER;
        this.pathWaitTicks = 0;
    }

    private void handleWaitPathToShulker() {
        if (!BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing()) {
            this.state = Miner.ModuleState.WAIT_AT_SHULKER_POSITION;
            this.timer = 60;
        } else {
            if (++this.pathWaitTicks > 600) {
                this.dwarn("Path to shulker timed out, proceeding to pickup check");
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                this.state = Miner.ModuleState.WAIT_AT_SHULKER_POSITION;
                this.timer = 60;
            }
        }
    }

    private void handleWaitAtShulker() {
        this.state = Miner.ModuleState.CHECK_SHULKER_PICKUP;
        this.pickupTimeout = 0;
        this.timer = 0;
    }

    private void handleCheckShulkerPickup() {
        if (InvUtils.find(this::isFilledShulker).found()) {
            try {
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
            } catch (Exception var3) {
            }

            this.state = Miner.ModuleState.MOVE_SHULKER_TO_HOTBAR;
            this.timer = 0;
        } else {
            ItemEntity item = this.findDroppedShulkerItem();
            if (item != null) {
                this.reserveShulkerLandingSlot();
                if (this.inventory.busy()) {
                    return;
                }

                IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                if (baritone.getPathingBehavior().isPathing()) {
                    this.pickupTimeout = 0;
                } else {
                    baritone.getCustomGoalProcess().setGoalAndPath(new GoalNear(item.blockPosition(), 0));
                    this.pickupTimeout++;
                }
            } else {
                this.pickupTimeout++;
            }

            if (this.pickupTimeout > 60) {
                this.error("Timeout waiting for shulker pickup, disabling.", new Object[0]);
                this.toggle();
            } else {
                this.timer = 2;
            }
        }
    }

    private boolean isFilledShulker(ItemStack stack) {
        if (!stack.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
            return false;
        } else {
            ItemContainerContents c = (ItemContainerContents)stack.get(DataComponents.CONTAINER);
            return this.refillingTools && this.toolboxEmptied || c != null && c.nonEmptyItemCopyStream().findAny().isPresent();
        }
    }

    private ItemEntity findDroppedShulkerItem() {
        AABB box = new AABB(this.mc.player.blockPosition()).inflate(16.0);
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;

        for (ItemEntity e : this.mc.level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive)) {
            if (this.isFilledShulker(e.getItem())) {
                double d = e.distanceToSqr(this.mc.player);
                if (d < bestDist) {
                    bestDist = d;
                    best = e;
                }
            }
        }

        return best;
    }

    private void reserveShulkerLandingSlot() {
        int reserve = (Integer)this.shulkerHotbarSlot.get();
        ItemStack inSlot = this.mc.player.getInventory().getItem(reserve);
        if (!inSlot.isEmpty() && !inSlot.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
            for (int i = 9; i < 36; i++) {
                if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                    this.inventory.move(this.mc.player.containerMenu.containerId, this.getHandlerSlot(reserve), this.getHandlerSlot(i));
                    return;
                }
            }
        }
    }

    private void handleMoveShulkerToHotbar(int syncId) {
        if (this.mc.gui.screen() == null) {
            this.mc.gui.setScreen(new InventoryScreen(this.mc.player));
            this.timer = (Integer)this.actionDelay.get();
        } else if (this.mc.gui.screen() instanceof InventoryScreen) {
            int fullShulSlot = InvUtils.find(this::isFilledShulker).slot();
            if (fullShulSlot == -1) {
                this.inventory.close();
                this.state = Miner.ModuleState.PATH_TO_EC_POSITION;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                int targetInvSlot = (Integer)this.shulkerHotbarSlot.get();
                if (fullShulSlot == targetInvSlot) {
                    this.inventory.close();
                    this.state = Miner.ModuleState.PATH_TO_EC_POSITION;
                    this.timer = (Integer)this.actionDelay.get();
                } else {
                    int handlerFull = this.getHandlerSlot(fullShulSlot);
                    int handlerTarget = this.getHandlerSlot(targetInvSlot);
                    if (this.inventory.move(syncId, handlerFull, handlerTarget)) {
                        this.inventory.close();
                        this.state = Miner.ModuleState.PATH_TO_EC_POSITION;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            }
        }
    }

    private void handlePathToEC() {
        BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(new GoalNear(this.originalPos, 1));
        this.state = Miner.ModuleState.WAIT_PATH_TO_EC;
        this.pathWaitTicks = 0;
    }

    private void handleWaitPathToEC() {
        if (!BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing()) {
            this.state = Miner.ModuleState.ROTATE_BACK;
            this.timer = 0;
        } else {
            if (++this.pathWaitTicks > 600) {
                this.dwarn("Path to ender chest timed out, proceeding");
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                this.state = Miner.ModuleState.ROTATE_BACK;
                this.timer = 0;
            }
        }
    }

    private void handleRotateBack() {
        this.mc.player.setYRot(this.mc.player.getYRot() - 90.0F);
        ((InputAccessor)this.mc.player.input).setMovementForward(0.0F);
        ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
        this.state = Miner.ModuleState.OPEN_EC_BACK;
        this.timer = (Integer)this.actionDelay.get();
    }

    private void handlePrepPlaceEC() {
        this.originalFacing = this.mc.player.getDirection();
        this.originalPos = this.mc.player.blockPosition();
        int safeY = (Integer)this.minimumPlaceY.get() + 2;
        if (this.originalPos.getY() < safeY) {
            this.dbg("Below safe Y level (" + this.originalPos.getY() + "), moving up to Y=" + safeY);
            this.state = Miner.ModuleState.MOVE_TO_MIN_Y;
            this.timer = 0;
        } else {
            this.ecPos = this.originalPos.relative(this.originalFacing, 1);
            int eChestSlot = InvUtils.find(new Item[]{Items.ENDER_CHEST}).slot();
            if (eChestSlot == -1) {
                this.error("No ender chest found in inventory, disabling.", new Object[0]);
                this.toggle();
            } else if (this.mc.level.getBlockState(this.ecPos).getBlock() == Blocks.ENDER_CHEST) {
                this.dbg("Ender chest already placed, opening it");
                this.state = Miner.ModuleState.OPEN_EC;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                BlockPos abovePos = this.ecPos.above();
                boolean posReplaceable = this.mc.level.getBlockState(this.ecPos).isAir() || this.mc.level.getBlockState(this.ecPos).canBeReplaced();
                boolean aboveReplaceable = this.mc.level.getBlockState(abovePos).isAir() || this.mc.level.getBlockState(abovePos).canBeReplaced();
                if (posReplaceable && aboveReplaceable) {
                    this.state = Miner.ModuleState.CENTER_FOR_EC;
                    this.timer = 0;
                    this.centeringTimeout = 0;
                } else {
                    this.dbg("Clearing area for ender chest placement");
                    this.nextStateAfterClear = Miner.ModuleState.CENTER_FOR_EC;
                    this.clearFrom = this.ecPos;
                    this.clearTo = abovePos;
                    this.state = Miner.ModuleState.CLEAR_AREA;
                    this.timer = 0;
                }
            }
        }
    }

    private void handlePlaceEC() {
        if (this.ecPos == null) {
            this.dwarn("Ender chest position is null, resetting state");
            this.resetState();
        } else if (this.managedPlace()) {
            this.placeECManaged();
        } else if (this.placementAttempts >= 10) {
            this.error("Failed to place enderchest after 10 attempts, resuming mining", new Object[0]);
            this.placementAttempts = 0;
            this.state = Miner.ModuleState.DELAY_RESUME;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            int eChestSlot = (Integer)this.enderChestHotbarSlot.get();
            if (this.mc.player.getInventory().getItem(eChestSlot).getItem() != Items.ENDER_CHEST && this.consolidateEnderChests()) {
                if (this.aimTimedOut()) {
                    this.placementAttempts++;
                    this.dropAim();
                }
            } else if (this.mc.player.getInventory().getItem(eChestSlot).getItem() != Items.ENDER_CHEST) {
                this.error("No ender chest available in hotbar slot %s", new Object[]{eChestSlot});
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.DELAY_RESUME;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                BlockPos groundPos = this.ecPos.below();
                if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                    if ((Boolean)this.enableThrowaway.get()) {
                        this.dbg("No solid ground for ender chest, placing foundation with Baritone");
                        this.foundationPos = groundPos;
                        this.stateAfterFoundation = Miner.ModuleState.PLACE_EC;
                        this.state = Miner.ModuleState.PLACE_FOUNDATION;
                        this.timer = 0;
                    } else {
                        this.error("No solid ground and throwaway blocks disabled, cannot place ender chest", new Object[0]);
                        this.state = Miner.ModuleState.DELAY_RESUME;
                        this.timer = (Integer)this.actionDelay.get();
                        this.groundRetriesExhausted();
                    }
                } else {
                    InvUtils.swap(eChestSlot, false);
                    Vec3 groundCenter = Vec3.atLowerCornerOf(groundPos).add(0.5, 0.5, 0.5);
                    Vec3 eyePos = this.mc.player.getEyePosition();
                    Vec3 lookVec = groundCenter.subtract(eyePos);
                    double deltaX = lookVec.x;
                    double deltaY = lookVec.y;
                    double deltaZ = lookVec.z;
                    double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                    float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                    float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                    if (!this.aimedAt(targetYaw, targetPitch)) {
                        if (this.aimTimedOut()) {
                            this.placementAttempts++;
                            this.dropAim();
                        }
                    } else {
                        BlockHitResult placeHit = new BlockHitResult(
                            Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5), Direction.UP, groundPos, false
                        );
                        this.placementAttempts++;
                        this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, placeHit);
                        this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        this.state = Miner.ModuleState.OPEN_EC;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            }
        }
    }

    private void placeECManaged() {
        if (this.placementAttempts >= 10) {
            this.error("Failed to place enderchest after 10 attempts, resuming mining", new Object[0]);
            this.placementAttempts = 0;
            this.dropAim();
            this.state = Miner.ModuleState.DELAY_RESUME;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            int slot = this.managedSlot((Integer)this.enderChestHotbarSlot.get(), stack -> stack.getItem() == Items.ENDER_CHEST);
            if (slot == -1) {
                if (!this.deepManaged() && this.consolidateEnderChests()) {
                    if (this.aimTimedOut()) {
                        this.placementAttempts++;
                    }
                } else if (!InvUtils.find(new Item[]{Items.ENDER_CHEST}).found() || this.aimTimedOut()) {
                    this.error("No ender chest available in hotbar slot %s", new Object[]{this.enderChestHotbarSlot.get()});
                    this.placementAttempts = 0;
                    this.dropAim();
                    this.state = Miner.ModuleState.DELAY_RESUME;
                    this.timer = (Integer)this.actionDelay.get();
                }
            } else {
                BlockPos groundPos = this.ecPos.below();
                if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                    this.dropAim();
                    if ((Boolean)this.enableThrowaway.get()) {
                        this.dbg("No solid ground for ender chest, placing foundation");
                        this.foundationPos = groundPos;
                        this.stateAfterFoundation = Miner.ModuleState.PLACE_EC;
                        this.state = Miner.ModuleState.PLACE_FOUNDATION;
                        this.timer = 0;
                    } else {
                        this.error("No solid ground and throwaway blocks disabled, cannot place ender chest", new Object[0]);
                        this.state = Miner.ModuleState.DELAY_RESUME;
                        this.timer = (Integer)this.actionDelay.get();
                        this.groundRetriesExhausted();
                    }
                } else {
                    Direction facing = this.originalFacing != null ? this.originalFacing : this.mc.player.getDirection();
                    if (!this.placeContainerManaged(this.ecPos, slot, this.chestStates(facing.getOpposite()))) {
                        if (this.aimTimedOut()) {
                            this.dwarn("Ender chest placement did not go out, retrying");
                            this.placementAttempts++;
                            this.dropAim();
                        }
                    } else {
                        this.placementAttempts++;
                        this.state = Miner.ModuleState.OPEN_EC;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            }
        }
    }

    private void handleOpenEC() {
        if (this.ecPos == null) {
            this.dwarn("Ender chest position is null, resetting state");
            this.resetState();
        } else if (this.mc.level.getBlockState(this.ecPos).getBlock() != Blocks.ENDER_CHEST) {
            if (this.placementAttempts > 5) {
                this.error("Enderchest not found at expected position after placement", new Object[0]);
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.DELAY_RESUME;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                this.state = Miner.ModuleState.PREP_PLACE_EC;
                this.timer = 0;
            }
        } else {
            this.placementAttempts = 0;
            this.groundFailures = 0;
            if (this.managedPlace()) {
                if (!this.openContainerManaged(this.ecPos)) {
                    if (this.aimTimedOut()) {
                        this.dropAim();
                        if (++this.openRetries > 10) {
                            this.error("Could not open the ender chest, aborting storage cycle.", new Object[0]);
                            this.openRetries = 0;
                            this.state = Miner.ModuleState.DELAY_RESUME;
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    }
                } else {
                    this.state = Miner.ModuleState.TRANSFER_EC;
                    this.timer = (Integer)this.actionDelay.get();
                }
            } else {
                Vec3 ecCenter = Vec3.atCenterOf(this.ecPos);
                Vec3 eyePos = this.mc.player.getEyePosition();
                Vec3 rotationVec = ecCenter.subtract(eyePos);
                double deltaX = rotationVec.x;
                double deltaY = rotationVec.y;
                double deltaZ = rotationVec.z;
                double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                if (!this.aimedAt(targetYaw, targetPitch)) {
                    if (this.aimTimedOut()) {
                        this.dropAim();
                        if (++this.openRetries > 10) {
                            this.warning("Could not aim at the container; ending this storage attempt.", new Object[0]);
                            this.openRetries = 0;
                            this.state = Miner.ModuleState.DELAY_RESUME;
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    }
                } else {
                    BlockHitResult openHit = new BlockHitResult(ecCenter, this.originalFacing.getOpposite(), this.ecPos, false);
                    this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, openHit);
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    this.state = Miner.ModuleState.TRANSFER_EC;
                    this.timer = (Integer)this.actionDelay.get();
                }
            }
        }
    }

    private void handleTransferEC() {
        if (this.mc.gui.screen() instanceof AbstractContainerScreen) {
            if (!(this.mc.player.containerMenu instanceof ChestMenu handler) || handler.getRowCount() != 3) {
                this.inventory.close();
                this.state = Miner.ModuleState.OPEN_EC;
                this.timer = 0;
                return;
            }

            this.openRetries = 0;
            int syncIdEc = this.mc.player.containerMenu.containerId;
            if (this.transferStep == 0) {
                this.foundEmptyShulker = false;

                for (int slot = 0; slot <= 26; slot++) {
                    ItemStack stack = this.mc.player.containerMenu.getSlot(slot).getItem();
                    if (stack.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
                        if (this.refillingTools) {
                            if (this.shulkerHasUsableTool(stack)) {
                                this.shulkerEnderSlot = slot;
                                this.foundEmptyShulker = true;
                                this.dbg("Found tool shulker in enderchest slot " + slot);
                                break;
                            }
                        } else {
                            ItemContainerContents container = (ItemContainerContents)stack.get(DataComponents.CONTAINER);
                            if (container == null || !container.nonEmptyItemCopyStream().findAny().isPresent()) {
                                this.shulkerEnderSlot = slot;
                                this.foundEmptyShulker = true;
                                this.dbg("Found empty shulker in enderchest slot " + slot);
                                break;
                            }
                        }
                    }
                }

                if (!this.foundEmptyShulker) {
                    if (this.refillingTools) {
                        this.ecToolScanAttempts++;
                        if (this.ecToolScanAttempts < 4) {
                            this.dbg("Tool shulker not detected yet (attempt " + this.ecToolScanAttempts + "), re-checking ender chest");
                            this.inventory.close();
                            this.state = Miner.ModuleState.OPEN_EC;
                            this.transferStep = 0;
                            this.timer = (Integer)this.actionDelay.get();
                            return;
                        }

                        this.dwarn("No tool shulker with usable tools in ender chest after " + this.ecToolScanAttempts + " checks.");
                        this.inventory.close();
                        this.outOfTools();
                        return;
                    }

                    if ((Boolean)this.disconnectNoShulkers.get()) {
                        this.error("No empty shulker in ender chest\u2014disconnecting.", new Object[0]);
                        this.inventory.close();
                        this.toggle();
                        bep.hax.util.Utils.disableAutoReconnect();
                        if (this.mc.getConnection() != null) {
                            this.mc.getConnection().getConnection().disconnect(Component.literal(Lang.tr("[BepHax Miner] No empty shulkers left")));
                        }

                        return;
                    }

                    this.error("No empty shulker in ender chest\u2014cleaning up, then disabling.", new Object[0]);
                    this.disableAfterBreak = true;
                    this.inventory.close();
                    this.state = Miner.ModuleState.PREP_BREAK_EC;
                    return;
                }

                if (!this.inventory.click(syncIdEc, this.shulkerEnderSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                    return;
                }

                this.timer = 2;
                this.transferStep = 1;
            } else if (this.transferStep == 1) {
                ItemStack hotbarStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                if (!hotbarStack.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
                    this.dwarn("Shulker swap failed, retrying...");
                    this.transferStep = 0;
                    this.timer = (Integer)this.actionDelay.get();
                    return;
                }

                this.inventory.close();
                this.state = Miner.ModuleState.ROTATE_FOR_SHULKER;
                this.transferStep = 0;
                this.partialFillAttempts = 0;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else {
            if (++this.openRetries > 10) {
                this.error("Could not open the ender chest, aborting storage cycle.", new Object[0]);
                this.openRetries = 0;
                this.state = Miner.ModuleState.DELAY_RESUME;
                this.timer = (Integer)this.actionDelay.get();
                return;
            }

            this.state = Miner.ModuleState.OPEN_EC;
            this.timer = 0;
        }
    }

    private void handleRotateForShulker() {
        this.mc.player.setYRot(this.mc.player.getYRot() + 90.0F);
        ((InputAccessor)this.mc.player.input).setMovementForward(0.0F);
        ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
        this.state = Miner.ModuleState.PREP_PLACE_SHULKER;
        this.timer = (Integer)this.actionDelay.get();
    }

    private void handlePrepPlaceShulker() {
        Direction shulkerDir = this.mc.player.getDirection();
        this.shulkerPos = this.originalPos.relative(shulkerDir, 1);
        if (this.managedPlace() && this.selfObstructs(this.shulkerPos)) {
            for (Direction dir : Plane.HORIZONTAL) {
                BlockPos alt = this.originalPos.relative(dir);
                BlockPos altGround = alt.below();
                if (!alt.equals(this.ecPos) && !this.selfObstructs(alt)) {
                    boolean altReplaceable = this.mc.level.getBlockState(alt).isAir() || this.mc.level.getBlockState(alt).canBeReplaced();
                    boolean altAboveReplaceable = this.mc.level.getBlockState(alt.above()).isAir()
                        || this.mc.level.getBlockState(alt.above()).canBeReplaced();
                    if (altReplaceable && altAboveReplaceable && this.mc.level.getBlockState(altGround).isRedstoneConductor(this.mc.level, altGround)) {
                        this.dbg("Shulker spot overlaps the player, using the %s side", dir.getName());
                        this.shulkerPos = alt;
                        break;
                    }
                }
            }
        }

        Block blockAtPos = this.mc.level.getBlockState(this.shulkerPos).getBlock();
        if (blockAtPos instanceof ShulkerBoxBlock) {
            this.dbg("Shulker box already placed, opening it");
            this.state = Miner.ModuleState.OPEN_SHULKER;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            BlockPos abovePos = this.shulkerPos.above();
            boolean posReplaceable = this.mc.level.getBlockState(this.shulkerPos).isAir()
                || this.mc.level.getBlockState(this.shulkerPos).canBeReplaced();
            boolean aboveReplaceable = this.mc.level.getBlockState(abovePos).isAir() || this.mc.level.getBlockState(abovePos).canBeReplaced();
            if (posReplaceable && aboveReplaceable) {
                this.state = Miner.ModuleState.CENTER_FOR_SHULKER;
                this.timer = 0;
            } else {
                this.dbg("Clearing area for shulker placement");
                this.nextStateAfterClear = Miner.ModuleState.CENTER_FOR_SHULKER;
                this.clearFrom = this.shulkerPos;
                this.clearTo = abovePos;
                this.state = Miner.ModuleState.CLEAR_AREA;
                this.timer = 0;
            }
        }
    }

    private void handlePlaceShulker() {
        if (this.shulkerPos == null) {
            this.dwarn("Shulker position is null, resetting state");
            this.resetState();
        } else {
            Block blockAtPos = this.mc.level.getBlockState(this.shulkerPos).getBlock();
            if (blockAtPos instanceof ShulkerBoxBlock) {
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.OPEN_SHULKER;
                this.timer = (Integer)this.actionDelay.get();
            } else if (this.managedPlace()) {
                this.placeShulkerManaged();
            } else if (this.placementAttempts >= 10) {
                this.error("Failed to place shulker after 10 attempts, going back to enderchest", new Object[0]);
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.ROTATE_BACK;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                ItemStack shulkerStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                if (!shulkerStack.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
                    this.error("No shulker box found in designated slot", new Object[0]);
                    this.placementAttempts = 0;
                    this.state = Miner.ModuleState.ROTATE_BACK;
                    this.timer = (Integer)this.actionDelay.get();
                } else {
                    BlockPos groundPos = this.shulkerPos.below();
                    if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                        if ((Boolean)this.enableThrowaway.get()) {
                            this.dbg("No solid ground for shulker, placing foundation with Baritone");
                            this.foundationPos = groundPos;
                            this.stateAfterFoundation = Miner.ModuleState.PLACE_SHULKER;
                            this.state = Miner.ModuleState.PLACE_FOUNDATION;
                            this.timer = 0;
                        } else {
                            this.error("No solid ground and throwaway blocks disabled, cannot place shulker", new Object[0]);
                            this.state = Miner.ModuleState.ROTATE_BACK;
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    } else {
                        InvUtils.swap((Integer)this.shulkerHotbarSlot.get(), false);
                        Vec3 groundCenter = Vec3.atLowerCornerOf(groundPos).add(0.5, 0.5, 0.5);
                        Vec3 eyePos = this.mc.player.getEyePosition();
                        Vec3 lookVec = groundCenter.subtract(eyePos);
                        double deltaX = lookVec.x;
                        double deltaY = lookVec.y;
                        double deltaZ = lookVec.z;
                        double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                        float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                        float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                        if (!this.aimedAt(targetYaw, targetPitch)) {
                            if (this.aimTimedOut()) {
                                this.placementAttempts++;
                                this.dropAim();
                            }
                        } else {
                            BlockHitResult placeHit = new BlockHitResult(
                                Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5), Direction.UP, groundPos, false
                            );
                            this.placementAttempts++;
                            this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, placeHit);
                            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    }
                }
            }
        }
    }

    private void placeShulkerManaged() {
        if (this.placementAttempts >= 10) {
            this.error("Failed to place shulker after 10 attempts, going back to enderchest", new Object[0]);
            this.placementAttempts = 0;
            this.dropAim();
            this.state = Miner.ModuleState.ROTATE_BACK;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            Predicate<ItemStack> isShulker = stack -> stack.is(h -> h.is(ItemTags.SHULKER_BOXES));
            int slot = this.managedSlot((Integer)this.shulkerHotbarSlot.get(), isShulker);
            if (slot != -1 || !this.deepManaged() || !InvUtils.find(isShulker).found() || this.aimTimedOut()) {
                if (slot != -1 && this.mc.player.getInventory().getItem(slot).getItem() instanceof BlockItem shulkerItem) {
                    BlockPos var6 = this.shulkerPos.below();
                    if (!this.mc.level.getBlockState(var6).isRedstoneConductor(this.mc.level, var6)) {
                        this.dropAim();
                        if ((Boolean)this.enableThrowaway.get()) {
                            this.dbg("No solid ground for shulker, placing foundation");
                            this.foundationPos = var6;
                            this.stateAfterFoundation = Miner.ModuleState.PLACE_SHULKER;
                            this.state = Miner.ModuleState.PLACE_FOUNDATION;
                            this.timer = 0;
                        } else {
                            this.error("No solid ground and throwaway blocks disabled, cannot place shulker", new Object[0]);
                            this.state = Miner.ModuleState.ROTATE_BACK;
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    } else {
                        BlockState desired = (BlockState)shulkerItem.getBlock().defaultBlockState().setValue(ShulkerBoxBlock.FACING, Direction.UP);
                        if (!this.placeContainerManaged(this.shulkerPos, slot, List.of(desired))) {
                            if (this.aimTimedOut()) {
                                this.dwarn("Shulker placement did not go out, retrying");
                                this.placementAttempts++;
                                this.dropAim();
                            }
                        } else {
                            this.placementAttempts++;
                            this.timer = (Integer)this.actionDelay.get();
                        }
                    }
                } else {
                    this.error("No shulker box found in designated slot", new Object[0]);
                    this.placementAttempts = 0;
                    this.dropAim();
                    this.state = Miner.ModuleState.ROTATE_BACK;
                    this.timer = (Integer)this.actionDelay.get();
                }
            }
        }
    }

    private void handleOpenShulker() {
        if (this.shulkerPos == null) {
            this.dwarn("Shulker position is null, resetting state");
            this.resetState();
        } else {
            Block blockAtPos = this.mc.level.getBlockState(this.shulkerPos).getBlock();
            boolean isShulkerBox = blockAtPos instanceof ShulkerBoxBlock;
            if (!isShulkerBox) {
                this.error("Shulker box not found at expected position after placement", new Object[0]);
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.ROTATE_BACK;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                this.placementAttempts = 0;
                if (this.managedPlace()) {
                    if (!this.openContainerManaged(this.shulkerPos)) {
                        if (this.aimTimedOut()) {
                            this.dropAim();
                            if (++this.openRetries > 10) {
                                this.error("Could not open the shulker box, aborting storage cycle.", new Object[0]);
                                this.openRetries = 0;
                                this.state = Miner.ModuleState.ROTATE_BACK;
                                this.timer = (Integer)this.actionDelay.get();
                            }
                        }
                    } else {
                        this.state = Miner.ModuleState.TRANSFER_SHULKER;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                } else {
                    Vec3 shulkerCenter = Vec3.atCenterOf(this.shulkerPos);
                    Vec3 eyePos = this.mc.player.getEyePosition();
                    Vec3 rotationVec = shulkerCenter.subtract(eyePos);
                    double deltaX = rotationVec.x;
                    double deltaY = rotationVec.y;
                    double deltaZ = rotationVec.z;
                    double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                    float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                    float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                    Direction shulkerDir = this.mc.player.getDirection();
                    if (!this.aimedAt(targetYaw, targetPitch)) {
                        if (this.aimTimedOut()) {
                            this.dropAim();
                            if (++this.openRetries > 10) {
                                this.warning("Could not aim at the container; ending this storage attempt.", new Object[0]);
                                this.openRetries = 0;
                                this.state = Miner.ModuleState.ROTATE_BACK;
                                this.timer = (Integer)this.actionDelay.get();
                            }
                        }
                    } else {
                        BlockHitResult shulOpenHit = new BlockHitResult(shulkerCenter, shulkerDir.getOpposite(), this.shulkerPos, false);
                        this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, shulOpenHit);
                        this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        this.state = Miner.ModuleState.TRANSFER_SHULKER;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            }
        }
    }

    private void handleTransferShulker() {
        if (this.mc.gui.screen() instanceof AbstractContainerScreen) {
            if (!(this.mc.player.containerMenu instanceof ShulkerBoxMenu)) {
                this.inventory.close();
                this.state = Miner.ModuleState.OPEN_SHULKER;
                this.timer = 0;
                return;
            }

            this.openRetries = 0;
            int shulSyncId = this.mc.player.containerMenu.containerId;
            if (this.refillingTools) {
                if (this.refillToolStep == 0) {
                    if (this.currentTransferSlot < 27) {
                        int shulkerSlot = this.currentTransferSlot;
                        ItemStack stack = this.mc.player.containerMenu.getSlot(shulkerSlot).getItem();
                        if (this.isUsableTool(stack)) {
                            int brokenInv = this.findBrokenMainToolPlayerSlot();
                            if (brokenInv != -1) {
                                int brokenMenuSlot = this.shulkerMenuSlot(brokenInv);
                                if (!this.inventory.move(shulSyncId, shulkerSlot, brokenMenuSlot)) {
                                    return;
                                }

                                this.timer = BepSettings.containerClickDelay();
                            } else {
                                int dest = this.findFreeNonReservedPlayerSlot();
                                if (dest != -1) {
                                    int destMenuSlot = this.shulkerMenuSlot(dest);
                                    if (!this.inventory.move(shulSyncId, shulkerSlot, destMenuSlot)) {
                                        return;
                                    }

                                    this.timer = BepSettings.containerClickDelay();
                                } else {
                                    this.timer = 0;
                                }
                            }
                        } else {
                            this.timer = 0;
                        }

                        this.currentTransferSlot++;
                    } else {
                        this.refillToolStep = 1;
                        this.currentTransferSlot = 27;
                        this.timer = 0;
                    }
                } else if (this.currentTransferSlot < 63) {
                    int slot = this.currentTransferSlot;
                    ItemStack stack = this.mc.player.containerMenu.getSlot(slot).getItem();
                    boolean reserved = slot >= 54 && this.isReservedSlot(slot - 54);
                    if (!reserved && this.isMainToolType(stack) && !this.isUsableTool(stack)) {
                        if (!this.inventory.click(shulSyncId, slot, 0, ContainerInput.QUICK_MOVE)) {
                            return;
                        }

                        this.timer = BepSettings.containerClickDelay();
                    } else {
                        this.timer = 0;
                    }

                    this.currentTransferSlot++;
                } else {
                    this.toolboxEmptied = true;

                    for (int i = 0; i < 27; i++) {
                        if (!this.mc.player.containerMenu.getSlot(i).getItem().isEmpty()) {
                            this.toolboxEmptied = false;
                            break;
                        }
                    }

                    this.inventory.close();
                    this.state = Miner.ModuleState.DELAY_AFTER_FILL;
                    this.currentTransferSlot = 27;
                    this.refillToolStep = 0;
                    this.timer = (Integer)this.actionDelay.get();
                }

                return;
            }

            int endSlot = 54;
            if (this.fillingPartialShulker) {
                if (this.currentTransferSlot < endSlot) {
                    ItemStack stack = this.mc.player.containerMenu.getSlot(this.currentTransferSlot).getItem();
                    if (this.isTargetItem(stack)) {
                        if (!this.inventory.click(shulSyncId, this.currentTransferSlot, 0, ContainerInput.QUICK_MOVE)) {
                            return;
                        }

                        this.timer = 1;
                    } else {
                        this.timer = 0;
                    }

                    this.currentTransferSlot++;
                } else {
                    this.inventory.close();
                    this.state = Miner.ModuleState.PREP_BREAK_SHULKER;
                    this.currentTransferSlot = 27;
                    this.fillingPartialShulker = false;
                    this.timer = (Integer)this.actionDelay.get();
                }
            } else if (this.currentTransferSlot < endSlot) {
                ItemStack stack = this.mc.player.containerMenu.getSlot(this.currentTransferSlot).getItem();
                if (this.isTargetItem(stack)) {
                    if (!this.inventory.click(shulSyncId, this.currentTransferSlot, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    this.timer = 1;
                } else {
                    this.timer = 0;
                }

                this.currentTransferSlot++;
            } else {
                this.inventory.close();
                this.state = Miner.ModuleState.DELAY_AFTER_FILL;
                this.currentTransferSlot = 27;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else {
            if (++this.openRetries > 10) {
                this.error("Could not open the shulker box, aborting storage cycle.", new Object[0]);
                this.openRetries = 0;
                this.state = Miner.ModuleState.ROTATE_BACK;
                this.timer = (Integer)this.actionDelay.get();
                return;
            }

            this.state = Miner.ModuleState.OPEN_SHULKER;
            this.timer = 0;
        }
    }

    private void handlePrepBreakShulker() {
        if (this.shulkerPos == null) {
            this.dwarn("Shulker position is null, resetting state");
            this.resetState();
        } else {
            Block blockAtPos = this.mc.level.getBlockState(this.shulkerPos).getBlock();
            if (this.mc.level.getBlockState(this.shulkerPos).isAir()) {
                if (this.fillingPartialShulker) {
                    this.state = Miner.ModuleState.CHECK_SHULKER_PICKUP;
                    this.fillingPartialShulker = false;
                } else {
                    this.state = Miner.ModuleState.DELAY_AFTER_BREAK_SHULKER;
                }

                this.timer = 5;
            } else if (blockAtPos instanceof ShulkerBoxBlock) {
                int toolSlot = this.selectToolForBreaking();
                if (toolSlot == -1) {
                    return;
                }

                InvUtils.swap(toolSlot, false);
                if (this.fillingPartialShulker) {
                    this.nextStateAfterClear = Miner.ModuleState.CHECK_SHULKER_PICKUP;
                    this.fillingPartialShulker = false;
                } else {
                    this.nextStateAfterClear = Miner.ModuleState.DELAY_AFTER_BREAK_SHULKER;
                }

                this.clearFrom = this.shulkerPos;
                this.clearTo = this.shulkerPos;
                this.state = Miner.ModuleState.CLEAR_AREA;
                this.timer = 0;
            } else {
                if (this.fillingPartialShulker) {
                    this.nextStateAfterClear = Miner.ModuleState.CHECK_SHULKER_PICKUP;
                    this.fillingPartialShulker = false;
                } else {
                    this.nextStateAfterClear = Miner.ModuleState.DELAY_AFTER_BREAK_SHULKER;
                }

                this.clearFrom = this.shulkerPos;
                this.clearTo = this.shulkerPos;
                this.state = Miner.ModuleState.CLEAR_AREA;
                this.timer = 0;
            }
        }
    }

    private void handleOpenECBack() {
        if (this.ecPos == null) {
            this.dwarn("Ender chest position is null, resetting state");
            this.resetState();
        } else if (this.mc.level.getBlockState(this.ecPos).getBlock() != Blocks.ENDER_CHEST) {
            this.state = Miner.ModuleState.PREP_PLACE_EC;
            this.timer = 0;
        } else if (this.managedPlace()) {
            if (!this.openContainerManaged(this.ecPos)) {
                if (this.aimTimedOut()) {
                    this.dropAim();
                    if (++this.openRetries > 10) {
                        this.error("Could not reopen the ender chest, keeping the shulker in inventory.", new Object[0]);
                        this.openRetries = 0;
                        this.state = Miner.ModuleState.PREP_BREAK_EC;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            } else {
                this.state = Miner.ModuleState.TRANSFER_EC_BACK;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else {
            Vec3 ecCenter = Vec3.atCenterOf(this.ecPos);
            Vec3 eyePos = this.mc.player.getEyePosition();
            Vec3 rotationVec = ecCenter.subtract(eyePos);
            double deltaX = rotationVec.x;
            double deltaY = rotationVec.y;
            double deltaZ = rotationVec.z;
            double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
            float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
            float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
            Direction facing = this.originalFacing != null ? this.originalFacing : Direction.NORTH;
            if (!this.aimedAt(targetYaw, targetPitch)) {
                if (this.aimTimedOut()) {
                    this.dropAim();
                    if (++this.openRetries > 10) {
                        this.warning("Could not aim at the container; ending this storage attempt.", new Object[0]);
                        this.openRetries = 0;
                        this.state = Miner.ModuleState.PREP_BREAK_EC;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                }
            } else {
                BlockHitResult backOpenHit = new BlockHitResult(ecCenter, facing.getOpposite(), this.ecPos, false);
                this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, backOpenHit);
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                this.state = Miner.ModuleState.TRANSFER_EC_BACK;
                this.timer = (Integer)this.actionDelay.get();
            }
        }
    }

    private void handleTransferECBack() {
        if (this.mc.gui.screen() instanceof AbstractContainerScreen) {
            if (!(this.mc.player.containerMenu instanceof ChestMenu handler) || handler.getRowCount() != 3) {
                this.inventory.close();
                this.state = Miner.ModuleState.OPEN_EC_BACK;
                this.timer = 0;
                return;
            }

            this.openRetries = 0;
            int backSyncId = this.mc.player.containerMenu.containerId;
            if (this.backTransferStep == 0) {
                ItemStack hotbarShulker = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                if (hotbarShulker.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
                    if (this.refillingTools) {
                        this.dbg("Putting tool shulker back in enderchest slot " + this.shulkerEnderSlot);
                        if (!this.inventory.click(backSyncId, this.shulkerEnderSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                            return;
                        }

                        this.timer = 2;
                        this.backTransferStep = 1;
                        return;
                    }

                    ItemContainerContents container = (ItemContainerContents)hotbarShulker.get(DataComponents.CONTAINER);
                    if (container != null && container.nonEmptyItemCopyStream().findAny().isPresent()) {
                        long occupiedSlots = container.nonEmptyItemCopyStream().count();
                        if (occupiedSlots >= 27L) {
                            this.dbg("Putting full shulker back in enderchest slot " + this.shulkerEnderSlot);
                            if (!this.inventory.click(backSyncId, this.shulkerEnderSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                                return;
                            }

                            this.timer = 2;
                            this.backTransferStep = 1;
                        } else if (this.countInventoryTargetItems() > 0 && this.partialFillAttempts < 3) {
                            this.partialFillAttempts++;
                            this.dbg("Shulker not full (" + occupiedSlots + "/27), filling with target items from inventory");
                            this.inventory.close();
                            this.state = Miner.ModuleState.FILL_PARTIAL_SHULKER;
                            this.backTransferStep = 0;
                            this.fillingPartialShulker = true;
                            this.currentTransferSlot = 27;
                            this.timer = (Integer)this.actionDelay.get();
                        } else {
                            this.dbg("Storing partial shulker (" + occupiedSlots + "/27) back in enderchest slot " + this.shulkerEnderSlot);
                            if (!this.inventory.click(backSyncId, this.shulkerEnderSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                                return;
                            }

                            this.timer = 2;
                            this.backTransferStep = 1;
                        }
                    } else {
                        this.dwarn("Shulker is empty, placing it back anyway");
                        if (!this.inventory.click(backSyncId, this.shulkerEnderSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                            return;
                        }

                        this.timer = 2;
                        this.backTransferStep = 1;
                    }
                } else {
                    this.dwarn("No shulker found in hotbar slot to put back");
                    this.inventory.close();
                    this.state = Miner.ModuleState.PREP_BREAK_EC;
                    this.backTransferStep = 0;
                    this.timer = (Integer)this.actionDelay.get();
                }
            } else if (this.backTransferStep == 1) {
                this.inventory.close();
                this.state = Miner.ModuleState.PREP_BREAK_EC;
                this.backTransferStep = 0;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else {
            if (++this.openRetries > 10) {
                this.error("Could not reopen the ender chest, keeping the shulker in inventory.", new Object[0]);
                this.openRetries = 0;
                this.state = Miner.ModuleState.PREP_BREAK_EC;
                this.timer = (Integer)this.actionDelay.get();
                return;
            }

            this.state = Miner.ModuleState.OPEN_EC_BACK;
            this.timer = 0;
        }
    }

    private int countInventoryTargetItems() {
        int count = 0;

        for (int i = 9; i < 36; i++) {
            ItemStack s = this.mc.player.getInventory().getItem(i);
            if (this.isTargetItem(s)) {
                count += s.getCount();
            }
        }

        return count;
    }

    private void handleFillPartialShulker() {
        if (this.shulkerPos != null) {
            BlockPos groundPos = this.shulkerPos.below();
            if (this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                if (this.mc.level.getBlockState(this.shulkerPos).isAir()) {
                    this.placementAttempts = 0;
                    this.state = Miner.ModuleState.PLACE_SHULKER;
                    this.timer = 0;
                } else {
                    this.nextStateAfterClear = Miner.ModuleState.FILL_PARTIAL_SHULKER;
                    this.clearFrom = this.shulkerPos;
                    this.clearTo = this.shulkerPos;
                    this.state = Miner.ModuleState.CLEAR_AREA;
                    this.timer = 0;
                }

                return;
            }
        }

        BlockPos fillPos = null;

        for (Direction dir : Direction.values()) {
            if (dir != Direction.UP && dir != Direction.DOWN) {
                BlockPos testPos = this.mc.player.blockPosition().offset(dir.getUnitVec3i());
                if (this.mc.level.getBlockState(testPos).isAir()) {
                    BlockPos groundPos = testPos.below();
                    if (this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                        fillPos = testPos;
                        break;
                    }

                    if (fillPos == null) {
                        fillPos = testPos;
                    }
                }
            }
        }

        if (fillPos == null) {
            fillPos = this.mc.player.blockPosition().relative(this.mc.player.getDirection());
        }

        ItemStack shulkerStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
        if (!shulkerStack.is(h -> h.is(ItemTags.SHULKER_BOXES))) {
            this.dwarn("No shulker in hotbar slot to fill");
            this.state = Miner.ModuleState.OPEN_EC_BACK;
            this.timer = (Integer)this.actionDelay.get();
        } else if (!this.mc.level.getBlockState(fillPos).isAir()) {
            this.shulkerPos = fillPos;
            this.nextStateAfterClear = Miner.ModuleState.FILL_PARTIAL_SHULKER;
            this.clearFrom = fillPos;
            this.clearTo = fillPos;
            this.state = Miner.ModuleState.CLEAR_AREA;
            this.timer = 0;
        } else {
            BlockPos groundPosx = fillPos.below();
            if (!this.mc.level.getBlockState(groundPosx).isRedstoneConductor(this.mc.level, groundPosx)) {
                if ((Boolean)this.enableThrowaway.get()) {
                    this.shulkerPos = fillPos;
                    if (this.managedPlace()) {
                        this.foundationPos = groundPosx;
                        this.stateAfterFoundation = Miner.ModuleState.FILL_PARTIAL_SHULKER;
                        this.state = Miner.ModuleState.PLACE_FOUNDATION;
                        this.timer = 0;
                    } else {
                        this.dbg("Using Baritone to place foundation for partial shulker");
                        BaritoneAPI.getProvider().getPrimaryBaritone().getBuilderProcess().clearArea(groundPosx, groundPosx);
                        InvUtils.swap((Integer)this.throwawayHotbarSlot.get(), false);
                        BlockHitResult placeHit = new BlockHitResult(
                            Vec3.atCenterOf(groundPosx.below()).add(0.0, 0.5, 0.0),
                            Direction.UP,
                            groundPosx.below(),
                            false
                        );
                        this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, placeHit);
                        this.timer = (Integer)this.actionDelay.get() * 2;
                    }
                } else {
                    this.dwarn("No throwaway blocks enabled, cannot place shulker without foundation");
                    this.state = Miner.ModuleState.OPEN_EC_BACK;
                    this.timer = (Integer)this.actionDelay.get();
                }
            } else {
                this.shulkerPos = fillPos;
                this.placementAttempts = 0;
                this.state = Miner.ModuleState.PLACE_SHULKER;
                this.timer = 0;
            }
        }
    }

    private void handlePrepBreakEC() {
        if (this.ecPos == null) {
            this.dwarn("Ender chest position is null, resetting state");
            this.resetState();
        } else if (this.mc.level.getBlockState(this.ecPos).isAir()) {
            this.state = Miner.ModuleState.DELAY_RESUME;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            if ((Boolean)this.silkRecoverEC.get() && this.mc.level.getBlockState(this.ecPos).getBlock() == Blocks.ENDER_CHEST) {
                int silk = this.findSilkPickaxeSlot();
                if (silk != -1) {
                    if (silk < 9) {
                        InvUtils.swap(silk, false);
                    } else {
                        if (!this.inventory
                            .click(
                                this.mc.player.containerMenu.containerId, this.getHandlerSlot(silk), (Integer)this.toolHotbarSlot.get(), ContainerInput.SWAP
                            )) {
                            return;
                        }

                        this.silkRestoreInvSlot = silk;
                        this.silkOriginalTool = this.mc.player.getInventory().getItem((Integer)this.toolHotbarSlot.get()).copy();
                        this.silkStagedTool = this.mc.player.getInventory().getItem(silk).copy();
                        InvUtils.swap((Integer)this.toolHotbarSlot.get(), false);
                    }

                    this.dbg("Breaking ender chest with Silk Touch to recover it");
                    this.state = Miner.ModuleState.BREAK_EC_SILK;
                    this.silkBreakTicks = 0;
                    this.timer = 2;
                    return;
                }

                this.dwarn("Silk Touch recovery enabled but no usable Silk Touch pickaxe found, breaking normally");
            }

            this.nextStateAfterClear = Miner.ModuleState.DELAY_RESUME;
            this.clearFrom = this.ecPos;
            this.clearTo = this.ecPos;
            this.state = Miner.ModuleState.CLEAR_AREA;
            this.timer = 0;
        }
    }

    private void handleBreakEcSilk() {
        if (this.mc.level.getBlockState(this.ecPos).getBlock() != Blocks.ENDER_CHEST) {
            MiningInput.getInstance().release(this);
            this.state = Miner.ModuleState.WAIT_EC_PICKUP;
            this.ecPickupTicks = 0;
            this.timer = 2;
        } else {
            this.silkBreakTicks++;
            if (this.silkBreakTicks > 200) {
                this.dwarn("Silk Touch break timed out, breaking normally");
                MiningInput.getInstance().release(this);
                this.restoreSilkSwap();
                if (!this.inventory.busy()) {
                    int toolSlot = this.selectToolForBreaking();
                    if (toolSlot != -1) {
                        InvUtils.swap(toolSlot, false);
                        this.nextStateAfterClear = Utils.hasEnchantment(this.mc.player.getInventory().getItem(toolSlot), Enchantments.SILK_TOUCH)
                            ? Miner.ModuleState.WAIT_EC_PICKUP
                            : Miner.ModuleState.DELAY_RESUME;
                        this.ecPickupTicks = 0;
                        this.clearFrom = this.ecPos;
                        this.clearTo = this.ecPos;
                        this.state = Miner.ModuleState.CLEAR_AREA;
                        this.timer = 0;
                    }
                }
            } else {
                int silk = this.findSilkPickaxeSlot();
                if (silk >= 0 && silk < 9) {
                    BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                    if (mine != null) {
                        mine.setSilkTouchOnlyBlock(Blocks.ENDER_CHEST);
                        this.silkOnlyBlockSet = true;
                    }

                    MiningInput.getInstance().mine(this, this.ecPos, silk);
                } else {
                    this.warning("Silk Touch tool is no longer in the hotbar; retrying recovery.", new Object[0]);
                    MiningInput.getInstance().release(this);
                    this.state = Miner.ModuleState.PREP_BREAK_EC;
                }
            }
        }
    }

    private void handleWaitEcPickup() {
        this.ecPickupTicks++;
        ItemEntity ecItem = this.findDroppedEnderChestItem();
        if (ecItem == null) {
            if (this.ecPickupTicks >= 10) {
                this.dbg("Ender chest recovered");
                this.restoreSilkSwap();
                this.state = Miner.ModuleState.DELAY_RESUME;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else if (this.ecPickupTicks > 150) {
            this.dwarn("Timed out waiting to pick the ender chest back up");
            this.restoreSilkSwap();
            this.state = Miner.ModuleState.DELAY_RESUME;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (!baritone.getPathingBehavior().isPathing()) {
                baritone.getCustomGoalProcess().setGoalAndPath(new GoalNear(ecItem.blockPosition(), 0));
            }
        }
    }

    private int findSilkPickaxeSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack s = this.mc.player.getInventory().getItem(i);
            if (!s.isEmpty()
                && s.is(h -> h.is(ItemTags.PICKAXES))
                && Utils.hasEnchantment(s, Enchantments.SILK_TOUCH)
                && (!s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > 2)) {
                return i;
            }
        }

        return -1;
    }

    private void restoreSilkSwap() {
        if (this.silkRestoreInvSlot != -1 && !this.inventory.busy()) {
            int src = this.silkRestoreInvSlot;
            if (this.mc.player != null && this.mc.gameMode != null) {
                if (this.mc.player.containerMenu == this.mc.player.inventoryMenu) {
                    if (this.silkRestored(src)) {
                        this.silkRestoreInvSlot = -1;
                    } else {
                        ItemStack home = this.mc.player.getInventory().getItem(src);
                        ItemStack staged = this.mc.player.getInventory().getItem((Integer)this.toolHotbarSlot.get());
                        if (ItemStack.matches(home, this.silkOriginalTool)
                            && (staged.isEmpty() || ItemStack.isSameItem(staged, this.silkStagedTool))) {
                            this.inventory
                                .restore(this.mc.player.containerMenu.containerId, this.getHandlerSlot(src), (Integer)this.toolHotbarSlot.get(), () -> {
                                    if (this.silkRestoreInvSlot == src && this.mc.player != null && this.silkRestored(src)) {
                                        this.silkRestoreInvSlot = -1;
                                    }
                                });
                        } else {
                            this.warning("Silk Touch slots changed; keeping their current contents instead of swapping unknown stacks.", new Object[0]);
                            this.silkRestoreInvSlot = -1;
                        }
                    }
                }
            }
        }
    }

    private boolean silkRestored(int src) {
        ItemStack home = this.mc.player.getInventory().getItem(src);
        return ItemStack.matches(this.mc.player.getInventory().getItem((Integer)this.toolHotbarSlot.get()), this.silkOriginalTool)
            && (home.isEmpty() || ItemStack.isSameItem(home, this.silkStagedTool));
    }

    private ItemEntity findDroppedEnderChestItem() {
        BlockPos center = this.ecPos != null ? this.ecPos : this.mc.player.blockPosition();
        AABB box = new AABB(center).inflate(8.0);
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;

        for (ItemEntity e : this.mc.level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive)) {
            if (e.getItem().getItem() == Items.ENDER_CHEST) {
                double d = e.distanceToSqr(this.mc.player);
                if (d < bestDist) {
                    bestDist = d;
                    best = e;
                }
            }
        }

        return best;
    }

    private boolean isProtectedItem(ItemStack s) {
        if (s.isEmpty()) {
            return false;
        } else if (s.getItem() == Items.ENDER_CHEST) {
            return true;
        } else {
            return s.is(h -> h.is(ItemTags.SHULKER_BOXES))
                ? true
                : (Boolean)this.silkRecoverEC.get() && s.is(h -> h.is(ItemTags.PICKAXES)) && Utils.hasEnchantment(s, Enchantments.SILK_TOUCH);
        }
    }

    private void handleClearArea() {
        BaritoneAPI.getProvider().getPrimaryBaritone().getBuilderProcess().clearArea(this.clearFrom, this.clearTo);
        this.state = Miner.ModuleState.WAIT_CLEAR_AREA;
        this.clearAreaTicks = 0;
        this.timer = 0;
    }

    private void handleWaitClearArea() {
        this.clearAreaTicks++;
        if (this.clearAreaTicks > 100) {
            this.dwarn("Clear area timeout, proceeding anyway");
            MiningInput.getInstance().release(this);
            this.state = this.nextStateAfterClear;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            boolean isPathing = BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing();
            boolean isBuilding = BaritoneAPI.getProvider().getPrimaryBaritone().getBuilderProcess().isActive();
            if (!isPathing && !isBuilding) {
                boolean cleared = true;
                int minX = Math.min(this.clearFrom.getX(), this.clearTo.getX());
                int maxX = Math.max(this.clearFrom.getX(), this.clearTo.getX());
                int minY = Math.min(this.clearFrom.getY(), this.clearTo.getY());
                int maxY = Math.max(this.clearFrom.getY(), this.clearTo.getY());
                int minZ = Math.min(this.clearFrom.getZ(), this.clearTo.getZ());
                int maxZ = Math.max(this.clearFrom.getZ(), this.clearTo.getZ());

                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            if (!this.mc.level.getBlockState(pos).isAir() && !this.mc.level.getBlockState(pos).canBeReplaced()) {
                                cleared = false;
                                break;
                            }
                        }

                        if (!cleared) {
                            break;
                        }
                    }

                    if (!cleared) {
                        break;
                    }
                }

                if (cleared) {
                    MiningInput.getInstance().release(this);
                    this.state = this.nextStateAfterClear;
                    this.timer = (Integer)this.actionDelay.get();
                } else if (this.clearAreaTicks > 20) {
                    if (this.mc.player.isUsingItem()) {
                        return;
                    }

                    for (int x = minX; x <= maxX; x++) {
                        for (int y = minY; y <= maxY; y++) {
                            for (int zx = minZ; zx <= maxZ; zx++) {
                                BlockPos pos = new BlockPos(x, y, zx);
                                if (!this.mc.level.getBlockState(pos).isAir() && !this.mc.level.getBlockState(pos).canBeReplaced()) {
                                    int slot = this.selectToolForBreaking();
                                    if (slot != -1) {
                                        MiningInput.getInstance().mine(this, pos, slot);
                                    }

                                    return;
                                }
                            }
                        }
                    }

                    this.state = this.nextStateAfterClear;
                    this.timer = (Integer)this.actionDelay.get();
                }
            }
        }
    }

    private boolean isWaitState(Miner.ModuleState s) {
        return s == Miner.ModuleState.WAIT_PATH_TO_SHULKER
            || s == Miner.ModuleState.WAIT_PATH_TO_EC
            || s == Miner.ModuleState.WAIT_CLEAR_AREA
            || s == Miner.ModuleState.WAIT_AT_SHULKER_POSITION
            || s == Miner.ModuleState.CHECK_SHULKER_PICKUP
            || s == Miner.ModuleState.MINING_THROWAWAY
            || s == Miner.ModuleState.CENTER_FOR_EC
            || s == Miner.ModuleState.CENTER_FOR_SHULKER
            || s == Miner.ModuleState.WAIT_MIN_Y
            || s == Miner.ModuleState.WAIT_FOUNDATION
            || s == Miner.ModuleState.WAIT_EC_PICKUP;
    }

    private int getHandlerSlot(int invSlot) {
        if (invSlot < 9) {
            return 36 + invSlot;
        } else {
            return invSlot < 36 ? invSlot : -1;
        }
    }

    private boolean isBaritoneNotMining() {
        return !(BaritoneAPI.getProvider().getPrimaryBaritone().getPathingControlManager().mostRecentInControl().orElse(null) instanceof IMineProcess);
    }

    private void mineRepairBlocks() {
        if (!this.inventory.busy()) {
            BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().mine(((List<Block>)this.repairBlocks.get()).toArray(new Block[0]));
        }
    }

    private void mineTargetBlocks() {
        if (!this.inventory.busy()) {
            BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().mine(((List<Block>)this.targetBlocks.get()).toArray(new Block[0]));
        }
    }

    private void saveBaritoneSettings() {
        if (!this.baritoneSettingsSaved) {
            Settings settings = BaritoneAPI.getSettings();
            this.savedAllowSprint = (Boolean)settings.allowSprint.value;
            this.savedAllowBreak = (Boolean)settings.allowBreak.value;
            this.savedAllowPlace = (Boolean)settings.allowPlace.value;
            this.savedRandomLooking = (Double)settings.randomLooking.value;
            this.savedAutoTool = (Boolean)settings.autoTool.value;
            this.savedAllowInventory = (Boolean)settings.allowInventory.value;
            this.savedMineScan = (Boolean)settings.mineScanDroppedItems.value;
            this.baritoneSettingsSaved = true;
        }
    }

    private void restoreBaritoneSettings() {
        if (this.baritoneSettingsSaved) {
            Settings settings = BaritoneAPI.getSettings();
            settings.allowSprint.value = this.savedAllowSprint;
            settings.allowBreak.value = this.savedAllowBreak;
            settings.allowPlace.value = this.savedAllowPlace;
            settings.randomLooking.value = this.savedRandomLooking;
            settings.autoTool.value = this.savedAutoTool;
            settings.allowInventory.value = this.savedAllowInventory;
            settings.mineScanDroppedItems.value = this.savedMineScan;
            this.baritoneSettingsSaved = false;
        }
    }

    private void restoreFoundationFlags() {
        if (this.foundationFlagsForced) {
            this.foundationFlagsForced = false;
            Settings settings = BaritoneAPI.getSettings();
            settings.allowPlace.value = this.foundationSavedPlace;
            settings.allowBreak.value = this.foundationSavedBreak;
        }
    }

    private void handleCenterForEC() {
        this.centeringTimeout++;
        if (this.ecPos != null && this.centeringTimeout == 1) {
            BlockPos ecGroundPos = this.ecPos.below();
            if (!this.mc.level.getBlockState(ecGroundPos).isRedstoneConductor(this.mc.level, ecGroundPos) && (Boolean)this.enableThrowaway.get()) {
                this.dbg("No solid ground for EC, placing foundation");
                this.foundationPos = ecGroundPos;
                this.stateAfterFoundation = Miner.ModuleState.CENTER_FOR_EC;
                this.state = Miner.ModuleState.PLACE_FOUNDATION;
                this.centeringTimeout = 0;
                this.timer = 0;
                return;
            }
        }

        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        BlockPos pPos = this.mc.player.blockPosition();
        boolean onStandBlock = pPos.getX() == this.originalPos.getX() && pPos.getZ() == this.originalPos.getZ();
        if (!onStandBlock && this.centeringTimeout <= 100) {
            if (!baritone.getPathingBehavior().isPathing()) {
                baritone.getCustomGoalProcess().setGoalAndPath(new GoalBlock(this.originalPos));
            }
        } else {
            baritone.getPathingBehavior().cancelEverything();
            this.centeringTimeout = 0;
            this.state = Miner.ModuleState.PLACE_EC;
            this.timer = (Integer)this.actionDelay.get();
        }
    }

    private void handleCenterForShulker() {
        this.centeringTimeout++;
        if (this.shulkerPos != null && this.centeringTimeout == 1) {
            BlockPos shulkerGroundPos = this.shulkerPos.below();
            if (!this.mc.level.getBlockState(shulkerGroundPos).isRedstoneConductor(this.mc.level, shulkerGroundPos) && (Boolean)this.enableThrowaway.get()) {
                this.dbg("No solid ground for shulker, placing foundation");
                this.foundationPos = shulkerGroundPos;
                this.stateAfterFoundation = Miner.ModuleState.CENTER_FOR_SHULKER;
                this.state = Miner.ModuleState.PLACE_FOUNDATION;
                this.centeringTimeout = 0;
                this.timer = 0;
                return;
            }
        }

        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        BlockPos pPos = this.mc.player.blockPosition();
        boolean onStandBlock = pPos.getX() == this.originalPos.getX() && pPos.getZ() == this.originalPos.getZ();
        if (!onStandBlock && this.centeringTimeout <= 100) {
            if (!baritone.getPathingBehavior().isPathing()) {
                baritone.getCustomGoalProcess().setGoalAndPath(new GoalBlock(this.originalPos));
            }
        } else {
            baritone.getPathingBehavior().cancelEverything();
            this.centeringTimeout = 0;
            this.state = Miner.ModuleState.PLACE_SHULKER;
            this.timer = (Integer)this.actionDelay.get();
        }
    }

    private int hotbarThrowawayCount() {
        Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();
        int total = 0;

        for (int i = 0; i <= 8; i++) {
            ItemStack s = this.mc.player.getInventory().getItem(i);
            if (s.getItem() == throwawayItem) {
                total += s.getCount();
            }
        }

        return total;
    }

    private boolean hotbarThrowawayCanGrow() {
        Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();

        for (int i = 0; i <= 8; i++) {
            ItemStack s = this.mc.player.getInventory().getItem(i);
            if (s.getItem() == throwawayItem && s.getCount() < s.getMaxStackSize()) {
                return true;
            }

            if (s.isEmpty() && !this.isReservedSlot(i) && i != (Integer)this.toolHotbarSlot.get() && i != this.currentToolSlot) {
                return true;
            }
        }

        return false;
    }

    private boolean needsThrowawayRefill() {
        if (!(Boolean)this.enableThrowaway.get()) {
            return false;
        } else {
            ItemStack stack = this.mc.player.getInventory().getItem((Integer)this.throwawayHotbarSlot.get());
            return !stack.isEmpty() && stack.getItem() != ((Block)this.throwawayBlock.get()).asItem()
                ? true
                : this.hotbarThrowawayCount() < (Integer)this.throwawayStackMinimum.get();
        }
    }

    private void handleCheckThrowaway() {
        if (this.stateBeforeThrowaway != Miner.ModuleState.CENTER_FOR_EC
            && this.stateBeforeThrowaway != Miner.ModuleState.CENTER_FOR_SHULKER
            && this.stateBeforeThrowaway != Miner.ModuleState.PLACE_EC
            && this.stateBeforeThrowaway != Miner.ModuleState.PLACE_SHULKER) {
            int slot = (Integer)this.throwawayHotbarSlot.get();
            ItemStack stack = this.mc.player.getInventory().getItem(slot);
            Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();
            if (!stack.isEmpty() && stack.getItem() != throwawayItem) {
                this.state = Miner.ModuleState.THROW_SLOT_ITEM;
                this.timer = 0;
            } else {
                if (this.hotbarThrowawayCount() < (Integer)this.throwawayStackGoal.get()) {
                    int inventoryThrowaway = 0;

                    for (int i = 9; i < 36; i++) {
                        ItemStack invStack = this.mc.player.getInventory().getItem(i);
                        if (invStack.getItem() == throwawayItem) {
                            inventoryThrowaway += invStack.getCount();
                        }
                    }

                    if (inventoryThrowaway > 0) {
                        this.moveThrowawayToSlot();
                        if (this.inventory.busy()) {
                            return;
                        }
                    }

                    if (this.hotbarThrowawayCount() < (Integer)this.throwawayStackGoal.get() && this.hotbarThrowawayCanGrow()) {
                        this.startMiningThrowaway();
                    } else {
                        this.state = this.stateBeforeThrowaway;
                        this.timer = (Integer)this.actionDelay.get();
                    }
                } else {
                    this.state = this.stateBeforeThrowaway;
                    this.timer = (Integer)this.actionDelay.get();
                }
            }
        } else {
            this.state = this.stateBeforeThrowaway;
            this.timer = 0;
        }
    }

    private void handleThrowSlotItem() {
        int slot = (Integer)this.throwawayHotbarSlot.get();
        ItemStack stack = this.mc.player.getInventory().getItem(slot);
        if (!stack.isEmpty()) {
            boolean moved = false;
            if (this.isTargetItem(stack) || this.isProtectedItem(stack)) {
                for (int i = 9; i < 36; i++) {
                    if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                        if (!this.inventory.move(this.mc.player.containerMenu.containerId, this.getHandlerSlot(slot), this.getHandlerSlot(i))) {
                            return;
                        }

                        moved = true;
                        break;
                    }
                }

                if (!moved) {
                    if (BepSettings.debug()) {
                        this.warning("Throwaway slot holds " + stack.getHoverName().getString() + " and the inventory is full, leaving it", new Object[0]);
                    }

                    this.state = this.stateBeforeThrowaway;
                    this.timer = (Integer)this.actionDelay.get();
                    return;
                }
            }

            if (!moved && !this.inventory.click(this.mc.player.containerMenu.containerId, this.getHandlerSlot(slot), 1, ContainerInput.THROW)) {
                return;
            }

            this.timer = (Integer)this.actionDelay.get();
        }

        this.state = Miner.ModuleState.CHECK_THROWAWAY;
    }

    private void handleMiningThrowaway() {
        this.moveThrowawayToSlot();
        if (!this.inventory.busy()) {
            int totalHotbar = this.hotbarThrowawayCount();
            if (totalHotbar >= (Integer)this.throwawayStackGoal.get() || !this.hotbarThrowawayCanGrow()) {
                this.dbg("Throwaway refill done: " + totalHotbar + " items in hotbar");
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                this.miningThrowaway = false;
                this.state = this.stateBeforeThrowaway;
                if (this.stateBeforeThrowaway == Miner.ModuleState.MINING) {
                    this.mineTargetBlocks();
                } else if (this.stateBeforeThrowaway == Miner.ModuleState.REPAIR_PICKAXE) {
                    this.mineRepairBlocks();
                }

                this.timer = (Integer)this.actionDelay.get();
            } else if (this.isBaritoneNotMining()) {
                this.startMiningThrowaway();
            }
        }
    }

    private void startMiningThrowaway() {
        this.miningThrowaway = true;
        this.state = Miner.ModuleState.MINING_THROWAWAY;
        BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
        List<Block> mineBlocks = (List<Block>)this.throwawayMineBlocks.get();
        if (mineBlocks.isEmpty()) {
            BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().mine(new Block[]{(Block)this.throwawayBlock.get()});
            this.dbg("Mining " + ((Block)this.throwawayBlock.get()).getName().getString() + " for throwaway items");
        } else {
            BaritoneAPI.getProvider().getPrimaryBaritone().getMineProcess().mine(mineBlocks.toArray(new Block[0]));
            this.dbg("Mining " + mineBlocks.size() + " block type(s) for throwaway items");
        }
    }

    private void moveThrowawayToSlot() {
        int targetSlot = (Integer)this.throwawayHotbarSlot.get();
        Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();
        ItemStack targetStack = this.mc.player.getInventory().getItem(targetSlot);
        if (targetStack.getItem() != throwawayItem
            || targetStack.getCount() < Math.min(targetStack.getMaxStackSize(), (Integer)this.throwawayStackGoal.get())) {
            for (int i = 9; i < 36; i++) {
                if (this.mc.player.getInventory().getItem(i).getItem() == throwawayItem) {
                    this.inventory.move(this.mc.player.containerMenu.containerId, this.getHandlerSlot(i), this.getHandlerSlot(targetSlot));
                    return;
                }
            }
        }
    }

    private void handleMoveToMinY() {
        BlockPos currentPos = this.mc.player.blockPosition();
        int targetY = (Integer)this.minimumPlaceY.get() + 2;
        BlockPos targetPos = new BlockPos(currentPos.getX(), targetY, currentPos.getZ());
        if (currentPos.getY() >= targetY) {
            this.dbg("Reached safe Y level at Y=" + currentPos.getY());
            this.originalPos = currentPos;
            this.state = Miner.ModuleState.PREP_PLACE_EC;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            this.dbg("Moving to Y=" + targetY + " (currently at Y=" + currentPos.getY() + ")");
            IPathingBehavior pathing = BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior();
            if (pathing.isPathing()) {
                pathing.cancelEverything();
            }

            GoalBlock goal = new GoalBlock(targetPos);
            BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
            this.state = Miner.ModuleState.WAIT_MIN_Y;
            this.minYTicks = 0;
            this.timer = 0;
        }
    }

    private void handleWaitMinY() {
        this.minYTicks++;
        if (this.minYTicks > 200) {
            this.dwarn("Timeout while moving to safe Y level, proceeding anyway");
            this.originalPos = this.mc.player.blockPosition();
            this.state = Miner.ModuleState.PREP_PLACE_EC;
            this.timer = (Integer)this.actionDelay.get();
        } else {
            BlockPos currentPos = this.mc.player.blockPosition();
            int targetY = (Integer)this.minimumPlaceY.get() + 2;
            if (currentPos.getY() >= targetY) {
                this.dbg("Reached safe Y level at Y=" + currentPos.getY());
                IPathingBehavior pathing = BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior();
                if (pathing.isPathing()) {
                    pathing.cancelEverything();
                }

                this.originalPos = currentPos;
                this.state = Miner.ModuleState.PREP_PLACE_EC;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                IPathingBehavior pathing = BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior();
                boolean isPathing = pathing.isPathing();
                if (!isPathing && this.minYTicks > 20 && this.minYTicks % 20 == 0) {
                    this.dbg("Retrying movement to Y=" + targetY);
                    BlockPos targetPos = new BlockPos(currentPos.getX(), targetY, currentPos.getZ());
                    GoalBlock goal = new GoalBlock(targetPos);
                    BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                }
            }
        }
    }

    private boolean groundRetriesExhausted() {
        if (++this.groundFailures < 5) {
            return false;
        } else {
            this.error("Could not get solid ground under the storage spot after %s tries, disabling.", new Object[]{5});
            this.toggle();
            return true;
        }
    }

    private void handlePlaceFoundation() {
        if (this.foundationPos == null) {
            this.dwarn("Foundation position is null, skipping");
            this.restoreFoundationFlags();
            this.state = this.stateAfterFoundation != null ? this.stateAfterFoundation : Miner.ModuleState.MINING;
            this.timer = (Integer)this.actionDelay.get();
        } else if (this.managedPlace()) {
            this.placeFoundationManaged();
        } else {
            int slot = (Integer)this.throwawayHotbarSlot.get();
            ItemStack stack = this.mc.player.getInventory().getItem(slot);
            Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();
            if (stack.isEmpty() || stack.getItem() != throwawayItem || stack.getCount() < 1) {
                this.moveThrowawayToSlot();
                if (this.inventory.busy()) {
                    return;
                }

                stack = this.mc.player.getInventory().getItem(slot);
                if (stack.isEmpty() || stack.getItem() != throwawayItem) {
                    this.dwarn("No throwaway blocks available for foundation");
                    this.restoreFoundationFlags();
                    if (this.groundRetriesExhausted()) {
                        return;
                    }

                    this.state = this.stateAfterFoundation != null ? this.stateAfterFoundation : Miner.ModuleState.MINING;
                    this.timer = (Integer)this.actionDelay.get();
                    return;
                }
            }

            this.buildFoundation();
        }
    }

    private void placeFoundationManaged() {
        Item throwawayItem = ((Block)this.throwawayBlock.get()).asItem();
        int slot = this.managedSlot((Integer)this.throwawayHotbarSlot.get(), stack -> stack.getItem() == throwawayItem);
        if (slot == -1) {
            if (!this.deepManaged()) {
                this.moveThrowawayToSlot();
            }

            if (!InvUtils.find(new Item[]{throwawayItem}).found() || this.aimTimedOut()) {
                this.dwarn("No throwaway blocks available for foundation");
                this.dropAim();
                this.restoreFoundationFlags();
                if (!this.groundRetriesExhausted()) {
                    this.state = this.stateAfterFoundation != null ? this.stateAfterFoundation : Miner.ModuleState.MINING;
                    this.timer = (Integer)this.actionDelay.get();
                }
            }
        } else {
            BlockState predicted = ((Block)this.throwawayBlock.get()).defaultBlockState();
            BlockHitResult hit = null;
            boolean air = false;
            if (this.mc.level.getBlockState(this.foundationPos).canBeReplaced()
                && this.mc.level.isUnobstructed(predicted, this.foundationPos, CollisionContext.empty())) {
                hit = PlacementUtils.getSupportHit(this.foundationPos, 4.5, (Block)this.throwawayBlock.get());
                if (hit == null && this.airPlaceAllowed()) {
                    hit = PlacementUtils.getAirPlaceHit(this.foundationPos, 4.5);
                    air = hit != null;
                }
            }

            if (hit == null || this.aimTimedOut()) {
                this.dropAim();
                this.buildFoundation();
            } else if (this.aimedAt(hit.getLocation()) && GrimUtils.sentAimHitsBlock(hit.getBlockPos())) {
                if (!SwapManager.getInstance().isActionConflictTick()) {
                    if (this.takeSlot(slot)) {
                        boolean sent = air
                            ? AirPlaceExecutor.airPlace(hit, predicted)
                            : AirPlaceExecutor.silentPlace(hit, this.foundationPos, predicted, InteractionHand.MAIN_HAND, true);
                        if (sent) {
                            this.dbg("Placed foundation block at " + this.foundationPos.toShortString() + (air ? " (air place)" : ""));
                            this.dropAim();
                            this.foundationDirect = true;
                            this.foundationAir = air;
                            this.state = Miner.ModuleState.WAIT_FOUNDATION;
                            this.foundationTicks = 0;
                            this.timer = 0;
                        }
                    }
                }
            }
        }
    }

    private void buildFoundation() {
        this.foundationDirect = false;
        this.dbg("Using Baritone to place foundation block at " + this.foundationPos.toShortString());
        InvUtils.swap((Integer)this.throwawayHotbarSlot.get(), false);
        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        Settings settings = BaritoneAPI.getSettings();
        if (!this.foundationFlagsForced) {
            this.foundationSavedPlace = (Boolean)settings.allowPlace.value;
            this.foundationSavedBreak = (Boolean)settings.allowBreak.value;
            this.foundationFlagsForced = true;
        }

        settings.allowPlace.value = true;
        settings.allowBreak.value = false;
        ISchematic schematic = new FillSchematic(1, 1, 1, ((Block)this.throwawayBlock.get()).defaultBlockState());
        baritone.getBuilderProcess().build("foundation", schematic, this.foundationPos);
        this.state = Miner.ModuleState.WAIT_FOUNDATION;
        this.foundationTicks = 0;
        this.timer = 0;
    }

    private void handleWaitFoundation() {
        this.foundationTicks++;
        if (this.foundationTicks > 100) {
            this.dwarn("Foundation placement timeout");
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone.getBuilderProcess().isActive()) {
                baritone.getPathingBehavior().cancelEverything();
            }

            this.restoreFoundationFlags();
            if (!this.groundRetriesExhausted()) {
                this.state = this.stateAfterFoundation != null ? this.stateAfterFoundation : Miner.ModuleState.MINING;
                this.foundationPos = null;
                this.stateAfterFoundation = null;
                this.timer = (Integer)this.actionDelay.get();
            }
        } else {
            if (this.foundationDirect) {
                boolean solid = this.foundationPos != null
                    && this.mc.level.getBlockState(this.foundationPos).isRedstoneConductor(this.mc.level, this.foundationPos);
                if (!solid) {
                    this.foundationDirect = false;
                    if (this.foundationAir) {
                        this.noteAirRollback(true);
                    }

                    this.dbg("Foundation block rolled back, retrying");
                    this.state = Miner.ModuleState.PLACE_FOUNDATION;
                    this.timer = 6;
                    return;
                }

                if (this.foundationTicks < BepSettings.containerOpenDelay()) {
                    return;
                }

                this.foundationDirect = false;
                if (this.foundationAir) {
                    this.noteAirRollback(false);
                }
            }

            if (this.foundationPos != null && this.mc.level.getBlockState(this.foundationPos).isRedstoneConductor(this.mc.level, this.foundationPos)) {
                this.dbg("Foundation placed successfully");
                this.groundFailures = 0;
                IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
                if (baritonex.getBuilderProcess().isActive()) {
                    baritonex.getPathingBehavior().cancelEverything();
                }

                this.restoreFoundationFlags();
                this.state = this.stateAfterFoundation != null ? this.stateAfterFoundation : Miner.ModuleState.MINING;
                this.foundationPos = null;
                this.stateAfterFoundation = null;
                this.timer = (Integer)this.actionDelay.get();
            } else {
                IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
                boolean isBuilding = baritonex.getBuilderProcess().isActive();
                boolean isPathing = baritonex.getPathingBehavior().isPathing();
                if (!isBuilding && !isPathing) {
                    if (this.foundationTicks > 20 && this.foundationTicks % 20 == 0) {
                        this.dbg("Retrying foundation placement");
                        if (this.groundRetriesExhausted()) {
                            return;
                        }

                        this.state = Miner.ModuleState.PLACE_FOUNDATION;
                        this.timer = 0;
                    }
                }
            }
        }
    }

    private static enum MainTool {
        PICKAXE,
        SHOVEL,
        AXE,
        HOE,
        SHEARS;

        private MainTool() {
        }
    }

    private static enum Mode {
        MENDING,
        TOOL_SWAP;

        private Mode() {
        }
    }

    private static enum ModuleState {
        MINING,
        PREP_PLACE_EC,
        CENTER_FOR_EC,
        PLACE_EC,
        OPEN_EC,
        TRANSFER_EC,
        ROTATE_FOR_SHULKER,
        PREP_PLACE_SHULKER,
        CENTER_FOR_SHULKER,
        PLACE_SHULKER,
        OPEN_SHULKER,
        TRANSFER_SHULKER,
        DELAY_AFTER_FILL,
        PREP_BREAK_SHULKER,
        DELAY_AFTER_BREAK_SHULKER,
        PATH_TO_SHULKER_POSITION,
        WAIT_PATH_TO_SHULKER,
        WAIT_AT_SHULKER_POSITION,
        CHECK_SHULKER_PICKUP,
        MOVE_SHULKER_TO_HOTBAR,
        PATH_TO_EC_POSITION,
        WAIT_PATH_TO_EC,
        ROTATE_BACK,
        OPEN_EC_BACK,
        TRANSFER_EC_BACK,
        FILL_PARTIAL_SHULKER,
        PREP_BREAK_EC,
        BREAK_EC_SILK,
        WAIT_EC_PICKUP,
        DELAY_RESUME,
        REPAIR_PICKAXE,
        CLEAR_AREA,
        WAIT_CLEAR_AREA,
        DISPERSION,
        MINING_THROWAWAY,
        CHECK_THROWAWAY,
        THROW_SLOT_ITEM,
        MOVE_TO_MIN_Y,
        WAIT_MIN_Y,
        PLACE_FOUNDATION,
        WAIT_FOUNDATION,
        REFILL_TOOLS;

        private ModuleState() {
        }
    }
}
