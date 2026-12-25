package bep.hax.util;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.component.type.AttackRangeComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.component.DataComponentTypes;

public final class VanillaCrystalAttack {
    private static boolean active;
    private static boolean dispatched;
    private static int targetId;
    private static float attackStrength;

    private VanillaCrystalAttack() {
    }

    public static boolean isActive() {
        return active && MeteorClient.mc.isOnThread();
    }

    static void onAttackSent(PlayerInteractEntityC2SPacket packet, int ticks, float strength) {
        if (isActive() && ((InventoryManager.IPlayerInteractEntityC2SPacket)packet).getTargetEntityId() == targetId) {
            dispatched = true;
            attackStrength = strength;
            ((VanillaCrystalAttack.LocalAttackState)MeteorClient.mc.player).bephax$setAttackTicks(ticks);
        }
    }

    /**
     * True when a raised shield covers the blast completely, the way vanilla blocks explosion damage.
     * The blast must be in front of the shield: the direction to it meets the look vector.
     */
    public static boolean shielded(Entity target, Vec3d blast) {
        if (!(target instanceof PlayerEntity player) || !player.isBlocking()) {
            return false;
        }

        Vec3d toBlast = new Vec3d(blast.x - player.getX(), 0.0, blast.z - player.getZ());
        if (toBlast.lengthSquared() < 1.0E-8) {
            return false;
        }

        return toBlast.normalize().dotProduct(player.getRotationVec(1.0F)) > 0.0;
    }

    public static boolean fastBreakEligible(int attacks, int attackFrequency, float damage, double minDamage) {
        return attacks < attackFrequency && damage > minDamage;
    }

    public static boolean canTarget(Entity target) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && target != null && !target.isRemoved()) {
            RotationUtils rotation = RotationUtils.getInstance();
            Vec3d direction = RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw())
                .multiply(MeteorClient.mc.player.getEntityInteractionRange());
            Box box = target.getBoundingBox();
            Vec3d base = MeteorClient.mc.player.getEntityPos();

            for (double height : GrimUtils.getPossibleEyeHeights(MeteorClient.mc.player)) {
                Vec3d eye = base.add(0.0, height, 0.0);
                if (box.contains(eye) || box.raycast(eye, eye.add(direction)).isPresent()) {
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
            && MeteorClient.mc.isOnThread()
            && MeteorClient.mc.player != null
            && MeteorClient.mc.world != null
            && MeteorClient.mc.interactionManager != null
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.player.isAlive()
            && !MeteorClient.mc.player.isSpectator()
            && !MeteorClient.mc.player.isRiding()
            && target instanceof EndCrystalEntity
            && !target.isRemoved()
            && MeteorClient.mc.world.getEntityById(target.getId()) == target
            && target.isAttackable()) {
            int slot = SwapManager.getInstance().getServerSlot();
            if (slot >= 0 && slot <= 8 && permitted(MeteorClient.mc.player.getInventory().getStack(slot), target)) {
                ClientPlayerEntity player = MeteorClient.mc.player;
                ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
                PlayerInventoryAccessor inventory = (PlayerInventoryAccessor)player.getInventory();
                VanillaCrystalAttack.LocalAttackState local = (VanillaCrystalAttack.LocalAttackState)player;
                AttackCooldownTracker charge = AttackCooldownTracker.getInstance();
                int visibleSlot = inventory.getSelectedSlot();
                int localTicks = local.bephax$getAttackTicks();
                float yaw = player.getYaw();
                float pitch = player.getPitch();
                int attackTicks = charge.ticks();
                Vec3d velocity = player.getVelocity();
                boolean sprinting = player.isSprinting();
                dispatched = false;
                targetId = target.getId();
                attackStrength = 0.0F;
                active = true;

                boolean attacked;
                try {
                    inventory.setSelectedSlot(slot);
                    player.setYaw(RotationUtils.getInstance().getServerYaw());
                    player.setPitch(RotationUtils.getInstance().getServerPitch());
                    local.bephax$setAttackTicks(attackTicks);
                    if (player.isBelowMinimumAttackCharge(player.getMainHandStack(), 0)) {
                        local.bephax$setAttackTicks(localTicks);
                        return false;
                    }

                    MeteorClient.mc.interactionManager.attackEntity(player, target);
                    if (MeteorClient.mc.getNetworkHandler() != connection || !dispatched) {
                        local.bephax$setAttackTicks(localTicks);
                        player.setVelocity(velocity);
                        player.setSprinting(sprinting);
                        return false;
                    }

                    if (sprinting && attackStrength > 0.9F && player.getAttributeValue(EntityAttributes.ATTACK_DAMAGE) > 0.0) {
                        player.setVelocity(velocity.multiply(0.6, 1.0, 0.6));
                        player.setSprinting(false);
                    }

                    attacked = true;
                } finally {
                    inventory.setSelectedSlot(visibleSlot);
                    player.setYaw(yaw);
                    player.setPitch(pitch);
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
        if (stack.isItemEnabled(MeteorClient.mc.world.getEnabledFeatures()) && !stack.contains(DataComponentTypes.PIERCING_WEAPON)) {
            AttackRangeComponent range = (AttackRangeComponent)stack.get(DataComponentTypes.ATTACK_RANGE);
            if (range == null) {
                return true;
            } else {
                RotationUtils rotation = RotationUtils.getInstance();
                Vec3d eye = MeteorClient.mc.player.getEyePos();
                Box box = target.getBoundingBox();
                if (box.contains(eye)) {
                    return range.isWithinRange(MeteorClient.mc.player, eye);
                } else {
                    Vec3d end = eye.add(
                        RotationUtils.getRotationVector(rotation.getServerPitch(), rotation.getServerYaw())
                            .multiply(range.getEffectiveMaxRange(MeteorClient.mc.player) + 1.0F)
                    );
                    return box.raycast(eye, end).map(hit -> range.isWithinRange(MeteorClient.mc.player, hit)).orElse(false);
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
