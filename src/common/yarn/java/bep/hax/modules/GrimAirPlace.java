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
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.BlockItem;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.util.ActionResult.Success;
import net.minecraft.util.ActionResult.SwingSource;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

public class GrimAirPlace extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRange = this.settings.createGroup("range");
    private final Setting<Boolean> render = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("render"))
                        .description("Renders a block overlay where the obsidian will be placed."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgGeneral
        .add(
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                            .name("shape-mode"))
                        .description("How the shapes are rendered."))
                    .defaultValue(ShapeMode.Both))
                .build()
        );
    private final Setting<SettingColor> sideColor = this.sgGeneral
        .add(
            ((ColorSetting.Builder)((ColorSetting.Builder)new ColorSetting.Builder()
                        .name("side-color"))
                    .description("The color of the sides of the blocks being rendered."))
                .defaultValue(new SettingColor(204, 0, 0, 10))
                .build()
        );
    private final Setting<SettingColor> lineColor = this.sgGeneral
        .add(
            ((ColorSetting.Builder)((ColorSetting.Builder)new ColorSetting.Builder()
                        .name("line-color"))
                    .description("The color of the lines of the blocks being rendered."))
                .defaultValue(new SettingColor(12, 0, 204, 255))
                .build()
        );
    private final Setting<Boolean> customRange = this.sgRange
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("custom-range"))
                        .description("Use custom range for air place."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> range = this.sgRange
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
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
    private ClientWorld placementLevel;
    private BlockPos usedClickPos;

    public GrimAirPlace() {
        super(Bep.CATEGORY, "grim-air-place", "Places a block where your crosshair is pointing at.");
    }

    public void onActivate() {
        this.delay = 0;
        this.wasPressed = false;
        this.hitResult = null;
        this.usedClickPos = null;
        this.placementLevel = this.mc.world;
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
        if (this.mc.player == null || this.mc.world == null || !this.mc.player.isAlive()) {
            this.onDeactivate();
            return;
        }

        this.usedClickPos = null;
        if (this.placementLevel != this.mc.world) {
            this.onDeactivate();
            this.onActivate();
        }

        if (this.mc.interactionManager == null || this.mc.getCameraEntity() != this.mc.player || this.mc.player.isUsingItem()) {
            return;
        }

        if (this.delay < BepSettings.placeDelay()) {
            this.delay++;
        }

        this.hitResult = this.mc.player.raycast(this.interactionRange(), 1.0F, false);
        if (!(this.hitResult instanceof BlockHitResult blockHitResult) || !this.holdsBlock()) {
            this.wasPressed = false;
            return;
        }

        boolean isPressed = this.mc.options.useKey.isPressed();
        if (this.mc.currentScreen != null) {
            this.wasPressed = true;
            return;
        }

        if (isPressed && !this.wasPressed && this.delay >= BepSettings.placeDelay()) {
            this.use(blockHitResult.getBlockPos());
        }

        this.wasPressed = isPressed;
    }

    private int selectedSlot() {
        return ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    private void use(BlockPos target) {
        if (!this.mc.world.getBlockState(target).isReplaceable()) {
            return;
        }

        if (!BepSettings.allowAirPlace()) {
            this.warning("Air places are off (BepHax tab, Placement > allow-air-place).");
            return;
        }

        if (SwapManager.getInstance().hold(this, this.selectedSlot(), 35, 2) && this.placeAir(target)) {
            this.delay = 0;
            this.usedClickPos = target;
        }
    }

    private boolean placeAir(BlockPos target) {
        if (this.mc.player == null || this.mc.world == null || this.mc.interactionManager == null) {
            return false;
        } else {
            double reach = this.interactionRange();
            BlockHitResult hit = PlacementUtils.getAirPlaceHit(target, reach);
            if (hit == null
                || this.mc.player.getEyePos().squaredDistanceTo(hit.getPos()) > reach * reach
                || !this.mc.world.getWorldBorder().contains(target)) {
                return false;
            } else if (!GrimUtils.sentAimHitsBlock(target, reach)) {
                return false;
            } else {
                RotationUtils rot = RotationUtils.getInstance();
                boolean predict = ScaffoldPlacementRules.sameLook(
                        this.mc.player.getYaw(), this.mc.player.getPitch(), rot.getServerYaw(), rot.getServerPitch()
                    )
                    && ScaffoldPlacementRules.sameLook(
                        this.mc.player.getYaw(), this.mc.player.getPitch(), rot.getSentYaw(), rot.getSentPitch()
                    );
                if (predict) {
                    this.plainPlace(hit);
                    return true;
                } else {
                    return AirPlaceExecutor.airPlace(hit, null);
                }
            }
        }
    }

    private void plainPlace(BlockHitResult hit) {
        Rotations.rotate(Rotations.getYaw(hit.getPos()), Rotations.getPitch(hit.getPos()), 50, () -> {
            if (this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hit) instanceof Success success
                && success.swingSource() == SwingSource.CLIENT) {
                this.mc.player.swingHand(Hand.MAIN_HAND);
            }
        });
    }

    private boolean holdsBlock() {
        return this.mc.player.getMainHandStack().getItem() instanceof BlockItem
            || this.mc.player.getMainHandStack().getItem() instanceof SpawnEggItem;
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
        double attribute = this.mc.player.getBlockInteractionRange();
        return ScaffoldPlacementRules.reach(this.customRange.get() ? (Double)this.range.get() : attribute, attribute);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.player != null
            && this.mc.world != null
            && this.hitResult instanceof BlockHitResult blockHitResult
            && this.mc.world.getBlockState(blockHitResult.getBlockPos()).isReplaceable()
            && this.holdsBlock()
            && (Boolean)this.render.get()
            && BepSettings.allowAirPlace()) {
            event.renderer.box(blockHitResult.getBlockPos(), (Color)this.sideColor.get(), (Color)this.lineColor.get(), (ShapeMode)this.shapeMode.get(), 0);
        }
    }
}
