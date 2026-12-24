package bep.hax.util;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import java.lang.reflect.Method;
import java.time.Duration;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.registry.RegistryKey;
import xaeroplus.module.ModuleManager;
import xaeroplus.module.impl.PaletteNewChunks;
import xaeroplus.util.ChunkScanner;
import xaeroplus.util.ChunkUtils;

public final class NewChunkUtils {
    private static final ReferenceSet<Block> MODERN_OVERWORLD_BLOCKS = ReferenceOpenHashSet.of(
        new Block[]{
            Blocks.COPPER_ORE,
            Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.AMETHYST_BLOCK,
            Blocks.SMOOTH_BASALT,
            Blocks.TUFF,
            Blocks.KELP,
            Blocks.KELP_PLANT,
            Blocks.POINTED_DRIPSTONE,
            Blocks.DRIPSTONE_BLOCK,
            Blocks.DEEPSLATE,
            Blocks.AZALEA,
            Blocks.BIG_DRIPLEAF,
            Blocks.BIG_DRIPLEAF_STEM,
            Blocks.SMALL_DRIPLEAF,
            Blocks.MOSS_BLOCK,
            Blocks.CAVE_VINES,
            Blocks.CAVE_VINES_PLANT
        }
    );
    private static final ReferenceSet<Block> MODERN_NETHER_BLOCKS = ReferenceOpenHashSet.of(
        new Block[]{
            Blocks.ANCIENT_DEBRIS,
            Blocks.BLACKSTONE,
            Blocks.BASALT,
            Blocks.CRIMSON_NYLIUM,
            Blocks.WARPED_NYLIUM,
            Blocks.NETHER_GOLD_ORE,
            BepCompat.chain()
        }
    );
    private static final Method BIOME_SCAN = resolveScan("scanNewChunkBiomePalette", "checkNewChunkBiomePalette", WorldChunk.class, boolean.class);
    private static final Method BLOCKSTATE_SCAN = resolveScan("scanNewChunkBlockStatePalette", "checkNewChunkBlockStatePalette", WorldChunk.class);
    private static final Cache<Long, Boolean> VERDICTS = Caffeine.newBuilder().maximumSize(20000L).expireAfterAccess(Duration.ofMinutes(10L)).build();
    private static RegistryKey<World> cachedDimension;

    private NewChunkUtils() {
    }

    public static boolean isFreshlyGenerated(WorldChunk chunk) {
        RegistryKey<World> dimension = chunk.getWorld().getRegistryKey();
        dropStaleVerdicts(dimension);
        return (Boolean)VERDICTS.get(ChunkUtils.chunkPosToLong(chunk.getPos()), key -> scan(dimension, chunk));
    }

    public static boolean isKnownFreshlyGenerated(ChunkPos pos, RegistryKey<World> dimension) {
        dropStaleVerdicts(dimension);
        return Boolean.TRUE.equals(VERDICTS.getIfPresent(ChunkUtils.chunkPosToLong(pos)));
    }

    public static void reset() {
        VERDICTS.invalidateAll();
        cachedDimension = null;
    }

    private static void dropStaleVerdicts(RegistryKey<World> dimension) {
        if (!dimension.equals(cachedDimension)) {
            cachedDimension = dimension;
            VERDICTS.invalidateAll();
        }
    }

    private static boolean scan(RegistryKey<World> dimension, WorldChunk chunk) {
        PaletteNewChunks paletteNewChunks = (PaletteNewChunks)ModuleManager.getModule(PaletteNewChunks.class);
        if (paletteNewChunks == null) {
            return false;
        } else if (BIOME_SCAN != null && BLOCKSTATE_SCAN != null) {
            try {
                if (paletteNewChunks.isEnabled()
                    && paletteNewChunks.isNewChunk(chunk.getPos().x, chunk.getPos().z, dimension)
                    && hasModernTerrain(chunk, dimension)) {
                    return true;
                } else if (dimension != World.OVERWORLD) {
                    return "PLAINS_IN_PALETTE".equals(biomePalette(paletteNewChunks, chunk, false));
                } else {
                    String e = biomePalette(paletteNewChunks, chunk, true);

                    return switch (e) {
                        case "NO_PLAINS" -> false;
                        case "PLAINS_IN_PALETTE" -> true;
                        case "PLAINS_PRESENT" -> blockStatePalette(paletteNewChunks, chunk) && hasModernTerrain(chunk, dimension);
                        default -> false;
                    };
                }
            } catch (Throwable ignored) {
                return false;
            }
        } else {
            return false;
        }
    }

    private static String biomePalette(PaletteNewChunks module, WorldChunk chunk, boolean checkData) throws Throwable {
        Object result;
        synchronized (module) {
            result = BIOME_SCAN.invoke(module, chunk, checkData);
        }

        return result instanceof Enum<?> value ? value.name() : "";
    }

    private static boolean blockStatePalette(PaletteNewChunks module, WorldChunk chunk) throws Throwable {
        Object result;
        synchronized (module) {
            result = BLOCKSTATE_SCAN.invoke(module, chunk);
        }

        return Boolean.TRUE.equals(result);
    }

    private static Method resolveScan(String currentName, String legacyName, Class<?>... parameters) {
        for (String name : new String[]{currentName, legacyName}) {
            try {
                Method method = PaletteNewChunks.class.getDeclaredMethod(name, parameters);
                method.setAccessible(true);
                return method;
            } catch (Throwable ignored) {
            }
        }

        return null;
    }

    private static boolean hasModernTerrain(WorldChunk chunk, RegistryKey<World> dimension) {
        return dimension != World.OVERWORLD && dimension != World.NETHER
            ? true
            : ChunkScanner.chunkContainsBlocks(chunk, dimension == World.OVERWORLD ? MODERN_OVERWORLD_BLOCKS : MODERN_NETHER_BLOCKS, 5);
    }
}
