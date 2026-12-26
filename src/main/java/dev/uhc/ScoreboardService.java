package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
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
                Component.text("UHC", NamedTextColor.GOLD, TextDecoration.BOLD));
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

        l.add(Component.empty());
        l.add(Component.text("Día: ", NamedTextColor.GRAY).append(Component.text(plugin.getDays().getDay() + "/" + DayManager.MAX_DAY, NamedTextColor.WHITE)));
        if (g.getState() == GameManager.State.ENDED) {
            l.add(Component.text("PARTIDA FINALIZADA", NamedTextColor.RED, TextDecoration.BOLD));
        } else if (plugin.getDays().isPaused()) {
            l.add(Component.text("EN PAUSA", NamedTextColor.YELLOW, TextDecoration.BOLD));
        } else {
            Duration d = Duration.ofMillis(Math.max(0, System.currentTimeMillis() - g.getStartMillis()));
            String time = String.format("%02d:%02d:%02d", d.toHours(), d.toMinutesPart(), d.toSecondsPart());
            l.add(Component.text("Tiempo: ", NamedTextColor.GRAY).append(Component.text(time, NamedTextColor.WHITE)));
        }
        l.add(Component.text("PvP: ", NamedTextColor.GRAY).append(g.isPvpEnabled()
                ? Component.text("ON", NamedTextColor.RED) : Component.text("OFF", NamedTextColor.GREEN)));
        World bw = Bukkit.getWorld(plugin.getSettings().worldName);
        if (bw != null) {
            l.add(Component.text("Borde: ", NamedTextColor.GRAY).append(Component.text(Math.round(plugin.getBarrier().size()), NamedTextColor.WHITE)));
        }
        l.add(Component.empty());
        if (team != null) {
            l.add(Component.text(team.name(), team.color(), TextDecoration.BOLD));
            for (UUID m : team.members()) {
                boolean alive = g.isAlive(m);
                Component name = Component.text("● ", alive ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .append(Component.text(g.getName(m), alive ? NamedTextColor.WHITE : NamedTextColor.GRAY));
                l.add(name);
            }
        }
        l.add(Component.empty());
        l.add(Component.text("Kills: ", NamedTextColor.GRAY).append(Component.text(g.getKills(id), NamedTextColor.WHITE)));
        l.add(Component.text("Vivos: ", NamedTextColor.GRAY).append(Component.text(g.getAliveCount(), NamedTextColor.WHITE)));
        return l.size() > MAX_LINES ? l.subList(0, MAX_LINES) : l;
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
