package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.InputJumpOverride;
import bep.hax.util.FlightPathClearance;
import bep.hax.util.GrimFireworkCharge;
import bep.hax.util.Lang;
import bep.hax.util.PorpoiseSolver;
import bep.hax.util.RideWindow;
import bep.hax.util.RocketLaunchTracker;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.TravelForecast;
import bep.hax.util.Utils;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.DoubleSupplier;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.ActiveModulesChangedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.world.ParticleEvent;
import meteordevelopment.meteorclient.events.world.PlaySoundEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;

public class ControlFly extends Module {
    public static ControlFly INSTANCE;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgFirework = this.settings.createGroup("Firework");
    private final SettingGroup sgChestSwap = this.settings.createGroup("Chest Swap");
    private final SettingGroup sgGrim = this.settings.createGroup("Grim Glide");
    private final Setting<Boolean> autoFirework = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("auto-firework")).description("Automatically use fireworks to maintain flight."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ControlFly.HoverMode> hoverMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("hover-mode"))
                        .description(
                            "FREEZE pins your position, with a manual-physics fallback. FLIP_FLOP alternates yaw while thrust is available. Neither guarantees acceptance."
                        ))
                    .defaultValue(ControlFly.HoverMode.FREEZE))
                .build()
        );
    private final Setting<Double> hoverPitch = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("hover-pitch"))
                        .description("Pitch angle when idle. Negative values angle upward to maintain altitude."))
                    .defaultValue(-1.25)
                    .min(-10.0)
                    .max(10.0)
                    .sliderRange(-10.0, 10.0))
                .build()
        );
    private final Setting<Double> upAngle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("up-angle"))
                    .description(
                        "Climb angle in degrees while holding jump with a direction key. 30-60 keeps the firework window saturated. Jump alone still climbs straight up."
                    ))
                .defaultValue(45.0)
                .min(0.0)
                .max(90.0)
                .sliderRange(0.0, 90.0)
                .build()
        );
    private final Setting<Double> downAngle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("down-angle"))
                    .description(
                        "Dive angle in degrees while holding sneak with a direction key. Shallower than the climb by default. Sneak alone still drops straight down."
                    ))
                .defaultValue(20.0)
                .min(0.0)
                .max(90.0)
                .sliderRange(0.0, 90.0)
                .build()
        );
    private final Setting<Boolean> smoothCamera = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("smooth-camera")).description("Smooth out camera jitter when hovering idle.")).defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hideRocketParticles = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("hide-rocket-particles"))
                        .description("Hide firework rocket particles including launch and trail effects."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> antiWaste = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("anti-waste"))
                        .description("A right-click on a block while holding a rocket launches it instead of wasting it on the ground."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> autoTakeoff = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("auto-takeoff"))
                        .description("Deploy the elytra automatically when jumping while airborne (no double jump needed)."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> responsiveDescend = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("responsive-descend"))
                        .description("While sneaking with a movement key, descend along your look pitch instead of the fixed down-angle."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> fallChestplate = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("fall-chestplate"))
                        .description("While sneaking and falling near another player, swap a chestplate you hold onto your chest."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<ControlFly.Refire> refire = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("refire"))
                            .description(
                                "When the next rocket is lit. CONTINUOUS: early refire estimated from rocket life and latency. TIMED: fixed delay. ON_DEATH: when the current one dies."
                            ))
                        .defaultValue(ControlFly.Refire.CONTINUOUS))
                    .visible(this.autoFirework::get))
                .build()
        );
    private final Setting<Double> fireworkDelay = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("firework-delay"))
                        .description("Base delay in seconds between firework uses."))
                    .defaultValue(1.5)
                    .min(0.5)
                    .sliderRange(0.5, 5.0)
                    .visible(() -> (Boolean)this.autoFirework.get() && this.refire.get() == ControlFly.Refire.TIMED))
                .build()
        );
    private final Setting<Boolean> durationScaling = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("duration-scaling"))
                            .description("Scale firework delay based on firework flight duration."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.autoFirework.get() && this.refire.get() == ControlFly.Refire.TIMED))
                .build()
        );
    private final Setting<Double> safetyMargin = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("safety-margin"))
                        .description("Seconds subtracted from the estimated refire time. Latency and server scheduling can still leave thrust gaps."))
                    .defaultValue(0.2)
                    .min(0.0)
                    .max(1.0)
                    .sliderRange(0.0, 0.5)
                    .visible(
                        () -> (Boolean)this.autoFirework.get()
                            && (
                                this.refire.get() == ControlFly.Refire.CONTINUOUS
                                    || this.refire.get() == ControlFly.Refire.TIMED && (Boolean)this.durationScaling.get()
                            )
                    ))
                .build()
        );
    private final Setting<Boolean> leanRefire = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("lean-refire"))
                            .description(
                                "CONTINUOUS only: time the next rocket from its true shortest life and the full round trip, so fewer rockets overlap. Off relights 6-10 ticks earlier."
                            ))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.autoFirework.get() && this.refire.get() == ControlFly.Refire.CONTINUOUS))
                .build()
        );
    private final Setting<ControlFly.FuelOut> fuelOut = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("fuel-out"))
                            .description(
                                "What happens when the last rocket is gone. DISABLE turns the module off and hands the camera back. GLIDE keeps steering on the keys."
                            ))
                        .defaultValue(ControlFly.FuelOut.DISABLE))
                    .visible(this.autoFirework::get))
                .build()
        );
    private final Setting<Boolean> guardedTravel = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("guarded-travel"))
                        .description(
                            "Preview powered legs and rocket loss from measured movement. Requires RocketBoost guarded-flight. At fuel-out, keep steering an ordinary glide."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> useBoost = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("firework-boost"))
                            .description(
                                "Enable RocketBoost while this module controls flight. Its amount and speed settings still apply; no speed or acceptance guarantee. Off by default: 2b2t's anticheat no longer accepts the boost."
                            ))
                        .defaultValue(false))
                    .onChanged(val -> {
                        if (this.isActive()) {
                            if (val) {
                                this.enableBoost();
                            } else {
                                this.disableBoost();
                            }
                        }
                    }))
                .build()
        );
    private final Setting<Boolean> porpoise = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("porpoise"))
                            .description(
                                "Alternate climb and dive pitch around the starting altitude. Jump and sneak override the swing; a leg heading into terrain flips early."
                            ))
                        .defaultValue(true))
                    .visible(this.useBoost::get))
                .build()
        );
    private final Setting<Integer> porpoiseHeight = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("porpoise-height"))
                            .description(
                                "Total climb-and-dive range in blocks, or the cap on the measured swing with fill-corridor on. A larger range needs more clear space."
                            ))
                        .defaultValue(24))
                    .min(4)
                    .max(250)
                    .sliderRange(8, 60)
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get()))
                .build()
        );
    private final Setting<Boolean> asymmetricLegs = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("asymmetric-legs"))
                            .description("Search separate climb and dive angles. A refinement replaces the seed only when its model score improves."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get()))
                .build()
        );
    private final Setting<Boolean> pumpLegs = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("pump-legs"))
                            .description(
                                "Refine turn-in, dive pattern and climbing pitch in the local model. A higher model score does not guarantee faster or accepted live flight."
                            ))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get() && (Boolean)this.asymmetricLegs.get()))
                .build()
        );
    private final Setting<Boolean> fillCorridor = this.sgFirework
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("fill-corridor"))
                            .description(
                                "Swing through all the clear air above and below, centred on the corridor, instead of porpoise-height around the start altitude."
                            ))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get()))
                .build()
        );
    private final Setting<Double> corridorMargin = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("corridor-margin"))
                        .description("Blocks kept off the floor and ceiling of the measured corridor, covering a flip one tick late plus a block edge."))
                    .defaultValue(3.0)
                    .min(1.0)
                    .max(16.0)
                    .sliderRange(1.0, 8.0)
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get() && (Boolean)this.fillCorridor.get()))
                .build()
        );
    private final Setting<ControlFly.Economy> rocketEconomy = this.sgFirework
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("rocket-economy"))
                            .description(
                                "EVERY_WINDOW relights on the refire cadence whenever the swing flies. CLIMB_ONLY lights rockets only on climbs: about half the rockets at lower speed."
                            ))
                        .defaultValue(ControlFly.Economy.EVERY_WINDOW))
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.porpoise.get()))
                .build()
        );
    private final Setting<Boolean> chestSwap = this.sgChestSwap
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chest-swap"))
                        .description(
                            "No elytra durability loss: wear the elytra and carry a chestplate anywhere in the inventory - it is moved to the hotbar and swapped silently, any hotbar slot works. Interval: chest-swap-interval in the BepHax tab. Turn off to fly on manual rockets. While it runs with the pair in a hotbar slot, every swap resets the weapon's attack charge on the server: KillAura does not swing and melee hits land weak."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> muteElytraSound = this.sgChestSwap
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("mute-elytra-sound"))
                        .description("Silence armour equip sounds while the chest swap runs."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> grimGlide = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-glide"))
                        .description(
                            "Drive the glide from the pitch Grim predicts, with the rocket aligned to the sent aim. Off leaves every steering path in this module exactly as it was."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> grimCruisePitch = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-cruise-pitch"))
                        .description(
                            "Pitch held while cruising. Grim's elytra prediction glides almost level around -1, which is the angle the server computes the flight from."
                        ))
                    .defaultValue(-1.0)
                    .range(-90.0, 90.0)
                    .sliderRange(-20.0, 20.0)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Double> grimClimbPitch = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-climb-pitch"))
                        .description("Pitch while jump is held. With no movement key the heading is reversed so the climb stays vertical."))
                    .defaultValue(-45.0)
                    .range(-90.0, 0.0)
                    .sliderRange(-90.0, -10.0)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Double> grimDescendPitch = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-descend-pitch"))
                        .description("Pitch while sneak is held."))
                    .defaultValue(45.0)
                    .range(0.0, 90.0)
                    .sliderRange(10.0, 90.0)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Boolean> grimFollowCamera = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-follow-camera"))
                        .description(
                            "Take the flight heading from your camera every tick. Off locks the heading to the one held when the module was turned on."
                        ))
                    .defaultValue(true)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Double> grimJitter = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-jitter"))
                        .description(
                            "Alternating degrees added to the sent yaw so no two looks on the wire are identical. Keep it small: the server predicts with the value it receives."
                        ))
                    .defaultValue(1.0)
                    .range(0.0, 3.0)
                    .sliderRange(0.0, 3.0)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Double> grimTurnSpeed = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-turn-speed"))
                        .description("Degrees per tick the aim is allowed to move when it is re-requested."))
                    .defaultValue(45.0)
                    .range(5.0, 180.0)
                    .sliderRange(10.0, 90.0)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Boolean> grimAutoRocket = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-auto-rocket"))
                        .description("Light a firework before the attached one burns out, so the boost never lapses."))
                    .defaultValue(true)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Integer> grimRocketLead = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("grim-rocket-lead"))
                        .description("Ticks before the attached rocket's earliest expiry to light the next one."))
                    .defaultValue(2)
                    .range(0, 20)
                    .sliderRange(0, 10)
                    .visible(() -> (Boolean)this.grimGlide.get() && (Boolean)this.grimAutoRocket.get()))
                .build()
        );
    private final Setting<Double> grimTargetSpeed = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("grim-target-speed"))
                        .description(
                            "Horizontal speed the pitch servo holds, in blocks per tick. 1.2 is about 24 m/s and is what a -1 glide settles at."
                        ))
                    .defaultValue(1.2)
                    .range(0.2, 2.0)
                    .sliderRange(0.4, 1.8)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Boolean> grimSpeedServo = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-speed-servo"))
                        .description(
                            "Steepen the pitch when faster than the target. Suspended while a rocket burns, because a burning rocket sets the speed, not the pitch."
                        ))
                    .defaultValue(true)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Integer> grimSetbackPause = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("grim-setback-pause"))
                        .description(
                            "Ticks to stop steering for after the server moves you, so the module does not keep flying into a setback. 0 disables."
                        ))
                    .defaultValue(20)
                    .range(0, 100)
                    .sliderRange(0, 60)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Boolean> grimSprintJump = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-sprint-jump"))
                        .description(
                            "Hold the jump key on a ground tick so vanilla relaunches the glide and the impulse Grim allows by default is carried back into it. Yields to ElytraBounce."
                        ))
                    .defaultValue(false)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Boolean> grimStartWithoutElytra = this.sgGrim
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("grim-start-without-elytra"))
                        .description(
                            "Send the glide start yourself while the chest slot holds no elytra. Grim's own elytra checks are off by default, so only the server's validation of the start can refuse it: this is the whole risk, and nothing here can make the server accept it."
                        ))
                    .defaultValue(false)
                    .visible(this.grimGlide::get))
                .build()
        );
    private final Setting<Integer> grimStartInterval = this.sgGrim
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("grim-start-interval"))
                        .description("Ticks between two glide-start attempts. Keep it above 1: ElytraFrequency flags two starts in the same or consecutive ticks."))
                    .defaultValue(10)
                    .range(2, 40)
                    .sliderRange(2, 20)
                    .visible(() -> (Boolean)this.grimGlide.get() && (Boolean)this.grimStartWithoutElytra.get()))
                .build()
        );
    private static final double GRIM_SERVO_SLOPE = 12.5;
    private static final double GRIM_SERVO_FLOOR = -30.0;
    private float grimLockedYaw;
    private boolean grimYawArmed;
    private boolean grimJitterNegative;
    private float grimSentPitch;
    private int grimSetbackTicks;
    private int grimRocketCooldown;
    private boolean grimJumpForced;
    private int grimAirborneTicks;
    private int grimStartCooldown;
    private final ChestSwapGlide glideSwap = new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext);
    private int debugTicks = 0;
    private ElytraBounce elytraBounce;
    private boolean flipFlop = false;
    private double nextFireworkDelay = 1.5;
    private long lastFireworkNanos;
    private int fireworkRetryTicks;
    private final RocketLaunchTracker rocketLaunch = new RocketLaunchTracker();
    private Set<Integer> attachedRocketIds = Set.of();
    private int observedWindowRemaining = -1;
    private Object flightPlayer;
    private Object flightWorld;
    private String controlBlocked;
    private boolean fuelOutNotified;
    private RocketBoost.MotionSample postMotion;
    private Vec3 guardedPosition;
    private Vec3 guardedVelocity;
    private boolean guardedDecided;
    private boolean guardedRocketAllowed;
    private boolean guardedFlightWarned;
    private boolean guardedSwing;
    private String guardedStatus = "calibrating";
    private boolean frozen = false;
    private Vec3 wirePos = null;
    private int pinArmTick = -1;
    private int keepaliveTicks = 0;
    private int lastWirePosTick = -1;
    private int rotOnlyRun = 0;
    private boolean stepDue = false;
    private Vec3 pendingStep = null;
    private boolean parkedWithRocket = false;
    private String parkBlocked = null;
    private final AtomicInteger passMovePackets = new AtomicInteger();
    private volatile boolean reanchor = false;
    private int recentSetbacks = 0;
    private int ticksSinceSetback = 0;
    private int reparkCooldown = 0;
    private double parkLastX;
    private double parkLastZ;
    private int parkDriftTicks = 0;
    private int takeoffTicks = 0;
    private int takeoffPhase = 0;
    private boolean lastTickLiquid = false;
    private int fallChestCooldown = 0;
    private boolean fallChestActive = false;
    private static final int PARK_DRIFT_LIMIT = 4;
    private static final double PARK_DRIFT = 0.03;
    private static final double HOVER_VY_GAIN = 100.0;
    private static final double HOVER_PITCH_LIMIT = 10.0;
    private boolean boostToggledByUs = false;
    private boolean boostFromPitch40 = false;
    private static final double FIREWORK_TERMINAL_SPEED = 1.7;
    private static final int POSITION_REMINDER_TICKS = 20;
    private static final int ROT_ONLY_GUARD = 18;
    private static final double DEFAULT_GRAVITY = 0.08;
    private static final double GHOST_CLEARANCE = 4.0;
    private boolean porpoising = false;
    private boolean porpoiseDescending = false;
    private int porpoiseFlipTicks = 0;
    private int porpoiseLegTicks = 0;
    private double porpoiseTarget = 0.0;
    private static final int WINDOW_GRACE = 10;
    private int windowGraceTicks = 0;
    private int clickBlockedTicks = 0;
    private int ticksSinceFirework = 0;
    private double corridorFloor = Double.NaN;
    private double corridorCeiling = Double.NaN;
    private double porpoiseSwing = 0.0;
    private int corridorMeasureTicks = 0;
    private static final int CORRIDOR_REMEASURE = 10;
    private static final int CLEARANCE_STEPS = 7;
    private static final double SWING_STEP = 8.0;
    private Vec3 porpoiseLastPos = null;
    private boolean economyHoldRocket = false;
    private PorpoiseSolver.Legs economyLegs = null;
    private static final float ECONOMY_DIVE = 35.0F;
    private static final float ECONOMY_CLIMB = 60.0F;
    private static final float ECONOMY_TOP_TURN_IN = 79.0F;
    private static final float ECONOMY_BOTTOM_TURN_IN = 68.0F;
    private static final double ECONOMY_DIVE_SLOPE = 6.0;
    private static final double ECONOMY_CLIMB_SLOPE = 3.0;
    private static final int DEFAULT_PING_MS = 200;
    private static final double LEG_OVERSHOOT = 3.0;
    private static final double MIN_LEG_LOOKAHEAD = 12.0;
    private static final double MAX_LEG_LOOKAHEAD = 128.0;
    private boolean idleHovering = false;
    private double prevActualX;
    private double prevActualZ;
    private double smoothX;
    private double smoothZ;
    private double prevSmoothX;
    private double prevSmoothZ;

    public ControlFly() {
        super(Bep.HUNT_CATEGORY, "control-fly", "Elytra steering, rocket scheduling and optional modeled flight controls.");
        INSTANCE = this;
    }

    public boolean shouldHideRocketParticles() {
        return this.isActive() && (Boolean)this.hideRocketParticles.get();
    }

    public boolean isIdleHovering() {
        return this.isActive() && this.idleHovering && (Boolean)this.smoothCamera.get() && this.hoverMode.get() == ControlFly.HoverMode.FLIP_FLOP;
    }

    public double getSmoothCamX(float tickDelta) {
        return Mth.lerp(tickDelta, this.prevSmoothX, this.smoothX);
    }

    public double getSmoothCamZ(float tickDelta) {
        return Mth.lerp(tickDelta, this.prevSmoothZ, this.smoothZ);
    }

    @EventHandler
    private void onParticle(ParticleEvent event) {
        if (this.shouldHideRocketParticles() && event.particle.getType() == ParticleTypes.FIREWORK) {
            event.cancel();
        }
    }

    public void onActivate() {
        this.resetFlight();
        this.flipFlop = false;
        this.idleHovering = false;
        this.nextFireworkDelay = (Double)this.fireworkDelay.get();
        this.lastFireworkNanos = System.nanoTime();
        this.clearPark();
        this.recentSetbacks = 0;
        this.reparkCooldown = 0;
        this.parkBlocked = null;
        this.porpoising = false;
        this.porpoiseFlipTicks = 0;
        this.porpoiseLegTicks = 0;
        this.windowGraceTicks = 0;
        this.clickBlockedTicks = 0;
        this.ticksSinceFirework = 100;
        this.takeoffTicks = 0;
        this.takeoffPhase = 0;
        this.lastTickLiquid = false;
        InputJumpOverride.clear();
        if ((Boolean)this.useBoost.get()) {
            this.enableBoost();
        }
    }

    public void onDeactivate() {
        InputJumpOverride.clear();
        this.takeoffPhase = 0;
        this.takeoffTicks = 0;
        this.resetFlight();
        DeepSwapManager.getInstance().restoreNow(Utils.FIREWORK_SWAP_OWNER);
        this.disableBoost();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        InputJumpOverride.clear();
        this.takeoffPhase = 0;
        this.takeoffTicks = 0;
        this.resetFlight();
    }

    private void resetFlight() {
        this.resetSteering();
        this.resetGrim();
        this.glideSwap.reset();
        this.recentSetbacks = this.ticksSinceSetback = this.reparkCooldown = 0;
        this.fireworkRetryTicks = this.clickBlockedTicks = 0;
        this.rocketLaunch.reset();
        this.attachedRocketIds = Set.of();
        this.observedWindowRemaining = -1;
        this.flightPlayer = this.flightWorld = null;
        this.controlBlocked = null;
        this.postMotion = null;
        this.fuelOutNotified = false;
        this.guardedFlightWarned = false;
    }

    private void resetSteering() {
        this.clearGuarded();
        this.idleHovering = false;
        this.clearPark();
        this.porpoising = false;
        this.porpoiseFlipTicks = this.porpoiseLegTicks = this.windowGraceTicks = 0;
        this.porpoiseTarget = 0.0;
        this.porpoiseLastPos = null;
        this.economyHoldRocket = false;
        this.guardedSwing = false;
        this.clearOwnAim();
    }

    private void resetGrim() {
        this.grimYawArmed = false;
        this.grimJitterNegative = false;
        this.grimSentPitch = 0.0F;
        this.grimSetbackTicks = 0;
        this.grimRocketCooldown = 0;
        this.grimAirborneTicks = 0;
        this.grimStartCooldown = 0;
        if (this.grimJumpForced) {
            this.grimJumpForced = false;
            InputJumpOverride.clear();
        }
    }
    private void releaseSteeringOutputs() {
        this.clearGuarded();
        this.idleHovering = false;
        this.clearPark();
        this.porpoiseLastPos = null;
        this.porpoiseFlipTicks = 0;
        this.economyHoldRocket = false;
        this.clearOwnAim();
    }

    private void clearGuarded() {
        this.guardedPosition = this.guardedVelocity = null;
        this.guardedDecided = this.guardedRocketAllowed = false;
    }

    private void clearOwnAim() {
        RotationUtils aim = RotationUtils.getInstance();
        if (aim.isOwner(this)) {
            aim.clearRotations(this);
        }
    }

    public static void beforeTeleportApplied() {
        if (INSTANCE != null && INSTANCE.isActive()) {
            if (INSTANCE.frozen && INSTANCE.reanchor) {
                INSTANCE.flightPlayer = INSTANCE.mc.player;
                INSTANCE.flightWorld = INSTANCE.mc.level;
                INSTANCE.postMotion = null;
            } else {
                INSTANCE.releaseSteeringOutputs();
                RotationUtils.getInstance().keepWireFresh();
                INSTANCE.flightPlayer = INSTANCE.mc.player;
                INSTANCE.flightWorld = INSTANCE.mc.level;
                INSTANCE.reparkCooldown = 40;
                INSTANCE.postMotion = null;
            }
        }
    }

    @EventHandler
    private void onActiveModulesChanged(ActiveModulesChangedEvent event) {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (this.boostToggledByUs && (boost == null || !boost.isActive())) {
            this.boostToggledByUs = false;
        }
    }

    private boolean rocketlessCharged() {
        return (Boolean)this.useBoost.get() && GrimFireworkCharge.get().isCharged();
    }

    private boolean bounceOwnsGlide() {
        if (this.elytraBounce == null) {
            this.elytraBounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
        }

        return this.elytraBounce != null && this.elytraBounce.isActive() && this.elytraBounce.enabled() && this.elytraBounce.shouldAutoJump();
    }

    private void enableBoost() {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (boost != null) {
            if (boost.isActive()) {
                Pitch40 pitch40 = (Pitch40)Modules.get().get(Pitch40.class);
                if (pitch40 != null && pitch40.relinquishBoostOwnership(boost)) {
                    this.boostToggledByUs = this.boostFromPitch40 = true;
                }
            } else {
                boost.toggle();
                this.boostToggledByUs = boost.isActive();
                this.boostFromPitch40 = false;
            }
        }
    }

    private void disableBoost() {
        if (this.boostToggledByUs) {
            this.boostToggledByUs = false;
            boolean fromPitch40 = this.boostFromPitch40;
            this.boostFromPitch40 = false;
            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            if (boost != null && boost.isActive()) {
                Pitch40 pitch40 = fromPitch40 ? (Pitch40)Modules.get().get(Pitch40.class) : null;
                if (pitch40 == null || !pitch40.reclaimBoostOwnership(boost)) {
                    boost.toggle();
                }
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.isActive()) {
            if (this.mc.player != null && this.mc.level != null && this.mc.gameMode != null) {
                if (this.flightPlayer != this.mc.player || this.flightWorld != this.mc.level) {
                    this.resetFlight();
                    this.flightPlayer = this.mc.player;
                    this.flightWorld = this.mc.level;
                    this.nextFireworkDelay = (Double)this.fireworkDelay.get();
                    this.lastFireworkNanos = System.nanoTime();
                    this.ticksSinceFirework = 100;
                }

                if (this.fallChestCooldown > 0) {
                    this.fallChestCooldown--;
                }

                if (this.mc.player.isAlive()) {
                    this.tickFallChestplate();
                    this.tickTakeoffJump();
                    this.grimTickStartGlide();

                    if (!this.mc.player.isFallFlying()) {
                        this.tryAutoTakeoff();
                    }
                }

                if (this.mc.player.isAlive() && !this.mc.player.isPassenger() && this.mc.player.isFallFlying()) {
                    this.ticksSinceFirework++;
                    if (this.fireworkRetryTicks > 0) {
                        this.fireworkRetryTicks--;
                    }

                    this.refreshRocketObservation();
                    TickPacer.arm();
                    if ((Boolean)this.grimGlide.get() && this.tickGrimGlide()) {
                        this.debugLine();
                        return;
                    }
                    if (this.diveOwnsFlight()) {
                        this.clearGuarded();
                        this.idleHovering = false;
                        this.clearPark();
                        this.porpoising = false;
                        this.porpoiseFlipTicks = this.porpoiseLegTicks = this.windowGraceTicks = 0;
                        this.clearOwnAim();
                        this.glideSwap.tick(false, this.impulseApplied() && this.glideSwap.isEngaged() && ChestSwapGlide.holdsGlideClear());
                        this.controlBlocked = "mace dive";
                    } else {
                        RotationUtils aim = RotationUtils.getInstance();
                        ElytraRecast recast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
                        if (!this.bounceOwnsGlide() && (recast == null || !recast.isActive() || !recast.isRecovering())) {
                            if ((Boolean)this.autoFirework.get()) {
                                DeepSwapManager.getInstance().scheduleRestore(Utils.FIREWORK_SWAP_OWNER, 40);
                            }

                            if (this.postMotion != null && this.postMotion.changed(this.mc.player, this.mc.player.getDeltaMovement())) {
                                this.clearOwnAim();
                                this.serviceUnsteered(this.glideSwap.isEngaged() && ChestSwapGlide.holdsGlideClear());
                                this.releaseSteeringOutputs();
                                this.reparkCooldown = 40;
                                this.controlBlocked = "motion changed";
                            } else if (!aim.isOwner(null) && !aim.isOwner(this)) {
                                this.clearGuarded();
                                this.idleHovering = false;
                                this.clearPark();
                                this.porpoising = false;
                                this.windowGraceTicks = 0;
                                this.clearOwnAim();
                                this.serviceUnsteered(false);
                                this.controlBlocked = "aim owner";
                            } else {
                                this.controlBlocked = null;
                                this.guardedDecided = this.guardedRocketAllowed = false;
                                if ((Boolean)this.guardedTravel.get()) {
                                    Vec3 position = this.mc.player.position();
                                    this.guardedVelocity = this.guardedPosition == null ? null : position.subtract(this.guardedPosition);
                                    this.guardedPosition = position;
                                } else {
                                    this.guardedPosition = this.guardedVelocity = null;
                                }

                                this.handleMovement();
                                boolean rocketsGone = !this.rocketlessCharged()
                                    && (Boolean)this.autoFirework.get()
                                    && !this.hasAnyFirework()
                                    && !this.fireworkAttached()
                                    && !this.rocketLaunch.pending();
                                if (rocketsGone && (!this.idleHovering || this.hoverMode.get() != ControlFly.HoverMode.FREEZE)) {
                                    if (this.fuelOut.get() == ControlFly.FuelOut.DISABLE && !this.guardedControls()) {
                                        this.info("Out of firework rockets, disabling.", new Object[0]);
                                        this.toggle();
                                        return;
                                    }

                                    if (!this.fuelOutNotified) {
                                        this.fuelOutNotified = true;
                                        this.info("Out of firework rockets, gliding on the keys.", new Object[0]);
                                    }
                                } else if (!rocketsGone) {
                                    this.fuelOutNotified = false;
                                }

                                boolean freezeParking = this.idleHovering && this.hoverMode.get() == ControlFly.HoverMode.FREEZE;
                                if (!freezeParking) {
                                    this.clearPark();
                                    this.recentSetbacks = 0;
                                } else if (this.frozen) {
                                    if (this.parkDrifting()) {
                                        // The park only rewrites the client position: a real
                                        // drift above the movement threshold is still
                                        // simulated server-side, so brake instead of holding.
                                        this.clearPark();
                                        this.reparkCooldown = 20;
                                        RotationUtils.getInstance().setRotationFullInstant(this, 0, this.antiDriftYaw(), this.hoverServoPitch());
                                        return;
                                    }

                                    if (this.reanchor) {
                                        this.reanchor = false;
                                        this.wirePos = this.mc.player.position();
                                        this.pendingStep = null;
                                        this.ticksSinceSetback = 0;
                                        if (this.fireworkAttached() && ++this.recentSetbacks >= 3) {
                                            this.clearPark();
                                            this.recentSetbacks = 0;
                                            this.reparkCooldown = 40;
                                        }
                                    } else if (this.recentSetbacks > 0 && ++this.ticksSinceSetback > 100) {
                                        this.recentSetbacks = 0;
                                    }

                                    if (this.frozen) {
                                        this.parkedWithRocket = this.fireworkAttached();
                                        if (TickPacer.clientTick() > this.pinArmTick) {
                                            this.parkBlocked = this.parkBlockedBy();
                                            if (this.parkBlocked != null && TickPacer.clientTick() > this.lastWirePosTick + 1) {
                                                this.clearPark();
                                            } else {
                                                this.mc.player.setDeltaMovement(Vec3.ZERO);
                                            }
                                        }
                                    }
                                }

                                if (this.idleHovering) {
                                    this.suppressBoost();
                                }

                                boolean freezeHolding = freezeParking && (this.frozen || this.parkBlocked == null);
                                boolean rocketDue = !freezeHolding
                                    && !rocketsGone
                                    && !this.rocketlessCharged()
                                    && (Boolean)this.autoFirework.get()
                                    && this.fireworkDue()
                                    && this.fireworkAtHand();
                                this.glideSwap.tick((Boolean)this.chestSwap.get() && !this.mc.player.onGround() && !this.bounceOwnsGlide(), rocketDue);
                                if (rocketDue && this.glideSwap.isServerGliding()) {
                                    this.handleFirework(Utils.prepareFirework(this.mc));
                                }

                                this.debugLine();
                            }
                        } else {
                            this.clearGuarded();
                            this.idleHovering = false;
                            this.clearPark();
                            this.porpoising = false;
                            this.windowGraceTicks = 0;
                            this.clearOwnAim();
                            this.glideSwap.tick(false);
                            this.controlBlocked = "movement owner";
                        }
                    }
                } else {
                    this.clearGuarded();
                    this.idleHovering = false;
                    this.clearPark();
                    this.porpoising = false;
                    this.porpoiseFlipTicks = this.porpoiseLegTicks = this.windowGraceTicks = 0;
                    this.rocketLaunch.clearPending();
                    this.clearOwnAim();
                    this.glideSwap.tick(false);
                }
            } else {
                this.resetFlight();
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onPacketSend(Send event) {
        if (event.packet instanceof ServerboundMovePlayerPacket packet) {
            if (this.mc.player != null && this.mc.player.isFallFlying()) {
                if (packet.hasPosition()) {
                    this.keepaliveTicks = 0;
                    if (this.passMovePackets.get() > 0) {
                        this.passMovePackets.decrementAndGet();
                        return;
                    }
                } else if (++this.rotOnlyRun >= 18) {
                    this.stepDue = true;
                }

                if (this.parkPinned()) {
                    if (packet.hasPosition()) {
                        if (this.pendingStep == null && !this.parkedWithRocket) {
                            if (packet.hasRotation()) {
                                this.mc
                                    .getConnection()
                                    .send(
                                        new Rot(
                                            packet.getYRot(this.mc.player.getYRot()),
                                            packet.getXRot(this.mc.player.getXRot()),
                                            packet.isOnGround(),
                                            packet.horizontalCollision()
                                        )
                                    );
                            }

                            event.cancel();
                        }
                    }
                }
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onMoveDispatched(Send event) {
        if (event.packet instanceof ServerboundMovePlayerPacket packet && this.mc.player != null) {
            this.glideSwap.onPacketSend(event);
            if (packet.hasPosition()) {
                this.pendingStep = null;
                this.wirePos = new Vec3(
                    packet.getX(this.mc.player.getX()),
                    packet.getY(this.mc.player.getY()),
                    packet.getZ(this.mc.player.getZ())
                );
                this.lastWirePosTick = TickPacer.clientTick();
                this.rotOnlyRun = 0;
                this.stepDue = false;
            }
        }
    }

    public static void beforeSendPosition() {
        if (INSTANCE != null && INSTANCE.isActive()) {
            INSTANCE.holdPark();
        }
    }

    private void holdPark() {
        if (this.mc.player != null && this.mc.level != null && this.mc.player.isFallFlying()) {
            if (this.pendingStep != null) {
                if (this.wirePos != null) {
                    this.wirePos = this.wirePos.subtract(this.pendingStep);
                }

                this.pendingStep = null;
            }

            if (this.parkPinned()) {
                if (this.mc.getCameraEntity() != this.mc.player) {
                    this.mc.player.setPos(this.wirePos);
                    this.mc.player.setDeltaMovement(Vec3.ZERO);
                } else {
                    this.keepaliveTicks++;
                    if ((this.keepaliveTicks >= 20 || this.stepDue) && TickPacer.clientTick() > this.lastWirePosTick + 1) {
                        Vec3 step = this.restingGlideStep();
                        this.wirePos = this.wirePos.add(step);
                        this.pendingStep = step;
                    }

                    this.mc.player.setPos(this.wirePos);
                    this.mc.player.setDeltaMovement(Vec3.ZERO);
                }
            }
        }
    }

    private boolean parkDrifting() {
        double x = this.mc.player.getX();
        double z = this.mc.player.getZ();
        // A setback teleports the player: that jump is not drift, and the park
        // reanchors on the new position instead of being torn down.
        if (this.reanchor || this.passMovePackets.get() > 0) {
            this.parkLastX = x;
            this.parkLastZ = z;
            this.parkDriftTicks = 0;
            return false;
        }

        double moved = Math.hypot(x - this.parkLastX, z - this.parkLastZ);
        this.parkLastX = x;
        this.parkLastZ = z;
        this.parkDriftTicks = moved > PARK_DRIFT ? this.parkDriftTicks + 1 : 0;
        return this.parkDriftTicks > PARK_DRIFT_LIMIT;
    }

    private boolean parkPinned() {
        return this.frozen
            && this.idleHovering
            && this.hoverMode.get() == ControlFly.HoverMode.FREEZE
            && this.wirePos != null
            && TickPacer.clientTick() > this.pinArmTick
            && !this.reanchor
            && this.passMovePackets.get() == 0;
    }

    private Vec3 restingGlideStep() {
        RotationUtils rotations = RotationUtils.getInstance();
        float pitch = rotations.getSentPitch();
        Vec3 look = Vec3.directionFromRotation(pitch, rotations.getSentYaw());
        return RideWindow.predictGliding(Vec3.ZERO, look, pitch, this.mc.player.getAttributeValue(Attributes.GRAVITY));
    }

    private String parkBlockedBy() {
        if (this.wirePos == null) {
            return "no wire position yet";
        } else if (this.reanchor || this.passMovePackets.get() > 0) {
            return "teleport in flight";
        } else if (this.mc.player.isPassenger()) {
            return "riding";
        } else if (this.mc.player.onGround() || this.mc.player.horizontalCollision) {
            return "collided";
        } else if (this.mc.player.isInWater() || this.mc.player.isInLava()) {
            return "in fluid";
        } else if (this.mc.player.onClimbable()) {
            return "on a climbable";
        } else if (this.mc.player.hasEffect(MobEffects.LEVITATION)) {
            return "levitating";
        } else if (this.mc.player.hasEffect(MobEffects.SLOW_FALLING)) {
            return "slow falling";
        } else if (Math.abs(this.mc.player.getAttributeValue(Attributes.GRAVITY) - 0.08) > 1.0E-9) {
            return "gravity changed";
        } else if (this.mc.player.hurtTime > 0) {
            return "taking damage";
        } else if (this.gliderNearlySpent()) {
            return "elytra nearly spent";
        } else {
            BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
            if (bepMine != null && bepMine.needsMiningTickPacket()) {
                return "mining";
            } else if (this.mc.level.getBlockStates(this.mc.player.getBoundingBox().inflate(0.05)).anyMatch(state -> !state.isAir())) {
                return "in a block";
            } else {
                return !this.clearOfTerrain() ? "near terrain" : null;
            }
        }
    }

    private boolean clearOfTerrain() {
        // 1 block of clearance, not 4: a block 2-4 blocks away cannot be hit while
        // hovering (the park only advances by the resting glide step, a few
        // millimetres per tick), and a 4-block keep-out is what forced FREEZE to
        // fall back to the drifting hover whenever the player stopped near the ground.
        return this.mc.level.noBlockCollision(this.mc.player, this.mc.player.getBoundingBox().inflate(1.0));
    }

    private boolean gliderNearlySpent() {
        ItemStack glider = ChestSwapGlide.gliderStack();
        return glider.isDamageableItem() && glider.getMaxDamage() - glider.getDamageValue() <= 2;
    }

    private void clearPark() {
        this.frozen = false;
        this.wirePos = null;
        this.pinArmTick = -1;
        this.keepaliveTicks = 0;
        this.lastWirePosTick = -1;
        this.rotOnlyRun = 0;
        this.stepDue = false;
        this.pendingStep = null;
        this.parkedWithRocket = false;
        this.reanchor = false;
        this.passMovePackets.set(0);
    }

    @EventHandler(
        priority = 200
    )
    private void onPacketReceive(Receive event) {
        this.glideSwap.onPacketReceive(event);
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            if (this.grimSetbackTicks <= 0 && (Integer)this.grimSetbackPause.get() > 0) {
                this.grimSetbackTicks = (Integer)this.grimSetbackPause.get();
            }
            if (this.frozen) {
                this.passMovePackets.incrementAndGet();
                this.reanchor = true;
            }
        }
    }

    private RocketBoost activeBoost() {
        if (!(Boolean)this.useBoost.get()) {
            return null;
        } else {
            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            return boost != null && boost.isActive() ? boost : null;
        }
    }

    private void suppressBoost() {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (boost != null && boost.isActive()) {
            boost.suppress();
        }
    }

    private boolean fireworkAttached() {
        return !this.attachedRocketIds.isEmpty();
    }

    private void refreshRocketObservation() {
        Set<Integer> attached = new HashSet<>();
        int remaining = -1;

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity rocket
                && rocket.isAlive()
                && ((FireworkRocketEntityAccessor)rocket).getAttachedToEntity() == this.mc.player) {
                attached.add(rocket.getId());
                Fireworks fireworks = (Fireworks)rocket.getItem().get(DataComponents.FIREWORKS);
                int life = ((FireworkRocketEntityAccessor)rocket).getLife();
                remaining = Math.max(remaining, this.leanRefire.get() ? RocketBoost.earliestDeath(fireworks, life) : flownEarliestDeath(fireworks, life));
            }
        }

        this.attachedRocketIds = attached.isEmpty() ? Set.of() : Set.copyOf(attached);
        this.observedWindowRemaining = remaining;
        if (BepSettings.debug()
            && this.refire.get() != ControlFly.Refire.ON_DEATH
            && !flownCadence((ControlFly.Refire)this.refire.get(), (Boolean)this.leanRefire.get())
            && this.rocketLaunch.pending()
            && this.rocketLaunch.age() == 2 * this.pingTicks() + 2) {
            this.info("Rocket attachment not observed after %d ticks; the next rocket may light.", new Object[]{this.rocketLaunch.age() + 1});
        }

        if (this.rocketLaunch.tick(this.attachedRocketIds) == RocketLaunchTracker.Observation.UNCONFIRMED && BepSettings.debug()) {
            this.warning("Rocket attachment not observed after %d ticks; firing again.", new Object[]{40});
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onTickPost(Post event) {
        if (this.grimJumpForced) {
            this.grimJumpForced = false;
            InputJumpOverride.clear();
        }
        this.postMotion = this.mc.player == null ? null : new RocketBoost.MotionSample(this.mc.player, this.mc.player.getDeltaMovement());
        if (this.mc.player != null && this.mc.player.isFallFlying() && this.idleHovering) {
            if (this.hoverMode.get() == ControlFly.HoverMode.FLIP_FLOP) {
                this.prevSmoothX = this.smoothX;
                this.prevSmoothZ = this.smoothZ;
                double currentX = this.mc.player.getX();
                double currentZ = this.mc.player.getZ();
                this.smoothX = (currentX + this.prevActualX) * 0.5;
                this.smoothZ = (currentZ + this.prevActualZ) * 0.5;
                this.prevActualX = currentX;
                this.prevActualZ = currentZ;
            }
        }
    }

    private boolean fireworkDue() {
        if ((Boolean)this.guardedTravel.get() && this.guardedDecided && !this.guardedRocketAllowed) {
            return false;
        } else if (this.porpoising && this.economyHoldRocket) {
            return false;
        } else if (this.fireworkRetryTicks <= 0
            && !this.mc.player.isUsingItem()
            && !awaitingAttachment(
                this.rocketLaunch.pending(),
                this.rocketLaunch.age(),
                this.pingTicks(),
                this.refire.get() == ControlFly.Refire.ON_DEATH,
                flownCadence((ControlFly.Refire)this.refire.get(), (Boolean)this.leanRefire.get())
            )) {
            if (this.refire.get() == ControlFly.Refire.TIMED) {
                if (System.nanoTime() - this.lastFireworkNanos < this.nextFireworkDelay * 1.0E9) {
                    return false;
                }
            } else if (this.refire.get() == ControlFly.Refire.ON_DEATH) {
                if (this.fireworkAttached()) {
                    return false;
                }
            } else {
                int ms = this.latencyMs();
                if (this.windowRemaining() > continuousLeadTicks(ms, (Double)this.safetyMargin.get(), (Boolean)this.leanRefire.get())) {
                    return false;
                }

                if (this.ticksSinceFirework < chaseGuardTicks(ms, (Boolean)this.leanRefire.get())) {
                    return false;
                }
            }

            return !this.mc.options.keyUse.isDown();
        } else {
            return false;
        }
    }

    static boolean awaitingAttachment(boolean pending, int age, int pingTicks, boolean onDeath, boolean flownCadence) {
        return pending && !flownCadence && (onDeath || age <= 2 * pingTicks + 2);
    }

    static boolean flownCadence(ControlFly.Refire refire, boolean lean) {
        return refire == ControlFly.Refire.CONTINUOUS && !lean;
    }

    static int continuousLeadTicks(int ms, double margin, boolean lean) {
        return (lean ? roundTripTicks(ms) : oneWayTicks(ms)) + (int)Math.ceil(margin * 20.0);
    }

    static int chaseGuardTicks(int ms, boolean lean) {
        return (lean ? roundTripTicks(ms) : oneWayTicks(ms)) + 2;
    }

    static int flownEarliestDeath(Fireworks fireworks, int life) {
        return RocketBoost.earliestDeath(fireworks, life) - (fireworks != null ? 10 : 0);
    }

    private boolean fireworkAtHand() {
        if (Utils.fireworkAtHand(this.mc)) {
            this.clickBlockedTicks = 0;
            return true;
        } else {
            if (this.findFireworkHotbar() == -1 && this.hasFireworkInInventory() && ++this.clickBlockedTicks == 40) {
                this.warning(
                    "Rockets are in the inventory but none has reached the hotbar for 2 seconds: an open container, an item on the cursor or another inventory action is in the way.",
                    new Object[0]
                );
            }

            return false;
        }
    }

    private boolean diveOwnsFlight() {
        ElytraMace mace = (ElytraMace)Modules.get().get(ElytraMace.class);
        return mace != null && mace.isActive() && mace.isFlying();
    }

    private boolean impulseApplied() {
        return this.postMotion != null && this.postMotion.changed(this.mc.player, this.mc.player.getDeltaMovement());
    }

    private void serviceUnsteered(boolean flushHeld) {
        boolean rocketDue = (this.hoverMode.get() != ControlFly.HoverMode.FREEZE || !this.noMovementInput())
            && !(Boolean)this.guardedTravel.get()
            && (Boolean)this.autoFirework.get()
            && this.hasAnyFirework()
            && this.fireworkDue()
            && this.fireworkAtHand();
        this.glideSwap.tick((Boolean)this.chestSwap.get() && !this.mc.player.onGround(), rocketDue || flushHeld);
        if (rocketDue && this.glideSwap.isServerGliding()) {
            this.handleFirework(Utils.prepareFirework(this.mc));
        }
    }

    private void handleFirework(int rocket) {
        if (rocket >= 0) {
            ItemStack held = rocket == 40 ? this.mc.player.getOffhandItem() : this.mc.player.getInventory().getItem(rocket);
            Fireworks component = (Fireworks)held.get(DataComponents.FIREWORKS);
            if (!Utils.usePreparedFirework(rocket, this::lightRocket)) {
                this.fireworkRetryTicks = 5;
            } else {
                this.rocketLaunch.begin(this.attachedRocketIds);
                this.nextFireworkDelay = timedFireworkDelay(
                    component, (Boolean)this.durationScaling.get(), (Double)this.fireworkDelay.get(), (Double)this.safetyMargin.get()
                );
                this.lastFireworkNanos = System.nanoTime();
                this.ticksSinceFirework = 0;
            }
        }
    }

    private boolean lightRocket(InteractionHand hand) {
        if (!this.mc.gameMode.useItem(this.mc.player, hand).consumesAction()) {
            return false;
        } else {
            this.mc.getConnection().send(new ServerboundSwingPacket(hand));
            return true;
        }
    }

    static double timedFireworkDelay(Fireworks component, boolean scale, double base, double margin) {
        return scale ? Math.max(0.3, (RocketBoost.earliestDeath(component, 0) - 1) / 20.0 - margin) : base;
    }

    private int windowRemaining() {
        return this.observedWindowRemaining;
    }

    private int pingTicks() {
        return roundTripTicks(this.latencyMs());
    }

    private int latencyMs() {
        PlayerInfo info = this.mc.getConnection() == null ? null : this.mc.getConnection().getPlayerInfo(this.mc.player.getUUID());
        return info != null && info.getLatency() > 0 ? info.getLatency() : 200;
    }

    static int roundTripTicks(int ms) {
        return (int)Math.ceil((ms > 0 ? ms : 200) / 50.0) + 1;
    }

    static int oneWayTicks(int ms) {
        return (int)Math.ceil((ms > 0 ? ms : 200) / 100.0) + 1;
    }

    private int findFireworkHotbar() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (stack.is(Items.FIREWORK_ROCKET)) {
                return i;
            }
        }

        return -1;
    }

    private void handleMovement() {
        Vec3 vec = Vec3.ZERO;
        float yaw = this.mc.player.getYRot();
        boolean jumpHeld = false;
        boolean sneakHeld = false;
        if (!((Freecam)Modules.get().get(Freecam.class)).isActive()) {
            vec = this.movementKeys(yaw);
            jumpHeld = ChestSwapGlide.rawJumpDown();
            sneakHeld = this.mc.options.keyShift.isDown();
        }

        boolean hasFirework = this.fireworkAttached() || (Boolean)this.autoFirework.get() && this.hasAnyFirework();
        boolean horizontal = vec.lengthSqr() >= 1.0E-4;
        if (this.noMovementInput()) {
            this.porpoising = false;
            boolean freeze = this.hoverMode.get() == ControlFly.HoverMode.FREEZE;
            if (!freeze && !hasFirework) {
                this.idleHovering = false;
                this.clearOwnAim();
            } else {
                if (!this.idleHovering) {
                    this.idleHovering = true;
                    double x = this.mc.player.getX();
                    double z = this.mc.player.getZ();
                    this.parkLastX = x;
                    this.parkLastZ = z;
                    this.parkDriftTicks = 0;
                    this.prevActualX = x;
                    this.prevActualZ = z;
                    this.smoothX = x;
                    this.smoothZ = z;
                    this.prevSmoothX = x;
                    this.prevSmoothZ = z;
                }

                if (freeze) {
                    if (this.reparkCooldown > 0) {
                        this.reparkCooldown--;
                    }

                    if (this.frozen) {
                        return;
                    }

                    this.parkBlocked = this.parkBlockedBy();
                    if (this.parkBlocked == null) {
                        if (this.reparkCooldown <= 0 && !(this.mc.player.getDeltaMovement().horizontalDistanceSqr() > 0.25)) {
                            this.frozen = true;
                            this.pinArmTick = TickPacer.clientTick();
                            this.keepaliveTicks = 0;
                            this.rotOnlyRun = 0;
                            this.stepDue = false;
                            this.pendingStep = null;
                            this.clearOwnAim();
                            RotationUtils.getInstance().keepWireFresh();
                        } else {
                            RotationUtils.getInstance().setRotationFullInstant(this, 0, this.antiDriftYaw(), this.hoverServoPitch());
                        }

                        return;
                    }

                    if (!hasFirework) {
                        this.clearOwnAim();
                        return;
                    }
                }

                if (this.mc.options.keyUse.isDown()) {
                    RotationUtils.getInstance().setRotationFullInstant(this, 0, this.mc.player.getYRot(), this.mc.player.getXRot());
                } else {
                    // The pitch sent before is what the server predicts; injecting a
                    // different idle pitch would desync the glide (syncMovement=true).
                    RotationUtils.getInstance().setRotationFullInstant(this, 0, this.antiDriftYaw(), this.hoverServoPitch());
                }
            }
        } else if (!this.frozen || TickPacer.clientTick() > this.lastWirePosTick + 1) {
            boolean wasIdle = this.idleHovering;
            this.idleHovering = false;
            RocketBoost driven = (RocketBoost)Modules.get().get(RocketBoost.class);
            if (driven != null && driven.isActive()) {
                driven.declarePitchFree();
            }

            float[] rot;
            float pitch;
            if (!horizontal) {
                rot = new float[]{yaw, sneakHeld ? 90.0F : -90.0F};
                this.porpoising = false;
                pitch = rot[1];
            } else {
                rot = this.getYawPitch(vec);
                if (sneakHeld) {
                    rot[1] = (Boolean)this.responsiveDescend.get()
                        ? Mth.clamp(this.mc.player.getXRot(), 0.0F, 90.0F)
                        : ((Double)this.downAngle.get()).floatValue();
                } else if (jumpHeld) {
                    rot[1] = -((Double)this.upAngle.get()).floatValue();
                }

                pitch = this.porpoisePitch(rot[0], rot[1]);
            }

            if (!RotationUtils.getInstance().setRotationFullInstant(this, 0, rot[0], pitch)) {
                this.porpoising = false;
            } else {
                if (wasIdle && this.fireworkAttached()) {
                    this.mc.player.setDeltaMovement(Vec3.directionFromRotation(pitch, rot[0]).scale(1.7));
                    RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
                    if (boost != null && boost.isActive()) {
                        boost.clearSuppression();
                    }
                }
            }
        }
    }

    /**
     * The sustained glide held at the pitch the server predicts, from {@code reports/OPEN-32.md}: the aim is the
     * only thing this mode decides, and it is requested through the synchronised form of the rotation, which is
     * the one that survives a glide and the one the flight physics is computed from. The rocket needs no separate
     * alignment: vanilla pushes along the look angle, which is the value that goes on the wire.
     */
    private boolean tickGrimGlide() {
        if (!this.grimCanHold()) {
            this.clearOwnAim();
            this.resetGrim();
            return false;
        }

        RotationUtils aim = RotationUtils.getInstance();
        if (!aim.isOwner(null) && !aim.isOwner(this)) {
            this.controlBlocked = "aim owner";
            return false;
        }

        this.controlBlocked = null;
        this.clearGuarded();
        this.idleHovering = false;
        this.clearPark();
        this.porpoising = false;
        this.porpoiseFlipTicks = this.porpoiseLegTicks = this.windowGraceTicks = 0;
        this.economyHoldRocket = false;
        this.glideSwap.tick(false);
        RocketBoost driven = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (driven != null && driven.isActive()) {
            driven.declarePitchFree();
        }

        if (this.grimSetbackTicks > 0) {
            this.grimSetbackTicks--;
            this.clearOwnAim();
            return true;
        }

        if ((Boolean)this.grimFollowCamera.get()) {
            this.grimLockedYaw = this.mc.player.getYRot();
            this.grimYawArmed = true;
        } else if (!this.grimYawArmed) {
            this.grimLockedYaw = this.mc.player.getYRot();
            this.grimYawArmed = true;
        }

        float yaw = this.grimLockedYaw;
        boolean jumpHeld = ChestSwapGlide.rawJumpDown();
        boolean sneakHeld = this.mc.options.keyShift.isDown();
        boolean moving = this.movementKeys(this.mc.player.getYRot()).lengthSqr() >= 1.0E-4;
        if (jumpHeld && !moving) {
            yaw = Mth.wrapDegrees(yaw + 180.0F);
        }

        float pitch = this.grimServoed((float)this.grimBasePitch(jumpHeld, sneakHeld));
        if ((Double)this.grimJitter.get() > 0.0) {
            yaw += (this.grimJitterNegative ? -1.0F : 1.0F) * (float)(double)this.grimJitter.get();
            this.grimJitterNegative = !this.grimJitterNegative;
        }

        if (!RotationUtils.getInstance().setRotationFull(this, 0, yaw, pitch, (Double)this.grimTurnSpeed.get())) {
            return false;
        }

        this.grimSentPitch = pitch;
        this.grimTickRocket();
        this.grimTickSprintJump();
        return true;
    }

    private boolean grimCanHold() {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (!this.mc.player.isFallFlying()
            || !this.mc.player.isAlive()
            || this.mc.player.isPassenger()
            || this.mc.player.isSpectator()
            || this.diveOwnsFlight()
            || this.bounceOwnsGlide()) {
            return false;
        } else {
            ElytraRecast recast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
            return recast == null || !recast.isActive() || !recast.isRecovering();
        }
    }

    private double grimBasePitch(boolean jumpHeld, boolean sneakHeld) {
        if (sneakHeld) {
            return (Double)this.grimDescendPitch.get();
        } else {
            return jumpHeld ? (Double)this.grimClimbPitch.get() : (Double)this.grimCruisePitch.get();
        }
    }

    /**
     * Steepens the pitch while the player is faster than the target. Between -1 and -10 degrees the terminal
     * horizontal speed falls from 1.23 to 0.50 blocks per tick (prediction table of {@code reports/OPEN-32.md}),
     * so 12.5 degrees per block per tick. Suspended while a rocket burns: a burning rocket sets the speed.
     */
    private float grimServoed(float pitch) {
        if (!(Boolean)this.grimSpeedServo.get() || this.grimAttachedRocket() != null) {
            return pitch;
        }

        double speed = this.grimHorizontalSpeed();
        double target = (Double)this.grimTargetSpeed.get();
        if (speed <= target) {
            return pitch;
        }

        return (float)Mth.clamp(pitch - (speed - target) * GRIM_SERVO_SLOPE, GRIM_SERVO_FLOOR, pitch);
    }

    private double grimHorizontalSpeed() {
        Vec3 velocity = this.mc.player.getDeltaMovement();
        return Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
    }

    private void grimTickRocket() {
        if (this.grimRocketCooldown > 0) {
            this.grimRocketCooldown--;
            return;
        }

        if (!(Boolean)this.grimAutoRocket.get()
            || this.rocketLaunch.pending()
            || this.mc.player.isUsingItem()
            || this.grimRocketRemaining() > (Integer)this.grimRocketLead.get()) {
            return;
        }

        this.grimRocketCooldown = 1;
        this.handleFirework(Utils.prepareFirework(this.mc));
    }

    private int grimRocketRemaining() {
        FireworkRocketEntity attached = this.grimAttachedRocket();
        return attached == null ? 0 : RocketBoost.earliestDeath(attached);
    }

    private FireworkRocketEntity grimAttachedRocket() {
        if (this.mc.player == null || this.mc.level == null) {
            return null;
        }

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity rocket
                && rocket.isAlive()
                && ((FireworkRocketEntityAccessor)rocket).getAttachedToEntity() == this.mc.player) {
                return rocket;
            }
        }

        return null;
    }

    /**
     * A ground tick while gliding is the only moment the sprint-jump impulse exists. Grim only patches it when
     * {@code exploit.allow-sprint-jumping-when-using-elytra} is false; with the default the impulse stays and the
     * 0.99 glide friction carries it.
     */
    private void grimTickSprintJump() {
        if ((Boolean)this.grimSprintJump.get()
            && !this.grimJumpForced
            && InputJumpOverride.get() == null
            && this.mc.player.onGround()) {
            InputJumpOverride.set(Boolean.TRUE);
            this.grimJumpForced = true;
        }
    }

    /**
     * The elytra-start variant, kept apart from the flight because the server risk is not the same one: a glide
     * started without an elytra is only unchecked because Grim ships {@code experimental-checks: false}, and
     * whether the server itself refuses the start is outside this client's control. The send is throttled above
     * the ElytraFrequency window and never issued while an elytra is worn, so it cannot double a vanilla start.
     */
    private void grimTickStartGlide() {
        if (!(Boolean)this.grimGlide.get()
            || !(Boolean)this.grimStartWithoutElytra.get()
            || this.mc.player.isFallFlying()
            || this.mc.player.onGround()
            || this.mc.player.isInWater()
            || this.mc.player.isPassenger()
            || this.mc.player.getInventory().getItem(38).is(Items.ELYTRA)) {
            this.grimAirborneTicks = 0;
            this.grimStartCooldown = 0;
            return;
        }

        if (this.grimStartCooldown > 0) {
            this.grimStartCooldown--;
            return;
        }

        if (++this.grimAirborneTicks < 2 || this.mc.getConnection() == null) {
            return;
        }

        this.grimStartCooldown = (Integer)this.grimStartInterval.get();
        this.mc.getConnection().send(
            new ServerboundPlayerCommandPacket(this.mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
        );
    }
    // Yaw that opposes the current horizontal drift, so the glide's own 10%-per-tick
    // convergence pulls the player to a stop. Steering is fully predicted by the
    // server (it sees the look we send), unlike writing the velocity, which Grim
    // only accepts while a firework is boosting. Falls back to the player's yaw
    // when the drift is negligible.
    // Altitude servo for the idle hover: the plain hover pitch is open-loop, so
    // with a rocket attached the player kept climbing and without one kept
    // sinking. Pitch is nudged against the measured vertical velocity (clamped
    // around hover-pitch), which the server predicts from the look we send, so
    // nothing is desynced.
    private float hoverServoPitch() {
        double base = (Double)this.hoverPitch.get();
        double vy = this.mc.player.getDeltaMovement().y;
        return (float)Math.max(
            base - HOVER_PITCH_LIMIT, Math.min(base + HOVER_PITCH_LIMIT, base + HOVER_VY_GAIN * vy)
        );
    }

    private float antiDriftYaw() {
        Vec3 velocity = this.mc.player.getDeltaMovement();
        double horizontal = velocity.horizontalDistance();
        if (horizontal <= 0.05) {
            return this.mc.player.getYRot();
        } else {
            return (float)Math.toDegrees(Math.atan2(velocity.x, -velocity.z));
        }
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if ((Boolean)this.antiWaste.get()
            && this.isActive()
            && this.mc.player != null
            && this.mc.player.isFallFlying()
            && this.mc.player.getItemInHand(event.hand).is(Items.FIREWORK_ROCKET)) {
            event.cancel();
            this.lightRocket(event.hand);
        }
    }

    @EventHandler
    private void onPlaySound(PlaySoundEvent event) {
        if ((Boolean)this.muteElytraSound.get() && this.isActive() && this.glideSwap.isEngaged() && event.sound != null) {
            String key = event.sound.getIdentifier().toString();
            if (key.contains("item.armor.equip") || key.contains("item.elytra.flying")) {
                event.cancel();
            }
        }
    }

    // Takeoff must look like the vanilla double jump to the anticheat: one tick with
    // jump released, then one tick with jump pressed. Vanilla's LocalPlayer.aiStep
    // then calls tryToStartFallFlying() and sends the single START_FALL_FLYING packet,
    // so Grim's ElytraInput check and input-sync prediction stay happy. Sending the
    // packet ourselves while jump is held is flagged as "no release".
    private void tickTakeoffJump() {
        switch (this.takeoffPhase) {
            case 1:
                InputJumpOverride.set(Boolean.FALSE);
                this.takeoffPhase = 2;
                break;
            case 2:
                InputJumpOverride.set(Boolean.TRUE);
                this.takeoffPhase = 3;
                break;
            case 3:
                InputJumpOverride.set(Boolean.FALSE);
                this.takeoffPhase = 0;
                break;
            default:
                InputJumpOverride.clear();
        }
    }

    private void tryAutoTakeoff() {
        if (this.mc.player == null) {
            return;
        }

        boolean liquid = this.mc.player.isInWater() || this.mc.player.isInLava();
        boolean wasLiquid = this.lastTickLiquid;
        this.lastTickLiquid = liquid;
        if (!(Boolean)this.autoTakeoff.get()
            || this.mc.getConnection() == null
            || this.takeoffPhase != 0
            || liquid
            || wasLiquid
            || this.mc.player.onGround()
            || this.mc.player.isPassenger()
            || this.mc.player.hasEffect(MobEffects.LEVITATION)
            || this.mc.player.onClimbable()
            || this.mc.player.isSpectator()
            || !this.usableElytra()
            || this.hasCollisionBelow()
            || !ChestSwapGlide.rawJumpDown()) {
            this.takeoffTicks = 0;
            return;
        }

        if (++this.takeoffTicks >= 2) {
            this.takeoffTicks = 0;
            this.takeoffPhase = 1;
        }
    }

    private boolean usableElytra() {
        ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.is(Items.ELYTRA) && (!chest.isDamageableItem() || chest.getDamageValue() < chest.getMaxDamage() - 1);
    }

    private boolean hasCollisionBelow() {
        return !this.mc.level.noBlockCollision(this.mc.player, this.mc.player.getBoundingBox().expandTowards(0.0, -0.1, 0.0));
    }

    private void tickFallChestplate() {
        if ((Boolean)this.fallChestplate.get()
            && this.mc.player != null
            && this.mc.level != null
            && this.fallChestCooldown <= 0
            && !this.glideSwap.isEngaged()
            && !ChestSwapGlide.ownsChestSlot()
            && ChestSwapReconciler.get().ready()) {
            ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (chest.is(Items.ELYTRA)) {
                this.fallChestActive = false;
                boolean falling = this.mc.options.keyShift.isDown() && !this.mc.player.onGround() && this.mc.player.getDeltaMovement().y < 0.0;
                if (falling && this.nearPlayerThreat()) {
                    InteractionHand hand = this.swapHandHolding(true);
                    if (hand != null) {
                        ChestSwapReconciler.get().swap(hand, message -> this.warning(message, new Object[0]));
                        this.fallChestActive = true;
                        this.fallChestCooldown = 10;
                    }
                }
            } else if (this.fallChestActive && (this.mc.player.onGround() || !this.nearPlayerThreat())) {
                InteractionHand hand = this.swapHandHolding(false);
                if (hand != null) {
                    ChestSwapReconciler.get().swap(hand, message -> this.warning(message, new Object[0]));
                    this.fallChestActive = false;
                    this.fallChestCooldown = 10;
                }
            }
        }
    }

    private InteractionHand swapHandHolding(boolean chestplate) {
        for (InteractionHand hand : new InteractionHand[]{InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND}) {
            ItemStack stack = this.mc.player.getItemInHand(hand);
            boolean match = chestplate
                ? !stack.isEmpty() && !stack.is(Items.ELYTRA) && ChestSwapReconciler.canEquip(stack)
                : stack.is(Items.ELYTRA);
            if (match && ChestSwapReconciler.canSwap(hand)) {
                return hand;
            }
        }

        return null;
    }

    private boolean nearPlayerThreat() {
        for (AbstractClientPlayer other : this.mc.level.players()) {
            if (other == this.mc.player || Friends.get().isFriend(other)) {
                continue;
            }

            if (other.getY() > this.mc.player.getY() + 0.1) {
                continue;
            }

            if (Math.hypot(other.getX() - this.mc.player.getX(), other.getZ() - this.mc.player.getZ()) <= 5.0
                && Math.abs(other.getY() - this.mc.player.getY()) <= 15.0) {
                return true;
            }
        }

        return false;
    }

    private float porpoisePitch(float yaw, float keyPitch) {
        RocketBoost boost = this.activeBoost();
        if ((Boolean)this.guardedTravel.get()) {
            if (boost != null && boost.guardedFlight()) {
                return this.guardedPitch(boost, yaw, keyPitch);
            }

            this.guardedStatus = "enable guarded-flight";
            if (!this.guardedFlightWarned) {
                this.guardedFlightWarned = true;
                this.warning("guarded-travel needs RocketBoost on with guarded-flight; flying the normal swing until it is.", new Object[0]);
            }
        }

        if (this.guardedSwing) {
            this.guardedSwing = false;
            this.porpoising = false;
        }

        if ((Boolean)this.porpoise.get() && boost != null) {
            boolean climbRockets = this.rocketEconomy.get() == ControlFly.Economy.CLIMB_ONLY;
            if (boost.hasWindow()) {
                this.windowGraceTicks = 10;
            } else if (this.windowGraceTicks > 0) {
                this.windowGraceTicks--;
            } else if (!climbRockets || !this.hasAnyFirework()) {
                this.porpoising = false;
                return keyPitch;
            }

            double y = this.mc.player.getY();
            boolean measured = (Boolean)this.fillCorridor.get();
            if (!this.porpoising) {
                this.porpoising = true;
                this.porpoiseTarget = y;
                this.porpoiseDescending = true;
                this.porpoiseFlipTicks = 0;
                this.porpoiseLegTicks = 0;
                this.porpoiseLastPos = null;
                this.corridorMeasureTicks = 0;
            }

            if (this.porpoiseFlipTicks > 0) {
                this.porpoiseFlipTicks--;
            }

            this.economyHoldRocket = false;
            Vec3 pos = this.mc.player.position();
            boolean sampled = this.porpoiseLastPos != null;
            Vec3 start = sampled ? pos.subtract(this.porpoiseLastPos) : this.mc.player.getDeltaMovement();
            this.porpoiseLastPos = pos;
            boolean manualUp = ChestSwapGlide.rawJumpDown();
            boolean manualDown = this.mc.options.keyShift.isDown();
            if (!manualUp && !manualDown) {
                double gravity = this.mc.player.getAttributeValue(Attributes.GRAVITY);
                if (Double.isFinite(gravity)
                    && !(gravity < 0.0)
                    && !this.mc.player.onClimbable()
                    && !this.mc.player.hasEffect(MobEffects.LEVITATION)
                    && !this.mc.player.noPhysics) {
                    double height = ((Integer)this.porpoiseHeight.get()).intValue();
                    if (measured) {
                        if (this.corridorMeasureTicks-- <= 0) {
                            this.corridorMeasureTicks = 10;
                            this.corridorFloor = y - this.clearance(false);
                            this.corridorCeiling = y + this.clearance(true);
                        }

                        height = corridorSwing(
                            this.corridorCeiling - this.corridorFloor, (Double)this.corridorMargin.get(), ((Integer)this.porpoiseHeight.get()).intValue()
                        );
                        this.porpoiseTarget = (this.corridorFloor + this.corridorCeiling) / 2.0;
                        this.porpoiseSwing = height;
                        if (height <= 0.0) {
                            this.porpoiseLegTicks = 0;
                            return keyPitch;
                        }
                    }

                    double half = height / 2.0;
                    boolean slowFalling = this.mc.player.hasEffect(MobEffects.SLOW_FALLING);
                    PorpoiseSolver.Legs legs = climbRockets
                        ? this.economyLegs(height)
                        : PorpoiseSolver.solve(
                            height,
                            yaw,
                            boost.alignmentDegrees(),
                            boost.pitchAlignmentDegrees(),
                            boost.windowThreshold(),
                            RocketBoost.antiTickSkipping(),
                            (Boolean)this.asymmetricLegs.get(),
                            (Boolean)this.pumpLegs.get(),
                            gravity,
                            slowFalling
                        );
                    if (this.porpoiseFlipTicks == 0) {
                        float wanted = legs.pitch(this.porpoiseDescending, this.porpoiseLegTicks, y - this.porpoiseTarget, half);
                        double bound = flipBound(measured, sampled, y, () -> this.predictedRise(boost, start, yaw, wanted, gravity, slowFalling));
                        if (crossesBound(this.porpoiseDescending, bound, this.porpoiseTarget, half)) {
                            this.porpoiseDescending = !this.porpoiseDescending;
                            this.porpoiseLegTicks = 0;
                            this.corridorMeasureTicks = 0;
                        }
                    }

                    if (this.porpoiseFlipTicks == 0 && this.legObstructed(yaw, this.porpoiseDescending, y, half, legs)) {
                        if (this.legObstructed(yaw, !this.porpoiseDescending, y, half, legs)
                            || legPastEnd(!this.porpoiseDescending, y, this.porpoiseTarget, half)) {
                            this.porpoiseTarget = y;
                            this.porpoiseLegTicks = 0;
                            return keyPitch;
                        }

                        this.porpoiseDescending = !this.porpoiseDescending;
                        this.porpoiseLegTicks = 0;
                        this.porpoiseFlipTicks = 10;
                    }

                    this.economyHoldRocket = climbRockets
                        && this.porpoiseDescending
                        && ticksToFloor(y - (this.porpoiseTarget - half), start.y) > this.pingTicks();
                    float pitch = legs.pitch(this.porpoiseDescending, this.porpoiseLegTicks, y - this.porpoiseTarget, half);
                    this.porpoiseLegTicks++;
                    return pitch;
                } else {
                    this.porpoising = false;
                    return keyPitch;
                }
            } else {
                this.porpoiseDescending = manualDown;
                this.porpoiseTarget = y;
                this.porpoiseLegTicks = 0;
                this.corridorMeasureTicks = 0;
                return manualDown ? ((Double)this.downAngle.get()).floatValue() : -((Double)this.upAngle.get()).floatValue();
            }
        } else {
            this.porpoising = false;
            return keyPitch;
        }
    }

    private float guardedPitch(RocketBoost boost, float yaw, float keyPitch) {
        this.guardedDecided = true;
        this.economyHoldRocket = false;
        if (!this.guardedSwing) {
            this.guardedSwing = true;
            this.porpoising = false;
        }

        if (this.guardedVelocity != null && !(this.guardedVelocity.length() > 40.0)) {
            double gravity = this.mc.player.getAttributeValue(Attributes.GRAVITY);
            if (Double.isFinite(gravity)
                && !(gravity < 0.0)
                && !this.mc.player.isInWater()
                && !this.mc.player.isInLava()
                && !this.mc.player.onClimbable()
                && !this.mc.player.hasEffect(MobEffects.LEVITATION)
                && !this.mc.player.noPhysics) {
                double y = this.mc.player.getY();
                double half = ((Integer)this.porpoiseHeight.get()).intValue() / 2.0;
                boolean manual = ChestSwapGlide.rawJumpDown() || this.mc.options.keyShift.isDown();
                if (!this.porpoising || manual) {
                    this.porpoiseTarget = y;
                    this.porpoiseLegTicks = 0;
                    this.porpoiseDescending = true;
                    this.porpoising = true;
                }

                if (this.porpoiseDescending && y <= this.porpoiseTarget - half || !this.porpoiseDescending && y >= this.porpoiseTarget + half) {
                    this.porpoiseDescending = !this.porpoiseDescending;
                    this.porpoiseLegTicks = 0;
                }

                TravelForecast.Model model = new TravelForecast.Model(
                    gravity,
                    this.mc.player.hasEffect(MobEffects.SLOW_FALLING),
                    boost.windowThreshold(),
                    RocketBoost.antiTickSkipping(),
                    boost.alignmentDegrees(),
                    boost.pitchAlignmentDegrees(),
                    boost.speedCap()
                );
                RotationUtils rotation = RotationUtils.getInstance();
                Vec3 lastLook = Vec3.directionFromRotation(rotation.getServerPitch(), rotation.getServerYaw());
                boolean powered = boost.observedWindow();
                boolean possible = powered || this.rocketLaunch.pending() || (Boolean)this.autoFirework.get() && this.hasAnyFirework();
                float[] best = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                int chosen = -1;
                PorpoiseSolver.Legs legs = powered && this.porpoise.get() && !manual
                    ? PorpoiseSolver.solve(
                        ((Integer)this.porpoiseHeight.get()).intValue(),
                        yaw,
                        boost.alignmentDegrees(),
                        boost.pitchAlignmentDegrees(),
                        boost.windowThreshold(),
                        RocketBoost.antiTickSkipping(),
                        (Boolean)this.asymmetricLegs.get(),
                        (Boolean)this.pumpLegs.get(),
                        gravity,
                        model.slowFalling()
                    )
                    : null;

                for (int candidate = 0; candidate < (manual ? 1 : 6); candidate++) {
                    float[] pitches;
                    if (candidate < 2 && legs != null) {
                        boolean descending = candidate == 0 ? this.porpoiseDescending : !this.porpoiseDescending;
                        pitches = PorpoiseSolver.preview(
                            legs,
                            descending,
                            candidate == 0 ? this.porpoiseLegTicks : 0,
                            y - this.porpoiseTarget,
                            half,
                            this.guardedVelocity,
                            lastLook,
                            yaw,
                            model
                        );
                    } else {
                        pitches = TravelForecast.held(manual ? keyPitch : new float[]{0.0F, -10.0F, -30.0F, 0.0F, 10.0F, 30.0F}[candidate]);
                    }

                    double score = TravelForecast.score(
                        this.guardedVelocity,
                        lastLook,
                        yaw,
                        pitches,
                        model,
                        possible,
                        Math.min(0.0, this.porpoiseTarget - half - 4.0 - y),
                        Math.max(0.0, this.porpoiseTarget + half + 4.0 - y),
                        (offset, step) -> FlightPathClearance.isClear(this.mc.player, this.mc.level, offset, step)
                    );
                    if (score > bestScore) {
                        bestScore = score;
                        best = pitches;
                        chosen = candidate;
                    }
                }

                if (best == null) {
                    this.guardedStatus = "no clear preview: manual";
                    boost.suppress();
                    return keyPitch;
                } else {
                    this.guardedRocketAllowed = true;
                    this.guardedStatus = powered ? "guarded cruise" : (possible ? "waiting for power" : "fuel-out glide");
                    if (legs != null && chosen < 2) {
                        if (chosen == 1) {
                            this.porpoiseDescending = !this.porpoiseDescending;
                            this.porpoiseLegTicks = 0;
                        }

                        this.porpoiseLegTicks++;
                    } else {
                        this.porpoiseLegTicks = 0;
                    }

                    return best[0];
                }
            } else {
                this.guardedStatus = "unsupported movement";
                this.porpoising = false;
                return keyPitch;
            }
        } else {
            this.guardedStatus = "calibrating";
            this.porpoising = false;
            return keyPitch;
        }
    }

    private double clearance(boolean up) {
        double lo = 0.0;
        double hi = 128.0;
        if (FlightPathClearance.isClear(this.mc.player, this.mc.level, new Vec3(0.0, up ? hi : -hi, 0.0))) {
            return hi;
        } else {
            for (int step = 0; step < 7; step++) {
                double mid = (lo + hi) / 2.0;
                if (FlightPathClearance.isClear(this.mc.player, this.mc.level, new Vec3(0.0, up ? mid : -mid, 0.0))) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }

            return lo;
        }
    }

    static double corridorSwing(double band, double margin, double cap) {
        double room = Math.min(cap, band - 2.0 * margin);
        return !(room >= 8.0) ? 0.0 : Math.floor(room / 8.0) * 8.0;
    }

    private boolean guardedControls() {
        RocketBoost boost = this.activeBoost();
        return (Boolean)this.guardedTravel.get() && boost != null && boost.guardedFlight();
    }

    static double flipBound(boolean measured, boolean sampled, double y, DoubleSupplier rise) {
        return measured && sampled ? y + rise.getAsDouble() : y;
    }

    static boolean crossesBound(boolean descending, double y, double centre, double half) {
        return descending ? y <= centre - half : y >= centre + half;
    }

    static int ticksToFloor(double drop, double vy) {
        if (drop <= 0.0) {
            return 0;
        } else {
            return vy >= -0.001 ? Integer.MAX_VALUE : (int)Math.ceil(drop / -vy);
        }
    }

    private double predictedRise(RocketBoost boost, Vec3 start, float yaw, float pitch, double gravity, boolean slowFalling) {
        RotationUtils rotations = RotationUtils.getInstance();
        Vec3 lastLook = Vec3.directionFromRotation(rotations.getServerPitch(), rotations.getServerYaw());
        double g = slowFalling && start.y <= 0.0 ? Math.min(gravity, 0.01) : gravity;
        boolean aligned = boost.guardedFlight();
        return lookaheadRise(
            start,
            Vec3.directionFromRotation(pitch, yaw),
            lastLook,
            pitch,
            g,
            aligned ? boost.observedWindow() : boost.hasWindow(),
            aligned,
            boost.windowThreshold(),
            RocketBoost.antiTickSkipping(),
            boost.alignmentDegrees(),
            boost.pitchAlignmentDegrees(),
            boost.speedCap()
        );
    }

    static double lookaheadRise(
        Vec3 start,
        Vec3 look,
        Vec3 lastLook,
        float pitch,
        double gravity,
        boolean windowOpen,
        boolean aligned,
        double threshold,
        double anti,
        double yawAlign,
        double pitchAlign,
        double cap
    ) {
        if (!windowOpen) {
            return RideWindow.predictGliding(start, look, pitch, gravity).y;
        } else {
            Vec3 vanilla = RideWindow.vanillaGlide(start, look, pitch, gravity);
            Vec3 ride = aligned
                ? RideWindow.rideAligned(start, look, lastLook, pitch, gravity, Math.min(threshold, 1.7), anti, yawAlign, pitchAlign, cap)
                : RideWindow.ride(start, look, lastLook, pitch, gravity, threshold, anti, yawAlign, pitchAlign, cap);
            return ride != null && !(ride.dot(look) <= vanilla.dot(look)) ? ride.y : vanilla.y;
        }
    }

    private PorpoiseSolver.Legs economyLegs(double height) {
        if (this.economyLegs == null || this.economyLegs.diveGround() != height * 6.0) {
            this.economyLegs = new PorpoiseSolver.Legs(79.0F, new float[]{35.0F}, 68.0F, 60.0F, 60.0F, 1.0F, 0.0, height * 6.0, height * 3.0, true);
        }

        return this.economyLegs;
    }

    private static double legEnd(boolean descending, double target, double half) {
        return descending ? target - half - 3.0 : target + half + 3.0;
    }

    static boolean legPastEnd(boolean descending, double y, double target, double half) {
        double rise = legEnd(descending, target, half) - y;
        return descending ? rise >= 0.0 : rise <= 0.0;
    }

    private boolean legObstructed(float yaw, boolean descending, double y, double half, PorpoiseSolver.Legs legs) {
        if (legPastEnd(descending, y, this.porpoiseTarget, half)) {
            return false;
        } else {
            double rise = legEnd(descending, this.porpoiseTarget, half) - y;
            double ground = Math.abs(rise) / (2.0 * half) * legs.ground(descending);
            ground = Mth.clamp(ground, 12.0, 128.0);
            Vec3 eye = this.mc.player.getEyePosition();
            Vec3 along = Vec3.directionFromRotation(0.0F, yaw).scale(ground);
            Vec3 end3 = eye.add(along.x, rise, along.z);
            return this.mc.level.clip(new ClipContext(eye, end3, Block.COLLIDER, Fluid.NONE, this.mc.player)).getType()
                != Type.MISS;
        }
    }

    private boolean hasFireworkInInventory() {
        for (int i = 9; i < 36; i++) {
            if (Replenish.flightRocket(this.mc.player.getInventory().getItem(i))) {
                return true;
            }
        }

        return false;
    }

    private boolean hasAnyFirework() {
        return this.mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET) || this.findFireworkHotbar() != -1 || this.hasFireworkInInventory();
    }

    private Vec3 movementKeys(float yaw) {
        Vec3 vec = Vec3.ZERO;
        if (this.mc.options.keyUp.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw));
        }

        if (this.mc.options.keyDown.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw + 180.0F));
        }

        if (this.mc.options.keyLeft.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw - 90.0F));
        }

        if (this.mc.options.keyRight.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw + 90.0F));
        }

        return vec;
    }

    private boolean noMovementInput() {
        return ((Freecam)Modules.get().get(Freecam.class)).isActive()
            || this.movementKeys(this.mc.player.getYRot()).lengthSqr() < 1.0E-4
                && !ChestSwapGlide.rawJumpDown()
                && !this.mc.options.keyShift.isDown();
    }

    private float[] getYawPitch(Vec3 vec) {
        if (vec.lengthSqr() < 1.0E-8) {
            return new float[]{this.mc.player.getYRot(), this.mc.player.getXRot()};
        } else {
            vec = vec.normalize();
            float yaw = (float)Math.toDegrees(Math.atan2(-vec.x, vec.z));
            double horizontalLength = Math.sqrt(vec.x * vec.x + vec.z * vec.z);
            float pitch = (float)Math.toDegrees(-Math.atan2(vec.y, horizontalLength));
            pitch = Mth.clamp(pitch, -90.0F, 90.0F);
            return new float[]{yaw, pitch};
        }
    }

    public String getInfoString() {
        if (this.mc.player != null && this.mc.player.isFallFlying()) {
            String state;
            if (this.idleHovering && this.hoverMode.get() == ControlFly.HoverMode.FREEZE) {
                if (this.frozen) {
                    state = Lang.tr("Parked");
                } else {
                    state = this.parkBlocked != null ? Lang.f("Hover: %s", Lang.tr(this.parkBlocked)) : Lang.tr("Braking");
                }
            } else if ((Boolean)this.guardedTravel.get()) {
                state = Lang.f("Flying | %s", Lang.tr(this.guardedControls() ? this.guardedStatus : "enable guarded-flight"));
            } else {
                state = this.porpoising && this.fillCorridor.get() ? Lang.f("Flying | swing %.0f", this.porpoiseSwing) : Lang.tr("Flying");
            }

            return infoLine(Lang.tr(this.controlBlocked), state, this.rocketLaunch.uncertain(), this.glideSwap.isEngaged(), this.glideSwap.bursts());
        } else {
            return null;
        }
    }

    static String infoLine(String blocked, String state, boolean rocketUnconfirmed, boolean swapEngaged, int bursts) {
        String info = blocked != null ? Lang.tr("Paused: ") + blocked : state;
        if (rocketUnconfirmed) {
            info = info + " | " + Lang.tr("rocket unconfirmed");
        }

        if (swapEngaged) {
            info = info + " | " + Lang.tr("swap ") + bursts;
        }

        return info;
    }

    private String flightState() {
        if ((Boolean)this.grimGlide.get() && this.mc.player != null && this.mc.player.isFallFlying()) {
            return String.format("grim glide at pitch %.0f", this.grimSentPitch);
        }
        if (!this.idleHovering || this.hoverMode.get() != ControlFly.HoverMode.FREEZE) {
            return this.idleHovering ? "flip-flop hover" : "flying";
        } else if (this.frozen) {
            return "parked";
        } else {
            return this.parkBlocked != null ? "hover (" + this.parkBlocked + ")" : "braking";
        }
    }

    private String flightContext() {
        if (this.mc.player != null && this.mc.level != null) {
            Vec3 velocity = this.mc.player.getDeltaMovement();
            return String.format(
                "%s at %.0f b/s (%.1f vertical), pitch %.0f, Y %.0f, %s, last rocket %d ticks ago",
                this.flightState(),
                velocity.horizontalDistance() * 20.0,
                velocity.y * 20.0,
                this.mc.player.getXRot(),
                this.mc.player.getY(),
                this.fireworkAttached() ? "a rocket attached" : "no rocket",
                this.ticksSinceFirework
            );
        } else {
            return "no player";
        }
    }

    private void debugLine() {
        if (BepSettings.debug() && ++this.debugTicks >= 40) {
            this.debugTicks = 0;
            Vec3 velocity = this.mc.player.getDeltaMovement();
            this.info(
                "%.1f b/s | %.1f b/s vertical | Y %.0f | pitch %.0f | %s%s | %s, %d catch-up ticks paced",
                new Object[]{
                    velocity.horizontalDistance() * 20.0,
                    velocity.y * 20.0,
                    this.mc.player.getY(),
                    this.mc.player.getXRot(),
                    this.flightState(),
                    this.chestSwap.get() && this.glideSwap.isEngaged() ? " | chest swap " + this.glideSwap.stats() : "",
                    this.glideSwap.telemetry(),
                    TickPacer.takeDeferred()
                }
            );
        }
    }

    public static enum Economy {
        EVERY_WINDOW,
        CLIMB_ONLY;

        private Economy() {
        }
    }

    public static enum FuelOut {
        DISABLE,
        GLIDE;

        private FuelOut() {
        }
    }

    public static enum HoverMode {
        FREEZE,
        FLIP_FLOP;

        private HoverMode() {
        }
    }

    public static enum Refire {
        CONTINUOUS,
        TIMED,
        ON_DEATH;

        private Refire() {
        }
    }
}
