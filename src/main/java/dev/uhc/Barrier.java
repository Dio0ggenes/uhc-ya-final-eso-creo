package dev.uhc;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Barrera propia (cuadrada y atravesable) que sustituye al borde vanilla.
 * Fuera de ella se pierde vida por ciclos. Se dibuja con BlockDisplays de cristal rojo
 * (sin colision) que solo ve el jugador que esta cerca.
 */
public class Barrier implements Listener {

    private static final int TILE = 4;      // lado de cada panel
    private static final int COLS = 12;     // paneles a lo largo (48 bloques)
    private static final int ROWS = 6;      // paneles de alto (24 bloques)
    private static final int VIEW = 64;     // distancia a la que se ve cada pared

    private final UHCPlugin plugin;
    private final SpawnFinder spawnFinder;

    private boolean active = false;
    private boolean running = false;
    private double centerX, centerZ;
    private double half = 10000;
    private double targetHalf = 10000;
    private double speed = 0;               // bloques/segundo de cada pared

    private final Map<UUID, Integer> outside = new HashMap<>();  // segundos desde el ultimo golpe
    private final Map<UUID, Integer> hits = new HashMap<>();     // golpes recibidos en esta salida
    private final Map<UUID, Integer> grace = new HashMap<>();    // segundos de gracia restantes
    private final Set<UUID> quitOutside = new HashSet<>();       // se desconectaron ya estando fuera
    private final Set<UUID> teleporting = new HashSet<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Map<Integer, BlockDisplay>> walls = new HashMap<>();
    private int ticks = 0;

    public Barrier(UHCPlugin plugin) {
        this.plugin = plugin;
        this.spawnFinder = new SpawnFinder(plugin);
    }

    // ------------------------------------------------------------------ estado

    public World world() {
        World w = Bukkit.getWorld(plugin.getSettings().worldName);
        return w != null ? w : Bukkit.getWorlds().get(0);
    }

    public boolean isActive() { return active; }
    public boolean isRunning() { return running; }
    public boolean inGrace(UUID id) { return grace.containsKey(id); }
    public double size() { return half * 2; }
    public double targetSize() { return targetHalf * 2; }
    public Location center() { return new Location(world(), centerX, world().getSpawnLocation().getY(), centerZ); }

    public boolean isInside(Location l) {
        if (!active || l.getWorld() == null || !l.getWorld().equals(world())) return true;
        return Math.abs(l.getX() - centerX) <= half && Math.abs(l.getZ() - centerZ) <= half;
    }

    /** Coloca la barrera de golpe, parada. */
    public void set(Location center, double size) {
        active = true;
        running = false;
        centerX = center.getX();
        centerZ = center.getZ();
        half = targetHalf = size / 2.0;
        speed = 0;
        save();
    }

    /** Avanza hasta el tamano indicado a la velocidad dada. Devuelve los segundos que tardara. */
    public long moveTo(double size, double blocksPerSecond) {
        targetHalf = size / 2.0;
        speed = Math.max(0.01, blocksPerSecond);
        running = true;
        save();
        return Math.max(1L, Math.round(Math.abs(half - targetHalf) / speed));
    }

