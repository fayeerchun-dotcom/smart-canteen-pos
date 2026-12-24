package com.canteen.pos.ui.swing;

import com.canteen.pos.common.Money;
import com.canteen.pos.payment.SyncService;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.persistence.SaleSummary;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;

/**
 * 当日汇总（设计文档 6.4 节）：订单数、总额、在线、离线待同步、取消、同步队列，口径分开不做减法。
 */
public final class SummaryPanel extends JPanel {

    private final SaleDao saleDao;
    private final SyncService sync;
    private final JTextField dateField = new JTextField(LocalDate.now().toString(), 10);
    private final JLabel orderCount = valueLabel();
    private final JLabel totalAmount = valueLabel();
    private final JLabel onlineCount = valueLabel();
    private final JLabel offlineCount = valueLabel();
    private final JLabel cancelledCount = valueLabel();
    private final JLabel queueCount = valueLabel();

    public SummaryPanel(SaleDao saleDao, SyncService sync) {
        super(new BorderLayout(0, 12));
        this.saleDao = saleDao;
        this.sync = sync;
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        top.add(new JLabel("统计日期"));
        top.add(dateField);
        JButton query = new JButton("统计");
        top.add(query);
        add(top, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(3, 2, 12, 12));
        grid.add(card("订单总数", orderCount));
        grid.add(card("已确认金额（元）", totalAmount));
        grid.add(card("确认成交（已支付 + 已同步）", onlineCount));
        grid.add(card("离线待同步", offlineCount));
        grid.add(card("已取消", cancelledCount));
        grid.add(card("同步队列待上传", queueCount));
        add(grid, BorderLayout.CENTER);

        query.addActionListener(e -> refresh());
        refresh();
    }

    private JPanel card(String title, JLabel value) {
        JPanel card = new JPanel(new BorderLayout());
        card.setBorder(BorderFactory.createTitledBorder(title));
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private static JLabel valueLabel() {
        JLabel label = new JLabel("0", JLabel.CENTER);
        label.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 28));
        label.setForeground(new Color(30, 80, 160));
        return label;
    }

    public void refresh() {
        LocalDate day;
        try {
            day = LocalDate.parse(dateField.getText().trim());
        } catch (Exception e) {
            UiUtil.error(this, "日期格式应为 yyyy-MM-dd");
            return;
        }
        UiUtil.guarded(this, () -> {
            SaleSummary summary = saleDao.summaryOfDay(day);
            orderCount.setText(String.valueOf(summary.getOrderCount()));
            totalAmount.setText(Money.display(summary.getTotalAmount()));
            onlineCount.setText(String.valueOf(summary.getOnlineCount()));
            offlineCount.setText(String.valueOf(summary.getOfflineCount()));
            cancelledCount.setText(String.valueOf(summary.getCancelledCount()));
            queueCount.setText(String.valueOf(sync.countPending()));
        });
    }
}
