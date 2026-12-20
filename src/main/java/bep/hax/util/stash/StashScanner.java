package bep.hax.util.stash;

import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HangingSignBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SculkCatalystBlockEntity;
import net.minecraft.world.level.block.entity.SculkShriekerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class StashScanner {
    private static final long E_VILLAGE_JOB = 1L;
    private static final long E_BELL = 2L;
    private static final long E_HAY = 4L;
    private static final long E_BEE_NEST = 8L;
    private static final long E_END_PORTAL = 16L;
    private static final long E_INFESTED = 32L;
    private static final long E_PYRAMID_STONE = 64L;
    private static final long E_PYRAMID_MARK = 128L;
    private static final long E_MOSSY_COBBLE = 256L;
    private static final long E_TRIPWIRE = 512L;
    private static final long E_DARK_OAK = 1024L;
    private static final long E_BIRCH = 2048L;
    private static final long E_WHITE_WOOL = 4096L;
    private static final long E_RED_CARPET = 8192L;
    private static final long E_DEEP_DARK = 16384L;
    private static final long E_TRIAL = 32768L;
    private static final long E_SUSPICIOUS = 65536L;
    private static final long E_CRYING = 131072L;
    private static final long E_PORTAL_FILL = 262144L;
    private static final long E_NETHER_BRICK = 524288L;
    private static final long E_NETHER_FENCE = 1048576L;
    private static final long E_BASTION = 2097152L;
    private static final long E_PURPUR = 4194304L;
    private static final long E_SPAWNER = 8388608L;
    private static final long E_MANSION_ROOM = 16777216L;
    private static final long E_TRIAL_TUFF = 33554432L;
    private static final long E_TRIAL_COPPER = 67108864L;
    private static final long E_DARK_OAK_LOG = 134217728L;
    private static final long E_WHITE_CARPET = 268435456L;
    private static final long P_NETHER_PORTAL = 4294967296L;
    private static final long P_RESPAWN_ANCHOR = 8589934592L;
    private static final long P_LODESTONE = 17179869184L;
    private static final long P_NETHERITE_BLOCK = 34359738368L;
    private static final long P_DIAMOND_BLOCK = 68719476736L;
    private static final long P_EMERALD_BLOCK = 137438953472L;
    private static final long P_IRON_BLOCK = 274877906944L;
    private static final long P_ANVIL = 549755813888L;
    private static final long P_DRAGON_EGG = 1099511627776L;
    private static final long P_REDSTONE_TECH = 2199023255552L;
    private static final int MAX_PLAYER_BONUS = 20;
    private static final int MAX_LABEL_LENGTH = 40;
    private static final Reference2LongOpenHashMap<Block> MARKER_BLOCKS = new Reference2LongOpenHashMap();
    private static final Predicate<BlockState> ANY_MARKER = state -> MARKER_BLOCKS.containsKey(state.getBlock());

    private static void put(long bit, Block... blocks) {
        for (Block block : blocks) {
            MARKER_BLOCKS.put(block, MARKER_BLOCKS.getLong(block) | bit);
        }
    }

    private StashScanner() {
    }

    public static void scan(LevelChunk chunk, StashChunk out, List<Block> ignoredSupports, boolean detectStructures, StashTuning tuning) {
        List<StashDensity.Found> storage = new ArrayList<>();
        long evidence = 0L;
        int minSection = Integer.MAX_VALUE;
        int maxSection = Integer.MIN_VALUE;
        boolean ignoreSupports = !ignoredSupports.isEmpty();

        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            BlockPos pos = blockEntity.getBlockPos();
            if (detectStructures) {
                evidence |= structureEvidence(blockEntity);
            }

            ContainerKind kind = kindOf(blockEntity);
            if (kind != null && (!ignoreSupports || !ignoredSupports.contains(chunk.getBlockState(pos.below()).getBlock()))) {
                kind.add(out, 1);
                if (kind.storage) {
                    storage.add(new StashDensity.Found(pos.getX(), pos.getY(), pos.getZ(), kind));
                }

                int section = chunk.getSectionIndex(pos.getY());
                minSection = Math.min(minSection, section);
                maxSection = Math.max(maxSection, section);
                if (out.label == null && blockEntity instanceof SignBlockEntity sign) {
                    out.label = readLabel(sign);
                }
            }
        }

        if (minSection != Integer.MAX_VALUE) {
            if (detectStructures) {
                evidence |= scanBlocks(chunk, minSection - 1, maxSection + 1);
            }

            out.markers = markers(evidence);
            out.playerBonus = playerBonus(evidence, out.markers);
            StashDensity.measure(out, storage, tuning);
        }
    }

    private static long structureEvidence(BlockEntity blockEntity) {
        return switch (blockEntity) {
            case TrialSpawnerBlockEntity ignored -> 32768L;
            case VaultBlockEntity ignoredx -> 32768L;
            case BrushableBlockEntity ignoredxx -> 65536L;
            case SculkShriekerBlockEntity ignoredxxx -> 16384L;
            case SculkCatalystBlockEntity ignoredxxxx -> 16384L;
            case SpawnerBlockEntity ignoredxxxxx -> 8388608L;
            case BellBlockEntity ignoredxxxxxx -> 2L;
            default -> 0L;
        };
    }

    private static ContainerKind kindOf(BlockEntity blockEntity) {
        return switch (blockEntity) {
            case TrappedChestBlockEntity ignored -> ContainerKind.TRAPPED_CHEST;
            case ChestBlockEntity ignoredx -> ContainerKind.CHEST;
            case BarrelBlockEntity ignoredxx -> ContainerKind.BARREL;
            case ShulkerBoxBlockEntity ignoredxxx -> ContainerKind.SHULKER;
            case EnderChestBlockEntity ignoredxxxx -> ContainerKind.ENDER_CHEST;
            case AbstractFurnaceBlockEntity ignoredxxxxx -> ContainerKind.FURNACE;
            case DispenserBlockEntity ignoredxxxxxx -> ContainerKind.DISPENSER;
            case HopperBlockEntity ignoredxxxxxxx -> ContainerKind.HOPPER;
            case BrewingStandBlockEntity ignoredxxxxxxxx -> ContainerKind.BREWING_STAND;
            case CrafterBlockEntity ignoredxxxxxxxxx -> ContainerKind.CRAFTER;
            case DecoratedPotBlockEntity ignoredxxxxxxxxxx -> ContainerKind.DECORATED_POT;
            case ChiseledBookShelfBlockEntity ignoredxxxxxxxxxxx -> ContainerKind.CHISELED_BOOKSHELF;
            case BeaconBlockEntity ignoredxxxxxxxxxxxx -> ContainerKind.BEACON;
            case ConduitBlockEntity ignoredxxxxxxxxxxxxx -> ContainerKind.CONDUIT;
            case EnchantingTableBlockEntity ignoredxxxxxxxxxxxxxx -> ContainerKind.ENCHANTING_TABLE;
            case JukeboxBlockEntity ignoredxxxxxxxxxxxxxxx -> ContainerKind.JUKEBOX;
            case LecternBlockEntity ignoredxxxxxxxxxxxxxxxx -> ContainerKind.LECTERN;
            case SkullBlockEntity ignoredxxxxxxxxxxxxxxxxx -> ContainerKind.SKULL;
            case BannerBlockEntity ignoredxxxxxxxxxxxxxxxxxx -> ContainerKind.BANNER;
            case HangingSignBlockEntity ignoredxxxxxxxxxxxxxxxxxxx -> ContainerKind.HANGING_SIGN;
            case SignBlockEntity ignoredxxxxxxxxxxxxxxxxxxxx -> ContainerKind.SIGN;
            default -> null;
        };
    }

    private static long scanBlocks(LevelChunk chunk, int fromSection, int toSection) {
        LevelChunkSection[] sections = chunk.getSections();
        long evidence = 0L;

        for (int i = Math.max(0, fromSection); i <= Math.min(sections.length - 1, toSection); i++) {
            LevelChunkSection section = sections[i];
            if (section != null && !section.hasOnlyAir() && section.maybeHas(ANY_MARKER)) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            evidence |= MARKER_BLOCKS.getLong(section.getBlockState(x, y, z).getBlock());
                        }
                    }
                }
            }
        }

        return evidence;
    }

    private static int markers(long evidence) {
        int mask = 0;
        int villageSigns = Long.bitCount(evidence & 15L);
        if (villageSigns >= 2) {
            mask |= StructureMarker.VILLAGE.bit();
        }

        if (has(evidence, 8388608L) && has(evidence, 256L)) {
            mask |= StructureMarker.DUNGEON.bit();
        }

        if (has(evidence, 48L)) {
            mask |= StructureMarker.STRONGHOLD.bit();
        }

        if (has(evidence, 64L) && has(evidence, 128L)) {
            mask |= StructureMarker.DESERT_PYRAMID.bit();
        }

        if (has(evidence, 256L) && has(evidence, 512L)) {
            mask |= StructureMarker.JUNGLE_TEMPLE.bit();
        }

        boolean mansionWalls = has(evidence, 1024L) && has(evidence, 2048L) && has(evidence, 402665472L);
        if (mansionWalls || has(evidence, 16777216L)) {
            mask |= StructureMarker.MANSION.bit();
        }

        if (has(evidence, 16384L)) {
            mask |= StructureMarker.ANCIENT_CITY.bit();
        }

        if (has(evidence, 32768L) || has(evidence, 33554432L) && has(evidence, 67108864L)) {
            mask |= StructureMarker.TRIAL_CHAMBER.bit();
        }

        if (has(evidence, 65536L)) {
            mask |= StructureMarker.TRAIL_RUINS.bit();
        }

        if (has(evidence, 131072L) && has(evidence, 262144L)) {
            mask |= StructureMarker.RUINED_PORTAL.bit();
        }

        if (has(evidence, 524288L) && has(evidence, 1048576L)) {
            mask |= StructureMarker.NETHER_FORTRESS.bit();
        }

        if (has(evidence, 2097152L)) {
            mask |= StructureMarker.BASTION.bit();
        }

        if (has(evidence, 4194304L)) {
            mask |= StructureMarker.END_CITY.bit();
        }

        return mask;
    }

    private static int playerBonus(long evidence, int markers) {
        int bonus = 0;
        if (has(evidence, 4294967296L)) {
            bonus += 8;
        }

        if (has(evidence, 34359738368L)) {
            bonus += 8;
        }

        if (has(evidence, 1099511627776L)) {
            bonus += 10;
        }

        if (has(evidence, 8589934592L)) {
            bonus += 6;
        }

        if (has(evidence, 17179869184L)) {
            bonus += 6;
        }

        if (has(evidence, 137438953472L)) {
            bonus += 4;
        }

        if (has(evidence, 549755813888L) && (markers & StructureMarker.VILLAGE.bit()) == 0) {
            bonus += 4;
        }

        if (has(evidence, 274877906944L)) {
            bonus += 3;
        }

        if (has(evidence, 68719476736L) && (markers & StructureMarker.MANSION.bit()) == 0) {
            bonus += 5;
        }

        int generatedRedstone = StructureMarker.JUNGLE_TEMPLE.bit() | StructureMarker.ANCIENT_CITY.bit();
        if (has(evidence, 2199023255552L) && (markers & generatedRedstone) == 0) {
            bonus += 3;
        }

        return Math.min(20, bonus);
    }

    private static String readLabel(SignBlockEntity sign) {
        StringBuilder sb = new StringBuilder();

        for (Component message : sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).getMessages(false)) {
            String line = message.getString().trim();
            if (!line.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }

                sb.append(line);
            }
        }

        String label = sb.toString().replaceAll("[\\p{Cntrl}\u00a7]", "").trim();
        if (label.isEmpty()) {
            return null;
        } else {
            return label.length() > 40 ? label.substring(0, 40) : label;
        }
    }

    private static boolean has(long evidence, long bit) {
        return (evidence & bit) != 0L;
    }

    static {
        MARKER_BLOCKS.defaultReturnValue(0L);
        put(
            1L,
            Blocks.COMPOSTER,
            Blocks.CARTOGRAPHY_TABLE,
            Blocks.FLETCHING_TABLE,
            Blocks.SMITHING_TABLE,
            Blocks.LOOM,
            Blocks.GRINDSTONE,
            Blocks.STONECUTTER
        );
        put(2L, Blocks.BELL);
        put(4L, Blocks.HAY_BLOCK);
        put(8L, Blocks.BEE_NEST);
        put(32L, Blocks.INFESTED_STONE_BRICKS, Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.INFESTED_CHISELED_STONE_BRICKS);
        put(16L, Blocks.END_PORTAL_FRAME);
        put(64L, Blocks.CHISELED_SANDSTONE);
        put(128L, Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.BLUE), Blocks.TNT);
        put(256L, Blocks.MOSSY_COBBLESTONE);
        put(512L, Blocks.TRIPWIRE_HOOK);
        put(1024L, Blocks.DARK_OAK_PLANKS);
        put(2048L, Blocks.BIRCH_PLANKS);
        put(134217728L, Blocks.DARK_OAK_LOG);
        put(4096L, Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE));
        put(8192L, Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.RED));
        put(268435456L, Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.WHITE));
        put(16384L, Blocks.REINFORCED_DEEPSLATE, Blocks.SCULK_SHRIEKER, Blocks.SCULK_CATALYST);
        put(32768L, Blocks.VAULT, Blocks.TRIAL_SPAWNER);
        put(
            33554432L,
            Blocks.TUFF_BRICKS,
            Blocks.TUFF_BRICK_STAIRS,
            Blocks.TUFF_BRICK_SLAB,
            Blocks.TUFF_BRICK_WALL,
            Blocks.CHISELED_TUFF_BRICKS,
            Blocks.POLISHED_TUFF,
            Blocks.POLISHED_TUFF_STAIRS,
            Blocks.POLISHED_TUFF_SLAB,
            Blocks.POLISHED_TUFF_WALL,
            Blocks.CHISELED_TUFF
        );
        put(
            67108864L,
            Blocks.COPPER_BULB.waxed().unaffected(),
            Blocks.COPPER_BULB.waxed().exposed(),
            Blocks.COPPER_BULB.waxed().weathered(),
            Blocks.COPPER_BULB.waxed().oxidized(),
            Blocks.COPPER_GRATE.waxed().unaffected(),
            Blocks.COPPER_GRATE.waxed().exposed(),
            Blocks.COPPER_GRATE.waxed().weathered(),
            Blocks.COPPER_GRATE.waxed().oxidized()
        );
        put(65536L, Blocks.SUSPICIOUS_GRAVEL, Blocks.SUSPICIOUS_SAND);
        put(131072L, Blocks.CRYING_OBSIDIAN);
        put(262144L, Blocks.NETHERRACK, Blocks.MAGMA_BLOCK, Blocks.OBSIDIAN, Blocks.GOLD_BLOCK);
        put(524288L, Blocks.NETHER_BRICKS);
        put(1048576L, Blocks.NETHER_BRICK_FENCE);
        put(2097152L, Blocks.GILDED_BLACKSTONE, Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);
        put(4194304L, Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.PURPUR_SLAB);
        put(16777216L, Blocks.INFESTED_COBBLESTONE);
        put(4294967296L, Blocks.NETHER_PORTAL);
        put(8589934592L, Blocks.RESPAWN_ANCHOR);
        put(17179869184L, Blocks.LODESTONE);
        put(34359738368L, Blocks.NETHERITE_BLOCK);
        put(68719476736L, Blocks.DIAMOND_BLOCK);
        put(137438953472L, Blocks.EMERALD_BLOCK);
        put(274877906944L, Blocks.IRON_BLOCK);
        put(549755813888L, Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL);
        put(1099511627776L, Blocks.DRAGON_EGG);
        put(
            2199023255552L,
            Blocks.OBSERVER,
            Blocks.STICKY_PISTON,
            Blocks.SLIME_BLOCK,
            Blocks.HONEY_BLOCK,
            Blocks.REDSTONE_BLOCK,
            Blocks.TARGET
        );
    }
}
