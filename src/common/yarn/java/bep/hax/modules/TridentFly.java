package bep.hax.modules;

import baritone.api.BaritoneAPI;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestPieces;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.GhostFloor;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.RotationUtils;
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
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.util.Hand;
import net.minecraft.util.PlayerInput;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.block.FluidBlock;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.Packet;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.util.math.BlockPos.Mutable;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;

public class TridentFly extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgSteering = this.settings.createGroup("Steering");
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
                            "Take what the hotbar lacks from your inventory without opening it, keep your own items drawn in the hotbar, and put everything back when the module is turned off. Needs auto-swap on SILENT_ALT in the BepHax tab."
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
    private Vec3d savedVelocity;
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
    // DeepSwapManager keeps one staged hotbar slot per owner, so every kit piece gets its own.
    private final Object kitTridentOwner = new Object();
    private final Object kitBucketOwner = new Object();
    private final Object kitUseItemOwner = new Object();
    private final Object kitBlockOwner = new Object();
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

    public static PlayerInput applyTakeoffInput(PlayerInput original) {
        TridentFly fly = instance;
        if (fly == null
            || !fly.forcingForward
            || fly.mc.player == null
            || fly.mc.player.isGliding()
            || fly.mc.currentScreen != null) {
            return original;
        } else {
            return new PlayerInput(true, false, original.left(), original.right(), original.jump(), original.sneak(), original.sprint());
        }
    }

    private void stopForceForward() {
        this.forcingForward = false;
        this.takeoffWalkTicks = 0;
    }

    private boolean realCharge() {
        int protocol = ViaProtocolUtil.targetProtocol();
        boolean endTick = protocol < 0 || protocol >= ViaProtocolUtil.PROTOCOL_1_21_2;
        return endTick && this.mc.player != null && this.mc.world != null && this.wetEnough();
    }

    private boolean riptideTrident(ItemStack stack) {
        return this.mc.player != null
            && !stack.isEmpty()
            && stack.isOf(Items.TRIDENT)
            && EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player) > 0.0F;
    }

    private boolean beginCharge(int preferredSlot) {
        if (this.mc.player == null || this.mc.getNetworkHandler() == null || this.charge.active() || this.mc.player.isUsingItem()) {
            return false;
        }

        PlayerInventory inventory = this.mc.player.getInventory();
        int slot = preferredSlot >= 0 ? preferredSlot : (this.items != null ? this.pushTrident() : this.pickTrident());
        if (!PlayerInventory.isValidHotbarIndex(slot) || !this.riptideTrident(inventory.getStack(slot))) {
            slot = this.pickTrident();
        }

        if (!PlayerInventory.isValidHotbarIndex(slot) || !this.riptideTrident(inventory.getStack(slot))) {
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
        return stack.isOf(Items.SPYGLASS) || stack.isOf(Items.SHIELD) || stack.isOf(Items.ENCHANTED_GOLDEN_APPLE);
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
            && this.mc.player.isGliding()
            && !this.mc.player.isOnGround()
            && !this.mc.player.hasVehicle()
            && !this.mc.player.isTouchingWater()
            && !this.mc.player.isInLava();
    }

    private String flightContext() {
        return this.mc.player == null
            ? "no player"
            : String.format(
                "trident-fly at %.0f b/s, Y %.0f, pitch %.0f",
                this.mc.player.getVelocity().horizontalLength() * 20.0,
                this.mc.player.getY(),
                this.mc.player.getPitch()
            );
    }

    private void emitTelemetry() {
        if (!BepSettings.debug()) {
            this.tTicks = this.tPushDue = this.tPushLanded = this.tSetback = this.tBurstSent = 0;
        } else if (this.mc.player != null && ++this.tTicks >= 20) {
            double spd = this.mc.player.getVelocity().horizontalLength() * 20.0;
            double drift = this.mc.player.getY() - this.target;
            String swap = !this.chestSwap.get() ? "no-swap" : (this.glideSwap.isEngaged() ? "swap+" + this.glideSwap.bursts() : "swap-off");
            ItemStack ely = ChestSwapGlide.gliderStack();
            String dur = !ely.isEmpty() && ely.getMaxDamage() != 0 ? "ely " + (ely.getMaxDamage() - ely.getDamage()) : "ely?";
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
        } else if (!this.mc.player.isGliding()) {
            return this.autoTakeoff.get() ? "taking off" : "not gliding";
        } else {
            String base;
            if (this.baritoneActive) {
                base = "baritone";
            } else if (this.hovering) {
                base = "hover";
            } else {
                base = String.format("%.0f b/s", this.mc.player.getVelocity().horizontalLength() * 20.0);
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
        if (this.mc.getNetworkHandler() != null && slot >= 0 && slot != this.serverSlot) {
            this.mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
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
        if (this.mc.player != null) {
            this.serverSlot = this.selectedSlot();
        }

        this.resetFloatTracker();
    }

    public void onDeactivate() {
        this.wasWet = false;
        this.stopForceForward();
        if (this.charge.active() && this.mc.player != null && this.mc.getNetworkHandler() != null) {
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
            this.mc.player.setVelocity(this.savedVelocity);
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
        if (this.mc.player != null && this.mc.world != null && this.mc.getNetworkHandler() != null) {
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
                    this.savedVelocity = this.mc.player.getVelocity();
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
            } else if (!this.mc.player.isGliding()) {
                if (this.pushNext) {
                    this.restoreAfterTick = true;
                }

                this.pushNext = false;
                this.hovering = false;
                this.cancelCharge();
                this.target = Math.round(this.mc.player.getY()) + 0.03;
                this.glideSwap.tick(false);
                if (this.mc.currentScreen == null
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
                double vy = this.mc.player.getVelocity().y;
                double speed = this.mc.player.getVelocity().horizontalLength() * 20.0;
                boolean up = this.mc.options.jumpKey.isPressed();
                boolean down = this.mc.options.sneakKey.isPressed();
                int climb = up != down ? (up ? 1 : -1) : 0;
                this.realYaw = this.mc.player.getYaw();
                this.realPitch = this.mc.player.getPitch();
                int sideKeys = (this.mc.options.rightKey.isPressed() ? 1 : 0) - (this.mc.options.leftKey.isPressed() ? 1 : 0);
                int fwdKeys = (!this.mc.options.forwardKey.isPressed() && !this.autoForward.get() ? 0 : 1)
                    - (this.mc.options.backKey.isPressed() ? 1 : 0);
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
                if (this.climbing <= 0 && y > this.mc.world.getTopYInclusive() - 1.0) {
                    this.target = this.mc.world.getTopYInclusive() - 4.0;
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
                    Vec3d motion = this.mc.player.getVelocity();
                    if (motion.horizontalLength() < 1.0E-4 || this.ticks - this.lastPushTick > 40) {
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
                    if (ground <= 2.0 && !this.mc.player.isOnGround()) {
                        this.sneakGroundTicks++;
                    } else {
                        this.sneakGroundTicks = 0;
                    }

                    if (this.landing) {
                        if (this.sneakGroundTicks > 0) {
                            this.target = Math.floor(this.mc.player.getY()) + 0.03;
                        }
                        if (this.ticks - this.landingStart >= 3 || this.mc.player.isOnGround()) {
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
                        this.savedVelocity = this.mc.player.getVelocity();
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
        this.realYaw = this.mc.player.getYaw();
        this.realPitch = this.mc.player.getPitch();
        if (this.pushNext) {
            this.pushNext = false;
            this.suppressBaritoneFireworks();
            this.push(this.lockedYaw, this.lockedPitch);
            this.restoreAfterTick = true;
            this.smartLook(this.lockedYaw, this.lockedPitch, true);
        } else {
            float aimYaw = this.realYaw;
            float aimPitch = this.realPitch;
            double speed = this.mc.player.getVelocity().horizontalLength() * 20.0;
            if (this.pushReady(speed, 50L) && this.planColumn(this.mc.player.getY()) && this.paperWindowOk(60L)) {
                double after = glideStep(this.mc.player.getVelocity().add(pushVector(aimYaw, aimPitch, this.pushStrength)), aimYaw, aimPitch)
                    .horizontalLength();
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
        if (this.mc.player.hasVehicle() || this.mc.player.isTouchingWater()) {
            this.stopForceForward();
            return;
        }

        if (!this.mc.player.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) {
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
            if (this.mc.player.isOnGround()) {
                if (this.findItems() == null) {
                    this.stopForceForward();
                    return;
                }

                boolean moving = this.mc.player.getVelocity().horizontalLength() > 0.04;
                if (this.takeoffWalkTicks < TAKEOFF_MIN_WALK_TICKS
                    || !moving && this.takeoffWalkTicks < TAKEOFF_WALK_TICKS) {
                    this.forcingForward = true;
                    this.takeoffWalkTicks++;
                    return;
                }

                this.forcingForward = false;
                this.takeoffWalkTicks = 0;
                this.airborneTicks = 0;
                this.mc.player.jump();
            } else if (!this.mc.player.isTouchingWater() && !this.mc.player.hasVehicle()) {
                if (++this.airborneTicks >= 2) {
                    if (this.mc.player.checkGliding()) {
                        this.mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(this.mc.player, Mode.START_FALL_FLYING));
                        this.target = this.mc.player.getY() + 30.0;
                    }
                }
            }
        }
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (event.type == MovementType.SELF) {
            if (this.hovering) {
                ((IVec3d)event.movement).meteor$set(0.0, 0.0, 0.0);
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
            if (event.packet instanceof TeleportConfirmC2SPacket) {
                this.teleportAnswer = true;
            } else if (this.teleportAnswer && event.packet instanceof PlayerMoveC2SPacket packet && packet.changesPosition()) {
                this.teleportAnswer = false;
                this.answerSending = true;
                return;
            }

            if (this.hovering && !this.burstAfterTick && event.packet instanceof PlayerMoveC2SPacket packet) {
                if (packet.changesPosition()) {
                    this.sendNested(
                        event,
                        new LookAndOnGround(
                            packet.getYaw(this.mc.player.getYaw()),
                            packet.getPitch(this.mc.player.getPitch()),
                            packet.isOnGround(),
                            packet.horizontalCollision()
                        )
                    );
                }

                event.cancel();
            } else if (event.packet instanceof PlayerInteractItemC2SPacket || event.packet instanceof PlayerInteractBlockC2SPacket) {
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
        this.mc.getNetworkHandler().sendPacket(packet);
        event.packet = outer;
        event.setCancelled(cancelled);
    }

    @EventHandler(
        priority = 300
    )
    private void onSendTickEnd(Send event) {
        if (event.packet instanceof ClientTickEndC2SPacket && !this.tickEndReleasing && this.mc.player != null && this.burstAfterTick) {
            event.cancel();
            this.tickEndHeld = true;
        }
    }

    private void releaseTickEnd() {
        if (this.tickEndHeld) {
            this.tickEndHeld = false;
            if (this.mc.getNetworkHandler() != null) {
                this.tickEndReleasing = true;

                try {
                    this.mc.getNetworkHandler().sendPacket(ClientTickEndC2SPacket.INSTANCE);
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
        if (this.mc.player != null && this.mc.world != null) {
            if (event.packet instanceof PlayerMoveC2SPacket packet) {
                if (packet.changesLook()) {
                    this.sentYaw = packet.getYaw(0.0F);
                    this.sentPitch = packet.getPitch(0.0F);
                }

                if (this.answerSending) {
                    this.answerSending = false;
                    if (packet.changesPosition()) {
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
        if (event.packet instanceof PlayerPositionLookS2CPacket packet) {
            this.setbackSeen = true;
            // Step 2: on a set-back (Grim answers with a negative teleport id), drop the
            // ghost/water in flight and take the anchor back at once, in the packet handler,
            // not on the next tick. A normal server TP (positive id) is left alone.
            if (!event.isCancelled() && packet.teleportId() < 0 && this.isActive()) {
                this.onSetBack();
            }
        }
    }

    private void onSetBack() {
        // The event runs on the netty thread: every player/world/rotation touch goes back on the main thread.
        if (this.mc.isOnThread()) {
            this.cleanAfterSetBack();
        } else {
            this.mc.execute(this::cleanAfterSetBack);
        }
    }

    private void cleanAfterSetBack() {
        if (this.isActive() && this.mc.player != null && this.mc.world != null) {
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
        if (this.mc.player != null && this.mc.player.isGliding() && this.mc.player.isOnGround()) {
            this.mc.player.stopGliding();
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
        ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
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
        this.lastDurabilityRemaining = ely.getMaxDamage() - ely.getDamage();
        this.lastDurabilityMax = ely.getMaxDamage();
        return this.lastDurabilityRemaining <= ELYTRA_MIN_DURABILITY;
    }

    private boolean elytraRepaired() {
        ItemStack ely = this.elytraInPlay();
        return ely.isEmpty() || !ChestPieces.isGlider(ely) || ely.getMaxDamage() - ely.getDamage() > ELYTRA_MIN_DURABILITY;
    }

    private void postTick() {
        if (this.mc.player != null) {
            // Step 1: land and refuse to redeploy when the elytra in play is down to 30 durability.
            // Once it is that low the module dives to the ground and only then turns itself off: dropping
            // the glide at cruise height (300 by default) would be a fall, not a landing.
            boolean durable = this.durabilityLow();
            this.durabilityLanding = durable && this.isActive() && !this.mc.player.isOnGround();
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
                this.mc.player.setVelocity(this.savedVelocity);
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
                    Vec3d v = this.mc.player.getVelocity();
                    this.pushStrength = this.riptideBoost() / 20.0;
                    this.bestPush(v.x, v.y, v.z, this.plannedUp);
                    this.lockedYaw = this.plannedDirYaw + MathHelper.wrapDegrees(this.bestYaw - this.plannedDirYaw);
                    this.lockedPitch = this.bestPitch;
                } else {
                    this.lockedYaw = this.plannedAim
                        ? this.aimPush(this.mc.player.getVelocity(), this.plannedDirYaw, this.lockedPitch, this.plannedTurn)
                        : flightYaw(this.mc.player.getVelocity(), this.plannedDirYaw);
                }

                double after = glideStep(
                        this.mc.player.getVelocity().add(pushVector(this.lockedYaw, this.lockedPitch, this.riptideBoost() / 20.0)),
                        this.lockedYaw,
                        this.lockedPitch
                    )
                    .horizontalLength();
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
        Vec3d m = this.mc.player.getVelocity();
        this.pushStrength = this.riptideBoost() / 20.0;
        double s = m.horizontalLength() + (this.horizKeys ? this.pushStrength : 0.0);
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
            float yaw = this.realYaw + MathHelper.wrapDegrees(this.glideYaw(m.x, m.z) - this.realYaw);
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
                && m.horizontalLength() * 0.98 + this.pushStrength <= this.speedCap() + 1.0E-6) {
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
                    : (Math.abs(err) < 2.0 ? MathHelper.clamp(err * 0.35, -0.3, 0.2) : MathHelper.clamp(err * 0.12, -0.6, 0.5))
            );
        float pitchLimit = this.climbing != 0 ? 50.0F : 35.0F;
        double hs = Math.max(speed / 20.0, 0.5);
        float level = (float)(-Math.toDegrees(Math.asin(Math.min(1.0, 0.02 / (0.128 * hs)))));
        double gain = MathHelper.clamp(224.0 / hs, 20.0, 160.0);
        float pitch = (float)Math.max((double)(-pitchLimit), Math.min((double)(pitchLimit - 5.0F), (vy - wantVy) * gain + level));
        if (speed < 15.0) {
            pitch = Math.max(pitch, -3.0F);
        }

        float yaw = this.realYaw + moveOffset;
        boolean elytraSteer = this.pushSteering.get() == TridentFly.PushSteering.Elytra;
        boolean aimed = !elytraSteer;
        boolean turnPush = false;
        Vec3d motion = this.mc.player.getVelocity();
        if (aimed && speed > 10.0) {
            float vYaw = (float)Math.toDegrees(Math.atan2(-motion.x, motion.z));
            turnPush = (Integer)this.turnAngle.get() < 180 && Math.abs(MathHelper.wrapDegrees(yaw - vYaw)) > ((Integer)this.turnAngle.get()).intValue();
        }

        boolean constant = aimed && (Boolean)this.constantPush.get();
        boolean steadyPush = false;
        if (constant && speed > 10.0) {
            float vYaw = (float)Math.toDegrees(Math.atan2(-motion.x, motion.z));
            steadyPush = Math.abs(MathHelper.wrapDegrees(yaw - vYaw)) > 8.0F;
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
            && this.underCap(glideStep(motion.add(pushVector(pushYaw, pushPitch, this.riptideBoost() / 20.0)), pushYaw, pushPitch).horizontalLength())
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
        if (this.mc.player == null || this.mc.world == null) {
            return false;
        } else if (this.mc.player.isTouchingWater()) {
            return true;
        } else if (!this.mc.world.isRaining()) {
            return false;
        } else {
            // The server only lets rain fall where the biome accepts it and the sky is visible.
            BlockPos pos = this.mc.player.getBlockPos();
            return this.mc.world.hasRain(pos);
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
                int px = MathHelper.floor(this.mc.player.getX());
                int pz = MathHelper.floor(this.mc.player.getZ());
                int carpetY = MathHelper.floor(y - 1.889);
                if (!this.needsBucket()) {
                    this.items = found;
                    this.planDirect = false;
                    this.planCarpetY = carpetY;
                    return true;
                } else if (carpetY + 1 > this.mc.world.getTopYInclusive()) {
                    return this.why("above the build limit (y " + this.mc.world.getTopYInclusive() + ")");
                } else if (!this.mc.world.getBlockState(new BlockPos(px, carpetY + 1, pz)).isAir()) {
                    return this.why("something where the water goes");
                } else {
                    BlockPos carpetPos = new BlockPos(px, carpetY, pz);
                    BlockState carpetCell = this.mc.world.getBlockState(carpetPos);
                    if (!carpetCell.isAir()) {
                        if (!(carpetCell.getBlock() instanceof FluidBlock)
                            && carpetCell.isSideSolidFullSquare(this.mc.world, carpetPos, Direction.UP)) {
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
        ClientPlayNetworkHandler con = this.mc.getNetworkHandler();
        if (con != null && this.items != null) {
            int px = MathHelper.floor(this.mc.player.getX());
            int pz = MathHelper.floor(this.mc.player.getZ());
            this.serverSlot = this.charge.active() ? this.charge.slot : this.selectedSlot();
            ChestSwapGlide.holdPongsFor(this, 1000L);
            float useYaw = this.burstYaw();
            float usePitch = this.burstPitch();
            float wireYaw = this.rot().getSentYaw();
            float wirePitch = this.rot().getSentPitch();
            if (this.needsBucket() && !this.planDirect && this.items.block >= 0) {
                this.holdSlot(this.items.block);

                for (int i = 0; i < 11; i++) {
                    con.sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, GrimUtils.nextGhostSequence(), useYaw, usePitch));
                }

                BlockPos cell = new BlockPos(px, this.planCarpetY, pz);
                con.sendPacket(
                    new PlayerInteractBlockC2SPacket(
                        Hand.MAIN_HAND,
                        new BlockHitResult(new Vec3d(px + 0.5, this.planCarpetY + 1, pz + 0.5), Direction.UP, cell, false),
                        GrimUtils.nextGhostSequence()
                    )
                );
            }

            // In rain (or on a dry-capable connection) the game's own riptide counts: the trident alone is enough.
            if (this.needsBucket() && this.items.bucket >= 0) {
                this.holdSlot(this.items.bucket);
                con.sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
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
        if (this.mc.player == null || this.mc.world == null) {
            return;
        }

        if (this.items == null) {
            this.items = this.hotbarItems();
        }

        if (this.items == null) {
            return;
        }

        ClientPlayNetworkHandler con = this.mc.getNetworkHandler();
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
                    con.sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
                }

                this.holdSlot(trident);
                con.sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, GrimUtils.nextGhostSequence(), wireYaw, wirePitch));
                this.charge.sendRelease();
            }
            float strength = EnchantmentHelper.getTridentSpinAttackStrength(this.mc.player.getInventory().getStack(trident), this.mc.player);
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

            this.mc.player.addVelocity(x * multiplier, vyAdd, z * multiplier);
            this.lastPushTick = this.ticks;
            this.lastPushMs = System.currentTimeMillis();
            this.tPushLanded++;
            this.dbg(
                String.format(
                    "trident-fly: push %.2f at y %.3f, %.1f b/s",
                    strength,
                    this.mc.player.getY(),
                    this.mc.player.getVelocity().horizontalLength() * 20.0
                )
            );
        }
    }

    public boolean pushKitReady() {
        return this.mc.player != null && this.mc.world != null && this.hotbarItems() != null;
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
        PlayerInventory inv = this.mc.player.getInventory();

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.TRIDENT)) {
            } else if (stack.isOf(Items.WATER_BUCKET) && bucket < 0) {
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

        double limit = this.mc.world.getTopYInclusive() - 2.0;
        return Math.min(wanted, limit) + 0.03;
    }

    private double terrainTopAhead(float yaw) {
        double rad = Math.toRadians(yaw);
        double dx = -Math.sin(rad);
        double dz = Math.cos(rad);
        double y = this.mc.player.getY();
        int from = MathHelper.floor(y) - 1;
        int top = this.mc.world.getTopYInclusive();
        double best = 0.0;

        for (int d = 4; d <= 12; d += 4) {
            int bx = MathHelper.floor(this.mc.player.getX() + dx * d);
            int bz = MathHelper.floor(this.mc.player.getZ() + dz * d);

            for (int by = Math.min(top, from + 24); by >= from; by--) {
                BlockPos pos = new BlockPos(bx, by, bz);
                BlockState state = this.mc.world.getBlockState(pos);
                if (!state.isAir()) {
                    VoxelShape shape = state.getCollisionShape(this.mc.world, pos);
                    if (!shape.isEmpty()) {
                        best = Math.max(best, by + shape.getMax(Axis.Y) + 2.0);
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
            v *= MathHelper.clamp((double)clear / (double)CLIMB_SLOW_BLOCKS, 0.2, 1.0);
        }

        return v;
    }

    private double diveVy(double y) {
        double v = this.diveSpeed.get() / 20.0;
        double ground = this.groundBelow(y);
        if (ground < (double)DIVE_SLOW_BLOCKS) {
            v *= MathHelper.clamp(ground / (double)DIVE_SLOW_BLOCKS, 0.15, 1.0);
        }

        if (ground <= 1.0) {
            v = Math.min(v, 0.06);
        }

        return v;
    }

    private int clearAbove(double y) {
        int px = MathHelper.floor(this.mc.player.getX());
        int pz = MathHelper.floor(this.mc.player.getZ());
        int start = MathHelper.floor(y + 1.8);
        int top = this.mc.world.getTopYInclusive();

        for (int i = 0; i < CLIMB_SLOW_BLOCKS; i++) {
            int by = start + i;
            if (by > top) {
                return i;
            }

            BlockPos pos = new BlockPos(px, by, pz);
            if (!this.mc.world.getBlockState(pos).getCollisionShape(this.mc.world, pos).isEmpty()) {
                return i;
            }
        }

        return CLIMB_SLOW_BLOCKS;
    }

    private double groundBelow(double y) {
        int px = MathHelper.floor(this.mc.player.getX());
        int pz = MathHelper.floor(this.mc.player.getZ());
        int start = MathHelper.floor(y - 0.05);

        for (int i = 0; i <= DIVE_SLOW_BLOCKS; i++) {
            int by = start - i;
            BlockPos pos = new BlockPos(px, by, pz);
            BlockState state = this.mc.world.getBlockState(pos);
            if (!state.isAir()) {
                VoxelShape shape = state.getCollisionShape(this.mc.world, pos);
                if (!shape.isEmpty()) {
                    double top = by + shape.getMax(Axis.Y);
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
        return this.mc.player.getVelocity().horizontalLength() * 20.0 >= (double)this.cruiseSpeed.get() * 0.85;
    }

    private int pickWeakTrident() {
        PlayerInventory inv = this.mc.player.getInventory();
        int strong = this.pickTrident();
        if (strong < 0) {
            return -1;
        }

        float strongStrength = EnchantmentHelper.getTridentSpinAttackStrength(inv.getStack(strong), this.mc.player);
        int weak = -1;
        float weakStrength = Float.MAX_VALUE;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.TRIDENT)) {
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
            float best = EnchantmentHelper.getTridentSpinAttackStrength(this.mc.player.getInventory().getStack(slot), this.mc.player);
            return best > 0.0F ? best * 20.0F : 60.0;
        }
    }

    private int pickTrident() {
        PlayerInventory inv = this.mc.player.getInventory();
        int best = -1;
        float bestStrength = 0.0F;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.TRIDENT)) {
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
            return stack.isOf(Items.WATER_BUCKET)
                ? false
                : item.getBlock().getDefaultState().isFullCube(this.mc.world, BlockPos.ORIGIN);
        } else {
            return false;
        }
    }

    private TridentFly.Items_ findItems() {
        PlayerInventory inv = this.mc.player.getInventory();
        int trident = this.pickTrident();
        int bucket = -1;
        int useItem = -1;
        int block = -1;

        // kit-from-inventory: draw whatever the hotbar lacks from the inventory,
        // silently (SILENT_ALT), without opening it. DeepSwapManager masks the
        // original stacks in the hotbar and restores them on deactivate.
        if ((Boolean)this.kitFromInventory.get() && BepSettings.deepSwap()) {
            // The kit sits below every other caller (20 to 35), so a flight never starves them: the
            // manager evicts the kit first and the next tick stages it again.
            if (trident < 0) {
                trident = DeepSwapManager.getInstance().reach(this.kitTridentOwner, stack -> stack.isOf(Items.TRIDENT), 12, 20, true);
            }

            if (bucket < 0 && this.needsBucket()) {
                bucket = DeepSwapManager.getInstance().reach(this.kitBucketOwner, stack -> stack.isOf(Items.WATER_BUCKET), 11, 20, true);
            }

            if (useItem < 0 && (Boolean)this.useTrick.get()) {
                useItem = DeepSwapManager.getInstance().reach(this.kitUseItemOwner, this::isUseTrickItem, 10, 20, true);
            }

            if (block < 0 && this.needsBucket()) {
                block = DeepSwapManager.getInstance().reach(this.kitBlockOwner, this::fakeBlockItem, 9, 20, true);
            }
        }

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.TRIDENT)) {
            } else if (stack.isOf(Items.WATER_BUCKET) && bucket < 0) {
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
        DeepSwapManager manager = DeepSwapManager.getInstance();
        manager.restoreNow(this.kitTridentOwner);
        manager.restoreNow(this.kitBucketOwner);
        manager.restoreNow(this.kitUseItemOwner);
        manager.restoreNow(this.kitBlockOwner);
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

    private void trackSentMove(PlayerMoveC2SPacket packet) {
        long now = System.currentTimeMillis();
        boolean due = this.sentFloating && this.ticksSinceSure(now) >= 40.0;
        double dy = 0.0;
        if (packet.changesPosition()) {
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
        int x0 = MathHelper.floor(x - 0.3625);
        int x1 = MathHelper.floor(x + 0.3625);
        int z0 = MathHelper.floor(z - 0.3625);
        int z1 = MathHelper.floor(z + 0.3625);
        int y0 = MathHelper.floor(y - 0.6125);
        int y1 = MathHelper.floor(y + 1.8625);
        Mutable pos = new Mutable();

        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    pos.set(bx, by, bz);
                    if (!this.mc.world.getBlockState(pos).isAir()) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean realGroundWithin(double x, double y, double z, double depth) {
        int x0 = MathHelper.floor(x - 0.3);
        int x1 = MathHelper.floor(x + 0.3);
        int z0 = MathHelper.floor(z - 0.3);
        int z1 = MathHelper.floor(z + 0.3);
        int y0 = MathHelper.floor(y - depth - 1.0);
        int y1 = MathHelper.floor(y);
        Mutable pos = new Mutable();

        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                for (int by = y1; by >= y0; by--) {
                    pos.set(bx, by, bz);
                    BlockState state = this.mc.world.getBlockState(pos);
                    if (!state.isAir()) {
                        VoxelShape shape = state.getCollisionShape(this.mc.world, pos);
                        if (!shape.isEmpty()) {
                            double top = by + shape.getMax(Axis.Y);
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
        if (this.mc.player != null && this.mc.world != null) {
            Vec3d v = this.mc.player.getVelocity();
            double len = v.horizontalLength();
            double ahead = MathHelper.clamp(len * 16.0, 24.0, 48.0);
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
        return this.mc.world.getChunkManager().isChunkLoaded(MathHelper.floor(x) >> 4, MathHelper.floor(z) >> 4);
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
            Vec3d eye = this.mc.player.getEyePos();
            Vec3d end = eye.add(Vec3d.fromPolar(this.lockedPitch, this.lockedYaw).multiply(6.0));
            BlockHitResult hit = this.mc.world.raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.SOURCE_ONLY, this.mc.player));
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

    private float bandSeekPitch(Vec3d m, double y, float yaw) {
        float best = Float.NaN;
        double bestOff = Double.MAX_VALUE;

        for (int k = MathHelper.floor(y) - 3; k <= MathHelper.floor(y) + 4; k++) {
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

    private static Vec3d glideStep(Vec3d v, float yaw, float pitch) {
        double pr = Math.toRadians(pitch);
        Vec3d look = Vec3d.fromPolar(pitch, yaw);
        double hl = Math.sqrt(look.x * look.x + look.z * look.z);
        double hs = v.horizontalLength();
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

    private static float flightYaw(Vec3d v, float near) {
        if (v.horizontalLength() < 0.3) {
            return near;
        } else {
            float off = MathHelper.wrapDegrees(velYaw(v.x, v.z) - near);
            return Math.abs(off) > 90.0F ? near : near + off;
        }
    }

    private static float flightPitch(Vec3d v) {
        double hs = v.horizontalLength();
        return hs < 0.3 ? 0.0F : (float)MathHelper.clamp(-Math.toDegrees(Math.atan2(v.y, hs)), -35.0, 0.0);
    }

    private float climbPushPitch(double vy) {
        double vyAtPush = (vy - 0.08) * 0.98;
        double sin = MathHelper.clamp((1.0 - vyAtPush) / (this.riptideBoost() / 20.0), 0.0, Math.sin(Math.toRadians(35.0)));
        return (float)(-Math.toDegrees(Math.asin(sin)));
    }

    private float aimPush(Vec3d v, float dirYaw, float pitch, boolean turn) {
        double strength = this.riptideBoost() / 20.0;
        float best = dirYaw;
        double bestCost = Double.MAX_VALUE;

        for (int pass = 0; pass < 2; pass++) {
            float from = pass == 0 ? dirYaw - 180.0F : best - 1.0F;
            float step = pass == 0 ? 1.0F : 0.1F;
            int count = pass == 0 ? 360 : 21;

            for (int i = 0; i < count; i++) {
                float yaw = from + i * step;
                Vec3d after = glideStep(v.add(pushVector(yaw, pitch, strength)), yaw, pitch);
                double spd = after.horizontalLength();
                double err = Math.abs(MathHelper.wrapDegrees(velYaw(after.x, after.z) - dirYaw));
                double speedCost = turn && this.constantPush.get() ? -15.0 * spd : -3.0 * spd;
                double c = err + 80.0 * Math.max(0.0, 1.5 - spd) + speedCost;
                if (c < bestCost) {
                    bestCost = c;
                    best = yaw;
                    this.lastAimSpeed = spd;
                }
            }
        }

        return dirYaw + MathHelper.wrapDegrees(best - dirYaw);
    }

    private static float velYaw(double x, double z) {
        return (float)Math.toDegrees(Math.atan2(-x, z));
    }

    private boolean pushPathClear(Vec3d v, float yaw, float pitch) {
        Vec3d after = v.add(pushVector(yaw, pitch, this.riptideBoost() / 20.0));
        double len = after.length();
        if (len < 0.001) {
            return true;
        } else {
            Vec3d dir = after.multiply(1.0 / len);
            double dist = len * 20.0 + 4.0;
            Box box = this.mc.player.getBoundingBox();
            double cx = (box.minX + box.maxX) / 2.0;
            double cz = (box.minZ + box.maxZ) / 2.0;

            for (double fy : new double[]{box.minY + 0.05, box.maxY - 0.05}) {
                Vec3d from = new Vec3d(cx, fy, cz);
                BlockHitResult hit = this.mc
                    .world
                    .raycast(
                        new RaycastContext(from, from.add(dir.multiply(dist)), ShapeType.COLLIDER, FluidHandling.NONE, this.mc.player)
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
            TridentFly.this.mc.getNetworkHandler().sendPacket(
                new PlayerInteractItemC2SPacket(
                    Hand.MAIN_HAND,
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
                    TridentFly.this.mc.options.useKey.setPressed(false);
                }
            }
        }

        private void clearClientUse() {
            this.releaseKey();
            if (TridentFly.this.mc.player != null) {
                // clearActiveItem drops the local use without onStoppedUsing: stopUsingItem would run the
                // trident's client-side riptide prediction a second time on top of the push sent here.
                TridentFly.this.mc.player.clearActiveItem();
            }
        }

        void sendRelease() {
            if (TridentFly.this.mc.getNetworkHandler() != null) {
                this.releasing = true;
                try {
                    TridentFly.this.mc.getNetworkHandler()
                        .sendPacket(new PlayerActionC2SPacket(Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, Direction.DOWN));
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
                if (selected != tridentSlot && !TridentFly.this.riptideTrident(TridentFly.this.mc.player.getInventory().getStack(selected))) {
                    decoy = selected;
                }

                for (int i = 0; decoy < 0 && i < 9; i++) {
                    if (i != tridentSlot && !TridentFly.this.riptideTrident(TridentFly.this.mc.player.getInventory().getStack(i))) {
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
            if (TridentFly.this.mc.getNetworkHandler() != null && TridentFly.this.mc.player != null) {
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
                TridentFly.this.mc.player.setCurrentHand(Hand.MAIN_HAND);
                if (!TridentFly.this.mc.player.isUsingItem()) {
                    return;
                }
            }

            this.useKeyForced = true;
            if (!TridentFly.this.mc.options.useKey.isPressed()) {
                TridentFly.this.mc.options.useKey.setPressed(true);
            }
        }

        private void onSend(Send event) {
            if (event.packet instanceof PlayerActionC2SPacket packet
                && packet.getAction() == Action.RELEASE_USE_ITEM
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
            if (this.active && event.packet instanceof ClientTickEndC2SPacket) {
                this.tickEnds++;
            }
        }

        private void onPre(Pre event) {
            if (TridentFly.this.mc.player == null || TridentFly.this.mc.world == null) {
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

    private static Vec3d pushVector(float yaw, float pitch, double strength) {
        double y = Math.toRadians(yaw);
        double p = Math.toRadians(pitch);
        return new Vec3d(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)).multiply(strength);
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
