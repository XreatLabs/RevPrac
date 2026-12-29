package io.github.xreatlabz.revprac.ports.matches;

import io.github.xreatlabz.revprac.domain.arenas.ArenaDefinition;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.matches.MatchSide;
import io.github.xreatlabz.revprac.domain.players.PlayerId;

public interface EventPlayerPort {
    boolean isOnline(PlayerId player);

    void prepareEventPlayer(PlayerId player, MatchSide side, ArenaDefinition arena, KitDefinition kit);

    void clearMatchState(PlayerId player);
}
