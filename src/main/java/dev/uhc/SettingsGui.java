package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Menu de ajustes: una portada con cuatro categorias y una pagina por cada una. */
public class SettingsGui implements Listener {

    private enum Page {
        MAIN("Ajustes UHC", Material.YELLOW_STAINED_GLASS_PANE),
        GAME("Ajustes · Partida", Material.LIME_STAINED_GLASS_PANE),
        SPAWN("Ajustes · Aparición", Material.LIGHT_BLUE_STAINED_GLASS_PANE),
        BARRIER("Ajustes · Barrera", Material.RED_STAINED_GLASS_PANE),
        DAYS("Ajustes · Barrera por día", Material.ORANGE_STAINED_GLASS_PANE);

        final String title;
        final Material frame;

        Page(String title, Material frame) {
            this.title = title;
            this.frame = frame;
        }
    }

    private static final int BACK = 40;

    private final UHCPlugin plugin;

    public SettingsGui(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    private static class Holder implements InventoryHolder {
        Inventory inv;
        Page page;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    public void open(Player p) {
        open(p, Page.MAIN);
    }

    private void open(Player p, Page page) {
        Holder h = new Holder();
        h.page = page;
        h.inv = Bukkit.createInventory(h, 45, Component.text(page.title, NamedTextColor.DARK_GRAY, TextDecoration.BOLD));
        render(h);
        p.openInventory(h.inv);
    }

    private void render(Holder h) {
        Settings s = plugin.getSettings();
        Inventory inv = h.inv;
        inv.clear();
        ItemStack frame = item(h.page.frame, " ", null);
        for (int i = 0; i < 45; i++) {
            if (i < 9 || i >= 36 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, frame);
        }
        if (h.page != Page.MAIN) inv.setItem(BACK, item(Material.ARROW, "Volver", null));

        switch (h.page) {
            case MAIN -> {
                inv.setItem(19, item(Material.PLAYER_HEAD, "Partida",
                        "Equipos de " + s.teamSize + " · " + (s.maxHealth / 2) + " corazones", "Equipos, vida y fuego amigo"));
                inv.setItem(21, item(Material.COMPASS, "Aparición",
                        s.spawnMinRadius + " a " + s.spawnMaxRadius + " bloques", "Dónde aparece cada uno"));
                inv.setItem(23, item(Material.RED_STAINED_GLASS, "Barrera",
                        s.borderSize + " bloques al empezar", "Tamaño, tiempos y daño"));
                inv.setItem(25, item(Material.CLOCK, "Barrera por día",
                        "Días 1 a 5", "Tamaño al final de cada día"));
            }
            case GAME -> {
                inv.setItem(20, item(Material.PLAYER_HEAD, "Tamaño de equipo",
                        s.teamSize + " jugadores", "Clic: 2 / 3 / 5"));
                inv.setItem(22, item(Material.GOLDEN_APPLE, "Vida máxima",
                        (s.maxHealth / 2) + " corazones", "Izq/Der: +1 / -1", "Shift: x5"));
                inv.setItem(24, item(Material.IRON_SWORD, "Fuego amigo",
                        s.friendlyFire ? "Activado" : "Desactivado", "Clic: cambiar"));
            }
            case SPAWN -> {
                inv.setItem(19, item(Material.COMPASS, "Radio mínimo",
                        s.spawnMinRadius + " bloques", "Izq/Der: +500 / -500", "Shift: x5"));
                inv.setItem(21, item(Material.FILLED_MAP, "Radio máximo",
                        s.spawnMaxRadius + " bloques", "Izq/Der: +500 / -500", "Shift: x5"));
                inv.setItem(23, item(Material.SPYGLASS, "Distancia entre jugadores",
                        s.minPlayerDistance + " bloques", "Izq/Der: +50 / -50", "Shift: x5"));
                inv.setItem(25, item(Material.ENDER_PEARL, "Equipo aparece junto",
                        s.spawnTogether ? "Sí" : "No, separados", "Clic: cambiar"));
            }
            case BARRIER -> {
                String[] paces = {"Lento", "Normal", "Rápido"};
                inv.setItem(11, item(Material.BARRIER, "Tamaño inicial",
                        s.borderSize + " bloques de lado", "Solo antes de empezar", "Izq/Der: +1000 / -1000", "Shift: x5"));
                inv.setItem(13, item(Material.CLOCK, "Duración del cierre diario",
                        s.barrierMinutes + " minutos", "Izq/Der: +5 / -5", "Shift: x5"));
                inv.setItem(15, item(Material.REDSTONE, "Daño fuera",
                        paces[s.damagePace], "Segundos entre corazones:", s.damageSteps().toString(), "Clic: cambiar"));
                inv.setItem(21, item(Material.TOTEM_OF_UNDYING, "Tiempo de gracia",
                        s.graceSeconds + " segundos", "Para quien se conecta fuera", "Izq/Der: +30 / -30"));
                inv.setItem(23, item(Material.ENDER_EYE, "Teletransporte hacia dentro",
                        s.rescueDepth + " bloques", "Izq/Der: +50 / -50"));
                inv.setItem(31, item(Material.FEATHER, "Velocidad en el final",
                        String.format("%.1f bloques/s", s.borderSpeed), "Izq/Der: +0.5 / -0.5"));
            }
            case DAYS -> {
                for (int d = 1; d <= 5; d++) {
                    inv.setItem(19 + d, item(Material.RED_STAINED_GLASS, "Día " + d,
                            s.daySize(d) + " bloques de lado", "Izq/Der: +500 / -500", "Shift: x5"));
                    inv.getItem(19 + d).setAmount(d);
                }
            }
        }
    }

    private ItemStack item(Material m, String name, String value, String... help) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        if (value != null) lore.add(Component.text("▶ " + value, NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        for (String h : help) {
            lore.add(Component.text(h, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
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
        if (!p.hasPermission("uhc.admin")) return;

        ClickType ct = e.getClick();
        int dir = ct.isLeftClick() ? 1 : ct.isRightClick() ? -1 : 0;
        if (dir == 0) return;
        int slot = e.getRawSlot();

        if (h.page == Page.MAIN) {
            Page next = switch (slot) {
                case 19 -> Page.GAME;
                case 21 -> Page.SPAWN;
                case 23 -> Page.BARRIER;
                case 25 -> Page.DAYS;
                default -> null;
            };
            if (next != null) click(p, next);
            return;
        }
        if (slot == BACK) {
            click(p, Page.MAIN);
            return;
        }

        boolean lobby = plugin.getGame().getState() == GameManager.State.LOBBY;
        boolean liveEditable = h.page == Page.DAYS || (h.page == Page.BARRIER && slot != 11);
        if (!lobby && !liveEditable) {
            p.sendMessage(UHCPlugin.msg("No se puede cambiar durante una partida.", NamedTextColor.RED));
            return;
        }

        int mult = ct.isShiftClick() ? 5 : 1;
        Settings s = plugin.getSettings();
        switch (h.page) {
            case GAME -> {
                if (slot == 20) s.teamSize = s.teamSize == 2 ? 3 : s.teamSize == 3 ? 5 : 2;
                else if (slot == 22) s.maxHealth += dir * 2 * mult;
                else if (slot == 24) s.friendlyFire = !s.friendlyFire;
                else return;
            }
            case SPAWN -> {
                if (slot == 19) s.spawnMinRadius += dir * 500 * mult;
                else if (slot == 21) s.spawnMaxRadius += dir * 500 * mult;
                else if (slot == 23) s.minPlayerDistance += dir * 50 * mult;
                else if (slot == 25) s.spawnTogether = !s.spawnTogether;
                else return;
            }
            case BARRIER -> {
                if (slot == 11) s.borderSize += dir * 1000 * mult;
                else if (slot == 13) s.barrierMinutes += dir * 5 * mult;
                else if (slot == 15) s.damagePace = (s.damagePace + 1) % 3;
                else if (slot == 21) s.graceSeconds += dir * 30;
                else if (slot == 23) s.rescueDepth += dir * 50;
                else if (slot == 31) s.borderSpeed += dir * 0.5;
                else return;
            }
            case DAYS -> {
                if (slot < 20 || slot > 24) return;
                s.daySizes[slot - 20] += dir * 500 * mult;
            }
            default -> { return; }
        }
        s.save();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        render(h);
    }

    private void click(Player p, Page next) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
        Bukkit.getScheduler().runTask(plugin, () -> open(p, next));
    }
}
