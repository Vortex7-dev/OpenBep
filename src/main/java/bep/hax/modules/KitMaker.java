package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.chesttracker.ChestTrackerDataManager;
import bep.hax.modules.chesttracker.ChestTrackerDataV2;
import bep.hax.modules.chesttracker.TrackedContainer;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.GrimUtils;
import bep.hax.util.ItemSignature;
import bep.hax.util.Lang;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.ShulkerDataParser;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BlockPosSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class KitMaker extends Module {
    private final SettingGroup sgPositions = this.settings.createGroup("Positions");
    private final SettingGroup sgKit = this.settings.createGroup("Kit");
    private final SettingGroup sgBehavior = this.settings.createGroup("Behavior");
    private final SettingGroup sgDelays = this.settings.createGroup("Delays");
    private final Setting<BlockPos> inputChestPos = this.sgPositions
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("input-chest")).description("Chest holding the empty shulker boxes to fill."))
                    .defaultValue(new BlockPos(0, 64, 0)))
                .build()
        );
    private final Setting<BlockPos> placePos = this.sgPositions
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("place-pos")).description("Where to place the empty kit shulker so it can be filled."))
                    .defaultValue(new BlockPos(0, 64, 0)))
                .build()
        );
    private final Setting<BlockPos> anvilPos = this.sgPositions
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("anvil")).description("Anvil used to rename the finished kit shulker."))
                    .defaultValue(new BlockPos(0, 64, 0)))
                .build()
        );
    private final Setting<BlockPos> outputChestPos = this.sgPositions
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("output-chest")).description("Chest where finished, named kit shulkers are deposited."))
                    .defaultValue(new BlockPos(0, 64, 0)))
                .build()
        );
    private final Setting<String> kitName = this.sgKit
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                            .name("kit-name"))
                        .description("Name applied to the finished shulker at the anvil (costs XP)."))
                    .defaultValue("Kit"))
                .build()
        );
    private final Setting<Integer> maxKits = this.sgBehavior
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-kits"))
                        .description("Stop after this many kits (0 = until input chest is empty)."))
                    .defaultValue(0))
                .min(0)
                .sliderRange(0, 27)
                .build()
        );
    private final Setting<Integer> maxContainerRange = this.sgBehavior
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-container-range"))
                        .description(
                            "Only use indexed containers within this many blocks as item sources (0 = unlimited), to avoid pathing across the map for one item."
                        ))
                    .defaultValue(1000))
                .min(0)
                .sliderRange(0, 5000)
                .build()
        );
    private final Setting<Boolean> abortOnMissing = this.sgBehavior
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("abort-on-missing-item"))
                        .description("Stop the whole module if a kit item can't be found in the index. Otherwise skip that item."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> breakDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("break-delay"))
                        .description("Ticks to wait after a shulker is broken before picking it up."))
                    .defaultValue(4))
                .min(0)
                .max(20)
                .build()
        );
    private static final double REACH = 4.0;
    private final List<KitMaker.KitEntry> kit = new ArrayList<>();
    private final List<KitMaker.GatherNeed> gatherNeeds = new ArrayList<>();
    private KitMaker.State state = KitMaker.State.IDLE;
    private KitMaker.State lastState = KitMaker.State.IDLE;
    private int timer = 0;
    private int stateTicks = 0;
    private int kitsMade = 0;
    private int kitIndex = 0;
    private Item curItem = null;
    private String curSig = "";
    private int curNeed = 0;
    private boolean candidatesLoaded = false;
    private final List<BlockPos> candidates = new ArrayList<>();
    private int candidateIdx = 0;
    private BlockPos navTarget = null;
    private BlockPos sourceChestPos = null;
    private BlockPos borrowPlacePos = null;
    private int shulkerCountBefore = -1;
    private final ContainerSession session = new ContainerSession();
    private String acceptedKitName;
    private int fillSource = -1;
    private int fillTarget;
    private int fillRemaining;
    private ItemStack fillExpectedSource = ItemStack.EMPTY;
    private ItemStack fillExpectedTarget = ItemStack.EMPTY;
    private ItemStack namedOutput = ItemStack.EMPTY;
    private int fillIndex = 0;
    private int anvilStep = 0;
    private int openRetries = 0;
    private int placeTries = 0;
    private boolean scanArmed = false;
    private int scanTicks = 0;
    private final KitMaker.ScanHandler scanHandler = new KitMaker.ScanHandler();
    private GuiTheme guiTheme = null;
    private WVerticalList rootList = null;
    private static final Color SLOT_BORDER = new Color(55, 55, 55, 255);
    private static final Color SLOT_FACE = new Color(139, 139, 139, 255);

    public KitMaker() {
        super(Bep.CATEGORY, "kit-maker", "Builds named kit shulkers: gathers indexed items, fills an empty shulker, renames it at an anvil and outputs it.");
    }

    public void onActivate() {
        if (this.session.closing()) {
            this.error("The previous container cleanup is still running. Try again in a moment.", new Object[0]);
            this.toggle();
        } else {
            this.resetAll();
            this.acceptedKitName = (String)this.kitName.get();
            if (!AnvilNamePolicy.valid(this.acceptedKitName)) {
                this.error("Kit name must contain only vanilla text and at most 50 UTF-16 characters.", new Object[0]);
                this.toggle();
            } else {
                this.state = KitMaker.State.IDLE;
            }
        }
    }

    public void onDeactivate() {
        this.session.finish(this.fillSource);
        this.cancelBaritone();
        this.resetAll();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.session.release();
        if (this.isActive()) {
            this.toggle();
        }
    }

    private void resetAll() {
        RotationUtils.getInstance().clearRotations(this);
        this.timer = 0;
        this.stateTicks = 0;
        this.kitsMade = 0;
        this.kitIndex = 0;
        this.curItem = null;
        this.curSig = "";
        this.curNeed = 0;
        this.resetCandidateState();
        this.navTarget = null;
        this.sourceChestPos = null;
        this.borrowPlacePos = null;
        this.shulkerCountBefore = -1;
        this.fillIndex = 0;
        this.fillSource = -1;
        this.namedOutput = ItemStack.EMPTY;
        this.anvilStep = 0;
        this.openRetries = 0;
        this.placeTries = 0;
        this.gatherNeeds.clear();
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null
            && this.mc.level != null
            && this.mc.gameMode != null
            && this.mc.getConnection() != null
            && !this.mc.player.isDeadOrDying()) {
            if (this.session.active()) {
                this.cancelBaritone();
                ContainerSession.stopMovement();
                if (this.session.failure() != null) {
                    String failure = this.session.failure();
                    if (!this.session.opening() || !this.session.abandon()) {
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

            if (this.state != this.lastState) {
                this.lastState = this.state;
                this.stateTicks = 0;
            } else {
                this.stateTicks++;
            }

            if (this.timer > 0) {
                this.timer--;
            } else {
                switch (this.state) {
                    case IDLE:
                        this.handleIdle();
                        break;
                    case GATHER_NEXT:
                        this.handleGatherNext();
                        break;
                    case GATHER_NAV:
                        this.handleGatherNav();
                        break;
                    case GATHER_OPEN:
                        if (this.openOrFallThrough(this.navTarget)) {
                            this.state = KitMaker.State.GATHER_TAKE;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case GATHER_TAKE:
                        this.handleGatherTake();
                        break;
                    case BORROW_PLACE_NAV:
                        this.handleBorrowPlaceNav();
                        break;
                    case BORROW_PLACE:
                        this.handleBorrowPlace();
                        break;
                    case BORROW_WAIT_PLACE:
                        this.handleBorrowWaitPlace();
                        break;
                    case BORROW_OPEN:
                        if (this.openOrFallThrough(this.borrowPlacePos)) {
                            this.state = KitMaker.State.BORROW_LOOT;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case BORROW_LOOT:
                        this.handleBorrowLoot();
                        break;
                    case BORROW_BREAK:
                        this.handleBorrowBreak();
                        break;
                    case BORROW_PICKUP:
                        this.handleBorrowPickup();
                        break;
                    case BORROW_RETURN_NAV:
                        if (this.arriveAt(this.sourceChestPos)) {
                            this.state = KitMaker.State.BORROW_RETURN_OPEN;
                        }
                        break;
                    case BORROW_RETURN_OPEN:
                        if (this.openOrFallThrough(this.sourceChestPos)) {
                            this.state = KitMaker.State.BORROW_RETURN_DEPOSIT;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case BORROW_RETURN_DEPOSIT:
                        this.handleBorrowReturnDeposit();
                        break;
                    case FETCH_NAV:
                        if (this.arriveAt((BlockPos)this.inputChestPos.get())) {
                            this.state = KitMaker.State.FETCH_OPEN;
                        }
                        break;
                    case FETCH_OPEN:
                        if (this.openOrFallThrough((BlockPos)this.inputChestPos.get())) {
                            this.state = KitMaker.State.FETCH_TAKE;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case FETCH_TAKE:
                        this.handleFetchTake();
                        break;
                    case PLACE_NAV:
                        if (this.arriveAt((BlockPos)this.placePos.get())) {
                            this.state = KitMaker.State.PLACE;
                            this.timer = BepSettings.containerClickDelay();
                        }
                        break;
                    case PLACE:
                        this.handlePlace();
                        break;
                    case WAIT_PLACE:
                        this.handleWaitPlace();
                        break;
                    case FILL_NAV:
                        if (this.arriveAt((BlockPos)this.placePos.get())) {
                            this.state = KitMaker.State.FILL_OPEN;
                        }
                        break;
                    case FILL_OPEN:
                        if (this.openOrFallThrough((BlockPos)this.placePos.get())) {
                            this.state = KitMaker.State.FILL_DEPOSIT;
                            this.fillIndex = 0;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case FILL_DEPOSIT:
                        this.handleFillDeposit();
                        break;
                    case BREAK:
                        this.handleBreak();
                        break;
                    case WAIT_PICKUP:
                        this.handleWaitPickup();
                        break;
                    case ANVIL_NAV:
                        if (this.arriveAt((BlockPos)this.anvilPos.get())) {
                            this.state = KitMaker.State.ANVIL_OPEN;
                        }
                        break;
                    case ANVIL_OPEN:
                        if (this.openOrFallThrough((BlockPos)this.anvilPos.get())) {
                            this.state = KitMaker.State.ANVIL_RENAME;
                            this.anvilStep = 0;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case ANVIL_RENAME:
                        this.handleAnvilRename();
                        break;
                    case OUTPUT_NAV:
                        if (this.arriveAt((BlockPos)this.outputChestPos.get())) {
                            this.state = KitMaker.State.OUTPUT_OPEN;
                        }
                        break;
                    case OUTPUT_OPEN:
                        if (this.openOrFallThrough((BlockPos)this.outputChestPos.get())) {
                            this.state = KitMaker.State.OUTPUT_DEPOSIT;
                            this.timer = BepSettings.containerOpenDelay();
                        }
                        break;
                    case OUTPUT_DEPOSIT:
                        this.handleOutputDeposit();
                        break;
                    case DONE:
                        this.handleDone();
                }
            }
        } else {
            this.session.release();
            this.resetAll();
            this.state = KitMaker.State.IDLE;
        }
    }

    private void handleIdle() {
        if (this.kit.isEmpty()) {
            this.error("No kit preset. Open the module settings, click 'Scan shulker preset', then open a full shulker.", new Object[0]);
            this.toggle();
        } else if (!BaritoneHelper.isAvailable()) {
            this.error("Baritone is required for KitMaker. Disabling.", new Object[0]);
            this.toggle();
        } else {
            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            if (data == null) {
                this.error("ChestTracker index unavailable. Disabling.", new Object[0]);
                this.toggle();
            } else if (this.countAnyShulkerInv() > 0) {
                this.error("Remove all shulker boxes from your inventory before starting.", new Object[0]);
                this.toggle();
            } else {
                this.buildGatherNeeds();
                boolean blocked = false;

                for (KitMaker.GatherNeed n : this.gatherNeeds) {
                    int have = this.countInvSig(n.signature());
                    if (have < n.count()) {
                        int indexed = 0;

                        for (TrackedContainer tc : data.searchSignature(n.signature())) {
                            if (this.withinRange(tc.getPosition())) {
                                indexed += tc.getSignatureCount(n.signature());
                            }
                        }

                        if (have + indexed < n.count()) {
                            if ((Boolean)this.abortOnMissing.get()) {
                                this.error(
                                    "Can't source %s: have %s, indexed %s, need %s. Aborting (turn off 'abort-on-missing-item' to build partial kits).",
                                    new Object[]{n.label(), have, indexed, n.count()}
                                );
                                blocked = true;
                            } else {
                                this.warning(
                                    "Short on %s: have %s, indexed %s, need %s - will gather what's available.",
                                    new Object[]{n.label(), have, indexed, n.count()}
                                );
                            }
                        }
                    }
                }

                if (blocked) {
                    this.toggle();
                } else {
                    this.kitsMade = 0;
                    this.kitIndex = 0;
                    this.resetCandidateState();
                    if ((Integer)this.maxKits.get() > 0) {
                        this.info("KitMaker started. Target: %s kits.", new Object[]{this.maxKits.get()});
                    } else {
                        this.info("KitMaker started.", new Object[0]);
                    }

                    this.state = KitMaker.State.GATHER_NEXT;
                }
            }
        }
    }

    private void handleGatherNext() {
        if (this.kitIndex >= this.gatherNeeds.size()) {
            boolean haveAny = false;

            for (KitMaker.GatherNeed n : this.gatherNeeds) {
                if (this.countInvSig(n.signature()) > 0) {
                    haveAny = true;
                    break;
                }
            }

            if (!haveAny) {
                this.warning("Nothing gathered for this kit. Stopping.", new Object[0]);
                this.state = KitMaker.State.DONE;
            } else {
                this.state = KitMaker.State.FETCH_NAV;
            }
        } else {
            KitMaker.GatherNeed nx = this.gatherNeeds.get(this.kitIndex);
            this.curItem = nx.item();
            this.curSig = nx.signature();
            this.curNeed = nx.count();
            if (this.countInvSig(this.curSig) >= this.curNeed) {
                this.advanceKitItem();
            } else {
                if (!this.candidatesLoaded) {
                    this.candidates.clear();
                    ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
                    if (data != null) {
                        for (TrackedContainer tc : data.searchSignature(this.curSig)) {
                            BlockPos p = tc.getPosition();
                            if (this.withinRange(p)) {
                                this.candidates.add(p);
                            }
                        }
                    }

                    BlockPos me = this.mc.player.blockPosition();
                    this.candidates.sort(Comparator.comparingDouble(me::distSqr));
                    this.candidateIdx = 0;
                    this.candidatesLoaded = true;
                }

                if (this.candidateIdx >= this.candidates.size()) {
                    String label = this.describeEntry();
                    if (!(Boolean)this.abortOnMissing.get()) {
                        this.warning("Could not find %s - skipping it.", new Object[]{label});
                        this.advanceKitItem();
                    } else if (this.kitsMade > 0) {
                        this.info("Out of %s - made %s kit(s). Stopping.", new Object[]{label, this.kitsMade});
                        this.state = KitMaker.State.DONE;
                    } else {
                        this.error("Could not find %s in the chest index. Aborting.", new Object[]{label});
                        this.state = KitMaker.State.DONE;
                    }
                } else {
                    this.navTarget = this.candidates.get(this.candidateIdx);
                    this.state = KitMaker.State.GATHER_NAV;
                }
            }
        }
    }

    private void handleGatherNav() {
        if (this.reached(this.navTarget)) {
            this.state = KitMaker.State.GATHER_OPEN;
        } else if (this.timedOut(BepSettings.navTimeout())) {
            this.dbg("Path to " + this.navTarget.toShortString() + " timed out - trying next container.");
            this.cancelBaritone();
            this.nextCandidate();
            this.state = KitMaker.State.GATHER_NEXT;
        }
    }

    private void handleGatherTake() {
        if (this.timedOut(this.stuckTimeout())) {
            this.warning("Stuck pulling %s (inventory full?). Disabling.", new Object[]{this.describeEntry()});
            this.toggle();
        } else {
            AbstractContainerMenu h = this.openContainerHandler();
            if (h == null) {
                if (this.timedOut(40)) {
                    this.nextCandidate();
                    this.state = KitMaker.State.GATHER_NEXT;
                }
            } else if (this.countInvSig(this.curSig) >= this.curNeed) {
                this.reindexOpenContainer(this.navTarget);
                if (this.session.close()) {
                    this.advanceKitItem();
                }
            } else {
                int cont = this.containerSlotCount(h);

                for (int i = 0; i < cont; i++) {
                    if (this.curSig.equals(sigOf(h.getSlot(i).getItem()))) {
                        if (!this.click(h, i, 0, ContainerInput.QUICK_MOVE)) {
                            return;
                        }

                        this.timer = BepSettings.containerClickDelay();
                        return;
                    }
                }

                for (int ix = 0; ix < cont; ix++) {
                    ItemStack s = h.getSlot(ix).getItem();
                    if (this.isShulkerBox(s.getItem()) && this.shulkerItemHasSig(s, this.curSig)) {
                        if (!this.click(h, ix, 0, ContainerInput.QUICK_MOVE)) {
                            return;
                        }

                        this.sourceChestPos = this.navTarget;
                        this.borrowPlacePos = null;
                        this.placeTries = 0;
                        this.reindexOpenContainer(this.navTarget);
                        if (!this.session.close()) {
                            return;
                        }

                        this.state = KitMaker.State.BORROW_PLACE_NAV;
                        this.timer = BepSettings.containerClickDelay();
                        return;
                    }
                }

                this.reindexOpenContainer(this.navTarget);
                if (this.session.close()) {
                    this.nextCandidate();
                    this.state = KitMaker.State.GATHER_NEXT;
                }
            }
        }
    }

    private void handleBorrowPlaceNav() {
        if (this.borrowPlacePos == null) {
            BlockPos spot = this.findNearestPlacePos();
            if (spot == null) {
                this.warning("No safe spot to set the borrowed shulker down nearby - falling back to the configured place-pos.", new Object[0]);
                this.borrowPlacePos = (BlockPos)this.placePos.get();
            } else {
                this.borrowPlacePos = spot;
                this.dbg("Borrowed shulker drop spot: " + spot.toShortString());
            }
        }

        if (this.arriveAt(this.borrowPlacePos)) {
            this.state = KitMaker.State.BORROW_PLACE;
            this.timer = BepSettings.containerClickDelay();
        }
    }

    private void handleBorrowPlace() {
        if (this.mc.level.getBlockState(this.borrowPlacePos).getBlock() instanceof ShulkerBoxBlock) {
            this.state = KitMaker.State.BORROW_OPEN;
            this.timer = BepSettings.containerClickDelay();
        } else {
            FindItemResult shulker = InvUtils.find(this::isFilledShulker);
            if (!shulker.found()) {
                this.warning("Lost the borrowed shulker before placing it. Disabling.", new Object[0]);
                this.toggle();
            } else if (++this.placeTries > 8) {
                this.warning("Could not place the borrowed shulker near %s. Disabling.", new Object[]{this.borrowPlacePos.toShortString()});
                this.toggle();
            } else if (!this.ensureHotbar(shulker)) {
                this.timer = BepSettings.containerClickDelay();
            } else {
                if (!this.isValidPlaceSpot(this.borrowPlacePos)) {
                    BlockPos spot = this.findNearestPlacePos();
                    if (spot != null) {
                        this.borrowPlacePos = spot;
                    }
                }

                if (PlacementUtils.placeBlock(this.borrowPlacePos, shulker, true, true, false)) {
                    this.dbg("Placed borrowed shulker at " + this.borrowPlacePos.toShortString());
                }

                this.state = KitMaker.State.BORROW_WAIT_PLACE;
                this.timer = BepSettings.containerClickDelay();
            }
        }
    }

    private void handleBorrowWaitPlace() {
        if (this.mc.level.getBlockState(this.borrowPlacePos).getBlock() instanceof ShulkerBoxBlock) {
            this.state = KitMaker.State.BORROW_OPEN;
            this.timer = BepSettings.containerClickDelay();
        } else if (this.timedOut(40)) {
            this.state = KitMaker.State.BORROW_PLACE;
        }
    }

    private void handleBorrowLoot() {
        if (this.timedOut(this.stuckTimeout())) {
            this.warning("Stuck looting borrowed shulker. Disabling.", new Object[0]);
            this.toggle();
        } else {
            AbstractContainerMenu h = this.openContainerHandler();
            if (h == null) {
                if (this.timedOut(40)) {
                    this.retryOpen(KitMaker.State.BORROW_OPEN);
                }
            } else {
                if (this.countInvSig(this.curSig) < this.curNeed) {
                    int cont = this.containerSlotCount(h);

                    for (int i = 0; i < cont; i++) {
                        if (this.curSig.equals(sigOf(h.getSlot(i).getItem()))) {
                            if (!this.click(h, i, 0, ContainerInput.QUICK_MOVE)) {
                                return;
                            }

                            this.timer = BepSettings.containerClickDelay();
                            return;
                        }
                    }
                }

                if (this.session.close()) {
                    this.shulkerCountBefore = -1;
                    this.state = KitMaker.State.BORROW_BREAK;
                    this.timer = BepSettings.containerClickDelay();
                }
            }
        }
    }

    private void handleBorrowBreak() {
        BlockPos pos = this.borrowPlacePos;
        if (this.shulkerCountBefore < 0) {
            this.shulkerCountBefore = this.countAnyShulkerInv();
        }

        if (!(this.mc.level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock)) {
            this.dbg("Borrowed shulker broken.");
            this.startGoal(new GoalBlock(pos));
            this.state = KitMaker.State.BORROW_PICKUP;
            this.timer = (Integer)this.breakDelay.get();
        } else {
            this.faceBlock(pos);
            if (this.stateTicks == 0) {
                this.mc.gameMode.startDestroyBlock(pos, Direction.UP);
            } else {
                this.mc.gameMode.continueDestroyBlock(pos, Direction.UP);
            }

            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            if (this.timedOut(400)) {
                this.warning("Could not break borrowed shulker. Disabling.", new Object[0]);
                this.toggle();
            }
        }
    }

    private void handleBorrowPickup() {
        if (this.countAnyShulkerInv() > this.shulkerCountBefore) {
            this.cancelBaritone();
            this.dbg("Picked up borrowed shulker - returning it.");
            this.state = KitMaker.State.BORROW_RETURN_NAV;
        } else {
            if (!this.isPathing()) {
                this.startGoal(new GoalBlock(this.borrowPlacePos));
            }

            if (this.timedOut(300)) {
                this.warning("Failed to pick up the borrowed shulker. Disabling.", new Object[0]);
                this.toggle();
            }
        }
    }

    private void handleBorrowReturnDeposit() {
        if (this.timedOut(this.stuckTimeout())) {
            this.warning("Stuck returning borrowed shulker. Disabling.", new Object[0]);
            this.toggle();
        } else {
            AbstractContainerMenu h = this.openContainerHandler();
            if (h == null) {
                if (this.timedOut(40)) {
                    this.retryOpen(KitMaker.State.BORROW_RETURN_OPEN);
                }
            } else {
                int cont = this.containerSlotCount(h);
                int slot = this.findShulkerInPlayer(h, cont);
                if (slot == -1) {
                    this.reindexOpenContainer(this.sourceChestPos);
                    if (this.session.close()) {
                        this.state = KitMaker.State.GATHER_NEXT;
                    }
                } else {
                    boolean hasRoom = false;

                    for (int i = 0; i < cont; i++) {
                        if (h.getSlot(i).getItem().isEmpty()) {
                            hasRoom = true;
                            break;
                        }
                    }

                    if (!hasRoom) {
                        this.warning("Source chest full - keeping borrowed shulker in inventory and moving on.", new Object[0]);
                        if (this.session.close()) {
                            this.nextCandidate();
                            this.state = KitMaker.State.GATHER_NEXT;
                        }
                    } else if (this.click(h, slot, 0, ContainerInput.QUICK_MOVE)) {
                        this.timer = BepSettings.containerClickDelay();
                    }
                }
            }
        }
    }

    private void handleFetchTake() {
        AbstractContainerMenu h = this.openContainerHandler();
        if (h == null) {
            if (this.timedOut(40)) {
                this.retryOpen(KitMaker.State.FETCH_OPEN);
            }
        } else {
            int cont = this.containerSlotCount(h);

            for (int i = 0; i < cont; i++) {
                ItemStack s = h.getSlot(i).getItem();
                if (this.isEmptyShulker(s)) {
                    if (!this.click(h, i, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    this.dbg("Pulled an empty shulker from input chest.");
                    if (!this.session.close()) {
                        return;
                    }

                    this.placeTries = 0;
                    this.state = KitMaker.State.PLACE_NAV;
                    this.timer = BepSettings.containerClickDelay();
                    return;
                }
            }

            this.warning(
                "No empty shulkers in input chest - gathered items are left in your inventory (re-run once restocked). Made %s kit(s).",
                new Object[]{this.kitsMade}
            );
            if (this.session.close()) {
                this.state = KitMaker.State.DONE;
            }
        }
    }

    private void handlePlace() {
        BlockState st = this.mc.level.getBlockState((BlockPos)this.placePos.get());
        if (st.getBlock() instanceof ShulkerBoxBlock) {
            this.state = KitMaker.State.WAIT_PLACE;
        } else {
            FindItemResult shulker = InvUtils.find(this::isEmptyShulker);
            if (!shulker.found()) {
                this.warning("No empty shulker in inventory to place. Disabling.", new Object[0]);
                this.toggle();
            } else if (++this.placeTries > 8) {
                this.warning(
                    "Could not place a shulker at %s - check the spot is clear with a solid block below. Disabling.",
                    new Object[]{((BlockPos)this.placePos.get()).toShortString()}
                );
                this.toggle();
            } else if (!this.ensureHotbar(shulker)) {
                this.timer = BepSettings.containerClickDelay();
            } else {
                if (PlacementUtils.placeBlock((BlockPos)this.placePos.get(), shulker, true, true, false)) {
                    this.dbg("Placing shulker at " + ((BlockPos)this.placePos.get()).toShortString());
                }

                this.state = KitMaker.State.WAIT_PLACE;
                this.timer = BepSettings.containerClickDelay();
            }
        }
    }

    private void handleWaitPlace() {
        if (this.mc.level.getBlockState((BlockPos)this.placePos.get()).getBlock() instanceof ShulkerBoxBlock) {
            this.dbg("Shulker placed.");
            this.state = KitMaker.State.FILL_NAV;
        } else if (this.timedOut(40)) {
            this.state = KitMaker.State.PLACE;
        }
    }

    private void handleFillDeposit() {
        if (this.timedOut(this.stuckTimeout())) {
            this.warning("Stuck filling shulker. Disabling.", new Object[0]);
            this.toggle();
        } else {
            AbstractContainerMenu h = this.openContainerHandler();
            if (h == null) {
                if (this.timedOut(40)) {
                    this.retryOpen(KitMaker.State.FILL_OPEN);
                }
            } else if (this.fillSource >= 0) {
                this.continueFill(h);
            } else if (this.fillIndex >= this.kit.size()) {
                if (this.session.close()) {
                    this.dbg("Shulker filled.");
                    this.shulkerCountBefore = -1;
                    this.state = KitMaker.State.BREAK;
                    this.timer = BepSettings.containerClickDelay();
                }
            } else {
                int cont = this.containerSlotCount(h);
                KitMaker.KitEntry e = this.kit.get(this.fillIndex);
                int boxSlot = e.slot;
                if (boxSlot >= 0 && boxSlot < cont) {
                    String sig = e.signature;
                    ItemStack inSlot = h.getSlot(boxSlot).getItem();
                    if (!inSlot.isEmpty() && !sig.equals(ItemSignature.of(inSlot))) {
                        this.dbg("Fill slot " + boxSlot + " already holds a different item - skipping.");
                        this.fillIndex++;
                    } else {
                        int inBox = inSlot.isEmpty() ? 0 : inSlot.getCount();
                        int room = e.count - inBox;
                        if (room <= 0) {
                            this.fillIndex++;
                        } else {
                            int playerSlot = this.findSigSlot(h, cont, h.slots.size(), sig);
                            if (playerSlot == -1) {
                                this.dbg("Out of " + BuiltInRegistries.ITEM.getKey(e.item) + " for slot " + boxSlot + ".");
                                this.fillIndex++;
                            } else {
                                int[] counts = new int[h.slots.size() - cont];

                                for (int i = cont; i < h.slots.size(); i++) {
                                    ItemStack s = h.getSlot(i).getItem();
                                    if (!s.isEmpty() && sig.equals(ItemSignature.of(s))) {
                                        counts[i - cont] = s.getCount();
                                    }
                                }

                                int capacityLeft = h.getSlot(boxSlot).getMaxStackSize(h.getSlot(playerSlot).getItem()) - inBox;
                                int[] plan = fillPlan(counts, room, capacityLeft);
                                if (this.click(h, cont + plan[0], plan[1], ContainerInput.PICKUP)) {
                                    this.fillSource = cont + plan[0];
                                    this.fillTarget = boxSlot;
                                    this.fillRemaining = Math.min(room, h.getCarried().getCount());
                                    this.captureFill(h);
                                }
                            }
                        }
                    }
                } else {
                    this.fillIndex++;
                }
            }
        }
    }

    static int[] fillPlan(int[] counts, int room, int capacityLeft) {
        int exact = -1;
        int largestBelow = -1;
        int smallestAbove = -1;
        int half = -1;

        for (int i = 0; i < counts.length; i++) {
            int n = counts[i];
            if (n > 0) {
                if (n == room) {
                    if (exact < 0) {
                        exact = i;
                    }
                } else if (n < room) {
                    if (largestBelow < 0 || n > counts[largestBelow]) {
                        largestBelow = i;
                    }
                } else {
                    if (smallestAbove < 0 || n < counts[smallestAbove]) {
                        smallestAbove = i;
                    }

                    if (half < 0 && (n + 1) / 2 == room) {
                        half = i;
                    }
                }
            }
        }

        if (exact >= 0) {
            return new int[]{exact, 0};
        } else if (room >= capacityLeft && smallestAbove >= 0) {
            return new int[]{smallestAbove, 0};
        } else if (room < capacityLeft && half >= 0) {
            return new int[]{half, 1};
        } else {
            return largestBelow >= 0 ? new int[]{largestBelow, 0} : new int[]{smallestAbove, 0};
        }
    }

    private void captureFill(AbstractContainerMenu menu) {
        this.fillExpectedSource = menu.getSlot(this.fillSource).getItem().copy();
        this.fillExpectedTarget = menu.getSlot(this.fillTarget).getItem().copy();
    }

    private void continueFill(AbstractContainerMenu menu) {
        if (ItemStack.matches(this.fillExpectedSource, menu.getSlot(this.fillSource).getItem())
            && ItemStack.matches(this.fillExpectedTarget, menu.getSlot(this.fillTarget).getItem())) {
            if (this.fillRemaining > 0) {
                ItemStack cursor = menu.getCarried();
                ItemStack target = menu.getSlot(this.fillTarget).getItem();
                if (cursor.isEmpty() || !target.isEmpty() && !ItemStack.isSameItemSameComponents(cursor, target)) {
                    this.warning("Fill cursor no longer matches the destination.", new Object[0]);
                    this.toggle();
                    return;
                }

                int before = cursor.getCount();
                int capacityLeft = menu.getSlot(this.fillTarget).getMaxStackSize(cursor) - target.getCount();
                int button = fillButton(this.fillRemaining, before, capacityLeft);
                if (!this.click(menu, this.fillTarget, button, ContainerInput.PICKUP)) {
                    return;
                }

                int placed = before - menu.getCarried().getCount();
                if (placed <= 0 || placed > this.fillRemaining) {
                    this.warning("Shulker fill made no progress.", new Object[0]);
                    this.toggle();
                    return;
                }

                this.fillRemaining -= placed;
            } else if (!menu.getCarried().isEmpty()) {
                if (!menu.getSlot(this.fillSource).getItem().isEmpty()) {
                    this.warning("Fill return slot is occupied.", new Object[0]);
                    this.toggle();
                    return;
                }

                if (!this.click(menu, this.fillSource, 0, ContainerInput.PICKUP)) {
                    return;
                }
            }

            this.captureFill(menu);
            if (this.fillRemaining == 0 && menu.getCarried().isEmpty()) {
                this.fillSource = -1;
            }
        } else {
            this.warning("Fill slots changed. Inspect the cursor before restarting.", new Object[0]);
            this.toggle();
        }
    }

    private void handleBreak() {
        BlockPos pos = (BlockPos)this.placePos.get();
        if (this.shulkerCountBefore < 0) {
            this.shulkerCountBefore = this.countFilledShulkerInv();
        }

        if (!(this.mc.level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock)) {
            this.dbg("Shulker broken.");
            this.startGoal(new GoalBlock(pos));
            this.state = KitMaker.State.WAIT_PICKUP;
            this.timer = (Integer)this.breakDelay.get();
        } else {
            this.faceBlock(pos);
            if (this.stateTicks == 0) {
                this.mc.gameMode.startDestroyBlock(pos, Direction.UP);
            } else {
                this.mc.gameMode.continueDestroyBlock(pos, Direction.UP);
            }

            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            if (this.timedOut(400)) {
                this.warning("Could not break shulker. Disabling.", new Object[0]);
                this.toggle();
            }
        }
    }

    private void handleWaitPickup() {
        if (this.countFilledShulkerInv() > this.shulkerCountBefore) {
            this.cancelBaritone();
            this.dbg("Picked up filled shulker.");
            this.state = KitMaker.State.ANVIL_NAV;
        } else {
            if (!this.isPathing()) {
                this.startGoal(new GoalBlock((BlockPos)this.placePos.get()));
            }

            if (this.timedOut(300)) {
                this.warning("Failed to pick up the broken shulker. Disabling.", new Object[0]);
                this.toggle();
            }
        }
    }

    private void handleAnvilRename() {
        if (!(this.session.menu() instanceof AnvilMenu anvil)) {
            if (this.timedOut(40)) {
                this.retryOpen(KitMaker.State.ANVIL_OPEN);
            }
        } else {
            this.openRetries = 0;
            switch (this.anvilStep) {
                case 0:
                    if (this.isFilledShulker(anvil.getSlot(0).getItem())) {
                        this.anvilStep = 1;
                        return;
                    }

                    int slot = this.findFilledShulkerSlot(anvil, 3, anvil.slots.size());
                    if (slot == -1) {
                        this.warning("No filled shulker to rename.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    if (!this.click(anvil, slot, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    this.anvilStep = 1;
                    break;
                case 1:
                    ItemStack input = anvil.getSlot(0).getItem();
                    if (!this.isFilledShulker(input)) {
                        return;
                    }

                    if (!this.acceptedKitName.isEmpty()
                        && !this.acceptedKitName.equals(input.getHoverName().getString())
                        && (this.mc.player.experienceLevel >= 1 || this.mc.player.getAbilities().instabuild)) {
                        if (!AnvilNamePolicy.valid(this.acceptedKitName)) {
                            this.warning("Invalid kit name.", new Object[0]);
                            this.toggle();
                            return;
                        }

                        this.session.awaitResult(2);
                        if (!this.session.sendRequest(() -> this.mc.player.connection.send(new ServerboundRenameItemPacket(this.acceptedKitName)))) {
                            return;
                        }

                        anvil.setItemName(this.acceptedKitName);
                        this.anvilStep = 2;
                        this.timer = BepSettings.containerClickDelay();
                        break;
                    }

                    if (!this.acceptedKitName.isEmpty() && !this.acceptedKitName.equals(input.getHoverName().getString())) {
                        this.warning("No XP for rename; keeping the original name.", new Object[0]);
                    }

                    if (!this.click(anvil, 0, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    this.anvilStep = 3;
                    return;
                case 2:
                    ItemStack output = anvil.getSlot(2).getItem();
                    Component name = (Component)output.get(DataComponents.CUSTOM_NAME);
                    boolean expectedName = StringUtil.isBlank(this.acceptedKitName)
                        ? name == null
                        : name != null && this.acceptedKitName.equals(name.getString());
                    if (!this.session.resultApplied(1, this.isFilledShulker(output) && expectedName)) {
                        return;
                    }

                    if (!canAffordRename(this.mc.player.getAbilities().instabuild, this.mc.player.experienceLevel, anvil.getCost())) {
                        this.warning("Rename costs %s levels; keeping the original name.", new Object[]{anvil.getCost()});
                        if (!this.click(anvil, 0, 0, ContainerInput.QUICK_MOVE)) {
                            return;
                        }

                        this.anvilStep = 3;
                        return;
                    }

                    this.namedOutput = output.copy();
                    if (!this.click(anvil, 2, 0, ContainerInput.QUICK_MOVE)) {
                        return;
                    }

                    if (!anvil.getSlot(0).getItem().isEmpty()) {
                        this.warning("No room for the named shulker.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    this.anvilStep = 3;
                    break;
                case 3:
                    if (!this.namedOutput.isEmpty()) {
                        boolean found = false;

                        for (int slotx = 3; slotx < anvil.slots.size(); slotx++) {
                            if (ItemStack.isSameItemSameComponents(this.namedOutput, anvil.getSlot(slotx).getItem())) {
                                found = true;
                                break;
                            }
                        }

                        if (!found) {
                            this.warning("Named shulker did not reach the inventory.", new Object[0]);
                            this.toggle();
                            return;
                        }
                    }

                    if (!this.session.close()) {
                        return;
                    }

                    this.namedOutput = ItemStack.EMPTY;
                    this.finishKit();
            }
        }
    }

    private void handleOutputDeposit() {
        if (this.timedOut(this.stuckTimeout())) {
            this.warning("Stuck depositing to output. Disabling.", new Object[0]);
            this.toggle();
        } else {
            AbstractContainerMenu h = this.openContainerHandler();
            if (h == null) {
                if (this.timedOut(40)) {
                    this.retryOpen(KitMaker.State.OUTPUT_OPEN);
                }
            } else {
                int cont = this.containerSlotCount(h);
                int slot = this.findFilledShulkerSlot(h, cont, h.slots.size());
                if (slot == -1) {
                    if (this.session.close()) {
                        this.dbg("Kit deposited to output. (" + this.kitsMade + " total)");
                        if ((Integer)this.maxKits.get() > 0 && this.kitsMade >= (Integer)this.maxKits.get()) {
                            this.info("Reached target of %s kits.", new Object[]{this.maxKits.get()});
                            this.state = KitMaker.State.DONE;
                        } else {
                            this.kitIndex = 0;
                            this.resetCandidateState();
                            this.state = KitMaker.State.GATHER_NEXT;
                        }
                    }
                } else {
                    boolean hasRoom = false;

                    for (int i = 0; i < cont; i++) {
                        if (h.getSlot(i).getItem().isEmpty()) {
                            hasRoom = true;
                            break;
                        }
                    }

                    if (!hasRoom) {
                        this.warning("Output chest is full. Stopping.", new Object[0]);
                        if (this.session.close()) {
                            this.state = KitMaker.State.DONE;
                        }
                    } else if (this.click(h, slot, 0, ContainerInput.QUICK_MOVE)) {
                        this.timer = BepSettings.containerClickDelay();
                    }
                }
            }
        }
    }

    private void handleDone() {
        this.cancelBaritone();
        this.info("KitMaker finished. Made %s kit(s).", new Object[]{this.kitsMade});
        this.toggle();
    }

    private void advanceKitItem() {
        this.kitIndex++;
        this.resetCandidateState();
        this.state = KitMaker.State.GATHER_NEXT;
    }

    private void nextCandidate() {
        this.candidateIdx++;
    }

    private void resetCandidateState() {
        this.candidatesLoaded = false;
        this.candidates.clear();
        this.candidateIdx = 0;
    }

    private void finishKit() {
        this.kitsMade++;
        this.state = KitMaker.State.OUTPUT_NAV;
    }

    private String describeEntry() {
        if (this.kitIndex < this.gatherNeeds.size()) {
            return this.gatherNeeds.get(this.kitIndex).label();
        } else {
            return this.curItem != null ? BuiltInRegistries.ITEM.getKey(this.curItem).toString() : Lang.tr("item");
        }
    }

    private String describe(KitMaker.KitEntry e) {
        String id = BuiltInRegistries.ITEM.getKey(e.item).getPath();
        return e.enchants.isEmpty() ? id : Lang.f("%s (enchanted)", id);
    }

    public WWidget getWidget(GuiTheme theme) {
        this.guiTheme = theme;
        this.rootList = theme.verticalList();
        this.buildWidget();
        return this.rootList;
    }

    private void buildWidget() {
        if (this.rootList != null && this.guiTheme != null) {
            GuiTheme theme = this.guiTheme;
            this.rootList.clear();
            WHorizontalList top = (WHorizontalList)this.rootList.add(theme.horizontalList()).expandX().widget();
            WButton scan = (WButton)top.add(theme.button(this.scanArmed ? "Scanning... open a shulker" : "Scan shulker preset")).widget();
            top.add(theme.label(this.scanArmed ? "Open a shulker now" : this.presetSummary()));
            scan.action = () -> {
                if (this.scanArmed) {
                    this.disarmScan();
                } else {
                    this.armScan();
                }

                this.buildWidget();
            };
            if (this.kit.isEmpty()) {
                this.rootList.add(theme.label("No preset yet - click Scan, then open a full shulker to copy its contents."));
            } else {
                this.rootList.add(new KitMaker.WKitPreview());
            }

            this.rootList.invalidate();
        }
    }

    private ItemStack buildDisplayStack(KitMaker.KitEntry e) {
        ItemStack ds = e.sample != null ? e.sample.copy() : new ItemStack(e.item);
        ds.setCount(Math.max(1, e.count));
        return ds;
    }

    private String tooltipFor(KitMaker.KitEntry e) {
        StringBuilder sb = new StringBuilder();
        sb.append(e.count).append("x ").append(BuiltInRegistries.ITEM.getKey(e.item).getPath());

        for (KitMaker.EnchPair p : e.enchants) {
            sb.append(", ").append(p.id().replace("minecraft:", "")).append(" ").append(p.level());
        }

        return sb.toString();
    }

    private String presetSummary() {
        return this.kit.isEmpty() ? "No preset" : Lang.f("Preset: %s slot(s)", this.kit.size());
    }

    private void armScan() {
        if (!this.scanArmed) {
            this.scanArmed = true;
            this.scanTicks = 0;
            MeteorClient.EVENT_BUS.subscribe(this.scanHandler);
            this.info("Scan armed - open the shulker you want to copy as the kit preset.", new Object[0]);
        }
    }

    private void disarmScan() {
        if (this.scanArmed) {
            this.scanArmed = false;
            MeteorClient.EVENT_BUS.unsubscribe(this.scanHandler);
        }
    }

    private void tickScan() {
        if (this.scanArmed && this.mc.player != null) {
            if (this.mc.player.containerMenu instanceof ShulkerBoxMenu ssh) {
                this.scanTicks++;
                if (this.scanTicks < 4) {
                    return;
                }

                List<KitMaker.KitEntry> scanned = new ArrayList<>();
                int cont = Math.min(27, ssh.slots.size());

                for (int i = 0; i < cont; i++) {
                    ItemStack s = ssh.getSlot(i).getItem();
                    if (!s.isEmpty()) {
                        scanned.add(this.makeEntry(i, s.copy(), s.getCount()));
                    }
                }

                if (!scanned.isEmpty()) {
                    this.kit.clear();
                    this.kit.addAll(scanned);
                    this.disarmScan();
                    this.buildWidget();
                    this.info("Captured kit preset: %s slot(s).", new Object[]{this.kit.size()});
                } else if (this.scanTicks > 20) {
                    this.disarmScan();
                    this.buildWidget();
                    this.warning("That shulker is empty - kit preset unchanged.", new Object[0]);
                }
            } else {
                this.scanTicks = 0;
            }
        }
    }

    private KitMaker.KitEntry makeEntry(int slot, ItemStack rep, int count) {
        return new KitMaker.KitEntry(slot, rep.getItem(), count, readEnchants(rep), ItemSignature.of(rep), rep.copy());
    }

    private static List<KitMaker.EnchPair> readEnchants(ItemStack s) {
        ItemEnchantments ench = s.getItem() == Items.ENCHANTED_BOOK
            ? (ItemEnchantments)s.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)
            : s.getEnchantments();
        List<KitMaker.EnchPair> out = new ArrayList<>();

        for (Entry<Holder<Enchantment>> e : ench.entrySet()) {
            String id = ((Holder)e.getKey()).getRegisteredName();
            if (id != null && !id.isEmpty()) {
                out.add(new KitMaker.EnchPair(id, e.getIntValue()));
            }
        }

        return out;
    }

    private static List<String> enchPartsOf(List<KitMaker.EnchPair> enchants) {
        List<String> parts = new ArrayList<>();

        for (KitMaker.EnchPair p : enchants) {
            parts.add(p.id() + "=" + p.level());
        }

        return parts;
    }

    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        ListTag preset = new ListTag();

        for (KitMaker.KitEntry e : this.kit) {
            CompoundTag c = new CompoundTag();
            c.putString("id", BuiltInRegistries.ITEM.getKey(e.item).toString());
            c.putInt("count", e.count);
            c.putInt("slot", e.slot);
            ListTag ench = new ListTag();

            for (KitMaker.EnchPair p : e.enchants) {
                CompoundTag ec = new CompoundTag();
                ec.putString("id", p.id());
                ec.putInt("lvl", p.level());
                ench.add(ec);
            }

            c.put("ench", ench);
            preset.add(c);
        }

        tag.put("preset", preset);
        return tag;
    }

    public Module fromTag(CompoundTag tag) {
        super.fromTag(tag);
        this.kit.clear();
        tag.getList("preset").ifPresent(preset -> {
            for (int i = 0; i < preset.size(); i++) {
                int idx = i;
                preset.getCompound(i).ifPresent(c -> {
                    Identifier id = Identifier.tryParse(c.getString("id").orElse(""));
                    int count = c.getInt("count").orElse(0);
                    int slot = c.getInt("slot").orElse(idx);
                    if (id != null && count > 0) {
                        Item item = (Item)BuiltInRegistries.ITEM.getValue(id);
                        if (item != Items.AIR) {
                            List<KitMaker.EnchPair> enchants = new ArrayList<>();
                            c.getList("ench").ifPresent(el -> {
                                for (int j = 0; j < el.size(); j++) {
                                    el.getCompound(j).ifPresent(ec -> {
                                        String eid = ec.getString("id").orElse("");
                                        int lvl = ec.getInt("lvl").orElse(0);
                                        if (!eid.isEmpty() && lvl > 0) {
                                            enchants.add(new KitMaker.EnchPair(eid, lvl));
                                        }
                                    });
                                }
                            });
                            String sig = ItemSignature.format(id.toString(), enchPartsOf(enchants));
                            this.kit.add(new KitMaker.KitEntry(slot, item, count, enchants, sig, null));
                        }
                    }
                });
            }
        });
        return this;
    }

    private boolean isShulkerBox(Item item) {
        return item instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
    }

    private boolean isEmptyShulker(ItemStack s) {
        if (!this.isShulkerBox(s.getItem())) {
            return false;
        } else {
            ItemContainerContents c = (ItemContainerContents)s.get(DataComponents.CONTAINER);
            return c == null || !c.nonEmptyItems().iterator().hasNext();
        }
    }

    private boolean isFilledShulker(ItemStack s) {
        if (!this.isShulkerBox(s.getItem())) {
            return false;
        } else {
            ItemContainerContents c = (ItemContainerContents)s.get(DataComponents.CONTAINER);
            return c != null && c.nonEmptyItems().iterator().hasNext();
        }
    }

    private boolean shulkerItemHasSig(ItemStack box, String sig) {
        for (ItemStack nested : ShulkerDataParser.parseShulkerContentsAsList(box)) {
            if (!nested.isEmpty() && sig.equals(ItemSignature.of(nested))) {
                return true;
            }
        }

        return false;
    }

    private static String sigOf(ItemStack s) {
        return s != null && !s.isEmpty() ? ItemSignature.of(s) : "";
    }

    private int countInvSig(String sig) {
        int total = 0;

        for (ItemStack s : ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain()) {
            if (!s.isEmpty() && sig.equals(ItemSignature.of(s))) {
                total += s.getCount();
            }
        }

        return total;
    }

    private int countAnyShulkerInv() {
        int n = 0;

        for (ItemStack s : ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain()) {
            if (this.isShulkerBox(s.getItem())) {
                n += s.getCount();
            }
        }

        return n;
    }

    private int countFilledShulkerInv() {
        int n = 0;

        for (ItemStack s : ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain()) {
            if (this.isFilledShulker(s)) {
                n += s.getCount();
            }
        }

        return n;
    }

    private boolean ensureHotbar(FindItemResult item) {
        if (item.getHand() != null || item.isHotbar()) {
            return true;
        } else if (GrimUtils.inventoryClickClean()
            && this.mc.player.containerMenu == this.mc.player.inventoryMenu
            && this.mc.player.inventoryMenu.getCarried().isEmpty()) {
            int hotbar = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
            if (!this.session.bind(this.mc.player.inventoryMenu, false)) {
                return false;
            } else {
                this.session.click(item.slot(), hotbar, ContainerInput.SWAP);
                this.session.release();
                return false;
            }
        } else {
            return false;
        }
    }

    private int findSigSlot(AbstractContainerMenu h, int from, int to, String sig) {
        for (int i = from; i < to; i++) {
            ItemStack s = h.getSlot(i).getItem();
            if (!s.isEmpty() && sig.equals(ItemSignature.of(s))) {
                return i;
            }
        }

        return -1;
    }

    private int findFilledShulkerSlot(AbstractContainerMenu h, int from, int to) {
        for (int i = from; i < to; i++) {
            if (this.isFilledShulker(h.getSlot(i).getItem())) {
                return i;
            }
        }

        return -1;
    }

    private int findShulkerInPlayer(AbstractContainerMenu h, int cont) {
        for (int i = cont; i < h.slots.size(); i++) {
            if (this.isShulkerBox(h.getSlot(i).getItem().getItem())) {
                return i;
            }
        }

        return -1;
    }

    private AbstractContainerMenu openContainerHandler() {
        AbstractContainerMenu menu = this.session.menu();
        if (menu != null && menu != this.mc.player.inventoryMenu && menu.slots.size() >= 37) {
            this.openRetries = 0;
            return menu;
        } else {
            return null;
        }
    }

    private boolean click(AbstractContainerMenu menu, int slot, int button, ContainerInput action) {
        ItemStack before = menu.getSlot(slot).getItem().copy();
        if (this.session.menu() != menu || !this.session.click(slot, button, action)) {
            return false;
        } else if (action == ContainerInput.QUICK_MOVE && ItemStack.matches(before, menu.getSlot(slot).getItem())) {
            this.warning("Container transfer made no progress. Free inventory space before restarting.", new Object[0]);
            this.toggle();
            return false;
        } else {
            this.stateTicks = 0;
            this.timer = BepSettings.containerClickDelay();
            return true;
        }
    }

    static int fillButton(int remaining, int carried, int capacityLeft) {
        return carried > remaining && remaining < capacityLeft ? 1 : 0;
    }

    static boolean canAffordRename(boolean creative, int levels, int cost) {
        return creative || levels >= cost;
    }

    private int containerSlotCount(AbstractContainerMenu h) {
        return h.slots.size() - 36;
    }

    private void reindexOpenContainer(BlockPos pos) {
        if (pos != null && this.mc.player != null && this.mc.level != null) {
            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            if (data != null) {
                TrackedContainer tc = data.getContainer(pos, this.dimension());
                if (tc != null) {
                    AbstractContainerMenu h = this.session.menu();
                    if (h != null && h.slots.size() >= 37) {
                        int cont = this.containerSlotCount(h);
                        List<ItemStack> contents = new ArrayList<>();

                        for (int i = 0; i < cont; i++) {
                            ItemStack s = h.getSlot(i).getItem();
                            if (!s.isEmpty()) {
                                contents.add(s.copy());
                            }
                        }

                        tc.updateContents(contents);
                    }
                }
            }
        }
    }

    private String dimension() {
        return this.mc.level.dimension().identifier().toString();
    }

    private void buildGatherNeeds() {
        this.gatherNeeds.clear();
        LinkedHashMap<String, int[]> sums = new LinkedHashMap<>();
        Map<String, Item> items = new HashMap<>();
        Map<String, String> labels = new HashMap<>();

        for (KitMaker.KitEntry e : this.kit) {
            sums.computeIfAbsent(e.signature, k -> new int[1])[0] += e.count;
            items.putIfAbsent(e.signature, e.item);
            labels.putIfAbsent(e.signature, this.describe(e));
        }

        for (java.util.Map.Entry<String, int[]> en : sums.entrySet()) {
            this.gatherNeeds.add(new KitMaker.GatherNeed(items.get(en.getKey()), en.getKey(), en.getValue()[0], labels.get(en.getKey())));
        }
    }

    private boolean withinRange(BlockPos pos) {
        int r = (Integer)this.maxContainerRange.get();
        return r <= 0 ? true : this.mc.player.blockPosition().distSqr(pos) <= (double)r * r;
    }

    private BlockPos findNearestPlacePos() {
        BlockPos origin = this.mc.player.blockPosition();
        Vec3 eye = this.mc.player.getEyePosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = 2; dy >= -2; dy--) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (this.isValidPlaceSpot(pos)) {
                        double d = eye.distanceToSqr(Vec3.atCenterOf(pos));
                        if (d <= 16.0 && d < bestDist) {
                            bestDist = d;
                            best = pos;
                        }
                    }
                }
            }
        }

        return best;
    }

    private boolean isValidPlaceSpot(BlockPos pos) {
        if (this.mc.level != null && this.mc.player != null) {
            BlockPos feet = this.mc.player.blockPosition();
            if (pos.equals(feet) || pos.equals(feet.above()) || pos.equals(feet.below())) {
                return false;
            } else if (!this.mc.level.getBlockState(pos).canBeReplaced()) {
                return false;
            } else if (!this.mc.level.getBlockState(pos.above()).canBeReplaced()) {
                return false;
            } else {
                return this.mc.level.getBlockState(pos.below()).canBeReplaced() ? false : PlacementUtils.canPlace(pos, true);
            }
        } else {
            return false;
        }
    }

    private boolean interactBlockSmooth(BlockPos pos) {
        this.cancelBaritone();
        ContainerSession.stopMovement();
        if (!InventoryAutomation.get().clean()) {
            return false;
        } else {
            BlockHitResult face = PlacementUtils.getAirPlaceHit(pos, Math.min(4.0, this.mc.player.blockInteractionRange()));
            if (face == null) {
                return false;
            } else {
                float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), face.getLocation());
                RotationUtils rotations = RotationUtils.getInstance();
                if (rotations.setRotationFull(this, 35, aim[0], aim[1], BepSettings.aimTurnSpeed())
                    && rotations.isRotating()
                    && rotations.isAlignedFor(this, 3.0)
                    && GrimUtils.sentAimHitsBlock(pos)) {
                    BlockHitResult hit = new BlockHitResult(face.getLocation(), face.getDirection(), pos, false);
                    MenuType<?> type = ContainerSession.typeAt(pos);
                    if (type != null && this.session.beginOpen(pos, candidate -> candidate == type)) {
                        boolean sent = this.session.interact(() -> {
                            this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit);
                            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        });
                        rotations.release(this);
                        return sent;
                    } else {
                        return false;
                    }
                } else {
                    return false;
                }
            }
        }
    }

    private boolean openOrFallThrough(BlockPos pos) {
        if (this.session.active()) {
            return this.session.menu() != null ? true : this.timedOut(40) && this.session.abandon();
        } else if (this.mc.player.containerMenu != this.mc.player.inventoryMenu) {
            this.closeOpenContainer();
            return false;
        } else if (this.interactBlockSmooth(pos)) {
            this.stateTicks = 0;
            return false;
        } else if (!this.timedOut(40)) {
            return false;
        } else {
            RotationUtils.getInstance().release(this);
            return true;
        }
    }

    private boolean closeOpenContainer() {
        this.session.abandon();
        return !this.session.active()
                && this.mc.player.containerMenu != this.mc.player.inventoryMenu
                && !this.session.bind(this.mc.player.containerMenu, false)
            ? false
            : this.session.close();
    }

    private void faceBlock(BlockPos pos) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), Vec3.atCenterOf(pos));
        this.mc.player.setYRot(rot[0]);
        this.mc.player.setXRot(rot[1]);
    }

    private boolean reached(BlockPos target) {
        if (target == null) {
            return true;
        } else {
            IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (b == null) {
                return true;
            } else {
                double dist = this.mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(target));
                if (dist <= 4.0) {
                    this.cancelBaritone();
                    return true;
                } else {
                    if (!b.getPathingBehavior().isPathing() && !b.getCustomGoalProcess().isActive()) {
                        b.getCustomGoalProcess().setGoalAndPath(new GoalNear(target, 2));
                    }

                    return false;
                }
            }
        }
    }

    private boolean arriveAt(BlockPos target) {
        if (this.reached(target)) {
            return true;
        } else {
            if (this.timedOut(BepSettings.navTimeout())) {
                this.warning("Could not reach %s. Disabling.", new Object[]{target.toShortString()});
                this.toggle();
            }

            return false;
        }
    }

    private void startGoal(GoalBlock goal) {
        IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
        if (b != null) {
            b.getCustomGoalProcess().setGoalAndPath(goal);
        }
    }

    private boolean isPathing() {
        IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
        return b != null && (b.getPathingBehavior().isPathing() || b.getCustomGoalProcess().isActive());
    }

    private void cancelBaritone() {
        try {
            IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (b != null && (b.getPathingBehavior().isPathing() || b.getCustomGoalProcess().isActive())) {
                b.getPathingBehavior().cancelEverything();
            }
        } catch (Exception var2) {
        }
    }

    private void retryOpen(KitMaker.State openState) {
        if (this.openRetries + 1 > 8) {
            this.warning("Container won't open (block gone?). Stopping.", new Object[0]);
            this.state = KitMaker.State.DONE;
        } else if (this.closeOpenContainer()) {
            this.openRetries++;
            this.state = openState;
            this.timer = BepSettings.containerClickDelay();
        }
    }

    private boolean timedOut(int ticks) {
        return this.stateTicks > ticks;
    }

    private int stuckTimeout() {
        return 500;
    }

    private void dbg(String msg) {
        if (BepSettings.debug()) {
            this.info(msg, new Object[0]);
        }
    }

    private record EnchPair(String id, int level) {
    }

    private record GatherNeed(Item item, String signature, int count, String label) {
    }

    private static final class KitEntry {
        final int slot;
        final Item item;
        final int count;
        final List<KitMaker.EnchPair> enchants;
        final String signature;
        final ItemStack sample;

        KitEntry(int slot, Item item, int count, List<KitMaker.EnchPair> enchants, String signature, ItemStack sample) {
            this.slot = slot;
            this.item = item;
            this.count = count;
            this.enchants = enchants;
            this.signature = signature;
            this.sample = sample;
        }
    }

    private class ScanHandler {
        private ScanHandler() {
        }

        @EventHandler
        private void onTick(Post event) {
            KitMaker.this.tickScan();
        }
    }

    private static enum State {
        IDLE,
        GATHER_NEXT,
        GATHER_NAV,
        GATHER_OPEN,
        GATHER_TAKE,
        BORROW_PLACE_NAV,
        BORROW_PLACE,
        BORROW_WAIT_PLACE,
        BORROW_OPEN,
        BORROW_LOOT,
        BORROW_BREAK,
        BORROW_PICKUP,
        BORROW_RETURN_NAV,
        BORROW_RETURN_OPEN,
        BORROW_RETURN_DEPOSIT,
        FETCH_NAV,
        FETCH_OPEN,
        FETCH_TAKE,
        PLACE_NAV,
        PLACE,
        WAIT_PLACE,
        FILL_NAV,
        FILL_OPEN,
        FILL_DEPOSIT,
        BREAK,
        WAIT_PICKUP,
        ANVIL_NAV,
        ANVIL_OPEN,
        ANVIL_RENAME,
        OUTPUT_NAV,
        OUTPUT_OPEN,
        OUTPUT_DEPOSIT,
        DONE;

        private State() {
        }
    }

    private class WKitPreview extends WWidget {
        private static final int SLOT = 18;

        private WKitPreview() {
        }

        protected void onCalculateSize() {
            this.width = this.theme.scale(162.0);
            this.height = this.theme.scale(54.0);
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            KitMaker.KitEntry[] map = new KitMaker.KitEntry[27];

            for (KitMaker.KitEntry e : KitMaker.this.kit) {
                if (e.slot >= 0 && e.slot < 27) {
                    map[e.slot] = e;
                }
            }

            double cell = this.theme.scale(18.0);
            double pad = this.theme.scale(1.0);
            float itemScale = (float)this.theme.scale(1.0);
            String hover = null;

            for (int i = 0; i < 27; i++) {
                double sx = this.x + i % 9 * cell;
                double sy = this.y + i / 9 * cell;
                renderer.quad(sx, sy, cell, cell, KitMaker.SLOT_BORDER);
                renderer.quad(sx + pad, sy + pad, cell - pad * 2.0, cell - pad * 2.0, KitMaker.SLOT_FACE);
                KitMaker.KitEntry ex = map[i];
                if (ex != null) {
                    ItemStack stack = KitMaker.this.buildDisplayStack(ex);
                    int ix = (int)(sx + pad);
                    int iy = (int)(sy + pad);
                    renderer.post(() -> renderer.item(stack, ix, iy, itemScale, true));
                    if (mouseX >= sx && mouseX < sx + cell && mouseY >= sy && mouseY < sy + cell) {
                        hover = KitMaker.this.tooltipFor(ex);
                    }
                }
            }

            this.tooltip = hover;
        }
    }
}
