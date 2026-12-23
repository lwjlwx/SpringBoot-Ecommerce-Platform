package com.yunji.commerce;

import static com.yunji.commerce.ApiException.require;
import static com.yunji.commerce.CommerceService.*;
import static com.yunji.commerce.Domain.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 订单进展、站内通知与售后沟通，均以订单归属为权限边界。 */
@Service
@Transactional
public class CustomerService {
  @PersistenceContext EntityManager em;
  private final CommerceService commerce;
  private static final Set<String> CATEGORIES = Set.of("LOGISTICS", "PRODUCT", "REFUND", "OTHER");
  private static final Map<String, String> STATUS_LABELS =
      Map.of("OPEN", "待处理", "PROCESSING", "处理中", "RESOLVED", "已解决", "CLOSED", "已关闭");

  public CustomerService(CommerceService commerce) {
    this.commerce = commerce;
  }

  void checkAccess(Account user, Long buyerId, Long merchantId) {
    if (user.role.equals("ADMIN")) return;
    if (user.role.equals("BUYER")) commerce.own(buyerId, user);
    else if (user.role.equals("MERCHANT")) commerce.own(merchantId, user);
    else throw new ApiException(403, "无权访问此记录");
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> timeline(long id) {
    Account a = commerce.current();
    PurchaseOrder order = commerce.get(PurchaseOrder.class, id);
    checkAccess(a, order.buyerId, order.merchantId);
    List<OrderEvent> events =
        commerce.query(
            "from OrderEvent e where e.orderId=:o order by e.createdAt,e.id",
            OrderEvent.class,
            "o",
            id);
    List<Map<String, Object>> result = new ArrayList<>();
    Set<String> types = new HashSet<>();
    for (OrderEvent event : events) {
      types.add(event.type);
      result.add(
          map(
              "id",
              event.id,
              "type",
              event.type,
              "title",
              event.title,
              "content",
              event.content,
              "createdAt",
              event.createdAt,
              "actorName",
              event.actorName,
              "legacy",
              false));
    }
    // 旧版本未记录事件表。只根据实际保存的时间字段补足节点，不推断物流轨迹或退款时间。
    legacy(result, types, "CREATED", "订单已提交", order.createdAt);
    legacy(result, types, "PAID", "模拟支付成功", order.paidAt);
    legacy(result, types, "SHIPPED", "商家已录入发货信息", order.shippedAt);
    legacy(result, types, "COMPLETED", "买家已确认收货", order.completedAt);
    result.sort(Comparator.comparing(item -> (LocalDateTime) item.get("createdAt")));
    return result;
  }

  void legacy(
      List<Map<String, Object>> result,
      Set<String> types,
      String type,
      String title,
      LocalDateTime time) {
    if (time != null && !types.contains(type))
      result.add(
          map(
              "id",
              "legacy-" + type,
              "type",
              type,
              "title",
              title,
              "content",
              "根据历史订单保存的时间字段展示；旧版本未记录操作人及该节点的详细事件。",
              "createdAt",
              time,
              "actorName",
              "历史订单记录",
              "legacy",
              true));
  }

  Map<String, Object> notificationDto(Notification n) {
    return map(
        "id",
        n.id,
        "type",
        n.type,
        "title",
        n.title,
        "content",
        n.content,
        "orderId",
        n.orderId,
        "ticketId",
        n.ticketId,
        "read",
        n.isRead,
        "createdAt",
        n.createdAt);
  }

  @Transactional(readOnly = true)
  public Map<String, Object> notifications(boolean unreadOnly) {
    Account a = commerce.current();
    var list =
        em.createQuery(
                "from Notification n where n.ownerId=:u"
                    + (unreadOnly ? " and n.isRead=false" : "")
                    + " order by n.id desc",
                Notification.class)
            .setParameter("u", a.id)
            .setMaxResults(200)
            .getResultList();
    long unread =
        em.createQuery(
                "select count(n) from Notification n where n.ownerId=:u and n.isRead=false",
                Long.class)
            .setParameter("u", a.id)
            .getSingleResult();
    return map("items", list.stream().map(this::notificationDto).toList(), "unreadCount", unread);
  }

  public void readNotification(long id) {
    Account a = commerce.current();
    Notification n = commerce.lock(Notification.class, id);
    commerce.own(n.ownerId, a);
    n.isRead = true;
  }

  public void readAllNotifications() {
    Account a = commerce.current();
    em.createQuery("update Notification n set n.isRead=true where n.ownerId=:u and n.isRead=false")
        .setParameter("u", a.id)
        .executeUpdate();
  }

  Map<String, Object> ticketDto(SupportTicket t) {
    PurchaseOrder order = commerce.get(PurchaseOrder.class, t.orderId);
    return map(
        "id",
        t.id,
        "orderId",
        t.orderId,
        "orderNo",
        order.orderNo,
        "subject",
        t.subject,
        "category",
        t.category,
        "status",
        t.status,
        "buyerId",
        t.buyerId,
        "merchantId",
        t.merchantId,
        "buyerName",
        commerce.get(Account.class, t.buyerId).nickname,
        "merchantName",
        commerce.get(Account.class, t.merchantId).nickname,
        "createdAt",
        t.createdAt,
        "updatedAt",
        t.updatedAt);
  }

  Map<String, Object> messageDto(SupportMessage m) {
    return map(
        "id",
        m.id,
        "senderId",
        m.senderId,
        "senderName",
        m.senderName,
        "senderRole",
        m.senderRole,
        "content",
        m.content,
        "createdAt",
        m.createdAt);
  }

  Map<String, Object> ticketDetail(SupportTicket ticket) {
    Map<String, Object> result = ticketDto(ticket);
    result.put(
        "messages",
        em
            .createQuery(
                "from SupportMessage m where m.ticketId=:t order by m.id", SupportMessage.class)
            .setParameter("t", ticket.id)
            .setMaxResults(500)
            .getResultList()
            .stream()
            .map(this::messageDto)
            .toList());
    return result;
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> tickets() {
    Account a = commerce.current();
    String condition =
        switch (a.role) {
          case "BUYER" -> "t.buyerId=:u";
          case "MERCHANT" -> "t.merchantId=:u";
          case "ADMIN" -> "1=1";
          default -> throw new ApiException(403, "无权访问工单");
        };
    var query =
        em.createQuery(
            "from SupportTicket t where " + condition + " order by t.updatedAt desc,t.id desc",
            SupportTicket.class);
    if (!a.role.equals("ADMIN")) query.setParameter("u", a.id);
    return query.setMaxResults(200).getResultList().stream().map(this::ticketDto).toList();
  }

  @Transactional(readOnly = true)
  public Map<String, Object> ticket(long id) {
    Account a = commerce.current();
    SupportTicket t = commerce.get(SupportTicket.class, id);
    checkAccess(a, t.buyerId, t.merchantId);
    return ticketDetail(t);
  }

  public Map<String, Object> createTicket(Map<String, Object> b) {
    Account a = commerce.role("BUYER");
    PurchaseOrder order = commerce.lock(PurchaseOrder.class, number(b, "orderId"));
    commerce.own(order.buyerId, a);
    SupportTicket ticket = new SupportTicket();
    ticket.orderId = order.id;
    ticket.buyerId = order.buyerId;
    ticket.merchantId = order.merchantId;
    ticket.subject = str(b, "subject", 3, 120);
    ticket.category = str(b, "category", 1, 20);
    require(CATEGORIES.contains(ticket.category), "未知工单分类");
    String content = str(b, "content", 3, 2000);
    em.persist(ticket);
    saveMessage(ticket, a, content);
    notifyParticipants(ticket, a, "新的售后工单", "买家提交了工单：" + ticket.subject);
    commerce.audit(a, "CREATE_SUPPORT_TICKET", "工单 " + ticket.id + "，订单 " + order.orderNo);
    return ticketDetail(ticket);
  }

  void saveMessage(SupportTicket t, Account sender, String content) {
    SupportMessage message = new SupportMessage();
    message.ticketId = t.id;
    message.senderId = sender.id;
    message.senderName = sender.nickname;
    message.senderRole = sender.role;
    message.content = content;
    em.persist(message);
    t.updatedAt = message.createdAt;
  }

  void notifyParticipants(SupportTicket t, Account actor, String title, String content) {
    for (Long owner : new LinkedHashSet<>(List.of(t.buyerId, t.merchantId))) {
      if (!owner.equals(actor.id))
        commerce.notifyUser(owner, "SUPPORT", title, content, t.orderId, t.id);
    }
  }

  public Map<String, Object> replyTicket(long id, Map<String, Object> b) {
    Account a = commerce.current();
    SupportTicket ticket = commerce.lock(SupportTicket.class, id);
    checkAccess(a, ticket.buyerId, ticket.merchantId);
    require(!ticket.status.equals("CLOSED"), "工单已关闭，不能继续回复");
    String content = str(b, "content", 3, 2000);
    long count =
        em.createQuery("select count(m) from SupportMessage m where m.ticketId=:t", Long.class)
            .setParameter("t", id)
            .getSingleResult();
    require(count < 500, "此工单已达到 500 条消息上限，请创建新工单继续沟通");
    saveMessage(ticket, a, content);
    notifyParticipants(ticket, a, "售后工单有新回复", a.nickname + " 回复了工单：" + ticket.subject);
    return ticketDetail(ticket);
  }

  public Map<String, Object> ticketStatus(long id, Map<String, Object> b) {
    Account a = commerce.current();
    SupportTicket ticket = commerce.lock(SupportTicket.class, id);
    checkAccess(a, ticket.buyerId, ticket.merchantId);
    String target = str(b, "status", 1, 20);
    require(STATUS_LABELS.containsKey(target), "未知工单状态");
    require(!ticket.status.equals("CLOSED"), "工单已关闭");
    require(!ticket.status.equals(target), "工单已处于该状态，请刷新后操作");
    boolean staff = a.role.equals("MERCHANT") || a.role.equals("ADMIN");
    boolean buyerOrAdmin = a.role.equals("BUYER") || a.role.equals("ADMIN");
    switch (target) {
      case "PROCESSING" -> {
        if (!staff) throw new ApiException(403, "仅商家或管理员可以受理工单");
        require(ticket.status.equals("OPEN"), "仅待处理工单可以受理");
      }
      case "RESOLVED" -> {
        if (!staff) throw new ApiException(403, "仅商家或管理员可以标记解决");
        require(Set.of("OPEN", "PROCESSING").contains(ticket.status), "当前工单状态不能标记解决");
      }
      case "OPEN" -> {
        if (!buyerOrAdmin) throw new ApiException(403, "仅买家或管理员可以重新打开工单");
        require(ticket.status.equals("RESOLVED"), "仅已解决工单可以重新打开");
      }
      case "CLOSED" -> {
        if (!buyerOrAdmin) throw new ApiException(403, "仅买家或管理员可以关闭工单");
      }
      default -> throw new ApiException(400, "不支持的工单状态");
    }
    String before = ticket.status;
    ticket.status = target;
    ticket.updatedAt = LocalDateTime.now();
    notifyParticipants(
        ticket,
        a,
        "售后工单状态更新",
        "工单「"
            + ticket.subject
            + "」由"
            + STATUS_LABELS.get(before)
            + "变更为"
            + STATUS_LABELS.get(target)
            + "。");
    commerce.audit(a, "SUPPORT_TICKET_STATUS", "工单 " + id + " " + before + " -> " + target);
    return ticketDetail(ticket);
  }
}
