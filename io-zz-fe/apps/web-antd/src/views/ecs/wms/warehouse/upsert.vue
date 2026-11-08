<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  WebOption,
  WmsWarehouseType,
  WmsWarehouseUpsertParams,
} from '#/api';
import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select } from 'ant-design-vue';

import {
  getWmsWarehouseDetailApi,
  getWmsWarehouseStatusOptions,
  getWmsWarehouseTypeOptions,
  upsertWmsWarehouseApi,
} from '#/api';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';

/** 编辑时的仓库 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  address?: string;
  code?: string;
  contactName?: string;
  contactPhone?: string;
  id?: number;
  name: string;
  /** 省市区由公共组件录入（仓库表只落名称，不存区划编码） */
  region: RegionValue;
  status?: EnableStatus;
  type?: WmsWarehouseType;
}>({
  name: '',
  code: undefined,
  type: 'SELF',
  region: {},
  address: undefined,
  contactName: undefined,
  contactPhone: undefined,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入仓库名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/**
 * 省市区为组合控件（RegionPicker），Form 校验无法覆盖，提交前手动校验。
 * 沿用手填时期的「选填」口径：允许整体不填，填了就必须选到区/县。
 */
function validateRegion(): boolean {
  const { province, city, district } = editForm.region;
  if (!province && !city && !district) return true;
  if (!province || !city || !district) {
    message.error('请选择完整的省 / 市 / 区(县)');
    return false;
  }
  return true;
}

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);
/** 仓库类型下拉选项 */
const typeOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.type = 'SELF';
  editForm.region = {};
  editForm.address = undefined;
  editForm.contactName = undefined;
  editForm.contactPhone = undefined;
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsWarehouseDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.type = detail.type ?? 'SELF';
      // 仓库表未存区划编码，公共组件按名称回退回填（匹配不到时以 placeholder 展示原文本）
      editForm.region = {
        province: detail.province || undefined,
        city: detail.city || undefined,
        district: detail.district || undefined,
      };
      editForm.address = detail.address || undefined;
      editForm.contactName = detail.contactName || undefined;
      editForm.contactPhone = detail.contactPhone || undefined;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('仓库详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsWarehouseStatusOptions().then((options) => {
  statusOptions.value = options;
});
getWmsWarehouseTypeOptions().then((options) => {
  typeOptions.value = options;
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  if (!validateRegion()) return false;
  saving.value = true;
  try {
    const params: WmsWarehouseUpsertParams = {
      name: editForm.name,
      type: editForm.type ?? 'SELF',
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    // 仓库表只存省 / 市 / 区(县) 名称；清空时显式提交空串以覆盖旧值
    const { province, city, district } = editForm.region;
    params.province = province ?? '';
    params.city = city ?? '';
    params.district = district ?? '';
    if (editForm.address !== undefined) params.address = editForm.address;
    if (editForm.contactName !== undefined)
      params.contactName = editForm.contactName;
    if (editForm.contactPhone !== undefined)
      params.contactPhone = editForm.contactPhone;
    await upsertWmsWarehouseApi(params);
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
  <Form
    ref="editFormRef"
    :label-col="{ span: 5 }"
    :model="editForm"
    :rules="editRules"
    :wrapper-col="{ span: 19 }"
  >
    <Form.Item label="仓库名称" name="name">
      <Input v-model:value="editForm.name" placeholder="请输入仓库名称" />
    </Form.Item>
    <Form.Item label="仓库编码" name="code">
      <Input
        v-model:value="editForm.code"
        :disabled="isEdit"
        placeholder="留空由系统生成（创建后不可修改）"
      />
    </Form.Item>
    <Form.Item label="仓库类型" name="type">
      <Select
        v-model:value="editForm.type"
        :options="
          typeOptions.map((item) => ({ label: item.name, value: item.code }))
        "
      />
    </Form.Item>
    <Form.Item label="所在地区">
      <RegionPicker v-model="editForm.region" :with-town="false" />
      <div class="mt-1 text-xs text-text-tertiary">
        选填；仓库仅保存省 / 市 / 区(县)
        名称，已有手填地址重新选择后可规范为区划数据。
      </div>
    </Form.Item>
    <Form.Item label="详细地址" name="address">
      <Input.TextArea
        v-model:value="editForm.address"
        :rows="2"
        placeholder="请输入详细地址"
      />
    </Form.Item>
    <Form.Item label="联系人" name="contactName">
      <Input v-model:value="editForm.contactName" placeholder="请输入联系人" />
    </Form.Item>
    <Form.Item label="联系电话" name="contactPhone">
      <Input
        v-model:value="editForm.contactPhone"
        placeholder="请输入联系电话"
      />
    </Form.Item>
    <Form.Item label="状态" name="status">
      <Select
        v-model:value="editForm.status"
        :options="
          statusOptions.map((item) => ({ label: item.name, value: item.code }))
        "
      />
    </Form.Item>
  </Form>
</template>
