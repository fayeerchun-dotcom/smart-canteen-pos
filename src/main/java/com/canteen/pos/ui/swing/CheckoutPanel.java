package com.canteen.pos.ui.swing;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.persistence.ProductDao;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.util.List;

/**
 * 收银台（设计文档 7.2 / 7.3 节）：左边菜品格、右边订单明细、下边总额与收款。
 * 所有金额与分量校验都交给 Register / Sale，本面板只搬运参数和刷新显示。
 */
public final class CheckoutPanel extends JPanel {

    private final Register register;
    private final ProductDao productDao;
    private final int stallId;
    private final boolean online;
    private final Runnable onStateChanged;

    private final DefaultTableModel productModel = UiUtil.readOnlyModel("ID", "品名", "单价", "方式");
    private final JTable productTable = UiUtil.table(productModel);
    private final DefaultTableModel cartModel = UiUtil.readOnlyModel("行", "品名", "数量", "单价", "小计", "规则");
    private final JTable cartTable = UiUtil.table(cartModel);
    private final JLabel saleLabel = new JLabel("尚未新建订单");
    private final JLabel totalLabel = new JLabel("0.00", SwingConstants.RIGHT);
    private final JLabel quantityHint = new JLabel("份数");
    private final JTextField quantityField = new JTextField("1", 6);
    private final JButton addButton = new JButton("加入订单");
    private final JButton payButton = new JButton("去支付");
    private final JButton endButton = new JButton("结束录入并收款");
    private List<ProductDescription> products;

