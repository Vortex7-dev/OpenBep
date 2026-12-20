package bep.hax.util.printer;

import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.util.PlacementUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Air place with the interaction limiter, copied from Tidal's Reach module.
 *
 * The server (Paper/Spigot) processes 9 block clicks per 300 ms window and drops the rest.
 * Empty-hand clicks fill the window first, so the ghost hops are processed by the anticheat
 * but dropped by the server. The hops click each ghost cell toward the target, then the real
 * click lands after the window resets.
 *
 * Safe start needs a fresh window: no other click for limiter-window ms. Other block clicks
 * are cancelled while the sequence runs, and the vanilla use-in-air click is cancelled while
 * armed, so nothing else uses the limit.
 */
public final class AirPlaceLimiter {
    private static final long RETRY_MS = 400L;
    private static final long HOP_LIMIT_MS = 250L;
    private static final long MESSAGE_GAP_MS = 4000L;
    private static final AirPlaceLimiter.Tick TICK = new AirPlaceLimiter.Tick();

    private static BlockHitResult[] hops;
    private static BlockPos[] ghosts;
    private static BlockPos target;
    private static int hopIndex;
    private static long startMs;
    private static long windowMs;
    private static double reach;
    private static BlockPos lastTarget;
    private static long lastStartMs;
    private static long lastInteractMs;
    private static long messageMs;
    private static String message;
    private static boolean armed;
    private static boolean ownSend;
    private static int tickId;
    private static int hopTick;

    static {
        MeteorClient.EVENT_BUS.subscribe(TICK);
    }

    private AirPlaceLimiter() {
    }

    /** While armed, the vanilla use-in-air click is cancelled so it does not use up the limit. */
    public static void arm(boolean value) {
        armed = value;
    }

    /** Starts the sequence. Returns false when the limiter cannot start now; retry next tick. */
    public static boolean begin(BlockPos pos, double reach, int chainDepth) {
        long now = System.currentTimeMillis();
        windowMs = BepSettings.limiterWindow();
        if (MeteorClient.mc.player == null || MeteorClient.mc.world == null) {
            return false;
        } else if (hops != null) {
            return false;
        } else if (pos.equals(lastTarget) && now - lastStartMs < windowMs + RETRY_MS) {
            return false;
        } else if (!mainHandHasBlock()) {
            setMessage("Limiter needs a block in the main hand.");
            return false;
        } else if (!MeteorClient.mc.player.getOffHandStack().isEmpty()) {
            setMessage("Limiter needs an empty off-hand.");
            return false;
        } else if (now - lastInteractMs < windowMs) {
            return false;
        } else {
            List<BlockHitResult> chain = findChain(pos, reach, chainDepth);
            if (chain == null) {
                return false;
            } else if (chain.size() <= 1) {
                lastTarget = pos;
                lastStartMs = now;
                placeHit(chain.get(0));
                return true;
            } else {
                target = pos;
                hops = chain.toArray(new BlockHitResult[0]);
                hopIndex = 0;
                startMs = now;
                lastTarget = pos;
                lastStartMs = now;
                AirPlaceLimiter.reach = reach;
                sendFillers(chain.get(0));
                sendHop(now);
                return true;
            }
        }
    }

    public static boolean active() {
        return hops != null;
    }

    /** True while the running sequence places into this cell. */
    public static boolean targets(BlockPos pos) {
        return hops != null && pos.equals(target);
    }

    public static void cancel() {
        hops = null;
        ghosts = null;
        target = null;
        hopIndex = 0;
        lastInteractMs = System.currentTimeMillis();
    }

    /** Returns the pending warning for the user, or null. */
    public static String takeMessage() {
        String text = message;
        message = null;
        return text;
    }

    /** The plain click on the cell itself: face DOWN, cursor at the centre. */
    public static BlockHitResult plainHit(BlockPos pos) {
        return new BlockHitResult(Vec3d.ofCenter(pos), Direction.DOWN, pos, false);
    }

