<!-- 토글 스위치 — 프로토타입 .toggle: 44×26, on = primary (NFR-04) -->
<script setup>
defineProps({ modelValue: { type: Boolean, default: false }, label: { type: String, default: '' }, disabled: { type: Boolean, default: false } })
const emit = defineEmits(['update:modelValue'])
</script>

<template>
  <button
    type="button"
    class="toggle"
    :class="{ on: modelValue }"
    role="switch"
    :aria-checked="modelValue"
    :aria-label="label"
    :disabled="disabled"
    @click.stop="emit('update:modelValue', !modelValue)"
  ></button>
</template>
