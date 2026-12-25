package bep.hax.modules.stashsorter.logic;

import bep.hax.util.Lang;
import bep.hax.util.SortGroupKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.function.ToIntFunction;
import net.minecraft.util.math.BlockPos;

public final class SortPlanner {
    private SortPlanner() {
    }

    public static SortPlanner.Plan planConsolidation(
        List<SortPlanner.ContainerSnapshot> all,
        int minSigCount,
        BlockPos origin,
        ToIntFunction<String> maxStackOf,
        Map<String, List<BlockPos>> pins,
        int minForOwnChest,
        List<BlockPos> probeCandidates
    ) {
        List<String> warnings = new ArrayList<>();
        Map<String, Map<BlockPos, Integer>> holders = new TreeMap<>();

        for (SortPlanner.ContainerSnapshot c : all) {
            for (Entry<String, Integer> e : c.sigCounts().entrySet()) {
                if (e.getValue() > 0) {
                    holders.computeIfAbsent(e.getKey(), k -> new TreeMap<>()).merge(c.pos(), e.getValue(), Integer::sum);
                }
            }
        }

        Map<BlockPos, Integer> freeSlots = new HashMap<>();

        for (SortPlanner.ContainerSnapshot c : all) {
            freeSlots.put(c.pos(), Math.max(0, c.estSlots() - c.usedSlots()));
        }

        Map<BlockPos, String> pinOwner = new HashMap<>();

        for (Entry<String, List<BlockPos>> ex : pins.entrySet()) {
            for (BlockPos p : ex.getValue()) {
                pinOwner.putIfAbsent(p, ex.getKey());
            }
        }

        Map<BlockPos, String> resident = new HashMap<>(pinOwner);

        for (SortPlanner.ContainerSnapshot c : all) {
            if (!resident.containsKey(c.pos())) {
                String best = null;
                int bestCount = 0;

                for (Entry<String, Integer> ex : new TreeMap<>(c.sigCounts()).entrySet()) {
                    if (ex.getValue() > bestCount) {
                        best = ex.getKey();
                        bestCount = ex.getValue();
                    }
                }

                if (best != null) {
                    resident.put(c.pos(), best);
                }
            }
        }

        TreeSet<BlockPos> probePool = new TreeSet<>();

        for (BlockPos p : probeCandidates) {
            if (!pinOwner.containsKey(p)) {
                probePool.add(p);
            }
        }

        TreeSet<BlockPos> emptyPool = new TreeSet<>();

        for (SortPlanner.ContainerSnapshot cx : all) {
            if (cx.usedSlots() == 0 && !pinOwner.containsKey(cx.pos())) {
                emptyPool.add(cx.pos());
            }
        }

        Set<BlockPos> claimedEmpties = new TreeSet<>();
        TreeSet<BlockPos> claimable = new TreeSet<>(probePool);
        claimable.addAll(emptyPool);
        int claimableAtStart = claimable.size();
        Map<String, List<BlockPos>> sigTargets = new LinkedHashMap<>();
        Map<BlockPos, Set<String>> withdrawBySource = new HashMap<>();
        Set<String> allKeys = new TreeSet<>(holders.keySet());
        allKeys.addAll(pins.keySet());
        Map<String, Integer> totals = new HashMap<>();

        for (Entry<String, Map<BlockPos, Integer>> exx : holders.entrySet()) {
            totals.put(exx.getKey(), exx.getValue().values().stream().mapToInt(Integer::intValue).sum());
        }

        List<String> keys = new ArrayList<>(allKeys);
        keys.sort(Comparator.<String>comparingInt(k -> -totals.getOrDefault(k, 0)).thenComparing(k -> (String)k));
        List<SortPlanner.Kind> kinds = new ArrayList<>();

        for (String sig : keys) {
            Map<BlockPos, Integer> perContainer = holders.getOrDefault(sig, Map.of());
            List<BlockPos> pinned = pins.getOrDefault(sig, List.of());
            int total = totals.getOrDefault(sig, 0);
            if (pinned.isEmpty()) {
                if (total < minSigCount) {
                    continue;
                }

                if (perContainer.size() == 1) {
                    BlockPos only = perContainer.keySet().iterator().next();
                    if (sig.equals(resident.get(only))) {
                        sigTargets.put(sig, new ArrayList<>(List.of(only)));
                        continue;
                    }

                    if (!exemptFromOwnChestMin(sig) && total < minForOwnChest) {
                        continue;
                    }
                }
            }

            List<BlockPos> targets = new ArrayList<>(pinned);
            Set<BlockPos> targetSet = new TreeSet<>(targets);
            List<BlockPos> residentChests = new ArrayList<>();
            List<BlockPos> otherHolders = new ArrayList<>();

            for (BlockPos px : perContainer.keySet()) {
                if (!targetSet.contains(px)) {
                    String owner = pinOwner.get(px);
                    if (owner == null || owner.equals(sig)) {
                        if (sig.equals(resident.get(px))) {
                            residentChests.add(px);
                        } else {
                            otherHolders.add(px);
                        }
                    }
                }
            }

            Comparator<BlockPos> byCount = Comparator.<BlockPos>comparingInt(pxx -> -perContainer.get(pxx)).thenComparing(pxx -> pxx);
            residentChests.sort(byCount);
            otherHolders.sort(byCount);
            int maxStack = Math.max(1, maxStackOf.applyAsInt(sig));
            int capacity = 0;

            for (BlockPos pxx : targets) {
                capacity += freeSlots.getOrDefault(pxx, 27) * maxStack;
            }

            int movable = total;
            int holdersInTargets = 0;

            for (BlockPos pxx : perContainer.keySet()) {
                if (targetSet.contains(pxx)) {
                    holdersInTargets++;
                }
            }

            for (BlockPos pxxx : targets) {
                movable -= perContainer.getOrDefault(pxxx, 0);
            }

            SortPlanner.Kind kind = new SortPlanner.Kind(
                sig,
                maxStack,
                perContainer,
                targets,
                targetSet,
                otherHolders,
                !pinned.isEmpty() || exemptFromOwnChestMin(sig) || total >= minForOwnChest,
                !targets.isEmpty() ? targets.get(0) : (!otherHolders.isEmpty() ? otherHolders.get(0) : origin)
            );
            kind.capacity = capacity;
            kind.movable = movable;
            kind.holdersInTargets = holdersInTargets;
            Iterator chestIterator = residentChests.iterator();

            while (true) {
                if (chestIterator.hasNext()) {
                    BlockPos candidate = (BlockPos)chestIterator.next();
                    if (kind.targets.isEmpty() || kind.capacity < kind.movable) {
                        kind.targets.add(candidate);
                        kind.targetSet.add(candidate);
                        kind.holdersInTargets++;
                        kind.capacity = kind.capacity + freeSlots.getOrDefault(candidate, 0) * maxStack;
                        kind.movable = kind.movable - perContainer.getOrDefault(candidate, 0);
                        continue;
                    }
                }

                kinds.add(kind);
                break;
            }
        }

        for (SortPlanner.Kind k : kinds) {
            if (probePool.isEmpty() && emptyPool.isEmpty()) {
                break;
            }

            if (k.entitled && k.targets.isEmpty()) {
                claim(k, probePool, emptyPool, claimedEmpties, freeSlots);
            }
        }

        while (!probePool.isEmpty() || !emptyPool.isEmpty()) {
            SortPlanner.Kind neediest = null;
            int worst = 0;

            for (SortPlanner.Kind k : kinds) {
                if (k.entitled) {
                    int deficit = k.deficitSlots();
                    if (deficit > worst) {
                        worst = deficit;
                        neediest = k;
                    }
                }
            }

            if (neediest == null) {
                break;
            }

            claim(neediest, probePool, emptyPool, claimedEmpties, freeSlots);
        }

        List<String> homeless = new ArrayList<>();
        List<String> tight = new ArrayList<>();

        for (SortPlanner.Kind kx : kinds) {
            for (BlockPos candidate : kx.otherHolders) {
                if (!kx.targets.isEmpty() && kx.capacity >= kx.movable || !kx.perContainer.isEmpty() && kx.holdersInTargets >= kx.perContainer.size() - 1) {
                    break;
                }

                kx.targets.add(candidate);
                kx.targetSet.add(candidate);
                kx.holdersInTargets++;
                kx.capacity = kx.capacity + freeSlots.getOrDefault(candidate, 0) * kx.maxStack;
                kx.movable = kx.movable - kx.perContainer.getOrDefault(candidate, 0);
            }

            if (kx.targets.isEmpty()) {
                homeless.add(SortGroupKey.friendlyName(kx.sig));
            } else {
                if (kx.capacity < kx.movable) {
                    tight.add(SortGroupKey.friendlyName(kx.sig));
                }

                sigTargets.put(kx.sig, kx.targets);

                for (BlockPos holder : kx.perContainer.keySet()) {
                    if (!kx.targetSet.contains(holder)) {
                        withdrawBySource.computeIfAbsent(holder, x -> new TreeSet<>()).add(kx.sig);
                    }
                }
            }
        }

        if (!homeless.isEmpty()) {
            warnings.add(
                Lang.f(
                    "%s kind(s) have no chest to go to: %s. All %s empty/unindexed chest(s) in the area were already claimed \u2014 widen the area over the empty chests, add more of them, or raise min-shulkers-for-own-chest so fewer kinds ask for one.",
                    homeless.size(),
                    summarize(homeless),
                    claimableAtStart
                )
            );
        }

        if (!tight.isEmpty()) {
            warnings.add(Lang.f("%s kind(s) won't fit fully in their chests and will only fill what's there: %s.", tight.size(), summarize(tight)));
        }

        List<SortPlanner.SweepJob> jobs = new ArrayList<>();

        for (SortPlanner.ContainerSnapshot cxx : byDistance(all, origin)) {
            Set<String> sigs = withdrawBySource.get(cxx.pos());
            if (sigs != null && !sigs.isEmpty()) {
                jobs.add(new SortPlanner.SweepJob(cxx.pos(), sigs));
            }
        }

        return new SortPlanner.Plan(jobs, sigTargets, claimedEmpties, warnings);
    }

