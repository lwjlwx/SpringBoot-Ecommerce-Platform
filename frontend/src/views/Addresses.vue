<script setup>
import { ref, onMounted } from "vue";
import { api, del, put } from "../api";
import { toast, askConfirm } from "../store";
import Icon from "../components/Icon.vue";
import Modal from "../components/Modal.vue";
import LoadState from "../components/LoadState.vue";
import AddressForm from "../components/AddressForm.vue";
const addresses = ref([]),
  loading = ref(true),
  error = ref(""),
  show = ref(false),
  editing = ref(null),
  busy = ref(false);
async function load() {
  loading.value = true;
  error.value = "";
  try {
    addresses.value = await api("/addresses");
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
function edit(a = null) {
  editing.value = a;
  show.value = true;
}
async function remove(a) {
  if (
    !(await askConfirm(
      `删除 ${a.recipient} 的这条收货地址？`,
      "删除地址",
      true,
    ))
  )
    return;
  busy.value = true;
  try {
    await del(`/addresses/${a.id}`);
    toast("地址已删除");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
async function makeDefault(a) {
  busy.value = true;
  try {
    await put(`/addresses/${a.id}`, { ...a, isDefault: true });
    toast("已设为默认地址");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">DELIVER TO YOUR EVERYDAY</div>
      <h1>我的收货地址</h1>
      <p>让每一份喜欢，准确送达。</p>
    </div>
    <button class="btn" @click="edit()">
      <Icon name="plus" :size="17" />新增地址
    </button>
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!addresses.length"
    message="还没有收货地址"
    @retry="load"
    ><div class="address-grid">
      <article
        v-for="a in addresses"
        :key="a.id"
        class="address-card"
        :class="{ default: a.isDefault }"
      >
        <div class="row">
          <Icon name="location" :size="21" /><b>{{ a.recipient }}</b
          ><span>{{ a.phone }}</span
          ><small v-if="a.isDefault" class="pill">默认地址</small>
        </div>
        <p>
          {{ a.province }} {{ a.city }} {{ a.district }}<br />{{ a.detail }}
        </p>
        <div class="address-actions">
          <button
            v-if="!a.isDefault"
            class="text-button"
            :disabled="busy"
            @click="makeDefault(a)"
          >
            设为默认</button
          ><button class="text-button" @click="edit(a)">编辑</button
          ><button
            class="text-button danger-text"
            :disabled="busy"
            @click="remove(a)"
          >
            删除
          </button>
        </div>
      </article>
    </div>
    <template v-if="!addresses.length"
      ><button class="btn" @click="edit()">添加第一条地址</button></template
    ></LoadState
  ><Modal
    v-if="show"
    :title="editing ? '编辑收货地址' : '新增收货地址'"
    @close="show = false"
    ><AddressForm
      :address="editing"
      @saved="
        show = false;
        load();
      "
      @cancel="show = false"
  /></Modal>
</template>
<style scoped>
.address-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 22px;
}
.address-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 13px;
  padding: 24px;
}
.address-card.default {
  border-color: #96ae82;
  background: #fafcf6;
}
.address-card .row {
  gap: 10px;
}
.address-card .row b {
  font-size: 14px;
}
.address-card .row > span {
  font-size: 12px;
  color: #8b9a80;
}
.address-card .row > small {
  margin-left: auto;
  font-size: 11px;
}
.address-card .row > svg {
  color: #91a27e;
}
.address-card p {
  font-size: 12px;
  color: #8a997c;
  line-height: 2;
  margin: 17px 0 18px 30px;
}
.address-actions {
  display: flex;
  gap: 12px;
  justify-content: flex-end;
  border-top: 1px solid var(--line);
  padding-top: 13px;
}
.address-actions button {
  font-size: 11px;
}
@media (max-width: 740px) {
  .address-grid {
    grid-template-columns: 1fr;
  }
  .address-card {
    padding: 20px;
  }
  .address-card .row {
    gap: 7px;
  }
  .address-card .row b {
    font-size: 12px;
  }
  .address-card .row > span {
    font-size: 11px;
  }
}
</style>
