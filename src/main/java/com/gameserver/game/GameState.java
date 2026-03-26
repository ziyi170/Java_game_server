package com.gameserver.game;

import java.util.List;

public record GameState(
    String gameId,
    String gameType,
    List<String> players,
    Object boardState,
    String currentTurn,
    String status
) {}
