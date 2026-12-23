<script setup>
import { reactive, ref } from "vue";
import { post, put } from "../api";
import { toast } from "../store";
const props = defineProps({ address: Object });
const emit = defineEmits(["saved", "cancel"]);
const form = reactive({
    recipient: "",
    phone: "",
    province: "",
    city: "",
    district: "",
    detail: "",
    isDefault: false,
    ...props.address,
  }),
  busy = ref(false),
  error = ref("");
async function save() {
  error.value = "";
  busy.value = true;
  try {
    const payload = {
      recipient: form.recipient.trim(),
      phone: form.phone.trim(),
      province: form.province.trim(),
      city: form.city.trim(),
      district: form.district.trim(),
      detail: form.detail.trim(),
      isDefault: form.isDefault,
    };
    if (props.address?.id) await put(`/addresses/${props.address.id}`, payload);
    else await post("/addresses", payload);
    toast("收货地址已保存");
    emit("saved");
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <form @submit.prevent="save">
    <div v-if="error" class="inline-error">{{ error }}</div>
    <div class="form-grid">
      <label class="field"
        ><span>收货人</span
        ><input
          v-model="form.recipient"
          required
          maxlength="30"
          placeholder="真实收货姓名" /></label
      ><label class="field"
        ><span>联系电话</span
        ><input
          v-model="form.phone"
          required
          type="tel"
          pattern="1[0-9]{10}"
          maxlength="11"
          placeholder="11 位手机号码" /></label
      ><label class="field"
        ><span>省 / 直辖市</span
        ><input
          v-model="form.province"
          required
          maxlength="30"
          placeholder="例如：浙江省" /></label
      ><label class="field"
        ><span>城市</span
        ><input
          v-model="form.city"
          required
          maxlength="30"
          placeholder="例如：杭州市" /></label
      ><label class="field span-2"
        ><span>区 / 县</span
        ><input
          v-model="form.district"
          required
          maxlength="30"
          placeholder="例如：西湖区" /></label
      ><label class="field span-2"
        ><span>详细地址</span
        ><textarea
          v-model="form.detail"
          required
          maxlength="200"
          placeholder="街道、门牌号、楼栋与房间号"
        ></textarea></label
      ><label class="check-label span-2"
        ><input
          v-model="form.isDefault"
          type="checkbox"
        />设为默认收货地址</label
      >
    </div>
    <div class="form-actions">
      <button
        type="button"
        class="btn btn-ghost"
        :disabled="busy"
        @click="emit('cancel')"
      >
        取消</button
      ><button class="btn" :disabled="busy">
        {{ busy ? "保存中…" : "保存地址" }}
      </button>
    </div>
  </form>
</template>
