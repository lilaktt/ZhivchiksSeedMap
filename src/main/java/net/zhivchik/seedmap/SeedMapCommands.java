package net.zhivchik.seedmap;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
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

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("seedmap")
                        .executes(ctx -> {
                            openMapNextTick = true;
                            return 1;
                        })
                        .then(ClientCommands.literal("seed")
                                .then(ClientCommands.argument("seed", StringArgumentType.greedyString())
                                        .executes(SeedMapCommands::setSeed)))
                        .then(ClientCommands.literal("next").executes(ctx -> {
                            Navigator.next(Minecraft.getInstance(), false);
                            return 1;
                        }))
                        .then(ClientCommands.literal("stop").executes(ctx -> {
                            Navigator.clear();
                            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.1")));
                            return 1;
                        }))
                        .then(ClientCommands.literal("looted").executes(SeedMapCommands::markLooted))
                        .then(ClientCommands.literal("dbrules").executes(SeedMapCommands::dbRules))
                        .then(ClientCommands.literal("realm")
                                .executes(SeedMapCommands::showRealm)
                                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                        .suggests((ctx, builder) -> builder.suggest("auto").buildFuture())
                                        .executes(SeedMapCommands::setRealm)))
                        .then(ClientCommands.literal("find")
                                .then(ClientCommands.argument("type", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            for (StructureCategory c : StructureCategory.all()) {
                                                if (!c.isDynamic()) builder.suggest(c.id, Component.literal(c.name()));
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(SeedMapCommands::find)))));
    }

    private static int setSeed(CommandContext<FabricClientCommandSource> ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.2")));
            return 0;
        }
        String text = StringArgumentType.getString(ctx, "seed").trim();
        OptionalLong seed = WorldManager.parseSeed(text);
        if (seed.isEmpty()) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.3")));
            return 0;
        }
        ZhivchikSeedMap.config.serverSeeds.put(WorldManager.serverId(mc), text);
        ZhivchikSeedMap.config.save();
        WorldManager.invalidate();
        Navigator.clear();
        ctx.getSource().sendFeedback(Component.literal(L.t("zsm.seedmapcommands.4", seed.getAsLong())));
        return 1;
    }

    private static int find(CommandContext<FabricClientCommandSource> ctx) {
        Minecraft mc = Minecraft.getInstance();
        StructureCategory c = StructureCategory.byId(StringArgumentType.getString(ctx, "type"));
        SeedWorld w = WorldManager.get();
        if (c == null) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.5")));
            return 0;
        }
        if (w == null || mc.player == null || mc.level == null) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.6")));
            return 0;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        if (!w.hasDim(dim) || !w.dim(dim).categories().contains(c)) {
            ctx.getSource().sendFeedback(Component.literal(L.t("zsm.seedmapcommands.7", c.name())));
            return 0;
        }
        Navigator.findAndSet(mc, w, dim, c, mc.player.getX(), mc.player.getZ(), false);
        return 1;
    }

    private static int dbRules(CommandContext<FabricClientCommandSource> ctx) {
        if (!FirebaseSync.isFirebase(ZhivchikSeedMap.config.syncUrl)) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.8")));
            return 0;
        }
        if (ZhivchikSeedMap.config.syncSecret == null || ZhivchikSeedMap.config.syncSecret.isBlank()) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.9")));
            return 0;
        }
        String rules = FirebaseSync.rulesJson(SeedMapConfig.FIREBASE_OPEN_NODES);
        Minecraft.getInstance().keyboardHandler.setClipboard(rules);
        try {
            java.nio.file.Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("zhivchiks_seedmap_firebase_rules.json");
            java.nio.file.Files.writeString(file, rules);
        } catch (Exception ignored) {
        }
        ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.10")));
        return 1;
    }

    private static int showRealm(CommandContext<FabricClientCommandSource> ctx) {
        Minecraft mc = Minecraft.getInstance();
        String manual = ZhivchikSeedMap.config.serverRealms.getOrDefault(WorldManager.serverId(mc), "");
        String cur = RealmDetector.current(mc);
        ctx.getSource().sendFeedback(Component.literal(L.t("zsm.seedmapcommands.11", (cur.isEmpty() ? L.t("zsm.seedmapcommands.12") : cur), (manual.isEmpty() ? L.t("zsm.seedmapcommands.13", (RealmDetector.source().isEmpty() ? "" : ": " + RealmDetector.source())) : L.t("zsm.seedmapcommands.14")))));
        return 1;
    }

    private static int setRealm(CommandContext<FabricClientCommandSource> ctx) {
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

    private static int markLooted(CommandContext<FabricClientCommandSource> ctx) {
        if (!Navigator.markTargetLooted(Minecraft.getInstance())) {
            ctx.getSource().sendFeedback(Component.literal("§b" + L.t("zsm.seedmapcommands.15")));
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
