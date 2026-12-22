package bep.hax.mixin.meteor;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.mixin.meteor.accessor.SettingAccessor;
import bep.hax.util.ActionInput;
import bep.hax.util.AttackCooldownTracker;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.VanillaCrystalAttack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura.AutoSwitchMode;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura.PauseMode;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura.SwingMode;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura.YawStepMode;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {CrystalAura.class},
    remap = false
)
public abstract class CrystalAuraMixin extends Module {
    @Shadow
    @Final
    private Setting<Boolean> rotate;
    @Shadow
    @Final
    private Setting<YawStepMode> yawStepMode;
    @Shadow
    @Final
    private Setting<Double> yawSteps;
    @Shadow
    @Final
    private Setting<AutoSwitchMode> autoSwitch;
    @Shadow
    @Final
    private Setting<Boolean> noBowSwitch;
    @Shadow
    @Final
    private Setting<Integer> attackFrequency;
    @Shadow
    @Final
    public Setting<SwingMode> swingMode;
    @Shadow
    @Final
    public Setting<PauseMode> pauseOnUse;
    @Shadow
    @Final
    private Setting<Boolean> doBreak;
    @Shadow
    @Final
    private Setting<Boolean> fastBreak;
    @Shadow
    @Final
    private Setting<Double> minDamage;
    @Shadow
    private int attacks;
    @Shadow
    private boolean placing;
    @Unique
    private Setting<Boolean> bephax$breakBlockers;
    @Unique
    private Setting<Boolean> bephax$shieldBlock;
    @Unique
    private Entity bephax$pendingBreak;
    @Unique
    private boolean bephax$placeSwapSucceeded;
    @Unique
    private boolean bephax$breakDispatched;
    @Unique
    private static final int BEPHAX$RELEASE_TICKS = 4;
    @Unique
    private static final int BEPHAX$STAGE_TICKS = 20;
    @Unique
    private static final int BEPHAX$AIM_HOLD_TICKS = 6;
    @Unique
    private static final double BEPHAX$PLACE_REACH_MARGIN = 0.05;
    @Unique
    private float bephax$holdYaw;
    @Unique
    private float bephax$holdPitch;
    @Unique
    private int bephax$holdTicks;

    public CrystalAuraMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Shadow
    protected abstract void doBreak(Entity var1);

