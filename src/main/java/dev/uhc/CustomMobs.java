package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Bogged;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Frog;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Vindicator;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

/** Fabrica y utilidades de los mobs custom (variantes de mobs de jungla). */
public class CustomMobs {

    // Dia 1
    public static final String TALL_ZOMBIE = "tall_zombie";
    // Dia 2
    public static final String JUNGLE_CREEPER = "jungle_creeper";
    public static final String MUMMY_SKELETON = "mummy_skeleton";
    // Dia 3
    public static final String FUNGAL_VINDICATOR = "fungal_vindicator";
    public static final String JUNGLE_PHANTOM = "jungle_phantom";
    // Dia 4
    public static final String MEGA_CREEPER = "mega_creeper";
    public static final String KAMIKAZE_PARROT = "kamikaze_parrot";
    // Dia 5 (salen de los portales del Nether)
    public static final String WITHER_BLAZE = "wither_blaze";
    public static final String NETHER_RIDER = "nether_rider";
    // Extras (spawn natural)
    public static final String FUNGAL_JAGUAR = "fungal_jaguar";
    public static final String JUNGLE_CREAKING = "jungle_creaking";
    public static final String POISON_FROG = "poison_frog";

    // Marcas internas (no se invocan con /uhcmob)
    public static final String HALLUCINATION = "hallucination";
    public static final String PORTAL_MOB = "portal_mob";

    public static final List<String> IDS = List.of(
            TALL_ZOMBIE, JUNGLE_CREEPER, MUMMY_SKELETON,
            FUNGAL_VINDICATOR, JUNGLE_PHANTOM,
            MEGA_CREEPER, KAMIKAZE_PARROT,
            WITHER_BLAZE, NETHER_RIDER,
            FUNGAL_JAGUAR, JUNGLE_CREAKING, POISON_FROG);

    private final UHCPlugin plugin;
    final NamespacedKey key;
    final NamespacedKey shotsKey;
    final NamespacedKey roleKey;
    final NamespacedKey groupKey;
    final NamespacedKey engagedKey;
    final NamespacedKey enragedKey;

