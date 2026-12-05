package bep.hax.modules.stashsorter;

import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.InventoryAutomation;
import bep.hax.modules.chesttracker.ChestTrackerDataManager;
import bep.hax.modules.chesttracker.ChestTrackerDataV2;
import bep.hax.modules.chesttracker.TrackedContainer;
import bep.hax.modules.stashsorter.data.ChestPin;
import bep.hax.modules.stashsorter.data.SortZone;
import bep.hax.modules.stashsorter.data.SorterWorldStore;
import bep.hax.modules.stashsorter.logic.SortPlanner;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.ContainerGeometry;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import bep.hax.util.SortGroupKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockEntityIterator;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemConvertible;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.block.BarrelBlock;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.registry.Registries;
import net.minecraft.util.hit.HitResult.Type;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public class StashSorter extends Module {
    private final ContainerSession session = new ContainerSession();
    private static final int MAX_RETRIES = 3;
    private static final int MAX_PASSES = 4;
    private static final int OPEN_ALIGN_TIMEOUT = 40;
    private static final float AIM_EPSILON = 3.0F;
    private static final int AIM_HOLD_TICKS = 1;
    private static final SettingColor AREA_LINE = new SettingColor(0, 220, 255, 220);
    private static final SettingColor AREA_SIDE = new SettingColor(0, 220, 255, 0);
    private static final SettingColor TARGET_COLOR = new SettingColor(255, 170, 0, 60);
    private static final Color PIN_LABEL_COLOR = new Color(255, 200, 60, 255);
    private static final Color LABEL_COLOR = new Color(255, 255, 255, 220);
    private static final Color MIXED_BOX_COLOR = new Color(160, 160, 160, 255);
    private static final Color EMPTY_BOX_COLOR = new Color(90, 90, 90, 255);
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgPathing = this.settings.createGroup("Pathing", false);
    private final SettingGroup sgOverlay = this.settings.createGroup("Overlay", false);
    private final SettingGroup sgTiming = this.settings.createGroup("Timing", false);
    private final SettingGroup sgSafety = this.settings.createGroup("Safety", false);
    private final Setting<Boolean> moveShulkers = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("move-shulkers"))
                        .description("Sort shulker boxes. They are never opened \u2014 they move sealed, grouped by what is inside them."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> minShulkersForOwnChest = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-shulkers-for-own-chest"))
                            .description(
                                "Boxes of one kind needed before that kind gets its own chest. Kinds under the bar share the misc/kit chest. 1 gives every kind its own."
                            ))
                        .defaultValue(4))
                    .min(1)
                    .max(64)
                    .sliderRange(1, 16)
                    .visible(this.moveShulkers::get))
                .build()
        );
    private final Setting<StashSorter.LooseItems> looseItems = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("loose-items"))
                        .description(
                            "Non-shulker items. Mixed Items Chest: sweep them all into one chest. Own Chests: one chest per kind past min-items-for-own-chest. Leave Alone: don't touch them."
                        ))
                    .defaultValue(StashSorter.LooseItems.MIXED_CHEST))
                .build()
        );
    private final Setting<Integer> minItemsForOwnChest = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-items-for-own-chest"))
                            .description(
                                "Items of one loose kind needed before it may claim an empty chest. Smaller piles stay where they are. Shulker kinds ignore this."
                            ))
                        .defaultValue(32))
                    .min(1)
                    .max(640)
                    .sliderRange(1, 128)
                    .visible(() -> this.looseItems.get() == StashSorter.LooseItems.OWN_CHESTS))
                .build()
        );
    private final Setting<Boolean> depositInventoryFirst = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("deposit-inventory-first"))
                        .description(
                            "Also file away what you are already carrying when the run starts. Off leaves your stacks alone and only sorts the chests."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> reservedHotbarSlots = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("reserved-hotbar-slots"))
                        .description(
                            "Leftmost hotbar slots the run never touches. Keep pearls, gapples and totems there so deposit-inventory-first cannot file them into a chest."
                        ))
                    .defaultValue(1))
                .min(0)
                .max(9)
                .sliderRange(0, 9)
                .build()
        );
    private final Setting<Boolean> verifyEveryChest = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("verify-every-chest"))
                        .description(
                            "Open and re-read every chest in the area on the first pass instead of trusting the index. Much slower; only worth it when the index is stale."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> safePathing = this.sgPathing
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("safe-pathing"))
                            .description(
                                "Forbid Baritone from breaking or placing blocks during the run, so it cannot tunnel through stash walls or bridge with the items it carries."
                            ))
                        .defaultValue(true))
                    .onChanged(v -> {
                        if (this.isActive()) {
                            this.nav().setSafePathing(v);
                        }
                    }))
                .build()
        );
    private final Setting<Boolean> chestOverlay = this.sgOverlay
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chest-overlay"))
                        .description("Show what is inside every indexed chest, through walls. Chests of the same kind share a colour; pinned chests are gold."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> overlayIcons = this.sgOverlay
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("overlay-icons"))
                            .description("Label chests with item icons instead of names \u2014 a shulker kind shows its content item on the box."))
                        .defaultValue(true))
                    .visible(this.chestOverlay::get))
                .build()
        );
    private final Setting<Boolean> overlayLookedAtOnly = this.sgOverlay
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("overlay-looked-at-only"))
                            .description("Only label the chest your crosshair points at (still works through walls). The boxes stay drawn for all of them."))
                        .defaultValue(false))
                    .visible(this.chestOverlay::get))
                .build()
        );
    private final Setting<Integer> overlayRange = this.sgOverlay
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("overlay-range"))
                            .description("How far the overlay reaches."))
                        .defaultValue(24))
                    .min(8)
                    .max(64)
                    .sliderRange(8, 64)
                    .visible(this.chestOverlay::get))
                .build()
        );
    private final Setting<Integer> openDelay = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("open-delay"))
                        .description("Ticks to wait for a container's contents after clicking it. Raise it on a laggy server."))
                    .defaultValue(4))
                .min(1)
                .max(20)
                .build()
        );
    private final Setting<Integer> settleDelay = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("settle-delay"))
                        .description(
                            "Extra ticks standing still before a container is clicked, since anticheats flag clicks made while moving. 0 still waits for one clean tick."
                        ))
                    .defaultValue(2))
                .min(0)
                .max(20)
                .build()
        );
    private final Setting<Integer> moveDelay = this.sgTiming
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("move-delay"))
                        .description("Ticks to settle between one leg of the run and the next."))
                    .defaultValue(2))
                .min(0)
                .max(100)
                .sliderRange(0, 40)
                .build()
        );
    private final Setting<Boolean> pauseOnStrangers = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("pause-on-strangers"))
                        .description("Pause while a non-friend player is in render distance; resumes on its own once they leave."))
                    .defaultValue(false))
                .build()
        );
    private StashSorter.SortState state = StashSorter.SortState.IDLE;
    private StashSorter.SortState lastState = StashSorter.SortState.IDLE;
    private int stateTicks = 0;
    private int timer = 0;
    private int openRetries = 0;
    private boolean menuSettled = false;
    private int settleTicks = 0;
    private int alignTicks = 0;
    private StashSorter.PauseReason pauseReason = null;
    private List<SortPlanner.SweepJob> jobs = new ArrayList<>();
    private int jobIdx = 0;
    private SortPlanner.SweepJob currentJob = null;
    private Map<String, List<BlockPos>> sigTargets = Map.of();
    private Map<String, String> keyCollapse = Map.of();
    private final Set<BlockPos> markedFull = new HashSet<>();
    private String currentRouteKey = null;
    private BlockPos currentDest = null;
    private int depositLastCount = -1;
    private ChestNavigator nav = null;
    private String lastGoalDesc = "";
    private final Set<Integer> keepSlots = new HashSet<>();
    private boolean keepSlotsCaptured = false;
    private final Set<Integer> strayCargo = new HashSet<>();
    private boolean holdsChestData = false;
    private final Set<String> deadRoutes = new HashSet<>();
    private final Map<String, BlockPos> overflowChests = new HashMap<>();
    private final Map<String, String> overflowRoutes = new HashMap<>();
    private final Map<BlockPos, Integer> knownFree = new HashMap<>();
    private final Set<BlockPos> emptyClaims = new HashSet<>();
    private final List<BlockPos> spareEmpties = new ArrayList<>();
    private List<BlockPos> unknownCache = List.of();
    private long unknownCacheTime = 0L;
    private String unknownCacheDim = null;
    private int chestsSwept = 0;
    private int stacksMoved = 0;
    private int shulkersMoved = 0;
    private long startTime = 0L;
    private int pass = 1;
    private int movedAtPassStart = 0;
    private StashSorter.SelectionPhase selectionPhase = StashSorter.SelectionPhase.NONE;
    private BlockPos selectionPos1 = null;
    private String selectionDim = null;
    private SorterWorldStore worldStore = null;
    private String storeServerId = null;
    private List<StashSorter.OverlayEntry> overlayCache = List.of();
    private long overlayCacheTime = 0L;
    private String overlayCacheDim = null;

    public StashSorter() {
        super(
            Bep.CATEGORY,
            "stash-sorter",
            "Sorts a stash from the ChestTracker index: each shulker kind gets its own chest, loose items their own or one mixed chest. Mark the area with '.sorter area'."
        );
    }

    public void onActivate() {
        if (this.session.closing()) {
            this.error("The previous container cleanup is still running. Try again in a moment.", new Object[0]);
            this.toggle();
        } else if (!BaritoneHelper.isAvailable()) {
            this.error("Baritone is required for StashSorter. Disabling.", new Object[0]);
            this.toggle();
        } else if (this.mc.player != null && this.mc.world != null) {
            if (this.getWorldStore().sourceZones(this.dimension()).isEmpty()) {
                this.error("No sorting area in this dimension. Run '.sorter area' and click two corners around the stash, then start again.", new Object[0]);
                this.toggle();
            } else {
                ChestTrackerDataManager.onModuleActivate();
                this.holdsChestData = true;
                this.resetRun();
                this.nav().setSafePathing((Boolean)this.safePathing.get());
                this.startTime = System.currentTimeMillis();
                this.state = StashSorter.SortState.PLAN;
            }
        } else {
            this.error("Not in a world.", new Object[0]);
            this.toggle();
        }
    }

    public void onDeactivate() {
        this.session.finish();
        if (this.nav != null) {
            this.nav.stop();
            this.nav.restorePathing();
        }

        if (this.holdsChestData) {
            ChestTrackerDataManager.onModuleDeactivate();
        }

        this.holdsChestData = false;
        if (this.worldStore != null && this.worldStore.isDirty()) {
            this.worldStore.save();
        }

        this.state = StashSorter.SortState.IDLE;
        this.lastState = StashSorter.SortState.IDLE;
    }

    private void resetRun() {
        this.timer = 0;
        this.stateTicks = 0;
        this.openRetries = 0;
        this.menuSettled = false;
        this.settleTicks = 0;
        this.alignTicks = 0;
        this.jobs = new ArrayList<>();
        this.jobIdx = 0;
        this.currentJob = null;
        this.sigTargets = Map.of();
        this.keyCollapse = Map.of();
        this.currentRouteKey = null;
        this.currentDest = null;
        this.depositLastCount = -1;
        this.deadRoutes.clear();
        this.overflowChests.clear();
        this.overflowRoutes.clear();
        this.knownFree.clear();
        this.markedFull.clear();
        this.keepSlots.clear();
        this.keepSlotsCaptured = false;
        this.strayCargo.clear();
        this.emptyClaims.clear();
        this.spareEmpties.clear();
        this.unknownCacheTime = 0L;
        this.chestsSwept = 0;
        this.stacksMoved = 0;
        this.shulkersMoved = 0;
        this.pass = 1;
        this.movedAtPassStart = 0;
        this.pauseReason = null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (this.isActive()) {
            this.toggle();
        }

        if (this.worldStore != null && this.worldStore.isDirty()) {
            this.worldStore.save();
        }

        ChestTrackerDataManager.saveData();
        this.cancelSelection();
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null && this.mc.interactionManager != null) {
            ChestTrackerDataManager.tickAutosave();
            if (this.session.active()) {
                this.releaseMovement();
                if (this.session.failure() != null) {
                    String failure = this.session.failure();
                    if (!this.session.abandon()) {
                        this.warning(failure, new Object[0]);
                        this.toggle();
                        return;
                    }

                    this.dbg(failure);
                }

                if (this.session.closing()) {
                    return;
                }
            }

            if (this.mc.player.isDead()) {
                this.warning("Player died \u2014 stopping.", new Object[0]);
                this.toggle();
            } else if (!BepSettings.pauseOnLag() || !(TickRate.INSTANCE.getTimeSinceLastTick() > 2.0F)) {
                if (this.state != this.lastState) {
                    this.lastState = this.state;
                    this.stateTicks = 0;
                    this.settleTicks = 0;
                    this.alignTicks = 0;
                    this.dbg("State: " + this.state);
                } else {
                    this.stateTicks++;
                }

                if ((Boolean)this.pauseOnStrangers.get()
                    && this.state != StashSorter.SortState.PAUSED
                    && this.state != StashSorter.SortState.IDLE
                    && this.strangerNearby()) {
                    this.enterPause(StashSorter.PauseReason.STRANGER, "Non-friend player in range");
                } else if (this.state != StashSorter.SortState.PAUSED) {
                    if (!this.keepSlots.isEmpty()) {
                        this.keepSlots.removeIf(i -> this.mc.player.getInventory().getStack(i).isEmpty());
                    }

                    this.strayCargo.removeIf(i -> this.mc.player.getInventory().getStack(i).isEmpty());
                    if (this.timer > 0) {
                        this.timer--;
                    } else {
                        switch (this.state) {
                            case IDLE:
                            case PAUSED:
                            default:
                                break;
                            case PLAN:
                                this.handlePlan();
                                break;
                            case SELECT_JOB:
                                this.handleSelectJob();
                                break;
                            case NAV_SOURCE:
                                this.handleNavSource();
                                break;
                            case OPEN_SOURCE:
                                this.handleOpenSource();
                                break;
                            case VERIFY_SOURCE:
                                this.handleVerifySource();
                                break;
                            case WITHDRAW:
                                this.handleWithdraw();
                                break;
                            case CLOSE_SOURCE:
                                this.handleCloseSource();
                                break;
                            case SELECT_DEST:
                                this.handleSelectDest();
                                break;
                            case NAV_DEST:
                                this.handleNavDest();
                                break;
                            case OPEN_DEST:
                                this.handleOpenDest();
                                break;
                            case VERIFY_DEST:
                                this.handleVerifyDest();
                                break;
                            case DEPOSIT:
                                this.handleDeposit();
                                break;
                            case CLOSE_DEST:
                                this.handleCloseDest();
                                break;
                            case DONE:
                                this.handleDone();
                        }
                    }
                } else {
                    if (this.pauseReason == StashSorter.PauseReason.STRANGER && (!(Boolean)this.pauseOnStrangers.get() || !this.strangerNearby())) {
                        this.info("Stranger gone \u2014 resuming.", new Object[0]);
                        this.resumeSorting();
                    }
                }
            }
        }
    }

    private void handlePlan() {
        String dim = this.dimension();
        this.markedFull.clear();
        this.deadRoutes.clear();
        this.overflowChests.clear();
        this.overflowRoutes.clear();
        if (!this.keepSlotsCaptured) {
            this.keepSlotsCaptured = true;
            if (!(Boolean)this.depositInventoryFirst.get()) {
                for (int i = (Integer)this.reservedHotbarSlots.get(); i < 36; i++) {
                    if (!this.mc.player.getInventory().getStack(i).isEmpty()) {
                        this.keepSlots.add(i);
                    }
                }
            }
        }

        Map<String, List<BlockPos>> pins = this.buildPinMap(dim);
        List<SortPlanner.ContainerSnapshot> snapshots = this.buildSnapshots(dim, pins.keySet());
        if (snapshots.isEmpty()) {
            this.warning(
                "No indexed chests inside the sorting area. Turn ChestTracker on and open the stash's chests once, or re-select the area with '.sorter area'.",
                new Object[0]
            );
            this.toggle();
        } else {
            BlockPos origin = this.mc.player.getBlockPos();
            List<BlockPos> unknown = this.unknownContainers();
            this.knownFree.clear();

            for (SortPlanner.ContainerSnapshot c : snapshots) {
                this.knownFree.put(c.pos(), Math.max(0, c.estSlots() - c.usedSlots()));
            }

            for (BlockPos p : unknown) {
                this.knownFree.put(p, this.slotCountOf(p, this.containerTypeAt(p), 0));
            }

            SortPlanner.Plan plan = SortPlanner.planConsolidation(
                this.withProbeSnapshots(snapshots, unknown), 1, origin, this::maxStackOfSig, pins, (Integer)this.minItemsForOwnChest.get(), unknown
            );

            for (String w : plan.warnings()) {
                this.warning(w, new Object[0]);
            }

            this.jobs = new ArrayList<>(plan.jobs());
            if ((Boolean)this.verifyEveryChest.get() && this.pass == 1) {
                this.jobs = new ArrayList<>();
                List<SortPlanner.ContainerSnapshot> ordered = new ArrayList<>(snapshots);
                ordered.sort(
                    Comparator.<SortPlanner.ContainerSnapshot>comparingDouble(cx -> origin.getSquaredDistance(cx.pos()))
                        .thenComparing(SortPlanner.ContainerSnapshot::pos)
                );

                for (SortPlanner.ContainerSnapshot c : ordered) {
                    if (c.usedSlots() > 0) {
                        this.jobs.add(new SortPlanner.SweepJob(c.pos(), null));
                    }
                }
            }

            this.jobIdx = 0;
            this.sigTargets = new LinkedHashMap<>();

            for (Entry<String, List<BlockPos>> e : plan.sigTargets().entrySet()) {
                this.sigTargets.put(e.getKey(), new ArrayList<>(e.getValue()));
            }

            this.emptyClaims.clear();
            this.emptyClaims.addAll(plan.claimedEmpties());
            this.spareEmpties.clear();
            Set<BlockPos> pinnedPos = new HashSet<>();

            for (List<BlockPos> ps : pins.values()) {
                pinnedPos.addAll(ps);
            }

            int emptyIndexed = 0;

            for (SortPlanner.ContainerSnapshot cx : snapshots) {
                if (cx.usedSlots() == 0 && !pinnedPos.contains(cx.pos())) {
                    emptyIndexed++;
                    if (!plan.claimedEmpties().contains(cx.pos())) {
                        this.spareEmpties.add(cx.pos());
                    }
                }
            }

            this.spareEmpties.sort(Comparator.<BlockPos>comparingDouble(origin::getSquaredDistance).thenComparing(p -> p));
            this.info(
                "Plan ready%s: %s chest(s) in the area (%s empty%s), %s to sweep%s.",
                new Object[]{
                    this.pass > 1 ? Lang.f(" (pass %s)", this.pass) : "",
                    snapshots.size(),
                    emptyIndexed,
                    unknown.isEmpty() ? "" : Lang.f(", %s unindexed", unknown.size()),
                    this.jobs.size(),
                    plan.claimedEmpties().isEmpty() ? "" : Lang.f(", %s claimed for new homes", plan.claimedEmpties().size())
                }
            );
            this.state = this.depositInventoryFirst.get() ? StashSorter.SortState.SELECT_DEST : StashSorter.SortState.SELECT_JOB;
        }
    }

    private void handleSelectJob() {
        if (!this.cargoScan().isEmpty()) {
            this.state = StashSorter.SortState.SELECT_DEST;
        } else if (this.jobIdx >= this.jobs.size()) {
            this.state = StashSorter.SortState.DONE;
        } else {
            this.currentJob = this.jobs.get(this.jobIdx);
            this.openRetries = 0;
            this.state = StashSorter.SortState.NAV_SOURCE;
            this.timer = (Integer)this.moveDelay.get();
        }
    }

    private void handleNavSource() {
        if (this.containerGone(this.currentJob.pos())) {
            this.skipJob("container is gone");
        } else {
            switch (this.nav().travelTo(this.currentJob.pos())) {
                case ARRIVED:
                    this.state = StashSorter.SortState.OPEN_SOURCE;
                    this.timer = (Integer)this.moveDelay.get();
                    break;
                case UNREACHABLE:
                    this.skipJob(this.nav().failure());
                    break;
                case TRAVELLING:
                    this.dbgGoal(this.currentJob.pos());
                    if (this.timedOut(BepSettings.navTimeout())) {
                        this.skipJob("couldn't reach it in time");
                    }
            }
        }
    }

    private void handleOpenSource() {
        switch (this.stepOpen(this.currentJob.pos())) {
            case WAITING:
                if (this.timedOut(40)) {
                    this.reapproachSource("couldn't stand still and line up on it");
                }
                break;
            case CLICKED:
                this.menuSettled = false;
                this.state = StashSorter.SortState.VERIFY_SOURCE;
                this.timer = (Integer)this.openDelay.get();
                break;
            case NO_ANGLE:
                this.reapproachSource("couldn't get a clear click on it");
        }
    }

    private void reapproachSource(String reason) {
        if (++this.openRetries >= 3) {
            this.skipJob(reason);
        } else {
            this.state = StashSorter.SortState.NAV_SOURCE;
        }
    }

    private void handleVerifySource() {
        GenericContainerScreenHandler menu = this.openGenericContainerScreenHandler();
        if (menu == null) {
            if (this.wrongMenuOpen()) {
                if (this.closeOpenContainer()) {
                    this.skipJob("opened something that isn't a chest");
                }
            } else {
                if (this.timedOut(40)) {
                    this.retryOpenOrSkip(StashSorter.SortState.OPEN_SOURCE);
                }
            }
        } else if (!this.menuSettled) {
            this.menuSettled = true;
            this.timer = BepSettings.containerContentsDelay();
        } else {
            this.openRetries = 0;
            List<Integer> slots = this.computeWithdrawSlots(menu);
            if (slots.isEmpty()) {
                this.reindexOpenContainer(this.currentJob.pos());
                this.noteIfEmptied(menu, this.currentJob.pos());
                this.jobIdx++;
                this.chestsSwept++;
                this.state = StashSorter.SortState.CLOSE_SOURCE;
            } else {
                this.state = StashSorter.SortState.WITHDRAW;
            }
        }
    }

    private void handleWithdraw() {
        if (this.timedOut(this.stuckTimeout())) {
            this.skipJob("stuck withdrawing (no progress)");
        } else {
            GenericContainerScreenHandler menu = this.openGenericContainerScreenHandler();
            if (menu == null) {
                if (++this.openRetries >= 3) {
                    this.skipJob("container keeps closing mid-withdraw");
                } else {
                    this.warning("Container closed mid-withdraw \u2014 reopening (%s/%s).", new Object[]{this.openRetries, 3});
                    this.state = StashSorter.SortState.OPEN_SOURCE;
                    this.timer = BepSettings.containerCloseDelay();
                }
            } else {
                int free = this.ferryFreeSlots();
                List<Integer> slots = this.computeWithdrawSlots(menu);
                if (!slots.isEmpty() && free > 0) {
                    int clicks = 0;
                    int max = Math.min(BepSettings.containerTransferSpeed(), free);
                    Set<Integer> cargo = new HashSet<>(this.cargoSlots());
                    Set<String> leftBehind = new LinkedHashSet<>();

                    for (int slotId : slots) {
                        if (clicks >= max) {
                            break;
                        }

                        ItemStack moving = menu.getSlot(slotId).getStack();
                        boolean shulker = ContainerGeometry.isShulkerItem(moving);
                        int before = moving.getCount();
                        int swapTo = -1;
                        if (this.mergesOutsideCargo(moving, cargo)) {
                            swapTo = this.emptyCargoHotbarSlot(cargo);
                            if (swapTo < 0) {
                                leftBehind.add(moving.getName().getString());
                                continue;
                            }

                            if (clicks > 0) {
                                break;
                            }
                        }

                        List<Integer> emptyOutside = new ArrayList<>();

                        for (int i = 0; i < 36; i++) {
                            if (!cargo.contains(i) && this.mc.player.getInventory().getStack(i).isEmpty()) {
                                emptyOutside.add(i);
                            }
                        }

                        boolean sent = swapTo >= 0
                            ? this.session.click(slotId, swapTo, SlotActionType.SWAP)
                            : (clicks == 0 ? this.session.click(slotId, 0, SlotActionType.QUICK_MOVE) : this.session.burstClick(slotId));
                        if (!sent) {
                            return;
                        }

                        if (menu.getSlot(slotId).getStack().getCount() >= before) {
                            this.skipJob("withdrawal made no progress");
                            return;
                        }

                        for (int ix : emptyOutside) {
                            if (!this.mc.player.getInventory().getStack(ix).isEmpty() && this.strayCargo.add(ix)) {
                                cargo.add(ix);
                            }
                        }

                        this.stateTicks = 0;
                        if (shulker) {
                            this.shulkersMoved++;
                        } else {
                            this.stacksMoved++;
                        }

                        clicks++;
                    }

                    if (clicks == 0) {
                        if (this.cargoScan().isEmpty()) {
                            if (!leftBehind.isEmpty()) {
                                this.warning(
                                    "Left %s in %s: no empty cargo hotbar slot to take them without topping up kept or reserved stacks.",
                                    new Object[]{String.join(", ", leftBehind), this.currentJob.pos().toShortString()}
                                );
                            }

                            this.jobIdx++;
                            this.chestsSwept++;
                        }

                        this.reindexOpenContainer(this.currentJob.pos());
                        this.state = StashSorter.SortState.CLOSE_SOURCE;
                    }
                } else {
                    if (slots.isEmpty()) {
                        this.jobIdx++;
                        this.chestsSwept++;
                        this.noteIfEmptied(menu, this.currentJob.pos());
                    } else if (free <= 0 && this.cargoScan().isEmpty()) {
                        this.enterPause(
                            StashSorter.PauseReason.INVENTORY_FULL,
                            "No free slots to carry anything in \u2014 items the sorter won't move fill your inventory. Empty some slots, or lower reserved-hotbar-slots / turn on deposit-inventory-first"
                        );
                        return;
                    }

                    this.reindexOpenContainer(this.currentJob.pos());
                    this.state = StashSorter.SortState.CLOSE_SOURCE;
                }
            }
        }
    }

    private boolean mergesOutsideCargo(ItemStack moving, Set<Integer> cargo) {
        if (!moving.isStackable()) {
            return false;
        } else {
            int remaining = moving.getCount();

            for (int n = 0; n < 36 && remaining > 0; n++) {
                int i = n < 9 ? 8 - n : 44 - n;
                ItemStack held = this.mc.player.getInventory().getStack(i);
                if (!held.isEmpty() && ItemStack.areItemsAndComponentsEqual(held, moving)) {
                    int take = Math.min(remaining, held.getMaxCount() - held.getCount());
                    if (take > 0) {
                        if (!cargo.contains(i)) {
                            return true;
                        }

                        remaining -= take;
                    }
                }
            }

            return false;
        }
    }

    private int emptyCargoHotbarSlot(Set<Integer> cargo) {
        for (int i = 0; i < 9; i++) {
            if (cargo.contains(i) && this.mc.player.getInventory().getStack(i).isEmpty()) {
                return i;
            }
        }

        return -1;
    }

    private void noteIfEmptied(GenericContainerScreenHandler menu, BlockPos pos) {
        int containerSlots = menu.getRows() * 9;

        for (int i = 0; i < containerSlots; i++) {
            if (!menu.getSlot(i).getStack().isEmpty()) {
                return;
            }
        }

        this.knownFree.put(pos, containerSlots);
        if (!this.markedFull.contains(pos) && !this.emptyClaims.contains(pos) && !this.spareEmpties.contains(pos)) {
            for (List<BlockPos> targets : this.sigTargets.values()) {
                if (targets.contains(pos)) {
                    return;
                }
            }

            this.spareEmpties.add(pos);
            this.dbg("Freed " + pos.toShortString() + " \u2014 available as a home.");
        }
    }

    private void handleCloseSource() {
        if (this.closeOpenContainer()) {
            this.timer = BepSettings.containerCloseDelay();
            this.state = this.cargoScan().isEmpty() ? StashSorter.SortState.SELECT_JOB : StashSorter.SortState.SELECT_DEST;
        }
    }

    private void handleSelectDest() {
        Map<String, List<Integer>> cargo = this.cargoScan();
        if (cargo.isEmpty()) {
            this.state = StashSorter.SortState.SELECT_JOB;
            this.timer = (Integer)this.moveDelay.get();
        } else {
            BlockPos me = this.mc.player.getBlockPos();
            String bestKey = null;
            BlockPos bestDest = null;
            double bestDist = Double.MAX_VALUE;

            for (String key : cargo.keySet()) {
                BlockPos d = this.destFor(key);
                if (d != null) {
                    double dist = me.getSquaredDistance(d);
                    if (dist < bestDist) {
                        bestDist = dist;
                        bestDest = d;
                        bestKey = key;
                    }
                }
            }

            this.currentRouteKey = bestKey != null ? bestKey : cargo.keySet().iterator().next();
            this.currentDest = bestDest != null ? bestDest : this.huntEmptyChest(this.currentRouteKey);
            if (this.currentDest == null) {
                String overflow = SortGroupKey.overflowKey(this.currentRouteKey);
                if (!overflow.equals(this.currentRouteKey)) {
                    this.overflowRoutes.put(this.currentRouteKey, overflow);
                    this.currentRouteKey = overflow;
                    this.currentDest = this.destFor(overflow);
                    if (this.currentDest == null) {
                        this.currentDest = this.huntEmptyChest(overflow);
                    }
                }

                if (this.currentDest == null) {
                    this.currentDest = this.assignOverflowChest(this.currentRouteKey);
                }
            }

            if (this.currentDest == null) {
                this.deadRoutes.add(this.currentRouteKey);
                this.warning(
                    "No chest in the area has room for '%s' \u2014 every empty one is claimed and nothing else has a free slot, so its items stay in your inventory. Widen the area over the empty chests, or add more.",
                    new Object[]{Lang.tr(SortGroupKey.friendlyName(this.currentRouteKey))}
                );
                this.state = StashSorter.SortState.SELECT_DEST;
            } else {
                this.openRetries = 0;
                this.depositLastCount = -1;
                this.state = StashSorter.SortState.NAV_DEST;
            }
        }
    }

    private void handleNavDest() {
        if (this.containerGone(this.currentDest)) {
            this.skipDest("it is gone");
        } else {
            switch (this.nav().travelTo(this.currentDest)) {
                case ARRIVED:
                    this.state = StashSorter.SortState.OPEN_DEST;
                    this.timer = (Integer)this.moveDelay.get();
                    break;
                case UNREACHABLE:
                    this.skipDest(this.nav().failure());
                    break;
                case TRAVELLING:
                    this.dbgGoal(this.currentDest);
                    if (this.timedOut(BepSettings.navTimeout())) {
                        this.skipDest("couldn't reach it in time");
                    }
            }
        }
    }

    private void handleOpenDest() {
        switch (this.stepOpen(this.currentDest)) {
            case WAITING:
                if (this.timedOut(40)) {
                    this.reapproachDest("couldn't stand still and line up on it");
                }
                break;
            case CLICKED:
                this.menuSettled = false;
                this.state = StashSorter.SortState.VERIFY_DEST;
                this.timer = (Integer)this.openDelay.get();
                break;
            case NO_ANGLE:
                this.reapproachDest("couldn't get a clear click on it");
        }
    }

    private void reapproachDest(String reason) {
        if (++this.openRetries >= 3) {
            this.skipDest(reason);
        } else {
            this.state = StashSorter.SortState.NAV_DEST;
        }
    }

    private void handleVerifyDest() {
        GenericContainerScreenHandler menu = this.openGenericContainerScreenHandler();
        if (menu == null) {
            if (this.wrongMenuOpen()) {
                if (this.closeOpenContainer()) {
                    this.markFull(this.currentDest);
                    this.warning("Destination isn't a chest \u2014 trying the next one.", new Object[0]);
                    this.state = StashSorter.SortState.SELECT_DEST;
                }
            } else {
                if (this.timedOut(40)) {
                    if (this.openRetries + 1 >= 3) {
                        if (!this.closeOpenContainer()) {
                            return;
                        }

                        this.markFull(this.currentDest);
                        this.warning("Destination %s won't open \u2014 trying the next one.", new Object[]{this.currentDest.toShortString()});
                        this.state = StashSorter.SortState.SELECT_DEST;
                    } else {
                        if (!this.closeOpenContainer()) {
                            return;
                        }

                        this.openRetries++;
                        this.state = StashSorter.SortState.OPEN_DEST;
                        this.timer = BepSettings.containerCloseDelay();
                    }
                }
            }
        } else if (!this.menuSettled) {
            this.menuSettled = true;
            this.timer = BepSettings.containerContentsDelay();
        } else {
            this.openRetries = 0;
            int containerSlots = menu.getRows() * 9;
            int empty = freeSlotsIn(menu);
            this.knownFree.put(this.currentDest, empty);
            if (this.emptyClaims.contains(this.currentDest)) {
                for (int i = 0; i < containerSlots; i++) {
                    ItemStack s = menu.getSlot(i).getStack();
                    if (!s.isEmpty() && !this.matchesRoute(SortGroupKey.of(s), this.currentRouteKey)) {
                        this.reindexOpenContainer(this.currentDest);

                        for (List<BlockPos> ts : this.sigTargets.values()) {
                            ts.remove(this.currentDest);
                        }

                        if (empty == 0) {
                            this.markFull(this.currentDest);
                        }

                        this.info("Chest at %s isn't empty \u2014 indexed it, trying the next one.", new Object[]{this.currentDest.toShortString()});
                        this.state = StashSorter.SortState.CLOSE_DEST;
                        return;
                    }
                }

                List<BlockPos> targets = this.sigTargets.get(this.currentRouteKey);
                if (targets != null && !targets.contains(this.currentDest)) {
                    targets.add(this.currentDest);
                }
            }

            if (empty == 0) {
                this.markFull(this.currentDest);
                this.reindexOpenContainer(this.currentDest);
                this.state = StashSorter.SortState.CLOSE_DEST;
            } else {
                this.depositLastCount = -1;
                this.state = StashSorter.SortState.DEPOSIT;
            }
        }
    }

    private void handleDeposit() {
        if (this.timedOut(this.stuckTimeout())) {
            this.markFull(this.currentDest);
            this.warning("Stuck depositing into %s \u2014 trying the next chest.", new Object[]{this.currentDest.toShortString()});
            this.state = StashSorter.SortState.CLOSE_DEST;
        } else {
            GenericContainerScreenHandler menu = this.openGenericContainerScreenHandler();
            if (menu == null) {
                if (++this.openRetries >= 3) {
                    this.markFull(this.currentDest);
                    this.warning("Destination keeps closing mid-deposit \u2014 trying the next chest.", new Object[0]);
                    this.state = StashSorter.SortState.SELECT_DEST;
                } else {
                    this.warning("Container closed mid-deposit \u2014 reopening (%s/%s).", new Object[]{this.openRetries, 3});
                    this.state = StashSorter.SortState.OPEN_DEST;
                    this.timer = BepSettings.containerCloseDelay();
                }
            } else {
                List<Integer> slots = this.depositSlots();
                if (slots.isEmpty()) {
                    this.reindexOpenContainer(this.currentDest);
                    this.state = StashSorter.SortState.CLOSE_DEST;
                } else {
                    int count = 0;

                    for (int i : slots) {
                        count += this.mc.player.getInventory().getStack(i).getCount();
                    }

                    if (count == this.depositLastCount) {
                        this.markFull(this.currentDest);
                        this.reindexOpenContainer(this.currentDest);
                        this.state = StashSorter.SortState.CLOSE_DEST;
                    } else {
                        int clicks = 0;

                        for (int invSlot : slots) {
                            if (clicks >= BepSettings.containerTransferSpeed()) {
                                break;
                            }

                            int slotId = invIndexToMenuId(menu, invSlot);
                            boolean sent = clicks == 0 ? this.session.click(slotId, 0, SlotActionType.QUICK_MOVE) : this.session.burstClick(slotId);
                            if (!sent) {
                                return;
                            }

                            this.depositLastCount = count;
                            this.stateTicks = 0;
                            clicks++;
                        }
                    }
                }
            }
        }
    }

    private void handleCloseDest() {
        if (this.closeOpenContainer()) {
            this.timer = BepSettings.containerCloseDelay();
            this.state = StashSorter.SortState.SELECT_DEST;
        }
    }

    private void handleDone() {
        int moved = this.stacksMoved + this.shulkersMoved;
        if (this.pass < 4 && moved > this.movedAtPassStart) {
            this.movedAtPassStart = moved;
            this.pass++;
            this.info("Pass %s: re-checking what the sweep re-indexed.", new Object[]{this.pass});
            this.state = StashSorter.SortState.PLAN;
        } else {
            long seconds = Math.max(1L, (System.currentTimeMillis() - this.startTime) / 1000L);
            this.info(
                "Sorting done: %d chest(s) swept, %d stack(s) + %d shulker(s) moved in %d:%02d%s.",
                new Object[]{
                    this.chestsSwept,
                    this.stacksMoved,
                    this.shulkersMoved,
                    seconds / 60L,
                    seconds % 60L,
                    this.pass > 1 ? Lang.f(" (%s passes)", this.pass) : ""
                }
            );

            for (int i : this.cargoSlots()) {
                ItemStack s = this.mc.player.getInventory().getStack(i);
                if (!s.isEmpty()) {
                    String key = this.routeKeyOf(s, true);
                    if (key != null && this.deadRoutes.contains(key)) {
                        this.warning("Some cargo had no destination and is still in your inventory.", new Object[0]);
                        break;
                    }
                }
            }

            this.toggle();
        }
    }

    private void skipJob(String reason) {
        if (this.closeOpenContainer()) {
            this.nav().stop();
            this.warning("Skipping %s: %s.", new Object[]{this.currentJob.pos().toShortString(), Lang.tr(reason)});
            this.jobIdx++;
            this.state = StashSorter.SortState.SELECT_JOB;
            this.timer = (Integer)this.moveDelay.get();
        }
    }

    private void skipDest(String reason) {
        if (this.closeOpenContainer()) {
            this.nav().stop();
            this.markFull(this.currentDest);
            this.warning("Destination %s: %s \u2014 trying the next one.", new Object[]{this.currentDest.toShortString(), Lang.tr(reason)});
            this.state = StashSorter.SortState.SELECT_DEST;
        }
    }

    private void retryOpenOrSkip(StashSorter.SortState openState) {
        if (this.openRetries + 1 >= 3) {
            this.skipJob(Lang.f("didn't open after %s attempts", 3));
        } else if (this.closeOpenContainer()) {
            this.openRetries++;
            this.state = openState;
            this.timer = BepSettings.containerCloseDelay();
        }
    }

    private void enterPause(StashSorter.PauseReason reason, String message) {
        if (this.closeOpenContainer()) {
            this.nav().stop();
            this.pauseReason = reason;
            this.state = StashSorter.SortState.PAUSED;
            this.warning("%s \u2014 paused. '.sorter resume' to continue.", new Object[]{Lang.tr(message)});
        }
    }

    private List<Integer> computeWithdrawSlots(GenericContainerScreenHandler menu) {
        int containerSlots = menu.getRows() * 9;
        List<Integer> out = new ArrayList<>();

        for (int i = 0; i < containerSlots; i++) {
            ItemStack s = menu.getSlot(i).getStack();
            if (!s.isEmpty()) {
                String key = this.routeKeyOf(s, false);
                if (key != null && !this.deadRoutes.contains(key)) {
                    List<BlockPos> targets = this.sigTargets.get(key);
                    if (targets != null
                        && !targets.contains(this.currentJob.pos())
                        && (this.destFor(key) != null || !this.currentJob.pos().equals(this.overflowChests.get(SortGroupKey.overflowKey(key))))) {
                        out.add(i);
                    }
                }
            }
        }

        return out;
    }

    private Map<String, List<Integer>> cargoScan() {
        Map<String, List<Integer>> out = new TreeMap<>();
        if (this.mc.player == null) {
            return out;
        } else {
            for (int i : this.cargoSlots()) {
                ItemStack s = this.mc.player.getInventory().getStack(i);
                if (!s.isEmpty()) {
                    String key = this.routeKeyOf(s, true);
                    if (key != null && !this.deadRoutes.contains(key)) {
                        out.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
                    }
                }
            }

            return out;
        }
    }

    @Nullable
    private String routeKeyOf(ItemStack s, boolean allowOverflow) {
        boolean shulker = ContainerGeometry.isShulkerItem(s);
        if (shulker && !(Boolean)this.moveShulkers.get()) {
            return null;
        } else if (!shulker && this.looseItems.get() == StashSorter.LooseItems.IGNORE) {
            return null;
        } else {
            String key = SortGroupKey.of(s);
            if (this.sigTargets.containsKey(key)) {
                return allowOverflow ? this.overflowRoutes.getOrDefault(key, key) : key;
            } else {
                String fallback = this.groupOf(key);
                if (!fallback.equals(key) && this.sigTargets.containsKey(fallback)) {
                    return allowOverflow ? this.overflowRoutes.getOrDefault(fallback, fallback) : fallback;
                } else {
                    return allowOverflow ? SortGroupKey.overflowKey(key) : null;
                }
            }
        }
    }

    private String groupOf(String key) {
        String mapped = this.keyCollapse.get(key);
        if (mapped != null) {
            return mapped;
        } else {
            return this.looseItems.get() == StashSorter.LooseItems.MIXED_CHEST && !key.isEmpty() && !SortGroupKey.isShulkerGroup(key)
                ? "mixed#items"
                : SortGroupKey.fallbackKey(key);
        }
    }

    private boolean matchesRoute(String key, String routeKey) {
        if (key.equals(routeKey)) {
            return true;
        } else if ("shulker#overflow".equals(routeKey)) {
            return SortGroupKey.isShulkerGroup(key);
        } else {
            return !"mixed#items".equals(routeKey) && !"mixed#overflow".equals(routeKey)
                ? routeKey.equals(this.groupOf(key))
                : !key.isEmpty() && !SortGroupKey.isShulkerGroup(key);
        }
    }

    private List<Integer> cargoSlots() {
        List<Integer> out = new ArrayList<>(36);

        for (int i = 0; i < 36; i++) {
            if (this.strayCargo.contains(i) || i >= (Integer)this.reservedHotbarSlots.get() && !this.keepSlots.contains(i)) {
                out.add(i);
            }
        }

        return out;
    }

    private int ferryFreeSlots() {
        int free = 0;

        for (int i : this.cargoSlots()) {
            if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                free++;
            }
        }

        return free;
    }

    private List<Integer> depositSlots() {
        List<Integer> out = new ArrayList<>();

        for (Entry<String, List<Integer>> e : this.cargoScan().entrySet()) {
            List<BlockPos> targets = this.sigTargets.get(e.getKey());
            if (e.getKey().equals(this.currentRouteKey) || targets != null && targets.contains(this.currentDest)) {
                out.addAll(e.getValue());
            }
        }

        return out;
    }

    private static int freeSlotsIn(GenericContainerScreenHandler menu) {
        int free = 0;
        int containerSlots = menu.getRows() * 9;

        for (int i = 0; i < containerSlots; i++) {
            if (menu.getSlot(i).getStack().isEmpty()) {
                free++;
            }
        }

        return free;
    }

    private void markFull(BlockPos pos) {
        if (pos != null) {
            this.markedFull.add(pos);
            BlockPos other = ContainerGeometry.otherHalf(this.mc.world, pos);
            if (other != null) {
                this.markedFull.add(other);
            }
        }
    }

    private void claimEmpty(BlockPos pos) {
        if (pos != null) {
            this.emptyClaims.add(pos);
            BlockPos other = ContainerGeometry.otherHalf(this.mc.world, pos);
            if (other != null) {
                this.emptyClaims.add(other);
            }
        }
    }

    @Nullable
    private BlockPos destFor(String routeKey) {
        List<BlockPos> targets = this.sigTargets.get(routeKey);
        if (targets == null) {
            return null;
        } else {
            for (BlockPos t : targets) {
                if (!this.markedFull.contains(t)) {
                    return t;
                }
            }

            return null;
        }
    }

    @Nullable
    private BlockPos huntEmptyChest(String routeKey) {
        for (BlockPos p : this.unknownContainers()) {
            if (!this.markedFull.contains(p) && !this.emptyClaims.contains(p)) {
                this.claimEmpty(p);
                this.info("Checking unindexed chest %s for '%s'.", new Object[]{p.toShortString(), Lang.tr(SortGroupKey.friendlyName(routeKey))});
                return p;
            }
        }

        for (BlockPos px : this.spareEmpties) {
            if (!this.markedFull.contains(px) && !this.emptyClaims.contains(px)) {
                this.claimEmpty(px);
                this.info("Claiming empty chest %s for '%s'.", new Object[]{px.toShortString(), Lang.tr(SortGroupKey.friendlyName(routeKey))});
                return px;
            }
        }

        return null;
    }

    @Nullable
    private BlockPos assignOverflowChest(String overflowKey) {
        BlockPos existing = this.overflowChests.get(overflowKey);
        if (existing != null && !this.markedFull.contains(existing)) {
            return existing;
        } else {
            Set<BlockPos> owned = new HashSet<>();

            for (List<BlockPos> ts : this.sigTargets.values()) {
                owned.addAll(ts);
            }

            Set<BlockPos> queued = new HashSet<>();

            for (int i = this.jobIdx; i < this.jobs.size(); i++) {
                queued.add(this.jobs.get(i).pos());
            }

            Set<BlockPos> pinned = new HashSet<>();

            for (ChestPin pin : this.getWorldStore().pinsFor(this.dimension())) {
                pinned.add(ContainerGeometry.canonical(this.mc.world, pin.pos()));
            }

            BlockPos best = this.pickOverflowChest(owned, queued, pinned, true);
            if (best == null) {
                best = this.pickOverflowChest(owned, queued, pinned, false);
            }

            if (best == null) {
                return null;
            } else {
                this.overflowChests.put(overflowKey, best);
                this.sigTargets.computeIfAbsent(overflowKey, k -> new ArrayList<>()).add(best);
                this.info(
                    "Using %s as the %s chest \u2014 nothing else in the area has a home for what is in your inventory.",
                    new Object[]{best.toShortString(), Lang.tr(SortGroupKey.friendlyName(overflowKey))}
                );
                return best;
            }
        }
    }

    @Nullable
    private BlockPos pickOverflowChest(Set<BlockPos> owned, Set<BlockPos> queued, Set<BlockPos> pinned, boolean skipOwned) {
        BlockPos me = this.mc.player.getBlockPos();
        BlockPos best = null;
        int bestFree = 0;
        double bestDist = Double.MAX_VALUE;

        for (Entry<BlockPos, Integer> e : this.knownFree.entrySet()) {
            BlockPos pos = e.getKey();
            int free = e.getValue();
            if (free > 0
                && !this.markedFull.contains(pos)
                && !pinned.contains(pos)
                && !queued.contains(pos)
                && !this.emptyClaims.contains(pos)
                && (!skipOwned || !owned.contains(pos))) {
                double dist = me.getSquaredDistance(pos);
                if (free > bestFree || free == bestFree && (dist < bestDist || dist == bestDist && pos.compareTo(best) < 0)) {
                    best = pos;
                    bestFree = free;
                    bestDist = dist;
                }
            }
        }

        return best;
    }

    private List<BlockPos> unknownContainers() {
        long now = System.currentTimeMillis();
        String dim = this.dimension();
        if (now - this.unknownCacheTime < 5000L && dim.equals(this.unknownCacheDim)) {
            return this.unknownCache;
        } else {
            this.unknownCacheTime = now;
            this.unknownCacheDim = dim;
            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            List<SortZone> areas = this.getWorldStore().sourceZones(dim);
            if (areas.isEmpty()) {
                this.unknownCache = List.of();
                return this.unknownCache;
            } else {
                BlockPos me = this.mc.player.getBlockPos();
                Set<BlockPos> seen = new HashSet<>();
                List<BlockPos> out = new ArrayList<>();
                BlockEntityIterator it = new BlockEntityIterator();

                while (it.hasNext()) {
                    BlockEntity be = it.next();
                    if (ContainerGeometry.isContainerBlock(be.getCachedState())) {
                        BlockPos raw = be.getPos();
                        BlockPos canonical = ContainerGeometry.canonical(this.mc.world, raw);
                        if (seen.add(canonical) && this.inArea(areas, raw, canonical)) {
                            if (data != null) {
                                if (data.getContainer(canonical, dim) != null) {
                                    continue;
                                }

                                BlockPos other = ContainerGeometry.otherHalf(this.mc.world, canonical);
                                if (other != null && data.getContainer(other, dim) != null) {
                                    continue;
                                }
                            }

                            out.add(canonical.toImmutable());
                        }
                    }
                }

                out.sort(Comparator.<BlockPos>comparingDouble(me::getSquaredDistance).thenComparing(p -> p));
                this.unknownCache = out;
                return out;
            }
        }
    }

    private int maxStackOfSig(String sig) {
        if (SortGroupKey.isShulkerKey(sig)) {
            return 1;
        } else if ("mixed#items".equals(sig)) {
            return 1;
        } else {
            int bar = sig.indexOf(124);
            String id = bar > 0 ? sig.substring(0, bar) : sig;
            Identifier ident = Identifier.tryParse(id);
            return ident != null && Registries.ITEM.containsId(ident)
                ? new ItemStack((ItemConvertible)Registries.ITEM.get(ident)).getMaxCount()
                : 64;
        }
    }

    private boolean inArea(List<SortZone> areas, BlockPos raw, BlockPos canonical) {
        if (!containsAny(areas, raw) && !containsAny(areas, canonical)) {
            BlockPos other = ContainerGeometry.otherHalf(this.mc.world, canonical);
            return other != null && containsAny(areas, other);
        } else {
            return true;
        }
    }

    private static boolean containsAny(List<SortZone> areas, BlockPos pos) {
        for (SortZone z : areas) {
            if (z.contains(pos)) {
                return true;
            }
        }

        return false;
    }

    private Map<String, List<BlockPos>> buildPinMap(String dim) {
        Map<String, List<BlockPos>> out = new LinkedHashMap<>();
        Set<BlockPos> seen = new HashSet<>();
        List<SortZone> areas = this.getWorldStore().sourceZones(dim);

        for (ChestPin p : this.getWorldStore().pinsFor(dim)) {
            BlockPos canonical = ContainerGeometry.canonical(this.mc.world, p.pos());
            if (this.inArea(areas, p.pos(), canonical) && seen.add(canonical)) {
                out.computeIfAbsent(p.groupKey, k -> new ArrayList<>()).add(canonical);
            }
        }

        return out;
    }

    private List<SortPlanner.ContainerSnapshot> buildSnapshots(String dim, Set<String> pinnedKeys) {
        ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
        if (data == null) {
            return List.of();
        } else {
            List<SortZone> areas = this.getWorldStore().sourceZones(dim);
            if (areas.isEmpty()) {
                return List.of();
            } else {
                Map<BlockPos, SortPlanner.ContainerSnapshot> byCanonical = new HashMap<>();
                Map<BlockPos, Long> newest = new HashMap<>();

                for (TrackedContainer tc : data.getAllContainers(dim)) {
                    String type = tc.getContainerType();
                    if ("chest".equals(type) || "copper_chest".equals(type) || "barrel".equals(type)) {
                        BlockPos raw = tc.getPosition();
                        BlockPos canonical = ContainerGeometry.canonical(this.mc.world, raw);
                        if (this.inArea(areas, raw, canonical)) {
                            Long prev = newest.get(canonical);
                            if (prev == null || prev < tc.getLastUpdated()) {
                                newest.put(canonical, tc.getLastUpdated());
                                Map<String, Integer> sigs = new HashMap<>();

                                for (Entry<String, Integer> e : tc.getTopLevelSignatureCounts().entrySet()) {
                                    boolean shulker = SortGroupKey.isShulkerGroup(e.getKey());
                                    if ((!shulker || (Boolean)this.moveShulkers.get()) && (shulker || this.looseItems.get() != StashSorter.LooseItems.IGNORE)) {
                                        sigs.merge(e.getKey(), e.getValue(), Integer::sum);
                                    }
                                }

                                int used = tc.getItemStacks().size();
                                if (used == 0 && !tc.getTopLevelSignatureCounts().isEmpty()) {
                                    used = 1;
                                }

                                byCanonical.put(
                                    canonical, new SortPlanner.ContainerSnapshot(canonical, type, this.slotCountOf(canonical, type, used), used, sigs)
                                );
                            }
                        }
                    }
                }

                Map<String, Integer> totals = new HashMap<>();

                for (SortPlanner.ContainerSnapshot c : byCanonical.values()) {
                    for (Entry<String, Integer> ex : c.sigCounts().entrySet()) {
                        totals.merge(ex.getKey(), ex.getValue(), Integer::sum);
                    }
                }

                Map<String, String> collapse = new HashMap<>();

                for (String key : totals.keySet()) {
                    collapse.put(key, this.collapseKey(key, totals, pinnedKeys));
                }

                this.keyCollapse = collapse;
                List<SortPlanner.ContainerSnapshot> out = new ArrayList<>(byCanonical.size());

                for (SortPlanner.ContainerSnapshot c : byCanonical.values()) {
                    Map<String, Integer> sigs = new HashMap<>();

                    for (Entry<String, Integer> ex : c.sigCounts().entrySet()) {
                        sigs.merge(collapse.get(ex.getKey()), this.groupAmount(ex.getKey(), collapse.get(ex.getKey()), ex.getValue()), Integer::sum);
                    }

                    out.add(new SortPlanner.ContainerSnapshot(c.pos(), c.type(), c.estSlots(), c.usedSlots(), sigs));
                }

                return out;
            }
        }
    }

    private int groupAmount(String key, String group, int count) {
        if (!"mixed#items".equals(group)) {
            return count;
        } else {
            int maxStack = Math.max(1, this.maxStackOfSig(key));
            return Math.max(1, (count + maxStack - 1) / maxStack);
        }
    }

    private String collapseKey(String key, Map<String, Integer> totals, Set<String> pinnedKeys) {
        if (pinnedKeys.contains(key)) {
            return key;
        } else if (SortGroupKey.isShulkerKey(key)) {
            if (!"shulker#empty".equals(key) && !"shulker#kits".equals(key) && !"shulker#misc".equals(key)) {
                return totals.getOrDefault(key, 0) < this.minShulkersForOwnChest.get() ? SortGroupKey.fallbackKey(key) : key;
            } else {
                return key;
            }
        } else if (SortGroupKey.isShulkerGroup(key)) {
            return key;
        } else {
            return this.looseItems.get() == StashSorter.LooseItems.MIXED_CHEST ? "mixed#items" : key;
        }
    }

    private List<SortPlanner.ContainerSnapshot> withProbeSnapshots(List<SortPlanner.ContainerSnapshot> indexed, List<BlockPos> unknown) {
        if (unknown.isEmpty()) {
            return indexed;
        } else {
            List<SortPlanner.ContainerSnapshot> out = new ArrayList<>(indexed.size() + unknown.size());
            out.addAll(indexed);

            for (BlockPos p : unknown) {
                String type = this.containerTypeAt(p);
                out.add(new SortPlanner.ContainerSnapshot(p, type, this.slotCountOf(p, type, 0), 0, Map.of()));
            }

            return out;
        }
    }

    private int slotCountOf(BlockPos canonical, String type, int used) {
        return ContainerGeometry.slotCount(this.mc.world, canonical, type, used);
    }

    private StashSorter.OpenStep stepOpen(BlockPos canonicalPos) {
        if (!this.session.active() && this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            this.closeOpenContainer();
            return StashSorter.OpenStep.WAITING;
        } else {
            BlockHitResult hit = this.nav().openHit(canonicalPos);
            if (hit == null) {
                return StashSorter.OpenStep.NO_ANGLE;
            } else if (!this.movementSettled()) {
                this.alignTicks = 0;
                return StashSorter.OpenStep.WAITING;
            } else if (!this.turnTowards(hit.getPos())) {
                this.alignTicks = 0;
                return StashSorter.OpenStep.WAITING;
            } else if (this.alignTicks++ < 1) {
                return StashSorter.OpenStep.WAITING;
            } else {
                ScreenHandlerType<?> type = ContainerSession.typeAt(hit.getBlockPos());
                if (type != null && this.session.beginOpen(hit.getBlockPos(), candidate -> candidate == type)) {
                    this.session.tolerateForeignClicks();
                    return !this.session.interact(() -> {
                        this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hit);
                        this.mc.player.swingHand(Hand.MAIN_HAND);
                    }) ? StashSorter.OpenStep.WAITING : StashSorter.OpenStep.CLICKED;
                } else {
                    return StashSorter.OpenStep.WAITING;
                }
            }
        }
    }

    private boolean movementSettled() {
        this.releaseMovement();
        if (!InventoryAutomation.get().clean()) {
            this.settleTicks = 0;
            return false;
        } else {
            return this.settleTicks++ >= (Integer)this.settleDelay.get();
        }
    }

    private void releaseMovement() {
        this.nav().stop();
        ContainerSession.stopMovement();
    }

    private boolean turnTowards(Vec3d point) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), point);
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float dYaw = MathHelper.wrapDegrees(rot[0] - this.mc.player.getYaw());
        float dPitch = rot[1] - this.mc.player.getPitch();
        float yaw = this.mc.player.getYaw() + MathHelper.clamp(dYaw, -maxStep, maxStep);
        this.mc.player.setYaw(yaw);
        this.mc.player.setHeadYaw(yaw);
        this.mc
            .player
            .setPitch(MathHelper.clamp(this.mc.player.getPitch() + MathHelper.clamp(dPitch, -maxStep, maxStep), -90.0F, 90.0F));
        return Math.abs(dYaw) <= 3.0F && Math.abs(dPitch) <= 3.0F;
    }

    @Nullable
    private GenericContainerScreenHandler openGenericContainerScreenHandler() {
        if (!(this.mc.currentScreen instanceof HandledScreen)) {
            return null;
        } else {
            return this.session.menu() instanceof GenericContainerScreenHandler cm ? cm : null;
        }
    }

    private boolean wrongMenuOpen() {
        return this.mc.currentScreen instanceof HandledScreen
            && this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler
            && !(this.mc.player.currentScreenHandler instanceof GenericContainerScreenHandler);
    }

    private boolean containerGone(BlockPos pos) {
        return this.mc.world.isPosLoaded(pos) && !ContainerGeometry.isContainerBlock(this.mc.world.getBlockState(pos));
    }

    private static int invIndexToMenuId(GenericContainerScreenHandler menu, int invIndex) {
        int rows = menu.getRows();
        return rows * 9 + (invIndex < 9 ? invIndex + 27 : invIndex - 9);
    }

    private boolean closeOpenContainer() {
        this.session.abandon();
        if (!this.session.active() && this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            if (!this.session.bind(this.mc.player.currentScreenHandler, false)) {
                return false;
            }

            this.session.tolerateForeignClicks();
        }

        return this.session.close();
    }

    private void reindexOpenContainer(BlockPos pos) {
        if (pos != null && this.mc.player != null && this.mc.world != null) {
            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            if (data != null) {
                ScreenHandler h = this.session.menu();
                if (h != null && h.slots.size() >= 37) {
                    int cont = h.slots.size() - 36;
                    List<ItemStack> contents = new ArrayList<>();

                    for (int i = 0; i < cont; i++) {
                        ItemStack s = h.getSlot(i).getStack();
                        if (!s.isEmpty()) {
                            contents.add(s.copy());
                        }
                    }

                    this.knownFree.put(ContainerGeometry.canonical(this.mc.world, pos), cont - contents.size());
                    String dim = this.dimension();
                    BlockPos key = pos;
                    if (data.getContainer(pos, dim) == null) {
                        BlockPos other = ContainerGeometry.otherHalf(this.mc.world, pos);
                        if (other != null && data.getContainer(other, dim) != null) {
                            key = other;
                        }
                    }

                    data.trackContainer(key, dim, this.containerTypeAt(key), contents);
                }
            }
        }
    }

    private String containerTypeAt(BlockPos pos) {
        Block b = this.mc.world.getBlockState(pos).getBlock();
        return b instanceof BarrelBlock ? "barrel" : "chest";
    }

    private String dimension() {
        return this.mc.world.getRegistryKey().getValue().toString();
    }

    private ChestNavigator nav() {
        if (this.nav == null) {
            this.nav = new ChestNavigator();
        }

        return this.nav;
    }

    private boolean timedOut(int ticks) {
        return this.stateTicks > ticks;
    }

    private int stuckTimeout() {
        return 200 + (Integer)this.openDelay.get() * 30;
    }

    private boolean strangerNearby() {
        for (PlayerEntity p : this.mc.world.getPlayers()) {
            if (p != this.mc.player && !Friends.get().isFriend(p)) {
                return true;
            }
        }

        return false;
    }

    private void dbg(String msg) {
        if (BepSettings.debug()) {
            this.info(msg, new Object[0]);
        }
    }

    private void dbgGoal(BlockPos target) {
        if (BepSettings.debug()) {
            String desc = this.nav().goalDescription();
            if (!desc.equals(this.lastGoalDesc)) {
                this.lastGoalDesc = desc;
                this.info("Pathing to " + target.toShortString() + ": " + desc, new Object[0]);
            }
        }
    }

    public SorterWorldStore getWorldStore() {
        String serverNow = ContainerGeometry.serverId();
        if (this.worldStore == null) {
            this.worldStore = new SorterWorldStore();
            this.worldStore.load();
            this.storeServerId = serverNow;
        } else if (!serverNow.equals(this.storeServerId)) {
            if (this.worldStore.isDirty()) {
                this.worldStore.save();
            }

            this.worldStore.reinitializeForNewServer();
            this.worldStore.load();
            this.storeServerId = serverNow;
        }

        return this.worldStore;
    }

    public boolean isSelecting() {
        return this.selectionPhase != StashSorter.SelectionPhase.NONE;
    }

    @Nullable
    public BlockPos getSelectionPos1() {
        return this.selectionPos1;
    }

    public void startAreaSelection() {
        this.selectionPos1 = null;
        this.selectionPhase = StashSorter.SelectionPhase.FIRST;
        this.info(
            "Selecting sorting area: click two opposite corners of the stash (attack or use a block). Height is ignored. Inventory key cancels.", new Object[0]
        );
    }

    public void cancelSelection() {
        this.selectionPhase = StashSorter.SelectionPhase.NONE;
        this.selectionPos1 = null;
        this.selectionDim = null;
    }

    public void handleBlockSelection(BlockPos pos) {
        if (this.selectionPhase == StashSorter.SelectionPhase.FIRST) {
            this.selectionPos1 = pos.toImmutable();
            this.selectionDim = this.dimension();
            this.selectionPhase = StashSorter.SelectionPhase.SECOND;
            this.info("First corner %s \u2014 click the second corner.", new Object[]{pos.toShortString()});
        } else if (this.selectionPhase == StashSorter.SelectionPhase.SECOND) {
            if (!this.dimension().equals(this.selectionDim)) {
                this.warning("Second corner is in a different dimension \u2014 selection cancelled.", new Object[0]);
                this.cancelSelection();
                return;
            }

            SortZone zone = new SortZone(null, SortZone.ZoneRole.SOURCE, this.dimension(), this.selectionPos1, pos.toImmutable());
            this.getWorldStore().clearSourceZones(this.dimension());
            this.getWorldStore().addZone(zone);
            this.info("Sorting area set: %s (%s blocks, full height).", new Object[]{zone.corners(), zone.footprint()});
            this.cancelSelection();
        }
    }

    public void renderWorld(Render3DEvent event) {
        if (this.mc.world != null) {
            boolean active = this.isActive();
            if (active || this.isSelecting()) {
                String dim = this.dimension();
                int worldMin = this.mc.world.getBottomY();
                int worldMax = this.mc.world.getTopYInclusive();

                for (SortZone z : this.getWorldStore().sourceZones(dim)) {
                    event.renderer.box(z.box(worldMin, worldMax), AREA_SIDE, AREA_LINE, ShapeMode.Lines, 0);
                }

                if (this.isSelecting() && this.selectionPos1 != null) {
                    BlockPos current = this.mc.crosshairTarget instanceof BlockHitResult bhr && this.mc.crosshairTarget.getType() == Type.BLOCK
                        ? bhr.getBlockPos()
                        : this.mc.player.getBlockPos();
                    Box preview = new Box(
                        Math.min(this.selectionPos1.getX(), current.getX()),
                        worldMin,
                        Math.min(this.selectionPos1.getZ(), current.getZ()),
                        Math.max(this.selectionPos1.getX(), current.getX()) + 1.0,
                        worldMax + 1.0,
                        Math.max(this.selectionPos1.getZ(), current.getZ()) + 1.0
                    );
                    event.renderer.box(preview, AREA_SIDE, AREA_LINE, ShapeMode.Lines, 0);
                }

                if (active) {
                    BlockPos target = switch (this.state) {
                        case NAV_SOURCE, OPEN_SOURCE, VERIFY_SOURCE, WITHDRAW, CLOSE_SOURCE -> this.currentJob != null ? this.currentJob.pos() : null;
                        default -> null;
                        case NAV_DEST, OPEN_DEST, VERIFY_DEST, DEPOSIT, CLOSE_DEST -> this.currentDest;
                    };
                    if (target != null) {
                        event.renderer.box(this.containerBox(target), TARGET_COLOR, TARGET_COLOR, ShapeMode.Both, 0);
                    }

                    if ((Boolean)this.chestOverlay.get()) {
                        this.renderOverlayBoxes(event, dim);
                    }
                }
            }
        }
    }

    private Box containerBox(BlockPos pos) {
        BlockPos other = ContainerGeometry.otherHalf(this.mc.world, pos);
        Box box = new Box(
            pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1
        );
        if (other != null) {
            box = box.union(
                new Box(
                    other.getX(),
                    other.getY(),
                    other.getZ(),
                    other.getX() + 1,
                    other.getY() + 1,
                    other.getZ() + 1
                )
            );
        }

        return box;
    }

    private void renderOverlayBoxes(Render3DEvent event, String dim) {
        this.updateOverlayCache(dim);
        long maxSq = (long)((Integer)this.overlayRange.get()).intValue() * ((Integer)this.overlayRange.get()).intValue();
        BlockPos me = this.mc.player.getBlockPos();
        Color side = new Color();
        Color line = new Color();

        for (StashSorter.OverlayEntry e : this.overlayCache) {
            if (!(me.getSquaredDistance(e.pos()) > maxSq)) {
                side.set(e.color()).a(e.inArea() ? 20 : 4);
                line.set(e.color()).a(e.inArea() ? e.color().a : e.color().a / 5);
                event.renderer.box(this.containerBox(e.pos()), side, line, ShapeMode.Both, 0);
            }
        }
    }

    public void renderOverlayLabels(Render2DEvent event) {
        if (this.isActive() && (Boolean)this.chestOverlay.get() && this.mc.player != null && this.mc.world != null) {
            String dim = this.dimension();
            this.updateOverlayCache(dim);
            long maxSq = (long)((Integer)this.overlayRange.get()).intValue() * ((Integer)this.overlayRange.get()).intValue();
            BlockPos me = this.mc.player.getBlockPos();
            Vector3d vec = new Vector3d();
            TextRenderer text = TextRenderer.get();
            boolean icons = (Boolean)this.overlayIcons.get();
            BlockPos only = this.overlayLookedAtOnly.get() ? this.lookedAtOverlayEntry(maxSq) : null;

            for (StashSorter.OverlayEntry e : this.overlayCache) {
                if (e.inArea() && !(me.getSquaredDistance(e.pos()) > maxSq) && (!(Boolean)this.overlayLookedAtOnly.get() || e.pos().equals(only))) {
                    BlockPos other = ContainerGeometry.otherHalf(this.mc.world, e.pos());
                    double x = other == null ? e.pos().getX() + 0.5 : (e.pos().getX() + other.getX() + 1) / 2.0;
                    double z = other == null ? e.pos().getZ() + 0.5 : (e.pos().getZ() + other.getZ() + 1) / 2.0;
                    vec.set(x, e.pos().getY() + 0.5, z);
                    if (NametagUtils.to2D(vec, 0.8, true)) {
                        NametagUtils.begin(vec, event.drawContext);
                        if (icons && !e.icons().isEmpty()) {
                            int ix = -(e.icons().size() * 17 - 1) / 2;

                            for (StashSorter.IconSpec icon : e.icons()) {
                                RenderUtils.drawItem(event.drawContext, icon.main(), ix, -16, 1.0F, false, null, false);
                                if (!icon.badge().isEmpty()) {
                                    RenderUtils.drawItem(event.drawContext, icon.badge(), ix, -16, 1.0F, false, null, false);
                                }

                                ix += 17;
                            }

                            if (!e.subText().isEmpty()) {
                                text.begin(0.85, false, true);
                                double w = text.getWidth(e.subText(), true);
                                text.render(e.subText(), -w / 2.0, 1.0, e.pinned() ? PIN_LABEL_COLOR : LABEL_COLOR, true);
                                text.end();
                            }
                        } else {
                            text.beginBig();
                            double w = text.getWidth(e.label(), true);
                            text.render(e.label(), -w / 2.0, 0.0, e.pinned() ? PIN_LABEL_COLOR : LABEL_COLOR, true);
                            text.end();
                        }

                        NametagUtils.end(event.drawContext);
                    }
                }
            }
        }
    }

    @Nullable
    private BlockPos lookedAtOverlayEntry(long maxSq) {
        BlockPos hit = this.lookedAtContainer();
        if (hit != null) {
            for (StashSorter.OverlayEntry e : this.overlayCache) {
                if (e.inArea() && e.pos().equals(hit)) {
                    return hit;
                }
            }
        }

        Vec3d eye = this.mc.player.getEyePos();
        Vec3d look = this.mc.player.getRotationVec(1.0F);
        BlockPos me = this.mc.player.getBlockPos();
        BlockPos best = null;
        double bestDot = 0.985;

        for (StashSorter.OverlayEntry ex : this.overlayCache) {
            if (ex.inArea() && !(me.getSquaredDistance(ex.pos()) > maxSq)) {
                Vec3d dir = Vec3d.ofCenter(ex.pos()).subtract(eye);
                double len = dir.length();
                if (len < 0.001) {
                    return ex.pos();
                }

                double dot = dir.multiply(1.0 / len).dotProduct(look);
                if (dot > bestDot) {
                    bestDot = dot;
                    best = ex.pos();
                }
            }
        }

        return best;
    }

    private void updateOverlayCache(String dim) {
        long now = System.currentTimeMillis();
        if (!dim.equals(this.overlayCacheDim) || now - this.overlayCacheTime >= 1000L) {
            this.overlayCacheDim = dim;
            this.overlayCacheTime = now;
            List<StashSorter.OverlayEntry> entries = new ArrayList<>();
            Map<BlockPos, String> pinByPos = new HashMap<>();

            for (ChestPin p : this.getWorldStore().pinsFor(dim)) {
                pinByPos.putIfAbsent(ContainerGeometry.canonical(this.mc.world, p.pos()), p.groupKey);
            }

            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            Map<BlockPos, Long> newest = new HashMap<>();
            Map<BlockPos, TrackedContainer> byCanonical = new HashMap<>();
            if (data != null) {
                BlockPos me = this.mc.player.getBlockPos();
                long maxSq = (long)((Integer)this.overlayRange.get() + 2) * ((Integer)this.overlayRange.get() + 2);

                for (TrackedContainer tc : data.getAllContainers(dim)) {
                    if (!(me.getSquaredDistance(tc.getPosition()) > maxSq)) {
                        BlockPos canonical = ContainerGeometry.canonical(this.mc.world, tc.getPosition());
                        Long prev = newest.get(canonical);
                        if (prev == null || prev < tc.getLastUpdated()) {
                            newest.put(canonical, tc.getLastUpdated());
                            byCanonical.put(canonical, tc);
                        }
                    }
                }
            }

            List<SortZone> areas = this.getWorldStore().sourceZones(dim);

            for (Entry<BlockPos, TrackedContainer> e : byCanonical.entrySet()) {
                String pinKey = pinByPos.remove(e.getKey());
                entries.add(this.overlayEntryFor(e.getKey(), e.getValue(), pinKey, !areas.isEmpty() && this.inArea(areas, e.getKey(), e.getKey())));
            }

            for (Entry<BlockPos, String> e : pinByPos.entrySet()) {
                entries.add(
                    new StashSorter.OverlayEntry(
                        e.getKey(),
                        "[P] " + Lang.tr(SortGroupKey.friendlyName(e.getValue())),
                        List.of(this.iconSpecFor(e.getValue(), null)),
                        "[P]",
                        PIN_LABEL_COLOR,
                        true,
                        !areas.isEmpty() && this.inArea(areas, e.getKey(), e.getKey())
                    )
                );
            }

            this.overlayCache = entries;
        }
    }

    private StashSorter.OverlayEntry overlayEntryFor(BlockPos pos, TrackedContainer tc, @Nullable String pinKey, boolean inArea) {
        List<Entry<String, Integer>> ranked = new ArrayList<>(tc.getTopLevelSignatureCounts().entrySet());
        ranked.sort(Comparator.<Entry<String, Integer>>comparingInt(e -> -e.getValue()).thenComparing(Entry::getKey));
        int total = 0;

        for (Entry<String, Integer> e : ranked) {
            total += e.getValue();
        }

        int used = tc.getItemStacks().size();
        String fill = used + "/" + ContainerGeometry.slotCount(this.mc.world, pos, tc.getContainerType(), used);
        if (pinKey != null) {
            return new StashSorter.OverlayEntry(
                pos,
                "[P] " + Lang.tr(SortGroupKey.friendlyName(pinKey)) + "  " + fill,
                List.of(this.iconSpecFor(pinKey, tc)),
                "[P] " + fill,
                PIN_LABEL_COLOR,
                true,
                inArea
            );
        } else if (ranked.isEmpty()) {
            boolean free = used == 0;
            return new StashSorter.OverlayEntry(
                pos,
                Lang.tr(free ? "empty" : "in use") + "  " + fill,
                List.of(),
                Lang.tr(free ? "empty" : "in use"),
                free ? EMPTY_BOX_COLOR : MIXED_BOX_COLOR,
                false,
                inArea
            );
        } else {
            String topKey = ranked.get(0).getKey();
            int topCount = ranked.get(0).getValue();
            if (topCount * 100L >= 60L * total) {
                String extra = ranked.size() > 1 ? "+" + (ranked.size() - 1) + "  " : "";
                return new StashSorter.OverlayEntry(
                    pos,
                    Lang.tr(SortGroupKey.friendlyName(topKey)) + (ranked.size() > 1 ? " +" + (ranked.size() - 1) : "") + "  " + fill,
                    List.of(this.iconSpecFor(topKey, tc)),
                    extra + fill,
                    kindColor(topKey),
                    false,
                    inArea
                );
            } else {
                List<StashSorter.IconSpec> icons = new ArrayList<>();

                for (int i = 0; i < Math.min(3, ranked.size()); i++) {
                    icons.add(this.iconSpecFor(ranked.get(i).getKey(), tc));
                }

                return new StashSorter.OverlayEntry(
                    pos,
                    Lang.f("mixed (%s kinds)", ranked.size()) + "  " + fill,
                    icons,
                    Lang.f("%s kinds", ranked.size()) + "  " + fill,
                    MIXED_BOX_COLOR,
                    false,
                    inArea
                );
            }
        }
    }

    private StashSorter.IconSpec iconSpecFor(String key, @Nullable TrackedContainer tc) {
        ItemStack live = null;
        if (tc != null) {
            for (ItemStack s : tc.getItemStacks()) {
                if (key.equals(SortGroupKey.of(s))) {
                    live = s;
                    break;
                }
            }
        }

        ItemStack main = live != null ? live.copyWithCount(1) : SortGroupKey.iconStack(key);
        return new StashSorter.IconSpec(main, SortGroupKey.badgeStack(key));
    }

    private static Color kindColor(String groupKey) {
        int hue = (groupKey.hashCode() & 2147483647) % 360;
        return Color.fromHsv(hue, 0.65, 1.0);
    }

    public void startSorting() {
        if (!this.isActive()) {
            this.toggle();
        }
    }

    public void stopSorting() {
        if (this.isActive()) {
            this.toggle();
        }
    }

    public boolean isPaused() {
        return this.state == StashSorter.SortState.PAUSED;
    }

    public void pauseSorting() {
        if (this.isActive() && this.state != StashSorter.SortState.PAUSED) {
            this.enterPause(StashSorter.PauseReason.MANUAL, "Manual pause");
        }
    }

    public void resumeSorting() {
        if (this.isActive() && this.state == StashSorter.SortState.PAUSED) {
            this.pauseReason = null;
            this.deadRoutes.clear();
            this.info("Resuming \u2014 replanning.", new Object[0]);
            this.state = StashSorter.SortState.PLAN;
        }
    }

    @Nullable
    public BlockPos lookedAtContainer() {
        if (this.mc.world != null && this.mc.crosshairTarget instanceof BlockHitResult bhr && this.mc.crosshairTarget.getType() == Type.BLOCK) {
            BlockPos pos = bhr.getBlockPos();
            return !ContainerGeometry.isContainerBlock(this.mc.world.getBlockState(pos)) ? null : ContainerGeometry.canonical(this.mc.world, pos);
        } else {
            return null;
        }
    }

    public String currentDimension() {
        return this.dimension();
    }

    public String statusLine() {
        if (!this.isActive()) {
            return Lang.tr("Inactive");
        } else {
            String base = Lang.f("pass %s \u00b7 %s", this.pass, this.state)
                + (this.state == StashSorter.SortState.PAUSED && this.pauseReason != null ? " (" + this.pauseReason + ")" : "");
            return this.jobs.isEmpty()
                ? base
                : base
                    + Lang.f(
                        " \u00b7 job %s/%s \u00b7 %s stacks, %s shulkers moved",
                        Math.min(this.jobIdx + 1, this.jobs.size()),
                        this.jobs.size(),
                        this.stacksMoved,
                        this.shulkersMoved
                    );
        }
    }

    public WWidget getWidget(GuiTheme theme) {
        WVerticalList list = theme.verticalList();
        if (this.isActive()) {
            list.add(theme.label(this.statusLine())).expandX();
        }

        List<SortZone> areas = this.mc.world == null ? List.of() : this.getWorldStore().sourceZones(this.dimension());
        if (areas.isEmpty()) {
            ((WLabel)list.add(theme.label("No sorting area set \u2014 the sorter has nothing to work on.", 300.0)).expandX().widget()).color = theme.textSecondaryColor();
        } else {
            for (SortZone z : areas) {
                ((WLabel)list.add(theme.label(Lang.f("Area set: %s blocks, full height", z.footprint()), 300.0)).expandX().widget()).color = theme.textSecondaryColor();
            }
        }

        WTable table = (WTable)list.add(theme.table()).expandX().widget();
        WButton select = (WButton)table.add(theme.button(areas.isEmpty() ? "Select Area" : "Replace Area")).expandX().widget();
        select.action = () -> {
            if (this.mc.world != null) {
                this.startAreaSelection();
                this.mc.setScreen(null);
            }
        };
        if (!areas.isEmpty()) {
            WButton clear = (WButton)table.add(theme.button("Clear")).expandX().widget();
            clear.action = () -> {
                if (this.mc.world != null) {
                    this.getWorldStore().clearSourceZones(this.dimension());
                    if (this.mc.currentScreen instanceof WidgetScreen ws) {
                        ws.reload();
                    }
                }
            };
        }

        WSection howTo = (WSection)list.add(theme.section("How To Use", false)).expandX().widget();

        for (String line : new String[]{
            "1. 'Select Area' above, then click two opposite corners of the stash. Height is ignored, and nothing outside the area is ever touched.",
            "2. Turn on ChestTracker and open every chest once \u2014 its Auto-Open does that for you. The sorter plans from that index.",
            "3. Toggle this module (or '.sorter start') and leave it to it. Baritone is required.",
            "Every item kind and every shulker kind gets one chest. Home order: a chest you pinned, the chest most of that kind already sits in, then an empty one.",
            "Pin a chest: look at it, hold the item, '.sorter pin' \u2014 '.sorter unpin' undoes it. A pinned chest only ever receives its own kind.",
            "Shulkers are never opened. They move sealed, grouped by contents, and a kind needs 'min-shulkers-for-own-chest' boxes to earn a chest of its own; the rest share the kit and misc chests.",
            "Nothing is carried around: a kind with no chest left goes to the mixed shulker chest, so your inventory keeps its free slots.",
            "'loose-items': sweep everything non-shulker into one chest, give each kind its own, or leave them alone.",
            "'.sorter pause' and '.sorter resume' stop and restart safely \u2014 it re-plans on resume and files whatever you are carrying.",
            "The overlay shows each indexed chest's contents through walls; chests outside the area are drawn faint."
        }) {
            howTo.add(theme.label(line, 300.0)).expandX();
        }

        return list;
    }

    private record IconSpec(ItemStack main, ItemStack badge) {
    }

    public static enum LooseItems {
        MIXED_CHEST("Mixed Items Chest"),
        OWN_CHESTS("Own Chests"),
        IGNORE("Leave Alone");

        private final String title;

        private LooseItems(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }

    private static enum OpenStep {
        WAITING,
        CLICKED,
        NO_ANGLE;

        private OpenStep() {
        }
    }

    private record OverlayEntry(BlockPos pos, String label, List<StashSorter.IconSpec> icons, String subText, Color color, boolean pinned, boolean inArea) {
    }

    public static enum PauseReason {
        STRANGER,
        MANUAL,
        INVENTORY_FULL;

        private PauseReason() {
        }
    }

    public static enum SelectionPhase {
        NONE,
        FIRST,
        SECOND;

        private SelectionPhase() {
        }
    }

    private static enum SortState {
        IDLE,
        PLAN,
        SELECT_JOB,
        NAV_SOURCE,
        OPEN_SOURCE,
        VERIFY_SOURCE,
        WITHDRAW,
        CLOSE_SOURCE,
        SELECT_DEST,
        NAV_DEST,
        OPEN_DEST,
        VERIFY_DEST,
        DEPOSIT,
        CLOSE_DEST,
        DONE,
        PAUSED;

        private SortState() {
        }
    }
}
