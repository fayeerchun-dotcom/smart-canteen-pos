package com.canteen.pos.ui;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.PasswordUtil;
import com.canteen.pos.domain.SystemUser;
import com.canteen.pos.persistence.UserDao;

import java.time.LocalDate;

/**
 * 登录界面：账号 + 密码，连续错三次退出（设计文档 7.1 节）。
 * 登录成功返回用户，角色决定哪些菜单能用；权限判断在 AdminView 的方法里，不只是藏菜单。
 */
public final class LoginView {

    private static final int MAX_TRY = 3;
    private static final String VERSION = "v1.0 · 迭代 4";

    private final InputReader in;
    private final UserDao userDao;
    private final AppConfig config;

    public LoginView(InputReader in, UserDao userDao, AppConfig config) {
        this.in = in;
        this.userDao = userDao;
        this.config = config;
    }

    /** 成功返回用户，三次失败返回 null，由 App 结束进程 */
    public SystemUser login() {
        System.out.println();
        System.out.println(TextUtil.line('=', 66));
        System.out.println(TextUtil.center("智慧食堂 结算终端　" + VERSION, 66));
        System.out.println("档口 " + config.get("stall.no") + "　班次 " + LocalDate.now());
        System.out.println(TextUtil.line('=', 66));
        for (int attempt = 1; attempt <= MAX_TRY; attempt++) {
            String username = in.readLine("账号");
            String password = in.readLine("密码");
            SystemUser user = userDao.findByUsername(username);
            if (user != null && PasswordUtil.verify(password, user.getPasswordHash(), user.getSalt())) {
                System.out.println("登录成功：" + user.getUsername() + "　角色 " + user.getRole().label());
                return user;
            }
            System.out.println("账号或密码错误，还可尝试 " + (MAX_TRY - attempt) + " 次");
        }
        System.out.println("连续三次登录失败，系统退出。");
        return null;
    }
}
