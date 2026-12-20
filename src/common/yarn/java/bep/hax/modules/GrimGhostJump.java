package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GhostFloor;
import bep.hax.util.GhostLanding;
import java.util.LinkedHashSet;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import java.util.Objects;

/**
 * Jumps in mid-air on a block that only the anticheat sees.
 * Hold jump while falling with full blocks in the hotbar: GhostFloor drops one cell under you,
 * and the jump goes out on the tick that cell would catch you.
 */
public class GrimGhostJump extends Module {
    private static final double REACH = 4.5;
    private static final int CELL_CAP = 1024;
    private static final int JUMP_COOLDOWN_TICKS = 4;
    private static boolean jumpInputPending;

    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> groundTimer = this.sgGeneral
        .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("ground-timer")
                .description("9b9t bypass: x4 timer while on the ground, 1.0 in the air.")
                .defaultValue(true)
                .onChanged(value -> bep.hax.util.GroundTimer.set(this, (Boolean)value && this.isActive()))
                .build()
        );
    private final Setting<Double> maxFall = this.sgGeneral
        .add(
            new DoubleSetting.Builder()
                .name("max-fall")
                .description("Stop the module after a fall of this many blocks without a ghost block under you.")
                .defaultValue(6.0)
                .min(1.0)
                .sliderRange(1.0, 20.0)
                .build()
        );

    private final LinkedHashSet<Long> cells = new LinkedHashSet<>();
    private Object level;
    private double fall;
    private double lastY = Double.NaN;
    private int cooldown;
    private int jumps;
    private String idle;

    public GrimGhostJump() {
        super(
            Bep.CATEGORY,
            "grim-ghost-jump",
            "Jump in mid-air onto a block only the anticheat sees. Hold jump while falling with full blocks in the hotbar."
        );
    }

    public void onActivate() {
        bep.hax.util.GroundTimer.set(this, (Boolean)this.groundTimer.get());
        this.reset();
        this.cells.clear();
        this.jumps = 0;
    }

    public void onDeactivate() {
        bep.hax.util.GroundTimer.release(this);
        GhostFloor.getInstance().release();
        this.reset();
        this.cells.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        GhostFloor.getInstance().release();
        this.reset();
        this.cells.clear();
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player == null || this.mc.world == null || this.mc.getNetworkHandler() == null) {
            GhostFloor.getInstance().release();
            return;
        }

        if (this.level != this.mc.world) {
            this.level = this.mc.world;
            this.cells.clear();
            this.lastY = Double.NaN;
        }

        if (this.cooldown > 0) {
            this.cooldown--;
        }

        GhostFloor floor = GhostFloor.getInstance();
        this.trackFall();
        if (this.fall > (Double)this.maxFall.get()) {
            this.warning("Ghost jump: stopped after a fall of %.1f blocks.", new Object[]{this.fall});
            this.toggle();
            return;
        }

        if (!this.mc.options.jumpKey.isPressed()) {
            this.note("jump not held");
            floor.release();
            return;
        }

        if (this.mc.player.isOnGround() || this.mc.player.isGliding() || this.mc.player.isTouchingWater() || this.mc.player.isInLava()) {
            this.fall = 0.0;
            this.note("standing");
            floor.release();
            return;
        }

        double vy = this.mc.player.getVelocity().y;
        if (vy >= 0.0) {
            this.note("rising");
            floor.release();
            return;
        }

        if (!GhostFloor.hasFloorBlock()) {
            this.note("no full block in the hotbar");
            floor.release();
            return;
        }

        double y = this.mc.player.getY();
        int cellY = MathHelper.floor(y - 0.05) - 1;
        BlockPos cell = new BlockPos(this.mc.player.getBlockX(), cellY, this.mc.player.getBlockZ());
        double height = y - (cellY + 1);
        GhostLanding.Phase phase = GhostLanding.phase(height, vy);
        if (phase == GhostLanding.Phase.FREE) {
            this.note(null);
            floor.release();
            return;
        }

        boolean have = this.cells.contains(cell.asLong())
            || !this.mc.world.getBlockState(cell).getCollisionShape(this.mc.world, cell).isEmpty();

        if (phase == GhostLanding.Phase.NOW && !have && this.cooldown == 0) {
            this.note("planting");
            GhostFloor.Result result = floor.plant(cell, REACH, this.cells::contains);
            if (result == GhostFloor.Result.PLANTED) {
                this.cells.add(cell.asLong());
                while (this.cells.size() > CELL_CAP) {
                    this.cells.remove(this.cells.iterator().next());
                }

                this.jump(cell);
            } else if (BepSettings.debug()) {
                this.info("Ghost jump: miss %s - %s.", new Object[]{cell.toShortString(), this.reason(result, floor)});
            }
        } else {
            this.note("aiming down");
            floor.aimDown();
        }
    }

    public static PlayerInput applyJumpInput(PlayerInput original) {
        if (!jumpInputPending) {
            return original;
        }

        jumpInputPending = false;
        return new PlayerInput(original.forward(), original.backward(), original.left(), original.right(), true, original.sneak(), original.sprint());
    }

    private void jump(BlockPos cell) {
        this.mc.player.jump();
        jumpInputPending = true;
        this.fall = 0.0;
        this.cooldown = JUMP_COOLDOWN_TICKS;
        this.jumps++;
        if (BepSettings.debug()) {
            this.info("Ghost jump: #%d jumped on a ghost block at %s.", new Object[]{this.jumps, cell.toShortString()});
        }
    }

    private String reason(GhostFloor.Result result, GhostFloor floor) {
        return switch (result) {
            case AIM_PENDING -> "the look was not down yet";
            case NO_BLOCK -> "no full block in the hotbar";
            case NO_BUDGET -> "Grim's copy of the stack is spent (budget " + floor.budget() + ")";
            default -> floor.blockedWhy();
        };
    }

    private void trackFall() {
        double y = this.mc.player.getY();
        if (!this.mc.player.isOnGround() && !Double.isNaN(this.lastY) && y < this.lastY) {
            this.fall = this.fall + (this.lastY - y);
        }

        this.lastY = y;
    }

    private void note(String why) {
        if (!BepSettings.debug() || Objects.equals(why, this.idle)) {
            this.idle = why;
            return;
        }

        this.idle = why;
        if (why == null) {
            this.info("Ghost jump: live (y=%.2f, vy=%.2f, %d cells).", new Object[]{this.mc.player.getY(), this.mc.player.getVelocity().y, this.cells.size()});
        } else {
            this.info("Ghost jump: %s (y=%.2f, vy=%.2f, %d cells).", new Object[]{why, this.mc.player.getY(), this.mc.player.getVelocity().y, this.cells.size()});
        }
    }

    private void reset() {
        jumpInputPending = false;
        this.fall = 0.0;
        this.lastY = Double.NaN;
        this.cooldown = 0;
        this.idle = null;
        this.level = null;
    }
}
