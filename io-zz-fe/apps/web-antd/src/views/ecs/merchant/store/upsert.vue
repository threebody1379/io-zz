<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

import type {
  EnableStatus,
  MerchantAttachmentInput,
  MerchantDTO,
  MerchantStoreFeature,
  MerchantStoreUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Checkbox,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getMerchantListApi,
  getMerchantStoreDetailApi,
  getMerchantStoreStatusOptions,
  getMerchantStoreWebOptionsApi,
  upsertMerchantStoreApi,
} from '#/api';

import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import ImageUploader from '#/components/uploader/ImageUploader.vue';

import MerchantAttachmentManager from '../merchant/MerchantAttachmentManager.vue';

const props = defineProps<{
  /** 门店ID，不传表示新增 */
  id?: number;
  /** 新增时预选的归属商户（从商户详情页 / 列表筛选带入） */
  merchantId?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  attachments: MerchantAttachmentInput[];
  businessHours?: string;
  code?: string;
  contactName?: string;
  description?: string;
  detail?: string;
  features: MerchantStoreFeature[];
  id?: number;
  latitude?: number;
  logo?: string;
  longitude?: number;
  merchantId?: number;
  name: string;
  phone?: string;
  poiId?: string;
  poiName?: string;
  priority: number;
  region: RegionValue;
  status: EnableStatus;
}>({
  attachments: [],
  features: [],
  name: '',
  priority: 0,
  region: {},
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入门店名称', trigger: 'blur' }],
  merchantId: [{ required: true, message: '请选择归属商户', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);
const merchantOptions = ref<MerchantDTO[]>([]);

/** 编辑前的门店能力，用于按增量语义提交特性位 */
const originFeatures = ref<MerchantStoreFeature[]>([]);
const featureDiff = computed(() => {
  const enabledFeatures = editForm.features.filter(
    (e) => !originFeatures.value.includes(e),
  );
  const disabledFeatures = originFeatures.value.filter(
    (e) => !editForm.features.includes(e),
  );
  return { enabledFeatures, disabledFeatures };
});

function resetForm() {
  editForm.id = undefined;
  editForm.merchantId = props.merchantId;
  editForm.name = '';
  editForm.code = undefined;
  editForm.logo = undefined;
  editForm.contactName = undefined;
  editForm.phone = undefined;
  editForm.businessHours = undefined;
  editForm.region = {};
  editForm.detail = undefined;
  editForm.longitude = undefined;
  editForm.latitude = undefined;
  editForm.poiId = undefined;
  editForm.poiName = undefined;
  editForm.description = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  editForm.features = [];
  editForm.attachments = [];
  originFeatures.value = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getMerchantStoreDetailApi(id as number);
      editForm.id = detail.id;
      editForm.merchantId = detail.merchantId;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.logo = detail.logo || undefined;
      editForm.contactName = detail.contactName || undefined;
      editForm.phone = detail.phone || undefined;
      editForm.businessHours = detail.businessHours || undefined;
      editForm.region = {
        province: detail.province,
        provinceCode: detail.provinceCode,
        city: detail.city,
        cityCode: detail.cityCode,
        district: detail.district,
        districtCode: detail.districtCode,
        town: detail.town,
        townCode: detail.townCode,
      };
      editForm.detail = detail.detail || undefined;
      editForm.longitude = detail.longitude;
      editForm.latitude = detail.latitude;
      editForm.poiId = detail.poiId || undefined;
      editForm.poiName = detail.poiName || undefined;
      editForm.description = detail.description || undefined;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
      editForm.features = detail.features ? [...detail.features] : [];
      originFeatures.value = [...editForm.features];
      editForm.attachments = (detail.attachments ?? []).map((a) => ({
        name: a.name,
        usageType: a.usageType,
        fileType: a.fileType,
        url: a.url,
        priority: a.priority,
      }));
    } catch {
      message.error('门店详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMerchantStoreStatusOptions().then((options) => {
  statusOptions.value = options;
});

getMerchantStoreWebOptionsApi()
  .then((groups) => {
    featureOptions.value = groups.features ?? [];
    usageOptions.value = groups.usageTypes ?? [];
  })
  .catch(() => {
    // 字典失败时用表单内兜底，不阻塞录入
  });

getMerchantListApi({ limitSize: 200 })
  .then((list) => {
    merchantOptions.value = list;
  })
  .catch(() => {
    // 商户下拉失败不阻塞其它字段录入
  });

/** 提交新增/修改（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  if (!editForm.merchantId) {
    message.error('请选择归属商户');
    return false;
  }
  saving.value = true;
  try {
    const params: MerchantStoreUpsertParams = {
      merchantId: editForm.merchantId,
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      attachments: editForm.attachments,
      enabledFeatures: featureDiff.value.enabledFeatures,
      disabledFeatures: featureDiff.value.disabledFeatures,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.logo !== undefined) params.logo = editForm.logo;
    if (editForm.contactName !== undefined) params.contactName = editForm.contactName;
    if (editForm.phone !== undefined) params.phone = editForm.phone;
    if (editForm.businessHours !== undefined)
      params.businessHours = editForm.businessHours;
    if (editForm.detail !== undefined) params.detail = editForm.detail;
    if (editForm.longitude !== undefined) params.longitude = editForm.longitude;
    if (editForm.latitude !== undefined) params.latitude = editForm.latitude;
    if (editForm.poiId !== undefined) params.poiId = editForm.poiId;
    if (editForm.poiName !== undefined) params.poiName = editForm.poiName;
    if (editForm.description !== undefined)
      params.description = editForm.description;
    const region = editForm.region;
    if (region.province) {
      params.province = region.province;
      params.provinceCode = region.provinceCode;
      params.city = region.city;
      params.cityCode = region.cityCode;
      params.district = region.district;
      params.districtCode = region.districtCode;
      params.town = region.town;
      params.townCode = region.townCode;
    }

    await upsertMerchantStoreApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="门店说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>一个商户可拥有多个门店，归属商户与门店编码创建后均不可修改。</li>
          <li>门店编码即线下支付渠道门店号（微信 store_info.id / 支付宝 store_id），请谨慎填写。</li>
          <li>门头图、门店环境图作为门店附件挂在本页；营业执照等证照挂在商户主体。</li>
        </ul>
      </template>
    </Alert>

    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="归属商户" name="merchantId">
        <Select
          v-model:value="editForm.merchantId"
          :disabled="isEdit"
          placeholder="请选择归属商户"
          :options="
            merchantOptions.map((item) => ({
              label: item.name,
              value: item.id,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="门店名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入门店名称" />
      </Form.Item>
      <Form.Item label="门店编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（线下支付门店号，创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="门头图" name="logo">
        <ImageUploader
          v-model="editForm.logo"
          biz-type="store-logo"
          tip="上传门头图后获得访问地址，保存时提交"
        />
      </Form.Item>
      <Form.Item label="门店联系人" name="contactName">
        <Input
          v-model:value="editForm.contactName"
          placeholder="请输入门店联系人"
        />
      </Form.Item>
      <Form.Item label="门店电话" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入门店电话" />
      </Form.Item>
      <Form.Item label="营业时间" name="businessHours">
        <Input
          v-model:value="editForm.businessHours"
          placeholder="如 09:00-22:00"
        />
      </Form.Item>
      <Form.Item label="省 / 市 / 区(县) / 镇">
        <RegionPicker v-model="editForm.region" />
      </Form.Item>
      <Form.Item label="详细地址" name="detail">
        <Input v-model:value="editForm.detail" placeholder="请输入门牌号 / 街道" />
      </Form.Item>
      <Form.Item label="经度 / 纬度">
        <div class="flex items-center gap-2">
          <InputNumber
            v-model:value="editForm.longitude"
            class="w-full"
            placeholder="经度"
          />
          <span class="text-muted-foreground">/</span>
          <InputNumber
            v-model:value="editForm.latitude"
            class="w-full"
            placeholder="纬度"
          />
        </div>
      </Form.Item>
      <Form.Item label="POI 名称" name="poiName">
        <Input v-model:value="editForm.poiName" placeholder="地图选点地点名（选填）" />
      </Form.Item>
      <Form.Item label="POI ID" name="poiId">
        <Input v-model:value="editForm.poiId" placeholder="高德 POI ID（选填）" />
      </Form.Item>
      <Form.Item label="门店能力" name="features">
        <Checkbox.Group
          v-model:value="editForm.features"
          :options="
            featureOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="门店附件" name="attachments">
        <MerchantAttachmentManager
          v-model="editForm.attachments"
          :usage-options="usageOptions"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="门店说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入门店说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
