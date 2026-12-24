package com.canteen.pos.persistence;

import com.canteen.pos.domain.ReceiptStyle;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** STALL 表：档口名、票据样式、表头文字（设计文档 5.5 节改样式即换票） */
public class StallDao {

    private final Db db;

    public StallDao(Db db) {
        this.db = db;
    }

    public ReceiptStyle findStyle(int stallId) {
        String style = findColumn(stallId, "receipt_style");
        return ReceiptStyle.of(style);
    }

    public String findHeaderText(int stallId) {
        return findColumn(stallId, "header_text");
    }

    public void updateStyle(int stallId, ReceiptStyle style, String headerText) {
        String sql = "UPDATE STALL SET receipt_style = ?, header_text = ? WHERE stall_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, style.name());
            ps.setString(2, headerText);
            ps.setInt(3, stallId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新档口票据样式失败：" + e.getMessage(), e);
        }
    }

    private String findColumn(int stallId, String column) {
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement("SELECT " + column + " FROM STALL WHERE stall_id = ?")) {
            ps.setInt(1, stallId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询档口配置失败：" + e.getMessage(), e);
        }
    }
}
