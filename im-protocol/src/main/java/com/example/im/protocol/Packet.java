package com.example.im.protocol;

import com.example.im.common.JsonUtils;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Packet {

    private Cmd cmd;
    private String requestId;
    private long timestamp = System.currentTimeMillis();
    private Map<String, String> headers = new LinkedHashMap<>();
    private JsonNode body;

    public Packet() {
    }

    public static Packet of(Cmd cmd, Object body) {
        Packet packet = new Packet();
        packet.setCmd(cmd);
        packet.setBody(JsonUtils.mapper().valueToTree(body));
        return packet;
    }

    public static Packet fromJson(String json) {
        return JsonUtils.fromJson(json, Packet.class);
    }

    public String toJson() {
        return JsonUtils.toJson(this);
    }

    public <T> T bodyAs(Class<T> type) {
        if (body == null || body.isNull()) {
            return null;
        }
        return JsonUtils.mapper().convertValue(body, type);
    }

    public Cmd getCmd() {
        return cmd;
    }

    public void setCmd(Cmd cmd) {
        this.cmd = cmd;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public Map<String, String> getHeaders() {
        if (headers == null) {
            headers = new LinkedHashMap<>();
        }
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers;
    }

    public JsonNode getBody() {
        return body;
    }

    public void setBody(JsonNode body) {
        this.body = body;
    }
}
