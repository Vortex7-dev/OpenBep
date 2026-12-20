package bep.hax.util.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class PistonPushSequence {
    private final BlockPos piston;
    private final BlockPos power;
    private final Direction facing;
    private PistonPushSequence.Stage stage;
    private int since;
    private boolean pistonPlaced;
    private boolean pistonConfirmed;
    private boolean powerConfirmed;
    private boolean extensionConfirmed;
    private String failure = "";

    public PistonPushSequence(BlockPos piston, BlockPos power, Direction facing, boolean pistonPlaced, int tick) {
        if (power == null && pistonPlaced) {
            throw new IllegalArgumentException("An existing piston needs power to push");
        } else {
            this.piston = piston;
            this.power = power;
            this.facing = facing;
            this.pistonPlaced = pistonPlaced;
            this.pistonConfirmed = pistonPlaced;
            this.stage = power != null ? PistonPushSequence.Stage.Power : PistonPushSequence.Stage.Piston;
            this.since = tick;
        }
    }

    public PistonPushSequence.Stage stage() {
        return this.stage;
    }

    public String failure() {
        return this.failure;
    }

    public boolean pistonPlaced() {
        return this.pistonPlaced;
    }

    boolean powerConfirmed() {
        return this.powerConfirmed;
    }

    public void sent(int tick) {
        if (this.stage == PistonPushSequence.Stage.Power) {
            this.stage = this.pistonPlaced ? PistonPushSequence.Stage.AwaitPush : PistonPushSequence.Stage.Piston;
        } else {
            if (this.stage != PistonPushSequence.Stage.Piston) {
                throw new IllegalStateException("No placement pending in " + this.stage);
            }

            this.pistonPlaced = true;
            this.stage = PistonPushSequence.Stage.AwaitPush;
        }

        this.since = tick;
    }

    public void observe(BlockPos pos, BlockState state, int tick) {
        if (this.stage != PistonPushSequence.Stage.Complete && this.stage != PistonPushSequence.Stage.Failed) {
            if (this.piston.equals(pos)) {
                if (matchesPiston(state, this.facing)) {
                    this.pistonConfirmed = true;
                    if ((Boolean)state.getValue(PistonBaseBlock.EXTENDED)) {
                        this.extended(tick);
                    }
                } else if (!state.canBeReplaced()) {
                    this.fail("Piston cell taken or the piston faces the wrong way");
                } else if (this.pistonConfirmed) {
                    this.fail("Piston removed");
                }
            } else if (this.power != null && this.power.equals(pos)) {
                if (state.is(Blocks.REDSTONE_BLOCK)) {
                    this.powerConfirmed = true;
                    if (this.stage == PistonPushSequence.Stage.Power) {
                        this.sent(tick);
                    }
                } else if (this.powerConfirmed) {
                    this.fail("Redstone block removed");
                }
            }
        }
    }

    public void observeExtension(BlockPos pos, Direction direction, int tick) {
        if (this.piston.equals(pos) && this.pistonPlaced && this.stage != PistonPushSequence.Stage.Complete && this.stage != PistonPushSequence.Stage.Failed) {
            if (direction != this.facing) {
                this.fail("Piston extended in the wrong direction");
            } else {
                this.extended(tick);
            }
        }
    }

    private void extended(int tick) {
        this.extensionConfirmed = true;
        if (this.stage != PistonPushSequence.Stage.AwaitPush) {
            this.since = tick;
        }

        this.stage = PistonPushSequence.Stage.AwaitPush;
    }

    public void tick(int tick, int timeout, boolean targetExited) {
        if (this.stage != PistonPushSequence.Stage.Complete && this.stage != PistonPushSequence.Stage.Failed) {
            if (this.stage == PistonPushSequence.Stage.AwaitPush && this.extensionConfirmed && targetExited) {
                this.stage = PistonPushSequence.Stage.Complete;
            } else if (this.stage == PistonPushSequence.Stage.AwaitPush && tick - this.since >= timeout) {
                this.fail(this.extensionConfirmed ? "Piston did not move the target into the exit" : "Piston did not extend");
            } else if ((this.stage == PistonPushSequence.Stage.Power || this.stage == PistonPushSequence.Stage.Piston) && tick - this.since >= timeout * 2) {
                this.fail("Placement could not be lined up");
            }
        }
    }

    public void fail(String reason) {
        this.stage = PistonPushSequence.Stage.Failed;
        this.failure = reason;
    }

    public static boolean matchesPiston(BlockState state, Direction facing) {
        return (state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON))
            && state.getValue(PistonBaseBlock.FACING) == facing;
    }

    public static enum Stage {
        Power,
        Piston,
        AwaitPush,
        Complete,
        Failed;

        private Stage() {
        }
    }
}
