<!-- 아이콘 — utils/icons.js 의 SVG 문자열을 그린다. 프로토타입 I.* 와 같은 모양 (NFR-04) -->
<script setup>
import { computed } from 'vue'
import { icon } from '@/utils/icons'

const props = defineProps({
  name: { type: String, required: true },
  color: { type: String, default: undefined }, // 함수형 아이콘의 첫 인자
  size: { type: Number, default: undefined }, // 함수형 아이콘의 둘째 인자
  on: { type: Boolean, default: undefined }, // star(on)
})
const html = computed(() => {
  // star 만 첫 인자가 on(채움 여부) — 색·크기는 그 뒤로 넘긴다
  if (props.name === 'star') return icon('star', !!props.on, props.color, props.size)
  const args = []
  if (props.color !== undefined) args.push(props.color)
  if (props.size !== undefined) {
    if (props.color === undefined) args.push(undefined)
    args.push(props.size)
  }
  return icon(props.name, ...args)
})
</script>

<template>
  <span class="ic" v-html="html"></span>
</template>

<style scoped>
.ic { display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; line-height: 0; }
</style>
