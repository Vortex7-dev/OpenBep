package bep.hax.util.printer;

import bep.hax.util.LogUtil;
import com.google.common.collect.UnmodifiableIterator;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialCache;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.materials.MaterialListUtils;
import fi.dy.masa.litematica.schematic.placement.PlacementManagerDaemonHandler;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement.RequiredEnabled;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.ChunkSchematic;
import fi.dy.masa.litematica.world.ChunkSchematicState;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.position.LayerRange;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

public final class SchematicAccess {
    private SchematicAccess() {
    }

    public static WorldSchematic getWorld() {
        return SchematicWorldHandler.getSchematicWorld();
    }

    public static SchematicPlacement getSelectedPlacement() {
        SchematicPlacementManager mgr = DataManager.getSchematicPlacementManager();
        return mgr == null ? null : mgr.getSelectedSchematicPlacement();
    }

    public static boolean hasActivePlacement() {
        SchematicPlacement p = getSelectedPlacement();
        return p != null && p.isEnabled();
    }

    public static boolean hasEnabledPlacement() {
        SchematicPlacementManager mgr = DataManager.getSchematicPlacementManager();
        if (mgr == null) {
            return false;
        } else {
            for (SchematicPlacement p : mgr.getAllSchematicsPlacements()) {
                if (p.isEnabled()) {
                    return true;
                }
            }

            return false;
        }
    }

    public static boolean isWithinRenderLayers(BlockPos pos) {
        LayerRange range = DataManager.getRenderLayerRange();
        return range == null || range.isPositionWithinRange(pos);
    }

    public static List<PrinterRegion> getSelectedRegions() {
        SchematicPlacement placement = getSelectedPlacement();
        if (placement == null) {
            return List.of();
        } else {
            List<PrinterRegion> out = new ArrayList<>();
            addRegions(placement, out);
            return out;
        }
    }

    public static List<PrinterRegion> getCountRegions() {
        SchematicPlacement selected = getSelectedPlacement();
        return selected != null && selected.isEnabled() ? getSelectedRegions() : getEnabledRegions();
    }

    public static List<PrinterRegion> getEnabledRegions() {
        SchematicPlacementManager mgr = DataManager.getSchematicPlacementManager();
        if (mgr == null) {
            return List.of();
        } else {
            List<PrinterRegion> out = new ArrayList<>();

            for (SchematicPlacement p : mgr.getAllSchematicsPlacements()) {
                if (p.isEnabled()) {
                    addRegions(p, out);
                }
            }

            return out;
        }
    }

    private static void addRegions(SchematicPlacement placement, List<PrinterRegion> out) {
        UnmodifiableIterator regions = placement.getSubRegionBoxes(RequiredEnabled.PLACEMENT_ENABLED).values().iterator();

        while (regions.hasNext()) {
            Box box = (Box)regions.next();
            BlockPos p1 = box.getPos1();
            BlockPos p2 = box.getPos2();
            if (p1 != null && p2 != null) {
                out.add(
                    new PrinterRegion(
                        Math.min(p1.getX(), p2.getX()),
                        Math.min(p1.getY(), p2.getY()),
                        Math.min(p1.getZ(), p2.getZ()),
                        Math.max(p1.getX(), p2.getX()),
                        Math.max(p1.getY(), p2.getY()),
                        Math.max(p1.getZ(), p2.getZ())
                    )
                );
            }
        }
    }

    public static LevelChunk getSchematicChunk(int chunkX, int chunkZ) {
        WorldSchematic world = getWorld();
        if (world == null) {
            return null;
        } else {
            ChunkSchematic chunk = world.getChunkSource().getChunkIfExists(chunkX, chunkZ);
            if (chunk != null && chunk.getState().atLeast(ChunkSchematicState.FILLED)) {
                return PlacementManagerDaemonHandler.INSTANCE.hasAnyTasksFor(chunkX, chunkZ) ? null : chunk;
            } else {
                return null;
            }
        }
    }

    public static BlockState getTargetState(BlockPos pos) {
        WorldSchematic world = getWorld();
        return world == null ? null : world.getBlockState(pos);
    }

    public static ItemStack getRequiredItem(BlockState state, BlockPos pos) {
        return MaterialCache.getInstance().getRequiredBuildItemForState(state, getWorld(), pos);
    }

    public static List<PrinterMaterial> toMaterials(Object2IntOpenHashMap<BlockState> total, Object2IntOpenHashMap<BlockState> missing) {
        if (MeteorClient.mc.player == null) {
            return List.of();
        } else {
            List<?> entries = SchematicAccess.MaterialListCall.invoke(total, missing, MeteorClient.mc.player);
            List<PrinterMaterial> out = new ArrayList<>();

            for (Object o : entries) {
                if (o instanceof MaterialListEntry entry && entry.getCountMissing() > 0) {
                    out.add(new PrinterMaterial(entry.getStack(), entry.getCountMissing(), entry.getCountAvailable()));
                }
            }

            out.sort((a, b) -> Integer.compare(b.remaining(), a.remaining()));
            return out;
        }
    }

    private static final class MaterialListCall {
        private static final MethodHandle HANDLE;
        private static final int ARITY;
        private static boolean failed;

        private MaterialListCall() {
        }

        static List<?> invoke(Object2IntOpenHashMap<BlockState> total, Object2IntOpenHashMap<BlockState> missing, Player player) {
            if (failed) {
                return List.of();
            } else {
                try {
                    return switch (ARITY) {
                            case 4 -> (Object)HANDLE.invoke(
                                (Object2IntOpenHashMap)total,
                                (Object2IntOpenHashMap)missing,
                                (Object2IntOpenHashMap)(new Object2IntOpenHashMap()),
                                (Player)player
                            );
                            case 7 -> (Object)HANDLE.invoke(
                                (Object2IntOpenHashMap)total,
                                (Object2IntOpenHashMap)missing,
                                (Object2IntOpenHashMap)(new Object2IntOpenHashMap()),
                                (Object2IntOpenHashMap)(new Object2IntOpenHashMap()),
                                (Object2IntOpenHashMap)(new Object2IntOpenHashMap()),
                                (Object2IntOpenHashMap)(new Object2IntOpenHashMap()),
                                (Player)player
                            );
                            default -> null;
                        } instanceof List<?> list
                        ? list
                        : List.of();
                } catch (Throwable materialError) {
                    failed = true;
                    LogUtil.warn("Litematica's material list failed (" + materialError + "); the Printer material count stays empty.");
                    return List.of();
                }
            }
        }

        static {
            Class<?> map = Object2IntOpenHashMap.class;
            Lookup lookup = MethodHandles.publicLookup();
            MethodHandle handle = null;
            int arity = 0;

            try {
                handle = lookup.findStatic(
                    MaterialListUtils.class, "getMaterialList", MethodType.methodType(List.class, map, map, map, map, map, map, Player.class)
                );
                arity = 7;
            } catch (LinkageError | ReflectiveOperationException shortSignatureMissing) {
                try {
                    handle = lookup.findStatic(MaterialListUtils.class, "getMaterialList", MethodType.methodType(List.class, map, map, map, Player.class));
                    arity = 4;
                } catch (LinkageError | ReflectiveOperationException noSignatureFound) {
                    LogUtil.warn("Litematica's MaterialListUtils.getMaterialList has no known signature; the Printer material count stays empty.");
                }
            }

            HANDLE = handle;
            ARITY = arity;
        }
    }
}
