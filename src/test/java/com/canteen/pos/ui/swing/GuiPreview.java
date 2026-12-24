package com.canteen.pos.ui.swing;

import com.canteen.pos.PosRuntime;
import com.canteen.pos.common.AppConfig;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.SystemUser;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;

/**
 * 只用于开发期自检：按指定页签把主窗口（或登录框）离屏绘制成 PNG，写完退出。
 * 不参与 surefire（类名不以 Test 结尾），也不属于交付路径。
 *
 * 用法：GuiPreview &lt;config&gt; &lt;tabIndex|-1 登录框&gt; &lt;cart:0|1&gt; &lt;png 或 -&gt; [user]
 */
public final class GuiPreview {

    public static void main(String[] args) throws Exception {
        String configPath = args.length > 0 ? args[0] : "config.properties";
        int tabIndex = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        String mode = args.length > 2 ? args[2] : "";
        String png = args.length > 3 ? args[3] : "-";
        String username = args.length > 4 ? args[4] : "admin01";

        AppConfig config = AppConfig.load(configPath);
        PosRuntime runtime = PosRuntime.open(config);

        SwingUtilities.invokeAndWait(() -> {
            try {
                if (tabIndex == -1) {
                    LoginDialog dialog = new LoginDialog(null, runtime.userDao(), config);
                    dialog.addNotify();
                    dialog.pack();
                    dialog.validate();
                    save(((JComponent) dialog.getContentPane()), png);
                    return;
                }
                SystemUser user = runtime.userDao().findByUsername(username);
                if (user == null) {
                    throw new IllegalStateException("没有这个账号：" + username);
                }
                Register register = runtime.createRegister(user);
                if ("cart".equals(mode)) {
                    register.makeNewSale();
                    register.enterItem("P0001", BigDecimal.ONE, false);
                    register.enterItem("P0003", new BigDecimal("230"), false);
                    register.endSale();
                } else if ("seed".equals(mode)) {
                    seedRule(runtime, config);
                    seedDemoOrders(register);
                } else if ("offline".equals(mode)) {
                    register.makeNewSale();
                    register.enterItem("P0002", BigDecimal.ONE, false);
                    register.endSale();
                    register.makePayment("1", "9900000000001");
                }
                PosFrame frame = new PosFrame(runtime, register, user, config);
                frame.addNotify();
                frame.setSize(1240, 820);
                frame.validate();
                frame.tabbedPane().setSelectedIndex(Math.min(tabIndex, frame.tabbedPane().getTabCount() - 1));
                frame.validate();
                if ("-".equals(png)) {
                    frame.setVisible(true);
                } else {
                    save((JComponent) frame.getContentPane(), png);
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        if (!"-".equals(png)) {
            runtime.close();
            System.exit(0);
        }
    }

    /** 预览库里放一条正式的晚间折扣规则，规则页与收银页都能看到 */
    private static void seedRule(PosRuntime runtime, AppConfig config) {
        int stallId = config.getInt("stall.id");
        if (!runtime.ruleDao().findAll(stallId).isEmpty()) {
            return;
        }
        runtime.ruleDao().insert(new com.canteen.pos.domain.PriceRule(-1, stallId, null,
                com.canteen.pos.domain.RuleType.DISCOUNT, new BigDecimal("0.80"),
                java.time.LocalTime.of(19, 0), java.time.LocalTime.of(21, 0),
                java.time.LocalDate.now(), java.time.LocalDate.now().plusDays(30), true));
    }

    /** 造几条不同状态的订单，方便截图里看到已支付 / 待支付 / 已取消 */
    private static void seedDemoOrders(Register register) {
        register.makeNewSale();
        register.enterItem("P0001", BigDecimal.ONE, false);
        register.enterItem("P0003", new BigDecimal("230"), false);
        register.endSale();
        com.canteen.pos.payment.PaymentResult result = register.makePayment("1", "9900000000001");
        System.out.println("演示支付结果：success=" + result.isSuccess()
                + " offline=" + result.isOfflineAccepted()
                + " code=" + result.getErrorCode() + " msg=" + result.getErrorMsg());
        if (!(result.isSuccess() || result.isOfflineAccepted())) {
            register.cancelSale("演示：支付未成功");
        }

        register.makeNewSale();
        register.enterItem("P0001", new BigDecimal("0.5"), false);
        register.cancelSale("演示：学生临时离开");

        register.makeNewSale();
        register.enterItem("P0002", new BigDecimal("2"), false);
        register.endSale();
    }

    private static void save(JComponent content, String png) throws Exception {
        content.setDoubleBuffered(false);
        BufferedImage image = new BufferedImage(content.getWidth(), content.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        content.paint(g);
        g.dispose();
        File out = new File(png);
        if (out.getParentFile() != null) {
            out.getParentFile().mkdirs();
        }
        ImageIO.write(image, "png", out);
        System.out.println("已输出：" + out.getAbsolutePath() + "  " + image.getWidth() + "x" + image.getHeight());
    }
}
