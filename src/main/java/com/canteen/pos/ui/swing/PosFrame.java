package com.canteen.pos.ui.swing;

import com.canteen.pos.PosRuntime;
import com.canteen.pos.common.AppConfig;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.Role;
import com.canteen.pos.domain.SystemUser;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 主窗口（设计文档 7.1 节菜单改成页签）：收银台 + 查询 + 管理页签 + 汇总。
 * 无权限的页签不创建，窗口顶部常驻网络、待同步与当前用户，收银时不用切页签看状态。
 */
public final class PosFrame extends JFrame {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PosRuntime runtime;
    private final SystemUser user;
    private final JLabel networkLabel = new JLabel();
    private final JLabel pendingLabel = new JLabel();
    private final JLabel clockLabel = new JLabel();
    private final CheckoutPanel checkoutPanel;
    private final SyncPanel syncPanel;
    private final SummaryPanel summaryPanel;
    private final JTabbedPane tabs = new JTabbedPane();

    public PosFrame(PosRuntime runtime, Register register, SystemUser user, AppConfig config) {
        super("智慧食堂 自选打饭结算系统 · 档口 " + config.get("stall.no") + " · " + user.getUsername());
        this.runtime = runtime;
        this.user = user;
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());

        JPanel header = new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        header.setBackground(new Color(245, 247, 250));

        JLabel title = new JLabel("智慧食堂 · 结算终端");
        title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 20));
        header.add(title, BorderLayout.WEST);

        JPanel status = new JPanel(new FlowLayout(FlowLayout.RIGHT, 18, 4));
        status.setOpaque(false);
        JLabel who = new JLabel(user.getUsername() + "（" + user.getRole().label() + "）");
        who.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 15));
        status.add(who);
        status.add(networkLabel);
        status.add(pendingLabel);
        status.add(clockLabel);
        header.add(status, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        checkoutPanel = new CheckoutPanel(register, runtime.productDao(), config.getInt("stall.id"),
                runtime.monitor().isOnline(), this::refreshHeader);
        syncPanel = new SyncPanel(runtime.sync(), runtime.monitor());
        summaryPanel = new SummaryPanel(runtime.saleDao(), runtime.sync());

        JTabbedPane tabsPane = tabs;
        tabsPane.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 15));
        tabsPane.addTab("收银台", checkoutPanel);
        tabsPane.addTab("交易查询", new QueryPanel(runtime.saleDao(), runtime.paymentDao(), register));
        Role role = user.getRole();
        if (role.canManageCatalog()) {
            tabsPane.addTab("菜品管理", new CatalogPanel(runtime.productDao(), register,
                    config.getInt("stall.id"), () -> {
                        checkoutPanel.refreshCatalog();
                        refreshHeader();
                    }));
        }
        if (role.canManageRules()) {
            tabsPane.addTab("计价规则", new RulePanel(runtime.ruleDao(), runtime.productDao(),
                    register, config.getInt("stall.id")));
            tabsPane.addTab("档口与票据", new StallPanel(runtime.stallDao(), register,
                    config.getInt("stall.id")));
        }
        if (role.canRetrySync()) {
            tabsPane.addTab("同步状态", syncPanel);
        }
        tabsPane.addTab("当日汇总", summaryPanel);
        add(tabsPane, BorderLayout.CENTER);

        tabsPane.addChangeListener(e -> {
            if (tabsPane.getSelectedComponent() == summaryPanel) {
                summaryPanel.refresh();
            } else if (tabsPane.getSelectedComponent() == syncPanel) {
                syncPanel.refreshAll();
            }
        });

        JLabel foot = new JLabel("提示：双击菜品加入订单；结束录入后在弹窗里选渠道、输学号完成收款。");
        foot.setBorder(BorderFactory.createEmptyBorder(4, 14, 8, 14));
        foot.setForeground(new Color(100, 100, 100));
        add(foot, BorderLayout.SOUTH);

        new Timer(1000, e -> refreshHeader()).start();
        refreshHeader();
        setPreferredSize(new Dimension(1220, 800));
        pack();
        setLocationRelativeTo(null);
    }

    /** 供截图工具与演示脚本切换页签 */
    public JTabbedPane tabbedPane() {
        return tabs;
    }

    public void refreshHeader() {        networkLabel.setText("网络 " + (runtime.monitor().isOnline() ? "在线" : "断开"));
        networkLabel.setForeground(runtime.monitor().isOnline()
                ? new Color(20, 120, 60) : new Color(190, 40, 40));
        pendingLabel.setText("待同步 " + runtime.sync().countPending() + " 条");
        clockLabel.setText(LocalDateTime.now().format(CLOCK));
    }
}
