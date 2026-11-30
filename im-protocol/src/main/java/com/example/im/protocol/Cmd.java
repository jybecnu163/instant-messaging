package com.example.im.protocol;

public enum Cmd {
    LOGIN,
    LOGIN_ACK,
    MSG_SEND,
    MSG_SEND_ACK,
    MSG_PUSH,
    MSG_ACK,
    MSG_PULL,
    MSG_PULL_RESP,
    MSG_RECALL,
    MSG_EDIT,
    MSG_UPDATED,
    TYPING,
    GROUP_JOIN,
    GROUP_UPDATE,
    HEARTBEAT,
    ERROR
}
