<script setup>
import { ref, computed, onMounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api, put, post, del, money } from "../api";
import { toast, askConfirm, refreshCart } from "../store";
import Icon from "../components/Icon.vue";
import LoadState from "../components/LoadState.vue";
import Modal from "../components/Modal.vue";
const router = useRouter(),
  route = useRoute(),
  items = ref([]),
  addresses = ref([]),
  coupons = ref([]),
  selected = ref([]),
  merchant = ref(""),
  loading = ref(true),
  error = ref(""),
  busy = ref(false),
  checkout = ref(false),
  addressId = ref(""),
  couponId = ref(""),
  remark = ref(""),
  submitError = ref("");
let requestKey = "";
const merchantKey = (i) => String(i.merchantId ?? i.merchantName);
const merchants = computed(() => [
  ...new Map(
    items.value.map((i) => [
      merchantKey(i),
      { id: merchantKey(i), name: i.merchantName },
    ]),
  ).values(),
]);
const merchantItems = computed(() =>
  items.value.filter((i) => merchantKey(i) === merchant.value),
);
const selectedItems = computed(() =>
  items.value.filter((i) => selected.value.includes(i.id)),
);
const subtotal = computed(() =>
  selectedItems.value.reduce((sum, i) => sum + Number(i.price) * i.quantity, 0),
);
const availableCoupons = computed(() =>
  coupons.value.filter(
    (c) =>
      c.claimed &&
      !c.used &&
      new Date(c.expiresAt) > new Date() &&
      Number(c.minAmount) <= subtotal.value,
  ),
);
const chosenCoupon = computed(() =>
  availableCoupons.value.find((c) => String(c.id) === String(couponId.value)),
);
const discount = computed(() =>
  Math.min(subtotal.value, Number(chosenCoupon.value?.discount || 0)),
);
const allSelected = computed(
  () =>
    merchantItems.value.filter(available).length > 0 &&
    merchantItems.value
      .filter(available)
      .every((i) => selected.value.includes(i.id)),
);
const available = (i) =>
  i.stock >= i.quantity && (!i.status || i.status === "ON_SALE");
