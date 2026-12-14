package bep.hax.modules.chesttracker;

import bep.hax.util.ContainerOpenTracker;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.DropperBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TrappedChestBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.math.BlockPos;

/**
 * Keeps the container index current while the ChestTracker module is off.
 * Close listening lives here, on the global event bus, so it does not depend on the module.
 * Only containers already in the index are refreshed, so a disabled module builds no new index.
 */
public final class ChestTrackerIndex {
    private static final ChestTrackerIndex INSTANCE = new ChestTrackerIndex();
    private final ContainerOpenTracker opened = ContainerOpenTracker.get();
    private ScreenHandler menu;
    private BlockPos pos;

    private ChestTrackerIndex() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ChestTrackerIndex get() {
        return INSTANCE;
    }

    @EventHandler
    private void onTick(Pre event) {
        MinecraftClient mc = MeteorClient.mc;
        if (mc == null || mc.player == null || mc.world == null) {
            this.reset();
            return;
        }

        ScreenHandler handler = mc.player.currentScreenHandler;
        boolean open = handler != null && handler != mc.player.playerScreenHandler;
        if (open) {
            this.menu = handler;
            this.pos = this.opened.position(handler);
            return;
        }

        if (this.menu != null) {
            BlockPos closed = this.pos != null ? this.pos : this.opened.closedPosition(this.menu);
            this.record(mc, closed, this.menu);
            this.reset();
        }

        ChestTrackerDataManager.tickAutosave();
    }

    private void record(MinecraftClient mc, BlockPos pos, ScreenHandler menu) {
        if (pos == null || menu == null) {
            return;
        }

        String dimension = mc.world.getRegistryKey().getValue().toString();
        BlockState state = mc.world.getBlockState(pos);
        ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
        if (data == null) {
            return;
        }

        if (!container(state.getBlock())) {
            data.removeContainer(pos, dimension);
            ChestTrackerDataManager.saveData();
            return;
        }

        if (data.getContainer(pos, dimension) == null) {
            return;
        }

        List<ItemStack> items = new ArrayList<>();
        int slots = Math.max(0, menu.slots.size() - 36);

        for (int i = 0; i < slots; i++) {
            ItemStack stack = menu.slots.get(i).getStack();
            if (!stack.isEmpty()) {
                items.add(stack.copy());
            }
        }

        data.trackContainer(pos, dimension, typeName(state.getBlock()), items);
        ChestTrackerDataManager.saveData();
    }

    private void reset() {
        this.menu = null;
        this.pos = null;
    }

    static boolean container(Block block) {
        return block instanceof ChestBlock
            || block instanceof TrappedChestBlock
            || block instanceof BarrelBlock
            || block instanceof ShulkerBoxBlock
            || block instanceof EnderChestBlock
            || block instanceof HopperBlock
            || block instanceof DispenserBlock
            || block instanceof DropperBlock
            || block == Blocks.COPPER_CHEST
            || block == Blocks.EXPOSED_COPPER_CHEST
            || block == Blocks.WEATHERED_COPPER_CHEST
            || block == Blocks.OXIDIZED_COPPER_CHEST
            || block == Blocks.WAXED_COPPER_CHEST
            || block == Blocks.WAXED_EXPOSED_COPPER_CHEST
            || block == Blocks.WAXED_WEATHERED_COPPER_CHEST
            || block == Blocks.WAXED_OXIDIZED_COPPER_CHEST;
    }

    private static String typeName(Block block) {
        if (block == Blocks.COPPER_CHEST
            || block == Blocks.EXPOSED_COPPER_CHEST
            || block == Blocks.WEATHERED_COPPER_CHEST
            || block == Blocks.OXIDIZED_COPPER_CHEST
            || block == Blocks.WAXED_COPPER_CHEST
            || block == Blocks.WAXED_EXPOSED_COPPER_CHEST
            || block == Blocks.WAXED_WEATHERED_COPPER_CHEST
            || block == Blocks.WAXED_OXIDIZED_COPPER_CHEST) {
            return "copper_chest";
        } else if (block instanceof ChestBlock || block instanceof TrappedChestBlock) {
            return "chest";
        } else if (block instanceof BarrelBlock) {
            return "barrel";
        } else if (block instanceof ShulkerBoxBlock) {
            return "shulker_box";
        } else if (block instanceof EnderChestBlock) {
            return "ender_chest";
        } else if (block instanceof HopperBlock) {
            return "hopper";
        } else if (block instanceof DispenserBlock) {
            return "dispenser";
        } else {
            return block instanceof DropperBlock ? "dropper" : "container";
        }
    }
}
