package bep.hax.config;

import bep.hax.util.VelocityModeNotice;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.systems.System;
import meteordevelopment.meteorclient.systems.Systems;
import net.minecraft.ReportedException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

public class BepSystem extends System<BepSystem> {
    private static final int MIGRATION_REVISION = 4;
    public final Settings settings = new Settings();
    public final SettingGroup sgGeneral = this.settings.createGroup("General");
    public final SettingGroup sgAim = this.settings.createGroup("Aim", false);
    public final SettingGroup sgSwap = this.settings.createGroup("Swap", false);
    public final SettingGroup sgPlacement = this.settings.createGroup("Placement", false);
    public final SettingGroup sgContainers = this.settings.createGroup("Containers", false);
    private int migratedRevision;
    private boolean velocityNoticePending;

    public BepSystem() {
        super("bephax");
    }

    public static BepSystem get() {
        return (BepSystem)Systems.get(BepSystem.class);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.put("settings", this.settings.toTag());
        tag.putInt("migrated-revision", this.migratedRevision);
        tag.putBoolean("velocity-notice-pending", this.velocityNoticePending);
        return tag;
    }

    public BepSystem fromTag(CompoundTag tag) {
        this.settings.fromTag(tag.getCompoundOrEmpty("settings"));
        this.migratedRevision = tag.getIntOr("migrated-revision", 1);
        this.velocityNoticePending = tag.getBooleanOr("velocity-notice-pending", false);
        return this;
    }

    public void load(File folder) {
        super.load(folder);
        BepSettings.Early.markLoaded();
        if (folder == null) {
            if (this.isFirstInit) {
                this.migrate();
                this.isFirstInit = false;
            } else {
                if (this.migratedRevision < 2) {
                    this.migrateRevision2();
                }

                if (this.migratedRevision < 3) {
                    migrateRevision3();
                }

                if (this.migratedRevision < 4) {
                    this.migrateRevision4();
                }
            }

            if (this.migratedRevision < 4) {
                this.migratedRevision = 4;
                this.save();
            }

            if (this.velocityNoticePending) {
                VelocityModeNotice.install();
            }
        }
    }

    public void velocityNoticeShown() {
        this.velocityNoticePending = false;
        this.save();
    }

    private void migrate() {
        CompoundTag config = readNbt("config.nbt");
        if (config != null) {
            for (Tag groupTag : config.getCompoundOrEmpty("settings").getListOrEmpty("groups")) {
                CompoundTag group = (CompoundTag)groupTag;
                if (group.getStringOr("name", "").startsWith("BepHax")) {
                    for (Tag settingTag : group.getListOrEmpty("settings")) {
                        CompoundTag setting = (CompoundTag)settingTag;
                        Setting<?> ours = this.settings.get(setting.getStringOr("name", ""));
                        if (ours != null) {
                            ours.fromTag(setting);
                        } else if (setting.getStringOr("name", "").equals("inventory-swap") && !setting.getBooleanOr("value", true)) {
                            BepSettings.autoSwap.set(BepSettings.AutoSwap.SILENT);
                        }
                    }
                }
            }
        }

        CompoundTag modules = readNbt("modules.nbt");
        if (modules != null) {
            this.adopt(modules, "nav-timeout", "nav-timeout", "stash-sorter", "kit-maker");
            this.adopt(modules, "pause-on-lag", "pause-on-lag", "stash-sorter", "stash-mover");
            this.adopt(modules, "discord-webhook-url", "webhook-url", "stash-finder", "visual-range-notifier");
        }

        this.migrateRevision2();
        migrateRevision3();
        this.migrateRevision4();
    }

    private void migrateRevision2() {
        CompoundTag modules = readNbt("modules.nbt");
        if (modules != null) {
            this.adopt(modules, "catch-up-pacing", "catch-up-pacing", "Pitch40");
            if (velocityWasOnARemovedMode(modules)) {
                this.velocityNoticePending = true;
            }
        }
    }

    private static void migrateRevision3() {
        CompoundTag gui = readNbt("gui/gui.nbt");
        if (gui == null || gui.getStringOr("currentTheme", "Meteor").equals("Meteor")) {
            GuiThemes.select("BepHax");
        }
    }

