<!-- 상단 헤더 — 프로토타입 .hdr: 뒤로 44×44 + h1 22px/800 + 우측 슬롯 (NFR-04) -->
<script setup>
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'

const props = defineProps({
  title: { type: String, default: '' },
  back: { type: String, default: '' }, // 돌아갈 경로. 비어 있으면 history back
  center: { type: Boolean, default: false }, // 제목을 가운데 정렬 (정류장·역 상세)
  sub: { type: String, default: '' }, // 제목 아래 11px 보조 문구
})
const router = useRouter()
function goBack() {
  if (props.back) router.push(props.back)
  else if (window.history.length > 1) router.back()
  else router.push('/')
}
</script>

<template>
  <div class="hdr" :style="center ? 'justify-content:space-between' : ''">
    <button class="iconbtn" aria-label="뒤로 가기" @click="goBack"><Icon name="back" /></button>
    <div v-if="center" class="col" style="align-items:center;gap:1px;min-width:0">
      <h1 class="ellipsis" style="font-size:20px;max-width:260px">{{ title }}</h1>
      <span v-if="sub" style="font-size:11px;color:var(--sub)">{{ sub }}</span>
    </div>
    <h1 v-else-if="title">{{ title }}</h1>
    <div v-if="center" style="width:44px;display:flex;justify-content:flex-end"><slot name="right" /></div>
    <div v-else style="margin-left:auto;display:flex;align-items:center;gap:6px"><slot name="right" /></div>
  </div>
</template>
