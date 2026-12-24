package com.canteen.pos.ui.swing;

import com.canteen.pos.common.BizException;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.awt.Font;
import java.util.Enumeration;

/**
 * Swing 公共件：统一样式、只读表格模型、异常到弹窗的统一边界。
 * 和 ConsoleApp 一样，界面层只负责把异常翻译成一句人话，不做业务判断。
 */
public final class UiUtil {

    public static final Font BASE_FONT = new Font("Microsoft YaHei UI", Font.PLAIN, 15);
    public static final Font TITLE_FONT = new Font("Microsoft YaHei UI", Font.BOLD, 22);
    public static final Font MONEY_FONT = new Font("Microsoft YaHei UI", Font.BOLD, 30);

    private UiUtil() {
    }

    /** 统一字体，避免默认 12 号字在小屏上瞎眼 */
    public static void applyGlobalFont() {
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof FontUIResource) {
                UIManager.put(key, new FontUIResource(BASE_FONT));
            }
        }
    }

    public static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    public static JTable table(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setAutoCreateRowSorter(true);
        table.getTableHeader().setReorderingAllowed(false);
        return table;
    }

    public static JLabel label(String text) {
        return new JLabel(text);
    }

    public static JComponent titled(String title, JComponent content) {
        content.setBorder(BorderFactory.createTitledBorder(title));
        return content;
    }

    public static void error(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "提示", JOptionPane.WARNING_MESSAGE);
    }

    public static void info(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "完成", JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String message) {
        return JOptionPane.showConfirmDialog(parent, message, "确认",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }

    /** 统一异常边界：业务异常原样显示，其他异常打日志并给一句"操作失败" */
    public static void guarded(Component parent, Runnable action) {
        try {
            action.run();
        } catch (BizException e) {
            error(parent, e.getMessage());
        } catch (RuntimeException e) {
            e.printStackTrace(System.err);
            error(parent, "操作失败：" + e.getMessage() + "（详情见控制台日志）");
        }
    }
}
