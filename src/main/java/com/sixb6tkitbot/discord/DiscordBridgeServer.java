package com.sixb6tkitbot.discord;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.sixb6tkitbot.SixB6tKitBotAddon;
import com.sixb6tkitbot.modules.KitBotModule;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public final class DiscordBridgeServer {
    private static final Gson GSON = new Gson();

    private final KitBotModule module;
    private HttpServer server;
    private ExecutorService executor;
    private int boundPort = -1;

    public DiscordBridgeServer(KitBotModule module) {
        this.module = module;
    }

    public synchronized void sync(boolean enabled, int port) {
        if (!enabled) {
            stop();
            return;
        }

        if (server != null && boundPort == port) return;

        stop();
        try {
            start(port);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to bind Discord bridge on port " + port, e);
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            SixB6tKitBotAddon.LOG.info("KitBot Discord bridge stopped.");
        }

        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }

        boundPort = -1;
    }

    private void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/kitbot/command", this::handleCommand);

        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "sixb6tkitbot-discord-bridge");
            thread.setDaemon(true);
            return thread;
        };

        executor = Executors.newCachedThreadPool(threadFactory);
        server.setExecutor(executor);
        server.start();

        boundPort = port;
        SixB6tKitBotAddon.LOG.info("KitBot Discord bridge listening on http://127.0.0.1:{}/kitbot/command", port);
    }

    private void handleCommand(HttpExchange exchange) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                writeJson(exchange, 405, new BridgeCommandResponse(false, "method must be POST"));
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            BridgeCommandRequest request;
            try {
                request = GSON.fromJson(body, BridgeCommandRequest.class);
            } catch (JsonSyntaxException e) {
                writeJson(exchange, 400, new BridgeCommandResponse(false, "invalid json"));
                return;
            }

            if (request == null || request.command() == null || request.command().isBlank()) {
                writeJson(exchange, 400, new BridgeCommandResponse(false, "missing command"));
                return;
            }

            KitBotModule.DiscordBridgeReply reply = module.handleDiscordBridgeCommand(
                request.token(),
                request.sender(),
                request.command()
            );

            writeJson(exchange, reply.statusCode(), new BridgeCommandResponse(reply.ok(), reply.message()));
        } catch (Exception e) {
            SixB6tKitBotAddon.LOG.warn("Discord bridge request failure", e);
            writeJson(exchange, 500, new BridgeCommandResponse(false, "internal error"));
        } finally {
            exchange.close();
        }
    }

    private void writeJson(HttpExchange exchange, int statusCode, BridgeCommandResponse response) throws IOException {
        byte[] bytes = GSON.toJson(response).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().flush();
    }

    private record BridgeCommandRequest(String token, String sender, String command) {}

    private record BridgeCommandResponse(boolean ok, String message) {}
}
