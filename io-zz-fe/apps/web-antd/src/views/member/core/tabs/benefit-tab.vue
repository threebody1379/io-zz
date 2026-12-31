<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { Rule, RuleObject } from 'ant-design-vue/es/form';

import type {
  MemberBenefitDTO,
  MemberBenefitRuleDTO,
  MemberBenefitSource,
  MemberBenefitStatus,
  MemberBenefitType,
  WebOption,
} from '#/api/member';

import { computed, reactive, ref, watch } from 'vue';

import {
  Button,
  DatePicker,
  Drawer,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getMemberBenefitPageApi,
  getMemberBenefitRuleListApi,
  getMemberBenefitSourceOptions,
  getMemberBenefitStatusOptions,
  getMemberBenefitTypeOptions,
  upsertMemberBenefitApi,
  useMemberBenefitApi,
} from '#/api/member';
import { DATE_TIME_FORMAT_ISO, formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 会员ID（详情内嵌 Tab，会员固定） */
  memberId: number;
}>();

/** 查询表单（会员固定，仅编码/类型/来源/状态可筛） */
const queryForm = reactive<{
  code?: string;
  source?: MemberBenefitSource;
  status?: MemberBenefitStatus;
  type?: MemberBenefitType;
}>({
  type: undefined,
  status: undefined,
  code: undefined,
  source: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 5 });

const loading = ref(false);
const records = ref<MemberBenefitDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

/** 可发放的权益规则（启用状态） */
const ruleOptions = ref<MemberBenefitRuleDTO[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailRecord = ref<MemberBenefitDTO>();

/** 发放抽屉 */
const shipOpen = ref(false);
const shipFormRef = ref();
const shipSubmitting = ref(false);
const shipForm = reactive<{
  expireTime?: string;
  remark?: string;
  ruleId?: number;
  summary?: string;
  totalCount?: number;
}>({});
const shipRules: Rule[] = [{ message: '请选择权益规则', required: true }];

/** 修改抽屉 */
const editOpen = ref(false);
const editFormRef = ref();
const editSubmitting = ref(false);
const editForm = reactive<{
  expireTime?: string;
  id?: number;
  remark?: string;
  status?: MemberBenefitStatus;
  summary?: string;
  totalCount?: number;
}>({});

/** 核销抽屉 */
const useOpen = ref(false);
const useFormRef = ref();
const useSubmitting = ref(false);
const useForm = reactive<{
  /** 权益实例ID（后端优先按 ID 核销） */
  benefitId?: number;
  /** 核销业务单号（幂等） */
  bizNo: string;
  /** 权益编码（核销凭证，仅展示） */
  code?: string;
  /** 本次核销次数 */
  count: number;
  /** 本次可选最大次数（剩余次数，不限次数时为空） */
  maxCount?: number;
  /** 权益名称（仅展示） */
  name?: string;
  remark?: string;
  summary?: string;
}>({ bizNo: '', count: 1 });

/** 核销表单：业务单号必填且不能只有空白字符 */
const useBizNoRule: RuleObject = {
  message: '请输入核销业务单号',
  required: true,
  trigger: 'blur',
  validator: async (_rule, value: string) => {
    if (!value || !value.trim()) {
      throw new Error('请输入核销业务单号');
    }
  },
};

/** 核销表单：核销次数至少 1 次 */
const useCountRule: RuleObject = {
  message: '核销次数至少 1 次',
  required: true,
  trigger: 'change',
  validator: async (_rule, value: number) => {
    if (!value || value < 1) {
      throw new Error('核销次数至少 1 次');
    }
  },
};

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '权益编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '权益名称', width: 180 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'count', key: 'count', title: '使用次数', width: 100 },
  { dataIndex: 'source', key: 'source', title: '发放来源', width: 100 },
  { dataIndex: 'effectiveTime', key: 'effectiveTime', title: '生效时间', width: 170 },
  { dataIndex: 'expireTime', key: 'expireTime', title: '失效时间', width: 170 },
  { dataIndex: 'grantTime', key: 'grantTime', title: '发放时间', width: 170 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 170 },
];

/** 状态颜色 */
const STATUS_COLOR: Record<string, string> = {
  AVAILABLE: 'success',
  CANCELED: 'error',
  EXHAUSTED: 'warning',
  EXPIRED: 'default',
  FROZEN: 'processing',
};

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: MemberBenefitType) {
  return optionText(typeOptions.value, type);
}

function statusText(status?: MemberBenefitStatus) {
  return optionText(statusOptions.value, status);
}

function sourceText(source?: MemberBenefitSource) {
  return optionText(sourceOptions.value, source);
}

