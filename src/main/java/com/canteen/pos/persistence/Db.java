package com.canteen.pos.persistence;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 连接、事务、建表。
 * 两条 PRAGMA 必须写在 getConnection 里：SQLite 每条连接都要单独设置，
 * 写进建表脚本只对当次连接生效（设计文档 10.4 节的坑）。
 */
public class Db implements AutoCloseable {

    private final String dbPath;
    private Connection conn;

    public Db(String dbPath) {
        this.dbPath = dbPath;
    }

    public synchronized Connection getConnection() throws SQLException {
        if (conn == null || conn.isClosed()) {
            File file = new File(dbPath);
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA busy_timeout = 3000");
            }
        }
        return conn;
    }

    /** 执行 classpath 下的 schema.sql，全部 IF NOT EXISTS，可重复运行 */
    public void initSchema() {
        try (InputStream in = Db.class.getResourceAsStream("/schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("找不到建表脚本 schema.sql，检查 src/main/resources");
            }
            String script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String raw : script.split(";")) {
                String sql = raw.trim();
                // PRAGMA 已在 getConnection 里执行，这里的跳过，避免与 WAL 设置打架
                if (sql.isEmpty() || sql.toUpperCase().startsWith("PRAGMA")) {
                    continue;
                }
                try (Statement st = getConnection().createStatement()) {
                    st.execute(sql);
                }
            }
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("建表失败：" + e.getMessage(), e);
        }
    }

    /** 统计用户表数量，用来验证建表结果 */
    public int tableCount() {
        String sql = "SELECT count(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'";
        try (Statement st = getConnection().createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("查询表数量失败", e);
        }
    }

    public int count(String table) {
        try (Statement st = getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT count(*) FROM " + table)) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("统计 " + table + " 失败", e);
        }
    }

    /** 所有多表写入都走这里：正常提交，异常回滚后重抛 */
    public void inTransaction(Runnable body) {
        Connection c;
        try {
            c = getConnection();
            c.setAutoCommit(false);
        } catch (SQLException e) {
            throw new IllegalStateException("开启事务失败", e);
        }
        try {
            body.run();
            c.commit();
        } catch (SQLException e) {
            rollbackQuietly(c);
            throw new IllegalStateException("事务提交失败：" + e.getMessage(), e);
        } catch (RuntimeException e) {
            rollbackQuietly(c);
            throw e;
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
                // 恢复自动提交失败不覆盖原异常
            }
        }
    }

    private void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // 回滚本身失败只记日志，不覆盖原始异常
        }
    }

    @Override
    public void close() {
        try {
            if (conn != null && !conn.isClosed()) {
                conn.close();
            }
        } catch (SQLException ignored) {
            // 关闭失败不影响退出
        }
    }
}
