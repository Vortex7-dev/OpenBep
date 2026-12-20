package bep.hax.modules.macro;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalBlock;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.ChatInteraction;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.MenuRevision;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.InteractionResult.SwingSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class MacroPlayer extends Module {
    private volatile AnvilMenu renameMenu;
    private volatile MenuRevision renameRevision;
    private String renameText;
    private long renameStarted;
    private Object renameConnection;
    private static final long RENAME_TIMEOUT = 5000000000L;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgSafety = this.settings.createGroup("Safety");
    private final SettingGroup sgRealism = this.settings.createGroup("Realism");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<String> macroName = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("macro-name")).description("Name of the macro file to play.")).defaultValue("macro")).build());
    private final Setting<Boolean> loop = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("loop"))
                        .description("Loop playback when reaching the end."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> loopDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("loop-delay"))
                        .description("Ticks to wait between loops."))
                    .defaultValue(20))
                .min(0)
                .sliderMax(200)
                .build()
        );
    private final Setting<Boolean> skipIdle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("skip-idle"))
                        .description(
                            "Plays faster by dropping the recording's idle ticks: nothing pressed or sent and nothing moving. Pauses the world ended (a push, a teleport, a screen opening while screen-verify is off) are kept, and container clicks stay as far apart as recorded or container-click-delay, whichever is less."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> screenVerify = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("screen-verify"))
                        .description("Verify correct screen is open before GUI clicks."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> screenWaitTicks = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("screen-wait-ticks"))
                        .description("Max ticks to wait for expected screen to appear."))
                    .defaultValue(20))
                .min(1)
                .sliderMax(100)
                .build()
        );
    private final Setting<Double> positionTolerance = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("position-tolerance"))
                    .description("Max position drift in blocks before stopping playback."))
                .defaultValue(2.0)
                .min(0.5)
                .sliderMax(10.0)
                .build()
        );
    private final Setting<Boolean> stopOnDeath = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("stop-on-death"))
                        .description("Stop playback when the player dies."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> requireNearOrigin = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("require-near-origin"))
                        .description("Require being near the recording origin to start playback."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> baritoneToOrigin = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("baritone-to-origin"))
                            .description("Use Baritone to walk to the recording origin before each playback cycle."))
                        .defaultValue(false))
                    .visible(this.requireNearOrigin::get))
                .build()
        );
    private final Setting<Double> originRadius = this.sgSafety
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("origin-radius"))
                        .description("Max distance from origin to allow starting without Baritone."))
                    .defaultValue(3.0)
                    .min(0.5)
                    .sliderMax(10.0)
                    .visible(() -> (Boolean)this.requireNearOrigin.get() && !(Boolean)this.baritoneToOrigin.get()))
                .build()
        );
    private final Setting<Boolean> rotationJitter = this.sgRealism
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("rotation-jitter"))
                        .description("Add slight random jitter to rotations."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> jitterAmount = this.sgRealism
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("jitter-amount"))
                        .description("Max degrees of random rotation jitter."))
                    .defaultValue(0.5)
                    .min(0.1)
                    .sliderMax(3.0)
                    .visible(this.rotationJitter::get))
                .build()
        );
    private final Setting<Boolean> renderOrigin = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-origin"))
                        .description("Render the recording origin position in the world."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<SettingColor> originColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("origin-color"))
                        .description("Color of the origin marker."))
                    .defaultValue(new SettingColor(0, 255, 0, 100))
                    .visible(this.renderOrigin::get))
                .build()
        );
    private final Setting<SettingColor> originLineColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("origin-line-color"))
                        .description("Line color of the origin marker."))
                    .defaultValue(new SettingColor(0, 255, 0, 255))
                    .visible(this.renderOrigin::get))
                .build()
        );
    private MacroFile macroFile;
    private int[] played;
    private int[] recordedTicks;
    private MacroPlayer.State state;
    private int currentFrame;
    private int loopCount;
    private int delayCounter;
    private boolean waitingForScreen;
    private int screenWaitCounter;
    private boolean keysOverridden;
    private int currentAction;
    private Entity lastInteractAt;
    private int lastInteractAtFrame = -1;
    private int lastInteractAtAction = -1;
    private boolean frameStarted;
    private int inputWaitCounter;
    private final MacroMenuTracker menuTracker = new MacroMenuTracker();
    private final MacroMenuIdentity.Bindings menuBindings = new MacroMenuIdentity.Bindings();
    private final MacroGuiSession guiSession = MacroGuiSession.shared();
    private Object playbackWorld;
    private Object playbackPlayer;
    private ItemStack expectedCursor;
    private MacroAction.Type dispatchingType;
    private Packet<?> dispatchedPacket;
    private int dispatchedPackets;
    private int lastGuiRecordedTick;
    private int lastGuiTick;
    private boolean replaysUse;
    private int pathingTicks;
    private int fineTicks;
    private static final double FINE_POS_TOLERANCE = 0.15;
    private static final int FINE_POS_TIMEOUT = 100;

    public MacroPlayer() {
        super(Bep.CATEGORY, "macro-player", "Plays back recorded macro files.");
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.level != null) {
            this.macroFile = MacroFileManager.load((String)this.macroName.get());
            if (this.macroFile != null && !this.macroFile.frames.isEmpty()) {
                this.played = MacroPlaybackRules.playedFrames(this.macroFile.frames, (Boolean)this.skipIdle.get(), (Boolean)this.screenVerify.get());
                this.recordedTicks = MacroPlaybackRules.recordedTicks(this.macroFile.frames);
                this.replaysUse = MacroPlaybackRules.replaysUse(this.macroFile.frames);
                this.currentFrame = 0;
                this.lastInteractAt = null;
                this.loopCount = 0;
                this.delayCounter = 0;
                this.waitingForScreen = false;
                this.screenWaitCounter = 0;
                this.resetActions();
                this.playbackWorld = this.mc.level;
                this.playbackPlayer = this.mc.player;
                if ((Boolean)this.requireNearOrigin.get() && (Boolean)this.baritoneToOrigin.get()) {
                    this.beginBaritoneToOrigin();
                } else if ((Boolean)this.requireNearOrigin.get()) {
                    double dist = this.getDistanceToOriginXZ();
                    if (dist > (Double)this.originRadius.get()) {
                        this.error("Too far from recording origin (%.1f blocks). Move closer to start.", new Object[]{dist});
                        this.toggle();
                        return;
                    }

                    this.state = MacroPlayer.State.PLAYING;
                    this.info("Playing macro: %s (%s ticks)", new Object[]{this.macroFile.name, this.played.length});
                } else {
                    this.state = MacroPlayer.State.PLAYING;
                    this.info("Playing macro: %s (%s ticks)", new Object[]{this.macroFile.name, this.played.length});
                }
            } else {
                this.error("Failed to load macro: %s.json", new Object[]{this.macroName.get()});
                this.toggle();
            }
        } else {
            this.toggle();
        }
    }

    public void onDeactivate() {
        if (this.state == MacroPlayer.State.BARITONE_PATHING) {
            this.cancelBaritone();
        }

        this.releaseAllKeys();
        this.macroFile = null;
        this.played = null;
        this.recordedTicks = null;
        this.state = null;
        this.resetActions();
        this.playbackWorld = null;
        this.playbackPlayer = null;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && this.macroFile != null && this.state != null) {
            if (this.mc.level != this.playbackWorld) {
                this.error("World changed, stopping playback.", new Object[0]);
                this.toggle();
            } else if (this.mc.player != this.playbackPlayer) {
                this.playbackPlayer = this.mc.player;
                this.restartAfterRespawn();
            } else {
                this.menuTracker.tick();
                if ((Boolean)this.stopOnDeath.get() && this.mc.player.isDeadOrDying()) {
                    this.error("Player died, stopping playback.", new Object[0]);
                    this.toggle();
                } else if (this.mc.player.isDeadOrDying()) {
                    this.releaseAllKeys();
                    this.resetActions();
                } else {
                    this.guiSession.tick(this.mc.player.containerMenu);
                    switch (this.state) {
                        case BARITONE_PATHING:
                            this.tickBaritonePathing();
                            break;
                        case FINE_POSITIONING:
                            this.tickFinePositioning();
                            break;
                        case PLAYING:
                            this.tickPlaying();
                            break;
                        case LOOP_DELAY:
                            this.tickLoopDelay();
                    }
                }
            }
        }
    }

    private void restartAfterRespawn() {
        if (this.state == MacroPlayer.State.BARITONE_PATHING) {
            this.cancelBaritone();
        }

        this.releaseAllKeys();
        this.resetActions();
        if (!(Boolean)this.stopOnDeath.get() && (Boolean)this.loop.get()) {
            this.info("Player respawned, restarting the macro.", new Object[0]);
            this.state = MacroPlayer.State.LOOP_DELAY;
            this.delayCounter = 0;
        } else {
            this.error("Player respawned, stopping playback.", new Object[0]);
            this.toggle();
        }
    }

    private void beginBaritoneToOrigin() {
        if (!this.isBaritoneAvailable()) {
            this.error("Baritone is not installed. Cannot path to origin.", new Object[0]);
            this.toggle();
        } else {
            double dist = this.getDistanceToOriginXZ();
            this.pathingTicks = 0;
            this.fineTicks = 0;
            if (dist < 1.5) {
                this.state = MacroPlayer.State.FINE_POSITIONING;
            } else {
                if (this.startBaritoneToOrigin()) {
                    this.state = MacroPlayer.State.BARITONE_PATHING;
                    this.info("Pathing to origin (%.1f blocks away)...", new Object[]{dist});
                } else {
                    this.error("Failed to start Baritone pathing.", new Object[0]);
                    this.toggle();
                }
            }
        }
    }

    private void tickBaritonePathing() {
        if (MacroPlaybackRules.baritoneSettled(++this.pathingTicks, this.isBaritonePathing(), this.isBaritoneGoalActive())) {
            this.cancelBaritone();
            if (this.getDistanceToOriginXZ() >= 1.5) {
                this.error("Baritone could not reach the recording origin, stopping playback.", new Object[0]);
                this.toggle();
            } else {
                this.fineTicks = 0;
                this.state = MacroPlayer.State.FINE_POSITIONING;
            }
        }
    }

    private void tickFinePositioning() {
        double dx = this.macroFile.startX - this.mc.player.getX();
        double dz = this.macroFile.startZ - this.mc.player.getZ();
        double distXZ = Math.sqrt(dx * dx + dz * dz);
        if (distXZ <= 0.15) {
            this.releaseAllKeys();
            this.mc.player.setYRot(this.macroFile.startYaw);
            this.mc.player.setXRot(this.macroFile.startPitch);
            this.currentFrame = 0;
            this.state = MacroPlayer.State.PLAYING;
            if (this.loopCount == 0) {
                this.info("Playing macro: %s (%s ticks)", new Object[]{this.macroFile.name, this.played.length});
            } else {
                this.info("Repositioned. Starting loop #%d.", new Object[]{this.loopCount + 1});
            }
        } else if (++this.fineTicks > 100) {
            this.error("Could not reach the recording origin, stopping playback.", new Object[0]);
            this.toggle();
        } else {
            float targetYaw = (float)(Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
            this.mc.player.setYRot(targetYaw);
            this.mc.player.setXRot(0.0F);
            this.keysOverridden = true;
            this.mc.options.keyUp.setDown(true);
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyLeft.setDown(false);
            this.mc.options.keyRight.setDown(false);
            this.mc.options.keyJump.setDown(false);
            this.mc.options.keyShift.setDown(distXZ < 0.5);
            this.mc.options.keySprint.setDown(false);
            this.mc.options.keyUse.setDown(false);
            this.mc.options.keyAttack.setDown(false);
            this.mc.player.setSprinting(false);
        }
    }

    private void tickLoopDelay() {
        this.delayCounter++;
        if (this.delayCounter >= (Integer)this.loopDelay.get()) {
            this.delayCounter = 0;
            this.resetActions();
            if ((Boolean)this.requireNearOrigin.get() && (Boolean)this.baritoneToOrigin.get()) {
                this.beginBaritoneToOrigin();
            } else {
                this.currentFrame = 0;
                this.state = MacroPlayer.State.PLAYING;
            }
        }
    }

    private void tickPlaying() {
        if (this.currentFrame >= this.played.length) {
            if ((Boolean)this.loop.get()) {
                this.loopCount++;
                this.info("Loop #%s completed.", new Object[]{this.loopCount});
                this.state = MacroPlayer.State.LOOP_DELAY;
                this.delayCounter = 0;
                this.releaseAllKeys();
                this.guiSession.end();
            } else {
                this.info("Playback completed.", new Object[0]);
                this.toggle();
            }
        } else {
            MacroFrame frame = this.macroFile.frames.get(this.played[this.currentFrame]);
            if (frame.hasMovement) {
                double drift = MacroPlaybackRules.frameDrift(
                    this.mc.player.getX(), this.mc.player.getZ(), this.macroFile.frames, this.played, this.currentFrame
                );
                if (drift > (Double)this.positionTolerance.get()) {
                    this.warning("Position drift too large (%s blocks), stopping.", new Object[]{String.format("%.1f", drift)});
                    this.toggle();
                    return;
                }
            }

            boolean guiFrame = this.hasGuiActions(frame);
            if (guiFrame) {
                this.keysOverridden = true;
                this.releaseAllKeys();
            }

            if (!this.frameStarted) {
                if (frame.hasMovement) {
                    float targetYaw = frame.yaw;
                    float targetPitch = frame.pitch;
                    if ((Boolean)this.rotationJitter.get()) {
                        float jitter = (float)((Double)this.jitterAmount.get()).doubleValue();
                        targetYaw += (ThreadLocalRandom.current().nextFloat() - 0.5F) * 2.0F * jitter;
                        targetPitch += (ThreadLocalRandom.current().nextFloat() - 0.5F) * 2.0F * jitter;
                    }

                    this.mc.player.setYRot(targetYaw);
                    this.mc.player.setXRot(targetPitch);
                }

                if (!guiFrame) {
                    this.keysOverridden = true;
                    this.mc.options.keyUp.setDown(frame.movementForward > 0.0F);
                    this.mc.options.keyDown.setDown(frame.movementForward < 0.0F);
                    this.mc.options.keyLeft.setDown(frame.movementSideways > 0.0F);
                    this.mc.options.keyRight.setDown(frame.movementSideways < 0.0F);
                    this.mc.options.keyJump.setDown(frame.jumping);
                    this.mc.options.keyShift.setDown(frame.sneaking);
                    boolean sprinting = MacroPlaybackRules.sprinting(
                        frame.sprinting, this.mc.player.isSprinting(), this.mc.player.hasEffect(MobEffects.BLINDNESS)
                    );
                    this.mc.player.setSprinting(sprinting);
                    this.mc.options.keySprint.setDown(sprinting);
                    this.mc.options.keyUse.setDown(MacroPlaybackRules.holdUse(frame.using, this.replaysUse, this.mc.player.isUsingItem()));
                    this.mc.options.keyAttack.setDown(frame.attacking);
                }

                if (((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() != frame.selectedSlot) {
                    ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(frame.selectedSlot);
                }

                this.frameStarted = true;
            }

            while (this.currentAction < frame.actions.size()) {
                MacroAction action = frame.actions.get(this.currentAction);
                if (action.type != MacroAction.Type.RENAME_ITEM || this.renameMenu == null) {
                    if (action.type != MacroAction.Type.SEND_CHAT) {
                        boolean guiAction = MacroPlaybackRules.isGuiAction(action.type);
                        if (guiAction) {
                            if (!this.prepareGuiAction(frame, action) || !this.dispatchGuiAction(action)) {
                                return;
                            }
                        } else {
                            this.executeAction(action);
                            if (!guiFrame && this.isActive() && this.mc.player != null) {
                                this.mc
                                    .options
                                    .keyUse
                                    .setDown(MacroPlaybackRules.holdUse(frame.using, this.replaysUse, this.mc.player.isUsingItem()));
                            }
                        }

                        if (!this.isActive() || this.renameMenu != null) {
                            return;
                        }

                        this.currentAction++;
                        if (guiAction && this.currentAction < frame.actions.size()) {
                            return;
                        }
                    } else {
                        if (!this.sendChatAction(action)) {
                            return;
                        }

                        this.currentAction++;
                    }
                } else {
                    if (!this.finishRename()) {
                        return;
                    }

                    this.currentAction++;
                }
            }

            this.currentFrame++;
            this.currentAction = 0;
            this.frameStarted = false;
        }
    }

    private boolean prepareGuiAction(MacroFrame frame, MacroAction action) {
        if (!(Boolean)this.screenVerify.get() || action.menu != null && action.menu.source() != null) {
            if ((Boolean)this.screenVerify.get()) {
                MacroMenuIdentity actual = this.menuTracker.current();
                if (!MacroPlaybackRules.inventoryWithoutScreen(action.menu, actual, this.mc.player.containerMenu == this.mc.player.inventoryMenu)
                    && !this.menuBindings.accepts(action.menu, actual, actual)) {
                    if (!this.menuBindings.wasBound(action.menu) && actual == null) {
                        if (++this.screenWaitCounter > (Integer)this.screenWaitTicks.get()) {
                            this.error("Expected container did not appear, stopping playback.", new Object[0]);
                            this.toggle();
                        } else {
                            this.waitingForScreen = true;
                        }
                    } else {
                        this.error("Recorded container was replaced or does not match, stopping playback.", new Object[0]);
                        this.toggle();
                    }

                    return false;
                }
            }
        } else {
            String actualScreen = this.mc.gui.screen() != null ? this.mc.gui.screen().getClass().getSimpleName() : null;
            if (frame.currentScreenClass != null && !frame.currentScreenClass.equals(actualScreen)) {
                if (++this.screenWaitCounter > (Integer)this.screenWaitTicks.get()) {
                    this.error("Expected screen did not appear, stopping.", new Object[0]);
                    this.toggle();
                } else {
                    this.waitingForScreen = true;
                }

                return false;
            }
        }

        this.waitingForScreen = false;
        this.screenWaitCounter = 0;
        if (this.lastGuiRecordedTick >= 0
            && TickPacer.clientTick() - this.lastGuiTick
                < Math.min(this.recordedTicks[this.played[this.currentFrame]] - this.lastGuiRecordedTick, BepSettings.containerClickDelay())) {
            return false;
        } else if (this.mc.gameMode != null && this.mc.getConnection() != null && this.mc.player.containerMenu != null) {
            AbstractContainerMenu menu = this.mc.player.containerMenu;
            ItemStack carried = menu.getCarried();
            MacroGuiSession.Gate gate = this.guiSession
                .prepare(
                    menu,
                    carried.isEmpty(),
                    this.expectedCursor != null && ItemStack.matches(this.expectedCursor, carried),
                    this.mc.player.isUsingItem() || SwapManager.getInstance().isActionConflictTick()
                );
            switch (gate) {
                case READY:
                    this.inputWaitCounter = 0;
                    return true;
                case CURSOR_NOT_EMPTY:
                    this.error("The cursor must be empty before the macro's first action in this container, stopping playback.", new Object[0]);
                    this.toggle();
                    break;
                case CURSOR_CHANGED:
                    this.error("Container cursor changed outside playback, stopping.", new Object[0]);
                    this.toggle();
                    break;
                case WAIT:
                    if (++this.inputWaitCounter > (Integer)this.screenWaitTicks.get()) {
                        this.error("Inventory input did not settle or another module holds the inventory, stopping playback.", new Object[0]);
                        this.toggle();
                    }
            }

            return false;
        } else {
            this.error("Container is unavailable, stopping playback.", new Object[0]);
            this.toggle();
            return false;
        }
    }

    private boolean dispatchGuiAction(MacroAction action) {
        AbstractContainerMenu menu = this.mc.player.containerMenu;
        ItemStack[] before = ContainerSession.capture(menu);
        this.dispatchedPacket = null;
        this.dispatchedPackets = 0;
        this.dispatchingType = action.type;

        try {
            this.executeAction(action);
        } finally {
            this.dispatchingType = null;
        }

        if (this.dispatchedPackets == 0 && this.mc.player != null && this.mc.player.containerMenu == menu) {
            ContainerSession.restore(menu, before);
        }

        if (!this.isActive()) {
            return false;
        } else if (this.dispatchedPackets == 1 && MacroPlaybackRules.dispatched(action, menu.containerId, this.dispatchedPacket)) {
            this.guiSession.dispatched(this.mc.player.containerMenu, action.type == MacroAction.Type.CLOSE_SCREEN);
            this.expectedCursor = this.mc.player.containerMenu.getCarried().copy();
            this.lastGuiRecordedTick = this.recordedTicks[this.played[this.currentFrame]];
            this.lastGuiTick = TickPacer.clientTick();
            return true;
        } else {
            this.error("Container action was cancelled or replaced locally, stopping playback.", new Object[0]);
            this.toggle();
            return false;
        }
    }

    static boolean validRename(String name) {
        return name != null && name.length() <= 50 && StringUtil.filterText(name).equals(name);
    }

    private boolean finishRename() {
        if (this.mc.player.containerMenu == this.renameMenu
            && this.mc.getConnection() == this.renameConnection
            && System.nanoTime() - this.renameStarted <= 5000000000L) {
            ItemStack output = this.renameMenu.getSlot(2).getItem();
            Component name = (Component)output.get(DataComponents.CUSTOM_NAME);
            boolean expected = !output.isEmpty()
                && (StringUtil.isBlank(this.renameText) ? name == null : name != null && this.renameText.equals(name.getString()));
            if (!this.renameRevision.applied(this.renameMenu.getStateId(), 1, expected)) {
                return false;
            } else {
                this.renameMenu = null;
                this.renameRevision = null;
                this.renameConnection = null;
                return true;
            }
        } else {
            this.error("Anvil rename was interrupted or its result did not arrive, stopping playback.", new Object[0]);
            this.toggle();
            return false;
        }
    }

    @EventHandler
    private void onRenameResult(Receive event) {
        AnvilMenu menu = this.renameMenu;
        MenuRevision revision = this.renameRevision;
        if (menu != null
            && revision != null
            && !event.isCancelled()
            && this.mc.getConnection() != null
            && this.mc.getConnection() == this.renameConnection
            && event.connection == this.mc.getConnection().getConnection()) {
            if (event.packet instanceof ClientboundContainerSetSlotPacket packet && packet.getContainerId() == menu.containerId && packet.getSlot() == 2) {
                revision.observe(packet.getStateId(), false);
            } else if (event.packet instanceof ClientboundContainerSetContentPacket packet && packet.containerId() == menu.containerId) {
                revision.observe(packet.stateId(), true);
            }
        }
    }

    private boolean sendChatAction(MacroAction action) {
        if (this.mc.player.connection != null && action.message != null) {
            try {
                if (ChatInteraction.get().sendNow(action.message)) {
                    return true;
                }
            } catch (IllegalStateException | IllegalArgumentException var6) {
                this.error("%s", new Object[]{Lang.tr(var6.getMessage())});
                this.toggle();
                return false;
            }

            for (KeyMapping key : new KeyMapping[]{
                this.mc.options.keyUp,
                this.mc.options.keyDown,
                this.mc.options.keyLeft,
                this.mc.options.keyRight,
                this.mc.options.keyJump,
                this.mc.options.keySprint
            }) {
                key.setDown(false);
            }

            this.mc.player.setSprinting(false);
            this.frameStarted = false;
            return false;
        } else {
            return true;
        }
    }

    private void resetActions() {
        this.renameMenu = null;
        this.renameRevision = null;
        this.renameText = null;
        this.renameStarted = 0L;
        this.renameConnection = null;
        this.currentAction = 0;
        this.frameStarted = false;
        this.inputWaitCounter = 0;
        this.waitingForScreen = false;
        this.screenWaitCounter = 0;
        this.menuTracker.clear();
        this.menuBindings.clear();
        this.guiSession.end();
        this.expectedCursor = null;
        this.dispatchedPacket = null;
        this.lastGuiRecordedTick = -1;
    }

    @EventHandler
    private void onPacketSent(Sent event) {
        if (this.mc.getConnection() != null && event.connection == this.mc.getConnection().getConnection()) {
            if (!this.mc.isSameThread()) {
                if (MacroMenuTracker.affectsMenu(event.packet)) {
                    MacroFile playback = this.macroFile;
                    this.mc.execute(() -> {
                        if (this.isActive() && this.macroFile == playback) {
                            this.error("Container action arrived outside the client thread, stopping playback.", new Object[0]);
                            this.toggle();
                        }
                    });
                }
            } else {
                if (this.dispatchingType != null) {
                    if (MacroPlaybackRules.countsAsDispatch(this.dispatchingType, event.packet)) {
                        this.dispatchedPacket = event.packet;
                        this.dispatchedPackets++;
                    }
                } else if (event.packet instanceof ServerboundContainerClosePacket) {
                    this.guiSession.end();
                }

                this.menuTracker.onSent(event.packet);
            }
        }
    }

    @EventHandler
    private void onScreen(OpenScreenEvent event) {
        if (!event.isCancelled()) {
            this.menuTracker.onScreen(event.screen);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((Boolean)this.renderOrigin.get() && this.macroFile != null && this.mc.level != null) {
            if (this.macroFile.dimension == null || this.macroFile.dimension.equals(this.mc.level.dimension().identifier().toString())) {
                double x = this.macroFile.startX;
                double y = this.macroFile.startY;
                double z = this.macroFile.startZ;
                AABB box = new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
                event.renderer.box(box, (Color)this.originColor.get(), (Color)this.originLineColor.get(), ShapeMode.Both, 0);
            }
        }
    }

    private double getDistanceToOriginXZ() {
        if (this.mc.player != null && this.macroFile != null) {
            double dx = this.mc.player.getX() - this.macroFile.startX;
            double dz = this.mc.player.getZ() - this.macroFile.startZ;
            return Math.sqrt(dx * dx + dz * dz);
        } else {
            return Double.MAX_VALUE;
        }
    }

    private boolean isBaritoneAvailable() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (ClassNotFoundException var2) {
            return false;
        }
    }

    private boolean startBaritoneToOrigin() {
        if (this.isBaritoneAvailable() && this.macroFile != null) {
            try {
                BlockPos originBlock = BlockPos.containing(this.macroFile.startX, this.macroFile.startY, this.macroFile.startZ);
                BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(new GoalBlock(originBlock));
                return true;
            } catch (Exception var2) {
                return false;
            }
        } else {
            return false;
        }
    }

    private boolean isBaritonePathing() {
        if (!this.isBaritoneAvailable()) {
            return false;
        } else {
            try {
                return BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing();
            } catch (Exception var2) {
                return false;
            }
        }
    }

    private boolean isBaritoneGoalActive() {
        if (!this.isBaritoneAvailable()) {
            return false;
        } else {
            try {
                return BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().isActive();
            } catch (Exception var2) {
                return false;
            }
        }
    }

    private void cancelBaritone() {
        if (this.isBaritoneAvailable()) {
            try {
                IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
                b.getPathingBehavior().cancelEverything();
                b.getInputOverrideHandler().clearAllKeys();
            } catch (Exception var2) {
            }
        }
    }

    private boolean hasGuiActions(MacroFrame frame) {
        for (MacroAction action : frame.actions) {
            if (MacroPlaybackRules.isGuiAction(action.type)) {
                return true;
            }
        }

        return false;
    }

    private void executeAction(MacroAction action) {
        if (this.mc.player != null && this.mc.gameMode != null) {
            switch (action.type) {
                case CLICK_SLOT:
                    if (this.mc.player.containerMenu == null) {
                        return;
                    }

                    int syncId = this.mc.player.containerMenu.containerId;

                    ContainerInput sat;
                    try {
                        sat = ContainerInput.valueOf(action.actionType);
                    } catch (NullPointerException | IllegalArgumentException var22) {
                        this.error("Invalid recorded container input, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    if (!MacroPlaybackRules.validSlot(action.slotId, this.mc.player.containerMenu.slots.size())) {
                        this.error("Recorded slot is outside the current container, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    this.mc.gameMode.handleContainerInput(syncId, action.slotId, action.button, sat, this.mc.player);
                    break;
                case CONTAINER_BUTTON:
                    if (this.mc.player.containerMenu == null) {
                        return;
                    }

                    this.mc.gameMode.handleInventoryButtonClick(this.mc.player.containerMenu.containerId, action.button);
                    break;
                case RENAME_ITEM:
                    if (!(this.mc.player.containerMenu instanceof AnvilMenu anvil) || this.mc.getConnection() == null || !validRename(action.message)) {
                        this.error("Invalid anvil rename, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    MenuRevision revision = new MenuRevision(anvil.getStateId());
                    ItemStack before = anvil.getSlot(2).getItem().copy();
                    anvil.setItemName(action.message);
                    if (MacroPlaybackRules.awaitsRename(before, anvil.getSlot(2).getItem())) {
                        this.renameMenu = anvil;
                        this.renameText = action.message;
                        this.renameRevision = revision;
                        this.renameConnection = this.mc.getConnection();
                        this.renameStarted = System.nanoTime();
                    }

                    this.mc.getConnection().send(new ServerboundRenameItemPacket(action.message));
                    break;
                case SELECT_TRADE:
                    if (this.mc.getConnection() != null) {
                        this.mc.getConnection().send(new ServerboundSelectTradePacket(action.slotId));
                    }
                    break;
                case CLOSE_SCREEN:
                    ContainerSession.closeExact(this.mc.player.containerMenu);
                    break;
                case INTERACT_BLOCK: {
                    InteractionHand hand = InteractionHand.valueOf(action.hand);
                    Vec3 hitPos = new Vec3(action.hitX, action.hitY, action.hitZ);
                    BlockPos blockPos = new BlockPos(action.blockX, action.blockY, action.blockZ);
                    Direction dir = Direction.valueOf(action.direction);
                    BlockHitResult hit = new BlockHitResult(hitPos, dir, blockPos, false);
                    this.mc.gameMode.useItemOn(this.mc.player, hand, hit);
                    break;
                }
                case ATTACK_BLOCK: {
                    BlockPos pos = new BlockPos(action.blockX, action.blockY, action.blockZ);
                    Direction dir = Direction.valueOf(action.direction);
                    this.mc.gameMode.startDestroyBlock(pos, dir);
                    break;
                }
                case INTERACT_ITEM: {
                    InteractionHand hand = InteractionHand.valueOf(action.hand);
                    this.mc.gameMode.useItem(this.mc.player, hand);
                    break;
                }
                case SWAP_HOTBAR_SLOT:
                    ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(action.hotbarSlot);
                    break;
                case DROP_ITEM:
                    if (this.mc.getConnection() == null) {
                        return;
                    }

                    this.mc.gameMode.ensureHasSentCarriedItem();
                    this.mc.gameMode.dropItem(this.mc.player, action.dropEntireStack);
                    this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    break;
                case INTERACT_ENTITY:
                case ATTACK_ENTITY: {
                    if (this.mc.level == null || action.entityType == null) {
                        this.stopEntityAction("missing target data");
                        return;
                    }

                    double targetX;
                    double targetY;
                    double targetZ;
                    if (action.entityAbsX == 0.0 && action.entityAbsY == 0.0 && action.entityAbsZ == 0.0) {
                        targetX = this.mc.player.getX() + action.entityDx;
                        targetY = this.mc.player.getY() + action.entityDy;
                        targetZ = this.mc.player.getZ() + action.entityDz;
                    } else {
                        targetX = action.entityAbsX;
                        targetY = action.entityAbsY;
                        targetZ = action.entityAbsZ;
                    }

                    List<Entity> candidates = new ArrayList<>();

                    for (Entity entity : this.mc.level.entitiesForRendering()) {
                        if (entity != this.mc.player
                            && entity.isAlive()
                            && entity.isPickable()
                            && !entity.isSpectator()
                            && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(action.entityType)) {
                            candidates.add(entity);
                        }
                    }

                    Vec3 recorded = new Vec3(targetX, targetY, targetZ);
                    Entity closest = MacroAction.pickEntityTarget(
                        candidates,
                        action.entityUuid,
                        Entity::getStringUUID,
                        entityx -> entityx instanceof Player,
                        entityx -> entityx.position().distanceTo(recorded)
                    );
                    if (closest == null) {
                        this.stopEntityAction("recorded target is unavailable");
                        return;
                    }

                    boolean attack = action.type == MacroAction.Type.ATTACK_ENTITY;

                    InteractionHand hand;
                    try {
                        hand = !attack && action.hand != null ? InteractionHand.valueOf(action.hand) : InteractionHand.MAIN_HAND;
                    } catch (IllegalArgumentException var23) {
                        this.stopEntityAction("invalid recorded hand");
                        return;
                    }

                    AABB box = closest.getBoundingBox();
                    double reach = this.mc.player.entityInteractionRange();
                    if (attack) {
                        if (!closest.isAttackable() || !this.mc.player.isWithinAttackRange(this.mc.player.getMainHandItem(), box, 0.0)) {
                            this.stopEntityAction("target is outside the current attack range");
                            return;
                        }
                    }

                    Vec3 eye = this.mc.player.getEyePosition();
                    RotationUtils rotations = RotationUtils.getInstance();
                    boolean aimChecked = attack
                        || !this.mc.player.isPassenger()
                            && !closest.isPassenger()
                            && (
                                closest instanceof LivingEntity && closest.getType() != EntityTypes.SHULKER
                                    || closest.getType() == EntityTypes.END_CRYSTAL
                            );
                    if (aimChecked
                        && !MacroAction.aimAdmits(
                            box, eye, reach, rotations.getServerYaw(), rotations.getServerPitch(), rotations.getSentYaw(), rotations.getSentPitch()
                        )) {
                        this.stopEntityAction("target is out of reach or outside the sent aim");
                        return;
                    }

                    if (attack) {
                        this.mc.gameMode.attack(this.mc.player, closest);
                        this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                    } else {
                        Vec3 hitx = action.entityHitLocation(closest.position(), closest.getBbHeight());
                        if (action.hasEntityHit
                            && (!hitx.isFinite() || !box.inflate(1.0E-6).contains(hitx) || eye.distanceToSqr(hitx) > reach * reach)) {
                            this.stopEntityAction("recorded hit is outside the current hitbox or reach");
                            return;
                        }

                        if (!action.hasEntityHit
                            && closest == this.lastInteractAt
                            && this.lastInteractAtFrame == this.currentFrame
                            && this.lastInteractAtAction == this.currentAction - 1) {
                            return;
                        }

                        InteractionResult result;
                        if (action.hasEntityHit) {
                            this.lastInteractAt = closest;
                            this.lastInteractAtFrame = this.currentFrame;
                            this.lastInteractAtAction = this.currentAction;
                            result = this.mc.gameMode.interact(this.mc.player, closest, new EntityHitResult(closest, hitx), hand);
                            if (!result.consumesAction()) {
                                result = this.mc.gameMode.interact(this.mc.player, closest, new EntityHitResult(closest), hand);
                            }
                        } else {
                            result = this.mc.gameMode.interact(this.mc.player, closest, new EntityHitResult(closest), hand);
                        }

                        if (result instanceof Success success && success.swingSource() == SwingSource.PREDICTED) {
                            this.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                        }
                    }
                }
            }
        }
    }

    private void stopEntityAction(String reason) {
        this.warning("Cannot replay entity action at frame %d: %s. Stopping.", new Object[]{this.played[this.currentFrame], Lang.tr(reason)});
        this.toggle();
    }

    private void releaseAllKeys() {
        if (this.keysOverridden && this.mc.options != null) {
            this.keysOverridden = false;
            this.mc.options.keyUp.setDown(false);
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyLeft.setDown(false);
            this.mc.options.keyRight.setDown(false);
            this.mc.options.keyJump.setDown(false);
            this.mc.options.keyShift.setDown(false);
            this.mc.options.keySprint.setDown(false);
            this.mc.options.keyUse.setDown(false);
            this.mc.options.keyAttack.setDown(false);
            if (this.mc.player != null) {
                this.mc.player.setSprinting(false);
            }
        }
    }

    public String getInfoString() {
        if (this.macroFile != null && this.state != null) {
            return switch (this.state) {
                case BARITONE_PATHING -> Lang.tr("Walking to origin");
                case FINE_POSITIONING -> Lang.f("Adjusting (%.2f)", this.getDistanceToOriginXZ());
                case PLAYING -> this.waitingForScreen
                    ? Lang.tr("Waiting for screen")
                    : this.currentFrame + "/" + this.played.length + (this.loop.get() ? " (L" + this.loopCount + ")" : "");
                case LOOP_DELAY -> Lang.tr("Loop delay");
            };
        } else {
            return null;
        }
    }

    private static enum State {
        BARITONE_PATHING,
        FINE_POSITIONING,
        PLAYING,
        LOOP_DELAY;

        private State() {
        }
    }
}
