package ru.guessnumber.android;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.net.ssl.*;
import java.util.function.Consumer;

final class GameConnection implements AutoCloseable {
    private final ServerConfig config;
    private final String token;
    private final Consumer<JSONObject> messages;
    private final Consumer<String> status;
    private final ScheduledExecutorService writer=Executors.newSingleThreadScheduledExecutor();
    private volatile boolean running=true,authenticated=false;
    private volatile Socket socket;
    private volatile BufferedWriter output;
    private final Thread reader;

    GameConnection(ServerConfig config,String token,Consumer<JSONObject> messages,Consumer<String> status) {
        this.config=config; this.token=token; this.messages=messages; this.status=status;
        reader=new Thread(this::connectLoop,"game-reader"); reader.start();
        writer.scheduleAtFixedRate(() -> { if(authenticated) write(socket,"PING",null); },5,5,TimeUnit.SECONDS);
    }
    private void connectLoop() {
        while(running) {
            Socket s=null;
            try {
                status.accept("Подключение...");
                s=new Socket(); socket=s;
                s.connect(new InetSocketAddress(config.host(),config.gamePort()),5000);
                s.setSoTimeout(20000); s.setTcpNoDelay(true);
                if(config.tls()) {
                    var factory=(SSLSocketFactory)SSLSocketFactory.getDefault();
                    var secure=(SSLSocket)factory.createSocket(s,config.host(),config.gamePort(),true);
                    s=secure; socket=s;
                    var params=secure.getSSLParameters();
                    params.setEndpointIdentificationAlgorithm("HTTPS"); secure.setSSLParameters(params);
                    secure.startHandshake();
                }
                if(!running) break;
                output=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8));
                synchronized(this) {
                    output.write(new JSONObject().put("type","AUTH").put("token",token).toString()); output.newLine(); output.flush();
                }
                var in=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));
                String line;
                while(running && (line=in.readLine())!=null) {
                    var msg=new JSONObject(line);
                    if(msg.optString("type").equals("AUTH_OK")) { authenticated=true; status.accept("В сети"); }
                    if(!authenticated && msg.optString("type").equals("ERROR")) {
                        status.accept("Сессия истекла. Войдите заново.");
                        messages.accept(msg); running=false; break;
                    }
                    messages.accept(msg);
                }
            } catch(Exception e) {
                if(running) status.accept("Нет связи. Переподключение...");
            } finally {
                authenticated=false; output=null;
                if(s!=null) try { s.close(); } catch(IOException ignored) {}
                socket=null;
            }
            if(running) {
                status.accept("Нет связи. Переподключение...");
                try { Thread.sleep(1500); } catch(InterruptedException ignored) { break; }
            }
        }
    }
    boolean isConnected() { return authenticated; }
    void send(String type,Integer number) {
        Socket target=socket;
        if(!authenticated || !running || target==null) { status.accept("Нет соединения"); return; }
        try { writer.execute(() -> write(target,type,number)); } catch(RejectedExecutionException ignored) {}
    }
    private synchronized void write(Socket target,String type,Integer number) {
        if(!running || !authenticated || target==null || target!=socket || output==null) return;
        try {
            var json=new JSONObject().put("type",type);
            if(number!=null) json.put("number",number);
            output.write(json.toString()); output.newLine(); output.flush();
        } catch(Exception e) { try { target.close(); } catch(IOException ignored2) {} }
    }
    @Override public void close() {
        running=false; authenticated=false;
        var s=socket; if(s!=null) try { s.close(); } catch(IOException ignored) {}
        reader.interrupt(); writer.shutdownNow();
    }
}
