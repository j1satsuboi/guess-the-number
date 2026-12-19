package ru.guessnumber.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.LineBasedFrameDecoder;
import io.netty.handler.codec.string.*;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.CharsetUtil;
import ru.guessnumber.common.JwtTokens;
import java.io.File;
import java.util.concurrent.TimeUnit;

public class GameServerApplication {
    public static void main(String[] args) throws Exception {
        var tokens=new JwtTokens(System.getenv("JWT_SECRET"));
        var resultSender=new ResultSender();
        var engine=new GameEngine(tokens,resultSender::send);
        var boss=new NioEventLoopGroup(1);
        var workers=new NioEventLoopGroup(4);
        String cert=System.getenv("GAME_TLS_CERT"), key=System.getenv("GAME_TLS_KEY");
        if ((cert==null)!=(key==null)) throw new IllegalArgumentException("Set both GAME_TLS_CERT and GAME_TLS_KEY");
        final SslContext ssl=cert==null?null:SslContextBuilder.forServer(new File(cert),new File(key)).build();
        var server=new ServerBootstrap().group(boss,workers).channel(NioServerSocketChannel.class)
            .option(ChannelOption.SO_BACKLOG,128)
            .childOption(ChannelOption.TCP_NODELAY,true)
            .childOption(ChannelOption.SO_KEEPALIVE,true)
            .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK,new WriteBufferWaterMark(32768,65536))
            .childHandler(new ChannelInitializer<SocketChannel>() {
                @Override public void initChannel(SocketChannel ch) {
                    var p=ch.pipeline();
                    if(ssl!=null) p.addLast(ssl.newHandler(ch.alloc()));
                    p.addLast(new IdleStateHandler(30,0,0,TimeUnit.SECONDS));
                    p.addLast(new LineBasedFrameDecoder(8192),new StringDecoder(CharsetUtil.UTF_8),new StringEncoder(CharsetUtil.UTF_8),new GameHandler(engine));
                }
            });
        String host=System.getenv().getOrDefault("GAME_BIND","127.0.0.1");
        int port=Integer.parseInt(System.getenv().getOrDefault("GAME_PORT","9000"));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            boss.shutdownGracefully(); workers.shutdownGracefully(); engine.close(); resultSender.close();
        }));
        try {
            var channel=server.bind(host,port).sync().channel();
            System.out.printf("Netty listening on %s:%d (TLS=%s)%n",host,port,ssl!=null);
            channel.closeFuture().sync();
        } finally { boss.shutdownGracefully(); workers.shutdownGracefully(); engine.close(); resultSender.close(); }
    }
}
