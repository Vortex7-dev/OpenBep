package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.InventoryManager;
import bep.hax.util.PacketRateLimiter;
import bep.hax.util.StrictDirection;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;

public class AntiCheat extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgLimiter = this.settings.createGroup("Packet Limiter");
    private final SettingGroup sgSwing = this.settings.createGroup("Swing");

    private final Setting<StrictDirection.Mode> strictDirection = this.sgGeneral
        .add(new EnumSetting.Builder<StrictDirection.Mode>()
            .name("strict-direction")
            .description("Placement face filter for blocks placed through PlacementUtils: OFF disables, NCP avoids non-full neighbour faces, GRIM adds the body-based up/down rule.")
            .defaultValue(StrictDirection.Mode.NCP)
            .build());
    private final Setting<Boolean> limiter = this.sgLimiter
        .add(new BoolSetting.Builder()
            .name("limiter")
            .description("Caps outgoing interaction packets per second (2b2t-style). Movement, keepalive, teleport ack and container close are never dropped; destroy actions and firework uses get the higher important limits.")
            .defaultValue(true)
            .build());
    private final Setting<Integer> globalLimit = this.sgLimiter
        .add(new IntSetting.Builder()
            .name("global-limit")
            .description("Max interaction/use packets per second.")
            .defaultValue(280)
            .min(20)
            .sliderRange(20, 400)
            .build());
    private final Setting<Integer> globalImportantLimit = this.sgLimiter
        .add(new IntSetting.Builder()
            .name("global-important-limit")
            .description("Higher per-second cap for destroy actions, offhand swaps and firework uses.")
            .defaultValue(320)
            .min(20)
            .sliderRange(20, 500)
            .build());
    private final Setting<Integer> interactLimit = this.sgLimiter
        .add(new IntSetting.Builder()
            .name("interact-limit")
            .description("Max entity/block action packets (attack, dig) per second. Swings are dropped past this cap.")
            .defaultValue(90)
            .min(10)
            .sliderRange(10, 200)
            .build());
    private final Setting<Integer> interactImportantLimit = this.sgLimiter
        .add(new IntSetting.Builder()
            .name("interact-important-limit")
            .description("Higher per-second cap for important entity/block action packets.")
            .defaultValue(100)
            .min(10)
            .sliderRange(10, 250)
            .build());
    private final Setting<Boolean> swing = this.sgSwing
        .add(new BoolSetting.Builder()
            .name("swing")
            .description("Master switch for the swing filters below. A disabled swing keeps its client-side animation but no swing packet is sent.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> placeSwing = this.sgSwing
        .add(new BoolSetting.Builder()
            .name("place-swing")
            .description("Send a swing packet after placing/using an item.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> hitSwing = this.sgSwing
        .add(new BoolSetting.Builder()
            .name("hit-swing")
            .description("Send a swing packet after attacking an entity.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> miningSwing = this.sgSwing
        .add(new BoolSetting.Builder()
            .name("mining-swing")
            .description("Send swing packets while mining.")
            .defaultValue(false)
            .build());

    private final PacketRateLimiter packetLimiter = new PacketRateLimiter();
    private boolean mining;
    private SwingKind lastKind = SwingKind.NONE;
    private long lastKindMs;

    public AntiCheat() {
        super(Bep.CATEGORY, "AntiCheat", "Central anticheat hardening: outgoing packet limiter, swing filtering and strict block placement directions.");
    }

    @Override
    public void onActivate() {
        this.reset();
        this.syncSettings();
    }

    @Override
    public void onDeactivate() {
        StrictDirection.setMode(StrictDirection.Mode.OFF);
        this.packetLimiter.reset();
        this.reset();
    }

    private void reset() {
        this.mining = false;
        this.lastKind = SwingKind.NONE;
        this.lastKindMs = 0L;
    }

    private void syncSettings() {
        StrictDirection.setMode((StrictDirection.Mode)this.strictDirection.get());
        this.packetLimiter.globalLimit = (Integer)this.globalLimit.get();
        this.packetLimiter.globalImportantLimit = (Integer)this.globalImportantLimit.get();
        this.packetLimiter.interactLimit = (Integer)this.interactLimit.get();
        this.packetLimiter.interactImportantLimit = (Integer)this.interactImportantLimit.get();
    }

    @EventHandler
    private void onTick(Post event) {
        this.syncSettings();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.packetLimiter.reset();
        this.reset();
    }

    @EventHandler(
        priority = -1000
    )
    private void onPacketSend(Send event) {
        if (event.isCancelled() || this.mc.player == null) {
            return;
        }

        Packet<?> packet = event.packet;
        if ((Boolean)this.swing.get() && packet instanceof HandSwingC2SPacket) {
            SwingKind kind = this.currentSwingKind();
            if (this.isSuppressed(kind)) {
                event.cancel();
                return;
            }
        }

        if ((Boolean)this.limiter.get()) {
            this.syncSettings();
            if (this.packetLimiter.shouldCancelPacket(packet)) {
                event.cancel();
                return;
            }
        }

        this.trackSwingContext(packet);
    }

    private SwingKind currentSwingKind() {
        if (this.mining) {
            return SwingKind.MINING;
        }

        return System.currentTimeMillis() - this.lastKindMs <= 250L ? this.lastKind : SwingKind.NONE;
    }

    private boolean isSuppressed(SwingKind kind) {
        switch (kind) {
            case PLACE:
                return !(Boolean)this.placeSwing.get();
            case HIT:
                return !(Boolean)this.hitSwing.get();
            case MINING:
                return !(Boolean)this.miningSwing.get();
            default:
                return false;
        }
    }

    private void trackSwingContext(Packet<?> packet) {
        long now = System.currentTimeMillis();
        if (packet instanceof PlayerActionC2SPacket action) {
            if (action.getAction() == PlayerActionC2SPacket.Action.START_DESTROY_BLOCK) {
                this.mining = true;
                this.lastKind = SwingKind.NONE;
            } else if (action.getAction() == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK
                || action.getAction() == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK) {
                this.mining = false;
                this.lastKind = SwingKind.NONE;
            }
        } else if (packet instanceof PlayerInteractEntityC2SPacket interact) {
            if (((InventoryManager.IPlayerInteractEntityC2SPacket)interact).isAttackPacket()) {
                this.lastKind = SwingKind.HIT;
                this.lastKindMs = now;
            }
        } else if (packet instanceof PlayerInteractBlockC2SPacket || packet instanceof PlayerInteractItemC2SPacket) {
            this.lastKind = SwingKind.PLACE;
            this.lastKindMs = now;
        } else if (packet instanceof HandSwingC2SPacket) {
            this.lastKind = SwingKind.NONE;
        }
    }

    private enum SwingKind {
        NONE,
        PLACE,
        HIT,
        MINING
    }
}
