package com.example.im.common;

public final class ConversationIds {

    private ConversationIds() {
    }

    public static String p2p(long userA, long userB) {
        long min = Math.min(userA, userB);
        long max = Math.max(userA, userB);
        return "P_" + min + "_" + max;
    }

    public static String group(long groupId) {
        return "G_" + groupId;
    }

    public static boolean isGroup(String conversationId) {
        return conversationId != null && conversationId.startsWith("G_");
    }
}
