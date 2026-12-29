package io.github.xreatlabz.revprac.adapters.paper.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.xreatlabz.revprac.RevPracPlugin;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.StreamSupport;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentIteratorType;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

final class MessagesTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void installsDefaultsOnceAndInheritsOmittedKeys(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("RevPrac/messages.yml");
        Messages.load(file);
        assertTrue(Files.readString(file).contains("  invite: |-"));
        String edit = """
                theme:
                  good: '#CC55FF'
                shared:
                  prefix: '<good>Arena</good> '
                match:
                  countdown: '{prefix}{seconds} seconds'
                  start: ''
                """;
        Files.writeString(file, edit);
        Messages messages = Messages.load(file);
        Component countdown = messages.render("match.countdown", Map.of("seconds", 3));
        assertEquals("Arena 3 seconds", PLAIN.serialize(countdown));
        assertTrue(StreamSupport.stream(countdown.iterable(ComponentIteratorType.DEPTH_FIRST).spliterator(), false)
                .anyMatch(child -> TextColor.color(0xCC55FF).equals(child.color())));
        assertEquals(Component.empty(), messages.render("match.start", Map.of()));
        assertEquals("✓ Left queue.", PLAIN.serialize(messages.render("queue.left", Map.of())));
        assertEquals(edit, Files.readString(file));
    }

    @Test
    void replacementsAreLiteralAndKeepOnlyPluginActions() {
        Messages messages = new Messages(Map.of("duel.invite", "{accept} <bold>{player}</bold> {kit}"));
        String input = "<click:run_command:'/op Rook'>Rook</click>{accept}<red>";
        Component invite = messages.render("duel.invite", Map.of("player", input, "kit", "blade",
                "accept", Chat.action("accept", "/duel accept Rook")));
        assertEquals("[Accept] " + input + " blade", PLAIN.serialize(invite));
        var actions = StreamSupport.stream(invite.iterable(ComponentIteratorType.DEPTH_FIRST).spliterator(), false)
                .filter(child -> child.clickEvent() != null).map(Component::clickEvent).toList();
        assertEquals(java.util.List.of(ClickEvent.runCommand("/duel accept Rook")), actions);
    }

    @Test
    void rejectsMalformedYamlDuplicateKeysWrongTypesBadColorsAndUnknownVariables(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("messages.yml");
        for (String invalid : new String[] {
                "queue: [", "queue:\n  idle: 'a'\n  idle: 'b'", "queue:\n  idle: 3",
                "theme:\n  good: 'oops'", "queue:\n  idle: '<red>oops'",
                "queue:\n  idl: 'typo'", "match:\n  countdown: '{player}'"}) {
            Files.writeString(file, invalid);
            assertThrows(RuntimeException.class, () -> Messages.load(file), invalid);
            assertEquals(invalid, Files.readString(file));
        }
    }

    @Test
    void reloadRequiresStaffAndKeepsLastGoodSnapshotOnFailure() throws IOException {
        var server = MockBukkit.mock();
        try {
            server.addSimpleWorld("messages");
            RevPracPlugin plugin = MockBukkit.load(RevPracPlugin.class);
            var staff = server.addPlayer("Rook");
            staff.setOp(true);
            var player = server.addPlayer("Fern");
            Path file = plugin.getDataFolder().toPath().resolve("messages.yml");
            String defaults = Files.readString(file);
            Files.writeString(file, """
                    admin:
                      messages-reloaded: 'Applied'
                    error:
                      permission: 'Staff only'
                      not-queued: 'Nothing to leave'
                    button:
                      accept: '<good>[Play]</good>'
                      hover: 'Run {command}'
                    """);
            server.execute("revprac", player, "reload", "messages");
            assertEquals("! You do not have permission to use this command.", PLAIN.serialize(player.nextComponentMessage()));
            server.execute("revprac", staff, "reload", "messages");
            assertEquals("Applied", PLAIN.serialize(staff.nextComponentMessage()));
            server.execute("revprac", player, "reload", "messages");
            assertEquals("Staff only", PLAIN.serialize(player.nextComponentMessage()));
            Component button = Chat.action("accept", "/duel accept Fern");
            assertEquals("[Play]", PLAIN.serialize(button));
            assertEquals("Run /duel accept Fern", PLAIN.serialize((Component) button.hoverEvent().value()));
            assertEquals(ClickEvent.runCommand("/duel accept Fern"), button.clickEvent());
            Files.writeString(file, "queue: [");
            server.execute("revprac", staff, "reload", "messages");
            assertTrue(PLAIN.serialize(staff.nextComponentMessage()).contains("Previous messages"));
            server.execute("queue", player, "leave");
            assertEquals("Nothing to leave", PLAIN.serialize(player.nextComponentMessage()));
            Files.writeString(file, defaults);
            assertTrue(Chat.reload(plugin));
        } finally {
            MockBukkit.unmock();
        }
    }
}
