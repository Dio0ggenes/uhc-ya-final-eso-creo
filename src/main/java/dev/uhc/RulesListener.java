package dev.uhc;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.meta.Damageable;

/** Reglas del UHC: sin maza ni lanza, Nether cerrado y escudos nerfeados. */
public class RulesListener implements Listener {

    private final UHCPlugin plugin;

    public RulesListener(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ maza y lanza

    private boolean banOn() {
        return plugin.getConfig().getBoolean("ban-mace-spear", true);
    }

    private boolean banned(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.equals("MACE") || n.contains("SPEAR");
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        if (!banOn()) return;
        ItemStack r = e.getInventory().getResult();
        if (r != null && banned(r.getType())) e.getInventory().setResult(null);
    }

    @EventHandler
    public void onSmith(PrepareSmithingEvent e) {
        if (!banOn()) return;
        SmithingInventory inv = e.getInventory();
        ItemStack r = inv.getResult();
        if (r != null && banned(r.getType())) inv.setResult(null);
    }

    @EventHandler
    public void onLoot(LootGenerateEvent e) {
        if (!banOn()) return;
        e.getLoot().removeIf(i -> i != null && banned(i.getType()));
    }

    @EventHandler
    public void onMobDrops(EntityDeathEvent e) {
        if (!banOn()) return;
        e.getDrops().removeIf(i -> i != null && banned(i.getType()));
    }

    @EventHandler
    public void onItemSpawn(ItemSpawnEvent e) {
        if (!banOn()) return;
        if (banned(e.getEntity().getItemStack().getType())) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!banOn()) return;
        if (e.getEntity() instanceof Player && banned(e.getItem().getItemStack().getType())) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ Nether cerrado

    private boolean netherClosed() {
        return plugin.getConfig().getBoolean("block-nether", true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (!netherClosed()) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(UHCPlugin.msg("El Nether está cerrado en este UHC.", NamedTextColor.RED));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortalCreate(PortalCreateEvent e) {
        if (!netherClosed()) return;
        PortalCreateEvent.CreateReason r = e.getReason();
        if (r == PortalCreateEvent.CreateReason.FIRE || r == PortalCreateEvent.CreateReason.NETHER_PAIR) {
            e.setCancelled(true);
            if (e.getEntity() instanceof Player p) {
                p.sendMessage(UHCPlugin.msg("El portal se desmorona: el Nether está cerrado.", NamedTextColor.RED));
            }
        }
    }

    // ------------------------------------------------------------------ escudos nerfeados

    /**
     * Si el escudo ha bloqueado todo el golpe, una parte del dano se cuela igualmente
     * y el escudo se desgasta mas. Valores en config.yml (seccion shield).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShield(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!plugin.getConfig().getBoolean("shield.enabled", true)) return;
        if (plugin.getGame().getState() != GameManager.State.RUNNING) return;
        if (!p.isBlocking()) return;
        if (e.getDamage() <= 0 || e.getFinalDamage() > 0) return;

        EntityDamageEvent.DamageCause c = e.getCause();
        // La explosion del megacreeper se bloquea por completo con el escudo
        boolean mega = e instanceof EntityDamageByEntityEvent em0
                && plugin.getMobs().is(em0.getDamager(), CustomMobs.MEGA_CREEPER);
        if (!mega && c != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && c != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
                && c != EntityDamageEvent.DamageCause.PROJECTILE) return;

        Player attacker = null;
        if (e instanceof EntityDamageByEntityEvent ee) {
            if (ee.getDamager() instanceof Player a) attacker = a;
            else if (ee.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player a) attacker = a;
        }
        final Player killer = attacker;

        double leak = mega ? 0.0 : e.getDamage() * plugin.getConfig().getDouble("shield.leak-percent", 10) / 100.0;
        int extra = plugin.getConfig().getInt("shield.extra-durability", 6);

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || p.isDead()) return;
            if (leak > 0) {
                // Si la filtracion mata, se acredita la kill al atacante
                if (killer != null && p.getHealth() - leak <= 0) p.setKiller(killer);
                p.setHealth(Math.max(0.0, p.getHealth() - leak));
            }
            if (extra > 0) wearShield(p, extra);
        });
    }

    private void wearShield(Player p, int extra) {
        PlayerInventory inv = p.getInventory();
        boolean off = inv.getItemInOffHand().getType() == Material.SHIELD;
        ItemStack shield = off ? inv.getItemInOffHand() : inv.getItemInMainHand();
        if (shield.getType() != Material.SHIELD) return;
        if (!(shield.getItemMeta() instanceof Damageable d)) return;

        int dmg = d.getDamage() + extra;
        if (dmg >= shield.getType().getMaxDurability()) {
            if (off) inv.setItemInOffHand(null);
            else inv.setItemInMainHand(null);
            p.playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1f);
        } else {
            d.setDamage(dmg);
            ItemStack copy = shield.clone();
            copy.setItemMeta(d);
            if (off) inv.setItemInOffHand(copy);
            else inv.setItemInMainHand(copy);
        }
    }
}
