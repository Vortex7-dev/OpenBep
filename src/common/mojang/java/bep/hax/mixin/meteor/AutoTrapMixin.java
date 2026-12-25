package bep.hax.mixin.meteor;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.mixin.meteor.accessor.SettingAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import bep.hax.util.SurroundPlaceMode;
import bep.hax.util.printer.AirPlaceExecutor;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.AutoTrap;
import meteordevelopment.meteorclient.systems.modules.combat.AutoTrap.BottomMode;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {AutoTrap.class},
    remap = false
)
public abstract class AutoTrapMixin extends Module {
    @Shadow
    @Final
    private Setting<Double> placeRange;
    @Shadow
    @Final
    private Setting<Double> placeWallsRange;
    @Shadow
    @Final
    private Setting<Integer> delay;
    @Shadow
    @Final
    private Setting<Integer> blocksPerTick;
    @Shadow
    @Final
    private Setting<BottomMode> bottomPlacement;
    @Shadow
    @Final
    private Setting<Boolean> rotate;
    @Unique
    private static final double BEPHAX$REACH = 4.5;
    @Unique
    private static final int BEPHAX$STAGE_TICKS = 20;
    @Unique
    private static final int BEPHAX$RELEASE_TICKS = 2;
    @Unique
    private static final int BEPHAX$RETRY_TICKS = 6;
    @Unique
    private Setting<SurroundPlaceMode> bephax$placeMode;
    @Unique
    private Setting<Double> bephax$alignTolerance;
    @Unique
    private Setting<Boolean> bephax$waitForSentAim;
    @Unique
    private final Map<BlockPos, Integer> bephax$cooldown = new HashMap<>();
    @Unique
    private int bephax$tick;
    @Unique
    private BlockPos bephax$pending;
    @Unique
    private boolean bephax$aimedThisTick;
    @Unique
    private int bephax$realPlacesThisTick;

