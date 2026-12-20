package bep.hax.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import java.util.Map.Entry;

public final class SortGroupKey {
    public static final String SHULKER_PREFIX = "shulker#";
    public static final String EMPTY_SHULKERS = "shulker#empty";
    public static final String KIT_SHULKERS = "shulker#kits";
    public static final String MISC_SHULKERS = "shulker#misc";
    public static final String MIXED_ITEMS = "mixed#items";
    public static final String OVERFLOW_SHULKERS = "shulker#overflow";
    public static final String OVERFLOW_ITEMS = "mixed#overflow";
    private static final int DOMINANT_PERCENT = 60;

    private SortGroupKey() {
    }

    public static String of(ItemStack s) {
        if (s == null || s.isEmpty()) {
            return "";
        } else if (!ContainerGeometry.isShulkerItem(s)) {
            return ItemSignature.of(s);
        } else {
            Map<Item, Integer> stackShare = new HashMap<>();
            int totalStacks = 0;

            for (ItemStack nested : ShulkerDataParser.parseShulkerContentsAsList(s)) {
                if (nested != null && !nested.isEmpty()) {
                    stackShare.merge(nested.getItem(), 1, Integer::sum);
                    totalStacks++;
                }
            }

            if (stackShare.isEmpty()) {
                return "shulker#empty";
            } else {
                Item top = null;
                int topStacks = 0;

                for (Entry<Item, Integer> e : stackShare.entrySet()) {
                    if (e.getValue() > topStacks) {
                        top = e.getKey();
                        topStacks = e.getValue();
                    }
                }

                if (stackShare.size() != 1 && topStacks * 100 < 60 * totalStacks) {
                    List<String> ids = new ArrayList<>();

                    for (Item item : stackShare.keySet()) {
                        ids.add(BuiltInRegistries.ITEM.getKey(item).toString());
                    }

                    return format(ids);
                } else {
                    return "shulker#" + BuiltInRegistries.ITEM.getKey(top);
                }
            }
        }
    }

    public static boolean isExactKitKey(String key) {
        return isShulkerKey(key) && key.indexOf(44) >= 0;
    }

    public static String fallbackKey(String key) {
        if (isExactKitKey(key)) {
            return "shulker#kits";
        } else {
            return isShulkerKey(key) && !"shulker#empty".equals(key) && !"shulker#kits".equals(key) && !"shulker#overflow".equals(key) ? "shulker#misc" : key;
        }
    }

    public static String overflowKey(String key) {
        return isShulkerGroup(key) ? "shulker#overflow" : "mixed#overflow";
    }

    public static boolean isOverflowKey(String key) {
        return "shulker#overflow".equals(key) || "mixed#overflow".equals(key);
    }

    public static String format(Collection<String> contentIds) {
        return contentIds.isEmpty() ? "shulker#empty" : "shulker#" + String.join(",", new TreeSet<>(contentIds));
    }

    public static boolean isShulkerKey(String key) {
        return key.startsWith("shulker#");
    }

    public static boolean isShulkerGroup(String key) {
        return isShulkerKey(key) || itemPath(key).endsWith("shulker_box");
    }

    public static String friendlyName(String key) {
        if ("shulker#empty".equals(key)) {
            return "empty shulkers";
        } else if ("shulker#kits".equals(key)) {
            return "kit shulkers";
        } else if ("shulker#misc".equals(key)) {
            return "misc shulkers";
        } else if ("shulker#overflow".equals(key)) {
            return "mixed shulkers";
        } else if ("mixed#items".equals(key)) {
            return "mixed items";
        } else if ("mixed#overflow".equals(key)) {
            return "overflow items";
        } else if (isShulkerKey(key)) {
            String[] ids = key.substring("shulker#".length()).split(",");
            if (ids.length == 1) {
                return path(ids[0]) + " shulkers";
            } else {
                StringBuilder sb = new StringBuilder("kits (").append(path(ids[0])).append(", ").append(path(ids[1]));
                if (ids.length > 2) {
                    sb.append(", +").append(ids.length - 2).append(" more");
                }

                return sb.append(")").toString();
            }
        } else {
            int bar = key.indexOf(124);
            String name = path(bar >= 0 ? key.substring(0, bar) : key);
            boolean enchanted = bar >= 0 && bar < key.length() - 1;
            return enchanted ? name + " (enchanted)" : name;
        }
    }

    public static String looseItemId(String key) {
        int bar = key.indexOf(124);
        return bar >= 0 ? key.substring(0, bar) : key;
    }

    public static List<String> shulkerContentIds(String key) {
        return isShulkerKey(key)
                && !"shulker#empty".equals(key)
                && !"shulker#kits".equals(key)
                && !"shulker#misc".equals(key)
                && !"shulker#overflow".equals(key)
            ? List.of(key.substring("shulker#".length()).split(","))
            : List.of();
    }

    public static ItemStack iconStack(String key) {
        if ("mixed#items".equals(key) || "mixed#overflow".equals(key)) {
            return new ItemStack(Items.CHEST);
        } else {
            return isShulkerKey(key) ? new ItemStack(Items.SHULKER_BOX) : stackFromId(looseItemId(key));
        }
    }

    public static ItemStack badgeStack(String key) {
        List<String> ids = shulkerContentIds(key);
        return ids.isEmpty() ? ItemStack.EMPTY : stackFromId(ids.get(0));
    }

    private static ItemStack stackFromId(String id) {
        Identifier ident = Identifier.tryParse(id);
        return ident != null && BuiltInRegistries.ITEM.containsKey(ident)
            ? new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(ident))
            : ItemStack.EMPTY;
    }

    private static String itemPath(String sig) {
        int bar = sig.indexOf(124);
        return path(bar >= 0 ? sig.substring(0, bar) : sig);
    }

    private static String path(String id) {
        int colon = id.indexOf(58);
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
