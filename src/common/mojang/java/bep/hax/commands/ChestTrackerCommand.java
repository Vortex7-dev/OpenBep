package bep.hax.commands;

import bep.hax.modules.chesttracker.ChestTrackerModule;
import bep.hax.modules.chesttracker.TrackedContainer;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class ChestTrackerCommand extends Command {
    public ChestTrackerCommand() {
        super("chesttracker", "Search for items in tracked containers.", new String[]{"ct", "track"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(((LiteralArgumentBuilder)literal("search").then(literal("hand").executes(context -> {
            ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
            if (module == null || !module.isActive()) {
                this.error("\u00a7cModule off!", new Object[0]);
                return 1;
            } else if (mc.player == null) {
                this.error("\u00a7cNot in-game!", new Object[0]);
                return 1;
            } else {
                ItemStack held = mc.player.getMainHandItem();
                if (held.isEmpty()) {
                    this.error("\u00a7cHand empty!", new Object[0]);
                    return 1;
                } else {
                    this.searchAndDisplay(module, held.getItem());
                    return 1;
                }
            }
        }))).then(argument("item", StringArgumentType.greedyString()).executes(context -> {
            ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
            if (module != null && module.isActive()) {
                String itemName = StringArgumentType.getString(context, "item");
                Item item = this.findItem(itemName);
                if (item == null) {
                    this.error("\u00a7cUnknown: %s", new Object[]{itemName});
                    return 1;
                } else {
                    this.searchAndDisplay(module, item);
                    return 1;
                }
            } else {
                this.error("\u00a7cModule off!", new Object[0]);
                return 1;
            }
        })));
        builder.then(((LiteralArgumentBuilder)literal("clear").then(literal("all").executes(context -> {
            ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
            if (module != null && module.isActive()) {
                module.getSharedData().clearAll();
                this.info("\u00a7aCleared all", new Object[0]);
                return 1;
            } else {
                this.error("\u00a7cModule off!", new Object[0]);
                return 1;
            }
        }))).then(literal("dimension").executes(context -> {
            ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
            if (module != null && module.isActive()) {
                module.getSharedData().clearCurrentDimension();
                this.info("\u00a7aCleared dimension", new Object[0]);
                return 1;
            } else {
                this.error("\u00a7cModule off!", new Object[0]);
                return 1;
            }
        })));
        builder.then(literal("export").executes(context -> {
            ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
            if (module != null && module.isActive()) {
                try {
                    String fn = "export_" + new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date()) + ".json";
                    module.getSharedData().exportData(fn);
                    this.info("\u00a7aExported: \u00a7f%s", new Object[]{fn});
                } catch (Exception var4) {
                    this.error("\u00a7cFailed: %s", new Object[]{var4.getMessage()});
                }

                return 1;
            } else {
                this.error("\u00a7cModule off!", new Object[0]);
                return 1;
            }
        }));
        builder.then(
            literal("nearby")
                .then(
                    argument("radius", IntegerArgumentType.integer(1, 128))
                        .executes(
                            context -> {
                                ChestTrackerModule module = (ChestTrackerModule)Modules.get().get(ChestTrackerModule.class);
                                if (module != null && module.isActive()) {
                                    if (mc.player == null) {
                                        this.error("\u00a7cNot in-game!", new Object[0]);
                                        return 1;
                                    } else {
                                        int r = IntegerArgumentType.getInteger(context, "radius");
                                        List<TrackedContainer> all = module.getSharedData().getAllContainers();
                                        int found = 0;
                                        this.info("\u00a7e\u00a7lNearby (<%sm):", new Object[]{r});

                                        for (TrackedContainer c : all) {
                                            BlockPos p = c.getPosition();
                                            double d = Math.sqrt(
                                                mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)
                                            );
                                            if (d <= r) {
                                                String col = d <= module.getRenderDistance() ? "\u00a7a" : "\u00a77";
                                                this.info(
                                                    "%s[%d,%d,%d] \u00a7e%.0fm \u00a7b%d\u00a77items%s",
                                                    new Object[]{
                                                        col,
                                                        p.getX(),
                                                        p.getY(),
                                                        p.getZ(),
                                                        d,
                                                        c.getItems().size(),
                                                        c.isEmpty() ? " \u00a7c\u2717" : ""
                                                    }
                                                );
                                                found++;
                                            }
                                        }

                                        this.info(found > 0 ? "\u00a7a%s found" : "\u00a7cNone found", new Object[]{found});
                                        return 1;
                                    }
                                } else {
                                    this.error("\u00a7cModule off!", new Object[0]);
                                    return 1;
                                }
                            }
                        )
                )
        );
    }

    private void searchAndDisplay(ChestTrackerModule module, Item item) {
        List<TrackedContainer> results = module.getSharedData().searchItem(item);
        String name = new net.minecraft.world.item.ItemStack(item).getHoverName().getString();
        if (results.isEmpty()) {
            this.info("\u00a7cNone found: \u00a7f%s", new Object[]{name});
        } else {
            String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
            int total = 0;
            int near = 0;
            double rd = module.getRenderDistance();
            double rdSq = rd * rd;

            for (TrackedContainer c : results) {
                total += c.getItemCount(itemId);
                if (mc.player != null) {
                    BlockPos p = c.getPosition();
                    if (mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= rdSq) {
                        near++;
                    }
                }
            }

            if (results.size() > 1) {
                this.info("\u00a7a%,d \u00a7f%s \u00a77in \u00a7e%d \u00a77boxes", new Object[]{total, name, results.size()});
            } else {
                this.info("\u00a7a%,d \u00a7f%s \u00a77in \u00a7e%d \u00a77box", new Object[]{total, name, results.size()});
            }

            if (near < results.size()) {
                this.info("\u00a77Lit: \u00a7e%d \u00a77Far: \u00a7c%d", new Object[]{near, results.size() - near});
            }

            module.searchItem(item);
        }
    }

    private Item findItem(String query) {
        query = query.toLowerCase().replace(" ", "_");
        Identifier id = Identifier.tryParse("minecraft:" + query);
        if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
            return (Item)BuiltInRegistries.ITEM.getValue(id);
        } else {
            for (Identifier itemId : BuiltInRegistries.ITEM.keySet()) {
                String path = itemId.getPath();
                if (path.contains(query)) {
                    return (Item)BuiltInRegistries.ITEM.getValue(itemId);
                }
            }

            return null;
        }
    }
}
