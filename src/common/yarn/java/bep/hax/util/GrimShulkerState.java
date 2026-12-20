package bep.hax.util;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockPos;

public final class GrimShulkerState {
    public static final int CAPACITY = 512;
    public static final int CLOSE_TICKS = 25;
    private final ArrayDeque<GrimShulkerState.Observation> pending = new ArrayDeque<>();
    private final Map<BlockPos, Integer> boxes = new HashMap<>();
    private Object player;
    private Object world;
    private boolean overflow;

    public GrimShulkerState() {
    }

    public synchronized boolean context(Object currentPlayer, Object currentWorld) {
        if (this.player == currentPlayer && this.world == currentWorld) {
            return false;
        } else {
            this.reset();
            this.player = currentPlayer;
            this.world = currentWorld;
            return true;
        }
    }

    public synchronized void observe(Object currentPlayer, Object currentWorld, BlockPos position, boolean closing) {
        if (this.player != null && this.world != null && this.player == currentPlayer && this.world == currentWorld && !this.overflow) {
            if (this.pending.size() >= 512) {
                this.pending.clear();
                this.overflow = true;
            } else {
                this.pending.addLast(new GrimShulkerState.Observation(position.toImmutable(), closing));
            }
        }
    }

    public synchronized boolean drain() {
        if (this.overflow) {
            return false;
        } else {
            while (!this.pending.isEmpty()) {
                GrimShulkerState.Observation observation = this.pending.removeFirst();
                if (!this.boxes.containsKey(observation.position) && this.boxes.size() >= 512) {
                    this.overflow = true;
                    this.pending.clear();
                    return false;
                }

                this.boxes.put(observation.position, observation.closing ? 0 : -1);
            }

            return true;
        }
    }

    public synchronized Set<BlockPos> positions() {
        return Set.copyOf(this.boxes.keySet());
    }

    public synchronized int size() {
        return this.boxes.size();
    }

    public synchronized void remove(BlockPos position) {
        this.boxes.remove(position);
    }

    public synchronized void afterScan() {
        this.boxes.replaceAll((position, age) -> age < 0 ? age : age + 1);
        this.boxes.values().removeIf(age -> age >= 25);
    }

    public synchronized void reset() {
        this.pending.clear();
        this.boxes.clear();
        this.player = null;
        this.world = null;
        this.overflow = false;
    }

    private record Observation(BlockPos position, boolean closing) {
    }
}
