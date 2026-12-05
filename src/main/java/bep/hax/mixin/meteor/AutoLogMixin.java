package bep.hax.mixin.meteor;

import bep.hax.config.BepConfig;
import bep.hax.mixin.accessor.DisconnectS2CPacketAccessor;
import bep.hax.util.AutoLogTrigger;
import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.Utils;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.AutoLog;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import meteordevelopment.orbit.listeners.IListener;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {AutoLog.class},
    remap = false
)
public abstract class AutoLogMixin extends Module {
    @Shadow
    @Final
    private SettingGroup sgGeneral;
    @Shadow
    @Final
    private Setting<Boolean> toggleOff;
    @Shadow
    @Final
    private Setting<Boolean> smartToggle;
    @Unique
    private volatile boolean didLog = false;
    @Unique
    private volatile long requestedDcAt = 0L;
    @Unique
    @Nullable
    private volatile Object bephaxDcNetHandler = null;
    @Unique
    private volatile boolean bephaxKeptSubscribed = false;
    @Unique
    @Nullable
    private volatile Component disconnectReason = null;
    @Unique
    @Nullable
    private Setting<Boolean> forceKick = null;
    @Unique
    @Nullable
    private Setting<Boolean> bephax$waitForKick = null;
    @Unique
    @Nullable
    private SettingGroup bephaxGroup = null;
    @Unique
    @Nullable
    private SettingGroup bephaxTriggerGroup = null;
    @Unique
    @Nullable
    private Setting<Boolean> logOnY = null;
    @Unique
    @Nullable
    private Setting<Double> yLevel = null;
    @Unique
    @Nullable
    private Setting<Boolean> ySmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logArmor = null;
    @Unique
    @Nullable
    private Setting<Boolean> ignoreElytra = null;
    @Unique
    @Nullable
    private Setting<Double> armorPercent = null;
    @Unique
    @Nullable
    private Setting<Boolean> armorSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logElytraCount = null;
    @Unique
    @Nullable
    private Setting<Integer> elytraDurabilityPercent = null;
    @Unique
    @Nullable
    private Setting<Integer> minElytras = null;
    @Unique
    @Nullable
    private Setting<Boolean> elytraSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logPortal = null;
    @Unique
    @Nullable
    private Setting<Integer> portalTicks = null;
    @Unique
    @Nullable
    private Setting<Boolean> portalSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logPosition = null;
    @Unique
    @Nullable
    private Setting<BlockPos> position = null;
    @Unique
    @Nullable
    private Setting<Double> distance = null;
    @Unique
    @Nullable
    private Setting<Boolean> positionSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> serverNotResponding = null;
    @Unique
    @Nullable
    private Setting<Double> serverNotRespondingSecs = null;
    @Unique
    @Nullable
    private Setting<Boolean> reconnectAfterNotResponding = null;
    @Unique
    @Nullable
    private Setting<Double> secondsToReconnect = null;
    @Unique
    @Nullable
    private Setting<Boolean> logFalls = null;
    @Unique
    @Nullable
    private Setting<Integer> fallDistance = null;
    @Unique
    @Nullable
    private Setting<Boolean> fallsSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logCrystals = null;
    @Unique
    @Nullable
    private Setting<Boolean> playerNearCrystal = null;
    @Unique
    @Nullable
    private Setting<Boolean> projectileNearCrystal = null;
    @Unique
    @Nullable
    private Setting<Boolean> crystalIgnoreFriends = null;
    @Unique
    @Nullable
    private Setting<Boolean> crystalsSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logCreepers = null;
    @Unique
    @Nullable
    private Setting<Boolean> creepersSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logPlayers = null;
    @Unique
    @Nullable
    private Setting<Integer> playerDistance = null;
    @Unique
    @Nullable
    private Setting<Boolean> playersIgnoreFriends = null;
    @Unique
    @Nullable
    private Setting<Boolean> playersSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logEntities = null;
    @Unique
    @Nullable
    private Setting<Set<EntityType<?>>> entityTypes = null;
    @Unique
    @Nullable
    private Setting<Double> entityRange = null;
    @Unique
    @Nullable
    private Setting<Boolean> entitiesSmart = null;
    @Unique
    @Nullable
    private Setting<Boolean> logTotems = null;
    @Unique
    @Nullable
    private Setting<Integer> minTotems = null;
    @Unique
    @Nullable
    private Setting<Boolean> totemsSmart = null;
    @Unique
    @Nullable
    private AutoLogTrigger[] bephaxTriggers = null;
    @Unique
    private int currPortalTicks = 0;
    @Unique
    private static final double BEPHAX_MAX_CRYSTAL_RANGE = 12.0;
    @Unique
    private static final double BEPHAX_CRYSTAL_TRIGGER_RANGE = 6.0;
    @Unique
    private static final double BEPHAX_CREEPER_RANGE = 5.0;
    @Unique
    private static final long BEPHAX_KICK_GRACE_MS = 1500L;
    @Unique
    private static final int BEPHAX_ARM_TICKS = 30;
    @Unique
    private int bephaxArmTicks = 0;
    @Unique
    private boolean bephaxHealthSynced = false;
    @Unique
    @Nullable
    private Object bephaxLastPlayer = null;
    @Unique
    @Nullable
    private Creeper bephaxCreeper = null;
    @Unique
    private double bephaxCreeperDist = 0.0;
    @Unique
    @Nullable
    private Player bephaxPlayer = null;
    @Unique
    private double bephaxPlayerDist = 0.0;
    @Unique
    @Nullable
    private EndCrystal bephaxCrystal = null;
    @Unique
    @Nullable
    private Entity bephaxCrystalTriggerer = null;
    @Unique
    private double bephaxCrystalDist = 0.0;
    @Unique
    @Nullable
    private Entity bephaxEntity = null;
    @Unique
    private double bephaxEntityDist = 0.0;
    @Unique
    private double oldDelay;
    @Unique
    private boolean autoReconnectEnabled;
    @Unique
    private boolean waitingForReconnection = false;
    @Unique
    @Nullable
    private IListener bephax$reconnectRestore = null;

