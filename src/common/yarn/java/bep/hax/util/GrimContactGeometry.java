package bep.hax.util;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.scoreboard.AbstractTeam.CollisionRule;

public final class GrimContactGeometry {
    private GrimContactGeometry() {
    }

    public static Box scaledBox(Vec3d position, float width, float height, float scale) {
        float half = width * scale / 2.0F;
        float scaledHeight = height * scale;
        return new Box(
            position.x - half,
            position.y,
            position.z - half,
            position.x + half,
            position.y + scaledHeight,
            position.z + half
        );
    }

    public static Box entityContact(Vec3d previous, Vec3d current, float scale, double threshold) {
        return scaledBox(previous, 0.6F, 1.8F, scale).union(scaledBox(current, 0.6F, 1.8F, scale).expand(threshold)).expand(0.2);
    }

    public static Box shulkerContact(Vec3d previous, Vec3d current, float scale) {
        Box feet = scaledBox(previous, 0.001F, 0.001F, scale);
        return feet.stretch(
                current.x - (feet.minX + feet.maxX) / 2.0,
                current.y - (feet.minY + feet.maxY) / 2.0,
                current.z - (feet.minZ + feet.maxZ) / 2.0
            )
            .expand(1.0);
    }

    public static boolean touches(Box first, Box second) {
        return second.maxX >= first.minX
            && second.minX <= first.maxX
            && second.maxY >= first.minY
            && second.minY <= first.maxY
            && second.maxZ >= first.minZ
            && second.minZ <= first.maxZ;
    }

    public static boolean hardIntersection(Box first, Box second) {
        return second.maxX - 1.0E-7 > first.minX
            && second.minX + 1.0E-7 < first.maxX
            && second.maxY - 1.0E-7 > first.minY
            && second.minY + 1.0E-7 < first.maxY
            && second.maxZ - 1.0E-7 > first.minZ
            && second.minZ + 1.0E-7 < first.maxZ;
    }

    public static boolean canPush(AbstractTeam entityTeam, AbstractTeam playerTeam) {
        CollisionRule entityRule = entityTeam == null ? CollisionRule.ALWAYS : entityTeam.getCollisionRule();
        CollisionRule playerRule = playerTeam == null ? CollisionRule.ALWAYS : playerTeam.getCollisionRule();
        if (entityRule != CollisionRule.NEVER && playerRule != CollisionRule.NEVER) {
            boolean sameTeam = entityTeam != null && entityTeam.isEqual(playerTeam);
            return (!sameTeam || entityRule != CollisionRule.PUSH_OWN_TEAM && playerRule != CollisionRule.PUSH_OWN_TEAM)
                && (entityRule != CollisionRule.PUSH_OTHER_TEAMS && playerRule != CollisionRule.PUSH_OTHER_TEAMS || sameTeam);
        } else {
            return false;
        }
    }
}
