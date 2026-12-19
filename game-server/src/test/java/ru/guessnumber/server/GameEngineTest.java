package ru.guessnumber.server;

import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import ru.guessnumber.common.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.concurrent.*;
import java.util.function.Predicate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GameEngineTest {
    private static final String KEY="local-test-secret-not-for-deploy-0123456789";

    @Test void matchAndReconnect() throws Exception {
        var tokens=new JwtTokens(KEY);
        var results=new LinkedBlockingQueue<MatchResult>();
        try(var engine=new GameEngine(tokens,results::add)) {
            var a=new EmbeddedChannel();
            var b=new EmbeddedChannel();
            authenticate(engine,tokens,a,"alice");
            authenticate(engine,tokens,b,"bob");
            engine.receive(a,"{\"type\":\"JOIN\"}");
            engine.receive(b,"{\"type\":\"JOIN\"}");
            var initial=await(a,m->phase(m,"PLAYING"),8);
            assertFalse(initial.has("result"));
            assertFalse(initial.has("secret"));
            engine.disconnected(b);
            b.finishAndReleaseAll();
            b=new EmbeddedChannel();
            authenticate(engine,tokens,b,"bob");
            var resumed=await(b,m->phase(m,"PLAYING"),3);
            assertEquals(initial.path("roomId").asText(),resumed.path("roomId").asText());
            int low=1,high=100;
            while(low<=high) {
                int n=(low+high)/2;
                engine.receive(a,"{\"type\":\"GUESS\",\"number\":"+n+"}");
                var hint=await(a,m->m.path("type").asText().equals("HINT"),3).path("hint").asText();
                if(hint.equals("CORRECT"))break;
                if(hint.equals("HIGHER"))low=n+1; else high=n-1;
                Thread.sleep(250);
            }
            var result=results.poll(3,TimeUnit.SECONDS);
            assertNotNull(result);
            assertEquals("alice",result.winner());
            assertEquals(10,result.players().getFirst().points());
            var finished=await(b,m->phase(m,"FINISHED"),3);
            assertEquals(result.secret(),finished.path("result").path("secret").asInt());
            a.finishAndReleaseAll(); b.finishAndReleaseAll();
        }
    }

    @Test void fiftyAuthenticatedPlayersReceiveState() throws Exception {
        var tokens=new JwtTokens(KEY);
        try(var engine=new GameEngine(tokens,r->{})) {
            var channels=new ArrayList<EmbeddedChannel>();
            try {
                for(int i=0;i<50;i++) {
                    var ch=new EmbeddedChannel();
                    channels.add(ch);
                    authenticate(engine,tokens,ch,"load_"+i);
                    engine.receive(ch,"{\"type\":\"JOIN\"}");
                }
                for(var ch:channels) {
                    var state=await(ch,m->m.path("type").asText().equals("STATE"),3);
                    assertTrue(state.path("players").size()<=8);
                }
            } finally { channels.forEach(EmbeddedChannel::finishAndReleaseAll); }
        }
    }

    @Test void tamperedJwtRejected() {
        var tokens=new JwtTokens(KEY);
        String token=tokens.issue("alice");
        assertEquals("alice",tokens.verify(token).getSubject());
        var wrong=new JwtTokens("another-local-test-key-just-for-test-012345");
        assertThrows(RuntimeException.class,()->wrong.verify(token));
    }
    private static boolean phase(JsonNode m,String phase) {
        return m.path("type").asText().equals("STATE")&&m.path("phase").asText().equals(phase);
    }
    private static void authenticate(GameEngine engine,JwtTokens tokens,EmbeddedChannel ch,String name) throws Exception {
        engine.connected(ch);
        engine.receive(ch,Protocol.message("AUTH").put("token",tokens.issue(name)).toString());
        await(ch,m->m.path("type").asText().equals("AUTH_OK"),3);
    }
    private static JsonNode await(EmbeddedChannel ch,Predicate<JsonNode> p,int seconds) throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while(System.nanoTime()<end) {
            ch.runPendingTasks();
            String line=ch.readOutbound();
            if(line!=null) {
                JsonNode node=Protocol.JSON.readTree(line);
                if(p.test(node))return node;
            } else Thread.sleep(10);
        }
        throw new AssertionError("Expected message not received");
    }
}
