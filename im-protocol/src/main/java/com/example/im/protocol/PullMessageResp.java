package com.example.im.protocol;

import java.util.ArrayList;
import java.util.List;

public class PullMessageResp {

    private List<ChatMessage> messages = new ArrayList<>();
    private boolean hasMore;

    public PullMessageResp() {
    }

    public PullMessageResp(List<ChatMessage> messages, boolean hasMore) {
        this.messages = messages;
        this.hasMore = hasMore;
    }

    public List<ChatMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<ChatMessage> messages) {
        this.messages = messages;
    }

    public boolean isHasMore() {
        return hasMore;
    }

    public void setHasMore(boolean hasMore) {
        this.hasMore = hasMore;
    }
}
