export function recentKey(userId) {
  return `yunji-recent-v1-${userId || "guest"}`;
}
export function recentIds(userId) {
  try {
    const data = JSON.parse(localStorage.getItem(recentKey(userId)) || "[]");
    return Array.isArray(data)
      ? [
          ...new Set(data.filter((id) => Number.isSafeInteger(id) && id > 0)),
        ].slice(0, 8)
      : [];
  } catch {
    return [];
  }
}
export function rememberProduct(id, userId) {
  try {
    localStorage.setItem(
      recentKey(userId),
      JSON.stringify(
        [id, ...recentIds(userId).filter((value) => value !== id)].slice(0, 8),
      ),
    );
  } catch {
    /* Browsing still works when local storage is unavailable. */
  }
}
export function clearRecent(userId) {
  try {
    localStorage.removeItem(recentKey(userId));
  } catch {}
}
