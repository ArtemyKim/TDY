<!-- 단계 표시 — 프로토타입 .steps: 비밀번호 찾기 3단계 (FR-08) -->
<script setup>
defineProps({ steps: { type: Array, default: () => [] }, current: { type: Number, default: 1 } })
</script>

<template>
  <div class="steps">
    <template v-for="(name, i) in steps" :key="name">
      <span v-if="i" class="ln"></span>
      <span class="st" :class="{ on: current >= i + 1 }"><span>{{ i + 1 }}</span>{{ name }}</span>
    </template>
  </div>
</template>
