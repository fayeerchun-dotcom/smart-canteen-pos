package com.canteen.pos.persistence;

import com.canteen.pos.domain.Role;
import com.canteen.pos.domain.SystemUser;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** SYS_USER 表读写，登录校验用（设计文档 4.12 / 表 50） */
public class UserDao {

    private final Db db;

    public UserDao(Db db) {
        this.db = db;
    }

    public SystemUser findByUsername(String username) {
        String sql = "SELECT user_id, username, password_hash, salt, role, stall_id"
                + " FROM SYS_USER WHERE username = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Object stallId = rs.getObject("stall_id");
                return new SystemUser(
                        rs.getInt("user_id"),
                        rs.getString("username"),
                        Role.valueOf(rs.getString("role").toUpperCase()),
                        stallId == null ? null : ((Number) stallId).intValue(),
                        rs.getString("password_hash"),
                        rs.getString("salt"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询账号失败：" + e.getMessage(), e);
        }
    }

    /** 修改密码：先由 PasswordUtil 生成新盐与新哈希 */
    public void updatePassword(int userId, String hash, String salt) {
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement("UPDATE SYS_USER SET password_hash = ?, salt = ? WHERE user_id = ?")) {
            ps.setString(1, hash);
            ps.setString(2, salt);
            ps.setInt(3, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("修改密码失败：" + e.getMessage(), e);
        }
    }
}
