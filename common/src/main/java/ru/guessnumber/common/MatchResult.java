package ru.guessnumber.common;

import java.util.List;

public record MatchResult(String matchId, int secret, String winner, List<Entry> players) {
    public record Entry(String username, int attempts, int points, Integer bestGuess) {}
}
