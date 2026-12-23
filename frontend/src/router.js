import { createRouter, createWebHashHistory } from "vue-router";
import { initSession, state, toast } from "./store";
const routes = [
  { path: "/", component: () => import("./views/Home.vue") },
  { path: "/products", component: () => import("./views/Catalog.vue") },
  { path: "/shops/:id", component: () => import("./views/Catalog.vue") },
  {
    path: "/products/:id",
    component: () => import("./views/ProductDetail.vue"),
  },
  { path: "/login", component: () => import("./views/Login.vue") },
  {
    path: "/announcements",
    component: () => import("./views/Announcements.vue"),
  },
  {
    path: "/cart",
    component: () => import("./views/Cart.vue"),
    meta: { role: "BUYER" },
  },
  {
    path: "/orders",
    component: () => import("./views/Orders.vue"),
    meta: { role: "BUYER" },
    props: { role: "BUYER" },
  },
  {
    path: "/favorites",
    component: () => import("./views/Favorites.vue"),
    meta: { role: "BUYER" },
  },
  {
    path: "/coupons",
    component: () => import("./views/Coupons.vue"),
    meta: { role: "BUYER" },
  },
  {
    path: "/addresses",
    component: () => import("./views/Addresses.vue"),
    meta: { role: "BUYER" },
  },
  {
    path: "/profile",
    component: () => import("./views/Profile.vue"),
    meta: { auth: true },
  },
  ...["", "/merchant", "/admin"].flatMap((prefix) => [
    {
      path: `${prefix}/notifications`,
      component: () => import("./views/Notifications.vue"),
      meta: prefix
        ? { role: prefix === "/admin" ? "ADMIN" : "MERCHANT" }
        : { auth: true },
    },
    {
      path: `${prefix}/support`,
      component: () => import("./views/Support.vue"),
      meta: prefix
        ? { role: prefix === "/admin" ? "ADMIN" : "MERCHANT" }
        : { auth: true },
    },
  ]),
  {
    path: "/merchant",
    component: () => import("./views/Dashboard.vue"),
    meta: { role: "MERCHANT" },
    props: { role: "MERCHANT" },
  },
  {
    path: "/merchant/products",
    component: () => import("./views/ManageProducts.vue"),
    meta: { role: "MERCHANT" },
    props: { role: "MERCHANT" },
  },
  {
    path: "/merchant/orders",
    component: () => import("./views/Orders.vue"),
    meta: { role: "MERCHANT" },
    props: { role: "MERCHANT" },
  },
  {
    path: "/admin",
    component: () => import("./views/Dashboard.vue"),
    meta: { role: "ADMIN" },
    props: { role: "ADMIN" },
  },
  {
    path: "/admin/products",
    component: () => import("./views/ManageProducts.vue"),
    meta: { role: "ADMIN" },
    props: { role: "ADMIN" },
  },
  {
    path: "/admin/orders",
    component: () => import("./views/Orders.vue"),
    meta: { role: "ADMIN" },
    props: { role: "ADMIN" },
  },
  {
    path: "/admin/users",
    component: () => import("./views/AdminUsers.vue"),
    meta: { role: "ADMIN" },
  },
  {
    path: "/admin/:section(categories|announcements|coupons|audit)",
    component: () => import("./views/AdminContent.vue"),
    meta: { role: "ADMIN" },
  },
  { path: "/:pathMatch(.*)*", redirect: "/" },
];
const router = createRouter({
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
});
router.beforeEach(async (to) => {
  await initSession();
  if ((to.meta.role || to.meta.auth) && !state.user)
    return { path: "/login", query: { redirect: to.fullPath } };
  if (to.meta.role && state.user?.role !== to.meta.role) {
    toast("此页面需要对应身份的账号。", "error");
    return state.user.role === "ADMIN"
      ? "/admin"
      : state.user.role === "MERCHANT"
        ? "/merchant"
        : "/";
  }
});
export default router;