/** 使用次数展示：0 表示不限次数 */
function countText(record: MemberBenefitDTO) {
  const used = record.usedCount ?? 0;
  const limit = record.totalCount ?? 0;
  return limit > 0 ? `${used} / ${limit}` : `${used} / 不限`;
}

/** 是否可修改（已作废的权益不再允许改状态/次数） */
function editable(record: MemberBenefitDTO) {
  return record.status !== 'CANCELED';
}

/** 剩余可用次数：总次数为 0 表示不限次数 */
function remainingCount(record: MemberBenefitDTO) {
  const limit = record.totalCount ?? 0;
  if (limit <= 0) {
    return Number.POSITIVE_INFINITY;
  }
  return Math.max(limit - (record.usedCount ?? 0), 0);
}

/** 是否可核销：仅「可用」且仍有剩余次数（不限次数视为有剩余） */
function usable(record: MemberBenefitDTO) {
  return record.status === 'AVAILABLE' && remainingCount(record) > 0;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { type, status, code, source } = queryForm;
    const pageData = await getMemberBenefitPageApi({
      memberId: props.memberId,
      page: pager.current,
      pageSize: pager.pageSize,
      ...(type ? { type } : {}),
      ...(status ? { status } : {}),
      ...(code ? { code } : {}),
      ...(source ? { source } : {}),
    });
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.type = undefined;
  queryForm.status = undefined;
  queryForm.code = undefined;
  queryForm.source = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 5;
  loadData();
}

function openDetail(row: MemberBenefitDTO) {
  detailRecord.value = row;
  detailOpen.value = true;
}

/** 发放：重置表单并加载可选规则 */
async function openShip() {
  shipForm.ruleId = undefined;
  shipForm.totalCount = undefined;
  shipForm.expireTime = undefined;
  shipForm.summary = undefined;
  shipForm.remark = undefined;
  shipOpen.value = true;
  if (ruleOptions.value.length === 0) {
    await loadRules();
  }
}

async function loadRules() {
  try {
    ruleOptions.value = await getMemberBenefitRuleListApi({
      status: 'ENABLE',
      limitSize: 200,
    });
  } catch {
    ruleOptions.value = [];
  }
}

/** 提交发放：只传 memberId + ruleId，其余留空由后端按规则快照补默认值 */
async function handleShipSubmit() {
  try {
    await shipFormRef.value?.validate();
  } catch {
    return;
  }
  shipSubmitting.value = true;
  try {
    await upsertMemberBenefitApi({
      memberId: props.memberId,
      ruleId: shipForm.ruleId,
      ...(shipForm.totalCount === undefined || shipForm.totalCount === null
        ? {}
        : { totalCount: shipForm.totalCount }),
      ...(shipForm.expireTime ? { expireTime: shipForm.expireTime } : {}),
      ...(shipForm.summary ? { summary: shipForm.summary } : {}),
      ...(shipForm.remark ? { remark: shipForm.remark } : {}),
    });
    message.success('权益发放成功');
    shipOpen.value = false;
    handleSearch();
  } finally {
    shipSubmitting.value = false;
  }
}

/** 修改：只允许状态 / 次数 / 失效时间 / 摘要备注 */
function openEdit(row: MemberBenefitDTO) {
  editForm.id = row.id;
  editForm.status = row.status;
  editForm.totalCount = row.totalCount;
  editForm.expireTime = row.expireTime;
  editForm.summary = row.summary ?? undefined;
  editForm.remark = row.remark ?? undefined;
  editOpen.value = true;
}

async function handleEditSubmit() {
  try {
    await editFormRef.value?.validate();
  } catch {
    return;
  }
  editSubmitting.value = true;
  try {
    await upsertMemberBenefitApi({
      id: editForm.id,
      status: editForm.status,
      totalCount: editForm.totalCount,
      ...(editForm.expireTime ? { expireTime: editForm.expireTime } : {}),
      summary: editForm.summary,
      remark: editForm.remark,
      // 失效时间被清空时显式置空（updateById 默认忽略 null）
      ...(editForm.expireTime ? {} : { updateNullFields: ['expireTime'] }),
    });
    message.success('修改成功');
    editOpen.value = false;
    loadData();
  } finally {
    editSubmitting.value = false;
  }
}

/** 生成核销单号（幂等单号，默认按时间生成，可手动改） */
function genBizNo() {
  return `MB${Date.now()}`;
}

