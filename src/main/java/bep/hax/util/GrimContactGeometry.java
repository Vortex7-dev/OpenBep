package bep.hax.util;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;
import net.minecraft.world.scores.Team.CollisionRule;

public final class GrimContactGeometry {
    private GrimContactGeometry() {
    }

    public static AABB scaledBox(Vec3 position, float width, float height, float scale) {
        float half = width * scale / 2.0F;
        float scaledHeight = height * scale;
        return new AABB(
            position.x - half,
            position.y,
            position.z - half,
            position.x + half,
            position.y + scaledHeight,
            position.z + half
        );
    }

    public static AABB entityContact(Vec3 previous, Vec3 current, float scale, double threshold) {
        return scaledBox(previous, 0.6F, 1.8F, scale).minmax(scaledBox(current, 0.6F, 1.8F, scale).inflate(threshold)).inflate(0.2);
    }

    public static AABB shulkerContact(Vec3 previous, Vec3 current, float scale) {
        AABB feet = scaledBox(previous, 0.001F, 0.001F, scale);
        return feet.expandTowards(
                current.x - (feet.minX + feet.maxX) / 2.0,
                current.y - (feet.minY + feet.maxY) / 2.0,
                current.z - (feet.minZ + feet.maxZ) / 2.0
            )
            .inflate(1.0);
    }

    public static boolean touches(AABB first, AABB second) {
        return second.maxX >= first.minX
            && second.minX <= first.maxX
            && second.maxY >= first.minY
            && second.minY <= first.maxY
            && second.maxZ >= first.minZ
            && second.minZ <= first.maxZ;
    }

    public static boolean hardIntersection(AABB first, AABB second) {
        return second.maxX - 1.0E-7 > first.minX
            && second.minX + 1.0E-7 < first.maxX
            && second.maxY - 1.0E-7 > first.minY
            && second.minY + 1.0E-7 < first.maxY
            && second.maxZ - 1.0E-7 > first.minZ
            && second.minZ + 1.0E-7 < first.maxZ;
    }

    public static boolean canPush(Team entityTeam, Team playerTeam) {
        CollisionRule entityRule = entityTeam == null ? CollisionRule.ALWAYS : entityTeam.getCollisionRule();
        CollisionRule playerRule = playerTeam == null ? CollisionRule.ALWAYS : playerTeam.getCollisionRule();
        if (entityRule != CollisionRule.NEVER && playerRule != CollisionRule.NEVER) {
            boolean sameTeam = entityTeam != null && entityTeam.isAlliedTo(playerTeam);
            return (!sameTeam || entityRule != CollisionRule.PUSH_OWN_TEAM && playerRule != CollisionRule.PUSH_OWN_TEAM)
                && (entityRule != CollisionRule.PUSH_OTHER_TEAMS && playerRule != CollisionRule.PUSH_OTHER_TEAMS || sameTeam);
        } else {
            return false;
        }
    }
}