    private static void claim(
        SortPlanner.Kind kind, TreeSet<BlockPos> probePool, TreeSet<BlockPos> emptyPool, Set<BlockPos> claimedEmpties, Map<BlockPos, Integer> freeSlots
    ) {
        BlockPos claim = nearest(probePool.isEmpty() ? emptyPool : probePool, kind.anchor);
        if (claim != null) {
            probePool.remove(claim);
            emptyPool.remove(claim);
            claimedEmpties.add(claim);
            kind.targets.add(claim);
            kind.targetSet.add(claim);
            kind.capacity = kind.capacity + freeSlots.getOrDefault(claim, 27) * kind.maxStack;
        }
    }

    private static boolean exemptFromOwnChestMin(String sig) {
        return SortGroupKey.isShulkerKey(sig) || "mixed#items".equals(sig);
    }

    private static String summarize(List<String> names) {
        int shown = Math.min(3, names.size());
        String head = String.join(", ", names.subList(0, shown));
        return names.size() > shown ? head + ", +" + (names.size() - shown) + " more" : head;
    }

    private static BlockPos nearest(TreeSet<BlockPos> pool, BlockPos anchor) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos p : pool) {
            double d = anchor.getSquaredDistance(p);
            if (d < bestDist) {
                best = p;
                bestDist = d;
            }
        }

        return best;
    }

    private static List<SortPlanner.ContainerSnapshot> byDistance(List<SortPlanner.ContainerSnapshot> containers, BlockPos origin) {
        List<SortPlanner.ContainerSnapshot> ordered = new ArrayList<>(containers);
        ordered.sort(
            Comparator.<SortPlanner.ContainerSnapshot>comparingDouble(c -> origin.getSquaredDistance(c.pos())).thenComparing(SortPlanner.ContainerSnapshot::pos)
        );
        return ordered;
    }

    public record ContainerSnapshot(BlockPos pos, String type, int estSlots, int usedSlots, Map<String, Integer> sigCounts) {
    }

    private static final class Kind {
        final String sig;
        final int maxStack;
        final Map<BlockPos, Integer> perContainer;
        final List<BlockPos> targets;
        final Set<BlockPos> targetSet;
        final List<BlockPos> otherHolders;
        final boolean entitled;
        final BlockPos anchor;
        int capacity;
        int movable;
        int holdersInTargets;

        Kind(
            String sig,
            int maxStack,
            Map<BlockPos, Integer> perContainer,
            List<BlockPos> targets,
            Set<BlockPos> targetSet,
            List<BlockPos> otherHolders,
            boolean entitled,
            BlockPos anchor
        ) {
            this.sig = sig;
            this.maxStack = maxStack;
            this.perContainer = perContainer;
            this.targets = targets;
            this.targetSet = targetSet;
            this.otherHolders = otherHolders;
            this.entitled = entitled;
            this.anchor = anchor;
        }

        int deficitSlots() {
            int items = this.movable - this.capacity;
            return items <= 0 ? 0 : (items + this.maxStack - 1) / this.maxStack;
        }
    }

    public record Plan(List<SortPlanner.SweepJob> jobs, Map<String, List<BlockPos>> sigTargets, Set<BlockPos> claimedEmpties, List<String> warnings) {
    }

    public record SweepJob(BlockPos pos, Set<String> withdrawSigs) {
    }
}
