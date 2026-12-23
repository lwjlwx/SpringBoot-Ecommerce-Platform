# 部署与 MySQL 指南

本项目有三种运行方式：已打包 JAR + H2、源码开发、MySQL 独立数据库。默认演示不需要 MySQL。本机 MySQL 8.0.39 已通过集成、接口、并发一致性与浏览器联调，Docker 尚未实机验证，具体范围见《测试计划与记录》。

## 1. 直接运行交付版本

在项目根目录双击 `START.bat` 或 `一键启动商城.bat`，脚本查找 Java 17 或更新运行时，启动 `release/commerce-platform.jar`，等待健康检查后打开 `http://127.0.0.1:8080`。使用结束运行 `STOP.bat` 或 `关闭商城.bat`。关闭网页不会停止服务。

```powershell
# 项目根目录，指定端口或不自动开浏览器
.\start.ps1 -Port 8081 -NoBrowser
.\stop.ps1
```

默认 H2 数据位置为启动工作目录下 `data/yunji.mv.db`。根目录 START 固定工作目录为项目根，使用 `commerce-platform/data/yunji.mv.db`；在 backend 目录执行 `mvn spring-boot:run` 或把 IDE 工作目录设为 backend，则使用 `commerce-platform/backend/data/yunji.mv.db`。这是两份互相独立的演示库，不是数据丢失。需要共享数据时应明确配置同一绝对数据库路径，并确保同一时间只有一个进程访问嵌入式数据库。

首次启动在空库生成 5 个账号、6 个分类、26 个商品和 12 笔涵盖状态的示例订单。以后启动保留操作结果，不重新覆盖用户数据。不要在应用运行中复制或删除 H2 数据库文件；需要备份时先停止程序，将整个 data 目录复制到带日期的备份目录。

## 2. 源码开发与重新构建

源码目标为 Java 17，使用 Maven 3.6.3+；前端使用 Vue 3、Vite 5 和 npm 锁定依赖。根 README 给出项目采用的 Node 版本下限；最终实测版本见测试记录。

```powershell
# 终端一，进入 backend
mvn spring-boot:run

# 终端二，进入 frontend
npm ci
npm run dev

# 回到项目根目录，一次构建前端、后端测试和可运行 JAR
.\build.ps1
```

前端开发服务器将 `/api` 转发给 `127.0.0.1:8080`，浏览器应打开 Vite 终端给出的开发地址。整合打包后，前端静态资源由 Spring Boot 同源提供，启动 JAR 即可访问页面。构建失败时先看具体日志，不应使用跳过测试作为默认解决方式。

## 3. MySQL 本机部署

本次交付新增 `START-MYSQL.bat` 和 `STOP-MYSQL.bat`。桌面项目路径保持不变；使用这两个入口可启动和停止本机独立 MySQL 模式。首次配置、数据保存位置与账号设置详见《MySQL本机使用说明》。`START.bat`/`STOP.bat` 保留原 H2 模式，切换模式前先关闭当前应用，避免同用 8080 端口。两种模式的数据独立，MySQL 联调不包含 H2 历史数据迁移。

以下步骤适用于自行管理其他 MySQL 实例。

### 3.1 建库与账号

使用 MySQL 8.0 或 8.4 的独立测试库。用管理账号打开 MySQL 客户端，在执行 `database/mysql-bootstrap.sql` 之前替换其中示例密码。脚本创建 `yunji` 数据库与本机账号，不包含删除操作。若同名账号已存在，`CREATE USER IF NOT EXISTS` 不会重置其密码，需要按已有账号状态处理。

```sql
-- 在 MySQL 管理客户端中执行；路径使用实际项目位置
SOURCE D:/path/to/commerce-platform/database/mysql-bootstrap.sql;
```

默认 `ddl-auto=update` 由 Hibernate 根据实体创建结构，通常无需再手动执行 schema。若希望先查看结构，可在独立空库执行 `mysql-schema.sql`，然后设置 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` 启动核验。该脚本是当前结构参考，不是给已有库自动升级的迁移脚本。

表采用 InnoDB，金额列使用 DECIMAL(12,2)，中文使用 utf8mb4。结构参考显式选择 utf8mb4_bin 排序规则，使字符串匹配语义更可控；如果通过其他方式建库，用户名大小写及唯一性行为可能受数据库默认排序规则影响，应在目标环境验证。

### 3.2 环境变量

先停止正在运行的默认演示服务。在同一个 PowerShell 终端中设置：

```powershell
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = '3306'
$env:DB_NAME = 'yunji'
$env:DB_USERNAME = 'yunji'
$env:DB_PASSWORD = '替换为实际数据库密码'
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=Asia/Shanghai'
.\start.ps1 -Profile mysql
```

高级连接可以设置 `DB_URL` 覆盖完整 JDBC 地址，或设置 Spring 标准 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME` 和 `SPRING_DATASOURCE_PASSWORD`。当前配置使用 `DB_USERNAME`，不是 `DB_USER`。变量通过当前进程传给 Java；把变量写入 `.env` 并不会自动让普通 PowerShell 启动脚本读取它，`.env` 主要用于 Compose。

数据库默认名称为 `yunji`，不是 `yunji_commerce`。应用默认监听 127.0.0.1；若确需局域网访问，应明确设置 `SERVER_ADDRESS` 并配置访问边界。默认演示只向本机开放。

