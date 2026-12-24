package com.canteen.pos.payment;

/**
 * 支付结果，三种出口对应设计文档 4.8 节：
 * success 收到钱；offlineAccepted 已受理稍后扣款；transientFailure 这次不行、换个时间能行；
 * 两者都不满足就是明确失败（余额不足、账户冻结）。
 */
public class PaymentResult {

    private final boolean success;
    private final boolean offlineAccepted;
    private final boolean transientFailure;
    private final String txnNo;
    private final String errorCode;
    private final String errorMsg;

    private PaymentResult(boolean success, boolean offlineAccepted, boolean transientFailure,
                          String txnNo, String errorCode, String errorMsg) {
        this.success = success;
        this.offlineAccepted = offlineAccepted;
        this.transientFailure = transientFailure;
        this.txnNo = txnNo;
        this.errorCode = errorCode;
        this.errorMsg = errorMsg;
    }

    public static PaymentResult success(String txnNo) {
        return new PaymentResult(true, false, false, txnNo, null, null);
    }

    /** 明确失败：余额不足、账户冻结 */
    public static PaymentResult failed(String errorCode, String errorMsg) {
        return new PaymentResult(false, false, false, null, errorCode, errorMsg);
    }

    /** 暂时不可用：超时、断网、连接重置 */
    public static PaymentResult transientFailed(String errorCode, String errorMsg) {
        return new PaymentResult(false, false, true, null, errorCode, errorMsg);
    }

    /** 离线受理：交易已落盘并出票，等网络恢复后上传 */
    public static PaymentResult offlineAccepted(String errorCode, String errorMsg) {
        return new PaymentResult(false, true, false, null, errorCode, errorMsg);
    }

    public boolean isSuccess() {
        return success;
    }

    public boolean isOfflineAccepted() {
        return offlineAccepted;
    }

    public boolean isTransientFailure() {
        return transientFailure;
    }

    public String getTxnNo() {
        return txnNo;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMsg() {
        return errorMsg;
    }
}
