package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Cabezas, comida dorada y revividor. */
public class ItemListener implements Listener {

    private final UHCPlugin plugin;

    public ItemListener(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    private CustomItems items() {
        return plugin.getItems();
    }

    private static class ReviveHolder implements InventoryHolder {
        Inventory inv;
        final List<UUID> targets = new ArrayList<>();

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    // ------------------------------------------------------------------ cabeza al morir

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        GameManager g = plugin.getGame();
        Player p = e.getPlayer();
        if (g.getState() == GameManager.State.RUNNING && g.isInGame(p.getUniqueId())) {
            e.getDrops().add(items().playerHead(p));
        }
    }

    // ------------------------------------------------------------------ crafteo

    /** Evita fabricar una cabeza dorada a partir de otro item custom (cabeza dorada). */
    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        CraftingInventory inv = e.getInventory();
        String resultId = items().idOf(inv.getResult());
        if (!CustomItems.GOLDEN_HEAD.equals(resultId)) return;
        for (ItemStack it : inv.getMatrix()) {
            if (items().idOf(it) != null) {
                inv.setResult(null);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ uso de items

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() == null) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        String id = items().idOf(e.getItem());
        if (id == null) return;

        Player p = e.getPlayer();
        if (e.getHand() == EquipmentSlot.OFF_HAND && items().idOf(p.getInventory().getItemInMainHand()) != null) return;
        // Si se hace clic en un bloque interactivo (cofre, puerta...), se usa el bloque y no el item (agachado fuerza el item)
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && !p.isSneaking()
                && e.getClickedBlock().getType().isInteractable()) return;

        if (id.equals(CustomItems.GOLDEN_HEAD)) {
            e.setUseItemInHand(Event.Result.DENY);
            consumeOne(p, e.getHand());
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 10, 1));
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 120, 0));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_BURP, 1f, 1f);
        } else if (id.equals(CustomItems.REVIVER)) {
            e.setUseItemInHand(Event.Result.DENY);
            useReviver(p);
        }
    }

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent e) {
        String id = items().idOf(e.getItem());
        if (id == null) return;
        Player p = e.getPlayer();

        switch (id) {
            case CustomItems.NUGGET_APPLE -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 6, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 60, 0));
            }
            case CustomItems.GOLDEN_BREAD -> Bukkit.getScheduler().runTask(plugin, () -> {
                heal(p, 4);
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 5, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION, 20 * 5, 1));
            });
            case CustomItems.GOLDEN_FLESH -> Bukkit.getScheduler().runTask(plugin, () -> {
                heal(p, 12);
                p.setFoodLevel(Math.max(0, p.getFoodLevel() - 10));
                p.setSaturation(0f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 20 * 10, 0));
            });
            default -> { }
        }
    }

    private void heal(Player p, double amount) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        double cap = max != null ? max.getValue() : 20.0;
        p.setHealth(Math.min(cap, p.getHealth() + amount));
    }

    private void consumeOne(Player p, EquipmentSlot hand) {
        PlayerInventory inv = p.getInventory();
        ItemStack stack = hand == EquipmentSlot.OFF_HAND ? inv.getItemInOffHand() : inv.getItemInMainHand();
        ItemStack next = null;
        if (stack.getAmount() > 1) {
            next = stack.clone();
            next.setAmount(stack.getAmount() - 1);
        }
        if (hand == EquipmentSlot.OFF_HAND) inv.setItemInOffHand(next);
        else inv.setItemInMainHand(next);
    }

    // ------------------------------------------------------------------ revividor

    private void useReviver(Player p) {
        GameManager g = plugin.getGame();
        UUID id = p.getUniqueId();
        if (g.getState() != GameManager.State.RUNNING || !g.isInGame(id) || !g.isAlive(id)) {
            p.sendMessage(UHCPlugin.msg("El revividor solo funciona con la partida en curso y estando vivo.", NamedTextColor.RED));
            return;
        }
        GameTeam team = g.getTeamOf(id);
        List<UUID> dead = new ArrayList<>();
        boolean offlineDead = false;
        for (UUID m : team.members()) {
            if (m.equals(id) || g.isAlive(m)) continue;
            if (Bukkit.getPlayer(m) != null) dead.add(m);
            else offlineDead = true;
        }
        if (dead.isEmpty()) {
            p.sendMessage(UHCPlugin.msg(offlineDead
                            ? "Tu compañero caído debe estar conectado para poder revivirlo."
                            : "No tienes compañeros caídos.",
                    NamedTextColor.RED));
            return;
        }
        if (dead.size() == 1) {
            doRevive(p, dead.get(0));
            return;
        }

        ReviveHolder h = new ReviveHolder();
        int size = ((dead.size() - 1) / 9 + 1) * 9;
        h.inv = Bukkit.createInventory(h, size, Component.text("¿A quién reviviste?"));
        for (UUID m : dead) {
            h.targets.add(m);
            ItemStack head = items().playerHead(Bukkit.getOfflinePlayer(m));
            ItemMeta meta = head.getItemMeta();
            meta.displayName(Component.text(g.getName(m), NamedTextColor.GREEN, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            head.setItemMeta(meta);
            h.inv.addItem(head);
        }
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onReviveClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof ReviveHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= h.targets.size()) return;
        UUID target = h.targets.get(slot);
        p.closeInventory();
        doRevive(p, target);
    }

    @EventHandler
    public void onReviveDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof ReviveHolder) e.setCancelled(true);
    }

    private void doRevive(Player reviver, UUID target) {
        if (!removeOne(reviver, CustomItems.REVIVER)) {
            reviver.sendMessage(UHCPlugin.msg("No tienes un revividor.", NamedTextColor.RED));
            return;
        }
        if (!plugin.getGame().revive(target, reviver.getLocation())) {
            reviver.getInventory().addItem(items().reviver());
            reviver.sendMessage(UHCPlugin.msg("No se ha podido revivir a ese jugador.", NamedTextColor.RED));
        }
    }

    private boolean removeOne(Player p, String id) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || !id.equals(items().idOf(it))) continue;
            if (it.getAmount() > 1) {
                ItemStack next = it.clone();
                next.setAmount(it.getAmount() - 1);
                inv.setItem(i, next);
            } else {
                inv.setItem(i, null);
            }
            return true;
        }
        return false;
    }
}
