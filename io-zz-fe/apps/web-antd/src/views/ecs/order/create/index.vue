<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { TableColumnsType } from 'ant-design-vue';

import type {
  GoodsSkuDTO,
  MemberAddressDTO,
  MerchantDTO,
  MerchantStoreDTO,
  OrderCreateParams,
  OrderDeliveryType,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { useRouter } from 'vue-router';

import {
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Spin,
  Table,
} from 'ant-design-vue';

import { Page } from '@vben/common-ui';

import {
  createOrderApi,
  getAvailableDeliveryTypesByType,
  getGoodsSkuListApi,
  getMemberAddressListApi,
  getMerchantListApi,
  getMerchantStoreListApi,
  getOrderDeliveryTypeOptions,
  getOrderItemTypeOptions,
  ORDER_DELIVERY_TYPE_OPTIONS,
} from '#/api';

import MemberSelect from '../../member/components/member-select.vue';

const router = useRouter();

/** 保存中状态 */
const saving = ref(false);

/** 主表单（金额不传，商品快照与金额由后端回查计算；商户 + 门店共同确定订单归属） */
const form = reactive<{
  memberId?: number;
  merchantId?: number;
  storeId?: number;
  receiverAddressId?: number;
  buyerRemark?: string;
}>({
  memberId: undefined,
  merchantId: undefined,
  storeId: undefined,
  receiverAddressId: undefined,
  buyerRemark: '',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  memberId: [
    {
      required: true,
      message: '请选择会员',
      trigger: 'change',
      type: 'number',
    },
  ],
  merchantId: [
    {
      required: true,
      message: '请选择商户',
      trigger: 'change',
      type: 'number',
    },
  ],
  storeId: [
    {
      required: true,
      message: '请选择门店',
      trigger: 'change',
      type: 'number',
    },
  ],
};

/** 可编辑明细：带内部 _key 避免 skuId 为空时 row-key 冲突 */
type CreateItem = {
  _key: number;
  skuId?: number;
  name?: string;
  price?: number;
  image?: string;
  quantity: number;
  /** 本行履约方式（行级权威，随下单提交） */
  deliveryType?: OrderDeliveryType;
  /** 是否手动选择过：手动选择后不再随收货地址重算缺省值 */
  deliveryTypeTouched?: boolean;
  remark?: string;
};

const items = ref<CreateItem[]>([]);
let itemSeq = 0;

/** 商品 / 商户 / 门店 / 地址下拉选项 */
const skuOptions = ref<{ label: string; value: number }[]>([]);
const skuMap = new Map<number, GoodsSkuDTO>();
const merchantOptions = ref<{ label: string; value: number }[]>([]);
const storeOptions = ref<{ label: string; value: number }[]>([]);
const addressOptions = ref<{ label: string; value: number }[]>([]);

/** 履约方式字典（/ecs/order/web-options，内置字典兜底） */
const deliveryTypeOptions = ref<WebOption[]>(ORDER_DELIVERY_TYPE_OPTIONS);

/** 商品类型字典（含 ext.availableDeliveryTypes，映射由后端 Sku.ProductType 下发） */
const itemTypeOptions = ref<WebOption[]>([]);

/** 前端预估金额（只读提示，最终以订单明细为准） */
const estimateAmount = computed(() =>
  items.value.reduce(
    (sum, e) => sum + Number(e.price ?? 0) * Number(e.quantity ?? 0),
    0,
  ),
);

/**
 * 每行可选的履约方式：SKU 显式声明 deliveryMethods 优先，未声明则按商品类型的可用集合；
 * 商品类型集合同时作为声明的白名单（与后端 Sku.ProductType / SkuServiceImpl 同口径）。
 */
function availableDeliveryTypes(row: CreateItem): OrderDeliveryType[] {
  const sku = row.skuId ? skuMap.get(row.skuId) : undefined;
  if (!sku) return [];
  const allowed = getAvailableDeliveryTypesByType(
    sku.type,
    itemTypeOptions.value,
  );
  const declared = sku.deliveryMethods?.length ? sku.deliveryMethods : allowed;
  const allowSet = new Set(allowed);
  return [...new Set(declared)].filter((code) => allowSet.has(code));
}

/** 履约方式下拉选项（文案取字典，字典缺项时回退编码） */
function deliveryOptionsOf(row: CreateItem) {
  return availableDeliveryTypes(row).map((code) => ({
    label: deliveryTypeOptions.value.find((e) => e.code === code)?.name ?? code,
    value: code,
  }));
}

/** 虚拟商品行恒虚拟发货，下拉锁定 */
function isVirtualRow(row: CreateItem) {
  return row.skuId ? skuMap.get(row.skuId)?.type === 'VIRTUAL' : false;
}

/**
 * 缺省履约方式：与后端一致，优先「有收货地址→EXPRESS，否则 PICKUP」；
 * 不在可用集合内时取集合内最优先项（集合按 DeliveryType 优先级排序）。
 */
function defaultDeliveryType(row: CreateItem): OrderDeliveryType | undefined {
  const available = availableDeliveryTypes(row);
  if (available.length === 0) return undefined;
  const addressDefault: OrderDeliveryType = form.receiverAddressId
    ? 'EXPRESS'
    : 'PICKUP';
  return available.includes(addressDefault) ? addressDefault : available[0];
}

/**
 * 是否存在支持快递发货的实物行：有则展示收货地址字段。
 * 只看 SKU 能力而非当前选中值，避免默认自提时无法先选择收货地址。
 */
const needLogistics = computed(() =>
  items.value.some((e) => availableDeliveryTypes(e).includes('EXPRESS')),
);

/** 是否存在快递发货行：只要有，整单必须带收货地址（后端同样校验） */
const requireAddress = computed(() =>
  items.value.some((e) => e.deliveryType === 'EXPRESS'),
);

/** 商品无需物流时清空已选地址，避免提交无效收货地址 */
watch(needLogistics, (need) => {
  if (!need) form.receiverAddressId = undefined;
});

/**
 * 收货地址变化：仅重算未手动选择过的行，与后端缺省推导保持一致。
 * 选地址即默认快递发货，清空则默认门店自提；用户显式选择的行不受影响。
 */
watch(
  () => form.receiverAddressId,
  () => {
    items.value.forEach((row) => {
      if (row.deliveryTypeTouched) return;
      row.deliveryType = defaultDeliveryType(row);
    });
  },
);

function resetForm() {
  form.memberId = undefined;
  form.merchantId = undefined;
  form.storeId = undefined;
  form.receiverAddressId = undefined;
  form.buyerRemark = '';
  items.value = [];
  addressOptions.value = [];
  storeOptions.value = [];
}

function addItem() {
  itemSeq += 1;
  items.value.push({ _key: itemSeq, quantity: 1 });
}

function removeItem(index: number) {
  items.value.splice(index, 1);
}

/** 商户下拉（默认加载启用商户） */
async function loadMerchantOptions() {
  try {
    const list = await getMerchantListApi({ status: 'ENABLE', limitSize: 200 });
    merchantOptions.value = list.map((e: MerchantDTO) => ({
      label: e.name,
      value: e.id as number,
    }));
  } catch {
    merchantOptions.value = [];
  }
}

/** 门店下拉：按所选商户过滤，仅展示启用门店 */
async function loadStoreOptions(merchantId?: number) {
  storeOptions.value = [];
  form.storeId = undefined;
  if (!merchantId) return;
  try {
    const list = await getMerchantStoreListApi({
      merchantId,
      status: 'ENABLE',
      limitSize: 200,
    });
    storeOptions.value = list.map((e: MerchantStoreDTO) => ({
      label: `${e.name}（${e.code || '-'}）`,
      value: e.id as number,
    }));
  } catch {
    storeOptions.value = [];
  }
}

/** 商品 SKU 搜索（按名称模糊，仅启用） */
async function loadSkuOptions(keyword?: string) {
  try {
    const list = await getGoodsSkuListApi({
      name: keyword ? keyword.trim() : undefined,
      status: 'ENABLE',
      limitSize: 50,
    });
    skuOptions.value = list.map((e: GoodsSkuDTO) => ({
      label: `${e.name}（¥${e.price ?? 0}）`,
      value: e.id as number,
    }));
    list.forEach((e) => skuMap.set(e.id as number, e));
  } catch {
    skuOptions.value = [];
  }
}

/** 商户变更：重置门店并重新加载该商户下的门店 */
watch(
  () => form.merchantId,
  (merchantId) => {
    loadStoreOptions(merchantId);
  },
);

/** 会员变更：重置地址并重新加载该会员的收货地址 */
watch(
  () => form.memberId,
  async (memberId) => {
    form.receiverAddressId = undefined;
    addressOptions.value = [];
    if (memberId === undefined || memberId === null) {
      return;
    }
    try {
      const list = await getMemberAddressListApi({
        memberId,
        status: 'ENABLE',
        limitSize: 100,
      });
      addressOptions.value = list.map((e: MemberAddressDTO) => ({
        label: `${e.receiverName ?? ''} ${e.receiverPhone ?? ''} ${
          [e.province, e.city, e.district, e.detail].filter(Boolean).join('') ||
          '（地址未填写）'
        }`,
        value: e.id as number,
      }));
    } catch {
      addressOptions.value = [];
    }
  },
);

/** SKU 选中：回填名称 / 单价 / 图片与缺省履约方式（快照由后端最终落库，此处仅用于预估与展示） */
function onSkuChange(row: CreateItem, value: number) {
  row.skuId = value;
  const sku = value ? skuMap.get(value) : undefined;
  row.name = sku?.name;
  row.price = sku?.price;
  row.image = sku?.image;
  row.deliveryTypeTouched = false;
  row.deliveryType = defaultDeliveryType(row);
}

/** 手动选择履约方式：之后不再随收货地址重算 */
function onDeliveryTypeChange(row: CreateItem, value: OrderDeliveryType) {
  row.deliveryType = value;
  row.deliveryTypeTouched = true;
}

/** 商品类型 / 履约方式字典（字典接口失败时由 API 层回退内置字典） */
async function loadDeliveryTypeOptions() {
  const [deliveryTypes, itemTypes] = await Promise.all([
    getOrderDeliveryTypeOptions(),
    getOrderItemTypeOptions(),
  ]);
  deliveryTypeOptions.value = deliveryTypes;
  itemTypeOptions.value = itemTypes;
}

async function loadOptions() {
  await Promise.all([loadMerchantOptions(), loadDeliveryTypeOptions()]);
}

/** 明细列（SKU 可搜索选择 + 数量 + 行级履约方式） */
const itemColumns: TableColumnsType = [
  { dataIndex: 'skuId', key: 'skuId', title: '商品', width: 280 },
  { dataIndex: 'price', key: 'price', title: '单价', width: 110 },
  { dataIndex: 'quantity', key: 'quantity', title: '数量', width: 120 },
  {
    dataIndex: 'deliveryType',
    key: 'deliveryType',
    title: '履约方式',
    width: 160,
  },
  { dataIndex: 'remark', key: 'remark', title: '行备注', width: 200 },
  { dataIndex: 'operation', key: 'operation', title: '操作', width: 80 },
];

const formRef = ref();

/**
 * 提交下单：整包提交给 /ecs/order/process action=CREATE，
 * 商品快照与金额全部由后端回查计算，前端不传金额字段；
 * 成功后跳转订单列表查看新单。
 */
async function handleSubmit() {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  if (items.value.length === 0) {
    message.warning('请至少添加一件商品');
    return;
  }
  if (items.value.some((e) => !e.skuId || !e.quantity || e.quantity <= 0)) {
    message.warning('请完善商品（SKU 与数量必须大于 0）');
    return;
  }
  if (
    items.value.some(
      (e) =>
        !e.deliveryType || !availableDeliveryTypes(e).includes(e.deliveryType),
    )
  ) {
    message.warning('请为每件商品选择有效的履约方式');
    return;
  }
  if (requireAddress.value && !form.receiverAddressId) {
    message.warning('存在快递发货的商品，请选择收货地址');
    return;
  }

  saving.value = true;
  try {
    const params: OrderCreateParams = {
      action: 'CREATE',
      memberId: form.memberId as number,
      merchantId: form.merchantId as number,
      storeId: form.storeId as number,
      receiverAddressId: form.receiverAddressId,
      buyerRemark: form.buyerRemark ? form.buyerRemark.trim() : undefined,
      items: items.value.map((e) => ({
        skuId: e.skuId as number,
        quantity: e.quantity,
        deliveryType: e.deliveryType,
        remark: e.remark ? e.remark.trim() : undefined,
      })),
    };
    const result = await createOrderApi(params);
    message.success(`下单成功，订单号：${result.order?.orderNo ?? '-'}`);
    router.push({ name: 'EcsOrder' });
  } finally {
    saving.value = false;
  }
}

loadOptions();
</script>

<template>
  <Page>
    <Card title="下单">
      <Spin :spinning="saving">
        <Form
          ref="formRef"
          :label-col="{ span: 5 }"
          :model="form"
          :rules="editRules"
          :wrapper-col="{ span: 19 }"
        >
          <Form.Item label="会员" name="memberId">
            <MemberSelect v-model:value="form.memberId" />
          </Form.Item>
          <Form.Item label="商户" name="merchantId">
            <Select
              v-model:value="form.merchantId"
              :options="merchantOptions"
              allow-clear
              :filter-option="true"
              placeholder="选择归属商户"
              show-search
            />
          </Form.Item>
          <Form.Item label="门店" name="storeId">
            <Select
              v-model:value="form.storeId"
              :options="storeOptions"
              :disabled="!form.merchantId"
              allow-clear
              :filter-option="true"
              placeholder="选择履约门店（先选商户）"
              show-search
            />
          </Form.Item>
          <Form.Item
            v-if="needLogistics"
            :label="requireAddress ? '收货地址（必填）' : '收货地址（选填）'"
          >
            <Select
              v-model:value="form.receiverAddressId"
              :options="addressOptions"
              :disabled="!form.memberId"
              allow-clear
              placeholder="选择该会员的收货地址"
              show-search
            />
            <div class="mt-1 text-xs text-muted-foreground">
              选择收货地址后，未手动指定履约方式的商品默认按快递发货；可在商品明细中逐行调整（虚拟商品恒虚拟发货，同一订单可混合履约）。快递发货必须选择收货地址。
            </div>
          </Form.Item>
          <Form.Item label="买家留言">
            <Input
              v-model:value="form.buyerRemark"
              placeholder="选填，买家下单备注"
            />
          </Form.Item>
        </Form>

        <div class="mb-2 flex items-center justify-between">
          <span class="text-sm font-semibold">商品明细</span>
          <Button size="small" type="primary" @click="addItem">添加商品</Button>
        </div>
        <Table
          :columns="itemColumns"
          :data-source="items"
          :pagination="false"
          :scroll="{ x: 1060 }"
          row-key="_key"
          size="small"
        >
          <template #bodyCell="{ column, record, index }">
            <template v-if="column.key === 'skuId'">
              <Select
                :value="(record as CreateItem).skuId"
                :options="skuOptions"
                allow-clear
                :filter-option="false"
                placeholder="搜索商品名称"
                show-search
                style="width: 100%"
                @search="loadSkuOptions"
                @focus="loadSkuOptions()"
                @change="
                  (val: unknown) =>
                    onSkuChange(record as CreateItem, val as number)
                "
              />
            </template>
            <template v-if="column.key === 'price'">
              {{
                (record as CreateItem).price != null
                  ? `¥${(record as CreateItem).price}`
                  : '-'
              }}
            </template>
            <template v-if="column.key === 'quantity'">
              <InputNumber
                v-model:value="(record as CreateItem).quantity"
                :min="1"
                size="small"
                style="width: 100%"
              />
            </template>
            <template v-if="column.key === 'deliveryType'">
              <Select
                :value="(record as CreateItem).deliveryType"
                :options="deliveryOptionsOf(record as CreateItem)"
                :disabled="
                  !(record as CreateItem).skuId ||
                  isVirtualRow(record as CreateItem)
                "
                placeholder="选择履约方式"
                size="small"
                style="width: 100%"
                @change="
                  (val: unknown) =>
                    onDeliveryTypeChange(
                      record as CreateItem,
                      val as OrderDeliveryType,
                    )
                "
              />
            </template>
            <template v-if="column.key === 'remark'">
              <Input
                v-model:value="(record as CreateItem).remark"
                placeholder="选填"
                size="small"
              />
            </template>
            <template v-if="column.key === 'operation'">
              <Button
                danger
                size="small"
                type="link"
                @click="removeItem(index as number)"
              >
                删除
              </Button>
            </template>
          </template>
        </Table>

        <div class="mt-3 text-right text-sm">
          预估金额（仅供参考）：<span class="font-semibold text-primary">
            ¥{{ estimateAmount.toFixed(2) }}
          </span>
        </div>
        <Space class="mt-4 flex w-full justify-end">
          <Button :loading="saving" @click="resetForm">重置</Button>
          <Button :loading="saving" type="primary" @click="handleSubmit">
            提交下单
          </Button>
        </Space>
      </Spin>
    </Card>
  </Page>
</template>
