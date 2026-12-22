package bep.hax.mixin;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.EntitySyncedDataAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.BepMine;
import bep.hax.modules.ControlFly;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.GrimGhostJump;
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
import net.minecraft.util.PlayerInput;
import net.minecraft.entity.JumpingMount;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec2f;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.EntityPose;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {ClientPlayerEntity.class},
    priority = 1001
)
public abstract class ClientPlayerEntityMixin extends AbstractClientPlayerEntity implements VanillaCrystalAttack.LocalAttackState {
    private int bephax$attackTicks;
    @Unique
    private int bephax$lastItemUseTime = 0;

    private ClientPlayerEntityMixin(ClientWorld world, GameProfile profile) {
        super(world, profile);
    }

    @Override
    public int bephax$getAttackTicks() {
        return this.bephax$attackTicks;
    }

    @Override
    public void bephax$setAttackTicks(int ticks) {
        this.bephax$attackTicks = ticks;
    }

    @Inject(
        method = {"pushOutOfBlocks"},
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
        this.bephax$checkStartEating((ClientPlayerEntity)(Object)this);
    }

    @Inject(
        method = {"dropSelectedItem"},
        at = {@At("HEAD")}
    )
    private void bephax$onDrop(boolean fullStack, CallbackInfoReturnable<Boolean> cir) {
        SwapManager.getInstance().onUserAction();
    }

    @Unique
    private void bephax$checkStartEating(ClientPlayerEntity player) {
        if (player != null) {
            int currentUseTime = player.getItemUseTime();
            if (currentUseTime == 1 && this.bephax$lastItemUseTime == 0) {
                ItemStack activeStack = player.getActiveItem();
                if (!activeStack.isEmpty() && activeStack.get(DataComponentTypes.FOOD) != null) {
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
        method = {"sendMovementPackets"},
        at = {@At("HEAD")}
    )
    private void bephax$elytraBounceBeforeSendPosition(CallbackInfo ci) {
        ElytraBounce.beforeSendPosition();
    }

    @Inject(
        method = {"sendMovementPackets"},
        at = {@At("HEAD")}
    )
    private void bephax$flushProxTransport(CallbackInfo ci) {
        ProxTransport.getInstance().flush();
    }

    @Inject(
        method = {"sendMovementPackets"},
        at = {@At("HEAD")}
    )
    private void bephax$controlFlyBeforeSendPosition(CallbackInfo ci) {
        ControlFly.beforeSendPosition();
    }

    @Inject(
        method = {"sendMovementPackets"},
        at = {@At("TAIL")}
    )
    private void bephax$chestSwapAfterSendPosition(CallbackInfo ci) {
        ChestSwapGlide.afterSendPosition();
    }

    @ModifyExpressionValue(
        method = {"sendMovementPackets"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;getYaw()F"
        )}
    )
    private float bephax$modifyGetYaw(float original) {
        RotationUtils rotations = RotationUtils.getInstance();
        return rotations.isRotating() || rotations.isWireFresh() ? rotations.getSentYaw() : original;
    }

    // 1.21.8 has no PlayerEntity.isBlockedFromSprinting(): the item-use gate sits in
    // canStartSprinting() as a plain isUsingItem() call, and shouldStopSprinting() has none,
    // so lifting it there is all it takes for sprinting to survive using an item.
    @ModifyExpressionValue(
        method = {"canStartSprinting"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;isUsingItem()Z"
        )}
    )
    private boolean bephax$allowSprintWhileUsing(boolean original) {
        return NoSlowConfigHolder.sprintWhileUsing() ? false : original;
    }

    @ModifyExpressionValue(
        method = {"sendMovementPackets"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;getPitch()F"
        )}
    )
    private float bephax$modifyGetPitch(float original) {
        RotationUtils rotations = RotationUtils.getInstance();
        return rotations.isRotating() ? rotations.getSentPitch() : original;
    }

    @ModifyExpressionValue(
        method = {"sendMovementPackets"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/math/MathHelper;squaredMagnitude(DDD)D"
        )}
    )
    private double bephax$forceMiningTickPacket(double original) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        return bepMine != null && bepMine.needsMiningTickPacket() ? Double.MAX_VALUE : original;
    }

    @Inject(
        method = {"onTrackedDataSet"},
        at = {@At("HEAD")}
    )
    private void bephax$holdGlideClear(TrackedData<?> accessor, CallbackInfo ci) {
        ClientPlayerEntity player = (ClientPlayerEntity)(Object)this;
        if (accessor == EntitySyncedDataAccessor.bephax$sharedFlags()) {
            if (!player.isGliding() && (ElytraBounce.onGlideClearApplied() || ChestSwapGlide.onGlideClearApplied())) {
                player.startGliding();
            }
        } else if (accessor == EntitySyncedDataAccessor.bephax$pose()
            && player.getPose() != EntityPose.GLIDING
            && (ElytraBounce.holdsGlideClear() || ChestSwapGlide.holdsGlideClear())) {
            player.setPose(EntityPose.GLIDING);
        }
    }

    @WrapOperation(
        method = {"tickMovement"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;checkGliding()Z"
        )}
    )
    private boolean bephax$vetoFallFlyingStart(ClientPlayerEntity player, Operation<Boolean> original) {
        return ElytraBounce.vetoesFallFlyingStart() ? false : (Boolean)original.call(new Object[]{player});
    }

    @WrapOperation(
        method = {"tickMovement"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;getJumpingMount()Lnet/minecraft/entity/JumpingMount;"
        )}
    )
    private JumpingMount bephax$mountFlyNoRidingJump(ClientPlayerEntity player, Operation<JumpingMount> original) {
        return MountFly.drivesMount() ? null : (JumpingMount)original.call(new Object[]{player});
    }

    @ModifyExpressionValue(
        method = {"tick"},
        at = {@At(
            value = "FIELD",
            target = "Lnet/minecraft/client/input/Input;playerInput:Lnet/minecraft/util/PlayerInput;"
        )}
    )
    private PlayerInput bephax$rotateDeclaredInput(PlayerInput original) {
        return ElytraBounce.applyAutoWalkInput(
            TridentFly.applyTakeoffInput(GrimGhostJump.applyJumpInput(RotationUtils.getInstance().rotateDeclaredInput(original)))
        );
    }

    @ModifyExpressionValue(
        method = {"tickMovementInput"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/input/Input;getMovementInput()Lnet/minecraft/util/math/Vec2f;"
        )}
    )
    private Vec2f bephax$rotateMovementInput(Vec2f original) {
        return RotationUtils.getInstance().rotateMovementInput(original);
    }

    @WrapOperation(
        method = {"tickMovement", "canStartSprinting", "shouldStopSprinting"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/input/Input;hasForwardMovement()Z"
        )}
    )
    private boolean bephax$blockIllegalSprint(Input clientInput, Operation<Boolean> original) {
        return RotationUtils.getInstance().isSprintBlocked() ? false : (Boolean)original.call(new Object[]{clientInput});
    }
}
