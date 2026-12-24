package com.canteen.pos.persistence;

import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PaymentStatus;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * PAYMENT 表读写。一单最多一条有效支付由部分唯一索引兜底，代码里不重复检查（设计文档 6.4 节）。
 */
public class PaymentDao {

    private final Db db;

    public PaymentDao(Db db) {
        this.db = db;
    }

    public void insert(Payment p) {
        String sql = "INSERT INTO PAYMENT (payment_id, sale_id, student_id, channel, amount, status,"
                + " third_party_txn_no, request_time, finish_time, error_code, error_msg)"
                + " VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, p.getPaymentId());
            ps.setString(2, p.getSaleId());
            ps.setString(3, p.getStudentId());
            ps.setString(4, p.getChannel().name());
            ps.setBigDecimal(5, p.getAmount());
            ps.setString(6, p.getStatus().name());
            ps.setString(7, p.getThirdPartyTxnNo());
            ps.setString(8, p.getRequestTime().format(SaleDao.TS));
            ps.setString(9, p.getFinishTime() == null ? null : p.getFinishTime().format(SaleDao.TS));
            ps.setString(10, p.getErrorCode());
            ps.setString(11, p.getErrorMsg());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入支付记录失败：" + e.getMessage(), e);
        }
    }

    public void updateStatus(Payment p) {
        String sql = "UPDATE PAYMENT SET status = ?, third_party_txn_no = ?, finish_time = ?,"
                + " error_code = ?, error_msg = ? WHERE payment_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, p.getStatus().name());
            ps.setString(2, p.getThirdPartyTxnNo());
            ps.setString(3, p.getFinishTime() == null ? null : p.getFinishTime().format(SaleDao.TS));
            ps.setString(4, p.getErrorCode());
            ps.setString(5, p.getErrorMsg());
            ps.setString(6, p.getPaymentId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新支付记录失败：" + e.getMessage(), e);
        }
    }

    /** 后台同步线程按支付单号改状态，失败记录也走这条路径 */
    public void updateStatusById(String paymentId, PaymentStatus status, String txnNo) {
        String sql = "UPDATE PAYMENT SET status = ?, third_party_txn_no = ?, finish_time = ?"
                + " WHERE payment_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, txnNo);
            ps.setString(3, LocalDateTime.now().format(SaleDao.TS));
            ps.setString(4, paymentId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新支付状态失败：" + e.getMessage(), e);
        }
    }

    /** 取该单最近一条支付记录，出票和查询都用它 */
    public Payment findBySaleId(String saleId) {
        String sql = "SELECT payment_id, sale_id, student_id, channel, amount, status,"
                + " third_party_txn_no, request_time, finish_time, error_code, error_msg"
                + " FROM PAYMENT WHERE sale_id = ? ORDER BY request_time DESC, payment_id DESC LIMIT 1";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return Payment.restore(
                        rs.getString("payment_id"),
                        rs.getString("sale_id"),
                        rs.getString("student_id"),
                        Channel.valueOf(rs.getString("channel").toUpperCase()),
                        rs.getBigDecimal("amount"),
                        LocalDateTime.parse(rs.getString("request_time"), SaleDao.TS),
                        PaymentStatus.valueOf(rs.getString("status").toUpperCase()),
                        rs.getString("third_party_txn_no"),
                        rs.getString("error_code"),
                        rs.getString("error_msg"),
                        rs.getString("finish_time") == null ? null
                                : LocalDateTime.parse(rs.getString("finish_time"), SaleDao.TS));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询支付记录失败：" + e.getMessage(), e);
        }
    }

    /** 统计该单的有效支付条数，用于自检"一单只有一条有效支付" */
    public int countActive(String saleId) {
        String sql = "SELECT count(*) FROM PAYMENT WHERE sale_id = ? AND status IN"
                + " ('SUCCESS','OFFLINE_ACCEPTED','SYNCING','UPLOADED','SYNC_FAILED')";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("统计有效支付失败：" + e.getMessage(), e);
        }
    }
}
