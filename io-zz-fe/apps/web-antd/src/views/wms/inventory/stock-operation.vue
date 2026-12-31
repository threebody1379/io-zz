<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SkuDTO,
  WmsCoreLocationDTO,
  WmsCoreLpnDTO,
  WmsCoreLpnType,
  WmsCoreSourceType,
  WmsCoreStockAction,
  WmsCoreStockBizType,
  WmsCoreStockFreezeDTO,
  WmsCoreWarehouseDTO,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  adjustWmsCoreStockApi,
  freezeWmsCoreStockApi,
  getSkuListApi,
  getWmsCoreLocationListApi,
  getWmsCoreLpnTypeOptions,
  getWmsCoreSourceTypeOptions,
  getWmsCoreStockBizTypeOptions,
  getWmsCoreWarehouseListApi,
  moveWmsCoreStockApi,
  putawayWmsCoreStockApi,
  receiveWmsCoreStockApi,
  releaseWmsCoreStockApi,
  reserveWmsCoreStockApi,
  shipWmsCoreStockApi,
  unfreezeWmsCoreStockApi,
} from '#/api';

interface StockOperationProps {
  /** 当前动作 */
  action?: WmsCoreStockAction;
  /** 库存作业对应的 LPN（收货/解冻可为空） */
  lpn?: null | WmsCoreLpnDTO;
  /** 解冻动作对应的冻结单 */
  freeze?: null | WmsCoreStockFreezeDTO;
}

const props = withDefaults(defineProps<StockOperationProps>(), {
  action: 'receive',
  freeze: null,
  lpn: null,
});

const emit = defineEmits<{
  success: [];
}>();

interface OperationForm {
  batchNo?: string;
  bizType: WmsCoreStockBizType;
  code?: string;
  deltaQty?: number;
  expiryDate?: string;
  freezeId?: number;
  freezeQty?: number;
  lpnId?: number;
  lpnType: WmsCoreLpnType;
  locationId?: number;
  productionDate?: string;
  qty?: number;
  reason?: string;
  relatedOrderNo?: string;
  remark?: string;
  skuCode?: string;
  skuId?: number;
  skuName?: string;
  sourceId?: number;
  sourceItemId?: number;
  sourceType?: WmsCoreSourceType;
  targetLocationId?: number;
  version?: number;
  warehouseId?: number;
}

function createDefaultForm(): OperationForm {
  return {
    batchNo: undefined,
    bizType: 'PURCHASE_IN',
    code: undefined,
    deltaQty: undefined,
    expiryDate: undefined,
    freezeId: undefined,
    freezeQty: undefined,
    lpnId: undefined,
    lpnType: 'PALLET',
    locationId: undefined,
    productionDate: undefined,
    qty: undefined,
    reason: undefined,
    relatedOrderNo: undefined,
    remark: undefined,
    skuCode: undefined,
    skuId: undefined,
    skuName: undefined,
    sourceId: undefined,
    sourceItemId: undefined,
    sourceType: undefined,
    targetLocationId: undefined,
    version: undefined,
    warehouseId: undefined,
  };
}

const formRef = ref();
const form = reactive<OperationForm>(createDefaultForm());
const saving = ref(false);
const loadingOptions = ref(false);

const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const locationOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<{ label: string; value: number }[]>([]);
const skuMap = ref<Record<number, SkuDTO>>({});
const lpnTypeOptions = ref<{ label: string; value: string }[]>([]);
const bizTypeOptions = ref<{ label: string; value: string }[]>([]);
const sourceTypeOptions = ref<{ label: string; value: string }[]>([]);

const isReceive = computed(() => props.action === 'receive');
const isUnfreeze = computed(() => props.action === 'unfreeze');
const isLocationChange = computed(
  () => props.action === 'putaway' || props.action === 'move',
);
const isOrderAction = computed(() =>
  ['reserve', 'release', 'ship'].includes(props.action),
);
const needItemId = computed(
  () => props.action === 'reserve' || props.action === 'release',
);

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

/** 去掉空字符串，避免空值下发触发后端参数校验失败 */
function text(value?: string) {
  const trimmed = value?.trim();
  return trimmed || undefined;
}

