package com.canteen.pos.ui.swing;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.payment.PaymentResult;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;

/**
 * 支付对话框（设计文档 7.3 节）：金额醒目，成功 / 离线受理 / 暂时失败 / 明确失败四种文案分开写。
 * 支付调用放到 SwingWorker，超时 3 秒也不会把界面卡成假死。
 */
public final class PaymentDialog extends JDialog {

    private final Register register;
    private final Sale sale;
    private final boolean online;
    private final JTextField studentField = new JTextField(16);
    private final JRadioButton wechatButton = new JRadioButton("微信", true);
    private final JRadioButton alipayButton = new JRadioButton("支付宝");
    private final JLabel statusLabel = new JLabel("请扫描校园码或输入 13 位学号");
    private final JButton payButton = new JButton("确认支付");
    private boolean paid;

    public PaymentDialog(Frame owner, Register register, Sale sale, boolean online) {
        super(owner, "收款", true);
        this.register = register;
        this.sale = sale;
        this.online = online;

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 12, 20));

        JLabel amount = new JLabel("应收 " + Money.display(sale.getTotal()) + " 元", SwingConstants.CENTER);
        amount.setFont(UiUtil.MONEY_FONT);
        amount.setForeground(new Color(200, 60, 20));
        JLabel meta = new JLabel("订单 " + sale.getSaleId() + "　网络 " + (online ? "在线" : "断开"),
                SwingConstants.CENTER);
        meta.setForeground(new Color(90, 90, 90));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        amount.setAlignmentX(CENTER_ALIGNMENT);
        meta.setAlignmentX(CENTER_ALIGNMENT);
        top.add(amount);
        top.add(Box.createVerticalStrut(6));
        top.add(meta);

        JPanel form = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 6));
        ButtonGroup group = new ButtonGroup();
        group.add(wechatButton);
        group.add(alipayButton);
        form.add(new JLabel("渠道"));
        form.add(wechatButton);
        form.add(alipayButton);
        form.add(new JLabel("学号"));
        form.add(studentField);

        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
        JButton cancel = new JButton("稍后支付");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 4));
        buttons.add(payButton);
        buttons.add(cancel);

        JPanel center = new JPanel();
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        form.setAlignmentX(CENTER_ALIGNMENT);
        statusLabel.setAlignmentX(CENTER_ALIGNMENT);
        buttons.setAlignmentX(CENTER_ALIGNMENT);
        center.add(form);
        center.add(Box.createVerticalStrut(6));
        center.add(statusLabel);
        center.add(buttons);

        root.add(top, BorderLayout.NORTH);
        root.add(center, BorderLayout.CENTER);
        add(root);

        payButton.setPreferredSize(new Dimension(120, 34));
        payButton.addActionListener(e -> pay());
        cancel.addActionListener(e -> dispose());
        studentField.addActionListener(e -> pay());

        getRootPane().setDefaultButton(payButton);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void pay() {
        String studentId = studentField.getText().trim();
        if (studentId.isEmpty()) {
            statusLabel.setForeground(new Color(190, 40, 40));
            statusLabel.setText("请先扫码或输入 13 位学号");
            return;
        }
        String channel = alipayButton.isSelected() ? "2" : "1";
        payButton.setEnabled(false);
        statusLabel.setForeground(new Color(60, 60, 60));
        statusLabel.setText("正在请求支付平台…");

        new SwingWorker<PaymentResult, Void>() {
            @Override
            protected PaymentResult doInBackground() {
                return register.makePayment(channel, studentId);
            }

            @Override
            protected void done() {
                try {
                    PaymentResult result = get();
                    handle(result);
                } catch (BizException e) {
                    showFailure(e.getMessage());
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    showFailure("操作失败：" + cause.getMessage());
                    cause.printStackTrace(System.err);
                }
            }
        }.execute();
    }

    private void handle(PaymentResult result) {
        if (result.isSuccess()) {
            paid = true;
            statusLabel.setText("支付成功，第三方流水号 " + result.getTxnNo());
            UiUtil.info(this, "支付成功。订单 " + sale.getSaleId() + "\n小票已保存到 receipts 目录。");
            dispose();
        } else if (result.isOfflineAccepted()) {
            paid = true;
            statusLabel.setText("已受理，稍后扣款（" + result.getErrorCode() + "）");
            UiUtil.info(this, "网络不通，已受理并出票。\n订单 " + sale.getSaleId()
                    + "\n网络恢复后自动上传，请保留小票。");
            dispose();
        } else if (result.isTransientFailure()) {
            showFailure("暂未支付成功：" + result.getErrorMsg() + "，可换渠道重试");
        } else {
            showFailure("支付失败：" + result.getErrorMsg() + "（" + result.getErrorCode() + "）");
        }
    }

    private void showFailure(String message) {
        statusLabel.setForeground(new Color(190, 40, 40));
        statusLabel.setText(message);
        UiUtil.error(this, message + "\n订单仍在待支付状态。");
        payButton.setEnabled(true);
    }

    /** true 表示已收款（含离线受理），订单已出票 */
    public boolean isPaid() {
        return paid;
    }
}
