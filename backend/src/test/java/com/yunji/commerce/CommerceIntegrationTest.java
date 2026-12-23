package com.yunji.commerce;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:commerce_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "spring.jpa.hibernate.ddl-auto=create-drop",
      "app.seed-demo=true"
    })
@AutoConfigureMockMvc
class CommerceIntegrationTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired CommerceService service;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  JsonNode postJson(String path, String token, Object body, int expected) throws Exception {
    var request =
        post("/api" + path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsBytes(body));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return json.readTree(
        mvc.perform(request)
            .andExpect(status().is(expected))
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  JsonNode getJson(String path, String token, int expected) throws Exception {
    var request = get("/api" + path);
    if (token != null) request.header("Authorization", "Bearer " + token);
    return json.readTree(
        mvc.perform(request)
            .andExpect(status().is(expected))
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  String login(String user, String pass) throws Exception {
    return postJson("/auth/login", null, Map.of("username", user, "password", pass), 200)
        .get("token")
        .asText();
  }

  JsonNode buyer() throws Exception {
    return postJson(
        "/auth/register",
        null,
        Map.of(
            "username",
            "test" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
            "nickname",
            "测试用户",
            "password",
            "buyer123"),
        200);
  }

  long address(String token) throws Exception {
    return postJson(
            "/addresses",
            token,
            Map.of(
                "recipient",
                "测试用户",
                "phone",
                "13800000001",
                "province",
                "浙江省",
                "city",
                "杭州市",
                "district",
                "西湖区",
                "detail",
                "测试地址 8 号",
                "isDefault",
                true),
            200)
        .get("id")
        .asLong();
  }

  Map<String, Object> requestOrder(String token, long product, Long coupon) throws Exception {
    long addr = address(token);
    postJson("/cart", token, Map.of("productId", product, "quantity", 1), 200);
    long cart = getJson("/cart", token, 200).get(0).get("id").asLong();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("addressId", addr);
    body.put("cartItemIds", List.of(cart));
    body.put("couponId", coupon);
    body.put("remark", "集成测试");
    body.put("requestKey", UUID.randomUUID().toString());
    body.put("payAmount", 0.01);
    return body;
  }

  @Test
  void checkoutIsIdempotentAndCancellationRestoresInventoryAndCoupon() throws Exception {
    String token = buyer().get("token").asText();
    int before = getJson("/products/1", null, 200).get("stock").asInt();
    postJson("/coupons/1/claim", token, Map.of(), 200);
    var body = requestOrder(token, 1, 1L);
    JsonNode order = postJson("/orders", token, body, 200);
    long id = order.get("id").asLong();
    assertEquals(379.0, order.get("payAmount").asDouble());
    assertEquals(before - 1, getJson("/products/1", null, 200).get("stock").asInt());
    JsonNode duplicate = postJson("/orders", token, body, 200);
    assertEquals(id, duplicate.get("id").asLong());
    assertEquals(1, getJson("/orders", token, 200).size());
    assertEquals(1, getJson("/orders/" + id + "/timeline", token, 200).size());
    assertEquals(1, getJson("/notifications", token, 200).get("unreadCount").asInt());
    body.put("remark", "不同内容");
    postJson("/orders", token, body, 400);
    assertTrue(
        getJson("/coupons", token, 200).findValues("used").stream().anyMatch(JsonNode::asBoolean));
    assertEquals(
        "CANCELLED",
        postJson("/orders/" + id + "/cancel", token, Map.of(), 200).get("status").asText());
    assertEquals(before, getJson("/products/1", null, 200).get("stock").asInt());
    postJson("/orders/" + id + "/cancel", token, Map.of(), 400);
    assertEquals(
        List.of("CREATED", "CANCELLED"),
        getJson("/orders/" + id + "/timeline", token, 200).findValuesAsText("type"));
    assertEquals(2, getJson("/notifications", token, 200).get("unreadCount").asInt());
    assertTrue(
        getJson("/coupons", token, 200).findValues("used").stream().noneMatch(JsonNode::asBoolean));
  }

  @Test
  void paymentShippingReceivingAndReviewUseStrictStates() throws Exception {
    String buyer = buyer().get("token").asText(), merchant = login("merchant", "merchant123");
    JsonNode order = postJson("/orders", buyer, requestOrder(buyer, 2, null), 200);
    long id = order.get("id").asLong();
    postJson("/orders/" + id + "/receive", buyer, Map.of(), 400);
    postJson(
        "/merchant/orders/" + id + "/ship",
        merchant,
        Map.of("carrier", "测试快递", "trackingNo", "TEST123456"),
        400);
    assertEquals(
        "PAID", postJson("/orders/" + id + "/pay", buyer, Map.of(), 200).get("status").asText());
    postJson("/orders/" + id + "/pay", buyer, Map.of(), 400);
    assertEquals(
        "SHIPPED",
        postJson(
                "/merchant/orders/" + id + "/ship",
                merchant,
                Map.of("carrier", "测试快递", "trackingNo", "TEST123456"),
                200)
            .get("status")
            .asText());
    assertEquals(
        "COMPLETED",
        postJson("/orders/" + id + "/receive", buyer, Map.of(), 200).get("status").asText());
    long item = order.get("items").get(0).get("id").asLong();
    Map<String, Object> review =
        Map.of("orderItemId", item, "rating", 5, "content", "使用体验很好，集成测试评价");
    postJson("/orders/" + id + "/reviews", buyer, review, 200);
    postJson("/orders/" + id + "/reviews", buyer, review, 400);
    assertTrue(getJson("/products/2/reviews", null, 200).toString().contains("集成测试评价"));
    JsonNode timeline = getJson("/orders/" + id + "/timeline", buyer, 200);
    assertEquals(
        List.of("CREATED", "PAID", "SHIPPED", "COMPLETED"), timeline.findValuesAsText("type"));
    assertTrue(timeline.findValues("legacy").stream().noneMatch(JsonNode::asBoolean));
  }

  @Test
  void refundRejectRestoresStateAndApprovalRestoresInventory() throws Exception {
    String buyer = buyer().get("token").asText(), merchant = login("merchant", "merchant123");
    int before = getJson("/products/3", null, 200).get("stock").asInt();
    JsonNode order = postJson("/orders", buyer, requestOrder(buyer, 3, null), 200);
    long id = order.get("id").asLong();
    postJson("/orders/" + id + "/pay", buyer, Map.of(), 200);
    postJson("/orders/" + id + "/refund", buyer, Map.of("reason", "选错型号"), 200);
    assertEquals(
        "PAID",
        postJson("/merchant/orders/" + id + "/refund", merchant, Map.of("approved", false), 200)
            .get("status")
            .asText());
    postJson("/orders/" + id + "/refund", buyer, Map.of("reason", "重复购买"), 200);
    assertEquals(
        "REFUNDED",
        postJson("/merchant/orders/" + id + "/refund", merchant, Map.of("approved", true), 200)
            .get("status")
            .asText());
    assertEquals(before, getJson("/products/3", null, 200).get("stock").asInt());
    postJson("/merchant/orders/" + id + "/refund", merchant, Map.of("approved", true), 400);
    assertEquals(
        List.of(
            "CREATED",
            "PAID",
            "REFUND_REQUESTED",
            "REFUND_REJECTED",
            "REFUND_REQUESTED",
            "REFUND_APPROVED"),
        getJson("/orders/" + id + "/timeline", buyer, 200).findValuesAsText("type"));
  }

  @Test
  void authorizationAndDisabledSessionsAreEnforced() throws Exception {
    JsonNode user = buyer();
    String token = user.get("token").asText(),
        other = buyer().get("token").asText(),
        admin = login("admin", "admin123"),
        wrongMerchant = login("merchant2", "merchant123");
    JsonNode order = postJson("/orders", token, requestOrder(token, 4, null), 200);
    long id = order.get("id").asLong();
    getJson("/orders/" + id, other, 403);
    getJson("/orders/" + id + "/timeline", other, 403);
    getJson("/orders/" + id + "/timeline", wrongMerchant, 403);
    getJson("/orders/" + id + "/timeline", admin, 200);
    postJson("/orders/" + id + "/pay", other, Map.of(), 403);
    getJson("/admin/users", token, 403);
    getJson("/cart", null, 401);
    postJson(
        "/merchant/orders/" + id + "/ship",
        wrongMerchant,
        Map.of("carrier", "测试", "trackingNo", "TEST123456"),
        403);
    assertFalse(getJson("/admin/users", admin, 200).toString().contains("passwordHash"));
    postJson(
        "/admin/users/" + user.get("user").get("id").asLong() + "/status",
        admin,
        Map.of("enabled", false),
        200);
    getJson("/auth/me", token, 401);
    getJson("/notifications", token, 401);
    getJson("/support/tickets", token, 401);
    getJson("/orders/" + id + "/timeline", token, 401);
  }

  @Test
  void validationAndProductModerationPreventBypasses() throws Exception {
    String token = buyer().get("token").asText(),
        merchant = login("merchant", "merchant123"),
        admin = login("admin", "admin123");
    postJson("/cart", token, Map.of("productId", 1, "quantity", -3), 400);
    postJson("/cart", token, Map.of("productId", 1, "quantity", 999999999999L), 400);
    Map<String, Object> product =
        new LinkedHashMap<>(
            Map.of(
                "name",
                "测试新品",
                "subtitle",
                "审核测试",
                "description",
                "用于集成测试的商品详细说明",
                "price",
                -1,
                "originalPrice",
                100,
                "stock",
                10,
                "image",
                "/images/headset.svg",
                "categoryId",
                1));
    postJson("/merchant/products", merchant, product, 400);
    product.put("price", 80);
    long id = postJson("/merchant/products", merchant, product, 200).get("id").asLong();
    postJson("/cart", token, Map.of("productId", id, "quantity", 1), 400);
    assertEquals(
        "ON_SALE",
        postJson(
                "/admin/products/" + id + "/review",
                admin,
                Map.of("approved", true, "reason", ""),
                200)
            .get("status")
            .asText());
    postJson("/cart", token, Map.of("productId", id, "quantity", 1), 200);
  }

  @Test
  void editingDefaultAddressPreservesExactlyOneDefault() throws Exception {
    String token = buyer().get("token").asText();
    long first = address(token);
    address(token);
    Map<String, Object> body =
        Map.of(
            "recipient",
            "更新收件人",
            "phone",
            "13800000001",
            "province",
            "浙江省",
            "city",
            "杭州市",
            "district",
            "西湖区",
            "detail",
            "更新详细地址",
            "isDefault",
            true);
    mvc.perform(
            put("/api/addresses/" + first)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.isDefault").value(true));
    JsonNode list = getJson("/addresses", token, 200);
    assertEquals(1, list.findValues("isDefault").stream().filter(JsonNode::asBoolean).count());
  }

  @Test
  void adminCanOpenMerchantAndManageCouponCatalogWithoutElevatingPrivileges() throws Exception {
    String admin = login("admin", "admin123"), buyer = buyer().get("token").asText();
    String username = "store" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    Map<String, Object> payload =
        new LinkedHashMap<>(
            Map.of(
                "username",
                username,
                "nickname",
                "测试商家",
                "password",
                "merchant123",
                "role",
                "MERCHANT"));
    postJson("/admin/users", buyer, payload, 403);
    JsonNode merchant = postJson("/admin/users", admin, payload, 200);
    assertEquals("MERCHANT", merchant.get("role").asText());
    assertTrue(merchant.get("enabled").asBoolean());
    assertFalse(merchant.has("passwordHash"));
    String merchantToken = login(username, "merchant123");
    getJson("/merchant/dashboard", merchantToken, 200);
    getJson("/admin/users", merchantToken, 403);
    postJson("/admin/users", admin, payload, 400);
    payload.put("username", username + "x");
    payload.put("role", "ADMIN");
    postJson("/admin/users", admin, payload, 400);
    String code = "TEST" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    JsonNode coupon =
        postJson(
            "/admin/coupons",
            admin,
            Map.of(
                "name",
                "集成测试优惠券",
                "code",
                code,
                "discount",
                15,
                "minAmount",
                100,
                "expiresAt",
                java.time.OffsetDateTime.now().plusDays(10).toString()),
            200);
    assertTrue(
        getJson("/admin/coupons", admin, 200).findValues("id").stream()
            .anyMatch(v -> v.asLong() == coupon.get("id").asLong()));
    getJson("/admin/coupons", buyer, 403);
  }

  @Test
  void expiredUnpaidOrderReleasesInventoryAndCouponOnlyOnce() throws Exception {
    String token = buyer().get("token").asText();
    int before = getJson("/products/13", null, 200).get("stock").asInt();
    postJson("/coupons/1/claim", token, Map.of(), 200);
    long id = postJson("/orders", token, requestOrder(token, 13, 1L), 200).get("id").asLong();
    jdbc.update(
        "update purchase_orders set created_at=? where id=?",
        java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusMinutes(31)),
        id);
    postJson("/orders/" + id + "/pay", token, Map.of(), 400);
    service.expireOrders();
    assertEquals("CANCELLED", getJson("/orders/" + id, token, 200).get("status").asText());
    assertEquals(before, getJson("/products/13", null, 200).get("stock").asInt());
    service.expireOrders();
    assertEquals(before, getJson("/products/13", null, 200).get("stock").asInt());
    assertEquals(
        List.of("CREATED", "EXPIRED"),
        getJson("/orders/" + id + "/timeline", token, 200).findValuesAsText("type"));
    assertTrue(
        getJson("/coupons", token, 200).findValues("used").stream().noneMatch(JsonNode::asBoolean));
  }

  @Test
  void passwordChangeRevokesAllExistingSessions() throws Exception {
    JsonNode account = buyer();
    String token = account.get("token").asText(),
        username = account.get("user").get("username").asText();
    String second = login(username, "buyer123");
    postJson(
        "/auth/password",
        token,
        Map.of("oldPassword", "incorrect", "newPassword", "changed123"),
        400);
    postJson(
        "/auth/password",
        token,
        Map.of("oldPassword", "buyer123", "newPassword", "changed123"),
        200);
    getJson("/auth/me", token, 401);
    getJson("/auth/me", second, 401);
    postJson("/auth/login", null, Map.of("username", username, "password", "buyer123"), 401);
    getJson("/auth/me", login(username, "changed123"), 200);
  }

  @Test
  void orderSnapshotPreservesTheFullAllowedProductImagePath() throws Exception {
    String merchant = login("merchant", "merchant123"),
        admin = login("admin", "admin123"),
        buyer = buyer().get("token").asText();
    String image = "/images/" + "snapshot".repeat(40) + ".svg";
    assertTrue(image.length() > 255 && image.length() <= 400);
    Map<String, Object> product =
        Map.of(
            "name",
            "长图片路径快照测试商品",
            "subtitle",
            "订单快照",
            "description",
            "验证合法商品图片路径在创建订单时完整保存",
            "price",
            80,
            "originalPrice",
            100,
            "stock",
            3,
            "image",
            image,
            "categoryId",
            1);
    long productId = postJson("/merchant/products", merchant, product, 200).get("id").asLong();
    postJson(
        "/admin/products/" + productId + "/review",
        admin,
        Map.of("approved", true, "reason", ""),
        200);
    JsonNode order = postJson("/orders", buyer, requestOrder(buyer, productId, null), 200);
    assertEquals(image, order.get("items").get(0).get("image").asText());
    JsonNode stored = getJson("/orders/" + order.get("id").asLong(), buyer, 200);
    assertEquals(image, stored.get("items").get(0).get("image").asText());
    assertEquals(2, getJson("/products/" + productId, null, 200).get("stock").asInt());
  }

  @Test
  void excessiveOrderAmountReturnsValidationErrorWithoutConsumingStock() throws Exception {
    String merchant = login("merchant", "merchant123"),
        admin = login("admin", "admin123"),
        buyer = buyer().get("token").asText();
    Map<String, Object> product =
        Map.of(
            "name",
            "大额边界测试商品",
            "subtitle",
            "金额边界",
            "description",
            "用于验证单笔订单总额上限的测试商品",
            "price",
            99999999.99,
            "originalPrice",
            99999999.99,
            "stock",
            10,
            "image",
            "/images/headset.svg",
            "categoryId",
            1);
    long productId = postJson("/merchant/products", merchant, product, 200).get("id").asLong();
    postJson(
        "/admin/products/" + productId + "/review",
        admin,
        Map.of("approved", true, "reason", ""),
        200);
    Map<String, Object> order = requestOrder(buyer, productId, null);
    postJson("/cart", buyer, Map.of("productId", productId, "quantity", 1), 200);
    postJson("/orders", buyer, order, 400);
    assertEquals(10, getJson("/products/" + productId, null, 200).get("stock").asInt());
    assertEquals(2, getJson("/cart", buyer, 200).get(0).get("quantity").asInt());
  }

  @Test
  void supportTicketOwnershipAndRolesProtectEveryEndpoint() throws Exception {
    String buyer = buyer().get("token").asText(),
        stranger = buyer().get("token").asText(),
        merchant = login("merchant", "merchant123"),
        otherMerchant = login("merchant2", "merchant123"),
        admin = login("admin", "admin123");
    long order = postJson("/orders", buyer, requestOrder(buyer, 1, null), 200).get("id").asLong();
    Map<String, Object> body =
        Map.of(
            "orderId",
            order,
            "category",
            "LOGISTICS",
            "subject",
            "咨询发货时间",
            "content",
            "请问订单什么时候能够安排发货？");
    postJson("/support/tickets", stranger, body, 403);
    postJson("/support/tickets", merchant, body, 403);
    long ticket = postJson("/support/tickets", buyer, body, 200).get("id").asLong();
    for (String outsider : List.of(stranger, otherMerchant)) {
      getJson("/support/tickets/" + ticket, outsider, 403);
      postJson(
          "/support/tickets/" + ticket + "/messages",
          outsider,
          Map.of("content", "不应写入的越权消息"),
          403);
      postJson("/support/tickets/" + ticket + "/status", outsider, Map.of("status", "CLOSED"), 403);
      assertTrue(
          getJson("/support/tickets", outsider, 200).findValues("id").stream()
              .noneMatch(n -> n.asLong() == ticket));
    }
    assertEquals(1, getJson("/support/tickets/" + ticket, merchant, 200).get("messages").size());
    getJson("/support/tickets/" + ticket, admin, 200);
    postJson("/support/tickets/" + ticket + "/status", buyer, Map.of("status", "PROCESSING"), 403);
    postJson("/support/tickets/" + ticket + "/status", buyer, Map.of("status", "RESOLVED"), 403);
    postJson("/support/tickets/" + ticket + "/status", merchant, Map.of("status", "CLOSED"), 403);
  }

  @Test
  void supportConversationFollowsStateMachineAndNeverPerformsRefund() throws Exception {
    String buyer = buyer().get("token").asText(),
        merchant = login("merchant", "merchant123"),
        admin = login("admin", "admin123");
    long order = postJson("/orders", buyer, requestOrder(buyer, 3, null), 200).get("id").asLong();
    long ticket =
        postJson(
                "/support/tickets",
                buyer,
                Map.of(
                    "orderId",
                    order,
                    "category",
                    "REFUND",
                    "subject",
                    "咨询退款规则",
                    "content",
                    "想了解退款申请方式与处理流程。"),
                200)
            .get("id")
            .asLong();
    String path = "/support/tickets/" + ticket;
    postJson(path + "/status", merchant, Map.of("status", "PROCESSING"), 200);
    postJson(path + "/status", merchant, Map.of("status", "PROCESSING"), 400);
    postJson(path + "/messages", merchant, Map.of("content", "已为您核实，请在订单页发起退款申请。"), 200);
    JsonNode detailed =
        postJson(path + "/messages", admin, Map.of("content", "平台已关注，工单沟通不会自动执行退款。"), 200);
    assertEquals(
        List.of("BUYER", "MERCHANT", "ADMIN"),
        detailed.get("messages").findValuesAsText("senderRole"));
    postJson(path + "/status", merchant, Map.of("status", "RESOLVED"), 200);
    postJson(path + "/status", merchant, Map.of("status", "OPEN"), 403);
    postJson(path + "/status", buyer, Map.of("status", "OPEN"), 200);
    postJson(path + "/status", admin, Map.of("status", "RESOLVED"), 200);
    postJson(path + "/status", buyer, Map.of("status", "CLOSED"), 200);
    postJson(path + "/messages", buyer, Map.of("content", "关闭后不应继续写入。"), 400);
    postJson(path + "/messages", admin, Map.of("content", "管理员也不能继续回复关闭工单。"), 400);
    postJson(path + "/status", admin, Map.of("status", "OPEN"), 400);
    assertEquals(3, getJson(path, buyer, 200).get("messages").size());
    assertEquals("UNPAID", getJson("/orders/" + order, buyer, 200).get("status").asText());
    assertTrue(
        getJson("/notifications", buyer, 200).get("items").findValues("ticketId").stream()
            .anyMatch(n -> n.asLong() == ticket));
    assertTrue(
        getJson("/notifications", merchant, 200).get("items").findValues("ticketId").stream()
            .anyMatch(n -> n.asLong() == ticket));
  }

  @Test
  void notificationsArePrivateAndReadingIsIdempotent() throws Exception {
    String first = buyer().get("token").asText(), second = buyer().get("token").asText();
    postJson("/orders", first, requestOrder(first, 2, null), 200);
    postJson("/orders", second, requestOrder(second, 2, null), 200);
    JsonNode inbox = getJson("/notifications?unreadOnly=true", first, 200);
    assertEquals(1, inbox.get("unreadCount").asInt());
    long id = inbox.get("items").get(0).get("id").asLong();
    assertFalse(inbox.get("items").get(0).get("read").asBoolean());
    postJson("/notifications/" + id + "/read", second, Map.of(), 403);
    assertEquals(1, getJson("/notifications", first, 200).get("unreadCount").asInt());
    postJson("/notifications/" + id + "/read", first, Map.of(), 200);
    postJson("/notifications/" + id + "/read", first, Map.of(), 200);
    assertEquals(0, getJson("/notifications?unreadOnly=true", first, 200).get("items").size());
    assertTrue(getJson("/notifications", first, 200).get("items").get(0).get("read").asBoolean());
    postJson("/notifications/read-all", first, Map.of(), 200);
    assertEquals(1, getJson("/notifications", second, 200).get("unreadCount").asInt());
    postJson("/notifications/read-all", second, Map.of(), 200);
    assertEquals(0, getJson("/notifications", second, 200).get("unreadCount").asInt());
    getJson("/notifications", null, 401);
  }

  @Test
  void legacyTimelineUsesOnlySavedTimesAndDoesNotWriteFabricatedEvents() throws Exception {
    String buyer = buyer().get("token").asText();
    long order = postJson("/orders", buyer, requestOrder(buyer, 2, null), 200).get("id").asLong();
    postJson("/orders/" + order + "/pay", buyer, Map.of(), 200);
    jdbc.update("delete from order_events where order_id=?", order);
    JsonNode timeline = getJson("/orders/" + order + "/timeline", buyer, 200);
    assertEquals(List.of("CREATED", "PAID"), timeline.findValuesAsText("type"));
    assertTrue(timeline.findValues("legacy").stream().allMatch(JsonNode::asBoolean));
    assertEquals(
        0,
        jdbc.queryForObject(
            "select count(*) from order_events where order_id=?", Integer.class, order));
    postJson("/orders/" + order + "/refund", buyer, Map.of("reason", "历史订单兼容验证"), 200);
    JsonNode combined = getJson("/orders/" + order + "/timeline", buyer, 200);
    assertEquals(List.of("CREATED", "PAID", "REFUND_REQUESTED"), combined.findValuesAsText("type"));
    assertFalse(combined.get(2).get("legacy").asBoolean());
  }

  @Test
  void supportValidationRollsBackMessagesAndPhotosPreserveHistoricalStorage() throws Exception {
    String buyer = buyer().get("token").asText(), merchant = login("merchant", "merchant123");
    // 模拟既有库中的旧图片路径；DTO 映射照片，但持久化内容保持不变。
    String previousImage =
        jdbc.queryForObject("select image from products where id=1", String.class);
    try {
      jdbc.update("update products set image='/images/headset.svg' where id=1");
      assertEquals(
          "/images/photos/headset.jpg", getJson("/products/1", null, 200).get("image").asText());
      long order = postJson("/orders", buyer, requestOrder(buyer, 1, null), 200).get("id").asLong();
      assertEquals(
          "/images/photos/headset.jpg",
          getJson("/orders/" + order, buyer, 200).get("items").get(0).get("image").asText());
      assertEquals(
          "/images/headset.svg",
          jdbc.queryForObject(
              "select image from order_items where order_id=?", String.class, order));
      Map<String, Object> body =
          new LinkedHashMap<>(
              Map.of(
                  "orderId",
                  order,
                  "category",
                  "UNSUPPORTED",
                  "subject",
                  "商品使用咨询",
                  "content",
                  "请问这件商品的使用方式是什么？"));
      postJson("/support/tickets", buyer, body, 400);
      assertEquals(0, getJson("/support/tickets", buyer, 200).size());
      body.put("category", "PRODUCT");
      long ticket = postJson("/support/tickets", buyer, body, 200).get("id").asLong();
      long before = getJson("/notifications", buyer, 200).get("unreadCount").asLong();
      postJson("/support/tickets/" + ticket + "/messages", merchant, Map.of("content", " "), 400);
      postJson(
          "/support/tickets/" + ticket + "/messages",
          merchant,
          Map.of("content", "测".repeat(2001)),
          400);
      assertEquals(1, getJson("/support/tickets/" + ticket, buyer, 200).get("messages").size());
      assertEquals(before, getJson("/notifications", buyer, 200).get("unreadCount").asLong());
      assertEquals("/images/unlisted.svg", CommerceService.displayImage("/images/unlisted.svg"));
      Map<String, Object> product =
          new LinkedHashMap<>(
              Map.of(
                  "name",
                  "摄影素材测试商品",
                  "subtitle",
                  "照片展示",
                  "description",
                  "合法本地照片路径和路径穿越边界验证",
                  "price",
                  50,
                  "originalPrice",
                  60,
                  "stock",
                  2,
                  "image",
                  "/images/photos/headset.jpg",
                  "categoryId",
                  1));
      postJson("/merchant/products", merchant, product, 200);
      product.put("image", "/images/photos/../private.jpg");
      postJson("/merchant/products", merchant, product, 400);
      product.put("image", "https://example.com/image.jpg");
      postJson("/merchant/products", merchant, product, 400);
    } finally {
      jdbc.update("update products set image=? where id=1", previousImage);
    }
  }

  @Test
  void catalogFiltersUseDatabaseBeforePaginationAndExposeOnlyActiveMerchantShop() throws Exception {
    JsonNode merchant = postJson("/auth/login", null, Map.of("username", "merchant", "password", "merchant123"), 200).get("user");
    long merchantId = merchant.get("id").asLong();
    JsonNode shop = getJson("/shops/" + merchantId, null, 200);
    assertEquals(merchantId, shop.get("id").asLong());
    assertEquals("云集数码旗舰店", shop.get("name").asText());
    assertTrue(shop.get("productCount").asLong() > 0);
    getJson("/shops/99999999", null, 404);
    JsonNode buyerAccount = postJson("/auth/login", null, Map.of("username", "buyer", "password", "buyer123"), 200).get("user");
    getJson("/shops/" + buyerAccount.get("id").asLong(), null, 404);

    JsonNode filtered = getJson("/products?merchantId=" + merchantId + "&minPrice=100&maxPrice=500&inStock=true&size=2&page=0&sort=priceAsc", null, 200);
    assertTrue(filtered.get("totalElements").asLong() >= filtered.get("content").size());
    assertTrue(filtered.get("totalElements").asLong() > 0);
    for (JsonNode item : filtered.get("content")) {
      assertEquals(merchantId, item.get("merchantId").asLong());
      assertTrue(item.get("price").asDouble() >= 100 && item.get("price").asDouble() <= 500);
      assertTrue(item.get("stock").asInt() > 0);
    }
    JsonNode next = getJson("/products?merchantId=" + merchantId + "&minPrice=100&maxPrice=500&inStock=true&size=2&page=1&sort=priceAsc", null, 200);
    assertEquals(filtered.get("totalElements").asLong(), next.get("totalElements").asLong());
    getJson("/products?minPrice=-1", null, 400);
    getJson("/products?minPrice=500&maxPrice=100", null, 400);
    getJson("/products?maxPrice=1.234", null, 400);
    getJson("/products?inStock=maybe", null, 400);
  }

  @Test
  void orderPagesSearchFilterAndKeepRolesIsolated() throws Exception {
    String buyer = buyer().get("token").asText();
    String otherBuyer = buyer().get("token").asText();
    String merchant = login("merchant", "merchant123");
    String otherMerchant = login("merchant2", "merchant123");
    String admin = login("admin", "admin123");
    long first = postJson("/orders", buyer, requestOrder(buyer, 1, null), 200).get("id").asLong();
    long second = postJson("/orders", buyer, requestOrder(buyer, 2, null), 200).get("id").asLong();
    long third = postJson("/orders", buyer, requestOrder(buyer, 3, null), 200).get("id").asLong();

    JsonNode firstPage = getJson("/orders/page?size=2&page=0", buyer, 200);
    assertEquals(3, firstPage.get("totalElements").asInt());
    assertEquals(2, firstPage.get("totalPages").asInt());
    assertEquals(third, firstPage.get("content").get(0).get("id").asLong());
    assertEquals(second, firstPage.get("content").get(1).get("id").asLong());
    assertEquals(first, getJson("/orders/page?size=2&page=1", buyer, 200)
        .get("content").get(0).get("id").asLong());
    assertEquals(0, getJson("/orders/page", otherBuyer, 200).get("totalElements").asInt());

    String number = getJson("/orders/" + second, buyer, 200).get("orderNo").asText();
    JsonNode searched = getJson("/orders/page?q=" + number + "&size=2", buyer, 200);
    assertEquals(1, searched.get("totalElements").asInt());
    assertEquals(second, searched.get("content").get(0).get("id").asLong());
    String name = getJson("/orders/" + first, buyer, 200).get("items").get(0).get("name").asText();
    assertEquals(1, getJson("/orders/page?q=" + name.substring(0, 7), buyer, 200)
        .get("totalElements").asInt());

    postJson("/orders/" + first + "/pay", buyer, Map.of(), 200);
    JsonNode paid = getJson("/orders/page?status=PAID", buyer, 200);
    assertEquals(1, paid.get("totalElements").asInt());
    assertEquals(first, paid.get("content").get(0).get("id").asLong());
    assertEquals(1, getJson("/merchant/orders/page?q=" + number, merchant, 200)
        .get("totalElements").asInt());
    assertEquals(0, getJson("/merchant/orders/page?q=" + number, otherMerchant, 200)
        .get("totalElements").asInt());
    assertEquals(1, getJson("/admin/orders/page?q=" + number, admin, 200)
        .get("totalElements").asInt());
    assertEquals(0, getJson("/orders/page?q=%", buyer, 200).get("totalElements").asInt());
    assertEquals(0, getJson("/orders/page?q=_", buyer, 200).get("totalElements").asInt());
    getJson("/orders/page", null, 401);
    getJson("/admin/orders/page", buyer, 403);
    getJson("/orders/page?size=0", buyer, 400);
    getJson("/orders/page?page=-1", buyer, 400);
    getJson("/orders/page?status=NOT_A_STATUS", buyer, 400);
    getJson("/orders/page?q=" + "x".repeat(101), buyer, 400);
  }

  @Test
  void orderCsvExportMatchesFiltersAndRespectsMerchantOwnership() throws Exception {
    String buyer = buyer().get("token").asText();
    String merchant = login("merchant", "merchant123");
    String otherMerchant = login("merchant2", "merchant123");
    String admin = login("admin", "admin123");
    JsonNode order = postJson("/orders", buyer, requestOrder(buyer, 1, null), 200);
    String number = order.get("orderNo").asText();
    String path = "/api/merchant/orders/export?q=" + number;
    var own = mvc.perform(get(path).header("Authorization", "Bearer " + merchant))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")))
        .andReturn().getResponse().getContentAsString();
    assertTrue(own.contains(number));
    assertTrue(own.contains("UNPAID"));
    assertFalse(own.contains("13800000001"));
    assertFalse(own.contains("测试地址"));
    var other = mvc.perform(get(path).header("Authorization", "Bearer " + otherMerchant))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertFalse(other.contains(number));
    mvc.perform(get(path).header("Authorization", "Bearer " + buyer))
        .andExpect(status().isForbidden());
    var all = mvc.perform(get("/api/admin/orders/export?q=" + number)
        .header("Authorization", "Bearer " + admin))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertTrue(all.contains(number));
    var filtered = mvc.perform(get("/api/admin/orders/export?status=PAID&q=" + number)
        .header("Authorization", "Bearer " + admin))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertFalse(filtered.contains(number));
    mvc.perform(get("/api/admin/orders/export?status=UNKNOWN")
        .header("Authorization", "Bearer " + admin))
        .andExpect(status().isBadRequest());
  }

  @Test
  void orderCsvQuotesSpreadsheetFormulasAndSeparators() {
    assertEquals("\"'=2+2\"", CommerceService.csvCell("=2+2"));
    assertEquals("\"'  +1\"", CommerceService.csvCell("  +1"));
    assertEquals("\"a,b\"\"c d\"", CommerceService.csvCell("a,b\"c\nd"));
    assertEquals("\"\"", CommerceService.csvCell(null));
  }
}
