package bep.hax.mixin.meteor;

import bep.hax.accessor.IHighwayBuilder;
import bep.hax.config.BepSettings;
import bep.hax.modules.BepMine;
import bep.hax.util.HighwayBuilderConfigHolder;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.printer.AirPlaceExecutor;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.HighwayBuilder;
import meteordevelopment.meteorclient.systems.modules.world.HighwayBuilder.DoubleMineBlock;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"meteordevelopment/meteorclient/systems/modules/world/HighwayBuilder$State"},
    remap = false
)
public abstract class HighwayBuilderStateMixin {
    @Unique
    private static final int bephax$AIRPLACE_RETRY_TICKS = 10;
    @Unique
    private static final double bephax$REACH = 4.5;
    @Unique
    private static final int bephax$MAX_AIRPLACE_ATTEMPTS = 3;
    @Unique
    private static WeakReference<Object> bephax$player = new WeakReference<>(null);
    @Unique
    private static WeakReference<Object> bephax$level = new WeakReference<>(null);
    @Unique
    private static WeakReference<Object> bephax$connection = new WeakReference<>(null);
    @Unique
    private static WeakReference<Object> bephax$input = new WeakReference<>(null);
    @Unique
    private static final Map<BlockPos, int[]> bephax$pendingAirPlace = new LinkedHashMap<BlockPos, int[]>() {
        @Override
        protected boolean removeEldestEntry(Entry<BlockPos, int[]> eldest) {
            return this.size() > 64;
        }
    };

    public HighwayBuilderStateMixin() {
    }

    @Inject(
        method = {"doubleMine"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$doubleMineBothViaBepMine(HighwayBuilder b, ArrayDeque<BlockPos> blocks, CallbackInfo ci) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        if (bepMine != null && bepMine.canDelegateMining()) {
            ci.cancel();
            if (b.normalMining == null && !blocks.isEmpty()) {
                b.normalMining = new DoubleMineBlock(b, blocks.pop()).startDestroying();
            }

            if (b.packetMining == null && !blocks.isEmpty()) {
                b.packetMining = new DoubleMineBlock(b, blocks.pop()).startDestroying().packetMine();
            }
        }
    }

    @WrapWithCondition(
        method = {"mine"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;swap(IZ)Z"
        )}
    )
    private boolean bephax$skipToolSwapWhileDelegating(int slot, boolean swapBack, @Local(argsOnly = true) HighwayBuilder b) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        return bepMine != null && bepMine.canDelegateMining() ? b.normalMining == null && b.packetMining == null : true;
    }

    @WrapOperation(
        method = {"place"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/world/BlockUtils;place(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/InteractionHand;IZIZZZ)Z",
            remap = true
        )}
    )
    private boolean bephax$grimAirPlacePaving(
        BlockPos pos,
        InteractionHand hand,
        int slot,
        boolean rotate,
        int priority,
        boolean swing,
        boolean checkEntities,
        boolean swapBack,
        Operation<Boolean> original,
        @Local(argsOnly = true) HighwayBuilder b
    ) {
        Object input = MeteorClient.mc.player == null ? null : MeteorClient.mc.player.input;
        if (bephax$player.get() != MeteorClient.mc.player
            || bephax$level.get() != MeteorClient.mc.level
            || bephax$connection.get() != MeteorClient.mc.getConnection()
            || bephax$input.get() != input) {
            bephax$pendingAirPlace.clear();
            bephax$player = new WeakReference<>(MeteorClient.mc.player);
            bephax$level = new WeakReference<>(MeteorClient.mc.level);
            bephax$connection = new WeakReference<>(MeteorClient.mc.getConnection());
            bephax$input = new WeakReference<>(input);
        }

        if (MeteorClient.mc.player != null
            && MeteorClient.mc.level != null
            && HighwayBuilderConfigHolder.grimAirPlaceEnabled()
            && BepSettings.allowAirPlace()
            && b instanceof IHighwayBuilder ihb
            && ihb.bephax$isPavingPlace()) {
            BlockPos placePos = pos.immutable();
            if (!MeteorClient.mc.level.getBlockState(placePos).canBeReplaced()) {
                bephax$pendingAirPlace.remove(placePos);
                return false;
            } else {
                ihb.bephax$stallPlacement(1);
                int now = TickPacer.clientTick();
                int[] entry = bephax$pendingAirPlace.get(placePos);
                int attempts = entry == null ? 0 : entry[1];
                if (attempts >= 3) {
                    return (Boolean)original.call(new Object[]{pos, hand, slot, rotate, priority, swing, checkEntities, swapBack});
                } else if (entry != null && now - entry[0] < 10) {
                    return false;
                } else {
                    BlockHitResult hit = PlacementUtils.getAirPlaceHit(placePos, 4.5);
                    if (hit == null) {
                        return (Boolean)original.call(new Object[]{pos, hand, slot, rotate, priority, swing, checkEntities, swapBack});
                    } else {
                        if (rotate) {
                            float[] rotations = RotationUtils.getRotationsTo(MeteorClient.mc.player.getEyePosition(), hit.getLocation());
                            RotationUtils.getInstance().setRotationSilent(rotations[0], rotations[1], BepSettings.aimTurnSpeed());
                            if (!RotationUtils.getInstance().isAligned()) {
                                return false;
                            }
                        }

                        if (slot >= 0 && slot <= 8 && InvUtils.swap(slot, false)) {
                            BlockState predicted = MeteorClient.mc.player.getInventory().getItem(slot).getItem() instanceof BlockItem item
                                ? item.getBlock().defaultBlockState()
                                : null;
                            if (!AirPlaceExecutor.airPlace(hit, predicted)) {
                                return false;
                            } else {
                                bephax$pendingAirPlace.put(placePos, new int[]{now, attempts + 1});
                                return false;
                            }
                        } else {
                            return false;
                        }
                    }
                }
            }
        } else {
            return (Boolean)original.call(new Object[]{pos, hand, slot, rotate, priority, swing, checkEntities, swapBack});
        }
    }
}
