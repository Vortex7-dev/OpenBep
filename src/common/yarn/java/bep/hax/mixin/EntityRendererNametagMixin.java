package bep.hax.mixin;

import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Nametags;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({EntityRenderer.class})
public abstract class EntityRendererNametagMixin {
    public EntityRendererNametagMixin() {
    }

    @Shadow
    protected abstract boolean hasLabel(Entity entity, double distance);

    @Redirect(
        method = {"updateRenderState"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/EntityRenderer;hasLabel(Lnet/minecraft/entity/Entity;D)Z"
        )
    )
    private boolean bephax$hideVanillaPlayerNametag(EntityRenderer self, Entity entity, double distanceSq) {
        boolean hasLabel = this.hasLabel(entity, distanceSq);
        if (!hasLabel) {
            return false;
        } else {
            if (entity instanceof PlayerEntity player) {
                Nametags nametags = (Nametags)Modules.get().get(Nametags.class);
                if (nametags != null && nametags.playerNametags() && (!nametags.excludeBots() || EntityUtils.getGameMode(player) != null)) {
                    return false;
                }
            }

            return hasLabel;
        }
    }
}
