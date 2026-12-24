package com.canteen.pos.persistence;

import com.canteen.pos.common.PasswordUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * 首次启动的初始化数据：档口、菜品目录。
 * 只在表为空时写，重复启动不会重复导入（设计文档 6.6 节）。
 */
public final class SeedData {

    private final Db db;

    public SeedData(Db db) {
        this.db = db;
    }

    public int seedStallsIfEmpty() {
        if (db.count("STALL") > 0) {
            return 0;
        }
        String sql = "INSERT INTO STALL (stall_name, receipt_style, header_text) VALUES (?, ?, ?)";
        String[][] rows = {
                {"第一食堂 自选打菜", "STANDARD", "第一食堂 自选打菜"},
                {"面食区", "NOODLE", "面食区·取餐号"},
                {"小炒区", "STIRFRY", "小炒区·现炒现取"},
        };
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            for (String[] row : rows) {
                ps.setString(1, row[0]);
                ps.setString(2, row[1]);
                ps.setString(3, row[2]);
                ps.addBatch();
            }
            ps.executeBatch();
            return rows.length;
        } catch (SQLException e) {
            throw new IllegalStateException("初始化档口失败：" + e.getMessage(), e);
        }
    }

    /** 三个初始账号：密码 123456，各自加盐哈希。登录模块接入后可直接用 */
    public int seedUsersIfEmpty() {
        if (db.count("SYS_USER") > 0) {
            return 0;
        }
        String sql = "INSERT INTO SYS_USER (username, password_hash, salt, role, stall_id) VALUES (?,?,?,?,?)";
        String[][] rows = {
                {"cashier01", "CASHIER", "1"},
                {"admin01", "ADMIN", "1"},
                {"sysadmin", "SYSADMIN", ""},
        };
        int inserted = 0;
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            for (String[] row : rows) {
                String salt = PasswordUtil.newSalt();
                ps.setString(1, row[0]);
                ps.setString(2, PasswordUtil.hash("123456", salt));
                ps.setString(3, salt);
                ps.setString(4, row[1]);
                if (row[2].isEmpty()) {
                    ps.setObject(5, null);
                } else {
                    ps.setInt(5, Integer.parseInt(row[2]));
                }
                ps.addBatch();
                inserted++;
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("初始化账号失败：" + e.getMessage(), e);
        }
        return inserted;
    }

    public int findUserId(String username) {
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement("SELECT user_id FROM SYS_USER WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 1;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询账号失败：" + e.getMessage(), e);
        }
    }

    /** 从 data/products.json 导入菜品，只在 PRODUCT 表为空时执行 */
    public int importProductsIfEmpty(String jsonPath) throws IOException {
        if (db.count("PRODUCT") > 0) {
            return 0;
        }
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(new File(jsonPath));
        if (!root.isArray()) {
            throw new IOException("菜品目录格式错误，应为 JSON 数组：" + jsonPath);
        }

        String sql = "INSERT INTO PRODUCT (product_id, stall_id, product_name, pricing_mode,"
                + " unit_price, min_quantity, status, updated_at) VALUES (?, ?, ?, ?, ?, ?, 'ON_SALE', ?)";
        int inserted = 0;
        String now = LocalDateTime.now().toString();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            for (JsonNode node : root) {
                try {
                    ps.setString(1, node.path("productId").asText());
                    ps.setInt(2, node.path("stallId").asInt());
                    ps.setString(3, node.path("name").asText());
                    ps.setString(4, node.path("pricingMode").asText());
                    ps.setBigDecimal(5, node.path("unitPrice").decimalValue());
                    ps.setBigDecimal(6, BigDecimal.valueOf(0.5));
                    ps.setString(7, now);
                    ps.addBatch();
                    inserted++;
                } catch (RuntimeException ex) {
                    // 单条不合法跳过，启动后提示跳过条数（设计文档 5.1 节）
                    System.out.println("[WARN] 跳过非法菜品：" + node);
                }
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("导入菜品失败：" + e.getMessage(), e);
        }
        return inserted;
    }
}
