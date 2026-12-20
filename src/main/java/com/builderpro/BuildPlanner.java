package com.builderpro;

import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;

import java.util.*;
import java.util.regex.Pattern;

/** Turns the AI's JSON plan into validated /fill and /setblock commands. */
public class BuildPlanner {
    private static final Pattern BLOCK = Pattern.compile("^(minecraft:)?[a-z0-9_]+(\\[[a-z0-9_=,]+\\])?$");
    private static final Set<String> MODES = Set.of("replace", "hollow", "outline", "keep");

    /** Player-relative frame: x = right, y = up, z = forward (away from the player). */
    public record Frame(int ox, int oy, int oz, int fx, int fz) {
        public static Frame capture(Player p) {
            Direction d = p.getDirection();
            BlockPos pos = p.blockPosition();
            int fx = d.getStepX(), fz = d.getStepZ();
            return new Frame(pos.getX() + fx * 2, pos.getY(), pos.getZ() + fz * 2, fx, fz);
        }
        int ax(int x, int z) { return ox + x * (-fz) + z * fx; }
        int az(int x, int z) { return oz + x * fx + z * fz; }
        int ay(int y) { return oy + y; }
    }

    public static String systemPrompt(Config cfg) {
        return """
            You are BuilderPro, a Minecraft (Java Edition 1.21) building assistant. The player describes a build; you reply with ONLY a JSON object, no prose, no markdown fences.

            Coordinate system (relative to the build origin): x = to the player's right, y = up (y=0 is the first layer standing on the ground), z = away from the player (z=0 is the front facade facing the player).
            Stay within -%d..%d on every axis. Use at most %d operations. Use real Minecraft block ids.

            Schema:
            {"name":"short name","ops":[
              {"op":"fill","from":[x,y,z],"to":[x,y,z],"block":"minecraft:stone_bricks","mode":"replace|hollow|outline|keep"},
              {"op":"setblock","pos":[x,y,z],"block":"minecraft:oak_door[facing=south,half=lower]"}
            ]}

            Rules: build big shapes with fill (hollow for rooms), then add details with setblock. Order matters: later ops overwrite earlier ones. Clear interiors with "minecraft:air" when needed. Make it look good: varied materials, roofs, windows, lighting, a door.
            """.formatted(cfg.maxRadius, cfg.maxRadius, cfg.maxOps);
    }

    public static List<String> toCommands(String reply, Frame f, Config cfg) {
        String json = extractJson(reply);
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray ops = root.getAsJsonArray("ops");
        if (ops == null || ops.isEmpty()) throw new IllegalArgumentException("AI returned no ops");
        if (ops.size() > cfg.maxOps) throw new IllegalArgumentException("Too many ops: " + ops.size());

        List<String> out = new ArrayList<>();
        for (JsonElement el : ops) {
            JsonObject o = el.getAsJsonObject();
            String op = o.get("op").getAsString();
            String block = block(o.get("block").getAsString());
            if (op.equals("setblock")) {
                int[] p = vec(o.getAsJsonArray("pos"), cfg);
                out.add("setblock %d %d %d %s".formatted(f.ax(p[0], p[2]), f.ay(p[1]), f.az(p[0], p[2]), block));
            } else if (op.equals("fill")) {
                int[] a = vec(o.getAsJsonArray("from"), cfg);
                int[] b = vec(o.getAsJsonArray("to"), cfg);
                long vol = (long) (Math.abs(a[0] - b[0]) + 1) * (Math.abs(a[1] - b[1]) + 1) * (Math.abs(a[2] - b[2]) + 1);
                if (vol > 32768) throw new IllegalArgumentException("Fill too large: " + vol);
                String mode = o.has("mode") ? o.get("mode").getAsString().toLowerCase() : "replace";
                if (!MODES.contains(mode)) mode = "replace";
                out.add("fill %d %d %d %d %d %d %s%s".formatted(
                        f.ax(a[0], a[2]), f.ay(a[1]), f.az(a[0], a[2]),
                        f.ax(b[0], b[2]), f.ay(b[1]), f.az(b[0], b[2]),
                        block, mode.equals("replace") ? "" : " " + mode));
            } else {
                throw new IllegalArgumentException("Unknown op: " + op);
            }
        }
        return out;
    }

    private static int[] vec(JsonArray arr, Config cfg) {
        int[] v = new int[3];
        for (int i = 0; i < 3; i++) {
            v[i] = arr.get(i).getAsInt();
            if (Math.abs(v[i]) > cfg.maxRadius) throw new IllegalArgumentException("Coordinate out of range: " + v[i]);
        }
        return v;
    }

    private static String block(String b) {
        b = b.trim().toLowerCase();
        if (!BLOCK.matcher(b).matches()) throw new IllegalArgumentException("Bad block id: " + b);
        return b.contains(":") ? b : "minecraft:" + b;
    }

    private static String extractJson(String s) {
        int a = s.indexOf('{'), b = s.lastIndexOf('}');
        if (a < 0 || b <= a) throw new IllegalArgumentException("No JSON in reply");
        return s.substring(a, b + 1);
    }
}
