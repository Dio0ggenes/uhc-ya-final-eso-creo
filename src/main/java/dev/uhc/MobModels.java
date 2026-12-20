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
 * lo sigue y se anima (caminar / aletear).
 */
public class MobModels {

    private static class Model {
        final String base;
        final float scale;
        final boolean fly;

        Model(String base, float scale, boolean fly) {
            this.base = base;
            this.scale = scale;
            this.fly = fly;
        }
    }

    private static class Track {
        final LivingEntity mob;
        final ItemDisplay display;
        final Model model;
        final int variant;
        double lx, lz;
        int frame = 0;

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

    // ------------------------------------------------------------------ tabla de modelos

    private Model modelFor(LivingEntity e) {
        String id = mobs.idOf(e);
        if (id == null) return null;
        switch (id) {
            case CustomMobs.TALL_ZOMBIE: return new Model("tall_zombie", 1.5f, false);
            case CustomMobs.JUNGLE_CREEPER: return new Model("jungle_creeper", 0.75f, false);
            case CustomMobs.MUMMY_SKELETON: return new Model("mummy_skeleton", 1.0f, false);
            case CustomMobs.FUNGAL_VINDICATOR: return new Model("fungal_vindicator", 1.0f, false);
            case CustomMobs.JUNGLE_PHANTOM: return new Model("jungle_phantom", 1.2f, true);
            case CustomMobs.MEGA_CREEPER: return new Model("mega_creeper", 1.6f, false);
            case CustomMobs.KAMIKAZE_PARROT: return new Model("kamikaze_parrot", 1.3f, true);
            case CustomMobs.WITHER_BLAZE: return new Model("wither_blaze", 1.0f, true);
            case CustomMobs.FUNGAL_JAGUAR: return new Model("fungal_jaguar", 1.4f, false);
            case CustomMobs.JUNGLE_CREAKING: return new Model("jungle_creaking", 1.35f, false);
            case CustomMobs.POISON_FROG: return new Model("poison_frog", 1.5f, false);
            case CustomMobs.NETHER_RIDER: {
                String role = mobs.roleOf(e);
                if ("hoglin".equals(role)) return new Model("rider_hoglin", 1.7f, false);
                if ("zoglin".equals(role)) return new Model("rider_zoglin", 1.7f, false);
                if ("piglin".equals(role)) return new Model("rider_piglin", 1.3f, false);
                if ("zpiglin".equals(role)) return new Model("rider_zpiglin", 1.3f, false);
                return null;
            }
            default: return null;
        }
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

    // ------------------------------------------------------------------ alta / baja

    /** Pone el modelo a un mob custom (si no lo tiene ya). */
    public void track(LivingEntity le) {
        if (!enabled() || le == null || !le.isValid() || tracks.containsKey(le.getUniqueId())) return;
        Model m = modelFor(le);
        if (m == null) return;
        final int variant = variantOf(le);
        World w = le.getWorld();
        Location l = le.getLocation();
        l.setPitch(0f);
        ItemDisplay d = w.spawn(l, ItemDisplay.class, dd -> {
            dd.setItemStack(stack(m.base, variant, 0));
            dd.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            dd.setBillboard(Display.Billboard.FIXED);
            dd.setTransformation(new Transformation(new Vector3f(0f, 1.0f * m.scale, 0f), new AxisAngle4f(),
                    new Vector3f(m.scale, m.scale, m.scale), new AxisAngle4f()));
            dd.setTeleportDuration(2);
            dd.setPersistent(false);
            dd.setViewRange(1.5f);
            dd.getPersistentDataContainer().set(mobs.key, PersistentDataType.STRING, DISPLAY_TAG);
        });
        le.setInvisible(true);
        tracks.put(le.getUniqueId(), new Track(le, d, m, variant));
    }

    /** Elimina todos los modelos (y devuelve la visibilidad a los mobs que sigan vivos). */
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

        Iterator<Map.Entry<UUID, Track>> it = tracks.entrySet().iterator();
        while (it.hasNext()) {
            Track t = it.next().getValue();
            if (!t.mob.isValid() || !t.display.isValid()) {
                if (t.display.isValid()) t.display.remove();
                it.remove();
                continue;
            }
            Location l = t.mob.getLocation();
            double dx = l.getX() - t.lx;
            double dz = l.getZ() - t.lz;
            t.lx = l.getX();
            t.lz = l.getZ();
            l.setPitch(0f);
            t.display.teleport(l);

            int frame;
            if (t.model.fly) {
                frame = (tick / 3) % 2;
            } else if (dx * dx + dz * dz > 0.0006) {
                frame = 1 + (tick / 4) % 2;
            } else {
                frame = 0;
            }
            if (frame != t.frame) {
                t.frame = frame;
                t.display.setItemStack(stack(t.model.base, t.variant, frame));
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