    private void migrateRevision4() {
        CompoundTag modules = readNbt("modules.nbt");
        if (modules != null) {
            this.adopt(modules, "snap-place-aim", "snap-rotation", "auto-trap", "printer");
            this.adopt(modules, "chest-swap-interval", "swap-interval", "control-fly", "Pitch40");
            this.adopt(modules, "discord-ping-id", "ping-id", "stash-finder", "visual-range-notifier");
            this.adoptMax(
                modules,
                "container-click-delay",
                "replenish/tick-delay",
                "miner/swap-delay",
                "miner/transfer-delay",
                "miner/dispersion-delay",
                "AutoSmith/tick-delay",
                "inventory-tweaks/restock-delay"
            );
        }
    }

    private static boolean velocityWasOnARemovedMode(CompoundTag modulesTag) {
        CompoundTag velocity = null;
        boolean ranBepHax = false;

        for (Tag moduleTag : modulesTag.getListOrEmpty("modules")) {
            CompoundTag module = (CompoundTag)moduleTag;
            String name = module.getStringOr("name", "");
            if (name.equals("velocity")) {
                velocity = module;
            } else if (name.equals("Pitch40")) {
                ranBepHax = true;
            }
        }

        if (velocity != null && ranBepHax) {
            CompoundTag mode = findSetting(velocity, "mode");
            if (mode == null) {
                return true;
            } else {
                String value = mode.getStringOr("value", "");
                return value.equals("GRIM") || value.equals("GRIM_V3");
            }
        } else {
            return false;
        }
    }

    private void adopt(CompoundTag modulesTag, String ourName, String theirName, String... moduleNames) {
        Setting<?> ours = this.settings.get(ourName);
        if (ours != null) {
            for (String moduleName : moduleNames) {
                for (Tag moduleTag : modulesTag.getListOrEmpty("modules")) {
                    CompoundTag module = (CompoundTag)moduleTag;
                    if (module.getStringOr("name", "").equals(moduleName)) {
                        CompoundTag setting = findSetting(module, theirName);
                        if (setting != null) {
                            ours.fromTag(setting);
                            return;
                        }
                    }
                }
            }
        }
    }

    private void adoptMax(CompoundTag modulesTag, String ourName, String... sources) {
        if (this.settings.get(ourName) instanceof IntSetting ours) {
            ours.set(maxClamped((Integer)ours.get(), ours.min, ours.max, savedInts(modulesTag, sources)));
        }
    }

    static List<Integer> savedInts(CompoundTag modulesTag, String... sources) {
        List<Integer> saved = new ArrayList<>();

        for (String source : sources) {
            int slash = source.indexOf(47);
            String moduleName = source.substring(0, slash);

            for (Tag moduleTag : modulesTag.getListOrEmpty("modules")) {
                CompoundTag module = (CompoundTag)moduleTag;
                if (module.getStringOr("name", "").equals(moduleName)) {
                    CompoundTag setting = findSetting(module, source.substring(slash + 1));
                    if (setting != null) {
                        setting.getInt("value").ifPresent(saved::add);
                    }
                }
            }
        }

        return saved;
    }

    static int maxClamped(int current, int min, int max, List<Integer> saved) {
        int result = current;

        for (int value : saved) {
            result = Math.max(result, Math.clamp((long)value, min, max));
        }

        return result;
    }

    private static CompoundTag findSetting(CompoundTag moduleTag, String name) {
        for (Tag groupTag : moduleTag.getCompoundOrEmpty("settings").getListOrEmpty("groups")) {
            for (Tag settingTag : ((CompoundTag)groupTag).getListOrEmpty("settings")) {
                CompoundTag setting = (CompoundTag)settingTag;
                if (setting.getStringOr("name", "").equals(name)) {
                    return setting;
                }
            }
        }

        return null;
    }

    private static CompoundTag readNbt(String name) {
        File file = new File(MeteorClient.FOLDER, name);
        if (!file.exists()) {
            return null;
        } else {
            try {
                return NbtIo.read(file.toPath());
            } catch (ReportedException | IOException loadError) {
                MeteorClient.LOG.error("BepHax settings migration could not read {}.", name, loadError);
                return null;
            }
        }
    }
}
