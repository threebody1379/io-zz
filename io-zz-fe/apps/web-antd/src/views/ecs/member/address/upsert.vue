<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, MemberAddressDTO, WebOption } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Checkbox,
  Form,
  Input,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getMemberAddressDetailApi,
  getMemberAddressStatusOptions,
  upsertMemberAddressApi,
} from '#/api';
import { createMobileRule } from '#/utils/validate';

import MemberSelect from '../components/member-select.vue';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

const props = defineProps<{
  id?: number;
  /** 会员ID（详情内嵌进入时固定会员，隐藏会员选择） */
  memberId?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  detail: string;
  id?: number;
  isDefault: boolean;
  memberId?: number;
  receiverName: string;
  receiverPhone: string;
  status?: EnableStatus;
  /** 省市区镇选择（名称 + 编码，来自 RegionPicker） */
  region: RegionValue;
}>({
  memberId: undefined,
  receiverName: '',
  receiverPhone: '',
  region: {},
  detail: '',
  isDefault: false,
  status: 'ENABLE',
});

/** 编辑前是否为默认地址（用于计算 enabled/disabled 增量） */
const originDefault = ref(false);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  memberId: [{ required: true, message: '请选择会员', trigger: 'change' }],
  receiverName: [{ required: true, message: '请输入收货人', trigger: 'blur' }],
  receiverPhone: [
    { required: true, message: '请输入收货电话', trigger: 'blur' },
    createMobileRule(),
  ],
  detail: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 省市区为组合控件（RegionPicker），Form 校验无法覆盖，提交前手动校验 */
function validateRegion(): boolean {
  const { province, city, district } = editForm.region;
  if (!province || !city || !district) {
    message.error('请选择省 / 市 / 区(县)');
    return false;
  }
  return true;
}

const statusOptions = ref<WebOption[]>([]);

/** 默认地址变更：按增量语义提交特性位 */
const featureDiff = computed(() => {
  if (editForm.isDefault === originDefault.value) return {};
  return editForm.isDefault
    ? { enabledFeatures: ['DEFAULT' as const] }
    : { disabledFeatures: ['DEFAULT' as const] };
});

function resetForm() {
  editForm.id = undefined;
  editForm.memberId = props.memberId;
  editForm.receiverName = '';
  editForm.receiverPhone = '';
  editForm.region = {};
  editForm.detail = '';
  editForm.isDefault = false;
  editForm.status = 'ENABLE';
  originDefault.value = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail: MemberAddressDTO = await getMemberAddressDetailApi(
        id as number,
      );
      editForm.id = detail.id;
      editForm.memberId = detail.memberId;
      editForm.receiverName = detail.receiverName ?? '';
      editForm.receiverPhone = detail.receiverPhone ?? '';
      // 省市区镇名称 + 编码整体回填（历史数据无编码时名称仍保留，RegionPicker 以 placeholder 展示）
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
      editForm.detail = detail.detail ?? '';
      editForm.isDefault = detail.features?.includes('DEFAULT') ?? false;
      editForm.status = detail.status ?? 'ENABLE';
      originDefault.value = editForm.isDefault;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberAddressStatusOptions().then((options) => {
  statusOptions.value = options;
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
  if (!validateRegion()) {
    return false;
  }
  saving.value = true;
  try {
    await upsertMemberAddressApi({
      memberId: editForm.memberId as number,
      receiverName: editForm.receiverName,
      receiverPhone: editForm.receiverPhone,
      province: editForm.region.province,
      provinceCode: editForm.region.provinceCode,
      city: editForm.region.city,
      cityCode: editForm.region.cityCode,
      district: editForm.region.district,
      districtCode: editForm.region.districtCode,
      town: editForm.region.town,
      townCode: editForm.region.townCode,
      detail: editForm.detail,
      status: editForm.status,
      ...featureDiff.value,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    });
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
      message="地址说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>
            每个会员可维护多个地址，默认地址唯一（设置默认时自动清掉该会员其它地址的默认位）。
          </li>
          <li>收货电话加密存储，列表/详情展示为明文。</li>
          <li>
            所在地区通过行政区划组件选择（省/市/区必选，镇/乡/街道选填），各级编码随地址一并保存。
          </li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item v-if="!props.memberId" label="会员" name="memberId">
        <MemberSelect v-model:value="editForm.memberId" />
      </Form.Item>
      <Form.Item label="收货人" name="receiverName">
        <Input
          v-model:value="editForm.receiverName"
          placeholder="请输入收货人"
        />
      </Form.Item>
      <Form.Item label="收货电话" name="receiverPhone">
        <Input
          v-model:value="editForm.receiverPhone"
          placeholder="请输入收货电话"
        />
      </Form.Item>
      <Form.Item label="所在地区" :required="true">
        <RegionPicker v-model="editForm.region" />
      </Form.Item>
      <Form.Item label="详细地址" name="detail">
        <Input v-model:value="editForm.detail" placeholder="请输入详细地址" />
      </Form.Item>
      <Form.Item label="默认地址" name="isDefault">
        <Checkbox v-model:checked="editForm.isDefault">设为默认地址</Checkbox>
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
    </Form>
  </Spin>
</template>
