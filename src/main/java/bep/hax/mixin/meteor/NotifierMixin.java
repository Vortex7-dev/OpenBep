package bep.hax.mixin.meteor;

import bep.hax.util.Utils;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.misc.Notifier;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.util.ArrayListDeque;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {Notifier.class},
    remap = false
)
public abstract class NotifierMixin extends Module {
    @Shadow
    @Final
    private SettingGroup sgJoinsLeaves;
    @Shadow
    @Final
    private ArrayListDeque<Component> messageQueue;
    @Shadow
    @Final
    private Setting<Boolean> simpleNotifications;
    @Unique
    private volatile int bephax$generation;
    @Unique
    @Nullable
    private Setting<Boolean> greeterNotifications = null;
    @Unique
    @Nullable
    private Setting<Utils.TextFormat> notificationFormatting = null;
    @Unique
    @Nullable
    private Setting<Boolean> highlightMentions = null;
    @Unique
    @Nullable
    private Setting<Boolean> mentionSound = null;
    @Unique
    @Nullable
    private Setting<Double> mentionVolume = null;
    @Unique
    private final String[] prefixGreetings = new String[]{"Hello", "Hi", "Welcome", "Howdy", "Yo", "Sup", "Greetings", "Hey", "Hola", "Hiya"};
    @Unique
    private final String[] suffixGreetings = new String[]{
        "joined", "arrived", "showed up", "connected", "appeared", "is here", "came through", "made it", "logged in", "logged on", "pulled up"
    };
    @Unique
    private final String[] prefixFarewells = new String[]{
        "Goodbye", "Bye", "Sayonara", "Later", "Cya", "Farewell", "Adios", "Catch you later", "So long", "Take care", "Toodles", "See ya", "See you later"
    };
    @Unique
    private final String[] suffixFarewells = new String[]{"left", "disconnected", "peaced out", "logged out", "departed", "signed off", "split", "logged off"};

    public NotifierMixin(Category category, String name, String desc) {
        super(category, name, desc);
    }

