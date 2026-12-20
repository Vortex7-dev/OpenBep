package bep.hax.mixin;

import bep.hax.accessor.PatEntityIdAccess;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;
import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({EntityRenderer.class})
public abstract class EntityRendererPatStateMixin {
    public EntityRendererPatStateMixin() {
    }

    @Inject(
        method = {"updateRenderState"},
        at = {@At("TAIL")}
    )
    private void bephax$captureEntityId(Entity entity, EntityRenderState state, float tickDelta, CallbackInfo ci) {
        ((PatEntityIdAccess)state).bephax$setPatEntityId(entity.getId());
    }
}
