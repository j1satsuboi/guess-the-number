package ru.guessnumber.android;

import android.app.Activity;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    private static final int BG=0xff111827, CARD=0xff202b3c, INK=0xfff8fafc, MUTED=0xffa4b4c9, ACCENT=0xffa5f3fc;
    private final ExecutorService http=Executors.newSingleThreadExecutor();
    private LinearLayout root;
    private TextView status, phase, timer, players, hint, attempts;
    private EditText guessInput;
    private Button guessButton, playButton;
    private SharedPreferences prefs;
    private ServerConfig config;
    private ApiClient api;
    private GameConnection game;
    private String token,username,screen="",connectionStatus="Отключено";
    private JSONObject lastState;
    private int generation;
    private boolean exitRequested;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("server",MODE_PRIVATE);
        showLogin();
    }
    private int dp(int n) { return (int)(n*getResources().getDisplayMetrics().density+.5f); }
    private GradientDrawable bg(int color,int radius) { var d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d; }
    private void page(String name,String title,String subtitle) {
        screen=name;
        var scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(22),dp(40),dp(22),dp(28));
        if(android.os.Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,insets) -> {
            var bars=insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(22),dp(24)+bars.top,dp(22),dp(24)+bars.bottom); return insets;
        });
        scroll.addView(root); setContentView(scroll);
        text("GUESS / NUMBER",13,ACCENT,true);
        text(title,30,INK,true);
        text(subtitle,15,MUTED,false);
        status=text(connectionStatus,13,ACCENT,false);
    }
    private TextView text(String value,int size,int color,boolean bold) {
        var t=new TextView(this); t.setText(value);t.setTextColor(color);t.setTextSize(size);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        var lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(8)); root.addView(t,lp);return t;
    }
    private EditText input(String placeholder,String value,int type) {
        var e=new EditText(this);e.setSingleLine(true);e.setHint(placeholder);e.setText(value);e.setTextColor(INK);e.setHintTextColor(MUTED);
        e.setInputType(type);e.setBackground(bg(CARD,12));e.setPadding(dp(14),dp(12),dp(14),dp(12));
        var lp=new LinearLayout.LayoutParams(-1,dp(52));lp.setMargins(0,dp(4),0,dp(8));root.addView(e,lp);return e;
    }
    private Button button(String label,boolean primary,Runnable action) {
        var b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?BG:INK);
        b.setBackground(bg(primary?ACCENT:CARD,12)); b.setOnClickListener(v -> action.run());
        var lp=new LinearLayout.LayoutParams(-1,dp(50));lp.setMargins(0,dp(4),0,dp(8));root.addView(b,lp);return b;
    }
    private void showLogin() {
        page("login","Вход в игру","Угадайте число быстрее соперников.");
        var host=input("Адрес сервера",prefs.getString("host","10.0.2.2"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        var web=input("REST порт",prefs.getString("web","8080"),InputType.TYPE_CLASS_NUMBER);
        var netty=input("TCP порт",prefs.getString("game","9000"),InputType.TYPE_CLASS_NUMBER);
        var tls=new Switch(this);tls.setText("Защищённое соединение TLS");tls.setChecked(!BuildConfig.DEBUG || prefs.getBoolean("tls",false));tls.setEnabled(BuildConfig.DEBUG);root.addView(tls);
        var login=input("Имя пользователя (3–24 символа)","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        var password=input("Пароль (от 6 символов)","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        var buttons=new Button[2];
        Consumer<Boolean> action=register -> {
            try {
                config=new ServerConfig(host.getText().toString().trim(),Integer.parseInt(web.getText().toString()),Integer.parseInt(netty.getText().toString()),tls.isChecked());
                api=new ApiClient(config);
                prefs.edit().putString("host",config.host()).putString("web",String.valueOf(config.webPort())).putString("game",String.valueOf(config.gamePort())).putBoolean("tls",config.tls()).apply();
                var payload=new JSONObject().put("username",login.getText().toString().trim()).put("password",password.getText().toString());
                int g=generation;
                buttons[0].setEnabled(false);buttons[1].setEnabled(false);status.setText("Подождите...");
                http.execute(() -> {
                    try {
                        var answer=new JSONObject(api.request(register?"/auth/register":"/auth/login",null,payload));
                        runOnUiThread(() -> { if(g!=generation || !screen.equals("login"))return;token=answer.optString("token");username=answer.optString("username");password.setText("");startConnection();showMenu(); });
                    } catch(Exception ex) { runOnUiThread(() -> { if(g==generation && screen.equals("login")) { status.setText(errorText(ex));buttons[0].setEnabled(true);buttons[1].setEnabled(true); } }); }
                });
            } catch(Exception ex) { status.setText(errorText(ex)); }
        };
        buttons[0]=button("Войти",true,()->action.accept(false));
        buttons[1]=button("Регистрация",false,()->action.accept(true));
    }
    private void startConnection() {
        int g=++generation;
        game=new GameConnection(config,token,msg -> runOnUiThread(() -> { if(g==generation) onMessage(msg); }),
            value -> runOnUiThread(() -> { if(g==generation) { connectionStatus=value; if(status!=null)status.setText(value); if(playButton!=null)playButton.setEnabled(game!=null && game.isConnected()); refreshGuessButton(); } }));
    }
    private void showMenu() {
        page("menu","Привет, "+username,"Один раунд · 60 секунд · числа от 1 до 100");
        playButton=button("Найти игру",true,()-> { if(game!=null && game.isConnected()) { showGame();game.send("JOIN",null); } });
        playButton.setEnabled(game!=null && game.isConnected());
        button("Мой профиль",false,this::showProfile);
        button("Таблица лидеров",false,this::showLeaderboard);
        button("История матчей",false,this::showHistory);
        button("Выйти",false,this::logout);
    }
    private void showGame() {
        page("game","Игровая комната","Сервер загадывает число от 1 до 100");
        phase=text("Поиск соперников...",21,INK,true);
        timer=text("—",36,ACCENT,true);
        players=text("",15,MUTED,false);
        attempts=text("Попытки: 0",15,MUTED,false);
        hint=text("Ждём начала матча",19,INK,true);
        guessInput=input("Число от 1 до 100","",InputType.TYPE_CLASS_NUMBER);
        guessButton=button("Отправить",true,()-> {
            try { int n=Integer.parseInt(guessInput.getText().toString()); if(n<1||n>100)throw new IllegalArgumentException(); game.send("GUESS",n);guessInput.setText(""); }
            catch(Exception e) { hint.setText("Введите целое число от 1 до 100"); }
        });
        guessButton.setEnabled(false);
        button("Выйти из комнаты",false,()-> { if(game!=null)game.send("LEAVE",null); });
    }
    private void showResult(JSONObject result) {
        page("result","Раунд завершён","Загаданное число: "+result.optInt("secret"));
        String winner=result.optString("winner","");
        text(winner.isEmpty()||winner.equals("null")?"Нет победителя":winner.equals(username)?"Вы победили!":"Победитель: "+winner,25,ACCENT,true);
        var entries=result.optJSONArray("players");
        if(entries!=null)for(int i=0;i<entries.length();i++) {
            var p=entries.optJSONObject(i); if(p!=null) text((i+1)+". "+p.optString("username")+"  •  "+p.optInt("attempts")+" попыток  •  +"+p.optInt("points"),16,INK,false);
        }
        button("Играть снова",true,()-> { if(game.isConnected()){lastState=null;showGame();game.send("JOIN",null);} });
        button("В меню",false,()-> { exitRequested=true;game.send("LEAVE",null); });
    }
    private void onMessage(JSONObject msg) {
        switch(msg.optString("type")) {
            case "AUTH_OK" -> { if(!msg.optBoolean("inRoom") && screen.equals("game") && lastState!=null){lastState=null;showMenu();} }
            case "STATE" -> {
                lastState=msg;
                String p=msg.optString("phase");
                if(p.equals("FINISHED")) {
                    if(!screen.equals("result")) { var r=msg.optJSONObject("result"); if(r!=null)showResult(r); }
                } else {
                    if(!screen.equals("game"))showGame();
                    updateGame(msg);
                }
            }
            case "HINT" -> { if(screen.equals("game"))hint.setText(hintText(msg.optString("hint"))); }
            case "LEFT" -> { lastState=null;if(screen.equals("game")||exitRequested){exitRequested=false;showMenu();} }
            case "ERROR" -> { if(status!=null)status.setText(msg.optString("message")); }
        }
    }
    private String hintText(String h) {
        return switch(h) {
            case "HIGHER" -> "↑ Загаданное число больше";
            case "LOWER" -> "↓ Загаданное число меньше";
            case "CORRECT" -> "Вы угадали!";
            case "LEFT" -> "Вы покинули матч, дождитесь результата";
            default -> "Введите свой вариант";
        };
    }
    private void updateGame(JSONObject m) {
        String p=m.optString("phase");
        phase.setText(switch(p) { case "COUNTDOWN" -> "Матч скоро начнётся";case "PLAYING" -> "Угадайте число";default -> "Поиск соперников..."; });
        timer.setText(p.equals("WAITING")?"—":String.format(java.util.Locale.ROOT,"%02d сек",(m.optLong("remainingMs")+999)/1000));
        var list=m.optJSONArray("players");var s=new StringBuilder("Игроки: ");
        if(list!=null)for(int i=0;i<list.length();i++) { var v=list.optJSONObject(i);if(v!=null)s.append("\n").append(v.optString("username")).append(v.optBoolean("connected")?"  •  ":"  (нет связи)  •  ").append(v.optInt("attempts")).append(" попыток"); }
        players.setText(s.toString()); attempts.setText("Попытки: "+m.optInt("attempts"));
        hint.setText(p.equals("PLAYING")?hintText(m.optString("hint")):"Ждём начала матча");
        refreshGuessButton();
    }
    private void refreshGuessButton() {
        if(screen.equals("game") && guessButton!=null)guessButton.setEnabled(game!=null&&game.isConnected()&&lastState!=null&&lastState.optString("phase").equals("PLAYING")&&!lastState.optBoolean("forfeited"));
    }
    private void showProfile() {
        page("profile","Мой профиль",username);
        fetch("/users/me","profile",body->{var p=new JSONObject(body);text("Рейтинг: "+p.optInt("rating"),26,ACCENT,true);text("Матчей: "+p.optInt("games")+"\nПобед: "+p.optInt("wins"),19,INK,false);});
        button("Назад",false,this::showMenu);
    }
    private void showLeaderboard() {
        page("leaderboard","Таблица лидеров","50 лучших игроков");
        fetch("/leaderboard","leaderboard",body->{var a=new JSONArray(body);for(int i=0;i<a.length();i++){var p=a.getJSONObject(i);text((i+1)+". "+p.optString("username")+"  •  "+p.optInt("rating")+" очков",17,INK,false);}});
        button("Назад",false,this::showMenu);
    }
    private void showHistory() {
        page("history","История матчей","Последние 30 игр");
        fetch("/matches/history","history",body->{var a=new JSONArray(body);if(a.length()==0)text("Матчей пока нет",17,MUTED,false);for(int i=0;i<a.length();i++){var p=a.getJSONObject(i);text(p.optString("playedAt")+"\nЧисло: "+p.optInt("secret")+" · "+p.optInt("attempts")+" попыток · +"+p.optInt("points"),15,INK,false);}});
        button("Назад",false,this::showMenu);
    }
    @FunctionalInterface interface Render { void run(String body) throws Exception; }
    private void fetch(String path,String target,Render render) {
        int g=generation;String t=token;ApiClient current=api;
        http.execute(()->{
            try { String body=current.request(path,t,null);runOnUiThread(()->{if(g==generation && screen.equals(target))try{render.run(body);}catch(Exception e){status.setText(errorText(e));}}); }
            catch(Exception e){runOnUiThread(()->{if(g==generation && screen.equals(target))status.setText(errorText(e));});}
        });
    }
    private String errorText(Exception e) { return e.getMessage()==null?"Ошибка соединения":e.getMessage(); }
    private void logout() { generation++;exitRequested=false;if(game!=null)game.close();game=null;token=null;lastState=null;connectionStatus="Отключено";showLogin(); }
    @Override public void onBackPressed() {
        if(screen.equals("game")) { if(game!=null)game.send("LEAVE",null); }
        else if(screen.equals("result")) { if(game!=null){exitRequested=true;game.send("LEAVE",null);} }
        else if(screen.equals("menu")) logout();
        else if(screen.equals("login"))super.onBackPressed();
        else showMenu();
    }
    @Override protected void onDestroy() { generation++;if(game!=null)game.close();http.shutdownNow();super.onDestroy(); }
}
