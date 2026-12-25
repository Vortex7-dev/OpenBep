package bep.hax.util;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class VanillaCrystalAttack {
    private static boolean active;
    private static boolean dispatched;
    private static int targetId;
    private static float attackStrength;

    private VanillaCrystalAttack() {
    }

    public static boolean isActive() {
        return active && MeteorClient.mc.isSameThread();
    }

    static void onAttackSent(ServerboundInteractPacket packet, int ticks, float strength) {
        if (isActive() && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).getTargetEntityId() == targetId) {
            dispatched = true;
            attackStrength = strength;
            ((VanillaCrystalAttack.LocalAttackState)MeteorClient.mc.player).bephax$setAttackTicks(ticks);
        }
    }

    /**
     * True when a raised shield covers the blast completely, the way vanilla blocks explosion damage.
     * The blast must be in front of the shield: the direction to it meets the look vector.
     */
    public static boolean shielded(Entity target, Vec3 blast) {
        if (!(target instanceof Player player) || !player.isBlocking()) {
            return false;
        }

        Vec3 toBlast = new Vec3(blast.x - player.getX(), 0.0, blast.z - player.getZ());
        if (toBlast.lengthSqr() < 1.0E-8) {
            return false;
        }

        return toBlast.normalize().dot(player.getViewVector(1.0F)) > 0.0;
    }

    public static boolean fastBreakEligible(int attacks, int attackFrequency, float damage, double minDamage) {
        return attacks < attackFrequency && damage > minDamage;
    }

    public static boolean canTarget(Entity target) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && target != null && !target.isRemoved()) {
            RotationUtils rotation = RotationUtils.getInstance();
            Vec3 direction = RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw())
                .scale(MeteorClient.mc.player.entityInteractionRange());
            AABB box = target.getBoundingBox();
            Vec3 base = MeteorClient.mc.player.position();

            for (double height : GrimUtils.getPossibleEyeHeights(MeteorClient.mc.player)) {
                Vec3 eye = base.add(0.0, height, 0.0);
                if (box.contains(eye) || box.clip(eye, eye.add(direction)).isPresent()) {
                    return true;
                }
            }

            return false;
        } else {
            return false;
        }
    }

    public static boolean attack(Entity target) {
        if (!active
            && MeteorClient.mc.isSameThread()
            && MeteorClient.mc.player != null
            && MeteorClient.mc.level != null
            && MeteorClient.mc.gameMode != null
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.player.isAlive()
            && !MeteorClient.mc.player.isSpectator()
            && !MeteorClient.mc.player.isHandsBusy()
            && target instanceof EndCrystal
            && !target.isRemoved()
            && MeteorClient.mc.level.getEntity(target.getId()) == target
            && target.isAttackable()) {
            int slot = SwapManager.getInstance().getServerSlot();
            if (slot >= 0 && slot <= 8 && permitted(MeteorClient.mc.player.getInventory().getItem(slot), target)) {
                LocalPlayer player = MeteorClient.mc.player;
                ClientPacketListener connection = MeteorClient.mc.getConnection();
                PlayerInventoryAccessor inventory = (PlayerInventoryAccessor)player.getInventory();
                VanillaCrystalAttack.LocalAttackState local = (VanillaCrystalAttack.LocalAttackState)player;
                AttackCooldownTracker charge = AttackCooldownTracker.getInstance();
                int visibleSlot = inventory.getSelectedSlot();
                int localTicks = local.bephax$getAttackTicks();
                float yaw = player.getYRot();
                float pitch = player.getXRot();
                int attackTicks = charge.ticks();
                Vec3 velocity = player.getDeltaMovement();
                boolean sprinting = player.isSprinting();
                dispatched = false;
                targetId = target.getId();
                attackStrength = 0.0F;
                active = true;

                boolean attacked;
                try {
                    inventory.setSelectedSlot(slot);
                    player.setYRot(RotationUtils.getInstance().getServerYaw());
                    player.setXRot(RotationUtils.getInstance().getServerPitch());
                    local.bephax$setAttackTicks(attackTicks);
                    if (player.cannotAttackWithItem(player.getMainHandItem(), 0)) {
                        local.bephax$setAttackTicks(localTicks);
                        return false;
                    }

                    MeteorClient.mc.gameMode.attack(player, target);
                    if (MeteorClient.mc.getConnection() != connection || !dispatched) {
                        local.bephax$setAttackTicks(localTicks);
                        player.setDeltaMovement(velocity);
                        player.setSprinting(sprinting);
                        return false;
                    }

                    if (sprinting && attackStrength > 0.9F && player.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0.0) {
                        player.setDeltaMovement(velocity.multiply(0.6, 1.0, 0.6));
                        player.setSprinting(false);
                    }

                    attacked = true;
                } finally {
                    inventory.setSelectedSlot(visibleSlot);
                    player.setYRot(yaw);
                    player.setXRot(pitch);
                    active = false;
                    dispatched = false;
                }

                return attacked;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private static boolean permitted(ItemStack stack, Entity target) {
        if (stack.isItemEnabled(MeteorClient.mc.level.enabledFeatures()) && !stack.has(DataComponents.PIERCING_WEAPON)) {
            AttackRange range = (AttackRange)stack.get(DataComponents.ATTACK_RANGE);
            if (range == null) {
                return true;
            } else {
                RotationUtils rotation = RotationUtils.getInstance();
                Vec3 eye = MeteorClient.mc.player.getEyePosition();
                AABB box = target.getBoundingBox();
                if (box.contains(eye)) {
                    return range.isInRange(MeteorClient.mc.player, eye);
                } else {
                    Vec3 end = eye.add(
                        RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw())
                            .scale(range.effectiveMaxRange(MeteorClient.mc.player) + 1.0F)
                    );
                    return box.clip(eye, end).map(hit -> range.isInRange(MeteorClient.mc.player, hit)).orElse(false);
                }
            }
        } else {
            return false;
        }
    }

    public interface LocalAttackState {
        int bephax$getAttackTicks();

        void bephax$setAttackTicks(int ticks);
    }
}
