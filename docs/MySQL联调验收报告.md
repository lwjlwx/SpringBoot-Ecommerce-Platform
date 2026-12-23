# MySQL 真实环境联调验收报告

业务验收日期：2026-10-16；桌面部署与全新目录启动验收：2026-10-17。

## 环境与结果

本机真实 MySQL Community Server 8.0.39，Windows 11，Java 23.0.2（源码目标 Java 17），Spring Boot 3.5.7。测试使用独立实例及专用库，原 MySQL80 服务保持停止，原数据库未修改。

| 验证内容 | 实际结果 | 证据文件（test-evidence 下） |
| --- | --- | --- |
| 真实 MySQL 集成测试 | 12 项全部通过；数据库类型、专用库和 READ_COMMITTED 已从应用连接验证 | mysql-junit-summary.json |
| HTTP 交易与权限 | 22 项全部通过，含下单、支付、发货、收货、评价、退款及最后库存竞争 | mysql-api-results.json |
| 中文与并发一致性 | 6 项全部通过：emoji、同键幂等、同券占用、支付/取消、重复退款、多商品逆序 | mysql-concurrency-results.json |
| 正式运行包浏览器验收 | 30 项主流程 + 6 项运营与手机交互全部通过 | mysql-browser-results.json、mysql-operations-results.json |
| 手工 SQL 与数据库结构 | 14 张表均为 InnoDB / utf8mb4_bin；ddl-auto=validate 启动成功；无负库存或重复幂等键 | mysql-database.json |
| 数据库和应用同时重启 | 14 张表行数及内容 SHA-256 全部一致；原会话保留，无重复种子数据 | mysql-persistence.json |
| 桌面 MySQL 运行包 | 8 项页面、三角色登录、手机操作通过；重启后 5 项健康、会话、目录检查通过 | mysql-desktop-first-start.json、mysql-desktop-restart.json |
| 桌面实际数据库 | yunji 库14张表，5个种子账号、26件商品、12笔种子订单、6个分类，TLS连接 | mysql-desktop-database.json |
| Windows 中文目录首次启动 | 全新目录初始化、启动、健康检查、数据库连接及平稳停止通过 | mysql-fresh-launcher.json |
| 桌面启停 | 启动、停止、重新启动、最终关闭通过，应用与数据库端口释放 | mysql-desktop-launcher.json |

MySQL 的 76 项业务/接口/浏览器检查与桌面追加检查分开记录，不将数量解释为代码覆盖率或性能指标。H2 同时完成 11 项回归测试，0 失败、错误或跳过。

## 桌面使用

项目位置：`D:\Desktop\SpringBoot电商交易平台毕业设计`。

- 双击 `START-MYSQL.bat` 启动真实 MySQL 和商城；双击 `STOP-MYSQL.bat` 平稳关闭。
- 商城：`http://127.0.0.1:8080`。数据库：`127.0.0.1:3307`，库名 `yunji`，应用账号 `yunji_app`。
- 数据保存于项目 `.mysql-local/data`；随机密码保存在本机 `.mysql-local/local.json`，不包含在项目压缩包里。
- 原 `START.bat` / `STOP.bat` 仍用于 H2；切换前关闭当前模式，两种数据库数据独立，原 H2 文件保留。
- 桌面 MySQL 保留正常演示种子数据；接口及并发测试订单保留在独立测试库，没有导入桌面演示库。

## 本次修复

1. 商品图片路径允许400字符，而订单快照原为255字符。统一订单明细字段为400，更新DDL与数据字典，并增加312字符路径下单回归。
2. MySQL在Windows中文目录下的配置文件使用系统ANSI编码；JSON继续UTF-8。通过GetACP识别本机代码页，拒绝无法表示的路径。
3. MySQL服务器以 `--no-monitor` 启动，避免Windows监控进程重新传递中文参数的问题，重启由项目脚本管理；本模式不使用SQL RESTART命令。
4. 原生客户端通过工作目录和ASCII配置文件名读取凭据，兼容中文项目路径；Windows PowerShell 5保留初始化进程句柄，可靠取得退出码。
5. 停止实例后等待其进程退出，启动时等待认证SQL成功，再启动应用；避免过早重启导致数据库文件锁未释放。

Windows路径及启动选项依据：[MySQL Windows限制](https://dev.mysql.com/doc/refman/8.0/en/windows-restrictions.html)、[MySQL服务端选项](https://dev.mysql.com/doc/refman/8.0/en/server-options.html)。具体兼容性结论同时经过本机实测。

## 产物与范围

运行包：`release/commerce-platform.jar`，62,233,779 字节；SHA-256：`d682549bdc915ebd3168d07d9a0f54e5b28d64b1f0e1d3efb4e14b18d675b0b3`。

论文已补入真实MySQL验证内容并重新生成离线HTML。MySQL8.4、Docker、大规模压测、故障切换、备份恢复、真实支付和实时物流未在本次验证中执行；不能由本机8.0.39的结果推断这些范围也已通过。
