package com.gameserver.game;

/**
 * Common interface for all game types.
 * New game modes can be added with <50 lines by implementing this interface.
 */
public interface Game {

    String getGameId();
    String getGameType();

    /** Add a player. Returns false if game is full. */
    boolean addPlayer(String username);

    /** Remove a player (disconnect / surrender). */
    void removePlayer(String username);

    /** Process a move from a player. Returns true if the move was valid. */
    boolean makeMove(String username, Object moveData);

    /** Subscribe to state change events (Observer pattern). */
    void addObserver(GameObserver observer);

    /** Unsubscribe from state change events. */
    void removeObserver(GameObserver observer);

    /** Returns current game snapshot (thread-safe read). */
    GameState getState();

    /** True once the game has ended (win/draw/disconnect). */
    boolean isFinished();

    int getMaxPlayers();
}
