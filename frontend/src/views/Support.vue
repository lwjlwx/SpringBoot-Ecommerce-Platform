<script setup>
import {
  computed,
  nextTick,
  onMounted,
  onUnmounted,
  reactive,
  ref,
  watch,
} from "vue";
import { useRoute, useRouter } from "vue-router";
import { api, post, dateTime, orderLabels } from "../api";
import {
  state,
  toast,
  askConfirm,
  serviceRoute,
  refreshNotifications,
} from "../store";
import Icon from "../components/Icon.vue";
import Modal from "../components/Modal.vue";
import LoadState from "../components/LoadState.vue";

const route = useRoute(),
  router = useRouter();
const tickets = ref([]),
  loading = ref(true),
  error = ref("");
const q = ref(""),
  status = ref(""),
  selected = ref(null),
  detail = ref(null);
const detailLoading = ref(false),
  detailError = ref(""),
  reply = ref("");
const busy = ref(false),
  replyError = ref(""),
  conversation = ref(null);
const createOpen = ref(false),
  createLoading = ref(false),
  createError = ref("");
const orders = ref([]),
  orderError = ref(""),
  orderLoading = ref(false);
const form = reactive({
  orderId: "",
  category: "OTHER",
  subject: "",
  content: "",
});
const statusLabels = {
  OPEN: "待处理",
  PROCESSING: "处理中",
  RESOLVED: "待确认解决",
  CLOSED: "已关闭",
};
const categories = {
  LOGISTICS: "物流咨询",
  PRODUCT: "商品问题",
  REFUND: "退款协商",
  OTHER: "其他咨询",
};
const roleLabels = { BUYER: "买家", MERCHANT: "商家", ADMIN: "平台客服" };
const isBuyer = computed(() => state.user?.role === "BUYER");
const isAdmin = computed(() => state.user?.role === "ADMIN");
const filtered = computed(() => {
  const search = q.value.trim().toLowerCase();
  return tickets.value.filter(
    (t) =>
      (!status.value || t.status === status.value) &&
      (!search ||
        [t.subject, t.orderNo, t.buyerName, t.merchantName, String(t.id)].some(
          (v) =>
            String(v || "")
              .toLowerCase()
              .includes(search),
        )),
  );
});
const counters = computed(() =>
  Object.keys(statusLabels).map((key) => ({
    key,
    label: statusLabels[key],
    value: tickets.value.filter((t) => t.status === key).length,
  })),
);
const actions = computed(() => {
  const current = detail.value?.status;
  if (!current || current === "CLOSED") return [];
  const result = [];
  if (!isBuyer.value && current === "OPEN")
    result.push({ status: "PROCESSING", label: "开始处理" });
  if (!isBuyer.value && ["OPEN", "PROCESSING"].includes(current))
    result.push({ status: "RESOLVED", label: "标记已解决" });
  if ((isBuyer.value || isAdmin.value) && current === "RESOLVED")
    result.push({ status: "OPEN", label: "问题未解决，重新打开" });
  if (isBuyer.value || isAdmin.value)
    result.push({
      status: "CLOSED",
      label: current === "RESOLVED" ? "确认解决并关闭" : "关闭工单",
    });
  return result;
});
let listSequence = 0,
  detailSequence = 0,
  refreshTimer,
  disposed = false;
