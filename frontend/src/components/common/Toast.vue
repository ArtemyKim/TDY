<!-- 토스트 — 프로토타입 .toast: navy 알약, 1.8초. 액션 버튼(되돌리기) 지원 (NFR-04) -->
<script setup>
import { useToastStore } from '@/stores/toast'
const store = useToastStore()
</script>

<template>
  <div class="toast" :class="{ on: store.on }" role="status" aria-live="polite">
    {{ store.text }}
    <button v-if="store.actionLabel" type="button" style="margin-left:10px;color:var(--accent);font-weight:800" @click="store.runAction()">
      {{ store.actionLabel }}
    </button>
  </div>
</template>
