package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.util.TelemetryGate;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.telemetry.ClientTelemetryManager;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.TelemetryLogManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ClientTelemetryManager.class})
public abstract class ClientTelemetryManagerMixin {
    @Unique
    private Runnable bephax$openLogs;

    public ClientTelemetryManagerMixin() {
    }

    @WrapOperation(
        method = {"<init>"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/telemetry/TelemetryLogManager;open(Ljava/nio/file/Path;)Ljava/util/concurrent/CompletableFuture;"
        )}
    )
    private CompletableFuture<Optional<TelemetryLogManager>> bephax$deferLogs(Path root, Operation<CompletableFuture<Optional<TelemetryLogManager>>> original) {
        if (!BepSettings.Early.blockTelemetry()) {
            return (CompletableFuture<Optional<TelemetryLogManager>>)original.call(new Object[]{root});
        } else {
            CompletableFuture<Optional<TelemetryLogManager>> pending = new CompletableFuture<>();
            this.bephax$openLogs = () -> ((CompletableFuture<Optional<TelemetryLogManager>>)original.call(new Object[]{root}))
                .whenComplete((manager, error) -> pending.complete(error == null ? manager : Optional.empty()));
            return pending;
        }
    }

    @WrapMethod(
        method = {"createEventSender"}
    )
    private TelemetryEventSender bephax$gate(Operation<TelemetryEventSender> original) {
        return new TelemetryGate(() -> {
            this.bephax$openDeferredLogs();
            return (TelemetryEventSender)original.call(new Object[0]);
        });
    }

    @Unique
    private synchronized void bephax$openDeferredLogs() {
        Runnable open = this.bephax$openLogs;
        this.bephax$openLogs = null;
        if (open != null) {
            open.run();
        }
    }
}
