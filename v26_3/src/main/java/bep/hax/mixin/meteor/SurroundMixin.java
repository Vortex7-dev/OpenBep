package bep.hax.mixin.meteor;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ActionInput;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.SurroundPlaceMode;
import bep.hax.util.VanillaCrystalAttack;
import bep.hax.util.printer.AirPlaceExecutor;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.Surround;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {Surround.class},
    remap = false
)
public abstract class SurroundMixin extends Module {
    @Shadow
    @Final
    private Setting<Boolean> rotate;
    @Shadow
    @Final
    private Setting<Boolean> swing;
    @Shadow
    @Final
    private Setting<Boolean> doubleHeight;
    @Shadow
    @Final
    private Setting<Integer> blocksPerTick;
    @Shadow
    @Final
    private Setting<List<Block>> blocks;
    @Shadow
    protected abstract boolean place(BlockPos pos, FindItemResult block);
    @Unique
    private static final double BEPHAX$REACH = 4.5;
    @Unique
    private static final Direction[] BEPHAX$HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    @Unique
    private static final int BEPHAX$STAGE_TICKS = 20;
    @Unique
    private static final int BEPHAX$RELEASE_TICKS = 4;
    @Unique
    private static final int BEPHAX$PROTECT_RETRY_TICKS = 5;
    @Unique
    private Setting<SurroundPlaceMode> bephax$placeMode;
    @Unique
    private Setting<Boolean> bephax$footprint;
    @Unique
    private Setting<Double> bephax$alignTolerance;
    @Unique
    private BlockPos bephax$pending;
    @Unique
    private boolean bephax$aimedThisTick;
    @Unique
    private int bephax$looksThisTick;
    @Unique
    private int bephax$realPlacesThisTick;
    @Unique
    private Entity bephax$protectCrystal;
    @Unique
    private int bephax$protectedId;
    @Unique
    private int bephax$protectRetry;
    @Unique
    private static final int BEPHAX$PLACE_WINDOW_TICKS = 6;
    @Unique
    private static final int BEPHAX$PLACE_WINDOW_MAX = 9;
    @Unique
    private final ArrayDeque<Integer> bephax$placeWindow = new ArrayDeque<>();
    @Unique
    private int bephax$windowTick;

