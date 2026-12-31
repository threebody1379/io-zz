<script setup lang="ts">
/**
 * 画布组件容器：负责拖拽移动与八向缩放
 * @description 坐标使用设计画布像素（未缩放），鼠标位移按 scale 换算。
 */
import type { ReportScreenComponent } from '#/api';

import { computed } from 'vue';

import { MIN_COMPONENT_H, MIN_COMPONENT_W } from '../../screen/types';

const props = defineProps<{
  item: ReportScreenComponent;
  /** 画布缩放比例 */
  scale: number;
  selected: boolean;
  /** 吸附网格，0 表示不吸附 */
  snap?: number;
}>();

const emit = defineEmits<{
  change: [patch: Partial<ReportScreenComponent>];
  select: [];
}>();

/** 缩放方向：n/s/e/w + 四角 */
type ResizeDir = 'e' | 'n' | 'ne' | 'nw' | 's' | 'se' | 'sw' | 'w';

const HANDLES: { class: string; cursor: string; dir: ResizeDir; }[] = [
  {
    dir: 'nw',
    class: 'left-0 top-0 -translate-x-1/2 -translate-y-1/2',
    cursor: 'nwse-resize',
  },
  {
    dir: 'n',
    class: 'left-1/2 top-0 -translate-x-1/2 -translate-y-1/2',
    cursor: 'ns-resize',
  },
  {
    dir: 'ne',
    class: 'right-0 top-0 translate-x-1/2 -translate-y-1/2',
    cursor: 'nesw-resize',
  },
  {
    dir: 'e',
    class: 'right-0 top-1/2 translate-x-1/2 -translate-y-1/2',
    cursor: 'ew-resize',
  },
  {
    dir: 'se',
    class: 'right-0 bottom-0 translate-x-1/2 translate-y-1/2',
    cursor: 'nwse-resize',
  },
  {
    dir: 's',
    class: 'left-1/2 bottom-0 -translate-x-1/2 translate-y-1/2',
    cursor: 'ns-resize',
  },
  {
    dir: 'sw',
    class: 'left-0 bottom-0 -translate-x-1/2 translate-y-1/2',
    cursor: 'nesw-resize',
  },
  {
    dir: 'w',
    class: 'left-0 top-1/2 -translate-x-1/2 -translate-y-1/2',
    cursor: 'ew-resize',
  },
];

const boxStyle = computed(() => ({
  left: `${props.item.x}px`,
  top: `${props.item.y}px`,
  width: `${props.item.w}px`,
  height: `${props.item.h}px`,
}));

/** 按吸附网格取整 */
function snapValue(value: number) {
  const gap = props.snap ?? 0;
  return gap > 0 ? Math.round(value / gap) * gap : Math.round(value);
}

/** 计算拖拽/缩放后的新位置（限制在画布内、不小于最小尺寸） */
function resolve(
  dir: 'move' | ResizeDir,
  dx: number,
  dy: number,
  origin: { h: number; w: number; x: number; y: number; },
): Partial<ReportScreenComponent> {
  let { x, y, w, h } = origin;
  if (dir === 'move') {
    x = Math.max(0, x + dx);
    y = Math.max(0, y + dy);
    return { x: snapValue(x), y: snapValue(y) };
  }
  if (dir.includes('e')) {
    w = Math.max(MIN_COMPONENT_W, w + dx);
  }
  if (dir.includes('s')) {
    h = Math.max(MIN_COMPONENT_H, h + dy);
  }
  if (dir.includes('w')) {
    const nextW = Math.max(MIN_COMPONENT_W, w - dx);
    x = x + (w - nextW);
    w = nextW;
  }
  if (dir.includes('n')) {
    const nextH = Math.max(MIN_COMPONENT_H, h - dy);
    y = y + (h - nextH);
    h = nextH;
  }
  return {
    x: snapValue(Math.max(0, x)),
    y: snapValue(Math.max(0, y)),
    w: snapValue(w),
    h: snapValue(h),
  };
}

/** 开始拖拽：按下时记录起点，移动时按缩放换算回设计坐标 */
function handlePointerDown(event: PointerEvent, dir: 'move' | ResizeDir) {
  event.preventDefault();
  event.stopPropagation();
  emit('select');

  const startX = event.clientX;
  const startY = event.clientY;
  const origin = {
    x: props.item.x,
    y: props.item.y,
    w: props.item.w,
    h: props.item.h,
  };
  const scale = props.scale || 1;

  const onMove = (moveEvent: PointerEvent) => {
    emit(
      'change',
      resolve(
        dir,
        (moveEvent.clientX - startX) / scale,
        (moveEvent.clientY - startY) / scale,
        origin,
      ),
    );
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
}
</script>

<template>
  <div
    class="group absolute"
    :style="boxStyle"
    @pointerdown="handlePointerDown($event, 'move')"
  >
    <div
      class="h-full w-full overflow-hidden rounded-md transition-colors"
      :class="
        selected
          ? 'border border-primary'
          : 'border border-[#1b2c45] group-hover:border-[#2f5c96]'
      "
    >
      <slot></slot>
    </div>

    <div
      v-for="handle in selected ? HANDLES : []"
      :key="handle.dir"
      class="absolute h-2 w-2 rounded-sm border border-primary bg-white"
      :class="handle.class"
      :style="{ cursor: handle.cursor }"
      @pointerdown="handlePointerDown($event, handle.dir)"
    ></div>
  </div>
</template>
