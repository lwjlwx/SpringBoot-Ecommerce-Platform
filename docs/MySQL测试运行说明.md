# MySQL 自动化集成测试运行说明

项目保留默认 H2 测试，另外提供 `MySqlCommerceIntegrationTest`。该类在真实 MySQL 8.x 上复用11 项业务集成测试，并新增数据库产品、当前数据库、连接隔离级别的验证，共 12 项。启用时加载正式 `mysql` 配置，连接级别须为 `READ_COMMITTED`。

## 1. 先建立专用测试数据库

请在用于开发验证的 MySQL 实例上建立一个独立数据库，例如 `yunji_it_integration`，字符集使用 `utf8mb4`，并为测试账号授予该库内的建表、删表和增删改查权限。测试账号不要使用正式环境账号，也无需服务器级管理权限。

测试使用 `spring.jpa.hibernate.ddl-auto=create-drop`：启动时重建实体表，测试结束时删除实体表。测试库仅保存可丢弃的演示和测试数据。请勿向该库存入需要保留的数据。

程序在 Spring 数据源初始化之前检查 JDBC URL，数据库名必须满足 `yunji_it_` 前缀且只包含英文字母、数字和下划线；不接受多主机地址、URL 内账号密码或编码后的数据库名称。未启用显式开关时，MySQL 测试类直接跳过，不会尝试连接数据库。

## 2. 默认 H2 回归

需要 JDK 17 或更高版本及 Maven。在项目根目录执行：

```powershell
Set-Location .\backend
mvn '-Dtest=CommerceIntegrationTest' test
```

正常结果为 11 项测试通过。直接执行 `mvn test` 时，还会扫描 MySQL 测试类；未启用开关时该类显示为跳过，这是预期行为。

## 3. 显式启用真实 MySQL 测试

先确认以下 URL 指向刚创建的专用测试库。示例端口 `3307` 需要改成测试实例实际端口。

```powershell
$env:YUNJI_MYSQL_TEST_ENABLED = 'true'
$env:YUNJI_MYSQL_TEST_URL = 'jdbc:mysql://127.0.0.1:3307/yunji_it_integration?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai'
$env:YUNJI_MYSQL_TEST_USERNAME = 'yunji_it'
$testCredential = Get-Credential -UserName $env:YUNJI_MYSQL_TEST_USERNAME -Message '请输入专用 MySQL 测试账号密码'
$env:YUNJI_MYSQL_TEST_PASSWORD = $testCredential.GetNetworkCredential().Password
try {
  # 当前目录为项目 backend 目录。
  mvn '-Dtest=MySqlCommerceIntegrationTest' test
  if ($LASTEXITCODE -ne 0) { throw 'MySQL 集成测试未通过，请检查 Surefire 报告。' }
} finally {
  Remove-Item Env:YUNJI_MYSQL_TEST_PASSWORD -ErrorAction SilentlyContinue
  Remove-Item Env:YUNJI_MYSQL_TEST_ENABLED -ErrorAction SilentlyContinue
  $testCredential = $null
}
```

账号密码仅通过当前进程环境传递，不写入源码或 Maven 命令参数。不要提交本地凭据文件。

运行完成后查看 `backend/target/surefire-reports/TEST-com.yunji.commerce.MySqlCommerceIntegrationTest.xml`；只有 `tests="12" failures="0" errors="0" skipped="0"` 才算完整通过，启用开关遗漏而得到的“跳过”不能作为 MySQL 联调通过的证据。

## 4. 覆盖范围与实际限制

- 创建订单、服务端金额计算、幂等请求、取消订单后库存与优惠券恢复。
- 模拟付款、商家发货、收货、评价，以及非法状态转换拦截。
- 退款拒绝、退款同意、库存恢复。
- 身份与资源归属校验、禁用用户会话失效、修改密码后旧会话失效。
- 商品输入校验、上架审核、管理员创建商家与优惠券。
- 默认地址一致性、未付款订单超时处理、订单金额上限。
- 超过 255 字符但符合商品校验的图片路径能够下单，订单快照完整保留路径。
- 实际数据库必须是 MySQL 8 或以上，数据库名称与测试 URL 相符，隔离级别必须为 READ_COMMITTED。

这些测试通过 MockMvc 调用实际 Spring Security、控制器、服务与数据库，不使用模拟数据库对象。真实 HTTP、浏览器操作、数据库重启后的持久化和并发库存竞争应结合项目的接口及浏览器验收脚本另行执行；这里的 12 项不替代那些检查，也不代表压力测试或真实支付渠道联调。

