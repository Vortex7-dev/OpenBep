package bep.hax.util.stash;

public enum StructureMarker {
    VILLAGE("Village"),
    DUNGEON("Dungeon"),
    STRONGHOLD("Stronghold"),
    DESERT_PYRAMID("Desert pyramid"),
    JUNGLE_TEMPLE("Jungle temple"),
    MANSION("Woodland mansion"),
    ANCIENT_CITY("Ancient city"),
    TRIAL_CHAMBER("Trial chamber"),
    TRAIL_RUINS("Trail ruins"),
    RUINED_PORTAL("Ruined portal"),
    NETHER_FORTRESS("Nether fortress"),
    BASTION("Bastion remnant"),
    END_CITY("End city");

    public static final StructureMarker[] VALUES = values();
    public final String label;
    private final int[] allowance = new int[ContainerKind.VALUES.length];
    private final int[] blind = new int[ContainerKind.VALUES.length];
    private static final int[] BLIND = new int[ContainerKind.VALUES.length];

    private StructureMarker(String label) {
        this.label = label;
    }

    private StructureMarker allow(ContainerKind kind, int amount) {
        return this.allow(kind, amount, amount);
    }

    private StructureMarker allow(ContainerKind kind, int marked, int unmarked) {
        this.allowance[kind.ordinal()] = marked;
        this.blind[kind.ordinal()] = unmarked;
        return this;
    }

    public int bit() {
        return 1 << this.ordinal();
    }

    public static int allowance(int mask, ContainerKind kind) {
        if (mask != 0 && !kind.playerOnly) {
            int allowed = 0;

            for (StructureMarker marker : VALUES) {
                if ((mask & marker.bit()) != 0) {
                    allowed = Math.max(allowed, marker.allowance[kind.ordinal()]);
                }
            }

            return allowed;
        } else {
            return 0;
        }
    }

    public static int blindAllowance(ContainerKind kind) {
        return BLIND[kind.ordinal()];
    }

    public static String describe(int mask) {
        if (mask == 0) {
            return "";
        } else {
            StringBuilder sb = new StringBuilder();

            for (StructureMarker marker : VALUES) {
                if ((mask & marker.bit()) != 0) {
                    if (!sb.isEmpty()) {
                        sb.append(", ");
                    }

                    sb.append(marker.label);
                }
            }

            return sb.toString();
        }
    }

    static {
        VILLAGE.allow(ContainerKind.CHEST, 2, 1)
            .allow(ContainerKind.BARREL, 12, 6)
            .allow(ContainerKind.FURNACE, 6, 3)
            .allow(ContainerKind.LECTERN, 4, 2)
            .allow(ContainerKind.BANNER, 28, 14)
            .allow(ContainerKind.BREWING_STAND, 2, 1)
            .allow(ContainerKind.SIGN, 4, 2);
        DUNGEON.allow(ContainerKind.CHEST, 2);
        STRONGHOLD.allow(ContainerKind.CHEST, 3);
        DESERT_PYRAMID.allow(ContainerKind.CHEST, 4);
        JUNGLE_TEMPLE.allow(ContainerKind.CHEST, 2).allow(ContainerKind.DISPENSER, 2);
        MANSION.allow(ContainerKind.CHEST, 48, 0).allow(ContainerKind.TRAPPED_CHEST, 1, 0).allow(ContainerKind.BANNER, 3);
        ANCIENT_CITY.allow(ContainerKind.CHEST, 6).allow(ContainerKind.SKULL, 6, 2).allow(ContainerKind.LECTERN, 2).allow(ContainerKind.FURNACE, 1);
        TRIAL_CHAMBER.allow(ContainerKind.CHEST, 4)
            .allow(ContainerKind.BARREL, 14, 6)
            .allow(ContainerKind.DECORATED_POT, 40, 12)
            .allow(ContainerKind.DISPENSER, 18, 8)
            .allow(ContainerKind.HOPPER, 4, 2);
        TRAIL_RUINS.allow(ContainerKind.FURNACE, 2);
        RUINED_PORTAL.allow(ContainerKind.CHEST, 1);
        NETHER_FORTRESS.allow(ContainerKind.CHEST, 2);
        BASTION.allow(ContainerKind.CHEST, 8);
        END_CITY.allow(ContainerKind.CHEST, 6, 4)
            .allow(ContainerKind.ENDER_CHEST, 1, 0)
            .allow(ContainerKind.BREWING_STAND, 1)
            .allow(ContainerKind.ITEM_FRAME, 1)
            .allow(ContainerKind.BANNER, 8)
            .allow(ContainerKind.SKULL, 1);

        for (ContainerKind kind : ContainerKind.VALUES) {
            if (!kind.playerOnly) {
                for (StructureMarker marker : VALUES) {
                    BLIND[kind.ordinal()] = Math.max(BLIND[kind.ordinal()], marker.blind[kind.ordinal()]);
                }
            }
        }
    }
}
