<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GenderType,
  MdmOrgTreeNode,
  MdmPostDTO,
  PersonIdType,
  PersonUpsertParams,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  DatePicker,
  Form,
  Input,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import {
  getMdmOrgTreeApi,
  getMdmPostListApi,
  getPersonDetailApi,
  getPersonGenderOptions,
  getPersonIdTypeOptions,
  getPersonStatusOptions,
  upsertPersonApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

/** 可显式置空的字段（与后端 NULLABLE_FIELDS 对齐；组织 / 岗位用空数组全量覆盖） */
const NULLABLE_FIELDS = [
  'birthday',
  'mobile',
  'email',
  'idNo',
  'remark',
] as const;
type NullableField = (typeof NULLABLE_FIELDS)[number];

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const detailReady = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  birthday?: dayjs.Dayjs;
  code?: string;
  email?: string;
  gender: GenderType;
  id?: number;
  idNo?: string;
  idType: PersonIdType;
  mobile?: string;
  name: string;
  orgIds: number[];
  postIds: number[];
  remark?: string;
  status: EnableStatus;
}>({
  name: '',
  code: undefined,
  gender: 'OTHER',
  birthday: undefined,
  mobile: undefined,
  email: undefined,
  idType: 'ID_CARD',
  idNo: undefined,
  orgIds: [],
  postIds: [],
  remark: undefined,
  status: 'ENABLE',
});

/** 编辑时详情原始值，用于判断哪些字段被用户清空 */
const initialNullable = reactive<Record<string, any>>({});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入人员姓名', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const genderOptions = ref<WebOption[]>([]);
const idTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const orgTree = ref<MdmOrgTreeNode[]>([]);
const postOptions = ref<MdmPostDTO[]>([]);

function toTreeSelectData(nodes: MdmOrgTreeNode[]): any[] {
  return nodes.map((node) => ({
    title: node.name,
    value: node.id,
    disabled: node.status === 'DISABLE',
    children: node.children?.length ? toTreeSelectData(node.children) : undefined,
  }));
}

function isEmpty(value: any) {
  return value === undefined || value === null || value === '';
}

async function loadOptions() {
  await Promise.all([
    getPersonGenderOptions()
      .then((options) => {
        genderOptions.value = options;
      })
      .catch(() => {}),
    getPersonIdTypeOptions()
      .then((options) => {
        idTypeOptions.value = options;
      })
      .catch(() => {}),
    getPersonStatusOptions()
      .then((options) => {
        statusOptions.value = options;
      })
      .catch(() => {}),
    getMdmOrgTreeApi({ limitSize: 2000 })
      .then((tree) => {
        orgTree.value = tree ?? [];
      })
      .catch(() => {
        orgTree.value = [];
      }),
    getMdmPostListApi({ status: 'ENABLE', limitSize: 2000 })
      .then((posts) => {
        postOptions.value = posts ?? [];
      })
      .catch(() => {
        postOptions.value = [];
      }),
  ]);
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.gender = 'OTHER';
  editForm.birthday = undefined;
  editForm.mobile = undefined;
  editForm.email = undefined;
  editForm.idType = 'ID_CARD';
  editForm.idNo = undefined;
  editForm.orgIds = [];
  editForm.postIds = [];
  editForm.remark = undefined;
  editForm.status = 'ENABLE';
  NULLABLE_FIELDS.forEach((field) => {
    delete initialNullable[field];
  });
  detailReady.value = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    loading.value = true;
    try {
      await loadOptions();
      if (!isEdit.value) return;
      const detail = await getPersonDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.gender = detail.gender ?? 'OTHER';
      editForm.birthday = detail.birthday ? dayjs(detail.birthday) : undefined;
      editForm.mobile = detail.mobile || undefined;
      editForm.email = detail.email || undefined;
      editForm.idType = detail.idType ?? 'ID_CARD';
      editForm.idNo = detail.idNo || undefined;
      editForm.orgIds = (detail.orgs || []).map((item) => item.id).filter((id): id is number => id !== undefined);
      editForm.postIds = (detail.posts || []).map((item) => item.id).filter((id): id is number => id !== undefined);
      editForm.remark = detail.remark || undefined;
      editForm.status = detail.status ?? 'ENABLE';
      NULLABLE_FIELDS.forEach((field) => {
        initialNullable[field] = editForm[field];
      });
      detailReady.value = true;
    } catch {
      message.error('人员详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 由抽屉底栏按钮调用 */
async function submit(): Promise<boolean> {
  if (isEdit.value && !detailReady.value) {
    message.error('详情未加载完成，不能提交');
    return false;
  }
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }

  saving.value = true;
  try {
    const params: PersonUpsertParams = {
      name: editForm.name.trim(),
      gender: editForm.gender,
      idType: editForm.idType,
      status: editForm.status,
      // 多组织 / 多岗位全量覆盖：始终提交当前表单值，空数组表示清空
      orgIds: [...editForm.orgIds],
      postIds: [...editForm.postIds],
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code?.trim()) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code.trim();
    }
    if (editForm.birthday) params.birthday = editForm.birthday.format('YYYY-MM-DD');
    if (editForm.mobile?.trim()) params.mobile = editForm.mobile.trim();
    if (editForm.email?.trim()) params.email = editForm.email.trim();
    if (editForm.idNo?.trim()) params.idNo = editForm.idNo.trim();
    if (editForm.remark?.trim()) params.remark = editForm.remark.trim();

    // 原值有、现值空：显式声明置空（不传表示不修改）
    const updateNullFields: NullableField[] = [];
    if (isEdit.value) {
      NULLABLE_FIELDS.forEach((field) => {
        if (!isEmpty(initialNullable[field]) && isEmpty(editForm[field])) {
          updateNullFields.push(field);
        }
      });
    }
    if (updateNullFields.length) params.updateNullFields = updateNullFields;

    await upsertPersonApi(params);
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
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="姓名" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入人员姓名" />
      </Form.Item>
      <Form.Item label="人员编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="性别" name="gender">
        <Select
          v-model:value="editForm.gender"
          :options="genderOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="出生日期" name="birthday">
        <DatePicker
          v-model:value="editForm.birthday"
          class="w-full"
          format="YYYY-MM-DD"
          placeholder="请选择出生日期"
        />
      </Form.Item>
      <Form.Item label="手机号" name="mobile">
        <Input v-model:value="editForm.mobile" placeholder="请输入手机号" />
      </Form.Item>
      <Form.Item label="邮箱" name="email">
        <Input v-model:value="editForm.email" placeholder="请输入邮箱" />
      </Form.Item>
      <Form.Item label="证件类型" name="idType">
        <Select
          v-model:value="editForm.idType"
          :options="idTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="证件号码" name="idNo">
        <Input v-model:value="editForm.idNo" placeholder="请输入证件号码" />
      </Form.Item>
      <Form.Item label="所属组织" name="orgIds">
        <TreeSelect
          v-model:value="editForm.orgIds"
          allow-clear
          multiple
          placeholder="可多选组织"
          tree-default-expand-all
          :tree-data="toTreeSelectData(orgTree)"
        />
      </Form.Item>
      <Form.Item label="岗位" name="postIds">
        <Select
          v-model:value="editForm.postIds"
          allow-clear
          mode="multiple"
          placeholder="可多选岗位"
          :options="
            postOptions.map((item) => ({ label: item.name, value: item.id }))
          "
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
      <Form.Item label="备注" name="remark">
        <Input.TextArea v-model:value="editForm.remark" :rows="3" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