### 3.3 验证

启动日志应显示 MySQL 驱动和成功创建连接，访问 `/api/health` 在初始化完成后返回 200/UP；仍在启动时返回 503/STARTING。随后验证登录、商品查询和完整下单流程，就绪信号不替代完整交易测试。

MySQL profile 的连接池显式使用 `TRANSACTION_READ_COMMITTED`，配合服务层写锁，使等待买家锁后读取最新已提交的幂等记录与领券状态。不要直接删除该配置并假设默认隔离级别行为一致。本次已在 MySQL 8.0.39 上验证实际连接的 READ_COMMITTED 隔离级别，并通过同键下单、优惠券占用、支付与取消、重复退款批准及逆序多商品下单等并发检查；更换数据库版本或配置后应重新执行相关检查。

```powershell
# Python 可用时，在独立测试数据环境执行 HTTP 冒烟检查
python .\scripts\api-smoke.py --url http://127.0.0.1:8080 --output .\docs\test-evidence\mysql-api-results.json
```

该脚本会创建测试用户、商品和订单，适合测试库。测试结束核对订单、库存、券和状态，保存输出，不只看启动成功。H2 数据不会自动迁移到 MySQL；需要迁移时应设计导出导入和标识映射，而不是复制 H2 文件到 MySQL 数据目录。

真实 MySQL 集成测试的安全开关、专用测试库要求与运行命令见《MySQL测试运行说明》。已通过的结果包括 12 项集成测试、22 项 HTTP 检查、6 项追加一致性检查和 36 项浏览器检查；证据保存在 docs/test-evidence 中以 mysql- 开头的 JSON 文件。测试操作会改变测试库数据，运行前应区分日常演示库与可丢弃测试库。

## 4. Docker Compose

本节提供部署配置与操作方法，Docker 本次未实机执行。MySQL 8.0.39 的本机测试结果不代表 MySQL 8.4 容器部署已通过。

前提是本机已经安装并启动 Docker Engine/兼容 Docker Desktop 环境。复制 `.env.example` 为 `.env`，填写应用数据库密码和 MySQL root 密码，然后从项目根目录执行：

```powershell
Copy-Item -LiteralPath .env.example -Destination .env
# 用文本编辑器填写 .env 两个密码后继续
docker compose up --build -d
docker compose ps
docker compose logs --tail 100 app
```

Compose 使用 MySQL 8.4 镜像，通过健康检查后再启动应用，数据库保存到命名卷 mysql_data，应用端口仅绑定 `127.0.0.1:8080`。数据库没有暴露到宿主公网端口。Compose 中 JDBC 的非 TLS 参数用于本机隔离的演示网络；正式远程数据库应根据实际环境启用 TLS 和可信证书。

```powershell
# 停止，保留命名卷数据
docker compose down
```

不要为了“重新启动”使用删除卷选项；删除数据卷会移除数据库数据。初次构建需要联网拉取基础镜像和依赖，断网环境应使用已打包的 JAR + H2 方式。

## 5. 配置与维护

| 配置 | 默认值 | 用途 |
|---|---|---|
| PORT | 8080 | HTTP 端口 |
| SERVER_ADDRESS | 127.0.0.1 | 本机监听；容器内由 Compose 设 0.0.0.0 |
| SEED_DEMO | true | 空库演示数据初始化 |
| APP_TOKEN_HOURS | 12 | 会话有效小时 |
| APP_ORDER_TIMEOUT_MINUTES | 30 | 未支付期限 |
| SPRING_JPA_HIBERNATE_DDL_AUTO | update | 演示自动建表；明确结构后可 validate |
| DB_HOST / DB_PORT | 127.0.0.1 / 3306 | MySQL 服务位置 |
| DB_NAME / DB_USERNAME | yunji / yunji | MySQL 库与用户 |
| DB_PASSWORD | 必填（MySQL） | 不提交实际密码到版本库 |

关闭演示初始化前，需要确保已有受控管理员账号。`SEED_DEMO=false` 配合全新空库不会凭空创建管理员。共享部署应修改演示账号口令、妥善保存数据库备份并根据实际环境配置 HTTPS、限流和日志访问。当前项目没有实现这些设施的自动运维。

## 6. 常见故障

| 现象 | 排查方向 |
|---|---|
| 端口已占用 | 停止旧服务或 `-Port 8081`；不要同时用同一 H2 文件启动两个实例 |
| 找不到 JAR | 先构建或确认 release 目录完整 |
| Java 太旧 | 设置 JAVA_HOME 到 Java 17+；查看脚本实际选择的 Java 路径 |
| MySQL Access denied | 核对用户名、密码、账号 host、数据库授权和环境变量生效终端 |
| Communications link failure | 核对数据库是否启动、端口和服务地址 |
| Public Key Retrieval 错误 | 根据目标 MySQL 认证与 TLS 配置处理；不要把本地演示 JDBC 参数直接搬到公网 |
| 修改源码后无变化 | 重建 JAR、停止旧进程、启动新包 |
| 订单不可支付/发货/评价 | 检查当前状态、归属和超时限制 |
| 时间偏移 | 核对操作系统、JVM 时区和数据库连接时区；LocalDateTime 不携带偏移 |
| 管理员关闭种子后无法登录 | 检查是否为空库；先完成受控管理员初始化 |
