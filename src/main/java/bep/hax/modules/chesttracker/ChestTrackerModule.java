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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.InteractionResult.SwingSource;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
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
                    if (this.mc.gui.screen() == null && !Input.isKeyPressed(292)) {
                        this.mc.gui.setScreen(new ChestTrackerScreen(this));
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
    private AbstractContainerMenu autoCloseMenu;
    private final ChestTrackerOpenState openState = new ChestTrackerOpenState();
    private BlockPos autoOpenTarget;
    private ClientLevel autoOpenLevel;
    private int autoOpenTicks;
    private static final int AWAITING_TIMEOUT = 40;
    private static final int AUTO_CLOSE_RETRY_TICKS = 5;
    private final Map<BlockPos, Integer> blockedContainers = new HashMap<>();
    private static final int BLOCKED_COOLDOWN_TICKS = 100;
    private boolean wasInContainerScreen = false;
    private AbstractContainerMenu lastScreenHandler = null;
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
        if (this.mc.player != null && this.mc.level != null && this.mc.gameMode != null) {
            if (!this.mc.player.isAlive() || this.autoOpenLevel != null && this.autoOpenLevel != this.mc.level) {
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
                AbstractContainerMenu handler = this.mc.player.containerMenu;
                if (handler != null && handler != this.mc.player.inventoryMenu) {
                    this.lastScreenHandler = handler;
                    BlockPos associated = this.openingTracker.position(handler);
                    this.containerPositionsForClose[0] = associated;
                    this.containerPositionsForClose[1] = associated == null ? null : this.findDoubleChestOtherHalf(associated);
                }
            }

            this.wasInContainerScreen = currentlyInContainer;
            if (this.shouldAutoClose) {
                if (!this.isInContainerScreen() || this.mc.player.containerMenu != this.autoCloseMenu) {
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
                    && this.mc.player.containerMenu.getCarried().isEmpty()) {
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

                        AbstractContainerMenu handler = this.mc.player.containerMenu;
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
                                ItemStack stack = slot.getItem();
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

            if (this.mc.gui.screen() != null || !(Boolean)this.autoOpenEnabled.get() || externalPathing()) {
                this.clearAutoOpenTarget();
            } else if (!this.awaiting) {
                if (this.autoOpenTarget != null) {
                    this.stepAutoOpen();
                } else if (!this.mc.player.isSecondaryUseActive()
                    && this.mc.player.containerMenu == this.mc.player.inventoryMenu
                    && this.mc.player.inventoryMenu.getCarried().isEmpty()
                    && this.getData() != null) {
                    if (!this.userMovementInput() && InventoryManager.getInstance().inventoryClickClean()) {
                        if (this.tickCounter < (Integer)this.autoOpenDelay.get()) {
                            this.tickCounter++;
                        } else {
                            this.tickCounter = 0;
                            int range = (int)Math.ceil((Double)this.autoOpenRange.get());
                            BlockPos playerPos = this.mc.player.blockPosition();
                            String currentDim = this.getCurrentDimension();

                            for (int x = -range; x <= range; x++) {
                                for (int y = -range; y <= range; y++) {
                                    for (int z = -range; z <= range; z++) {
                                        BlockPos blockPos = playerPos.offset(x, y, z);
                                        BlockState blockState = this.mc.level.getBlockState(blockPos);
                                        Block block = blockState.getBlock();
                                        if (this.isTrackableContainer(block)) {
                                            boolean isAlreadyTracked = this.getData().getContainer(blockPos, currentDim) != null;
                                            if (!isAlreadyTracked && block instanceof ChestBlock) {
                                                ChestType chestType = (ChestType)blockState.getValue(ChestBlock.TYPE);
                                                if (chestType == ChestType.LEFT || chestType == ChestType.RIGHT) {
                                                    Direction facing = (Direction)blockState.getValue(ChestBlock.FACING);
                                                    BlockPos otherHalf = blockPos.relative(
                                                        chestType == ChestType.LEFT ? facing.getClockWise() : facing.getCounterClockWise()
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
                                                    && !(this.mc.player.getEyePosition().distanceToSqr(hit.getLocation()) > reach * reach)
                                                    && !this.blockedContainers.containsKey(hit.getBlockPos())) {
                                                    this.autoOpenTarget = hit.getBlockPos().immutable();
                                                    this.autoOpenLevel = this.mc.level;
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
        } else if (this.isTrackableContainer(this.mc.level.getBlockState(this.autoOpenTarget).getBlock())
            && this.mc.player.containerMenu == this.mc.player.inventoryMenu
            && this.mc.player.inventoryMenu.getCarried().isEmpty()) {
            double reach = this.interactionReach();
            BlockHitResult visible = this.openHit(this.autoOpenTarget, reach);
            if (visible != null && !(this.mc.player.getEyePosition().distanceToSqr(visible.getLocation()) > reach * reach)) {
                if (!visible.getBlockPos().equals(this.autoOpenTarget)) {
                    if (this.blockedContainers.containsKey(visible.getBlockPos())) {
                        this.clearAutoOpenTarget();
                        return;
                    }

                    this.autoOpenTarget = visible.getBlockPos().immutable();
                    this.openState.reset();
                }

                boolean clean = InventoryManager.getInstance().inventoryClickClean()
                    && !this.mc.player.isSprinting()
                    && !this.mc.player.isSecondaryUseActive()
                    && !this.mc.player.isUsingItem();
                if (this.openState.settle(clean)) {
                    boolean turned = this.turnTowards(visible.getLocation());
                    BlockHitResult cameraHit = this.aimedHit(this.mc.player.getYRot(), this.mc.player.getXRot(), reach);
                    RotationUtils rotations = RotationUtils.getInstance();
                    BlockHitResult sentHit = this.aimedHit(rotations.getServerYaw(), rotations.getServerPitch(), reach);
                    boolean aligned = turned && this.hitsTarget(cameraHit) && this.hitsTarget(sentHit);
                    if (this.openState.aim(aligned)) {
                        BlockPos target = this.autoOpenTarget;
                        InteractionResult result = this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, cameraHit);
                        this.clearAutoOpenTarget();
                        if (result.consumesAction()) {
                            this.blockedContainers.remove(target);
                            this.awaiting = true;
                            this.awaitingTicks = 0;
                            this.awaitingScreenSeen = false;
                            this.currentOpenPositions[0] = target;
                            this.currentOpenPositions[1] = this.findDoubleChestOtherHalf(target);
                            if (result instanceof Success success && success.swingSource() == SwingSource.PREDICTED) {
                                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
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
        return ChestTrackerOpenState.reach((Double)this.autoOpenRange.get(), this.mc.player.blockInteractionRange());
    }

    private BlockHitResult openHit(BlockPos canonical, double reach) {
        Vec3 eye = this.mc.player.getEyePosition();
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

    private BlockHitResult traceHalf(Vec3 eye, BlockPos pos) {
        VoxelShape shape = this.mc.level.getBlockState(pos).getShape(this.mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos.getX(), pos.getY(), pos.getZ());
        Vec3 aim = new Vec3(
            Mth.clamp(eye.x, box.minX, box.maxX),
            Mth.clamp(eye.y, box.minY, box.maxY),
            Mth.clamp(eye.z, box.minZ, box.maxZ)
        );
        Vec3 direction = aim.subtract(eye);
        double length = direction.length();
        if (length < 1.0E-4) {
            return null;
        } else {
            BlockHitResult hit = this.mc
                .level
                .clip(
                    new ClipContext(eye, aim.add(direction.scale(0.1 / length)), net.minecraft.world.level.ClipContext.Block.OUTLINE, Fluid.NONE, this.mc.player)
                );
            return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
        }
    }

    private BlockHitResult aimedHit(float yaw, float pitch, double reach) {
        Vec3 eye = this.mc.player.getEyePosition();
        return this.mc
            .level
            .clip(
                new ClipContext(
                    eye,
                    eye.add(RotationUtils.getRotationVector(pitch, yaw).scale(reach)),
                    net.minecraft.world.level.ClipContext.Block.OUTLINE,
                    Fluid.NONE,
                    this.mc.player
                )
            );
    }

    private boolean hitsTarget(BlockHitResult hit) {
        return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(this.autoOpenTarget);
    }

    private boolean turnTowards(Vec3 point) {
        float[] rotation = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), point);
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float yawDelta = Mth.wrapDegrees(rotation[0] - this.mc.player.getYRot());
        float pitchDelta = rotation[1] - this.mc.player.getXRot();
        float yaw = this.mc.player.getYRot() + Mth.clamp(yawDelta, -maxStep, maxStep);
        this.mc.player.setYRot(yaw);
        this.mc.player.setYHeadRot(yaw);
        this.mc
            .player
            .setXRot(Mth.clamp(this.mc.player.getXRot() + Mth.clamp(pitchDelta, -maxStep, maxStep), -90.0F, 90.0F));
        return Math.abs(yawDelta) <= 3.0F && Math.abs(pitchDelta) <= 3.0F;
    }

    private static boolean externalPathing() {
        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        return baritone != null && (baritone.getPathingBehavior().isPathing() || baritone.getPathingControlManager().mostRecentInControl().isPresent());
    }

    private boolean userMovementInput() {
        return Input.isPressed(this.mc.options.keyUp)
            || Input.isPressed(this.mc.options.keyDown)
            || Input.isPressed(this.mc.options.keyLeft)
            || Input.isPressed(this.mc.options.keyRight)
            || Input.isPressed(this.mc.options.keyJump)
            || Input.isPressed(this.mc.options.keyShift);
    }

    private void releaseAutoOpenMovement() {
        this.mc.options.keyUp.setDown(false);
        this.mc.options.keyDown.setDown(false);
        this.mc.options.keyLeft.setDown(false);
        this.mc.options.keyRight.setDown(false);
        this.mc.options.keyJump.setDown(false);
        this.mc.options.keyShift.setDown(false);
        this.mc.options.keySprint.setDown(false);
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

    private boolean closeAutoOpened(AbstractContainerMenu menu) {
        return menu != null && !InventoryAutomation.get().owned() ? ContainerSession.closeExact(menu) : false;
    }

    private void scheduleAutoClose(AbstractContainerMenu menu) {
        this.autoCloseMenu = menu;
        this.shouldAutoClose = true;
        this.ticksUntilClose = BepSettings.containerContentsDelay();
    }

    @EventHandler
    private void onInventory(InventoryEvent event) {
        if (this.isActive()) {
            if (this.mc.player != null && this.mc.level != null) {
                AbstractContainerMenu handler = this.mc.player.containerMenu;
                if (handler != null && handler != this.mc.player.inventoryMenu) {
                    if (event.packet.containerId() == handler.containerId) {
                        BlockPos trackPos = this.openingTracker.position(handler);
                        if (trackPos == null) {
                            this.awaiting = false;
                            this.awaitingTicks = 0;
                        } else if (!this.isTrackableContainer(this.mc.level.getBlockState(trackPos).getBlock())) {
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
                                ItemStack stack = slot.getItem();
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
        } else if (this.mc.player != null && this.mc.level != null) {
            BlockPos trackPos = this.openingTracker.closedPosition(this.lastScreenHandler);
            if (trackPos != null && trackPos.equals(this.containerPositionsForClose[0])) {
                Block block = this.mc.level.getBlockState(trackPos).getBlock();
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
                        ItemStack stack = slot.getItem();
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

    private void trackContents(BlockPos pos, String dimension, String type, List<ItemStack> items, AbstractContainerMenu menu) {
        BlockPos other = menu instanceof ChestMenu chest && chest.getRowCount() == 6 ? this.findDoubleChestOtherHalf(pos) : null;
        this.getData().trackContainer(pos, dimension, type, items, other);
        this.lastRenderCacheUpdate = 0L;
    }

    private void updateRenderCache() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - this.lastRenderCacheUpdate > 1000L) {
            String currentDim = this.getCurrentDimension();

            for (TrackedContainer container : this.getData().getAllContainers(currentDim)) {
                BlockPos pos = container.getPosition();
                if (this.mc.level.isLoaded(pos) && !this.isContainerBlock(this.mc.level.getBlockState(pos).getBlock())) {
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
        if (this.mc.player != null && this.mc.level != null) {
            this.updateRenderCache();
            if ((Boolean)this.renderTracked.get() || (Boolean)this.renderSearchResults.get()) {
                double maxDist = ((Integer)this.renderDistance.get()).intValue();
                double maxDistSq = maxDist * maxDist;

                for (TrackedContainer container : this.renderCache) {
                    BlockPos pos = container.getPosition();
                    double distSq = this.mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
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
                                    .box(pos.relative(connected), sideCol, lineCol, (ShapeMode)this.shapeMode.get(), Dir.get(connected.getOpposite()));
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
        if (this.mc.player != null && this.mc.level != null) {
            if ((Boolean)this.renderLabels.get()) {
                if (this.currentSearchItem != null) {
                    this.updateRenderCache();
                    double maxDist = ((Integer)this.labelMaxDistance.get()).intValue();
                    double maxDistSq = maxDist * maxDist;
                    double iconScale = (Double)this.labelScale.get() * this.mc.getWindow().getGuiScale();
                    Vector3d tempVec = new Vector3d();
                    ItemStack icon = new ItemStack(this.currentSearchItem);

                    for (TrackedContainer container : this.renderCache) {
                        BlockPos pos = container.getPosition();
                        double distSq = this.mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                        if (!(distSq > maxDistSq) && container.getItemCount(this.currentSearchItemId) > 0) {
                            tempVec.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                            if (NametagUtils.to2D(tempVec, iconScale, false)) {
                                NametagUtils.begin(tempVec, event.graphics);
                                RenderUtils.drawItem(event.graphics, icon, -8, -8, 1.0F, true, null, false);
                                NametagUtils.end(event.graphics);
                            }
                        }
                    }
                }
            }
        }
    }

    private BlockPos findDoubleChestOtherHalf(BlockPos pos) {
        Direction connected = this.findDoubleChestDirection(pos);
        return connected == null ? null : pos.relative(connected);
    }

    private Direction findDoubleChestDirection(BlockPos pos) {
        return ChestTrackerDataV2.otherHalf(this.mc.level, pos) == null ? null : ChestBlock.getConnectedDirection(this.mc.level.getBlockState(pos));
    }

    public WWidget getWidget(GuiTheme theme) {
        WTable table = theme.table();
        WButton openBrowser = (WButton)table.add(theme.button(Lang.f("Open Browser (%s)", this.browserKey.get()))).expandX().widget();
        openBrowser.action = () -> this.mc.gui.setScreen(new ChestTrackerScreen(this));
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
            ItemStack held = this.mc.player.getMainHandItem();
            if (held.isEmpty()) {
                if (BepSettings.debug()) {
                    this.warning("No item in hand", new Object[0]);
                }
            } else {
                this.setSearchItem(held.getItem());
                List<TrackedContainer> results = this.getData().searchItem(this.currentSearchItem);
                if (BepSettings.debug()) {
                    this.info("Found " + results.size() + " containers with " + new ItemStack(this.currentSearchItem).getHoverName().getString(), new Object[0]);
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
            return block != Blocks.COPPER_CHEST.weathering().unaffected()
                    && block != Blocks.COPPER_CHEST.weathering().exposed()
                    && block != Blocks.COPPER_CHEST.weathering().weathered()
                    && block != Blocks.COPPER_CHEST.weathering().oxidized()
                    && block != Blocks.COPPER_CHEST.waxed().unaffected()
                    && block != Blocks.COPPER_CHEST.waxed().exposed()
                    && block != Blocks.COPPER_CHEST.waxed().weathered()
                    && block != Blocks.COPPER_CHEST.waxed().oxidized()
                ? (Boolean)this.trackChests.get()
                : (Boolean)this.trackCopperChests.get();
        }
    }

    private String getContainerType(BlockPos pos) {
        if (this.mc.level == null) {
            return "container";
        } else {
            Block block = this.mc.level.getBlockState(pos).getBlock();
            if (block == Blocks.COPPER_CHEST.weathering().unaffected()
                || block == Blocks.COPPER_CHEST.weathering().exposed()
                || block == Blocks.COPPER_CHEST.weathering().weathered()
                || block == Blocks.COPPER_CHEST.weathering().oxidized()
                || block == Blocks.COPPER_CHEST.waxed().unaffected()
                || block == Blocks.COPPER_CHEST.waxed().exposed()
                || block == Blocks.COPPER_CHEST.waxed().weathered()
                || block == Blocks.COPPER_CHEST.waxed().oxidized()) {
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
        if (this.mc.gui.screen() == null) {
            return false;
        } else {
            return this.mc.player == null ? false : this.mc.player.containerMenu != this.mc.player.inventoryMenu;
        }
    }

    private String getCurrentDimension() {
        return this.mc.level == null ? "unknown" : this.mc.level.dimension().identifier().toString();
    }

    public void searchItem(Item item) {
        this.setSearchItem(item);
    }

    private void setSearchItem(Item item) {
        this.currentSearchItem = item;
        this.currentSearchItemId = item == null ? null : BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public double getRenderDistance() {
        return ((Integer)this.renderDistance.get()).intValue();
    }
}
