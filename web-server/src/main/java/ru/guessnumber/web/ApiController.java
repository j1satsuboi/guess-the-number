package ru.guessnumber.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.guessnumber.common.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
public class ApiController {
    private final UserRepository users;
    private final MatchRepository matches;
    private final ParticipationRepository participation;
    private final PasswordEncoder passwords;
    private final JwtTokens tokens;
    private final MatchService matchService;
    private final String internalKey;
    public ApiController(UserRepository users, MatchRepository matches, ParticipationRepository participation, PasswordEncoder passwords, JwtTokens tokens, MatchService matchService) {
        this.users=users; this.matches=matches; this.participation=participation; this.passwords=passwords; this.tokens=tokens; this.matchService=matchService;
        internalKey=System.getenv("MATCH_SECRET");
        if (internalKey==null || internalKey.length()<32) throw new IllegalArgumentException("MATCH_SECRET must contain at least 32 characters");
    }
    public record Credentials(@NotBlank @Pattern(regexp="[A-Za-z0-9_]{3,24}") String username,
                              @NotBlank @Size(min=6,max=64) String password) {}
    public record Profile(String username,int rating,int games,int wins) {}
    public record History(String matchId,String playedAt,String winner,int secret,int attempts,int points,Integer bestGuess) {}
    private String name(Credentials c) { return c.username().toLowerCase(Locale.ROOT); }
    private Profile profile(UserAccount u) { return new Profile(u.username,u.rating,u.games,u.wins); }
    @GetMapping("/health") public Map<String,String> health() { return Map.of("status","ok"); }
    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    public synchronized Map<String,String> register(@Valid @RequestBody Credentials c) {
        if (c.password().getBytes(StandardCharsets.UTF_8).length>72) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Password too long");
        String username=name(c);
        if (users.existsById(username)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Username already exists");
        try { users.saveAndFlush(new UserAccount(username,passwords.encode(c.password()))); }
        catch (DataIntegrityViolationException e) { throw new ResponseStatusException(HttpStatus.CONFLICT,"Username already exists"); }
        return Map.of("username",username,"token",tokens.issue(username));
    }
    @PostMapping("/auth/login")
    public Map<String,String> login(@Valid @RequestBody Credentials c) {
        var user=users.findById(name(c)).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials"));
        if (c.password().getBytes(StandardCharsets.UTF_8).length>72 || !passwords.matches(c.password(),user.passwordHash))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials");
        return Map.of("username",user.username,"token",tokens.issue(user.username));
    }
    @GetMapping("/users/me") public Profile me(@AuthenticationPrincipal Jwt jwt) { return stats(jwt.getSubject()); }
    @GetMapping("/users/{id}/stats") public Profile stats(@PathVariable("id") String id) {
        return users.findById(id).map(this::profile).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    @GetMapping("/leaderboard") public List<Profile> leaderboard() { return users.findTop50ByOrderByRatingDescWinsDescUsernameAsc().stream().map(this::profile).toList(); }
    @GetMapping("/matches/history") public List<History> history(@AuthenticationPrincipal Jwt jwt) {
        return participation.findTop30ByUsernameOrderByIdDesc(jwt.getSubject()).stream().map(p -> {
            var m=matches.findById(p.matchId).orElseThrow();
            return new History(m.id,m.playedAt.toString(),m.winner,m.secret,p.attempts,p.points,p.bestGuess);
        }).toList();
    }
    @PostMapping("/matches/result")
    public synchronized Map<String,String> result(@RequestHeader(value="X-Match-Key",defaultValue="") String key, @RequestBody MatchResult result) {
        if (!MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),internalKey.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        try { matchService.save(result); } catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,ex.getMessage()); }
        return Map.of("status","saved");
    }
}
