<!-- 이례상황 칩 — "이례상황 있음 · 집회" (warn-soft). prefix 로 문구를 바꿀 수 있다 ("이 경로에 이례상황 있음", "이 루틴에 이례상황 있음").
     count 가 2 이상이면 "외 N건". 지연 시간은 표시하지 않고 "지연/우회 가능" 만 (API.md §8 정책, FR-11) -->
<script setup>
import Icon from '@/components/common/Icon.vue'
defineProps({
  incident: { type: Object, default: null },
  compact: { type: Boolean, default: false },
  prefix: { type: String, default: '이례상황 있음' },
  count: { type: Number, default: 1 },
})
defineEmits(['click'])
</script>

<template>
  <button v-if="incident" type="button" class="row chipwrap" :class="{ compact }" @click="$emit('click', incident)">
    <Icon name="warn" />
    <span class="col" style="gap:1px;min-width:0;flex:1;text-align:left">
      <span style="font-size:12px;font-weight:800">{{ prefix }} · {{ incident.kindLabel || '이례상황' }}<template v-if="count > 1"> 외 {{ count - 1 }}건</template></span>
      <span v-if="!compact" class="ellipsis" style="font-size:11px;color:var(--body)">{{ incident.title }}{{ incident.kind === 'CROWD' ? '' : ' · 지연/우회 가능' }}{{ incident.detourText ? ' · ' + incident.detourText : '' }}</span>
    </span>
    <Icon name="chev" />
  </button>
</template>

<style scoped>
.chipwrap { gap: 8px; padding: 8px 12px; border-radius: 10px; background: var(--warn-soft); width: 100%; }
.chipwrap.compact { width: auto; padding: 4px 9px; border-radius: 999px; }
</style>
