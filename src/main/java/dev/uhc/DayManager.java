package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Dia de la partida, controlado a mano con /dia.
 * Cada jugador recuerda el ultimo dia que vio; si se conecta tarde, le saltan los anuncios pendientes.
 */
public class DayManager {

    public static final int MAX_DAY = 5;

    private final UHCPlugin plugin;
    private int day = 0;
    private long pausedAt = 0;   // 0 = en marcha
    private boolean barrierWasRunning = false;
    private final Map<UUID, Integer> seen = new HashMap<>();

    public DayManager(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    public int getDay() { return day; }
    public boolean isPaused() { return pausedAt > 0; }

    public void pause(CommandSender sender) {
        if (plugin.getGame().getState() != GameManager.State.RUNNING || plugin.getFinalManager().isActive()) {
            sender.sendMessage(UHCPlugin.msg("Solo se puede pausar con la partida en curso y antes del final.", NamedTextColor.RED));
            return;
        }
        if (isPaused()) {
            sender.sendMessage(UHCPlugin.msg("Ya está en pausa.", NamedTextColor.YELLOW));
            return;
        }
        pausedAt = System.currentTimeMillis();
        barrierWasRunning = plugin.getBarrier().isRunning();
        plugin.getBarrier().stopMoving();
        applyPvp();
        plugin.getGame().saveState();
        save();
        Bukkit.broadcast(UHCPlugin.msg("Día " + day + " en PAUSA: barrera parada, sin daño de barrera y sin PvP.", NamedTextColor.YELLOW));
    }

    public void resume(CommandSender sender) {
        if (!isPaused()) {
            sender.sendMessage(UHCPlugin.msg("No está en pausa.", NamedTextColor.YELLOW));
            return;
        }
        plugin.getGame().shiftStart(System.currentTimeMillis() - pausedAt);
        pausedAt = 0;
        if (barrierWasRunning) plugin.getBarrier().play();
        applyPvp();
        plugin.getGame().saveState();
        save();
        Bukkit.broadcast(UHCPlugin.msg("Sigue el día " + day + ".", NamedTextColor.GREEN));
    }

    /** 0 = mobs base, 1 = dia 3 (+2 mobs, mas duros), 2 = dia 5 (+2 mobs, aun mas duros). */
    public int getMobTier() { return day >= 5 ? 2 : day >= 3 ? 1 : 0; }

    public boolean pvpForDay(int d) {
        return plugin.getConfig().getBoolean("pvp-by-day." + d, d > 0);
    }

    public void applyPvp() {
        if (plugin.getFinalManager().isActive()) return;
        plugin.getGame().setPvpEnabled(!isPaused() && pvpForDay(day));
    }

    public void onGameStart() {
        day = 0;
        pausedAt = 0;
        seen.clear();
        applyPvp();
        save();
    }

    public void reset() {
        day = 0;
        pausedAt = 0;
        seen.clear();
        save();
    }

    public void setDay(CommandSender sender, int newDay) {
        if (plugin.getGame().getState() != GameManager.State.RUNNING) {
            sender.sendMessage(UHCPlugin.msg("Solo se puede cambiar el día con la partida en curso.", NamedTextColor.RED));
            return;
        }
        if (newDay < 0 || newDay > MAX_DAY) {
            sender.sendMessage(UHCPlugin.msg("El día debe estar entre 0 y " + MAX_DAY + ".", NamedTextColor.RED));
            return;
        }
        int old = day;
        if (newDay == old) {
            sender.sendMessage(UHCPlugin.msg("Ya estás en el día " + old + ".", NamedTextColor.YELLOW));
            return;
        }

        if (isPaused()) resume(sender);
        day = newDay;
        if (newDay < old) {
            seen.replaceAll((k, v) -> Math.min(v, newDay));
        }
        applyPvp();
        plugin.getBarrier().onDay(newDay);

        // Aviso al admin si falta registrar el templo cuyas coordenadas se publican hoy
        for (int d = old + 1; d <= newDay; d++) {
            if (d >= 2 && plugin.getTemples().get(d - 1) == null) {
                sender.sendMessage(UHCPlugin.msg("Aviso: el Templo " + (d - 1) + " no está registrado (/templo set " + (d - 1) + "). No se publicarán sus coordenadas.", NamedTextColor.GOLD));
            }
        }

        if (newDay > old) {
            for (Player p : Bukkit.getOnlinePlayers()) deliver(p);
        } else {
            Bukkit.broadcast(UHCPlugin.msg("El día se ha revertido al día " + newDay + ".", NamedTextColor.YELLOW));
        }
        save();
        sender.sendMessage(UHCPlugin.msg("Día " + newDay + " activado. PvP: " + (plugin.getGame().isPvpEnabled() ? "ON" : "OFF"), NamedTextColor.GREEN));
    }

    /** Muestra a un jugador los dias que aun no ha visto, en orden. */
    public void deliver(Player p) {
        if (plugin.getGame().getState() != GameManager.State.RUNNING) return;
        UUID id = p.getUniqueId();
        int from = seen.getOrDefault(id, 0) + 1;
        if (from > day) return;
        seen.put(id, day);

        int i = 0;
        for (int d = from; d <= day; d++) {
            final int dd = d;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) announce(p, dd);
            }, i * 120L);
            i++;
        }
    }

    public void handleJoin(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) deliver(p);
        }, 40L);
    }

    private void announce(Player p, int d) {
        boolean pvp = pvpForDay(d);
        p.showTitle(Title.title(
                Component.text("DÍA " + d, NamedTextColor.GOLD, TextDecoration.BOLD),
                Component.text(pvp ? "PvP activado" : "PvP desactivado", pvp ? NamedTextColor.RED : NamedTextColor.GREEN),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1))));
        p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1f);

        p.sendMessage(Component.text("══════ DÍA " + d + " ══════", NamedTextColor.GOLD, TextDecoration.BOLD));
        p.sendMessage(Component.text(pvp ? "El PvP está ACTIVADO." : "El PvP está DESACTIVADO.", pvp ? NamedTextColor.RED : NamedTextColor.GREEN));

        if (d >= 2) {
            TempleRegistry.Temple t = plugin.getTemples().get(d - 1);
            if (t != null) {
                p.sendMessage(Component.text("Coordenadas del Templo " + (d - 1) + ": " + t.describe(), NamedTextColor.YELLOW));
            }
            p.sendMessage(Component.text("Se abre el portal del Templo " + (d - 1) + " hacia el Templo " + d + " (sin coordenadas).", NamedTextColor.AQUA));
        } else {
            p.sendMessage(Component.text("El Templo 1 existe, pero su portal sigue cerrado. Quien lo encuentre, suerte.", NamedTextColor.AQUA));
        }
        if (d == 3 || d == 5) {
            p.sendMessage(Component.text("Aparecen mobs nuevos y los anteriores son más duros.", NamedTextColor.DARK_RED));
        }
    }

    // ------------------------------------------------------------------ persistencia

    private File file() {
        return new File(plugin.getDataFolder(), "day.yml");
    }

    public void load() {
        File f = file();
        if (f.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            day = y.getInt("day", 0);
            pausedAt = y.getLong("paused-at", 0);
            barrierWasRunning = y.getBoolean("barrier-was-running");
            ConfigurationSection s = y.getConfigurationSection("seen");
            if (s != null) {
                for (String k : s.getKeys(false)) {
                    try { seen.put(UUID.fromString(k), s.getInt(k)); } catch (IllegalArgumentException ignored) { }
                }
            }
        }
        if (plugin.getGame().getState() != GameManager.State.RUNNING) {
            day = 0;
            pausedAt = 0;
            seen.clear();
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("day", day);
        y.set("paused-at", pausedAt);
        y.set("barrier-was-running", barrierWasRunning);
        for (var e : seen.entrySet()) y.set("seen." + e.getKey(), e.getValue());
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar day.yml: " + ex.getMessage());
        }
    }
}
