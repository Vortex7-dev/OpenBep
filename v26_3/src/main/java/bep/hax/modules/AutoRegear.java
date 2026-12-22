package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalBlock;
import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import bep.hax.util.ManagedPlaceMode;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import bep.hax.util.printer.PlacementSolver;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoEat;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class AutoRegear extends Module {
    private final SettingGroup sgTriggers = this.settings.createGroup("Triggers");
    private final SettingGroup sgPlatform = this.settings.createGroup("Platform");
    private final SettingGroup sgHotbar = this.settings.createGroup("Hotbar Slots");
    private final SettingGroup sgRestock = this.settings.createGroup("Restock");
    private final SettingGroup sgItems = this.settings.createGroup("Items");
    private final SettingGroup sgTrash = this.settings.createGroup("Trash Dump");
    private final SettingGroup sgDelays = this.settings.createGroup("Delays");
    private final SettingGroup sgPlacement = this.settings.createGroup("Placement");
    private final Setting<ManagedPlaceMode> placeMode = this.sgPlacement
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("place-mode"))
                        .description(
                            "Legacy: the old placement path. Support: Grim-safe placement on real faces only, drops onto solid ground within 20 blocks. Air: Support plus air placing."
                        ))
                    .defaultValue(ManagedPlaceMode.Air))
                .build()
        );
    private final Setting<Integer> minRockets = this.sgTriggers
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("min-rockets"))
                        .description("Minimum rockets in inventory to trigger regear"))
                    .defaultValue(64))
                .min(0)
                .sliderMax(256)
                .build()
        );
    private final Setting<Integer> minElytras = this.sgTriggers
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("min-elytras"))
                        .description("Minimum number of valid elytras to trigger regear"))
                    .defaultValue(2))
                .min(1)
                .max(10)
                .build()
        );
    private final Setting<Integer> goalElytras = this.sgTriggers
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("goal-elytras"))
                        .description("Target number of valid elytras after regearing"))
                    .defaultValue(6))
                .min(2)
                .max(20)
                .build()
        );
    private final Setting<Integer> elytraDurabilityThreshold = this.sgTriggers
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("elytra-durability-%"))
                        .description("Durability percentage threshold for valid elytra"))
                    .defaultValue(30))
                .min(1)
                .max(99)
                .build()
        );
    private final Setting<Boolean> createWalls = this.sgPlatform
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("create-walls"))
                        .description("Create protective walls around platform"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> encapsule = this.sgPlatform
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("encapsule"))
                            .description("Fully enclose with 2-level walls and roof"))
                        .defaultValue(true))
                    .visible(this.createWalls::get))
                .build()
        );
    private final Setting<Integer> targetYOffset = this.sgPlatform
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("target-y-offset"))
                        .description("In Overworld/End: blocks below build limit to start platform creation. Ignored in Nether."))
                    .defaultValue(10))
                .min(5)
                .max(50)
                .sliderRange(5, 30)
                .build()
        );
    private final Setting<Integer> eChestHotbarSlot = this.sgHotbar
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("ender-chest-slot"))
                            .description("Hotbar slot for ender chest (0-8)"))
                        .defaultValue(7))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Integer> shulkerHotbarSlot = this.sgHotbar
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("shulker-slot"))
                            .description("Hotbar slot for shulker boxes (0-8)"))
                        .defaultValue(6))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Integer> obsidianHotbarSlot = this.sgHotbar
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("obsidian-slot"))
                            .description("Hotbar slot for obsidian/blocks (0-8)"))
                        .defaultValue(5))
                    .range(0, 8)
                    .sliderRange(0, 8)
                    .visible(() -> !this.deepManaged()))
                .build()
        );
    private final Setting<Integer> rocketHotbarSlot = this.sgHotbar
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("rocket-slot"))
                        .description("Hotbar slot for firework rockets (0-8)"))
                    .defaultValue(4))
                .range(0, 8)
                .sliderRange(0, 8)
                .build()
        );
    private final Setting<Boolean> autoReEnable = this.sgRestock
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-re-enable-flight"))
                        .description("Automatically re-enable flight modules after restocking"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> swapToChestplate = this.sgRestock
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("swap-to-chestplate"))
                        .description("Swap to chestplate before dropping down"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> restockTotems = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("restock-totems"))
                        .description("Restock totems of undying from shulkers during regear"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> goalTotems = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("goal-totems"))
                            .description("Target number of totems after regearing"))
                        .defaultValue(4))
                    .min(0)
                    .sliderMax(36)
                    .visible(this.restockTotems::get))
                .build()
        );
    private final Setting<Boolean> totemsTriggerRegear = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("totems-trigger-regear"))
                            .description("Low totems also trigger a regear"))
                        .defaultValue(false))
                    .visible(this.restockTotems::get))
                .build()
        );
    private final Setting<Integer> minTotems = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-totems"))
                            .description("Minimum totems in inventory to trigger regear"))
                        .defaultValue(1))
                    .min(0)
                    .sliderMax(36)
                    .visible(() -> (Boolean)this.restockTotems.get() && (Boolean)this.totemsTriggerRegear.get()))
                .build()
        );
    private final Setting<Boolean> restockFood = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("restock-food"))
                        .description("Restock food from shulkers during regear"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Item> foodItem = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)new meteordevelopment.meteorclient.settings.ItemSetting.Builder()
                                .name("food-item"))
                            .description("The food item to restock"))
                        .defaultValue(Items.ENCHANTED_GOLDEN_APPLE))
                    .filter(item -> item.components().has(DataComponents.FOOD))
                    .visible(this.restockFood::get))
                .build()
        );
    private final Setting<Integer> goalFood = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("goal-food"))
                            .description("Target number of food items after regearing"))
                        .defaultValue(32))
                    .min(0)
                    .sliderMax(128)
                    .visible(this.restockFood::get))
                .build()
        );
    private final Setting<Boolean> foodTriggerRegear = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("food-trigger-regear"))
                            .description("Low food also triggers a regear"))
                        .defaultValue(false))
                    .visible(this.restockFood::get))
                .build()
        );
    private final Setting<Integer> minFood = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-food"))
                            .description("Minimum food items in inventory to trigger regear"))
                        .defaultValue(8))
                    .min(0)
                    .sliderMax(128)
                    .visible(() -> (Boolean)this.restockFood.get() && (Boolean)this.foodTriggerRegear.get()))
                .build()
        );
    private final Setting<Integer> placeDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("place-delay"))
                        .description("Delay between block placements (ticks)"))
                    .defaultValue(5))
                .min(0)
                .max(100)
                .sliderMin(1)
                .sliderMax(20)
                .build()
        );
    private final Setting<Integer> breakDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("break-delay"))
                        .description("Delay after breaking blocks (ticks)"))
                    .defaultValue(8))
                .min(0)
                .max(20)
                .build()
        );
    private final Setting<Integer> startupDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("startup-delay"))
                        .description("Ticks to wait in survival mode before checking inventory. Prevents false triggers from queue."))
                    .defaultValue(100))
                .min(0)
                .max(600)
                .sliderMin(20)
                .sliderMax(200)
                .build()
        );
    private final Setting<Boolean> dumpTrash = this.sgTrash
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("dump-trash"))
                        .description(
                            "Throw non-essential items off the platform before building walls. Never dumps shulkers, ender chests, gear, enchanted items, totems, rockets or food."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<List<Item>> keepItems = this.sgTrash
        .add(
            ((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
                            .name("keep-items"))
                        .description("Extra items that are never dumped."))
                    .visible(this.dumpTrash::get))
                .build()
        );
    private AutoRegear.RegearState state = AutoRegear.RegearState.IDLE;
    private AutoRegear.RegearState stateBeforeEating = null;
    private int timer = 0;
    private BlockPos platformCenter = null;
    private final List<BlockPos> placedBlocks = new ArrayList<>();
    private final List<BlockPos> pendingBlocks = new ArrayList<>();
    private int currentBlockIndex = 0;
    private BlockPos shulkerPlacePos = null;
    private BlockPos echestPos = null;
    private final List<AutoRegear.RestockCategory> categoriesToProcess = new ArrayList<>();
    private int categoryIndex = 0;
    private int leftoverSweepAttempts = 0;
    private int sweepBaselineShulkers = Integer.MAX_VALUE;
    private int lastSweepShulkerCount = Integer.MAX_VALUE;
    private final List<ItemStack> ownShulkers = new ArrayList<>();
    private int transferSlotIndex = 0;
    private int transferStep = 0;
    private final ContainerSession enderSession = new ContainerSession();
    private final ContainerSession shulkerSession = new ContainerSession();
    private ItemStack[] enderExpected;
    private int pendingBrokenElytraSlot = -1;
    private ShulkerBoxMenu transferMenu;
    private ItemStack pendingGoodElytra = ItemStack.EMPTY;
    private ItemStack pendingBrokenElytra = ItemStack.EMPTY;
    private ItemStack savedChestplate = ItemStack.EMPTY;
    private AutoRegearEquipmentExchange equipmentExchange;
    private ClientLevel equipmentLevel;
    private AutoRegear.DeferredEquipmentRestore equipmentCleanup;
    private boolean finishingEquipment;
    private boolean equipmentNeedsAttention;
    private final Set<String> processedShulkers = new HashSet<>();
    private int placementAttempts = 0;
    private int shulkerEnderSlot = -1;
    private final int maxPlacementAttempts = 15;
    private int ecAlignTicks = 0;
    private int ecOpenFailures = 0;
    private int returnOpenAttempts = 0;
    private int stateTickCounter = 0;
    private int rocketStageTicks = 0;
    private int boostTick = -1;
    private boolean rocketsStaged = false;
    private AutoRegear.RegearState lastState = AutoRegear.RegearState.IDLE;
    private final int maxStateTimeout = 600;
    private final Map<String, Module> flightModules = new HashMap<>();
    private final Set<String> disabledModules = new HashSet<>();
    private GrimScaffold grimScaffold = null;
    private Module bepMine = null;
    private boolean bepMineWasActive = false;
    private int scaffoldWaitTicks = 0;
    private float savedYaw = 0.0F;
    private float savedPitch = 0.0F;
    private boolean rotationSavedAtToggle = false;
    private boolean hadBaritoneGoal = false;
    private String savedBaritoneCommand = null;
    private int startupDelayTicks = 0;
    private boolean startupComplete = false;
    private AutoEat autoEatModule = null;
    private static final double PLACE_REACH = 4.5;
    private static final double PLACE_ALIGN_EPS = 3.0;
    private static final int PLACE_ALIGN_TIMEOUT = 40;
    private static final int PLACE_RELEASE_WAIT = 10;
    private static final int PLACE_RELEASE_TICKS = 2;
    private static final int PLACE_STAGE_TICKS = 20;
    private static final int AIR_ROLLBACK_LIMIT = 3;
    private static final int SAFE_DROP = 20;
    private static final int ECHEST_PICKUP_TIMEOUT = 60;
    private int alignTicks = 0;
    private BlockPos pendingPos = null;
    private BlockHitResult pendingHit = null;
    private int pendingTicks = 0;
    private BlockPos airPlacedPos = null;
    private int airPlacedTicks = 0;
    private int airRollbacks = 0;
    private boolean airDemoted = false;
    private boolean noGroundWarned = false;
    private boolean noEchestWarned = false;
    private boolean stateEntered = false;
    private int[] runStartCounts = null;
    private boolean[] runTriggered = null;
    private boolean emptyRunSuppressed = false;
    private boolean[] shulkerSlotsBeforeBreak = null;
    private int wallLayer = 0;
    private BlockPos currentClearingPos = null;
    private int clearingProgress = 0;
    private int cleanupBlockIndex = 0;
    private int cleanupBlockAttempts = 0;
    private List<BlockPos> cleanupBlocks = new ArrayList<>();
    private boolean cleanupInitialized = false;
    private int echestCountBeforeBreak = -1;
    private int echestPickupTicks = 0;
    private boolean echestWalking = false;
    private int echestSneakTicks = 0;
    private int reEnableStage = 0;

    public AutoRegear() {
        super(Bep.HUNT_CATEGORY, "auto-regear", "Automatically creates a platform and restocks rockets/elytras from ender chest");
    }

    public void onActivate() {
        if (this.equipmentCleanup != null) {
            this.equipmentCleanup.stop();
            this.equipmentCleanup = null;
        } else {
            this.state = AutoRegear.RegearState.IDLE;
            this.stateBeforeEating = null;
            this.timer = 0;
            this.platformCenter = null;
            this.placedBlocks.clear();
            this.pendingBlocks.clear();
            this.currentBlockIndex = 0;
            this.disabledModules.clear();
            this.shulkerPlacePos = null;
            this.echestPos = null;
            this.categoriesToProcess.clear();
            this.categoryIndex = 0;
            this.leftoverSweepAttempts = 0;
            this.sweepBaselineShulkers = Integer.MAX_VALUE;
            this.lastSweepShulkerCount = Integer.MAX_VALUE;
            this.transferSlotIndex = 0;
            this.transferStep = 0;
            this.pendingBrokenElytraSlot = -1;
            this.transferMenu = null;
            this.pendingGoodElytra = ItemStack.EMPTY;
            this.pendingBrokenElytra = ItemStack.EMPTY;
            this.savedChestplate = ItemStack.EMPTY;
            this.equipmentExchange = null;
            this.equipmentLevel = null;
            this.finishingEquipment = false;
            this.equipmentNeedsAttention = false;
            this.placementAttempts = 0;
            this.shulkerEnderSlot = -1;
            this.ecAlignTicks = 0;
            this.ecOpenFailures = 0;
            this.returnOpenAttempts = 0;
            this.processedShulkers.clear();
            this.stateTickCounter = 0;
            this.lastState = AutoRegear.RegearState.IDLE;
            this.scaffoldWaitTicks = 0;
            this.savedYaw = 0.0F;
            this.currentClearingPos = null;
            this.clearingProgress = 0;
            this.savedPitch = 0.0F;
            this.rotationSavedAtToggle = false;
            this.hadBaritoneGoal = false;
            this.savedBaritoneCommand = null;
            this.reEnableStage = 0;
            this.cleanupBlockIndex = 0;
            this.cleanupBlockAttempts = 0;
            this.cleanupBlocks.clear();
            this.cleanupInitialized = false;
            this.echestCountBeforeBreak = -1;
            this.echestPickupTicks = 0;
            this.echestWalking = false;
            this.bepMineWasActive = false;
            this.startupDelayTicks = 0;
            this.startupComplete = false;
            this.alignTicks = 0;
            this.pendingPos = null;
            this.pendingHit = null;
            this.pendingTicks = 0;
            this.airPlacedPos = null;
            this.airPlacedTicks = 0;
            this.airRollbacks = 0;
            this.airDemoted = false;
            this.noGroundWarned = false;
            this.noEchestWarned = false;
            this.stateEntered = false;
            this.runStartCounts = null;
            this.runTriggered = null;
            this.emptyRunSuppressed = false;
            this.shulkerSlotsBeforeBreak = null;
            this.grimScaffold = (GrimScaffold)Modules.get().get(GrimScaffold.class);
            this.bepMine = Modules.get().get(BepMine.class);
            this.autoEatModule = (AutoEat)Modules.get().get(AutoEat.class);
            if (this.bepMine != null) {
                this.bepMineWasActive = this.bepMine.isActive();
            }

            this.flightModules.put("Replenish", Modules.get().get(Replenish.class));
            this.flightModules.put("AreaLoader", Modules.get().get(AreaLoader.class));
            this.flightModules.put("RocketFly", Modules.get().get(RocketFly.class));
            this.flightModules.put("WaypointFollower", Modules.get().get(WaypointFollower.class));
            this.flightModules.put("ElytraBounce", Modules.get().get(ElytraBounce.class));
            this.flightModules.put("Pitch40", Modules.get().get(Pitch40.class));
            this.flightModules.put("TrailFollower", Modules.get().get(TrailFollower.class));
            this.flightModules.put("ElytraRecast", Modules.get().get(ElytraRecast.class));
            if (BepSettings.debug()) {
                this.info("AutoRegear activated - monitoring inventory", new Object[0]);
            }
        }
    }

    public void onDeactivate() {
        if (this.grimScaffold != null && this.grimScaffold.isActive()) {
            this.grimScaffold.toggle();
        }

        this.mc.options.keyJump.setDown(false);
        this.mc.options.keyUse.setDown(false);
        this.mc.options.keyUp.setDown(false);
        this.mc.options.keyDown.setDown(false);
        this.mc.options.keyLeft.setDown(false);
        this.mc.options.keyRight.setDown(false);
        this.mc.options.keyShift.setDown(false);
        this.mc.options.keySprint.setDown(false);

        try {
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone != null && baritone.getPathingBehavior().isPathing()) {
                baritone.getPathingBehavior().cancelEverything();
            }
        } catch (Exception var2) {
        }

        this.placedBlocks.clear();
        this.pendingBlocks.clear();
        this.wallLayer = 0;
        this.cleanupBlocks.clear();
        this.cleanupBlockIndex = 0;
        this.cleanupInitialized = false;
        this.echestCountBeforeBreak = -1;
        this.echestPickupTicks = 0;
        if (this.echestWalking) {
            this.releaseEchestWalk();
        }

        this.dropPendingPlace();
        this.dropAim();
        this.airPlacedPos = null;
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        if (this.enderSession.active() || this.shulkerSession.active() || this.equipmentExchange != null || !this.savedChestplate.isEmpty()) {
            this.finishingEquipment = true;
            this.timer = 0;
            if (this.equipmentCleanup == null) {
                this.equipmentCleanup = new AutoRegear.DeferredEquipmentRestore();
            }
        } else if (!this.equipmentNeedsAttention) {
            this.reEnableFlightModules();
            if (!this.disabledModules.isEmpty()) {
                this.reEnableFlightModules();
            }
        }
    }

    private boolean isAutoEating() {
        if (this.autoEatModule == null) {
            return false;
        } else {
            return !this.autoEatModule.isActive() ? false : this.autoEatModule.eating;
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (this.echestWalking) {
                this.releaseEchestWalk();
            } else {
                this.echestSneakTicks = 0;
            }

            if (this.equipmentLevel == null || this.mc.level == this.equipmentLevel && this.mc.player.isAlive()) {
                if (this.finishingEquipment) {
                    this.finishEquipmentCleanup();
                } else {
                    this.releaseStaleSession(this.enderSession);
                    this.releaseStaleSession(this.shulkerSession);
                    if (this.state != AutoRegear.RegearState.PAUSED) {
                        if (this.equipmentExchange != null
                            || this.state == AutoRegear.RegearState.SWAP_TO_CHESTPLATE
                            || this.state == AutoRegear.RegearState.RESTORING_ELYTRA) {
                            this.disableAllFlightModules();
                            this.settledForInventoryClick();
                        }

                        if (this.state == AutoRegear.RegearState.TRANSFERRING_ITEMS
                            && this.transferMenu != null
                            && this.mc.player.containerMenu != this.transferMenu) {
                            this.transferMenu = null;
                            this.resetElytraExchange();
                            this.transferSlotIndex = 0;
                            if (BepSettings.debug()) {
                                this.warning("Shulker menu changed during transfer, rescanning", new Object[0]);
                            }
                        }

                        if (this.isAutoEating() && this.state != AutoRegear.RegearState.IDLE) {
                            if (this.stateBeforeEating == null) {
                                this.stateBeforeEating = this.state;
                                if (BepSettings.debug()) {
                                    this.info("AutoEat is eating - pausing AutoRegear operations", new Object[0]);
                                }
                            }
                        } else {
                            if (this.stateBeforeEating != null) {
                                if (BepSettings.debug()) {
                                    this.info("AutoEat finished eating - resuming AutoRegear", new Object[0]);
                                }

                                this.stateBeforeEating = null;
                            }

                            this.servicePendingPlace();
                            this.checkAirAck();
                            if (this.state != this.lastState) {
                                this.lastState = this.state;
                                this.stateTickCounter = 0;
                                this.stateEntered = true;
                                this.rocketStageTicks = 0;
                                this.boostTick = -1;
                                this.rocketsStaged = false;
                                this.ecAlignTicks = 0;
                                this.alignTicks = 0;
                            } else {
                                this.stateTickCounter++;
                            }

                            if (this.stateTickCounter > 600) {
                                switch (this.state) {
                                    case IDLE:
                                    case OPENING_ECHEST:
                                    case TAKING_SHULKER:
                                    case OPENING_SHULKER:
                                    case TRANSFERRING_ITEMS:
                                    case OPENING_ECHEST_RETURN:
                                    case RETURNING_SHULKER:
                                    case COMPLETE:
                                        break;
                                    case PAUSED:
                                    case SWAP_TO_CHESTPLATE:
                                    case DISABLING_MODULES:
                                    case CREATING_INITIAL_PLATFORM:
                                    case DUMPING_TRASH:
                                    case CREATING_WALLS:
                                    case CLEARING_ECHEST_AREA:
                                    case ROTATING_FOR_ECHEST:
                                    case PLACING_ECHEST:
                                    case WAIT_ECHEST_PLACE:
                                    case WAIT_SHULKER_TAKEN:
                                    case ROTATING_FOR_SHULKER:
                                    case PLACING_SHULKER:
                                    case WAIT_SHULKER_PLACE:
                                    case BREAKING_SHULKER:
                                    case WAIT_SHULKER_BREAK:
                                    case WAIT_SHULKER_PICKUP:
                                    case CHECK_NEXT_SHULKER:
                                    case RESTORING_ELYTRA:
                                    case CLEANUP:
                                    case TAKING_OFF:
                                    default:
                                        if (BepSettings.debug()) {
                                            this.error("Unexpected state timeout in " + this.state + " after 30 seconds. Force completing...", new Object[0]);
                                        }

                                        this.categoryIndex = this.categoriesToProcess.size();
                                        this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
                                        this.stateTickCounter = 0;
                                        this.timer = 0;
                                        return;
                                    case DROPPING:
                                    case CENTERING_ON_PLATFORM:
                                    case POSITIONING_FOR_SHULKER:
                                        if (BepSettings.debug()) {
                                            this.warning("State timeout in " + this.state + " after 30 seconds. Attempting to continue...", new Object[0]);
                                        }

                                        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                                        if (baritone != null) {
                                            baritone.getPathingBehavior().cancelEverything();
                                        }

                                        this.mc.options.keyUp.setDown(false);
                                        this.mc.options.keyDown.setDown(false);
                                        this.mc.options.keyLeft.setDown(false);
                                        this.mc.options.keyRight.setDown(false);
                                        this.mc.options.keyShift.setDown(false);
                                        if (this.state == AutoRegear.RegearState.DROPPING) {
                                            this.platformCenter = this.mc.player.blockPosition().below();
                                            this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                                        } else if (this.state == AutoRegear.RegearState.CENTERING_ON_PLATFORM) {
                                            this.state = AutoRegear.RegearState.CREATING_INITIAL_PLATFORM;
                                        } else if (this.state == AutoRegear.RegearState.POSITIONING_FOR_SHULKER) {
                                            this.state = AutoRegear.RegearState.ROTATING_FOR_SHULKER;
                                        }

                                        this.stateTickCounter = 0;
                                        this.timer = 5;
                                        return;
                                }
                            }

                            if (this.timer > 0) {
                                this.timer--;
                            } else {
                                switch (this.state) {
                                    case IDLE:
                                        this.handleIdleState();
                                    case PAUSED:
                                    default:
                                        break;
                                    case SWAP_TO_CHESTPLATE:
                                        this.handleSwapToChestplate();
                                        break;
                                    case DISABLING_MODULES:
                                        this.handleDisablingModules();
                                        break;
                                    case DROPPING:
                                        this.handleDroppingState();
                                        break;
                                    case CENTERING_ON_PLATFORM:
                                        this.handleCenteringOnPlatform();
                                        break;
                                    case CREATING_INITIAL_PLATFORM:
                                        this.handleCreatingInitialPlatform();
                                        break;
                                    case DUMPING_TRASH:
                                        this.handleDumpingTrash();
                                        break;
                                    case CREATING_WALLS:
                                        this.handleCreatingWalls();
                                        break;
                                    case CLEARING_ECHEST_AREA:
                                        this.handleClearingEchestArea();
                                        break;
                                    case ROTATING_FOR_ECHEST:
                                        this.handleRotatingForEchest();
                                        break;
                                    case PLACING_ECHEST:
                                        this.handlePlacingEchest();
                                        break;
                                    case WAIT_ECHEST_PLACE:
                                        this.handleWaitEchestPlace();
                                        break;
                                    case OPENING_ECHEST:
                                        this.handleOpeningEchest();
                                        break;
                                    case TAKING_SHULKER:
                                        this.handleTakingShulker();
                                        break;
                                    case WAIT_SHULKER_TAKEN:
                                        this.handleWaitShulkerTaken();
                                        break;
                                    case POSITIONING_FOR_SHULKER:
                                        this.handlePositioningForShulker();
                                        break;
                                    case ROTATING_FOR_SHULKER:
                                        this.handleRotatingForShulker();
                                        break;
                                    case PLACING_SHULKER:
                                        this.handlePlacingShulker();
                                        break;
                                    case WAIT_SHULKER_PLACE:
                                        this.handleWaitShulkerPlace();
                                        break;
                                    case OPENING_SHULKER:
                                        this.handleOpeningShulker();
                                        break;
                                    case TRANSFERRING_ITEMS:
                                        this.handleTransferringItems();
                                        break;
                                    case BREAKING_SHULKER:
                                        this.handleBreakingShulker();
                                        break;
                                    case WAIT_SHULKER_BREAK:
                                        this.handleWaitShulkerBreak();
                                        break;
                                    case WAIT_SHULKER_PICKUP:
                                        this.handleWaitShulkerPickup();
                                        break;
                                    case OPENING_ECHEST_RETURN:
                                        this.handleOpeningEchestReturn();
                                        break;
                                    case RETURNING_SHULKER:
                                        this.handleReturningShulker();
                                        break;
                                    case CHECK_NEXT_SHULKER:
                                        this.handleCheckNextShulker();
                                        break;
                                    case RESTORING_ELYTRA:
                                        this.handleRestoringElytra();
                                        break;
                                    case CLEANUP:
                                        this.handleCleanup();
                                        break;
                                    case TAKING_OFF:
                                        this.handleTakingOff();
                                        break;
                                    case COMPLETE:
                                        this.handleComplete();
                                }
                            }
                        }
                    }
                }
            } else {
                this.abortEquipmentCleanup("World changed or player died during regear.");
            }
        }
    }

    private void handleIdleState() {
        if (!this.startupComplete) {
            if (this.mc.gameMode != null && this.mc.gameMode.getPlayerMode() == GameType.SURVIVAL) {
                this.startupDelayTicks++;
                if (this.startupDelayTicks >= (Integer)this.startupDelay.get()) {
                    this.startupComplete = true;
                    if (BepSettings.debug()) {
                        this.info("Startup delay complete - now monitoring inventory", new Object[0]);
                    }
                }
            } else {
                this.startupDelayTicks = 0;
            }
        } else if (this.emptyRunSuppressed) {
            if (!this.shouldTriggerRegear()) {
                this.emptyRunSuppressed = false;
            }
        } else {
            if (this.shouldTriggerRegear()) {
                this.leftoverSweepAttempts = 0;
                this.categoriesToProcess.clear();
                this.categoryIndex = 0;
                this.categoriesToProcess.add(AutoRegear.RestockCategory.ELYTRA);
                if ((Boolean)this.restockTotems.get() && this.countCategory(AutoRegear.RestockCategory.TOTEMS) < (Integer)this.goalTotems.get()) {
                    this.categoriesToProcess.add(AutoRegear.RestockCategory.TOTEMS);
                }

                if ((Boolean)this.restockFood.get() && this.countCategory(AutoRegear.RestockCategory.FOOD) < (Integer)this.goalFood.get()) {
                    this.categoriesToProcess.add(AutoRegear.RestockCategory.FOOD);
                }

                this.categoriesToProcess.add(AutoRegear.RestockCategory.ROCKETS);
                this.skipSatisfiedCategories();
                if (this.currentCategory() == null) {
                    if (BepSettings.debug() && this.stateTickCounter % 200 == 0) {
                        this.warning("Supplies low but nothing can be restocked (inventory full?), waiting", new Object[0]);
                    }

                    return;
                }

                if (!InvUtils.find(new Item[]{Items.ENDER_CHEST}).found()) {
                    if (!this.noEchestWarned) {
                        this.warning("Low on supplies but there is no ender chest in the inventory - carry one to regear.", new Object[0]);
                        this.noEchestWarned = true;
                    }

                    return;
                }

                this.noEchestWarned = false;
                BlockPos safeGround = null;
                if (this.noAirScaffold()) {
                    BlockPos under = this.mc.player.blockPosition().below();
                    BlockState underState = this.mc.level.getBlockState(under);
                    if (underState.canBeReplaced() || !underState.isRedstoneConductor(this.mc.level, under)) {
                        safeGround = this.findSafeGround();
                        if (safeGround == null) {
                            if (!this.noGroundWarned) {
                                this.warning(
                                    "No solid ground within %s blocks below and air placing is off (place-mode or BepHax tab > Placement > allow-air-place) - fly lower over solid terrain to regear.",
                                    new Object[]{20}
                                );
                                this.noGroundWarned = true;
                            }

                            return;
                        }
                    }
                }

                this.noGroundWarned = false;
                if (BepSettings.debug()) {
                    this.info("Low on supplies - initiating auto-regear sequence", new Object[0]);
                }

                AutoRegear.RestockCategory[] all = AutoRegear.RestockCategory.values();
                this.runStartCounts = new int[all.length];
                this.runTriggered = new boolean[all.length];

                for (AutoRegear.RestockCategory category : all) {
                    this.runStartCounts[category.ordinal()] = this.countCategory(category);
                    this.runTriggered[category.ordinal()] = this.categoryTriggers(category);
                }

                this.processedShulkers.clear();
                this.sweepBaselineShulkers = this.countShulkerBoxes();
                this.ownShulkers.clear();

                for (int i = 0; i < 36; i++) {
                    ItemStack carried = this.mc.player.getInventory().getItem(i);
                    if (this.isShulkerBox(carried.getItem())) {
                        this.ownShulkers.add(carried.copy());
                    }
                }

                this.lastSweepShulkerCount = Integer.MAX_VALUE;
                this.savedYaw = this.mc.player.getYRot();
                this.savedPitch = this.mc.player.getXRot();
                this.rotationSavedAtToggle = false;
                if (BepSettings.debug()) {
                    this.info("Saved rotation: yaw=" + this.savedYaw + ", pitch=" + this.savedPitch, new Object[0]);
                }

                try {
                    IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                    if (baritone != null && baritone.getPathingBehavior().isPathing()) {
                        if (baritone.getPathingBehavior().getGoal() != null) {
                            String goalString = baritone.getPathingBehavior().getGoal().toString();
                            ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                            boolean wearingElytra = chestItem.getItem() == Items.ELYTRA;
                            if (goalString.contains("Elytra") || wearingElytra && !this.mc.player.onGround()) {
                                this.hadBaritoneGoal = true;
                                this.savedBaritoneCommand = "#elytra";
                                if (BepSettings.debug()) {
                                    this.info("Saved baritone elytra state", new Object[0]);
                                }
                            }
                        }

                        baritone.getPathingBehavior().cancelEverything();
                    }
                } catch (Exception var12) {
                    if (BepSettings.debug()) {
                        this.warning("Failed to save baritone state: " + var12.getMessage(), new Object[0]);
                    }
                }

                BlockPos beneath = this.mc.player.blockPosition().below();
                BlockState blockState = this.mc.level.getBlockState(beneath);
                boolean isNether = this.mc.level.dimension() == Level.NETHER;
                int playerY = (int)Math.floor(this.mc.player.getY());
                if (!blockState.canBeReplaced() && blockState.isRedstoneConductor(this.mc.level, beneath)) {
                    if (BepSettings.debug()) {
                        this.info("Already on solid ground, skipping drop phase", new Object[0]);
                    }

                    this.platformCenter = beneath;
                    this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                    this.disableAllFlightModules();
                    this.timer = 5;
                } else if (safeGround != null) {
                    this.platformCenter = safeGround;
                    if (BepSettings.debug()) {
                        this.info("Solid ground at Y=" + safeGround.getY() + ", dropping onto it instead of scaffolding", new Object[0]);
                    }

                    if ((Boolean)this.swapToChestplate.get()) {
                        this.state = AutoRegear.RegearState.SWAP_TO_CHESTPLATE;
                    } else {
                        this.state = AutoRegear.RegearState.DISABLING_MODULES;
                    }
                } else if (!isNether) {
                    int buildLimit = this.mc.level.getHeight() + this.mc.level.getMinY();
                    int minHeightForDrop = buildLimit - (Integer)this.targetYOffset.get() - 50;
                    if (playerY < minHeightForDrop) {
                        if (BepSettings.debug()) {
                            this.warning(
                                "Player at Y=" + playerY + " is too low for build limit scaffold (min: " + minHeightForDrop + "). Looking for ground...",
                                new Object[0]
                            );
                        }

                        for (int y = playerY; y > playerY - 20 && y > this.mc.level.getMinY(); y--) {
                            BlockPos checkPos = new BlockPos(
                                this.mc.player.blockPosition().getX(), y, this.mc.player.blockPosition().getZ()
                            );
                            BlockState checkState = this.mc.level.getBlockState(checkPos);
                            if (!checkState.canBeReplaced() && checkState.isRedstoneConductor(this.mc.level, checkPos)) {
                                this.platformCenter = checkPos;
                                if (BepSettings.debug()) {
                                    this.info("Found solid ground at Y=" + y + ", using as platform", new Object[0]);
                                }

                                this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                                this.disableAllFlightModules();
                                this.timer = 5;
                                return;
                            }
                        }

                        if (BepSettings.debug()) {
                            this.info("No nearby ground found, will scaffold at current position", new Object[0]);
                        }

                        this.disableAllFlightModules();
                        if ((Boolean)this.swapToChestplate.get()) {
                            this.state = AutoRegear.RegearState.SWAP_TO_CHESTPLATE;
                        } else {
                            this.state = AutoRegear.RegearState.DISABLING_MODULES;
                        }
                    } else if ((Boolean)this.swapToChestplate.get()) {
                        this.state = AutoRegear.RegearState.SWAP_TO_CHESTPLATE;
                    } else {
                        this.state = AutoRegear.RegearState.DISABLING_MODULES;
                    }
                } else if ((Boolean)this.swapToChestplate.get()) {
                    this.state = AutoRegear.RegearState.SWAP_TO_CHESTPLATE;
                } else {
                    this.state = AutoRegear.RegearState.DISABLING_MODULES;
                }
            }
        }
    }

    private void handleSwapToChestplate() {
        this.disableAllFlightModules();
        if (this.settledForInventoryClick()) {
            ItemStack chestStack = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (this.equipmentExchange == null && chestStack.getItem() == Items.ELYTRA) {
                FindItemResult chestplate = InvUtils.find(
                    itemStack -> {
                        Item item = itemStack.getItem();
                        return item == Items.NETHERITE_CHESTPLATE
                            || item == Items.DIAMOND_CHESTPLATE
                            || item == Items.IRON_CHESTPLATE
                            || item == Items.GOLDEN_CHESTPLATE
                            || item == Items.CHAINMAIL_CHESTPLATE
                            || item == Items.LEATHER_CHESTPLATE;
                    }
                );
                if (chestplate.found()) {
                    this.savedChestplate = chestStack.copy();
                    this.equipmentLevel = this.mc.level;
                    this.equipmentExchange = new AutoRegearEquipmentExchange(chestplate.slot());
                } else if (BepSettings.debug()) {
                    this.warning("No chestplate found, proceeding without swap", new Object[0]);
                }
            }

            if (this.advanceEquipmentExchange()) {
                this.state = AutoRegear.RegearState.DISABLING_MODULES;
            }
        }
    }

    private void handleDisablingModules() {
        this.disableAllFlightModules();
        this.state = AutoRegear.RegearState.DROPPING;
        if (BepSettings.debug()) {
            this.info("Flight modules disabled - dropping to platform level", new Object[0]);
        }
    }

    private void handleDroppingState() {
        BlockPos beneath = this.mc.player.blockPosition().below();
        BlockState blockState = this.mc.level.getBlockState(beneath);
        boolean isNether = this.mc.level.dimension() == Level.NETHER;
        if (!blockState.canBeReplaced() && blockState.isRedstoneConductor(this.mc.level, beneath)) {
            this.platformCenter = beneath;
            if (BepSettings.debug()) {
                this.info("Detected solid ground at " + this.platformCenter.toShortString() + " - centering", new Object[0]);
            }

            this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
            this.timer = 5;
        } else if (this.stateTickCounter > 400) {
            if (BepSettings.debug()) {
                this.warning("Falling timeout - forcing platform creation", new Object[0]);
            }

            this.platformCenter = this.mc.player.blockPosition().below();
            this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
            this.timer = 5;
        } else if (!this.noAirScaffold()) {
            int playerY = (int)Math.floor(this.mc.player.getY());
            double yVelocity = this.mc.player.getDeltaMovement().y;
            int buildLimit = 0;
            int activationHeight;
            if (isNether) {
                activationHeight = Integer.MAX_VALUE;
            } else {
                buildLimit = this.mc.level.getHeight() + this.mc.level.getMinY();
                activationHeight = buildLimit - (Integer)this.targetYOffset.get();
                if (playerY > activationHeight && this.stateTickCounter % 20 == 0 && BepSettings.debug()) {
                    this.info("Falling to platform level... Y=" + playerY + " (target: " + activationHeight + ")", new Object[0]);
                }
            }

            boolean canActivate;
            if (isNether) {
                canActivate = this.hasSpaceBelow() && yVelocity < -0.05;
            } else {
                int minHeightForScaffold = buildLimit - (Integer)this.targetYOffset.get() - 50;
                boolean playerIsInValidRange = playerY >= minHeightForScaffold;
                boolean playerIsAtOrBelowActivation = playerY <= activationHeight;
                if (!playerIsInValidRange) {
                    if (this.stateTickCounter % 40 == 0 && BepSettings.debug()) {
                        this.info(
                            "Player at Y=" + playerY + " is below valid scaffold range (min: " + minHeightForScaffold + "). Scaffolding at current position",
                            new Object[0]
                        );
                    }

                    canActivate = this.hasSpaceBelow() && yVelocity < -0.05;
                } else {
                    canActivate = playerIsAtOrBelowActivation && this.hasSpaceBelow() && yVelocity < -0.05;
                }
            }

            if (canActivate) {
                if (this.grimScaffold != null && !this.grimScaffold.isActive()) {
                    this.grimScaffold.toggle();
                    if (BepSettings.debug()) {
                        this.info("GrimScaffold activated at Y=" + playerY + (isNether ? " (Nether)" : " (below build limit)"), new Object[0]);
                    }

                    this.scaffoldWaitTicks = 0;
                    this.timer = 5;
                    return;
                }

                if (this.grimScaffold != null && this.grimScaffold.isActive()) {
                    this.scaffoldWaitTicks++;
                    BlockPos checkPos = this.mc.player.blockPosition().below();
                    if (!this.mc.level.getBlockState(checkPos).canBeReplaced()) {
                        this.platformCenter = checkPos;
                        this.grimScaffold.toggle();
                        if (BepSettings.debug()) {
                            this.info("GrimScaffold placed initial block at " + this.platformCenter.toShortString(), new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                        this.timer = 10;
                    } else if (this.scaffoldWaitTicks > 60) {
                        if (BepSettings.debug()) {
                            this.warning("GrimScaffold timeout", new Object[0]);
                        }

                        this.platformCenter = this.mc.player.blockPosition().below();
                        if (this.grimScaffold.isActive()) {
                            this.grimScaffold.toggle();
                        }

                        this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                        this.timer = 10;
                    }
                }
            }
        }
    }

    private boolean enteredState() {
        if (!this.stateEntered) {
            return false;
        } else {
            this.stateEntered = false;
            return true;
        }
    }

    private boolean hasSpaceBelow() {
        BlockPos playerPos = this.mc.player.blockPosition();
        return this.mc.level.getBlockState(playerPos.below()).canBeReplaced()
            && this.mc.level.getBlockState(playerPos.below(2)).canBeReplaced();
    }

    private void handleCenteringOnPlatform() {
        if (this.enteredState()) {
            if (this.grimScaffold != null && this.grimScaffold.isActive()) {
                this.grimScaffold.toggle();
                if (BepSettings.debug()) {
                    this.info("Disabled GrimScaffold for centering", new Object[0]);
                }
            }

            if (BepSettings.debug()) {
                this.info("Initiating centering on platform at " + this.platformCenter.toShortString(), new Object[0]);
            }
        }

        Vec3 centerTarget = Vec3.atCenterOf(this.platformCenter);
        Vec3 playerPos = this.mc.player.position();
        double deltaX = centerTarget.x - playerPos.x;
        double deltaZ = centerTarget.z - playerPos.z;
        double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
        if (distance < 0.2) {
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone != null) {
                baritone.getPathingBehavior().cancelEverything();
                baritone.getCommandManager().execute("cancel");
            }

            this.mc.options.keyUp.setDown(false);
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyLeft.setDown(false);
            this.mc.options.keyRight.setDown(false);
            this.mc.options.keyShift.setDown(false);
            if (BepSettings.debug()) {
                this.info("Successfully centered (distance: " + String.format("%.3f", distance) + ")", new Object[0]);
            }

            this.state = AutoRegear.RegearState.CREATING_INITIAL_PLATFORM;
            this.timer = 10;
        } else if (this.stateTickCounter <= 5) {
            IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritonex != null) {
                BaritoneHelper.runCommand("cancel");
                BaritoneHelper.runCommand(
                    "goto " + this.platformCenter.getX() + " " + (this.platformCenter.getY() + 1) + " " + this.platformCenter.getZ()
                );
                if (BepSettings.debug()) {
                    this.info("Baritone goto center - distance: " + String.format("%.2f", distance), new Object[0]);
                }
            }
        } else {
            IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
            boolean baritoneActive = baritonex != null && baritonex.getPathingBehavior().isPathing();
            if (!baritoneActive && this.stateTickCounter > 20) {
                if (BepSettings.debug()) {
                    this.info("Baritone not active, using manual movement", new Object[0]);
                }

                float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                float playerYaw = this.mc.player.getYRot();
                float yawDiff = Mth.wrapDegrees(targetYaw - playerYaw);
                if (Math.abs(yawDiff) > 5.0F) {
                    this.mc.player.setYRot(playerYaw + Math.signum(yawDiff) * 5.0F);
                }

                if (Math.abs(yawDiff) < 30.0F) {
                    if (distance > 0.5) {
                        this.mc.options.keyUp.setDown(true);
                    } else if (distance > 0.2) {
                        this.mc.options.keyUp.setDown(this.stateTickCounter % 3 == 0);
                    }
                }

                this.mc.options.keyShift.setDown(distance < 1.0);
            }

            if (this.stateTickCounter > 200) {
                if (BepSettings.debug()) {
                    this.warning("Centering timeout, proceeding anyway", new Object[0]);
                }

                if (baritonex != null) {
                    baritonex.getCommandManager().execute("cancel");
                }

                this.mc.options.keyUp.setDown(false);
                this.mc.options.keyDown.setDown(false);
                this.mc.options.keyLeft.setDown(false);
                this.mc.options.keyRight.setDown(false);
                this.mc.options.keyShift.setDown(false);
                this.state = AutoRegear.RegearState.CREATING_INITIAL_PLATFORM;
                this.timer = 10;
            }
        }
    }

    private void handleCreatingInitialPlatform() {
        if (this.enteredState()) {
            if (BepSettings.debug()) {
                this.info("Starting 2x2 platform construction at " + this.platformCenter.toShortString(), new Object[0]);
            }

            this.pendingBlocks.clear();
            this.placedBlocks.clear();
            this.currentBlockIndex = 0;
        }

        if (this.pendingBlocks.isEmpty() && this.timer == 0) {
            BlockPos[] platformBlocks = new BlockPos[]{
                this.platformCenter,
                this.platformCenter.offset(1, 0, 0),
                this.platformCenter.offset(0, 0, 1),
                this.platformCenter.offset(1, 0, 1)
            };

            for (BlockPos pos : platformBlocks) {
                BlockState state = this.mc.level.getBlockState(pos);
                if (!state.canBeReplaced() && !state.isAir()) {
                    this.placedBlocks.add(pos.immutable());
                    if (BepSettings.debug()) {
                        this.info("Block already exists at " + pos.toShortString(), new Object[0]);
                    }
                } else {
                    this.pendingBlocks.add(pos.immutable());
                    if (BepSettings.debug()) {
                        this.info("Need to place block at " + pos.toShortString(), new Object[0]);
                    }
                }
            }

            this.currentBlockIndex = 0;
            if (this.pendingBlocks.isEmpty()) {
                if (BepSettings.debug()) {
                    this.info("2x2 platform already complete", new Object[0]);
                }

                if (this.grimScaffold != null && this.grimScaffold.isActive()) {
                    this.grimScaffold.toggle();
                }

                this.state = this.nextStateAfterPlatform();
                this.timer = (Integer)this.placeDelay.get();
            } else {
                if (BepSettings.debug()) {
                    this.info("Need to place " + this.pendingBlocks.size() + " blocks for 2x2 platform", new Object[0]);
                }

                this.timer = (Integer)this.placeDelay.get();
            }
        } else if (this.timer <= 0) {
            if (this.currentBlockIndex < this.pendingBlocks.size()) {
                BlockPos posx = this.pendingBlocks.get(this.currentBlockIndex);
                BlockState currentState = this.mc.level.getBlockState(posx);
                if (!currentState.canBeReplaced() && !currentState.isAir()) {
                    if (BepSettings.debug()) {
                        this.info("Block placed at " + posx.toShortString(), new Object[0]);
                    }

                    if (!this.placedBlocks.contains(posx.immutable())) {
                        this.placedBlocks.add(posx.immutable());
                    }

                    this.currentBlockIndex++;
                    this.placementAttempts = 0;
                    this.timer = Math.max((Integer)this.placeDelay.get() / 4, 2);
                    return;
                }

                if (this.placementAttempts >= 10) {
                    if (BepSettings.debug()) {
                        this.warning("Failed to place block after 10 attempts at " + posx.toShortString() + ", skipping", new Object[0]);
                    }

                    this.currentBlockIndex++;
                    this.placementAttempts = 0;
                    this.timer = (Integer)this.placeDelay.get();
                    return;
                }

                if (this.placeBlock(posx)) {
                    if (BepSettings.debug()) {
                        this.info(
                            "Placing platform block "
                                + (this.currentBlockIndex + 1)
                                + "/"
                                + this.pendingBlocks.size()
                                + " at "
                                + posx.toShortString()
                                + " (attempt "
                                + (this.placementAttempts + 1)
                                + ")",
                            new Object[0]
                        );
                    }

                    this.placementAttempts++;
                    this.timer = (Integer)this.placeDelay.get();
                } else {
                    if (BepSettings.debug()) {
                        this.warning("Failed to send placement packet, retrying...", new Object[0]);
                    }

                    this.placementAttempts++;
                    this.timer = Math.max((Integer)this.placeDelay.get() / 2, 5);
                }
            } else {
                if (BepSettings.debug()) {
                    this.info("Verifying 2x2 platform completion...", new Object[0]);
                }

                BlockPos[] requiredBlocks = new BlockPos[]{
                    this.platformCenter,
                    this.platformCenter.offset(1, 0, 0),
                    this.platformCenter.offset(0, 0, 1),
                    this.platformCenter.offset(1, 0, 1)
                };
                boolean allPlaced = true;

                for (BlockPos posxx : requiredBlocks) {
                    if (this.mc.level.getBlockState(posxx).canBeReplaced() || this.mc.level.getBlockState(posxx).isAir()) {
                        if (BepSettings.debug()) {
                            this.warning("Missing block at " + posxx.toShortString(), new Object[0]);
                        }

                        allPlaced = false;
                    }
                }

                if (allPlaced) {
                    if (BepSettings.debug()) {
                        this.info("2x2 platform verified complete", new Object[0]);
                    }

                    if (this.grimScaffold != null && this.grimScaffold.isActive()) {
                        this.grimScaffold.toggle();
                    }

                    this.pendingBlocks.clear();
                    this.currentBlockIndex = 0;
                    Vec3 centerTarget = Vec3.atCenterOf(this.platformCenter);
                    Vec3 playerPos = this.mc.player.position();
                    double distance = Math.sqrt(
                        Math.pow(centerTarget.x - playerPos.x, 2.0) + Math.pow(centerTarget.z - playerPos.z, 2.0)
                    );
                    if (distance > 0.5 && (Boolean)this.createWalls.get()) {
                        if (BepSettings.debug()) {
                            this.info("Re-centering before walls (distance: " + String.format("%.2f", distance) + ")", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                        this.timer = 0;
                    } else {
                        this.state = this.nextStateAfterPlatform();
                        this.timer = (Integer)this.placeDelay.get();
                    }
                } else {
                    if (BepSettings.debug()) {
                        this.warning("Platform incomplete, restarting...", new Object[0]);
                    }

                    this.pendingBlocks.clear();
                    this.currentBlockIndex = 0;
                    this.timer = (Integer)this.placeDelay.get();
                }
            }
        }
    }

    private void handleCreatingWalls() {
        if (this.stateTickCounter == 1) {
            Vec3 centerTarget = Vec3.atCenterOf(this.platformCenter);
            Vec3 playerPos = this.mc.player.position();
            double distance = Math.sqrt(
                Math.pow(centerTarget.x - playerPos.x, 2.0) + Math.pow(centerTarget.z - playerPos.z, 2.0)
            );
            if (distance > 0.5) {
                if (BepSettings.debug()) {
                    this.warning("Not centered for wall construction, re-centering", new Object[0]);
                }

                this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                this.timer = 0;
                return;
            }
        }

        if (this.enteredState()) {
            if (BepSettings.debug()) {
                this.info("Starting wall construction" + (this.encapsule.get() ? " (Encapsule mode)" : ""), new Object[0]);
            }

            this.pendingBlocks.clear();
            this.currentBlockIndex = 0;
            this.wallLayer = 0;
        }

        if (this.pendingBlocks.isEmpty() && this.timer == 0) {
            List<BlockPos> layerPositions = new ArrayList<>();
            BlockPos[] wallPositions = new BlockPos[]{
                this.platformCenter.offset(-1, 1, 0),
                this.platformCenter.offset(-1, 1, 1),
                this.platformCenter.offset(0, 1, -1),
                this.platformCenter.offset(1, 1, -1),
                this.platformCenter.offset(2, 1, 0),
                this.platformCenter.offset(2, 1, 1),
                this.platformCenter.offset(0, 1, 2),
                this.platformCenter.offset(1, 1, 2)
            };
            if (!(Boolean)this.encapsule.get()) {
                for (BlockPos wallPos : wallPositions) {
                    BlockState wallState = this.mc.level.getBlockState(wallPos);
                    if (wallState.canBeReplaced() || wallState.isAir()) {
                        this.pendingBlocks.add(wallPos.immutable());
                    }
                }

                if (this.pendingBlocks.isEmpty()) {
                    if (BepSettings.debug()) {
                        this.info("Walls already complete", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.CLEARING_ECHEST_AREA;
                    this.timer = (Integer)this.placeDelay.get();
                    return;
                }
            } else {
                if (this.wallLayer == 0) {
                    for (BlockPos wallPosx : wallPositions) {
                        BlockState wallState = this.mc.level.getBlockState(wallPosx);
                        if (wallState.canBeReplaced() || wallState.isAir()) {
                            layerPositions.add(wallPosx.immutable());
                        }
                    }
                } else if (this.wallLayer == 1) {
                    for (BlockPos baseWall : wallPositions) {
                        BlockPos upperWall = baseWall.above();
                        BlockState wallState = this.mc.level.getBlockState(upperWall);
                        if (wallState.canBeReplaced() || wallState.isAir()) {
                            layerPositions.add(upperWall.immutable());
                        }
                    }
                } else {
                    if (this.wallLayer != 2) {
                        if (BepSettings.debug()) {
                            this.info("Encapsule construction complete", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.CLEARING_ECHEST_AREA;
                        this.timer = (Integer)this.placeDelay.get();
                        return;
                    }

                    BlockPos[] roofPositions = new BlockPos[]{
                        this.platformCenter.offset(0, 3, 0),
                        this.platformCenter.offset(1, 3, 0),
                        this.platformCenter.offset(0, 3, 1),
                        this.platformCenter.offset(1, 3, 1)
                    };

                    for (BlockPos roofPos : roofPositions) {
                        BlockState roofState = this.mc.level.getBlockState(roofPos);
                        if (roofState.canBeReplaced() || roofState.isAir()) {
                            layerPositions.add(roofPos.immutable());
                        }
                    }
                }

                if (layerPositions.isEmpty()) {
                    if (BepSettings.debug()) {
                        this.info("Layer " + (this.wallLayer + 1) + " already complete", new Object[0]);
                    }

                    this.wallLayer++;
                    this.timer = (Integer)this.placeDelay.get();
                    return;
                }

                this.pendingBlocks.addAll(layerPositions);
                if (BepSettings.debug()) {
                    this.info("Building layer " + (this.wallLayer + 1) + " with " + this.pendingBlocks.size() + " blocks", new Object[0]);
                }
            }

            this.currentBlockIndex = 0;
            if (BepSettings.debug()) {
                this.info("Placing " + this.pendingBlocks.size() + " blocks", new Object[0]);
            }

            this.timer = (Integer)this.placeDelay.get();
        } else if (this.timer <= 0) {
            if (this.currentBlockIndex < this.pendingBlocks.size()) {
                BlockPos pos = this.pendingBlocks.get(this.currentBlockIndex);
                BlockState currentState = this.mc.level.getBlockState(pos);
                if (!currentState.canBeReplaced() && !currentState.isAir()) {
                    String layerInfo = this.encapsule.get() ? " (Layer " + (this.wallLayer + 1) + ")" : "";
                    if (BepSettings.debug()) {
                        this.info("Block placed" + layerInfo + " at " + pos.toShortString(), new Object[0]);
                    }

                    if (!this.placedBlocks.contains(pos.immutable())) {
                        this.placedBlocks.add(pos.immutable());
                    }

                    this.currentBlockIndex++;
                    this.placementAttempts = 0;
                    this.timer = Math.max((Integer)this.placeDelay.get() / 3, 3);
                    return;
                }

                if (this.placementAttempts >= 10) {
                    if (BepSettings.debug()) {
                        this.warning("Failed to place wall block after 10 attempts at " + pos.toShortString() + ", skipping", new Object[0]);
                    }

                    this.currentBlockIndex++;
                    this.placementAttempts = 0;
                    this.timer = (Integer)this.placeDelay.get();
                    return;
                }

                if (this.placeBlock(pos)) {
                    String layerInfox = this.encapsule.get() ? " (Layer " + (this.wallLayer + 1) + ")" : "";
                    if (BepSettings.debug()) {
                        this.info(
                            "Placing block "
                                + (this.currentBlockIndex + 1)
                                + "/"
                                + this.pendingBlocks.size()
                                + layerInfox
                                + " at "
                                + pos.toShortString()
                                + " (attempt "
                                + (this.placementAttempts + 1)
                                + ")",
                            new Object[0]
                        );
                    }

                    this.placementAttempts++;
                    this.timer = (Integer)this.placeDelay.get();
                } else {
                    if (BepSettings.debug()) {
                        this.warning("Failed block placement packet, retrying...", new Object[0]);
                    }

                    this.placementAttempts++;
                    this.timer = Math.max((Integer)this.placeDelay.get() / 2, 5);
                }
            } else {
                this.placementAttempts = 0;
                if ((Boolean)this.encapsule.get() && this.wallLayer < 2) {
                    if (BepSettings.debug()) {
                        this.info("Layer " + (this.wallLayer + 1) + " complete, moving to next layer", new Object[0]);
                    }

                    this.wallLayer++;
                    this.pendingBlocks.clear();
                    this.currentBlockIndex = 0;
                    this.timer = (Integer)this.placeDelay.get();
                } else {
                    if (BepSettings.debug()) {
                        this.info(this.encapsule.get() ? "Encapsule construction complete" : "Wall construction complete", new Object[0]);
                    }

                    this.pendingBlocks.clear();
                    this.currentBlockIndex = 0;
                    this.state = AutoRegear.RegearState.CLEARING_ECHEST_AREA;
                    this.timer = (Integer)this.placeDelay.get();
                }
            }
        }
    }

    private void handleClearingEchestArea() {
        BlockPos[] clearPositions = new BlockPos[]{
            this.platformCenter.offset(0, 1, 0),
            this.platformCenter.offset(1, 1, 0),
            this.platformCenter.offset(0, 1, 1),
            this.platformCenter.offset(1, 1, 1)
        };
        if (this.currentClearingPos != null) {
            BlockState blockState = this.mc.level.getBlockState(this.currentClearingPos);
            if (!blockState.isAir() && !blockState.canBeReplaced() && blockState.getBlock() != Blocks.ENDER_CHEST) {
                Vec3 targetVec = Vec3.atCenterOf(this.currentClearingPos);
                float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), targetVec);
                this.mc.player.setYRot(rotations[0]);
                this.mc.player.setXRot(rotations[1]);
                if (this.clearingProgress == 0) {
                    this.mc.gameMode.startDestroyBlock(this.currentClearingPos, Direction.UP);
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    this.clearingProgress++;
                } else {
                    this.mc.gameMode.continueDestroyBlock(this.currentClearingPos, Direction.UP);
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    this.clearingProgress++;
                }

                if (this.clearingProgress > 600) {
                    if (BepSettings.debug()) {
                        this.warning("Block clearing timeout after 30 seconds at " + this.currentClearingPos.toShortString(), new Object[0]);
                    }

                    this.currentClearingPos = null;
                    this.clearingProgress = 0;
                    this.timer = 2;
                }

                this.timer = 0;
            } else {
                if (BepSettings.debug()) {
                    this.info("Block cleared at " + this.currentClearingPos.toShortString(), new Object[0]);
                }

                this.currentClearingPos = null;
                this.clearingProgress = 0;
                this.timer = 2;
            }
        } else {
            for (BlockPos pos : clearPositions) {
                BlockState blockState = this.mc.level.getBlockState(pos);
                if (!blockState.isAir() && !blockState.canBeReplaced() && blockState.getBlock() != Blocks.ENDER_CHEST) {
                    this.currentClearingPos = pos;
                    this.clearingProgress = 0;
                    if (BepSettings.debug()) {
                        this.info("Clearing " + blockState.getBlock().getName().getString() + " at " + pos.toShortString(), new Object[0]);
                    }

                    return;
                }
            }

            if (BepSettings.debug()) {
                this.info("2x2 area cleared for ender chest placement", new Object[0]);
            }

            this.currentClearingPos = null;
            this.clearingProgress = 0;
            this.state = AutoRegear.RegearState.ROTATING_FOR_ECHEST;
            this.timer = (Integer)this.placeDelay.get();
        }
    }

    private void handleRotatingForEchest() {
        this.echestPos = this.platformCenter.offset(1, 1, 1);
        if (this.mc.level.getBlockState(this.echestPos).getBlock() == Blocks.ENDER_CHEST) {
            if (BepSettings.debug()) {
                this.info("Ender chest already present", new Object[0]);
            }

            this.state = AutoRegear.RegearState.OPENING_ECHEST;
            this.timer = BepSettings.containerOpenDelay();
        } else {
            if (this.stateTickCounter == 1) {
                Vec3 targetCenter = Vec3.atCenterOf(this.platformCenter);
                Vec3 playerPos = this.mc.player.position();
                double distance = Math.sqrt(
                    Math.pow(targetCenter.x - playerPos.x, 2.0) + Math.pow(targetCenter.z - playerPos.z, 2.0)
                );
                if (distance > 0.5) {
                    if (BepSettings.debug()) {
                        this.warning("Player drifted from center before placing enderchest, re-centering", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.CENTERING_ON_PLATFORM;
                    this.timer = 0;
                    return;
                }
            }

            if (this.managedPlace()) {
                this.state = AutoRegear.RegearState.PLACING_ECHEST;
                this.timer = 0;
            } else if (this.stateTickCounter > 40) {
                if (BepSettings.debug()) {
                    this.info("Rotation timeout, placing anyway", new Object[0]);
                }

                this.state = AutoRegear.RegearState.PLACING_ECHEST;
                this.timer = 2;
            } else {
                BlockPos groundPos = this.echestPos.below();
                Vec3 groundCenter = Vec3.atLowerCornerOf(groundPos).add(0.5, 0.5, 0.5);
                Vec3 eyePos = this.mc.player.getEyePosition();
                Vec3 lookVec = groundCenter.subtract(eyePos);
                double deltaX = lookVec.x;
                double deltaY = lookVec.y;
                double deltaZ = lookVec.z;
                double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                float yawDiff = Math.abs(Mth.wrapDegrees(this.mc.player.getYRot() - targetYaw));
                float pitchDiff = Math.abs(this.mc.player.getXRot() - targetPitch);
                if (yawDiff < 5.0F && pitchDiff < 5.0F) {
                    if (BepSettings.debug()) {
                        this.info("Rotation complete for ender chest", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.PLACING_ECHEST;
                    this.timer = 2;
                } else {
                    Rotations.rotate(targetYaw, targetPitch, 50);
                }
            }
        }
    }

    private void handlePlacingEchest() {
        if (this.placementAttempts > 15) {
            this.abandonEchest("Ender chest failed to place after %s attempts - finishing the regear without restocking.", 15);
        } else {
            this.mc.options.keyShift.setDown(false);
            if (this.managedPlace()) {
                this.placeEchestManaged();
            } else {
                int targetHotbarSlot = (Integer)this.eChestHotbarSlot.get();
                ItemStack currentStack = this.mc.player.getInventory().getItem(targetHotbarSlot);
                if (currentStack.getItem() != Items.ENDER_CHEST) {
                    int eChestSlot = InvUtils.find(new Item[]{Items.ENDER_CHEST}).slot();
                    if (eChestSlot == -1) {
                        this.abandonEchest("No ender chest in the inventory - finishing the regear without restocking.");
                    } else if (this.stageToHotbar(eChestSlot, targetHotbarSlot)) {
                        if (BepSettings.debug()) {
                            this.info("Moving ender chest to hotbar slot " + targetHotbarSlot, new Object[0]);
                        }

                        this.timer = BepSettings.containerClickDelay();
                    }
                } else {
                    if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != targetHotbarSlot) {
                        ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(targetHotbarSlot);
                    }

                    BlockPos groundPos = this.echestPos.below();
                    if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                        this.abandonEchest("No solid ground under the ender chest spot - finishing the regear without restocking.");
                    } else {
                        BlockHitResult placeHit = new BlockHitResult(
                            Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5), Direction.UP, groundPos, false
                        );
                        this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, placeHit);
                        if (BepSettings.debug()) {
                            this.info("Placing ender chest", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.WAIT_ECHEST_PLACE;
                        this.timer = BepSettings.containerOpenDelay();
                        this.placementAttempts++;
                    }
                }
            }
        }
    }

    private void placeEchestManaged() {
        int slot = this.managedSlot((Integer)this.eChestHotbarSlot.get(), stack -> stack.getItem() == Items.ENDER_CHEST);
        if (slot == -1) {
            int eChestSlot = InvUtils.find(new Item[]{Items.ENDER_CHEST}).slot();
            if (eChestSlot == -1) {
                this.abandonEchest("No ender chest in the inventory - finishing the regear without restocking.");
            } else {
                if (!this.deepManaged()) {
                    if (!this.stageToHotbar(eChestSlot, (Integer)this.eChestHotbarSlot.get())) {
                        return;
                    }

                    if (BepSettings.debug()) {
                        this.info("Moving ender chest to hotbar slot " + this.eChestHotbarSlot.get(), new Object[0]);
                    }

                    this.timer = BepSettings.containerClickDelay();
                } else if (this.aimTimedOut()) {
                    this.placementAttempts++;
                }
            }
        } else {
            BlockPos groundPos = this.echestPos.below();
            if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                this.abandonEchest("No solid ground under the ender chest spot - finishing the regear without restocking.");
            } else {
                float[] look = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), Vec3.atCenterOf(this.echestPos));
                if (!this.placeContainerManaged(this.echestPos, slot, this.chestStates(Direction.fromYRot(look[0]).getOpposite()))) {
                    if (this.aimTimedOut()) {
                        if (BepSettings.debug()) {
                            this.warning("Ender chest placement did not go out, retrying", new Object[0]);
                        }

                        this.placementAttempts++;
                        this.dropAim();
                    }
                } else {
                    if (BepSettings.debug()) {
                        this.info("Placing ender chest", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.WAIT_ECHEST_PLACE;
                    this.timer = BepSettings.containerOpenDelay();
                    this.placementAttempts++;
                }
            }
        }
    }

    private void abandonEchest(String message, Object... args) {
        this.error(message, args);
        this.dropAim();
        this.emptyRunSuppressed = true;
        this.runStartCounts = null;
        this.placementAttempts = 0;
        this.categoryIndex = this.categoriesToProcess.size();
        this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
        this.timer = 0;
    }

    private void handleWaitEchestPlace() {
        if (this.mc.level.getBlockState(this.echestPos).getBlock() == Blocks.ENDER_CHEST) {
            if (BepSettings.debug()) {
                this.info("Ender chest placed successfully", new Object[0]);
            }

            this.state = AutoRegear.RegearState.OPENING_ECHEST;
            this.timer = BepSettings.containerOpenDelay();
            this.placementAttempts = 0;
        } else if (this.placementAttempts > 15) {
            this.abandonEchest("Ender chest failed to place after %s attempts - finishing the regear without restocking.", 15);
        } else {
            if (BepSettings.debug()) {
                this.warning("Ender chest not detected, retrying placement...", new Object[0]);
            }

            this.state = AutoRegear.RegearState.PLACING_ECHEST;
            this.timer = (Integer)this.placeDelay.get();
        }
    }

    private void handleOpeningEchest() {
        if (!this.walkToEchestStand()) {
            if (this.mc.level.getBlockState(this.echestPos).getBlock() != Blocks.ENDER_CHEST) {
                if (BepSettings.debug()) {
                    this.warning("Ender chest missing, re-placing", new Object[0]);
                }

                this.state = AutoRegear.RegearState.ROTATING_FOR_ECHEST;
                this.timer = (Integer)this.placeDelay.get();
            } else if (this.managedPlace()) {
                if (!this.openContainerManaged(this.echestPos, this.enderSession)) {
                    if (this.aimTimedOut()) {
                        this.dropAim();
                    }
                } else {
                    this.state = AutoRegear.RegearState.TAKING_SHULKER;
                    this.transferStep = 0;
                    this.timer = BepSettings.containerOpenDelay();
                    if (BepSettings.debug()) {
                        this.info("Opening ender chest", new Object[0]);
                    }
                }
            } else {
                BlockHitResult hit = this.blockHit(this.echestPos, this.mc.player.getEyePosition());
                if (hit != null && this.lookAtReal(hit.getLocation())) {
                    if (this.ecAlignTicks++ >= 1) {
                        if (this.interactOpen(
                            this.enderSession, this.echestPos, () -> this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit)
                        )) {
                            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                            this.state = AutoRegear.RegearState.TAKING_SHULKER;
                            this.transferStep = 0;
                            this.timer = BepSettings.containerOpenDelay();
                            if (BepSettings.debug()) {
                                this.info("Opening ender chest", new Object[0]);
                            }
                        }
                    }
                } else {
                    this.ecAlignTicks = 0;
                }
            }
        }
    }

    private boolean walkToEchestStand() {
        BlockPos standPos = this.echestPos.offset(-1, -1, 0);
        Vec3 targetCenter = Vec3.atCenterOf(standPos.above());
        Vec3 playerPos = this.mc.player.position();
        double distance = Math.sqrt(
            Math.pow(targetCenter.x - playerPos.x, 2.0) + Math.pow(targetCenter.z - playerPos.z, 2.0)
        );
        if (distance > 0.3 && this.stateTickCounter < 40) {
            if (this.enteredState()) {
                try {
                    IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                    if (baritone != null) {
                        baritone.getCustomGoalProcess().setGoalAndPath(new GoalBlock(standPos.above()));
                        if (BepSettings.debug()) {
                            this.info("Walking to ender chest", new Object[0]);
                        }
                    }
                } catch (Exception var7) {
                    if (BepSettings.debug()) {
                        this.warning("Failed to use baritone for positioning: " + var7.getMessage(), new Object[0]);
                    }
                }
            }

            this.ecAlignTicks = 0;
            return true;
        } else if (!this.settledForInventoryClick()) {
            this.ecAlignTicks = 0;
            return true;
        } else {
            return false;
        }
    }

    private void handleTakingShulker() {
        if (!(this.openedMenu(this.enderSession) instanceof ChestMenu handler)) {
            if (!this.enderSession.active() && this.state != AutoRegear.RegearState.PAUSED) {
                this.ecOpenFailures++;
                if (this.ecOpenFailures >= 5) {
                    if (BepSettings.debug()) {
                        this.error("Ender chest won't open after " + this.ecOpenFailures + " attempts, finishing up", new Object[0]);
                    }

                    this.ecOpenFailures = 0;
                    this.categoryIndex = this.categoriesToProcess.size();
                    this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
                    this.timer = 0;
                    return;
                }

                if (BepSettings.debug()) {
                    this.error("Failed to open ender chest, retrying (" + this.ecOpenFailures + "/5)", new Object[0]);
                }

                this.state = AutoRegear.RegearState.OPENING_ECHEST;
                this.timer = BepSettings.containerOpenDelay();
            }
        } else {
            this.ecOpenFailures = 0;
            if (this.prepareEnderTransfer(handler)) {
                AutoRegear.RestockCategory category = this.currentCategory();
                if (category == null) {
                    if (this.closeEnder()) {
                        this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
                        this.timer = 0;
                    }
                } else {
                    String targetType = category.name().toLowerCase();
                    if (this.transferStep == 0) {
                        this.shulkerEnderSlot = -1;

                        for (int slot = 0; slot < handler.getRowCount() * 9; slot++) {
                            ItemStack stack = handler.getSlot(slot).getItem();
                            if (this.isShulkerBox(stack.getItem())) {
                                ItemContainerContents container = (ItemContainerContents)stack.get(DataComponents.CONTAINER);
                                if (container != null) {
                                    boolean hasTargetItem = false;

                                    for (ItemStack contentStack : container.nonEmptyItemCopyStream().toList()) {
                                        if (this.matchesCategory(category, contentStack)) {
                                            hasTargetItem = true;
                                            break;
                                        }
                                    }

                                    if (hasTargetItem) {
                                        String shulkerId = targetType + "_slot_" + slot;
                                        if (!this.processedShulkers.contains(shulkerId)) {
                                            this.shulkerEnderSlot = slot;
                                            if (BepSettings.debug()) {
                                                this.info("Found " + targetType + " shulker in ender chest slot " + slot, new Object[0]);
                                            }
                                            break;
                                        }

                                        if (BepSettings.debug()) {
                                            this.info("Skipping already processed " + targetType + " shulker at slot " + slot, new Object[0]);
                                        }
                                    }
                                }
                            }
                        }

                        if (this.shulkerEnderSlot == -1) {
                            if (BepSettings.debug()) {
                                this.warning("No more unprocessed " + targetType + " shulkers found in ender chest", new Object[0]);
                            }

                            if (!this.closeEnder()) {
                                return;
                            }

                            this.categoryIndex++;
                            this.skipSatisfiedCategories();
                            if (this.currentCategory() != null) {
                                this.state = AutoRegear.RegearState.OPENING_ECHEST;
                            } else {
                                this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
                            }

                            this.timer = BepSettings.containerOpenDelay();
                            return;
                        }

                        int pinned = (Integer)this.shulkerHotbarSlot.get();
                        if (!this.mc.player.getInventory().getItem(pinned).isEmpty()) {
                            int free = -1;

                            for (int i = 9; i < 36 && free < 0; i++) {
                                if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                                    free = i;
                                }
                            }

                            for (int ix = 0; ix < 9 && free < 0; ix++) {
                                if (ix != pinned && this.mc.player.getInventory().getItem(ix).isEmpty()) {
                                    free = ix;
                                }
                            }

                            if (free >= 0) {
                                int freeMenuSlot = handler.getRowCount() * 9 + (free < 9 ? 27 + free : free - 9);
                                if (!this.enderClick(freeMenuSlot, pinned, ContainerInput.SWAP)) {
                                    return;
                                }

                                this.timer = BepSettings.containerClickDelay();
                                return;
                            }
                        }

                        if (!this.enderClick(this.shulkerEnderSlot, pinned, ContainerInput.SWAP)) {
                            return;
                        }

                        this.processedShulkers.add(targetType + "_slot_" + this.shulkerEnderSlot);
                        this.timer = BepSettings.containerClickDelay() * 2;
                        this.transferStep = 1;
                    } else if (this.transferStep == 1) {
                        ItemStack hotbarStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                        if (!this.isShulkerBox(hotbarStack.getItem())) {
                            if (BepSettings.debug()) {
                                this.warning("Shulker swap failed, retrying...", new Object[0]);
                            }

                            this.processedShulkers.remove(targetType + "_slot_" + this.shulkerEnderSlot);
                            this.transferStep = 0;
                            this.timer = BepSettings.containerClickDelay();
                            return;
                        }

                        if (BepSettings.debug()) {
                            this.info("Took " + targetType + " shulker from ender chest", new Object[0]);
                        }

                        if (!this.closeEnder()) {
                            return;
                        }

                        this.state = AutoRegear.RegearState.WAIT_SHULKER_TAKEN;
                        this.timer = BepSettings.containerClickDelay();
                    }
                }
            }
        }
    }

    private void handleWaitShulkerTaken() {
        if (!this.enderSession.active() || this.closeEnder()) {
            ItemStack hotbarStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
            if (!this.isShulkerBox(hotbarStack.getItem())) {
                if (BepSettings.debug()) {
                    this.error("Shulker not in hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
                }

                this.state = AutoRegear.RegearState.OPENING_ECHEST;
                this.timer = BepSettings.containerOpenDelay();
            } else {
                String targetType = this.currentCategory() != null ? this.currentCategory().name().toLowerCase() : "unknown";
                if (BepSettings.debug()) {
                    this.info(targetType + " shulker confirmed in hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
                }

                this.state = AutoRegear.RegearState.POSITIONING_FOR_SHULKER;
                this.timer = 0;
                this.placementAttempts = 0;
            }
        }
    }

    private void handlePositioningForShulker() {
        if (this.stateTickCounter == 1) {
            if (BepSettings.debug()) {
                this.info("Positioning for shulker placement", new Object[0]);
            }

            if (this.bepMine != null && this.bepMine.isActive()) {
                this.bepMine.toggle();
                this.bepMineWasActive = true;
                if (BepSettings.debug()) {
                    this.info("Disabled BepMine for shulker operations", new Object[0]);
                }
            }
        }

        Vec3 targetCenter = Vec3.atCenterOf(this.platformCenter);
        Vec3 playerPos = this.mc.player.position();
        double deltaX = targetCenter.x - playerPos.x;
        double deltaZ = targetCenter.z - playerPos.z;
        double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
        if (horizontalDistance < 0.2) {
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone != null) {
                baritone.getPathingBehavior().cancelEverything();
                baritone.getCommandManager().execute("cancel");
            }

            this.mc.options.keyUp.setDown(false);
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyLeft.setDown(false);
            this.mc.options.keyRight.setDown(false);
            this.mc.options.keyShift.setDown(false);
            if (BepSettings.debug()) {
                this.info("Centered for shulker (distance: " + String.format("%.3f", horizontalDistance) + ")", new Object[0]);
            }

            this.state = AutoRegear.RegearState.ROTATING_FOR_SHULKER;
            this.timer = 10;
        } else if (this.stateTickCounter <= 5) {
            IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritonex != null) {
                BaritoneHelper.runCommand("cancel");
                BaritoneHelper.runCommand(
                    "goto " + this.platformCenter.getX() + " " + (this.platformCenter.getY() + 1) + " " + this.platformCenter.getZ()
                );
                if (BepSettings.debug()) {
                    this.info("Baritone goto for shulker - distance: " + String.format("%.2f", horizontalDistance), new Object[0]);
                }
            }
        } else {
            IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
            boolean baritoneActive = baritonex != null && baritonex.getPathingBehavior().isPathing();
            if (!baritoneActive && this.stateTickCounter > 20) {
                if (BepSettings.debug()) {
                    this.info("Using manual movement for shulker positioning", new Object[0]);
                }

                float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                float playerYaw = this.mc.player.getYRot();
                float yawDiff = Mth.wrapDegrees(targetYaw - playerYaw);
                if (Math.abs(yawDiff) > 5.0F) {
                    this.mc.player.setYRot(playerYaw + Math.signum(yawDiff) * 5.0F);
                }

                if (Math.abs(yawDiff) < 30.0F) {
                    if (horizontalDistance > 0.5) {
                        this.mc.options.keyUp.setDown(true);
                    } else if (horizontalDistance > 0.2) {
                        this.mc.options.keyUp.setDown(this.stateTickCounter % 3 == 0);
                    }
                }

                this.mc.options.keyShift.setDown(horizontalDistance < 1.0);
            }

            if (this.stateTickCounter > 150) {
                if (BepSettings.debug()) {
                    this.warning("Shulker positioning timeout", new Object[0]);
                }

                if (baritonex != null) {
                    baritonex.getCommandManager().execute("cancel");
                }

                this.mc.options.keyUp.setDown(false);
                this.mc.options.keyShift.setDown(false);
                this.state = AutoRegear.RegearState.ROTATING_FOR_SHULKER;
                this.timer = 10;
            }
        }
    }

    private void handleRotatingForShulker() {
        this.shulkerPlacePos = this.platformCenter.offset(1, 1, 0);
        BlockState shulkerPosState = this.mc.level.getBlockState(this.shulkerPlacePos);
        if (!shulkerPosState.isAir() && !shulkerPosState.canBeReplaced() && !(shulkerPosState.getBlock() instanceof ShulkerBoxBlock)) {
            if (BepSettings.debug()) {
                this.info("Block at shulker position needs to be cleared: " + shulkerPosState.getBlock().getName().getString(), new Object[0]);
            }

            Vec3 blockCenter = Vec3.atCenterOf(this.shulkerPlacePos);
            float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), blockCenter);
            this.mc.player.setYRot(rotations[0]);
            this.mc.player.setXRot(rotations[1]);
            if (this.stateTickCounter == 1) {
                this.mc.gameMode.startDestroyBlock(this.shulkerPlacePos, Direction.UP);
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            } else {
                this.mc.gameMode.continueDestroyBlock(this.shulkerPlacePos, Direction.UP);
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            }

            if (this.stateTickCounter > 300 && BepSettings.debug()) {
                this.warning("Block clearing timeout at shulker position", new Object[0]);
            }
        } else if (this.mc.level.getBlockState(this.shulkerPlacePos).getBlock() instanceof ShulkerBoxBlock) {
            if (BepSettings.debug()) {
                this.info("Shulker already present", new Object[0]);
            }

            this.state = AutoRegear.RegearState.OPENING_SHULKER;
            this.timer = BepSettings.containerOpenDelay();
        } else if (this.managedPlace()) {
            this.state = AutoRegear.RegearState.PLACING_SHULKER;
            this.timer = 0;
        } else if (this.stateTickCounter > 40) {
            if (BepSettings.debug()) {
                this.info("Rotation timeout, placing anyway", new Object[0]);
            }

            this.state = AutoRegear.RegearState.PLACING_SHULKER;
            this.timer = 2;
        } else {
            BlockPos groundPos = this.shulkerPlacePos.below();
            Vec3 groundCenter = Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5);
            Vec3 eyePos = this.mc.player.getEyePosition();
            Vec3 lookVec = groundCenter.subtract(eyePos);
            double deltaX = lookVec.x;
            double deltaY = lookVec.y;
            double deltaZ = lookVec.z;
            double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
            float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
            float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
            float yawDiff = Math.abs(Mth.wrapDegrees(this.mc.player.getYRot() - targetYaw));
            float pitchDiff = Math.abs(this.mc.player.getXRot() - targetPitch);
            this.mc.player.setYRot(targetYaw);
            this.mc.player.setXRot(targetPitch);
            if (yawDiff < 5.0F && pitchDiff < 5.0F) {
                if (BepSettings.debug()) {
                    this.info("Rotation complete for shulker", new Object[0]);
                }

                this.state = AutoRegear.RegearState.PLACING_SHULKER;
                this.timer = 2;
            } else {
                Rotations.rotate(targetYaw, targetPitch, 50);
            }
        }
    }

    private void handlePlacingShulker() {
        if (this.placementAttempts > 15) {
            if (BepSettings.debug()) {
                this.error("Failed to place shulker after 15 attempts", new Object[0]);
            }

            this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
            this.placementAttempts = 0;
        } else {
            if (this.bepMine != null && this.bepMine.isActive()) {
                this.bepMine.toggle();
                this.bepMineWasActive = true;
                if (BepSettings.debug()) {
                    this.info("Disabled BepMine to prevent shulker mining", new Object[0]);
                }
            }

            this.mc.options.keyShift.setDown(false);
            if (this.managedPlace()) {
                this.placeShulkerManaged();
            } else {
                ItemStack shulkerStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                if (!this.isShulkerBox(shulkerStack.getItem())) {
                    if (BepSettings.debug()) {
                        this.error("No shulker in hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.OPENING_ECHEST;
                    this.placementAttempts = 0;
                } else {
                    if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != (Integer)this.shulkerHotbarSlot.get()) {
                        ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot((Integer)this.shulkerHotbarSlot.get());
                    }

                    BlockPos groundPos = this.shulkerPlacePos.below();
                    BlockState shulkerPosState = this.mc.level.getBlockState(this.shulkerPlacePos);
                    if (!shulkerPosState.isAir() && !shulkerPosState.canBeReplaced()) {
                        if (BepSettings.debug()) {
                            this.warning("Shulker position blocked, going back to rotation/clearing", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.ROTATING_FOR_SHULKER;
                        this.timer = 2;
                    } else if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                        if (BepSettings.debug()) {
                            this.error("No solid ground for shulker at " + this.shulkerPlacePos, new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                        this.placementAttempts = 0;
                    } else {
                        Vec3 groundCenter = Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5);
                        Vec3 eyePos = this.mc.player.getEyePosition();
                        Vec3 lookVec = groundCenter.subtract(eyePos);
                        double deltaX = lookVec.x;
                        double deltaY = lookVec.y;
                        double deltaZ = lookVec.z;
                        double horizontalDist = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                        float targetYaw = (float)Math.toDegrees(Math.atan2(-deltaX, deltaZ));
                        float targetPitch = (float)Math.toDegrees(Math.atan2(-deltaY, horizontalDist));
                        this.mc.player.setYRot(targetYaw);
                        this.mc.player.setXRot(targetPitch);
                        BlockHitResult placeHit = new BlockHitResult(
                            Vec3.atLowerCornerOf(groundPos).add(0.5, 1.0, 0.5), Direction.UP, groundPos, false
                        );
                        this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, placeHit);
                        if (BepSettings.debug()) {
                            this.info("Placing shulker", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.WAIT_SHULKER_PLACE;
                        this.timer = (Integer)this.placeDelay.get();
                        this.placementAttempts++;
                    }
                }
            }
        }
    }

    private void placeShulkerManaged() {
        Predicate<ItemStack> isShulker = stack -> this.isShulkerBox(stack.getItem());
        int slot = this.managedSlot((Integer)this.shulkerHotbarSlot.get(), isShulker);
        if (slot == -1 && this.deepManaged() && InvUtils.find(isShulker).found()) {
            if (this.aimTimedOut()) {
                this.placementAttempts++;
            }
        } else if (slot != -1 && this.mc.player.getInventory().getItem(slot).getItem() instanceof BlockItem shulkerItem) {
            BlockState shulkerPosState = this.mc.level.getBlockState(this.shulkerPlacePos);
            if (!shulkerPosState.isAir() && !shulkerPosState.canBeReplaced()) {
                if (BepSettings.debug()) {
                    this.warning("Shulker position blocked, going back to rotation/clearing", new Object[0]);
                }

                this.dropAim();
                this.state = AutoRegear.RegearState.ROTATING_FOR_SHULKER;
                this.timer = 2;
            } else {
                BlockPos groundPos = this.shulkerPlacePos.below();
                if (!this.mc.level.getBlockState(groundPos).isRedstoneConductor(this.mc.level, groundPos)) {
                    if (BepSettings.debug()) {
                        this.error("No solid ground for shulker at " + this.shulkerPlacePos, new Object[0]);
                    }

                    this.dropAim();
                    this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                    this.placementAttempts = 0;
                } else {
                    BlockState desired = (BlockState)shulkerItem.getBlock().defaultBlockState().setValue(ShulkerBoxBlock.FACING, Direction.UP);
                    if (!this.placeContainerManaged(this.shulkerPlacePos, slot, List.of(desired))) {
                        if (this.aimTimedOut()) {
                            if (BepSettings.debug()) {
                                this.warning("Shulker placement did not go out, retrying", new Object[0]);
                            }

                            this.placementAttempts++;
                            this.dropAim();
                        }
                    } else {
                        if (BepSettings.debug()) {
                            this.info("Placing shulker", new Object[0]);
                        }

                        this.state = AutoRegear.RegearState.WAIT_SHULKER_PLACE;
                        this.timer = (Integer)this.placeDelay.get();
                        this.placementAttempts++;
                    }
                }
            }
        } else {
            if (BepSettings.debug()) {
                this.error("No shulker in hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
            }

            this.dropAim();
            this.state = AutoRegear.RegearState.OPENING_ECHEST;
            this.placementAttempts = 0;
        }
    }

    private void handleWaitShulkerPlace() {
        if (this.mc.level.getBlockState(this.shulkerPlacePos).getBlock() instanceof ShulkerBoxBlock) {
            if (BepSettings.debug()) {
                this.info("Shulker placed successfully", new Object[0]);
            }

            this.state = AutoRegear.RegearState.OPENING_SHULKER;
            this.timer = BepSettings.containerOpenDelay();
            this.placementAttempts = 0;
        } else if (this.placementAttempts > 15) {
            if (BepSettings.debug()) {
                this.error("Shulker failed to place after 15 attempts", new Object[0]);
            }

            this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
            this.placementAttempts = 0;
        } else {
            if (BepSettings.debug()) {
                this.warning("Shulker not detected, retrying placement...", new Object[0]);
            }

            this.state = AutoRegear.RegearState.PLACING_SHULKER;
            this.timer = (Integer)this.placeDelay.get();
        }
    }

    private void handleOpeningShulker() {
        this.transferMenu = null;
        this.resetElytraExchange();
        this.mc.options.keyShift.setDown(false);
        if (this.managedPlace()) {
            if (!this.openContainerManaged(this.shulkerPlacePos, this.shulkerSession)) {
                if (this.aimTimedOut()) {
                    this.dropAim();
                }
            } else {
                this.state = AutoRegear.RegearState.TRANSFERRING_ITEMS;
                this.transferSlotIndex = 0;
                this.transferStep = 0;
                this.timer = BepSettings.containerOpenDelay();
                if (BepSettings.debug()) {
                    this.info("Opening shulker", new Object[0]);
                }
            }
        } else {
            BlockHitResult face = PlacementUtils.getAirPlaceHit(this.shulkerPlacePos, 4.5);
            if (face != null && this.aimedAt(face.getLocation()) && GrimUtils.sentAimHitsBlock(this.shulkerPlacePos)) {
                BlockHitResult hit = new BlockHitResult(face.getLocation(), face.getDirection(), this.shulkerPlacePos, false);
                if (this.interactOpen(
                    this.shulkerSession, this.shulkerPlacePos, () -> this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit)
                )) {
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    this.dropAim();
                    this.state = AutoRegear.RegearState.TRANSFERRING_ITEMS;
                    this.transferSlotIndex = 0;
                    this.transferStep = 0;
                    this.timer = BepSettings.containerOpenDelay();
                    if (BepSettings.debug()) {
                        this.info("Opening shulker", new Object[0]);
                    }
                }
            }
        }
    }

    private void handleTransferringItems() {
        AbstractContainerMenu opened = this.openedMenu(this.shulkerSession);
        if (opened == null) {
            if (!this.shulkerSession.active() && this.state != AutoRegear.RegearState.PAUSED) {
                if (BepSettings.debug()) {
                    this.error("Failed to open shulker - screen didn't appear", new Object[0]);
                }

                this.state = AutoRegear.RegearState.OPENING_SHULKER;
                this.timer = BepSettings.containerOpenDelay();
            }
        } else if (!(opened instanceof ShulkerBoxMenu menu)) {
            this.pauseInventoryTransfer("Expected the original shulker menu.");
        } else if (menu.getStateId() != 0) {
            this.transferMenu = menu;
            if (this.transferStep > 0 && !this.elytraExchangeMatches()) {
                if (menu.getCarried().isEmpty()) {
                    this.resetElytraExchange();
                    this.transferSlotIndex = 0;
                    this.timer = BepSettings.containerClickDelay();
                    if (BepSettings.debug()) {
                        this.warning("Elytra exchange corrected, rescanning the shulker", new Object[0]);
                    }
                } else {
                    this.pauseInventoryTransfer("Elytra exchange cursor or slots changed.");
                }
            } else if (this.transferStep == 0 && !menu.getCarried().isEmpty()) {
                this.pauseInventoryTransfer("Unexpected item on the cursor.");
            } else if (this.settledForInventoryClick()) {
                AutoRegear.RestockCategory category = this.currentCategory();
                if (this.transferStep == 0 && category == null) {
                    if (this.closeShulker()) {
                        this.state = AutoRegear.RegearState.BREAKING_SHULKER;
                        this.timer = (Integer)this.breakDelay.get();
                        this.transferStep = 0;
                    }
                } else {
                    String itemType = category != null ? category.name().toLowerCase() : "elytra";
                    if (this.transferStep == 0 && this.isCategorySatisfied(category)) {
                        if (BepSettings.debug()) {
                            this.info("Restock goal reached for " + itemType + ", stopping transfer", new Object[0]);
                        }

                        if (this.closeShulker()) {
                            this.state = AutoRegear.RegearState.BREAKING_SHULKER;
                            this.timer = (Integer)this.breakDelay.get();
                            this.transferStep = 0;
                        }
                    } else if (this.transferStep == 1) {
                        if (this.shulkerClick(this.pendingBrokenElytraSlot, 0, ContainerInput.PICKUP)) {
                            if (BepSettings.debug()) {
                                this.info("Swapping with broken elytra in slot " + this.pendingBrokenElytraSlot, new Object[0]);
                            }

                            this.timer = BepSettings.containerClickDelay();
                            this.transferStep = 2;
                        }
                    } else if (this.transferStep == 2) {
                        if (this.shulkerClick(this.transferSlotIndex, 0, ContainerInput.PICKUP)) {
                            this.timer = BepSettings.containerClickDelay();
                            this.transferStep = 3;
                        }
                    } else if (this.transferStep == 3) {
                        if (BepSettings.debug()) {
                            this.info("Placed broken elytra back into shulker, gained 1 valid elytra", new Object[0]);
                        }

                        this.resetElytraExchange();
                        this.transferSlotIndex++;
                    } else {
                        if (this.transferSlotIndex < 27) {
                            Slot slot = menu.getSlot(this.transferSlotIndex);
                            ItemStack stack = slot.getItem();
                            if (!stack.isEmpty()) {
                                Item item = stack.getItem();
                                if (category == AutoRegear.RestockCategory.ELYTRA && item == Items.ELYTRA) {
                                    if (this.isValidElytra(stack)) {
                                        int brokenElytraSlot = this.findBrokenElytraInInventory();
                                        if (brokenElytraSlot != -1) {
                                            this.pendingBrokenElytraSlot = brokenElytraSlot;
                                            this.pendingGoodElytra = stack.copy();
                                            this.pendingBrokenElytra = menu.getSlot(brokenElytraSlot).getItem().copy();
                                            if (!this.shulkerClick(this.transferSlotIndex, 0, ContainerInput.PICKUP)) {
                                                return;
                                            }

                                            if (BepSettings.debug()) {
                                                this.info("Picking up good elytra from slot " + this.transferSlotIndex, new Object[0]);
                                            }

                                            this.timer = BepSettings.containerClickDelay();
                                            this.transferStep = 1;
                                            return;
                                        }

                                        if (!this.hasSpaceForQuickMove(stack)) {
                                            if (BepSettings.debug()) {
                                                this.info(
                                                    "Skipping elytra in shulker slot " + this.transferSlotIndex + " - keeping a slot free for shulker pickup",
                                                    new Object[0]
                                                );
                                            }

                                            this.transferStep = 0;
                                            this.transferSlotIndex++;
                                            return;
                                        }

                                        if (!this.shulkerClick(this.transferSlotIndex, 0, ContainerInput.QUICK_MOVE)) {
                                            return;
                                        }

                                        if (BepSettings.debug()) {
                                            this.info(
                                                "Transferred good elytra from shulker slot "
                                                    + this.transferSlotIndex
                                                    + " (now have "
                                                    + this.countValidElytras()
                                                    + "/"
                                                    + this.goalElytras.get()
                                                    + ")",
                                                new Object[0]
                                            );
                                        }

                                        this.timer = BepSettings.containerClickDelay();
                                        this.transferStep = 0;
                                        this.transferSlotIndex++;
                                        return;
                                    }
                                } else if (category != AutoRegear.RestockCategory.ELYTRA && this.matchesCategory(category, stack)) {
                                    if (!this.hasSpaceForQuickMove(stack)) {
                                        if (BepSettings.debug()) {
                                            this.info(
                                                "Skipping "
                                                    + itemType
                                                    + " in shulker slot "
                                                    + this.transferSlotIndex
                                                    + " - keeping a slot free for shulker pickup",
                                                new Object[0]
                                            );
                                        }

                                        this.transferStep = 0;
                                        this.transferSlotIndex++;
                                        return;
                                    }

                                    if (!this.shulkerClick(this.transferSlotIndex, 0, ContainerInput.QUICK_MOVE)) {
                                        return;
                                    }

                                    if (BepSettings.debug()) {
                                        this.info("Transferred " + itemType + " from shulker slot " + this.transferSlotIndex, new Object[0]);
                                    }

                                    this.timer = BepSettings.containerClickDelay();
                                    this.transferStep = 0;
                                    this.transferSlotIndex++;
                                    return;
                                }
                            }

                            this.transferSlotIndex++;
                            this.transferStep = 0;
                        } else {
                            if (!this.closeShulker()) {
                                return;
                            }

                            if (BepSettings.debug()) {
                                this.info("Finished transferring " + itemType + " from shulker", new Object[0]);
                            }

                            this.state = AutoRegear.RegearState.BREAKING_SHULKER;
                            this.timer = (Integer)this.breakDelay.get();
                            this.transferStep = 0;
                        }
                    }
                }
            }
        }
    }

    private boolean elytraExchangeMatches() {
        if (this.transferSlotIndex >= 0
            && this.transferSlotIndex < 27
            && this.pendingBrokenElytraSlot >= 27
            && this.pendingBrokenElytraSlot < this.transferMenu.slots.size()) {
            ItemStack source = this.transferMenu.getSlot(this.transferSlotIndex).getItem();
            ItemStack target = this.transferMenu.getSlot(this.pendingBrokenElytraSlot).getItem();
            ItemStack cursor = this.transferMenu.getCarried();

            return switch (this.transferStep) {
                case 1 -> source.isEmpty()
                    && ItemStack.matches(cursor, this.pendingGoodElytra)
                    && ItemStack.matches(target, this.pendingBrokenElytra);
                case 2 -> source.isEmpty()
                    && ItemStack.matches(cursor, this.pendingBrokenElytra)
                    && ItemStack.matches(target, this.pendingGoodElytra);
                case 3 -> cursor.isEmpty()
                    && ItemStack.matches(source, this.pendingBrokenElytra)
                    && ItemStack.matches(target, this.pendingGoodElytra);
                default -> false;
            };
        } else {
            return false;
        }
    }

    private void resetElytraExchange() {
        this.transferStep = 0;
        this.pendingBrokenElytraSlot = -1;
        this.pendingGoodElytra = ItemStack.EMPTY;
        this.pendingBrokenElytra = ItemStack.EMPTY;
    }

    private boolean prepareEnderTransfer(ChestMenu menu) {
        if (this.settledForInventoryClick() && menu.getStateId() != 0) {
            if (this.enderExpected == null) {
                this.rememberEnderContents(menu);
            }

            if (!this.enderContentsMatch(menu)) {
                this.pauseInventoryTransfer("Ender chest menu, cursor, or transfer slots changed.");
                return false;
            } else {
                return true;
            }
        } else {
            return false;
        }
    }

    private boolean interactOpen(ContainerSession session, BlockPos pos, Runnable interaction) {
        this.releaseStaleSession(session);
        MenuType<?> type = ContainerSession.typeAt(pos);
        if (type != null && session.beginOpen(pos, opened -> opened == type)) {
            if (session == this.enderSession) {
                this.enderExpected = null;
            }

            if (session.interact(interaction)) {
                return true;
            } else {
                session.release();
                return false;
            }
        } else {
            return false;
        }
    }

    private AbstractContainerMenu openedMenu(ContainerSession session) {
        AbstractContainerMenu menu = session.menu();
        if (menu == null && session.active() && session.failure() != null) {
            String failure = session.failure();
            session.release();
            if (this.mc.player.containerMenu != this.mc.player.inventoryMenu) {
                this.pauseInventoryTransfer(failure);
            }

            return null;
        } else {
            return menu;
        }
    }

    private void releaseStaleSession(ContainerSession session) {
        if (session.active() && session.failure() != null && this.mc.player.containerMenu == this.mc.player.inventoryMenu) {
            session.release();
        }
    }

    private boolean shulkerClick(int slot, int button, ContainerInput input) {
        if (this.shulkerSession.click(slot, button, input)) {
            return true;
        } else {
            if (this.shulkerSession.failure() != null) {
                this.pauseInventoryTransfer(this.shulkerSession.failure());
            }

            return false;
        }
    }

    private boolean closeShulker() {
        if (!this.shulkerSession.close()) {
            if (this.shulkerSession.failure() != null) {
                this.pauseInventoryTransfer(this.shulkerSession.failure());
            }

            return false;
        } else {
            this.transferMenu = null;
            return true;
        }
    }

    private void rememberEnderContents(AbstractContainerMenu menu) {
        this.enderExpected = new ItemStack[menu.slots.size()];

        for (int i = 0; i < this.enderExpected.length; i++) {
            this.enderExpected[i] = menu.getSlot(i).getItem().copy();
        }
    }

    private boolean enderContentsMatch(AbstractContainerMenu menu) {
        if (this.enderExpected != null && this.enderExpected.length == menu.slots.size() && menu.getCarried().isEmpty()) {
            for (int i = 0; i < this.enderExpected.length; i++) {
                if (!ItemStack.matches(this.enderExpected[i], menu.getSlot(i).getItem())) {
                    return false;
                }
            }

            return true;
        } else {
            return false;
        }
    }

    private boolean enderClick(int slot, int button, ContainerInput input) {
        AbstractContainerMenu menu = this.enderSession.menu();
        if (menu == null || !this.settledForInventoryClick() || !this.enderContentsMatch(menu)) {
            return false;
        } else if (!this.enderSession.click(slot, button, input)) {
            if (this.enderSession.failure() != null) {
                this.pauseInventoryTransfer(this.enderSession.failure());
            }

            return false;
        } else {
            this.rememberEnderContents(menu);
            return true;
        }
    }

    private boolean closeEnder() {
        AbstractContainerMenu menu = this.enderSession.menu();
        if (menu == null || !this.settledForInventoryClick() || !this.enderContentsMatch(menu)) {
            return false;
        } else if (!this.enderSession.close()) {
            return false;
        } else {
            this.enderExpected = null;
            return true;
        }
    }

    private boolean settledForInventoryClick() {
        boolean stoppedPath = false;
        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        if (baritone != null && (baritone.getPathingBehavior().isPathing() || baritone.getPathingBehavior().getInProgress().isPresent())) {
            baritone.getPathingBehavior().cancelEverything();
            stoppedPath = true;
        }

        this.mc.options.keyUp.setDown(false);
        this.mc.options.keyDown.setDown(false);
        this.mc.options.keyLeft.setDown(false);
        this.mc.options.keyRight.setDown(false);
        this.mc.options.keyJump.setDown(false);
        this.mc.options.keyShift.setDown(false);
        this.mc.options.keySprint.setDown(false);
        this.mc.player.setSprinting(false);
        if (!stoppedPath && InventoryManager.getInstance().inventoryClickClean()) {
            return true;
        } else {
            this.timer = 2;
            return false;
        }
    }

    private void pauseInventoryTransfer(String reason) {
        this.settledForInventoryClick();
        this.state = AutoRegear.RegearState.PAUSED;
        this.error("%s AutoRegear paused; check the menu and cursor, then toggle to restart.", new Object[]{Lang.tr(reason)});
    }

    private boolean readyForPickupInventoryClick() {
        if (this.mc.player.containerMenu == this.mc.player.inventoryMenu && this.mc.player.inventoryMenu.getCarried().isEmpty()) {
            return this.settledForInventoryClick();
        } else {
            this.pauseInventoryTransfer("Player inventory is not ready for shulker pickup.");
            return false;
        }
    }

    private int findBrokenElytraInInventory() {
        if (this.transferMenu != null && this.mc.player.containerMenu == this.transferMenu) {
            for (int playerSlot = 27; playerSlot < this.transferMenu.slots.size(); playerSlot++) {
                Slot slot = this.transferMenu.getSlot(playerSlot);
                ItemStack stack = slot.getItem();
                if (stack.getItem() == Items.ELYTRA) {
                    int maxDurability = stack.getMaxDamage();
                    int currentDurability = maxDurability - stack.getDamageValue();
                    double percent = (double)currentDurability / maxDurability * 100.0;
                    if (percent < ((Integer)this.elytraDurabilityThreshold.get()).intValue()) {
                        return playerSlot;
                    }
                }
            }

            return -1;
        } else {
            return -1;
        }
    }

    private void handleBreakingShulker() {
        if (this.bepMine != null && this.bepMine.isActive()) {
            this.bepMine.toggle();
            this.bepMineWasActive = true;
            if (BepSettings.debug()) {
                this.info("Disabled BepMine to prevent interference", new Object[0]);
            }
        }

        if (this.mc.level.getBlockState(this.shulkerPlacePos).getBlock() instanceof ShulkerBoxBlock) {
            this.mc.gameMode.startDestroyBlock(this.shulkerPlacePos, Direction.UP);
            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            if (BepSettings.debug()) {
                this.info("Breaking shulker manually", new Object[0]);
            }

            this.shulkerSlotsBeforeBreak = new boolean[this.mc.player.getInventory().getContainerSize()];

            for (int i = 0; i < this.shulkerSlotsBeforeBreak.length; i++) {
                this.shulkerSlotsBeforeBreak[i] = this.isShulkerBox(this.mc.player.getInventory().getItem(i).getItem());
            }

            this.state = AutoRegear.RegearState.WAIT_SHULKER_BREAK;
            this.timer = (Integer)this.breakDelay.get();
            this.placementAttempts = 0;
        } else {
            if (BepSettings.debug()) {
                this.info("Shulker already broken", new Object[0]);
            }

            this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
            this.timer = 0;
        }
    }

    private void handleWaitShulkerBreak() {
        if (!(this.mc.level.getBlockState(this.shulkerPlacePos).getBlock() instanceof ShulkerBoxBlock)) {
            if (BepSettings.debug()) {
                this.info("Shulker broken - immediately walking to pickup", new Object[0]);
            }

            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone != null) {
                baritone.getPathingBehavior().cancelEverything();
                baritone.getCustomGoalProcess().setGoal(null);
            }

            this.state = AutoRegear.RegearState.WAIT_SHULKER_PICKUP;
            this.timer = 0;
            this.placementAttempts = 0;
        } else {
            this.mc.gameMode.continueDestroyBlock(this.shulkerPlacePos, Direction.UP);
            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            if (this.placementAttempts > 150) {
                if (BepSettings.debug()) {
                    this.warning("Failed to break shulker after extended attempts, skipping return", new Object[0]);
                }

                this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                this.placementAttempts = 0;
            } else {
                this.placementAttempts++;
                this.timer = 0;
            }
        }
    }

    private boolean carriedBeforeBreak(int slot) {
        return this.shulkerSlotsBeforeBreak != null && slot < this.shulkerSlotsBeforeBreak.length && this.shulkerSlotsBeforeBreak[slot];
    }

    static boolean claimOwn(List<ItemStack> own, ItemStack stack) {
        for (int k = 0; k < own.size(); k++) {
            if (ItemStack.isSameItemSameComponents(own.get(k), stack)) {
                own.remove(k);
                return true;
            }
        }

        return false;
    }

    private void handleWaitShulkerPickup() {
        ItemStack hotbarStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
        if (this.isShulkerBox(hotbarStack.getItem()) && !this.carriedBeforeBreak((Integer)this.shulkerHotbarSlot.get())) {
            if (BepSettings.debug()) {
                this.info("Shulker picked up in hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
            }

            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone != null && baritone.getPathingBehavior().isPathing()) {
                baritone.getPathingBehavior().cancelEverything();
            }

            this.state = AutoRegear.RegearState.OPENING_ECHEST_RETURN;
            this.timer = BepSettings.containerOpenDelay();
            this.placementAttempts = 0;
        } else {
            for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if (this.isShulkerBox(stack.getItem()) && !this.carriedBeforeBreak(i) && AutoRegearEquipmentExchange.menuSlot(i) >= 0) {
                    if (this.readyForPickupInventoryClick() && DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                        if (BepSettings.debug()) {
                            this.info("Shulker found in slot " + i + ", moving to hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
                        }

                        if (!InventoryManager.getInstance()
                            .click(
                                this.mc.player.inventoryMenu,
                                AutoRegearEquipmentExchange.menuSlot(i),
                                (Integer)this.shulkerHotbarSlot.get(),
                                ContainerInput.SWAP
                            )) {
                            return;
                        }

                        if (this.shulkerSlotsBeforeBreak != null) {
                            this.shulkerSlotsBeforeBreak[i] = this.carriedBeforeBreak((Integer)this.shulkerHotbarSlot.get());
                            this.shulkerSlotsBeforeBreak[this.shulkerHotbarSlot.get()] = false;
                        }

                        this.timer = BepSettings.containerClickDelay() * 2;
                        return;
                    }

                    return;
                }
            }

            if (this.stateTickCounter == 1 && this.shulkerPlacePos != null) {
                IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                if (baritone != null) {
                    baritone.getCustomGoalProcess().setGoalAndPath(new GoalBlock(this.shulkerPlacePos));
                    if (BepSettings.debug()) {
                        this.info("Walking to shulker item at " + this.shulkerPlacePos.toShortString(), new Object[0]);
                    }
                }
            } else if (this.stateTickCounter > 20 && this.stateTickCounter % 40 == 0 && this.shulkerPlacePos != null) {
                IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                if (baritone != null && !baritone.getPathingBehavior().isPathing()) {
                    baritone.getCustomGoalProcess().setGoalAndPath(new GoalBlock(this.shulkerPlacePos));
                    if (BepSettings.debug()) {
                        this.info("Re-navigating to shulker", new Object[0]);
                    }
                }
            }

            if (this.stateTickCounter > 40 && this.stateTickCounter % 20 == 0 && this.countEmptySlots() == 0) {
                for (int ix = 0; ix < 36; ix++) {
                    ItemStack stack = this.mc.player.getInventory().getItem(ix);
                    if (stack.getItem() == Items.FIREWORK_ROCKET && stack.getCount() >= 32) {
                        if (!this.readyForPickupInventoryClick()) {
                            return;
                        }

                        InvUtils.drop().slot(ix);
                        if (BepSettings.debug()) {
                            this.info("Dropped rockets from slot " + ix + " to make room for shulker", new Object[0]);
                        }

                        this.timer = 10;
                        return;
                    }
                }

                for (int ixx = 0; ixx < 36; ixx++) {
                    ItemStack stack = this.mc.player.getInventory().getItem(ixx);
                    if (!stack.isEmpty() && this.isDumpable(stack)) {
                        if (!this.readyForPickupInventoryClick()) {
                            return;
                        }

                        InvUtils.drop().slot(ixx);
                        if (BepSettings.debug()) {
                            this.info("Dropped " + stack.getItem() + " to make room for shulker", new Object[0]);
                        }

                        this.timer = 10;
                        return;
                    }
                }
            }

            if (this.stateTickCounter > 120) {
                if (BepSettings.debug()) {
                    this.warning("Shulker pickup timeout (120 ticks) - shulker not found, moving to next", new Object[0]);
                }

                try {
                    IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                    if (baritone != null && baritone.getPathingBehavior().isPathing()) {
                        baritone.getPathingBehavior().cancelEverything();
                    }
                } catch (Exception var4) {
                }

                this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                this.timer = 0;
            }
        }
    }

    private void handleOpeningEchestReturn() {
        if (!this.walkToEchestStand()) {
            if (this.mc.level.getBlockState(this.echestPos).getBlock() != Blocks.ENDER_CHEST) {
                if (BepSettings.debug()) {
                    this.warning("Ender chest missing, cannot return shulker", new Object[0]);
                }

                this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                this.timer = 0;
            } else if (this.managedPlace()) {
                if (!this.openContainerManaged(this.echestPos, this.enderSession)) {
                    if (this.aimTimedOut()) {
                        this.dropAim();
                    }
                } else {
                    this.state = AutoRegear.RegearState.RETURNING_SHULKER;
                    this.transferStep = 0;
                    this.timer = BepSettings.containerOpenDelay();
                    if (BepSettings.debug()) {
                        this.info("Opening ender chest to return shulker", new Object[0]);
                    }
                }
            } else {
                BlockHitResult hit = this.blockHit(this.echestPos, this.mc.player.getEyePosition());
                if (hit != null && this.lookAtReal(hit.getLocation())) {
                    if (this.ecAlignTicks++ >= 1) {
                        if (this.interactOpen(
                            this.enderSession, this.echestPos, () -> this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit)
                        )) {
                            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                            this.state = AutoRegear.RegearState.RETURNING_SHULKER;
                            this.transferStep = 0;
                            this.timer = BepSettings.containerOpenDelay();
                            if (BepSettings.debug()) {
                                this.info("Opening ender chest to return shulker", new Object[0]);
                            }
                        }
                    }
                } else {
                    this.ecAlignTicks = 0;
                }
            }
        }
    }

    private void handleReturningShulker() {
        if (this.openedMenu(this.enderSession) instanceof ChestMenu handler) {
            this.returnOpenAttempts = 0;
            if (this.prepareEnderTransfer(handler)) {
                if (this.transferStep == 0) {
                    ItemStack hotbarStack = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                    if (!this.isShulkerBox(hotbarStack.getItem())) {
                        List<ItemStack> own = new ArrayList<>(this.ownShulkers);

                        for (int i = 0; i < 36; i++) {
                            ItemStack stack = this.mc.player.getInventory().getItem(i);
                            if (this.isShulkerBox(stack.getItem()) && !claimOwn(own, stack)) {
                                if (BepSettings.debug()) {
                                    this.info("Shulker found in slot " + i + ", moving to hotbar slot " + this.shulkerHotbarSlot.get(), new Object[0]);
                                }

                                int menuSlot = handler.getRowCount() * 9 + (i < 9 ? 27 + i : i - 9);
                                if (!this.enderClick(menuSlot, (Integer)this.shulkerHotbarSlot.get(), ContainerInput.SWAP)) {
                                    return;
                                }

                                this.timer = BepSettings.containerClickDelay() * 2;
                                return;
                            }
                        }

                        if (BepSettings.debug()) {
                            this.warning("No shulker in inventory to return", new Object[0]);
                        }

                        if (!this.closeEnder()) {
                            return;
                        }

                        this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                        this.timer = 0;
                        return;
                    }

                    int playerInvStartSlot = handler.getRowCount() * 9;
                    int shulkerSlotInScreen = playerInvStartSlot + (Integer)this.shulkerHotbarSlot.get() + 27;
                    if (!this.enderClick(shulkerSlotInScreen, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    if (BepSettings.debug()) {
                        this.info("Returning shulker to ender chest via shift-click", new Object[0]);
                    }

                    this.timer = BepSettings.containerClickDelay() * 2;
                    this.transferStep = 1;
                } else if (this.transferStep == 1) {
                    ItemStack hotbarStackx = this.mc.player.getInventory().getItem((Integer)this.shulkerHotbarSlot.get());
                    if (this.isShulkerBox(hotbarStackx.getItem())) {
                        if (this.stateTickCounter > 60) {
                            if (BepSettings.debug()) {
                                this.warning("Could not return shulker to ender chest (may be full), proceeding anyway", new Object[0]);
                            }

                            if (!this.closeEnder()) {
                                return;
                            }

                            this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                            this.timer = BepSettings.containerClickDelay();
                            return;
                        }

                        this.transferStep = 0;
                        this.timer = BepSettings.containerClickDelay();
                        return;
                    }

                    if (BepSettings.debug()) {
                        this.info("Shulker successfully returned to ender chest", new Object[0]);
                    }

                    if (!this.closeEnder()) {
                        return;
                    }

                    this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                    this.timer = BepSettings.containerClickDelay();
                }
            }
        } else {
            if (!this.enderSession.active() && this.state != AutoRegear.RegearState.PAUSED) {
                this.returnOpenAttempts++;
                if (this.returnOpenAttempts >= 3) {
                    if (BepSettings.debug()) {
                        this.error("Failed to open ender chest for shulker return, moving on", new Object[0]);
                    }

                    this.returnOpenAttempts = 0;
                    this.state = AutoRegear.RegearState.CHECK_NEXT_SHULKER;
                    this.timer = 0;
                } else {
                    if (BepSettings.debug()) {
                        this.warning("Ender chest didn't open for return, retrying (" + this.returnOpenAttempts + "/3)", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.OPENING_ECHEST_RETURN;
                    this.timer = BepSettings.containerOpenDelay();
                }
            }
        }
    }

    private void handleCheckNextShulker() {
        this.skipSatisfiedCategories();
        if (this.currentCategory() != null) {
            if (BepSettings.debug()) {
                this.info("Continuing restock, current category: " + this.currentCategory().name().toLowerCase(), new Object[0]);
            }

            this.state = AutoRegear.RegearState.OPENING_ECHEST;
            this.timer = BepSettings.containerOpenDelay();
        } else {
            if (BepSettings.debug()) {
                this.info("All restock categories complete", new Object[0]);
            }

            this.state = AutoRegear.RegearState.RESTORING_ELYTRA;
            this.timer = 0;
        }
    }

    private AutoRegear.RegearState nextStateAfterPlatform() {
        if ((Boolean)this.dumpTrash.get() && this.findDumpableSlot() != -1) {
            return AutoRegear.RegearState.DUMPING_TRASH;
        } else {
            return this.createWalls.get() ? AutoRegear.RegearState.CREATING_WALLS : AutoRegear.RegearState.CLEARING_ECHEST_AREA;
        }
    }

    private void handleDumpingTrash() {
        int slot = this.findDumpableSlot();
        if (slot == -1) {
            if (BepSettings.debug()) {
                this.info("Trash dump complete", new Object[0]);
            }

            this.state = this.createWalls.get() ? AutoRegear.RegearState.CREATING_WALLS : AutoRegear.RegearState.CLEARING_ECHEST_AREA;
            this.timer = (Integer)this.placeDelay.get();
        } else if (this.turnTowardsReal(this.mc.player.getYRot(), 0.0F)) {
            ItemStack stack = this.mc.player.getInventory().getItem(slot);
            if (BepSettings.debug()) {
                this.info("Dumping " + stack.getHoverName().getString() + " x" + stack.getCount(), new Object[0]);
            }

            InvUtils.drop().slot(slot);
            this.timer = Math.max(BepSettings.containerClickDelay(), 2);
        }
    }

    private int findDumpableSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (!stack.isEmpty() && this.isDumpable(stack)) {
                return i;
            }
        }

        return -1;
    }

    private boolean isDumpable(ItemStack stack) {
        Item item = stack.getItem();
        if (this.isShulkerBox(item)) {
            return false;
        } else if (item == Items.ENDER_CHEST
            || item == Items.ELYTRA
            || item == Items.TOTEM_OF_UNDYING
            || item == Items.FIREWORK_ROCKET
            || item == Items.OBSIDIAN) {
            return false;
        } else if (stack.has(DataComponents.FOOD)) {
            return false;
        } else if (stack.has(DataComponents.EQUIPPABLE) || stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON)) {
            return false;
        } else if (!stack.isEnchanted() && !stack.has(DataComponents.STORED_ENCHANTMENTS)) {
            if (stack.getRarity() != Rarity.COMMON) {
                return false;
            } else {
                return item != Items.NETHERITE_INGOT && item != Items.NETHERITE_SCRAP && item != Items.ANCIENT_DEBRIS && item != Items.NETHERITE_BLOCK
                    ? !((List)this.keepItems.get()).contains(item)
                    : false;
            }
        } else {
            return false;
        }
    }

    private Vec3 blockAimPoint(BlockPos pos, Vec3 eye) {
        BlockState blockState = this.mc.level.getBlockState(pos);
        if (blockState.isAir()) {
            return null;
        } else {
            VoxelShape shape = blockState.getShape(this.mc.level, pos);
            AABB box = shape.isEmpty()
                ? new AABB(pos)
                : shape.bounds().move(pos.getX(), pos.getY(), pos.getZ());
            return new Vec3(
                Mth.clamp(eye.x, box.minX, box.maxX),
                Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ)
            );
        }
    }

    private Direction nearestFace(BlockPos pos, Vec3 point) {
        double dx = point.x - (pos.getX() + 0.5);
        double dy = point.y - (pos.getY() + 0.5);
        double dz = point.z - (pos.getZ() + 0.5);
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return dx > 0.0 ? Direction.EAST : Direction.WEST;
        } else if (az >= ay) {
            return dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
        } else {
            return dy > 0.0 ? Direction.UP : Direction.DOWN;
        }
    }

    private BlockHitResult blockHit(BlockPos pos, Vec3 eye) {
        Vec3 aim = this.blockAimPoint(pos, eye);
        if (aim == null) {
            return null;
        } else {
            BlockHitResult clip = this.mc.level.clip(new ClipContext(eye, aim, Block.OUTLINE, Fluid.NONE, this.mc.player));
            return clip.getType() == Type.BLOCK && clip.getBlockPos().equals(pos)
                ? clip
                : new BlockHitResult(aim, this.nearestFace(pos, aim), pos, false);
        }
    }

    private boolean lookAtReal(Vec3 point) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), point);
        return this.turnTowardsReal(rot[0], rot[1]);
    }

    private boolean turnTowardsReal(float targetYaw, float targetPitch) {
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float curYaw = this.mc.player.getYRot();
        float curPitch = this.mc.player.getXRot();
        float dYaw = Mth.wrapDegrees(targetYaw - curYaw);
        float dPitch = targetPitch - curPitch;
        float newYaw = curYaw + Mth.clamp(dYaw, -maxStep, maxStep);
        float newPitch = Mth.clamp(curPitch + Mth.clamp(dPitch, -maxStep, maxStep), -90.0F, 90.0F);
        this.mc.player.setYRot(newYaw);
        this.mc.player.setXRot(newPitch);
        this.mc.player.setYHeadRot(newYaw);
        return Math.abs(dYaw) <= 3.0F && Math.abs(dPitch) <= 3.0F;
    }

    private void handleRestoringElytra() {
        if (this.echestPos != null && this.mc.level.getBlockState(this.echestPos).getBlock() == Blocks.ENDER_CHEST) {
            int shulkerCount = this.countShulkerBoxes();
            if (shulkerCount > this.sweepBaselineShulkers) {
                if (shulkerCount < this.lastSweepShulkerCount) {
                    this.leftoverSweepAttempts = 0;
                }

                this.lastSweepShulkerCount = shulkerCount;
                if (this.leftoverSweepAttempts < 3) {
                    this.leftoverSweepAttempts++;
                    if (BepSettings.debug()) {
                        this.warning("Leftover shulker in inventory, returning to ender chest (attempt " + this.leftoverSweepAttempts + "/3)", new Object[0]);
                    }

                    this.state = AutoRegear.RegearState.OPENING_ECHEST_RETURN;
                    this.timer = BepSettings.containerOpenDelay();
                    return;
                }

                if (BepSettings.debug()) {
                    this.warning("Could not return leftover shulker to ender chest, keeping it in inventory", new Object[0]);
                }
            }
        }

        if ((Boolean)this.swapToChestplate.get() && !this.savedChestplate.isEmpty()) {
            if (!this.restoreChestplate()) {
                return;
            }

            if (BepSettings.debug()) {
                this.info("Restored elytra", new Object[0]);
            }
        }

        this.state = AutoRegear.RegearState.CLEANUP;
        this.timer = 5;
        this.cleanupBlockIndex = 0;
    }

    private void handleCleanup() {
        if (!this.cleanupInitialized) {
            this.cleanupInitialized = true;
            if (this.bepMine != null && this.bepMine.isActive()) {
                this.bepMine.toggle();
                this.bepMineWasActive = true;
            }

            if (BepSettings.debug()) {
                this.info("Starting cleanup of all blocks above floor for flight clearance", new Object[0]);
            }

            this.cleanupBlocks.clear();
            this.cleanupBlockAttempts = 0;
            this.echestCountBeforeBreak = -1;
            this.echestPickupTicks = 0;
            if (this.platformCenter != null) {
                Set<BlockPos> floorBlocks = new HashSet<>();
                floorBlocks.add(this.platformCenter.immutable());
                floorBlocks.add(this.platformCenter.offset(1, 0, 0).immutable());
                floorBlocks.add(this.platformCenter.offset(0, 0, 1).immutable());
                floorBlocks.add(this.platformCenter.offset(1, 0, 1).immutable());
                if (this.platformCenter.offset(1, 1, 1).equals(this.echestPos)
                    && this.mc.level.getBlockState(this.echestPos).getBlock() == Blocks.ENDER_CHEST) {
                    this.cleanupBlocks.add(this.echestPos.immutable());
                    this.echestCountBeforeBreak = InvUtils.find(new Item[]{Items.ENDER_CHEST}).count();
                    if (BepSettings.debug()) {
                        this.info("Breaking the ender chest first, before the walls", new Object[0]);
                    }
                }

                for (BlockPos pos : this.placedBlocks) {
                    if (!floorBlocks.contains(pos.immutable()) && !this.cleanupBlocks.contains(pos.immutable())) {
                        BlockState blockState = this.mc.level.getBlockState(pos);
                        if (!blockState.isAir() && !blockState.canBeReplaced()) {
                            this.cleanupBlocks.add(pos.immutable());
                        }
                    }
                }

                BlockPos[] wallPositionsY1 = new BlockPos[]{
                    this.platformCenter.offset(-1, 1, 0),
                    this.platformCenter.offset(-1, 1, 1),
                    this.platformCenter.offset(0, 1, -1),
                    this.platformCenter.offset(1, 1, -1),
                    this.platformCenter.offset(2, 1, 0),
                    this.platformCenter.offset(2, 1, 1),
                    this.platformCenter.offset(0, 1, 2),
                    this.platformCenter.offset(1, 1, 2),
                    this.platformCenter.offset(0, 1, 0),
                    this.platformCenter.offset(1, 1, 0),
                    this.platformCenter.offset(0, 1, 1),
                    this.platformCenter.offset(1, 1, 1)
                };

                for (BlockPos posx : wallPositionsY1) {
                    BlockPos immutablePos = posx.immutable();
                    if (!this.cleanupBlocks.contains(immutablePos)) {
                        BlockState blockState = this.mc.level.getBlockState(posx);
                        if (!blockState.isAir() && !blockState.canBeReplaced()) {
                            this.cleanupBlocks.add(immutablePos);
                        }
                    }
                }

                for (BlockPos basePos : wallPositionsY1) {
                    BlockPos upperWall = basePos.above();
                    BlockPos immutablePos = upperWall.immutable();
                    if (!this.cleanupBlocks.contains(immutablePos)) {
                        BlockState blockState = this.mc.level.getBlockState(upperWall);
                        if (!blockState.isAir() && !blockState.canBeReplaced()) {
                            this.cleanupBlocks.add(immutablePos);
                        }
                    }
                }

                BlockPos[] roofPositions = new BlockPos[]{
                    this.platformCenter.offset(0, 3, 0),
                    this.platformCenter.offset(1, 3, 0),
                    this.platformCenter.offset(0, 3, 1),
                    this.platformCenter.offset(1, 3, 1)
                };

                for (BlockPos posxx : roofPositions) {
                    BlockPos immutablePos = posxx.immutable();
                    if (!this.cleanupBlocks.contains(immutablePos)) {
                        BlockState blockState = this.mc.level.getBlockState(posxx);
                        if (!blockState.isAir() && !blockState.canBeReplaced()) {
                            this.cleanupBlocks.add(immutablePos);
                        }
                    }
                }
            }

            if (this.cleanupBlocks.isEmpty()) {
                if (BepSettings.debug()) {
                    this.info("No blocks to clean up", new Object[0]);
                }

                this.cleanupInitialized = false;
                this.state = AutoRegear.RegearState.TAKING_OFF;
                this.timer = 5;
                return;
            }

            if (BepSettings.debug()) {
                this.info("Found " + this.cleanupBlocks.size() + " blocks to clean up for flight clearance", new Object[0]);
            }

            this.cleanupBlockIndex = 0;
        }

        if (this.timer <= 0) {
            if (this.cleanupBlockIndex < this.cleanupBlocks.size()) {
                BlockPos posxxx = this.cleanupBlocks.get(this.cleanupBlockIndex);
                BlockState blockState = this.mc.level.getBlockState(posxxx);
                boolean echest = this.cleanupBlockIndex == 0 && this.echestCountBeforeBreak >= 0;
                if (blockState.isAir()) {
                    if (echest && !this.echestPickedUp()) {
                        return;
                    }

                    if (BepSettings.debug()) {
                        this.info("Block " + (this.cleanupBlockIndex + 1) + "/" + this.cleanupBlocks.size() + " already broken", new Object[0]);
                    }

                    this.cleanupBlockIndex++;
                    this.cleanupBlockAttempts = 0;
                    this.timer = 1;
                    return;
                }

                if (this.cleanupBlockAttempts > 150) {
                    if (BepSettings.debug()) {
                        this.warning("Cleanup timeout on block " + (this.cleanupBlockIndex + 1) + "/" + this.cleanupBlocks.size() + ", skipping", new Object[0]);
                    }

                    this.cleanupBlockIndex++;
                    this.cleanupBlockAttempts = 0;
                    this.timer = 2;
                    return;
                }

                FindItemResult pickaxe = InvUtils.find(itemStack -> itemStack.is(h -> h.is(ItemTags.PICKAXES)));
                if (echest) {
                    FindItemResult silk = InvUtils.find(
                        itemStack -> itemStack.is(h -> h.is(ItemTags.PICKAXES)) && Utils.hasEnchantment(itemStack, Enchantments.SILK_TOUCH), 0, 8
                    );
                    if (silk.found()) {
                        pickaxe = silk;
                    } else if (pickaxe.found() && pickaxe.isHotbar()) {
                        this.warning("No Silk Touch pickaxe in the hotbar - the ender chest will drop obsidian.", new Object[0]);
                        this.echestCountBeforeBreak = -1;
                    }
                }

                if (pickaxe.found() && pickaxe.isHotbar() && ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != pickaxe.slot()) {
                    ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(pickaxe.slot());
                }

                Vec3 playerPos = this.mc.player.position();
                Vec3 blockCenter = Vec3.atCenterOf(posxxx);
                double dx = playerPos.x - blockCenter.x;
                double dy = playerPos.y + this.mc.player.getEyeHeight(this.mc.player.getPose()) - blockCenter.y;
                double dz = playerPos.z - blockCenter.z;
                Direction breakDirection;
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > Math.abs(dz)) {
                    breakDirection = dx > 0.0 ? Direction.EAST : Direction.WEST;
                } else if (Math.abs(dz) > Math.abs(dy)) {
                    breakDirection = dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
                } else {
                    breakDirection = dy > 0.0 ? Direction.UP : Direction.DOWN;
                }

                if ((!this.aimedAt(blockCenter) || !GrimUtils.sentAimHitsBlock(posxxx)) && RotationUtils.getInstance().isOwner(this)) {
                    this.cleanupBlockAttempts++;
                    return;
                }

                if (this.cleanupBlockAttempts == 0) {
                    this.mc.gameMode.startDestroyBlock(posxxx, breakDirection);
                    if (BepSettings.debug()) {
                        this.info("Started breaking block " + (this.cleanupBlockIndex + 1) + "/" + this.cleanupBlocks.size(), new Object[0]);
                    }
                } else {
                    this.mc.gameMode.continueDestroyBlock(posxxx, breakDirection);
                }

                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                this.cleanupBlockAttempts++;
                this.timer = 0;
            } else {
                if (BepSettings.debug()) {
                    this.info("Cleanup complete, removed " + this.cleanupBlocks.size() + " blocks", new Object[0]);
                }

                this.cleanupBlocks.clear();
                this.cleanupBlockAttempts = 0;
                this.cleanupBlockIndex = 0;
                this.cleanupInitialized = false;
                this.echestCountBeforeBreak = -1;
                this.echestPickupTicks = 0;
                this.state = AutoRegear.RegearState.TAKING_OFF;
                this.timer = 5;
            }
        }
    }

    private boolean echestPickedUp() {
        if (InvUtils.find(new Item[]{Items.ENDER_CHEST}).count() > this.echestCountBeforeBreak) {
            if (BepSettings.debug()) {
                this.info("Ender chest picked up after " + this.echestPickupTicks + " ticks", new Object[0]);
            }
        } else {
            if (this.echestPickupTicks < 60) {
                if (this.echestPickupTicks++ == 0 && BepSettings.debug()) {
                    this.info("Ender chest broken, waiting for pickup", new Object[0]);
                }

                this.walkToPlatformMiddle();
                return false;
            }

            this.warning("The ender chest was not picked up within %s ticks - it may be lost, check the inventory before the next regear.", new Object[]{60});
        }

        this.echestCountBeforeBreak = -1;
        this.echestPickupTicks = 0;
        return true;
    }

    private void walkToPlatformMiddle() {
        Vec3 playerPos = this.mc.player.position();
        double dx = this.platformCenter.getX() + 1.0 - playerPos.x;
        double dz = this.platformCenter.getZ() + 1.0 - playerPos.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (this.echestPickupTicks == 1 && distance >= 0.15 && BepSettings.debug()) {
            this.info("Moving to the platform middle for the ender chest pickup", new Object[0]);
        }

        if (this.mc.player.isAlive() && !(distance > 16.0)) {
            if (!this.mc.options.keyShift.isDown()) {
                this.mc.options.keyShift.setDown(true);
            }

            this.echestWalking = true;
            if (this.echestSneakTicks < 2) {
                this.echestSneakTicks++;
            } else if (!(distance < 0.15)) {
                double yaw = Math.toRadians(this.mc.player.getYRot());
                double forward = dz * Math.cos(yaw) - dx * Math.sin(yaw);
                double left = dx * Math.cos(yaw) + dz * Math.sin(yaw);
                double deadband = distance * 0.38;
                this.mc.options.keyUp.setDown(forward > deadband);
                this.mc.options.keyDown.setDown(forward < -deadband);
                this.mc.options.keyLeft.setDown(left > deadband);
                this.mc.options.keyRight.setDown(left < -deadband);
            }
        }
    }

    private void releaseEchestWalk() {
        this.echestWalking = false;
        this.mc.options.keyUp.setDown(false);
        this.mc.options.keyDown.setDown(false);
        this.mc.options.keyLeft.setDown(false);
        this.mc.options.keyRight.setDown(false);
        if (this.mc.options.keyShift.isDown()) {
            this.mc.options.keyShift.setDown((Boolean)this.mc.options.toggleCrouch().get());
        } else if ((Boolean)this.mc.options.toggleCrouch().get() && this.mc.options.keyShift instanceof ToggleKeyMapping key) {
            key.shouldRestoreStateOnScreenClosed();
        }
    }

    private void handleTakingOff() {
        if (!this.savedChestplate.isEmpty() && !this.restoreChestplate()) {
            this.stateTickCounter = 0;
        } else {
            if (this.enteredState()) {
                if (BepSettings.debug()) {
                    this.info("Preparing for takeoff", new Object[0]);
                }

                ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chestItem.getItem() != Items.ELYTRA && BepSettings.debug()) {
                    this.warning("No elytra equipped!", new Object[0]);
                }

                this.lookBack();
                if (BepSettings.debug()) {
                    this.info("Restored rotation for takeoff", new Object[0]);
                }
            }

            if (this.stateTickCounter >= 5 && this.stateTickCounter <= 15) {
                this.mc.options.keyJump.setDown(true);
            }

            if (this.stateTickCounter == 16) {
                this.mc.options.keyJump.setDown(false);
            }

            if (this.stateTickCounter == 20) {
                this.mc.options.keyJump.setDown(true);
                if (BepSettings.debug()) {
                    this.info("Activating elytra", new Object[0]);
                }
            }

            if (this.stateTickCounter == 21) {
                this.mc.options.keyJump.setDown(false);
                ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chest.getItem() == Items.ELYTRA && BepSettings.debug()) {
                    this.info("Elytra activated", new Object[0]);
                }
            }

            if (this.stateTickCounter >= 25 && this.boostTick < 0) {
                FindItemResult rockets = InvUtils.find(new Item[]{Items.FIREWORK_ROCKET});
                if (rockets.found() && !rockets.isHotbar() && rockets.slot() != 40 && ++this.rocketStageTicks <= 40) {
                    this.ensureRocketsInHotbar();
                    return;
                }

                this.boostTick = this.stateTickCounter;
                int useSlot = -1;
                if (rockets.found() && rockets.isHotbar()) {
                    useSlot = rockets.slot();
                } else if (rockets.found() && rockets.slot() == 40) {
                    for (int i = 0; i < 9 && useSlot < 0; i++) {
                        if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                            useSlot = i;
                        }
                    }
                }

                if (useSlot >= 0) {
                    if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != useSlot) {
                        ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(useSlot);
                    }

                    this.mc.options.keyUse.setDown(true);
                }
            }

            if (this.boostTick >= 0 && this.stateTickCounter > this.boostTick) {
                this.mc.options.keyUse.setDown(false);
                if (BepSettings.debug() && this.stateTickCounter == this.boostTick + 1) {
                    this.info("Takeoff complete", new Object[0]);
                }
            }

            if (this.boostTick >= 0 && this.stateTickCounter > Math.max(30, this.boostTick + 5)) {
                this.state = AutoRegear.RegearState.COMPLETE;
            }
        }
    }

    private void handleComplete() {
        if (this.stateTickCounter == 1) {
            if (BepSettings.debug()) {
                this.info("Auto-regear complete! Rockets: " + this.countRockets() + " Elytras: " + this.countValidElytras(), new Object[0]);
            }

            this.mc.options.keyUp.setDown(false);
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyLeft.setDown(false);
            this.mc.options.keyRight.setDown(false);
            this.mc.options.keyShift.setDown(false);
            this.lookBack();
            if (BepSettings.debug()) {
                this.info("Restored rotation: yaw=" + this.savedYaw + ", pitch=" + this.savedPitch, new Object[0]);
            }
        }

        if (!this.rocketsStaged) {
            if (!this.ensureRocketsInHotbar() && this.stateTickCounter < 60) {
                return;
            }

            this.rocketsStaged = true;
        }

        if ((Boolean)this.autoReEnable.get()) {
            if (this.reEnableStage == 0 && this.stateTickCounter >= 5) {
                this.reEnableFlightModules();
                return;
            }

            if (this.reEnableStage == 1 && this.timer == 0) {
                this.reEnableFlightModules();
                this.timer = 5;
                return;
            }

            if (this.reEnableStage == 2 && this.timer == 0) {
                if (this.hadBaritoneGoal && this.savedBaritoneCommand != null) {
                    try {
                        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
                        if (baritone != null) {
                            this.mc.player.connection.sendChat(this.savedBaritoneCommand);
                            if (BepSettings.debug()) {
                                this.info("Restored baritone elytra mode", new Object[0]);
                            }
                        }
                    } catch (Exception var6) {
                        if (BepSettings.debug()) {
                            this.warning("Failed to restore baritone state: " + var6.getMessage(), new Object[0]);
                        }
                    }
                }

                this.reEnableStage = 3;
                this.timer = 5;
                return;
            }

            if (this.reEnableStage < 3) {
                return;
            }
        }

        if (!(Boolean)this.autoReEnable.get() && this.stateTickCounter == 10 && this.hadBaritoneGoal && this.savedBaritoneCommand != null) {
            try {
                IBaritone baritonex = BaritoneAPI.getProvider().getPrimaryBaritone();
                if (baritonex != null) {
                    this.mc.player.connection.sendChat(this.savedBaritoneCommand);
                    if (BepSettings.debug()) {
                        this.info("Restored baritone elytra mode", new Object[0]);
                    }
                }
            } catch (Exception var7) {
                if (BepSettings.debug()) {
                    this.warning("Failed to restore baritone state: " + var7.getMessage(), new Object[0]);
                }
            }
        }

        if (this.stateTickCounter >= 12 && this.bepMineWasActive && this.bepMine != null && !this.bepMine.isActive()) {
            this.bepMine.toggle();
            if (BepSettings.debug()) {
                this.info("Re-enabled BepMine", new Object[0]);
            }
        }

        if (this.stateTickCounter > 15) {
            if (this.runStartCounts != null && this.shouldTriggerRegear()) {
                boolean gained = false;

                for (AutoRegear.RestockCategory category : AutoRegear.RestockCategory.values()) {
                    if (this.runTriggered[category.ordinal()] && this.countCategory(category) > this.runStartCounts[category.ordinal()]) {
                        gained = true;
                    }
                }

                if (!gained) {
                    this.emptyRunSuppressed = true;
                    this.warning(
                        "Regear restocked nothing (ender chest out of supplies?) - not retrying until supplies are refilled or the module is toggled.",
                        new Object[0]
                    );
                }
            }

            this.runStartCounts = null;
            this.runTriggered = null;
            this.state = AutoRegear.RegearState.IDLE;
            this.placedBlocks.clear();
            this.pendingBlocks.clear();
            this.platformCenter = null;
            this.categoriesToProcess.clear();
            this.categoryIndex = 0;
            this.leftoverSweepAttempts = 0;
            this.sweepBaselineShulkers = Integer.MAX_VALUE;
            this.lastSweepShulkerCount = Integer.MAX_VALUE;
            this.timer = 0;
            this.shulkerEnderSlot = -1;
            this.transferStep = 0;
            this.transferSlotIndex = 0;
            this.placementAttempts = 0;
            this.ecAlignTicks = 0;
            this.ecOpenFailures = 0;
            this.returnOpenAttempts = 0;
            this.stateTickCounter = 0;
            this.hadBaritoneGoal = false;
            this.savedBaritoneCommand = null;
            this.reEnableStage = 0;
            this.processedShulkers.clear();
            this.bepMineWasActive = false;
            this.cleanupBlockIndex = 0;
            this.cleanupBlockAttempts = 0;
            this.echestCountBeforeBreak = -1;
            this.echestPickupTicks = 0;
        }
    }

    private boolean shouldTriggerRegear() {
        if (this.mc.player != null && this.mc.gameMode != null) {
            GameType gameMode = this.mc.gameMode.getPlayerMode();
            if (gameMode != GameType.SURVIVAL) {
                return false;
            } else {
                for (AutoRegear.RestockCategory category : AutoRegear.RestockCategory.values()) {
                    if (this.categoryTriggers(category)) {
                        return true;
                    }
                }

                return false;
            }
        } else {
            return false;
        }
    }

    private boolean categoryTriggers(AutoRegear.RestockCategory category) {
        return switch (category) {
            case ELYTRA -> this.countValidElytras() < Math.min((Integer)this.minElytras.get(), (Integer)this.goalElytras.get());
            case TOTEMS -> this.restockTotems.get()
                && this.totemsTriggerRegear.get()
                && this.countCategory(AutoRegear.RestockCategory.TOTEMS) < Math.min((Integer)this.minTotems.get(), (Integer)this.goalTotems.get());
            case FOOD -> this.restockFood.get()
                && this.foodTriggerRegear.get()
                && this.countCategory(AutoRegear.RestockCategory.FOOD) < Math.min((Integer)this.minFood.get(), (Integer)this.goalFood.get());
            case ROCKETS -> this.countRockets() < this.minRockets.get();
        };
    }

    private int countRockets() {
        if (this.mc.player == null) {
            return 0;
        } else {
            int count = 0;

            for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if (stack.getItem() == Items.FIREWORK_ROCKET) {
                    count += stack.getCount();
                }
            }

            return count;
        }
    }

    private int countValidElytras() {
        if (this.mc.player == null) {
            return 0;
        } else {
            int count = 0;

            for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                if (this.isValidElytra(this.mc.player.getInventory().getItem(i))) {
                    count++;
                }
            }

            return count;
        }
    }

    private boolean isValidElytra(ItemStack stack) {
        if (stack.getItem() != Items.ELYTRA) {
            return false;
        } else {
            int maxDurability = stack.getMaxDamage();
            int currentDurability = maxDurability - stack.getDamageValue();
            double percent = (double)currentDurability / maxDurability * 100.0;
            return percent >= ((Integer)this.elytraDurabilityThreshold.get()).intValue();
        }
    }

    private AutoRegear.RestockCategory currentCategory() {
        return this.categoryIndex < this.categoriesToProcess.size() ? this.categoriesToProcess.get(this.categoryIndex) : null;
    }

    private boolean matchesCategory(AutoRegear.RestockCategory category, ItemStack stack) {
        Item item = stack.getItem();

        return switch (category) {
            case ELYTRA -> this.isValidElytra(stack);
            case TOTEMS -> item == Items.TOTEM_OF_UNDYING;
            case FOOD -> item == this.foodItem.get();
            case ROCKETS -> item == Items.FIREWORK_ROCKET;
        };
    }

    private int countCategory(AutoRegear.RestockCategory category) {
        if (category == AutoRegear.RestockCategory.ELYTRA) {
            return this.countValidElytras();
        } else if (this.mc.player == null) {
            return 0;
        } else {
            int count = 0;

            for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if (this.matchesCategory(category, stack)) {
                    count += stack.getCount();
                }
            }

            return count;
        }
    }

    private int countEmptySlots() {
        int emptySlots = 0;

        for (int i = 0; i < 36; i++) {
            if (this.mc.player.getInventory().getItem(i).isEmpty()) {
                emptySlots++;
            }
        }

        return emptySlots;
    }

    private boolean isCategorySatisfied(AutoRegear.RestockCategory category) {
        return switch (category) {
            case ELYTRA -> this.countValidElytras() >= this.goalElytras.get() || this.countEmptySlots() <= 1 && !this.hasBrokenElytra();
            case TOTEMS -> this.countCategory(category) >= this.goalTotems.get() || !this.canAcceptMore(category);
            case FOOD -> this.countCategory(category) >= this.goalFood.get() || !this.canAcceptMore(category);
            case ROCKETS -> !this.canAcceptMore(category);
        };
    }

    private boolean canAcceptMore(AutoRegear.RestockCategory category) {
        if (this.countEmptySlots() > 1) {
            return true;
        } else {
            for (int i = 0; i < 36; i++) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if (!stack.isEmpty() && stack.getCount() < stack.getMaxStackSize() && this.matchesCategory(category, stack)) {
                    return true;
                }
            }

            return false;
        }
    }

    private boolean hasSpaceForQuickMove(ItemStack stack) {
        if (this.countEmptySlots() > 1) {
            return true;
        } else {
            int partialCapacity = 0;

            for (int i = 0; i < 36; i++) {
                ItemStack inv = this.mc.player.getInventory().getItem(i);
                if (!inv.isEmpty() && inv.getCount() < inv.getMaxStackSize() && ItemStack.isSameItemSameComponents(inv, stack)) {
                    partialCapacity += inv.getMaxStackSize() - inv.getCount();
                }
            }

            return stack.getCount() <= partialCapacity;
        }
    }

    private void skipSatisfiedCategories() {
        while (this.currentCategory() != null && this.isCategorySatisfied(this.currentCategory())) {
            this.categoryIndex++;
        }
    }

    private boolean hasBrokenElytra() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (stack.getItem() == Items.ELYTRA && !this.isValidElytra(stack)) {
                return true;
            }
        }

        return false;
    }

    private int countShulkerBoxes() {
        int count = 0;

        for (int i = 0; i < 36; i++) {
            if (this.isShulkerBox(this.mc.player.getInventory().getItem(i).getItem())) {
                count++;
            }
        }

        return count;
    }

    private boolean ensureRocketsInHotbar() {
        if (this.mc.player == null) {
            return false;
        } else {
            int targetSlot = (Integer)this.rocketHotbarSlot.get();
            ItemStack hotbarStack = this.mc.player.getInventory().getItem(targetSlot);
            if (hotbarStack.getItem() == Items.FIREWORK_ROCKET) {
                if (BepSettings.debug()) {
                    this.info("Rockets already in hotbar slot " + targetSlot, new Object[0]);
                }

                return true;
            } else {
                int bestRocketSlot = -1;
                int bestRocketCount = 0;

                for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                    if (i != targetSlot && i < 36) {
                        ItemStack stack = this.mc.player.getInventory().getItem(i);
                        if (stack.getItem() == Items.FIREWORK_ROCKET && stack.getCount() > bestRocketCount) {
                            bestRocketSlot = i;
                            bestRocketCount = stack.getCount();
                        }
                    }
                }

                if (bestRocketSlot != -1) {
                    if (this.timer > 0
                        || this.mc.player.containerMenu != this.mc.player.inventoryMenu
                        || !this.mc.player.inventoryMenu.getCarried().isEmpty()
                        || !this.settledForInventoryClick()
                        || !DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                        return false;
                    } else if (!InventoryManager.getInstance()
                        .click(this.mc.player.inventoryMenu, AutoRegearEquipmentExchange.menuSlot(bestRocketSlot), targetSlot, ContainerInput.SWAP)) {
                        return false;
                    } else {
                        this.timer = BepSettings.containerClickDelay();
                        if (BepSettings.debug()) {
                            this.info("Moved rockets from slot " + bestRocketSlot + " to hotbar slot " + targetSlot, new Object[0]);
                        }

                        return false;
                    }
                } else {
                    if (BepSettings.debug()) {
                        this.warning("No rockets found in inventory to move to hotbar slot " + targetSlot, new Object[0]);
                    }

                    return true;
                }
            }
        }
    }

    private void disableAllFlightModules() {
        if (!this.rotationSavedAtToggle) {
            for (Module module : this.flightModules.values()) {
                if (module != null && module.isActive()) {
                    this.savedYaw = this.mc.player.getYRot();
                    this.savedPitch = this.mc.player.getXRot();
                    this.rotationSavedAtToggle = true;
                    if (BepSettings.debug()) {
                        this.info("Saved rotation at flight module toggle: yaw=" + this.savedYaw + ", pitch=" + this.savedPitch, new Object[0]);
                    }
                    break;
                }
            }
        }

        for (Entry<String, Module> entry : this.flightModules.entrySet()) {
            Module modulex = entry.getValue();
            if (modulex != null && modulex.isActive()) {
                modulex.toggle();
                this.disabledModules.add(entry.getKey());
                if (BepSettings.debug()) {
                    this.info("Disabled " + entry.getKey(), new Object[0]);
                }
            }
        }
    }

    private void lookBack() {
        this.mc.player.setYRot(this.savedYaw);
        this.mc.player.setXRot(this.savedPitch);
    }

    private void reEnableFlightModules() {
        if (this.rotationSavedAtToggle && !this.disabledModules.isEmpty() && this.mc.player != null) {
            this.lookBack();
        }

        if (this.reEnableStage == 0) {
            if (this.disabledModules.contains("TrailFollower")) {
                Module module = this.flightModules.get("TrailFollower");
                if (module != null && !module.isActive()) {
                    module.toggle();
                    if (BepSettings.debug()) {
                        this.info("Re-enabled TrailFollower (priority)", new Object[0]);
                    }
                }
            }

            if (this.disabledModules.contains("WaypointFollower")) {
                Module module = this.flightModules.get("WaypointFollower");
                if (module != null && !module.isActive()) {
                    module.toggle();
                    if (BepSettings.debug()) {
                        this.info("Re-enabled WaypointFollower (priority)", new Object[0]);
                    }
                }
            }

            this.disabledModules.remove("TrailFollower");
            this.disabledModules.remove("WaypointFollower");
            this.reEnableStage = 1;
            this.timer = 5;
        } else {
            for (String moduleName : new ArrayList<>(this.disabledModules)) {
                Module module = this.flightModules.get(moduleName);
                if (module != null && !module.isActive()) {
                    module.toggle();
                    if (BepSettings.debug()) {
                        this.info("Re-enabled " + moduleName, new Object[0]);
                    }
                }
            }

            this.disabledModules.clear();
            this.reEnableStage = 2;
        }
    }

    private boolean restoreChestplate() {
        if (this.settledForInventoryClick() && this.advanceEquipmentExchange()) {
            if (this.savedChestplate.isEmpty()) {
                return true;
            } else if (this.mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                this.savedChestplate = ItemStack.EMPTY;
                this.equipmentLevel = null;
                return true;
            } else {
                int best = -1;
                int bestRemaining = -1;

                for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                    if (AutoRegearEquipmentExchange.menuSlot(i) >= 0) {
                        ItemStack stack = this.mc.player.getInventory().getItem(i);
                        if (stack.getItem() == Items.ELYTRA && stack.getMaxDamage() - stack.getDamageValue() > bestRemaining) {
                            best = i;
                            bestRemaining = stack.getMaxDamage() - stack.getDamageValue();
                        }
                    }
                }

                if (best >= 0) {
                    this.equipmentExchange = new AutoRegearEquipmentExchange(best);
                    return false;
                } else {
                    this.pauseInventoryTransfer("No elytra remains available to restore.");
                    return false;
                }
            }
        } else {
            return false;
        }
    }

    private boolean advanceEquipmentExchange() {
        if (this.equipmentExchange == null) {
            return true;
        } else {
            AutoRegearEquipmentExchange.Result result = this.equipmentExchange.tick();
            if (result == AutoRegearEquipmentExchange.Result.FAILED) {
                this.pauseInventoryTransfer(this.equipmentExchange.failure());
                return false;
            } else if (result != AutoRegearEquipmentExchange.Result.COMPLETE) {
                return false;
            } else {
                this.equipmentExchange = null;
                return true;
            }
        }
    }

    private void finishEquipmentCleanup() {
        if (this.mc.player != null
            && this.mc.level != null
            && this.mc.player.isAlive()
            && (this.equipmentLevel == null || this.equipmentLevel == this.mc.level)) {
            if (this.timer > 0) {
                this.timer--;
            } else if (this.finishSession(this.enderSession, "Ender chest") && this.finishSession(this.shulkerSession, "Shulker")) {
                this.enderExpected = null;
                this.transferMenu = null;
                this.resetElytraExchange();
                this.disableAllFlightModules();
                if (!this.restoreChestplate()) {
                    if (this.state == AutoRegear.RegearState.PAUSED) {
                        this.abortEquipmentCleanup("Equipment restoration needs manual attention.");
                    }
                } else {
                    if (this.equipmentCleanup != null) {
                        this.equipmentCleanup.stop();
                    }

                    this.equipmentCleanup = null;
                    this.finishingEquipment = false;
                    this.reEnableFlightModules();
                    if (!this.disabledModules.isEmpty()) {
                        this.reEnableFlightModules();
                    }

                    if (this.isActive()) {
                        this.onActivate();
                    }
                }
            }
        } else {
            this.abortEquipmentCleanup("Equipment restoration stopped after leaving the world or dying.");
        }
    }

    private boolean finishSession(ContainerSession session, String name) {
        if (!session.active()) {
            return true;
        } else {
            AbstractContainerMenu menu = session.menu();
            if (menu == null) {
                if (session.failure() == null) {
                    return false;
                } else {
                    String failure = session.failure();
                    session.release();
                    if (this.mc.player.containerMenu == this.mc.player.inventoryMenu) {
                        return true;
                    } else {
                        this.abortEquipmentCleanup(
                            Lang.f("%s changed during cleanup (%s); close it manually before resuming flight.", Lang.tr(name), Lang.tr(failure))
                        );
                        return false;
                    }
                }
            } else if (session == this.shulkerSession && !menu.getCarried().isEmpty()) {
                if (menu != this.transferMenu || this.transferStep != 1 && this.transferStep != 2 || !this.elytraExchangeMatches()) {
                    this.abortEquipmentCleanup("Shulker exchange changed during cleanup; return the cursor manually before resuming flight.");
                    return false;
                } else if (this.settledForInventoryClick() && this.shulkerClick(this.transferSlotIndex, 0, ContainerInput.PICKUP)) {
                    this.resetElytraExchange();
                    this.timer = BepSettings.containerClickDelay();
                    return false;
                } else {
                    return false;
                }
            } else if (session.close()) {
                return true;
            } else {
                if (session.failure() != null) {
                    session.release();
                    this.abortEquipmentCleanup(Lang.f("%s close was cancelled; reopen and close it before resuming flight.", Lang.tr(name)));
                }

                return false;
            }
        }
    }

    private void abortEquipmentCleanup(String reason) {
        this.enderSession.release();
        this.shulkerSession.release();
        this.enderExpected = null;
        this.transferMenu = null;
        this.resetElytraExchange();
        if (this.equipmentCleanup != null) {
            this.equipmentCleanup.stop();
        }

        this.equipmentCleanup = null;
        this.finishingEquipment = false;
        this.equipmentExchange = null;
        this.equipmentLevel = null;
        this.savedChestplate = ItemStack.EMPTY;
        this.equipmentNeedsAttention = true;
        this.state = AutoRegear.RegearState.PAUSED;
        this.warning("%s Flight modules remain disabled; check the equipment and cursor.", new Object[]{Lang.tr(reason)});
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (this.equipmentLevel != null || this.finishingEquipment) {
            this.abortEquipmentCleanup("Disconnected during regear.");
        }
    }

    private boolean placeBlock(BlockPos pos) {
        if (this.managedPlace()) {
            return this.placeBlockManaged(pos);
        } else {
            int targetHotbarSlot = (Integer)this.obsidianHotbarSlot.get();
            ItemStack currentStack = this.mc.player.getInventory().getItem(targetHotbarSlot);
            if (!this.isPlatformBlock(currentStack, pos)) {
                FindItemResult blocks = InvUtils.find(itemStack -> this.isPlatformBlock(itemStack, pos));
                if (!blocks.found()) {
                    if (BepSettings.debug()) {
                        this.error("No solid blocks found in inventory!", new Object[0]);
                    }

                    return false;
                }

                if (blocks.slot() != targetHotbarSlot) {
                    this.stageToHotbar(blocks.slot(), targetHotbarSlot);
                    return false;
                }
            }

            if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != targetHotbarSlot) {
                ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(targetHotbarSlot);
                return false;
            } else {
                double reach = this.mc.player.blockInteractionRange();
                BlockHitResult supportHit = PlacementUtils.getSupportHit(pos, reach, this.heldBlock(targetHotbarSlot));
                BlockHitResult hit = supportHit == null && BepSettings.allowAirPlace() ? PlacementUtils.getAirPlaceHit(pos, reach) : supportHit;
                if (hit == null) {
                    if (BepSettings.debug()) {
                        this.warning("No placement hit within reach for " + pos.toShortString(), new Object[0]);
                    }

                    return false;
                } else {
                    BlockState predicted = this.mc.player.getInventory().getItem(targetHotbarSlot).getItem() instanceof BlockItem blockItem
                        ? blockItem.getBlock().defaultBlockState()
                        : null;
                    float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), hit.getLocation());
                    Rotations.rotate(rotations[0], rotations[1], 50, () -> AirPlaceExecutor.place(hit, pos, InteractionHand.MAIN_HAND, predicted));
                    return true;
                }
            }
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

    private boolean noAirScaffold() {
        return !BepSettings.allowAirPlace() || this.managedPlace() && !this.airPlaceAllowed();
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

    private net.minecraft.world.level.block.Block heldBlock(int slot) {
        return this.mc.player.getInventory().getItem(slot).getItem() instanceof BlockItem blockItem ? blockItem.getBlock() : null;
    }

    private int platformSlot(BlockPos pos) {
        Predicate<ItemStack> match = stack -> this.isPlatformBlock(stack, pos);
        int slot = this.managedSlot((Integer)this.obsidianHotbarSlot.get(), match);
        if (slot != -1) {
            return slot;
        } else {
            FindItemResult blocks = InvUtils.find(match);
            if (!blocks.found()) {
                if (BepSettings.debug()) {
                    this.error("No solid blocks found in inventory!", new Object[0]);
                }

                return -1;
            } else {
                if (!this.deepManaged()) {
                    this.stageToHotbar(blocks.slot(), (Integer)this.obsidianHotbarSlot.get());
                }

                return -1;
            }
        }
    }

    private boolean stageToHotbar(int from, int hotbarSlot) {
        int menuSlot = AutoRegearEquipmentExchange.menuSlot(from);
        return menuSlot >= 0
                && this.mc.player.containerMenu == this.mc.player.inventoryMenu
                && this.mc.player.inventoryMenu.getCarried().isEmpty()
                && this.settledForInventoryClick()
                && DeepSwapManager.getInstance().reserveInventoryClick(false)
            ? InventoryManager.getInstance().click(this.mc.player.inventoryMenu, menuSlot, hotbarSlot, ContainerInput.SWAP)
            : false;
    }

    private boolean takeSlot(int slot) {
        if (this.managedSwap()) {
            return SwapManager.getInstance().hold(this, slot, 35, BepSettings.silentSwap(), 2);
        } else if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() == slot) {
            return true;
        } else {
            ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(slot);
            return false;
        }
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

    private List<BlockState> chestStates(Direction preferred) {
        List<BlockState> states = new ArrayList<>();
        states.add((BlockState)Blocks.ENDER_CHEST.defaultBlockState().setValue(EnderChestBlock.FACING, preferred));

        for (Direction dir : Direction.Plane.HORIZONTAL) {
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
        } else if (!this.aimedAt(solution.yaw(), solution.pitch())) {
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

    private boolean openContainerManaged(BlockPos pos, ContainerSession session) {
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
            if (!this.aimedAt(hit.getLocation())) {
                return false;
            } else if (swap.isActionConflictTick()) {
                return false;
            } else if (!this.interactOpen(session, pos, () -> AirPlaceExecutor.silentPlace(hit, pos, null, InteractionHand.MAIN_HAND, true))) {
                return false;
            } else {
                this.dropAim();
                return true;
            }
        }
    }

    private boolean placeBlockManaged(BlockPos pos) {
        if (pos.equals(this.pendingPos)) {
            return true;
        } else {
            if (pos.equals(this.airPlacedPos)) {
                this.noteAirRollback(true);
                this.airPlacedPos = null;
            }

            int platformSlot = this.platformSlot(pos);
            if (platformSlot == -1) {
                return false;
            } else {
                BlockHitResult hit = PlacementUtils.getSupportHit(pos, 4.5, this.heldBlock(platformSlot));
                if (hit == null && this.airPlaceAllowed()) {
                    hit = PlacementUtils.getAirPlaceHit(pos, 4.5);
                }

                if (hit == null) {
                    if (BepSettings.debug()) {
                        this.warning("No placement hit within reach for " + pos.toShortString(), new Object[0]);
                    }

                    return false;
                } else {
                    this.pendingPos = pos.immutable();
                    this.pendingHit = hit;
                    this.pendingTicks = 0;
                    return true;
                }
            }
        }
    }

    private void servicePendingPlace() {
        if (this.pendingPos != null) {
            if (this.mc.level.getBlockState(this.pendingPos).canBeReplaced()
                && ++this.pendingTicks <= 40
                && (!this.pendingHit.isInside() || this.airPlaceAllowed())) {
                if (this.aimedAt(this.pendingHit.getLocation())) {
                    if (!SwapManager.getInstance().isActionConflictTick()) {
                        int slot = this.platformSlot(this.pendingPos);
                        if (slot != -1 && this.takeSlot(slot)) {
                            BlockState predicted = ((BlockItem)this.mc.player.getInventory().getItem(slot).getItem()).getBlock().defaultBlockState();
                            boolean sent = this.pendingHit.isInside()
                                ? AirPlaceExecutor.airPlace(this.pendingHit, predicted)
                                : AirPlaceExecutor.silentPlace(this.pendingHit, this.pendingPos, predicted, InteractionHand.MAIN_HAND, true);
                            if (sent) {
                                if (this.pendingHit.isInside()) {
                                    this.airPlacedPos = this.pendingPos;
                                    this.airPlacedTicks = 0;
                                }

                                if (BepSettings.debug()) {
                                    this.info(
                                        "Placed " + this.pendingPos.toShortString() + (this.pendingHit.isInside() ? " (air place)" : ""), new Object[0]
                                    );
                                }

                                this.dropPendingPlace();
                            }
                        }
                    }
                }
            } else {
                this.dropPendingPlace();
            }
        }
    }

    private void dropPendingPlace() {
        this.pendingPos = null;
        this.pendingHit = null;
        this.pendingTicks = 0;
        RotationUtils.getInstance().release(this);
    }

    private void checkAirAck() {
        if (this.airPlacedPos != null && ++this.airPlacedTicks >= BepSettings.containerOpenDelay()) {
            this.noteAirRollback(this.mc.level.getBlockState(this.airPlacedPos).canBeReplaced());
            this.airPlacedPos = null;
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

    private BlockPos findSafeGround() {
        BlockPos feet = this.mc.player.blockPosition();
        int minY = Math.max(this.mc.level.getMinY(), feet.getY() - 20);

        for (int y = feet.getY() - 1; y >= minY; y--) {
            BlockPos pos = new BlockPos(feet.getX(), y, feet.getZ());
            BlockState state = this.mc.level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                return null;
            }

            if (!state.canBeReplaced()) {
                return state.isRedstoneConductor(this.mc.level, pos) ? pos : null;
            }
        }

        return null;
    }

    private boolean isPlatformBlock(ItemStack stack, BlockPos pos) {
        if (!(!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        } else {
            return stack.getItem() != Items.ENDER_CHEST && !this.isShulkerBox(stack.getItem())
                ? blockItem.getBlock().defaultBlockState().isRedstoneConductor(this.mc.level, pos)
                : false;
        }
    }

    private boolean isShulkerBox(Item item) {
        return item instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    public String getInfoString() {
        int rockets = this.countRockets();
        int elytras = this.countValidElytras();
        return Lang.f("%sR/%sE - %s", rockets, elytras, this.state.name());
    }

    private final class DeferredEquipmentRestore {
        private int ticks;
        private final ConsumerListener<Pre> tickListener = new ConsumerListener<Pre>(Pre.class, this::onTick);
        private final ConsumerListener<GameLeftEvent> leftListener = new ConsumerListener<GameLeftEvent>(GameLeftEvent.class, this::onGameLeft);

        private DeferredEquipmentRestore() {
            MeteorClient.EVENT_BUS.subscribe(this.tickListener);
            MeteorClient.EVENT_BUS.subscribe(this.leftListener);
        }

        private void onTick(Pre event) {
            if (++this.ticks > 600) {
                AutoRegear.this.abortEquipmentCleanup("Equipment restoration timed out.");
            } else {
                AutoRegear.this.finishEquipmentCleanup();
            }
        }

        private void onGameLeft(GameLeftEvent event) {
            AutoRegear.this.abortEquipmentCleanup("Disconnected during equipment restoration.");
        }

        private void stop() {
            MeteorClient.EVENT_BUS.unsubscribe(this.tickListener);
            MeteorClient.EVENT_BUS.unsubscribe(this.leftListener);
        }
    }

    private static enum RegearState {
        IDLE,
        PAUSED,
        SWAP_TO_CHESTPLATE,
        DISABLING_MODULES,
        DROPPING,
        CENTERING_ON_PLATFORM,
        CREATING_INITIAL_PLATFORM,
        DUMPING_TRASH,
        CREATING_WALLS,
        CLEARING_ECHEST_AREA,
        ROTATING_FOR_ECHEST,
        PLACING_ECHEST,
        WAIT_ECHEST_PLACE,
        OPENING_ECHEST,
        TAKING_SHULKER,
        WAIT_SHULKER_TAKEN,
        POSITIONING_FOR_SHULKER,
        ROTATING_FOR_SHULKER,
        PLACING_SHULKER,
        WAIT_SHULKER_PLACE,
        OPENING_SHULKER,
        TRANSFERRING_ITEMS,
        BREAKING_SHULKER,
        WAIT_SHULKER_BREAK,
        WAIT_SHULKER_PICKUP,
        OPENING_ECHEST_RETURN,
        RETURNING_SHULKER,
        CHECK_NEXT_SHULKER,
        RESTORING_ELYTRA,
        CLEANUP,
        TAKING_OFF,
        COMPLETE;

        private RegearState() {
        }
    }

    private static enum RestockCategory {
        ELYTRA,
        TOTEMS,
        FOOD,
        ROCKETS;

        private RestockCategory() {
        }
    }
}
