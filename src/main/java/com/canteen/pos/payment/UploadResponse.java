package com.canteen.pos.payment;

/**
 * 上传离线交易后的应答。code 约定与设计文档 8.6 节一致：
 * 0 成功、1001 重复交易（视为成功）、其余为失败。
 */
public class UploadResponse {

    private final int code;
    private final String message;

    private UploadResponse(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public static UploadResponse ok(String message) {
        return new UploadResponse(0, message);
    }

    public static UploadResponse of(int code, String message) {
        return new UploadResponse(code, message);
    }

    public boolean isAccepted() {
        return code == 0 || code == 1001;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
