package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Busca posiciones aleatorias en un anillo alrededor de un centro, respetando una distancia
 * minima entre ellas. Carga los chunks de forma asincrona y SIEMPRE termina: si no encuentra
 * un punto seguro tras varios intentos, usa uno de reserva cerca del centro (y avisa en consola).
 */
public class SpawnFinder {

    private static final Set<Material> DANGEROUS = EnumSet.of(
            Material.LAVA, Material.WATER, Material.CACTUS, Material.MAGMA_BLOCK,
            Material.FIRE, Material.SOUL_FIRE, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW, Material.POINTED_DRIPSTONE,
            Material.WITHER_ROSE, Material.COBWEB, Material.BUBBLE_COLUMN
    );

    /** Intentos maximos por posicion (cada uno puede generar un chunk nuevo). */
    private static final int MAX_TRIES_PER_SPOT = 60;

    private final UHCPlugin plugin;
    private final Random random = new Random();

    public SpawnFinder(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    public void find(World world, int count, Settings s, Consumer<List<Location>> done) {
        Location center = world.getSpawnLocation();
        double maxR = Math.min(s.spawnMaxRadius, s.borderSize / 2.0 - 50);
        double minR = Math.min(s.spawnMinRadius, Math.max(0, maxR - 200));
        if (maxR < minR + 10) {
            maxR = minR + 10;
            plugin.getLogger().warning("El borde es demasiado pequeno para el anillo de spawn configurado.");
        }
        new Search(world, center, minR, maxR, s.minPlayerDistance, count, done).next();
    }

    /** Variante con centro y radios explicitos (se usa para el final). */
    public void find(World world, Location center, double minR, double maxR, int minDist,
                     int count, Consumer<List<Location>> done) {
        new Search(world, center, minR, maxR, minDist, count, done).next();
    }

    private final class Search {
        private final World world;
        private final Location center;
        private final double minR;
        private final double maxR;
        private final int minDist;
        private final int count;
        private final Consumer<List<Location>> done;
        private final List<Location> result = new ArrayList<>();
        private int tries = 0;
        private boolean finished = false;

        Search(World world, Location center, double minR, double maxR, int minDist,
               int count, Consumer<List<Location>> done) {
            this.world = world;
            this.center = center;
            this.minR = minR;
            this.maxR = maxR;
            this.minDist = minDist;
            this.count = count;
            this.done = done;
        }

        void next() {
            if (finished) return;
            if (result.size() >= count) {
                finish();
                return;
            }
            if (tries >= MAX_TRIES_PER_SPOT) {
                plugin.getLogger().warning("No se encontro un punto seguro tras " + MAX_TRIES_PER_SPOT
                        + " intentos; se usa uno de reserva cerca del centro.");
                result.add(fallback());
                tries = 0;
                next();
                return;
            }

            int x = 0, z = 0;
            for (int i = 0; i < 100; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double r = Math.sqrt(random.nextDouble() * (maxR * maxR - minR * minR) + minR * minR);
                x = (int) Math.round(center.getX() + Math.cos(angle) * r);
                z = (int) Math.round(center.getZ() + Math.sin(angle) * r);
                if (inBorder(x, z) && farEnough(x, z)) break;
            }

            final int fx = x, fz = z;
            world.getChunkAtAsync(fx >> 4, fz >> 4, true).whenComplete((chunk, error) -> runMain(() -> {
                if (finished) return;
                try {
                    Location loc = error == null ? evaluate(fx, fz) : null;
                    if (loc != null) {
                        result.add(loc);
                        tries = 0;
                    } else {
                        tries++;
                    }
                    next();
                } catch (Throwable t) {
                    plugin.getLogger().warning("Error buscando posiciones de spawn: " + t);
                    while (result.size() < count) result.add(fallback());
                    finish();
                }
            }));
        }

        private void finish() {
            if (finished) return;
            finished = true;
            try {
                done.accept(result);
            } catch (Throwable t) {
                plugin.getLogger().warning("Error al usar las posiciones de spawn: " + t);
            }
        }

        private boolean inBorder(int x, int z) {
            return world.getWorldBorder().isInside(new Location(world, x, 64, z));
        }

        private boolean farEnough(int x, int z) {
            for (Location l : result) {
                if (Math.hypot(l.getX() - x, l.getZ() - z) < minDist) return false;
            }
            return true;
        }

        private Location evaluate(int x, int z) {
            if (!inBorder(x, z)) return null;
            int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (y <= world.getMinHeight() || y + 3 >= world.getMaxHeight()) return null;

            Block ground = world.getBlockAt(x, y, z);
            Material type = ground.getType();
            if (!type.isSolid() || ground.isLiquid() || DANGEROUS.contains(type)) return null;
            if (Tag.LEAVES.isTagged(type) || Tag.LOGS.isTagged(type)) return null;

            Block feet = ground.getRelative(BlockFace.UP);
            Block head = feet.getRelative(BlockFace.UP);
            if (!isFree(feet) || !isFree(head)) return null;

            return new Location(world, x + 0.5, y + 1.0, z + 0.5);
        }

        private boolean isFree(Block b) {
            return b.isPassable() && !b.isLiquid() && !DANGEROUS.contains(b.getType());
        }

        /** Ultimo recurso: un punto cercano al centro (puede no ser ideal). */
        private Location fallback() {
            int x = center.getBlockX() + random.nextInt(41) - 20;
            int z = center.getBlockZ() + random.nextInt(41) - 20;
            int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            return new Location(world, x + 0.5, y + 1.0, z + 0.5);
        }
    }

    private void runMain(Runnable r) {
        if (Bukkit.isPrimaryThread()) r.run();
        else Bukkit.getScheduler().runTask(plugin, r);
    }
}
