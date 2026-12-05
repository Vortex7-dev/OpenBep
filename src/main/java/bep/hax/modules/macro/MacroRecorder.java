package bep.hax.modules.macro;

import bep.hax.Bep;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket.Handler;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public class MacroRecorder extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<String> macroName = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("macro-name")).description("Name for the saved macro file.")).defaultValue("macro")).build());
    private final Setting<Boolean> recordMovement = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("record-movement"))
                        .description("Record position and rotation changes."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> recordGuiClicks = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("record-gui-clicks"))
                        .description("Record inventory and GUI slot clicks."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> recordInteractions = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("record-interactions"))
                        .description("Record block and entity interactions."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> recordChat = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("record-chat"))
                        .description("Record chat messages sent."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> skipIdle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("skip-idle"))
                        .description(
                            "Saves the macro without its idle ticks (nothing pressed or sent and nothing moving), so it plays faster. Pauses ended by a push, a teleport or a screen opening are kept, and the recorded click spacing stays known to the player."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> autoStopTicks = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("auto-stop-ticks"))
                        .description("Automatically stop recording after this many ticks (0 = disabled)."))
                    .defaultValue(0))
                .min(0)
                .sliderMax(6000)
                .build()
        );
    private MacroFile macroFile;
    private final List<MacroAction> pendingActions = new ArrayList<>();
    private final MacroMenuTracker menuTracker = new MacroMenuTracker();
    private boolean missingMenuNotice;
    private Object recordingPlayer;
    private Object recordingWorld;

    public MacroRecorder() {
        super(Bep.CATEGORY, "macro-recorder", "Records player actions to a macro file.");
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.level != null) {
            this.macroFile = new MacroFile();
            this.macroFile.name = (String)this.macroName.get();
            this.macroFile.recordedAt = System.currentTimeMillis();
            this.macroFile.dimension = this.mc.level.dimension().identifier().toString();
            this.macroFile.startX = this.mc.player.getX();
            this.macroFile.startY = this.mc.player.getY();
            this.macroFile.startZ = this.mc.player.getZ();
            this.macroFile.startYaw = this.mc.player.getYRot();
            this.macroFile.startPitch = this.mc.player.getXRot();
            this.pendingActions.clear();
            this.menuTracker.clear();
            this.missingMenuNotice = false;
            this.recordingPlayer = this.mc.player;
            this.recordingWorld = this.mc.level;
            this.info("Recording started. Name: %s", new Object[]{this.macroName.get()});
        } else {
            this.toggle();
        }
    }

    public void onDeactivate() {
        if (this.macroFile != null && !this.macroFile.frames.isEmpty()) {
            int recorded = this.macroFile.frames.size();
            if ((Boolean)this.skipIdle.get()) {
                this.macroFile.frames = MacroPlaybackRules.withoutIdle(this.macroFile.frames);
            }

            this.macroFile.totalTicks = this.macroFile.frames.size();
            MacroFileManager.save(this.macroFile);
            this.info(
                "Recording saved: %s.json (%s ticks%s)",
                new Object[]{
                    this.macroFile.name,
                    this.macroFile.totalTicks,
                    recorded > this.macroFile.totalTicks ? Lang.f(", %s idle skipped", recorded - this.macroFile.totalTicks) : ""
                }
            );
        }

        this.macroFile = null;
        this.pendingActions.clear();
        this.menuTracker.clear();
        this.recordingPlayer = null;
        this.recordingWorld = null;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && this.macroFile != null) {
            if (this.mc.player == this.recordingPlayer && this.mc.level == this.recordingWorld && !this.mc.player.isDeadOrDying()) {
                this.menuTracker.tick();
                MacroFrame frame = new MacroFrame();
                frame.hasMovement = (Boolean)this.recordMovement.get();
                if (frame.hasMovement) {
                    frame.yaw = this.mc.player.getYRot();
                    frame.pitch = this.mc.player.getXRot();
                    frame.posX = this.mc.player.getX();
                    frame.posY = this.mc.player.getY();
                    frame.posZ = this.mc.player.getZ();
                }

                frame.movementForward = this.mc.options.keyUp.isDown() ? 1.0F : (this.mc.options.keyDown.isDown() ? -1 : 0);
                frame.movementSideways = this.mc.options.keyLeft.isDown() ? 1.0F : (this.mc.options.keyRight.isDown() ? -1 : 0);
                frame.jumping = this.mc.options.keyJump.isDown();
                frame.sneaking = this.mc.options.keyShift.isDown();
                frame.sprinting = this.mc.player.isSprinting();
                frame.using = this.mc.options.keyUse.isDown();
                frame.attacking = this.mc.options.keyAttack.isDown();
                frame.selectedSlot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                frame.currentScreenClass = this.mc.screen != null ? this.mc.screen.getClass().getSimpleName() : null;
                synchronized (this.pendingActions) {
                    frame.actions.addAll(this.pendingActions);
                    this.pendingActions.clear();
                }

                this.macroFile.frames.add(frame);
                if ((Integer)this.autoStopTicks.get() > 0 && this.macroFile.frames.size() >= (Integer)this.autoStopTicks.get()) {
                    this.info("Auto-stop reached (%s ticks).", new Object[]{this.autoStopTicks.get()});
                    this.toggle();
                }
            } else {
                this.warning("Player or world changed, stopping recording.", new Object[0]);
                this.toggle();
            }
        }
    }

    @EventHandler
    private void onPacketSend(Sent event) {
        if (this.macroFile != null) {
            if (!this.mc.isSameThread()) {
                if (MacroMenuTracker.affectsMenu(event.packet)) {
                    MacroFile recording = this.macroFile;
                    this.mc.execute(() -> {
                        if (this.isActive() && this.macroFile == recording) {
                            this.error("Container action arrived outside the client thread, stopping recording.", new Object[0]);
                            this.toggle();
                        }
                    });
                }
            } else {
                MacroAction action = null;
                if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ServerboundContainerClickPacket packet) {
                    String screenHandler = this.mc.player != null && this.mc.player.containerMenu != null
                        ? this.mc.player.containerMenu.getClass().getSimpleName()
                        : "Unknown";
                    action = MacroAction.clickSlot(packet.slotNum(), packet.buttonNum(), packet.clickType().name(), screenHandler);
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ServerboundContainerButtonClickPacket packet) {
                    action = MacroAction.containerButton(packet.buttonId());
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ServerboundRenameItemPacket packet) {
                    action = MacroAction.renameItem(packet.getName());
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ServerboundSelectTradePacket packet) {
                    action = MacroAction.selectTrade(packet.getItem());
                } else if (event.packet instanceof ServerboundContainerClosePacket) {
                    action = MacroAction.closeScreen();
                } else if ((Boolean)this.recordInteractions.get() && event.packet instanceof ServerboundUseItemOnPacket packet) {
                    BlockPos pos = packet.getHitResult().getBlockPos();
                    Vec3 hit = packet.getHitResult().getLocation();
                    action = MacroAction.interactBlock(
                        pos.getX(),
                        pos.getY(),
                        pos.getZ(),
                        hit.x,
                        hit.y,
                        hit.z,
                        packet.getHitResult().getDirection().name(),
                        packet.getHand().name()
                    );
                } else if ((Boolean)this.recordInteractions.get() && event.packet instanceof ServerboundUseItemPacket packet) {
                    action = MacroAction.interactItem(packet.getHand().name());
                } else if (event.packet instanceof ServerboundPlayerActionPacket packet) {
                    Action packetAction = packet.getAction();
                    if (packetAction == Action.DROP_ITEM) {
                        action = MacroAction.dropItem(false);
                    } else if (packetAction == Action.DROP_ALL_ITEMS) {
                        action = MacroAction.dropItem(true);
                    } else if ((Boolean)this.recordInteractions.get() && (packetAction == Action.START_DESTROY_BLOCK || packetAction == Action.STOP_DESTROY_BLOCK)) {
                        action = MacroAction.attackBlock(
                            packet.getPos().getX(),
                            packet.getPos().getY(),
                            packet.getPos().getZ(),
                            packet.getDirection().name()
                        );
                    }
                } else if (event.packet instanceof ServerboundSetCarriedItemPacket packetx) {
                    action = MacroAction.swapHotbarSlot(packetx.getSlot());
                } else if ((Boolean)this.recordChat.get() && event.packet instanceof ServerboundChatPacket packetx) {
                    action = MacroAction.sendChat(packetx.message());
                } else if ((Boolean)this.recordInteractions.get()
                    && event.packet instanceof ServerboundInteractPacket packetx
                    && this.mc.player != null
                    && this.mc.level != null) {
                    InventoryManager.IPlayerInteractEntityC2SPacket accessor = (InventoryManager.IPlayerInteractEntityC2SPacket)packetx;
                    int entityId = accessor.getTargetEntityId();
                    Entity entity = this.mc.level.getEntity(entityId);
                    if (entity != null) {
                        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
                        double dx = entity.getX() - this.mc.player.getX();
                        double dy = entity.getY() - this.mc.player.getY();
                        double dz = entity.getZ() - this.mc.player.getZ();
                        action = MacroAction.interactEntity(type, dx, dy, dz, entity.getX(), entity.getY(), entity.getZ(), "MAIN_HAND");
                        action.entityUuid = entity.getStringUUID();
                        final MacroAction recorded = action;
                        packetx.dispatch(new Handler() {
                            public void onInteraction(InteractionHand hand) {
                                recorded.hand = hand.name();
                            }

                            public void onInteraction(InteractionHand hand, Vec3 pos) {
                                recorded.hand = hand.name();
                                recorded.hasEntityHit = true;
                                recorded.hitX = pos.x;
                                recorded.hitY = pos.y;
                                recorded.hitZ = pos.z;
                            }

                            public void onAttack() {
                                recorded.type = MacroAction.Type.ATTACK_ENTITY;
                            }
                        });
                    }
                }

                if (action != null) {
                    if (MacroPlaybackRules.isGuiAction(action.type)) {
                        action.menu = this.menuTracker.current();
                        if ((action.menu == null || action.menu.source() == null) && !this.missingMenuNotice) {
                            this.warning("Menu identity is unknown. Start recording before opening the container for verified playback.", new Object[0]);
                            this.missingMenuNotice = true;
                        }
                    }

                    synchronized (this.pendingActions) {
                        this.pendingActions.add(action);
                    }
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
    private void onGameLeft(GameLeftEvent event) {
        if (this.isActive()) {
            this.toggle();
        }
    }

    public String getInfoString() {
        return this.macroFile != null ? Lang.f("%s ticks", this.macroFile.frames.size()) : null;
    }
}
