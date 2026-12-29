package io.github.xreatlabz.revprac.adapters.paper.commands;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.mockbukkit.mockbukkit.command.MessageTarget;

final class ChatAssertions {
    private ChatAssertions() {}

    static String nextText(MessageTarget sender) {
        return PlainTextComponentSerializer.plainText().serialize(sender.nextComponentMessage());
    }
}
