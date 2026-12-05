package bep.hax.modules.macro;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.item.ItemStack;

final class MacroPlaybackRules {
    static final int ACTION_ANSWER_FRAMES = 20;
    static final int BARITONE_GRACE = 20;

    private MacroPlaybackRules() {
    }

    static int[] playedFrames(List<MacroFrame> frames, boolean skipIdle, boolean screensVerified) {
        int[] played = new int[frames.size()];
        int count = 0;
        int i = 0;

        while (i < frames.size()) {
            if (skipIdle && idle(frames, i)) {
                int end = i;

                while (idle(frames, end)) {
                    end++;
                }

                if (endedByWorld(frames, end, screensVerified)) {
                    while (i < end) {
                        played[count++] = i++;
                    }
                } else {
                    i = end;
                }
            } else {
                played[count++] = i++;
            }
        }

        return Arrays.copyOf(played, count);
    }

    static List<MacroFrame> withoutIdle(List<MacroFrame> frames) {
        List<MacroFrame> kept = new ArrayList<>();
        int previous = -1;

        for (int i : playedFrames(frames, true, false)) {
            MacroFrame frame = frames.get(i);

            for (int j = previous + 1; j < i; j++) {
                frame.idleBefore = frame.idleBefore + 1 + Math.max(0, frames.get(j).idleBefore);
            }

            kept.add(frame);
            previous = i;
        }

        return kept;
    }

    static int[] recordedTicks(List<MacroFrame> frames) {
        int[] ticks = new int[frames.size()];
        int tick = -1;

        for (int i = 0; i < ticks.length; i++) {
            tick += 1 + Math.max(0, frames.get(i).idleBefore);
            ticks[i] = tick;
        }

        return ticks;
    }

    private static boolean idle(List<MacroFrame> frames, int i) {
        if (i + 1 < frames.size() && quiet(frames.get(i))) {
            MacroFrame frame = frames.get(i);
            MacroFrame next = frames.get(i + 1);
            return samePosition(frame, next)
                && frame.yaw == next.yaw
                && frame.pitch == next.pitch
                && frame.selectedSlot == next.selectedSlot
                && Objects.equals(frame.currentScreenClass, next.currentScreenClass);
        } else {
            return false;
        }
    }

    private static boolean endedByWorld(List<MacroFrame> frames, int end, boolean screensVerified) {
        if (end + 1 < frames.size() && quiet(frames.get(end))) {
            MacroFrame frame = frames.get(end);
            MacroFrame next = frames.get(end + 1);
            return !samePosition(frame, next) || !screensVerified && !Objects.equals(frame.currentScreenClass, next.currentScreenClass);
        } else {
            return false;
        }
    }

    private static boolean quiet(MacroFrame frame) {
        return frame.actions.isEmpty()
            && frame.movementForward == 0.0F
            && frame.movementSideways == 0.0F
            && !frame.jumping
            && !frame.sneaking
            && !frame.sprinting
            && !frame.using
            && !frame.attacking;
    }

    private static boolean samePosition(MacroFrame a, MacroFrame b) {
        return a.posX == b.posX && a.posY == b.posY && a.posZ == b.posZ;
    }

    static boolean inventoryWithoutScreen(MacroMenuIdentity recorded, MacroMenuIdentity actual, boolean inventoryMenuOpen) {
        return recorded != null && "player-inventory".equals(recorded.source()) && actual == null && inventoryMenuOpen;
    }

    static boolean replaysUse(List<MacroFrame> frames) {
        for (MacroFrame frame : frames) {
            for (MacroAction action : frame.actions) {
                if (action.type == MacroAction.Type.INTERACT_BLOCK
                    || action.type == MacroAction.Type.INTERACT_ITEM
                    || action.type == MacroAction.Type.INTERACT_ENTITY) {
                    return true;
                }
            }
        }

        return false;
    }

    static boolean holdUse(boolean recorded, boolean replaysUse, boolean usingItem) {
        return recorded && (!replaysUse || usingItem);
    }

    static double frameDrift(double x, double z, List<MacroFrame> frames, int[] played, int current) {
        MacroFrame frame = frames.get(played[current]);
        double drift = Math.hypot(x - frame.posX, z - frame.posZ);

        for (int i = current; i > 0 && current - i < 20; i--) {
            MacroFrame acted = frames.get(played[i]);
            MacroFrame before = frames.get(played[i - 1]);
            if (!acted.actions.isEmpty()
                && before.hasMovement
                && (i >= current || !acted.actions.stream().noneMatch(a -> a.type == MacroAction.Type.INTERACT_ENTITY))) {
                drift = Math.min(drift, Math.hypot(x - before.posX, z - before.posZ));
            }
        }

        return drift;
    }

    static boolean baritoneSettled(int ticks, boolean pathing, boolean goalActive) {
        return ticks > 20 && !pathing && !goalActive;
    }

    static boolean sprinting(boolean requested, boolean alreadySprinting, boolean blinded) {
        return requested && (alreadySprinting || !blinded);
    }

    static boolean validSlot(int slot, int slots) {
        return slot == -999 || slot >= 0 && slot < slots;
    }

    static boolean isGuiAction(MacroAction.Type type) {
        return switch (type) {
            case CLICK_SLOT, CONTAINER_BUTTON, RENAME_ITEM, SELECT_TRADE, CLOSE_SCREEN -> true;
            default -> false;
        };
    }

    static boolean countsAsDispatch(MacroAction.Type type, Packet<?> packet) {
        return MacroMenuTracker.affectsMenu(packet) && (type != MacroAction.Type.CLICK_SLOT || !(packet instanceof ServerboundRenameItemPacket));
    }

    static boolean awaitsRename(ItemStack before, ItemStack predicted) {
        return !predicted.isEmpty() && !ItemStack.matches(before, predicted);
    }

    static boolean dispatched(MacroAction action, int containerId, Packet<?> packet) {
        return switch (action.type) {
            case CLICK_SLOT -> {
                if (packet instanceof ServerboundContainerClickPacket click
                    && click.containerId() == containerId
                    && click.slotNum() == action.slotId
                    && click.buttonNum() == action.button
                    && click.containerInput().name().equals(action.actionType)) {
                    yield true;
                }

                yield false;
            }
            case CONTAINER_BUTTON -> {
                if (packet instanceof ServerboundContainerButtonClickPacket button && button.containerId() == containerId && button.buttonId() == action.button) {
                    yield true;
                }

                yield false;
            }
            case RENAME_ITEM -> {
                if (packet instanceof ServerboundRenameItemPacket rename && rename.getName().equals(action.message)) {
                    yield true;
                }

                yield false;
            }
            case SELECT_TRADE -> {
                if (packet instanceof ServerboundSelectTradePacket trade && trade.getItem() == action.slotId) {
                    yield true;
                }

                yield false;
            }
            case CLOSE_SCREEN -> {
                if (packet instanceof ServerboundContainerClosePacket close && close.getContainerId() == containerId) {
                    yield true;
                }

                yield false;
            }
            default -> false;
        };
    }
}
