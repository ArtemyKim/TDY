<!-- 화장실 팝업 — 지도 메인에서 WC 마커를 누르면 화면 이동 없이 아래에서 올라오는 카드 (IncidentPopup 과 같은 자리·방식)
     같은 좌표에 묶인 화장실을 모두 보여 준다. 닫기: X 버튼 / 지도 빈 곳 누르기 / Esc -->
<script setup>
import { computed, onMounted, onBeforeUnmount } from 'vue'
import Icon from '@/components/common/Icon.vue'

const props = defineProps({
  toilets: { type: Array, default: () => [] }, // 같은 좌표의 Toilet[] (API.md §3-1). 비어 있으면 숨김
})
const emit = defineEmits(['close'])

const SOURCES = { SEOUL: '서울시 공중화장실 위치정보 (서울 열린데이터광장)', GG: '전국공중화장실표준데이터 (공공데이터포털)' }
const sourceText = computed(() => [...new Set(props.toilets.map((t) => SOURCES[t.region]).filter(Boolean))].join(', '))

function onKey(e) { if (e.key === 'Escape') emit('close') }
onMounted(() => window.addEventListener('keydown', onKey))
onBeforeUnmount(() => window.removeEventListener('keydown', onKey))
</script>

<template>
  <div v-if="toilets.length" class="wcpop" role="dialog" aria-label="화장실 정보">
    <div class="head">
      <span class="kind">WC</span>
      <span v-if="toilets.length > 1" class="count">이 위치에 {{ toilets.length }}곳</span>
      <span style="flex:1"></span>
      <button type="button" class="close" aria-label="닫기" @click="$emit('close')"><Icon name="x" /></button>
    </div>

    <div v-for="t in toilets" :key="t.id" class="row">
      <div class="title">{{ t.name }}<span class="badge">{{ t.kind || '화장실' }}</span></div>
      <div class="meta">개방시간 · {{ t.openHours || '정보 없음' }}</div>
      <div v-if="t.address" class="addr">{{ t.address }}</div>
    </div>

    <div class="src">출처 · {{ sourceText }}</div>
  </div>
</template>

<style scoped>
.wcpop { position: absolute; left: 0; right: 0; bottom: 0; z-index: 7; background: #fff; border-radius: 24px 24px 0 0; box-shadow: var(--shadow-sheet); padding: 12px 16px calc(18px + var(--safe-bottom)); display: flex; flex-direction: column; gap: 10px; max-height: 62%; overflow-y: auto; animation: up .22s ease; }
@keyframes up { from { transform: translateY(100%) } to { transform: none } }
@media (prefers-reduced-motion: reduce) { .wcpop { animation: none } }
.head { display: flex; align-items: center; gap: 6px; }
.kind { padding: 4px 10px; border-radius: 999px; background: var(--primary); color: #fff; font-size: 12px; font-weight: 800; }
.count { font-size: 12px; font-weight: 700; color: var(--sub); }
.close { width: 36px; height: 36px; border-radius: 50%; display: flex; align-items: center; justify-content: center; background: var(--surf); }
.row { display: flex; flex-direction: column; gap: 3px; padding: 10px 12px; border-radius: 14px; background: #F7F8FB; }
.title { font-size: 15px; font-weight: 800; letter-spacing: -.3px; color: var(--navy); line-height: 1.35; }
.badge { margin-left: 6px; padding: 1px 7px; border-radius: 6px; background: var(--surf2); color: var(--sub); font-size: 11px; font-weight: 700; vertical-align: 2px; }
.meta { font-size: 12px; color: var(--body); }
.addr { font-size: 12px; color: var(--sub); }
.src { font-size: 11px; color: var(--cap); }
</style>
