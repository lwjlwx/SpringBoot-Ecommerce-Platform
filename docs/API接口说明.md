# 云集商城 API 使用说明

后端默认地址 `http://127.0.0.1:8080`；浏览器开发环境通过 `/api` 代理访问。接口返回 JSON 对象、数组或分页，成功响应没有统一 `data` 包装。无需返回实体的写接口返回 `{"success":true}`。`GET /api/health` 在初始化完成后返回 200 和 `{"status":"UP","application":"yunji-commerce"}`；仍在启动时为 503/STARTING。

## 鉴权与错误

请求头 `Authorization: Bearer <token>`，token 由登录或注册返回。token 原文仅客户端持有，数据库保存 SHA-256 摘要；默认 12 小时过期。修改密码撤销用户所有会话，禁用账号撤销会话。角色与资源归属都由后端判断。

失败正文为 `{"message":"原因"}`；常见状态为 400 参数或业务状态错误、401 未登录/凭证错误、403 无权操作、404 不存在、409 数据唯一性或锁冲突、500 未处理服务错误。时间使用本地 ISO 日期时间，不携带时区偏移；业务环境按 Asia/Shanghai 配置。发券时间示例 `2027-12-31T23:59:59`。

## 下单与重试

```json
{
  "addressId": 1,
  "cartItemIds": [1, 2],
  "couponId": null,
  "remark": "请妥善包装",
  "requestKey": "demo-order-20261015-001"
}
```

addressId 与 cartItemIds 必须属于当前买家；同一单只包含一个商家。requestKey 长度 8–80，同一次网络重试必须保留原键和原内容；业务上发起另一订单时换新键。同键同载荷返回原订单，同键不同载荷拒绝。不要在网络超时后立刻生成新键重发。

订单创建占用库存和优惠券。默认 30 分钟后不允许支付，每 60 秒扫描关闭未付订单。支付仅是本地模拟；重复支付/取消/发货返回业务错误，而不是重复产生副作用。

## 常用参数约束

| 字段 | 约束 |
|---|---|
| username | 3–32，字母开头，后续字母/数字/下划线 |
| password/newPassword | 8–64 字符 |
| nickname | 1–40 字符 |
| 商品分页 | page>=0，size 1–60 |
| quantity | 1–99，不能超过库存 |
| 单次下单 | 1–50 条，条目 ID 不重复 |
| 商品名称 | 2–120 字符 |
| 商品描述 | 10–8000 字符 |
| 价格 | 正数，最多 2 位小数，原价>=售价 |
| 库存 | 0–1000000 |
| image | /images/photos/文件名.jpg；兼容旧版 /images/文件名.svg，不能使用任意远程地址 |
| 地址 | 最多 20 条，详细地址 2–200 字符 |
| 物流单号 | 6–100 字符，字母/数字/连字符 |
| 退款理由 | 2–500 字符 |
| 评价 | rating 1–5，content 2–2000 字符 |
| 审核拒绝理由 | 2–500 字符 |

## 枚举与额外响应字段

角色：BUYER / MERCHANT / ADMIN。

商品：PENDING（待审）/ ON_SALE（上架）/ OFFLINE（下架）/ REJECTED（拒绝）；商品响应还含 reviewReason。

订单：UNPAID / PAID / SHIPPED / COMPLETED / CANCELLED / REFUND_REQUESTED / REFUNDED；订单响应还含 expiresAt；购物车响应还含 merchantId 与商品 status。

优惠券领取状态 derived：claimed 表示已领，used 表示已有 usedOrderId；未支付订单也会占用券。

## 全部端点契约

### 接口目录

Base `/api`，JSON 直接返回数据；失败 `{message: "中文错误"}` + 对应 HTTP 状态。Authorization: Bearer <opaqueToken>。金额用元 number，时间 ISO 字符串。分页查询 `page=0&size=12` 返回 `{content,totalElements,totalPages,number}`。

### 账号
- POST /auth/register {username,password,nickname} -> {token,user}
- POST /auth/login {username,password} -> {token,user}
- GET /auth/me -> user {id,username,nickname,role,enabled}
- POST /auth/logout
- PUT /auth/profile {nickname} -> user
- POST /auth/password {oldPassword,newPassword}
- roles BUYER MERCHANT ADMIN; demo buyer123 / merchant123 / admin123 usernames buyer / merchant / admin

