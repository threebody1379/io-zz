<script lang="ts" setup>
import { ref } from 'vue';

defineOptions({ name: 'PrivacyPolicy' });

type TabKey = 'privacy' | 'terms';

const activeTab = ref<TabKey>('privacy');

// 占位：请替换为实际生效/更新日期
const lastUpdated = 'YYYY-MM-DD';
</script>

<template>
  <div class="mx-auto w-full max-w-2xl px-4 py-8 text-left">
    <h1 class="mb-1 text-2xl font-semibold">
      {{ $t('page.privacyPolicy.title') }}
    </h1>
    <p class="mb-6 text-sm text-muted-foreground">
      {{ $t('page.privacyPolicy.lastUpdated', { date: lastUpdated }) }}
    </p>

    <!-- 切换 Tab -->
    <div class="mb-6 inline-flex rounded-lg bg-muted p-1">
      <button
        :class="
          activeTab === 'privacy'
            ? 'rounded-md bg-background px-4 py-1.5 text-sm font-medium shadow-sm'
            : 'rounded-md px-4 py-1.5 text-sm font-medium text-muted-foreground'
        "
        type="button"
        @click="activeTab = 'privacy'"
      >
        {{ $t('page.privacyPolicy.privacy') }}
      </button>
      <button
        :class="
          activeTab === 'terms'
            ? 'rounded-md bg-background px-4 py-1.5 text-sm font-medium shadow-sm'
            : 'rounded-md px-4 py-1.5 text-sm font-medium text-muted-foreground'
        "
        type="button"
        @click="activeTab = 'terms'"
      >
        {{ $t('page.privacyPolicy.terms') }}
      </button>
    </div>

    <!-- 隐私政策 -->
    <section v-show="activeTab === 'privacy'" class="space-y-5 text-sm leading-7">
      <p class="text-muted-foreground">
        {{ $t('page.privacyPolicy.privacyIntro') }}
      </p>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.collectTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.collectContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.useTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.useContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.shareTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.shareContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.protectTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.protectContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.rightsTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.rightsContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.contactTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.contactContent') }}</p>
      </div>
    </section>

    <!-- 服务条款 -->
    <section v-show="activeTab === 'terms'" class="space-y-5 text-sm leading-7">
      <p class="text-muted-foreground">
        {{ $t('page.privacyPolicy.termsIntro') }}
      </p>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.accountTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.accountContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.usageTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.usageContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.ipTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.ipContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.disclaimerTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.disclaimerContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.iprTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.iprContent') }}</p>
      </div>

      <div>
        <h2 class="mb-1 text-base font-semibold">
          {{ $t('page.privacyPolicy.governingTitle') }}
        </h2>
        <p>{{ $t('page.privacyPolicy.governingContent') }}</p>
      </div>
    </section>

    <p class="mt-8 text-xs text-muted-foreground">
      {{ $t('page.privacyPolicy.placeholderTip') }}
    </p>
  </div>
</template>
