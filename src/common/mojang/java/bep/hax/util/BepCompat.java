package bep.hax.util;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.Arrays;
import java.util.List;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

// The one place the 26.x targets cannot spell a call the way the trunk does. Every member stands
// for a rename or a small API move between 26.2 (trunk) and 26.3: PoseStack.mulPose(Quaternionfc)
// became rotate(Quaternionfc), packets became records (getHitResult/getHand/getEntityIds became
// hitResult/hand/entityIds), swing() takes an animation and the client swing packet is gone in
// 26.3, the sign text getters moved behind SignTextSlot, InterpolationHandler became an interface
// with target(), and a few more (EnderMan -> Enderman, Util.getPlatform().openUri removed,
// InputConstants.isKeyDown(int), CrystalAura.SwingMode moved). The v26_3 target carries this file
// under <target>/src/main/java with only the bodies that differ re-spelled, so a module keeps one
// trunk copy instead of one copy per target.
public final class BepCompat {
    private BepCompat() {
    }

    public static void swing(LivingEntity entity, InteractionHand hand) {
        entity.swing(hand);
    }

    public static void swingPacket(LivingEntity entity, ClientPacketListener connection, InteractionHand hand) {
        connection.send(new ServerboundSwingPacket(hand));
    }

    public static boolean isSwingPacket(Packet<?> packet) {
        return packet instanceof ServerboundSwingPacket;
    }

    public static InteractionHand swingHand(Packet<?> packet) {
        return packet instanceof ServerboundSwingPacket swing ? swing.getHand() : null;
    }

    public static Object swingPacket(InteractionHand hand) {
        return new ServerboundSwingPacket(hand);
    }

    public static void sendExtra(Connection connection, Object packet) {
        if (packet != null) {
            connection.send((Packet<?>)packet);
        }
    }

    public static boolean clientSwing(InteractionResult.Success success) {
        return success.swingSource() == InteractionResult.SwingSource.CLIENT;
    }

    public static boolean swingModeClient(Object mode) {
        return ((CrystalAura.SwingMode)mode).client();
    }

    public static Object clientSwingMode() {
        return CrystalAura.SwingMode.Client;
    }

    public static BlockHitResult hitResult(ServerboundUseItemOnPacket packet) {
        return packet.getHitResult();
    }

    public static InteractionHand hand(ServerboundUseItemOnPacket packet) {
        return packet.getHand();
    }

    public static InteractionHand hand(ServerboundUseItemPacket packet) {
        return packet.getHand();
    }

    public static IntList entityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.getEntityIds();
    }

    public static void rotate(PoseStack poseStack, Quaternionfc rotation) {
        poseStack.mulPose(rotation);
    }

    public static boolean isKeyDown(Minecraft mc, int key) {
        return InputConstants.isKeyDown(mc.getWindow(), key);
    }

    public static void openUri(String url) {
        Util.getPlatform().openUri(url);
    }

    public static boolean isCarryingEnderman(Entity entity) {
        return entity instanceof EnderMan enderman && enderman.getCarriedBlock() != null;
    }

    public static SignText signFrontText(SignBlockEntity sign) {
        return sign.getFrontText();
    }

    public static SignText signBackText(SignBlockEntity sign) {
        return sign.getBackText();
    }

    public static List<Component> signMessages(SignText text, boolean filtered) {
        Component[] messages = text.getMessages(filtered);
        return messages == null ? null : Arrays.asList(messages);
    }

    public static SignText withSignMessages(SignText text, List<Component> messages, List<Component> filtered) {
        return new SignText(messages.toArray(new Component[0]), filtered.toArray(new Component[0]), text.getColor(), text.hasGlowingText());
    }

    public static boolean isAxe(ItemStack stack) {
        return stack.getItem() instanceof AxeItem;
    }

    public static Vec3 interpPosition(InterpolationHandler lerp) {
        return lerp.position();
    }

    public static float interpYRot(InterpolationHandler lerp) {
        return lerp.yRot();
    }

    public static float interpXRot(InterpolationHandler lerp) {
        return lerp.xRot();
    }

    public static boolean dropItem(LocalPlayer player, MultiPlayerGameMode gameMode, boolean entireStack) {
        return player.drop(entireStack);
    }

    public static int selectedSlot(Inventory inventory) {
        return inventory.getSelectedSlot();
    }
}
