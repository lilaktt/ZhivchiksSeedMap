package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.L;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.zhivchik.seedmap.SeedMapConfig;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.nav.FirebaseSync;
import net.zhivchik.seedmap.nav.SharedVisited;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

public class SyncScreen extends CompatScreen {
    private static final int W = 300;
    private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final Screen parent;
    private EditBox urlField;
    private EditBox secretField;
    private String urlValue;
    private String secretValue;
    private String message = "";
    private int messageColor = Ui.MUTED;

    public SyncScreen(Screen parent) {
        super(Component.literal(L.t("zsm.syncscreen.1")));
        this.parent = parent;
        this.urlValue = ZhivchikSeedMap.config.syncUrl;
        this.secretValue = ZhivchikSeedMap.config.syncSecret;
    }

    private int top() {
        return Math.max(8, this.height / 2 - 112);
    }

    @Override
    protected void init() {
        int x0 = this.width / 2 - W / 2 + 10;
        int fw = W - 20 - 84;
        int y = top() + 36;

        urlField = new EditBox(this.font, x0, y, fw, 18, Component.literal(L.t("zsm.syncscreen.2")));
        urlField.setMaxLength(256);
        urlField.setValue(urlValue);
        urlField.moveCursorToStart(false);
        urlField.setHint(Component.literal("https://…firebasedatabase.app"));
        urlField.setResponder(v -> urlValue = v);
        addRenderableWidget(urlField);
        Button paste = Button.builder(Component.literal(L.t("zsm.syncscreen.3")), b -> paste()).bounds(x0 + fw + 4, y, 80, 18).build();
        paste.setTooltip(Tooltip.create(Component.literal(L.t("zsm.syncscreen.4"))));
        addRenderableWidget(paste);

        y += 34;
        secretField = new EditBox(this.font, x0, y, fw, 18, Component.literal(L.t("zsm.syncscreen.5")));
        secretField.setMaxLength(128);
        secretField.setValue(secretValue);
        secretField.moveCursorToStart(false);
        secretField.setHint(Component.literal(L.t("zsm.syncscreen.6")));
        secretField.setResponder(v -> secretValue = v);
        addRenderableWidget(secretField);
        Button gen = Button.builder(Component.literal(L.t("zsm.syncscreen.7")), b -> generateSecret()).bounds(x0 + fw + 4, y, 80, 18).build();
        gen.setTooltip(Tooltip.create(Component.literal(L.t("zsm.syncscreen.8"))));
        addRenderableWidget(gen);

        y += 26;
        int hw = (W - 24) / 2;
        Button toggle = Button.builder(Component.literal(toggleLabel()), b -> {
            ZhivchikSeedMap.config.syncEnabled = !ZhivchikSeedMap.config.syncEnabled;
            ZhivchikSeedMap.config.save();
            SharedVisited.refreshNow();
            b.setMessage(Component.literal(toggleLabel()));
        }).bounds(x0, y, hw, 20).build();
        toggle.setTooltip(Tooltip.create(Component.literal(L.t("zsm.syncscreen.9"))));
        addRenderableWidget(toggle);
        Button rules = Button.builder(Component.literal(L.t("zsm.syncscreen.10")), b -> copyRules()).bounds(x0 + hw + 4, y, hw, 20).build();
        rules.setTooltip(Tooltip.create(Component.literal(L.t("zsm.syncscreen.11"))));
        addRenderableWidget(rules);

        y += 24;
        addRenderableWidget(Button.builder(Component.literal("§e" + L.t("zsm.sync.guide")), b -> {
            commit();
            Mc.setScreen(new SyncGuideScreen(this));
        }).bounds(x0, y, hw, 20).build());
        Button share = Button.builder(Component.literal(L.t("zsm.syncscreen.12")), b -> copyForFriends()).bounds(x0 + hw + 4, y, hw, 20).build();
        share.setTooltip(Tooltip.create(Component.literal(L.t("zsm.syncscreen.13"))));
        addRenderableWidget(share);

        y += 76;
        Button reconnect = Button.builder(Component.literal(L.t("zsm.sync.reconnect")), b -> {
            commit();
            FirebaseSync.resetBackoff();
            SharedVisited.reconfigure();
            info(L.t("zsm.sync.reconnecting"), Ui.WARN);
        }).bounds(x0, y, hw, 20).build();
        reconnect.setTooltip(Tooltip.create(Component.literal(L.t("zsm.sync.reconnect_tip"))));
        addRenderableWidget(reconnect);
        addRenderableWidget(Button.builder(Component.literal("§a" + L.t("zsm.hudeditscreen.3")), b -> onClose()).bounds(x0 + hw + 4, y, hw, 20).build());
    }

    private static String toggleLabel() {
        return L.t("zsm.seedmapscreen.94", (ZhivchikSeedMap.config.syncEnabled ? "§a" + L.t("zsm.barrierscreen.8") : "§c" + L.t("zsm.barrierscreen.9")));
    }

    private void info(String text, int color) {
        message = text;
        messageColor = color;
    }

