<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CartItemDTO,
  CartSettleDTO,
  GoodsSkuDTO,
  GoodsSpuDTO,
  MerchantDTO,
  MerchantStoreDTO,
  OrderCreateParams,
  OrderDeliveryType,
  TmsSupplierType,
  WebOption,
} from '#/api';
import type { MemberAddressDTO } from '#/api/member';
import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

import { computed, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Checkbox,
  Col,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Radio,
  Row,
  Select,
  Space,
  Spin,
  Table,
} from 'ant-design-vue';

import {
  clearCartApi,
  createOrderApi,
  getAvailableDeliveryTypesByType,
  getCartItemListApi,
  getCartSupplierTypeOptionsApi,
  getGoodsSkuListApi,
  getGoodsSpuListApi,
  getLogisticsSupplierListApi,
  getMerchantListApi,
  getMerchantStoreListApi,
  getOrderDeliveryTypeOptions,
  getOrderItemTypeOptions,
  ORDER_DELIVERY_TYPE_OPTIONS,
  removeCartItemsApi,
  selectCartItemsApi,
  settleCartApi,
  TMS_SUPPLIER_TYPE_OPTIONS,
  upsertCartItemApi,
} from '#/api';
import { getMemberAddressListApi, upsertMemberAddressApi } from '#/api/member';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import { createMobileRule } from '#/utils/validate';
import MemberSelect from '#/views/member/components/member-select.vue';

const router = useRouter();

/** 提交中 / 购物车加载中 / 加购中 */
const saving = ref(false);
const cartLoading = ref(false);
const adding = ref(false);

