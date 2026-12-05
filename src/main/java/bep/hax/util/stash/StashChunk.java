package bep.hax.util.stash;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;

public class StashChunk {
    public static final int DENSITY_FLOOR = 6;
    private static final int DENSITY_WEIGHT = 3;
    private static final int MAX_DENSITY_BONUS = 60;
    private static final int MAX_CLUSTER_PLAYER_BONUS = 30;
    public ChunkPos chunkPos;
    public transient int x;
    public transient int z;
    public String dimension = "overworld";
    public int chests;
    public int trappedChests;
    public int barrels;
    public int shulkers;
    public int enderChests;
    public int furnaces;
    public int dispensersDroppers;
    public int hoppers;
    public int brewingStands;
    public int crafters;
    public int decoratedPots;
    public int chiseledBookshelves;
    public int beacons;
    public int conduits;
    public int enchantingTables;
    public int jukeboxes;
    public int lecterns;
    public int skulls;
    public int banners;
    public int signs;
    public int hangingSigns;
    public int mapItemFrames;
    public int framedShulkers;
    public int itemFrames;
    public int enderPearls;
    public int namedEntities;
    public Map<UUID, ContainerKind> entityObservations = new LinkedHashMap<>();
    private static final int MAX_ENTITY_IDENTITIES = 512;
    public int markers;
    public int playerBonus;
    public int density;
    public int anchorX;
    public int anchorY;
    public int anchorZ;
    public long firstSeen;
    public long lastSeen;
    public String label;
    public int alertedScore;
    private transient int mergedNatural = -1;
    private transient int mergedSurplus = -1;

    public StashChunk() {
    }

    public StashChunk(ChunkPos chunkPos) {
        this.chunkPos = chunkPos;
        this.calculatePos();
    }

    public void calculatePos() {
        this.x = this.chunkPos.x() * 16 + 8;
        this.z = this.chunkPos.z() * 16 + 8;
        if (this.anchorX == 0 && this.anchorZ == 0) {
            this.anchorX = this.x;
            this.anchorZ = this.z;
            if (this.anchorY == 0) {
                this.anchorY = 64;
            }
        }
    }

    public int naturalScore(StashTuning tuning, int markerMask) {
        if (this.mergedNatural >= 0) {
            return this.mergedNatural;
        } else {
            int total = 0;

            for (ContainerKind kind : ContainerKind.VALUES) {
                if (!kind.playerOnly) {
                    int lower = Math.max(StructureMarker.allowance(markerMask, kind), tuning.free(kind));
                    int upper = excused(tuning, kind, markerMask);
                    total += Math.max(0, Math.min(kind.count(this), upper) - lower) * tuning.weight(kind);
                }
            }

            return total;
        }
    }

    public int playerScore(StashTuning tuning) {
        return this.playerBonus + (this.mergedSurplus >= 0 ? this.mergedSurplus : this.surplus(tuning, this.markers)) + this.densityBonus();
    }

    private int surplus(StashTuning tuning, int markerMask) {
        int total = 0;

        for (ContainerKind kind : ContainerKind.VALUES) {
            total += Math.max(0, kind.count(this) - excused(tuning, kind, markerMask)) * tuning.weight(kind);
        }

        return total;
    }

    private static int excused(StashTuning tuning, ContainerKind kind, int markerMask) {
        int vanilla = Math.max(StructureMarker.allowance(markerMask, kind), StructureMarker.blindAllowance(kind));
        return Math.max(vanilla, tuning.free(kind));
    }

    public int densityBonus() {
        return Math.min(60, Math.max(0, this.density - 6) * 3);
    }

    public int score(StashTuning tuning, int markerMask) {
        return this.naturalScore(tuning, markerMask) + this.playerScore(tuning);
    }

    public int getTotal() {
        int total = 0;

        for (ContainerKind kind : ContainerKind.VALUES) {
            total += kind.count(this);
        }

        return total;
    }

    public boolean countsEqual(StashChunk other) {
        if (other == null) {
            return false;
        } else {
            for (ContainerKind kind : ContainerKind.VALUES) {
                if (kind.count(this) != kind.count(other)) {
                    return false;
                }
            }

            return this.markers == other.markers && this.playerBonus == other.playerBonus && this.density == other.density;
        }
    }

