package com.builderpro;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Simple vanilla screen opened from Mod Menu: one masked key box + on/off toggle per provider. */
public class ConfigScreen extends Screen {
    private final Screen parent;
    private final List<EditBox> boxes = new ArrayList<>();
    private final List<Boolean> enabled = new ArrayList<>();
    private final List<Button> toggles = new ArrayList<>();

    public ConfigScreen(Screen parent) {
        super(Component.literal("BuilderPro - API Keys"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boxes.clear(); enabled.clear(); toggles.clear();
        Config cfg = BuilderPro.config;
        int left = this.width / 2 - 150;
        int y = 44;

        for (int i = 0; i < cfg.providers.size(); i++) {
            final int idx = i;
            Config.ProviderCfg p = cfg.providers.get(i);

            EditBox box = new EditBox(this.font, left + 70, y, 170, 20, Component.literal(p.name));
            box.setMaxLength(300);
            box.setValue(p.usable() || (p.apiKey != null && !p.apiKey.startsWith("YOUR_")) ? p.apiKey : "");
            box.setHint(Component.literal("paste key here"));
            // mask the key so it isn't visible on screen
            box.setFormatter((text, pos) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
            this.addRenderableWidget(box);
            boxes.add(box);

            enabled.add(p.enabled);
            Button toggle = Button.builder(label(p.enabled), b -> {
                enabled.set(idx, !enabled.get(idx));
                b.setMessage(label(enabled.get(idx)));
            }).bounds(left + 246, y, 54, 20).build();
            this.addRenderableWidget(toggle);
            toggles.add(toggle);

            y += 26;
        }

        int by = Math.min(this.height - 30, y + 10);
        this.addRenderableWidget(Button.builder(Component.literal("Save"), b -> { save(); this.onClose(); })
                .bounds(this.width / 2 - 102, by, 100, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
                .bounds(this.width / 2 + 2, by, 100, 20).build());
    }

    private static Component label(boolean on) {
        return Component.literal(on ? "§aON" : "§cOFF");
    }

    private void save() {
        Config cfg = BuilderPro.config;
        for (int i = 0; i < cfg.providers.size(); i++) {
            Config.ProviderCfg p = cfg.providers.get(i);
            String v = boxes.get(i).getValue().trim();
            if (!v.isEmpty()) p.apiKey = v;
            p.enabled = enabled.get(i);
        }
        cfg.save();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, 14, 0xFFFFFF);
        g.drawCenteredString(this.font, Component.literal("Keys are stored only in config/builderpro.json"), this.width / 2, 27, 0xAAAAAA);
        Config cfg = BuilderPro.config;
        int left = this.width / 2 - 150;
        int y = 44;
        for (Config.ProviderCfg p : cfg.providers) {
            g.drawString(this.font, p.name, left, y + 6, 0xFFFFFF);
            y += 26;
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}
