package ru.guessnumber.server;

public final class GuessRound {
    public enum Hint { HIGHER, LOWER, CORRECT }
    private final int secret;
    public GuessRound(int secret) {
        if(secret<1 || secret>100) throw new IllegalArgumentException();
        this.secret=secret;
    }
    public Hint guess(int value) {
        if(value<1 || value>100) throw new IllegalArgumentException("Guess must be 1..100");
        return value<secret?Hint.HIGHER:value>secret?Hint.LOWER:Hint.CORRECT;
    }
    public int distance(int value) { return Math.abs(value-secret); }
    public int secret() { return secret; }
}
