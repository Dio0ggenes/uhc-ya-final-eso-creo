package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class GameManager {

    public enum State { LOBBY, STARTING, RUNNING, ENDED }

    private final UHCPlugin plugin;
    private final SpawnFinder spawnFinder;

    private State state = State.LOBBY;
    private long startMillis;
    private boolean pvpEnabled = true;
    /** Identifica el arranque en curso; si cambia, los callbacks antiguos se ignoran. */
    private int startSeq = 0;

    private final List<GameTeam> teams = new ArrayList<>();
    private final Map<UUID, GameTeam> teamOf = new HashMap<>();
    private final Set<UUID> alive = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    /** Jugadores que tienen cosas de la partida aplicadas y necesitan reset (aunque esten offline). */
    private final Set<UUID> dirty = new HashSet<>();
    /** Jugadores desconectados durante un /uhcrestart: se les vacia el inventario al conectar. */
    private final Set<UUID> wipeOnJoin = new HashSet<>();
    private final Map<UUID, Location> deathLocations = new HashMap<>();
    private final Map<UUID, Location> pendingSpawns = new HashMap<>();

    public GameManager(UHCPlugin plugin) {
        this.plugin = plugin;
        this.spawnFinder = new SpawnFinder(plugin);
    }

    // ------------------------------------------------------------------ consultas

    public State getState() { return state; }
    public boolean isActive() { return state == State.STARTING || state == State.RUNNING; }
    public boolean isInGame(UUID id) { return teamOf.containsKey(id); }
    public boolean isAlive(UUID id) { return alive.contains(id); }
    public boolean isPvpEnabled() { return pvpEnabled; }
    public void setPvpEnabled(boolean v) { this.pvpEnabled = v; }
    public long getStartMillis() { return startMillis; }
    public List<GameTeam> getTeams() { return teams; }
    public void shiftStart(long millis) { startMillis += millis; }
    public GameTeam getTeamOf(UUID id) { return teamOf.get(id); }
    public int getKills(UUID id) { return kills.getOrDefault(id, 0); }
    public String getName(UUID id) { return names.getOrDefault(id, "?"); }
    public int getAliveCount() { return alive.size(); }
    public Location getDeathLocation(UUID id) { return deathLocations.get(id); }

    public boolean sameTeam(Player a, Player b) {
        GameTeam ta = teamOf.get(a.getUniqueId());
        return ta != null && ta == teamOf.get(b.getUniqueId());
    }

    // ------------------------------------------------------------------ inicio

    public void start(CommandSender sender) {
        if (state != State.LOBBY) {
            sender.sendMessage(UHCPlugin.msg("Ya hay una partida en curso. Usa /uhcstop para resetear.", NamedTextColor.RED));
            return;
        }
        Settings s = plugin.getSettings();
        World world = Bukkit.getWorld(s.worldName);
        if (world == null) {
            sender.sendMessage(UHCPlugin.msg("No existe el mundo '" + s.worldName + "' (config.yml).", NamedTextColor.RED));
            return;
        }

        List<Player> players = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.hasPermission("uhc.bypass")) players.add(p);
        }
        if (players.size() < s.minPlayers) {
            sender.sendMessage(UHCPlugin.msg("Hacen falta al menos " + s.minPlayers + " jugadores (min-players en config.yml).", NamedTextColor.RED));
            return;
        }

        state = State.STARTING;
        setNaturalRegen(false);
        clearGameData();
        plugin.getGems().reset();
        buildTeams(players, s.teamSize);
        for (Player p : players) {
            UUID id = p.getUniqueId();
            dirty.add(id);
            alive.add(id);
            kills.put(id, 0);
            names.put(id, p.getName());
        }

        world.getWorldBorder().reset();
        plugin.getBarrier().set(world.getSpawnLocation(), s.borderSize);
        world.setDifficulty(Difficulty.HARD);

        Bukkit.broadcast(UHCPlugin.msg("Formando equipos y buscando posiciones de spawn...", NamedTextColor.YELLOW));
        int needed = s.spawnTogether ? teams.size() : players.size();
        final int seq = ++startSeq;
        spawnFinder.find(world, needed, s, locs -> beginTeleports(players, locs, seq));

        // Red de seguridad: si el arranque se atasca, se cancela en vez de quedarse en STARTING para siempre.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.STARTING && startSeq == seq) {
                plugin.getLogger().warning("El arranque tardo mas de 120 s; se cancela la partida.");
                Bukkit.broadcast(UHCPlugin.msg("La preparación tardó demasiado y se ha cancelado. Revisa la consola.", NamedTextColor.RED));
                stop(Bukkit.getConsoleSender());
            }
        }, 20L * 120);
    }

    private void buildTeams(List<Player> players, int teamSize) {
        List<Player> shuffled = new ArrayList<>(players);
        Collections.shuffle(shuffled);
        int numTeams = (int) Math.ceil(shuffled.size() / (double) teamSize);
        for (int i = 0; i < numTeams; i++) teams.add(new GameTeam(i));
        for (int i = 0; i < shuffled.size(); i++) {
            GameTeam t = teams.get(i % numTeams);
            UUID id = shuffled.get(i).getUniqueId();
            t.members().add(id);
            teamOf.put(id, t);
        }
    }

    private void beginTeleports(List<Player> players, List<Location> locs, int seq) {
        if (state != State.STARTING || seq != startSeq) return; // arranque cancelado
        Settings s = plugin.getSettings();
        List<CompletableFuture<Boolean>> futures = new ArrayList<>();
        int i = 0;
        for (Player p : players) {
            Location loc = s.spawnTogether
                    ? locs.get(teamOf.get(p.getUniqueId()).index())
                    : locs.get(i++);
            if (!p.isOnline()) {
                pendingSpawns.put(p.getUniqueId(), loc);
                continue;
            }
            futures.add(preparePlayer(p, loc));
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .whenComplete((r, t) -> Bukkit.getScheduler().runTask(plugin, () -> finishStart(seq)));
    }

    private CompletableFuture<Boolean> preparePlayer(Player p, Location loc) {
        Settings s = plugin.getSettings();
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        for (var effect : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(effect.getType());
        setMaxHealth(p, s.maxHealth);
        p.setHealth(s.maxHealth);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setExp(0f);
        p.setLevel(0);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        giveKit(p);
        setLocatorBarHidden(p, true);
        return p.teleportAsync(loc);
    }

    private void giveKit(Player p) {
        for (String entry : plugin.getSettings().kit) {
            String[] parts = entry.split(":");
            Material m = Material.matchMaterial(parts[0].trim());
            if (m == null) {
                plugin.getLogger().warning("Material del kit no valido: " + entry);
                continue;
            }
            int amount = 1;
            if (parts.length > 1) {
                try { amount = Integer.parseInt(parts[1].trim()); } catch (NumberFormatException ignored) { }
            }
            p.getInventory().addItem(new ItemStack(m, amount));
        }
    }

    private void finishStart(int seq) {
        if (state != State.STARTING || seq != startSeq) return;
        state = State.RUNNING;
        startMillis = System.currentTimeMillis();
        pvpEnabled = true;
        plugin.getDays().onGameStart();

        for (GameTeam team : teams) {
            for (UUID id : team.members()) {
                Player p = Bukkit.getPlayer(id);
                if (p == null) continue;
                List<String> mates = new ArrayList<>();
                for (UUID other : team.members()) {
                    if (!other.equals(id)) mates.add(getName(other));
                }
                Component sub = mates.isEmpty()
                        ? Component.text("Vas solo", NamedTextColor.GRAY)
                        : Component.text(mates.size() == 1 ? "Tu compañero: " : "Tus compañeros: ", NamedTextColor.GRAY)
                        .append(Component.text(String.join(", ", mates), team.color(), TextDecoration.BOLD));
                p.showTitle(Title.title(
                        Component.text("¡Empieza el UHC!", NamedTextColor.GOLD, TextDecoration.BOLD),
                        sub,
                        Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(6), Duration.ofSeconds(1))));
                p.sendMessage(UHCPlugin.msg(team.name() + ": " + String.join(", ", mates.isEmpty() ? List.of("(solo)") : mates), team.color()));
            }
        }
        saveState();
    }

    // ------------------------------------------------------------------ muerte y fin

    public void handleDeath(Player victim, Player killer) {
        if (state != State.RUNNING) return;
        UUID id = victim.getUniqueId();
        if (!alive.remove(id)) return;

        Location loc = victim.getLocation();
        deathLocations.put(id, loc.clone());
        if (killer != null && !killer.equals(victim) && teamOf.containsKey(killer.getUniqueId())) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
        }

        Bukkit.broadcast(Component.text("☠ ", NamedTextColor.DARK_RED)
                .append(Component.text(victim.getName(), NamedTextColor.RED))
                .append(Component.text(" ha muerto en (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")", NamedTextColor.GRAY)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1f);
            p.showTitle(Title.title(
                    Component.text("☠ " + victim.getName(), NamedTextColor.DARK_RED, TextDecoration.BOLD),
                    Component.text("ha caído", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(800))));
        }
        checkWin();
        saveState();
    }

    private void checkWin() {
        if (teams.size() < 2) return;
        Set<GameTeam> aliveTeams = new HashSet<>();
        for (UUID id : alive) {
            GameTeam t = teamOf.get(id);
            if (t != null) aliveTeams.add(t);
        }
        if (aliveTeams.size() > 1) return;

        state = State.ENDED;
        Component text;
        if (aliveTeams.isEmpty()) {
            text = Component.text("Nadie ha sobrevivido", NamedTextColor.GRAY);
        } else {
            GameTeam w = aliveTeams.iterator().next();
            List<String> n = new ArrayList<>();
            for (UUID id : w.members()) n.add(getName(id));
            text = Component.text(w.name() + ": " + String.join(", ", n), w.color(), TextDecoration.BOLD);
        }
        Title title = Title.title(Component.text("¡Fin de la partida!", NamedTextColor.GOLD, TextDecoration.BOLD), text);
        for (Player p : Bukkit.getOnlinePlayers()) p.showTitle(title);
        Bukkit.broadcast(UHCPlugin.msg("La partida ha terminado. Usa /uhcstop para dejar el servidor listo para otra.", NamedTextColor.YELLOW));
    }

    // ------------------------------------------------------------------ revivir

    /** Revive a un jugador caido de la partida en la posicion indicada. */
    public boolean revive(UUID target, Location at) {
        if (state != State.RUNNING || !teamOf.containsKey(target) || alive.contains(target)) return false;
        Player p = Bukkit.getPlayer(target);
        if (p == null) return false;

        alive.add(target);
        plugin.getSpectators().remove(p);
        p.setGameMode(GameMode.SURVIVAL);
        setMaxHealth(p, plugin.getSettings().maxHealth);
        p.setHealth(plugin.getSettings().maxHealth / 2.0);
        p.setFoodLevel(20);
        p.setSaturation(10f);
        p.setFallDistance(0f);
        p.teleportAsync(at);
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.RESISTANCE, 20 * 5, 4));

        Component sub = Component.text(p.getName() + " vuelve a la partida", NamedTextColor.GRAY);
        for (Player o : Bukkit.getOnlinePlayers()) {
            o.playSound(o.getLocation(), Sound.ITEM_TOTEM_USE, 0.8f, 1f);
            o.showTitle(Title.title(
                    Component.text("¡REVIVIDO!", NamedTextColor.GREEN, TextDecoration.BOLD), sub,
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(800))));
        }
        Bukkit.broadcast(UHCPlugin.msg(p.getName() + " ha sido revivido.", NamedTextColor.GREEN));
        saveState();
        return true;
    }

    // ------------------------------------------------------------------ reset (servidor reutilizable)

    public void stop(CommandSender sender) {
        startSeq++;
        plugin.getFinalManager().reset();
        plugin.getBarrier().reset();
        plugin.getGems().reset();
        plugin.getDays().reset();
        plugin.getMobs().removeAll();
        plugin.getMobModels().removeAll();
        plugin.getPortals().removeAll();
        plugin.getHallucinations().clearAll();
        World world = Bukkit.getWorld(plugin.getSettings().worldName);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (dirty.remove(p.getUniqueId())) resetPlayer(p, true);
        }
        if (world != null) world.getWorldBorder().reset();
        setNaturalRegen(true);
        state = State.LOBBY;
        clearGameData();
        saveState();
        Bukkit.broadcast(UHCPlugin.msg("Partida reseteada. El servidor está listo para otra.", NamedTextColor.GREEN));
    }

    /** Reinicio completo para pruebas: como /uhcstop, pero ademas vacia inventario, cofre de ender y XP de los participantes. */
    public void restart(CommandSender sender) {
        startSeq++;
        plugin.getFinalManager().reset();
        plugin.getBarrier().reset();
        plugin.getGems().reset();
        plugin.getDays().reset();
        plugin.getMobs().removeAll();
        plugin.getMobModels().removeAll();
        plugin.getPortals().removeAll();
        plugin.getHallucinations().clearAll();
        World world = Bukkit.getWorld(plugin.getSettings().worldName);
        Set<UUID> participants = new HashSet<>(dirty);
        participants.addAll(teamOf.keySet());
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                resetPlayer(p, true);
                wipePlayer(p);
            } else {
                wipeOnJoin.add(id);
            }
        }
        dirty.clear();
        dirty.addAll(wipeOnJoin);
        if (world != null) world.getWorldBorder().reset();
        setNaturalRegen(true);
        state = State.LOBBY;
        clearGameData();
        saveState();
        Bukkit.broadcast(UHCPlugin.msg("Partida reiniciada por completo. Usa /ajustes y /start para empezar otra.", NamedTextColor.GREEN));
    }

    private void wipePlayer(Player p) {
        p.getInventory().clear();
        p.getEnderChest().clear();
        p.setLevel(0);
        p.setExp(0f);
    }

    /** Activa o desactiva la regeneracion natural. Un fallo aqui nunca debe cortar /start ni los reinicios. */
    private void setNaturalRegen(boolean on) {
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "gamerule natural_health_regeneration " + on);
        } catch (RuntimeException e) {
            plugin.getLogger().warning("No se pudo cambiar la regeneracion natural: " + e.getMessage());
        }
    }

    private void resetPlayer(Player p, boolean teleportToSpawn) {
        plugin.getSpectators().remove(p);
        setMaxHealth(p, -1);
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setSaturation(5f);
        p.setGameMode(GameMode.SURVIVAL);
        for (var effect : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(effect.getType());
        setLocatorBarHidden(p, false);
        p.clearTitle();
        if (teleportToSpawn) {
            World w = Bukkit.getWorld(plugin.getSettings().worldName);
            if (w == null) w = Bukkit.getWorlds().get(0);
            p.teleportAsync(w.getSpawnLocation());
        }
    }

    private void clearGameData() {
        teams.clear();
        teamOf.clear();
        alive.clear();
        kills.clear();
        names.clear();
        deathLocations.clear();
        pendingSpawns.clear();
    }

    // ------------------------------------------------------------------ conexion

    public void handleJoin(Player p) {
        UUID id = p.getUniqueId();
        switch (state) {
            case LOBBY -> {
                if (dirty.remove(id)) resetPlayer(p, true);
                if (wipeOnJoin.remove(id)) wipePlayer(p);
            }
            case RUNNING, ENDED -> {
                if (teamOf.containsKey(id)) {
                    names.put(id, p.getName());
                    Location pending = pendingSpawns.remove(id);
                    if (pending != null) {
                        preparePlayer(p, pending);
                        saveState();
                    } else if (!alive.contains(id)) {
                        plugin.getSpectators().apply(p);
                    }
                } else if (!p.hasPermission("uhc.bypass")) {
                    plugin.getSpectators().apply(p);
                    dirty.add(id);
                }
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ equipo

    public void sendToTeam(Player sender, Component body) {
        GameTeam t = teamOf.get(sender.getUniqueId());
        if (t == null) return;
        Component line = Component.text("[Equipo] ", t.color())
                .append(Component.text(sender.getName() + ": ", NamedTextColor.WHITE))
                .append(body);
        for (UUID id : t.members()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(line);
        }
    }

    // ------------------------------------------------------------------ atributos

    /** hp &lt; 0 restaura el valor por defecto (20). */
    private void setMaxHealth(Player p, double hp) {
        AttributeInstance inst = p.getAttribute(Attribute.MAX_HEALTH);
        if (inst == null) return;
        inst.setBaseValue(hp < 0 ? inst.getDefaultValue() : hp);
    }

    /**
     * Oculta a los jugadores en la barra de localizacion vanilla (rango de emision 0).
     * Se usa el registro por clave para no romper si el atributo no existe en la version.
     */
    void setLocatorBarHidden(Player p, boolean hidden) {
        Attribute attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("waypoint_transmit_range"));
        if (attr == null) return;
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        inst.setBaseValue(hidden ? 0.0 : inst.getDefaultValue());
    }

    // ------------------------------------------------------------------ persistencia

    private File stateFile() {
        return new File(plugin.getDataFolder(), "state.yml");
    }

    public void saveState() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("state", state.name());
        y.set("start", startMillis);
        y.set("pvp", pvpEnabled);
        for (GameTeam t : teams) {
            List<String> m = new ArrayList<>();
            for (UUID id : t.members()) m.add(id.toString());
            y.set("teams." + t.index() + ".members", m);
        }
        y.set("alive", alive.stream().map(UUID::toString).toList());
        y.set("dirty", dirty.stream().map(UUID::toString).toList());
        for (var e : kills.entrySet()) y.set("kills." + e.getKey(), e.getValue());
        for (var e : names.entrySet()) y.set("names." + e.getKey(), e.getValue());
        for (var e : pendingSpawns.entrySet()) {
            Location l = e.getValue();
            if (l.getWorld() == null) continue;
            String k = "pending." + e.getKey();
            y.set(k + ".world", l.getWorld().getName());
            y.set(k + ".x", l.getX());
            y.set(k + ".y", l.getY());
            y.set(k + ".z", l.getZ());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(stateFile());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar state.yml: " + ex.getMessage());
        }
    }

    public void loadState() {
        File f = stateFile();
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        try {
            state = State.valueOf(y.getString("state", "LOBBY"));
        } catch (IllegalArgumentException e) {
            state = State.LOBBY;
        }
        startMillis = y.getLong("start");
        pvpEnabled = y.getBoolean("pvp", true);

        for (String s : y.getStringList("dirty")) {
            try { dirty.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) { }
        }

        ConfigurationSection ts = y.getConfigurationSection("teams");
        if (ts != null) {
            for (String k : ts.getKeys(false)) {
                GameTeam t = new GameTeam(Integer.parseInt(k));
                for (String m : ts.getStringList(k + ".members")) {
                    try {
                        UUID id = UUID.fromString(m);
                        t.members().add(id);
                        teamOf.put(id, t);
                    } catch (IllegalArgumentException ignored) { }
                }
                teams.add(t);
            }
            teams.sort(Comparator.comparingInt(GameTeam::index));
        }
        for (String s : y.getStringList("alive")) {
            try { alive.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) { }
        }
        ConfigurationSection ks = y.getConfigurationSection("kills");
        if (ks != null) for (String k : ks.getKeys(false)) {
            try { kills.put(UUID.fromString(k), ks.getInt(k)); } catch (IllegalArgumentException ignored) { }
        }
        ConfigurationSection ns = y.getConfigurationSection("names");
        if (ns != null) for (String k : ns.getKeys(false)) {
            try { names.put(UUID.fromString(k), ns.getString(k, "?")); } catch (IllegalArgumentException ignored) { }
        }

        ConfigurationSection ps = y.getConfigurationSection("pending");
        if (ps != null) for (String k : ps.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                World w = Bukkit.getWorld(ps.getString(k + ".world", ""));
                if (w == null) continue;
                pendingSpawns.put(id, new Location(w, ps.getDouble(k + ".x"), ps.getDouble(k + ".y"), ps.getDouble(k + ".z")));
            } catch (IllegalArgumentException ignored) { }
        }

        // Una partida interrumpida mientras arrancaba no es recuperable
        if (state == State.STARTING || state == State.LOBBY) {
            state = State.LOBBY;
            clearGameData();
        }
    }
}
