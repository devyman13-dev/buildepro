package com.builderpro;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.concurrent.CompletableFuture;

public class BuilderPro implements ClientModInitializer {
    public static Config config;
    public static final AiRouter ROUTER = new AiRouter();
    private static final Deque<String> QUEUE = new ArrayDeque<>();
    private static volatile boolean busy = false;

    @Override
    public void onInitializeClient() {
        config = Config.load();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("builderpro")
                .then(ClientCommandManager.literal("ai")
                    .then(ClientCommandManager.argument("prompt", StringArgumentType.greedyString())
                        .executes(ctx -> { runAi(StringArgumentType.getString(ctx, "prompt")); return 1; })))
                .then(ClientCommandManager.literal("key")
                    .then(ClientCommandManager.argument("provider", StringArgumentType.word())
                        .then(ClientCommandManager.argument("apikey", StringArgumentType.greedyString())
                            .executes(ctx -> {
                                setKey(StringArgumentType.getString(ctx, "provider"), StringArgumentType.getString(ctx, "apikey"));
                                return 1;
                            }))))
                .then(ClientCommandManager.literal("providers").executes(ctx -> { listProviders(); return 1; }))
                .then(ClientCommandManager.literal("reload").executes(ctx -> { config = Config.load(); say("Config reloaded."); return 1; }))
                .then(ClientCommandManager.literal("stop").executes(ctx -> { QUEUE.clear(); say("Build queue cleared."); return 1; }))));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null) { QUEUE.clear(); return; }
            for (int i = 0; i < config.commandsPerTick && !QUEUE.isEmpty(); i++) {
                mc.player.connection.sendCommand(QUEUE.poll());
            }
        });
    }

    private record Result(List<String> cmds, String provider, String error) {}

    private static void runAi(String prompt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (busy) { say("Still working on the last request. Use /builderpro stop to clear the queue."); return; }
        busy = true;
        say("Asking the AI...");
        BuildPlanner.Frame frame = BuildPlanner.Frame.capture(mc.player);
        Config cfg = config;

        CompletableFuture.supplyAsync(() -> {
            String lastErr = "unknown";
            for (int attempt = 1; attempt <= cfg.attemptsPerPrompt; attempt++) {
                try {
                    AiRouter.Reply r = ROUTER.ask(cfg, BuildPlanner.systemPrompt(cfg), "Build this: " + prompt);
                    try {
                        return new Result(BuildPlanner.toCommands(r.text(), frame, cfg), r.provider(), null);
                    } catch (Exception bad) {
                        lastErr = r.provider() + " gave an unusable plan: " + bad.getMessage(); // next attempt rotates provider
                    }
                } catch (Exception e) {
                    return new Result(null, null, e.getMessage()); // all providers failed
                }
            }
            return new Result(null, null, lastErr);
        }).thenAccept(res -> mc.execute(() -> {
            busy = false;
            if (res.error() != null) { say("§cFailed: " + res.error()); return; }
            QUEUE.addAll(res.cmds());
            say("§aBuilding with " + res.provider() + " (" + res.cmds().size() + " commands). You need cheats/op for /fill.");
        }));
    }

    private static void setKey(String provider, String key) {
        key = key.trim();
        for (Config.ProviderCfg p : config.providers) {
            if (p.name.equalsIgnoreCase(provider)) {
                p.apiKey = key;
                p.enabled = true;
                config.save();
                String masked = key.length() > 8 ? key.substring(0, 4) + "..." + key.substring(key.length() - 4) : "****";
                say("§aSaved key for " + p.name + " (" + masked + "). Provider enabled.");
                return;
            }
        }
        StringBuilder names = new StringBuilder();
        for (Config.ProviderCfg p : config.providers) names.append(p.name).append(" ");
        say("§cUnknown provider '" + provider + "'. Available: " + names.toString().trim());
    }

    private static void listProviders() {
        for (Config.ProviderCfg p : config.providers) {
            String status;
            if (!p.usable()) status = "§7off / no key";
            else {
                long cd = ROUTER.cooldownLeftMs(p.name);
                status = cd > 0 ? "§ecooldown " + (cd / 1000) + "s" : "§aready";
            }
            say("§f" + p.name + " §8(" + p.model + ") " + status);
        }
    }

    private static void say(String s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("§6[BuilderPro]§r " + s), false);
    }
}
