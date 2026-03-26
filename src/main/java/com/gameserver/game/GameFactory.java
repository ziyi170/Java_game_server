package com.gameserver.game;

import java.util.UUID;

/**
 * Factory for game creation — decouples game type selection from instantiation.
 * Adding a new game mode only requires a new enum value + one case here.
 */
public class GameFactory {

    public enum GameType {
        TIC_TAC_TOE
        // Future: CONNECT_FOUR, CHESS, CHECKERS  ← add here only
    }

    /**
     * Create a new game instance of the given type with a random UUID.
     *
     * @param type     the game variant to create
     * @return         a fresh, ready-to-join Game instance
     * @throws IllegalArgumentException if type is unknown
     */
    public static Game createGame(GameType type) {
        String id = UUID.randomUUID().toString();
        return switch (type) {
            case TIC_TAC_TOE -> new TicTacToeGame(id);
            // case CONNECT_FOUR -> new ConnectFourGame(id);   ← new game in <50 lines
        };
    }

    public static Game createGame(String typeString) {
        try {
            return createGame(GameType.valueOf(typeString.toUpperCase()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown game type: " + typeString);
        }
    }
}
