package com.canteen.pos.persistence;

import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * PRODUCT 表的读写。一行 SQL 对应一个方法，不做跨表逻辑（设计文档 4.11 节）。
 */
public class ProductDao {

    private final Db db;

    public ProductDao(Db db) {
        this.db = db;
    }

    /** 启动时载入本档口在售菜品 */
    public List<ProductDescription> findByStallAndOnSale(int stallId) {
        String sql = "SELECT product_id, stall_id, product_name, pricing_mode, unit_price,"
                + " min_quantity, status FROM PRODUCT WHERE stall_id = ? AND status = 'ON_SALE'"
                + " ORDER BY product_id";
        List<ProductDescription> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setInt(1, stallId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new ProductDescription(
                            rs.getString("product_id"),
                            rs.getInt("stall_id"),
                            rs.getString("product_name"),
                            PricingMode.valueOf(rs.getString("pricing_mode").toUpperCase()),
                            rs.getBigDecimal("unit_price"),
                            rs.getBigDecimal("min_quantity"),
                            "ON_SALE".equalsIgnoreCase(rs.getString("status"))));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("载入菜品目录失败：" + e.getMessage(), e);
        }
        return result;
    }

    /** 管理界面列表：含已下架的，便于重新上架 */
    public List<ProductDescription> findByStall(int stallId) {
        String sql = "SELECT product_id, stall_id, product_name, pricing_mode, unit_price,"
                + " min_quantity, status FROM PRODUCT WHERE stall_id = ? ORDER BY product_id";
        List<ProductDescription> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setInt(1, stallId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new ProductDescription(
                            rs.getString("product_id"),
                            rs.getInt("stall_id"),
                            rs.getString("product_name"),
                            PricingMode.valueOf(rs.getString("pricing_mode").toUpperCase()),
                            rs.getBigDecimal("unit_price"),
                            rs.getBigDecimal("min_quantity"),
                            "ON_SALE".equalsIgnoreCase(rs.getString("status"))));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("载入菜品列表失败：" + e.getMessage(), e);
        }
        return result;
    }

    public void insert(ProductDescription p, String updatedAt) {
        String sql = "INSERT INTO PRODUCT (product_id, stall_id, product_name, pricing_mode,"
                + " unit_price, min_quantity, status, updated_at) VALUES (?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, p.getProductId());
            ps.setInt(2, p.getStallId());
            ps.setString(3, p.getName());
            ps.setString(4, p.getPricingMode().name());
            ps.setBigDecimal(5, p.getUnitPrice());
            ps.setBigDecimal(6, p.getMinQuantity());
            ps.setString(7, p.isOnSale() ? "ON_SALE" : "OFF_SALE");
            ps.setString(8, updatedAt);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("新增菜品失败：" + e.getMessage(), e);
        }
    }

    /** 下架而非删除：已引用的菜只能下架，历史订单不受影响 */
    public void updateStatus(String productId, boolean onSale, String updatedAt) {
        String sql = "UPDATE PRODUCT SET status = ?, updated_at = ? WHERE product_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, onSale ? "ON_SALE" : "OFF_SALE");
            ps.setString(2, updatedAt);
            ps.setString(3, productId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新菜品状态失败：" + e.getMessage(), e);
        }
    }

    public int countAll() {
        return db.count("PRODUCT");
    }

    public BigDecimal findUnitPrice(String productId) {
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement("SELECT unit_price FROM PRODUCT WHERE product_id = ?")) {
            ps.setString(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询单价失败：" + e.getMessage(), e);
        }
    }
}
