package com.canteen.pos.ui.swing;

import com.canteen.pos.common.BizException;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PriceRule;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.RuleType;
import com.canteen.pos.persistence.PriceRuleDao;
import com.canteen.pos.persistence.ProductDao;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 计价规则维护（设计文档 5.5 / 4.7 节）：列表 + 新增 + 删除。
 * 保存前两道关：值域校验（PriceRule.validate）、同目标同时段冲突检查；
 * 删除被历史订单引用的规则时自动降级为停用，旧单金额靠明细快照不变。
 */
public final class RulePanel extends JPanel {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String STALL_LEVEL = "（全档口）";

    private final PriceRuleDao ruleDao;
    private final ProductDao productDao;
    private final Register register;
    private final int stallId;

    private final DefaultTableModel model = UiUtil.readOnlyModel(
            "编号", "类型", "适用", "规则值", "时段", "日期区间", "状态");
    private final JTable table = UiUtil.table(model);
    private final JComboBox<String> typeBox = new JComboBox<>(new String[]{"折扣", "临时价"});
    private final JComboBox<String> productBox = new JComboBox<>();
    private final JTextField valueField = new JTextField("0.80", 8);
    private final JTextField startField = new JTextField("19:00", 6);
    private final JTextField endField = new JTextField("21:00", 6);
    private final JTextField expireField = new JTextField(LocalDate.now().plusDays(30).toString(), 10);
    private final JLabel note = new JLabel(" ");

    public RulePanel(PriceRuleDao ruleDao, ProductDao productDao, Register register, int stallId) {
        super(new BorderLayout(0, 8));
        this.ruleDao = ruleDao;
        this.productDao = productDao;
        this.register = register;
        this.stallId = stallId;
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel north = new JPanel(new BorderLayout());
        north.add(buildForm(), BorderLayout.WEST);
        add(north, BorderLayout.NORTH);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(note, BorderLayout.SOUTH);

        typeBox.addActionListener(e -> syncValueHint());
        refresh();
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("新增规则"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;

        addField(form, c, 0, "类型", typeBox);
        addField(form, c, 1, "适用", productBox);
        addField(form, c, 2, "规则值", valueField);
        addField(form, c, 3, "开始", startField);
        addField(form, c, 4, "结束", endField);
        addField(form, c, 5, "失效日期", expireField);

        JButton save = new JButton("新增规则");
        JButton delete = new JButton("删除 / 停用选中");
        JButton refresh = new JButton("刷新");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        buttons.add(save);
        buttons.add(delete);
        buttons.add(refresh);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 6;
        form.add(buttons, c);

        save.addActionListener(e -> save());
        delete.addActionListener(e -> delete());
        refresh.addActionListener(e -> refresh());
        return form;
    }

    private void addField(JPanel form, GridBagConstraints c, int x, String label, java.awt.Component field) {
        c.gridy = 0;
        c.gridx = x * 2;
        c.gridwidth = 1;
        form.add(new JLabel(label), c);
        c.gridx = x * 2 + 1;
        form.add(field, c);
    }

    private void syncValueHint() {
        boolean discount = typeBox.getSelectedIndex() == 0;
        if (discount && (valueField.getText().isBlank() || valueField.getText().equals("5.00"))) {
            valueField.setText("0.80");
        } else if (!discount && (valueField.getText().isBlank() || valueField.getText().equals("0.80"))) {
            valueField.setText("5.00");
        }
    }

    public void refresh() {
        List<PriceRule> rules = ruleDao.findAll(stallId);
        model.setRowCount(0);
        for (PriceRule rule : rules) {
            model.addRow(new Object[]{rule.getRuleId(), rule.getRuleType().label(),
                    rule.getProductId() == null ? "全档口" : rule.getProductId(),
                    rule.describe(),
                    rule.getStartTime().format(TIME_FMT) + "—" + rule.getEndTime().format(TIME_FMT),
                    rule.getEffectiveDate() + " ~ " + rule.getExpireDate(),
                    rule.isEnabled() ? "启用" : "停用"});
        }
        String selected = (String) productBox.getSelectedItem();
        productBox.removeAllItems();
        productBox.addItem(STALL_LEVEL);
        List<ProductDescription> products = productDao.findByStall(stallId);
        for (ProductDescription p : products) {
            productBox.addItem(p.getProductId() + " " + p.getName());
        }
        if (selected != null) {
            for (int i = 0; i < productBox.getItemCount(); i++) {
                if (productBox.getItemAt(i).equals(selected)) {
                    productBox.setSelectedIndex(i);
                    break;
                }
            }
        }
        note.setText("共 " + rules.size() + " 条规则；规则只在时段与日期区间内生效，明细里的金额是下单时快照。");
    }

    private void save() {
        RuleType type = typeBox.getSelectedIndex() == 1 ? RuleType.TEMP_PRICE : RuleType.DISCOUNT;
        String productText = (String) productBox.getSelectedItem();
        String productId = STALL_LEVEL.equals(productText) || productText == null
                ? null : productText.split(" ")[0];
        BigDecimal value;
        LocalTime start;
        LocalTime end;
        LocalDate expire;
        try {
            value = new BigDecimal(valueField.getText().trim());
            start = LocalTime.parse(startField.getText().trim(), TIME_FMT);
            end = LocalTime.parse(endField.getText().trim(), TIME_FMT);
            expire = LocalDate.parse(expireField.getText().trim());
        } catch (Exception e) {
            UiUtil.error(this, "规则值、时段或日期格式不对，时段用 HH:mm，日期用 yyyy-MM-dd");
            return;
        }
        LocalDate from = LocalDate.now();
        UiUtil.guarded(this, () -> {
            PriceRule.validate(stallId, productId, type, value, start, end, from, expire);
            PriceRule candidate = new PriceRule(-1, stallId, productId, type, value, start, end,
                    from, expire, true);
            PriceRule conflict = findConflict(candidate);
            if (conflict != null) {
                throw new BizException("与规则 " + conflict.getRuleId() + "（" + conflict.describe()
                        + "）时段重叠，拒绝保存");
            }
            int ruleId = ruleDao.insert(candidate);
            register.reloadRules();
            refresh();
            UiUtil.info(this, "规则已保存，编号 " + ruleId + "；下一次录入立即生效。");
        });
    }

    private PriceRule findConflict(PriceRule candidate) {
        for (PriceRule rule : ruleDao.findAll(stallId)) {
            if (!rule.isEnabled()) {
                continue;
            }
            boolean sameTarget = candidate.getProductId() == null
                    ? rule.getProductId() == null
                    : candidate.getProductId().equals(rule.getProductId());
            if (sameTarget && rule.overlaps(candidate)) {
                return rule;
            }
        }
        return null;
    }

    private void delete() {
        int row = table.getSelectedRow();
        if (row < 0) {
            UiUtil.error(this, "请先选中一条规则");
            return;
        }
        int ruleId = ((Number) model.getValueAt(table.convertRowIndexToModel(row), 0)).intValue();
        if (!UiUtil.confirm(this, "删除规则 " + ruleId + "？被历史订单引用时会改为停用。")) {
            return;
        }
        UiUtil.guarded(this, () -> {
            boolean removed = ruleDao.deleteOrDisable(ruleId);
            register.reloadRules();
            refresh();
            UiUtil.info(this, removed
                    ? "规则 " + ruleId + " 已删除；历史订单金额不变。"
                    : "规则 " + ruleId + " 已被历史订单引用，已改为停用：旧单不变，新录入不再命中。");
        });
    }
}
