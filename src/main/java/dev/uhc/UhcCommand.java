package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class UhcCommand implements TabExecutor {

    private final UHCPlugin plugin;

    public UhcCommand(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, @NotNull String[] args) {
        GameManager g = plugin.getGame();
        switch (cmd.getName().toLowerCase()) {
            case "start" -> {
                if (!admin(sender)) return true;
                g.start(sender);
            }
            case "uhcstop" -> {
                if (!admin(sender)) return true;
                g.stop(sender);
            }
            case "uhcrestart" -> {
                if (!admin(sender)) return true;
                g.restart(sender);
            }
            case "ajustes" -> {
                if (!admin(sender)) return true;
                if (sender instanceof Player p) {
                    plugin.getSettingsGui().open(p);
                } else {
                    sender.sendMessage("Solo jugadores.");
                }
            }
            case "coords" -> {
                if (!(sender instanceof Player p)) return true;
                if (!g.isInGame(p.getUniqueId())) {
                    p.sendMessage(UHCPlugin.msg("No estás en una partida.", NamedTextColor.RED));
                    return true;
                }
                var l = p.getLocation();
                g.sendToTeam(p, Component.text(l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ()
                        + " (" + p.getWorld().getName() + ")", NamedTextColor.YELLOW));
            }
            case "tc" -> {
                if (!(sender instanceof Player p)) return true;
                if (!g.isInGame(p.getUniqueId())) {
                    p.sendMessage(UHCPlugin.msg("No estás en una partida.", NamedTextColor.RED));
                    return true;
                }
                if (args.length == 0) {
                    p.sendMessage(usage("/tc <mensaje>"));
                    return true;
                }
                g.sendToTeam(p, Component.text(String.join(" ", args), NamedTextColor.WHITE));
            }
            case "dia" -> {
                if (!admin(sender)) return true;
                if (args.length == 0) {
                    sender.sendMessage(UHCPlugin.msg("Día actual: " + plugin.getDays().getDay() + "/" + DayManager.MAX_DAY, NamedTextColor.YELLOW));
                    return true;
                }
                DayManager days = plugin.getDays();
                if (args[0].equalsIgnoreCase("stop")) {
                    days.pause(sender);
                    return true;
                }
                boolean play = args[0].equalsIgnoreCase("play");
                if (play && args.length == 1) {
                    days.resume(sender);
                    return true;
                }
                Integer n = parseInt(args[play ? 1 : 0]);
                if (n == null) {
                    sender.sendMessage(usage("/dia <0-5> | stop | play [0-5]"));
                    return true;
                }
                if (play && n == days.getDay() && days.isPaused()) days.resume(sender);
                else days.setDay(sender, n);
            }
            case "pvp" -> {
                if (!admin(sender)) return true;
                if (args.length == 0 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
                    sender.sendMessage(usage("/pvp <on|off>"));
                    return true;
                }
                boolean on = args[0].equalsIgnoreCase("on");
                g.setPvpEnabled(on);
                g.saveState();
                Bukkit.broadcast(UHCPlugin.msg(on ? "El PvP ha sido ACTIVADO." : "El PvP ha sido DESACTIVADO.", on ? NamedTextColor.RED : NamedTextColor.GREEN));
            }
            case "uhcgive" -> {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Solo jugadores.");
                    return true;
                }
                String gid = args.length > 0 ? args[0].toLowerCase() : "";
                for (Gems.Gem gem : Gems.Gem.values()) {
                    if (gem.id().equals(gid)) {
                        p.getInventory().addItem(plugin.getGems().create(gem));
                        return true;
                    }
                }
                if (gid.equals("espada_gemas")) {
                    p.getInventory().addItem(plugin.getGems().sword());
                    return true;
                }
                boolean isItem = CustomItems.IDS.contains(gid);
                boolean isLoot = Loot.IDS.contains(gid);
                if (!isItem && !isLoot) {
                    List<String> all = new java.util.ArrayList<>(CustomItems.IDS);
                    all.addAll(Loot.IDS);
                    sender.sendMessage(usage("/uhcgive <" + String.join("|", all) + "> [cantidad]"));
                    return true;
                }
                int n = 1;
                if (args.length > 1) {
                    Integer v = parseInt(args[1]);
                    if (v != null && v > 0 && v <= 64) n = v;
                }
                ItemStack it = isItem ? plugin.getItems().create(gid) : plugin.getLoot().create(gid, 1);
                it.setAmount(n);
                p.getInventory().addItem(it);
            }
            case "uhcmob" -> {
                if (!admin(sender)) return true;
                if (args.length == 1 && args[0].equalsIgnoreCase("clear")) {
                    int removed = plugin.getMobs().removeAll();
                    plugin.getMobModels().removeAll();
                    sender.sendMessage(UHCPlugin.msg("Mobs custom eliminados: " + removed, NamedTextColor.GREEN));
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Solo jugadores.");
                    return true;
                }
                if (args.length == 1 && args[0].equalsIgnoreCase("portal")) {
                    Location pl = plugin.getPortals().spawnNear(p);
                    if (pl == null) {
                        sender.sendMessage(usage("No he podido abrir el portal (mira la consola)."));
                    } else {
                        sender.sendMessage(UHCPlugin.msg("Portal abierto en " + pl.getBlockX() + " " + pl.getBlockY() + " " + pl.getBlockZ()
                                + " (dura 2 minutos).", NamedTextColor.GREEN));
                    }
                    return true;
                }
                if (args.length == 1 && args[0].equalsIgnoreCase("alucinacion")) {
                    plugin.getHallucinations().start(p, 600);
                    return true;
                }
                if (args.length == 0 || !CustomMobs.IDS.contains(args[0].toLowerCase())) {
                    sender.sendMessage(usage("/uhcmob <" + String.join("|", CustomMobs.IDS) + "|portal|alucinacion|clear> [cantidad]"));
                    return true;
                }
                int n = 1;
                if (args.length > 1) {
                    Integer v = parseInt(args[1]);
                    if (v != null && v > 0 && v <= 20) n = v;
                }
                for (int i = 0; i < n; i++) plugin.getMobs().spawn(args[0].toLowerCase(), p.getLocation());
            }
            case "templo" -> {
                if (!admin(sender)) return true;
                templo(sender, args);
            }
            case "borde" -> {
                if (!admin(sender)) return true;
                borde(sender, args);
            }
            case "final" -> {
                if (!admin(sender)) return true;
                String sub = args.length == 0 ? "estado" : args[0].toLowerCase();
                FinalManager fm = plugin.getFinalManager();
                switch (sub) {
                    case "iniciar" -> fm.startFinal(sender);
                    case "jefe" -> fm.bossDefeated(sender);
                    case "cancelar" -> fm.cancel(sender);
                    case "estado" -> sender.sendMessage(UHCPlugin.msg("Fase del final: " + fm.getPhase(), NamedTextColor.YELLOW));
                    default -> sender.sendMessage(usage("/final <iniciar|jefe|cancelar|estado>"));
                }
            }
            default -> { }
        }
        return true;
    }

    // ------------------------------------------------------------------ /templo

    private void templo(CommandSender s, String[] a) {
        TempleRegistry reg = plugin.getTemples();
        if (a.length == 0 || a[0].equalsIgnoreCase("list")) {
            for (int i = 1; i <= TempleRegistry.COUNT; i++) {
                TempleRegistry.Temple t = reg.get(i);
                s.sendMessage(Component.text("Templo " + i + ": ", NamedTextColor.GRAY)
                        .append(Component.text(t == null ? "sin registrar" : t.describe() + " (" + t.world() + ")",
                                t == null ? NamedTextColor.RED : NamedTextColor.GREEN)));
            }
            return;
        }

        String sub = a[0].toLowerCase();
        Integer n = a.length > 1 ? parseInt(a[1]) : null;
        if (n == null || n < 1 || n > TempleRegistry.COUNT) {
            s.sendMessage(usage("/templo <set|remove|tp> <1-5> [x y z]  |  /templo list"));
            return;
        }

        switch (sub) {
            case "set" -> {
                int x, y, z;
                String world;
                if (a.length >= 5) {
                    Integer px = parseInt(a[2]);
                    Integer py = parseInt(a[3]);
                    Integer pz = parseInt(a[4]);
                    if (px == null || py == null || pz == null) {
                        s.sendMessage(usage("/templo set <1-5> <x> <y> <z>"));
                        return;
                    }
                    x = px;
                    y = py;
                    z = pz;
                    world = (s instanceof Player pl1) ? pl1.getWorld().getName() : plugin.getSettings().worldName;
                } else if (s instanceof Player pl2) {
                    Location l = pl2.getLocation();
                    x = l.getBlockX();
                    y = l.getBlockY();
                    z = l.getBlockZ();
                    world = pl2.getWorld().getName();
                } else {
                    s.sendMessage(usage("/templo set <1-5> <x> <y> <z>"));
                    return;
                }
                reg.set(n, new TempleRegistry.Temple(world, x, y, z));
                reg.save();
                s.sendMessage(UHCPlugin.msg("Templo " + n + " guardado en " + x + ", " + y + ", " + z + ".", NamedTextColor.GREEN));
            }
            case "remove" -> {
                reg.remove(n);
                reg.save();
                s.sendMessage(UHCPlugin.msg("Templo " + n + " eliminado del registro.", NamedTextColor.YELLOW));
            }
            case "tp" -> {
                if (!(s instanceof Player pl3)) {
                    s.sendMessage("Solo jugadores.");
                    return;
                }
                TempleRegistry.Temple t = reg.get(n);
                World w = t == null ? null : Bukkit.getWorld(t.world());
                if (t == null || w == null) {
                    s.sendMessage(UHCPlugin.msg("Ese templo no está registrado.", NamedTextColor.RED));
                    return;
                }
                pl3.teleportAsync(new Location(w, t.x() + 0.5, t.y(), t.z() + 0.5));
            }
            default -> s.sendMessage(usage("/templo <set|remove|tp> <1-5> [x y z]  |  /templo list"));
        }
    }

    // ------------------------------------------------------------------ /borde

    private void borde(CommandSender s, String[] a) {
        Barrier b = plugin.getBarrier();
        if (!b.isActive()) {
            s.sendMessage(UHCPlugin.msg("La barrera aparece al hacer /start.", NamedTextColor.YELLOW));
            return;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("info")) {
            s.sendMessage(UHCPlugin.msg("Barrera: " + Math.round(b.size()) + " bloques de lado, objetivo "
                    + Math.round(b.targetSize()) + " (" + (b.isRunning() ? "en movimiento" : "parada") + ").", NamedTextColor.YELLOW));
            return;
        }
        if (a[0].equalsIgnoreCase("stop")) {
            b.stopMoving();
            s.sendMessage(UHCPlugin.msg("Barrera parada en " + Math.round(b.size()) + ".", NamedTextColor.YELLOW));
            return;
        }
        if (a[0].equalsIgnoreCase("play")) {
            s.sendMessage(UHCPlugin.msg(b.play() ? "La barrera sigue avanzando."
                    : "No hay nada pendiente: usa /dia o /borde <tamaño>.", NamedTextColor.YELLOW));
            return;
        }
        double target;
        try {
            target = Double.parseDouble(a[0]);
        } catch (NumberFormatException e) {
            s.sendMessage(usage("/borde <tamaño> | play | stop | info"));
            return;
        }
        if (target < 50) {
            s.sendMessage(UHCPlugin.msg("El tamaño mínimo es 50.", NamedTextColor.RED));
            return;
        }
        long secs = plugin.getFinalManager().shrinkTo(target);
        Bukkit.broadcast(UHCPlugin.msg("La barrera pasa a " + Math.round(target) + " bloques. Tardará "
                + FinalManager.fmt(secs) + ".", NamedTextColor.RED));
    }

    // ------------------------------------------------------------------ utilidades

    private boolean admin(CommandSender s) {
        if (s.hasPermission("uhc.admin")) return true;
        s.sendMessage(UHCPlugin.msg("No tienes permiso.", NamedTextColor.RED));
        return false;
    }

    private Component usage(String text) {
        return UHCPlugin.msg("Uso: " + text, NamedTextColor.RED);
    }

    private Integer parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, @NotNull String[] a) {
        switch (cmd.getName().toLowerCase()) {
            case "uhcgive":
                if (a.length == 1) {
                    List<String> all = new java.util.ArrayList<>(CustomItems.IDS);
                    all.addAll(Loot.IDS);
                    for (Gems.Gem gem : Gems.Gem.values()) all.add(gem.id());
                    all.add("espada_gemas");
                    return all;
                }
                break;
            case "uhcmob":
                if (a.length == 1) {
                    List<String> l = new java.util.ArrayList<>(CustomMobs.IDS);
                    l.add("portal");
                    l.add("alucinacion");
                    l.add("clear");
                    return l;
                }
                break;
            case "dia":
                if (a.length == 1) return List.of("play", "stop", "0", "1", "2", "3", "4", "5");
                if (a.length == 2 && a[0].equalsIgnoreCase("play")) return List.of("1", "2", "3", "4", "5");
                break;
            case "pvp":
                if (a.length == 1) return List.of("on", "off");
                break;
            case "templo":
                if (a.length == 1) return List.of("set", "remove", "list", "tp");
                if (a.length == 2 && !a[0].equalsIgnoreCase("list")) return List.of("1", "2", "3", "4", "5");
                break;
            case "borde":
                if (a.length == 1) return List.of("play", "stop", "info", "10000", "5000", "2000", "1000", "500");
                break;
            case "final":
                if (a.length == 1) return List.of("iniciar", "jefe", "cancelar", "estado");
                break;
            default:
                break;
        }
        return List.of();
    }
}
