import { reactive } from "vue";
import { api, post } from "./api";
export const state = reactive({
  user: null,
  ready: false,
  cartCount: 0,
  unreadCount: 0,
  toasts: [],
  confirm: null,
});
let initializing;
let notificationRequest;
export function serviceRoute(section, role = state.user?.role) {
  return `${role === "ADMIN" ? "/admin" : role === "MERCHANT" ? "/merchant" : ""}/${section}`;
}
export async function refreshNotifications() {
  const token = localStorage.getItem("yunji-token");
  if (!state.user || !token) {
    state.unreadCount = 0;
    return;
  }
  if (notificationRequest?.token === token) return notificationRequest.promise;
  const request = { token };
  request.promise = (async () => {
    try {
      const data = await api("/notifications?unreadOnly=true");
      if (state.user && localStorage.getItem("yunji-token") === token)
        state.unreadCount = Number(data.unreadCount || 0);
    } catch {
      // The message center displays request errors; the header keeps its last count.
    } finally {
      if (notificationRequest === request) notificationRequest = null;
    }
  })();
  notificationRequest = request;
  return request.promise;
}
export function toast(message, type = "success") {
  const id = Date.now() + Math.random();
  state.toasts.push({ id, message, type });
  setTimeout(() => {
    state.toasts = state.toasts.filter((t) => t.id !== id);
  }, 4500);
}
export async function initSession() {
  if (state.ready) return;
  if (initializing) return initializing;
  initializing = (async () => {
    if (localStorage.getItem("yunji-token")) {
      try {
        state.user = await api("/auth/me");
      } catch {
        localStorage.removeItem("yunji-token");
      }
    }
    state.ready = true;
    if (state.user?.role === "BUYER") await refreshCart();
  })();
  return initializing;
}
export async function refreshCart() {
  if (state.user?.role !== "BUYER") {
    state.cartCount = 0;
    return;
  }
  try {
    const cart = await api("/cart");
    state.cartCount = cart.reduce((n, i) => n + i.quantity, 0);
  } catch {
    state.cartCount = 0;
  }
}
export function setSession(result) {
  localStorage.setItem("yunji-token", result.token);
  state.user = result.user;
  state.ready = true;
  state.unreadCount = 0;
  refreshCart();
  refreshNotifications();
}
export async function logout() {
  try {
    await post("/auth/logout");
  } catch {
    /* local session still clears */
  }
  localStorage.removeItem("yunji-token");
  state.user = null;
  state.cartCount = 0;
  state.unreadCount = 0;
}
export function askConfirm(message, title = "请确认操作", danger = false) {
  return new Promise((resolve) => {
    state.confirm = { message, title, danger, resolve };
  });
}
export function resolveConfirm(answer) {
  state.confirm?.resolve(answer);
  state.confirm = null;
}
window.addEventListener("yunji-session-expired", () => {
  state.user = null;
  state.cartCount = 0;
  state.unreadCount = 0;
});
