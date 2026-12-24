package bep.hax.util;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import net.fabricmc.loader.api.FabricLoader;

public final class ViaProtocolUtil {
    public static final int PROTOCOL_1_9 = 107;
    public static final int PROTOCOL_1_18_2 = 758;
    public static final int PROTOCOL_1_21_1 = 767;
    public static final int PROTOCOL_1_21_2 = 768;
    public static final int PROTOCOL_1_21_4 = 769;
    public static final int UNKNOWN = -1;
    private static final String VFP = "com.viaversion.viafabricplus.";
    private static final String[][] SHAPES = new String[][]{
        {"com.viaversion.viafabricplus.ViaFabricPlus", "api", "com.viaversion.viafabricplus.api.ViaFabricPlusAPI", "targetVersion"},
        {"com.viaversion.viafabricplus.ViaFabricPlus", "getImpl", "com.viaversion.viafabricplus.api.ViaFabricPlusBase", "getTargetVersion"},
        {null, null, "com.viaversion.viafabricplus.protocoltranslator.ProtocolTranslator", "getTargetVersion"}
    };
    private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("viafabricplus");
    private static Method holder;
    private static Method target;
    private static Method getVersion;
    private static volatile boolean resolved;

    private ViaProtocolUtil() {
    }

    public static boolean isPresent() {
        return LOADED;
    }

    public static int targetProtocol() {
        if (!LOADED) {
            return -1;
        } else {
            if (!resolved) {
                resolve();
            }

            if (target == null) {
                return -1;
            } else {
                try {
                    Object owner = null;
                    if (holder != null) {
                        owner = holder.invoke(null);
                        if (owner == null) {
                            return -1;
                        }
                    }

                    Object version = target.invoke(owner);
                    if (version == null) {
                        return -1;
                    } else {
                        return getVersion.invoke(version) instanceof Integer number && number >= 0 ? number : -1;
                    }
                } catch (Throwable ignored) {
                    return -1;
                }
            }
        }
    }

    public static boolean atMost(int protocol) {
        int target = targetProtocol();
        return target != UNKNOWN && target <= protocol;
    }

    /** ViaFabricPlus 1.21.4 and older replaces the client's click packet with its own, so the vanilla packet is never sent. */
    public static boolean hidesClickPackets() {
        int protocol = targetProtocol();
        return LOADED && protocol >= 0 && protocol <= PROTOCOL_1_21_4;
    }

    public static boolean isLegacyBand(int protocol) {
        return protocol >= 107 && protocol < 758;
    }

    private static synchronized void resolve() {
        if (!resolved) {
            for (String[] shape : SHAPES) {
                try {
                    Method h = null;
                    if (shape[0] != null) {
                        h = Class.forName(shape[0]).getMethod(shape[1]);
                        if (!Modifier.isStatic(h.getModifiers())) {
                            continue;
                        }
                    }

                    Method t = Class.forName(shape[2]).getMethod(shape[3]);
                    if (h != null || Modifier.isStatic(t.getModifiers())) {
                        Method v = t.getReturnType().getMethod("getVersion");
                        holder = h;
                        target = t;
                        getVersion = v;
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }

            if (target == null) {
                LogUtil.warn(
                    "ViaFabricPlus is loaded but none of its known APIs (api().targetVersion(), getImpl().getTargetVersion(), ProtocolTranslator.getTargetVersion()) is present; protocol-dependent behaviour assumes the native protocol."
                );
            }

            resolved = true;
        }
    }
}
