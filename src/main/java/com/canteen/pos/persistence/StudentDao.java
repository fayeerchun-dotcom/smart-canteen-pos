package com.canteen.pos.persistence;

import com.canteen.pos.domain.StudentAccount;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * STUDENT_ACCOUNT 表读写：身份绑定信息的本地缓存，带 cached_at。
 */
public class StudentDao {

    private final Db db;

    public StudentDao(Db db) {
        this.db = db;
    }

    public StudentAccount findByStudentId(String studentId) {
        String sql = "SELECT student_id, student_name, payment_open_id, bind_status, cached_at"
                + " FROM STUDENT_ACCOUNT WHERE student_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new StudentAccount(
                        rs.getString("student_id"),
                        rs.getString("student_name"),
                        rs.getString("payment_open_id"),
                        StudentAccount.BindStatus.valueOf(rs.getString("bind_status").toUpperCase()),
                        LocalDateTime.parse(rs.getString("cached_at"), SaleDao.TS));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询学生账户失败：" + e.getMessage(), e);
        }
    }

    /** 有则更新、无则插入。SQLite 用 ON CONFLICT 实现 upsert，不必先查再写 */
    public void upsertCache(StudentAccount account) {
        String sql = "INSERT INTO STUDENT_ACCOUNT (student_id, student_name, payment_open_id,"
                + " bind_status, bind_time, cached_at) VALUES (?,?,?,?,?,?)"
                + " ON CONFLICT(student_id) DO UPDATE SET student_name = excluded.student_name,"
                + " payment_open_id = excluded.payment_open_id, bind_status = excluded.bind_status,"
                + " cached_at = excluded.cached_at";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, account.getStudentId());
            ps.setString(2, account.getStudentName());
            ps.setString(3, account.getPaymentOpenId());
            ps.setString(4, account.getBindStatus().name());
            ps.setString(5, account.getBindStatus() == StudentAccount.BindStatus.BOUND
                    ? account.getCachedAt().format(SaleDao.TS) : null);
            ps.setString(6, account.getCachedAt().format(SaleDao.TS));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入学生账户缓存失败：" + e.getMessage(), e);
        }
    }
}
