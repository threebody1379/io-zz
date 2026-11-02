<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MerchantAttachmentInput,
  MerchantFeature,
  MerchantType,
  MerchantUpsertParams,
  WebOption,
} from '#/api';
import type { MapPoint } from '#/components/map-picker/MapPicker.vue';
import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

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
  getMerchantDetailApi,
  getMerchantStatusOptions,
  getMerchantWebOptionsApi,
  upsertMerchantApi,
} from '#/api';
import MapPicker from '#/components/map-picker/MapPicker.vue';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import ImageUploader from '#/components/uploader/ImageUploader.vue';

import MerchantAttachmentManager from './MerchantAttachmentManager.vue';

/** 编辑时的商户 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 全部门店能力（用于回填时算出需显式关闭的项） */
const ALL_FEATURES: MerchantFeature[] = ['SELF_PICKUP', 'DELIVERY'];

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
  features: MerchantFeature[];
  id?: number;
  latitude?: number;
  logo?: string;
  longitude?: number;
  name: string;
  phone?: string;
  /** 高德 POI ID（地图选点选中具体地点时有值） */
  poiId?: string;
  /** POI 名称 */
  poiName?: string;
  priority: number;
  /** 省市区镇（名称 + 编码，由 RegionPicker 维护） */
  region: RegionValue;
  status: EnableStatus;
  type?: MerchantType;
}>({
  attachments: [],
  name: '',
  priority: 0,
  status: 'ENABLE',
  features: [],
  region: {},
});

/** 地图选点值：与表单经纬度双向同步（address 仅展示，不提交） */
const mapPoint = computed<MapPoint>({
  get: () => ({
    longitude: editForm.longitude,
    latitude: editForm.latitude,
    poiId: editForm.poiId,
    poiName: editForm.poiName,
  }),
  set: (value) => {
    editForm.longitude = value.longitude;
    editForm.latitude = value.latitude;
    editForm.poiId = value.poiId;
    editForm.poiName = value.poiName;
  },
});

/** 地图选点的地区上下文：把已选的省市区带进弹窗，定位地图并限定搜索范围 */
const mapRegion = computed(() => ({
  province: editForm.region.province,
  city: editForm.region.city,
  district: editForm.region.district,
}));

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入商户名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 下拉字典 */
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.type = undefined;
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
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getMerchantDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.type = detail.type;
      editForm.logo = detail.logo || undefined;
      editForm.contactName = detail.contactName || undefined;
      editForm.phone = detail.phone || undefined;
      editForm.businessHours = detail.businessHours || undefined;
      // 省市区镇名称 + 编码整体回填；
      // 历史数据无编码时 RegionPicker 反查不到路径，以 placeholder 展示原文本，不阻塞保存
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
      editForm.features = detail.features ?? [];
      editForm.attachments = (detail.attachments ?? []).map((a) => ({
        name: a.name,
        usageType: a.usageType,
        fileType: a.fileType,
        url: a.url,
        priority: a.priority,
      }));
    } catch {
      message.error('商户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMerchantStatusOptions().then((options) => {
  statusOptions.value = options;
});

getMerchantWebOptionsApi()
  .then((groups) => {
    typeOptions.value = groups.types ?? [];
    featureOptions.value = groups.features ?? [];
    usageOptions.value = groups.usageTypes ?? [];
  })
  .catch(() => {
    // 字典失败时用表单内兜底，不阻塞录入
  });

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    // 编辑时未选中的能力必须显式关闭（后端按位叠加）
    const disabledFeatures = ALL_FEATURES.filter(
      (feature) => !editForm.features.includes(feature),
    );
    const params: MerchantUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      enabledFeatures: editForm.features,
      disabledFeatures,
      // 全量覆盖：始终提交当前附件列表
      attachments: editForm.attachments,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.type !== undefined) params.type = editForm.type;
    if (editForm.logo !== undefined) params.logo = editForm.logo;
    if (editForm.contactName !== undefined)
      params.contactName = editForm.contactName;
    if (editForm.phone !== undefined) params.phone = editForm.phone;
    if (editForm.businessHours !== undefined)
      params.businessHours = editForm.businessHours;
    // 省市区镇由 RegionPicker 维护，名称与编码成对提交
    const { region } = editForm;
    if (region.province !== undefined) params.province = region.province;
    if (region.provinceCode !== undefined)
      params.provinceCode = region.provinceCode;
    if (region.city !== undefined) params.city = region.city;
    if (region.cityCode !== undefined) params.cityCode = region.cityCode;
    if (region.district !== undefined) params.district = region.district;
    if (region.districtCode !== undefined)
      params.districtCode = region.districtCode;
    if (region.town !== undefined) params.town = region.town;
    if (region.townCode !== undefined) params.townCode = region.townCode;
    if (editForm.detail !== undefined) params.detail = editForm.detail;
    if (editForm.longitude !== undefined) params.longitude = editForm.longitude;
    if (editForm.latitude !== undefined) params.latitude = editForm.latitude;
    if (editForm.poiId !== undefined) params.poiId = editForm.poiId;
    if (editForm.poiName !== undefined) params.poiName = editForm.poiName;
    if (editForm.description !== undefined)
      params.description = editForm.description;

    await upsertMerchantApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="商户说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>一商户对应一门店，商户编码即门店编码，创建后不可修改。</li>
          <li>线下支付时该编码会作为门店号透传给支付渠道。</li>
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
      <Form.Item label="商户名称" name="name">
        <Input
          v-model:value="editForm.name"
          placeholder="请输入商户/门店名称"
        />
      </Form.Item>
      <Form.Item label="商户编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="商户类型" name="type">
        <Select
          v-model:value="editForm.type"
          allow-clear
          placeholder="请选择商户类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="门头图" name="logo">
        <ImageUploader
          v-model="editForm.logo"
          biz-type="merchant-logo"
          tip="上传门头图/Logo 后获得访问地址，保存时提交"
          upload-text="上传门头图"
        />
      </Form.Item>
      <Form.Item label="联系人" name="contactName">
        <Input
          v-model:value="editForm.contactName"
          placeholder="请输入联系人"
        />
      </Form.Item>
      <Form.Item label="联系电话" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入联系电话" />
      </Form.Item>
      <Form.Item label="营业时间" name="businessHours">
        <Input
          v-model:value="editForm.businessHours"
          placeholder="如 09:00-22:00，多时段用逗号分隔"
        />
      </Form.Item>

      <div class="mb-2 text-xs text-muted-foreground">门店地址</div>
      <Form.Item label="所在地区" name="region">
        <RegionPicker v-model="editForm.region" />
      </Form.Item>
      <Form.Item label="详细地址" name="detail">
        <Input v-model:value="editForm.detail" placeholder="门牌号/街道" />
      </Form.Item>
      <Form.Item label="门店位置" name="longitude">
        <MapPicker v-model="mapPoint" :region="mapRegion" />
      </Form.Item>

      <Form.Item label="门店能力" name="features">
        <Checkbox.Group v-model:value="editForm.features">
          <Checkbox
            v-for="option in featureOptions"
            :key="option.code"
            :value="option.code"
          >
            {{ option.name }}
          </Checkbox>
        </Checkbox.Group>
      </Form.Item>

      <Form.Item label="附件" name="attachments">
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
      <Form.Item label="商户说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入商户说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