/** 打开核销抽屉 */
function openUse(row: MemberBenefitDTO) {
  useForm.benefitId = row.id;
  useForm.code = row.code;
  useForm.name = row.name;
  useForm.count = 1;
  useForm.maxCount = Number.isFinite(remainingCount(row))
    ? remainingCount(row)
    : undefined;
  useForm.bizNo = genBizNo();
  useForm.summary = undefined;
  useForm.remark = undefined;
  useOpen.value = true;
}

/** 提交核销：按权益实例ID核销，同一 bizNo 重复提交幂等不重复扣次 */
async function handleUseSubmit() {
  try {
    await useFormRef.value?.validate();
  } catch {
    return;
  }
  useSubmitting.value = true;
  try {
    const result = await useMemberBenefitApi({
      benefitId: useForm.benefitId,
      code: useForm.code,
      bizNo: useForm.bizNo.trim(),
      count: useForm.count,
      ...(useForm.summary ? { summary: useForm.summary } : {}),
      ...(useForm.remark ? { remark: useForm.remark } : {}),
    });
    message.success(result?.msg ?? '核销成功');
    useOpen.value = false;
    loadData();
  } finally {
    useSubmitting.value = false;
  }
}

/** 规则下拉选项 */
const ruleSelectOptions = computed(() =>
  ruleOptions.value.map((rule) => ({
    label: rule.code ? `${rule.name}（${rule.code}）` : (rule.name ?? `规则#${rule.id}`),
    value: rule.id,
  })),
);

watch(
  () => props.memberId,
  () => {
    pager.current = 1;
    loadData();
  },
  { immediate: true },
);

getMemberBenefitTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberBenefitStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMemberBenefitSourceOptions().then((options) => {
  sourceOptions.value = options;
});
</script>

