<!-- 이례상황 팝업 — 지도 메인에서 돌발 마커(또는 "이례상황 있음" 칩)를 누르면 화면 이동 없이 아래에서 올라오는 카드 (FR-11)
     지도는 그대로(줌·위치 유지). 제목·장소·시간·영향 노선(구간)·우회·출처를 보여 주고, 노선을 누르면 노선 상세로 간다.
     닫기: X 버튼 / 지도 빈 곳 누르기 / 아래로 끌어내리기 / Esc -->
<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import Icon from '@/components/common/Icon.vue'
import { isoToHHMM } from '@/utils/time'

const props = defineProps({
  incident: { type: Object, default: null }, // 목록의 Incident (바로 표시)
  detail: { type: Object, default: null }, // GET /incidents/{id} 결과 (impacts 포함) — 늦게 도착
  loading: { type: Boolean, default: false },
})
const emit = defineEmits(['close', 'route-click'])

const inc = computed(() => props.detail || props.incident)
const impacts = computed(() => props.detail?.impacts || [])
const MAX_ROWS = 4
/** 제목 앞의 "[집회]" 같은 머리말은 위 배지와 겹치므로 뗀다 */
const titleText = computed(() => (inc.value?.title || '').replace(/^\[[^\]]*\]\s*/, ''))

/** 날짜 키 (서울 기준 YYYY-MM-DD) */
function dayKey(iso) {
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  return d.toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' })
}
function md(iso) {
  const k = dayKey(iso)
  return k ? `${Number(k.slice(5, 7))}/${Number(k.slice(8, 10))}` : ''
}
/** 오늘 안이면 "오늘 13:00 ~ 15:00", 여러 날이면 "4/7 10:00 ~ 2/28 23:59" (장기 공사 등) */
const timeText = computed(() => {
  const i = inc.value
  if (!i?.startsAt) return ''
  const today = dayKey(new Date().toISOString())
  const s = dayKey(i.startsAt), e = dayKey(i.endsAt)
  if (s === today && (e === today || !e)) return `오늘 ${isoToHHMM(i.startsAt)} ~ ${isoToHHMM(i.endsAt)}`
  if (s === e) return `${md(i.startsAt)} ${isoToHHMM(i.startsAt)} ~ ${isoToHHMM(i.endsAt)}`
  return `${md(i.startsAt)} ${isoToHHMM(i.startsAt)} ~ ${md(i.endsAt)} ${isoToHHMM(i.endsAt)}`
})
/** 지금 진행 중인지 / 예정인지 */
const statusText = computed(() => {
  const i = inc.value
  if (!i?.startsAt) return ''
  const now = Date.now(), s = new Date(i.startsAt).getTime(), e = new Date(i.endsAt).getTime()
  if (now < s) return '예정'
  if (now <= e) return '진행 중'
  return '종료'
})
const detour = computed(() => inc.value?.detourText || impacts.value.find((x) => x.detourText)?.detourText || '')
/** 본문(장소 원문)이 제목과 거의 같으면 한 번만 보여 준다 */
const placeText = computed(() => {
  const t = (inc.value?.title || '').replace(/^\[[^\]]*\]\s*/, '').replace(/…$/, '')
  const p = inc.value?.placeText || ''
  return p && !p.startsWith(t.slice(0, 20)) ? p : t.length >= 58 ? p : ''
})

/* 아래로 끌어내려 닫기 */
const dragY = ref(0)
let startY = null
function onDown(e) { startY = e.clientY; dragY.value = 0 }
function onMove(e) { if (startY != null) dragY.value = Math.max(0, e.clientY - startY) }
function onUp() {
  if (startY == null) return
  if (dragY.value > 70) emit('close')
  startY = null
  dragY.value = 0
}
function onKey(e) { if (e.key === 'Escape') emit('close') }
onMounted(() => window.addEventListener('keydown', onKey))
onBeforeUnmount(() => window.removeEventListener('keydown', onKey))
</script>

