package com.gameserver.game;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for TicTacToeGame covering:
 * - Game lifecycle (join, move, win, draw, disconnect)
 * - Observer notifications
 * - Concurrent move safety
 */
@DisplayName("TicTacToe Game Tests")
class TicTacToeGameTest {

    private TicTacToeGame game;

    @BeforeEach
    void setUp() {
        game = new TicTacToeGame("test-game-1");
    }

    // ── Player management ────────────────────────────────────────────────────

    @Test
    @DisplayName("First player joins successfully")
    void testFirstPlayerJoins() {
        assertTrue(game.addPlayer("Alice"));
        assertEquals("WAITING", game.getState().status());
    }

    @Test
    @DisplayName("Two players join, game enters IN_PROGRESS")
    void testTwoPlayersJoin() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        assertEquals("IN_PROGRESS", game.getState().status());
        assertEquals(2, game.getState().players().size());
    }

    @Test
    @DisplayName("Third player is rejected")
    void testThirdPlayerRejected() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        assertFalse(game.addPlayer("Charlie"));
    }

    // ── Move validation ──────────────────────────────────────────────────────

    @Test
    @DisplayName("Valid move accepted, turn advances")
    void testValidMove() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");

        assertTrue(game.makeMove("Alice", new int[]{0, 0}));
        assertEquals("Bob", game.getState().currentTurn());
    }

    @Test
    @DisplayName("Move out of turn is rejected")
    void testOutOfTurnRejected() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        assertFalse(game.makeMove("Bob", new int[]{0, 0}));
    }

    @Test
    @DisplayName("Move to occupied cell is rejected")
    void testOccupiedCellRejected() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        game.makeMove("Alice", new int[]{1, 1});
        assertFalse(game.makeMove("Bob", new int[]{1, 1}));
    }

    @Test
    @DisplayName("Out-of-bounds move rejected")
    void testOutOfBoundsRejected() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");
        assertFalse(game.makeMove("Alice", new int[]{3, 0}));
        assertFalse(game.makeMove("Alice", new int[]{-1, 0}));
    }

    // ── Win / draw detection ─────────────────────────────────────────────────

    @Test
    @DisplayName("Row win detected and game ends")
    void testRowWin() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");

        // Alice wins top row: (0,0)(0,1)(0,2)
        game.makeMove("Alice", new int[]{0, 0});
        game.makeMove("Bob",   new int[]{1, 0});
        game.makeMove("Alice", new int[]{0, 1});
        game.makeMove("Bob",   new int[]{1, 1});
        game.makeMove("Alice", new int[]{0, 2});

        assertTrue(game.isFinished());
        assertEquals("FINISHED", game.getState().status());
    }

    @Test
    @DisplayName("Diagonal win detected")
    void testDiagonalWin() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");

        game.makeMove("Alice", new int[]{0, 0});
        game.makeMove("Bob",   new int[]{0, 1});
        game.makeMove("Alice", new int[]{1, 1});
        game.makeMove("Bob",   new int[]{0, 2});
        game.makeMove("Alice", new int[]{2, 2});

        assertTrue(game.isFinished());
    }

    @Test
    @DisplayName("Draw detected when board is full")
    void testDraw() {
        game.addPlayer("Alice");
        game.addPlayer("Bob");

        // Deliberate draw sequence
        game.makeMove("Alice", new int[]{0, 0});
        game.makeMove("Bob",   new int[]{0, 1});
        game.makeMove("Alice", new int[]{0, 2});
        game.makeMove("Bob",   new int[]{1, 0});
        game.makeMove("Alice", new int[]{1, 1});
        game.makeMove("Bob",   new int[]{2, 0});
        game.makeMove("Alice", new int[]{1, 2});
        game.makeMove("Bob",   new int[]{2, 2});
        game.makeMove("Alice", new int[]{2, 1});

        assertTrue(game.isFinished());
    }

    // ── Observer pattern ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Observer receives state change on move")
    void testObserverReceivesStateChange() {
        List<GameState> received = new ArrayList<>();
        game.addObserver(new GameObserver() {
            public void onGameStateChanged(GameState s) { received.add(s); }
            public void onGameOver(GameResult r) {}
        });

        game.addPlayer("Alice");
        game.addPlayer("Bob");
        game.makeMove("Alice", new int[]{0, 0});

        assertFalse(received.isEmpty());
    }

    @Test
    @DisplayName("Observer receives game over when player disconnects")
    void testObserverReceivesDisconnect() {
        List<GameResult> results = new ArrayList<>();
        game.addObserver(new GameObserver() {
            public void onGameStateChanged(GameState s) {}
            public void onGameOver(GameResult r) { results.add(r); }
        });

        game.addPlayer("Alice");
        game.addPlayer("Bob");
        game.removePlayer("Alice");

        assertEquals(1, results.size());
        assertEquals("DISCONNECT", results.get(0).reason());
        assertEquals("Bob", results.get(0).winner());
    }

    // ── Concurrency safety ───────────────────────────────────────────────────

    @Test
    @DisplayName("Concurrent move attempts do not corrupt board state")
    void testConcurrentMovesAreThreadSafe() throws InterruptedException {
        game.addPlayer("Alice");
        game.addPlayer("Bob");

        int threads = 50;
        AtomicInteger validMoves = new AtomicInteger(0);
        AtomicInteger invalidMoves = new AtomicInteger(0);
        CountDownLatch latch = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);

        // Flood the same cell with concurrent writes — only 1 should succeed
        for (int i = 0; i < threads; i++) {
            final String player = (i % 2 == 0) ? "Alice" : "Bob";
            pool.submit(() -> {
                try {
                    boolean valid = game.makeMove(player, new int[]{0, 0});
                    if (valid) validMoves.incrementAndGet();
                    else invalidMoves.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await(5, TimeUnit.SECONDS);
        pool.shutdown();

        // Only 1 move to cell (0,0) should ever be accepted
        assertTrue(validMoves.get() <= 1, "Race condition: multiple threads placed in same cell");
        assertFalse(game.getState() == null, "Game state must remain non-null");
    }
}
