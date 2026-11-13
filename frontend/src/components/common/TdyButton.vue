<!-- 버튼 — 프로토타입 .btn.p/.s/.o: 높이 54, radius 14, 15px/700 (NFR-04) -->
<script setup>
defineProps({
  variant: { type: String, default: 'primary' }, // primary | secondary | outline
  type: { type: String, default: 'button' },
  disabled: { type: Boolean, default: false },
})
const cls = { primary: 'p', secondary: 's', outline: 'o' }
</script>

<template>
  <button :type="type" class="btn" :class="cls[variant] || 'p'" :disabled="disabled"><slot /></button>
</template>
