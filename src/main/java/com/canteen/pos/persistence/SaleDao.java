package com.canteen.pos.persistence;

import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * SALE 与 SALE_LINE_ITEM 的读写。
 * 跨表事务由调用方用 Db.inTransaction 组织，DAO 自己不 setAutoCommit（设计文档 6.5 节）。
 */
public class SaleDao {

    public static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Db db;

    public SaleDao(Db db) {
        this.db = db;
    }

    public void insert(Sale sale) {
        String sql = "INSERT INTO SALE (sale_id, stall_id, cashier_id, sale_time, total_amount,"
                + " item_count, status, cancel_reason) VALUES (?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, sale.getSaleId());
            ps.setInt(2, sale.getStallId());
            ps.setInt(3, sale.getCashierId());
            ps.setString(4, sale.getSaleTime().format(TS));
            ps.setBigDecimal(5, sale.getTotal());
            ps.setInt(6, sale.getItemCount());
            ps.setString(7, sale.getStatus().name());
            ps.setString(8, sale.getCancelReason());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入订单失败：" + e.getMessage(), e);
        }
    }

    public void insertLineItem(Sale sale, SalesLineItem line) {
        String sql = "INSERT INTO SALE_LINE_ITEM (sale_id, line_no, product_id, product_name_snapshot,"
                + " pricing_mode_snapshot, unit_price_snapshot, quantity, applied_rule_id,"
                + " effective_unit_price, subtotal, manual_weight) VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, sale.getSaleId());
            ps.setInt(2, line.getLineNo());
            ps.setString(3, line.getProductId());
            ps.setString(4, line.getProductNameSnapshot());
            ps.setString(5, line.getPricingModeSnapshot().name());
            ps.setBigDecimal(6, line.getUnitPriceSnapshot());
            ps.setBigDecimal(7, line.getQuantity());
            ps.setObject(8, line.getAppliedRuleId());
            ps.setBigDecimal(9, line.getEffectiveUnitPrice());
            ps.setBigDecimal(10, line.getSubtotal());
            ps.setInt(11, line.isManualWeight() ? 1 : 0);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("写入明细失败：" + e.getMessage(), e);
        }
    }

    /** 合并到已有行时更新数量与小计，不新增记录 */
    public void updateLineItem(Sale sale, SalesLineItem line) {
        String sql = "UPDATE SALE_LINE_ITEM SET quantity = ?, effective_unit_price = ?, subtotal = ?"
                + " WHERE sale_id = ? AND line_no = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setBigDecimal(1, line.getQuantity());
            ps.setBigDecimal(2, line.getEffectiveUnitPrice());
            ps.setBigDecimal(3, line.getSubtotal());
            ps.setString(4, sale.getSaleId());
            ps.setInt(5, line.getLineNo());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新明细失败：" + e.getMessage(), e);
        }
    }

    /** 删行或改量后整单重写：行号会重排，逐行对不上，重写比逐个改更可靠 */
    public void replaceLines(Sale sale) {
        db.inTransaction(() -> {
            try (PreparedStatement del = db.getConnection()
                    .prepareStatement("DELETE FROM SALE_LINE_ITEM WHERE sale_id = ?")) {
                del.setString(1, sale.getSaleId());
                del.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("清空明细失败：" + e.getMessage(), e);
            }
            for (SalesLineItem line : sale.getLines()) {
                insertLineItem(sale, line);
            }
        });
    }

    /** 状态、总额、行数一起更新：结束录入、取消都要调它 */
    public void updateStatus(Sale sale) {
        String sql = "UPDATE SALE SET status = ?, total_amount = ?, item_count = ?, cancel_reason = ?"
                + " WHERE sale_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, sale.getStatus().name());
            ps.setBigDecimal(2, sale.getTotal());
            ps.setInt(3, sale.getItemCount());
            ps.setString(4, sale.getCancelReason());
            ps.setString(5, sale.getSaleId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新订单状态失败：" + e.getMessage(), e);
        }
    }

    /** 后台同步线程只改状态，不持有 Sale 对象，用这个重载 */
    public void updateStatusById(String saleId, SaleStatus status) {
        String sql = "UPDATE SALE SET status = ? WHERE sale_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, saleId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("更新订单状态失败：" + e.getMessage(), e);
        }
    }

    /** 当日最后一笔订单号，供重启后继续流水号 */
    public String findLastSaleIdOfDay(LocalDate day) {
        String sql = "SELECT sale_id FROM SALE WHERE substr(sale_time, 1, 10) = ?"
                + " ORDER BY sale_id DESC LIMIT 1";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, day.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询当日流水失败：" + e.getMessage(), e);
        }
    }

    /** 交易查询：日期区间必给，订单号按前缀匹配、状态可空，全部参数化 */
    public List<Sale> findByCondition(LocalDate from, LocalDate to, String saleIdPrefix,
                                      SaleStatus status, int limit) {
        StringBuilder sql = new StringBuilder("SELECT sale_id, stall_id, cashier_id, sale_time,"
                + " total_amount, item_count, status, cancel_reason FROM SALE"
                + " WHERE substr(sale_time, 1, 10) BETWEEN ? AND ?");
        List<Object> args = new ArrayList<>();
        args.add(from.toString());
        args.add(to.toString());
        if (saleIdPrefix != null && !saleIdPrefix.isBlank()) {
            sql.append(" AND sale_id LIKE ?");
            args.add(saleIdPrefix.trim() + "%");
        }
        if (status != null) {
            sql.append(" AND status = ?");
            args.add(status.name());
        }
        sql.append(" ORDER BY sale_time DESC, sale_id DESC LIMIT ?");
        args.add(limit);

        List<Sale> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql.toString())) {
            for (int i = 0; i < args.size(); i++) {
                ps.setObject(i + 1, args.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Sale sale = Sale.restore(
                            rs.getString("sale_id"),
                            rs.getInt("stall_id"),
                            rs.getInt("cashier_id"),
                            LocalDateTime.parse(rs.getString("sale_time"), TS),
                            SaleStatus.valueOf(rs.getString("status").toUpperCase()),
                            rs.getBigDecimal("total_amount"),
                            rs.getString("cancel_reason"));
                    for (SalesLineItem line : findLines(sale.getSaleId())) {
                        sale.addRestoredLine(line);
                    }
                    result.add(sale);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询交易失败：" + e.getMessage(), e);
        }
        return result;
    }

    /** 所有状态计入订单数，只有已支付和已同步的订单计入确认金额。按分求和以避免浮点累加误差。 */
    public SaleSummary summaryOfDay(LocalDate day) {
        String sql = "SELECT count(*) AS cnt,"
                + " COALESCE(SUM(CASE WHEN status IN ('PAID','SYNCED')"
                + " THEN CAST(ROUND(total_amount * 100) AS INTEGER) ELSE 0 END), 0) AS total_cents,"
                + " COALESCE(SUM(CASE WHEN status IN ('PAID','SYNCED') THEN 1 ELSE 0 END), 0) AS online_cnt,"
                + " COALESCE(SUM(CASE WHEN status = 'PAID_OFFLINE' THEN 1 ELSE 0 END), 0) AS offline_cnt,"
                + " COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_cnt"
                + " FROM SALE WHERE substr(sale_time, 1, 10) = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, day.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return new SaleSummary(0, BigDecimal.ZERO, 0, 0, 0);
                }
                return new SaleSummary(
                        rs.getInt("cnt"),
                        BigDecimal.valueOf(rs.getLong("total_cents"), 2),
                        rs.getInt("online_cnt"),
                        rs.getInt("offline_cnt"),
                        rs.getInt("cancelled_cnt"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("统计当日汇总失败：" + e.getMessage(), e);
        }
    }

    /** 按单号取一张订单，重打小票和查询明细用 */
    public Sale findById(String saleId) {
        String sql = "SELECT sale_id, stall_id, cashier_id, sale_time, total_amount, item_count,"
                + " status, cancel_reason FROM SALE WHERE sale_id = ?";
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Sale sale = Sale.restore(
                        rs.getString("sale_id"),
                        rs.getInt("stall_id"),
                        rs.getInt("cashier_id"),
                        LocalDateTime.parse(rs.getString("sale_time"), TS),
                        SaleStatus.valueOf(rs.getString("status").toUpperCase()),
                        rs.getBigDecimal("total_amount"),
                        rs.getString("cancel_reason"));
                for (SalesLineItem line : findLines(saleId)) {
                    sale.addRestoredLine(line);
                }
                return sale;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询订单失败：" + e.getMessage(), e);
        }
    }

    public List<Sale> findRecent(int limit) {
        String sql = "SELECT sale_id, stall_id, cashier_id, sale_time, total_amount, item_count,"
                + " status, cancel_reason FROM SALE ORDER BY sale_time DESC LIMIT ?";
        List<Sale> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Sale sale = Sale.restore(
                            rs.getString("sale_id"),
                            rs.getInt("stall_id"),
                            rs.getInt("cashier_id"),
                            LocalDateTime.parse(rs.getString("sale_time"), TS),
                            SaleStatus.valueOf(rs.getString("status").toUpperCase()),
                            rs.getBigDecimal("total_amount"),
                            rs.getString("cancel_reason"));
                    for (SalesLineItem line : findLines(sale.getSaleId())) {
                        sale.addRestoredLine(line);
                    }
                    result.add(sale);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询订单失败：" + e.getMessage(), e);
        }
        return result;
    }

    public List<SalesLineItem> findLines(String saleId) {
        String sql = "SELECT line_no, product_id, product_name_snapshot, pricing_mode_snapshot,"
                + " unit_price_snapshot, effective_unit_price, quantity, subtotal, manual_weight,"
                + " applied_rule_id FROM SALE_LINE_ITEM WHERE sale_id = ? ORDER BY line_no";
        List<SalesLineItem> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Object ruleId = rs.getObject("applied_rule_id");
                    result.add(SalesLineItem.restore(
                            rs.getInt("line_no"),
                            rs.getString("product_id"),
                            rs.getString("product_name_snapshot"),
                            PricingMode.valueOf(rs.getString("pricing_mode_snapshot").toUpperCase()),
                            rs.getBigDecimal("unit_price_snapshot"),
                            rs.getBigDecimal("effective_unit_price"),
                            rs.getBigDecimal("quantity"),
                            rs.getBigDecimal("subtotal"),
                            rs.getInt("manual_weight") == 1,
                            ruleId == null ? null : ((Number) ruleId).intValue()));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询明细失败：" + e.getMessage(), e);
        }
        return result;
    }
}
