package com.yunji.commerce;

import static com.yunji.commerce.ApiException.require;
import static com.yunji.commerce.Domain.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CommerceService {
  @PersistenceContext EntityManager em;
  final PasswordEncoder passwords;

  @Value("${app.token-hours:12}")
  int tokenHours;

  @Value("${app.order-timeout-minutes:30}")
  int timeoutMinutes;

  static final Set<String> ORDER_STATUSES =
      Set.of("UNPAID", "PAID", "SHIPPED", "COMPLETED", "CANCELLED", "REFUND_REQUESTED", "REFUNDED");
  static final Set<String> PHOTO_NAMES =
      Set.of(
          "headset",
          "keyboard",
          "speaker",
          "camera",
          "watch",
          "lamp",
          "chair",
          "bag",
          "bottle",
          "book",
          "plant",
          "shoes");

  // 只替换平台原有的 12 张插图，不改写历史订单快照或用户自定义路径。
  static String displayImage(String path) {
    if (path != null && path.startsWith("/images/") && path.endsWith(".svg")) {
      String name = path.substring(8, path.length() - 4);
      if (PHOTO_NAMES.contains(name)) return "/images/photos/" + name + ".jpg";
    }
    return path;
  }

  public CommerceService(PasswordEncoder passwords) {
    this.passwords = passwords;
  }

  static Map<String, Object> map(Object... parts) {
    Map<String, Object> result = new LinkedHashMap<>();
    for (int i = 0; i < parts.length; i += 2) result.put((String) parts[i], parts[i + 1]);
    return result;
  }

  static String str(Map<String, Object> body, String key, int min, int max) {
    Object value = body.get(key);
    String s = value == null ? "" : String.valueOf(value).trim();
    require(s.length() >= min && s.length() <= max, key + " 长度应为 " + min + "～" + max + " 个字符");
    return s;
  }

  static long number(Map<String, Object> body, String key) {
    try {
      Object value = body.get(key);
      if (value instanceof Number n) {
        require(n.doubleValue() == n.longValue(), key + " 必须为整数");
        return n.longValue();
      }
      return Long.parseLong(String.valueOf(value));
    } catch (Exception e) {
      throw new ApiException(400, key + " 必须为整数");
    }
  }

  static BigDecimal amount(Map<String, Object> b, String k, boolean allowZero) {
    try {
      BigDecimal a = new BigDecimal(String.valueOf(b.get(k)));
      require(
          a.scale() <= 2
              && a.compareTo(new BigDecimal("99999999.99")) <= 0
              && a.compareTo(BigDecimal.ZERO) >= (allowZero ? 0 : 1),
          k + " 金额不合法，最多两位小数");
      return a.setScale(2);
    } catch (NumberFormatException e) {
      throw new ApiException(400, k + " 金额不合法");
    }
  }

  static boolean bool(Map<String, Object> b, String k) {
    require(b.get(k) instanceof Boolean, k + " 必须为布尔值");
    return (Boolean) b.get(k);
  }

  static String hash(String s) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T get(Class<T> type, long id) {
    T x = em.find(type, id);
    if (x == null) throw new ApiException(404, "记录不存在");
    return x;
  }

  <T> T lock(Class<T> type, long id) {
    T x = em.find(type, id, LockModeType.PESSIMISTIC_WRITE);
    if (x == null) throw new ApiException(404, "记录不存在");
    return x;
  }

  <T> List<T> query(String jpql, Class<T> type, Object... params) {
    var q = em.createQuery(jpql, type);
    for (int i = 0; i < params.length; i += 2) q.setParameter((String) params[i], params[i + 1]);
    return q.getResultList();
  }

  Account current() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof Long)) throw new ApiException(401, "请先登录");
    Account a = get(Account.class, (Long) auth.getPrincipal());
    if (!a.enabled) throw new ApiException(403, "账号已停用");
    return a;
  }

  Account role(String role) {
    Account a = current();
    if (!a.role.equals(role)) throw new ApiException(403, "当前账号无权执行此操作");
    return a;
  }

  void own(Long owner, Account user) {
    if (!Objects.equals(owner, user.id)) throw new ApiException(403, "无权访问他人的记录");
  }

  void audit(Account a, String action, String detail) {
    AuditLog x = new AuditLog();
    x.userId = a == null ? null : a.id;
    x.username = a == null ? "system" : a.username;
    x.action = action;
    x.detail = detail;
    em.persist(x);
  }

  void notifyUser(
      Long owner, String type, String title, String content, Long orderId, Long ticketId) {
    Notification n = new Notification();
    n.ownerId = owner;
    n.type = type;
    n.title = title;
    n.content = content;
    n.orderId = orderId;
    n.ticketId = ticketId;
    em.persist(n);
  }

  // 与订单状态、库存和优惠券处于同一事务；只有成功的状态转换产生事件和通知。
  void orderEvent(PurchaseOrder o, Account actor, String type, String title, String content) {
    OrderEvent event = new OrderEvent();
    event.orderId = o.id;
    event.actorId = actor == null ? null : actor.id;
    event.actorName = actor == null ? "系统" : actor.nickname;
    event.type = type;
    event.title = title;
    event.content = content;
    event.createdAt =
        switch (type) {
          case "CREATED" -> o.createdAt;
          case "PAID" -> o.paidAt;
          case "SHIPPED" -> o.shippedAt;
          case "COMPLETED" -> o.completedAt;
          default -> LocalDateTime.now();
        };
    em.persist(event);
    for (Long owner : new LinkedHashSet<>(List.of(o.buyerId, o.merchantId)))
      notifyUser(owner, "ORDER", title, "订单 " + o.orderNo + "：" + content, o.id, null);
  }

  Map<String, Object> userDto(Account a) {
    return map(
        "id",
        a.id,
        "username",
        a.username,
        "nickname",
        a.nickname,
        "role",
        a.role,
        "enabled",
        a.enabled);
  }

  @Transactional(readOnly = true)
  public Account authenticate(String token) {
    if (token.length() < 32 || token.length() > 200) return null;
    List<LoginSession> sessions =
        query(
            "from LoginSession s where s.tokenHash=:h and s.expiresAt>:now",
            LoginSession.class,
            "h",
            hash(token),
            "now",
            LocalDateTime.now());
    if (sessions.isEmpty()) return null;
    Account user = em.find(Account.class, sessions.get(0).userId);
    return user != null && user.enabled ? user : null;
  }

  Map<String, Object> session(Account user) {
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    LoginSession s = new LoginSession();
    s.userId = user.id;
    s.tokenHash = hash(token);
    s.expiresAt = LocalDateTime.now().plusHours(tokenHours);
    em.persist(s);
    return map("token", token, "user", userDto(user));
  }

  public Map<String, Object> register(Map<String, Object> b) {
    String username = str(b, "username", 3, 32);
    require(username.matches("[A-Za-z][A-Za-z0-9_]{2,31}"), "用户名以字母开头，只能含字母、数字、下划线");
    String password = str(b, "password", 8, 64);
    String nickname = str(b, "nickname", 1, 40);
    require(
        query("from Account a where a.username=:u", Account.class, "u", username).isEmpty(),
        "用户名已存在");
    Account a = new Account();
    a.username = username;
    a.nickname = nickname;
    a.passwordHash = passwords.encode(password);
    a.role = "BUYER";
    em.persist(a);
    audit(a, "REGISTER", "注册买家账号");
    return session(a);
  }

  public Map<String, Object> login(Map<String, Object> b) {
    String name = str(b, "username", 1, 40), password = str(b, "password", 1, 100);
    List<Account> list = query("from Account a where a.username=:u", Account.class, "u", name);
    if (list.isEmpty() || !passwords.matches(password, list.get(0).passwordHash))
      throw new ApiException(401, "用户名或密码错误");
    Account a = list.get(0);
    if (!a.enabled) throw new ApiException(403, "账号已停用");
    audit(a, "LOGIN", "账号登录");
    return session(a);
  }

  public Map<String, Object> me() {
    return userDto(current());
  }

  public void logout(String header) {
    if (header != null && header.startsWith("Bearer "))
      em.createQuery("delete from LoginSession s where s.tokenHash=:h")
          .setParameter("h", hash(header.substring(7)))
          .executeUpdate();
  }

  public Map<String, Object> profile(Map<String, Object> b) {
    Account a = current();
    a.nickname = str(b, "nickname", 1, 40);
    return userDto(a);
  }

  public void password(Map<String, Object> b) {
    Account a = lock(Account.class, current().id);
    require(passwords.matches(str(b, "oldPassword", 1, 100), a.passwordHash), "原密码不正确");
    a.passwordHash = passwords.encode(str(b, "newPassword", 8, 64));
    em.createQuery("delete from LoginSession s where s.userId=:u")
        .setParameter("u", a.id)
        .executeUpdate();
    audit(a, "CHANGE_PASSWORD", "修改密码并撤销所有会话");
  }

  public List<Map<String, Object>> categories() {
    return query("from Category c order by c.id", Category.class).stream()
        .map(c -> map("id", c.id, "name", c.name, "icon", c.icon))
        .toList();
  }

  Map<String, Object> productDto(Product p) {
    Category c = get(Category.class, p.categoryId);
    Account m = get(Account.class, p.merchantId);
    return map(
        "id",
        p.id,
        "name",
        p.name,
        "subtitle",
        p.subtitle,
        "description",
        p.description,
        "price",
        p.price,
        "originalPrice",
        p.originalPrice,
        "stock",
        p.stock,
        "sales",
        p.sales,
        "image",
        displayImage(p.image),
        "categoryId",
        c.id,
        "categoryName",
        c.name,
        "merchantId",
        m.id,
        "merchantName",
        m.nickname,
        "status",
        p.status,
        "reviewReason",
        p.reviewReason,
        "createdAt",
        p.createdAt);
  }

  public Map<String, Object> products(
      String search, Long category, Long merchant, String minPrice, String maxPrice,
      String inStock, String sort, int page, int size) {
    require(page >= 0 && page <= 100000 && size >= 1 && size <= 60, "分页参数不合法");
    require(search == null || search.length() <= 100, "搜索词过长");
    require(merchant == null || merchant > 0, "商家编号不合法");
    require(inStock == null || Set.of("true", "false").contains(inStock), "库存筛选参数不合法");
    BigDecimal minimum = catalogPrice(minPrice, "最低价格");
    BigDecimal maximum = catalogPrice(maxPrice, "最高价格");
    require(minimum == null || maximum == null || minimum.compareTo(maximum) <= 0,
        "最低价格不能高于最高价格");
    String where =
        " where p.status='ON_SALE' and p.merchantId in (select a.id from Account a where"
            + " a.enabled=true)";
    Map<String, Object> args = new HashMap<>();
    if (search != null && !search.isBlank()) {
      where += " and (lower(p.name) like :q or lower(p.subtitle) like :q)";
      args.put("q", "%" + search.trim().toLowerCase(Locale.ROOT) + "%");
    }
    if (category != null) {
      where += " and p.categoryId=:c";
      args.put("c", category);
    }
    if (merchant != null) {
      where += " and p.merchantId=:m";
      args.put("m", merchant);
    }
    if (minimum != null) {
      where += " and p.price>=:minimum";
      args.put("minimum", minimum);
    }
    if (maximum != null) {
      where += " and p.price<=:maximum";
      args.put("maximum", maximum);
    }
    if ("true".equals(inStock)) where += " and p.stock>0";
    String order =
        switch (sort) {
          case "priceAsc" -> "p.price asc,p.id desc";
          case "priceDesc" -> "p.price desc,p.id desc";
          case "sales" -> "p.sales desc,p.id desc";
          case "latest" -> "p.id desc";
          default -> throw new ApiException(400, "不支持的排序方式");
        };
    var count = em.createQuery("select count(p) from Product p" + where, Long.class);
    var data = em.createQuery("from Product p" + where + " order by " + order, Product.class);
    args.forEach(
        (k, v) -> {
          count.setParameter(k, v);
          data.setParameter(k, v);
        });
    long total = count.getSingleResult();
    return map(
        "content",
        data.setFirstResult(page * size).setMaxResults(size).getResultList().stream()
            .map(this::productDto)
            .toList(),
        "totalElements",
        total,
        "totalPages",
        (total + size - 1) / size,
        "number",
        page);
  }

  static BigDecimal catalogPrice(String raw, String label) {
    if (raw == null || raw.isBlank()) return null;
    require(raw.matches("(?:0|[1-9][0-9]{0,7})(?:\\.[0-9]{1,2})?"), label + "格式不合法");
    return new BigDecimal(raw);
  }

  @Transactional(readOnly = true)
  public Map<String, Object> shop(long id) {
    Account merchant = get(Account.class, id);
    if (!merchant.enabled || !merchant.role.equals("MERCHANT"))
      throw new ApiException(404, "店铺不存在");
    long count = em.createQuery(
        "select count(p) from Product p where p.merchantId=:m and p.status='ON_SALE'", Long.class)
        .setParameter("m", id).getSingleResult();
    return map("id", merchant.id, "name", merchant.nickname, "productCount", count);
  }

  public Map<String, Object> product(long id) {
    Product p = get(Product.class, id);
    Account seller = get(Account.class, p.merchantId);
    if (!p.status.equals("ON_SALE") || !seller.enabled) {
      Account a = current();
      if (!a.role.equals("ADMIN") && !Objects.equals(a.id, p.merchantId))
        throw new ApiException(404, "商品暂不可售");
    }
    return productDto(p);
  }

  public List<Map<String, Object>> reviews(long productId) {
    get(Product.class, productId);
    return query(
            "from Review r where r.productId=:id order by r.id desc", Review.class, "id", productId)
        .stream()
        .map(
            r ->
                map(
                    "id",
                    r.id,
                    "username",
                    get(Account.class, r.userId).nickname,
                    "rating",
                    r.rating,
                    "content",
                    r.content,
                    "createdAt",
                    r.createdAt))
        .toList();
  }

  public List<Map<String, Object>> announcements() {
    return query("from Announcement a order by a.id desc", Announcement.class).stream()
        .map(a -> map("id", a.id, "title", a.title, "content", a.content, "createdAt", a.createdAt))
        .toList();
  }

  public List<Map<String, Object>> cart() {
    Account a = role("BUYER");
    return query("from CartLine c where c.userId=:u order by c.id desc", CartLine.class, "u", a.id)
        .stream()
        .map(
            c -> {
              Product p = get(Product.class, c.productId);
              return map(
                  "id",
                  c.id,
                  "productId",
                  p.id,
                  "name",
                  p.name,
                  "price",
                  p.price,
                  "image",
                  displayImage(p.image),
                  "stock",
                  p.stock,
                  "quantity",
                  c.quantity,
                  "merchantId",
                  p.merchantId,
                  "merchantName",
                  get(Account.class, p.merchantId).nickname,
                  "status",
                  p.status);
            })
        .toList();
  }

  void saleable(Product p) {
    require(p.status.equals("ON_SALE") && get(Account.class, p.merchantId).enabled, "商品已下架或商家暂停营业");
  }

  public void addCart(Map<String, Object> b) {
    Account a = lock(Account.class, role("BUYER").id);
    Product p = get(Product.class, number(b, "productId"));
    saleable(p);
    int quantity = Math.toIntExact(number(b, "quantity"));
    require(quantity > 0 && quantity <= 99, "每件商品数量须为 1～99");
    List<CartLine> found =
        query(
            "from CartLine c where c.userId=:u and c.productId=:p",
            CartLine.class,
            "u",
            a.id,
            "p",
            p.id);
    CartLine c = found.isEmpty() ? new CartLine() : found.get(0);
    int total = c.quantity + quantity;
    require(total <= 99 && total <= p.stock, "库存不足或超过单次购买上限");
    c.userId = a.id;
    c.productId = p.id;
    c.quantity = total;
    if (c.id == null) em.persist(c);
  }

  public void changeCart(long id, Map<String, Object> b) {
    Account a = role("BUYER");
    CartLine c = lock(CartLine.class, id);
    own(c.userId, a);
    int quantity = Math.toIntExact(number(b, "quantity"));
    Product p = get(Product.class, c.productId);
    saleable(p);
    require(quantity > 0 && quantity <= 99 && quantity <= p.stock, "数量不合法或库存不足");
    c.quantity = quantity;
  }

  public void deleteCart(long id) {
    Account a = role("BUYER");
    CartLine c = get(CartLine.class, id);
    own(c.userId, a);
    em.remove(c);
  }

  public List<Map<String, Object>> favorites() {
    Account a = role("BUYER");
    return query("from Favorite f where f.userId=:u order by f.id desc", Favorite.class, "u", a.id)
        .stream()
        .map(f -> productDto(get(Product.class, f.productId)))
        .toList();
  }

  public void favorite(long productId, boolean add) {
    Account a = lock(Account.class, role("BUYER").id);
    get(Product.class, productId);
    List<Favorite> rows =
        query(
            "from Favorite f where f.userId=:u and f.productId=:p",
            Favorite.class,
            "u",
            a.id,
            "p",
            productId);
    if (add && rows.isEmpty()) {
      Favorite f = new Favorite();
      f.userId = a.id;
      f.productId = productId;
      em.persist(f);
    }
    if (!add) rows.forEach(em::remove);
  }

  Map<String, Object> addressDto(Address a) {
    return map(
        "id",
        a.id,
        "recipient",
        a.recipient,
        "phone",
        a.phone,
        "province",
        a.province,
        "city",
        a.city,
        "district",
        a.district,
        "detail",
        a.detail,
        "isDefault",
        a.isDefault);
  }

  public List<Map<String, Object>> addresses() {
    Account a = role("BUYER");
    return query(
            "from Address a where a.userId=:u order by a.isDefault desc,a.id desc",
            Address.class,
            "u",
            a.id)
        .stream()
        .map(this::addressDto)
        .toList();
  }

  public Map<String, Object> saveAddress(Long id, Map<String, Object> b) {
    Account user = lock(Account.class, role("BUYER").id);
    Address a = id == null ? new Address() : get(Address.class, id);
    if (id != null) own(a.userId, user);
    a.userId = user.id;
    a.recipient = str(b, "recipient", 1, 40);
    a.phone = str(b, "phone", 7, 20);
    require(a.phone.matches("[+0-9 -]{7,20}"), "联系电话格式不正确");
    a.province = str(b, "province", 1, 40);
    a.city = str(b, "city", 1, 40);
    a.district = str(b, "district", 0, 40);
    a.detail = str(b, "detail", 2, 200);
    a.isDefault = bool(b, "isDefault");
    List<Address> all = query("from Address a where a.userId=:u", Address.class, "u", user.id);
    require(id != null || all.size() < 20, "最多保存 20 个地址");
    if (all.isEmpty()) a.isDefault = true;
    if (a.isDefault) {
      all.forEach(x -> x.isDefault = false);
      a.isDefault = true;
    } else if (all.stream().noneMatch(x -> x.isDefault)) {
      a.isDefault = true;
    }
    if (id == null) em.persist(a);
    return addressDto(a);
  }

  public void deleteAddress(long id) {
    Account a = lock(Account.class, role("BUYER").id);
    Address address = get(Address.class, id);
    own(address.userId, a);
    boolean defaultAddress = address.isDefault;
    em.remove(address);
    em.flush();
    if (defaultAddress) {
      List<Address> list =
          query("from Address a where a.userId=:u order by a.id", Address.class, "u", a.id);
      if (!list.isEmpty()) list.get(0).isDefault = true;
    }
  }

  public List<Map<String, Object>> coupons() {
    Account a = role("BUYER");
    List<CouponClaim> claims =
        query("from CouponClaim c where c.userId=:u", CouponClaim.class, "u", a.id);
    return query("from Coupon c order by c.id desc", Coupon.class).stream()
        .map(
            c -> {
              CouponClaim claim =
                  claims.stream().filter(x -> x.couponId.equals(c.id)).findFirst().orElse(null);
              return map(
                  "id",
                  c.id,
                  "name",
                  c.name,
                  "code",
                  c.code,
                  "discount",
                  c.discount,
                  "minAmount",
                  c.minAmount,
                  "claimed",
                  claim != null,
                  "used",
                  claim != null && claim.usedOrderId != null,
                  "expiresAt",
                  c.expiresAt);
            })
        .toList();
  }

  public void claim(long id) {
    Account a = lock(Account.class, role("BUYER").id);
    Coupon c = get(Coupon.class, id);
    require(c.expiresAt.isAfter(LocalDateTime.now()), "优惠券已过期");
    if (query(
            "from CouponClaim c where c.userId=:u and c.couponId=:c",
            CouponClaim.class,
            "u",
            a.id,
            "c",
            id)
        .isEmpty()) {
      CouponClaim cc = new CouponClaim();
      cc.userId = a.id;
      cc.couponId = id;
      em.persist(cc);
    }
  }

  List<OrderItem> items(long id) {
    return query("from OrderItem i where i.orderId=:o order by i.id", OrderItem.class, "o", id);
  }

  Map<String, Object> orderDto(PurchaseOrder o) {
    return map(
        "id",
        o.id,
        "orderNo",
        o.orderNo,
        "status",
        o.status,
        "totalAmount",
        o.totalAmount,
        "discountAmount",
        o.discountAmount,
        "payAmount",
        o.payAmount,
        "recipient",
        o.recipient,
        "phone",
        o.phone,
        "address",
        o.address,
        "remark",
        o.remark,
        "trackingNo",
        o.trackingNo,
        "carrier",
        o.carrier,
        "createdAt",
        o.createdAt,
        "paidAt",
        o.paidAt,
        "shippedAt",
        o.shippedAt,
        "completedAt",
        o.completedAt,
        "expiresAt",
        o.createdAt.plusMinutes(timeoutMinutes),
        "merchantId",
        o.merchantId,
        "merchantName",
        get(Account.class, o.merchantId).nickname,
        "refundReason",
        o.refundReason,
        "items",
        items(o.id).stream()
            .map(
                i ->
                    map(
                        "id",
                        i.id,
                        "productId",
                        i.productId,
                        "name",
                        i.name,
                        "image",
                        displayImage(i.image),
                        "price",
                        i.price,
                        "quantity",
                        i.quantity,
                        "reviewed",
                        i.reviewed))
            .toList());
  }

  public Map<String, Object> createOrder(Map<String, Object> b) {
    // 同一买家串行提交，配合唯一约束保证 requestKey 幂等；商品按 ID 加锁，降低死锁概率。
    Account a = lock(Account.class, role("BUYER").id);
    String requestKey = str(b, "requestKey", 8, 80);
    long addressId = number(b, "addressId");
    require(b.get("cartItemIds") instanceof List<?>, "请选择购物车商品");
    List<?> raw = (List<?>) b.get("cartItemIds");
    require(!raw.isEmpty() && raw.size() <= 50, "单次请选择 1～50 件商品");
    List<Long> ids;
    try {
      ids = raw.stream().map(x -> Long.valueOf(x.toString())).sorted().toList();
    } catch (Exception ex) {
      throw new ApiException(400, "购物车参数不合法");
    }
    require(new HashSet<>(ids).size() == ids.size(), "购物车项重复");
    Long couponId = b.get("couponId") == null ? null : number(b, "couponId");
    String remark = str(b, "remark", 0, 500);
    String fingerprint = hash(addressId + "|" + ids + "|" + couponId + "|" + remark);
    List<PurchaseOrder> previous =
        query(
            "from PurchaseOrder o where o.buyerId=:u and o.requestKey=:k",
            PurchaseOrder.class,
            "u",
            a.id,
            "k",
            requestKey);
    if (!previous.isEmpty()) {
      require(fingerprint.equals(previous.get(0).requestFingerprint), "重复请求标识不能用于不同订单");
      return orderDto(previous.get(0));
    }
    Address address = get(Address.class, addressId);
    own(address.userId, a);
    List<CartLine> cart = new ArrayList<>();
    for (Long id : ids) {
      CartLine c = lock(CartLine.class, id);
      own(c.userId, a);
      cart.add(c);
    }
    cart.sort(Comparator.comparing(c -> c.productId));
    Map<Long, Product> products = new HashMap<>();
    Long merchant = null;
    BigDecimal total = BigDecimal.ZERO;
    for (CartLine c : cart) {
      Product p = lock(Product.class, c.productId);
      saleable(p);
      require(p.stock >= c.quantity, "商品库存不足：" + p.name);
      if (merchant == null) merchant = p.merchantId;
      require(merchant.equals(p.merchantId), "请按商家分别结算");
      products.put(p.id, p);
      total = total.add(p.price.multiply(BigDecimal.valueOf(c.quantity)));
    }
    require(total.compareTo(new BigDecimal("99999999.99")) <= 0, "单笔订单总额不能超过 99999999.99 元");
    CouponClaim claim = null;
    BigDecimal discount = BigDecimal.ZERO;
    if (couponId != null) {
      Coupon coupon = get(Coupon.class, couponId);
      List<CouponClaim> list =
          query(
              "from CouponClaim c where c.userId=:u and c.couponId=:c",
              CouponClaim.class,
              "u",
              a.id,
              "c",
              couponId);
      require(!list.isEmpty(), "请先领取优惠券");
      claim = lock(CouponClaim.class, list.get(0).id);
      require(claim.usedOrderId == null, "优惠券已被使用或占用");
      require(coupon.expiresAt.isAfter(LocalDateTime.now()), "优惠券已过期");
      require(total.compareTo(coupon.minAmount) >= 0, "未达到优惠券使用门槛");
      discount = coupon.discount.min(total);
    }
    PurchaseOrder order = new PurchaseOrder();
    order.orderNo =
        "YJ"
            + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
            + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    order.buyerId = a.id;
    order.merchantId = merchant;
    order.requestKey = requestKey;
    order.requestFingerprint = fingerprint;
    order.couponId = couponId;
    order.totalAmount = total;
    order.discountAmount = discount;
    order.payAmount = total.subtract(discount);
    order.recipient = address.recipient;
    order.phone = address.phone;
    order.address =
        address.province + " " + address.city + " " + address.district + " " + address.detail;
    order.remark = remark;
    em.persist(order);
    if (claim != null) claim.usedOrderId = order.id;
    for (CartLine c : cart) {
      Product p = products.get(c.productId);
      p.stock -= c.quantity;
      OrderItem item = new OrderItem();
      item.orderId = order.id;
      item.productId = p.id;
      item.name = p.name;
      item.image = p.image;
      item.price = p.price;
      item.quantity = c.quantity;
      em.persist(item);
      em.remove(c);
    }
    audit(a, "CREATE_ORDER", order.orderNo + " 应付 " + order.payAmount);
    orderEvent(order, a, "CREATED", "订单已提交", "库存已预留，请在 " + timeoutMinutes + " 分钟内完成模拟支付。");
    return orderDto(order);
  }

  void status(PurchaseOrder order, String... allowed) {
    require(Arrays.asList(allowed).contains(order.status), "当前订单状态不支持此操作");
  }

  PurchaseOrder buyerOrder(long id) {
    Account a = role("BUYER");
    PurchaseOrder o = lock(PurchaseOrder.class, id);
    own(o.buyerId, a);
    return o;
  }

  PurchaseOrder merchantOrder(long id) {
    Account a = role("MERCHANT");
    PurchaseOrder o = lock(PurchaseOrder.class, id);
    own(o.merchantId, a);
    return o;
  }

  public List<Map<String, Object>> orders(String role, String state) {
    Account a = role(role);
    if (state != null && !state.isBlank()) require(ORDER_STATUSES.contains(state), "未知订单状态");
    String q =
        "from PurchaseOrder o where "
            + (role.equals("BUYER")
                ? "o.buyerId=:u"
                : role.equals("MERCHANT") ? "o.merchantId=:u" : "1=1");
    List<Object> args = new ArrayList<>();
    if (!role.equals("ADMIN")) {
      args.add("u");
      args.add(a.id);
    }
    if (state != null && !state.isBlank()) {
      q += " and o.status=:s";
      args.add("s");
      args.add(state);
    }
    return query(q + " order by o.id desc", PurchaseOrder.class, args.toArray()).stream()
        .map(this::orderDto)
        .toList();
  }

  public Map<String, Object> orderPage(String role, String state, String search, int page, int size) {
    Account account = role(role);
    require(page >= 0 && page <= 100000 && size >= 1 && size <= 60, "分页参数不合法");
    require(search == null || search.length() <= 100, "搜索词过长");
    if (state != null && !state.isBlank()) require(ORDER_STATUSES.contains(state), "未知订单状态");
    String where = " where 1=1";
    Map<String, Object> args = new HashMap<>();
    if (role.equals("BUYER")) {
      where += " and o.buyerId=:userId";
      args.put("userId", account.id);
    } else if (role.equals("MERCHANT")) {
      where += " and o.merchantId=:userId";
      args.put("userId", account.id);
    }
    if (state != null && !state.isBlank()) {
      where += " and o.status=:status";
      args.put("status", state);
    }
    if (search != null && !search.isBlank()) {
      where += " and (lower(o.orderNo) like :search escape '!'"
          + " or lower(o.recipient) like :search escape '!'"
          + " or exists (select 1 from OrderItem i where i.orderId=o.id"
          + " and lower(i.name) like :search escape '!')"
          + " or exists (select 1 from Account m where m.id=o.merchantId"
          + " and lower(m.nickname) like :search escape '!'))";
      String term = search.trim().toLowerCase(Locale.ROOT)
          .replace("!", "!!").replace("%", "!%").replace("_", "!_");
      args.put("search", "%" + term + "%");
    }
    var count = em.createQuery("select count(o) from PurchaseOrder o" + where, Long.class);
    var data = em.createQuery("from PurchaseOrder o" + where + " order by o.id desc", PurchaseOrder.class);
    args.forEach((key, value) -> {
      count.setParameter(key, value);
      data.setParameter(key, value);
    });
    long total = count.getSingleResult();
    return map(
        "content", data.setFirstResult(page * size).setMaxResults(size).getResultList().stream()
            .map(this::orderDto).toList(),
        "totalElements", total,
        "totalPages", (total + size - 1) / size,
        "number", page);
  }

  /** Export the same filtered orders as the list page, with a bounded result and no delivery PII. */
  public String orderCsv(String role, String state, String search) {
    require(Set.of("MERCHANT", "ADMIN").contains(role), "无权导出订单");
    Map<String, Object> first = orderPage(role, state, search, 0, 60);
    long total = ((Number) first.get("totalElements")).longValue();
    require(total <= 1000, "匹配订单超过 1000 条，请缩小筛选范围后导出");
    StringBuilder csv = new StringBuilder("\uFEFF订单号,商家,状态,商品数量,商品总额,优惠金额,实付金额,下单时间\r\n");
    appendOrderCsvRows(csv, first);
    long pages = ((Number) first.get("totalPages")).longValue();
    for (int page = 1; page < pages; page++) {
      appendOrderCsvRows(csv, orderPage(role, state, search, page, 60));
    }
    return csv.toString();
  }

  @SuppressWarnings("unchecked")
  private void appendOrderCsvRows(StringBuilder csv, Map<String, Object> page) {
    for (Map<String, Object> order : (List<Map<String, Object>>) page.get("content")) {
      int quantity = ((List<Map<String, Object>>) order.get("items")).stream()
          .mapToInt(item -> ((Number) item.get("quantity")).intValue()).sum();
      Object[] cells = {order.get("orderNo"), order.get("merchantName"), order.get("status"),
          quantity, order.get("totalAmount"), order.get("discountAmount"),
          order.get("payAmount"), order.get("createdAt")};
      for (int i = 0; i < cells.length; i++) {
        if (i > 0) csv.append(',');
        csv.append(csvCell(cells[i]));
      }
      csv.append("\r\n");
    }
  }

  static String csvCell(Object value) {
    String text = value == null ? "" : String.valueOf(value);
    // Excel interprets leading formula symbols as executable expressions.
    String leading = text.stripLeading();
    if (!leading.isEmpty() && "=+-@".indexOf(leading.charAt(0)) >= 0) text = "'" + text;
    return "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
  }

  public Map<String, Object> order(long id) {
    Account a = current();
    PurchaseOrder o = get(PurchaseOrder.class, id);
    if (a.role.equals("BUYER")) own(o.buyerId, a);
    else if (a.role.equals("MERCHANT")) own(o.merchantId, a);
    else if (!a.role.equals("ADMIN")) throw new ApiException(403, "无权访问订单");
    return orderDto(o);
  }

  public Map<String, Object> pay(long id) {
    PurchaseOrder o = buyerOrder(id);
    status(o, "UNPAID");
    require(
        o.createdAt.plusMinutes(timeoutMinutes).isAfter(LocalDateTime.now()),
        "订单已超过支付时限，请刷新等待自动关闭");
    o.status = "PAID";
    o.paidAt = LocalDateTime.now();
    List<OrderItem> paidItems = items(o.id);
    paidItems.sort(Comparator.comparing(i -> i.productId));
    for (OrderItem i : paidItems) {
      Product p = lock(Product.class, i.productId);
      p.sales += i.quantity;
    }
    audit(current(), "DEMO_PAY", o.orderNo + " 模拟支付 " + o.payAmount);
    orderEvent(o, current(), "PAID", "模拟支付成功", "模拟支付 ¥" + o.payAmount + "，等待商家发货。");
    return orderDto(o);
  }

  void release(PurchaseOrder o, boolean refund) {
    List<OrderItem> items = items(o.id);
    items.sort(Comparator.comparing(i -> i.productId));
    for (OrderItem i : items) {
      Product p = lock(Product.class, i.productId);
      p.stock += i.quantity;
      if (refund) p.sales = Math.max(0, p.sales - i.quantity);
    }
    if (o.couponId != null) {
      query("from CouponClaim c where c.usedOrderId=:o", CouponClaim.class, "o", o.id)
          .forEach(c -> c.usedOrderId = null);
    }
  }

  public Map<String, Object> cancel(long id) {
    PurchaseOrder o = buyerOrder(id);
    status(o, "UNPAID");
    release(o, false);
    o.status = "CANCELLED";
    audit(current(), "CANCEL_ORDER", o.orderNo);
    orderEvent(o, current(), "CANCELLED", "订单已取消", "买家取消未支付订单，库存和占用的优惠券已释放。");
    return orderDto(o);
  }

  public Map<String, Object> receive(long id) {
    PurchaseOrder o = buyerOrder(id);
    status(o, "SHIPPED");
    o.status = "COMPLETED";
    o.completedAt = LocalDateTime.now();
    audit(current(), "RECEIVE_ORDER", o.orderNo);
    orderEvent(o, current(), "COMPLETED", "买家已确认收货", "交易完成，可评价商品；收货后 7 天内可申请售后退款。");
    return orderDto(o);
  }

  public Map<String, Object> refund(long id, Map<String, Object> b) {
    PurchaseOrder o = buyerOrder(id);
    status(o, "PAID", "SHIPPED", "COMPLETED");
    require(
        o.completedAt == null || o.completedAt.plusDays(7).isAfter(LocalDateTime.now()),
        "已超过收货后 7 天售后期限");
    o.refundReason = str(b, "reason", 2, 500);
    o.statusBeforeRefund = o.status;
    o.status = "REFUND_REQUESTED";
    audit(current(), "REQUEST_REFUND", o.orderNo + " " + o.refundReason);
    orderEvent(o, current(), "REFUND_REQUESTED", "退款申请已提交", o.refundReason);
    return orderDto(o);
  }

  public void review(long id, Map<String, Object> b) {
    PurchaseOrder o = buyerOrder(id);
    status(o, "COMPLETED");
    OrderItem i = lock(OrderItem.class, number(b, "orderItemId"));
    require(i.orderId.equals(o.id), "评价商品不属于此订单");
    require(!i.reviewed, "该商品已评价");
    int rating = Math.toIntExact(number(b, "rating"));
    require(rating >= 1 && rating <= 5, "评分范围为 1～5");
    Review r = new Review();
    r.userId = current().id;
    r.productId = i.productId;
    r.orderItemId = i.id;
    r.rating = rating;
    r.content = str(b, "content", 2, 2000);
    em.persist(r);
    i.reviewed = true;
  }

  public Map<String, Object> ship(long id, Map<String, Object> b) {
    PurchaseOrder o = merchantOrder(id);
    status(o, "PAID");
    o.carrier = str(b, "carrier", 2, 80);
    o.trackingNo = str(b, "trackingNo", 6, 100);
    require(o.trackingNo.matches("[A-Za-z0-9-]{6,100}"), "物流单号只能包含字母、数字和连字符");
    o.status = "SHIPPED";
    o.shippedAt = LocalDateTime.now();
    audit(current(), "SHIP_ORDER", o.orderNo + " " + o.carrier + " " + o.trackingNo);
    orderEvent(
        o, current(), "SHIPPED", "商家已录入发货信息", o.carrier + "，单号 " + o.trackingNo + "。本项目未接入快递实时轨迹。");
    return orderDto(o);
  }

  public Map<String, Object> approveRefund(long id, Map<String, Object> b) {
    PurchaseOrder o = merchantOrder(id);
    status(o, "REFUND_REQUESTED");
    if (bool(b, "approved")) {
      release(o, true);
      o.status = "REFUNDED";
    } else {
      o.status = o.statusBeforeRefund;
    }
    audit(current(), "REVIEW_REFUND", o.orderNo + " " + o.status);
    orderEvent(
        o,
        current(),
        o.status.equals("REFUNDED") ? "REFUND_APPROVED" : "REFUND_REJECTED",
        o.status.equals("REFUNDED") ? "退款已同意" : "退款申请已驳回",
        o.status.equals("REFUNDED") ? "模拟退款完成，库存和占用的优惠券已恢复。" : "商家驳回退款申请，订单恢复至申请前状态；可通过售后工单继续沟通。");
    return orderDto(o);
  }

  @Scheduled(fixedDelay = 60000, initialDelay = 60000)
  public void expireOrders() {
    List<Long> stale =
        query(
            "select o.id from PurchaseOrder o where o.status='UNPAID' and o.createdAt<:t order by"
                + " o.id",
            Long.class,
            "t",
            LocalDateTime.now().minusMinutes(timeoutMinutes));
    for (Long candidate : stale) {
      PurchaseOrder o = lock(PurchaseOrder.class, candidate);
      if (o.status.equals("UNPAID")) {
        release(o, false);
        o.status = "CANCELLED";
        audit(null, "EXPIRE_ORDER", o.orderNo);
        orderEvent(o, null, "EXPIRED", "订单超时关闭", "超过支付时限，系统已释放库存和占用的优惠券。");
      }
    }
    em.createQuery("delete from LoginSession s where s.expiresAt<:t")
        .setParameter("t", LocalDateTime.now())
        .executeUpdate();
  }

  public List<Map<String, Object>> managedProducts(boolean admin) {
    Account a = role(admin ? "ADMIN" : "MERCHANT");
    return (admin
            ? query("from Product p order by p.id desc", Product.class)
            : query(
                "from Product p where p.merchantId=:u order by p.id desc",
                Product.class,
                "u",
                a.id))
        .stream().map(this::productDto).toList();
  }

  public Map<String, Object> saveProduct(Long id, Map<String, Object> b) {
    Account a = role("MERCHANT");
    Product p = id == null ? new Product() : lock(Product.class, id);
    if (id != null) own(p.merchantId, a);
    p.merchantId = a.id;
    p.name = str(b, "name", 2, 120);
    p.subtitle = str(b, "subtitle", 0, 240);
    p.description = str(b, "description", 10, 8000);
    p.price = amount(b, "price", false);
    p.originalPrice = amount(b, "originalPrice", false);
    require(p.originalPrice.compareTo(p.price) >= 0, "原价不能低于售价");
    long stock = number(b, "stock");
    require(stock >= 0 && stock <= 1000000, "库存范围为 0～1000000");
    p.stock = (int) stock;
    p.categoryId = number(b, "categoryId");
    get(Category.class, p.categoryId);
    p.image = str(b, "image", 1, 400);
    require(
        p.image.matches("/images/[A-Za-z0-9_-]+\\.svg")
            || p.image.matches("/images/photos/[A-Za-z0-9_-]+\\.jpg"),
        "请选择平台提供的本地商品图片");
    p.status = "PENDING";
    p.reviewReason = null;
    if (id == null) em.persist(p);
    audit(a, "SAVE_PRODUCT", p.name + " 提交审核");
    return productDto(p);
  }

  public Map<String, Object> productStatus(long id, Map<String, Object> b) {
    Account a = role("MERCHANT");
    Product p = lock(Product.class, id);
    own(p.merchantId, a);
    String s = str(b, "status", 1, 20);
    require(Set.of("OFFLINE", "PENDING").contains(s), "商品只能下架或提交审核");
    p.status = s;
    if (s.equals("PENDING")) p.reviewReason = null;
    audit(a, "PRODUCT_STATUS", p.name + " " + s);
    return productDto(p);
  }

  public Map<String, Object> reviewProduct(long id, Map<String, Object> b) {
    Account a = role("ADMIN");
    Product p = lock(Product.class, id);
    require(p.status.equals("PENDING"), "只能审核待审核商品");
    boolean approved = bool(b, "approved");
    p.reviewReason = str(b, "reason", approved ? 0 : 2, 500);
    p.status = approved ? "ON_SALE" : "REJECTED";
    audit(a, "REVIEW_PRODUCT", p.name + " " + p.status + " " + p.reviewReason);
    return productDto(p);
  }

  public List<Map<String, Object>> users() {
    role("ADMIN");
    return query("from Account a order by a.id", Account.class).stream()
        .map(this::userDto)
        .toList();
  }

  public Map<String, Object> createUser(Map<String, Object> b) {
    Account admin = role("ADMIN");
    String username = str(b, "username", 3, 32);
    require(username.matches("[A-Za-z][A-Za-z0-9_]{2,31}"), "用户名以字母开头，只能含字母、数字、下划线");
    require(
        query("from Account a where a.username=:u", Account.class, "u", username).isEmpty(),
        "用户名已存在");
    String newRole = str(b, "role", 1, 20);
    require(Set.of("BUYER", "MERCHANT").contains(newRole), "仅支持创建买家或商家");
    Account user = new Account();
    user.username = username;
    user.nickname = str(b, "nickname", 1, 40);
    user.passwordHash = passwords.encode(str(b, "password", 8, 64));
    user.role = newRole;
    em.persist(user);
    audit(admin, "CREATE_USER", username + " " + newRole);
    return userDto(user);
  }

  public List<Map<String, Object>> adminCoupons() {
    role("ADMIN");
    return query("from Coupon c order by c.id desc", Coupon.class).stream()
        .map(
            c ->
                map(
                    "id",
                    c.id,
                    "name",
                    c.name,
                    "code",
                    c.code,
                    "discount",
                    c.discount,
                    "minAmount",
                    c.minAmount,
                    "expiresAt",
                    c.expiresAt))
        .toList();
  }

  public void userStatus(long id, Map<String, Object> b) {
    Account admin = role("ADMIN");
    Account user = lock(Account.class, id);
    require(!user.role.equals("ADMIN"), "管理员账号不能通过此接口停用");
    user.enabled = bool(b, "enabled");
    if (!user.enabled)
      em.createQuery("delete from LoginSession s where s.userId=:u")
          .setParameter("u", id)
          .executeUpdate();
    audit(admin, "USER_STATUS", user.username + " enabled=" + user.enabled);
  }

  public List<Map<String, Object>> logs() {
    role("ADMIN");
    return em
        .createQuery("from AuditLog a order by a.id desc", AuditLog.class)
        .setMaxResults(300)
        .getResultList()
        .stream()
        .map(
            a ->
                map(
                    "id",
                    a.id,
                    "username",
                    a.username,
                    "action",
                    a.action,
                    "detail",
                    a.detail,
                    "createdAt",
                    a.createdAt))
        .toList();
  }

  public Map<String, Object> addCategory(Map<String, Object> b) {
    Account a = role("ADMIN");
    Category c = new Category();
    c.name = str(b, "name", 2, 40);
    c.icon = str(b, "icon", 1, 40);
    em.persist(c);
    audit(a, "ADD_CATEGORY", c.name);
    return map("id", c.id, "name", c.name, "icon", c.icon);
  }

  public Map<String, Object> addAnnouncement(Map<String, Object> b) {
    Account a = role("ADMIN");
    Announcement x = new Announcement();
    x.title = str(b, "title", 2, 120);
    x.content = str(b, "content", 2, 3000);
    em.persist(x);
    audit(a, "PUBLISH_ANNOUNCEMENT", x.title);
    return map("id", x.id, "title", x.title, "content", x.content, "createdAt", x.createdAt);
  }

  public void deleteAnnouncement(long id) {
    Account a = role("ADMIN");
    Announcement x = get(Announcement.class, id);
    audit(a, "DELETE_ANNOUNCEMENT", x.title);
    em.remove(x);
  }

  public Map<String, Object> addCoupon(Map<String, Object> b) {
    Account a = role("ADMIN");
    Coupon c = new Coupon();
    c.name = str(b, "name", 2, 80);
    c.code = str(b, "code", 3, 40).toUpperCase(Locale.ROOT);
    require(c.code.matches("[A-Z0-9_-]+"), "优惠码只能含字母、数字、下划线和连字符");
    c.discount = amount(b, "discount", false);
    c.minAmount = amount(b, "minAmount", true);
    require(c.discount.compareTo(c.minAmount) <= 0, "优惠金额不能超过使用门槛");
    try {
      String expiry = str(b, "expiresAt", 10, 40);
      try {
        c.expiresAt =
            java.time.OffsetDateTime.parse(expiry)
                .atZoneSameInstant(java.time.ZoneId.of("Asia/Shanghai"))
                .toLocalDateTime();
      } catch (java.time.format.DateTimeParseException noOffset) {
        c.expiresAt = LocalDateTime.parse(expiry);
      }
    } catch (Exception ex) {
      throw new ApiException(400, "有效期请使用 ISO 日期时间格式");
    }
    require(c.expiresAt.isAfter(LocalDateTime.now()), "有效期必须晚于当前时间");
    em.persist(c);
    audit(a, "ADD_COUPON", c.name);
    return map(
        "id",
        c.id,
        "name",
        c.name,
        "code",
        c.code,
        "discount",
        c.discount,
        "minAmount",
        c.minAmount,
        "expiresAt",
        c.expiresAt);
  }

  public Map<String, Object> dashboard(boolean admin) {
    Account a = role(admin ? "ADMIN" : "MERCHANT");
    List<Product> ps =
        admin
            ? query("from Product p", Product.class)
            : query("from Product p where p.merchantId=:u", Product.class, "u", a.id);
    List<PurchaseOrder> os =
        admin
            ? query("from PurchaseOrder o", PurchaseOrder.class)
            : query("from PurchaseOrder o where o.merchantId=:u", PurchaseOrder.class, "u", a.id);
    Set<String> revenueStatuses = Set.of("PAID", "SHIPPED", "COMPLETED", "REFUND_REQUESTED");
    BigDecimal revenue =
        os.stream()
            .filter(o -> revenueStatuses.contains(o.status))
            .map(o -> o.payAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    List<Map<String, Object>> daily = new ArrayList<>();
    for (int i = 6; i >= 0; i--) {
      LocalDate d = LocalDate.now().minusDays(i);
      BigDecimal sum =
          os.stream()
              .filter(
                  o ->
                      o.paidAt != null
                          && o.paidAt.toLocalDate().equals(d)
                          && revenueStatuses.contains(o.status))
              .map(o -> o.payAmount)
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      daily.add(map("date", d, "amount", sum));
    }
    Map<String, Object> result =
        map(
            "productCount",
            ps.size(),
            "orderCount",
            os.size(),
            "revenue",
            revenue,
            "pendingShipment",
            os.stream().filter(o -> o.status.equals("PAID")).count(),
            "lowStockCount",
            ps.stream().filter(p -> p.stock < 10).count(),
            "dailySales",
            daily,
            "statusCounts",
            List.of(
                    "UNPAID",
                    "PAID",
                    "SHIPPED",
                    "COMPLETED",
                    "CANCELLED",
                    "REFUND_REQUESTED",
                    "REFUNDED")
                .stream()
                .map(
                    s ->
                        map(
                            "status",
                            s,
                            "count",
                            os.stream().filter(o -> o.status.equals(s)).count()))
                .toList());
    if (admin) {
      result.put(
          "userCount",
          em.createQuery("select count(a) from Account a", Long.class).getSingleResult());
      result.put(
          "merchantCount",
          em.createQuery("select count(a) from Account a where a.role='MERCHANT'", Long.class)
              .getSingleResult());
    }
    return result;
  }
}
