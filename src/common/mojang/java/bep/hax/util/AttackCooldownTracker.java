package bep.hax.util;

import bep.hax.managers.SwapManager;
import java.util.Objects;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;

public final class AttackCooldownTracker {
    private static AttackCooldownTracker instance;
    private Connection connection;
    private ClientLevel level;
    private LocalPlayer player;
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
        Connection live = MeteorClient.mc.getConnection() == null ? null : MeteorClient.mc.getConnection().getConnection();
        if (live != this.connection || MeteorClient.mc.player != this.player || MeteorClient.mc.level != this.level) {
            this.connection = live;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.level;
            this.ticker.clear();
        }

        return this.connection != null && this.player != null && this.level != null && this.player.isAlive();
    }

    private Item serverItem() {
        int slot = SwapManager.getInstance().getServerSlot();
        return (slot >= 0 && slot <= 8 ? this.player.getInventory().getItem(slot) : this.player.getMainHandItem()).getItem();
    }

    @EventHandler(
        priority = -200
    )
    private void onSent(Sent event) {
        if (observed(event.packet)) {
            Packet<?> packet = event.packet;
            Connection sentOn = event.connection;
            if (!MeteorClient.mc.isSameThread()) {
                MeteorClient.mc.execute(() -> this.onSent(new Sent(packet, sentOn)));
            } else if (this.sync() && sentOn == this.connection) {
                if (packet instanceof ServerboundAcceptTeleportationPacket) {
                    this.ticker.teleportAccepted();
                } else if (packet instanceof ServerboundMovePlayerPacket) {
                    this.ticker.movement(this.serverItem());
                } else if (packet instanceof ServerboundClientTickEndPacket) {
                    this.ticker.tickEnd(this.serverItem());
                } else if (packet instanceof ServerboundSetCarriedItemPacket carried) {
                    int slot = carried.getSlot();
                    if (slot >= 0 && slot <= 8) {
                        this.ticker.held(this.player.getInventory().getItem(slot).getItem());
                    }
                } else {
                    if (packet instanceof ServerboundInteractPacket attack && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)attack).isAttackPacket()) {
                        VanillaCrystalAttack.onAttackSent(
                            attack, this.ticker.ticks(), strength(this.ticker.ticks(), this.player.getAttributeValue(Attributes.ATTACK_SPEED))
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
            || packet instanceof ServerboundMovePlayerPacket
            || packet instanceof ServerboundClientTickEndPacket
            || packet instanceof ServerboundAcceptTeleportationPacket
            || packet instanceof ServerboundSetCarriedItemPacket;
    }

    static boolean resetsCharge(Packet<?> packet) {
        if (isAttack(packet) || packet instanceof ServerboundSwingPacket) {
            return true;
        } else {
            return packet instanceof ServerboundPlayerActionPacket action ? resetsCharge(action.getAction(), action.getDirection()) : false;
        }
    }

    static boolean spendsServerCharge(Packet<?> packet) {
        return isAttack(packet) || packet instanceof ServerboundSwingPacket || packet instanceof ServerboundPlayerActionPacket action && action.getAction() == Action.STAB;
    }

    private static boolean isAttack(Packet<?> packet) {
        return packet instanceof ServerboundInteractPacket && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).isAttackPacket();
    }

    static boolean resetsCharge(Action action, Direction direction) {
        return action == Action.STAB || action == Action.ABORT_DESTROY_BLOCK && direction == Direction.DOWN;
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
