package com.canteen.pos.ui.swing;

import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.SaleDao;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 交易查询（设计文档 5.7 / 7.5 节）：条件 → 结果表 → 明细表 → 重打。
 * 动态 SQL 由 SaleDao 负责，这里只收集条件、刷新两张表。
 */
public final class QueryPanel extends JPanel {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final SaleDao saleDao;
    private final PaymentDao paymentDao;
    private final Register register;

    private final JTextField fromField = new JTextField(LocalDate.now().toString(), 10);
    private final JTextField toField = new JTextField(LocalDate.now().toString(), 10);
    private final JTextField prefixField = new JTextField(16);
    private final JComboBox<String> statusBox = new JComboBox<>(new String[]{
            "全部", "待支付", "已支付", "离线待同步", "已同步", "已取消"});
    private final DefaultTableModel model = UiUtil.readOnlyModel("单号", "时间", "状态", "金额", "行数");
    private final JTable table = UiUtil.table(model);
    private final DefaultTableModel detailModel = UiUtil.readOnlyModel("行", "品名", "数量", "单价", "小计", "规则");
    private final JTable detailTable = UiUtil.table(detailModel);
    private final JLabel paymentLabel = new JLabel(" ");
    private final JLabel note = new JLabel(" ");
    private final JButton reprintButton = new JButton("重打小票");

    public QueryPanel(SaleDao saleDao, PaymentDao paymentDao, Register register) {
        super(new BorderLayout(0, 8));
        this.saleDao = saleDao;
        this.paymentDao = paymentDao;
        this.register = register;
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel condition = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        condition.setBorder(BorderFactory.createTitledBorder("查询条件"));
        condition.add(new JLabel("开始"));
        condition.add(fromField);
        condition.add(new JLabel("结束"));
        condition.add(toField);
        condition.add(new JLabel("单号前缀"));
        condition.add(prefixField);
        condition.add(new JLabel("状态"));
        condition.add(statusBox);
        JButton queryButton = new JButton("查询");
        condition.add(queryButton);
        condition.add(reprintButton);
        add(condition, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        detailTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        JPanel detailPanel = new JPanel(new BorderLayout(0, 4));
        detailPanel.add(new JScrollPane(detailTable), BorderLayout.CENTER);
        JPanel detailFoot = new JPanel(new BorderLayout());
        detailFoot.add(paymentLabel, BorderLayout.WEST);
        JButton reprintBottom = new JButton("重打小票");
        detailFoot.add(reprintBottom, BorderLayout.EAST);
        detailPanel.add(detailFoot, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(table), detailPanel);
        split.setResizeWeight(0.55);
        add(split, BorderLayout.CENTER);
        add(note, BorderLayout.SOUTH);

        queryButton.addActionListener(e -> query());
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        reprintButton.addActionListener(e -> reprint());
        reprintBottom.addActionListener(e -> reprint());
        query();
    }

    private void query() {
        LocalDate from;
        LocalDate to;
        try {
            from = LocalDate.parse(fromField.getText().trim());
            to = LocalDate.parse(toField.getText().trim());
        } catch (Exception e) {
            UiUtil.error(this, "日期格式应为 yyyy-MM-dd");
            return;
        }
        SaleStatus status = statusOf((String) statusBox.getSelectedItem());
        String prefix = prefixField.getText().trim();
        UiUtil.guarded(this, () -> {
            List<Sale> sales = saleDao.findByCondition(from, to, prefix, status, 50);
            model.setRowCount(0);
            for (Sale sale : sales) {
                model.addRow(new Object[]{sale.getSaleId(),
                        sale.getSaleTime().format(TIME_FMT),
                        sale.getStatus().label(),
                        Money.display(sale.getTotal()),
                        sale.getItemCount()});
            }
            note.setText(sales.isEmpty() ? "没有符合条件的订单"
                    : "共 " + sales.size() + " 条" + (sales.size() == 50 ? "（已达 50 条上限，请缩小范围）" : ""));
            detailModel.setRowCount(0);
            paymentLabel.setText(" ");
            reprintButton.setEnabled(false);
            if (model.getRowCount() > 0) {
                table.setRowSelectionInterval(0, 0);
            }
        });
    }

    private void showSelected() {
        String saleId = selectedSaleId();
        if (saleId == null) {
            return;
        }
        UiUtil.guarded(this, () -> {
            Sale sale = register.findSale(saleId);
            detailModel.setRowCount(0);
            if (sale == null) {
                paymentLabel.setText("没有这个订单：" + saleId);
                reprintButton.setEnabled(false);
                return;
            }
            for (SalesLineItem line : sale.getLines()) {
                String price = line.getPricingModeSnapshot() == PricingMode.WEIGHT
                        ? Money.display(line.getEffectiveUnitPrice()) + "/100g"
                        : Money.display(line.getEffectiveUnitPrice());
                detailModel.addRow(new Object[]{line.getLineNo(), line.getProductNameSnapshot(),
                        line.quantityText(), price, Money.display(line.getSubtotal()),
                        line.getRuleText() == null ? "" : line.getRuleText()});
            }
            Payment payment = paymentDao.findBySaleId(saleId);
            if (payment == null) {
                paymentLabel.setText("单号 " + saleId + "　" + sale.getStatus().label()
                        + "　总额 " + Money.display(sale.getTotal()) + "　支付：无记录");
            } else {
                String txn = payment.getThirdPartyTxnNo() == null ? "" : "　流水号 " + payment.getThirdPartyTxnNo();
                String err = payment.getErrorMsg() == null ? "" : "　说明 " + payment.getErrorMsg();
                paymentLabel.setText("单号 " + saleId + "　" + sale.getStatus().label()
                        + "　总额 " + Money.display(sale.getTotal())
                        + "　支付 " + payment.getChannel().label() + " " + payment.getStatus().label()
                        + txn + err);
            }
            reprintButton.setEnabled(payment != null);
        });
    }

    private void reprint() {
        String saleId = selectedSaleId();
        if (saleId == null) {
            UiUtil.error(this, "请先选中一条订单");
            return;
        }
        UiUtil.guarded(this, () -> {
            register.reprint(saleId);
            UiUtil.info(this, "小票已重打：" + saleId);
        });
    }

    private String selectedSaleId() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return null;
        }
        return String.valueOf(model.getValueAt(table.convertRowIndexToModel(row), 0));
    }

    private SaleStatus statusOf(String label) {
        if (label == null) {
            return null;
        }
        return switch (label) {
            case "待支付" -> SaleStatus.PENDING_PAYMENT;
            case "已支付" -> SaleStatus.PAID;
            case "离线待同步" -> SaleStatus.PAID_OFFLINE;
            case "已同步" -> SaleStatus.SYNCED;
            case "已取消" -> SaleStatus.CANCELLED;
            default -> null;
        };
    }
}
