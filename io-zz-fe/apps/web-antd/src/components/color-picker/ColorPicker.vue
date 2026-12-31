<script setup lang="ts">
/**
 * 公共取色器组件（调色盘模式，零外部依赖）
 * @description 项目使用 ant-design-vue 4.2.6，该版本尚未提供 ColorPicker 组件，
 * 故手写 HSV 调色盘：饱和度/明度面板 + 色相条 + 预设色板分组 + hex 输入 + 清空。
 * - 触发器为「色块 + 十六进制文本」，空值时显示棋盘格底纹与「无」；
 * - 点击展开调色盘，拖拽选取；`modelValue` 始终为 hex 字符串，空串表示「无颜色」。
 */
import { computed, ref, watch } from 'vue';

import { Button, Input, Popover } from 'ant-design-vue';

interface Props {
  /** 颜色值（v-model），空字符串表示「无颜色」 */
  modelValue?: string;
  /** 是否禁用 */
  disabled?: boolean;
  /** 是否允许清空（置为无颜色） */
  allowClear?: boolean;
  /** 触发器上是否显示十六进制文本 */
  showText?: boolean;
  /** 预设色板分组（面板分区） */
  presets?: Record<string, string[]>;
  /** 触发器尺寸 */
  size?: 'small' | 'default';
}

const props = withDefaults(defineProps<Props>(), {
  allowClear: true,
  disabled: false,
  modelValue: '',
  presets: () => ({
    常用: [
      '#cf1322', '#fa8c16', '#fadb14', '#52c41a', '#13c2c2',
      '#1677ff', '#722ed1', '#eb2f96',
    ],
    黑白灰: [
      '#000000', '#434343', '#8c8c8c', '#bfbfbf', '#d9d9d9', '#f0f0f0', '#ffffff',
    ],
  }),
  showText: true,
  size: 'default',
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
  change: [value: string];
}>();

const open = ref(false);
const hue = ref(207);
let sat = 1;
let val = 1;

/** 当前生效颜色（空字符串表示无） */
const current = computed(() => props.modelValue || '');

const CHECKERBOARD =
  'linear-gradient(45deg,#ccc 25%,transparent 25%,transparent 75%,#ccc 75%),linear-gradient(45deg,#ccc 25%,#fff 25%,#fff 75%,#ccc 75%)';

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}

function hexToRgb(hex: string): { r: number; g: number; b: number } | null {
  let h = (hex || '').trim();
  if (h.startsWith('#')) {
    h = h.slice(1);
  }
  if (h.length === 3) {
    h = h
      .split('')
      .map((c) => c + c)
      .join('');
  }
  if (!/^[0-9a-fA-F]{6}$/.test(h)) {
    return null;
  }
  return {
    b: parseInt(h.slice(4, 6), 16),
    g: parseInt(h.slice(2, 4), 16),
    r: parseInt(h.slice(0, 2), 16),
  };
}

function rgbToHex(r: number, g: number, b: number) {
  const to = (value: number) =>
    clamp(Math.round(value), 0, 255).toString(16).padStart(2, '0');
  return `#${to(r)}${to(g)}${to(b)}`;
}

function rgbToHsv(r: number, g: number, b: number) {
  const rn = r / 255;
  const gn = g / 255;
  const bn = b / 255;
  const max = Math.max(rn, gn, bn);
  const min = Math.min(rn, gn, bn);
  const delta = max - min;
  let h = 0;
  if (delta !== 0) {
    if (max === rn) {
      h = 60 * (((gn - bn) / delta) % 6);
    } else if (max === gn) {
      h = 60 * ((bn - rn) / delta + 2);
    } else {
      h = 60 * ((rn - gn) / delta + 4);
    }
  }
  if (h < 0) {
    h += 360;
  }
  const s = max === 0 ? 0 : delta / max;
  return { h, s, v: max };
}

function hsvToRgb(h: number, s: number, v: number) {
  const c = v * s;
  const x = c * (1 - Math.abs(((h / 60) % 2) - 1));
  const m = v - c;
  let rp = 0;
  let gp = 0;
  let bp = 0;
  if (h < 60) {
    [rp, gp, bp] = [c, x, 0];
  } else if (h < 120) {
    [rp, gp, bp] = [x, c, 0];
  } else if (h < 180) {
    [rp, gp, bp] = [0, c, x];
  } else if (h < 240) {
    [rp, gp, bp] = [0, x, c];
  } else if (h < 300) {
    [rp, gp, bp] = [x, 0, c];
  } else {
    [rp, gp, bp] = [c, 0, x];
  }
  return { b: (bp + m) * 255, g: (gp + m) * 255, r: (rp + m) * 255 };
}

function syncFromValue(hex: string) {
  const rgb = hexToRgb(hex);
  if (rgb) {
    const hsv = rgbToHsv(rgb.r, rgb.g, rgb.b);
    hue.value = hsv.h;
    sat = hsv.s;
    val = hsv.v;
  }
}

watch(
  () => props.modelValue,
  (value) => syncFromValue(value || ''),
);

function currentColor() {
  const rgb = hsvToRgb(hue.value, sat, val);
  return rgbToHex(rgb.r, rgb.g, rgb.b);
}

const satValue = computed(() => sat);
const brightness = computed(() => val);

const svPointer = computed(() => ({
  left: `${clamp(sat, 0, 1) * 100}%`,
  top: `${(1 - clamp(val, 0, 1)) * 100}%`,
}));
const huePointer = computed(() => ({ left: `${(hue.value / 360) * 100}%` }));

const svPanelRef = ref<HTMLElement>();
const hueTrackRef = ref<HTMLElement>();

