package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.util.PingTracker;
import bep.hax.managers.MiningManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.FadeAnimator;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BepMine extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgAutoMine = this.settings.createGroup("Auto Mine");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<BepMine.SpeedmineMode> modeConfig = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("mode"))
                        .description("PACKET automates queued mining. DAMAGE selects a tool for the vanilla controller."))
                    .defaultValue(BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Boolean> multitaskConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("multitask"))
                            .description("Keeps mining while using items. Flags Grim's MultiActions checks on updated servers - leave off for 2b2t."))
                        .defaultValue(false))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    public final Setting<Boolean> doubleBreakConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("double-break"))
                            .description(
                                "Mine two blocks at once: a second click hands the first block to the server's own timer while the new one mines. Click the slow block first."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Boolean> clickQueueConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("click-queue"))
                            .description(
                                "Clicking more blocks while mining queues them in order instead of replacing the current block. With double-break the queue keeps two breaking at once."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Integer> queueLimitConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("queue-limit"))
                            .description("Maximum blocks the click queue holds; extra clicks are ignored."))
                        .defaultValue(10))
                    .min(1)
                    .max(200)
                    .sliderRange(1, 20)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && (Boolean)this.clickQueueConfig.get()))
                .build()
        );
    private final Setting<Boolean> queueThroughConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("queue-through"))
                            .description(
                                "Clicking a block already queued or mining queues the next free block behind it along the crosshair. One block per click."
                            ))
                        .defaultValue(false))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && (Boolean)this.clickQueueConfig.get()))
                .build()
        );
    private final Setting<Keybind> clearQueueKey = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                                .name("clear-queue-key"))
                            .description("Cancels the current mine(s) and clears the click queue when pressed."))
                        .defaultValue(Keybind.none()))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Double> rangeConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("range"))
                        .description(
                            "Range to mine blocks, measured from the eye to the closest point of the block and capped just inside the server's dig reach (interaction range + 1)."
                        ))
                    .defaultValue(6.0)
                    .min(0.1)
                    .sliderRange(0.1, 6.0)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Double> speedConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("speed"))
                        .description(
                            "Break progress at which the break packet is sent. 0.7 is the fastest legal (needs grim-bypass), 1.0 is exact vanilla timing."
                        ))
                    .defaultValue(0.7)
                    .min(0.01)
                    .max(2.0)
                    .sliderRange(0.1, 1.5)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Integer> breakDelayConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("break-delay"))
                            .description(
                                "Minimum ticks between finishing a break and starting the next block. 0 lets the mirrored Grim spacing set the pace; raise it only to go slower."
                            ))
                        .defaultValue(0))
                    .min(0)
                    .max(10)
                    .sliderRange(0, 10)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Integer> breakDelayRandomConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("break-delay-random"))
                            .description(
                                "Extra random ticks (0 to this) added to break-delay per block so queued blocks do not break at a constant rhythm. 0 = off."
                            ))
                        .defaultValue(0))
                    .min(0)
                    .max(10)
                    .sliderRange(0, 10)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<BepMine.GrimBypass> grimBypassConfig = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("grim-bypass"))
                            .description(
                                "Send a throwaway dig above the build limit so Grim's break-time prediction collapses. AUTO only spends one when needed. Each one flags AirLiquidBreak. Needed for speed below 1.0."
                            ))
                        .defaultValue(BepMine.GrimBypass.ALWAYS))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Boolean> newGrimBypass = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("new-grim-bypass"))
                        .description(
                            "Grim bypass on a real instantly-breakable block nearby (new anticheat). Off keeps the old air dig."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> newGrimDouble = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("new-grim-double"))
                        .description(
                            "New Grim double-break: the primary FINISH goes out explicitly before the next block's START, with the MiningManager lease released in between."
                        ))
                    .defaultValue(false))
                .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET)
                .build()
        );
    private final Setting<Boolean> newGrimRebreak = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("new-grim-rebreak"))
                        .description(
                            "New Grim re-break: dig START+STOP on the empty hole, then re-START the block as soon as the server puts it back."
                        ))
                    .defaultValue(false))
                .visible(() -> (Boolean)this.instantConfig.get())
                .build()
        );
    private final Setting<Boolean> rebreakFiller = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("rebreak-filler"))
                        .description(
                            "Fallback when grim-bypass is OFF: place any instantly-breakable block from your hotbar into the hole, wait for the server to confirm it, then break it at once."
                        ))
                    .defaultValue(false))
                .visible(() -> this.grimBypassConfig.get() == BepMine.GrimBypass.OFF)
                .build()
        );
    private final Setting<BepMine.SwingMode> swingConfig = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("swing"))
                            .description(
                                "Hand swing while mining. FULL: visible swing. PACKET: server-side only, no animation. NONE: no swinging (flags updated Grim's NoSwingBreak)."
                            ))
                        .defaultValue(BepMine.SwingMode.PACKET))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Boolean> instantConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("instant"))
                        .description(
                            "Re-break the last mined block when it gets replaced (city block). Instant when the anticheat allows it, otherwise waits out the real timing first."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> remineDelayConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("remine-delay"))
                            .description("Ticks to wait after the mined block reappears before re-breaking it. 0 = re-break the moment it is back."))
                        .defaultValue(0))
                    .min(0)
                    .max(20)
                    .sliderRange(0, 20)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && (Boolean)this.instantConfig.get()))
                .build()
        );
    private final Setting<Boolean> predictRebreakConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("predict-rebreak"))
                            .description(
                                "For self-placing farms (EChest Farmer): destroy the re-broken block client-side as the finish packet goes out, so it can be re-placed the same tick."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && (Boolean)this.instantConfig.get()))
                .build()
        );
    private final Setting<Keybind> instantToggleKey = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("instant-toggle-key"))
                        .description("Key to toggle the instant mining option"))
                    .defaultValue(Keybind.none()))
                .build()
        );
    private final Setting<Boolean> persistentConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("persistent"))
                            .description(
                                "Leave the break the server is already timing armed when the module turns off, so a block past the server's destroy line still pops."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Boolean> altSettleConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("alt-swap-settle"))
                            .description(
                                "SILENT_ALT: zero one tick of movement input (sneak and sprint included) so the inventory click is legal, instead of waiting until you stand still."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && BepSettings.deepSwap()))
                .build()
        );
    private final Setting<Double> swapProgressConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("swap-at-progress"))
                        .description("Break progress at which the silent tool swap happens. 0.85 = swap at 85% of the break."))
                    .defaultValue(0.5)
                    .min(0.01)
                    .max(0.95)
                    .sliderRange(0.5, 0.95)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && BepSettings.swapEnabled()))
                .build()
        );
    private final Setting<Double> swapProgressRandomConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("swap-randomness"))
                        .description(
                            "Random jitter applied to the swap point per block (+/- this much progress) so the timing forms no fixed pattern. 0 = off."
                        ))
                    .defaultValue(0.0)
                    .min(0.0)
                    .max(0.6)
                    .sliderRange(0.0, 0.2)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && BepSettings.swapEnabled()))
                .build()
        );
    private final Setting<Integer> swapDelayConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("swap-min-hold"))
                            .description("Minimum ticks the tool must be held and swung before the break packet: the safety floor for fast blocks."))
                        .defaultValue(1))
                    .min(1)
                    .max(10)
                    .sliderRange(1, 10)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && BepSettings.swapEnabled()))
                .build()
        );
    private final Setting<Integer> swapReleaseDelayConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("swap-release-delay"))
                            .description("Ticks the tool stays held after the break packet before swapping back, while the server re-checks the held item."))
                        .defaultValue(3))
                    .min(1)
                    .max(20)
                    .sliderRange(1, 20)
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && BepSettings.swapEnabled()))
                .build()
        );
    private final Setting<Boolean> rotateConfig = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("rotate"))
                            .description("Silently rotates at the block while mining (Grim RotationBreak)"))
                        .defaultValue(false))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<Keybind> autoMineKey = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("auto-mine-key"))
                        .description("Key to toggle auto-mining enemies"))
                    .defaultValue(Keybind.none()))
                .build()
        );
    private final Setting<Boolean> autoMine = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-mine"))
                        .description("Automatically mines blocks around nearby enemies"))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> enemyRange = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("enemy-range"))
                        .description("Range to search for enemy players"))
                    .defaultValue(6.0)
                    .min(1.0)
                    .sliderRange(1.0, 10.0)
                    .visible(this.autoMine::get))
                .build()
        );
    private final Setting<Boolean> targetHead = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("target-head"))
                            .description("Also targets blocks at head level (Y+1)"))
                        .defaultValue(true))
                    .visible(this.autoMine::get))
                .build()
        );
    private final Setting<Boolean> autoRotate = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("auto-rotate"))
                            .description("Rotates to enemy blocks (uses silent rotations)"))
                        .defaultValue(false))
                    .visible(this.autoMine::get))
                .build()
        );
    private final Setting<Boolean> antiCrawl = this.sgAutoMine
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("anti-crawl"))
                            .description("Automatically mines block above your head when crawling to stand up"))
                        .defaultValue(false))
                    .visible(this.autoMine::get))
                .build()
        );
    private final Setting<Boolean> render = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("render"))
                        .description("Whether or not to render the block being mined"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<ShapeMode> shapeMode = this.sgRender
        .add(((Builder)((Builder)((Builder)new Builder().name("shape-mode")).description("How the shapes are rendered")).defaultValue(ShapeMode.Both)).build());
    private final Setting<SettingColor> colorConfig = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("mine-color"))
                        .description("The mine render color"))
                    .defaultValue(new SettingColor(Color.BLUE))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private final Setting<SettingColor> colorDoneConfig = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("done-color"))
                        .description("The done render color"))
                    .defaultValue(new SettingColor(Color.CYAN))
                    .visible(() -> this.modeConfig.get() == BepMine.SpeedmineMode.PACKET))
                .build()
        );
    private static final int FADE_TIME_MS = 250;
    private final Map<BlockPos, BepMine.FadeEntry> fadeList = new HashMap<>();
    private final SettingColor renderBoxColor = new SettingColor();
    private final SettingColor renderLineColor = new SettingColor();
    private static final int ALIGN_TIMEOUT_TICKS = 10;
    private static final int MAX_DIG_PACKETS_PER_SECOND = 300;
    private static final int SECONDARY_GRACE_TICKS = 20;
    private static final int REBREAK_EATEN_TICKS = 20;
    private static final int REBREAK_AIM_PARK_TICKS = 60;
    private static final double GRIM_FLAG_MS = 1000.0;
    private static final double BREAK_BUDGET_MS = 800.0;
    private static final double DELAY_BUDGET_MS = 700.0;
    private static final long GRIM_START_GAP_MS = 275L;
    private static final long GRIM_START_FULL_MS = 300L;
    private static final double GRIM_BREAK_SLACK_MS = 25.0;
    private static final int BYPASS_Y_OFFSET = 955;
    private static final int BYPASS_Y_MAX = 2000;
    private static final int MAX_BYPASS_DIGS_PER_SECOND = 40;
    private volatile BepMine.MiningData activeMine;
    private BepMine.MiningData secondaryMine;
    private BepMine.DelayedDestroyReservation cancelledSecondary;
    private ClientPacketListener grimConnection;
    private final ArrayDeque<BepMine.MiningData> pending = new ArrayDeque<>();
    private int destroyDelayTicks;
    private BlockPos lastStartPos;
    private long lastFinishMs;
    private long grimStartMs;
    private boolean grimSampleIsAir;
    private double delayBalanceMirror;
    private double breakBalanceMirror;
    private double serverAttrEfficiency;
    private double grimAttrEfficiency;
    private final ArrayDeque<BepMine.EffSample> effSamples = new ArrayDeque<>();
    private ClientLevel miningLevel;
    private LocalPlayer miningPlayer;
    private Packet<?> ownDig;
    private boolean ownDigAccepted;
    private boolean foreignDig;
    private BlockPos pendingAbort;
    private BepMine.SpeedmineMode previousMode;
    private boolean inTickHead;
    private final BepMine.WireWindow wire = new BepMine.WireWindow();
    private int damageToolSlot = -1;
    private volatile long contextGeneration;
    private BlockPos instaGracePos;
    private Object instaGraceOwner;
    private int instaGraceTicks;
    private volatile BlockPos rebreakPos;
    private Object rebreakOwner;
    private Direction rebreakDir;
    private int rebreakSeenTicks;
    private volatile boolean rebreakAirSeen;
    private boolean rebreakReplaceSeen;
    private int rebreakStaleTicks;
    private static final int REBREAK_STALE_TICKS = 2;
    private int rebreakSolidTicks;
    private int rebreakAimParkTicks;
    private volatile boolean rebreakAirPending;
    private volatile boolean rebreakReplacePending;
    private int rebreakPredictInFlight;
    private int rebreakPredictStallTicks;
    private static final int REBREAK_PREDICT_MAX = 3;
    private boolean newGrimAirDigSent;
    private boolean newGrimRestartActive;
    private boolean newGrimRestartSendStart;
    private int newGrimRestartCountdown;
    private int fillerReserve = -1;
    private boolean fillerPlaced;
    private boolean fillerConfirmed;
    private BlockPos farmPos;
    private Block noSilkBlock;
    private Block silkOnlyBlock;
    private int lastDigSequence;
    private int rebreakAckSequence;
    private volatile int lastAckedSequence;
    private volatile int timePacketCount;
    private int rebreakTimeMark;
    private Block rebreakBlock;
    private float rebreakGrimDelta;
    private int rebreakElapsedTicks;
    private boolean instantTogglePressed = false;
    private boolean autoMineTogglePressed = false;
    private boolean clearQueuePressed = false;
    private boolean attackPressUsed = false;
    private Player currentTarget = null;
    private long lastAutoMineTime = 0L;
    private long lastAntiCrawlTime = 0L;
    private static final long AUTO_MINE_DELAY_MS = 250L;
    private static final long ANTI_CRAWL_DELAY_MS = 100L;
    private final ArrayDeque<Long> digPacketTimes = new ArrayDeque<>();
    private final ArrayDeque<Long> bypassPacketTimes = new ArrayDeque<>();
    private final Set<Identifier> efficiencyHandIds = new HashSet<>();
    private final List<AttributeModifier> efficiencyStackModifiers = new ArrayList<>();

    public BepMine() {
        super(Bep.CATEGORY, "bep-mine", "Mines blocks faster");
        MeteorClient.EVENT_BUS.subscribe(new BepMine.MiningConnection());
    }

    public float getEffectiveThreshold() {
        return ((Double)this.speedConfig.get()).floatValue();
    }

    private float rollSwapPoint() {
        double p = (Double)this.swapProgressConfig.get();
        double r = (Double)this.swapProgressRandomConfig.get();
        if (r > 0.0) {
            p += (Math.random() * 2.0 - 1.0) * r;
        }

        return (float)Mth.clamp(p, 0.1, 0.95);
    }

    private int rollBreakDelay() {
        int jitter = (Integer)this.breakDelayRandomConfig.get();
        return (Integer)this.breakDelayConfig.get() + (jitter > 0 ? (int)(Math.random() * (jitter + 1)) : 0);
    }

    public void onActivate() {
        this.resetState();
        if (this.pendingAbort == null) {
            MiningManager.get().releaseOwner(this);
        }

        if (this.grimConnection != this.mc.getConnection()) {
            this.resetGrimMirrors();
            this.grimConnection = this.mc.getConnection();
        }

        this.parkTiming();
        this.miningLevel = this.mc.level;
        this.miningPlayer = this.mc.player;
        this.previousMode = (BepMine.SpeedmineMode)this.modeConfig.get();
    }

    public void onDeactivate() {
        if (!(Boolean)this.persistentConfig.get()
            && this.activeMine != null
            && this.activeMine.started
            && this.mc.player != null
            && this.mc.getConnection() != null) {
            this.sendAbort(this.activeMine.pos);
        }

        this.resetState();
        if (this.pendingAbort == null) {
            MiningManager.get().releaseOwner(this);
        }

        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        RotationUtils.getInstance().release(this);
    }

    private void onGameLeft(GameLeftEvent event) {
        this.resetState();
        this.resetGrimMirrors();
        this.grimConnection = null;
        this.pendingAbort = null;
        this.miningLevel = null;
        this.miningPlayer = null;
        this.wire.reset();
    }

    private void resetState() {
        this.contextGeneration++;
        this.damageToolSlot = -1;
        this.activeMine = null;
        this.reserveSecondary();
        this.pending.clear();
        this.fadeList.clear();
        this.destroyDelayTicks = 0;
        this.instaGracePos = null;
        this.instaGraceOwner = null;
        this.instaGraceTicks = 0;
        this.clearRebreak();
        this.farmPos = null;
        this.noSilkBlock = null;
        this.silkOnlyBlock = null;
        this.lastAutoMineTime = 0L;
        this.lastAntiCrawlTime = 0L;
        this.currentTarget = null;
        this.attackPressUsed = false;
    }

    private void resetGrimMirrors() {
        this.resetLevelMirrors();
        this.lastFinishMs = 0L;
        this.grimStartMs = 0L;
        this.grimSampleIsAir = false;
        this.delayBalanceMirror = 0.0;
        this.breakBalanceMirror = 0.0;
        this.bypassPacketTimes.clear();
        this.digPacketTimes.clear();
        this.timePacketCount = 0;
        this.effSamples.clear();
        this.serverAttrEfficiency = 0.0;
        this.grimAttrEfficiency = 0.0;
    }

    private void resetLevelMirrors() {
        this.cancelledSecondary = null;
        this.lastStartPos = null;
        this.lastDigSequence = 0;
        this.rebreakAckSequence = 0;
        this.lastAckedSequence = 0;
    }

    @EventHandler
    public void onPlayerTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.mc.player.isDeadOrDying()) {
                if (this.previousMode != this.modeConfig.get()) {
                    if (this.activeMine != null && this.activeMine.started) {
                        this.sendAbort(this.activeMine.pos);
                    }

                    this.resetState();
                    this.parkTiming();
                    this.previousMode = (BepMine.SpeedmineMode)this.modeConfig.get();
                }

                if (this.foreignDig) {
                    this.foreignDig = false;
                    if (this.activeMine != null) {
                        this.resetMine(this.activeMine);
                    }

                    this.clearRebreak();
                    if (this.modeConfig.get() == BepMine.SpeedmineMode.PACKET) {
                        return;
                    }
                }

                if (this.cancelledSecondary != null && this.cancelledSecondary.expired(System.currentTimeMillis())) {
                    this.cancelledSecondary = null;
                }

                if (!this.mc.options.keyAttack.isDown()) {
                    this.attackPressUsed = false;
                }

                if (!this.mc.player.isCreative() && !this.mc.player.isSpectator()) {
                    if (this.destroyDelayTicks > 0) {
                        this.destroyDelayTicks--;
                    }

                    if (this.instaGraceTicks > 0 && --this.instaGraceTicks == 0) {
                        this.instaGracePos = null;
                        this.instaGraceOwner = null;
                    }

                    this.handleKeybinds();
                    if (this.modeConfig.get() == BepMine.SpeedmineMode.DAMAGE) {
                        if (this.mc.gameMode != null
                            && this.mc.gameMode.isDestroying()
                            && this.damageToolSlot != -1
                            && BepSettings.swapEnabled()
                            && !this.actionConflictTick()
                            && ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot() == this.damageToolSlot) {
                            if (!SwapManager.getInstance().hold(this, this.damageToolSlot, 10, false, (Integer)this.swapReleaseDelayConfig.get())) {
                                this.damageToolSlot = -1;
                            }
                        } else {
                            this.damageToolSlot = -1;
                        }
                    } else if (!this.miningInputConflict()) {
                        this.updateAutoMine();
                        if (this.activeMine != null || this.secondaryMine != null || this.rebreakPos != null || !this.pending.isEmpty()) {
                            DeepSwapManager.getInstance().scheduleRestore(this, (Integer)this.swapReleaseDelayConfig.get() + 1);
                        }

                        this.tickRebreak();
                        this.tickSecondary();
                        this.tickActiveMine();
                    }
                }
            }
        }
    }

    private boolean actionConflictTick() {
        return this.miningInputConflict() || SwapManager.getInstance().isActionConflictTick();
    }

    private boolean miningInputConflict() {
        return this.mc.player == null || this.mc.player.isUsingItem() && !(Boolean)this.multitaskConfig.get();
    }

    private void parkTiming() {
        this.grimSampleIsAir = false;
        this.lastFinishMs = System.currentTimeMillis();
    }

    private void handleKeybinds() {
        if (!((Keybind)this.autoMineKey.get()).isPressed() || this.mc.gui.screen() != null) {
            this.autoMineTogglePressed = false;
        } else if (!this.autoMineTogglePressed) {
            this.autoMineTogglePressed = true;
            this.autoMine.set(!(Boolean)this.autoMine.get());
            String status = this.autoMine.get() ? "\u00a7aenabled" : "\u00a7cdisabled";
            this.mc.player.sendSystemMessage(Component.literal("\u00a77[\u00a7bBepMine\u00a77] \u00a7f" + Lang.f("Auto-mine %s", Lang.tr(status))));
        }

        if (!((Keybind)this.instantToggleKey.get()).isPressed() || this.mc.gui.screen() != null) {
            this.instantTogglePressed = false;
        } else if (!this.instantTogglePressed) {
            this.instantTogglePressed = true;
            this.instantConfig.set(!(Boolean)this.instantConfig.get());
            if (!(Boolean)this.instantConfig.get()) {
                this.clearRebreak();
            }

            String status = this.instantConfig.get() ? "\u00a7aenabled" : "\u00a7cdisabled";
            this.mc
                .player
                .sendSystemMessage(Component.literal("\u00a77[\u00a7bBepMine\u00a77] \u00a7f" + Lang.f("Instant mining %s", Lang.tr(status))));
        }

        if (!((Keybind)this.clearQueueKey.get()).isPressed() || this.mc.gui.screen() != null) {
            this.clearQueuePressed = false;
        } else if (!this.clearQueuePressed) {
            this.clearQueuePressed = true;
            int cleared = this.pending.size() + (this.activeMine != null ? 1 : 0) + (this.secondaryMine != null ? 1 : 0);
            if (cleared > 0) {
                if (this.activeMine != null && this.activeMine.started) {
                    this.sendAbort(this.activeMine.pos);
                }

                this.activeMine = null;
                this.reserveSecondary();
                this.pending.clear();
                this.mc
                    .player
                    .sendSystemMessage(Component.literal("\u00a77[\u00a7bBepMine\u00a77] \u00a7f" + Lang.f("Queue cleared \u00a77(%s)", cleared)));
            }
        }
    }

    private void updateAutoMine() {
        if ((Boolean)this.autoMine.get() && this.modeConfig.get() == BepMine.SpeedmineMode.PACKET) {
            if (this.activeMine == null && this.pending.isEmpty()) {
                long currentTime = System.currentTimeMillis();
                if ((Boolean)this.antiCrawl.get()
                    && this.mc.player.getPose() == Pose.SWIMMING
                    && currentTime - this.lastAntiCrawlTime >= 100L) {
                    BlockPos crawlBlock = this.getAntiCrawlBlock();
                    if (crawlBlock != null && !this.isMiningBlock(crawlBlock)) {
                        this.pending.add(new BepMine.MiningData(crawlBlock, Direction.DOWN, true, false));
                        this.lastAntiCrawlTime = currentTime;
                        return;
                    }
                }

                this.currentTarget = this.getClosestEnemy();
                if (this.currentTarget != null && currentTime - this.lastAutoMineTime >= 250L) {
                    BlockPos targetBlock = this.findBestEnemyBlock(this.currentTarget);
                    if (targetBlock != null && !this.isMiningBlock(targetBlock)) {
                        Direction direction = this.getInteractDirection(targetBlock);
                        this.pending.add(new BepMine.MiningData(targetBlock, direction, true, false));
                        this.lastAutoMineTime = currentTime;
                    }
                }
            }
        }
    }

    private void tickRebreak() {
        if ((Boolean)this.instantConfig.get() && this.rebreakPos != null) {
            if (this.lastStartPos != null && this.lastStartPos.equals(this.rebreakPos)) {
                this.rebreakElapsedTicks++;
                if (this.activeMine == null || !this.activeMine.pos.equals(this.rebreakPos)) {
                    if (this.rebreakAirPending) {
                        this.rebreakAirPending = false;
                        this.rebreakPredictInFlight = 0;
                        this.rebreakPredictStallTicks = 0;
                        this.noteRebreakAir();
                    }

                    if (this.rebreakReplacePending) {
                        this.rebreakReplacePending = false;
                        this.rebreakReplaceSeen = true;
                        if (this.fillerModeActive() && this.fillerPlaced) {
                            this.fillerPlaced = false;
                            this.fillerConfirmed = true;
                        } else if ((Boolean)this.newGrimRebreak.get()) {
                            this.newGrimAirDigSent = false;
                            this.newGrimRestartActive = true;
                            this.newGrimRestartSendStart = true;
                            this.newGrimRestartCountdown = 0;
                        }
                    }

                    BlockState state = this.mc.level.getBlockState(this.rebreakPos);
                    if (state.isAir()) {
                        this.noteRebreakAir();
                        this.rebreakReplaceSeen = true;
                        this.rebreakStaleTicks = 0;
                        this.rebreakSeenTicks = 0;
                        if (this.fillerModeActive()) {
                            this.tickRebreakFiller(this.rebreakPos);
                        } else if ((Boolean)this.newGrimRebreak.get()) {
                            this.newGrimRestartActive = false;
                            this.newGrimRestartSendStart = false;
                            this.sendNewGrimAirDig(this.rebreakPos);
                        }
                        if ((Boolean)this.rotateConfig.get() && this.canSpoofAim() && ++this.rebreakAimParkTicks <= 60) {
                            this.assertMiningAim(this.rebreakPos);
                        }
                    } else if (!isBreakableState(state)) {
                        this.clearRebreak();
                    } else if (this.isValidTarget(this.rebreakPos)) {
                        if ((Boolean)this.newGrimRebreak.get() && this.newGrimRestartActive && !this.fillerModeActive()) {
                            this.sendNewGrimRebreakRestart(state);
                            return;
                        }

                        if (this.fillerModeActive() && this.fillerConfirmed) {
                            this.sendFillerBreak(state);
                            return;
                        }

                        if (state.getBlock() != this.rebreakBlock) {
                            if (!this.rebreakAirSeen) {
                                this.noteRebreakAir();
                            }

                            this.rebreakReplaceSeen = true;
                            this.rebreakBlock = state.getBlock();
                        }

                        if (!this.rebreakAirSeen) {
                            for (ItemEntity drop : this.mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(this.rebreakPos), e -> true)) {
                                if (drop.tickCount <= 3) {
                                    this.noteRebreakAir();
                                    this.rebreakReplaceSeen = true;
                                    break;
                                }
                            }
                        }

                        if (!this.rebreakAirSeen) {
                            if (this.lastAckedSequence - this.rebreakAckSequence >= 0 || this.timePacketCount - this.rebreakTimeMark >= 2) {
                                if (++this.rebreakSolidTicks > 20 && (this.secondaryMine == null || !this.secondaryMine.pos.equals(this.rebreakPos))) {
                                    BlockPos pos = this.rebreakPos;
                                    Direction dir = this.rebreakDir;
                                    Object owner = this.rebreakOwner;
                                    this.clearRebreak();
                                    if (this.isValidTarget(pos) && !this.isMiningBlock(pos)) {
                                        this.pending.addFirst(new BepMine.MiningData(pos, dir, false, false, owner));
                                    }
                                }
                            }
                        } else {
                            if (!this.rebreakReplaceSeen) {
                                if (++this.rebreakStaleTicks < 2) {
                                    return;
                                }

                                if ((Boolean)this.newGrimRebreak.get() && !this.fillerModeActive()) {
                                    this.sendBypassStart(this.rebreakPos);
                                    this.clearRebreak();
                                    return;
                                }

                                this.rebreakReplaceSeen = true;
                            }

                            this.rebreakSeenTicks++;
                            int delay = (Integer)this.remineDelayConfig.get();
                            if (this.rebreakSeenTicks <= delay) {
                                if (this.rebreakSeenTicks == delay && !this.actionConflictTick() && this.ensureToolHeld(this.bestToolSlot(state))) {
                                    this.sendSwing();
                                }
                            } else if (this.rebreakPredictInFlight >= 3) {
                                if (++this.rebreakPredictStallTicks > 20) {
                                    BlockPos pos = this.rebreakPos;
                                    Direction dir = this.rebreakDir;
                                    Object owner = this.rebreakOwner;
                                    this.clearRebreak();
                                    if (this.isValidTarget(pos) && !this.isMiningBlock(pos)) {
                                        this.pending.addFirst(new BepMine.MiningData(pos, dir, false, false, owner));
                                    }
                                }
                            } else {
                                double predictedMs = this.grimPredictedFromDelta(this.rebreakGrimDelta);
                                if (this.finishBudgetOk(predictedMs)) {
                                    if (this.canSendDigNow()) {
                                        if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
                                            this.assertMiningAim(this.rebreakPos);
                                            if (!this.sentAimHitsBlock(this.rebreakPos) && this.rebreakSeenTicks <= delay + 10) {
                                                return;
                                            }
                                        }

                                        if (this.holdOrPulseDigSlot(state, this.rebreakPos, this.rebreakElapsedTicks, 0.7F)) {
                                            this.sendSwing();
                                            boolean predicted = (Boolean)this.predictRebreakConfig.get()
                                                && this.farmPos != null
                                                && this.farmPos.equals(this.rebreakPos);
                                            Direction finishDir = this.getInteractDirection(this.rebreakPos);
                                            boolean leased = MiningManager.get().owns(this, this.rebreakPos);
                                            if (leased || MiningManager.get().beginPacket(this, this.rebreakPos)) {
                                                boolean sent = predicted
                                                    ? this.sendPredictedFinish(this.rebreakPos, finishDir)
                                                    : this.sendDig(Action.STOP_DESTROY_BLOCK, this.rebreakPos, finishDir);
                                                if (!sent) {
                                                    if (!leased) {
                                                        MiningManager.get().endPacket(this, this.rebreakPos);
                                                    }
                                                } else {
                                                    this.noteFinishSent(predictedMs);
                                                    this.destroyDelayTicks = this.rollBreakDelay();
                                                    this.rebreakAirSeen = false;
                                                    this.rebreakAirPending = false;
                                                    this.rebreakReplaceSeen = false;
                                                    this.rebreakReplacePending = false;
                                                    this.rebreakStaleTicks = 0;
                                                    this.rebreakSolidTicks = 0;
                                                    this.rebreakSeenTicks = 0;
                                                    this.rebreakAckSequence = this.lastDigSequence;
                                                    this.rebreakTimeMark = this.timePacketCount;
                                                    this.rebreakAimParkTicks = 0;
                                                    this.rebreakBlock = state.getBlock();
                                                    if (predicted) {
                                                        this.rebreakPredictInFlight++;
                                                        this.noteRebreakAir();
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                this.clearRebreak();
            }
        }
    }

    private void noteRebreakAir() {
        this.rebreakAirSeen = true;
        this.grimSampleIsAir = true;
        this.rebreakSolidTicks = 0;
    }

    private void onPacketReceive(Receive event) {
        if (!event.isCancelled()) {
            Packet<?> packet = event.packet;
            if (packet instanceof ClientboundBlockChangedAckPacket || packet instanceof ClientboundSetTimePacket || packet instanceof ClientboundBlockUpdatePacket || packet instanceof ClientboundSectionBlocksUpdatePacket) {
                if (this.rebreakPos != null || this.secondaryMine != null || this.cancelledSecondary != null) {
                    long generation = this.contextGeneration;
                    this.mc.execute(() -> {
                        if (generation == this.contextGeneration && this.mc.getConnection() != null && event.connection == this.mc.getConnection().getConnection()) {
                            this.receiveMiningPacket(packet);
                        }
                    });
                }
            }
        }
    }

    private void receiveMiningPacket(Packet<?> packet) {
        if (packet instanceof ClientboundBlockChangedAckPacket ack) {
            if (ack.sequence() - this.lastAckedSequence > 0) {
                this.lastAckedSequence = ack.sequence();
            }
        } else if (packet instanceof ClientboundSetTimePacket) {
            this.timePacketCount++;
        } else {
            if (packet instanceof ClientboundBlockUpdatePacket update) {
                this.receiveBlockUpdate(update.getPos(), update.getBlockState());
            } else if (packet instanceof ClientboundSectionBlocksUpdatePacket update) {
                update.runUpdates(this::receiveBlockUpdate);
            }
        }
    }

    private void receiveBlockUpdate(BlockPos pos, BlockState state) {
        if (state.isAir()) {
            if (this.secondaryMine != null && this.secondaryMine.pos.equals(pos)) {
                this.secondaryMine.serverAirSeen = true;
            }

            if (this.cancelledSecondary != null && this.cancelledSecondary.pos().equals(pos)) {
                this.cancelledSecondary = null;
            }
        }

        if (pos.equals(this.rebreakPos) && (this.activeMine == null || !this.activeMine.pos.equals(pos))) {
            this.noteRebreakUpdate(state);
        }
    }

    private void noteRebreakUpdate(BlockState state) {
        if (state.isAir()) {
            this.rebreakAirPending = true;
        } else {
            this.rebreakReplacePending = isBreakableState(state) && (this.rebreakAirPending || this.rebreakAirSeen);
        }
    }

    private void clearRebreak() {
        this.rebreakPos = null;
        this.rebreakOwner = null;
        this.rebreakDir = null;
        this.rebreakBlock = null;
        this.rebreakSeenTicks = 0;
        this.rebreakAirSeen = false;
        this.rebreakAirPending = false;
        this.rebreakReplaceSeen = false;
        this.rebreakReplacePending = false;
        this.rebreakStaleTicks = 0;
        this.rebreakSolidTicks = 0;
        this.rebreakAimParkTicks = 0;
        this.rebreakPredictInFlight = 0;
        this.rebreakPredictStallTicks = 0;
        this.rebreakElapsedTicks = 0;
        this.newGrimAirDigSent = false;
        this.newGrimRestartActive = false;
        this.newGrimRestartSendStart = false;
        this.newGrimRestartCountdown = 0;
        this.fillerReserve = -1;
        this.fillerPlaced = false;
        this.fillerConfirmed = false;
    }

    private void clearSecondary() {
        this.secondaryMine = null;
    }

    private void reserveSecondary() {
        if (this.secondaryMine != null) {
            if (!this.secondaryMine.serverAirSeen) {
                this.cancelledSecondary = new BepMine.DelayedDestroyReservation(this.secondaryMine.pos);
            }

            this.clearSecondary();
        }
    }

    private boolean delayedDestroyPending() {
        return this.secondaryMine != null || this.cancelledSecondary != null;
    }

    static float finishThreshold(float configured, boolean delayedDestroyPending) {
        return delayedDestroyPending ? Math.max(configured, 0.72F) : configured;
    }

    private void tickSecondary() {
        if (this.secondaryMine != null) {
            BepMine.MiningData data = this.secondaryMine;
            BlockState state = this.mc.level.getBlockState(data.pos);
            if (data.serverAirSeen) {
                this.clearSecondary();
            } else {
                data.ticksMined++;
                float serverDelta = !BepSettings.swapEnabled() ? this.serverHeldBreakingDelta(state, data.pos) : this.calcBlockBreakingDelta(state, data.pos);
                float serverProgress = (data.ticksMined + 1) * serverDelta;
                data.lastDamage = data.damage;
                data.damage = Math.min(this.getEffectiveThreshold(), serverProgress * this.getEffectiveThreshold());
                if (!(serverProgress < 1.0F)) {
                    if (!this.actionConflictTick()) {
                        this.holdOrPulseDigSlot(state, data.pos, data.ticksMined, 0.0F);
                    }

                    if (++data.graceTicks > 20) {
                        if (this.isValidTarget(data.pos)) {
                            this.pending.addFirst(new BepMine.MiningData(data.pos, data.direction, data.autoTarget, false, data.owner));
                        }

                        this.clearSecondary();
                    }
                } else {
                    int toolSlot = this.digSlot(state);
                    if (BepSettings.swapEnabled() && toolSlot != -1 && !this.actionConflictTick() && !this.toolStarved()) {
                        SwapManager swap = SwapManager.getInstance();
                        boolean primaryWantsOther = this.activeMine != null
                            && this.activeMine.started
                            && this.digSlot(this.mc.level.getBlockState(this.activeMine.pos)) != toolSlot;
                        if (!primaryWantsOther) {
                            swap.hold(this, toolSlot, 10, this.silentSwap(), 2);
                        }
                    }
                }
            }
        }
    }

    private void resetMine(BepMine.MiningData data) {
        data.started = false;
        data.damage = data.lastDamage = 0.0F;
        data.ticksMined = data.heldTicks = 0;
        data.grimMaxDelta = 0.0F;
    }

    private void tickActiveMine() {
        this.tryPromote();
        if (this.activeMine == null && !this.pending.isEmpty()) {
            BepMine.MiningData next;
            while ((next = this.pending.poll()) != null && !this.isValidTarget(next.pos)) {
            }

            this.activeMine = next;
        }

        if (this.activeMine != null) {
            BepMine.MiningData data = this.activeMine;
            BlockState state = this.mc.level.getBlockState(data.pos);
            if (state.isAir()) {
                if (data.started) {
                    this.sendAbort(data.pos);
                }

                this.activeMine = null;
            } else if (!this.isValidTarget(data.pos)) {
                if (data.started) {
                    this.sendAbort(data.pos);
                }

                this.activeMine = null;
            } else {
                if (data.started && state.getBlock() != data.minedBlock) {
                    this.sendAbort(data.pos);
                    data.started = false;
                    data.damage = 0.0F;
                    data.lastDamage = 0.0F;
                    data.heldTicks = 0;
                    data.ticksMined = 0;
                    data.grimMaxDelta = 0.0F;
                    data.swapPoint = this.rollSwapPoint();
                }

                boolean rotate = data.autoTarget ? (Boolean)this.autoRotate.get() : (Boolean)this.rotateConfig.get();
                if (rotate && this.canSpoofAim()) {
                    this.assertMiningAim(data.pos);
                }

                if (!data.started) {
                    this.tryStartActive(state, rotate);
                } else {
                    float delta = this.calcBlockBreakingDelta(state, data.pos);
                    data.lastDamage = data.damage;
                    data.damage += delta;
                    data.ticksMined++;
                    data.grimMaxDelta = Math.max(data.grimMaxDelta, this.grimSampledBreakingDelta(state, data.pos));
                    float threshold = this.getEffectiveThreshold();
                    this.stageDeepTool(state);
                    boolean swapDue = data.damage >= data.swapPoint * threshold || this.promotionWaiting();
                    int toolSlot = this.digSlot(state);
                    boolean wantsTool = BepSettings.swapEnabled() && toolSlot != -1;
                    if (wantsTool && swapDue && !this.actionConflictTick() && this.ensureToolHeld(toolSlot)) {
                        data.heldTicks++;
                    }

                    float finishAt = finishThreshold(threshold, this.delayedDestroyPending());
                    double predictedMs = this.grimPredictedMs(data);
                    boolean needsBypass = this.shouldBypass(predictedMs);
                    if (this.grimBypassConfig.get() == BepMine.GrimBypass.ALWAYS
                        && data.damage + delta < finishAt
                        && this.sinceFinish() >= 275L
                        && this.delayBalanceMirror > 400.0
                        && this.bypassBudgetAvailable()
                        && this.canSendDigNow()) {
                        this.sendBypassStart(data.pos);
                        this.sendSwing();
                    } else if (needsBypass && data.damage + delta >= finishAt && this.canSendDigNow()) {
                        this.sendBypassStart(data.pos);
                        this.sendSwing();
                    } else if (data.damage < finishAt) {
                        this.sendSwing();
                    } else if (wantsTool && !this.toolStarved() && data.heldTicks < (Integer)this.swapDelayConfig.get()) {
                        this.sendSwing();
                    } else if (aimGateHolds(rotate, this.canSpoofAim(), this.sentAimHitsBlock(data.pos), data.alignTicks, 10)) {
                        data.alignTicks++;
                        this.sendSwing();
                    } else if (!this.canSendDigNow()) {
                        this.sendSwing();
                    } else if (needsBypass) {
                        this.sendBypassStart(data.pos);
                        this.sendSwing();
                    } else if (!this.finishBudgetOk(predictedMs)) {
                        this.sendSwing();
                    } else {
                        float serverLine = finishAt >= 0.7F ? 0.7F : 0.0F;
                        if (!this.holdOrPulseDigSlot(state, data.pos, data.ticksMined, serverLine)) {
                            this.sendSwing();
                        } else {
                            this.sendSwing();
                            data.direction = this.getInteractDirection(data.pos);
                            if (!this.sendDig(Action.STOP_DESTROY_BLOCK, data.pos, data.direction)) {
                                if (!MiningManager.get().owns(this, data.pos)) {
                                    this.resetMine(data);
                                }
                            } else {
                                this.noteFinishSent(predictedMs);
                                if (serverLine == 0.0F
                                    && !this.delayedDestroyPending()
                                    && (data.ticksMined + 1) * this.serverHeldBreakingDelta(state, data.pos) < 0.7F) {
                                    data.graceTicks = 0;
                                    this.secondaryMine = data;
                                }

                                this.destroyDelayTicks = this.rollBreakDelay();
                                this.activeMine = null;
                                if ((Boolean)this.instantConfig.get()) {
                                    this.rebreakSeenTicks = 0;
                                    this.rebreakAirSeen = false;
                                    this.rebreakAirPending = false;
                                    this.rebreakReplaceSeen = false;
                                    this.rebreakReplacePending = false;
                                    this.rebreakStaleTicks = 0;
                                    this.rebreakSolidTicks = 0;
                                    this.rebreakAimParkTicks = 0;
                                    this.rebreakGrimDelta = data.grimMaxDelta;
                                    this.rebreakElapsedTicks = data.ticksMined;
                                    this.rebreakBlock = data.minedBlock;
                                    this.rebreakAckSequence = this.lastDigSequence;
                                    this.rebreakTimeMark = this.timePacketCount;
                                    this.rebreakDir = data.direction;
                                    this.rebreakOwner = data.owner;
                                    this.rebreakPos = data.pos;
                                }

                                SwapManager.getInstance().scheduleRelease(this, (Integer)this.swapReleaseDelayConfig.get());
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean promotionWaiting() {
        return (Boolean)this.doubleBreakConfig.get() && !this.delayedDestroyPending() && !this.pending.isEmpty();
    }

    private void tryPromote() {
        if ((Boolean)this.doubleBreakConfig.get() && !this.pending.isEmpty()) {
            if (this.activeMine != null && this.activeMine.started) {
                if (!this.delayedDestroyPending()) {
                    BepMine.MiningData primary = this.activeMine;
                    BlockState state = this.mc.level.getBlockState(primary.pos);
                    if (isBreakableState(state)) {
                        float delta = this.calcBlockBreakingDelta(state, primary.pos);
                        if (!(delta <= 0.0F)) {
                            if (!(delta >= 1.0F) && !(primary.damage >= this.getEffectiveThreshold())) {
                                BepMine.MiningData next;
                                while ((next = this.pending.peek()) != null && !this.isValidTarget(next.pos)) {
                                    this.pending.poll();
                                }

                                if (next != null) {
                                    if (this.canSendDigNow()) {
                                        int toolSlot = this.digSlot(state);
                                        boolean wantsTool = BepSettings.swapEnabled() && toolSlot != -1;
                                        if (!wantsTool
                                            || this.toolStarved()
                                            || primary.heldTicks >= (Integer)this.swapDelayConfig.get() && this.ensureToolHeld(toolSlot)) {
                                            if (this.isValidTarget(primary.pos)) {
                                                boolean rotate = primary.autoTarget ? (Boolean)this.autoRotate.get() : (Boolean)this.rotateConfig.get();
                                                if (!rotate || !this.canSpoofAim() || this.sentAimHitsBlock(primary.pos)) {
                                                    double predictedMs = this.grimPredictedMs(primary);
                                                    if (this.shouldBypass(predictedMs)) {
                                                        this.sendBypassStart(primary.pos);
                                                        this.sendSwing();
                                                    } else if (this.finishBudgetOk(predictedMs)) {
                                                        this.sendSwing();
                                                        if (this.sendDig(Action.STOP_DESTROY_BLOCK, primary.pos, this.getInteractDirection(primary.pos))) {
                                                            this.noteFinishSent(predictedMs);
                                                            if ((Boolean)this.newGrimDouble.get()) {
                                                                MiningManager.get().endPacket(this, primary.pos);
                                                            }
                                                            this.destroyDelayTicks = this.rollBreakDelay();
                                                            int holdTicks = Math.min(
                                                                100, (int)Math.ceil((1.0F - Math.min(1.0F, primary.damage)) / Math.min(1.0F, delta)) + 2
                                                            );
                                                            SwapManager.getInstance().scheduleRelease(this, holdTicks);
                                                            primary.graceTicks = 0;
                                                            this.secondaryMine = primary;
                                                            this.pending.poll();
                                                            this.activeMine = next;
                                                            this.activeMine.fastStart = true;
                                                            boolean rotateNext = next.autoTarget
                                                                ? (Boolean)this.autoRotate.get()
                                                                : (Boolean)this.rotateConfig.get();
                                                            if (rotateNext && this.canSpoofAim()) {
                                                                this.assertMiningAim(next.pos);
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private long sinceFinish() {
        return this.lastFinishMs == 0L ? Long.MAX_VALUE : System.currentTimeMillis() - this.lastFinishMs;
    }

    private void noteStartSent(boolean airSample) {
        long since = this.sinceFinish();
        if (since >= 275L) {
            this.delayBalanceMirror *= 0.9;
        } else {
            this.delayBalanceMirror = Math.min(1000.0, this.delayBalanceMirror + (300L - since));
        }

        this.grimStartMs = System.currentTimeMillis();
        this.grimSampleIsAir = airSample;
    }

    private void noteFinishSent(double predictedMs) {
        long now = System.currentTimeMillis();
        double predicted = this.grimSampleIsAir ? 0.0 : predictedMs;
        double real = this.grimStartMs == 0L ? 0.0 : now - this.grimStartMs;
        this.breakBalanceMirror = Mth.clamp(this.breakBalanceMirror, -1000.0, 1000.0);
        double diff = predicted - real;
        if (diff < 25.0) {
            this.breakBalanceMirror *= 0.9;
        } else {
            this.breakBalanceMirror += diff;
        }

        this.lastFinishMs = now;
        this.grimStartMs = now;
    }

    private boolean startBudgetOk() {
        long since = this.sinceFinish();
        return since >= 275L ? true : this.delayBalanceMirror + (300L - since) <= 700.0;
    }

    private boolean finishBudgetOk(double predictedMs) {
        if (this.grimSampleIsAir) {
            return true;
        } else {
            double diff = predictedMs - (this.grimStartMs == 0L ? 0L : System.currentTimeMillis() - this.grimStartMs);
            return diff < 25.0 ? true : this.breakBalanceMirror + diff <= 800.0;
        }
    }

    private double grimPredictedMs(BepMine.MiningData data) {
        return this.grimPredictedFromDelta(data.grimMaxDelta);
    }

    private double grimPredictedFromDelta(float delta) {
        return delta <= 0.0F ? Double.POSITIVE_INFINITY : Math.ceil(1.0 / Math.min(1.0F, delta)) * 50.0;
    }

    private void sendBypassStart(BlockPos pos) {
        if (MiningManager.get().owns(this, pos)) {
            if (!(Boolean)this.newGrimBypass.get()) {
                int y = Math.min(2000, pos.getY() + 955);
                long now = System.currentTimeMillis();
                this.bypassPacketTimes.addLast(now);
                this.digPacketTimes.addLast(now);
                this.lastDigSequence = GrimUtils.nextSequence();
                if (this.sendOwnedDig(
                    new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK, new BlockPos(pos.getX(), y, pos.getZ()), Direction.DOWN, this.lastDigSequence)
                )) {
                    this.noteStartSent(true);
                }
            } else {
                BepMine.BypassTarget target = this.findInstantBypassTarget();
                if (target != null && this.ensureToolHeld(target.slot())) {
                    BlockPos targetPos = target.pos();
                    BlockState state = this.mc.level.getBlockState(targetPos);
                    Direction direction = this.getInteractDirection(targetPos);
                    double predictedMs = this.grimPredictedFromDelta(
                        this.stackBreakingDelta(this.mc.player.getInventory().getItem(target.slot()), state, targetPos, this.serverAttrEfficiency)
                    );
                    long now = System.currentTimeMillis();
                    this.bypassPacketTimes.addLast(now);
                    this.digPacketTimes.addLast(now);
                    this.lastDigSequence = GrimUtils.nextSequence();
                    if (this.sendOwnedDig(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK, targetPos, direction, this.lastDigSequence))) {
                        this.noteStartSent(false);
                        this.digPacketTimes.addLast(System.currentTimeMillis());
                        this.lastDigSequence = GrimUtils.nextSequence();
                        if (this.sendOwnedDig(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK, targetPos, direction, this.lastDigSequence))) {
                            this.noteFinishSent(predictedMs);
                        }
                    }
                }
            }
        }
    }

    private BepMine.BypassTarget findInstantBypassTarget() {
        if (this.mc.player == null || this.mc.level == null) {
            return null;
        }

        List<Integer> slots = new ArrayList<>();

        for (int i = 0; i < 9; i++) {
            if (!this.mc.player.getInventory().getItem(i).isEmpty()) {
                slots.add(i);
            }
        }

        if (slots.isEmpty()) {
            return null;
        }

        BlockPos center = this.mc.player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-6, -6, -6), center.offset(6, 6, 6))) {
            BlockPos target = pos.immutable();
            BlockState state = this.mc.level.getBlockState(target);
            if (state.isAir() || state.getDestroySpeed(this.mc.level, target) < 0.0F) {
                continue;
            }

            double distSq = this.mc.player.distanceToSqr(Vec3.atCenterOf(target));
            if (distSq > 25.0) {
                continue;
            }

            for (int slot : slots) {
                if (this.stackBreakingDelta(this.mc.player.getInventory().getItem(slot), state, target, this.serverAttrEfficiency) >= 1.0F) {
                    return new BepMine.BypassTarget(target, slot);
                }
            }
        }

        return null;
    }

    private void sendNewGrimAirDig(BlockPos pos) {
        if (this.newGrimAirDigSent || this.newGrimRestartActive || pos == null) {
            return;
        }

        if (!this.canSendDigNow()) {
            return;
        }

        if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
            this.assertMiningAim(pos);
            if (!this.sentAimHitsBlock(pos)) {
                return;
            }
        }

        Direction direction = this.getInteractDirection(pos);
        if (this.sendDig(Action.START_DESTROY_BLOCK, pos, direction)) {
            this.newGrimAirDigSent = true;
            this.noteStartSent(true);
            if (this.sendDig(Action.STOP_DESTROY_BLOCK, pos, direction)) {
                this.noteFinishSent(0.0);
            }
        }
    }

    private void sendNewGrimRebreakRestart(BlockState state) {
        BlockPos pos = this.rebreakPos;
        if (pos == null) {
            this.newGrimRestartActive = false;
            return;
        }

        if (this.newGrimRestartSendStart) {
            if (!this.canSendDigNow()) {
                return;
            }

            if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
                this.assertMiningAim(pos);
                if (!this.sentAimHitsBlock(pos)) {
                    return;
                }
            }

            if (!this.ensureToolHeld(this.bestToolSlot(state))) {
                return;
            }

            if (this.sendDig(Action.START_DESTROY_BLOCK, pos, this.getInteractDirection(pos))) {
                this.noteStartSent(false);
                this.lastStartPos = pos;
                this.newGrimRestartSendStart = false;
                this.newGrimRestartCountdown = PingTracker.get().latencyOr(100) / 50 + 1;
                this.sendSwing();
            }

            return;
        }

        if (this.newGrimRestartCountdown > 0) {
            this.newGrimRestartCountdown--;
            if (this.newGrimRestartCountdown > 0) {
                return;
            }
        }

        if (!this.canSendDigNow()) {
            return;
        }

        if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
            this.assertMiningAim(pos);
            if (!this.sentAimHitsBlock(pos)) {
                return;
            }
        }

        if (this.sendDig(Action.STOP_DESTROY_BLOCK, pos, this.getInteractDirection(pos))) {
            double predictedMs = this.grimPredictedFromDelta(this.grimSampledBreakingDelta(state, pos));
            this.noteFinishSent(predictedMs);
            this.destroyDelayTicks = this.rollBreakDelay();
            this.sendSwing();
            this.rebreakAirSeen = false;
            this.rebreakAirPending = false;
            this.rebreakReplaceSeen = false;
            this.rebreakReplacePending = false;
            this.rebreakStaleTicks = 0;
            this.rebreakSolidTicks = 0;
            this.rebreakSeenTicks = 0;
            this.rebreakAckSequence = this.lastDigSequence;
            this.rebreakTimeMark = this.timePacketCount;
            this.rebreakAimParkTicks = 0;
            this.rebreakBlock = state.getBlock();
            this.newGrimRestartActive = false;
            this.newGrimRestartSendStart = false;
            this.newGrimRestartCountdown = 0;
            this.newGrimAirDigSent = false;
        }
    }

    private boolean fillerModeActive() {
        return (Boolean)this.rebreakFiller.get() && this.grimBypassConfig.get() == BepMine.GrimBypass.OFF;
    }

    private boolean isFillerStack(ItemStack stack) {
        if (stack.isEmpty() || this.rebreakPos == null || this.mc.player == null || this.mc.level == null) {
            return false;
        }

        Block block = Block.byItem(stack.getItem());
        if (block == Blocks.AIR) {
            return false;
        }

        BlockState state = block.defaultBlockState();
        if (!state.isCollisionShapeFullBlock(this.mc.level, this.rebreakPos)) {
            return false;
        }

        return this.canInstantBreak(state, this.rebreakPos);
    }

    private boolean canInstantBreak(BlockState state, BlockPos pos) {
        if (this.stackBreakingDelta(this.heldTool(), state, pos, this.serverAttrEfficiency) >= 1.0F) {
            return true;
        }

        for (int i = 0; i < 9; i++) {
            ItemStack tool = this.mc.player.getInventory().getItem(i);
            if (!tool.isEmpty() && this.stackBreakingDelta(tool, state, pos, this.serverAttrEfficiency) >= 1.0F) {
                return true;
            }
        }

        ItemStack off = this.mc.player.getOffhandItem();
        return !off.isEmpty() && this.stackBreakingDelta(off, state, pos, this.serverAttrEfficiency) >= 1.0F;
    }

    private int countFillerItems() {
        int total = 0;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (this.isFillerStack(stack)) {
                total += stack.getCount();
            }
        }

        ItemStack off = this.mc.player.getOffhandItem();
        if (this.isFillerStack(off)) {
            total += off.getCount();
        }

        return total;
    }

    private void tickRebreakFiller(BlockPos pos) {
        if (this.fillerPlaced || this.fillerConfirmed) {
            return;
        }

        if (this.fillerReserve < 0) {
            this.fillerReserve = this.countFillerItems();
        }

        if (this.fillerReserve <= 0) {
            this.clearRebreak();
            return;
        }

        if (this.actionConflictTick()) {
            return;
        }

        FindItemResult filler = InvUtils.findInHotbar(this::isFillerStack);
        if (!filler.found()) {
            this.fillerReserve = 0;
            this.clearRebreak();
            return;
        }

        if (PlacementUtils.placeBlock(pos, filler, true, true, true)) {
            this.fillerPlaced = true;
        }
    }

    private void sendFillerBreak(BlockState state) {
        BlockPos pos = this.rebreakPos;
        if (pos == null) {
            this.fillerConfirmed = false;
            return;
        }

        if (!this.canSendDigNow()) {
            return;
        }

        if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
            this.assertMiningAim(pos);
            if (!this.sentAimHitsBlock(pos)) {
                return;
            }
        }

        if (!this.ensureToolHeld(this.bestToolSlot(state))) {
            return;
        }

        Direction direction = this.getInteractDirection(pos);
        double predictedMs = this.grimPredictedFromDelta(this.grimSampledBreakingDelta(state, pos));
        if (this.sendDig(Action.START_DESTROY_BLOCK, pos, direction)) {
            this.noteStartSent(false);
            this.lastStartPos = pos;
            if (this.sendDig(Action.STOP_DESTROY_BLOCK, pos, direction)) {
                this.noteFinishSent(predictedMs);
                this.destroyDelayTicks = this.rollBreakDelay();
                this.sendSwing();
                this.fillerConfirmed = false;
                this.fillerPlaced = false;
                this.fillerReserve--;
                if (this.fillerReserve <= 0) {
                    this.clearRebreak();
                    return;
                }

                this.rebreakAirSeen = false;
                this.rebreakAirPending = false;
                this.rebreakReplaceSeen = false;
                this.rebreakReplacePending = false;
                this.rebreakStaleTicks = 0;
                this.rebreakSolidTicks = 0;
                this.rebreakSeenTicks = 0;
                this.rebreakAckSequence = this.lastDigSequence;
                this.rebreakTimeMark = this.timePacketCount;
                this.rebreakAimParkTicks = 0;
                this.rebreakBlock = state.getBlock();
            }
        }
    }

    private boolean bypassBudgetAvailable() {
        long now = System.currentTimeMillis();

        while (!this.bypassPacketTimes.isEmpty() && now - this.bypassPacketTimes.peekFirst() > 1000L) {
            this.bypassPacketTimes.pollFirst();
        }

        return this.bypassPacketTimes.size() < 40;
    }

    private boolean shouldBypass(double predictedMs) {
        if ((Boolean)this.newGrimBypass.get() && (this.mc.player == null || !this.mc.player.onGround() || this.findInstantBypassTarget() == null)) {
            return false;
        }

        if (this.grimBypassConfig.get() != BepMine.GrimBypass.OFF && !this.grimSampleIsAir) {
            if (this.sinceFinish() < 275L) {
                return false;
            } else {
                return !this.bypassBudgetAvailable() ? false : this.grimBypassConfig.get() == BepMine.GrimBypass.ALWAYS || !this.finishBudgetOk(predictedMs);
            }
        } else {
            return false;
        }
    }

    private boolean canSendDigNow() {
        return this.mc.getConnection() != null
            && this.mc.gameMode != null
            && this.inTickHead
            && this.pendingAbort == null
            && !this.actionConflictTick()
            && !this.wire.digSent()
            && this.digBudgetAvailable();
    }

    private void tryStartActive(BlockState state, boolean rotate) {
        BepMine.MiningData data = this.activeMine;
        if (this.canSendDigNow()) {
            float delta = this.calcBlockBreakingDelta(state, data.pos);
            boolean insta = delta >= 1.0F;
            if (this.startBudgetOk()) {
                if (this.destroyDelayTicks <= 0 || insta || data.fastStart) {
                    if (aimGateHolds(rotate, this.canSpoofAim(), this.sentAimHitsBlock(data.pos), data.alignTicks, 10)) {
                        data.alignTicks++;
                    } else {
                        if (delta >= 1.0F && BepSettings.swapEnabled()) {
                            if (!this.holdOrPulseDigSlot(state, data.pos, 0, 1.0F)) {
                                return;
                            }

                            delta = this.serverHeldBreakingDelta(state, data.pos);
                            if (delta < 1.0F) {
                                return;
                            }
                        }

                        if (!data.manualFace || !PlacementUtils.isBreakFaceVisible(data.pos, data.direction)) {
                            data.direction = this.getInteractDirection(data.pos);
                            if (!PlacementUtils.isBreakFaceVisible(data.pos, data.direction)) {
                                BlockHitResult hit = PlacementUtils.getBlockHit(data.pos, this.miningReach());
                                if (hit == null || !PlacementUtils.isBreakFaceVisible(data.pos, hit.getDirection())) {
                                    return;
                                }

                                data.direction = hit.getDirection();
                            }
                        }

                        data.minedBlock = state.getBlock();
                        data.started = true;
                        data.damage = 0.0F;
                        data.lastDamage = 0.0F;
                        data.ticksMined = 0;
                        data.grimMaxDelta = this.grimSampledBreakingDelta(state, data.pos);
                        data.alignTicks = 0;
                        boolean sent = delta >= 1.0F
                            ? this.sendInstaBreak(data.pos, data.direction)
                            : this.sendDig(Action.START_DESTROY_BLOCK, data.pos, data.direction);
                        if (!sent) {
                            this.resetMine(data);
                        } else {
                            this.noteStart(data.pos);
                            this.sendSwing();
                            if (delta >= 1.0F) {
                                this.instaGracePos = data.pos;
                                this.instaGraceOwner = data.owner;
                                this.instaGraceTicks = 8;
                                this.activeMine = null;
                                if (rotate && this.canSpoofAim()) {
                                    for (BepMine.MiningData next : this.pending) {
                                        if (this.isValidTarget(next.pos)) {
                                            this.assertMiningAim(next.pos);
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onAttackBlock(StartBreakingBlockEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.mc.player.isCreative() && !this.mc.player.isSpectator()) {
                if (!this.miningInputConflict() && !this.mc.player.isDeadOrDying()) {
                    if (this.modeConfig.get() != BepMine.SpeedmineMode.DAMAGE) {
                        event.cancel();
                        if (MiningManager.get().mayRequest(this, event.blockPos)) {
                            BlockPos pos = event.blockPos;
                            Direction face = event.direction;
                            if (this.isMiningBlock(pos)) {
                                if (!(Boolean)this.clickQueueConfig.get() || !(Boolean)this.queueThroughConfig.get() || this.attackPressUsed) {
                                    return;
                                }

                                if (!this.isQueuedBlock(pos) || !(this.mc.hitResult instanceof BlockHitResult crosshair) || !crosshair.getBlockPos().equals(pos)) {
                                    return;
                                }

                                BlockHitResult hit = this.pierceQueued();
                                if (hit == null) {
                                    return;
                                }

                                pos = hit.getBlockPos().immutable();
                                face = hit.getDirection();
                                if (this.isMiningBlock(pos)) {
                                    return;
                                }
                            }

                            this.attackPressUsed = true;
                            if (this.isValidTarget(pos)) {
                                BlockState blockState = this.mc.level.getBlockState(pos);
                                if (this.activeMine != null) {
                                    if ((Boolean)this.clickQueueConfig.get() || (Boolean)this.doubleBreakConfig.get()) {
                                        int limit = this.clickQueueConfig.get() ? (Integer)this.queueLimitConfig.get() : 1;
                                        if (this.pending.size() < limit) {
                                            this.pending.add(new BepMine.MiningData(pos.immutable(), face, false, true));
                                            if ((Boolean)this.doubleBreakConfig.get()) {
                                                this.tryPromote();
                                            }
                                        }

                                        return;
                                    }

                                    if (this.activeMine.started) {
                                        this.sendAbort(this.activeMine.pos);
                                    }
                                }

                                this.activeMine = new BepMine.MiningData(pos, face, false, true);
                                if ((Boolean)this.rotateConfig.get() && this.canSpoofAim()) {
                                    this.assertMiningAim(pos);
                                }

                                this.tryStartActive(blockState, (Boolean)this.rotateConfig.get());
                            }
                        }
                    } else if (!this.isValidTarget(event.blockPos)) {
                        event.cancel();
                    } else {
                        if (BepSettings.swapEnabled() && !this.actionConflictTick()) {
                            BlockState state = this.mc.level.getBlockState(event.blockPos);
                            this.stageDeepTool(state);
                            int slot = this.digSlot(state);
                            if (slot != -1 && SwapManager.getInstance().hold(this, slot, 10, false, (Integer)this.swapReleaseDelayConfig.get())) {
                                this.damageToolSlot = slot;
                            }
                        }

                        if (this.serverSlotDesynced()) {
                            SwapManager.getInstance().onUserAction();
                        }

                        if (this.serverSlotDesynced()) {
                            event.cancel();
                        }
                    }
                } else {
                    event.cancel();
                }
            }
        }
    }

    @EventHandler
    public void onRenderWorld(Render3DEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.mc.player.isCreative() && this.modeConfig.get() == BepMine.SpeedmineMode.PACKET && (Boolean)this.render.get()) {
                this.trackFade(this.activeMine);
                this.trackFade(this.secondaryMine);

                for (BepMine.MiningData data : this.pending) {
                    this.trackFade(data);
                }

                float total = this.getEffectiveThreshold();
                double fadeSeconds = 0.25;
                SettingColor mineColor = (SettingColor)this.colorConfig.get();
                SettingColor doneColor = (SettingColor)this.colorDoneConfig.get();
                Iterator<BepMine.FadeEntry> it = this.fadeList.values().iterator();

                while (it.hasNext()) {
                    BepMine.FadeEntry entry = it.next();
                    BepMine.MiningData data = entry.data;
                    BlockState state = data.getState();
                    boolean air = state.isAir();
                    boolean primary = data == this.activeMine || data == this.secondaryMine;
                    boolean queued = !primary && this.pending.contains(data);
                    boolean visible = (primary || queued) && !air;
                    entry.fade.update(visible, fadeSeconds, true);
                    if (!visible && !entry.fade.rendering()) {
                        it.remove();
                    } else {
                        float factor = entry.fade.alpha();
                        boolean done = !queued && (data.damage >= total || air);
                        SettingColor base = done ? doneColor : mineColor;
                        float alphaScale = factor * (base.a / 255.0F);
                        int boxAlpha = (int)((queued ? 20 : 40) * alphaScale);
                        int lineAlpha = (int)((queued ? 60 : 100) * alphaScale);
                        this.renderBoxColor.set(base.r, base.g, base.b, boxAlpha);
                        this.renderLineColor.set(base.r, base.g, base.b, lineAlpha);
                        BlockPos mining = data.pos;
                        VoxelShape outlineShape = state.getShape(this.mc.level, mining);
                        AABB bounds = (outlineShape.isEmpty() ? Shapes.block() : outlineShape).bounds();
                        float scale = !queued && !air
                            ? Mth.clamp((data.damage + (data.damage - data.lastDamage) * event.tickDelta) / total, 0.0F, 1.0F)
                            : 1.0F;
                        double cx = mining.getX() + (bounds.minX + bounds.maxX) / 2.0;
                        double cy = mining.getY() + (bounds.minY + bounds.maxY) / 2.0;
                        double cz = mining.getZ() + (bounds.minZ + bounds.maxZ) / 2.0;
                        double hx = (bounds.maxX - bounds.minX) / 2.0 * scale;
                        double hy = (bounds.maxY - bounds.minY) / 2.0 * scale;
                        double hz = (bounds.maxZ - bounds.minZ) / 2.0 * scale;
                        event.renderer
                            .box(
                                cx - hx,
                                cy - hy,
                                cz - hz,
                                cx + hx,
                                cy + hy,
                                cz + hz,
                                this.renderBoxColor,
                                this.renderLineColor,
                                (ShapeMode)this.shapeMode.get(),
                                0
                            );
                    }
                }
            }
        }
    }

    private void trackFade(BepMine.MiningData data) {
        if (data != null && !data.getState().isAir()) {
            BepMine.FadeEntry existing = this.fadeList.get(data.pos);
            if (existing == null) {
                this.fadeList.put(data.pos, new BepMine.FadeEntry(data));
            } else {
                existing.data = data;
            }
        }
    }

    public boolean canDelegateMining() {
        return this.isActive() && this.modeConfig.get() == BepMine.SpeedmineMode.PACKET;
    }

    public void mineBlock(Object owner, BlockPos pos, Direction direction) {
        if (this.canDelegateMining() && this.mc.player != null && this.mc.level != null) {
            if (!this.mc.player.isDeadOrDying() && MiningManager.get().mayRequest(this, pos)) {
                if (!this.isMiningBlock(pos)) {
                    if (this.isValidTarget(pos)) {
                        if (this.pending.size() < (Integer)this.queueLimitConfig.get()) {
                            this.pending.add(new BepMine.MiningData(pos.immutable(), direction, false, false, owner));
                        }
                    }
                }
            }
        }
    }

    public boolean cancelMining(Object owner) {
        if (owner == null) {
            return false;
        } else {
            boolean removed = this.pending.removeIf(datax -> datax.owner == owner);
            if (this.activeMine != null && this.activeMine.owner == owner) {
                BepMine.MiningData data = this.activeMine;
                this.activeMine = null;
                removed = true;
                if (data.started && this.mc.player != null && this.mc.getConnection() != null) {
                    this.sendAbort(data.pos);
                }
            }

            if (this.secondaryMine != null && this.secondaryMine.owner == owner) {
                this.reserveSecondary();
                removed = true;
            }

            if (this.rebreakOwner == owner) {
                this.clearRebreak();
                removed = true;
            }

            if (this.instaGraceOwner == owner) {
                this.instaGracePos = null;
                this.instaGraceOwner = null;
                this.instaGraceTicks = 0;
                removed = true;
            }

            if (removed
                && this.activeMine == null
                && this.secondaryMine == null
                && this.rebreakPos == null
                && this.instaGracePos == null
                && this.pending.isEmpty()) {
                SwapManager.getInstance().releaseNow(this);
                DeepSwapManager.getInstance().restoreNow(this);
                RotationUtils.getInstance().release(this);
            }

            return removed;
        }
    }

    public void setFarmTarget(BlockPos pos) {
        this.farmPos = pos == null ? null : pos.immutable();
    }

    public void notePlaced(BlockPos pos) {
        if (this.rebreakAirSeen && this.rebreakPos != null && this.rebreakPos.equals(pos)) {
            this.rebreakReplaceSeen = true;
        }
    }

    public void setNoSilkTouchBlock(Block block) {
        this.noSilkBlock = block;
    }

    public void setSilkTouchOnlyBlock(Block block) {
        this.silkOnlyBlock = block;
    }

    public String describeJob(BlockPos pos) {
        if (!this.canDelegateMining()) {
            return "BepMine is off or in DAMAGE mode";
        } else {
            StringBuilder out = new StringBuilder();
            if (this.activeMine != null && this.activeMine.pos.equals(pos)) {
                out.append(
                    this.activeMine.started
                        ? String.format("active, START sent %d ticks ago, progress %.2f", this.activeMine.ticksMined, this.activeMine.damage)
                        : "active, START not sent yet"
                );
            } else if (this.secondaryMine != null && this.secondaryMine.pos.equals(pos)) {
                out.append("waiting for the server's delayed destroy");
            } else if (this.rebreakPos != null && this.rebreakPos.equals(pos)) {
                out.append("broken once, re-break armed while the server's update is awaited");
            } else if (this.instaGraceTicks > 0 && pos.equals(this.instaGracePos)) {
                out.append("insta START sent, waiting for the server");
            } else {
                int index = 0;
                boolean queued = false;

                for (BepMine.MiningData data : this.pending) {
                    if (data.pos.equals(pos)) {
                        queued = true;
                        break;
                    }

                    index++;
                }

                out.append(
                    queued ? "queued at " + index + " behind " + (this.activeMine == null ? "nothing" : this.activeMine.pos.toShortString()) : "not queued"
                );
            }

            if (this.pendingAbort != null) {
                out.append(", an abort is waiting for a clean tick");
            }

            if (this.actionConflictTick()) {
                out.append(", an attack, use or command already went out this tick");
            }

            if (!this.startBudgetOk()) {
                out.append(", Grim's start-spacing budget is spent");
            }

            if (this.destroyDelayTicks > 0) {
                out.append(", break delay ").append(this.destroyDelayTicks);
            }

            if (this.toolStarved()) {
                out.append(", the tool slot is held by a combat session");
            }

            if (!this.digBudgetAvailable()) {
                out.append(", the dig packet budget is spent");
            }

            return out.toString();
        }
    }

    public boolean isMiningBlock(BlockPos pos) {
        if (this.isQueuedBlock(pos)) {
            return true;
        } else {
            return this.rebreakPos != null && this.rebreakPos.equals(pos) ? true : this.instaGraceTicks > 0 && pos.equals(this.instaGracePos);
        }
    }

    private boolean isQueuedBlock(BlockPos pos) {
        if (this.activeMine != null && this.activeMine.pos.equals(pos)) {
            return true;
        } else if (this.secondaryMine != null && this.secondaryMine.pos.equals(pos)) {
            return true;
        } else {
            for (BepMine.MiningData data : this.pending) {
                if (data.pos.equals(pos)) {
                    return true;
                }
            }

            return false;
        }
    }

    private BlockHitResult pierceQueued() {
        Vec3 from = this.mc.player.getEyePosition();
        Vec3 to = from.add(this.mc.player.getViewVector(1.0F).scale(this.miningReach()));
        ClipContext ctx = new ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.OUTLINE, Fluid.NONE, this.mc.player);
        return (BlockHitResult)BlockGetter.traverseBlocks(from, to, ctx, (c, p) -> {
            if (this.isQueuedBlock(p)) {
                return null;
            } else {
                BlockState state = this.mc.level.getBlockState(p);
                return state.isAir() ? null : this.mc.level.clipWithInteractionOverride(from, to, p, c.getBlockShape(state, this.mc.level, p), state);
            }
        }, c -> null);
    }

    private boolean isValidTarget(BlockPos pos) {
        return BepMineProgress.targetAllowed(
            isBreakableState(this.mc.level.getBlockState(pos)),
            this.inRange(pos),
            this.mc.level.getWorldBorder().isWithinBounds(pos),
            this.mc.gameMode == null || this.mc.player.blockActionRestricted(this.mc.level, pos, this.mc.gameMode.getPlayerMode())
        );
    }

    static boolean isBreakableState(BlockState state) {
        return !state.isAir()
            && !state.is(Blocks.WATER)
            && !state.is(Blocks.LAVA)
            && !state.is(Blocks.BUBBLE_COLUMN)
            && state.getDestroySpeed(null, null) >= 0.0F;
    }

    private boolean inRange(BlockPos pos) {
        double r = this.miningReach();
        return new AABB(pos).distanceToSqr(this.mc.player.getEyePosition()) <= r * r;
    }

    private double miningReach() {
        return BepMineProgress.reach((Double)this.rangeConfig.get(), this.mc.player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE));
    }

    private void noteStart(BlockPos pos) {
        this.noteStartSent(false);
        this.lastStartPos = pos;
        if (this.rebreakPos != null && !this.rebreakPos.equals(pos)) {
            this.clearRebreak();
        }
    }

    private void sendAbort(BlockPos pos) {
        if (this.rebreakPos != null && !this.rebreakPos.equals(pos)) {
            this.clearRebreak();
        }

        this.pendingAbort = pos.immutable();
    }

    public boolean needsMiningTickPacket() {
        if (!this.isActive() || this.modeConfig.get() != BepMine.SpeedmineMode.PACKET) {
            return false;
        } else if ((Boolean)this.instantConfig.get() && this.rebreakPos != null) {
            return true;
        } else if (this.swingConfig.get() != BepMine.SwingMode.NONE) {
            return false;
        } else {
            BepMine.MiningData mine = this.activeMine;
            return mine != null && mine.started;
        }
    }

    private void sendSwing() {
        switch ((BepMine.SwingMode)this.swingConfig.get()) {
            case FULL:
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                break;
            case PACKET:
                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            case NONE:
        }
    }

    private boolean maySendOwnedDig(Action action, BlockPos pos) {
        return action == Action.START_DESTROY_BLOCK ? MiningManager.get().beginPacket(this, pos) : MiningManager.get().owns(this, pos);
    }

    private boolean sendDig(Action action, BlockPos pos, Direction direction) {
        if (!this.maySendOwnedDig(action, pos)) {
            return false;
        } else {
            this.digPacketTimes.addLast(System.currentTimeMillis());
            if (action == Action.ABORT_DESTROY_BLOCK) {
                return this.sendOwnedDig(new ServerboundPlayerActionPacket(action, pos, direction));
            } else {
                this.lastDigSequence = GrimUtils.nextSequence();
                return this.sendOwnedDig(new ServerboundPlayerActionPacket(action, pos, direction, this.lastDigSequence));
            }
        }
    }

    private boolean sendOwnedDig(ServerboundPlayerActionPacket packet) {
        this.ownDig = packet;
        this.ownDigAccepted = false;

        boolean var2;
        try {
            this.mc.getConnection().send(packet);
            if (this.ownDigAccepted != (packet.getAction() == Action.START_DESTROY_BLOCK)) {
                MiningManager.get().endPacket(this, packet.getPos());
            }

            var2 = this.ownDigAccepted;
        } finally {
            this.ownDig = null;
        }

        return var2;
    }

    private boolean sendInstaBreak(BlockPos pos, Direction direction) {
        if (!this.maySendOwnedDig(Action.START_DESTROY_BLOCK, pos)) {
            return false;
        } else {
            this.digPacketTimes.addLast(System.currentTimeMillis());
            BlockStatePredictionHandler handler = this.mc.level.getBlockStatePredictionHandler();

            boolean var4;
            try {
                this.lastDigSequence = handler.startPredicting().currentSequence();
                if (this.sendOwnedDig(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK, pos, direction, this.lastDigSequence))) {
                    this.mc.gameMode.destroyBlock(pos);
                    MiningManager.get().endPacket(this, pos);
                    return true;
                }

                var4 = false;
            } finally {
                handler.close();
            }

            return var4;
        }
    }

    private boolean sendPredictedFinish(BlockPos pos, Direction direction) {
        if (!this.maySendOwnedDig(Action.STOP_DESTROY_BLOCK, pos)) {
            return false;
        } else {
            this.digPacketTimes.addLast(System.currentTimeMillis());
            BlockStatePredictionHandler handler = this.mc.level.getBlockStatePredictionHandler();

            boolean var4;
            try {
                this.lastDigSequence = handler.startPredicting().currentSequence();
                if (this.sendOwnedDig(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK, pos, direction, this.lastDigSequence))) {
                    this.mc.gameMode.destroyBlock(pos);
                    return true;
                }

                var4 = false;
            } finally {
                handler.close();
            }

            return var4;
        }
    }

    private boolean digBudgetAvailable() {
        long now = System.currentTimeMillis();

        while (!this.digPacketTimes.isEmpty() && now - this.digPacketTimes.peekFirst() > 1000L) {
            this.digPacketTimes.pollFirst();
        }

        return this.digPacketTimes.size() < 300;
    }

    private boolean ensureToolHeld(int slot) {
        return BepSettings.swapEnabled() && slot != -1
            ? SwapManager.getInstance().hold(this, slot, 10, this.silentSwap(), (Integer)this.swapReleaseDelayConfig.get())
            : true;
    }

    private boolean silentSwap() {
        return BepSettings.silentSwap();
    }

    private boolean toolStarved() {
        SwapManager swap = SwapManager.getInstance();
        return swap.isForeignSession(this, 10) || swap.isBorrowing(this);
    }

    private boolean holdOrPulseDigSlot(BlockState state, BlockPos pos, int elapsedTicks, float requiredProgress) {
        if (!BepSettings.swapEnabled()) {
            return !this.attributeLagging(this.heldTool(), state, pos, elapsedTicks, requiredProgress);
        } else {
            this.stageDeepTool(state);
            int slot = this.digSlot(state);
            SwapManager swap = SwapManager.getInstance();
            if (slot == -1) {
                slot = swap.referenceSlot();
            }

            boolean lagging = this.attributeLagging(this.mc.player.getInventory().getItem(slot), state, pos, elapsedTicks, requiredProgress);
            boolean held = this.toolStarved()
                ? swap.pulse(this, slot, 10, lagging ? 2 : 1)
                : swap.hold(this, slot, 10, this.silentSwap(), (Integer)this.swapReleaseDelayConfig.get());
            return held && !lagging;
        }
    }

    private boolean attributeLagging(ItemStack stack, BlockState state, BlockPos pos, int elapsedTicks, float required) {
        if (required <= 0.0F) {
            return false;
        } else {
            float ticks = elapsedTicks + 1;
            return ticks * this.stackBreakingDelta(stack, state, pos, this.serverAttrEfficiency) < required
                && ticks * this.stackBreakingDelta(stack, state, pos, this.miningEfficiency(stack)) >= required;
        }
    }

    public float calcBlockBreakingDelta(BlockState state, BlockPos pos) {
        if (state.isAir()) {
            return 0.0F;
        } else if (!BepSettings.swapEnabled()) {
            return state.getDestroyProgress(this.mc.player, this.mc.level, pos);
        } else {
            float f = state.getDestroySpeed(this.mc.level, pos);
            if (f == -1.0F) {
                return 0.0F;
            } else {
                int i = this.canHarvest(state) ? 30 : 100;
                return this.getBlockBreakingSpeed(state) / f / i;
            }
        }
    }

    private float serverHeldBreakingDelta(BlockState state, BlockPos pos) {
        return this.stackBreakingDelta(this.heldTool(), state, pos, this.serverAttrEfficiency);
    }

    private ItemStack heldTool() {
        int slot = SwapManager.getInstance().getServerSlot();
        return slot >= 0 && slot < 9 ? this.mc.player.getInventory().getItem(slot) : this.mc.player.getMainHandItem();
    }

    private boolean serverSlotDesynced() {
        int slot = SwapManager.getInstance().getServerSlot();
        return slot >= 0 && slot != ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    private float stackBreakingDelta(ItemStack stack, BlockState state, BlockPos pos, double efficiency) {
        float hardness = state.getDestroySpeed(this.mc.level, pos);
        if (hardness == -1.0F) {
            return 0.0F;
        } else {
            int i = this.canStackHarvest(stack, state) ? 30 : 100;
            return this.stackBreakingSpeed(stack, state, efficiency) / hardness / i;
        }
    }

    private float grimSampledBreakingDelta(BlockState state, BlockPos pos) {
        float hardness = state.getDestroySpeed(this.mc.level, pos);
        if (hardness == -1.0F) {
            return 0.0F;
        } else {
            ItemStack stack = this.heldTool();
            int i = this.canStackHarvest(stack, state) ? 30 : 100;
            return this.stackBreakingSpeed(stack, state, this.grimAttrEfficiency) / hardness / i;
        }
    }

    private void sampleServerHeldEfficiency() {
        long now = System.currentTimeMillis();
        double efficiency = this.miningEfficiency(this.heldTool());
        this.serverAttrEfficiency = efficiency;
        this.effSamples.addLast(new BepMine.EffSample(now, efficiency));
        long windowStart = now - this.attrWindowMs();

        while (this.effSamples.size() > 1) {
            BepMine.EffSample head = this.effSamples.pollFirst();
            if (this.effSamples.peekFirst().ms() > windowStart) {
                this.effSamples.addFirst(head);
                break;
            }
        }

        double min = efficiency;

        for (BepMine.EffSample sample : this.effSamples) {
            min = Math.min(min, sample.efficiency());
        }

        this.grimAttrEfficiency = min;
    }

    private long attrWindowMs() {
        int latency = PingTracker.get().latencyOr(200);

        return latency * 3L / 2L + 200L;
    }

    private int effLevel(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        } else {
            for (Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
                if (((Holder)entry.getKey()).is(Enchantments.EFFICIENCY)) {
                    return entry.getIntValue();
                }
            }

            return 0;
        }
    }

    private float getBlockBreakingSpeed(BlockState block) {
        int tool = this.getBestTool(block);
        return this.stackBreakingSpeed(this.mc.player.getInventory().getItem(tool), block);
    }

    private float stackBreakingSpeed(ItemStack stack, BlockState block) {
        return this.stackBreakingSpeed(stack, block, this.miningEfficiency(stack));
    }

    private float stackBreakingSpeed(ItemStack stack, BlockState block, double efficiency) {
        float f = BepMineProgress.speedWithEfficiency(stack.getDestroySpeed(block), efficiency);
        if (MobEffectUtil.hasDigSpeed(this.mc.player)) {
            f *= 1.0F + (MobEffectUtil.getDigSpeedAmplification(this.mc.player) + 1) * 0.2F;
        }

        if (this.mc.player.hasEffect(MobEffects.MINING_FATIGUE)) {
            float g = switch (this.mc.player.getEffect(MobEffects.MINING_FATIGUE).getAmplifier()) {
                case 0 -> 0.3F;
                case 1 -> 0.09F;
                case 2 -> 0.0027F;
                default -> 8.1E-4F;
            };
            f *= g;
        }

        f *= (float)this.mc.player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
        if (this.mc.player.isEyeInFluid(FluidTags.WATER)) {
            f *= (float)this.mc.player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        }

        if (!this.mc.player.onGround()) {
            f /= 5.0F;
        }

        return f;
    }

    private double miningEfficiency(ItemStack stack) {
        AttributeInstance attribute = this.mc.player.getAttribute(Attributes.MINING_EFFICIENCY);
        if (attribute == null) {
            return 0.0;
        } else {
            Set<Identifier> handIds = this.efficiencyHandIds;
            List<AttributeModifier> stackModifiers = this.efficiencyStackModifiers;
            handIds.clear();
            stackModifiers.clear();
            this.mc.player.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, this.efficiencyHandModifier);
            this.heldTool().forEachModifier(EquipmentSlot.MAINHAND, this.efficiencyHandModifier);
            if (!stack.isEmpty() && (!stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage())) {
                stack.forEachModifier(EquipmentSlot.MAINHAND, this.efficiencyStackModifier);
            }

            return BepMineProgress.efficiency(attribute, handIds, stackModifiers);
        }
    }

    private boolean canHarvest(BlockState state) {
        if (state.requiresCorrectToolForDrops()) {
            int tool = this.getBestTool(state);
            return this.mc.player.getInventory().getItem(tool).isCorrectToolForDrops(state);
        } else {
            return true;
        }
    }

    private int referenceSlot() {
        return SwapManager.getInstance().referenceSlot();
    }

    private int getBestTool(BlockState state) {
        int bestSlot = this.bestToolSlot(state);
        return bestSlot == -1 ? this.referenceSlot() : bestSlot;
    }

    private int digSlot(BlockState state) {
        int best = this.bestToolSlot(state);
        if (best != -1) {
            return best;
        } else {
            int staged = DeepSwapManager.getInstance().stagedSlot(this);
            if (staged != -1
                && (
                    this.silkOnlyBlock == null
                        || !state.is(this.silkOnlyBlock)
                        || this.isSilkTouch(this.mc.player.getInventory().getItem(staged))
                )) {
                int reference = this.referenceSlot();
                return this.bestToolIn(state, reference, reference + 1, staged) == -1 ? staged : -1;
            } else {
                return -1;
            }
        }
    }

    private int deepToolSlot(BlockState state) {
        if (!BepSettings.deepSwap()) {
            return -1;
        } else {
            int hotbarBest = this.bestToolSlot(state);
            return this.bestToolIn(state, 9, 36, hotbarBest == -1 ? this.referenceSlot() : hotbarBest);
        }
    }

    private void stageDeepTool(BlockState state) {
        int deep = this.deepToolSlot(state);
        if (deep != -1) {
            DeepSwapManager.getInstance()
                .stage(this, deep, 10, (Integer)this.swapReleaseDelayConfig.get(), (Boolean)this.altSettleConfig.get(), this.cheapToolSlot(state));
        }
    }

    private int cheapToolSlot(BlockState state) {
        for (int i = 8; i >= 0; i--) {
            if (this.mc.player.getInventory().getItem(i).getDestroySpeed(state) > 1.0F) {
                return i;
            }
        }

        return -1;
    }

    private int bestToolSlot(BlockState state) {
        return this.bestToolIn(state, 0, 9, this.referenceSlot());
    }

    private int bestToolIn(BlockState state, int from, int to, int baseline) {
        boolean barSilk = this.noSilkBlock != null && state.is(this.noSilkBlock);
        boolean needSilk = this.silkOnlyBlock != null && state.is(this.silkOnlyBlock);
        ItemStack best = this.mc.player.getInventory().getItem(baseline);
        boolean baselineBarred = barSilk && this.isSilkTouch(best) || needSilk && !this.isSilkTouch(best);
        float bestSpeed = baselineBarred ? -1.0F : this.toolSpeed(best, state);
        boolean bestHarvest = !baselineBarred && this.canStackHarvest(best, state);
        int bestSlot = -1;

        for (int i = from; i < to; i++) {
            if (i != baseline) {
                ItemStack stack = this.mc.player.getInventory().getItem(i);
                if ((!barSilk || !this.isSilkTouch(stack)) && (!needSilk || this.isSilkTouch(stack))) {
                    float speed = this.toolSpeed(stack, state);
                    boolean harvest = this.canStackHarvest(stack, state);
                    if (harvest && !bestHarvest || harvest == bestHarvest && speed > bestSpeed) {
                        bestHarvest = harvest;
                        bestSpeed = speed;
                        bestSlot = i;
                    }
                }
            }
        }

        return bestSlot;
    }

    private float toolSpeed(ItemStack stack, BlockState state) {
        float speed = stack.getDestroySpeed(state);
        int efficiency = this.effLevel(stack);
        if (speed > 1.0F && efficiency > 0 && !stack.isEmpty()) {
            speed += efficiency * efficiency + 1;
        }

        return speed;
    }

    private boolean isSilkTouch(ItemStack stack) {
        return !stack.isEmpty() && Utils.hasEnchantment(stack, Enchantments.SILK_TOUCH);
    }

    private boolean canStackHarvest(ItemStack stack, BlockState state) {
        return !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
    }

    private static float[] getRotationsTo(Vec3 src, Vec3 dest) {
        float yaw = (float)(Math.toDegrees(Math.atan2(dest.subtract(src).z, dest.subtract(src).x)) - 90.0);
        float pitch = (float)Math.toDegrees(
            -Math.atan2(dest.subtract(src).y, Math.hypot(dest.subtract(src).x, dest.subtract(src).z))
        );
        return new float[]{Mth.wrapDegrees(yaw), Mth.wrapDegrees(pitch)};
    }

    private Player getClosestEnemy() {
        if (this.mc.level != null && this.mc.player != null) {
            Player closest = null;
            double closestDist = (Double)this.enemyRange.get() * (Double)this.enemyRange.get();

            for (Player player : this.mc.level.players()) {
                if (player != this.mc.player && !player.isSpectator() && !player.isDeadOrDying() && !Friends.get().isFriend(player)) {
                    double dist = this.mc.player.distanceToSqr(player);
                    if (dist < closestDist) {
                        closestDist = dist;
                        closest = player;
                    }
                }
            }

            return closest;
        } else {
            return null;
        }
    }

    private BlockPos findBestEnemyBlock(Player enemy) {
        if (enemy == null) {
            return null;
        } else {
            BlockPos enemyPos = enemy.blockPosition();
            BlockState feetState = this.mc.level.getBlockState(enemyPos);
            if (!feetState.isAir()
                && feetState.getDestroySpeed(this.mc.level, enemyPos) != -1.0F
                && this.inRange(enemyPos)
                && !this.isMiningBlock(enemyPos)
                && this.isResistantBlock(feetState)
                && !this.isOwnSurroundBlock(enemyPos)) {
                return enemyPos;
            } else {
                List<BlockPos> surroundBlocks = new ArrayList<>();
                surroundBlocks.add(enemyPos.north());
                surroundBlocks.add(enemyPos.south());
                surroundBlocks.add(enemyPos.east());
                surroundBlocks.add(enemyPos.west());
                BlockPos bestSurround = this.findBestBlock(surroundBlocks);
                if (bestSurround != null) {
                    return bestSurround;
                } else {
                    if ((Boolean)this.targetHead.get()) {
                        BlockPos aboveHead = enemyPos.above(2);
                        BlockState aboveState = this.mc.level.getBlockState(aboveHead);
                        if (!aboveState.isAir()
                            && aboveState.getDestroySpeed(this.mc.level, aboveHead) != -1.0F
                            && this.inRange(aboveHead)
                            && !this.isMiningBlock(aboveHead)
                            && this.isResistantBlock(aboveState)
                            && !this.isOwnSurroundBlock(aboveHead)) {
                            return aboveHead;
                        }
                    }

                    return null;
                }
            }
        }
    }

    private BlockPos findBestBlock(List<BlockPos> positions) {
        BlockPos bestBlock = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : positions) {
            if (this.inRange(pos)) {
                BlockState state = this.mc.level.getBlockState(pos);
                if (!state.isAir()
                    && state.getDestroySpeed(this.mc.level, pos) != -1.0F
                    && !this.isMiningBlock(pos)
                    && !this.isOwnSurroundBlock(pos)
                    && this.isResistantBlock(state)) {
                    double dist = GrimUtils.closestEyeDistanceSqTo(this.mc.player, new AABB(pos));
                    if (dist < bestDist) {
                        bestDist = dist;
                        bestBlock = pos;
                    }
                }
            }
        }

        return bestBlock;
    }

    private BlockPos getAntiCrawlBlock() {
        if (this.mc.player != null && this.mc.level != null) {
            BlockPos playerPos = this.mc.player.blockPosition();
            BlockPos blockAbove = playerPos.above();
            BlockState state = this.mc.level.getBlockState(blockAbove);
            return !state.isAir()
                    && state.getDestroySpeed(this.mc.level, blockAbove) != -1.0F
                    && !state.is(Blocks.BEDROCK)
                    && !state.is(Blocks.REINFORCED_DEEPSLATE)
                    && !state.is(Blocks.BARRIER)
                    && this.inRange(blockAbove)
                ? blockAbove
                : null;
        } else {
            return null;
        }
    }

    private boolean isOwnSurroundBlock(BlockPos pos) {
        BlockPos playerPos = this.mc.player.blockPosition();
        return !pos.equals(playerPos.north())
                && !pos.equals(playerPos.south())
                && !pos.equals(playerPos.east())
                && !pos.equals(playerPos.west())
            ? pos.equals(playerPos.above()) || pos.equals(playerPos.above(2))
            : true;
    }

    private boolean isResistantBlock(BlockState state) {
        return !state.is(Blocks.BEDROCK)
                && !state.is(Blocks.REINFORCED_DEEPSLATE)
                && !state.is(Blocks.BARRIER)
                && !state.is(Blocks.COMMAND_BLOCK)
                && !state.is(Blocks.STRUCTURE_BLOCK)
            ? state.is(Blocks.OBSIDIAN)
                || state.is(Blocks.CRYING_OBSIDIAN)
                || state.is(Blocks.ENDER_CHEST)
                || state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(Blocks.RESPAWN_ANCHOR)
            : false;
    }

    private boolean sentAimHitsBlock(BlockPos pos) {
        return GrimUtils.sentAimHitsBlock(pos);
    }

    private Vec3 aimPointIn(BlockPos pos) {
        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 camDir = RotationUtils.getRotationVector(this.mc.player.getXRot(), this.mc.player.getYRot());
        AABB box = new AABB(pos).deflate(0.15);
        double t = Mth.clamp(box.getCenter().subtract(eye).dot(camDir), 0.0, this.mc.player.blockInteractionRange());
        Vec3 p = eye.add(camDir.scale(t));
        return new Vec3(
            Mth.clamp(p.x, box.minX, box.maxX),
            Mth.clamp(p.y, box.minY, box.maxY),
            Mth.clamp(p.z, box.minZ, box.maxZ)
        );
    }

    private void assertMiningAim(BlockPos pos) {
        float[] rotations = getRotationsTo(this.mc.player.getEyePosition(), this.aimPointIn(pos));
        RotationUtils.getInstance().setRotationSilent(this, 10, rotations[0], rotations[1], BepSettings.aimTurnSpeed());
    }

    private boolean canSpoofAim() {
        return !this.mc.player.isFallFlying() && !this.mc.player.isSwimming() && !this.mc.player.isPassenger();
    }

    static boolean aimGateHolds(boolean rotate, boolean canSpoof, boolean rayHits, int alignTicks, int timeout) {
        return rotate && canSpoof && !rayHits && alignTicks < timeout;
    }

    private Direction getInteractDirection(BlockPos pos) {
        Vec3 eyePos = this.mc.player.getEyePosition();
        Vec3 posVec = Vec3.atCenterOf(pos);
        // Every direction has a dot > -1 for a finite eye position, but a player exactly on the
        // block centre would tie at -1: default to UP so the packet never carries a null face.
        Direction bestDir = Direction.UP;
        double bestDot = -1.0;

        for (Direction dir : Direction.values()) {
            Vec3 dirVec = Vec3.atLowerCornerOf(dir.getUnitVec3i());
            double dot = eyePos.subtract(posVec).normalize().dot(dirVec);
            if (dot > bestDot) {
                bestDot = dot;
                bestDir = dir;
            }
        }

        return bestDir;
    }

    record DelayedDestroyReservation(BlockPos pos, long expiresMs) {
        static final long MAX_AGE_MS = 30000L;

        DelayedDestroyReservation(BlockPos pos, long expiresMs) {
            pos = pos.immutable();
            this.pos = pos;
            this.expiresMs = expiresMs;
        }

        DelayedDestroyReservation(BlockPos pos) {
            this(pos, System.currentTimeMillis() + 30000L);
        }

        boolean isPending(BlockState state) {
            return !state.isAir();
        }

        boolean expired(long nowMs) {
            return nowMs >= this.expiresMs;
        }
    }

    private record EffSample(long ms, double efficiency) {
    }

    private record BypassTarget(BlockPos pos, int slot) {
    }

    private static final class FadeEntry {
        private BepMine.MiningData data;
        private final FadeAnimator fade = new FadeAnimator();

        private FadeEntry(BepMine.MiningData data) {
            this.data = data;
        }
    }

    public static enum GrimBypass {
        AUTO,
        ALWAYS,
        OFF;

        private GrimBypass() {
        }
    }

    private final class MiningConnection {
        private MiningConnection() {
        }

        @EventHandler(
            priority = 100
        )
        private void onTick(Pre event) {
            BepMine.this.inTickHead = true;
            BepMine.this.wire.tickStarted();
            boolean connectionChanged = BepMine.this.grimConnection != BepMine.this.mc.getConnection();
            if (connectionChanged
                || BepMine.this.miningLevel != BepMine.this.mc.level
                || BepMine.this.miningPlayer != BepMine.this.mc.player
                || BepMine.this.mc.player != null && BepMine.this.mc.player.isDeadOrDying()) {
                BepMine.this.resetState();
                if (connectionChanged) {
                    BepMine.this.resetGrimMirrors();
                } else {
                    BepMine.this.resetLevelMirrors();
                }

                BepMine.this.pendingAbort = null;
                BepMine.this.foreignDig = false;
                BepMine.this.wire.reset();
                BepMine.this.grimConnection = BepMine.this.mc.getConnection();
                BepMine.this.miningLevel = BepMine.this.mc.level;
                BepMine.this.miningPlayer = BepMine.this.mc.player;
                SwapManager.getInstance().releaseNow(BepMine.this);
                DeepSwapManager.getInstance().restoreNow(BepMine.this);
                RotationUtils.getInstance().release(BepMine.this);
            }

            if (BepMine.this.mc.player != null
                && BepMine.this.mc.level != null
                && BepMine.this.mc.getConnection() != null
                && !BepMine.this.mc.player.isDeadOrDying()) {
                if (BepMine.this.pendingAbort != null && !MiningManager.get().owns(BepMine.this, BepMine.this.pendingAbort)) {
                    BepMine.this.pendingAbort = null;
                }

                if (BepMine.this.pendingAbort != null
                    && !BepMine.this.mc.player.isUsingItem()
                    && !BepMine.this.actionConflictTick()
                    && !BepMine.this.wire.digSent()
                    && BepMine.this.sendDig(Action.ABORT_DESTROY_BLOCK, BepMine.this.pendingAbort, Direction.DOWN)) {
                    BepMine.this.pendingAbort = null;
                }
            }
        }

        @EventHandler
        private void onSent(Sent event) {
            if (event.packet instanceof ServerboundAcceptTeleportationPacket
                || event.packet instanceof ServerboundMovePlayerPacket
                || event.packet instanceof ServerboundClientTickEndPacket
                || event.packet instanceof ServerboundPlayerActionPacket) {
                if (!BepMine.this.mc.isSameThread()) {
                    BepMine.this.mc.execute(() -> this.onSent(event));
                } else if (BepMine.this.mc.getConnection() != null && event.connection == BepMine.this.mc.getConnection().getConnection()) {
                    if (event.packet instanceof ServerboundAcceptTeleportationPacket) {
                        BepMine.this.wire.teleportAccepted();
                    } else if (event.packet instanceof ServerboundMovePlayerPacket) {
                        BepMine.this.wire.movementSent();
                        BepMine.this.inTickHead = false;
                    } else if (event.packet instanceof ServerboundClientTickEndPacket) {
                        BepMine.this.wire.tickEndSent();
                        BepMine.this.inTickHead = false;
                    } else if (event.packet instanceof ServerboundPlayerActionPacket packet) {
                        switch (packet.getAction()) {
                            case START_DESTROY_BLOCK:
                            case STOP_DESTROY_BLOCK:
                            case ABORT_DESTROY_BLOCK:
                                BepMine.this.wire.digDispatched();
                                if (event.packet == BepMine.this.ownDig) {
                                    BepMine.this.ownDigAccepted = true;
                                } else {
                                    BepMine.this.foreignDig = true;
                                    BepMine.this.pendingAbort = null;
                                    MiningManager.get().releaseOwner(BepMine.this);
                                    BepMine.this.parkTiming();
                                    BepMine.this.delayBalanceMirror = 1000.0;
                                    BepMine.this.breakBalanceMirror = 1000.0;
                                }
                        }
                    }
                }
            }
        }

        @EventHandler(
            priority = -200
        )
        private void onPost(Post event) {
            BepMine.this.inTickHead = false;
            BepMine.this.wire.tickFinished();
            if (BepMine.this.mc.player != null && BepMine.this.mc.level != null && BepMine.this.mc.getConnection() != null) {
                BepMine.this.sampleServerHeldEfficiency();
            }
        }

        @EventHandler(
            priority = -200
        )
        private void onReceive(Receive event) {
            if (BepMine.this.isActive() || BepMine.this.cancelledSecondary != null) {
                BepMine.this.onPacketReceive(event);
            }
        }

        @EventHandler
        private void onLeft(GameLeftEvent event) {
            BepMine.this.onGameLeft(event);
        }
    }

    public class MiningData {
        private final BlockPos pos;
        private final Object owner;
        private Direction direction;
        private final boolean autoTarget;
        private final boolean manualFace;
        private Block minedBlock;
        private float lastDamage;
        private float damage;
        private volatile boolean started;
        private int alignTicks;
        private int heldTicks;
        private int ticksMined;
        private float grimMaxDelta;
        private boolean fastStart;
        private int graceTicks;
        private boolean serverAirSeen;
        private float swapPoint;

        public MiningData(BlockPos pos, Direction direction, boolean autoTarget, boolean manualFace) {
            this(pos, direction, autoTarget, manualFace, null);
        }

        private MiningData(BlockPos pos, Direction direction, boolean autoTarget, boolean manualFace, Object owner) {
            this.pos = pos;
            this.owner = owner;
            this.direction = direction;
            this.autoTarget = autoTarget;
            this.manualFace = manualFace;
            this.swapPoint = BepMine.this.rollSwapPoint();
        }

        public BlockState getState() {
            return BepMine.this.mc.level.getBlockState(this.pos);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            } else if (o != null && this.getClass() == o.getClass()) {
                BepMine.MiningData that = (BepMine.MiningData)o;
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

    public static enum SpeedmineMode {
        PACKET,
        DAMAGE;

        private SpeedmineMode() {
        }
    }

    public static enum SwingMode {
        FULL,
        PACKET,
        NONE;

        private SwingMode() {
        }
    }

    static final class WireWindow {
        private boolean inTick;
        private boolean teleportAnswer;
        private boolean movement;
        private boolean digSent;

        WireWindow() {
        }

        void tickStarted() {
            this.inTick = true;
        }

        void tickFinished() {
            this.inTick = false;
        }

        void teleportAccepted() {
            this.teleportAnswer = true;
        }

        void movementSent() {
            boolean boundary = this.inTick && !this.teleportAnswer;
            this.teleportAnswer = false;
            this.movement = true;
            if (boundary) {
                this.digSent = false;
            }
        }

        void tickEndSent() {
            if (!this.movement) {
                this.digSent = false;
            }

            this.movement = false;
        }

        void digDispatched() {
            this.digSent = true;
        }

        boolean digSent() {
            return this.digSent;
        }

        void reset() {
            this.teleportAnswer = this.movement = this.digSent = false;
        }
    }
    private final BiConsumer<Holder<Attribute>, AttributeModifier> efficiencyHandModifier = (holder, modifier) -> {
        if (holder.is(Attributes.MINING_EFFICIENCY)) {
            this.efficiencyHandIds.add(modifier.id());
        }
    };
    private final BiConsumer<Holder<Attribute>, AttributeModifier> efficiencyStackModifier = (holder, modifier) -> {
        if (holder.is(Attributes.MINING_EFFICIENCY)) {
            this.efficiencyStackModifiers.add(modifier);
        }
    };

}
