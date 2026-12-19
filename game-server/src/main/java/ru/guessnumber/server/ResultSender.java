package ru.guessnumber.server;

import ru.guessnumber.common.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.slf4j.*;

public class ResultSender implements AutoCloseable {
    private static final Logger log=LoggerFactory.getLogger(ResultSender.class);
    private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final URI endpoint=URI.create(System.getenv().getOrDefault("MATCH_API","http://127.0.0.1:8080/matches/result"));
    private final String key=System.getenv("MATCH_SECRET");
    public ResultSender() {
        if(key==null || key.length()<32) throw new IllegalArgumentException("MATCH_SECRET must contain at least 32 characters");
    }
    public void send(MatchResult result) { executor.execute(() -> attempt(result)); }
    private void attempt(MatchResult result) {
        try {
            var req=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5)).header("Content-Type","application/json")
                .header("X-Match-Key",key).POST(HttpRequest.BodyPublishers.ofString(Protocol.JSON.writeValueAsString(result))).build();
            int status=client.send(req,HttpResponse.BodyHandlers.discarding()).statusCode();
            if(status>=200 && status<300) { log.info("Saved match {}",result.matchId()); return; }
            if(status>=400 && status<500) { log.error("Match {} rejected: {}",result.matchId(),status); return; }
            log.warn("Retrying match {}: HTTP {}",result.matchId(),status);
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); return; }
        catch(Exception e) { log.warn("Retrying match {}: {}",result.matchId(),e.getClass().getSimpleName()); }
        if(!executor.isShutdown()) executor.schedule(() -> attempt(result),3,TimeUnit.SECONDS);
    }
    @Override public void close() { executor.shutdownNow(); }
}
