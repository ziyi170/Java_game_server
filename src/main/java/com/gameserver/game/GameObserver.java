package com.gameserver.game;

public interface GameObserver {
    void onGameStateChanged(GameState state);
    void onGameOver(GameResult result);
}