### 公共与买家
- GET /categories -> [{id,name,icon}]
- GET /products?q=&categoryId=&merchantId=&minPrice=&maxPrice=&inStock=true&sort=latest|priceAsc|priceDesc|sales&page=0&size=12 -> page of product，筛选在数据库分页前执行
- GET /shops/{id} -> {id,name,productCount}，只公开启用商家的在售商品数量
- GET /products/{id} -> product {id,name,subtitle,description,price,originalPrice,stock,sales,image,categoryId,categoryName,merchantId,merchantName,status,createdAt}
- GET /products/{id}/reviews -> [{id,username,rating,content,createdAt}]
- GET /announcements -> [{id,title,content,createdAt}]
- GET /cart -> [{id,productId,name,price,image,stock,quantity,merchantName}]
- POST /cart {productId,quantity}; PUT /cart/{id} {quantity}; DELETE /cart/{id}
- GET /favorites -> [product]; POST /favorites/{productId}; DELETE /favorites/{productId}
- GET /addresses -> [{id,recipient,phone,province,city,district,detail,isDefault}]
- POST /addresses {recipient,phone,province,city,district,detail,isDefault}; PUT /addresses/{id} same; DELETE /addresses/{id}
- GET /coupons -> [{id,name,code,discount,minAmount,claimed,used,expiresAt}]
- POST /coupons/{id}/claim
- POST /orders {addressId,cartItemIds:[id],couponId:null,remark:"",requestKey:"UUID"} -> order (single merchant cart required; checkout UI select merchant)
- GET /orders?status= -> [order]
- GET /orders/{id} -> order {id,orderNo,status,totalAmount,discountAmount,payAmount,recipient,phone,address,remark,trackingNo,carrier,createdAt,paidAt,shippedAt,completedAt,merchantId,merchantName,refundReason,items:[{id,productId,name,image,price,quantity,reviewed}]}
- POST /orders/{id}/pay -> order (demo payment)
- POST /orders/{id}/cancel -> order
- POST /orders/{id}/receive -> order
- POST /orders/{id}/refund {reason} -> order
- POST /orders/{id}/reviews {orderItemId,rating,content}
- order statuses UNPAID PAID SHIPPED COMPLETED CANCELLED REFUND_REQUESTED REFUNDED

### 商家
- GET /merchant/dashboard -> {productCount,orderCount,revenue,pendingShipment,lowStockCount,dailySales:[{date,amount}],statusCounts:[{status,count}]}
- GET /merchant/products -> [product]
- POST /merchant/products {name,subtitle,description,price,originalPrice,stock,image,categoryId} -> product (PENDING)
- PUT /merchant/products/{id} same -> product (PENDING)
- POST /merchant/products/{id}/status {status: "OFFLINE"|"PENDING"}
- GET /merchant/orders?status= -> [order]
- POST /merchant/orders/{id}/ship {carrier,trackingNo} -> order
- POST /merchant/orders/{id}/refund {approved:true|false} -> order (restore prior status on reject)

### 管理员
- GET /admin/dashboard -> same dashboard + userCount, merchantCount
- GET /admin/products -> [product]
- POST /admin/products/{id}/review {approved:true|false,reason:""} -> product (ON_SALE / REJECTED)
- GET /admin/users -> [user]
- POST /admin/users {username,password,nickname,role:"BUYER"|"MERCHANT"} -> user（管理员开通商家或买家账号）
- POST /admin/users/{id}/status {enabled:true|false}
- GET /admin/orders -> [order]
- GET /admin/audit-logs -> [{id,username,action,detail,createdAt}]
- POST /admin/categories {name,icon}
- POST /admin/announcements {title,content}; DELETE /admin/announcements/{id}
- POST /admin/coupons {name,code,discount,minAmount,expiresAt}
- GET /admin/coupons -> [{id,name,code,discount,minAmount,expiresAt}]

### 演示数据与约束
至少 20 个商品，6 个分类，2 个商家（merchant 和 merchant2），订单全状态种子数据。商品 image 使用 /images/photos/<name>.jpg；真实摄影文件本地提供，来源见《图片来源与使用说明》。旧版内置 SVG 路径由 API 展示映射兼容，历史数据不重置。默认种子图名 headset, keyboard, speaker, camera, watch, lamp, chair, bag, bottle, book, plant, shoes，可重复。用户密码 BCrypt；会话随机 token 带过期。禁用用户不可操作；买家、商家、管理员不能越权操作。订单事务和数据库锁防超卖，金额由后端计算，requestKey 幂等，超时关闭释放库存；支付只做本地模拟。MySQL profile；默认 H2 文件持久化。

### 订单时间线、消息与售后工单（1.1）

- GET /orders/{id}/timeline -> [{id,type,title,content,createdAt,actorName}]。本人买家、归属商家或管理员可读。旧订单仅依据已有业务时间显示兼容记录，不生成虚构运输轨迹。
- GET /notifications?unreadOnly=false -> {items:[{id,type,title,content,orderId,ticketId,read,createdAt}],unreadCount}。只返回当前用户消息。
- POST /notifications/{id}/read；POST /notifications/read-all。只能标记本人的消息。
- GET /support/tickets -> [{id,orderId,orderNo,subject,category,status,buyerName,merchantName,createdAt,updatedAt}]。按当前用户角色与资源归属过滤。
- POST /support/tickets {orderId,category,subject,content}。仅买家针对本人订单创建；分类 LOGISTICS / PRODUCT / REFUND / OTHER。
- GET /support/tickets/{id} -> 工单字段及 messages:[{id,senderId,senderName,senderRole,content,createdAt}]。
- POST /support/tickets/{id}/messages {content}。买家、归属商家与管理员可回复未关闭工单。
- POST /support/tickets/{id}/status {status}。商家/管理员可处理或解决；买家/管理员可关闭，或把已解决工单重新打开。CLOSED 为终态。

工单记录沟通与服务进展，不能替代退款接口。标记“已解决”不会自动退款或变更订单资金状态。回复与状态变化在事务中生成站内消息；消息属于收件人，不能把管理员的平台管理权限解释为可读取所有用户的私人通知。
