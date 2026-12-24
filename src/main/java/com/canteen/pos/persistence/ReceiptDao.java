package com.canteen.pos.persistence;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * RECEIPT 表：记录票面文本与打印次数。打印失败也记录，便于按单号重打。
 */
public class ReceiptDao {

    private final Db db;

    public ReceiptDao(Db db) {
        this.db = db;
    }

    public void insert(String saleId, String templateType, String content, boolean success) {
        String sql = "INSERT INTO RECEIPT (sale_id, template_type, content, print_status,"
                + " print_count, printed_at) VALUES (?,?,?,?,1,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            ps.setString(2, templateType);
            ps.setString(3, content);
            ps.setString(4, success ? "SUCCESS" : "FAILED");
            ps.setString(5, LocalDateTime.now().format(SaleDao.TS));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入打印记录失败：" + e.getMessage(), e);
        }
    }

    /** 重打一次，次数 +1；没有原记录时补一条 */
    public void increasePrintCount(String saleId, String templateType, String content) {
        String sql = "UPDATE RECEIPT SET print_count = print_count + 1, template_type = ?, content = ?,"
                + " print_status = 'SUCCESS', printed_at = ? WHERE sale_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, templateType);
            ps.setString(2, content);
            ps.setString(3, LocalDateTime.now().format(SaleDao.TS));
            ps.setString(4, saleId);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                insert(saleId, templateType, content, true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("累加打印次数失败：" + e.getMessage(), e);
        }
    }

    public int findPrintCount(String saleId) {
        String sql = "SELECT print_count FROM RECEIPT WHERE sale_id = ? ORDER BY receipt_id DESC LIMIT 1";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询打印次数失败：" + e.getMessage(), e);
        }
    }
}
