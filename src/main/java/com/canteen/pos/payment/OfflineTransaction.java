package com.canteen.pos.payment;

import com.canteen.pos.domain.Channel;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 一条待同步交易，对应 OFFLINE_TRANSACTION 表（设计文档 4.8 / 6.3 节）。
 * 幂等键是 sale_id，表上已经有唯一约束，代码里不再重复判断。
 */
public class OfflineTransaction {

    /** 与表的 CHECK 约束一致：PENDING / SYNCING / SYNCED / FAILED */
    public enum SyncStatus {
        PENDING("待同步"),
        SYNCING("上传中"),
        SYNCED("已同步"),
        FAILED("重试耗尽");

        private final String label;

        SyncStatus(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private int cacheId;
    private final String saleId;
    private final String paymentId;
    private final String payloadJson;
    private SyncStatus syncStatus;
    private int retryCount;
    private LocalDateTime nextRetryAt;
    private final LocalDateTime createdAt;
    private LocalDateTime syncedAt;
    private String lastError;

    /** 下面三个字段只用于界面展示，由带 JOIN 的查询填充，不落库 */
    private BigDecimal amount;
    private Channel channel;
    private LocalDateTime saleTime;

    public OfflineTransaction(String saleId, String paymentId, String payloadJson) {
        this.saleId = saleId;
        this.paymentId = paymentId;
        this.payloadJson = payloadJson;
        this.syncStatus = SyncStatus.PENDING;
        this.retryCount = 0;
        this.createdAt = LocalDateTime.now();
    }

    public static OfflineTransaction restore(int cacheId, String saleId, String paymentId, String payloadJson,
                                            SyncStatus syncStatus, int retryCount, LocalDateTime nextRetryAt,
                                            LocalDateTime createdAt, LocalDateTime syncedAt, String lastError) {
        OfflineTransaction tx = new OfflineTransaction(saleId, paymentId, payloadJson);
        tx.cacheId = cacheId;
        tx.syncStatus = syncStatus;
        tx.retryCount = retryCount;
        tx.nextRetryAt = nextRetryAt;
        tx.syncedAt = syncedAt;
        tx.lastError = lastError;
        return tx;
    }

    public void markSyncing() {
        this.syncStatus = SyncStatus.SYNCING;
    }

    public void markSynced(LocalDateTime at) {
        this.syncStatus = SyncStatus.SYNCED;
        this.syncedAt = at;
        this.nextRetryAt = null;
        this.lastError = null;
    }

    /** 失败一次：记次数与下次时间；nextRetryAt 为空表示重试次数已耗尽 */
    public void markRetry(int count, LocalDateTime next, String error) {
        this.retryCount = count;
        this.nextRetryAt = next;
        this.lastError = error;
        this.syncStatus = next == null ? SyncStatus.FAILED : SyncStatus.PENDING;
    }

    public void setCacheId(int cacheId) {
        this.cacheId = cacheId;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public void setSaleTime(LocalDateTime saleTime) {
        this.saleTime = saleTime;
    }

    public int getCacheId() {
        return cacheId;
    }

    public String getSaleId() {
        return saleId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public SyncStatus getSyncStatus() {
        return syncStatus;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getSyncedAt() {
        return syncedAt;
    }

    public String getLastError() {
        return lastError;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Channel getChannel() {
        return channel;
    }

    public LocalDateTime getSaleTime() {
        return saleTime;
    }
}
