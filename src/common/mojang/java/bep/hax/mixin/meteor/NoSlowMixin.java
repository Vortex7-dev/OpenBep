package bep.hax.mixin.meteor;

import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.InventoryManager;
import bep.hax.util.NoSlowConfigHolder;
import bep.hax.util.NoSlowItemPolicy;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.movement.NoSlow;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {NoSlow.class},
    remap = false
)
public abstract class NoSlowMixin {
    @Shadow
    @Final
    protected SettingGroup sgGeneral;
    @Shadow
    @Final
    private Setting<Boolean> items;
    @Unique
    private Setting<NoSlowConfigHolder.Mode> bephax$grimMode;
    @Unique
    private Setting<Boolean> bephax$grimWebBypass;
    @Unique
    private Setting<Boolean> bephax$strictMode;
    @Unique
    private Setting<Boolean> bephax$disableOnElytra;
    @Unique
    private Setting<Boolean> bephax$sprintWhileUsing;
    @Unique
    private Setting<Integer> bephax$unslowedTicks;
    @Unique
    private KeyMapping bephax$webAttackKey;
    @Unique
    private int bephax$dutyTick = 1;
    @Unique
    private boolean bephax$unslowed = false;

    public NoSlowMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void onInit(CallbackInfo ci) {
        this.bephax$grimMode = this.sgGeneral
            .add(
                new Builder<NoSlowConfigHolder.Mode>()
                    .name("grim-mode")
                    .description(
                        "Which generation of Grim to bypass. HandSwap and V3 are resynced by current Grim, so only DutyCycle still works on an up-to-date server."
                    )
                    .defaultValue(NoSlowConfigHolder.Mode.DutyCycle)
                    .onChanged(v -> NoSlowConfigHolder.setModeSetting(this.bephax$grimMode))
                    .build()
            );
        NoSlowConfigHolder.setModeSetting(this.bephax$grimMode);
        this.bephax$grimWebBypass = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("grim-web-bypass"))
                            .description("Automatically mine the cobweb you are looking at while inside it, using normal mining progress."))
                        .defaultValue(false))
                    .build()
            );
        this.bephax$strictMode = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("strict-mode"))
                                .description("Strict NCP bypass for ground slowdowns"))
                            .defaultValue(true))
                        .onChanged(v -> NoSlowConfigHolder.resetBedExperiment()))
                    .build()
            );
        this.bephax$disableOnElytra = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("disable-on-elytra"))
                            .description("Disables NoSlow while flying with an elytra"))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$unslowedTicks = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                        .name("unslowed-ticks"))
                                    .description(
                                        "Unslowed ticks between each slowed one. 1 is the only value Grim cannot flag; above that you rely on violation decay."
                                    ))
                                .defaultValue(1))
                            .range(1, 5)
                            .sliderRange(1, 5)
                            .onChanged(v -> NoSlowConfigHolder.resetBedExperiment()))
                        .visible(() -> this.bephax$grimMode.get() == NoSlowConfigHolder.Mode.DutyCycle))
                    .build()
            );
        this.bephax$sprintWhileUsing = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("sprint-while-using"))
                                .description(
                                    "Allow starting a sprint while using an item. Exempt in the pinned Grim check on native 26.2; translated versions may differ."
                                ))
                            .defaultValue(true))
                        .onChanged(v -> NoSlowConfigHolder.setSprintWhileUsingSetting(this.bephax$sprintWhileUsing)))
                    .build()
            );
        NoSlowConfigHolder.setSprintWhileUsingSetting(this.bephax$sprintWhileUsing);
        SettingGroup experimental = ((NoSlow)(Object)this).settings.createGroup("Experimental", false);
        Setting<Boolean> bed = experimental.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("experimental-bed-noslow"))
                            .description(
                                "Bed-top NoSlow experiment, unverified live. Requires native 26.2 protocol, DutyCycle, unslowed-ticks 1, strict-mode off and NoSlow alone."
                            ))
                        .defaultValue(false))
                    .onChanged(v -> NoSlowConfigHolder.resetBedExperiment()))
                .build()
        );
        Setting<Boolean> debug = experimental.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("experimental-bed-debug"))
                            .description(
                                "Log relative input, movement and eligibility, also with the experiment off. Rate limited; no coordinates or item identities."
                            ))
                        .defaultValue(false))
                    .onChanged(NoSlowConfigHolder::setBedDebugEnabled))
                .build()
        );
        NoSlowConfigHolder.configureBedExperiment(bed, debug, this.items, this.bephax$strictMode, this.bephax$unslowedTicks);
    }

    @Inject(
        method = {"onActivate"},
        at = {@At("HEAD")},
        require = 0
    )
    private void bephax$resetBedOnActivate(CallbackInfo ci) {
        this.bephax$releaseWebAttack();
        this.bephax$dutyTick = (Integer)this.bephax$unslowedTicks.get();
        this.bephax$unslowed = false;
        NoSlowConfigHolder.resetBedExperiment();
    }

    @Unique
    @EventHandler
    private void bephax$onDutyTick(Pre event) {
        NoSlow noSlow = (NoSlow)(Object)this;
        int span = (Integer)this.bephax$unslowedTicks.get();
        if (MeteorClient.mc.player != null
            && noSlow.isActive()
            && this.bephax$grimMode.get() == NoSlowConfigHolder.Mode.DutyCycle
            && MeteorClient.mc.player.isUsingItem()) {
            this.bephax$unslowed = this.bephax$dutyTick < span;
            this.bephax$dutyTick = this.bephax$dutyTick >= span ? 0 : this.bephax$dutyTick + 1;
        } else {
            this.bephax$dutyTick = span;
            this.bephax$unslowed = false;
        }
    }

    @Inject(
        method = {"items"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void bephax$items(CallbackInfoReturnable<Boolean> cir) {
        int bedDecision = NoSlowConfigHolder.bedInputDecision();
        if (bedDecision < 0) {
            this.bephax$dutyTick = 0;
            this.bephax$unslowed = false;
        }

        if (!NoSlowItemPolicy.permitsOverride(
            MeteorClient.mc.player != null && MeteorClient.mc.player.isFallFlying(),
            (Boolean)this.bephax$disableOnElytra.get(),
            this.bephax$grimMode.get() == NoSlowConfigHolder.Mode.DutyCycle,
            MeteorClient.mc.player != null && MeteorClient.mc.player.isUsingItem(),
            this.bephax$unslowed,
            bedDecision
        )) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
        method = {"onPreTick"},
        at = {@At("HEAD")},
        require = 1
    )
    private void bephax$onPreTick(Pre event, CallbackInfo ci) {
        this.bephax$releaseWebAttack();
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && MeteorClient.mc.gameMode != null) {
            NoSlow noSlow = (NoSlow)(Object)this;
            if (noSlow.isActive()) {
                if (!(Boolean)this.bephax$disableOnElytra.get() || !MeteorClient.mc.player.isFallFlying()) {
                    NoSlowConfigHolder.Mode mode = (NoSlowConfigHolder.Mode)this.bephax$grimMode.get();
                    if (mode == NoSlowConfigHolder.Mode.HandSwap && MeteorClient.mc.player.isUsingItem() && !MeteorClient.mc.player.isShiftKeyDown()) {
                        if (MeteorClient.mc.player.getUsedItemHand() == InteractionHand.OFF_HAND
                            && this.bephax$checkStack(MeteorClient.mc.player.getMainHandItem())) {
                            this.bephax$claimHand(InteractionHand.MAIN_HAND);
                        } else if (this.bephax$checkStack(MeteorClient.mc.player.getOffhandItem())) {
                            this.bephax$claimHand(InteractionHand.OFF_HAND);
                        }
                    }

                    if (mode == NoSlowConfigHolder.Mode.V3
                        && MeteorClient.mc.player.isUsingItem()
                        && !MeteorClient.mc.player.isShiftKeyDown()
                        && MeteorClient.mc.player.getUsedItemHand() == InteractionHand.OFF_HAND) {
                        this.bephax$claimHand(InteractionHand.MAIN_HAND);
                    }

                    if (mode != NoSlowConfigHolder.Mode.None
                        && (Boolean)this.bephax$grimWebBypass.get()
                        && MeteorClient.mc.player.isAlive()
                        && !MeteorClient.mc.player.isUsingItem()
                        && MeteorClient.mc.gui.screen() == null
                        && !MeteorClient.mc.options.keyUse.isDown()
                        && !MeteorClient.mc.options.keyAttack.isDown()
                        && MeteorClient.mc.getCameraEntity() == MeteorClient.mc.player) {
                        if (MeteorClient.mc.player.raycastHitResult(1.0F, MeteorClient.mc.player) instanceof BlockHitResult hit
                            && hit.getType() == Type.BLOCK) {
                            if (MeteorClient.mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof WebBlock) {
                                if (MeteorClient.mc.player.getBoundingBox().intersects(new AABB(hit.getBlockPos()))) {
                                    this.bephax$webAttackKey = MeteorClient.mc.options.keyAttack;
                                    this.bephax$webAttackKey.setDown(true);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Unique
    @EventHandler
    private void bephax$afterWebTick(Post event) {
        this.bephax$releaseWebAttack();
    }

    @Unique
    @EventHandler
    private void bephax$leaveWebWorld(GameLeftEvent event) {
        this.bephax$releaseWebAttack();
    }

    public void onDeactivate() {
        this.bephax$releaseWebAttack();
        NoSlowConfigHolder.resetBedExperiment();
    }

    @Unique
    private void bephax$claimHand(InteractionHand hand) {
        float sentYaw = RotationUtils.getInstance().getSentYaw();
        float sentPitch = RotationUtils.getInstance().getSentPitch();
        BlockStatePredictionHandler prediction = MeteorClient.mc.level.getBlockStatePredictionHandler().startPredicting();

        try {
            MeteorClient.mc.getConnection().send(new ServerboundUseItemPacket(hand, prediction.currentSequence(), sentYaw, sentPitch));
        } catch (Throwable failure) {
            if (prediction != null) {
                try {
                    prediction.close();
                } catch (Throwable closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }

            throw failure;
        }

        if (prediction != null) {
            prediction.close();
        }
    }

    @Unique
    private boolean bephax$checkStack(ItemStack stack) {
        return !stack.getComponents().has(DataComponents.FOOD)
            && stack.getItem() != Items.BOW
            && stack.getItem() != Items.CROSSBOW
            && stack.getItem() != Items.SHIELD;
    }

    @Unique
    private void bephax$releaseWebAttack() {
        if (this.bephax$webAttackKey != null) {
            this.bephax$webAttackKey.setDown(Input.isPressed(this.bephax$webAttackKey));
            this.bephax$webAttackKey = null;
        }
    }

    @Unique
    private boolean bephax$checkSlowed() {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            NoSlowConfigHolder.Mode mode = (NoSlowConfigHolder.Mode)this.bephax$grimMode.get();
            return mode == NoSlowConfigHolder.Mode.V3 && !this.bephax$checkGrimNew()
                ? false
                : !MeteorClient.mc.player.isHandsBusy()
                    && !MeteorClient.mc.player.isShiftKeyDown()
                    && (
                        MeteorClient.mc.player.isUsingItem()
                            || MeteorClient.mc.player.isBlocking() && mode != NoSlowConfigHolder.Mode.V3 && mode != NoSlowConfigHolder.Mode.HandSwap
                    );
        }
    }

    @Unique
    private boolean bephax$checkGrimNew() {
        return MeteorClient.mc.player == null
            ? true
            : !MeteorClient.mc.player.isShiftKeyDown()
                && !MeteorClient.mc.player.isVisuallyCrawling()
                && !MeteorClient.mc.player.isHandsBusy()
                && (
                    MeteorClient.mc.player.getUseItemRemainingTicks() < 5
                        || MeteorClient.mc.player.getTicksUsingItem() > 1 && MeteorClient.mc.player.getTicksUsingItem() % 2 != 0
                );
    }

    @Unique
    @EventHandler
    private void onPacketSend(Send event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            NoSlow noSlow = (NoSlow)(Object)this;
            if (noSlow.isActive()) {
                if (!(Boolean)this.bephax$disableOnElytra.get() || !MeteorClient.mc.player.isFallFlying()) {
                    if ((Boolean)this.bephax$strictMode.get() && event.packet instanceof ServerboundMovePlayerPacket packet) {
                        if (!packet.hasPosition()) {
                            return;
                        }

                        if (!this.bephax$checkSlowed()) {
                            return;
                        }

                        if (SwapManager.getInstance().isForeignSession(this, Integer.MIN_VALUE)) {
                            return;
                        }

                        InventoryManager.getInstance().setSlotForced(((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot());
                    }
                }
            }
        }
    }
}
