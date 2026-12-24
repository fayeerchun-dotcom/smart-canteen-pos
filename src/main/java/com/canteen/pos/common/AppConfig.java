package com.canteen.pos.common;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * 读 config.properties，启动时一次载入内存。
 * 缺文件、缺项都走默认值并打 WARN，不阻止启动（设计文档 3.3 / 3.4 节）。
 */
public final class AppConfig {

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        DEFAULTS.put("stall.id", "1");
        DEFAULTS.put("stall.no", "01");
        DEFAULTS.put("db.path", "./data/pos.db");
        DEFAULTS.put("data.products", "./data/products.json");
        DEFAULTS.put("receipt.dir", "./receipts");
        DEFAULTS.put("network.online", "true");
        DEFAULTS.put("payment.timeoutMs", "3000");
        DEFAULTS.put("payment.mock.mode", "SUCCESS");
        DEFAULTS.put("offline.maxRetry", "10");
        DEFAULTS.put("offline.retry.baseSeconds", "30");
        DEFAULTS.put("sync.intervalSeconds", "30");
        DEFAULTS.put("sync.mock.mode", "SUCCESS");
        DEFAULTS.put("auth.cacheHours", "24");
        DEFAULTS.put("auth.mock.mode", "NORMAL");
        DEFAULTS.put("log.level", "INFO");
    }

    private final Properties props = new Properties();
    private String sourcePath;

    private AppConfig() {
    }

    public static AppConfig load(String path) {
        AppConfig c = new AppConfig();
        c.sourcePath = path;
        File f = new File(path);
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                c.props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException("配置文件读取失败：" + path, e);
            }
        } else {
            System.out.println("[WARN] 配置文件不存在，全部使用默认值：" + path);
        }
        for (Map.Entry<String, String> e : DEFAULTS.entrySet()) {
            if (!c.props.containsKey(e.getKey())) {
                c.props.setProperty(e.getKey(), e.getValue());
                System.out.println("[WARN] 缺配置项 " + e.getKey() + "，使用默认值 " + e.getValue());
            }
        }
        return c;
    }

    /**
     * 重新读一遍磁盘上的配置文件：演示"断网 → 恢复"时不用重启进程。
     * 读失败就保留内存里的旧值，不让一次误编辑把收银台弄崩。
     */
    public synchronized void reload() {
        if (sourcePath == null) {
            return;
        }
        File f = new File(sourcePath);
        if (!f.exists()) {
            return;
        }
        Properties fresh = new Properties();
        try (InputStream in = new FileInputStream(f)) {
            fresh.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        for (Map.Entry<String, String> e : DEFAULTS.entrySet()) {
            if (!fresh.containsKey(e.getKey())) {
                fresh.setProperty(e.getKey(), props.getProperty(e.getKey(), e.getValue()));
            }
        }
        props.putAll(fresh);
    }

    public String get(String key) {
        String v = props.getProperty(key);
        if (v == null) {
            throw new IllegalStateException("未知配置项：" + key);
        }
        return v.trim();
    }

    public int getInt(String key) {
        return Integer.parseInt(get(key));
    }

    public boolean getBoolean(String key) {
        return Boolean.parseBoolean(get(key));
    }

    /** 启动时打印一遍，确认读到的确实是文件里的值 */
    public void printAll() {
        for (String key : DEFAULTS.keySet()) {
            System.out.println("  " + key + " = " + get(key));
        }
    }
}
