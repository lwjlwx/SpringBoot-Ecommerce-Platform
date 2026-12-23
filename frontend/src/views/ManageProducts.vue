<script setup>
import { ref, reactive, computed, onMounted } from "vue";
import { api, post, put, money, productLabels } from "../api";
import { toast, askConfirm } from "../store";
import Icon from "../components/Icon.vue";
import LoadState from "../components/LoadState.vue";
import Modal from "../components/Modal.vue";
const props = defineProps({ role: String }),
  products = ref([]),
  categories = ref([]),
  loading = ref(true),
  error = ref(""),
  q = ref(""),
  status = ref(""),
  editing = ref(null),
  show = ref(false),
  busy = ref(false),
  formError = ref(""),
  review = ref(null),
  reason = ref("");
const blank = () => ({
  name: "",
  subtitle: "",
  description: "",
  price: 99,
  originalPrice: 129,
  stock: 50,
  image: "/images/photos/headset.jpg",
  categoryId: categories.value[0]?.id || "",
});
const form = reactive(blank()),
  isAdmin = computed(() => props.role === "ADMIN"),
  base = computed(() =>
    isAdmin.value ? "/admin/products" : "/merchant/products",
  );
const images = [
  ["headset", "耳机"],
  ["keyboard", "键盘"],
  ["speaker", "音箱"],
  ["camera", "相机"],
  ["watch", "手表"],
  ["lamp", "台灯"],
  ["chair", "座椅"],
  ["bag", "背包"],
  ["bottle", "水杯"],
  ["book", "图书"],
  ["plant", "绿植"],
  ["shoes", "运动鞋"],
];
const filtered = computed(() =>
  products.value.filter(
    (p) =>
      (!status.value || p.status === status.value) &&
      (!q.value ||
        [p.name, p.categoryName, p.merchantName].some((s) =>
          String(s).toLowerCase().includes(q.value.toLowerCase()),
        )),
  ),
);
async function load() {
  loading.value = true;
  error.value = "";
  try {
    const r = await Promise.all([api(base.value), api("/categories")]);
    products.value = r[0];
    categories.value = r[1];
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
function edit(p = null) {
  editing.value = p;
  Object.assign(form, blank(), p || {});
  formError.value = "";
  show.value = true;
}
async function save() {
  formError.value = "";
  if (Number(form.originalPrice) < Number(form.price)) {
    formError.value = "划线原价不能低于销售价格。";
    return;
  }
  busy.value = true;
  try {
    const payload = {
      name: form.name.trim(),
      subtitle: form.subtitle.trim(),
      description: form.description.trim(),
      price: Number(form.price),
      originalPrice: Number(form.originalPrice),
      stock: Number(form.stock),
      image: form.image,
      categoryId: Number(form.categoryId),
    };
    if (editing.value)
      await put(`/merchant/products/${editing.value.id}`, payload);
    else await post("/merchant/products", payload);
    show.value = false;
    toast("商品已提交，等待管理员审核");
    await load();
  } catch (e) {
    formError.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function toggle(p) {
  const next = p.status === "ON_SALE" ? "OFFLINE" : "PENDING";
  if (
    !(await askConfirm(
      next === "OFFLINE"
        ? `确认下架「${p.name}」？下架后买家不能购买。`
        : `将「${p.name}」重新提交审核？`,
      next === "OFFLINE" ? "下架商品" : "提交审核",
      next === "OFFLINE",
    ))
  )
    return;
  busy.value = true;
  try {
    await post(`/merchant/products/${p.id}/status`, { status: next });
    toast(next === "OFFLINE" ? "商品已下架" : "已重新提交审核");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
function openReview(p) {
  review.value = p;
  reason.value = "";
  formError.value = "";
}
async function reviewProduct(approved) {
  if (!approved && reason.value.trim().length < 2) {
    formError.value = "请填写明确的驳回原因，至少 2 个字。";
    return;
  }
  busy.value = true;
  formError.value = "";
  try {
    await post(`/admin/products/${review.value.id}/review`, {
      approved,
      reason: reason.value.trim(),
    });
    review.value = null;
    toast(approved ? "审核通过，商品已上架" : "商品已驳回");
    await load();
  } catch (e) {
    formError.value = e.message;
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">
        {{ isAdmin ? "QUALITY & MODERATION" : "YOUR PRODUCT COLLECTION" }}
      </div>
      <h1>{{ isAdmin ? "商品审核管理" : "我的商品" }}</h1>
      <p>
        {{
          isAdmin
            ? "把关商品信息与品质，让好物安心上架。"
            : "维护商品、价格与库存，让好物持续被发现。"
        }}
      </p>
    </div>
    <button v-if="!isAdmin" class="btn" @click="edit()">
      <Icon name="plus" :size="17" />发布新商品</button
    ><button
      v-else
      class="btn btn-ghost btn-small"
      :disabled="loading || busy"
      @click="load"
    >
      刷新列表
    </button>
  </div>
  <div class="toolbar">
    <div class="tabs">
      <button :class="{ active: !status }" @click="status = ''">
        全部商品 <small>{{ products.length }}</small></button
      ><button
        v-for="(label, key) in productLabels"
        :key="key"
        :class="{ active: status === key }"
        @click="status = key"
      >
        {{ label }}
      </button>
    </div>
    <input
      v-model="q"
      placeholder="搜索商品、分类或商家"
      aria-label="搜索商品"
    />
  </div>
  <LoadState :loading="loading" :error="error" @retry="load"
    ><section class="panel product-table">
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>商品信息</th>
              <th>分类 / 商家</th>
              <th>价格</th>
              <th>库存 / 销量</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="p in filtered" :key="p.id">
              <td>
                <div class="table-product">
                  <img :src="p.image" :alt="p.name" />
                  <div>
                    <b>{{ p.name }}</b
                    ><small>YJ-{{ String(p.id).padStart(6, "0") }}</small>
                  </div>
                </div>
              </td>
              <td>
                {{ p.categoryName
                }}<small class="table-small">{{ p.merchantName }}</small>
              </td>
              <td class="mono">¥{{ money(p.price) }}</td>
              <td>
                <b :class="{ 'low-stock': p.stock < 10 }">{{ p.stock }}</b
                ><span class="muted"> / {{ p.sales }}</span>
              </td>
              <td>
                <span class="pill" :class="p.status">{{
                  productLabels[p.status]
                }}</span
                ><small
                  v-if="p.status === 'REJECTED' && p.reviewReason"
                  class="rejection"
                  :title="p.reviewReason"
                  >{{ p.reviewReason }}</small
                >
              </td>
              <td>
                <div class="table-actions">
                  <template v-if="isAdmin"
                    ><button class="text-button" @click="openReview(p)">
                      {{ p.status === "PENDING" ? "审核" : "查看详情" }}
                    </button></template
                  ><template v-else
                    ><button
                      class="text-button"
                      :disabled="busy"
                      @click="edit(p)"
                    >
                      编辑</button
                    ><button
                      v-if="p.status !== 'PENDING'"
                      class="text-button"
                      :class="{ 'danger-text': p.status === 'ON_SALE' }"
                      :disabled="busy"
                      @click="toggle(p)"
                    >
                      {{ p.status === "ON_SALE" ? "下架" : "提交审核" }}
                    </button></template
                  >
                </div>
              </td>
            </tr>
            <tr v-if="!filtered.length">
              <td colspan="6" class="empty-table">暂无符合条件的商品</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section></LoadState
  ><Modal
    v-if="show"
    :title="editing ? '编辑商品' : '发布新商品'"
    wide
    :busy="busy"
    @close="show = false"
    ><form id="product-form" @submit.prevent="save">
      <div v-if="formError" class="inline-error">{{ formError }}</div>
      <div class="inline-note" style="margin-bottom: 20px">
        {{
          editing
            ? "编辑并保存后，商品将重新进入待审核状态，审核通过后恢复销售。"
            : "发布后需经平台管理员审核，通过后将在商城展示。"
        }}
      </div>
      <div class="form-grid">
        <label class="field span-2"
          ><span>商品名称</span
          ><input
            v-model="form.name"
            required
            minlength="2"
            maxlength="100"
            placeholder="给好物起一个清晰的名字" /></label
        ><label class="field span-2"
          ><span>商品副标题</span
          ><input
            v-model="form.subtitle"
            required
            maxlength="200"
            placeholder="一句话描述核心卖点" /></label
        ><label class="field"
          ><span>所属分类</span
          ><select v-model="form.categoryId" required>
            <option value="" disabled>请选择分类</option>
            <option v-for="c in categories" :key="c.id" :value="c.id">
              {{ c.name }}
            </option>
          </select></label
        ><label class="field"
          ><span>可售库存</span
          ><input
            v-model.number="form.stock"
            type="number"
            min="0"
            max="1000000"
            step="1"
            required /></label
        ><label class="field"
          ><span>销售价格（元）</span
          ><input
            v-model.number="form.price"
            type="number"
            min="0.01"
            max="999999"
            step="0.01"
            required /></label
        ><label class="field"
          ><span>划线原价（元）</span
          ><input
            v-model.number="form.originalPrice"
            type="number"
            :min="form.price || 0.01"
            max="999999"
            step="0.01"
            required /></label
        ><label class="field span-2"
          ><span>商品详情</span
          ><textarea
            v-model="form.description"
            required
            minlength="10"
            maxlength="5000"
            rows="5"
            placeholder="描述材质、规格、功能和使用场景（至少 10 字）"
          ></textarea>
        </label>
        <div class="field span-2">
          <span>商品展示图 <small>选择本地原创商品插画</small></span>
          <div class="image-picker">
            <button
              v-for="[name, label] in images"
              :key="name"
              type="button"
              :class="{ selected: form.image === `/images/photos/${name}.jpg` }"
              @click="form.image = `/images/photos/${name}.jpg`"
            >
              <img :src="`/images/photos/${name}.jpg`" :alt="label" /><small>{{
                label
              }}</small>
            </button>
          </div>
        </div>
      </div>
    </form>
    <template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="show = false">
        取消</button
      ><button class="btn" form="product-form" :disabled="busy">
        {{ busy ? "正在保存…" : "保存并提交审核" }}
      </button></template
    ></Modal
  ><Modal
    v-if="review"
    title="商品信息审核"
    wide
    :busy="busy"
    @close="review = null"
    ><div class="review-product">
      <img :src="review.image" :alt="review.name" />
      <div>
        <span class="pill" :class="review.status">{{
          productLabels[review.status]
        }}</span>
        <h2>{{ review.name }}</h2>
        <p>{{ review.subtitle }}</p>
        <b>¥{{ money(review.price) }}</b
        ><small
          >{{ review.categoryName }} · {{ review.merchantName }} · 库存
          {{ review.stock }}</small
        >
      </div>
    </div>
    <p class="review-description">{{ review.description }}</p>
    <div v-if="review.reviewReason" class="inline-note">
      历史审核意见：{{ review.reviewReason }}
    </div>
    <template v-if="review.status === 'PENDING'"
      ><div v-if="formError" class="inline-error">{{ formError }}</div>
      <label class="field" style="margin-top: 20px"
        ><span>审核意见 <small>驳回时必填</small></span
        ><textarea
          v-model="reason"
          maxlength="500"
          placeholder="请给出明确、可操作的审核意见"
        ></textarea></label></template
    ><template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="review = null">
        关闭</button
      ><template v-if="review.status === 'PENDING'"
        ><button
          class="btn btn-danger"
          :disabled="busy"
          @click="reviewProduct(false)"
        >
          驳回商品</button
        ><button class="btn" :disabled="busy" @click="reviewProduct(true)">
          审核通过
        </button></template
      ></template
    ></Modal
  >
</template>
<style scoped>
.product-table {
  padding: 0 !important;
  overflow: hidden;
}
.table-small {
  display: block;
  font-size: 11px;
  color: #9daa8e;
  margin-top: 4px;
}
.low-stock {
  color: #c79458;
}
.rejection {
  display: block;
  max-width: 130px;
  overflow: hidden;
  text-overflow: ellipsis;
  color: #c49163;
  font-size: 11px;
  margin-top: 5px;
}
.image-picker {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 10px;
}
.image-picker button {
  border: 2px solid transparent;
  background: #f6f8f1;
  border-radius: 9px;
  overflow: hidden;
  padding: 0 0 6px;
}
.image-picker button.selected {
  border-color: #70965c;
  background: #e8f0dd;
}
.image-picker img {
  width: 100%;
  aspect-ratio: 1.25;
  object-fit: cover;
}
.image-picker small {
  font-size: 11px;
  display: block;
  margin-top: 4px;
  color: #8b9c7a;
}
.review-product {
  display: flex;
  gap: 23px;
  align-items: center;
}
.review-product > img {
  width: 180px;
  height: 160px;
  object-fit: cover;
  border-radius: 11px;
}
.review-product h2 {
  font-size: 23px;
  margin-top: 10px;
}
.review-product p {
  font-size: 12px;
  color: #9baa8b;
  margin: 8px 0;
}
.review-product b {
  display: block;
  font-size: 22px;
  margin-bottom: 7px;
}
.review-product small {
  font-size: 11px;
  color: #91a17f;
  display: block;
}
.review-description {
  white-space: pre-line;
  font-size: 12px;
  color: #8b9e79;
  line-height: 2;
  margin: 23px 0;
}
.tabs small {
  margin-left: 5px;
  opacity: 0.6;
  font-size: 11px;
}
@media (max-width: 620px) {
  .image-picker {
    grid-template-columns: repeat(4, 1fr);
    gap: 8px;
  }
  .review-product {
    gap: 15px;
    align-items: flex-start;
  }
  .review-product > img {
    width: 100px;
    height: 120px;
  }
  .review-product h2 {
    font-size: 17px;
  }
  .review-product p {
    font-size: 11px;
  }
  .review-product small {
    font-size: 11px;
  }
  .review-product b {
    font-size: 18px;
  }
  .tabs button {
    font-size: 11px;
    padding: 7px 9px;
  }
}
</style>
