package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GrimPigStack;
import bep.hax.util.MountPathing;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public class MountFly extends Module {
    private static final double FLOAT_THRESHOLD = 0.03125;
    private static final double DIP = 0.0625;
    private static final int DIP_TICKS = 2;
    private static final long FLOAT_RESET_MS = 2000L;
    private static final float PATH_TURN = 8.0F;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Double> speed = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("speed"))
                    .description(
                        "Blocks per tick in total; a climb or descent takes its share from it. The server allows 10 blocks per server tick in 3D summed over the packets it drains at once, so 5 survives two bunched packets (a lagging tick), 9 only a lone one."
                    ))
                .defaultValue(5.0)
                .range(0.1, 50.0)
                .sliderRange(0.1, 10.0)
                .build()
        );
    private final Setting<Double> verticalSpeed = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("vertical-speed"))
                    .description("Up/down speed, blocks per tick, within speed. Jump goes up, sprint goes down."))
                .defaultValue(3.0)
                .range(0.0, 10.0)
                .sliderRange(0.0, 5.0)
                .build()
        );
    private final Setting<Double> glide = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("glide")).description("How far you sink each tick when you aren't going up or down."))
                .defaultValue(0.0)
                .range(0.0, 0.5)
                .sliderRange(0.0, 0.5)
                .decimalPlaces(3)
                .build()
        );
    private final Setting<MountFly.Bypass> bypass = this.sgGeneral
        .add(
            new meteordevelopment.meteorclient.settings.EnumSetting.Builder<MountFly.Bypass>()
                .name("bypass")
                .description(
                    "What covers the flight. NaN: sends NaN steering input through ViaFabricPlus's legacy steer packet, mobs only (needs a 1.21.1 or lower target). PigStack: boats only, on any protocol. Flies only while a mob in your boat carries a rider (a saddled pig with a second player on it), at about 2 blocks per tick whatever speed is set, and leaves the boat to vanilla without that stack. None: no cover."
                )
                .defaultValue(MountFly.Bypass.NaN)
                .onChanged(value -> {
                    this.resetNan();
                    this.resetStack();
                })
                .build()
        );
    private final Setting<Integer> nanDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("nan-delay"))
                                .description("Ordinary input ticks between NaN inputs."))
                            .defaultValue(0))
                        .range(0, 20)
                        .sliderRange(0, 20)
                        .visible(() -> this.bypass.get() == MountFly.Bypass.NaN))
                    .onChanged(value -> this.resetNan()))
                .build()
        );
    private final Setting<Double> pathLookahead = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("path-lookahead"))
                    .description(
                        "Blocks ahead along Baritone's elytra path the vehicle steers toward while #mount is running, never under four ticks of travel at the set speed (set a goal, ride, then #mount; #cancel stops)."
                    ))
                .defaultValue(12.0)
                .range(2.0, 64.0)
                .sliderRange(2.0, 32.0)
                .build()
        );
    private final Setting<Boolean> pathLook = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("path-look"))
                        .description("On a #mount run, turn the camera toward the path so the mount faces where it flies; a boat's hull turns the same way."))
                    .defaultValue(true))
                .build()
        );
    private static volatile boolean nanActive;
    private static MountFly instance;
    private int nanTicks;
    private long lastDescent;
    private int dipTicks;
    private int stackTicks;
    private String stackDesc;
    private boolean stackDriving;
    private double stackSpeed;
    private volatile int stackBoatId = -1;
    private volatile long stackDroveAt;
    private volatile long stackDismountAt;
    private final ConcurrentLinkedQueue<String> stackEvents = new ConcurrentLinkedQueue<>();

    public MountFly() {
        super(Bep.CATEGORY, "mount-fly", "Flies the mob or boat you ride: WASD steer, jump climbs, sprint descends.");
        instance = this;
    }

    public static boolean drivesMount() {
        MountFly module = instance;
        return module != null && MeteorClient.mc.player != null && module.controlsMount(MeteorClient.mc.player.getVehicle());
    }

    public static boolean stillsPaddles() {
        MountFly module = instance;
        return drivesVehicle() && module.bypass.get() != MountFly.Bypass.PigStack;
    }

    public static boolean drivesVehicle() {
        MountFly module = instance;
        return module != null
            && module.isActive()
            && MeteorClient.mc.level != null
            && MeteorClient.mc.player != null
            && module.drives(MeteorClient.mc.player.getVehicle());
    }

    public void onActivate() {
        this.resetNan();
        this.resetStack();
        this.lastDescent = System.currentTimeMillis();
        this.dipTicks = 0;
    }

    public void onDeactivate() {
        this.resetNan();
        this.resetStack();
        MountPathing.stop();
    }

    public static boolean nanActive() {
        return nanActive;
    }

    private void resetNan() {
        nanActive = false;
        this.nanTicks = 0;
    }

    private void resetStack() {
        this.stackTicks = 0;
        this.stackDesc = null;
        this.stackDriving = false;
        this.stackSpeed = 0.0;
        this.stackBoatId = -1;
        this.stackEvents.clear();
    }

    @EventHandler
    private void onPreTick(Pre event) {
        MountPathing.tick();
        Entity mount = this.mc.player == null ? null : this.mc.player.getVehicle();
        boolean eligible = this.bypass.get() == MountFly.Bypass.NaN && this.controlsMount(mount);
        nanActive = eligible && this.nanTicks == 0;
        this.nanTicks = eligible && this.nanTicks < this.nanDelay.get() ? this.nanTicks + 1 : 0;
        if (this.bypass.get() == MountFly.Bypass.PigStack) {
            this.updateStack(mount);
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.resetNan();
        this.resetStack();
        MountPathing.stop();
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        this.resetNan();
        this.resetStack();
        this.lastDescent = System.currentTimeMillis();
        this.dipTicks = 0;
    }

    public static boolean drivable(Entity entity) {
        LocalPlayer player = MeteorClient.mc.player;
        return player != null
            && entity != null
            && entity != player
            && (entity instanceof LivingEntity || entity instanceof AbstractBoat)
            && entity.getControllingPassenger() == player;
    }

    private boolean controlsMount(Entity entity) {
        return this.isActive()
            && this.bypass.get() != MountFly.Bypass.PigStack
            && this.mc.level != null
            && entity instanceof LivingEntity
            && drivable(entity);
    }

    private boolean controlsBoat(Entity entity) {
        return this.isActive() && this.mc.level != null && entity instanceof AbstractBoat && drivable(entity);
    }

    private boolean drives(Entity vehicle) {
        return !drivable(vehicle) ? false : this.bypass.get() != MountFly.Bypass.PigStack || vehicle instanceof AbstractBoat && this.stackTicks >= 5;
    }

    private void updateStack(Entity vehicle) {
        String event;
        while ((event = this.stackEvents.poll()) != null) {
            if (BepSettings.debug()) {
                this.info("pig-stack: %s at %.2f b/t (%s)", new Object[]{event, this.stackSpeed, this.stackDesc == null ? "no stack" : this.stackDesc});
            }
        }

        String next = null;
        boolean armed = false;
        if (this.controlsBoat(vehicle)) {
            for (Entity middle : vehicle.getPassengers()) {
                if (middle != this.mc.player) {
                    Entity rider = this.stackRider(vehicle, middle);
                    if (rider != null) {
                        next = "armed: " + label(rider) + " on " + label(middle);
                        armed = true;
                        break;
                    }

                    if (next == null) {
                        next = label(middle) + " aboard, no rider";
                    }
                }
            }
        }

        this.stackDesc = next;
        this.stackTicks = armed ? this.stackTicks + 1 : 0;
        if (!armed) {
            this.stackDriving = false;
        }
    }

    private Entity stackRider(Entity boat, Entity middle) {
        AABB hull = boat.getBoundingBox();

        for (Entity rider : middle.getIndirectPassengers()) {
            boolean pushable = GrimPigStack.pushable(
                rider instanceof LivingEntity,
                rider instanceof AbstractBoat,
                rider instanceof AbstractMinecart,
                rider.getType() == EntityTypes.ARMOR_STAND || rider.getType() == EntityTypes.BAT || rider.getType() == EntityTypes.PARROT
            );
            if (rider.isAlive()
                && GrimPigStack.arms(true, pushable, rider.getRootVehicle() == boat.getRootVehicle(), boat.hasPassenger(rider))
                && GrimPigStack.contact(hull, rider.getBoundingBox())) {
                return rider;
            }
        }

        return null;
    }

    private static String label(Entity e) {
        return e instanceof Player ? e.getName().getString() : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        int boat = this.stackBoatId;
        if (boat != -1 && this.mc.player != null && BepSettings.debug()) {
            long now = System.currentTimeMillis();
            if (event.packet instanceof ClientboundSetPassengersPacket passengers) {
                if (passengers.getVehicle() != boat
                    || now - this.stackDroveAt > 1000L
                    || now - this.stackDismountAt < 1000L
                    || this.mc.options.keyShift.isDown()) {
                    return;
                }

                for (int id : passengers.getPassengers()) {
                    if (id == this.mc.player.getId()) {
                        return;
                    }
                }

                this.stackDismountAt = now;
                this.stackEvents.add("dismount");
            } else if (event.packet instanceof ClientboundTeleportEntityPacket teleport
                && teleport.id() == boat
                && (now - this.stackDroveAt < 1000L || now - this.stackDismountAt < 2000L)) {
                this.stackEvents.add("snap");
            }
        }
    }

    private Vec3 pathVelocity(Entity e) {
        if (!MountPathing.isPathing()) {
            return null;
        } else {
            Vec3 direction = MountPathing.direction(e.position(), Math.max((Double)this.pathLookahead.get(), (Double)this.speed.get() * 4.0));
            if (direction == null) {
                return null;
            } else {
                if ((Boolean)this.pathLook.get() && direction.horizontalDistance() > 0.1) {
                    float yaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
                    this.mc.player.setYRot(turnToward(this.mc.player.getYRot(), yaw));
                    if (e instanceof AbstractBoat) {
                        e.setYRot(turnToward(e.getYRot(), yaw));
                    }
                }

                double y = Mth.clamp(
                    direction.y * (Double)this.speed.get(), -(Double)this.verticalSpeed.get(), (Double)this.verticalSpeed.get()
                );
                if (Math.abs(y) < (Double)this.glide.get()) {
                    y = -(Double)this.glide.get();
                }

                return new Vec3(direction.x * (Double)this.speed.get(), y, direction.z * (Double)this.speed.get());
            }
        }
    }

    private static float turnToward(float from, float to) {
        return from + Mth.clamp(Mth.wrapDegrees(to - from), -8.0F, 8.0F);
    }

    private double floatReset(Entity e, double y) {
        long now = System.currentTimeMillis();
        if (e.onGround()) {
            this.lastDescent = now;
            this.dipTicks = 0;
            return y;
        } else if (this.dipTicks == 0 && y <= -0.03125) {
            this.lastDescent = now;
            return y;
        } else if (this.dipTicks <= 0 && now - this.lastDescent < 2000L) {
            return y;
        } else {
            if (this.dipTicks == 0) {
                this.dipTicks = 2;
            }

            if (--this.dipTicks == 0) {
                this.lastDescent = now;
            }

            return Math.min(y, -0.0625);
        }
    }

    public boolean travel(Entity e) {
        if (!this.controlsMount(e)) {
            return false;
        } else {
            Vec3 path = this.pathVelocity(e);
            double x;
            double y;
            double z;
            if (path != null) {
                x = path.x;
                y = path.y;
                z = path.z;
            } else {
                Vec2 in = this.mc.player.input.getMoveVector();
                double s = in.x;
                double f = in.y;
                x = 0.0;
                z = 0.0;
                double len = Math.sqrt(s * s + f * f);
                if (len > 1.0E-4) {
                    s /= len;
                    f /= len;
                    double yaw = Math.toRadians(this.mc.player.getYRot());
                    double sin = Math.sin(yaw);
                    double cos = Math.cos(yaw);
                    x = (s * cos - f * sin) * (Double)this.speed.get();
                    z = (f * cos + s * sin) * (Double)this.speed.get();
                }

                y = this.vertical();
            }

            e.setDeltaMovement(this.budget(x, this.floatReset(e, y), z));
            e.move(MoverType.SELF, e.getDeltaMovement());
            e.resetFallDistance();
            return true;
        }
    }

    public boolean driveBoat(Entity e) {
        if (!this.controlsBoat(e)) {
            return false;
        } else {
            boolean stack = this.bypass.get() == MountFly.Bypass.PigStack;
            if (stack && this.stackTicks < 5) {
                this.stackDriving = false;
                return false;
            } else {
                if (stack && !this.stackDriving) {
                    this.lastDescent = System.currentTimeMillis();
                    this.dipTicks = 0;
                }

                Vec3 path = this.pathVelocity(e);
                double x;
                double y;
                double z;
                if (path != null) {
                    x = path.x;
                    y = path.y;
                    z = path.z;
                } else {
                    double f = Math.signum(this.mc.player.input.getMoveVector().y);
                    double yaw = Math.toRadians(e.getYRot());
                    x = -Math.sin(yaw) * f * (Double)this.speed.get();
                    z = Math.cos(yaw) * f * (Double)this.speed.get();
                    y = this.vertical();
                }

                if (stack) {
                    return this.driveStack(e, this.budget(x, this.stackVertical(e, y), z));
                } else {
                    e.setDeltaMovement(this.budget(x, this.floatReset(e, y), z));
                    e.move(MoverType.SELF, e.getDeltaMovement());
                    e.resetFallDistance();
                    return true;
                }
            }
        }
    }

    private double stackVertical(Entity e, double y) {
        if (!e.isInWater()) {
            return this.floatReset(e, y);
        } else {
            this.lastDescent = System.currentTimeMillis();
            this.dipTicks = 0;
            return y > 0.0 ? y : e.getDeltaMovement().y;
        }
    }

    private boolean driveStack(Entity e, Vec3 want) {
        Vec3 predicted = e.getDeltaMovement();
        if (!this.columnLoaded(e.position().add(GrimPigStack.limit(want, predicted)))) {
            want = new Vec3(0.0, want.y, 0.0);
        }

        AABB hull = e.getBoundingBox();
        GrimPigStack.Plan plan = GrimPigStack.plan(want, predicted, v -> Entity.collideBoundingBox(e, v, hull, this.mc.level, List.of()));
        if (plan == null) {
            return false;
        } else {
            Vec3 from = e.position();
            e.setDeltaMovement(plan.carried());
            e.move(MoverType.SELF, plan.move());
            e.resetFallDistance();
            this.stackDriving = true;
            this.stackSpeed = e.position().distanceTo(from);
            this.stackBoatId = e.getId();
            this.stackDroveAt = System.currentTimeMillis();
            return true;
        }
    }

    private boolean columnLoaded(Vec3 at) {
        return this.mc.level.getChunkSource().hasChunk(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4);
    }

    private Vec3 budget(double x, double y, double z) {
        double max = (Double)this.speed.get();
        if (Math.abs(y) > max) {
            y = Math.copySign(max, y);
        }

        double horizontal = Math.sqrt(x * x + z * z);
        double room = Math.sqrt(Math.max(0.0, max * max - y * y));
        if (horizontal > room) {
            double scale = horizontal < 1.0E-9 ? 0.0 : room / horizontal;
            x *= scale;
            z *= scale;
        }

        return new Vec3(x, y, z);
    }

    public String getInfoString() {
        String path = this.pathInfo();
        if (this.bypass.get() != MountFly.Bypass.PigStack) {
            return path;
        } else {
            String stack = this.stackDesc == null ? "no stack" : this.stackDesc;
            return path == null ? stack : stack + " | " + path;
        }
    }

    private String pathInfo() {
        if (!MountPathing.isPathing()) {
            return null;
        } else {
            double remaining = MountPathing.remaining();
            return remaining >= 1000.0 ? String.format("path %.1fk", remaining / 1000.0) : String.format("path %dm", (int)remaining);
        }
    }

    private double vertical() {
        boolean up = this.mc.options.keyJump.isDown();
        boolean down = this.mc.options.keySprint.isDown();
        return up == down ? -(Double)this.glide.get() : (up ? (Double)this.verticalSpeed.get() : -(Double)this.verticalSpeed.get());
    }

    public static enum Bypass {
        NaN,
        PigStack,
        None;

        private Bypass() {
        }
    }
}