    public CheckoutPanel(Register register, ProductDao productDao, int stallId,
                         boolean online, Runnable onStateChanged) {
        super(new BorderLayout(10, 10));
        this.register = register;
        this.productDao = productDao;
        this.stallId = stallId;
        this.online = online;
        this.onStateChanged = onStateChanged;
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildCatalog(), buildCart());
        split.setResizeWeight(0.40);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        productTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                presetQuantity();
            }
        });
        productTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    addItem();
                }
            }
        });

        refreshCatalog();
        refreshCart();
    }

    private JPanel buildCatalog() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createTitledBorder("本档口菜品（双击即加入）"));
        productTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(productTable), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        bottom.add(quantityHint);
        bottom.add(quantityField);
        bottom.add(addButton);
        panel.add(bottom, BorderLayout.SOUTH);

        addButton.addActionListener(e -> addItem());
        quantityField.addActionListener(e -> addItem());
        return panel;
    }

    private JPanel buildCart() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createTitledBorder("当前订单"));

        JPanel head = new JPanel(new BorderLayout());
        saleLabel.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 16));
        head.add(saleLabel, BorderLayout.WEST);
        panel.add(head, BorderLayout.NORTH);
        panel.add(new JScrollPane(cartTable), BorderLayout.CENTER);

        JPanel totalPanel = new JPanel(new BorderLayout());
        JPanel totalText = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        totalText.add(new JLabel("应付总额"));
        totalLabel.setFont(UiUtil.MONEY_FONT);
        totalLabel.setForeground(new Color(200, 60, 20));
        totalLabel.setPreferredSize(new Dimension(150, 44));
        totalText.add(totalLabel);
        totalText.add(new JLabel("元"));
        totalPanel.add(totalText, BorderLayout.EAST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        JButton newButton = new JButton("新建订单");
        JButton removeButton = new JButton("删除行");
        JButton changeButton = new JButton("改分量");
        JButton cancelButton = new JButton("取消订单");
        buttons.add(newButton);
        buttons.add(removeButton);
        buttons.add(changeButton);
        buttons.add(cancelButton);
        buttons.add(endButton);
        buttons.add(payButton);
        totalPanel.add(buttons, BorderLayout.WEST);
        panel.add(totalPanel, BorderLayout.SOUTH);

        newButton.addActionListener(e -> newSale());
        removeButton.addActionListener(e -> removeLine());
        changeButton.addActionListener(e -> changeQuantity());
        cancelButton.addActionListener(e -> cancelSale());
        endButton.addActionListener(e -> endSale());
        payButton.addActionListener(e -> payPending());
        payButton.setVisible(false);
        return panel;
    }

    public void refreshCatalog() {
        products = productDao.findByStallAndOnSale(stallId);
        productModel.setRowCount(0);
        for (ProductDescription p : products) {
            String price = p.getPricingMode() == PricingMode.WEIGHT
                    ? Money.display(p.getUnitPrice()) + "/100g"
                    : Money.display(p.getUnitPrice());
            productModel.addRow(new Object[]{p.getProductId(), p.getName(), price,
                    p.getPricingMode() == PricingMode.WEIGHT ? "按重" : "按份"});
        }
        if (!products.isEmpty() && productTable.getSelectedRow() < 0) {
            productTable.setRowSelectionInterval(0, 0);
        }
        presetQuantity();
    }

    private void presetQuantity() {
        ProductDescription p = selectedProduct();
        if (p == null) {
            return;
        }
        if (p.getPricingMode() == PricingMode.WEIGHT) {
            quantityHint.setText("克数");
            if (quantityField.getText().equals("1")) {
                quantityField.setText("230");
            }
        } else {
            quantityHint.setText("份数");
            if (quantityField.getText().equals("230")) {
                quantityField.setText("1");
            }
        }
    }

    private ProductDescription selectedProduct() {
        int row = productTable.getSelectedRow();
        if (row < 0) {
            return null;
        }
        int modelRow = productTable.convertRowIndexToModel(row);
        String id = String.valueOf(productModel.getValueAt(modelRow, 0));
        for (ProductDescription p : products) {
            if (p.getProductId().equals(id)) {
                return p;
            }
        }
        return null;
    }

    private void newSale() {
        UiUtil.guarded(this, () -> {
            Sale sale = register.getCurrentSale();
            if (sale != null) {
                UiUtil.error(this, "已有未完成订单 " + sale.getSaleId() + "，请先结账或取消");
                return;
            }
            register.makeNewSale();
            refreshCart();
        });
    }

    private void addItem() {
        ProductDescription p = selectedProduct();
        if (p == null) {
            UiUtil.error(this, "请先选择菜品");
            return;
        }
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            register.makeNewSale();
            sale = register.getCurrentSale();
        }
        if (sale.getStatus() != SaleStatus.IN_PROGRESS) {
            UiUtil.error(this, "订单已结束录入，不能再加菜；请先收款或取消订单");
            return;
        }
        BigDecimal quantity;
        try {
            quantity = new BigDecimal(quantityField.getText().trim());
        } catch (NumberFormatException e) {
            UiUtil.error(this, "数量格式不对：" + quantityField.getText());
            return;
        }
        UiUtil.guarded(this, () -> {
            register.enterItem(p.getProductId(), quantity, false);
            refreshCart();
        });
    }

    private void removeLine() {
        Integer lineNo = selectedLineNo();
        if (lineNo == null) {
            UiUtil.error(this, "请先选中要删除的行");
            return;
        }
        UiUtil.guarded(this, () -> {
            register.removeLine(lineNo);
            refreshCart();
        });
    }

    private void changeQuantity() {
        Integer lineNo = selectedLineNo();
        if (lineNo == null) {
            UiUtil.error(this, "请先选中要改的行");
            return;
        }
        SalesLineItem line = findLine(lineNo);
        if (line == null) {
            return;
        }
        String hint = line.getPricingModeSnapshot() == PricingMode.WEIGHT ? "克数（10—5000 整数）" : "份数（0.5 的倍数）";
        String input = JOptionPane.showInputDialog(this, hint, line.getQuantity().stripTrailingZeros().toPlainString());
        if (input == null || input.isBlank()) {
            return;
        }
        BigDecimal quantity;
        try {
            quantity = new BigDecimal(input.trim());
        } catch (NumberFormatException e) {
            UiUtil.error(this, "数量格式不对：" + input);
            return;
        }
        UiUtil.guarded(this, () -> {
            register.updateLineQuantity(lineNo, quantity);
            refreshCart();
        });
    }

    private void cancelSale() {
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            UiUtil.error(this, "当前没有订单");
            return;
        }
        if (!UiUtil.confirm(this, "确认取消订单 " + sale.getSaleId() + "？取消后不能恢复。")) {
            return;
        }
        UiUtil.guarded(this, () -> {
            register.cancelSale("收银员取消");
            refreshCart();
        });
    }

    private void endSale() {
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            UiUtil.error(this, "请先新建订单并录入菜品");
            return;
        }
        if (sale.getStatus() == SaleStatus.IN_PROGRESS) {
            UiUtil.guarded(this, () -> {
                register.endSale();
                refreshCart();
            });
        }
        Sale pending = register.getCurrentSale();
        if (pending != null && pending.getStatus() == SaleStatus.PENDING_PAYMENT) {
            openPayment(pending);
        }
    }

    private void payPending() {
        Sale sale = register.getCurrentSale();
        if (sale == null || sale.getStatus() != SaleStatus.PENDING_PAYMENT) {
            UiUtil.error(this, "当前没有待支付的订单");
            return;
        }
        openPayment(sale);
    }

    private void openPayment(Sale sale) {
        Frame owner = (Frame) javax.swing.SwingUtilities.getWindowAncestor(this);
        PaymentDialog dialog = new PaymentDialog(owner, register, sale, online);
        dialog.setVisible(true);
        refreshCart();
        if (dialog.isPaid()) {
            refreshCatalog();
            onStateChanged.run();
        }
    }

    /** 把当前订单刷到表格与总额；订单为空时显示占位文字 */
    public void refreshCart() {
        Sale sale = register.getCurrentSale();
        cartModel.setRowCount(0);
        if (sale == null) {
            saleLabel.setText("尚未新建订单");
            totalLabel.setText("0.00");
            endButton.setEnabled(false);
            payButton.setVisible(false);
            return;
        }
        saleLabel.setText("单号 " + sale.getSaleId() + "　状态 " + sale.getStatus().label()
                + "　" + sale.getItemCount() + " 行");
        for (SalesLineItem line : sale.getLines()) {
            String price = line.getPricingModeSnapshot() == PricingMode.WEIGHT
                    ? Money.display(line.getEffectiveUnitPrice()) + "/100g"
                    : Money.display(line.getEffectiveUnitPrice());
            cartModel.addRow(new Object[]{line.getLineNo(), line.getProductNameSnapshot(),
                    line.quantityText(), price, Money.display(line.getSubtotal()),
                    line.getRuleText() == null ? "" : line.getRuleText()});
        }
        totalLabel.setText(Money.display(sale.getTotal()));
        boolean pending = sale.getStatus() == SaleStatus.PENDING_PAYMENT;
        endButton.setEnabled(sale.getStatus() == SaleStatus.IN_PROGRESS);
        payButton.setVisible(pending);
        onStateChanged.run();
    }

    private Integer selectedLineNo() {
        int row = cartTable.getSelectedRow();
        if (row < 0) {
            return null;
        }
        Object value = cartModel.getValueAt(cartTable.convertRowIndexToModel(row), 0);
        return value instanceof Integer ? (Integer) value : null;
    }

    private SalesLineItem findLine(int lineNo) {
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            return null;
        }
        for (SalesLineItem line : sale.getLines()) {
            if (line.getLineNo() == lineNo) {
                return line;
            }
        }
        return null;
    }
}