    @Inject(
        method = {"<init>"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/systems/modules/misc/Notifier;simpleNotifications:Lmeteordevelopment/meteorclient/settings/Setting;",
            shift = Shift.AFTER
        )}
    )
    private void addGreeterSettings(CallbackInfo ci) {
        this.greeterNotifications = this.sgJoinsLeaves
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("greeter-style-notifications"))
                            .description("Use greeter-style messages for join/leave notifications."))
                        .defaultValue(true))
                    .build()
            );
        this.notificationFormatting = this.sgJoinsLeaves
            .add(
                ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                    .name("greeter-notification-formatting"))
                                .description("Which text formatting to apply to greeter-style notifications."))
                            .defaultValue(Utils.TextFormat.Italic))
                        .visible(() -> this.greeterNotifications != null && (Boolean)this.greeterNotifications.get()))
                    .build()
            );
        this.highlightMentions = this.sgJoinsLeaves
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("highlight-mentions")).description("Highlights messages containing your name in bold."))
                        .defaultValue(true))
                    .build()
            );
        this.mentionSound = this.sgJoinsLeaves
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("mention-sound")).description("Play a sound when your name is mentioned."))
                            .defaultValue(false))
                        .visible(() -> this.highlightMentions != null && (Boolean)this.highlightMentions.get()))
                    .build()
            );
        this.mentionVolume = this.sgJoinsLeaves
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("mention-volume"))
                            .description("Volume of the mention sound."))
                        .defaultValue(1.0)
                        .min(0.0)
                        .max(2.0)
                        .sliderMin(0.0)
                        .sliderMax(2.0)
                        .visible(
                            () -> this.highlightMentions != null
                                && (Boolean)this.highlightMentions.get()
                                && this.mentionSound != null
                                && (Boolean)this.mentionSound.get()
                        ))
                    .build()
            );
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("HEAD")}
    )
    private void onDeactivateBepHax(CallbackInfo ci) {
        this.bephax$generation++;
    }

    @Unique
    private void bephax$enqueue(Component c) {
        ClientPacketListener connection = this.mc.getConnection();
        int generation = this.bephax$generation;
        this.mc.execute(() -> {
            if (this.isActive() && this.mc.getConnection() == connection && generation == this.bephax$generation) {
                this.messageQueue.addLast(c);
            }
        });
    }

    @Inject(
        method = {"createJoinNotifications"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void greetPlayers(ClientboundPlayerInfoUpdatePacket packet, CallbackInfo ci) {
        ci.cancel();

        for (Entry entry : packet.newEntries()) {
            if (entry.profile() != null) {
                String name = entry.profile().name();
                if (this.greeterNotifications != null && (Boolean)this.greeterNotifications.get()) {
                    String format = this.notificationFormatting == null ? "\u00a7o" : ((Utils.TextFormat)this.notificationFormatting.get()).label;
                    int luckyInt = ThreadLocalRandom.current().nextInt(3);
                    if (luckyInt == 0) {
                        String greeting = this.suffixGreetings[ThreadLocalRandom.current().nextInt(this.suffixGreetings.length)];
                        this.bephax$enqueue(
                            Component.nullToEmpty(
                                "\u00a78<"
                                    + Utils.rCC()
                                    + "\u00a7o\u2728\u00a7r\u00a78> \u00a7a"
                                    + format
                                    + name
                                    + " \u00a77"
                                    + format
                                    + greeting
                                    + "\u00a7a"
                                    + format
                                    + "."
                            )
                        );
                    } else {
                        String greeting = this.prefixGreetings[ThreadLocalRandom.current().nextInt(this.prefixGreetings.length)];
                        this.bephax$enqueue(
                            Component.nullToEmpty(
                                "\u00a78<"
                                    + Utils.rCC()
                                    + "\u00a7o\u2728\u00a7r\u00a78> \u00a77"
                                    + format
                                    + greeting
                                    + ", \u00a7a"
                                    + format
                                    + name
                                    + "\u00a77"
                                    + format
                                    + "."
                            )
                        );
                    }
                } else {
                    this.bephax$enqueue(
                        Component.nullToEmpty(this.simpleNotifications.get() ? "\u00a77[\u00a7a+\u00a77] " + name : "\u00a7f" + name + "\u00a77 joined.")
                    );
                }
            }
        }
    }

    @Inject(
        method = {"createLeaveNotification"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bidFarewell(ClientboundPlayerInfoRemovePacket packet, CallbackInfo ci) {
        ci.cancel();
        if (this.mc.getConnection() != null) {
            for (UUID id : packet.profileIds()) {
                PlayerInfo player = this.mc.getConnection().getPlayerInfo(id);
                if (player != null) {
                    String name = player.getProfile().name();
                    if (this.greeterNotifications != null && (Boolean)this.greeterNotifications.get()) {
                        String format = this.notificationFormatting == null ? "\u00a7o" : ((Utils.TextFormat)this.notificationFormatting.get()).label;
                        int luckyInt = ThreadLocalRandom.current().nextInt(3);
                        if (luckyInt == 0) {
                            String farewell = this.suffixFarewells[ThreadLocalRandom.current().nextInt(this.suffixFarewells.length)];
                            this.bephax$enqueue(
                                Component.nullToEmpty(
                                    "\u00a78<"
                                        + Utils.rCC()
                                        + "\u00a7o\u2728\u00a7r\u00a78> \u00a7c"
                                        + format
                                        + name
                                        + " \u00a77"
                                        + format
                                        + farewell
                                        + "\u00a7c"
                                        + format
                                        + "."
                                )
                            );
                        } else {
                            String farewell = this.prefixFarewells[ThreadLocalRandom.current().nextInt(this.prefixFarewells.length)];
                            this.bephax$enqueue(
                                Component.nullToEmpty(
                                    "\u00a78<"
                                        + Utils.rCC()
                                        + "\u00a7o\u2728\u00a7r\u00a78> \u00a77"
                                        + format
                                        + farewell
                                        + ", \u00a7c"
                                        + format
                                        + name
                                        + "\u00a77"
                                        + format
                                        + "."
                                )
                            );
                        }
                    } else {
                        this.bephax$enqueue(
                            Component.nullToEmpty(this.simpleNotifications.get() ? "\u00a77[\u00a7c-\u00a77] " + name : "\u00a7f" + name + "\u00a77 left.")
                        );
                    }
                }
            }
        }
    }
}
