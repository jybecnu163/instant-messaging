package com.example.im.common;

public enum ErrorCode {

    SUCCESS(0, "ok"),
    PARAM_ERROR(400, "参数错误"),
    UNAUTHORIZED(401, "未登录或 token 无效"),
    FORBIDDEN(403, "无权限"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "资源冲突"),
    INTERNAL_ERROR(500, "服务内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
