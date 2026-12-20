package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import java.util.HashSet;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;

final class MiningInput {
    private static MiningInput instance;
    private final MiningLease lease = new MiningLease();
    private final Set<Object> cancellations = new HashSet<>();
    private final Set<Object> delegated = new HashSet<>();
    private boolean attackHeld;
    private volatile boolean beforeMovement;
    private Object player;
    private Object level;
    private Object lastOwner;
    private String lastVerdict = "";

    private MiningInput() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    static MiningInput getInstance() {
        if (instance == null) {
            instance = new MiningInput();
        }

        return instance;
    }

    static boolean baritoneActive() {
        IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        return baritone.getPathingBehavior().isPathing()
            || baritone.getPathingControlManager().mostRecentInControl().isPresent()
            || baritone.getMineProcess().isActive()
            || baritone.getBuilderProcess().isActive();
    }

    boolean mine(Object owner, BlockPos pos, int slot) {
        return this.mine(owner, pos, slot, true);
    }

    static BlockHitResult visibleHit(BlockPos pos) {
        double reach = MeteorClient.mc.player.blockInteractionRange();
        BlockHitResult face = PlacementUtils.getBlockHit(pos, reach);
        if (face != null && !face.isInside()) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            Vec3 end = eye.add(face.getLocation().subtract(eye).normalize().scale(reach));
            BlockHitResult hit = MeteorClient.mc
                .level
                .clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, MeteorClient.mc.player));
            return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
        } else {
            return face;
        }
    }

    boolean mine(Object owner, BlockPos pos, int slot, boolean rotate) {
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.level == null
            || MeteorClient.mc.gameMode == null
            || MeteorClient.mc.getConnection() == null) {
            return this.refuse(owner, "no player");
        } else if (!MeteorClient.mc.player.isAlive()) {
            return this.refuse(owner, "the player is dead");
        } else if (baritoneActive()) {
            return this.refuse(owner, "Baritone is pathing or one of its processes is in control");
        } else if (!this.cancellations.isEmpty()) {
            return this.refuse(owner, "a cancelled dig is still being handed back");
        } else if (!this.lease.claim(owner)) {
            return this.refuse(owner, "another module holds the mining input");
        } else if (!this.beforeMovement) {
            return this.refuse(owner, "asked after this tick's movement packet");
        } else if (MeteorClient.mc.gui.screen() != null) {
            return this.refuse(owner, "a screen is open");
        } else if (MeteorClient.mc.player.isUsingItem()) {
            return this.refuse(owner, "using an item");
        } else if (MeteorClient.mc.options.keyUse.isDown()) {
            return this.refuse(owner, "the use key is held");
        } else {
            BlockHitResult candidate = PlacementUtils.getBlockHit(pos, MeteorClient.mc.player.blockInteractionRange());
            if (candidate == null) {
                return this.refuse(owner, "no visible face within reach");
            } else {
                BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                boolean delegate = mine != null
                    && mine.canDelegateMining()
                    && !MeteorClient.mc.player.isCreative()
                    && !MeteorClient.mc.player.isSpectator();
                RotationUtils rotation = RotationUtils.getInstance();
                if (rotate) {
                    float[] aim = RotationUtils.getRotationsTo(MeteorClient.mc.player.getEyePosition(), candidate.getLocation());
                    if (!rotation.setRotationFull(owner, 10, aim[0], aim[1], BepSettings.aimTurnSpeed())) {
                        if (delegate && this.delegated.contains(owner) && mine.isMiningBlock(pos)) {
                            return this.accept(owner, "BepMine holds the aim and the dig");
                        }

                        return this.refuse(owner, "aim refused: another module owns the rotation at mining priority or above");
                    }

                    MeteorClient.mc.player.setYRot(rotation.getSentYaw());
                    MeteorClient.mc.player.setXRot(rotation.getSentPitch());
                    if (!rotation.isAlignedFor(owner)) {
                        return this.refuse(owner, "turning onto the block");
                    }
                }

                if (!GrimUtils.sentAimHitsBlock(pos)) {
                    return this.refuse(owner, "the rotation on the wire misses the block");
                } else {
                    Vec3 eye = MeteorClient.mc.player.getEyePosition();
                    Vec3 end = eye.add(
                        RotationUtils.getRotationVector(rotation.getSentPitch(), rotation.getSentYaw()).scale(MeteorClient.mc.player.blockInteractionRange())
                    );
                    BlockHitResult hit = MeteorClient.mc
                        .level
                        .clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, MeteorClient.mc.player));
                    if (hit.getType() != Type.BLOCK || !hit.getBlockPos().equals(pos)) {
                        return this.refuse(
                            owner,
                            "the sent ray reaches " + (hit.getType() == Type.BLOCK ? hit.getBlockPos().toShortString() : "nothing") + " first"
                        );
                    } else if (delegate) {
                        mine.mineBlock(owner, pos, hit.getDirection());
                        this.delegated.add(owner);
                        rotation.release(owner);
                        return this.accept(owner, "handed to BepMine");
                    } else if (!MeteorClient.mc.mouseHandler.isMouseGrabbed()) {
                        return this.refuse(owner, "the game window does not hold the mouse");
                    } else if (SwapManager.getInstance().isActionConflictTick()) {
                        return this.refuse(owner, "an attack, use or command already went out this tick");
                    } else if (!SwapManager.getInstance().hold(owner, slot, 10, false, 2)) {
                        return this.refuse(owner, "the tool slot could not be held");
                    } else if (MeteorClient.mc.hitResult instanceof BlockHitResult crosshair
                        && crosshair.getType() == Type.BLOCK
                        && crosshair.getBlockPos().equals(pos)
                        && crosshair.getDirection() == hit.getDirection()) {
                        MeteorClient.mc.options.keyAttack.setDown(true);
                        this.attackHeld = true;
                        return this.accept(owner, "attack key held for the vanilla dig");
                    } else {
                        return this.refuse(owner, "the crosshair is not on the block yet");
                    }
                }
            }
        }
    }

    private boolean refuse(Object owner, String why) {
        this.lastOwner = owner;
        this.lastVerdict = why;
        return false;
    }

    private boolean accept(Object owner, String what) {
        this.lastOwner = owner;
        this.lastVerdict = what;
        return true;
    }

    String lastVerdict(Object owner) {
        return owner != null && this.lastOwner == owner ? this.lastVerdict : "no request yet";
    }

    void release(Object owner) {
        if (this.delegated.remove(owner)) {
            this.cancellations.add(owner);
        }

        if (this.lease.release(owner)) {
            this.releaseAttack();
            RotationUtils.getInstance().release(owner);
        }
    }

    private void releaseAttack() {
        if (this.attackHeld) {
            MeteorClient.mc.options.keyAttack.setDown(Input.isPressed(MeteorClient.mc.options.keyAttack));
            this.attackHeld = false;
        }
    }

    @EventHandler(
        priority = 201
    )
    private void onTick(Pre event) {
        this.beforeMovement = true;
        this.releaseAttack();
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.level == null
            || MeteorClient.mc.player != this.player
            || MeteorClient.mc.level != this.level
            || !MeteorClient.mc.player.isAlive()) {
            this.reset();
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.level;
        }

        this.lease.beginTick();
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && !MeteorClient.mc.player.isUsingItem()) {
            BepMine mine = (BepMine)Modules.get().get(BepMine.class);

            for (Object owner : this.cancellations) {
                if (!this.beforeMovement) {
                    return;
                }

                if (mine != null) {
                    mine.cancelMining(owner);
                }
            }

            this.cancellations.clear();
        }
    }

    @EventHandler(
        priority = -200
    )
    private void afterRequests(Pre event) {
        Object stale = this.lease.staleOwner();
        if (stale != null) {
            this.release(stale);
        }
    }

    @EventHandler
    private void onSent(Sent event) {
        if (MeteorClient.mc.getConnection() != null && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (event.packet instanceof ServerboundMovePlayerPacket || event.packet instanceof ServerboundClientTickEndPacket) {
                this.beforeMovement = false;
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (!MeteorClient.mc.isSameThread()) {
            MeteorClient.mc.execute(() -> this.onGameLeft(event));
        } else {
            this.reset();
        }
    }

    private void reset() {
        Object owner = this.lease.owner();
        if (owner != null) {
            RotationUtils.getInstance().release(owner);
        }

        this.releaseAttack();
        this.lease.reset();
        this.cancellations.clear();
        this.delegated.clear();
        this.player = this.level = null;
    }
}
