package io.github.xreatlabz.revprac.adapters.paper.chat;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** The plugin class loader owns one message snapshot, replaced only after a successful reload. */
public final class Chat {
    private static final Messages DEFAULTS = new Messages(Map.of());
    private static volatile Messages messages = DEFAULTS;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm 'UTC'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    private Chat() {}

    public static void initialize(JavaPlugin plugin) {
        messages = DEFAULTS;
        reload(plugin);
    }

    public static boolean reload(JavaPlugin plugin) {
        try {
            messages = Messages.load(plugin.getDataFolder().toPath().resolve("messages.yml"));
            return true;
        } catch (IOException | RuntimeException error) {
            plugin.getLogger().warning("Cannot load messages.yml. Keeping previous messages. " + error.getMessage());
            return false;
        } finally {
            // Bukkit checks permissions before calling the executor for legacy dispatch.
            refreshPermissionMessages(plugin);
        }
    }

    @SuppressWarnings("deprecation")
    private static void refreshPermissionMessages(JavaPlugin plugin) {
        plugin.getDescription().getCommands().keySet().forEach(name -> {
            PluginCommand command = plugin.getCommand(name);
            if (command != null) command.permissionMessage(message("error.permission"));
        });
    }

    public static Component message(String key) {
        return messages.render(key, Map.of());
    }

    public static Component message(String key, Map<String, ?> values) {
        return messages.render(key, values);
    }

    public static void send(CommandSender sender, String key) {
        send(sender, message(key));
    }

    public static void send(CommandSender sender, String key, Map<String, ?> values) {
        send(sender, message(key, values));
    }

    public static void send(CommandSender sender, Component component) {
        if (!component.equals(Component.empty())) sender.sendMessage(component);
    }

    public static Component time(Instant instant) {
        return message("common.time", Map.of("time", TIME.format(instant)))
                .hoverEvent(message("common.time-hover", Map.of("iso", instant.toString())));
    }

    public static void error(CommandSender sender, String reason) {
        send(sender, MessageErrors.describe(reason));
    }

    public static Component action(String key, String command) {
        return message("button." + key).hoverEvent(message("button.hover", Map.of("command", command)))
                .clickEvent(ClickEvent.runCommand(command));
    }

    public static void usage(CommandSender sender, String... commands) {
        Component help = message("help.title");
        for (String command : commands) {
            String prefix = command.split("<|\\[", 2)[0];
            String key = prefix.substring(1).trim().replace(' ', '-');
            Component line = message("usage." + key);
            if (!line.equals(Component.empty())) {
                help = help.append(line.hoverEvent(message("help.hover", Map.of("command", prefix)))
                        .clickEvent(ClickEvent.suggestCommand(prefix)));
            }
        }
        send(sender, help);
    }

    public static void countdown(Player player, int ticks) {
        if (ticks == 0) {
            player.sendActionBar(message("match.start-bar"));
            send(player, "match.start");
        } else {
            player.sendActionBar(message("match.countdown", Map.of("seconds", (ticks - 1) / 20 + 1)));
        }
    }
}
