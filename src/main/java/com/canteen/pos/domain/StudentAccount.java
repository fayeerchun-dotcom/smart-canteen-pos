package com.canteen.pos.domain;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 学生身份与绑定账号的本地缓存。认证服务不可达时靠它撑 24 小时（设计文档 4.10 节）。
 */
public class StudentAccount {

    public enum BindStatus {
        BOUND("已绑定"),
        UNBOUND("未绑定"),
        FROZEN("已冻结");

        private final String label;

        BindStatus(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final String studentId;
    private final String studentName;
    private final String paymentOpenId;
    private final BindStatus bindStatus;
    private final LocalDateTime cachedAt;

    public StudentAccount(String studentId, String studentName, String paymentOpenId,
                          BindStatus bindStatus, LocalDateTime cachedAt) {
        this.studentId = studentId;
        this.studentName = studentName;
        this.paymentOpenId = paymentOpenId;
        this.bindStatus = bindStatus;
        this.cachedAt = cachedAt;
    }

    public String getStudentId() {
        return studentId;
    }

    public String getStudentName() {
        return studentName;
    }

    public String getPaymentOpenId() {
        return paymentOpenId;
    }

    public BindStatus getBindStatus() {
        return bindStatus;
    }

    public LocalDateTime getCachedAt() {
        return cachedAt;
    }

    public boolean isBound() {
        return bindStatus == BindStatus.BOUND;
    }

    public boolean isFrozen() {
        return bindStatus == BindStatus.FROZEN;
    }

    /** 缓存是否还在有效期内 */
    public boolean withinCache(int cacheHours, LocalDateTime now) {
        return cachedAt != null
                && Duration.between(cachedAt, now).toHours() < cacheHours;
    }

    /** 展示只给前 4 后 4，中间星号 */
    public String maskedOpenId() {
        if (paymentOpenId == null || paymentOpenId.length() <= 8) {
            return "****";
        }
        return paymentOpenId.substring(0, 4) + "****" + paymentOpenId.substring(paymentOpenId.length() - 4);
    }
}
