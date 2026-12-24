package com.canteen.pos.persistence;

import com.canteen.pos.domain.Channel;
import com.canteen.pos.payment.OfflineTransaction;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * OFFLINE_TRANSACTION 表读写（设计文档 6.3 节）。
 * 索引 idx_offline_status(sync_status, next_retry_at) 就是给 listDue 用的，
 * 查询条件里的顺序要和索引一致，别写成 (next_retry_at, sync_status)。
 */
public class OfflineTxDao {

    private final Db db;

    public OfflineTxDao(Db db) {
        this.db = db;
    }

    public synchronized void insert(OfflineTransaction tx) {
        String sql = "INSERT INTO OFFLINE_TRANSACTION (sale_id, payment_id, payload_json, sync_status,"
                + " retry_count, next_retry_at, created_at, synced_at, last_error)"
                + " VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, tx.getSaleId());
            ps.setString(2, tx.getPaymentId());
            ps.setString(3, tx.getPayloadJson());
            ps.setString(4, tx.getSyncStatus().name());
            ps.setInt(5, tx.getRetryCount());
            ps.setString(6, ts(tx.getNextRetryAt()));
            ps.setString(7, ts(tx.getCreatedAt()));
            ps.setString(8, ts(tx.getSyncedAt()));
            ps.setString(9, tx.getLastError());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入离线缓存失败：" + e.getMessage(), e);
        }
    }

    /** 状态、重试次数、下次时间一起更新，避免多处拼 UPDATE 漏字段 */
    public synchronized void updateStatus(OfflineTransaction tx) {
        String sql = "UPDATE OFFLINE_TRANSACTION SET sync_status = ?, retry_count = ?, next_retry_at = ?,"
                + " synced_at = ?, last_error = ? WHERE sale_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, tx.getSyncStatus().name());
            ps.setInt(2, tx.getRetryCount());
            ps.setString(3, ts(tx.getNextRetryAt()));
            ps.setString(4, ts(tx.getSyncedAt()));
            ps.setString(5, tx.getLastError());
            ps.setString(6, tx.getSaleId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新离线缓存失败：" + e.getMessage(), e);
        }
    }

    /** 到期的待同步交易：PENDING 且没有下次时间或已经到点，按创建时间升序，先来先传 */
    public synchronized List<OfflineTransaction> listDue(LocalDateTime now, int limit) {
        String sql = "SELECT cache_id, sale_id, payment_id, payload_json, sync_status, retry_count,"
                + " next_retry_at, created_at, synced_at, last_error"
                + " FROM OFFLINE_TRANSACTION"
                + " WHERE sync_status = 'PENDING' AND (next_retry_at IS NULL OR next_retry_at <= ?)"
                + " ORDER BY created_at ASC LIMIT ?";
        List<OfflineTransaction> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, ts(now));
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(read(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询待同步交易失败：" + e.getMessage(), e);
        }
        return result;
    }

    /** 同步状态界面用：带支付渠道、金额和下单时间，省得界面再跑去查两张表 */
    public synchronized List<OfflineTransaction> listForView(int limit) {
        String sql = "SELECT o.cache_id, o.sale_id, o.payment_id, o.payload_json, o.sync_status,"
                + " o.retry_count, o.next_retry_at, o.created_at, o.synced_at, o.last_error,"
                + " p.amount AS amount, p.channel AS channel, s.sale_time AS sale_time"
                + " FROM OFFLINE_TRANSACTION o"
                + " LEFT JOIN PAYMENT p ON p.payment_id = o.payment_id"
                + " LEFT JOIN SALE s ON s.sale_id = o.sale_id"
                + " ORDER BY o.created_at DESC LIMIT ?";
        List<OfflineTransaction> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    OfflineTransaction tx = read(rs);
                    tx.setAmount(rs.getBigDecimal("amount"));
                    String channel = rs.getString("channel");
                    if (channel != null) {
                        tx.setChannel(Channel.valueOf(channel.toUpperCase()));
                    }
                    String saleTime = rs.getString("sale_time");
                    if (saleTime != null) {
                        tx.setSaleTime(LocalDateTime.parse(saleTime, SaleDao.TS));
                    }
                    result.add(tx);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询同步状态失败：" + e.getMessage(), e);
        }
        return result;
    }

    public synchronized int countPending() {
        return countByStatus("('PENDING','SYNCING')");
    }

    public synchronized int countFailed() {
        return countByStatus("('FAILED')");
    }

    private int countByStatus(String statusList) {
        String sql = "SELECT count(*) FROM OFFLINE_TRANSACTION WHERE sync_status IN " + statusList;
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("统计同步状态失败：" + e.getMessage(), e);
        }
    }

    /** 管理员手动重试：把 FAILED 拉回队列，重试次数清零，最后一次错误保留成说明 */
    public synchronized int resetAllFailed() {
        String sql = "UPDATE OFFLINE_TRANSACTION SET sync_status = 'PENDING', retry_count = 0,"
                + " next_retry_at = NULL, last_error = '管理员手动重试' WHERE sync_status = 'FAILED'";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("重置失败项失败：" + e.getMessage(), e);
        }
    }

    /** 上次运行死在"上传中"（断电、强杀）的记录，启动时拉回队列，否则永远卡住 */
    public synchronized int resetStaleSyncing() {
        String sql = "UPDATE OFFLINE_TRANSACTION SET sync_status = 'PENDING'"
                + " WHERE sync_status = 'SYNCING'";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("重置上传中记录失败：" + e.getMessage(), e);
        }
    }

    /** 启动自检：缓存已标记 SYNCED，但订单还停在 PAID_OFFLINE，以缓存为准补一次 */
    public synchronized List<String> findSyncedButSaleOffline() {
        String sql = "SELECT o.sale_id FROM OFFLINE_TRANSACTION o"
                + " JOIN SALE s ON s.sale_id = o.sale_id"
                + " WHERE o.sync_status = 'SYNCED' AND s.status = 'PAID_OFFLINE'";
        List<String> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("一致性自检失败：" + e.getMessage(), e);
        }
        return result;
    }

    private OfflineTransaction read(ResultSet rs) throws SQLException {
        return OfflineTransaction.restore(
                rs.getInt("cache_id"),
                rs.getString("sale_id"),
                rs.getString("payment_id"),
                rs.getString("payload_json"),
                OfflineTransaction.SyncStatus.valueOf(rs.getString("sync_status").toUpperCase()),
                rs.getInt("retry_count"),
                parse(rs.getString("next_retry_at")),
                LocalDateTime.parse(rs.getString("created_at"), SaleDao.TS),
                parse(rs.getString("synced_at")),
                rs.getString("last_error"));
    }

    private static String ts(LocalDateTime t) {
        return t == null ? null : t.format(SaleDao.TS);
    }

    private static LocalDateTime parse(String text) {
        return text == null ? null : LocalDateTime.parse(text, SaleDao.TS);
    }
}
