-- 云集商城 MySQL 8.x 结构参考，与 Domain.java 的实体字段对应。
-- 不含 DROP，不写入演示业务数据；默认由应用 DemoData 在空库初始化。
-- 无物理外键；所有关联均由业务服务校验。Java 默认值不转换为 SQL DEFAULT。
-- 约束名称为可读名称，语义与实体一致；ORM 自动生成的名称可能不同。
-- 建议先在独立空库执行并使用 ddl-auto=validate 核验，不对已有库盲目套用。
CREATE DATABASE IF NOT EXISTS `yunji` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
USE `yunji`;

-- 用户与角色
CREATE TABLE IF NOT EXISTS `accounts` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `username` VARCHAR(40) NOT NULL,
  `password_hash` VARCHAR(255) NOT NULL,
  `nickname` VARCHAR(60) NOT NULL,
  `role` VARCHAR(20) NOT NULL,
  `enabled` BIT(1) NOT NULL,
  `created_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_accounts_username` UNIQUE (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 可撤销会话，只存 token 摘要
CREATE TABLE IF NOT EXISTS `login_sessions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `token_hash` VARCHAR(64) NOT NULL,
  `user_id` BIGINT NOT NULL,
  `expires_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_sessions_token_hash` UNIQUE (`token_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 商品分类
CREATE TABLE IF NOT EXISTS `categories` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(40) NOT NULL,
  `icon` VARCHAR(255) NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_categories_name` UNIQUE (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 商品目录与库存
CREATE TABLE IF NOT EXISTS `products` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(120) NOT NULL,
  `subtitle` VARCHAR(240) NULL,
  `description` VARCHAR(8000) NULL,
  `price` DECIMAL(12,2) NOT NULL,
  `original_price` DECIMAL(12,2) NOT NULL,
  `stock` INT NOT NULL,
  `sales` INT NOT NULL,
  `image` VARCHAR(400) NULL,
  `category_id` BIGINT NULL,
  `merchant_id` BIGINT NULL,
  `status` VARCHAR(20) NULL,
  `review_reason` VARCHAR(500) NULL,
  `created_at` DATETIME(6) NULL,
  `version` BIGINT NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_product_status` (`status`),
  KEY `idx_product_merchant` (`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 购物车条目
CREATE TABLE IF NOT EXISTS `cart_lines` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `product_id` BIGINT NULL,
  `quantity` INT NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_cart_user_product` UNIQUE (`user_id`, `product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 用户收藏
CREATE TABLE IF NOT EXISTS `favorites` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `product_id` BIGINT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_favorite_user_product` UNIQUE (`user_id`, `product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 个人收货地址
CREATE TABLE IF NOT EXISTS `addresses` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `recipient` VARCHAR(40) NULL,
  `phone` VARCHAR(25) NULL,
  `province` VARCHAR(40) NULL,
  `city` VARCHAR(40) NULL,
  `district` VARCHAR(40) NULL,
  `detail` VARCHAR(200) NULL,
  `is_default` BIT(1) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 优惠券定义
CREATE TABLE IF NOT EXISTS `coupons` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(80) NULL,
  `code` VARCHAR(40) NULL,
  `discount` DECIMAL(12,2) NULL,
  `min_amount` DECIMAL(12,2) NULL,
  `expires_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_coupons_code` UNIQUE (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 领券与订单占用
CREATE TABLE IF NOT EXISTS `coupon_claims` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `coupon_id` BIGINT NULL,
  `used_order_id` BIGINT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_claim_user_coupon` UNIQUE (`user_id`, `coupon_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 订单主记录与快照
CREATE TABLE IF NOT EXISTS `purchase_orders` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_no` VARCHAR(40) NOT NULL,
  `buyer_id` BIGINT NULL,
  `merchant_id` BIGINT NULL,
  `coupon_id` BIGINT NULL,
  `request_key` VARCHAR(80) NOT NULL,
  `request_fingerprint` VARCHAR(64) NULL,
  `status` VARCHAR(30) NOT NULL,
  `status_before_refund` VARCHAR(30) NULL,
  `total_amount` DECIMAL(12,2) NULL,
  `discount_amount` DECIMAL(12,2) NULL,
  `pay_amount` DECIMAL(12,2) NULL,
  `recipient` VARCHAR(40) NULL,
  `phone` VARCHAR(25) NULL,
  `address` VARCHAR(500) NULL,
  `remark` VARCHAR(500) NULL,
  `tracking_no` VARCHAR(100) NULL,
  `carrier` VARCHAR(80) NULL,
  `refund_reason` VARCHAR(500) NULL,
  `created_at` DATETIME(6) NULL,
  `paid_at` DATETIME(6) NULL,
  `shipped_at` DATETIME(6) NULL,
  `completed_at` DATETIME(6) NULL,
  `version` BIGINT NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_orders_order_no` UNIQUE (`order_no`),
  CONSTRAINT `uk_orders_buyer_request` UNIQUE (`buyer_id`, `request_key`),
  KEY `idx_order_merchant` (`merchant_id`),
  KEY `idx_order_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 订单商品明细快照
CREATE TABLE IF NOT EXISTS `order_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT NULL,
  `product_id` BIGINT NULL,
  `name` VARCHAR(120) NULL,
  `image` VARCHAR(400) NULL,
  `price` DECIMAL(12,2) NULL,
  `quantity` INT NOT NULL,
  `reviewed` BIT(1) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 已完成购买评价
CREATE TABLE IF NOT EXISTS `reviews` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `product_id` BIGINT NULL,
  `order_item_id` BIGINT NULL,
  `rating` INT NOT NULL,
  `content` VARCHAR(2000) NULL,
  `created_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_reviews_order_item` UNIQUE (`order_item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 平台公告
CREATE TABLE IF NOT EXISTS `announcements` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `title` VARCHAR(120) NULL,
  `content` VARCHAR(3000) NULL,
  `created_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 操作审计
CREATE TABLE IF NOT EXISTS `audit_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NULL,
  `username` VARCHAR(255) NULL,
  `action` VARCHAR(100) NULL,
  `detail` VARCHAR(1000) NULL,
  `created_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 与订单状态转换同事务提交的进展记录；不模拟真实快递轨迹
CREATE TABLE IF NOT EXISTS `order_events` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT NOT NULL,
  `actor_id` BIGINT NULL,
  `actor_name` VARCHAR(60) NOT NULL,
  `type` VARCHAR(40) NOT NULL,
  `title` VARCHAR(120) NOT NULL,
  `content` VARCHAR(1000) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_event_order` (`order_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 用户站内消息，所有读取和标记动作按 owner_id 隔离
CREATE TABLE IF NOT EXISTS `notifications` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `owner_id` BIGINT NOT NULL,
  `type` VARCHAR(30) NOT NULL,
  `title` VARCHAR(120) NOT NULL,
  `content` VARCHAR(1000) NOT NULL,
  `order_id` BIGINT NULL,
  `ticket_id` BIGINT NULL,
  `is_read` BIT(1) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_notification_owner_read` (`owner_id`, `is_read`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 工单关联订单及买卖双方，version 和事务行锁控制并发状态变化
CREATE TABLE IF NOT EXISTS `support_tickets` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT NOT NULL,
  `buyer_id` BIGINT NOT NULL,
  `merchant_id` BIGINT NOT NULL,
  `subject` VARCHAR(120) NOT NULL,
  `category` VARCHAR(20) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  `updated_at` DATETIME(6) NOT NULL,
  `version` BIGINT NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ticket_buyer` (`buyer_id`, `updated_at`),
  KEY `idx_ticket_merchant` (`merchant_id`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 工单沟通记录保留发送时的姓名与角色快照
CREATE TABLE IF NOT EXISTS `support_messages` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `ticket_id` BIGINT NOT NULL,
  `sender_id` BIGINT NOT NULL,
  `sender_name` VARCHAR(60) NOT NULL,
  `sender_role` VARCHAR(20) NOT NULL,
  `content` VARCHAR(2000) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_message_ticket` (`ticket_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

