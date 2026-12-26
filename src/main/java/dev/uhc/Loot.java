package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Materiales que sueltan los mobs custom, sus recetas y sus efectos:
 * pluma explosiva (flecha dirigida), piel de rana (flecha de paralisis), resina de jungla,
 * vara de wither (combustible de pociones de un solo uso), mega pocion (flechas de mega veneno)
 * y escamas de phantom (amortiguan caidas).
 */
public class Loot implements Listener {

    // Materiales (drops)
    public static final String FEATHER = "pluma_explosiva";
    public static final String SKIN = "piel_rana";
    public static final String RESIN = "resina_jungla";
    public static final String ROD = "vara_wither";
    public static final String MEGA_POTION = "mega_pocion";
    public static final String SCALE = "escama_phantom";
    // Objetos fabricados
    public static final String HOMING_ARROW = "flecha_dirigida";
    public static final String PARALYSIS_ARROW = "flecha_paralisis";
    public static final String MEGA_ARROW = "flecha_mega_veneno";
    public static final String RESIN_SWORD = "espada_resina";
    public static final String PADDED = "amortiguado";

    public static final List<String> IDS = List.of(FEATHER, SKIN, RESIN, ROD, MEGA_POTION, SCALE,
            HOMING_ARROW, PARALYSIS_ARROW, MEGA_ARROW, RESIN_SWORD);

    private final UHCPlugin plugin;
    private final NamespacedKey lootKey;
    private final NamespacedKey arrowKey;
    private final NamespacedKey heldKey;
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();

    public Loot(UHCPlugin plugin) {
        this.plugin = plugin;
        this.lootKey = new NamespacedKey(plugin, "uhc_loot");
        this.arrowKey = new NamespacedKey(plugin, "uhc_arrow");
        this.heldKey = new NamespacedKey(plugin, "resin_held");
        registerRecipes();
        registerBrewingFuelHook();
        // Resina en la mano: pierde vida maxima mientras la sujetas
        Bukkit.getScheduler().runTaskTimer(plugin, this::resinTick, 20L, 10L);
    }

    // ================================================================== items

