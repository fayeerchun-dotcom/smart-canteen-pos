package com.canteen.pos.persistence;

import com.canteen.pos.domain.PriceRule;
import com.canteen.pos.domain.RuleType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * PRICE_RULE 表读写。日期按 yyyy-MM-dd、时段按 HH:mm 存字符串，
 * 取当天有效规则时用 substr 比较，避免把整表读进内存再过滤（设计文档 4.7 节）。
 */
public class PriceRuleDao {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final Db db;

    public PriceRuleDao(Db db) {
        this.db = db;
    }

    /** 当日有效（含启用、日期区间覆盖今天）的规则，启动时载入匹配器 */
    public List<PriceRule> findEnabled(int stallId, LocalDate today) {
        String sql = "SELECT rule_id, stall_id, product_id, rule_type, rule_value, start_time, end_time,"
                + " effective_date, expire_date, enabled FROM PRICE_RULE"
                + " WHERE stall_id = ? AND enabled = 1 AND substr(effective_date, 1, 10) <= ?"
                + " AND substr(expire_date, 1, 10) >= ? ORDER BY rule_id";
        return query(sql, ps -> {
            ps.setInt(1, stallId);
            ps.setString(2, today.toString());
            ps.setString(3, today.toString());
        });
    }

    /** 维护界面列表：含已失效与停用的，便于删除 */
    public List<PriceRule> findAll(int stallId) {
        String sql = "SELECT rule_id, stall_id, product_id, rule_type, rule_value, start_time, end_time,"
                + " effective_date, expire_date, enabled FROM PRICE_RULE"
                + " WHERE stall_id = ? ORDER BY rule_id DESC";
        return query(sql, ps -> ps.setInt(1, stallId));
    }

    public PriceRule findById(int ruleId) {
        String sql = "SELECT rule_id, stall_id, product_id, rule_type, rule_value, start_time, end_time,"
                + " effective_date, expire_date, enabled FROM PRICE_RULE WHERE rule_id = ?";
        List<PriceRule> list = query(sql, ps -> ps.setInt(1, ruleId));
        return list.isEmpty() ? null : list.get(0);
    }

    public int insert(PriceRule rule) {
        String sql = "INSERT INTO PRICE_RULE (stall_id, product_id, rule_type, rule_value, start_time,"
                + " end_time, effective_date, expire_date, enabled) VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, rule.getStallId());
            ps.setString(2, rule.getProductId());
            ps.setString(3, rule.getRuleType().name());
            ps.setBigDecimal(4, rule.getRuleValue());
            ps.setString(5, rule.getStartTime().format(TIME_FMT));
            ps.setString(6, rule.getEndTime().format(TIME_FMT));
            ps.setString(7, rule.getEffectiveDate().toString());
            ps.setString(8, rule.getExpireDate().toString());
            ps.setInt(9, rule.isEnabled() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : -1;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("写入计价规则失败：" + e.getMessage(), e);
        }
    }

    /**
     * 删除优先、停用兜底：SALE_ITEM 的 applied_rule_id 外键指向规则，
     * 一旦有历史订单用过该规则就不能物理删除，改成 enabled=0 停用，
     * 这样旧明细的快照金额不变，新录入也不再命中（设计文档 5.5 的"下架而非删除"思路）。
     *
     * @return true 表示物理删除，false 表示已停用
     */
    public boolean deleteOrDisable(int ruleId) {
        try {
            try (PreparedStatement ps = db.getConnection()
                    .prepareStatement("DELETE FROM PRICE_RULE WHERE rule_id = ?")) {
                ps.setInt(1, ruleId);
                ps.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("FOREIGN KEY")) {
                disable(ruleId);
                return false;
            }
            throw new IllegalStateException("删除计价规则失败：" + e.getMessage(), e);
        }
    }

    public void disable(int ruleId) {
        try (PreparedStatement ps = db.getConnection()
                .prepareStatement("UPDATE PRICE_RULE SET enabled = 0 WHERE rule_id = ?")) {
            ps.setInt(1, ruleId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("停用计价规则失败：" + e.getMessage(), e);
        }
    }

    private List<PriceRule> query(String sql, SqlBinder binder) {
        List<PriceRule> result = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new PriceRule(
                            rs.getInt("rule_id"),
                            rs.getInt("stall_id"),
                            rs.getString("product_id"),
                            RuleType.valueOf(rs.getString("rule_type").toUpperCase()),
                            rs.getBigDecimal("rule_value"),
                            LocalTime.parse(rs.getString("start_time"), TIME_FMT),
                            LocalTime.parse(rs.getString("end_time"), TIME_FMT),
                            LocalDate.parse(rs.getString("effective_date").substring(0, 10)),
                            LocalDate.parse(rs.getString("expire_date").substring(0, 10)),
                            rs.getInt("enabled") == 1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询计价规则失败：" + e.getMessage(), e);
        }
        return result;
    }

    @FunctionalInterface
    private interface SqlBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }
}
