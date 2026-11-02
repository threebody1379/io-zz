<script lang="ts">
/**
 * 地图选点值
 * @description 经纬度 + POI 信息；poiId/poiName/address 便于回显与核对，
 * 业务表按需落库（如商户存经纬度 + 位置名称）
 */
export interface MapPoint {
  /** 经度（6 位小数） */
  longitude?: number;
  /** 纬度（6 位小数） */
  latitude?: number;
  /** 高德 POI ID（地图任意点选时为 undefined） */
  poiId?: string;
  /** POI 名称（地图任意点选时为空，可回退展示 address） */
  poiName?: string;
  /** POI 地址 / 逆地理地址 */
  address?: string;
  /** 行政区划编码（adcode） */
  adcode?: string;
  /** 城市名称 */
  cityName?: string;
}

/**
 * 地区上下文
 * @description 打开弹窗时用于定位地图与限定搜索范围；
 * 通常来自表单里已选的省/市/区（如 RegionPicker）
 */
export interface MapRegion {
  /** 省名称 */
  province?: string;
  /** 市名称（搜索范围优先取它） */
  city?: string;
  /** 区/县名称（有值时地图定位到区县级别） */
  district?: string;
}
</script>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Input,
  InputNumber,
  message,
  Modal,
  Spin,
  Tag,
} from 'ant-design-vue';

/**
 * 通用地图选点组件
 * @description 基于高德 JS API 2.0（运行时动态加载，不引 npm 包）：
 * - 表单内只展示已选位置摘要，点击「选择位置」打开弹窗；
 * - 弹窗内搜索框悬浮在地图左上角，输入即出下拉建议（覆盖在地图上，高德地图式），
 *   选中结果定位、地图点击/拖拽标记选点、逆地理回显地址；
 * - 点「确定」后回填 `{ longitude, latitude, poiId, poiName, address, adcode, cityName }`；
 * - 未配置 `VITE_GLOB_AMAP_KEY` 时降级为手动输入经纬度，不阻塞表单保存。
 */
interface Props {
  /** 是否禁用 */
  disabled?: boolean;
  /** 弹窗内地图高度（px） */
  height?: number;
  /** 选点值（v-model） */
  modelValue?: MapPoint;
  /** 地区上下文：打开弹窗时定位地图并限定搜索范围 */
  region?: MapRegion;
  /** 搜索/逆地理限定城市（region 未提供时生效，默认全国） */
  city?: string;
  /** 初始缩放级别 */
  zoom?: number;
}

const props = withDefaults(defineProps<Props>(), {
  city: '全国',
  disabled: false,
  height: 560,
  modelValue: () => ({}),
  region: () => ({}),
  zoom: 14,
});

const emit = defineEmits<{
  /** 选点确认（经纬度 + POI 信息） */
  change: [value: MapPoint];
  /** 选点确认（经纬度 + POI 信息） */
  'update:modelValue': [value: MapPoint];
}>();

/** 弹窗宽度：宽屏尽量铺开，窄屏保留安全边距 */
const MODAL_WIDTH = 'min(1200px, calc(100vw - 64px))';
/** 搜索框面板宽度（随弹窗收窄） */
const SEARCH_PANEL_WIDTH = 'min(380px, calc(100% - 24px))';

/** 搜索限定城市：优先取地区上下文里的市 */
const effectiveCity = computed(() =>
  (props.region?.city || props.city || '全国').trim(),
);

/** 高德 Key 与安全密钥（未配置 Key 时降级为手动输入） */
const AMAP_KEY = (import.meta.env.VITE_GLOB_AMAP_KEY ?? '').trim();
const AMAP_SECURITY_CODE = (
  import.meta.env.VITE_GLOB_AMAP_SECURITY_CODE ?? ''
).trim();
const hasKey = !!AMAP_KEY;

const DEFAULT_CENTER: [number, number] = [104.19, 35.86];

interface AMapLngLat {
  getLat(): number;
  getLng(): number;
}

