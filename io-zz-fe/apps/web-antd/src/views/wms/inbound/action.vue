<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  WmsCoreLpnDTO,
  WmsCoreLpnType,
  WmsInboundAction,
  WmsInboundItemDTO,
  WmsInboundOrderDTO,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  DatePicker,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  arriveWmsInboundApi,
  cancelWmsInboundApi,
  completeWmsInboundApi,
  getWmsCoreLocationListApi,
  getWmsCoreLpnDetailApi,
  getWmsCoreLpnTypeOptions,
  getWmsInboundDetailApi,
  putawayWmsInboundApi,
  receiveWmsInboundApi,
} from '#/api';

const props = defineProps<{
  action: WmsInboundAction;
  order: WmsInboundOrderDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

const ACTION_TEXT: Record<WmsInboundAction, string> = {
  arrive: '到货',
  cancel: '取消',
  complete: '完成',
  putaway: '上架',
  receive: '收货',
};

interface LpnOption {
  label: string;
  lpn: WmsCoreLpnDTO;
  value: number;
}

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const detail = ref<null | WmsInboundOrderDTO>(null);
const lpnOptions = ref<LpnOption[]>([]);
const locationOptions = ref<{ label: string; value: number }[]>([]);
const lpnTypeOptions = ref<{ code: string; name: string }[]>([]);

const receiveForm = reactive<{
  batchNo?: string;
  expiryDate?: string;
  itemId?: number;
  locationId?: number;
  lpnCode?: string;
  lpnType: WmsCoreLpnType;
  productionDate?: string;
  qty?: number;
  remark?: string;
  unitVolume?: number;
  unitWeight?: number;
}>({
  batchNo: undefined,
  expiryDate: undefined,
  itemId: undefined,
  lpnCode: undefined,
  lpnType: 'PALLET',
  locationId: undefined,
  productionDate: undefined,
  qty: undefined,
  remark: undefined,
  unitVolume: undefined,
  unitWeight: undefined,
});

const putawayForm = reactive<{
  lpnId?: number;
  remark?: string;
  targetLocationId?: number;
}>({
  lpnId: undefined,
  remark: undefined,
  targetLocationId: undefined,
});

const availableItems = computed(() =>
  (detail.value?.items ?? []).filter((item) => remainingOf(item) > 0),
);

const selectedItem = computed(() =>
  availableItems.value.find((item) => item.id === receiveForm.itemId),
);

const rules = computed(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {};
  if (props.action === 'receive') {
    result.itemId = [
      { required: true, message: '请选择入库明细行', trigger: 'change' },
    ];
    result.qty = [
      { required: true, message: '请输入收货数量', trigger: 'blur' },
    ];
  }
  if (props.action === 'putaway') {
    result.lpnId = [
      { required: true, message: '请选择在途 LPN', trigger: 'change' },
    ];
    result.targetLocationId = [
      { required: true, message: '请选择目标库位', trigger: 'change' },
    ];
  }
  return result;
});

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function remainingOf(item: WmsInboundItemDTO) {
  return Math.max(0, Number(item.planQty ?? 0) - Number(item.receivedQty ?? 0));
}

function applyItemDefaults(item?: WmsInboundItemDTO) {
  receiveForm.batchNo = item?.batchNo;
  receiveForm.expiryDate = item?.expiryDate;
  receiveForm.qty = item ? remainingOf(item) : undefined;
}

function handleItemChange(value: SelectValue) {
  const itemId = typeof value === 'number' ? value : undefined;
  receiveForm.itemId = itemId;
  applyItemDefaults(availableItems.value.find((item) => item.id === itemId));
}

