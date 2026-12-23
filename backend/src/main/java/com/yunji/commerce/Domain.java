package com.yunji.commerce;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 领域对象只在服务内部使用，API 使用白名单 DTO，不直接序列化数据库实体。 */
public final class Domain {
  private Domain() {}

  @MappedSuperclass
  public abstract static class Row {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
  }

  @Entity(name = "Account")
  @Table(name = "accounts")
  public static class Account extends Row {
    @Column(unique = true, nullable = false, length = 40)
    public String username;

    @Column(nullable = false)
    public String passwordHash;

    @Column(nullable = false, length = 60)
    public String nickname;

    @Column(nullable = false, length = 20)
    public String role;

    public boolean enabled = true;
    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "LoginSession")
  @Table(name = "login_sessions")
  public static class LoginSession extends Row {
    @Column(unique = true, nullable = false, length = 64)
    public String tokenHash;

    @Column(nullable = false)
    public Long userId;

    public LocalDateTime expiresAt;
  }

  @Entity(name = "Category")
  @Table(name = "categories")
  public static class Category extends Row {
    @Column(unique = true, nullable = false, length = 40)
    public String name;

    public String icon;
  }

  @Entity(name = "Product")
  @Table(
      name = "products",
      indexes = {
        @Index(name = "idx_product_status", columnList = "status"),
        @Index(name = "idx_product_merchant", columnList = "merchantId")
      })
  public static class Product extends Row {
    @Column(nullable = false, length = 120)
    public String name;

    @Column(length = 240)
    public String subtitle;

    @Column(length = 8000)
    public String description;

    @Column(precision = 12, scale = 2, nullable = false)
    public BigDecimal price;

    @Column(precision = 12, scale = 2, nullable = false)
    public BigDecimal originalPrice;

    public int stock;
    public int sales;

    @Column(length = 400)
    public String image;

    public Long categoryId;
    public Long merchantId;

    @Column(length = 20)
    public String status = "PENDING";

    @Column(length = 500)
    public String reviewReason;

    public LocalDateTime createdAt = LocalDateTime.now();
    @Version public long version;
  }

