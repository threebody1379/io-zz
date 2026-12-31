<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  MemberBenefitDTO,
  MemberBenefitPageQuery,
  MemberBenefitRuleDTO,
  MemberBenefitSource,
  MemberBenefitStatus,
  MemberBenefitType,
  WebOption,
} from '#/api/member';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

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
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { DATE_TIME_FORMAT_ISO, formatDateTime } from '#/utils/time';

import MemberSelect from '../components/member-select.vue';
import MemberBenefitDetail from './detail.vue';
import MemberBenefitUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  memberId?: number;
  source?: MemberBenefitSource;
  status?: MemberBenefitStatus;
  type?: MemberBenefitType;
}>({
  code: undefined,
  memberId: undefined,
  source: undefined,
  status: undefined,
  type: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberBenefitDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberBenefitUpsert>>();

/** 可发放的权益规则（启用状态） */
const ruleOptions = ref<MemberBenefitRuleDTO[]>([]);
const ruleSelectOptions = computed(() =>
  ruleOptions.value.map((rule) => ({
    label: rule.code ? `${rule.name}（${rule.code}）` : (rule.name ?? `规则#${rule.id}`),
    value: rule.id,
  })),
);

/** 发放抽屉 */
const shipOpen = ref(false);
const shipSubmitting = ref(false);
const shipFormRef = ref();
const shipForm = reactive<{
  expireTime?: string;
  memberId?: number;
  remark?: string;
  ruleId?: number;
  summary?: string;
  totalCount?: number;
}>({});
const shipRules: Record<string, RuleObject[]> = {
  memberId: [{ required: true, message: '请选择接收会员', trigger: 'change' }],
  ruleId: [{ required: true, message: '请选择权益规则', trigger: 'change' }],
};

/** 核销抽屉 */
const useOpen = ref(false);
const useSubmitting = ref(false);
const useFormRef = ref();
const useForm = reactive<{
  benefitId?: number;
  bizNo: string;
  code?: string;
  count: number;
  maxCount?: number;
  name?: string;
  remark?: string;
  summary?: string;
}>({
  bizNo: '',
  count: 1,
});

const nonBlankRule = (message: string): RuleObject => ({
  required: true,
  message,
  trigger: 'blur',
  validator: async (_rule, value: string) => {
    if (!value || !value.trim()) {
      throw new Error(message);
    }
  },
});

const useRules: Record<string, RuleObject[]> = {
  bizNo: [nonBlankRule('请输入核销业务单号')],
  count: [
    {
      required: true,
      message: '核销次数至少 1 次',
      trigger: 'change',
      validator: async (_rule, value: number) => {
        if (!value || value < 1) {
          throw new Error('核销次数至少 1 次');
        }
      },
    },
  ],
  code: [
    {
      trigger: 'blur',
      validator: async (_rule, value: string) => {
        if (!useForm.benefitId && !value?.trim()) {
          throw new Error('请输入权益编码');
        }
      },
    },
  ],
};

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '权益编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '权益名称', width: 180 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'memberId', key: 'memberId', title: '所属会员', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'count', key: 'count', title: '使用次数', width: 100 },
  { dataIndex: 'source', key: 'source', title: '发放来源', width: 110 },
  {
    dataIndex: 'effectiveTime',
    key: 'effectiveTime',
    title: '生效时间',
    width: 170,
  },
  { dataIndex: 'expireTime', key: 'expireTime', title: '失效时间', width: 170 },
  { dataIndex: 'grantTime', key: 'grantTime', title: '发放时间', width: 170 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 190,
  },
];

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

function countText(record: MemberBenefitDTO) {
  const used = record.usedCount ?? 0;
  const limit = record.totalCount ?? 0;
  return limit > 0 ? `${used} / ${limit}` : `${used} / 不限`;
}

/** 剩余可用次数：总次数为 0 表示不限次数 */
function remainingCount(record: MemberBenefitDTO) {
  const limit = record.totalCount ?? 0;
  if (limit <= 0) {
    return Number.POSITIVE_INFINITY;
  }
  return Math.max(limit - (record.usedCount ?? 0), 0);
}

/** 仅「可用」且仍有剩余次数可核销 */
function usable(record: MemberBenefitDTO) {
  return record.status === 'AVAILABLE' && remainingCount(record) > 0;
}

/** 已作废的权益不再允许修改 */
function editable(record: MemberBenefitDTO) {
  return record.status !== 'CANCELED';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, memberId, type, source, status } = queryForm;
    const params: MemberBenefitPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (memberId) params.memberId = memberId;
    if (type) params.type = type;
    if (source) params.source = source;
    if (status) params.status = status;
    const pageData = await getMemberBenefitPageApi(params);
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
  queryForm.code = undefined;
  queryForm.memberId = undefined;
  queryForm.type = undefined;
  queryForm.source = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberBenefitDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: MemberBenefitDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 加载可发放规则（仅启用） */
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

/** 打开发放抽屉 */
async function openShip() {
  shipForm.memberId = undefined;
  shipForm.ruleId = undefined;
  shipForm.totalCount = undefined;
  shipForm.expireTime = undefined;
  shipForm.summary = undefined;
  shipForm.remark = undefined;
  shipOpen.value = true;
  await loadRules();
}

/** 发放：只传会员 + 规则，名称/类型/配置由后端按规则快照固化 */
async function handleShipSubmit() {
  try {
    await shipFormRef.value?.validate();
  } catch {
    return;
  }
  shipSubmitting.value = true;
  try {
    await upsertMemberBenefitApi({
      memberId: shipForm.memberId as number,
      ruleId: shipForm.ruleId as number,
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

/** 生成核销单号（幂等单号，默认按时间生成，可手动改） */
function genBizNo() {
  return `MB${Date.now()}`;
}

/** 打开核销抽屉：传行按权益ID核销，不传则由用户输入权益编码 */
function openUse(row?: MemberBenefitDTO) {
  useForm.benefitId = row?.id;
  useForm.code = row?.code;
  useForm.name = row?.name;
  useForm.count = 1;
  useForm.maxCount = row ? (Number.isFinite(remainingCount(row)) ? remainingCount(row) : undefined) : undefined;
  useForm.bizNo = genBizNo();
  useForm.summary = undefined;
  useForm.remark = undefined;
  useOpen.value = true;
}

/** 核销：bizNo 幂等，重复提交只扣一次次数 */
async function handleUseSubmit() {
  try {
    await useFormRef.value?.validate();
  } catch {
    return;
  }
  useSubmitting.value = true;
  try {
    const result = await useMemberBenefitApi({
      ...(useForm.benefitId ? { benefitId: useForm.benefitId } : {}),
      ...(useForm.code ? { code: useForm.code.trim() } : {}),
      bizNo: useForm.bizNo.trim(),
      count: useForm.count,
      ...(useForm.summary ? { summary: useForm.summary } : {}),
      ...(useForm.remark ? { remark: useForm.remark } : {}),
    });
    if (result && result.success === false) {
      message.error(result.msg ?? '核销失败');
      return;
    }
    message.success(result?.msg ?? '核销成功');
    useOpen.value = false;
    loadData();
  } finally {
    useSubmitting.value = false;
  }
}

onMounted(() => {
  loadData();
  getMemberBenefitTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMemberBenefitStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMemberBenefitSourceOptions().then((options) => {
    sourceOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <div class="text-sm text-text-tertiary">
          权益信息为发放时的规则快照，修改规则不影响已发放权益；核销业务单号重复提交只扣一次次数。
        </div>
      </template>
      <Form.Item label="会员" name="memberId">
        <MemberSelect
          v-model:value="queryForm.memberId"
          class="w-52"
          placeholder="搜索会员昵称"
        />
      </Form.Item>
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
          class="w-36"
          placeholder="请选择来源"
          :options="sourceOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="权益状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Space>
          <Button type="primary" @click="openShip">发放权益</Button>
          <Button @click="openUse()">核销权益</Button>
        </Space>
      </template>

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
        :scroll="{ x: 1600 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText(record.type) }}
          </template>
          <template v-if="column.key === 'memberId'">
            {{ record.memberId ? `会员#${record.memberId}` : '-' }}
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
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MemberBenefitDTO)"
              >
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
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="权益详情"
      width="560px"
    >
      <MemberBenefitDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      title="修改权益"
      width="520px"
    >
      <MemberBenefitUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="shipOpen"
      placement="right"
      title="发放权益"
      width="520px"
    >
      <Form
        ref="shipFormRef"
        :label-col="{ span: 7 }"
        label-wrap
        :model="shipForm"
        :rules="shipRules"
        :wrapper-col="{ span: 17 }"
      >
        <Form.Item label="接收会员" name="memberId">
          <MemberSelect
            v-model:value="shipForm.memberId"
            placeholder="搜索会员昵称"
          />
        </Form.Item>
        <Form.Item label="权益规则" name="ruleId">
          <Select
            v-model:value="shipForm.ruleId"
            :options="ruleSelectOptions"
            placeholder="请选择启用的权益规则"
            show-search
            :filter-option="
              (input: string, option: any) => String(option.label).includes(input)
            "
          />
        </Form.Item>
        <Form.Item
          label="可使用次数"
          name="totalCount"
          extra="留空按规则的次数上限；0 表示不限次数"
        >
          <InputNumber
            v-model:value="shipForm.totalCount"
            class="w-full"
            :min="0"
            placeholder="留空按规则"
          />
        </Form.Item>
        <Form.Item
          label="失效时间"
          name="expireTime"
          extra="留空按规则的有效天数计算"
        >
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
          <Button
            :loading="shipSubmitting"
            type="primary"
            @click="handleShipSubmit"
          >
            确认发放
          </Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="useOpen"
      placement="right"
      :title="useForm.benefitId ? '核销权益' : '按权益编码核销'"
      width="520px"
    >
      <Form
        ref="useFormRef"
        :label-col="{ span: 7 }"
        label-wrap
        :model="useForm"
        :rules="useRules"
      >
        <template v-if="useForm.benefitId">
          <Form.Item label="权益">
            <div class="text-sm">
              {{ useForm.name || '-' }}
              <span class="ml-1 text-xs text-muted-foreground">{{ useForm.code }}</span>
            </div>
          </Form.Item>
        </template>
        <Form.Item v-else label="权益编码" name="code">
          <Input v-model:value="useForm.code" allow-clear placeholder="请输入权益编码" />
        </Form.Item>
        <Form.Item label="核销次数" name="count">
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
          extra="同一单号重复提交只核销一次，请勿手工复用"
        >
          <Input
            v-model:value="useForm.bizNo"
            allow-clear
            placeholder="请输入核销业务单号"
          />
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
          <Button
            :loading="useSubmitting"
            type="primary"
            @click="handleUseSubmit"
          >
            确认核销
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
