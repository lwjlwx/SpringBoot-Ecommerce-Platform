<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { api, post, dateTime } from "../api";
import { state, toast, serviceRoute, refreshNotifications } from "../store";
import Icon from "../components/Icon.vue";
import LoadState from "../components/LoadState.vue";

const router = useRouter();
const items = ref([]),
  loading = ref(true),
  error = ref("");
const unreadOnly = ref(false),
  busy = ref(false),
  pending = ref(null);
const unreadCount = computed(() => state.unreadCount);
let sequence = 0;
async function load() {
  const request = ++sequence;
  const userId = state.user?.id;
  loading.value = true;
  error.value = "";
  try {
    const data = await api(`/notifications?unreadOnly=${unreadOnly.value}`);
    if (request !== sequence || userId !== state.user?.id) return;
    items.value = data.items || [];
    state.unreadCount = Number(data.unreadCount || 0);
  } catch (e) {
    if (request === sequence && userId === state.user?.id)
      error.value = e.message;
  } finally {
    if (request === sequence && userId === state.user?.id)
      loading.value = false;
  }
}
async function markRead(item, navigate = false) {
  if (pending.value !== null || busy.value) return;
  pending.value = item.id;
  try {
    if (!item.read) {
      await post(`/notifications/${item.id}/read`);
      item.read = true;
      await refreshNotifications();
      if (unreadOnly.value)
        items.value = items.value.filter((n) => n.id !== item.id);
    }
    if (navigate && item.ticketId)
      router.push({
        path: serviceRoute("support"),
        query: { ticket: item.ticketId },
      });
    else if (navigate && item.orderId)
      router.push({
        path: serviceRoute("orders"),
        query: { order: item.orderId },
      });
  } catch (e) {
    toast(e.message, "error");
  } finally {
    pending.value = null;
  }
}
async function markAll() {
  busy.value = true;
  try {
    await post("/notifications/read-all");
    toast("全部消息已标为已读");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
watch(unreadOnly, load);
onMounted(load);
onUnmounted(() => ++sequence);
</script>

<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">STAY IN THE LOOP</div>
      <h1>消息中心</h1>
      <p>订单进展、售后回复，与你有关的消息都在这里。</p>
    </div>
    <RouterLink :to="serviceRoute('support')" class="btn btn-ghost btn-small"
      ><Icon name="mail" :size="16" />售后服务台</RouterLink
    >
  </div>
  <div class="notification-summary">
    <span class="summary-icon"><Icon name="bell" :size="25" /></span>
    <div>
      <strong>{{
        unreadCount ? `${unreadCount} 条未读消息` : "你的消息已全部读完"
      }}</strong>
      <p>由实际订单和服务操作产生，点击消息即可继续处理。</p>
    </div>
    <button
      class="btn btn-small"
      :disabled="!unreadCount || busy || pending !== null"
      @click="markAll"
    >
      {{ busy ? "正在更新…" : "全部标为已读" }}
    </button>
  </div>
  <div class="toolbar notification-toolbar">
    <div class="tabs">
      <button :class="{ active: !unreadOnly }" @click="unreadOnly = false">
        全部消息</button
      ><button :class="{ active: unreadOnly }" @click="unreadOnly = true">
        仅看未读 <span v-if="unreadCount">{{ unreadCount }}</span>
      </button>
    </div>
    <button
      class="btn btn-ghost btn-small"
      :disabled="loading || busy"
      @click="load"
    >
      刷新消息
    </button>
  </div>
  <LoadState :loading="loading" :error="error" @retry="load">
    <div v-if="!items.length" class="notification-empty">
      <Icon name="check" :size="36" />
      <h2>{{ unreadOnly ? "暂时没有未读消息" : "暂时没有消息" }}</h2>
      <p>
        {{
          unreadOnly
            ? "有新的交易或服务进展时，消息会出现在这里。"
            : "下单、发货和售后回复等操作会触发通知。"
        }}
      </p>
      <RouterLink :to="serviceRoute('orders')" class="btn btn-ghost btn-small"
        >查看订单</RouterLink
      >
    </div>
    <div v-else class="notification-list">
      <article
        v-for="item in items"
        :key="item.id"
        class="notification-card"
        :class="{ unread: !item.read }"
      >
        <span class="message-icon"
          ><Icon :name="item.ticketId ? 'mail' : 'file'" :size="21"
        /></span>
        <div class="message-copy">
          <div class="message-title">
            <h2>{{ item.title }}</h2>
            <span v-if="!item.read" class="unread-label">未读</span>
          </div>
          <p>{{ item.content }}</p>
          <time>{{ dateTime(item.createdAt) }}</time>
        </div>
        <div class="message-actions">
          <button
            v-if="item.orderId || item.ticketId"
            class="btn btn-ghost btn-small"
            :disabled="busy || pending !== null"
            @click="markRead(item, true)"
          >
            {{ item.ticketId ? "查看工单" : "查看订单" }}
            <Icon name="arrow" :size="14" /></button
          ><button
            v-if="!item.read"
            class="read-button"
            :disabled="busy || pending !== null"
            @click="markRead(item)"
          >
            {{ pending === item.id ? "正在更新…" : "标为已读" }}</button
          ><span v-else class="read-label"
            ><Icon name="check" :size="13" />已读</span
          >
        </div>
      </article>
    </div>
    <p v-if="items.length" class="list-caption">
      显示最近 200 条{{ unreadOnly ? "未读" : "" }}消息
    </p>
  </LoadState>
</template>

<style scoped>
.notification-summary {
  display: flex;
  align-items: center;
  gap: 18px;
  background: #eef3e8;
  border: 1px solid #e1e9d8;
  border-radius: 14px;
  padding: 24px 28px;
  margin: 28px 0;
}
.summary-icon {
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  background: white;
  border-radius: 14px;
  color: #5a7950;
  flex-shrink: 0;
}
.notification-summary strong {
  font-size: 18px;
}
.notification-summary p {
  color: #76846d;
  font-size: 12px;
  margin-top: 5px;
}
.notification-summary > .btn {
  margin-left: auto;
  flex-shrink: 0;
}
.notification-toolbar {
  margin-bottom: 20px;
}
.notification-list {
  display: grid;
  gap: 12px;
}
.notification-card {
  display: flex;
  align-items: flex-start;
  gap: 17px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: white;
  padding: 23px 25px;
}
.notification-card.unread {
  border-color: #ceddc4;
  box-shadow: inset 3px 0 #6d8c5b;
}
.message-icon {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  background: #f2f5ed;
  color: #6b805e;
  border-radius: 11px;
  flex-shrink: 0;
}
.message-copy {
  flex: 1;
  min-width: 0;
}
.message-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.message-title h2 {
  font-size: 15px;
  overflow-wrap: anywhere;
}
.unread-label {
  font-size: 10px;
  color: #6e8558;
  background: #edf3e5;
  padding: 1px 7px;
  border-radius: 20px;
}
.message-copy p {
  font-size: 13px;
  line-height: 1.8;
  color: #788471;
  margin-top: 8px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.message-copy time {
  display: block;
  color: #9aa391;
  font-size: 11px;
  margin-top: 11px;
}
.message-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  align-items: center;
  flex-shrink: 0;
  padding-top: 3px;
}
.read-button,
.read-label {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #829274;
  font-size: 11px;
}
.read-button:hover {
  text-decoration: underline;
}
.notification-empty {
  text-align: center;
  padding: 65px 20px;
  background: white;
  border: 1px dashed #d9e2d1;
  border-radius: 14px;
  color: #7a8e6b;
}
.notification-empty > svg {
  margin: 0 auto 16px;
}
.notification-empty h2 {
  font-size: 21px;
  color: var(--ink);
}
.notification-empty p {
  margin: 11px 0 22px;
  font-size: 13px;
}
.list-caption {
  text-align: center;
  font-size: 11px;
  color: #9ba68e;
  margin: 20px 0;
}
@media (max-width: 620px) {
  .notification-summary {
    padding: 20px;
    gap: 13px;
    flex-wrap: wrap;
  }
  .notification-summary > div {
    flex: 1;
  }
  .notification-summary > .btn {
    margin-left: 0;
    width: 100%;
  }
  .notification-summary strong {
    font-size: 15px;
  }
  .summary-icon {
    width: 42px;
    height: 42px;
  }
  .notification-card {
    padding: 18px 16px;
    gap: 12px;
    flex-wrap: wrap;
  }
  .message-icon {
    width: 32px;
    height: 32px;
  }
  .message-actions {
    flex-direction: row;
    width: 100%;
    padding-left: 44px;
    justify-content: flex-end;
  }
  .message-title h2 {
    font-size: 14px;
  }
  .message-copy p {
    font-size: 12px;
  }
}
</style>
