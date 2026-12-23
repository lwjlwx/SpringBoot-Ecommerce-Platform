<script setup>
import { computed, ref, watch, onMounted, onUnmounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  state,
  logout,
  resolveConfirm,
  refreshNotifications,
  serviceRoute,
} from "./store";
import Icon from "./components/Icon.vue";
import Modal from "./components/Modal.vue";
const route = useRoute(),
  router = useRouter(),
  search = ref(""),
  menuOpen = ref(false);
const workspace = computed(
  () => route.path.startsWith("/admin") || route.path.startsWith("/merchant"),
);
const roleText = computed(
  () =>
    ({ BUYER: "买家", MERCHANT: "商家", ADMIN: "管理员" })[state.user?.role],
);
const menus = computed(() =>
  state.user?.role === "ADMIN"
    ? [
        ["/admin", "chart", "数据概览"],
        ["/admin/products", "box", "商品审核"],
        ["/admin/orders", "file", "订单管理"],
        ["/admin/support", "mail", "售后服务台"],
        ["/admin/notifications", "bell", "消息中心"],
        ["/admin/users", "users", "用户管理"],
        ["/admin/categories", "grid", "商品分类"],
        ["/admin/announcements", "bell", "平台公告"],
        ["/admin/coupons", "ticket", "营销优惠券"],
        ["/admin/audit", "shield", "操作日志"],
      ]
    : [
        ["/merchant", "chart", "经营概览"],
        ["/merchant/products", "box", "我的商品"],
        ["/merchant/orders", "file", "订单与售后"],
        ["/merchant/support", "mail", "售后服务台"],
        ["/merchant/notifications", "bell", "消息中心"],
      ],
);
async function signOut() {
  await logout();
  menuOpen.value = false;
  router.push("/");
}
function doSearch() {
  router.push({
    path: "/products",
    query: search.value.trim() ? { q: search.value.trim() } : {},
  });
  menuOpen.value = false;
}
const portal = computed(() =>
  state.user?.role === "ADMIN" ? "/admin" : "/merchant",
);
const notificationsPath = computed(() => serviceRoute("notifications"));
const supportPath = computed(() => serviceRoute("support"));
let notificationTimer;
function refreshVisibleNotifications() {
  if (state.user && document.visibilityState === "visible")
    refreshNotifications();
}
watch(
  () => state.user?.id,
  () => {
    clearInterval(notificationTimer);
    notificationTimer = undefined;
    if (state.user) {
      refreshNotifications();
      notificationTimer = setInterval(refreshVisibleNotifications, 30000);
    }
  },
  { immediate: true },
);
watch(
  () => route.fullPath,
  () => {
    menuOpen.value = false;
    refreshVisibleNotifications();
  },
);
onMounted(() =>
  document.addEventListener("visibilitychange", refreshVisibleNotifications),
);
onUnmounted(() => {
  clearInterval(notificationTimer);
  document.removeEventListener("visibilitychange", refreshVisibleNotifications);
});
</script>
<template>
  <div v-if="!workspace" class="announcement-strip">
    <span>YUNJI SELECTION · 为美好日常而来</span
    ><RouterLink to="/announcements">查看商城公告 <span>↗</span></RouterLink>
  </div>
  <div class="app-shell" :class="{ 'workspace-shell': workspace }">
    <aside v-if="workspace" class="sidebar">
      <RouterLink to="/" class="brand brand-light"
        ><span class="brand-mark">云</span>
        <div>云集<span>YUNJI COMMERCE</span></div></RouterLink
      >
      <div class="sidebar-label">
        {{ state.user?.role === "ADMIN" ? "平台管理中心" : "商家工作台" }}
      </div>
      <nav>
        <RouterLink
          v-for="item in menus"
          :key="item[0]"
          :to="item[0]"
          :class="{ active: route.path === item[0] }"
          ><Icon :name="item[1]" />{{ item[2]
          }}<span v-if="route.path === item[0]" class="nav-dot"></span
        ></RouterLink>
      </nav>
      <div class="sidebar-bottom">
        <span class="status-dot"></span> 云集商家服务<small
          >让每一份好物，被更多人看见</small
        ><RouterLink to="/"
          >返回商城 <Icon name="arrow" :size="16"
        /></RouterLink>
      </div>
    </aside>
    <div class="main-shell">
      <header class="main-header" :class="{ 'work-header': workspace }">
        <RouterLink v-if="!workspace" to="/" class="brand"
          ><span class="brand-mark">云</span>
          <div>云集<span>YUNJI</span></div></RouterLink
        >
        <div v-if="workspace" class="work-breadcrumb">
          工作台 <span>/</span>
          {{ menus.find((m) => m[0] === route.path)?.[2] || "账户设置" }}
        </div>
        <nav v-if="!workspace" class="main-nav">
          <RouterLink to="/" :class="{ active: route.path === '/' }"
            >首页</RouterLink
          ><RouterLink to="/products" active-class="active">全部好物</RouterLink
          ><RouterLink to="/coupons" active-class="active"
            >领券中心<span class="tiny-dot"></span
          ></RouterLink>
        </nav>
        <form
          v-if="!workspace"
          class="header-search"
          @submit.prevent="doSearch"
        >
          <Icon name="search" :size="18" /><input
            v-model="search"
            placeholder="搜索你心动的好物"
            aria-label="搜索商品"
          /><button type="submit" aria-label="搜索"><span>↵</span></button>
        </form>
        <div class="header-actions">
          <RouterLink
            v-if="state.user"
            :to="notificationsPath"
            class="icon-button notification-button"
            :aria-label="`消息中心${state.unreadCount ? `，${state.unreadCount} 条未读` : ''}`"
            title="消息中心"
            ><Icon name="bell" /><span
              v-if="state.unreadCount"
              class="notification-badge"
              >{{ state.unreadCount > 99 ? "99+" : state.unreadCount }}</span
            ></RouterLink
          >
          <RouterLink
            v-if="!workspace && state.user?.role === 'BUYER'"
            to="/favorites"
            class="icon-button desktop-only"
            aria-label="我的收藏"
            ><Icon name="heart"
          /></RouterLink>
          <RouterLink
            v-if="!workspace && (!state.user || state.user.role === 'BUYER')"
            to="/cart"
            class="icon-button cart-button"
            aria-label="购物袋"
            ><Icon name="cart" /><span
              v-if="state.cartCount"
              class="cart-count"
              >{{ state.cartCount > 99 ? "99+" : state.cartCount }}</span
            ></RouterLink
          >
          <RouterLink v-if="!state.user" to="/login" class="btn btn-small"
            >登录 / 注册</RouterLink
          >
          <div v-else class="account-wrap">
            <button class="account-button" @click="menuOpen = !menuOpen">
              <span class="avatar">{{
                state.user.nickname?.slice(0, 1) || "云"
              }}</span
              ><span class="account-name"
                >{{ state.user.nickname }}<small>{{ roleText }}</small></span
              ><span>⌄</span>
            </button>
            <div v-if="menuOpen" class="account-menu">
              <RouterLink
                v-if="state.user.role !== 'BUYER'"
                :to="portal"
                @click="menuOpen = false"
                >进入{{ roleText }}工作台</RouterLink
              ><template v-else
                ><RouterLink to="/orders" @click="menuOpen = false"
                  >我的订单</RouterLink
                ><RouterLink to="/addresses" @click="menuOpen = false"
                  >收货地址</RouterLink
                ><RouterLink to="/favorites" @click="menuOpen = false"
                  >我的收藏</RouterLink
                ><RouterLink to="/coupons" @click="menuOpen = false"
                  >我的优惠券</RouterLink
                ></template
              ><RouterLink :to="notificationsPath" @click="menuOpen = false"
                >消息中心<span v-if="state.unreadCount">
                  · {{ state.unreadCount }} 条未读</span
                ></RouterLink
              ><RouterLink :to="supportPath" @click="menuOpen = false"
                >售后服务台</RouterLink
              ><RouterLink to="/profile" @click="menuOpen = false"
                >账户设置</RouterLink
              ><button @click="signOut">退出登录</button>
            </div>
          </div>
        </div>
      </header>
      <main :class="workspace ? 'workspace-main' : 'shop-main'">
        <RouterView :key="route.path" />
      </main>
      <footer v-if="!workspace && route.path !== '/login'" class="site-footer">
        <div class="footer-top">
          <div>
            <RouterLink to="/" class="brand"
              ><span class="brand-mark">云</span>
              <div>云集<span>YUNJI</span></div></RouterLink
            >
            <p>让日常，多一点喜欢。</p>
          </div>
          <div>
            <b>发现云集</b><RouterLink to="/products">全部好物</RouterLink
            ><RouterLink to="/coupons">领券中心</RouterLink
            ><RouterLink to="/announcements">商城公告</RouterLink>
          </div>
          <div>
            <b>我的服务</b><RouterLink to="/orders">订单与售后</RouterLink
            ><RouterLink :to="supportPath">售后服务台</RouterLink
            ><RouterLink to="/addresses">收货地址</RouterLink
            ><RouterLink to="/profile">账户设置</RouterLink>
          </div>
          <div class="footer-note">
            <b>好的设计，融入每一天。</b>
            <p>精选生活好物 · 用心连接每一种热爱</p>
            <span>YUNJI · EVERYDAY, BETTER.</span>
          </div>
        </div>
        <div class="footer-bottom">
          <span>© 2026 云集商城 · 毕业设计演示系统</span
          ><span>支付与物流为本地模拟 · 不发生真实资金交易</span>
        </div>
      </footer>
    </div>
  </div>
  <div class="toast-stack" aria-live="polite">
    <div
      v-for="item in state.toasts"
      :key="item.id"
      class="toast"
      :class="item.type"
    >
      <Icon :name="item.type === 'error' ? 'close' : 'check'" :size="18" />{{
        item.message
      }}
    </div>
  </div>
  <Modal
    v-if="state.confirm"
    :title="state.confirm.title"
    @close="resolveConfirm(false)"
    ><p class="confirm-message">{{ state.confirm.message }}</p>
    <template #footer
      ><button class="btn btn-ghost" @click="resolveConfirm(false)">
        暂不操作</button
      ><button
        class="btn"
        :class="{ 'btn-danger': state.confirm.danger }"
        @click="resolveConfirm(true)"
      >
        确认
      </button></template
    ></Modal
  >
</template>
<style scoped>
.sidebar {
  overflow-y: auto;
}
.sidebar > .brand,
.sidebar-label,
.sidebar nav,
.sidebar-bottom {
  flex-shrink: 0;
}
.notification-button {
  position: relative;
  flex-shrink: 0;
}
.notification-badge {
  position: absolute;
  top: 0;
  right: -3px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-radius: 10px;
  color: white;
  background: #b87048;
  font-size: 10px;
  line-height: 17px;
  text-align: center;
  border: 1px solid white;
}
@media (max-width: 480px) {
  .notification-button {
    width: 31px;
  }
}
</style>