async function load(background = false) {
  const request = ++listSequence;
  const userId = state.user?.id;
  if (!background) {
    loading.value = true;
    error.value = "";
  }
  try {
    const data = await api("/support/tickets");
    if (disposed || request !== listSequence || userId !== state.user?.id)
      return;
    tickets.value = data;
  } catch (e) {
    if (!background && request === listSequence) error.value = e.message;
  } finally {
    if (request === listSequence) loading.value = false;
  }
}
async function loadDetail(id = selected.value, background = false) {
  if (!id) return;
  const userId = state.user?.id;
  const request = ++detailSequence;
  if (!background) {
    detailLoading.value = true;
    detailError.value = "";
  }
  try {
    const data = await api(`/support/tickets/${id}`);
    if (
      disposed ||
      userId !== state.user?.id ||
      request !== detailSequence ||
      String(selected.value) !== String(id)
    )
      return;
    const previousCount = detail.value?.messages?.length || 0;
    detail.value = data;
    if (!background || previousCount !== data.messages.length) {
      await nextTick();
      if (conversation.value)
        conversation.value.scrollTop = conversation.value.scrollHeight;
    }
  } catch (e) {
    if (!background && request === detailSequence)
      detailError.value = e.message;
  } finally {
    if (request === detailSequence) detailLoading.value = false;
  }
}
function selectTicket(ticket) {
  if (busy.value) return;
  router.replace({ path: route.path, query: { ticket: ticket.id } });
}
function closeDetail() {
  router.replace({ path: route.path, query: {} });
}
async function loadOrders() {
  orderLoading.value = true;
  orderError.value = "";
  try {
    orders.value = await api("/orders");
  } catch (e) {
    orderError.value = e.message;
  } finally {
    orderLoading.value = false;
  }
}
async function openCreate(orderId = "") {
  createError.value = "";
  Object.assign(form, {
    orderId: orderId ? String(orderId) : "",
    category: "OTHER",
    subject: "",
    content: "",
  });
  createOpen.value = true;
  await loadOrders();
  if (disposed) return;
  if (
    form.orderId &&
    !orders.value.some((o) => String(o.id) === form.orderId)
  ) {
    form.orderId = "";
    createError.value = "未找到该订单，请选择你自己的订单。";
  }
}
async function createTicket() {
  createError.value = "";
  if (
    !form.orderId ||
    form.subject.trim().length < 3 ||
    form.content.trim().length < 3
  ) {
    createError.value = "请选择订单，并填写至少 3 字的主题和问题描述。";
    return;
  }
  createLoading.value = true;
  try {
    const result = await post("/support/tickets", {
      orderId: Number(form.orderId),
      category: form.category,
      subject: form.subject.trim(),
      content: form.content.trim(),
    });
    if (disposed) return;
    createOpen.value = false;
    toast("工单已提交，商家会在这里回复你");
    await load();
    if (disposed) return;
    selectTicket(result);
    refreshNotifications();
  } catch (e) {
    createError.value = e.message;
  } finally {
    createLoading.value = false;
  }
}
async function sendReply() {
  const content = reply.value.trim();
  if (content.length < 3) {
    replyError.value = "回复内容至少需要 3 个字。";
    return;
  }
  busy.value = true;
  replyError.value = "";
  try {
    await post(`/support/tickets/${detail.value.id}/messages`, { content });
    reply.value = "";
    await Promise.all([loadDetail(), load(true)]);
    refreshNotifications();
  } catch (e) {
    replyError.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function changeStatus(action) {
  const explanations = {
    PROCESSING: "确认开始处理该工单？买家将收到处理进度通知。",
    RESOLVED: "确认已提供解决方案？买家可以确认关闭，也可以重新打开工单。",
    OPEN: "重新打开后，商家将收到通知并继续处理这个问题。",
    CLOSED:
      "关闭后此工单不能再回复或重新打开。若仍有问题，可以另建工单。工单状态不会改变订单或退款结果。",
  };
  if (
    !(await askConfirm(
      explanations[action.status],
      action.label,
      action.status === "CLOSED",
    ))
  )
    return;
  busy.value = true;
  replyError.value = "";
  try {
    await post(`/support/tickets/${detail.value.id}/status`, {
      status: action.status,
    });
    toast("工单状态已更新");
    await Promise.all([loadDetail(), load(true)]);
    refreshNotifications();
  } catch (e) {
    replyError.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function refreshCurrent() {
  await Promise.all([load(), loadDetail()]);
}
watch(
  () => route.query.ticket,
  (id) => {
    selected.value = id || null;
    detail.value = null;
    reply.value = "";
    replyError.value = "";
    detailError.value = "";
    ++detailSequence;
    if (id) loadDetail(id);
  },
  { immediate: true },
);
onMounted(async () => {
  await load();
  if (disposed) return;
  if (isBuyer.value && route.query.order) openCreate(route.query.order);
  refreshTimer = setInterval(() => {
    if (
      !state.user ||
      document.visibilityState !== "visible" ||
      busy.value ||
      createOpen.value ||
      loading.value ||
      detailLoading.value
    )
      return;
    load(true);
    if (selected.value) loadDetail(selected.value, true);
  }, 20000);
});
onUnmounted(() => {
  disposed = true;
  clearInterval(refreshTimer);
  ++detailSequence;
  ++listSequence;
});
</script>

<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">HERE TO HELP</div>
      <h1>售后服务台</h1>
      <p>
        {{
          isBuyer
            ? "从咨询到解决，每一次沟通都有记录。"
            : isAdmin
              ? "跟进平台服务工单，协调买家与商家解决问题。"
              : "及时回应买家的问题，把服务做到每一笔订单里。"
        }}
      </p>
    </div>
    <div class="heading-actions">
      <button
        class="btn btn-ghost btn-small"
        :disabled="loading || detailLoading || busy"
        @click="refreshCurrent"
      >
        刷新工单</button
      ><button v-if="isBuyer" class="btn btn-small" @click="openCreate()">
        <Icon name="plus" :size="16" />新建服务工单
      </button>
    </div>
  </div>
  <div class="support-counters">
    <button
      v-for="item in counters"
      :key="item.key"
      :class="{ active: status === item.key }"
      @click="status = status === item.key ? '' : item.key"
    >
      <span>{{ item.label }}</span
      ><strong>{{ item.value }}</strong
      ><i :class="item.key"></i>
    </button>
  </div>
  <p class="support-explainer">
    <Icon
      name="shield"
      :size="15"
    />工单用于咨询和协商；申请退款、发货和收货仍在订单页面操作。<span
      >统计及列表展示最近 200 条工单。</span
    >
  </p>
  <div class="support-layout" :class="{ 'has-selection': selected }">
    <section class="ticket-panel">
      <div class="ticket-tools">
        <div class="search-field">
          <Icon name="search" :size="16" /><input
            v-model="q"
            aria-label="搜索服务工单"
            placeholder="搜索主题、订单号或用户"
          />
        </div>
        <select v-model="status" aria-label="筛选工单状态">
          <option value="">全部状态</option>
          <option v-for="(label, key) in statusLabels" :key="key" :value="key">
            {{ label }}
          </option>
        </select>
      </div>
      <LoadState :loading="loading" :error="error" @retry="load()"
        ><div v-if="!filtered.length" class="ticket-empty">
          <Icon name="mail" :size="32" />
          <h3>{{ tickets.length ? "没有匹配的工单" : "暂时没有服务工单" }}</h3>
          <p>
            {{
              tickets.length
                ? "试试其他关键词或状态。"
                : isBuyer
                  ? "遇到订单问题时，可以在这里联系商家。"
                  : "收到买家的咨询后，工单会显示在这里。"
            }}
          </p>
          <button
            v-if="isBuyer && !tickets.length"
            class="btn btn-ghost btn-small"
            @click="openCreate()"
          >
            发起咨询
          </button>
        </div>
        <div v-else class="ticket-list">
          <button
            v-for="ticket in filtered"
            :key="ticket.id"
            class="ticket-card"
            :class="{ selected: String(selected) === String(ticket.id) }"
            @click="selectTicket(ticket)"
          >
            <div class="ticket-card-top">
              <span class="category-label">{{
                categories[ticket.category] || ticket.category
              }}</span
              ><span class="ticket-status" :class="ticket.status">{{
                statusLabels[ticket.status]
              }}</span>
            </div>
            <h2>{{ ticket.subject }}</h2>
            <p class="ticket-store">
              <Icon :name="isBuyer ? 'home' : 'user'" :size="13" />{{
                isBuyer ? ticket.merchantName : ticket.buyerName
              }}
            </p>
            <p class="ticket-order">订单 {{ ticket.orderNo }}</p>
            <footer>
              <span>#{{ ticket.id }}</span
              ><time>{{ dateTime(ticket.updatedAt) }}</time>
            </footer>
          </button>
        </div></LoadState
      >
    </section>
    <section
      class="conversation-panel"
      :aria-label="selected ? '工单对话' : '服务说明'"
    >
      <template v-if="selected"
        ><button class="back-to-list" @click="closeDetail">
          <Icon name="return" :size="15" />返回工单列表</button
        ><LoadState
          :loading="detailLoading"
          :error="detailError"
          @retry="loadDetail()"
          ><template v-if="detail"
            ><header class="conversation-heading">
              <div>
                <div class="conversation-kicker">
                  服务工单 #{{ detail.id }} · {{ categories[detail.category] }}
                </div>
                <h2>{{ detail.subject }}</h2>
              </div>
              <span class="ticket-status" :class="detail.status">{{
                statusLabels[detail.status]
              }}</span>
            </header>
            <div class="conversation-order">
              <span><Icon name="file" :size="14" />{{ detail.orderNo }}</span
              ><RouterLink
                :to="{
                  path: serviceRoute('orders'),
                  query: { order: detail.orderId },
                }"
                >查看关联订单 <Icon name="arrow" :size="13"
              /></RouterLink>
            </div>
            <div class="participants">
              <span>买家 · {{ detail.buyerName }}</span
              ><span>商家 · {{ detail.merchantName }}</span
              ><span v-if="isAdmin">平台客服可参与协调</span>
            </div>
            <div
              ref="conversation"
              class="conversation-messages"
              aria-live="polite"
            >
              <div
                v-for="message in detail.messages"
                :key="message.id"
                class="support-message"
                :class="{
                  mine: message.senderId === state.user?.id,
                  platform: message.senderRole === 'ADMIN',
                }"
              >
                <div class="sender-avatar">
                  {{
                    (
                      message.senderName ||
                      roleLabels[message.senderRole] ||
                      "服"
                    ).slice(0, 1)
                  }}
                </div>
                <div class="message-body">
                  <div class="sender-meta">
                    <b>{{ message.senderName }}</b
                    ><span>{{
                      message.senderId === state.user?.id
                        ? "我"
                        : roleLabels[message.senderRole]
                    }}</span
                    ><time>{{ dateTime(message.createdAt) }}</time>
                  </div>
                  <div class="message-bubble">{{ message.content }}</div>
                </div>
              </div>
            </div>
            <div class="conversation-bottom">
              <div v-if="replyError" class="inline-error" role="alert">
                {{ replyError }}
              </div>
              <div v-if="detail.status === 'CLOSED'" class="closed-note">
                <Icon name="check" :size="18" />
                <div>
                  <strong>工单已关闭</strong>
                  <p>沟通记录已保存。如有新的问题，可以新建工单。</p>
                </div>
              </div>
              <template v-else
                ><div
                  v-if="detail.status === 'RESOLVED'"
                  class="resolution-note"
                >
                  {{
                    isBuyer
                      ? "商家已标记问题解决。请确认解决情况，或重新打开继续沟通。"
                      : "已提供解决方案，等待买家确认。仍可继续回复补充说明。"
                  }}
                </div>
                <form class="reply-form" @submit.prevent="sendReply">
                  <label class="sr-only" for="support-reply">回复内容</label
                  ><textarea
                    id="support-reply"
                    v-model="reply"
                    required
                    minlength="3"
                    maxlength="2000"
                    :disabled="busy"
                    placeholder="请描述你的问题或处理方案，沟通内容将留存在工单中…"
                  ></textarea>
                  <div class="reply-footer">
                    <small>{{ reply.length }} / 2000</small
                    ><button
                      class="btn btn-small"
                      :disabled="busy || reply.trim().length < 3"
                    >
                      {{ busy ? "正在处理…" : "发送回复"
                      }}<Icon name="arrow" :size="15" />
                    </button>
                  </div>
                </form>
                <div v-if="actions.length" class="status-actions">
                  <span>工单处理</span
                  ><button
                    v-for="action in actions"
                    :key="action.status"
                    class="btn btn-ghost btn-small"
                    :disabled="busy"
                    @click="changeStatus(action)"
                  >
                    {{ action.label }}
                  </button>
                </div></template
              >
            </div></template
          ></LoadState
        ></template
      >
      <div v-else class="service-welcome">
        <span class="welcome-icon"><Icon name="mail" :size="38" /></span>
        <div class="eyebrow">A CONVERSATION THAT COUNTS</div>
        <h2>让问题有回应，让服务有记录</h2>
        <p>
          选择左侧工单查看对话，跟进处理进度。<br />买家、商家与平台可以围绕同一笔订单协商。
        </p>
        <ol>
          <li>
            <span>01</span>
            <div>
              <b>描述问题</b>
              <p>关联订单，说明问题和期望的处理方式。</p>
            </div>
          </li>
          <li>
            <span>02</span>
            <div>
              <b>沟通处理</b>
              <p>商家回复、平台协调，记录每次服务进展。</p>
            </div>
          </li>
          <li>
            <span>03</span>
            <div>
              <b>确认解决</b>
              <p>商家提交解决方案，买家确认后关闭工单。</p>
            </div>
          </li>
        </ol>
      </div>
    </section>
  </div>
  <Modal
    v-if="createOpen"
    title="新建服务工单"
    :busy="createLoading"
    @close="createOpen = false"
    ><form id="create-support" @submit.prevent="createTicket">
      <p class="create-intro">
        选择需要帮助的订单，把问题告诉商家。涉及退款时，请同时在订单页提交退款申请。
      </p>
      <div v-if="createError" class="inline-error" role="alert">
        {{ createError }}
      </div>
      <div v-if="orderError" class="inline-error">
        {{ orderError }}
        <button type="button" @click="loadOrders">重新加载订单</button>
      </div>
      <label class="field"
        ><span>关联订单</span
        ><select v-model="form.orderId" required :disabled="orderLoading">
          <option value="">
            {{ orderLoading ? "正在加载订单…" : "请选择需要帮助的订单" }}
          </option>
          <option
            v-for="order in orders"
            :key="order.id"
            :value="String(order.id)"
          >
            {{ order.orderNo }} · {{ order.merchantName }} ·
            {{ orderLabels[order.status] }}
          </option>
        </select></label
      >
      <p
        v-if="!orderLoading && !orderError && !orders.length"
        class="inline-note"
      >
        你还没有订单，下单后即可针对订单发起咨询。
      </p>
      <label class="field"
        ><span>问题类型</span
        ><select v-model="form.category">
          <option v-for="(label, key) in categories" :key="key" :value="key">
            {{ label }}
          </option>
        </select></label
      ><label class="field"
        ><span>工单主题</span
        ><input
          v-model="form.subject"
          required
          minlength="3"
          maxlength="120"
          placeholder="一句话说明遇到的问题（至少 3 字）" /></label
      ><label class="field"
        ><span>问题描述</span
        ><textarea
          v-model="form.content"
          required
          minlength="3"
          maxlength="2000"
          placeholder="请说明问题发生的情况、相关商品及期望的解决方式（至少 3 字）"
        ></textarea
        ><small class="muted">{{ form.content.length }} / 2000</small></label
      >
    </form>
    <template #footer
      ><button
        class="btn btn-ghost"
        :disabled="createLoading"
        @click="createOpen = false"
      >
        取消</button
      ><button
        class="btn"
        form="create-support"
        :disabled="createLoading || orderLoading || !orders.length"
      >
        {{ createLoading ? "正在提交…" : "提交工单" }}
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
.support-counters {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
  margin: 26px 0 18px;
}
.support-counters button {
  text-align: left;
  padding: 18px 22px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: white;
  position: relative;
}
.support-counters button:hover,
.support-counters button.active {
  border-color: #a8bc9c;
  background: #f3f7ee;
}
.support-counters span {
  display: block;
  color: #84917a;
  font-size: 12px;
}
.support-counters strong {
  display: block;
  font-size: 29px;
  font-weight: 550;
  line-height: 1.5;
}
.support-counters i {
  position: absolute;
  right: 22px;
  top: 24px;
  width: 8px;
  height: 8px;
  background: #b2baac;
  border-radius: 50%;
}
.support-counters i.OPEN {
  background: #c7a060;
}
.support-counters i.PROCESSING {
  background: #6d9176;
}
.support-counters i.RESOLVED {
  background: #8d9ab4;
}
.support-explainer {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
  font-size: 11px;
  color: #87947c;
  margin-bottom: 21px;
}
.support-explainer > span {
  margin-left: auto;
  font-size: 10px;
}
.support-layout {
  display: grid;
  grid-template-columns: minmax(280px, 340px) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}
.ticket-panel,
.conversation-panel {
  border: 1px solid var(--line);
  border-radius: 13px;
  overflow: hidden;
  background: white;
  min-width: 0;
}
.ticket-tools {
  padding: 18px;
  border-bottom: 1px solid var(--line);
  background: #fbfcf9;
  display: grid;
  gap: 10px;
}
.ticket-tools input,
.ticket-tools select {
  font-size: 12px;
  padding: 9px 11px;
  border-radius: 7px;
}
.search-field {
  position: relative;
}
.search-field > svg {
  position: absolute;
  top: 12px;
  left: 11px;
  color: #8c9a82;
}
.search-field > input {
  padding-left: 35px;
}
.ticket-list {
  max-height: 770px;
  overflow-y: auto;
}
.ticket-card {
  display: block;
  text-align: left;
  width: 100%;
  padding: 20px;
  border-bottom: 1px solid var(--line);
  border-left: 3px solid transparent;
}
.ticket-card:last-child {
  border-bottom: none;
}
.ticket-card:hover {
  background: #f8faf4;
}
.ticket-card.selected {
  background: #f0f5e9;
  border-left-color: #658456;
}
.ticket-card-top {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  align-items: center;
  margin-bottom: 11px;
}
.category-label {
  font-size: 10px;
  color: #8e9c81;
}
.ticket-status {
  display: inline-block;
  padding: 3px 9px;
  font-size: 10px;
  border-radius: 20px;
  background: #f1f3ed;
  color: #929c87;
  white-space: nowrap;
  align-self: flex-start;
}
.ticket-status.OPEN {
  background: #fbf0da;
  color: #a48649;
}
.ticket-status.PROCESSING {
  background: #e8f0e2;
  color: #678153;
}
.ticket-status.RESOLVED {
  background: #edf0f6;
  color: #7a89a3;
}
.ticket-card h2 {
  font-size: 14px;
  line-height: 1.7;
  overflow-wrap: anywhere;
  margin-bottom: 10px;
}
.ticket-store {
  display: flex;
  gap: 6px;
  align-items: center;
  font-size: 11px;
  color: #7d8e70;
}
.ticket-order {
  font-size: 10px;
  color: #9ba58f;
  margin-top: 4px;
  overflow-wrap: anywhere;
}
.ticket-card footer {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 10px;
  color: #a0aa96;
  margin-top: 13px;
}
.ticket-empty {
  padding: 48px 20px;
  text-align: center;
  color: #9ba98e;
}
.ticket-empty > svg {
  margin: 0 auto 18px;
}
.ticket-empty h3 {
  font-size: 15px;
  color: #6b805d;
}
.ticket-empty p {
  font-size: 12px;
  margin: 10px 0 20px;
}
.conversation-panel {
  min-height: 650px;
}
.conversation-heading {
  display: flex;
  justify-content: space-between;
  gap: 14px;
  padding: 25px 25px 18px;
}
.conversation-kicker {
  font-size: 10px;
  color: #99a58d;
  margin-bottom: 7px;
}
.conversation-heading h2 {
  font-size: 18px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.conversation-heading > div {
  min-width: 0;
}
.conversation-order {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 10px;
  margin: 0 25px;
  padding: 12px 14px;
  border-radius: 7px;
  background: #f3f6ed;
  font-size: 11px;
  color: #849373;
}
.conversation-order > span,
.conversation-order > a {
  display: flex;
  gap: 6px;
  align-items: center;
  overflow-wrap: anywhere;
}
.conversation-order > a {
  color: #62834c;
}
.participants {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
  padding: 13px 25px 18px;
  font-size: 10px;
  color: #a1ab95;
  border-bottom: 1px solid var(--line);
}
.conversation-messages {
  height: 365px;
  overflow-y: auto;
  padding: 25px;
  display: flex;
  flex-direction: column;
  gap: 25px;
  background: #fbfcf9;
}
.support-message {
  display: flex;
  gap: 10px;
  max-width: 95%;
}
.sender-avatar {
  display: grid;
  place-items: center;
  height: 31px;
  width: 31px;
  background: #e9efdf;
  color: #778b65;
  font-size: 12px;
  border-radius: 9px;
  flex-shrink: 0;
}
.message-body {
  min-width: 0;
}
.sender-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 10px;
  color: #9ba791;
  margin-bottom: 7px;
}
.sender-meta b {
  font-weight: 500;
  color: #798c68;
}
.sender-meta > span {
  font-size: 9px;
  border: 1px solid #e1e8d9;
  padding: 0 4px;
  border-radius: 3px;
}
.sender-meta > time {
  margin-left: 4px;
  font-size: 9px;
}
.message-bubble {
  display: inline-block;
  padding: 12px 15px;
  background: white;
  border: 1px solid #e7ebdf;
  border-radius: 0 11px 11px 11px;
  font-size: 12px;
  line-height: 1.9;
  color: #75866a;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.support-message.mine {
  align-self: flex-end;
  flex-direction: row-reverse;
}
.mine .sender-meta {
  justify-content: flex-end;
}
.mine .message-body {
  text-align: right;
}
.mine .message-bubble {
  text-align: left;
  background: #edf3e4;
  border-color: #dee8d3;
  border-radius: 11px 0 11px 11px;
}
.platform .sender-avatar {
  background: #e7ecf2;
  color: #778aa0;
}
.platform .sender-meta > span {
  color: #758ca7;
  border-color: #d8e2ec;
}
.conversation-bottom {
  padding: 20px 25px;
  border-top: 1px solid var(--line);
}
.reply-form textarea {
  min-height: 95px;
  font-size: 12px;
  background: #fcfdf9;
}
.reply-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
}
.reply-footer > small {
  color: #a0aa93;
  font-size: 10px;
}
.status-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  border-top: 1px solid var(--line);
  margin-top: 20px;
  padding-top: 17px;
}
.status-actions > span {
  font-size: 10px;
  color: #9ca890;
  margin-right: 4px;
}
.status-actions > .btn {
  font-size: 10px;
  padding: 7px 10px;
}
.resolution-note {
  padding: 10px 12px;
  font-size: 11px;
  color: #85916f;
  background: #f3f5ea;
  border-radius: 6px;
  margin-bottom: 15px;
}
.closed-note {
  display: flex;
  gap: 11px;
  color: #819271;
  padding: 13px 0;
}
.closed-note strong {
  font-size: 13px;
}
.closed-note p {
  font-size: 11px;
  color: #98a38d;
  margin-top: 5px;
}
.service-welcome {
  padding: 52px 30px;
  text-align: center;
}
.welcome-icon {
  display: grid;
  place-items: center;
  width: 83px;
  height: 83px;
  border-radius: 24px;
  background: #eef3e6;
  color: #82986c;
  margin: 0 auto 24px;
}
.service-welcome .eyebrow {
  font-size: 9px;
  letter-spacing: 1.7px;
  color: #a3ad94;
}
.service-welcome h2 {
  font-size: 21px;
  margin: 13px 0;
}
.service-welcome > p {
  font-size: 12px;
  line-height: 1.9;
  color: #94a085;
}
.service-welcome ol {
  list-style: none;
  text-align: left;
  padding: 0;
  margin: 36px auto 0;
  max-width: 340px;
  display: grid;
  gap: 24px;
}
.service-welcome li {
  display: flex;
  gap: 18px;
}
.service-welcome li > span {
  font-size: 20px;
  color: #b9c7aa;
  line-height: 1.3;
}
.service-welcome li b {
  font-size: 13px;
  font-weight: 500;
}
.service-welcome li p {
  font-size: 11px;
  color: #9ba68e;
  margin-top: 4px;
}
.back-to-list {
  display: none;
}
.create-intro {
  font-size: 12px;
  line-height: 1.9;
  color: #89997a;
  margin-bottom: 20px;
}
.inline-error button {
  text-decoration: underline;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  border: 0;
}
@media (max-width: 1100px) {
  .support-layout {
    grid-template-columns: 280px minmax(0, 1fr);
    gap: 14px;
  }
  .conversation-heading,
  .conversation-messages,
  .conversation-bottom {
    padding: 20px;
  }
  .conversation-order {
    margin: 0 20px;
  }
  .participants {
    padding-left: 20px;
    padding-right: 20px;
  }
}
@media (max-width: 900px) {
  .support-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .support-layout:not(.has-selection) .conversation-panel {
    display: none;
  }
  .support-layout.has-selection .ticket-panel {
    display: none;
  }
  .back-to-list {
    display: flex;
    gap: 8px;
    align-items: center;
    font-size: 12px;
    color: #7a9067;
    padding: 17px 20px 0;
  }
  .ticket-list {
    max-height: none;
  }
  .conversation-messages {
    height: 400px;
  }
  .support-explainer > span {
    width: 100%;
    margin-left: 22px;
  }
}
@media (max-width: 620px) {
  .support-counters {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }
  .support-counters button {
    padding: 14px 18px;
  }
  .support-counters strong {
    font-size: 25px;
  }
  .support-counters i {
    top: 20px;
    right: 18px;
  }
  .support-counters span {
    font-size: 11px;
  }
  .support-explainer {
    align-items: flex-start;
    font-size: 10px;
  }
  .support-explainer > svg {
    flex-shrink: 0;
    margin-top: 2px;
  }
  .conversation-heading,
  .conversation-messages,
  .conversation-bottom {
    padding: 18px 15px;
  }
  .conversation-heading h2 {
    font-size: 16px;
  }
  .conversation-heading {
    flex-wrap: wrap;
    gap: 8px;
  }
  .conversation-heading .ticket-status {
    margin-left: auto;
  }
  .conversation-order {
    margin: 0 15px;
    font-size: 10px;
  }
  .participants {
    padding: 12px 15px;
    font-size: 9px;
  }
  .conversation-messages {
    height: 365px;
    gap: 20px;
  }
  .support-message {
    max-width: 100%;
    gap: 8px;
  }
  .sender-meta {
    gap: 4px;
  }
  .sender-meta time {
    width: 100%;
    margin-left: 0;
  }
  .mine .sender-meta time {
    text-align: right;
  }
  .sender-avatar {
    width: 27px;
    height: 27px;
    font-size: 11px;
  }
  .message-bubble {
    padding: 10px 12px;
    font-size: 11px;
  }
  .reply-form textarea {
    font-size: 11px;
  }
  .heading-actions {
    width: 100%;
    justify-content: flex-end;
  }
  .status-actions > span {
    width: 100%;
  }
  .support-explainer > span {
    margin-left: 0;
  }
}
</style>
