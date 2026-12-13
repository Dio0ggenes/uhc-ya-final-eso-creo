package dev.uhc;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Portales del Nether del ultimo dia: aparecen cerca de los jugadores, no se pueden usar
 * y de ellos salen mobs (esqueletos, piglins, esqueleto wither fusionado y jinetes del Nether).
 */
public class NetherPortals implements Listener {

    private static class Portal {
        final World world;
        final int x, y, z;
        final boolean alongX;
        final List<Block> blocks = new ArrayList<>();
        final List<BlockData> saved = new ArrayList<>();
        long expire;
        long nextSpawn;
        int spawned;

        Portal(World world, int x, int y, int z, boolean alongX) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.alongX = alongX;
        }

        Location center() {
            return alongX ? new Location(world, x + 2.0, y, z + 0.5) : new Location(world, x + 0.5, y, z + 2.0);
        }
    }

    private final UHCPlugin plugin;
    private final Random rnd = new Random();
    private final List<Portal> portals = new ArrayList<>();
    private long clock = 0;
    private long lastCreate = 0;

    public NetherPortals(UHCPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    private double cfg(String name, double def) {
        return plugin.getConfig().getDouble("portals." + name, def);
    }

    // ------------------------------------------------------------------ ciclo

    private void tick() {
        clock += 20;
        if (plugin.getGame().getState() != GameManager.State.RUNNING) {
            if (!portals.isEmpty()) removeAll();
            return;
        }
        World w = Bukkit.getWorld(plugin.getSettings().worldName);
        if (w == null) return;

        // Creacion ocasional cerca de un jugador
        if (clock - lastCreate >= (long) cfg("check-interval-ticks", 600)) {
            lastCreate = clock;
            if (plugin.getDays().getDay() >= (int) cfg("min-day", 5)
                    && portals.size() < (int) cfg("max-portals", 2)
                    && rnd.nextDouble() < cfg("chance", 0.4)) {
                List<Player> ps = alive(w);
                if (!ps.isEmpty()) spawnNear(ps.get(rnd.nextInt(ps.size())));
            }
        }

        // Vida de cada portal y salida de mobs
        Iterator<Portal> it = portals.iterator();
        while (it.hasNext()) {
            Portal p = it.next();
            Location c = p.center();
            w.spawnParticle(Particle.PORTAL, c.clone().add(0, 2, 0), 12, 0.6, 1.0, 0.6, 0.1);
            if (clock >= p.expire) {
                restore(p);
                it.remove();
                continue;
            }
            if (clock >= p.nextSpawn && p.spawned < (int) cfg("max-mobs", 6) && playerNear(p, 48)) {
                emerge(p);
                p.spawned++;
                p.nextSpawn = clock + (long) cfg("spawn-interval-ticks", 160);
            }
        }
    }

    private List<Player> alive(World w) {
        List<Player> out = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SURVIVAL && !p.isDead()) out.add(p);
        }
        return out;
    }

    private boolean playerNear(Portal p, double r) {
        Location c = p.center();
        for (Player pl : p.world.getPlayers()) {
            if (pl.getGameMode() == GameMode.SURVIVAL && pl.getLocation().distanceSquared(c) <= r * r) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ crear / quitar

    /** Crea un portal a 18-32 bloques del jugador. Devuelve false si no encontro sitio. */
    public boolean spawnNear(Player target) {
        World w = target.getWorld();
        for (int attempt = 0; attempt < 16; attempt++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double dist = 18 + rnd.nextDouble() * 14;
            int x = target.getLocation().getBlockX() + (int) (Math.cos(ang) * dist);
            int z = target.getLocation().getBlockZ() + (int) (Math.sin(ang) * dist);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            int gy = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block ground = w.getBlockAt(x, gy, z);
            Material gm = ground.getType();
            if (!gm.isSolid() || ground.isLiquid() || Tag.LOGS.isTagged(gm) || Tag.LEAVES.isTagged(gm)) continue;
            build(new Portal(w, x, gy + 1, z, rnd.nextBoolean()));
            target.sendMessage(UHCPlugin.msg("Se ha abierto un portal del Nether cerca...", NamedTextColor.DARK_RED));
            return true;
        }
        return false;
    }

    private void build(Portal p) {
        BlockData portalData = Material.NETHER_PORTAL.createBlockData();
        if (portalData instanceof Orientable o) o.setAxis(p.alongX ? Axis.X : Axis.Z);
        BlockData frame = Material.OBSIDIAN.createBlockData();

        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) {
                Block b = p.alongX ? p.world.getBlockAt(p.x + i, p.y + j, p.z) : p.world.getBlockAt(p.x, p.y + j, p.z + i);
                p.blocks.add(b);
                p.saved.add(b.getBlockData());
                boolean edge = i == 0 || i == 3 || j == 0 || j == 4;
                b.setBlockData(edge ? frame : portalData, false);
            }
        }
        p.expire = clock + (long) cfg("lifetime-ticks", 2400);
        p.nextSpawn = clock + 40;
        portals.add(p);
        p.world.playSound(p.center(), Sound.BLOCK_PORTAL_TRIGGER, 1.0f, 1.0f);
    }

    private void restore(Portal p) {
        for (int i = 0; i < p.blocks.size(); i++) {
            p.blocks.get(i).setBlockData(p.saved.get(i), false);
        }
        p.blocks.clear();
        p.saved.clear();
    }

    /** Quita todos los portales y restaura los bloques originales. */
    public void removeAll() {
        for (Portal p : portals) restore(p);
        portals.clear();
    }

    // ------------------------------------------------------------------ mobs que salen

    private void emerge(Portal p) {
        World w = p.world;
        Location c = p.center();
        double side = (rnd.nextBoolean() ? 1.5 : -1.5);
        Location out = p.alongX ? c.clone().add(0, 0, side) : c.clone().add(side, 0, 0);
        out.setY(p.y);

        int r = rnd.nextInt(100);
        CustomMobs mobs = plugin.getMobs();
        Entity spawned;
        if (r < 30) {
            spawned = w.spawn(out, Skeleton.class);
        } else if (r < 60) {
            spawned = w.spawn(out, Piglin.class, pg -> {
                pg.setImmuneToZombification(true);
                pg.getEquipment().setItemInMainHand(new ItemStack(Material.GOLDEN_SWORD));
                pg.getEquipment().setItemInMainHandDropChance(0f);
            });
        } else if (r < 80) {
            spawned = mobs.spawn(CustomMobs.WITHER_BLAZE, out.clone().add(0, 1.5, 0));
        } else {
            spawned = mobs.spawn(CustomMobs.NETHER_RIDER, out);
        }
        if (spawned != null && mobs.idOf(spawned) == null) mobs.tag(spawned, CustomMobs.PORTAL_MOB);
        w.spawnParticle(Particle.PORTAL, out.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.3);
    }

    // ------------------------------------------------------------------ no se pueden usar

    private boolean nearPortal(Location l) {
        for (Portal p : portals) {
            if (p.world.equals(l.getWorld()) && p.center().distanceSquared(l) <= 64) return true;
        }
        return false;
    }

    @EventHandler
    public void onPlayerPortal(PlayerPortalEvent e) {
        if (nearPortal(e.getFrom())) e.setCancelled(true);
    }

    @EventHandler
    public void onEntityPortal(EntityPortalEvent e) {
        if (nearPortal(e.getFrom())) e.setCancelled(true);
    }
}
