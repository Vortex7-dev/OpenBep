package bep.hax.mixin.meteor;

import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.InventoryAutomation;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.InventoryManager;
import bep.hax.util.TickPacer;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoEat;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {AutoEat.class},
    remap = false
)
public abstract class AutoEatMixin {
    @Shadow
    public boolean eating;
    @Shadow
    private int slot;
    @Shadow
    private int prevSlot;
    @Shadow
    @Final
    private Setting<Boolean> pauseBaritone;
    @Shadow
    @Final
    private List<Class<? extends Module>> wasAura;
    @Shadow
    private boolean wasBaritone;
    @Unique
    private boolean bephax$wasBaritone = false;
    @Unique
    private int bephax$stopIn = 0;
    @Unique
    private int bephax$stopTick = -1;

    public AutoEatMixin() {
    }

    @Shadow
    protected abstract void stopEating();

    @Inject(
        method = {"eat"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onEat(CallbackInfo ci) {
        ci.cancel();
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            if (bephax$isFacingContainer()) {
                if (this.eating) {
                    this.stopEating();
                }
            } else {
                if (this.slot >= 9 && this.slot < 36) {
                    if (MeteorClient.mc.player.containerMenu != MeteorClient.mc.player.inventoryMenu
                        || !MeteorClient.mc.player.containerMenu.getCarried().isEmpty()
                        || MeteorClient.mc.player.isUsingItem()
                        || InventoryAutomation.get().owned()) {
                        return;
                    }

                    DeepSwapManager deep = DeepSwapManager.getInstance();
                    if (deep.isReservedByOther(this, this.slot)) {
                        return;
                    }

                    int emptySlot = -1;
                    int i = 0;

                    while (true) {
                        if (i < 9) {
                            if (!MeteorClient.mc.player.getInventory().getItem(i).isEmpty()
                                || i == ChestSwapGlide.reservedPairSlot()
                                || deep.heldByOther(this, i)
                                || deep.isReservedByOther(this, i)) {
                                i++;
                                continue;
                            }

                            emptySlot = i;
                        }

                        if (emptySlot == -1 || !deep.reserveInventoryClick(false)) {
                            return;
                        }

                        ItemStack food = MeteorClient.mc.player.getInventory().getItem(this.slot).copy();
                        if (!InventoryManager.getInstance().click(MeteorClient.mc.player.inventoryMenu, this.slot, emptySlot, ContainerInput.SWAP)
                            || !ItemStack.matches(MeteorClient.mc.player.getInventory().getItem(emptySlot), food)) {
                            return;
                        }

                        this.slot = emptySlot;
                        break;
                    }
                }

                if (!this.isSlotValid()) {
                    this.stopEating();
                } else {
                    if (!this.eating && (Boolean)this.pauseBaritone.get() && PathManagers.get().isPathing() && !this.bephax$wasBaritone) {
                        this.bephax$wasBaritone = true;
                        PathManagers.get().pause();
                    }

                    InventoryManager invManager = InventoryManager.getInstance();
                    int serverSlot = invManager.getServerSlot();
                    if (serverSlot != this.slot && this.slot != 40) {
                        if (!invManager.setSlotForced(this.slot)) {
                            this.stopEating();
                            return;
                        }

                        if (((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot() != this.slot) {
                            ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).setSelectedSlot(this.slot);
                        }
                    } else if (this.slot != 40) {
                        this.bephax$changeSlot(this.slot);
                    }

                    invManager.setEating(true);
                    boolean shouldPressKey = MeteorClient.mc.gui.screen() == null;
                    if (shouldPressKey) {
                        MeteorClient.mc.options.keyUse.setDown(true);
                    }

                    if (!MeteorClient.mc.player.isUsingItem()) {
                        Utils.rightClick();
                    }

                    this.eating = true;
                }
            }
        }
    }

    @Inject(
        method = {"onTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onTickValidate(CallbackInfo ci) {
        if (MeteorClient.mc.player == null || MeteorClient.mc.level == null || !((Module)(Object)this).isActive()) {
            ci.cancel();
        } else if (ChestSwapGlide.ownsSwapPair()) {
            if (this.eating) {
                this.stopEating();
            }

            ci.cancel();
        } else if (bephax$isFacingContainer()) {
            if (this.eating) {
                this.stopEating();
            }

            ci.cancel();
        } else if (this.eating && !this.isSlotValid()) {
            this.stopEating();
        } else {
            if (this.eating) {
                boolean shouldPressKey = MeteorClient.mc.gui.screen() == null;
                if (MeteorClient.mc.options != null) {
                    if (shouldPressKey && !MeteorClient.mc.options.keyUse.isDown()) {
                        MeteorClient.mc.options.keyUse.setDown(true);
                    } else if (!shouldPressKey && MeteorClient.mc.options.keyUse.isDown()) {
                        MeteorClient.mc.options.keyUse.setDown(false);
                    }
                }
            }
        }
    }

    @Inject(
        method = {"stopEating"},
        at = {@At("HEAD")}
    )
    private void onStopEating(CallbackInfo ci) {
        InventoryManager.getInstance().setEating(false);
        this.bephax$changeSlot(this.prevSlot);
        if (MeteorClient.mc.options != null) {
            MeteorClient.mc.options.keyUse.setDown(false);
        }

        if ((Boolean)this.pauseBaritone.get() && this.bephax$wasBaritone) {
            this.bephax$wasBaritone = false;
            PathManagers.get().resume();
        }
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("HEAD")}
    )
    private void onDeactivateCleanup(CallbackInfo ci) {
        if (this.eating && this.bephax$stopIn <= 0) {
            InventoryManager.getInstance().setEating(false);
            if (MeteorClient.mc.options != null) {
                MeteorClient.mc.options.keyUse.setDown(false);
            }

            this.eating = false;
            this.bephax$stopIn = 2;
            this.bephax$stopTick = -1;
            MeteorClient.EVENT_BUS.subscribe(this);
        }
    }

    @Unique
    @EventHandler
    private void bephax$onDeferredStop(Pre event) {
        if (this.bephax$stopIn > 0) {
            if (TickPacer.clientTick() == this.bephax$stopTick) {
                return;
            }

            this.bephax$stopTick = TickPacer.clientTick();
        }

        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            if (this.bephax$stopIn != 0 && --this.bephax$stopIn <= 0) {
                MeteorClient.EVENT_BUS.unsubscribe(this);
                if (!this.eating) {
                    this.stopEating();
                }
            }
        } else {
            if (this.bephax$stopIn > 0) {
                MeteorClient.EVENT_BUS.unsubscribe(this);

                for (Class<? extends Module> k : this.wasAura) {
                    Modules.get().get(k).enable();
                }

                this.wasAura.clear();
                if (this.bephax$wasBaritone || this.wasBaritone) {
                    PathManagers.get().resume();
                }

                this.wasBaritone = false;
            }

            this.bephax$stopIn = 0;
            this.bephax$wasBaritone = false;
        }
    }

    @Unique
    private void bephax$changeSlot(int slot) {
        InvUtils.swap(slot, false);
        this.slot = slot;
    }

    @Unique
    private static boolean bephax$isFacingContainer() {
        if (MeteorClient.mc.level != null && MeteorClient.mc.hitResult != null) {
            if (MeteorClient.mc.hitResult.getType() != Type.BLOCK) {
                return false;
            } else {
                BlockHitResult blockHit = (BlockHitResult)MeteorClient.mc.hitResult;
                BlockState state = MeteorClient.mc.level.getBlockState(blockHit.getBlockPos());
                return state.getMenuProvider(MeteorClient.mc.level, blockHit.getBlockPos()) != null;
            }
        } else {
            return false;
        }
    }

    @Unique
    private boolean isSlotValid() {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            ItemStack stack;
            if (this.slot == 40) {
                stack = MeteorClient.mc.player.getOffhandItem();
            } else {
                if (this.slot < 0 || this.slot >= 9) {
                    return false;
                }

                stack = MeteorClient.mc.player.getInventory().getItem(this.slot);
            }

            return !stack.isEmpty() && stack.get(DataComponents.FOOD) != null;
        }
    }
}
