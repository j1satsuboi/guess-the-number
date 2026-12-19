package ru.guessnumber.android;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class ApiClient {
    private final ServerConfig config;
    ApiClient(ServerConfig config) { this.config=config; }
    String request(String path,String token,JSONObject data) throws Exception {
        var connection=(HttpURLConnection)new URL(config.api(path)).openConnection();
        connection.setConnectTimeout(6000); connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept","application/json");
        if(token!=null) connection.setRequestProperty("Authorization","Bearer "+token);
        try {
            if(data!=null) {
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/json");
                try(var out=connection.getOutputStream()) { out.write(data.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status=connection.getResponseCode();
            if(status<200 || status>=300) {
                String message=switch(status) {
                    case 400 -> "Некорректные данные";
                    case 401 -> "Неверный логин или пароль / токен истёк";
                    case 403 -> "Доступ запрещён";
                    case 409 -> "Имя уже занято";
                    default -> "Ошибка HTTP "+status;
                };
                throw new IOException(message);
            }
            try(var in=connection.getInputStream(); var buffer=new ByteArrayOutputStream()) {
                byte[] bytes=new byte[4096]; int n;
                while((n=in.read(bytes))!=-1) buffer.write(bytes,0,n);
                return buffer.toString("UTF-8");
            }
        } finally { connection.disconnect(); }
    }
}
