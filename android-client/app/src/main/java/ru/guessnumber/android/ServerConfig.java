package ru.guessnumber.android;

record ServerConfig(String host,int webPort,int gamePort,boolean tls) {
    ServerConfig {
        if(host==null || !host.matches("[A-Za-z0-9.-]+") || webPort<1 || webPort>65535 || gamePort<1 || gamePort>65535)
            throw new IllegalArgumentException("Проверьте адрес и порты");
        if(!tls && !BuildConfig.DEBUG) throw new IllegalArgumentException("В release требуется TLS");
    }
    static ServerConfig fromBuildConfig() {
        return new ServerConfig(BuildConfig.SERVER_HOST, BuildConfig.WEB_PORT, BuildConfig.GAME_PORT, BuildConfig.SERVER_TLS);
    }
    String api(String path) {
        return (tls?"https":"http")+"://"+host+":"+webPort+path;
    }
}
