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
        boolean running = plugin.getGame().getState() == GameManager.State.RUNNING;
        World w = Bukkit.getWorld(plugin.getSettings().worldName);
        if (w == null) return;

        // Creacion ocasional cerca de un jugador (solo con la partida en marcha)
        if (running && clock - lastCreate >= (long) cfg("check-interval-ticks", 600)) {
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
            p.world.spawnParticle(Particle.PORTAL, c.clone().add(0, 2, 0), 12, 0.6, 1.0, 0.6, 0.1);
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

    /** Crea un portal a 10-18 bloques del jugador y exactamente a su altura. Devuelve su ubicacion o null si no pudo. */
    public Location spawnNear(Player target) {
        World w = target.getWorld();
        int py = target.getLocation().getBlockY();
        double min = cfg("min-distance", 10);
        double max = cfg("max-distance", 18);
        for (int attempt = 0; attempt < 16; attempt++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double dist = min + rnd.nextDouble() * (max - min);
            int x = target.getLocation().getBlockX() + (int) (Math.cos(ang) * dist);
            int z = target.getLocation().getBlockZ() + (int) (Math.sin(ang) * dist);
            if (py < w.getMinHeight() + 3 || py + 6 >= w.getMaxHeight()) return null;
            Portal p = new Portal(w, x, py, z, rnd.nextBoolean());
            try {
                build(p);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("No se pudo construir el portal: " + ex);
                restore(p);
                portals.remove(p);
                continue;
            }
            target.sendMessage(UHCPlugin.msg("Se ha abierto un portal del Nether cerca...", NamedTextColor.DARK_RED));
            return p.center();
        }
        return null;
    }

    private void save(Portal p, Block b) {
        p.blocks.add(b);
        p.saved.add(b.getBlockData());
    }

    private void build(Portal p) {
        BlockData air = Material.AIR.createBlockData();
        BlockData floor = Material.BLACKSTONE.createBlockData();

        // Zona despejada delante y detras del marco (para que salgan los mobs) y suelo si no lo hay
        for (int i = -1; i <= 4; i++) {
            for (int k = -2; k <= 2; k++) {
                if (k == 0) continue;
                Block below = cell(p, i, -1, k);
                Material bm = below.getType();
                if (!bm.isSolid()) {
                    save(p, below);
                    below.setBlockData(floor, false);
                }
                for (int j = 0; j <= 3; j++) {
                    Block b = cell(p, i, j, k);
                    if (!b.getType().isAir()) {
                        save(p, b);
                        b.setBlockData(air, false);
                    }
                }
            }
        }
        // Suelo bajo el propio marco
        for (int i = 0; i < 4; i++) {
            Block below = cell(p, i, -1, 0);
            if (!below.getType().isSolid()) {
                save(p, below);
                below.setBlockData(floor, false);
            }
        }
        // Guardar lo que habia en el marco y colocarlo
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) save(p, cell(p, i, j, 0));
        }
        placeStructure(p);
        p.expire = clock + (long) cfg("lifetime-ticks", 2400);
        p.nextSpawn = clock + 40;
        portals.add(p);
        p.world.playSound(p.center(), Sound.BLOCK_PORTAL_TRIGGER, 1.0f, 1.0f);
        // Comprobaciones posteriores: si algo borra el portal, se vuelve a colocar
        Bukkit.getScheduler().runTaskLater(plugin, () -> verify(p), 2L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> verify(p), 40L);
    }

    /** Marco de obsidiana primero y despues el interior del portal. */
    private void placeStructure(Portal p) {
        BlockData portalData = Material.NETHER_PORTAL.createBlockData();
        if (portalData instanceof Orientable o) o.setAxis(p.alongX ? Axis.X : Axis.Z);
        BlockData frame = Material.OBSIDIAN.createBlockData();
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) {
                boolean edge = i == 0 || i == 3 || j == 0 || j == 4;
                if (edge) cell(p, i, j, 0).setBlockData(frame, false);
            }
        }
        for (int i = 1; i <= 2; i++) {
            for (int j = 1; j <= 3; j++) cell(p, i, j, 0).setBlockData(portalData, false);
        }
    }

    private void verify(Portal p) {
        if (!portals.contains(p)) return;
        if (cell(p, 1, 1, 0).getType() != Material.NETHER_PORTAL || cell(p, 0, 0, 0).getType() != Material.OBSIDIAN) {
            placeStructure(p);
        }
    }

    /** Bloque del portal: i a lo largo del marco, j en altura, k perpendicular al marco. */
    private Block cell(Portal p, int i, int j, int k) {
        return p.alongX ? p.world.getBlockAt(p.x + i, p.y + j, p.z + k) : p.world.getBlockAt(p.x + k, p.y + j, p.z + i);
    }

    private void restore(Portal p) {
        for (int i = p.blocks.size() - 1; i >= 0; i--) {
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
