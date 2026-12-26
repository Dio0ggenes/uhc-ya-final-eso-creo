package dev.uhc;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;
import org.bukkit.scheduler.BukkitTask;

import java.lang.management.ManagementFactory;
import java.util.*;

/** Marcador lateral (equipo, dia, tiempo, kills) y brujula de companeros en la action bar. */
public class ScoreboardService {

    private static final int MAX_LINES = 15;
    private static final String[] ARROWS = {"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"};

    private final UHCPlugin plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private BukkitTask task;
    private int tick = 0;

    public ScoreboardService(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::update, 20L, 10L);
    }

    public void stop() {
        if (task != null) task.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (boards.containsKey(p.getUniqueId())) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        boards.clear();
    }

    public void remove(UUID id) {
        boards.remove(id);
    }

    private void update() {
        tick++;
        GameManager g = plugin.getGame();
        boolean running = g.getState() == GameManager.State.RUNNING || g.getState() == GameManager.State.ENDED;

        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!running || !g.isInGame(id)) {
                if (boards.remove(id) != null) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                continue;
            }
            if (tick % 2 == 0) renderBoard(p, g);
            if (g.getState() == GameManager.State.RUNNING && g.isAlive(id)) renderCompass(p, g);
        }
    }

    // ---------------------------------------------------------------- marcador

    private Scoreboard create() {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective("uhc", Criteria.DUMMY,
                Component.text("Weekly UHC", NamedTextColor.AQUA, TextDecoration.BOLD));
        o.numberFormat(NumberFormat.blank());
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (int i = 0; i < MAX_LINES; i++) {
            Team t = sb.registerNewTeam("l" + i);
            t.addEntry(entry(i));
        }
        return sb;
    }

    private String entry(int i) {
        return "\u00A7" + Integer.toHexString(i);
    }

    private void renderBoard(Player p, GameManager g) {
        Scoreboard sb = boards.get(p.getUniqueId());
        if (sb == null) {
            sb = create();
            boards.put(p.getUniqueId(), sb);
            p.setScoreboard(sb);
        }
        Objective o = sb.getObjective("uhc");
        if (o == null) return;

        List<Component> lines = buildLines(p, g);
        for (int i = 0; i < MAX_LINES; i++) {
            String e = entry(i);
            Team t = sb.getTeam("l" + i);
            if (t == null) continue;
            if (i < lines.size()) {
                t.prefix(lines.get(i));
                o.getScore(e).setScore(MAX_LINES - i);
            } else {
                sb.resetScores(e);
            }
        }
    }

    private List<Component> buildLines(Player p, GameManager g) {
        List<Component> l = new ArrayList<>();
        UUID id = p.getUniqueId();
        GameTeam team = g.getTeamOf(id);
        var data = p.getPersistentDataContainer();

        // Tiempo jugado en esta partida: estadistica actual menos la que tenia al empezar
        int total = p.getStatistic(Statistic.PLAY_ONE_MINUTE);
        Long stamp = data.get(key("game"), PersistentDataType.LONG);
        if (stamp == null || stamp != g.getStartMillis()) {
            data.set(key("game"), PersistentDataType.LONG, g.getStartMillis());
            data.set(key("played_from"), PersistentDataType.INTEGER, total);
            data.set(key("gold"), PersistentDataType.INTEGER, 0);
        }
        long played = (total - data.getOrDefault(key("played_from"), PersistentDataType.INTEGER, total)) / 20L;
        int nuggets = data.getOrDefault(key("gold"), PersistentDataType.INTEGER, 0);

        l.add(Component.empty());
        l.add(row("★", NamedTextColor.LIGHT_PURPLE, "Gemas ", String.valueOf(plugin.getGems().remaining())));
        l.add(row("⚔", NamedTextColor.RED, "Kills ", String.valueOf(g.getKills(id))));
        l.add(row("☠", NamedTextColor.GOLD, "Oro gastado ", String.valueOf(nuggets / 9)));
        l.add(row("⌛", NamedTextColor.AQUA, "Server ", span(ManagementFactory.getRuntimeMXBean().getUptime() / 1000)));
        l.add(row("⌚", NamedTextColor.YELLOW, "Jugado ", span(played)));
        l.add(row("⚒", NamedTextColor.BLUE, "Grupo ", team == null ? "-" : blend(g, team)));
        l.add(Component.empty());
        l.add(Component.text("Día " + plugin.getDays().getDay() + (plugin.getDays().isPaused() ? " (pausa)" : "")
                + " · Borde " + Math.round(plugin.getBarrier().size()), NamedTextColor.GRAY));
        l.add(Component.text("Ping " + p.getPing() + " ms", NamedTextColor.GRAY));
        return l;
    }

    private Component row(String icon, NamedTextColor color, String label, String value) {
        return Component.text(icon + " ", color)
                .append(Component.text(label, NamedTextColor.WHITE))
                .append(Component.text(value, color));
    }

    private String span(long secs) {
        if (secs >= 86400) return secs / 86400 + "d " + secs % 86400 / 3600 + "h";
        if (secs >= 3600) return secs / 3600 + "h " + secs % 3600 / 60 + "m";
        return secs / 60 + "m " + secs % 60 + "s";
    }

    /** Nombre de grupo mezclando los de sus miembros: "Marta" + "Lucas" = "Marcas". */
    private String blend(GameManager g, GameTeam team) {
        List<String> names = new ArrayList<>();
        for (UUID m : team.members()) names.add(g.getName(m));
        if (names.isEmpty()) return "-";
        if (names.size() == 1) return names.get(0);
        if (names.size() == 2) {
            String a = names.get(0), b = names.get(1);
            return a.substring(0, (a.length() + 1) / 2) + b.substring(b.length() / 2);
        }
        StringBuilder out = new StringBuilder();
        for (String n : names) out.append(n, 0, Math.min(3, n.length()));
        return out.toString();
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, "board_" + name);
    }

    public void addGold(Player p, int nuggets) {
        var data = p.getPersistentDataContainer();
        data.set(key("gold"), PersistentDataType.INTEGER,
                data.getOrDefault(key("gold"), PersistentDataType.INTEGER, 0) + nuggets);
    }

    // ---------------------------------------------------------------- brujula de companeros

    private void renderCompass(Player p, GameManager g) {
        GameTeam team = g.getTeamOf(p.getUniqueId());
        if (team == null) return;

        List<Component> parts = new ArrayList<>();
        for (UUID m : team.members()) {
            if (m.equals(p.getUniqueId()) || !g.isAlive(m)) continue;
            Player mate = Bukkit.getPlayer(m);
            if (mate == null) {
                parts.add(Component.text(g.getName(m) + " (offline)", NamedTextColor.GRAY));
                continue;
            }
            if (!mate.getWorld().equals(p.getWorld())) {
                parts.add(Component.text(mate.getName() + " (otra dimensión)", NamedTextColor.GRAY));
                continue;
            }
            Location a = p.getLocation();
            Location b = mate.getLocation();
            double dx = b.getX() - a.getX();
            double dz = b.getZ() - a.getZ();
            double target = Math.toDegrees(Math.atan2(-dx, dz));
            double rel = target - a.getYaw();
            while (rel > 180) rel -= 360;
            while (rel < -180) rel += 360;
            int idx = ((int) Math.round(rel / 45.0) + 8) % 8;
            int dist = (int) Math.round(Math.hypot(dx, dz));
            parts.add(Component.text(mate.getName() + " ", team.color())
                    .append(Component.text(ARROWS[idx] + " " + dist + "m", NamedTextColor.WHITE)));
        }
        if (parts.isEmpty()) return;
        p.sendActionBar(Component.join(net.kyori.adventure.text.JoinConfiguration.separator(
                Component.text("  |  ", NamedTextColor.DARK_GRAY)), parts));
    }
}
