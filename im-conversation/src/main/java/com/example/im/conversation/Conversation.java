package com.example.im.conversation;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

public class Conversation {

    private String id;
    private int type;
    private long refId;
    private String name;
    private long lastMsgSeq;
    private long unread;
    private long updatedAt;

    public Conversation() {
    }

    public Conversation(String id, int type, long refId, String name, long lastMsgSeq, long unread, long updatedAt) {
        this.id = id;
        this.type = type;
        this.refId = refId;
        this.name = name;
        this.lastMsgSeq = lastMsgSeq;
        this.unread = unread;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    @JsonSerialize(using = ToStringSerializer.class)
    public long getRefId() {
        return refId;
    }

    public void setRefId(long refId) {
        this.refId = refId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getLastMsgSeq() {
        return lastMsgSeq;
    }

    public void setLastMsgSeq(long lastMsgSeq) {
        this.lastMsgSeq = lastMsgSeq;
    }

    public long getUnread() {
        return unread;
    }

    public void setUnread(long unread) {
        this.unread = unread;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }
}
