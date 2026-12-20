package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.InteractionResult.SwingSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class GrimAirPlace extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRange = this.settings.createGroup("range");
    private final Setting<Boolean> render = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("render")).description("Renders a block overlay where the obsidian will be placed."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How the shapes are rendered."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("side-color"))
                    .description("The color of the sides of the blocks being rendered."))
                .defaultValue(new SettingColor(204, 0, 0, 10))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("line-color"))
                    .description("The color of the lines of the blocks being rendered."))
                .defaultValue(new SettingColor(12, 0, 204, 255))
                .build()
        );
    private final Setting<Boolean> customRange = this.sgRange
        .add(((Builder)((Builder)((Builder)new Builder().name("custom-range")).description("Use custom range for air place.")).defaultValue(false)).build());
    private final Setting<Double> range = this.sgRange
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("range"))
                        .description("Custom range to place at."))
                    .visible(this.customRange::get))
                .defaultValue(5.0)
                .min(0.0)
                .sliderMax(5.5)
                .build()
        );
    private HitResult hitResult;
    private int delay = 0;
    private boolean wasPressed = false;
    private ClientLevel placementLevel;
    private BlockPos usedClickPos;

    public GrimAirPlace() {
        super(Bep.CATEGORY, "grim-air-place", "Places a block where your crosshair is pointing at.");
    }

    public void onActivate() {
        this.delay = 0;
        this.wasPressed = false;
        this.hitResult = null;
        this.usedClickPos = null;
        this.placementLevel = this.mc.level;
    }

    public void onDeactivate() {
        SwapManager.getInstance().releaseNow(this);
        this.hitResult = null;
        this.delay = 0;
        this.wasPressed = false;
        this.usedClickPos = null;
        this.placementLevel = null;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive()) {
            this.usedClickPos = null;
            if (this.placementLevel != this.mc.level) {
                this.onDeactivate();
                this.onActivate();
            }

            if (this.mc.gameMode != null && this.mc.getCameraEntity() == this.mc.player && !this.mc.player.isUsingItem()) {
                if (this.delay < BepSettings.placeDelay()) {
                    this.delay++;
                }

                double r = this.interactionRange();
                if (r <= 0.0) {
                    this.hitResult = null;
                } else {
                    this.hitResult = this.mc.player.pick(r, 1.0F, false);
                    if (this.hitResult instanceof BlockHitResult blockHitResult
                        && (
                            this.mc.player.getMainHandItem().getItem() instanceof BlockItem
                                || this.mc.player.getMainHandItem().getItem() instanceof SpawnEggItem
                        )) {
                        boolean isPressed = this.mc.options.keyUse.isDown();
                        if (this.mc.gui.screen() != null) {
                            this.wasPressed = isPressed;
                        } else {
                            if (isPressed && !this.wasPressed && this.delay >= BepSettings.placeDelay()) {
                                BlockPos targetPos = blockHitResult.getBlockPos();
                                if (!this.mc.level.getBlockState(targetPos).canBeReplaced()) {
                                    this.wasPressed = isPressed;
                                    return;
                                }

                                if (!BepSettings.allowAirPlace()) {
                                    this.warning("Air places are off (BepHax tab, Placement > allow-air-place).", new Object[0]);
                                    this.wasPressed = isPressed;
                                    return;
                                }

                                if (!SwapManager.getInstance()
                                    .hold(this, ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot(), 35, 2)) {
                                    return;
                                }

                                double reach = this.interactionRange();
                                BlockHitResult hit = PlacementUtils.getAirPlaceHit(targetPos, reach);
                                if (hit == null
                                    || this.mc.player.getEyePosition().distanceToSqr(hit.getLocation()) > reach * reach
                                    || !this.mc.level.getWorldBorder().isWithinBounds(targetPos)) {
                                    this.wasPressed = isPressed;
                                    return;
                                }

                                if (!GrimUtils.sentAimHitsBlock(targetPos, reach)) {
                                    return;
                                }

                                RotationUtils rot = RotationUtils.getInstance();
                                boolean predict = ScaffoldPlacementRules.sameLook(
                                        this.mc.player.getYRot(), this.mc.player.getXRot(), rot.getServerYaw(), rot.getServerPitch()
                                    )
                                    && ScaffoldPlacementRules.sameLook(
                                        this.mc.player.getYRot(), this.mc.player.getXRot(), rot.getSentYaw(), rot.getSentPitch()
                                    );
                                if (predict) {
                                    BlockHitResult wireHit = new BlockHitResult(hit.getLocation(), hit.getDirection(), hit.getBlockPos(), false);
                                    if (this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, wireHit) instanceof Success success
                                        && success.swingSource() == SwingSource.PREDICTED) {
                                        this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                                    }
                                } else if (!AirPlaceExecutor.airPlace(hit, null)) {
                                    this.wasPressed = isPressed;
                                    return;
                                }

                                this.delay = 0;
                                this.usedClickPos = targetPos;
                            }

                            this.wasPressed = isPressed;
                        }
                    } else {
                        this.wasPressed = false;
                    }
                }
            }
        } else {
            this.onDeactivate();
        }
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (this.usedClickPos != null && event.result.getBlockPos().equals(this.usedClickPos)) {
            event.cancel();
        }
    }

    @EventHandler
    private void onTickPost(Post event) {
        this.usedClickPos = null;
    }

    private double interactionRange() {
        double attribute = this.mc.player.blockInteractionRange();
        return ScaffoldPlacementRules.reach(this.customRange.get() ? (Double)this.range.get() : attribute, attribute);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.player != null
            && this.mc.level != null
            && this.hitResult instanceof BlockHitResult blockHitResult
            && this.mc.level.getBlockState(blockHitResult.getBlockPos()).canBeReplaced()
            && (this.mc.player.getMainHandItem().getItem() instanceof BlockItem || this.mc.player.getMainHandItem().getItem() instanceof SpawnEggItem)
            && (Boolean)this.render.get()
            && BepSettings.allowAirPlace()) {
            event.renderer.box(blockHitResult.getBlockPos(), (Color)this.sideColor.get(), (Color)this.lineColor.get(), (ShapeMode)this.shapeMode.get(), 0);
        }
    }
}