    @Shadow
    protected abstract float getBreakDamage(Entity var1, boolean var2);

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        AttackCooldownTracker.getInstance();
        SettingGroup sg = this.settings.createGroup("BepHax");
        this.bephax$breakBlockers = sg.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("break-blockers"))
                                .description("Break a crystal that sits in the cell you want to place in, then place. Off: leave it alone."))
                            .defaultValue(true))
                    .build()
        );
        this.bephax$shieldBlock = sg.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("shield-block"))
                                .description("A crystal fully blocked by a target's raised shield counts as no damage. Off: count it at full damage."))
                            .defaultValue(true))
                    .build()
        );
        bephax$overrideDefault(this.swingMode, SwingMode.Client);
        bephax$overrideDefault(this.noBowSwitch, false);
        bephax$overrideDefault(this.pauseOnUse, PauseMode.Both);
        ((SettingAccessor)this.rotate).setVisible(() -> !BepSettings.grimRotations());
        ((SettingAccessor)this.yawStepMode).setVisible(() -> !BepSettings.grimRotations() && (Boolean)this.rotate.get());
        ((SettingAccessor)this.yawSteps).setVisible(() -> !BepSettings.grimRotations() && (Boolean)this.rotate.get());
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
        priority = 200
    )
    private void bephax$onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (ActionInput.manualClick()) {
                this.bephax$clearOwnAim();
            }

            if (this.isActive() && BepSettings.grimRotations()) {
                if ((Boolean)this.rotate.get()) {
                    this.rotate.set(false);
                }
            }
        } else {
            this.bephax$clearPendingBreak();
            this.bephax$clearOwnAim();
        }
    }

    @Unique
    @EventHandler(
        priority = -200
    )
    private void bephax$onHoldTick(Pre event) {
        if (this.bephax$holdTicks > 0) {
            this.bephax$holdTicks--;
            if (!this.isActive() || !BepSettings.grimRotations() || this.mc.player == null || this.mc.level == null) {
                this.bephax$holdTicks = 0;
            } else if (!this.bephax$noSpoofContext()) {
                if (!SwapManager.getInstance().isForeignSession(this, 30)) {
                    RotationUtils.getInstance().setRotationSilentDirect(this, 30, this.bephax$holdYaw, this.bephax$holdPitch, BepSettings.aimTurnSpeed());
                }
            }
        }
    }

    @Inject(
        method = {"isOutOfRange"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void bephax$grimRange(Vec3 pos, BlockPos blockPos, boolean place, CallbackInfoReturnable<Boolean> cir) {
        if (this.bephax$enabled()) {
            if (!place) {
                if (!this.bephax$withinAttackReach(this.bephax$crystalBox(pos))) {
                    cir.setReturnValue(true);
                }
            } else {
                double blockReach = this.mc.player.blockInteractionRange();
                if (GrimUtils.closestEyeDistanceSqTo(this.mc.player, new AABB(blockPos.below())) > blockReach * blockReach) {
                    cir.setReturnValue(true);
                } else {
                    double reach = this.mc.player.entityInteractionRange() - 0.05;
                    if (GrimUtils.closestEyeDistanceSqTo(this.mc.player, this.bephax$crystalBox(pos)) > reach * reach) {
                        cir.setReturnValue(true);
                    }
                }
            }
        }
    }

    @Inject(
        method = {"doPlace"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$onePlacePerRoundTrip(CallbackInfo ci) {
        if (this.bephax$enabled() && this.placing) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"getPlaceInfo"},
        at = {@At("RETURN")},
        cancellable = true,
        remap = true
    )
    private void bephax$occludedPlaceHit(BlockPos blockPos, CallbackInfoReturnable<BlockHitResult> cir) {
        if (this.bephax$enabled()) {
            BlockHitResult result = (BlockHitResult)cir.getReturnValue();
            if (!(result.getLocation().distanceToSqr(this.mc.player.getEyePosition()) > 1.0E-6)) {
                BlockHitResult hit = PlacementUtils.getAirPlaceHit(blockPos, Double.MAX_VALUE);
                if (hit != null) {
                    cir.setReturnValue(new BlockHitResult(hit.getLocation(), hit.getDirection(), blockPos, false));
                }
            }
        }
    }

    @Redirect(
        method = {"doPlace"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;testInHotbar([Lnet/minecraft/world/item/Item;)Z"
        )
    )
    private boolean bephax$testCrystals(Item[] items) {
        if (BepSettings.swapEnabled() && this.autoSwitch.get() != AutoSwitchMode.None) {
            int staged = DeepSwapManager.getInstance().stagedSlot(this);
            return staged != -1 && this.mc.player.getInventory().getItem(staged).is(Items.END_CRYSTAL) && this.bephax$reachCrystal()
                ? true
                : InvUtils.testInHotbar(items) || this.bephax$reachCrystal();
        } else {
            return InvUtils.testInHotbar(items);
        }
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("TAIL")}
    )
    private void bephax$restoreStage(CallbackInfo ci) {
        this.bephax$clearPendingBreak();
        DeepSwapManager.getInstance().restoreNow(this);
        this.bephax$clearOwnAim();
    }

    @Unique
    @EventHandler
    private void bephax$onGameLeft(GameLeftEvent event) {
        this.bephax$clearPendingBreak();
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("HEAD")}
    )
    private void bephax$resetBreakIntent(CallbackInfo ci) {
        this.bephax$clearPendingBreak();
    }

    @Unique
    private void bephax$clearPendingBreak() {
        this.bephax$pendingBreak = null;
        this.bephax$holdTicks = 0;
    }

    @Unique
    private void bephax$clearOwnAim() {
        RotationUtils rotation = RotationUtils.getInstance();
        if (rotation.isOwner(this) || rotation.isOwnDecay(this)) {
            rotation.clearRotations(this);
        }
    }

    @Unique
    private boolean bephax$reachCrystal() {
        return DeepSwapManager.getInstance().reach(this, stack -> stack.is(Items.END_CRYSTAL), 30, 20, true) != -1;
    }

    @Redirect(
        method = {"placeCrystal"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;swap(IZ)Z",
            ordinal = 0
        ),
        remap = true
    )
    private boolean bephax$placeSwap(int slot, boolean swapBack) {
        if (!BepSettings.swapEnabled() || slot < 0 || slot > 8 || !this.mc.player.getInventory().getItem(slot).is(Items.END_CRYSTAL)) {
            this.bephax$placeSwapSucceeded = InvUtils.swap(slot, swapBack);
        } else if (this.bephax$digBlocksHold(slot)) {
            this.bephax$placeSwapSucceeded = false;
        } else {
            this.bephax$placeSwapSucceeded = SwapManager.getInstance().hold(this, slot, 30, BepSettings.silentSwap(), 4);
        }

        return this.bephax$placeSwapSucceeded;
    }

    @Redirect(
        method = {"placeCrystal"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;swap(IZ)Z",
            ordinal = 1
        ),
        remap = true
    )
    private boolean bephax$placeSwapBack(int slot, boolean swapBack) {
        if (!BepSettings.swapEnabled()) {
            return InvUtils.swap(slot, swapBack);
        } else if (slot >= 0 && slot <= 8) {
            int selected = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
            if (selected == slot) {
                return true;
            } else {
                SwapManager sm = SwapManager.getInstance();
                return sm.isHolding(this) && selected == sm.getServerSlot() ? true : InvUtils.swap(slot, swapBack);
            }
        } else {
            return true;
        }
    }

    @Redirect(
        method = {"placeCrystal"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/FindItemResult;getHand()Lnet/minecraft/world/InteractionHand;"
        ),
        remap = true
    )
    private InteractionHand bephax$placeHand(FindItemResult item) {
        if (!this.bephax$placeSwapSucceeded) {
            return null;
        } else if (item.isOffhand()) {
            return InteractionHand.OFF_HAND;
        } else {
            return SwapManager.getInstance().getServerSlot() == item.slot() ? InteractionHand.MAIN_HAND : null;
        }
    }

    @Redirect(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"
        ),
        remap = true
    )
    private ItemStack bephax$breakHandItem(LocalPlayer player) {
        if (!BepSettings.swapEnabled()) {
            return player.getMainHandItem();
        } else {
            int slot = SwapManager.getInstance().getServerSlot();
            return slot >= 0 && slot <= 8 ? player.getInventory().getItem(slot) : player.getMainHandItem();
        }
    }

    @Redirect(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;swap(IZ)Z"
        ),
        remap = true
    )
    private boolean bephax$breakSwap(int slot, boolean swapBack) {
        if (!BepSettings.swapEnabled()) {
            return InvUtils.swap(slot, swapBack);
        } else {
            return slot >= 0 && slot <= 8 && !this.bephax$digBlocksHold(slot)
                ? SwapManager.getInstance().hold(this, slot, 30, BepSettings.silentSwap(), 4)
                : false;
        }
    }

    @Unique
    private boolean bephax$digBlocksHold(int slot) {
        return ActionInput.digging() && slot != ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    @Redirect(
        method = {"onEntityAdded"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/combat/CrystalAura;doBreak(Lnet/minecraft/world/entity/Entity;)V"
        ),
        remap = true
    )
    private void bephax$spawnBreak(CrystalAura self, Entity crystal) {
        this.bephax$pendingBreak = crystal;
    }

    @Inject(
        method = {"onPreTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/combat/CrystalAura;findTargets()V"
        )}
    )
    private void bephax$consumeSpawnBreak(Pre event, CallbackInfo ci) {
        Entity crystal = this.bephax$pendingBreak;
        this.bephax$pendingBreak = null;
        if (crystal != null && (Boolean)this.fastBreak.get() && !this.bephax$breakPaused()) {
            if (!crystal.isRemoved() && this.mc.level.getEntity(crystal.getId()) == crystal) {
                if (VanillaCrystalAttack.fastBreakEligible(
                    this.attacks, (Integer)this.attackFrequency.get(), this.getBreakDamage(crystal, true), (Double)this.minDamage.get()
                )) {
                    this.doBreak(crystal);
                }
            }
        }
    }

    @ModifyExpressionValue(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/settings/Setting;get()Ljava/lang/Object;",
            ordinal = 1
        )},
        remap = true
    )
    private Object bephax$rotateBeforeBreak(Object requested, Entity crystal) {
        return (Boolean)requested && !VanillaCrystalAttack.canTarget(crystal);
    }

    @Redirect(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/Rotations;rotate(DDILjava/lang/Runnable;)V"
        ),
        remap = true
    )
    private void bephax$rotateWithoutAttackCallback(double yaw, double pitch, int priority, Runnable callback) {
        Rotations.rotate(yaw, pitch, priority);
    }

    @Inject(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/Rotations;rotate(DDILjava/lang/Runnable;)V",
            shift = Shift.AFTER
        )},
        cancellable = true,
        remap = true
    )
    private void bephax$waitForRotatedBreak(Entity crystal, CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void bephax$gateBreak(Entity crystal, CallbackInfo ci) {
        this.bephax$breakDispatched = false;
        if (this.bephax$breakPaused()) {
            ci.cancel();
        } else if (this.bephax$enabled()) {
            AABB box = crystal.getBoundingBox();
            double reach = this.mc.player.entityInteractionRange();
            if (this.bephax$serverRayHits(box, reach)) {
                this.bephax$refreshHold();
            } else if (this.bephax$noSpoofContext()) {
                ci.cancel();
            } else {
                this.bephax$rotateTo(this.bephax$breakAim(crystal, box, reach));
                ci.cancel();
            }
        }
    }

    @Inject(
        method = {"attackCrystal"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void bephax$pauseDeferredBreak(Entity crystal, CallbackInfo ci) {
        ci.cancel();
        if (!this.bephax$breakPaused()) {
            if (!this.bephax$enabled() || this.bephax$serverRayHits(crystal.getBoundingBox(), this.mc.player.entityInteractionRange())) {
                if (!SwapManager.getInstance().isAttackBlockedTick()) {
                    if (VanillaCrystalAttack.attack(crystal)) {
                        this.bephax$breakDispatched = true;
                        if (((SwingMode)this.swingMode.get()).client()) {
                            this.mc.player.swing(InteractionHand.MAIN_HAND);
                        } else {
                            this.mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
                        }

                        this.attacks++;
                    }
                }
            }
        }
    }

    @Inject(
        method = {"doBreak(Lnet/minecraft/world/entity/Entity;)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/combat/CrystalAura;attackCrystal(Lnet/minecraft/world/entity/Entity;)V",
            shift = Shift.AFTER
        )},
        cancellable = true,
        remap = true
    )
    private void bephax$recordOnlyDispatchedBreak(Entity crystal, CallbackInfo ci) {
        if (!this.bephax$breakDispatched) {
            ci.cancel();
        }
    }

    @Unique
    private boolean bephax$breakPaused() {
        return this.isActive() && this.mc.player != null && this.mc.level != null && this.doBreak.get()
            ? (this.mc.player.isUsingItem() || this.mc.options.keyUse.isDown()) && ((PauseMode)this.pauseOnUse.get()).equals(PauseMode.Break)
            : true;
    }

    @Inject(
        method = {"placeCrystal"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void bephax$gatePlace(BlockHitResult result, double damage, BlockPos supportBlock, CallbackInfo ci) {
        this.bephax$placeSwapSucceeded = true;
        if (this.bephax$breakBlockers != null
            && (Boolean)this.bephax$breakBlockers.get()
            && this.mc.player != null
            && this.mc.level != null
            && this.mc.getConnection() != null) {
            Entity blocker = this.bephax$blocker(supportBlock);
            if (blocker != null && VanillaCrystalAttack.canTarget(blocker) && VanillaCrystalAttack.attack(blocker)) {
                if (((SwingMode)this.swingMode.get()).client()) {
                    this.mc.player.swing(InteractionHand.MAIN_HAND);
                } else {
                    this.mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
                }

                this.attacks++;
                if (BepSettings.debug()) {
                    this.info("Crystal Aura: broke a blocker crystal at %s.", new Object[]{supportBlock.above().toShortString()});
                }

                ci.cancel();
                return;
            }
        }

        if (this.bephax$enabled()) {
            AABB box = new AABB(result.getBlockPos());
            if (this.bephax$placeRayHits(box, this.mc.player.blockInteractionRange())) {
                this.bephax$refreshHold();
            } else if (this.bephax$noSpoofContext()) {
                ci.cancel();
            } else {
                Vec3 aim = this.bephax$supportTopAim(result.getBlockPos());
                if (aim == null) {
                    aim = result.getLocation();
                    if (aim.distanceToSqr(this.mc.player.getEyePosition()) < 0.01) {
                        aim = this.bephax$closestPoint(box);
                    }
                }

                float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), aim);
                RotationUtils rm = RotationUtils.getInstance();
                // Aim and place in the same tick only when the turn fits the speed cap: past it the look
                // would land on the server after the interaction packet, so the place waits a tick instead.
                double speed = BepSettings.aimTurnSpeed();
                boolean fits = Math.abs(Mth.wrapDegrees(rot[0] - rm.getServerYaw())) <= speed
                    && Math.abs(rot[1] - rm.getServerPitch()) <= speed;
                if (!fits) {
                    this.bephax$rotateTo(aim);
                    ci.cancel();
                    return;
                }

                this.bephax$holdYaw = rot[0];
                this.bephax$holdPitch = rot[1];
                if (!rm.setRotationSilentInstant(this, 30, rot[0], rot[1])) {
                    ci.cancel();
                    return;
                }

                this.bephax$holdTicks = BEPHAX$AIM_HOLD_TICKS;
                if (BepSettings.debug()) {
                    this.info("Crystal Aura: aimed and placed in one tick at %s.", new Object[]{result.getBlockPos().toShortString()});
                }
            }
        }
    }

    @Redirect(
        method = {"getDamageToTargets"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/entity/DamageUtils;crystalDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;ZLnet/minecraft/core/BlockPos;)F"
        )
    )
    private float bephax$shieldedDamage(LivingEntity target, Vec3 crystal, boolean predict, BlockPos obsidian) {
        float damage = DamageUtils.crystalDamage(target, crystal, predict, obsidian);
        return this.bephax$shieldBlock != null && (Boolean)this.bephax$shieldBlock.get() && VanillaCrystalAttack.shielded(target, crystal)
            ? 0.0F
            : damage;
    }

    @Unique
    private Entity bephax$blocker(BlockPos support) {
        BlockPos cell = support.above();
        List<EndCrystal> crystals = this.mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(cell), crystal -> !crystal.isRemoved());

        for (EndCrystal crystal : crystals) {
            if (crystal.blockPosition().equals(cell) && this.getBreakDamage(crystal, false) > 0.0F) {
                return crystal;
            }
        }

        return null;
    }

    @Unique
    private boolean bephax$enabled() {
        return BepSettings.grimRotations() && this.mc.player != null && this.mc.level != null;
    }

    @Unique
    private AABB bephax$crystalBox(Vec3 crystalPos) {
        return new AABB(
            crystalPos.x - 1.0,
            crystalPos.y,
            crystalPos.z - 1.0,
            crystalPos.x + 1.0,
            crystalPos.y + 2.0,
            crystalPos.z + 1.0
        );
    }

    @Unique
    private boolean bephax$withinAttackReach(AABB box) {
        double reach = this.mc.player.entityInteractionRange();
        return GrimUtils.closestEyeDistanceSqTo(this.mc.player, box) <= reach * reach;
    }

    @Unique
    private Vec3 bephax$supportTopAim(BlockPos support) {
        Vec3 eye = this.mc.player.getEyePosition();
        double topY = support.getY() + 1.0;
        return eye.y <= topY + 0.15
            ? null
            : new Vec3(
                Mth.clamp(eye.x, support.getX() + 0.15, support.getX() + 0.85),
                topY,
                Mth.clamp(eye.z, support.getZ() + 0.15, support.getZ() + 0.85)
            );
    }

    @Unique
    private Vec3 bephax$breakAim(Entity crystal, AABB box, double reach) {
        Vec3 aim = this.bephax$supportTopAim(crystal.blockPosition().below());
        if (aim != null && this.bephax$aimHits(box, reach, aim)) {
            return aim;
        } else {
            aim = this.bephax$closestPoint(box);
            if (this.bephax$aimHits(box, reach, aim)) {
                return aim;
            } else {
                Vec3 eye = this.mc.player.getEyePosition();
                return new Vec3(
                    Mth.clamp(eye.x, box.minX, box.maxX),
                    Mth.clamp(eye.y, box.minY, box.maxY),
                    Mth.clamp(eye.z, box.minZ, box.maxZ)
                );
            }
        }
    }

    @Unique
    private boolean bephax$aimHits(AABB box, double reach, Vec3 aim) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), aim);
        return this.bephax$rayHits(box, reach, rot[0], rot[1]);
    }

    @Unique
    private boolean bephax$serverRayHits(AABB box, double reach) {
        RotationUtils rm = RotationUtils.getInstance();
        return this.bephax$rayHits(box, reach, rm.getServerYaw(), rm.getServerPitch());
    }

    @Unique
    private boolean bephax$placeRayHits(AABB box, double reach) {
        RotationUtils rm = RotationUtils.getInstance();
        return this.bephax$serverRayHits(box, reach) || rm.isRotating() && this.bephax$rayHits(box, reach, rm.getSentYaw(), rm.getSentPitch());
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

    @Unique
    private boolean bephax$noSpoofContext() {
        return this.mc.player.isFallFlying() || this.mc.player.isSwimming() || this.mc.player.isPassenger() || ActionInput.manualClick();
    }

    @Unique
    private Vec3 bephax$closestPoint(AABB box) {
        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 closest = new Vec3(
            Mth.clamp(eye.x, box.minX, box.maxX),
            Mth.clamp(eye.y, box.minY, box.maxY),
            Mth.clamp(eye.z, box.minZ, box.maxZ)
        );
        return closest.lerp(box.getCenter(), 0.1 + 0.15 * ThreadLocalRandom.current().nextDouble());
    }

    @Unique
    private void bephax$rotateTo(Vec3 aim) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), aim);
        this.bephax$holdYaw = rot[0];
        this.bephax$holdPitch = rot[1];
        this.bephax$holdTicks = 6;
        RotationUtils.getInstance().setRotationSilentDirect(this, 30, rot[0], rot[1], BepSettings.aimTurnSpeed());
    }

    @Unique
    private void bephax$refreshHold() {
        if (RotationUtils.getInstance().isOwner(this)) {
            this.bephax$holdTicks = 6;
        }
    }
}