    public CustomMobs(UHCPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "uhc_mob");
        this.shotsKey = new NamespacedKey(plugin, "uhc_mob_shots");
        this.roleKey = new NamespacedKey(plugin, "uhc_mob_role");
        this.groupKey = new NamespacedKey(plugin, "uhc_mob_group");
        this.engagedKey = new NamespacedKey(plugin, "uhc_mob_engaged");
        this.enragedKey = new NamespacedKey(plugin, "uhc_mob_enraged");
    }

    // ------------------------------------------------------------------ config

    /** true si este mob usa su modelo propio del resource pack (mob-models.<id> en config.yml). */
    public boolean modelOn(String id) {
        return plugin.getConfig().getBoolean("resource-pack.use-mob-models", true)
                && plugin.getConfig().getBoolean("mob-models." + id, false);
    }

    private ItemStack trimmed(Material m, String pattern, String material, Color dye) {
        ItemStack it = new ItemStack(m);
        if (it.getItemMeta() instanceof ArmorMeta am) {
            if (dye != null && am instanceof LeatherArmorMeta lm) lm.setColor(dye);
            TrimMaterial tm = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(material));
            TrimPattern tp = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(pattern));
            if (tm != null && tp != null) am.setTrim(new ArmorTrim(tm, tp));
            it.setItemMeta(am);
        }
        return it;
    }

    /** Viste al mob con una armadura con trims (el color del trim depende de su variante). Solo para mobs que muestran armadura. */
    public void dress(LivingEntity e, String kind) {
        EntityEquipment eq = e.getEquipment();
        if (eq == null) return;
        int v = Math.floorMod(e.getUniqueId().hashCode(), 3);
        Material[] pc;
        String pattern, material;
        Color dye = null;
        switch (kind) {
            case "mummy":
                pc = new Material[]{Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
                pattern = "wild";
                material = new String[]{"emerald", "copper", "amethyst"}[v];
                dye = Color.fromRGB(0xB5AA86);
                break;
            case "husk":
                pc = new Material[]{Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
                pattern = "dune"; // el trim del templo del desierto
                material = new String[]{"gold", "copper", "quartz"}[v];
                dye = Color.fromRGB(0xD8C89A);
                break;
            case "piglin":
                pc = new Material[]{Material.GOLDEN_HELMET, Material.GOLDEN_CHESTPLATE, Material.GOLDEN_LEGGINGS, Material.GOLDEN_BOOTS};
                pattern = "snout";
                material = new String[]{"redstone", "netherite", "diamond"}[v];
                break;
            default:
                pc = new Material[]{Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS};
                pattern = "rib";
                material = new String[]{"netherite", "copper", "iron"}[v];
                break;
        }
        eq.setHelmet(trimmed(pc[0], pattern, material, dye));
        eq.setChestplate(trimmed(pc[1], pattern, material, dye));
        eq.setLeggings(trimmed(pc[2], pattern, material, dye));
        eq.setBoots(trimmed(pc[3], pattern, material, dye));
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
    }

    public double cfg(String id, String name, double def) {
        return plugin.getConfig().getDouble("mobs." + id + "." + name, def);
    }

    /** Dia minimo por defecto a partir del que sustituye spawns naturales. */
    public int defMinDay(String id) {
        switch (id) {
            case TALL_ZOMBIE: return 1;
            case FUNGAL_VINDICATOR:
            case JUNGLE_PHANTOM:
            case JUNGLE_CREAKING: return 3;
            case MEGA_CREEPER:
            case KAMIKAZE_PARROT: return 4;
            case WITHER_BLAZE:
            case NETHER_RIDER: return 5;
            default: return 2;
        }
    }

    public double defChance(String id) {
        switch (id) {
            case TALL_ZOMBIE: return 0.20;
            case JUNGLE_CREEPER:
            case MUMMY_SKELETON: return 0.30;
            case FUNGAL_VINDICATOR: return 0.15;
            case JUNGLE_CREAKING: return 0.10;
            case MEGA_CREEPER: return 0.20;
            case KAMIKAZE_PARROT: return 0.35;
            case FUNGAL_JAGUAR: return 0.25;
            case POISON_FROG: return 0.20;
            default: return 0.25;
        }
    }

    // ------------------------------------------------------------------ identificacion

    public String idOf(Entity e) {
        return e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    public boolean is(Entity e, String id) {
        return e != null && id.equals(idOf(e));
    }

    public String roleOf(Entity e) {
        return e.getPersistentDataContainer().get(roleKey, PersistentDataType.STRING);
    }

    public String groupOf(Entity e) {
        return e.getPersistentDataContainer().get(groupKey, PersistentDataType.STRING);
    }

    void tag(Entity e, String id) {
        e.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
    }

    void role(Entity e, String role, String group) {
        PersistentDataContainer pdc = e.getPersistentDataContainer();
        pdc.set(roleKey, PersistentDataType.STRING, role);
        pdc.set(groupKey, PersistentDataType.STRING, group);
    }

    // ------------------------------------------------------------------ spawn

    public LivingEntity spawn(String id, Location loc) {
        LivingEntity le = spawnRaw(id, loc);
        if (le != null && plugin.getMobModels() != null) {
            plugin.getMobModels().track(le);
            for (Entity pa : le.getPassengers()) {
                if (pa instanceof LivingEntity pl) plugin.getMobModels().track(pl);
            }
        }
        return le;
    }

    private LivingEntity spawnRaw(String id, Location loc) {
        World w = loc.getWorld();
        if (w == null) return null;
        switch (id) {
            case TALL_ZOMBIE:
                return w.spawn(loc, Husk.class, h -> setupTallZombie(h));
            case JUNGLE_CREEPER:
                return w.spawn(loc, Creeper.class, c -> setupJungleCreeper(c));
            case MUMMY_SKELETON:
                return w.spawn(loc, Bogged.class, b -> setupMummySkeleton(b));
            case FUNGAL_VINDICATOR:
                return w.spawn(loc, Vindicator.class, v -> setupFungalVindicator(v));
            case JUNGLE_PHANTOM:
                return w.spawn(loc, Phantom.class, p -> setupJunglePhantom(p));
            case MEGA_CREEPER:
                return w.spawn(loc, Creeper.class, c -> setupMegaCreeper(c));
            case KAMIKAZE_PARROT:
                return w.spawn(loc, Parrot.class, p -> setupKamikazeParrot(p));
            case WITHER_BLAZE:
                return w.spawn(loc, Blaze.class, b -> setupWitherBlaze(b));
            case NETHER_RIDER:
                return spawnRider(loc);
            case FUNGAL_JAGUAR:
                return w.spawn(loc, Ocelot.class, o -> setupFungalJaguar(o));
            case JUNGLE_CREAKING:
                return w.spawn(loc, Creaking.class, c -> setupJungleCreaking(c));
            case POISON_FROG:
                return w.spawn(loc, Frog.class, f -> setupPoisonFrog(f));
            default:
                return null;
        }
    }

    /** Elimina todos los mobs custom de todos los mundos. Devuelve cuantos. */
    public int removeAll() {
        int n = 0;
        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (idOf(le) != null) {
                    le.remove();
                    n++;
                }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ dia 1

    /** Zombie alto: momia de jungla de 3 bloques, muy rapido, lanza flechas de veneno. */
    private void setupTallZombie(Husk h) {
        tag(h, TALL_ZOMBIE);
        h.setBaby(false);
        h.getEquipment().clear();
        if (!modelOn(TALL_ZOMBIE)) dress(h, "husk"); // husk alto con armadura de cuero y trims del desierto
        attr(h, Attribute.SCALE, cfg(TALL_ZOMBIE, "scale", 1.5));
        attr(h, Attribute.MOVEMENT_SPEED, cfg(TALL_ZOMBIE, "speed", 0.34));
        attr(h, Attribute.ATTACK_DAMAGE, cfg(TALL_ZOMBIE, "damage", 5.0));
        attr(h, Attribute.FOLLOW_RANGE, 40.0);
        health(h, cfg(TALL_ZOMBIE, "health", 30.0));
        h.setRemoveWhenFarAway(true);
    }

    // ------------------------------------------------------------------ dia 2

    /** Creeper de jungla: pequeno y rapido, tarda mas en explotar, no rompe bloques y deja nube toxica. */
    private void setupJungleCreeper(Creeper c) {
        tag(c, JUNGLE_CREEPER);
        c.setPowered(false);
        c.setMaxFuseTicks((int) cfg(JUNGLE_CREEPER, "fuse-ticks", 50));
        attr(c, Attribute.SCALE, cfg(JUNGLE_CREEPER, "scale", 0.7));
        attr(c, Attribute.MOVEMENT_SPEED, cfg(JUNGLE_CREEPER, "speed", 0.34));
        health(c, cfg(JUNGLE_CREEPER, "health", 14.0));
        c.setRemoveWhenFarAway(true);
    }

    /** Esqueleto momificado (bogged): dispara veneno, tras N disparos se le rompe el arco y ataca cuerpo a cuerpo. */
    private void setupMummySkeleton(Bogged b) {
        tag(b, MUMMY_SKELETON);
        EntityEquipment eq = b.getEquipment();
        eq.setItemInMainHand(new ItemStack(Material.BOW));
        eq.setItemInMainHandDropChance(0f);
        // Que el sol no lo queme
        b.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
        if (!modelOn(MUMMY_SKELETON)) dress(b, "mummy"); // armadura de cuero vendada con trims de jungla (wild)
        attr(b, Attribute.MOVEMENT_SPEED, cfg(MUMMY_SKELETON, "speed", 0.28));
        health(b, cfg(MUMMY_SKELETON, "health", 24.0));
        b.setRemoveWhenFarAway(true);
    }

    /** Se le rompe el arco: pasa a cuerpo a cuerpo y mucho mas rapido. */
    public void breakBow(Bogged b) {
        b.getEquipment().setItemInMainHand(new ItemStack(Material.AIR));
        attr(b, Attribute.MOVEMENT_SPEED, cfg(MUMMY_SKELETON, "melee-speed", 0.36));
        AttributeInstance dmg = b.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(cfg(MUMMY_SKELETON, "melee-damage", 4.0));
    }

    // ------------------------------------------------------------------ dia 3

    /** Vindicador consumido por hongos: dos hachas, muy rapido, ataca el doble de rapido, menos dano y veneno. */
    private void setupFungalVindicator(Vindicator v) {
        tag(v, FUNGAL_VINDICATOR);
        EntityEquipment eq = v.getEquipment();
        eq.setItemInMainHand(new ItemStack(Material.IRON_AXE));
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHand(new ItemStack(Material.IRON_AXE));
        eq.setItemInOffHandDropChance(0f);
        // El bloque de la cabeza (seta gigante) lo pone MobModels
        attr(v, Attribute.MOVEMENT_SPEED, cfg(FUNGAL_VINDICATOR, "speed", 0.42));
        attr(v, Attribute.ATTACK_DAMAGE, cfg(FUNGAL_VINDICATOR, "damage", 3.0));
        health(v, cfg(FUNGAL_VINDICATOR, "health", 24.0));
        v.setRemoveWhenFarAway(true);
    }

    /** Phantom de jungla: poca vida y poco dano; su habilidad es levantarte y soltarte. */
    private void setupJunglePhantom(Phantom p) {
        tag(p, JUNGLE_PHANTOM);
        Bukkit.getMobGoals().removeAllGoals(p); // la IA vanilla da vueltas sin atacar: lo pilota MobListener
        p.setGravity(false);
        p.setSize((int) cfg(JUNGLE_PHANTOM, "size", 2));
        health(p, cfg(JUNGLE_PHANTOM, "health", 8.0));
        p.setRemoveWhenFarAway(true);
    }

    // ------------------------------------------------------------------ dia 4

    /** Megacreeper: electrico, grande, explosion bloqueable con escudo y nube de veneno II. */
    private void setupMegaCreeper(Creeper c) {
        tag(c, MEGA_CREEPER);
        c.setPowered(true);
        c.setExplosionRadius((int) cfg(MEGA_CREEPER, "explosion-radius", 2));
        attr(c, Attribute.SCALE, cfg(MEGA_CREEPER, "scale", 1.6));
        attr(c, Attribute.MOVEMENT_SPEED, cfg(MEGA_CREEPER, "speed", 0.26));
        health(c, cfg(MEGA_CREEPER, "health", 30.0));
        c.setRemoveWhenFarAway(true);
    }

    /** Loro explosivo: kamikaze que acelera al acercarse. */
    private void setupKamikazeParrot(Parrot p) {
        tag(p, KAMIKAZE_PARROT);
        Bukkit.getMobGoals().removeAllGoals(p); // sin la IA de loro: lo pilota MobListener
        p.setGravity(false);
        health(p, cfg(KAMIKAZE_PARROT, "health", 6.0));
        attr(p, Attribute.FLYING_SPEED, cfg(KAMIKAZE_PARROT, "flying-speed", 0.6));
        p.setRemoveWhenFarAway(true);
    }

    // ------------------------------------------------------------------ dia 5

    /** Esqueleto wither fusionado con blaze: vuela y dispara calaveras que dan Wither. */
    private void setupWitherBlaze(Blaze b) {
        tag(b, WITHER_BLAZE);
        health(b, cfg(WITHER_BLAZE, "health", 28.0));
        b.setRemoveWhenFarAway(true);
    }

    /** Jinete del Nether: piglin sobre hoglin. Devuelve el hoglin (el piglin va montado encima). */
    private LivingEntity spawnRider(Location loc) {
        World w = loc.getWorld();
        String group = UUID.randomUUID().toString();
        Hoglin h = w.spawn(loc, Hoglin.class, hg -> {
            tag(hg, NETHER_RIDER);
            role(hg, "hoglin", group);
            hg.setImmuneToZombification(true);
            hg.setAdult();
            attr(hg, Attribute.SCALE, cfg(NETHER_RIDER, "scale", 1.3));
            attr(hg, Attribute.MOVEMENT_SPEED, cfg(NETHER_RIDER, "hoglin-speed", 0.32));
            attr(hg, Attribute.ATTACK_DAMAGE, cfg(NETHER_RIDER, "hoglin-damage", 6.0));
            health(hg, cfg(NETHER_RIDER, "hoglin-health", 40.0));
            hg.setRemoveWhenFarAway(true);
        });
        Piglin p = w.spawn(loc, Piglin.class, pg -> {
            tag(pg, NETHER_RIDER);
            role(pg, "piglin", group);
            pg.setImmuneToZombification(true);
            pg.setBaby(false);
            pg.getEquipment().setItemInMainHand(new ItemStack(Material.GOLDEN_SWORD));
            pg.getEquipment().setItemInMainHandDropChance(0f);
            if (!modelOn(NETHER_RIDER)) dress(pg, "piglin");
            attr(pg, Attribute.SCALE, cfg(NETHER_RIDER, "scale", 1.3));
            attr(pg, Attribute.MOVEMENT_SPEED, cfg(NETHER_RIDER, "piglin-speed", 0.35));
            health(pg, cfg(NETHER_RIDER, "piglin-health", 32.0));
            pg.setRemoveWhenFarAway(true);
        });
        h.addPassenger(p);
        return h;
    }

    // ------------------------------------------------------------------ extras

    /** Jaguar consumido por hongos: salta sobre ti, te inmoviliza ~3 s, te envenena y muere. */
    private void setupFungalJaguar(Ocelot o) {
        tag(o, FUNGAL_JAGUAR);
        Bukkit.getMobGoals().removeAllGoals(o); // sin huir de los jugadores ni la IA de ocelote
        o.setAdult();
        attr(o, Attribute.MOVEMENT_SPEED, cfg(FUNGAL_JAGUAR, "speed", 0.42));
        health(o, cfg(FUNGAL_JAGUAR, "health", 14.0));
        o.setRemoveWhenFarAway(true);
    }

    /** Creaking de jungla: 40 corazones, quieto si lo miran, se quema al sol y es debil al fuego. */
    private void setupJungleCreaking(Creaking c) {
        tag(c, JUNGLE_CREAKING);
        health(c, cfg(JUNGLE_CREAKING, "health", 80.0));
        c.setRemoveWhenFarAway(true);
    }

    /** Rana dardo: te lanza la lengua, se sube encima y te envenena hasta que se baja. */
    private void setupPoisonFrog(Frog f) {
        tag(f, POISON_FROG);
        health(f, cfg(POISON_FROG, "health", 10.0));
        f.setRemoveWhenFarAway(true);
    }

    // ------------------------------------------------------------------ utilidades

    static void attr(LivingEntity e, Attribute a, double v) {
        AttributeInstance i = e.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    static void health(LivingEntity e, double v) {
        attr(e, Attribute.MAX_HEALTH, v);
        e.setHealth(v);
    }
}
