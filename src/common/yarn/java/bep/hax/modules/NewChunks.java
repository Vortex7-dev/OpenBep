package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.NewChunkUtils;
import java.util.HashMap;
import java.util.Map;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

public class NewChunks extends Module {
    private static final int MAX_STORED = 65536;
    private static final double TILE_INSET = 0.03;
    private static final double TILE_THICKNESS = 0.02;

    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgNew = this.settings.createGroup("New Chunks");
    private final SettingGroup sgOld = this.settings.createGroup("Old Chunks");

    private final Setting<Integer> distance = this.sgGeneral
        .add(new IntSetting.Builder()
            .name("distance")
            .description("Render distance in chunks.")
            .defaultValue(8)
            .min(1)
            .sliderRange(1, 64)
            .build());
    private final Setting<Integer> height = this.sgGeneral
        .add(new IntSetting.Builder()
            .name("height")
            .description("Blocks above the bottom of the world where the tiles are drawn (0 = bedrock layer).")
            .defaultValue(0)
            .min(0)
            .sliderRange(0, 384)
            .build());
    private final Setting<Boolean> followPlayer = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("follow-player")
            .description("Draw the tiles at the player's feet instead of the configured height.")
            .defaultValue(false)
            .build());
    private final Setting<ShapeMode> shapeMode = this.sgGeneral
        .add(new EnumSetting.Builder<ShapeMode>()
            .name("shape-mode")
            .description("How the chunk tiles are rendered.")
            .defaultValue(ShapeMode.Both)
            .build());
    private final Setting<SettingColor> newFill = this.sgNew
        .add(new ColorSetting.Builder()
            .name("fill")
            .description("Fill color for new chunks.")
            .defaultValue(new SettingColor(0, 255, 90, 30))
            .build());
    private final Setting<SettingColor> newLine = this.sgNew
        .add(new ColorSetting.Builder()
            .name("line")
            .description("Outline color for new chunks.")
            .defaultValue(new SettingColor(0, 255, 120, 200))
            .build());
    private final Setting<Boolean> oldChunks = this.sgOld
        .add(new BoolSetting.Builder()
            .name("enabled")
            .description("Also store and render chunks detected as old.")
            .defaultValue(false)
            .build());
    private final Setting<SettingColor> oldFill = this.sgOld
        .add(new ColorSetting.Builder()
            .name("fill")
            .description("Fill color for old chunks.")
            .defaultValue(new SettingColor(255, 80, 80, 30))
            .build());
    private final Setting<SettingColor> oldLine = this.sgOld
        .add(new ColorSetting.Builder()
            .name("line")
            .description("Outline color for old chunks.")
            .defaultValue(new SettingColor(255, 80, 80, 180))
            .build());

    private final Map<Long, Boolean> chunks = new HashMap<>();
    private RegistryKey<World> dimension;

    public NewChunks() {
        super(Bep.CATEGORY, "NewChunks", "Highlights chunks detected as freshly generated.");
    }

    @Override
    public void onDeactivate() {
        this.chunks.clear();
        this.dimension = null;
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (this.mc.player == null || this.mc.world == null) {
            return;
        }

        RegistryKey<World> current = this.mc.world.getRegistryKey();
        if (!current.equals(this.dimension)) {
            this.chunks.clear();
            this.dimension = current;
        }

        boolean fresh = NewChunkUtils.isFreshlyGenerated(event.chunk());
        if (!fresh && !(Boolean)this.oldChunks.get()) {
            return;
        }

        if (this.chunks.size() >= MAX_STORED) {
            this.chunks.clear();
        }

        this.chunks.put(event.chunk().getPos().toLong(), fresh);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.mc.player == null || this.mc.world == null || this.chunks.isEmpty()) {
            return;
        }

        RegistryKey<World> current = this.mc.world.getRegistryKey();
        if (!current.equals(this.dimension)) {
            this.chunks.clear();
            this.dimension = current;
            return;
        }

        int playerChunkX = this.mc.player.getBlockX() >> 4;
        int playerChunkZ = this.mc.player.getBlockZ() >> 4;
        int maxChunks = (Integer)this.distance.get();
        double tileY = (Boolean)this.followPlayer.get()
            ? this.mc.player.getY()
            : (double)(this.mc.world.getBottomY() + (Integer)this.height.get());
        ShapeMode shape = (ShapeMode)this.shapeMode.get();
        SettingColor newFill = (SettingColor)this.newFill.get();
        SettingColor newLine = (SettingColor)this.newLine.get();
        SettingColor oldFill = (SettingColor)this.oldFill.get();
        SettingColor oldLine = (SettingColor)this.oldLine.get();

        for (Map.Entry<Long, Boolean> entry : this.chunks.entrySet()) {
            int chunkX = ChunkPos.getPackedX(entry.getKey());
            int chunkZ = ChunkPos.getPackedZ(entry.getKey());
            if (Math.abs(chunkX - playerChunkX) > maxChunks || Math.abs(chunkZ - playerChunkZ) > maxChunks) {
                continue;
            }

            double x0 = (double)(chunkX << 4) + TILE_INSET;
            double z0 = (double)(chunkZ << 4) + TILE_INSET;
            double x1 = (double)((chunkX + 1) << 4) - TILE_INSET;
            double z1 = (double)((chunkZ + 1) << 4) - TILE_INSET;
            if (entry.getValue()) {
                event.renderer.box(x0, tileY, z0, x1, tileY + TILE_THICKNESS, z1, newFill, newLine, shape, 0);
            } else {
                event.renderer.box(x0, tileY, z0, x1, tileY + TILE_THICKNESS, z1, oldFill, oldLine, shape, 0);
            }
        }
    }
}
