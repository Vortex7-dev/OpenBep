package bep.hax.util;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.block.TrappedChestBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.block.BarrelBlock;
import org.jetbrains.annotations.Nullable;

public final class ContainerGeometry {
    private ContainerGeometry() {
    }

    @Nullable
    public static BlockPos otherHalf(World level, BlockPos pos) {
        if (level == null) {
            return null;
        } else {
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (!(block instanceof ChestBlock) && !(block instanceof TrappedChestBlock)) {
                return null;
            } else if (state.contains(ChestBlock.CHEST_TYPE) && state.contains(ChestBlock.FACING)) {
                if (state.get(ChestBlock.CHEST_TYPE) == ChestType.SINGLE) {
                    return null;
                } else {
                    Direction connected = ChestBlock.getFacing(state);
                    BlockState otherState = level.getBlockState(pos.offset(connected));
                    Block otherBlock = otherState.getBlock();
                    if (!(otherBlock instanceof ChestBlock)) {
                        return null;
                    } else {
                        return block instanceof TrappedChestBlock != (otherBlock instanceof TrappedChestBlock) ? null : pos.offset(connected);
                    }
                }
            } else {
                return null;
            }
        }
    }

    public static BlockPos canonical(World level, BlockPos pos) {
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
        return !stack.isEmpty() && stack.isIn(ItemTags.SHULKER_BOXES);
    }

    public static int slotCount(World level, BlockPos pos) {
        return otherHalf(level, pos) != null ? 54 : 27;
    }

    public static int slotCount(World level, BlockPos canonical, String containerType, int usedStacks) {
        return level != null && level.isPosLoaded(canonical) && isContainerBlock(level.getBlockState(canonical))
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
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) {
            return "unknown";
        } else if (mc.getCurrentServerEntry() != null) {
            return sanitizeFileName(mc.getCurrentServerEntry().address);
        } else {
            return mc.isInSingleplayer() && mc.getServer() != null ? "singleplayer_" + sanitizeFileName(mc.getServer().getSaveProperties().getLevelName()) : "unknown";
        }
    }

    private static String sanitizeFileName(String name) {
        return name != null && !name.isEmpty() ? name.replaceAll("[<>:\"/\\\\|?*]", "_").replaceAll("\\s+", "_").toLowerCase() : "unknown";
    }
}
