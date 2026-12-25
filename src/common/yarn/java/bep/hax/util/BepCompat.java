package bep.hax.util;

import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import meteordevelopment.meteorclient.renderer.Renderer2D;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.MeteorToast;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.util.MacWindowUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Pair;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

// The one place a 1.21.x target cannot spell a call the way the trunk does. Every member stands
// for a rename of the same API between the trunk (1.21.11) and the older targets:
//   getPos -> getEntityPos, getWorld -> getEntityWorld, GameProfile getName/getId -> name/id,
//   PositionedSoundInstance master -> ui, ClientWorld addParticle -> addParticleClient.
// The targets that need the old spelling carry this file under <target>/src/main/java with only
// the renamed lines changed, so a module keeps one trunk copy instead of one copy per target.
// pos() reads the same field getPos()/getEntityPos() return: Entity.getX/Y/Z are this.pos.x/y/z
// on all four versions.
public final class BepCompat {
    private BepCompat() {
    }

    public static Vec3d pos(Entity entity) {
        return new Vec3d(entity.getX(), entity.getY(), entity.getZ());
    }

    public static World world(Entity entity) {
        return entity.getEntityWorld();
    }

    public static String profileName(GameProfile profile) {
        return profile.name();
    }

    public static UUID profileId(GameProfile profile) {
        return profile.id();
    }

    public static SoundInstance ui(SoundEvent sound, float pitch, float volume) {
        return PositionedSoundInstance.ui(sound, pitch, volume);
    }

    public static void particle(ClientWorld world, ParticleEffect effect, boolean force, boolean canSpawnOnMinimal,
                                double x, double y, double z, double velocityX, double velocityY, double velocityZ) {
        world.addParticleClient(effect, force, canSpawnOnMinimal, x, y, z, velocityX, velocityY, velocityZ);
    }

    // 1.21.4 made selectedSlot a public field and has no getSelectedSlot().
    public static int selectedSlot(PlayerInventory inventory) {
        return inventory.getSelectedSlot();
    }

    // getCrosshairTarget(float, Entity) exists from 1.21.11 on; older targets read the field.
    public static HitResult crosshairTarget(MinecraftClient mc) {
        return mc.player.getCrosshairTarget(1.0F, mc.player);
    }

    // Camera.getCameraPos() arrived in 1.21.8.
    public static Vec3d cameraPos(Camera camera) {
        return camera.getCameraPos();
    }

    // RenderLayers.entityTranslucent() replaced RenderLayer.getEntityTranslucent() in 1.21.11.
    public static RenderLayer entityTranslucent(Identifier texture) {
        return RenderLayers.entityTranslucent(texture);
    }

    // IRON_CHAIN replaced CHAIN in 1.21.11.
    public static Block chain() {
        return Blocks.IRON_CHAIN;
    }

    // Vec3d.isFinite() arrived in 1.21.11.
    public static boolean isFinite(Vec3d vec) {
        return vec.isFinite();
    }

    // NbtCompound gained getListOrEmpty() and default-value getters in 1.21.5.
    public static NbtList nbtListOrEmpty(NbtCompound tag, String key) {
        return tag.getListOrEmpty(key);
    }

    public static String nbtString(NbtCompound tag, String key) {
        return tag.getString(key, "");
    }

    public static String nbtStringOrNull(NbtCompound tag, String key) {
        return tag.getString(key, null);
    }

    public static float nbtFloat(NbtCompound tag, String key) {
        return tag.getFloat(key, Float.NaN);
    }

    public static int nbtInt(NbtCompound tag, String key) {
        return tag.getInt(key, 0);
    }

    // The packet classes became records in 1.21.11: accessors lost their get prefix.
    public static int clickSyncId(ClickSlotC2SPacket packet) {
        return packet.syncId();
    }

    public static int clickSlot(ClickSlotC2SPacket packet) {
        return packet.slot();
    }

    public static int clickButton(ClickSlotC2SPacket packet) {
        return packet.button();
    }

    public static SlotActionType clickActionType(ClickSlotC2SPacket packet) {
        return packet.actionType();
    }

    public static IntSet clickModifiedSlots(ClickSlotC2SPacket packet) {
        return packet.modifiedStacks().keySet();
    }

    public static int inventorySyncId(InventoryS2CPacket packet) {
        return packet.syncId();
    }

    public static int inventoryRevision(InventoryS2CPacket packet) {
        return packet.revision();
    }

    // Action.STAB exists from 1.21.11 on (spear stab).
    public static boolean stabAction(PlayerActionC2SPacket.Action action) {
        return action == PlayerActionC2SPacket.Action.STAB;
    }

    // shouldSkipHandAnimationOnSwap() arrived in 1.21.11; older targets compare item and count.
    public static boolean skipsHandAnimation(ItemStack acquired, ItemStack current) {
        return ItemStack.shouldSkipHandAnimationOnSwap(acquired.copyWithCount(1), current.copyWithCount(1), component -> component == DataComponentTypes.DAMAGE);
    }

    // Entity.findCollisions() is the 1.21.11 spelling of the world's block collisions.
    public static List<VoxelShape> blockCollisions(Entity entity, World world, Box box) {
        return Entity.findCollisions(entity, world, box);
    }

    // Renderer2D.render() lost its MatrixStack argument in 1.21.5.
    public static void render2dColor() {
        Renderer2D.COLOR.render();
    }

    // Renderer2D.render(GpuTextureView, GpuSampler) took its arguments in 1.21.11; earlier versions
    // pass the texture view (1.21.8), the raw texture (1.21.5) or nothing (1.21.4).
    public static void render2dTexture(AbstractTexture texture) {
        Renderer2D.TEXTURE.render(texture.getGlTextureView(), texture.getSampler());
    }

    // ClientWorld.playSoundClient(x, y, z, ..., false) is spelled playSoundFromEntity() on 1.21.4.
    public static void playEntitySound(ClientWorld world, Entity entity, SoundEvent sound, SoundCategory category, float volume, float pitch) {
        world.playSoundClient(entity.getX(), entity.getY(), entity.getZ(), sound, category, volume, pitch, false);
    }

    // MeteorToast.Builder replaced the public constructor in 1.21.8.
    public static MeteorToast toast(String title, String text, long duration) {
        return new MeteorToast.Builder(title).text(text).duration(duration).build();
    }

    // MacWindowUtil is absent from 1.21.4.
    public static boolean isMac() {
        return MacWindowUtil.IS_MAC;
    }

    // Modules.searchTitles() returned List<Pair<Module, String>> from 1.21.11 on (title hits).
    public static void searchTitles(String text, BiConsumer<Module, String> out) {
        for (Pair<Module, String> hit : Modules.get().searchTitles(text)) {
            out.accept(hit.getLeft(), hit.getRight());
        }
    }
}
