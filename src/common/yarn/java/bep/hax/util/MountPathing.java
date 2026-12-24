package bep.hax.util;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.command.Command;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.pathing.goals.Goal;
import baritone.api.process.IElytraProcess;
import baritone.api.utils.BetterBlockPos;
import bep.hax.modules.MountFly;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Formatting;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public final class MountPathing {
    private static final MountPathing INSTANCE = new MountPathing();
    private static final double ARRIVE = 3.0;
    private static final int COARSE_SCAN = 1000;
    private static final int COARSE_STEP = 10;
    private static final int FINE_SCAN = 50;
    private static MountPathing.MountCommand command;
    private static boolean pathing;
    private static Boolean autoJumpBefore;
    private static int near;
    private static double remaining;
    private static Field behaviorField;
    private static Field managerField;
    private static Field pathField;
    private static boolean pathLookupFailed;

    private MountPathing() {
    }

    public static void install() {
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        if (command == null) {
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            command = new MountPathing.MountCommand(baritone);
            baritone.getCommandManager().getRegistry().register(command);
        }
    }

    public static boolean isPathing() {
        return pathing;
    }

    public static double remaining() {
        return remaining;
    }

    private static void start(IBaritone baritone, Goal goal) {
        Settings settings = BaritoneAPI.getSettings();
        if (autoJumpBefore == null) {
            autoJumpBefore = (Boolean)settings.elytraAutoJump.value;
        }

        settings.elytraAutoJump.value = false;
        settings.elytraTermsAccepted.value = true;

        try {
            baritone.getElytraProcess().pathTo(goal);
        } catch (RuntimeException pathError) {
            if (!pathing && autoJumpBefore != null) {
                settings.elytraAutoJump.value = autoJumpBefore;
                autoJumpBefore = null;
            }

            throw pathError;
        }

        pathing = true;
        near = 0;
        remaining = 0.0;
    }

    public static void stop() {
        if (pathing) {
            pathing = false;
            near = 0;
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone.getElytraProcess().isActive() && !baritone.getPathingBehavior().cancelEverything()) {
                baritone.getPathingBehavior().forceCancel();
            }

            baritone.getInputOverrideHandler().clearAllKeys();
            if (autoJumpBefore != null) {
                BaritoneAPI.getSettings().elytraAutoJump.value = autoJumpBefore;
                autoJumpBefore = null;
            }
        }
    }

    public static void tick() {
        if (pathing && !BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().isActive()) {
            stop();
            if (command != null) {
                command.logDirect("Mount flight stopped: Baritone dropped the path.");
            }
        }
    }

    public static Vec3d direction(Vec3d pos, double lookahead) {
        if (!pathing) {
            return null;
        } else {
            IElytraProcess elytra = BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess();
            if (!elytra.isActive()) {
                tick();
                return null;
            } else {
                BlockPos destination = elytra.currentDestination();
                if (destination != null) {
                    remaining = horizontalDistance(pos, destination);
                }

                if (destination != null && remaining < 3.0) {
                    stop();
                    if (command != null) {
                        command.logDirect("Mount flight arrived at the goal.");
                    }

                    return null;
                } else {
                    List<BetterBlockPos> path = path(elytra);
                    if (pathLookupFailed) {
                        stop();
                        if (command != null) {
                            command.logDirect("Mount flight stopped: this Baritone build exposes no elytra path.");
                        }

                        return null;
                    } else if (path.isEmpty()) {
                        return null;
                    } else {
                        near = nearest(path, pos, Math.min(near, path.size() - 1));
                        int target = near;
                        double lookaheadSq = lookahead * lookahead;

                        // Squared distances: no sqrt per node just to compare against the lookahead.
                        while (target < path.size() - 1 && distanceSq(path.get(target), pos) < lookaheadSq) {
                            target++;
                        }

                        BetterBlockPos node = path.get(target);
                        Vec3d toward = new Vec3d(node.x + 0.5 - pos.x, node.y + 0.5 - pos.y, node.z + 0.5 - pos.z);
                        double length = toward.length();
                        return length < 0.001 ? null : toward.multiply(1.0 / length);
                    }
                }
            }
        }
    }

    private static List<BetterBlockPos> path(IElytraProcess elytra) {
        try {
            if (pathField == null) {
                behaviorField = fieldOfType(elytra.getClass(), "baritone.process.elytra.ElytraBehavior");
                managerField = fieldOfType(behaviorField.getType(), "baritone.process.elytra.ElytraBehavior$PathManager");
                pathField = fieldOfType(managerField.getType(), "baritone.process.elytra.NetherPath");
            }

            Object behavior = behaviorField.get(elytra);
            Object manager = behavior == null ? null : managerField.get(behavior);
            return (List<BetterBlockPos>)((manager == null ? null : pathField.get(manager)) instanceof List<?> list ? list : List.of());
        } catch (RuntimeException | ReflectiveOperationException lookupError) {
            pathLookupFailed = true;
            MeteorClient.LOG.warn("MountFly: this Baritone build exposes no elytra path ({})", lookupError.toString());
            return List.of();
        }
    }

    private static Field fieldOfType(Class<?> owner, String type) throws NoSuchFieldException {
        for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.getType().getName().equals(type)) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }

        throw new NoSuchFieldException(type + " in " + owner.getName());
    }

    private static int nearest(List<BetterBlockPos> path, Vec3d pos, int index) {
        double best = distance(path.get(index), pos);

        for (int i = index; i >= Math.max(index - 1000, 0); i -= 10) {
            double d = distance(path.get(i), pos);
            if (d < best) {
                best = d;
                index = i;
            }
        }

        for (int ix = index; ix < Math.min(index + 1000, path.size()); ix += 10) {
            double d = distance(path.get(ix), pos);
            if (d < best) {
                best = d;
                index = ix;
            }
        }

        for (int ixx = index; ixx >= Math.max(index - 50, 0); ixx--) {
            double d = distance(path.get(ixx), pos);
            if (d < best) {
                best = d;
                index = ixx;
            }
        }

        for (int ixxx = index; ixxx < Math.min(index + 50, path.size()); ixxx++) {
            double d = distance(path.get(ixxx), pos);
            if (d < best) {
                best = d;
                index = ixxx;
            }
        }

        return index;
    }

    private static double distance(BetterBlockPos node, Vec3d pos) {
        return Math.sqrt(distanceSq(node, pos));
    }

    private static double distanceSq(BetterBlockPos node, Vec3d pos) {
        double dx = node.x + 0.5 - pos.x;
        double dy = node.y + 0.5 - pos.y;
        double dz = node.z + 0.5 - pos.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static double horizontalDistance(Vec3d pos, BlockPos target) {
        double dx = target.getX() + 0.5 - pos.x;
        double dz = target.getZ() + 0.5 - pos.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static final class MountCommand extends Command {
        private MountCommand(IBaritone baritone) {
            super(baritone, new String[]{"mount"});
        }

        public void execute(String label, IArgConsumer args) {
            if (args.hasAny()) {
                this.logDirect("Usage: #mount (with a goal set, while riding)", Formatting.RED);
            } else if (!this.baritone.getElytraProcess().isLoaded()) {
                this.logDirect("The elytra pathfinder is not loaded", Formatting.RED);
            } else {
                MountFly module = (MountFly)Modules.get().get(MountFly.class);
                Entity vehicle = this.ctx.player() == null ? null : this.ctx.player().getVehicle();
                if (module != null && MountFly.drivable(vehicle)) {
                    Goal goal = this.baritone.getCustomGoalProcess().mostRecentGoal();
                    if (goal == null) {
                        this.logDirect("No goal has been set", Formatting.RED);
                    } else {
                        boolean turnedOn = !module.isActive();
                        if (turnedOn) {
                            module.toggle();
                        }

                        try {
                            MountPathing.start(this.baritone, goal);
                        } catch (IllegalArgumentException startError) {
                            if (turnedOn && module.isActive()) {
                                module.toggle();
                            }

                            this.logDirect(startError.getMessage(), Formatting.RED);
                            return;
                        }

                        this.logDirect("Flying the " + vehicle.getType().getUntranslatedName() + " along the elytra path to " + goal);
                    }
                } else {
                    this.logDirect("Ride a mount or boat you control first", Formatting.RED);
                }
            }
        }

        public Stream<String> tabComplete(String label, IArgConsumer args) {
            return Stream.empty();
        }

        public String getShortDesc() {
            return "Fly the mount you ride along the elytra path to the goal";
        }

        public List<String> getLongDesc() {
            return Arrays.asList(
                "Flies the mob or boat you control along Baritone's elytra path to the current goal, with Mount Fly enabled.",
                "",
                "Usage:",
                "> mount - fly to the current goal (set one with #goal first)",
                "> cancel - stop, as for any Baritone process"
            );
        }
    }
}
