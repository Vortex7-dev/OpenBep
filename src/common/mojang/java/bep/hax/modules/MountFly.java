package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimPigStack;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.MountPathing;
import bep.hax.util.ViaProtocolUtil;
import bep.hax.util.printer.AirPlaceExecutor;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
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
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.AutoWalk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class MountFly extends Module {
    private static final double FLOAT_THRESHOLD = 0.03125;
    private static final double DIP = 0.0625;
    private static final int DIP_TICKS = 2;
    private static final long FLOAT_RESET_MS = 2000L;
    private static final float PATH_TURN = 8.0F;
    private static final double ICE_LIFT = 1.0 / 32.0;
    private static final int ICE_RELAY_TICKS = 5;
    /** Ticks a road cell may stay unconfirmed before it is dropped: the server is not taking it. */
    private static final int ICE_CELL_EXPIRE = 200;
    private static final int ICE_SWAP_PRIORITY = 35;
    private static final int ICE_SWAP_RELEASE_TICKS = 2;
    private static final int ICE_ANTI_KICK_DEFAULT = 40;
    private static final int ICE_STEP_TICKS = 2;
    private static final double ICE_STEP_RATE = 0.25;
    private static final double ICE_STEP_EASE = 0.5;
    private static final int ICE_CLIMB_BUCKETS = 2;
    private static final double ICE_CHUNK_EASE = 0.6;
    private static final double RIPTIDE_HOP_BOOST = 1.1;
    private static final double RIPTIDE_HOP_PUSH = 0.28;
    private static final double RIPTIDE_HOP_LIFT = 0.12;
    private static final int RIPTIDE_CHARGE_TICKS = 10;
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
            new EnumSetting.Builder<MountFly.Bypass>()
                .name("bypass")
                .description(
                    "What covers the flight. NaN: sends NaN steering input through ViaFabricPlus's legacy steer packet, mobs only (needs a 1.21.1 or lower target). PigStack: boats only, on any protocol. Flies only while a mob in your boat carries a rider (a saddled pig with a second player on it), at about 2 blocks per tick whatever speed is set, and leaves the boat to vanilla without that stack. None: no cover."
                )
                .defaultValue(MountFly.Bypass.NaN)
                .onChanged(value -> {
                    this.resetNan();
                    this.resetStack();
                    this.resetRiptide();
                    this.resetIce();
                })
                .build()
        );
    private final Setting<Integer> nanDelay = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                    .name("nan-delay"))
                                .description("Ordinary input ticks between NaN inputs."))
                            .defaultValue(0))
                        .range(0, 20)
                        .sliderRange(0, 20)
                        .visible(() -> this.bypass.get() == MountFly.Bypass.NaN))
                    .onChanged(value -> this.resetNan()))
                .build()
        );
    private final Setting<Double> maxClimb = this.sgGeneral
        .add(
            new DoubleSetting.Builder().name("max-climb")
                .description("Riptide mode: blocks a jump climbs and how far the look pitch can climb per tick.")
                .defaultValue(1.0)
                .range(0.1, 3.0)
                .sliderRange(0.1, 3.0)
                .visible(() -> this.bypass.get() == MountFly.Bypass.Riptide)
                .build()
        );
    private final Setting<Integer> slowInterval = this.sgGeneral
        .add(
            new IntSetting.Builder().name("slow-interval")
                .description(
                    "Riptide mode: extra ticks to wait after a dash before the next charge while holding S (total between two dashes = this value + 10 charge ticks)."
                )
                .defaultValue(10)
                .range(2, 40)
                .sliderRange(2, 40)
                .visible(() -> this.bypass.get() == MountFly.Bypass.Riptide)
                .build()
        );
    private final Setting<Boolean> noFall = this.sgGeneral
        .add(
            new BoolSetting.Builder().name("no-fall")
                .description("Riptide mode: clears fall distance so the mount lands without fall damage.")
                .defaultValue(true)
                .visible(() -> this.bypass.get() == MountFly.Bypass.Riptide)
                .build()
        );
    private final Setting<MountFly.RiptideVertical> vertical = this.sgGeneral
        .add(
            new EnumSetting.Builder<MountFly.RiptideVertical>().name("vertical")
                .description("Riptide mode: Keys climbs with jump and descends with sprint; Look follows the camera pitch.")
                .defaultValue(MountFly.RiptideVertical.Keys)
                .visible(() -> this.bypass.get() == MountFly.Bypass.Riptide)
                .build()
        );
    private final Setting<Boolean> iceHops = this.sgGeneral
        .add(
            new BoolSetting.Builder().name("ice-hops")
                .description(
                    "Riptide mode: on a horse, donkey, mule or camel with ice in the hotbar, level flight pushes from ice pads only the anticheat sees, so each dash goes straight ahead and every hop adds a push. Climbs and descents fly as before."
                )
                .defaultValue(true)
                .visible(() -> this.bypass.get() == MountFly.Bypass.Riptide)
                .build()
        );
    private final Setting<MountFly.IceBoatMode> boatMode = this.sgGeneral
        .add(
            new EnumSetting.Builder<MountFly.IceBoatMode>().name("boat-mode")
                .description("IceRoad mode: Fast places one air block per tick at a higher speed, Quiet lays a continuous road. Fast is the default; 'packet-limit' paces Quiet only.")
                .defaultValue(MountFly.IceBoatMode.Fast)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Integer> fastSpeed = this.sgGeneral
        .add(
            new IntSetting.Builder().name("fast-speed")
                .description("IceRoad mode: boat speed in blocks per second in Fast mode.")
                .defaultValue(73)
                .range(10, 80)
                .sliderRange(10, 80)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Integer> quietSpeed = this.sgGeneral
        .add(
            new IntSetting.Builder().name("quiet-speed")
                .description("IceRoad mode: boat speed in blocks per second in Quiet mode.")
                .defaultValue(36)
                .range(10, 40)
                .sliderRange(10, 40)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Integer> packetLimit = this.sgGeneral
        .add(
            new IntSetting.Builder().name("packet-limit")
                .description("IceRoad mode: placement packets per second, spread over the road segment each tick.")
                .defaultValue(150)
                .range(40, 200)
                .sliderRange(40, 200)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<MountFly.IceSteer> steer = this.sgGeneral
        .add(
            new EnumSetting.Builder<MountFly.IceSteer>().name("steer")
                .description("IceRoad mode: Smooth turns heading with A/D and cancels speed when keys are released; Keys keeps vanilla boat steering.")
                .defaultValue(MountFly.IceSteer.Smooth)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Double> turnRate = this.sgGeneral
        .add(
            new DoubleSetting.Builder().name("turn-rate")
                .description("IceRoad mode: degrees the heading turns each tick while holding A or D in Smooth steering.")
                .defaultValue(30.0)
                .range(5.0, 90.0)
                .sliderRange(5.0, 90.0)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Integer> roadWidth = this.sgGeneral
        .add(
            new IntSetting.Builder().name("road-width")
                .description("IceRoad mode: width in blocks of the ice road under and ahead of the boat.")
                .defaultValue(1)
                .range(1, 3)
                .sliderRange(1, 3)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Integer> antiKickDelay = this.sgGeneral
        .add(
            new IntSetting.Builder().name("anti-kick-delay")
                .description("IceRoad mode: ticks between two anti-kick lifts of 1/32 block. 40 is the closest spacing the anticheat accepts over a long ride.")
                .defaultValue(ICE_ANTI_KICK_DEFAULT)
                .range(10, 120)
                .sliderRange(10, 120)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
                .build()
        );
    private final Setting<Boolean> antiKick = this.sgGeneral
        .add(
            new BoolSetting.Builder().name("anti-kick")
                .description("IceRoad mode: every 'anti-kick-delay' ticks lifts the boat by 1/32 block, then lowers it again.")
                .defaultValue(true)
                .visible(() -> this.bypass.get() == MountFly.Bypass.IceRoad)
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
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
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
    private int riptideCooldown;
    private boolean riptideCharging;
    private int riptideChargeTicks;
    private int riptideChargeSlot = -1;
    private int riptideReturnSlot = -1;
    private boolean riptideUseKeyWasPressed;
    private boolean riptideWasWet;
    private Vec3 riptideVelocity = Vec3.ZERO;
    private boolean riptideDriving;
    private float iceHeading;
    private boolean iceHeadingSet;
    private final Deque<MountFly.IceRoadCell> roadCells = new ArrayDeque<>();
    private final Set<Long> roadPending = new HashSet<>();
    private Vec3 iceVelocity = Vec3.ZERO;
    private int iceTicks;
    private int iceAntiKickTicks;
    private boolean iceAntiKickRaised;
    private int iceStepTicks;
    private int iceStepDirection;
    private String iceStatus;
    private boolean riptideHopArmed;
    private boolean riptideHopPending;
    private long riptideHopUntil;
    private static final List<VoxelShape> NO_SHAPES = List.of();
    private AutoWalk autoWalk;
    private Setting<AutoWalk.Mode> autoWalkMode;
    private Setting<AutoWalk.Direction> autoWalkDirection;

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
        return drivesVehicle()
            && module.bypass.get() != MountFly.Bypass.PigStack
            && !(module.bypass.get() == MountFly.Bypass.IceRoad && module.steer.get() == MountFly.IceSteer.Keys);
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
        this.resetRiptide();
        this.resetIce();
        this.lastDescent = System.currentTimeMillis();
        this.dipTicks = 0;
    }

    public void onDeactivate() {
        this.resetNan();
        this.resetStack();
        this.resetRiptide();
        this.resetIce();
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

    private void resetRiptide() {
        this.riptideCooldown = 0;
        this.riptideVelocity = Vec3.ZERO;
        this.riptideDriving = false;
        this.riptideHopArmed = false;
        this.riptideHopPending = false;
        this.riptideHopUntil = 0L;
        this.riptideWasWet = false;
        this.cancelRiptideCharge();
    }

    private void resetIce() {
        this.iceHeading = 0.0F;
        this.iceHeadingSet = false;
        this.clearRoad();
        this.iceVelocity = Vec3.ZERO;
        this.iceTicks = 0;
        this.iceAntiKickTicks = 0;
        this.iceAntiKickRaised = false;
        this.iceStepTicks = 0;
        this.iceStepDirection = 0;
        this.iceStatus = null;
    }

    @EventHandler
    private void onPreTick(Pre event) {
        MountPathing.tick();
        Entity mount = this.mc.player == null ? null : this.mc.player.getVehicle();
        if (this.bypass.get() == MountFly.Bypass.Riptide) {
            this.tickRiptide(mount);
        } else if (this.bypass.get() == MountFly.Bypass.IceRoad) {
            this.tickIceRoad(mount);
        }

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
        this.resetRiptide();
        this.resetIce();
        MountPathing.stop();
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        this.resetNan();
        this.resetStack();
        this.resetRiptide();
        this.resetIce();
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
        if (this.bypass.get() == MountFly.Bypass.IceRoad && event.packet instanceof ClientboundBlockUpdatePacket update) {
            if (!update.getBlockState().isAir()) {
                this.confirmRoadCell(update.getPos());
            }
        }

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

    private void holdMountSlot(int slot) {
        if (this.mc.player == null || this.mc.getConnection() == null) {
            return;
        }

        InventoryManager manager = InventoryManager.getInstance();
        if (manager.getServerSlot() != slot) {
            manager.forceSlot(slot);
        }

        if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != slot) {
            ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(slot);
        }
    }

    private int findRiptideTrident() {
        Inventory inventory = this.mc.player.getInventory();
        int best = -1;
        float bestStrength = 0.0F;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.TRIDENT)) {
                float strength = EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player);
                if (strength > bestStrength) {
                    bestStrength = strength;
                    best = i;
                }
            }
        }

        if (best < 0 && BepSettings.deepSwap()) {
            int reached = DeepSwapManager.getInstance()
                .reach(
                    this,
                    stack -> stack.is(Items.TRIDENT) && EnchantmentHelper.getTridentSpinAttackStrength(stack, this.mc.player) > 0.0F,
                    40,
                    20,
                    true
                );
            if (reached >= 0) {
                best = reached;
            }
        }

        return best;
    }

    private boolean hasWaterBucket() {
        Inventory inventory = this.mc.player.getInventory();

        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(Items.WATER_BUCKET)) {
                return true;
            }
        }

        return false;
    }

    private boolean hasBlockInHotbar() {
        Inventory inventory = this.mc.player.getInventory();

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof BlockItem item && !stack.is(Items.WATER_BUCKET)) {
                BlockState state = item.getBlock().defaultBlockState();
                if (state.isCollisionShapeFullBlock(this.mc.level, BlockPos.ZERO) && state.getFluidState().isEmpty()) {
                    return true;
                }
            }
        }

        return false;
    }

    private void tickRiptide(Entity mount) {
        if (!this.isActive()
            || this.mc.player == null
            || this.mc.level == null
            || !(mount instanceof LivingEntity)
            || !drivable(mount)) {
            this.abortRiptide();
            return;
        }

        if ((Boolean)this.noFall.get()) {
            this.mc.player.fallDistance = 0.0;
            mount.fallDistance = 0.0;
        }

        // Wet first: without it the kit is never read, so the block check waits for a trident.
        boolean wet = this.mc.level.isRainingAt(this.mc.player.blockPosition())
            || ViaProtocolUtil.atMost(ViaProtocolUtil.PROTOCOL_1_21_1) && this.hasWaterBucket();
        // Tell the rider the moment the rain starts to ease, while there is still time to land.
        if (this.riptideWasWet && !wet) {
            this.warning("The rain is easing: land before it stops.", new Object[0]);
        }

        this.riptideWasWet = wet;
        int tridentSlot = -1;
        if (wet) {
            tridentSlot = this.findRiptideTrident();
            if (tridentSlot >= 0 && !this.hasBlockInHotbar()) {
                tridentSlot = -1;
            }
        }
        if (tridentSlot < 0) {
            this.abortRiptide();
            return;
        }

        // The release tick cannot place anything: SwapManager refuses a swap while that tick's
        // release packet is in flight, so the pad and the boost land on the first clear tick.
        if (this.riptideHopPending) {
            this.riptideHopPending = false;
            if (this.armRiptideHop(mount)) {
                // The pad's friction carries the dash from here: the boost starts where the pad is.
                this.riptideVelocity = this.riptideVelocity.scale(RIPTIDE_HOP_BOOST);
                mount.setDeltaMovement(this.riptideVelocity);
            }
        }

        if (this.riptideCooldown > 0) {
            this.riptideCooldown--;
        }

        boolean slow = this.mc.player.input.keyPresses.backward();
        if (this.riptideCharging) {
            if (this.riptideChargeSlot == tridentSlot) {
                this.continueRiptideCharge(mount, tridentSlot, slow);
                return;
            }

            this.cancelRiptideCharge();
        }

        if (this.riptideCooldown <= 0) {
            this.beginRiptideCharge(tridentSlot);
        }
    }

    private void beginRiptideCharge(int tridentSlot) {
        if (this.mc.player == null || this.mc.getConnection() == null) {
            return;
        }

        this.riptideReturnSlot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
        this.holdMountSlot(tridentSlot);
        this.riptideCharging = true;
        this.riptideChargeTicks = 0;
        this.riptideChargeSlot = tridentSlot;
        if (this.mc.options != null) {
            this.riptideUseKeyWasPressed = this.mc.options.keyUse.isDown();
            this.mc.options.keyUse.setDown(true);
        }

        this.mc.getConnection()
            .send(
                new ServerboundUseItemPacket(
                    InteractionHand.MAIN_HAND, GrimUtils.nextGhostSequence(), this.mc.player.getYRot(), this.mc.player.getXRot()
                )
            );
        this.prepareClientUse();
    }

    private void continueRiptideCharge(Entity mount, int tridentSlot, boolean slow) {
        if (this.mc.player == null || this.mc.getConnection() == null) {
            this.cancelRiptideCharge();
            return;
        }

        this.holdMountSlot(tridentSlot);
        this.prepareClientUse();
        if (++this.riptideChargeTicks >= RIPTIDE_CHARGE_TICKS) {
            this.releaseRiptide(mount, tridentSlot, slow);
        }
    }

    private void prepareClientUse() {
        if (this.mc.options != null && !this.mc.options.keyUse.isDown()) {
            this.mc.options.keyUse.setDown(true);
        }

        if (this.mc.player != null && !this.mc.player.isUsingItem()) {
            this.mc.player.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    private void releaseRiptide(Entity mount, int tridentSlot, boolean slow) {
        if (this.mc.getConnection() != null) {
            this.holdMountSlot(tridentSlot);
            this.mc.getConnection()
                .send(new ServerboundPlayerActionPacket(Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
        }

        this.riptideCharging = false;
        this.riptideChargeTicks = 0;
        this.riptideChargeSlot = -1;
        this.finishRiptideUse();
        if (this.mc.player == null || this.mc.level == null) {
            this.stopRiptide();
            return;
        }

        Vec3 dash = this.riptideDash(this.mc.player, tridentSlot);
        mount.setYRot(this.mc.player.getYRot());
        mount.setXRot(this.mc.player.getXRot());
        // The pad and the arm wait one tick: changing the held slot in this one cancels the trident
        // charge server-side, and the release packet just sent is a swap conflict of its own.
        this.riptideHopPending = true;
        mount.setDeltaMovement(dash);
        this.riptideVelocity = dash;
        this.riptideDriving = true;
        // slow-interval is extra wait on top of the 10 charge ticks: release at tick T, next charge at T + N, next release at T + N + 10.
        this.riptideCooldown = slow ? Math.max(1, (Integer)this.slowInterval.get()) : 0;
    }

    /**
     * Riptide ice-hops: on a horse, donkey, mule or camel with ice in the hotbar, a level dash is
     * pushed from a pad of ice laid under the mount a tick after the release, so the server sees a
     * support and each landing on it adds a push. Climbs and descents fly as before.
     */
    private boolean armRiptideHop(Entity mount) {
        if (!(Boolean)this.iceHops.get() || !(mount instanceof AbstractHorse)) {
            this.riptideHopArmed = false;
            return false;
        }

        double pitch = this.mc.player.getXRot();
        boolean level = Math.abs(pitch) < 15.0
            && !this.mc.options.keyJump.isDown()
            && !this.mc.options.keySprint.isDown();
        int iceSlot = this.findIceSlot();
        if (!level || iceSlot < 0) {
            this.riptideHopArmed = false;
            return false;
        }

        // The pad has to exist on the server, not only in the anticheat's idea of the move: a dash
        // from thin air is a dash the server rubber-bands back.
        if (!this.placeIceAt(BlockPos.containing(mount.getX(), mount.getY() - 0.5, mount.getZ()), iceSlot)) {
            this.riptideHopArmed = false;
            return false;
        }

        this.riptideHopArmed = true;
        this.riptideHopUntil = System.currentTimeMillis() + 500L;
        return true;
    }

    private Vec3 riptideDash(LocalPlayer player, int tridentSlot) {
        double yawRad = Math.toRadians(player.getYRot());
        double pitchRad = Math.toRadians(player.getXRot());
        double dx = -Math.sin(yawRad) * Math.cos(pitchRad);
        double dz = Math.cos(yawRad) * Math.cos(pitchRad);
        double lookY = -Math.sin(pitchRad);
        float strength = EnchantmentHelper.getTridentSpinAttackStrength(player.getInventory().getItem(tridentSlot), player);
        double speed = 1.0 + Math.max(1.0F, strength) * 0.4;
        double climb = (Double)this.maxClimb.get();
        double vy;
        if (this.vertical.get() == MountFly.RiptideVertical.Look) {
            vy = lookY * speed;
        } else {
            boolean up = this.mc.options.keyJump.isDown();
            boolean down = this.mc.options.keySprint.isDown();
            vy = up && !down ? climb : down && !up ? -climb : 0.0;
        }

        return new Vec3(dx * speed, Mth.clamp(vy, -climb, climb), dz * speed);
    }

    private void finishRiptideUse() {
        if (this.mc.options != null) {
            this.mc.options.keyUse.setDown(this.riptideUseKeyWasPressed);
        }

        if (this.mc.player != null) {
            this.mc.player.stopUsingItem();
        }

        if (this.mc.player != null && this.riptideReturnSlot >= 0) {
            this.holdMountSlot(this.riptideReturnSlot);
        }

        this.riptideReturnSlot = -1;
    }

    private void cancelRiptideCharge() {
        if (!this.riptideCharging) {
            return;
        }

        int tridentSlot = this.riptideChargeSlot;
        if (tridentSlot >= 0 && this.mc.player != null && this.mc.getConnection() != null) {
            // Release from a slot without a Riptide trident so an early cancel cannot launch it.
            this.holdMountSlot(this.nonRiptideSlot(tridentSlot));
            this.mc.getConnection()
                .send(new ServerboundPlayerActionPacket(Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
        }

        this.riptideCharging = false;
        this.riptideChargeTicks = 0;
        this.riptideChargeSlot = -1;
        this.finishRiptideUse();
    }

    private int nonRiptideSlot(int tridentSlot) {
        if (this.mc.player != null) {
            Inventory inventory = this.mc.player.getInventory();
            for (int i = 0; i < 9; i++) {
                if (i != tridentSlot
                    && EnchantmentHelper.getTridentSpinAttackStrength(inventory.getItem(i), this.mc.player) <= 0.0F) {
                    return i;
                }
            }
        }

        return (tridentSlot + 1) % 9;
    }

    private void stopRiptide() {
        this.riptideVelocity = Vec3.ZERO;
        this.riptideDriving = false;
        this.riptideHopPending = false;
    }

    private void abortRiptide() {
        this.cancelRiptideCharge();
        this.stopRiptide();
    }

    private boolean travelRiptide(Entity e) {
        if (!this.isActive()
            || this.mc.player == null
            || this.mc.level == null
            || !(e instanceof LivingEntity)
            || !drivable(e)
            || !this.riptideDriving) {
            return false;
        } else {
            e.setDeltaMovement(this.riptideVelocity);
            e.move(MoverType.SELF, this.riptideVelocity);
            e.resetFallDistance();
            if (this.riptideHopArmed && System.currentTimeMillis() < this.riptideHopUntil && e.onGround()) {
                // Each landing on the pad adds a push: the hop restarts the dash instead of stalling.
                this.riptideHopArmed = false;
                e.setDeltaMovement(this.riptideVelocity.add(0.0, RIPTIDE_HOP_LIFT, 0.0));
                e.move(MoverType.SELF, new Vec3(0.0, RIPTIDE_HOP_LIFT, 0.0));
            }

            return true;
        }
    }

    private int findIceSlot() {
        if (this.mc.player == null) {
            return -1;
        }

        Inventory inventory = this.mc.player.getInventory();
        int blue = -1;
        int packed = -1;
        int ice = -1;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (blue < 0 && stack.is(Items.BLUE_ICE)) {
                blue = i;
            } else if (packed < 0 && stack.is(Items.PACKED_ICE)) {
                packed = i;
            } else if (ice < 0 && stack.is(Items.ICE)) {
                ice = i;
            }
        }

        if (blue < 0 && (packed >= 0 || ice >= 0)) {
            // The blue stack ran out (or never was there): a slower ice fills in until it recharges.
            this.iceStatus = "slower ice";
        }

        return blue >= 0 ? blue : packed >= 0 ? packed : ice;
    }

    private boolean isLavaAt(BlockPos pos) {
        return this.mc.level != null && isLava(this.mc.level.getBlockState(pos));
    }

    private static boolean isLava(BlockState state) {
        FluidState fluid = state.getFluidState();
        return fluid.getType() == Fluids.LAVA || fluid.getType() == Fluids.FLOWING_LAVA;
    }

    private boolean isSolidAt(BlockPos pos) {
        return this.mc.level != null && isSolid(pos, this.mc.level.getBlockState(pos));
    }

    private boolean isSolid(BlockPos pos, BlockState state) {
        return !state.isAir() && state.isSolidRender();
    }

    /** Ice road: always click the cell itself with face DOWN and the cursor at its centre, never a support face. */
    private boolean placeIceAt(BlockPos cell, int iceSlot) {
        if (this.mc.player == null || this.mc.level == null || this.mc.getConnection() == null) {
            return false;
        }

        // One read of the cell: lava, occupancy and the border checked from the same state.
        BlockState state = this.mc.level.getBlockState(cell);
        if (isLava(state) || !state.canBeReplaced() || !this.mc.level.getWorldBorder().isWithinBounds(cell)) {
            return false;
        }

        ItemStack stack = this.mc.player.getInventory().getItem(iceSlot);
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) {
            return false;
        }

        if (!SwapManager.getInstance().hold(this, iceSlot, ICE_SWAP_PRIORITY, BepSettings.silentSwap(), ICE_SWAP_RELEASE_TICKS)) {
            return false;
        }

        BlockState predicted = item.getBlock().defaultBlockState();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(cell), Direction.DOWN, cell, false);
        return AirPlaceExecutor.silentPlace(hit, cell, predicted, InteractionHand.MAIN_HAND, false);
    }

    private void confirmRoadCell(BlockPos pos) {
        long key = pos.asLong();
        if (this.roadPending.remove(key)) {
            this.roadCells.removeIf(cell -> cell.pos().equals(pos));
        }
    }

    private void clearRoad() {
        this.roadCells.clear();
        this.roadPending.clear();
    }

    /** Ends the push as well as the road: a boat left on its last velocity carries on by itself. */
    private void stopIceRoad(AbstractBoat boat) {
        this.iceVelocity = Vec3.ZERO;
        boat.setDeltaMovement(Vec3.ZERO);
    }

    private void tickIceRoad(Entity mount) {
        if (!this.isActive() || this.mc.player == null || this.mc.level == null) {
            this.iceVelocity = Vec3.ZERO;
            return;
        }

        if (!(mount instanceof AbstractBoat boat) || !drivable(boat)) {
            this.iceVelocity = Vec3.ZERO;
            return;
        }

        this.iceTicks++;
        // Keep the anti-kick lift balanced even when the route stops early this tick.
        this.applyIceAntiKick(boat);
        int iceSlot = this.findIceSlot();
        if (iceSlot < 0) {
            this.iceStatus = "no ice";
            this.stopIceRoad(boat);
            return;
        }

        if (!this.iceHeadingSet) {
            this.iceHeading = boat.getYRot();
            this.iceHeadingSet = true;
        }

        this.updateIceSteering(boat);
        int roadY = Mth.floor(boat.getY() + 1.0E-3) - 1;
        BlockPos under = new BlockPos(Mth.floor(boat.getX()), roadY, Mth.floor(boat.getZ()));
        if (this.isLavaAt(under)) {
            this.iceStatus = "lava";
            this.clearRoad();
            this.stopIceRoad(boat);
            return;
        }

        if (!this.isSolidAt(under)) {
            // Covers the reconnect case where the boat was left in the air: put a real block under it first.
            if (this.placeIceAt(under, iceSlot)) {
                this.queueRoadCell(under);
            }

            this.stopIceRoad(boat);
            return;
        }

        this.updateIceStep(boat);
        if (this.iceStepTicks > 0) {
            // A step up or down takes about half the speed for a moment, then the boat climbs or drops.
            this.iceStatus = this.iceStepDirection > 0 ? "stepping up" : "stepping down";
            this.iceVelocity = this.iceVelocity.scale(ICE_STEP_EASE);
        }

        int unloaded = this.chunkLoadingAhead(boat);
        if (unloaded > 0) {
            this.iceStatus = "chunks loading";
            this.iceVelocity = this.iceVelocity.scale(Math.pow(ICE_CHUNK_EASE, unloaded));
        }

        int budget = Math.max(1, (int)Math.floor((Integer)this.packetLimit.get() / 20.0));
        if (this.boatMode.get() == MountFly.IceBoatMode.Fast) {
            // Fast is paced by the ice itself, not by the server's packet limit: Quiet keeps that budget.
            budget = Math.max(budget, (int)Math.ceil(this.fastSpeed.get() / 20.0));
        }

        int used = this.relayRoadCells(iceSlot, budget);
        if (used < 0) {
            this.stopIceRoad(boat);
            return;
        }

        this.layRoadSegment(boat, iceSlot, roadY, used, budget);
    }

    /**
     * Step up or down the road on held keys: sprint steps down, jump steps up, and while held it keeps
     * stepping after each landing. The next cell must hold before the boat moves into it, and the
     * boat's own cell is never filled, so the block goes under the boat, not inside it.
     */
    private void updateIceStep(AbstractBoat boat) {
        if (this.iceStepTicks > 0) {
            this.iceStepTicks--;
            if (this.iceStepTicks == 0) {
                int step = this.iceStepDirection;
                this.iceStepDirection = 0;
                boat.setPos(boat.getX(), boat.getY() + step * ICE_STEP_RATE, boat.getZ());
                this.iceVelocity = this.iceVelocity.scale(ICE_STEP_EASE);
            }

            return;
        }

        boolean up = this.mc.options.keyJump.isDown();
        boolean down = this.mc.options.keySprint.isDown() && !up;
        if (!up && !down) {
            return;
        }

        int wanted = up ? 1 : -1;
        int buckets = 0;
        if (wanted > 0) {
            buckets = this.countWaterBuckets();
            if (buckets < ICE_CLIMB_BUCKETS) {
                this.iceStatus = "no water for a climb";
                return;
            }

            // Free air above the boat: a climb into a ceiling just bumps.
            BlockPos head = BlockPos.containing(boat.getX(), boat.getY() + 2.0, boat.getZ());
            if (!this.mc.level.getBlockState(head).canBeReplaced()) {
                this.iceStatus = "no room to climb";
                return;
            }
        }

        // The road one block up or down under the cell the boat moves into next: its own column
        // holds the boat, so a cell there is a block placed inside it.
        int nextY = Mth.floor(boat.getY() + 1.0E-3) - 1 + wanted;
        double rad = Math.toRadians(this.iceHeading);
        BlockPos next = new BlockPos(
            Mth.floor(boat.getX() - Math.sin(rad)), nextY, Mth.floor(boat.getZ() + Math.cos(rad))
        );
        if (!this.isSolidAt(next) && !this.placeIceAt(next, this.findIceSlot())) {
            this.iceStatus = "step not ready";
            return;
        }

        this.iceStepDirection = wanted;
        this.iceStepTicks = ICE_STEP_TICKS;
    }

    private int countWaterBuckets() {
        if (this.mc.player == null) {
            return 0;
        }

        Inventory inventory = this.mc.player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.WATER_BUCKET)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    /**
     * Ticks of travel before the chunks ahead are loaded, 0 when they are: the boat eases off while
     * chunk loading catches up instead of outrunning it.
     */
    private int chunkLoadingAhead(AbstractBoat boat) {
        if (this.mc.level == null) {
            return 0;
        }

        Vec3 ahead = boat.position().add(this.iceVelocity.scale(8.0));
        int cx = Mth.floor(ahead.x) >> 4;
        int cz = Mth.floor(ahead.z) >> 4;
        return this.mc.level.getChunkSource().hasChunk(cx, cz) ? 0 : 20;
    }

    private void updateIceSteering(AbstractBoat boat) {
        if (this.steer.get() != MountFly.IceSteer.Smooth) {
            this.iceHeading = boat.getYRot();
            return;
        }

        double speed = (double)(this.boatMode.get() == MountFly.IceBoatMode.Fast ? (Integer)this.fastSpeed.get() : (Integer)this.quietSpeed.get()) / 20.0;
        float turn = ((Double)this.turnRate.get()).floatValue();
        // Keys once per tick: AutoWalk's settings lookup is not free.
        boolean left = this.keyLeft();
        boolean right = this.keyRight();
        if (left && !right) {
            this.iceHeading -= turn;
        } else if (right && !left) {
            this.iceHeading += turn;
        }

        this.iceHeading = Mth.wrapDegrees(this.iceHeading);
        boolean forward = this.keyForward();
        boolean backward = this.keyBackward();
        double move = forward == backward ? 0.0 : (forward ? 1.0 : -1.0);
        double rad = Math.toRadians(this.iceHeading);
        this.iceVelocity = new Vec3(-Math.sin(rad) * speed * move, 0.0, Math.cos(rad) * speed * move);
        boat.setYRot(this.iceHeading);
        boat.setDeltaMovement(this.iceVelocity);
    }

    /**
     * Movement keys as the road sees them: the real input, plus Meteor's AutoWalk in Simple mode,
     * which presses its direction even while chat or your inventory is open.
     */
    private boolean keyForward() {
        return this.mc.player.input.keyPresses.forward() || this.autoWalk(AutoWalk.Direction.Forwards);
    }

    private boolean keyBackward() {
        return this.mc.player.input.keyPresses.backward() || this.autoWalk(AutoWalk.Direction.Backwards);
    }

    private boolean keyLeft() {
        return this.mc.player.input.keyPresses.left() || this.autoWalk(AutoWalk.Direction.Left);
    }

    private boolean keyRight() {
        return this.mc.player.input.keyPresses.right() || this.autoWalk(AutoWalk.Direction.Right);
    }

    private boolean autoWalk(AutoWalk.Direction direction) {
        AutoWalk walk = this.autoWalk;
        if (walk == null) {
            walk = Modules.get().get(AutoWalk.class);
            this.autoWalk = walk;
        }

        if (walk == null || !walk.isActive()) {
            return false;
        }

        if (this.autoWalkMode == null) {
            this.autoWalkMode = walk.settings.get("mode", AutoWalk.Mode.class);
            this.autoWalkDirection = walk.settings.get("simple-direction", AutoWalk.Direction.class);
        }

        return this.autoWalkMode != null
            && this.autoWalkMode.get() == AutoWalk.Mode.Simple
            && this.autoWalkDirection != null
            && this.autoWalkDirection.get() == direction;
    }

    /** Re-sends road cells that are still not confirmed, oldest first. Returns -1 when lava stops the route. */
    private int relayRoadCells(int iceSlot, int budget) {
        int used = 0;
        for (Iterator<MountFly.IceRoadCell> it = this.roadCells.iterator(); it.hasNext() && used < budget; ) {
            MountFly.IceRoadCell cell = it.next();
            if (this.iceTicks - cell.queuedTick() > ICE_CELL_EXPIRE) {
                // Aged from the first send, so relaying cannot keep a refused cell alive: otherwise
                // the server never confirms it and the deque grows all ride long.
                this.roadPending.remove(cell.pos().asLong());
                it.remove();
                continue;
            }

            if (this.iceTicks - cell.sentTick() < ICE_RELAY_TICKS) {
                continue;
            }

            if (this.isLavaAt(cell.pos())) {
                this.clearRoad();
                return -1;
            }

            if (this.isSolid(cell.pos(), this.mc.level.getBlockState(cell.pos()))) {
                this.roadPending.remove(cell.pos().asLong());
                it.remove();
            } else if (this.placeIceAt(cell.pos(), iceSlot)) {
                cell.sentTick(this.iceTicks);
                used++;
            }
        }

        return used;
    }

    /** Lays the road cells ahead of the boat for this tick; lava stops the route. */
    private void layRoadSegment(AbstractBoat boat, int iceSlot, int roadY, int used, int budget) {
        boolean fast = this.boatMode.get() == MountFly.IceBoatMode.Fast;
        int stations = fast ? 1 : budget;
        double start = fast ? 1.0 : 0.0;
        double rad = Math.toRadians(this.iceHeading);
        double dx = -Math.sin(rad);
        double dz = Math.cos(rad);
        double perpX = -dz;
        double perpZ = dx;
        int width = (Integer)this.roadWidth.get();

        for (int s = 0; s < stations && used < budget; s++) {
            double dist = start + s + 1.0;
            int baseX = Mth.floor(boat.getX() + dx * dist);
            int baseZ = Mth.floor(boat.getZ() + dz * dist);

            for (int w = 0; w < width && used < budget; w++) {
                int offset = w - (width - 1) / 2;
                BlockPos cell = new BlockPos(
                    baseX + (int)Math.round(perpX * offset), roadY, baseZ + (int)Math.round(perpZ * offset)
                );
                BlockState state = this.mc.level.getBlockState(cell);
                if (isLava(state)) {
                    this.clearRoad();
                    this.stopIceRoad(boat);
                    return;
                }

                if (this.isSolid(cell, state) || this.roadPending.contains(cell.asLong())) {
                    continue;
                }

                if (this.placeIceAt(cell, iceSlot)) {
                    this.queueRoadCell(cell);
                    used++;
                }
            }
        }
    }

    private void applyIceAntiKick(AbstractBoat boat) {
        if (!(Boolean)this.antiKick.get()) {
            return;
        }

        if (this.iceAntiKickRaised) {
            boat.setPos(boat.getX(), boat.getY() - ICE_LIFT, boat.getZ());
            this.iceAntiKickRaised = false;
            this.iceAntiKickTicks = 0;
        } else if (++this.iceAntiKickTicks >= (Integer)this.antiKickDelay.get()) {
            boat.setPos(boat.getX(), boat.getY() + ICE_LIFT, boat.getZ());
            this.iceAntiKickRaised = true;
        }
    }

    private void queueRoadCell(BlockPos pos) {
        if (this.roadPending.add(pos.asLong())) {
            this.roadCells.addLast(new MountFly.IceRoadCell(pos, this.iceTicks));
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
                    // turnToward goes the short way round: wrapping first keeps the target within +/-180
                    // of the current look, so the delta never crosses the 360 seam.
                    this.mc.player.setYRot(turnToward(this.mc.player.getYRot(), Mth.wrapDegrees(yaw)));
                    if (e instanceof AbstractBoat) {
                        e.setYRot(turnToward(e.getYRot(), Mth.wrapDegrees(yaw)));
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
        if (this.bypass.get() == MountFly.Bypass.Riptide) {
            return this.travelRiptide(e);
        } else if (!this.controlsMount(e)) {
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
                double speed = (Double)this.speed.get();
                x = 0.0;
                z = 0.0;
                double len = Math.sqrt(s * s + f * f);
                if (len > 1.0E-4) {
                    s /= len;
                    f /= len;
                    double yaw = Math.toRadians(this.mc.player.getYRot());
                    double sin = Math.sin(yaw);
                    double cos = Math.cos(yaw);
                    x = (s * cos - f * sin) * speed;
                    z = (f * cos + s * sin) * speed;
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
        } else if (this.bypass.get() == MountFly.Bypass.IceRoad) {
            if (this.steer.get() == MountFly.IceSteer.Keys) {
                return false;
            } else {
                e.setDeltaMovement(this.iceVelocity);
                e.move(MoverType.SELF, this.iceVelocity);
                e.resetFallDistance();
                return true;
            }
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
        GrimPigStack.Plan plan = GrimPigStack.plan(want, predicted, v -> Entity.collideBoundingBox(e, v, hull, this.mc.level, NO_SHAPES));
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
            if (this.bypass.get() == MountFly.Bypass.IceRoad) {
                String status = this.iceStatus;
                if (status != null) {
                    return path == null ? status : status + " | " + path;
                }
            }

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
        IceRoad,
        Riptide,
        None;

        private Bypass() {
        }
    }

    private static enum RiptideVertical {
        Keys,
        Look;

        private RiptideVertical() {
        }
    }

    private static enum IceBoatMode {
        Quiet,
        Fast;

        private IceBoatMode() {
        }
    }

    private static enum IceSteer {
        Smooth,
        Keys;

        private IceSteer() {
        }
    }

    private static final class IceRoadCell {
        private final BlockPos pos;
        /** Tick the cell was first sent; it never moves, so the expiry stays anchored. */
        private final long queuedTick;
        private long sentTick;

        private IceRoadCell(BlockPos pos, long tick) {
            this.pos = pos;
            this.queuedTick = tick;
            this.sentTick = tick;
        }

        private BlockPos pos() {
            return this.pos;
        }

        private long queuedTick() {
            return this.queuedTick;
        }

        private long sentTick() {
            return this.sentTick;
        }

        private void sentTick(long tick) {
            this.sentTick = tick;
        }
    }
}
