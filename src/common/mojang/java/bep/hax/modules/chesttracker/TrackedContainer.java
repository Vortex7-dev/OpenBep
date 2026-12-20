package bep.hax.modules.chesttracker;

import bep.hax.util.ContainerGeometry;
import bep.hax.util.ItemSignature;
import bep.hax.util.ShulkerDataParser;
import bep.hax.util.SortGroupKey;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ItemLike;

public class TrackedContainer {
    private static final int SHULKER_SLOTS = 27;
    private final BlockPos position;
    private final String dimension;
    private String customName;
    private final Map<String, Integer> items;
    private final Map<String, Integer> sigCounts;
    private final Map<String, Integer> topSigCounts;
    private final List<ItemStack> itemStacks;
    private long lastUpdated;
    private String containerType;
    private JsonObject json;

    public TrackedContainer(BlockPos position, String dimension, String containerType) {
        this.position = position;
        this.dimension = dimension;
        this.containerType = containerType;
        this.items = new HashMap<>();
        this.sigCounts = new HashMap<>();
        this.topSigCounts = new HashMap<>();
        this.itemStacks = new ArrayList<>();
        this.customName = null;
        this.lastUpdated = System.currentTimeMillis();
    }

    public void updateContents(List<ItemStack> stacks) {
        this.items.clear();
        this.sigCounts.clear();
        this.topSigCounts.clear();
        this.itemStacks.clear();

        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()) {
                String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                this.items.put(itemId, this.items.getOrDefault(itemId, 0) + stack.getCount());
                String sig = ItemSignature.of(stack);
                this.sigCounts.merge(sig, stack.getCount(), Integer::sum);
                this.topSigCounts.merge(SortGroupKey.of(stack), stack.getCount(), Integer::sum);
                this.itemStacks.add(stack.copy());
                this.indexNestedItems(stack);
            }
        }

        this.lastUpdated = System.currentTimeMillis();
        this.json = null;
    }

    private void indexNestedItems(ItemStack stack) {
        if (ContainerGeometry.isShulkerItem(stack)) {
            for (ItemStack nested : ShulkerDataParser.parseShulkerContentsAsList(stack)) {
                if (nested != null && !nested.isEmpty()) {
                    String itemId = BuiltInRegistries.ITEM.getKey(nested.getItem()).toString();
                    this.items.put(itemId, this.items.getOrDefault(itemId, 0) + nested.getCount());
                    this.sigCounts.merge(ItemSignature.of(nested), nested.getCount(), Integer::sum);
                }
            }
        }
    }

    public boolean containsItem(Item item) {
        String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
        return this.items.containsKey(itemId);
    }

    public boolean containsSignature(String sig) {
        return this.sigCounts.containsKey(sig);
    }

    public int getSignatureCount(String sig) {
        return this.sigCounts.getOrDefault(sig, 0);
    }

    public int getItemCount(String itemId) {
        return this.items.getOrDefault(itemId, 0);
    }

    public Map<String, Integer> getItems() {
        return new HashMap<>(this.items);
    }

    public Map<String, Integer> getTopLevelSignatureCounts() {
        return new HashMap<>(this.topSigCounts);
    }

    public List<ItemStack> getItemStacks() {
        return new ArrayList<>(this.itemStacks);
    }

    public BlockPos getPosition() {
        return this.position;
    }

    public String getCustomName() {
        return this.customName;
    }

    public long getLastUpdated() {
        return this.lastUpdated;
    }

    public String getContainerType() {
        return this.containerType;
    }

    public boolean isEmpty() {
        return this.items.isEmpty();
    }

    public JsonObject toJson() {
        JsonObject cached = this.json;
        if (cached != null) {
            return cached;
        } else {
            JsonObject json = new JsonObject();
            json.addProperty("x", this.position.getX());
            json.addProperty("y", this.position.getY());
            json.addProperty("z", this.position.getZ());
            json.addProperty("dimension", this.dimension);
            json.addProperty("type", this.containerType);
            json.addProperty("lastUpdated", this.lastUpdated);
            if (this.customName != null) {
                json.addProperty("customName", this.customName);
            }

            JsonObject itemsJson = new JsonObject();

            for (Entry<String, Integer> entry : this.items.entrySet()) {
                itemsJson.addProperty(entry.getKey(), entry.getValue());
            }

            json.add("items", itemsJson);
            JsonObject sigsJson = new JsonObject();

            for (Entry<String, Integer> entry : this.sigCounts.entrySet()) {
                sigsJson.addProperty(entry.getKey(), entry.getValue());
            }

            json.add("sigs", sigsJson);
            JsonObject topSigsJson = new JsonObject();

            for (Entry<String, Integer> entry : this.topSigCounts.entrySet()) {
                topSigsJson.addProperty(entry.getKey(), entry.getValue());
            }

            json.add("topSigs", topSigsJson);
            JsonArray stacksJson = new JsonArray();

            for (ItemStack stack : this.itemStacks) {
                JsonObject s = new JsonObject();
                s.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                s.addProperty("count", stack.getCount());
                if (ContainerGeometry.isShulkerItem(stack)) {
                    JsonArray nestedJson = new JsonArray();

                    for (ItemStack nested : ShulkerDataParser.parseShulkerContentsAsList(stack)) {
                        if (nested != null && !nested.isEmpty()) {
                            JsonObject n = new JsonObject();
                            n.addProperty("id", BuiltInRegistries.ITEM.getKey(nested.getItem()).toString());
                            n.addProperty("count", nested.getCount());
                            nestedJson.add(n);
                        }
                    }

                    if (!nestedJson.isEmpty()) {
                        s.add("nested", nestedJson);
                    }
                }

                stacksJson.add(s);
            }

            json.add("stacks", stacksJson);
            this.json = json;
            return json;
        }
    }

    public static TrackedContainer fromJson(JsonObject json) {
        BlockPos pos = new BlockPos(json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt());
        String dimension = json.get("dimension").getAsString();
        String type = json.has("type") ? json.get("type").getAsString() : "chest";
        TrackedContainer container = new TrackedContainer(pos, dimension, type);
        if (json.has("customName")) {
            container.customName = json.get("customName").getAsString();
        }

        if (json.has("lastUpdated")) {
            container.lastUpdated = json.get("lastUpdated").getAsLong();
        }

        if (json.has("items")) {
            JsonObject itemsJson = json.getAsJsonObject("items");

            for (String key : itemsJson.keySet()) {
                container.items.put(key, itemsJson.get(key).getAsInt());
            }
        }

        if (json.has("sigs")) {
            JsonObject sigsJson = json.getAsJsonObject("sigs");

            for (String key : sigsJson.keySet()) {
                container.sigCounts.put(key, sigsJson.get(key).getAsInt());
            }
        }

        if (json.has("stacks")) {
            for (JsonElement el : json.getAsJsonArray("stacks")) {
                JsonObject s = el.getAsJsonObject();
                Identifier id = Identifier.tryParse(s.get("id").getAsString());
                if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                    int count = s.get("count").getAsInt();
                    if (count > 0) {
                        ItemStack stack = new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(id), count);
                        if (s.has("nested")) {
                            List<ItemStack> nested = new ArrayList<>();

                            for (JsonElement ne : s.getAsJsonArray("nested")) {
                                if (nested.size() >= 27) {
                                    break;
                                }

                                JsonObject n = ne.getAsJsonObject();
                                Identifier nid = Identifier.tryParse(n.get("id").getAsString());
                                if (nid != null && BuiltInRegistries.ITEM.containsKey(nid)) {
                                    int ncount = n.get("count").getAsInt();
                                    if (ncount > 0) {
                                        nested.add(new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(nid), ncount));
                                    }
                                }
                            }

                            if (!nested.isEmpty()) {
                                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(nested));
                            }
                        }

                        container.itemStacks.add(stack);
                    }
                }
            }
        }

        if (json.has("topSigs")) {
            JsonObject topSigsJson = json.getAsJsonObject("topSigs");

            for (String key : topSigsJson.keySet()) {
                container.topSigCounts.put(key, topSigsJson.get(key).getAsInt());
            }
        } else {
            for (ItemStack stack : container.itemStacks) {
                container.topSigCounts.merge(ItemSignature.of(stack), stack.getCount(), Integer::sum);
            }
        }

        return container;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        } else {
            return !(obj instanceof TrackedContainer other) ? false : this.position.equals(other.position) && this.dimension.equals(other.dimension);
        }
    }

    @Override
    public int hashCode() {
        return this.position.hashCode() * 31 + this.dimension.hashCode();
    }
}
