export async function api(path, options = {}) {
  const token = localStorage.getItem("yunji-token");
  const headers = { ...options.headers };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  let response;
  try {
    response = await fetch(`/api${path}`, {
      ...options,
      headers,
      body:
        options.body === undefined ? undefined : JSON.stringify(options.body),
    });
  } catch {
    throw new Error("暂时无法连接服务器，请确认后端服务已启动后重试。");
  }
  const text = await response.text();
  let data;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = null;
  }
  if (!response.ok) {
    if (response.status === 401) {
      localStorage.removeItem("yunji-token");
      window.dispatchEvent(new Event("yunji-session-expired"));
    }
    throw new Error(
      data?.message ||
        (response.status === 403
          ? "当前账号没有此操作权限。"
          : "操作失败，请稍后重试。"),
    );
  }
  return data;
}
export const post = (path, body = {}) => api(path, { method: "POST", body });
export const put = (path, body) => api(path, { method: "PUT", body });
export const del = (path) => api(path, { method: "DELETE" });
export async function downloadCsv(path, filename) {
  const token = localStorage.getItem("yunji-token");
  let response;
  try {
    response = await fetch(`/api${path}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
  } catch {
    throw new Error("暂时无法连接服务器，请确认后端服务已启动后重试。");
  }
  if (!response.ok) {
    if (response.status === 401) {
      localStorage.removeItem("yunji-token");
      window.dispatchEvent(new Event("yunji-session-expired"));
    }
    const data = await response.json().catch(() => null);
    throw new Error(data?.message || "导出失败，请稍后重试。");
  }
  const url = URL.createObjectURL(await response.blob());
  try {
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
  } finally {
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  }
}
export const money = (value) =>
  Number(value || 0).toLocaleString("zh-CN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
export const dateTime = (value) =>
  value ? new Date(value).toLocaleString("zh-CN", { hour12: false }) : "—";
export const orderLabels = {
  UNPAID: "待付款",
  PAID: "待发货",
  SHIPPED: "待收货",
  COMPLETED: "已完成",
  CANCELLED: "已取消",
  REFUND_REQUESTED: "退款审核中",
  REFUNDED: "已退款",
};
export const productLabels = {
  PENDING: "待审核",
  ON_SALE: "销售中",
  OFFLINE: "已下架",
  REJECTED: "审核未通过",
};
