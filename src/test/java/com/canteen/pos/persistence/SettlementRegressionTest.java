package com.canteen.pos.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class SettlementRegressionTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 23);
    private Db db;
    private SaleDao sales;
    private ReceiptDao receipts;

    @BeforeEach
    void open(@TempDir Path dir) {
        db = new Db(dir.resolve("settlement.db").toString());
        db.initSchema();
        SeedData seed = new SeedData(db);
        seed.seedStallsIfEmpty();
        seed.seedUsersIfEmpty();
        sales = new SaleDao(db);
        receipts = new ReceiptDao(db);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private void add(String id, String state, String amount) throws SQLException {
        String sql = "INSERT INTO SALE (sale_id, stall_id, cashier_id, sale_time, total_amount,"
                + " item_count, status) VALUES (?, 1, 1, ?, ?, 1, ?)";
        try (var ps = db.getConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, DAY + " 12:00:00");
            ps.setBigDecimal(3, new BigDecimal(amount));
            ps.setString(4, state);
            ps.executeUpdate();
        }
    }

    @Test
    void cancellationCountsAsOrderButNotRevenue() throws SQLException {
        add("A", "PAID", "19.24");
        add("B", "SYNCED", "20.00");
        add("C", "CANCELLED", "4.00");
        SaleSummary summary = sales.summaryOfDay(DAY);
        assertEquals(3, summary.getOrderCount());
        assertEquals(1, summary.getCancelledCount());
        assertEquals(2, summary.getOnlineCount());
        assertEquals(3924, summary.getTotalAmount().movePointRight(2).intValueExact());
    }

    @Test
    void offlineRevenueRecognizedOnlyAfterSync() throws SQLException {
        add("A", "PAID_OFFLINE", "5.60");
        SaleSummary pending = sales.summaryOfDay(DAY);
        assertEquals(1, pending.getOfflineCount());
        assertEquals(0, pending.getTotalAmount().signum());
        try (var stmt = db.getConnection().createStatement()) {
            assertEquals(1, stmt.executeUpdate("UPDATE SALE SET status='SYNCED' WHERE sale_id='A'"));
        }
        SaleSummary done = sales.summaryOfDay(DAY);
        assertEquals(0, done.getOfflineCount());
        assertEquals(1, done.getOnlineCount());
        assertEquals(560, done.getTotalAmount().movePointRight(2).intValueExact());
    }

    @Test
    void unfinishedOrdersAndEmptyDaysHaveNoRevenue() throws SQLException {
        add("A", "IN_PROGRESS", "8.99");
        add("B", "PENDING_PAYMENT", "12.00");
        add("C", "PAYING", "6.00");
        assertEquals(0, sales.summaryOfDay(DAY).getTotalAmount().signum());
        assertEquals(0, sales.summaryOfDay(DAY.plusDays(1)).getTotalAmount().signum());
        assertEquals(0, sales.summaryOfDay(DAY.plusDays(1)).getOrderCount());
    }

    @Test
    void reprintRecordsLatestTemplateAlongsideNewContent() throws SQLException {
        add("A", "PAID", "10.00");
        receipts.insert("A", "STANDARD", "初次打印", false);
        receipts.increasePrintCount("A", "NOODLE", "补打面食单");
        try (var stmt = db.getConnection().createStatement();
             var row = stmt.executeQuery("SELECT * FROM RECEIPT WHERE sale_id='A'")) {
            assertTrue(row.next());
            assertEquals("补打面食单", row.getString("content"));
            assertEquals("SUCCESS", row.getString("print_status"));
            assertEquals(2, row.getInt("print_count"));
            assertEquals("NOODLE", row.getString("template_type"));
            assertFalse(row.next());
        }
    }
}