    public SurroundMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        SettingGroup sg = this.settings.createGroup("Grim Place");
        this.bephax$placeMode = sg.add(
            ((Builder)((Builder)((Builder)new Builder().name("place-mode"))
                        .description(
                            "Meteor: unchanged. Grim: aimed places on real faces, one per tick. AirPlace: Grim plus air placing where no face exists. AirPlaceAll: everything air-placed, fastest."
                        ))
                    .defaultValue(SurroundPlaceMode.AirPlace))
                .build()
        );
        this.bephax$footprint = sg.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("footprint"))
                                .description("Surround every block your hitbox crosses, not only the one under your feet. Off: only the block under your feet."))
                            .defaultValue(true))
                    .build()
        );
        this.bephax$alignTolerance = sg.add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("align-tolerance"))
                        .description(
                            "Degrees of aim error tolerated before clicking. Surround blocks are adjacent, so a loose value still lands and places sooner."
                        ))
                    .defaultValue(5.0)
                    .min(0.5)
                    .sliderRange(1.0, 15.0)
                    .visible(() -> this.bephax$placeMode.get() != SurroundPlaceMode.Meteor && this.bephax$mode() != SurroundPlaceMode.AirPlaceAll))
                .build()
        );
    }

    @Unique
    @EventHandler(
        priority = 200
    )
    private void bephax$onTickPre(Pre event) {
        if (BepSettings.debug() && this.bephax$looksThisTick > 1) {
            this.info("Surround: %d looks in one tick.", new Object[]{this.bephax$looksThisTick});
        }

        this.bephax$aimedThisTick = false;
        this.bephax$looksThisTick = 0;
        this.bephax$realPlacesThisTick = 0;
        this.bephax$windowTick++;
        if (this.bephax$protectRetry > 0) {
            this.bephax$protectRetry--;
        }

        if (this.isActive() && this.mc.player != null && this.mc.level != null) {
            this.bephax$protect();
            if (this.bephax$placeMode.get() != SurroundPlaceMode.Meteor) {
                if (this.bephax$pending != null && !this.mc.level.getBlockState(this.bephax$pending).canBeReplaced()) {
                    this.bephax$dropAim();
                }
            }
        } else {
            this.bephax$protectCrystal = null;
            this.bephax$placeWindow.clear();
            this.bephax$dropAim();
        }
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("TAIL")}
    )
    private void bephax$onDeactivate(CallbackInfo ci) {
        this.bephax$protectCrystal = null;
        this.bephax$protectRetry = 0;
        this.bephax$placeWindow.clear();
        this.bephax$dropAim();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
    }

    @ModifyExpressionValue(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/settings/Setting;get()Ljava/lang/Object;",
            ordinal = 0
        )},
        slice = {@Slice(
            from = @At(
                value = "FIELD",
                target = "Lmeteordevelopment/meteorclient/systems/modules/combat/Surround;airPlace:Lmeteordevelopment/meteorclient/settings/Setting;"
            )
        )}
    )
    private Object bephax$meteorAirPlace(Object airPlaceValue) {
        return (Boolean)airPlaceValue && this.bephax$mode() != SurroundPlaceMode.Grim;
    }

    @Redirect(
        method = {"onTick"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/InvUtils;findInHotbar(Ljava/util/function/Predicate;)Lmeteordevelopment/meteorclient/utils/player/FindItemResult;"
        )
    )
    private FindItemResult bephax$findBlock(Predicate<ItemStack> isGood) {
        FindItemResult hotbar = InvUtils.findInHotbar(isGood);
        if (this.bephax$placeMode.get() != SurroundPlaceMode.Meteor && BepSettings.deepSwap()) {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            if (hotbar.found() && deep.stagedSlot(this) != hotbar.slot()) {
                return hotbar;
            } else {
                int slot = deep.reach(this, isGood, 25, 20, true);
                return slot == -1 ? hotbar : new FindItemResult(slot, this.mc.player.getInventory().getItem(slot).getCount());
            }
        } else {
            return hotbar;
        }
    }

    @Redirect(
        method = {"place"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/world/BlockUtils;place(Lnet/minecraft/core/BlockPos;Lmeteordevelopment/meteorclient/utils/player/FindItemResult;ZIZZ)Z"
        ),
        remap = true
    )
    private boolean bephax$place(BlockPos pos, FindItemResult item, boolean rotateArg, int rotationPriority, boolean swingArg, boolean checkEntities) {
        SurroundPlaceMode mode = this.bephax$mode();
        return mode == SurroundPlaceMode.Meteor
            ? BlockUtils.place(pos, item, rotateArg, rotationPriority, swingArg, checkEntities)
            : this.bephax$grimPlace(pos, item, mode);
    }

    @Redirect(
        method = {"place"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
        ),
        remap = true
    )
    private List<Entity> bephax$queueProtect(ClientLevel world, Entity except, AABB box, Predicate<? super Entity> predicate) {
        if (this.bephax$protectCrystal != null) {
            return List.of();
        } else {
            for (Entity crystal : world.getEntities(except, box, predicate)) {
                if (!crystal.isRemoved() && (this.bephax$protectRetry <= 0 || crystal.getId() != this.bephax$protectedId)) {
                    this.bephax$protectCrystal = crystal;
                    break;
                }
            }

            return List.of();
        }
    }

    @Redirect(
        method = {"onTick"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/player/PlayerUtils;centerPlayer()V"
        )
    )
    private void bephax$keepOffCentre() {
        if (this.bephax$footprint == null || !(Boolean)this.bephax$footprint.get()) {
            PlayerUtils.centerPlayer();
        }
    }

    @Inject(
        method = {"onTick"},
        at = {@At("TAIL")}
    )
    private void bephax$footprintPlace(Pre event, CallbackInfo ci) {
        if (this.bephax$footprint == null || !(Boolean)this.bephax$footprint.get()) {
            return;
        }

        if (this.mc.player == null || this.mc.level == null || !this.mc.player.onGround()) {
            return;
        }

        AABB box = this.mc.player.getBoundingBox();
        int x0 = Mth.floor(box.minX + 1.0E-7);
        int x1 = Mth.floor(box.maxX - 1.0E-7);
        int z0 = Mth.floor(box.minZ + 1.0E-7);
        int z1 = Mth.floor(box.maxZ - 1.0E-7);
        if (x0 == x1 && z0 == z1) {
            return;
        }

        int feetY = Mth.floor(box.minY + 1.0E-7);
        List<Block> allowed = this.blocks.get();
        FindItemResult item = InvUtils.findInHotbar(stack -> allowed.contains(Block.byItem(stack.getItem())));
        if (!item.found()) {
            return;
        }

        int max = this.blocksPerTick.get();
        int placed = 0;
        int rows = (Boolean)this.doubleHeight.get() ? 2 : 1;

        for (int row = 0; row < rows; row++) {
            int y = feetY + row;

            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    for (Direction dir : BEPHAX$HORIZONTAL) {
                        int tx = x + dir.getStepX();
                        int tz = z + dir.getStepZ();
                        if (tx >= x0 && tx <= x1 && tz >= z0 && tz <= z1) {
                            continue;
                        }

                        if (this.bephax$mode() != SurroundPlaceMode.Meteor
                            && (this.bephax$windowBudget() <= 0 || this.bephax$realPlacesThisTick >= 1)) {
                            return;
                        }

                        BlockPos target = new BlockPos(tx, y, tz);
                        if (!this.mc.level.getBlockState(target).canBeReplaced()) {
                            continue;
                        }

                        if (this.place(target, item) && ++placed >= max) {
                            return;
                        }
                    }
                }
            }
        }
    }

    @Unique
    private void bephax$protect() {
        Entity crystal = this.bephax$protectCrystal;
        this.bephax$protectCrystal = null;
        if (crystal != null && !crystal.isRemoved() && this.mc.level.getEntity(crystal.getId()) == crystal) {
            if (VanillaCrystalAttack.canTarget(crystal)) {
                SwapManager swaps = SwapManager.getInstance();
                if (!swaps.isActionConflictTick() && !swaps.isAttackBlockedTick() && VanillaCrystalAttack.attack(crystal)) {
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    this.bephax$protectedId = crystal.getId();
                    this.bephax$protectRetry = 5;
                }
            } else if (!ActionInput.manualClick()) {
                float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), crystal.getBoundingBox().getCenter());
                RotationUtils rot = RotationUtils.getInstance();
                double speed = BepSettings.aimTurnSpeed();
                boolean claimed = Math.abs(Mth.wrapDegrees(aim[0] - rot.getServerYaw())) <= speed && Math.abs(aim[1] - rot.getServerPitch()) <= speed
                    ? rot.setRotationSilentInstant(this, 25, aim[0], aim[1])
                    : rot.setRotationSilentDirect(this, 25, aim[0], aim[1], speed);
                if (claimed) {
                    this.bephax$aimedThisTick = true;
                    this.bephax$looksThisTick++;
                    this.bephax$pending = null;
                }
            }
        }
    }

    @Unique
    private boolean bephax$grimPlace(BlockPos pos, FindItemResult item, SurroundPlaceMode mode) {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (item.found() && BlockUtils.canPlace(pos)) {
            ItemStack stack = item.isOffhand() ? this.mc.player.getOffhandItem() : this.mc.player.getInventory().getItem(item.slot());
            if (!(stack.getItem() instanceof BlockItem blockItem)) {
                return false;
            } else if (this.bephax$windowBudget() <= 0) {
                return false;
            } else {
                BlockState var11 = blockItem.getBlock().defaultBlockState();
                BlockHitResult support = PlacementUtils.getSupportHit(pos, 4.5, blockItem.getBlock());
                boolean exploit = mode == SurroundPlaceMode.AirPlaceAll || mode == SurroundPlaceMode.AirPlace && support == null;
                if (exploit) {
                    BlockHitResult hit = PlacementUtils.getAirPlaceHit(pos, 4.5);
                    if (hit != null) {
                        if (!this.bephax$hold(item)) {
                            return false;
                        }

                        if (AirPlaceExecutor.place(hit, pos, item.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, var11)) {
                            this.bephax$recordPlace();
                            return true;
                        }

                        return false;
                    }
                }

                if (support == null) {
                    return false;
                } else if (this.bephax$realPlacesThisTick >= 1) {
                    return false;
                } else {
                    if ((Boolean)this.rotate.get()) {
                        RotationUtils rot = RotationUtils.getInstance();
                        double tolerance = (Double)this.bephax$alignTolerance.get();
                        float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), support.getLocation());
                        // A rotation set in this tick only reaches the server at the end of it, after the
                        // interaction packet, so place on the look the server already holds: otherwise aim
                        // now and let a later tick place, once that look has been sent.
                        boolean serverAligned = Math.abs(Mth.wrapDegrees(aim[0] - rot.getServerYaw())) <= tolerance
                            && Math.abs(aim[1] - rot.getServerPitch()) <= tolerance;
                        if (!serverAligned) {
                            if (!this.bephax$aimedThisTick) {
                                if (!rot.setRotationSilentInstant(this, 25, aim[0], aim[1])) {
                                    return false;
                                }

                                this.bephax$pending = pos;
                                this.bephax$aimedThisTick = true;
                                this.bephax$looksThisTick++;
                            } else if (!pos.equals(this.bephax$pending)) {
                                return false;
                            }

                            return false;
                        }

                        // Claim the aim at our priority even when the look already fits, so a lower-priority
                        // owner cannot hold the rotation and leave the aligned placement waiting.
                        if (!rot.setRotationSilentInstant(this, 25, aim[0], aim[1]) || !rot.isAlignedFor(this, tolerance)) {
                            return false;
                        }
                    }

                    if (!this.bephax$hold(item)) {
                        return false;
                    } else {
                        InteractionHand hand = item.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                        if (!AirPlaceExecutor.silentPlace(support, pos, var11, hand, (Boolean)this.swing.get())) {
                            return false;
                        } else {
                            this.bephax$recordPlace();
                            this.bephax$realPlacesThisTick++;
                            this.bephax$pending = null;
                            return true;
                        }
                    }
                }
            }
        } else {
            return false;
        }
    }

    @Unique
    private SurroundPlaceMode bephax$mode() {
        return ((SurroundPlaceMode)this.bephax$placeMode.get()).effective(BepSettings.allowAirPlace());
    }

    @Unique
    private boolean bephax$hold(FindItemResult item) {
        if (item.isOffhand()) {
            return true;
        } else if (!item.isHotbar()) {
            return false;
        } else {
            return !BepSettings.swapEnabled() && item.slot() != ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot()
                ? false
                : SwapManager.getInstance().hold(this, item.slot(), 25, BepSettings.silentSwap(), 4);
        }
    }

    @Unique
    private int bephax$windowBudget() {
        while (!this.bephax$placeWindow.isEmpty()
            && this.bephax$placeWindow.peekFirst() <= this.bephax$windowTick - BEPHAX$PLACE_WINDOW_TICKS) {
            this.bephax$placeWindow.pollFirst();
        }

        return BEPHAX$PLACE_WINDOW_MAX - this.bephax$placeWindow.size();
    }

    @Unique
    private void bephax$recordPlace() {
        this.bephax$placeWindow.addLast(this.bephax$windowTick);
    }

    @Unique
    private void bephax$dropAim() {
        RotationUtils.getInstance().release(this);
        this.bephax$pending = null;
    }
}