    private void paste() {
        String clip = this.minecraft.keyboardHandler.getClipboard();
        if (clip == null || clip.isBlank()) {
            info(L.t("zsm.syncscreen.14"), Ui.BAD);
            return;
        }
        String url = null, secret = null;
        for (String token : clip.trim().split("\\s+")) {
            if (url == null && (token.startsWith("https://") || token.startsWith("http://"))) url = token;
            else if (secret == null && !token.startsWith("http")) secret = token;
        }
        if (url == null) {
            info(L.t("zsm.syncscreen.15"), Ui.BAD);
            return;
        }
        urlField.setValue(url);
        urlField.moveCursorToStart(false);
        if (secret != null && clip.contains("\n")) {
            secretField.setValue(secret);
            secretField.moveCursorToStart(false);
            info(L.t("zsm.syncscreen.16"), Ui.GOOD);
        } else {
            info(L.t("zsm.syncscreen.17"), Ui.GOOD);
        }
    }

    private void generateSecret() {
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 24; i++) b.append(ALPHABET.charAt(r.nextInt(ALPHABET.length())));
        secretField.setValue(b.toString());
        secretField.moveCursorToStart(false);
        info(L.t("zsm.syncscreen.18"), Ui.WARN);
    }

    private void copyRules() {
        String url = urlValue.trim();
        if (url.isEmpty()) {
            info(L.t("zsm.syncscreen.19"), Ui.BAD);
            return;
        }
        if (!FirebaseSync.isFirebase(url)) {
            info(L.t("zsm.syncscreen.20"), Ui.WARN);
            return;
        }
        if (secretValue.isBlank()) generateSecret();
        commit();
        String rules = FirebaseSync.rulesJson(SeedMapConfig.FIREBASE_OPEN_NODES);
        this.minecraft.keyboardHandler.setClipboard(rules);
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("zhivchiks_seedmap_firebase_rules.json");
            Files.writeString(file, rules);
        } catch (Exception ignored) {
        }
        info(L.t("zsm.syncscreen.21"), Ui.GOOD);
    }

    private void copyForFriends() {
        String url = urlValue.trim();
        if (url.isEmpty()) {
            info(L.t("zsm.syncscreen.22"), Ui.BAD);
            return;
        }
        commit();
        this.minecraft.keyboardHandler.setClipboard(url + (secretValue.isBlank() ? "" : "\n" + secretValue.trim()));
        info(L.t("zsm.syncscreen.23", (secretValue.isBlank() ? "" : L.t("zsm.syncscreen.24"))), Ui.GOOD);
    }

    private void commit() {
        String url = urlValue.trim(), secret = secretValue.trim();
        SeedMapConfig c = ZhivchikSeedMap.config;
        boolean changed = !url.equals(c.syncUrl) || !secret.equals(c.syncSecret);
        c.syncUrl = url;
        c.syncSecret = secret;
        c.save();
        if (changed) SharedVisited.reconfigure();
    }

    private record Line(String text, int color) {}

    private Line statusLine() {
        String url = urlValue.trim();
        if (url.isEmpty()) return new Line(L.t("zsm.syncscreen.25"), Ui.MUTED);
        if (!url.startsWith("https://") && !url.startsWith("http://")) return new Line(L.t("zsm.syncscreen.26"), Ui.BAD);
        if (FirebaseSync.isFirebase(url) && secretValue.isBlank()) return new Line(L.t("zsm.syncscreen.27"), Ui.WARN);
        if (!url.equals(ZhivchikSeedMap.config.syncUrl) || !secretValue.trim().equals(ZhivchikSeedMap.config.syncSecret)) {
            return new Line(L.t("zsm.syncscreen.28"), Ui.WARN);
        }
        if (!ZhivchikSeedMap.config.syncEnabled) return new Line(L.t("zsm.syncscreen.29"), Ui.MUTED);
        String s = SharedVisited.status();
        if (s.isEmpty()) return new Line(L.t("zsm.syncscreen.30"), Ui.WARN);
        return new Line(s, SharedVisited.isOk() ? Ui.GOOD : Ui.BAD);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        urlField.setFocused(false);
        secretField.setFocused(false);
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(0, 0, this.width, this.height, 0xFF0A0D12);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int cx = this.width / 2, y = top();
        int x0 = cx - W / 2 + 10;
        Ui.panel(g, cx - W / 2, y, cx + W / 2, y + 224);
        g.centeredText(this.font, "§l" + L.t("zsm.syncscreen.1"), cx, y + 4, Ui.ACCENT);
        g.centeredText(this.font, Ui.trim(this.font, L.t("zsm.syncscreen.31"), W - 16), cx, y + 15, Ui.MUTED);
        g.text(this.font, L.t("zsm.syncscreen.32"), x0, y + 26, Ui.MUTED, false);
        g.text(this.font, L.t("zsm.syncscreen.33"), x0, y + 60, Ui.MUTED, false);
        Line st = statusLine();
        Ui.sectionTitle(g, this.font, L.t("zsm.syncscreen.34"), x0, y + 150, W - 20);
        g.text(this.font, Ui.trim(this.font, st.text(), W - 20), x0, y + 162, st.color(), false);
        if (!message.isEmpty()) g.text(this.font, Ui.trim(this.font, message, W - 20), x0, y + 173, messageColor, false);
        super.extractRenderState(g, mouseX, mouseY, a);
    }

    @Override
    public void onClose() {
        commit();
        Mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
