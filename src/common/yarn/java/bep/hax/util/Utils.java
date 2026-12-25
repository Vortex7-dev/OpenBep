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
import net.minecraft.util.Hand;
import net.minecraft.util.Arm;
import net.minecraft.network.message.ChatVisibility;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;
import net.minecraft.text.Text;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.common.ClientOptionsC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.PositionAndOnGround;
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
        ClientPlayNetworkHandler listener = MeteorClient.mc.getNetworkHandler();
        if (listener != null) {
            Runnable disconnect = () -> {
                if (MeteorClient.mc.getNetworkHandler() == listener && listener.getConnection().isOpen()) {
                    long closeAfter = 0L;

                    try {
                        if (disableAutoReconnect) {
                            disableAutoReconnect();
                        }
                        Packet<?> illegalPacket = (Packet<?>)(switch (illegalDisconnectMethod) {
                            case Slot -> new UpdateSelectedSlotC2SPacket(-69);
                            case Chat -> {
                                listener.sendChatMessage("\u00a7");
                                yield null;
                            }
                            case Movement -> new PositionAndOnGround(Double.NaN, Double.NaN, Double.NaN, false, false);
                            case SequenceBreak -> new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, -420, 13.37F, 69.69F);
                            case InvalidSettings -> new ClientOptionsC2SPacket(
                                new SyncedClientOptions(
                                    MeteorClient.mc.options.language,
                                    -69,
                                    (ChatVisibility)MeteorClient.mc.options.getChatVisibility().getValue(),
                                    (Boolean)MeteorClient.mc.options.getChatColors().getValue(),
                                    MeteorClient.mc.options.getSyncedOptions().playerModelParts(),
                                    (Arm)MeteorClient.mc.options.getMainArm().getValue(),
                                    MeteorClient.mc.options.getSyncedOptions().filtersText(),
                                    (Boolean)MeteorClient.mc.options.getAllowServerListing().getValue(),
                                    MeteorClient.mc.options.getSyncedOptions().particleStatus()
                                )
                            );
                        });
                        if (illegalPacket != null) {
                            listener.getConnection().send(illegalPacket, null);
                        }

                        closeAfter = DisconnectPolicy.closeDelayMillis(illegalDisconnectMethod, waitForKick);
                    } catch (RuntimeException ignored) {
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
            if (!MeteorClient.mc.isOnThread() && (waitForKick || illegalDisconnectMethod == Utils.IllegalDisconnectMethod.Chat)) {
                MeteorClient.mc.execute(disconnect);
            } else {
                disconnect.run();
            }
        }
    }

    private static void closeIllegally(ClientPlayNetworkHandler listener) {
        if (MeteorClient.mc.getNetworkHandler() == listener && listener.getConnection().isOpen()) {
            listener.getConnection().disconnect(Text.literal("[BepHax] " + Lang.tr("Illegal Disconnect")));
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

    public static int firework(MinecraftClient mc, boolean elytraRequired) {
        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) {
            return -1;
        } else if (mc.player.isUsingItem()) {
            return -2;
        } else {
            SwapManager swap = SwapManager.getInstance();
            if (swap.isActionConflictTick() && !swap.isGlideBurstOnlyConflict()) {
                return -2;
            } else if (elytraRequired && !mc.player.getInventory().getStack(38).isOf(Items.ELYTRA)) {
                FindItemResult elytra = InvUtils.findInHotbar(new Item[]{Items.ELYTRA});
                if (elytra.found() && elytra.isHotbar()) {
                    int slot = elytra.slot();
                    if (!swap.hold(FIREWORK_SWAP_OWNER, slot, 35, true, 2)) {
                        return -2;
                    } else {
                        swap.actAsHeld(slot, () -> ChestSwapReconciler.get().swap(Hand.MAIN_HAND, LogUtil::warn) >= 0);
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

    public static boolean fireworkAtHand(MinecraftClient mc) {
        if (mc.player == null) {
            return false;
        } else if (mc.player.getOffHandStack().isOf(Items.FIREWORK_ROCKET)) {
            return true;
        } else if (hotbarRocket(mc) >= 0) {
            return !SwapManager.getInstance().isForeignSession(FIREWORK_SWAP_OWNER, 34);
        } else {
            prepareFirework(mc);
            return false;
        }
    }

    public static int prepareFirework(MinecraftClient mc) {
        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) {
            return -1;
        } else if (mc.player.isUsingItem()) {
            return -2;
        } else {
            SwapManager swap = SwapManager.getInstance();
            boolean behindBurst = swap.isGlideBurstOnlyConflict();
            if (swap.isActionConflictTick() && !behindBurst) {
                return -2;
            } else if (mc.player.getOffHandStack().isOf(Items.FIREWORK_ROCKET)) {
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

    public static boolean usePreparedFirework(int slot, Predicate<Hand> light) {
        if (slot == 40) {
            return light.test(Hand.OFF_HAND);
        } else {
            SwapManager swap = SwapManager.getInstance();
            if (swap.isGlideBurstOnlyConflict()) {
                return swap.borrow(FIREWORK_SWAP_OWNER, slot, () -> light.test(Hand.MAIN_HAND));
            } else {
                boolean lit;
                try {
                    lit = swap.actAsHeld(slot, () -> light.test(Hand.MAIN_HAND));
                } finally {
                    swap.releaseNow(FIREWORK_SWAP_OWNER);
                }

                return lit;
            }
        }
    }

    private static boolean lightFirework(Hand hand) {
        if (MeteorClient.mc.player.getStackInHand(hand).isOf(Items.FIREWORK_ROCKET)
            && MeteorClient.mc.interactionManager.interactItem(MeteorClient.mc.player, hand).isAccepted()) {
            MeteorClient.mc.player.swingHand(hand);
            return true;
        } else {
            return false;
        }
    }

    private static int hotbarRocket(MinecraftClient mc) {
        PlayerInventory inventory = mc.player.getInventory();
        DeepSwapManager deep = DeepSwapManager.getInstance();
        int selected = BepCompat.selectedSlot(inventory);
        if (inventory.getStack(selected).isOf(Items.FIREWORK_ROCKET) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, selected)) {
            return selected;
        } else {
            for (int slot = 0; slot < 9; slot++) {
                if (inventory.getStack(slot).isOf(Items.FIREWORK_ROCKET) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, slot)) {
                    return slot;
                }
            }

            return -1;
        }
    }

    private static int inventoryRocket(MinecraftClient mc) {
        PlayerInventory inventory = mc.player.getInventory();
        DeepSwapManager deep = DeepSwapManager.getInstance();

        for (int slot = 9; slot < 36; slot++) {
            if (Replenish.flightRocket(inventory.getStack(slot)) && !deep.isReservedByOther(FIREWORK_SWAP_OWNER, slot)) {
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

    public static void setPressed(KeyBinding key, boolean pressed) {
        key.setPressed(pressed);
        Input.setKeyState(key, pressed);
    }

    public static Vec3d positionInDirection(Vec3d pos, double yaw, double distance) {
        Vec3d offset = yawToDirection(yaw).multiply(distance);
        return pos.add(offset);
    }

    public static Vec3d yawToDirection(double yaw) {
        yaw = yaw * Math.PI / 180.0;
        double x = -Math.sin(yaw);
        double z = Math.cos(yaw);
        return new Vec3d(x, 0.0, z);
    }

    public static double distancePointToDirection(Vec3d point, Vec3d direction, @Nullable Vec3d start) {
        if (start == null) {
            start = Vec3d.ZERO;
        }

        point = point.multiply(new Vec3d(1.0, 0.0, 1.0));
        start = start.multiply(new Vec3d(1.0, 0.0, 1.0));
        direction = direction.multiply(new Vec3d(1.0, 0.0, 1.0));
        Vec3d directionVec = point.subtract(start);
        double projectionLength = directionVec.dotProduct(direction) / direction.lengthSquared();
        Vec3d projection = direction.multiply(projectionLength);
        Vec3d perp = directionVec.subtract(projection);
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
        } catch (UnknownServiceException | MalformedURLException ignored) {
        } catch (Exception webhookError) {
            LogUtil.warn("Discord webhook request failed (" + webhookError.getClass().getSimpleName() + ").");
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
