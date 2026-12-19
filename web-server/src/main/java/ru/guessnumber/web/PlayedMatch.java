package ru.guessnumber.web;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="played_matches")
public class PlayedMatch {
    @Id public String id;
    public String winner;
    public int secret;
    public Instant playedAt;
    @Lob @Column(nullable=false) public String resultJson;
    protected PlayedMatch() {}
    public PlayedMatch(String id, String winner, int secret, String resultJson) {
        this.id=id; this.winner=winner; this.secret=secret; this.resultJson=resultJson; this.playedAt=Instant.now();
    }
}