function switchMerchant(id) {
  merchant.value = id;
  selected.value = [];
  couponId.value = "";
}
function selectAll() {
  selected.value = allSelected.value
    ? []
    : merchantItems.value.filter(available).map((i) => i.id);
}
async function load() {
  loading.value = true;
  error.value = "";
  try {
    const result = await Promise.all([
      api("/cart"),
      api("/addresses"),
      api("/coupons"),
    ]);
    items.value = result[0];
    addresses.value = result[1];
    coupons.value = result[2];
    if (!merchants.value.some((m) => m.id === merchant.value))
      merchant.value = merchants.value[0]?.id || "";
    selected.value = selected.value.filter((id) =>
      items.value.some((i) => i.id === id && available(i)),
    );
    const requested = items.value.find(
      (i) => String(i.productId) === String(route.query.product),
    );
    if (requested) {
      merchant.value = merchantKey(requested);
      selected.value = available(requested) ? [requested.id] : [];
    }
    addressId.value =
      (addresses.value.find((a) => a.isDefault) || addresses.value[0])?.id ||
      "";
    await refreshCart();
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
async function update(i, quantity) {
  quantity = Math.min(quantity, i.stock, 99);
  if (!Number.isInteger(quantity) || quantity < 1) return;
  busy.value = true;
  try {
    await put(`/cart/${i.id}`, { quantity });
    i.quantity = quantity;
    await refreshCart();
    if (chosenCoupon.value === undefined) couponId.value = "";
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
async function remove(i) {
  if (!(await askConfirm(`将「${i.name}」移出购物袋？`, "移除商品", true)))
    return;
  busy.value = true;
  try {
    await del(`/cart/${i.id}`);
    items.value = items.value.filter((item) => item.id !== i.id);
    selected.value = selected.value.filter((id) => id !== i.id);
    if (!merchantItems.value.length)
      merchant.value = merchants.value[0]?.id || "";
    await refreshCart();
    toast("商品已移出购物袋");
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
function openCheckout() {
  if (!selectedItems.value.length)
    return toast("请先选择要结算的商品。", "error");
  requestKey = crypto.randomUUID();
  submitError.value = "";
  couponId.value = "";
  checkout.value = true;
}
async function submit() {
  if (!addressId.value) {
    submitError.value = "请先添加并选择收货地址。";
    return;
  }
  busy.value = true;
  submitError.value = "";
  try {
    const order = await post("/orders", {
      addressId: Number(addressId.value),
      cartItemIds: selectedItems.value.map((i) => i.id),
      couponId: chosenCoupon.value?.id || null,
      remark: remark.value.trim(),
      requestKey,
    });
    checkout.value = false;
    await refreshCart();
    toast("订单已创建，请在订单中心完成模拟支付");
    router.push({ path: "/orders", query: { order: order.id } });
  } catch (e) {
    submitError.value = e.message;
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">YOUR BAG OF GOOD THINGS</div>
      <h1>
        我的购物袋 <small class="muted">({{ items.length }})</small>
      </h1>
      <p>每一件喜欢，都值得带回家。</p>
    </div>
    <RouterLink to="/products" class="text-button"
      >继续逛逛 <Icon name="arrow" :size="16"
    /></RouterLink>
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!items.length"
    message="购物袋里还空空的"
    @retry="load"
    ><div class="cart-layout">
      <section class="cart-main">
        <div class="merchant-tabs">
          <button
            v-for="m in merchants"
            :key="m.id"
            :class="{ active: m.id === merchant }"
            @click="switchMerchant(m.id)"
          >
            <Icon name="home" :size="16" />{{ m.name }}
          </button>
        </div>
        <div class="cart-select-all">
          <label class="check-label"
            ><input
              type="checkbox"
              :checked="allSelected"
              :disabled="busy"
              @change="selectAll"
            />选择本店全部商品</label
          ><small>不同商家的商品需分别结算</small>
        </div>
        <article v-for="i in merchantItems" :key="i.id" class="cart-item">
          <input
            v-model="selected"
            type="checkbox"
            :value="i.id"
            :disabled="busy || !available(i)"
            :aria-label="`选择${i.name}`"
          /><RouterLink :to="`/products/${i.productId}`" class="cart-thumb"
            ><img :src="i.image" :alt="i.name"
          /></RouterLink>
          <div class="cart-product-info">
            <RouterLink :to="`/products/${i.productId}`">{{
              i.name
            }}</RouterLink>
            <p>{{ i.merchantName }} · 库存 {{ i.stock }}</p>
            <b>¥{{ money(i.price) }}</b
            ><span v-if="!available(i)" class="unavailable">{{
              i.status && i.status !== "ON_SALE"
                ? "商品已下架"
                : "库存不足，请减少数量"
            }}</span>
          </div>
          <div class="cart-item-quantity">
            <div class="quantity">
              <button
                :disabled="busy || i.quantity <= 1"
                aria-label="减少数量"
                @click="update(i, i.quantity - 1)"
              >
                −</button
              ><span>{{ i.quantity }}</span
              ><button
                :disabled="busy || i.quantity >= Math.min(i.stock, 99)"
                aria-label="增加数量"
                @click="update(i, i.quantity + 1)"
              >
                +
              </button>
            </div>
            <button class="remove-item" :disabled="busy" @click="remove(i)">
              移除
            </button>
          </div>
          <strong class="line-total">¥{{ money(i.price * i.quantity) }}</strong>
        </article>
      </section>
      <aside class="cart-summary panel">
        <div class="eyebrow">ORDER SUMMARY</div>
        <h2>订单小计</h2>
        <div class="summary-line">
          <span>已选商品</span
          ><b>{{ selectedItems.reduce((n, i) => n + i.quantity, 0) }} 件</b>
        </div>
        <div class="summary-line">
          <span>商品金额</span><b>¥{{ money(subtotal) }}</b>
        </div>
        <div class="summary-line"><span>运费</span><b>¥0.00</b></div>
        <div class="divider"></div>
        <div class="summary-total">
          <span>合计</span><strong>¥{{ money(subtotal) }}</strong>
        </div>
        <button
          class="btn btn-block"
          :disabled="busy || !selectedItems.length"
          @click="openCheckout"
        >
          确认结算 <Icon name="arrow" :size="17" />
        </button>
        <p><Icon name="shield" :size="14" /> 安全下单 · 本地模拟交易</p>
        <small>优惠券可在下一步选择。最终金额由服务器重新校验。</small>
      </aside>
    </div></LoadState
  ><Modal
    v-if="checkout"
    title="确认订单"
    wide
    :busy="busy"
    @close="checkout = false"
    ><form id="checkout-form" @submit.prevent="submit">
      <div v-if="submitError" class="inline-error">{{ submitError }}</div>
      <div class="checkout-heading">
        <h3>收货地址</h3>
        <RouterLink to="/addresses" @click="checkout = false"
          >管理地址 ↗</RouterLink
        >
      </div>
      <div v-if="!addresses.length" class="inline-note">
        还没有收货地址，请先前往「收货地址」添加后返回结算。
      </div>
      <div class="checkout-addresses">
        <label
          v-for="a in addresses"
          :key="a.id"
          :class="{ selected: String(addressId) === String(a.id) }"
          ><input
            v-model="addressId"
            type="radio"
            :value="a.id"
            name="address"
          />
          <div>
            <b
              >{{ a.recipient }} <span>{{ a.phone }}</span></b
            >
            <p>{{ a.province }} {{ a.city }} {{ a.district }} {{ a.detail }}</p>
          </div>
          <small v-if="a.isDefault" class="pill">默认</small></label
        >
      </div>
      <div class="divider"></div>
      <div class="checkout-heading">
        <h3>商品清单</h3>
        <small>{{ merchants.find((m) => m.id === merchant)?.name }}</small>
      </div>
      <div v-for="i in selectedItems" :key="i.id" class="checkout-item">
        <span>{{ i.name }} × {{ i.quantity }}</span
        ><b>¥{{ money(i.price * i.quantity) }}</b>
      </div>
      <div class="divider"></div>
      <label class="field"
        ><span>使用优惠券</span
        ><select v-model="couponId">
          <option value="">不使用优惠券</option>
          <option v-for="c in availableCoupons" :key="c.id" :value="c.id">
            {{ c.name }} · 满 {{ money(c.minAmount) }} 减
            {{ money(c.discount) }}
          </option></select
        ><small
          >仅显示已领取、未使用、未过期且满足本单门槛的优惠券。</small
        ></label
      ><label class="field"
        ><span>订单备注（选填）</span
        ><input
          v-model="remark"
          maxlength="200"
          placeholder="有什么需要告诉商家的？"
      /></label>
      <div class="checkout-total">
        <span
          >商品 ¥{{ money(subtotal) }}
          <i>− 优惠 ¥{{ money(discount) }}</i></span
        ><b>应付 ¥{{ money(Math.max(0, subtotal - discount)) }}</b>
      </div>
      <p class="inline-note">
        提交后生成待付款订单，库存以提交时校验为准。待付款订单超时将自动关闭；模拟支付不会产生真实扣款。
      </p>
    </form>
    <template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="checkout = false">
        返回购物袋</button
      ><button form="checkout-form" class="btn" :disabled="busy || !addressId">
        {{ busy ? "正在提交…" : "提交订单" }}
      </button></template
    ></Modal
  >
</template>
<style scoped>
.cart-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 310px;
  gap: 27px;
  align-items: start;
}
.cart-main {
  background: white;
  border: 1px solid var(--line);
  border-radius: 13px;
  overflow: hidden;
}
.merchant-tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  padding: 17px 21px;
  border-bottom: 1px solid var(--line);
}
.merchant-tabs button {
  padding: 8px 13px;
  display: flex;
  align-items: center;
  gap: 8px;
  border-radius: 7px;
  font-size: 12px;
  color: #829477;
}
.merchant-tabs button.active {
  background: #edf2e6;
  color: #527240;
}
.cart-select-all {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 15px 23px;
  background: #fbfcf8;
  gap: 10px;
}
.cart-select-all label {
  font-size: 11px;
}
.cart-select-all small {
  font-size: 11px;
  color: #a0ad94;
}
.cart-item {
  display: flex;
  align-items: center;
  gap: 17px;
  padding: 24px 23px;
  border-top: 1px solid var(--line);
}
.cart-item > input {
  flex-shrink: 0;
}
.cart-thumb {
  width: 94px;
  height: 94px;
  border-radius: 9px;
  overflow: hidden;
  flex-shrink: 0;
}
.cart-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.cart-product-info {
  flex: 1;
  min-width: 0;
}
.cart-product-info > a {
  font-size: 13px;
  font-weight: 600;
  display: block;
}
.cart-product-info > p {
  font-size: 11px;
  color: #97a48b;
  margin: 7px 0;
}
.cart-product-info > b {
  font-size: 13px;
}
.unavailable {
  display: block;
  color: #c07853;
  font-size: 11px;
  margin-top: 4px;
}
.cart-item-quantity {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}
.remove-item {
  color: #a7af9a;
  font-size: 11px;
}
.remove-item:hover {
  color: #bd6951;
}
.line-total {
  font-size: 14px;
  min-width: 85px;
  text-align: right;
}
.cart-summary {
  position: sticky;
  top: 24px;
  padding: 27px;
}
.cart-summary h2 {
  font-size: 21px;
  margin-bottom: 23px;
}
.cart-summary .eyebrow {
  font-size: 11px;
}
.summary-line {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: #96a28a;
  margin: 14px 0;
}
.summary-line b {
  font-weight: 500;
  color: #647c54;
}
.summary-total {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
  font-size: 12px;
}
.summary-total strong {
  font-size: 26px;
  letter-spacing: -1px;
}
.cart-summary .btn {
  font-size: 12px;
  gap: 25px;
}
.cart-summary > p {
  font-size: 11px;
  color: #92a282;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-top: 15px;
}
.cart-summary > small {
  display: block;
  font-size: 11px;
  color: #adb59f;
  line-height: 1.8;
  text-align: center;
  margin-top: 10px;
}
.checkout-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 15px;
}
.checkout-heading h3 {
  font-size: 15px;
}
.checkout-heading > a,
.checkout-heading > small {
  font-size: 11px;
  color: #8da079;
}
.checkout-addresses {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.checkout-addresses label {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 15px;
  background: #fafbf7;
  border: 1px solid var(--line);
  border-radius: 9px;
  cursor: pointer;
}
.checkout-addresses label.selected {
  border-color: #96ad84;
  background: #f2f6eb;
}
.checkout-addresses label > input {
  flex-shrink: 0;
}
.checkout-addresses b {
  font-size: 12px;
}
.checkout-addresses b > span {
  margin-left: 12px;
  font-weight: 400;
  color: #8d9d7c;
}
.checkout-addresses p {
  font-size: 11px;
  color: #90a07f;
  margin-top: 5px;
}
.checkout-addresses .pill {
  margin-left: auto;
}
.checkout-item {
  display: flex;
  justify-content: space-between;
  gap: 15px;
  font-size: 12px;
  padding: 8px 0;
  color: #829576;
}
.checkout-item b {
  color: #5b744d;
  font-weight: 500;
}
.checkout-total {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 15px;
  margin: 22px 0;
}
.checkout-total > span {
  font-size: 11px;
  color: #97a68b;
}
.checkout-total i {
  font-style: normal;
  color: #c38b56;
  margin-left: 12px;
}
.checkout-total > b {
  font-size: 21px;
}
@media (max-width: 1000px) {
  .cart-layout {
    grid-template-columns: minmax(0, 1fr) 260px;
    gap: 20px;
  }
  .cart-summary {
    padding: 22px;
  }
  .cart-item {
    gap: 12px;
    padding: 20px 17px;
  }
  .cart-thumb {
    width: 73px;
    height: 73px;
  }
  .line-total {
    display: none;
  }
  .cart-select-all {
    padding: 14px 17px;
  }
  .cart-select-all small {
    display: none;
  }
}
@media (max-width: 730px) {
  .cart-layout {
    grid-template-columns: 1fr;
  }
  .cart-summary {
    position: static;
  }
  .cart-summary .summary-line {
    margin: 10px 0;
  }
  .cart-summary h2 {
    margin-bottom: 16px;
  }
  .cart-item {
    gap: 11px;
  }
  .cart-product-info > a {
    font-size: 12px;
  }
  .cart-item-quantity .quantity button {
    width: 25px;
  }
  .cart-item-quantity .quantity span {
    width: 26px;
  }
  .cart-thumb {
    width: 67px;
    height: 67px;
  }
  .cart-select-all small {
    display: block;
    font-size: 11px;
  }
  .checkout-total {
    align-items: flex-end;
  }
  .checkout-total > span {
    font-size: 11px;
  }
  .checkout-total > span i {
    display: block;
    margin-left: 0;
    margin-top: 5px;
  }
  .checkout-total > b {
    font-size: 19px;
  }
  .checkout-addresses label {
    padding: 12px;
    gap: 9px;
  }
  .checkout-addresses p {
    font-size: 11px;
  }
}
</style>
