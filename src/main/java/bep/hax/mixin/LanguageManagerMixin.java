package bep.hax.mixin;

import bep.hax.util.Lang;
import net.minecraft.client.resources.language.LanguageManager;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LanguageManager.class})
public abstract class LanguageManagerMixin {
    public LanguageManagerMixin() {
    }

    @Inject(
        method = {"onResourceManagerReload"},
        at = {@At("TAIL")}
    )
    private void bephax$reloadCatalog(ResourceManager resourceManager, CallbackInfo ci) {
        Lang.reload();
    }
}