    public StashChunk copy() {
        StashChunk copy = new StashChunk(this.chunkPos);
        copy.dimension = this.dimension;

        for (ContainerKind kind : ContainerKind.VALUES) {
            kind.add(copy, kind.count(this));
        }

        copy.entityObservations.putAll(this.entityObservations);
        copy.markers = this.markers;
        copy.playerBonus = this.playerBonus;
        copy.density = this.density;
        copy.anchorX = this.anchorX;
        copy.anchorY = this.anchorY;
        copy.anchorZ = this.anchorZ;
        copy.firstSeen = this.firstSeen;
        copy.lastSeen = this.lastSeen;
        copy.label = this.label;
        copy.alertedScore = this.alertedScore;
        copy.mergedNatural = this.mergedNatural;
        copy.mergedSurplus = this.mergedSurplus;
        return copy;
    }

    public void copyEntityCountsFrom(StashChunk source) {
        for (ContainerKind kind : ContainerKind.VALUES) {
            if (kind.entityBorne) {
                kind.set(this, kind.count(source));
            }
        }

        this.entityObservations = new LinkedHashMap<>(source.entityObservations);
    }

    public boolean observeEntity(UUID id, ContainerKind kind) {
        if (!kind.entityBorne) {
            throw new IllegalArgumentException("Not an entity kind: " + kind);
        } else {
            ContainerKind previous = this.entityObservations.get(id);
            if (previous == kind) {
                return false;
            } else {
                if (previous != null) {
                    this.removeEntity(id);
                }

                if (this.entityObservations.size() >= 512) {
                    this.entityObservations.remove(this.entityObservations.keySet().iterator().next());
                }

                this.entityObservations.put(id, kind);
                int observed = 0;

                for (ContainerKind value : this.entityObservations.values()) {
                    if (value == kind) {
                        observed++;
                    }
                }

                kind.set(this, Math.max(kind.count(this), observed));
                return true;
            }
        }
    }

    public boolean removeEntity(UUID id) {
        ContainerKind previous = this.entityObservations.remove(id);
        if (previous == null) {
            return false;
        } else {
            previous.set(this, Math.max(0, previous.count(this) - 1));
            return true;
        }
    }

    public void adoptScan(StashChunk scan) {
        for (ContainerKind kind : ContainerKind.VALUES) {
            if (!kind.entityBorne) {
                kind.set(this, kind.count(scan));
            }
        }

        this.markers = scan.markers;
        this.playerBonus = scan.playerBonus;
        this.density = scan.density;
        this.anchorX = scan.anchorX;
        this.anchorY = scan.anchorY;
        this.anchorZ = scan.anchorZ;
        if (scan.label != null) {
            this.label = scan.label;
        }
    }

    public static StashChunk merge(List<StashChunk> cluster, StashTuning tuning) {
        StashChunk merged = new StashChunk(cluster.getFirst().chunkPos);
        merged.dimension = cluster.getFirst().dimension;

        for (StashChunk member : cluster) {
            merged.markers = merged.markers | member.markers;
            merged.playerBonus = merged.playerBonus + member.playerBonus;
            merged.density = Math.max(merged.density, member.density);

            for (ContainerKind kind : ContainerKind.VALUES) {
                kind.add(merged, kind.count(member));
            }
        }

        merged.playerBonus = Math.min(merged.playerBonus, 30);
        merged.mergedNatural = 0;
        merged.mergedSurplus = 0;

        for (StashChunk member : cluster) {
            merged.mergedNatural = merged.mergedNatural + member.naturalScore(tuning, member.markers);
            merged.mergedSurplus = merged.mergedSurplus + member.surplus(tuning, member.markers);
        }

        int best = Integer.MIN_VALUE;

        for (StashChunk member : cluster) {
            int value = member.score(tuning, member.markers);
            if (value > best) {
                best = value;
                merged.chunkPos = member.chunkPos;
                merged.anchorX = member.anchorX;
                merged.anchorY = member.anchorY;
                merged.anchorZ = member.anchorZ;
            }
        }

        for (StashChunk memberx : cluster) {
            if (memberx.firstSeen > 0L && (merged.firstSeen == 0L || memberx.firstSeen < merged.firstSeen)) {
                merged.firstSeen = memberx.firstSeen;
            }

            merged.lastSeen = Math.max(merged.lastSeen, memberx.lastSeen);
            if (merged.label == null && memberx.label != null) {
                merged.label = memberx.label;
            }
        }

        merged.calculatePos();
        return merged;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        } else if (o != null && this.getClass() == o.getClass()) {
            StashChunk that = (StashChunk)o;
            return Objects.equals(this.chunkPos, that.chunkPos) && Objects.equals(this.dimension, that.dimension);
        } else {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.chunkPos, this.dimension);
    }
}
