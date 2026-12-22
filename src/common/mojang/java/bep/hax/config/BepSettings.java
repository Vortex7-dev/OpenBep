package bep.hax.config;

import bep.hax.gui.BepTab;
import bep.hax.util.Lang;
import bep.hax.util.MsgUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.slf4j.LoggerFactory;

public class BepSettings {
    public static Setting<Double> aimTurnSpeed = new Builder().defaultValue(180.0).build();
    public static Setting<Boolean> snapPlaceAim = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> grimRotations = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> placeOnHeldLook = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<BepSettings.AutoSwap> autoSwap = ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
            .defaultValue(BepSettings.AutoSwap.SILENT_ALT))
        .build();
    public static Setting<Integer> inventorySwapSlot = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(0))
        .build();
    public static Setting<Boolean> allowAirPlace = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Integer> placeDelay = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(1))
        .build();
    public static Setting<Integer> containerOpenDelay = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(10))
        .build();
    public static Setting<Integer> containerContentsDelay = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(2))
        .build();
    public static Setting<Integer> containerCloseDelay = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(20))
        .build();
    public static Setting<Integer> containerTransferSpeed = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(12))
        .build();
    public static Setting<Integer> containerClickDelay = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(3))
        .build();
    public static Setting<Integer> navTimeout = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(600))
        .build();
    public static Setting<Boolean> pauseOnLag = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> debug = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(false))
        .build();
    public static Setting<String> discordWebhookUrl = ((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .defaultValue(""))
        .build();
    public static Setting<String> discordPingId = ((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .defaultValue(""))
        .build();
    public static Setting<Boolean> catchUpPacing = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Integer> chestSwapInterval = ((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .defaultValue(8))
        .build();
    public static Setting<Boolean> serverFolders = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> translateClient = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> betterEmojis = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> blockTelemetry = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(true))
        .build();
    public static Setting<Boolean> blockRealms = ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .defaultValue(false))
        .build();

    public BepSettings() {
    }

    public static double aimTurnSpeed() {
        return aimTurnSpeed == null ? 180.0 : (Double)aimTurnSpeed.get();
    }

    public static boolean snapPlaceAim() {
        return snapPlaceAim == null || (Boolean)snapPlaceAim.get();
    }

    public static boolean grimRotations() {
        return grimRotations == null || (Boolean)grimRotations.get();
    }

    public static boolean placeOnHeldLook() {
        return placeOnHeldLook == null || (Boolean)placeOnHeldLook.get();
    }

    public static BepSettings.AutoSwap autoSwap() {
        return autoSwap == null ? BepSettings.AutoSwap.SILENT_ALT : (BepSettings.AutoSwap)autoSwap.get();
    }

    public static boolean swapEnabled() {
        return autoSwap() != BepSettings.AutoSwap.NONE;
    }

    public static boolean silentSwap() {
        BepSettings.AutoSwap mode = autoSwap();
        return mode == BepSettings.AutoSwap.SILENT || mode == BepSettings.AutoSwap.SILENT_ALT;
    }

    public static boolean deepSwap() {
        return autoSwap() == BepSettings.AutoSwap.SILENT_ALT;
    }

    public static int inventorySwapSlot() {
        return inventorySwapSlot == null ? 0 : (Integer)inventorySwapSlot.get();
    }

    public static boolean allowAirPlace() {
        return allowAirPlace == null || (Boolean)allowAirPlace.get();
    }

    public static int placeDelay() {
        return placeDelay == null ? 1 : (Integer)placeDelay.get();
    }

    public static int containerOpenDelay() {
        return containerOpenDelay == null ? 10 : (Integer)containerOpenDelay.get();
    }

    public static int containerContentsDelay() {
        return containerContentsDelay == null ? 2 : (Integer)containerContentsDelay.get();
    }

    public static int containerCloseDelay() {
        return containerCloseDelay == null ? 20 : (Integer)containerCloseDelay.get();
    }

    public static int containerTransferSpeed() {
        return containerTransferSpeed == null ? 12 : (Integer)containerTransferSpeed.get();
    }

    public static int containerClickDelay() {
        return containerClickDelay == null ? 3 : (Integer)containerClickDelay.get();
    }

    public static int navTimeout() {
        return navTimeout == null ? 600 : (Integer)navTimeout.get();
    }

    public static boolean pauseOnLag() {
        return pauseOnLag == null || (Boolean)pauseOnLag.get();
    }

    public static boolean debug() {
        return debug != null && (Boolean)debug.get();
    }

    public static String discordWebhookUrl() {
        return discordWebhookUrl == null ? "" : (String)discordWebhookUrl.get();
    }

    public static String discordPingId() {
        return discordPingId == null ? "" : (String)discordPingId.get();
    }

    public static boolean catchUpPacing() {
        return catchUpPacing == null || (Boolean)catchUpPacing.get();
    }

    public static int chestSwapInterval() {
        return chestSwapInterval == null ? 8 : (Integer)chestSwapInterval.get();
    }

    public static boolean serverFolders() {
        return serverFolders == null || (Boolean)serverFolders.get();
    }

    public static boolean blockTelemetry() {
        return blockTelemetry == null || (Boolean)blockTelemetry.get();
    }

    public static boolean blockRealms() {
        return blockRealms != null && (Boolean)blockRealms.get();
    }

    public static boolean betterEmojis() {
        return betterEmojis == null || (Boolean)betterEmojis.get();
    }

    public static void initialize() {
        SettingGroup sgGeneral = BepSystem.get().sgGeneral;
        SettingGroup sgAim = BepSystem.get().sgAim;
        SettingGroup sgSwap = BepSystem.get().sgSwap;
        SettingGroup sgPlacement = BepSystem.get().sgPlacement;
        SettingGroup sgContainers = BepSystem.get().sgContainers;
        debug = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("debug"))
                        .description(
                            "Print the debug chatter of every BepHax module that has any. One switch for all of them; a module only talks while it is doing something."
                        ))
                    .defaultValue(false))
                .build()
        );
        discordWebhookUrl = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                            .name("discord-webhook-url"))
                        .description(
                            "The Discord webhook StashFinder, VisualRangeNotifier and TrailFollower post to when their own discord-webhook toggle is on."
                        ))
                    .defaultValue(""))
                .build()
        );
        discordPingId = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                            .name("discord-ping-id"))
                        .description("Discord user id StashFinder and VisualRangeNotifier mention in their webhook posts. Empty for none."))
                    .defaultValue(""))
                .build()
        );
        catchUpPacing = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("catch-up-pacing"))
                        .description(
                            "Spread catch-up ticks after a client stall over the next frames instead of sending them at once, which gets you teleported back. Used by the flight modules."
                        ))
                    .defaultValue(true))
                .build()
        );
        chestSwapInterval = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("chest-swap-interval"))
                        .description(
                            "Ticks between chest-swap glide restarts in ControlFly, Pitch40 and RocketBoost. Longer means fewer packets but a longer vanilla floating counter (kick at 80 ticks). A rocket due sooner brings the burst forward."
                        ))
                    .defaultValue(8))
                .min(4)
                .max(20)
                .sliderRange(4, 16)
                .build()
        );
        serverFolders = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("server-folders"))
                        .description(
                            "Folders and server aliases in the multiplayer server list. Off shows the vanilla list; folders stay on disk. Applies when the list is next opened."
                        ))
                    .defaultValue(true))
                .build()
        );
        translateClient = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("translate-client"))
                            .description("Show BepHax and Meteor in the game's language. Off keeps them in English. Module names stay English either way."))
                        .defaultValue(true))
                    .onChanged(on -> {
                        Lang.setEnabled(on);
                        if (MeteorClient.mc != null && MeteorClient.mc.gui.screen() instanceof BepTab.BepScreen screen) {
                            screen.tab.openScreen(GuiThemes.get());
                        }
                    }))
                .build()
        );
        betterEmojis = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("better-emojis"))
                                .description(
                                    "Show emoji in chat, the tab list and nametags, and turn :shortcode: into emoji. Off keeps the game's own glyphs and leaves :shortcode: as typed."
                                ))
                            .defaultValue(true))
                    .build()
        );
        blockTelemetry = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("block-telemetry"))
                        .description(
                            "Keep the game's vanilla telemetry in the client: no event is sent to Mojang and nothing is written to logs/telemetry. Applies at once."
                        ))
                    .defaultValue(true))
                .build()
        );
        blockRealms = sgGeneral.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("block-realms"))
                        .description(
                            "Refuse every request to the Realms service, the title screen's Realms checks included. The Realms button then shows an error."
                        ))
                    .defaultValue(false))
                .build()
        );
        aimTurnSpeed = sgAim.add(
            ((Builder)((Builder)new Builder().name("aim-turn-speed"))
                    .description(
                        "Max degrees per tick of every BepHax silent server-side aim: the auras, Surround, AutoTrap, Printer, GrimScaffold, PistonPush, AutoPortal, the miners, KitMaker, AutoRegear, AutoBreed, PearlLoader and HighwayBuilder. Your camera never moves."
                    ))
                .defaultValue(180.0)
                .min(10.0)
                .max(180.0)
                .sliderRange(10.0, 180.0)
                .build()
        );
        snapPlaceAim = sgAim.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("snap-place-aim"))
                        .description(
                            "Turn to a block in one tick (still capped by aim-turn-speed) instead of easing in, used by AutoTrap, Printer and PistonPush. The eased turn only avoids Grim's DuplicateRotPlace, which 2b2t does not enforce."
                        ))
                    .defaultValue(true))
                .build()
        );
        grimRotations = sgAim.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("grim-rotations"))
                        .description(
                            "Route KillAura and CrystalAura aim through the BepHax rotation system and hold each action until the server-side look reaches the target. Off uses Meteor's aim."
                        ))
                    .defaultValue(true))
                .build()
        );
        placeOnHeldLook = sgAim.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("place-on-held-look"))
                        .description(
                            "Click the face of a placement's support block that the look already on the server can see, instead of the nearest one, so the block goes down on that look without a rotation and without the tick those rotations cost. Blocks whose placed state depends on the clicked face, like stairs, slabs, trapdoors, doors, logs, pistons and observers, always keep the nearest face so the orientation you aim at wins. Off always picks the nearest face."
                        ))
                    .defaultValue(true))
                .build()
        );
        autoSwap = sgSwap.add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("auto-swap"))
                        .description(
                            "How modules put a needed item in hand. NORMAL: visible hotbar switch. SILENT: server-side only. SILENT_ALT: SILENT plus main-inventory items. NONE: only what you hold."
                        ))
                    .defaultValue(BepSettings.AutoSwap.SILENT_ALT))
                .build()
        );
        inventorySwapSlot = sgSwap.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("inventory-swap-slot"))
                            .description(
                                "Hotbar slot SILENT_ALT stages main-inventory items into. 1-9 picks it, 0 auto-picks an empty slot. Your held slot is never used."
                            ))
                        .defaultValue(0))
                    .min(0)
                    .max(9)
                    .sliderRange(0, 9)
                    .visible(() -> autoSwap.get() == BepSettings.AutoSwap.SILENT_ALT))
                .build()
        );
        allowAirPlace = sgPlacement.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("allow-air-place"))
                        .description(
                            "Place blocks with nothing to place against by clicking the empty cell itself; 2b2t accepts it. Off is for servers whose Grim cancels air places: Surround, AutoTrap, Printer, Miner, AutoRegear, GrimScaffold, AutoPortal, PistonPush, KitMaker and HighwayBuilder then click real block faces only, and GrimAirPlace refuses. Surround/AutoTrap in Meteor mode and HighwayBuilder's Meteor fallback keep Meteor's own logic."
                        ))
                    .defaultValue(true))
                .build()
        );
        placeDelay = sgPlacement.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("place-delay"))
                        .description(
                            "Ticks between block placements for every placing module (Printer, GrimScaffold, AutoPortal and more). 1 places every tick; higher slows building."
                        ))
                    .defaultValue(1))
                .min(0)
                .max(40)
                .sliderRange(0, 10)
                .build()
        );
        containerOpenDelay = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("container-open-delay"))
                        .description(
                            "Ticks to wait for the server to confirm a container screen before clicking in it, used by KitMaker and AutoRegear. Below 5 ender chests get re-placed."
                        ))
                    .defaultValue(10))
                .min(5)
                .max(30)
                .sliderRange(5, 20)
                .build()
        );
        containerContentsDelay = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("container-contents-delay"))
                        .description(
                            "Ticks to leave a container open before its contents count as loaded, used by StashSorter and ChestTracker. Too low reads the container as empty."
                        ))
                    .defaultValue(2))
                .min(0)
                .max(40)
                .sliderRange(0, 20)
                .build()
        );
        containerCloseDelay = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("container-close-delay"))
                        .description(
                            "Ticks to stand still after closing a container before touching the next, used by StashMover and StashSorter. Also the backoff after a refused open."
                        ))
                    .defaultValue(20))
                .min(0)
                .max(100)
                .sliderRange(0, 60)
                .build()
        );
        containerTransferSpeed = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("container-transfer-speed"))
                        .description(
                            "Container clicks per tick while emptying or filling, used by StashSorter and StashMover. Higher is faster; too high makes laggy servers close the container."
                        ))
                    .defaultValue(12))
                .min(1)
                .max(64)
                .sliderRange(1, 64)
                .build()
        );
        containerClickDelay = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("container-click-delay"))
                        .description(
                            "Ticks between single inventory clicks, used by KitMaker, AutoRegear, Map Copier, Replenish, Miner, StashMover, the InventoryTweaks layout restock and AutoSmith's Interact mode. 3 holds on 2b2t; raise on high ping, or clicks outrun the server and leave items behind."
                        ))
                    .defaultValue(3))
                .min(1)
                .max(20)
                .sliderRange(1, 6)
                .build()
        );
        navTimeout = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("nav-timeout"))
                        .description(
                            "Hard cap on ticks spent walking to a single target before giving up, used by KitMaker, StashSorter and StashMover's ender chest approach. Raise it only for very long walks."
                        ))
                    .defaultValue(600))
                .min(100)
                .max(2400)
                .sliderRange(200, 1200)
                .build()
        );
        pauseOnLag = sgContainers.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("pause-on-lag"))
                        .description(
                            "Hold still while the server is lagging instead of acting into the freeze, used by StashMover, StashSorter and AutoCraft's recipe requests. Container automations also stop counting a freeze toward their wait for the server's answer."
                        ))
                    .defaultValue(true))
                .build()
        );
    }

    public static enum AutoSwap {
        NORMAL,
        SILENT,
        SILENT_ALT,
        NONE;

        private AutoSwap() {
        }
    }

    public static final class Early {
        private static volatile boolean loaded;

        private Early() {
        }

        static void markLoaded() {
            loaded = true;
        }

        public static boolean blockTelemetry() {
            return loaded ? BepSettings.blockTelemetry() : BepSettings.Early.Saved.BLOCK_TELEMETRY;
        }

        public static boolean blockRealms() {
            return loaded ? BepSettings.blockRealms() : BepSettings.Early.Saved.BLOCK_REALMS;
        }

        public static boolean debug() {
            return loaded ? BepSettings.debug() : BepSettings.Early.Saved.DEBUG;
        }

        public static void log(String msg) {
            LoggerFactory.getLogger("BepHax").info("{} {}", MsgUtil.getRawPrefix(), msg);
        }

        private static final class Saved {
            static final boolean BLOCK_TELEMETRY;
            static final boolean BLOCK_REALMS;
            static final boolean DEBUG;

            private Saved() {
            }

            private static CompoundTag read() {
                Path file = FabricLoader.getInstance().getGameDir().resolve("meteor-client").resolve("bephax.nbt");
                if (!Files.isRegularFile(file)) {
                    return new CompoundTag();
                } else {
                    try {
                        return NbtIo.read(file).getCompoundOrEmpty("settings");
                    } catch (Exception var2) {
                        LoggerFactory.getLogger("BepHax")
                            .warn(
                                "{} Could not read {} early; the privacy switches use their defaults until it loads.",
                                new Object[]{MsgUtil.getRawPrefix(), file, var2}
                            );
                        return new CompoundTag();
                    }
                }
            }

            private static boolean bool(CompoundTag settings, String name, boolean fallback) {
                for (Tag group : settings.getListOrEmpty("groups")) {
                    if (group instanceof CompoundTag g) {
                        for (Tag setting : g.getListOrEmpty("settings")) {
                            if (setting instanceof CompoundTag t && name.equals(t.getStringOr("name", ""))) {
                                return t.getBooleanOr("value", fallback);
                            }
                        }
                    }
                }

                return fallback;
            }

            static {
                CompoundTag settings = read();
                BLOCK_TELEMETRY = bool(settings, "block-telemetry", true);
                BLOCK_REALMS = bool(settings, "block-realms", false);
                DEBUG = bool(settings, "debug", false);
            }
        }
    }
}
