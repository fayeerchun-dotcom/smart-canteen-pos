package com.canteen.pos.ui.swing;

import com.canteen.pos.common.Money;
import com.canteen.pos.payment.NetworkMonitor;
import com.canteen.pos.payment.OfflineTransaction;
import com.canteen.pos.payment.SyncService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 同步状态（设计文档 7.5 节）：队列、重试次数、下次重试、最近日志，手动同步与拉回失败项。
 * 自动刷新只动标签和日志，表格手动刷新，避免每两秒打断选中行。
 */
public final class SyncPanel extends JPanel {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final DateTimeFormatter LOG_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final SyncService sync;
    private final NetworkMonitor monitor;

    private final JLabel statusLabel = new JLabel(" ");
    private final DefaultTableModel model = UiUtil.readOnlyModel(
            "单号", "时间", "金额", "渠道", "重试", "下次重试", "状态", "说明");
    private final JTable table = UiUtil.table(model);
    private final JTextArea logs = new JTextArea();

    public SyncPanel(SyncService sync, NetworkMonitor monitor) {
        super(new BorderLayout(0, 8));
        this.sync = sync;
        this.monitor = monitor;
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel top = new JPanel(new BorderLayout());
        statusLabel.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 16));
        top.add(statusLabel, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton syncNow = new JButton("立即同步");
        JButton retry = new JButton("重试失败项");
        JButton refresh = new JButton("刷新");
        buttons.add(syncNow);
        buttons.add(retry);
        buttons.add(refresh);
        top.add(buttons, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        logs.setEditable(false);
        logs.setFont(UiUtil.BASE_FONT);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(table), new JScrollPane(logs));
        split.setResizeWeight(0.60);
        add(split, BorderLayout.CENTER);

        syncNow.addActionListener(e -> manualSync());
        retry.addActionListener(e -> resetFailed());
        refresh.addActionListener(e -> refreshTable());

        refreshAll();
        new Timer(2000, e -> refreshLabels()).start();
    }

    public void refreshAll() {
        refreshLabels();
        refreshTable();
        refreshLogs();
    }

    private void refreshLabels() {
        statusLabel.setText("网络 " + (monitor.isOnline() ? "在线" : "断开")
                + "　待同步 " + sync.countPending() + " 条"
                + "　重试耗尽 " + sync.countFailed() + " 条");
    }

    private void refreshTable() {
        List<OfflineTransaction> rows = sync.listForView(20);
        model.setRowCount(0);
        for (OfflineTransaction tx : rows) {
            model.addRow(new Object[]{
                    tx.getSaleId(),
                    tx.getSaleTime() == null ? "-" : tx.getSaleTime().format(TIME_FMT),
                    tx.getAmount() == null ? "-" : Money.display(tx.getAmount()),
                    tx.getChannel() == null ? "-" : tx.getChannel().label(),
                    tx.getRetryCount(),
                    nextRetryText(tx),
                    tx.getSyncStatus().label(),
                    tx.getLastError() == null ? "" : tx.getLastError()
            });
        }
    }

    private void refreshLogs() {
        StringBuilder text = new StringBuilder();
        List<String> lines = sync.recentLogs();
        if (lines.isEmpty()) {
            text.append("（暂无上传日志）\n");
        }
        for (String line : lines) {
            text.append(line).append('\n');
        }
        logs.setText(text.toString());
        logs.setCaretPosition(logs.getDocument().getLength());
    }

    private String nextRetryText(OfflineTransaction tx) {
        if (tx.getSyncStatus() == OfflineTransaction.SyncStatus.SYNCED || tx.getNextRetryAt() == null) {
            return "-";
        }
        long seconds = sync.cache().secondsUntilRetry(tx);
        return tx.getNextRetryAt().format(TIME_FMT) + (seconds <= 0 ? "（已到点）" : "（" + seconds + "s）");
    }

    private void manualSync() {
        if (!monitor.isOnline()) {
            UiUtil.error(this, "网络已断开，等网络恢复后会自动同步。");
            return;
        }
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                return sync.tick();
            }

            @Override
            protected void done() {
                try {
                    int count = get();
                    refreshAll();
                    UiUtil.info(SyncPanel.this, count == 0
                            ? "本次没有需要上传的交易，稍后再看状态。"
                            : "已同步 " + count + " 条。");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    UiUtil.error(SyncPanel.this, "同步失败：" + cause.getMessage());
                    cause.printStackTrace(System.err);
                }
            }
        }.execute();
    }

    private void resetFailed() {
        UiUtil.guarded(this, () -> {
            int count = sync.resetFailed();
            refreshAll();
            UiUtil.info(this, count == 0
                    ? "没有重试耗尽的交易。"
                    : "已把 " + count + " 条拉回队列，等下一次同步。");
        });
    }
}
