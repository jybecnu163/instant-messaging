package com.example.im.message;

import java.util.LinkedHashMap;
import java.util.Map;

public class AiReplyEvent {

    private final long senderId;
    private final String clientMsgId;
    private final String msgId;
    private final int conversationType;
    private final Long groupId;
    private final long toUserId;
    private final String content;
    private final Map<String, Object> extra;

    public AiReplyEvent(long senderId, String clientMsgId, String msgId,
                        int conversationType, Long groupId, long toUserId,
                        String content, Map<String, Object> extra) {
        this.senderId = senderId;
        this.clientMsgId = clientMsgId;
        this.msgId = msgId;
        this.conversationType = conversationType;
        this.groupId = groupId;
        this.toUserId = toUserId;
        this.content = content;
        this.extra = extra == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extra);
    }

    public long getSenderId() {
        return senderId;
    }

    public String getClientMsgId() {
        return clientMsgId;
    }

    public String getMsgId() {
        return msgId;
    }

    public int getConversationType() {
        return conversationType;
    }

    public Long getGroupId() {
        return groupId;
    }

    public long getToUserId() {
        return toUserId;
    }

    public String getContent() {
        return content;
    }

    public Map<String, Object> getExtra() {
        return extra;
    }
}
