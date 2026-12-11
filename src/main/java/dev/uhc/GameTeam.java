package dev.uhc;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class GameTeam {

    private static final NamedTextColor[] COLORS = {
            NamedTextColor.RED, NamedTextColor.BLUE, NamedTextColor.GREEN, NamedTextColor.YELLOW,
            NamedTextColor.AQUA, NamedTextColor.LIGHT_PURPLE, NamedTextColor.GOLD, NamedTextColor.WHITE,
            NamedTextColor.DARK_GREEN, NamedTextColor.DARK_AQUA, NamedTextColor.DARK_PURPLE, NamedTextColor.GRAY
    };

    private final int index;
    private final List<UUID> members = new ArrayList<>();

    public GameTeam(int index) {
        this.index = index;
    }

    public int index() { return index; }
    public List<UUID> members() { return members; }
    public String name() { return "Equipo " + (index + 1); }
    public NamedTextColor color() { return COLORS[index % COLORS.length]; }
}
