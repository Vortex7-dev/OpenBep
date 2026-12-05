package bep.hax.util.printer;

import bep.hax.managers.SwapManager;
import bep.hax.modules.AntiSpawnSet;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.world.GameMode;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.BlockState;
import net.minecraft.block.pattern.CachedBlockPosition;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PendingUpdateManager;

public final class AirPlaceExecutor {
    private AirPlaceExecutor() {
    }

    public static boolean place(BlockHitResult hit, BlockPos placePos, Hand hand, BlockState predicted) {
        if (hit.isInsideBlock()) {
            hit = new BlockHitResult(hit.getPos(), hit.getSide(), hit.getBlockPos(), false);
        }

        return silentPlace(hit, placePos, predicted, hand, true);
    }

    public static boolean airPlace(BlockHitResult hit, BlockState predicted) {
        return airPlace(hit, hit.getBlockPos(), predicted);
    }

    public static boolean airPlace(BlockHitResult hit, BlockPos placePos, BlockState predicted) {
        BlockHitResult wireHit = new BlockHitResult(hit.getPos(), hit.getSide(), hit.getBlockPos(), false);
        return silentPlace(wireHit, placePos, predicted, Hand.MAIN_HAND, true);
    }

    public static boolean silentPlace(BlockHitResult hit, BlockPos placePos, BlockState predicted, Hand hand, boolean visualSwing) {
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.world == null
            || MeteorClient.mc.interactionManager == null
            || MeteorClient.mc.getNetworkHandler() == null
            || !MeteorClient.mc.player.isAlive()) {
            return false;
        } else if (MeteorClient.mc.isOnThread() && AirPlaceExecutor.Dispatch.INSTANCE.packet == null) {
            if (MeteorClient.mc.world.getWorldBorder().contains(hit.getBlockPos()) && MeteorClient.mc.world.getWorldBorder().contains(placePos)) {
                AntiSpawnSet antiSpawnSet = (AntiSpawnSet)Modules.get().get(AntiSpawnSet.class);
                if (antiSpawnSet != null && antiSpawnSet.blocksInteraction(hit, hand, heldStack(Hand.MAIN_HAND), heldStack(Hand.OFF_HAND))) {
                    return false;
                } else {
                    BlockItem item = null;
                    ItemPlacementContext context = null;
                    if (predicted != null) {
                        ItemStack stack = heldStack(hand);
                        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
                            return false;
                        }

                        if (MeteorClient.mc.interactionManager.getCurrentGameMode() == GameMode.SPECTATOR) {
                            return false;
                        }

                        if (!MeteorClient.mc.player.canModifyBlocks()
                            && !stack.canPlaceOn(new CachedBlockPosition(MeteorClient.mc.world, hit.getBlockPos(), false))) {
                            return false;
                        }

                        if (!stack.isItemEnabled(MeteorClient.mc.world.getEnabledFeatures()) || MeteorClient.mc.player.getItemCooldownManager().isCoolingDown(stack)) {
                            return false;
                        }

                        RotationUtils rot = RotationUtils.getInstance();
                        context = new PlacementContextSim(MeteorClient.mc.player, hand, stack, hit, rot.getServerYaw(), rot.getServerPitch());
                        if (!context.canPlace()) {
                            return false;
                        }

                        item = blockItem;
                    }

                    ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
                    AirPlaceExecutor.Dispatch dispatch = AirPlaceExecutor.Dispatch.INSTANCE;
                    boolean predictedLocally = item == null;

                    try {
                        label241: {
                            PendingUpdateManager prediction = MeteorClient.mc.world.getPendingUpdateManager().incrementSequence();

                            boolean var12;
                            label229: {
                                try {
                                    dispatch.sent = false;
                                    dispatch.packet = new PlayerInteractBlockC2SPacket(hand, hit, prediction.getSequence());
                                    connection.sendPacket(dispatch.packet);
                                    if (!dispatch.sent) {
                                        var12 = false;
                                        break label229;
                                    }

                                    if (item != null) {
                                        predictedLocally = item.place(context).isAccepted();
                                    }
                                } catch (Throwable var19) {
                                    if (prediction != null) {
                                        try {
                                            prediction.close();
                                        } catch (Throwable var18) {
                                            var19.addSuppressed(var18);
                                        }
                                    }

                                    throw var19;
                                }

                                if (prediction != null) {
                                    prediction.close();
                                }
                                break label241;
                            }

                            if (prediction != null) {
                                prediction.close();
                            }

                            return var12;
                        }
                    } finally {
                        dispatch.packet = null;
                        dispatch.sent = false;
                    }

                    if (!predictedLocally) {
                        return true;
                    } else {
                        if (visualSwing) {
                            MeteorClient.mc.player.swingHand(hand);
                        } else {
                            connection.sendPacket(new HandSwingC2SPacket(hand));
                        }

                        return true;
                    }
                }
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private static ItemStack heldStack(Hand hand) {
        if (hand == Hand.OFF_HAND) {
            return MeteorClient.mc.player.getOffHandStack();
        } else {
            int slot = SwapManager.getInstance().getServerSlot();
            return slot >= 0 && slot < 9 ? MeteorClient.mc.player.getInventory().getStack(slot) : ItemStack.EMPTY;
        }
    }

    private static final class Dispatch {
        private static final AirPlaceExecutor.Dispatch INSTANCE = new AirPlaceExecutor.Dispatch();
        private PlayerInteractBlockC2SPacket packet;
        private boolean sent;

        private Dispatch() {
            MeteorClient.EVENT_BUS.subscribe(this);
        }

        @EventHandler
        private void onPacketSent(Sent event) {
            if (event.packet == this.packet && MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
                this.sent = true;
            }
        }
    }
}
