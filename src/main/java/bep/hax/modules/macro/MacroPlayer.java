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
import net.minecraft.component.type.AttackRangeComponent;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.text.Text;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.RenameItemC2SPacket;
import net.minecraft.network.packet.c2s.play.SelectMerchantTradeC2SPacket;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.StringHelper;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.registry.Registries;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.util.ActionResult.Success;
import net.minecraft.util.ActionResult.SwingSource;

public class MacroPlayer extends Module {
    private volatile AnvilScreenHandler renameMenu;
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
        if (this.mc.player != null && this.mc.world != null) {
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
                this.playbackWorld = this.mc.world;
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
        if (this.mc.player != null && this.mc.world != null && this.macroFile != null && this.state != null) {
            if (this.mc.world != this.playbackWorld) {
                this.error("World changed, stopping playback.", new Object[0]);
                this.toggle();
            } else if (this.mc.player != this.playbackPlayer) {
                this.playbackPlayer = this.mc.player;
                this.restartAfterRespawn();
            } else {
                this.menuTracker.tick();
                if ((Boolean)this.stopOnDeath.get() && this.mc.player.isDead()) {
                    this.error("Player died, stopping playback.", new Object[0]);
                    this.toggle();
                } else if (this.mc.player.isDead()) {
                    this.releaseAllKeys();
                    this.resetActions();
                } else {
                    this.guiSession.tick(this.mc.player.currentScreenHandler);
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
            this.mc.player.setYaw(this.macroFile.startYaw);
            this.mc.player.setPitch(this.macroFile.startPitch);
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
            float targetYaw = (float)(MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
            this.mc.player.setYaw(targetYaw);
            this.mc.player.setPitch(0.0F);
            this.keysOverridden = true;
            this.mc.options.forwardKey.setPressed(true);
            this.mc.options.backKey.setPressed(false);
            this.mc.options.leftKey.setPressed(false);
            this.mc.options.rightKey.setPressed(false);
            this.mc.options.jumpKey.setPressed(false);
            this.mc.options.sneakKey.setPressed(distXZ < 0.5);
            this.mc.options.sprintKey.setPressed(false);
            this.mc.options.useKey.setPressed(false);
            this.mc.options.attackKey.setPressed(false);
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

                    this.mc.player.setYaw(targetYaw);
                    this.mc.player.setPitch(targetPitch);
                }

                if (!guiFrame) {
                    this.keysOverridden = true;
                    this.mc.options.forwardKey.setPressed(frame.movementForward > 0.0F);
                    this.mc.options.backKey.setPressed(frame.movementForward < 0.0F);
                    this.mc.options.leftKey.setPressed(frame.movementSideways > 0.0F);
                    this.mc.options.rightKey.setPressed(frame.movementSideways < 0.0F);
                    this.mc.options.jumpKey.setPressed(frame.jumping);
                    this.mc.options.sneakKey.setPressed(frame.sneaking);
                    boolean sprinting = MacroPlaybackRules.sprinting(
                        frame.sprinting, this.mc.player.isSprinting(), this.mc.player.hasStatusEffect(StatusEffects.BLINDNESS)
                    );
                    this.mc.player.setSprinting(sprinting);
                    this.mc.options.sprintKey.setPressed(sprinting);
                    this.mc.options.useKey.setPressed(MacroPlaybackRules.holdUse(frame.using, this.replaysUse, this.mc.player.isUsingItem()));
                    this.mc.options.attackKey.setPressed(frame.attacking);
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
                                    .useKey
                                    .setPressed(MacroPlaybackRules.holdUse(frame.using, this.replaysUse, this.mc.player.isUsingItem()));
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
                if (!MacroPlaybackRules.inventoryWithoutScreen(action.menu, actual, this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler)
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
            String actualScreen = this.mc.currentScreen != null ? this.mc.currentScreen.getClass().getSimpleName() : null;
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
        } else if (this.mc.interactionManager != null && this.mc.getNetworkHandler() != null && this.mc.player.currentScreenHandler != null) {
            ScreenHandler menu = this.mc.player.currentScreenHandler;
            ItemStack carried = menu.getCursorStack();
            MacroGuiSession.Gate gate = this.guiSession
                .prepare(
                    menu,
                    carried.isEmpty(),
                    this.expectedCursor != null && ItemStack.areEqual(this.expectedCursor, carried),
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
        ScreenHandler menu = this.mc.player.currentScreenHandler;
        ItemStack[] before = ContainerSession.capture(menu);
        this.dispatchedPacket = null;
        this.dispatchedPackets = 0;
        this.dispatchingType = action.type;

        try {
            this.executeAction(action);
        } finally {
            this.dispatchingType = null;
        }

        if (this.dispatchedPackets == 0 && this.mc.player != null && this.mc.player.currentScreenHandler == menu) {
            ContainerSession.restore(menu, before);
        }

        if (!this.isActive()) {
            return false;
        } else if (this.dispatchedPackets == 1 && MacroPlaybackRules.dispatched(action, menu.syncId, this.dispatchedPacket)) {
            this.guiSession.dispatched(this.mc.player.currentScreenHandler, action.type == MacroAction.Type.CLOSE_SCREEN);
            this.expectedCursor = this.mc.player.currentScreenHandler.getCursorStack().copy();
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
        return name != null && name.length() <= 50 && StringHelper.stripInvalidChars(name).equals(name);
    }

    private boolean finishRename() {
        if (this.mc.player.currentScreenHandler == this.renameMenu
            && this.mc.getNetworkHandler() == this.renameConnection
            && System.nanoTime() - this.renameStarted <= 5000000000L) {
            ItemStack output = this.renameMenu.getSlot(2).getStack();
            Text name = (Text)output.get(DataComponentTypes.CUSTOM_NAME);
            boolean expected = !output.isEmpty()
                && (StringHelper.isBlank(this.renameText) ? name == null : name != null && this.renameText.equals(name.getString()));
            if (!this.renameRevision.applied(this.renameMenu.getRevision(), 1, expected)) {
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
        AnvilScreenHandler menu = this.renameMenu;
        MenuRevision revision = this.renameRevision;
        if (menu != null
            && revision != null
            && !event.isCancelled()
            && this.mc.getNetworkHandler() != null
            && this.mc.getNetworkHandler() == this.renameConnection
            && event.connection == this.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof ScreenHandlerSlotUpdateS2CPacket packet && packet.getSyncId() == menu.syncId && packet.getSlot() == 2) {
                revision.observe(packet.getRevision(), false);
            } else if (event.packet instanceof InventoryS2CPacket packet && packet.syncId() == menu.syncId) {
                revision.observe(packet.revision(), true);
            }
        }
    }

    private boolean sendChatAction(MacroAction action) {
        if (this.mc.player.networkHandler != null && action.message != null) {
            try {
                if (ChatInteraction.get().sendNow(action.message)) {
                    return true;
                }
            } catch (IllegalStateException | IllegalArgumentException var6) {
                this.error("%s", new Object[]{Lang.tr(var6.getMessage())});
                this.toggle();
                return false;
            }

            for (KeyBinding key : new KeyBinding[]{
                this.mc.options.forwardKey,
                this.mc.options.backKey,
                this.mc.options.leftKey,
                this.mc.options.rightKey,
                this.mc.options.jumpKey,
                this.mc.options.sprintKey
            }) {
                key.setPressed(false);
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
        if (this.mc.getNetworkHandler() != null && event.connection == this.mc.getNetworkHandler().getConnection()) {
            if (!this.mc.isOnThread()) {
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
                } else if (event.packet instanceof CloseHandledScreenC2SPacket) {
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
        if ((Boolean)this.renderOrigin.get() && this.macroFile != null && this.mc.world != null) {
            if (this.macroFile.dimension == null || this.macroFile.dimension.equals(this.mc.world.getRegistryKey().getValue().toString())) {
                double x = this.macroFile.startX;
                double y = this.macroFile.startY;
                double z = this.macroFile.startZ;
                Box box = new Box(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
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
                BlockPos originBlock = BlockPos.ofFloored(this.macroFile.startX, this.macroFile.startY, this.macroFile.startZ);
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
        if (this.mc.player != null && this.mc.interactionManager != null) {
            switch (action.type) {
                case CLICK_SLOT:
                    if (this.mc.player.currentScreenHandler == null) {
                        return;
                    }

                    int syncId = this.mc.player.currentScreenHandler.syncId;

                    SlotActionType sat;
                    try {
                        sat = SlotActionType.valueOf(action.actionType);
                    } catch (NullPointerException | IllegalArgumentException var22) {
                        this.error("Invalid recorded container input, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    if (!MacroPlaybackRules.validSlot(action.slotId, this.mc.player.currentScreenHandler.slots.size())) {
                        this.error("Recorded slot is outside the current container, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    this.mc.interactionManager.clickSlot(syncId, action.slotId, action.button, sat, this.mc.player);
                    break;
                case CONTAINER_BUTTON:
                    if (this.mc.player.currentScreenHandler == null) {
                        return;
                    }

                    this.mc.interactionManager.clickButton(this.mc.player.currentScreenHandler.syncId, action.button);
                    break;
                case RENAME_ITEM:
                    if (!(this.mc.player.currentScreenHandler instanceof AnvilScreenHandler anvil) || this.mc.getNetworkHandler() == null || !validRename(action.message)) {
                        this.error("Invalid anvil rename, stopping playback.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    MenuRevision revision = new MenuRevision(anvil.getRevision());
                    ItemStack before = anvil.getSlot(2).getStack().copy();
                    anvil.setNewItemName(action.message);
                    if (MacroPlaybackRules.awaitsRename(before, anvil.getSlot(2).getStack())) {
                        this.renameMenu = anvil;
                        this.renameText = action.message;
                        this.renameRevision = revision;
                        this.renameConnection = this.mc.getNetworkHandler();
                        this.renameStarted = System.nanoTime();
                    }

                    this.mc.getNetworkHandler().sendPacket(new RenameItemC2SPacket(action.message));
                    break;
                case SELECT_TRADE:
                    if (this.mc.getNetworkHandler() != null) {
                        this.mc.getNetworkHandler().sendPacket(new SelectMerchantTradeC2SPacket(action.slotId));
                    }
                    break;
                case CLOSE_SCREEN:
                    ContainerSession.closeExact(this.mc.player.currentScreenHandler);
                    break;
                case INTERACT_BLOCK: {
                    Hand hand = Hand.valueOf(action.hand);
                    Vec3d hitPos = new Vec3d(action.hitX, action.hitY, action.hitZ);
                    BlockPos blockPos = new BlockPos(action.blockX, action.blockY, action.blockZ);
                    Direction dir = Direction.valueOf(action.direction);
                    BlockHitResult hit = new BlockHitResult(hitPos, dir, blockPos, false);
                    this.mc.interactionManager.interactBlock(this.mc.player, hand, hit);
                    break;
                }
                case ATTACK_BLOCK: {
                    BlockPos pos = new BlockPos(action.blockX, action.blockY, action.blockZ);
                    Direction dir = Direction.valueOf(action.direction);
                    this.mc.interactionManager.attackBlock(pos, dir);
                    break;
                }
                case INTERACT_ITEM: {
                    Hand hand = Hand.valueOf(action.hand);
                    this.mc.interactionManager.interactItem(this.mc.player, hand);
                    break;
                }
                case SWAP_HOTBAR_SLOT:
                    ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(action.hotbarSlot);
                    break;
                case DROP_ITEM:
                    if (this.mc.getNetworkHandler() == null) {
                        return;
                    }

                    this.mc.interactionManager.syncSelectedSlot();
                    if (this.mc.player.dropSelectedItem(action.dropEntireStack)) {
                        this.mc.player.swingHand(Hand.MAIN_HAND);
                    }
                    break;
                case INTERACT_ENTITY:
                case ATTACK_ENTITY: {
                    if (this.mc.world == null || action.entityType == null) {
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

                    for (Entity entity : this.mc.world.getEntities()) {
                        if (entity != this.mc.player
                            && entity.isAlive()
                            && entity.canHit()
                            && !entity.isSpectator()
                            && Registries.ENTITY_TYPE.getId(entity.getType()).toString().equals(action.entityType)) {
                            candidates.add(entity);
                        }
                    }

                    Vec3d recorded = new Vec3d(targetX, targetY, targetZ);
                    Entity closest = MacroAction.pickEntityTarget(
                        candidates,
                        action.entityUuid,
                        Entity::getUuidAsString,
                        entityx -> entityx instanceof PlayerEntity,
                        entityx -> entityx.getEntityPos().distanceTo(recorded)
                    );
                    if (closest == null) {
                        this.stopEntityAction("recorded target is unavailable");
                        return;
                    }

                    boolean attack = action.type == MacroAction.Type.ATTACK_ENTITY;

                    Hand hand;
                    try {
                        hand = !attack && action.hand != null ? Hand.valueOf(action.hand) : Hand.MAIN_HAND;
                    } catch (IllegalArgumentException var23) {
                        this.stopEntityAction("invalid recorded hand");
                        return;
                    }

                    Box box = closest.getBoundingBox();
                    double reach = this.mc.player.getEntityInteractionRange();
                    if (attack) {
                        AttackRangeComponent attackRange = this.mc.player.getAttackRange();
                        reach = Math.min(reach, (double)attackRange.getEffectiveMaxRange(this.mc.player));
                        if (!closest.isAttackable() || !attackRange.isWithinRange(this.mc.player, box, 0.0)) {
                            this.stopEntityAction("target is outside the current attack range");
                            return;
                        }
                    }

                    Vec3d eye = this.mc.player.getEyePos();
                    RotationUtils rotations = RotationUtils.getInstance();
                    boolean aimChecked = attack
                        || !this.mc.player.hasVehicle()
                            && !closest.hasVehicle()
                            && (
                                closest instanceof LivingEntity && closest.getType() != EntityType.SHULKER
                                    || closest.getType() == EntityType.END_CRYSTAL
                            );
                    if (aimChecked
                        && !MacroAction.aimAdmits(
                            box, eye, reach, rotations.getServerYaw(), rotations.getServerPitch(), rotations.getSentYaw(), rotations.getSentPitch()
                        )) {
                        this.stopEntityAction("target is out of reach or outside the sent aim");
                        return;
                    }

                    if (attack) {
                        this.mc.interactionManager.attackEntity(this.mc.player, closest);
                        this.mc.player.swingHand(Hand.MAIN_HAND);
                    } else {
                        Vec3d hitx = action.entityHitLocation(closest.getEntityPos(), closest.getHeight());
                        if (action.hasEntityHit
                            && (!hitx.isFinite() || !box.expand(1.0E-6).contains(hitx) || eye.squaredDistanceTo(hitx) > reach * reach)) {
                            this.stopEntityAction("recorded hit is outside the current hitbox or reach");
                            return;
                        }

                        if (!action.hasEntityHit
                            && closest == this.lastInteractAt
                            && this.lastInteractAtFrame == this.currentFrame
                            && this.lastInteractAtAction == this.currentAction - 1) {
                            return;
                        }

                        ActionResult result;
                        if (action.hasEntityHit) {
                            this.lastInteractAt = closest;
                            this.lastInteractAtFrame = this.currentFrame;
                            this.lastInteractAtAction = this.currentAction;
                            result = this.mc.interactionManager.interactEntityAtLocation(this.mc.player, closest, new EntityHitResult(closest, hitx), hand);
                            if (!result.isAccepted()) {
                                result = this.mc.interactionManager.interactEntity(this.mc.player, closest, hand);
                            }
                        } else {
                            result = this.mc.interactionManager.interactEntity(this.mc.player, closest, hand);
                        }

                        if (result instanceof Success success && success.swingSource() == SwingSource.CLIENT) {
                            this.mc.player.swingHand(hand);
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
            this.mc.options.forwardKey.setPressed(false);
            this.mc.options.backKey.setPressed(false);
            this.mc.options.leftKey.setPressed(false);
            this.mc.options.rightKey.setPressed(false);
            this.mc.options.jumpKey.setPressed(false);
            this.mc.options.sneakKey.setPressed(false);
            this.mc.options.sprintKey.setPressed(false);
            this.mc.options.useKey.setPressed(false);
            this.mc.options.attackKey.setPressed(false);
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
