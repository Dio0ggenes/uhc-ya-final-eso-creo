package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Alucinaciones: creepers falsos que solo ve la victima, no explotan y desaparecen si te acercas.
 * Se activan tras la rana dardo (o con /uhcmob alucinacion).
 */
public class Hallucinations {

    private static class State {
        long endTick;
        final List<Creeper> fakes = new ArrayList<>();
    }

    private final UHCPlugin plugin;
    private final Random rnd = new Random();
    private final Map<UUID, State> active = new HashMap<>();
    private long clock = 0;

    public Hallucinations(UHCPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void start(Player p, int ticks) {
        State s = active.computeIfAbsent(p.getUniqueId(), k -> new State());
        s.endTick = clock + ticks;
    }

    public boolean isActive(UUID id) {
        return active.containsKey(id);
    }

    /** Elimina todas las alucinaciones (al resetear la partida). */
    public void clearAll() {
        for (State s : active.values()) clear(s);
        active.clear();
    }

    private void clear(State s) {
        for (Creeper c : s.fakes) {
            if (c.isValid()) c.remove();
        }
        s.fakes.clear();
    }

    private void tick() {
        clock += 10;
        Iterator<Map.Entry<UUID, State>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, State> en = it.next();
            State s = en.getValue();
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || !p.isOnline() || p.isDead() || clock >= s.endTick) {
                clear(s);
                it.remove();
                continue;
            }

            // Retirar los que ya no valen: demasiado viejos o demasiado cerca (se desvanecen)
            Iterator<Creeper> fit = s.fakes.iterator();
            while (fit.hasNext()) {
                Creeper c = fit.next();
                if (!c.isValid()) {
                    fit.remove();
                    continue;
                }
                boolean near = c.getWorld().equals(p.getWorld())
                        && c.getLocation().distanceSquared(p.getLocation()) < 9.0;
                if (near || c.getTicksLived() > 200) {
                    if (near) p.spawnParticle(Particle.CLOUD, c.getLocation().add(0, 0.8, 0), 12, 0.3, 0.5, 0.3, 0.02);
                    c.remove();
                    fit.remove();
                }
            }

            // Aparecer nuevos
            if (s.fakes.size() < 3 && rnd.nextDouble() < 0.4) spawnFake(p, s);
        }
    }

    private void spawnFake(Player p, State s) {
        World w = p.getWorld();
        double ang = rnd.nextDouble() * Math.PI * 2;
        double dist = 6 + rnd.nextDouble() * 7;
        int x = p.getLocation().getBlockX() + (int) (Math.cos(ang) * dist);
        int z = p.getLocation().getBlockZ() + (int) (Math.sin(ang) * dist);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
        int y = w.getHighestBlockYAt(x, z) + 1;
        if (Math.abs(y - p.getLocation().getBlockY()) > 6) return;
        Location loc = new Location(w, x + 0.5, y, z + 0.5);
        Creeper c = w.spawn(loc, Creeper.class, cr -> {
            plugin.getMobs().tag(cr, CustomMobs.HALLUCINATION);
            cr.setAI(false);
            cr.setSilent(true);
            cr.setInvulnerable(true);
            cr.setCollidable(false);
            cr.setPowered(false);
            cr.setRemoveWhenFarAway(true);
        });
        // Solo la victima lo ve
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.getUniqueId().equals(p.getUniqueId())) o.hideEntity(plugin, c);
        }
        s.fakes.add(c);
    }
}