/** 主表单（金额不传，商品快照与金额由后端回查计算；商户 + 门店共同确定订单归属） */
const form = reactive<{
  buyerRemark?: string;
  memberId?: number;
  merchantId?: number;
  receiverAddressId?: number;
  storeId?: number;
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

/**
 * 选货区：先按 SPU 过滤，再选择该 SPU 下的 SKU，最后加入购物车。
 * 行级履约方式随加购一起落购物车，后端下单时按此值生成订单明细。
 */
const pick = reactive<{
  deliveryType?: OrderDeliveryType;
  quantity: number;
  remark?: string;
  skuId?: number;
  spuId?: number;
  supplierType?: TmsSupplierType;
}>({
  spuId: undefined,
  skuId: undefined,
  quantity: 1,
  deliveryType: undefined,
  supplierType: undefined,
  remark: '',
});

/** 商品 / 商户 / 门店下拉选项 */
const spuOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<{ label: string; value: number }[]>([]);
const skuMap = new Map<number, GoodsSkuDTO>();
const merchantOptions = ref<{ label: string; value: number }[]>([]);
const storeOptions = ref<{ label: string; value: number }[]>([]);

/** 收货地址录入方式：会员地址带入 / 手动录入 */
type AddressMode = 'manual' | 'member';
/** 省市区录入方式：级联选择（带区划编码） / 直接手填名称 */
type RegionMode = 'picker' | 'text';

const ADDRESS_MODE_OPTIONS: { label: string; value: AddressMode }[] = [
  { label: '会员地址带入', value: 'member' },
  { label: '手动录入', value: 'manual' },
];

const addressMode = ref<AddressMode>('member');
const regionMode = ref<RegionMode>('picker');

/** 会员地址簿（保留完整 DTO，便于「带入」时回填省市区与收货信息） */
const memberAddresses = ref<MemberAddressDTO[]>([]);
const addressOptions = computed(() =>
  memberAddresses.value.map((e) => ({
    label: `${e.receiverName ?? ''} ${e.receiverPhone ?? ''} ${
      [e.province, e.city, e.district, e.detail].filter(Boolean).join('') ||
      '（地址未填写）'
    }`,
    value: e.id as number,
  })),
);

/** 手动录入的地址草稿（省市区名称 + 编码成对，与 member_address 字段一致） */
interface ManualAddress {
  detail: string;
  receiverName: string;
  receiverPhone: string;
  region: RegionValue;
}

function emptyManualAddress(): ManualAddress {
  return { receiverName: '', receiverPhone: '', region: {}, detail: '' };
}

const manualAddress = reactive<ManualAddress>(emptyManualAddress());
/** 手动区「从会员地址带入」选中的地址 */
const bringInAddressId = ref<number>();
/** 带入 / 上次建档对应的地址ID：草稿未改动时直接复用，避免重复建档 */
const manualSourceId = ref<number>();
let manualSourceSnapshot = '';

/** 履约方式字典（/ecs/order/web-options，内置字典兜底） */
const deliveryTypeOptions = ref<WebOption[]>(ORDER_DELIVERY_TYPE_OPTIONS);

/** 商品类型字典（含 ext.availableDeliveryTypes，映射由后端 Sku.ProductType 下发） */
const itemTypeOptions = ref<WebOption[]>([]);

/** 可用承运商（/ecs/cart/web-options，只含启用且已装配的档案） */
const supplierTypeOptions = ref<{ label: string; value: TmsSupplierType }[]>(
  [],
);

/** 购物车（按会员 + 门店从后端加载，勾选状态以服务端特性位为准） */
const cartItems = ref<CartItemDTO[]>([]);
const settleResult = ref<CartSettleDTO | null>(null);

/**
 * 是否已勾选：优先用 DTO 的 selected（isSelected() 序列化），
 * 未下发时按特性位兜底（CartItem.Feature.SELECTED = 1 << 0，与后端口径一致）。
 */
function isCartSelected(row: CartItemDTO) {
  if (typeof row.selected === 'boolean') return row.selected;
  return (Number(row.feature ?? 0) & 1) === 1;
}

/** 已勾选的购物车项：下单时作为 cartItemIds 提交 */
const selectedCartIds = computed(() =>
  cartItems.value
    .filter((e) => isCartSelected(e) && e.id !== null && e.id !== undefined)
    .map((e) => e.id as number),
);

/** 当前选中的 SKU（用于展示名称与售价） */
const pickSku = computed(() =>
  pick.skuId ? skuMap.get(pick.skuId) : undefined,
);

/** 预估应付：优先用 /cart/settle 的预结算结果，失败时按 SKU 售价本地估算 */
const estimateAmount = computed(() => {
  const backend = settleResult.value?.payAmount;
  if (typeof backend === 'number') return backend;
  return cartItems.value
    .filter((e) => isCartSelected(e))
    .reduce(
      (sum, e) =>
        sum + Number(e.skuSummary?.price ?? 0) * Number(e.quantity ?? 0),
      0,
    );
});

/**
 * SKU 可用履约方式：显式声明 deliveryMethods 优先，未声明则按商品类型的可用集合；
 * 商品类型集合同时作为声明的白名单（与后端 Sku.ProductType / SkuServiceImpl 同口径）。
 */
function availableDeliveryTypesOf(sku?: GoodsSkuDTO): OrderDeliveryType[] {
  if (!sku) return [];
  const allowed = getAvailableDeliveryTypesByType(
    sku.type,
    itemTypeOptions.value,
  );
  const declared = sku.deliveryMethods?.length ? sku.deliveryMethods : allowed;
  const allowSet = new Set(allowed);
  return [...new Set(declared)].filter((code) => allowSet.has(code));
}

/** 购物车行可用履约方式（SKU 概要由 /cart/list needSku 回填） */
function cartDeliveryTypes(row: CartItemDTO): OrderDeliveryType[] {
  const summary = row.skuSummary;
  if (!summary) return [];
  const allowed = getAvailableDeliveryTypesByType(
    summary.itemType,
    itemTypeOptions.value,
  );
  const declared = summary.deliveryMethods?.length
    ? summary.deliveryMethods
    : allowed;
  const allowSet = new Set(allowed);
  return [...new Set(declared)].filter((code) => allowSet.has(code));
}

/** 下拉选项（文案取字典，字典缺项时回退编码） */
function deliveryOptions(codes: OrderDeliveryType[]) {
  return codes.map((code) => ({
    label: deliveryTypeOptions.value.find((e) => e.code === code)?.name ?? code,
    value: code,
  }));
}

/** 缺省履约方式：与后端一致，优先「有收货地址→EXPRESS，否则 PICKUP」 */
function defaultDeliveryType(sku?: GoodsSkuDTO): OrderDeliveryType | undefined {
  const available = availableDeliveryTypesOf(sku);
  if (available.length === 0) return undefined;
  const addressDefault: OrderDeliveryType = form.receiverAddressId
    ? 'EXPRESS'
    : 'PICKUP';
  return available.includes(addressDefault) ? addressDefault : available[0];
}

/** 虚拟商品行恒虚拟发货，下拉锁定 */
function isVirtualCartRow(row: CartItemDTO) {
  const itemType = row.skuSummary?.itemType;
  return itemType === 'BENEFIT' || itemType === 'VIRTUAL';
}

/**
 * 只有购物车已勾选行里出现「快递发货」（deliveryType === 'EXPRESS'）时才显示收货地址。
 * 商品只是「支持」快递不算；自提 / 到店核销 / 虚拟发货 / 空购物车都不显示，
 * 一旦出现快递发货行就必须填写（后端同样按快递行校验）。
 */
const hasExpressDelivery = computed(() =>
  cartItems.value.some(
    (e) => isCartSelected(e) && e.deliveryType === 'EXPRESS',
  ),
);

/** 没有快递发货行时清空已选地址与手动草稿，避免提交无效收货地址 */
watch(hasExpressDelivery, (hasExpress) => {
  if (!hasExpress) {
    form.receiverAddressId = undefined;
    resetManualAddress();
    addressMode.value = 'member';
  }
});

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

/** SPU 下拉（按名称模糊，仅启用；后端模糊字段为 nameLike） */
async function loadSpuOptions(keyword?: string) {
  try {
    const list = await getGoodsSpuListApi({
      nameLike: keyword ? keyword.trim() : undefined,
      status: 'ENABLE',
      limitSize: 50,
    });
    spuOptions.value = list.map((e: GoodsSpuDTO) => ({
      label: `${e.name}${e.code ? `（${e.code}）` : ''}`,
      value: e.id as number,
    }));
  } catch {
    spuOptions.value = [];
  }
}

/** SKU 下拉：按所选 SPU 精确过滤（后端 ListReq.spuId 已支持），仅启用在售商品 */
async function loadSkuOptions(spuId?: number) {
  skuOptions.value = [];
  skuMap.clear();
  pick.skuId = undefined;
  pick.deliveryType = undefined;
  if (!spuId) return;
  try {
    const list = await getGoodsSkuListApi({
      spuId,
      status: 'ENABLE',
      limitSize: 200,
    });
    skuOptions.value = list.map((e: GoodsSkuDTO) => ({
      label: `${e.mdSkuName}（¥${e.price ?? 0}）`,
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

/** 加载会员地址簿（下单选择 / 手动录入带入共用） */
async function loadMemberAddresses(memberId?: number) {
  memberAddresses.value = [];
  if (memberId === undefined || memberId === null) return;
  try {
    memberAddresses.value = await getMemberAddressListApi({
      memberId,
      status: 'ENABLE',
      limitSize: 100,
    });
  } catch {
    memberAddresses.value = [];
  }
}

/** 清空手动录入草稿与带入来源 */
function resetManualAddress() {
  Object.assign(manualAddress, emptyManualAddress());
  bringInAddressId.value = undefined;
  manualSourceId.value = undefined;
  manualSourceSnapshot = '';
  regionMode.value = 'picker';
}

/** 草稿快照：判断带入 / 上次建档后内容是否被改动 */
function manualAddressSnapshot() {
  const r = manualAddress.region;
  return [
    manualAddress.receiverName.trim(),
    manualAddress.receiverPhone.trim(),
    r.province ?? '',
    r.provinceCode ?? '',
    r.city ?? '',
    r.cityCode ?? '',
    r.district ?? '',
    r.districtCode ?? '',
    r.town ?? '',
    r.townCode ?? '',
    manualAddress.detail.trim(),
  ].join('|');
}

/** 从会员地址带入：回填收货信息与省市区，可继续修改后下单 */
function onBringInAddress(id?: number) {
  bringInAddressId.value = id;
  const address = memberAddresses.value.find((e) => e.id === id);
  if (!address) return;
  manualAddress.receiverName = address.receiverName ?? '';
  manualAddress.receiverPhone = address.receiverPhone ?? '';
  manualAddress.region = {
    province: address.province,
    provinceCode: address.provinceCode,
    city: address.city,
    cityCode: address.cityCode,
    district: address.district,
    districtCode: address.districtCode,
    town: address.town,
    townCode: address.townCode,
  };
  manualAddress.detail = address.detail ?? '';
  // 历史地址可能没有区划编码，级联无法按编码反查，此时用手填模式展示
  regionMode.value =
    address.provinceCode && address.cityCode && address.districtCode
      ? 'picker'
      : 'text';
  manualSourceId.value = id;
  manualSourceSnapshot = manualAddressSnapshot();
  form.receiverAddressId = id;
}

/** 省市区「级联选择 / 手填名称」互切：手填不带编码，先清掉旧编码避免名称与编码错配 */
function toggleRegionMode() {
  regionMode.value = regionMode.value === 'picker' ? 'text' : 'picker';
  if (regionMode.value === 'text') {
    const { province, city, district } = manualAddress.region;
    manualAddress.region = { province, city, district };
  }
}

/** 手动录入是否完全为空（此时视为不选地址，保持缺省自提口径） */
function isManualAddressEmpty() {
  const r = manualAddress.region;
  return (
    !manualAddress.receiverName.trim() &&
    !manualAddress.receiverPhone.trim() &&
    !manualAddress.detail.trim() &&
    !r.province &&
    !r.city &&
    !r.district
  );
}

/** 手动录入校验（组合控件无法交给 Form 统一校验，提交前逐项检查） */
function validateManualAddress() {
  const r = manualAddress.region;
  if (!r.province || !r.city || !r.district) {
    message.warning(
      regionMode.value === 'picker'
        ? '请选择省 / 市 / 区(县)'
        : '请填写省 / 市 / 区(县)',
    );
    return false;
  }
  if (!manualAddress.receiverName.trim()) {
    message.warning('请输入收货人');
    return false;
  }
  const phone = manualAddress.receiverPhone.trim();
  if (!phone) {
    message.warning('请输入收货电话');
    return false;
  }
  const pattern = createMobileRule().pattern;
  let phoneValid = true;
  if (pattern instanceof RegExp) {
    phoneValid = pattern.test(phone);
  } else if (typeof pattern === 'string') {
    phoneValid = new RegExp(pattern).test(phone);
  }
  if (!phoneValid) {
    message.warning('请输入正确的手机号码');
    return false;
  }
  if (!manualAddress.detail.trim()) {
    message.warning('请输入详细地址');
    return false;
  }
  return true;
}

/**
 * 解析最终提交给 /order/process 的 receiverAddressId。
 * 后端下单只认 member_address.id（订单地址取该记录快照，不接受地址字段直传），
 * 因此手动录入的地址先经 /member/address/upsert 建档，再拿返回的 id 下单；
 * 草稿与带入 / 上次建档内容一致时直接复用原 id，避免重复建档。
 */
async function resolveReceiverAddressId(): Promise<number | undefined> {
  // 没有出现快递发货行时不建档、不提交收货地址
  if (!hasExpressDelivery.value) return undefined;
  if (addressMode.value === 'member') return form.receiverAddressId;
  if (isManualAddressEmpty()) return undefined;
  if (
    manualSourceId.value &&
    manualAddressSnapshot() === manualSourceSnapshot
  ) {
    return manualSourceId.value;
  }
  const r = manualAddress.region;
  const { address } = await upsertMemberAddressApi({
    memberId: form.memberId as number,
    receiverName: manualAddress.receiverName.trim(),
    receiverPhone: manualAddress.receiverPhone.trim(),
    province: r.province,
    provinceCode: r.provinceCode,
    city: r.city,
    cityCode: r.cityCode,
    district: r.district,
    districtCode: r.districtCode,
    town: r.town,
    townCode: r.townCode,
    detail: manualAddress.detail.trim(),
    status: 'ENABLE',
  });
  const id = address?.id;
  if (!id) {
    message.error('收货地址保存失败，请重试');
    return undefined;
  }
  manualSourceId.value = id;
  manualSourceSnapshot = manualAddressSnapshot();
  form.receiverAddressId = id;
  await loadMemberAddresses(form.memberId);
  return id;
}

/** 会员变更：重置地址并重新加载该会员的收货地址 */
watch(
  () => form.memberId,
  (memberId) => {
    form.receiverAddressId = undefined;
    resetManualAddress();
    addressMode.value = 'member';
    void loadMemberAddresses(memberId);
  },
);

/** SPU 变更：重新拉取该 SPU 下的 SKU */
watch(
  () => pick.spuId,
  (spuId) => {
    loadSkuOptions(spuId);
  },
);

/** SKU 选中：回填缺省履约方式与承运商 */
function onSkuChange(value?: number) {
  pick.skuId = value;
  pick.deliveryType = defaultDeliveryType(
    value ? skuMap.get(value) : undefined,
  );
  pick.supplierType =
    pick.deliveryType === 'EXPRESS'
      ? supplierTypeOptions.value[0]?.value
      : undefined;
}

/**
 * 可用承运商：优先取 /cart/web-options 的 supplierTypes（后端重启后下发，含「已装配适配器」过滤）；
 * 后端尚未重启时该字段缺失，退化为直接查启用档案，保证下拉立即可用。
 */
async function loadSupplierTypeOptions() {
  const options = await getCartSupplierTypeOptionsApi().catch(() => null);
  let types: { code: string; name?: string }[] = options?.supplierTypes ?? [];
  if (types.length === 0) {
    const suppliers = await getLogisticsSupplierListApi({
      status: 'ENABLE',
      limitSize: 200,
    }).catch(() => []);
    const codes = [
      ...new Set(
        suppliers
          .map((e) => e.type)
          .filter((t): t is TmsSupplierType => t === 'SF' || t === 'MOCK'),
      ),
    ];
    types = codes.map(
      (code) =>
        TMS_SUPPLIER_TYPE_OPTIONS.find((e) => e.code === code) ?? {
          code,
          name: code,
        },
    );
  }
  supplierTypeOptions.value = types
    .filter((e) => e.code === 'SF' || e.code === 'MOCK')
    .map((e) => ({
      label: e.name ?? e.code,
      value: e.code as TmsSupplierType,
    }));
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
  await Promise.all([
    loadMerchantOptions(),
    loadDeliveryTypeOptions(),
    loadSpuOptions(),
    loadSupplierTypeOptions(),
  ]);
}

/** 预结算：与下单同口径的应付金额（只读，失败时降级为本地估算） */
async function refreshSettle() {
  if (!form.memberId || !form.storeId || selectedCartIds.value.length === 0) {
    settleResult.value = null;
    return;
  }
  try {
    settleResult.value = await settleCartApi({
      memberId: form.memberId,
      storeId: form.storeId,
      cartItemIds: selectedCartIds.value,
      receiverAddressId: form.receiverAddressId,
    });
  } catch {
    settleResult.value = null;
  }
}

/** 加载购物车：会员 + 门店共同确定购物车归属 */
async function loadCart() {
  if (!form.memberId || !form.storeId) {
    cartItems.value = [];
    settleResult.value = null;
    return;
  }
  cartLoading.value = true;
  try {
    cartItems.value = await getCartItemListApi({
      memberId: form.memberId,
      storeId: form.storeId,
      needSku: true,
      limitSize: 200,
    });
  } catch {
    cartItems.value = [];
  } finally {
    cartLoading.value = false;
  }
  await refreshSettle();
}

watch([() => form.memberId, () => form.storeId], () => {
  loadCart();
});

/** 收货地址影响行履约方式推导与预结算口径 */
watch(
  () => form.receiverAddressId,
  () => {
    refreshSettle();
  },
);

/** 加入购物车（后端按会员 + 门店 + SKU + 履约方式去重累加数量，新增默认勾选） */
async function addToCart() {
  if (!form.memberId || !form.storeId) {
    message.warning('请先选择会员、商户与门店');
    return;
  }
  if (!pick.spuId) {
    message.warning('请先选择商品 SPU');
    return;
  }
  if (!pick.skuId) {
    message.warning('请选择该 SPU 下的 SKU');
    return;
  }
  if (!pick.quantity || pick.quantity <= 0) {
    message.warning('购买数量必须大于 0');
    return;
  }
  if (!pick.deliveryType) {
    message.warning('请为该商品选择有效的履约方式');
    return;
  }
  adding.value = true;
  try {
    await upsertCartItemApi({
      memberId: form.memberId,
      storeId: form.storeId,
      skuId: pick.skuId,
      quantity: pick.quantity,
      deliveryType: pick.deliveryType,
      supplierType:
        pick.deliveryType === 'EXPRESS'
          ? (pick.supplierType ?? supplierTypeOptions.value[0]?.value)
          : undefined,
      remark: pick.remark ? pick.remark.trim() : undefined,
    });
    message.success('已加入购物车');
    pick.skuId = undefined;
    pick.quantity = 1;
    pick.deliveryType = undefined;
    pick.supplierType = undefined;
    pick.remark = '';
    await loadCart();
  } finally {
    adding.value = false;
  }
}

/** 勾选 / 取消勾选：结算与下单只处理已勾选项 */
async function onSelectChange(row: CartItemDTO, selected: boolean) {
  if (!row.id || !form.memberId) return;
  try {
    await selectCartItemsApi({
      ids: [row.id],
      selected,
      memberId: form.memberId,
    });
    await loadCart();
  } catch {
    // 错误提示由请求层统一弹出
  }
}

/**
 * 改数量 / 改履约方式 / 改承运商：带 id 更新购物车该行。
 * /cart/upsert 的 skuId、quantity 是新增与更新共用的必填校验，行级改动也要带上该行原值，
 * 否则只传 id + 变更字段会被后端拒绝（商品SKU不能为空 / 购买数量必须大于 0）。
 */
async function updateCartRow(
  row: CartItemDTO,
  patch: {
    deliveryType?: OrderDeliveryType;
    quantity?: number;
    supplierType?: TmsSupplierType;
  },
) {
  if (!row.id || !row.skuId || !form.memberId || !form.storeId) return;
  try {
    await upsertCartItemApi({
      id: row.id,
      memberId: form.memberId,
      storeId: form.storeId,
      skuId: row.skuId,
      quantity: row.quantity,
      ...patch,
    });
    await loadCart();
  } catch {
    // 错误提示由请求层统一弹出；重新拉取以撤销 InputNumber 的本地乐观更新
    await loadCart();
  }
}

function onQuantityChange(row: CartItemDTO, value: null | number) {
  if (!value || value <= 0) {
    message.warning('购买数量必须大于 0');
    return;
  }
  updateCartRow(row, { quantity: value });
}

function onCartDeliveryTypeChange(row: CartItemDTO, value: OrderDeliveryType) {
  updateCartRow(row, { deliveryType: value });
}

function onCartSupplierTypeChange(row: CartItemDTO, value: TmsSupplierType) {
  updateCartRow(row, { supplierType: value });
}

async function removeCartRow(row: CartItemDTO) {
  if (!row.id || !form.memberId) return;
  try {
    await removeCartItemsApi({ ids: [row.id], memberId: form.memberId });
    await loadCart();
  } catch {
    // 错误提示由请求层统一弹出
  }
}

/** 清空当前会员 + 门店下的购物车：二次确认后调 /cart/clear，成功后刷新列表与预结算 */
function clearCart() {
  const { memberId, storeId } = form;
  if (!memberId || !storeId || cartItems.value.length === 0) return;
  Modal.confirm({
    cancelText: '取消',
    content: `将清空该会员在当前门店下的 ${cartItems.value.length} 件购物车商品，清空后不可恢复。`,
    okButtonProps: { danger: true },
    okText: '确认清空',
    title: '确认清空购物车',
    async onOk() {
      try {
        await clearCartApi({ memberId, storeId });
        message.success('购物车已清空');
        await loadCart();
      } catch {
        // 错误提示由请求层统一弹出
      }
    },
  });
}

function formatMoney(value?: number) {
  return Number(value ?? 0).toFixed(2);
}

/** 购物车列（勾选 + 商品 + 数量 + 行级履约方式 + 承运商 + 小计） */
const cartColumns: TableColumnsType = [
  { dataIndex: 'selected', key: 'selected', title: '结算', width: 70 },
  { dataIndex: 'skuId', key: 'skuId', title: '商品', width: 260 },
  { dataIndex: 'price', key: 'price', title: '单价', width: 100 },
  { dataIndex: 'quantity', key: 'quantity', title: '数量', width: 120 },
  {
    dataIndex: 'deliveryType',
    key: 'deliveryType',
    title: '履约方式',
    width: 160,
  },
  {
    dataIndex: 'supplierType',
    key: 'supplierType',
    title: '承运商',
    width: 160,
  },
  { dataIndex: 'amount', key: 'amount', title: '小计', width: 110 },
  { dataIndex: 'operation', key: 'operation', title: '操作', width: 80 },
];

const formRef = ref();

/** 重置表单（不清空后端购物车，避免误删；购物车请单独点「清空购物车」） */
function resetForm() {
  form.memberId = undefined;
  form.merchantId = undefined;
  form.storeId = undefined;
  form.receiverAddressId = undefined;
  form.buyerRemark = '';
  pick.spuId = undefined;
  pick.skuId = undefined;
  pick.quantity = 1;
  pick.deliveryType = undefined;
  pick.supplierType = undefined;
  pick.remark = '';
  cartItems.value = [];
  settleResult.value = null;
  memberAddresses.value = [];
  storeOptions.value = [];
  resetManualAddress();
  addressMode.value = 'member';
}

/**
 * 提交下单：以购物车已勾选项（cartItemIds）为唯一来源交给 /ecs/order/process action=CREATE，
 * 后端解析商品、生成订单并清空已结算项；成功后直接跳支付页，支付成功再回到本页继续开单。
 */
async function handleSubmit() {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  if (selectedCartIds.value.length === 0) {
    message.warning('请勾选要结算的购物车商品');
    return;
  }
  // 没有出现快递发货行时不校验、不保存、不提交收货地址
  if (
    hasExpressDelivery.value &&
    addressMode.value === 'manual' &&
    !isManualAddressEmpty() &&
    !validateManualAddress()
  ) {
    return;
  }

  saving.value = true;
  try {
    // 手动录入的地址先建档，再用返回的 member_address.id 下单
    const receiverAddressId = await resolveReceiverAddressId();
    if (hasExpressDelivery.value && !receiverAddressId) {
      message.warning('有商品快递发货，请选择或填写收货地址');
      return;
    }
    const params: OrderCreateParams = {
      action: 'CREATE',
      memberId: form.memberId as number,
      merchantId: form.merchantId as number,
      storeId: form.storeId as number,
      receiverAddressId,
      buyerRemark: form.buyerRemark ? form.buyerRemark.trim() : undefined,
      cartItemIds: selectedCartIds.value,
    };
    const result = await createOrderApi(params);
    message.success(`下单成功，订单号：${result.order?.orderNo ?? '-'}`);
    const query: Record<string, number | string> = {};
    if (result.order?.id) query.id = result.order.id;
    if (result.order?.orderNo) query.orderNo = result.order.orderNo;
    await router.push({ path: '/ecs/order/pay', query });
  } catch {
    // 错误提示由请求层统一弹出
  } finally {
    saving.value = false;
  }
}

loadOptions();
</script>

<template>
  <Page>
    <div class="flex flex-col gap-3">
      <Card title="收银台 · 下单">
        <Spin :spinning="saving">
          <Form
            ref="formRef"
            class="max-w-[640px]"
            :label-col="{ span: 4 }"
            :model="form"
            :rules="editRules"
            :wrapper-col="{ span: 20 }"
          >
            <Form.Item label="会员" name="memberId">
              <div class="max-w-[340px]">
                <MemberSelect v-model:value="form.memberId" />
              </div>
            </Form.Item>
            <Row :gutter="16">
              <Col :span="12">
                <Form.Item
                  :label-col="{ span: 8 }"
                  :wrapper-col="{ span: 16 }"
                  label="商户"
                  name="merchantId"
                >
                  <Select
                    v-model:value="form.merchantId"
                    :options="merchantOptions"
                    allow-clear
                    :filter-option="true"
                    placeholder="选择商户"
                    show-search
                  />
                </Form.Item>
              </Col>
              <Col :span="12">
                <Form.Item
                  :label-col="{ span: 8 }"
                  :wrapper-col="{ span: 16 }"
                  label="门店"
                  name="storeId"
                >
                  <Select
                    v-model:value="form.storeId"
                    :options="storeOptions"
                    :disabled="!form.merchantId"
                    allow-clear
                    :filter-option="true"
                    placeholder="选择门店（先选商户）"
                    show-search
                  />
                </Form.Item>
              </Col>
            </Row>
            <Form.Item
              v-if="hasExpressDelivery"
              :required="hasExpressDelivery"
              label="收货地址"
            >
              <div class="flex flex-col gap-2">
                <Radio.Group
                  v-model:value="addressMode"
                  :options="ADDRESS_MODE_OPTIONS"
                  option-type="button"
                  size="small"
                />
                <Select
                  v-if="addressMode === 'member'"
                  v-model:value="form.receiverAddressId"
                  :options="addressOptions"
                  :disabled="!form.memberId"
                  allow-clear
                  class="max-w-[460px]"
                  placeholder="选择该会员的收货地址"
                  show-search
                />
                <div v-else class="rounded-md border border-border p-3">
                  <div class="mb-3 flex items-center gap-2">
                    <span class="shrink-0 text-xs text-muted-foreground">
                      从会员地址带入
                    </span>
                    <Select
                      :value="bringInAddressId"
                      :options="addressOptions"
                      :disabled="!form.memberId"
                      allow-clear
                      class="min-w-0 flex-1"
                      placeholder="选填，选择地址后回填并可继续修改"
                      show-search
                      @change="
                        (val: unknown) =>
                          onBringInAddress(val as number | undefined)
                      "
                    />
                  </div>
                  <div class="grid grid-cols-2 gap-x-3 gap-y-2">
                    <div>
                      <div class="mb-1 text-xs text-muted-foreground">
                        收货人
                      </div>
                      <Input
                        v-model:value="manualAddress.receiverName"
                        placeholder="请输入收货人"
                      />
                    </div>
                    <div>
                      <div class="mb-1 text-xs text-muted-foreground">
                        收货电话
                      </div>
                      <Input
                        v-model:value="manualAddress.receiverPhone"
                        placeholder="请输入收货电话"
                      />
                    </div>
                    <div class="col-span-2">
                      <div class="mb-1 flex items-center justify-between">
                        <span class="text-xs text-muted-foreground">
                          省 / 市 / 区(县) / 镇(街道)
                        </span>
                        <Button
                          size="small"
                          type="link"
                          @click="toggleRegionMode"
                        >
                          {{
                            regionMode === 'picker'
                              ? '手动填写省市区'
                              : '级联选择省市区'
                          }}
                        </Button>
                      </div>
                      <RegionPicker
                        v-if="regionMode === 'picker'"
                        v-model="manualAddress.region"
                      />
                      <div v-else class="grid grid-cols-3 gap-2">
                        <Input
                          v-model:value="manualAddress.region.province"
                          placeholder="省"
                        />
                        <Input
                          v-model:value="manualAddress.region.city"
                          placeholder="市"
                        />
                        <Input
                          v-model:value="manualAddress.region.district"
                          placeholder="区/县"
                        />
                      </div>
                    </div>
                    <div class="col-span-2">
                      <div class="mb-1 text-xs text-muted-foreground">
                        详细地址
                      </div>
                      <Input
                        v-model:value="manualAddress.detail"
                        placeholder="请输入详细地址（街道、门牌号等）"
                      />
                    </div>
                  </div>
                  <div class="mt-2 text-xs text-text-tertiary">
                    出现快递发货行时，手动录入的收货信息会在下单时保存到该会员地址簿，方便下次直接带入；未改动带入的地址不会重复建档。
                  </div>
                </div>
                <div class="text-xs text-muted-foreground">
                  只有购物车中出现「快递发货」的商品时才显示并需要填写收货地址；全部为自提、到店核销或虚拟发货时不显示。选择或填写地址后新加入的商品默认快递发货；已有商品可在购物车中逐行调整履约方式。
                </div>
              </div>
            </Form.Item>
            <Form.Item label="买家留言">
              <Input
                v-model:value="form.buyerRemark"
                class="max-w-[340px]"
                placeholder="选填，买家下单备注"
              />
            </Form.Item>
          </Form>
        </Spin>
      </Card>

      <Card title="选择商品（按 SPU 过滤 SKU）">
        <div class="flex flex-wrap items-end gap-3">
          <div class="min-w-[220px] flex-1">
            <div class="mb-1 text-xs text-muted-foreground">商品 SPU</div>
            <Select
              v-model:value="pick.spuId"
              :options="spuOptions"
              :filter-option="false"
              allow-clear
              placeholder="搜索并选择商品 SPU"
              show-search
              style="width: 100%"
              @focus="loadSpuOptions()"
              @search="loadSpuOptions"
            />
          </div>
          <div class="min-w-[220px] flex-1">
            <div class="mb-1 text-xs text-muted-foreground">商品 SKU</div>
            <Select
              v-model:value="pick.skuId"
              :options="skuOptions"
              :disabled="!pick.spuId"
              allow-clear
              placeholder="按所选 SPU 选择 SKU"
              show-search
              style="width: 100%"
              @change="(val: unknown) => onSkuChange(val as number | undefined)"
            />
          </div>
          <div class="w-[110px]">
            <div class="mb-1 text-xs text-muted-foreground">数量</div>
            <InputNumber
              v-model:value="pick.quantity"
              :min="1"
              style="width: 100%"
            />
          </div>
          <div class="w-[150px]">
            <div class="mb-1 text-xs text-muted-foreground">履约方式</div>
            <Select
              v-model:value="pick.deliveryType"
              :disabled="!pick.skuId || pickSku?.type === 'VIRTUAL'"
              :options="deliveryOptions(availableDeliveryTypesOf(pickSku))"
              placeholder="选择履约方式"
              style="width: 100%"
            />
          </div>
          <div class="w-[160px]">
            <div class="mb-1 text-xs text-muted-foreground">承运商</div>
            <Select
              v-model:value="pick.supplierType"
              :disabled="pick.deliveryType !== 'EXPRESS'"
              :options="supplierTypeOptions"
              placeholder="选择承运商"
              style="width: 100%"
            />
          </div>
          <div class="min-w-[160px] flex-1">
            <div class="mb-1 text-xs text-muted-foreground">行备注</div>
            <Input v-model:value="pick.remark" placeholder="选填" />
          </div>
          <Button :loading="adding" type="primary" @click="addToCart">
            加入购物车
          </Button>
        </div>
        <div v-if="pickSku" class="mt-2 text-xs text-muted-foreground">
          已选：{{ pickSku.mdSkuName }}（{{ pickSku.mdSkuCode || '-' }}） · 售价 ¥{{
            formatMoney(pickSku.price)
          }}
        </div>
        <div
          v-if="!skuOptions.length && pick.spuId"
          class="mt-2 text-xs text-muted-foreground"
        >
          该 SPU 下暂无启用中的 SKU，请先在商品中心上架 SKU。
        </div>
      </Card>

      <Card title="购物车">
        <template #extra>
          <Button
            danger
            :disabled="!form.memberId || !form.storeId || !cartItems.length"
            size="small"
            type="link"
            @click="clearCart"
          >
            清空购物车
          </Button>
        </template>
        <Alert
          v-if="!form.memberId || !form.storeId"
          class="mb-3"
          message="请先选择会员、商户与门店，购物车按「会员 + 门店」隔离展示"
          show-icon
          type="info"
        />
        <Spin :spinning="cartLoading">
          <Table
            :columns="cartColumns"
            :data-source="cartItems"
            :pagination="false"
            :scroll="{ x: 1120 }"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'selected'">
                <Checkbox
                  :checked="isCartSelected(record as CartItemDTO)"
                  @change="
                    onSelectChange(
                      record as CartItemDTO,
                      !isCartSelected(record as CartItemDTO),
                    )
                  "
                />
              </template>
              <template v-if="column.key === 'skuId'">
                {{
                  (record as CartItemDTO).skuSummary?.name ??
                  `SKU #${(record as CartItemDTO).skuId}`
                }}
                <span class="text-xs text-muted-foreground">
                  {{ (record as CartItemDTO).skuSummary?.code ?? '' }}
                </span>
              </template>
              <template v-if="column.key === 'price'">
                ¥{{ formatMoney((record as CartItemDTO).skuSummary?.price) }}
              </template>
              <template v-if="column.key === 'quantity'">
                <InputNumber
                  v-model:value="(record as CartItemDTO).quantity"
                  :min="1"
                  size="small"
                  style="width: 100%"
                  @change="
                    (val: unknown) =>
                      onQuantityChange(
                        record as CartItemDTO,
                        val as number | null,
                      )
                  "
                />
              </template>
              <template v-if="column.key === 'deliveryType'">
                <Select
                  :value="(record as CartItemDTO).deliveryType"
                  :disabled="isVirtualCartRow(record as CartItemDTO)"
                  :options="
                    deliveryOptions(cartDeliveryTypes(record as CartItemDTO))
                  "
                  placeholder="选择履约方式"
                  size="small"
                  style="width: 100%"
                  @change="
                    (val: unknown) =>
                      onCartDeliveryTypeChange(
                        record as CartItemDTO,
                        val as OrderDeliveryType,
                      )
                  "
                />
              </template>
              <template v-if="column.key === 'supplierType'">
                <Select
                  :value="
                    (record as CartItemDTO).supplierType ??
                    supplierTypeOptions[0]?.value
                  "
                  :disabled="isVirtualCartRow(record as CartItemDTO)"
                  :options="supplierTypeOptions"
                  placeholder="按默认档案"
                  size="small"
                  style="width: 100%"
                  @change="
                    (val: unknown) =>
                      onCartSupplierTypeChange(
                        record as CartItemDTO,
                        val as TmsSupplierType,
                      )
                  "
                />
              </template>
              <template v-if="column.key === 'amount'">
                ¥{{
                  formatMoney(
                    Number((record as CartItemDTO).skuSummary?.price ?? 0) *
                      Number((record as CartItemDTO).quantity ?? 0),
                  )
                }}
              </template>
              <template v-if="column.key === 'operation'">
                <Button
                  danger
                  size="small"
                  type="link"
                  @click="removeCartRow(record as CartItemDTO)"
                >
                  删除
                </Button>
              </template>
            </template>
          </Table>
        </Spin>

        <div class="mt-3 text-right text-sm">
          已选 {{ selectedCartIds.length }} 项 · 预估应付：<span
            class="font-semibold text-primary"
          >
            ¥{{ formatMoney(estimateAmount) }}
          </span>
        </div>
        <Space class="mt-4 flex w-full justify-end">
          <Button
            :disabled="!form.memberId || !form.storeId || !cartItems.length"
            @click="clearCart"
          >
            清空购物车
          </Button>
          <Button :loading="saving" @click="resetForm">重置</Button>
          <Button :loading="saving" type="primary" @click="handleSubmit">
            提交下单并支付
          </Button>
        </Space>
      </Card>
    </div>
  </Page>
</template>
