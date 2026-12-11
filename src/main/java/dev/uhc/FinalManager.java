package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Borde con duracion calculada y secuencia final:
 * teletransporte a un radio alrededor del Templo 5 (o del spawn), borde que se cierra andando,
 * aviso a 500, jefe a 400 (de momento simulado) y cuenta atras de 10 s para reactivar el PvP.
 */
public class FinalManager {

    public enum Phase { NONE, TELEPORTING, SHRINKING, BOSS, COUNTDOWN }

    private final UHCPlugin plugin;
    private final SpawnFinder spawnFinder;

    private Phase phase = Phase.NONE;
    private boolean warned = false;
    private BukkitTask monitor;
    private BukkitTask countdown;

    public FinalManager(UHCPlugin plugin) {
        this.plugin = plugin;
        this.spawnFinder = new SpawnFinder(plugin);
    }

    public Phase getPhase() { return phase; }
    public boolean isActive() { return phase != Phase.NONE; }

    public static String fmt(long secs) {
        return (secs / 60) + " min " + (secs % 60) + " s";
    }

    private World world() {
        World w = Bukkit.getWorld(plugin.getSettings().worldName);
        return w != null ? w : Bukkit.getWorlds().get(0);
    }

    private Location center(World w) {
        TempleRegistry.Temple t = plugin.getTemples().get(5);
        if (t != null) return new Location(w, t.x() + 0.5, t.y(), t.z() + 0.5);
        return w.getSpawnLocation();
    }

    // ------------------------------------------------------------------ borde

    /** Cierra (o abre) el borde hasta el tamano indicado; la duracion sale de la velocidad de andar. */
    public long shrinkTo(World w, double target) {
        WorldBorder wb = w.getWorldBorder();
        double dist = Math.abs(wb.getSize() - target) / 2.0;
        long secs = Math.max(1L, Math.round(dist / plugin.getSettings().borderSpeed));
        wb.setSize(target, secs);
        return secs;
    }

    // ------------------------------------------------------------------ secuencia final

    public void startFinal(CommandSender sender) {
        GameManager g = plugin.getGame();
        if (g.getState() != GameManager.State.RUNNING) {
            sender.sendMessage(UHCPlugin.msg("La partida no está en curso.", NamedTextColor.RED));
            return;
        }
        if (phase != Phase.NONE) {
            sender.sendMessage(UHCPlugin.msg("El final ya está en marcha (fase " + phase + ").", NamedTextColor.RED));
            return;
        }
        Settings s = plugin.getSettings();
        World w = world();

        List<Player> players = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (g.isInGame(id) && g.isAlive(id)) players.add(p);
        }
        if (players.isEmpty()) {
            sender.sendMessage(UHCPlugin.msg("No hay supervivientes conectados.", NamedTextColor.RED));
            return;
        }

        phase = Phase.TELEPORTING;
        warned = false;
        g.setPvpEnabled(false);

        Location c = center(w);
        WorldBorder wb = w.getWorldBorder();
        wb.setCenter(c.getX(), c.getZ());
        wb.setSize(s.finalRadius * 2.0 + 400);

        Bukkit.broadcast(UHCPlugin.msg("¡FINAL! Teletransportando a los supervivientes...", NamedTextColor.GOLD));
        saveState();

