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
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.c2s.play.ChatMessageC2SPacket;
import net.minecraft.network.packet.c2s.play.ButtonClickC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.RenameItemC2SPacket;
import net.minecraft.network.packet.c2s.play.SelectMerchantTradeC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket.Handler;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;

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
        if (this.mc.player != null && this.mc.world != null) {
            this.macroFile = new MacroFile();
            this.macroFile.name = (String)this.macroName.get();
            this.macroFile.recordedAt = System.currentTimeMillis();
            this.macroFile.dimension = this.mc.world.getRegistryKey().getValue().toString();
            this.macroFile.startX = this.mc.player.getX();
            this.macroFile.startY = this.mc.player.getY();
            this.macroFile.startZ = this.mc.player.getZ();
            this.macroFile.startYaw = this.mc.player.getYaw();
            this.macroFile.startPitch = this.mc.player.getPitch();
            this.pendingActions.clear();
            this.menuTracker.clear();
            this.missingMenuNotice = false;
            this.recordingPlayer = this.mc.player;
            this.recordingWorld = this.mc.world;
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
        if (this.mc.player != null && this.mc.world != null && this.macroFile != null) {
            if (this.mc.player == this.recordingPlayer && this.mc.world == this.recordingWorld && !this.mc.player.isDead()) {
                this.menuTracker.tick();
                MacroFrame frame = new MacroFrame();
                frame.hasMovement = (Boolean)this.recordMovement.get();
                if (frame.hasMovement) {
                    frame.yaw = this.mc.player.getYaw();
                    frame.pitch = this.mc.player.getPitch();
                    frame.posX = this.mc.player.getX();
                    frame.posY = this.mc.player.getY();
                    frame.posZ = this.mc.player.getZ();
                }

                frame.movementForward = this.mc.options.forwardKey.isPressed() ? 1.0F : (this.mc.options.backKey.isPressed() ? -1 : 0);
                frame.movementSideways = this.mc.options.leftKey.isPressed() ? 1.0F : (this.mc.options.rightKey.isPressed() ? -1 : 0);
                frame.jumping = this.mc.options.jumpKey.isPressed();
                frame.sneaking = this.mc.options.sneakKey.isPressed();
                frame.sprinting = this.mc.player.isSprinting();
                frame.using = this.mc.options.useKey.isPressed();
                frame.attacking = this.mc.options.attackKey.isPressed();
                frame.selectedSlot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                frame.currentScreenClass = this.mc.currentScreen != null ? this.mc.currentScreen.getClass().getSimpleName() : null;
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
            if (!this.mc.isOnThread()) {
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
                if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ClickSlotC2SPacket packet) {
                    String screenHandler = this.mc.player != null && this.mc.player.currentScreenHandler != null
                        ? this.mc.player.currentScreenHandler.getClass().getSimpleName()
                        : "Unknown";
                    action = MacroAction.clickSlot(packet.slot(), packet.button(), packet.actionType().name(), screenHandler);
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof ButtonClickC2SPacket packet) {
                    action = MacroAction.containerButton(packet.buttonId());
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof RenameItemC2SPacket packet) {
                    action = MacroAction.renameItem(packet.getName());
                } else if ((Boolean)this.recordGuiClicks.get() && event.packet instanceof SelectMerchantTradeC2SPacket packet) {
                    action = MacroAction.selectTrade(packet.getTradeId());
                } else if (event.packet instanceof CloseHandledScreenC2SPacket) {
                    action = MacroAction.closeScreen();
                } else if ((Boolean)this.recordInteractions.get() && event.packet instanceof PlayerInteractBlockC2SPacket packet) {
                    BlockPos pos = packet.getBlockHitResult().getBlockPos();
                    Vec3d hit = packet.getBlockHitResult().getPos();
                    action = MacroAction.interactBlock(
                        pos.getX(),
                        pos.getY(),
                        pos.getZ(),
                        hit.x,
                        hit.y,
                        hit.z,
                        packet.getBlockHitResult().getSide().name(),
                        packet.getHand().name()
                    );
                } else if ((Boolean)this.recordInteractions.get() && event.packet instanceof PlayerInteractItemC2SPacket packet) {
                    action = MacroAction.interactItem(packet.getHand().name());
                } else if (event.packet instanceof PlayerActionC2SPacket packet) {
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
                } else if (event.packet instanceof UpdateSelectedSlotC2SPacket packetx) {
                    action = MacroAction.swapHotbarSlot(packetx.getSelectedSlot());
                } else if ((Boolean)this.recordChat.get() && event.packet instanceof ChatMessageC2SPacket packetx) {
                    action = MacroAction.sendChat(packetx.chatMessage());
                } else if ((Boolean)this.recordInteractions.get()
                    && event.packet instanceof PlayerInteractEntityC2SPacket packetx
                    && this.mc.player != null
                    && this.mc.world != null) {
                    InventoryManager.IPlayerInteractEntityC2SPacket accessor = (InventoryManager.IPlayerInteractEntityC2SPacket)packetx;
                    int entityId = accessor.getTargetEntityId();
                    Entity entity = this.mc.world.getEntityById(entityId);
                    if (entity != null) {
                        String type = Registries.ENTITY_TYPE.getId(entity.getType()).toString();
                        double dx = entity.getX() - this.mc.player.getX();
                        double dy = entity.getY() - this.mc.player.getY();
                        double dz = entity.getZ() - this.mc.player.getZ();
                        action = MacroAction.interactEntity(type, dx, dy, dz, entity.getX(), entity.getY(), entity.getZ(), "MAIN_HAND");
                        action.entityUuid = entity.getUuidAsString();
                        final MacroAction recorded = action;
                        packetx.handle(new Handler() {
                            public void interact(Hand hand) {
                                recorded.hand = hand.name();
                            }

                            public void interactAt(Hand hand, Vec3d pos) {
                                recorded.hand = hand.name();
                                recorded.hasEntityHit = true;
                                recorded.hitX = pos.x;
                                recorded.hitY = pos.y;
                                recorded.hitZ = pos.z;
                            }

                            public void attack() {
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
