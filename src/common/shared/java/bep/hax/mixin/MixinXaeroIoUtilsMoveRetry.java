package bep.hax.mixin;

import bep.hax.Bep;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"xaero/lib/common/util/IOUtils"},
    remap = false
)
public abstract class MixinXaeroIoUtilsMoveRetry {
    private static final int MAX_ATTEMPTS = 300;
    private static final ThreadLocal<int[]> ATTEMPTS = ThreadLocal.withInitial(() -> new int[1]);

    public MixinXaeroIoUtilsMoveRetry() {
    }

    @Inject(
        method = {"safeMoveAndReplace(Ljava/nio/file/Path;Ljava/nio/file/Path;Z)V"},
        at = {@At("HEAD")},
        remap = false
    )
    private static void bep$resetAttempts(Path from, Path to, boolean backupFrom, CallbackInfo ci) {
        ATTEMPTS.get()[0] = 0;
    }

    @Inject(
        method = {"safeMoveAndReplace(Ljava/nio/file/Path;Ljava/nio/file/Path;Z)V"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/lang/Thread;sleep(J)V",
            remap = false
        )},
        cancellable = true,
        remap = false
    )
    private static void bep$boundRetries(Path from, Path to, boolean backupFrom, CallbackInfo ci) {
        if (++ATTEMPTS.get()[0] >= 300) {
            Bep.LOG.warn("Xaero could not move {} aside after {} attempts; skipping this save of {}", new Object[]{from, 300, to});
            ci.cancel();
        }
    }
}
