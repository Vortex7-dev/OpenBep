package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.Lang;
import bep.hax.util.MapUtil;
import bep.hax.util.NewChunkUtils;
import bep.hax.util.Utils;
import bep.hax.util.XaeroWaypointManager;
import bep.hax.util.stash.ContainerKind;
import bep.hax.util.stash.StashChunk;
import bep.hax.util.stash.StashScanner;
import bep.hax.util.stash.StashTuning;
import bep.hax.util.stash.StructureMarker;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.EntityAddedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.text.RunnableClickEvent;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent.ShowText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.Vec3;

public class StashFinder extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgDetection = this.settings.createGroup("Detection");
    private final SettingGroup sgAlerts = this.settings.createGroup("Alerts");
    private final SettingGroup sgPrivacy = this.settings.createGroup("Privacy");
    private final SettingGroup sgWaypoints = this.settings.createGroup("Waypoints");
    private final SettingGroup sgDiscord = this.settings.createGroup("Discord", false);
    private final SettingGroup sgRender = this.settings.createGroup("Render", false);
    private final Setting<Integer> minScore = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("min-score"))
                        .description(
                            "Score a base needs before it is announced. Shulkers and stasis pearls score highest, plain chests low; vanilla structure loot is subtracted first."
                        ))
                    .defaultValue(24))
                .min(1)
                .sliderRange(4, 120)
                .build()
        );
    private final Setting<Integer> minPlayerScore = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("min-player-evidence"))
                        .description(
                            "Score share that must come from player-only evidence (shulkers, stasis pearls, packed storage). Above 0 no vanilla structure can alert. 0 = off."
                        ))
                    .defaultValue(4))
                .min(0)
                .sliderRange(0, 40)
                .build()
        );
    private final Setting<Integer> minimumDistance = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("minimum-distance"))
                        .description("Ignore chunks closer than this to 0,0, where the spawn wasteland is nothing but abandoned junk."))
                    .defaultValue(1000))
                .min(0)
                .sliderRange(0, 50000)
                .build()
        );
    private final Setting<Integer> clusterRadius = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("cluster-radius"))
                        .description("Chunks within this radius of each other are one base: one waypoint, one alert, one row in the list. 5 = 80 blocks."))
                    .defaultValue(5))
                .min(1)
                .sliderRange(1, 32)
                .build()
        );
    private final Setting<Integer> alertDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("alert-delay"))
                        .description("Ticks a base must stop changing before it is announced, so one streaming in chunk by chunk gives one alert."))
                    .defaultValue(20))
                .min(0)
                .sliderRange(0, 100)
                .build()
        );
    private final Setting<Double> realertGrowth = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("re-alert-growth"))
                    .description("Announce a known base again only once it has grown this many times bigger. 0 = announce every base once."))
                .defaultValue(2.0)
                .min(0.0)
                .sliderRange(0.0, 5.0)
                .build()
        );
    private final Setting<Boolean> ignoreStructures = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("ignore-vanilla-structures"))
                        .description(
                            "Recognise vanilla structures (villages, temples, mansions, ancient cities, bastions, end cities) and subtract their generated loot before scoring."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> oldChunksOnly = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("old-chunks-only"))
                        .description(
                            "Only count chunks the server already had saved, ignoring ones generated as you loaded them. A fresh chunk has never had a player in it."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<StashFinder.FrameMode> frameMode = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("item-frames"))
                        .description(
                            "Maps: only frames holding a map, which nothing generates. All: every filled frame, including those in mansions and end ships."
                        ))
                    .defaultValue(StashFinder.FrameMode.Maps))
                .build()
        );
    private final Setting<Boolean> detectEnderPearls = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("stasis-pearls"))
                        .description("Count ender pearls still sitting where they were first seen seconds later; a thrown pearl has long since landed."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> detectNamedEntities = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("named-entities"))
                        .description("Count mobs and armour stands carrying a name tag."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<List<Block>> ignoredSupports = this.sgDetection
        .add(
            ((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)((meteordevelopment.meteorclient.settings.BlockListSetting.Builder)new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                            .name("ignored-support-blocks"))
                        .description(
                            "Ignore containers standing on these blocks. Empty by default: the structure filter does this job without blinding the module to common blocks."
                        ))
                    .defaultValue(List.of()))
                .build()
        );
    private final Setting<Boolean> chatAlerts = this.sgAlerts
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("chat"))
                        .description("Print a line in chat, with the breakdown on hover and the coordinates on click."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> toastAlerts = this.sgAlerts
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("toast"))
                        .description("Show a toast in the corner."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> soundAlerts = this.sgAlerts
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("sound"))
                        .description("Play a rising three-note chime."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> soundVolume = this.sgAlerts
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("sound-volume"))
                        .description("Volume of the chime."))
                    .defaultValue(1.0)
                    .min(0.0)
                    .sliderRange(0.0, 2.0)
                    .visible(this.soundAlerts::get))
                .build()
        );
    private final Setting<Integer> maxAlertsPerBatch = this.sgAlerts
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("max-alerts-per-batch"))
                        .description(
                            "Most bases announced at once when several come into range together. The rest are still recorded and get waypoints, summed up in one line."
                        ))
                    .defaultValue(3))
                .min(1)
                .sliderRange(1, 10)
                .build()
        );
    private final Setting<Boolean> hideCoordinates = this.sgPrivacy
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("hide-coordinates"))
                        .description("Hide coordinates in the main module widget."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> noCoordChat = this.sgPrivacy
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("no-coord-chat"))
                        .description("Never show coordinates in chat messages or toasts."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Keybind> openCoordListBind = this.sgPrivacy
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("open-coordinate-list"))
                        .description("Keybind to open the stash list."))
                    .defaultValue(Keybind.none()))
                .build()
        );
    private final Setting<Boolean> addWaypoints = this.sgWaypoints
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("add-waypoints"))
                            .description("Add Xaero waypoints for found bases."))
                        .defaultValue(true))
                    .visible(() -> Utils.XAERO_AVAILABLE))
                .build()
        );
    private final Setting<Boolean> tempWaypoints = this.sgWaypoints
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("temporary-waypoints"))
                            .description("Waypoints are removed when you disconnect."))
                        .defaultValue(false))
                    .visible(() -> Utils.XAERO_AVAILABLE && (Boolean)this.addWaypoints.get()))
                .build()
        );
    private final Setting<Boolean> useSymbols = this.sgWaypoints
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("use-symbols"))
                            .description("Name the waypoint after what actually carries the find, strongest first."))
                        .defaultValue(true))
                    .visible(() -> Utils.XAERO_AVAILABLE && (Boolean)this.addWaypoints.get()))
                .build()
        );
    private final Setting<Boolean> showQuantity = this.sgWaypoints
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("show-quantity"))
                            .description("Append the container count to the waypoint name."))
                        .defaultValue(true))
                    .visible(() -> Utils.XAERO_AVAILABLE && (Boolean)this.addWaypoints.get()))
                .build()
        );
    private final Setting<MapUtil.WpColor> waypointColor = this.sgWaypoints
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("waypoint-color"))
                            .description("Color of stash waypoints."))
                        .defaultValue(MapUtil.WpColor.Gold))
                    .visible(() -> Utils.XAERO_AVAILABLE && (Boolean)this.addWaypoints.get()))
                .build()
        );
    private final Setting<Boolean> discordEnabled = this.sgDiscord
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("discord-webhook"))
                        .description("Post alerts to the webhook configured in the BepHax tab."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> discordIncludeCoords = this.sgDiscord
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("include-coordinates"))
                            .description("Include coordinates in Discord messages. Anyone who can read that channel can read them too."))
                        .defaultValue(false))
                    .visible(this.discordEnabled::get))
                .build()
        );
    private final Setting<Boolean> discordIncludeBreakdown = this.sgDiscord
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("include-breakdown"))
                            .description("Include the container breakdown in Discord messages."))
                        .defaultValue(true))
                    .visible(this.discordEnabled::get))
                .build()
        );
    private final Setting<String> discordUsername = this.sgDiscord
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("webhook-username"))
                            .description("Name the webhook posts under."))
                        .defaultValue("StashFinder"))
                    .visible(this.discordEnabled::get))
                .build()
        );
    private final Setting<Boolean> renderTracer = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-tracer"))
                        .description("Render tracers to found bases."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<SettingColor> traceColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Color of stash tracers."))
                    .defaultValue(new SettingColor(255, 215, 0, 255))
                    .visible(this.renderTracer::get))
                .build()
        );
    private final Setting<Integer> traceArrivalDistance = this.sgRender
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("hide-at-distance")).description("Hide the tracer when within this distance."))
                        .defaultValue(16))
                    .min(1)
                    .sliderRange(1, 100)
                    .visible(this.renderTracer::get))
                .build()
        );
    private final Setting<Integer> traceMaxDistance = this.sgRender
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("max-trace-distance")).description("Maximum distance to render tracers and columns."))
                        .defaultValue(5000))
                    .min(100)
                    .sliderRange(100, 30000)
                    .visible(this::rendersPositions))
                .build()
        );
    private final Setting<Boolean> renderChunkColumn = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-column"))
                        .description("Render a vertical column at found bases."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<SettingColor> columnColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("column-color"))
                        .description("Color of the chunk column."))
                    .defaultValue(new SettingColor(255, 215, 0, 255))
                    .visible(this.renderChunkColumn::get))
                .build()
        );
    private final Setting<Keybind> clearTracesBind = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("clear-traces"))
                        .description("Keybind to clear all active tracers."))
                    .defaultValue(Keybind.none()))
                .build()
        );
    private static final String CATEGORY = "StashFinder";
    private static final Gson GSON = new GsonBuilder().create();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());
    private static final int PEARL_CONFIRM_TICKS = 60;
    private static final double PEARL_STATIONARY_RADIUS_SQ = 9.0;
    private static final int FRAME_SYNC_TICKS = 20;
    private static final int SAVE_INTERVAL_TICKS = 60;
    private static final int MAX_CLUSTER_CHUNKS = 128;
    private static final int MAX_CLUSTER_SPAN = 24;
    private static final int MAX_WAYPOINT_SYMBOLS = 4;
    private static final int CHIME_NOTES = 3;
    private static final int CHIME_SPACING_TICKS = 3;
    private final Map<StashFinder.TracerKey, Vec3> tracerPositions = new HashMap<>();
    private final Map<StashFinder.EntityKey, StashChunk> entityChunks = new HashMap<>();
    private final Cache<StashFinder.ChunkKey, StashChunk> pendingEntityChunks = Caffeine.newBuilder()
        .maximumSize(4096L)
        .expireAfterWrite(Duration.ofMinutes(10L))
        .build();
    private final Map<StashFinder.ChunkKey, Integer> dirtyStashes = new LinkedHashMap<>();
    private final Map<UUID, StashFinder.PendingPearl> pendingPearls = new HashMap<>();
    private final Map<UUID, StashFinder.PendingFrame> pendingFrames = new HashMap<>();
    private final Map<String, Long2ObjectOpenHashMap<StashChunk>> index = new HashMap<>();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final AtomicReference<StashFinder.PendingSave> pendingSave = new AtomicReference<>();
    private final Settings tuningSettings = new Settings();
    private final StashTuning tuning = new StashTuning();
    public List<StashChunk> chunks = new ArrayList<>();
    private boolean loaded = false;
    private File loadedFile;
    private boolean saveQueued = false;
    private int tickCounter;
    private int chimeStep = -1;
    private int chimeDelay;

    public StashFinder() {
        super(Bep.HUNT_CATEGORY, "stash-finder", "Finds player stashes and bases in the chunks the server sends, and tells them apart from vanilla structures.");
        SettingGroup storage = this.tuningSettings.createGroup("Storage");
        SettingGroup blocks = this.tuningSettings.createGroup("Blocks");
        SettingGroup entities = this.tuningSettings.createGroup("Entities");

        for (ContainerKind kind : ContainerKind.VALUES) {
            SettingGroup group = kind.entityBorne ? entities : (kind.storage ? storage : blocks);
            String slug = kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
            String label = kind.label.toLowerCase(Locale.ROOT);
            group.add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name(slug + "-points"))
                                .description(
                                    "Points for each of the "
                                        + label
                                        + " in a chunk"
                                        + (
                                            kind.playerOnly
                                                ? ". Nothing generates one, so every point is player evidence."
                                                : ". Player evidence only past what a recognised structure, or the ignore count below, explains."
                                        )
                                ))
                            .defaultValue(kind.weight))
                        .min(0)
                        .sliderRange(0, 30)
                        .onChanged(value -> this.tuning.setWeight(kind, value)))
                    .build()
            );
            group.add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name(slug + "-ignore"))
                                .description("Ignore this many " + label + " in every chunk before any of them count, whatever else stands there."))
                            .defaultValue(0))
                        .min(0)
                        .sliderRange(0, 48)
                        .onChanged(value -> this.tuning.setFree(kind, value)))
                    .build()
            );
        }
    }

    public void onActivate() {
        this.resetState();
    }

    public void onDeactivate() {
        if (this.saveQueued) {
            this.save();
        }

        this.pendingPearls.clear();
        this.pendingFrames.clear();
        this.dirtyStashes.clear();
        this.entityChunks.clear();
        this.pendingEntityChunks.invalidateAll();
        this.tracerPositions.clear();
    }

    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        tag.put("tuning", this.tuningSettings.toTag());
        return tag;
    }

    public Module fromTag(CompoundTag tag) {
        this.tuningSettings.fromTag(tag.getCompoundOrEmpty("tuning"));
        return super.fromTag(tag);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (this.saveQueued) {
            this.save();
        }

        this.resetState();
        this.tracerPositions.clear();
    }

    private void resetState() {
        this.chunks = new ArrayList<>();
        this.index.clear();
        this.loaded = false;
        this.loadedFile = null;
        this.saveQueued = false;
        this.tickCounter = 0;
        this.chimeStep = -1;
        this.entityChunks.clear();
        this.pendingEntityChunks.invalidateAll();
        this.pendingPearls.clear();
        this.pendingFrames.clear();
        this.dirtyStashes.clear();
        NewChunkUtils.reset();
        XaeroWaypointManager.resetCategoryTracking("StashFinder");
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            ChunkPos pos = event.chunk().getPos();
            if (!this.tooCloseToSpawn(pos)) {
                this.ensureLoaded();
                if (this.loaded) {
                    if (!(Boolean)this.oldChunksOnly.get() || !NewChunkUtils.isFreshlyGenerated(event.chunk())) {
                        String dimension = this.getCurrentDimension();
                        StashFinder.ChunkKey key = new StashFinder.ChunkKey(dimension, pos.x(), pos.z());
                        StashChunk scan = new StashChunk(pos);
                        scan.dimension = dimension;
                        StashScanner.scan(event.chunk(), scan, (List<Block>)this.ignoredSupports.get(), (Boolean)this.ignoreStructures.get(), this.tuning);
                        StashChunk existing = this.find(dimension, pos);
                        StashChunk entitySource = existing != null ? existing : (StashChunk)this.pendingEntityChunks.getIfPresent(key);
                        if (entitySource != null) {
                            scan.copyEntityCountsFrom(entitySource);
                        }

                        long now = System.currentTimeMillis();
                        if (existing != null) {
                            existing.lastSeen = now;
                            if (!existing.countsEqual(scan)) {
                                existing.adoptScan(scan);
                                this.saveSoon();
                                this.markDirty(existing);
                            }
                        } else {
                            scan.firstSeen = entitySource != null && entitySource.firstSeen > 0L ? entitySource.firstSeen : now;
                            scan.lastSeen = now;
                            if (!this.isWorthRecording(scan)) {
                                if (scan.getTotal() > 0) {
                                    this.pendingEntityChunks.put(key, scan);
                                    this.indexEntities(scan);
                                } else {
                                    this.pendingEntityChunks.invalidate(key);
                                }
                            } else {
                                this.store(scan);
                                this.pendingEntityChunks.invalidate(key);
                                this.saveSoon();
                                this.markDirty(scan);
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onEntityAdded(EntityAddedEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            Entity entity = event.entity;
            if (entity.level() == this.mc.level) {
                ItemFrame frame = entity instanceof ItemFrame f && this.frameMode.get() != StashFinder.FrameMode.Off ? f : null;
                ContainerKind kind = frame == null ? this.entityKind(entity) : null;
                if (frame != null || kind != null) {
                    ChunkPos pos = ChunkPos.containing(entity.blockPosition());
                    if (!this.tooCloseToSpawn(pos)) {
                        if (!(Boolean)this.oldChunksOnly.get() || !NewChunkUtils.isKnownFreshlyGenerated(pos, this.mc.level.dimension())) {
                            this.ensureLoaded();
                            if (this.loaded) {
                                String dimension = this.getCurrentDimension();
                                if (frame != null) {
                                    this.pendingFrames.put(entity.getUUID(), new StashFinder.PendingFrame(frame, pos, dimension, this.tickCounter + 20));
                                } else if (kind == ContainerKind.STASIS_PEARL) {
                                    this.pendingPearls
                                        .put(
                                            entity.getUUID(),
                                            new StashFinder.PendingPearl(entity, entity.position(), pos, dimension, this.tickCounter + 60)
                                        );
                                } else {
                                    this.addEntityHit(entity.getUUID(), pos, dimension, kind);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private ContainerKind entityKind(Entity entity) {
        if (entity instanceof ThrownEnderpearl) {
            return this.detectEnderPearls.get() ? ContainerKind.STASIS_PEARL : null;
        } else {
            return this.detectNamedEntities.get() && entity instanceof LivingEntity living && !(entity instanceof Player) && living.hasCustomName()
                ? ContainerKind.NAMED_ENTITY
                : null;
        }
    }

    private ContainerKind frameKind(ItemFrame frame) {
        ItemStack item = frame.getItem();
        if (item.isEmpty()) {
            return null;
        } else if (item.has(DataComponents.MAP_ID)) {
            return ContainerKind.MAP_FRAME;
        } else if (Block.byItem(item.getItem()) instanceof ShulkerBoxBlock) {
            return ContainerKind.FRAMED_SHULKER;
        } else {
            return this.frameMode.get() == StashFinder.FrameMode.All ? ContainerKind.ITEM_FRAME : null;
        }
    }

    private void addEntityHit(UUID id, ChunkPos pos, String dimension, ContainerKind kind) {
        if (this.mc.level != null && dimension.equals(this.getCurrentDimension()) && !this.tooCloseToSpawn(pos)) {
            if (!(Boolean)this.oldChunksOnly.get() || !NewChunkUtils.isKnownFreshlyGenerated(pos, this.mc.level.dimension())) {
                StashFinder.ChunkKey key = new StashFinder.ChunkKey(dimension, pos.x(), pos.z());
                StashChunk chunk = this.find(dimension, pos);
                boolean existing = chunk != null;
                if (chunk == null) {
                    chunk = (StashChunk)this.pendingEntityChunks.getIfPresent(key);
                }

                if (chunk == null) {
                    chunk = new StashChunk(pos);
                    chunk.dimension = dimension;
                    chunk.firstSeen = System.currentTimeMillis();
                }

                StashFinder.EntityKey entityKey = new StashFinder.EntityKey(dimension, id);
                StashChunk previous = this.entityChunks.get(entityKey);
                if (previous != null
                    && previous != chunk
                    && this.isRetained(previous)
                    && previous.removeEntity(id)
                    && this.find(dimension, previous.chunkPos) == previous) {
                    this.saveSoon();
                    this.markDirty(previous);
                }

                int oldTotal = chunk.getTotal();
                ContainerKind oldKind = chunk.entityObservations.get(id);
                this.entityChunks.put(entityKey, chunk);
                if (chunk.observeEntity(id, kind)) {
                    chunk.lastSeen = System.currentTimeMillis();
                    if (!existing) {
                        if (!this.isWorthRecording(chunk)) {
                            this.pendingEntityChunks.put(key, chunk);
                            return;
                        }

                        this.store(chunk);
                        this.pendingEntityChunks.invalidate(key);
                    }

                    this.saveSoon();
                    if (!existing || oldTotal != chunk.getTotal() || oldKind != null && oldKind != kind) {
                        this.markDirty(chunk);
                    }
                }
            }
        }
    }

    private boolean isRetained(StashChunk chunk) {
        return this.find(chunk.dimension, chunk.chunkPos) == chunk
            || this.pendingEntityChunks.getIfPresent(new StashFinder.ChunkKey(chunk.dimension, chunk.chunkPos.x(), chunk.chunkPos.z())) == chunk;
    }

    private void indexEntities(StashChunk chunk) {
        for (UUID id : chunk.entityObservations.keySet()) {
            this.entityChunks.put(new StashFinder.EntityKey(chunk.dimension, id), chunk);
        }
    }

    private boolean isWorthRecording(StashChunk chunk) {
        return chunk.score(this.tuning, chunk.markers) >= Math.max(6, (Integer)this.minScore.get() / 3);
    }

    private boolean tooCloseToSpawn(ChunkPos pos) {
        int minimum = (Integer)this.minimumDistance.get();
        if (minimum <= 0) {
            return false;
        } else {
            double x = pos.x() * 16.0;
            double z = pos.z() * 16.0;
            return x * x + z * z < (double)minimum * minimum;
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (((Keybind)this.clearTracesBind.get()).isPressed()) {
                this.tracerPositions.clear();
            }

            if (((Keybind)this.openCoordListBind.get()).isPressed() && this.mc.gui.screen() == null) {
                this.openCoordinateList();
            }

            this.tickCounter++;
            this.confirmFrames();
            this.confirmPearls();
            this.playChime();
            if (this.tickCounter % 60 == 0) {
                this.entityChunks.entrySet().removeIf(e -> !this.isRetained(e.getValue()) || !e.getValue().entityObservations.containsKey(e.getKey().id()));
            }

            if (!this.dirtyStashes.isEmpty()) {
                List<StashFinder.ChunkKey> ready = null;
                Iterator<Entry<StashFinder.ChunkKey, Integer>> it = this.dirtyStashes.entrySet().iterator();

                while (it.hasNext()) {
                    Entry<StashFinder.ChunkKey, Integer> entry = it.next();
                    if (entry.getValue() > 0) {
                        entry.setValue(entry.getValue() - 1);
                    } else {
                        if (ready == null) {
                            ready = new ArrayList<>();
                        }

                        ready.add(entry.getKey());
                        it.remove();
                    }
                }

                if (ready != null) {
                    this.flushAlerts(ready);
                }
            }

            if (this.saveQueued && this.tickCounter % 60 == 0) {
                this.save();
            }
        }
    }

    private void flushAlerts(List<StashFinder.ChunkKey> ready) {
        Set<StashChunk> processed = new HashSet<>();
        List<StashFinder.Alert> alerts = new ArrayList<>();

        for (StashFinder.ChunkKey key : ready) {
            Long2ObjectOpenHashMap<StashChunk> byPos = this.index.get(key.dimension());
            if (byPos != null) {
                StashChunk seed = (StashChunk)byPos.get(posKey(key.x(), key.z()));
                if (seed != null && !processed.contains(seed)) {
                    List<StashChunk> cluster = this.getCluster(seed, byPos);
                    processed.addAll(cluster);
                    StashChunk merged = StashChunk.merge(cluster, this.tuning);
                    int score = merged.score(this.tuning, merged.markers);
                    if (score >= (Integer)this.minScore.get() && merged.playerScore(this.tuning) >= (Integer)this.minPlayerScore.get()) {
                        int announced = 0;

                        for (StashChunk member : cluster) {
                            announced = Math.max(announced, member.alertedScore);
                        }

                        if (score != announced) {
                            this.addWaypoint(merged, cluster);
                        }

                        boolean fresh = announced <= 0;
                        double growth = (Double)this.realertGrowth.get();
                        if (fresh || !(growth <= 0.0) && !(score < announced * growth)) {
                            for (StashChunk member : cluster) {
                                member.alertedScore = score;
                            }

                            this.saveSoon();
                            if (this.rendersPositions()) {
                                this.tracerPositions
                                    .put(
                                        new StashFinder.TracerKey(merged.chunkPos, merged.dimension),
                                        new Vec3(merged.anchorX, merged.anchorY, merged.anchorZ)
                                    );
                            }

                            alerts.add(new StashFinder.Alert(merged, fresh, score));
                        }
                    }
                }
            }
        }

        this.announce(alerts);
    }

    private void announce(List<StashFinder.Alert> alerts) {
        if (!alerts.isEmpty()) {
            alerts.sort(Comparator.comparingInt(alertx -> -alertx.score()));
            int shown = Math.min(alerts.size(), (Integer)this.maxAlertsPerBatch.get());

            for (int i = 0; i < shown; i++) {
                StashFinder.Alert alert = alerts.get(i);
                if ((Boolean)this.chatAlerts.get()) {
                    this.info(this.chatLine(alert));
                }

                if ((Boolean)this.toastAlerts.get()) {
                    this.showToast(alert);
                }

                this.sendDiscord(alert);
            }

            if (alerts.size() > shown && (Boolean)this.chatAlerts.get()) {
                this.info(Component.literal(Lang.f("%s more nearby, in the list", alerts.size() - shown)).withStyle(ChatFormatting.DARK_GRAY));
            }

            if ((Boolean)this.soundAlerts.get()) {
                this.chimeStep = 0;
                this.chimeDelay = 0;
            }
        }
    }

    private MutableComponent chatLine(StashFinder.Alert alert) {
        StashChunk stash = alert.stash();
        boolean hideCoords = (Boolean)this.noCoordChat.get() || (Boolean)BepConfig.streamerMode.get();
        MutableComponent line = Component.empty().setStyle(Style.EMPTY.withHoverEvent(new ShowText(this.details(stash, alert.score()))));
        line.append(
            Component.literal(Lang.tr(alert.fresh() ? "Stash found" : "Stash grew"))
                .withStyle(alert.fresh() ? ChatFormatting.GREEN : ChatFormatting.YELLOW)
        );
        line.append(separator()).append(Component.literal(Lang.f("score %s", alert.score())).withStyle(ChatFormatting.WHITE));
        line.append(separator()).append(Component.literal(Lang.f("%s containers", stash.getTotal())).withStyle(ChatFormatting.GRAY));
        String bearing = this.bearing(stash);
        if (bearing != null) {
            line.append(separator()).append(Component.literal(bearing).withStyle(ChatFormatting.GRAY));
        }

        if (!hideCoords) {
            String coords = stash.anchorX + ", " + stash.anchorY + ", " + stash.anchorZ;
            line.append(separator())
                .append(
                    Component.literal("[" + coords + "]")
                        .setStyle(
                            Style.EMPTY
                                .withColor(ChatFormatting.AQUA)
                                .withHoverEvent(new ShowText(Component.literal(Lang.tr("Click to copy"))))
                                .withClickEvent(new RunnableClickEvent(() -> {
                                    this.mc.keyboardHandler.setClipboard(stash.anchorX + " " + stash.anchorY + " " + stash.anchorZ);
                                    this.info("Copied coordinates.", new Object[0]);
                                }))
                        )
                );
        }

        if (stash.label != null) {
            line.append(separator())
                .append(Component.literal("\"" + stash.label + "\"").withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.GRAY}));
        }

        return line;
    }

    private static MutableComponent separator() {
        return Component.literal(" \u00b7 ").withStyle(ChatFormatting.DARK_GRAY);
    }

    private MutableComponent details(StashChunk stash, int score) {
        MutableComponent text = Component.literal(Lang.f("Score %s", score)).withStyle(ChatFormatting.WHITE);
        text.append(
            Component.literal("  (" + Lang.f("%s of it player-only", stash.playerScore(this.tuning)) + ")\n").withStyle(ChatFormatting.DARK_GRAY)
        );

        for (ContainerKind kind : ContainerKind.VALUES) {
            int count = kind.count(stash);
            if (count > 0) {
                text.append(
                    Component.literal(kind.symbol + " " + count + " " + Lang.tr(kind.label) + "\n")
                        .withStyle(kind.playerOnly ? ChatFormatting.GOLD : ChatFormatting.GRAY)
                );
            }
        }

        if (stash.density > 0) {
            text.append(Component.literal(Lang.f("Densest box: %s containers", stash.density) + "\n").withStyle(ChatFormatting.GRAY));
        }

        if (stash.markers != 0) {
            text.append(Component.literal(Lang.f("Vanilla here: %s", structuresShown(stash.markers)) + "\n").withStyle(ChatFormatting.DARK_GRAY));
        }

        return text.append(Component.literal(Lang.tr(dimensionName(stash.dimension))).withStyle(ChatFormatting.DARK_GRAY));
    }

    private void showToast(StashFinder.Alert alert) {
        StashChunk stash = alert.stash();
        StringBuilder text = new StringBuilder(Lang.f("%s pts \u00b7 %s found", alert.score(), stash.getTotal()));
        String bearing = this.bearing(stash);
        if (bearing != null) {
            text.append(" \u00b7 ").append(bearing);
        }

        this.mc
            .gui.toastManager()
            .addToast(
                new meteordevelopment.meteorclient.utils.render.MeteorToast.Builder(Lang.tr(alert.fresh() ? "Stash found" : "Stash grew"))
                    .icon(this.toastIcon(stash))
                    .text(text.toString())
                    .duration(5000L)
                    .build()
            );
    }

    private Item toastIcon(StashChunk stash) {
        ContainerKind top = null;
        int best = 0;

        for (ContainerKind kind : ContainerKind.VALUES) {
            if (kind.playerOnly) {
                int value = kind.count(stash) * this.tuning.weight(kind);
                if (value > best) {
                    best = value;
                    top = kind;
                }
            }
        }

        if (top == null) {
            return Items.CHEST;
        } else {
            return switch (top) {
                case SHULKER, FRAMED_SHULKER -> Items.SHULKER_BOX;
                case ENDER_CHEST -> Items.ENDER_CHEST;
                case TRAPPED_CHEST -> Items.TRAPPED_CHEST;
                case HOPPER -> Items.HOPPER;
                case BEACON -> Items.BEACON;
                case STASIS_PEARL -> Items.ENDER_PEARL;
                case MAP_FRAME -> Items.FILLED_MAP;
                default -> Items.CHEST;
            };
        }
    }

    private String bearing(StashChunk stash) {
        if (this.mc.player != null && this.getCurrentDimension().equals(stash.dimension)) {
            double dx = stash.anchorX - this.mc.player.getX();
            double dz = stash.anchorZ - this.mc.player.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            String[] headings = new String[]{"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
            int index = (int)((Math.toDegrees(Math.atan2(dz, dx)) + 382.5) % 360.0 / 45.0);
            return distance >= 1000.0 ? String.format("%.1fk %s", distance / 1000.0, headings[index]) : Math.round(distance) + "m " + headings[index];
        } else {
            return null;
        }
    }

    private void playChime() {
        if (this.chimeStep >= 0) {
            if (this.chimeDelay-- <= 0) {
                this.mc
                    .getSoundManager()
                    .play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F + this.chimeStep * 0.2F, ((Double)this.soundVolume.get()).floatValue()));
                this.chimeDelay = 3;
                if (++this.chimeStep >= 3) {
                    this.chimeStep = -1;
                }
            }
        }
    }

    private void sendDiscord(StashFinder.Alert alert) {
        if ((Boolean)this.discordEnabled.get()) {
            String url = BepSettings.discordWebhookUrl();
            if (!url.isEmpty()) {
                StashChunk stash = alert.stash();
                StringBuilder body = new StringBuilder();
                body.append("Score **")
                    .append(alert.score())
                    .append("**, ")
                    .append(stash.getTotal())
                    .append(" containers in ")
                    .append(dimensionName(stash.dimension));
                if (stash.label != null) {
                    body.append("\\n*\"").append(stash.label).append("\"*");
                }

                if ((Boolean)this.discordIncludeCoords.get()) {
                    body.append("\\n`").append(stash.anchorX).append(' ').append(stash.anchorY).append(' ').append(stash.anchorZ).append('`');
                }

                if ((Boolean)this.discordIncludeBreakdown.get()) {
                    for (ContainerKind kind : ContainerKind.VALUES) {
                        int count = kind.count(stash);
                        if (count > 0) {
                            body.append("\\n\u2022 ").append(kind.label).append(": ").append(count);
                        }
                    }
                }

                String title = alert.fresh() ? "Stash found" : "Stash grew";
                String ping = BepSettings.discordPingId().isEmpty() ? null : BepSettings.discordPingId();
                String sender = (String)this.discordUsername.get();
                String message = body.toString();
                MeteorExecutor.execute(() -> Utils.sendWebhook(url, title, message, ping, sender));
            }
        }
    }

    private void confirmFrames() {
        if (!this.pendingFrames.isEmpty()) {
            Iterator<Entry<UUID, StashFinder.PendingFrame>> it = this.pendingFrames.entrySet().iterator();

            while (it.hasNext()) {
                Entry<UUID, StashFinder.PendingFrame> entry = it.next();
                StashFinder.PendingFrame frame = entry.getValue();
                if (this.mc.level == null
                    || frame.entity().level() != this.mc.level
                    || frame.entity().isRemoved()
                    || !this.mc.level.isLoaded(frame.entity().blockPosition())) {
                    it.remove();
                } else if (!frame.entity().getItem().isEmpty() || this.tickCounter >= frame.deadline()) {
                    it.remove();
                    ContainerKind kind = this.frameKind(frame.entity());
                    if (kind != null) {
                        this.addEntityHit(entry.getKey(), frame.chunkPos(), frame.dimension(), kind);
                    }
                }
            }
        }
    }

    private void confirmPearls() {
        if (!this.pendingPearls.isEmpty()) {
            Iterator<Entry<UUID, StashFinder.PendingPearl>> it = this.pendingPearls.entrySet().iterator();

            while (it.hasNext()) {
                Entry<UUID, StashFinder.PendingPearl> entry = it.next();
                StashFinder.PendingPearl pearl = entry.getValue();
                if (this.mc.level == null
                    || pearl.entity().level() != this.mc.level
                    || pearl.entity().isRemoved()
                    || !this.mc.level.isLoaded(pearl.entity().blockPosition())) {
                    it.remove();
                } else if (pearl.entity().distanceToSqr(pearl.origin()) > 9.0) {
                    it.remove();
                } else if (this.tickCounter >= pearl.deadline()) {
                    it.remove();
                    this.addEntityHit(entry.getKey(), ChunkPos.containing(pearl.entity().blockPosition()), pearl.dimension(), ContainerKind.STASIS_PEARL);
                }
            }
        }
    }

    private static long posKey(int x, int z) {
        return (long)x << 32 | z & 4294967295L;
    }

    private StashChunk find(String dimension, ChunkPos pos) {
        Long2ObjectOpenHashMap<StashChunk> byPos = this.index.get(dimension);
        return byPos == null ? null : (StashChunk)byPos.get(posKey(pos.x(), pos.z()));
    }

    private void store(StashChunk chunk) {
        this.index
            .computeIfAbsent(chunk.dimension, key -> new Long2ObjectOpenHashMap())
            .put(posKey(chunk.chunkPos.x(), chunk.chunkPos.z()), chunk);
        this.chunks.add(chunk);
        this.indexEntities(chunk);
    }

    private void forget(StashChunk chunk) {
        Long2ObjectOpenHashMap<StashChunk> byPos = this.index.get(chunk.dimension);
        if (byPos != null) {
            byPos.remove(posKey(chunk.chunkPos.x(), chunk.chunkPos.z()));
        }

        this.chunks.remove(chunk);

        for (UUID id : chunk.entityObservations.keySet()) {
            this.entityChunks.remove(new StashFinder.EntityKey(chunk.dimension, id), chunk);
        }
    }

    private void rebuildIndex() {
        this.index.clear();
        this.entityChunks.clear();

        for (StashChunk chunk : this.chunks) {
            this.index
                .computeIfAbsent(chunk.dimension, key -> new Long2ObjectOpenHashMap())
                .put(posKey(chunk.chunkPos.x(), chunk.chunkPos.z()), chunk);
            this.indexEntities(chunk);
        }
    }

    private void markDirty(StashChunk chunk) {
        this.dirtyStashes.put(new StashFinder.ChunkKey(chunk.dimension, chunk.chunkPos.x(), chunk.chunkPos.z()), (Integer)this.alertDelay.get());
    }

    private List<StashChunk> getCluster(StashChunk seed, Long2ObjectOpenHashMap<StashChunk> byPos) {
        int radius = (Integer)this.clusterRadius.get();
        List<StashChunk> cluster = new ArrayList<>();
        ArrayDeque<StashChunk> queue = new ArrayDeque<>();
        Set<StashChunk> visited = new HashSet<>();
        queue.add(seed);
        visited.add(seed);
        int minX = seed.chunkPos.x();
        int maxX = minX;
        int minZ = seed.chunkPos.z();
        int maxZ = minZ;

        while (!queue.isEmpty()) {
            StashChunk current = queue.poll();
            cluster.add(current);
            if (cluster.size() >= 128) {
                break;
            }

            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    StashChunk neighbour = (StashChunk)byPos.get(posKey(current.chunkPos.x() + dx, current.chunkPos.z() + dz));
                    if (neighbour != null && !visited.contains(neighbour)) {
                        int nx = neighbour.chunkPos.x();
                        int nz = neighbour.chunkPos.z();
                        if (Math.max(maxX, nx) - Math.min(minX, nx) <= 24 && Math.max(maxZ, nz) - Math.min(minZ, nz) <= 24) {
                            minX = Math.min(minX, nx);
                            maxX = Math.max(maxX, nx);
                            minZ = Math.min(minZ, nz);
                            maxZ = Math.max(maxZ, nz);
                            visited.add(neighbour);
                            queue.add(neighbour);
                        }
                    }
                }
            }
        }

        return cluster;
    }

    private List<StashFinder.Cluster> clusters() {
        List<StashFinder.Cluster> result = new ArrayList<>();
        Set<StashChunk> seen = new HashSet<>();

        for (StashChunk chunk : this.chunks) {
            if (!seen.contains(chunk)) {
                Long2ObjectOpenHashMap<StashChunk> byPos = this.index.get(chunk.dimension);
                if (byPos != null) {
                    List<StashChunk> members = this.getCluster(chunk, byPos);
                    seen.addAll(members);
                    result.add(new StashFinder.Cluster(StashChunk.merge(members, this.tuning), members));
                }
            }
        }

        return result;
    }

    private void addWaypoint(StashChunk merged, List<StashChunk> cluster) {
        if (XaeroWaypointManager.isAvailable() && (Boolean)this.addWaypoints.get()) {
            String name;
            String initials;
            if ((Boolean)this.useSymbols.get()) {
                List<ContainerKind> top = this.topKinds(merged);
                StringBuilder symbols = new StringBuilder();

                for (ContainerKind kind : top) {
                    symbols.append(kind.symbol);
                }

                initials = top.isEmpty() ? ContainerKind.CHEST.symbol : top.getFirst().symbol;
                name = symbols.isEmpty() ? ContainerKind.CHEST.symbol : symbols.toString();
                if ((Boolean)this.showQuantity.get()) {
                    name = name + " " + merged.getTotal();
                }
            } else {
                initials = "S";
                name = this.showQuantity.get() ? "Stash (" + merged.getTotal() + ")" : "Stash";
            }

            this.removeWaypointsFor(cluster, merged.dimension);
            XaeroWaypointManager.addWaypoint(
                "StashFinder",
                new BlockPos(merged.anchorX, merged.anchorY, merged.anchorZ),
                name,
                initials,
                (MapUtil.WpColor)this.waypointColor.get(),
                (Boolean)this.tempWaypoints.get(),
                merged.dimension
            );
        }
    }

    private void removeWaypointsFor(List<StashChunk> cluster, String dimension) {
        if (XaeroWaypointManager.isAvailable()) {
            int minChunkX = Integer.MAX_VALUE;
            int maxChunkX = Integer.MIN_VALUE;
            int minChunkZ = Integer.MAX_VALUE;
            int maxChunkZ = Integer.MIN_VALUE;

            for (StashChunk chunk : cluster) {
                minChunkX = Math.min(minChunkX, chunk.chunkPos.x());
                maxChunkX = Math.max(maxChunkX, chunk.chunkPos.x());
                minChunkZ = Math.min(minChunkZ, chunk.chunkPos.z());
                maxChunkZ = Math.max(maxChunkZ, chunk.chunkPos.z());
            }

            int margin = (Integer)this.clusterRadius.get() * 16;
            XaeroWaypointManager.removeWaypointsInArea(
                "StashFinder", minChunkX * 16 - margin, minChunkZ * 16 - margin, maxChunkX * 16 + 15 + margin, maxChunkZ * 16 + 15 + margin, dimension
            );
        }
    }

    private List<ContainerKind> topKinds(StashChunk stash) {
        int floor = Math.max(1, stash.score(this.tuning, stash.markers) / 10);
        List<ContainerKind> present = new ArrayList<>();

        for (ContainerKind kind : ContainerKind.VALUES) {
            if (kind.count(stash) * this.tuning.weight(kind) >= floor) {
                present.add(kind);
            }
        }

        present.sort(Comparator.comparingInt(kindx -> -kindx.count(stash) * this.tuning.weight(kindx)));
        return present.size() > 4 ? present.subList(0, 4) : present;
    }

    private boolean rendersPositions() {
        return (Boolean)this.renderTracer.get() || (Boolean)this.renderChunkColumn.get();
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!this.tracerPositions.isEmpty() && this.mc.player != null && this.mc.level != null) {
            if (this.rendersPositions()) {
                double playerX = this.mc.player.getX();
                double playerZ = this.mc.player.getZ();
                String dimension = this.getCurrentDimension();
                if (!(Boolean)this.renderChunkColumn.get()) {
                    this.tracerPositions.entrySet().removeIf(entryx -> {
                        if (!dimension.equals(((StashFinder.TracerKey)entryx.getKey()).dimension())) {
                            return false;
                        } else {
                            Vec3 posx = (Vec3)entryx.getValue();
                            return Math.hypot(posx.x - playerX, posx.z - playerZ) <= ((Integer)this.traceArrivalDistance.get()).intValue();
                        }
                    });
                }

                for (Entry<StashFinder.TracerKey, Vec3> entry : this.tracerPositions.entrySet()) {
                    if (dimension.equals(entry.getKey().dimension())) {
                        Vec3 pos = entry.getValue();
                        double distance = Math.hypot(pos.x() - playerX, pos.z() - playerZ);
                        if (!(distance > ((Integer)this.traceMaxDistance.get()).intValue())) {
                            if ((Boolean)this.renderTracer.get() && distance > ((Integer)this.traceArrivalDistance.get()).intValue()) {
                                event.renderer
                                    .line(
                                        RenderUtils.center.x,
                                        RenderUtils.center.y,
                                        RenderUtils.center.z,
                                        pos.x(),
                                        pos.y,
                                        pos.z(),
                                        (Color)this.traceColor.get()
                                    );
                            }

                            if ((Boolean)this.renderChunkColumn.get()) {
                                this.renderColumn(event, entry.getKey().chunkPos());
                            }
                        }
                    }
                }
            }
        }
    }

    private void renderColumn(Render3DEvent event, ChunkPos pos) {
        double x1 = pos.getMinBlockX();
        double x2 = x1 + 16.0;
        double z1 = pos.getMinBlockZ();
        double z2 = z1 + 16.0;
        int bottomY = this.mc.level.getMinY();
        int topY = bottomY + this.mc.level.dimensionType().height();
        Color color = (Color)this.columnColor.get();
        event.renderer.line(x1, bottomY, z1, x1, topY, z1, color);
        event.renderer.line(x1, bottomY, z2, x1, topY, z2, color);
        event.renderer.line(x2, bottomY, z1, x2, topY, z1, color);
        event.renderer.line(x2, bottomY, z2, x2, topY, z2, color);
        event.renderer.line(x1, bottomY, z1, x2, bottomY, z1, color);
        event.renderer.line(x1, bottomY, z1, x1, bottomY, z2, color);
        event.renderer.line(x2, bottomY, z2, x1, bottomY, z2, color);
        event.renderer.line(x2, bottomY, z2, x2, bottomY, z1, color);
        event.renderer.line(x1, topY, z1, x2, topY, z1, color);
        event.renderer.line(x1, topY, z1, x1, topY, z2, color);
        event.renderer.line(x2, topY, z2, x1, topY, z2, color);
        event.renderer.line(x2, topY, z2, x2, topY, z1, color);
    }

    private String getCurrentDimension() {
        return this.mc.level == null ? "unknown" : dimensionKey(this.mc.level.dimension().identifier());
    }

    static String dimensionKey(Identifier id) {
        return id.getPath();
    }

    private static String dimensionName(String dimension) {
        return switch (dimension) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "The End";
            default -> dimension;
        };
    }

    private static String structuresShown(int mask) {
        StringBuilder sb = new StringBuilder();

        for (StructureMarker marker : StructureMarker.VALUES) {
            if ((mask & marker.bit()) != 0) {
                if (!sb.isEmpty()) {
                    sb.append(", ");
                }

                sb.append(Lang.tr(marker.label));
            }
        }

        return sb.toString();
    }

    private void ensureLoaded() {
        File file = this.getLiveJsonFile();
        if (file != null) {
            if (this.loadedFile != null && !this.loadedFile.equals(file)) {
                if (this.saveQueued) {
                    this.save();
                }

                this.resetState();
                this.tracerPositions.clear();
            }

            if (!this.loaded) {
                this.loadedFile = file;
                Map<StashChunk, StashChunk> byPos = new LinkedHashMap<>();

                try {
                    for (StashChunk chunk : this.ioExecutor.submit(() -> this.readFromDisk(file)).get()) {
                        byPos.put(chunk, chunk);
                    }
                } catch (InterruptedException var5) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException var6) {
                    MeteorClient.LOG.error("Error loading stash list", var6);
                    return;
                }

                for (StashChunk chunk : this.chunks) {
                    byPos.put(chunk, chunk);
                }

                this.chunks = new ArrayList<>(byPos.values());
                this.loaded = true;
                this.rebuildIndex();
            }
        }
    }

    private List<StashChunk> readFromDisk(File file) {
        if (!file.exists()) {
            return new ArrayList<>();
        } else {
            try {
                List var9;
                try (FileReader reader = new FileReader(file)) {
                    List<StashChunk> list = (List<StashChunk>)GSON.fromJson(reader, (new TypeToken<List<StashChunk>>() {}).getType());
                    if (list == null) {
                        return new ArrayList<>();
                    }

                    list.removeIf(chunkx -> chunkx.chunkPos == null);

                    for (StashChunk chunk : list) {
                        chunk.calculatePos();
                        if (chunk.dimension == null) {
                            chunk.dimension = "overworld";
                        }

                        if (chunk.entityObservations == null) {
                            chunk.entityObservations = new HashMap<>();
                        }
                    }

                    var9 = list;
                }

                return var9;
            } catch (Exception var8) {
                MeteorClient.LOG.error("Error reading stash list", var8);
                return new ArrayList<>();
            }
        }
    }

    private void writeToDisk(File file, List<StashChunk> list) {
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");

            try (Writer writer = new FileWriter(tmp)) {
                GSON.toJson(list, writer);
            }

            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException var8) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception var10) {
            MeteorClient.LOG.error("Error saving stash list", var10);
        }
    }

    private void saveSoon() {
        this.saveQueued = true;
    }

    private void save() {
        File file = this.getJsonFile();
        if (file != null) {
            this.saveQueued = false;
            List<StashChunk> snapshot = this.chunks.stream().map(StashChunk::copy).toList();
            this.pendingSave.set(new StashFinder.PendingSave(file, snapshot, this.loaded));
            this.ioExecutor.submit(this::drainSave);
        }
    }

    private void drainSave() {
        StashFinder.PendingSave next = this.pendingSave.getAndSet(null);
        if (next != null) {
            List<StashChunk> toWrite;
            if (next.full()) {
                toWrite = next.snapshot();
            } else {
                Map<StashChunk, StashChunk> byPos = new LinkedHashMap<>();

                for (StashChunk chunk : this.readFromDisk(next.file())) {
                    byPos.put(chunk, chunk);
                }

                for (StashChunk chunk : next.snapshot()) {
                    byPos.put(chunk, chunk);
                }

                toWrite = new ArrayList<>(byPos.values());
            }

            this.writeToDisk(next.file(), toWrite);
        }
    }

    private File getJsonFile() {
        return this.loadedFile != null ? this.loadedFile : this.getLiveJsonFile();
    }

    private File getLiveJsonFile() {
        if (this.mc.level == null) {
            return null;
        } else {
            return (this.mc.isLocalServer() ? this.mc.getSingleplayerServer() != null : this.mc.getCurrentServer() != null)
                ? new File(
                    new File(new File(MeteorClient.FOLDER, "stashes"), meteordevelopment.meteorclient.utils.Utils.getFileWorldName()), "stashes-bep.json"
                )
                : null;
        }
    }

    private boolean isCurrentView(StashFinder.StashView view) {
        this.ensureLoaded();
        return this.loaded && view.matches(this.getLiveJsonFile(), this.loadedFile, this.chunks);
    }

    private boolean isCurrentFile(StashFinder.StashView view) {
        this.ensureLoaded();
        return this.loaded && view.sameFile(this.getLiveJsonFile(), this.loadedFile);
    }

    private void exportCsv() {
        this.ensureLoaded();
        List<StashFinder.Cluster> clusters = this.clusters();
        File jsonFile = this.getJsonFile();
        if (jsonFile != null) {
            File file = new File(jsonFile.getParentFile(), "stashes-bep.csv");

            try {
                file.getParentFile().mkdirs();

                try (Writer writer = new FileWriter(file)) {
                    writer.write("x,y,z,dimension,score,player_score,containers,density,structures,label,first_seen,last_seen\n");

                    for (StashFinder.Cluster cluster : clusters) {
                        StashChunk stash = cluster.merged();
                        writer.write(
                            stash.anchorX
                                + ","
                                + stash.anchorY
                                + ","
                                + stash.anchorZ
                                + ","
                                + stash.dimension
                                + ","
                                + stash.score(this.tuning, stash.markers)
                                + ","
                                + stash.playerScore(this.tuning)
                                + ","
                                + stash.getTotal()
                                + ","
                                + stash.density
                                + ","
                                + csv(StructureMarker.describe(stash.markers))
                                + ","
                                + csv(stash.label)
                                + ","
                                + date(stash.firstSeen)
                                + ","
                                + date(stash.lastSeen)
                                + "\n"
                        );
                    }
                }

                this.info("Exported (highlight)%d(default) stashes to %s", new Object[]{clusters.size(), file.getName()});
            } catch (IOException var10) {
                this.error("Could not write the CSV: %s", new Object[]{var10.getMessage()});
            }
        }
    }

    private static String csv(String value) {
        return value != null && !value.isEmpty() ? "\"" + value.replace("\"", "\"\"") + "\"" : "";
    }

    private static String date(long epochMillis) {
        return epochMillis <= 0L ? "" : DATE.format(Instant.ofEpochMilli(epochMillis));
    }

    public String getInfoString() {
        return String.valueOf(this.chunks.size());
    }

    public WWidget getWidget(GuiTheme theme) {
        this.ensureLoaded();
        StashFinder.StashView view = new StashFinder.StashView(this.loadedFile, this.chunks);
        WVerticalList list = theme.verticalList();
        List<StashFinder.Cluster> clusters = this.clusters();
        list.add(theme.label(Lang.f("%s bases across %s chunks", clusters.size(), this.chunks.size())));
        WHorizontalList buttons = (WHorizontalList)list.add(theme.horizontalList()).widget();
        WButton open = (WButton)buttons.add(theme.button("Open stash list")).widget();
        open.action = this::openCoordinateList;
        WButton tune = (WButton)buttons.add(theme.button("Tune weights")).widget();
        tune.action = () -> this.mc.gui.setScreen(new StashFinder.StashTuningScreen(theme));
        WButton export = (WButton)buttons.add(theme.button("Export CSV")).widget();
        export.action = () -> {
            if (this.isCurrentFile(view)) {
                this.exportCsv();
            }
        };
        WButton resetTracers = (WButton)buttons.add(theme.button("Reset tracers")).widget();
        resetTracers.action = () -> {
            if (this.isCurrentFile(view)) {
                this.tracerPositions.clear();
            }
        };
        WButton clearAll = (WButton)buttons.add(theme.button("Clear all")).widget();
        clearAll.action = () -> {
            if (this.isCurrentFile(view)) {
                this.chunks.clear();
                this.index.clear();
                this.dirtyStashes.clear();
                this.tracerPositions.clear();
                this.entityChunks.clear();
                this.pendingEntityChunks.invalidateAll();
                this.pendingFrames.clear();
                this.pendingPearls.clear();
                this.loaded = true;
                this.save();
            }
        };
        if (!clusters.isEmpty()) {
            Map<String, Integer> perDimension = new LinkedHashMap<>();

            for (StashFinder.Cluster cluster : clusters) {
                perDimension.merge(cluster.merged().dimension, 1, Integer::sum);
            }

            WTable table = (WTable)list.add(theme.table()).widget();

            for (Entry<String, Integer> entry : perDimension.entrySet()) {
                table.add(theme.label(Lang.tr(dimensionName(entry.getKey())) + ":")).padRight(10.0);
                table.add(theme.label(Lang.f("%s bases", entry.getValue())));
                table.row();
            }
        }

        if ((Boolean)this.hideCoordinates.get()) {
            list.add(theme.label("Coordinates hidden. Open the stash list to see them.").color(theme.textSecondaryColor()));
        } else if (!clusters.isEmpty()) {
            List<StashFinder.Cluster> strongest = new ArrayList<>(clusters);
            strongest.sort(Comparator.comparingInt(clusterx -> -clusterx.merged().score(this.tuning, clusterx.merged().markers)));
            WTable coords = (WTable)list.add(theme.table()).widget();

            for (StashFinder.Cluster cluster : strongest.subList(0, Math.min(10, strongest.size()))) {
                coords.add(theme.label(Lang.tr(dimensionName(cluster.merged().dimension)) + ":")).padRight(10.0);
                coords.add(theme.label(this.coordText(cluster.merged())));
                coords.row();
            }
        }

        return list;
    }

    private String coordText(StashChunk stash) {
        return BepConfig.streamerMode.get() ? "*****, *****" : stash.anchorX + ", " + stash.anchorY + ", " + stash.anchorZ;
    }

    private void openCoordinateList() {
        this.ensureLoaded();
        this.mc.gui.setScreen(new StashFinder.StashListScreen(GuiThemes.get()));
    }

    private record Alert(StashChunk stash, boolean fresh, int score) {
    }

    private record ChunkKey(String dimension, int x, int z) {
    }

    private record Cluster(StashChunk merged, List<StashChunk> members) {
    }

    private record EntityKey(String dimension, UUID id) {
    }

    public static enum FrameMode {
        Off,
        Maps,
        All;

        private FrameMode() {
        }
    }

    private record PendingFrame(ItemFrame entity, ChunkPos chunkPos, String dimension, int deadline) {
    }

    private record PendingPearl(Entity entity, Vec3 origin, ChunkPos chunkPos, String dimension, int deadline) {
    }

    private record PendingSave(File file, List<StashChunk> snapshot, boolean full) {
    }

    private static enum SortBy {
        Score,
        Distance,
        Newest;

        private SortBy() {
        }
    }

    private class StashDetailScreen extends WindowScreen {
        private final StashChunk stash;
        private final StashFinder.StashView view;
        private static final Color GOLD = new Color(255, 170, 0);
        private static final Color PLAYER = new Color(255, 215, 0);
        private static final Color NATURAL = new Color(170, 170, 170);

        public StashDetailScreen(GuiTheme theme, StashChunk stash, StashFinder.StashView view) {
            super(theme, "Stash details");
            this.stash = stash;
            this.view = view;
        }

        public void initWidgets() {
            if (!StashFinder.this.isCurrentView(this.view)) {
                this.add(this.theme.label("World or stash data changed. Reopen the stash list."));
            } else {
                WTable table = (WTable)this.add(this.theme.table()).expandX().widget();
                this.row(table, "Coordinates:", StashFinder.this.coordText(this.stash));
                this.row(table, "Dimension:", StashFinder.dimensionName(this.stash.dimension));
                this.row(
                    table,
                    "Score:",
                    Lang.f(
                        "%s (%s player-only)", this.stash.score(StashFinder.this.tuning, this.stash.markers), this.stash.playerScore(StashFinder.this.tuning)
                    )
                );
                this.row(table, "Containers:", String.valueOf(this.stash.getTotal()));
                if (this.stash.density > 0) {
                    this.row(table, "Densest box:", Lang.f("%s containers", this.stash.density));
                }

                if (this.stash.markers != 0) {
                    this.row(table, "Vanilla here:", StashFinder.structuresShown(this.stash.markers));
                }

                if (this.stash.label != null) {
                    this.row(table, "Sign:", this.stash.label);
                }

                if (this.stash.firstSeen > 0L) {
                    this.row(table, "First seen:", StashFinder.date(this.stash.firstSeen));
                }

                if (this.stash.lastSeen > 0L) {
                    this.row(table, "Last seen:", StashFinder.date(this.stash.lastSeen));
                }

                table.add(this.theme.horizontalSeparator()).expandX();
                table.row();

                for (ContainerKind kind : ContainerKind.VALUES) {
                    int count = kind.count(this.stash);
                    if (count > 0) {
                        table.add(this.theme.label(kind.symbol + " " + Lang.tr(kind.label) + ":"));
                        table.add(this.theme.label(String.valueOf(count)).color(kind.playerOnly ? PLAYER : NATURAL));
                        table.row();
                    }
                }

                this.add(this.theme.horizontalSeparator()).expandX();
                WHorizontalList buttons = (WHorizontalList)this.add(this.theme.horizontalList()).widget();
                WButton copy = (WButton)buttons.add(this.theme.button("Copy coordinates")).widget();
                copy.action = () -> {
                    if (StashFinder.this.isCurrentView(this.view)) {
                        StashFinder.this.mc.keyboardHandler.setClipboard(this.stash.anchorX + " " + this.stash.anchorY + " " + this.stash.anchorZ);
                        if (!(Boolean)StashFinder.this.noCoordChat.get() && !(Boolean)BepConfig.streamerMode.get()) {
                            StashFinder.this.info(
                                "Copied coordinates: (highlight)%d %d %d", new Object[]{this.stash.anchorX, this.stash.anchorY, this.stash.anchorZ}
                            );
                        } else {
                            StashFinder.this.info("Copied coordinates to clipboard.", new Object[0]);
                        }
                    }
                };
                if (BaritoneHelper.isAvailable()) {
                    WButton fly = (WButton)buttons.add(this.theme.button("Fly here")).widget();
                    fly.action = () -> {
                        if (StashFinder.this.isCurrentView(this.view)) {
                            BaritoneHelper.runCommand("goal " + this.stash.anchorX + " " + this.stash.anchorZ);
                            BaritoneHelper.runCommand("elytra");
                            this.onClose();
                        }
                    };
                }

                WButton back = (WButton)buttons.add(this.theme.button("Back")).widget();
                back.action = this::onClose;
            }
        }

        private void row(WTable table, String label, String value) {
            table.add(this.theme.label(label).color(GOLD));
            table.add(this.theme.label(value));
            table.row();
        }
    }

    private class StashListScreen extends WindowScreen {
        private final StashFinder.StashView view = new StashFinder.StashView(StashFinder.this.loadedFile, StashFinder.this.chunks);
        private StashFinder.SortBy sortBy = StashFinder.SortBy.Score;
        private String dimensionFilter;

        public StashListScreen(GuiTheme theme) {
            super(theme, "Stashes");
        }

        public void initWidgets() {
            if (!StashFinder.this.isCurrentView(this.view)) {
                this.add(this.theme.label("World or stash data changed. Reopen the stash list."));
            } else {
                this.add(this.theme.label("\u26a0 Coordinates - do not share \u26a0").color(new Color(255, 170, 0)));
                this.add(this.theme.horizontalSeparator()).expandX();
                List<StashFinder.Cluster> clusters = StashFinder.this.clusters();
                if (clusters.isEmpty()) {
                    this.add(this.theme.label("No stashes found yet."));
                } else {
                    WTable table = this.theme.table();
                    WHorizontalList controls = (WHorizontalList)this.add(this.theme.horizontalList()).widget();
                    controls.add(this.theme.label("Sort:"));

                    for (StashFinder.SortBy value : StashFinder.SortBy.values()) {
                        WButton button = (WButton)controls.add(this.theme.button(value.name())).widget();
                        button.action = () -> {
                            this.sortBy = value;
                            this.fill(table);
                        };
                    }

                    controls.add(this.theme.label("  Dim:"));
                    this.addFilter(controls, table, "All", null);
                    this.addFilter(controls, table, "Overworld", "overworld");
                    this.addFilter(controls, table, "Nether", "the_nether");
                    this.addFilter(controls, table, "End", "the_end");
                    this.add(table).expandX();
                    this.fill(table);
                }
            }
        }

        private void addFilter(WHorizontalList controls, WTable table, String label, String dimension) {
            WButton button = (WButton)controls.add(this.theme.button(label)).widget();
            button.action = () -> {
                this.dimensionFilter = dimension;
                this.fill(table);
            };
        }

        private void fill(WTable table) {
            table.clear();
            if (!StashFinder.this.isCurrentView(this.view)) {
                table.add(this.theme.label("World or stash data changed. Reopen the stash list."));
            } else {
                table.add(this.theme.label("Coordinates", true)).padRight(10.0);
                table.add(this.theme.label("Dim", true)).padRight(5.0);
                table.add(this.theme.label("Score", true)).padRight(10.0);
                table.add(this.theme.label("Items", true)).padRight(10.0);
                table.add(this.theme.label("Distance", true)).padRight(10.0);
                table.add(this.theme.label("Seen", true)).padRight(10.0);
                table.add(this.theme.label("Actions", true));
                table.row();
                List<StashFinder.Cluster> clusters = StashFinder.this.clusters();
                clusters.sort(this.comparator());

                for (StashFinder.Cluster cluster : clusters) {
                    StashChunk stash = cluster.merged();
                    if (this.dimensionFilter == null || this.dimensionFilter.equals(stash.dimension)) {
                        table.add(this.theme.label(StashFinder.this.coordText(stash))).padRight(10.0);
                        String dimensionColor = stash.dimension;

                        String dimensionText = switch (dimensionColor) {
                            case "overworld" -> "OW";
                            case "the_nether" -> "Neth";
                            case "the_end" -> "End";
                            default -> "?";
                        };
                        String away = stash.dimension;

                        Color dimensionColorValue = switch (away) {
                            case "overworld" -> new Color(85, 255, 85);
                            case "the_nether" -> new Color(255, 85, 85);
                            case "the_end" -> new Color(255, 85, 255);
                            default -> new Color(170, 170, 170);
                        };
                        table.add(this.theme.label(dimensionText).color(dimensionColorValue)).padRight(5.0);
                        table.add(this.theme.label(String.valueOf(stash.score(StashFinder.this.tuning, stash.markers)))).padRight(10.0);
                        table.add(this.theme.label(String.valueOf(stash.getTotal()))).padRight(10.0);
                        away = StashFinder.this.bearing(stash);
                        table.add(this.theme.label(away == null ? "-" : away)).padRight(10.0);
                        table.add(this.theme.label(StashFinder.date(stash.lastSeen))).padRight(10.0);
                        table.add(this.actions(table, cluster));
                        table.row();
                    }
                }
            }
        }

        private WHorizontalList actions(WTable table, StashFinder.Cluster cluster) {
            StashChunk stash = cluster.merged();
            WHorizontalList actions = this.theme.horizontalList();
            WButton details = (WButton)actions.add(this.theme.button("Info")).widget();
            details.action = () -> {
                if (StashFinder.this.isCurrentView(this.view)) {
                    StashFinder.this.mc.gui.setScreen(StashFinder.this.new StashDetailScreen(this.theme, stash, this.view));
                }
            };
            WButton copy = (WButton)actions.add(this.theme.button("Copy")).widget();
            copy.action = () -> {
                if (StashFinder.this.isCurrentView(this.view)) {
                    StashFinder.this.mc.keyboardHandler.setClipboard(stash.anchorX + " " + stash.anchorY + " " + stash.anchorZ);
                    if (!(Boolean)StashFinder.this.noCoordChat.get() && !(Boolean)BepConfig.streamerMode.get()) {
                        StashFinder.this.info("Copied coordinates: (highlight)%d %d %d", new Object[]{stash.anchorX, stash.anchorY, stash.anchorZ});
                    } else {
                        StashFinder.this.info("Copied coordinates to clipboard.", new Object[0]);
                    }
                }
            };
            actions.add(this.theme.label("Trace:"));
            StashFinder.TracerKey tracerKey = new StashFinder.TracerKey(stash.chunkPos, stash.dimension);
            WCheckbox tracer = (WCheckbox)actions.add(this.theme.checkbox(StashFinder.this.tracerPositions.containsKey(tracerKey))).widget();
            tracer.action = () -> {
                if (StashFinder.this.isCurrentView(this.view)) {
                    if (tracer.checked) {
                        StashFinder.this.tracerPositions.put(tracerKey, new Vec3(stash.anchorX, stash.anchorY, stash.anchorZ));
                    } else {
                        StashFinder.this.tracerPositions.remove(tracerKey);
                    }
                }
            };
            WButton go = (WButton)actions.add(this.theme.button("Go")).widget();
            go.action = () -> {
                if (StashFinder.this.isCurrentView(this.view)) {
                    PathManagers.get().moveTo(new BlockPos(stash.anchorX, stash.anchorY, stash.anchorZ), true);
                }
            };
            WMinus delete = (WMinus)actions.add(this.theme.minus()).widget();
            delete.action = () -> {
                if (StashFinder.this.isCurrentView(this.view)) {
                    StashFinder.this.removeWaypointsFor(cluster.members(), stash.dimension);

                    for (StashChunk member : cluster.members()) {
                        StashFinder.this.forget(member);
                    }

                    StashFinder.this.tracerPositions.remove(tracerKey);
                    StashFinder.this.save();
                    this.fill(table);
                }
            };
            return actions;
        }

        private Comparator<StashFinder.Cluster> comparator() {
            return switch (this.sortBy) {
                case Score -> Comparator.comparingInt(cluster -> -cluster.merged().score(StashFinder.this.tuning, cluster.merged().markers));
                case Newest -> Comparator.comparingLong(cluster -> -cluster.merged().lastSeen);
                case Distance -> Comparator.comparingDouble(
                    cluster -> {
                        if (StashFinder.this.mc.player == null) {
                            return 0.0;
                        } else {
                            StashChunk stash = cluster.merged();
                            return StashFinder.this.mc
                                .player
                                .position()
                                .distanceToSqr(stash.anchorX, StashFinder.this.mc.player.getY(), stash.anchorZ);
                        }
                    }
                );
            };
        }
    }

    private class StashTuningScreen extends WindowScreen {
        public StashTuningScreen(GuiTheme theme) {
            super(theme, "StashFinder weights");
        }

        public void initWidgets() {
            this.add(this.theme.label("Points: what each one is worth. Ignore: how many of it every chunk may hold before any of them count."));
            this.add(
                this.theme
                    .label("Structures still explain their own loot on top of this; hover a name for what it counts as.")
                    .color(this.theme.textSecondaryColor())
            );
            this.add(this.theme.horizontalSeparator()).expandX();
            this.add(this.theme.settings(StashFinder.this.tuningSettings)).expandX();
            this.add(this.theme.horizontalSeparator()).expandX();
            WHorizontalList buttons = (WHorizontalList)this.add(this.theme.horizontalList()).widget();
            WButton reset = (WButton)buttons.add(this.theme.button("Reset all")).widget();
            reset.action = () -> {
                StashFinder.this.tuningSettings.reset();
                this.reload();
            };
            WButton back = (WButton)buttons.add(this.theme.button("Back")).widget();
            back.action = this::onClose;
        }
    }

    record StashView(File file, List<StashChunk> chunks) {
        boolean sameFile(File liveFile, File loadedFile) {
            return this.file != null && this.file.equals(liveFile) && this.file.equals(loadedFile);
        }

        boolean matches(File liveFile, File loadedFile, List<StashChunk> currentChunks) {
            return this.sameFile(liveFile, loadedFile) && this.chunks == currentChunks;
        }
    }

    private record TracerKey(ChunkPos chunkPos, String dimension) {
    }
}