function emitColor() {
  const hex = currentColor().toLowerCase();
  emit('update:modelValue', hex);
  emit('change', hex);
}

function updateSv(clientX: number, clientY: number) {
  const rect = svPanelRef.value?.getBoundingClientRect();
  if (!rect) {
    return;
  }
  sat = clamp((clientX - rect.left) / rect.width, 0, 1);
  val = clamp(1 - (clientY - rect.top) / rect.height, 0, 1);
  emitColor();
}

function updateHue(clientY: number) {
  const rect = hueTrackRef.value?.getBoundingClientRect();
  if (!rect) {
    return;
  }
  hue.value = clamp((clientY - rect.top) / rect.height, 0, 1) * 360;
  emitColor();
}

function bindDrag(kind: 'hue' | 'sv') {
  const move = (event: MouseEvent) => {
    if (kind === 'sv') {
      updateSv(event.clientX, event.clientY);
    } else {
      updateHue(event.clientY);
    }
  };
  const up = () => {
    document.removeEventListener('mousemove', move);
    document.removeEventListener('mouseup', up);
  };
  document.addEventListener('mousemove', move);
  document.addEventListener('mouseup', up);
}

function onDownSv(event: MouseEvent) {
  updateSv(event.clientX, event.clientY);
  bindDrag('sv');
}

function onDownHue(event: MouseEvent) {
  updateHue(event.clientY);
  bindDrag('hue');
}

function onHexInput(value: string) {
  const rgb = hexToRgb(value);
  if (rgb) {
    syncFromValue(value);
    emitColor();
  }
}

function pickPreset(color: string) {
  syncFromValue(color);
  emitColor();
}

function clear() {
  emit('update:modelValue', '');
  emit('change', '');
  open.value = false;
}

/** 确定按钮：颜色已实时提交，这里仅收尾关闭调色盘 */
function confirm() {
  open.value = false;
}

function openPop() {
  if (props.disabled) {
    return;
  }
  syncFromValue(props.modelValue || '');
  open.value = true;
}
</script>

<template>
  <Popover v-model:open="open" trigger="click" :disabled="disabled">
    <template #content>
      <div class="w-60 select-none">
        <!-- 饱和度 / 明度面板 -->
        <div
          ref="svPanelRef"
          class="relative h-40 w-full cursor-crosshair overflow-hidden rounded"
          @mousedown.prevent="onDownSv"
        >
          <div
            class="absolute inset-0"
            :style="{ backgroundColor: `hsl(${hue}deg, 100%, 50%)` }"
          ></div>
          <div
            class="absolute inset-0"
            style="
              background: linear-gradient(
                  to right,
                  #fff,
                  rgba(255, 255, 255, 0)
                ),
                linear-gradient(to top, #000, rgba(0, 0, 0, 0));
            "
          ></div>
          <div
            class="absolute h-3 w-3 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-white shadow"
            :style="svPointer"
          ></div>
        </div>

        <!-- 色相条 -->
        <div
          ref="hueTrackRef"
          class="relative mt-2 h-3 w-full cursor-pointer rounded"
          style="
            background: linear-gradient(
              to right,
              #f00,
              #ff0,
              #0f0,
              #0ff,
              #00f,
              #f0f,
              #f00
            );
          "
          @mousedown.prevent="onDownHue"
        >
          <div
            class="absolute top-1/2 h-4 w-2 -translate-x-1/2 -translate-y-1/2 rounded border border-white shadow"
            :style="huePointer"
          ></div>
        </div>

        <!-- 预览 + hex 输入 -->
        <div class="mt-2 flex items-center gap-2">
          <span
            class="h-6 w-6 shrink-0 rounded border border-border"
            :style="current ? { backgroundColor: current } : { backgroundImage: CHECKERBOARD, backgroundSize: '8px 8px', backgroundPosition: '0 0,4px 4px' }"
          ></span>
          <Input
            :value="current"
            placeholder="#rrggbb"
            size="small"
            @update:value="onHexInput"
          />
        </div>

        <!-- 预设色板分组 -->
        <template v-for="(colors, group) in presets" :key="group">
          <div class="mb-1 mt-2 text-xs text-muted-foreground">{{ group }}</div>
          <div class="grid grid-cols-7 gap-1">
            <button
              v-for="color in colors"
              :key="color"
              type="button"
              class="h-5 w-5 rounded border border-border"
              :style="{ backgroundColor: color }"
              :title="color"
              @click="pickPreset(color)"
            ></button>
          </div>
        </template>

        <div class="mt-2 flex items-center justify-between gap-2">
          <span class="text-xs text-muted-foreground">
            当前：{{ current || '无' }}
          </span>
          <span class="flex shrink-0 gap-2">
            <Button v-if="allowClear" size="small" @click="clear">
              清空
            </Button>
            <Button size="small" type="primary" @click="confirm">
              确定
            </Button>
          </span>
        </div>
      </div>
    </template>

    <div
      class="inline-flex items-center gap-1.5 rounded border border-border"
      :class="[
        disabled ? 'cursor-not-allowed opacity-60' : 'cursor-pointer',
        size === 'small' ? 'px-1.5 py-0.5' : 'px-2 py-1',
      ]"
      @click="openPop"
    >
      <span
        class="inline-block rounded border border-border"
        :class="size === 'small' ? 'h-3.5 w-3.5' : 'h-4 w-4'"
        :style="
          current
            ? { backgroundColor: current }
            : {
                backgroundImage: CHECKERBOARD,
                backgroundSize: '8px 8px',
                backgroundPosition: '0 0,4px 4px',
              }
        "
      ></span>
      <span v-if="showText" class="text-xs">{{ current || '无' }}</span>
    </div>
  </Popover>
</template>
