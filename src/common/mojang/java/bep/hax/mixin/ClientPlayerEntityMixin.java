package bep.hax.mixin;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.EntitySyncedDataAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.BepMine;
import bep.hax.modules.ControlFly;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.MountFly;
import bep.hax.modules.TridentFly;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.InventoryManager;
import bep.hax.util.NoSlowConfigHolder;
import bep.hax.util.PushOutOfBlocksEvent;
import bep.hax.util.RotationUtils;
import bep.hax.util.VanillaCrystalAttack;
import bep.hax.util.prox.ProxTransport;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {LocalPlayer.class},
    priority = 1001
)
public abstract class ClientPlayerEntityMixin extends AbstractClientPlayer implements VanillaCrystalAttack.LocalAttackState {
    @Unique
    private int bephax$lastItemUseTime = 0;

    private ClientPlayerEntityMixin(ClientLevel world, GameProfile profile) {
        super(world, profile);
    }

    @Override
    public int bephax$getAttackTicks() {
        return this.attackStrengthTicker;
    }

    @Override
    public void bephax$setAttackTicks(int ticks) {
        this.attackStrengthTicker = ticks;
    }

    @Inject(
        method = {"moveTowardsClosestSpace"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onPushOutOfBlocks(double x, double z, CallbackInfo ci) {
        PushOutOfBlocksEvent event = new PushOutOfBlocksEvent();
        MeteorClient.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"tick"},
        at = {@At("HEAD")}
    )
    private void onTickStart(CallbackInfo ci) {
        this.bephax$checkStartEating((LocalPlayer)(Object)this);
    }

    @Inject(
        method = {"drop(Z)Z"},
        at = {@At("HEAD")}
    )
    private void bephax$onDrop(boolean fullStack, CallbackInfoReturnable<Boolean> cir) {
        SwapManager.getInstance().onUserAction();
    }

    @Unique
    private void bephax$checkStartEating(LocalPlayer player) {
        if (player != null) {
            int currentUseTime = player.getTicksUsingItem();
            if (currentUseTime == 1 && this.bephax$lastItemUseTime == 0) {
                ItemStack activeStack = player.getUseItem();
                if (!activeStack.isEmpty() && activeStack.get(DataComponents.FOOD) != null) {
                    InventoryManager invManager = InventoryManager.getInstance();
                    int currentSlot = ((PlayerInventoryAccessor)player.getInventory()).getSelectedSlot();
                    if (invManager.getServerSlot() != currentSlot) {
                        invManager.setSlotForced(currentSlot);
                    }
                }
            }

            this.bephax$lastItemUseTime = currentUseTime;
        }
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("HEAD")}
    )
    private void bephax$elytraBounceBeforeSendPosition(CallbackInfo ci) {
        ElytraBounce.beforeSendPosition();
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("HEAD")}
    )
    private void bephax$flushProxTransport(CallbackInfo ci) {
        ProxTransport.getInstance().flush();
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("HEAD")}
    )
    private void bephax$controlFlyBeforeSendPosition(CallbackInfo ci) {
        ControlFly.beforeSendPosition();
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("TAIL")}
    )
    private void bephax$chestSwapAfterSendPosition(CallbackInfo ci) {
        ChestSwapGlide.afterSendPosition();
    }

    @ModifyExpressionValue(
        method = {"sendPosition"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getYRot()F"
        )}
    )
    private float bephax$modifyGetYaw(float original) {
        return RotationUtils.getInstance().getSentYaw();
    }

    @Inject(
        method = {"isSlowDueToUsingItem"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$allowSprintWhileUsing(CallbackInfoReturnable<Boolean> cir) {
        if (NoSlowConfigHolder.sprintWhileUsing()) {
            cir.setReturnValue(false);
        }
    }

    @ModifyExpressionValue(
        method = {"sendPosition"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getXRot()F"
        )}
    )
    private float bephax$modifyGetPitch(float original) {
        return RotationUtils.getInstance().getSentPitch();
    }

    @ModifyExpressionValue(
        method = {"sendPosition"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;lengthSquared(DDD)D"
        )}
    )
    private double bephax$forceMiningTickPacket(double original) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        return bepMine != null && bepMine.needsMiningTickPacket() ? Double.MAX_VALUE : original;
    }

    @Inject(
        method = {"onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V"},
        at = {@At("HEAD")}
    )
    private void bephax$holdGlideClear(EntityDataAccessor<?> accessor, CallbackInfo ci) {
        LocalPlayer player = (LocalPlayer)(Object)this;
        if (accessor == EntitySyncedDataAccessor.bephax$sharedFlags()) {
            if (!player.isFallFlying() && (ElytraBounce.onGlideClearApplied() || ChestSwapGlide.onGlideClearApplied())) {
                player.startFallFlying();
            }
        } else if (accessor == EntitySyncedDataAccessor.bephax$pose()
            && player.getPose() != Pose.FALL_FLYING
            && (ElytraBounce.holdsGlideClear() || ChestSwapGlide.holdsGlideClear())) {
            player.setPose(Pose.FALL_FLYING);
        }
    }

    @WrapOperation(
        method = {"aiStep"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;tryToStartFallFlying()Z"
        )}
    )
    private boolean bephax$vetoFallFlyingStart(LocalPlayer player, Operation<Boolean> original) {
        return ElytraBounce.vetoesFallFlyingStart() ? false : (Boolean)original.call(new Object[]{player});
    }

    @WrapOperation(
        method = {"aiStep"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;jumpableVehicle()Lnet/minecraft/world/entity/PlayerRideableJumping;"
        )}
    )
    private PlayerRideableJumping bephax$mountFlyNoRidingJump(LocalPlayer player, Operation<PlayerRideableJumping> original) {
        return MountFly.drivesMount() ? null : (PlayerRideableJumping)original.call(new Object[]{player});
    }

    @ModifyExpressionValue(
        method = {"tick"},
        at = {@At(
            value = "FIELD",
            target = "Lnet/minecraft/client/player/ClientInput;keyPresses:Lnet/minecraft/world/entity/player/Input;"
        )}
    )
    private Input bephax$rotateDeclaredInput(Input original) {
        return ElytraBounce.applyAutoWalkInput(
            TridentFly.applyTakeoffInput(RotationUtils.getInstance().rotateDeclaredInput(original))
        );
    }

    @ModifyExpressionValue(
        method = {"applyInput"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/ClientInput;getMoveVector()Lnet/minecraft/world/phys/Vec2;"
        )}
    )
    private Vec2 bephax$rotateMovementInput(Vec2 original) {
        return RotationUtils.getInstance().rotateMovementInput(original);
    }

    @WrapOperation(
        method = {"aiStep", "canStartSprinting", "shouldStopRunSprinting"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"
        )}
    )
    private boolean bephax$blockIllegalSprint(ClientInput clientInput, Operation<Boolean> original) {
        return RotationUtils.getInstance().isSprintBlocked() ? false : (Boolean)original.call(new Object[]{clientInput});
    }
}
