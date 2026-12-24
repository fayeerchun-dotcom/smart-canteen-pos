package com.canteen.pos.ui.swing;

import com.canteen.pos.PosRuntime;
import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.BackupService;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.SystemUser;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Frame;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Swing 入口：与 App 共用 PosRuntime 装配，先登录再开主窗口。
 * 关窗时停同步线程、关数据库并备份，和退出控制台的收尾一致。
 */
public final class SwingApp {

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load("config.properties");
        installLookAndFeel();
        UiUtil.applyGlobalFont();

        PosRuntime runtime = PosRuntime.open(config);
        System.out.println("系统就绪（GUI）：" + runtime.readyText());

        SystemUser[] holder = new SystemUser[1];
        SwingUtilities.invokeAndWait(() -> {
            LoginDialog dialog = new LoginDialog((Frame) null, runtime.userDao(), config);
            dialog.setVisible(true);
            holder[0] = dialog.getUser();
        });

        if (holder[0] == null) {
            runtime.close();
            BackupService.backup(config.get("db.path"), "backup");
            System.out.println("未登录，已退出。");
            return;
        }

        Register register = runtime.createRegister(holder[0]);
        SwingUtilities.invokeLater(() -> {
            PosFrame frame = new PosFrame(runtime, register, holder[0], config);
            frame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    runtime.close();
                    BackupService.backup(config.get("db.path"), "backup");
                    System.out.println("界面已关闭，数据已保存并备份。");
                    System.exit(0);      // 两个界面定时器还在跑，显式结束进程
                }
            });
            frame.setVisible(true);
        });
    }

    private static void installLookAndFeel() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    return;
                }
            }
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            System.out.println("[WARN] 外观设置失败，用默认外观：" + e.getMessage());
        }
    }
}