    public AutoTrapMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        bephax$overrideDefault(this.placeRange, 4.5);
        bephax$overrideDefault(this.placeWallsRange, 4.5);
        bephax$overrideDefault(this.delay, 0);
        bephax$overrideDefault(this.blocksPerTick, 4);
        bephax$overrideDefault(this.bottomPlacement, BottomMode.Full);
        SettingGroup sg = this.settings.createGroup("Grim Place");
        this.bephax$placeMode = sg.add(
            ((Builder)((Builder)((Builder)new Builder().name("place-mode"))
                        .description(
                            "Meteor: unchanged. Grim: aimed places on real faces, one per tick. AirPlace: Grim plus air placing where no face exists. AirPlaceAll: everything air-placed, fastest."
                        ))
                    .defaultValue(SurroundPlaceMode.AirPlaceAll))
                .build()
        );
        this.bephax$alignTolerance = sg.add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("align-tolerance"))
                        .description(
                            "Degrees of aim error tolerated before clicking a real face. Grim raytraces the whole block, so a loose value still lands and places sooner."
                        ))
                    .defaultValue(5.0)
                    .min(0.5)
                    .sliderRange(1.0, 15.0)
                    .visible(this::bephax$aimedMode))
                .build()
        );
        this.bephax$waitForSentAim = sg.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("wait-for-sent-aim"))
                            .description(
                                "Click a real face only after the look the server already received hits it, one tick later per block. Only needed where Grim cancels places; 2b2t does not."
                            ))
                        .defaultValue(false))
                    .visible(this::bephax$aimedMode))
                .build()
        );
    }

    @Unique
    private boolean bephax$aimedMode() {
        SurroundPlaceMode mode = this.bephax$mode();
        return mode == SurroundPlaceMode.Grim || mode == SurroundPlaceMode.AirPlace;
    }

    @Unique
    private SurroundPlaceMode bephax$mode() {
        return ((SurroundPlaceMode)this.bephax$placeMode.get()).effective(BepSettings.allowAirPlace());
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
    private void bephax$onTickPre(Pre event) {
        this.bephax$tick++;
        if ((this.bephax$tick & 63) == 0) {
            this.bephax$cooldown.values().removeIf(retryAt -> this.bephax$tick >= retryAt);
        }

        this.bephax$aimedThisTick = false;
        this.bephax$realPlacesThisTick = 0;
        if (this.isActive() && this.mc.player != null && this.mc.level != null) {
            if (this.bephax$placeMode.get() != SurroundPlaceMode.Meteor) {
                if (this.bephax$pending != null && !this.mc.level.getBlockState(this.bephax$pending).canBeReplaced()) {
                    this.bephax$dropAim();
                }
            }
        } else {
            this.bephax$dropAim();
        }
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("TAIL")}
    )
    private void bephax$onActivate(CallbackInfo ci) {
        this.bephax$cooldown.clear();
        this.bephax$dropAim();
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("TAIL")}
    )
    private void bephax$onDeactivate(CallbackInfo ci) {
        this.bephax$cooldown.clear();
        this.bephax$dropAim();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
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
                int slot = deep.reach(this, isGood, 35, 20, true);
                return slot == -1 ? hotbar : new FindItemResult(slot, this.mc.player.getInventory().getItem(slot).getCount());
            }
        } else {
            return hotbar;
        }
    }

    @Redirect(
        method = {"onTick"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/world/BlockUtils;place(Lnet/minecraft/core/BlockPos;Lmeteordevelopment/meteorclient/utils/player/FindItemResult;ZIZ)Z"
        ),
        remap = true
    )
    private boolean bephax$place(BlockPos pos, FindItemResult item, boolean rotateArg, int rotationPriority, boolean checkEntities) {
        SurroundPlaceMode mode = this.bephax$mode();
        return mode == SurroundPlaceMode.Meteor
            ? BlockUtils.place(pos, item, rotateArg, rotationPriority, checkEntities)
            : this.bephax$grimPlace(pos, item, mode);
    }

    @Unique
    private boolean bephax$grimPlace(BlockPos pos, FindItemResult item, SurroundPlaceMode mode) {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (item.found() && BlockUtils.canPlace(pos)) {
            Integer retryAt = this.bephax$cooldown.get(pos);
            if (retryAt != null && this.bephax$tick < retryAt) {
                return false;
            } else {
                ItemStack stack = item.isOffhand() ? this.mc.player.getOffhandItem() : this.mc.player.getInventory().getItem(item.slot());
                if (!(stack.getItem() instanceof BlockItem blockItem)) {
                    return false;
                } else {
                    BlockState placeState = blockItem.getBlock().defaultBlockState();
                    double reach = Math.min(4.5, this.mc.player.blockInteractionRange());
                    BlockHitResult support = PlacementUtils.getSupportHit(pos, reach, blockItem.getBlock());
                    boolean exploit = mode == SurroundPlaceMode.AirPlaceAll || mode == SurroundPlaceMode.AirPlace && support == null;
                    if (exploit) {
                        BlockHitResult hit = PlacementUtils.getAirPlaceHit(pos, reach);
                        if (hit != null) {
                            if (!this.bephax$hold(item)) {
                                return false;
                            }

                            if (!AirPlaceExecutor.place(hit, pos, item.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, placeState)) {
                                return false;
                            }

                            this.bephax$cooldown.put(pos, this.bephax$tick + 6);
                            return true;
                        }
                    }

                    if (support == null) {
                        return false;
                    } else if (this.bephax$realPlacesThisTick >= 1) {
                        return false;
                    } else {
                        if ((Boolean)this.rotate.get()) {
                            RotationUtils rot = RotationUtils.getInstance();
                            if (!this.bephax$aimedThisTick) {
                                float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), support.getLocation());
                                boolean claimed = BepSettings.snapPlaceAim()
                                    ? rot.setRotationSilentDirect(this, 35, aim[0], aim[1], BepSettings.aimTurnSpeed())
                                    : rot.setRotationSilent(this, 35, aim[0], aim[1], BepSettings.aimTurnSpeed());
                                if (!claimed) {
                                    return false;
                                }

                                this.bephax$pending = pos;
                                this.bephax$aimedThisTick = true;
                            } else if (!pos.equals(this.bephax$pending)) {
                                return false;
                            }

                            if (!rot.isRotating()
                                || !rot.isAlignedFor(this, (Double)this.bephax$alignTolerance.get())
                                || (Boolean)this.bephax$waitForSentAim.get() && !GrimUtils.sentAimHitsBlock(support.getBlockPos())) {
                                return false;
                            }
                        }

                        if (!this.bephax$hold(item)) {
                            return false;
                        } else {
                            InteractionHand hand = item.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                            if (!AirPlaceExecutor.silentPlace(support, pos, placeState, hand, true)) {
                                return false;
                            } else {
                                this.bephax$cooldown.put(pos, this.bephax$tick + 6);
                                this.bephax$realPlacesThisTick++;
                                this.bephax$pending = null;
                                return true;
                            }
                        }
                    }
                }
            }
        } else {
            return false;
        }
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
                : SwapManager.getInstance().hold(this, item.slot(), 35, BepSettings.silentSwap(), 2);
        }
    }

    @Unique
    private void bephax$dropAim() {
        RotationUtils.getInstance().release(this);
        this.bephax$pending = null;
    }
}
