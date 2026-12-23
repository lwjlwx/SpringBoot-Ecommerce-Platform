# MySQL 本机独立实例使用说明

这个入口使用真实 MySQL 服务器。程序会复用电脑已安装的 MySQL 8.0/8.4 程序文件，为本项目创建独立数据目录和端口，不安装、启动、修改或停止原来的 MySQL Windows 服务。

## 1. 一键启动与关闭

1. 如果商城已经通过 `START.bat` 或“一键启动商城.bat”以 H2 模式运行，先用 `STOP.bat` 或“关闭商城.bat”关闭它。
2. 双击项目根目录 `START-MYSQL.bat`。首次启动自动初始化数据库，创建随机密码和应用账号，再启动商城并打开浏览器。
3. 浏览器访问 `http://127.0.0.1:8080`，账号继续使用 README 中的演示账号。
4. 使用 `STOP-MYSQL.bat` 关闭这个项目的商城及独立 MySQL 实例。MySQL 通过 `mysqladmin shutdown` 平稳关闭，数据会保留。

H2 与 MySQL 的数据相互独立。首次启动 MySQL 会创建全新的演示数据，不会自动迁移之前 H2 中产生的订单；切换回 H2 入口后仍可查看原来的 H2 数据。两个模式共享商城端口和应用 PID 文件，因此先关闭当前模式再切换。

## 2. 文件和连接信息

| 项目 | 默认值 |
| --- | --- |
| MySQL 地址 | `127.0.0.1:3307` |
| 数据库 | `yunji` |
| 字符集与排序规则 | `utf8mb4` / `utf8mb4_bin`，与 MySQL 建表脚本一致 |
| 应用账号 | `yunji_app`，仅允许本机连接 |
| 数据目录 | 项目目录下 `.mysql-local/data` |
| MySQL 配置 | `.mysql-local/my.ini` |
| 凭据 | `.mysql-local/local.json`，本机首次运行自动生成 |
| 应用客户端配置 | `.mysql-local/app-client.ini` |
| 管理客户端配置 | `.mysql-local/root-client.ini` |
| MySQL 错误日志 | `.mysql-local/mysql-error.log`、`server-error.log` |
| 商城日志 | `logs/server.log`、`logs/server-error.log` |

`.mysql-local` 仅授权当前 Windows 用户与 SYSTEM 访问，包含密码和业务数据，不应提交 Git、放入分发压缩包或公开分享。启动脚本在 SQL 初始化阶段设置随机密码，初始化 SQL 成功后删除；命令行不会传递密码。应用账号只有 `yunji.*` 上的数据读写和 Hibernate 建表、索引及结构更新权限，没有其他数据库管理权限。`root` 只用于实例初始化、管理验证和关闭，商城使用独立应用账号。

所有数据库连接要求 TLS：服务器启用 `require_secure_transport=ON`，MySQL 客户端使用 `ssl-mode=REQUIRED`，JDBC 使用 `sslMode=REQUIRED`。这是本机回环地址演示环境的加密连接；`REQUIRED` 不执行远程服务器身份验证，如部署至远程主机应另外配置受信任证书与 `VERIFY_IDENTITY`。

Windows 版 MySQL 使用系统 ANSI 代码页处理原生路径，因此 `my.ini` 按 Windows `GetACP()` 返回的系统编码写入，PowerShell 5 和 7 的行为一致；JSON 凭据与进程记录仍使用 UTF-8。当前电脑的代码页为 936，桌面中文项目路径已经通过该编码的数据目录初始化验证。若目录名包含当前代码页不能表示的字符，脚本会明确报错，需关闭程序后将项目复制到纯英文路径再运行，不会通过字符替换写出错误路径。此项仅说明路径初始化验证，完整启动与业务结果仍以验证记录为准。

本机启动使用 MySQL 的 `--no-monitor` 选项，避免 Windows 监控子进程重新传递中文路径时发生截断；重启由项目脚本完成。请使用关闭和启动脚本重启实例，不使用 SQL `RESTART`。MySQL 客户端则在 `.mysql-local` 目录内使用 ASCII 相对配置文件名，避免命令行中文路径兼容问题。

## 3. 手动查看数据库

用 PowerShell 在项目根目录执行下面命令。`--defaults-extra-file` 必须是第一个客户端参数，密码从本机配置文件读取，不需要写在命令中：

```powershell
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
Push-Location -LiteralPath '.mysql-local'
try {
    & $mysql '--defaults-extra-file=app-client.ini' yunji
} finally {
    Pop-Location
}
```

进入 MySQL 后可以执行：

```sql
SHOW TABLES;
SHOW SESSION STATUS LIKE 'Ssl_cipher';
SHOW GRANTS;
```

若使用 Navicat、DBeaver 等工具，填写上述地址、端口、数据库及应用账号，在自己的 `.mysql-local/local.json` 中查看 `AppPassword`；启用 SSL。不要将本机密码复制到论文、截图或群聊中。

## 4. 自定义端口和 MySQL 安装位置

首次运行前可以指定参数：

```powershell
.\start-mysql.ps1 -DbPort 3307 -Port 8081 -NoBrowser `
  -MysqlBin 'C:\Program Files\MySQL\MySQL Server 8.0\bin'
.\stop-mysql.ps1
```

也可设置 `MYSQL_BIN` 环境变量为包含 `mysqld.exe`、`mysql.exe` 和 `mysqladmin.exe` 的目录。脚本会优先使用已保存的安装路径，避免误用不同版本程序打开已有数据目录。创建后若使用了非默认数据库端口，以后启动仍需传入相同的 `-DbPort`。原服务器监听的 `3306` 不受影响。

## 5. 常见问题

- **提示已有 H2 应用运行**：先用 `STOP.bat` 关闭当前项目，再用 `START-MYSQL.bat`。MySQL 入口不会自动停止其他模式或其他项目的进程。
- **3307 被占用**：脚本不会停止端口拥有者。首次初始化前可选择空闲端口；已有数据库的端口与凭据应保持一致。
- **未找到 MySQL**：安装 MySQL Server 8.0/8.4，或通过 `-MysqlBin` 指定安装目录。脚本只复用程序文件，不要求原 MySQL Windows 服务运行。
- **数据库初始化或应用启动失败**：保留 `.mysql-local`，查看对应日志。脚本不会删除非空数据库目录，也不会用初始化覆盖现有数据。若商城启动失败而数据库已经启动，可运行 `STOP-MYSQL.bat` 关闭这个实例后排查。
- **关闭脚本拒绝操作**：通常是进程身份无法核实、PID 被其他程序复用或应用不由当前 MySQL 入口启动。请回到原入口关闭程序，不要直接结束任意 `mysqld.exe`。
- **移动项目目录或复制给别人**：先关闭商城与 MySQL。分发项目源码和运行包时排除 `.mysql-local`，对方首次启动会建立自己的数据库。备份本机业务数据时应另行做 MySQL 逻辑备份，并妥善保存凭据；不要只复制运行中的 InnoDB 数据文件。

本机联调的具体结果以 `docs/test-evidence` 下的验证记录为准，本文仅说明启动方式，不将脚本存在等同于已通过运行验证。
