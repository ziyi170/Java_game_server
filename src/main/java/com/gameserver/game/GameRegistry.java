package com.gameserver.game;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry of all active games.
 * ConcurrentHashMap provides O(1) lookups with lock striping under concurrent load.
 */
public class GameRegistry {

    private static final Logger logger = LoggerFactory.getLogger(GameRegistry.class);
    private final ConcurrentHashMap<String, Game> games = new ConcurrentHashMap<>();

    public void register(Game game) {
        games.put(game.getGameId(), game);
        logger.info("Game registered: {} ({})", game.getGameId(), game.getGameType());
    }

    public Optional<Game> find(String gameId) {
        return Optional.ofNullable(games.get(gameId));
    }

    public void remove(String gameId) {
        games.remove(gameId);
        logger.info("Game removed: {}", gameId);
    }

    /** Remove all finished games to prevent memory leaks in long-running sessions. */
    public void purgeFinished() {
        int before = games.size();
        games.entrySet().removeIf(e -> e.getValue().isFinished());
        int removed = before - games.size();
        if (removed > 0) logger.info("Purged {} finished games", removed);
    }

    public int activeCount() { return games.size(); }

    public Collection<Game> all() { return games.values(); }
}
