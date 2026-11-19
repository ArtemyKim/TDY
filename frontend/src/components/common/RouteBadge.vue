<!-- 노선 번호 배지 — 프로토타입 .badge.red/green/blue/yellow: padding 5 10, radius 8, 14px/800, dim 55% (DESIGN.md §2) -->
<script setup>
import { computed } from 'vue'
import { routeClass } from '@/utils/format'

const props = defineProps({
  route: { type: Object, default: null }, // Route | Arrival (type/typeGroup 로 색 결정)
  number: { type: String, default: '' }, // route 가 없을 때 표시할 번호
  dim: { type: Boolean, default: false },
  size: { type: Number, default: 0 }, // 글자 크기 override (칩 12px 등)
  badgeStyle: { type: String, default: '' },
})
const cls = computed(() => routeClass(props.route))
const text = computed(() => props.number || props.route?.number || '')
const style = computed(() => (props.size ? `font-size:${props.size}px;padding:3px 9px;` : '') + props.badgeStyle)
</script>

<template>
  <span class="badge" :class="[cls, { dim }]" :style="style">{{ text }}</span>
</template>

<style scoped>
/* 번호가 길어도 줄바꿈하지 않는다 — "2200-1"(6글자)까지 한 줄에 들어가게 글자 자리를 6글자 폭으로 고정해
   모든 노선 배지가 같은 크기의 직사각형이 된다. 좌우 여백은 기존 값을 그대로 쓰려고 content-box 로 둔다 */
.badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: content-box;
  min-width: 6ch;
  white-space: nowrap;
}
</style>
