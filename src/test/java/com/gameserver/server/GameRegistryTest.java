package com.gameserver.server;

import com.gameserver.game.*;
import org.junit.jupiter.api.*;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("GameRegistry Tests")
class GameRegistryTest {

    private GameRegistry registry;
    private Game game;

    @BeforeEach
    void setUp() {
        registry = new GameRegistry();
        game = new TicTacToeGame("game-xyz");
    }

    @Test
    @DisplayName("Register and find a game")
    void testRegisterAndFind() {
        registry.register(game);
        Optional<Game> found = registry.find("game-xyz");
        assertTrue(found.isPresent());
        assertEquals("game-xyz", found.get().getGameId());
    }

    @Test
    @DisplayName("Find non-existent game returns empty")
    void testFindMissing() {
        assertTrue(registry.find("no-such-game").isEmpty());
    }

    @Test
    @DisplayName("Remove game from registry")
    void testRemove() {
        registry.register(game);
        registry.remove("game-xyz");
        assertTrue(registry.find("game-xyz").isEmpty());
    }

    @Test
    @DisplayName("Active count reflects registered games")
    void testActiveCount() {
        assertEquals(0, registry.activeCount());
        registry.register(game);
        assertEquals(1, registry.activeCount());
    }

    @Test
    @DisplayName("Purge finished games only")
    void testPurgeFinished() {
        Game activeGame = new TicTacToeGame("active-1");
        activeGame.addPlayer("Alice");
        activeGame.addPlayer("Bob");

        // Force the other game to finish via disconnect
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        game.removePlayer("Alice");  // triggers DISCONNECT → finished

        registry.register(game);
        registry.register(activeGame);

        assertEquals(2, registry.activeCount());
        registry.purgeFinished();
        assertEquals(1, registry.activeCount());
        assertTrue(registry.find("active-1").isPresent());
        assertTrue(registry.find("game-xyz").isEmpty());
    }
}
