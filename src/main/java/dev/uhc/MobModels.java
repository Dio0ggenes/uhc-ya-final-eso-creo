package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Modelos propios para cada mob custom. Un resource pack vanilla solo puede cambiar la piel de TODOS los mobs de un tipo,
 * asi que el mob real se vuelve invisible (conserva IA, vida y hitbox) y un ItemDisplay con un modelo 3D del resource pack
 * lo sigue. Animaciones: ciclo de caminar de 8 frames, ataque, aleteo, respiracion al estar quieto y balanceo al volar.
 *
 * Frames de cada modelo: andantes 0 = quieto, 1..8 = caminar, 9 = ataque (si tiene); voladores 0..3 = aleteo.
 */
public class MobModels {

    private static class Model {
        final String base;
        final float scale;
        final boolean fly;
        final boolean attack;

        Model(String base, float scale, boolean fly, boolean attack) {
            this.base = base;
            this.scale = scale;
            this.fly = fly;
            this.attack = attack;
        }
    }

    /** Bloque que se muestra sobre la cabeza de un mob que conserva su aspecto vanilla. */
    private static class Hat {
        final Material block;
        final float scale, y, fwd;

        Hat(Material block, float scale, float y, float fwd) {
            this.block = block;
            this.scale = scale;
            this.y = y;
            this.fwd = fwd;
        }
    }

    private static class Track {
        final LivingEntity mob;
        final ItemDisplay display;
        final Model model;
        Hat hat;
        final int variant;
        double lx, lz;
        int frame = 0;
        int phase = 0;
        int attackUntil = -1;

        Track(LivingEntity mob, ItemDisplay display, Model model, int variant) {
            this.variant = variant;
            this.mob = mob;
            this.display = display;
            this.model = model;
            this.lx = mob.getLocation().getX();
            this.lz = mob.getLocation().getZ();
        }
    }

    public static final String DISPLAY_TAG = "model_display";

    private final UHCPlugin plugin;
    private final CustomMobs mobs;
    private final Map<UUID, Track> tracks = new HashMap<>();
    private final Map<String, ItemStack> stacks = new HashMap<>();
    private int tick = 0;

