package com.canteen.pos.ui.swing;

import com.canteen.pos.common.BizException;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.persistence.ProductDao;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 菜品管理（设计文档 5.5 节）：只上下架，不删除；改完立刻刷新收银台内存目录。
 */
public final class CatalogPanel extends JPanel {

    private final ProductDao productDao;
    private final Register register;
    private final int stallId;
    private final Runnable onCatalogChanged;

    private final DefaultTableModel model = UiUtil.readOnlyModel("ID", "品名", "方式", "单价", "状态");
    private final JTable table = UiUtil.table(model);
    private final JLabel note = new JLabel(" ");
    private final JButton toggleButton = new JButton("上架 / 下架");
    private List<ProductDescription> products;

    public CatalogPanel(ProductDao productDao, Register register, int stallId, Runnable onCatalogChanged) {
        super(new BorderLayout(0, 8));
        this.productDao = productDao;
        this.register = register;
        this.stallId = stallId;
        this.onCatalogChanged = onCatalogChanged;
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        buttons.add(toggleButton);
        JButton refresh = new JButton("刷新");
        buttons.add(refresh);
        buttons.add(note);
        add(buttons, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(table), BorderLayout.CENTER);

        toggleButton.addActionListener(e -> toggle());
        refresh.addActionListener(e -> refresh());
        refresh();
    }

    public void refresh() {
        products = productDao.findByStall(stallId);
        model.setRowCount(0);
        for (ProductDescription p : products) {
            model.addRow(new Object[]{p.getProductId(), p.getName(),
                    p.getPricingMode() == PricingMode.WEIGHT ? "按重" : "按份",
                    p.unitPriceText(), p.isOnSale() ? "在售" : "已下架"});
        }
        long onSale = products.stream().filter(ProductDescription::isOnSale).count();
        note.setText("共 " + products.size() + " 条，在售 " + onSale + " 条");
    }

    private void toggle() {
        int row = table.getSelectedRow();
        if (row < 0) {
            UiUtil.error(this, "请先选择一个菜品");
            return;
        }
        String productId = String.valueOf(model.getValueAt(table.convertRowIndexToModel(row), 0));
        UiUtil.guarded(this, () -> {
            ProductDescription target = null;
            for (ProductDescription p : products) {
                if (p.getProductId().equals(productId)) {
                    target = p;
                    break;
                }
            }
            if (target == null) {
                throw new BizException("没有这个菜品：" + productId);
            }
            boolean toOnSale = !target.isOnSale();
            productDao.updateStatus(productId, toOnSale, LocalDateTime.now().toString());
            register.refreshCatalog();
            refresh();
            onCatalogChanged.run();
        });
    }
}
