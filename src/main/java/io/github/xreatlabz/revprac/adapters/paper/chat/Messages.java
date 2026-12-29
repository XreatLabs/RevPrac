package io.github.xreatlabz.revprac.adapters.paper.chat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** One validated snapshot. Never interpolate user data into markup or command strings. */
final class Messages {
    private static final Pattern VARIABLE = Pattern.compile("\\{([^{}]+)}");
    private static final Map<String, String> DEFAULTS = defaults();
    private final Map<String, String> templates = new HashMap<>();
    private final Map<String, Component> fixed = new HashMap<>();
    private final MiniMessage format;

    static Messages load(Path file) throws IOException {
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            try (InputStream source = bundled()) {
                Files.copy(source, file);
            }
        }
        try (InputStream input = Files.newInputStream(file)) {
            return new Messages(read(input));
        }
    }

    private static InputStream bundled() {
        return Messages.class.getResourceAsStream("/messages.yml");
    }

    private static Map<String, String> defaults() {
        try (InputStream input = bundled()) {
            return read(input);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read bundled messages.yml", e);
        }
    }

    private static Map<String, String> read(InputStream input) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object root = new Yaml(new SafeConstructor(options)).load(input);
        if (root == null) return Map.of();
        if (!(root instanceof Map<?, ?> sections)) throw new IllegalArgumentException("Expected YAML sections");
        Map<String, String> result = new HashMap<>();
        sections.forEach((section, content) -> {
            if (!(section instanceof String group) || !(content instanceof Map<?, ?> entries)) {
                throw new IllegalArgumentException("Expected a message section at " + section);
            }
            entries.forEach((key, value) -> {
                if (!(key instanceof String name) || !(value instanceof String text)) {
                    throw new IllegalArgumentException("Expected a text value at " + group + "." + key);
                }
                result.put(group + "." + name, text);
            });
        });
        return result;
    }

    Messages(Map<String, String> edits) {
        for (String key : edits.keySet()) {
            if (!DEFAULTS.containsKey(key)) throw new IllegalArgumentException("Unknown message key " + key);
        }
        Map<String, String> values = new HashMap<>(DEFAULTS);
        values.putAll(edits);
        TagResolver.Builder tags = TagResolver.builder().resolvers(StandardTags.color(), StandardTags.decorations(),
                StandardTags.gradient(), StandardTags.rainbow(), StandardTags.newline());
        values.forEach((key, value) -> {
            if (key.startsWith("theme.")) {
                TextColor color = TextColor.fromHexString(value);
                if (color == null) throw new IllegalArgumentException("Expected #RRGGBB at " + key);
                tags.tag(key.substring(6), Tag.styling(color));
            }
        });
        MiniMessage basic = parser(tags.build());
        values.forEach((key, value) -> {
            if (key.startsWith("shared.")) {
                if (!variables(value).isEmpty()) throw new IllegalArgumentException("Unexpected placeholder in " + key);
                tags.resolver(Placeholder.component("rp_" + key.substring(7), parse(basic, key, value, TagResolver.empty())));
            }
        });
        format = parser(tags.build());
        values.forEach((key, value) -> {
            if (key.startsWith("theme.") || key.startsWith("shared.")) return;
            Set<String> names = variables(value);
            names.removeIf(name -> DEFAULTS.containsKey("shared." + name));
            Set<String> allowed = variables(DEFAULTS.get(key));
            TagResolver.Builder sample = TagResolver.builder();
            for (String name : names) {
                if (!allowed.contains(name)) throw new IllegalArgumentException("Unknown {" + name + "} in " + key);
                sample.resolver(Placeholder.component("rp_" + name, Component.empty()));
            }
            String template = VARIABLE.matcher(value).replaceAll("<rp_$1>");
            TagResolver args = sample.build();
            Component rendered = parse(format, key, template, args);
            if (names.isEmpty()) fixed.put(key, rendered);
            else templates.put(key, template);
        });
    }

    private static MiniMessage parser(TagResolver tags) {
        return MiniMessage.builder().tags(tags).strict(true).build();
    }

    private static Component parse(MiniMessage parser, String key, String text, TagResolver args) {
        try {
            return parser.deserialize(text, args);
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid formatting in " + key + " (" + error.getMessage() + ")", error);
        }
    }

    private static Set<String> variables(String value) {
        Set<String> names = new HashSet<>();
        var matcher = VARIABLE.matcher(value);
        while (matcher.find()) names.add(matcher.group(1));
        return names;
    }

    Component render(String key, Map<String, ?> values) {
        Component constant = fixed.get(key);
        if (constant != null) return constant;
        String template = templates.get(key);
        if (template == null) throw new IllegalArgumentException("Missing built-in message " + key);
        TagResolver.Builder args = TagResolver.builder();
        values.forEach((name, value) -> args.resolver(Placeholder.component("rp_" + name,
                value instanceof Component component ? component : Component.text(value.toString()))));
        return format.deserialize(template, args.build());
    }
}
