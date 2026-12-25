package bep.hax.util;

import bep.hax.modules.ContainerSession;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.ChestType;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.block.entity.ShulkerBoxBlockEntity.AnimationStage;

public final class ContainerOpenTracker {
    private static final ContainerOpenTracker INSTANCE = new ContainerOpenTracker();
    private final ContainerOpenTracker.State<BlockPos, ScreenHandlerType<?>, ScreenHandler> state = new ContainerOpenTracker.State<>();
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

    public synchronized BlockPos position(ScreenHandler menu) {
        return this.context() && menu == MeteorClient.mc.player.currentScreenHandler && this.screen == MeteorClient.mc.currentScreen ? this.state.position(menu) : null;
    }

    public synchronized BlockPos closedPosition(ScreenHandler menu) {
        return this.context() ? this.state.position(menu) : null;
    }

    private boolean context() {
        if (this.player != MeteorClient.mc.player
            || this.level != MeteorClient.mc.world
            || this.connection != MeteorClient.mc.getNetworkHandler()
            || MeteorClient.mc.player == null
            || !MeteorClient.mc.player.isAlive()) {
            this.state.reset();
            this.screen = null;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.world;
            this.connection = MeteorClient.mc.getNetworkHandler();
        }

        return this.player != null && this.level != null && this.connection != null && MeteorClient.mc.player.isAlive();
    }

    @EventHandler
    private synchronized void onSent(Sent event) {
        if (this.context() && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof PlayerInteractBlockC2SPacket packet) {
                BlockPos pos = packet.getBlockHitResult().getBlockPos().toImmutable();
                boolean opens = ContainerOpenTracker.State.mayOpen(
                    packet.getHand() == Hand.MAIN_HAND,
                    InventoryManager.getInstance().getServerInput().sneak(),
                    !MeteorClient.mc.player.getMainHandStack().isEmpty() || !MeteorClient.mc.player.getOffHandStack().isEmpty(),
                    blocked(pos)
                );
                this.state.begin(pos, opens ? ContainerSession.typeAt(pos) : null, System.nanoTime());
                this.screen = null;
            } else if (event.packet instanceof PlayerInteractEntityC2SPacket || event.packet instanceof PlayerInteractItemC2SPacket) {
                this.state.interrupt();
                this.screen = null;
            }
        }
    }

    public static boolean blocked(BlockPos pos) {
        BlockState block = MeteorClient.mc.world.getBlockState(pos);
        if (!(block.getBlock() instanceof ChestBlock)) {
            if (block.isOf(Blocks.ENDER_CHEST)) {
                BlockPos above = pos.up();
                return MeteorClient.mc.world.getBlockState(above).isSolidBlock(MeteorClient.mc.world, above);
            } else {
                return block.getBlock() instanceof ShulkerBoxBlock
                        && MeteorClient.mc.world.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box
                        && box.getAnimationStage() == AnimationStage.CLOSED
                    ? !MeteorClient.mc
                        .world
                        .isSpaceEmpty(
                            ShulkerEntity.calculateBoundingBox(1.0F, (Direction)block.get(ShulkerBoxBlock.FACING), 0.0F, 0.5F, Vec3d.ofBottomCenter(pos))
                                .contract(1.0E-6)
                        )
                    : false;
            }
        } else {
            return ChestBlock.isChestBlocked(MeteorClient.mc.world, pos)
                || block.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE
                    && ChestBlock.isChestBlocked(MeteorClient.mc.world, pos.offset(ChestBlock.getFacing(block)));
        }
    }

    @EventHandler
    private synchronized void onReceive(Receive event) {
        if (!event.isCancelled() && this.context() && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof OpenScreenS2CPacket packet) {
                this.state.acknowledge(packet.getScreenHandlerType(), packet.getSyncId(), System.nanoTime());
            }
        }
    }

    @EventHandler
    private synchronized void onScreen(OpenScreenEvent event) {
        if (!event.isCancelled() && this.context()) {
            if (event.screen instanceof HandledScreen<?> container) {
                ScreenHandler menu = container.getScreenHandler();
                ScreenHandlerType<?> type = menu == MeteorClient.mc.player.playerScreenHandler ? null : typeOf(menu);
                if (type == null) {
                    this.state.interrupt();
                    this.screen = null;
                    return;
                }

                if (this.state.accept(menu, type, menu.syncId)) {
                    this.screen = event.screen;
                }
            } else if (event.screen != null) {
                this.state.interrupt();
                this.screen = null;
            }
        }
    }

    private static ScreenHandlerType<?> typeOf(ScreenHandler menu) {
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
