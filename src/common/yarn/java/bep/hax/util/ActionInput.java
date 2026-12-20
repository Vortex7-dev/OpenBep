package bep.hax.util;

import bep.hax.managers.MiningManager;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.mixin.KeyBindingAccessor;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.util.hit.HitResult.Type;

public final class ActionInput {
    private ActionInput() {
    }

    public static boolean pending() {
        return conflicts()
            || MeteorClient.mc.currentScreen instanceof HandledScreen
            || MeteorClient.mc.player.isUsingItem()
            || MeteorClient.mc.options.useKey.isPressed();
    }

    public static boolean conflicts() {
        return MeteorClient.mc.player == null
            || MeteorClient.mc.world == null
            || MeteorClient.mc.interactionManager == null
            || !MeteorClient.mc.player.isAlive()
            || MeteorClient.mc.player.isSpectator()
            || MeteorClient.mc.interactionManager.isBreakingBlock()
            || pressed(MeteorClient.mc.options.attackKey)
            || clicked(MeteorClient.mc.options.useKey)
            || pressed(MeteorClient.mc.options.pickItemKey);
    }

    public static boolean manualClick() {
        return clicked(MeteorClient.mc.options.useKey) || clicked(MeteorClient.mc.options.attackKey) && aimedAt(Type.ENTITY);
    }

    public static boolean digging() {
        return MeteorClient.mc.interactionManager.isBreakingBlock()
            || MiningManager.get().controllerDigging()
            || MeteorClient.mc.options.attackKey.isPressed() && aimedAt(Type.BLOCK);
    }

    private static boolean aimedAt(Type type) {
        return MeteorClient.mc.crosshairTarget != null && MeteorClient.mc.crosshairTarget.getType() == type;
    }

    private static boolean pressed(KeyBinding key) {
        return pressed(key.isPressed(), ((KeyBindingAccessor)key).meteor$getTimesPressed());
    }

    private static boolean clicked(KeyBinding key) {
        return pressed(false, ((KeyBindingAccessor)key).meteor$getTimesPressed());
    }

    static boolean pressed(boolean down, int queuedClicks) {
        return down || queuedClicks > 0;
    }
}