    public void onDay(int day) {
        if (!active || plugin.getFinalManager().isActive()) return;
        Settings s = plugin.getSettings();
        if (day == 0) {
            set(center(), s.borderSize);
            return;
        }
        double size = s.daySize(day);
        if (size >= size()) {
            // Volver a un dia anterior (pruebas): se abre al momento
            half = targetHalf = size / 2.0;
            running = false;
            save();
            return;
        }
        long secs = moveTo(size, (half - size / 2.0) / (s.barrierMinutes * 60.0));
        Bukkit.broadcast(UHCPlugin.msg("¡La barrera empieza a cerrarse! Llegará a " + Math.round(size)
                + " bloques en " + FinalManager.fmt(secs) + ".", NamedTextColor.RED));
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 64f, 1f);
    }

    public void stopMoving() {
        running = false;
        save();
    }

    public boolean play() {
        if (!active || Math.abs(half - targetHalf) < 0.01) return false;
        running = true;
        save();
        return true;
    }

    public void reset() {
        active = false;
        running = false;
        outside.clear();
        hits.clear();
        grace.clear();
        quitOutside.clear();
        teleporting.clear();
        clearVisuals();
        save();
    }

    public void clearVisuals() {
        for (Player p : Bukkit.getOnlinePlayers()) hideBar(p);
        bars.clear();
        for (var m : walls.values()) for (BlockDisplay d : m.values()) d.remove();
        walls.clear();
    }

    // ------------------------------------------------------------------ bucle

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 5L);
    }

    private void tick() {
        if (!active) return;
        ticks++;
        if (running) advance();
        if (ticks % 2 == 0) for (Player p : Bukkit.getOnlinePlayers()) draw(p);
        if (ticks % 4 == 0) {
            if (plugin.getGame().getState() == GameManager.State.RUNNING && !plugin.getDays().isPaused()) {
                for (Player p : Bukkit.getOnlinePlayers()) second(p);
            } else {
                for (Player p : Bukkit.getOnlinePlayers()) hideBar(p);
            }
        }
        if (ticks % 40 == 0) save();
    }

    private void advance() {
        double step = speed * 0.25;
        if (Math.abs(half - targetHalf) <= step) {
            half = targetHalf;
            running = false;
            save();
            if (!plugin.getFinalManager().isActive()) {
                Bukkit.broadcast(UHCPlugin.msg("La barrera ha terminado de cerrarse por hoy. Tamaño: "
                        + Math.round(size()) + " bloques.", NamedTextColor.GREEN));
                for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1f);
            }
        } else {
            half += half > targetHalf ? -step : step;
        }
    }

    private void second(Player p) {
        UUID id = p.getUniqueId();
        boolean plays = plugin.getGame().isInGame(id) && plugin.getGame().isAlive(id)
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
        if (!plays || p.isDead() || isInside(p.getLocation())) {
            outside.remove(id);
            hits.remove(id);
            grace.remove(id);
            hideBar(p);
            return;
        }

        Integer left = grace.get(id);
        if (left != null) {
            if (left > 0) {
                grace.put(id, left - 1);
                showBar(p, "Vas a ser teletransportado en " + left + " s. ¡Coge lo que puedas!");
            } else {
                rescue(p);
            }
            return;
        }

        showBar(p, "Estás fuera de la zona, por favor vuelve a entrar");
        int n = hits.getOrDefault(id, 0);
        List<Integer> steps = plugin.getSettings().damageSteps();
        int wait = steps.get(Math.min(n, steps.size() - 1));
        int t = outside.getOrDefault(id, 0) + 1;
        if (t >= wait) {
            hits.put(id, n + 1);
            t = 0;
            p.damage(2.0, DamageSource.builder(DamageType.OUTSIDE_BORDER).build());
        }
        outside.put(id, t);
    }

    private void rescue(Player p) {
        UUID id = p.getUniqueId();
        if (!teleporting.add(id)) return;
        double margin = Math.max(0, half - plugin.getSettings().rescueDepth);
        double x = Math.max(centerX - margin, Math.min(centerX + margin, p.getLocation().getX()));
        double z = Math.max(centerZ - margin, Math.min(centerZ + margin, p.getLocation().getZ()));
        Location near = new Location(world(), x, 64, z);
        spawnFinder.find(world(), near, 0, Math.min(40, margin), 0, 1, locs -> {
            teleporting.remove(id);
            if (!p.isOnline() || locs.isEmpty()) return;
            p.setFallDistance(0f);
            p.teleportAsync(locs.get(0)).thenAccept(ok -> {
                if (!ok) return;
                grace.remove(id);
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 5, 4));
                hideBar(p);
                p.sendMessage(UHCPlugin.msg("Has sido llevado dentro de la zona segura.", NamedTextColor.GREEN));
            });
        });
    }

    private void showBar(Player p, String text) {
        BossBar bar = bars.computeIfAbsent(p.getUniqueId(),
                k -> BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS));
        bar.name(Component.text(text, NamedTextColor.RED));
        p.showBossBar(bar);
    }

    private void hideBar(Player p) {
        BossBar bar = bars.get(p.getUniqueId());
        if (bar != null) p.hideBossBar(bar);
    }

    // ------------------------------------------------------------------ dibujo

    private void draw(Player p) {
        Map<Integer, BlockDisplay> mine = walls.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
        Location l = p.getLocation();
        boolean here = l.getWorld() != null && l.getWorld().equals(world());
        for (int side = 0; side < 4; side++) {
            boolean alongZ = side < 2;                      // 0 este, 1 oeste, 2 sur, 3 norte
            int sign = side % 2 == 0 ? 1 : -1;
            double wall = Math.floor((alongZ ? centerX : centerZ) + sign * half);
            double dist = Math.abs((alongZ ? l.getX() : l.getZ()) - wall);
            double pos = alongZ ? l.getZ() : l.getX();
            boolean near = here && dist <= VIEW
                    && Math.abs(pos - (alongZ ? centerZ : centerX)) <= half + VIEW;
            double from = Math.floor(pos / TILE) * TILE - (COLS / 2) * TILE;
            double bottom = Math.floor(l.getY() / TILE) * TILE - 2 * TILE;
            for (int i = 0; i < COLS * ROWS; i++) {
                int key = side * 1000 + i;
                BlockDisplay d = mine.get(key);
                if (!near) {
                    if (d != null) { d.remove(); mine.remove(key); }
                    continue;
                }
                double a = from + (i % COLS) * TILE;
                double y = bottom + (i / COLS) * TILE;
                Location at = new Location(world(), alongZ ? wall : a, y, alongZ ? a : wall);
                if (d == null || !d.isValid()) {
                    if (!at.isChunkLoaded()) continue;
                    mine.put(key, panel(p, at, alongZ));
                } else if (!d.getLocation().equals(at)) {
                    d.teleport(at);
                }
            }
        }
    }

    private BlockDisplay panel(Player p, Location at, boolean alongZ) {
        BlockDisplay d = at.getWorld().spawn(at, BlockDisplay.class, e -> {
            e.setBlock(Material.RED_STAINED_GLASS.createBlockData());
            e.setPersistent(false);
            e.setVisibleByDefault(false);
            e.setBrightness(new Display.Brightness(15, 15));
            Vector3f scale = alongZ ? new Vector3f(0.05f, TILE, TILE) : new Vector3f(TILE, TILE, 0.05f);
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), scale, new Quaternionf()));
        });
        p.showEntity(plugin, d);
        return d;
    }

    // ------------------------------------------------------------------ eventos

    /** Entra con la barrera encima: si al salir estaba dentro, tiene tiempo de gracia. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            boolean wasOutside = quitOutside.remove(id);
            if (!p.isOnline() || !active || wasOutside || plugin.getFinalManager().isActive()) return;
            if (plugin.getGame().getState() != GameManager.State.RUNNING) return;
            if (!plugin.getGame().isAlive(id) || isInside(p.getLocation())) return;
            grace.putIfAbsent(id, plugin.getSettings().graceSeconds);
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.6f);
        }, 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        hideBar(p);
        bars.remove(id);
        Map<Integer, BlockDisplay> mine = walls.remove(id);
        if (mine != null) mine.values().forEach(BlockDisplay::remove);
        teleporting.remove(id);
        // Quien se desconecta ya estando fuera (sin gracia) no la gana al volver
        if (active && !grace.containsKey(id) && !isInside(p.getLocation())) quitOutside.add(id);
        else quitOutside.remove(id);
        save();
    }

    /** Durante la gracia no se recibe ni se hace dano. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && grace.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        Object a = e.getDamager();
        if (a instanceof Projectile pr) a = pr.getShooter();
        if (a instanceof Player p && grace.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ persistencia

    private File file() {
        return new File(plugin.getDataFolder(), "barrier.yml");
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("active", active);
        y.set("running", running);
        y.set("x", centerX);
        y.set("z", centerZ);
        y.set("half", half);
        y.set("target", targetHalf);
        y.set("speed", speed);
        y.set("quit-outside", quitOutside.stream().map(UUID::toString).toList());
        List<String> g = new ArrayList<>();
        grace.forEach((k, v) -> g.add(k + ":" + v));
        y.set("grace", g);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar barrier.yml: " + ex.getMessage());
        }
    }

    public void load() {
        File f = file();
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        active = y.getBoolean("active") && plugin.getGame().getState() != GameManager.State.LOBBY;
        if (!active) return;
        running = y.getBoolean("running");
        centerX = y.getDouble("x");
        centerZ = y.getDouble("z");
        half = y.getDouble("half");
        targetHalf = y.getDouble("target");
        speed = y.getDouble("speed");
        for (String s : y.getStringList("quit-outside")) {
            try { quitOutside.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) { }
        }
        for (String s : y.getStringList("grace")) {
            try {
                String[] a = s.split(":");
                grace.put(UUID.fromString(a[0]), Integer.parseInt(a[1]));
            } catch (RuntimeException ignored) { }
        }
    }
}
