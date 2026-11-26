package com.example.im.protocol;

public class SendMessageResp {

    private String clientMsgId;
    private String msgId;
    private long seq;
    private long createdAt;

    public SendMessageResp() {
    }

    public SendMessageResp(String msgId, long seq, long createdAt) {
        this.msgId = msgId;
        this.seq = seq;
        this.createdAt = createdAt;
    }

    public SendMessageResp(String clientMsgId, String msgId, long seq, long createdAt) {
        this.clientMsgId = clientMsgId;
        this.msgId = msgId;
        this.seq = seq;
        this.createdAt = createdAt;
    }

    public String getClientMsgId() {
        return clientMsgId;
    }

    public void setClientMsgId(String clientMsgId) {
        this.clientMsgId = clientMsgId;
    }

    public String getMsgId() {
        return msgId;
    }

    public void setMsgId(String msgId) {
        this.msgId = msgId;
    }

    public long getSeq() {
        return seq;
    }

    public void setSeq(long seq) {
        this.seq = seq;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