interface AMapMapClickEvent {
  lnglat: AMapLngLat;
}

interface AMapMapInstance {
  add(overlay: unknown): void;
  destroy(): void;
  on(event: string, handler: (event: AMapMapClickEvent) => void): void;
  resize(): void;
  setCenter(center: [number, number]): void;
  setZoom(zoom: number): void;
}

interface AMapMarkerInstance {
  getPosition(): AMapLngLat;
  on(event: string, handler: () => void): void;
  setPosition(position: [number, number]): void;
}

interface AMapPoi {
  adcode?: string;
  address?: string;
  cityname?: string;
  id?: string;
  location?: AMapLngLat;
  name?: string;
  pname?: string;
}

interface AMapPlaceSearchResult {
  poiList?: { pois?: AMapPoi[] };
}

interface AMapPlaceSearchInstance {
  search(
    keyword: string,
    callback: (status: string, result: AMapPlaceSearchResult) => void,
  ): void;
}

interface AMapGeocoderResult {
  regeocode?: {
    addressComponent?: { adcode?: string; cityname?: string };
    formattedAddress?: string;
  };
}

interface AMapGeocoderInstance {
  getAddress(
    position: [number, number],
    callback: (status: string, result: AMapGeocoderResult) => void,
  ): void;
}

interface AMapDistrictSearchResult {
  districtList?: Array<{ center?: AMapLngLat }>;
}

interface AMapDistrictSearchInstance {
  search(
    keyword: string,
    callback: (status: string, result: AMapDistrictSearchResult) => void,
  ): void;
}

interface AMapNamespace {
  DistrictSearch: new (
    options: Record<string, unknown>,
  ) => AMapDistrictSearchInstance;
  Geocoder: new (options: Record<string, unknown>) => AMapGeocoderInstance;
  Map: new (
    container: HTMLElement,
    options: Record<string, unknown>,
  ) => AMapMapInstance;
  Marker: new (options: Record<string, unknown>) => AMapMarkerInstance;
  PlaceSearch: new (
    options: Record<string, unknown>,
  ) => AMapPlaceSearchInstance;
}

const visible = ref(false);
const loading = ref(false);
const loadError = ref('');
const searching = ref(false);
const keyword = ref('');
const pois = ref<AMapPoi[]>([]);
const selectedPoiId = ref('');
/** 弹窗内的草稿值：点击确定后才回填表单 */
const draft = ref<MapPoint>({});
const mapRef = ref<HTMLDivElement>();
/** 搜索框容器（用于判断焦点是否仍在下拉面板内） */
const searchBoxRef = ref<HTMLDivElement>();
/** 搜索建议下拉是否展开（覆盖在地图上） */
const panelOpen = ref(false);

/** 输入防抖（ms）：像地图应用一样边输边出建议 */
const SEARCH_DEBOUNCE = 300;
let searchTimer: ReturnType<typeof setTimeout> | undefined;
let blurTimer: ReturnType<typeof setTimeout> | undefined;

let amap: AMapNamespace | undefined;
let map: AMapMapInstance | undefined;
let marker: AMapMarkerInstance | undefined;
let geocoder: AMapGeocoderInstance | undefined;
let placeSearch: AMapPlaceSearchInstance | undefined;

/** 已选位置摘要（表单内展示） */
const hasPoint = computed(
  () =>
    props.modelValue?.longitude != null && props.modelValue?.latitude != null,
);
const pointTitle = computed(
  () =>
    props.modelValue?.poiName ||
    props.modelValue?.address ||
    (hasPoint.value ? '已选位置' : ''),
);
const pointCoordinate = computed(() =>
  hasPoint.value
    ? `${props.modelValue?.longitude}, ${props.modelValue?.latitude}`
    : '',
);

/** 弹窗内地图高度：以 props.height 为目标，同时受视口高度约束 */
const mapHeight = computed(
  () => `clamp(320px, ${props.height}px, calc(100vh - 240px))`,
);

