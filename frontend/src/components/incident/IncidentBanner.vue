<!-- 이례상황 배너 — "내 경로에 이례상황 있음 · 범위 보기" 빨간(danger) 46px 버튼 (FR-11) -->
<script setup>
import Icon from '@/components/common/Icon.vue'
defineProps({ text: { type: String, default: '내 경로에 이례상황 있음' }, action: { type: String, default: '범위 보기' } })
defineEmits(['click'])
</script>

<template>
  <button type="button" class="row banner" @click="$emit('click')">
    <Icon name="warn" color="#fff" /><span style="flex:1;font-size:14px;font-weight:800">{{ text }}</span><span style="font-size:12px;opacity:.9">{{ action }}</span><Icon name="chev" color="#fff" />
  </button>
</template>

<style scoped>
.banner { margin: 10px 16px 0; gap: 10px; height: 46px; padding: 0 14px; border-radius: 12px; background: var(--danger); color: #fff; text-align: left; box-shadow: 0 4px 14px rgba(200,70,78,.3); flex-shrink: 0; width: auto; }
</style>
