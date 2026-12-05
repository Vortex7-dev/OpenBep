package bep.hax.util;

import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.Registries;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.DataComponentTypes;

public final class ItemSignature {
    private ItemSignature() {
    }

    public static String of(ItemStack s) {
        if (s != null && !s.isEmpty()) {
            String itemId = Registries.ITEM.getId(s.getItem()).toString();
            ItemEnchantmentsComponent ench = s.getItem() == Items.ENCHANTED_BOOK
                ? (ItemEnchantmentsComponent)s.getOrDefault(DataComponentTypes.STORED_ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT)
                : s.getEnchantments();
            List<String> parts = new ArrayList<>();

            for (Entry<RegistryEntry<Enchantment>> e : ench.getEnchantmentEntries()) {
                String id = ((RegistryEntry)e.getKey()).getIdAsString();
                if (id != null && !id.isEmpty()) {
                    parts.add(id + "=" + e.getIntValue());
                }
            }

            return format(itemId, parts);
        } else {
            return "";
        }
    }

    public static String format(String itemId, List<String> enchParts) {
        List<String> sorted = new ArrayList<>(enchParts);
        Collections.sort(sorted);
        return itemId + "|" + String.join(",", sorted);
    }
}
