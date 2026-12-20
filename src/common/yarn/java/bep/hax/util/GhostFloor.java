package bep.hax.util;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongPredicate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.network.packet.s2c.play.PlayerActionResponseS2CPacket;
import net.minecraft.client.network.PendingUpdateManager;

public final class GhostFloor {
    /** How one ghost cell is dropped into Grim's prediction. */
    public enum Recipe {
        /** Same sequence for the cell and the throwaway: the second packet overwrites the first list, so the cell stays in Grim's world. */
        ORPHAN,
        /** New sequence for each packet: the server ack reverts the cell. Diagnostic only. */
        FRESH
    }

    private int aimStep;
    private static final int GRIM_READBACK_TICKS = 5;
    private static final int PER_CELL = 2;
    private static GhostFloor instance;
    private boolean spoofed;
    private int tick;
    private int budgetSlot = -1;
    private int budget;
    private int lastPlaceTick = -1073741824;
    private BlockPos lastCell;
    private BlockPos lastThrowaway;
    private int lastSequence;
    private int lastPackets;
    private String blockedWhy = "";
    private static final int RING = 128;
    private final Object ringLock = new Object();
    private final int[] ringSeq = new int[128];
    private final long[] ringCell = new long[128];
    private int ringHead;
    private final ArrayList<GhostFloor.Refused> refused = new ArrayList<>();

    public static GhostFloor getInstance() {
        if (instance == null) {
            instance = new GhostFloor();
        }

        return instance;
    }

    private GhostFloor() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public void aimDown() {
        if (MeteorClient.mc.player != null) {
            float pitch = 89.8F + (this.aimStep++ & 3) * 0.05F;
            RotationUtils.getInstance().setRotationFullInstant(this, 35, MeteorClient.mc.player.getYaw(), pitch);
            this.spoofed = true;
        }
    }

    public GhostFloor.Result plant(BlockPos cell, double reach, LongPredicate ghostCell) {
        return this.plant(cell, reach, ghostCell, GhostFloor.Recipe.ORPHAN);
    }