async function loadInTransitLpns(order: WmsInboundOrderDTO) {
  const lpnIds = [
    ...new Set(
      (order.stockRecords ?? [])
        .filter((record) => record.lpnId)
        .map((record) => record.lpnId as number),
    ),
  ];
  if (!lpnIds.length) {
    lpnOptions.value = [];
    return;
  }
  const lpns = await Promise.all(
    lpnIds.map((id) => getWmsCoreLpnDetailApi(id).catch(() => null)),
  );
  lpnOptions.value = lpns
    .filter((lpn): lpn is WmsCoreLpnDTO => !!lpn && !lpn.locationId)
    .map((lpn) => ({
      value: lpn.id,
      label: `${lpn.code || `LPN-${lpn.id}`} · ${lpn.skuName || lpn.skuCode || '-'} · ${fmtQty(lpn.totalQty)}`,
      lpn,
    }));
}

watch(
  () => props.order.id,
  async () => {
    loading.value = true;
    detail.value = null;
    lpnOptions.value = [];
    locationOptions.value = [];
    try {
      const order = await getWmsInboundDetailApi(props.order.id);
      detail.value = order;
      if (props.action === 'receive') {
        const first = availableItems.value[0];
        receiveForm.itemId = first?.id;
        applyItemDefaults(first);
      }
      if (props.action === 'putaway') await loadInTransitLpns(order);
      if (props.action === 'receive' || props.action === 'putaway') {
        await Promise.all([
          getWmsCoreLpnTypeOptions()
            .then((list) => {
              lpnTypeOptions.value = list;
            })
            .catch(() => {
              lpnTypeOptions.value = [];
            }),
        ]);
        const locations = await getWmsCoreLocationListApi({
          warehouseId: order.warehouseId,
          status: 'ENABLE',
          limitSize: 500,
        }).catch(() => []);
        locationOptions.value = locations.map((item) => ({
          label:
            `${item.code || ''} ${item.name || ''}`.trim() || String(item.id),
          value: item.id,
        }));
      }
    } catch {
      message.error('入库单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  const orderId = props.order.id;
  const version = detail.value?.version ?? props.order.version;
  saving.value = true;
  try {
    if (
      props.action === 'arrive' ||
      props.action === 'complete' ||
      props.action === 'cancel'
    ) {
      if (version === undefined) {
        message.error('缺少入库单版本号，请刷新后重试');
        return false;
      }
      const params = { orderId, version };
      if (props.action === 'arrive') await arriveWmsInboundApi(params);
      if (props.action === 'complete') await completeWmsInboundApi(params);
      if (props.action === 'cancel') await cancelWmsInboundApi(params);
    } else {
      try {
        await formRef.value?.validate();
      } catch {
        return false;
      }
      if (props.action === 'receive') {
        const remaining = selectedItem.value
          ? remainingOf(selectedItem.value)
          : 0;
        if (!receiveForm.qty || receiveForm.qty <= 0) {
          message.error('收货数量必须大于 0');
          return false;
        }
        if (receiveForm.qty > remaining) {
          message.error(`本次收货不能超过可收数量 ${fmtQty(remaining)}`);
          return false;
        }
        await receiveWmsInboundApi({
          orderId,
          itemId: receiveForm.itemId as number,
          qty: receiveForm.qty,
          lpnCode: receiveForm.lpnCode?.trim() || undefined,
          lpnType: receiveForm.lpnType,
          locationId: receiveForm.locationId,
          batchNo: receiveForm.batchNo?.trim() || undefined,
          productionDate: receiveForm.productionDate || undefined,
          expiryDate: receiveForm.expiryDate || undefined,
          unitWeight: receiveForm.unitWeight,
          unitVolume: receiveForm.unitVolume,
          remark: receiveForm.remark?.trim() || undefined,
        });
      } else {
        const lpn = lpnOptions.value.find(
          (item) => item.value === putawayForm.lpnId,
        );
        if (!lpn) {
          message.error('请选择在途 LPN');
          return false;
        }
        await putawayWmsInboundApi({
          orderId,
          lpnId: lpn.value,
          lpnVersion: lpn.lpn.version ?? 0,
          targetLocationId: putawayForm.targetLocationId as number,
          remark: putawayForm.remark?.trim() || undefined,
        });
      }
    }
    message.success(`${ACTION_TEXT[props.action]}成功`);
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
    <Alert
      v-if="action === 'arrive'"
      message="确认到货？"
      description="单据将从「已创建」推进到「已到货」，之后可以按明细行收货。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'complete'"
      message="确认完成入库？"
      description="要求所有明细行均已收足计划量，且本单收货生成的 LPN 均已上架。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'cancel'"
      message="确认取消入库单？"
      description="仅未发生收货的单据可以取消，取消后不可再收货。"
      show-icon
      type="warning"
    />
    <div class="mt-3 text-sm text-text-tertiary">
      单据：{{ order.code || '-' }}
    </div>

    <Form
      v-if="action === 'receive'"
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="receiveForm"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
      class="mt-4"
    >
      <Form.Item label="入库明细行" name="itemId">
        <Select
          :options="
            availableItems.map((item) => ({
              label: `行${item.lineNo} · ${item.skuName || item.skuCode || '-'} · 可收 ${fmtQty(remainingOf(item))}`,
              value: item.id,
            }))
          "
          :value="receiveForm.itemId"
          placeholder="请选择明细行"
          show-search
          @change="handleItemChange"
        />
      </Form.Item>
      <Form.Item label="可收数量">
        <div class="text-sm">
          {{ fmtQty(selectedItem ? remainingOf(selectedItem) : 0) }}
        </div>
      </Form.Item>
      <Form.Item label="本次收货数量" name="qty">
        <InputNumber
          v-model:value="receiveForm.qty"
          :max="selectedItem ? remainingOf(selectedItem) : undefined"
          :min="0.001"
          :precision="3"
          class="w-full"
          placeholder="本次实收数量"
        />
      </Form.Item>
      <Form.Item label="LPN 容器类型" name="lpnType">
        <Select
          v-model:value="receiveForm.lpnType"
          :options="
            lpnTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="LPN 编码" name="lpnCode">
        <Input
          v-model:value="receiveForm.lpnCode"
          placeholder="留空由系统发号"
        />
      </Form.Item>
      <Form.Item label="收货即上架库位" name="locationId">
        <Select
          v-model:value="receiveForm.locationId"
          :options="locationOptions"
          allow-clear
          placeholder="可留空，LPN 先落在途"
          show-search
        />
        <div class="mt-1 text-xs text-text-tertiary">
          选择库位后 LPN 直接上架；不选择则生成在途 LPN，后续单独上架。
        </div>
      </Form.Item>
      <Form.Item label="实际批次" name="batchNo">
        <Input
          v-model:value="receiveForm.batchNo"
          placeholder="留空取计划批次"
        />
      </Form.Item>
      <Form.Item label="生产日期" name="productionDate">
        <DatePicker
          v-model:value="receiveForm.productionDate"
          class="w-full"
          value-format="YYYY-MM-DD"
        />
      </Form.Item>
      <Form.Item label="有效期至" name="expiryDate">
        <DatePicker
          v-model:value="receiveForm.expiryDate"
          class="w-full"
          value-format="YYYY-MM-DD"
        />
      </Form.Item>
      <Form.Item label="单件重量 / 体积">
        <div class="flex gap-2">
          <InputNumber
            v-model:value="receiveForm.unitWeight"
            :min="0"
            :precision="3"
            class="flex-1"
            placeholder="重量 kg"
          />
          <InputNumber
            v-model:value="receiveForm.unitVolume"
            :min="0"
            :precision="3"
            class="flex-1"
            placeholder="体积 cm³"
          />
        </div>
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="receiveForm.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>

    <Form
      v-else-if="action === 'putaway'"
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="putawayForm"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
      class="mt-4"
    >
      <Form.Item label="在途 LPN" name="lpnId">
        <Select
          v-model:value="putawayForm.lpnId"
          :options="
            lpnOptions.map((item) => ({ label: item.label, value: item.value }))
          "
          placeholder="请选择本单收货生成的在途 LPN"
          show-search
        />
      </Form.Item>
      <Form.Item label="目标库位" name="targetLocationId">
        <Select
          v-model:value="putawayForm.targetLocationId"
          :options="locationOptions"
          placeholder="请选择目标库位"
          show-search
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="putawayForm.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
