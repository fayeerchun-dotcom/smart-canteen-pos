package com.canteen.pos;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.BackupService;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.SystemUser;
import com.canteen.pos.ui.ConsoleApp;
import com.canteen.pos.ui.InputReader;
import com.canteen.pos.ui.LoginView;

/**
 * 控制台入口：装配依赖 → 登录 → 主菜单 → 关闭 → 备份。
 * 装配细节集中在 PosRuntime，Swing 入口（SwingApp）共用同一份。
 */
public final class App {

    public static void main(String[] args) {
        AppConfig config = AppConfig.load("config.properties");
        try {
            run(config);
        } catch (Exception e) {
            System.err.println("启动失败：" + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        } finally {
            BackupService.backup(config.get("db.path"), "backup");
        }
    }

    private static void run(AppConfig config) throws Exception {
        try (PosRuntime runtime = PosRuntime.open(config)) {
            System.out.println("系统就绪：" + runtime.readyText());

            InputReader in = new InputReader();
            SystemUser user = new LoginView(in, runtime.userDao(), config).login();
            if (user == null) {
                return;
            }
            Register register = runtime.createRegister(user);

            new ConsoleApp(config, register, runtime.saleDao(), runtime.paymentDao(),
                    runtime.productDao(), runtime.ruleDao(), runtime.stallDao(),
                    runtime.sync(), runtime.monitor(), user, in).start();
        }
    }
}
