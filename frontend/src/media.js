const legacy = /^\/images\/(headset|keyboard|speaker|camera|watch|lamp|chair|bag|bottle|book|plant|shoes)\.svg$/;

export function productImage(value) {
  return String(value || "").replace(legacy, "/images/photos/$1.jpg");
}

const key = (owner) => `yunji-recent-v1:${owner ? `account-${owner}` : "guest"}`;

export function recentProducts(owner) {
  try {
    const items = JSON.parse(localStorage.getItem(key(owner)) || "[]");
    return Array.isArray(items)
      ? items.filter((item) => Number.isInteger(item?.id) && typeof item?.name === "string").slice(0, 12)
      : [];
  } catch {
    return [];
  }
}

export function rememberProduct(product, owner) {
  const { id, name, price, image, categoryName } = product;
  try {
    localStorage.setItem(key(owner), JSON.stringify([
      { id, name, price, image: productImage(image), categoryName },
      ...recentProducts(owner).filter((item) => item.id !== id),
    ].slice(0, 12)));
    window.dispatchEvent(new Event("yunji-recent-changed"));
  } catch {
    // Browsing still works when local storage is full or disabled.
  }
}

export function clearRecentProducts(owner) {
  try {
    localStorage.removeItem(key(owner));
    window.dispatchEvent(new Event("yunji-recent-changed"));
    return true;
  } catch {
    return false;
  }
}
