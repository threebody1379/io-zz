<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AfterSaleAction,
  AfterSaleDTO,
  AfterSalePageQuery,
  AfterSaleReasonType,
  AfterSaleStatus,
  AfterSaleType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Drawer,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  AFTER_SALE_ACTION_OPTIONS,
  getAfterSalePageApi,
  getAfterSaleWebOptions,
  processAfterSaleApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import AfterSaleApply from './apply.vue';
import AfterSaleDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  afterSaleNoLike?: string;
  memberId?: number;
  orderNo?: string;
  reasonType?: AfterSaleReasonType;
  status?: AfterSaleStatus;
  type?: AfterSaleType;
}>({
  afterSaleNoLike: undefined,
  orderNo: undefined,
  memberId: undefined,
  type: undefined,
  status: undefined,
  reasonType: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<AfterSaleDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const reasonTypeOptions = ref<WebOption[]>([]);
const actionOptions = ref<WebOption[]>(AFTER_SALE_ACTION_OPTIONS);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 申请建单弹窗 */
const applyOpen = ref(false);

/** 动作弹窗 */
const actionOpen = ref(false);
const actionType = ref<AfterSaleAction>('APPROVE');
const actionRow = ref<AfterSaleDTO>();
const actionLoading = ref(false);
const actionForm = reactive<{
  auditRemark?: string;
  cancelReason?: string;
  exchangeLogisticsCompany?: string;
  exchangeLogisticsNo?: string;
  reason?: string;
  remark?: string;
  returnLogisticsCompany?: string;
  returnLogisticsNo?: string;
}>({});

const columns: TableColumnsType = [
  { dataIndex: 'afterSaleNo', key: 'afterSaleNo', title: '售后单号', width: 200 },
  { dataIndex: 'orderNo', key: 'orderNo', title: '关联订单', width: 190 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'applyQuantity', key: 'applyQuantity', title: '件数', width: 80 },
  { dataIndex: 'refundAmount', key: 'refundAmount', title: '申请退款', width: 110 },
  { dataIndex: 'actualRefundAmount', key: 'actualRefundAmount', title: '实际退款', width: 110 },
  { dataIndex: 'exchangeOrderNo', key: 'exchangeOrderNo', title: '换货单号', width: 190 },
  { dataIndex: 'applyTime', key: 'applyTime', title: '申请时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 180 },
];

/** 字典 code → 文本 */
function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function actionText(action: AfterSaleAction) {
  return optionText(actionOptions.value, action);
}

function formatMoney(value?: number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(2);
}

function statusColor(status?: AfterSaleStatus) {
  switch (status) {
    case 'APPROVED': {
      return 'warning';
    }
    case 'CLOSED':
    case 'REJECTED': {
      return 'error';
    }
    case 'COMPLETED': {
      return 'success';
    }
    case 'EXCHANGING':
    case 'REFUNDING': {
      return 'processing';
    }
    case 'RETURNED':
    case 'WAITING_RETURN': {
      return 'blue';
    }
    default: {
      return 'default';
    }
  }
}

/**
 * 当前行可执行的动作：与后端 Action#allowedFrom 的「类型 + 前置状态」准入保持一致，
 * 前端只做按钮收敛，最终仍以后端状态机 CAS 为准。
 */
function availableActions(row: AfterSaleDTO): AfterSaleAction[] {
  const type = row.type;
  const status = row.status;
  if (!type || !status) return [];
  const needReturn = type === 'RETURN_REFUND' || type === 'EXCHANGE';
  const actions: AfterSaleAction[] = [];
  if (status === 'APPLYING') actions.push('APPROVE', 'REJECT');
  if (needReturn && status === 'APPROVED') actions.push('WAITING_RETURN');
  if (needReturn && status === 'WAITING_RETURN') {
    actions.push('RETURN', 'RETURNED');
  }
  if (
    ((type === 'CANCEL' || type === 'REFUND') && status === 'APPROVED') ||
    (type === 'RETURN_REFUND' && status === 'RETURNED')
  ) {
    actions.push('REFUND');
  }
  if (type === 'EXCHANGE' && status === 'RETURNED') {
    actions.push('EXCHANGE_SEND');
  }
  if (
    type !== 'CANCEL' &&
    ['APPLYING', 'APPROVED', 'RETURNED', 'WAITING_RETURN'].includes(status)
  ) {
    actions.push('CLOSE');
  }
  return actions;
}

/** 动作提示（说明各动作对状态/资金的影响） */
const actionHint = computed(() => {
  const hints: Record<AfterSaleAction, string> = {
    APPLY: '',
    APPROVE:
      '审核通过后进入「已同意」：未付款取消单会自动完成；订单页申请换货时已预生成 0 元免支付换货单，仅历史 / 手工申请在此补建。',
    REJECT: '审核拒绝为终态，售后单不再接受任何变更。',
    WAITING_RETURN: '要求买家寄回商品，之后需登记退回物流并确认收货。',
    RETURN: '登记买家寄回的物流信息，售后单状态保持「待寄回」。',
    RETURNED: '确认仓库已收到退货，之后才能发起退款或换货发货。',
    REFUND: '按售后单号逐笔向支付中心发起退款，退款成功事件回写累计实退金额并完成售后单。',
    EXCHANGE_SEND: '确认 0 元换货单已支付并触发履约发出新货，随后完成售后单。',
    CLOSE: '撤销售后为终态；取消订单售后单不支持撤销，需在本页审核完成。',
  };
  return hints[actionType.value];
});

async function loadData() {
  loading.value = true;
  try {
    const {
      afterSaleNoLike,
      memberId,
      orderNo,
      reasonType,
      status,
      type,
    } = queryForm;
    const params: AfterSalePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (afterSaleNoLike) params.afterSaleNoLike = afterSaleNoLike.trim();
    if (orderNo) params.orderNo = orderNo.trim();
    if (memberId !== undefined && memberId !== null) params.memberId = memberId;
    if (type) params.type = type;
    if (status) params.status = status;
    if (reasonType) params.reasonType = reasonType;
    const pageData = await getAfterSalePageApi(params);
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
  queryForm.afterSaleNoLike = undefined;
  queryForm.orderNo = undefined;
  queryForm.memberId = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  queryForm.reasonType = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: AfterSaleDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openAction(action: AfterSaleAction, row: AfterSaleDTO) {
  actionRow.value = row;
  actionType.value = action;
  Object.keys(actionForm).forEach((key) => {
    delete actionForm[key as keyof typeof actionForm];
  });
  actionOpen.value = true;
}

async function submitAction() {
  const row = actionRow.value;
  const action = actionType.value;
  if (!row?.id) return;
  const form = actionForm;
  const params: Record<string, unknown> = {};

  if (action === 'APPROVE' && form.auditRemark?.trim()) {
    params.auditRemark = form.auditRemark.trim();
  }
  if (action === 'REJECT') {
    if (!form.reason?.trim()) {
      message.warning('请填写拒绝原因');
      return;
    }
    params.reason = form.reason.trim();
  }
  if (action === 'WAITING_RETURN' && form.remark?.trim()) {
    params.remark = form.remark.trim();
  }
  if (action === 'RETURN') {
    if (!form.returnLogisticsCompany?.trim() || !form.returnLogisticsNo?.trim()) {
      message.warning('请填写退回物流公司与单号');
      return;
    }
    params.returnLogisticsCompany = form.returnLogisticsCompany.trim();
    params.returnLogisticsNo = form.returnLogisticsNo.trim();
  }
  if (action === 'RETURNED') {
    if (form.returnLogisticsCompany?.trim()) {
      params.returnLogisticsCompany = form.returnLogisticsCompany.trim();
    }
    if (form.returnLogisticsNo?.trim()) {
      params.returnLogisticsNo = form.returnLogisticsNo.trim();
    }
  }
  if (action === 'REFUND' && form.reason?.trim()) {
    params.reason = form.reason.trim();
  }
  if (action === 'EXCHANGE_SEND') {
    if (form.exchangeLogisticsCompany?.trim()) {
      params.exchangeLogisticsCompany = form.exchangeLogisticsCompany.trim();
    }
    if (form.exchangeLogisticsNo?.trim()) {
      params.exchangeLogisticsNo = form.exchangeLogisticsNo.trim();
    }
  }
  if (action === 'CLOSE') {
    if (!form.cancelReason?.trim()) {
      message.warning('请填写撤销原因');
      return;
    }
    params.cancelReason = form.cancelReason.trim();
  }

  actionLoading.value = true;
  try {
    const result = await processAfterSaleApi({
      action,
      id: row.id,
      ...params,
    });
    if (action === 'EXCHANGE_SEND') {
      message.success(`换货已发出：${result.data?.exchangeOrderNo ?? '-'}`);
    } else if (action === 'REFUND') {
      message.success(`退款已发起：${result.afterSale?.afterSaleNo ?? '-'}`);
    } else {
      message.success(`${actionText(action)}成功`);
    }
    actionOpen.value = false;
    loadData();
  } finally {
    actionLoading.value = false;
  }
}

onMounted(async () => {
  loadData();
  const groups = await getAfterSaleWebOptions();
  typeOptions.value = groups.types ?? [];
  statusOptions.value = groups.statuses ?? [];
  reasonTypeOptions.value = groups.reasonTypes ?? [];
  actionOptions.value = groups.actions?.length
    ? groups.actions
    : AFTER_SALE_ACTION_OPTIONS;
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="售后单号" name="afterSaleNoLike">
        <Input
          v-model:value="queryForm.afterSaleNoLike"
          allow-clear
          class="w-52"
          placeholder="支持模糊查询"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="订单号" name="orderNo">
        <Input
          v-model:value="queryForm.orderNo"
          allow-clear
          class="w-52"
          placeholder="请输入关联订单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-32"
          placeholder="请选择"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="原因类型" name="reasonType">
        <Select
          v-model:value="queryForm.reasonType"
          allow-clear
          class="w-36"
          placeholder="请选择"
          :options="
            reasonTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="会员ID" name="memberId">
        <InputNumber
          v-model:value="queryForm.memberId"
          :min="1"
          class="w-32"
          placeholder="会员ID"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="applyOpen = true">申请售后</Button>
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
        :scroll="{ x: 1460 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag>{{ optionText(typeOptions, record.type) }}</Tag>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'refundAmount'">
            {{ formatMoney(record.refundAmount) }}
          </template>
          <template v-if="column.key === 'actualRefundAmount'">
            {{ formatMoney(record.actualRefundAmount) }}
          </template>
          <template v-if="column.key === 'exchangeOrderNo'">
            {{ record.exchangeOrderNo || '-' }}
          </template>
          <template v-if="column.key === 'applyTime'">
            {{ formatDateTime(record.applyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space :size="0" wrap>
              <Button size="small" type="link" @click="openDetail(record as AfterSaleDTO)">
                详情
              </Button>
              <Button
                v-for="action in availableActions(record as AfterSaleDTO)"
                :key="action"
                size="small"
                type="link"
                @click="openAction(action, record as AfterSaleDTO)"
              >
                {{ actionText(action) }}
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="售后单详情" width="720px">
      <AfterSaleDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Button @click="detailOpen = false">关闭</Button>
      </template>
    </Drawer>

    <AfterSaleApply v-model:open="applyOpen" @applied="loadData" />

    <Modal
      :open="actionOpen"
      :title="`${actionText(actionType)} · ${actionRow?.afterSaleNo ?? ''}`"
      :mask-closable="false"
      @cancel="actionOpen = false"
    >
      <Form layout="vertical">
        <Alert v-if="actionHint" class="mb-4" show-icon type="info" :message="actionHint" />

        <template v-if="actionType === 'APPROVE'">
          <Form.Item label="审核备注">
            <Input
              v-model:value="actionForm.auditRemark"
              allow-clear
              placeholder="选填"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'REJECT'">
          <Form.Item label="拒绝原因" required>
            <Input
              v-model:value="actionForm.reason"
              allow-clear
              placeholder="必填"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'WAITING_RETURN'">
          <Form.Item label="寄回说明">
            <Input
              v-model:value="actionForm.remark"
              allow-clear
              placeholder="选填，如退回地址 / 注意事项"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'RETURN' || actionType === 'RETURNED'">
          <Form.Item label="退回物流公司" :required="actionType === 'RETURN'">
            <Input
              v-model:value="actionForm.returnLogisticsCompany"
              allow-clear
              placeholder="如 SF"
            />
          </Form.Item>
          <Form.Item label="退回物流单号" :required="actionType === 'RETURN'">
            <Input
              v-model:value="actionForm.returnLogisticsNo"
              allow-clear
              placeholder="买家寄回的物流单号"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'REFUND'">
          <Form.Item label="退款原因">
            <Input
              v-model:value="actionForm.reason"
              allow-clear
              placeholder="选填"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'EXCHANGE_SEND'">
          <Form.Item label="换货发出物流公司">
            <Input
              v-model:value="actionForm.exchangeLogisticsCompany"
              allow-clear
              placeholder="选填，自动履约时由 TMS 承载"
            />
          </Form.Item>
          <Form.Item label="换货发出物流单号">
            <Input
              v-model:value="actionForm.exchangeLogisticsNo"
              allow-clear
              placeholder="选填"
            />
          </Form.Item>
        </template>

        <template v-else-if="actionType === 'CLOSE'">
          <Form.Item label="撤销原因" required>
            <Input
              v-model:value="actionForm.cancelReason"
              allow-clear
              placeholder="必填"
            />
          </Form.Item>
        </template>
      </Form>

      <template #footer>
        <Button @click="actionOpen = false">取消</Button>
        <Button :loading="actionLoading" type="primary" @click="submitAction">
          确认
        </Button>
      </template>
    </Modal>
  </Page>
</template>
