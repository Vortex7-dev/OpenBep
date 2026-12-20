package bep.hax.mixin.meteor;

import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.Lang;
import bep.hax.util.MsgUtil;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.AutoTotem;
import meteordevelopment.meteorclient.systems.modules.combat.Offhand;
import meteordevelopment.meteorclient.systems.modules.player.AutoMend;
import meteordevelopment.meteorclient.systems.modules.player.EXPThrower;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.enchantment.Enchantments;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import meteordevelopment.meteorclient.settings.IntSetting;

@Mixin(
    value = {AutoMend.class},
    remap = false
)
public abstract class AutoMendMixin extends Module {
    @Shadow
    private boolean didMove;
    @Shadow
    @Final
    private SettingGroup sgGeneral;
    @Shadow
    @Final
    private Setting<Boolean> autoDisable;
    @Unique
    private boolean notified = false;
    @Unique
    private boolean didWearMending = false;
    @Unique
    @Nullable
    private Setting<Boolean> auto = null;
    @Unique
    @Nullable
    private Setting<Boolean> wearMendElytras = null;
    @Unique
    @Nullable
    private Setting<Boolean> mendElytrasOnly = null;
    @Unique
    @Nullable
    private Setting<Boolean> ignoreOffhand = null;
    @Unique
    @Nullable
    private Setting<Boolean> disableOffhandModules = null;
    @Unique
    @Nullable
    private Setting<Integer> repairThreshold = null;
    @Unique
    private boolean wasAutoTotemActive = false;
    @Unique
    private boolean wasOffhandActive = false;
    @Unique
    private int timer = 0;

    public AutoMendMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Shadow
    protected abstract int getEmptySlot();

    @Unique
    private boolean needsRepair(ItemStack stack) {
        if (stack.getDamage() <= 0) {
            return false;
        } else if (this.repairThreshold != null && (Integer)this.repairThreshold.get() > 0) {
            double damagePercent = (double)stack.getDamage() / stack.getMaxDamage() * 100.0;
            return damagePercent > ((Integer)this.repairThreshold.get()).intValue();
        } else {
            return true;
        }
    }

    @Unique
    private boolean bephax$mayMoveGlider() {
        return DeepSwapManager.getInstance().reserveInventoryClick(false);
    }

    @Unique
    private void replaceElytra() {
        if (this.mc.player != null) {
            int pair = ChestSwapGlide.reservedPairSlot();

            for (int n = 0; n < ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain().size(); n++) {
                ItemStack stack = this.mc.player.getInventory().getStack(n);
                if (stack.getItem() == Items.ELYTRA && n != pair && Utils.hasEnchantment(stack, Enchantments.MENDING) && this.needsRepair(stack)) {
                    if (!this.bephax$mayMoveGlider()) {
                        return;
                    }

                    InvUtils.move().from(n).toArmor(2);
                    this.didWearMending = true;
                    return;
                }
            }

            if (!this.notified) {
                if (this.mendElytrasOnly != null
                    && (Boolean)this.mendElytrasOnly.get()
                    && this.ignoreOffhand != null
                    && (Boolean)this.ignoreOffhand.get()
                    && (Boolean)this.autoDisable.get()
                    && this.getDamagedElytraSlot(-1) == -1) {
                    this.toggle();
                    this.sendToggledMsg();
                    if (this.didWearMending) {
                        MsgUtil.sendModuleMsg(Lang.tr("Repaired all elytras, disabling\u00a7a..\u00a7e!"), this.name);
                    } else {
                        MsgUtil.sendModuleMsg(Lang.tr("No repairable elytras left in inventory, disabling\u00a73..\u00a75!"), this.name);
                    }
                }

                this.notified = true;
            }
        }
    }

    @Unique
    private int getDamagedElytraSlot(int skip) {
        if (this.mc.player == null) {
            return -1;
        } else {
            for (int n = 0; n < ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain().size(); n++) {
                ItemStack stack = this.mc.player.getInventory().getStack(n);
                if (stack.getItem() == Items.ELYTRA && n != skip && Utils.hasEnchantment(stack, Enchantments.MENDING) && this.needsRepair(stack)) {
                    return n;
                }
            }

            return -1;
        }
    }

