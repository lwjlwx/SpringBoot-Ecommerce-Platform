# 实测证据

## H2 与通用构建记录

- junit-summary.json：11 项 Spring Boot / H2 集成回归，0 失败、错误和跳过；包含新增长图片路径订单快照用例。
- api-results.json：22 项 H2 HTTP 验收，含两个买家争抢最后库存。
- browser-results.json：30 项 H2 Edge 页面与交易流程验收。
- operations-results.json：6 项 H2 后台运营与手机交互检查。
- frontend-build.txt：前端生产构建输出。
- thesis-layout.json：论文 HTML 目录、图表与页面溢出检查。
- desktop-first-start.json：此前桌面副本 8 项 H2 运行包页面、登录和手机检查。
- desktop-restart.json：此前桌面副本重启后 5 项 H2 健康、会话与商品目录保存检查。
- desktop-launcher.json：此前 H2 桌面副本启动记录；其 JAR 校验值属于当时版本，最终版本以最新交付验收记录为准。

## 真实 MySQL 8.0.39 记录

- mysql-junit-summary.json：12 项真实 MySQL 集成测试，0 失败、错误和跳过；其中 11 项与 H2 共享，另 1 项校验真实数据库、专用库和 READ_COMMITTED。
- mysql-api-results.json：22 项实际 HTTP 交易与异常检查，全部通过。
- mysql-concurrency-results.json：6 项追加检查，全部通过：中文及 emoji 往返、并发同键下单、并发同券占用、支付与取消竞争、重复退款批准、逆序多商品下单。
- mysql-browser-results.json：30 项实际一体 JAR 的 Edge 页面及完整交易流程，全部通过。
- mysql-operations-results.json：6 项商家开通、商品审核、发券、公告与手机交互检查，全部通过。
- mysql-persistence.json：同时停止并重启 MySQL 数据库与应用后，14 张表逐表行数及内容 SHA-256 一致，已有会话仍有效，未重复生成演示数据。
- mysql-database.json：实际数据库为 MySQL 8.0.39；14 张表均使用 InnoDB、utf8mb4_bin，结构 validate 启动成功，商品与订单明细图片列均长 400；连接使用 TLS，检查时负库存和重复幂等键均为 0。

MySQL 测试于 2026-10-16 使用独立本机 8.0.39 实例，接口服务地址 127.0.0.1:8091。JUnit 使用可重建专用库 yunji_it_validation；HTTP 与浏览器使用独立测试数据环境，没有修改用户原有数据库。JUnit 摘要只保留操作系统、Java 版本、测试方法与结果，不复制包含完整环境属性的原始 XML 或数据库密码。

上述持久化检查属于独立 MySQL 联调环境，证明的是该次重启前后数据一致，不等同于备份恢复演练。最终桌面 MySQL 入口的部署验收另以交付验收记录为准，不由这些记录提前推断。

原有截图位于 ../screenshots，MySQL 联调截图位于 ../screenshots/mysql。H2 与 MySQL 分别验证，不能将两种环境的数量混为一轮测试。以上是功能与正确性验证，不是 Docker 验收、大规模性能测试、真实支付或真实物流联调。JSON 中 durationMs 是该次检查耗时，不代表吞吐量或响应时间保证。

## 2026-10-17 桌面与首次启动

- mysql-desktop-first-start.json / mysql-desktop-restart.json：桌面 MySQL 8 项运行包检查及 5 项重启检查。
- mysql-desktop-database.json：实际桌面库、账号授权、TLS、14表与种子数据。
- mysql-desktop-launcher.json：桌面启动、停止、重启及最终端口释放。
- mysql-fresh-launcher.json：全新中文目录的初始化到平稳关闭实测。

详细结果见 ../MySQL联调验收报告.md。
