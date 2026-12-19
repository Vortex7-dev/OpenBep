package bep.hax.modules.macro;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

public class MacroAction {
    public MacroAction.Type type;
    public int slotId;
    public int button;
    @Nullable
    public String actionType;
    @Nullable
    public String screenHandlerClass;
    @Nullable
    public MacroMenuIdentity menu;
    public int blockX;
    public int blockY;
    public int blockZ;
    public double hitX;
    public double hitY;
    public double hitZ;
    @Nullable
    public String direction;
    @Nullable
    public String digAction;
    @Nullable
    public String hand;
    public int hotbarSlot;
    public boolean dropEntireStack;
    @Nullable
    public String message;
    @Nullable
    public String entityType;
    @Nullable
    public String entityUuid;
    public boolean hasEntityHit;
    public double entityDx;
    public double entityDy;
    public double entityDz;
    public double entityAbsX;
    public double entityAbsY;
    public double entityAbsZ;

    public MacroAction() {
    }

    public static MacroAction clickSlot(int slotId, int button, String actionType, String screenHandlerClass) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.CLICK_SLOT;
        a.slotId = slotId;
        a.button = button;
        a.actionType = actionType;
        a.screenHandlerClass = screenHandlerClass;
        return a;
    }

    public static MacroAction containerButton(int buttonId) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.CONTAINER_BUTTON;
        a.button = buttonId;
        return a;
    }

    public static MacroAction renameItem(String name) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.RENAME_ITEM;
        a.message = name;
        return a;
    }

    public static MacroAction selectTrade(int tradeIndex) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.SELECT_TRADE;
        a.slotId = tradeIndex;
        return a;
    }

    public static MacroAction closeScreen() {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.CLOSE_SCREEN;
        return a;
    }

    public static MacroAction interactBlock(int bx, int by, int bz, double hx, double hy, double hz, String direction, String hand) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.INTERACT_BLOCK;
        a.blockX = bx;
        a.blockY = by;
        a.blockZ = bz;
        a.hitX = hx;
        a.hitY = hy;
        a.hitZ = hz;
        a.direction = direction;
        a.hand = hand;
        return a;
    }

    public static MacroAction attackBlock(int bx, int by, int bz, String direction) {
        return attackBlock(bx, by, bz, direction, null);
    }

    public static MacroAction attackBlock(int bx, int by, int bz, String direction, String digAction) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.ATTACK_BLOCK;
        a.blockX = bx;
        a.blockY = by;
        a.blockZ = bz;
        a.direction = direction;
        a.digAction = digAction;
        return a;
    }

    public static MacroAction interactItem(String hand) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.INTERACT_ITEM;
        a.hand = hand;
        return a;
    }

    public static MacroAction swapHotbarSlot(int slot) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.SWAP_HOTBAR_SLOT;
        a.hotbarSlot = slot;
        return a;
    }

    public static MacroAction dropItem(boolean entireStack) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.DROP_ITEM;
        a.dropEntireStack = entireStack;
        return a;
    }

    public static MacroAction sendChat(String message) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.SEND_CHAT;
        a.message = message;
        return a;
    }

    public static MacroAction interactEntity(String entityType, double dx, double dy, double dz, double absX, double absY, double absZ, String hand) {
        MacroAction a = new MacroAction();
        a.type = MacroAction.Type.INTERACT_ENTITY;
        a.entityType = entityType;
        a.entityDx = dx;
        a.entityDy = dy;
        a.entityDz = dz;
        a.entityAbsX = absX;
        a.entityAbsY = absY;
        a.entityAbsZ = absZ;
        a.hand = hand;
        return a;
    }

    Vec3d entityHitLocation(Vec3d position, double height) {
        return this.hasEntityHit ? position.add(this.hitX, this.hitY, this.hitZ) : position.add(0.0, height / 2.0, 0.0);
    }

    /** 1.21.8's Vec3d has no isFinite(): check the three components. */
    static boolean isFinite(Vec3d vec) {
        return vec != null && Double.isFinite(vec.x) && Double.isFinite(vec.y) && Double.isFinite(vec.z);
    }

    @Nullable
    static Vec3d entityRayHit(Box box, Vec3d eye, double reach, float yaw, float pitch) {
        if (!isFinite(eye) || !Double.isFinite(reach) || reach <= 0.0 || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            return null;
        } else if (box.contains(eye)) {
            return eye;
        } else {
            Vec3d end = eye.add(Vec3d.fromPolar(pitch, yaw).multiply(reach));
            return (Vec3d)box.raycast(eye, end).orElse(null);
        }
    }

    static boolean aimAdmits(Box box, Vec3d eye, double reach, float serverYaw, float serverPitch, float sentYaw, float sentPitch) {
        return entityRayHit(box, eye, reach, serverYaw, serverPitch) != null || entityRayHit(box, eye, reach, sentYaw, sentPitch) != null;
    }

    @Nullable
    static <T> T pickEntityTarget(
        Iterable<T> candidates, @Nullable String recordedUuid, Function<T, String> uuid, Predicate<T> player, ToDoubleFunction<T> distanceToRecorded
    ) {
        T nearest = null;
        double nearestDistance = 5.0;

        for (T candidate : candidates) {
            if (recordedUuid != null && recordedUuid.equals(uuid.apply(candidate))) {
                return candidate;
            }

            if (recordedUuid == null || !player.test(candidate)) {
                double distance = distanceToRecorded.applyAsDouble(candidate);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = candidate;
                }
            }
        }

        return nearest;
    }

    public static enum Type {
        CLICK_SLOT,
        CONTAINER_BUTTON,
        RENAME_ITEM,
        SELECT_TRADE,
        CLOSE_SCREEN,
        INTERACT_BLOCK,
        INTERACT_ITEM,
        ATTACK_BLOCK,
        SWAP_HOTBAR_SLOT,
        DROP_ITEM,
        SEND_CHAT,
        INTERACT_ENTITY,
        ATTACK_ENTITY;

        private Type() {
        }
    }
}
