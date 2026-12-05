package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalGetToBlock;
import baritone.api.pathing.goals.GoalNear;
import bep.hax.Bep;
import bep.hax.accessor.InputAccessor;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.TrappedChestBlock;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.block.BlockState;
import net.minecraft.state.property.Properties;
import net.minecraft.block.enums.ChestType;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.block.BarrelBlock;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.ActionResult.Success;
import net.minecraft.util.ActionResult.SwingSource;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket.Mode;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;

public class StashMover extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgInput = this.settings.createGroup("Input");
    private final SettingGroup sgForward = this.settings.createGroup("Forward (In\u2192Out)");
    private final SettingGroup sgPearl = this.settings.createGroup("Pearl Loading");
    private final SettingGroup sgGoBack = this.settings.createGroup("Go Back");
    private final SettingGroup sgResetPearl = this.settings.createGroup("Reset Pearl");
    private final SettingGroup sgDelays = this.settings.createGroup("Delays");
    private final Setting<Double> containerReach = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("container-reach")).description("Maximum reach distance for opening containers"))
                .defaultValue(4.0)
                .min(2.5)
                .max(5.0)
                .sliderRange(2.5, 5.0)
                .build()
        );
    private final Setting<Integer> areaRange = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("area-range"))
                        .description("Horizontal distance (blocks) from an input/output area that still counts as being 'at' it"))
                    .defaultValue(20))
                .min(0)
                .max(1000)
                .sliderRange(0, 64)
                .build()
        );
    private final Setting<Integer> areaRangeVertical = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("area-range-vertical"))
                        .description("Vertical distance (blocks) from an input/output area that still counts as being 'at' it"))
                    .defaultValue(20))
                .min(0)
                .max(1000)
                .sliderRange(0, 64)
                .build()
        );
    private final SettingGroup sgRendering = this.settings.createGroup("Rendering");
    private final Setting<Integer> maxRetries = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-retries"))
                        .description("Maximum retries for failed actions"))
                    .defaultValue(5))
                .min(1)
                .max(10)
                .build()
        );
    private final Setting<Boolean> onlyShulkers = this.sgInput
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("only-shulkers"))
                        .description("Only take shulker boxes from input chests"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> breakEmptyContainers = this.sgInput
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("break-empty"))
                        .description("Break empty containers after emptying them"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> fillEnderChest = this.sgInput
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("fill-enderchest"))
                            .description(
                                "Also stash items in the ender chest. Pearl-forward only: when the forward method kills you, the ender chest is the only safe carrier."
                            ))
                        .defaultValue(true))
                    .visible(() -> !this.killBasedForward()))
                .build()
        );
    private final Setting<StashMover.TransportMethod> forwardMethod = this.sgForward
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("forward-method"))
                        .description("How to travel from the input area to the output area"))
                    .defaultValue(StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<String> forwardKillCommand = this.sgForward
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("forward-kill-command"))
                            .description("Command used to die when travelling Input\u2192Output (Kill Command method)"))
                        .defaultValue("/kill"))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.KILL))
                .build()
        );
    private final Setting<Boolean> forwardKillRandom = this.sgForward
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("forward-kill-random-suffix"))
                            .description("Append random text after the kill command to bypass anti-spam (Input\u2192Output)"))
                        .defaultValue(true))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.KILL))
                .build()
        );
    private final Setting<BlockPos> forwardDeathPos = this.sgForward
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("forward-death-pos"))
                            .description("Lava/drop block to walk into to die when travelling Input\u2192Output (Walk to Death method)"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.KILL_POSITION && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<String> pearlPlayerName = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("pearl-player"))
                            .description("Player name to message for pearl loading (Input\u2192Output)"))
                        .defaultValue("PlayerName"))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<String> pearlCommand = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("pearl-command"))
                            .description("Command to send for pearl loading (Input\u2192Output)"))
                        .defaultValue("pearl"))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<Integer> pearlTimeout = this.sgPearl
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("pearl-timeout"))
                        .description("Timeout for pearl loading in seconds"))
                    .defaultValue(10))
                .min(5)
                .max(30)
                .build()
        );
    private final Setting<StashMover.TransportMethod> goBackMethod = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("go-back-method"))
                        .description("Method to go back to input area"))
                    .defaultValue(StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<String> goBackPlayerName = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("go-back-player"))
                            .description("Player name for go back pearl loading (Output\u2192Input)"))
                        .defaultValue("PlayerName"))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<String> goBackCommand = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("go-back-command"))
                            .description("Command for go back pearl loading (Output\u2192Input)"))
                        .defaultValue("back"))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<String> goBackKillCommand = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("go-back-kill-command"))
                            .description("Command used to die when going back Output\u2192Input (Kill Command method)"))
                        .defaultValue("/kill"))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.KILL))
                .build()
        );
    private final Setting<Boolean> goBackKillRandom = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("go-back-kill-random-suffix"))
                            .description("Append random text after the kill command to bypass anti-spam (Output\u2192Input)"))
                        .defaultValue(true))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.KILL))
                .build()
        );
    private final Setting<BlockPos> goBackDeathPos = this.sgGoBack
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("go-back-death-pos"))
                            .description("Lava/drop block to walk into to die when going back Output\u2192Input (Walk to Death method)"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.KILL_POSITION && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<BlockPos> outputPearlPickupPos = this.sgResetPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("output-pickup-pos"))
                            .description("Position for pearl pickup at output"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<BlockPos> outputPearlThrowPos = this.sgResetPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("output-throw-pos"))
                            .description("Position for pearl throw at output"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<Double> outputPearlThrowPitch = this.sgResetPearl
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("output-throw-pitch")).description("Pitch for throwing pearl at output (90 = straight down)"))
                    .defaultValue(90.0)
                    .sliderRange(-90.0, 90.0)
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<Double> outputPearlThrowYaw = this.sgResetPearl
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("output-throw-yaw")).description("Yaw for throwing pearl at output"))
                    .defaultValue(90.0)
                    .sliderRange(-180.0, 180.0)
                    .visible(() -> this.forwardMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<BlockPos> inputPearlPickupPos = this.sgResetPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("input-pickup-pos"))
                            .description("Position for pearl pickup at input"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<BlockPos> inputPearlThrowPos = this.sgResetPearl
        .add(
            ((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)((meteordevelopment.meteorclient.settings.BlockPosSetting.Builder)new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
                                .name("input-throw-pos"))
                            .description("Position for pearl throw at input"))
                        .defaultValue(new BlockPos(0, 64, 0)))
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL && !(Boolean)BepConfig.streamerMode.get()))
                .build()
        );
    private final Setting<Double> inputPearlThrowPitch = this.sgResetPearl
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("input-throw-pitch")).description("Pitch for throwing pearl at input (90 = straight down)"))
                    .defaultValue(90.0)
                    .sliderRange(-90.0, 90.0)
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<Double> inputPearlThrowYaw = this.sgResetPearl
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("input-throw-yaw")).description("Yaw for throwing pearl at input"))
                    .defaultValue(0.0)
                    .sliderRange(-180.0, 180.0)
                    .visible(() -> this.goBackMethod.get() == StashMover.TransportMethod.PEARL))
                .build()
        );
    private final Setting<Integer> pearlWaitTime = this.sgResetPearl
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("pearl-wait-time"))
                        .description("Time to wait after throwing pearl (seconds)"))
                    .defaultValue(5))
                .min(1)
                .max(10)
                .build()
        );
    private final Setting<Double> positionTolerance = this.sgResetPearl
        .add(
            ((Builder)((Builder)new Builder().name("position-tolerance")).description("How close to target position before throwing pearl (blocks)"))
                .defaultValue(0.3)
                .min(0.1)
                .max(2.0)
                .sliderRange(0.1, 2.0)
                .build()
        );
    private final Setting<Integer> openDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("open-delay"))
                        .description("Delay after opening container in ticks"))
                    .defaultValue(30))
                .min(5)
                .max(100)
                .build()
        );
    private final Setting<Integer> transferDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("transfer-delay"))
                        .description("Settle delay (ticks) after a container opens before moving items"))
                    .defaultValue(10))
                .min(0)
                .max(100)
                .build()
        );
    private final Setting<Integer> moveDelay = this.sgDelays
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("move-delay"))
                        .description("Delay between movements in ticks"))
                    .defaultValue(5))
                .min(5)
                .max(100)
                .build()
        );
    private final Setting<Boolean> renderSelection = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render-selection"))
                        .description("Render selection areas"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<SettingColor> inputAreaColor = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("input-area-outline"))
                    .description("Outline color for input area"))
                .defaultValue(new SettingColor(0, 255, 0, 255))
                .build()
        );
    private final Setting<SettingColor> outputAreaColor = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("output-area-outline"))
                    .description("Outline color for output area"))
                .defaultValue(new SettingColor(0, 100, 255, 255))
                .build()
        );
    private final Setting<SettingColor> inputContainerColor = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("input-container-color"))
                    .description("Color for input containers (not empty)"))
                .defaultValue(new SettingColor(0, 255, 0, 100))
                .build()
        );
    private final Setting<SettingColor> outputContainerColor = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("output-container-color"))
                    .description("Color for output containers (not full)"))
                .defaultValue(new SettingColor(0, 100, 255, 100))
                .build()
        );
    private final Setting<SettingColor> activeContainerColor = this.sgRendering
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("active-container-color"))
                    .description("Color for currently active container"))
                .defaultValue(new SettingColor(255, 255, 0, 150))
                .build()
        );
    private StashMover.ProcessState currentState = StashMover.ProcessState.IDLE;
    private StashMover.ProcessState lastDebugState = StashMover.ProcessState.IDLE;
    private int stateTimer = 0;
    private static BlockPos inputAreaPos1 = null;
    private static BlockPos inputAreaPos2 = null;
    private static BlockPos outputAreaPos1 = null;
    private static BlockPos outputAreaPos2 = null;
    private static BlockPos selectionPos1 = null;
    private static StashMover.SelectionMode selectionMode = StashMover.SelectionMode.NONE;
    private static final Set<StashMover.ContainerInfo> inputContainers = ConcurrentHashMap.newKeySet();
    private static final Set<StashMover.ContainerInfo> outputContainers = ConcurrentHashMap.newKeySet();
    private StashMover.ContainerInfo currentContainer = null;
    private BlockPos enderChestPos = null;
    private BlockPos enderChestPlacePos;
    private ClientPlayerEntity enderChestPlacePlayer;
    private ClientWorld enderChestPlaceLevel;
    private boolean containerCursorWarned;
    private final StashMover.ContainerCloser containerCloser = new StashMover.ContainerCloser();
    private final StashMoverGuards.InventoryLock baritoneInventoryLock = new StashMoverGuards.InventoryLock();
    private BlockPos openTarget;
    private ScreenHandler openedMenu;
    private BlockPos lastBaritoneGoal = null;
    private int approachHandoffs = 0;
    private final Set<Item> ownItems = new HashSet<>();
    private boolean rejoinActivation = false;
    private int containerOpenFailures = 0;
    private int outputSkipResets = 0;
    private long lastPearlMessageTime = 0L;
    private boolean waitingForPearl = false;
    private int pearlRetryCount = 0;
    private Vec3d initialPlayerPos = null;
    private boolean hasThrownPearl = false;
    private long pearlThrowTime = 0L;
    private boolean hasPlacedShulker = false;
    private boolean isGoingToInput = false;
    private ItemStack offhandBackup = ItemStack.EMPTY;
    private int offhandRestoreStep;
    private int pearlFailRetries = 0;
    private int previousSlot = -1;
    private int rotationStabilizationTimer = 0;
    private boolean rotationSet = false;
    private BlockPos safeRetreatPos = null;
    private boolean waitingForRespawn = false;
    private long lastKillTime = 0L;
    private int killRetryCount = 0;
    private static final int WORLD_LOAD_SETTLE_TICKS = 20;
    private int arrivalSettleTicks = 0;
    private int itemsTransferred = 0;
    private int containersProcessed = 0;
    private boolean enderChestFull = false;
    private boolean enderChestHasItems = false;
    private boolean enderChestEmptied = false;
    private int ecOpenFailures = 0;
    private int ecRepathAttempts = 0;
    private int ecApproachTicks = 0;
    private int ecFreeSlots = -1;
    private int killPositionRetries = 0;
    private int prepareApproachTicks = 0;
    private int repathAttempts = 0;
    private int alignTicks = 0;
    private boolean breakingStarted = false;
    private StashMover.ContainerInfo movingToContainer = null;
    private int moveTimeoutTicks = 0;
    private int pathGraceTicks = 0;
    private int openWaitTicks = 0;
    private int retreatTicks = 0;
    private int pearlPickupWaitRuns = 0;
    private int placeShulkerStep = 0;
    private boolean noPearlAbortPending = false;
    private final List<BlockPos> standTargets = new ArrayList<>();
    private final List<BlockPos> ecStandTargets = new ArrayList<>();
    private BlockPos pathStartPos = null;
    private int goalTier = 0;
    private static final boolean BARITONE_PRESENT = checkBaritonePresent();
    private static final int ENDERCHEST_SLOTS = 27;

    private double effectiveContainerReach() {
        return ScaffoldPlacementRules.reach((Double)this.containerReach.get(), this.mc.player.getBlockInteractionRange());
    }

    private double openReach() {
        return ScaffoldPlacementRules.reach((Double)this.containerReach.get() + 0.5, this.mc.player.getBlockInteractionRange());
    }

    private static boolean checkBaritonePresent() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (Throwable var1) {
            return false;
        }
    }

    public StashMover() {
        super(Bep.CATEGORY, "stash-mover", "Automatically moves items between stash areas using pearl loading");
    }

    public void onActivate() {
        this.clearEnderChestPlacement();
        this.containerCursorWarned = false;
        this.openTarget = null;
        this.openedMenu = null;
        if (!BARITONE_PRESENT) {
            this.error("Baritone is required for StashMover. Install Baritone and try again.", new Object[0]);
            this.toggle();
        } else {
            this.lockBaritoneInventory();
            this.stateTimer = 0;
            this.itemsTransferred = 0;
            this.containersProcessed = 0;
            this.enderChestFull = false;
            this.enderChestEmptied = false;
            this.currentContainer = null;
            this.waitingForPearl = false;
            this.pearlRetryCount = 0;
            this.killPositionRetries = 0;
            this.containerOpenFailures = 0;
            this.outputSkipResets = 0;
            this.ecOpenFailures = 0;
            this.ecRepathAttempts = 0;
            this.ecApproachTicks = 0;
            this.ecFreeSlots = -1;
            this.breakingStarted = false;
            this.movingToContainer = null;
            this.pearlFailRetries = 0;
            this.waitingForRespawn = false;
            this.arrivalSettleTicks = 0;
            this.moveTimeoutTicks = 0;
            this.pathGraceTicks = 0;
            this.openWaitTicks = 0;
            this.retreatTicks = 0;
            this.pearlPickupWaitRuns = 0;
            this.placeShulkerStep = 0;
            this.noPearlAbortPending = false;
            this.standTargets.clear();
            this.ecStandTargets.clear();
            this.pathStartPos = null;
            this.goalTier = 0;
            this.lastBaritoneGoal = null;
            this.approachHandoffs = 0;
            if (!this.rejoinActivation) {
                this.ownItems.clear();
                if (this.mc.player != null) {
                    for (int i = 0; i < 36; i++) {
                        Item item = this.mc.player.getInventory().getStack(i).getItem();
                        if (item != Items.AIR
                            && !this.isShulkerBox(item)
                            && item != Items.ENDER_PEARL
                            && item != Items.CHEST
                            && item != Items.TRAPPED_CHEST
                            && item != Items.BARREL) {
                            this.ownItems.add(item);
                        }
                    }
                }
            }

            this.rejoinActivation = false;
            String prefix = (String)Config.get().prefix.get();
            this.info("StashMover activated", new Object[0]);
            if (inputAreaPos1 != null && inputAreaPos2 != null) {
                this.info("\u00a7aInput area set with \u00a7f%s\u00a7a containers", new Object[]{inputContainers.size()});
            } else {
                this.info("\u00a77Use \u00a7f%ssetinput \u00a77to select input area", new Object[]{prefix});
            }

            if (outputAreaPos1 != null && outputAreaPos2 != null) {
                this.info("\u00a7bOutput area set with \u00a7f%s\u00a7b containers", new Object[]{outputContainers.size()});
            } else {
                this.info("\u00a77Use \u00a7f%ssetoutput \u00a77to select output area", new Object[]{prefix});
            }

            if (this.hasValidAreas()) {
                this.info("\u00a7eStarting automated transfer process...", new Object[0]);
                this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
                this.stateTimer = 0;
            } else {
                this.info("\u00a7cConfigure both input and output areas to start", new Object[0]);
                this.currentState = StashMover.ProcessState.IDLE;
                this.stateTimer = 20;
            }
        }
    }

    public void onDeactivate() {
        this.clearEnderChestPlacement();
        this.cancelBaritone();
        this.unlockBaritoneInventory();
        this.openTarget = null;
        this.openedMenu = null;
        if (this.breakingStarted && this.mc.interactionManager != null) {
            this.mc.interactionManager.cancelBlockBreaking();
        }

        this.breakingStarted = false;
        this.stopAllMovement();
        if (this.mc.player != null && this.mc.player.input != null) {
            ((InputAccessor)this.mc.player.input).setMovementForward(0.0F);
            ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
        }

        this.currentState = StashMover.ProcessState.IDLE;
        this.containerCloser.request();
        this.info("StashMover deactivated", new Object[0]);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.rejoinActivation = true;
        this.clearEnderChestPlacement();
        this.containerCloser.clear();
        this.openTarget = null;
        this.openedMenu = null;
        if (this.currentState == StashMover.ProcessState.PLACING_ENDERCHEST) {
            this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
        }
    }

    private void lockBaritoneInventory() {
        Settings settings = BaritoneAPI.getSettings();
        this.baritoneInventoryLock.acquire(() -> (Boolean)settings.allowInventory.value, v -> settings.allowInventory.value = v);
    }

    private void unlockBaritoneInventory() {
        if (BARITONE_PRESENT) {
            Settings settings = BaritoneAPI.getSettings();
            this.baritoneInventoryLock.release(v -> settings.allowInventory.value = v);
        }
    }

    public void handleBlockSelectionPublic(BlockPos pos) {
        this.handleBlockSelection(pos);
    }

    private void handleBlockSelection(BlockPos pos) {
        switch (selectionMode) {
            case INPUT_FIRST:
                selectionPos1 = pos;
                selectionMode = StashMover.SelectionMode.INPUT_SECOND;
                this.info("\u00a7aInput area first corner set", new Object[0]);
                this.info("\u00a7eLeft-click another block to set the second corner", new Object[0]);
                break;
            case INPUT_SECOND:
                if (pos.equals(selectionPos1)) {
                    this.warning("Second corner must be different from the first!", new Object[0]);
                    return;
                }

                this.setInputArea(selectionPos1, pos);
                selectionMode = StashMover.SelectionMode.NONE;
                selectionPos1 = null;
                this.info("\u00a7aInput area selection complete!", new Object[0]);
                break;
            case OUTPUT_FIRST:
                selectionPos1 = pos;
                selectionMode = StashMover.SelectionMode.OUTPUT_SECOND;
                this.info("\u00a7bOutput area first corner set", new Object[0]);
                this.info("\u00a7eLeft-click another block to set the second corner", new Object[0]);
                break;
            case OUTPUT_SECOND:
                if (pos.equals(selectionPos1)) {
                    this.warning("Second corner must be different from the first!", new Object[0]);
                    return;
                }

                this.setOutputArea(selectionPos1, pos);
                selectionMode = StashMover.SelectionMode.NONE;
                selectionPos1 = null;
                this.info("\u00a7bOutput area selection complete!", new Object[0]);
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.isActive()) {
                if (BARITONE_PRESENT) {
                    Settings baritoneSettings = BaritoneAPI.getSettings();
                    if (this.baritoneInventoryLock
                        .reassert(() -> (Boolean)baritoneSettings.allowInventory.value, v -> baritoneSettings.allowInventory.value = v)) {
                        this.warning("Baritone allowInventory was turned on while StashMover runs; it stays off until StashMover stops.", new Object[0]);
                    }

                    if (this.containerCloser.menu == null) {
                        if (this.currentState != StashMover.ProcessState.KILL_POSITION_APPROACH
                                && this.currentState != StashMover.ProcessState.KILL_POSITION_WALK
                            || this.mc.player.isDead()
                            || !(this.mc.player.getHealth() > 0.0F)
                            || this.cargoSafeForDeath()) {
                            if (this.stateTimer > 0) {
                                this.stateTimer--;
                                if (this.currentState != StashMover.ProcessState.IDLE) {
                                    return;
                                }
                            }

                            if (!BepSettings.pauseOnLag() || !this.isServerLagging()) {
                                this.handleCurrentState();
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.isActive() || selectionMode != StashMover.SelectionMode.NONE) {
                if ((Boolean)this.renderSelection.get()) {
                    if (inputAreaPos1 != null && inputAreaPos2 != null) {
                        Box inputBox = new Box(
                            inputAreaPos1.getX(),
                            inputAreaPos1.getY(),
                            inputAreaPos1.getZ(),
                            inputAreaPos2.getX() + 1,
                            inputAreaPos2.getY() + 1,
                            inputAreaPos2.getZ() + 1
                        );
                        event.renderer.box(inputBox, (Color)this.inputAreaColor.get(), (Color)this.inputAreaColor.get(), ShapeMode.Lines, 0);
                    }

                    if (outputAreaPos1 != null && outputAreaPos2 != null) {
                        Box outputBox = new Box(
                            outputAreaPos1.getX(),
                            outputAreaPos1.getY(),
                            outputAreaPos1.getZ(),
                            outputAreaPos2.getX() + 1,
                            outputAreaPos2.getY() + 1,
                            outputAreaPos2.getZ() + 1
                        );
                        event.renderer.box(outputBox, (Color)this.outputAreaColor.get(), (Color)this.outputAreaColor.get(), ShapeMode.Lines, 0);
                    }

                    if (this.isActive()) {
                        BlockPos playerPos = this.mc.player.getBlockPos();
                        double maxDist = ((Integer)this.mc.options.getViewDistance().getValue()).intValue() * 16.0;

                        for (StashMover.ContainerInfo container : inputContainers) {
                            if (!container.isEmpty && container.pos.isWithinDistance(playerPos, maxDist)) {
                                SettingColor color = this.currentContainer != null && container.pos.equals(this.currentContainer.pos)
                                    ? (SettingColor)this.activeContainerColor.get()
                                    : (SettingColor)this.inputContainerColor.get();
                                this.renderContainer(event, container, color);
                            }
                        }

                        for (StashMover.ContainerInfo containerx : outputContainers) {
                            if (!containerx.isFull && containerx.pos.isWithinDistance(playerPos, maxDist)) {
                                SettingColor color = this.currentContainer != null && containerx.pos.equals(this.currentContainer.pos)
                                    ? (SettingColor)this.activeContainerColor.get()
                                    : (SettingColor)this.outputContainerColor.get();
                                this.renderContainer(event, containerx, color);
                            }
                        }
                    }
                }

                if (selectionMode != StashMover.SelectionMode.NONE && selectionPos1 != null) {
                    BlockPos currentPos = this.mc.crosshairTarget != null && this.mc.crosshairTarget.getType() == Type.BLOCK
                        ? ((BlockHitResult)this.mc.crosshairTarget).getBlockPos()
                        : this.mc.player.getBlockPos();
                    Box selectionBox = new Box(
                        Math.min(selectionPos1.getX(), currentPos.getX()),
                        Math.min(selectionPos1.getY(), currentPos.getY()),
                        Math.min(selectionPos1.getZ(), currentPos.getZ()),
                        Math.max(selectionPos1.getX(), currentPos.getX()) + 1,
                        Math.max(selectionPos1.getY(), currentPos.getY()) + 1,
                        Math.max(selectionPos1.getZ(), currentPos.getZ()) + 1
                    );
                    SettingColor color = selectionMode != StashMover.SelectionMode.INPUT_FIRST && selectionMode != StashMover.SelectionMode.INPUT_SECOND
                        ? new SettingColor(0, 100, 255, 100)
                        : new SettingColor(0, 255, 0, 100);
                    event.renderer.box(selectionBox, color, color, ShapeMode.Both, 0);
                    Box corner1 = new Box(
                        selectionPos1.getX(),
                        selectionPos1.getY(),
                        selectionPos1.getZ(),
                        selectionPos1.getX() + 1,
                        selectionPos1.getY() + 1,
                        selectionPos1.getZ() + 1
                    );
                    event.renderer.box(corner1, new SettingColor(255, 255, 0, 200), new SettingColor(255, 255, 0, 100), ShapeMode.Both, 0);
                }
            }
        }
    }

    private void renderContainer(Render3DEvent event, StashMover.ContainerInfo container, SettingColor color) {
        event.renderer.box(container.renderBox, color, color, ShapeMode.Both, 0);
    }

    private void handleCurrentState() {
        if (BepSettings.debug() && this.currentState != this.lastDebugState) {
            this.info("State: " + this.currentState + " (timer: " + this.stateTimer + ")", new Object[0]);
            this.lastDebugState = this.currentState;
        }

        switch (this.currentState) {
            case IDLE:
                this.handleIdleState();
                break;
            case CHECKING_LOCATION:
                this.checkLocation();
                break;
            case INPUT_PROCESS:
                this.handleInputProcess();
                break;
            case LOADING_PEARL:
                this.handlePearlLoading();
                break;
            case RESET_PEARL_PICKUP:
                this.handleResetPearlPickup();
                break;
            case RESET_PEARL_PLACE_SHULKER:
                this.handleResetPearlPlaceShulker();
                break;
            case RESET_PEARL_APPROACH:
                this.handleResetPearlApproach();
                break;
            case RESET_PEARL_PREPARE:
                this.handleResetPearlPrepare();
                break;
            case RESET_PEARL_THROW:
                this.handleResetPearlThrow();
                break;
            case RESET_PEARL_WAIT:
                this.handleResetPearlWait();
                break;
            case OUTPUT_PROCESS:
                this.handleOutputProcess();
                break;
            case GOING_BACK:
                this.handleGoingBack();
                break;
            case OPENING_CONTAINER:
                this.handleOpeningContainer();
                break;
            case TRANSFERRING_ITEMS:
                this.handleTransferringItems();
                break;
            case CLOSING_CONTAINER:
                this.handleClosingContainer();
                break;
            case BREAKING_CONTAINER:
                this.handleBreakingContainer();
                break;
            case MOVING_TO_CONTAINER:
                this.handleMovingToContainer();
                break;
            case PLACING_ENDERCHEST:
                this.handlePlacingEnderChest();
                break;
            case OPENING_ENDERCHEST:
                this.handleOpeningEnderChest();
                break;
            case FILLING_ENDERCHEST:
                this.handleFillingEnderChest();
                break;
            case EMPTYING_ENDERCHEST:
                this.handleEmptyingEnderChest();
                break;
            case WAITING:
                this.handleWaiting();
                break;
            case KILL_COMMAND:
                this.handleKillCommand();
                break;
            case KILL_POSITION_APPROACH:
                this.handleKillPositionApproach();
                break;
            case KILL_POSITION_WALK:
                this.handleKillPositionWalk();
                break;
            case KILL_POSITION_WAIT:
                this.handleKillPositionWait();
        }
    }

    public void startInputSelection() {
        selectionMode = StashMover.SelectionMode.INPUT_FIRST;
        selectionPos1 = null;
        this.info("\u00a7aInput area selection started - \u00a7fLeft-click \u00a7afirst corner block", new Object[0]);
    }

    public void startOutputSelection() {
        selectionMode = StashMover.SelectionMode.OUTPUT_FIRST;
        selectionPos1 = null;
        this.info("\u00a7bOutput area selection started - \u00a7fLeft-click \u00a7bfirst corner block", new Object[0]);
    }

    public void cancelSelection() {
        selectionMode = StashMover.SelectionMode.NONE;
        selectionPos1 = null;
        this.info("\u00a7cSelection cancelled", new Object[0]);
    }

    public void setInputArea(BlockPos pos1, BlockPos pos2) {
        inputAreaPos1 = new BlockPos(
            Math.min(pos1.getX(), pos2.getX()),
            Math.min(pos1.getY(), pos2.getY()),
            Math.min(pos1.getZ(), pos2.getZ())
        );
        inputAreaPos2 = new BlockPos(
            Math.max(pos1.getX(), pos2.getX()),
            Math.max(pos1.getY(), pos2.getY()),
            Math.max(pos1.getZ(), pos2.getZ())
        );
        this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true);
        this.info("\u00a7aInput area set with \u00a7f%s \u00a7acontainers", new Object[]{inputContainers.size()});
    }

    public void setOutputArea(BlockPos pos1, BlockPos pos2) {
        outputAreaPos1 = new BlockPos(
            Math.min(pos1.getX(), pos2.getX()),
            Math.min(pos1.getY(), pos2.getY()),
            Math.min(pos1.getZ(), pos2.getZ())
        );
        outputAreaPos2 = new BlockPos(
            Math.max(pos1.getX(), pos2.getX()),
            Math.max(pos1.getY(), pos2.getY()),
            Math.max(pos1.getZ(), pos2.getZ())
        );
        this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false);
        this.info("\u00a7bOutput area set with \u00a7f%s \u00a7bcontainers", new Object[]{outputContainers.size()});
    }

    private void detectContainersInArea(BlockPos pos1, BlockPos pos2, boolean isInput) {
        this.detectContainersInArea(pos1, pos2, isInput, false);
    }

    private void detectContainersInArea(BlockPos pos1, BlockPos pos2, boolean isInput, boolean preserveKnown) {
        Set<StashMover.ContainerInfo> containers = isInput ? inputContainers : outputContainers;
        Map<BlockPos, StashMover.ContainerInfo> known = new HashMap<>();
        if (preserveKnown) {
            for (StashMover.ContainerInfo c : containers) {
                known.put(c.pos, c);
            }
        }

        containers.clear();
        Set<BlockPos> processedPositions = new HashSet<>();

        for (int x = pos1.getX(); x <= pos2.getX(); x++) {
            for (int y = pos1.getY(); y <= pos2.getY(); y++) {
                for (int z = pos1.getZ(); z <= pos2.getZ(); z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!processedPositions.contains(pos)) {
                        BlockState state = this.mc.world.getBlockState(pos);
                        Block block = state.getBlock();
                        StashMover.ContainerInfo container = null;
                        if (block instanceof ChestBlock && !(block instanceof TrappedChestBlock)) {
                            if (state.contains(Properties.CHEST_TYPE)) {
                                ChestType chestType = (ChestType)state.get(Properties.CHEST_TYPE);
                                if (chestType != ChestType.SINGLE) {
                                    Direction facing = (Direction)state.get(Properties.HORIZONTAL_FACING);
                                    BlockPos otherPos = null;
                                    if (chestType == ChestType.LEFT) {
                                        otherPos = pos.offset(facing.rotateYClockwise());
                                    } else {
                                        otherPos = pos.offset(facing.rotateYCounterclockwise());
                                    }

                                    processedPositions.add(otherPos);
                                    container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.DOUBLE_CHEST);
                                    container.renderBox = container.renderBox
                                        .union(
                                            new Box(
                                                otherPos.getX(),
                                                otherPos.getY(),
                                                otherPos.getZ(),
                                                otherPos.getX() + 1,
                                                otherPos.getY() + 1,
                                                otherPos.getZ() + 1
                                            )
                                        );
                                } else {
                                    container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.CHEST);
                                }
                            } else {
                                container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.CHEST);
                            }
                        } else if (block instanceof TrappedChestBlock) {
                            if (state.contains(Properties.CHEST_TYPE)) {
                                ChestType chestType = (ChestType)state.get(Properties.CHEST_TYPE);
                                if (chestType != ChestType.SINGLE) {
                                    Direction facing = (Direction)state.get(Properties.HORIZONTAL_FACING);
                                    BlockPos otherPos = null;
                                    if (chestType == ChestType.LEFT) {
                                        otherPos = pos.offset(facing.rotateYClockwise());
                                    } else {
                                        otherPos = pos.offset(facing.rotateYCounterclockwise());
                                    }

                                    processedPositions.add(otherPos);
                                    container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.DOUBLE_TRAPPED_CHEST);
                                    container.renderBox = container.renderBox
                                        .union(
                                            new Box(
                                                otherPos.getX(),
                                                otherPos.getY(),
                                                otherPos.getZ(),
                                                otherPos.getX() + 1,
                                                otherPos.getY() + 1,
                                                otherPos.getZ() + 1
                                            )
                                        );
                                } else {
                                    container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.TRAPPED_CHEST);
                                }
                            } else {
                                container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.TRAPPED_CHEST);
                            }
                        } else if (block instanceof BarrelBlock) {
                            container = new StashMover.ContainerInfo(pos, StashMover.ContainerType.BARREL);
                        }

                        if (container != null) {
                            StashMover.ContainerInfo prev = known.get(container.pos);
                            if (prev != null && prev.type == container.type) {
                                container.isEmpty = prev.isEmpty;
                                container.isFull = prev.isFull;
                            }

                            containers.add(container);
                            processedPositions.add(pos);
                        }
                    }
                }
            }
        }

        for (StashMover.ContainerInfo prev : known.values()) {
            if (!this.mc.world.getChunkManager().isChunkLoaded(prev.pos.getX() >> 4, prev.pos.getZ() >> 4)) {
                prev.skipped = false;
                containers.add(prev);
            }
        }
    }

    private void checkLocation() {
        if (this.isNearInputArea()) {
            this.enderChestEmptied = false;
            this.ecFreeSlots = -1;
            this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true, true);
            this.info("Found %s input containers", new Object[]{inputContainers.size()});
            if (this.goBackMethod.get() == StashMover.TransportMethod.PEARL) {
                this.info("Near input area, ensuring the input stasis is armed first", new Object[0]);
                this.currentState = StashMover.ProcessState.RESET_PEARL_PICKUP;
                this.hasThrownPearl = false;
                this.hasPlacedShulker = false;
                this.isGoingToInput = true;
            } else {
                this.info("Near input area, starting input process", new Object[0]);
                this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                this.stateTimer = 0;
            }
        } else if (this.isNearOutputArea()) {
            this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false, true);
            this.info("Found %s output containers", new Object[]{outputContainers.size()});
            if (this.forwardMethod.get() == StashMover.TransportMethod.PEARL) {
                this.info("Near output area, resetting pearl first", new Object[0]);
                this.currentState = StashMover.ProcessState.RESET_PEARL_PICKUP;
                this.hasThrownPearl = false;
                this.hasPlacedShulker = false;
                this.isGoingToInput = false;
            } else {
                this.info("Near output area, resuming deposit", new Object[0]);
                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                this.stateTimer = 10;
            }
        } else {
            this.warning("Not near any configured area! Will retry in 5 seconds...", new Object[0]);
            if (BepSettings.debug()) {
                this.warning("Input area not set", new Object[0]);
                this.warning("Output area not set", new Object[0]);
            }

            this.currentState = StashMover.ProcessState.IDLE;
            this.stateTimer = 100;
        }
    }

    private void handleInputProcess() {
        if (this.killBasedForward()) {
            this.killFerryDecideInput();
        } else if (this.isInventoryFull()) {
            if ((Boolean)this.fillEnderChest.get() && !this.isEnderChestFull()) {
                this.info("Inventory full, checking enderchest...", new Object[0]);
                this.findOrPlaceEnderChest();
            } else {
                this.info("Inventory full and enderchest not available/full, travelling to output", new Object[0]);
                this.startForwardTransport();
            }
        } else {
            this.findNextInputContainer();
        }
    }

    private void findNextInputContainer() {
        this.currentContainer = inputContainers.stream()
            .filter(c -> !c.isEmpty && !c.skipped)
            .min(Comparator.comparingDouble(c -> this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(c.pos))))
            .orElse(null);
        if (this.currentContainer == null) {
            if (!this.hasItemsToTransfer() && (!this.useEnderChest() || !this.hasItemsInEnderChest())) {
                this.info("No containers with items found, rescanning...", new Object[0]);
                this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true);
                this.currentContainer = inputContainers.stream()
                    .filter(c -> !c.isEmpty && !c.skipped)
                    .min(Comparator.comparingDouble(c -> this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(c.pos))))
                    .orElse(null);
                if (this.currentContainer != null) {
                    this.info("Found container after rescan", new Object[0]);
                    this.moveToContainer(this.currentContainer);
                } else {
                    this.info("No containers found, waiting 5 seconds...", new Object[0]);
                    this.currentState = StashMover.ProcessState.IDLE;
                    this.stateTimer = 100;
                }
            } else {
                this.info("All input containers processed, travelling to output!", new Object[0]);
                this.startForwardTransport();
            }
        } else {
            this.info("Moving to container", new Object[0]);
            this.moveToContainer(this.currentContainer);
        }
    }

    private void moveToContainer(StashMover.ContainerInfo container) {
        if (container != null) {
            this.currentContainer = container;
            if (this.movingToContainer != container) {
                this.movingToContainer = container;
                this.resetContainerCounters();
            }

            Vec3d eyePos = this.mc.player.getEyePos();
            BlockHitResult hit = this.findVisibleHit(container, eyePos);
            this.standTargets.clear();
            this.standTargets.addAll(this.findValidStandingPositionsNear(container.pos));
            if (this.closeEnoughToOpen(hit, this.standTargets, this.containerOpenFailures)) {
                this.cancelBaritone();
                this.alignTicks = 0;
                this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                this.stateTimer = 0;
            } else {
                this.cancelBaritone();
                this.setBaritoneGoal(this.containerGoal(container));
                this.pathStartPos = this.mc.player.getBlockPos();
                this.currentState = StashMover.ProcessState.MOVING_TO_CONTAINER;
                double distance = eyePos.distanceTo(Vec3d.ofCenter(container.pos));
                this.moveTimeoutTicks = distance > 20.0 ? 200 : (distance > 10.0 ? 120 : 80);
                this.pathGraceTicks = 10;
                this.stateTimer = 0;
                this.info("Moving to container (distance: %sm)", new Object[]{String.format("%.1f", distance)});
            }
        }
    }

    private Goal containerGoal(StashMover.ContainerInfo container) {
        if (this.goalTier == 0 && !this.standTargets.isEmpty()) {
            return this.standingSpotsGoal(this.standTargets);
        } else {
            return (Goal)(this.goalTier <= 1 ? new GoalNear(this.getInteractBlock(container), 2) : new GoalGetToBlock(this.getInteractBlock(container)));
        }
    }

    private Goal standingSpotsGoal(List<BlockPos> spots) {
        return new GoalComposite(spots.stream().limit(16L).map(GoalBlock::new).toArray(Goal[]::new));
    }

    private List<BlockPos> findValidStandingPositionsNear(BlockPos containerPos) {
        BlockPos otherHalf = this.getOtherHalf(containerPos);
        Vec3d playerPos = this.mc.player.getEntityPos();
        int r = MathHelper.ceil(this.effectiveContainerReach());

        record Scored(BlockPos pos, double score) {
        }

        List<Scored> scored = new ArrayList<>();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos checkPos = containerPos.add(dx, dy, dz);
                    if (this.isValidStandingSpot(checkPos)) {
                        double reach = this.openReachFrom(checkPos, containerPos, otherHalf);
                        if (!(reach < 0.0)) {
                            scored.add(new Scored(checkPos, reach + Vec3d.ofCenter(checkPos).distanceTo(playerPos) * 0.05));
                        }
                    }
                }
            }
        }

        scored.sort(Comparator.comparingDouble(Scored::score));
        return scored.stream().map(Scored::pos).toList();
    }

    private double openReachFrom(BlockPos standBlock, BlockPos target, BlockPos other) {
        Vec3d eye = Vec3d.of(standBlock).add(0.5, 1.62, 0.5);
        double best = -1.0;
        BlockPos[] halves = other == null ? new BlockPos[]{target} : new BlockPos[]{target, other};

        for (BlockPos half : halves) {
            Vec3d aim = this.containerAimPoint(half, eye);
            if (aim != null) {
                double d = eye.distanceTo(aim);
                if (!(d > this.effectiveContainerReach())) {
                    BlockHitResult clip = this.mc
                        .world
                        .raycast(new RaycastContext(eye, aim, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
                    boolean clear;
                    if (clip.getType() != Type.BLOCK) {
                        clear = true;
                    } else {
                        BlockPos hp = clip.getBlockPos();
                        clear = hp.equals(half) || hp.equals(target) || other != null && hp.equals(other);
                    }

                    if (clear && (best < 0.0 || d < best)) {
                        best = d;
                    }
                }
            }
        }

        return best;
    }

    private boolean isValidStandingSpot(BlockPos pos) {
        BlockState at = this.mc.world.getBlockState(pos);
        BlockState above = this.mc.world.getBlockState(pos.up());
        BlockState below = this.mc.world.getBlockState(pos.down());
        return at.getCollisionShape(this.mc.world, pos).isEmpty()
            && at.getFluidState().isEmpty()
            && above.getCollisionShape(this.mc.world, pos.up()).isEmpty()
            && Block.isFaceFullSquare(below.getCollisionShape(this.mc.world, pos.down()), Direction.UP);
    }

    private void handleMovingToContainer() {
        if (this.currentContainer == null) {
            this.currentState = this.isNearOutputArea() ? StashMover.ProcessState.OUTPUT_PROCESS : StashMover.ProcessState.INPUT_PROCESS;
        } else {
            Vec3d eyePos = this.mc.player.getEyePos();
            BlockHitResult hit = this.findVisibleHit(this.currentContainer, eyePos);
            if (this.closeEnoughToOpen(hit, this.standTargets, this.containerOpenFailures)) {
                this.cancelBaritone();
                this.alignTicks = 0;
                this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                this.stateTimer = 0;
                this.info("Reached container, opening...", new Object[0]);
            } else if (this.pathGraceTicks > 0) {
                this.pathGraceTicks--;
            } else if (!this.isCalculatingPath()) {
                if (this.isPathing()) {
                    if (--this.moveTimeoutTicks <= 0) {
                        this.cancelBaritone();
                        if (++this.repathAttempts > (Integer)this.maxRetries.get()) {
                            this.skipCurrentContainer("path timeout");
                        } else {
                            this.warning("Movement timeout, re-pathing (%s/%s)", new Object[]{this.repathAttempts, this.maxRetries.get()});
                            this.moveToContainer(this.currentContainer);
                        }
                    }
                } else {
                    boolean stalled = this.pathStartPos != null && this.mc.player.getBlockPos().equals(this.pathStartPos);
                    if (stalled) {
                        if (this.goalTier < 2) {
                            this.goalTier++;
                            this.warning("Goal unreachable from here, loosening goal (tier %s)", new Object[]{this.goalTier});
                            this.moveToContainer(this.currentContainer);
                        } else if (!this.tryLastResortOpen(hit, eyePos)) {
                            this.skipCurrentContainer("unreachable by Baritone");
                        }
                    } else if (++this.repathAttempts > (Integer)this.maxRetries.get()) {
                        if (!this.tryLastResortOpen(hit, eyePos)) {
                            this.skipCurrentContainer("unreachable by Baritone");
                        }
                    } else {
                        this.warning("Path stopped short, re-pathing (%s/%s)", new Object[]{this.repathAttempts, this.maxRetries.get()});
                        this.cancelBaritone();
                        this.goalTier = 0;
                        this.moveToContainer(this.currentContainer);
                    }
                }
            }
        }
    }

    private void handleOpeningContainer() {
        if (this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            this.handleOpenedContainerMenu();
        } else if (this.currentContainer == null) {
            this.currentState = this.isNearOutputArea() ? StashMover.ProcessState.OUTPUT_PROCESS : StashMover.ProcessState.INPUT_PROCESS;
        } else {
            this.cancelBaritone();
            this.mc.options.sneakKey.setPressed(false);
            Vec3d eyePos = this.mc.player.getEyePos();
            BlockHitResult hit = this.findVisibleHit(this.currentContainer, eyePos);
            if (hit != null && !(eyePos.distanceTo(hit.getPos()) > this.openReach())) {
                if (!this.lookAtReal(hit.getPos())) {
                    this.alignTicks = 0;
                } else if (this.alignTicks++ >= 1) {
                    this.info("Opening container (attempt %s)", new Object[]{this.containerOpenFailures + 1});
                    this.openTarget = hit.getBlockPos().toImmutable();
                    this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hit);
                    this.mc.player.swingHand(Hand.MAIN_HAND);
                    this.currentState = StashMover.ProcessState.WAITING;
                    this.openWaitTicks = (Integer)this.openDelay.get();
                }
            } else if (++this.repathAttempts > (Integer)this.maxRetries.get()) {
                this.skipCurrentContainer("no clean angle to open");
            } else {
                this.moveToContainer(this.currentContainer);
            }
        }
    }

    private void cancelBaritone() {
        if (this.baritoneBusy()) {
            BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
        }
    }

    private boolean baritoneBusy() {
        return StashMoverGuards.baritoneBusy(
            this.isPathing(), this.isCalculatingPath(), BARITONE_PRESENT && BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().isActive()
        );
    }

    private boolean isPathing() {
        return BARITONE_PRESENT && BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing();
    }

    private boolean isCalculatingPath() {
        return BARITONE_PRESENT && BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().getInProgress().isPresent();
    }

    private boolean closeEnoughToOpen(BlockHitResult hit, List<BlockPos> stands, int openFailures) {
        if (hit == null) {
            return false;
        } else {
            double d = this.mc.player.getEyePos().distanceTo(hit.getPos());
            if (d > this.effectiveContainerReach()) {
                return false;
            } else if (d <= 2.5 || stands.contains(this.mc.player.getBlockPos())) {
                return true;
            } else {
                return openFailures > 0 ? false : !this.isPathing() && !this.isCalculatingPath() || d <= this.effectiveContainerReach() - 0.5;
            }
        }
    }

    private boolean tryLastResortOpen(BlockHitResult hit, Vec3d eyePos) {
        if (hit != null && !(eyePos.distanceTo(hit.getPos()) > this.effectiveContainerReach())) {
            this.warning("Could not path closer, opening from current position", new Object[0]);
            this.cancelBaritone();
            this.alignTicks = 0;
            this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
            this.stateTimer = 0;
            return true;
        } else {
            return false;
        }
    }

    private void setBaritoneGoal(Goal goal) {
        BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
    }

    private void resetContainerCounters() {
        this.containerOpenFailures = 0;
        this.repathAttempts = 0;
        this.alignTicks = 0;
        this.breakingStarted = false;
        this.moveTimeoutTicks = 0;
        this.pathGraceTicks = 0;
        this.openWaitTicks = 0;
        this.goalTier = 0;
        this.pathStartPos = null;
        this.openTarget = null;
    }

    private GenericContainerScreenHandler acceptOpenedMenu(int expectedSlots) {
        ScreenHandler menu = this.mc.player.currentScreenHandler;
        boolean shown = this.mc.currentScreen instanceof GenericContainerScreen screen && screen.getScreenHandler() == menu;
        boolean matches = menu instanceof GenericContainerScreenHandler chest
            && StashMoverGuards.menuMatches(this.openTarget != null, menu != this.openedMenu, shown, chest.getRows(), expectedSlots);
        this.openTarget = null;
        if (!matches) {
            return null;
        } else {
            this.openedMenu = menu;
            return (GenericContainerScreenHandler)menu;
        }
    }

    private int liveContainerSlots(BlockPos pos) {
        if (pos == null) {
            return -1;
        } else {
            BlockState state = this.mc.world.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock && state.contains(Properties.CHEST_TYPE)) {
                return state.get(Properties.CHEST_TYPE) == ChestType.SINGLE ? 27 : 54;
            } else {
                return state.getBlock() instanceof BarrelBlock ? 27 : -1;
            }
        }
    }

    private int liveEnderChestSlots(BlockPos pos) {
        return pos != null && this.mc.world.getBlockState(pos).getBlock() instanceof EnderChestBlock ? 27 : -1;
    }

    private void handleOpenedContainerMenu() {
        GenericContainerScreenHandler menu = this.acceptOpenedMenu(this.currentContainer == null ? -1 : this.liveContainerSlots(this.openTarget));
        if (menu != null) {
            this.currentContainer.totalSlots = menu.getRows() * 9;
            this.onContainerOpened();
        } else if (this.closeContainer()) {
            this.warning("The menu that opened does not match the container, closing it", new Object[0]);
            if (this.currentContainer == null) {
                this.currentState = this.isNearOutputArea() ? StashMover.ProcessState.OUTPUT_PROCESS : StashMover.ProcessState.INPUT_PROCESS;
            } else if (++this.containerOpenFailures >= (Integer)this.maxRetries.get()) {
                this.skipCurrentContainer("opened a different menu");
            } else {
                this.alignTicks = 0;
                this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
            }
        }
    }

    private void onContainerOpened() {
        this.stopAllMovement();
        this.mc.options.sneakKey.setPressed(false);
        this.resetContainerCounters();
        this.outputSkipResets = 0;
        this.movingToContainer = null;
        this.currentState = StashMover.ProcessState.TRANSFERRING_ITEMS;
        this.stateTimer = (Integer)this.transferDelay.get();
        this.info("Container opened successfully!", new Object[0]);
    }

    private void skipCurrentContainer(String reason) {
        this.cancelBaritone();
        this.stopAllMovement();
        if (this.currentContainer != null) {
            this.warning("Skipping container at %s (%s)", new Object[]{this.currentContainer.pos.toShortString(), Lang.tr(reason)});
            this.currentContainer.skipped = true;
        }

        this.currentContainer = null;
        this.movingToContainer = null;
        this.resetContainerCounters();
        this.currentState = this.isNearOutputArea() ? StashMover.ProcessState.OUTPUT_PROCESS : StashMover.ProcessState.INPUT_PROCESS;
    }

    private BlockPos getInteractBlock(StashMover.ContainerInfo container) {
        BlockPos pos = container.pos;
        if (container.type == StashMover.ContainerType.DOUBLE_CHEST || container.type == StashMover.ContainerType.DOUBLE_TRAPPED_CHEST) {
            BlockPos other = this.getOtherHalf(pos);
            if (other != null) {
                Vec3d eye = this.mc.player.getEyePos();
                if (eye.squaredDistanceTo(Vec3d.ofCenter(other)) < eye.squaredDistanceTo(Vec3d.ofCenter(pos))) {
                    return other;
                }
            }
        }

        return pos;
    }

    private BlockPos getOtherHalf(BlockPos pos) {
        BlockState state = this.mc.world.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.contains(Properties.CHEST_TYPE) && state.contains(Properties.HORIZONTAL_FACING)) {
            ChestType type = (ChestType)state.get(Properties.CHEST_TYPE);
            Direction facing = (Direction)state.get(Properties.HORIZONTAL_FACING);
            if (type == ChestType.LEFT) {
                return pos.offset(facing.rotateYClockwise());
            }

            if (type == ChestType.RIGHT) {
                return pos.offset(facing.rotateYCounterclockwise());
            }
        }

        return null;
    }

    private BlockHitResult findVisibleHit(StashMover.ContainerInfo container, Vec3d eyePos) {
        BlockPos target = this.getInteractBlock(container);
        Vec3d aim = this.containerAimPoint(target, eyePos);
        if (aim == null) {
            return null;
        } else if (eyePos.distanceTo(aim) > this.openReach()) {
            return null;
        } else {
            BlockHitResult clip = this.mc.world.raycast(new RaycastContext(eyePos, aim, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
            if (clip.getType() == Type.BLOCK) {
                BlockPos hp = clip.getBlockPos();
                return !hp.equals(target) && !hp.equals(this.getOtherHalf(target)) ? null : clip;
            } else {
                return new BlockHitResult(aim, this.nearestFace(target, aim), target, false);
            }
        }
    }

    private Vec3d containerAimPoint(BlockPos target, Vec3d eye) {
        BlockState state = this.mc.world.getBlockState(target);
        if (state.isAir()) {
            return null;
        } else {
            VoxelShape shape = state.getOutlineShape(this.mc.world, target);
            Box box;
            if (shape.isEmpty()) {
                box = new Box(target);
            } else {
                box = shape.getBoundingBox().offset(target.getX(), target.getY(), target.getZ());
            }

            double x = clamp(eye.x, box.minX, box.maxX);
            double y = clamp(eye.y, box.minY, box.maxY);
            double z = clamp(eye.z, box.minZ, box.maxZ);
            return new Vec3d(x, y, z);
        }
    }

    private Direction nearestFace(BlockPos pos, Vec3d point) {
        double dx = point.x - (pos.getX() + 0.5);
        double dy = point.y - (pos.getY() + 0.5);
        double dz = point.z - (pos.getZ() + 0.5);
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return dx > 0.0 ? Direction.EAST : Direction.WEST;
        } else if (az >= ay) {
            return dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
        } else {
            return dy > 0.0 ? Direction.UP : Direction.DOWN;
        }
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : (v > max ? max : v);
    }

    private boolean lookAtReal(Vec3d point) {
        float[] rot = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), point);
        return this.turnTowardsReal(rot[0], rot[1]);
    }

    private boolean turnTowardsReal(float targetYaw, float targetPitch) {
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float curYaw = this.mc.player.getYaw();
        float curPitch = this.mc.player.getPitch();
        float dYaw = MathHelper.wrapDegrees(targetYaw - curYaw);
        float dPitch = targetPitch - curPitch;
        float newYaw = curYaw + MathHelper.clamp(dYaw, -maxStep, maxStep);
        float newPitch = MathHelper.clamp(curPitch + MathHelper.clamp(dPitch, -maxStep, maxStep), -90.0F, 90.0F);
        this.mc.player.setYaw(newYaw);
        this.mc.player.setPitch(newPitch);
        this.mc.player.setHeadYaw(newYaw);
        return Math.abs(dYaw) <= 3.0F && Math.abs(dPitch) <= 3.0F;
    }

    private void lookAtBlockReal(BlockPos pos) {
        if (pos != null) {
            Vec3d eye = this.mc.player.getEyePos();
            Vec3d aim = this.containerAimPoint(pos, eye);
            this.lookAtReal(aim != null ? aim : Vec3d.ofCenter(pos));
        }
    }

    private BlockHitResult blockHit(BlockPos pos, Vec3d eye) {
        Vec3d aim = this.containerAimPoint(pos, eye);
        if (aim == null) {
            return null;
        } else {
            BlockHitResult clip = this.mc.world.raycast(new RaycastContext(eye, aim, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
            if (clip.getType() == Type.BLOCK) {
                BlockPos hp = clip.getBlockPos();
                return hp.equals(pos) ? clip : null;
            } else {
                return new BlockHitResult(aim, this.nearestFace(pos, aim), pos, false);
            }
        }
    }

    private void handleWaiting() {
        if (this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            this.handleOpenedContainerMenu();
        } else if (this.currentContainer == null) {
            this.currentState = this.isNearOutputArea() ? StashMover.ProcessState.OUTPUT_PROCESS : StashMover.ProcessState.INPUT_PROCESS;
        } else {
            this.lookAtBlockReal(this.getInteractBlock(this.currentContainer));
            if (this.openWaitTicks > 0) {
                this.openWaitTicks--;
            } else {
                this.containerOpenFailures++;
                if (this.containerOpenFailures >= (Integer)this.maxRetries.get()) {
                    this.skipCurrentContainer(Lang.f("did not open after %s attempts", this.containerOpenFailures));
                } else {
                    this.info("Container didn't open, retrying (%s/%s)", new Object[]{this.containerOpenFailures, this.maxRetries.get()});
                    this.alignTicks = 0;
                    this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                    this.stateTimer = 0;
                }
            }
        }
    }

    private void stopAllMovement() {
        this.mc.options.forwardKey.setPressed(false);
        this.mc.options.backKey.setPressed(false);
        this.mc.options.leftKey.setPressed(false);
        this.mc.options.rightKey.setPressed(false);
        this.mc.options.jumpKey.setPressed(false);
        this.mc.options.sneakKey.setPressed(false);
        this.mc.options.sprintKey.setPressed(false);
    }

    private boolean settledForInventoryClick() {
        return this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler ? false : this.settledForInventoryAction();
    }

    private boolean settledForInventoryAction() {
        if (this.mc.player != null
            && this.mc.world != null
            && this.mc.interactionManager != null
            && this.mc.getNetworkHandler() != null
            && !this.mc.player.isDead()) {
            this.stopAllMovement();
            this.mc.player.setSprinting(false);
            if (this.baritoneBusy()) {
                this.cancelBaritone();
                this.stateTimer = 5;
                return false;
            } else if (!GrimUtils.inventoryClickClean()) {
                this.stateTimer = 2;
                return false;
            } else {
                return true;
            }
        } else {
            return false;
        }
    }

    private boolean readyForContainerAction() {
        if (!this.settledForInventoryAction()) {
            return false;
        } else if (!this.mc.player.currentScreenHandler.getCursorStack().isEmpty()) {
            if (!this.containerCursorWarned) {
                this.warning("Finish moving the cursor item before StashMover can continue.", new Object[0]);
            }

            this.containerCursorWarned = true;
            return false;
        } else {
            this.containerCursorWarned = false;
            return true;
        }
    }

    private boolean quickMove(GenericContainerScreenHandler menu, Slot slot, boolean reserved) {
        if (this.mc.player.currentScreenHandler == menu && this.readyForContainerAction()) {
            if (!reserved && !DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                return false;
            } else {
                this.mc.interactionManager.clickSlot(menu.syncId, slot.id, 0, SlotActionType.QUICK_MOVE, this.mc.player);
                return true;
            }
        } else {
            return false;
        }
    }

    private boolean closeContainer() {
        if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler) {
            return true;
        } else if (!this.readyForContainerAction()) {
            return false;
        } else {
            this.mc.player.closeHandledScreen();
            this.stateTimer = BepSettings.containerCloseDelay();
            return true;
        }
    }

    private boolean dropInventoryStack(int slot) {
        if (this.settledForInventoryClick() && this.readyForContainerAction()) {
            if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                return false;
            } else {
                InvUtils.drop().slot(slot);
                this.stateTimer = BepSettings.containerClickDelay();
                return true;
            }
        } else {
            return false;
        }
    }

    private void handleTransferringItems() {
        if (this.isNearInputArea()) {
            this.handleInputTransferringItems();
        } else if (this.isNearOutputArea()) {
            this.handleOutputTransferringItems();
        } else {
            this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
        }
    }

    private void handleInputTransferringItems() {
        if (!(this.mc.currentScreen instanceof GenericContainerScreen)) {
            if (this.currentContainer != null && !this.currentContainer.isEmpty && !this.currentContainer.isFull) {
                boolean inventoryHasSpace = false;

                for (int j = 0; j < 36; j++) {
                    if (this.mc.player.getInventory().getStack(j).isEmpty()) {
                        inventoryHasSpace = true;
                        break;
                    }
                }

                if (inventoryHasSpace) {
                    this.warning("Container window closed unexpectedly! Reopening...", new Object[0]);
                    this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                    this.stateTimer = 5;
                    this.containerOpenFailures++;
                    if (this.containerOpenFailures > 3) {
                        this.warning("Failed to reopen container multiple times, skipping", new Object[0]);
                        this.currentContainer = null;
                        this.containerOpenFailures = 0;
                        this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                    }

                    return;
                }
            }

            this.currentState = StashMover.ProcessState.INPUT_PROCESS;
        } else {
            if (this.currentContainer != null) {
                this.lookAtBlockReal(this.getInteractBlock(this.currentContainer));
            }

            if (!(this.mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler && handler == this.openedMenu)) {
                this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
            } else if (this.readyForContainerAction()) {
                if ((Boolean)this.onlyShulkers.get()) {
                    for (int jx = 0; jx < 36; jx++) {
                        ItemStack invStack = this.mc.player.getInventory().getStack(jx);
                        if (this.isDroppableNonShulker(invStack)) {
                            this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                            return;
                        }
                    }
                }

                if (this.isInventoryFull()) {
                    this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                } else if (this.killBasedForward() && this.inventoryCargoCount() >= this.ecBufferTarget()) {
                    this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                } else {
                    int moved = 0;
                    boolean reachedCap = false;

                    for (int i = 0; i < this.currentContainer.totalSlots && moved < BepSettings.containerTransferSpeed(); i++) {
                        Slot slot = handler.getSlot(i);
                        if (this.isCargo(slot.getStack())) {
                            if (!this.quickMove(handler, slot, moved > 0)) {
                                return;
                            }

                            this.itemsTransferred++;
                            moved++;
                            if (this.isInventoryFull() || this.killBasedForward() && this.inventoryCargoCount() >= this.ecBufferTarget()) {
                                reachedCap = true;
                                break;
                            }
                        }
                    }

                    if (moved > 0) {
                        if (reachedCap) {
                            this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                        }
                    } else {
                        boolean containerActuallyEmpty = true;

                        for (int ix = 0; ix < this.currentContainer.totalSlots; ix++) {
                            Slot slot = handler.getSlot(ix);
                            ItemStack stack = slot.getStack();
                            if (!stack.isEmpty() && (!(Boolean)this.onlyShulkers.get() || this.isShulkerBox(stack.getItem()))) {
                                containerActuallyEmpty = false;
                                break;
                            }
                        }

                        if (containerActuallyEmpty) {
                            this.currentContainer.isEmpty = true;
                            this.info("Container is now empty", new Object[0]);
                        }

                        this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                    }
                }
            }
        }
    }

    private void handleClosingContainer() {
        if (this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            if (this.closeContainer()) {
                ;
            }
        } else if (this.readyForContainerAction()) {
            if (this.isNearOutputArea()) {
                if ((Boolean)this.onlyShulkers.get()) {
                    for (int i = 0; i < 36; i++) {
                        ItemStack stack = this.mc.player.getInventory().getStack(i);
                        if (this.isDroppableNonShulker(stack)) {
                            String name = stack.getItem().getName().getString();
                            if (!this.dropInventoryStack(i)) {
                                return;
                            }

                            this.info("Dropped non-shulker at output: %s", new Object[]{name});
                            this.stateTimer = 5;
                            return;
                        }
                    }
                }

                this.currentContainer = null;
                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
            } else if (this.isNearInputArea()) {
                if ((Boolean)this.onlyShulkers.get()) {
                    boolean foundNonShulker = false;

                    for (int ix = 0; ix < 36; ix++) {
                        ItemStack stack = this.mc.player.getInventory().getStack(ix);
                        if (this.isDroppableNonShulker(stack)) {
                            String name = stack.getItem().getName().getString();
                            if (!this.dropInventoryStack(ix)) {
                                return;
                            }

                            this.info("Dropped non-shulker: %s", new Object[]{name});
                            this.stateTimer = 5;
                            foundNonShulker = true;
                            if (this.currentContainer != null && !this.currentContainer.isEmpty) {
                                this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                            } else {
                                this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                            }

                            return;
                        }
                    }

                    if (!foundNonShulker) {
                        this.info("No non-shulker items to drop", new Object[0]);
                    }
                }

                if (this.currentContainer != null && this.currentContainer.isEmpty && (Boolean)this.breakEmptyContainers.get()) {
                    this.breakingStarted = false;
                    this.currentState = StashMover.ProcessState.BREAKING_CONTAINER;
                    return;
                }

                if (this.killBasedForward()) {
                    this.currentContainer = null;
                    this.killFerryDecideInput();
                    return;
                }

                if (this.isInventoryFull()) {
                    this.info("Inventory full", new Object[0]);
                    if ((Boolean)this.fillEnderChest.get() && !this.isEnderChestFull()) {
                        this.info("Checking enderchest...", new Object[0]);
                        this.findOrPlaceEnderChest();
                    } else {
                        this.info("Inventory and enderchest full, travelling to output", new Object[0]);
                        this.currentContainer = null;
                        this.startForwardTransport();
                    }
                } else {
                    this.currentContainer = null;
                    this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                }
            } else {
                this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
            }
        }
    }

    private void handleBreakingContainer() {
        if (this.currentContainer == null) {
            this.currentState = StashMover.ProcessState.INPUT_PROCESS;
        } else {
            BlockPos pos = this.currentContainer.pos;
            if (this.mc.world.getBlockState(pos).isAir()) {
                this.mc.interactionManager.cancelBlockBreaking();
                inputContainers.remove(this.currentContainer);
                this.containersProcessed++;
                this.currentContainer = null;
                this.breakingStarted = false;
                this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                this.stateTimer = (Integer)this.moveDelay.get();
            } else {
                this.cancelBaritone();
                this.mc.options.sneakKey.setPressed(false);
                Vec3d eyePos = this.mc.player.getEyePos();
                Vec3d aim = this.containerAimPoint(pos, eyePos);
                if (aim != null && !(eyePos.distanceTo(aim) > this.openReach())) {
                    boolean aligned = this.lookAtReal(aim);
                    if (this.breakingStarted || aligned) {
                        Direction face = this.nearestFace(pos, eyePos);
                        if (!this.breakingStarted) {
                            this.mc.interactionManager.attackBlock(pos, face);
                            this.breakingStarted = true;
                        } else {
                            this.mc.interactionManager.updateBlockBreakingProgress(pos, face);
                        }

                        this.mc.player.swingHand(Hand.MAIN_HAND);
                    }
                } else {
                    this.warning("No clean angle to break container, skipping", new Object[0]);
                    this.mc.interactionManager.cancelBlockBreaking();
                    this.breakingStarted = false;
                    this.currentContainer = null;
                    this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                    this.stateTimer = (Integer)this.moveDelay.get();
                }
            }
        }
    }

    private void findOrPlaceEnderChest() {
        this.enderChestPos = this.findNearbyEnderChest();
        if (this.enderChestPos == null) {
            FindItemResult enderChest = this.hotbarEnderChest();
            if (enderChest.found()) {
                BlockPos placePos = this.findSuitablePlacePos();
                if (placePos != null) {
                    this.prepareEnderChestPlacement(placePos);
                    return;
                }
            }

            this.failEnderChest("no ender chest nearby or placeable");
        } else {
            this.ecOpenFailures = 0;
            this.ecRepathAttempts = 0;
            this.ecApproachTicks = 0;
            this.alignTicks = 0;
            this.pathGraceTicks = 0;
            this.openWaitTicks = 0;
            this.ecStandTargets.clear();
            this.pathStartPos = null;
            this.currentState = StashMover.ProcessState.OPENING_ENDERCHEST;
            this.stateTimer = 0;
        }
    }

    private void handleOpeningEnderChest() {
        if (this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler) {
            if (this.acceptOpenedMenu(this.liveEnderChestSlots(this.openTarget)) == null) {
                if (this.closeContainer()) {
                    this.warning("The menu that opened is not the ender chest, closing it", new Object[0]);
                    this.alignTicks = 0;
                    this.openWaitTicks = 0;
                }
            } else {
                this.ecOpenFailures = 0;
                this.ecRepathAttempts = 0;
                this.ecApproachTicks = 0;
                this.alignTicks = 0;
                this.pathGraceTicks = 0;
                this.openWaitTicks = 0;
                if (this.isNearOutputArea()) {
                    this.currentState = StashMover.ProcessState.EMPTYING_ENDERCHEST;
                } else {
                    this.currentState = StashMover.ProcessState.FILLING_ENDERCHEST;
                }

                this.stateTimer = (Integer)this.transferDelay.get();
            }
        } else if (this.openWaitTicks > 0) {
            this.openWaitTicks--;
            this.lookAtBlockReal(this.enderChestPos);
        } else if (this.ecOpenFailures >= (Integer)this.maxRetries.get()) {
            this.failEnderChest(Lang.f("did not open after %s attempts", this.ecOpenFailures));
        } else {
            if (this.enderChestPos == null || !(this.mc.world.getBlockState(this.enderChestPos).getBlock() instanceof EnderChestBlock)) {
                this.enderChestPos = this.findNearbyEnderChest();
                if (this.enderChestPos == null) {
                    FindItemResult enderChest = this.hotbarEnderChest();
                    if (enderChest.found()) {
                        BlockPos placePos = this.findSuitablePlacePos();
                        if (placePos != null) {
                            this.prepareEnderChestPlacement(placePos);
                            return;
                        }
                    }

                    this.failEnderChest("no ender chest found or available to place");
                    return;
                }
            }

            Vec3d eyePos = this.mc.player.getEyePos();
            BlockHitResult hit = this.blockHit(this.enderChestPos, eyePos);
            if (this.closeEnoughToOpen(hit, this.ecStandTargets, this.ecOpenFailures)) {
                this.cancelBaritone();
                this.mc.options.sneakKey.setPressed(false);
                if (!this.lookAtReal(hit.getPos())) {
                    this.alignTicks = 0;
                    if (++this.ecApproachTicks > BepSettings.navTimeout()) {
                        this.failEnderChest("could not aim at the ender chest");
                    }
                } else if (this.alignTicks++ >= 1) {
                    this.info("Opening enderchest (attempt %s)", new Object[]{this.ecOpenFailures + 1});
                    this.openTarget = this.enderChestPos;
                    this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hit);
                    this.mc.player.swingHand(Hand.MAIN_HAND);
                    this.alignTicks = 0;
                    this.ecApproachTicks = 0;
                    this.ecOpenFailures++;
                    this.openWaitTicks = (Integer)this.openDelay.get();
                }
            } else if (++this.ecApproachTicks > BepSettings.navTimeout()) {
                this.failEnderChest("could not get in reach of the ender chest");
            } else if (this.pathGraceTicks > 0) {
                this.pathGraceTicks--;
            } else if (!this.isCalculatingPath()) {
                if (!this.isPathing()) {
                    if (++this.ecRepathAttempts > (Integer)this.maxRetries.get()) {
                        this.failEnderChest("unreachable by Baritone");
                        return;
                    }

                    this.ecStandTargets.clear();
                    this.ecStandTargets.addAll(this.findValidStandingPositionsNear(this.enderChestPos));
                    boolean stalled = this.pathStartPos != null && this.mc.player.getBlockPos().equals(this.pathStartPos);
                    if (!stalled && !this.ecStandTargets.isEmpty()) {
                        this.setBaritoneGoal(this.standingSpotsGoal(this.ecStandTargets));
                    } else {
                        this.setBaritoneGoal(new GoalGetToBlock(this.enderChestPos));
                    }

                    this.pathStartPos = this.mc.player.getBlockPos();
                    this.info("Moving to enderchest (%s/%s)", new Object[]{this.ecRepathAttempts, this.maxRetries.get()});
                    this.pathGraceTicks = 10;
                }
            }
        }
    }

    private void failEnderChest(String reason) {
        this.clearEnderChestPlacement();
        this.openTarget = null;
        this.cancelBaritone();
        this.stopAllMovement();
        this.mc.options.sneakKey.setPressed(false);
        this.ecOpenFailures = 0;
        this.ecRepathAttempts = 0;
        this.ecApproachTicks = 0;
        this.alignTicks = 0;
        this.pathGraceTicks = 0;
        this.openWaitTicks = 0;
        if (!this.isNearOutputArea()) {
            if (this.killBasedForward()) {
                this.error(
                    "Could not use the input ender chest (%s). Stopping to avoid losing items on the kill \u2014 place a reachable ender chest at the input area.",
                    new Object[]{Lang.tr(reason)}
                );
                this.toggle();
            } else {
                this.warning("Skipping ender chest (%s), continuing without it", new Object[]{Lang.tr(reason)});
                this.enderChestFull = true;
                this.currentContainer = null;
                if (this.isInventoryFull()) {
                    this.startForwardTransport();
                } else {
                    this.currentState = StashMover.ProcessState.INPUT_PROCESS;
                }
            }
        } else {
            if (!this.enderChestHasItems && !this.killBasedForward()) {
                this.warning("Skipping output ender chest (%s)", new Object[]{Lang.tr(reason)});
                this.enderChestEmptied = true;
                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
            } else {
                this.error(
                    "Could not open the output ender chest (%s). Stopping so ender-chest cargo isn't abandoned \u2014 place a reachable ender chest at the output area.",
                    new Object[]{Lang.tr(reason)}
                );
                this.toggle();
            }
        }
    }

    private void handleFillingEnderChest() {
        if (!(this.mc.currentScreen instanceof GenericContainerScreen)) {
            this.checkNextStepAfterEnderChest();
        } else if (this.readyForContainerAction()) {
            this.lookAtBlockReal(this.enderChestPos);
            if (this.mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler && handler == this.openedMenu) {
                boolean enderChestHasSpace = false;

                for (int j = 0; j < 27; j++) {
                    if (handler.getSlot(j).getStack().isEmpty()) {
                        enderChestHasSpace = true;
                        break;
                    }
                }

                if (!enderChestHasSpace) {
                    this.enderChestFull = true;
                    this.ecFreeSlots = 0;
                    this.info("Enderchest is full", new Object[0]);
                    if (this.closeContainer()) {
                        this.stateTimer = BepSettings.containerCloseDelay();
                        this.checkNextStepAfterEnderChest();
                    }
                } else {
                    int moved = 0;

                    for (int i = 27; i < 63 && moved < BepSettings.containerTransferSpeed(); i++) {
                        Slot slot = handler.getSlot(i);
                        if (this.isCargo(slot.getStack())) {
                            if (this.countEnderChestFree(handler) == 0) {
                                this.enderChestFull = true;
                                this.ecFreeSlots = 0;
                                break;
                            }

                            if (!this.quickMove(handler, slot, moved > 0)) {
                                return;
                            }

                            this.itemsTransferred++;
                            this.enderChestHasItems = true;
                            moved++;
                        }
                    }

                    if (moved <= 0) {
                        boolean inventoryHasItems = false;

                        for (int ix = 0; ix < 36; ix++) {
                            ItemStack invStack = this.mc.player.getInventory().getStack(ix);
                            if (!invStack.isEmpty() && (!(Boolean)this.onlyShulkers.get() || this.isShulkerBox(invStack.getItem()))) {
                                inventoryHasItems = true;
                                break;
                            }
                        }

                        if (inventoryHasItems) {
                            this.stateTimer = (Integer)this.transferDelay.get();
                        } else {
                            this.ecFreeSlots = this.countEnderChestFree(handler);
                            if (this.closeContainer()) {
                                this.stateTimer = BepSettings.containerCloseDelay();
                                this.checkNextStepAfterEnderChest();
                            }
                        }
                    }
                }
            } else if (this.closeContainer()) {
                this.checkNextStepAfterEnderChest();
            }
        }
    }

    private int countEnderChestFree(GenericContainerScreenHandler handler) {
        int free = 0;

        for (int j = 0; j < 27; j++) {
            if (handler.getSlot(j).getStack().isEmpty()) {
                free++;
            }
        }

        return free;
    }

    private boolean containerHasFreeSlot(GenericContainerScreenHandler handler, int totalSlots) {
        for (int i = 0; i < totalSlots; i++) {
            if (handler.getSlot(i).getStack().isEmpty()) {
                return true;
            }
        }

        return false;
    }

    private boolean hasFreeInventorySlot() {
        for (int i = 0; i < 36; i++) {
            if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                return true;
            }
        }

        return false;
    }

    private void checkNextStepAfterEnderChest() {
        this.currentContainer = null;
        if (this.killBasedForward()) {
            this.killFerryDecideInput();
        } else {
            if (this.isInventoryFull() && this.enderChestFull) {
                this.info("Both inventory and enderchest are full, travelling to output", new Object[0]);
                this.startForwardTransport();
            } else {
                this.currentState = StashMover.ProcessState.INPUT_PROCESS;
            }
        }
    }

    private void handleEmptyingEnderChest() {
        if (!(this.mc.currentScreen instanceof GenericContainerScreen)) {
            this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
        } else if (this.readyForContainerAction()) {
            this.lookAtBlockReal(this.enderChestPos);
            if (this.mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler && handler == this.openedMenu) {
                boolean inventoryHasSpace = false;

                for (int i = 0; i < 36; i++) {
                    if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                        inventoryHasSpace = true;
                        break;
                    }
                }

                if (!inventoryHasSpace) {
                    this.info("Inventory full, closing enderchest to deposit items", new Object[0]);
                    if (this.closeContainer()) {
                        this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                    }
                } else {
                    boolean enderChestIsEmpty = true;

                    for (int ix = 0; ix < 27; ix++) {
                        if (!handler.getSlot(ix).getStack().isEmpty()) {
                            enderChestIsEmpty = false;
                            break;
                        }
                    }

                    if (enderChestIsEmpty) {
                        this.enderChestHasItems = false;
                        this.enderChestEmptied = true;
                        this.enderChestFull = false;
                        this.ecFreeSlots = 27;
                        this.info("Enderchest is empty, all items transferred", new Object[0]);
                        if (this.closeContainer()) {
                            this.stateTimer = BepSettings.containerCloseDelay();
                            this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                        }
                    } else {
                        int moved = 0;

                        for (int ixx = 0; ixx < 27 && moved < BepSettings.containerTransferSpeed(); ixx++) {
                            Slot slot = handler.getSlot(ixx);
                            if (this.isCargo(slot.getStack())) {
                                if (!this.hasFreeInventorySlot()) {
                                    break;
                                }

                                if (!this.quickMove(handler, slot, moved > 0)) {
                                    return;
                                }

                                this.itemsTransferred++;
                                moved++;
                            }
                        }

                        if (moved <= 0) {
                            if (inventoryHasSpace && (Boolean)this.onlyShulkers.get()) {
                                this.info("Only non-shulkers left in enderchest", new Object[0]);
                                this.enderChestHasItems = false;
                                this.enderChestEmptied = true;
                                if (!this.closeContainer()) {
                                    return;
                                }

                                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                            } else {
                                this.info("Inventory full, depositing items first", new Object[0]);
                                if (!this.closeContainer()) {
                                    return;
                                }

                                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                            }
                        }
                    }
                }
            } else if (this.closeContainer()) {
                this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
            }
        }
    }

    private void handlePearlLoading() {
        if (!this.waitingForPearl) {
            this.sendPearlCommand();
            this.waitingForPearl = true;
            this.lastPearlMessageTime = System.currentTimeMillis();
            this.pearlRetryCount = 0;
            this.initialPlayerPos = this.mc.player.getEntityPos();
        }

        Vec3d currentPos = this.mc.player.getEntityPos();
        double distance = currentPos.distanceTo(this.initialPlayerPos);
        if (distance > 100.0) {
            if (this.isNearOutputArea()) {
                if (++this.arrivalSettleTicks < 20) {
                    return;
                }

                this.arrivalSettleTicks = 0;
                this.info("Successfully pearl loaded to output area!", new Object[0]);
                this.waitingForPearl = false;
                this.currentState = StashMover.ProcessState.RESET_PEARL_PICKUP;
                this.hasThrownPearl = false;
                this.hasPlacedShulker = false;
                this.isGoingToInput = false;
                return;
            }

            if (!this.isNearInputArea()) {
                this.warning("Teleported but not to output area, retrying...", new Object[0]);
                this.waitingForPearl = false;
                this.currentState = StashMover.ProcessState.LOADING_PEARL;
                return;
            }
        }

        if (System.currentTimeMillis() - this.lastPearlMessageTime > (Integer)this.pearlTimeout.get() * 1000) {
            if (this.pearlRetryCount < (Integer)this.maxRetries.get()) {
                this.pearlRetryCount++;
                this.info("Pearl loading timeout, retrying (attempt %s/%s)", new Object[]{this.pearlRetryCount, this.maxRetries.get()});
                this.sendPearlCommand();
                this.lastPearlMessageTime = System.currentTimeMillis();
            } else {
                this.error("Pearl loading failed after %s retries! Stopping.", new Object[]{this.maxRetries.get()});
                this.waitingForPearl = false;
                this.toggle();
            }
        }
    }

    private void sendPearlCommand() {
        String randomSuffix = this.generateRandomString(8);
        String command = String.format("/msg %s %s %s", this.pearlPlayerName.get(), this.pearlCommand.get(), randomSuffix);
        ChatUtils.sendPlayerMsg(command);
        this.info("Sent pearl command: %s", new Object[]{command});
    }

    private void handleResetPearlPickup() {
        BlockPos pickupPos;
        BlockPos throwPos;
        if (this.isGoingToInput) {
            pickupPos = (BlockPos)this.inputPearlPickupPos.get();
            throwPos = (BlockPos)this.inputPearlThrowPos.get();
        } else {
            pickupPos = (BlockPos)this.outputPearlPickupPos.get();
            throwPos = (BlockPos)this.outputPearlThrowPos.get();
        }

        if (this.isUnsetPos(pickupPos) || this.isUnsetPos(throwPos)) {
            this.error("Pearl reset positions for the %s side are not configured! Stopping.", new Object[]{this.isGoingToInput ? "input" : "output"});
            this.toggle();
        } else if (!this.hasPlacedShulker && !this.hasThrownPearl && this.isStasisArmed(throwPos)) {
            this.info("Stasis already armed (pearl at throw position), skipping reset", new Object[0]);
            this.resumeAfterPearlReset();
        } else {
            double distance = this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(pickupPos));
            if (distance > 3.0) {
                GoalBlock goal = new GoalBlock(pickupPos);
                BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                this.stateTimer = (Integer)this.moveDelay.get();
            } else {
                if (!this.settledForInventoryClick()) {
                    return;
                }

                this.offhandRestoreStep = 0;
                if (this.ensureOffhandHasItem()) {
                    this.stateTimer = BepSettings.containerClickDelay();
                    return;
                }

                this.pearlPickupWaitRuns = 0;
                this.placeShulkerStep = 0;
                this.currentState = StashMover.ProcessState.RESET_PEARL_PLACE_SHULKER;
                this.stateTimer = 10;
            }
        }
    }

    private boolean isUnsetPos(BlockPos p) {
        return p.getX() == 0 && p.getY() == 64 && p.getZ() == 0;
    }

    private boolean isStasisArmed(BlockPos throwPos) {
        Box box = new Box(
            throwPos.getX() - 2,
            throwPos.getY() - 2,
            throwPos.getZ() - 2,
            throwPos.getX() + 3,
            throwPos.getY() + 3,
            throwPos.getZ() + 3
        );
        return !this.mc.world.getEntitiesByClass(EnderPearlEntity.class, box, e -> true).isEmpty();
    }

    private void resumeAfterPearlReset() {
        if (this.isNearInputArea()) {
            this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true, true);
            this.currentState = StashMover.ProcessState.INPUT_PROCESS;
            this.resumeInputPickup();
        } else if (this.isNearOutputArea()) {
            this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false, true);
            this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
            this.stateTimer = 5;
        } else {
            this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
        }
    }

    private void handleResetPearlPlaceShulker() {
        if (!this.hasPlacedShulker) {
            if (!this.settledForInventoryClick()) {
                return;
            }

            switch (this.placeShulkerStep) {
                case 0:
                    ItemStack slot0x = this.mc.player.getInventory().getStack(0);
                    if (slot0x.getItem() == Items.ENDER_PEARL) {
                        for (int ix = 1; ix < 36; ix++) {
                            if (this.mc.player.getInventory().getStack(ix).isEmpty()) {
                                if (!this.swapPlayerSlots(36, ix < 9 ? ix + 36 : ix)) {
                                    return;
                                }

                                this.info("Moved pearl from slot 0 temporarily", new Object[0]);
                                this.stateTimer = BepSettings.containerClickDelay();
                                break;
                            }
                        }
                    }

                    this.placeShulkerStep = 1;
                    break;
                case 1:
                    if (this.ensureOffhandHasItem()) {
                        this.stateTimer = BepSettings.containerClickDelay();
                        return;
                    }

                    this.placeShulkerStep = 2;
                    break;
                case 2:
                    ItemStack slot0 = this.mc.player.getInventory().getStack(0);
                    if (this.isShulkerBox(slot0.getItem())) {
                        this.offhandBackup = this.mc.player.getOffHandStack().copy();
                        this.offhandRestoreStep = 0;
                        if (!this.mc.player.getOffHandStack().isEmpty()) {
                            for (int i = 1; i < 36; i++) {
                                if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                                    if (!this.swapPlayerSlots(45, i < 9 ? i + 36 : i)) {
                                        return;
                                    }

                                    this.stateTimer = BepSettings.containerClickDelay();
                                    break;
                                }
                            }
                        }

                        this.placeShulkerStep = 3;
                    } else {
                        this.info("No shulker in slot 0, continuing without offhand shulker", new Object[0]);
                        this.hasPlacedShulker = true;
                        this.stateTimer = 5;
                    }
                    break;
                default:
                    if (!this.swapPlayerSlots(36, 45)) {
                        return;
                    }

                    this.hasPlacedShulker = true;
                    this.info("Placed shulker in offhand, now walking to pressure plate", new Object[0]);
                    BlockPos pickupPos = this.isGoingToInput ? (BlockPos)this.inputPearlPickupPos.get() : (BlockPos)this.outputPearlPickupPos.get();
                    GoalBlock goal = new GoalBlock(pickupPos);
                    BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                    this.stateTimer = 30;
            }
        } else {
            FindItemResult pearl = InvUtils.find(new Item[]{Items.ENDER_PEARL});
            if (pearl.found()) {
                this.info("Pearl picked up, moving to throw location", new Object[0]);
                this.approachHandoffs = 0;
                this.currentState = StashMover.ProcessState.RESET_PEARL_APPROACH;
                this.stateTimer = 5;
            } else {
                if (++this.pearlPickupWaitRuns > 100) {
                    if (!this.settledForInventoryClick()) {
                        return;
                    }

                    this.error(
                        "No pearl appeared at the %s pickup position \u2014 check the pearl supply/dispenser. Stopping.",
                        new Object[]{this.isGoingToInput ? "input" : "output"}
                    );
                    if (!this.restoreOffhandItem()) {
                        return;
                    }

                    this.toggle();
                    return;
                }

                BlockPos pickupPos = this.isGoingToInput ? (BlockPos)this.inputPearlPickupPos.get() : (BlockPos)this.outputPearlPickupPos.get();
                double distance = this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(pickupPos));
                if (distance > 1.0) {
                    GoalBlock goal = new GoalBlock(pickupPos);
                    BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                }

                this.stateTimer = 5;
            }
        }
    }

    private void handleResetPearlApproach() {
        BlockPos throwPos;
        if (this.isGoingToInput) {
            throwPos = (BlockPos)this.inputPearlThrowPos.get();
        } else {
            throwPos = (BlockPos)this.outputPearlThrowPos.get();
        }

        double distance = this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(throwPos));
        if (distance <= 1.5) {
            this.cancelBaritone();
            this.lastBaritoneGoal = null;
            this.safeRetreatPos = this.mc.player.getBlockPos();
            this.info("Starting precise positioning from adjacent block - stored safe retreat position", new Object[0]);
            this.prepareApproachTicks = 0;
            this.currentState = StashMover.ProcessState.RESET_PEARL_PREPARE;
            this.stateTimer = 5;
        } else if (BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing()) {
            this.stateTimer = 5;
        } else {
            BlockPos goalPos = null;
            this.safeRetreatPos = null;
            Direction[] preferredDirections = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

            for (Direction dir : preferredDirections) {
                BlockPos adjacent = throwPos.offset(dir);
                BlockState adjacentState = this.mc.world.getBlockState(adjacent);
                BlockState belowState = this.mc.world.getBlockState(adjacent.down());
                if (adjacentState.isAir() && belowState.isSolidBlock(this.mc.world, adjacent.down())) {
                    goalPos = adjacent;
                    this.safeRetreatPos = adjacent;
                    this.info("Found safe approach position from %s side", new Object[]{dir});
                    break;
                }
            }

            if (goalPos == null) {
                for (Direction dirx : preferredDirections) {
                    BlockPos candidate = throwPos.offset(dirx, 2);
                    BlockState state = this.mc.world.getBlockState(candidate);
                    BlockState belowState = this.mc.world.getBlockState(candidate.down());
                    if (state.isAir() && belowState.isSolidBlock(this.mc.world, candidate.down())) {
                        goalPos = candidate;
                        this.safeRetreatPos = throwPos.offset(dirx);
                        this.info("Using fallback approach position from %s side", new Object[]{dirx});
                        break;
                    }
                }
            }

            if (goalPos == null) {
                goalPos = throwPos.offset(Direction.NORTH, 2);
                this.safeRetreatPos = throwPos.offset(Direction.NORTH);
                this.warning("Using fallback approach position", new Object[0]);
            }

            if (goalPos.equals(this.lastBaritoneGoal) && !this.baritoneBusy()) {
                if (++this.approachHandoffs > 3) {
                    this.error("Could not reach the pearl throw spot. Stopping.", new Object[0]);
                    if (this.restoreOffhandItem()) {
                        this.toggle();
                    }
                } else {
                    this.lastBaritoneGoal = null;
                    this.safeRetreatPos = this.mc.player.getBlockPos();
                    this.prepareApproachTicks = 0;
                    this.currentState = StashMover.ProcessState.RESET_PEARL_PREPARE;
                    this.stateTimer = 5;
                }
            } else {
                if (this.lastBaritoneGoal == null || !this.lastBaritoneGoal.equals(goalPos)) {
                    this.lastBaritoneGoal = goalPos;
                    GoalBlock goal = new GoalBlock(goalPos);
                    BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                    this.info("Pathing to approach position", new Object[0]);
                }

                this.stateTimer = (Integer)this.moveDelay.get();
            }
        }
    }

    private void handleResetPearlPrepare() {
        BlockPos throwPos;
        double throwYaw;
        double throwPitch;
        if (this.isGoingToInput) {
            throwPos = (BlockPos)this.inputPearlThrowPos.get();
            throwYaw = (Double)this.inputPearlThrowYaw.get();
            throwPitch = (Double)this.inputPearlThrowPitch.get();
        } else {
            throwPos = (BlockPos)this.outputPearlThrowPos.get();
            throwYaw = (Double)this.outputPearlThrowYaw.get();
            throwPitch = (Double)this.outputPearlThrowPitch.get();
        }

        this.mc.options.sneakKey.setPressed(true);
        double targetX = throwPos.getX() + 0.5;
        double targetZ = throwPos.getZ() + 0.5;
        double dx = targetX - this.mc.player.getX();
        double dz = targetZ - this.mc.player.getZ();
        double horizontalDistance = Math.sqrt(dx * dx + dz * dz);
        double requiredYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double requiredPitch = 15.0;
        this.mc.player.setYaw((float)requiredYaw);
        this.mc.player.setPitch((float)requiredPitch);
        boolean inPosition = horizontalDistance < (Double)this.positionTolerance.get();
        if (!inPosition) {
            this.prepareApproachTicks++;
            this.mc.options.backKey.setPressed(false);
            this.mc.options.leftKey.setPressed(false);
            this.mc.options.rightKey.setPressed(false);
            this.mc.options.sneakKey.setPressed(true);
            this.mc.options.forwardKey.setPressed(true);
            if (this.prepareApproachTicks % 20 == 0) {
                this.info("Approaching throw spot (%.2f blocks away) Yaw: %.1f", new Object[]{horizontalDistance, requiredYaw});
            }

            if (this.prepareApproachTicks > 60 && horizontalDistance > 2.0) {
                if (this.prepareApproachTicks % 40 < 5) {
                    this.mc.options.forwardKey.setPressed(false);
                    this.mc.options.backKey.setPressed(true);
                    this.info("Backing up briefly to unstick", new Object[0]);
                } else {
                    this.mc.options.backKey.setPressed(false);
                    this.mc.options.forwardKey.setPressed(true);
                }
            }

            if (this.prepareApproachTicks > 120 && horizontalDistance < (Double)this.positionTolerance.get() * 1.5) {
                this.info("Close enough after timeout", new Object[0]);
                inPosition = true;
            } else if (this.prepareApproachTicks > 200) {
                this.warning("Could not reach throw spot, re-pathing", new Object[0]);
                this.stopAllMovement();
                this.lastBaritoneGoal = null;
                this.prepareApproachTicks = 0;
                this.currentState = StashMover.ProcessState.RESET_PEARL_APPROACH;
                this.stateTimer = 5;
                return;
            }

            if (!inPosition) {
                return;
            }
        }

        this.mc.options.forwardKey.setPressed(false);
        this.mc.options.backKey.setPressed(false);
        this.mc.options.leftKey.setPressed(false);
        this.mc.options.rightKey.setPressed(false);
        this.mc.options.sneakKey.setPressed(true);
        Rotations.rotate(throwYaw, throwPitch);
        this.mc.player.setYaw((float)throwYaw);
        this.mc.player.setPitch((float)throwPitch);
        this.info("Switching to throw angle - Yaw: %s Pitch: %s", new Object[]{String.format("%.3f", throwYaw), String.format("%.3f", throwPitch)});
        this.info("In position, ready to throw", new Object[0]);
        this.prepareApproachTicks = 0;
        this.currentState = StashMover.ProcessState.RESET_PEARL_THROW;
        this.stateTimer = 5;
    }

    private void handleResetPearlThrow() {
        double throwYaw;
        double throwPitch;
        if (this.isGoingToInput) {
            throwYaw = (Double)this.inputPearlThrowYaw.get();
            throwPitch = (Double)this.inputPearlThrowPitch.get();
        } else {
            throwYaw = (Double)this.outputPearlThrowYaw.get();
            throwPitch = (Double)this.outputPearlThrowPitch.get();
        }

        if (!this.hasThrownPearl) {
            if (this.noPearlAbortPending) {
                if (!this.settledForInventoryClick()) {
                    return;
                }

                if (!this.restoreOffhandItem()) {
                    return;
                }

                this.toggle();
                return;
            }

            this.mc.options.sneakKey.setPressed(true);
            if (!this.rotationSet) {
                Rotations.rotate(throwYaw, throwPitch);
                this.mc.player.setYaw((float)throwYaw);
                this.mc.player.setPitch((float)throwPitch);
                this.info("Set exact throw angle: Yaw=%s Pitch=%s", new Object[]{String.format("%.3f", throwYaw), String.format("%.3f", throwPitch)});
                this.rotationSet = true;
                this.rotationStabilizationTimer = 10;
                return;
            }

            if (this.rotationStabilizationTimer > 0) {
                Rotations.rotate(throwYaw, throwPitch);
                this.mc.player.setYaw((float)throwYaw);
                this.mc.player.setPitch((float)throwPitch);
                this.rotationStabilizationTimer--;
                if (this.rotationStabilizationTimer == 0) {
                    this.info("Rotation stabilized, ready to throw", new Object[0]);
                }

                return;
            }

            FindItemResult pearl = InvUtils.find(new Item[]{Items.ENDER_PEARL});
            if (pearl.found()) {
                if (pearl.slot() > 8) {
                    if (!this.settledForInventoryClick()) {
                        return;
                    }

                    if (!this.swapPlayerSlots(36, pearl.slot() == 40 ? 45 : pearl.slot())) {
                        return;
                    }

                    this.stateTimer = BepSettings.containerClickDelay();
                    this.rotationStabilizationTimer = 2;
                    return;
                }

                if (this.mc.player.getMainHandStack().getItem() != Items.ENDER_PEARL) {
                    this.previousSlot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                    InvUtils.swap(pearl.slot(), false);
                    this.stateTimer = 3;
                    return;
                }

                this.initialPlayerPos = this.mc.player.getEntityPos();
                this.info("Throwing pearl", new Object[0]);
                this.mc.interactionManager.interactItem(this.mc.player, Hand.MAIN_HAND);
                this.hasThrownPearl = true;
                this.pearlThrowTime = System.currentTimeMillis();
                this.info("Pearl thrown! Walking back immediately!", new Object[0]);
                this.mc.options.sneakKey.setPressed(true);
                this.mc.options.forwardKey.setPressed(false);
                this.mc.options.leftKey.setPressed(false);
                this.mc.options.rightKey.setPressed(false);
                this.mc.options.sprintKey.setPressed(false);
                this.mc.options.backKey.setPressed(true);
                ((InputAccessor)this.mc.player.input).setMovementForward(-1.0F);
                ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
                this.rotationSet = false;
                this.retreatTicks = 20;
                this.currentState = StashMover.ProcessState.RESET_PEARL_WAIT;
            } else {
                this.error("No ender pearl to arm the %s stasis! Stopping.", new Object[]{this.isGoingToInput ? "input" : "output"});
                this.mc.options.sneakKey.setPressed(false);
                this.noPearlAbortPending = true;
            }
        }
    }

    private void handleResetPearlWait() {
        if (this.retreatTicks > 0) {
            this.mc.options.sneakKey.setPressed(true);
            double throwYaw;
            double throwPitch;
            if (this.isGoingToInput) {
                throwYaw = (Double)this.inputPearlThrowYaw.get();
                throwPitch = (Double)this.inputPearlThrowPitch.get();
            } else {
                throwYaw = (Double)this.outputPearlThrowYaw.get();
                throwPitch = (Double)this.outputPearlThrowPitch.get();
            }

            Rotations.rotate(throwYaw, throwPitch);
            this.mc.player.setYaw((float)throwYaw);
            this.mc.player.setPitch((float)throwPitch);
            this.mc.options.forwardKey.setPressed(false);
            this.mc.options.leftKey.setPressed(false);
            this.mc.options.rightKey.setPressed(false);
            this.mc.options.sprintKey.setPressed(false);
            this.mc.options.backKey.setPressed(true);
            ((InputAccessor)this.mc.player.input).setMovementForward(-1.0F);
            ((InputAccessor)this.mc.player.input).setMovementSideways(0.0F);
            if (this.safeRetreatPos != null
                && Math.hypot(
                        this.mc.player.getX() - (this.safeRetreatPos.getX() + 0.5),
                        this.mc.player.getZ() - (this.safeRetreatPos.getZ() + 0.5)
                    )
                    < 0.5) {
                this.info("Reached safe position!", new Object[0]);
                this.retreatTicks = 1;
            }

            if (--this.retreatTicks == 0) {
                this.info("Safe distance reached", new Object[0]);
                this.mc.options.forwardKey.setPressed(false);
                this.mc.options.backKey.setPressed(false);
                ((InputAccessor)this.mc.player.input).setMovementForward(0.0F);
                this.mc.options.sneakKey.setPressed(false);
                Rotations.rotate(this.mc.player.getYaw(), this.mc.player.getPitch());
                if (this.initialPlayerPos == null) {
                    this.initialPlayerPos = this.mc.player.getEntityPos();
                }
            }
        } else {
            this.mc.options.sneakKey.setPressed(false);
            this.mc.options.forwardKey.setPressed(false);
            this.mc.options.backKey.setPressed(false);
            this.mc.options.leftKey.setPressed(false);
            this.mc.options.rightKey.setPressed(false);
            this.mc.options.sprintKey.setPressed(false);
            Rotations.rotate(this.mc.player.getYaw(), this.mc.player.getPitch());
            if (System.currentTimeMillis() - this.pearlThrowTime > (Integer)this.pearlWaitTime.get() * 1000) {
                double distance = this.mc.player.getEntityPos().distanceTo(this.initialPlayerPos);
                FindItemResult pearlCheck = InvUtils.find(new Item[]{Items.ENDER_PEARL});
                boolean stillHasPearl = pearlCheck.found() && pearlCheck.count() > 0;
                if (distance < 5.0 && !stillHasPearl) {
                    this.info("Pearl successfully placed in stasis (no pearl in inventory)", new Object[0]);
                    if (!this.restoreOffhandItem()) {
                        return;
                    }

                    if (this.previousSlot >= 0 && this.previousSlot < 9) {
                        ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(this.previousSlot);
                        this.previousSlot = -1;
                    }

                    this.hasThrownPearl = false;
                    this.hasPlacedShulker = false;
                    this.pearlFailRetries = 0;
                    this.lastBaritoneGoal = null;
                    this.rotationSet = false;
                    this.rotationStabilizationTimer = 0;
                    this.safeRetreatPos = null;
                    Rotations.rotate(this.mc.player.getYaw(), this.mc.player.getPitch());
                    this.info("Continuing to %s process", new Object[]{this.isNearInputArea() ? "input" : "output"});
                    this.resumeAfterPearlReset();
                } else {
                    this.warning("Pearl was loaded! Teleportation detected", new Object[0]);
                    if (!this.restoreOffhandItem()) {
                        return;
                    }

                    this.pearlFailRetries++;
                    if (this.pearlFailRetries < (Integer)this.maxRetries.get()) {
                        this.warning("Pearl throw failed, retrying (attempt %s/%s)", new Object[]{this.pearlFailRetries, this.maxRetries.get()});
                        this.hasThrownPearl = false;
                        this.hasPlacedShulker = false;
                        this.rotationSet = false;
                        this.rotationStabilizationTimer = 0;
                        this.currentState = StashMover.ProcessState.RESET_PEARL_PICKUP;
                    } else {
                        this.error("Pearl throw failed after %s attempts! Stopping.", new Object[]{this.maxRetries.get()});
                        this.toggle();
                    }
                }
            }
        }
    }

    private boolean restoreOffhandItem() {
        if (!this.settledForInventoryClick()) {
            return false;
        } else {
            if (this.offhandRestoreStep == 0) {
                ItemStack offhandItem = this.mc.player.getOffHandStack();
                if (!offhandItem.isEmpty() && this.isShulkerBox(offhandItem.getItem())) {
                    if (!this.swapPlayerSlots(45, 36)) {
                        return false;
                    }

                    this.offhandRestoreStep = 1;
                    this.info("Moved shulker back to hotbar slot 0", new Object[0]);
                    this.stateTimer = BepSettings.containerClickDelay();
                    return false;
                }

                this.offhandRestoreStep = 1;
            }

            if (!this.offhandBackup.isEmpty() && !ItemStack.areEqual(this.mc.player.getOffHandStack(), this.offhandBackup)) {
                for (int i = 0; i < 36; i++) {
                    if (ItemStack.areEqual(this.mc.player.getInventory().getStack(i), this.offhandBackup)) {
                        if (!this.swapPlayerSlots(i < 9 ? i + 36 : i, 45)) {
                            return false;
                        }

                        this.info("Restored original offhand item", new Object[0]);
                        this.offhandBackup = ItemStack.EMPTY;
                        this.stateTimer = BepSettings.containerClickDelay();
                        return false;
                    }
                }
            }

            this.offhandBackup = ItemStack.EMPTY;
            return true;
        }
    }

    private void handleOutputProcess() {
        this.enderChestFull = false;
        if (this.goBackMethod.get() == StashMover.TransportMethod.PEARL || !this.stageCargoForDeposit()) {
            if (this.hasItemsToTransfer()) {
                if (this.currentContainer == null) {
                    this.findNextOutputContainer();
                } else {
                    this.moveToContainer(this.currentContainer);
                }
            } else {
                if (this.useEnderChest()) {
                    if (!this.enderChestEmptied) {
                        this.info("Inventory empty, checking enderchest for items...", new Object[0]);
                        this.enderChestPos = this.findNearbyEnderChest();
                        if (this.enderChestPos != null) {
                            this.ecOpenFailures = 0;
                            this.ecRepathAttempts = 0;
                            this.ecApproachTicks = 0;
                            this.alignTicks = 0;
                            this.pathGraceTicks = 0;
                            this.openWaitTicks = 0;
                            this.currentState = StashMover.ProcessState.OPENING_ENDERCHEST;
                            this.stateTimer = 5;
                            return;
                        }

                        FindItemResult enderChest = this.hotbarEnderChest();
                        if (enderChest.found()) {
                            BlockPos placePos = this.findSuitablePlacePos();
                            if (placePos != null) {
                                this.info("Placing enderchest to check for items", new Object[0]);
                                this.prepareEnderChestPlacement(placePos);
                                return;
                            }
                        }

                        if (this.enderChestHasItems || this.killBasedForward()) {
                            this.error(
                                "Output area has no reachable ender chest to dump into. Stopping so the ender-chest cargo isn't carried back \u2014 place an ender chest at the output area.",
                                new Object[0]
                            );
                            this.toggle();
                            return;
                        }

                        this.warning("No enderchest available, skipping enderchest check", new Object[0]);
                        this.enderChestEmptied = true;
                    } else {
                        this.info("All items deposited and enderchest verified empty, going back to input", new Object[0]);
                        this.enderChestEmptied = false;
                        this.startReverseTransport();
                    }
                } else {
                    this.info("All items deposited, going back to input", new Object[0]);
                    this.startReverseTransport();
                }
            }
        }
    }

    private void findNextOutputContainer() {
        this.currentContainer = this.nearestUsableOutput();
        if (this.currentContainer == null) {
            if (outputContainers.stream().anyMatch(cx -> !cx.isFull)) {
                if (this.outputSkipResets >= 3) {
                    this.error("Could not open the remaining output containers! Stopping so the cargo isn't lost.", new Object[0]);
                    this.toggle();
                    return;
                }

                this.outputSkipResets++;
                this.warning("Ran out of usable output containers, re-scanning and retrying skipped ones (attempt %s/3)", new Object[]{this.outputSkipResets});
                this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false, true);

                for (StashMover.ContainerInfo c : outputContainers) {
                    c.skipped = false;
                }

                this.currentContainer = this.nearestUsableOutput();
                if (this.currentContainer != null) {
                    this.moveToContainer(this.currentContainer);
                    return;
                }
            }

            this.info("All output containers verified full, re-scanning to confirm...", new Object[0]);
            this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false);
            this.currentContainer = this.nearestUsableOutput();
            if (this.currentContainer == null) {
                this.error("All output containers are full! Stopping \u2014 add storage at the output area.", new Object[0]);
                this.toggle();
            } else {
                this.info("Found available container after rescan", new Object[0]);
                this.moveToContainer(this.currentContainer);
            }
        } else {
            this.info("Moving to output container", new Object[0]);
            this.moveToContainer(this.currentContainer);
        }
    }

    private StashMover.ContainerInfo nearestUsableOutput() {
        return outputContainers.stream()
            .filter(c -> !c.isFull && !c.skipped)
            .min(Comparator.comparingDouble(c -> this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(c.pos))))
            .orElse(null);
    }

    private void handleOutputTransferringItems() {
        if (!(this.mc.currentScreen instanceof GenericContainerScreen)) {
            if (this.currentContainer != null && !this.currentContainer.isFull) {
                boolean hasItems = false;

                for (int i = 0; i < 36; i++) {
                    if (!this.mc.player.getInventory().getStack(i).isEmpty()) {
                        hasItems = true;
                        break;
                    }
                }

                if (hasItems) {
                    this.warning("Container window closed unexpectedly! Reopening...", new Object[0]);
                    this.currentState = StashMover.ProcessState.OPENING_CONTAINER;
                    this.stateTimer = 5;
                    this.containerOpenFailures++;
                    if (this.containerOpenFailures > 3) {
                        this.warning("Failed to reopen container multiple times, skipping it this visit", new Object[0]);
                        this.currentContainer.skipped = true;
                        this.currentContainer = null;
                        this.containerOpenFailures = 0;
                        this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
                    }

                    return;
                }
            }

            this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
        } else {
            if (this.currentContainer != null) {
                this.lookAtBlockReal(this.getInteractBlock(this.currentContainer));
            }

            if (!(this.mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler && handler == this.openedMenu)) {
                this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
            } else if (this.readyForContainerAction()) {
                boolean containerHasSpace = false;

                for (int ix = 0; ix < this.currentContainer.totalSlots; ix++) {
                    if (handler.getSlot(ix).getStack().isEmpty()) {
                        containerHasSpace = true;
                        break;
                    }
                }

                if (!containerHasSpace) {
                    this.currentContainer.isFull = true;
                    this.info("Container is now full", new Object[0]);
                    this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                } else {
                    boolean hasItems = false;

                    for (int ixx = 0; ixx < 36; ixx++) {
                        if (!this.mc.player.getInventory().getStack(ixx).isEmpty()) {
                            hasItems = true;
                            break;
                        }
                    }

                    if (!hasItems) {
                        this.info("No items left to transfer", new Object[0]);
                        this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                    } else {
                        int playerInventoryStart = this.currentContainer.totalSlots;
                        int moved = 0;
                        boolean containerFilled = false;

                        for (int ixxx = playerInventoryStart; ixxx < playerInventoryStart + 36 && moved < BepSettings.containerTransferSpeed(); ixxx++) {
                            Slot slot = handler.getSlot(ixxx);
                            if (this.isCargo(slot.getStack())) {
                                if (!this.containerHasFreeSlot(handler, this.currentContainer.totalSlots)) {
                                    containerFilled = true;
                                    break;
                                }

                                if (!this.quickMove(handler, slot, moved > 0)) {
                                    return;
                                }

                                this.itemsTransferred++;
                                moved++;
                            }
                        }

                        if (containerFilled) {
                            this.currentContainer.isFull = true;
                            this.info("Container is now full", new Object[0]);
                            this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                        } else if (moved <= 0) {
                            boolean inventoryEmpty = !this.hasItemsToTransfer();
                            if (inventoryEmpty) {
                                if (this.enderChestHasItems && this.useEnderChest()) {
                                    this.info("Inventory empty but enderchest has items, retrieving from enderchest", new Object[0]);
                                    this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                                } else {
                                    this.info("Inventory and enderchest empty", new Object[0]);
                                    this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                                }
                            } else {
                                this.currentContainer.isFull = true;
                                this.info("Container is now full", new Object[0]);
                                this.currentState = StashMover.ProcessState.CLOSING_CONTAINER;
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean hasItemsInEnderChest() {
        return this.enderChestHasItems && !this.enderChestEmptied;
    }

    private boolean killBasedForward() {
        StashMover.TransportMethod m = (StashMover.TransportMethod)this.forwardMethod.get();
        return m == StashMover.TransportMethod.KILL || m == StashMover.TransportMethod.KILL_POSITION;
    }

    private boolean useEnderChest() {
        return (Boolean)this.fillEnderChest.get() || this.killBasedForward();
    }

    private int ecBufferTarget() {
        return this.ecFreeSlots >= 0 ? this.ecFreeSlots : 27;
    }

    private boolean isDroppableNonShulker(ItemStack s) {
        return !s.isEmpty() && !this.isShulkerBox(s.getItem()) && !this.ownItems.contains(s.getItem());
    }

    private boolean isCargo(ItemStack s) {
        return !s.isEmpty() && (!(Boolean)this.onlyShulkers.get() || this.isShulkerBox(s.getItem()));
    }

    private int inventoryCargoCount() {
        int n = 0;

        for (int i = 0; i < 36; i++) {
            ItemStack s = this.mc.player.getInventory().getStack(i);
            if (!s.isEmpty() && (!(Boolean)this.onlyShulkers.get() || this.isShulkerBox(s.getItem()))) {
                n++;
            }
        }

        if (this.isCargo(this.mc.player.getOffHandStack())) {
            n++;
        }

        if (this.isCargo(this.mc.player.currentScreenHandler.getCursorStack())) {
            n++;
        }

        return n;
    }

    private boolean stageCargoForDeposit() {
        ItemStack cursor = this.mc.player.currentScreenHandler.getCursorStack();
        boolean cursorCargo = this.isCargo(cursor);
        boolean offhandCargo = this.isCargo(this.mc.player.getOffHandStack());
        if (!cursorCargo && !offhandCargo) {
            return false;
        } else if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler && (cursor.isEmpty() || cursorCargo)) {
            int emptySlot = -1;

            for (int i = 0; i < 36; i++) {
                if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                    emptySlot = i < 9 ? i + 36 : i;
                    break;
                }
            }

            if (emptySlot == -1) {
                if (cursor.isEmpty() && this.hasItemsToTransfer()) {
                    return false;
                } else {
                    this.stopForCargo("No inventory space to stage offhand/cursor cargo for deposit. Free a slot before restarting.");
                    return true;
                }
            } else if (!this.settledForInventoryClick()) {
                return true;
            } else {
                ItemStack cargo = (cursorCargo ? cursor : this.mc.player.getOffHandStack()).copy();
                if (cursorCargo) {
                    if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                        return true;
                    }

                    this.mc.interactionManager.clickSlot(this.mc.player.playerScreenHandler.syncId, emptySlot, 0, SlotActionType.PICKUP, this.mc.player);
                } else if (!this.swapPlayerSlots(45, emptySlot)) {
                    return true;
                }

                if (this.mc.player.playerScreenHandler.getCursorStack().isEmpty()
                    && ItemStack.areEqual(cargo, this.mc.player.playerScreenHandler.getSlot(emptySlot).getStack())
                    && (cursorCargo || !this.isCargo(this.mc.player.getOffHandStack()))) {
                    this.stateTimer = BepSettings.containerClickDelay();
                    return true;
                } else {
                    this.stopForCargo("Cargo staging changed unexpectedly. Check the offhand, cursor and inventory before restarting.");
                    return true;
                }
            }
        } else {
            this.stopForCargo("Cargo remains in the offhand or on the cursor. Close the menu and move it into the main inventory before restarting.");
            return true;
        }
    }

    private boolean cargoSafeForDeath() {
        int cargo = this.inventoryCargoCount();
        if (cargo == 0) {
            return true;
        } else {
            this.stopForCargo(
                Lang.f("Death transport stopped: %s cargo stack(s) remain in the inventory, offhand or cursor. Deposit them before restarting.", cargo)
            );
            return false;
        }
    }

    private void stopForCargo(String reason) {
        BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
        this.stopAllMovement();
        this.error(reason, new Object[0]);
        this.toggle();
    }

    private StashMover.ContainerInfo nearestInputWithItems() {
        return inputContainers.stream()
            .filter(c -> !c.isEmpty && !c.skipped)
            .min(Comparator.comparingDouble(c -> this.mc.player.getEntityPos().distanceTo(Vec3d.ofCenter(c.pos))))
            .orElse(null);
    }

    private boolean enderChestAvailable() {
        return this.findNearbyEnderChest() != null || this.hotbarEnderChest().found();
    }

    private void resumeInputPickup() {
        if (this.killBasedForward()) {
            this.ecFreeSlots = -1;
            this.killFerryDecideInput();
        } else {
            this.findNextInputContainer();
        }
    }

    private void killFerryDecideInput() {
        this.currentContainer = null;
        if (!this.stageCargoForDeposit()) {
            int cargo = this.inventoryCargoCount();
            if (this.enderChestFull) {
                if (cargo == 0) {
                    this.startForwardTransport();
                } else {
                    this.error(
                        "Ender-chest ferry: the ender chest is full but %s stack(s) remain in the inventory. Stopping to avoid losing them on death \u2014 drain the ender chest or add capacity.",
                        new Object[]{cargo}
                    );
                    this.toggle();
                }
            } else if (this.ecFreeSlots < 0) {
                this.fillEnderChestOrFail();
            } else if (cargo >= this.ecBufferTarget()) {
                this.fillEnderChestOrFail();
            } else {
                StashMover.ContainerInfo next = this.nearestInputWithItems();
                if (next != null) {
                    this.moveToContainer(next);
                } else if (cargo > 0) {
                    this.fillEnderChestOrFail();
                } else if (this.enderChestHasItems) {
                    this.startForwardTransport();
                } else {
                    this.info("Ender-chest ferry: no items at input, rescanning...", new Object[0]);
                    this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true);
                    next = this.nearestInputWithItems();
                    if (next != null) {
                        this.moveToContainer(next);
                    } else {
                        this.currentState = StashMover.ProcessState.IDLE;
                        this.stateTimer = 100;
                    }
                }
            }
        }
    }

    private void fillEnderChestOrFail() {
        if (!this.enderChestAvailable()) {
            this.error("Ender-chest ferry: no ender chest found at the input area. Place one (or keep one in your hotbar) and retry.", new Object[0]);
            this.currentState = StashMover.ProcessState.IDLE;
            this.stateTimer = 100;
        } else {
            this.findOrPlaceEnderChest();
        }
    }

    private void startForwardTransport() {
        this.currentContainer = null;
        this.isGoingToInput = false;
        StashMover.TransportMethod method = (StashMover.TransportMethod)this.forwardMethod.get();
        switch (method) {
            case PEARL:
                this.waitingForPearl = false;
                this.currentState = StashMover.ProcessState.LOADING_PEARL;
                break;
            case KILL:
                this.waitingForRespawn = false;
                this.killRetryCount = 0;
                this.currentState = StashMover.ProcessState.KILL_COMMAND;
                break;
            case KILL_POSITION:
                this.killPositionRetries = 0;
                this.lastBaritoneGoal = null;
                this.currentState = StashMover.ProcessState.KILL_POSITION_APPROACH;
        }
    }

    private void startReverseTransport() {
        this.currentContainer = null;
        this.isGoingToInput = true;
        StashMover.TransportMethod method = (StashMover.TransportMethod)this.goBackMethod.get();
        switch (method) {
            case PEARL:
                this.waitingForPearl = false;
                this.currentState = StashMover.ProcessState.GOING_BACK;
                break;
            case KILL:
                this.waitingForRespawn = false;
                this.killRetryCount = 0;
                this.currentState = StashMover.ProcessState.KILL_COMMAND;
                break;
            case KILL_POSITION:
                this.killPositionRetries = 0;
                this.lastBaritoneGoal = null;
                this.currentState = StashMover.ProcessState.KILL_POSITION_APPROACH;
        }
    }

    private void onTransportArrived() {
        this.stopAllMovement();
        this.currentContainer = null;
        if (this.isGoingToInput) {
            this.info("Arrived at input area, resuming pickup", new Object[0]);
            this.enderChestEmptied = false;
            this.detectContainersInArea(inputAreaPos1, inputAreaPos2, true, true);
            this.currentState = StashMover.ProcessState.INPUT_PROCESS;
            this.resumeInputPickup();
        } else {
            this.info("Arrived at output area, resuming deposit", new Object[0]);
            this.detectContainersInArea(outputAreaPos1, outputAreaPos2, false, true);
            this.currentState = StashMover.ProcessState.OUTPUT_PROCESS;
            this.stateTimer = 10;
        }
    }

    private void handleGoingBack() {
        if (!this.waitingForPearl) {
            this.sendGoBackPearlCommand();
            this.waitingForPearl = true;
            this.lastPearlMessageTime = System.currentTimeMillis();
            this.pearlRetryCount = 0;
            this.initialPlayerPos = this.mc.player.getEntityPos();
        }

        Vec3d currentPos = this.mc.player.getEntityPos();
        double distance = currentPos.distanceTo(this.initialPlayerPos);
        if (distance > 100.0) {
            if (this.isNearInputArea()) {
                if (++this.arrivalSettleTicks < 20) {
                    return;
                }

                this.arrivalSettleTicks = 0;
                this.info("Successfully returned to input area via pearl!", new Object[0]);
                this.waitingForPearl = false;
                this.currentState = StashMover.ProcessState.RESET_PEARL_PICKUP;
                this.hasThrownPearl = false;
                this.hasPlacedShulker = false;
                this.isGoingToInput = true;
            } else if (!this.isNearOutputArea()) {
                this.warning("Teleported but not to input area, retrying...", new Object[0]);
                this.waitingForPearl = false;
            }
        } else if (System.currentTimeMillis() - this.lastPearlMessageTime > (Integer)this.pearlTimeout.get() * 1000) {
            if (this.pearlRetryCount < (Integer)this.maxRetries.get()) {
                this.pearlRetryCount++;
                this.info("Go back pearl timeout, retrying (attempt %s/%s)", new Object[]{this.pearlRetryCount, this.maxRetries.get()});
                this.sendGoBackPearlCommand();
                this.lastPearlMessageTime = System.currentTimeMillis();
            } else {
                this.error("Go back pearl loading failed after %s retries! Stopping.", new Object[]{this.maxRetries.get()});
                this.waitingForPearl = false;
                this.toggle();
            }
        }
    }

    private void sendKillCommand() {
        boolean random = this.isGoingToInput ? (Boolean)this.goBackKillRandom.get() : (Boolean)this.forwardKillRandom.get();
        String base = (this.isGoingToInput ? (String)this.goBackKillCommand.get() : (String)this.forwardKillCommand.get()).trim();
        if (base.isEmpty()) {
            base = "/kill";
        }

        String command = random ? base + " " + this.generateRandomString(6) : base;
        ChatUtils.sendPlayerMsg(command);
        this.info("Sent kill command: %s", new Object[]{command});
    }

    private void handleKillCommand() {
        boolean toInput = this.isGoingToInput;
        if (!this.waitingForRespawn) {
            if (!this.cargoSafeForDeath()) {
                return;
            }

            this.sendKillCommand();
            this.waitingForRespawn = true;
            this.lastKillTime = System.currentTimeMillis();
            this.initialPlayerPos = this.mc.player.getEntityPos();
        }

        if (this.mc.player.isDead() || this.mc.player.getHealth() <= 0.0F) {
            this.mc.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(Mode.PERFORM_RESPAWN));
        }

        boolean arrived = toInput ? this.isNearInputArea() : this.isNearOutputArea();
        double distance = this.mc.player.getEntityPos().distanceTo(this.initialPlayerPos);
        if ((distance > 100.0 || this.mc.player.getHealth() > 0.0F) && System.currentTimeMillis() - this.lastKillTime > 1000L) {
            if (arrived) {
                if (++this.arrivalSettleTicks < 20) {
                    return;
                }

                this.arrivalSettleTicks = 0;
                this.waitingForRespawn = false;
                this.killRetryCount = 0;
                this.onTransportArrived();
            } else if (System.currentTimeMillis() - this.lastKillTime > 5000L) {
                if (this.killRetryCount < (Integer)this.maxRetries.get()) {
                    this.killRetryCount++;
                    this.waitingForRespawn = false;
                    this.warning("Kill respawn not at target, retrying (%s/%s)", new Object[]{this.killRetryCount, this.maxRetries.get()});
                } else {
                    this.error("Kill transport failed after %s retries! Stopping.", new Object[]{this.maxRetries.get()});
                    this.waitingForRespawn = false;
                    this.toggle();
                }
            }
        }
    }

    private BlockPos currentDeathPos() {
        return this.isGoingToInput ? (BlockPos)this.goBackDeathPos.get() : (BlockPos)this.forwardDeathPos.get();
    }

    private void handleKillPositionApproach() {
        BlockPos deathPos = this.currentDeathPos();
        if (deathPos.getX() == 0 && deathPos.getY() == 64 && deathPos.getZ() == 0) {
            this.error("Walk-to-death position is not configured for this direction!", new Object[0]);
            this.currentState = StashMover.ProcessState.IDLE;
            this.stateTimer = 60;
        } else {
            Vec3d playerPos = this.mc.player.getEntityPos();
            double dx = deathPos.getX() + 0.5 - playerPos.x;
            double dz = deathPos.getZ() + 0.5 - playerPos.z;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (horizontal <= 1.8) {
                BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
                this.initialPlayerPos = playerPos;
                this.lastKillTime = System.currentTimeMillis();
                this.currentState = StashMover.ProcessState.KILL_POSITION_WALK;
                this.info("At death block, walking in to die", new Object[0]);
            } else {
                if (!BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing()
                    && (this.lastBaritoneGoal == null || !this.lastBaritoneGoal.equals(deathPos))) {
                    this.lastBaritoneGoal = deathPos;
                    GoalNear goal = new GoalNear(deathPos, 1);
                    BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(goal);
                    this.info("Pathing to death block", new Object[0]);
                }

                this.stateTimer = (Integer)this.moveDelay.get();
            }
        }
    }

    private void handleKillPositionWalk() {
        if (!this.mc.player.isDead() && !(this.mc.player.getHealth() <= 0.0F)) {
            BlockPos deathPos = this.currentDeathPos();
            Vec3d center = Vec3d.ofCenter(deathPos);
            double yaw = Rotations.getYaw(center);
            this.mc.player.setYaw((float)yaw);
            this.mc.player.setPitch(0.0F);
            this.mc.options.sneakKey.setPressed(false);
            this.mc.options.sprintKey.setPressed(false);
            this.mc.options.forwardKey.setPressed(true);
            if (System.currentTimeMillis() - this.lastKillTime > 5000L) {
                this.stopAllMovement();
                this.lastBaritoneGoal = null;
                if (this.killPositionRetries < (Integer)this.maxRetries.get()) {
                    this.killPositionRetries++;
                    this.warning("Did not die after 5s, re-approaching death block (%s/%s)", new Object[]{this.killPositionRetries, this.maxRetries.get()});
                    this.currentState = StashMover.ProcessState.KILL_POSITION_APPROACH;
                } else {
                    this.error("Walk-to-death never killed after %s attempts! Check the death position. Stopping.", new Object[]{this.maxRetries.get()});
                    this.toggle();
                }
            }
        } else {
            this.stopAllMovement();
            this.mc.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(Mode.PERFORM_RESPAWN));
            this.waitingForRespawn = true;
            this.lastKillTime = System.currentTimeMillis();
            this.currentState = StashMover.ProcessState.KILL_POSITION_WAIT;
            this.info("Died, waiting for respawn", new Object[0]);
        }
    }

    private void handleKillPositionWait() {
        if (!this.mc.player.isDead() && !(this.mc.player.getHealth() <= 0.0F)) {
            boolean arrived = this.isGoingToInput ? this.isNearInputArea() : this.isNearOutputArea();
            if (System.currentTimeMillis() - this.lastKillTime > 1000L) {
                if (arrived) {
                    if (++this.arrivalSettleTicks < 20) {
                        return;
                    }

                    this.arrivalSettleTicks = 0;
                    this.waitingForRespawn = false;
                    this.killPositionRetries = 0;
                    this.onTransportArrived();
                } else if (System.currentTimeMillis() - this.lastKillTime > 8000L) {
                    if (this.killPositionRetries < (Integer)this.maxRetries.get()) {
                        this.killPositionRetries++;
                        this.waitingForRespawn = false;
                        this.lastBaritoneGoal = null;
                        this.warning(
                            "Respawn not at target area, retrying walk-to-death (%s/%s)", new Object[]{this.killPositionRetries, this.maxRetries.get()}
                        );
                        this.currentState = StashMover.ProcessState.KILL_POSITION_APPROACH;
                    } else {
                        this.error("Walk-to-death transport failed after %s retries! Stopping.", new Object[]{this.maxRetries.get()});
                        this.waitingForRespawn = false;
                        this.toggle();
                    }
                }
            }
        } else {
            this.mc.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(Mode.PERFORM_RESPAWN));
        }
    }

    private void sendGoBackPearlCommand() {
        String randomSuffix = this.generateRandomString(8);
        String command = String.format("/msg %s %s %s", this.goBackPlayerName.get(), this.goBackCommand.get(), randomSuffix);
        ChatUtils.sendPlayerMsg(command);
        this.info("Sent go back command: %s", new Object[]{command});
    }

    private boolean hasValidAreas() {
        return inputAreaPos1 != null && inputAreaPos2 != null && outputAreaPos1 != null && outputAreaPos2 != null;
    }

    private boolean isNearInputArea() {
        return this.isNearArea(inputAreaPos1, inputAreaPos2);
    }

    private boolean isNearOutputArea() {
        return this.isNearArea(outputAreaPos1, outputAreaPos2);
    }

    private boolean isNearArea(BlockPos a, BlockPos b) {
        if (a != null && b != null) {
            int h = (Integer)this.areaRange.get();
            int v = (Integer)this.areaRangeVertical.get();
            BlockPos playerPos = this.mc.player.getBlockPos();
            return playerPos.getX() >= a.getX() - h
                && playerPos.getX() <= b.getX() + h
                && playerPos.getY() >= a.getY() - v
                && playerPos.getY() <= b.getY() + v
                && playerPos.getZ() >= a.getZ() - h
                && playerPos.getZ() <= b.getZ() + h;
        } else {
            return false;
        }
    }

    private boolean isServerLagging() {
        return TickRate.INSTANCE.getTimeSinceLastTick() > 2.0F;
    }

    private boolean isInventoryFull() {
        if ((Boolean)this.onlyShulkers.get()) {
            int shulkerCount = 0;

            for (int i = 0; i < 36; i++) {
                ItemStack stack = this.mc.player.getInventory().getStack(i);
                if (!stack.isEmpty() && !this.isDroppableNonShulker(stack)) {
                    shulkerCount++;
                }
            }

            return shulkerCount >= 36;
        } else {
            for (int ix = 0; ix < 36; ix++) {
                ItemStack stack = this.mc.player.getInventory().getStack(ix);
                if (stack.isEmpty()) {
                    return false;
                }
            }

            return true;
        }
    }

    private boolean isEnderChestFull() {
        return this.enderChestFull;
    }

    private boolean hasItemsToTransfer() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = this.mc.player.getInventory().getStack(i);
            if (!stack.isEmpty() && (!(Boolean)this.onlyShulkers.get() || this.isShulkerBox(stack.getItem()))) {
                return true;
            }
        }

        return false;
    }

    private boolean isShulkerBox(Item item) {
        return item == Items.SHULKER_BOX
            || item == Items.WHITE_SHULKER_BOX
            || item == Items.ORANGE_SHULKER_BOX
            || item == Items.MAGENTA_SHULKER_BOX
            || item == Items.LIGHT_BLUE_SHULKER_BOX
            || item == Items.YELLOW_SHULKER_BOX
            || item == Items.LIME_SHULKER_BOX
            || item == Items.PINK_SHULKER_BOX
            || item == Items.GRAY_SHULKER_BOX
            || item == Items.LIGHT_GRAY_SHULKER_BOX
            || item == Items.CYAN_SHULKER_BOX
            || item == Items.PURPLE_SHULKER_BOX
            || item == Items.BLUE_SHULKER_BOX
            || item == Items.BROWN_SHULKER_BOX
            || item == Items.GREEN_SHULKER_BOX
            || item == Items.RED_SHULKER_BOX
            || item == Items.BLACK_SHULKER_BOX;
    }

    private BlockPos findNearbyEnderChest() {
        int searchRadius = 32;
        BlockPos playerPos = this.mc.player.getBlockPos();
        BlockPos closestEnderChest = null;
        double closestDistance = Double.MAX_VALUE;

        for (int x = -searchRadius; x <= searchRadius; x++) {
            for (int y = -5; y <= 5; y++) {
                for (int z = -searchRadius; z <= searchRadius; z++) {
                    BlockPos pos = playerPos.add(x, y, z);
                    double dist = playerPos.getSquaredDistance(pos);
                    if (!(dist > searchRadius * searchRadius)
                        && this.mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
                        Block block = this.mc.world.getBlockState(pos).getBlock();
                        if (block instanceof EnderChestBlock && dist < closestDistance) {
                            closestDistance = dist;
                            closestEnderChest = pos;
                        }
                    }
                }
            }
        }

        if (closestEnderChest != null) {
            this.info("Found enderchest nearby", new Object[0]);
        }

        return closestEnderChest;
    }

    private BlockPos findSuitablePlacePos() {
        BlockPos playerPos = this.mc.player.getBlockPos();

        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos pos = playerPos.add(x, 0, z);
                if (this.enderChestPlacementHit(pos) != null) {
                    return pos;
                }
            }
        }

        return null;
    }

    private FindItemResult hotbarEnderChest() {
        return this.mc.player.getMainHandStack().isOf(Items.ENDER_CHEST)
            ? new FindItemResult(((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot(), this.mc.player.getMainHandStack().getCount())
            : InvUtils.find(stack -> stack.isOf(Items.ENDER_CHEST), 0, 8);
    }

    private void prepareEnderChestPlacement(BlockPos pos) {
        this.clearEnderChestPlacement();
        this.enderChestPlacePos = pos.toImmutable();
        this.enderChestPlacePlayer = this.mc.player;
        this.enderChestPlaceLevel = this.mc.world;
        this.ecOpenFailures = 0;
        this.ecRepathAttempts = 0;
        this.ecApproachTicks = 0;
        this.alignTicks = 0;
        this.pathGraceTicks = 0;
        this.openWaitTicks = 0;
        this.cancelBaritone();
        this.stopAllMovement();
        this.currentState = StashMover.ProcessState.PLACING_ENDERCHEST;
        this.stateTimer = 0;
    }

    private BlockHitResult enderChestPlacementHit(BlockPos pos) {
        if (pos != null
            && this.mc.world.getBlockState(pos).isAir()
            && this.mc.world.getBlockState(pos.down()).isSolidBlock(this.mc.world, pos.down())
            && this.mc.world.isSpaceEmpty(new Box(pos))) {
            BlockHitResult hit = PlacementUtils.getSupportHit(pos, this.mc.player.getBlockInteractionRange());
            if (hit == null) {
                return null;
            } else {
                Vec3d eye = this.mc.player.getEyePos();
                Vec3d end = hit.getPos().add(hit.getPos().subtract(eye).normalize().multiply(0.001));
                BlockHitResult visible = this.mc
                    .world
                    .raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
                return StashMoverPlacementCheck.sameFace(hit, visible) ? visible : null;
            }
        } else {
            return null;
        }
    }

    private void handlePlacingEnderChest() {
        if (this.mc.player == this.enderChestPlacePlayer && this.mc.world == this.enderChestPlaceLevel && !this.mc.player.isDead()) {
            if (++this.ecApproachTicks > BepSettings.navTimeout()) {
                this.failEnderChest("could not settle and aim at an ender-chest support");
            } else if (!this.settledForInventoryClick()) {
                this.alignTicks = 0;
            } else {
                BlockHitResult hit = this.enderChestPlacementHit(this.enderChestPlacePos);
                if (hit == null) {
                    this.enderChestPlacePos = this.findSuitablePlacePos();
                    this.alignTicks = 0;
                    if (this.enderChestPlacePos == null) {
                        this.failEnderChest("no visible, reachable support remains for the ender chest");
                    }
                } else if (!this.lookAtReal(hit.getPos())) {
                    this.alignTicks = 0;
                } else if (this.alignTicks++ >= 1 && GrimUtils.sentAimHitsBlock(hit.getBlockPos())) {
                    RotationUtils rotations = RotationUtils.getInstance();
                    Vec3d eye = this.mc.player.getEyePos();
                    Vec3d end = eye.add(
                        RotationUtils.getRotationVector(rotations.getServerPitch(), rotations.getServerYaw()).multiply(this.mc.player.getBlockInteractionRange())
                    );
                    BlockHitResult sentHit = this.mc
                        .world
                        .raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.NONE, this.mc.player));
                    if (!StashMoverPlacementCheck.sameFace(hit, sentHit)) {
                        this.alignTicks = 0;
                    } else {
                        FindItemResult chest = this.hotbarEnderChest();
                        if (!chest.found()) {
                            this.failEnderChest("the ender chest is no longer in the hotbar");
                        } else if (SwapManager.getInstance().hold(this, chest.slot(), 35, false, 2)) {
                            if (!this.mc.player.isUsingItem() && this.mc.player.getMainHandStack().isOf(Items.ENDER_CHEST)) {
                                ActionResult result = this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, sentHit);
                                if (!result.isAccepted()) {
                                    this.failEnderChest("the ender-chest placement was refused");
                                } else {
                                    if (result instanceof Success success && success.swingSource() == SwingSource.CLIENT) {
                                        this.mc.player.swingHand(Hand.MAIN_HAND);
                                    }

                                    this.enderChestPos = this.enderChestPlacePos;
                                    this.clearEnderChestPlacement();
                                    this.ecApproachTicks = 0;
                                    this.alignTicks = 0;
                                    this.currentState = StashMover.ProcessState.OPENING_ENDERCHEST;
                                    this.stateTimer = (Integer)this.openDelay.get();
                                }
                            }
                        }
                    }
                }
            }
        } else {
            this.error("Ender-chest placement interrupted by a world change or death. Stopping.", new Object[0]);
            this.toggle();
        }
    }

    private void clearEnderChestPlacement() {
        this.enderChestPlacePos = null;
        this.enderChestPlacePlayer = null;
        this.enderChestPlaceLevel = null;
        SwapManager.getInstance().releaseNow(this);
    }

    private String generateRandomString(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder result = new StringBuilder();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (int i = 0; i < length; i++) {
            result.append(chars.charAt(random.nextInt(chars.length())));
        }

        return result.toString();
    }

    private void handleIdleState() {
        if (this.stateTimer <= 0) {
            if (this.hasValidAreas()) {
                this.info("Rechecking location...", new Object[0]);
                this.currentState = StashMover.ProcessState.CHECKING_LOCATION;
            } else {
                this.stateTimer = 100;
            }
        }
    }

    public StashMover.SelectionMode getSelectionMode() {
        return selectionMode;
    }

    public BlockPos getSelectionPos1() {
        return selectionPos1;
    }

    public boolean isSelecting() {
        return selectionMode != StashMover.SelectionMode.NONE;
    }

    public StashMover.ProcessState getCurrentState() {
        return this.currentState;
    }

    public int getItemsTransferred() {
        return this.itemsTransferred;
    }

    public int getContainersProcessed() {
        return this.containersProcessed;
    }

    public boolean hasInputArea() {
        return inputAreaPos1 != null && inputAreaPos2 != null;
    }

    public boolean hasOutputArea() {
        return outputAreaPos1 != null && outputAreaPos2 != null;
    }

    public int getInputContainerCount() {
        return inputContainers.size();
    }

    public int getOutputContainerCount() {
        return outputContainers.size();
    }

    public void clearAreas() {
        inputAreaPos1 = null;
        inputAreaPos2 = null;
        outputAreaPos1 = null;
        outputAreaPos2 = null;
        inputContainers.clear();
        outputContainers.clear();
        selectionMode = StashMover.SelectionMode.NONE;
        this.info("All areas cleared", new Object[0]);
    }

    public void renderAreas(Render3DEvent event) {
        if (inputAreaPos1 != null && inputAreaPos2 != null) {
            Box inputBox = new Box(
                inputAreaPos1.getX(),
                inputAreaPos1.getY(),
                inputAreaPos1.getZ(),
                inputAreaPos2.getX() + 1,
                inputAreaPos2.getY() + 1,
                inputAreaPos2.getZ() + 1
            );
            event.renderer.box(inputBox, (Color)this.inputAreaColor.get(), (Color)this.inputAreaColor.get(), ShapeMode.Lines, 0);
        }

        if (outputAreaPos1 != null && outputAreaPos2 != null) {
            Box outputBox = new Box(
                outputAreaPos1.getX(),
                outputAreaPos1.getY(),
                outputAreaPos1.getZ(),
                outputAreaPos2.getX() + 1,
                outputAreaPos2.getY() + 1,
                outputAreaPos2.getZ() + 1
            );
            event.renderer.box(outputBox, (Color)this.outputAreaColor.get(), (Color)this.outputAreaColor.get(), ShapeMode.Lines, 0);
        }
    }

    private boolean ensureOffhandHasItem() {
        if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()) {
            ItemStack offhandStack = this.mc.player.getOffHandStack();
            ItemStack slot0 = this.mc.player.getInventory().getStack(0);
            if (!slot0.isEmpty() && slot0.getItem() != Items.ENDER_PEARL) {
                if (offhandStack.isEmpty()) {
                    if (this.swapPlayerSlots(36, 45)) {
                        this.info("Moved %s from slot 0 to offhand", new Object[]{slot0.getItem().getName().getString()});
                    }

                    return true;
                } else {
                    for (int i = 9; i < 36; i++) {
                        if (this.mc.player.getInventory().getStack(i).isEmpty()) {
                            if (this.swapPlayerSlots(36, i)) {
                                this.info("Moved slot 0 to inventory to free space for pearl", new Object[0]);
                            }

                            return true;
                        }
                    }

                    return false;
                }
            } else {
                if (offhandStack.isEmpty()) {
                    for (int ix = 1; ix < 9; ix++) {
                        ItemStack stack = this.mc.player.getInventory().getStack(ix);
                        if (!stack.isEmpty() && stack.getItem() != Items.ENDER_PEARL) {
                            if (this.swapPlayerSlots(36 + ix, 45)) {
                                this.info("Moved %s to offhand", new Object[]{stack.getItem().getName().getString()});
                            }

                            return true;
                        }
                    }

                    for (int ixx = 9; ixx < 36; ixx++) {
                        ItemStack stack = this.mc.player.getInventory().getStack(ixx);
                        if (!stack.isEmpty() && stack.getItem() != Items.ENDER_PEARL && !this.isShulkerBox(stack.getItem())) {
                            if (this.swapPlayerSlots(ixx, 45)) {
                                this.info("Moved item from inventory to offhand", new Object[0]);
                            }

                            return true;
                        }
                    }
                }

                return false;
            }
        } else {
            return true;
        }
    }

    private boolean swapPlayerSlots(int pickupSlotId, int placeSlotId) {
        if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
            && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()
            && GrimUtils.inventoryClickClean()) {
            int clickedSlot;
            int button;
            if (placeSlotId == 45) {
                clickedSlot = pickupSlotId;
                button = 40;
            } else if (pickupSlotId == 45) {
                clickedSlot = placeSlotId;
                button = 40;
            } else {
                if (pickupSlotId < 36 || pickupSlotId > 44) {
                    return false;
                }

                clickedSlot = placeSlotId;
                button = pickupSlotId - 36;
            }

            if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                return false;
            } else {
                this.mc.interactionManager.clickSlot(this.mc.player.playerScreenHandler.syncId, clickedSlot, button, SlotActionType.SWAP, this.mc.player);
                return true;
            }
        } else {
            return false;
        }
    }

    private final class ContainerCloser {
        private ClientPlayerEntity player;
        private ClientWorld level;
        private ScreenHandler menu;

        private ContainerCloser() {
        }

        void request() {
            this.clear();
            if (StashMover.this.mc.player != null
                && StashMover.this.mc.world != null
                && !StashMover.this.mc.player.isDead()
                && StashMover.this.mc.currentScreen instanceof GenericContainerScreen
                && StashMover.this.mc.player.currentScreenHandler != StashMover.this.mc.player.playerScreenHandler) {
                if (!StashMover.this.mc.player.currentScreenHandler.getCursorStack().isEmpty()) {
                    StashMover.this.warning("Container left open: finish moving the cursor item before closing it.", new Object[0]);
                } else {
                    this.player = StashMover.this.mc.player;
                    this.level = StashMover.this.mc.world;
                    this.menu = this.player.currentScreenHandler;
                    MeteorClient.EVENT_BUS.subscribe(this);
                }
            }
        }

        void clear() {
            if (this.menu != null) {
                MeteorClient.EVENT_BUS.unsubscribe(this);
            }

            this.player = null;
            this.level = null;
            this.menu = null;
        }

        @EventHandler
        private void onTick(Pre event) {
            if (StashMover.this.mc.player == null
                || StashMover.this.mc.world == null
                || StashMover.this.mc.getNetworkHandler() == null
                || StashMover.this.mc.player != this.player
                || StashMover.this.mc.world != this.level
                || this.player.isDead()
                || this.player.currentScreenHandler != this.menu) {
                this.clear();
            } else if (!this.menu.getCursorStack().isEmpty()) {
                StashMover.this.warning("Container left open: finish moving the cursor item before closing it.", new Object[0]);
                this.clear();
            } else {
                StashMover.this.stopAllMovement();
                this.player.setSprinting(false);
                if (GrimUtils.inventoryClickClean()) {
                    this.player.closeHandledScreen();
                    this.clear();
                }
            }
        }

        @EventHandler
        private void onGameLeft(GameLeftEvent event) {
            this.clear();
        }
    }

    private static class ContainerInfo {
        public final BlockPos pos;
        public final StashMover.ContainerType type;
        public boolean isEmpty = false;
        public boolean isFull = false;
        public boolean skipped = false;
        public int totalSlots = 27;
        public Box renderBox;

        public ContainerInfo(BlockPos pos, StashMover.ContainerType type) {
            this.pos = pos;
            this.type = type;
            this.renderBox = new Box(
                pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1
            );
            if (type == StashMover.ContainerType.BARREL) {
                this.totalSlots = 27;
            } else if (type == StashMover.ContainerType.DOUBLE_CHEST || type == StashMover.ContainerType.DOUBLE_TRAPPED_CHEST) {
                this.totalSlots = 54;
            }
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            } else if (o != null && this.getClass() == o.getClass()) {
                StashMover.ContainerInfo that = (StashMover.ContainerInfo)o;
                return this.pos.equals(that.pos);
            } else {
                return false;
            }
        }

        @Override
        public int hashCode() {
            return this.pos.hashCode();
        }
    }

    private static enum ContainerType {
        CHEST,
        DOUBLE_CHEST,
        TRAPPED_CHEST,
        DOUBLE_TRAPPED_CHEST,
        BARREL;

        private ContainerType() {
        }
    }

    public static enum ProcessState {
        IDLE,
        CHECKING_LOCATION,
        INPUT_PROCESS,
        LOADING_PEARL,
        RESET_PEARL_PICKUP,
        RESET_PEARL_PLACE_SHULKER,
        RESET_PEARL_APPROACH,
        RESET_PEARL_PREPARE,
        RESET_PEARL_THROW,
        RESET_PEARL_WAIT,
        OUTPUT_PROCESS,
        GOING_BACK,
        OPENING_CONTAINER,
        TRANSFERRING_ITEMS,
        CLOSING_CONTAINER,
        BREAKING_CONTAINER,
        MOVING_TO_CONTAINER,
        PLACING_ENDERCHEST,
        OPENING_ENDERCHEST,
        FILLING_ENDERCHEST,
        EMPTYING_ENDERCHEST,
        WAITING,
        KILL_COMMAND,
        KILL_POSITION_APPROACH,
        KILL_POSITION_WALK,
        KILL_POSITION_WAIT;

        private ProcessState() {
        }
    }

    public static enum SelectionMode {
        NONE,
        INPUT_FIRST,
        INPUT_SECOND,
        OUTPUT_FIRST,
        OUTPUT_SECOND;

        private SelectionMode() {
        }
    }

    public static enum TransportMethod {
        PEARL("Pearl Loading"),
        KILL("Kill Command"),
        KILL_POSITION("Kill (Walk to Death)");

        private final String name;

        private TransportMethod(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }
}
