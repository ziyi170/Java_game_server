package com.gameserver.game;

public record GameResult(
    String gameId,
    String winner,
    String loser,
    String reason
) {}
