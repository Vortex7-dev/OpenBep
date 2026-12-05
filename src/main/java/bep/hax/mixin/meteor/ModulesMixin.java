package bep.hax.mixin.meteor;

import bep.hax.Bep;
import bep.hax.util.MouseBindRepair;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {Modules.class},
    remap = false
)
public class ModulesMixin {
    @Unique
    private final Set<Module> bephax$activeAtLoopStart = new ReferenceOpenHashSet();

    public ModulesMixin() {
    }

    @ModifyExpressionValue(
        method = {"onGameJoined", "onGameLeft"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/Modules;getAll()Ljava/util/Collection;"
        )},
        require = 2
    )
    private Collection<Module> bephax$snapshotActive(Collection<Module> modules) {
        List<Module> snapshot = modules.stream().filter(m -> m.isActive() && !m.runInMainMenu).toList();
        this.bephax$activeAtLoopStart.clear();
        this.bephax$activeAtLoopStart.addAll(snapshot);
        return snapshot;
    }

    @Inject(
        method = {"onGameLeft"},
        at = {@At("TAIL")},
        require = 1
    )
    private void bephax$leaveLateActivations(GameLeftEvent event, CallbackInfo ci) {
        for (Module module : ((Modules)(Object)this).getAll()) {
            if (module.isActive() && !module.runInMainMenu && !this.bephax$activeAtLoopStart.contains(module)) {
                MeteorClient.EVENT_BUS.unsubscribe(module);
                module.onDeactivate();
            }
        }

        this.bephax$activeAtLoopStart.clear();
    }

    @Inject(
        method = {"fromTag(Lnet/minecraft/nbt/NbtCompound;)Lmeteordevelopment/meteorclient/systems/modules/Modules;"},
        at = {@At("RETURN")},
        require = 1
    )
    private void bephax$dropMouseBinds(NbtCompound tag, CallbackInfoReturnable<Modules> cir) {
        int cleared = 0;

        for (Module module : ((Modules)(Object)this).getAll()) {
            if (MouseBindRepair.isMisread(module.keybind, Keybind.none())) {
                module.keybind.reset();
                cleared++;
            }

            for (SettingGroup group : module.settings) {
                for (Setting<?> setting : group) {
                    if (setting.get() instanceof Keybind keybind
                        && setting.getDefaultValue() instanceof Keybind defaultBind
                        && MouseBindRepair.isMisread(keybind, defaultBind)) {
                        setting.reset();
                        cleared++;
                    }
                }
            }
        }

        if (cleared > 0) {
            Bep.LOG.warn("Cleared {} keybind(s) stuck on a mouse button no bind can hold; load the BepHax profile again to get its binds back", cleared);
        }
    }
}
