package bep.hax.util.printer;

import bep.hax.managers.SwapManager;
import bep.hax.modules.AntiSpawnSet;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.phys.BlockHitResult;

public final class AirPlaceExecutor {
    private AirPlaceExecutor() {
    }

    public static boolean place(BlockHitResult hit, BlockPos placePos, InteractionHand hand, BlockState predicted) {
        if (hit.isInside()) {
            hit = new BlockHitResult(hit.getLocation(), hit.getDirection(), hit.getBlockPos(), false);
        }

        return silentPlace(hit, placePos, predicted, hand, true);
    }

    public static boolean airPlace(BlockHitResult hit, BlockState predicted) {
        return airPlace(hit, hit.getBlockPos(), predicted);
    }

    public static boolean airPlace(BlockHitResult hit, BlockPos placePos, BlockState predicted) {
        BlockHitResult wireHit = new BlockHitResult(hit.getLocation(), hit.getDirection(), hit.getBlockPos(), false);
        return silentPlace(wireHit, placePos, predicted, InteractionHand.MAIN_HAND, true);
    }

    public static boolean silentPlace(BlockHitResult hit, BlockPos placePos, BlockState predicted, InteractionHand hand, boolean visualSwing) {
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.level == null
            || MeteorClient.mc.gameMode == null
            || MeteorClient.mc.getConnection() == null
            || !MeteorClient.mc.player.isAlive()) {
            return false;
        } else if (MeteorClient.mc.isSameThread() && AirPlaceExecutor.Dispatch.INSTANCE.packet == null) {
            if (MeteorClient.mc.level.getWorldBorder().isWithinBounds(hit.getBlockPos()) && MeteorClient.mc.level.getWorldBorder().isWithinBounds(placePos)) {
                AntiSpawnSet antiSpawnSet = (AntiSpawnSet)Modules.get().get(AntiSpawnSet.class);
                if (antiSpawnSet != null && antiSpawnSet.blocksInteraction(hit, hand, heldStack(InteractionHand.MAIN_HAND), heldStack(InteractionHand.OFF_HAND))) {
                    return false;
                } else {
                    BlockItem item = null;
                    BlockPlaceContext context = null;
                    if (predicted != null) {
                        ItemStack stack = heldStack(hand);
                        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
                            return false;
                        }

                        if (MeteorClient.mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
                            return false;
                        }

                        if (!MeteorClient.mc.player.mayBuild()
                            && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(MeteorClient.mc.level, hit.getBlockPos(), false))) {
                            return false;
                        }

                        if (!stack.isItemEnabled(MeteorClient.mc.level.enabledFeatures()) || MeteorClient.mc.player.getCooldowns().isOnCooldown(stack)) {
                            return false;
                        }

                        RotationUtils rot = RotationUtils.getInstance();
                        context = new PlacementContextSim(MeteorClient.mc.player, hand, stack, hit, rot.getServerYaw(), rot.getServerPitch());
                        if (!context.canPlace()) {
                            return false;
                        }

                        item = blockItem;
                    }

                    ClientPacketListener connection = MeteorClient.mc.getConnection();
                    AirPlaceExecutor.Dispatch dispatch = AirPlaceExecutor.Dispatch.INSTANCE;
                    boolean predictedLocally = item == null;

                    try {
                        label241: {
                            BlockStatePredictionHandler prediction = MeteorClient.mc.level.getBlockStatePredictionHandler().startPredicting();

                            boolean var12;
                            label229: {
                                try {
                                    dispatch.sent = false;
                                    dispatch.packet = new ServerboundUseItemOnPacket(hand, hit, prediction.currentSequence());
                                    connection.send(dispatch.packet);
                                    if (!dispatch.sent) {
                                        var12 = false;
                                        break label229;
                                    }

                                    if (item != null) {
                                        predictedLocally = item.place(context).consumesAction();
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
                            MeteorClient.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        } else {
                            MeteorClient.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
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

    private static ItemStack heldStack(InteractionHand hand) {
        if (hand == InteractionHand.OFF_HAND) {
            return MeteorClient.mc.player.getOffhandItem();
        } else {
            int slot = SwapManager.getInstance().getServerSlot();
            return slot >= 0 && slot < 9 ? MeteorClient.mc.player.getInventory().getItem(slot) : ItemStack.EMPTY;
        }
    }

    private static final class Dispatch {
        private static final AirPlaceExecutor.Dispatch INSTANCE = new AirPlaceExecutor.Dispatch();
        private ServerboundUseItemOnPacket packet;
        private boolean sent;

        private Dispatch() {
            MeteorClient.EVENT_BUS.subscribe(this);
        }

        @EventHandler
        private void onPacketSent(Sent event) {
            if (event.packet == this.packet && MeteorClient.mc.getConnection() != null && event.connection == MeteorClient.mc.getConnection().getConnection()) {
                this.sent = true;
            }
        }
    }
}
