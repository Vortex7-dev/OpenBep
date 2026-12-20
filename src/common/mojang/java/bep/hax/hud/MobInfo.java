package bep.hax.hud;

import bep.hax.Bep;
import bep.hax.util.Lang;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.Set;
import java.util.UUID;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class MobInfo extends HudElement {
    public static final HudElementInfo<MobInfo> INFO = new HudElementInfo(Bep.HUD_GROUP, "MobInfo", "Track mob spawns and density.", MobInfo::new);
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgFilter = this.settings.createGroup("Filter");
    private final SettingGroup sgDisplay = this.settings.createGroup("Display");
    private final SettingGroup sgGraph = this.settings.createGroup("Graph");
    private final SettingGroup sgColors = this.settings.createGroup("Colors");
    private final Setting<Boolean> trackSpawnRate = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("track-spawn-rate")).description("Calculate spawns per hour.")).defaultValue(true)).build());
    private final Setting<Integer> rateUpdateInterval = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("rate-update"))
                            .description("Ticks between rate updates."))
                        .defaultValue(100))
                    .min(20)
                    .max(600)
                    .sliderRange(20, 600)
                    .visible(this.trackSpawnRate::get))
                .build()
        );
    private final Setting<Boolean> trackDensity = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("track-density")).description("Track mob density in area.")).defaultValue(true)).build());
    private final Setting<Integer> scanRadius = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("scan-radius"))
                            .description("Radius to scan in chunks."))
                        .defaultValue(8))
                    .min(1)
                    .max(32)
                    .sliderRange(1, 32)
                    .visible(this.trackDensity::get))
                .build()
        );
    private final Setting<Integer> densityAlert = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("density-alert"))
                            .description("Highlight when mob count exceeds this."))
                        .defaultValue(30))
                    .min(10)
                    .max(100)
                    .sliderRange(10, 100)
                    .visible(this.trackDensity::get))
                .build()
        );
    private final Setting<Boolean> resetOnDimension = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("reset-on-dimension")).description("Reset when changing dimensions.")).defaultValue(true)).build()
        );
    private final Setting<Double> textScale = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("text-scale"))
                    .description("Scale of the text."))
                .defaultValue(1.0)
                .min(0.5)
                .sliderRange(0.5, 3.0)
                .build()
        );
    private final Setting<Boolean> textShadow = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("text-shadow")).description("Render shadow behind text.")).defaultValue(true)).build());
    private final Setting<Set<EntityType<?>>> entities = this.sgFilter
        .add(
            ((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)new meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder()
                            .name("entities"))
                        .description("Entities to track."))
                    .defaultValue(getDefaults()))
                .build()
        );
    private final Setting<Boolean> excludePlayer = this.sgFilter
        .add(((Builder)((Builder)((Builder)new Builder().name("exclude-player")).description("Exclude the player from mob count.")).defaultValue(true)).build());
    private final Setting<Boolean> showTitle = this.sgDisplay.add(((Builder)((Builder)new Builder().name("title")).defaultValue(true)).build());
    private final Setting<Boolean> showRate = this.sgDisplay
        .add(((Builder)((Builder)((Builder)new Builder().name("spawn-rate")).defaultValue(true)).visible(this.trackSpawnRate::get)).build());
    private final Setting<Boolean> showNearby = this.sgDisplay.add(((Builder)((Builder)new Builder().name("nearby-count")).defaultValue(true)).build());
    private final Setting<Boolean> showTotal = this.sgDisplay
        .add(((Builder)((Builder)((Builder)new Builder().name("total-spawned")).defaultValue(true)).visible(this.trackSpawnRate::get)).build());
    private final Setting<Boolean> showDensityValue = this.sgDisplay
        .add(((Builder)((Builder)((Builder)new Builder().name("density-value")).defaultValue(true)).visible(this.trackDensity::get)).build());
    private final Setting<Boolean> showTime = this.sgDisplay.add(((Builder)((Builder)new Builder().name("session-time")).defaultValue(true)).build());
    private final Setting<Boolean> showRateGraph = this.sgGraph
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("spawn-rate-graph")).description("Show spawn rate graph.")).defaultValue(true))
                    .visible(this.trackSpawnRate::get))
                .build()
        );
    private final Setting<Boolean> showCountGraph = this.sgGraph
        .add(((Builder)((Builder)((Builder)new Builder().name("mob-count-graph")).description("Show mob count graph.")).defaultValue(true)).build());
    private final Setting<Integer> graphWidth = this.sgGraph
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("width"))
                        .description("Graph width."))
                    .defaultValue(200))
                .min(100)
                .max(400)
                .sliderRange(100, 400)
                .build()
        );
    private final Setting<Integer> graphHeight = this.sgGraph
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("height"))
                        .description("Graph height."))
                    .defaultValue(60))
                .min(30)
                .max(150)
                .sliderRange(30, 150)
                .build()
        );
    private final Setting<Integer> graphPoints = this.sgGraph
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("data-points"))
                        .description("Number of data points."))
                    .defaultValue(30))
                .min(10)
                .max(60)
                .sliderRange(10, 60)
                .build()
        );
    private final Setting<Integer> graphUpdate = this.sgGraph
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("update-rate"))
                        .description("Ticks between graph updates."))
                    .defaultValue(20))
                .min(5)
                .max(100)
                .sliderRange(5, 100)
                .build()
        );
    private final Setting<Boolean> showGrid = this.sgGraph
        .add(((Builder)((Builder)((Builder)new Builder().name("grid")).description("Show grid lines.")).defaultValue(true)).build());
    private final Setting<SettingColor> titleColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("title-color"))
                    .description("Title text color."))
                .defaultValue(new SettingColor(255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> titleAlertColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("title-alert-color"))
                    .description("Title color when density alert triggered."))
                .defaultValue(new SettingColor(255, 100, 100))
                .build()
        );
    private final Setting<SettingColor> rateHighColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("rate-high-color"))
                    .description("Spawn rate color (>3000/hr)."))
                .defaultValue(new SettingColor(100, 200, 255))
                .build()
        );
    private final Setting<SettingColor> rateGoodColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("rate-good-color"))
                    .description("Spawn rate color (>1000/hr)."))
                .defaultValue(new SettingColor(100, 255, 100))
                .build()
        );
    private final Setting<SettingColor> rateMedColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("rate-medium-color"))
                    .description("Spawn rate color (>300/hr)."))
                .defaultValue(new SettingColor(255, 255, 100))
                .build()
        );
    private final Setting<SettingColor> rateLowColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("rate-low-color"))
                    .description("Spawn rate color (<300/hr)."))
                .defaultValue(new SettingColor(255, 100, 100))
                .build()
        );
    private final Setting<SettingColor> nearbyHighColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("nearby-high-color"))
                    .description("Nearby count color (>=alert)."))
                .defaultValue(new SettingColor(255, 100, 100))
                .build()
        );
    private final Setting<SettingColor> nearbyMedColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("nearby-medium-color"))
                    .description("Nearby count color (>=alert/2)."))
                .defaultValue(new SettingColor(255, 255, 100))
                .build()
        );
    private final Setting<SettingColor> nearbyLowColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("nearby-low-color"))
                    .description("Nearby count color (<alert/2)."))
                .defaultValue(new SettingColor(100, 200, 255))
                .build()
        );
    private final Setting<SettingColor> totalColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("total-color"))
                    .description("Total spawned color."))
                .defaultValue(new SettingColor(255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> densityColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("density-color"))
                    .description("Density value color."))
                .defaultValue(new SettingColor(100, 255, 100))
                .build()
        );
    private final Setting<SettingColor> timeColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("time-color"))
                    .description("Session time color."))
                .defaultValue(new SettingColor(200, 200, 200))
                .build()
        );
    private final Setting<SettingColor> graphBgColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("graph-background-color"))
                    .description("Graph background color."))
                .defaultValue(new SettingColor(20, 20, 20, 180))
                .build()
        );
    private final Setting<SettingColor> graphGridColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("graph-grid-color"))
                    .description("Graph grid line color."))
                .defaultValue(new SettingColor(60, 60, 60, 100))
                .build()
        );
    private final Setting<SettingColor> graphLabelColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("graph-label-color"))
                    .description("Graph label color."))
                .defaultValue(new SettingColor(100, 255, 100))
                .build()
        );
    private final Setting<SettingColor> graphPeakColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("graph-peak-color"))
                    .description("Peak value label color."))
                .defaultValue(new SettingColor(255, 100, 100))
                .build()
        );
    private final Set<UUID> tracked = Collections.synchronizedSet(new LinkedHashSet<>());
    private final Set<UUID> nearby = Collections.synchronizedSet(new HashSet<>());
    private final LinkedList<Double> rateHistory = new LinkedList<>();
    private final LinkedList<Integer> countHistory = new LinkedList<>();
    private long sessionStart = System.currentTimeMillis();
    private int totalSpawned = 0;
    private double spawnRate = 0.0;
    private double density = 0.0;
    private int ticks = 0;
    private int lastTotal = 0;
    private String lastDim = "";
    private WeakReference<Level> lastWorld = new WeakReference<>(null);
    private WeakReference<Object> lastConnection = new WeakReference<>(null);
    private int graphTicks = 0;
    private int peakCount = 0;
    private static final double TICKS_PER_HOUR = 72000.0;

    public MobInfo() {
        super(INFO);
    }

    private static Set<EntityType<?>> getDefaults() {
        Set<EntityType<?>> set = new HashSet<>();
        set.add(EntityTypes.ZOMBIE);
        set.add(EntityTypes.SKELETON);
        set.add(EntityTypes.CREEPER);
        set.add(EntityTypes.SPIDER);
        set.add(EntityTypes.ENDERMAN);
        return set;
    }

    public void render(HudRenderer renderer) {
        if (MeteorClient.mc.level != null && MeteorClient.mc.player != null) {
            double posY = this.y;
            double width = 0.0;
            double h = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
            double spacing = 2.0;
            if ((Boolean)this.showTitle.get()) {
                String title = Lang.tr("Mob Info");
                SettingColor col = (SettingColor)this.titleColor.get();
                if ((Boolean)this.trackDensity.get() && this.nearby.size() >= (Integer)this.densityAlert.get()) {
                    col = (SettingColor)this.titleAlertColor.get();
                }

                width = Math.max(width, renderer.textWidth(title, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(title, this.x, posY, col, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showRate.get() && (Boolean)this.trackSpawnRate.get()) {
                String text = this.format(this.spawnRate) + "/hr";
                width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(text, this.x, posY, this.getColorForRate(this.spawnRate), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showNearby.get()) {
                String text = Lang.f("Nearby: %s", this.nearby.size());
                width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(text, this.x, posY, this.getColorForNearby(this.nearby.size()), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showTotal.get() && (Boolean)this.trackSpawnRate.get()) {
                String text = Lang.f("Total: %s", this.totalSpawned);
                width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(text, this.x, posY, (Color)this.totalColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showDensityValue.get() && (Boolean)this.trackDensity.get()) {
                String text = Lang.f("Density: %.2f/chunk", this.density);
                width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(text, this.x, posY, (Color)this.densityColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showTime.get()) {
                String text = this.formatSessionTime(System.currentTimeMillis() - this.sessionStart);
                width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                renderer.text(text, this.x, posY, (Color)this.timeColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                posY += h + spacing;
            }

            if ((Boolean)this.showRateGraph.get() && (Boolean)this.trackSpawnRate.get() && this.rateHistory.size() >= 2) {
                posY += 4.0;
                posY = this.renderRateGraph(renderer, posY);
                width = Math.max(width, (double)((Integer)this.graphWidth.get()).intValue());
            }

            if ((Boolean)this.showCountGraph.get() && this.countHistory.size() >= 2) {
                posY += 4.0;
                posY = this.renderCountGraph(renderer, posY);
                width = Math.max(width, (double)((Integer)this.graphWidth.get()).intValue());
            }

            this.setSize(width, posY - this.y);
        } else {
            if (this.isInEditor()) {
                this.renderEditorPreview(renderer);
            } else {
                this.setSize(0.0, 0.0);
            }
        }
    }

    private void renderEditorPreview(HudRenderer renderer) {
        double posY = this.y;
        double width = 0.0;
        double h = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double spacing = 2.0;
        int sampleNearby = 24;
        if ((Boolean)this.showTitle.get()) {
            String title = Lang.tr("Mob Info");
            width = Math.max(width, renderer.textWidth(title, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(title, this.x, posY, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showRate.get() && (Boolean)this.trackSpawnRate.get()) {
            String text = this.format(1240.0) + "/hr";
            width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(text, this.x, posY, this.getColorForRate(1240.0), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showNearby.get()) {
            String text = Lang.f("Nearby: %s", sampleNearby);
            width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(text, this.x, posY, this.getColorForNearby(sampleNearby), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showTotal.get() && (Boolean)this.trackSpawnRate.get()) {
            String text = Lang.f("Total: %s", 843);
            width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(text, this.x, posY, (Color)this.totalColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showDensityValue.get() && (Boolean)this.trackDensity.get()) {
            String text = Lang.f("Density: %.2f/chunk", 0.12);
            width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(text, this.x, posY, (Color)this.densityColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showTime.get()) {
            String text = this.formatSessionTime(754000L);
            width = Math.max(width, renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            renderer.text(text, this.x, posY, (Color)this.timeColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            posY += h + spacing;
        }

        if ((Boolean)this.showRateGraph.get() && (Boolean)this.trackSpawnRate.get()) {
            posY += 4.0;
            posY = this.renderGraphFrame(renderer, Lang.tr("Spawn Rate"), posY);
            width = Math.max(width, (double)((Integer)this.graphWidth.get()).intValue());
        }

        if ((Boolean)this.showCountGraph.get()) {
            posY += 4.0;
            posY = this.renderGraphFrame(renderer, Lang.tr("Mob Count"), posY);
            width = Math.max(width, (double)((Integer)this.graphWidth.get()).intValue());
        }

        this.setSize(width, posY - this.y);
    }

    private double renderGraphFrame(HudRenderer renderer, String title, double startY) {
        double gx = this.x;
        double w = ((Integer)this.graphWidth.get()).intValue();
        double h = ((Integer)this.graphHeight.get()).intValue();
        double spacing = 2.0;
        renderer.text(title, gx, startY, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double gy = startY + (renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get()) + spacing);
        renderer.quad(gx, gy, w, h, (Color)this.graphBgColor.get());
        if ((Boolean)this.showGrid.get()) {
            for (int i = 1; i <= 4; i++) {
                double gridY = gy + h - h * i / 4.0;
                renderer.quad(gx, gridY, w, 1.0, (Color)this.graphGridColor.get());
            }
        }

        return gy + h + 4.0;
    }

    private double renderRateGraph(HudRenderer renderer, double startY) {
        double gx = this.x;
        double w = ((Integer)this.graphWidth.get()).intValue();
        double h = ((Integer)this.graphHeight.get()).intValue();
        double spacing = 2.0;
        String title = Lang.tr("Spawn Rate");
        renderer.text(title, gx, startY, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double gy = startY + (renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get()) + spacing);
        renderer.quad(gx, gy, w, h, (Color)this.graphBgColor.get());
        double max = 1.0;

        for (double v : this.rateHistory) {
            if (v > max) {
                max = v;
            }
        }

        if ((Boolean)this.showGrid.get()) {
            for (int i = 1; i <= 4; i++) {
                double gridY = gy + h - h * i / 4.0;
                renderer.quad(gx, gridY, w, 1.0, (Color)this.graphGridColor.get());
            }
        }

        for (int i = 0; i < this.rateHistory.size() - 1; i++) {
            double v1 = this.rateHistory.get(i);
            double v2 = this.rateHistory.get(i + 1);
            double x1 = gx + (double)i / (this.rateHistory.size() - 1) * w;
            double x2 = gx + (double)(i + 1) / (this.rateHistory.size() - 1) * w;
            double y1 = gy + h - v1 / max * h;
            double y2 = gy + h - v2 / max * h;
            this.drawLine(renderer, x1, y1, x2, y2, this.getColorForRate(v2));
        }

        String label = this.format(this.spawnRate) + "/hr";
        double lw = renderer.textWidth(label, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        renderer.text(
            label,
            gx + w - lw,
            gy - renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get()) - spacing,
            (Color)this.graphLabelColor.get(),
            (Boolean)this.textShadow.get(),
            (Double)this.textScale.get()
        );
        return gy + h + 4.0;
    }

    private double renderCountGraph(HudRenderer renderer, double startY) {
        double gx = this.x;
        double w = ((Integer)this.graphWidth.get()).intValue();
        double h = ((Integer)this.graphHeight.get()).intValue();
        double spacing = 2.0;
        String title = Lang.tr("Mob Count");
        renderer.text(title, gx, startY, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double gy = startY + (renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get()) + spacing);
        renderer.quad(gx, gy, w, h, (Color)this.graphBgColor.get());
        int max = 1;

        for (int c : this.countHistory) {
            if (c > max) {
                max = c;
            }
        }

        if ((Boolean)this.showGrid.get()) {
            for (int i = 1; i <= 4; i++) {
                double gridY = gy + h - h * i / 4.0;
                renderer.quad(gx, gridY, w, 1.0, (Color)this.graphGridColor.get());
            }
        }

        for (int i = 0; i < this.countHistory.size() - 1; i++) {
            int c1 = this.countHistory.get(i);
            int c2 = this.countHistory.get(i + 1);
            double x1 = gx + (double)i / (this.countHistory.size() - 1) * w;
            double x2 = gx + (double)(i + 1) / (this.countHistory.size() - 1) * w;
            double y1 = gy + h - (double)c1 / max * h;
            double y2 = gy + h - (double)c2 / max * h;
            SettingColor fill = this.getColorForCount(c2);
            this.drawFill(renderer, x1, y1, x2, y2, gy + h, fill);
            this.drawLine(renderer, x1, y1, x2, y2, fill);
        }

        String label = Lang.f("Now: %s", this.nearby.size());
        double lw = renderer.textWidth(label, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        renderer.text(
            label,
            gx + w - lw,
            gy - renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get()) - spacing,
            (Color)this.graphLabelColor.get(),
            (Boolean)this.textShadow.get(),
            (Double)this.textScale.get()
        );
        String peak = Lang.f("Peak: %s", this.peakCount);
        renderer.text(peak, gx + spacing, gy + spacing, (Color)this.graphPeakColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        return gy + h + 4.0;
    }

    private void drawLine(HudRenderer renderer, double x1, double y1, double x2, double y2, SettingColor color) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len != 0.0) {
            double nx = -dy / len;
            double ny = dx / len;
            renderer.triangle(x1 - nx, y1 - ny, x1 + nx, y1 + ny, x2 + nx, y2 + ny, color);
            renderer.triangle(x2 + nx, y2 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny, color);
            renderer.quad(x1 - 1.0, y1 - 1.0, 2.0, 2.0, color);
            renderer.quad(x2 - 1.0, y2 - 1.0, 2.0, 2.0, color);
        }
    }

    private void drawFill(HudRenderer renderer, double x1, double y1, double x2, double y2, double bottom, SettingColor color) {
        SettingColor fillColor = new SettingColor(color.r, color.g, color.b, 60);
        int steps = Math.max(1, (int)(x2 - x1));

        for (int i = 0; i <= steps; i++) {
            double t = (double)i / steps;
            double px = x1 + (x2 - x1) * t;
            double py = y1 + (y2 - y1) * t;
            double ph = bottom - py;
            renderer.quad(px, py, 1.0, ph, fillColor);
        }
    }

    private SettingColor getColorForNearby(int count) {
        if ((Boolean)this.trackDensity.get()) {
            int alert = (Integer)this.densityAlert.get();
            if (count >= alert) {
                return (SettingColor)this.nearbyHighColor.get();
            } else {
                return count >= alert / 2 ? (SettingColor)this.nearbyMedColor.get() : (SettingColor)this.nearbyLowColor.get();
            }
        } else {
            return (SettingColor)this.titleColor.get();
        }
    }

    private SettingColor getColorForCount(int count) {
        if ((Boolean)this.trackDensity.get()) {
            int alert = (Integer)this.densityAlert.get();
            if (count >= alert) {
                return (SettingColor)this.nearbyHighColor.get();
            } else {
                return count >= alert / 2 ? (SettingColor)this.nearbyMedColor.get() : (SettingColor)this.nearbyLowColor.get();
            }
        } else {
            return (SettingColor)this.graphLabelColor.get();
        }
    }

    public void tick(HudRenderer renderer) {
        if (this.isActive()) {
            if (MeteorClient.mc.level != null && MeteorClient.mc.player != null) {
                Level world = MeteorClient.mc.level;
                String dim = world.dimension().identifier().toString();
                Object connection = MeteorClient.mc.getConnection();
                boolean newConnection = this.lastConnection.get() != connection;
                boolean newWorld = this.lastWorld.get() != world;
                boolean dimChanged = !dim.equals(this.lastDim);
                if (newConnection || newWorld || dimChanged) {
                    boolean doReset = newConnection || !dimChanged || (Boolean)this.resetOnDimension.get();
                    this.lastConnection = new WeakReference<>(connection);
                    this.lastWorld = new WeakReference<>(world);
                    this.lastDim = dim;
                    if (doReset) {
                        this.reset();
                        return;
                    }
                }

                this.nearby.clear();

                for (Entity e : MeteorClient.mc.level.entitiesForRendering()) {
                    if (e instanceof LivingEntity
                        && ((Set)this.entities.get()).contains(e.getType())
                        && (!(Boolean)this.excludePlayer.get() || e != MeteorClient.mc.player)) {
                        UUID id = e.getUUID();
                        if ((Boolean)this.trackSpawnRate.get() && !this.tracked.contains(id)) {
                            this.tracked.add(id);
                            this.totalSpawned++;
                        }

                        if (e.isAlive()) {
                            double dist = MeteorClient.mc.player.distanceTo(e);
                            double scanRadiusBlocks = ((Integer)this.scanRadius.get()).intValue() * 16.0;
                            if ((Boolean)this.trackDensity.get() && dist <= scanRadiusBlocks) {
                                this.nearby.add(id);
                            } else if (!(Boolean)this.trackDensity.get()) {
                                this.nearby.add(id);
                            }
                        }
                    }
                }

                if ((Boolean)this.trackDensity.get()) {
                    double r = ((Integer)this.scanRadius.get()).intValue();
                    double area = Math.PI * r * r;
                    this.density = area > 0.0 ? this.nearby.size() / area : 0.0;
                }

                if ((Boolean)this.trackSpawnRate.get()) {
                    this.ticks++;
                    if (this.ticks >= (Integer)this.rateUpdateInterval.get()) {
                        int spawned = this.totalSpawned - this.lastTotal;
                        this.lastTotal = this.totalSpawned;
                        this.spawnRate = (double)spawned / ((Integer)this.rateUpdateInterval.get()).intValue() * 72000.0;
                        this.ticks = 0;
                    }
                }

                if (this.nearby.size() > this.peakCount) {
                    this.peakCount = this.nearby.size();
                }

                this.graphTicks++;
                if (this.graphTicks >= (Integer)this.graphUpdate.get()) {
                    if ((Boolean)this.trackSpawnRate.get()) {
                        this.rateHistory.add(this.spawnRate);

                        while (this.rateHistory.size() > this.graphPoints.get()) {
                            this.rateHistory.removeFirst();
                        }
                    }

                    this.countHistory.add(this.nearby.size());

                    while (this.countHistory.size() > this.graphPoints.get()) {
                        this.countHistory.removeFirst();
                    }

                    this.graphTicks = 0;
                }

                if (this.tracked.size() > 10000) {
                    Set<UUID> loaded = new HashSet<>();

                    for (Entity ex : MeteorClient.mc.level.entitiesForRendering()) {
                        loaded.add(ex.getUUID());
                    }

                    synchronized (this.tracked) {
                        Iterator<UUID> it = this.tracked.iterator();

                        while (this.tracked.size() > 8000 && it.hasNext()) {
                            if (!loaded.contains(it.next())) {
                                it.remove();
                            }
                        }
                    }
                }
            }
        }
    }

    private void reset() {
        this.tracked.clear();
        this.nearby.clear();
        this.rateHistory.clear();
        this.countHistory.clear();
        this.totalSpawned = 0;
        this.lastTotal = 0;
        this.spawnRate = 0.0;
        this.density = 0.0;
        this.ticks = 0;
        this.graphTicks = 0;
        this.peakCount = 0;
        this.sessionStart = System.currentTimeMillis();
    }

    private String formatSessionTime(long millis) {
        long sec = millis / 1000L;
        long min = sec / 60L;
        long hrs = min / 60L;
        if (hrs > 0L) {
            return hrs + "h " + min % 60L + "m";
        } else {
            return min > 0L ? min + "m " + sec % 60L + "s" : sec + "s";
        }
    }

    private String format(double num) {
        if (num < 1000.0) {
            return String.format("%.0f", num);
        } else {
            return num < 1000000.0 ? String.format("%.1fk", num / 1000.0) : String.format("%.1fm", num / 1000000.0);
        }
    }

    private SettingColor getColorForRate(double rate) {
        if (rate > 3000.0) {
            return (SettingColor)this.rateHighColor.get();
        } else if (rate > 1000.0) {
            return (SettingColor)this.rateGoodColor.get();
        } else {
            return rate > 300.0 ? (SettingColor)this.rateMedColor.get() : (SettingColor)this.rateLowColor.get();
        }
    }
}
