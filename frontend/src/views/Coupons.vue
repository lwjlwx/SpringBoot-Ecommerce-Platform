<script setup>
import { ref, onMounted, computed } from "vue";
import { api, post, money, dateTime } from "../api";
import { toast } from "../store";
import LoadState from "../components/LoadState.vue";
const coupons = ref([]),
  loading = ref(true),
  error = ref(""),
  busy = ref(null),
  tab = ref("all");
const filtered = computed(() =>
  coupons.value.filter(
    (c) => tab.value === "all" || (tab.value === "mine" && c.claimed),
  ),
);
const expired = (c) => new Date(c.expiresAt) < new Date();
async function load() {
  loading.value = true;
  error.value = "";
  try {
    coupons.value = await api("/coupons");
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
async function claim(c) {
  busy.value = c.id;
  try {
    await post(`/coupons/${c.id}/claim`);
    toast("领取成功，去挑选喜欢的好物吧");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = null;
  }
}
onMounted(load);
</script>
<template>
  <div class="coupon-hero">
    <div class="eyebrow">A LITTLE TREAT FOR YOU</div>
    <h1>好物，也要好价格。</h1>
    <p>领取专属优惠，为每一份喜欢加一点甜。</p>
    <span>gift for you.</span>
  </div>
  <div class="toolbar" style="margin-top: 25px">
    <div class="tabs">
      <button :class="{ active: tab === 'all' }" @click="tab = 'all'">
        领券中心</button
      ><button :class="{ active: tab === 'mine' }" @click="tab = 'mine'">
        我的优惠券
      </button>
    </div>
    <small class="muted">每笔订单限用一张优惠券，需满足使用门槛</small>
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!filtered.length"
    message="暂时没有可展示的优惠券"
    @retry="load"
    ><div class="coupon-grid">
      <article
        v-for="c in filtered"
        :key="c.id"
        class="coupon-card"
        :class="{ inactive: c.used || expired(c) }"
      >
        <div class="coupon-value">
          <strong
            ><small>¥</small>{{ money(c.discount).replace(".00", "") }}</strong
          ><span>满 ¥{{ money(c.minAmount).replace(".00", "") }} 可用</span>
        </div>
        <div class="coupon-info">
          <h3>{{ c.name }}</h3>
          <p>有效期至 {{ dateTime(c.expiresAt) }}</p>
          <small>{{ c.code }}</small
          ><button
            class="btn btn-small"
            :disabled="busy === c.id || c.claimed || expired(c)"
            @click="claim(c)"
          >
            {{
              expired(c)
                ? "已过期"
                : c.used
                  ? "已使用"
                  : c.claimed
                    ? "已领取"
                    : busy === c.id
                      ? "领取中…"
                      : "立即领取"
            }}
          </button>
        </div>
      </article>
    </div></LoadState
  >
</template>
<style scoped>
.coupon-hero {
  background: #e7eddd;
  border-radius: 14px;
  padding: 35px 39px;
  margin-top: 28px;
  position: relative;
  overflow: hidden;
}
.coupon-hero h1 {
  font-size: 31px;
}
.coupon-hero p {
  color: #8d9e7a;
  font-size: 12px;
  margin-top: 12px;
}
.coupon-hero > span {
  position: absolute;
  right: 45px;
  top: 35px;
  font-size: 56px;
  font-family: Georgia, serif;
  font-style: italic;
  color: #c2d0ae;
  transform: rotate(-7deg);
}
.coupon-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}
.coupon-card {
  display: flex;
  background: white;
  border-radius: 12px;
  border: 1px solid var(--line);
  overflow: hidden;
}
.coupon-value {
  width: 160px;
  flex-shrink: 0;
  padding: 28px 17px;
  background: #eef2e7;
  border-right: 2px dashed #d7e1cc;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #547341;
}
.coupon-value strong {
  font-size: 38px;
  letter-spacing: -1px;
}
.coupon-value strong small {
  font-size: 18px;
  margin-right: 4px;
}
.coupon-value > span {
  font-size: 11px;
}
.coupon-info {
  position: relative;
  padding: 22px 24px;
  width: 100%;
}
.coupon-info h3 {
  font-size: 14px;
}
.coupon-info p {
  font-size: 11px;
  color: #95a086;
  margin: 8px 0;
}
.coupon-info > small {
  font-size: 11px;
  color: #b0b8a3;
  letter-spacing: 1px;
}
.coupon-info button {
  display: block;
  margin-top: 14px;
  font-size: 11px;
  padding: 7px 15px;
}
.coupon-card.inactive {
  filter: grayscale(0.9);
  opacity: 0.65;
}
@media (max-width: 900px) {
  .coupon-grid {
    grid-template-columns: 1fr;
  }
  .coupon-hero > span {
    font-size: 43px;
    right: 23px;
    top: 55px;
  }
}
@media (max-width: 620px) {
  .coupon-hero {
    padding: 27px 24px;
  }
  .coupon-hero h1 {
    font-size: 24px;
  }
  .coupon-hero > span {
    display: none;
  }
  .coupon-hero .eyebrow {
    font-size: 11px;
  }
  .coupon-hero p {
    font-size: 11px;
  }
  .coupon-value {
    width: 115px;
    padding: 20px 10px;
  }
  .coupon-value strong {
    font-size: 32px;
  }
  .coupon-info {
    padding: 20px;
  }
  .toolbar > small {
    font-size: 11px;
  }
}
</style>