<template>
  <div v-if="inc" class="incpop" role="dialog" aria-label="이례상황 정보" :style="dragY ? { transform: `translateY(${dragY}px)`, transition: 'none' } : null">
    <div class="grab" @pointerdown="onDown" @pointermove="onMove" @pointerup="onUp" @pointercancel="onUp"><span class="handle"></span></div>

    <div class="head">
      <span class="kind"><Icon name="warn" color="#fff" />{{ inc.kindLabel || '이례상황' }}</span>
      <span v-if="statusText" class="status" :class="{ live: statusText === '진행 중' }">{{ statusText }}</span>
      <span style="flex:1"></span>
      <button type="button" class="close" aria-label="닫기" @click="$emit('close')"><Icon name="x" /></button>
    </div>

    <div class="title">{{ titleText }}</div>
    <div v-if="placeText" class="place">{{ placeText }}</div>

    <div class="meta">
      <span class="num">{{ timeText }}</span>
      <span class="dotsep">·</span>
      <span>{{ inc.kind === 'CROWD' ? (detour || '승차 혼잡') : '지연/우회 가능' }}</span>
    </div>

    <div class="impacts">
      <div class="sub">영향 노선</div>
      <div v-if="loading && !detail" class="muted">영향 노선을 확인하는 중…</div>
      <div v-else-if="!impacts.length" class="muted">이 범위를 지나는 버스 노선이 없어요</div>
      <template v-else>
        <button v-for="im in impacts.slice(0, MAX_ROWS)" :key="im.routeId" type="button" class="imrow" @click="$emit('route-click', im)">
          <span class="rno">{{ im.number || im.routeId }}</span>
          <span class="ellipsis span">{{ im.fromStop?.name || '?' }} → {{ im.toStop?.name || '?' }}</span>
          <Icon name="chev" color="#66769A" :size="14" />
        </button>
        <div v-if="impacts.length > MAX_ROWS" class="more">
          <span v-for="im in impacts.slice(MAX_ROWS)" :key="im.routeId" class="rno small" role="button" tabindex="0" @click="$emit('route-click', im)" @keydown.enter="$emit('route-click', im)">{{ im.number || im.routeId }}</span>
        </div>
      </template>
    </div>

    <div v-if="detour" class="detour">우회 · {{ detour }}</div>
    <div class="src">출처 · {{ inc.sourceLabel }}</div>
  </div>
</template>

<style scoped>
.incpop { position: absolute; left: 0; right: 0; bottom: 0; z-index: 7; background: #fff; border-radius: 24px 24px 0 0; box-shadow: var(--shadow-sheet); padding: 0 16px calc(18px + var(--safe-bottom)); display: flex; flex-direction: column; gap: 8px; max-height: 62%; overflow-y: auto; animation: up .22s ease; transition: transform .18s ease; }
@keyframes up { from { transform: translateY(100%) } to { transform: none } }
@media (prefers-reduced-motion: reduce) { .incpop { animation: none } }
.grab { display: flex; justify-content: center; padding: 8px 0 2px; touch-action: none; cursor: grab; }
.head { display: flex; align-items: center; gap: 6px; }
.kind { display: inline-flex; align-items: center; gap: 4px; padding: 4px 10px 4px 8px; border-radius: 999px; background: var(--danger); color: #fff; font-size: 12px; font-weight: 800; }
.status { font-size: 11px; font-weight: 800; color: var(--sub); background: var(--surf2); border-radius: 999px; padding: 3px 8px; }
.status.live { color: #C8303C; background: var(--warn-soft); }
.close { width: 36px; height: 36px; border-radius: 50%; display: flex; align-items: center; justify-content: center; background: var(--surf); }
.title { font-size: 16px; font-weight: 800; letter-spacing: -.3px; color: var(--navy); line-height: 1.35; }
.place { font-size: 13px; color: var(--body); line-height: 1.45; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
.meta { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--sub); flex-wrap: wrap; }
.dotsep { color: var(--cap); }
.impacts { display: flex; flex-direction: column; gap: 6px; padding: 10px 12px; border-radius: 14px; background: #F7F8FB; }
.sub { font-size: 11px; font-weight: 800; color: var(--cap); }
.muted { font-size: 12px; color: var(--sub); }
.imrow { display: flex; align-items: center; gap: 8px; text-align: left; width: 100%; min-height: 30px; }
.rno { flex-shrink: 0; min-width: 46px; text-align: center; padding: 3px 8px; border-radius: 6px; background: var(--primary); color: #fff; font-size: 12px; font-weight: 800; }
.rno.small { min-width: 0; font-size: 11px; padding: 2px 7px; cursor: pointer; }
.span { flex: 1; min-width: 0; font-size: 12px; color: var(--body); }
.more { display: flex; flex-wrap: wrap; gap: 5px; }
.detour { font-size: 12px; color: var(--navy); font-weight: 600; }
.src { font-size: 11px; color: var(--cap); }
</style>
