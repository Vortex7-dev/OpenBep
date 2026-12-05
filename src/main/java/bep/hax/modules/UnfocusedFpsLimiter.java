package bep.hax.modules;

import bep.hax.Bep;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.util.Util;

public class UnfocusedFpsLimiter extends Module {
    private static UnfocusedFpsLimiter instance;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<UnfocusedFpsLimiter.WorldRender> worldRender = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("world-render"))
                        .description(
                            "When the world is drawn. Ticks, packets and the HUD keep running when it is not; the frame costs the GPU almost nothing and chunk meshes are rebuilt when drawing resumes. Only-focused turns a background client into a GPU-free bot."
                        ))
                    .defaultValue(UnfocusedFpsLimiter.WorldRender.NOT_MINIMIZED))
                .build()
        );
    private final Setting<Integer> unfocusedFps = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("unfocused-fps"))
                        .description(
                            "The FPS limit while the game window is not focused or minimized (replaces the game's own 10 FPS minimized limit). 20 is the floor: below it chunk uploads and the 20 ticks a second fall behind."
                        ))
                    .defaultValue(30))
                .min(20)
                .max(260)
                .sliderRange(20, 120)
                .build()
        );
    private final Setting<Boolean> idleLimit = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("idle-limit"))
                        .description(
                            "Also limits an unfocused window after a while without keyboard or mouse input. The focused window always runs at the game's own max FPS."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> idleAfter = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("idle-after"))
                            .description("Minutes without input before the idle limit applies."))
                        .defaultValue(10))
                    .min(1)
                    .max(120)
                    .sliderRange(1, 60)
                    .visible(this.idleLimit::get))
                .build()
        );
    private final Setting<Integer> idleFps = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("idle-fps"))
                            .description(
                                "The FPS limit while idle and unfocused. 20 is the floor: below it chunk uploads and the 20 ticks a second fall behind."
                            ))
                        .defaultValue(30))
                    .min(20)
                    .max(260)
                    .sliderRange(20, 120)
                    .visible(this.idleLimit::get))
                .build()
        );

    public UnfocusedFpsLimiter() {
        super(Bep.CATEGORY, "unfocused-fps", "Limits the FPS while the window is unfocused or the game has had no input for a while.");
        instance = this;
    }

    public static int frameCap(long latestInputMillis) {
        UnfocusedFpsLimiter module = instance;
        if (module != null && module.isActive()) {
            boolean idle = idle(
                (Boolean)module.idleLimit.get(), latestInputMillis, Util.getMeasuringTimeMs(), ((Integer)module.idleAfter.get()).intValue() * 60000L
            );
            return cap(MeteorClient.mc.isWindowFocused(), (Integer)module.unfocusedFps.get(), idle, (Integer)module.idleFps.get());
        } else {
            return 0;
        }
    }

    static boolean idle(boolean idleLimit, long latestInputMillis, long nowMillis, long idleAfterMillis) {
        return idleLimit && (latestInputMillis == 0L || nowMillis - latestInputMillis >= idleAfterMillis);
    }

    public static boolean skipWorldRender() {
        UnfocusedFpsLimiter module = instance;
        return module != null && module.isActive()
            ? skipWorld((UnfocusedFpsLimiter.WorldRender)module.worldRender.get(), MeteorClient.mc.isWindowFocused(), MeteorClient.mc.getWindow().isMinimized())
            : false;
    }

    static boolean skipWorld(UnfocusedFpsLimiter.WorldRender mode, boolean windowActive, boolean iconified) {
        return switch (mode) {
            case ALWAYS -> false;
            case NOT_MINIMIZED -> iconified;
            case ONLY_FOCUSED -> iconified || !windowActive;
        };
    }

    static int cap(boolean windowActive, int unfocusedFps, boolean idle, int idleFps) {
        if (windowActive) {
            return 0;
        } else {
            return idle ? Math.min(idleFps, unfocusedFps) : unfocusedFps;
        }
    }

    public static enum WorldRender {
        ALWAYS,
        NOT_MINIMIZED,
        ONLY_FOCUSED;

        private WorldRender() {
        }
    }
}
