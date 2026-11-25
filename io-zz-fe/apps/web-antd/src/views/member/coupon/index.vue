<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CouponSource,
  CouponStatus,
  CouponTemplateDTO,
  CouponType,
  MemberCouponDTO,
  MemberCouponPageQuery,
  WebOption,
} from '#/api/member';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getCouponSourceOptions,
  getCouponStatusOptions,
  getCouponTemplateListApi,
  getCouponTypeOptions,
  getMemberCouponPageApi,
  shipMemberCouponApi,
  useMemberCouponApi,
} from '#/api/member';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import MemberSelect from '../components/member-select.vue';
import MemberCouponDetail from './detail.vue';
import MemberCouponUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  memberId?: number;
  orderNo?: string;
  source?: CouponSource;
  status?: CouponStatus;
  type?: CouponType;
}>({
  code: undefined,
  memberId: undefined,
  orderNo: undefined,
  source: undefined,
  status: undefined,
  type: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberCouponDTO[]>([]);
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
const upsertRef = ref<InstanceType<typeof MemberCouponUpsert>>();

/** 发放抽屉 */
const shipOpen = ref(false);
const shipSubmitting = ref(false);
const shipFormRef = ref();
const shipForm = reactive<{
  memberId?: number;
  remark?: string;
  source?: CouponSource;
  sourceNo?: string;
  summary?: string;
  templateId?: number;
}>({
  source: 'MANUAL',
});
const shipRules: Record<string, RuleObject[]> = {
  memberId: [{ required: true, message: '请选择接收会员', trigger: 'change' }],
  templateId: [
    { required: true, message: '请选择优惠券模板', trigger: 'change' },
  ],
};

/** 核销抽屉 */
const useOpen = ref(false);
const useSubmitting = ref(false);
const useFormRef = ref();
const useForm = reactive<{
  bizNo: string;
  code?: string;
  couponId?: number;
  name?: string;
  orderNo: string;
  remark?: string;
  summary?: string;
}>({
  bizNo: '',
  orderNo: '',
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
  orderNo: [{ required: true, message: '请输入关联订单号', trigger: 'blur' }],
  code: [
    {
      trigger: 'blur',
      validator: async (_rule, value: string) => {
        if (!useForm.couponId && !value?.trim()) {
          throw new Error('请输入券码');
        }
      },
    },
  ],
};

/** 可发放的优惠券模板 */
const templateOptions = ref<CouponTemplateDTO[]>([]);
const templateSelectOptions = computed(() =>
  templateOptions.value.map((template) => ({
    label: template.code
      ? `${template.name ?? '未命名模板'}（${template.code}）`
      : (template.name ?? `模板#${template.id}`),
    value: template.id,
  })),
);

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '券码', width: 170 },
  { dataIndex: 'name', key: 'name', title: '券名称', width: 180 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'memberId', key: 'memberId', title: '所属会员', width: 120 },
  { dataIndex: 'source', key: 'source', title: '发放来源', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'effectiveTime',
    key: 'effectiveTime',
    title: '生效时间',
    width: 180,
  },
  { dataIndex: 'expireTime', key: 'expireTime', title: '失效时间', width: 180 },
  { dataIndex: 'grantTime', key: 'grantTime', title: '发放时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 200,
  },
];

const STATUS_COLOR: Record<string, string> = {
  AVAILABLE: 'success',
  CANCELED: 'error',
  EXPIRED: 'default',
  FROZEN: 'processing',
  USED: 'warning',
};

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: CouponType) {
  return optionText(typeOptions.value, type);
}

function statusText(status?: CouponStatus) {
  return optionText(statusOptions.value, status);
}

function sourceText(source?: CouponSource) {
  return optionText(sourceOptions.value, source);
}

/** 仅可用券可核销 */
function usable(row: MemberCouponDTO) {
  return row.status === 'AVAILABLE';
}

