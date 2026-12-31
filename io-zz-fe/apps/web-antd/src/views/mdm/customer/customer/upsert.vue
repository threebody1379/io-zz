<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CustomerAccountType,
  CustomerAddressInput,
  CustomerAttachmentInput,
  CustomerBankInput,
  CustomerCategoryTreeNode,
  CustomerContactInput,
  CustomerFileType,
  CustomerType,
  CustomerUpsertParams,
  EnableStatus,
  WebOption,
} from '#/api';
import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

import { computed, reactive, ref, watch } from 'vue';

import { Button, Divider, Form, Input, InputNumber, message, Select, Spin, Switch, Table, TabPane, Tabs, TreeSelect } from 'ant-design-vue';

import {
  getCustomerAccountTypeOptions,
  getCustomerCategoryTreeApi,
  getCustomerDetailApi,
  getCustomerFileTypeOptions,
  getCustomerStatusOptions,
  getCustomerTypeOptions,
  upsertCustomerApi,
} from '#/api';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import BackendUploader from '#/components/uploader/BackendUploader.vue';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

/** 行内唯一 key（无后端 id 的新行用于表格定位） */
let rowSeq = 0;
function genKey() {
  rowSeq += 1;
  return `row-${Date.now()}-${rowSeq}`;
}

type ContactRow = CustomerContactInput & { key: string };
type BankRow = CustomerBankInput & { key: string };
type AttachmentRow = CustomerAttachmentInput & { key: string };
/** 地址行：region 为级联控件持有值，提交时展开为省市区镇平铺字段 */
type AddressRow = CustomerAddressInput & { key: string; region: RegionValue };

/** 由平铺字段还原 RegionPicker 所需的级联值 */
function toRegionValue(row: CustomerAddressInput): RegionValue {
  return {
    province: row.province,
    provinceCode: row.provinceCode,
    city: row.city,
    cityCode: row.cityCode,
    district: row.district,
    districtCode: row.districtCode,
    town: row.town,
    townCode: row.townCode,
  };
}

/** 允许显式置空的实体属性（与后端 CUSTOMER_NULLABLE_FIELDS 对齐） */
type NullableField = 'categoryId' | 'taxNo';

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
/** 详情是否加载成功（编辑态失败时禁止提交，避免把子表当成空集合清空） */
const detailReady = ref(true);
/** 附件上传面板是否展开（默认收起，避免表单过长） */
const uploaderOpen = ref(false);
/** 子表 Tab：contact / bank / address / attachment */
const activeTab = ref('contact');

const editFormRef = ref();
const editForm = reactive<{
  address?: string;
  categoryId?: number;
  code?: string;
  customerType: CustomerType;
  id?: number;
  name: string;
  remark?: string;
  shortName?: string;
  status: EnableStatus;
  taxNo?: string;
  version?: number;
}>({
  name: '',
  code: undefined,
  shortName: undefined,
  customerType: 'ENTERPRISE',
  categoryId: undefined,
  taxNo: undefined,
  address: undefined,
  remark: undefined,
  status: 'ENABLE',
});

/** 编辑前可空字段值（识别「清空」并生成 updateNullFields） */
const initialNullable = ref<Record<NullableField, number | string | undefined>>({
  categoryId: undefined,
  taxNo: undefined,
});

/** 子表数据 */
const contacts = ref<ContactRow[]>([]);
const banks = ref<BankRow[]>([]);
const addresses = ref<AddressRow[]>([]);
const attachments = ref<AttachmentRow[]>([]);

/** 字典 */
const typeOptions = ref<WebOption[]>([]);
const accountTypeOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 分类树（上级分类候选） */
const categoryTree = ref<CustomerCategoryTreeNode[]>([]);
const treeLoading = ref(false);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入客户名称', trigger: 'blur' }],
  customerType: [{ required: true, message: '请选择客户类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

function toTreeSelectData(nodes: CustomerCategoryTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toTreeSelectData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      disabled: node.status === 'DISABLE',
      title: node.code ? `${node.name}（${node.code}）` : node.name,
      value: node.id,
    };
  });
}

