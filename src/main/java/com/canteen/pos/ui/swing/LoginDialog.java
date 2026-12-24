package com.canteen.pos.ui.swing;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.PasswordUtil;
import com.canteen.pos.domain.SystemUser;
import com.canteen.pos.persistence.UserDao;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.time.LocalDate;

/**
 * 登录对话框：账号 + 密码，连错三次关闭（设计文档 7.1 节）。
 * 校验逻辑和控制台 LoginView 完全一致，只是把输入框换成 Swing 组件。
 */
public final class LoginDialog extends JDialog {

    private static final int MAX_TRY = 3;

    private final UserDao userDao;
    private final JTextField usernameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JLabel hintLabel = new JLabel(" ");
    private int attempts;
    private SystemUser user;

    public LoginDialog(Frame owner, UserDao userDao, AppConfig config) {
        super(owner, "智慧食堂 结算终端 · 登录", true);
        this.userDao = userDao;

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(18, 24, 8, 24));

        JLabel title = new JLabel("智慧食堂 结算终端", SwingConstants.CENTER);
        title.setFont(UiUtil.TITLE_FONT);
        title.setAlignmentX(CENTER_ALIGNMENT);
        JLabel sub = new JLabel("v1.0 · 迭代 4　档口 " + config.get("stall.no") + "　" + LocalDate.now(),
                SwingConstants.CENTER);
        sub.setAlignmentX(CENTER_ALIGNMENT);
        sub.setForeground(new Color(90, 90, 90));

        form.add(title);
        form.add(Box.createVerticalStrut(4));
        form.add(sub);
        form.add(Box.createVerticalStrut(16));

        form.add(row("账号", usernameField));
        form.add(Box.createVerticalStrut(8));
        form.add(row("密码", passwordField));
        form.add(Box.createVerticalStrut(10));

        hintLabel.setForeground(new Color(190, 40, 40));
        hintLabel.setAlignmentX(CENTER_ALIGNMENT);
        form.add(hintLabel);

        JButton loginButton = new JButton("登录");
        loginButton.setPreferredSize(new Dimension(96, 32));
        JButton cancelButton = new JButton("退出");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 10));
        buttons.add(loginButton);
        buttons.add(cancelButton);

        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);

        loginButton.addActionListener(e -> submit());
        cancelButton.addActionListener(e -> dispose());
        passwordField.addActionListener(e -> submit());
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());

        getRootPane().setDefaultButton(loginButton);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private JPanel row(String text, JTextField field) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JLabel label = new JLabel(text);
        label.setPreferredSize(new Dimension(44, 26));
        row.add(label);
        row.add(field);
        row.setAlignmentX(CENTER_ALIGNMENT);
        return row;
    }

    private void submit() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        SystemUser matched = userDao.findByUsername(username);
        if (matched != null && PasswordUtil.verify(password, matched.getPasswordHash(), matched.getSalt())) {
            user = matched;
            dispose();
            return;
        }
        attempts++;
        passwordField.setText("");
        passwordField.requestFocusInWindow();
        if (attempts >= MAX_TRY) {
            hintLabel.setText("连续三次登录失败，系统退出。");
            user = null;
            dispose();
            return;
        }
        hintLabel.setText("账号或密码错误，还可尝试 " + (MAX_TRY - attempts) + " 次");
    }

    /** 登录成功返回用户；取消或连错三次返回 null */
    public SystemUser getUser() {
        return user;
    }
}
