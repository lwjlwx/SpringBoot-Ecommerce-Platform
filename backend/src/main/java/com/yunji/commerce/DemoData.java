package com.yunji.commerce;

import static com.yunji.commerce.Domain.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 仅在空库初始化演示数据；重启不会覆盖用户数据。所有演示订单均为本地虚拟交易。 */
@Component
public class DemoData implements ApplicationRunner {
  @PersistenceContext EntityManager em;
  final PasswordEncoder passwords;

  @Value("${app.seed-demo:true}")
  boolean enabled;

  public DemoData(PasswordEncoder passwords) {
    this.passwords = passwords;
  }

  Account user(String name, String nickname, String role, String password) {
    Account a = new Account();
    a.username = name;
    a.nickname = nickname;
    a.role = role;
    a.passwordHash = passwords.encode(password);
    em.persist(a);
    return a;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (!enabled
        || em.createQuery("select count(a) from Account a", Long.class).getSingleResult() > 0)
      return;
    Account buyer = user("buyer", "林同学", "BUYER", "buyer123"),
        merchant = user("merchant", "云集数码旗舰店", "MERCHANT", "merchant123"),
        merchant2 = user("merchant2", "原野生活馆", "MERCHANT", "merchant123"),
        admin = user("admin", "平台管理员", "ADMIN", "admin123");
    Account other = user("buyer2", "陈同学", "BUYER", "buyer123");
    String[][] categoryData = {
      {"数码科技", "headphones"},
      {"家居生活", "lamp"},
      {"时尚出行", "bag"},
      {"运动健康", "activity"},
      {"图书文创", "book"},
      {"绿植好物", "leaf"}
    };
    List<Category> categories = new ArrayList<>();
    for (String[] d : categoryData) {
      Category c = new Category();
      c.name = d[0];
      c.icon = d[1];
      em.persist(c);
      categories.add(c);
    }
    Object[][] productData = {
      {"AirWave 主动降噪耳机", "让世界安静，让热爱清晰", 399, 599, "headset", 0, 0},
      {"K87 无线机械键盘", "每一次敲击，都是灵感的回响", 289, 399, "keyboard", 0, 0},
      {"SoundPod 桌面蓝牙音箱", "小体积，也有好声音", 199, 269, "speaker", 0, 0},
      {"SnapGo 复古数码相机", "记录生活中的每一束光", 1299, 1599, "camera", 0, 0},
      {"Move 智能运动手表", "把健康，戴在手上", 459, 599, "watch", 3, 0},
      {"Luma 护眼阅读台灯", "属于你的温暖阅读角", 159, 219, "lamp", 1, 1},
      {"Cloud 人体工学办公椅", "久坐，也能轻松自在", 699, 899, "chair", 1, 1},
      {"Wander 轻量城市背包", "装下今天，出发明天", 229, 329, "bag", 2, 1},
      {"Pure 真空保温杯", "把温度，留给每一天", 89, 129, "bottle", 1, 1},
      {"设计的日常 · 精装文集", "在平凡日常中发现美", 68, 88, "book", 4, 1},
      {"森系桌面绿植套装", "一平米，也能拥有森林", 59, 89, "plant", 5, 1},
      {"Stride 轻弹运动跑鞋", "每一步，都轻盈有力", 329, 459, "shoes", 3, 1},
      {"Studio 监听头戴耳机", "聆听音乐的细节", 599, 799, "headset", 0, 0},
      {"KeyLite 超薄办公键盘", "轻盈桌面，高效一天", 159, 229, "keyboard", 0, 0},
      {"Pocket 便携户外音箱", "音乐随行，自在出发", 249, 349, "speaker", 0, 0},
      {"Moment 即拍相机", "让美好即刻成像", 799, 999, "camera", 0, 0},
      {"Pulse 健康智能腕表", "认真关注身体的信号", 299, 399, "watch", 3, 0},
      {"Halo 氛围床头灯", "睡前的一点柔光", 119, 169, "lamp", 1, 1},
      {"Wood 北欧休闲椅", "给生活留一处休息的角落", 499, 699, "chair", 1, 1},
      {"Weekender 旅行手提包", "下一站，去看世界", 189, 269, "bag", 2, 1},
      {"Trail 户外运动水壶", "轻装上路，及时补水", 69, 99, "bottle", 3, 1},
      {"编程与系统设计笔记", "从代码，到完整系统", 99, 129, "book", 4, 0},
      {"晨光 多肉组合盆栽", "让桌面长出一点绿意", 39, 59, "plant", 5, 1},
      {"Daily 简约休闲板鞋", "舒适，是每天的基本款", 239, 329, "shoes", 2, 1},
      {"AirWave Pro 新品耳机", "新品待审核，敬请期待", 699, 899, "headset", 0, 0},
      {"原野编织休闲包", "经典设计，等待再次上架", 149, 199, "bag", 2, 1}
    };
    List<Product> products = new ArrayList<>();
    int n = 0;
    for (Object[] d : productData) {
      Product p = new Product();
      p.name = (String) d[0];
      p.subtitle = (String) d[1];
      p.price = new BigDecimal(d[2].toString());
      p.originalPrice = new BigDecimal(d[3].toString());
      p.image = "/images/photos/" + d[4] + ".jpg";
      p.categoryId = categories.get((int) d[5]).id;
      p.merchantId = ((int) d[6] == 0 ? merchant : merchant2).id;
      p.stock = n % 7 == 0 ? 8 : 35 + n * 3;
      p.sales = 0;
      p.status = n == 24 ? "PENDING" : n == 25 ? "OFFLINE" : "ON_SALE";
      p.description =
          p.name
              + "，为认真生活的你而设计。\n\n"
              + "产品亮点\n"
              + "· 精选材质，兼顾日常使用与简约美感\n"
              + "· 细节打磨，带来舒适使用体验\n"
              + "· 原厂品质检测，包装完整\n\n"
              + "购买须知\n"
              + "本平台为毕业设计演示系统，所有商品、订单与物流信息均为模拟数据。页面展示的支付为本地模拟支付，不产生真实扣款。\n\n"
              + "售后说明\n"
              + "支持收货后 7 天内发起售后申请；订单由对应商家审核处理。";
      p.createdAt = LocalDateTime.now().minusDays(30 - n);
      em.persist(p);
      products.add(p);
      n++;
    }
    Address address = new Address();
    address.userId = buyer.id;
    address.recipient = "林同学";
    address.phone = "13800000001";
    address.province = "浙江省";
    address.city = "杭州市";
    address.district = "西湖区";
    address.detail = "学府路 88 号 学生公寓 3 栋";
    address.isDefault = true;
    em.persist(address);
    Address address2 = new Address();
    address2.userId = other.id;
    address2.recipient = "陈同学";
    address2.phone = "13800000002";
    address2.province = "浙江省";
    address2.city = "杭州市";
    address2.district = "余杭区";
    address2.detail = "科技路 20 号";
    address2.isDefault = true;
    em.persist(address2);
    String[] couponNames = {"新人见面礼", "品质生活券", "数码焕新券"};
    int[] discounts = {20, 50, 100}, thresholds = {99, 299, 999};
    for (int i = 0; i < 3; i++) {
      Coupon c = new Coupon();
      c.name = couponNames[i];
      c.code = "YUNJI" + discounts[i];
      c.discount = BigDecimal.valueOf(discounts[i]);
      c.minAmount = BigDecimal.valueOf(thresholds[i]);
      c.expiresAt = LocalDateTime.now().plusDays(90);
      em.persist(c);
      if (i == 0) {
        CouponClaim claim = new CouponClaim();
        claim.userId = buyer.id;
        claim.couponId = c.id;
        em.persist(claim);
      }
    }
    String[] states = {
      "UNPAID",
      "PAID",
      "SHIPPED",
      "COMPLETED",
      "CANCELLED",
      "REFUND_REQUESTED",
      "REFUNDED",
      "COMPLETED",
      "PAID",
      "COMPLETED",
      "SHIPPED",
      "COMPLETED"
    };
    for (int i = 0; i < states.length; i++) {
      Product p = products.get(i);
      PurchaseOrder o = new PurchaseOrder();
      o.orderNo = "YJDEMO2026" + String.format("%04d", i + 1);
      o.buyerId = buyer.id;
      o.merchantId = p.merchantId;
      o.requestKey = "seed-order-" + i;
      o.requestFingerprint = "seed";
      o.status = states[i];
      o.totalAmount = p.price;
      o.payAmount = p.price;
      o.recipient = address.recipient;
      o.phone = address.phone;
      o.address = "浙江省 杭州市 西湖区 " + address.detail;
      o.remark = "毕业设计演示订单";
      o.createdAt =
          states[i].equals("UNPAID")
              ? LocalDateTime.now()
              : LocalDateTime.now().minusDays(1 + i % 6);
      if (!List.of("UNPAID", "CANCELLED").contains(o.status)) o.paidAt = o.createdAt.plusMinutes(2);
      if (List.of("SHIPPED", "COMPLETED").contains(o.status)) {
        o.shippedAt = o.createdAt.plusHours(2);
        o.carrier = "顺丰速运（模拟）";
        o.trackingNo = "SFDEMO2026" + String.format("%06d", i);
      }
      if (o.status.equals("COMPLETED")) o.completedAt = o.createdAt.plusHours(12);
      if (o.status.equals("REFUND_REQUESTED")) {
        o.statusBeforeRefund = "PAID";
        o.refundReason = "演示售后：商品选错规格";
      }
      if (o.status.equals("REFUNDED")) o.refundReason = "演示售后：重复购买";
      em.persist(o);
      OrderItem item = new OrderItem();
      item.orderId = o.id;
      item.productId = p.id;
      item.name = p.name;
      item.image = p.image;
      item.price = p.price;
      item.quantity = 1;
      em.persist(item);
      if (!List.of("CANCELLED", "REFUNDED").contains(o.status)) p.stock--;
      if (!List.of("UNPAID", "CANCELLED", "REFUNDED").contains(o.status)) p.sales++;
      if (o.status.equals("COMPLETED") && i % 2 == 1) {
        item.reviewed = true;
        Review r = new Review();
        r.orderItemId = item.id;
        r.userId = buyer.id;
        r.productId = p.id;
        r.rating = 5;
        r.content = "外观简洁，体验符合预期。这是一条演示购买评价。";
        r.createdAt = o.completedAt.plusHours(1);
        em.persist(r);
      }
    }
    for (int idx : new int[] {0, 5, 8}) {
      CartLine c = new CartLine();
      c.userId = buyer.id;
      c.productId = products.get(idx).id;
      c.quantity = 1;
      em.persist(c);
    }
    for (int idx : new int[] {0, 3, 5}) {
      Favorite f = new Favorite();
      f.userId = buyer.id;
      f.productId = products.get(idx).id;
      em.persist(f);
    }
    Announcement announcement = new Announcement();
    announcement.title = "云集商城 · 让好物走进日常";
    announcement.content = "欢迎体验云集电商交易平台。新人可前往领券中心领取满 99 减 20 优惠券。当前为毕业设计演示环境，支付和物流均为本地模拟。";
    em.persist(announcement);
    Announcement notice = new Announcement();
    notice.title = "购物与售后服务说明";
    notice.content = "订单提交后 30 分钟内完成模拟支付；超时订单自动取消并恢复库存。不同商家商品请分别结算；签收后 7 天内支持发起售后申请。";
    em.persist(notice);
    AuditLog log = new AuditLog();
    log.userId = admin.id;
    log.username = admin.username;
    log.action = "DEMO_INITIALIZED";
    log.detail = "初始化 5 个账号、6 个分类、26 个商品及 12 个全状态演示订单";
    em.persist(log);
  }
}