    public String idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(lootKey, PersistentDataType.STRING);
    }

    public boolean isLoot(ItemStack it, String id) {
        return id.equals(idOf(it));
    }

    public ItemStack create(String id, int amount) {
        ItemStack it;
        switch (id) {
            case FEATHER:
                it = make(Material.FEATHER, id, "Pluma explosiva", NamedTextColor.RED, "explosive_feather",
                        "Crafteala como una flecha para hacerla", "una flecha dirigida.");
                break;
            case SKIN:
                it = make(Material.RABBIT_HIDE, id, "Piel de rana", NamedTextColor.GREEN, "frog_skin",
                        "Combinala con flechas para hacerlas", "venenosas y paralizantes.");
                break;
            case RESIN:
                it = make(Material.RESIN_CLUMP, id, "Resina de jungla", NamedTextColor.GOLD, "jungle_resin",
                        "Sujetarla te quita 2 corazones.", "Crafteala con una espada de hierro.");
                break;
            case ROD:
                it = make(Material.BLAZE_POWDER, id, "Vara de wither", NamedTextColor.DARK_GRAY, "wither_rod",
                        "Combustible de alquimia de un solo uso.");
                break;
            case MEGA_POTION:
                it = make(Material.POTION, id, "Mega poción", NamedTextColor.DARK_GREEN, "mega_potion",
                        "Combinala con 7 flechas (o un arco)", "para hacer flechas de mega veneno.");
                if (it.getItemMeta() instanceof PotionMeta pm) {
                    pm.setColor(Color.fromRGB(0x3E6B1E));
                    it.setItemMeta(pm);
                }
                break;
            case SCALE:
                it = make(Material.PHANTOM_MEMBRANE, id, "Escama de phantom de jungla", NamedTextColor.DARK_AQUA, "phantom_scale",
                        "Combinala con una pechera para", "amortiguar el daño de caída.");
                break;
            case HOMING_ARROW:
                it = make(Material.ARROW, id, "Flecha dirigida", NamedTextColor.RED, "homing_arrow",
                        "Persigue al objetivo más cercano.");
                break;
            case PARALYSIS_ARROW:
                it = make(Material.ARROW, id, "Flecha de parálisis", NamedTextColor.GREEN, "paralysis_arrow",
                        "Envenena y paraliza al impactar.");
                break;
            case MEGA_ARROW:
                it = make(Material.ARROW, id, "Flecha de mega veneno", NamedTextColor.DARK_GREEN, "mega_arrow",
                        "Veneno V durante 2 segundos.");
                break;
            case RESIN_SWORD:
                it = make(Material.IRON_SWORD, id, "Espada de resina", NamedTextColor.GOLD, "resin_sword",
                        "Cada golpe quita medio corazón", "de vida máxima durante 60 s.");
                break;
            default:
                return null;
        }
        it.setAmount(Math.max(1, amount));
        return it;
    }

    private ItemStack make(Material m, String id, String name, NamedTextColor color, String model, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(l);
        meta.getPersistentDataContainer().set(lootKey, PersistentDataType.STRING, id);
        Models.apply(plugin, meta, model);
        it.setItemMeta(meta);
        return it;
    }

    private double cfg(String name, double def) {
        return plugin.getConfig().getDouble("loot." + name, def);
    }

    // ================================================================== recetas

    private NamespacedKey recipeKey(String name) {
        NamespacedKey k = new NamespacedKey(plugin, name);
        Bukkit.removeRecipe(k);
        recipeKeys.add(k);
        return k;
    }

    private RecipeChoice.ExactChoice exact(String id) {
        return new RecipeChoice.ExactChoice(create(id, 1));
    }

    private void registerRecipes() {
        // Flechas dirigidas: como una flecha normal pero con pluma explosiva
        ShapedRecipe homing = new ShapedRecipe(recipeKey("flecha_dirigida"), create(HOMING_ARROW, 4));
        homing.shape("F", "S", "P");
        homing.setIngredient('F', Material.FLINT);
        homing.setIngredient('S', Material.STICK);
        homing.setIngredient('P', exact(FEATHER));
        Bukkit.addRecipe(homing);

        // Flechas de paralisis: 4 flechas + piel de rana
        ShapelessRecipe par = new ShapelessRecipe(recipeKey("flecha_paralisis"), create(PARALYSIS_ARROW, 4));
        for (int i = 0; i < 4; i++) par.addIngredient(new RecipeChoice.ExactChoice(new ItemStack(Material.ARROW)));
        par.addIngredient(exact(SKIN));
        Bukkit.addRecipe(par);

        // Flechas de mega veneno: 7 flechas + mega pocion, o un arco + mega pocion
        ShapelessRecipe mega = new ShapelessRecipe(recipeKey("flecha_mega_veneno"), create(MEGA_ARROW, 7));
        for (int i = 0; i < 7; i++) mega.addIngredient(new RecipeChoice.ExactChoice(new ItemStack(Material.ARROW)));
        mega.addIngredient(exact(MEGA_POTION));
        Bukkit.addRecipe(mega);

        ShapelessRecipe megaBow = new ShapelessRecipe(recipeKey("flecha_mega_veneno_arco"), create(MEGA_ARROW, 7));
        megaBow.addIngredient(Material.BOW);
        megaBow.addIngredient(exact(MEGA_POTION));
        Bukkit.addRecipe(megaBow);

        // Espada de resina: espada de hierro y resina en diagonal
        ShapedRecipe sword = new ShapedRecipe(recipeKey("espada_resina"), create(RESIN_SWORD, 1));
        sword.shape("R ", " S");
        sword.setIngredient('R', exact(RESIN));
        sword.setIngredient('S', Material.IRON_SWORD);
        Bukkit.addRecipe(sword);

        // Pechera amortiguada: cualquier pechera + escama de phantom
        ShapelessRecipe pad = new ShapelessRecipe(recipeKey("pechera_amortiguada"), new ItemStack(Material.LEATHER_CHESTPLATE));
        pad.addIngredient(new RecipeChoice.MaterialChoice(Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE,
                Material.IRON_CHESTPLATE, Material.GOLDEN_CHESTPLATE, Material.DIAMOND_CHESTPLATE, Material.NETHERITE_CHESTPLATE));
        pad.addIngredient(exact(SCALE));
        Bukkit.addRecipe(pad);
    }

    public void unregisterRecipes() {
        for (NamespacedKey k : recipeKeys) Bukkit.removeRecipe(k);
        recipeKeys.clear();
    }

    /** Resultados que dependen del item usado (espada y pechera conservan encantamientos y desgaste). */
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        if (!(r instanceof Keyed kr)) return;
        CraftingInventory inv = e.getInventory();
        NamespacedKey k = kr.getKey();

        if (k.getNamespace().equals(plugin.getName().toLowerCase()) || k.getNamespace().equals("uhcalcantarillas")) {
            if (k.getKey().equals("espada_resina")) {
                ItemStack base = firstOf(inv, Material.IRON_SWORD);
                if (base == null) { inv.setResult(null); return; }
                ItemStack res = base.clone();
                ItemMeta meta = res.getItemMeta();
                ItemMeta tmpl = create(RESIN_SWORD, 1).getItemMeta();
                meta.displayName(tmpl.displayName());
                meta.lore(tmpl.lore());
                meta.getPersistentDataContainer().set(lootKey, PersistentDataType.STRING, RESIN_SWORD);
                Models.apply(plugin, meta, "resin_sword");
                res.setItemMeta(meta);
                inv.setResult(res);
            } else if (k.getKey().equals("pechera_amortiguada")) {
                ItemStack base = null;
                for (ItemStack it : inv.getMatrix()) {
                    if (it != null && it.getType().name().endsWith("_CHESTPLATE")) base = it;
                }
                if (base == null || isLoot(base, PADDED)) { inv.setResult(null); return; }
                ItemStack res = base.clone();
                res.setAmount(1);
                ItemMeta meta = res.getItemMeta();
                List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                lore.add(Component.text("Amortigua las caídas", NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                meta.getPersistentDataContainer().set(lootKey, PersistentDataType.STRING, PADDED);
                res.setItemMeta(meta);
                inv.setResult(res);
            }
            return;
        }

        // Recetas vanilla: la pluma explosiva da flechas dirigidas, el resto de materiales custom no valen
        boolean hasLoot = false;
        boolean hasFeather = false;
        for (ItemStack it : inv.getMatrix()) {
            String id = idOf(it);
            if (id == null) continue;
            if (IDS.contains(id) && !id.equals(HOMING_ARROW) && !id.equals(PARALYSIS_ARROW) && !id.equals(MEGA_ARROW)
                    && !id.equals(RESIN_SWORD)) hasLoot = true;
            if (id.equals(FEATHER)) hasFeather = true;
        }
        if (!hasLoot) return;
        if (hasFeather && k.equals(NamespacedKey.minecraft("arrow"))) {
            inv.setResult(create(HOMING_ARROW, 4));
        } else {
            inv.setResult(null);
        }
    }

    private ItemStack firstOf(CraftingInventory inv, Material m) {
        for (ItemStack it : inv.getMatrix()) {
            if (it != null && it.getType() == m) return it;
        }
        return null;
    }

    // ================================================================== drops

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        String id = plugin.getMobs().idOf(e.getEntity());
        if (id == null) return;
        List<ItemStack> d = e.getDrops();
        switch (id) {
            case CustomMobs.TALL_ZOMBIE:
                d.add(new ItemStack(Material.ROTTEN_FLESH, (int) cfg("zombie-flesh", 16)));
                break;
            case CustomMobs.KAMIKAZE_PARROT:
                d.add(new ItemStack(Material.GUNPOWDER, (int) cfg("parrot-gunpowder", 2)));
                d.add(create(FEATHER, (int) cfg("parrot-feather", 1)));
                break;
            case CustomMobs.POISON_FROG:
                d.add(create(SKIN, (int) cfg("frog-skin", 1)));
                break;
            case CustomMobs.JUNGLE_CREAKING:
                d.add(create(RESIN, (int) cfg("creaking-resin", 3)));
                break;
            case CustomMobs.WITHER_BLAZE:
                d.add(create(ROD, (int) cfg("wither-rod", 1)));
                break;
            case CustomMobs.MEGA_CREEPER:
                d.add(create(MEGA_POTION, (int) cfg("mega-potion", 1)));
                break;
            case CustomMobs.JUNGLE_PHANTOM:
                d.add(create(SCALE, (int) cfg("phantom-scale", 2)));
                break;
            default:
                break;
        }
    }

    // ================================================================== resina

    /** Sujetar resina: -2 corazones de vida maxima mientras este en la mano. */
    private void resinTick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
            if (mh == null) continue;
            boolean holding = isLoot(p.getInventory().getItemInMainHand(), RESIN)
                    || isLoot(p.getInventory().getItemInOffHand(), RESIN);
            boolean has = mh.getModifier(heldKey) != null;
            if (holding && !has) {
                mh.addTransientModifier(new AttributeModifier(heldKey, -cfg("resin-held-penalty", 4.0),
                        AttributeModifier.Operation.ADD_NUMBER));
            } else if (!holding && has) {
                mh.removeModifier(heldKey);
            }
        }
    }

    /** La espada de resina quita medio corazon de vida maxima al rival durante 60 s por golpe. */
    @EventHandler(ignoreCancelled = true)
    public void onSwordHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (!isLoot(p.getInventory().getItemInMainHand(), RESIN_SWORD)) return;
        if (!(e.getEntity() instanceof LivingEntity v)) return;
        AttributeInstance mh = v.getAttribute(Attribute.MAX_HEALTH);
        if (mh == null) return;
        double pen = cfg("resin-sword-penalty", 1.0);
        if (mh.getValue() - pen < 2.0) return; // siempre le queda al menos 1 corazon
        NamespacedKey k = new NamespacedKey(plugin, "resin_" + UUID.randomUUID().toString().replace("-", ""));
        mh.addTransientModifier(new AttributeModifier(k, -pen, AttributeModifier.Operation.ADD_NUMBER));
        long ticks = (long) (cfg("resin-sword-seconds", 60) * 20);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            AttributeInstance a = v.getAttribute(Attribute.MAX_HEALTH);
            if (a != null) a.removeModifier(k);
        }, ticks);
    }

    // ================================================================== amortiguacion

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(e.getEntity() instanceof Player p)) return;
        if (!isLoot(p.getInventory().getChestplate(), PADDED)) return;
        e.setDamage(e.getDamage() * (1.0 - cfg("fall-reduction", 0.5)));
    }

    // ================================================================== flechas especiales

    @EventHandler
    public void onShoot(EntityShootBowEvent e) {
        String id = idOf(e.getConsumable());
        if (id == null) return;
        if (!id.equals(HOMING_ARROW) && !id.equals(PARALYSIS_ARROW) && !id.equals(MEGA_ARROW)) return;
        Entity proj = e.getProjectile();
        proj.getPersistentDataContainer().set(arrowKey, PersistentDataType.STRING, id);
        if (id.equals(HOMING_ARROW) && proj instanceof Projectile pr) startHoming(pr, e.getEntity());
    }

    @EventHandler
    public void onArrowHit(ProjectileHitEvent e) {
        String id = e.getEntity().getPersistentDataContainer().get(arrowKey, PersistentDataType.STRING);
        if (id == null || !(e.getHitEntity() instanceof LivingEntity v)) return;
        if (id.equals(PARALYSIS_ARROW)) {
            int t = (int) cfg("paralysis-ticks", 60);
            v.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, t, 6));
            v.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, t, 3));
            v.addPotionEffect(new PotionEffect(PotionEffectType.POISON, t, 0));
        } else if (id.equals(MEGA_ARROW)) {
            v.addPotionEffect(new PotionEffect(PotionEffectType.POISON,
                    (int) cfg("mega-poison-ticks", 40), (int) cfg("mega-poison-amplifier", 4)));
        }
    }

    private void startHoming(Projectile arrow, ProjectileSource shooter) {
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!arrow.isValid() || arrow.isOnGround() || t++ > 120
                        || (arrow instanceof AbstractArrow aa && aa.isInBlock())) {
                    cancel();
                    return;
                }
                LivingEntity target = findTarget(arrow, shooter);
                if (target == null) return;
                Vector v = arrow.getVelocity();
                double sp = v.length();
                if (sp < 0.1) return;
                Vector want = target.getEyeLocation().toVector().subtract(arrow.getLocation().toVector()).normalize();
                Vector nv = v.clone().normalize().multiply(0.7).add(want.multiply(0.3)).normalize().multiply(sp);
                arrow.setVelocity(nv);
            }
        }.runTaskTimer(plugin, 2L, 1L);
    }

    private LivingEntity findTarget(Projectile arrow, ProjectileSource shooter) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (Entity en : arrow.getNearbyEntities(20, 20, 20)) {
            if (!(en instanceof LivingEntity le) || !le.isValid()) continue;
            if (en.equals(shooter)) continue;
            boolean ok = false;
            if (le instanceof Player pl) {
                ok = (pl.getGameMode() == org.bukkit.GameMode.SURVIVAL || pl.getGameMode() == org.bukkit.GameMode.ADVENTURE)
                        && !plugin.getSpectators().isGhost(pl);
            } else if (le instanceof Mob) {
                ok = true;
            }
            if (!ok) continue;
            double d = le.getLocation().distanceSquared(arrow.getLocation());
            if (d < bd) {
                bd = d;
                best = le;
            }
        }
        return best;
    }

    // ================================================================== vara de wither: combustible de un solo uso

    @SuppressWarnings("unchecked")
    private void registerBrewingFuelHook() {
        Class<?> cls = null;
        String[] names = {"org.bukkit.event.inventory.BrewingStandFuelEvent",
                "io.papermc.paper.event.block.BrewingStandFuelEvent",
                "org.bukkit.event.block.BrewingStandFuelEvent"};
        for (String n : names) {
            try {
                cls = Class.forName(n);
                break;
            } catch (ClassNotFoundException ignored) {
                // probar el siguiente
            }
        }
        if (cls == null || !Event.class.isAssignableFrom(cls)) {
            plugin.getLogger().warning("No se encontro BrewingStandFuelEvent: la vara de wither funcionara como polvo de blaze normal.");
            return;
        }
        final Class<? extends Event> evCls = (Class<? extends Event>) cls;
        Bukkit.getPluginManager().registerEvent(evCls, this, EventPriority.NORMAL, (listener, event) -> {
            if (!evCls.isInstance(event)) return;
            try {
                Object fuel = evCls.getMethod("getFuel").invoke(event);
                if (fuel instanceof ItemStack is && isLoot(is, ROD)) {
                    evCls.getMethod("setFuelPower", int.class).invoke(event, 1);
                }
            } catch (Exception ex) {
                plugin.getLogger().warning("Error en el combustible de la vara de wither: " + ex.getMessage());
            }
        }, plugin);
    }

    // ================================================================== resource pack

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        String url = plugin.getConfig().getString("resource-pack.url", "");
        if (url == null || url.isBlank()) return;
        String sha1 = plugin.getConfig().getString("resource-pack.sha1", "");
        boolean force = plugin.getConfig().getBoolean("resource-pack.force", true);
        e.getPlayer().setResourcePack(url, sha1 == null ? "" : sha1, force);
    }
}
