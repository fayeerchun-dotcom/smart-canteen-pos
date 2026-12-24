package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;

/**
 * 网络探测：每次都重读 config.properties 的 network.online，改完立刻生效，不用重启进程。
 * 演示顺序就是：把 true 改成 false → 完成一笔交易（走离线受理）→ 改回 true → 30 秒内自动同步。
 */
public class NetworkMonitor {

    private final AppConfig config;

    public NetworkMonitor(AppConfig config) {
        this.config = config;
    }

    public boolean isOnline() {
        config.reload();
        return config.getBoolean("network.online");
    }
}
