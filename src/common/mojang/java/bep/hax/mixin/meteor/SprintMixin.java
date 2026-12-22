package bep.hax.mixin.meteor;

import bep.hax.managers.SwapManager;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.SprintAnimationReset;
import bep.hax.util.VanillaCrystalAttack;
import bep.hax.util.ViaProtocolUtil;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.movement.Sprint;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {Sprint.class},
    remap = false
)
public abstract class SprintMixin extends Module {
    @Shadow
    @Final
    private Setting<Boolean> keepSprint;
    @Unique
    private Setting<Boolean> bephax$cooldownReset;
    @Unique
    private Setting<Boolean> bephax$slowWhenBlocked;
    @Unique
    private Setting<Boolean> bephax$animationReset;
    @Unique
    private Setting<Boolean> bephax$newGrimSlow;
    @Unique
    private boolean bephax$bypassed;

    public SprintMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        SettingGroup sg = this.settings.createGroup("Grim");
        this.bephax$cooldownReset = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("grim-cooldown-reset"))
                            .description(
                                "Bounce the server-held hotbar slot through another item and back before each attack, so Grim does not require the post-hit slowdown. Only while sprinting."
                            ))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.keepSprint.get() && !(Boolean)this.bephax$animationReset.get()))
                .build()
        );
        this.bephax$slowWhenBlocked = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("slow-when-blocked"))
                            .description(
                                "When the reset cannot be sent safely, take the vanilla sprint reset for that hit instead of desyncing from Grim's prediction."
                            ))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.keepSprint.get() && ((Boolean)this.bephax$cooldownReset.get() || (Boolean)this.bephax$animationReset.get())))
                .build()
        );
        this.bephax$animationReset = sg.add(
            ((Builder)((Builder)((Builder)((Builder)((Builder)new Builder().name("grim-animation-reset"))
                                .description(
                                    "EXPERIMENTAL, reduced damage: replaces the slot bounce with an extra pre-attack hand animation. Resets the real attack charge, costing damage and knockback."
                                ))
                            .defaultValue(false))
                        .visible(this.keepSprint::get))
                    .onChanged(value -> SprintAnimationReset.invalidate()))
                .build()
        );
        this.bephax$newGrimSlow = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("new-grim-slow"))
                            .description(
                                "New anticheat: keep the vanilla post-hit sprint slowdown Grim expects instead of lifting it with the slot reset."
                            ))
                        .defaultValue(false))
                    .visible(this.keepSprint::get))
                .build()
        );
        Setting<Boolean> diagnostics = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("grim-animation-reset-debug"))
                            .description(
                                "Log the animation-reset phases and packet types, also with the experiment off. Rate limited, re-toggle to rearm; no player IDs, names or positions."
                            ))
                        .defaultValue(false))
                    .onChanged(value -> SprintAnimationReset.invalidate()))
                .build()
        );
        SprintAnimationReset.configure(this, this.keepSprint, this.bephax$animationReset, diagnostics);
    }

    @Unique
    @EventHandler(
        priority = 200
    )
    private void bephax$onPacketSend(Send event) {
        if (!event.isCancelled() && event.packet instanceof ServerboundInteractPacket packet) {
            InventoryManager.IPlayerInteractEntityC2SPacket accessor = (InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet;
            if (accessor.isAttackPacket()) {
                if (!VanillaCrystalAttack.isActive() && !this.bephax$animationResetEnabled()) {
                    this.bephax$bypassed = this.bephax$resetCooldownView(accessor.getTargetEntityId());
                } else {
                    this.bephax$bypassed = false;
                }
            }
        }
    }

    @Inject(
        method = {"onPacketSend"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$blockUnsprintOnHit(Send event, CallbackInfo ci) {
        if (event.packet instanceof ServerboundInteractPacket packet && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).isAttackPacket()) {
            if (VanillaCrystalAttack.isActive() || this.bephax$animationResetEnabled() || this.bephax$shouldTakeVanillaSlow()) {
                ci.cancel();
            }
        }
    }

    @Inject(
        method = {"onPacketSent"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$blockResprintOnHit(Sent event, CallbackInfo ci) {
        if (event.packet instanceof ServerboundInteractPacket packet
            && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).isAttackPacket()
            && (VanillaCrystalAttack.isActive() || this.bephax$animationResetEnabled())) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"stopSprinting"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$stopSprinting(CallbackInfoReturnable<Boolean> cir) {
        if (VanillaCrystalAttack.isActive() || this.bephax$shouldTakeVanillaSlow()) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    private boolean bephax$animationResetEnabled() {
        return (Boolean)this.bephax$animationReset.get() && (Boolean)this.keepSprint.get();
    }

    @Unique
    private boolean bephax$shouldTakeVanillaSlow() {
        if ((Boolean)this.bephax$newGrimSlow.get() && (Boolean)this.keepSprint.get()) {
            return true;
        }

        return this.bephax$animationResetEnabled()
            ? (Boolean)this.bephax$slowWhenBlocked.get() && !SprintAnimationReset.applied()
            : !this.bephax$bypassed && (Boolean)this.bephax$cooldownReset.get() && (Boolean)this.bephax$slowWhenBlocked.get() && (Boolean)this.keepSprint.get();
    }

    @Unique
    private boolean bephax$resetCooldownView(int entityId) {
        if (this.mc.player == null || this.mc.level == null || this.mc.getConnection() == null) {
            return false;
        } else if (!(Boolean)this.keepSprint.get() || !(Boolean)this.bephax$cooldownReset.get() || (Boolean)this.bephax$newGrimSlow.get()) {
            return false;
        } else if (!this.mc.player.isSprinting()) {
            return false;
        } else {
            Entity target = this.mc.level.getEntity(entityId);
            if (target != null && (!(target instanceof LivingEntity) || target instanceof Player)) {
                SwapManager swap = SwapManager.getInstance();
                int held = swap.getServerSlot();
                if (held >= 0 && held <= 8) {
                    int protocol = ViaProtocolUtil.isPresent() ? ViaProtocolUtil.targetProtocol() : -1;
                    int knockback = Utils.getEnchantmentLevel(this.mc.player.getInventory().getItem(held), Enchantments.KNOCKBACK);
                    if (!GrimUtils.cooldownResetLiftsAttackSlow(protocol, knockback, this.mc.player.getAttributeValue(Attributes.ATTACK_SPEED))) {
                        return false;
                    } else {
                        int bounce = this.bephax$bounceSlot(held, swap.referenceSlot());
                        return bounce != -1 && swap.bounce(bounce);
                    }
                } else {
                    return false;
                }
            } else {
                return false;
            }
        }
    }

    @Unique
    private int bephax$bounceSlot(int held, int preferred) {
        ItemStack stack = this.mc.player.getInventory().getItem(held);
        int last = InventoryManager.getInstance().getLastSentSlot();
        if (preferred != held && preferred != last && this.bephax$differs(preferred, stack)) {
            return preferred;
        } else {
            int fallback = -1;

            for (int i = 0; i < 9; i++) {
                if (i != held && this.bephax$differs(i, stack)) {
                    if (i != last) {
                        return i;
                    }

                    fallback = i;
                }
            }

            return fallback;
        }
    }

    @Unique
    private boolean bephax$differs(int slot, ItemStack stack) {
        return slot >= 0 && slot <= 8 ? !ItemStack.isSameItem(this.mc.player.getInventory().getItem(slot), stack) : false;
    }
}
