package bep.hax.modules.stashsorter.data;

import bep.hax.util.ContainerGeometry;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SorterWorldStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("StashSorter");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int CURRENT_VERSION = 1;
    private final List<SortZone> zones = new ArrayList<>();
    private final List<ChestPin> pins = new ArrayList<>();
    private boolean dirty = false;
    private File dataFile;
    private File backupFile;
    private File tempFile;

    public SorterWorldStore() {
        this.initializeFiles();
    }

    private void initializeFiles() {
        File baseFolder = new File(MeteorClient.FOLDER, "StashSorter");
        if (!baseFolder.exists() && !baseFolder.mkdirs()) {
            LOGGER.error("Failed to create StashSorter folder");
        }

        File folder = new File(baseFolder, ContainerGeometry.serverId());
        if (!folder.exists() && !folder.mkdirs()) {
            LOGGER.error("Failed to create per-server StashSorter folder");
        }

        this.dataFile = new File(folder, "sorter_data.json");
        this.backupFile = new File(folder, "sorter_data.backup.json");
        this.tempFile = new File(folder, "sorter_data.tmp");
    }

    public void reinitializeForNewServer() {
        this.initializeFiles();
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public List<SortZone> sourceZones(String dim) {
        List<SortZone> out = new ArrayList<>();

        for (SortZone z : this.zones) {
            if (z.role == SortZone.ZoneRole.SOURCE && z.dimension.equals(dim)) {
                out.add(z);
            }
        }

        return out;
    }

    public void addZone(SortZone zone) {
        this.zones.add(zone);
        this.dirty = true;
        this.save();
    }

    public int clearSourceZones(String dim) {
        int before = this.zones.size();
        this.zones.removeIf(z -> z.role == SortZone.ZoneRole.SOURCE && z.dimension.equals(dim));
        int removed = before - this.zones.size();
        if (removed > 0) {
            this.dirty = true;
            this.save();
        }

        return removed;
    }

    public void setPin(BlockPos pos, String dim, String groupKey) {
        this.pins.removeIf(p -> p.matches(pos, dim));
        this.pins.add(new ChestPin(pos, dim, groupKey));
        this.dirty = true;
        this.save();
    }

    public boolean clearPin(BlockPos pos, String dim) {
        boolean removed = this.pins.removeIf(p -> p.matches(pos, dim));
        if (removed) {
            this.dirty = true;
            this.save();
        }

        return removed;
    }

    public List<ChestPin> pinsFor(String dim) {
        List<ChestPin> out = new ArrayList<>();

        for (ChestPin p : this.pins) {
            if (p.dimension.equals(dim)) {
                out.add(p);
            }
        }

        return out;
    }

    public void save() {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("version", 1);
            JsonArray zonesJson = new JsonArray();

            for (SortZone z : this.zones) {
                zonesJson.add(GSON.toJsonTree(z));
            }

            root.add("zones", zonesJson);
            JsonArray pinsJson = new JsonArray();

            for (ChestPin p : this.pins) {
                pinsJson.add(GSON.toJsonTree(p));
            }

            root.add("pins", pinsJson);
            Writer writer = new OutputStreamWriter(new FileOutputStream(this.tempFile), StandardCharsets.UTF_8);

            try {
                GSON.toJson(root, writer);
            } catch (Throwable writeError) {
                try {
                    writer.close();
                } catch (Throwable closeError) {
                    writeError.addSuppressed(closeError);
                }

                throw writeError;
            }

            writer.close();
            // Force the temp file to the disk before replacing the real one: a power loss must
            // never leave a truncated JSON behind.
            try (FileChannel channel = FileChannel.open(this.tempFile.toPath(), StandardOpenOption.WRITE)) {
                channel.force(true);
            }

            if (this.dataFile.exists() && this.dataFile.length() > 0L) {
                Files.copy(this.dataFile.toPath(), this.backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            try {
                Files.move(this.tempFile.toPath(), this.dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(this.tempFile.toPath(), this.dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            this.dirty = false;
        } catch (Exception saveError) {
            LOGGER.error("Failed to save StashSorter data", saveError);
        }
    }

    public void load() {
        this.zones.clear();
        this.pins.clear();
        this.dirty = false;
        if (!this.loadFromFile(this.dataFile)) {
            if (this.loadFromFile(this.backupFile)) {
                LOGGER.warn("StashSorter main file corrupted, loaded from backup");
                this.save();
            }
        }
    }

    private boolean loadFromFile(File file) {
        if (file != null && file.exists() && file.length() != 0L) {
            try {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                if (root.has("zones")) {
                    for (JsonElement el : root.getAsJsonArray("zones")) {
                        SortZone z = (SortZone)GSON.fromJson(el, SortZone.class);
                        if (z != null && z.dimension != null && z.role != null) {
                            this.zones.add(z);
                        }
                    }
                }

                if (root.has("pins")) {
                    for (JsonElement elx : root.getAsJsonArray("pins")) {
                        ChestPin p = (ChestPin)GSON.fromJson(elx, ChestPin.class);
                        if (p != null && p.dimension != null && p.groupKey != null) {
                            this.pins.add(p);
                        }
                    }
                }

                return true;
            } catch (Exception closeError) {
                LOGGER.error("Failed to load StashSorter data from {}", file.getName(), closeError);
                this.zones.clear();
                this.pins.clear();
                return false;
            }
        } else {
            return false;
        }
    }
}
