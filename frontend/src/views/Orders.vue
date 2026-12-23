<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, watch } from "vue";
import { useRoute } from "vue-router";
import { api, post, downloadCsv, money, dateTime, orderLabels } from "../api";
import {
  toast,
  askConfirm,
  refreshCart,
  refreshNotifications,
  serviceRoute,
} from "../store";
import Icon from "../components/Icon.vue";
import Modal from "../components/Modal.vue";
import LoadState from "../components/LoadState.vue";
const props = defineProps({ role: { default: "BUYER" } }),
  route = useRoute(),
  orders = ref([]),
  loading = ref(true),
  error = ref(""),
  status = ref(""),
  q = ref(""),
  page = ref(0),
  totalElements = ref(0),
  totalPages = ref(0),
  detail = ref(null),
  action = ref(null),
  busy = ref(false),
  exporting = ref(false),
  actionError = ref("");
const timeline = ref([]),
  timelineLoading = ref(false),
  timelineError = ref("");
let timelineSequence = 0;
async function loadTimeline() {
  const id = detail.value?.id;
  if (!id) return;
  const request = ++timelineSequence;
  timelineLoading.value = true;
  timelineError.value = "";
  try {
    const events = await api(`/orders/${id}/timeline`);
    if (request === timelineSequence && detail.value?.id === id)
      timeline.value = events;
  } catch (e) {
    if (request === timelineSequence) timelineError.value = e.message;
  } finally {
    if (request === timelineSequence) timelineLoading.value = false;
  }
}
watch(
  () => detail.value?.id,
  (id) => {
    ++timelineSequence;
    timeline.value = [];
    timelineError.value = "";
    if (id) loadTimeline();
  },
);
const form = reactive({
  reason: "",
  carrier: "顺丰速运（模拟）",
  trackingNo: "",
  rating: 5,
  content: "",
  orderItemId: "",
});
const endpoint = computed(() =>
  props.role === "BUYER"
    ? "/orders"
    : props.role === "MERCHANT"
      ? "/merchant/orders"
      : "/admin/orders",
);
const reviewItems = computed(
  () => action.value?.order.items.filter((i) => !i.reviewed) || [],
);
let loadSequence = 0;
let searchTimer;
async function openOrder(id) {
  if (!id) return;
  const cached = orders.value.find((o) => String(o.id) === String(id));
  if (cached) {
    detail.value = cached;
    return;
  }
  try {
    detail.value = await api(`/orders/${id}`);
  } catch (e) {
    toast(e.message, "error");
  }
}
async function load() {
  const request = ++loadSequence;
  loading.value = true;
  error.value = "";
  try {
    const params = new URLSearchParams({ page: String(page.value), size: "8" });
    if (status.value) params.set("status", status.value);
    if (q.value.trim()) params.set("q", q.value.trim());
    const result = await api(`${endpoint.value}/page?${params}`);
    if (request !== loadSequence) return;
    orders.value = result.content;
    totalElements.value = result.totalElements;
    totalPages.value = result.totalPages;
    if (detail.value) {
      const current = orders.value.find((o) => o.id === detail.value.id);
      if (current) detail.value = current;
      else if (detail.value.id) {
        try { detail.value = await api(`/orders/${detail.value.id}`); }
        catch { detail.value = null; }
      }
    }
    if (route.query.order && !detail.value) await openOrder(route.query.order);
  } catch (e) {
    if (request === loadSequence) error.value = e.message;
  } finally {
    if (request === loadSequence) loading.value = false;
  }
}
function goPage(next) {
  if (next < 0 || next >= totalPages.value || next === page.value) return;
  page.value = next;
  load();
  window.scrollTo({ top: 0, behavior: "smooth" });
}
async function exportOrders() {
  exporting.value = true;
  try {
    const params = new URLSearchParams();
    if (status.value) params.set("status", status.value);
    if (q.value.trim()) params.set("q", q.value.trim());
    const query = params.size ? `?${params}` : "";
    const date = new Date().toISOString().slice(0, 10);
    await downloadCsv(`${endpoint.value}/export${query}`, `yunji-orders-${date}.csv`);
    toast("订单报表已下载");
  } catch (e) {
    toast(e.message, "error");
  } finally {
    exporting.value = false;
  }
}
watch(status, () => { page.value = 0; load(); });
watch(q, () => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => { page.value = 0; load(); }, 300);
});
watch(endpoint, () => { page.value = 0; detail.value = null; load(); });
onUnmounted(() => { clearTimeout(searchTimer); ++loadSequence; });
async function quick(o, type) {
  const messages = {
    pay: `确认模拟支付 ¥${money(o.payAmount)}？这是毕业设计演示，不会发生真实扣款。`,
    cancel: "确认取消此订单？已预占的库存将释放。",
    receive: "确认已经收到商品？确认后订单将完成，可提交商品评价。",
    approve:
      "确认同意退款？订单将关闭并释放库存，已使用优惠券将按服务端规则处理。",
    reject: "确认拒绝退款？订单将恢复申请退款前的状态。",
  };
  if (
    !(await askConfirm(
      messages[type],
      {
        pay: "模拟支付确认",
        cancel: "取消订单",
        receive: "确认收货",
        approve: "同意退款",
        reject: "拒绝退款",
      }[type],
      ["cancel", "approve", "reject"].includes(type),
    ))
  )
    return;
  busy.value = true;
  try {
    if (type === "approve" || type === "reject")
      await post(`/merchant/orders/${o.id}/refund`, {
        approved: type === "approve",
      });
    else await post(`/orders/${o.id}/${type}`);
    toast("操作成功");
    await load();
    if (detail.value) await loadTimeline();
    refreshNotifications();
    if (props.role === "BUYER") await refreshCart();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
function openAction(o, type) {
  action.value = { order: o, type };
  actionError.value = "";
  form.reason = "";
  form.carrier = "顺丰速运（模拟）";
  form.trackingNo = "";
  form.rating = 5;
  form.content = "";
  form.orderItemId = o.items.find((i) => !i.reviewed)?.id || "";
  detail.value = null;
}
async function submitAction() {
  busy.value = true;
  actionError.value = "";
  try {
    const { order, type } = action.value;
    if (type === "refund")
      await post(`/orders/${order.id}/refund`, { reason: form.reason.trim() });
    if (type === "ship")
      await post(`/merchant/orders/${order.id}/ship`, {
        carrier: form.carrier.trim(),
        trackingNo: form.trackingNo.trim(),
      });
    if (type === "review")
      await post(`/orders/${order.id}/reviews`, {
        orderItemId: Number(form.orderItemId),
        rating: Number(form.rating),
        content: form.content.trim(),
      });
    toast(
      {
        refund: "退款申请已提交，等待商家审核",
        ship: "发货信息已更新",
        review: "评价已发布，感谢分享",
      }[type],
    );
    action.value = null;
    await load();
    refreshNotifications();
  } catch (e) {
    actionError.value = e.message;
  } finally {
    busy.value = false;
  }
}
onMounted(load);
watch(
  () => route.query.order,
  (id) => {
    if (id) openOrder(id);
  },
);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">
        {{
          role === "BUYER" ? "EVERY ORDER, A LITTLE JOY" : "ORDER OPERATIONS"
        }}
      </div>
      <h1>
        {{
          role === "BUYER"
            ? "我的订单"
            : role === "MERCHANT"
              ? "订单与售后"
              : "平台订单管理"
        }}
      </h1>
      <p>
        {{
          role === "BUYER"
            ? "从心动到送达，每一步都清晰可见。"
            : role === "MERCHANT"
              ? "及时发货，用心处理每一笔交易与售后。"
              : "查看平台交易流转、履约进度与售后记录。"
        }}
      </p>
    </div>
    <div class="heading-actions">
      <button
        v-if="role !== 'BUYER'"
        class="btn btn-ghost btn-small"
        :disabled="loading || exporting"
        @click="exportOrders"
      >{{ exporting ? "导出中…" : "导出筛选结果" }}</button>
      <RouterLink
        :to="serviceRoute('support', role)"
        class="btn btn-ghost btn-small"
        ><Icon name="mail" :size="16" />售后服务台</RouterLink
      ><button
        class="btn btn-ghost btn-small"
        :disabled="loading || busy"
        @click="load"
      >
        刷新订单
      </button>
    </div>
  </div>
  <div class="toolbar">
    <div class="tabs order-tabs">
      <button :class="{ active: !status }" @click="status = ''">全部订单</button
      ><button
        v-for="(label, key) in orderLabels"
        :key="key"
        :class="{ active: status === key }"
        @click="status = key"
      >
        {{ label }}
      </button>
    </div>
    <input
      v-model="q"
      placeholder="搜索订单号、商品或收货人"
      aria-label="搜索订单"
    />
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!orders.length"
    message="暂无相关订单"
    @retry="load"
    ><div class="order-list">
      <article v-for="o in orders" :key="o.id" class="order-card">
        <header>
          <div>
            <span>{{ dateTime(o.createdAt) }}</span
            ><b>订单号 {{ o.orderNo }}</b>
          </div>
          <span class="pill" :class="o.status">{{
            orderLabels[o.status]
          }}</span>
        </header>
        <div class="order-store">
          <Icon name="home" :size="15" /><span>{{ o.merchantName }}</span
          ><span v-if="role !== 'BUYER'" class="muted"
            >收货人：{{ o.recipient }}</span
          >
        </div>
        <div class="order-body">
          <div class="order-products">
            <div v-for="i in o.items" :key="i.id" class="order-product">
              <RouterLink :to="`/products/${i.productId}`"
                ><img :src="i.image" :alt="i.name"
              /></RouterLink>
              <div>
                <RouterLink :to="`/products/${i.productId}`">{{
                  i.name
                }}</RouterLink
                ><small>¥{{ money(i.price) }} × {{ i.quantity }}</small
                ><small v-if="i.reviewed" class="reviewed">已评价</small>
              </div>
            </div>
          </div>
          <div class="order-amount">
            <small>实付金额</small><strong>¥{{ money(o.payAmount) }}</strong
            ><span v-if="o.discountAmount > 0"
              >已优惠 ¥{{ money(o.discountAmount) }}</span
            >
          </div>
        </div>
        <div v-if="o.status === 'REFUND_REQUESTED'" class="refund-note">
          退款原因：{{ o.refundReason }}
        </div>
        <footer>
          <span v-if="o.trackingNo" class="order-tracking"
            ><Icon name="truck" :size="14" />{{ o.carrier }} ·
            {{ o.trackingNo }}</span
          ><span v-else class="order-footnote">{{
            o.status === "UNPAID"
              ? "请及时付款，超时订单将自动关闭"
              : o.status === "PAID"
                ? "买家已付款，等待商家发货"
                : ""
          }}</span>
          <div class="order-actions">
            <button class="btn btn-ghost btn-small" @click="detail = o">
              订单详情</button
            ><template v-if="role === 'BUYER'"
              ><RouterLink
                :to="{ path: '/support', query: { order: o.id } }"
                class="btn btn-ghost btn-small"
                >联系商家</RouterLink
              ><button
                v-if="o.status === 'UNPAID'"
                class="btn btn-ghost btn-small"
                :disabled="busy"
                @click="quick(o, 'cancel')"
              >
                取消订单</button
              ><button
                v-if="o.status === 'UNPAID'"
                class="btn btn-small"
                :disabled="busy"
                @click="quick(o, 'pay')"
              >
                模拟支付</button
              ><button
                v-if="['PAID', 'SHIPPED', 'COMPLETED'].includes(o.status)"
                class="btn btn-ghost btn-small"
                :disabled="busy"
                @click="openAction(o, 'refund')"
              >
                申请退款</button
              ><button
                v-if="o.status === 'SHIPPED'"
                class="btn btn-small"
                :disabled="busy"
                @click="quick(o, 'receive')"
              >
                确认收货</button
              ><button
                v-if="
                  o.status === 'COMPLETED' && o.items.some((i) => !i.reviewed)
                "
                class="btn btn-small"
                :disabled="busy"
                @click="openAction(o, 'review')"
              >
                评价商品
              </button></template
            ><template v-if="role === 'MERCHANT'"
              ><button
                v-if="o.status === 'PAID'"
                class="btn btn-small"
                :disabled="busy"
                @click="openAction(o, 'ship')"
              >
                填写发货</button
              ><template v-if="o.status === 'REFUND_REQUESTED'"
                ><button
                  class="btn btn-ghost btn-small"
                  :disabled="busy"
                  @click="quick(o, 'reject')"
                >
                  拒绝退款</button
                ><button
                  class="btn btn-small"
                  :disabled="busy"
                  @click="quick(o, 'approve')"
                >
                  同意退款
                </button></template
              ></template
            >
          </div>
        </footer>
      </article>
    </div></LoadState
  ><nav v-if="!loading && !error && totalPages > 1" class="order-pagination" aria-label="订单分页">
    <span>共 {{ totalElements }} 笔订单 · 第 {{ page + 1 }} / {{ totalPages }} 页</span>
    <div>
      <button class="btn btn-ghost btn-small" :disabled="page === 0" @click="goPage(page - 1)">上一页</button>
      <button class="btn btn-ghost btn-small" :disabled="page + 1 >= totalPages" @click="goPage(page + 1)">下一页</button>
    </div>
  </nav><Modal v-if="detail" title="订单详情" wide @close="detail = null"
    ><div class="detail-order-status">
      <div>
        <small>{{ detail.orderNo }}</small>
        <h2>{{ orderLabels[detail.status] }}</h2>
      </div>
      <strong>¥{{ money(detail.payAmount) }}</strong>
    </div>
    <div class="order-timeline">
      <div :class="{ done: true }">
        <span>1</span><b>下单</b><small>{{ dateTime(detail.createdAt) }}</small>
      </div>
      <div :class="{ done: !!detail.paidAt }">
        <span>2</span><b>付款</b
        ><small>{{
          detail.paidAt ? dateTime(detail.paidAt) : "等待付款"
        }}</small>
      </div>
      <div :class="{ done: !!detail.shippedAt }">
        <span>3</span><b>发货</b
        ><small>{{
          detail.shippedAt ? dateTime(detail.shippedAt) : "等待发货"
        }}</small>
      </div>
      <div :class="{ done: !!detail.completedAt }">
        <span>4</span><b>完成</b
        ><small>{{
          detail.completedAt ? dateTime(detail.completedAt) : "等待完成"
        }}</small>
      </div>
    </div>
    <div class="order-detail-block">
      <h3>收货信息</h3>
      <p>{{ detail.recipient }} · {{ detail.phone }}</p>
      <p>{{ detail.address }}</p>
    </div>
    <div v-if="detail.trackingNo" class="order-detail-block">
      <h3>物流信息 <small class="muted">（模拟）</small></h3>
      <p>{{ detail.carrier }} · {{ detail.trackingNo }}</p>
      <p>发货时间：{{ dateTime(detail.shippedAt) }}</p>
    </div>
    <div class="order-detail-block">
      <h3>订单内容</h3>
      <div v-for="i in detail.items" :key="i.id" class="detail-order-item">
        <span>{{ i.name }} × {{ i.quantity }}</span
        ><b>¥{{ money(i.price * i.quantity) }}</b>
      </div>
      <div class="divider"></div>
      <div class="detail-order-item">
        <span>商品金额 / 优惠金额</span
        ><b
          >¥{{ money(detail.totalAmount) }} / −¥{{
            money(detail.discountAmount)
          }}</b
        >
      </div>
      <p v-if="detail.remark">买家备注：{{ detail.remark }}</p>
      <p v-if="detail.refundReason">售后原因：{{ detail.refundReason }}</p>
      <p v-if="detail.status === 'UNPAID' && detail.expiresAt">
        付款截止：{{ dateTime(detail.expiresAt) }}
      </p>
    </div>
    <div class="order-detail-block event-section">
      <div class="event-heading">
        <h3>订单进度记录</h3>
        <button
          class="timeline-refresh"
          :disabled="timelineLoading"
          @click="loadTimeline"
        >
          刷新记录
        </button>
      </div>
      <p class="event-caption">
        记录下单、支付、履约和售后等实际业务操作。物流为本地模拟，不提供真实快递轨迹。
      </p>
      <div v-if="timelineLoading" class="timeline-state">
        <span class="spinner"></span>正在加载进度…
      </div>
      <div v-else-if="timelineError" class="inline-error">
        {{ timelineError }}<button @click="loadTimeline">重试</button>
      </div>
      <p v-else-if="!timeline.length" class="timeline-state">
        暂无可展示的进度记录。
      </p>
      <ol v-else class="event-list">
        <li
          v-for="event in timeline"
          :key="event.id || `${event.type}-${event.createdAt}`"
        >
          <span class="event-dot"></span>
          <div>
            <div class="event-title">
              <b>{{ event.title }}</b
              ><time>{{ dateTime(event.createdAt) }}</time>
            </div>
            <p>{{ event.content }}</p>
            <small
              >{{ event.actorName || "系统"
              }}<span v-if="event.legacy"> · 根据历史订单字段展示</span></small
            >
          </div>
        </li>
      </ol>
    </div>
    <template #footer
      ><RouterLink
        :to="{
          path: serviceRoute('support', role),
          query: role === 'BUYER' ? { order: detail.id } : {},
        }"
        class="btn btn-ghost"
        @click="detail = null"
        ><Icon name="mail" :size="16" />{{
          role === "BUYER" ? "联系商家 / 发起咨询" : "查看服务工单"
        }}</RouterLink
      ><button class="btn" @click="detail = null">关闭详情</button></template
    ></Modal
  ><Modal
    v-if="action"
    :title="
      { refund: '申请退款', ship: '填写发货信息', review: '分享使用感受' }[
        action.type
      ]
    "
    :busy="busy"
    @close="action = null"
    ><form id="order-action" @submit.prevent="submitAction">
      <div v-if="actionError" class="inline-error">{{ actionError }}</div>
      <div class="inline-note" style="margin-bottom: 20px">
        订单 {{ action.order.orderNo }} · ¥{{ money(action.order.payAmount) }}
      </div>
      <template v-if="action.type === 'refund'"
        ><label class="field"
          ><span>退款原因</span
          ><textarea
            v-model="form.reason"
            required
            minlength="3"
            maxlength="500"
            placeholder="请描述退款原因，方便商家处理（至少 3 字）"
          ></textarea></label
        ><small class="muted"
          >此演示系统按整笔订单申请退款，结果以商家审核为准。</small
        ></template
      ><template v-if="action.type === 'ship'"
        ><label class="field"
          ><span>物流公司</span
          ><input
            v-model="form.carrier"
            required
            minlength="2"
            maxlength="80"
            placeholder="例如：顺丰速运（模拟）" /></label
        ><label class="field"
          ><span>物流单号</span
          ><input
            v-model="form.trackingNo"
            required
            minlength="6"
            maxlength="100"
            pattern="[A-Za-z0-9-]{6,100}"
            placeholder="请输入模拟物流单号" /></label
        ><small class="muted"
          >本系统仅记录物流信息，不连接真实快递服务。</small
        ></template
      ><template v-if="action.type === 'review'"
        ><label class="field"
          ><span>选择商品</span
          ><select v-model="form.orderItemId" required>
            <option v-for="i in reviewItems" :key="i.id" :value="i.id">
              {{ i.name }}
            </option>
          </select></label
        ><label class="field"
          ><span>满意度</span
          ><select v-model.number="form.rating">
            <option :value="5">★★★★★ 非常满意</option>
            <option :value="4">★★★★☆ 满意</option>
            <option :value="3">★★★☆☆ 一般</option>
            <option :value="2">★★☆☆☆ 不满意</option>
            <option :value="1">★☆☆☆☆ 很不满意</option>
          </select></label
        ><label class="field"
          ><span>评价内容</span
          ><textarea
            v-model="form.content"
            required
            minlength="3"
            maxlength="1000"
            placeholder="说说你的真实使用感受（至少 3 字）"
          ></textarea></label
      ></template>
    </form>
    <template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="action = null">
        取消</button
      ><button class="btn" form="order-action" :disabled="busy">
        {{ busy ? "正在提交…" : "确认提交" }}
      </button></template
    ></Modal
  >
</template>
<style scoped>
.heading-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.event-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}
.event-heading h3 {
  margin-bottom: 0;
}
.timeline-refresh {
  font-size: 11px;
  color: #718c5c;
  text-decoration: underline;
}
.event-caption {
  margin: 8px 0 20px;
}
.timeline-state {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 17px 0;
  color: #95a483;
  font-size: 11px;
}
.timeline-state .spinner {
  width: 17px;
  height: 17px;
}
.event-list {
  padding: 0;
  margin: 24px 0 0;
  list-style: none;
}
.event-list > li {
  display: flex;
  gap: 16px;
  position: relative;
  padding: 0 0 23px;
}
.event-list > li:last-child {
  padding-bottom: 0;
}
.event-list > li:not(:last-child):before {
  content: "";
  position: absolute;
  width: 1px;
  background: #e0e8d7;
  left: 4px;
  top: 9px;
  bottom: -7px;
}
.event-dot {
  display: block;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #92a680;
  margin-top: 6px;
  flex-shrink: 0;
  position: relative;
}
.event-list > li:first-child .event-dot {
  background: #5f7e4a;
  box-shadow: 0 0 0 4px #eef3e6;
}
.event-list > li > div {
  flex: 1;
  min-width: 0;
}
.event-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 14px;
  font-size: 12px;
}
.event-title b {
  font-weight: 550;
  color: #6d845a;
}
.event-title time {
  font-size: 10px;
  color: #a0ab94;
}
.event-list p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin: 5px 0;
}
.event-list small {
  font-size: 10px;
  color: #a5af9a;
}
.event-section .inline-error button {
  text-decoration: underline;
  margin-left: 10px;
}
.order-tabs button {
  font-size: 11px;
  padding: 8px 12px;
}
.order-list {
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.order-pagination {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin: 24px 0;
  color: var(--muted);
  font-size: 13px;
}
.order-pagination > div { display: flex; gap: 8px; }
.order-card {
  border: 1px solid var(--line);
  border-radius: 12px;
  background: white;
  overflow: hidden;
}
.order-card > header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 14px 23px;
  background: #f1f4eb;
  border-bottom: 1px solid var(--line);
}
.order-card > header > div {
  display: flex;
  gap: 24px;
  font-size: 11px;
  color: #9ba58f;
}
.order-card > header b {
  font-size: 11px;
  font-weight: 500;
  color: #6f825e;
}
.order-store {
  display: flex;
  gap: 8px;
  align-items: center;
  font-size: 11px;
  color: #82956e;
  padding: 16px 23px 0;
}
.order-store > .muted {
  margin-left: auto;
  font-size: 11px;
}
.order-body {
  display: flex;
  padding: 17px 23px 20px;
  gap: 20px;
  align-items: center;
}
.order-products {
  display: flex;
  flex-direction: column;
  gap: 15px;
  flex: 1;
}
.order-product {
  display: flex;
  align-items: center;
  gap: 15px;
}
.order-product > a {
  width: 70px;
  height: 70px;
  border-radius: 8px;
  overflow: hidden;
  flex-shrink: 0;
}
.order-product img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.order-product > div > a {
  font-size: 13px;
  font-weight: 600;
}
.order-product small {
  display: block;
  font-size: 11px;
  color: #9aa68d;
  margin-top: 7px;
}
.order-product small.reviewed {
  font-size: 11px;
  color: #698658;
  margin-top: 3px;
}
.order-amount {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  min-width: 130px;
  border-left: 1px solid var(--line);
  padding-left: 30px;
}
.order-amount > small {
  color: #9daa8f;
  font-size: 11px;
}
.order-amount > strong {
  font-size: 21px;
  letter-spacing: -0.5px;
  margin-top: 4px;
}
.order-amount > span {
  font-size: 11px;
  color: #bba171;
  margin-top: 4px;
}
.order-card > footer {
  border-top: 1px solid var(--line);
  padding: 15px 23px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 15px;
}
.order-actions {
  display: flex;
  gap: 9px;
  justify-content: flex-end;
  flex-wrap: wrap;
  margin-left: auto;
}
.order-actions .btn {
  font-size: 11px;
  padding: 8px 13px;
}
.order-tracking {
  display: flex;
  gap: 7px;
  align-items: center;
  font-size: 11px;
  color: #90a17e;
}
.order-footnote {
  font-size: 11px;
  color: #9eaa91;
}
.refund-note {
  margin: 0 23px 17px;
  background: #fcf3e9;
  color: #bd9167;
  font-size: 11px;
  padding: 10px 14px;
  border-radius: 7px;
}
.detail-order-status {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 19px 22px;
  background: #edf3e6;
  border-radius: 9px;
}
.detail-order-status small {
  font-size: 11px;
  color: #91a17e;
}
.detail-order-status h2 {
  font-size: 23px;
  margin-top: 5px;
}
.detail-order-status > strong {
  font-size: 29px;
}
.order-timeline {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  margin: 28px 0;
  gap: 6px;
}
.order-timeline > div {
  display: flex;
  flex-direction: column;
  align-items: center;
  position: relative;
  color: #b5bfaa;
}
.order-timeline > div > span {
  width: 29px;
  height: 29px;
  border: 1px solid #d8dfcf;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  background: #f8faf5;
  z-index: 1;
}
.order-timeline > div:not(:last-child):after {
  content: "";
  width: 100%;
  height: 1px;
  position: absolute;
  top: 14px;
  left: 50%;
  background: #dce4d3;
}
.order-timeline > div.done > span {
  background: #547847;
  border-color: #547847;
  color: white;
}
.order-timeline > div.done {
  color: #627e50;
}
.order-timeline b {
  font-size: 11px;
  margin-top: 8px;
  font-weight: 500;
}
.order-timeline small {
  font-size: 11px;
  margin-top: 5px;
  text-align: center;
}
.order-detail-block {
  padding: 20px 0;
  border-top: 1px solid var(--line);
}
.order-detail-block:last-child {
  padding-bottom: 0;
}
.order-detail-block h3 {
  font-size: 14px;
  margin-bottom: 11px;
}
.order-detail-block p {
  font-size: 11px;
  color: #91a080;
  line-height: 1.9;
  margin-top: 5px;
}
.detail-order-item {
  display: flex;
  justify-content: space-between;
  gap: 15px;
  font-size: 11px;
  color: #8f9e80;
  padding: 7px 0;
}
.detail-order-item b {
  font-weight: 500;
  color: #6b8359;
}
@media (max-width: 800px) {
  .order-card > footer {
    flex-wrap: wrap;
  }
  .order-amount {
    padding-left: 18px;
    min-width: 110px;
  }
  .order-card > header > div {
    gap: 12px;
  }
  .order-footnote {
    font-size: 11px;
  }
}
@media (max-width: 620px) {
  .order-card > header {
    padding: 12px 15px;
    gap: 8px;
  }
  .order-card > header > div {
    display: block;
    line-height: 1.9;
  }
  .order-card > header b {
    display: block;
    font-size: 11px;
  }
  .order-card > header > div > span {
    font-size: 11px;
  }
  .order-store {
    padding: 14px 15px 0;
    font-size: 11px;
  }
  .order-body {
    padding: 15px;
    gap: 12px;
  }
  .order-product {
    gap: 10px;
  }
  .order-product > a {
    width: 56px;
    height: 56px;
  }
  .order-product > div > a {
    font-size: 11px;
  }
  .order-product small {
    font-size: 11px;
  }
  .order-amount {
    min-width: 75px;
    padding-left: 9px;
  }
  .order-amount > strong {
    font-size: 16px;
  }
  .order-amount > small,
  .order-amount > span {
    font-size: 11px;
  }
  .order-card > footer {
    padding: 12px 15px;
    gap: 11px;
  }
  .order-actions {
    gap: 6px;
  }
  .order-actions .btn {
    font-size: 11px;
    padding: 7px 10px;
  }
  .order-timeline small {
    font-size: 11px;
  }
  .detail-order-status {
    padding: 17px;
  }
  .detail-order-status h2 {
    font-size: 19px;
  }
  .detail-order-status > strong {
    font-size: 24px;
  }
  .order-tabs button {
    font-size: 11px;
    padding: 7px 9px;
  }
  .order-store > .muted {
    font-size: 11px;
  }
}
</style>
