package bep.hax.util;

import bep.hax.modules.ContainerSession;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity.AnimationStatus;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;

public final class ContainerOpenTracker {
    private static final ContainerOpenTracker INSTANCE = new ContainerOpenTracker();
    private final ContainerOpenTracker.State<BlockPos, MenuType<?>, AbstractContainerMenu> state = new ContainerOpenTracker.State<>();
    private Object player;
    private Object level;
    private Object connection;
    private Object screen;

    private ContainerOpenTracker() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ContainerOpenTracker get() {
        return INSTANCE;
    }

    public synchronized BlockPos position(AbstractContainerMenu menu) {
        return this.context() && menu == MeteorClient.mc.player.containerMenu && this.screen == MeteorClient.mc.gui.screen() ? this.state.position(menu) : null;
    }

    public synchronized BlockPos closedPosition(AbstractContainerMenu menu) {
        return this.context() ? this.state.position(menu) : null;
    }

    private boolean context() {
        if (this.player != MeteorClient.mc.player
            || this.level != MeteorClient.mc.level
            || this.connection != MeteorClient.mc.getConnection()
            || MeteorClient.mc.player == null
            || !MeteorClient.mc.player.isAlive()) {
            this.state.reset();
            this.screen = null;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.level;
            this.connection = MeteorClient.mc.getConnection();
        }

        return this.player != null && this.level != null && this.connection != null && MeteorClient.mc.player.isAlive();
    }

    @EventHandler
    private synchronized void onSent(Sent event) {
        if (this.context() && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (event.packet instanceof ServerboundUseItemOnPacket packet) {
                BlockPos pos = BepCompat.hitResult(packet).getBlockPos().immutable();
                boolean opens = ContainerOpenTracker.State.mayOpen(
                    BepCompat.hand(packet) == InteractionHand.MAIN_HAND,
                    InventoryManager.getInstance().getServerInput().shift(),
                    !MeteorClient.mc.player.getMainHandItem().isEmpty() || !MeteorClient.mc.player.getOffhandItem().isEmpty(),
                    blocked(pos)
                );
                this.state.begin(pos, opens ? ContainerSession.typeAt(pos) : null, System.nanoTime());
                this.screen = null;
            } else if (event.packet instanceof ServerboundInteractPacket || event.packet instanceof ServerboundUseItemPacket) {
                this.state.interrupt();
                this.screen = null;
            }
        }
    }

    public static boolean blocked(BlockPos pos) {
        BlockState block = MeteorClient.mc.level.getBlockState(pos);
        if (!(block.getBlock() instanceof ChestBlock)) {
            if (block.is(Blocks.ENDER_CHEST)) {
                BlockPos above = pos.above();
                return MeteorClient.mc.level.getBlockState(above).isRedstoneConductor(MeteorClient.mc.level, above);
            } else {
                return block.getBlock() instanceof ShulkerBoxBlock
                        && MeteorClient.mc.level.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box
                        && box.getAnimationStatus() == AnimationStatus.CLOSED
                    ? !MeteorClient.mc
                        .level
                        .noCollision(
                            Shulker.getProgressDeltaAabb(1.0F, (Direction)block.getValue(ShulkerBoxBlock.FACING), 0.0F, 0.5F, Vec3.atBottomCenterOf(pos))
                                .deflate(1.0E-6)
                        )
                    : false;
            }
        } else {
            return ChestBlock.isChestBlockedAt(MeteorClient.mc.level, pos)
                || block.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && ChestBlock.isChestBlockedAt(MeteorClient.mc.level, pos.relative(ChestBlock.getConnectedDirection(block)));
        }
    }

    @EventHandler
    private synchronized void onReceive(Receive event) {
        if (!event.isCancelled() && this.context() && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (event.packet instanceof ClientboundOpenScreenPacket packet) {
                this.state.acknowledge(packet.getType(), packet.getContainerId(), System.nanoTime());
            }
        }
    }

    @EventHandler
    private synchronized void onScreen(OpenScreenEvent event) {
        if (!event.isCancelled() && this.context()) {
            if (event.screen instanceof AbstractContainerScreen<?> container) {
                AbstractContainerMenu menu = container.getMenu();
                MenuType<?> type = menu == MeteorClient.mc.player.inventoryMenu ? null : typeOf(menu);
                if (type == null) {
                    this.state.interrupt();
                    this.screen = null;
                    return;
                }

                if (this.state.accept(menu, type, menu.containerId)) {
                    this.screen = event.screen;
                }
            } else if (event.screen != null) {
                this.state.interrupt();
                this.screen = null;
            }
        }
    }

    private static MenuType<?> typeOf(AbstractContainerMenu menu) {
        try {
            return menu.getType();
        } catch (UnsupportedOperationException ignored) {
            return null;
        }
    }

    @EventHandler
    private synchronized void onLeft(GameLeftEvent event) {
        this.state.reset();
        this.player = this.level = this.connection = this.screen = null;
    }

    static final class State<P, T, M> {
        private static final long TIMEOUT = 5000000000L;
        private P position;
        private T type;
        private M menu;
        private boolean pending;
        private boolean ambiguous;
        private boolean acknowledged;
        private int id;
        private long started;

        State() {
        }

        static boolean mayOpen(boolean mainHand, boolean secondaryUse, boolean holdingItem, boolean blocked) {
            return mainHand && (!secondaryUse || !holdingItem) && !blocked;
        }

        void begin(P position, T type, long now) {
            if ((this.pending || this.acknowledged || this.ambiguous) && now - this.started > 5000000000L) {
                this.pending = this.acknowledged = this.ambiguous = false;
            }

            if (!this.pending && !this.acknowledged && !this.ambiguous) {
                this.position = position;
                this.type = type;
                this.menu = null;
                this.pending = type != null;
                this.started = now;
            } else {
                this.interrupt();
                this.ambiguous = true;
                this.started = now;
            }
        }

        void acknowledge(T type, int id, long now) {
            boolean accept = this.pending && !this.ambiguous && this.type == type && now - this.started <= 5000000000L;
            this.pending = false;
            this.ambiguous = false;
            this.acknowledged = accept;
            this.id = id;
            if (!accept) {
                this.position = null;
                this.menu = null;
            }
        }

        boolean accept(M menu, T type, int id) {
            if (this.acknowledged && this.type == type && this.id == id) {
                this.acknowledged = false;
                this.menu = menu;
                return true;
            } else {
                this.interrupt();
                return false;
            }
        }

        P position(M menu) {
            return menu != null && menu == this.menu ? this.position : null;
        }

        void interrupt() {
            this.ambiguous = this.ambiguous | (this.pending || this.acknowledged);
            this.pending = this.acknowledged = false;
            this.position = null;
            this.menu = null;
        }

        void reset() {
            this.interrupt();
            this.ambiguous = false;
        }
    }
}
