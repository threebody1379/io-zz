<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import { hasAmapKey, loadAMap } from './amap';

interface Props {
  /** 地址 / POI 名称，作为地图标题与降级展示 */
  address?: string;
  /** 地图高度（px） */
  height?: number;
  latitude?: number;
  longitude?: number;
  zoom?: number;
}

const props = withDefaults(defineProps<Props>(), {
  address: '',
  height: 160,
  latitude: undefined,
  longitude: undefined,
  zoom: 15,
});

interface AMapMapInstance {
  add(overlay: unknown): void;
  destroy(): void;
  resize(): void;
  setCenter(center: [number, number]): void;
}

interface AMapMarkerInstance {
  setPosition(position: [number, number]): void;
}

interface AMapNamespace {
  Map: new (
    container: HTMLElement,
    options: Record<string, unknown>,
  ) => AMapMapInstance;
  Marker: new (options: Record<string, unknown>) => AMapMarkerInstance;
}

const mapRef = ref<HTMLDivElement>();
const failed = ref(false);
const hasPoint = computed(
  () => props.longitude != null && props.latitude != null,
);
const showMap = computed(() => hasAmapKey && hasPoint.value && !failed.value);
const amapUrl = computed(() => {
  if (!hasPoint.value) {
    return '';
  }
  const lng = Number(props.longitude);
  const lat = Number(props.latitude);
  return `https://uri.amap.com/marker?position=${lng},${lat}&name=${encodeURIComponent(props.address || '位置')}`;
});

let amap: AMapNamespace | undefined;
let map: AMapMapInstance | undefined;
let marker: AMapMarkerInstance | undefined;

function destroy() {
  map?.destroy();
  map = undefined;
  marker = undefined;
  amap = undefined;
}

async function init() {
  if (!showMap.value || !mapRef.value) {
    return;
  }
  try {
    amap = (await loadAMap()) as AMapNamespace;
    const center: [number, number] = [Number(props.longitude), Number(props.latitude)];
    map = new amap.Map(mapRef.value, {
      center,
      dragEnable: false,
      doubleClickZoom: false,
      keyboardEnable: false,
      resizeEnable: true,
      scrollWheel: false,
      viewMode: '2D',
      zoom: props.zoom,
      zoomEnable: false,
    });
    marker = new amap.Marker({
      position: center,
      title: props.address || '位置',
    });
    map.add(marker);
    await nextTick();
    map.resize();
  } catch {
    failed.value = true;
  }
}

onMounted(() => void init());

watch(
  () => [props.longitude, props.latitude, props.address],
  async () => {
    destroy();
    failed.value = false;
    await nextTick();
    await init();
  },
);

onBeforeUnmount(destroy);
</script>

<template>
  <div class="relative overflow-hidden rounded-lg border border-border bg-muted/30">
    <div
      v-show="showMap"
      ref="mapRef"
      class="w-full"
      :style="{ height: `${height}px` }"
    ></div>
    <div
      v-if="!showMap"
      class="flex flex-col justify-center gap-1 px-3 py-2"
      :style="{ minHeight: `${Math.min(height, 120)}px` }"
    >
      <div class="truncate text-sm font-medium">{{ address || '位置' }}</div>
      <div class="text-xs text-text-tertiary">
        {{ longitude == null ? '—' : longitude }}, {{ latitude == null ? '—' : latitude }}
      </div>
      <a
        v-if="amapUrl"
        :href="amapUrl"
        target="_blank"
        rel="noreferrer"
        class="text-xs text-primary"
      >
        在高德地图查看 →
      </a>
    </div>
    <div
      v-if="showMap && address"
      class="pointer-events-none absolute inset-x-0 bottom-0 truncate bg-gradient-to-t from-black/60 to-transparent px-2 py-1 text-xs text-white"
    >
      {{ address }}
    </div>
  </div>
</template>
