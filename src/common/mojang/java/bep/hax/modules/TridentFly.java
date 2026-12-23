package bep.hax.modules;

import baritone.api.BaritoneAPI;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.LivingEntityUseItemAccessor;
import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestPieces;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.GhostFloor;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.RotationUtils;
import bep.hax.util.StabSwing;
import bep.hax.util.TickPacer;
import bep.hax.util.ViaProtocolUtil;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.mixininterface.IVec3;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.ClipContext.Block;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

public class TridentFly extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgSteering = this.settings.createGroup("Steering");
    private final SettingGroup sgLunge = this.settings.createGroup("Spear Lunge");
    private final Setting<Boolean> useTrick = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("start-use-trick"))
                        .description(
                            "A spyglass, shield or enchanted golden apple in the hotbar starts the use; the trident is swapped in before the release. Needed for dry pushes on 1.21.1 connections; rain pushes on 1.21.2+ use the game's own trident charge."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> dryWeather = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("dry-weather"))
                        .description(
                            "Let a push go out with no rain and no water at all: the trident alone, no bucket. Useless on 2b2t (its Grim checks the water), it is meant for servers still running old Grim. A 1.21.1 or older connection (seen through Via) gets this anyway, because old Grim cannot see the end of the tick."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> rainWarning = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("rain-warning"))
                        .description("Warn in chat when the rain that carries the pushes stops falling."))
                    .defaultValue(false))
                .build()
        );
    private boolean wasWet;
    private final Setting<Boolean> autoTakeoff = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("auto-takeoff"))
                        .description(
                            "When on and not gliding, hop off the ground and deploy the glide (the same way the elytra bounce does: vanilla's own fall-fly deploy, retried each tick once airborne). Needs an elytra equipped. For no wear, turn on chest-swap."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> cruiseSpeed = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("cruise-speed"))
                        .description(
                            "Target average speed, blocks a second. TridentFly paces pushes and pitch to hold this average. 2b2t's chunk streaming - not the anticheat - is the real ceiling, and flying flat out outruns the loading and stalls you mid-air. 80 is a safe highway default; raise it where chunks are already loaded, 720 = no cap."
                        ))
                    .defaultValue(80))
                .range(30, 720)
                .sliderRange(30, 200)
                .build()
        );
    private final Setting<Integer> cruiseHeight = this.sgGeneral
        .add(
            new IntSetting.Builder()
                .name("cruise-height")
                .description("Height in blocks TridentFly holds while you fly forward with no space or sneak. It climbs over the relief ahead and stays under the build limit. 0 turns it off and keeps the old hold-your-height behaviour.")
                .defaultValue(300)
                .range(0, 320)
                .sliderRange(0, 320)
                .build()
        );
    private final Setting<Integer> climbSpeed = this.sgGeneral
        .add(
            new IntSetting.Builder()
                .name("climb-speed")
                .description("Blocks a second the elevator climbs while space is held. A climb slows down ahead of a roof.")
                .defaultValue(20)
                .range(4, 60)
                .sliderRange(4, 40)
                .build()
        );
    private final Setting<Integer> diveSpeed = this.sgGeneral
        .add(
            new IntSetting.Builder()
                .name("dive-speed")
                .description("Blocks a second the elevator dives while sneak is held. A dive slows down near the ground and sets you down softly. Held sneak at the ground lands you without fall damage.")
                .defaultValue(24)
                .range(4, 24)
                .sliderRange(4, 24)
                .build()
        );
    private final Setting<Boolean> baritoneBoost = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("baritone-boost"))
                        .description(
                            "Fly Baritone's elytra path with trident pushes instead of fireworks. While Baritone is pathing on an elytra it steers and TridentFly supplies the thrust; Baritone's own auto-fireworks are turned off for the duration (elytra-firework-speed, restored when it stops). Needs the trident gear. Leave the other steering/hover options as they are - Baritone drives."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> chestSwap = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chest-swap"))
                        .description(
                            "No elytra durability loss, the same way ControlFly/Pitch40 do it: between glide bursts the elytra is swapped out for a chestplate (so it never wears) while the glide is kept alive for Grim. Carry a chestplate anywhere in the inventory and keep the elytra on. Swaps only run in plain flight with clear air below; the elytra is handed back for hover and the vertical elevator. Interval: chest-swap-interval in the BepHax tab."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> autoForward = this.sgSteering
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("auto-forward"))
                        .description("Fly forward by itself, as if W were held (A/D/S still steer, no hover)."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> kitFromInventory = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("kit-from-inventory"))
                        .description(
                            "Take the Riptide trident from your inventory without opening it when the hotbar has none: the original stack is masked and put back when the module is turned off. The water bucket, the spyglass, shield or enchanted golden apple and the filler block stay hotbar items. Needs auto-swap on SILENT_ALT in the BepHax tab."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hover = this.sgSteering
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("hover"))
                        .description(
                            "No WASD: stop and stay in the air. WASD flies that way from where you look; space and sneak move the held height. Sneak alone drops straight down."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<TridentFly.PushSteering> pushSteering = this.sgSteering
        .add(
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                            .name("push-steering"))
                        .description(
                            "Smart: look and pushes are worked out every tick to bring your flight closest to where you steer. Elytra: pushes only add speed along the way you fly. Aimed: pushes snap you onto where you steer."
                        ))
                    .defaultValue(TridentFly.PushSteering.Smart))
                .build()
        );
    private final Setting<Integer> turnAngle = this.sgSteering
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("turn-push-angle"))
                            .description("Aimed: a push goes out at once when where you steer is more than this many degrees off where you fly. 180 = never."))
                        .defaultValue(60))
                    .range(15, 180)
                    .sliderRange(15, 180)
                    .visible(() -> this.pushSteering.get() == TridentFly.PushSteering.Aimed))
                .build()
        );
    private final Setting<Boolean> constantPush = this.sgSteering
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("constant-push"))
                            .description(
                                "Aimed: keeps you on course with a push as often as the anticheat allows whenever you fly more than 8 degrees off where you steer."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.pushSteering.get() == TridentFly.PushSteering.Aimed))
                .build()
        );
    private final Setting<Boolean> spearLunge = this.sgLunge
        .add(
            new Builder().name("spear-lunge")
                .description(
                    "Hold jump in the air with a spear enchanted with Lunge anywhere in the hotbar and the spear's own stab goes out for you on a full charge, so the dash the server computes comes with no packet a vanilla client would not send. The count resets when you touch the ground."
                )
                .defaultValue(false)
                .build()
        );
    private final Setting<Integer> lungeAmount = this.sgLunge
        .add(
            new IntSetting.Builder().name("lunge-amount")
                .description(
                    "Lunges to spend per airborne trip. Each one costs four points of food exhaustion per enchantment level."
                )
                .defaultValue(1)
                .range(1, 4)
                .sliderRange(1, 4)
                .visible(() -> (Boolean)this.spearLunge.get())
                .build()
        );
    private final Setting<Boolean> lungeSwap = this.sgLunge
        .add(
            new Builder().name("lunge-swap")
                .description(
                    "Reach the Lunge spear wherever it sits in the hotbar and hand the slot back once the stab is out. The stab goes out on the last tick the old item's charge still counts, the way a hotbar key and a click land together."
                )
                .defaultValue(true)
                .visible(() -> (Boolean)this.spearLunge.get())
                .build()
        );
    private final Setting<Boolean> lungeLevelPitch = this.sgLunge
        .add(
            new Builder().name("lunge-level-pitch")
                .description(
                    "Put a level look on the wire for the stab and give the camera back the tick after. The dash keeps its heading but loses nothing to the pitch: flat is the whole impulse."
                )
                .defaultValue(true)
                .visible(() -> (Boolean)this.spearLunge.get())
                .build()
        );
    private static final int MIN_PUSH_TICKS = 3;
    private static final int TAKEOFF_MIN_WALK_TICKS = 3;
    private static final int TAKEOFF_WALK_TICKS = 5;
    private static volatile TridentFly instance;
    private static final long PUSH_INTERVAL_MS = 520L;
    /** Land and stop for good once the worn elytra has this much (or less) durability left. */
    private static final int ELYTRA_MIN_DURABILITY = 30;
    private static final float STEADY_ANGLE = 8.0F;
    private static final int FILLERS = 11;
    private static final double DIP_VY = -0.06;
    private static final double DIP_COUNTS = -0.0325;
    private static final double DUE_TICKS = 40.0;
    private static final int NO_LIMIT = 720;
    private static final float[] PUSH_PITCHES = new float[]{0.0F, -1.0F, -2.0F, -3.0F, -5.0F, -10.0F, -15.0F, -20.0F, -30.0F};
    private static final float SMALL_TILT = -3.0F;
    /** Ticks between two stabs: a spear's own charge is longer, this only keeps a component-less spear off a pile. */
    private static final int LUNGE_MIN_INTERVAL = 4;
    /** Food the lunge enchantment asks for on a survival player (data/minecraft/enchantment/lunge.json). */
    private static final int SPEAR_MIN_FOOD = 7;
    /** Pitch the wire must be holding before the stab: below it the look is level enough for the full impulse. */
    private static final float LUNGE_WIRE_PITCH = 0.5F;
    /** Below the aura and placement owners: the lunge yields its look rather than take one already held. */
    private static final int LUNGE_AIM_PRIORITY = 15;
    private double target;
    private int ticks;
    private int lastPushTick;
    private long lastPushMs;
    private boolean pushNext;
    private boolean burstAfterTick;
    private boolean restoreAfterTick;
    private float sentYaw = Float.NaN;
    private float sentPitch = Float.NaN;
    private boolean tickEndHeld;
    private boolean tickEndReleasing;
    private int serverSlot;
    private float realYaw;
    private float realPitch;
    private float lockedYaw;
    private float lockedPitch;
    private float plannedPushPitch;
    private float plannedDirYaw;
    private boolean plannedAim;
    private boolean plannedTurn;
    private boolean plannedSmart;
    private boolean plannedUp;
    private int climbing;
    private boolean spoofed;
    private volatile boolean setbackSeen;
    private int lastSetbackTick = -100;
    private TridentFly.Items_ items;
    private int planCarpetY;
    private boolean planDirect;
    private long windowStart;
    private boolean hovering;
    private Vec3 savedVelocity;
    private boolean hoverSetback;
    private int hoverDropTick = -100;
    private boolean brakePending;
    private int sneakGroundTicks;
    private boolean landing;
    private int landingStart;
    private int airborneTicks;
    private int takeoffWalkTicks;
    private boolean forcingForward;
    private boolean warnedNoElytra;
    private boolean plannedVertical;
    private boolean plannedBaritone;
    private boolean baritoneActive;
    private Double savedFireworkSpeed;
    private static final boolean BARITONE = baritonePresent();
    private boolean sentFloating = true;
    private boolean dipStarted;
    private long lastMoveSentMs;
    private long lastSureMs;
    private double lastSentY = Double.NaN;
    private int sentDipRun;
    private long groundNearSinceMs = -1L;
    private boolean teleportAnswer;
    private boolean answerSending;
    private final double[] gv = new double[3];
    private final double[] gv2 = new double[3];
    private double tvx;
    private double tvy;
    private double tvz;
    private double pvx;
    private double pvy;
    private double pvz;
    private float bestYaw;
    private float bestPitch;
    private double pushStrength = 3.0;
    private double lastAimSpeed;
    private String lastWhy;
    private int lastWhyTick;
    private int tTicks;
    private int tPushDue;
    private int tPushLanded;
    private int tSetback;
    private int tBurstSent;
    private boolean horizKeys;
    private int setbackStreak;
    private int chunkPaceWarnTick = -100;
    private int recoverUntilTick = -100;
    private BlockPos ghostAnchor;
    private int lastDurabilityRemaining;
    private int lastDurabilityMax;
    private boolean durabilityLanding;
    private boolean lungeFiring;
    private boolean lungeLook;
    private boolean lungeRestore;
    private int lungeUses;
    private int lungeLastTick = -100;
    private int lungeRestoreSlot = -1;
    private final ChestSwapGlide glideSwap = new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext);
    private final TridentFly.Charge charge = new TridentFly.Charge();

    private static boolean baritonePresent() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (Throwable var1) {
            return false;
        }
    }

    public TridentFly() {
        super(
            Bep.CATEGORY,
            "trident-fly",
            "Rocketless elytra flight with a Riptide trident, open air, any height. In rain only the trident is needed; with no rain the fake block and water are sent for the anticheat, and a 1.21.1 or older connection (or dry-weather) flies on the trident alone. Needs a Riptide trident, a spyglass, shield or enchanted golden apple, any full block and, when it has to fake water, a water bucket. Turn on chest-swap for no wear."
        );
        instance = this;
    }

    public static Input applyTakeoffInput(Input original) {
        TridentFly fly = instance;
        if (fly == null
            || !fly.forcingForward
            || fly.mc.player == null
            || fly.mc.player.isFallFlying()
            || fly.mc.gui.screen() != null) {
            return original;
        } else {
            return new Input(true, false, original.left(), original.right(), original.jump(), original.shift(), original.sprint());
        }
    }

    private void stopForceForward() {
        this.forcingForward = false;
        this.takeoffWalkTicks = 0;
    }

    private boolean realCharge() {
        int protocol = ViaProtocolUtil.targetProtocol();
        boolean endTick = protocol < 0 || protocol >= ViaProtocolUtil.PROTOCOL_1_21_2;
        return endTick && this.mc.player != null && this.mc.level != null && this.wetEnough();
    }

    private boolean riptideTrident(ItemStack stack) {
        return this.mc.player != null
            && !stack.isEmpty()
            && stack.is(Items.TRIDENT)
            && EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player) > 0.0F;
    }

    private boolean beginCharge(int preferredSlot) {
        if (this.mc.player == null || this.mc.getConnection() == null || this.charge.active() || this.mc.player.isUsingItem()) {
            return false;
        }

        Inventory inventory = this.mc.player.getInventory();
        int slot = preferredSlot >= 0 ? preferredSlot : (this.items != null ? this.pushTrident() : this.pickTrident());
        if (!Inventory.isHotbarSlot(slot) || !this.riptideTrident(inventory.getItem(slot))) {
            slot = this.pickTrident();
        }

        if (!Inventory.isHotbarSlot(slot) || !this.riptideTrident(inventory.getItem(slot))) {
            return false;
        } else {
            this.charge.begin(slot);
            return true;
        }
    }

    private void cancelCharge() {
        if (this.charge.active()) {
            this.charge.cancel();
        }
    }

    private boolean chargeBlocksPush() {
        return this.realCharge() && !this.charge.ready();
    }

    private boolean isUseTrickItem(ItemStack stack) {
        return stack.is(Items.SPYGLASS) || stack.is(Items.SHIELD) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    private RotationUtils rot() {
        return RotationUtils.getInstance();
    }

    private void dbg(String msg) {
        if (BepSettings.debug()) {
            this.info("%s", new Object[]{msg});
        }
    }

    private boolean supportedGlide() {
        return this.mc.player != null
            && this.mc.player.isAlive()
            && this.mc.player.isFallFlying()
            && !this.mc.player.onGround()
            && !this.mc.player.isPassenger()
            && !this.mc.player.isInWater()
            && !this.mc.player.isInLava();
    }

    private String flightContext() {
        return this.mc.player == null
            ? "no player"
            : String.format(
                "trident-fly at %.0f b/s, Y %.0f, pitch %.0f",
                this.mc.player.getDeltaMovement().horizontalDistance() * 20.0,
                this.mc.player.getY(),
                this.mc.player.getXRot()
            );
    }

    private void emitTelemetry() {
        if (!BepSettings.debug()) {
            this.tTicks = this.tPushDue = this.tPushLanded = this.tSetback = this.tBurstSent = 0;
        } else if (this.mc.player != null && ++this.tTicks >= 20) {
            double spd = this.mc.player.getDeltaMovement().horizontalDistance() * 20.0;
            double drift = this.mc.player.getY() - this.target;
            String swap = !this.chestSwap.get() ? "no-swap" : (this.glideSwap.isEngaged() ? "swap+" + this.glideSwap.bursts() : "swap-off");
            ItemStack ely = ChestSwapGlide.gliderStack();
            String dur = !ely.isEmpty() && ely.getMaxDamage() != 0 ? "ely " + (ely.getMaxDamage() - ely.getDamageValue()) : "ely?";
            this.info(
                "tfly 1s: push %d/%d due, %d burst | setback %d | %.0f b/s | dY %+.2f | %s | %s",
                new Object[]{this.tPushLanded, this.tPushDue, this.tBurstSent, this.tSetback, spd, drift, swap, dur}
            );
            this.tTicks = this.tPushDue = this.tPushLanded = this.tSetback = this.tBurstSent = 0;
        }
    }

    public String getInfoString() {
        if (this.mc.player == null) {
            return null;
        } else if (!this.mc.player.isFallFlying()) {
            return this.autoTakeoff.get() ? "taking off" : "not gliding";
        } else {
            String base;
            if (this.baritoneActive) {
                base = "baritone";
            } else if (this.hovering) {
                base = "hover";
            } else {
                base = String.format("%.0f b/s", this.mc.player.getDeltaMovement().horizontalDistance() * 20.0);
            }

            if ((Boolean)this.chestSwap.get() && this.glideSwap.isEngaged()) {
                base = base + " | no-wear";
            }

            return base;
        }
    }

    private boolean why(String reason) {
        if (!reason.equals(this.lastWhy) || this.ticks - this.lastWhyTick >= 40) {
            if (!reason.equals(this.lastWhy)) {
                this.warning("No push: %s.", new Object[]{reason});
            }

            this.dbg("trident-fly: no push, " + reason);
            this.lastWhy = reason;
            this.lastWhyTick = this.ticks;
        }

        return false;
    }

    private int selectedSlot() {
        return ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    private void holdSlot(int slot) {
        if (this.mc.getConnection() != null && slot >= 0 && slot != this.serverSlot) {
            this.mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
            this.serverSlot = slot;
        }
    }

    private boolean travel;
    private boolean savedHover;
    private boolean savedAutoForward;

    public void startTravel() {
        if (!this.travel) {
            this.travel = true;
            this.savedHover = (Boolean)this.hover.get();
            this.savedAutoForward = (Boolean)this.autoForward.get();
        }

        if ((Boolean)this.hover.get()) {
            this.hover.set(false);
        }

        if (!(Boolean)this.autoForward.get()) {
            this.autoForward.set(true);
        }
    }

    public void stopTravel() {
        if (this.travel) {
            this.travel = false;
            this.hover.set(this.savedHover);
            this.autoForward.set(this.savedAutoForward);
        }
    }

    public void onActivate() {
        this.stopForceForward();
        this.charge.clear();
        this.ticks = 0;
        this.lastPushTick = -100;
        this.lastPushMs = 0L;
        this.pushNext = this.burstAfterTick = this.restoreAfterTick = false;
        this.spoofed = false;
        this.target = this.mc.player == null ? 0.0 : Math.round(this.mc.player.getY()) + 0.03;
        this.setbackSeen = false;
        this.lastSetbackTick = -100;
        this.hovering = false;
        this.hoverSetback = false;
        this.hoverDropTick = -100;
        this.airborneTicks = 0;
        this.setbackStreak = 0;
        this.recoverUntilTick = -100;
        this.plannedVertical = false;
        this.plannedBaritone = false;
        this.warnedNoElytra = false;
        this.lastWhy = null;
        this.lastWhyTick = -100;
        this.ghostAnchor = null;
        this.durabilityLanding = false;
        this.lungeFiring = this.lungeLook = this.lungeRestore = false;
        this.lungeUses = 0;
        this.lungeRestoreSlot = -1;
        if (this.mc.player != null) {
            this.serverSlot = this.selectedSlot();
        }

        this.resetFloatTracker();
    }

    public void onDeactivate() {
        this.wasWet = false;
        this.standDownLunge();
        this.stopForceForward();
        if (this.charge.active() && this.mc.player != null && this.mc.getConnection() != null) {
            this.charge.cancel();
        } else {
            this.charge.clear();
        }

        // Give the hover and auto-forward settings back if travel is still on.
        this.stopTravel();
        if (this.mc.player != null) {
            this.restoreRotation();
            if (this.restoreAfterTick || this.pushNext) {
                this.holdSlot(this.selectedSlot());
            }
        }

        this.pushNext = this.burstAfterTick = this.restoreAfterTick = false;
        this.plannedVertical = this.plannedBaritone = false;
        this.releaseTickEnd();
        if (this.hovering && this.savedVelocity != null && this.mc.player != null) {
            this.mc.player.setDeltaMovement(this.savedVelocity);
        }

        this.hovering = false;
        this.restoreKit();
        ChestSwapGlide.releasePongs(this);
        this.glideSwap.reset();
        this.restoreBaritoneFireworks();
    }

    @EventHandler(
        priority = 200
    )
    private void onGameLeft(GameLeftEvent event) {
        this.stopForceForward();
        this.charge.clear();
        this.onDeactivate();
    }

    @EventHandler
    private void onPreTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && this.mc.getConnection() != null) {
            boolean wet = this.wetEnough();
            if ((Boolean)this.rainWarning.get() && this.wasWet && !wet) {
                this.warning("The rain is easing: land before it stops.", new Object[0]);
            }
            this.wasWet = wet;
            this.ticks++;
            this.emitTelemetry();
            if (!this.sentFloating && System.currentTimeMillis() - this.lastMoveSentMs >= 100L) {
                this.markSure(this.lastMoveSentMs);
                this.dipStarted = false;
            }

            if (this.setbackSeen) {
                this.setbackSeen = false;
                this.tSetback++;
                this.setbackStreak = this.ticks - this.lastSetbackTick <= 60 ? this.setbackStreak + 1 : 1;
                this.lastSetbackTick = this.ticks;
                this.sentFloating = true;
                this.dipStarted = false;
                this.sentDipRun = 0;
                if (this.hovering) {
                    this.savedVelocity = this.mc.player.getDeltaMovement();
                    this.hoverSetback = true;
                }

                if (this.pushNext) {
                    this.pushNext = false;
                    this.restoreAfterTick = true;
                    this.dbg("trident-fly: push dropped, set back before it");
                }

                if (this.setbackStreak >= 3 && this.recoverUntilTick < this.ticks) {
                    this.recoverUntilTick = this.ticks + 40;
                    this.dbg("trident-fly: setback spiral - standing down ~2 s to let Grim resync");
                }
            }

            if (this.tickSpearLunge()) {
                return;
            }

            if (this.charge.active()) {
                this.serverSlot = this.charge.slot;
            } else if (!this.pushNext && !this.burstAfterTick && !this.restoreAfterTick) {
                this.serverSlot = this.selectedSlot();
            }

            if (this.ticks < this.recoverUntilTick) {
                this.cancelCharge();
                this.pushNext = this.burstAfterTick = false;
                this.restoreRotation();
                this.holdSlot(this.selectedSlot());
                ChestSwapGlide.releasePongs(this);
                this.glideSwap.tick(false);
            } else if (!this.mc.player.isFallFlying()) {
                if (this.pushNext) {
                    this.restoreAfterTick = true;
                }

                this.pushNext = false;
                this.hovering = false;
                this.cancelCharge();
                this.target = Math.round(this.mc.player.getY()) + 0.03;
                this.glideSwap.tick(false);
                if (this.mc.gui.screen() == null
                    && (Boolean)this.autoTakeoff.get()
                    && (!(Boolean)this.baritoneBoost.get() || !this.baritoneFlying())) {
                    this.attemptTakeoff();
                } else {
                    this.stopForceForward();
                }
            } else if ((Boolean)this.baritoneBoost.get() && this.baritoneFlying() && !this.durabilityLanding) {
                this.cancelCharge();
                this.baritoneTick();
                this.glideSwap
                    .tick(
                        (Boolean)this.chestSwap.get()
                            && this.supportedGlide()
                            && this.ticks - this.lastSetbackTick > 3
                            && !this.burstAfterTick
                            && !this.pushNext
                            && !this.restoreAfterTick
                    );
            } else {
                if (this.baritoneActive) {
                    this.restoreBaritoneFireworks();
                }

                this.forcingForward = false;
                this.takeoffWalkTicks = 0;
                if (this.charge.active() && !this.realCharge()) {
                    this.cancelCharge();
                }

                double y = this.mc.player.getY();
                double vy = this.mc.player.getDeltaMovement().y;
                double speed = this.mc.player.getDeltaMovement().horizontalDistance() * 20.0;
                boolean up = this.mc.options.keyJump.isDown();
                boolean down = this.mc.options.keyShift.isDown();
                int climb = up != down ? (up ? 1 : -1) : 0;
                this.realYaw = this.mc.player.getYRot();
                this.realPitch = this.mc.player.getXRot();
                int sideKeys = (this.mc.options.keyRight.isDown() ? 1 : 0) - (this.mc.options.keyLeft.isDown() ? 1 : 0);
                int fwdKeys = (!this.mc.options.keyUp.isDown() && !this.autoForward.get() ? 0 : 1)
                    - (this.mc.options.keyDown.isDown() ? 1 : 0);
                boolean steerKeys = (Boolean)this.hover.get();
                boolean keys = sideKeys != 0 || fwdKeys != 0;
                this.horizKeys = keys;
                float moveOffset = steerKeys ? (float)Math.toDegrees(Math.atan2(sideKeys, fwdKeys)) : 0.0F;
                if (this.durabilityLanding) {
                    // A worn elytra lands itself: dive at the ground below, never hover or climb.
                    this.target = y - Math.max(1.0, this.groundBelow(y));
                } else if (climb != 0) {
                    this.target = y;
                } else if (this.cruiseHeight.get() > 0 && (keys || !steerKeys)) {
                    this.target = this.cruiseTarget(moveOffset);
                } else if (this.climbing != 0) {
                    this.target = vy > 0.0
                        ? Math.ceil(y + vy * vy / 0.12 - 0.03) + 0.03
                        : (vy < -0.1 ? Math.floor(y + 1.5 * vy + 0.03) + 0.03 : Math.floor(y + 0.5) + 0.03);
                }

                this.climbing = this.durabilityLanding ? -1 : climb;
                if (this.climbing <= 0 && y > this.mc.level.getMaxY() - 1.0) {
                    this.target = this.mc.level.getMaxY() - 4.0;
                }

                boolean wasHovering = this.hovering;
                boolean keysPressed = keys || climb != 0;
                boolean hoverWanted = steerKeys && !keysPressed;
                if (hoverWanted && !wasHovering && !this.brakePending && speed > 5.0) {
                    // Let go of the keys: brake once against the flight, then hover.
                    this.brakePending = true;
                    this.dbg(String.format("trident-fly: brake at %.1f b/s", speed));
                }

                if (this.brakePending) {
                    Vec3 motion = this.mc.player.getDeltaMovement();
                    if (motion.horizontalDistance() < 1.0E-4 || this.ticks - this.lastPushTick > 40) {
                        this.brakePending = false;
                    } else if (this.pushReady(speed, 100L)) {
                        // atan2(x, -z) is already the opposite of the flight yaw: no half-turn on top.
                        float opposite = (float)Math.toDegrees(Math.atan2(motion.x, -motion.z));
                        this.push(opposite, 0.0F);
                        this.brakePending = false;
                    }
                }

                this.hovering = hoverWanted && !this.brakePending && !this.durabilityLanding;

                // Held-sneak landing: level out two blocks over the ground, lift for a
                // moment to clear the fall distance Grim has counted, then set down.
                if (down && !this.hovering) {
                    double ground = this.groundBelow(this.mc.player.getY());
                    if (ground <= 2.0 && !this.mc.player.onGround()) {
                        this.sneakGroundTicks++;
                    } else {
                        this.sneakGroundTicks = 0;
                    }

                    if (this.landing) {
                        if (this.sneakGroundTicks > 0) {
                            this.target = Math.floor(this.mc.player.getY()) + 0.03;
                        }
                        if (this.ticks - this.landingStart >= 3 || this.mc.player.onGround()) {
                            this.landing = false;
                            this.dbg(String.format("trident-fly: landed (fall %.2f)", this.mc.player.fallDistance));
                        }
                    } else if (this.sneakGroundTicks == 8 && this.pushReady(speed, 100L)) {
                        // The lift that clears the counted fall distance.
                        this.push(this.realYaw, -35.0F);
                        this.landing = true;
                        this.landingStart = this.ticks;
                        this.sneakGroundTicks = 0;
                        this.dbg(String.format("trident-fly: landing lift at y %.2f, fall %.2f", y, this.mc.player.fallDistance));
                    }
                } else {
                    this.sneakGroundTicks = 0;
                    this.landing = false;
                }

                if (this.hovering && wasHovering && !this.pushNext && !this.burstAfterTick && this.antiFloatDue()) {
                    this.hovering = false;
                    this.hoverDropTick = this.ticks;
                    this.dbg(String.format("trident-fly: anti-float drop tick (%.1f b/s kept)", speed));
                }

                boolean verticalOnly = climb != 0 && !keys;
                if (this.hovering) {
                    if (!wasHovering) {
                        this.savedVelocity = this.mc.player.getDeltaMovement();
                        this.hoverSetback = false;
                        this.dbg(String.format("trident-fly: hover at y %.2f, %.1f b/s kept", y, speed));
                    }

                    if (this.pushNext) {
                        this.pushNext = false;
                        this.restoreAfterTick = true;
                        this.cancelCharge();
                    }
                } else if (this.smartSteering()) {
                    this.smartTick(y, speed, this.realYaw + moveOffset);
                } else {
                    this.classicTick(y, vy, speed, moveOffset);
                }

                // Start the charge after the tick's steering so the use packet carries the same look as the move.
                if (this.realCharge() && !this.charge.active() && !this.burstAfterTick && !this.pushNext && !this.restoreAfterTick) {
                    this.beginCharge(-1);
                }

                this.glideSwap
                    .tick(
                        (Boolean)this.chestSwap.get()
                            && this.supportedGlide()
                            && !this.hovering
                            && !verticalOnly
                            && this.ticks - this.lastSetbackTick > 3
                            && !this.burstAfterTick
                            && !this.pushNext
                            && !this.restoreAfterTick
                            && !this.realCharge()
                    );
            }
        }
    }

    private void baritoneTick() {
        if (this.baritoneActive && System.currentTimeMillis() - this.lastPushMs > BARITONE_HOLD_MS) {
            this.restoreBaritoneFireworks();
        }

        this.pushStrength = this.riptideBoost() / 20.0;
        this.hovering = false;
        this.realYaw = this.mc.player.getYRot();
        this.realPitch = this.mc.player.getXRot();
        if (this.pushNext) {
            this.pushNext = false;
            this.suppressBaritoneFireworks();
            this.push(this.lockedYaw, this.lockedPitch);
            this.restoreAfterTick = true;
            this.smartLook(this.lockedYaw, this.lockedPitch, true);
        } else {
            float aimYaw = this.realYaw;
            float aimPitch = this.realPitch;
            double speed = this.mc.player.getDeltaMovement().horizontalDistance() * 20.0;
            if (this.pushReady(speed, 50L) && this.planColumn(this.mc.player.getY()) && this.paperWindowOk(60L)) {
                double after = glideStep(this.mc.player.getDeltaMovement().add(pushVector(aimYaw, aimPitch, this.pushStrength)), aimYaw, aimPitch)
                    .horizontalDistance();
                if (this.underCap(after)) {
                    this.plannedBaritone = true;
                    this.plannedDirYaw = aimYaw;
                    this.plannedPushPitch = aimPitch;
                    this.suppressBaritoneFireworks();
                    this.burstAfterTick = true;
                    this.smartLook(aimYaw, 90.0F, false);
                    return;
                }
            }

            this.restoreRotation();
        }
    }

    private boolean baritoneFlying() {
        if (!BARITONE) {
            return false;
        } else {
            try {
                return BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().isActive();
            } catch (Throwable var2) {
                return false;
            }
        }
    }

    private void suppressBaritoneFireworks() {
        if (!this.baritoneActive && BARITONE) {
            try {
                this.savedFireworkSpeed = (Double)BaritoneAPI.getSettings().elytraFireworkSpeed.value;
                BaritoneAPI.getSettings().elytraFireworkSpeed.value = 0.0;
                this.baritoneActive = true;
                this.dbg("trident-fly: baritone boost on, fireworks suppressed");
            } catch (Throwable var2) {
            }
        }
    }

    private void restoreBaritoneFireworks() {
        if (this.baritoneActive) {
            this.baritoneActive = false;

            try {
                if (this.savedFireworkSpeed != null) {
                    BaritoneAPI.getSettings().elytraFireworkSpeed.value = this.savedFireworkSpeed;
                }
            } catch (Throwable var2) {
            }

            this.savedFireworkSpeed = null;
            this.dbg("trident-fly: baritone boost off, fireworks restored");
        }
    }

    private void attemptTakeoff() {
        if (this.mc.player.isPassenger() || this.mc.player.isInWater()) {
            this.stopForceForward();
            return;
        }

        if (!this.mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            if (!this.warnedNoElytra) {
                this.warning("Auto-takeoff needs an elytra equipped.", new Object[0]);
                this.warnedNoElytra = true;
            }
        } else if (!this.elytraRepaired()) {
            // Refuse to restart on a worn elytra: the durability guard in postTick disabled the module,
            // and takeoff must not put it back in the air on the same elytra.
            if (this.autoTakeoff.get()) {
                this.warning("Auto-takeoff refused: the elytra is down to %d durability, repair or replace it first.", new Object[]{this.lastDurabilityRemaining});
            }
        } else {
            this.warnedNoElytra = false;
            if (this.mc.player.onGround()) {
                if (this.findItems() == null) {
                    this.stopForceForward();
                    return;
                }

                boolean moving = this.mc.player.getDeltaMovement().horizontalDistance() > 0.04;
                if (this.takeoffWalkTicks < TAKEOFF_MIN_WALK_TICKS
                    || !moving && this.takeoffWalkTicks < TAKEOFF_WALK_TICKS) {
                    this.forcingForward = true;
                    this.takeoffWalkTicks++;
                    return;
                }

                this.forcingForward = false;
                this.takeoffWalkTicks = 0;
                this.airborneTicks = 0;
                this.mc.player.jumpFromGround();
            } else if (!this.mc.player.isInWater() && !this.mc.player.isPassenger()) {
                if (++this.airborneTicks >= 2) {
                    if (this.mc.player.tryToStartFallFlying()) {
                        this.mc.getConnection().send(new ServerboundPlayerCommandPacket(this.mc.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                        this.target = this.mc.player.getY() + 30.0;
                    }
                }
            }
        }
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (event.type == MoverType.SELF) {
            if (this.hovering) {
                ((IVec3)event.movement).meteor$set(0.0, 0.0, 0.0);
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onSwapPacketReceive(Receive event) {
        this.glideSwap.onPacketReceive(event);
    }

    @EventHandler(
        priority = -200
    )
    private void onMoveDispatched(Send event) {
        this.glideSwap.onPacketSend(event);
    }

    @EventHandler
    private void onSend(Send event) {
        if (this.mc.player != null) {
            if (event.packet instanceof ServerboundAcceptTeleportationPacket) {
                this.teleportAnswer = true;
            } else if (this.teleportAnswer && event.packet instanceof ServerboundMovePlayerPacket packet && packet.hasPosition()) {
                this.teleportAnswer = false;
                this.answerSending = true;
                return;
            }

            if (this.hovering && !this.burstAfterTick && event.packet instanceof ServerboundMovePlayerPacket packet) {
                if (packet.hasPosition()) {
                    this.sendNested(
                        event,
                        new Rot(
                            packet.getYRot(this.mc.player.getYRot()),
                            packet.getXRot(this.mc.player.getXRot()),
                            packet.isOnGround(),
                            packet.horizontalCollision()
                        )
                    );
                }

                event.cancel();
            } else if (event.packet instanceof ServerboundUseItemPacket || event.packet instanceof ServerboundUseItemOnPacket) {
                long now = System.currentTimeMillis();
                if (now - this.windowStart >= 300L) {
                    this.windowStart = now;
                }
            }
        }
    }

    private void sendNested(Send event, Packet<?> packet) {
        Packet<?> outer = event.packet;
        boolean cancelled = event.isCancelled();
        this.mc.getConnection().send(packet);
        event.packet = outer;
        event.setCancelled(cancelled);
    }

    @EventHandler(
        priority = 300
    )
    private void onSendTickEnd(Send event) {
        if (event.packet instanceof ServerboundClientTickEndPacket && !this.tickEndReleasing && this.mc.player != null && this.burstAfterTick) {
            event.cancel();
            this.tickEndHeld = true;
        }
    }

    private void releaseTickEnd() {
        if (this.tickEndHeld) {
            this.tickEndHeld = false;
            if (this.mc.getConnection() != null) {
                this.tickEndReleasing = true;

                try {
                    this.mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
                } finally {
                    this.tickEndReleasing = false;
                }
            }
        }
    }

    private float burstYaw() {
        return !Float.isNaN(this.sentYaw) ? this.sentYaw : this.lockedYaw;
    }

    private float burstPitch() {
        return !Float.isNaN(this.sentPitch) ? this.sentPitch : this.lockedPitch;
    }

    @EventHandler
    private void onSent(Sent event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (event.packet instanceof ServerboundMovePlayerPacket packet) {
                if (packet.hasRotation()) {
                    this.sentYaw = packet.getYRot(0.0F);
                    this.sentPitch = packet.getXRot(0.0F);
                }

                if (this.answerSending) {
                    this.answerSending = false;
                    if (packet.hasPosition()) {
                        this.lastSentY = packet.getY(this.lastSentY);
                    }
                } else {
                    this.trackSentMove(packet);
                }
            }
        }
    }

    @EventHandler
    private void onReceive(Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket packet) {
            this.setbackSeen = true;
            // Step 2: on a set-back (Grim answers with a negative teleport id), drop the
            // ghost/water in flight and take the anchor back at once, in the packet handler,
            // not on the next tick. A normal server TP (positive id) is left alone.
            if (!event.isCancelled() && packet.id() < 0 && this.isActive()) {
                this.onSetBack();
            }
        }
    }

    private void onSetBack() {
        // The event runs on the netty thread: every player/world/rotation touch goes back on the main thread.
        if (this.mc.isSameThread()) {
            this.cleanAfterSetBack();
        } else {
            this.mc.execute(this::cleanAfterSetBack);
        }
    }

    private void cleanAfterSetBack() {
        if (this.isActive() && this.mc.player != null && this.mc.level != null) {
            // Do now what the next tick would do on setbackSeen: drop the push in flight, let go of the
            // held look and pongs, and forget the hover we were holding.
            this.stopForceForward();
            this.cancelCharge();
            this.pushNext = false;
            this.burstAfterTick = false;
            this.restoreAfterTick = false;
            this.hovering = false;
            this.hoverSetback = false;
            this.savedVelocity = null;
            ChestSwapGlide.releasePongs(this);
            this.restoreRotation();
            // Drop the ghost/water in flight and take the last cell back as the anchor to restart from.
            this.ghostAnchor = GhostFloor.getInstance().reset();
            this.target = Math.round(this.mc.player.getY()) + 0.03;
            // setbackSeen stays set: the tick still books the setback (streak, recovery window).
            this.dbg(
                "trident-fly: set-back, ghost/water cleaned, anchor "
                    + (this.ghostAnchor == null ? "none" : this.ghostAnchor.toShortString())
            );
        }
    }

    @EventHandler
    private void onPostTick(Post event) {
        try {
            this.postTick();
        } finally {
            this.releaseTickEnd();
        }
    }

    private void landAndStop() {
        this.stopForceForward();
        this.cancelCharge();
        this.hovering = false;
        this.pushNext = this.burstAfterTick = this.restoreAfterTick = false;
        this.glideSwap.reset();
        ChestSwapGlide.releasePongs(this);
        this.restoreRotation();
        GhostFloor.getInstance().release();
        if (this.mc.player != null && this.mc.player.isFallFlying() && this.mc.player.onGround()) {
            this.mc.player.stopFallFlying();
        }
        this.restoreBaritoneFireworks();
        this.warning(
            "Elytra at %d of %d durability left: TridentFly is off and will not deploy again until it is repaired or replaced.",
            new Object[]{this.lastDurabilityRemaining, this.lastDurabilityMax}
        );
    }

    /** The elytra in play: the worn one, or the pair chest-swap has in the hotbar while it is out of the slot. */
    private ItemStack elytraInPlay() {
        if (this.mc.player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.isEmpty() && ChestPieces.isGlider(chest)) {
            return chest;
        }
        if ((Boolean)this.chestSwap.get() && this.glideSwap.isEngaged()) {
            return ChestSwapGlide.gliderStack();
        }
        return chest;
    }

    private boolean durabilityLow() {
        ItemStack ely = this.elytraInPlay();
        if (ely.isEmpty() || !ChestPieces.isGlider(ely)) {
            return false;
        }
        this.lastDurabilityRemaining = ely.getMaxDamage() - ely.getDamageValue();
        this.lastDurabilityMax = ely.getMaxDamage();
        return this.lastDurabilityRemaining <= ELYTRA_MIN_DURABILITY;
    }

    private boolean elytraRepaired() {
        ItemStack ely = this.elytraInPlay();
        return ely.isEmpty() || !ChestPieces.isGlider(ely) || ely.getMaxDamage() - ely.getDamageValue() > ELYTRA_MIN_DURABILITY;
    }

    private void postTick() {
        if (this.mc.player != null) {
            // The stab goes out after this tick's move, so the level look claimed at its start is the one
            // the server holds when it turns the stab into the dash.
            if (this.lungeFiring) {
                this.lungeFiring = false;
                if (this.lungeWireLevel()) {
                    this.sendLunge();
                } else {
                    this.dropLungeLook();
                }
            }

            // Step 1: land and refuse to redeploy when the elytra in play is down to 30 durability.
            // Once it is that low the module dives to the ground and only then turns itself off: dropping
            // the glide at cruise height (300 by default) would be a fall, not a landing.
            boolean durable = this.durabilityLow();
            this.durabilityLanding = durable && this.isActive() && !this.mc.player.onGround();
            if (durable) {
                if (this.isActive()) {
                    if (this.durabilityLanding) {
                        this.hovering = false;
                        this.pushNext = this.burstAfterTick = this.restoreAfterTick = false;
                        this.dbg(String.format(
                            "trident-fly: elytra %d/%d, at or below %d - diving to land",
                            this.lastDurabilityRemaining, this.lastDurabilityMax, ELYTRA_MIN_DURABILITY));
                    } else {
                        this.dbg(String.format(
                            "trident-fly: elytra %d/%d, at or below %d - landed, stopping",
                            this.lastDurabilityRemaining, this.lastDurabilityMax, ELYTRA_MIN_DURABILITY));
                        this.landAndStop();
                        this.toggle();
                    }
                }
                return;
            }

            if (this.hovering && this.savedVelocity != null) {
                this.mc.player.setDeltaMovement(this.savedVelocity);
            }

            if (this.restoreAfterTick) {
                this.restoreAfterTick = false;
                this.holdSlot(this.charge.active() ? this.charge.slot : this.selectedSlot());
                ChestSwapGlide.releasePongs(this);
            }

            if (this.burstAfterTick) {
                this.burstAfterTick = false;
                if (this.setbackSeen) {
                    this.dbg("trident-fly: no burst, set back this tick");
                    this.restoreRotation();
                    return;
                }

                this.lockedPitch = this.plannedPushPitch;
                if (this.plannedVertical || this.plannedBaritone) {
                    this.plannedVertical = false;
                    this.plannedBaritone = false;
                    this.lockedYaw = this.plannedDirYaw;
                } else if (this.plannedSmart) {
                    this.plannedSmart = false;
                    this.tvx = this.pvx;
                    this.tvy = this.pvy;
                    this.tvz = this.pvz;
                    Vec3 v = this.mc.player.getDeltaMovement();
                    this.pushStrength = this.riptideBoost() / 20.0;
                    this.bestPush(v.x, v.y, v.z, this.plannedUp);
                    this.lockedYaw = this.plannedDirYaw + Mth.wrapDegrees(this.bestYaw - this.plannedDirYaw);
                    this.lockedPitch = this.bestPitch;
                } else {
                    this.lockedYaw = this.plannedAim
                        ? this.aimPush(this.mc.player.getDeltaMovement(), this.plannedDirYaw, this.lockedPitch, this.plannedTurn)
                        : flightYaw(this.mc.player.getDeltaMovement(), this.plannedDirYaw);
                }

                double after = glideStep(
                        this.mc.player.getDeltaMovement().add(pushVector(this.lockedYaw, this.lockedPitch, this.riptideBoost() / 20.0)),
                        this.lockedYaw,
                        this.lockedPitch
                    )
                    .horizontalDistance();
                if (!this.underCap(after)) {
                    this.dbg(String.format("trident-fly: push dropped, %.1f b/s past cruise-speed %d", after * 20.0, this.cruiseSpeed.get()));
                } else if (this.planColumn(this.mc.player.getY()) && this.levelLookClear() && this.paperWindowOk(0L)) {
                    this.sendBurst();
                    this.pushNext = true;
                }
            }

            this.restoreRotation();
        }
    }

    private boolean smartSteering() {
        return this.pushSteering.get() == TridentFly.PushSteering.Smart;
    }

    private void smartTick(double y, double speed, float steerYaw) {
        Vec3 m = this.mc.player.getDeltaMovement();
        this.pushStrength = this.riptideBoost() / 20.0;
        double s = m.horizontalDistance() + (this.horizKeys ? this.pushStrength : 0.0);
        double rad = Math.toRadians(steerYaw);
        this.tvx = -Math.sin(rad) * s;
        this.tvz = Math.cos(rad) * s;
        this.tvy = this.vyStar(y, speed);
        if (this.pushNext) {
            this.pushNext = false;
            this.push(this.lockedYaw, this.lockedPitch);
            this.restoreAfterTick = true;
            this.smartLook(this.lockedYaw, this.lockedPitch, true);
        } else {
            float yaw = this.realYaw + Mth.wrapDegrees(this.glideYaw(m.x, m.z) - this.realYaw);
            float pitch = this.pitchFor(m.x, m.y, m.z, yaw, this.tvy);
            if (this.pushReady(speed, 50L)) {
                this.tPushDue++;
                boolean up = this.pushPathClear(m, yaw, -15.0F);
                glide(m.x, m.y, m.z, yaw, 90.0F, this.gv2);
                double ldx = this.gv2[0];
                double ldy = this.gv2[1];
                double ldz = this.gv2[2];
                double pushCost = this.bestPush(ldx, ldy, ldz, up);
                if (pushCost < Double.MAX_VALUE) {
                    glide(
                        ldx + this.pushX(this.bestYaw, this.bestPitch),
                        ldy + this.pushY(this.bestPitch),
                        ldz + this.pushZ(this.bestYaw, this.bestPitch),
                        this.bestYaw,
                        this.bestPitch,
                        this.gv
                    );
                    if (!this.underCap(Math.hypot(this.gv[0], this.gv[2]))) {
                        pushCost = Double.MAX_VALUE;
                    }
                }

                glide(m.x, m.y, m.z, yaw, pitch, this.gv);
                double g1x = this.gv[0];
                double g1y = this.gv[1];
                double g1z = this.gv[2];
                float yaw2 = this.glideYaw(g1x, g1z);
                glide(g1x, g1y, g1z, yaw2, this.pitchFor(g1x, g1y, g1z, yaw2, this.tvy), this.gv);
                double waitCost = this.cost(this.gv[0], this.gv[1], this.gv[2], true);
                if (pushCost < waitCost) {
                    if (this.planColumn(y + ldy) && this.paperWindowOk(60L)) {
                        pitch = 90.0F;
                        this.plannedSmart = true;
                        this.plannedUp = up;
                        this.plannedDirYaw = yaw;
                        this.plannedPushPitch = 0.0F;
                        this.pvx = this.tvx;
                        this.pvy = this.climbing == 0 ? this.vyStar(y + ldy, speed) : this.tvy;
                        this.pvz = this.tvz;
                        this.burstAfterTick = true;
                    } else {
                        float seek = this.bandSeekPitch(m, y, yaw);
                        if (!Float.isNaN(seek)) {
                            pitch = seek;
                        }
                    }
                }
            }

            if (!this.burstAfterTick
                && this.climbing == 0
                && Math.abs(this.target - y) < 0.1
                && inWaterBand(y)
                && this.pushReady(speed, 100L)
                && m.horizontalDistance() * 0.98 + this.pushStrength <= this.speedCap() + 1.0E-6) {
                pitch = this.pitchFor(m.x, m.y, m.z, yaw, (this.target - y + 0.0784) / 1.98);
            }

            if (!this.burstAfterTick && this.antiFloatDue()) {
                pitch = this.pitchFor(m.x, m.y, m.z, yaw, -0.06);
                this.dbg(String.format("trident-fly: anti-float dip at y %.2f", y));
            }

            this.smartLook(yaw, pitch, false);
        }
    }

    private void classicTick(double y, double vy, double speed, float moveOffset) {
        double err = this.target - y;
        double wantVy = this.climbing > 0
            ? this.climbVy(y)
            : (
                this.climbing < 0
                    ? -this.diveVy(y)
                    : (Math.abs(err) < 2.0 ? Mth.clamp(err * 0.35, -0.3, 0.2) : Mth.clamp(err * 0.12, -0.6, 0.5))
            );
        float pitchLimit = this.climbing != 0 ? 50.0F : 35.0F;
        double hs = Math.max(speed / 20.0, 0.5);
        float level = (float)(-Math.toDegrees(Math.asin(Math.min(1.0, 0.02 / (0.128 * hs)))));
        double gain = Mth.clamp(224.0 / hs, 20.0, 160.0);
        float pitch = (float)Math.max((double)(-pitchLimit), Math.min((double)(pitchLimit - 5.0F), (vy - wantVy) * gain + level));
        if (speed < 15.0) {
            pitch = Math.max(pitch, -3.0F);
        }

        float yaw = this.realYaw + moveOffset;
        boolean elytraSteer = this.pushSteering.get() == TridentFly.PushSteering.Elytra;
        boolean aimed = !elytraSteer;
        boolean turnPush = false;
        Vec3 motion = this.mc.player.getDeltaMovement();
        if (aimed && speed > 10.0) {
            float vYaw = (float)Math.toDegrees(Math.atan2(-motion.x, motion.z));
            turnPush = (Integer)this.turnAngle.get() < 180 && Math.abs(Mth.wrapDegrees(yaw - vYaw)) > ((Integer)this.turnAngle.get()).intValue();
        }

        boolean constant = aimed && (Boolean)this.constantPush.get();
        boolean steadyPush = false;
        if (constant && speed > 10.0) {
            float vYaw = (float)Math.toDegrees(Math.atan2(-motion.x, motion.z));
            steadyPush = Math.abs(Mth.wrapDegrees(yaw - vYaw)) > 8.0F;
        }

        float pushPitch = elytraSteer ? flightPitch(motion) : (turnPush ? 0.0F : (this.climbing > 0 ? this.climbPushPitch(vy) : 0.0F));
        if (this.climbing > 0 && !turnPush && !this.pushPathClear(motion, yaw, pushPitch)) {
            pushPitch = 0.0F;
        }

        float pushYaw = aimed ? this.aimPush(motion, yaw, pushPitch, turnPush || constant) : flightYaw(motion, yaw);
        if (this.pushNext) {
            this.pushNext = false;
            pitch = this.lockedPitch;
            yaw = this.lockedYaw;
            this.push(yaw, pitch);
            this.restoreAfterTick = true;
        } else if (this.pushReady(speed)
            && this.underCap(glideStep(motion.add(pushVector(pushYaw, pushPitch, this.riptideBoost() / 20.0)), pushYaw, pushPitch).horizontalDistance())
            && this.planColumn(y + (vy - 0.08) * 0.98)
            && this.paperWindowOk(60L)) {
            pitch = 90.0F;
            this.plannedPushPitch = pushPitch;
            this.plannedAim = aimed;
            this.plannedTurn = turnPush || constant;
            this.plannedDirYaw = yaw;
            this.burstAfterTick = true;
            if (turnPush) {
                this.dbg(String.format("trident-fly: turn push toward %.0f", this.realYaw + moveOffset));
            } else if (steadyPush) {
                this.dbg(String.format("trident-fly: course push toward %.0f", this.realYaw + moveOffset));
            }
        }

        if (this.lastPushTick != this.ticks) {
            yaw += this.jitter(yaw);
        }

        if (this.lastPushTick != this.ticks && !this.burstAfterTick && this.antiFloatDue()) {
            pitch = this.pitchFor(motion.x, motion.y, motion.z, yaw, -0.06);
            this.dbg(String.format("trident-fly: anti-float dip at y %.2f", y));
        }

        this.smartLook(yaw, pitch, false);
    }

    private void smartLook(float yaw, float pitch, boolean pushTick) {
        if (!pushTick) {
            yaw += this.jitter(yaw);
        }

        this.spoofed = true;
        this.rot().setRotationFullInstant(this, 0, yaw, pitch);
    }

    private void restoreRotation() {
        if (this.spoofed) {
            this.spoofed = false;
            this.rot().clearRotations(this);
        }
    }

    /**
     * The spear lunge. A Lunge spear's dash is not a client velocity at all: the client sends the plain stab
     * the game already sends for a spear, and the server works the dash out from the look it holds
     * (ApplyEntityImpulse over the entity's own Y rotation, level on Y) and hands it back as ENTITY_VELOCITY.
     * So the group fabricates nothing: it only waits for the charge the server gate reads, puts a level look
     * on the wire for the stab's tick, and hands the hotbar slot back. Returns true on a tick it drives, so
     * the elytra path stays out of the look while the stab is being set up.
     */
    private boolean tickSpearLunge() {
        if (!(Boolean)this.spearLunge.get()) {
            this.standDownLunge();
            return false;
        }

        if (this.lungeRestore) {
            this.lungeRestore = false;
            this.releaseLungeSlot();
        }

        if (!this.lungeWanted()) {
            this.standDownLunge();
            return false;
        }

        if (this.lungeUses >= (Integer)this.lungeAmount.get() || this.ticks - this.lungeLastTick < LUNGE_MIN_INTERVAL) {
            return false;
        }

        if (!this.lungeSpearReady()) {
            return false;
        }

        if (!this.claimLungeLook()) {
            this.standDownLunge();
            return false;
        }

        this.lungeFiring = true;
        return true;
    }

    /** Everything the enchantment's requirements ask for: off the ground, no glide, no vehicle, dry, fed. */
    private boolean lungeWanted() {
        LocalPlayer player = this.mc.player;
        return player != null
            && this.mc.level != null
            && this.mc.gui.screen() == null
            && this.mc.options.keyJump.isDown()
            && this.ticks >= this.recoverUntilTick
            && !this.charge.active()
            && player.isAlive()
            && !player.isFallFlying()
            && !player.onGround()
            && !player.isPassenger()
            && !player.isInWater()
            && !player.isInLava()
            && (player.isCreative() || player.getFoodData().getFoodLevel() >= SPEAR_MIN_FOOD);
    }

    /** The Lunge spear in the server's hand and charged enough for the stab the server would take. */
    private boolean lungeSpearReady() {
        LocalPlayer player = this.mc.player;
        int slot = this.serverSlot >= 0 && this.serverSlot <= 8 ? this.serverSlot : this.selectedSlot();
        if (lungeLevel(player.getInventory().getItem(slot)) > 0) {
            return !player.cannotAttackWithItem(player.getInventory().getItem(slot), 0);
        }

        if (!(Boolean)this.lungeSwap.get()) {
            return false;
        }

        int spear = this.lungeSpearSlot();
        if (spear < 0 || spear == slot) {
            return false;
        }

        ItemStack stack = player.getInventory().getItem(spear);
        // The swap costs a charge on the server the tick after it lands, so it only goes out once ours is whole.
        if (player.cannotAttackWithItem(stack, 0)) {
            return false;
        }

        this.lungeRestoreSlot = this.selectedSlot();
        this.holdSlot(spear);
        return true;
    }

    private boolean claimLungeLook() {
        if (!(Boolean)this.lungeLevelPitch.get()) {
            return true;
        }

        this.lungeLook = this.rot().setRotationSilentInstant(this, LUNGE_AIM_PRIORITY, this.rot().getServerYaw(), 0.0F);
        return this.lungeLook;
    }

    private boolean lungeWireLevel() {
        return !(Boolean)this.lungeLevelPitch.get()
            || !Float.isNaN(this.sentPitch) && Math.abs(this.sentPitch) <= LUNGE_WIRE_PITCH;
    }

    private void dropLungeLook() {
        if (this.lungeLook) {
            this.lungeLook = false;
            this.rot().clearRotations(this);
        }
    }

    private void sendLunge() {
        LocalPlayer player = this.mc.player;
        ClientPacketListener con = this.mc.getConnection();
        if (player == null || con == null) {
            return;
        }

        int slot = this.serverSlot >= 0 && this.serverSlot <= 8 ? this.serverSlot : this.selectedSlot();
        ItemStack spear = player.getInventory().getItem(slot);
        if (lungeLevel(spear) <= 0 || player.cannotAttackWithItem(spear, 0)) {
            this.releaseLungeSlot();
            this.dropLungeLook();
            return;
        }

        con.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STAB, BlockPos.ZERO, Direction.DOWN));
        player.onAttack();
        player.postPiercingAttack();
        StabSwing.send(con);
        this.lungeUses++;
        this.lungeLastTick = this.ticks;
        this.lungeRestore = this.lungeRestoreSlot >= 0;
        this.dropLungeLook();
        this.dbg(String.format("trident-fly: spear lunge, level %d, slot %d", lungeLevel(spear), slot));
    }

    /** Hands the hotbar slot the swap took back, once, and never as a repeat of the slot already on the wire. */
    private void releaseLungeSlot() {
        int slot = this.lungeRestoreSlot;
        if (slot < 0) {
            return;
        }

        this.lungeRestoreSlot = -1;
        ClientPacketListener con = this.mc.getConnection();
        if (con != null && slot != this.serverSlot) {
            con.send(new ServerboundSetCarriedItemPacket(slot));
        }

        this.serverSlot = slot;
    }

    private void standDownLunge() {
        this.lungeFiring = false;
        this.lungeRestore = false;
        this.dropLungeLook();
        this.releaseLungeSlot();
        if (this.mc.player == null || this.mc.player.onGround()) {
            this.lungeUses = 0;
        }
    }

    /** Hotbar slot holding the strongest Lunge spear, or -1 when the hotbar carries none. */
    private int lungeSpearSlot() {
        Inventory inventory = this.mc.player.getInventory();
        int best = -1;
        int bestLevel = 0;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            int level = lungeLevel(inventory.getItem(i));
            if (level > bestLevel) {
                bestLevel = level;
                best = i;
            }
        }

        return best;
    }

    private static int lungeLevel(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }

        for (Holder<Enchantment> holder : stack.getEnchantments().keySet()) {
            if (holder.is(Enchantments.LUNGE)) {
                return stack.getEnchantments().getLevel(holder);
            }
        }

        return 0;
    }

    private float jitter(float yaw) {
        float d = Math.max(0.001F, Math.ulp(yaw) * 4.0F);
        return this.ticks % 2 == 0 ? d : -d;
    }

    private boolean dryAllowed() {
        if ((Boolean)this.dryWeather.get()) {
            return true;
        } else {
            int protocol = ViaProtocolUtil.targetProtocol();
            return protocol >= 0 && protocol <= ViaProtocolUtil.PROTOCOL_1_21_1;
        }
    }

    private boolean rainFallsHere() {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (this.mc.player.isInWater()) {
            return true;
        } else if (!this.mc.level.isRaining()) {
            return false;
        } else {
            // The server only lets rain fall where the biome accepts it and the sky is visible.
            BlockPos pos = this.mc.player.blockPosition();
            return this.mc.level.isRainingAt(pos);
        }
    }

    private boolean wetEnough() {
        return this.rainFallsHere();
    }

    // The fake water under you is only worth sending when the real riptide would not count:
    // no rain, no water around, and a connection the anticheat still reads as dry-capable.
    private boolean needsBucket() {
        // Same source as the push itself: rain that actually falls here (biome + sky), or water.
        return !this.dryAllowed() && !this.wetEnough();
    }

    private boolean planColumn(double y) {
        double over = y - Math.floor(y - 1.889);
        if (!(over < 1.895) && !(over >= 2.09)) {
            TridentFly.Items_ found = this.findItems();
            if (found == null) {
                return false;
            } else if (this.needsBucket() && found.bucket < 0) {
                return this.why("no rain and no water (wait for rain, join as 1.21.1 for a dry push, or carry a water bucket)");
            } else {
                int px = Mth.floor(this.mc.player.getX());
                int pz = Mth.floor(this.mc.player.getZ());
                int carpetY = Mth.floor(y - 1.889);
                if (!this.needsBucket()) {
                    this.items = found;
                    this.planDirect = false;
                    this.planCarpetY = carpetY;
                    return true;
                } else if (carpetY + 1 > this.mc.level.getMaxY()) {
                    return this.why("above the build limit (y " + this.mc.level.getMaxY() + ")");
                } else if (!this.mc.level.getBlockState(new BlockPos(px, carpetY + 1, pz)).isAir()) {
                    return this.why("something where the water goes");
                } else {
                    BlockPos carpetPos = new BlockPos(px, carpetY, pz);
                    BlockState carpetCell = this.mc.level.getBlockState(carpetPos);
                    if (!carpetCell.isAir()) {
                        if (!(carpetCell.getBlock() instanceof LiquidBlock)
                            && carpetCell.isFaceSturdy(this.mc.level, carpetPos, Direction.UP)) {
                            this.items = found;
                            this.planDirect = true;
                            this.planCarpetY = carpetY;
                            return true;
                        } else {
                            return this.why("a block under you the water can't go on");
                        }
                    } else if (found.block < 0) {
                        return this.why("no full block in the hotbar (for the fake block under you)");
                    } else {
                        this.items = found;
                        this.planDirect = false;
                        this.planCarpetY = carpetY;
                        return true;
                    }
                }
            }
        } else {
            return false;
        }
    }

    private void sendBurst() {
        ClientPacketListener con = this.mc.getConnection();
        if (con != null && this.items != null) {
            int px = Mth.floor(this.mc.player.getX());
            int pz = Mth.floor(this.mc.player.getZ());
            this.serverSlot = this.charge.active() ? this.charge.slot : this.selectedSlot();
            ChestSwapGlide.holdPongsFor(this, 1000L);
            float useYaw = this.burstYaw();
            float usePitch = this.burstPitch();
            float wireYaw = this.rot().getSentYaw();
            float wirePitch = this.rot().getSentPitch();
            if (this.needsBucket() && !this.planDirect && this.items.block >= 0) {
                this.holdSlot(this.items.block);

                for (int i = 0; i < 11; i++) {
                    con.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, GrimUtils.nextGhostSequence(), useYaw, usePitch));
                }

                BlockPos cell = new BlockPos(px, this.planCarpetY, pz);
                con.send(
                    new ServerboundUseItemOnPacket(
                        InteractionHand.MAIN_HAND,
                        new BlockHitResult(new Vec3(px + 0.5, this.planCarpetY + 1, pz + 0.5), Direction.UP, cell, false),
                        GrimUtils.nextGhostSequence()
                    )
                );
            }

            // In rain (or on a dry-capable connection) the game's own riptide counts: the trident alone is enough.
            if (this.needsBucket() && this.items.bucket >= 0) {
                this.holdSlot(this.items.bucket);
                con.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
                if (this.serverSlot == this.items.trident) {
                    this.holdSlot(this.items.trident == 0 ? 1 : 0);
                }
            }

            this.holdSlot(this.charge.active() ? this.charge.slot : this.items.trident);
            this.tBurstSent++;
            this.dbg("trident-fly: burst, " + (!this.needsBucket() ? "dry trident" : this.planDirect ? "water on a real block" : "fake block at y " + this.planCarpetY));
        }
    }

    private void push(float yaw, float pitch) {
        if (this.items != null) {
            this.sendPushOnly(yaw, pitch);
        }
    }

    public void sendPushOnly(float yaw, float pitch) {
        if (this.mc.player == null || this.mc.level == null) {
            return;
        }

        if (this.items == null) {
            this.items = this.hotbarItems();
        }

        if (this.items == null) {
            return;
        }

        ClientPacketListener con = this.mc.getConnection();
        if (con != null) {
            int trident = this.pushTrident();
            boolean charged = this.realCharge();
            if (!charged && this.charge.active()) {
                this.cancelCharge();
            }

            if (charged) {
                if (!this.charge.active()) {
                    if (!this.beginCharge(trident)) {
                        return;
                    }
                }

                trident = this.charge.slot;
                if (!this.charge.ready()) {
                    return;
                }
            }

            // Claim the rotation first, then read back what the wire will actually carry:
            // shortest yaw around the server yaw, clamped pitch and the wire nudge - never 0/0.
            this.smartLook(yaw, pitch, true);
            float wireYaw = this.rot().getSentYaw();
            float wirePitch = this.rot().getSentPitch();
            if (charged) {
                if (!this.charge.release()) {
                    return;
                }
            } else {
                if ((Boolean)this.useTrick.get() && this.items.useItem >= 0) {
                    this.holdSlot(this.items.useItem);
                    con.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
                }

                this.holdSlot(trident);
                con.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
                this.charge.sendRelease();
            }
            float strength = EnchantmentHelper.getTridentSpinAttackStrength(this.mc.player.getInventory().getItem(trident), this.mc.player);
            float yawRad = wireYaw * (float) (Math.PI / 180.0);
            float pitchRad = wirePitch * (float) (Math.PI / 180.0);
            float pitchCos = TridentFly.OldTrig.cos(pitchRad);
            float x = -TridentFly.OldTrig.sin(yawRad) * pitchCos;
            float yy = -TridentFly.OldTrig.sin(pitchRad);
            float z = TridentFly.OldTrig.cos(yawRad) * pitchCos;
            float multiplier = strength / (float)Math.sqrt(x * x + yy * yy + z * z);
            double vyAdd = this.mc.player.verticalCollision ? 0.0 : (double)yy * multiplier;
            if (!this.isActive() && this.mc.player != null) {
                this.holdSlot(this.selectedSlot());
            }

            this.mc.player.push(x * multiplier, vyAdd, z * multiplier);
            this.lastPushTick = this.ticks;
            this.lastPushMs = System.currentTimeMillis();
            this.tPushLanded++;
            this.dbg(
                String.format(
                    "trident-fly: push %.2f at y %.3f, %.1f b/s",
                    strength,
                    this.mc.player.getY(),
                    this.mc.player.getDeltaMovement().horizontalDistance() * 20.0
                )
            );
        }
    }

    /** True when a bare push packet counts on its own: rain falls here, water, dry-weather, or an older connection. */
    public boolean pushNeedsNoPrep() {
        return this.mc.player != null && this.mc.level != null && !this.needsBucket();
    }

    public boolean pushKitReady() {
        return this.mc.player != null && this.mc.level != null && this.hotbarItems() != null;
    }

    public int pushCruiseSpeed() {
        return this.cruiseSpeed.get();
    }

    public int pushCruiseHeight() {
        return this.cruiseHeight.get();
    }

    private TridentFly.Items_ hotbarItems() {
        int trident = this.pickTrident();
        if (trident < 0) {
            return null;
        }

        int bucket = -1;
        int useItem = -1;
        int block = -1;
        Inventory inv = this.mc.player.getInventory();

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.TRIDENT)) {
            } else if (stack.is(Items.WATER_BUCKET) && bucket < 0) {
                bucket = i;
            } else if (useItem >= 0 || !this.isUseTrickItem(stack)) {
                if (block < 0 && this.fakeBlockItem(stack)) {
                    block = i;
                }
            } else if (useItem < 0) {
                useItem = i;
            }
        }

        if ((Boolean)this.useTrick.get() && useItem < 0) {
            return null;
        }

        return new TridentFly.Items_(trident, bucket, useItem, block);
    }

    private static final int CLIMB_SLOW_BLOCKS = 10;
    private static final long BARITONE_HOLD_MS = 3000L;
    private static final int DIVE_SLOW_BLOCKS = 8;

    private double cruiseTarget(float moveOffset) {
        double wanted = this.cruiseHeight.get();
        double relief = this.terrainTopAhead(this.realYaw + moveOffset);
        if (relief > wanted) {
            wanted = relief;
        }

        double limit = this.mc.level.getMaxY() - 2.0;
        return Math.min(wanted, limit) + 0.03;
    }

    private double terrainTopAhead(float yaw) {
        double rad = Math.toRadians(yaw);
        double dx = -Math.sin(rad);
        double dz = Math.cos(rad);
        double y = this.mc.player.getY();
        int from = Mth.floor(y) - 1;
        int top = this.mc.level.getMaxY();
        double best = 0.0;

        for (int d = 4; d <= 12; d += 4) {
            int bx = Mth.floor(this.mc.player.getX() + dx * d);
            int bz = Mth.floor(this.mc.player.getZ() + dz * d);

            for (int by = Math.min(top, from + 24); by >= from; by--) {
                BlockPos pos = new BlockPos(bx, by, bz);
                BlockState state = this.mc.level.getBlockState(pos);
                if (!state.isAir()) {
                    VoxelShape shape = state.getCollisionShape(this.mc.level, pos);
                    if (!shape.isEmpty()) {
                        best = Math.max(best, by + shape.max(Axis.Y) + 2.0);
                        break;
                    }
                }
            }
        }

        return best;
    }

    private double climbVy(double y) {
        double v = this.climbSpeed.get() / 20.0;
        int clear = this.clearAbove(y);
        if (clear < CLIMB_SLOW_BLOCKS) {
            v *= Mth.clamp((double)clear / (double)CLIMB_SLOW_BLOCKS, 0.2, 1.0);
        }

        return v;
    }

    private double diveVy(double y) {
        double v = this.diveSpeed.get() / 20.0;
        double ground = this.groundBelow(y);
        if (ground < (double)DIVE_SLOW_BLOCKS) {
            v *= Mth.clamp(ground / (double)DIVE_SLOW_BLOCKS, 0.15, 1.0);
        }

        if (ground <= 1.0) {
            v = Math.min(v, 0.06);
        }

        return v;
    }

    private int clearAbove(double y) {
        int px = Mth.floor(this.mc.player.getX());
        int pz = Mth.floor(this.mc.player.getZ());
        int start = Mth.floor(y + 1.8);
        int top = this.mc.level.getMaxY();

        for (int i = 0; i < CLIMB_SLOW_BLOCKS; i++) {
            int by = start + i;
            if (by > top) {
                return i;
            }

            BlockPos pos = new BlockPos(px, by, pz);
            if (!this.mc.level.getBlockState(pos).getCollisionShape(this.mc.level, pos).isEmpty()) {
                return i;
            }
        }

        return CLIMB_SLOW_BLOCKS;
    }

    private double groundBelow(double y) {
        int px = Mth.floor(this.mc.player.getX());
        int pz = Mth.floor(this.mc.player.getZ());
        int start = Mth.floor(y - 0.05);

        for (int i = 0; i <= DIVE_SLOW_BLOCKS; i++) {
            int by = start - i;
            BlockPos pos = new BlockPos(px, by, pz);
            BlockState state = this.mc.level.getBlockState(pos);
            if (!state.isAir()) {
                VoxelShape shape = state.getCollisionShape(this.mc.level, pos);
                if (!shape.isEmpty()) {
                    double top = by + shape.max(Axis.Y);
                    return Math.max(0.0, y - top);
                }
            }
        }

        return (double)DIVE_SLOW_BLOCKS;
    }

    private int pushTrident() {
        int weak = this.pickWeakTrident();
        if (weak < 0) {
            return this.items.trident;
        } else if (this.baritoneActive) {
            return weak;
        } else {
            return this.topUpPush() ? weak : this.items.trident;
        }
    }

    private boolean topUpPush() {
        return this.mc.player.getDeltaMovement().horizontalDistance() * 20.0 >= (double)this.cruiseSpeed.get() * 0.85;
    }

    private int pickWeakTrident() {
        Inventory inv = this.mc.player.getInventory();
        int strong = this.pickTrident();
        if (strong < 0) {
            return -1;
        }

        float strongStrength = EnchantmentHelper.getTridentSpinAttackStrength(inv.getItem(strong), this.mc.player);
        int weak = -1;
        float weakStrength = Float.MAX_VALUE;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.TRIDENT)) {
                float strength = EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player);
                if (strength > 0.0F && strength < strongStrength && strength < weakStrength) {
                    weakStrength = strength;
                    weak = i;
                }
            }
        }

        return weak;
    }

    private double riptideBoost() {
        int slot = this.items != null ? this.items.trident : this.pickTrident();
        if (slot < 0) {
            return 60.0;
        } else {
            float best = EnchantmentHelper.getTridentSpinAttackStrength(this.mc.player.getInventory().getItem(slot), this.mc.player);
            return best > 0.0F ? best * 20.0F : 60.0;
        }
    }

    private int pickTrident() {
        Inventory inv = this.mc.player.getInventory();
        int best = -1;
        float bestStrength = 0.0F;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.TRIDENT)) {
                float strength = EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player);
                if (strength > bestStrength) {
                    bestStrength = strength;
                    best = i;
                }
            }
        }

        return best;
    }

    private boolean fakeBlockItem(ItemStack stack) {
        if (stack.getItem() instanceof BlockItem item) {
            return stack.is(Items.WATER_BUCKET)
                ? false
                : item.getBlock().defaultBlockState().isCollisionShapeFullBlock(this.mc.level, BlockPos.ZERO);
        } else {
            return false;
        }
    }

    private TridentFly.Items_ findItems() {
        Inventory inv = this.mc.player.getInventory();
        int trident = this.pickTrident();
        int bucket = -1;
        int useItem = -1;
        int block = -1;

        // kit-from-inventory: draw whatever the hotbar lacks from the inventory,
        // silently (SILENT_ALT), without opening it. DeepSwapManager masks the
        // original stacks in the hotbar and restores them on deactivate.
        if ((Boolean)this.kitFromInventory.get() && BepSettings.deepSwap() && trident < 0) {
            // Only the trident is staged: DeepSwapManager holds three sessions for the whole client and
            // one hotbar slot per owner, so asking it for the whole kit starved the other modules and left
            // the kit unable to restage once evicted. The bucket, the spyglass or shield and the filler
            // block stay hotbar items, which is what the module description tells you to carry.
            trident = DeepSwapManager.getInstance().reach(this, stack -> stack.is(Items.TRIDENT), 40, 20, true);
        }

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.TRIDENT)) {
            } else if (stack.is(Items.WATER_BUCKET) && bucket < 0) {
                bucket = i;
            } else if (useItem >= 0 || !this.isUseTrickItem(stack)) {
                if (block < 0 && this.fakeBlockItem(stack)) {
                    block = i;
                }
            } else if (useItem < 0) {
                useItem = i;
            }
        }

        if (trident < 0) {
            this.why("no Riptide trident in the hotbar");
            return null;
        } else if ((Boolean)this.useTrick.get() && useItem < 0) {
            this.why("no spyglass, shield or enchanted golden apple in the hotbar (for the start-use trick)");
            return null;
        } else if (bucket < 0 && this.needsBucket()) {
            this.why("no water bucket in the hotbar");
            return null;
        } else {
            return new TridentFly.Items_(trident, bucket, useItem, block);
        }
    }

    /** Put everything kit-from-inventory took back where it was. */
    private void restoreKit() {
        DeepSwapManager.getInstance().restoreNow(this);
    }

    private void markSure(long ms) {
        if (ms > this.lastSureMs) {
            this.lastSureMs = ms;
        }
    }

    private double ticksSinceSure(long now) {
        return (now - this.lastSureMs) / 50.0;
    }

    private void resetFloatTracker() {
        long now = System.currentTimeMillis();
        this.sentFloating = true;
        this.dipStarted = false;
        this.sentDipRun = 0;
        this.lastSentY = Double.NaN;
        this.lastMoveSentMs = this.lastSureMs = now;
        this.groundNearSinceMs = -1L;
    }

    private void trackSentMove(ServerboundMovePlayerPacket packet) {
        long now = System.currentTimeMillis();
        boolean due = this.sentFloating && this.ticksSinceSure(now) >= 40.0;
        double dy = 0.0;
        if (packet.hasPosition()) {
            double y = packet.getY(this.lastSentY);
            if (!Double.isNaN(this.lastSentY)) {
                dy = y - this.lastSentY;
            }

            this.lastSentY = y;
        }

        double x = packet.getX(this.mc.player.getX());
        double yy = Double.isNaN(this.lastSentY) ? this.mc.player.getY() : this.lastSentY;
        double z = packet.getZ(this.mc.player.getZ());
        if (!(dy < -0.0325) && !this.realBlocksAround(x, yy, z)) {
            if (!this.sentFloating && now - this.lastMoveSentMs >= 100L) {
                this.markSure(this.lastMoveSentMs);
            }

            this.sentDipRun = 0;
            this.sentFloating = true;
            this.dipStarted = false;
        } else {
            this.sentDipRun++;
            if (this.sentDipRun == 1 && due) {
                this.dipStarted = true;
            }

            if (this.sentDipRun >= 2) {
                this.markSure(now);
                this.dipStarted = false;
            }

            this.sentFloating = false;
        }

        if (this.realGroundWithin(x, yy, z, 1.5)) {
            if (this.groundNearSinceMs < 0L) {
                this.groundNearSinceMs = now;
            } else if (now - this.groundNearSinceMs >= 1600L) {
                this.markSure(now - 1600L);
            }
        } else {
            this.groundNearSinceMs = -1L;
        }

        this.lastMoveSentMs = now;
    }

    private boolean realBlocksAround(double x, double y, double z) {
        int x0 = Mth.floor(x - 0.3625);
        int x1 = Mth.floor(x + 0.3625);
        int z0 = Mth.floor(z - 0.3625);
        int z1 = Mth.floor(z + 0.3625);
        int y0 = Mth.floor(y - 0.6125);
        int y1 = Mth.floor(y + 1.8625);
        MutableBlockPos pos = new MutableBlockPos();

        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    pos.set(bx, by, bz);
                    if (!this.mc.level.getBlockState(pos).isAir()) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean realGroundWithin(double x, double y, double z, double depth) {
        int x0 = Mth.floor(x - 0.3);
        int x1 = Mth.floor(x + 0.3);
        int z0 = Mth.floor(z - 0.3);
        int z1 = Mth.floor(z + 0.3);
        int y0 = Mth.floor(y - depth - 1.0);
        int y1 = Mth.floor(y);
        MutableBlockPos pos = new MutableBlockPos();

        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                for (int by = y1; by >= y0; by--) {
                    pos.set(bx, by, bz);
                    BlockState state = this.mc.level.getBlockState(pos);
                    if (!state.isAir()) {
                        VoxelShape shape = state.getCollisionShape(this.mc.level, pos);
                        if (!shape.isEmpty()) {
                            double top = by + shape.max(Axis.Y);
                            if (top <= y + 1.0E-6 && top >= y - depth) {
                                return true;
                            }
                        }
                    }
                }
            }
        }

        return false;
    }

    private boolean antiFloatDue() {
        long now = System.currentTimeMillis();
        return this.sentFloating ? this.ticksSinceSure(now) >= 40.0 : this.dipStarted && this.sentDipRun == 1 && now - this.lastMoveSentMs < 100L;
    }

    private boolean pushReady(double speed) {
        return this.pushReady(speed, 0L);
    }

    private boolean pushReady(double speed, long leadMs) {
        int backoff = this.setbackStreak >= 3 ? 40 : 3;
        return this.ticks - this.lastPushTick >= 3
            && System.currentTimeMillis() - this.lastPushMs >= PUSH_INTERVAL_MS - leadMs
            && this.ticks - this.lastSetbackTick > backoff
            && this.ticks != this.hoverDropTick
            && this.chunksAhead()
            && !this.chargeBlocksPush();
    }

    private boolean chunksAhead() {
        if (this.mc.player != null && this.mc.level != null) {
            Vec3 v = this.mc.player.getDeltaMovement();
            double len = v.horizontalDistance();
            double ahead = Mth.clamp(len * 16.0, 24.0, 48.0);
            if (!this.chunkLoadedAt(this.mc.player.getX(), this.mc.player.getZ())) {
                return this.paceCoast();
            } else {
                if (len > 0.001) {
                    double ux = v.x / len;
                    double uz = v.z / len;
                    if (!this.chunkLoadedAt(this.mc.player.getX() + ux * ahead * 0.5, this.mc.player.getZ() + uz * ahead * 0.5)
                        || !this.chunkLoadedAt(this.mc.player.getX() + ux * ahead, this.mc.player.getZ() + uz * ahead)) {
                        return this.paceCoast();
                    }
                }

                return true;
            }
        } else {
            return false;
        }
    }

    private boolean chunkLoadedAt(double x, double z) {
        return this.mc.level.getChunkSource().hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4);
    }

    private boolean paceCoast() {
        if (this.ticks - this.chunkPaceWarnTick >= 40) {
            this.chunkPaceWarnTick = this.ticks;
            this.dbg("trident-fly: pacing - chunks ahead not loaded, coasting until they stream in");
        }

        return false;
    }

    private double speedCap() {
        return this.cruiseSpeed.get() >= 720 ? Double.POSITIVE_INFINITY : ((Integer)this.cruiseSpeed.get()).intValue() / 20.0;
    }

    private boolean underCap(double hs) {
        return hs <= this.speedCap() + 1.0E-6;
    }

    private boolean paperWindowOk(long aheadMs) {
        long since = System.currentTimeMillis() + aheadMs - this.windowStart;
        return since < 220L || since >= 420L;
    }

    private static boolean inWaterBand(double y) {
        double over = y - Math.floor(y - 1.889);
        return over >= 1.895 && over < 2.09;
    }

    private boolean levelLookClear() {
        if (!this.needsBucket()) {
            return true;
        } else {
            Vec3 eye = this.mc.player.getEyePosition();
            Vec3 end = eye.add(Vec3.directionFromRotation(this.lockedPitch, this.lockedYaw).scale(6.0));
            BlockHitResult hit = this.mc.level.clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.SOURCE_ONLY, this.mc.player));
            return hit.getType() == Type.MISS || this.why("a block in front of you (the bucket could really place)");
        }
    }

    private double vyStar(double y, double speed) {
        double climb = this.climbVy(y);
        double dive = this.diveVy(y);
        if (this.climbing > 0) {
            return climb;
        } else if (this.climbing < 0) {
            return -dive;
        } else {
            double e = this.target - y;
            return e >= 0.0
                ? Math.min(climb, Math.min(Math.sqrt(0.12 * e), 0.5 * e))
                : -Math.min(dive, Math.min(Math.sqrt(0.5 * -e), 0.5 * -e));
        }
    }

    private double cost(double vx, double vy, double vz, boolean vertical) {
        double sp = Math.hypot(this.tvx, this.tvz);
        double ex = this.tvx - vx;
        double ez = this.tvz - vz;
        double along;
        double across;
        if (sp > 1.0E-9) {
            double ux = this.tvx / sp;
            double uz = this.tvz / sp;
            along = ex * ux + ez * uz;
            across = -ex * uz + ez * ux;
        } else {
            along = Math.hypot(ex, ez);
            across = 0.0;
        }

        double slow = Math.max(0.0, 1.5 - Math.hypot(vx, vz));
        double c = 4.0 * across * across + (along > 0.0 ? 1.5 * along * along : 0.0) + 50.0 * slow * slow;
        if (vertical) {
            c += 4.0 * (this.tvy - vy) * (this.tvy - vy);
        }

        return c;
    }

    private float glideYaw(double vx, double vz) {
        double hs = Math.hypot(vx, vz);
        double floor = hs * 0.96;
        float best = 0.0F;
        double bestCost = Double.MAX_VALUE;

        for (int pass = 0; pass < 2; pass++) {
            float from = pass == 0 ? 0.0F : best - 1.0F;
            float step = pass == 0 ? 1.0F : 0.05F;
            int count = pass == 0 ? 360 : 41;

            for (int i = 0; i < count; i++) {
                float yaw = from + i * step;
                double r = Math.toRadians(yaw);
                double nx = 0.99 * (0.9 * vx + 0.1 * hs * -Math.sin(r));
                double nz = 0.99 * (0.9 * vz + 0.1 * hs * Math.cos(r));
                if (!(Math.hypot(nx, nz) < floor - 1.0E-9)) {
                    double c = this.cost(nx, 0.0, nz, false);
                    if (c < bestCost) {
                        bestCost = c;
                        best = yaw;
                    }
                }
            }
        }

        return best;
    }

    private float pitchFor(double vx, double vy, double vz, float yaw, double want) {
        float best = 0.0F;
        double bestErr = Double.MAX_VALUE;

        for (int i = 0; i <= 600; i++) {
            float pitch = -60.0F + i * 0.25F;
            glide(vx, vy, vz, yaw, pitch, this.gv2);
            double err = (this.gv2[1] - want) * (this.gv2[1] - want) + 1.0E-7 * Math.abs(pitch);
            if (err < bestErr) {
                bestErr = err;
                best = pitch;
            }
        }

        return best;
    }

    private double bestPush(double vx, double vy, double vz, boolean up) {
        double bestCost = Double.MAX_VALUE;

        for (float pitch : PUSH_PITCHES) {
            if (!(pitch < -3.0F) || up) {
                for (int pass = 0; pass < 2; pass++) {
                    if (pass != 1 || pitch == this.bestPitch) {
                        float from = pass == 0 ? 0.0F : this.bestYaw - 1.0F;
                        float step = pass == 0 ? 1.0F : 0.1F;
                        int count = pass == 0 ? 360 : 21;

                        for (int i = 0; i < count; i++) {
                            float yaw = from + i * step;
                            glide(vx + this.pushX(yaw, pitch), vy + this.pushY(pitch), vz + this.pushZ(yaw, pitch), yaw, pitch, this.gv2);
                            if (!(this.gv2[1] < -0.8)) {
                                double c = this.cost(this.gv2[0], this.gv2[1], this.gv2[2], true);
                                if (c < bestCost) {
                                    bestCost = c;
                                    this.bestYaw = yaw;
                                    this.bestPitch = pitch;
                                }
                            }
                        }
                    }
                }
            }
        }

        return bestCost;
    }

    private double pushX(float yaw, float pitch) {
        return -Math.sin(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch)) * this.pushStrength;
    }

    private double pushY(float pitch) {
        return -Math.sin(Math.toRadians(pitch)) * this.pushStrength;
    }

    private double pushZ(float yaw, float pitch) {
        return Math.cos(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch)) * this.pushStrength;
    }

    private float bandSeekPitch(Vec3 m, double y, float yaw) {
        float best = Float.NaN;
        double bestOff = Double.MAX_VALUE;

        for (int k = Mth.floor(y) - 3; k <= Mth.floor(y) + 4; k++) {
            double want = (k + 0.995 - y + 0.0784) / 1.98;
            if (!(Math.abs(want - this.tvy) >= bestOff)) {
                float pitch = this.pitchFor(m.x, m.y, m.z, yaw, want);
                glide(m.x, m.y, m.z, yaw, pitch, this.gv2);
                if (Math.abs(this.gv2[1] - want) < 0.04) {
                    bestOff = Math.abs(want - this.tvy);
                    best = pitch;
                }
            }
        }

        return best;
    }

    private static void glide(double vx, double vy, double vz, float yaw, float pitch, double[] out) {
        double pr = Math.toRadians(pitch);
        double yr = Math.toRadians(yaw);
        double lx = -Math.sin(yr) * Math.cos(pr);
        double lz = Math.cos(yr) * Math.cos(pr);
        double hl = Math.sqrt(lx * lx + lz * lz);
        double hs = Math.sqrt(vx * vx + vz * vz);
        double cp = Math.cos(pr) * Math.cos(pr);
        vy += 0.08 * (-1.0 + cp * 0.75);
        if (vy < 0.0 && hl > 0.0) {
            double d = vy * -0.1 * cp;
            vx += lx * d / hl;
            vy += d;
            vz += lz * d / hl;
        }

        if (pr < 0.0 && hl > 0.0) {
            double d = hs * -Math.sin(pr) * 0.04;
            vx -= lx * d / hl;
            vy += d * 3.2;
            vz -= lz * d / hl;
        }

        if (hl > 0.0) {
            vx += (lx / hl * hs - vx) * 0.1;
            vz += (lz / hl * hs - vz) * 0.1;
        }

        out[0] = vx * 0.99;
        out[1] = vy * 0.98;
        out[2] = vz * 0.99;
    }

    private static Vec3 glideStep(Vec3 v, float yaw, float pitch) {
        double pr = Math.toRadians(pitch);
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        double hl = Math.sqrt(look.x * look.x + look.z * look.z);
        double hs = v.horizontalDistance();
        double cp = Math.cos(pr);
        cp = cp * cp * Math.min(1.0, look.length() / 0.4);
        v = v.add(0.0, 0.08 * (-1.0 + cp * 0.75), 0.0);
        if (v.y < 0.0 && hl > 0.0) {
            double d = v.y * -0.1 * cp;
            v = v.add(look.x * d / hl, d, look.z * d / hl);
        }

        if (pr < 0.0 && hl > 0.0) {
            double d = hs * -Math.sin(pr) * 0.04;
            v = v.add(-look.x * d / hl, d * 3.2, -look.z * d / hl);
        }

        if (hl > 0.0) {
            v = v.add((look.x / hl * hs - v.x) * 0.1, 0.0, (look.z / hl * hs - v.z) * 0.1);
        }

        return v.multiply(0.99, 0.98, 0.99);
    }

    private static float flightYaw(Vec3 v, float near) {
        if (v.horizontalDistance() < 0.3) {
            return near;
        } else {
            float off = Mth.wrapDegrees(velYaw(v.x, v.z) - near);
            return Math.abs(off) > 90.0F ? near : near + off;
        }
    }

    private static float flightPitch(Vec3 v) {
        double hs = v.horizontalDistance();
        return hs < 0.3 ? 0.0F : (float)Mth.clamp(-Math.toDegrees(Math.atan2(v.y, hs)), -35.0, 0.0);
    }

    private float climbPushPitch(double vy) {
        double vyAtPush = (vy - 0.08) * 0.98;
        double sin = Mth.clamp((1.0 - vyAtPush) / (this.riptideBoost() / 20.0), 0.0, Math.sin(Math.toRadians(35.0)));
        return (float)(-Math.toDegrees(Math.asin(sin)));
    }

    private float aimPush(Vec3 v, float dirYaw, float pitch, boolean turn) {
        double strength = this.riptideBoost() / 20.0;
        float best = dirYaw;
        double bestCost = Double.MAX_VALUE;

        for (int pass = 0; pass < 2; pass++) {
            float from = pass == 0 ? dirYaw - 180.0F : best - 1.0F;
            float step = pass == 0 ? 1.0F : 0.1F;
            int count = pass == 0 ? 360 : 21;

            for (int i = 0; i < count; i++) {
                float yaw = from + i * step;
                Vec3 after = glideStep(v.add(pushVector(yaw, pitch, strength)), yaw, pitch);
                double spd = after.horizontalDistance();
                double err = Math.abs(Mth.wrapDegrees(velYaw(after.x, after.z) - dirYaw));
                double speedCost = turn && this.constantPush.get() ? -15.0 * spd : -3.0 * spd;
                double c = err + 80.0 * Math.max(0.0, 1.5 - spd) + speedCost;
                if (c < bestCost) {
                    bestCost = c;
                    best = yaw;
                    this.lastAimSpeed = spd;
                }
            }
        }

        return dirYaw + Mth.wrapDegrees(best - dirYaw);
    }

    private static float velYaw(double x, double z) {
        return (float)Math.toDegrees(Math.atan2(-x, z));
    }

    private boolean pushPathClear(Vec3 v, float yaw, float pitch) {
        Vec3 after = v.add(pushVector(yaw, pitch, this.riptideBoost() / 20.0));
        double len = after.length();
        if (len < 0.001) {
            return true;
        } else {
            Vec3 dir = after.scale(1.0 / len);
            double dist = len * 20.0 + 4.0;
            AABB box = this.mc.player.getBoundingBox();
            double cx = (box.minX + box.maxX) / 2.0;
            double cz = (box.minZ + box.maxZ) / 2.0;

            for (double fy : new double[]{box.minY + 0.05, box.maxY - 0.05}) {
                Vec3 from = new Vec3(cx, fy, cz);
                BlockHitResult hit = this.mc
                    .level
                    .clip(
                        new ClipContext(from, from.add(dir.scale(dist)), Block.COLLIDER, Fluid.NONE, this.mc.player)
                    );
                if (hit.getType() != Type.MISS) {
                    return false;
                }
            }

            return true;
        }
    }

    /** Keeps the trident's own use alive for a 1.21.2+ client in rain: the server's using-item flag has to
     *  stand for 10 tick ends with the trident selected before the release counts as a riptide. */
    private final class Charge {
        private boolean active;
        private int slot = -1;
        private int tickEnds;
        private boolean serverUse;
        private boolean releasing;
        private boolean subscribed;
        private int startTick;
        private int readyTick = -1;
        private int guardTicks;
        private boolean useKeyForced;
        private final ConsumerListener<Pre> preListener = new ConsumerListener<Pre>(Pre.class, this::onPre);
        private final ConsumerListener<Send> sendListener = new ConsumerListener<Send>(Send.class, this::onSend);
        private final ConsumerListener<Sent> sentListener = new ConsumerListener<Sent>(Sent.class, this::onSent);
        private final ConsumerListener<GameLeftEvent> leftListener = new ConsumerListener<GameLeftEvent>(GameLeftEvent.class, this::onGameLeft);

        boolean active() {
            return this.active;
        }

        boolean ready() {
            return this.active && this.serverUse && this.tickEnds >= 10;
        }

        void begin(int tridentSlot) {
            this.active = true;
            this.slot = tridentSlot;
            this.tickEnds = 0;
            this.serverUse = false;
            this.releasing = false;
            this.startTick = TickPacer.clientTick();
            this.readyTick = -1;
            this.guardTicks = 0;
            TridentFly.this.holdSlot(tridentSlot);
            TridentFly.this.mc.getConnection().send(
                new ServerboundUseItemPacket(
                    InteractionHand.MAIN_HAND,
                    GrimUtils.nextGhostSequence(),
                    TridentFly.this.rot().getSentYaw(),
                    TridentFly.this.rot().getSentPitch()
                )
            );
            this.subscribe();
        }

        private void subscribe() {
            if (!this.subscribed) {
                this.subscribed = true;
                MeteorClient.EVENT_BUS.subscribe(this.preListener);
                MeteorClient.EVENT_BUS.subscribe(this.sendListener);
                MeteorClient.EVENT_BUS.subscribe(this.sentListener);
                MeteorClient.EVENT_BUS.subscribe(this.leftListener);
            }
        }

        void unsubscribe() {
            if (this.subscribed) {
                this.subscribed = false;
                MeteorClient.EVENT_BUS.unsubscribe(this.preListener);
                MeteorClient.EVENT_BUS.unsubscribe(this.sendListener);
                MeteorClient.EVENT_BUS.unsubscribe(this.sentListener);
                MeteorClient.EVENT_BUS.unsubscribe(this.leftListener);
            }
        }

        private void releaseKey() {
            if (this.useKeyForced) {
                this.useKeyForced = false;
                if (TridentFly.this.mc.options != null) {
                    TridentFly.this.mc.options.keyUse.setDown(false);
                }
            }
        }

        private void clearClientUse() {
            this.releaseKey();
            if (TridentFly.this.mc.player != null) {
                // clearActiveItem drops the local use without onStoppedUsing: stopUsingItem would run the
                // trident's client-side riptide prediction a second time on top of the push sent here.
                ((LivingEntityUseItemAccessor)TridentFly.this.mc.player).bephax$setUseItem(ItemStack.EMPTY);
            }
        }

        void sendRelease() {
            if (TridentFly.this.mc.getConnection() != null) {
                this.releasing = true;
                try {
                    TridentFly.this.mc.getConnection()
                        .send(new ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
                } finally {
                    this.releasing = false;
                }
            }
        }

        boolean release() {
            if (!this.ready()) {
                return false;
            }

            this.sendRelease();
            this.active = false;
            this.serverUse = false;
            this.tickEnds = 0;
            this.guardTicks = 10;
            this.clearClientUse();
            return true;
        }

        void cancel() {
            if (!this.active) {
                return;
            }

            int tridentSlot = this.slot;
            int selected = TridentFly.this.selectedSlot();
            int decoy = -1;
            if (TridentFly.this.mc.player != null) {
                if (selected != tridentSlot && !TridentFly.this.riptideTrident(TridentFly.this.mc.player.getInventory().getItem(selected))) {
                    decoy = selected;
                }

                for (int i = 0; decoy < 0 && i < 9; i++) {
                    if (i != tridentSlot && !TridentFly.this.riptideTrident(TridentFly.this.mc.player.getInventory().getItem(i))) {
                        decoy = i;
                    }
                }
            }

            if (decoy < 0) {
                decoy = (tridentSlot + 1) % 9;
            }

            this.active = false;
            this.serverUse = false;
            this.tickEnds = 0;
            if (TridentFly.this.mc.getConnection() != null && TridentFly.this.mc.player != null) {
                // Release from a slot without a riptide trident so the server does not launch it.
                InventoryManager.getInstance().forceSlot(decoy);
                TridentFly.this.serverSlot = decoy;
                this.sendRelease();
                if (selected != decoy) {
                    TridentFly.this.holdSlot(selected);
                }
            }

            this.guardTicks = 10;
            this.clearClientUse();
        }

        void clear() {
            this.active = false;
            this.serverUse = false;
            this.tickEnds = 0;
            this.releasing = false;
            this.guardTicks = 0;
            this.readyTick = -1;
            this.releaseKey();
            this.unsubscribe();
        }

        private void serviceClientUse() {
            if (TridentFly.this.mc.player == null || TridentFly.this.mc.options == null || !this.serverUse) {
                return;
            }

            if (!TridentFly.this.mc.player.isUsingItem()) {
                TridentFly.this.mc.player.startUsingItem(InteractionHand.MAIN_HAND);
                if (!TridentFly.this.mc.player.isUsingItem()) {
                    return;
                }
            }

            this.useKeyForced = true;
            if (!TridentFly.this.mc.options.keyUse.isDown()) {
                TridentFly.this.mc.options.keyUse.setDown(true);
            }
        }

        private void onSend(Send event) {
            if (event.packet instanceof ServerboundPlayerActionPacket packet
                && packet.getAction() == net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
                && !this.releasing
                && (this.active || this.guardTicks > 0)) {
                event.cancel();
                if (this.active) {
                    // stopUsingItem() runs after this send and would call onStoppedUsing on the trident.
                    this.serverUse = true;
                    this.clearClientUse();
                }
            }
        }

        private void onSent(Sent event) {
            if (this.active && event.packet instanceof ServerboundClientTickEndPacket) {
                this.tickEnds++;
            }
        }

        private void onPre(Pre event) {
            if (TridentFly.this.mc.player == null || TridentFly.this.mc.level == null) {
                this.clear();
                return;
            }

            if (this.active) {
                if (InventoryManager.getInstance().getServerSlot() != this.slot) {
                    InventoryManager.getInstance().forceSlot(this.slot);
                }

                if (TridentFly.this.mc.player.isUsingItem()) {
                    this.serverUse = true;
                }

                if (this.serverUse) {
                    this.serviceClientUse();
                }

                int now = TickPacer.clientTick();
                if (this.ready()) {
                    if (this.readyTick < 0) {
                        this.readyTick = now;
                    }

                    if (now - this.readyTick > 24) {
                        TridentFly.this.cancelCharge();
                    }
                } else if (now - this.startTick > 30) {
                    TridentFly.this.cancelCharge();
                }
            } else if (this.guardTicks > 0 && --this.guardTicks <= 0) {
                this.unsubscribe();
            }
        }

        private void onGameLeft(GameLeftEvent event) {
            this.clear();
        }
    }

    private static Vec3 pushVector(float yaw, float pitch, double strength) {
        double y = Math.toRadians(yaw);
        double p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)).scale(strength);
    }

    private record Items_(int trident, int bucket, int useItem, int block) {
    }

    private static final class OldTrig {
        private static final float[] TABLE = new float[65536];

        private OldTrig() {
        }

        static float sin(float value) {
            return TABLE[(int)(value * 10430.378F) & 65535];
        }

        static float cos(float value) {
            return TABLE[(int)(value * 10430.378F + 16384.0F) & 65535];
        }

        static {
            for (int i = 0; i < 65536; i++) {
                TABLE[i] = (float)Math.sin(i * Math.PI * 2.0 / 65536.0);
            }
        }
    }

    public static enum PushSteering {
        Smart,
        Elytra,
        Aimed;

        private PushSteering() {
        }
    }
}
