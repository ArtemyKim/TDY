<!-- 반복 요일 선택 — 프로토타입 .day: 44 원형 7개, on = primary (FR-06) -->
<script setup>
import { DAY_LABELS } from '@/utils/format'
defineProps({ modelValue: { type: Array, default: () => [true, true, true, true, true, false, false] } })
const emit = defineEmits(['update:modelValue'])
function toggle(flags, i) {
  const next = [...flags]
  next[i] = !next[i]
  emit('update:modelValue', next)
}
</script>

<template>
  <div style="display:flex;justify-content:space-between">
    <button
      v-for="(d, i) in DAY_LABELS"
      :key="d"
      type="button"
      class="day"
      :class="{ on: modelValue[i] }"
      :aria-pressed="!!modelValue[i]"
      @click="toggle(modelValue, i)"
    >
      {{ d }}
    </button>
  </div>
</template>