    public AutoLogMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    public void toggle() {
        if (!this.isActive()) {
            this.bephaxRearmAll();
        }

        super.toggle();
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("TAIL")}
    )
    private void bephax$onActivate(CallbackInfo ci) {
        if (this.bephaxKeptSubscribed) {
            this.bephaxKeptSubscribed = false;
            MeteorClient.EVENT_BUS.unsubscribe(this);
        }

        this.currPortalTicks = 0;
        this.bephaxArmTicks = 30;
        this.bephaxHealthSynced = false;
        this.bephaxLastPlayer = this.mc.player;
        this.didLog = false;
        this.disconnectReason = null;
        this.requestedDcAt = 0L;
        this.bephaxDcNetHandler = null;
        this.bephaxClearSweep();
        this.bephax$restoreReconnect();
    }

    @Unique
    private void bephax$restoreReconnect() {
        if (this.bephax$reconnectRestore != null) {
            MeteorClient.EVENT_BUS.unsubscribe(this.bephax$reconnectRestore);
            this.bephax$reconnectRestore = null;
        }

        if (this.waitingForReconnection) {
            this.waitingForReconnection = false;
            AutoReconnect autoReconnect = (AutoReconnect)Modules.get().get(AutoReconnect.class);
            if (autoReconnect != null) {
                Setting<Double> delay = (Setting<Double>)autoReconnect.settings.get("delay");
                if (delay != null) {
                    delay.set(this.oldDelay);
                }

                if (!this.autoReconnectEnabled && autoReconnect.isActive()) {
                    autoReconnect.toggle();
                }
            }
        }
    }

    public void onDeactivate() {
        if (this.didLog && ((Boolean)this.toggleOff.get() || (Boolean)this.smartToggle.get()) && !this.bephaxKeptSubscribed) {
            this.bephaxKeptSubscribed = true;
            MeteorClient.EVENT_BUS.subscribe(this);
        }
    }

    @Inject(
        method = {"<init>"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/systems/modules/combat/AutoLog;entities:Lmeteordevelopment/meteorclient/settings/Setting;"
        )}
    )
    private void addIllegalDisconnectSetting(CallbackInfo ci) {
        this.forceKick = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("illegal-disconnect")).description("Use the configured Illegal Disconnect method."))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$waitForKick = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("wait-for-kick"))
                                .description(
                                    "Stay connected until the server kicks you instead of disconnecting yourself. Leaves you in the world up to 1.5 seconds longer while already in danger."
                                ))
                            .defaultValue(false))
                        .visible(() -> this.forceKick != null && (Boolean)this.forceKick.get()))
                    .build()
            );
        this.bephaxGroup = this.settings.createGroup("BepHax Extended");
        this.logOnY = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-on-y")).description("Logs out if you are below a certain Y level.")).defaultValue(false))
                    .build()
            );
        this.yLevel = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("y-level"))
                            .description("Auto log out if below this Y level."))
                        .defaultValue(50.0)
                        .min(-128.0)
                        .sliderRange(-128.0, 320.0)
                        .visible(this.logOnY::get))
                    .build()
            );
        this.ySmart = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("y-smart"))
                                .description("Stop re-triggering on Y level until you climb back above it."))
                            .defaultValue(true))
                        .visible(this.logOnY::get))
                    .build()
            );
        this.logArmor = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-armor")).description("Logs out if you have low armor durability.")).defaultValue(false))
                    .build()
            );
        this.ignoreElytra = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("ignore-elytra")).description("Ignores the elytra when checking for armor."))
                            .defaultValue(false))
                        .visible(this.logArmor::get))
                    .build()
            );
        this.armorPercent = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("armor-percent"))
                            .description("Auto log out if armor durability is below this percent."))
                        .defaultValue(5.0)
                        .min(0.0)
                        .sliderRange(0.0, 100.0)
                        .visible(this.logArmor::get))
                    .build()
            );
        this.armorSmart = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("armor-smart"))
                                .description("Stop re-triggering on armor until durability climbs back above the minimum."))
                            .defaultValue(true))
                        .visible(this.logArmor::get))
                    .build()
            );
        this.logElytraCount = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-elytra-count"))
                            .description("Logs out if you are carrying fewer usable elytras than your minimum."))
                        .defaultValue(false))
                    .build()
            );
        this.elytraDurabilityPercent = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("elytra-durability-%"))
                                .description("An elytra only counts if this much durability is left."))
                            .defaultValue(10))
                        .min(0)
                        .sliderRange(0, 100)
                        .visible(this.logElytraCount::get))
                    .build()
            );
        this.minElytras = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("min-elytras"))
                                .description("Auto log out below this many usable elytras."))
                            .defaultValue(1))
                        .min(0)
                        .sliderMax(10)
                        .visible(this.logElytraCount::get))
                    .build()
            );
        this.elytraSmart = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("elytra-smart"))
                                .description("Stop re-triggering on elytras until you are back above the minimum."))
                            .defaultValue(true))
                        .visible(this.logElytraCount::get))
                    .build()
            );
        this.logPortal = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-on-portal")).description("Logs out if you are in a portal for too long."))
                        .defaultValue(false))
                    .build()
            );
        this.portalTicks = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("portal-ticks"))
                                .description("The amount of ticks in a portal before you log out (80 ticks to go through a portal)."))
                            .defaultValue(30))
                        .min(1)
                        .sliderMax(70)
                        .visible(this.logPortal::get))
                    .build()
            );
        this.portalSmart = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("portal-smart"))
                                .description("Stop re-triggering on portals until you leave the portal."))
                            .defaultValue(true))
                        .visible(this.logPortal::get))
                    .build()
            );
        this.logPosition = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-position"))
                            .description("Logs out if you are within x blocks of this position. Y position is not included."))
                        .defaultValue(false))
                    .build()
            );
        this.position = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                    .name("position"))
                                .description("The position to log out at. Y position is ignored."))
                            .defaultValue(new BlockPos(0, 0, 0)))
                        .visible(this.logPosition::get))
                    .build()
            );
        this.distance = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("distance"))
                            .description("The distance from the position to log out at."))
                        .defaultValue(100.0)
                        .sliderRange(0.0, 1000.0)
                        .visible(this.logPosition::get))
                    .build()
            );
        this.positionSmart = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("position-smart"))
                                .description("Stop re-triggering on the position until you leave its radius."))
                            .defaultValue(true))
                        .visible(this.logPosition::get))
                    .build()
            );
        this.serverNotResponding = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("server-not-responding")).description("Logs out if the server is not responding."))
                        .defaultValue(false))
                    .build()
            );
        this.serverNotRespondingSecs = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("not-responding-seconds"))
                            .description("The amount of seconds the server is not responding before you log out."))
                        .defaultValue(10.0)
                        .min(1.0)
                        .sliderMax(60.0)
                        .visible(this.serverNotResponding::get))
                    .build()
            );
        this.reconnectAfterNotResponding = this.bephaxGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("reconnect-after-not-responding"))
                                .description("Reconnects after the server is not responding."))
                            .defaultValue(false))
                        .visible(this.serverNotResponding::get))
                    .build()
            );
        this.secondsToReconnect = this.bephaxGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("reconnect-delay"))
                            .description("Seconds to wait before reconnecting. Temporarily overrides Meteor's AutoReconnect delay."))
                        .defaultValue(60.0)
                        .min(10.0)
                        .sliderMax(300.0)
                        .visible(() -> (Boolean)this.reconnectAfterNotResponding.get() && (Boolean)this.serverNotResponding.get()))
                    .build()
            );
        this.bephaxTriggerGroup = this.settings.createGroup("BepHax Triggers");
        this.logFalls = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-falls")).description("Logs out mid-fall when the landing would kill you."))
                        .defaultValue(false))
                    .build()
            );
        this.fallDistance = this.bephaxTriggerGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("fall-distance"))
                                .description("Only consider falls longer than this many blocks."))
                            .defaultValue(10))
                        .min(0)
                        .sliderRange(0, 30)
                        .visible(this.logFalls::get))
                    .build()
            );
        this.fallsSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("falls-smart"))
                                .description("Stop re-triggering on falls until you are back on the ground."))
                            .defaultValue(true))
                        .visible(this.logFalls::get))
                    .build()
            );
        this.logCrystals = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-crystals"))
                            .description("Logs out when an End Crystal that can hurt you is placed nearby."))
                        .defaultValue(false))
                    .build()
            );
        this.playerNearCrystal = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("player-near-crystal"))
                                .description("Only count crystals a player is standing close enough to set off."))
                            .defaultValue(true))
                        .visible(this.logCrystals::get))
                    .build()
            );
        this.projectileNearCrystal = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("projectile-near-crystal"))
                                .description("Only count crystals a projectile is close enough to set off."))
                            .defaultValue(true))
                        .visible(this.logCrystals::get))
                    .build()
            );
        this.crystalIgnoreFriends = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("crystal-ignore-friends"))
                                .description("Do not count friends as someone who would set a crystal off."))
                            .defaultValue(false))
                        .visible(() -> (Boolean)this.logCrystals.get() && (Boolean)this.playerNearCrystal.get()))
                    .build()
            );
        this.crystalsSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("crystals-smart"))
                                .description("Stop re-triggering on crystals until none of them can reach you."))
                            .defaultValue(false))
                        .visible(this.logCrystals::get))
                    .build()
            );
        this.logCreepers = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-creepers")).description("Logs out when a lit creeper is close enough to blow up on you."))
                        .defaultValue(false))
                    .build()
            );
        this.creepersSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("creepers-smart"))
                                .description("Stop re-triggering on creepers until none are lit nearby."))
                            .defaultValue(true))
                        .visible(this.logCreepers::get))
                    .build()
            );
        this.logPlayers = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-players")).description("Logs out when another player comes within range."))
                        .defaultValue(false))
                    .build()
            );
        this.playerDistance = this.bephaxTriggerGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("player-distance"))
                                .description("How close a player has to get."))
                            .defaultValue(64))
                        .min(1)
                        .sliderRange(8, 128)
                        .visible(this.logPlayers::get))
                    .build()
            );
        this.playersIgnoreFriends = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("players-ignore-friends"))
                                .description("Do not log out for players on your friends list."))
                            .defaultValue(false))
                        .visible(this.logPlayers::get))
                    .build()
            );
        this.playersSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("players-smart"))
                                .description("Stop re-triggering on players until none are within range."))
                            .defaultValue(false))
                        .visible(this.logPlayers::get))
                    .build()
            );
        this.logEntities = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-entities")).description("Logs out when one of the selected entities comes within range."))
                        .defaultValue(false))
                    .build()
            );
        this.entityTypes = this.bephaxTriggerGroup
            .add(
                ((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)new meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder()
                                .name("entity-types"))
                            .description("Which entities to watch for."))
                        .defaultValue(new EntityType[]{EntityTypes.TNT_MINECART})
                        .visible(this.logEntities::get))
                    .build()
            );
        this.entityRange = this.bephaxTriggerGroup
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("entity-range"))
                            .description("How close a selected entity has to get."))
                        .defaultValue(10.0)
                        .min(0.0)
                        .sliderRange(0.0, 100.0)
                        .visible(this.logEntities::get))
                    .build()
            );
        this.entitiesSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("entities-smart"))
                                .description("Stop re-triggering on entities until none of them are within range."))
                            .defaultValue(true))
                        .visible(this.logEntities::get))
                    .build()
            );
        this.logTotems = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("log-totems"))
                            .description("Logs out when you are carrying fewer totems than your minimum. Counts what is left, not pops."))
                        .defaultValue(false))
                    .build()
            );
        this.minTotems = this.bephaxTriggerGroup
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("min-totems"))
                                .description("Auto log out below this many totems."))
                            .defaultValue(2))
                        .min(0)
                        .sliderRange(0, 10)
                        .visible(this.logTotems::get))
                    .build()
            );
        this.totemsSmart = this.bephaxTriggerGroup
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("totems-smart"))
                                .description("Stop re-triggering on totems until you are back above the minimum."))
                            .defaultValue(true))
                        .visible(this.logTotems::get))
                    .build()
            );
        this.bephaxBuildTriggers();
    }

    @Unique
    private void bephaxBuildTriggers() {
        this.bephaxTriggers = new AutoLogTrigger[]{
            new AutoLogTrigger(
                "falls",
                this.logFalls::get,
                this.fallsSmart::get,
                () -> {
                    if (this.mc.player == null) {
                        return null;
                    } else if (this.mc.player.fallDistance <= ((Integer)this.fallDistance.get()).intValue()) {
                        return null;
                    } else {
                        float damage = DamageUtils.fallDamage(this.mc.player);
                        return damage < this.mc.player.getHealth() + this.mc.player.getAbsorptionAmount()
                            ? null
                            : Lang.f(
                                "A %s block fall would deal %s damage.", String.format("%.1f", this.mc.player.fallDistance), String.format("%.1f", damage)
                            );
                    }
                },
                () -> this.mc.player != null && this.mc.player.onGround()
            ),
            new AutoLogTrigger(
                "crystals",
                this.logCrystals::get,
                this.crystalsSmart::get,
                () -> {
                    if (this.bephaxCrystal == null) {
                        return null;
                    } else {
                        String dist = String.format("%.1f", this.bephaxCrystalDist);
                        return this.bephaxCrystalTriggerer == null
                            ? Lang.f("An End Crystal was %s blocks away.", dist)
                            : Lang.f(
                                "An End Crystal was %s blocks away and could be set off by %s.", dist, this.bephaxCrystalTriggerer.getName().getString()
                            );
                    }
                }
            ),
            new AutoLogTrigger(
                "creepers",
                this.logCreepers::get,
                this.creepersSmart::get,
                () -> this.bephaxCreeper == null ? null : Lang.f("A lit creeper was %s blocks away.", String.format("%.1f", this.bephaxCreeperDist))
            ),
            new AutoLogTrigger(
                "players",
                this.logPlayers::get,
                this.playersSmart::get,
                () -> this.bephaxPlayer == null
                    ? null
                    : Lang.f("The player %s was %s blocks away.", this.bephaxPlayer.getName().getString(), String.format("%.1f", this.bephaxPlayerDist))
            ),
            new AutoLogTrigger(
                "entities",
                this.logEntities::get,
                this.entitiesSmart::get,
                () -> this.bephaxEntity == null
                    ? null
                    : Lang.f("A %s was %s blocks away.", this.bephaxEntity.getName().getString(), String.format("%.1f", this.bephaxEntityDist))
            ),
            new AutoLogTrigger("totems", this.logTotems::get, this.totemsSmart::get, () -> {
                int totems = this.bephaxCountItem(Items.TOTEM_OF_UNDYING);
                return totems >= this.minTotems.get() ? null : Lang.f("Only %s totem(s) left, below your minimum of %s.", totems, this.minTotems.get());
            }),
            new AutoLogTrigger("armor", this.logArmor::get, this.armorSmart::get, this::bephaxArmorReason),
            new AutoLogTrigger("elytras", this.logElytraCount::get, this.elytraSmart::get, () -> {
                int valid = this.bephaxCountValidElytras();
                return valid >= this.minElytras.get()
                    ? null
                    : Lang.f("You had only %s valid elytra(s), below your minimum of %s.", valid, this.minElytras.get());
            }),
            new AutoLogTrigger(
                "y-level",
                this.logOnY::get,
                this.ySmart::get,
                () -> this.mc.player != null && !(this.mc.player.getY() >= this.yLevel.get())
                    ? Lang.f("Player was at Y=%s, below your limit of Y=%s.", String.format("%.1f", this.mc.player.getY()), this.yLevel.get())
                    : null
            ),
            new AutoLogTrigger("position", this.logPosition::get, this.positionSmart::get, () -> {
                if (this.mc.player == null) {
                    return null;
                } else {
                    double d = this.bephaxHorizontalDistanceToTarget();
                    return d >= this.distance.get() ? null : Lang.f("Player was within %s blocks of the target position.", String.format("%.1f", d));
                }
            }),
            new AutoLogTrigger(
                "portal",
                this.logPortal::get,
                this.portalSmart::get,
                () -> this.currPortalTicks <= this.portalTicks.get() ? null : Lang.f("Player was in a portal for %s ticks.", this.currPortalTicks),
                () -> this.currPortalTicks == 0
            )
        };
    }

    @Inject(
        method = {"onTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void mixinOnTick(CallbackInfo ci) {
        if (this.mc.player != null && this.mc.level != null && this.isActive()) {
            if (this.mc.player != this.bephaxLastPlayer) {
                this.bephaxLastPlayer = this.mc.player;
                this.bephaxArmTicks = 30;
                this.bephaxHealthSynced = false;
                this.currPortalTicks = 0;
                this.didLog = false;
                this.disconnectReason = null;
                this.requestedDcAt = 0L;
                this.bephaxDcNetHandler = null;
                this.bephaxClearSweep();
            }

            if (this.didLog) {
                ci.cancel();
            }

            if (this.mc.player != null && !this.bephaxHealthSynced && this.bephaxArmTicks > 0) {
                this.bephaxArmTicks--;
                ci.cancel();
            }
        } else {
            ci.cancel();
        }
    }

    @EventHandler
    private void onTickBephaxExtended(Post event) {
        if (this.mc.player == null || this.mc.level == null) {
            this.bephaxServiceDisconnect();
        } else if (!this.didLog && !this.bephaxKeptSubscribed) {
            if (this.isActive() && this.bephaxTriggers != null) {
                GameType mode = this.mc.gameMode == null ? null : this.mc.gameMode.getPlayerMode();
                if (mode == GameType.SURVIVAL || mode == GameType.ADVENTURE) {
                    if (this.bephaxHealthSynced || this.bephaxArmTicks <= 0) {
                        if (!this.didLog) {
                            this.bephaxUpdatePortalTicks();
                            this.bephaxSweepHazards();
                            if (this.serverNotResponding != null
                                && (Boolean)this.serverNotResponding.get()
                                && !this.waitingForReconnection
                                && TickRate.INSTANCE.getTimeSinceLastTick() > (Double)this.serverNotRespondingSecs.get()) {
                                if (this.reconnectAfterNotResponding != null && (Boolean)this.reconnectAfterNotResponding.get()) {
                                    AutoReconnect autoReconnect = (AutoReconnect)Modules.get().get(AutoReconnect.class);
                                    if (autoReconnect != null) {
                                        this.autoReconnectEnabled = autoReconnect.isActive();
                                        Setting<Double> delay = (Setting<Double>)autoReconnect.settings.get("delay");
                                        if (delay != null) {
                                            this.oldDelay = (Double)delay.get();
                                            delay.set((Double)this.secondsToReconnect.get());
                                        }

                                        if (!this.autoReconnectEnabled) {
                                            autoReconnect.toggle();
                                        }

                                        this.waitingForReconnection = true;
                                        if (this.bephax$reconnectRestore == null) {
                                            this.bephax$reconnectRestore = new ConsumerListener<GameJoinedEvent>(
                                                GameJoinedEvent.class, -200, e -> this.bephax$restoreReconnect()
                                            );
                                            MeteorClient.EVENT_BUS.subscribe(this.bephax$reconnectRestore);
                                        }
                                    }
                                }

                                this.bephaxDisconnect(
                                    Lang.f("Server was not responding for %s seconds.", this.serverNotRespondingSecs.get()),
                                    this.reconnectAfterNotResponding == null || !(Boolean)this.reconnectAfterNotResponding.get(),
                                    true
                                );
                            } else {
                                for (AutoLogTrigger trigger : this.bephaxTriggers) {
                                    if (trigger.tryRearm()) {
                                        this.info("%s trigger re-armed.", new Object[]{trigger.name()});
                                    }
                                }

                                for (AutoLogTrigger triggerx : this.bephaxTriggers) {
                                    String reason = triggerx.poll();
                                    if (reason != null) {
                                        triggerx.disarm();
                                        boolean disarmed = !triggerx.isArmed();
                                        this.bephaxDisconnect(disarmed ? Lang.f("%s (%s trigger disarmed)", reason, triggerx.name()) : reason, true, !disarmed);
                                        return;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            this.bephaxServiceDisconnect();
        }
    }

    @Unique
    private void bephaxUpdatePortalTicks() {
        if (this.mc.player != null) {
            if (this.logPortal != null
                && (Boolean)this.logPortal.get()
                && this.mc.player.portalProcess != null
                && this.mc.player.portalProcess.isInsidePortalThisTick()) {
                this.currPortalTicks++;
            } else {
                this.currPortalTicks = 0;
            }
        }
    }

    @Unique
    private void bephaxSweepHazards() {
        this.bephaxClearSweep();
        if (this.mc.player != null && this.mc.level != null) {
            boolean wantCreeper = this.logCreepers != null && (Boolean)this.logCreepers.get();
            boolean wantPlayer = this.logPlayers != null && (Boolean)this.logPlayers.get();
            boolean wantCrystal = this.logCrystals != null && (Boolean)this.logCrystals.get();
            boolean wantEntity = this.logEntities != null && (Boolean)this.logEntities.get() && !((Set)this.entityTypes.get()).isEmpty();
            if (wantCreeper || wantPlayer || wantCrystal || wantEntity) {
                double playerRange = wantPlayer ? ((Integer)this.playerDistance.get()).intValue() : 0.0;
                double entRange = wantEntity ? (Double)this.entityRange.get() : 0.0;

                for (Entity entity : this.mc.level.entitiesForRendering()) {
                    if (entity != this.mc.player && !entity.isRemoved()) {
                        double dist = this.mc.player.distanceTo(entity);
                        if (wantCreeper
                            && this.bephaxCreeper == null
                            && entity instanceof Creeper creeper
                            && dist <= 5.0
                            && creeper.getSwelling(this.mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)) > 0.0F) {
                            this.bephaxCreeper = creeper;
                            this.bephaxCreeperDist = dist;
                        }

                        if (wantPlayer
                            && this.bephaxPlayer == null
                            && entity instanceof Player other
                            && dist <= playerRange
                            && (!(Boolean)this.playersIgnoreFriends.get() || !Friends.get().isFriend(other))) {
                            this.bephaxPlayer = other;
                            this.bephaxPlayerDist = dist;
                        }

                        if (wantCrystal
                            && this.bephaxCrystal == null
                            && entity instanceof EndCrystal crystal
                            && dist <= 12.0
                            && DamageUtils.crystalDamage(this.mc.player, crystal.position()) > 0.0F) {
                            Entity triggerer = this.bephaxFindCrystalTriggerer(crystal);
                            boolean needsTriggerer = (Boolean)this.playerNearCrystal.get() || (Boolean)this.projectileNearCrystal.get();
                            if (!needsTriggerer || triggerer != null) {
                                this.bephaxCrystal = crystal;
                                this.bephaxCrystalTriggerer = triggerer;
                                this.bephaxCrystalDist = dist;
                            }
                        }

                        if (wantEntity && this.bephaxEntity == null && dist <= entRange && ((Set)this.entityTypes.get()).contains(entity.getType())) {
                            this.bephaxEntity = entity;
                            this.bephaxEntityDist = dist;
                        }
                    }
                }
            }
        }
    }

    @Unique
    @Nullable
    private Entity bephaxFindCrystalTriggerer(EndCrystal crystal) {
        if (this.mc.level == null) {
            return null;
        } else {
            boolean wantPlayers = (Boolean)this.playerNearCrystal.get();
            boolean wantProjectiles = (Boolean)this.projectileNearCrystal.get();
            if (!wantPlayers && !wantProjectiles) {
                return null;
            } else {
                for (Entity entity : this.mc.level.entitiesForRendering()) {
                    if (entity != crystal && entity != this.mc.player && !entity.isRemoved() && !(entity.distanceTo(crystal) > 6.0)) {
                        if (wantPlayers && entity instanceof Player player) {
                            if (!(Boolean)this.crystalIgnoreFriends.get() || !Friends.get().isFriend(player)) {
                                return player;
                            }
                        } else if (wantProjectiles && entity instanceof Projectile) {
                            return entity;
                        }
                    }
                }

                return null;
            }
        }
    }

    @Unique
    private void bephaxClearSweep() {
        this.bephaxCreeper = null;
        this.bephaxCreeperDist = 0.0;
        this.bephaxPlayer = null;
        this.bephaxPlayerDist = 0.0;
        this.bephaxCrystal = null;
        this.bephaxCrystalTriggerer = null;
        this.bephaxCrystalDist = 0.0;
        this.bephaxEntity = null;
        this.bephaxEntityDist = 0.0;
    }

    @Unique
    private void bephaxRearmAll() {
        if (this.bephaxTriggers != null) {
            for (AutoLogTrigger trigger : this.bephaxTriggers) {
                trigger.forceRearm();
            }
        }
    }

    @Unique
    private void bephaxServiceDisconnect() {
        if (!this.didLog) {
            if (this.bephaxKeptSubscribed) {
                this.bephaxClearDisconnect();
            }
        } else {
            ClientPacketListener connection = this.mc.getConnection();
            if (connection != null && connection == this.bephaxDcNetHandler && connection.getConnection().isConnected()) {
                if (System.currentTimeMillis() - this.requestedDcAt >= 1500L) {
                    Component reason = this.disconnectReason;
                    if (reason != null) {
                        LogUtil.warn(
                            "Detected illegal disconnect failure, falling back on regular disconnect (try adjusting your illegal disconnect method config setting)."
                        );
                        connection.handleDisconnect(new ClientboundDisconnectPacket(reason));
                    }

                    this.bephaxClearDisconnect();
                }
            } else {
                this.bephaxClearDisconnect();
            }
        }
    }

    @Unique
    private void bephaxClearDisconnect() {
        this.disconnectReason = null;
        this.didLog = false;
        this.requestedDcAt = 0L;
        this.bephaxDcNetHandler = null;
        if (this.bephaxKeptSubscribed) {
            this.bephaxKeptSubscribed = false;
            MeteorClient.EVENT_BUS.unsubscribe(this);
        }
    }

    @Unique
    @Nullable
    private String bephaxArmorReason() {
        if (this.mc.player != null && this.armorPercent != null) {
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}) {
                ItemStack armorPiece = this.mc.player.getItemBySlot(slot);
                if ((this.ignoreElytra == null || !(Boolean)this.ignoreElytra.get() || armorPiece.getItem() != Items.ELYTRA)
                    && armorPiece.isDamageableItem()) {
                    int max = armorPiece.getMaxDamage();
                    if (max > 0) {
                        double percentUndamaged = 100.0 - (double)armorPiece.getDamageValue() / max * 100.0;
                        if (percentUndamaged < (Double)this.armorPercent.get()) {
                            return Lang.f("%s was down to %s%% durability.", armorPiece.getHoverName().getString(), String.format("%.1f", percentUndamaged));
                        }
                    }
                }
            }

            return null;
        } else {
            return null;
        }
    }

    @Unique
    private double bephaxHorizontalDistanceToTarget() {
        if (this.mc.player != null && this.position != null) {
            Vec3 target = net.minecraft.world.phys.Vec3.atCenterOf((BlockPos)this.position.get());
            return new Vec3(this.mc.player.getX(), 0.0, this.mc.player.getZ())
                .distanceTo(new Vec3(target.x, 0.0, target.z));
        } else {
            return Double.MAX_VALUE;
        }
    }

    @Unique
    private int bephaxCountItem(Item item) {
        if (this.mc.player == null) {
            return 0;
        } else {
            int count = 0;

            for (int i = 0; i < this.mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if (stack.getItem() == item) {
                    count += stack.getCount();
                }
            }

            ItemStack carried = this.mc.player.containerMenu.getCarried();
            if (carried.getItem() == item) {
                count += carried.getCount();
            }

            return count;
        }
    }

    @Unique
    private int bephaxCountValidElytras() {
        if (this.mc.player != null && this.elytraDurabilityPercent != null) {
            int count = 0;
            int size = this.mc.player.getInventory().getContainerSize();

            for (int i = 0; i <= size; i++) {
                ItemStack stack = i < size ? this.mc.player.getInventory().getItem(i) : this.mc.player.containerMenu.getCarried();
                if (stack.getItem() == Items.ELYTRA) {
                    int maxDurability = stack.getMaxDamage();
                    if (maxDurability > 0) {
                        int currentDurability = maxDurability - stack.getDamageValue();
                        double percent = (double)currentDurability / maxDurability * 100.0;
                        if (percent >= ((Integer)this.elytraDurabilityPercent.get()).intValue()) {
                            count++;
                        }
                    }
                }
            }

            return count;
        } else {
            return 0;
        }
    }

    @Unique
    private void bephaxDisconnect(String reason, boolean turnOffReconnect, boolean allowToggleOff) {
        if (this.mc.player != null) {
            LogUtil.warn("Logging out: " + reason, "AutoLog");
            if (turnOffReconnect) {
                AutoReconnect autoReconnect = (AutoReconnect)Modules.get().get(AutoReconnect.class);
                if (autoReconnect != null && autoReconnect.isActive()) {
                    autoReconnect.toggle();
                }
            }

            if (this.forceKick != null && (Boolean)this.forceKick.get()) {
                this.requestedDcAt = System.currentTimeMillis();
                this.bephaxDcNetHandler = this.mc.getConnection();
                this.disconnectReason = Component.literal("\u00a78[\u00a7a\u00a7oAutoLog\u00a78] \u00a7f" + reason);
                this.didLog = true;
                Utils.illegalDisconnect(
                    turnOffReconnect,
                    (Utils.IllegalDisconnectMethod)BepConfig.illegalDisconnectMethodSetting.get(),
                    this.bephax$waitForKick != null && (Boolean)this.bephax$waitForKick.get()
                );
            } else {
                this.mc.player.connection.handleDisconnect(new ClientboundDisconnectPacket(Component.literal("[AutoLog] " + reason)));
            }

            if (allowToggleOff && (Boolean)this.toggleOff.get() && this.isActive()) {
                this.toggle();
            }
        }
    }

    @Inject(
        method = {"disconnect(Lnet/minecraft/network/chat/Component;)V"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void maybeIllegalDisconnect(Component reason, CallbackInfo ci) {
        if (this.forceKick != null && (Boolean)this.forceKick.get()) {
            ci.cancel();
            this.requestedDcAt = System.currentTimeMillis();
            this.bephaxDcNetHandler = this.mc.getConnection();
            this.disconnectReason = Component.literal("\u00a78[\u00a7a\u00a7oAutoLog\u00a78] \u00a7f" + reason.getString());
            this.didLog = true;
            LogUtil.warn("Logging out: " + reason.getString(), "AutoLog");
            Utils.illegalDisconnect(
                true,
                (Utils.IllegalDisconnectMethod)BepConfig.illegalDisconnectMethodSetting.get(),
                this.bephax$waitForKick != null && (Boolean)this.bephax$waitForKick.get()
            );
        }
    }

    @Inject(
        method = {"onReceivePacket"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$ignorePopsWhileDisconnecting(Receive event, CallbackInfo ci) {
        if (this.didLog || !this.isActive()) {
            ci.cancel();
        }
    }

    @Unique
    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof ClientboundSetHealthPacket) {
            this.bephaxHealthSynced = true;
        }

        Component reason = this.disconnectReason;
        ClientPacketListener connection = this.mc.getConnection();
        if (reason != null
            && connection != null
            && connection == this.bephaxDcNetHandler
            && event.connection == connection.getConnection()
            && event.packet instanceof ClientboundDisconnectPacket packet) {
            if (this.didLog) {
                ((DisconnectS2CPacketAccessor)(Object)packet).setReason(reason);
                this.mc.execute(() -> {
                    if (this.disconnectReason == reason) {
                        this.bephaxClearDisconnect();
                    }
                });
            }
        }
    }
}
