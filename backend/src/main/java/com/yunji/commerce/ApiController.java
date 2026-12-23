package com.yunji.commerce;

import java.util.Map;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ApiController {
  private final CommerceService service;
  private final CustomerService customerService;
  private final ApplicationAvailability availability;

  public ApiController(
      CommerceService service,
      CustomerService customerService,
      ApplicationAvailability availability) {
    this.service = service;
    this.customerService = customerService;
    this.availability = availability;
  }

  private Map<String, Object> ok() {
    return Map.of("success", true);
  }

  @GetMapping("/health")
  public Object health() {
    boolean ready = availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC;
    return ResponseEntity.status(ready ? 200 : 503)
        .body(Map.of("status", ready ? "UP" : "STARTING", "application", "yunji-commerce"));
  }

  @PostMapping("/auth/register")
  public Object register(@RequestBody Map<String, Object> b) {
    return service.register(b);
  }

  @PostMapping("/auth/login")
  public Object login(@RequestBody Map<String, Object> b) {
    return service.login(b);
  }

  @GetMapping("/auth/me")
  public Object me() {
    return service.me();
  }

  @PostMapping("/auth/logout")
  public Object logout(@RequestHeader(value = "Authorization", required = false) String token) {
    service.logout(token);
    return ok();
  }

  @PutMapping("/auth/profile")
  public Object profile(@RequestBody Map<String, Object> b) {
    return service.profile(b);
  }

  @PostMapping("/auth/password")
  public Object password(@RequestBody Map<String, Object> b) {
    service.password(b);
    return ok();
  }

  @GetMapping("/categories")
  public Object categories() {
    return service.categories();
  }

  @GetMapping("/products")
  public Object products(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Long categoryId,
      @RequestParam(required = false) Long merchantId,
      @RequestParam(required = false) String minPrice,
      @RequestParam(required = false) String maxPrice,
      @RequestParam(required = false) String inStock,
      @RequestParam(defaultValue = "latest") String sort,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "12") int size) {
    return service.products(q, categoryId, merchantId, minPrice, maxPrice, inStock, sort, page, size);
  }

  @GetMapping("/shops/{id}")
  public Object shop(@PathVariable long id) {
    return service.shop(id);
  }

  @GetMapping("/products/{id}")
  public Object product(@PathVariable long id) {
    return service.product(id);
  }

  @GetMapping("/products/{id}/reviews")
  public Object reviews(@PathVariable long id) {
    return service.reviews(id);
  }

  @GetMapping("/announcements")
  public Object announcements() {
    return service.announcements();
  }

  @GetMapping("/cart")
  public Object cart() {
    return service.cart();
  }

  @PostMapping("/cart")
  public Object addCart(@RequestBody Map<String, Object> b) {
    service.addCart(b);
    return ok();
  }

  @PutMapping("/cart/{id}")
  public Object changeCart(@PathVariable long id, @RequestBody Map<String, Object> b) {
    service.changeCart(id, b);
    return ok();
  }

  @DeleteMapping("/cart/{id}")
  public Object deleteCart(@PathVariable long id) {
    service.deleteCart(id);
    return ok();
  }

  @GetMapping("/favorites")
  public Object favorites() {
    return service.favorites();
  }

  @PostMapping("/favorites/{id}")
  public Object favorite(@PathVariable long id) {
    service.favorite(id, true);
    return ok();
  }

  @DeleteMapping("/favorites/{id}")
  public Object unfavorite(@PathVariable long id) {
    service.favorite(id, false);
    return ok();
  }

  @GetMapping("/addresses")
  public Object addresses() {
    return service.addresses();
  }

  @PostMapping("/addresses")
  public Object addAddress(@RequestBody Map<String, Object> b) {
    return service.saveAddress(null, b);
  }

  @PutMapping("/addresses/{id}")
  public Object editAddress(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.saveAddress(id, b);
  }

  @DeleteMapping("/addresses/{id}")
  public Object deleteAddress(@PathVariable long id) {
    service.deleteAddress(id);
    return ok();
  }

  @GetMapping("/coupons")
  public Object coupons() {
    return service.coupons();
  }

  @PostMapping("/coupons/{id}/claim")
  public Object claim(@PathVariable long id) {
    service.claim(id);
    return ok();
  }

  @PostMapping("/orders")
  public Object createOrder(@RequestBody Map<String, Object> b) {
    return service.createOrder(b);
  }

  @GetMapping("/orders")
  public Object orders(@RequestParam(required = false) String status) {
    return service.orders("BUYER", status);
  }

  @GetMapping("/orders/page")
  public Object orderPage(@RequestParam(required = false) String status,
                          @RequestParam(required = false) String q,
                          @RequestParam(defaultValue = "0") int page,
                          @RequestParam(defaultValue = "8") int size) {
    return service.orderPage("BUYER", status, q, page, size);
  }

  @GetMapping("/orders/{id}")
  public Object order(@PathVariable long id) {
    return service.order(id);
  }

  @GetMapping("/orders/{id}/timeline")
  public Object timeline(@PathVariable long id) {
    return customerService.timeline(id);
  }

  @GetMapping("/notifications")
  public Object notifications(@RequestParam(defaultValue = "false") boolean unreadOnly) {
    return customerService.notifications(unreadOnly);
  }

  @PostMapping("/notifications/{id}/read")
  public Object readNotification(@PathVariable long id) {
    customerService.readNotification(id);
    return ok();
  }

  @PostMapping("/notifications/read-all")
  public Object readAllNotifications() {
    customerService.readAllNotifications();
    return ok();
  }

  @GetMapping("/support/tickets")
  public Object tickets() {
    return customerService.tickets();
  }

  @PostMapping("/support/tickets")
  public Object createTicket(@RequestBody Map<String, Object> b) {
    return customerService.createTicket(b);
  }

  @GetMapping("/support/tickets/{id}")
  public Object ticket(@PathVariable long id) {
    return customerService.ticket(id);
  }

  @PostMapping("/support/tickets/{id}/messages")
  public Object replyTicket(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return customerService.replyTicket(id, b);
  }

  @PostMapping("/support/tickets/{id}/status")
  public Object ticketStatus(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return customerService.ticketStatus(id, b);
  }

  @PostMapping("/orders/{id}/pay")
  public Object pay(@PathVariable long id) {
    return service.pay(id);
  }

  @PostMapping("/orders/{id}/cancel")
  public Object cancel(@PathVariable long id) {
    return service.cancel(id);
  }

  @PostMapping("/orders/{id}/receive")
  public Object receive(@PathVariable long id) {
    return service.receive(id);
  }

  @PostMapping("/orders/{id}/refund")
  public Object refund(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.refund(id, b);
  }

  @PostMapping("/orders/{id}/reviews")
  public Object review(@PathVariable long id, @RequestBody Map<String, Object> b) {
    service.review(id, b);
    return ok();
  }

  @GetMapping("/merchant/dashboard")
  public Object merchantDashboard() {
    return service.dashboard(false);
  }

  @GetMapping("/merchant/products")
  public Object merchantProducts() {
    return service.managedProducts(false);
  }

  @PostMapping("/merchant/products")
  public Object createProduct(@RequestBody Map<String, Object> b) {
    return service.saveProduct(null, b);
  }

  @PutMapping("/merchant/products/{id}")
  public Object editProduct(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.saveProduct(id, b);
  }

  @PostMapping("/merchant/products/{id}/status")
  public Object productStatus(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.productStatus(id, b);
  }

  @GetMapping("/merchant/orders")
  public Object merchantOrders(@RequestParam(required = false) String status) {
    return service.orders("MERCHANT", status);
  }

  @GetMapping("/merchant/orders/page")
  public Object merchantOrderPage(@RequestParam(required = false) String status,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "8") int size) {
    return service.orderPage("MERCHANT", status, q, page, size);
  }

  @GetMapping(value = "/merchant/orders/export", produces = "text/csv;charset=UTF-8")
  public ResponseEntity<String> merchantOrderExport(@RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String q) {
    return csvResponse(service.orderCsv("MERCHANT", status, q));
  }

  @PostMapping("/merchant/orders/{id}/ship")
  public Object ship(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.ship(id, b);
  }

  @PostMapping("/merchant/orders/{id}/refund")
  public Object refundDecision(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.approveRefund(id, b);
  }

  @GetMapping("/admin/dashboard")
  public Object adminDashboard() {
    return service.dashboard(true);
  }

  @GetMapping("/admin/products")
  public Object adminProducts() {
    return service.managedProducts(true);
  }

  @PostMapping("/admin/products/{id}/review")
  public Object reviewProduct(@PathVariable long id, @RequestBody Map<String, Object> b) {
    return service.reviewProduct(id, b);
  }

  @GetMapping("/admin/users")
  public Object users() {
    return service.users();
  }

  @PostMapping("/admin/users")
  public Object createUser(@RequestBody Map<String, Object> b) {
    return service.createUser(b);
  }

  @PostMapping("/admin/users/{id}/status")
  public Object userStatus(@PathVariable long id, @RequestBody Map<String, Object> b) {
    service.userStatus(id, b);
    return ok();
  }

  @GetMapping("/admin/orders")
  public Object adminOrders(@RequestParam(required = false) String status) {
    return service.orders("ADMIN", status);
  }

  @GetMapping("/admin/orders/page")
  public Object adminOrderPage(@RequestParam(required = false) String status,
                               @RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "8") int size) {
    return service.orderPage("ADMIN", status, q, page, size);
  }

  @GetMapping(value = "/admin/orders/export", produces = "text/csv;charset=UTF-8")
  public ResponseEntity<String> adminOrderExport(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String q) {
    return csvResponse(service.orderCsv("ADMIN", status, q));
  }

  private ResponseEntity<String> csvResponse(String csv) {
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=yunji-orders.csv")
        .header("Cache-Control", "no-store")
        .body(csv);
  }

  @GetMapping("/admin/audit-logs")
  public Object auditLogs() {
    return service.logs();
  }

  @PostMapping("/admin/categories")
  public Object addCategory(@RequestBody Map<String, Object> b) {
    return service.addCategory(b);
  }

  @PostMapping("/admin/announcements")
  public Object addAnnouncement(@RequestBody Map<String, Object> b) {
    return service.addAnnouncement(b);
  }

  @DeleteMapping("/admin/announcements/{id}")
  public Object deleteAnnouncement(@PathVariable long id) {
    service.deleteAnnouncement(id);
    return ok();
  }

  @PostMapping("/admin/coupons")
  public Object addCoupon(@RequestBody Map<String, Object> b) {
    return service.addCoupon(b);
  }

  @GetMapping("/admin/coupons")
  public Object adminCoupons() {
    return service.adminCoupons();
  }
}
