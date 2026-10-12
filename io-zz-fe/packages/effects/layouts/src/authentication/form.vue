<script setup lang="ts">
defineOptions({
  name: 'AuthenticationFormView',
});

defineProps<{
  dataSide?: 'bottom' | 'left' | 'right' | 'top';
}>();
</script>

<template>
  <div
    class="relative flex-col-center bg-background px-6 py-10 lg:flex-initial lg:px-8 dark:bg-background-deep"
  >
    <slot></slot>
    <!-- Router View with KeepAlive.
         此处刻意不使用 <Transition> 包裹：KeepAlive 与 Transition 组合在客户端
         切换路由时，进入态 enter-to 不会正确应用，内层组件会卡在
         slide-right-enter-from(opacity:0) 的空白态，需整页刷新才恢复。
         去掉 Transition 后内容立即渲染，登录页缓存(include=['Login'])保留。 -->
    <RouterView v-slot="{ Component, route }">
      <KeepAlive :include="['Login']">
        <component
          :is="Component"
          :key="route.fullPath"
          class="side-content mt-6 w-full sm:mx-auto md:max-w-md"
          :data-side="dataSide"
        />
      </KeepAlive>
    </RouterView>

    <!-- Footer Copyright -->

    <div
      class="absolute right-0 bottom-3 left-0 flex justify-center text-center text-xs text-muted-foreground"
    >
      <slot name="copyright"> </slot>
    </div>
  </div>
</template>
