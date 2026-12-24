# 智慧食堂结算终端

断网时，收银台能否保留订单？网络恢复后，如果平台说“已经收到”，这笔交易还会再计一次吗？

这是一个用 Java 和 SQLite 实现的单机收银课程项目。控制台和 Swing 界面共用同一套计价、支付与补传逻辑。校园身份、支付平台和网络状态均为本地模拟，运行时只需示例数据。

## 先跑一次断网补传

需要 JDK 17 或更高版本和 Maven。以下流程在 JDK 21 上验证。首次构建需要获取 Maven 依赖。

```sh
mvn package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib
bash scripts/demo.sh
```

演示脚本适用于 macOS、Linux 或 WSL，在临时目录中运行。它先取消一笔 4 元订单，再断网受理一笔 8 元订单，退出程序后重启，模拟平台返回“重复交易”，连续触发两次同步。

| 阶段 | 全部订单 | 已取消 | 待上传 | 已确认金额 |
| --- | ---: | ---: | ---: | ---: |
| 断网受理后 | 2 | 1 | 1 | 0.00 元 |
| 重启并恢复网络后 | 2 | 1 | 0 | 8.00 元 |

脚本检查控制台输出并在结果不符时返回非零退出码。模拟回执用来验证客户端如何处理重试，真实平台仍需按订单号去重。

## 实现与取舍

| 问题 | 实现 | 代码入口 |
| --- | --- | --- |
| 同单既有按份菜也有称重菜 | 每条明细按计价策略计算，使用 BigDecimal 取到分，保存成交单价与规则编号 | [计价策略](src/main/java/com/canteen/pos/domain/PricingStrategy.java) |
| 支付超时，无法确认扣款结果 | 将支付记录、订单状态和待同步任务放在同一笔 SQLite 事务中，离线小票提示稍后扣款 | [支付代理](src/main/java/com/canteen/pos/payment/PaymentProxy.java) |
| 网络恢复后重复提交 | 离线表按订单号唯一约束。平台回执 1001 视为已受理，其他失败按指数退避重试 | [同步服务](src/main/java/com/canteen/pos/payment/SyncService.java) · [表结构](src/main/resources/schema.sql) |
| 离线订单何时计入收入 | 全部订单参与计数，仅 PAID 和 SYNCED 计入金额，按分求和，按原下单日统计 | [日汇总](src/main/java/com/canteen/pos/persistence/SaleDao.java) |

支付成功后订单进入 `PAID`。断网时订单先进入 `PAID_OFFLINE`，确认补传后再进入 `SYNCED`。余额不足属于明确失败，订单回到待支付状态。启动时，同步服务会检查中断的上传任务和状态不一致的已同步订单。

## 测试与故障复现

```sh
mvn test
mvn -Dtest=OfflineFlowTest,SettlementRegressionTest test
```

全套 42 项 JUnit 5 测试中，[离线流程](src/test/java/com/canteen/pos/payment/OfflineFlowTest.java)覆盖 7 种情形，[对账与重打回归](src/test/java/com/canteen/pos/persistence/SettlementRegressionTest.java)覆盖 4 种情形。测试为每个持久化场景创建独立临时库。

- **日结多算 4 元。** 19.24 元已支付、20 元已同步、4 元已取消。直接累加得到 43.24 元，按状态汇总后为 39.24 元，订单数仍为 3。另有用例检查离线转已同步、未完成订单和空日期。
- **小票内容与模板不一致。** 首次打印用标准模板，重打切换为面食模板。原实现仅更新内容、次数、时间和状态。[修复后](src/main/java/com/canteen/pos/persistence/ReceiptDao.java)在同一条 UPDATE 中一并更新模板类型，用例检查记录数、模板、内容、状态与次数。

## 手动体验

在项目根目录完成前述构建后，任选一个入口。Windows 原生命令行请把类路径中的冒号替换为分号。

```sh
java -cp "target/classes:target/lib/*" com.canteen.pos.App
java -cp "target/classes:target/lib/*" com.canteen.pos.ui.swing.SwingApp
```

演示账号为收银员 `cashier01`、档口管理员 `admin01`、系统管理员 `sysadmin`，初始演示密码均为 `123456`。请勿输入真实学号或支付信息。

1. 控制台以收银员登录，选择 `1` 新建订单，输入 `P0001` 和份数 `1`，再输入 `P0003` 和克数 `230`。
2. 输入 `q` 结束录入，总价应为 21.80 元。选择模拟渠道 `1`，输入测试编号 `9900000000001`。
3. 选择 `7` 并回车查看当日汇总。输入 `0` 退出。数据库、小票和备份分别写入 data、receipts、backup 目录。

可在 [配置文件](config.properties) 中设置 `network.online = false` 模拟断网，或设置 `payment.mock.mode = TIMEOUT` 模拟超时。应用未对接真实支付网关，未验证多终端并发结算或生产吞吐量。
