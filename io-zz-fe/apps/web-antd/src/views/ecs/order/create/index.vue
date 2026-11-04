<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { TableColumnsType } from 'ant-design-vue';

import type {
  GoodsSkuDTO,
  MemberAddressDTO,
  MerchantDTO,
  MerchantStoreDTO,
  OrderCreateParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { useRouter } from 'vue-router';

import {
  Alert,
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
  getGoodsSkuListApi,
  getMemberAddressListApi,
  getMerchantListApi,
  getMerchantStoreListApi,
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
    { required: true, message: '请选择会员', trigger: 'change', type: 'number' },
  ],
  merchantId: [
    { required: true, message: '请选择商户', trigger: 'change', type: 'number' },
  ],
  storeId: [
    { required: true, message: '请选择门店', trigger: 'change', type: 'number' },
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

/** 前端预估金额（只读提示，最终以订单明细为准） */
const estimateAmount = computed(() =>
  items.value.reduce(
    (sum, e) => sum + (Number(e.price ?? 0) * Number(e.quantity ?? 0)),
    0,
  ),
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
          [e.province, e.city, e.district, e.detail]
            .filter(Boolean)
            .join('') || '（地址未填写）'
        }`,
        value: e.id as number,
      }));
    } catch {
      addressOptions.value = [];
    }
  },
);

/** SKU 选中：回填名称 / 单价 / 图片（快照由后端最终落库，此处仅用于预估与展示） */
function onSkuChange(row: CreateItem, value: number) {
  row.skuId = value;
  const sku = skuMap.get(value);
  if (sku) {
    row.name = sku.name;
    row.price = sku.price;
    row.image = sku.image;
  }
}

async function loadOptions() {
  await loadMerchantOptions();
}

/** 明细列（SKU 可搜索选择 + 数量） */
const itemColumns: TableColumnsType = [
  { dataIndex: 'skuId', key: 'skuId', title: '商品', width: 280 },
  { dataIndex: 'price', key: 'price', title: '单价', width: 110 },
  { dataIndex: 'quantity', key: 'quantity', title: '数量', width: 120 },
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
        <Alert
          class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
          message="下单说明"
          show-icon
          type="info"
        >
          <template #description>
            <ul class="ml-4 list-disc space-y-1">
              <li>选择会员、商户、门店与商品后提交，由后端按「单价 × 数量」计算金额并生成待支付订单。</li>
              <li>商户用于归属与结算，门店用于履约、对账与线下支付门店号；一商户可有多门店。</li>
              <li>商品名称 / 单价 / 收货地址均为下单时快照，商品改价、地址修改不影响历史订单。</li>
              <li>填写收货地址则按快递发货，不填则按门店自提；虚拟商品恒虚拟发货。</li>
            </ul>
          </template>
        </Alert>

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
          <Form.Item label="收货地址（选填）">
            <Select
              v-model:value="form.receiverAddressId"
              :options="addressOptions"
              :disabled="!form.memberId"
              allow-clear
              placeholder="选择该会员的收货地址"
              show-search
            />
            <div class="mt-1 text-xs text-muted-foreground">
              填写收货地址则按快递发货；不填则按门店自提（虚拟商品恒虚拟发货，同一订单可混合履约）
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
          :scroll="{ x: 900 }"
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
                @change="(val: unknown) => onSkuChange(record as CreateItem, val as number)"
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
