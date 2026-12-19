package ru.guessnumber.web;

import jakarta.persistence.*;

@Entity
@Table(name="match_participation", uniqueConstraints=@UniqueConstraint(columnNames={"match_id", "username"}))
public class MatchParticipation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(name="match_id",nullable=false) public String matchId;
    @Column(nullable=false) public String username;
    public int attempts;
    public int points;
    public Integer bestGuess;
    protected MatchParticipation() {}
    public MatchParticipation(String matchId, String username, int attempts, int points, Integer bestGuess) {
        this.matchId=matchId; this.username=username; this.attempts=attempts; this.points=points; this.bestGuess=bestGuess;
    }
}
