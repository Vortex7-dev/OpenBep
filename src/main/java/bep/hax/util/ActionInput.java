package bep.hax.util;

import bep.hax.managers.MiningManager;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.phys.HitResult.Type;

public final class ActionInput {
    private ActionInput() {
    }

    public static boolean pending() {
        return conflicts()
            || MeteorClient.mc.gui.screen() instanceof AbstractContainerScreen
            || MeteorClient.mc.player.isUsingItem()
            || MeteorClient.mc.options.keyUse.isDown();
    }

    public static boolean conflicts() {
        return MeteorClient.mc.player == null
            || MeteorClient.mc.level == null
            || MeteorClient.mc.gameMode == null
            || !MeteorClient.mc.player.isAlive()
            || MeteorClient.mc.player.isSpectator()
            || MeteorClient.mc.gameMode.isDestroying()
            || pressed(MeteorClient.mc.options.keyAttack)
            || clicked(MeteorClient.mc.options.keyUse)
            || pressed(MeteorClient.mc.options.keyPickItem);
    }

    public static boolean manualClick() {
        return clicked(MeteorClient.mc.options.keyUse) || clicked(MeteorClient.mc.options.keyAttack) && aimedAt(Type.ENTITY);
    }

    public static boolean digging() {
        return MeteorClient.mc.gameMode.isDestroying()
            || MiningManager.get().controllerDigging()
            || MeteorClient.mc.options.keyAttack.isDown() && aimedAt(Type.BLOCK);
    }

    private static boolean aimedAt(Type type) {
        return MeteorClient.mc.hitResult != null && MeteorClient.mc.hitResult.getType() == type;
    }

    private static boolean pressed(KeyMapping key) {
        return pressed(key.isDown(), ((KeyMappingAccessor)key).meteor$getClickCount());
    }

    private static boolean clicked(KeyMapping key) {
        return pressed(false, ((KeyMappingAccessor)key).meteor$getClickCount());
    }

    static boolean pressed(boolean down, int queuedClicks) {
        return down || queuedClicks > 0;
    }
}
