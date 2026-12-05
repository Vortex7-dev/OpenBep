package bep.hax.mixin.meteor;

import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.meteor.accessor.SettingAccessor;
import bep.hax.util.AutoArmorBepMode;
import bep.hax.util.ChestSwapGlide;
import java.util.Set;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.AutoArmor;
import meteordevelopment.meteorclient.systems.modules.combat.AutoArmor.Protection;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.registry.RegistryKey;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot.Type;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {AutoArmor.class},
    remap = false
)
public abstract class AutoArmorMixin extends Module {
    @Shadow
    @Final
    private SettingGroup sgGeneral;
    @Shadow
    @Final
    private Setting<Protection> preferredProtection;
    @Shadow
    @Final
    private Setting<Integer> delay;
    @Shadow
    @Final
    private Setting<Set<RegistryKey<Enchantment>>> avoidedEnchantments;
    @Shadow
    @Final
    private Setting<Boolean> blastLeggings;
    @Shadow
    @Final
    private Setting<Boolean> antiBreak;
    @Shadow
    @Final
    private Setting<Boolean> ignoreElytra;
    @Unique
    private Setting<AutoArmorBepMode> bephax$mode;
    @Unique
    private Setting<Double> bephax$durabilityThreshold;
    @Unique
    private Setting<Integer> bephax$swapCooldown;
    @Unique
    private int bephax$cooldownTicks = 0;
    @Unique
    private int bephax$lastSwappedSlot = -1;

    public AutoArmorMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$addModeSettings(CallbackInfo ci) {
        this.bephax$mode = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("mode"))
                            .description("Normal: default AutoArmor. Mending: swap armor/elytra when durability threshold is reached to repair with mending."))
                        .defaultValue(AutoArmorBepMode.Normal))
                    .build()
            );
        this.bephax$durabilityThreshold = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("durability-threshold"))
                            .description("Durability percentage at which to swap to a lower durability piece for mending."))
                        .defaultValue(100.0)
                        .min(50.0)
                        .max(100.0)
                        .sliderRange(50.0, 100.0)
                        .visible(() -> this.bephax$mode.get() == AutoArmorBepMode.Mending))
                    .build()
            );
        this.bephax$swapCooldown = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("swap-cooldown"))
                                .description("Ticks to wait between armor swaps."))
                            .defaultValue(10))
                        .min(1)
                        .max(40)
                        .sliderRange(1, 20)
                        .visible(() -> this.bephax$mode.get() == AutoArmorBepMode.Mending))
                    .build()
            );
        ((SettingAccessor)this.preferredProtection).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
        ((SettingAccessor)this.delay).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
        ((SettingAccessor)this.avoidedEnchantments).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
        ((SettingAccessor)this.blastLeggings).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
        ((SettingAccessor)this.antiBreak).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
        ((SettingAccessor)this.ignoreElytra).setVisible(() -> this.bephax$mode.get() == AutoArmorBepMode.Normal);
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("TAIL")}
    )
    private void bephax$onActivate(CallbackInfo ci) {
        this.bephax$cooldownTicks = 0;
        this.bephax$lastSwappedSlot = -1;
    }

    @Inject(
        method = {"onPreTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$onTick(CallbackInfo ci) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.bephax$mode != null && this.bephax$mode.get() == AutoArmorBepMode.Mending) {
                ci.cancel();
                if (this.bephax$cooldownTicks > 0) {
                    this.bephax$cooldownTicks--;
                } else if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler) {
                    EquipmentSlot[] armorSlots = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

                    for (EquipmentSlot slot : armorSlots) {
                        if (slot != EquipmentSlot.CHEST || !ChestSwapGlide.ownsChestSlot()) {
                            ItemStack equipped = this.mc.player.getEquippedStack(slot);
                            if (equipped.isEmpty()) {
                                int bestSlot = this.bephax$findLowestDurabilitySlot(slot);
                                if (bestSlot != -1) {
                                    this.bephax$swapArmorPiece(bestSlot, slot);
                                    return;
                                }
                            } else if (Utils.hasEnchantment(equipped, Enchantments.MENDING)) {
                                double durabilityPercent = this.bephax$getDurabilityPercent(equipped);
                                if (durabilityPercent >= (Double)this.bephax$durabilityThreshold.get()) {
                                    int bestSlot = this.bephax$findLowestDurabilitySlot(slot);
                                    if (bestSlot != -1) {
                                        ItemStack candidate = this.mc.player.getInventory().getStack(bestSlot);
                                        double candidateDurability = this.bephax$getDurabilityPercent(candidate);
                                        if (candidateDurability < durabilityPercent) {
                                            this.bephax$swapArmorPiece(bestSlot, slot);
                                            return;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Unique
    private double bephax$getDurabilityPercent(ItemStack stack) {
        if (!stack.isEmpty() && stack.isDamageable()) {
            int maxDamage = stack.getMaxDamage();
            if (maxDamage == 0) {
                return 100.0;
            } else {
                int currentDamage = stack.getDamage();
                return (double)(maxDamage - currentDamage) / maxDamage * 100.0;
            }
        } else {
            return 100.0;
        }
    }

    @Unique
    private int bephax$findLowestDurabilitySlot(EquipmentSlot targetSlot) {
        if (this.mc.player == null) {
            return -1;
        } else {
            int bestSlot = -1;
            double lowestDurability = 100.0;
            int targetSlotId = targetSlot.getEntitySlotId();
            int pair = ChestSwapGlide.reservedPairSlot();

            for (int i = 0; i < 36; i++) {
                ItemStack stack = this.mc.player.getInventory().getStack(i);
                if (!stack.isEmpty() && i != pair) {
                    int itemSlotId = this.bephax$getItemSlotId(stack);
                    if (itemSlotId == targetSlotId && Utils.hasEnchantment(stack, Enchantments.MENDING) && stack.getDamage() != 0) {
                        double durability = this.bephax$getDurabilityPercent(stack);
                        if (durability < lowestDurability) {
                            lowestDurability = durability;
                            bestSlot = i;
                        }
                    }
                }
            }

            return bestSlot;
        }
    }

    @Unique
    private int bephax$getItemSlotId(ItemStack stack) {
        if (stack.contains(DataComponentTypes.GLIDER)) {
            return 2;
        } else {
            if (stack.contains(DataComponentTypes.EQUIPPABLE)) {
                EquipmentSlot slot = ((EquippableComponent)stack.get(DataComponentTypes.EQUIPPABLE)).slot();
                if (slot.getType() == Type.HUMANOID_ARMOR) {
                    return slot.getEntitySlotId();
                }
            }

            return -1;
        }
    }

    @Unique
    private void bephax$swapArmorPiece(int inventorySlot, EquipmentSlot armorSlot) {
        int armorIndex = switch (armorSlot) {
            case FEET -> 0;
            case LEGS -> 1;
            case CHEST -> 2;
            case HEAD -> 3;
            default -> -1;
        };
        if (armorIndex != -1) {
            if (inventorySlot == this.bephax$lastSwappedSlot) {
                this.bephax$cooldownTicks = Math.max((Integer)this.bephax$swapCooldown.get() * 2, 40);
                this.bephax$lastSwappedSlot = -1;
            } else if (DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                InvUtils.move().from(inventorySlot).toArmor(armorIndex);
                this.bephax$lastSwappedSlot = inventorySlot;
                this.bephax$cooldownTicks = (Integer)this.bephax$swapCooldown.get();
            }
        }
    }
}
