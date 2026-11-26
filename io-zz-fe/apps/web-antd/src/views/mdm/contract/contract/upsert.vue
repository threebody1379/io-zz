<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  ContractAttachmentInput,
  ContractDTO,
  ContractFileType,
  ContractNature,
  ContractPartyBType,
  ContractType,
  ContractUpsertParams,
  CustomerDTO,
  EnableStatus,
  MdmOrgDTO,
  SupplierDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  Button,
  DatePicker,
  Divider,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Table,
} from 'ant-design-vue';

import {
  getContractDetailApi,
  getContractFileTypeOptions,
  getContractNatureOptions,
  getContractPartyBTypeOptions,
  getContractStatusOptions,
  getContractTypeOptions,
  getCustomerListApi,
  getMdmOrgListApi,
  getSupplierListApi,
  upsertContractApi,
} from '#/api';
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

type AttachmentRow = ContractAttachmentInput & { key: string };

/** 允许显式置空的实体属性（与后端 CONTRACT_NULLABLE_FIELDS 对齐） */
type NullableField = 'amount' | 'endDate' | 'originPdfUrl' | 'remark' | 'signDate' | 'startDate';

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
/** 详情加载失败时禁止提交，避免把子表当空集合清空 */
const detailReady = ref(true);
/** 附件上传面板是否展开 */
const uploaderOpen = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  amount?: number;
  code?: string;
  contractNature: ContractNature;
  contractType: ContractType;
  endDate?: string;
  id?: number;
  name: string;
  originPdfUrl?: string;
  partyAOrgId?: number;
  partyBId?: number;
  partyBType?: ContractPartyBType;
  remark?: string;
  signDate?: string;
  startDate?: string;
  status: EnableStatus;
  version?: number;
}>({
  name: '',
  contractType: 'OTHER',
  contractNature: 'MASTER',
  status: 'ENABLE',
});

/** 编辑前置空字段原值（识别「清空」并生成 updateNullFields） */
const initialNullable = ref<Record<NullableField, number | string | undefined>>({
  amount: undefined,
  endDate: undefined,
  originPdfUrl: undefined,
  remark: undefined,
  signDate: undefined,
  startDate: undefined,
});

const attachments = ref<AttachmentRow[]>([]);

/** 候选数据 */
const companyOrgs = ref<MdmOrgDTO[]>([]);
const suppliers = ref<SupplierDTO[]>([]);
const customers = ref<CustomerDTO[]>([]);
const candidateLoading = ref(false);

