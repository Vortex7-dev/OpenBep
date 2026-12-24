package bep.hax.util;

import bep.hax.managers.SwapManager;
import java.util.Objects;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Item;
import net.minecraft.util.math.Direction;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;

public final class AttackCooldownTracker {
    private static AttackCooldownTracker instance;
    private ClientConnection connection;
    private ClientWorld level;
    private ClientPlayerEntity player;
    private final AttackCooldownTracker.Ticker ticker = new AttackCooldownTracker.Ticker();

    private AttackCooldownTracker() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static AttackCooldownTracker getInstance() {
        if (instance == null) {
            instance = new AttackCooldownTracker();
        }

        return instance;
    }

    private boolean sync() {
        ClientConnection live = MeteorClient.mc.getNetworkHandler() == null ? null : MeteorClient.mc.getNetworkHandler().getConnection();
        if (live != this.connection || MeteorClient.mc.player != this.player || MeteorClient.mc.world != this.level) {
            this.connection = live;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.world;
            this.ticker.clear();
        }

        return this.connection != null && this.player != null && this.level != null && this.player.isAlive();
    }

    private Item serverItem() {
        int slot = SwapManager.getInstance().getServerSlot();
        return (slot >= 0 && slot <= 8 ? this.player.getInventory().getStack(slot) : this.player.getMainHandStack()).getItem();
    }

    @EventHandler(
        priority = -200
    )
    private void onSent(Sent event) {
        if (observed(event.packet)) {
            Packet<?> packet = event.packet;
            ClientConnection sentOn = event.connection;
            if (!MeteorClient.mc.isOnThread()) {
                MeteorClient.mc.execute(() -> this.onSent(new Sent(packet, sentOn)));
            } else if (this.sync() && sentOn == this.connection) {
                if (packet instanceof TeleportConfirmC2SPacket) {
                    this.ticker.teleportAccepted();
                } else if (packet instanceof PlayerMoveC2SPacket) {
                    this.ticker.movement(this.serverItem());
                } else if (packet instanceof ClientTickEndC2SPacket) {
                    this.ticker.tickEnd(this.serverItem());
                } else if (packet instanceof UpdateSelectedSlotC2SPacket carried) {
                    int slot = carried.getSelectedSlot();
                    if (slot >= 0 && slot <= 8) {
                        this.ticker.held(this.player.getInventory().getStack(slot).getItem());
                    }
                } else {
                    if (packet instanceof PlayerInteractEntityC2SPacket attack && ((InventoryManager.IPlayerInteractEntityC2SPacket)attack).isAttackPacket()) {
                        VanillaCrystalAttack.onAttackSent(
                            attack, this.ticker.ticks(), strength(this.ticker.ticks(), this.player.getAttributeValue(EntityAttributes.ATTACK_SPEED))
                        );
                    }

                    if (spendsServerCharge(packet)) {
                        this.ticker.attacked();
                    } else {
                        this.ticker.reset();
                    }
                }
            }
        }
    }

    static boolean observed(Packet<?> packet) {
        return resetsCharge(packet)
            || packet instanceof PlayerMoveC2SPacket
            || packet instanceof ClientTickEndC2SPacket
            || packet instanceof TeleportConfirmC2SPacket
            || packet instanceof UpdateSelectedSlotC2SPacket;
    }

    static boolean resetsCharge(Packet<?> packet) {
        if (isAttack(packet) || packet instanceof HandSwingC2SPacket) {
            return true;
        } else {
            return packet instanceof PlayerActionC2SPacket action ? resetsCharge(action.getAction(), action.getDirection()) : false;
        }
    }

    static boolean spendsServerCharge(Packet<?> packet) {
        return isAttack(packet) || packet instanceof HandSwingC2SPacket || packet instanceof PlayerActionC2SPacket action && BepCompat.stabAction(action.getAction());
    }

    private static boolean isAttack(Packet<?> packet) {
        return packet instanceof PlayerInteractEntityC2SPacket && ((InventoryManager.IPlayerInteractEntityC2SPacket)packet).isAttackPacket();
    }

    static boolean resetsCharge(Action action, Direction direction) {
        return BepCompat.stabAction(action) || action == Action.ABORT_DESTROY_BLOCK && direction == Direction.DOWN;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.connection = null;
        this.player = null;
        this.level = null;
        this.ticker.clear();
    }

    public int ticks() {
        return this.sync() ? this.ticker.ticks() : 0;
    }

    public int serverCharge() {
        return this.sync() && this.ticker.holds(this.serverItem()) ? this.ticker.charge() : 0;
    }

    static float strength(double ticks, double speed) {
        return Double.isFinite(speed) && !(speed <= 0.0) && Double.isFinite(ticks) ? (float)Math.clamp((ticks + 0.5) / (20.0 / speed), 0.0, 1.0) : 0.0F;
    }

    static final class Ticker {
        private int ticks;
        private int charge;
        private Object held;
        private Object ticked;
        private boolean stackChanged;
        private boolean movedBeforeTickEnd;
        private boolean teleportConfirm;

        Ticker() {
        }

        int ticks() {
            return this.ticks;
        }

        int charge() {
            return Objects.equals(this.held, this.ticked) ? this.charge : 0;
        }

        boolean holds(Object item) {
            return Objects.equals(this.held, item);
        }

        void clear() {
            this.ticks = this.charge = 0;
            this.held = this.ticked = null;
            this.stackChanged = this.movedBeforeTickEnd = this.teleportConfirm = false;
        }

        void reset() {
            this.ticks = 0;
        }

        void attacked() {
            this.ticks = this.charge = 0;
        }

        void held(Object item) {
            if (!Objects.equals(this.held, item)) {
                this.ticks = 0;
                this.stackChanged = true;
            }

            this.held = item;
        }

        void teleportAccepted() {
            this.teleportConfirm = true;
        }

        void movement(Object item) {
            if (this.teleportConfirm) {
                this.teleportConfirm = false;
            } else {
                this.movedBeforeTickEnd = true;
                this.tick(item);
            }
        }

        void tickEnd(Object item) {
            if (!this.movedBeforeTickEnd) {
                this.tick(item);
            }

            this.movedBeforeTickEnd = false;
        }

        private void tick(Object item) {
            if (!this.stackChanged && this.ticks < Integer.MAX_VALUE) {
                this.ticks++;
            }

            if (this.charge < Integer.MAX_VALUE) {
                this.charge++;
            }

            if (!Objects.equals(this.ticked, item)) {
                this.charge = 0;
            }

            this.ticked = item;
            this.held(item);
            this.stackChanged = false;
        }
    }
}
