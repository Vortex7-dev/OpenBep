package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.Lang;
import bep.hax.util.MapUtil;
import bep.hax.util.MsgUtil;
import bep.hax.util.Utils;
import bep.hax.util.XaeroWaypointManager;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.BlockUpdateEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.Renderer2D;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Join;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class VanityESP extends Module {
    private final SettingGroup sgFeatures = this.settings.getDefaultGroup();
    private final SettingGroup sgMapFrames = this.settings.createGroup("Map Frames");
    private final SettingGroup sgBanners = this.settings.createGroup("Banners");
    private final SettingGroup sgShulkerFrames = this.settings.createGroup("Shulker Frames");
    private final SettingGroup sgOminousVaults = this.settings.createGroup("Ominous Vaults");
    private final SettingGroup sgTreasure = this.settings.createGroup("Buried Treasure");
    private final SettingGroup sgEnderman = this.settings.createGroup("Enderman");
    private final SettingGroup sgXPOrbs = this.settings.createGroup("XP Orbs");
    private final SettingGroup sgStackedEntities = this.settings.createGroup("Stacked Entities");
    private final SettingGroup sgDroppedItems = this.settings.createGroup("Dropped Items");
    private final Setting<Boolean> highlightMapFrames = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("map-frames")).description("Highlights item frames containing maps.")).defaultValue(true)).build()
        );
    private final Setting<Boolean> highlightBanners = this.sgFeatures
        .add(((Builder)((Builder)((Builder)new Builder().name("banners")).description("Highlights banners.")).defaultValue(true)).build());
    private final Setting<Boolean> highlightShulkerFrames = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("shulker-frames")).description("Highlights item frames containing shulker boxes."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> highlightOminousVaults = this.sgFeatures
        .add(((Builder)((Builder)((Builder)new Builder().name("ominous-vaults")).description("Highlights ominous vaults.")).defaultValue(true)).build());
    private final Setting<Boolean> highlightTreasure = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("buried-treasure")).description("Highlights buried treasure chests.")).defaultValue(true)).build()
        );
    private final Setting<Boolean> highlightEndermanHolding = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("enderman-holding-blocks")).description("Highlights endermen that are holding blocks."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> highlightXPOrbs = this.sgFeatures
        .add(((Builder)((Builder)((Builder)new Builder().name("xp-orbs")).description("Highlights experience orbs.")).defaultValue(true)).build());
    private final Setting<Boolean> highlightStackedEntities = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("stacked-entities"))
                        .description("Highlights and notifies about stacked minecarts with chests/hoppers and other entities that can hold items."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> highlightDroppedItems = this.sgFeatures
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("dropped-items")).description("Highlights item stacks lying on the ground.")).defaultValue(false))
                .build()
        );
    private final Setting<SettingColor> mapFillColor = this.sgMapFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for map frames."))
                    .defaultValue(new SettingColor(255, 255, 0, 50))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<SettingColor> mapOutlineColor = this.sgMapFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for map frames."))
                    .defaultValue(new SettingColor(255, 255, 0, 255))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<Boolean> mapRenderFill = this.sgMapFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of map frames.")).defaultValue(false))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<Boolean> mapRenderOutline = this.sgMapFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of map frames.")).defaultValue(true))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<Boolean> mapRenderTracer = this.sgMapFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to map frames.")).defaultValue(false))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<SettingColor> mapTracerColor = this.sgMapFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for map frames."))
                    .defaultValue(new SettingColor(255, 255, 0, 125))
                    .visible(this.highlightMapFrames::get))
                .build()
        );
    private final Setting<SettingColor> bannerFillColor = this.sgBanners
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for banners."))
                    .defaultValue(new SettingColor(255, 0, 0, 50))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<SettingColor> bannerOutlineColor = this.sgBanners
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for banners."))
                    .defaultValue(new SettingColor(255, 0, 0, 255))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<Boolean> bannerRenderFill = this.sgBanners
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of banners.")).defaultValue(true))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<Boolean> bannerRenderOutline = this.sgBanners
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of banners.")).defaultValue(true))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<Boolean> bannerRenderTracer = this.sgBanners
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to banners.")).defaultValue(false))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<SettingColor> bannerTracerColor = this.sgBanners
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for banners."))
                    .defaultValue(new SettingColor(255, 0, 0, 125))
                    .visible(this.highlightBanners::get))
                .build()
        );
    private final Setting<SettingColor> shulkerFillColor = this.sgShulkerFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for shulker frames."))
                    .defaultValue(new SettingColor(152, 98, 43, 50))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<SettingColor> shulkerOutlineColor = this.sgShulkerFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for shulker frames."))
                    .defaultValue(new SettingColor(85, 43, 19, 255))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<SettingColor> shulkerTracerColor = this.sgShulkerFrames
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for shulker frames."))
                    .defaultValue(new SettingColor(166, 150, 101, 255))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<Boolean> shulkerRenderFill = this.sgShulkerFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of shulker frames.")).defaultValue(true))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<Boolean> shulkerRenderOutline = this.sgShulkerFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of shulker frames.")).defaultValue(true))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<Boolean> shulkerRenderTracer = this.sgShulkerFrames
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to shulker frames.")).defaultValue(false))
                    .visible(this.highlightShulkerFrames::get))
                .build()
        );
    private final Setting<SettingColor> vaultFillColor = this.sgOminousVaults
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for ominous vaults."))
                    .defaultValue(new SettingColor(0, 120, 120, 50))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<SettingColor> vaultOutlineColor = this.sgOminousVaults
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for ominous vaults."))
                    .defaultValue(new SettingColor(31, 161, 159, 255))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<SettingColor> vaultTracerColor = this.sgOminousVaults
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for ominous vaults."))
                    .defaultValue(new SettingColor(40, 200, 195, 255))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<Boolean> vaultRenderFill = this.sgOminousVaults
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of ominous vaults.")).defaultValue(true))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<Boolean> vaultRenderOutline = this.sgOminousVaults
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of ominous vaults.")).defaultValue(true))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<Boolean> vaultRenderTracer = this.sgOminousVaults
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to ominous vaults.")).defaultValue(false))
                    .visible(this.highlightOminousVaults::get))
                .build()
        );
    private final Setting<Boolean> treasureChat = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chat-notification")).description("Notify with a chat message.")).defaultValue(true))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<Boolean> treasureCoords = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("show-coords")).description("Display chest coordinates in chat notifications."))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.highlightTreasure.get() && (Boolean)this.treasureChat.get()))
                .build()
        );
    private final Setting<Boolean> treasureWaypoints = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("add-waypoints")).description("Adds waypoints to your Xaeros map for treasure chests."))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.highlightTreasure.get() && Utils.XAERO_AVAILABLE))
                .build()
        );
    private final Setting<Boolean> treasureTempWaypoints = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("temporary-waypoints"))
                            .description("Temporary waypoints are removed when you disconnect."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.highlightTreasure.get() && Utils.XAERO_AVAILABLE && (Boolean)this.treasureWaypoints.get()))
                .build()
        );
    private final Setting<Boolean> treasureSound = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("sound-notification")).description("Notify with sound.")).defaultValue(true))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<Double> treasureVolume = this.sgTreasure
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("volume"))
                    .min(0.0)
                    .max(10.0)
                    .sliderMin(0.0)
                    .sliderMax(5.0)
                    .defaultValue(1.0)
                    .visible(() -> (Boolean)this.highlightTreasure.get() && (Boolean)this.treasureSound.get()))
                .build()
        );
    private final Setting<SettingColor> treasureFillColor = this.sgTreasure
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for treasure chests."))
                    .defaultValue(new SettingColor(147, 233, 190, 25))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<SettingColor> treasureOutlineColor = this.sgTreasure
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for treasure chests."))
                    .defaultValue(new SettingColor(147, 233, 190, 255))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<SettingColor> treasureTracerColor = this.sgTreasure
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for treasure chests."))
                    .defaultValue(new SettingColor(147, 233, 190, 125))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<Boolean> treasureRenderFill = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of treasure chests.")).defaultValue(true))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<Boolean> treasureRenderOutline = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of treasure chests.")).defaultValue(true))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<Boolean> treasureRenderTracer = this.sgTreasure
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to treasure chests.")).defaultValue(true))
                    .visible(this.highlightTreasure::get))
                .build()
        );
    private final Setting<SettingColor> endermanFillColor = this.sgEnderman
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for endermen holding blocks."))
                    .defaultValue(new SettingColor(128, 0, 128, 50))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<SettingColor> endermanOutlineColor = this.sgEnderman
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for endermen holding blocks."))
                    .defaultValue(new SettingColor(200, 0, 200, 255))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<Boolean> endermanRenderFill = this.sgEnderman
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of endermen holding blocks."))
                        .defaultValue(true))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<Boolean> endermanRenderOutline = this.sgEnderman
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of endermen holding blocks."))
                        .defaultValue(true))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<Boolean> endermanRenderTracer = this.sgEnderman
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to endermen holding blocks.")).defaultValue(false))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<SettingColor> endermanTracerColor = this.sgEnderman
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for endermen holding blocks."))
                    .defaultValue(new SettingColor(200, 0, 200, 125))
                    .visible(this.highlightEndermanHolding::get))
                .build()
        );
    private final Setting<SettingColor> xpOrbFillColor = this.sgXPOrbs
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for XP orbs."))
                    .defaultValue(new SettingColor(0, 255, 0, 75))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<SettingColor> xpOrbOutlineColor = this.sgXPOrbs
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for XP orbs."))
                    .defaultValue(new SettingColor(0, 255, 0, 255))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<Boolean> xpOrbRenderFill = this.sgXPOrbs
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of XP orbs.")).defaultValue(true))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<Boolean> xpOrbRenderOutline = this.sgXPOrbs
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of XP orbs.")).defaultValue(true))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<Boolean> xpOrbRenderTracer = this.sgXPOrbs
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to XP orbs.")).defaultValue(false))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<SettingColor> xpOrbTracerColor = this.sgXPOrbs
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for XP orbs."))
                    .defaultValue(new SettingColor(0, 255, 0, 125))
                    .visible(this.highlightXPOrbs::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesChat = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chat-notification"))
                            .description("Notify with a chat message when stacked entities are detected."))
                        .defaultValue(true))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesCoords = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("show-coords")).description("Display coordinates in chat notifications."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.highlightStackedEntities.get() && (Boolean)this.stackedEntitiesChat.get()))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesSound = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("sound-notification"))
                            .description("Notify with sound when stacked entities are detected."))
                        .defaultValue(true))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Double> stackedEntitiesVolume = this.sgStackedEntities
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("volume"))
                    .min(0.0)
                    .max(10.0)
                    .sliderMin(0.0)
                    .sliderMax(5.0)
                    .defaultValue(1.0)
                    .visible(() -> (Boolean)this.highlightStackedEntities.get() && (Boolean)this.stackedEntitiesSound.get()))
                .build()
        );
    private final Setting<Integer> stackedEntitiesMinCount = this.sgStackedEntities
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-stacked-count"))
                            .description("Minimum number of entities stacked together to trigger detection."))
                        .min(2)
                        .defaultValue(2))
                    .sliderMin(2)
                    .sliderMax(10)
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesWaypoints = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("add-waypoints")).description("Adds waypoints to your Xaeros map for stacked entities."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.highlightStackedEntities.get() && Utils.XAERO_AVAILABLE))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesTempWaypoints = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("temporary-waypoints"))
                            .description("Temporary waypoints are removed when you disconnect."))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.highlightStackedEntities.get() && Utils.XAERO_AVAILABLE && (Boolean)this.stackedEntitiesWaypoints.get()))
                .build()
        );
    private final Setting<SettingColor> stackedEntitiesFillColor = this.sgStackedEntities
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for stacked entities."))
                    .defaultValue(new SettingColor(255, 165, 0, 75))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<SettingColor> stackedEntitiesOutlineColor = this.sgStackedEntities
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for stacked entities."))
                    .defaultValue(new SettingColor(255, 140, 0, 255))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesRenderFill = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of stacked entities.")).defaultValue(true))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesRenderOutline = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of stacked entities.")).defaultValue(true))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<Boolean> stackedEntitiesRenderTracer = this.sgStackedEntities
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to stacked entities.")).defaultValue(true))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<SettingColor> stackedEntitiesTracerColor = this.sgStackedEntities
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for stacked entities."))
                    .defaultValue(new SettingColor(255, 165, 0, 200))
                    .visible(this.highlightStackedEntities::get))
                .build()
        );
    private final Setting<VanityESP.ItemFilterMode> itemFilterMode = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("filter-mode"))
                            .description("Which dropped items to highlight."))
                        .defaultValue(VanityESP.ItemFilterMode.Whitelist))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<List<Item>> itemFilter = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
                            .name("items"))
                        .description("The items the filter applies to."))
                    .defaultValue(
                        new Item[]{
                            Items.NETHERITE_INGOT,
                            Items.NETHERITE_SCRAP,
                            Items.NETHERITE_BLOCK,
                            Items.ANCIENT_DEBRIS,
                            Items.ELYTRA,
                            Items.TOTEM_OF_UNDYING,
                            Items.NETHER_STAR,
                            Items.BEACON,
                            Items.ENCHANTED_GOLDEN_APPLE,
                            Items.SHULKER_BOX,
                            Items.DRAGON_EGG,
                            Items.END_CRYSTAL,
                            Items.DIAMOND_BLOCK,
                            Items.EXPERIENCE_BOTTLE
                        }
                    )
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && this.itemFilterMode.get() != VanityESP.ItemFilterMode.All))
                .build()
        );
    private final Setting<Integer> itemMinCount = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-stack-size"))
                            .description("Ignore stacks smaller than this."))
                        .min(1)
                        .max(64)
                        .sliderMin(1)
                        .sliderMax(64)
                        .defaultValue(1))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Integer> itemRange = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("range"))
                            .description("Maximum distance to highlight dropped items at."))
                        .min(1)
                        .max(512)
                        .sliderMin(8)
                        .sliderMax(256)
                        .defaultValue(128))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<VanityESP.ItemColorMode> itemColorMode = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                .name("color-mode"))
                            .description("Static uses the colors below as-is; Rarity and Distance replace their RGB and keep their alpha."))
                        .defaultValue(VanityESP.ItemColorMode.Rarity))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<SettingColor> itemFillColor = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("side-color"))
                        .description("Fill color for dropped items."))
                    .defaultValue(new SettingColor(0, 255, 170, 50))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<SettingColor> itemOutlineColor = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("line-color"))
                        .description("Outline color for dropped items."))
                    .defaultValue(new SettingColor(0, 255, 170, 255))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemRenderFill = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-sides")).description("Render sides of dropped items.")).defaultValue(false))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemRenderOutline = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("render-lines")).description("Render lines of dropped items.")).defaultValue(true))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemRenderTracer = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("tracers")).description("Add tracers to dropped items.")).defaultValue(false))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<SettingColor> itemTracerColor = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("tracer-color"))
                        .description("Tracer color for dropped items."))
                    .defaultValue(new SettingColor(0, 255, 170, 125))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemLabels = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("labels")).description("Draw the item name above each stack.")).defaultValue(true))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemLabelCount = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("label-count")).description("Append the stack size to the label.")).defaultValue(true))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<Integer> itemLabelRange = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("label-range"))
                            .description("Maximum distance to draw labels at."))
                        .min(1)
                        .max(256)
                        .sliderMin(8)
                        .sliderMax(128)
                        .defaultValue(64))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<Double> itemMergeRadius = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("merge-radius"))
                        .description("Stacks within this many blocks share one label. 0 labels every stack separately."))
                    .min(0.0)
                    .max(16.0)
                    .sliderMin(0.0)
                    .sliderMax(8.0)
                    .defaultValue(1.5)
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<Double> itemLabelScale = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("label-scale"))
                        .description("Size of the labels."))
                    .min(0.1)
                    .max(8.0)
                    .sliderMin(0.5)
                    .sliderMax(4.0)
                    .defaultValue(1.0)
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<SettingColor> itemLabelColor = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("label-color"))
                        .description("Text color for labels."))
                    .defaultValue(new SettingColor(0, 255, 170, 255))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<SettingColor> itemLabelBackground = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("label-background"))
                        .description("Background color for labels. Alpha 0 draws no background."))
                    .defaultValue(new SettingColor(0, 0, 0, 120))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get()))
                .build()
        );
    private final Setting<Boolean> itemChat = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chat-notification"))
                            .description("Notify with a chat message when a matching stack comes into range."))
                        .defaultValue(false))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Boolean> itemCoords = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("show-coords")).description("Display coordinates in chat notifications."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemChat.get()))
                .build()
        );
    private final Setting<Boolean> itemSound = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("sound-notification"))
                            .description("Notify with sound when a matching stack comes into range."))
                        .defaultValue(false))
                    .visible(this.highlightDroppedItems::get))
                .build()
        );
    private final Setting<Double> itemVolume = this.sgDroppedItems
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("volume"))
                    .min(0.0)
                    .max(10.0)
                    .sliderMin(0.0)
                    .sliderMax(5.0)
                    .defaultValue(1.0)
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemSound.get()))
                .build()
        );
    private final Setting<Boolean> itemWaypoints = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("add-waypoints")).description("Adds waypoints to your Xaeros map for matching stacks."))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && Utils.XAERO_AVAILABLE))
                .build()
        );
    private final Setting<Boolean> itemTempWaypoints = this.sgDroppedItems
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("temporary-waypoints"))
                            .description("Temporary waypoints are removed when you disconnect."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.highlightDroppedItems.get() && Utils.XAERO_AVAILABLE && (Boolean)this.itemWaypoints.get()))
                .build()
        );
    private final Set<BlockPos> ominousVaults = Collections.synchronizedSet(new HashSet<>());
    private final Map<ChunkPos, Set<BlockPos>> chunkVaults = new HashMap<>();
    private Set<ChunkPos> lastLoadedChunks = new HashSet<>();
    private long lastRecheckTime = 0L;
    private final int recheckIntervalMs = 4000;
    private final Map<ChunkPos, Integer> pendingChunks = new HashMap<>();
    private final Deque<ChunkPos> initialScanQueue = new ArrayDeque<>();
    private boolean initialScanActive = false;
    private int initialScanChunksPerTick = 0;
    private final Set<BlockPos> lootedTreasure = new HashSet<>();
    private final Set<BlockPos> notifiedTreasure = new LinkedHashSet<>();
    private final Map<BlockPos, Long> notifiedStackedEntities = new HashMap<>();
    private final List<List<Entity>> cachedStackedGroups = new ArrayList<>();
    private long lastStackedScanMs = 0L;
    private final List<Entity> shulkerFrameEntities = new ArrayList<>();
    private final List<Entity> endermanEntities = new ArrayList<>();
    private final List<Entity> xpOrbEntities = new ArrayList<>();
    private int lastVaultChunkX = Integer.MIN_VALUE;
    private int lastVaultChunkZ = Integer.MIN_VALUE;
    private int lastVaultChunkRadius = -1;
    private final List<AABB> bannerBoxes = new ArrayList<>();
    private int bannerScanTicks = 0;
    private int lastBannerChunkX = Integer.MIN_VALUE;
    private int lastBannerChunkZ = Integer.MIN_VALUE;
    private static final int MAX_VAULTS = 1000;
    private static final int MAX_TREASURE = 500;
    private static final int MAX_NOTIFIED_TREASURE = 100;
    private static final int BANNER_RESCAN_TICKS = 10;
    private static final long STACKED_NOTIFY_COOLDOWN_MS = 30000L;
    private final List<ItemEntity> droppedItems = new ArrayList<>();
    private final List<VanityESP.ItemCluster> itemClusters = new ArrayList<>();
    private final Map<Item, Integer> itemLabelCounts = new HashMap<>();
    private final Map<Integer, Long> notifiedDroppedItems = new HashMap<>();
    private final Vector3d itemLabelPos = new Vector3d();
    private final Color itemFillScratch = new Color();
    private final Color itemLineScratch = new Color();
    private final Color itemTracerScratch = new Color();
    private static final int MAX_DROPPED_ITEMS = 256;
    private static final long ITEM_NOTIFY_COOLDOWN_MS = 60000L;
    private static final int MAX_NOTIFIED_ITEMS = 512;

    public VanityESP() {
        super(Bep.HUNT_CATEGORY, "VanityESP", "Unified ESP for decorative items and special blocks.");
        ClientPlayConnectionEvents.JOIN
            .register(
                (handler, sender, client) -> {
                    XaeroWaypointManager.resetCategoryTracking("VanityESP");
                    if (this.mc.level != null && this.mc.player != null) {
                        this.initialScanQueue.clear();
                        int chunkRadius = (Integer)this.mc.options.renderDistance().get();
                        int totalChunks = (2 * chunkRadius + 1) * (2 * chunkRadius + 1);
                        int durationTicks = 70;
                        this.initialScanChunksPerTick = Math.max(1, (int)Math.ceil((double)totalChunks / durationTicks));

                        for (int cx = this.mc.player.chunkPosition().x() - chunkRadius;
                            cx <= this.mc.player.chunkPosition().x() + chunkRadius;
                            cx++
                        ) {
                            for (int cz = this.mc.player.chunkPosition().z() - chunkRadius;
                                cz <= this.mc.player.chunkPosition().z() + chunkRadius;
                                cz++
                            ) {
                                this.initialScanQueue.addLast(new ChunkPos(cx, cz));
                            }
                        }

                        this.initialScanActive = true;
                    }
                }
            );
    }

    public void onActivate() {
        if (this.mc.player != null && this.mc.level != null) {
            if ((Boolean)this.highlightTreasure.get()) {
                BlockPos pos = this.mc.player.blockPosition();
                int viewDistance = (Integer)this.mc.options.renderDistance().get();
                int startChunkX = pos.getX() - viewDistance * 16 >> 4;
                int endChunkX = pos.getX() + viewDistance * 16 >> 4;
                int startChunkZ = pos.getZ() - viewDistance * 16 >> 4;
                int endChunkZ = pos.getZ() + viewDistance * 16 >> 4;

                for (int x = startChunkX; x <= endChunkX; x++) {
                    for (int z = startChunkZ; z <= endChunkZ; z++) {
                        if (this.mc.level.getChunkSource().hasChunk(x, z)) {
                            LevelChunk chunk = this.mc.level.getChunk(x, z);
                            this.scanChunkForTreasure(chunk);
                        }
                    }
                }
            }
        }
    }

    public void onDeactivate() {
        this.notifiedTreasure.clear();
        this.lootedTreasure.clear();
        this.ominousVaults.clear();
        this.chunkVaults.clear();
        this.pendingChunks.clear();
        this.initialScanQueue.clear();
        this.lastLoadedChunks.clear();
        this.notifiedStackedEntities.clear();
        this.cachedStackedGroups.clear();
        this.droppedItems.clear();
        this.itemClusters.clear();
        this.notifiedDroppedItems.clear();
        this.shulkerFrameEntities.clear();
        this.endermanEntities.clear();
        this.xpOrbEntities.clear();
        this.bannerBoxes.clear();
        this.lastBannerChunkX = Integer.MIN_VALUE;
        this.lastBannerChunkZ = Integer.MIN_VALUE;
        this.lastVaultChunkX = Integer.MIN_VALUE;
        this.lastVaultChunkZ = Integer.MIN_VALUE;
        this.lastVaultChunkRadius = -1;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.level != null && this.mc.player != null) {
            this.updateBannerCache();
            this.updateEntityCaches();
            this.updateStackedEntities();
            this.notifyDroppedItems();
            if ((Boolean)this.highlightOminousVaults.get()) {
                if (this.initialScanActive) {
                    int processed = 0;
                    int minY0 = this.mc.level.getMinY();

                    for (int maxY0 = this.mc.level.getHeight();
                        processed < this.initialScanChunksPerTick && !this.initialScanQueue.isEmpty();
                        processed++
                    ) {
                        ChunkPos cp = this.initialScanQueue.pollFirst();
                        this.scanChunkForVaults(cp, minY0, maxY0);
                    }

                    if (this.initialScanQueue.isEmpty()) {
                        this.initialScanActive = false;
                    }
                }

                BlockPos playerPos = this.mc.player.blockPosition();
                int chunkRadius = (Integer)this.mc.options.renderDistance().get();
                int minY = this.mc.level.getMinY();
                int maxY = this.mc.level.getHeight();
                int playerChunkX = playerPos.getX() >> 4;
                int playerChunkZ = playerPos.getZ() >> 4;
                if (playerChunkX != this.lastVaultChunkX || playerChunkZ != this.lastVaultChunkZ || chunkRadius != this.lastVaultChunkRadius) {
                    this.lastVaultChunkX = playerChunkX;
                    this.lastVaultChunkZ = playerChunkZ;
                    this.lastVaultChunkRadius = chunkRadius;
                    Set<ChunkPos> currentChunks = new HashSet<>();

                    for (int cx = playerChunkX - chunkRadius; cx <= playerChunkX + chunkRadius; cx++) {
                        for (int cz = playerChunkZ - chunkRadius; cz <= playerChunkZ + chunkRadius; cz++) {
                            currentChunks.add(new ChunkPos(cx, cz));
                        }
                    }

                    Set<ChunkPos> newChunks = new HashSet<>(currentChunks);
                    newChunks.removeAll(this.lastLoadedChunks);
                    Set<ChunkPos> unloadedChunks = new HashSet<>(this.lastLoadedChunks);
                    unloadedChunks.removeAll(currentChunks);

                    for (ChunkPos chunkPos : unloadedChunks) {
                        Set<BlockPos> removed = this.chunkVaults.remove(chunkPos);
                        if (removed != null) {
                            this.ominousVaults.removeAll(removed);
                        }

                        this.pendingChunks.remove(chunkPos);
                    }

                    for (ChunkPos chunkPos : newChunks) {
                        this.pendingChunks.put(chunkPos, 10);
                    }

                    this.lastLoadedChunks = currentChunks;
                }

                Set<ChunkPos> toScan = new HashSet<>();

                for (Entry<ChunkPos, Integer> entry : new HashMap<>(this.pendingChunks).entrySet()) {
                    int ticksLeft = entry.getValue() - 1;
                    if (ticksLeft <= 0) {
                        toScan.add(entry.getKey());
                    } else {
                        this.pendingChunks.put(entry.getKey(), ticksLeft);
                    }
                }

                for (ChunkPos chunkPos : toScan) {
                    this.scanChunkForVaults(chunkPos, minY, maxY);
                    this.pendingChunks.remove(chunkPos);
                }

                long now = System.currentTimeMillis();
                if (now - this.lastRecheckTime >= 4000L) {
                    this.lastRecheckTime = now;
                    Set<BlockPos> toRemoveVaults = new HashSet<>();

                    for (BlockPos vaultPos : this.ominousVaults) {
                        BlockState state = this.mc.level.getBlockState(vaultPos);
                        Property<?> ominousProperty = null;

                        for (Property<?> prop : state.getProperties()) {
                            if (prop.getName().equals("ominous")) {
                                ominousProperty = prop;
                                break;
                            }
                        }

                        if (ominousProperty == null || !Boolean.TRUE.equals(state.getValue(ominousProperty))) {
                            toRemoveVaults.add(vaultPos);
                        }
                    }

                    this.ominousVaults.removeAll(toRemoveVaults);

                    for (Set<BlockPos> set : this.chunkVaults.values()) {
                        set.removeAll(toRemoveVaults);
                    }
                }
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        XaeroWaypointManager.resetCategoryTracking("VanityESP");
        this.cachedStackedGroups.clear();
        this.shulkerFrameEntities.clear();
        this.endermanEntities.clear();
        this.xpOrbEntities.clear();
        this.droppedItems.clear();
        this.itemClusters.clear();
        this.chunkVaults.clear();
        this.ominousVaults.clear();
        this.pendingChunks.clear();
        this.lastLoadedChunks.clear();
        this.bannerBoxes.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (this.mc.level != null && this.mc.player != null) {
            if ((Boolean)this.highlightOminousVaults.get()) {
                this.pendingChunks.putIfAbsent(event.chunk().getPos(), 10);
            }

            if ((Boolean)this.highlightTreasure.get()) {
                this.scanChunkForTreasure(event.chunk());
            }
        }
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        if (this.mc.level != null && this.mc.player != null && (Boolean)this.highlightOminousVaults.get()) {
            if (event.oldState.is(Blocks.VAULT) || event.newState.is(Blocks.VAULT)) {
                this.pendingChunks.putIfAbsent(ChunkPos.containing(event.pos), 10);
            }
        }
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if ((Boolean)this.highlightTreasure.get()) {
            if (this.mc.player != null && this.mc.level != null) {
                if (this.notifiedTreasure.contains(event.result.getBlockPos())
                    && event.result.getType() == Type.BLOCK
                    && this.mc.level.getBlockState(event.result.getBlockPos()).getBlock() instanceof ChestBlock) {
                    this.lootedTreasure.add(event.result.getBlockPos());
                    if (XaeroWaypointManager.isAvailable() && (Boolean)this.treasureWaypoints.get()) {
                        XaeroWaypointManager.removeWaypoint("VanityESP", event.result.getBlockPos());
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.level != null && this.mc.player != null) {
            if ((Boolean)this.highlightMapFrames.get()) {
                ShapeMode mapMode = this.getShapeMode((Boolean)this.mapRenderFill.get(), (Boolean)this.mapRenderOutline.get());
                if (mapMode != null || (Boolean)this.mapRenderTracer.get()) {
                    Color fill = new Color((Color)this.mapFillColor.get());
                    Color outline = new Color((Color)this.mapOutlineColor.get());
                    boolean tracer = (Boolean)this.mapRenderTracer.get();
                    SettingColor tracerCol = (SettingColor)this.mapTracerColor.get();

                    for (ItemFrame frame : this.mc
                        .level
                        .getEntitiesOfClass(
                            ItemFrame.class,
                            this.mc.player.getBoundingBox().inflate(64.0),
                            e -> e.getItem().getItem().getDescriptionId().equals("item.minecraft.filled_map")
                        )) {
                        AABB box = switch (frame.getDirection().getAxis()) {
                            case Y -> frame.getBoundingBox().inflate(0.12, 0.01, 0.12);
                            case X -> frame.getBoundingBox().inflate(0.01, 0.12, 0.12);
                            case Z -> frame.getBoundingBox().inflate(0.12, 0.12, 0.01);
                            default -> throw new MatchException(null, null);
                        };
                        if (mapMode != null) {
                            event.renderer.box(box, fill, outline, mapMode, 0);
                        }

                        if (tracer) {
                            Vec3 boxCenter = box.getCenter();
                            event.renderer
                                .line(
                                    RenderUtils.center.x,
                                    RenderUtils.center.y,
                                    RenderUtils.center.z,
                                    boxCenter.x,
                                    boxCenter.y,
                                    boxCenter.z,
                                    tracerCol
                                );
                        }
                    }
                }
            }

            if ((Boolean)this.highlightBanners.get()) {
                ShapeMode bannerMode = this.getShapeMode((Boolean)this.bannerRenderFill.get(), (Boolean)this.bannerRenderOutline.get());
                if (bannerMode != null || (Boolean)this.bannerRenderTracer.get()) {
                    this.renderBanners(event, bannerMode);
                }
            }

            if ((Boolean)this.highlightShulkerFrames.get()) {
                ShapeMode shulkerMode = this.getShapeMode((Boolean)this.shulkerRenderFill.get(), (Boolean)this.shulkerRenderOutline.get());
                if (shulkerMode != null || (Boolean)this.shulkerRenderTracer.get()) {
                    this.renderShulkerFrames(event, shulkerMode);
                }
            }

            if ((Boolean)this.highlightOminousVaults.get()) {
                ShapeMode vaultMode = this.getShapeMode((Boolean)this.vaultRenderFill.get(), (Boolean)this.vaultRenderOutline.get());
                if (vaultMode != null || (Boolean)this.vaultRenderTracer.get()) {
                    this.renderOminousVaults(event, vaultMode);
                }
            }

            if ((Boolean)this.highlightTreasure.get()) {
                ShapeMode treasureMode = this.getShapeMode((Boolean)this.treasureRenderFill.get(), (Boolean)this.treasureRenderOutline.get());
                if (treasureMode != null || (Boolean)this.treasureRenderTracer.get()) {
                    this.renderTreasure(event, treasureMode);
                }
            }

            if ((Boolean)this.highlightEndermanHolding.get()) {
                ShapeMode endermanMode = this.getShapeMode((Boolean)this.endermanRenderFill.get(), (Boolean)this.endermanRenderOutline.get());
                if (endermanMode != null || (Boolean)this.endermanRenderTracer.get()) {
                    this.renderEndermanHoldingBlocks(event, endermanMode);
                }
            }

            if ((Boolean)this.highlightXPOrbs.get()) {
                ShapeMode xpOrbMode = this.getShapeMode((Boolean)this.xpOrbRenderFill.get(), (Boolean)this.xpOrbRenderOutline.get());
                if (xpOrbMode != null || (Boolean)this.xpOrbRenderTracer.get()) {
                    this.renderXPOrbs(event, xpOrbMode);
                }
            }

            if ((Boolean)this.highlightStackedEntities.get()) {
                ShapeMode stackedMode = this.getShapeMode((Boolean)this.stackedEntitiesRenderFill.get(), (Boolean)this.stackedEntitiesRenderOutline.get());
                if (stackedMode != null || (Boolean)this.stackedEntitiesRenderTracer.get()) {
                    this.renderStackedEntities(event, stackedMode);
                }
            }

            if ((Boolean)this.highlightDroppedItems.get()) {
                ShapeMode itemMode = this.getShapeMode((Boolean)this.itemRenderFill.get(), (Boolean)this.itemRenderOutline.get());
                if (itemMode != null || (Boolean)this.itemRenderTracer.get()) {
                    this.renderDroppedItems(event, itemMode);
                }
            }
        }
    }

    private ShapeMode getShapeMode(boolean renderFill, boolean renderOutline) {
        return bep.hax.util.RenderUtils.shapeMode(renderFill, renderOutline);
    }

    private void renderBanners(Render3DEvent event, ShapeMode shapeMode) {
        if (!this.bannerBoxes.isEmpty()) {
            Color fill = new Color((Color)this.bannerFillColor.get());
            Color outline = new Color((Color)this.bannerOutlineColor.get());
            boolean tracer = (Boolean)this.bannerRenderTracer.get();
            SettingColor tracerCol = (SettingColor)this.bannerTracerColor.get();

            for (AABB box : this.bannerBoxes) {
                if (shapeMode != null) {
                    event.renderer.box(box, fill, outline, shapeMode, 0);
                }

                if (tracer) {
                    Vec3 boxCenter = box.getCenter();
                    event.renderer
                        .line(
                            RenderUtils.center.x,
                            RenderUtils.center.y,
                            RenderUtils.center.z,
                            boxCenter.x,
                            boxCenter.y,
                            boxCenter.z,
                            tracerCol
                        );
                }
            }
        }
    }

    private void updateBannerCache() {
        if (!(Boolean)this.highlightBanners.get()) {
            if (!this.bannerBoxes.isEmpty()) {
                this.bannerBoxes.clear();
            }
        } else {
            BlockPos playerPos = this.mc.player.blockPosition();
            int chunkX = playerPos.getX() >> 4;
            int chunkZ = playerPos.getZ() >> 4;
            boolean crossedChunk = chunkX != this.lastBannerChunkX || chunkZ != this.lastBannerChunkZ;
            if (crossedChunk || ++this.bannerScanTicks >= 10) {
                this.bannerScanTicks = 0;
                this.lastBannerChunkX = chunkX;
                this.lastBannerChunkZ = chunkZ;
                this.scanBanners(chunkX, chunkZ);
            }
        }
    }

    private void scanBanners(int centerChunkX, int centerChunkZ) {
        this.bannerBoxes.clear();
        int radius = 8;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                LevelChunk chunk = this.mc.level.getChunk(centerChunkX + dx, centerChunkZ + dz);
                if (chunk != null) {
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (be instanceof BannerBlockEntity banner) {
                            AABB box = this.bannerBox(banner.getBlockPos());
                            if (box != null) {
                                this.bannerBoxes.add(box);
                            }
                        }
                    }
                }
            }
        }
    }

    private AABB bannerBox(BlockPos pos) {
        BlockState state = this.mc.level.getBlockState(pos);
        if (state.hasProperty(WallBannerBlock.FACING)) {
            Direction facing = (Direction)state.getValue(WallBannerBlock.FACING);
            double centerX = pos.getX() + 0.5;
            double centerZ = pos.getZ() + 0.5;
            double offset = 0.1;
            double depth = 0.03;
            double width = 0.45;
            double y1 = pos.getY() - 0.95;
            double y2 = pos.getY() + 0.85;
            AABB box;
            switch (facing) {
                case NORTH:
                    box = new AABB(centerX - width, y1, pos.getZ() + 1 - offset - depth, centerX + width, y2, pos.getZ() + 1 - offset);
                    break;
                case SOUTH:
                    box = new AABB(centerX - width, y1, pos.getZ() + offset, centerX + width, y2, pos.getZ() + offset + depth);
                    break;
                case WEST:
                    box = new AABB(pos.getX() + 1 - offset - depth, y1, centerZ - width, pos.getX() + 1 - offset, y2, centerZ + width);
                    break;
                case EAST:
                    box = new AABB(pos.getX() + offset, y1, centerZ - width, pos.getX() + offset + depth, y2, centerZ + width);
                    break;
                default:
                    return null;
            }

            return box;
        } else if (!state.hasProperty(BannerBlock.ROTATION)) {
            return null;
        } else {
            int rotation = (Integer)state.getValue(BannerBlock.ROTATION);
            double centerX = pos.getX() + 0.5;
            double centerZ = pos.getZ() + 0.5;
            double y1 = pos.getY();
            double y2 = pos.getY() + 1.85;
            AABB box;
            if (rotation == 0 || rotation == 8) {
                double width = 0.45;
                double depth = 0.03;
                box = new AABB(centerX - width, y1, centerZ - depth, centerX + width, y2, centerZ + depth);
            } else if (rotation != 4 && rotation != 12) {
                double size = 0.3;
                box = new AABB(centerX - size, y1, centerZ - size, centerX + size, y2, centerZ + size);
            } else {
                double width = 0.03;
                double depth = 0.45;
                box = new AABB(centerX - width, y1, centerZ - depth, centerX + width, y2, centerZ + depth);
            }

            return box;
        }
    }

    private void renderShulkerFrames(Render3DEvent event, ShapeMode shapeMode) {
        if (!this.shulkerFrameEntities.isEmpty()) {
            for (Entity frame : this.shulkerFrameEntities) {
                AABB box = frame.getBoundingBox();
                if (shapeMode != null) {
                    event.renderer.box(box, (Color)this.shulkerFillColor.get(), (Color)this.shulkerOutlineColor.get(), shapeMode, 0);
                }

                if ((Boolean)this.shulkerRenderTracer.get()) {
                    Vec3 boxCenter = box.getCenter();
                    event.renderer
                        .line(
                            RenderUtils.center.x,
                            RenderUtils.center.y,
                            RenderUtils.center.z,
                            boxCenter.x,
                            boxCenter.y,
                            boxCenter.z,
                            (Color)this.shulkerTracerColor.get()
                        );
                }
            }
        }
    }

    private void renderOminousVaults(Render3DEvent event, ShapeMode shapeMode) {
        for (BlockPos pos : this.ominousVaults) {
            if (shapeMode != null) {
                event.renderer.box(pos, (Color)this.vaultFillColor.get(), (Color)this.vaultOutlineColor.get(), shapeMode, 0);
            }

            if ((Boolean)this.vaultRenderTracer.get()) {
                event.renderer
                    .line(
                        RenderUtils.center.x,
                        RenderUtils.center.y,
                        RenderUtils.center.z,
                        pos.getX() + 0.5,
                        pos.getY() + 0.5,
                        pos.getZ() + 0.5,
                        (Color)this.vaultTracerColor.get()
                    );
            }
        }
    }

    private void renderTreasure(Render3DEvent event, ShapeMode shapeMode) {
        BlockPos playerPos = this.mc.player.blockPosition();
        double range = (Integer)this.mc.options.renderDistance().get() * 16 + 32;

        for (BlockPos pos : this.notifiedTreasure) {
            if (pos.closerThan(playerPos, range) && !this.lootedTreasure.contains(pos)) {
                if (shapeMode != null) {
                    event.renderer
                        .box(
                            pos.getX(),
                            pos.getY(),
                            pos.getZ(),
                            pos.getX() + 1,
                            pos.getY() + 1,
                            pos.getZ() + 1,
                            (Color)this.treasureFillColor.get(),
                            (Color)this.treasureOutlineColor.get(),
                            shapeMode,
                            0
                        );
                }

                if ((Boolean)this.treasureRenderTracer.get()) {
                    event.renderer
                        .line(
                            RenderUtils.center.x,
                            RenderUtils.center.y,
                            RenderUtils.center.z,
                            pos.getX() + 0.5,
                            pos.getY() + 0.5,
                            pos.getZ() + 0.5,
                            (Color)this.treasureTracerColor.get()
                        );
                }
            }
        }
    }

    private void updateEntityCaches() {
        this.shulkerFrameEntities.clear();
        this.endermanEntities.clear();
        this.xpOrbEntities.clear();
        this.droppedItems.clear();
        boolean shulkerFrames = (Boolean)this.highlightShulkerFrames.get();
        boolean endermen = (Boolean)this.highlightEndermanHolding.get();
        boolean xpOrbs = (Boolean)this.highlightXPOrbs.get();
        boolean items = (Boolean)this.highlightDroppedItems.get();
        if (!shulkerFrames && !endermen && !xpOrbs && !items) {
            this.updateItemClusters();
        } else {
            double itemRangeSq = items ? (double)((Integer)this.itemRange.get()).intValue() * ((Integer)this.itemRange.get()).intValue() : 0.0;

            for (Entity entity : this.mc.level.entitiesForRendering()) {
                if (shulkerFrames && entity instanceof ItemFrame frame) {
                    if (this.isShulkerBox(frame.getItem())) {
                        this.shulkerFrameEntities.add(frame);
                    }
                } else if (endermen && entity instanceof Enderman enderman) {
                    if (enderman.getCarriedBlock() != null) {
                        this.endermanEntities.add(enderman);
                    }
                } else if (xpOrbs && entity instanceof ExperienceOrb) {
                    this.xpOrbEntities.add(entity);
                } else if (items
                    && entity instanceof ItemEntity item
                    && entity.distanceToSqr(this.mc.player) <= itemRangeSq
                    && this.passesItemFilter(item.getItem())) {
                    this.droppedItems.add(item);
                }
            }

            if (!this.droppedItems.isEmpty()) {
                this.droppedItems.sort(Comparator.comparingDouble(itemx -> itemx.distanceToSqr(this.mc.player)));
                if (this.droppedItems.size() > 256) {
                    this.droppedItems.subList(256, this.droppedItems.size()).clear();
                }
            }

            this.updateItemClusters();
        }
    }

    private boolean isShulkerBox(ItemStack stack) {
        return stack == null
            ? false
            : stack.getItem() == Items.SHULKER_BOX
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.WHITE)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.ORANGE)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.MAGENTA)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.YELLOW)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.LIME)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.PINK)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.GRAY)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.CYAN)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.PURPLE)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.BLUE)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.BROWN)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.GREEN)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.RED)
                || stack.getItem() == Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.BLACK);
    }

    private boolean scanChunkForVaults(ChunkPos chunkPos, int minY, int maxY) {
        if (this.mc.level != null && this.mc.level.getChunkSource().hasChunk(chunkPos.x(), chunkPos.z())) {
            ChunkAccess chunk;
            try {
                chunk = this.mc.level.getChunk(chunkPos.x(), chunkPos.z());
            } catch (Exception var13) {
                return false;
            }

            if (!(chunk instanceof LevelChunk)) {
                return false;
            } else {
                Set<BlockPos> foundVaults = new HashSet<>();

                for (BlockEntity blockEntity : ((LevelChunk)chunk).getBlockEntities().values()) {
                    if (blockEntity instanceof net.minecraft.world.level.block.entity.vault.VaultBlockEntity) {
                        BlockPos pos = blockEntity.getBlockPos();
                        BlockState state = this.mc.level.getBlockState(pos);
                        Property<?> ominousProperty = null;

                        for (Property<?> prop : state.getProperties()) {
                            if (prop.getName().equals("ominous")) {
                                ominousProperty = prop;
                                break;
                            }
                        }

                        if (ominousProperty != null && Boolean.TRUE.equals(state.getValue(ominousProperty))) {
                            foundVaults.add(pos);
                        }
                    }
                }

                if (!foundVaults.isEmpty()) {
                    this.chunkVaults.put(chunkPos, foundVaults);
                    this.ominousVaults.addAll(foundVaults);
                    if (this.ominousVaults.size() > 1000) {
                        this.ominousVaults.clear();
                        this.chunkVaults.clear();
                    }
                }

                return true;
            }
        } else {
            return false;
        }
    }

    private void scanChunkForTreasure(LevelChunk chunk) {
        Map<BlockPos, BlockEntity> blockEntities = chunk.getBlockEntities();

        for (BlockPos pos : blockEntities.keySet()) {
            if (!this.notifiedTreasure.contains(pos) && blockEntities.get(pos) instanceof ChestBlockEntity) {
                int localX = SectionPos.sectionRelative(pos.getX());
                int localZ = SectionPos.sectionRelative(pos.getZ());
                if (localX == 9 && localZ == 9 && this.isBuriedNaturally(pos)) {
                    if (XaeroWaypointManager.isAvailable() && (Boolean)this.treasureWaypoints.get()) {
                        XaeroWaypointManager.addWaypoint(
                            "VanityESP", pos, "Buried Treasure", "\u274c", MapUtil.WpColor.Dark_Red, (Boolean)this.treasureTempWaypoints.get()
                        );
                    }

                    if ((Boolean)this.treasureSound.get()) {
                        this.mc.player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, ((Double)this.treasureVolume.get()).floatValue(), 1.0F);
                    }

                    if ((Boolean)this.treasureChat.get()) {
                        String notification;
                        if ((Boolean)this.treasureCoords.get()) {
                            notification = Lang.f(
                                "\u00a73\u00a7oFound buried treasure at \u00a78[\u00a77\u00a7o%s\u00a78, \u00a77\u00a7o%s\u00a78, \u00a77\u00a7o%s\u00a78]",
                                pos.getX(),
                                pos.getY(),
                                pos.getZ()
                            );
                        } else {
                            notification = Lang.tr("\u00a73\u00a7oFound buried treasure\u00a77\u00a7o!");
                        }

                        MsgUtil.sendModuleMsg(notification, this.name);
                    }

                    this.notifiedTreasure.add(pos);
                    if (this.notifiedTreasure.size() > 100) {
                        this.notifiedTreasure.remove(this.notifiedTreasure.iterator().next());
                    }
                }
            }
        }

        if (this.lootedTreasure.size() > 500) {
            this.lootedTreasure.clear();
        }
    }

    private boolean isBuriedNaturally(BlockPos pos) {
        if (this.mc.level == null) {
            return false;
        } else {
            Block block = this.mc.level.getBlockState(pos.above()).getBlock();
            return block == Blocks.SAND
                || block == Blocks.DIRT
                || block == Blocks.GRAVEL
                || block == Blocks.STONE
                || block == Blocks.DIORITE
                || block == Blocks.GRANITE
                || block == Blocks.ANDESITE
                || block == Blocks.SANDSTONE
                || block == Blocks.COAL_ORE;
        }
    }

    private void renderEndermanHoldingBlocks(Render3DEvent event, ShapeMode shapeMode) {
        for (Entity entity : this.endermanEntities) {
            AABB box = this.interpolatedBox(entity, event.tickDelta);
            if (shapeMode != null) {
                event.renderer.box(box, (Color)this.endermanFillColor.get(), (Color)this.endermanOutlineColor.get(), shapeMode, 0);
            }

            if ((Boolean)this.endermanRenderTracer.get()) {
                Vec3 boxCenter = box.getCenter();
                event.renderer
                    .line(
                        RenderUtils.center.x,
                        RenderUtils.center.y,
                        RenderUtils.center.z,
                        boxCenter.x,
                        boxCenter.y,
                        boxCenter.z,
                        (Color)this.endermanTracerColor.get()
                    );
            }
        }
    }

    private void renderXPOrbs(Render3DEvent event, ShapeMode shapeMode) {
        for (Entity entity : this.xpOrbEntities) {
            AABB box = this.interpolatedBox(entity, event.tickDelta);
            if (shapeMode != null) {
                event.renderer.box(box, (Color)this.xpOrbFillColor.get(), (Color)this.xpOrbOutlineColor.get(), shapeMode, 0);
            }

            if ((Boolean)this.xpOrbRenderTracer.get()) {
                Vec3 boxCenter = box.getCenter();
                event.renderer
                    .line(
                        RenderUtils.center.x,
                        RenderUtils.center.y,
                        RenderUtils.center.z,
                        boxCenter.x,
                        boxCenter.y,
                        boxCenter.z,
                        (Color)this.xpOrbTracerColor.get()
                    );
            }
        }
    }

    private AABB interpolatedBox(Entity entity, float tickDelta) {
        double dx = Mth.lerp(tickDelta, entity.xOld, entity.getX()) - entity.getX();
        double dy = Mth.lerp(tickDelta, entity.yOld, entity.getY()) - entity.getY();
        double dz = Mth.lerp(tickDelta, entity.zOld, entity.getZ()) - entity.getZ();
        return entity.getBoundingBox().move(dx, dy, dz);
    }

    private void interpolatedPos(Entity entity, float tickDelta, Vector3d out) {
        out.set(
            Mth.lerp(tickDelta, entity.xOld, entity.getX()),
            Mth.lerp(tickDelta, entity.yOld, entity.getY()),
            Mth.lerp(tickDelta, entity.zOld, entity.getZ())
        );
    }

    private void renderStackedEntities(Render3DEvent event, ShapeMode shapeMode) {
        if (!this.cachedStackedGroups.isEmpty()) {
            SettingColor fill = (SettingColor)this.stackedEntitiesFillColor.get();
            SettingColor outline = (SettingColor)this.stackedEntitiesOutlineColor.get();
            boolean tracer = (Boolean)this.stackedEntitiesRenderTracer.get();
            SettingColor tracerCol = (SettingColor)this.stackedEntitiesTracerColor.get();

            for (List<Entity> entities : this.cachedStackedGroups) {
                for (Entity entity : entities) {
                    AABB box = this.interpolatedBox(entity, event.tickDelta);
                    if (shapeMode != null) {
                        event.renderer.box(box, fill, outline, shapeMode, 0);
                    }

                    if (tracer) {
                        Vec3 boxCenter = box.getCenter();
                        event.renderer
                            .line(
                                RenderUtils.center.x,
                                RenderUtils.center.y,
                                RenderUtils.center.z,
                                boxCenter.x,
                                boxCenter.y,
                                boxCenter.z,
                                tracerCol
                            );
                    }
                }
            }
        }
    }

    private void updateStackedEntities() {
        if (!(Boolean)this.highlightStackedEntities.get()) {
            if (!this.cachedStackedGroups.isEmpty()) {
                this.cachedStackedGroups.clear();
            }
        } else {
            long now = System.currentTimeMillis();
            if (now - this.lastStackedScanMs >= 200L) {
                this.lastStackedScanMs = now;
                this.recomputeStackedGroups();
            }
        }
    }

    private void recomputeStackedGroups() {
        this.cachedStackedGroups.clear();
        Map<BlockPos, List<Entity>> positionMap = new HashMap<>();

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (this.isInventoryEntity(entity)) {
                BlockPos pos = entity.blockPosition();
                positionMap.computeIfAbsent(pos, k -> new ArrayList<>()).add(entity);
            }
        }

        int minCount = (Integer)this.stackedEntitiesMinCount.get();
        long now = System.currentTimeMillis();

        for (Entry<BlockPos, List<Entity>> entry : positionMap.entrySet()) {
            BlockPos pos = entry.getKey();
            List<Entity> entities = entry.getValue();
            if (entities.size() >= minCount) {
                if (!this.wasStackNotified(pos)) {
                    this.notifyStackedEntities(pos, entities);
                }

                this.notifiedStackedEntities.put(pos, now);
                this.cachedStackedGroups.add(entities);
            }
        }

        this.notifiedStackedEntities.values().removeIf(time -> now - time > 30000L);
    }

    private boolean wasStackNotified(BlockPos pos) {
        for (BlockPos notified : this.notifiedStackedEntities.keySet()) {
            if (Math.abs(notified.getX() - pos.getX()) <= 1
                && Math.abs(notified.getY() - pos.getY()) <= 1
                && Math.abs(notified.getZ() - pos.getZ()) <= 1) {
                return true;
            }
        }

        return false;
    }

    private boolean isInventoryEntity(Entity entity) {
        return entity instanceof Container;
    }

    private void notifyStackedEntities(BlockPos pos, List<Entity> entities) {
        if (this.mc.player != null) {
            String entityType = this.getEntityTypeName(entities.get(0));
            int count = entities.size();
            if ((Boolean)this.stackedEntitiesChat.get()) {
                String notification;
                if ((Boolean)this.stackedEntitiesCoords.get()) {
                    notification = Lang.f(
                        "\u00a76\u00a7oFound \u00a7e\u00a7l%d \u00a76\u00a7ostacked %s at \u00a78[\u00a77\u00a7o%d\u00a78, \u00a77\u00a7o%d\u00a78, \u00a77\u00a7o%d\u00a78]",
                        count,
                        Lang.tr(entityType),
                        pos.getX(),
                        pos.getY(),
                        pos.getZ()
                    );
                } else {
                    notification = Lang.f("\u00a76\u00a7oFound \u00a7e\u00a7l%d \u00a76\u00a7ostacked %s\u00a77\u00a7o!", count, Lang.tr(entityType));
                }

                MsgUtil.sendModuleMsg(notification, this.name);
            }

            if ((Boolean)this.stackedEntitiesSound.get()) {
                this.mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, ((Double)this.stackedEntitiesVolume.get()).floatValue(), 0.5F);
            }

            if (XaeroWaypointManager.isAvailable() && (Boolean)this.stackedEntitiesWaypoints.get()) {
                String wpName = count + " Stacked " + entityType;
                XaeroWaypointManager.addWaypoint("VanityESP", pos, wpName, "\u26a0", MapUtil.WpColor.Gold, (Boolean)this.stackedEntitiesTempWaypoints.get());
            }
        }
    }

    private String getEntityTypeName(Entity entity) {
        if (entity instanceof MinecartHopper) {
            return "Hopper Minecarts";
        } else if (entity instanceof AbstractMinecartContainer) {
            return "Chest Minecarts";
        } else if (entity instanceof ChestBoat) {
            return "Chest Boats";
        } else {
            return entity instanceof Container ? "Inventory Entities" : "Entities";
        }
    }

    private void renderDroppedItems(Render3DEvent event, ShapeMode shapeMode) {
        if (!this.droppedItems.isEmpty()) {
            boolean staticColor = this.itemColorMode.get() == VanityESP.ItemColorMode.Static;
            SettingColor fill = (SettingColor)this.itemFillColor.get();
            SettingColor outline = (SettingColor)this.itemOutlineColor.get();
            SettingColor tracerCol = (SettingColor)this.itemTracerColor.get();
            boolean tracer = (Boolean)this.itemRenderTracer.get();

            for (ItemEntity item : this.droppedItems) {
                AABB box = this.interpolatedBox(item, event.tickDelta);
                if (shapeMode != null) {
                    event.renderer
                        .box(
                            box,
                            (Color)(staticColor ? fill : this.itemColor(item, this.itemFillScratch, fill.a)),
                            (Color)(staticColor ? outline : this.itemColor(item, this.itemLineScratch, outline.a)),
                            shapeMode,
                            0
                        );
                }

                if (tracer) {
                    Vec3 boxCenter = box.getCenter();
                    event.renderer
                        .line(
                            RenderUtils.center.x,
                            RenderUtils.center.y,
                            RenderUtils.center.z,
                            boxCenter.x,
                            boxCenter.y,
                            boxCenter.z,
                            (Color)(staticColor ? tracerCol : this.itemColor(item, this.itemTracerScratch, tracerCol.a))
                        );
                }
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (this.mc.level != null && this.mc.player != null) {
            if ((Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get() && !this.itemClusters.isEmpty()) {
                TextRenderer text = TextRenderer.get();
                text.setAlpha(1.0);
                boolean shadow = (Boolean)Config.get().customFont.get();
                double scale = (Double)this.itemLabelScale.get();
                SettingColor textColor = (SettingColor)this.itemLabelColor.get();
                SettingColor background = (SettingColor)this.itemLabelBackground.get();

                for (int i = this.itemClusters.size() - 1; i >= 0; i--) {
                    VanityESP.ItemCluster cluster = this.itemClusters.get(i);
                    if (!cluster.label.isEmpty() && !cluster.anchor.isRemoved()) {
                        this.interpolatedPos(cluster.anchor, event.tickDelta, this.itemLabelPos);
                        this.itemLabelPos.add(0.0, 0.5, 0.0);
                        if (NametagUtils.to2D(this.itemLabelPos, scale)) {
                            NametagUtils.begin(this.itemLabelPos);
                            double width = text.getWidth(cluster.label, shadow);
                            double height = text.getHeight(shadow);
                            if (background.a > 0) {
                                Renderer2D.COLOR.begin();
                                Renderer2D.COLOR.quad(-width / 2.0 - 1.0, -height - 1.0, width + 2.0, height + 2.0, background);
                                Renderer2D.COLOR.render();
                            }

                            text.beginBig(event.graphics);
                            text.render(cluster.label, -width / 2.0, -height, textColor, shadow);
                            text.end();
                            NametagUtils.end();
                        }
                    }
                }
            }
        }
    }

    private Color itemColor(ItemEntity item, Color scratch, int alpha) {
        if (this.itemColorMode.get() == VanityESP.ItemColorMode.Distance) {
            double max = ((Integer)this.itemRange.get()).intValue();
            double t = Mth.clamp(Math.sqrt(item.distanceToSqr(this.mc.player)) / max, 0.0, 1.0);
            return scratch.set((int)(255.0 * t), (int)(255.0 * (1.0 - t)), 40, alpha);
        } else {
            return switch (item.getItem().getRarity()) {
                case UNCOMMON -> scratch.set(255, 255, 85, alpha);
                case RARE -> scratch.set(85, 255, 255, alpha);
                case EPIC -> scratch.set(255, 85, 255, alpha);
                default -> scratch.set(255, 255, 255, alpha);
            };
        }
    }

    private boolean passesItemFilter(ItemStack stack) {
        if (!stack.isEmpty() && stack.getCount() >= (Integer)this.itemMinCount.get()) {
            return switch ((VanityESP.ItemFilterMode)this.itemFilterMode.get()) {
                case Whitelist -> ((List)this.itemFilter.get()).contains(stack.getItem());
                case Blacklist -> !((List)this.itemFilter.get()).contains(stack.getItem());
                default -> true;
            };
        } else {
            return false;
        }
    }

    private void updateItemClusters() {
        this.itemClusters.clear();
        if ((Boolean)this.highlightDroppedItems.get() && (Boolean)this.itemLabels.get() && !this.droppedItems.isEmpty()) {
            double mergeSq = (Double)this.itemMergeRadius.get() * (Double)this.itemMergeRadius.get();
            double labelRangeSq = (double)((Integer)this.itemLabelRange.get()).intValue() * ((Integer)this.itemLabelRange.get()).intValue();

            for (ItemEntity item : this.droppedItems) {
                if (!(item.distanceToSqr(this.mc.player) > labelRangeSq)) {
                    VanityESP.ItemCluster target = null;
                    if (mergeSq > 0.0) {
                        for (VanityESP.ItemCluster cluster : this.itemClusters) {
                            if (cluster.anchor.distanceToSqr(item) <= mergeSq) {
                                target = cluster;
                                break;
                            }
                        }
                    }

                    if (target == null) {
                        target = new VanityESP.ItemCluster(item);
                        this.itemClusters.add(target);
                    }

                    target.members.add(item);
                }
            }

            for (VanityESP.ItemCluster clusterx : this.itemClusters) {
                clusterx.label = this.buildItemLabel(clusterx);
            }
        }
    }

    private String buildItemLabel(VanityESP.ItemCluster cluster) {
        ItemStack primary = cluster.anchor.getItem();
        if (primary.isEmpty()) {
            return "";
        } else {
            String name = primary.getHoverName().getString();
            if (cluster.members.size() != 1) {
                this.itemLabelCounts.clear();

                for (ItemEntity member : cluster.members) {
                    ItemStack stack = member.getItem();
                    if (!stack.isEmpty()) {
                        this.itemLabelCounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    }
                }

                StringBuilder sb = new StringBuilder(name);
                if ((Boolean)this.itemLabelCount.get()) {
                    Integer total = this.itemLabelCounts.get(primary.getItem());
                    sb.append(" x").append(total == null ? primary.getCount() : total);
                }

                int otherTypes = this.itemLabelCounts.size() - 1;
                if (otherTypes > 0) {
                    sb.append(" +").append(otherTypes);
                }

                return sb.toString();
            } else {
                return this.itemLabelCount.get() && primary.getCount() > 1 ? name + " x" + primary.getCount() : name;
            }
        }
    }

    private void notifyDroppedItems() {
        if (!(Boolean)this.highlightDroppedItems.get()) {
            if (!this.notifiedDroppedItems.isEmpty()) {
                this.notifiedDroppedItems.clear();
            }
        } else {
            long now = System.currentTimeMillis();
            this.notifiedDroppedItems.values().removeIf(time -> now - time > 60000L);
            if (this.notifiedDroppedItems.size() > 512) {
                this.notifiedDroppedItems.clear();
            }

            boolean chat = (Boolean)this.itemChat.get();
            boolean sound = (Boolean)this.itemSound.get();
            boolean waypoints = (Boolean)this.itemWaypoints.get() && XaeroWaypointManager.isAvailable();
            if (chat || sound || waypoints) {
                for (ItemEntity item : this.droppedItems) {
                    if (this.notifiedDroppedItems.put(item.getId(), now) == null) {
                        ItemStack stack = item.getItem();
                        if (!stack.isEmpty()) {
                            String name = stack.getHoverName().getString();
                            BlockPos pos = item.blockPosition();
                            if (chat) {
                                String notification;
                                if ((Boolean)this.itemCoords.get()) {
                                    notification = Lang.f(
                                        "\u00a73\u00a7oFound \u00a7b\u00a7l%sx %s \u00a73\u00a7oat \u00a78[\u00a77\u00a7o%s\u00a78, \u00a77\u00a7o%s\u00a78, \u00a77\u00a7o%s\u00a78]",
                                        stack.getCount(),
                                        name,
                                        pos.getX(),
                                        pos.getY(),
                                        pos.getZ()
                                    );
                                } else {
                                    notification = Lang.f("\u00a73\u00a7oFound \u00a7b\u00a7l%sx %s\u00a77\u00a7o!", stack.getCount(), name);
                                }

                                MsgUtil.sendModuleMsg(notification, this.name);
                            }

                            if (sound) {
                                this.mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, ((Double)this.itemVolume.get()).floatValue(), 1.5F);
                            }

                            if (waypoints) {
                                XaeroWaypointManager.addWaypoint("VanityESP", pos, name, "\u25c6", MapUtil.WpColor.Aqua, (Boolean)this.itemTempWaypoints.get());
                            }
                        }
                    }
                }
            }
        }
    }

    private static final class ItemCluster {
        final List<ItemEntity> members = new ArrayList<>();
        final ItemEntity anchor;
        String label = "";

        ItemCluster(ItemEntity anchor) {
            this.anchor = anchor;
        }
    }

    public static enum ItemColorMode {
        Static,
        Rarity,
        Distance;

        private ItemColorMode() {
        }
    }

    public static enum ItemFilterMode {
        All,
        Whitelist,
        Blacklist;

        private ItemFilterMode() {
        }
    }
}