    public GhostFloor.Result plant(BlockPos cell, double reach, LongPredicate ghostCell, GhostFloor.Recipe recipe) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.world != null
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.player.isAlive()) {
            int slot = this.floorSlot();
            if (slot < 0) {
                return GhostFloor.Result.NO_BLOCK;
            } else {
                this.aimDown();
                if (!GrimUtils.sentAimHitsBlock(cell, reach)) {
                    return GhostFloor.Result.AIM_PENDING;
                } else if (occupied(cell)) {
                    return this.block("an entity is in the cell");
                } else {
                    BlockHitResult hit = PlacementUtils.getAirPlaceHit(cell, reach);
                    if (hit != null && hit.getSide() == Direction.UP) {
                        BlockPos throwaway = throwawayFor(cell, ghostCell);
                        if (throwaway == null) {
                            return this.block("nothing below to place the throwaway into");
                        } else {
                            this.refreshBudget(slot);
                            if (this.budget < 2) {
                                return GhostFloor.Result.NO_BUDGET;
                            } else {
                                int realSlot = SwapManager.getInstance().getServerSlot();
                                if (realSlot < 0) {
                                    realSlot = ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
                                }

                                List<Packet<?>> burst = new ArrayList<>(4);
                                if (slot != realSlot) {
                                    burst.add(new UpdateSelectedSlotC2SPacket(slot));
                                }

                                int sequence = nextSequence();
                                burst.add(
                                    new PlayerInteractBlockC2SPacket(Hand.MAIN_HAND, new BlockHitResult(hit.getPos(), Direction.UP, cell, false), sequence)
                                );
                                burst.add(
                                    new PlayerInteractBlockC2SPacket(
                                        Hand.MAIN_HAND,
                                        new BlockHitResult(Vec3d.ofCenter(throwaway).add(0.0, 0.5, 0.0), Direction.UP, throwaway, false),
                                        recipe == GhostFloor.Recipe.FRESH ? nextSequence() : sequence
                                    )
                                );
                                if (slot != realSlot) {
                                    burst.add(new UpdateSelectedSlotC2SPacket(realSlot));
                                }

                                sendInOneFlush(burst);
                                this.budget -= 2;
                                this.lastPlaceTick = this.tick;
                                synchronized (this.ringLock) {
                                    this.ringSeq[this.ringHead] = sequence;
                                    this.ringCell[this.ringHead] = cell.asLong();
                                    this.ringHead = (this.ringHead + 1) % 128;
                                }

                                this.lastCell = cell.toImmutable();
                                this.lastThrowaway = throwaway;
                                this.lastSequence = sequence;
                                this.lastPackets = burst.size();
                                return GhostFloor.Result.PLANTED;
                            }
                        }
                    } else {
                        return this.block("no top face in reach");
                    }
                }
            }
        } else {
            return this.block("no player");
        }
    }

    private static void sendInOneFlush(List<Packet<?>> burst) {
        ClientConnection connection = MeteorClient.mc.getNetworkHandler().getConnection();

        for (Packet<?> packet : burst) {
            if (!((Send)MeteorClient.EVENT_BUS.post(new Send(packet, connection))).isCancelled()) {
                connection.send(packet, null, false);
                MeteorClient.EVENT_BUS.post(new Sent(packet, connection));
            }
        }

        connection.flush();
    }

    private static int nextSequence() {
        PendingUpdateManager prediction = MeteorClient.mc.world.getPendingUpdateManager().incrementSequence();

        int var1;
        try {
            var1 = prediction.getSequence();
        } catch (Throwable var4) {
            if (prediction != null) {
                try {
                    prediction.close();
                } catch (Throwable var3) {
                    var4.addSuppressed(var3);
                }
            }

            throw var4;
        }

        if (prediction != null) {
            prediction.close();
        }

        return var1;
    }

    private GhostFloor.Result block(String why) {
        this.blockedWhy = why;
        return GhostFloor.Result.BLOCKED;
    }

    private int floorSlot() {
        if (this.budgetSlot >= 0 && fullBlockCount(this.budgetSlot) >= 2) {
            return this.budgetSlot;
        } else {
            int best = -1;
            int bestCount = 0;

            for (int slot = 0; slot < 9; slot++) {
                int count = fullBlockCount(slot);
                if (count > bestCount) {
                    best = slot;
                    bestCount = count;
                }
            }

            return best;
        }
    }

    private static int fullBlockCount(int slot) {
        ItemStack stack = MeteorClient.mc.player.getInventory().getStack(slot);
        return stack.getItem() instanceof BlockItem item
                && item.getBlock().getDefaultState().isFullCube(MeteorClient.mc.world, MeteorClient.mc.player.getBlockPos())
            ? stack.getCount()
            : 0;
    }

    private void refreshBudget(int slot) {
        int real = fullBlockCount(slot);
        if (slot != this.budgetSlot) {
            this.budgetSlot = slot;
            this.budget = real;
        } else if (this.tick - this.lastPlaceTick >= readbackTicks()) {
            this.budget = real;
        } else {
            this.budget = Math.min(this.budget, real);
        }
    }

    private static int readbackTicks() {
        float tps = TickRate.INSTANCE.getTickRate();
        if (!(tps > 0.0F)) {
            tps = 20.0F;
        }

        tps = Math.max(5.0F, Math.min(20.0F, tps));
        return (int)Math.ceil(100.0 / tps) + 1;
    }

    private static BlockPos throwawayFor(BlockPos cell, LongPredicate ghostCell) {
        for (int depth = 3; depth >= 1; depth--) {
            BlockPos pos = cell.down(depth);
            if (MeteorClient.mc.world.getBlockState(pos).isAir() && !ghostCell.test(pos.asLong()) && !occupied(pos)) {
                return pos;
            }
        }

        for (int depthx = 3; depthx >= 1; depthx--) {
            BlockPos pos = cell.down(depthx);
            BlockState state = MeteorClient.mc.world.getBlockState(pos);
            if (state.isReplaceable() && !ghostCell.test(pos.asLong()) && !occupied(pos)) {
                return pos;
            }
        }

        return null;
    }

    private static boolean occupied(BlockPos pos) {
        return !MeteorClient.mc
            .world
            .getOtherEntities(MeteorClient.mc.player, new Box(pos), entity -> entity.isAlive() && !entity.isSpectator())
            .isEmpty();
    }

    public static boolean hasFloorBlock() {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            for (int slot = 0; slot < 9; slot++) {
                if (fullBlockCount(slot) > 0) {
                    return true;
                }
            }

            return false;
        } else {
            return false;
        }
    }

    public int budget() {
        return this.budget;
    }

    public int lastPackets() {
        return this.lastPackets;
    }

    public String blockedWhy() {
        return this.blockedWhy;
    }

    public String lastBurstInfo() {
        return this.lastCell == null
            ? "none"
            : this.lastCell.toShortString() + " x1 seq " + this.lastSequence + " throwaway y" + this.lastThrowaway.getY() + " budget " + this.budget;
    }

    public List<GhostFloor.Refused> drainRefused() {
        synchronized (this.ringLock) {
            if (this.refused.isEmpty()) {
                return List.of();
            } else {
                List<GhostFloor.Refused> out = new ArrayList<>(this.refused);
                this.refused.clear();
                return out;
            }
        }
    }

    @EventHandler
    private void onReceive(Receive event) {
        if (event.packet instanceof PlayerActionResponseS2CPacket ack) {
            int sequence = ack.sequence();
            if (sequence > 0) {
                synchronized (this.ringLock) {
                    for (int i = 0; i < 128; i++) {
                        if (this.ringSeq[i] == sequence) {
                            this.refused.add(new GhostFloor.Refused(BlockPos.fromLong(this.ringCell[i]), sequence));
                            this.ringSeq[i] = 0;
                            return;
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onPostTick(Post event) {
        this.tick++;
        this.release();
    }

    public void release() {
        if (this.spoofed) {
            this.spoofed = false;
            if (MeteorClient.mc.player != null) {
                RotationUtils.getInstance().clearRotations(this);
            }
        }
    }

    /**
     * Drops everything still in flight after a set-back: the held look, the
     * sequences Grim may still ack, the budget of the stack it counted, and the
     * last burst info. Hands back the last cell planted (the anchor to start
     * from again), or null if nothing was planted. Call it from the packet
     * handler, not the next tick: Grim has already moved the player back.
     */
    public BlockPos reset() {
        this.release();
        BlockPos anchor = this.lastCell;
        synchronized (this.ringLock) {
            Arrays.fill(this.ringSeq, 0);
            this.ringHead = 0;
            this.refused.clear();
        }

        this.budgetSlot = -1;
        this.budget = 0;
        this.lastPlaceTick = -1073741824;
        this.lastCell = null;
        this.lastThrowaway = null;
        this.lastSequence = 0;
        this.lastPackets = 0;
        this.blockedWhy = "";
        return anchor;
    }

    public record Refused(BlockPos cell, int sequence) {
    }

    public static enum Result {
        PLANTED,
        NO_BLOCK,
        AIM_PENDING,
        BLOCKED,
        NO_BUDGET;

        private Result() {
        }
    }
}
