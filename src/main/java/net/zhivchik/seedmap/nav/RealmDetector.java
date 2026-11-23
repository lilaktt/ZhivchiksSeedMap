package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.mixin.PlayerTabOverlayAccessor;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RealmDetector {
    private static final Pattern COMMAND = Pattern.compile(
            "^/?(?:an|anarchy|anarhia|анархия|анархія|анарх)\\s*[-#№]?\\s*(\\d{1,4})\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SERVER_COMMAND = Pattern.compile("^/?server\\s+([\\w.\\-]{1,40})\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONNECTING = Pattern.compile(
            "(?:Подключение к|Подключаем вас к|Підключення до|Connecting to|Sending you to)\\s+([\\w.\\-]{1,40})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TEXT = Pattern.compile(
            "(?:анарх[а-яіїєґ]*|anarch[a-z]*)\\s*[#№:\\-]?\\s*(\\d{1,4})|\\b(?:an|ан)-?(\\d{1,4})\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static volatile String detected = "";
    private static volatile String source = "";
    private static int ticks;

    private RealmDetector() {}

    public static String current(Minecraft mc) {
        if (mc.hasSingleplayerServer()) return "";
        String manual = ZhivchikSeedMap.config.serverRealms.getOrDefault(WorldManager.serverId(mc), "").trim();
        if (!manual.isEmpty()) return normalize(manual);
        return detected;
    }

    public static String detected() {
        return detected;
    }

    public static String source() {
        return source;
    }

    public static void onCommand(String command) {
        Matcher m = COMMAND.matcher(command.trim());
        if (m.matches()) {
            set("an" + Integer.parseInt(m.group(1)), L.t("zsm.realmdetector.1", command.trim()));
            return;
        }
        m = SERVER_COMMAND.matcher(command.trim());
        if (m.matches()) set(normalize(m.group(1)), L.t("zsm.realmdetector.1", command.trim()));
    }

    public static void onGameMessage(Component message) {
        String s = message.getString();
        Matcher m = CONNECTING.matcher(s);
        if (m.find()) {
            String name = normalize(m.group(1));
            if (!name.contains("lobby") && !name.contains("hub") && !name.contains("лобби")) {
                set(name, L.t("zsm.realmdetector.2", m.group(1)));
            }
        }
    }

    public static void tick(Minecraft mc) {
        if (++ticks % 40 != 0 || mc.level == null || mc.hasSingleplayerServer()) return;
        scan(mc);
    }

    public static void scan(Minecraft mc) {
        StringBuilder text = new StringBuilder();
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj != null) {
            text.append(obj.getDisplayName().getString()).append('\n');
            int n = 0;
            for (PlayerScoreEntry e : sb.listPlayerScores(obj)) {
                if (e.isHidden() || ++n > 20) continue;
                PlayerTeam team = sb.getPlayersTeam(e.owner());
                Component line = e.display() != null ? e.display() : PlayerTeam.formatNameForTeam(team, e.ownerName());
                text.append(line.getString()).append('\n');
            }
        }
        PlayerTabOverlayAccessor tab = (PlayerTabOverlayAccessor) Mc.tabList();
        if (tab.zhivchik$header() != null) text.append(tab.zhivchik$header().getString()).append('\n');
        if (tab.zhivchik$footer() != null) text.append(tab.zhivchik$footer().getString()).append('\n');
        String found = fromText(text.toString());
        if (found != null) set(found, L.t("zsm.realmdetector.3"));
    }

    public static String fromText(String text) {
        Matcher m = TEXT.matcher(text);
        if (!m.find()) return null;
        String num = m.group(1) != null ? m.group(1) : m.group(2);
        return "an" + Integer.parseInt(num);
    }

    public static String normalize(String name) {
        String s = name.trim();
        String byText = fromText(s);
        if (byText != null) return byText;
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}._\\-]", "");
    }

    private static void set(String realm, String from) {
        if (realm == null || realm.isEmpty()) return;
        detected = realm;
        source = from;
    }

    public static void reset() {
        detected = "";
        source = "";
    }
}