function positiveRule(label: string, allowNegative = false): RuleObject {
  return {
    trigger: 'change',
    validator: (_rule: unknown, value: number | undefined) => {
      if (
        value === undefined ||
        value === null ||
        Number.isNaN(Number(value))
      ) {
        return Promise.reject(new Error(`请输入${label}`));
      }
      if (allowNegative ? Number(value) === 0 : Number(value) <= 0) {
        return Promise.reject(
          new Error(allowNegative ? `${label}不能为 0` : `${label}必须大于 0`),
        );
      }
      return Promise.resolve();
    },
  };
}

const rules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {};
  if (isReceive.value) {
    result.qty = [
      { required: true, message: '请输入入库数量' },
      positiveRule('入库数量'),
    ];
    result.skuId = [
      { required: true, message: '请选择商品SKU', trigger: 'change' },
    ];
    result.warehouseId = [
      { required: true, message: '请选择仓库', trigger: 'change' },
    ];
  } else if (isUnfreeze.value) {
    result.qty = [
      { required: true, message: '请输入解冻数量' },
      positiveRule('解冻数量'),
    ];
  } else if (isLocationChange.value) {
    result.targetLocationId = [
      { required: true, message: '请选择目标库位', trigger: 'change' },
    ];
  } else if (props.action === 'adjust') {
    result.deltaQty = [
      { required: true, message: '请输入调整量' },
      positiveRule('调整量', true),
    ];
  } else if (props.action === 'freeze') {
    result.freezeQty = [
      { required: true, message: '请输入冻结数量' },
      positiveRule('冻结数量'),
    ];
  } else {
    result.qty = [
      { required: true, message: '请输入数量' },
      positiveRule('数量'),
    ];
    if (isOrderAction.value) {
      result.relatedOrderNo = [
        { required: true, message: '请输入关联业务单号', trigger: 'blur' },
      ];
      result.sourceId = [
        { required: true, message: '请输入来源单据 ID', trigger: 'change' },
      ];
    }
    if (needItemId.value) {
      result.sourceItemId = [
        { required: true, message: '请输入来源明细行 ID', trigger: 'change' },
      ];
    }
  }
  return result;
});

/** 动作提示（后端 processor 的业务前置条件） */
const ACTION_TIPS: Record<WmsCoreStockAction, string> = {
  receive:
    '仅用于无采购 / 退货单据的直收或补录；正式收货请到「仓储管理 > 入库单」发起，避免重复入库与流水来源混乱。首次收货会新建 LPN，初始库位可留空（留空为在途，需后续上架）。',
  putaway:
    '上架要求 LPN 当前未上架（库位为空），目标库位须与本 LPN 同仓且启用。',
  move: '移库要求 LPN 当前已上架，目标库位须与本 LPN 同仓且不同于当前库位。',
  reserve:
    '订单占用把可用数量转为锁定数量，来源类型固定为出库单，来源单据与明细行必填。',
  release:
    '订单释放把锁定数量转回可用数量，来源类型固定为出库单，来源单据与明细行必填。',
  ship: '销售出库只扣减锁定数量与总数量，需先完成订单占用。',
  adjust: '盘点调整量可正可负，但不能为 0；调整后可用与总量均不得为负。',
  freeze: '冻结要求 LPN 已上架，冻结数量不超过可用数量，会同时生成冻结单。',
  unfreeze: '解冻数量不超过冻结单剩余冻结量；version 取冻结单版本。',
};
const actionTip = computed(() => ACTION_TIPS[props.action] ?? '');

