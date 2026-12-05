package bep.hax.modules;

import bep.hax.Bep;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.awt.Desktop.Action;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;

public class WebChat extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgServer = this.settings.createGroup("Server");
    private final SettingGroup sgFilters = this.settings.createGroup("Filters");
    private final Setting<Integer> port = this.sgServer
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("port")).description("Port for the web server.")).defaultValue(8765))
                .range(1024, 65535)
                .sliderRange(8000, 9000)
                .build()
        );
    private final Setting<Boolean> openBrowserButton = this.sgServer
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("open-in-browser"))
                        .description("Toggle this to open the web chat in your browser."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> showTimestamps = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("timestamps"))
                        .description("Show timestamps for messages."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showCoordinates = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-coordinates"))
                        .description("Show current coordinates with dimension conversion."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> maxMessages = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("max-messages")).description("Maximum number of messages to keep in history.")).defaultValue(1000))
                .range(50, 5000)
                .sliderRange(100, 2000)
                .build()
        );
    private final Setting<Boolean> showPlayerMessages = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-player-messages"))
                        .description("Show player chat messages."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showSystemMessages = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-system-messages"))
                        .description("Show system messages."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showDeathMessages = this.sgFilters
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-death-messages"))
                        .description("Show death messages."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> hideChatInGame = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("hide-in-game-chat"))
                        .description("Hide the in-game chat HUD when web chat is active."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<String> pageTitle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                            .name("page-title"))
                        .description("Title shown in browser tab (uses server address if empty)."))
                    .defaultValue(""))
                .build()
        );
    private final Setting<Boolean> persistEnabled = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("persist-enabled"))
                        .description("Keep module enabled between game sessions (WARNING: May cause server hosting issues)."))
                    .defaultValue(false))
                .build()
        );
    private HttpServer server;
    private ExecutorService executor;
    private final List<WebChat.ChatMessage> messageHistory = new ArrayList<>();
    private long nextMessageId;
    private final ChatInteraction chat = ChatInteraction.get();
    private volatile WebChatSession session;
    private final String sessionToken = WebChatSession.newToken();
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final Gson gson = new Gson();
    private volatile boolean serverRunning = false;
    private volatile int currentX = 0;
    private volatile int currentY = 0;
    private volatile int currentZ = 0;
    private volatile String currentDimension = "Overworld";

    public WebChat() {
        super(Bep.CATEGORY, "web-chat", "Displays Minecraft chat in a web browser with coordinate tracking.");
    }

    public Module fromTag(CompoundTag tag) {
        super.fromTag(tag);
        if (!(Boolean)this.persistEnabled.get() && this.isActive() && !Utils.canUpdate()) {
            this.toggle();
        }

        return this;
    }

    public void onActivate() {
        try {
            Class.forName("com.sun.net.httpserver.HttpServer");
            this.info("Attempting to start web server on port %s...", new Object[]{this.port.get()});
            this.startWebServer();
            this.serverRunning = true;
            int actualPort = this.server != null ? this.server.getAddress().getPort() : (Integer)this.port.get();
            this.info("Web chat server started successfully on port %s", new Object[]{actualPort});
            this.info("Open %s in your browser (keep this session link private)", new Object[]{this.session.url()});
            this.info("Or use the 'Open in Browser' button in the module settings", new Object[0]);
            this.addSystemMessage("Web Chat server started successfully!");
        } catch (ClassNotFoundException var2) {
            this.error("HttpServer classes not available in this environment.", new Object[0]);
            this.error("The Web Chat module requires Java's built-in HTTP server which may not be available.", new Object[0]);
            this.serverRunning = false;
            this.toggle();
        } catch (Exception var3) {
            this.error("Failed to start web server: %s", new Object[]{var3.getMessage()});
            var3.printStackTrace();
            this.serverRunning = false;
            this.toggle();
        }
    }

    public void onDeactivate() {
        this.serverRunning = false;
        if (this.session != null) {
            this.session.update(null, null, "Minecraft is disconnected.", "Minecraft is disconnected.");
        }

        this.chat.forget(this);
        this.stopWebServer();
        this.session = null;
        synchronized (this.messageHistory) {
            this.messageHistory.clear();
        }

        this.info("Web chat server stopped", new Object[0]);
    }

    private void startWebServer() throws IOException {
        int actualPort = (Integer)this.port.get();

        for (int attempts = 0; attempts < 10; attempts++) {
            try {
                this.info("Creating HTTP server on port %s...", new Object[]{actualPort});
                this.server = HttpServer.create(new InetSocketAddress("localhost", actualPort), 0);
                break;
            } catch (IOException var6) {
                if (attempts >= 9) {
                    throw new IOException("Could not find an available port after 10 attempts");
                }

                this.warning("Port %s is in use, trying %s", new Object[]{actualPort, actualPort + 1});
                actualPort++;
            }
        }

        this.executor = Executors.newFixedThreadPool(4);
        this.server.setExecutor(this.executor);
        final WebChatSession activeSession = new WebChatSession(this.server.getAddress().getPort(), this.sessionToken);
        this.session = activeSession;
        this.updateSession();
        final String htmlPage = this.getHtmlPage();
        this.info("Setting up HTTP handlers...", new Object[0]);
        this.server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (WebChat.this.acceptHost(exchange, activeSession)) {
                    if ("GET".equals(exchange.getRequestMethod()) && "/".equals(exchange.getRequestURI().getPath())) {
                        HttpExchange var2 = exchange;

                        try {
                            String response = htmlPage;
                            byte[] responseBytes = response.getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
                            exchange.sendResponseHeaders(200, responseBytes.length);

                            try (OutputStream os = exchange.getResponseBody()) {
                                os.write(responseBytes);
                                os.flush();
                            }
                        } catch (Throwable var11) {
                            if (exchange != null) {
                                try {
                                    var2.close();
                                } catch (Throwable var8) {
                                    var11.addSuppressed(var8);
                                }
                            }

                            throw var11;
                        }

                        if (exchange != null) {
                            exchange.close();
                        }
                    } else {
                        WebChat.this.respond(exchange, 404, "Page not found.");
                    }
                }
            }
        });
        this.server.createContext("/api/messages", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (WebChat.this.authorize(exchange, activeSession, false)) {
                    if (!"GET".equals(exchange.getRequestMethod())) {
                        WebChat.this.respond(exchange, 405, "Use GET for messages.");
                    } else {
                        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
                        JsonObject response = new JsonObject();
                        synchronized (WebChat.this.messageHistory) {
                            response.add("messages", WebChat.this.gson.toJsonTree(WebChat.this.messageHistory));
                        }

                        response.addProperty("showCoordinates", (Boolean)WebChat.this.showCoordinates.get());
                        if ((Boolean)WebChat.this.showCoordinates.get()) {
                            response.addProperty("x", WebChat.this.currentX);
                            response.addProperty("y", WebChat.this.currentY);
                            response.addProperty("z", WebChat.this.currentZ);
                            response.addProperty("dimension", WebChat.this.currentDimension);
                            if (WebChat.this.currentDimension.equals("Overworld")) {
                                response.addProperty("netherX", WebChat.this.currentX / 8);
                                response.addProperty("netherZ", WebChat.this.currentZ / 8);
                            } else if (WebChat.this.currentDimension.equals("Nether")) {
                                response.addProperty("overworldX", WebChat.this.currentX * 8);
                                response.addProperty("overworldZ", WebChat.this.currentZ * 8);
                            }
                        }

                        String jsonResponse = WebChat.this.gson.toJson(response);
                        exchange.sendResponseHeaders(200, jsonResponse.getBytes(StandardCharsets.UTF_8).length);

                        try (OutputStream os = exchange.getResponseBody()) {
                            os.write(jsonResponse.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                }
            }
        });
        this.server
            .createContext(
                "/api/send",
                new HttpHandler() {
                    @Override
                    public void handle(HttpExchange exchange) throws IOException {
                        if (WebChat.this.authorize(exchange, activeSession, true)) {
                            if (!"POST".equals(exchange.getRequestMethod())) {
                                WebChat.this.respond(exchange, 405, "Use POST to send a message.");
                            } else {
                                String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                                if (contentType != null && contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
                                    try {
                                        byte[] body = exchange.getRequestBody().readNBytes(4097);
                                        if (body.length > 4096) {
                                            WebChat.this.respond(exchange, 413, "Request body is too large.");
                                            return;
                                        }

                                        JsonObject request = (JsonObject)WebChat.this.gson.fromJson(new String(body, StandardCharsets.UTF_8), JsonObject.class);
                                        if (request == null
                                            || !request.has("message")
                                            || !request.get("message").isJsonPrimitive()
                                            || !request.getAsJsonPrimitive("message").isString()) {
                                            WebChat.this.respond(exchange, 400, "Message must be a string.");
                                            return;
                                        }

                                        activeSession.admit(request.get("message").getAsString(), System.nanoTime());
                                        WebChat.this.respond(exchange, 202, "Queued.");
                                    } catch (WebChatSession.Rejected var5) {
                                        WebChat.this.respond(exchange, var5.status, var5.getMessage());
                                    } catch (JsonParseException | IllegalArgumentException var6) {
                                        WebChat.this.respond(exchange, 400, var6.getMessage());
                                    }
                                } else {
                                    WebChat.this.respond(exchange, 415, "Send a JSON message.");
                                }
                            }
                        }
                    }
                }
            );
        this.server.createContext("/health", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (WebChat.this.acceptHost(exchange, activeSession)) {
                    String response = "OK";
                    exchange.sendResponseHeaders(200, response.length());

                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(response.getBytes());
                    }
                }
            }
        });
        this.server.start();
        int listeningPort = this.server.getAddress().getPort();
        if (listeningPort != (Integer)this.port.get()) {
            this.warning("Server started on port %s instead of configured port %s", new Object[]{listeningPort, this.port.get()});
        }

        this.info("HTTP server started successfully on port %s", new Object[]{listeningPort});
    }

    private boolean acceptHost(HttpExchange exchange, WebChatSession activeSession) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        if (activeSession.acceptsHost(exchange.getRequestHeaders().getFirst("Host"))) {
            return true;
        } else {
            this.respond(exchange, 403, "Invalid Web Chat host.");
            return false;
        }
    }

    private boolean authorize(HttpExchange exchange, WebChatSession activeSession, boolean write) throws IOException {
        if (!this.acceptHost(exchange, activeSession)) {
            return false;
        } else {
            Headers headers = exchange.getRequestHeaders();
            if (activeSession.authorized(headers.getFirst("Host"), headers.getFirst("Origin"), headers.getFirst("X-WebChat-Token"), write)) {
                return true;
            } else {
                this.respond(exchange, 403, "Open Web Chat using the module's session link or Open in Browser button.");
                return false;
            }
        }
    }

    private void respond(HttpExchange exchange, int status, String message) throws IOException {
        JsonObject response = new JsonObject();
        response.addProperty(status >= 400 ? "error" : "message", message);
        byte[] bytes = this.gson.toJson(response).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        HttpExchange var6 = exchange;

        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        } catch (Throwable var13) {
            if (exchange != null) {
                try {
                    var6.close();
                } catch (Throwable var10) {
                    var13.addSuppressed(var10);
                }
            }

            throw var13;
        }

        if (exchange != null) {
            exchange.close();
        }
    }

    private void stopWebServer() {
        try {
            if (this.server != null) {
                this.info("Stopping HTTP server...", new Object[0]);
                this.server.stop(0);
                this.server = null;
            }

            if (this.executor != null) {
                this.executor.shutdownNow();
                this.executor = null;
            }
        } catch (Exception var2) {
            this.error("Error stopping server: %s", new Object[]{var2.getMessage()});
        }
    }

    private void openBrowser() {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Action.BROWSE)) {
                WebChatSession activeSession = this.session;
                if (activeSession == null) {
                    return;
                }

                Desktop.getDesktop().browse(new URI(activeSession.url()));
                this.info("Opened the Web Chat session in your browser", new Object[0]);
            }
        } catch (Exception var2) {
            this.warning("Could not open browser: %s", new Object[]{var2.getMessage()});
        }
    }

    private void updateSession() {
        WebChatSession activeSession = this.session;
        if (activeSession != null) {
            boolean alive = this.mc.player != null && this.mc.player.isAlive();
            int dropped = activeSession.update(
                alive ? this.mc.getConnection() : null, alive ? this.mc.level : null, this.chat.restriction(false), this.chat.restriction(true)
            );
            if (dropped > 0) {
                this.chat.forget(this);
                this.addSystemMessage("Discarded " + dropped + " queued messages because the world or player changed.");
            }
        }
    }

    @EventHandler
    private void onPreTick(Pre event) {
        this.updateSession();
        WebChatSession activeSession = this.session;
        WebChatSession.Pending pending = activeSession == null ? null : activeSession.peek();
        if (pending == null) {
            this.chat.forget(this);
        } else {
            String restriction = this.chat.restriction(pending.message().startsWith("/"));
            if (restriction == null && !pending.expired(System.nanoTime())) {
                this.chat.request(this);
            } else {
                activeSession.poll();
                this.chat.forget(this);
                this.addSystemMessage(restriction != null ? restriction : "Queued message expired while waiting to send.");
            }
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if ((Boolean)this.openBrowserButton.get()) {
            this.openBrowserButton.set(false);
            if (this.serverRunning) {
                this.openBrowser();
                this.info("Opening web chat in browser...", new Object[0]);
            } else {
                this.warning("Web server is not running! Activate the module first.", new Object[0]);
            }
        }

        this.updateSession();
        WebChatSession activeSession = this.session;
        if (activeSession != null && this.chat.ready(this)) {
            WebChatSession.Pending pending = activeSession.poll();
            if (pending != null && pending.belongsTo(this.mc.getConnection(), this.mc.level)) {
                try {
                    if (pending.expired(System.nanoTime())) {
                        throw new IllegalStateException("Queued message expired while waiting to send.");
                    }

                    this.chat.send(this, pending.message());
                } catch (IllegalStateException | IllegalArgumentException var8) {
                    this.addSystemMessage("Could not send queued message: " + var8.getMessage());
                } finally {
                    this.chat.forget(this);
                }
            } else {
                this.chat.forget(this);
            }
        }

        if (this.mc.player != null && this.mc.level != null && (Boolean)this.showCoordinates.get()) {
            BlockPos pos = this.mc.player.blockPosition();
            this.currentX = pos.getX();
            this.currentY = pos.getY();
            this.currentZ = pos.getZ();
            String dimPath = this.mc.level.dimension().identifier().getPath();
            if (dimPath.contains("the_nether")) {
                this.currentDimension = "Nether";
            } else if (dimPath.contains("the_end")) {
                this.currentDimension = "End";
            } else {
                this.currentDimension = "Overworld";
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (this.serverRunning && event.getMessage() != null) {
            Component msg = event.getMessage();
            String plainText = this.stripFormatting(msg.getString());
            if (this.shouldShowMessage(plainText, msg)) {
                String timestamp = this.showTimestamps.get() ? "[" + LocalTime.now().format(TIME_FMT) + "] " : "";
                String color = this.getColorForMessage(plainText, msg);
                this.addMessage(timestamp + plainText, color, "received");
            }
        }
    }

    @EventHandler
    private void onSendMessage(SendMessageEvent event) {
        if (this.serverRunning && event.message != null) {
            String timestamp = this.showTimestamps.get() ? "[" + LocalTime.now().format(TIME_FMT) + "] " : "";
            String displayMessage = timestamp + "<" + this.mc.getUser().getName() + "> " + event.message;
            this.addMessage(displayMessage, "#ffffff", "sent");
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onGameLeft(GameLeftEvent event) {
        if (!(Boolean)this.persistEnabled.get()) {
            this.toggle();
            if (this.serverRunning) {
                this.onDeactivate();
            }
        } else {
            this.chat.forget(this);
            if (this.session != null) {
                this.session.update(null, null, "Minecraft is disconnected.", "Minecraft is disconnected.");
            }

            if (this.serverRunning) {
                this.addSystemMessage("Disconnected from server");
            }
        }
    }

    private void addMessage(String text, String color, String type) {
        synchronized (this.messageHistory) {
            this.messageHistory.add(new WebChat.ChatMessage(this.nextMessageId++, text, color, type));

            while (this.messageHistory.size() > this.maxMessages.get()) {
                this.messageHistory.remove(0);
            }
        }
    }

    private void addSystemMessage(String message) {
        String timestamp = this.showTimestamps.get() ? "[" + LocalTime.now().format(TIME_FMT) + "] " : "";
        this.addMessage(timestamp + "[SYSTEM] " + message, "#ffc864", "system");
    }

    private boolean shouldShowMessage(String plainText, Component msg) {
        if (plainText != null && !plainText.isEmpty()) {
            boolean isPlayerChat = plainText.matches("^<[^>]+>.*") || plainText.contains(" whispers") || plainText.contains("-> me");
            if (isPlayerChat && !(Boolean)this.showPlayerMessages.get()) {
                return false;
            } else {
                return !isPlayerChat && !this.showSystemMessages.get() ? false : (Boolean)this.showDeathMessages.get() || !this.isDeathMessage(msg);
            }
        } else {
            return false;
        }
    }

    private boolean isDeathMessage(Component msg) {
        if (!(msg.getContents() instanceof TranslatableContents tc)) {
            return false;
        } else {
            String key = tc.getKey();
            return key != null && key.startsWith("death.");
        }
    }

    private String getColorForMessage(String message, Component text) {
        Style style = text.getStyle();
        if (style != null && style.getColor() != null) {
            return String.format("#%06x", style.getColor().getValue() & 16777215);
        } else if (message.contains("[Server]") || message.contains("[System]")) {
            return "#ffff55";
        } else if (message.contains("joined the game") || message.contains("left the game")) {
            return "#aaaaaa";
        } else if (message.matches("^<[^>]+>.*")) {
            return "#ffffff";
        } else {
            return !message.contains("whispers") && !message.contains("-> me") ? "#c8c8c8" : "#ff55ff";
        }
    }

    private String stripFormatting(String text) {
        return text.replaceAll("\u00a7[0-9a-fklmnor]", "");
    }

    public boolean shouldHideInGameChat() {
        return (Boolean)this.hideChatInGame.get();
    }

    private String getPageTitle() {
        if (!((String)this.pageTitle.get()).isEmpty()) {
            return (String)this.pageTitle.get();
        } else if (this.mc.getCurrentServer() != null) {
            return this.mc.getCurrentServer().ip;
        } else {
            return this.mc.isLocalServer() ? "Singleplayer" : "Minecraft Web Chat";
        }
    }

    private String getHtmlPage() {
        String title = this.getPageTitle().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
        return "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n    <meta charset=\"UTF-8\">\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n    <title>"
            + title
            + "</title>    <style>\n        * {\n            margin: 0;\n            padding: 0;\n            box-sizing: border-box;\n        }\n        body {\n            font-family: 'Consolas', 'Monaco', monospace;\n            background: linear-gradient(135deg, #1e1e2e 0%, #2d2d44 100%);\n            color: #ffffff;\n            height: 100vh;\n            display: flex;\n            flex-direction: column;\n        }\n        #header {\n            background: rgba(0, 0, 0, 0.3);\n            padding: 15px 20px;\n            border-bottom: 2px solid #444;\n            backdrop-filter: blur(10px);\n        }\n        #header h1 {\n            font-size: 24px;\n            color: #55ff55;\n            margin-bottom: 0;\n        }\n        #header.no-coords h1 {\n            margin-bottom: 0;\n        }\n        #coordinates {\n            display: flex;\n            gap: 20px;\n            font-size: 14px;\n            color: #aaaaaa;\n            margin-top: 10px;\n        }\n        .coord-group {\n            display: flex;\n            align-items: center;\n            gap: 10px;\n        }\n        .coord-label {\n            color: #888;\n        }\n        .coord-value {\n            color: #55ffff;\n            font-weight: bold;\n        }\n        .dimension {\n            color: #ffaa00;\n            font-weight: bold;\n        }\n        #chat-container {\n            flex: 1;\n            overflow-y: auto;\n            padding: 20px;\n            background: rgba(0, 0, 0, 0.2);\n            margin: 10px;\n            border-radius: 10px;\n            backdrop-filter: blur(5px);\n        }\n        .message {\n            padding: 5px 10px;\n            margin: 2px 0;\n            border-radius: 4px;\n            background: rgba(0, 0, 0, 0.3);\n            word-wrap: break-word;\n            animation: slideIn 0.3s ease-out;\n        }\n        @keyframes slideIn {\n            from {\n                opacity: 0;\n                transform: translateX(-20px);\n            }\n            to {\n                opacity: 1;\n                transform: translateX(0);\n            }\n        }\n        .message.sent {\n            background: rgba(0, 100, 200, 0.2);\n            border-left: 3px solid #0064c8;\n        }\n        .message.system {\n            background: rgba(255, 200, 100, 0.2);\n            border-left: 3px solid #ffc864;\n        }\n        #input-container {\n            padding: 20px;\n            background: rgba(0, 0, 0, 0.4);\n            border-top: 2px solid #444;\n            display: flex;\n            gap: 10px;\n        }\n        #message-input {\n            flex: 1;\n            padding: 12px;\n            background: rgba(30, 30, 30, 0.8);\n            border: 1px solid #444;\n            color: white;\n            font-family: inherit;\n            font-size: 14px;\n            border-radius: 5px;\n            outline: none;\n            transition: border-color 0.3s;\n        }\n        #message-input:focus {\n            border-color: #55ff55;\n        }\n        #send-button {\n            padding: 12px 30px;\n            background: linear-gradient(135deg, #55ff55 0%, #00aa00 100%);\n            color: black;\n            border: none;\n            font-weight: bold;\n            cursor: pointer;\n            border-radius: 5px;\n            transition: transform 0.2s, box-shadow 0.2s;\n        }\n        #send-button:hover {\n            transform: translateY(-2px);\n            box-shadow: 0 5px 15px rgba(85, 255, 85, 0.3);\n        }\n        #send-button:active {\n            transform: translateY(0);\n        }\n        #status {\n            position: absolute;\n            top: 15px;\n            right: 20px;\n            padding: 5px 10px;\n            background: rgba(0, 255, 0, 0.2);\n            border: 1px solid #00ff00;\n            border-radius: 20px;\n            font-size: 12px;\n            color: #00ff00;\n        }\n        #status.disconnected {\n            background: rgba(255, 0, 0, 0.2);\n            border-color: #ff0000;\n            color: #ff0000;\n        }\n        .conversion-info {\n            font-size: 12px;\n            color: #888;\n            margin-left: 5px;\n        }\n        ::-webkit-scrollbar {\n            width: 10px;\n        }\n        ::-webkit-scrollbar-track {\n            background: rgba(0, 0, 0, 0.2);\n        }\n        ::-webkit-scrollbar-thumb {\n            background: rgba(85, 255, 85, 0.3);\n            border-radius: 5px;\n        }\n        ::-webkit-scrollbar-thumb:hover {\n            background: rgba(85, 255, 85, 0.5);\n        }\n    </style>\n</head>\n<body>\n    <div id=\"header\">\n        <h1>\ud83c\udf10"
            + title
            + "</h1>        <div id=\"coordinates\" style=\"display: none;\">\n            <div class=\"coord-group\">\n                <span class=\"coord-label\">Dimension:</span>\n                <span id=\"dimension\" class=\"dimension\">Overworld</span>\n            </div>\n            <div class=\"coord-group\">\n                <span class=\"coord-label\">Current:</span>\n                <span class=\"coord-value\">X: <span id=\"x\">0</span></span>\n                <span class=\"coord-value\">Y: <span id=\"y\">0</span></span>\n                <span class=\"coord-value\">Z: <span id=\"z\">0</span></span>\n            </div>\n            <div class=\"coord-group\" id=\"conversion-coords\" style=\"display: none;\">\n                <span class=\"coord-label\" id=\"conversion-label\">Nether:</span>\n                <span class=\"coord-value\">X: <span id=\"conv-x\">0</span></span>\n                <span class=\"coord-value\">Z: <span id=\"conv-z\">0</span></span>\n            </div>\n        </div>\n        <div id=\"status\">\u25cf Connected</div>\n    </div>\n    <div id=\"chat-container\"></div>\n    <div id=\"input-container\">\n        <input type=\"text\" id=\"message-input\" maxlength=\"256\" placeholder=\"Type a message or command...\" autofocus>\n        <button id=\"send-button\">Send</button>\n    </div>\n    <script>\n        const chatContainer = document.getElementById('chat-container');\n        const messageInput = document.getElementById('message-input');\n        const sendButton = document.getElementById('send-button');\n        const statusDiv = document.getElementById('status');\n        const sessionToken = location.hash.slice(1) || sessionStorage.getItem('web-chat-token') || '';\n        if (location.hash) {\n            sessionStorage.setItem('web-chat-token', sessionToken);\n            history.replaceState(null, '', location.pathname);\n        }\n        let lastMessageId = -1;\n        let connected = true;\n        async function fetchMessages() {\n            try {\n                const response = await fetch('/api/messages', { headers: { 'X-WebChat-Token': sessionToken } });\n                const data = await response.json();\n                if (!response.ok) throw new Error(data.error || 'Could not load messages');\n                const coordsDiv = document.getElementById('coordinates');\n                const headerDiv = document.getElementById('header');\n                if (data.showCoordinates) {\n                    coordsDiv.style.display = 'flex';\n                    headerDiv.classList.remove('no-coords');\n                    document.getElementById('x').textContent = data.x;\n                    document.getElementById('y').textContent = data.y;\n                    document.getElementById('z').textContent = data.z;\n                    document.getElementById('dimension').textContent = data.dimension;\n                    const conversionGroup = document.getElementById('conversion-coords');\n                    const conversionLabel = document.getElementById('conversion-label');\n                    if (data.dimension === 'Overworld' && data.netherX !== undefined) {\n                        conversionGroup.style.display = 'flex';\n                        conversionLabel.textContent = 'Nether:';\n                        document.getElementById('conv-x').textContent = data.netherX;\n                        document.getElementById('conv-z').textContent = data.netherZ;\n                    } else if (data.dimension === 'Nether' && data.overworldX !== undefined) {\n                        conversionGroup.style.display = 'flex';\n                        conversionLabel.textContent = 'Overworld:';\n                        document.getElementById('conv-x').textContent = data.overworldX;\n                        document.getElementById('conv-z').textContent = data.overworldZ;\n                    } else if (data.dimension === 'End') {\n                        conversionGroup.style.display = 'none';\n                    }\n                } else {\n                    coordsDiv.style.display = 'none';\n                    headerDiv.classList.add('no-coords');\n                }\n                if (data.messages) {\n                    const newMessages = data.messages.filter(msg => msg.id > lastMessageId);\n                    newMessages.forEach(msg => {\n                        const messageDiv = document.createElement('div');\n                        messageDiv.className = 'message ' + msg.type;\n                        messageDiv.style.color = msg.color;\n                        messageDiv.textContent = msg.text;\n                        chatContainer.appendChild(messageDiv);\n                    });\n                    while (chatContainer.childElementCount > data.messages.length) {\n                        chatContainer.firstElementChild.remove();\n                    }\n                    if (newMessages.length) {\n                        lastMessageId = newMessages[newMessages.length - 1].id;\n                        chatContainer.scrollTop = chatContainer.scrollHeight;\n                    }\n                }\n                if (!connected) {\n                    connected = true;\n                    statusDiv.textContent = '\u25cf Connected';\n                    statusDiv.classList.remove('disconnected');\n                }\n            } catch (error) {\n                connected = false;\n                statusDiv.textContent = error.message;\n                statusDiv.classList.add('disconnected');\n            }\n        }\n        async function sendMessage() {\n            const message = messageInput.value.trim();\n            if (!message) return;\n            try {\n                const response = await fetch('/api/send', {\n                    method: 'POST',\n                    headers: {\n                        'Content-Type': 'application/json',\n                        'X-WebChat-Token': sessionToken\n                    },\n                    body: JSON.stringify({ message })\n                });\n                const result = await response.json();\n                if (!response.ok) throw new Error(result.error || 'Could not send message');\n                messageInput.value = '';\n                statusDiv.textContent = result.message;\n            } catch (error) {\n                statusDiv.textContent = error.message;\n            }\n        }\n        sendButton.addEventListener('click', sendMessage);\n        messageInput.addEventListener('keypress', (e) => {\n            if (e.key === 'Enter') {\n                sendMessage();\n            }\n        });\n        setInterval(fetchMessages, 500);\n        fetchMessages();\n    </script>\n</body>\n</html>\n";
    }

    private static class ChatMessage {
        final long id;
        final String text;
        final String color;
        final String type;

        ChatMessage(long id, String text, String color, String type) {
            this.id = id;
            this.text = text;
            this.color = color;
            this.type = type;
        }
    }
}
