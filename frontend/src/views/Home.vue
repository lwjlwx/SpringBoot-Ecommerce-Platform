<script setup>
import { ref, onMounted } from "vue";
import { api } from "../api";
import Icon from "../components/Icon.vue";
import ProductCard from "../components/ProductCard.vue";
import LoadState from "../components/LoadState.vue";
import RecentProducts from "../components/RecentProducts.vue";
const products = ref([]),
  categories = ref([]),
  loading = ref(true),
  error = ref("");
const categoryIcons = ["grid", "box", "home", "sparkle", "heart", "user"];
async function load() {
  loading.value = true;
  error.value = "";
  try {
    const result = await Promise.all([
      api("/products?sort=sales&size=8"),
      api("/categories"),
    ]);
    products.value = result[0].content;
    categories.value = result[1];
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
onMounted(load);
</script>
<template>
  <section class="hero">
    <div class="hero-copy">
      <div class="hero-label">
        <span></span> THE EVERYDAY COLLECTION · 日常灵感集
      </div>
      <h1>让日常，<br />多一点<span>喜欢。</span></h1>
      <p>从一件心动的好物开始，<br />发现生活里那些刚刚好的美好。</p>
      <RouterLink to="/products" class="btn hero-button"
        >探索精选好物 <Icon name="arrow" :size="18"
      /></RouterLink>
      <div class="hero-footnote">
        <span class="hero-line"></span> 好设计 · 好品质 · 好生活
      </div>
    </div>
    <div class="hero-visual">
      <img
        class="hero-photo"
        src="/images/photos/hero-living.jpg"
        alt="自然光下的书桌、台灯与绿植"
        fetchpriority="high"
      />
      <div class="photo-caption">
        <span>THE QUIET MOMENTS</span><b>把喜欢，放进生活里。</b>
      </div>
      <RouterLink
        to="/products?categoryId=3"
        class="hero-discover"
        aria-label="探索家居生活"
        >家居灵感 <Icon name="arrow" :size="16"
      /></RouterLink>
    </div>
  </section>
  <div class="service-strip">
    <div>
      <Icon name="shield" />
      <p><b>品质严选</b><span>用心选择每一件好物</span></p>
    </div>
    <div>
      <Icon name="truck" />
      <p><b>安心配送</b><span>订单物流随时可查</span></p>
    </div>
    <div>
      <Icon name="return" />
      <p><b>贴心售后</b><span>售后申请全程可追踪</span></p>
    </div>
    <div>
      <Icon name="ticket" />
      <p><b>每日好价</b><span>发现物有所值的美好</span></p>
    </div>
  </div>
  <section>
    <div class="section-heading">
      <div>
        <div class="eyebrow">SHOP BY CATEGORY</div>
        <h2>找到你的生活灵感</h2>
      </div>
      <RouterLink to="/products"
        >探索全部分类 <Icon name="arrow" :size="16"
      /></RouterLink>
    </div>
    <div class="category-grid">
      <RouterLink
        v-for="(c, i) in categories"
        :key="c.id"
        :to="{ path: '/products', query: { categoryId: c.id } }"
        class="category-tile"
        ><span><Icon :name="categoryIcons[i % 6]" :size="27" /></span>
        <div>
          <b>{{ c.name }}</b
          ><small>{{
            [
              "开启品质日常",
              "让好物陪伴你",
              "把日子过成喜欢",
              "为热爱留一点空间",
              "细节里的幸福感",
              "每一天都有新发现",
            ][i % 6]
          }}</small>
        </div>
        <Icon name="arrow" :size="14"
      /></RouterLink>
    </div>
  </section>
  <section>
    <div class="section-heading">
      <div>
        <div class="eyebrow">CURATED FOR YOU</div>
        <h2>此刻，值得入手 <span class="heading-dot">●</span></h2>
        <p>大家都在喜欢的，我们也想推荐给你。</p>
      </div>
      <RouterLink :to="{ path: '/products', query: { sort: 'sales' } }"
        >查看全部好物 <Icon name="arrow" :size="16"
      /></RouterLink>
    </div>
    <LoadState
      :loading="loading"
      :error="error"
      :empty="!products.length"
      @retry="load"
      ><div class="product-grid">
        <ProductCard v-for="p in products" :key="p.id" :product="p" /></div
    ></LoadState>
  </section>
  <section class="editorial-banner">
    <div class="editorial-art">
      <img
        src="/images/photos/speaker.jpg"
        alt="便携蓝牙音箱实景摄影"
        loading="lazy"
      />
    </div>
    <div>
      <div class="eyebrow">A LITTLE UPGRADE, EVERY DAY</div>
      <h2>小小的改变，<br />让平凡的一天更动人。</h2>
      <p>精选好物，给生活一点新意。</p>
      <RouterLink to="/coupons" class="text-button"
        >领取专属优惠 <Icon name="arrow" :size="16"
      /></RouterLink>
    </div>
    <span class="editorial-watermark">daily<br />better.</span>
  </section>
  <RecentProducts />
</template>
<style scoped>
.hero {
  min-height: 435px;
  display: grid;
  grid-template-columns: 1fr 1.05fr;
  border-radius: 18px;
  overflow: hidden;
  background: #ecefe6;
  margin-top: 8px;
}
.hero-copy {
  padding: 48px 36px 38px 48px;
  position: relative;
  z-index: 1;
}
.hero-label {
  font-size: 10px;
  letter-spacing: 1.8px;
  color: #6c7d64;
  display: flex;
  align-items: center;
  gap: 9px;
}
.hero-label > span {
  width: 5px;
  height: 5px;
  background: #bc7850;
  border-radius: 50%;
}
.hero h1 {
  font-size: 52px;
  line-height: 1.28;
  letter-spacing: -2px;
  font-weight: 750;
  margin: 24px 0 18px;
}
.hero h1 span {
  color: #70835d;
}
.hero p {
  font-size: 13px;
  color: #697962;
  line-height: 1.9;
  margin-bottom: 24px;
}
.hero-button {
  padding: 13px 24px;
}
.hero-footnote {
  font-size: 10px;
  color: #8a957d;
  display: flex;
  gap: 10px;
  align-items: center;
  margin-top: 30px;
  letter-spacing: 2px;
}
.hero-line {
  width: 24px;
  height: 1px;
  background: #9ba68d;
}
.hero-visual {
  position: relative;
  min-width: 0;
  min-height: 435px;
  overflow: hidden;
}
.hero-photo {
  width: 100%;
  height: 100%;
  position: absolute;
  object-fit: cover;
  object-position: 54% 50%;
}
.hero-visual:after {
  content: "";
  position: absolute;
  inset: 55% 0 0;
  background: linear-gradient(transparent, #263b3538);
  pointer-events: none;
}
.photo-caption {
  position: absolute;
  bottom: 31px;
  left: 32px;
  color: #fff;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
  text-shadow: 0 1px 4px #33443f55;
}
.photo-caption span {
  font-size: 10px;
  letter-spacing: 2px;
}
.photo-caption b {
  font-size: 17px;
  font-weight: 500;
}
.hero-discover {
  position: absolute;
  top: 25px;
  right: 25px;
  background: #ffffffdf;
  border: 1px solid #ffffff80;
  border-radius: 30px;
  padding: 10px 15px;
  display: flex;
  gap: 12px;
  align-items: center;
  font-size: 11px;
}
.service-strip {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  padding: 24px 8px;
  border-bottom: 1px solid var(--line);
  margin-bottom: 34px;
  gap: 10px;
}
.service-strip > div {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 13px;
}
.service-strip svg {
  color: #718365;
  width: 25px;
}
.service-strip p {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.service-strip b {
  font-size: 12px;
  font-weight: 600;
}
.service-strip p span {
  color: #8d9986;
  font-size: 10px;
}
.category-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  margin-bottom: 38px;
}
.category-tile {
  display: flex;
  align-items: center;
  gap: 15px;
  background: white;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 18px 19px;
  transition:
    border-color 0.2s,
    transform 0.2s;
}
.category-tile:hover {
  border-color: #a9b796;
  transform: translateY(-2px);
}
.category-tile > span {
  width: 46px;
  height: 46px;
  background: #f0f3eb;
  border-radius: 11px;
  display: grid;
  place-items: center;
  color: #6e835c;
}
.category-tile > div {
  flex: 1;
  min-width: 0;
}
.category-tile b {
  font-size: 12px;
  font-weight: 600;
  display: block;
}
.category-tile small {
  font-size: 10px;
  color: #98a08d;
  display: block;
  margin-top: 7px;
}
.category-tile > svg {
  color: #94a487;
}
.heading-dot {
  font-size: 9px;
  color: #bd7953;
  vertical-align: middle;
  margin-left: 7px;
}
.editorial-banner {
  display: grid;
  grid-template-columns: 42% 1fr;
  gap: 45px;
  align-items: center;
  background: #edf0e7;
  min-height: 295px;
  border-radius: 15px;
  margin: 42px 0 5px;
  overflow: hidden;
  position: relative;
}
.editorial-art {
  height: 295px;
  overflow: hidden;
}
.editorial-art img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.editorial-banner h2 {
  font-size: 29px;
  line-height: 1.45;
  margin: 12px 0;
}
.editorial-banner p {
  font-size: 12px;
  color: #849375;
  margin-bottom: 18px;
}
.editorial-banner .eyebrow {
  font-size: 10px;
}
.editorial-watermark {
  display: none;
}
@media (max-width: 900px) {
  .hero-copy {
    padding: 36px 25px;
  }
  .hero h1 {
    font-size: 45px;
  }
  .hero-label {
    font-size: 9px;
    letter-spacing: 1px;
  }
  .category-tile {
    padding: 15px 12px;
    gap: 10px;
  }
  .category-tile small {
    font-size: 9px;
  }
  .editorial-banner {
    gap: 28px;
  }
  .editorial-banner h2 {
    font-size: 25px;
  }
}
@media (max-width: 600px) {
  .hero {
    grid-template-columns: 1fr;
    min-height: 0;
    border-radius: 13px;
    margin-top: 0;
  }
  .hero-copy {
    padding: 29px 26px 27px;
  }
  .hero h1 {
    font-size: 41px;
    margin: 18px 0 13px;
    letter-spacing: -1px;
  }
  .hero h1 br {
    display: none;
  }
  .hero h1 span {
    display: block;
  }
  .hero p {
    font-size: 12px;
    margin-bottom: 20px;
  }
  .hero-footnote {
    display: none;
  }
  .hero-visual {
    min-height: 245px;
  }
  .hero-photo {
    object-position: 50% 56%;
  }
  .photo-caption {
    bottom: 23px;
    left: 25px;
  }
  .photo-caption b {
    font-size: 15px;
  }
  .hero-discover {
    top: 18px;
    right: 18px;
    font-size: 10px;
  }
  .service-strip {
    padding: 21px 0;
    margin-bottom: 28px;
    gap: 7px;
  }
  .service-strip > div {
    gap: 6px;
  }
  .service-strip svg {
    width: 17px;
  }
  .service-strip b {
    font-size: 10px;
  }
  .service-strip p span {
    display: none;
  }
  .category-grid {
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
    margin-bottom: 30px;
  }
  .category-tile {
    padding: 13px 6px;
    flex-direction: column;
    gap: 9px;
    text-align: center;
  }
  .category-tile > span {
    width: 38px;
    height: 38px;
  }
  .category-tile > span svg {
    width: 23px;
  }
  .category-tile b {
    font-size: 10px;
  }
  .category-tile small,
  .category-tile > svg {
    display: none;
  }
  .editorial-banner {
    grid-template-columns: 39% 1fr;
    gap: 16px;
    min-height: 220px;
    margin-top: 30px;
    padding-right: 12px;
  }
  .editorial-art {
    height: 220px;
  }
  .editorial-banner h2 {
    font-size: 20px;
  }
  .editorial-banner p {
    font-size: 10px;
  }
  .editorial-banner .eyebrow {
    font-size: 8px;
    letter-spacing: 0.7px;
  }
  .editorial-banner .text-button {
    font-size: 11px;
  }
}
</style>
