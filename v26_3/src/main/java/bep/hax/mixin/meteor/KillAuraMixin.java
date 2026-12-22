package bep.hax.mixin.meteor;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.meteor.accessor.SettingAccessor;
import bep.hax.modules.ElytraBounce;
import bep.hax.util.AttackCooldownTracker;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.GrimUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.combat.TickTargetLatch;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura.AttackItems;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura.RotationMode;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura.ShieldMode;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {KillAura.class},
    remap = false
)
public abstract class KillAuraMixin extends Module {
    @Shadow
    @Final
    private Setting<RotationMode> rotation;
    @Shadow
    @Final
    private Setting<AttackItems> attackWhenHolding;
    @Shadow
    @Final
    private Setting<List<Item>> weapons;
    @Shadow
    @Final
    private Setting<ShieldMode> shieldMode;
    @Shadow
    @Final
    private Setting<Boolean> autoSwitch;
    @Shadow
    @Final
    private Setting<Set<EntityType<?>>> entities;
    @Shadow
    @Final
    private Setting<Double> range;
    @Shadow
    @Final
    private Setting<SortPriority> priority;
    @Shadow
    @Final
    private Setting<Boolean> pauseOnUse;
    @Shadow
    @Final
    private Setting<Boolean> tpsSync;
    @Shadow
    @Final
    private List<Entity> targets;
    @Shadow
    public boolean attacking;
    @Unique
    private static final int BEPHAX$RELEASE_TICKS = 4;
    @Unique
    private static final int BEPHAX$STAGE_TICKS = 20;
    @Unique
    private Setting<Boolean> bephax$predictMovement;
    @Unique
    private Setting<Boolean> bephax$requireRaytrace;
    @Unique
    private Setting<Boolean> bephax$grimReach;
    @Unique
    private Setting<Boolean> bephax$preCharge;
    @Unique
    private Setting<Double> bephax$preChargeRange;
    @Unique
    private final TickTargetLatch bephax$targetLatch = new TickTargetLatch();

