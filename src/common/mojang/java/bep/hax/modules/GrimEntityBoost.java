package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GrimContactGeometry;
import bep.hax.util.Lang;
import bep.hax.util.ViaProtocolUtil;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.mixininterface.IVec3;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class GrimEntityBoost extends Module {
    private static final double PER_ENTITY = 0.08;
    private static final double GLIDE_VERTICAL = 0.05;
    private static final double ISSUE_VALUE = 0.06;
    private static final int HARD_GRACE_TICKS = 3;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgSafety = this.settings.createGroup("Safety");
    private final Setting<GrimEntityBoost.Mode> mode = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("mode"))
                        .description(
                            "Ride scales a local estimate of pushable-entity uncertainty. Issue adds the report's fixed 0.06 per axis. Offset-Erase spends Grim's 1.2-block hard-collision offset erasure while a boat, shulker or happy ghast is within one block."
                        ))
                    .defaultValue(GrimEntityBoost.Mode.Ride))
                .build()
        );
    private final Setting<GrimEntityBoost.Direction> direction = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("direction"))
                            .description("Motion keeps pushing the way you are already going, which is what compounds. Look pushes along your yaw."))
                        .defaultValue(GrimEntityBoost.Direction.Motion))
                    .visible(() -> this.mode.get() != GrimEntityBoost.Mode.Issue))
                .build()
        );
    private final Setting<Double> safety = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("safety"))
                        .description("Fraction of the estimated horizontal allowance. A margin cannot account for unknown server entity state or timing."))
                    .defaultValue(0.8)
                    .range(0.1, 1.0)
                    .sliderRange(0.5, 1.0)
                    .visible(() -> this.mode.get() == GrimEntityBoost.Mode.Ride))
                .build()
        );
    private final Setting<Double> offsetBudget = this.sgGeneral
        .add(
            new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                .name("offset-budget")
                .description(
                    "Extra horizontal blocks per tick while a boat, shulker or happy ghast sits within one block. Grim erases up to 1.2 blocks of hard-collision offset, so the default keeps a margin."
                )
                .defaultValue(1.0)
                .range(0.1, 1.2)
                .sliderRange(0.4, 1.2)
                .visible(() -> this.mode.get() == GrimEntityBoost.Mode.OffsetErase)
                .build()
        );
    private final Setting<Boolean> vertical = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("vertical"))
                            .description("Add up to 0.05 vertical motion while gliding with current local contact; held horizontal counts do not extend this."))
                        .defaultValue(false))
                    .visible(() -> this.mode.get() == GrimEntityBoost.Mode.Ride))
                .build()
        );
    private final Setting<Boolean> airborneOnly = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("airborne-only"))
                        .description("Only apply motion while airborne. Contact and collision state still need to agree with the server."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> maxSpeed = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("max-speed"))
                    .description("Cap the horizontal velocity this module produces, in blocks per tick. Existing faster motion is left alone."))
                .defaultValue(1.0)
                .min(0.1)
                .max(10.0)
                .sliderRange(0.2, 3.0)
                .build()
        );
    static final int RETAINED_SAMPLES = 2;
    private final int[] recentCounts = new int[2];
    private int count;
    private int live;
    private int hardGrace;
    private double spent;
    private int debugTicks;
    private int appliedTicks;
    private boolean boostPending;
    private Vec3 lastPos;
    private Object trackedPlayer;
    private Object trackedWorld;
    private final AtomicBoolean correctionReceived = new AtomicBoolean();

    public GrimEntityBoost() {
        super(Bep.CATEGORY, "grim-entity-boost", "Adds motion using Grim's entity-pushing uncertainty and its hard-collision offset erasure.");
    }

    public void onActivate() {
        this.resetContact();
        this.correctionReceived.set(false);
        this.debugTicks = 0;
        this.appliedTicks = 0;
        this.trackedPlayer = this.mc.player;
        this.trackedWorld = this.mc.level;
    }

    public void onDeactivate() {
        this.resetContact();
        this.trackedPlayer = this.trackedWorld = null;
        this.correctionReceived.set(false);
    }

    private void resetContact() {
        Arrays.fill(this.recentCounts, 0);
        this.count = this.live = 0;
        this.hardGrace = 0;
        this.spent = 0.0;
        this.lastPos = null;
        this.boostPending = false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.onDeactivate();
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            this.correctionReceived.set(true);
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        this.boostPending = false;
        if (this.correctionReceived.getAndSet(false)) {
            this.lastPos = null;
        }

        if (this.mc.player != this.trackedPlayer || this.mc.level != this.trackedWorld) {
            this.resetContact();
            this.trackedPlayer = this.mc.player;
            this.trackedWorld = this.mc.level;
        }

        if (this.mc.player != null && this.mc.level != null) {
            int protocol = ViaProtocolUtil.targetProtocol();
            if (this.mc.player.isAlive()
                && !this.mc.player.isPassenger()
                && !this.mc.player.isSpectator()
                && !this.mc.player.getAbilities().flying
                && (protocol < 0 || protocol >= 107)) {
                if (this.mode.get() == GrimEntityBoost.Mode.OffsetErase) {
                    this.hardGrace = this.nearHardEntity() ? HARD_GRACE_TICKS : Math.max(0, this.hardGrace - 1);
                    this.boostPending = this.hardGrace > 0;
                } else {
                    this.live = this.countPushable();
                    this.count = record(this.recentCounts, this.live);
                    this.spent = 0.0;
                    this.boostPending = this.count > 0 && (!(Boolean)this.airborneOnly.get() || !this.mc.player.onGround());
                }

                this.lastPos = this.mc.player.position();
            } else {
                this.resetContact();
            }
        }
    }

    @EventHandler
    private void onTickPost(Post event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (BepSettings.debug() && ++this.debugTicks >= 20) {
                double bpt = this.mc.player.getDeltaMovement().horizontalDistance();
                this.info(
                    "(highlight)%d(default) entities | %+.3f/axis on %d/%d ticks | %.2f b/t / %.0f m/s",
                    new Object[]{this.count, this.spent, this.appliedTicks, this.debugTicks, bpt, bpt * 20.0}
                );
                this.debugTicks = 0;
                this.appliedTicks = 0;
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onMove(PlayerMoveEvent event) {
        if (this.boostPending && event.type == MoverType.SELF) {
            this.boostPending = false;
            if (this.mc.player != null
                && this.mc.level != null
                && this.mc.player == this.trackedPlayer
                && this.mc.level == this.trackedWorld
                && this.mc.player.isAlive()
                && !this.mc.player.isPassenger()
                && !this.correctionReceived.get()) {
                if (event.movement != Vec3.ZERO) {
                    Vec3 velocity = event.movement;
                    GrimEntityBoost.Mode current = this.mode.get();
                    double budget = current == GrimEntityBoost.Mode.Issue
                        ? 0.06
                        : current == GrimEntityBoost.Mode.OffsetErase ? (Double)this.offsetBudget.get() : 0.08 * this.count * (Double)this.safety.get();
                    if (!(budget <= 0.0)) {
                        double dx;
                        double dz;
                        Vec3 push;
                        if (current == GrimEntityBoost.Mode.OffsetErase) {
                            Vec3 heading = this.heading(velocity);
                            dx = heading.x * budget;
                            dz = heading.z * budget;
                            push = new Vec3(dx, 0.0, dz);
                        } else if (current == GrimEntityBoost.Mode.Issue) {
                            dx = velocity.x <= 0.0 ? -budget : budget;
                            dz = velocity.z <= 0.0 ? -budget : budget;
                            push = cappedPush(velocity, dx, dz, (Double)this.maxSpeed.get(), 0.0);
                        } else {
                            Vec3 heading = this.heading(velocity);
                            double scale = budget / Math.max(Math.abs(heading.x), Math.abs(heading.z));
                            dx = heading.x * scale;
                            dz = heading.z * scale;
                            push = cappedPush(
                                velocity,
                                dx,
                                dz,
                                (Double)this.maxSpeed.get(),
                                verticalAllowance(
                                    (Boolean)this.vertical.get(), this.mc.player.isFallFlying(), this.countPushable(true), (Double)this.safety.get()
                                )
                            );
                        }
                        if (push.lengthSqr() != 0.0) {
                            Vec3 boosted = velocity.add(push);
                            this.mc.player.setDeltaMovement(boosted);
                            ((IVec3)event.movement).meteor$set(boosted);
                            this.spent = Math.max(Math.abs(push.x), Math.abs(push.z));
                            this.appliedTicks++;
                        }
                    }
                }
            }
        }
    }

    static int record(int[] recent, int live) {
        System.arraycopy(recent, 1, recent, 0, recent.length - 1);
        recent[recent.length - 1] = live;
        return Arrays.stream(recent).max().orElse(0);
    }

    static Vec3 cappedPush(Vec3 velocity, double dx, double dz, double cap, double dy) {
        double speed = Math.sqrt((velocity.x + dx) * (velocity.x + dx) + (velocity.z + dz) * (velocity.z + dz));
        if (speed > cap) {
            double current = velocity.horizontalDistance();
            if (current >= cap) {
                return Vec3.ZERO;
            }

            double room = (cap - current) / (speed - current);
            dx *= room;
            dz *= room;
        }

        return new Vec3(dx, dy, dz);
    }

    static double verticalAllowance(boolean enabled, boolean gliding, int currentContacts, double safety) {
        return enabled && gliding && currentContacts > 0 ? 0.05 * safety : 0.0;
    }

    private Vec3 heading(Vec3 velocity) {
        if (this.direction.get() == GrimEntityBoost.Direction.Motion && velocity.horizontalDistance() > 1.0E-4) {
            return new Vec3(velocity.x, 0.0, velocity.z).normalize();
        } else {
            double yaw = Math.toRadians(this.mc.player.getYRot());
            return new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
    }

    private int countPushable() {
        return this.countPushable(this.mc.player.isFallFlying());
    }

    private int countPushable(boolean currentOnly) {
        if (!this.mc.player.isPassenger() && !this.mc.player.isSpectator()) {
            AABB box = this.contactBox(currentOnly);
            int found = 0;

            for (Entity entity : this.mc.level.entitiesForRendering()) {
                if (entity != this.mc.player
                    && !entity.isSpectator()
                    && this.isPushable(entity)
                    && GrimContactGeometry.canPush(entity.getTeam(), this.mc.player.getTeam())
                    && GrimContactGeometry.touches(box, entity.getBoundingBox())) {
                    found++;
                }
            }

            return found;
        } else {
            return 0;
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

    private boolean isPushable(Entity entity) {
        return !(entity instanceof ArmorStand) && !(entity instanceof Bat) && !(entity instanceof Parrot)
            ? entity instanceof LivingEntity || entity instanceof AbstractBoat || entity instanceof AbstractMinecart
            : false;
    }

    private AABB contactBox(boolean currentOnly) {
        Vec3 pos = this.mc.player.position();
        Vec3 previous = !currentOnly && this.lastPos != null ? this.lastPos : pos;
        return GrimContactGeometry.entityContact(previous, pos, (float)this.mc.player.getAttributeValue(Attributes.SCALE), this.movementThreshold());
    }

    private double movementThreshold() {
        return ViaProtocolUtil.isLegacyBand(ViaProtocolUtil.targetProtocol()) ? 0.03 : 2.0E-4;
    }

    public String getInfoString() {
        if (this.mode.get() == GrimEntityBoost.Mode.OffsetErase) {
            return this.hardGrace > 0
                ? Lang.f("hard collision | %+.2f/tick", (Double)this.offsetBudget.get())
                : Lang.tr("no hard collision");
        }

        if (this.count == 0) {
            return Lang.tr("no entities");
        } else {
            double budget = this.mode.get() == GrimEntityBoost.Mode.Issue ? 0.06 : 0.08 * this.count * (Double)this.safety.get();
            return this.live == 0 ? Lang.f("%d held | %+.3f/axis", this.count, budget) : Lang.f("%d entities | %+.3f/axis", this.live, budget);
        }
    }

    public static enum Direction {
        Motion("Motion"),
        Look("Look");

        private final String title;

        private Direction(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }

    public static enum Mode {
        Ride("Ride"),
        Issue("Issue"),
        OffsetErase("Offset-Erase");

        private final String title;

        private Mode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }
}
