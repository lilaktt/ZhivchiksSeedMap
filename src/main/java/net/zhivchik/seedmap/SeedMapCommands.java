package net.zhivchik.seedmap;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.gui.SeedMapScreen;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.nav.Navigator;
import net.zhivchik.seedmap.nav.FirebaseSync;
import net.zhivchik.seedmap.nav.RealmDetector;

import java.util.OptionalLong;

public final class SeedMapCommands {
    static volatile boolean openMapNextTick;

    private SeedMapCommands() {}

    public static <S> LiteralArgumentBuilder<S> tree() {
        return LiteralArgumentBuilder.<S>literal("seedmap")
                        .executes(ctx -> {
                            openMapNextTick = true;
                            return 1;
                        })
                        .then(LiteralArgumentBuilder.<S>literal("seed")
                                .then(RequiredArgumentBuilder.<S, String>argument("seed", StringArgumentType.greedyString())
                                        .executes(SeedMapCommands::setSeed)))
                        .then(LiteralArgumentBuilder.<S>literal("next").executes(ctx -> {
                            Navigator.next(Minecraft.getInstance(), false);
                            return 1;
                        }))
                        .then(LiteralArgumentBuilder.<S>literal("stop").executes(ctx -> {
                            Navigator.clear();
                            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.1")));
                            return 1;
                        }))
                        .then(LiteralArgumentBuilder.<S>literal("looted").executes(SeedMapCommands::markLooted))
                        .then(LiteralArgumentBuilder.<S>literal("dbrules").executes(SeedMapCommands::dbRules))
                        .then(LiteralArgumentBuilder.<S>literal("realm")
                                .executes(SeedMapCommands::showRealm)
                                .then(RequiredArgumentBuilder.<S, String>argument("name", StringArgumentType.greedyString())
                                        .suggests((ctx, builder) -> builder.suggest("auto").buildFuture())
                                        .executes(SeedMapCommands::setRealm)))
                        .then(LiteralArgumentBuilder.<S>literal("find")
                                .then(RequiredArgumentBuilder.<S, String>argument("type", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            for (StructureCategory c : StructureCategory.all()) {
                                                if (!c.isDynamic()) builder.suggest(c.id, Component.literal(c.name()));
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(SeedMapCommands::find)));
    }

    private static <S> int setSeed(CommandContext<S> ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.2")));
            return 0;
        }
        String text = StringArgumentType.getString(ctx, "seed").trim();
        OptionalLong seed = WorldManager.parseSeed(text);
        if (seed.isEmpty()) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.3")));
            return 0;
        }
        ZhivchikSeedMap.config.serverSeeds.put(WorldManager.serverId(mc), text);
        ZhivchikSeedMap.config.save();
        WorldManager.invalidate();
        Navigator.clear();
        Mc.chat(Component.literal(L.t("zsm.seedmapcommands.4", seed.getAsLong())));
        return 1;
    }

    private static <S> int find(CommandContext<S> ctx) {
        Minecraft mc = Minecraft.getInstance();
        StructureCategory c = StructureCategory.byId(StringArgumentType.getString(ctx, "type"));
        SeedWorld w = WorldManager.get();
        if (c == null) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.5")));
            return 0;
        }
        if (w == null || mc.player == null || mc.level == null) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.6")));
            return 0;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        if (!w.hasDim(dim) || !w.dim(dim).categories().contains(c)) {
            Mc.chat(Component.literal(L.t("zsm.seedmapcommands.7", c.name())));
            return 0;
        }
        Navigator.findAndSet(mc, w, dim, c, mc.player.getX(), mc.player.getZ(), false);
        return 1;
    }

    private static <S> int dbRules(CommandContext<S> ctx) {
        if (!FirebaseSync.isFirebase(ZhivchikSeedMap.config.syncUrl)) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.8")));
            return 0;
        }
        if (ZhivchikSeedMap.config.syncSecret == null || ZhivchikSeedMap.config.syncSecret.isBlank()) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.9")));
            return 0;
        }
        String rules = FirebaseSync.rulesJson(SeedMapConfig.FIREBASE_OPEN_NODES);
        Minecraft.getInstance().keyboardHandler.setClipboard(rules);
        try {
            java.nio.file.Path file = Platform.configDir().resolve("zhivchiks_seedmap_firebase_rules.json");
            java.nio.file.Files.writeString(file, rules);
        } catch (Exception ignored) {
        }
        Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.10")));
        return 1;
    }

    private static <S> int showRealm(CommandContext<S> ctx) {
        Minecraft mc = Minecraft.getInstance();
        String manual = ZhivchikSeedMap.config.serverRealms.getOrDefault(WorldManager.serverId(mc), "");
        String cur = RealmDetector.current(mc);
        Mc.chat(Component.literal(L.t("zsm.seedmapcommands.11", (cur.isEmpty() ? L.t("zsm.seedmapcommands.12") : cur), (manual.isEmpty() ? L.t("zsm.seedmapcommands.13", (RealmDetector.source().isEmpty() ? "" : ": " + RealmDetector.source())) : L.t("zsm.seedmapcommands.14")))));
        return 1;
    }

    private static <S> int setRealm(CommandContext<S> ctx) {
        Minecraft mc = Minecraft.getInstance();
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.equalsIgnoreCase("auto") || name.equalsIgnoreCase("авто")) {
            ZhivchikSeedMap.config.serverRealms.remove(WorldManager.serverId(mc));
        } else {
            ZhivchikSeedMap.config.serverRealms.put(WorldManager.serverId(mc), RealmDetector.normalize(name));
        }
        ZhivchikSeedMap.config.save();
        return showRealm(ctx);
    }

    private static <S> int markLooted(CommandContext<S> ctx) {
        if (!Navigator.markTargetLooted(Minecraft.getInstance())) {
            Mc.chat(Component.literal("§b" + L.t("zsm.seedmapcommands.15")));
            return 0;
        }
        return 1;
    }

    static void tick(Minecraft mc) {
        if (openMapNextTick && Mc.screen() == null) {
            openMapNextTick = false;
            Mc.setScreen(new SeedMapScreen());
        }
    }
}
