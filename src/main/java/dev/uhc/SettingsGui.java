package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class SettingsGui implements Listener {

    private static final int SLOT_TEAM = 10;
    private static final int SLOT_HEALTH = 11;
    private static final int SLOT_BORDER = 12;
    private static final int SLOT_MIN_R = 13;
    private static final int SLOT_MAX_R = 14;
    private static final int SLOT_DIST = 15;
    private static final int SLOT_FF = 16;
    private static final int SLOT_TOGETHER = 22;

    private final UHCPlugin plugin;

    public SettingsGui(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    private static class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    public void open(Player p) {
        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, 27, Component.text("Ajustes UHC"));
        render(h.inv);
        p.openInventory(h.inv);
    }

    private void render(Inventory inv) {
        Settings s = plugin.getSettings();
        inv.clear();
        inv.setItem(SLOT_TEAM, item(Material.PLAYER_HEAD, "Tamaño de equipo",
                s.teamSize + " jugadores", "Clic: alternar 2 / 3 / 5"));
        inv.setItem(SLOT_HEALTH, item(Material.GOLDEN_APPLE, "Vida máxima",
                (s.maxHealth / 2) + " corazones (" + s.maxHealth + " HP)", "Izq/Der: +1/-1 corazón", "Shift: x5"));
        inv.setItem(SLOT_BORDER, item(Material.BARRIER, "Borde inicial",
                s.borderSize + " bloques", "Izq/Der: +1000/-1000", "Shift: x5"));
        inv.setItem(SLOT_MIN_R, item(Material.COMPASS, "Radio mínimo de spawn",
                s.spawnMinRadius + " bloques", "Izq/Der: +500/-500", "Shift: x5"));
        inv.setItem(SLOT_MAX_R, item(Material.FILLED_MAP, "Radio máximo de spawn",
                s.spawnMaxRadius + " bloques", "Izq/Der: +500/-500", "Shift: x5"));
        inv.setItem(SLOT_DIST, item(Material.SPYGLASS, "Distancia mínima entre jugadores",
                s.minPlayerDistance + " bloques", "Izq/Der: +50/-50", "Shift: x5"));
        inv.setItem(SLOT_FF, item(Material.IRON_SWORD, "Fuego amigo",
                s.friendlyFire ? "Activado" : "Desactivado", "Clic: alternar"));
        inv.setItem(SLOT_TOGETHER, item(Material.ENDER_PEARL, "Equipo aparece junto",
                s.spawnTogether ? "Sí" : "No (cada uno en un punto)", "Clic: alternar"));
    }

    private ItemStack item(Material m, String name, String value, String... help) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(value, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        for (String h : help) {
            lore.add(Component.text(h, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;

        if (plugin.getGame().getState() != GameManager.State.LOBBY) {
            p.sendMessage(UHCPlugin.msg("No se puede cambiar durante una partida.", NamedTextColor.RED));
            return;
        }

        ClickType ct = e.getClick();
        int dir = ct.isLeftClick() ? 1 : ct.isRightClick() ? -1 : 0;
        if (dir == 0) return;
        int mult = ct.isShiftClick() ? 5 : 1;
        Settings s = plugin.getSettings();

        switch (e.getRawSlot()) {
            case SLOT_TEAM -> s.teamSize = s.teamSize == 2 ? 3 : s.teamSize == 3 ? 5 : 2;
            case SLOT_HEALTH -> s.maxHealth += dir * 2 * mult;
            case SLOT_BORDER -> s.borderSize += dir * 1000 * mult;
            case SLOT_MIN_R -> s.spawnMinRadius += dir * 500 * mult;
            case SLOT_MAX_R -> s.spawnMaxRadius += dir * 500 * mult;
            case SLOT_DIST -> s.minPlayerDistance += dir * 50 * mult;
            case SLOT_FF -> s.friendlyFire = !s.friendlyFire;
            case SLOT_TOGETHER -> s.spawnTogether = !s.spawnTogether;
            default -> { return; }
        }
        s.save();
        render(h.inv);
    }
}
