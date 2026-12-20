package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.MiningManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.PlacementUtils;
import bep.hax.util.PushOutOfBlocksEvent;
import bep.hax.util.RotationUtils;
import java.util.ArrayDeque;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class Phase extends Module {
    private final SettingGroup sgPearl = this.settings.createGroup("Pearl");
    private final Setting<Integer> pitch = this.sgPearl
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("pitch")).description("The pitch angle to throw pearls.")).defaultValue(83)).range(70, 90).build()
        );
    private final Setting<Boolean> swapAlternative = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("swap-alternative"))
                        .description("Allows main-inventory pearls using a paced swap into the hotbar, restored after the throw."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> attack = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("attack"))
                        .description("Attacks entities in the way of the pearl phase."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> swing = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("swing"))
                        .description("Swings the hand when throwing pearls."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> instantRotation = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("instant-rotation"))
                        .description("Throw at the next tick's action phase with a single flick instead of turning over a few ticks."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> selfFill = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("self-fill"))
                        .description("Automatically fills blocks you are phasing on."))
                    .defaultValue(false))
                .build()
        );
    private static final int PEARL_ALIGN_TIMEOUT = 8;
    private static final int PEARL_RELEASE_TICKS = 4;
    private static final double PEARL_TURN_SPEED = 360.0;
    private static final double PEARL_ALIGN_EPS = 2.0;
    private int pearlTicks = -1;
    private int pearlSlot = -1;
    private boolean pearlDeep;
    private int pearlSourceSlot = -1;
    private int pearlStageTick = Integer.MIN_VALUE;
    private boolean pearlPrepared;
    private boolean pearlFramesPrepared;
    private boolean pearlFramesQueued;
    private final ArrayDeque<ItemFrame> pearlFrames = new ArrayDeque<>();
    private boolean pearlScaffoldingPrepared;
    private boolean pearlPreparationFailed;
    private boolean pearlThrown;
    private boolean awaitingUse;
    private boolean pearlUseSent;
    private ServerboundPlayerActionPacket pendingStart;
    private boolean pearlStartSent;
    private Object pearlPlayer;
    private Object pearlLevel;
    private Object pearlConnection;
    private boolean pearlClickBlocked;
    private float pearlYaw;

    public Phase() {
        super(Bep.CATEGORY, "phase", "Phases through solid blocks with an ender pearl throw.");
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.beginPearlPhase()) {
                this.toggle();
            }
        } else {
            this.toggle();
        }
    }

    public void onDeactivate() {
        DeepSwapManager.getInstance().restoreNow(this);
        if (this.pearlTicks >= 0) {
            this.endPearlPhase();
        }
    }

    @EventHandler(
        priority = 100
    )
    private void onTick(Pre event) {
        if (this.mc.player != null
            && this.mc.level != null
            && this.mc.gameMode != null
            && this.mc.player.isAlive()
            && this.pearlPlayer == this.mc.player
            && this.pearlLevel == this.mc.level
            && this.pearlConnection == this.mc.getConnection()) {
            if (this.pearlTicks >= 0) {
                this.tickPearlPhase();
            }
        } else {
            if (this.pearlTicks >= 0) {
                this.endPearlPhase();
                this.toggle();
            }
        }
    }

    @EventHandler
    private void onPostTick(Post event) {
        if (this.pearlThrown) {
            this.endPearlPhase();
            this.toggle();
        }
    }

    @EventHandler
    private void onSent(Sent event) {
        if (this.awaitingUse && event.packet instanceof ServerboundUseItemPacket) {
            this.pearlUseSent = true;
        }

        if (event.packet == this.pendingStart) {
            this.pearlStartSent = true;
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.endPearlPhase();
        if (this.isActive()) {
            this.toggle();
        }
    }

    @EventHandler
    private void onPushOutOfBlocks(PushOutOfBlocksEvent event) {
        if (this.pearlTicks >= 0) {
            event.cancel();
        }
    }

    private boolean beginPearlPhase() {
        int slot = PlacementUtils.getEnderPearlSlot();
        if (slot == -1) {
            this.error("No ender pearl in the inventory.", new Object[0]);
            return false;
        } else if (this.mc.player.getCooldowns().isOnCooldown(Items.ENDER_PEARL.getDefaultInstance())) {
            this.error("Ender pearl still on cooldown.", new Object[0]);
            return false;
        } else {
            boolean inventoryPearl = slot >= 9 && slot < 36;
            boolean deep = inventoryPearl && ((Boolean)this.swapAlternative.get() || DeepSwapManager.getInstance().enabled());
            if (inventoryPearl && !deep) {
                this.error("The pearl is out of the hotbar - turn on swap-alternative or deep swap.", new Object[0]);
                return false;
            } else if (!deep || this.mc.player.containerMenu == this.mc.player.inventoryMenu && this.mc.player.containerMenu.getCarried().isEmpty()) {
                Vec3 pearlTargetVec = new Vec3(
                    Math.floor(this.mc.player.getX()) + 0.5, 0.0, Math.floor(this.mc.player.getZ()) + 0.5
                );
                float[] rotations = RotationUtils.getRotationsTo(this.mc.player.getEyePosition(), pearlTargetVec);
                this.pearlYaw = rotations[0] + 180.0F;
                this.pearlSlot = slot;
                this.pearlDeep = deep;
                this.pearlSourceSlot = deep ? slot : -1;
                this.pearlStageTick = Integer.MIN_VALUE;
                this.pearlPrepared = false;
                this.pearlFramesPrepared = false;
                this.pearlFramesQueued = false;
                this.pearlFrames.clear();
                this.pearlScaffoldingPrepared = false;
                this.pearlPreparationFailed = false;
                this.pearlThrown = false;
                this.pearlClickBlocked = false;
                this.pearlPlayer = this.mc.player;
                this.pearlLevel = this.mc.level;
                this.pearlConnection = this.mc.getConnection();
                if (deep) {
                    this.pearlSlot = -1;
                }

                this.pearlTicks = 0;
                return true;
            } else {
                this.error("Close the open container before phasing.", new Object[0]);
                return false;
            }
        }
    }

    private boolean preparePearlThrow() {
        if (this.pearlPrepared) {
            return true;
        } else if (this.pearlSlot != -1 && !this.mc.player.isUsingItem() && !SwapManager.getInstance().isActionConflictTick()) {
            if ((Boolean)this.attack.get()) {
                if (!this.pearlFramesPrepared) {
                    if (this.handlePearlAttacks()) {
                        return false;
                    }

                    this.pearlFramesPrepared = true;
                }

                if (!this.pearlScaffoldingPrepared && !this.prepareScaffolding()) {
                    return false;
                }
            }

            this.pearlPrepared = true;
            this.pearlTicks = 0;
            if ((Boolean)this.selfFill.get()) {
                this.handleSelfFill(this.pearlYaw);
                return false;
            } else {
                return true;
            }
        } else {
            return false;
        }
    }

    private boolean assertPearlAim() {
        if (!this.canAim()) {
            return false;
        } else {
            RotationUtils rot = RotationUtils.getInstance();
            return this.instantRotation.get()
                ? rot.setRotationSilentInstant(this, 40, this.pearlYaw, ((Integer)this.pitch.get()).intValue())
                : rot.setRotationSilent(this, 40, this.pearlYaw, ((Integer)this.pitch.get()).intValue(), 360.0);
        }
    }

    private void tickPearlPhase() {
        RotationUtils rot = RotationUtils.getInstance();
        if (!this.pearlThrown) {
            if (this.canAim()) {
                if (this.pearlDeep) {
                    this.pearlSlot = this.reachPearl();
                }

                if (this.preparePearlThrow() && this.assertPearlAim() && rot.isRotating() && rot.isAlignedFor(this, 2.0) && this.throwPearl()) {
                    this.pearlThrown = true;
                    return;
                }
            } else {
                rot.clearRotations(this);
            }

            if (this.pearlPreparationFailed) {
                this.endPearlPhase();
                this.toggle();
            } else if (++this.pearlTicks > 8) {
                this.error(timeoutReason(this.mc.player.isUsingItem(), this.pearlClickBlocked), new Object[0]);
                this.endPearlPhase();
                this.toggle();
            }
        }
    }

    private boolean canAim() {
        return this.mc.player != null
            && movementAllowsAim(this.mc.player.isFallFlying(), this.mc.player.isSwimming(), this.mc.player.isPassenger());
    }

    static boolean movementAllowsAim(boolean gliding, boolean swimming, boolean passenger) {
        return !gliding && !swimming && !passenger;
    }

    static String timeoutReason(boolean usingItem, boolean clickBlocked) {
        if (usingItem) {
            return "Could not throw the pearl while you are using an item - release the use key and phase again.";
        } else {
            return clickBlocked
                ? "Could not swap to the pearl - a held movement or sneak key blocks the inventory swap (the server cancels inventory clicks sent while moving) - release the keys for a tick."
                : "Could not line up the pearl throw - gliding, swimming or riding leaves no consistent rotation.";
        }
    }

    private int reachPearl() {
        DeepSwapManager deep = DeepSwapManager.getInstance();
        int staged = deep.stagedSlot(this);
        if (staged >= 0 && this.mc.player.getInventory().getItem(staged).is(Items.ENDER_PEARL)) {
            deep.scheduleRestore(this, 4);
            this.pearlClickBlocked = false;
            return this.mc.player.tickCount == this.pearlStageTick ? -1 : staged;
        } else {
            this.pearlClickBlocked = true;
            if (this.pearlSourceSlot >= 0
                && this.mc.player.getInventory().getItem(this.pearlSourceSlot).is(Items.ENDER_PEARL)
                && deep.stage(this, this.pearlSourceSlot, 40, 4, true, -1)) {
                this.pearlStageTick = this.mc.player.tickCount;
            }

            return -1;
        }
    }

    private boolean throwPearl() {
        if (!this.canAim()) {
            return false;
        } else if (this.pearlSlot >= 0 && this.mc.player.getInventory().getItem(this.pearlSlot).is(Items.ENDER_PEARL)) {
            SwapManager swaps = SwapManager.getInstance();
            if (!this.mc.player.isUsingItem() && !swaps.isActionConflictTick()) {
                this.pearlClickBlocked = false;
                InteractionHand hand = this.pearlSlot == 40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (hand != InteractionHand.MAIN_HAND
                    || swaps.hold(this, this.pearlSlot, 40, false, 4)
                        && swaps.getServerSlot() == ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot()) {
                    this.pearlUseSent = false;
                    this.awaitingUse = true;

                    InteractionResult result;
                    try {
                        result = this.mc.gameMode.useItem(this.mc.player, hand);
                    } finally {
                        this.awaitingUse = false;
                    }

                    if (this.pearlUseSent && result.consumesAction()) {
                        if ((Boolean)this.swing.get()) {
                            this.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        } else {
                            this.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        }

                        return true;
                    } else {
                        this.error(
                            this.pearlUseSent ? "The pearl was not thrown - it is still on cooldown." : "The pearl use was cancelled before transmission.",
                            new Object[0]
                        );
                        this.pearlPreparationFailed = true;
                        return false;
                    }
                } else {
                    return false;
                }
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private void endPearlPhase() {
        this.pearlTicks = -1;
        this.pearlSlot = -1;
        this.pearlDeep = false;
        this.pearlSourceSlot = -1;
        this.pearlStageTick = Integer.MIN_VALUE;
        this.pearlPrepared = false;
        this.pearlFramesPrepared = false;
        this.pearlFramesQueued = false;
        this.pearlFrames.clear();
        this.pearlScaffoldingPrepared = false;
        this.pearlPreparationFailed = false;
        this.pearlThrown = false;
        this.awaitingUse = false;
        this.pearlUseSent = false;
        this.pendingStart = null;
        this.pearlStartSent = false;
        this.pearlPlayer = null;
        this.pearlLevel = null;
        this.pearlConnection = null;
        this.pearlClickBlocked = false;
        RotationUtils.getInstance().release(this);
    }

    private boolean handlePearlAttacks() {
        if (!this.pearlFramesQueued) {
            this.pearlFramesQueued = true;
            if (this.mc.player.pick(3.0, 1.0F, false) instanceof BlockHitResult hitResult) {
                AABB searchBox = new AABB(hitResult.getBlockPos()).inflate(0.2);

                for (Entity entity : this.mc.level.getEntities(null, searchBox)) {
                    if (entity instanceof ItemFrame frame) {
                        this.pearlFrames.add(frame);
                    }
                }
            }
        }

        ItemFrame frame;
        while ((frame = this.pearlFrames.poll()) != null) {
            if (!frame.isRemoved() && this.mc.level.getEntity(frame.getId()) == frame) {
                this.mc.gameMode.attack(this.mc.player, frame);
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                this.pearlTicks = 0;
                return true;
            }
        }

        return false;
    }

    private boolean prepareScaffolding() {
        BlockPos pos = this.mc.player.blockPosition();
        BlockState state = this.mc.level.getBlockState(pos);
        if (!(state.getBlock() instanceof ScaffoldingBlock)) {
            this.pearlScaffoldingPrepared = true;
            return true;
        } else if (this.mc.player.blockActionRestricted(this.mc.level, pos, this.mc.gameMode.getPlayerMode())
            || state.getDestroyProgress(this.mc.player, this.mc.level, pos) < 1.0F) {
            this.failScaffolding();
            return false;
        } else if (!MiningManager.get().beginPacket(this, pos)) {
            return false;
        } else if (!this.breakScaffolding(pos, Direction.UP)) {
            this.failScaffolding();
            return false;
        } else {
            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            this.pearlScaffoldingPrepared = true;
            return false;
        }
    }

    private boolean breakScaffolding(BlockPos pos, Direction face) {
        try {
            BlockStatePredictionHandler prediction = this.mc.level.getBlockStatePredictionHandler().startPredicting();

            boolean var13;
            label93: {
                try {
                    this.pendingStart = new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK, pos, face, prediction.currentSequence());
                    this.pearlStartSent = false;
                    this.mc.getConnection().send(this.pendingStart);
                    if (!this.pearlStartSent) {
                        var13 = false;
                        break label93;
                    }

                    this.mc.gameMode.destroyBlock(pos);
                    var13 = true;
                } catch (Throwable var11) {
                    if (prediction != null) {
                        try {
                            prediction.close();
                        } catch (Throwable var10) {
                            var11.addSuppressed(var10);
                        }
                    }

                    throw var11;
                }

                if (prediction != null) {
                    prediction.close();
                }

                return var13;
            }

            if (prediction != null) {
                prediction.close();
            }

            return var13;
        } finally {
            this.pendingStart = null;
            MiningManager.get().endPacket(this, pos);
        }
    }

    private void failScaffolding() {
        this.error("Could not break the targeted scaffolding before throwing the pearl.", new Object[0]);
        this.pearlPreparationFailed = true;
    }

    private void handleSelfFill(float yaw) {
        float yaw1 = yaw % 360.0F;
        if (yaw1 < 0.0F) {
            yaw1 += 360.0F;
        }

        BlockPos blockPos = this.mc.player.blockPosition();
        if (yaw1 >= 22.5 && yaw1 < 67.5) {
            blockPos = blockPos.south().west();
        } else if (yaw1 >= 67.5 && yaw1 < 112.5) {
            blockPos = blockPos.west();
        } else if (yaw1 >= 112.5 && yaw1 < 157.5) {
            blockPos = blockPos.north().west();
        } else if (yaw1 >= 157.5 && yaw1 < 202.5) {
            blockPos = blockPos.north();
        } else if (yaw1 >= 202.5 && yaw1 < 247.5) {
            blockPos = blockPos.north().east();
        } else if (yaw1 >= 247.5 && yaw1 < 292.5) {
            blockPos = blockPos.east();
        } else if (yaw1 >= 292.5 && yaw1 < 337.5) {
            blockPos = blockPos.south().east();
        } else {
            blockPos = blockPos.south();
        }

        FindItemResult resistantBlock = PlacementUtils.findResistantBlock();
        if (resistantBlock.found() && blockPos != null && !this.mc.level.getBlockState(blockPos.below()).canBeReplaced()) {
            PlacementUtils.placeBlock(blockPos, true, true, true);
        }
    }
}
