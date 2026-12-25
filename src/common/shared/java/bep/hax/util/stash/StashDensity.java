package bep.hax.util.stash;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;

public final class StashDensity {
    private static final int CELL_BITS = 2;

    private StashDensity() {
    }

    public static void measure(StashChunk out, List<StashDensity.Found> storage, StashTuning tuning) {
        int[] excess = new int[ContainerKind.VALUES.length];

        for (StashDensity.Found found : storage) {
            excess[found.kind().ordinal()]++;
        }

        for (ContainerKind kind : ContainerKind.VALUES) {
            int index = kind.ordinal();
            int excused = Math.max(StructureMarker.allowance(out.markers, kind), tuning.free(kind));
            excess[index] = Math.max(0, excess[index] - excused);
        }

        Long2ObjectOpenHashMap<StashDensity.Cell> cells = new Long2ObjectOpenHashMap();

        for (StashDensity.Found found : storage) {
            long key = key(found);
            StashDensity.Cell cell = (StashDensity.Cell)cells.get(key);
            if (cell == null) {
                cell = new StashDensity.Cell();
                cells.put(key, cell);
            }

            cell.add(found);
        }

        StashDensity.Cell fullest = null;
        StashDensity.Cell densest = null;
        int density = 0;
        ObjectIterator cellIterator = cells.values().iterator();

        while (cellIterator.hasNext()) {
            StashDensity.Cell cell = (StashDensity.Cell)cellIterator.next();
            if (fullest == null || cell.total > fullest.total) {
                fullest = cell;
            }

            int unexplained = cell.unexplained(excess);
            if (densest == null || unexplained > density) {
                densest = cell;
                density = unexplained;
            }
        }

        if (fullest != null) {
            out.density = density;
            StashDensity.Cell anchor = density > 0 ? densest : fullest;
            out.anchorX = anchor.x / anchor.total;
            out.anchorY = anchor.y / anchor.total;
            out.anchorZ = anchor.z / anchor.total;
        }
    }

    private static long key(StashDensity.Found found) {
        return (found.x() >> 2 & 2097151L) << 42 | (found.y() >> 2 & 2097151L) << 21 | found.z() >> 2 & 2097151L;
    }

    private static final class Cell {
        final int[] perKind = new int[ContainerKind.VALUES.length];
        int total;
        int x;
        int y;
        int z;

        private Cell() {
        }

        void add(StashDensity.Found found) {
            this.perKind[found.kind().ordinal()]++;
            this.total++;
            this.x = this.x + found.x();
            this.y = this.y + found.y();
            this.z = this.z + found.z();
        }

        int unexplained(int[] excess) {
            int count = 0;

            for (int i = 0; i < this.perKind.length; i++) {
                count += Math.min(this.perKind[i], excess[i]);
            }

            return count;
        }
    }

    public record Found(int x, int y, int z, ContainerKind kind) {
    }
}
