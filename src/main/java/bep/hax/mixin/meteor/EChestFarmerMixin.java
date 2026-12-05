package bep.hax.mixin.meteor;

import bep.hax.managers.DeepSwapManager;
import bep.hax.modules.BepMine;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.EChestFarmer;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {EChestFarmer.class},
    remap = false
)
public abstract class EChestFarmerMixin {
    @Shadow
    private BlockPos target;
    @Unique
    private static boolean bephax$warnedNoBepMine = false;
    @Unique
    private static final int BEPHAX$RESTORE_TICKS = 40;
    @Unique
    private static final int BEPHAX$REACH_WAIT_TICKS = 20;
    @Unique
    private int bephax$reachWaitTicks;

    public EChestFarmerMixin() {
    }

    @Unique
    private static BepMine bephax$delegate() {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        return bepMine != null && bepMine.canDelegateMining() ? bepMine : null;
    }

    @WrapOperation(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;swap(IZ)Z"
        )}
    )
    private boolean bephax$leaveSwapToBepMine(int slot, boolean swapBack, Operation<Boolean> original) {
        BepMine bepMine = bephax$delegate();
        if (bepMine == null) {
            return (Boolean)original.call(new Object[]{slot, swapBack});
        } else {
            bepMine.setNoSilkTouchBlock(Blocks.ENDER_CHEST);
            return true;
        }
    }

    @WrapOperation(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/world/BlockUtils;breakBlock(Lnet/minecraft/core/BlockPos;Z)Z"
        )}
    )
    private boolean bephax$breakWithBepMine(BlockPos pos, boolean swing, Operation<Boolean> original) {
        BepMine bepMine = bephax$delegate();
        if (bepMine == null) {
            if (!bephax$warnedNoBepMine) {
                bephax$warnedNoBepMine = true;
                ((EChestFarmer)(Object)this)
                    .warning(
                        "EChest Farmer breaks through BepMine - enable BepMine in Packet mode with instant on for instant re-breaks. Falling back to Meteor's breaker for now.",
                        new Object[0]
                    );
            }

            return (Boolean)original.call(new Object[]{pos, swing});
        } else {
            bepMine.setFarmTarget(pos);
            bepMine.mineBlock(this, pos, BlockUtils.getDirection(pos));
            return true;
        }
    }

    @ModifyExpressionValue(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;findInHotbar([Lnet/minecraft/world/item/Item;)Lmeteordevelopment/meteorclient/utils/player/FindItemResult;"
        )}
    )
    private FindItemResult bephax$reachForEChest(FindItemResult original) {
        DeepSwapManager deep = DeepSwapManager.getInstance();
        if (original.found()) {
            this.bephax$reachWaitTicks = 0;
            if (original.slot() == deep.stagedSlot(this)) {
                deep.scheduleRestore(this, 40);
            }

            return original;
        } else {
            int slot = deep.reach(this, stack -> stack.is(Items.ENDER_CHEST), 10, 40, true);
            return slot == -1 ? original : new FindItemResult(slot, MeteorClient.mc.player.getInventory().getItem(slot).getCount());
        }
    }

    @Inject(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/world/EChestFarmer;error(Ljava/lang/String;[Ljava/lang/Object;)V",
            ordinal = 1
        )},
        cancellable = true
    )
    private void bephax$waitForEChestReach(CallbackInfo ci) {
        DeepSwapManager deep = DeepSwapManager.getInstance();
        if (this.bephax$reachWaitTicks++ < 20 && deep.canReach(this, stack -> stack.is(Items.ENDER_CHEST))) {
            ci.cancel();
        }
    }

    @WrapOperation(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/world/BlockUtils;place(Lnet/minecraft/core/BlockPos;Lmeteordevelopment/meteorclient/utils/player/FindItemResult;ZIZ)Z"
        )}
    )
    private boolean bephax$noteReplacement(
        BlockPos pos, FindItemResult item, boolean rotate, int priority, boolean checkEntities, Operation<Boolean> original
    ) {
        boolean placed = (Boolean)original.call(new Object[]{pos, item, rotate, priority, checkEntities});
        BepMine bepMine = bephax$delegate();
        if (placed && bepMine != null) {
            bepMine.notePlaced(pos);
        }

        return placed;
    }

    @ModifyExpressionValue(
        method = {"onRender"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/world/PacketMine;isMiningBlock(Lnet/minecraft/util/math/BlockPos;)Z"
        )}
    )
    private boolean bephax$alsoHideForBepMine(boolean original) {
        BepMine bepMine = bephax$delegate();
        return original || bepMine != null && this.target != null && bepMine.isMiningBlock(this.target);
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("HEAD")}
    )
    private void bephax$releaseDelegation(CallbackInfo ci) {
        this.bephax$reachWaitTicks = 0;
        DeepSwapManager.getInstance().restoreNow(this);
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        if (bepMine != null) {
            bepMine.cancelMining(this);
            bepMine.setFarmTarget(null);
            bepMine.setNoSilkTouchBlock(null);
        }
    }
}