        spawnFinder.find(w, c, 0, s.finalRadius, 50, players.size(), locs -> {
            List<CompletableFuture<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                if (p.isOnline()) futures.add(p.teleportAsync(locs.get(i)));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                    .whenComplete((r, t) -> Bukkit.getScheduler().runTask(plugin, this::beginShrink));
        });
    }

    private void beginShrink() {
        if (phase != Phase.TELEPORTING) return;
        Settings s = plugin.getSettings();
        long secs = shrinkTo(world(), s.finalBossSize);
        phase = Phase.SHRINKING;
        warned = false;

        Bukkit.broadcast(UHCPlugin.msg("El borde se cierra hasta " + s.finalBossSize + " bloques. Tardará " + fmt(secs)
                + ". PvP desactivado.", NamedTextColor.RED));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Component.text("¡FINAL!", NamedTextColor.DARK_RED, TextDecoration.BOLD),
                    Component.text("El borde se cierra", NamedTextColor.GRAY)));
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 0.8f);
        }
        startMonitor();
        saveState();
    }

    private void startMonitor() {
        if (monitor != null) monitor.cancel();
        monitor = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMonitor, 20L, 20L);
    }

    private void tickMonitor() {
        if (phase != Phase.SHRINKING) {
            if (monitor != null) monitor.cancel();
            return;
        }
        Settings s = plugin.getSettings();
        double size = world().getWorldBorder().getSize();

        if (!warned && size <= s.finalWarnSize) {
            warned = true;
            Bukkit.broadcast(UHCPlugin.msg("¡El jefe aparecerá en el centro cuando el borde llegue a " + s.finalBossSize + "!", NamedTextColor.GOLD));
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.7f);
            saveState();
        }
        if (size <= s.finalBossSize + 1) {
            spawnBoss();
        }
    }

    /** Placeholder: el jefe real llegara en una fase posterior. */
    private void spawnBoss() {
        phase = Phase.BOSS;
        if (monitor != null) monitor.cancel();
        Bukkit.broadcast(UHCPlugin.msg("¡EL JEFE HA APARECIDO! Sin PvP: colaborad para derrotarlo.", NamedTextColor.DARK_RED));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Component.text("¡EL JEFE!", NamedTextColor.DARK_RED, TextDecoration.BOLD),
                    Component.text("Colaborad para derrotarlo", NamedTextColor.GRAY)));
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 1f);
        }
        Bukkit.broadcast(UHCPlugin.msg("(Aún no hay jefe real: usa /final jefe para simular que cae.)", NamedTextColor.GRAY));
        saveState();
    }

    public void bossDefeated(CommandSender sender) {
        if (phase != Phase.BOSS) {
            sender.sendMessage(UHCPlugin.msg("No hay jefe activo ahora mismo.", NamedTextColor.RED));
            return;
        }
        phase = Phase.COUNTDOWN;
        int delay = plugin.getSettings().finalPvpDelay;
        Bukkit.broadcast(UHCPlugin.msg("¡El jefe ha caído! La cuenta atrás del PvP empieza en " + delay + " segundos. Repartid el botín.", NamedTextColor.GREEN));
        countdown = Bukkit.getScheduler().runTaskLater(plugin, this::startCountdown, delay * 20L);
        saveState();
    }

    private void startCountdown() {
        countdown = new BukkitRunnable() {
            int left = 10;

            @Override
            public void run() {
                if (phase != Phase.COUNTDOWN) {
                    cancel();
                    return;
                }
                if (left > 0) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.showTitle(Title.title(Component.text("PvP en " + left, NamedTextColor.RED, TextDecoration.BOLD),
                                Component.empty(),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ZERO)));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
                    }
                    left--;
                } else {
                    finishFinal();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void finishFinal() {
        phase = Phase.NONE;
        plugin.getGame().setPvpEnabled(true);
        Bukkit.broadcast(UHCPlugin.msg("¡PVP ACTIVADO! Que gane el mejor.", NamedTextColor.DARK_RED));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Component.text("¡PVP ACTIVADO!", NamedTextColor.DARK_RED, TextDecoration.BOLD), Component.empty()));
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
        }
        plugin.getGame().saveState();
        saveState();
    }

    public void cancel(CommandSender sender) {
        if (phase == Phase.NONE) {
            sender.sendMessage(UHCPlugin.msg("No hay un final en marcha.", NamedTextColor.RED));
            return;
        }
        stopTasks();
        phase = Phase.NONE;
        WorldBorder wb = world().getWorldBorder();
        wb.setSize(wb.getSize()); // detiene el cierre en el tamano actual
        plugin.getDays().applyPvp();
        saveState();
        sender.sendMessage(UHCPlugin.msg("Final cancelado. El borde se queda como está.", NamedTextColor.YELLOW));
    }

    /** Llamado por /uhcstop. El borde lo resetea GameManager. */
    public void reset() {
        stopTasks();
        phase = Phase.NONE;
        warned = false;
        saveState();
    }

    private void stopTasks() {
        if (monitor != null) monitor.cancel();
        if (countdown != null) countdown.cancel();
        monitor = null;
        countdown = null;
    }

    /** Si alguien entra durante el final fuera del borde, lo mueve dentro. */
    public void handleJoin(Player p) {
        if (phase != Phase.SHRINKING && phase != Phase.BOSS && phase != Phase.COUNTDOWN) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            UUID id = p.getUniqueId();
            if (!plugin.getGame().isAlive(id)) return;
            World w = world();
            if (!p.getWorld().equals(w)) return;
            WorldBorder wb = w.getWorldBorder();
            if (wb.isInside(p.getLocation())) return;
            double maxR = Math.max(10, Math.min(plugin.getSettings().finalRadius, wb.getSize() / 2.0 - 20));
            spawnFinder.find(w, wb.getCenter(), 0, maxR, 0, 1, locs -> p.teleportAsync(locs.get(0)));
        }, 20L);
    }

    // ------------------------------------------------------------------ persistencia

    private File file() {
        return new File(plugin.getDataFolder(), "final.yml");
    }

    private void saveState() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("phase", phase.name());
        y.set("warned", warned);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar final.yml: " + ex.getMessage());
        }
    }

    public void load() {
        File f = file();
        if (f.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            try {
                phase = Phase.valueOf(y.getString("phase", "NONE"));
            } catch (IllegalArgumentException e) {
                phase = Phase.NONE;
            }
            warned = y.getBoolean("warned", false);
        }
        if (plugin.getGame().getState() != GameManager.State.RUNNING) phase = Phase.NONE;

        switch (phase) {
            case TELEPORTING -> phase = Phase.NONE;
            case COUNTDOWN -> {
                phase = Phase.NONE;
                plugin.getGame().setPvpEnabled(true);
            }
            case SHRINKING -> startMonitor();
            default -> { }
        }
    }
}
