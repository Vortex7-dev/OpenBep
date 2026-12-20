package bep.hax.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemConvertible;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.Identifier;
import net.minecraft.registry.Registries;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.DataComponentTypes;

public class ShulkerDataParser {
    public ShulkerDataParser() {
    }

    public static Map<Item, Integer> parseShulkerContents(ItemStack shulkerStack) {
        Map<Item, Integer> itemCounts = new HashMap<>();
        ContainerComponent container = (ContainerComponent)shulkerStack.get(DataComponentTypes.CONTAINER);
        if (container != null) {
            for (ItemStack itemStack : container.stream().toList()) {
                if (!itemStack.isEmpty()) {
                    itemCounts.merge(itemStack.getItem(), itemStack.getCount(), Integer::sum);
                }
            }

            if (!itemCounts.isEmpty()) {
                return itemCounts;
            }
        }

        NbtComponent customData = (NbtComponent)shulkerStack.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT);
        if (customData != null && !customData.isEmpty()) {
            NbtCompound nbt = customData.copyNbt();
            if (nbt != null && nbt.contains("BlockEntityTag")) {
                NbtCompound blockEntityTag = nbt.getCompound("BlockEntityTag");
                if (blockEntityTag != null) {
                    if (blockEntityTag.contains("Items")) {
                        NbtList items = blockEntityTag.getList("Items", 10);
                        if (true) {

                            for (int i = 0; i < items.size(); i++) {
                                NbtCompound itemOpt = (NbtCompound)items.get(i);
                                if (itemOpt != null) {
                                    ItemStack parsed = parseItemFromNbt(itemOpt);
                                    if (!parsed.isEmpty()) {
                                        itemCounts.merge(parsed.getItem(), parsed.getCount(), Integer::sum);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return itemCounts;
    }

    public static List<ItemStack> parseShulkerContentsAsList(ItemStack shulkerStack) {
        List<ItemStack> items = new ArrayList<>();
        ContainerComponent container = (ContainerComponent)shulkerStack.get(DataComponentTypes.CONTAINER);
        if (container != null) {
            container.stream().forEach(stack -> {
                if (stack != null && !stack.isEmpty()) {
                    items.add(stack.copy());
                }
            });
            if (!items.isEmpty()) {
                return items;
            }
        }

        Map<Item, Integer> counts = parseShulkerContents(shulkerStack);

        for (Entry<Item, Integer> entry : counts.entrySet()) {
            int count = entry.getValue();
            int maxStack = entry.getKey().getDefaultStack().getMaxCount();

            while (count > 0) {
                int stackSize = Math.min(count, maxStack);
                items.add(new ItemStack((ItemConvertible)entry.getKey(), stackSize));
                count -= stackSize;
            }
        }

        return items;
    }

    private static ItemStack parseItemFromNbt(NbtCompound itemTag) {
        String id = itemTag.getString("id");
        if (id.isEmpty()) {
            return ItemStack.EMPTY;
        } else {
            int count = 1;
            if (itemTag.contains("count")) {
                count = itemTag.getInt("count");
            } else if (itemTag.contains("Count")) {
                count = itemTag.getByte("Count");
            }

            Identifier itemId = Identifier.tryParse(id);
            if (itemId == null) {
                return ItemStack.EMPTY;
            } else {
                Item item = (Item)Registries.ITEM.get(itemId);
                return item != null && item != Registries.ITEM.get(Registries.ITEM.getDefaultId())
                    ? new ItemStack(item, count)
                    : ItemStack.EMPTY;
            }
        }
    }
}
