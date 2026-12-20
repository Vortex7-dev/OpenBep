package bep.hax.hud;

import bep.hax.Bep;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.ElytraRecast;
import bep.hax.modules.ElytraSwap;
import bep.hax.modules.TrailFollower;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.util.Lang;
import java.lang.ref.WeakReference;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

public class ElytraHelperHud extends HudElement {
    public static final HudElementInfo<ElytraHelperHud> INFO = new HudElementInfo(
        Bep.HUD_GROUP,
        "elytra-helper",
        "Central flight info panel: elytra durability, flight time estimates, session stats, and hunt module status.",
        ElytraHelperHud::new
    );
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgSections = this.settings.createGroup("Sections");
    private final SettingGroup sgColors = this.settings.createGroup("Colors");
    private final Setting<Double> textScale = this.sgGeneral
        .add(((Builder)((Builder)new Builder().name("text-scale")).description("Scale of the text.")).defaultValue(1.0).min(0.5).sliderRange(0.5, 3.0).build());
    private final Setting<Boolean> textShadow = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("text-shadow"))
                        .description("Render shadow behind text."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> compactMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("compact-mode"))
                        .description("Use shorter labels for a smaller HUD footprint."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> showTitle = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-title"))
                        .description("Display the HUD title."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showEquipped = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-equipped"))
                        .description("Show equipped elytra durability and estimated remaining flight time."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showInventory = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-inventory"))
                        .description("Show total flight time from all elytras in inventory."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showSession = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-session"))
                        .description("Show session flying time and distance traveled."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showSpeed = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-speed"))
                        .description("Show current flight speed."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showModuleStatus = this.sgSections
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-module-status"))
                        .description("Show status of hunt modules (AreaLoader, TrailFollower, ElytraSwap, etc.)."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<SettingColor> titleColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("title-color"))
                    .description("Color for the title."))
                .defaultValue(new SettingColor(255, 170, 0, 255))
                .build()
        );
    private final Setting<SettingColor> labelColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("label-color"))
                    .description("Color for labels."))
                .defaultValue(new SettingColor(180, 180, 180, 255))
                .build()
        );
    private final Setting<SettingColor> valueColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("value-color"))
                    .description("Color for values."))
                .defaultValue(new SettingColor(255, 255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> goodColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("good-color"))
                    .description("Color for healthy durability / active modules."))
                .defaultValue(new SettingColor(85, 255, 85, 255))
                .build()
        );
    private final Setting<SettingColor> warnColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("warn-color"))
                    .description("Color for medium durability warnings."))
                .defaultValue(new SettingColor(255, 255, 85, 255))
                .build()
        );
    private final Setting<SettingColor> dangerColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("danger-color"))
                    .description("Color for low durability / inactive modules."))
                .defaultValue(new SettingColor(255, 85, 85, 255))
                .build()
        );
    private final Setting<SettingColor> sectionColor = this.sgColors
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("section-color"))
                    .description("Color for section headers."))
                .defaultValue(new SettingColor(255, 170, 0, 255))
                .build()
        );
    private static final double MAX_TICK_DISTANCE = 10.0;
    private static final long MAX_TICK_MS = 1000L;
    private long sessionStartTime = 0L;
    private long lastSessionUpdateMs = 0L;
    private long sessionFlyingMs = 0L;
    private boolean wasFlying = false;
    private Vec3 sessionStartPos = null;
    private Vec3 lastRenderPos = null;
    private double sessionDistance = 0.0;
    private int invElytras = 0;
    private double invFlightSeconds = 0.0;
    private WeakReference<ClientLevel> lastLevel = new WeakReference<>(null);

    public ElytraHelperHud() {
        super(INFO);
    }

    public void tick(HudRenderer renderer) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            if (MeteorClient.mc.level != this.lastLevel.get()) {
                this.resetSession();
                this.lastLevel = new WeakReference<>(MeteorClient.mc.level);
            }

            long now = System.currentTimeMillis();
            boolean isFlying = MeteorClient.mc.player.isFallFlying();
            if (isFlying && !this.wasFlying) {
                if (this.sessionStartTime == 0L) {
                    this.sessionStartTime = now;
                    this.sessionStartPos = MeteorClient.mc.player.position();
                    this.sessionDistance = 0.0;
                }

                this.lastRenderPos = MeteorClient.mc.player.position();
                this.lastSessionUpdateMs = now;
            }

            if (isFlying) {
                this.sessionFlyingMs = this.sessionFlyingMs + Math.min(Math.max(0L, now - this.lastSessionUpdateMs), 1000L);
                Vec3 currentPos = MeteorClient.mc.player.position();
                if (this.lastRenderPos != null) {
                    double moved = currentPos.distanceTo(this.lastRenderPos);
                    if (moved <= 10.0) {
                        this.sessionDistance += moved;
                    }
                }

                this.lastRenderPos = currentPos;
            } else {
                this.lastRenderPos = null;
            }

            this.lastSessionUpdateMs = now;
            this.wasFlying = isFlying;
            if ((Boolean)this.showInventory.get()) {
                int elytras = 0;
                double flightSeconds = 0.0;

                for (int i = 0; i < 36; i++) {
                    ItemStack stack = MeteorClient.mc.player.getInventory().getItem(i);
                    if (stack.getItem() == Items.ELYTRA) {
                        int dur = stack.getMaxDamage() - stack.getDamageValue();
                        int ub = this.getUnbreakingLevel(stack);
                        flightSeconds += this.calcFlightSeconds(dur, ub);
                        elytras++;
                    }
                }

                ItemStack chest = MeteorClient.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chest.getItem() == Items.ELYTRA) {
                    int dur = chest.getMaxDamage() - chest.getDamageValue();
                    int ub = this.getUnbreakingLevel(chest);
                    flightSeconds += this.calcFlightSeconds(dur, ub);
                    elytras++;
                }

                ItemStack offhand = MeteorClient.mc.player.getOffhandItem();
                if (offhand.getItem() == Items.ELYTRA) {
                    flightSeconds += this.calcFlightSeconds(offhand.getMaxDamage() - offhand.getDamageValue(), this.getUnbreakingLevel(offhand));
                    elytras++;
                }

                this.invElytras = elytras;
                this.invFlightSeconds = flightSeconds;
            }
        } else {
            this.resetSession();
            this.lastLevel.clear();
        }
    }

    public void render(HudRenderer renderer) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            long now = System.currentTimeMillis();
            double curX = this.x;
            double curY = this.y;
            double lineH = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
            double spacing = 2.0;
            double maxW = 0.0;
            if ((Boolean)this.showTitle.get()) {
                String title = this.compactMode.get() ? Lang.tr("Elytra") : Lang.tr("Elytra Helper");
                maxW = Math.max(maxW, this.drawText(renderer, title, curX, curY, (SettingColor)this.titleColor.get()));
                curY += lineH + spacing;
            }

            if ((Boolean)this.showEquipped.get()) {
                ItemStack chest = MeteorClient.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chest.getItem() == Items.ELYTRA) {
                    int durability = chest.getMaxDamage() - chest.getDamageValue();
                    int maxDurability = chest.getMaxDamage();
                    int unbreaking = this.getUnbreakingLevel(chest);
                    double flightSeconds = this.calcFlightSeconds(durability, unbreaking);
                    String durText = durability + "/" + maxDurability;
                    if (unbreaking > 0) {
                        durText = durText + " (U" + unbreaking + ")";
                    }

                    String timeText = this.formatTime((long)flightSeconds);
                    SettingColor durColor = this.getDurabilityColor(durability, maxDurability);
                    String label = this.compactMode.get() ? Lang.tr("Eq: ") : Lang.tr("Equipped: ");
                    maxW = Math.max(maxW, this.drawLabelValue(renderer, label, durText + " | " + timeText, curX, curY, durColor));
                } else {
                    String label = this.compactMode.get() ? Lang.tr("Eq: ") : Lang.tr("Equipped: ");
                    maxW = Math.max(maxW, this.drawLabelValue(renderer, label, Lang.tr("None"), curX, curY, (SettingColor)this.dangerColor.get()));
                }

                curY += lineH + spacing;
            }

            if ((Boolean)this.showInventory.get()) {
                String invLabel = this.compactMode.get() ? Lang.tr("Inv: ") : Lang.tr("Inventory: ");
                String invValue = this.invElytras + "x | " + this.formatTime((long)this.invFlightSeconds);
                SettingColor invColor = this.invElytras > 2
                    ? (SettingColor)this.goodColor.get()
                    : (this.invElytras > 0 ? (SettingColor)this.warnColor.get() : (SettingColor)this.dangerColor.get());
                maxW = Math.max(maxW, this.drawLabelValue(renderer, invLabel, invValue, curX, curY, invColor));
                curY += lineH + spacing;
            }

            if ((Boolean)this.showSession.get()) {
                maxW = Math.max(
                    maxW,
                    this.drawText(
                        renderer,
                        this.compactMode.get() ? Lang.tr("-- Session --") : Lang.tr("--- Session ---"),
                        curX,
                        curY,
                        (SettingColor)this.sectionColor.get()
                    )
                );
                curY += lineH + spacing;
                long flyingSeconds = this.sessionFlyingMs / 1000L;
                String flyLabel = this.compactMode.get() ? Lang.tr("Fly: ") : Lang.tr("Flying: ");
                maxW = Math.max(maxW, this.drawLabelValue(renderer, flyLabel, this.formatTime(flyingSeconds), curX, curY, (SettingColor)this.valueColor.get()));
                curY += lineH + spacing;
                if (this.sessionStartTime > 0L) {
                    long sessionSeconds = (now - this.sessionStartTime) / 1000L;
                    String sessLabel = this.compactMode.get() ? Lang.tr("Sess: ") : Lang.tr("Session: ");
                    maxW = Math.max(
                        maxW, this.drawLabelValue(renderer, sessLabel, this.formatTime(sessionSeconds), curX, curY, (SettingColor)this.valueColor.get())
                    );
                    curY += lineH + spacing;
                }

                String distLabel = this.compactMode.get() ? Lang.tr("Dist: ") : Lang.tr("Distance: ");
                maxW = Math.max(
                    maxW, this.drawLabelValue(renderer, distLabel, this.formatDistance(this.sessionDistance), curX, curY, (SettingColor)this.valueColor.get())
                );
                curY += lineH + spacing;
                if (this.sessionStartPos != null) {
                    double distFromStart = MeteorClient.mc.player.position().distanceTo(this.sessionStartPos);
                    String startLabel = this.compactMode.get() ? Lang.tr("From start: ") : Lang.tr("From Start: ");
                    maxW = Math.max(
                        maxW, this.drawLabelValue(renderer, startLabel, this.formatDistance(distFromStart), curX, curY, (SettingColor)this.valueColor.get())
                    );
                    curY += lineH + spacing;
                }
            }

            if ((Boolean)this.showSpeed.get()) {
                double velX = MeteorClient.mc.player.getDeltaMovement().x;
                double velZ = MeteorClient.mc.player.getDeltaMovement().z;
                double velY = MeteorClient.mc.player.getDeltaMovement().y;
                double speed = Math.sqrt(velX * velX + velZ * velZ + velY * velY) * 20.0;
                String speedLabel = this.compactMode.get() ? Lang.tr("Spd: ") : Lang.tr("Speed: ");
                maxW = Math.max(
                    maxW, this.drawLabelValue(renderer, speedLabel, String.format("%.1f b/s", speed), curX, curY, (SettingColor)this.valueColor.get())
                );
                curY += lineH + spacing;
            }

            if ((Boolean)this.showModuleStatus.get()) {
                maxW = Math.max(
                    maxW,
                    this.drawText(
                        renderer,
                        this.compactMode.get() ? Lang.tr("-- Modules --") : Lang.tr("--- Modules ---"),
                        curX,
                        curY,
                        (SettingColor)this.sectionColor.get()
                    )
                );
                curY += lineH + spacing;
                maxW = Math.max(maxW, this.drawModuleStatus(renderer, "AreaLoader", "Area", AreaLoader.class, curX, curY));
                curY += lineH + spacing;
                maxW = Math.max(maxW, this.drawModuleStatus(renderer, "TrailFollower", "Trail", TrailFollower.class, curX, curY));
                curY += lineH + spacing;
                maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraSwap", "Swap", ElytraSwap.class, curX, curY));
                curY += lineH + spacing;
                maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraBounce", "Bounce", ElytraBounce.class, curX, curY));
                curY += lineH + spacing;
                maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraRecast", "Recast", ElytraRecast.class, curX, curY));
                curY += lineH + spacing;
            }

            if (curY == this.y && this.isInEditor()) {
                String label = this.compactMode.get() ? Lang.tr("Elytra") : Lang.tr("Elytra Helper");
                renderer.text(label, this.x, this.y, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                this.setSize(Math.max(renderer.textWidth(label, (Boolean)this.textShadow.get(), (Double)this.textScale.get()), 80.0), lineH);
            } else {
                this.setSize(Math.max(maxW, 80.0), curY - this.y > 0.0 ? curY - this.y - spacing : 0.0);
            }
        } else {
            if (this.isInEditor()) {
                this.renderEditorPreview(renderer);
            } else {
                this.setSize(0.0, 0.0);
            }
        }
    }

    private void resetSession() {
        this.wasFlying = false;
        this.lastRenderPos = null;
        this.sessionStartTime = 0L;
        this.sessionStartPos = null;
        this.sessionFlyingMs = 0L;
        this.sessionDistance = 0.0;
        this.invElytras = 0;
        this.invFlightSeconds = 0.0;
    }

    private int getUnbreakingLevel(ItemStack stack) {
        return Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING);
    }

    private double calcFlightSeconds(int durability, int unbreakingLevel) {
        int usable = Math.max(0, durability - 1);
        if (usable == 0) {
            return 0.0;
        } else {
            return unbreakingLevel <= 0 ? usable : (double)usable * (unbreakingLevel + 1);
        }
    }

    private double drawText(HudRenderer renderer, String text, double dx, double dy, SettingColor color) {
        renderer.text(text, dx, dy, color, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        return renderer.textWidth(text, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
    }

    private double drawLabelValue(HudRenderer renderer, String label, String value, double dx, double dy, SettingColor valueCol) {
        double lw = renderer.textWidth(label, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        renderer.text(label, dx, dy, (Color)this.labelColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        renderer.text(value, dx + lw, dy, valueCol, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double vw = renderer.textWidth(value, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
        return lw + vw;
    }

    private double drawModuleStatus(HudRenderer renderer, String name, String shortName, Class<? extends Module> clazz, double dx, double dy) {
        Module module = Modules.get().get(clazz);
        boolean active = module != null && module.isActive();
        String label = (this.compactMode.get() ? shortName : name) + ": ";
        String status = active ? Lang.tr("ON") : Lang.tr("OFF");
        SettingColor statusColor = active ? (SettingColor)this.goodColor.get() : (SettingColor)this.dangerColor.get();
        return this.drawLabelValue(renderer, label, status, dx, dy, statusColor);
    }

    private String formatTime(long totalSeconds) {
        if (totalSeconds < 0L) {
            totalSeconds = 0L;
        }

        long hours = totalSeconds / 3600L;
        long minutes = totalSeconds % 3600L / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format("%dh %02dm %02ds", hours, minutes, seconds);
        } else {
            return minutes > 0L ? String.format("%dm %02ds", minutes, seconds) : String.format("%ds", seconds);
        }
    }

    private String formatDistance(double blocks) {
        return blocks >= 1000.0 ? String.format("%.1fk", blocks / 1000.0) : String.format("%.0f", blocks);
    }

    private SettingColor getDurabilityColor(int current, int max) {
        if (max <= 0) {
            return (SettingColor)this.dangerColor.get();
        } else {
            double pct = (double)current / max;
            if (pct > 0.5) {
                return (SettingColor)this.goodColor.get();
            } else {
                return pct > 0.2 ? (SettingColor)this.warnColor.get() : (SettingColor)this.dangerColor.get();
            }
        }
    }

    private void renderEditorPreview(HudRenderer renderer) {
        double curX = this.x;
        double curY = this.y;
        double lineH = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double spacing = 2.0;
        double maxW = 0.0;
        if ((Boolean)this.showTitle.get()) {
            maxW = Math.max(
                maxW,
                this.drawText(renderer, this.compactMode.get() ? Lang.tr("Elytra") : Lang.tr("Elytra Helper"), curX, curY, (SettingColor)this.titleColor.get())
            );
            curY += lineH + spacing;
        }

        if ((Boolean)this.showEquipped.get()) {
            String eq = "318/432 (U3) | " + this.formatTime((long)this.calcFlightSeconds(318, 3));
            maxW = Math.max(
                maxW,
                this.drawLabelValue(
                    renderer, this.compactMode.get() ? Lang.tr("Eq: ") : Lang.tr("Equipped: "), eq, curX, curY, (SettingColor)this.goodColor.get()
                )
            );
            curY += lineH + spacing;
        }

        if ((Boolean)this.showInventory.get()) {
            String inv = "4x | " + this.formatTime((long)(4.0 * this.calcFlightSeconds(432, 3)));
            maxW = Math.max(
                maxW,
                this.drawLabelValue(
                    renderer, this.compactMode.get() ? Lang.tr("Inv: ") : Lang.tr("Inventory: "), inv, curX, curY, (SettingColor)this.goodColor.get()
                )
            );
            curY += lineH + spacing;
        }

        if ((Boolean)this.showSession.get()) {
            maxW = Math.max(
                maxW,
                this.drawText(
                    renderer, this.compactMode.get() ? Lang.tr("-- Session --") : Lang.tr("--- Session ---"), curX, curY, (SettingColor)this.sectionColor.get()
                )
            );
            curY += lineH + spacing;
            maxW = Math.max(
                maxW,
                this.drawLabelValue(
                    renderer, this.compactMode.get() ? Lang.tr("Fly: ") : Lang.tr("Flying: "), "12m 34s", curX, curY, (SettingColor)this.valueColor.get()
                )
            );
            curY += lineH + spacing;
            if (this.sessionStartTime > 0L) {
                maxW = Math.max(
                    maxW,
                    this.drawLabelValue(
                        renderer, this.compactMode.get() ? Lang.tr("Sess: ") : Lang.tr("Session: "), "25m 10s", curX, curY, (SettingColor)this.valueColor.get()
                    )
                );
                curY += lineH + spacing;
            }

            maxW = Math.max(
                maxW,
                this.drawLabelValue(
                    renderer, this.compactMode.get() ? Lang.tr("Dist: ") : Lang.tr("Distance: "), "42.3k", curX, curY, (SettingColor)this.valueColor.get()
                )
            );
            curY += lineH + spacing;
            if (this.sessionStartPos != null) {
                maxW = Math.max(
                    maxW,
                    this.drawLabelValue(
                        renderer,
                        this.compactMode.get() ? Lang.tr("From start: ") : Lang.tr("From Start: "),
                        "38.1k",
                        curX,
                        curY,
                        (SettingColor)this.valueColor.get()
                    )
                );
                curY += lineH + spacing;
            }
        }

        if ((Boolean)this.showSpeed.get()) {
            maxW = Math.max(
                maxW,
                this.drawLabelValue(
                    renderer, this.compactMode.get() ? Lang.tr("Spd: ") : Lang.tr("Speed: "), "33.2 b/s", curX, curY, (SettingColor)this.valueColor.get()
                )
            );
            curY += lineH + spacing;
        }

        if ((Boolean)this.showModuleStatus.get()) {
            maxW = Math.max(
                maxW,
                this.drawText(
                    renderer, this.compactMode.get() ? Lang.tr("-- Modules --") : Lang.tr("--- Modules ---"), curX, curY, (SettingColor)this.sectionColor.get()
                )
            );
            curY += lineH + spacing;
            maxW = Math.max(maxW, this.drawModuleStatus(renderer, "AreaLoader", "Area", AreaLoader.class, curX, curY));
            curY += lineH + spacing;
            maxW = Math.max(maxW, this.drawModuleStatus(renderer, "TrailFollower", "Trail", TrailFollower.class, curX, curY));
            curY += lineH + spacing;
            maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraSwap", "Swap", ElytraSwap.class, curX, curY));
            curY += lineH + spacing;
            maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraBounce", "Bounce", ElytraBounce.class, curX, curY));
            curY += lineH + spacing;
            maxW = Math.max(maxW, this.drawModuleStatus(renderer, "ElytraRecast", "Recast", ElytraRecast.class, curX, curY));
            curY += lineH + spacing;
        }

        if (curY == this.y && this.isInEditor()) {
            String label = this.compactMode.get() ? Lang.tr("Elytra") : Lang.tr("Elytra Helper");
            renderer.text(label, this.x, this.y, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            this.setSize(Math.max(renderer.textWidth(label, (Boolean)this.textShadow.get(), (Double)this.textScale.get()), 80.0), lineH);
        } else {
            this.setSize(Math.max(maxW, 80.0), curY - this.y > 0.0 ? curY - this.y - spacing : 0.0);
        }
    }
}
