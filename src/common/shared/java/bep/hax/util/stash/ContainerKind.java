package bep.hax.util.stash;

import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

public enum ContainerKind {
    CHEST("Chests", "\ud83d\udce6", 2, false, true, false, c -> c.chests, (c, n) -> c.chests = n),
    TRAPPED_CHEST("Trapped chests", "\ud83e\udea4", 8, false, true, false, c -> c.trappedChests, (c, n) -> c.trappedChests = n),
    BARREL("Barrels", "\ud83d\udee2", 2, false, true, false, c -> c.barrels, (c, n) -> c.barrels = n),
    SHULKER("Shulker boxes", "\ud83c\udf81", 10, true, true, false, c -> c.shulkers, (c, n) -> c.shulkers = n),
    ENDER_CHEST("Ender chests", "\u2601", 8, false, true, false, c -> c.enderChests, (c, n) -> c.enderChests = n),
    FURNACE("Furnaces", "\ud83d\udd25", 1, false, true, false, c -> c.furnaces, (c, n) -> c.furnaces = n),
    DISPENSER("Dispensers", "\u2b07", 3, false, true, false, c -> c.dispensersDroppers, (c, n) -> c.dispensersDroppers = n),
    HOPPER("Hoppers", "\u23ec", 5, false, true, false, c -> c.hoppers, (c, n) -> c.hoppers = n),
    BREWING_STAND("Brewing stands", "\ud83e\uddea", 4, false, true, false, c -> c.brewingStands, (c, n) -> c.brewingStands = n),
    CRAFTER("Crafters", "\ud83d\udd27", 6, true, true, false, c -> c.crafters, (c, n) -> c.crafters = n),
    DECORATED_POT("Decorated pots", "\ud83c\udffa", 1, false, true, false, c -> c.decoratedPots, (c, n) -> c.decoratedPots = n),
    CHISELED_BOOKSHELF("Chiseled bookshelves", "\ud83d\udcda", 2, true, true, false, c -> c.chiseledBookshelves, (c, n) -> c.chiseledBookshelves = n),
    BEACON("Beacons", "\ud83d\udd06", 12, true, false, false, c -> c.beacons, (c, n) -> c.beacons = n),
    CONDUIT("Conduits", "\ud83c\udf00", 10, true, false, false, c -> c.conduits, (c, n) -> c.conduits = n),
    ENCHANTING_TABLE("Enchanting tables", "\u2728", 4, true, false, false, c -> c.enchantingTables, (c, n) -> c.enchantingTables = n),
    JUKEBOX("Jukeboxes", "\ud83c\udfb5", 3, true, false, false, c -> c.jukeboxes, (c, n) -> c.jukeboxes = n),
    LECTERN("Lecterns", "\ud83d\udcd6", 1, false, false, false, c -> c.lecterns, (c, n) -> c.lecterns = n),
    SKULL("Heads", "\ud83d\udc80", 3, false, false, false, c -> c.skulls, (c, n) -> c.skulls = n),
    BANNER("Banners", "\ud83d\udea9", 1, false, false, false, c -> c.banners, (c, n) -> c.banners = n),
    SIGN("Signs", "\ud83e\udea7", 2, false, false, false, c -> c.signs, (c, n) -> c.signs = n),
    HANGING_SIGN("Hanging signs", "\ud83e\ude9d", 3, true, false, false, c -> c.hangingSigns, (c, n) -> c.hangingSigns = n),
    MAP_FRAME("Map frames", "\ud83d\uddfa", 6, true, false, true, c -> c.mapItemFrames, (c, n) -> c.mapItemFrames = n),
    FRAMED_SHULKER("Framed shulker boxes", "\ud83c\udf81", 10, true, false, true, c -> c.framedShulkers, (c, n) -> c.framedShulkers = n),
    ITEM_FRAME("Item frames", "\ud83d\uddbc", 1, false, false, true, c -> c.itemFrames, (c, n) -> c.itemFrames = n),
    STASIS_PEARL("Stasis pearls", "\ud83d\udc41", 15, true, false, true, c -> c.enderPearls, (c, n) -> c.enderPearls = n),
    NAMED_ENTITY("Named entities", "\ud83c\udff7", 3, true, false, true, c -> c.namedEntities, (c, n) -> c.namedEntities = n);

    public static final ContainerKind[] VALUES = values();
    public final String label;
    public final String symbol;
    public final int weight;
    public final boolean playerOnly;
    public final boolean storage;
    public final boolean entityBorne;
    private final ToIntFunction<StashChunk> getter;
    private final ObjIntConsumer<StashChunk> setter;

    private ContainerKind(
        String label,
        String symbol,
        int weight,
        boolean playerOnly,
        boolean storage,
        boolean entityBorne,
        ToIntFunction<StashChunk> getter,
        ObjIntConsumer<StashChunk> setter
    ) {
        this.label = label;
        this.symbol = symbol;
        this.weight = weight;
        this.playerOnly = playerOnly;
        this.storage = storage;
        this.entityBorne = entityBorne;
        this.getter = getter;
        this.setter = setter;
    }

    public int count(StashChunk chunk) {
        return this.getter.applyAsInt(chunk);
    }

    public void set(StashChunk chunk, int amount) {
        this.setter.accept(chunk, amount);
    }

    public void add(StashChunk chunk, int amount) {
        this.setter.accept(chunk, this.getter.applyAsInt(chunk) + amount);
    }
}