    @Inject(
        method = {"<init>"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/systems/modules/player/AutoMend;autoDisable:Lmeteordevelopment/meteorclient/settings/Setting;"
        )}
    )
    private void addElytraMendSettings(CallbackInfo ci) {
        this.wearMendElytras = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("wear-mend-elytras"))
                            .description("Wear damaged mending elytras to mend them more efficiently."))
                        .defaultValue(false))
                    .build()
            );
        this.mendElytrasOnly = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("mend-elytras-only")).description("Only mend elytras, ignore other items."))
                        .defaultValue(false))
                    .build()
            );
        this.auto = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("auto-use-xp")).description("Uses ExpThrower to automatically throw bottles for you."))
                        .defaultValue(false))
                    .build()
            );
        this.ignoreOffhand = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("ignore-offhand")).description("Do not swap items into offhand for mending."))
                            .defaultValue(false))
                        .visible(() -> this.mendElytrasOnly != null && (Boolean)this.mendElytrasOnly.get()))
                    .build()
            );
        this.disableOffhandModules = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("disable-offhand-modules"))
                            .description("Temporarily disables AutoTotem and Offhand while mending, re-enables them when done."))
                        .defaultValue(false))
                    .build()
            );
        this.repairThreshold = this.sgGeneral
            .add(
                ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("repair-threshold"))
                            .description("Stop mending when remaining damage is at or below this percentage. Increase on laggy servers to waste less XP."))
                        .defaultValue(0))
                    .range(0, 50)
                    .sliderRange(0, 50)
                    .build()
            );
    }

    @Inject(
        method = {"onTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void hijackOnTick(CallbackInfo ci) {
        if (this.mc.player != null && this.mc.world != null) {
            if (ChestSwapGlide.ownsChestSlot()) {
                ci.cancel();
            } else {
                if (this.wearMendElytras != null && (Boolean)this.wearMendElytras.get()) {
                    ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
                    if (chest.isEmpty()
                        || chest.getItem() != Items.ELYTRA
                        || !Utils.hasEnchantment(chest, Enchantments.MENDING)
                        || !this.needsRepair(chest)) {
                        if (this.auto != null && (Boolean)this.auto.get() && Modules.get().isActive(EXPThrower.class)) {
                            ((EXPThrower)Modules.get().get(EXPThrower.class)).toggle();
                        }

                        this.replaceElytra();
                    }

                    if (this.auto != null && (Boolean)this.auto.get() && !Modules.get().isActive(EXPThrower.class)) {
                        this.timer++;
                        if (this.timer >= 20) {
                            this.timer = 0;
                            ((EXPThrower)Modules.get().get(EXPThrower.class)).toggle();
                        }
                    }
                }

                boolean elytrasOnly = this.mendElytrasOnly != null && (Boolean)this.mendElytrasOnly.get();
                if (elytrasOnly && this.ignoreOffhand != null && (Boolean)this.ignoreOffhand.get()) {
                    ci.cancel();
                } else if (elytrasOnly) {
                    ci.cancel();
                    ItemStack offhand = this.mc.player.getOffHandStack();
                    if (offhand.isEmpty() || !Utils.hasEnchantment(offhand, Enchantments.MENDING) || !this.needsRepair(offhand)) {
                        if (this.getDamagedElytraSlot(-1) == -1) {
                            if ((Boolean)this.autoDisable.get()) {
                                if (this.didMove) {
                                    int emptySlot = this.getEmptySlot();
                                    if (emptySlot != -1 && !this.bephax$mayMoveGlider()) {
                                        return;
                                    }

                                    MsgUtil.sendModuleMsg(Lang.tr("Repaired all elytras, disabling\u00a7a..\u00a7e!"), this.name);
                                    if (emptySlot != -1) {
                                        InvUtils.move().fromOffhand().to(emptySlot);
                                    }
                                } else {
                                    MsgUtil.sendModuleMsg(Lang.tr("No repairable elytras left in inventory, disabling\u00a73..\u00a75!"), this.name);
                                }

                                this.toggle();
                                this.sendToggledMsg();
                            }
                        } else {
                            int slot = this.getDamagedElytraSlot(ChestSwapGlide.reservedPairSlot());
                            if (slot != -1 && this.bephax$mayMoveGlider()) {
                                InvUtils.move().from(slot).toOffhand();
                                this.didMove = true;
                            }
                        }
                    }
                }
            }
        }
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("TAIL")}
    )
    private void resetNotified(CallbackInfo ci) {
        this.notified = false;
        this.didWearMending = false;
        if (this.disableOffhandModules != null && (Boolean)this.disableOffhandModules.get()) {
            AutoTotem autoTotem = (AutoTotem)Modules.get().get(AutoTotem.class);
            Offhand offhand = (Offhand)Modules.get().get(Offhand.class);
            this.wasAutoTotemActive = autoTotem.isActive();
            this.wasOffhandActive = offhand.isActive();
            if (this.wasAutoTotemActive) {
                autoTotem.toggle();
            }

            if (this.wasOffhandActive) {
                offhand.toggle();
            }
        }
    }

    public void onDeactivate() {
        if (this.wasAutoTotemActive) {
            AutoTotem totem = (AutoTotem)Modules.get().get(AutoTotem.class);
            // 1.21.8 Meteor has no enable(): toggle only when it is off.
            if (totem != null && !totem.isActive()) {
                totem.toggle();
            }
        }

        if (this.wasOffhandActive) {
            Offhand offhand = (Offhand)Modules.get().get(Offhand.class);
            // 1.21.8 Meteor has no enable(): toggle only when it is off.
            if (offhand != null && !offhand.isActive()) {
                offhand.toggle();
            }
        }

        this.wasAutoTotemActive = false;
        this.wasOffhandActive = false;
    }
}