const categoryTreeData = computed<TreeSelectData[]>(() =>
  toTreeSelectData(categoryTree.value),
);

async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getCustomerCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  } finally {
    treeLoading.value = false;
  }
}

function resetForm() {
  editForm.id = undefined;
  editForm.version = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.shortName = undefined;
  editForm.customerType = 'ENTERPRISE';
  editForm.categoryId = undefined;
  editForm.taxNo = undefined;
  editForm.address = undefined;
  editForm.remark = undefined;
  editForm.status = 'ENABLE';
  initialNullable.value = { categoryId: undefined, taxNo: undefined };
  contacts.value = [];
  banks.value = [];
  addresses.value = [];
  attachments.value = [];
  uploaderOpen.value = false;
  activeTab.value = 'contact';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    detailReady.value = true;
    await loadCategoryTree();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getCustomerDetailApi(id as number, {
        needContacts: true,
        needBanks: true,
        needAddresses: true,
        needAttachments: true,
      });
      editForm.id = detail.id;
      editForm.version = detail.version;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.shortName = detail.shortName || undefined;
      editForm.customerType = detail.customerType ?? 'ENTERPRISE';
      editForm.categoryId = detail.categoryId ?? undefined;
      editForm.taxNo = detail.taxNo || undefined;
      editForm.address = detail.address || undefined;
      editForm.remark = detail.remark || undefined;
      editForm.status = detail.status ?? 'ENABLE';
      initialNullable.value = {
        categoryId: detail.categoryId ?? undefined,
        taxNo: detail.taxNo || undefined,
      };
      contacts.value = (detail.contacts ?? []).map((item) => ({ ...item, key: genKey() }));
      banks.value = (detail.banks ?? []).map((item) => ({ ...item, key: genKey() }));
      addresses.value = (detail.addresses ?? []).map((item) => ({
        ...item,
        key: genKey(),
        region: toRegionValue(item),
      }));
      attachments.value = (detail.attachments ?? []).map((item) => ({ ...item, key: genKey() }));
    } catch {
      detailReady.value = false;
      message.error('客户详情加载失败，请关闭后重试');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCustomerTypeOptions().then((options) => { typeOptions.value = options; });
getCustomerAccountTypeOptions().then((options) => { accountTypeOptions.value = options; });
getCustomerFileTypeOptions().then((options) => { fileTypeOptions.value = options; });
getCustomerStatusOptions().then((options) => { statusOptions.value = options; });

/* ---------------- 子表行操作 ---------------- */

function addContact() {
  contacts.value.push({
    key: genKey(),
    name: '',
    department: undefined,
    phone: undefined,
    email: undefined,
    isPrimary: contacts.value.length === 0,
    priority: contacts.value.length,
  });
}

function removeContact(index: number) {
  contacts.value.splice(index, 1);
}

/** 主联系人互斥：勾选某行时清空其它行 */
function setPrimaryContact(index: number, checked: boolean) {
  contacts.value.forEach((row, i) => {
    row.isPrimary = i === index ? checked : false;
  });
}

function addBank() {
  banks.value.push({
    key: genKey(),
    bankName: undefined,
    bankBranch: undefined,
    accountName: undefined,
    accountNo: '',
    accountType: 'PUBLIC',
    isDefault: banks.value.length === 0,
    priority: banks.value.length,
  });
}

function removeBank(index: number) {
  banks.value.splice(index, 1);
}

/** 默认账户互斥 */
function setDefaultBank(index: number, checked: boolean) {
  banks.value.forEach((row, i) => {
    row.isDefault = i === index ? checked : false;
  });
}

function addAddress() {
  addresses.value.push({
    key: genKey(),
    region: {},
    contactName: '',
    contactPhone: undefined,
    detail: '',
    isDefault: addresses.value.length === 0,
    priority: addresses.value.length,
  });
}

function removeAddress(index: number) {
  addresses.value.splice(index, 1);
}

/** 默认地址互斥 */
function setDefaultAddress(index: number, checked: boolean) {
  addresses.value.forEach((row, i) => {
    row.isDefault = i === index ? checked : false;
  });
}

function removeAttachment(index: number) {
  attachments.value.splice(index, 1);
}

function nextAttachmentPriority() {
  return attachments.value.reduce((max, item) => Math.max(max, item.priority ?? 0), 0) + 1;
}

/* ---------------- 附件上传 ---------------- */

const pendingFiles: File[] = [];

function captureFile(file: File) {
  pendingFiles.push(file);
  return true;
}

function guessFileType(file?: File): CustomerFileType {
  const mime = file?.type ?? '';
  if (mime.startsWith('image/')) return 'IMAGE';
  if (mime.startsWith('video/')) return 'VIDEO';
  if (/\.(pdf|docx?|xlsx?|pptx?|txt|csv)$/i.test(file?.name ?? '')) return 'DOC';
  return 'OTHER';
}

function handleAttachmentUploaded(resp: { previewUrl?: string; url?: string }) {
  const file = pendingFiles.shift();
  const url = resp.previewUrl || resp.url;
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  attachments.value.push({
    key: genKey(),
    name: file?.name || '未命名附件',
    fileType: guessFileType(file),
    url,
    priority: nextAttachmentPriority(),
  });
}

/* ---------------- 提交 ---------------- */

/** 组装可空字段并登记需要置空的属性名 */
function applyNullable(params: CustomerUpsertParams, field: NullableField) {
  const value = editForm[field];
  const empty = value === undefined || value === null || (typeof value === 'string' && !value.trim());
  const initial = initialNullable.value[field];
  if (empty) {
    if (isEdit.value && initial !== undefined && initial !== null && String(initial).trim()) {
      params.updateNullFields = [...(params.updateNullFields ?? []), field];
    }
    return;
  }
  if (field === 'categoryId' && typeof value === 'number') {
    params.categoryId = value;
  } else if (field === 'taxNo' && typeof value === 'string') {
    params.taxNo = value.trim();
  }
}

/** 校验子表，返回错误提示（空串表示通过） */
function validateBeforeSubmit(): string {
  const primaryContacts = contacts.value.filter((row) => row.isPrimary).length;
  if (primaryContacts > 1) return '一个客户最多只能有一条主联系人';
  for (const row of contacts.value) {
    if (!row.name?.trim()) return '联系人姓名不能为空';
  }

  const defaultBanks = banks.value.filter((row) => row.isDefault).length;
  if (defaultBanks > 1) return '一个客户最多只能有一条默认账户';
  for (const row of banks.value) {
    if (!row.accountNo?.trim()) return '银行账号不能为空';
  }

  const defaultAddresses = addresses.value.filter((row) => row.isDefault).length;
  if (defaultAddresses > 1) return '一个客户最多只能有一条默认地址';
  for (const row of addresses.value) {
    if (!row.contactName?.trim()) return '联系人不能为空';
    if (!row.region.province || !row.region.city || !row.region.district) {
      return '地址请选择省 / 市 / 区(县)';
    }
    if (!row.detail?.trim()) return '详细地址不能为空';
  }
  return '';
}

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  if (!detailReady.value) {
    message.error('客户详情未加载成功，请关闭抽屉后重试');
    return false;
  }
  const invalidMessage = validateBeforeSubmit();
  if (invalidMessage) {
    message.warning(invalidMessage);
    return false;
  }

  saving.value = true;
  try {
    const params: CustomerUpsertParams = {
      name: editForm.name.trim(),
      customerType: editForm.customerType,
      status: editForm.status,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
      // 聚合乐观锁：更新必须回传详情拿到的版本号
      params.version = editForm.version;
    } else if (editForm.code?.trim()) {
      params.code = editForm.code.trim();
    }
    if (editForm.shortName?.trim()) params.shortName = editForm.shortName.trim();
    if (editForm.address?.trim()) params.address = editForm.address.trim();
    if (editForm.remark?.trim()) params.remark = editForm.remark.trim();

    applyNullable(params, 'categoryId');
    applyNullable(params, 'taxNo');

    // 联系人：全量覆盖
    params.contacts = contacts.value.map((row) => ({
      ...(row.id ? { id: row.id } : {}),
      name: row.name.trim(),
      ...(row.department?.trim() ? { department: row.department.trim() } : {}),
      ...(row.phone?.trim() ? { phone: row.phone.trim() } : {}),
      ...(row.email?.trim() ? { email: row.email.trim() } : {}),
      isPrimary: Boolean(row.isPrimary),
      priority: row.priority ?? 0,
    }));

    // 银行账户：全量覆盖
    params.banks = banks.value.map((row) => ({
      ...(row.id ? { id: row.id } : {}),
      accountNo: row.accountNo.trim(),
      ...(row.bankName?.trim() ? { bankName: row.bankName.trim() } : {}),
      ...(row.bankBranch?.trim() ? { bankBranch: row.bankBranch.trim() } : {}),
      ...(row.accountName?.trim() ? { accountName: row.accountName.trim() } : {}),
      accountType: (row.accountType ?? 'PUBLIC') as CustomerAccountType,
      isDefault: Boolean(row.isDefault),
      priority: row.priority ?? 0,
    }));

    // 地址：全量覆盖（RegionPicker 值展开为省市区镇平铺字段）
    params.addresses = addresses.value.map((row) => ({
      ...(row.id ? { id: row.id } : {}),
      contactName: row.contactName.trim(),
      contactPhone: row.contactPhone?.trim() || undefined,
      province: row.region.province,
      provinceCode: row.region.provinceCode,
      city: row.region.city,
      cityCode: row.region.cityCode,
      district: row.region.district,
      districtCode: row.region.districtCode,
      town: row.region.town,
      townCode: row.region.townCode,
      detail: row.detail.trim(),
      isDefault: Boolean(row.isDefault),
      priority: row.priority ?? 0,
    }));

    // 附件：全量覆盖
    params.attachments = attachments.value
      .filter((row) => row.url)
      .map((row) => ({
        ...(row.id ? { id: row.id } : {}),
        name: row.name?.trim() || row.url,
        fileType: row.fileType ?? 'IMAGE',
        url: row.url,
        priority: row.priority ?? 0,
      }));

    await upsertCustomerApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 子表列定义（非响应式；宽度合计控制在抽屉可用宽度内，避免横向滚动） */
const contactColumns: TableColumnsType = [
  { title: '姓名', key: 'name', dataIndex: 'name', width: 120 },
  { title: '部门', key: 'department', dataIndex: 'department', width: 110 },
  { title: '电话', key: 'phone', dataIndex: 'phone', width: 130 },
  { title: '邮箱', key: 'email', dataIndex: 'email', width: 160 },
  { title: '主联系人', key: 'isPrimary', dataIndex: 'isPrimary', width: 80 },
  { title: '排序', key: 'priority', dataIndex: 'priority', width: 70 },
  { title: '操作', key: 'operation', width: 60 },
];
const bankColumns: TableColumnsType = [
  { title: '开户银行', key: 'bankName', dataIndex: 'bankName', width: 110 },
  { title: '开户支行', key: 'bankBranch', dataIndex: 'bankBranch', width: 110 },
  { title: '账户名称', key: 'accountName', dataIndex: 'accountName', width: 130 },
  { title: '银行账号', key: 'accountNo', dataIndex: 'accountNo', width: 150 },
  { title: '账户类型', key: 'accountType', dataIndex: 'accountType', width: 100 },
  { title: '默认', key: 'isDefault', dataIndex: 'isDefault', width: 60 },
  { title: '排序', key: 'priority', dataIndex: 'priority', width: 70 },
  { title: '操作', key: 'operation', width: 60 },
];
const addressColumns: TableColumnsType = [
  { title: '联系人', key: 'contactName', dataIndex: 'contactName', width: 90 },
  { title: '联系电话', key: 'contactPhone', dataIndex: 'contactPhone', width: 120 },
  { title: '省/市/区(县)/镇', key: 'region', dataIndex: 'region', minWidth: 260 },
  { title: '详细地址', key: 'detail', dataIndex: 'detail', width: 140 },
  { title: '默认', key: 'isDefault', dataIndex: 'isDefault', width: 60 },
  { title: '排序', key: 'priority', dataIndex: 'priority', width: 60 },
  { title: '操作', key: 'operation', width: 60 },
];
const attachmentColumns: TableColumnsType = [
  { title: '附件名称', key: 'name', dataIndex: 'name', width: 160 },
  { title: '文件格式', key: 'fileType', dataIndex: 'fileType', width: 110 },
  { title: '访问地址', key: 'url', dataIndex: 'url', width: 200 },
  { title: '排序', key: 'priority', dataIndex: 'priority', width: 70 },
  { title: '操作', key: 'operation', width: 60 },
];

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <!-- 基本信息 -->
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">基本信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6">
        <Form.Item label="客户名称" name="name">
          <Input v-model:value="editForm.name" placeholder="请输入客户全称" />
        </Form.Item>
        <Form.Item label="客户编码" name="code">
          <Input
            v-model:value="editForm.code"
            :disabled="isEdit"
            placeholder="留空由系统生成（创建后不可修改）"
          />
        </Form.Item>
        <Form.Item label="简称" name="shortName">
          <Input v-model:value="editForm.shortName" placeholder="请输入简称" />
        </Form.Item>
        <Form.Item label="客户类型" name="customerType">
          <Select
            v-model:value="editForm.customerType"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="所属分类" name="categoryId">
          <TreeSelect
            v-model:value="editForm.categoryId"
            allow-clear
            :loading="treeLoading"
            :not-found-content="treeLoading ? undefined : '未找到匹配的分类'"
            :tree-data="categoryTreeData"
            placeholder="请选择所属分类"
            show-search
            tree-default-expand-all
            tree-node-filter-prop="title"
          />
        </Form.Item>
        <Form.Item label="统一社会信用代码" name="taxNo">
          <Input v-model:value="editForm.taxNo" placeholder="税号（加密存储，租户内唯一）" />
        </Form.Item>
        <Form.Item label="经营/联系地址" name="address">
          <Input v-model:value="editForm.address" placeholder="请输入地址" />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="editForm.status"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <!-- 备注跨两列：label 宽度按单列 7/24 折算，保持与上方左列字段左对齐 -->
        <Form.Item
          label="备注"
          name="remark"
          class="col-span-2"
          :label-col="{ flex: '0 0 14.58%' }"
          :wrapper-col="{ flex: '1 1 auto' }"
        >
          <Input.TextArea
            v-model:value="editForm.remark"
            :rows="2"
            placeholder="备注信息"
          />
        </Form.Item>
      </div>

      <Divider class="my-5" />

      <!-- 子表：联系人 / 银行账户 / 附件 -->
      <Tabs v-model:active-key="activeTab" size="small">
        <TabPane key="contact" tab="联系人">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="addContact">+ 添加联系人</Button>
          </div>
          <Table
            :columns="contactColumns"
            :data-source="contacts"
            :pagination="false"
            row-key="key"
            size="small"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'name'">
                <Input v-model:value="record.name" placeholder="姓名（必填）" />
              </template>
              <template v-if="column.key === 'department'">
                <Input v-model:value="record.department" placeholder="所属部门" />
              </template>
              <template v-if="column.key === 'phone'">
                <Input v-model:value="record.phone" placeholder="联系电话" />
              </template>
              <template v-if="column.key === 'email'">
                <Input v-model:value="record.email" placeholder="联系邮箱" />
              </template>
              <template v-if="column.key === 'isPrimary'">
                <Switch
                  :checked="Boolean(record.isPrimary)"
                  size="small"
                  @change="(checked: any) => setPrimaryContact(index, Boolean(checked))"
                />
              </template>
              <template v-if="column.key === 'priority'">
                <InputNumber v-model:value="record.priority" class="w-20" :min="0" />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeContact(index)">删除</Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护联系人</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="bank" tab="银行账户">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="addBank">+ 添加账户</Button>
          </div>
          <Table
            :columns="bankColumns"
            :data-source="banks"
            :pagination="false"
            row-key="key"
            size="small"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'bankName'">
                <Input v-model:value="record.bankName" placeholder="开户银行" />
              </template>
              <template v-if="column.key === 'bankBranch'">
                <Input v-model:value="record.bankBranch" placeholder="开户支行" />
              </template>
              <template v-if="column.key === 'accountName'">
                <Input v-model:value="record.accountName" placeholder="账户名称" />
              </template>
              <template v-if="column.key === 'accountNo'">
                <Input v-model:value="record.accountNo" placeholder="银行账号（必填）" />
              </template>
              <template v-if="column.key === 'accountType'">
                <Select
                  v-model:value="record.accountType"
                  :options="accountTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
                  class="w-28"
                />
              </template>
              <template v-if="column.key === 'isDefault'">
                <Switch
                  :checked="Boolean(record.isDefault)"
                  size="small"
                  @change="(checked: any) => setDefaultBank(index, Boolean(checked))"
                />
              </template>
              <template v-if="column.key === 'priority'">
                <InputNumber v-model:value="record.priority" class="w-20" :min="0" />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeBank(index)">删除</Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护银行账户</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="address" tab="地址">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="addAddress">+ 添加地址</Button>
          </div>
          <Table
            :columns="addressColumns"
            :data-source="addresses"
            :pagination="false"
            row-key="key"
            size="small"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'contactName'">
                <Input v-model:value="record.contactName" placeholder="联系人（必填）" />
              </template>
              <template v-if="column.key === 'contactPhone'">
                <Input v-model:value="record.contactPhone" placeholder="联系电话" />
              </template>
              <template v-if="column.key === 'region'">
                <RegionPicker v-model="record.region" class="w-full" />
              </template>
              <template v-if="column.key === 'detail'">
                <Input v-model:value="record.detail" placeholder="详细地址（必填）" />
              </template>
              <template v-if="column.key === 'isDefault'">
                <Switch
                  :checked="Boolean(record.isDefault)"
                  size="small"
                  @change="(checked: any) => setDefaultAddress(index, Boolean(checked))"
                />
              </template>
              <template v-if="column.key === 'priority'">
                <InputNumber v-model:value="record.priority" class="w-14" :min="0" />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeAddress(index)">删除</Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护地址，点击右上角添加</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="attachment" tab="附件">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="uploaderOpen = !uploaderOpen">
              {{ uploaderOpen ? '收起上传' : '+ 上传附件' }}
            </Button>
          </div>
          <Table
            :columns="attachmentColumns"
            :data-source="attachments"
            :pagination="false"
            row-key="key"
            size="small"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'name'">
                <Input v-model:value="record.name" placeholder="附件名称" />
              </template>
              <template v-if="column.key === 'fileType'">
                <Select
                  v-model:value="record.fileType"
                  :options="fileTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
                  class="w-28"
                />
              </template>
              <template v-if="column.key === 'url'">
                <a :href="record.url" class="break-all text-xs" target="_blank">{{ record.url }}</a>
              </template>
              <template v-if="column.key === 'priority'">
                <InputNumber v-model:value="record.priority" class="w-20" :min="0" />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeAttachment(index)">删除</Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护附件，点击右上角上传</span>
            </template>
          </Table>
          <div
            v-show="uploaderOpen"
            class="mt-3 rounded border border-dashed border-border bg-muted/20 p-3"
          >
            <BackendUploader
              allow-no-bucket
              biz-type="customer-attachment"
              multiple
              :before-select="captureFile"
              @success="handleAttachmentUploaded"
            />
          </div>
        </TabPane>
      </Tabs>
    </Form>
  </Spin>
</template>
