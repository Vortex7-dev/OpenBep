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
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.entity.passive.HappyGhastEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.network.packet.s2c.play.BlockEventS2CPacket;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.entity.attribute.EntityAttributes;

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
    private Vec3d lastPos;

    public GrimShulkerLaunch() {
        super(Bep.CATEGORY, "grim-shulker-launch", "Adds motion using local estimates of Grim's shulker collision uncertainty.");
    }

    public void onActivate() {
        this.shulkers.reset();
        this.shulkers.context(this.mc.player, this.mc.world);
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
        if (event.packet instanceof PlayerPositionLookS2CPacket) {
            this.correctionReceived.set(true);
        } else {
            if (!event.isCancelled() && event.packet instanceof BlockEventS2CPacket packet && packet.getBlock() instanceof ShulkerBoxBlock) {
                this.shulkers.observe(this.mc.player, this.mc.world, packet.getPos(), packet.getData() < 1);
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

        if (this.shulkers.context(this.mc.player, this.mc.world)) {
            this.resetWindows();
        }

        if (this.mc.player != null && this.mc.world != null) {
            if (!this.shulkers.drain()) {
                this.warning("Shulker observation limit reached; launch stopped.", new Object[0]);
                this.toggle();
            } else if (this.mc.player.isAlive()
                && !this.mc.player.hasVehicle()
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

                this.lastPos = this.mc.player.getEntityPos();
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
            if (!(this.mc.world.getBlockState(position).getBlock() instanceof ShulkerBoxBlock)) {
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
        Box feet = this.feetBox();
        String found = null;
        double modX = 0.0;
        double modY = 0.0;
        double modZ = 0.0;

        for (BlockPos pos : this.shulkers.positions()) {
            BlockState state = this.mc.world.getBlockState(pos);
            Direction facing = state.contains(ShulkerBoxBlock.FACING) ? (Direction)state.get(ShulkerBoxBlock.FACING) : Direction.UP;
            Box box = new Box(pos).stretch(facing.getOffsetX(), facing.getOffsetY(), facing.getOffsetZ());
            if (GrimContactGeometry.touches(feet, box)) {
                modX = Math.max(modX, Math.abs(facing.getOffsetX() * 0.51));
                modY = Math.max(modY, Math.abs(facing.getOffsetY() * 0.51));
                modZ = Math.max(modZ, Math.abs(facing.getOffsetZ() * 0.51));
                feet = feet.offset(modX, modY, modZ);
                if (facing.getOffsetX() != 0) {
                    this.pistonTicks[0] = (Integer)this.holdTicks.get() + 1;
                }

                if (facing.getOffsetY() != 0) {
                    this.pistonTicks[1] = (Integer)this.holdTicks.get() + 1;
                }

                if (facing.getOffsetZ() != 0) {
                    this.pistonTicks[2] = (Integer)this.holdTicks.get() + 1;
                }

                this.hardTicks = 3;
                found = "shulker box " + facing.asString();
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
        Box box = this.mc.player.getBoundingBox().expand(1.0);

        for (Entity entity : this.mc.world.getEntities()) {
            if (entity != this.mc.player
                && entity != this.mc.player.getVehicle()
                && (entity instanceof AbstractBoatEntity || entity instanceof ShulkerEntity || entity instanceof HappyGhastEntity)
                && GrimContactGeometry.hardIntersection(box, entity.getBoundingBox())) {
                return true;
            }
        }

        return false;
    }

    private boolean shouldSpend() {
        if (this.mc.player.hasVehicle() || this.mc.player.isSpectator() || this.mc.player.getAbilities().flying) {
            return false;
        } else {
            return !this.auto.get() && !((Keybind)this.launchKey.get()).isPressed()
                ? false
                : this.pistonTicks[0] + this.pistonTicks[1] + this.pistonTicks[2] > 0 || (Boolean)this.spendOffset.get() && this.hardTicks > 1;
        }
    }

    private void spend() {
        Vec3d direction = this.aimVector();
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

        Vec3d push = this.fit(direction, allowance);
        if (push.lengthSquared() > 0.0) {
            this.mc.player.setVelocity(this.mc.player.getVelocity().add(push));
            this.launches++;
            this.contactTicks++;
            this.peakVelocity = Math.max(this.peakVelocity, this.mc.player.getVelocity().y);
            if (BepSettings.debug()) {
                this.info("Spent (highlight)%.2f %.2f %.2f(default) from %s.", new Object[]{push.x, push.y, push.z, this.source});
            }
        }

        if ((Boolean)this.spendOffset.get() && this.hardTicks > 1) {
            this.blink(direction);
        }
    }

    private void blink(Vec3d direction) {
        Vec3d step = direction.multiply(Math.min((Double)this.offsetAmount.get(), 1.2));
        if (!(step.lengthSquared() <= 0.0)) {
            if (!(Boolean)this.offsetCollide.get() || this.mc.world.isSpaceEmpty(this.mc.player, this.mc.player.getBoundingBox().stretch(step))) {
                Vec3d pos = this.mc.player.getEntityPos();
                this.mc.player.setPosition(pos.x + step.x, pos.y + step.y, pos.z + step.z);
            }
        }
    }

    private Vec3d fit(Vec3d direction, double[] allowance) {
        double scale = Double.MAX_VALUE;
        scale = Math.min(scale, this.axisScale(direction.x, allowance[0]));
        scale = Math.min(scale, this.axisScale(direction.y, allowance[1]));
        scale = Math.min(scale, this.axisScale(direction.z, allowance[2]));
        return scale != Double.MAX_VALUE && !(scale <= 0.0) ? direction.multiply(scale) : Vec3d.ZERO;
    }

    private double axisScale(double component, double allowance) {
        return Math.abs(component) < 1.0E-9 ? Double.MAX_VALUE : allowance / Math.abs(component);
    }

    private Vec3d aimVector() {
        switch ((GrimShulkerLaunch.Aim)this.aim.get()) {
            case Up:
                return new Vec3d(0.0, 1.0, 0.0);
            case Look:
                return Vec3d.fromPolar(this.mc.player.getPitch(), this.mc.player.getYaw());
            case Motion:
                Vec3d velocity = this.mc.player.getVelocity();
                if (velocity.horizontalLength() > 1.0E-4) {
                    return new Vec3d(velocity.x, 0.0, velocity.z).normalize();
                }

                double yaw = Math.toRadians(this.mc.player.getYaw());
                return new Vec3d(-Math.sin(yaw), 0.0, Math.cos(yaw));
            default:
                return Vec3d.ZERO;
        }
    }

    private Box feetBox() {
        Vec3d pos = this.mc.player.getEntityPos();
        return GrimContactGeometry.shulkerContact(
            this.lastPos == null ? pos : this.lastPos, pos, (float)this.mc.player.getAttributeValue(EntityAttributes.SCALE)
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