/** 加载仓库下拉 */
function loadWarehouses() {
  getWmsCoreWarehouseListApi({ limitSize: 200 })
    .then((list) => {
      warehouseOptions.value = (list ?? []).map(
        (item: WmsCoreWarehouseDTO) => ({
          label: item.name || item.code || String(item.id),
          value: item.id,
        }),
      );
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
}

/** 按仓库加载库位下拉 */
function loadLocations(warehouseId?: number) {
  if (!warehouseId) {
    locationOptions.value = [];
    return;
  }
  getWmsCoreLocationListApi({ warehouseId, limitSize: 200 })
    .then((list) => {
      locationOptions.value = (list ?? []).map((item: WmsCoreLocationDTO) => ({
        label:
          `${item.code || ''} ${item.name || ''}`.trim() || String(item.id),
        value: item.id,
      }));
    })
    .catch(() => {
      locationOptions.value = [];
    });
}

/** 加载 SKU 下拉（收货时使用） */
function loadSkus() {
  getSkuListApi({ limitSize: 200 })
    .then((list) => {
      const map: Record<number, SkuDTO> = {};
      skuOptions.value = (list ?? []).map((item: SkuDTO) => {
        map[item.id] = item;
        return {
          label: item.name
            ? `${item.name}${item.code ? ` (${item.code})` : ''}`
            : item.code || String(item.id),
          value: item.id,
        };
      });
      skuMap.value = map;
    })
    .catch(() => {
      skuOptions.value = [];
    });
}

/** 选择 SKU 时回填编码/名称 */
watch(
  () => form.skuId,
  (val) => {
    if (isReceive.value) {
      const sku =
        val === undefined || val === null ? undefined : skuMap.value[val];
      form.skuCode = sku?.code;
      form.skuName = sku?.name;
    }
  },
);

/** 切换仓库时重新加载库位 */
watch(
  () => form.warehouseId,
  (val) => {
    const current = form.locationId;
    loadLocations(val);
    if (
      current &&
      !locationOptions.value.some((item) => item.value === current)
    ) {
      form.locationId = undefined;
    }
  },
);

/** 根据动作与传入的 LPN/冻结单重置表单 */
watch(
  () => [props.action, props.lpn, props.freeze] as const,
  () => {
    Object.assign(form, createDefaultForm());
    if (isUnfreeze.value && props.freeze) {
      form.freezeId = props.freeze.id;
      form.qty =
        (props.freeze.freezeQty ?? 0) - (props.freeze.releasedQty ?? 0);
      form.version = props.freeze.version;
      form.reason = props.freeze.reason;
      form.relatedOrderNo = props.freeze.relatedOrderNo;
      form.warehouseId = props.freeze.warehouseId;
      loadLocations(form.warehouseId);
      formRef.value?.clearValidate?.();
      return;
    }
    if (props.lpn) {
      form.lpnId = props.lpn.id;
      form.version = props.lpn.version;
      form.warehouseId = props.lpn.warehouseId;
      form.locationId = props.lpn.locationId;
      form.skuId = props.lpn.skuId;
      form.skuCode = props.lpn.skuCode;
      form.skuName = props.lpn.skuName;
      form.batchNo = props.lpn.batchNo;
      form.relatedOrderNo =
        props.action === 'freeze' ? props.lpn.code : undefined;
      loadLocations(form.warehouseId);
      if (
        props.action === 'reserve' ||
        props.action === 'adjust' ||
        props.action === 'freeze'
      ) {
        form.qty = props.lpn.availableQty;
        form.freezeQty = props.lpn.availableQty;
        form.deltaQty = undefined;
      }
      if (props.action === 'release' || props.action === 'ship') {
        form.qty = props.lpn.lockedQty;
      }
      if (props.action === 'adjust') {
        form.sourceType = 'STOCK_CHECK';
      } else if (props.action === 'move') {
        form.sourceType = 'TRANSFER';
      }
    }
    formRef.value?.clearValidate?.();
  },
  { immediate: true },
);

onMounted(() => {
  loadingOptions.value = true;
  loadWarehouses();
  loadSkus();
  getWmsCoreLpnTypeOptions()
    .then((list) => {
      lpnTypeOptions.value = list.map((item) => ({
        label: item.name,
        value: item.code,
      }));
    })
    .catch(() => {
      lpnTypeOptions.value = [];
    });
  getWmsCoreStockBizTypeOptions()
    .then((list) => {
      bizTypeOptions.value = list
        .filter((item) => ['PURCHASE_IN', 'RETURN_IN'].includes(item.code))
        .map((item) => ({ label: item.name, value: item.code }));
    })
    .catch(() => {
      bizTypeOptions.value = [];
    });
  getWmsCoreSourceTypeOptions()
    .then((list) => {
      sourceTypeOptions.value = list.map((item) => ({
        label: item.name,
        value: item.code,
      }));
    })
    .catch(() => {
      sourceTypeOptions.value = [];
    })
    .finally(() => {
      loadingOptions.value = false;
    });
});

/** 提交当前库存作业（抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    if (isReceive.value) {
      await receiveWmsCoreStockApi({
        code: text(form.code),
        lpnType: form.lpnType,
        warehouseId: form.warehouseId as number,
        locationId: form.locationId,
        skuId: form.skuId as number,
        skuCode: text(form.skuCode),
        skuName: text(form.skuName),
        batchNo: text(form.batchNo),
        productionDate: text(form.productionDate),
        expiryDate: text(form.expiryDate),
        qty: form.qty as number,
        bizType: form.bizType,
        sourceType: form.sourceType,
        sourceId: form.sourceId,
        sourceItemId: form.sourceItemId,
        relatedOrderNo: text(form.relatedOrderNo),
        reason: text(form.reason),
        remark: text(form.remark),
      });
    } else if (isUnfreeze.value) {
      await unfreezeWmsCoreStockApi({
        freezeId: form.freezeId as number,
        qty: form.qty as number,
        version: form.version,
        sourceType: form.sourceType,
        sourceId: form.sourceId,
        sourceItemId: form.sourceItemId,
        reason: text(form.reason),
        remark: text(form.remark),
      });
    } else if (isLocationChange.value) {
      const params = {
        lpnId: form.lpnId as number,
        version: form.version,
        targetLocationId: form.targetLocationId as number,
        sourceType: form.sourceType,
        sourceId: form.sourceId,
        relatedOrderNo: text(form.relatedOrderNo),
        reason: text(form.reason),
        remark: text(form.remark),
      };
      await (props.action === 'putaway'
        ? putawayWmsCoreStockApi(params)
        : moveWmsCoreStockApi(params));
    } else if (props.action === 'adjust') {
      await adjustWmsCoreStockApi({
        lpnId: form.lpnId as number,
        deltaQty: form.deltaQty as number,
        version: form.version,
        sourceType: form.sourceType,
        sourceId: form.sourceId,
        sourceItemId: form.sourceItemId,
        relatedOrderNo: text(form.relatedOrderNo),
        reason: text(form.reason),
        remark: text(form.remark),
      });
    } else if (props.action === 'freeze') {
      await freezeWmsCoreStockApi({
        lpnId: form.lpnId as number,
        freezeQty: form.freezeQty as number,
        version: form.version,
        sourceType: form.sourceType,
        sourceId: form.sourceId,
        sourceItemId: form.sourceItemId,
        relatedOrderNo: text(form.relatedOrderNo),
        reason: text(form.reason),
        remark: text(form.remark),
      });
    } else {
      const params = {
        lpnId: form.lpnId as number,
        qty: form.qty as number,
        version: form.version,
        // 订单类动作由后端强制要求 OUTBOUND
        sourceType: isOrderAction.value
          ? ('OUTBOUND' as WmsCoreSourceType)
          : form.sourceType,
        sourceId: form.sourceId,
        sourceItemId: form.sourceItemId,
        relatedOrderNo: text(form.relatedOrderNo),
        reason: text(form.reason),
        remark: text(form.remark),
      };
      if (props.action === 'reserve') {
        await reserveWmsCoreStockApi(params);
      } else if (props.action === 'release') {
        await releaseWmsCoreStockApi(params);
      } else {
        await shipWmsCoreStockApi(params);
      }
    }
    message.success('库存作业成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loadingOptions">
    <Alert
      v-if="actionTip"
      class="mb-4"
      show-icon
      :type="props.action === 'receive' ? 'warning' : 'info'"
    >
      <template #description>{{ actionTip }}</template>
    </Alert>

    <div
      v-if="lpn && !isReceive && !isUnfreeze"
      class="mb-4 rounded bg-muted/40 px-3 py-2 text-xs text-text-tertiary"
    >
      LPN {{ lpn.code || '-' }} ｜ {{ lpn.warehouseName || '-' }} ｜
      {{ lpn.skuName || lpn.skuCode || '-' }} ｜ 可用
      {{ fmt(lpn.availableQty) }} ｜ 锁定 {{ fmt(lpn.lockedQty) }} ｜ 冻结
      {{ fmt(lpn.frozenQty) }} ｜ 总量 {{ fmt(lpn.totalQty) }}
    </div>
    <div
      v-if="isUnfreeze && freeze"
      class="mb-4 rounded bg-muted/40 px-3 py-2 text-xs text-text-tertiary"
    >
      冻结单 {{ freeze.code || '-' }} ｜ LPN {{ freeze.lpnCode || '-' }} ｜ 冻结
      {{ fmt(freeze.freezeQty) }} ｜ 已解冻 {{ fmt(freeze.releasedQty) }}
    </div>

    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 18 }"
    >
      <template v-if="isReceive">
        <Form.Item label="LPN 编码" name="code">
          <Input v-model:value="form.code" placeholder="留空由系统发号" />
        </Form.Item>
        <Form.Item label="容器类型" name="lpnType">
          <Select
            v-model:value="form.lpnType"
            :options="lpnTypeOptions"
            placeholder="请选择容器类型"
          />
        </Form.Item>
        <Form.Item label="仓库" name="warehouseId">
          <Select
            v-model:value="form.warehouseId"
            :options="warehouseOptions"
            placeholder="请选择仓库"
            show-search
          />
        </Form.Item>
        <Form.Item label="初始库位" name="locationId">
          <Select
            v-model:value="form.locationId"
            :options="locationOptions"
            allow-clear
            placeholder="留空表示在途，需后续上架"
            show-search
          />
        </Form.Item>
        <Form.Item label="商品SKU" name="skuId">
          <Select
            v-model:value="form.skuId"
            :options="skuOptions"
            placeholder="请选择商品SKU"
            show-search
          />
        </Form.Item>
        <Form.Item label="入库数量" name="qty">
          <InputNumber
            v-model:value="form.qty"
            :min="0"
            :precision="3"
            class="w-full"
            placeholder="大于 0"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Select
            v-model:value="form.bizType"
            :options="bizTypeOptions"
            placeholder="请选择业务类型"
          />
        </Form.Item>
        <Form.Item label="批次号" name="batchNo">
          <Input v-model:value="form.batchNo" placeholder="请输入批次号" />
        </Form.Item>
        <Form.Item label="生产日期" name="productionDate">
          <Input v-model:value="form.productionDate" placeholder="yyyy-MM-dd" />
        </Form.Item>
        <Form.Item label="有效期至" name="expiryDate">
          <Input v-model:value="form.expiryDate" placeholder="yyyy-MM-dd" />
        </Form.Item>
        <Form.Item label="关联单号" name="relatedOrderNo">
          <Input
            v-model:value="form.relatedOrderNo"
            placeholder="请输入关联业务单号"
          />
        </Form.Item>
      </template>

      <template v-else-if="isUnfreeze">
        <Form.Item label="冻结单" name="freezeId">
          <Input :value="freeze?.code || String(freeze?.id || '')" disabled />
        </Form.Item>
        <Form.Item label="解冻数量" name="qty">
          <InputNumber
            v-model:value="form.qty"
            :min="0"
            :precision="3"
            class="w-full"
          />
        </Form.Item>
      </template>

      <template v-else>
        <template v-if="isLocationChange">
          <Form.Item label="目标库位" name="targetLocationId">
            <Select
              v-model:value="form.targetLocationId"
              :options="locationOptions"
              placeholder="请选择目标库位"
              show-search
            />
          </Form.Item>
        </template>
        <template v-else-if="isOrderAction">
          <Form.Item label="数量" name="qty">
            <InputNumber
              v-model:value="form.qty"
              :min="0"
              :precision="3"
              class="w-full"
            />
          </Form.Item>
        </template>
        <template v-else-if="props.action === 'adjust'">
          <Form.Item label="调整量" name="deltaQty">
            <InputNumber
              v-model:value="form.deltaQty"
              :precision="3"
              class="w-full"
              placeholder="正数增加、负数减少，不能为 0"
            />
          </Form.Item>
        </template>

        <Form.Item
          v-if="props.action !== 'freeze'"
          label="来源类型"
          name="sourceType"
        >
          <Select
            v-model:value="form.sourceType"
            :options="sourceTypeOptions"
            :disabled="isOrderAction"
            allow-clear
            placeholder="留空记为系统自动"
          />
        </Form.Item>
        <Form.Item label="来源单据 ID" name="sourceId">
          <InputNumber
            v-model:value="form.sourceId"
            :min="1"
            class="w-full"
            placeholder="选填"
          />
        </Form.Item>
        <Form.Item
          v-if="needItemId || props.action === 'adjust'"
          label="来源明细行 ID"
          name="sourceItemId"
        >
          <InputNumber
            v-model:value="form.sourceItemId"
            :min="1"
            class="w-full"
            placeholder="选填"
          />
        </Form.Item>
        <Form.Item label="关联单号" name="relatedOrderNo">
          <Input
            v-model:value="form.relatedOrderNo"
            placeholder="请输入关联业务单号"
          />
        </Form.Item>
      </template>

      <Form.Item
        v-if="props.action === 'freeze'"
        label="冻结数量"
        name="freezeQty"
      >
        <InputNumber
          v-model:value="form.freezeQty"
          :min="0"
          :precision="3"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="业务原因" name="reason">
        <Input v-model:value="form.reason" placeholder="请输入业务原因" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
