package com.builderpro;

import com.google.gson.*;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** Round-robins across providers; if one is rate limited / down, it is put on cooldown and the next one is tried. */
public class AiRouter {
    public record Reply(String text, String provider) {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private int next = 0;
    private final Map<String, Long> cooldownUntil = new HashMap<>();

    private static class ProviderException extends IOException {
        final long cooldownMs;
        ProviderException(String msg, long cooldownMs) { super(msg); this.cooldownMs = cooldownMs; }
    }

    public synchronized long cooldownLeftMs(String name) {
        return Math.max(0, cooldownUntil.getOrDefault(name, 0L) - System.currentTimeMillis());
    }

    public Reply ask(Config cfg, String system, String user) throws IOException {
        List<Config.ProviderCfg> usable = new ArrayList<>();
        for (Config.ProviderCfg p : cfg.providers) if (p.usable()) usable.add(p);
        if (usable.isEmpty())
            throw new IOException("No providers configured. Add API keys in config/builderpro.json then run /builderpro reload");

        List<String> errors = new ArrayList<>();
        int n = usable.size();
        int start;
        synchronized (this) { start = next % n; }

        for (int i = 0; i < n; i++) {
            int idx = (start + i) % n;
            Config.ProviderCfg p = usable.get(idx);
            if (cooldownLeftMs(p.name) > 0) { errors.add(p.name + ": cooling down"); continue; }
            try {
                String text = "anthropic".equalsIgnoreCase(p.type) ? callAnthropic(cfg, p, system, user) : callOpenAi(cfg, p, system, user);
                synchronized (this) { next = idx + 1; }
                return new Reply(text, p.name);
            } catch (ProviderException e) {
                synchronized (this) { cooldownUntil.put(p.name, System.currentTimeMillis() + e.cooldownMs); }
                errors.add(p.name + ": " + e.getMessage());
            } catch (Exception e) {
                synchronized (this) { cooldownUntil.put(p.name, System.currentTimeMillis() + 30_000); }
                errors.add(p.name + ": " + e);
            }
        }
        throw new IOException("All providers failed -> " + String.join(" | ", errors));
    }

    private String callAnthropic(Config cfg, Config.ProviderCfg p, String system, String user) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", p.model);
        body.addProperty("max_tokens", 8000);
        body.addProperty("system", system);
        JsonArray msgs = new JsonArray();
        JsonObject m = new JsonObject();
        m.addProperty("role", "user");
        m.addProperty("content", user);
        msgs.add(m);
        body.add("messages", msgs);

        HttpRequest req = HttpRequest.newBuilder(URI.create(trim(p.baseUrl) + "/v1/messages"))
                .timeout(Duration.ofSeconds(cfg.timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("x-api-key", p.apiKey)
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        JsonObject json = send(req);
        StringBuilder sb = new StringBuilder();
        for (JsonElement el : json.getAsJsonArray("content")) {
            JsonObject o = el.getAsJsonObject();
            if ("text".equals(o.get("type").getAsString())) sb.append(o.get("text").getAsString());
        }
        return sb.toString();
    }

    private String callOpenAi(Config cfg, Config.ProviderCfg p, String system, String user) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", p.model);
        body.addProperty("temperature", 0.4);
        JsonArray msgs = new JsonArray();
        JsonObject s = new JsonObject(); s.addProperty("role", "system"); s.addProperty("content", system); msgs.add(s);
        JsonObject u = new JsonObject(); u.addProperty("role", "user"); u.addProperty("content", user); msgs.add(u);
        body.add("messages", msgs);

        HttpRequest req = HttpRequest.newBuilder(URI.create(trim(p.baseUrl) + "/chat/completions"))
                .timeout(Duration.ofSeconds(cfg.timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + p.apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        JsonObject json = send(req);
        return json.getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content").getAsString();
    }

    private JsonObject send(HttpRequest req) throws Exception {
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        int code = res.statusCode();
        if (code >= 200 && code < 300) return JsonParser.parseString(res.body()).getAsJsonObject();

        String snippet = res.body() == null ? "" : res.body().substring(0, Math.min(160, res.body().length()));
        if (code == 429) {
            long secs = res.headers().firstValue("retry-after").map(v -> { try { return Long.parseLong(v.trim()); } catch (Exception e) { return 60L; } }).orElse(60L);
            throw new ProviderException("rate limited (429)", Math.min(Math.max(secs, 5), 600) * 1000);
        }
        if (code == 401 || code == 403) throw new ProviderException("auth failed (" + code + ")", 10 * 60_000);
        if (code >= 500) throw new ProviderException("server error (" + code + ")", 30_000);
        throw new ProviderException("HTTP " + code + " " + snippet, 60_000);
    }

    private static String trim(String s) { return s.endsWith("/") ? s.substring(0, s.length() - 1) : s; }
}
