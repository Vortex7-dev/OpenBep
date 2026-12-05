package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.WordFilter;
import bep.hax.util.WordFilterText;
import java.util.EnumSet;
import java.util.List;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;

public class WordBlacklist extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgWhere = this.settings.createGroup("Where");
    private final Setting<List<String>> words = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("words"))
                        .description("One entry per word or phrase. \"word\" takes it out of the text, \"word=replacement\" swaps it. Case is ignored."))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> wholeWords = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("whole-words"))
                            .description("Match a word only where it stands alone. Off also matches it inside longer words."))
                        .defaultValue(true))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> dropMessages = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("drop-messages"))
                            .description(
                                "Hide a whole chat message or direct message that holds a word listed without a replacement, instead of only taking the word out."
                            ))
                        .defaultValue(false))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> chat = this.sgWhere
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("chat"))
                            .description("Filter received chat."))
                        .defaultValue(true))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> directMessages = this.sgWhere
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("direct-messages"))
                            .description("Filter the conversations shown in LiveMessage windows. The saved history keeps the real text."))
                        .defaultValue(true))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> nametags = this.sgWhere
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("nametags"))
                            .description("Filter player, entity and item names above heads, vanilla's and the Nametags module's."))
                        .defaultValue(true))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private final Setting<Boolean> signs = this.sgWhere
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("signs"))
                            .description("Filter the text drawn on signs and hanging signs."))
                        .defaultValue(true))
                    .onChanged(v -> this.sync()))
                .build()
        );
    private boolean running;

    public WordBlacklist() {
        super(
            Bep.CATEGORY,
            "word-blacklist",
            "Takes the words you list out of chat, direct messages, nametags and signs, or swaps them for your own. Only what you see changes."
        );
    }

    public void onActivate() {
        this.running = true;
        this.sync();
    }

    public void onDeactivate() {
        this.running = false;
        WordFilter.disable();
        WordFilterText.reset();
        this.refreshChat();
    }

    private void sync() {
        if (this.running) {
            EnumSet<WordFilter.Surface> surfaces = EnumSet.noneOf(WordFilter.Surface.class);
            if ((Boolean)this.chat.get()) {
                surfaces.add(WordFilter.Surface.CHAT);
            }

            if ((Boolean)this.directMessages.get()) {
                surfaces.add(WordFilter.Surface.DIRECT_MESSAGES);
            }

            if ((Boolean)this.nametags.get()) {
                surfaces.add(WordFilter.Surface.NAMETAGS);
            }

            if ((Boolean)this.signs.get()) {
                surfaces.add(WordFilter.Surface.SIGNS);
            }

            WordFilter.configure((List<String>)this.words.get(), (Boolean)this.wholeWords.get(), (Boolean)this.dropMessages.get(), surfaces);
            this.refreshChat();
        }
    }

    private void refreshChat() {
        if (this.mc.inGameHud != null) {
            this.mc.inGameHud.getChatHud().reset();
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (WordFilter.drops(WordFilter.Surface.CHAT, event.getMessage().getString())) {
            event.cancel();
        }
    }
}