    public MobModels(UHCPlugin plugin, CustomMobs mobs) {
        this.plugin = plugin;
        this.mobs = mobs;
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 20L, 1L);
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("resource-pack.use-mob-models", true);
    }

    /** Giro (en grados) que se suma a la orientacion del mob. Si los modelos salen de espaldas, prueba 0 o 180. */
    private float yawOffset() {
        return (float) plugin.getConfig().getDouble("resource-pack.mob-yaw-offset", 180.0);
    }

    // ------------------------------------------------------------------ tabla de modelos

    private Model modelFor(LivingEntity e) {
        String id = mobs.idOf(e);
        if (id == null || !mobs.modelOn(id)) return null;
        switch (id) {
            case CustomMobs.TALL_ZOMBIE: return new Model("tall_zombie", 1.35f, false, true);
            case CustomMobs.JUNGLE_CREEPER: return new Model("jungle_creeper", 0.75f, false, false);
            case CustomMobs.MUMMY_SKELETON: return new Model("mummy_skeleton", 1.0f, false, true);
            case CustomMobs.FUNGAL_VINDICATOR: return new Model("fungal_vindicator", 1.0f, false, true);
            case CustomMobs.JUNGLE_PHANTOM: return new Model("jungle_phantom", 1.2f, true, false);
            case CustomMobs.MEGA_CREEPER: return new Model("mega_creeper", 1.6f, false, false);
            case CustomMobs.KAMIKAZE_PARROT: return new Model("kamikaze_parrot", 1.3f, true, false);
            case CustomMobs.WITHER_BLAZE: return new Model("wither_blaze", 1.0f, true, false);
            case CustomMobs.FUNGAL_JAGUAR: return new Model("fungal_jaguar", 1.4f, false, false);
            case CustomMobs.JUNGLE_CREAKING: return new Model("jungle_creaking", 1.35f, false, true);
            case CustomMobs.POISON_FROG: return new Model("poison_frog", 1.5f, false, false);
            case CustomMobs.NETHER_RIDER: {
                String role = mobs.roleOf(e);
                if ("hoglin".equals(role)) return new Model("rider_hoglin", 1.7f, false, false);
                if ("zoglin".equals(role)) return new Model("rider_zoglin", 1.7f, false, false);
                if ("piglin".equals(role)) return new Model("rider_piglin", 1.3f, false, true);
                if ("zpiglin".equals(role)) return new Model("rider_zpiglin", 1.3f, false, true);
                return null;
            }
            default: return null;
        }
    }

    /** Bloque de cabeza para los mobs sin modelo propio que no pueden llevar casco visible. */
    private Hat hatFor(LivingEntity e) {
        String id = mobs.idOf(e);
        if (id == null) return null;
        switch (id) {
            case CustomMobs.JUNGLE_PHANTOM: return new Hat(Material.MOSS_BLOCK, 0.4f, 0.55f, 0.35f);
            case CustomMobs.KAMIKAZE_PARROT: return new Hat(Material.TNT, 0.3f, 0.85f, 0f);
            case CustomMobs.FUNGAL_JAGUAR: return new Hat(Material.BROWN_MUSHROOM_BLOCK, 0.32f, 0.78f, 0.25f);
            case CustomMobs.FUNGAL_VINDICATOR: return new Hat(Material.RED_MUSHROOM_BLOCK, 0.6f, 2.15f, 0f);
            case CustomMobs.JUNGLE_CREAKING: return new Hat(Material.CREAKING_HEART, 0.7f, 3.0f, 0f);
            case CustomMobs.POISON_FROG: return new Hat(Material.SLIME_BLOCK, 0.3f, 0.5f, 0f);
            case CustomMobs.NETHER_RIDER: {
                String role = mobs.roleOf(e);
                if ("hoglin".equals(role)) return new Hat(Material.NETHER_WART_BLOCK, 0.55f, 1.55f, 0.85f);
                if ("zoglin".equals(role)) return new Hat(Material.WARPED_WART_BLOCK, 0.55f, 1.55f, 0.85f);
                return null;
            }
            default: return null;
        }
    }

    private Location hatLocation(LivingEntity le, Hat h) {
        Location l = le.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Location out = l.clone().add(-Math.sin(yaw) * h.fwd, h.y, Math.cos(yaw) * h.fwd);
        out.setPitch(0f);
        return out;
    }

    private void trackHat(LivingEntity le, Hat h) {
        ItemDisplay d = le.getWorld().spawn(hatLocation(le, h), ItemDisplay.class, dd -> {
            dd.setItemStack(new ItemStack(h.block));
            dd.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            dd.setBillboard(Display.Billboard.FIXED);
            dd.setTransformation(new Transformation(new Vector3f(0f, 0f, 0f), new AxisAngle4f(),
                    new Vector3f(h.scale, h.scale, h.scale), new AxisAngle4f()));
            dd.setTeleportDuration(2);
            dd.setPersistent(false);
            dd.setViewRange(1.0f);
            dd.getPersistentDataContainer().set(mobs.key, PersistentDataType.STRING, DISPLAY_TAG);
        });
        Track t = new Track(le, d, null, 0);
        t.hat = h;
        tracks.put(le.getUniqueId(), t);
    }

    /** Variante de hongos (0 rojos, 1 marrones, 2 luminosos), fija para cada mob. */
    private static int variantOf(LivingEntity le) {
        return Math.floorMod(le.getUniqueId().hashCode(), 3);
    }

    private ItemStack stack(String base, int variant, int frame) {
        return stacks.computeIfAbsent(base + "_v" + variant + "_" + frame, k -> {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            m.setItemModel(new NamespacedKey("uhc", "mob_" + base + "_v" + variant + "_" + frame));
            it.setItemMeta(m);
            return it;
        });
    }

    private Transformation transform(Model m, float bob, float breath) {
        return new Transformation(new Vector3f(0f, 1.0f * m.scale + bob, 0f), new AxisAngle4f(),
                new Vector3f(m.scale, m.scale * breath, m.scale), new AxisAngle4f());
    }

    // ------------------------------------------------------------------ alta / baja

    /** Pone el modelo a un mob custom (si no lo tiene ya). */
    public void track(LivingEntity le) {
        if (!enabled() || le == null || !le.isValid() || tracks.containsKey(le.getUniqueId())) return;
        Model m = modelFor(le);
        if (m == null) {
            Hat h = hatFor(le);
            if (h != null) trackHat(le, h);
            return;
        }
        final int variant = variantOf(le);
        World w = le.getWorld();
        Location l = le.getLocation();
        l.setPitch(0f);
        l.setYaw(l.getYaw() + yawOffset());
        ItemDisplay d = w.spawn(l, ItemDisplay.class, dd -> {
            dd.setItemStack(stack(m.base, variant, 0));
            dd.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            dd.setBillboard(Display.Billboard.FIXED);
            dd.setTransformation(transform(m, 0f, 1f));
            dd.setTeleportDuration(2);
            dd.setInterpolationDuration(2);
            dd.setPersistent(false);
            dd.setViewRange(1.5f);
            dd.getPersistentDataContainer().set(mobs.key, PersistentDataType.STRING, DISPLAY_TAG);
        });
        le.setInvisible(true);
        tracks.put(le.getUniqueId(), new Track(le, d, m, variant));
    }

    /** Lanza la animacion de ataque del modelo (si la tiene). */
    public void attack(Entity e) {
        Track t = tracks.get(e.getUniqueId());
        if (t != null && t.model != null && t.model.attack) t.attackUntil = tick + 8;
    }

    /** Elimina todos los modelos. */
    public void removeAll() {
        for (Track t : tracks.values()) {
            if (t.display.isValid()) t.display.remove();
        }
        tracks.clear();
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntitiesByClass(ItemDisplay.class)) {
                if (DISPLAY_TAG.equals(mobs.idOf(e))) e.remove();
            }
        }
    }

    // ------------------------------------------------------------------ bucle

    private void update() {
        if (!enabled()) return;
        tick++;
        if (tick % 20 == 0) attachNew();
        final float yawOff = yawOffset();

        Iterator<Map.Entry<UUID, Track>> it = tracks.entrySet().iterator();
        while (it.hasNext()) {
            Track t = it.next().getValue();
            if (!t.mob.isValid() || !t.display.isValid()) {
                if (t.display.isValid()) t.display.remove();
                it.remove();
                continue;
            }
            if (t.hat != null) {
                t.display.teleport(hatLocation(t.mob, t.hat));
                continue;
            }
            Location l = t.mob.getLocation();
            double dx = l.getX() - t.lx;
            double dz = l.getZ() - t.lz;
            t.lx = l.getX();
            t.lz = l.getZ();
            boolean moving = dx * dx + dz * dz > 0.0006;
            l.setPitch(0f);
            l.setYaw(l.getYaw() + yawOff);
            t.display.teleport(l);

            int frame;
            if (t.model.fly) {
                t.phase++;
                frame = (t.phase / 3) % 4;
            } else if (t.model.attack && tick < t.attackUntil) {
                frame = 9;
            } else if (moving) {
                t.phase++;
                frame = 1 + (t.phase / 2) % 8;
            } else {
                frame = 0;
            }
            if (frame != t.frame) {
                t.frame = frame;
                t.display.setItemStack(stack(t.model.base, t.variant, frame));
            }

            // Movimiento suave del modelo: respira al estar quieto, flota si vuela, rebota un poco al andar
            if (tick % 2 == 0) {
                float bob = 0f;
                float breath = 1f;
                if (t.model.fly) bob = (float) (Math.sin(tick / 6.0) * 0.08);
                else if (moving) bob = (float) (Math.abs(Math.sin(tick / 2.0)) * 0.03);
                else breath = (float) (1.0 + Math.sin(tick / 9.0) * 0.015);
                t.display.setInterpolationDelay(0);
                t.display.setInterpolationDuration(2);
                t.display.setTransformation(transform(t.model, bob, breath));
            }
        }
    }

    private void attachNew() {
        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (tracks.containsKey(le.getUniqueId())) continue;
                if (mobs.idOf(le) == null) continue;
                track(le);
            }
        }
    }
}
