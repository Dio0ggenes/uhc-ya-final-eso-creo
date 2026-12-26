package dev.uhc;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Bogged;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Frog;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Zoglin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Reemplazo de spawns naturales por mobs custom y comportamiento de todos los mobs custom. */
public class MobListener implements Listener {

    private final UHCPlugin plugin;
    private final CustomMobs mobs;
    private final Hallucinations hall;
    private final Random rnd = new Random();

    /** Que mobs custom pueden sustituir a cada mob vanilla (en orden de prioridad). */
    private final Map<EntityType, List<String>> table = new EnumMap<>(EntityType.class);

    private final Map<UUID, Integer> lastShot = new HashMap<>();
    private final Map<UUID, Integer> lastMelee = new HashMap<>();
    private final Map<UUID, Long> busyUntil = new HashMap<>();   // jugadores ya atrapados por jaguar / phantom
    private final Map<UUID, Long> frogCd = new HashMap<>();
    private final Map<UUID, Long> frogEnd = new HashMap<>();
    private final Set<UUID> tonguing = new HashSet<>();
    private final Set<UUID> exploding = new HashSet<>();
    private final Set<UUID> grabbing = new HashSet<>();
    private final Map<UUID, Long> leapCd = new HashMap<>();
    private final Map<UUID, Long> phantomRetreat = new HashMap<>();
    private final Map<UUID, Integer> creakAtk = new HashMap<>();
    private int tickCount = 0;