    private static void step() {
        tickId++;
        if (hops != null) {
            long now = System.currentTimeMillis();
            if (MeteorClient.mc.player == null
                || MeteorClient.mc.world == null
                || target == null
                || !MeteorClient.mc.world.getBlockState(target).isReplaceable()
                || MeteorClient.mc.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(target)) > reach * reach) {
                cancel();
            } else if (ghostPlaced()) {
                stop("Limiter stopped: a ghost block became solid. Use 9b9t mode or raise limiter-window.");
            } else if (hopIndex < hops.length) {
                if (tickId != hopTick) {
                    sendHop(now);
                }
            } else if (now - startMs >= windowMs) {
                BlockPos done = target;
                cancel();
                place(done);
            }
        }
    }

    private static void sendHop(long now) {
        if (hopIndex >= hops.length) {
            return;
        } else if (now - startMs > hopLimit()) {
            stop("Limiter stopped: hops took too long. Lower limiter-chain or raise limiter-window.");
        } else {
            rotateTo(hops[hopIndex++], Hand.MAIN_HAND);
            hopTick = tickId;
        }
    }

    /** The server window (300 ms) resets before limiter-window; hops must go before that. */
    private static long hopLimit() {
        return Math.max(150L, Math.min(HOP_LIMIT_MS, windowMs - 100L));
    }

    private static void stop(String text) {
        cancel();
        setMessage(text);
    }

    private static boolean ghostPlaced() {
        if (ghosts == null) {
            return false;
        } else {
            for (BlockPos pos : ghosts) {
                if (!MeteorClient.mc.world.getBlockState(pos).isReplaceable()) {
                    return true;
                }
            }

            return false;
        }
    }

    private static void setMessage(String text) {
        long now = System.currentTimeMillis();
        if (now - messageMs >= MESSAGE_GAP_MS) {
            message = text;
            messageMs = now;
        }
    }

    private static boolean mainHandHasBlock() {
        int slot = SwapManager.getInstance().getServerSlot();
        if (slot >= 0 && slot < 9 && MeteorClient.mc.player != null) {
            ItemStack stack = MeteorClient.mc.player.getInventory().getStack(slot);
            return stack.getItem() instanceof BlockItem;
        } else {
            return false;
        }
    }

    private static void place(BlockPos pos) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && MeteorClient.mc.getNetworkHandler() != null) {
            placeHit(plainHit(pos));
        }
    }

    private static void placeHit(BlockHitResult hit) {
        Rotations.rotate(Rotations.getYaw(hit.getPos()), Rotations.getPitch(hit.getPos()), 50, () -> {
            send(hit, Hand.MAIN_HAND);
            if (MeteorClient.mc.player != null) {
                MeteorClient.mc.player.swingHand(Hand.MAIN_HAND);
            }
        });
    }

    private static void rotateTo(BlockHitResult hit, Hand hand) {
        Rotations.rotate(Rotations.getYaw(hit.getPos()), Rotations.getPitch(hit.getPos()), 50, () -> send(hit, hand));
    }

    private static void send(BlockHitResult hit, Hand hand) {
        if (MeteorClient.mc.world != null && MeteorClient.mc.getNetworkHandler() != null) {
            PendingUpdateManager prediction = MeteorClient.mc.world.getPendingUpdateManager().incrementSequence();
            ownSend = true;

            try {
                MeteorClient.mc.getNetworkHandler().sendPacket(new PlayerInteractBlockC2SPacket(hand, hit, prediction.getSequence()));
            } finally {
                ownSend = false;
                prediction.close();
            }
        }
    }

    private static void sendFillers(BlockHitResult hit) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && MeteorClient.mc.getNetworkHandler() != null) {
            int count = BepSettings.limiterFillers();

            for (int i = 0; i < count; i++) {
                send(hit, Hand.OFF_HAND);
            }
        }
    }

    /** Breadth first search from the target to a real support. Returns one hit per cell, support first. */
    private static List<BlockHitResult> findChain(BlockPos pos, double reach, int chainDepth) {
        ghosts = null;
        if (MeteorClient.mc.player == null || MeteorClient.mc.world == null) {
            return null;
        } else {
            Vec3d eye = MeteorClient.mc.player.getEyePos();
            Map<BlockPos, BlockPos> parent = new HashMap<>();
            Map<BlockPos, Integer> depth = new HashMap<>();
            Set<BlockPos> seen = new HashSet<>();
            Deque<BlockPos> queue = new ArrayDeque<>();
            queue.add(pos);
            seen.add(pos);
            depth.put(pos, 0);

            while (!queue.isEmpty()) {
                BlockPos cell = queue.poll();
                int depthCell = depth.get(cell);
                BlockHitResult support = PlacementUtils.getSupportHit(cell, reach);

                if (support != null) {
                    List<BlockPos> path = new ArrayList<>();

                    for (BlockPos c = cell; c != null; c = parent.get(c)) {
                        path.add(c);
                    }

                    List<BlockHitResult> chain = new ArrayList<>();
                    chain.add(support);
                    List<BlockPos> ghostList = new ArrayList<>();

                    for (int i = 0; i + 1 < path.size(); i++) {
                        BlockHitResult hop = faceHit(path.get(i), directionBetween(path.get(i), path.get(i + 1)));
                        if (hop == null || eye.squaredDistanceTo(hop.getPos()) > reach * reach) {
                            return null;
                        }

                        chain.add(hop);
                        ghostList.add(path.get(i));
                    }

                    ghosts = ghostList.toArray(new BlockPos[0]);
                    return chain;
                }

                if (depthCell < chainDepth) {
                    for (Direction dir : Direction.values()) {
                        BlockPos next = cell.offset(dir);
                        if (!seen.contains(next)
                            && MeteorClient.mc.world.getBlockState(next).isReplaceable()
                            && eye.squaredDistanceTo(Vec3d.ofCenter(next)) <= reach * reach) {
                            seen.add(next);
                            parent.put(next, cell);
                            depth.put(next, depthCell + 1);
                            queue.add(next);
                        }
                    }
                }
            }

            return null;
        }
    }

    /** Click the face of this cell that points at the next one. */
    private static BlockHitResult faceHit(BlockPos pos, Direction side) {
        if (side == null) {
            return null;
        } else {
            Vec3d point = Vec3d.ofCenter(pos).add(Vec3d.of(side.getVector()).multiply(0.5));
            return new BlockHitResult(point, side, pos, false);
        }
    }

    private static Direction directionBetween(BlockPos from, BlockPos to) {
        for (Direction dir : Direction.values()) {
            if (from.offset(dir).equals(to)) {
                return dir;
            }
        }

        return null;
    }

    private static final class Tick {
        @EventHandler
        private void onSend(Send event) {
            if (!ownSend) {
                if (event.packet instanceof PlayerInteractBlockC2SPacket) {
                    if (hops != null) {
                        event.cancel();
                    }
                } else if (event.packet instanceof PlayerInteractItemC2SPacket && (hops != null || armed)) {
                    event.cancel();
                }
            }
        }

        @EventHandler
        private void onSent(Sent event) {
            if (event.packet instanceof PlayerInteractBlockC2SPacket || event.packet instanceof PlayerInteractItemC2SPacket) {
                lastInteractMs = System.currentTimeMillis();
            }
        }

        @EventHandler
        private void onTick(Pre event) {
            AirPlaceLimiter.step();
        }
    }
}
