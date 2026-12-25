package bep.hax.mixin;

import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Nametags;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({EntityRenderer.class})
public abstract class EntityRendererNametagMixin {
    public EntityRendererNametagMixin() {
    }

    @Shadow
    protected abstract boolean shouldShowName(Entity entity, double distance);

    @Redirect(
        method = {"extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;shouldShowName(Lnet/minecraft/world/entity/Entity;D)Z"
        )
    )
    private boolean bephax$hideVanillaPlayerNametag(EntityRenderer self, Entity entity, double distanceSq) {
        boolean hasLabel = this.shouldShowName(entity, distanceSq);
        if (!hasLabel) {
            return false;
        } else {
            if (entity instanceof Player player) {
                Nametags nametags = (Nametags)Modules.get().get(Nametags.class);
                if (nametags != null && nametags.playerNametags() && (!nametags.excludeBots() || EntityUtils.getGameMode(player) != null)) {
                    return false;
                }
            }

            return hasLabel;
        }
    }
}
