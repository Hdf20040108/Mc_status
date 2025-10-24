package fun.skyandsea.mc_status.model;

import com.fasterxml.jackson.databind.JsonNode;

public class ServerStatus {
    private boolean online;
    private String motd;
    private int playersOnline;
    private int playersMax;
    private String version;
    private long latency;
    private String error;
    private JsonNode rawJson;

    // 新增用于 ping 测量（服务器到 Minecraft 服务器的 ping，毫秒）
    private Long ping;

    // 如果客户端提供时间戳，我们会回显以便客户端计算 RTT
    private Long clientTimestamp;

    // 服务器返回的时间戳（毫秒）
    private Long serverTimestamp;

    public boolean isOnline() { return online; }
    public void setOnline(boolean online) { this.online = online; }

    public String getMotd() { return motd; }
    public void setMotd(String motd) { this.motd = motd; }

    public int getPlayersOnline() { return playersOnline; }
    public void setPlayersOnline(int playersOnline) { this.playersOnline = playersOnline; }

    public int getPlayersMax() { return playersMax; }
    public void setPlayersMax(int playersMax) { this.playersMax = playersMax; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public long getLatency() { return latency; }
    public void setLatency(long latency) { this.latency = latency; }

    public String getError() { return error; }
    public void setError(String error) { this.error = error; }

    public JsonNode getRawJson() { return rawJson; }
    public void setRawJson(JsonNode rawJson) { this.rawJson = rawJson; }

    public Long getPing() { return ping; }
    public void setPing(Long ping) { this.ping = ping; }

    public Long getClientTimestamp() { return clientTimestamp; }
    public void setClientTimestamp(Long clientTimestamp) { this.clientTimestamp = clientTimestamp; }

    public Long getServerTimestamp() { return serverTimestamp; }
    public void setServerTimestamp(Long serverTimestamp) { this.serverTimestamp = serverTimestamp; }
}