package com.builderpro;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public int maxOps = 400;              // max operations the AI may return
    public int maxRadius = 48;            // max distance (blocks) from build origin on any axis
    public int commandsPerTick = 4;       // how many /fill + /setblock commands are sent per tick
    public int timeoutSeconds = 60;       // per-provider HTTP timeout
    public int attemptsPerPrompt = 3;     // retries (rotating providers) if the reply is unusable
    public List<ProviderCfg> providers = new ArrayList<>();

    public static class ProviderCfg {
        public String name;
        public String type;      // "anthropic" or "openai" (any OpenAI-compatible API)
        public String baseUrl;
        public String apiKey;
        public String model;
        public boolean enabled = true;

        public ProviderCfg() {}
        public ProviderCfg(String name, String type, String baseUrl, String apiKey, String model) {
            this.name = name; this.type = type; this.baseUrl = baseUrl; this.apiKey = apiKey; this.model = model;
        }

        public boolean usable() {
            return enabled && apiKey != null && !apiKey.isBlank() && !apiKey.startsWith("YOUR_");
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("builderpro.json");
    }

    public static Config load() {
        Path p = path();
        try {
            if (Files.exists(p)) {
                Config c = GSON.fromJson(Files.readString(p), Config.class);
                if (c != null) return c;
            }
        } catch (Exception e) {
            System.err.println("[BuilderPro] Failed to read config: " + e);
        }
        Config c = defaults();
        try { Files.writeString(p, GSON.toJson(c)); } catch (Exception ignored) {}
        return c;
    }

    public void save() {
        try { Files.writeString(path(), GSON.toJson(this)); }
        catch (Exception e) { System.err.println("[BuilderPro] Failed to save config: " + e); }
    }

    private static Config defaults() {
        Config c = new Config();
        c.providers.add(new ProviderCfg("claude", "anthropic", "https://api.anthropic.com", "YOUR_ANTHROPIC_KEY", "claude-sonnet-5-5"));
        c.providers.add(new ProviderCfg("groq", "openai", "https://api.groq.com/openai/v1", "YOUR_GROQ_KEY", "llama-3.3-70b-versatile"));
        c.providers.add(new ProviderCfg("gemini", "openai", "https://generativelanguage.googleapis.com/v1beta/openai", "YOUR_GEMINI_KEY", "gemini-2.0-flash"));
        c.providers.add(new ProviderCfg("openrouter", "openai", "https://openrouter.ai/api/v1", "YOUR_OPENROUTER_KEY", "deepseek/deepseek-chat-v3-0324:free"));
        c.providers.add(new ProviderCfg("ollama-local", "openai", "http://localhost:11434/v1", "ollama", "qwen2.5-coder:14b"));
        c.providers.get(4).enabled = false; // turn on if you run Ollama locally
        return c;
    }
}