/** 模块级脚本加载缓存：多实例共享同一次加载 */
let amapLoader: null | Promise<AMapNamespace> = null;

function loadAMap(): Promise<AMapNamespace> {
  if (amapLoader) {
    return amapLoader;
  }
  amapLoader = new Promise<AMapNamespace>((resolve, reject) => {
    const existed = (window as unknown as { AMap?: AMapNamespace }).AMap;
    if (existed) {
      resolve(existed);
      return;
    }
    // 安全密钥必须在 maps 脚本加载前挂到 window 上，否则 JS API 无法通过校验
    if (AMAP_SECURITY_CODE) {
      (
        window as unknown as {
          _AMapSecurityConfig?: { securityJsCode: string };
        }
      )._AMapSecurityConfig = { securityJsCode: AMAP_SECURITY_CODE };
    }
    const script = document.createElement('script');
    script.async = true;
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${AMAP_KEY}&plugin=AMap.Geocoder,AMap.PlaceSearch,AMap.DistrictSearch`;
    script.addEventListener('load', () => {
      const amapNs = (window as unknown as { AMap?: AMapNamespace }).AMap;
      if (amapNs) {
        resolve(amapNs);
      } else {
        reject(new Error('高德地图初始化失败'));
      }
    });
    script.addEventListener('error', () => {
      reject(new Error('高德地图脚本加载失败，请检查网络或 Key 配置'));
    });
    document.head.append(script);
  }).catch((error: unknown) => {
    // 失败后允许下次重试
    amapLoader = null;
    throw error;
  });
  return amapLoader;
}

/** 逆地理：取地址与 adcode 更新草稿（失败静默） */
function resolveAddress(nextLongitude: number, nextLatitude: number) {
  if (!geocoder) {
    return;
  }
  geocoder.getAddress([nextLongitude, nextLatitude], (status, result) => {
    if (status !== 'complete') {
      return;
    }
    const regeocode = result?.regeocode;
    draft.value = {
      ...draft.value,
      address: regeocode?.formattedAddress,
      adcode: regeocode?.addressComponent?.adcode,
      cityName: regeocode?.addressComponent?.cityname,
    };
  });
}

/** 同步标记位置与地图中心（无标记时创建） */
function moveMarker(nextLongitude: number, nextLatitude: number) {
  if (!map || !amap) {
    return;
  }
  const position: [number, number] = [nextLongitude, nextLatitude];
  if (marker) {
    marker.setPosition(position);
  } else {
    marker = new amap.Marker({
      anchor: 'bottom-center',
      cursor: 'move',
      draggable: !props.disabled,
      position,
    });
    marker.on('dragend', () => {
      const next = marker?.getPosition();
      if (!next) {
        return;
      }
      const dragLongitude = Number(next.getLng().toFixed(6));
      const dragLatitude = Number(next.getLat().toFixed(6));
      // 拖动后不再是具体 POI
      draft.value = { latitude: dragLatitude, longitude: dragLongitude };
      selectedPoiId.value = '';
      resolveAddress(dragLongitude, dragLatitude);
    });
    map.add(marker);
  }
  map.setCenter(position);
}

/** 地图点选：清空 POI 信息，仅保留坐标 + 逆地理地址 */
function handleMapClick(nextLongitude: number, nextLatitude: number) {
  draft.value = { latitude: nextLatitude, longitude: nextLongitude };
  selectedPoiId.value = '';
  panelOpen.value = false;
  moveMarker(nextLongitude, nextLatitude);
  resolveAddress(nextLongitude, nextLatitude);
}

/**
 * 按地区上下文定位地图
 * @description 只移动视野与缩放（区县 13 级 / 市 11 级），不落标记、不改动已选值；
 * 用于「先选省市区、再选位置」时把地图带到对应区域
 */
function locateRegion() {
  if (!map || !amap) {
    return;
  }
  const district = (props.region?.district ?? '').trim();
  const city = (props.region?.city ?? '').trim();
  const province = (props.region?.province ?? '').trim();
  // 关键字取最精确的一级，DistrictSearch 的 level 必须与关键字级别匹配
  const keyword = district || city || province;
  if (!keyword) {
    return;
  }
  const level = district ? 'district' : city ? 'city' : 'province';
  const searcher = new amap.DistrictSearch({
    extensions: 'base',
    level,
    subdistrict: 0,
  });
  searcher.search(keyword, (status, result) => {
    const center = result?.districtList?.[0]?.center;
    if (status !== 'complete' || !center) {
      return;
    }
    map?.setCenter([center.getLng(), center.getLat()]);
    map?.setZoom(district ? 13 : city ? 11 : 9);
  });
}

/** 搜索序号：丢弃过期响应，避免边输边搜时旧结果覆盖新结果 */
let searchSeq = 0;

/** 关键字搜索 POI（结果以浮层形式覆盖在地图上） */
function handleSearch() {
  const text = keyword.value.trim();
  if (!text) {
    pois.value = [];
    panelOpen.value = false;
    return;
  }
  if (!amap || !map) {
    return;
  }
  // 按当前地区上下文限定搜索范围（地区可能在弹窗打开后变化）
  placeSearch = new amap.PlaceSearch({
    city: effectiveCity.value || '全国',
    pageSize: 10,
  });
  const seq = ++searchSeq;
  searching.value = true;
  panelOpen.value = true;
  placeSearch.search(text, (status, result) => {
    if (seq !== searchSeq) {
      return;
    }
    searching.value = false;
    if (status === 'complete') {
      pois.value = result?.poiList?.pois ?? [];
      return;
    }
    if (status === 'no_data') {
      pois.value = [];
      return;
    }
    message.warning('搜索失败，请稍后重试');
  });
}

/** 输入防抖：边输边出建议，清空时收起浮层 */
function scheduleSearch() {
  if (searchTimer) {
    clearTimeout(searchTimer);
  }
  if (!keyword.value.trim()) {
    pois.value = [];
    panelOpen.value = false;
    return;
  }
  searchTimer = setTimeout(() => handleSearch(), SEARCH_DEBOUNCE);
}

/** 搜索框获得焦点：有结果时重新展开浮层 */
function handleSearchFocus() {
  if (keyword.value.trim()) {
    panelOpen.value = true;
  }
}

/** 搜索框失焦：焦点不在浮层内时收起（延迟避开选项点击） */
function handleSearchBlur() {
  if (blurTimer) {
    clearTimeout(blurTimer);
  }
  blurTimer = setTimeout(() => {
    if (!searchBoxRef.value?.contains(document.activeElement)) {
      panelOpen.value = false;
    }
  }, 120);
}

/** 选中搜索结果：定位并记录 POI */
function handlePickPoi(poi: AMapPoi) {
  if (!poi.location) {
    return;
  }
  const nextLongitude = Number(poi.location.getLng().toFixed(6));
  const nextLatitude = Number(poi.location.getLat().toFixed(6));
  selectedPoiId.value = poi.id ?? '';
  draft.value = {
    adcode: poi.adcode,
    address: poi.address,
    cityName: poi.cityname,
    latitude: nextLatitude,
    longitude: nextLongitude,
    poiId: poi.id,
    poiName: poi.name,
  };
  panelOpen.value = false;
  moveMarker(nextLongitude, nextLatitude);
  map?.setZoom(Math.max(props.zoom, 16));
}

async function initMap() {
  if (!hasKey || !mapRef.value || map) {
    return;
  }
  loading.value = true;
  try {
    amap = await loadAMap();
    map = new amap.Map(mapRef.value, {
      center:
        draft.value.longitude != null && draft.value.latitude != null
          ? [draft.value.longitude, draft.value.latitude]
          : DEFAULT_CENTER,
      resizeEnable: true,
      viewMode: '2D',
      zoom: props.zoom,
    });
    geocoder = new amap.Geocoder({ city: effectiveCity.value });
    placeSearch = new amap.PlaceSearch({
      city: effectiveCity.value,
      pageSize: 10,
    });
    map.on('click', (event) => {
      if (props.disabled) {
        return;
      }
      handleMapClick(
        Number(event.lnglat.getLng().toFixed(6)),
        Number(event.lnglat.getLat().toFixed(6)),
      );
    });
    // Modal 首次渲染容器尺寸可能不准确，等布局稳定后重算
    await nextTick();
    map.resize();
  } catch (error) {
    loadError.value = error instanceof Error ? error.message : '地图加载失败';
    message.warning(loadError.value);
  } finally {
    loading.value = false;
  }
}

function openPicker() {
  draft.value = { ...props.modelValue };
  keyword.value = '';
  pois.value = [];
  selectedPoiId.value = '';
  loadError.value = '';
  panelOpen.value = false;
  visible.value = true;
}

function handleConfirm() {
  if (draft.value.longitude == null || draft.value.latitude == null) {
    message.warning('请搜索选择地点，或在地图上点选位置');
    return;
  }
  const value: MapPoint = { ...draft.value };
  emit('update:modelValue', value);
  emit('change', value);
  visible.value = false;
}

function handleClear() {
  emit('update:modelValue', {});
  emit('change', {});
}

/** 手动输入经纬度（未配置 Key 时的降级路径，也支持精确修正） */
function handleCoordinateChange(
  nextLongitude?: null | number,
  nextLatitude?: null | number,
) {
  emit('update:modelValue', {
    latitude: nextLatitude == null ? undefined : Number(nextLatitude),
    longitude: nextLongitude == null ? undefined : Number(nextLongitude),
  });
}

/** 关键字变化即防抖搜索（无需点按钮，符合地图类应用的交互习惯） */
watch(keyword, () => scheduleSearch());

/** 弹窗打开后再初始化地图：隐藏容器无法计算尺寸 */
watch(visible, async (isOpen) => {
  if (!isOpen || !hasKey) {
    return;
  }
  await nextTick();
  await initMap();
  map?.resize();
  if (draft.value.longitude != null && draft.value.latitude != null) {
    moveMarker(draft.value.longitude, draft.value.latitude);
  } else {
    // 未选过位置：先按表单里已选的省市区定位，避免每次都从全国视图开始
    locateRegion();
  }
  // Modal 开启动画结束后尺寸才稳定，再校正一次避免地图错位
  window.setTimeout(() => map?.resize(), 200);
});

onBeforeUnmount(() => {
  if (searchTimer) {
    clearTimeout(searchTimer);
  }
  if (blurTimer) {
    clearTimeout(blurTimer);
  }
  map?.destroy();
  map = undefined;
  marker = undefined;
  geocoder = undefined;
  placeSearch = undefined;
});
</script>

<template>
  <div>
    <!-- 表单内：已选位置摘要 + 选择入口 -->
    <div v-if="hasKey" class="flex items-start gap-3">
      <div
        class="min-h-9 min-w-0 flex-1 rounded border border-border px-3 py-2"
      >
        <template v-if="hasPoint">
          <div class="truncate text-sm">{{ pointTitle }}</div>
          <div class="mt-0.5 text-xs text-muted-foreground">
            {{ pointCoordinate }}
          </div>
        </template>
        <span v-else class="text-sm text-muted-foreground">未选择位置</span>
      </div>
      <Button :disabled="disabled" @click="openPicker">选择位置</Button>
      <Button
        v-if="hasPoint"
        danger
        :disabled="disabled"
        type="link"
        @click="handleClear"
      >
        清空
      </Button>
    </div>

    <!-- 未配置 Key：降级为手动输入 -->
    <div v-else class="space-y-2">
      <Alert
        show-icon
        type="info"
        message="未配置高德地图 Key（VITE_GLOB_AMAP_KEY），当前仅支持手动输入经纬度"
      />
      <div class="flex flex-wrap items-center gap-2">
        <span class="text-xs text-muted-foreground">经度</span>
        <InputNumber
          :disabled="disabled"
          :max="180"
          :min="-180"
          :precision="6"
          :value="modelValue?.longitude"
          class="w-36"
          placeholder="如 113.943216"
          @change="
            (value: any) => handleCoordinateChange(value, modelValue?.latitude)
          "
        />
        <span class="text-xs text-muted-foreground">纬度</span>
        <InputNumber
          :disabled="disabled"
          :max="90"
          :min="-90"
          :precision="6"
          :value="modelValue?.latitude"
          class="w-36"
          placeholder="如 22.546676"
          @change="
            (value: any) => handleCoordinateChange(modelValue?.longitude, value)
          "
        />
      </div>
    </div>

    <!-- 位置选择弹窗 -->
    <Modal
      v-model:open="visible"
      :mask-closable="false"
      :width="MODAL_WIDTH"
      title="选择位置"
    >
      <Spin :spinning="loading">
        <Alert
          v-if="loadError"
          class="mb-2"
          show-icon
          type="warning"
          :message="loadError"
        />
        <div class="relative overflow-hidden rounded-lg border border-border">
          <div ref="mapRef" :style="{ height: mapHeight }"></div>

          <!-- 搜索浮层：悬浮在地图左上角，建议列表覆盖在地图上 -->
          <div
            ref="searchBoxRef"
            class="absolute top-3 left-3 z-[1000]"
            :style="{ width: SEARCH_PANEL_WIDTH }"
          >
            <div class="overflow-hidden rounded-lg bg-background shadow-md">
              <Input.Search
                v-model:value="keyword"
                allow-clear
                enter-button="搜索"
                :loading="searching"
                :placeholder="`在 ${effectiveCity} 搜索地点 / 地址`"
                @blur="handleSearchBlur"
                @focus="handleSearchFocus"
                @search="handleSearch"
              />
            </div>
            <div
              v-if="panelOpen"
              class="mt-2 max-h-80 overflow-y-auto rounded-lg border border-border bg-background shadow-lg"
            >
              <div
                v-if="searching"
                class="px-3 py-6 text-center text-xs text-muted-foreground"
              >
                搜索中…
              </div>
              <template v-else-if="pois.length">
                <div
                  v-for="poi in pois"
                  :key="poi.id"
                  class="cursor-pointer border-b border-border px-3 py-2 last:border-b-0 hover:bg-muted/60"
                  :class="{ 'bg-primary/10': selectedPoiId === poi.id }"
                  @mousedown.prevent
                  @click="handlePickPoi(poi)"
                >
                  <div class="truncate text-sm">{{ poi.name || '-' }}</div>
                  <div class="mt-0.5 truncate text-xs text-muted-foreground">
                    {{ poi.address || poi.pname || '' }}
                  </div>
                </div>
              </template>
              <div
                v-else
                class="px-3 py-6 text-center text-xs text-muted-foreground"
              >
                未找到相关地点，可直接在地图上点选
              </div>
            </div>
          </div>

          <div
            v-if="loading"
            class="absolute inset-0 flex items-center justify-center bg-background/60 text-sm text-muted-foreground"
          >
            地图加载中…
          </div>
        </div>

        <div
          class="mt-2 flex flex-wrap items-center gap-2 text-xs text-muted-foreground"
        >
          <Tag v-if="draft.poiId" color="blue">POI</Tag>
          <span class="truncate">
            {{
              draft.address ||
              draft.poiName ||
              '在地图上点击选点，或在左上角搜索地点'
            }}
          </span>
          <span v-if="draft.longitude != null && draft.latitude != null">
            （{{ draft.longitude }}, {{ draft.latitude }}）
          </span>
        </div>
      </Spin>

      <template #footer>
        <div class="flex justify-end gap-2">
          <Button @click="visible = false">取消</Button>
          <Button type="primary" @click="handleConfirm">确定</Button>
        </div>
      </template>
    </Modal>
  </div>
</template>
