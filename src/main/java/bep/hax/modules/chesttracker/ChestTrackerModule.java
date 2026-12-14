package bep.hax.modules.chesttracker;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.InventoryAutomation;
import bep.hax.util.ContainerOpenTracker;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.KeybindSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.Dir;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.DropperBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.block.HopperBlock;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TrappedChestBlock;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.ChestType;
import net.minecraft.util.math.MathHelper;
import net.minecraft.block.BarrelBlock;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.util.ActionResult.Success;
import net.minecraft.util.ActionResult.SwingSource;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;
import org.joml.Vector3d;

public class ChestTrackerModule extends Module {
    private final ContainerOpenTracker openingTracker = ContainerOpenTracker.get();
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgAutoOpen = this.settings.createGroup("Auto-Open");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final SettingGroup sgLabels = this.settings.createGroup("Labels");
    private final SettingGroup sgFilter = this.settings.createGroup("Filter");
    private final Setting<Keybind> browserKey = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("browser-keybind")).description("Open container browser GUI.")).defaultValue(Keybind.fromKey(78)))
                .action(() -> {
                    if (this.mc.currentScreen == null && !Input.isKeyPressed(292)) {
                        this.mc.setScreen(new ChestTrackerScreen(this));
                    }
                })
                .build()
        );
    private final Setting<Boolean> autoOpenEnabled = this.sgAutoOpen
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-open"))
                        .description("Automatically open nearby containers."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> autoOpenRange = this.sgAutoOpen
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("auto-open-range"))
                        .description("Range to search for containers to auto-open."))
                    .defaultValue(4.0)
                    .min(1.0)
                    .max(6.0)
                    .sliderRange(1.0, 6.0)
                    .decimalPlaces(1)
                    .visible(this.autoOpenEnabled::get))
                .build()
        );
    private final Setting<Integer> autoOpenDelay = this.sgAutoOpen
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("auto-open-delay"))
                            .description("Delay in ticks between opening containers."))
                        .defaultValue(3))
                    .min(1)
                    .max(20)
                    .sliderRange(1, 20)
                    .visible(this.autoOpenEnabled::get))
                .build()
        );
    private final Setting<Boolean> renderTracked = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-tracked"))
                        .description("Render all tracked containers."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> renderSearchResults = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-search-results"))
                        .description("Render search results."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> renderDistance = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("render-distance"))
                        .description("Maximum render distance."))
                    .defaultValue(128))
                .min(8)
                .max(2048)
                .sliderRange(8, 2048)
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("Render shape mode."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> trackedColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("tracked-color"))
                    .description("Color for tracked containers."))
                .defaultValue(new SettingColor(255, 255, 0, 75))
                .build()
        );
    private final Setting<SettingColor> searchColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("search-color"))
                    .description("Color for search results."))
                .defaultValue(new SettingColor(0, 255, 0, 100))
                .build()
        );
    private final Setting<SettingColor> searchLineColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("search-line-color"))
                    .description("Line color for search results."))
                .defaultValue(new SettingColor(0, 255, 0, 255))
                .build()
        );
    private final Setting<Boolean> searchTracers = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("search-tracers"))
                            .description("Draw tracer lines to search results."))
                        .defaultValue(false))
                    .visible(this.renderSearchResults::get))
                .build()
        );
    private final Setting<Boolean> renderLabels = this.sgLabels
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-labels"))
                        .description("Render item icons on containers."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> labelScale = this.sgLabels
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("icon-scale"))
                    .description("Item icon scale."))
                .defaultValue(1.0)
                .min(0.5)
                .max(3.0)
                .sliderRange(0.5, 3.0)
                .build()
        );
    private final Setting<Integer> labelMaxDistance = this.sgLabels
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("icon-max-distance"))
                        .description("Max distance for item icons."))
                    .defaultValue(64))
                .min(8)
                .max(512)
                .sliderRange(8, 512)
                .build()
        );
    private final Setting<Boolean> trackChests = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-chests"))
                        .description("Track chests and trapped chests."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> trackBarrels = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-barrels"))
                        .description("Track barrels."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> trackShulkers = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-shulkers"))
                        .description("Track shulker boxes."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> trackEnderChests = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-ender-chests"))
                        .description("Track ender chests."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> trackHoppers = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-hoppers"))
                        .description("Track hoppers."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> trackDispensers = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-dispensers"))
                        .description("Track dispensers and droppers."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> trackCopperChests = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("track-copper-chests"))
                        .description("Track copper chests (for modded servers)."))
                    .defaultValue(true))
                .build()
        );
    private Item currentSearchItem;
    private String currentSearchItemId;
    private boolean awaiting = false;
    private int awaitingTicks = 0;
    private boolean awaitingScreenSeen = false;
    private int tickCounter = 0;
    private BlockPos[] currentOpenPositions = new BlockPos[2];
    private List<TrackedContainer> renderCache = new ArrayList<>();
    private final Map<BlockPos, Direction> renderDoubleChestDirs = new HashMap<>();
    private long lastRenderCacheUpdate = 0L;
    private boolean shouldAutoClose = false;
    private int ticksUntilClose = 0;
    private ScreenHandler autoCloseMenu;
    private final ChestTrackerOpenState openState = new ChestTrackerOpenState();
    private BlockPos autoOpenTarget;
    private ClientWorld autoOpenLevel;
    private int autoOpenTicks;
    private static final int AWAITING_TIMEOUT = 40;
    private static final int AUTO_CLOSE_RETRY_TICKS = 5;
    private final Map<BlockPos, Integer> blockedContainers = new HashMap<>();
    private static final int BLOCKED_COOLDOWN_TICKS = 100;
    private boolean wasInContainerScreen = false;
    private ScreenHandler lastScreenHandler = null;
    private BlockPos[] containerPositionsForClose = new BlockPos[2];

    public ChestTrackerModule() {
        super(Bep.CATEGORY, "chest-tracker", "Track items in containers.");
    }

    private ChestTrackerDataV2 getData() {
        return ChestTrackerDataManager.getData();
    }

    public ChestTrackerDataV2 getSharedData() {
        return ChestTrackerDataManager.getData();
    }

    public void onActivate() {
        ChestTrackerDataManager.onModuleActivate();
        ChestTrackerDataV2 data = this.getData();
        if (data != null) {
            int count = data.getTotalContainerCount();
            if (count > 0 && BepSettings.debug()) {
                this.info("Loaded " + count + " containers", new Object[0]);
            }
        }

        this.resetState();
    }

    public void onDeactivate() {
        ChestTrackerDataManager.onModuleDeactivate();
        this.resetState();
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        this.resetState();
        ChestTrackerDataManager.onWorldJoin();
        this.renderCache.clear();
        this.lastRenderCacheUpdate = 0L;
        if (BepSettings.debug()) {
            ChestTrackerDataV2 data = this.getData();
            if (data != null) {
                this.info("Reloaded " + data.getTotalContainerCount() + " containers for this server", new Object[0]);
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        ChestTrackerDataManager.saveData();
        this.resetState();
    }

    private void resetState() {
        this.setSearchItem(null);
        this.awaiting = false;
        this.awaitingTicks = 0;
        this.awaitingScreenSeen = false;
        this.tickCounter = 0;
        this.currentOpenPositions = new BlockPos[2];
        this.renderCache.clear();
        this.lastRenderCacheUpdate = 0L;
        this.shouldAutoClose = false;
        this.ticksUntilClose = 0;
        this.autoCloseMenu = null;
        this.autoOpenTarget = null;
        this.autoOpenLevel = null;
        this.autoOpenTicks = 0;
        this.openState.reset();
        this.blockedContainers.clear();
        this.wasInContainerScreen = false;
        this.lastScreenHandler = null;
        this.containerPositionsForClose = new BlockPos[2];
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null && this.mc.interactionManager != null) {
            if (!this.mc.player.isAlive() || this.autoOpenLevel != null && this.autoOpenLevel != this.mc.world) {
                this.clearAutoOpen();
            }

            if (this.autoOpenTarget != null && this.userMovementInput()) {
                this.clearAutoOpenTarget();
            }

            if (this.autoOpenTarget != null || this.awaiting || this.shouldAutoClose) {
                this.releaseAutoOpenMovement();
            }

            ChestTrackerDataManager.tickAutosave();
            if (!this.blockedContainers.isEmpty()) {
                Iterator<Entry<BlockPos, Integer>> it = this.blockedContainers.entrySet().iterator();

                while (it.hasNext()) {
                    Entry<BlockPos, Integer> entry = it.next();
                    int ticksRemaining = entry.getValue() - 1;
                    if (ticksRemaining <= 0) {
                        it.remove();
                        if (BepSettings.debug()) {
                            this.info("Removed " + entry.getKey().toShortString() + " from blocked list (cooldown expired)", new Object[0]);
                        }
                    } else {
                        entry.setValue(ticksRemaining);
                    }
                }
            }

            boolean currentlyInContainer = this.isInContainerScreen();
            if (this.wasInContainerScreen && !currentlyInContainer) {
                this.trackContainerOnClose();
            }

            if (currentlyInContainer && this.mc.player != null) {
                ScreenHandler handler = this.mc.player.currentScreenHandler;
                if (handler != null && handler != this.mc.player.playerScreenHandler) {
                    this.lastScreenHandler = handler;
                    BlockPos associated = this.openingTracker.position(handler);
                    this.containerPositionsForClose[0] = associated;
                    this.containerPositionsForClose[1] = associated == null ? null : this.findDoubleChestOtherHalf(associated);
                }
            }

            this.wasInContainerScreen = currentlyInContainer;
            if (this.shouldAutoClose) {
                if (!this.isInContainerScreen() || this.mc.player.currentScreenHandler != this.autoCloseMenu) {
                    this.shouldAutoClose = false;
                    this.ticksUntilClose = 0;
                    this.autoCloseMenu = null;
                    if (BepSettings.debug()) {
                        this.info("Container closed manually, cancelling auto-close", new Object[0]);
                    }
                } else if (this.ticksUntilClose > 0) {
                    this.ticksUntilClose--;
                    if (this.ticksUntilClose % 5 == 0 && BepSettings.debug()) {
                        this.info("Auto-close countdown: " + this.ticksUntilClose + " ticks remaining", new Object[0]);
                    }
                }

                if (this.shouldAutoClose
                    && this.ticksUntilClose == 0
                    && InventoryManager.getInstance().inventoryClickClean()
                    && this.mc.player.currentScreenHandler.getCursorStack().isEmpty()) {
                    if (this.closeAutoOpened(this.autoCloseMenu)) {
                        this.shouldAutoClose = false;
                        this.autoCloseMenu = null;
                        if (BepSettings.debug()) {
                            this.info("Auto-closed container after " + BepSettings.containerContentsDelay() + " tick delay", new Object[0]);
                        }
                    } else {
                        this.ticksUntilClose = 5;
                        if (BepSettings.debug()) {
                            this.warning("Auto-close packet was cancelled, retrying", new Object[0]);
                        }
                    }
                }
            }

            if (this.awaiting) {
                if (this.isInContainerScreen()) {
                    if (!this.awaitingScreenSeen) {
                        this.awaitingScreenSeen = true;
                        this.awaitingTicks = 0;
                    }

                    this.awaitingTicks++;
                    if (this.awaitingTicks > 5) {
                        if (BepSettings.debug()) {
                            this.info("InventoryEvent didn't fire - manually processing container", new Object[0]);
                        }

                        ScreenHandler handler = this.mc.player.currentScreenHandler;
                        BlockPos trackPos = this.openingTracker.position(handler);
                        if (handler != null && trackPos != null) {
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                            this.blockedContainers.remove(trackPos);
                            if (this.currentOpenPositions[1] != null) {
                                this.blockedContainers.remove(this.currentOpenPositions[1]);
                            }

                            List<ItemStack> items = new ArrayList<>();
                            int containerSlots = handler.slots.size() - 36;

                            for (int i = 0; i < containerSlots && i < handler.slots.size(); i++) {
                                Slot slot = (Slot)handler.slots.get(i);
                                ItemStack stack = slot.getStack();
                                if (!stack.isEmpty()) {
                                    items.add(stack.copy());
                                }
                            }

                            String currentDim = this.getCurrentDimension();
                            String containerType = this.getContainerType(trackPos);
                            this.trackContents(trackPos, currentDim, containerType, items, handler);
                            if (BepSettings.debug()) {
                                this.info("Manually tracked " + containerType + " (" + items.size() + " items)", new Object[0]);
                            }

                            this.containerPositionsForClose[0] = trackPos;
                            this.containerPositionsForClose[1] = this.currentOpenPositions[1];
                            this.lastScreenHandler = handler;
                            this.scheduleAutoClose(handler);
                            this.currentOpenPositions = new BlockPos[2];
                        } else {
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                            this.currentOpenPositions = new BlockPos[2];
                            if (BepSettings.debug()) {
                                this.info("Reset awaiting flag (can't process inventory)", new Object[0]);
                            }
                        }
                    }
                } else {
                    this.awaitingTicks++;
                    if (this.awaitingTicks > 40) {
                        if (this.currentOpenPositions[0] != null) {
                            this.blockedContainers.put(this.currentOpenPositions[0], 100);
                            if (BepSettings.debug()) {
                                this.info(
                                    "Container at " + this.currentOpenPositions[0].toShortString() + " failed to open (timeout), adding to blocked list",
                                    new Object[0]
                                );
                            }
                        }

                        this.awaiting = false;
                        this.awaitingTicks = 0;
                        this.currentOpenPositions = new BlockPos[2];
                        if (BepSettings.debug()) {
                            this.info("Reset awaiting flag (timeout - container never opened or closed without inventory event)", new Object[0]);
                        }
                    }
                }
            }

            if (this.mc.currentScreen != null || !(Boolean)this.autoOpenEnabled.get() || externalPathing()) {
                this.clearAutoOpenTarget();
            } else if (!this.awaiting) {
                if (this.autoOpenTarget != null) {
                    this.stepAutoOpen();
                } else if (!this.mc.player.shouldCancelInteraction()
                    && this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
                    && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()
                    && this.getData() != null) {
                    if (!this.userMovementInput() && InventoryManager.getInstance().inventoryClickClean()) {
                        if (this.tickCounter < (Integer)this.autoOpenDelay.get()) {
                            this.tickCounter++;
                        } else {
                            this.tickCounter = 0;
                            int range = (int)Math.ceil((Double)this.autoOpenRange.get());
                            BlockPos playerPos = this.mc.player.getBlockPos();
                            String currentDim = this.getCurrentDimension();

                            for (int x = -range; x <= range; x++) {
                                for (int y = -range; y <= range; y++) {
                                    for (int z = -range; z <= range; z++) {
                                        BlockPos blockPos = playerPos.add(x, y, z);
                                        BlockState blockState = this.mc.world.getBlockState(blockPos);
                                        Block block = blockState.getBlock();
                                        if (this.isTrackableContainer(block)) {
                                            boolean isAlreadyTracked = this.getData().getContainer(blockPos, currentDim) != null;
                                            if (!isAlreadyTracked && block instanceof ChestBlock) {
                                                ChestType chestType = (ChestType)blockState.get(ChestBlock.CHEST_TYPE);
                                                if (chestType == ChestType.LEFT || chestType == ChestType.RIGHT) {
                                                    Direction facing = (Direction)blockState.get(ChestBlock.FACING);
                                                    BlockPos otherHalf = blockPos.offset(
                                                        chestType == ChestType.LEFT ? facing.rotateYClockwise() : facing.rotateYCounterclockwise()
                                                    );
                                                    if (this.getData().getContainer(otherHalf, currentDim) != null) {
                                                        isAlreadyTracked = true;
                                                    }
                                                }
                                            }

                                            if (!this.blockedContainers.containsKey(blockPos) && !ContainerOpenTracker.blocked(blockPos) && !isAlreadyTracked) {
                                                double reach = this.interactionReach();
                                                BlockHitResult hit = this.openHit(blockPos, reach);
                                                if (hit != null
                                                    && !(this.mc.player.getEyePos().squaredDistanceTo(hit.getPos()) > reach * reach)
                                                    && !this.blockedContainers.containsKey(hit.getBlockPos())) {
                                                    this.autoOpenTarget = hit.getBlockPos().toImmutable();
                                                    this.autoOpenLevel = this.mc.world;
                                                    this.autoOpenTicks = 0;
                                                    this.openState.reset();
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
        }
    }

    private void stepAutoOpen() {
        if (++this.autoOpenTicks > 100) {
            this.blockedContainers.put(this.autoOpenTarget, 100);
            if (BepSettings.debug()) {
                this.warning("Auto-open timed out waiting for released input and a clear aim.", new Object[0]);
            }

            this.clearAutoOpenTarget();
        } else if (this.isTrackableContainer(this.mc.world.getBlockState(this.autoOpenTarget).getBlock())
            && this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
            && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()) {
            double reach = this.interactionReach();
            BlockHitResult visible = this.openHit(this.autoOpenTarget, reach);
            if (visible != null && !(this.mc.player.getEyePos().squaredDistanceTo(visible.getPos()) > reach * reach)) {
                if (!visible.getBlockPos().equals(this.autoOpenTarget)) {
                    if (this.blockedContainers.containsKey(visible.getBlockPos())) {
                        this.clearAutoOpenTarget();
                        return;
                    }

                    this.autoOpenTarget = visible.getBlockPos().toImmutable();
                    this.openState.reset();
                }

                boolean clean = InventoryManager.getInstance().inventoryClickClean()
                    && !this.mc.player.isSprinting()
                    && !this.mc.player.shouldCancelInteraction()
                    && !this.mc.player.isUsingItem();
                if (this.openState.settle(clean)) {
                    boolean turned = this.turnTowards(visible.getPos());
                    BlockHitResult cameraHit = this.aimedHit(this.mc.player.getYaw(), this.mc.player.getPitch(), reach);
                    RotationUtils rotations = RotationUtils.getInstance();
                    BlockHitResult sentHit = this.aimedHit(rotations.getServerYaw(), rotations.getServerPitch(), reach);
                    boolean aligned = turned && this.hitsTarget(cameraHit) && this.hitsTarget(sentHit);
                    if (this.openState.aim(aligned)) {
                        BlockPos target = this.autoOpenTarget;
                        ActionResult result = this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, cameraHit);
                        this.clearAutoOpenTarget();
                        if (result.isAccepted()) {
                            this.blockedContainers.remove(target);
                            this.awaiting = true;
                            this.awaitingTicks = 0;
                            this.awaitingScreenSeen = false;
                            this.currentOpenPositions[0] = target;
                            this.currentOpenPositions[1] = this.findDoubleChestOtherHalf(target);
                            if (result instanceof Success success && success.swingSource() == SwingSource.CLIENT) {
                                this.mc.player.swingHand(Hand.MAIN_HAND);
                            }

                            if (BepSettings.debug()) {
                                this.info("Auto-opening container at " + target.toShortString(), new Object[0]);
                            }
                        } else {
                            this.blockedContainers.put(target, 100);
                            if (BepSettings.debug()) {
                                this.info("Container at " + target.toShortString() + " did not open, adding to cooldown list", new Object[0]);
                            }
                        }
                    }
                }
            } else {
                this.clearAutoOpenTarget();
            }
        } else {
            this.clearAutoOpenTarget();
        }
    }

    private double interactionReach() {
        return ChestTrackerOpenState.reach((Double)this.autoOpenRange.get(), this.mc.player.getBlockInteractionRange());
    }

    private BlockHitResult openHit(BlockPos canonical, double reach) {
        Vec3d eye = this.mc.player.getEyePos();
        BlockPos other = this.findDoubleChestOtherHalf(canonical);
        BlockHitResult best = null;
        double bestDistance = Double.MAX_VALUE;

        for (BlockPos half : other == null ? List.of(canonical) : List.of(canonical, other)) {
            double distance = ChestTrackerOpenState.cubeDistance(
                eye.x, eye.y, eye.z, half.getX(), half.getY(), half.getZ()
            );
            if (!(distance > reach) && !(distance >= bestDistance)) {
                BlockHitResult hit = this.traceHalf(eye, half);
                if (hit != null) {
                    best = hit;
                    bestDistance = distance;
                }
            }
        }

        return best;
    }

    private BlockHitResult traceHalf(Vec3d eye, BlockPos pos) {
        VoxelShape shape = this.mc.world.getBlockState(pos).getOutlineShape(this.mc.world, pos);
        Box box = shape.isEmpty() ? new Box(pos) : shape.getBoundingBox().offset(pos.getX(), pos.getY(), pos.getZ());
        Vec3d aim = new Vec3d(
            MathHelper.clamp(eye.x, box.minX, box.maxX),
            MathHelper.clamp(eye.y, box.minY, box.maxY),
            MathHelper.clamp(eye.z, box.minZ, box.maxZ)
        );
        if (this.touchesContainer(pos)) {
            aim = aim.lerp(box.getCenter(), 0.35);
        }

        Vec3d direction = aim.subtract(eye);
        double length = direction.length();
        if (length < 1.0E-4) {
            return null;
        } else {
            BlockHitResult hit = this.mc
                .world
                .raycast(
                    new RaycastContext(eye, aim.add(direction.multiply(0.1 / length)), ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player)
                );
            return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
        }
    }

    private boolean touchesContainer(BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (ChestTrackerIndex.container(this.mc.world.getBlockState(pos.offset(dir)).getBlock())) {
                return true;
            }
        }

        return false;
    }

    private BlockHitResult aimedHit(float yaw, float pitch, double reach) {
        Vec3d eye = this.mc.player.getEyePos();
        return this.mc
            .world
            .raycast(
                new RaycastContext(
                    eye,
                    eye.add(RotationUtils.getRotationVector(pitch, yaw).multiply(reach)),
                    ShapeType.OUTLINE,
                    FluidHandling.NONE,
                    this.mc.player
                )
            );
    }

    private boolean hitsTarget(BlockHitResult hit) {
        return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(this.autoOpenTarget);
    }

    private boolean turnTowards(Vec3d point) {
        float[] rotation = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), point);
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float yawDelta = MathHelper.wrapDegrees(rotation[0] - this.mc.player.getYaw());
        float pitchDelta = rotation[1] - this.mc.player.getPitch();
        float yaw = this.mc.player.getYaw() + MathHelper.clamp(yawDelta, -maxStep, maxStep);
        this.mc.player.setYaw(yaw);
        this.mc.player.setHeadYaw(yaw);
        this.mc
            .player
            .setPitch(MathHelper.clamp(this.mc.player.getPitch() + MathHelper.clamp(pitchDelta, -maxStep, maxStep), -90.0F, 90.0F));
        return Math.abs(yawDelta) <= 3.0F && Math.abs(pitchDelta) <= 3.0F;
    }

    private static boolean externalPathing() {
        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        return baritone != null && (baritone.getPathingBehavior().isPathing() || baritone.getPathingControlManager().mostRecentInControl().isPresent());
    }

    private boolean userMovementInput() {
        return Input.isPressed(this.mc.options.forwardKey)
            || Input.isPressed(this.mc.options.backKey)
            || Input.isPressed(this.mc.options.leftKey)
            || Input.isPressed(this.mc.options.rightKey)
            || Input.isPressed(this.mc.options.jumpKey)
            || Input.isPressed(this.mc.options.sneakKey);
    }

    private void releaseAutoOpenMovement() {
        this.mc.options.forwardKey.setPressed(false);
        this.mc.options.backKey.setPressed(false);
        this.mc.options.leftKey.setPressed(false);
        this.mc.options.rightKey.setPressed(false);
        this.mc.options.jumpKey.setPressed(false);
        this.mc.options.sneakKey.setPressed(false);
        this.mc.options.sprintKey.setPressed(false);
        this.mc.player.setSprinting(false);
    }

    private void clearAutoOpenTarget() {
        this.autoOpenTarget = null;
        this.autoOpenTicks = 0;
        this.openState.reset();
    }

    private void clearAutoOpen() {
        this.clearAutoOpenTarget();
        this.autoOpenLevel = null;
        this.shouldAutoClose = false;
        this.ticksUntilClose = 0;
        this.autoCloseMenu = null;
    }

    private boolean closeAutoOpened(ScreenHandler menu) {
        return menu != null && !InventoryAutomation.get().owned() ? ContainerSession.closeExact(menu) : false;
    }

    private void scheduleAutoClose(ScreenHandler menu) {
        this.autoCloseMenu = menu;
        this.shouldAutoClose = true;
        this.ticksUntilClose = BepSettings.containerContentsDelay();
    }

    @EventHandler
    private void onInventory(InventoryEvent event) {
        if (this.isActive()) {
            if (this.mc.player != null && this.mc.world != null) {
                ScreenHandler handler = this.mc.player.currentScreenHandler;
                if (handler != null && handler != this.mc.player.playerScreenHandler) {
                    if (event.packet.syncId() == handler.syncId) {
                        BlockPos trackPos = this.openingTracker.position(handler);
                        if (trackPos == null) {
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                        } else if (!this.isTrackableContainer(this.mc.world.getBlockState(trackPos).getBlock())) {
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                            this.currentOpenPositions = new BlockPos[2];
                        } else {
                            boolean wasAutoOpened = this.awaiting;
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                            this.blockedContainers.remove(trackPos);
                            if (this.currentOpenPositions[1] != null) {
                                this.blockedContainers.remove(this.currentOpenPositions[1]);
                            }

                            if (BepSettings.debug()) {
                                this.info("Inventory event fired - wasAutoOpened: " + wasAutoOpened, new Object[0]);
                            }

                            List<ItemStack> items = new ArrayList<>();
                            int containerSlots = handler.slots.size() - 36;

                            for (int i = 0; i < containerSlots && i < handler.slots.size(); i++) {
                                Slot slot = (Slot)handler.slots.get(i);
                                ItemStack stack = slot.getStack();
                                if (!stack.isEmpty()) {
                                    items.add(stack.copy());
                                }
                            }

                            String currentDim = this.getCurrentDimension();
                            String containerType = this.getContainerType(trackPos);
                            this.trackContents(trackPos, currentDim, containerType, items, handler);
                            if (BepSettings.debug()) {
                                this.info("Tracked " + containerType + " (" + items.size() + " items)", new Object[0]);
                            }

                            if (wasAutoOpened) {
                                this.scheduleAutoClose(handler);
                            }

                            this.containerPositionsForClose[0] = trackPos;
                            this.containerPositionsForClose[1] = this.findDoubleChestOtherHalf(trackPos);
                            this.lastScreenHandler = handler;
                            this.currentOpenPositions = new BlockPos[2];
                        }
                    }
                }
            }
        }
    }

    private void trackContainerOnClose() {
        if (this.lastScreenHandler == null || this.containerPositionsForClose[0] == null) {
            this.lastScreenHandler = null;
            this.containerPositionsForClose = new BlockPos[2];
        } else if (this.mc.player != null && this.mc.world != null) {
            BlockPos trackPos = this.openingTracker.closedPosition(this.lastScreenHandler);
            if (trackPos != null && trackPos.equals(this.containerPositionsForClose[0])) {
                Block block = this.mc.world.getBlockState(trackPos).getBlock();
                if (!this.isTrackableContainer(block)) {
                    if (!this.isContainerBlock(block)) {
                        this.getData().removeContainer(trackPos, this.getCurrentDimension());
                    }

                    if (BepSettings.debug()) {
                        this.info("Block at " + trackPos.toShortString() + " is no longer a trackable container", new Object[0]);
                    }

                    this.lastScreenHandler = null;
                    this.containerPositionsForClose = new BlockPos[2];
                } else {
                    List<ItemStack> items = new ArrayList<>();
                    int containerSlots = this.lastScreenHandler.slots.size() - 36;

                    for (int i = 0; i < containerSlots && i < this.lastScreenHandler.slots.size(); i++) {
                        Slot slot = (Slot)this.lastScreenHandler.slots.get(i);
                        ItemStack stack = slot.getStack();
                        if (!stack.isEmpty()) {
                            items.add(stack.copy());
                        }
                    }

                    String currentDim = this.getCurrentDimension();
                    String containerType = this.getContainerType(trackPos);
                    this.trackContents(trackPos, currentDim, containerType, items, this.lastScreenHandler);
                    if (BepSettings.debug()) {
                        this.info("Tracked on close: " + containerType + " at " + trackPos.toShortString() + " (" + items.size() + " items)", new Object[0]);
                    }

                    this.lastScreenHandler = null;
                    this.containerPositionsForClose = new BlockPos[2];
                }
            } else {
                this.lastScreenHandler = null;
                this.containerPositionsForClose = new BlockPos[2];
            }
        } else {
            this.lastScreenHandler = null;
            this.containerPositionsForClose = new BlockPos[2];
        }
    }

    private void trackContents(BlockPos pos, String dimension, String type, List<ItemStack> items, ScreenHandler menu) {
        BlockPos other = menu instanceof GenericContainerScreenHandler chest && chest.getRows() == 6 ? this.findDoubleChestOtherHalf(pos) : null;
        this.getData().trackContainer(pos, dimension, type, items, other);
        this.lastRenderCacheUpdate = 0L;
    }

    private void updateRenderCache() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - this.lastRenderCacheUpdate > 1000L) {
            String currentDim = this.getCurrentDimension();

            for (TrackedContainer container : this.getData().getAllContainers(currentDim)) {
                BlockPos pos = container.getPosition();
                if (this.mc.world.isPosLoaded(pos) && !this.isContainerBlock(this.mc.world.getBlockState(pos).getBlock())) {
                    this.getData().removeContainer(pos, currentDim);
                }
            }

            this.renderCache = new ArrayList<>(this.getData().getAllContainers(currentDim));
            this.renderDoubleChestDirs.clear();

            for (TrackedContainer containerx : this.renderCache) {
                Direction connected = this.findDoubleChestDirection(containerx.getPosition());
                if (connected != null) {
                    this.renderDoubleChestDirs.put(containerx.getPosition(), connected);
                }
            }

            this.lastRenderCacheUpdate = currentTime;
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.player != null && this.mc.world != null) {
            this.updateRenderCache();
            if ((Boolean)this.renderTracked.get() || (Boolean)this.renderSearchResults.get()) {
                double maxDist = ((Integer)this.renderDistance.get()).intValue();
                double maxDistSq = maxDist * maxDist;

                for (TrackedContainer container : this.renderCache) {
                    BlockPos pos = container.getPosition();
                    double distSq = this.mc.player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                    if (!(distSq > maxDistSq)) {
                        boolean isSearchResult = this.currentSearchItemId != null && container.getItemCount(this.currentSearchItemId) > 0;
                        boolean shouldRender = false;
                        SettingColor sideCol = null;
                        SettingColor lineCol = null;
                        if (isSearchResult && (Boolean)this.renderSearchResults.get()) {
                            shouldRender = true;
                            sideCol = (SettingColor)this.searchColor.get();
                            lineCol = (SettingColor)this.searchLineColor.get();
                        } else if ((Boolean)this.renderTracked.get()) {
                            shouldRender = true;
                            sideCol = (SettingColor)this.trackedColor.get();
                            lineCol = (SettingColor)this.trackedColor.get();
                        }

                        if (shouldRender) {
                            Direction connected = this.renderDoubleChestDirs.get(pos);
                            event.renderer.box(pos, sideCol, lineCol, (ShapeMode)this.shapeMode.get(), connected == null ? 0 : Dir.get(connected));
                            if (connected != null) {
                                event.renderer
                                    .box(pos.offset(connected), sideCol, lineCol, (ShapeMode)this.shapeMode.get(), Dir.get(connected.getOpposite()));
                            }

                            if (isSearchResult && (Boolean)this.renderSearchResults.get() && (Boolean)this.searchTracers.get()) {
                                event.renderer
                                    .line(
                                        RenderUtils.center.x,
                                        RenderUtils.center.y,
                                        RenderUtils.center.z,
                                        pos.getX() + 0.5,
                                        pos.getY() + 0.5,
                                        pos.getZ() + 0.5,
                                        (Color)this.searchLineColor.get()
                                    );
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (this.mc.player != null && this.mc.world != null) {
            if ((Boolean)this.renderLabels.get()) {
                if (this.currentSearchItem != null) {
                    this.updateRenderCache();
                    double maxDist = ((Integer)this.labelMaxDistance.get()).intValue();
                    double maxDistSq = maxDist * maxDist;
                    double iconScale = (Double)this.labelScale.get() * this.mc.getWindow().getScaleFactor();
                    Vector3d tempVec = new Vector3d();
                    ItemStack icon = new ItemStack(this.currentSearchItem);

                    for (TrackedContainer container : this.renderCache) {
                        BlockPos pos = container.getPosition();
                        double distSq = this.mc.player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                        if (!(distSq > maxDistSq) && container.getItemCount(this.currentSearchItemId) > 0) {
                            tempVec.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                            if (NametagUtils.to2D(tempVec, iconScale, false)) {
                                NametagUtils.begin(tempVec, event.drawContext);
                                RenderUtils.drawItem(event.drawContext, icon, -8, -8, 1.0F, true, null, false);
                                NametagUtils.end(event.drawContext);
                            }
                        }
                    }
                }
            }
        }
    }

    private BlockPos findDoubleChestOtherHalf(BlockPos pos) {
        Direction connected = this.findDoubleChestDirection(pos);
        return connected == null ? null : pos.offset(connected);
    }

    private Direction findDoubleChestDirection(BlockPos pos) {
        return ChestTrackerDataV2.otherHalf(this.mc.world, pos) == null ? null : ChestBlock.getFacing(this.mc.world.getBlockState(pos));
    }

    public WWidget getWidget(GuiTheme theme) {
        WTable table = theme.table();
        WButton openBrowser = (WButton)table.add(theme.button(Lang.f("Open Browser (%s)", this.browserKey.get()))).expandX().widget();
        openBrowser.action = () -> this.mc.setScreen(new ChestTrackerScreen(this));
        table.row();
        WButton searchHeld = (WButton)table.add(theme.button("Search Held Item")).expandX().widget();
        searchHeld.action = this::searchHeldItem;
        table.row();
        WButton clearSearch = (WButton)table.add(theme.button("Clear Search")).expandX().widget();
        clearSearch.action = () -> {
            this.setSearchItem(null);
            if (BepSettings.debug()) {
                this.info("Search cleared", new Object[0]);
            }
        };
        table.row();
        WButton saveData = (WButton)table.add(theme.button("Save Data")).expandX().widget();
        saveData.action = () -> ChestTrackerDataManager.saveData();
        table.row();
        WButton clearAll = (WButton)table.add(theme.button("Clear All Data")).expandX().widget();
        clearAll.action = () -> {
            this.getData().clearAll();
            if (BepSettings.debug()) {
                this.info("All data cleared", new Object[0]);
            }
        };
        return table;
    }

    private void searchHeldItem() {
        if (this.mc.player != null) {
            ItemStack held = this.mc.player.getMainHandStack();
            if (held.isEmpty()) {
                if (BepSettings.debug()) {
                    this.warning("No item in hand", new Object[0]);
                }
            } else {
                this.setSearchItem(held.getItem());
                List<TrackedContainer> results = this.getData().searchItem(this.currentSearchItem);
                if (BepSettings.debug()) {
                    this.info("Found " + results.size() + " containers with " + this.currentSearchItem.getName().getString(), new Object[0]);
                }
            }
        }
    }

    private boolean isContainerBlock(Block block) {
        return block instanceof ChestBlock
            || block instanceof BarrelBlock
            || block instanceof ShulkerBoxBlock
            || block instanceof EnderChestBlock
            || block instanceof HopperBlock
            || block instanceof DispenserBlock;
    }

    private boolean isTrackableContainer(Block block) {
        if (!(block instanceof ChestBlock) && !(block instanceof TrappedChestBlock)) {
            if (block instanceof BarrelBlock) {
                return (Boolean)this.trackBarrels.get();
            } else if (block instanceof ShulkerBoxBlock) {
                return (Boolean)this.trackShulkers.get();
            } else if (block instanceof EnderChestBlock) {
                return (Boolean)this.trackEnderChests.get();
            } else if (block instanceof HopperBlock) {
                return (Boolean)this.trackHoppers.get();
            } else {
                return !(block instanceof DispenserBlock) && !(block instanceof DropperBlock) ? false : (Boolean)this.trackDispensers.get();
            }
        } else {
            return block != Blocks.COPPER_CHEST
                    && block != Blocks.EXPOSED_COPPER_CHEST
                    && block != Blocks.WEATHERED_COPPER_CHEST
                    && block != Blocks.OXIDIZED_COPPER_CHEST
                    && block != Blocks.WAXED_COPPER_CHEST
                    && block != Blocks.WAXED_EXPOSED_COPPER_CHEST
                    && block != Blocks.WAXED_WEATHERED_COPPER_CHEST
                    && block != Blocks.WAXED_OXIDIZED_COPPER_CHEST
                ? (Boolean)this.trackChests.get()
                : (Boolean)this.trackCopperChests.get();
        }
    }

    private String getContainerType(BlockPos pos) {
        if (this.mc.world == null) {
            return "container";
        } else {
            Block block = this.mc.world.getBlockState(pos).getBlock();
            if (block == Blocks.COPPER_CHEST
                || block == Blocks.EXPOSED_COPPER_CHEST
                || block == Blocks.WEATHERED_COPPER_CHEST
                || block == Blocks.OXIDIZED_COPPER_CHEST
                || block == Blocks.WAXED_COPPER_CHEST
                || block == Blocks.WAXED_EXPOSED_COPPER_CHEST
                || block == Blocks.WAXED_WEATHERED_COPPER_CHEST
                || block == Blocks.WAXED_OXIDIZED_COPPER_CHEST) {
                return "copper_chest";
            } else if (block instanceof ChestBlock || block instanceof TrappedChestBlock) {
                return "chest";
            } else if (block instanceof BarrelBlock) {
                return "barrel";
            } else if (block instanceof ShulkerBoxBlock) {
                return "shulker_box";
            } else if (block instanceof EnderChestBlock) {
                return "ender_chest";
            } else if (block instanceof HopperBlock) {
                return "hopper";
            } else if (block instanceof DispenserBlock) {
                return "dispenser";
            } else {
                return block instanceof DropperBlock ? "dropper" : "container";
            }
        }
    }

    private boolean isInContainerScreen() {
        if (this.mc.currentScreen == null) {
            return false;
        } else {
            return this.mc.player == null ? false : this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler;
        }
    }

    private String getCurrentDimension() {
        return this.mc.world == null ? "unknown" : this.mc.world.getRegistryKey().getValue().toString();
    }

    public void searchItem(Item item) {
        this.setSearchItem(item);
    }

    private void setSearchItem(Item item) {
        this.currentSearchItem = item;
        this.currentSearchItemId = item == null ? null : Registries.ITEM.getId(item).toString();
    }

    public double getRenderDistance() {
        return ((Integer)this.renderDistance.get()).intValue();
    }
}
