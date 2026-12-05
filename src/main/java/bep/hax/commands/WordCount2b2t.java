package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class WordCount2b2t extends Command {
    private static final String API_ENDPOINT = "/chats/word-count?word=";

    public WordCount2b2t() {
        super("wordcount2b2t", "Check how many times a word was said on 2b2t.", new String[]{"wordcount", "wc"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(argument("word", StringArgumentType.word()).executes(ctx -> {
            this.executeWordCount((String)ctx.getArgument("word", String.class));
            return 1;
        }));
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a75Usage: \u00a7d/wordcount <word> \u00a78(4-30 chars)"));
            return 1;
        });
    }

    private void executeWordCount(String word) {
        MeteorExecutor.execute(() -> {
            if (word.length() < 4) {
                ApiHandler.sendResponse(Lang.tr("\u00a7cWord must be at least 4 characters"));
            } else if (word.length() > 30) {
                ApiHandler.sendResponse(Lang.tr("\u00a7cWord must be at most 30 characters"));
            } else {
                String encoded = URLEncoder.encode(word, StandardCharsets.UTF_8);
                String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/chats/word-count?word=" + encoded);
                if (response != null) {
                    if (response.equals("204 Undocumented")) {
                        ApiHandler.sendResponse(Lang.f("\u00a75'%s' \u00a77never said in chat", word));
                    } else {
                        try {
                            Gson gson = new Gson();
                            WordCount2b2t.CountResponse count = (WordCount2b2t.CountResponse)gson.fromJson(response, WordCount2b2t.CountResponse.class);
                            if (count == null) {
                                ApiHandler.sendResponse(Lang.tr("\u00a77Unable to fetch word count"));
                                return;
                            }

                            NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
                            ApiHandler.sendResponse(Lang.f("\u00a75'%s' \u00a77said \u00a7d%s\u00a77 times", word, nf.format(count.count)));
                        } catch (Exception var6) {
                            ApiHandler.sendErrorResponse();
                            LogUtil.error("Parse error: " + var6.getMessage(), "WordCount2b2t");
                        }
                    }
                }
            }
        });
    }

    private record CountResponse(long count) {
    }
}
