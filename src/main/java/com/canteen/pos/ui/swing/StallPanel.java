package com.canteen.pos.ui.swing;

import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.ReceiptStyle;
import com.canteen.pos.persistence.StallDao;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * 档口与票据（设计文档 5.5 节）：换票面样式、改表头文字，保存后下一次出票立即生效。
 * 样式不写配置文件，写在 STALL.receipt_style，跟文档一致。
 */
public final class StallPanel extends JPanel {

    private final StallDao stallDao;
    private final Register register;
    private final int stallId;

    private final JComboBox<String> styleBox = new JComboBox<>(new String[]{
            "标准样式（宽 34）", "面食区样式（宽 32，带取餐号）", "小炒区样式（宽 40，原价/折后价）"});
    private final JTextField headerField = new JTextField(24);
    private final JLabel currentLabel = new JLabel(" ");

    public StallPanel(StallDao stallDao, Register register, int stallId) {
        super(new BorderLayout(0, 12));
        this.stallDao = stallDao;
        this.register = register;
        this.stallId = stallId;
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("票面设置"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 8, 6, 8);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        c.gridx = 0;
        form.add(new JLabel("样式"), c);
        c.gridx = 1;
        form.add(styleBox, c);
        c.gridy = 1;
        c.gridx = 0;
        form.add(new JLabel("表头文字"), c);
        c.gridx = 1;
        form.add(headerField, c);

        JButton save = new JButton("保存并立即生效");
        c.gridy = 2;
        c.gridx = 1;
        form.add(save, c);

        currentLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 15));
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 8));
        bottom.add(currentLabel);

        JPanel north = new JPanel(new BorderLayout());
        north.add(form, BorderLayout.WEST);
        add(north, BorderLayout.NORTH);
        add(bottom, BorderLayout.CENTER);

        save.addActionListener(e -> save());
        load();
    }

    private void load() {
        ReceiptStyle style = stallDao.findStyle(stallId);
        styleBox.setSelectedIndex(switch (style) {
            case STANDARD -> 0;
            case NOODLE -> 1;
            case STIRFRY -> 2;
        });
        headerField.setText(stallDao.findHeaderText(stallId));
        currentLabel.setText("当前样式 " + style.name() + "（" + style.label() + "），"
                + "表头「" + headerField.getText() + "」；重打旧单也用新样式。");
    }

    private void save() {
        int index = styleBox.getSelectedIndex();
        ReceiptStyle style = index == 1 ? ReceiptStyle.NOODLE : index == 2 ? ReceiptStyle.STIRFRY : ReceiptStyle.STANDARD;
        String header = headerField.getText().trim();
        if (header.isEmpty()) {
            UiUtil.error(this, "表头文字不能为空");
            return;
        }
        UiUtil.guarded(this, () -> {
            stallDao.updateStyle(stallId, style, header);
            register.switchStyle(style, header);
            currentLabel.setText("当前样式 " + style.name() + "（" + style.label() + "），表头「" + header
                    + "」；下一次出票即生效。");
            UiUtil.info(this, "已保存：" + style.label() + "，表头「" + header + "」。");
        });
    }
}
