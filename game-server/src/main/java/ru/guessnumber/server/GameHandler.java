package ru.guessnumber.server;

import io.netty.channel.*;
import io.netty.handler.timeout.IdleStateEvent;

public class GameHandler extends SimpleChannelInboundHandler<String> {
    private final GameEngine engine;
    private long window=System.nanoTime();
    private int messages;
    public GameHandler(GameEngine engine) { this.engine=engine; }
    @Override public void channelActive(ChannelHandlerContext ctx) {
        engine.connected(ctx.channel());
    }
    @Override public void channelRead0(ChannelHandlerContext ctx,String line) {
        long now=System.nanoTime();
        if (now-window>1_000_000_000L) { window=now; messages=0; }
        if (++messages>25) { ctx.close(); return; }
        engine.receive(ctx.channel(),line);
    }
    @Override public void channelInactive(ChannelHandlerContext ctx) { engine.disconnected(ctx.channel()); }
    @Override public void userEventTriggered(ChannelHandlerContext ctx,Object evt) throws Exception {
        if (evt instanceof IdleStateEvent) ctx.close(); else super.userEventTriggered(ctx,evt);
    }
    @Override public void exceptionCaught(ChannelHandlerContext ctx,Throwable cause) { ctx.close(); }
}