<template>
  <div>
    <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
      <Form class="flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="权益编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入权益编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="权益类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="发放来源" name="source">
          <Select
            v-model:value="queryForm.source"
            allow-clear
            class="w-32"
            placeholder="请选择来源"
            :options="sourceOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
      <Button type="primary" @click="openShip">发放权益</Button>
    </div>

    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{
        current: pager.current,
        pageSize: pager.pageSize,
        showSizeChanger: true,
        showTotal: (t: number) => `共 ${t} 条`,
        total,
      }"
      :scroll="{ x: 1360 }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          {{ typeText(record.type) }}
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="STATUS_COLOR[record.status ?? ''] ?? 'default'">
            {{ statusText(record.status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'count'">
          {{ countText(record as MemberBenefitDTO) }}
        </template>
        <template v-if="column.key === 'source'">
          {{ sourceText(record.source) }}
        </template>
        <template v-if="column.key === 'effectiveTime'">
          {{ formatDateTime(record.effectiveTime) }}
        </template>
        <template v-if="column.key === 'expireTime'">
          {{ record.expireTime ? formatDateTime(record.expireTime) : '长期有效' }}
        </template>
        <template v-if="column.key === 'grantTime'">
          {{ formatDateTime(record.grantTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space size="small">
            <Button size="small" type="link" @click="openDetail(record as MemberBenefitDTO)">
              详情
            </Button>
            <Button
              v-if="usable(record as MemberBenefitDTO)"
              size="small"
              type="link"
              @click="openUse(record as MemberBenefitDTO)"
            >
              核销
            </Button>
            <Button
              v-if="editable(record as MemberBenefitDTO)"
              size="small"
              type="link"
              @click="openEdit(record as MemberBenefitDTO)"
            >
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <!-- 权益详情 -->
    <Drawer v-model:open="detailOpen" placement="right" title="权益详情" width="520px">
      <section v-if="detailRecord">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">权益信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">权益编码</div>
            <div class="mt-1 break-all text-sm">{{ detailRecord.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">权益名称</div>
            <div class="mt-1 break-all text-sm">{{ detailRecord.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">权益类型</div>
            <div class="mt-1 text-sm">{{ typeText(detailRecord.type) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="STATUS_COLOR[detailRecord.status ?? ''] ?? 'default'">
                {{ statusText(detailRecord.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">使用次数</div>
            <div class="mt-1 text-sm">{{ countText(detailRecord) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发放来源</div>
            <div class="mt-1 text-sm">{{ sourceText(detailRecord.source) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源单号</div>
            <div class="mt-1 break-all text-sm">{{ detailRecord.sourceNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发放时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailRecord.grantTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">生效时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailRecord.effectiveTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">失效时间</div>
            <div class="mt-1 text-sm">
              {{ detailRecord.expireTime ? formatDateTime(detailRecord.expireTime) : '长期有效' }}
            </div>
          </div>
        </div>
        <div class="mt-4 space-y-3">
          <div>
            <div class="text-xs text-muted-foreground">摘要</div>
            <div class="mt-1 break-all text-sm">{{ detailRecord.summary || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailRecord.remark || '-' }}</div>
          </div>
        </div>
      </section>
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 发放权益 -->
    <Drawer v-model:open="shipOpen" placement="right" title="发放权益" width="480px">
      <Form ref="shipFormRef" :label-col="{ span: 7 }" label-wrap :model="shipForm">
        <Form.Item label="权益规则" name="ruleId" :rules="shipRules">
          <Select
            v-model:value="shipForm.ruleId"
            allow-clear
            :options="ruleSelectOptions"
            placeholder="请选择启用的权益规则"
            show-search
            :filter-option="(input: string, option: any) => String(option.label).includes(input)"
          />
        </Form.Item>
        <Form.Item label="可使用次数" name="totalCount" extra="留空按规则的次数上限；0 表示不限次数">
          <InputNumber v-model:value="shipForm.totalCount" class="w-full" :min="0" placeholder="留空按规则" />
        </Form.Item>
        <Form.Item label="失效时间" name="expireTime" extra="留空按规则的有效天数计算">
          <DatePicker
            v-model:value="shipForm.expireTime"
            class="w-full"
            placeholder="请选择失效时间"
            show-time
            :value-format="DATE_TIME_FORMAT_ISO"
          />
        </Form.Item>
        <Form.Item label="摘要" name="summary">
          <Input v-model:value="shipForm.summary" allow-clear placeholder="选填" />
        </Form.Item>
        <Form.Item label="备注" name="remark">
          <Input v-model:value="shipForm.remark" allow-clear placeholder="选填" />
        </Form.Item>
      </Form>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="shipOpen = false">取消</Button>
          <Button :loading="shipSubmitting" type="primary" @click="handleShipSubmit">确认发放</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 修改权益 -->
    <Drawer v-model:open="editOpen" placement="right" title="修改权益" width="480px">
      <Form ref="editFormRef" :label-col="{ span: 7 }" label-wrap :model="editForm">
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="editForm.status"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择状态"
          />
        </Form.Item>
        <Form.Item label="可使用次数" name="totalCount" extra="0 表示不限次数">
          <InputNumber v-model:value="editForm.totalCount" class="w-full" :min="0" />
        </Form.Item>
        <Form.Item label="失效时间" name="expireTime" extra="留空表示长期有效">
          <DatePicker
            v-model:value="editForm.expireTime"
            class="w-full"
            placeholder="请选择失效时间"
            show-time
            :value-format="DATE_TIME_FORMAT_ISO"
          />
        </Form.Item>
        <Form.Item label="摘要" name="summary">
          <Input v-model:value="editForm.summary" allow-clear placeholder="选填" />
        </Form.Item>
        <Form.Item label="备注" name="remark">
          <Input v-model:value="editForm.remark" allow-clear placeholder="选填" />
        </Form.Item>
      </Form>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="editOpen = false">取消</Button>
          <Button :loading="editSubmitting" type="primary" @click="handleEditSubmit">保存</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 核销权益：按权益实例核销，同一业务单号重复提交幂等 -->
    <Drawer v-model:open="useOpen" placement="right" title="核销权益" width="480px">
      <Form ref="useFormRef" :label-col="{ span: 7 }" label-wrap :model="useForm">
        <Form.Item label="权益">
          <div class="text-sm">
            {{ useForm.name || '-' }}
            <span class="ml-1 text-xs text-muted-foreground">{{ useForm.code }}</span>
          </div>
        </Form.Item>
        <Form.Item label="核销次数" name="count" :rules="useCountRule">
          <InputNumber
            v-model:value="useForm.count"
            class="w-full"
            :max="useForm.maxCount"
            :min="1"
            :precision="0"
          />
        </Form.Item>
        <Form.Item
          label="业务单号"
          name="bizNo"
          :rules="useBizNoRule"
          extra="同一单号重复提交只核销一次，请勿手工复用"
        >
          <Input v-model:value="useForm.bizNo" allow-clear placeholder="请输入核销业务单号" />
        </Form.Item>
        <Form.Item label="摘要" name="summary">
          <Input v-model:value="useForm.summary" allow-clear placeholder="选填" />
        </Form.Item>
        <Form.Item label="备注" name="remark">
          <Input v-model:value="useForm.remark" allow-clear placeholder="选填" />
        </Form.Item>
      </Form>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="useOpen = false">取消</Button>
          <Button :loading="useSubmitting" type="primary" @click="handleUseSubmit">确认核销</Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
