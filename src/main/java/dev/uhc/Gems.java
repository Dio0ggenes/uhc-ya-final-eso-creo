package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Las 5 gemas, sus poderes y la espada. Los objetos usan como base ECHO_SHARD (sin usos propios)
 * con el aspecto de otro objeto vanilla mientras no haya texturas.
 */
public class Gems implements Listener {

    public enum Gem {
        ROJA("Gema roja", NamedTextColor.RED, "red_dye", 90, "Daña 6 corazones a quien mires (15 a mobs)"),
        AMARILLA("Gema amarilla", NamedTextColor.YELLOW, "yellow_dye", 90, "Destello cegador e invisibilidad total 20 s"),
        VERDE("Gema verde", NamedTextColor.GREEN, "lime_dye", 180, "Cura 4 corazones a ti o a tu compañero"),
        AZUL("Gema azul", NamedTextColor.BLUE, "blue_dye", 120, "Delfines que disparan balas de shulker"),
        NARANJA("Gema naranja", NamedTextColor.GOLD, "orange_dye", 180, "Mini Nether de radio 10 durante 15 s");

        final String title;
        final NamedTextColor color;
        final String model;
        final int cooldown;
        final String help;

        Gem(String title, NamedTextColor color, String model, int cooldown, String help) {
            this.title = title;
            this.color = color;
            this.model = model;
            this.cooldown = cooldown;
            this.help = help;
        }

        public String id() { return "gema_" + name().toLowerCase(); }
    }

    private static final double HEAL = 8.0, RED_DAMAGE = 12.0, RED_DAMAGE_MOB = 30.0, ZONE = 10.0;

    private static class Nether {
        UUID owner;
        Location center;
        long end;
        final Map<UUID, List<Location>> painted = new HashMap<>();
    }

    private static class Menu implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private final UHCPlugin plugin;
    private final NamespacedKey gemKey, bulletKey, ingotKey, swordKey, damageKey, speedKey;
    private final Map<String, Long> cooldowns = new HashMap<>();   // jugador:poder -> ms
    private final Set<String> destroyed = new HashSet<>();
    private final List<Nether> zones = new ArrayList<>();
    private final List<Entity> summons = new ArrayList<>();
    private final Map<UUID, Long> flying = new HashMap<>();
    private final Random random = new Random();

    public Gems(UHCPlugin plugin) {
        this.plugin = plugin;
        gemKey = new NamespacedKey(plugin, "gem");
        bulletKey = new NamespacedKey(plugin, "gem_bullet");
        ingotKey = new NamespacedKey(plugin, "gem_ingot");
        swordKey = new NamespacedKey(plugin, "gem_sword");
        damageKey = new NamespacedKey(plugin, "gem_sword_damage");
        speedKey = new NamespacedKey(plugin, "gem_sword_speed");
    }

