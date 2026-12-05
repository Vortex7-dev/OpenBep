package bep.hax.managers;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.entity.attribute.EntityAttributes;

public final class MiningManager {
    private static final MiningManager INSTANCE = new MiningManager();
    private static final Object CONTROLLER = new Object();
    private final MiningManager.Lease<BlockPos> lease = new MiningManager.Lease<>();
    private Object player;
    private Object level;
    private Object connection;

    private MiningManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static MiningManager get() {
        return INSTANCE;
    }

    public boolean controllerAction(BlockPos pos) {
        if (!this.context()) {
            return false;
        } else {
            double reach = MeteorClient.mc.player.getAttributeValue(EntityAttributes.BLOCK_INTERACTION_RANGE) + 1.0;
            if (new Box(pos).squaredMagnitude(MeteorClient.mc.player.getEyePos()) >= reach * reach) {
                this.lease.cancelStop();
                return false;
            } else {
                return this.lease
                    .control(
                        CONTROLLER, pos.toImmutable(), !MeteorClient.mc.interactionManager.isBreakingBlock() && !MeteorClient.mc.interactionManager.getCurrentGameMode().isCreative()
                    );
            }
        }
    }

    public boolean controllerMayStop() {
        return !this.context() || this.lease.mayStop(CONTROLLER, MeteorClient.mc.interactionManager.isBreakingBlock());
    }

    public void controllerReturned() {
        if (this.context()) {
            this.lease.controlReturned(CONTROLLER, MeteorClient.mc.interactionManager.isBreakingBlock());
        } else {
            this.lease.cancelStop();
        }
    }

    public boolean controllerDigging() {
        return this.context() && this.lease.engagedBy(CONTROLLER);
    }

    public boolean mayRequest(Object owner, BlockPos pos) {
        return this.context() && this.lease.mayRequest(CONTROLLER, owner, pos);
    }

    public boolean beginPacket(Object owner, BlockPos pos) {
        return this.context() && !MeteorClient.mc.interactionManager.isBreakingBlock() && this.lease.acquire(owner, pos.toImmutable());
    }

    public boolean owns(Object owner, BlockPos pos) {
        return this.context() && this.lease.owns(owner, pos);
    }

    public void endPacket(Object owner, BlockPos pos) {
        if (this.context()) {
            this.lease.release(owner, pos);
        }
    }

    public void releaseOwner(Object owner) {
        if (this.context()) {
            this.lease.releaseOwner(owner);
        }
    }

    private boolean context() {
        if (this.player != MeteorClient.mc.player
            || this.level != MeteorClient.mc.world
            || this.connection != MeteorClient.mc.getNetworkHandler()
            || MeteorClient.mc.player != null && !MeteorClient.mc.player.isAlive()) {
            this.lease.reset();
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.world;
            this.connection = MeteorClient.mc.getNetworkHandler();
        }

        return this.player != null
            && this.level != null
            && this.connection != null
            && MeteorClient.mc.interactionManager != null
            && MeteorClient.mc.player.isAlive();
    }

    @EventHandler(
        priority = -200
    )
    private void onStart(StartBreakingBlockEvent event) {
        if (this.context() && this.lease.packetOwned(CONTROLLER)) {
            event.cancel();
        }
    }

    @EventHandler(
        priority = 202
    )
    private void onTick(Pre event) {
        if (this.context()) {
            this.lease.nextTick();
            this.lease.expireControl(CONTROLLER);
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.lease.reset();
        this.player = this.level = this.connection = null;
    }

    static final class Lease<T> {
        private Object owner;
        private T target;
        private long tick;
        private long released = -1L;
        private long refreshed;
        private boolean engaged;
        private boolean stopping;
        private boolean stopAborts;

        Lease() {
        }

        boolean acquire(Object owner, T target) {
            if (owner == null || target == null || this.released == this.tick) {
                return false;
            } else if (this.owner != null) {
                return this.owns(owner, target);
            } else {
                this.owner = owner;
                this.target = target;
                this.engaged = false;
                return true;
            }
        }

        boolean owns(Object owner, T target) {
            return owner != null && this.owner == owner && this.target.equals(target);
        }

        boolean release(Object owner, T target) {
            if (!this.owns(owner, target)) {
                return false;
            } else {
                this.owner = null;
                this.target = null;
                this.engaged = false;
                this.released = this.tick;
                return true;
            }
        }

        boolean releaseOwner(Object owner) {
            return owner != null && this.owner == owner && this.release(owner, this.target);
        }

        boolean control(Object controller, T target, boolean passThrough) {
            this.stopping = false;
            if (this.owner == null) {
                if (!this.acquire(controller, target)) {
                    return false;
                }
            } else {
                if (this.owner != controller) {
                    return passThrough;
                }

                this.target = target;
            }

            this.refreshed = this.tick;
            return true;
        }

        void controlReturned(Object controller, boolean destroying) {
            if (this.stopping) {
                this.stopping = false;
                if (this.stopAborts && this.owner == controller) {
                    this.release(controller, this.target);
                }
            } else if (this.owner == controller) {
                this.engaged = destroying;
                if (!destroying) {
                    this.release(controller, this.target);
                }
            }
        }

        boolean mayStop(Object controller, boolean destroying) {
            if (this.owner != null && this.owner != controller) {
                return false;
            } else {
                this.stopping = true;
                this.stopAborts = destroying;
                return true;
            }
        }

        void cancelStop() {
            this.stopping = false;
        }

        boolean mayRequest(Object controller, Object owner, T target) {
            return this.owner == null || this.owner == owner || this.owner == controller && !this.engaged && target.equals(this.target);
        }

        boolean engagedBy(Object controller) {
            return this.owner == controller && this.engaged;
        }

        boolean packetOwned(Object controller) {
            return this.owner != null && this.owner != controller;
        }

        void expireControl(Object controller) {
            this.stopping = false;
            if (this.owner == controller) {
                if (!this.engaged && this.refreshed < this.tick) {
                    this.owner = null;
                    this.target = null;
                } else if (this.refreshed < this.tick - 1L) {
                    this.release(controller, this.target);
                }
            }
        }

        void nextTick() {
            this.tick++;
        }

        void reset() {
            this.owner = null;
            this.target = null;
            this.tick = this.refreshed = 0L;
            this.released = -1L;
            this.engaged = this.stopping = this.stopAborts = false;
        }
    }
}
