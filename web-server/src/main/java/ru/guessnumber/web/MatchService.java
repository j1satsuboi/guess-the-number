package ru.guessnumber.web;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.guessnumber.common.MatchResult;
import ru.guessnumber.common.Protocol;
import java.util.HashSet;

@Service
public class MatchService {
    private final UserRepository users;
    private final MatchRepository matches;
    private final ParticipationRepository participation;
    public MatchService(UserRepository users, MatchRepository matches, ParticipationRepository participation) {
        this.users=users; this.matches=matches; this.participation=participation;
    }
    @Transactional
    public void save(MatchResult result) {
        if (result.matchId()==null || result.matchId().length()>64 || result.secret()<1 || result.secret()>100
                || result.players()==null || result.players().size()<2 || result.players().size()>8)
            throw new IllegalArgumentException("Invalid match");
        if (matches.existsById(result.matchId())) return;
        var seen=new HashSet<String>();
        for (var entry:result.players()) {
            if (entry.username()==null || !seen.add(entry.username()) || entry.attempts()<0
                    || entry.points()<0 || entry.points()>10
                    || (entry.bestGuess()!=null && (entry.bestGuess()<1 || entry.bestGuess()>100))) throw new IllegalArgumentException("Invalid participant");
            var user=users.findById(entry.username()).orElseThrow(() -> new IllegalArgumentException("Unknown user"));
            user.games++;
            user.rating+=entry.points();
            if (entry.username().equals(result.winner())) user.wins++;
            participation.save(new MatchParticipation(result.matchId(),entry.username(),entry.attempts(),entry.points(),entry.bestGuess()));
        }
        if (result.winner()!=null && !seen.contains(result.winner())) throw new IllegalArgumentException("Unknown winner");
        try { matches.save(new PlayedMatch(result.matchId(),result.winner(),result.secret(),Protocol.JSON.writeValueAsString(result))); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