    public void start() {
        registerRecipes();
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickZones, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::drawRings, 20L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickFlight, 20L, 10L);
    }

    public int remaining() { return Gem.values().length - destroyed.size(); }

    public void reset() {
        destroyed.clear();
        cooldowns.clear();
        for (Nether z : zones) restore(z);
        zones.clear();
        for (Entity e : summons) e.remove();
        summons.clear();
        for (UUID id : new ArrayList<>(flying.keySet())) land(Bukkit.getPlayer(id));
        flying.clear();
        save();
    }

    // ------------------------------------------------------------------ objetos

    private ItemStack base(String model, Component name, List<String> help) {
        ItemStack it = new ItemStack(Material.ECHO_SHARD);
        ItemMeta m = it.getItemMeta();
        m.displayName(name.decoration(TextDecoration.ITALIC, false));
        m.lore(help.stream().map(h -> (Component) Component.text(h, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)).toList());
        m.setItemModel(NamespacedKey.minecraft(model));
        m.setMaxStackSize(1);
        it.setItemMeta(m);
        return it;
    }

    public ItemStack create(Gem g) {
        ItemStack it = base(g.model, Component.text(g.title, g.color, TextDecoration.BOLD),
                List.of(g.help, "Clic derecho · recarga " + g.cooldown + " s"));
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(gemKey, PersistentDataType.STRING, g.name());
        Models.apply(m, g.id());
        it.setItemMeta(m);
        return it;
    }

    private ItemStack ingot(Gem a, Gem b) {
        ItemStack it = base("netherite_ingot", Component.text("Lingote de gemas", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
                List.of(a.title + " + " + b.title));
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(ingotKey, PersistentDataType.STRING, a.name() + "," + b.name());
        Models.apply(m, "lingote_gemas");
        it.setItemMeta(m);
        return it;
    }

    public ItemStack sword() {
        ItemStack it = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Espada de las cinco gemas", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("Clic derecho: volar 10 s", NamedTextColor.GRAY)));
        // Hacha de netherite (10) + Fuerza II (6) = 16; 1 lo pone el propio jugador
        m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(damageKey, 15.0,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(speedKey, -2.4,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        m.setUnbreakable(true);
        Models.apply(m, "espada_gemas");
        m.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private String data(ItemStack it, NamespacedKey key) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private Gem gemOf(ItemStack it) {
        String s = data(it, gemKey);
        return s == null ? null : Gem.valueOf(s);
    }

    private boolean isSword(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------------------ recetas

    private void registerRecipes() {
        NamespacedKey a = new NamespacedKey(plugin, "lingote_gemas");
        NamespacedKey b = new NamespacedKey(plugin, "espada_gemas");
        NamespacedKey c = new NamespacedKey(plugin, "espada_gemas_directa");
        for (NamespacedKey k : List.of(a, b, c)) Bukkit.removeRecipe(k);
        // Sin forma: da igual como se coloquen en la mesa
        ShapelessRecipe ingot = new ShapelessRecipe(a, new ItemStack(Material.ECHO_SHARD));
        ingot.addIngredient(2, Material.ECHO_SHARD);
        Bukkit.addRecipe(ingot);
        ShapelessRecipe sword = new ShapelessRecipe(b, new ItemStack(Material.NETHERITE_SWORD));
        sword.addIngredient(3, Material.ECHO_SHARD);
        Bukkit.addRecipe(sword);
        ShapelessRecipe direct = new ShapelessRecipe(c, new ItemStack(Material.NETHERITE_SWORD));
        direct.addIngredient(5, Material.ECHO_SHARD);
        Bukkit.addRecipe(direct);
    }

    /** Resultado segun lo que haya en la mesa; null si no es una combinacion valida. */
    private ItemStack result(ItemStack[] matrix) {
        List<ItemStack> in = new ArrayList<>();
        for (ItemStack it : matrix) if (it != null && !it.getType().isAir()) in.add(it);
        if (in.size() == 2) {
            Gem a = gemOf(in.get(0)), b = gemOf(in.get(1));
            return a != null && b != null && a != b ? ingot(a, b) : null;
        }
        if (in.size() == 3) {
            Set<String> all = new HashSet<>();
            int ingots = 0;
            for (ItemStack it : in) {
                String pair = data(it, ingotKey);
                if (pair != null) {
                    ingots++;
                    all.addAll(Arrays.asList(pair.split(",")));
                } else if (gemOf(it) != null) {
                    all.add(gemOf(it).name());
                }
            }
            return ingots == 2 && all.size() == 5 ? sword() : null;
        }
        if (in.size() == 5) {
            Set<Gem> all = new HashSet<>();
            for (ItemStack it : in) if (gemOf(it) != null) all.add(gemOf(it));
            return all.size() == 5 ? sword() : null;
        }
        return null;
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        ItemStack[] matrix = e.getInventory().getMatrix();
        boolean ours = false;
        for (ItemStack it : matrix) if (gemOf(it) != null || data(it, ingotKey) != null) ours = true;
        String key = e.getRecipe() instanceof Keyed k ? k.getKey().getKey() : "";
        if (ours) e.getInventory().setResult(result(matrix));
        else if (key.equals("lingote_gemas") || key.startsWith("espada_gemas")) e.getInventory().setResult(null);
    }

    /** Oro gastado en crafteos, para el marcador. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        var inv = e.getInventory();
        int before = gold(inv.getMatrix());
        if (before == 0) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            int spent = before - gold(inv.getMatrix());
            if (spent > 0) plugin.getScoreboards().addGold(p, spent);
        });
    }

    /** En pepitas: lingote = 9, bloque = 81. */
    private int gold(ItemStack[] matrix) {
        int n = 0;
        for (ItemStack it : matrix) {
            if (it == null) continue;
            if (it.getType() == Material.GOLD_NUGGET) n += it.getAmount();
            else if (it.getType() == Material.GOLD_INGOT) n += 9 * it.getAmount();
            else if (it.getType() == Material.GOLD_BLOCK) n += 81 * it.getAmount();
        }
        return n;
    }

    // ------------------------------------------------------------------ uso

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (activate(e.getPlayer(), e.getItem())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (activate(e.getPlayer(), e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    private boolean ready(Player p, String power) {
        long left = cooldowns.getOrDefault(p.getUniqueId() + ":" + power, 0L) - System.currentTimeMillis();
        if (left <= 0) return true;
        p.sendActionBar(Component.text("Recargando: " + (left / 1000 + 1) + " s", NamedTextColor.RED));
        return false;
    }

    private void spend(Player p, String power, int seconds) {
        cooldowns.put(p.getUniqueId() + ":" + power, System.currentTimeMillis() + seconds * 1000L);
    }

    private boolean activate(Player p, ItemStack it) {
        if (plugin.getSpectators().isGhost(p)) return false;
        if (isSword(it)) {
            fly(p);
            return true;
        }
        Gem g = gemOf(it);
        if (g == null) return false;
        if (plugin.getDays().isPaused() || !ready(p, g.name())) return true;
        boolean used = switch (g) {
            case ROJA -> red(p);
            case AMARILLA -> yellow(p);
            case VERDE -> greenMenu(p);
            case AZUL -> blue(p);
            case NARANJA -> orange(p);
        };
        if (used && g != Gem.VERDE) spend(p, g.name(), g.cooldown);
        return true;
    }

    /** Se le puede atacar con un poder. */
    private boolean enemy(Player p, Entity target) {
        if (!(target instanceof LivingEntity le) || le.isDead() || target.equals(p) || summons.contains(target)) return false;
        if (target instanceof ArmorStand) return false;
        if (!(target instanceof Player o)) return true;
        if (plugin.getSpectators().isGhost(o) || plugin.getBarrier().inGrace(o.getUniqueId())) return false;
        if (o.getGameMode() != GameMode.SURVIVAL && o.getGameMode() != GameMode.ADVENTURE) return false;
        GameManager game = plugin.getGame();
        return game.getState() != GameManager.State.RUNNING || (game.isPvpEnabled() && !game.sameTeam(p, o));
    }

    private boolean red(Player p) {
        RayTraceResult r = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), 512,
                FluidCollisionMode.NEVER, true, 0.3, e -> enemy(p, e));
        if (r == null || !(r.getHitEntity() instanceof LivingEntity t)) {
            p.sendActionBar(Component.text("No estás mirando a ningún rival", NamedTextColor.GRAY));
            return false;
        }
        // Vida directa: ignora armadura y encantamientos. El golpe final va por damage() para que cuente la kill.
        double damage = t instanceof Player ? RED_DAMAGE : RED_DAMAGE_MOB;
        double left = t.getHealth() + t.getAbsorptionAmount() - damage;
        if (left > 0) {
            double absorbed = Math.min(t.getAbsorptionAmount(), damage);
            t.setAbsorptionAmount(t.getAbsorptionAmount() - absorbed);
            t.setHealth(Math.max(0.5, t.getHealth() - (damage - absorbed)));
            t.playHurtAnimation(0f);
        } else {
            t.damage(1000, DamageSource.builder(DamageType.MAGIC).withCausingEntity(p).withDirectEntity(p).build());
        }
        Location from = p.getEyeLocation();
        var step = t.getEyeLocation().toVector().subtract(from.toVector());
        int points = (int) Math.min(200, step.length() * 2);
        if (points > 0) step.multiply(1.0 / points);
        for (int i = 1; i <= points; i++) {
            from.add(step);
            from.getWorld().spawnParticle(Particle.DUST, from, 1, new Particle.DustOptions(Color.RED, 1.2f));
        }
        p.getWorld().playSound(t.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 1.4f);
        return true;
    }

    private boolean yellow(Player p) {
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 500, 3, 1.5, 3, 0.08);
        p.getWorld().spawnParticle(Particle.FLASH, p.getLocation().add(0, 1, 0), 3, 0.5, 0.5, 0.5, 0, Color.WHITE);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 400, 0));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 400, 3));
        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 400, 1));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 400, 0));
        for (Entity en : p.getNearbyEntities(10, 6, 10)) {
            if (en instanceof LivingEntity le && enemy(p, en)) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 100, 0));
            }
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1.2f);

        // Mientras dura, los demas tampoco ven la armadura ni lo que lleva en las manos
        new org.bukkit.scheduler.BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                boolean end = t >= 400 || !p.isOnline() || p.isDead();
                Map<EquipmentSlot, ItemStack> look = new HashMap<>();
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                        EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
                    look.put(slot, end ? p.getInventory().getItem(slot) : new ItemStack(Material.AIR));
                }
                for (Player o : p.getWorld().getPlayers()) {
                    if (!o.equals(p)) o.sendEquipmentChange(p, look);
                }
                if (end) cancel();
                t += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
        return true;
    }

    private Player mate(Player p) {
        GameTeam t = plugin.getGame().getTeamOf(p.getUniqueId());
        if (t == null) return null;
        for (UUID id : t.members()) {
            Player m = Bukkit.getPlayer(id);
            if (m != null && !m.equals(p) && plugin.getGame().isAlive(id)) return m;
        }
        return null;
    }

    private boolean greenMenu(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 9, Component.text("Gema verde: ¿a quién curas?"));
        menu.inv.setItem(2, base("golden_apple", Component.text("Curarme", NamedTextColor.GREEN), List.of("4 corazones")));
        Player m = mate(p);
        menu.inv.setItem(6, base(m == null ? "barrier" : "enchanted_golden_apple",
                Component.text(m == null ? "Sin compañero disponible" : "Curar a " + m.getName(), NamedTextColor.GREEN),
                List.of("4 corazones")));
        p.openInventory(menu.inv);
        return true;
    }

    @EventHandler
    public void onMenu(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Player target = e.getRawSlot() == 2 ? p : e.getRawSlot() == 6 ? mate(p) : null;
        // Hay que seguir teniendo la gema en la mano
        if (target == null || gemOf(p.getInventory().getItemInMainHand()) != Gem.VERDE || !ready(p, Gem.VERDE.name())) return;
        var max = target.getAttribute(Attribute.MAX_HEALTH);
        if (max == null || target.isDead()) return;
        target.setHealth(Math.min(max.getValue(), target.getHealth() + HEAL));
        target.getWorld().spawnParticle(Particle.HEART, target.getLocation().add(0, 1.5, 0), 12, 0.5, 0.5, 0.5);
        target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.5f);
        spend(p, Gem.VERDE.name(), Gem.VERDE.cooldown);
        Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
    }

    /** Tres delfines que te siguen 15 s y disparan balas de shulker (dan levitacion). */
    private boolean blue(Player p) {
        List<Dolphin> pod = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Dolphin d = p.getWorld().spawn(p.getLocation().add(0, 2.5, 0), Dolphin.class, e -> {
                e.setAI(false);
                e.setGravity(false);
                e.setInvulnerable(true);
                e.setCollidable(false);
                e.setPersistent(false);
            });
            pod.add(d);
            summons.add(d);
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_DOLPHIN_PLAY, 2f, 1f);
        new org.bukkit.scheduler.BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t >= 300 || !p.isOnline() || p.isDead()) {
                    pod.forEach(d -> { summons.remove(d); d.remove(); });
                    cancel();
                    return;
                }
                for (int i = 0; i < pod.size(); i++) {
                    Dolphin d = pod.get(i);
                    double a = t * 0.05 + i * Math.PI * 2 / 3;
                    Location l = p.getLocation().add(Math.cos(a) * 2.2, 2.5, Math.sin(a) * 2.2);
                    l.setYaw((float) Math.toDegrees(a));
                    d.teleport(l);
                    if (t % 60 != i * 20) continue;
                    LivingEntity target = null;
                    for (Entity en : p.getNearbyEntities(24, 12, 24)) {
                        // Solo jugadores rivales y monstruos, nunca animales
                        if ((en instanceof Player || en instanceof Monster) && enemy(p, en) && p.hasLineOfSight(en)
                                && (target == null || en.getLocation().distanceSquared(l) < target.getLocation().distanceSquared(l))) {
                            target = (LivingEntity) en;
                        }
                    }
                    if (target == null) continue;
                    LivingEntity chosen = target;
                    d.getWorld().spawn(l.clone().add(0, 0.8, 0), ShulkerBullet.class, b -> {
                        b.setShooter(p);
                        b.getPersistentDataContainer().set(bulletKey, PersistentDataType.STRING, p.getUniqueId().toString());
                        b.setTarget(chosen);
                    });
                    d.getWorld().playSound(l, Sound.ENTITY_SHULKER_SHOOT, 1f, 1.2f);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onBulletHit(ProjectileHitEvent e) {
        String owner = e.getEntity().getPersistentDataContainer().get(bulletKey, PersistentDataType.STRING);
        Entity hit = e.getHitEntity();
        if (owner == null || hit == null) return;
        boolean friendly = hit.getUniqueId().toString().equals(owner) || summons.contains(hit);
        if (hit instanceof Player o) {
            GameTeam t = plugin.getGame().getTeamOf(UUID.fromString(owner));
            friendly |= t != null && t == plugin.getGame().getTeamOf(o.getUniqueId());
        }
        if (friendly) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ mini nether

    private boolean orange(Player p) {
        Nether z = new Nether();
        z.owner = p.getUniqueId();
        z.center = p.getLocation().clone();
        z.end = System.currentTimeMillis() + 15_000;
        zones.add(z);
        paint(z);
        z.center.getWorld().playSound(z.center, Sound.BLOCK_PORTAL_TRIGGER, 0.8f, 1.4f);
        return true;
    }

    /** Suelo de Nether solo visual (bloques falsos para cada jugador cercano). */
    private void paint(Nether z) {
        World w = z.center.getWorld();
        List<Location> floor = new ArrayList<>();
        int r = (int) ZONE, cy = z.center.getBlockY();
        for (int x = -r; x <= r; x++) {
            for (int dz = -r; dz <= r; dz++) {
                if (x * x + dz * dz > r * r) continue;
                for (int y = cy + 3; y >= cy - 5; y--) {
                    Block b = w.getBlockAt(z.center.getBlockX() + x, y, z.center.getBlockZ() + dz);
                    if (b.getType().isOccluding()) {
                        floor.add(b.getLocation());
                        break;
                    }
                }
            }
        }
        for (Player o : w.getPlayers()) {
            if (o.getLocation().distanceSquared(z.center) > 64 * 64) continue;
            for (Location l : floor) {
                o.sendBlockChange(l, (random.nextInt(5) == 0 ? Material.MAGMA_BLOCK : Material.CRIMSON_NYLIUM).createBlockData());
            }
            z.painted.put(o.getUniqueId(), floor);
        }
    }

    private void restore(Nether z) {
        for (var e : z.painted.entrySet()) {
            Player o = Bukkit.getPlayer(e.getKey());
            if (o == null || !o.getWorld().equals(z.center.getWorld())) continue;
            for (Location l : e.getValue()) o.sendBlockChange(l, l.getBlock().getBlockData());
        }
    }

    private boolean inside(Nether z, Entity e) {
        if (!e.getWorld().equals(z.center.getWorld())) return false;
        double dx = e.getLocation().getX() - z.center.getX(), dz = e.getLocation().getZ() - z.center.getZ();
        return dx * dx + dz * dz <= ZONE * ZONE && Math.abs(e.getLocation().getY() - z.center.getY()) <= 8;
    }

    private void tickZones() {
        for (Iterator<Nether> it = zones.iterator(); it.hasNext(); ) {
            Nether z = it.next();
            if (System.currentTimeMillis() >= z.end) {
                restore(z);
                it.remove();
                continue;
            }
            z.center.getWorld().spawnParticle(Particle.CRIMSON_SPORE, z.center.clone().add(0, 2, 0), 200, 5, 2, 5, 0);
            Player owner = Bukkit.getPlayer(z.owner);
            if (owner == null) continue;
            for (LivingEntity o : z.center.getWorld().getLivingEntities()) {
                if (!inside(z, o) || !enemy(owner, o)) continue;
                o.setFireTicks(Math.max(o.getFireTicks(), 40));
                if (o instanceof Player victim) victim.setExhaustion(victim.getExhaustion() + 2f);
            }
        }
    }

    /** Anillo de fuego que marca el radio. */
    private void drawRings() {
        for (Nether z : zones) {
            for (int i = 0; i < 90; i++) {
                double a = i * Math.PI * 2 / 90;
                for (double h = 0.3; h < 2.5; h += 1.0) {
                    z.center.getWorld().spawnParticle(Particle.FLAME,
                            z.center.clone().add(Math.cos(a) * ZONE, h, Math.sin(a) * ZONE), 1, 0, 0.1, 0, 0);
                }
            }
        }
    }

    /** Dentro de la zona: el dueño pega x1,5 y el fuego hace x2 a sus rivales. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onZoneDamage(EntityDamageEvent e) {
        for (Nether z : zones) {
            Player owner = Bukkit.getPlayer(z.owner);
            if (owner == null) continue;
            if (e instanceof EntityDamageByEntityEvent by) {
                Object a = by.getDamager();
                if (a instanceof Projectile pr) a = pr.getShooter();
                if (owner.equals(a) && inside(z, owner)) e.setDamage(e.getDamage() * 1.5);
            }
            switch (e.getCause()) {
                case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> {
                    if (inside(z, e.getEntity()) && enemy(owner, e.getEntity())) e.setDamage(e.getDamage() * 2);
                }
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------ vuelo de la espada

    private void fly(Player p) {
        if (flying.containsKey(p.getUniqueId()) || !ready(p, "vuelo")) return;
        spend(p, "vuelo", 60);
        flying.put(p.getUniqueId(), System.currentTimeMillis() + 10_000);
        p.setAllowFlight(true);
        // Primero un salto: en el suelo el cliente apaga el vuelo al instante
        p.setVelocity(p.getVelocity().setY(0.9));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && flying.containsKey(p.getUniqueId())) p.setFlying(true);
        }, 8L);
        p.playSound(p.getLocation(), Sound.ITEM_ELYTRA_FLYING, 0.6f, 1.4f);
    }

    private void land(Player p) {
        if (p == null || plugin.getSpectators().isGhost(p)) return;
        if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
            p.setFlying(false);
            p.setAllowFlight(false);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 160, 0));
        }
    }

    private void tickFlight() {
        for (var it = flying.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && System.currentTimeMillis() < e.getValue()) continue;
            if (p == null) continue;   // se le quita el vuelo cuando vuelva
            land(p);
            it.remove();
        }
    }

    // ------------------------------------------------------------------ las gemas no se pierden

    @EventHandler
    public void onSpawn(ItemSpawnEvent e) {
        ItemStack it = e.getEntity().getItemStack();
        if (gemOf(it) == null && data(it, ingotKey) == null && !isSword(it)) return;
        e.getEntity().setInvulnerable(true);
        e.getEntity().setUnlimitedLifetime(true);
        e.getEntity().setGlowing(true);
    }

    /** Solo el vacio puede destruir una gema: se descuenta del marcador. */
    @EventHandler
    public void onRemove(EntityRemoveEvent e) {
        if (e.getCause() != EntityRemoveEvent.Cause.OUT_OF_WORLD || !(e.getEntity() instanceof Item item)) return;
        ItemStack it = item.getItemStack();
        if (gemOf(it) != null) destroyed.add(gemOf(it).name());
        String pair = data(it, ingotKey);
        if (pair != null) destroyed.addAll(Arrays.asList(pair.split(",")));
        if (isSword(it)) for (Gem g : Gem.values()) destroyed.add(g.name());
        save();
    }

    // ------------------------------------------------------------------ persistencia

    private File file() {
        return new File(plugin.getDataFolder(), "gems.yml");
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("destroyed", new ArrayList<>(destroyed));
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar gems.yml: " + ex.getMessage());
        }
    }

    private void load() {
        if (file().exists()) destroyed.addAll(YamlConfiguration.loadConfiguration(file()).getStringList("destroyed"));
    }
}