    public MobListener(UHCPlugin plugin, CustomMobs mobs, Hallucinations hall) {
        this.plugin = plugin;
        this.mobs = mobs;
        this.hall = hall;

        add(EntityType.ZOMBIE, CustomMobs.TALL_ZOMBIE, CustomMobs.FUNGAL_VINDICATOR, CustomMobs.JUNGLE_CREAKING);
        add(EntityType.HUSK, CustomMobs.TALL_ZOMBIE, CustomMobs.FUNGAL_VINDICATOR, CustomMobs.JUNGLE_CREAKING);
        add(EntityType.CREEPER, CustomMobs.JUNGLE_CREEPER, CustomMobs.MEGA_CREEPER);
        add(EntityType.SKELETON, CustomMobs.MUMMY_SKELETON);
        add(EntityType.BOGGED, CustomMobs.MUMMY_SKELETON);
        add(EntityType.SPIDER, CustomMobs.FUNGAL_JAGUAR, CustomMobs.POISON_FROG);
        add(EntityType.OCELOT, CustomMobs.FUNGAL_JAGUAR);
        add(EntityType.FROG, CustomMobs.POISON_FROG);
        add(EntityType.PARROT, CustomMobs.KAMIKAZE_PARROT);

        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 20L, 2L);
    }

    private void add(EntityType t, String... ids) {
        table.put(t, Arrays.asList(ids));
    }

    // ================================================================== spawn natural -> custom

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r != CreatureSpawnEvent.SpawnReason.NATURAL && r != CreatureSpawnEvent.SpawnReason.CHUNK_GEN) return;
        if (!plugin.getConfig().getBoolean("mobs.enabled", true)) return;
        if (plugin.getGame().getState() != GameManager.State.RUNNING) return;
        World w = e.getLocation().getWorld();
        if (w == null || !w.getName().equals(plugin.getSettings().worldName)) return;

        List<String> cands = table.get(e.getEntityType());
        if (cands == null) return;
        int day = plugin.getDays().getDay();
        String chosen = null;
        for (String id : cands) {
            if (day < (int) mobs.cfg(id, "min-day", mobs.defMinDay(id))) continue;
            if (rnd.nextDouble() < mobs.cfg(id, "chance", mobs.defChance(id))) {
                chosen = id;
                break;
            }
        }
        if (chosen == null) return;

        e.setCancelled(true);
        final String fid = chosen;
        final Location loc = e.getLocation().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (loc.isChunkLoaded()) mobs.spawn(fid, loc);
        });
    }

    // ================================================================== explosiones (creepers)

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (!(e.getEntity() instanceof Creeper c)) return;
        String id = mobs.idOf(c);
        if (id == null) return;
        Location l = c.getLocation();
        if (CustomMobs.JUNGLE_CREEPER.equals(id)) {
            e.blockList().clear();
            cloud(l, (float) mobs.cfg(id, "cloud-radius", 3.5), (int) mobs.cfg(id, "cloud-ticks", 200),
                    Color.fromRGB(0x5C7A29),
                    new PotionEffect(PotionEffectType.POISON, 100, 0),
                    new PotionEffect(PotionEffectType.WEAKNESS, 200, 0));
        } else if (CustomMobs.MEGA_CREEPER.equals(id)) {
            e.blockList().clear();
            double r = mobs.cfg(id, "cloud-radius", 5.0);
            // Veneno II de 5 s al instante para todos los cercanos...
            for (Entity en : l.getWorld().getNearbyEntities(l, r, r, r)) {
                if (en instanceof LivingEntity le && !(le instanceof Creeper)) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
                }
            }
            // ...y una nube que lo renueva mientras sigas dentro
            cloud(l, (float) r, (int) mobs.cfg(id, "cloud-ticks", 400),
                    Color.fromRGB(0x3E6B1E),
                    new PotionEffect(PotionEffectType.POISON, 100, 1));
        }
    }

    private void cloud(Location l, float radius, int duration, Color color, PotionEffect... effects) {
        World w = l.getWorld();
        if (w == null) return;
        w.spawn(l, AreaEffectCloud.class, cl -> {
            cl.setRadius(radius);
            cl.setDuration(duration);
            cl.setReapplicationDelay(20);
            cl.setColor(color);
            for (PotionEffect pe : effects) cl.addCustomEffect(pe, true);
        });
    }

    // ================================================================== esqueleto momificado (arco)

    @EventHandler
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Bogged b) || !mobs.is(b, CustomMobs.MUMMY_SKELETON)) return;
        PersistentDataContainer pdc = b.getPersistentDataContainer();
        int shots = pdc.getOrDefault(mobs.shotsKey, PersistentDataType.INTEGER, 0) + 1;
        pdc.set(mobs.shotsKey, PersistentDataType.INTEGER, shots);
        if (shots >= (int) mobs.cfg(CustomMobs.MUMMY_SKELETON, "shots-before-break", 2)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (b.isValid()) mobs.breakBow(b);
            });
        }
    }

    // ================================================================== blaze con calaveras wither

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof SmallFireball fb)) return;
        if (!(fb.getShooter() instanceof Blaze bl) || !mobs.is(bl, CustomMobs.WITHER_BLAZE)) return;
        e.setCancelled(true);
        Vector dir = fb.getVelocity().clone();
        if (dir.lengthSquared() < 1.0E-6) dir = bl.getEyeLocation().getDirection();
        WitherSkull ws = bl.launchProjectile(WitherSkull.class, dir.normalize().multiply(1.0));
        ws.setYield(0f);
        ws.setIsIncendiary(false);
    }

    @EventHandler(ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof WitherSkull ws)) return;
        if (!(ws.getShooter() instanceof Blaze bl) || !mobs.is(bl, CustomMobs.WITHER_BLAZE)) return;
        if (e.getHitEntity() instanceof Player p) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER,
                    (int) mobs.cfg(CustomMobs.WITHER_BLAZE, "wither-ticks", 100),
                    (int) mobs.cfg(CustomMobs.WITHER_BLAZE, "wither-amplifier", 1)));
        }
    }

    // ================================================================== golpes de los mobs

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Entity d = e.getDamager();
        plugin.getMobModels().attack(d); // animacion de ataque del modelo

        // Calavera del esqueleto wither fusionado
        if (d instanceof WitherSkull ws && ws.getShooter() instanceof Blaze bl && mobs.is(bl, CustomMobs.WITHER_BLAZE)) {
            e.setDamage(mobs.cfg(CustomMobs.WITHER_BLAZE, "skull-damage", 9.0));
            return;
        }

        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        String id = mobs.idOf(d);
        if (id == null || !(e.getEntity() instanceof LivingEntity victim)) return;

        switch (id) {
            case CustomMobs.MUMMY_SKELETON:
                victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                        (int) mobs.cfg(id, "poison-ticks", 30), 0));
                break;
            case CustomMobs.FUNGAL_VINDICATOR:
                victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                        (int) mobs.cfg(id, "poison-ticks", 60), 0));
                break;
            case CustomMobs.JUNGLE_PHANTOM:
                if (victim instanceof Player pl) {
                    e.setDamage(mobs.cfg(id, "damage", 1.0));
                    grab((Phantom) d, pl);
                }
                break;
            case CustomMobs.JUNGLE_CREAKING:
                creakingHit(d, victim);
                break;
            case CustomMobs.NETHER_RIDER:
                String role = mobs.roleOf(d);
                if ("zoglin".equals(role) || "zpiglin".equals(role)) {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                            (int) mobs.cfg(id, "poison-ticks", 80), 0));
                }
                break;
            default:
                break;
        }
    }

    /** El creaking empuja, envenena e inmoviliza un instante. */
    private void creakingHit(Entity creaking, LivingEntity victim) {
        victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                (int) mobs.cfg(CustomMobs.JUNGLE_CREAKING, "poison-ticks", 60), 0));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                (int) mobs.cfg(CustomMobs.JUNGLE_CREAKING, "freeze-ticks", 30), 6));
        Vector dir = victim.getLocation().toVector().subtract(creaking.getLocation().toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 1.0E-6) return;
        final Vector push = dir.normalize().multiply(1.1).setY(0.45);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (victim.isValid()) victim.setVelocity(push);
        });
    }

    /** Debilidad del creaking al fuego. */
    @EventHandler(ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent e) {
        if (!mobs.is(e.getEntity(), CustomMobs.JUNGLE_CREAKING)) return;
        EntityDamageEvent.DamageCause c = e.getCause();
        if (c == EntityDamageEvent.DamageCause.FIRE || c == EntityDamageEvent.DamageCause.FIRE_TICK
                || c == EntityDamageEvent.DamageCause.LAVA || c == EntityDamageEvent.DamageCause.HOT_FLOOR) {
            e.setDamage(e.getDamage() * mobs.cfg(CustomMobs.JUNGLE_CREAKING, "fire-multiplier", 3.0));
        }
    }

    // ================================================================== jinete del Nether: enfado al morir uno

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (!mobs.is(dead, CustomMobs.NETHER_RIDER)) return;
        String group = mobs.groupOf(dead);
        if (group == null) return;
        Player killer = dead.getKiller();
        for (Entity n : dead.getNearbyEntities(32, 16, 32)) {
            if (n instanceof LivingEntity le && mobs.is(le, CustomMobs.NETHER_RIDER) && group.equals(mobs.groupOf(le))) {
                enrage(le, killer);
            }
        }
    }

    private void enrage(LivingEntity le, Player killer) {
        PersistentDataContainer pdc = le.getPersistentDataContainer();
        if (pdc.has(mobs.enragedKey, PersistentDataType.INTEGER)) return;
        pdc.set(mobs.enragedKey, PersistentDataType.INTEGER, 1);
        scale(le, Attribute.MOVEMENT_SPEED, mobs.cfg(CustomMobs.NETHER_RIDER, "enrage-speed", 1.3));
        scale(le, Attribute.ATTACK_DAMAGE, mobs.cfg(CustomMobs.NETHER_RIDER, "enrage-damage", 1.5));
        if (le instanceof Mob m && killer != null) m.setTarget(killer);
        le.getWorld().spawnParticle(Particle.FLAME, le.getLocation().add(0, 1.5, 0), 25, 0.5, 0.7, 0.5, 0.02);
        le.getWorld().playSound(le.getLocation(), Sound.ENTITY_ZOGLIN_ANGRY, 1.2f, 0.8f);
    }

    private void scale(LivingEntity le, Attribute a, double factor) {
        AttributeInstance i = le.getAttribute(a);
        if (i != null) i.setBaseValue(i.getBaseValue() * factor);
    }

    // ================================================================== tick principal

    private void tick() {
        if (!plugin.getConfig().getBoolean("mobs.enabled", true)) return;
        boolean running = plugin.getGame().getState() == GameManager.State.RUNNING;
        tickCount++;

        for (World w : Bukkit.getWorlds()) {
            List<Player> players = alive(w);
            tallZombies(w);
            mummies(w);
            vindicators(w, players);
            jaguars(w, players);
            creakings(w, players);
            frogs(w, players);
            creepers(w, players);
            riders(w, players);
            if (running && tickCount % 40 == 0 && w.getName().equals(plugin.getSettings().worldName)) {
                phantomSpawner(w, players);
            }
        }

        if (tickCount % 200 == 0) {
            lastShot.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            lastMelee.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            frogCd.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            frogEnd.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            leapCd.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            phantomRetreat.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            creakAtk.keySet().removeIf(id -> Bukkit.getEntity(id) == null);
            long now = System.currentTimeMillis();
            busyUntil.values().removeIf(t -> t < now);
        }
    }

    /** Jugadores que pueden ser objetivo de los mobs (supervivencia o aventura, vivos). */
    private List<Player> alive(World w) {
        List<Player> out = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            GameMode g = p.getGameMode();
            if ((g == GameMode.SURVIVAL || g == GameMode.ADVENTURE) && !p.isDead()
                    && !plugin.getSpectators().isGhost(p)) out.add(p);
        }
        return out;
    }

    /** Movimiento fino (cada 2 ticks) de los mobs que se pilotan a mano: loro, phantom y creaking furioso. */
    private void fastTick() {
        if (!plugin.getConfig().getBoolean("mobs.enabled", true)) return;
        for (World w : Bukkit.getWorlds()) {
            List<Player> ps = alive(w);
            if (ps.isEmpty()) continue;
            steerParrots(w, ps);
            steerPhantoms(w, ps);
            rageCreakings(w, ps);
        }
    }

    private Player nearest(Location l, List<Player> ps, double max) {
        Player best = null;
        double bd = max * max;
        for (Player p : ps) {
            if (!p.getWorld().equals(l.getWorld())) continue;
            double d = p.getLocation().distanceSquared(l);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ dia 1: zombie alto

    /** Los creepers custom siempre van a por el jugador mas cercano (la IA vanilla a veces no los ponia en marcha). */
    private void creepers(World w, List<Player> players) {
        for (Creeper c : w.getEntitiesByClass(Creeper.class)) {
            String id = mobs.idOf(c);
            if (!CustomMobs.JUNGLE_CREEPER.equals(id) && !CustomMobs.MEGA_CREEPER.equals(id)) continue;
            Player t = nearest(c.getLocation(), players, 20);
            if (t == null || c.isIgnited()) continue;
            c.setTarget(t);
            if (c.getLocation().distanceSquared(t.getLocation()) > 4.0) {
                c.getPathfinder().moveTo(t, 1.2);
            }
        }
    }

    private void tallZombies(World w) {
        int cooldown = (int) mobs.cfg(CustomMobs.TALL_ZOMBIE, "arrow-cooldown-ticks", 60);
        for (Husk h : w.getEntitiesByClass(Husk.class)) {
            if (!mobs.is(h, CustomMobs.TALL_ZOMBIE)) continue;
            LivingEntity t = h.getTarget();
            if (!(t instanceof Player) || !t.isValid() || !t.getWorld().equals(h.getWorld())) continue;
            double d = h.getLocation().distance(t.getLocation());
            if (d < 5 || d > 24 || !h.hasLineOfSight(t)) continue;
            int now = h.getTicksLived();
            Integer last = lastShot.get(h.getUniqueId());
            if (last != null && now - last < cooldown) continue;
            lastShot.put(h.getUniqueId(), now);
            shootPoisonArrow(h, t);
        }
    }

    private void shootPoisonArrow(Husk h, LivingEntity target) {
        Vector dir = target.getEyeLocation().toVector().subtract(h.getEyeLocation().toVector()).normalize();
        Arrow a = h.launchProjectile(Arrow.class, dir.multiply(1.6));
        a.setDamage(mobs.cfg(CustomMobs.TALL_ZOMBIE, "arrow-damage", 1.5));
        a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        a.setColor(Color.fromRGB(0x4E9331));
        // La duracion de los efectos de flecha se divide entre 8 al impactar: 320 ticks -> ~2 s de veneno I
        a.addCustomEffect(new PotionEffect(PotionEffectType.POISON,
                (int) mobs.cfg(CustomMobs.TALL_ZOMBIE, "poison-ticks", 40) * 8, 0), true);
    }

    // ------------------------------------------------------------------ dia 2: esqueleto sin arco

    private void mummies(World w) {
        int shotsToBreak = (int) mobs.cfg(CustomMobs.MUMMY_SKELETON, "shots-before-break", 2);
        double meleeDamage = mobs.cfg(CustomMobs.MUMMY_SKELETON, "melee-damage", 4.0);
        for (Bogged b : w.getEntitiesByClass(Bogged.class)) {
            if (!mobs.is(b, CustomMobs.MUMMY_SKELETON)) continue;
            int shots = b.getPersistentDataContainer().getOrDefault(mobs.shotsKey, PersistentDataType.INTEGER, 0);
            if (shots < shotsToBreak) continue;
            LivingEntity t = b.getTarget();
            if (t == null || !t.isValid() || !t.getWorld().equals(b.getWorld())) continue;
            // Respaldo: si la IA vanilla no pasa a melee al perder el arco, se persigue y golpea a mano
            b.getPathfinder().moveTo(t, 1.3);
            int now = b.getTicksLived();
            Integer last = lastMelee.get(b.getUniqueId());
            if (b.getLocation().distanceSquared(t.getLocation()) <= 5.0 && (last == null || now - last >= 20)) {
                lastMelee.put(b.getUniqueId(), now);
                t.damage(meleeDamage, b);
            }
        }
    }

    // ------------------------------------------------------------------ dia 3: vindicador de hongos (doble ritmo)

    private void vindicators(World w, List<Player> players) {
        double dmg = mobs.cfg(CustomMobs.FUNGAL_VINDICATOR, "damage", 3.0);
        for (Vindicator v : w.getEntitiesByClass(Vindicator.class)) {
            if (!mobs.is(v, CustomMobs.FUNGAL_VINDICATOR)) continue;
            LivingEntity t = v.getTarget();
            if (t == null) t = nearest(v.getLocation(), players, 12);
            if (t == null || !t.isValid() || !t.getWorld().equals(v.getWorld())) continue;
            if (v.getLocation().distanceSquared(t.getLocation()) > 6.5) continue;
            int now = v.getTicksLived();
            Integer last = lastMelee.get(v.getUniqueId());
            if (last != null && now - last < 10) continue;
            lastMelee.put(v.getUniqueId(), now);
            if ((now / 10) % 2 == 0) v.swingMainHand();
            else v.swingOffHand();
            t.damage(dmg, v);
        }
    }

    // ------------------------------------------------------------------ dia 3: phantom de jungla

    private void phantomSpawner(World w, List<Player> players) {
        long time = w.getTime();
        boolean night = time >= 13000 && time <= 23000;
        if (!night) {
            for (Phantom ph : w.getEntitiesByClass(Phantom.class)) {
                if (mobs.is(ph, CustomMobs.JUNGLE_PHANTOM)) ph.remove();
            }
            return;
        }
        if (plugin.getDays().getDay() < (int) mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "min-day", 3)) return;
        for (Player p : players) {
            if (rnd.nextDouble() >= mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "chance", 0.35)) continue;
            int near = 0;
            for (Entity en : p.getNearbyEntities(48, 48, 48)) {
                if (mobs.is(en, CustomMobs.JUNGLE_PHANTOM)) near++;
            }
            if (near >= 2) continue;
            Location l = p.getLocation().add(rnd.nextInt(25) - 12, 12 + rnd.nextInt(6), rnd.nextInt(25) - 12);
            if (!l.getBlock().isPassable()) continue;
            mobs.spawn(CustomMobs.JUNGLE_PHANTOM, l);
        }
    }

    /** El phantom te agarra: veneno breve, te sube con levitacion y al llegar arriba te suelta. */
    private void grab(Phantom ph, Player victim) {
        long now = System.currentTimeMillis();
        if (now < busyUntil.getOrDefault(victim.getUniqueId(), 0L)) return;
        busyUntil.put(victim.getUniqueId(), now + 15000);
        final int lift = (int) mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "lift-ticks", 50);
        victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                (int) mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "poison-ticks", 20), 0));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, lift,
                (int) mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "lift-amplifier", 2)));
        final UUID pid = ph.getUniqueId();
        grabbing.add(pid);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!ph.isValid() || !victim.isOnline() || victim.isDead()) {
                    victim.removePotionEffect(PotionEffectType.LEVITATION);
                    grabbing.remove(pid);
                    cancel();
                    return;
                }
                if (t >= lift) {
                    // Llega arriba: te suelta, explota y deja una nube de veneno
                    victim.removePotionEffect(PotionEffectType.LEVITATION);
                    grabbing.remove(pid);
                    Location l = ph.getLocation();
                    World w = l.getWorld();
                    if (w != null) {
                        w.createExplosion(l, (float) mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "explosion-power", 1.5), false, false, ph);
                        cloud(l, 3.0f, 160, Color.fromRGB(0x5C7A29), new PotionEffect(PotionEffectType.POISON, 100, 0));
                    }
                    ph.remove();
                    cancel();
                    return;
                }
                ph.teleport(victim.getLocation().add(0, 2.3, 0));
                t += 2;
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    /** Movimiento del phantom: va directo a por ti, te golpea y se aparta un momento. */
    private void steerPhantoms(World w, List<Player> ps) {
        long now = System.currentTimeMillis();
        for (Phantom ph : w.getEntitiesByClass(Phantom.class)) {
            if (!mobs.is(ph, CustomMobs.JUNGLE_PHANTOM)) continue;
            UUID id = ph.getUniqueId();
            if (grabbing.contains(id)) continue;
            Player t = nearest(ph.getLocation(), ps, 40);
            if (t == null) continue;
            Vector to = t.getEyeLocation().toVector().subtract(ph.getLocation().toVector());
            double d = to.length();
            if (d < 0.01) continue;
            Long ret = phantomRetreat.get(id);
            if (ret != null && now < ret) {
                ph.setVelocity(to.clone().normalize().multiply(-0.35).setY(0.25));
                continue;
            }
            if (d <= 1.9) {
                t.damage(mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "damage", 1.0), ph);
                phantomRetreat.put(id, now + 3000);
                continue;
            }
            ph.setVelocity(to.normalize().multiply(mobs.cfg(CustomMobs.JUNGLE_PHANTOM, "fly-speed", 0.42)));
        }
    }

    // ------------------------------------------------------------------ dia 4: loro explosivo

    /** Movimiento del loro: vuela directo hacia ti y cuanto mas cerca, mas rapido. */
    private void steerParrots(World w, List<Player> ps) {
        for (Parrot p : w.getEntitiesByClass(Parrot.class)) {
            if (!mobs.is(p, CustomMobs.KAMIKAZE_PARROT)) continue;
            if (exploding.contains(p.getUniqueId())) continue;
            Player t = nearest(p.getLocation(), ps, 28);
            if (t == null) continue;
            Vector to = t.getEyeLocation().toVector().subtract(p.getLocation().toVector());
            double d = to.length();
            if (d <= 1.7) {
                grabAndExplode(p, t);
                continue;
            }
            // Cuanto mas cerca de ti, MAS LENTO va (lejos: speed-far, pegado a ti: speed-near)
            double far = mobs.cfg(CustomMobs.KAMIKAZE_PARROT, "speed-far", 0.55);
            double near = mobs.cfg(CustomMobs.KAMIKAZE_PARROT, "speed-near", 0.16);
            double sp = near + (far - near) * Math.min(1.0, d / 28.0);
            p.setVelocity(to.normalize().multiply(sp));
        }
    }

    private void grabAndExplode(Parrot p, Player t) {
        final UUID id = p.getUniqueId();
        exploding.add(id);
        t.setVelocity(new Vector(0, 0.9, 0));
        new BukkitRunnable() {
            int n = 0;

            @Override
            public void run() {
                if (!p.isValid()) {
                    exploding.remove(id);
                    cancel();
                    return;
                }
                if (n >= 10) {
                    exploding.remove(id);
                    Location l = p.getLocation();
                    World w = l.getWorld();
                    if (w != null) {
                        w.createExplosion(l, (float) mobs.cfg(CustomMobs.KAMIKAZE_PARROT, "explosion-power", 2.5), false, false, p);
                        cloud(l, 3.0f, 160, Color.fromRGB(0x5C7A29), new PotionEffect(PotionEffectType.POISON, 100, 0));
                    }
                    p.remove();
                    cancel();
                    return;
                }
                p.teleport(t.getLocation().add(0, 2.0, 0));
                n += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    // ------------------------------------------------------------------ extra: jaguar de hongos

    private void jaguars(World w, List<Player> players) {
        long now = System.currentTimeMillis();
        for (Ocelot j : w.getEntitiesByClass(Ocelot.class)) {
            if (!mobs.is(j, CustomMobs.FUNGAL_JAGUAR)) continue;
            if (j.getVehicle() != null) continue; // ya esta montado en alguien
            Player t = nearest(j.getLocation(), players, 22);
            if (t == null) continue;
            j.setTarget(t);
            double d2 = j.getLocation().distanceSquared(t.getLocation());

            // Contacto: se te sube a la cara
            if (d2 <= 6.25 && now >= busyUntil.getOrDefault(t.getUniqueId(), 0L)) {
                pounce(j, t);
                continue;
            }
            // Persigue y salta hacia ti cuando esta cerca
            j.getPathfinder().moveTo(t, 1.7);
            if (d2 > 6.25 && d2 < 49 && j.isOnGround() && now >= leapCd.getOrDefault(j.getUniqueId(), 0L)) {
                leapCd.put(j.getUniqueId(), now + 1200);
                Vector dir = t.getLocation().add(0, 1.0, 0).toVector().subtract(j.getLocation().toVector());
                dir.setY(0);
                if (dir.lengthSquared() > 1.0E-6) {
                    j.setVelocity(dir.normalize().multiply(0.85).setY(0.45));
                }
            }
        }
    }

    /** Se te sube encima: ~3 s sin poder moverte, 1 corazon de dano, luego veneno y el jaguar muere. */
    private void pounce(Ocelot j, Player t) {
        final int hold = (int) mobs.cfg(CustomMobs.FUNGAL_JAGUAR, "hold-ticks", 60);
        busyUntil.put(t.getUniqueId(), System.currentTimeMillis() + 15000);
        t.addPassenger(j);
        t.damage(mobs.cfg(CustomMobs.FUNGAL_JAGUAR, "damage", 2.0), j);
        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, hold, 6));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            t.removePassenger(j);
            if (t.isOnline() && !t.isDead()) {
                t.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                        (int) mobs.cfg(CustomMobs.FUNGAL_JAGUAR, "poison-ticks", 60), 0));
            }
            if (j.isValid()) j.setHealth(0.0);
        }, hold);
    }

    // ------------------------------------------------------------------ extra: creaking de jungla

    private void creakings(World w, List<Player> players) {
        boolean day = w.getTime() < 12500 || w.getTime() > 23500;
        for (Creaking c : w.getEntitiesByClass(Creaking.class)) {
            if (!mobs.is(c, CustomMobs.JUNGLE_CREAKING)) continue;

            // Se quema al sol
            if (day && !w.hasStorm() && c.getLocation().getBlock().getLightFromSky() >= 15) {
                c.setFireTicks(Math.max(c.getFireTicks(), 60));
            }

            AttributeInstance mx = c.getAttribute(Attribute.MAX_HEALTH);
            boolean enraged = mx != null && c.getHealth() <= mx.getValue() / 2.0;
            Player nearest = nearest(c.getLocation(), players, 40);

            if (enraged) {
                // Furioso: solo va a por ti, le veas o no
                c.setAI(true);
                if (nearest != null) c.getPathfinder().moveTo(nearest, 1.4);
                continue;
            }

            boolean watched = false;
            for (Player p : players) {
                if (!p.getWorld().equals(c.getWorld())) continue;
                if (p.getLocation().distanceSquared(c.getLocation()) > 1600) continue;
                if (isLookingAt(p, c)) {
                    watched = true;
                    break;
                }
            }
            c.setAI(!watched);
            if (!watched && nearest != null) c.getPathfinder().moveTo(nearest, 1.2);
        }
    }

    /** Segunda fase: furioso, va a por ti aunque lo mires (movimiento propio, la IA vanilla se queda congelada). */
    private void rageCreakings(World w, List<Player> ps) {
        for (Creaking c : w.getEntitiesByClass(Creaking.class)) {
            if (!mobs.is(c, CustomMobs.JUNGLE_CREAKING)) continue;
            AttributeInstance mx = c.getAttribute(Attribute.MAX_HEALTH);
            if (mx == null || c.getHealth() > mx.getValue() / 2.0) continue;
            Player t = nearest(c.getLocation(), ps, 40);
            if (t == null) continue;
            Vector to = t.getLocation().toVector().subtract(c.getLocation().toVector());
            double dh = Math.hypot(to.getX(), to.getZ());
            c.setRotation((float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())), 0f);
            if (dh > 1.9) {
                Vector h = new Vector(to.getX(), 0, to.getZ()).normalize();
                double vy = c.getVelocity().getY();
                Block ahead = c.getLocation().add(h.clone().multiply(0.9)).getBlock();
                if (c.isOnGround() && !ahead.isPassable() && ahead.getRelative(BlockFace.UP).isPassable()) vy = 0.45;
                c.setVelocity(new Vector(h.getX() * 0.3, vy, h.getZ() * 0.3));
            } else if (Math.abs(to.getY()) < 3.0) {
                int now = c.getTicksLived();
                Integer last = creakAtk.get(c.getUniqueId());
                if (last == null || now - last >= 20) {
                    creakAtk.put(c.getUniqueId(), now);
                    t.damage(mobs.cfg(CustomMobs.JUNGLE_CREAKING, "damage", 4.0), c);
                }
            }
        }
    }

    private boolean isLookingAt(Player p, Entity e) {
        Location eye = p.getEyeLocation();
        Vector to = e.getLocation().add(0, e.getHeight() / 2.0, 0).toVector().subtract(eye.toVector());
        if (to.lengthSquared() < 0.01) return true;
        if (eye.getDirection().dot(to.normalize()) < 0.5) return false;
        return p.hasLineOfSight(e);
    }

    // ------------------------------------------------------------------ extra: rana dardo

    private void frogs(World w, List<Player> players) {
        long now = System.currentTimeMillis();
        for (Frog f : w.getEntitiesByClass(Frog.class)) {
            if (!mobs.is(f, CustomMobs.POISON_FROG)) continue;
            UUID id = f.getUniqueId();

            if (f.getVehicle() instanceof Player host) {
                Long end = frogEnd.get(id);
                if (end == null || now >= end) {
                    // Se baja: empiezan las alucinaciones
                    host.removePassenger(f);
                    frogEnd.remove(id);
                    frogCd.put(id, now + 12000);
                    hall.start(host, (int) mobs.cfg(CustomMobs.POISON_FROG, "hallucination-ticks", 600));
                } else {
                    PotionEffect cur = host.getPotionEffect(PotionEffectType.POISON);
                    if (cur == null || cur.getDuration() < 20) {
                        host.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
                    }
                }
                continue;
            }

            if (now < frogCd.getOrDefault(id, 0L) || tonguing.contains(id)) continue;
            Player t = nearest(f.getLocation(), players, 14);
            if (t == null) continue;
            double d2 = f.getLocation().distanceSquared(t.getLocation());
            if (d2 <= 49 && f.hasLineOfSight(t)) {
                tongue(f, t);
            } else if (f.isOnGround() && now >= leapCd.getOrDefault(id, 0L)) {
                // La rana usa su propia IA (Brain): se acerca a saltos
                leapCd.put(id, now + 900);
                Vector dir = t.getLocation().toVector().subtract(f.getLocation().toVector());
                dir.setY(0);
                if (dir.lengthSquared() > 1.0E-6) f.setVelocity(dir.normalize().multiply(0.5).setY(0.45));
            }
        }
    }

    private void tongue(Frog f, Player t) {
        UUID id = f.getUniqueId();
        tonguing.add(id);
        Location from = f.getEyeLocation();
        Vector dir = t.getLocation().add(0, 1.0, 0).toVector().subtract(from.toVector());
        double len = dir.length();
        dir.normalize();
        for (double s = 0; s < len; s += 0.4) {
            f.getWorld().spawnParticle(Particle.CRIT, from.clone().add(dir.clone().multiply(s)), 1, 0, 0, 0, 0);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            tonguing.remove(id);
            if (!f.isValid() || !t.isOnline() || t.isDead()) return;
            if (!f.getWorld().equals(t.getWorld()) || f.getLocation().distanceSquared(t.getLocation()) > 100) return;
            if (t.addPassenger(f)) {
                long dur = 5000 + rnd.nextInt(5001); // entre 5 y 10 s
                frogEnd.put(id, System.currentTimeMillis() + dur);
            }
        }, 8L);
    }

    // ------------------------------------------------------------------ dia 5: jinete del Nether

    private void riders(World w, List<Player> players) {
        for (Hoglin h : w.getEntitiesByClass(Hoglin.class)) {
            if (mobs.is(h, CustomMobs.NETHER_RIDER)) riderStep(h, "hoglin", players);
        }
        for (Zoglin z : w.getEntitiesByClass(Zoglin.class)) {
            if (mobs.is(z, CustomMobs.NETHER_RIDER)) riderStep(z, "zoglin", players);
        }
        for (PigZombie zp : w.getEntitiesByClass(PigZombie.class)) {
            if (!mobs.is(zp, CustomMobs.NETHER_RIDER)) continue;
            Player t = nearest(zp.getLocation(), players, 24);
            if (t != null) {
                zp.setAngry(true);
                zp.setTarget(t);
            }
        }
    }

    private void riderStep(LivingEntity mount, String role, List<Player> players) {
        String partnerRole = role.equals("hoglin") ? "piglin" : "zpiglin";
        String group = mobs.groupOf(mount);
        if (group == null) return;

        // Si el jinete se ha caido, volver a montarlo
        boolean hasRider = false;
        for (Entity pa : mount.getPassengers()) {
            if (mobs.is(pa, CustomMobs.NETHER_RIDER)) hasRider = true;
        }
        if (!hasRider) {
            for (Entity n : mount.getNearbyEntities(4, 3, 4)) {
                if (mobs.is(n, CustomMobs.NETHER_RIDER) && partnerRole.equals(mobs.roleOf(n))
                        && group.equals(mobs.groupOf(n)) && n.getVehicle() == null) {
                    mount.addPassenger(n);
                    break;
                }
            }
        }

        // Tras un tiempo cerca de un jugador, el hoglin se zombifica
        if (role.equals("hoglin") && mount instanceof Hoglin h) {
            if (nearest(h.getLocation(), players, 14) != null) {
                PersistentDataContainer pdc = h.getPersistentDataContainer();
                int eng = pdc.getOrDefault(mobs.engagedKey, PersistentDataType.INTEGER, 0) + 5;
                pdc.set(mobs.engagedKey, PersistentDataType.INTEGER, eng);
                if (eng >= (int) mobs.cfg(CustomMobs.NETHER_RIDER, "zombify-after-ticks", 600)) zombifyHoglin(h);
            }
        }
    }

    private void zombifyHoglin(Hoglin h) {
        World w = h.getWorld();
        Location l = h.getLocation();
        String group = mobs.groupOf(h);
        AttributeInstance mx = h.getAttribute(Attribute.MAX_HEALTH);
        double ratio = mx == null ? 1.0 : Math.max(0.05, h.getHealth() / mx.getValue());
        boolean enraged = h.getPersistentDataContainer().has(mobs.enragedKey, PersistentDataType.INTEGER);

        Piglin rider = null;
        for (Entity pa : h.getPassengers()) {
            if (pa instanceof Piglin pg && mobs.is(pg, CustomMobs.NETHER_RIDER)) rider = pg;
        }
        final Piglin riderF = rider;

        Zoglin z = w.spawn(l, Zoglin.class, zg -> {
            mobs.tag(zg, CustomMobs.NETHER_RIDER);
            mobs.role(zg, "zoglin", group);
            zg.setAdult();
            CustomMobs.attr(zg, Attribute.SCALE, mobs.cfg(CustomMobs.NETHER_RIDER, "scale", 1.3));
            CustomMobs.attr(zg, Attribute.MOVEMENT_SPEED, mobs.cfg(CustomMobs.NETHER_RIDER, "zoglin-speed", 0.42));
            CustomMobs.attr(zg, Attribute.ATTACK_DAMAGE, mobs.cfg(CustomMobs.NETHER_RIDER, "zoglin-damage", 4.0));
            CustomMobs.health(zg, mobs.cfg(CustomMobs.NETHER_RIDER, "zoglin-health", 40.0));
            zg.setHealth(Math.max(1.0, zg.getHealth() * ratio));
            zg.setRemoveWhenFarAway(true);
        });
        plugin.getMobModels().track(z);
        w.playSound(l, Sound.ENTITY_ZOGLIN_ANGRY, 1.5f, 0.7f);
        w.spawnParticle(Particle.FLAME, l.clone().add(0, 1.2, 0), 30, 0.6, 0.8, 0.6, 0.03);
        if (riderF != null) {
            h.removePassenger(riderF);
            h.remove();
            z.addPassenger(riderF);
            Bukkit.getScheduler().runTaskLater(plugin, () -> zombifyPiglin(riderF, z),
                    (long) mobs.cfg(CustomMobs.NETHER_RIDER, "piglin-zombify-delay-ticks", 40));
        } else {
            h.remove();
        }
        if (enraged) {
            z.getPersistentDataContainer().set(mobs.enragedKey, PersistentDataType.INTEGER, 1);
        }
    }

    private void zombifyPiglin(Piglin pg, Zoglin mount) {
        if (!pg.isValid()) return;
        World w = pg.getWorld();
        Location l = pg.getLocation();
        String group = mobs.groupOf(pg);
        AttributeInstance mx = pg.getAttribute(Attribute.MAX_HEALTH);
        double ratio = mx == null ? 1.0 : Math.max(0.05, pg.getHealth() / mx.getValue());

        PigZombie zp = w.spawn(l, PigZombie.class, z -> {
            mobs.tag(z, CustomMobs.NETHER_RIDER);
            mobs.role(z, "zpiglin", group);
            z.setBaby(false);
            z.getEquipment().setItemInMainHand(new ItemStack(org.bukkit.Material.GOLDEN_SWORD));
            z.getEquipment().setItemInMainHandDropChance(0f);
            if (!mobs.modelOn(CustomMobs.NETHER_RIDER)) mobs.dress(z, "zpiglin");
            CustomMobs.attr(z, Attribute.SCALE, mobs.cfg(CustomMobs.NETHER_RIDER, "scale", 1.3));
            CustomMobs.attr(z, Attribute.MOVEMENT_SPEED, mobs.cfg(CustomMobs.NETHER_RIDER, "zpiglin-speed", 0.34));
            CustomMobs.attr(z, Attribute.ATTACK_DAMAGE, mobs.cfg(CustomMobs.NETHER_RIDER, "zpiglin-damage", 3.0));
            CustomMobs.health(z, mobs.cfg(CustomMobs.NETHER_RIDER, "zpiglin-health", 32.0));
            z.setHealth(Math.max(1.0, z.getHealth() * ratio));
            z.setAngry(true);
            z.setRemoveWhenFarAway(true);
        });
        w.spawnParticle(Particle.FLAME, l.clone().add(0, 1.5, 0), 20, 0.4, 0.6, 0.4, 0.03);
        plugin.getMobModels().track(zp);
        mount.removePassenger(pg);
        pg.remove();
        if (mount.isValid()) mount.addPassenger(zp);
        if (pg.getPersistentDataContainer().has(mobs.enragedKey, PersistentDataType.INTEGER)) {
            zp.getPersistentDataContainer().set(mobs.enragedKey, PersistentDataType.INTEGER, 1);
        }
    }
}
