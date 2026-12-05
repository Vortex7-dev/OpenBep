package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GrimContactGeometry;
import bep.hax.util.GrimShulkerState;
import bep.hax.util.Lang;
import java.util.concurrent.atomic.AtomicBoolean;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.KeybindSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class GrimShulkerLaunch extends Module {
    private static final double PISTON = 0.51;
    private static final double PISTON_BONUS = 0.1;
    private static final double HARD_OFFSET = 1.2;
    private static final int HARD_WINDOW = 3;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgOffset = this.settings.createGroup("Offset window");
    private final SettingGroup sgTest = this.settings.createGroup("Test");
    private final Setting<Keybind> launchKey = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("launch-key"))
                        .description("Hold to apply motion while a locally observed shulker window exists. Auto applies without a key."))
                    .defaultValue(Keybind.none()))
                .build()
        );
    private final Setting<Boolean> auto = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto"))
                        .description("Apply motion on every tick of the local estimated window, without a key."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<GrimShulkerLaunch.Aim> aim = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("aim"))
                        .description("Direction to fit inside the estimated per-axis allowance. The box facing determines the main axis."))
                    .defaultValue(GrimShulkerLaunch.Aim.Up))
                .build()
        );
    private final Setting<Double> safety = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("safety"))
                    .description("Fraction of the estimated 0.51 allowance. Local contact and tick timing can differ from the server."))
                .defaultValue(0.9)
                .range(0.1, 1.0)
                .sliderRange(0.5, 1.0)
                .build()
        );
    private final Setting<Integer> holdTicks = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("hold-ticks"))
                        .description(
                            "Local ticks to continue after contact. Two matches a five-entry queue with two inserts per scan; server timing can differ."
                        ))
                    .defaultValue(2))
                .range(0, 2)
                .sliderRange(0, 2)
                .build()
        );
    private final Setting<Boolean> bonus = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("piston-bonus"))
                        .description("Include the 0.1 per-axis expansion from the nonzero-piston branch. Other uncertainty branches are not added."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> spendOffset = this.sgOffset
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("spend-offset"))
                        .description(
                            "Add a position step using the estimated hard-collision offset reduction. This changes observed movement and may affect prediction."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> offsetAmount = this.sgOffset
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("offset-amount"))
                        .description(
                            "Position-step limit in blocks per tick, capped at the pinned 1.2 offset reduction. Other movement errors share that reduction."
                        ))
                    .defaultValue(1.0)
                    .min(0.1)
                    .max(1.2)
                    .sliderRange(0.2, 1.2)
                    .visible(this.spendOffset::get))
                .build()
        );
    private final Setting<Boolean> offsetCollide = this.sgOffset
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("respect-blocks"))
                            .description("Skip a position step if the swept player box meets a local collision shape."))
                        .defaultValue(true))
                    .visible(this.spendOffset::get))
                .build()
        );
    private final Setting<Boolean> reportSetbacks = this.sgTest
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("report-setbacks"))
                        .description(
                            "Report local launch measurements and position corrections received during a launch. A correction does not identify its cause."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final GrimShulkerState shulkers = new GrimShulkerState();
    private final AtomicBoolean correctionReceived = new AtomicBoolean();
    private final int[] pistonTicks = new int[3];
    private int hardTicks;
    private String source = "nothing in range";
    private int launches;
    private int contactTicks;
    private double peakVelocity;
    private boolean spending;
    private Vec3 lastPos;

    public GrimShulkerLaunch() {
        super(Bep.CATEGORY, "grim-shulker-launch", "Adds motion using local estimates of Grim's shulker collision uncertainty.");
    }

    public void onActivate() {
        this.shulkers.reset();
        this.shulkers.context(this.mc.player, this.mc.level);
        this.resetWindows();
        this.correctionReceived.set(false);
        this.launches = 0;
    }

    public void onDeactivate() {
        this.shulkers.reset();
        this.resetWindows();
        this.correctionReceived.set(false);
    }

    private void resetWindows() {
        this.pistonTicks[0] = this.pistonTicks[1] = this.pistonTicks[2] = 0;
        this.hardTicks = 0;
        this.contactTicks = 0;
        this.peakVelocity = 0.0;
        this.spending = false;
        this.source = "nothing in range";
        this.lastPos = null;
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            this.correctionReceived.set(true);
        } else {
            if (!event.isCancelled() && event.packet instanceof ClientboundBlockEventPacket packet && packet.getBlock() instanceof ShulkerBoxBlock) {
                this.shulkers.observe(this.mc.player, this.mc.level, packet.getPos(), packet.getB1() < 1);
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.correctionReceived.getAndSet(false)) {
            this.lastPos = null;
            if (this.spending && (Boolean)this.reportSetbacks.get()) {
                this.warning("Position correction received during a launch. Cause is unknown.", new Object[0]);
            }
        }

        if (this.shulkers.context(this.mc.player, this.mc.level)) {
            this.resetWindows();
        }

        if (this.mc.player != null && this.mc.level != null) {
            if (!this.shulkers.drain()) {
                this.warning("Shulker observation limit reached; launch stopped.", new Object[0]);
                this.toggle();
            } else if (this.mc.player.isAlive()
                && !this.mc.player.isPassenger()
                && !this.mc.player.isSpectator()
                && !this.mc.player.getAbilities().flying) {
                this.tickTracking();
                this.scanRange();
                this.shulkers.afterScan();
                boolean wasSpending = this.spending;
                this.spending = this.shouldSpend();
                if (this.spending) {
                    this.spend();
                } else if (wasSpending) {
                    this.reportLaunch();
                }

                this.lastPos = this.mc.player.position();
            } else {
                this.resetWindows();
                this.shulkers.afterScan();
            }
        }
    }

    private void reportLaunch() {
        if (this.contactTicks != 0) {
            if ((Boolean)this.reportSetbacks.get() || BepSettings.debug()) {
                this.info(
                    "Launch: (highlight)%d(default) applied ticks, peak upward velocity (highlight)%.2f(default) b/t (local measurement).",
                    new Object[]{this.contactTicks, this.peakVelocity}
                );
            }

            this.contactTicks = 0;
            this.peakVelocity = 0.0;
        }
    }

    private void tickTracking() {
        for (BlockPos position : this.shulkers.positions()) {
            if (!(this.mc.level.getBlockState(position).getBlock() instanceof ShulkerBoxBlock)) {
                this.shulkers.remove(position);
            }
        }

        for (int axis = 0; axis < 3; axis++) {
            if (this.pistonTicks[axis] > 0) {
                this.pistonTicks[axis]--;
            }
        }

        if (this.hardTicks > 0) {
            this.hardTicks--;
        }
    }

    private void scanRange() {
        AABB feet = this.feetBox();
        String found = null;
        double modX = 0.0;
        double modY = 0.0;
        double modZ = 0.0;

        for (BlockPos pos : this.shulkers.positions()) {
            BlockState state = this.mc.level.getBlockState(pos);
            Direction facing = state.hasProperty(ShulkerBoxBlock.FACING) ? (Direction)state.getValue(ShulkerBoxBlock.FACING) : Direction.UP;
            AABB box = new AABB(pos).expandTowards(facing.getStepX(), facing.getStepY(), facing.getStepZ());
            if (GrimContactGeometry.touches(feet, box)) {
                modX = Math.max(modX, Math.abs(facing.getStepX() * 0.51));
                modY = Math.max(modY, Math.abs(facing.getStepY() * 0.51));
                modZ = Math.max(modZ, Math.abs(facing.getStepZ() * 0.51));
                feet = feet.move(modX, modY, modZ);
                if (facing.getStepX() != 0) {
                    this.pistonTicks[0] = (Integer)this.holdTicks.get() + 1;
                }

                if (facing.getStepY() != 0) {
                    this.pistonTicks[1] = (Integer)this.holdTicks.get() + 1;
                }

                if (facing.getStepZ() != 0) {
                    this.pistonTicks[2] = (Integer)this.holdTicks.get() + 1;
                }

                this.hardTicks = 3;
                found = "shulker box " + facing.getSerializedName();
            }
        }

        if (found == null && this.nearHardEntity()) {
            this.hardTicks = 3;
            found = "hard entity";
        }

        if (found != null) {
            this.source = found;
        } else if (this.pistonTicks[0] + this.pistonTicks[1] + this.pistonTicks[2] + this.hardTicks > 0) {
            this.source = "window closing";
        } else {
            this.source = "nothing in range";
        }
    }

    private boolean nearHardEntity() {
        AABB box = this.mc.player.getBoundingBox().inflate(1.0);

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (entity != this.mc.player
                && entity != this.mc.player.getVehicle()
                && (entity instanceof AbstractBoat || entity instanceof Shulker || entity instanceof HappyGhast)
                && GrimContactGeometry.hardIntersection(box, entity.getBoundingBox())) {
                return true;
            }
        }

        return false;
    }

    private boolean shouldSpend() {
        if (this.mc.player.isPassenger() || this.mc.player.isSpectator() || this.mc.player.getAbilities().flying) {
            return false;
        } else {
            return !this.auto.get() && !((Keybind)this.launchKey.get()).isPressed()
                ? false
                : this.pistonTicks[0] + this.pistonTicks[1] + this.pistonTicks[2] > 0 || (Boolean)this.spendOffset.get() && this.hardTicks > 1;
        }
    }

    private void spend() {
        Vec3 direction = this.aimVector();
        double[] allowance = new double[]{
            this.pistonTicks[0] > 0 ? 0.51 * (Double)this.safety.get() : 0.0,
            this.pistonTicks[1] > 0 ? 0.51 * (Double)this.safety.get() : 0.0,
            this.pistonTicks[2] > 0 ? 0.51 * (Double)this.safety.get() : 0.0
        };
        if ((Boolean)this.bonus.get() && (this.pistonTicks[0] > 0 || this.pistonTicks[1] > 0 || this.pistonTicks[2] > 0)) {
            allowance[0] += 0.1 * this.safety.get();
            allowance[1] += 0.1 * this.safety.get();
            allowance[2] += 0.1 * this.safety.get();
        }

        Vec3 push = this.fit(direction, allowance);
        if (push.lengthSqr() > 0.0) {
            this.mc.player.setDeltaMovement(this.mc.player.getDeltaMovement().add(push));
            this.launches++;
            this.contactTicks++;
            this.peakVelocity = Math.max(this.peakVelocity, this.mc.player.getDeltaMovement().y);
            if (BepSettings.debug()) {
                this.info("Spent (highlight)%.2f %.2f %.2f(default) from %s.", new Object[]{push.x, push.y, push.z, this.source});
            }
        }

        if ((Boolean)this.spendOffset.get() && this.hardTicks > 1) {
            this.blink(direction);
        }
    }

    private void blink(Vec3 direction) {
        Vec3 step = direction.scale(Math.min((Double)this.offsetAmount.get(), 1.2));
        if (!(step.lengthSqr() <= 0.0)) {
            if (!(Boolean)this.offsetCollide.get() || this.mc.level.noCollision(this.mc.player, this.mc.player.getBoundingBox().expandTowards(step))) {
                Vec3 pos = this.mc.player.position();
                this.mc.player.setPos(pos.x + step.x, pos.y + step.y, pos.z + step.z);
            }
        }
    }

    private Vec3 fit(Vec3 direction, double[] allowance) {
        double scale = Double.MAX_VALUE;
        scale = Math.min(scale, this.axisScale(direction.x, allowance[0]));
        scale = Math.min(scale, this.axisScale(direction.y, allowance[1]));
        scale = Math.min(scale, this.axisScale(direction.z, allowance[2]));
        return scale != Double.MAX_VALUE && !(scale <= 0.0) ? direction.scale(scale) : Vec3.ZERO;
    }

    private double axisScale(double component, double allowance) {
        return Math.abs(component) < 1.0E-9 ? Double.MAX_VALUE : allowance / Math.abs(component);
    }

    private Vec3 aimVector() {
        switch ((GrimShulkerLaunch.Aim)this.aim.get()) {
            case Up:
                return new Vec3(0.0, 1.0, 0.0);
            case Look:
                return Vec3.directionFromRotation(this.mc.player.getXRot(), this.mc.player.getYRot());
            case Motion:
                Vec3 velocity = this.mc.player.getDeltaMovement();
                if (velocity.horizontalDistance() > 1.0E-4) {
                    return new Vec3(velocity.x, 0.0, velocity.z).normalize();
                }

                double yaw = Math.toRadians(this.mc.player.getYRot());
                return new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
            default:
                return Vec3.ZERO;
        }
    }

    private AABB feetBox() {
        Vec3 pos = this.mc.player.position();
        return GrimContactGeometry.shulkerContact(
            this.lastPos == null ? pos : this.lastPos, pos, (float)this.mc.player.getAttributeValue(Attributes.SCALE)
        );
    }

    public String getInfoString() {
        int ticks = Math.max(this.pistonTicks[1], Math.max(this.pistonTicks[0], this.pistonTicks[2]));
        String shown = Lang.tr(this.source);
        return ticks == 0 && this.hardTicks == 0
            ? Lang.f("%d open | %s", this.shulkers.size(), shown)
            : Lang.f("%s | %d piston, %d offset | %d launches", shown, ticks, this.hardTicks, this.launches);
    }

    public static enum Aim {
        Up("Up"),
        Look("Look"),
        Motion("Motion");

        private final String title;

        private Aim(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }
}