/** 已使用的券不可再改状态 */
function editable(row: MemberCouponDTO) {
  return row.status !== 'USED';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, memberId, type, source, status, orderNo } = queryForm;
    const params: MemberCouponPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (memberId) params.memberId = memberId;
    if (type) params.type = type;
    if (source) params.source = source;
    if (status) params.status = status;
    if (orderNo) params.orderNo = orderNo;
    const pageData = await getMemberCouponPageApi(params);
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
  queryForm.orderNo = undefined;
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

function openDetail(row: MemberCouponDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: MemberCouponDTO) {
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

/** 加载可发放模板（仅启用） */
async function loadTemplates() {
  try {
    templateOptions.value = await getCouponTemplateListApi({
      status: 'ENABLE',
      limitSize: 200,
    });
  } catch {
    templateOptions.value = [];
  }
}

/** 打开发放抽屉 */
async function openShip() {
  shipForm.memberId = undefined;
  shipForm.templateId = undefined;
  shipForm.source = 'MANUAL';
  shipForm.sourceNo = undefined;
  shipForm.summary = undefined;
  shipForm.remark = undefined;
  shipOpen.value = true;
  await loadTemplates();
}

/** 发券：按模板校验发行量/限领，来源单号相同时幂等 */
async function handleShipSubmit() {
  try {
    await shipFormRef.value?.validate();
  } catch {
    return;
  }
  shipSubmitting.value = true;
  try {
    const result = await shipMemberCouponApi({
      memberId: shipForm.memberId as number,
      templateId: shipForm.templateId as number,
      ...(shipForm.source ? { source: shipForm.source } : {}),
      ...(shipForm.sourceNo ? { sourceNo: shipForm.sourceNo } : {}),
      ...(shipForm.summary ? { summary: shipForm.summary } : {}),
      ...(shipForm.remark ? { remark: shipForm.remark } : {}),
    });
    if (result && result.success === false) {
      message.error(result.msg ?? '发放失败');
      return;
    }
    message.success(result?.msg ?? '发放成功');
    shipOpen.value = false;
    handleSearch();
  } finally {
    shipSubmitting.value = false;
  }
}

/** 生成核销单号（幂等单号，默认按时间生成，可手动改） */
function genBizNo() {
  return `UC${Date.now()}`;
}

/** 打开核销抽屉；传行则按券ID核销，不传则由用户输入券码 */
function openUse(row?: MemberCouponDTO) {
  useForm.couponId = row?.id;
  useForm.code = row?.code;
  useForm.name = row?.name;
  useForm.bizNo = genBizNo();
  useForm.orderNo = '';
  useForm.summary = undefined;
  useForm.remark = undefined;
  useOpen.value = true;
}

/** 核销：bizNo 幂等，重复提交返回首次结果 */
async function handleUseSubmit() {
  try {
    await useFormRef.value?.validate();
  } catch {
    return;
  }
  useSubmitting.value = true;
  try {
    const result = await useMemberCouponApi({
      bizNo: useForm.bizNo.trim(),
      orderNo: useForm.orderNo.trim(),
      ...(useForm.couponId ? { couponId: useForm.couponId } : {}),
      ...(useForm.code ? { code: useForm.code.trim() } : {}),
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
  getCouponTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getCouponStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getCouponSourceOptions().then((options) => {
    sourceOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <div class="text-sm text-text-tertiary">
          券码为核销凭证；券信息为发放时的模板快照，修改模板不影响已发放的券。
        </div>
      </template>
      <Form.Item label="会员" name="memberId">
        <MemberSelect
          v-model:value="queryForm.memberId"
          class="w-52"
          placeholder="搜索会员昵称"
        />
      </Form.Item>
      <Form.Item label="券码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入券码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="券类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="发放来源" name="source">
        <Select
          v-model:value="queryForm.source"
          allow-clear
          class="w-36"
          placeholder="请选择来源"
          :options="
            sourceOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="券状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="订单号" name="orderNo">
        <Input
          v-model:value="queryForm.orderNo"
          allow-clear
          class="w-44"
          placeholder="核销关联订单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Space>
          <Button type="primary" @click="openShip">发放优惠券</Button>
          <Button @click="openUse()">核销券码</Button>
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
          <template v-if="column.key === 'source'">
            {{ sourceText(record.source) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="STATUS_COLOR[record.status ?? ''] ?? 'default'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'effectiveTime'">
            {{ formatDateTime(record.effectiveTime) }}
          </template>
          <template v-if="column.key === 'expireTime'">
            {{
              record.expireTime ? formatDateTime(record.expireTime) : '长期有效'
            }}
          </template>
          <template v-if="column.key === 'grantTime'">
            {{ formatDateTime(record.grantTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MemberCouponDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record as MemberCouponDTO)"
                size="small"
                type="link"
                @click="openEdit(record as MemberCouponDTO)"
              >
                修改
              </Button>
              <Button
                v-if="usable(record as MemberCouponDTO)"
                size="small"
                type="link"
                @click="openUse(record as MemberCouponDTO)"
              >
                核销
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="会员优惠券详情"
      width="560px"
    >
      <MemberCouponDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      title="修改会员优惠券"
      width="520px"
    >
      <MemberCouponUpsert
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
      title="发放优惠券"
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
        <Form.Item label="优惠券模板" name="templateId">
          <Select
            v-model:value="shipForm.templateId"
            :options="templateSelectOptions"
            placeholder="请选择启用的模板"
            show-search
            :filter-option="
              (input: string, option: any) =>
                String(option.label).includes(input)
            "
          />
        </Form.Item>
        <Form.Item label="发放来源" name="source">
          <Select
            v-model:value="shipForm.source"
            :options="
              sourceOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item
          label="来源单号"
          name="sourceNo"
          extra="相同会员+模板+单号重复发放时幂等返回已有券；留空不做幂等校验"
        >
          <Input
            v-model:value="shipForm.sourceNo"
            allow-clear
            placeholder="选填"
          />
        </Form.Item>
        <Form.Item label="摘要" name="summary">
          <Input
            v-model:value="shipForm.summary"
            allow-clear
            placeholder="选填"
          />
        </Form.Item>
        <Form.Item label="备注" name="remark">
          <Input
            v-model:value="shipForm.remark"
            allow-clear
            placeholder="选填"
          />
        </Form.Item>
      </Form>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="shipOpen = false">取消</Button>
          <Button
            :loading="shipSubmitting"
            type="primary"
            @click="handleShipSubmit"
            >确认发放</Button
          >
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="useOpen"
      placement="right"
      :title="useForm.couponId ? '核销优惠券' : '按券码核销'"
      width="520px"
    >
      <Form
        ref="useFormRef"
        :label-col="{ span: 7 }"
        label-wrap
        :model="useForm"
        :rules="useRules"
      >
        <template v-if="useForm.couponId">
          <Form.Item label="优惠券">
            <div class="text-sm">
              {{ useForm.name || '-' }}
              <span class="ml-1 text-xs text-muted-foreground">{{
                useForm.code
              }}</span>
            </div>
          </Form.Item>
        </template>
        <Form.Item v-else label="券码" name="code">
          <Input
            v-model:value="useForm.code"
            allow-clear
            placeholder="请输入券码"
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
        <Form.Item label="关联订单号" name="orderNo">
          <Input
            v-model:value="useForm.orderNo"
            allow-clear
            placeholder="请输入订单号"
          />
        </Form.Item>
        <Form.Item label="摘要" name="summary">
          <Input
            v-model:value="useForm.summary"
            allow-clear
            placeholder="选填"
          />
        </Form.Item>
        <Form.Item label="备注" name="remark">
          <Input
            v-model:value="useForm.remark"
            allow-clear
            placeholder="选填"
          />
        </Form.Item>
      </Form>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="useOpen = false">取消</Button>
          <Button
            :loading="useSubmitting"
            type="primary"
            @click="handleUseSubmit"
            >确认核销</Button
          >
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
