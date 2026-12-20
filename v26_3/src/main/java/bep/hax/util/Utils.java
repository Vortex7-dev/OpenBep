package bep.hax.util;

import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.modules.Replenish;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownServiceException;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import javax.net.ssl.HttpsURLConnection;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class Utils {
    private static final Random RANDOM = new Random();
    public static final boolean XAERO_AVAILABLE = FabricLoader.getInstance().isModLoaded("xaeroworldmap")
        && FabricLoader.getInstance().isModLoaded("xaerominimap");
    public static final int CLICK_BLOCKED = -2;
    public static final Object FIREWORK_SWAP_OWNER = new Object();
    private static HotbarFetch rocketFetch;

    public Utils() {
    }

    public static String rCC() {
        String color = "\u00a77";
        Utils.TextColor[] colors = Utils.TextColor.values();

        while (color.equals("\u00a70") || color.equals("\u00a78") || color.equals("\u00a77")) {
            int luckyIndex = RANDOM.nextInt(colors.length);
            color = colors[luckyIndex].label;
        }

        return color;
    }

    public static void illegalDisconnect(boolean disableAutoReconnect, Utils.IllegalDisconnectMethod illegalDisconnectMethod) {
        illegalDisconnect(disableAutoReconnect, illegalDisconnectMethod, false);
    }

    public static void illegalDisconnect(boolean disableAutoReconnect, Utils.IllegalDisconnectMethod illegalDisconnectMethod, boolean waitForKick) {
        ClientPacketListener listener = MeteorClient.mc.getConnection();
        if (listener != null) {
            Runnable disconnect = () -> {
                if (MeteorClient.mc.getConnection() == listener && listener.getConnection().isConnected()) {
                    long closeAfter = 0L;

                    try {
                        if (disableAutoReconnect) {
                            disableAutoReconnect();
                        }
                        Packet<?> illegalPacket = (Packet<?>)(switch (illegalDisconnectMethod) {
                            case Slot -> new ServerboundSetCarriedItemPacket(-69);
                            case Chat -> {
                                listener.sendChat("\u00a7");
                                yield null;
                            }
                            case Movement -> new Pos(Double.NaN, Double.NaN, Double.NaN, false, false);
                            case SequenceBreak -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, -420, 13.37F, 69.69F);
                            case InvalidSettings -> new ServerboundClientInformationPacket(
                                new ClientInformation(
                                    MeteorClient.mc.options.languageCode,
                                    -69,
                                    (ChatVisiblity)MeteorClient.mc.options.chatVisibility().get(),
                                    (Boolean)MeteorClient.mc.options.chatColors().get(),
                                    MeteorClient.mc.options.buildPlayerInformation().modelCustomisation(),
                                    (HumanoidArm)MeteorClient.mc.options.mainHand().get(),
                                    MeteorClient.mc.options.buildPlayerInformation().textFilteringEnabled(),
                                    (Boolean)MeteorClient.mc.options.allowServerListing().get(),
                                    MeteorClient.mc.options.buildPlayerInformation().particleStatus()
                                )
                            );
                        });
                        if (illegalPacket != null) {
                            listener.getConnection().send(illegalPacket, null);
                        }

                        closeAfter = DisconnectPolicy.closeDelayMillis(illegalDisconnectMethod, waitForKick);
                    } catch (RuntimeException var10) {
                        LogUtil.warn("Illegal disconnect failed; closing the connection locally.");
                    } finally {
                        if (closeAfter <= 0L) {
                            closeIllegally(listener);
                        } else {
                            CompletableFuture.delayedExecutor(closeAfter, TimeUnit.MILLISECONDS, MeteorClient.mc).execute(() -> closeIllegally(listener));
                        }
                    }
                }
            };
            if (!MeteorClient.mc.isSameThread() && (waitForKick || illegalDisconnectMethod == Utils.IllegalDisconnectMethod.Chat)) {
                MeteorClient.mc.execute(disconnect);
            } else {
                disconnect.run();
            }
        }
    }

    private static void closeIllegally(ClientPacketListener listener) {
        if (MeteorClient.mc.getConnection() == listener && listener.getConnection().isConnected()) {
            listener.getConnection().disconnect(Component.literal("[BepHax] " + Lang.tr("Illegal Disconnect")));
        }
    }

    public static void disableAutoReconnect() {
        Modules mods = Modules.get();
        if (mods != null) {
            AutoReconnect atrc = (AutoReconnect)mods.get(AutoReconnect.class);
            if (atrc != null && atrc.isActive()) {
                atrc.toggle();
            }
        }
    }

    public static int firework(Minecraft mc, boolean elytraRequired) {
        if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
            return -1;
        } else if (mc.player.isUsingItem()) {
            return -2;
        } else {
            SwapManager swap = SwapManager.getInstance();
            if (swap.isActionConflictTick() && !swap.isGlideBurstOnlyConflict()) {
                return -2;
            } else if (elytraRequired && !mc.player.getInventory().getItem(38).is(Items.ELYTRA)) {
                FindItemResult elytra = InvUtils.findInHotbar(new Item[]{Items.ELYTRA});
                if (elytra.found() && elytra.isHotbar()) {
                    int slot = elytra.slot();
                    if (!swap.hold(FIREWORK_SWAP_OWNER, slot, 35, true, 2)) {
                        return -2;
                    } else {
                        swap.actAsHeld(slot, () -> ChestSwapReconciler.get().swap(InteractionHand.MAIN_HAND, LogUtil::warn) >= 0);
                        swap.releaseNow(FIREWORK_SWAP_OWNER);
                        return -2;
                    }
                } else {
                    return -1;
                }
            } else {
                int rocket = prepareFirework(mc);
                if (rocket < 0) {
                    return rocket;
                } else if (!usePreparedFirework(rocket, Utils::lightFirework)) {
                    return -2;
                } else {
                    DeepSwapManager.getInstance().scheduleRestore(FIREWORK_SWAP_OWNER, 4);
                    return 200;
                }
            }
        }
    }

    public static boolean fireworkAtHand(Minecraft mc) {
        if (mc.player == null) {
            return false;
        } else if (mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
            return true;
        } else if (hotbarRocket(mc) >= 0) {
            return !SwapManager.getInstance().isForeignSession(FIREWORK_SWAP_OWNER, 34);
        } else {
            prepareFirework(mc);
            return false;
        }
    }

    public static int prepareFirework(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
            return -1;
        } else if (mc.player.isUsingItem()) {
            return -2;
        } else {
            SwapManager swap = SwapManager.getInstance();
            boolean behindBurst = swap.isGlideBurstOnlyConflict();
            if (swap.isActionConflictTick() && !behindBurst) {
                return -2;
            } else if (mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
                return 40;
            } else {
                int slot = hotbarRocket(mc);
                if (slot < 0) {
                    int source = inventoryRocket(mc);
                    if (source < 0) {
                        return -1;
                    } else if (swap.isActionConflictTick()) {
                        return -2;
                    } else {
                        if (HotbarFetch.emptyRoom() >= 0) {
                            rocketFetch().fetch(source);
                        } else {
                            DeepSwapManager.getInstance().stage(FIREWORK_SWAP_OWNER, source, 35, 4, true, -1);
                        }

                        return -2;
                    }
                } else {
                    return (behindBurst ? swap.canBorrow(FIREWORK_SWAP_OWNER, slot) : swap.hold(FIREWORK_SWAP_OWNER, slot, 35, true, 2)) ? slot : -2;
                }
            }
        }
    }

    public static boolean usePreparedFirework(int slot, Predicate<InteractionHand> light) {
        if (slot == 40) {
            return light.test(InteractionHand.OFF_HAND);
        } else {
            SwapManager swap = SwapManager.getInstance();
            if (swap.isGlideBurstOnlyConflict()) {
                return swap.borrow(FIREWORK_SWAP_OWNER, slot, () -> light.test(InteractionHand.MAIN_HAND));
            } else {
                boolean var3;
                try {
                    var3 = swap.actAsHeld(slot, () -> light.test(InteractionHand.MAIN_HAND));
                } finally {
                    swap.releaseNow(FIREWORK_SWAP_OWNER);
                }

                return var3;
            }
        }
    }

    private static boolean lightFirework(InteractionHand hand) {
        if (MeteorClient.mc.player.getItemInHand(hand).is(Items.FIREWORK_ROCKET)
            && MeteorClient.mc.gameMode.useItem(MeteorClient.mc.player, hand).consumesAction()) {
            MeteorClient.mc.player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            return true;
        } else {
            return false;
        }
    }

    private static int hotbarRocket(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        DeepSwapManager deep = DeepSwapManager.getInstance();
        int selected = inventory.getSelectedSlot();
        if (inventory.getItem(selected).is(Items.FIREWORK_ROCKET) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, selected)) {
            return selected;
        } else {
            for (int slot = 0; slot < 9; slot++) {
                if (inventory.getItem(slot).is(Items.FIREWORK_ROCKET) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, slot)) {
                    return slot;
                }
            }

            return -1;
        }
    }

    private static int inventoryRocket(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        DeepSwapManager deep = DeepSwapManager.getInstance();

        for (int slot = 9; slot < 36; slot++) {
            if (Replenish.flightRocket(inventory.getItem(slot)) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, slot)) {
                return slot;
            }
        }

        return -1;
    }

    private static HotbarFetch rocketFetch() {
        if (rocketFetch == null) {
            rocketFetch = new HotbarFetch(FIREWORK_SWAP_OWNER, true, slot -> {});
        }

        return rocketFetch;
    }

    public static void setPressed(KeyMapping key, boolean pressed) {
        key.setDown(pressed);
        Input.setKeyState(key, pressed);
    }

    public static Vec3 positionInDirection(Vec3 pos, double yaw, double distance) {
        Vec3 offset = yawToDirection(yaw).scale(distance);
        return pos.add(offset);
    }

    public static Vec3 yawToDirection(double yaw) {
        yaw = yaw * Math.PI / 180.0;
        double x = -Math.sin(yaw);
        double z = Math.cos(yaw);
        return new Vec3(x, 0.0, z);
    }

    public static double distancePointToDirection(Vec3 point, Vec3 direction, @Nullable Vec3 start) {
        if (start == null) {
            start = Vec3.ZERO;
        }

        point = point.multiply(new Vec3(1.0, 0.0, 1.0));
        start = start.multiply(new Vec3(1.0, 0.0, 1.0));
        direction = direction.multiply(new Vec3(1.0, 0.0, 1.0));
        Vec3 directionVec = point.subtract(start);
        double projectionLength = directionVec.dot(direction) / direction.lengthSqr();
        Vec3 projection = direction.scale(projectionLength);
        Vec3 perp = directionVec.subtract(projection);
        return perp.length();
    }

    public static double angleOnAxis(double yaw) {
        if (yaw < 0.0) {
            yaw += 360.0;
        }

        return Math.round(yaw / 45.0) * 45L;
    }

    public static float smoothRotation(double current, double target, double rotationScaling) {
        double difference = angleDifference(target, current);
        return (float)(current + difference * rotationScaling);
    }

    public static double angleDifference(double target, double current) {
        double diff = (target - current + 180.0) % 360.0 - 180.0;
        return diff < -180.0 ? diff + 360.0 : diff;
    }

    public static void sendWebhook(String webhookURL, String title, String message, String pingID, String playerName) {
        String json = "";
        json = json
            + "{\"embeds\": [{\"title\": \""
            + jsonEscape(title)
            + "\",\"description\": \""
            + jsonEscape(message)
            + "\",\"color\": 15258703,\"footer\": {\"text\": \"From: "
            + jsonEscape(playerName)
            + "\"}}]}";
        sendRequest(webhookURL, json);
        if (pingID != null) {
            json = "{\"content\": \"<@" + jsonEscape(pingID) + ">\"}";
            sendRequest(webhookURL, json);
        }
    }

    private static String jsonEscape(String value) {
        if (value == null) {
            return "";
        } else {
            StringBuilder sb = new StringBuilder(value.length());

            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '\t':
                        sb.append("\\t");
                        break;
                    case '\n':
                        sb.append("\\n");
                        break;
                    case '\r':
                        sb.append("\\r");
                        break;
                    case '"':
                        sb.append("\\\"");
                        break;
                    case '\\':
                        sb.append(i + 1 < value.length() && value.charAt(i + 1) == 'n' ? "\\" : "\\\\");
                        break;
                    default:
                        if (c < ' ') {
                            sb.append(String.format("\\u%04x", Integer.valueOf(c)));
                        } else {
                            sb.append(c);
                        }
                }
            }

            return sb.toString();
        }
    }

    private static void sendRequest(String webhookURL, String json) {
        HttpsURLConnection con = null;

        try {
            URL url = URI.create(webhookURL).toURL();
            con = (HttpsURLConnection)url.openConnection();
            con.setConnectTimeout(5000);
            con.setReadTimeout(10000);
            con.addRequestProperty("Content-Type", "application/json");
            con.addRequestProperty("User-Agent", "Mozilla");
            con.setDoOutput(true);
            con.setRequestMethod("POST");

            try (OutputStream stream = con.getOutputStream()) {
                stream.write(json.getBytes(StandardCharsets.UTF_8));
            }

            InputStream in = con.getInputStream();
            if (in != null) {
                in.close();
            }
        } catch (UnknownServiceException | MalformedURLException var15) {
        } catch (Exception var16) {
            LogUtil.warn("Discord webhook request failed (" + var16.getClass().getSimpleName() + ").");
        } finally {
            if (con != null) {
                con.disconnect();
            }
        }
    }

    public static enum IllegalDisconnectMethod {
        Slot,
        Chat,
        Movement,
        SequenceBreak,
        InvalidSettings;

        private IllegalDisconnectMethod() {
        }
    }

    public static enum TextColor {
        Black("\u00a70"),
        White("\u00a7f"),
        Gray("\u00a78"),
        Light_Gray("\u00a77"),
        Dark_Green("\u00a72"),
        Green("\u00a7a"),
        Dark_Aqua("\u00a73"),
        Aqua("\u00a7b"),
        Dark_Blue("\u00a71"),
        Blue("\u00a79"),
        Dark_Red("\u00a74"),
        Red("\u00a7c"),
        Dark_Purple("\u00a75"),
        Purple("\u00a7d"),
        Gold("\u00a76"),
        Yellow("\u00a7e"),
        Random("");

        public final String label;

        private TextColor(String label) {
            this.label = label;
        }
    }

    public static enum TextFormat {
        Plain(""),
        Italic("\u00a7o"),
        Bold("\u00a7l"),
        Underline("\u00a7n"),
        Strikethrough("\u00a7m"),
        Obfuscated("\u00a7k");

        public final String label;

        private TextFormat(String label) {
            this.label = label;
        }
    }
}
