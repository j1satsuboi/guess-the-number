package ru.guessnumber.server;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuessRoundTest {
    @Test void hints() {
        var round=new GuessRound(42);
        assertEquals(GuessRound.Hint.HIGHER,round.guess(20));
        assertEquals(GuessRound.Hint.LOWER,round.guess(90));
        assertEquals(GuessRound.Hint.CORRECT,round.guess(42));
        assertEquals(22,round.distance(20));
    }
    @Test void bounds() {
        var round=new GuessRound(100);
        assertThrows(IllegalArgumentException.class,()->round.guess(101));
        assertThrows(IllegalArgumentException.class,()->round.guess(0));
        assertThrows(IllegalArgumentException.class,()->new GuessRound(-1));
    }
}
