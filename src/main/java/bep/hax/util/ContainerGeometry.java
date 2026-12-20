package bep.hax.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jetbrains.annotations.Nullable;

public final class ContainerGeometry {
    private ContainerGeometry() {
    }

    @Nullable
    public static BlockPos otherHalf(Level level, BlockPos pos) {
        if (level == null) {
            return null;
        } else {
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (!(block instanceof ChestBlock) && !(block instanceof TrappedChestBlock)) {
                return null;
            } else if (state.hasProperty(ChestBlock.TYPE) && state.hasProperty(ChestBlock.FACING)) {
                if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
                    return null;
                } else {
                    Direction connected = ChestBlock.getConnectedDirection(state);
                    BlockState otherState = level.getBlockState(pos.relative(connected));
                    Block otherBlock = otherState.getBlock();
                    if (!(otherBlock instanceof ChestBlock)) {
                        return null;
                    } else {
                        return block instanceof TrappedChestBlock != (otherBlock instanceof TrappedChestBlock) ? null : pos.relative(connected);
                    }
                }
            } else {
                return null;
            }
        }
    }

    public static BlockPos canonical(Level level, BlockPos pos) {
        BlockPos other = otherHalf(level, pos);
        if (other == null) {
            return pos;
        } else {
            return pos.compareTo(other) <= 0 ? pos : other;
        }
    }

    public static boolean isContainerBlock(BlockState state) {
        Block block = state.getBlock();
        return block instanceof ChestBlock || block instanceof TrappedChestBlock || block instanceof BarrelBlock;
    }

    public static boolean isShulkerItem(ItemStack stack) {
        return !stack.isEmpty() && stack.is(h -> h.is(ItemTags.SHULKER_BOXES));
    }

    public static int slotCount(Level level, BlockPos pos) {
        return otherHalf(level, pos) != null ? 54 : 27;
    }

    public static int slotCount(Level level, BlockPos canonical, String containerType, int usedStacks) {
        return level != null && level.isLoaded(canonical) && isContainerBlock(level.getBlockState(canonical))
            ? slotCount(level, canonical)
            : estimatedSlots(containerType, usedStacks);
    }

    public static int estimatedSlots(String containerType, int usedStacks) {
        if (!"chest".equals(containerType) && !"copper_chest".equals(containerType)) {
            return 27;
        } else {
            return usedStacks > 27 ? 54 : 27;
        }
    }

    public static String serverId() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return "unknown";
        } else if (mc.getCurrentServer() != null) {
            return sanitizeFileName(mc.getCurrentServer().ip);
        } else {
            return mc.isLocalServer() && mc.getSingleplayerServer() != null ? "singleplayer_" + sanitizeFileName(mc.getSingleplayerServer().getWorldData().getLevelName()) : "unknown";
        }
    }

    private static String sanitizeFileName(String name) {
        return name != null && !name.isEmpty() ? name.replaceAll("[<>:\"/\\\\|?*]", "_").replaceAll("\\s+", "_").toLowerCase() : "unknown";
    }
}
