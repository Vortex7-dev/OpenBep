package bep.hax.util;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

public class XaeroWaypointManager {
    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private static final Map<String, Set<XaeroWaypointManager.WaypointKey>> categoryWaypoints = new HashMap<>();

    public XaeroWaypointManager() {
    }

    public static boolean isAvailable() {
        return Utils.XAERO_AVAILABLE;
    }

    public static boolean addWaypoint(
        String category, BlockPos pos, String name, String initials, MapUtil.WpColor color, boolean temporary, @Nullable String dimension
    ) {
        if (!isAvailable()) {
            return false;
        } else {
            XaeroWaypointManager.WaypointKey key = new XaeroWaypointManager.WaypointKey(
                pos.getX(), pos.getY(), pos.getZ(), category, dimension
            );
            Set<XaeroWaypointManager.WaypointKey> existing = categoryWaypoints.computeIfAbsent(category, k -> new HashSet<>());
            if (existing.contains(key)) {
                return false;
            } else {
                String fullName = category + " - " + name;
                if (!MapUtil.addWaypoint(pos, fullName, initials, MapUtil.Purpose.Normal, color, temporary, dimension)) {
                    return false;
                } else {
                    existing.add(key);
                    return true;
                }
            }
        }
    }

    public static boolean addWaypoint(String category, BlockPos pos, String name, String initials, MapUtil.WpColor color, boolean temporary) {
        return addWaypoint(category, pos, name, initials, color, temporary, getCurrentDimension());
    }

    public static void removeWaypoint(String category, BlockPos pos) {
        if (isAvailable()) {
            String dimension = getCurrentDimension();
            XaeroWaypointManager.WaypointKey key = new XaeroWaypointManager.WaypointKey(
                pos.getX(), pos.getY(), pos.getZ(), category, dimension
            );
            Set<XaeroWaypointManager.WaypointKey> existing = categoryWaypoints.get(category);
            if (existing != null) {
                existing.remove(key);
            }

            MapUtil.removeWaypoints(
                category,
                p -> p.getX() == pos.getX() && p.getY() == pos.getY() && p.getZ() == pos.getZ(),
                Optional.empty(),
                dimension
            );
        }
    }

    public static void removeWaypointsInArea(String category, int minX, int minZ, int maxX, int maxZ, @Nullable String dimension) {
        if (isAvailable()) {
            Set<XaeroWaypointManager.WaypointKey> existing = categoryWaypoints.get(category);
            if (existing != null) {
                existing.removeIf(key -> key.x >= minX && key.x <= maxX && key.z >= minZ && key.z <= maxZ);
            }

            MapUtil.removeWaypointsInArea(category, minX, minZ, maxX, maxZ, dimension);
        }
    }

    public static void resetCategoryTracking(String category) {
        categoryWaypoints.remove(category);
    }

    @Nullable
    public static String getCurrentDimension() {
        return mc.world == null ? null : mc.world.getRegistryKey().getValue().getPath();
    }

    private record WaypointKey(int x, int y, int z, String category, @Nullable String dimension) {
        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            } else if (o != null && this.getClass() == o.getClass()) {
                XaeroWaypointManager.WaypointKey that = (XaeroWaypointManager.WaypointKey)o;
                return this.x == that.x
                    && this.y == that.y
                    && this.z == that.z
                    && Objects.equals(this.category, that.category)
                    && Objects.equals(this.dimension, that.dimension);
            } else {
                return false;
            }
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.x, this.y, this.z, this.category, this.dimension);
        }
    }
}