const typeOptions = ref<WebOption[]>([]);
const contractTypeOptions = ref<WebOption[]>([]);
const natureOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const partyBOptions = computed(() => {
  if (editForm.partyBType === 'SUPPLIER') {
    return suppliers.value
      .filter((item) => item.id !== undefined)
      .map((item) => ({ label: item.name, value: item.id! }));
  }
  if (editForm.partyBType === 'CUSTOMER') {
    return customers.value
      .filter((item) => item.id !== undefined)
      .map((item) => ({ label: item.name, value: item.id! }));
  }
  return [];
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入合同名称', trigger: 'blur' }],
  partyAOrgId: [{ required: true, message: '请选择甲方组织', trigger: 'change' }],
  partyBType: [{ required: true, message: '请选择乙方类型', trigger: 'change' }],
  partyBId: [{ required: true, message: '请选择乙方', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

async function loadCandidates() {
  candidateLoading.value = true;
  try {
    const [orgs, supplierList, customerList] = await Promise.all([
      getMdmOrgListApi({ orgType: 'COMPANY', status: 'ENABLE', limitSize: 500 }).catch(() => []),
      getSupplierListApi({ status: 'ENABLE', limitSize: 500 }).catch(() => []),
      getCustomerListApi({ status: 'ENABLE', limitSize: 500 }).catch(() => []),
    ]);
    companyOrgs.value = orgs;
    suppliers.value = supplierList;
    customers.value = customerList;
  } finally {
    candidateLoading.value = false;
  }
}

function resetForm() {
  editForm.id = undefined;
  editForm.version = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.contractType = 'OTHER';
  editForm.contractNature = 'MASTER';
  editForm.originPdfUrl = undefined;
  editForm.partyAOrgId = undefined;
  editForm.partyBType = undefined;
  editForm.partyBId = undefined;
  editForm.signDate = undefined;
  editForm.startDate = undefined;
  editForm.endDate = undefined;
  editForm.amount = undefined;
  editForm.remark = undefined;
  editForm.status = 'ENABLE';
  initialNullable.value = {
    amount: undefined,
    endDate: undefined,
    originPdfUrl: undefined,
    remark: undefined,
    signDate: undefined,
    startDate: undefined,
  };
  attachments.value = [];
  uploaderOpen.value = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    detailReady.value = true;
    await loadCandidates();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail: ContractDTO = await getContractDetailApi(id as number, {
        needAttachments: true,
      });
      editForm.id = detail.id;
      editForm.version = detail.version;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.contractType = detail.contractType ?? 'OTHER';
      editForm.contractNature = detail.contractNature ?? 'MASTER';
      editForm.originPdfUrl = detail.originPdfUrl || undefined;
      editForm.partyAOrgId = detail.partyAOrgId;
      editForm.partyBType = detail.partyBType;
      editForm.partyBId = detail.partyBId;
      editForm.signDate = detail.signDate || undefined;
      editForm.startDate = detail.startDate || undefined;
      editForm.endDate = detail.endDate || undefined;
      editForm.amount = detail.amount ?? undefined;
      editForm.remark = detail.remark || undefined;
      editForm.status = detail.status ?? 'ENABLE';
      initialNullable.value = {
        amount: detail.amount ?? undefined,
        endDate: detail.endDate || undefined,
        originPdfUrl: detail.originPdfUrl || undefined,
        remark: detail.remark || undefined,
        signDate: detail.signDate || undefined,
        startDate: detail.startDate || undefined,
      };
      attachments.value = (detail.attachments ?? []).map((item) => ({ ...item, key: genKey() }));
    } catch {
      detailReady.value = false;
      message.error('合同详情加载失败，请关闭后重试');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getContractPartyBTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getContractTypeOptions().then((options) => {
    contractTypeOptions.value = options;
  });
  getContractNatureOptions().then((options) => {
    natureOptions.value = options;
  });
  getContractFileTypeOptions().then((options) => {
    fileTypeOptions.value = options;
  });
  getContractStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});

/* ---------------- 附件子表 ---------------- */

function removeAttachment(index: number) {
  attachments.value.splice(index, 1);
}

function nextAttachmentPriority() {
  let max = 0;
  for (const item of attachments.value) {
    max = Math.max(max, item.priority ?? 0);
  }
  return max + 1;
}

const pendingFiles: File[] = [];

function captureFile(file: File) {
  pendingFiles.push(file);
  return true;
}

function guessFileType(file?: File): ContractFileType {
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

/** 原始件只接受 PDF（单文件）；返回 false 阻止 BackendUploader 登记非 PDF */
function captureOriginalPdf(file: File) {
  const nameOk = /\.pdf$/i.test(file.name);
  const typeOk = !file.type || file.type === 'application/pdf';
  if (!nameOk || !typeOk) {
    message.warning('原始件仅支持 PDF 文件');
    return false;
  }
  return true;
}

function handleOriginalPdfUploaded(resp: { previewUrl?: string; url?: string }) {
  const url = resp.previewUrl || resp.url;
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  editForm.originPdfUrl = url;
}

/* ---------------- 提交 ---------------- */

/** 组装可空字段并登记需要置空的属性名 */
function applyNullable<T extends NullableField>(params: ContractUpsertParams, field: T) {
  const value = editForm[field];
  const empty = value === undefined || value === null || (typeof value === 'string' && !value.trim());
  const initial = initialNullable.value[field];
  if (empty) {
    if (isEdit.value && initial !== undefined && initial !== null && String(initial).trim()) {
      params.updateNullFields = [...(params.updateNullFields ?? []), field];
    }
    return;
  }
  if (field === 'amount') {
    params.amount = Number(value);
    return;
  }
  const trimmed = String(value).trim();
  if (!trimmed) {
    return;
  }
  if (field === 'remark') {
    params.remark = trimmed;
  } else if (field === 'originPdfUrl') {
    params.originPdfUrl = trimmed;
  } else if (field === 'signDate') {
    params.signDate = trimmed;
  } else if (field === 'startDate') {
    params.startDate = trimmed;
  } else {
    params.endDate = trimmed;
  }
}

async function submit(): Promise<boolean> {
  if (loading.value || saving.value) {
    return false;
  }
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  if (!detailReady.value) {
    message.error('合同详情未加载成功，请关闭抽屉后重试');
    return false;
  }
  if (editForm.endDate && editForm.startDate && editForm.endDate < editForm.startDate) {
    message.warning('到期日期不能早于生效日期');
    return false;
  }
  if (editForm.amount !== undefined && editForm.amount < 0) {
    message.warning('合同金额不能为负数');
    return false;
  }
  if (editForm.originPdfUrl && !/\.pdf(?:[?#].*)?$/i.test(editForm.originPdfUrl)) {
    message.warning('原始 PDF 地址必须指向 .pdf 文件');
    return false;
  }

  saving.value = true;
  try {
    const params: ContractUpsertParams = {
      name: editForm.name.trim(),
      contractType: editForm.contractType,
      contractNature: editForm.contractNature,
      status: editForm.status,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
      params.version = editForm.version;
    } else {
      if (editForm.code?.trim()) {
        params.code = editForm.code.trim();
      }
      params.partyAOrgId = editForm.partyAOrgId;
      params.partyBType = editForm.partyBType;
      params.partyBId = editForm.partyBId;
    }

    applyNullable(params, 'signDate');
    applyNullable(params, 'startDate');
    applyNullable(params, 'endDate');
    applyNullable(params, 'amount');
    applyNullable(params, 'remark');
    applyNullable(params, 'originPdfUrl');

    params.attachments = attachments.value
      .filter((row) => row.url)
      .map((row) => ({
        ...(row.id ? { id: row.id } : {}),
        name: row.name?.trim() || row.url,
        fileType: row.fileType ?? 'IMAGE',
        url: row.url,
        priority: row.priority ?? 0,
      }));

    await upsertContractApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

const attachmentColumns: TableColumnsType = [
  { title: '附件名称', key: 'name', dataIndex: 'name', minWidth: 150 },
  { title: '文件格式', key: 'fileType', dataIndex: 'fileType', width: 110 },
  { title: '访问地址', key: 'url', dataIndex: 'url', minWidth: 200 },
  { title: '排序', key: 'priority', dataIndex: 'priority', width: 70 },
  { title: '操作', key: 'operation', width: 60 },
];

defineExpose({ loading, saving, submit });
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
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">合同信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6">
        <Form.Item label="合同名称" name="name">
          <Input v-model:value="editForm.name" placeholder="请输入合同名称" />
        </Form.Item>
        <Form.Item label="合同编码" name="code">
          <Input
            v-model:value="editForm.code"
            :disabled="isEdit"
            placeholder="留空由系统生成（创建后不可修改）"
          />
        </Form.Item>
        <Form.Item label="合同类型" name="contractType">
          <Select
            v-model:value="editForm.contractType"
            :options="contractTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择合同类型"
          />
        </Form.Item>
        <Form.Item label="合同性质" name="contractNature">
          <Select
            v-model:value="editForm.contractNature"
            :options="natureOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择合同性质"
          />
        </Form.Item>
        <Form.Item label="甲方组织" name="partyAOrgId">
          <Select
            v-model:value="editForm.partyAOrgId"
            :disabled="isEdit"
            :loading="candidateLoading"
            :options="companyOrgs.map((item) => ({ label: item.name, value: item.id }))"
            placeholder="请选择公司类型组织"
            show-search
            option-filter-prop="label"
          />
          <template #extra>
            <span class="text-xs text-muted-foreground">仅公司类型组织可作为甲方，创建后不可修改</span>
          </template>
        </Form.Item>
        <Form.Item label="乙方类型" name="partyBType">
          <Select
            v-model:value="editForm.partyBType"
            :disabled="isEdit"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择乙方类型"
          />
        </Form.Item>
        <Form.Item label="乙方" name="partyBId">
          <Select
            v-model:value="editForm.partyBId"
            :disabled="isEdit || !editForm.partyBType"
            :loading="candidateLoading"
            :options="partyBOptions"
            :placeholder="editForm.partyBType ? '请选择乙方' : '请先选择乙方类型'"
            show-search
            option-filter-prop="label"
          />
          <template #extra>
            <span class="text-xs text-muted-foreground">按乙方类型引用供应商或客户主档，创建后不可修改</span>
          </template>
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="editForm.status"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="签订日期" name="signDate">
          <DatePicker
            v-model:value="editForm.signDate"
            allow-clear
            class="w-full"
            value-format="YYYY-MM-DD"
            placeholder="请选择签订日期"
          />
        </Form.Item>
        <Form.Item label="生效日期" name="startDate">
          <DatePicker
            v-model:value="editForm.startDate"
            allow-clear
            class="w-full"
            value-format="YYYY-MM-DD"
            placeholder="请选择生效日期"
          />
        </Form.Item>
        <Form.Item label="到期日期" name="endDate">
          <DatePicker
            v-model:value="editForm.endDate"
            allow-clear
            class="w-full"
            value-format="YYYY-MM-DD"
            placeholder="请选择到期日期"
          />
        </Form.Item>
        <Form.Item label="合同金额" name="amount">
          <InputNumber
            v-model:value="editForm.amount"
            :min="0"
            :precision="2"
            class="w-full"
            placeholder="请输入合同金额"
          />
        </Form.Item>
        <Form.Item
          label="备注"
          name="remark"
          class="col-span-2"
          :label-col="{ flex: '0 0 14.58%' }"
          :wrapper-col="{ flex: '1 1 auto' }"
        >
          <Input.TextArea v-model:value="editForm.remark" :rows="2" placeholder="备注信息" />
        </Form.Item>
      </div>

      <Divider class="my-5" />

      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">原始 PDF</span>
      </div>
      <div class="mb-2 flex items-center justify-between gap-3 rounded border border-dashed border-border px-3 py-2">
        <a
          v-if="editForm.originPdfUrl"
          :href="editForm.originPdfUrl"
          class="break-all text-xs"
          target="_blank"
        >
          {{ editForm.originPdfUrl }}
        </a>
        <span v-else class="text-xs text-muted-foreground">未上传签署原件扫描件（仅 PDF）</span>
        <Button
          v-if="editForm.originPdfUrl"
          size="small"
          type="link"
          danger
          @click="editForm.originPdfUrl = undefined"
        >
          移除
        </Button>
      </div>
      <BackendUploader
        allow-no-bucket
        biz-type="contract-original-pdf"
        :before-select="captureOriginalPdf"
        @success="handleOriginalPdfUploaded"
      />

      <Divider class="my-5" />

      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">附件 ({{ attachments.length }})</span>
      </div>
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
          biz-type="contract-attachment"
          multiple
          :before-select="captureFile"
          @success="handleAttachmentUploaded"
        />
      </div>
    </Form>
  </Spin>
</template>