    public KillAuraMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        AttackCooldownTracker.getInstance();
        bephax$overrideDefault(this.pauseOnUse, true);
        bephax$overrideDefault(this.priority, SortPriority.LowestDistance);
        ((SettingAccessor)this.rotation).setVisible(() -> !BepSettings.grimRotations());
        ((SettingAccessor)this.autoSwitch).setVisible(() -> !BepSettings.swapEnabled());
        ((SettingAccessor)this.attackWhenHolding)
            .setDescription(
                "Weapons: only attacks with one of the selected weapon types, swapping to one when the hand has none. All: prefers a selected weapon the same way (swap mode on), but attacks with whatever is held when there is none."
            );
        ((SettingAccessor)this.weapons)
            .setDescription(
                "Which types of weapons to attack with (if you select the diamond sword, any type of sword may be used to attack). In All mode these are the weapons preferred over whatever is held. Spears are never used: the server drops a plain attack while one is held, spears only hit through their own stab."
            );
        ((SettingAccessor)this.weapons).setVisible(() -> this.attackWhenHolding.get() == AttackItems.Weapons || BepSettings.swapEnabled());
        SettingGroup sg = this.settings.createGroup("Grim Rotations");
        this.bephax$predictMovement = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("predict-movement"))
                            .description("Biases the aim towards where the target moved last tick, without ever leaving the hitbox they are actually in."))
                        .defaultValue(true))
                    .visible(BepSettings::grimRotations))
                .build()
        );
        this.bephax$requireRaytrace = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("require-raytrace"))
                            .description("Only attacks when the rotation the server last saw actually intersects the target's hitbox within legal reach."))
                        .defaultValue(true))
                    .visible(BepSettings::grimRotations))
                .build()
        );
        this.bephax$grimReach = sg.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("grim-reach"))
                            .description(
                                "Ignore targets past the reach the server accepts (3 blocks eye-to-hitbox). Meteor's ranges measure from your feet, so hits in the gap are cancelled."
                            ))
                        .defaultValue(true))
                    .visible(BepSettings::grimRotations))
                .build()
        );
        SettingGroup sgSwap = this.settings.createGroup("Silent Swap");
        this.bephax$preCharge = sgSwap.add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("pre-charge"))
                            .description(
                                "Hold the weapon server-side while a target is still closing in, so the attack charge has recovered when they come into reach."
                            ))
                        .defaultValue(true))
                    .visible(BepSettings::swapEnabled))
                .build()
        );
        this.bephax$preChargeRange = sgSwap.add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("pre-charge-range"))
                        .description("Extra blocks beyond attack range at which the weapon hold starts."))
                    .defaultValue(10.0)
                    .min(0.0)
                    .max(32.0)
                    .sliderRange(0.0, 16.0)
                    .visible(() -> BepSettings.swapEnabled() && (Boolean)this.bephax$preCharge.get()))
                .build()
        );
    }

    @Unique
    private static void bephax$overrideDefault(Setting<?> setting, Object value) {
        if (setting != null) {
            ((SettingAccessor)setting).setDefaultValue(value);
            setting.reset();
        }
    }

    @Unique
    @EventHandler(
        priority = 100
    )
    private void bephax$onSwapTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            this.bephax$targetLatch.reset();
            if (this.isActive() && BepSettings.swapEnabled()) {
                if ((Boolean)this.autoSwitch.get()) {
                    this.autoSwitch.set(false);
                }

                if (!ElytraBounce.ownsElytraHand()
                    && (this.attacking
                        || (Boolean)this.bephax$preCharge.get() && !ChestSwapGlide.ownsChestSlot() && this.bephax$preChargeTargetNearby())) {
                    int slot = this.bephax$weaponSlot();
                    int priority = this.attacking ? 20 : 3;
                    if (slot != -1 && !this.bephax$useBlocksSwap(slot)) {
                        SwapManager.getInstance().hold(this, slot, priority, BepSettings.silentSwap(), 4);
                    }
                }
            }
        }
    }

    @Unique
    private boolean bephax$useBlocksSwap(int slot) {
        return this.mc.player.isUsingItem()
            && this.mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND
            && SwapManager.getInstance().getServerSlot() != slot;
    }

    @Inject(
        method = {"entityCheck"},
        at = {@At("RETURN")},
        cancellable = true,
        remap = true
    )
    private void bephax$grimReachFilter(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (Boolean)this.bephax$grimReach.get() && BepSettings.grimRotations()) {
            if (this.mc.player != null) {
                double reach = this.mc.player.entityInteractionRange();
                if (GrimUtils.closestEyeDistanceSqTo(this.mc.player, entity.getBoundingBox()) > reach * reach) {
                    cir.setReturnValue(false);
                }
            }
        }
    }

    @Unique
    private boolean bephax$preChargeTargetNearby() {
        double r = (Double)this.range.get() + (Double)this.bephax$preChargeRange.get();
        double rSq = r * r;

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (entity != this.mc.player
                && entity.isAlive()
                && ((Set)this.entities.get()).contains(entity.getType())
                && !(entity instanceof Player player && (player.isCreative() || !Friends.get().shouldAttack(player)))
                && this.mc.player.distanceToSqr(entity) <= rSq) {
                return true;
            }
        }

        return false;
    }

    @Unique
    @EventHandler(
        priority = -200
    )
    private void bephax$onTick(Pre event) {
        if (this.isActive() && BepSettings.grimRotations()) {
            if (this.mc.player != null && this.mc.level != null) {
                if (this.rotation.get() != RotationMode.None) {
                    this.rotation.set(RotationMode.None);
                }

                if (this.attacking && !this.targets.isEmpty()) {
                    this.bephax$aimAt(this.targets.getFirst(), false);
                }
            }
        }
    }

    @Unique
    private boolean bephax$canSpoofAim() {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else {
            return !this.mc.player.isFallFlying() && !this.mc.player.isSwimming() && !this.mc.player.isPassenger()
                ? !BepSettings.swapEnabled() || this.bephax$weaponSlot() == -1 || !SwapManager.getInstance().isForeignSession(this, 20)
                : false;
        }
    }

    @Unique
    private void bephax$aimAt(Entity target, boolean instant) {
        if (this.bephax$canSpoofAim()) {
            Vec3 aim = this.bephax$aimPoint(target);
            float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), aim);
            RotationUtils rm = RotationUtils.getInstance();
            double speed = BepSettings.aimTurnSpeed();
            boolean fits = Math.abs(Mth.wrapDegrees(rot[0] - rm.getServerYaw())) <= speed
                && Math.abs(rot[1] - rm.getServerPitch()) <= speed;
            if (!instant || !fits) {
                // Past the speed cap, keep easing towards the target: dropping the aim here would leave the
                // server looking elsewhere, and every later hit is then refused as a miss.
                rm.setRotationSilentDirect(this, 20, rot[0], rot[1], speed);
            } else {
                rm.setRotationSilentInstant(this, 20, rot[0], rot[1]);
            }
        }
    }

    @Redirect(
        method = {"onTick"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"
        ),
        remap = true
    )
    private ItemStack bephax$effectiveWeaponCheck(LocalPlayer player) {
        if (!BepSettings.swapEnabled() || ElytraBounce.ownsElytraHand()) {
            return player.getMainHandItem();
        } else {
            int slot = this.bephax$weaponSlot();
            if (slot == -1) {
                slot = DeepSwapManager.getInstance().reach(this, this::bephax$preferredWeapon, 20, 20, true);
            } else if (slot == DeepSwapManager.getInstance().stagedSlot(this)) {
                DeepSwapManager.getInstance().scheduleRestore(this, 20);
            }

            return slot == -1 ? player.getMainHandItem() : player.getInventory().getItem(slot);
        }
    }

    @Inject(
        method = {"attack"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void bephax$gateAttack(Entity target, CallbackInfo ci) {
        if (this.mc.player != null) {
            if (this.bephax$targetLatch.admits(target.getId()) && !this.bephax$attackRefused(target)) {
                this.bephax$targetLatch.record(target.getId());
            } else {
                ci.cancel();
            }
        }
    }

    @Unique
    private boolean bephax$attackRefused(Entity target) {
        if (BepSettings.grimRotations()) {
            if (!this.targets.isEmpty() && target == this.targets.getFirst()) {
                this.bephax$aimAt(target, true);
            }

            if ((Boolean)this.bephax$requireRaytrace.get() && !this.bephax$serverAimIntersects(target)) {
                return true;
            }
        }

        if (SwapManager.getInstance().isAttackBlockedTick() || ElytraBounce.ownsElytraHand()) {
            // Never swap or swing through the elytra/chestplate pair the bounce is holding mid-hop.
            return true;
        } else if (!BepSettings.swapEnabled()) {
            return false;
        } else {
            int slot = this.bephax$weaponSlot();
            if (slot != -1 && this.bephax$useBlocksSwap(slot)) {
                return true;
            } else {
                return slot != -1 && !SwapManager.getInstance().hold(this, slot, 20, BepSettings.silentSwap(), 4)
                    ? true
                    : AttackCooldownTracker.getInstance().serverCharge() < this.bephax$chargeNeeded(this.bephax$serverStack());
            }
        }
    }

    @Redirect(
        method = {"delayCheck"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"
        ),
        remap = true
    )
    private float bephax$serverAttackStrengthScale(LocalPlayer player, float a) {
        double ticks = AttackCooldownTracker.getInstance().serverCharge();
        if ((Boolean)this.tpsSync.get()) {
            float tps = TickRate.INSTANCE.getTickRate();
            if (tps > 0.0F && tps < 19.5F) {
                ticks *= Math.max(tps, 10.0F) / 20.0;
            }
        }

        return Mth.clamp((float)((ticks + 0.5) / this.bephax$chargeDelay(this.bephax$serverStack())), 0.0F, 1.0F);
    }

    @Unique
    private ItemStack bephax$serverStack() {
        int slot = SwapManager.getInstance().getServerSlot();
        return slot >= 0 && slot <= 8 ? this.mc.player.getInventory().getItem(slot) : this.mc.player.getMainHandItem();
    }

    @Unique
    private double bephax$chargeDelay(ItemStack stack) {
        double[] add = new double[]{0.0};
        double[] mulBase = new double[]{0.0};
        double[] mulTotal = new double[]{1.0};
        ItemAttributeModifiers mods = (ItemAttributeModifiers)stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        mods.forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ATTACK_SPEED.value()) {
                switch (modifier.operation()) {
                    case ADD_VALUE:
                        add[0] += modifier.amount();
                        break;
                    case ADD_MULTIPLIED_BASE:
                        mulBase[0] += modifier.amount();
                        break;
                    case ADD_MULTIPLIED_TOTAL:
                        mulTotal[0] *= 1.0 + modifier.amount();
                }
            }
        });
        double base = 4.0 + add[0];
        double speed = base * (1.0 + mulBase[0]) * mulTotal[0];
        return 1.0 / Math.max(speed, 0.05) * 20.0;
    }

    @Unique
    private int bephax$chargeNeeded(ItemStack stack) {
        return Math.max(0, Mth.ceil(this.bephax$chargeDelay(stack) - 0.5));
    }

    @Unique
    private int bephax$weaponSlot() {
        for (int i = 0; i < 9; i++) {
            if (this.bephax$preferredWeapon(this.mc.player.getInventory().getItem(i))) {
                return i;
            }
        }

        return -1;
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("TAIL")}
    )
    private void bephax$restoreStage(CallbackInfo ci) {
        DeepSwapManager.getInstance().restoreNow(this);
    }

    @Unique
    private boolean bephax$shouldShieldBreak() {
        if (this.shieldMode.get() != ShieldMode.Break) {
            return false;
        } else {
            for (Entity target : this.targets) {
                if (target instanceof Player player && player.isBlocking()) {
                    return true;
                }
            }

            return false;
        }
    }

    @Inject(
        method = {"acceptableWeapon"},
        at = {@At("RETURN")},
        cancellable = true,
        remap = true
    )
    private void bephax$refusePiercing(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && stack.has(DataComponents.PIERCING_WEAPON)) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private boolean bephax$preferredWeapon(ItemStack stack) {
        if (stack.has(DataComponents.PIERCING_WEAPON)) {
            return false;
        } else if (this.bephax$shouldShieldBreak()) {
            return stack.is(h -> h.is(ItemTags.AXES));
        } else if (((List)this.weapons.get()).contains(Items.DIAMOND_SWORD) && stack.is(h -> h.is(ItemTags.SWORDS))) {
            return true;
        } else if (((List)this.weapons.get()).contains(Items.DIAMOND_AXE) && stack.is(h -> h.is(ItemTags.AXES))) {
            return true;
        } else if (((List)this.weapons.get()).contains(Items.DIAMOND_PICKAXE) && stack.is(h -> h.is(ItemTags.PICKAXES))) {
            return true;
        } else if (((List)this.weapons.get()).contains(Items.DIAMOND_SHOVEL) && stack.is(h -> h.is(ItemTags.SHOVELS))) {
            return true;
        } else if (((List)this.weapons.get()).contains(Items.DIAMOND_HOE) && stack.is(h -> h.is(ItemTags.HOES))) {
            return true;
        } else if (((List)this.weapons.get()).contains(Items.MACE) && stack.getItem() instanceof MaceItem) {
            return true;
        } else {
            return ((List)this.weapons.get()).contains(Items.DIAMOND_SPEAR) && stack.is(h -> h.is(ItemTags.SPEARS))
                ? true
                : ((List)this.weapons.get()).contains(Items.TRIDENT) && stack.getItem() instanceof TridentItem;
        }
    }

    @Unique
    private Vec3 bephax$aimPoint(Entity target) {
        AABB box = target.getBoundingBox();
        Vec3 lead = target.position().subtract(target.xo, target.yo, target.zo);
        AABB aimBox = this.bephax$predictMovement.get() ? box.move(lead) : box;
        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 closest = new Vec3(
            Mth.clamp(eye.x, aimBox.minX, aimBox.maxX),
            Mth.clamp(eye.y, aimBox.minY, aimBox.maxY),
            Mth.clamp(eye.z, aimBox.minZ, aimBox.maxZ)
        );
        closest = closest.lerp(aimBox.getCenter(), 0.1 + 0.15 * ThreadLocalRandom.current().nextDouble());
        return new Vec3(
            this.bephax$clampInside(closest.x, box.minX, box.maxX),
            this.bephax$clampInside(closest.y, box.minY, box.maxY),
            this.bephax$clampInside(closest.z, box.minZ, box.maxZ)
        );
    }

    @Unique
    private double bephax$clampInside(double v, double lo, double hi) {
        double inset = Math.min(0.05, (hi - lo) * 0.25);
        return Mth.clamp(v, lo + inset, hi - inset);
    }

    @Unique
    private boolean bephax$serverAimIntersects(Entity target) {
        AABB box = target.getBoundingBox();
        RotationUtils rm = RotationUtils.getInstance();
        double reach = this.mc.player.entityInteractionRange();
        return this.bephax$rayHits(box, reach, rm.getServerYaw(), rm.getServerPitch())
            ? true
            : rm.isRotating() && this.bephax$rayHits(box, reach, rm.getSentYaw(), rm.getSentPitch());
    }

    @Unique
    private boolean bephax$rayHits(AABB box, double reach, float yaw, float pitch) {
        Vec3 dir = RotationUtils.getRotationVector(pitch, yaw);
        Vec3 base = this.mc.player.position();

        for (double h : GrimUtils.getPossibleEyeHeights(this.mc.player)) {
            Vec3 eye = base.add(0.0, h, 0.0);
            if (box.contains(eye) || box.clip(eye, eye.add(dir.scale(reach))).isPresent()) {
                return true;
            }
        }

        return false;
    }
}
