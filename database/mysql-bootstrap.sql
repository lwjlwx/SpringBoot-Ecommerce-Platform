-- 在 MySQL 管理客户端内执行，先把示例密码改为自己的值。
-- 本脚本只创建库与本机应用账号，不删除现有对象；用于本机 MySQL。
-- Docker Compose 已负责创建数据库和账号，无需执行此脚本。
CREATE DATABASE IF NOT EXISTS `yunji` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER IF NOT EXISTS 'yunji'@'localhost' IDENTIFIED BY 'REPLACE_WITH_YOUR_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON `yunji`.* TO 'yunji'@'localhost';
-- 若账号原已存在，CREATE USER IF NOT EXISTS 不会重设密码；确认后自行 ALTER USER。
-- 首次由 Hibernate 建表需 CREATE/ALTER/INDEX，长期运行可改 validate 并移除 DDL 权限。
