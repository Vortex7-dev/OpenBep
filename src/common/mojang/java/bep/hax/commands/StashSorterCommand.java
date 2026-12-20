package bep.hax.commands;

import bep.hax.modules.chesttracker.ChestTrackerDataManager;
import bep.hax.modules.chesttracker.ChestTrackerDataV2;
import bep.hax.modules.chesttracker.TrackedContainer;
import bep.hax.modules.stashsorter.StashSorter;
import bep.hax.modules.stashsorter.data.ChestPin;
import bep.hax.modules.stashsorter.data.SortZone;
import bep.hax.util.ContainerGeometry;
import bep.hax.util.Lang;
import bep.hax.util.SortGroupKey;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

public class StashSorterCommand extends Command {
    public StashSorterCommand() {
        super("stashsorter", "Controls the stash sorter.", new String[]{"sorter"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("start").executes(ctx -> {
            this.module().startSorting();
            return 1;
        }));
        builder.then(literal("stop").executes(ctx -> {
            this.module().stopSorting();
            this.info("Stopped.", new Object[0]);
            return 1;
        }));
        builder.then(literal("pause").executes(ctx -> {
            StashSorter module = this.module();
            if (!module.isActive()) {
                this.error("Sorter is not running.", new Object[0]);
            } else {
                module.pauseSorting();
            }

            return 1;
        }));
        builder.then(literal("resume").executes(ctx -> {
            StashSorter module = this.module();
            if (module.isActive() && module.isPaused()) {
                module.resumeSorting();
            } else {
                this.error("Sorter is not paused.", new Object[0]);
            }

            return 1;
        }));
        builder.then(
            literal("status")
                .executes(
                    ctx -> {
                        StashSorter module = this.module();
                        this.info(module.statusLine(), new Object[0]);
                        List<SortZone> areas = module.getWorldStore().sourceZones(module.currentDimension());
                        if (areas.isEmpty()) {
                            this.info("  no sorting area \u2014 run '.sorter area' and click two corners", new Object[0]);
                        }

                        for (SortZone z : areas) {
                            this.info("  area: (highlight)%s(default) (%s blocks, full height)", new Object[]{z.corners(), z.footprint()});
                        }

                        Set<BlockPos> seen = new HashSet<>();

                        for (ChestPin pin : module.getWorldStore().pinsFor(module.currentDimension())) {
                            BlockPos canonical = mc.level != null ? ContainerGeometry.canonical(mc.level, pin.pos()) : pin.pos();
                            if (seen.add(canonical)) {
                                this.info(
                                    "  pinned: (highlight)%s(default) -> %s",
                                    new Object[]{Lang.tr(SortGroupKey.friendlyName(pin.groupKey)), canonical.toShortString()}
                                );
                            }
                        }

                        return 1;
                    }
                )
        );
        builder.then(literal("pin").executes(ctx -> {
            StashSorter module = this.module();
            BlockPos pos = module.lookedAtContainer();
            if (pos == null) {
                this.error("Look at a chest or barrel first.", new Object[0]);
                return 1;
            } else {
                String key = this.pinKeyFor(pos);
                if (key == null) {
                    this.error("Hold the item or shulker this chest is for (or open the chest once so it's indexed).", new Object[0]);
                    return 1;
                } else {
                    String dim = module.currentDimension();
                    module.getWorldStore().setPin(pos, dim, key);
                    BlockPos other = ContainerGeometry.otherHalf(mc.level, pos);
                    if (other != null) {
                        module.getWorldStore().setPin(other, dim, key);
                    }

                    this.info("Pinned %s as the home for (highlight)%s(default).", new Object[]{pos.toShortString(), Lang.tr(SortGroupKey.friendlyName(key))});
                    return 1;
                }
            }
        }));
        builder.then(literal("unpin").executes(ctx -> {
            StashSorter module = this.module();
            BlockPos pos = module.lookedAtContainer();
            if (pos == null) {
                this.error("Look at a chest or barrel first.", new Object[0]);
                return 1;
            } else {
                String dim = module.currentDimension();
                boolean removed = module.getWorldStore().clearPin(pos, dim);
                BlockPos other = ContainerGeometry.otherHalf(mc.level, pos);
                if (other != null) {
                    removed |= module.getWorldStore().clearPin(other, dim);
                }

                if (removed) {
                    this.info("Unpinned %s.", new Object[]{pos.toShortString()});
                } else {
                    this.error("That chest isn't pinned.", new Object[0]);
                }

                return 1;
            }
        }));
        builder.then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)literal("area").executes(ctx -> {
            this.module().startAreaSelection();
            return 1;
        })).then(literal("clear").executes(ctx -> {
            StashSorter module = this.module();
            int n = module.getWorldStore().clearSourceZones(module.currentDimension());
            this.info(n > 0 ? "Removed %d sorting area(s)." : "No sorting area set in this dimension.", new Object[]{n});
            return 1;
        }))).then(literal("cancel").executes(ctx -> {
            this.module().cancelSelection();
            this.info("Area selection cancelled.", new Object[0]);
            return 1;
        })));
    }

    private StashSorter module() {
        return (StashSorter)Modules.get().get(StashSorter.class);
    }

    private String pinKeyFor(BlockPos pos) {
        ItemStack held = mc.player.getMainHandItem();
        if (!held.isEmpty()) {
            return SortGroupKey.of(held);
        } else {
            ChestTrackerDataV2 data = ChestTrackerDataManager.getData();
            if (data == null) {
                return null;
            } else {
                String dim = this.module().currentDimension();
                TrackedContainer tc = data.getContainer(pos, dim);
                if (tc == null) {
                    BlockPos other = ContainerGeometry.otherHalf(mc.level, pos);
                    if (other != null) {
                        tc = data.getContainer(other, dim);
                    }
                }

                if (tc == null) {
                    return null;
                } else {
                    String best = null;
                    int bestCount = 0;

                    for (Entry<String, Integer> e : tc.getTopLevelSignatureCounts().entrySet()) {
                        if (e.getValue() > bestCount) {
                            best = e.getKey();
                            bestCount = e.getValue();
                        }
                    }

                    return best;
                }
            }
        }
    }
}
