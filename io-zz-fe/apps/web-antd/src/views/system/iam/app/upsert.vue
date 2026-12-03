<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AppItemParams,
  AppLoginType,
  AppOs,
  AppDomainType,
  EnableStatus,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Button, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getAppDetailApi,
  getAppLoginTypeOptions,
  getAppOsOptions,
  getAppStatusOptions,
  getAppDomainTypeOptions,
  upsertAppApi,
} from '#/api';

/** 编辑时的应用 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  accessTokenTtl?: number;
  allowLoginTypes?: AppLoginType[];
  appSecret?: string;
  code: string;
  domainType?: AppDomainType;
  id?: number;
  name: string;
  refreshTokenTtl?: number;
  status?: EnableStatus;
}>({
  domainType: 'EMPLOYEE',
  code: '',
  name: '',
  status: 'ENABLE',
});

/** token 有效期（秒）正整数校验：留空使用全局默认 */
function validateTtl(_rule: unknown, value: number | null) {
  if (value == null) {
    return Promise.resolve();
  }
  return Number.isInteger(value) && value > 0
    ? Promise.resolve()
    : Promise.reject(new Error('请输入大于 0 的整数秒'));
}

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入应用编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入应用名称', trigger: 'blur' }],
  domainType: [{ required: true, message: '请选择领域类型', trigger: 'change' }],
  accessTokenTtl: [{ validator: validateTtl, trigger: 'change' }],
  refreshTokenTtl: [{ validator: validateTtl, trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 登录方式/状态下拉选项（web-options 缓存，含内置兜底） */
const loginTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const appDomainTypeOptions = ref<WebOption[]>([]);
const osOptions = ref<WebOption[]>([]);

/** 各端发布项编辑行（_key 用于列表渲染稳定标识，不入参提交） */
let rowSeq = 0;
interface ItemRow {
  /** 列表渲染稳定标识，不入参提交 */
  _key: number;
  /** 发布项 ID：编辑已有行时存在 */
  id?: number;
  /** 平台(OS)：行内允许未选（提交前校验必填） */
  os?: AppOs;
  latestVersion?: string;
  minSupportedVersion?: string;
  status: EnableStatus;
}
const itemRows = ref<ItemRow[]>([]);

/** 平台(OS)选项：禁用已被本应用其他行占用的平台（后端保证同应用同平台唯一） */
function osRowOptions(currentIndex: number) {
  return osOptions.value.map((item) => ({
    label: item.name,
    value: item.code,
    disabled: itemRows.value.some(
      (row, index) => index !== currentIndex && row.os === item.code,
    ),
  }));
}

/** 添加一行发布项（新增行，保存后由后端生成 id 并绑定当前应用） */
function addItemRow() {
  itemRows.value.push({ _key: ++rowSeq, os: undefined, status: 'ENABLE' });
}

/** 移除一行：已保存行（带 id）后端仅支持新增/修改，提示后保留 */
function removeItemRow(index: number) {
  const row = itemRows.value[index];
  if (!row) {
    return;
  }
  if (row.id != null) {
    message.warning(
      '已保存的发布项暂不支持删除（后端仅支持新增/修改），如需下线可改为停用',
    );
    return;
  }
  itemRows.value.splice(index, 1);
}

/** 校验发布项：有内容行必须选平台，且同一平台仅一条 */
function validateItems(): boolean {
  const nonEmpty = itemRows.value.filter(
    (row) =>
      row.os || row.latestVersion?.trim() || row.minSupportedVersion?.trim(),
  );
  if (nonEmpty.some((row) => !row.os)) {
    message.warning('发布项请选择平台(OS)，或移除空行');
    return false;
  }
  const osList = nonEmpty.map((row) => row.os as AppOs);
  if (new Set(osList).size !== osList.length) {
    message.warning('同一应用同一平台仅可配置一条发布项');
    return false;
  }
  return true;
}

/** 生成提交的 items：仅业务字段，审计/appId/config 一律不带 */
function buildItemsPayload(): AppItemParams[] {
  return itemRows.value
    .filter((row) => row.os)
    .map(({ id, os, latestVersion, minSupportedVersion, status }) => ({
      ...(id ? { id } : {}),
      os: os as AppOs,
      ...(latestVersion?.trim() ? { latestVersion: latestVersion.trim() } : {}),
      ...(minSupportedVersion?.trim()
        ? { minSupportedVersion: minSupportedVersion.trim() }
        : {}),
      ...(status ? { status } : {}),
    }));
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.appSecret = undefined;
  editForm.domainType = 'EMPLOYEE';
  editForm.allowLoginTypes = undefined;
  editForm.accessTokenTtl = undefined;
  editForm.refreshTokenTtl = undefined;
  editForm.status = 'ENABLE';
  itemRows.value = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getAppDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.domainType = detail.domainType ?? 'EMPLOYEE';
      editForm.allowLoginTypes = detail.allowLoginTypes;
      editForm.accessTokenTtl = detail.accessTokenTtl;
      editForm.refreshTokenTtl = detail.refreshTokenTtl;
      editForm.status = detail.status ?? 'ENABLE';
      // 各端发布项回填（detail 已携带 needItems=true 返回 items）
      itemRows.value = (detail.items ?? []).map((item) => ({
        _key: ++rowSeq,
        id: item.id,
        os: item.os,
        latestVersion: item.latestVersion,
        minSupportedVersion: item.minSupportedVersion,
        status: item.status ?? 'ENABLE',
      }));
      // 应用密钥为敏感凭证：编辑模式不回显，留空表示不修改
    } catch {
      message.error('应用详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getAppLoginTypeOptions().then((options) => {
  loginTypeOptions.value = options;
});
getAppStatusOptions().then((options) => {
  statusOptions.value = options;
});
getAppDomainTypeOptions().then((options) => {
  appDomainTypeOptions.value = options;
});
getAppOsOptions().then((options) => {
  osOptions.value = options;
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  if (!validateItems()) {
    return false;
  }
  saving.value = true;
  try {
    // 审计字段规范：新增/编辑不传创建人/时间、修改人/时间等任何审计字段，
    // 由后端从登录上下文注入（见 #/api/common 顶部约定）
    await upsertAppApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      domainType: editForm.domainType as AppDomainType,
      // 密钥：新增留空由后端自动生成；编辑留空表示不修改
      ...(editForm.appSecret?.trim() ? { appSecret: editForm.appSecret.trim() } : {}),
      ...(editForm.allowLoginTypes?.length
        ? { allowLoginTypes: editForm.allowLoginTypes }
        : {}),
      ...(editForm.accessTokenTtl != null
        ? { accessTokenTtl: editForm.accessTokenTtl }
        : {}),
      ...(editForm.refreshTokenTtl != null
        ? { refreshTokenTtl: editForm.refreshTokenTtl }
        : {}),
      status: editForm.status as EnableStatus,
      ...(buildItemsPayload().length ? { items: buildItemsPayload() } : {}),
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
    <Form
      ref="editFormRef"
      :label-col="{ span: 8 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 16 }"
    >
      <Form.Item label="应用编码" name="code">
        <!-- 编码为应用唯一标识（登录 appCode、资源归属均引用），编辑模式不允许修改 -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="请输入应用编码（如 ops-console）"
        />
      </Form.Item>
      <Form.Item label="应用名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入应用名称" />
      </Form.Item>
      <Form.Item label="领域类型" name="domainType">
        <Select
          v-model:value="editForm.domainType"
          :options="appDomainTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择领域类型"
        />
      </Form.Item>
      <Form.Item label="应用密钥" name="appSecret">
        <Input.Password
          v-model:value="editForm.appSecret"
          :placeholder="
            isEdit ? '留空表示不修改' : '留空由后端自动生成（新增后请及时保存）'
          "
        />
      </Form.Item>
      <Form.Item label="允许登录方式" name="allowLoginTypes">
        <Select
          v-model:value="editForm.allowLoginTypes"
          allow-clear
          mode="multiple"
          placeholder="不选表示不限制登录方式"
          :options="loginTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="accessToken 有效期" name="accessTokenTtl">
        <InputNumber
          v-model:value="editForm.accessTokenTtl"
          :min="1"
          :precision="0"
          class="w-full"
          placeholder="单位：秒，留空使用全局默认"
        />
      </Form.Item>
      <Form.Item label="refreshToken 有效期" name="refreshTokenTtl">
        <InputNumber
          v-model:value="editForm.refreshTokenTtl"
          :min="1"
          :precision="0"
          class="w-full"
          placeholder="单位：秒，留空使用全局默认"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <!-- 各端发布项：随应用一并新增/修改（后端同一应用同一平台仅一条） -->
      <div class="mb-4 rounded border border-dashed p-3">
        <div class="mb-2 text-sm font-medium">
          各端发布项（{{ itemRows.length }}）
        </div>
        <div v-if="itemRows.length" class="mb-2 flex flex-col gap-2">
          <div
            v-for="(row, index) in itemRows"
            :key="row._key"
            class="flex flex-wrap items-center gap-2"
          >
            <Select
              v-model:value="row.os"
              style="width: 140px"
              :disabled="row.id != null"
              :options="osRowOptions(index)"
              placeholder="平台(OS)"
            />
            <Input
              v-model:value="row.latestVersion"
              style="width: 110px"
              placeholder="最新版本"
            />
            <Input
              v-model:value="row.minSupportedVersion"
              style="width: 130px"
              placeholder="最小可用版本"
            />
            <Select
              v-model:value="row.status"
              style="width: 96px"
              :options="
                statusOptions.map((item) => ({ label: item.name, value: item.code }))
              "
            />
            <Button danger size="small" @click="removeItemRow(index)">删除</Button>
          </div>
        </div>
        <Button type="dashed" block @click="addItemRow">+ 添加发布项</Button>
        <div class="mt-1 text-xs opacity-60">
          已保存行可修改版本/状态；同一平台仅一条；后端当前不支持删除已保存项，可停用下线
        </div>
      </div>
    </Form>
  </Spin>
</template>
