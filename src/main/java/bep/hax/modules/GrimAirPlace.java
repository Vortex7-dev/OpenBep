package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.printer.AirPlaceExecutor;
import bep.hax.util.printer.AirPlaceLimiter;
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
    private final Setting<Server> server = this.sgGeneral
        .add(
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                            .name("server"))
                        .description(
                            "Default: the Grim path, which waits until the sent look hits the cell. 9b9t: click the empty cell itself, face DOWN, cursor at the centre, after rotating to the centre. Limiter: the Tidal method, tuned in the BepHax tab (Placement > limiter-*)."
                        ))
                    .defaultValue(Server.Default))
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
    private boolean limiterPending = false;
    private ClientWorld placementLevel;
    private BlockPos usedClickPos;

    public GrimAirPlace() {
        super(Bep.CATEGORY, "grim-air-place", "Places a block where your crosshair is pointing at.");
    }

    public void onActivate() {
        this.delay = 0;
        this.wasPressed = false;
        this.limiterPending = false;
        this.hitResult = null;
        this.usedClickPos = null;
        this.placementLevel = this.mc.world;
    }

    public void onDeactivate() {
        SwapManager.getInstance().releaseNow(this);
        AirPlaceLimiter.cancel();
        AirPlaceLimiter.arm(false);
        this.hitResult = null;
        this.delay = 0;
        this.wasPressed = false;
        this.limiterPending = false;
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

        boolean limiter = this.server.get() == Server.NineB9tLimiter;
        AirPlaceLimiter.arm(limiter && this.mc.currentScreen == null && this.mc.options.useKey.isPressed() && this.holdsBlock());
        String message = AirPlaceLimiter.takeMessage();
        if (message != null) {
            this.warning(message);
        }

        if (limiter && AirPlaceLimiter.active()) {
            SwapManager.getInstance().hold(this, this.selectedSlot(), 35, 2);
        }

        if (this.mc.interactionManager == null || this.mc.getCameraEntity() != this.mc.player || this.mc.player.isUsingItem()) {
            return;
        }

        int delayTicks = this.server.get() != Server.Default ? Math.max(1, BepSettings.placeDelay()) : BepSettings.placeDelay();
        if (this.delay < delayTicks) {
            this.delay++;
        }

        this.hitResult = this.mc.player.raycast(this.interactionRange(), 1.0F, false);
        if (!(this.hitResult instanceof BlockHitResult blockHitResult) || !this.holdsBlock()) {
            this.wasPressed = false;
            this.limiterPending = false;
            return;
        }

        boolean isPressed = this.mc.options.useKey.isPressed();
        if (this.mc.currentScreen != null) {
            this.wasPressed = true;
            this.limiterPending = false;
            return;
        }

        if (limiter) {
            if (isPressed && !this.wasPressed) {
                if (BepSettings.allowAirPlace()) {
                    this.limiterPending = true;
                } else {
                    this.warning("Air places are off (BepHax tab, Placement > allow-air-place).");
                }
            } else if (!isPressed) {
                this.limiterPending = false;
            }

            if (this.limiterPending
                && this.delay >= delayTicks
                && !AirPlaceLimiter.active()
                && this.useLimiter(blockHitResult.getBlockPos())) {
                this.limiterPending = false;
            }
        } else if (isPressed && !this.wasPressed && this.delay >= delayTicks) {
            this.use(blockHitResult.getBlockPos());
        }

        this.wasPressed = isPressed;
    }

    private boolean useLimiter(BlockPos target) {
        if (!this.mc.world.getBlockState(target).isReplaceable()) {
            return false;
        } else if (!SwapManager.getInstance().hold(this, this.selectedSlot(), 35, 2)) {
            return false;
        } else if (!AirPlaceLimiter.begin(target, this.interactionRange(), BepSettings.limiterChain())) {
            return false;
        } else {
            this.delay = 0;
            this.usedClickPos = target;
            return true;
        }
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
            boolean plain = this.server.get() != Server.Default;
            BlockHitResult hit = plain ? AirPlaceLimiter.plainHit(target) : PlacementUtils.getAirPlaceHit(target, reach);
            if (hit == null
                || this.mc.player.getEyePos().squaredDistanceTo(hit.getPos()) > reach * reach
                || !this.mc.world.getWorldBorder().contains(target)) {
                return false;
            } else if (plain) {
                this.plainPlace(hit);
                return true;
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

    public enum Server {
        Default("Default"),
        NineB9t("9b9t"),
        NineB9tLimiter("9b9t limiter");

        private final String title;

        private Server(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }
}
