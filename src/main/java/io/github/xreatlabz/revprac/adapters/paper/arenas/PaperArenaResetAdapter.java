package io.github.xreatlabz.revprac.adapters.paper.arenas;

import io.github.xreatlabz.revprac.domain.arenas.ArenaDefinition;
import io.github.xreatlabz.revprac.domain.arenas.ArenaId;
import io.github.xreatlabz.revprac.ports.arenas.ArenaResetPort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;

/** First-write journal for ordinary block edits, bounded by the number of changed cells. */
public final class PaperArenaResetAdapter implements ArenaResetPort {
    private final Path directory;
    private final Server server;
    private final Map<ArenaId, Map<Location, BlockData>> changes = new HashMap<>();

    public PaperArenaResetAdapter(Path directory, Server server) {
        this.directory = directory.resolve("arena-rollback");
        this.server = server;
    }

    public void remember(ArenaDefinition arena, BlockState original) {
        Map<Location, BlockData> cells = changes.computeIfAbsent(arena.id(), ignored -> new LinkedHashMap<>());
        Location location = original.getLocation();
        if (cells.containsKey(location)) return;
        BlockData data = original.getBlockData();
        String line = original.getX() + " " + original.getY() + " " + original.getZ() + " " + data.getAsString() + "\n";
        try {
            Files.createDirectories(directory);
            Files.writeString(file(arena), line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            cells.put(location, data);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot journal changes in " + arena.id().value(), failure);
        }
    }

    public void recover(ArenaDefinition arena) {
        if (!Files.exists(file(arena))) return;
        var bounds = arena.bounds();
        World world = server.getWorld(NamespacedKey.fromString(bounds.worldKey()));
        if (world == null) throw new IllegalStateException("Cannot reset unloaded world " + bounds.worldKey());
        try {
            Map<Location, BlockData> cells = new LinkedHashMap<>();
            for (String line : Files.readAllLines(file(arena))) {
                String[] parts = line.split(" ", 4);
                int x = Integer.parseInt(parts[0]);
                int y = Integer.parseInt(parts[1]);
                int z = Integer.parseInt(parts[2]);
                if (x < bounds.minX() || x > bounds.maxX() || y < bounds.minY() || y > bounds.maxY()
                        || z < bounds.minZ() || z > bounds.maxZ()) {
                    throw new IllegalStateException("Rollback outside arena " + arena.id().value());
                }
                cells.putIfAbsent(new Location(world, x, y, z), server.createBlockData(parts[3]));
            }
            changes.put(arena.id(), cells);
            reset(arena);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not recover arena " + arena.id().value(), failure);
        }
    }

    @Override
    public void reset(ArenaDefinition arena) {
        var cells = changes.get(arena.id());
        if (cells == null) return;
        cells.forEach((location, data) -> location.getBlock().setBlockData(data, false));
        try {
            Files.deleteIfExists(file(arena));
            changes.remove(arena.id());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not clear rollback journal", failure);
        }
    }

    private Path file(ArenaDefinition arena) {
        return directory.resolve(arena.id().value() + ".blocks");
    }
}
