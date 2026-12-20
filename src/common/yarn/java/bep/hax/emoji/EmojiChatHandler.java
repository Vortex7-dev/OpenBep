package bep.hax.emoji;

import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.text.Text;

public class EmojiChatHandler {
    public static final EmojiChatHandler INSTANCE = new EmojiChatHandler();

    private EmojiChatHandler() {
    }

    @EventHandler
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (EmojiData.enabled()) {
            Text message = event.getMessage();
            Text expanded = EmojiData.expandText(message);
            if (expanded != message) {
                event.setMessage(expanded);
            }
        }
    }
}