  @Entity(name = "CartLine")
  @Table(
      name = "cart_lines",
      uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "productId"}))
  public static class CartLine extends Row {
    public Long userId;
    public Long productId;
    public int quantity;
  }

  @Entity(name = "Favorite")
  @Table(
      name = "favorites",
      uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "productId"}))
  public static class Favorite extends Row {
    public Long userId;
    public Long productId;
  }

  @Entity(name = "Address")
  @Table(name = "addresses")
  public static class Address extends Row {
    public Long userId;

    @Column(length = 40)
    public String recipient;

    @Column(length = 25)
    public String phone;

    @Column(length = 40)
    public String province;

    @Column(length = 40)
    public String city;

    @Column(length = 40)
    public String district;

    @Column(length = 200)
    public String detail;

    public boolean isDefault;
  }

  @Entity(name = "Coupon")
  @Table(name = "coupons")
  public static class Coupon extends Row {
    @Column(length = 80)
    public String name;

    @Column(unique = true, length = 40)
    public String code;

    @Column(precision = 12, scale = 2)
    public BigDecimal discount;

    @Column(precision = 12, scale = 2)
    public BigDecimal minAmount;

    public LocalDateTime expiresAt;
  }

  @Entity(name = "CouponClaim")
  @Table(
      name = "coupon_claims",
      uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "couponId"}))
  public static class CouponClaim extends Row {
    public Long userId;
    public Long couponId;
    public Long usedOrderId;
  }

  @Entity(name = "PurchaseOrder")
  @Table(
      name = "purchase_orders",
      uniqueConstraints = @UniqueConstraint(columnNames = {"buyerId", "requestKey"}),
      indexes = {
        @Index(name = "idx_order_merchant", columnList = "merchantId"),
        @Index(name = "idx_order_status", columnList = "status")
      })
  public static class PurchaseOrder extends Row {
    @Column(unique = true, nullable = false, length = 40)
    public String orderNo;

    public Long buyerId;
    public Long merchantId;
    public Long couponId;

    @Column(nullable = false, length = 80)
    public String requestKey;

    @Column(length = 64)
    public String requestFingerprint;

    @Column(nullable = false, length = 30)
    public String status = "UNPAID";

    @Column(length = 30)
    public String statusBeforeRefund;

    @Column(precision = 12, scale = 2)
    public BigDecimal totalAmount;

    @Column(precision = 12, scale = 2)
    public BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(precision = 12, scale = 2)
    public BigDecimal payAmount;

    @Column(length = 40)
    public String recipient;

    @Column(length = 25)
    public String phone;

    @Column(length = 500)
    public String address;

    @Column(length = 500)
    public String remark;

    @Column(length = 100)
    public String trackingNo;

    @Column(length = 80)
    public String carrier;

    @Column(length = 500)
    public String refundReason;

    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime paidAt;
    public LocalDateTime shippedAt;
    public LocalDateTime completedAt;
    @Version public long version;
  }

  @Entity(name = "OrderItem")
  @Table(name = "order_items")
  public static class OrderItem extends Row {
    public Long orderId;
    public Long productId;

    @Column(length = 120)
    public String name;

    @Column(length = 400)
    public String image;

    @Column(precision = 12, scale = 2)
    public BigDecimal price;

    public int quantity;
    public boolean reviewed;
  }

  @Entity(name = "Review")
  @Table(name = "reviews", uniqueConstraints = @UniqueConstraint(columnNames = "orderItemId"))
  public static class Review extends Row {
    public Long userId;
    public Long productId;
    public Long orderItemId;
    public int rating;

    @Column(length = 2000)
    public String content;

    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "Announcement")
  @Table(name = "announcements")
  public static class Announcement extends Row {
    @Column(length = 120)
    public String title;

    @Column(length = 3000)
    public String content;

    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "AuditLog")
  @Table(name = "audit_logs")
  public static class AuditLog extends Row {
    public Long userId;
    public String username;

    @Column(length = 100)
    public String action;

    @Column(length = 1000)
    public String detail;

    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "OrderEvent")
  @Table(
      name = "order_events",
      indexes = @Index(name = "idx_event_order", columnList = "orderId,id"))
  public static class OrderEvent extends Row {
    @Column(nullable = false)
    public Long orderId;

    public Long actorId;

    @Column(nullable = false, length = 60)
    public String actorName;

    @Column(nullable = false, length = 40)
    public String type;

    @Column(nullable = false, length = 120)
    public String title;

    @Column(nullable = false, length = 1000)
    public String content;

    @Column(nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "Notification")
  @Table(
      name = "notifications",
      indexes = @Index(name = "idx_notification_owner_read", columnList = "ownerId,isRead,id"))
  public static class Notification extends Row {
    @Column(nullable = false)
    public Long ownerId;

    @Column(nullable = false, length = 30)
    public String type;

    @Column(nullable = false, length = 120)
    public String title;

    @Column(nullable = false, length = 1000)
    public String content;

    public Long orderId;
    public Long ticketId;
    public boolean isRead;

    @Column(nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();
  }

  @Entity(name = "SupportTicket")
  @Table(
      name = "support_tickets",
      indexes = {
        @Index(name = "idx_ticket_buyer", columnList = "buyerId,updatedAt"),
        @Index(name = "idx_ticket_merchant", columnList = "merchantId,updatedAt")
      })
  public static class SupportTicket extends Row {
    @Column(nullable = false)
    public Long orderId;

    @Column(nullable = false)
    public Long buyerId;

    @Column(nullable = false)
    public Long merchantId;

    @Column(nullable = false, length = 120)
    public String subject;

    @Column(nullable = false, length = 20)
    public String category;

    @Column(nullable = false, length = 20)
    public String status = "OPEN";

    @Column(nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();

    @Column(nullable = false)
    public LocalDateTime updatedAt = createdAt;

    @Version public long version;
  }

  @Entity(name = "SupportMessage")
  @Table(
      name = "support_messages",
      indexes = @Index(name = "idx_message_ticket", columnList = "ticketId,id"))
  public static class SupportMessage extends Row {
    @Column(nullable = false)
    public Long ticketId;

    @Column(nullable = false)
    public Long senderId;

    @Column(nullable = false, length = 60)
    public String senderName;

    @Column(nullable = false, length = 20)
    public String senderRole;

    @Column(nullable = false, length = 2000)
    public String content;

    @Column(nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();
  }
}
