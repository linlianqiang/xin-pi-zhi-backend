package com.xinpizhi.community.learning;

public class ApiError extends RuntimeException {
    public final int status;
    public final String code;
    public ApiError(int status, String code, String message) { super(message); this.status=status; this.code=code; }
    public static ApiError bad(String message) { return new ApiError(400,"VALIDATION_ERROR",message); }
    public static ApiError missing() { return new ApiError(404,"NOT_FOUND","资源不存在"); }
    public static ApiError conflict(String code) { return new ApiError(409,code,"请求与当前状态冲突"); }
}
