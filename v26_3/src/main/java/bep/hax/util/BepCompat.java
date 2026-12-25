package bep.hax.util;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

// 26.3 spells the seam calls differently from the 26.2 trunk; see the mojang BepCompat for the list.
// Every body here produces the same effect as the 26.3 override copies it replaces.
public final class BepCompat {
    private BepCompat() {
    }

    public static void swing(LivingEntity entity, InteractionHand hand) {
        entity.swing(hand, SwingAnimation.DEFAULT, false);
    }

    public static void swingPacket(LivingEntity entity, ClientPacketListener connection, InteractionHand hand) {
        entity.swing(hand, SwingAnimation.DEFAULT, false);
    }

    public static boolean isSwingPacket(Packet<?> packet) {
        return false;
    }

    public static InteractionHand swingHand(Packet<?> packet) {
        return null;
    }

    public static Object swingPacket(InteractionHand hand) {
        return null;
    }

    public static void sendExtra(Connection connection, Object packet) {
    }

    public static boolean clientSwing(InteractionResult.Success success) {
        return success.swingSource() == InteractionResult.SwingSource.PREDICTED;
    }

    public static boolean swingModeClient(Object mode) {
        return ((meteordevelopment.meteorclient.utils.player.SwingMode)mode).client();
    }

    public static Object clientSwingMode() {
        return meteordevelopment.meteorclient.utils.player.SwingMode.Client;
    }

    public static BlockHitResult hitResult(ServerboundUseItemOnPacket packet) {
        return packet.hitResult();
    }

    public static InteractionHand hand(ServerboundUseItemOnPacket packet) {
        return packet.hand();
    }

    public static InteractionHand hand(ServerboundUseItemPacket packet) {
        return packet.hand();
    }

    public static IntList entityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.entityIds();
    }

    public static void rotate(PoseStack poseStack, Quaternionfc rotation) {
        poseStack.rotate(rotation);
    }

    public static boolean isKeyDown(Minecraft mc, int key) {
        return InputConstants.isKeyDown(key);
    }

    public static void openUri(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    public static boolean isCarryingEnderman(Entity entity) {
        return entity instanceof Enderman enderman && enderman.getCarriedBlock() != null;
    }

    public static SignText signFrontText(SignBlockEntity sign) {
        return sign.getText(SignTextSlot.FRONT);
    }

    public static SignText signBackText(SignBlockEntity sign) {
        return sign.getText(SignTextSlot.BACK);
    }

    public static List<Component> signMessages(SignText text, boolean filtered) {
        return text.getMessages(filtered);
    }

    public static SignText withSignMessages(SignText text, List<Component> messages, List<Component> filtered) {
        return new SignText(messages, filtered, text.getColor(), text.hasGlowingText());
    }

    public static boolean isAxe(ItemStack stack) {
        return stack.is(ItemTags.AXES);
    }

    public static Vec3 interpPosition(InterpolationHandler lerp) {
        return lerp.target().position();
    }

    public static float interpYRot(InterpolationHandler lerp) {
        return lerp.target().yRot();
    }

    public static float interpXRot(InterpolationHandler lerp) {
        return lerp.target().xRot();
    }

    public static boolean dropItem(LocalPlayer player, MultiPlayerGameMode gameMode, boolean entireStack) {
        gameMode.dropItem(player, entireStack);
        return true;
    }

    public static int selectedSlot(Inventory inventory) {
        return inventory.getSelectedSlot();
    }
}
