package dev.uhc;

import com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Espectador propio de los muertos. No usa el modo espectador vanilla porque en el no se pueden
 * poner objetos en la barra: aventura + vuelo + invisible + sin interaccion.
 */
public class Spectators implements Listener {

    private static final int HEADS_PER_PAGE = 7;
    private static final int SLOT_MORE = 7;
    private static final int SLOT_EXIT = 8;

    private final UHCPlugin plugin;
    private final NamespacedKey ghostKey;
    private final NamespacedKey actionKey;
    private final Map<UUID, Integer> page = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<UUID, Long> exitAsked = new HashMap<>();
    private final Random random = new Random();

    public Spectators(UHCPlugin plugin) {
        this.plugin = plugin;
        this.ghostKey = new NamespacedKey(plugin, "ghost");
        this.actionKey = new NamespacedKey(plugin, "ghost_action");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (isGhost(p)) refresh(p);
            }
        }, 40L, 40L);
    }

    public boolean isGhost(Player p) {
        return p.getPersistentDataContainer().has(ghostKey, PersistentDataType.BYTE);
    }

    public void apply(Player p) {
        if (!p.isOnline() || p.isDead()) return;
        p.getPersistentDataContainer().set(ghostKey, PersistentDataType.BYTE, (byte) 1);
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        for (var e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setInvisible(true);
        p.setInvulnerable(true);
        p.setCollidable(false);
        p.setCanPickupItems(false);
        p.setAffectsSpawning(false);
        p.setSleepingIgnored(true);
        p.setFireTicks(0);
        p.setFoodLevel(20);
        plugin.getGame().setLocatorBarHidden(p, true);
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.equals(p)) o.hidePlayer(plugin, p);
        }
        refresh(p);
    }

    public void remove(Player p) {
        if (!isGhost(p)) return;
        p.getPersistentDataContainer().remove(ghostKey);
        p.getInventory().clear();
        p.setFlying(false);
        p.setAllowFlight(false);
        p.setInvisible(false);
        p.setInvulnerable(false);
        p.setCollidable(true);
        p.setCanPickupItems(true);
        p.setAffectsSpawning(true);
        p.setSleepingIgnored(false);
        p.setFallDistance(0f);
        for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(plugin, p);
        page.remove(p.getUniqueId());
    }

    /** Companero vivo y conectado, si lo hay. */
    public Player aliveMate(Player p) {
        GameTeam t = plugin.getGame().getTeamOf(p.getUniqueId());
        if (t == null) return null;
        List<Player> mates = aliveOnline(t);
        return mates.isEmpty() ? null : mates.get(0);
    }

    private List<Player> aliveOnline(GameTeam t) {
        List<Player> out = new ArrayList<>();
        for (UUID id : t.members()) {
            Player m = Bukkit.getPlayer(id);
            if (m != null && plugin.getGame().isAlive(id)) out.add(m);
        }
        return out;
    }

    /** Equipos con alguien vivo y conectado; el propio primero. */
    private List<GameTeam> teamsFor(Player p) {
        List<GameTeam> out = new ArrayList<>();
        GameTeam own = plugin.getGame().getTeamOf(p.getUniqueId());
        for (GameTeam t : plugin.getGame().getTeams()) {
            if (aliveOnline(t).isEmpty()) continue;
            if (t == own) out.add(0, t);
            else out.add(t);
        }
        return out;
    }

    private void refresh(Player p) {
        List<GameTeam> teams = teamsFor(p);
        int pages = Math.max(1, (teams.size() + HEADS_PER_PAGE - 1) / HEADS_PER_PAGE);
        int current = page.getOrDefault(p.getUniqueId(), 0) % pages;
        GameTeam own = plugin.getGame().getTeamOf(p.getUniqueId());
        for (int slot = 0; slot < HEADS_PER_PAGE; slot++) {
            int i = current * HEADS_PER_PAGE + slot;
            ItemStack wanted = i < teams.size() ? head(teams.get(i), teams.get(i) == own) : null;
            put(p, slot, wanted);
        }
        put(p, SLOT_MORE, pages > 1
                ? item(Material.ARROW, "more", "Más equipos (" + (current + 1) + "/" + pages + ")", NamedTextColor.YELLOW) : null);
        put(p, SLOT_EXIT, item(Material.BARRIER, "exit", "Salir del servidor (2 clics)", NamedTextColor.RED));
    }

    private void put(Player p, int slot, ItemStack wanted) {
        ItemStack now = p.getInventory().getItem(slot);
        if (wanted == null) {
            if (now != null) p.getInventory().setItem(slot, null);
        } else if (now == null || !wanted.isSimilar(now)) {
            p.getInventory().setItem(slot, wanted);
        }
    }

    private ItemStack head(GameTeam t, boolean own) {
        List<Player> members = aliveOnline(t);
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta m = (SkullMeta) it.getItemMeta();
        m.setOwningPlayer(members.get(0));
        TextColor color = t.color();
        m.displayName(Component.text(own ? "Tu compañero (" + t.name() + ")" : t.name(), color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (Player member : members) {
            lore.add(Component.text(member.getName(), NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.text("Clic para ir a verlos", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        m.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "team:" + t.index());
        it.setItemMeta(m);
        return it;
    }

    private ItemStack item(Material material, String action, String name, NamedTextColor color) {
        ItemStack it = new ItemStack(material);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        m.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        it.setItemMeta(m);
        return it;
    }

    private void use(Player p, ItemStack it) {
        if (it == null || !it.hasItemMeta()) return;
        String action = it.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        long now = System.currentTimeMillis();
        if (now - lastClick.getOrDefault(p.getUniqueId(), 0L) < 400) return;
        lastClick.put(p.getUniqueId(), now);

        if (action.equals("more")) {
            page.merge(p.getUniqueId(), 1, Integer::sum);
            refresh(p);
        } else if (action.equals("exit")) {
            if (now - exitAsked.getOrDefault(p.getUniqueId(), 0L) < 4000) {
                p.kick(Component.text("Has salido del UHC. ¡Gracias por jugar!", NamedTextColor.GOLD));
            } else {
                exitAsked.put(p.getUniqueId(), now);
                p.sendMessage(UHCPlugin.msg("Haz clic otra vez para salir del servidor.", NamedTextColor.YELLOW));
            }
        } else if (action.startsWith("team:")) {
            int index = Integer.parseInt(action.substring(5));
            for (GameTeam t : plugin.getGame().getTeams()) {
                if (t.index() != index) continue;
                List<Player> members = aliveOnline(t);
                if (members.isEmpty()) return;
                Player target = members.get(random.nextInt(members.size()));
                p.teleportAsync(target.getLocation().add(0, 2, 0)).thenAccept(ok -> {
                    if (!ok || !isGhost(p)) return;
                    p.setFlying(true);
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.2f);
                });
                return;
            }
        }
    }

    // ------------------------------------------------------------------ uso de la barra

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!isGhost(e.getPlayer())) return;
        e.setCancelled(true);
        if (e.getAction() != Action.PHYSICAL) use(e.getPlayer(), e.getItem());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!isGhost(e.getPlayer())) return;
        e.setCancelled(true);
        use(e.getPlayer(), e.getPlayer().getInventory().getItemInMainHand());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInventory(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !isGhost(p)) return;
        e.setCancelled(true);
        use(p, e.getCurrentItem());
    }

    // ------------------------------------------------------------------ no puede tocar nada

    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (isGhost(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { if (isGhost(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onBreak(BlockBreakEvent e) { if (isGhost(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (isGhost(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onXp(PlayerPickupExperienceEvent e) { if (isGhost(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onAttack(EntityDamageByEntityEvent e) {
        Object a = e.getDamager();
        if (a instanceof Projectile pr) a = pr.getShooter();
        if (a instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onTarget(EntityTargetEvent e) {
        if (e.getTarget() instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onProjectile(ProjectileHitEvent e) {
        if (e.getHitEntity() instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onEffect(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p && isGhost(p) && e.getNewEffect() != null) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && isGhost(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (isGhost(e.getPlayer())) e.getDrops().clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.equals(e.getPlayer()) && isGhost(o)) e.getPlayer().hidePlayer(plugin, o);
        }
    }
}
