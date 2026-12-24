package me.mustik.donate;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class MustikDonate extends JavaPlugin implements Listener {

    private enum Rank {
        PLAYER("Player", 0xAAAAAA),
        COPPER("Copper", 0xE77C56),
        IRON("Iron", 0xE8E8E8),
        EMERALD("Emerald", 0x17DD62),
        DIAMOND("Diamond", 0x4AEDD9),
        AMETHYST("Amethyst", 0xB36BFF),
        MODER("Moder", 0x5599FF),
        ADMIN("Admin", 0xFF4444);

        final String title;
        final TextColor color;

        Rank(String title, int color) {
            this.title = title;
            this.color = TextColor.color(color);
        }
    }

    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "players.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getOnlinePlayers().forEach(this::updateTab);
    }

    private String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private Rank rankOf(String name) {
        try {
            return Rank.valueOf(data.getString(key(name) + ".rank", "PLAYER"));
        } catch (IllegalArgumentException e) {
            return Rank.PLAYER;
        }
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Не удалось сохранить players.yml: " + e.getMessage());
        }
    }

    private Component prefixed(Player p) {
        Rank rank = rankOf(p.getName());
        return Component.text("[" + rank.title + "] ", rank.color)
                .append(Component.text(p.getName(), NamedTextColor.WHITE));
    }

    private void updateTab(Player p) {
        p.playerListName(prefixed(p));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        updateTab(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Component name = prefixed(e.getPlayer());
        e.renderer((source, displayName, message, viewer) ->
                name.append(Component.text(": ", NamedTextColor.GRAY))
                        .append(message.colorIfAbsent(NamedTextColor.WHITE)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("kit")) {
            if (sender instanceof Player p) giveKit(p);
            return true;
        }
        if (args.length == 0 && sender instanceof Player p) {
            Rank rank = rankOf(p.getName());
            p.sendMessage(Component.text("Твой ранг: " + rank.title, rank.color));
            return true;
        }
        if (!sender.hasPermission("mustikdonate.admin")) {
            sender.sendMessage("Нет прав.");
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("set")
                || !args[1].matches("[A-Za-z0-9_]{1,16}")) return false;
        Rank rank;
        try {
            rank = Rank.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
        data.set(key(args[1]) + ".rank", rank.name());
        saveData();
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target != null) {
            updateTab(target);
            target.sendMessage(Component.text("Тебе выдан ранг " + rank.title + "!", rank.color));
        }
        sender.sendMessage("Ранг " + rank.title + " выдан игроку " + args[1]);
        return true;
    }

    private void giveKit(Player p) {
        long now = System.currentTimeMillis();
        long next = data.getLong(key(p.getName()) + ".next-kit");
        if (now < next) {
            long minutes = (next - now) / 60_000 + 1;
            p.sendMessage(Component.text("Набор будет через " + minutes / 60 + " ч " + minutes % 60 + " мин.",
                    NamedTextColor.RED));
            return;
        }
        Rank rank = rankOf(p.getName());
        for (String line : getConfig().getStringList("kits." + rank.name().toLowerCase(Locale.ROOT))) {
            String[] parts = line.split(":");
            Material material = Material.matchMaterial(parts[0]);
            if (material == null || parts.length != 2 || !parts[1].matches("\\d{1,4}")) {
                getLogger().warning("Ошибка в config.yml: " + line);
                continue;
            }
            int amount = Integer.parseInt(parts[1]);
            if (amount < 1) continue;
            // что не влезло в инвентарь, падает под ноги
            p.getInventory().addItem(new ItemStack(material, amount)).values()
                    .forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
        }
        data.set(key(p.getName()) + ".next-kit", now + getConfig().getLong("cooldown-hours", 24) * 3_600_000L);
        saveData();
        p.sendMessage(Component.text("Ты получил набор " + rank.title, rank.color));
    }
}
