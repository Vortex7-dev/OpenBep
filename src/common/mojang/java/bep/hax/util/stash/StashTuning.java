package bep.hax.util.stash;

public final class StashTuning {
    private final int[] weight = new int[ContainerKind.VALUES.length];
    private final int[] free = new int[ContainerKind.VALUES.length];

    public StashTuning() {
        for (ContainerKind kind : ContainerKind.VALUES) {
            this.weight[kind.ordinal()] = kind.weight;
        }
    }

    public int weight(ContainerKind kind) {
        return this.weight[kind.ordinal()];
    }

    public int free(ContainerKind kind) {
        return this.free[kind.ordinal()];
    }

    public void setWeight(ContainerKind kind, int value) {
        this.weight[kind.ordinal()] = Math.max(0, value);
    }

    public void setFree(ContainerKind kind, int value) {
        this.free[kind.ordinal()] = Math.max(0, value);
    }
}
