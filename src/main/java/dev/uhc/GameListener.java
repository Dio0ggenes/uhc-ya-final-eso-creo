package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.UUID;

public class GameListener implements Listener {

    private final UHCPlugin plugin;

    public GameListener(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    private GameManager g() {
        return plugin.getGame();
    }

    /** Sin regeneracion natural: se cancela la curacion por saciedad. */
    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        EntityRegainHealthEvent.RegainReason r = e.getRegainReason();
        if (r != EntityRegainHealthEvent.RegainReason.SATIATED && r != EntityRegainHealthEvent.RegainReason.EATING) return;
        if (g().getState() != GameManager.State.LOBBY) e.setCancelled(true);
    }

    /** Durante el arranque (teleportes) nadie recibe dano. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (g().getState() == GameManager.State.STARTING && g().isInGame(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (g().getState() != GameManager.State.RUNNING) return;
        if (!(e.getEntity() instanceof Player victim)) return;

        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;
        if (!g().isInGame(attacker.getUniqueId()) || !g().isInGame(victim.getUniqueId())) return;

        if (!g().isPvpEnabled()) {
            e.setCancelled(true);
        } else if (!plugin.getSettings().friendlyFire && g().sameTeam(attacker, victim)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        g().handleDeath(e.getPlayer(), e.getPlayer().getKiller());
    }

    /** Los muertos reaparecen donde murieron, en espectador. */
    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        GameManager.State st = g().getState();
        if (st != GameManager.State.RUNNING && st != GameManager.State.ENDED) return;
        if (!g().isInGame(id) || g().isAlive(id)) return;

        Player mate = plugin.getSpectators().aliveMate(p);
        Location loc = mate != null ? mate.getLocation().add(0, 2, 0) : g().getDeathLocation(id);
        if (loc != null) e.setRespawnLocation(loc);
        Bukkit.getScheduler().runTask(plugin, () -> plugin.getSpectators().apply(p));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        g().handleJoin(e.getPlayer());
        plugin.getDays().handleJoin(e.getPlayer());
        plugin.getFinalManager().handleJoin(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.getScoreboards().remove(e.getPlayer().getUniqueId());
    }
}
