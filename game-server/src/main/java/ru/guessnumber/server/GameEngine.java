package ru.guessnumber.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.netty.channel.Channel;
import org.slf4j.*;
import ru.guessnumber.common.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.time.Instant;

public class GameEngine implements AutoCloseable {
    private static final Logger log=LoggerFactory.getLogger(GameEngine.class);
    private final ScheduledExecutorService loop=Executors.newSingleThreadScheduledExecutor();
    private final JwtTokens tokens;
    private final Consumer<MatchResult> results;
    private final Map<Channel,Long> unauth=new HashMap<>();
    private final Map<Channel,Player> connections=new HashMap<>();
    private final Map<String,Player> users=new HashMap<>();
    private final List<Room> rooms=new ArrayList<>();

    static final class Player {
        final String name;
        Channel channel;
        Instant expires;
        Room room;
        long offlineAt, lastGuess, bestAt=Long.MAX_VALUE;
        int attempts;
        Integer best;
        boolean forfeited;
        String hint="";
        Player(String name) { this.name=name; }
    }
    static final class Room {
        final String id=UUID.randomUUID().toString();
        final List<Player> players=new ArrayList<>();
        String phase="WAITING";
        long deadline=0;
        GuessRound round;
        String winner;
        MatchResult result;
    }

    public GameEngine(JwtTokens tokens,Consumer<MatchResult> results) {
        this.tokens=tokens; this.results=results;
        loop.scheduleAtFixedRate(() -> { try { tick(); } catch(Exception e) { log.error("Tick error",e); } },100,100,TimeUnit.MILLISECONDS);
    }
    public void connected(Channel ch) { loop.execute(() -> {
        if(unauth.size()+connections.size()>=256) ch.close();
        else unauth.put(ch,now()+10_000);
    }); }
    public void disconnected(Channel ch) { loop.execute(() -> {
        unauth.remove(ch);
        var p=connections.remove(ch);
        if(p!=null && p.channel==ch) {
            p.channel=null; p.offlineAt=now();
            log.info("Disconnected {}",p.name);
            if(p.room==null) users.remove(p.name,p);
        }
    }); }
    public void receive(Channel ch,String line) { loop.execute(() -> {
        if(!ch.isActive()) return;
        try {
            JsonNode msg=Protocol.JSON.readTree(line);
            if(msg==null || !msg.isObject()) { error(ch,"Invalid JSON"); return; }
            String type=msg.path("type").asText();
            var p=connections.get(ch);
            if(p==null) {
                if(!unauth.containsKey(ch)) { ch.close(); return; }
                if(!type.equals("AUTH")) { error(ch,"Authenticate first"); return; }
                authenticate(ch,msg.path("token").asText()); return;
            }
            if(!p.expires.isAfter(Instant.now())) { error(ch,"Token expired"); ch.close(); return; }
            switch(type) {
                case "JOIN" -> join(p);
                case "LEAVE" -> leave(p);
                case "GUESS" -> {
                    var v=msg.path("number");
                    if(!v.isIntegralNumber() || !v.canConvertToInt()) error(ch,"Enter an integer from 1 to 100");
                    else guess(p,v.asInt());
                }
                case "PING" -> send(ch,Protocol.message("PONG"));
                default -> error(ch,"Unknown message");
            }
        } catch(Exception e) { error(ch,"Invalid message"); }
    }); }
    private void authenticate(Channel ch,String token) {
        try {
            var jwt=tokens.verify(token);
            var p=users.computeIfAbsent(jwt.getSubject(),Player::new);
            if(p.channel!=null && p.channel!=ch) {
                connections.remove(p.channel); p.channel.close();
            }
            p.channel=ch; p.expires=jwt.getExpiresAt(); p.offlineAt=0;
            unauth.remove(ch); connections.put(ch,p);
            send(ch,Protocol.message("AUTH_OK").put("username",p.name).put("inRoom",p.room!=null));
            if(p.room!=null) state(p);
            log.info("Authenticated {}",p.name);
        } catch(Exception ex) { error(ch,"Invalid token"); ch.close(); }
    }
    private void join(Player p) {
        if(p.room!=null) {
            if(p.room.phase.equals("FINISHED")) detach(p);
            else { state(p); return; }
        }
        var room=rooms.stream().filter(r -> (r.phase.equals("WAITING")||r.phase.equals("COUNTDOWN")) && r.players.size()<8)
            .findFirst().orElseGet(() -> { var r=new Room(); rooms.add(r); return r; });
        p.room=room; room.players.add(p);
        p.attempts=0; p.best=null; p.bestAt=Long.MAX_VALUE; p.lastGuess=0; p.forfeited=false; p.hint="";
        if(room.players.size()>=2 && room.phase.equals("WAITING")) {
            room.phase="COUNTDOWN"; room.deadline=now()+5000;
        }
        state(p);
    }
    private void detach(Player p) {
        var r=p.room;
        if(r==null) return;
        r.players.remove(p); p.room=null;
        if(p.channel==null) users.remove(p.name,p);
        if(r.players.isEmpty()) rooms.remove(r);
        else if(r.phase.equals("COUNTDOWN") && r.players.size()<2) { r.phase="WAITING"; r.deadline=0; }
    }
    private void leave(Player p) {
        if(p.room!=null && p.room.phase.equals("PLAYING")) {
            p.forfeited=true; p.hint="LEFT";
            // Until the round ends this user cannot enter another match.
            state(p);
        } else detach(p);
        if(p.room==null) send(p.channel,Protocol.message("LEFT"));
    }
    private void guess(Player p,int value) {
        var r=p.room;
        if(r==null || !r.phase.equals("PLAYING") || p.forfeited || now()>=r.deadline) { error(p.channel,"Round is not active"); return; }
        if(value<1 || value>100) { error(p.channel,"Enter a number from 1 to 100"); return; }
        long n=now();
        if(n-p.lastGuess<200) { error(p.channel,"Too many guesses"); return; }
        p.lastGuess=n; p.attempts++;
        if(p.best==null || r.round.distance(value)<r.round.distance(p.best)) { p.best=value; p.bestAt=n; }
        p.hint=r.round.guess(value).name();
        send(p.channel,Protocol.message("HINT").put("hint",p.hint).put("number",value).put("attempts",p.attempts));
        if(p.hint.equals("CORRECT")) finish(r,p);
    }
    private void tick() {
        long n=now();
        for(var entry:new ArrayList<>(unauth.entrySet())) if(n>=entry.getValue()) { unauth.remove(entry.getKey()); entry.getKey().close(); }
        for(var p:new ArrayList<>(connections.values())) if(!p.expires.isAfter(Instant.now())) p.channel.close();
        for(var r:new ArrayList<>(rooms)) {
            for(var p:new ArrayList<>(r.players)) {
                if(p.channel==null && n-p.offlineAt>=20_000) {
                    if(r.phase.equals("PLAYING")) p.forfeited=true; else if(!r.phase.equals("FINISHED")) detach(p);
                }
            }
            if(r.players.isEmpty()) continue;
            if(r.phase.equals("COUNTDOWN") && n>=r.deadline) {
                if(r.players.stream().filter(p -> p.channel!=null).count()<2) {
                    for(var p:new ArrayList<>(r.players)) if(p.channel==null) detach(p);
                    r.phase="WAITING"; r.deadline=0;
                } else {
                    for(var p:new ArrayList<>(r.players)) if(p.channel==null) detach(p);
                    r.phase="PLAYING"; r.deadline=n+60_000; r.round=new GuessRound(ThreadLocalRandom.current().nextInt(1,101));
                    log.info("Match {} starts with {} players",r.id,r.players.size());
                }
            }
            if(r.phase.equals("PLAYING") && (n>=r.deadline || r.players.stream().allMatch(p -> p.forfeited))) finish(r,null);
            if(r.phase.equals("FINISHED") && n>=r.deadline) {
                for(var p:new ArrayList<>(r.players)) {
                    detach(p);
                    if(p.channel!=null) send(p.channel,Protocol.message("LEFT"));
                }
                continue;
            }
            for(var p:r.players) state(p);
        }
    }
    private Comparator<Player> ranking(Room r) {
        return Comparator.comparingInt((Player p) -> p.forfeited || p.best==null?Integer.MAX_VALUE:r.round.distance(p.best))
                .thenComparingInt(p -> p.attempts).thenComparingLong(p -> p.bestAt).thenComparing(p -> p.name);
    }
    private void finish(Room r,Player first) {
        if(!r.phase.equals("PLAYING")) return;
        var sorted=new ArrayList<>(r.players);
        sorted.sort(ranking(r));
        Player winner=first!=null?first:sorted.stream().filter(p -> !p.forfeited && p.best!=null).findFirst().orElse(null);
        if(winner!=null) { sorted.remove(winner); sorted.addFirst(winner); }
        r.winner=winner==null?null:winner.name;
        var entries=new ArrayList<MatchResult.Entry>();
        for(int i=0;i<sorted.size();i++) {
            var p=sorted.get(i);
            int points=p.forfeited || winner==null?0:i==0?10:i==1 && p.best!=null?5:1;
            entries.add(new MatchResult.Entry(p.name,p.attempts,points,p.best));
        }
        r.result=new MatchResult(r.id,r.round.secret(),r.winner,entries);
        r.phase="FINISHED"; r.deadline=now()+30_000;
        results.accept(r.result);
        log.info("Match {} finished, winner={}",r.id,r.winner);
    }
    private void state(Player p) {
        var r=p.room;
        if(r==null || p.channel==null || !p.channel.isWritable()) return;
        var node=Protocol.message("STATE").put("phase",r.phase).put("roomId",r.id)
                .put("remainingMs",Math.max(0,r.deadline-now())).put("attempts",p.attempts).put("hint",p.hint).put("forfeited",p.forfeited);
        var list=node.putArray("players");
        for(var other:r.players) list.addObject().put("username",other.name).put("connected",other.channel!=null).put("attempts",other.attempts).put("forfeited",other.forfeited);
        if(r.result!=null) node.set("result",Protocol.JSON.valueToTree(r.result));
        send(p.channel,node);
    }
    private void error(Channel ch,String text) { send(ch,Protocol.message("ERROR").put("message",text)); }
    private void send(Channel ch,ObjectNode node) { if(ch!=null && ch.isActive() && ch.isWritable()) ch.writeAndFlush(node.toString()+"\n"); }
    private long now() { return System.nanoTime()/1_000_000; }
    @Override public void close() { loop.shutdownNow(); }
}
