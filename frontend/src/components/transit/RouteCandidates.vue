<!-- 경로 후보 고르기 — 루틴 등록 ②단계와 스케줄러 일정의 경로 선택이 **같은 모양·같은 동작**을 쓰도록 묶은 것 (FR-02, FR-06)
     · 정렬 칩: 최소 시간 · 최소 환승 · 최소 도보 (기본 최소 시간)
     · 버스로 시작하는 경로 먼저, 지하철로 시작하는 경로는 구분선 아래 "임시"(시간표 기반)
     · **경로는 하나만**: 하나를 고르면 나머지 카드는 흐리게(45%) 잠기고, 목록 위에 안내 줄(message)이 붙는다.
       잠긴 카드를 누르면 고르지 않고 안내 줄이 한 번 깜빡인다. 바꾸려면 고른 카드를 다시 눌러 해제
     · 구간마다 탈 수 있는 버스는 목록으로만 보여 준다(LegList readonly)
     선택 상태는 부모가 들고 있다 — chosenIds 로 받고, 고르거나 해제할 때 toggle(it) 을 올린다 -->
<script setup>
import { ref, computed, nextTick } from 'vue'
import Icon from '@/components/common/Icon.vue'
import Pill from '@/components/common/Pill.vue'
import Checkbox from '@/components/common/Checkbox.vue'
import LegList from '@/components/transit/LegList.vue'
import { legColor } from '@/composables/useItineraryDraw'
import { isoToHHMM, minText } from '@/utils/time'

const props = defineProps({
  candidates: { type: Array, default: () => [] }, // Itinerary[]
  chosenIds: { type: Array, default: () => [] }, // 고른 경로 id (하나)
  title: { type: String, default: '' }, // "늘 타는 경로" / "이날 탈 경로"
  source: { type: String, default: '' }, // 오른쪽 위 출처 ("카카오맵")
  message: { type: String, default: '' }, // 하나를 골랐을 때 뜨는 안내
  delays: { type: Object, default: () => ({}) }, // 경로 id → 이례상황 때문에 더 걸리는 분 (출발 시각을 아는 일정에서만 준다)
})
const emit = defineEmits(['toggle'])

/* ---------- 정렬 — 무엇을 아끼고 싶은지로 고른다 ---------- */
const SORTS = [
  { key: 'time', label: '최소 시간' },
  { key: 'transfer', label: '최소 환승' },
  { key: 'walk', label: '최소 도보' },
]
const sortKey = ref('time')
/** 경로의 도보 시간 합(분) */
const walkMin = (it) => (it.legs || []).filter((l) => l.mode === 'WALK').reduce((s, l) => s + (l.min || 0), 0)
function sortCands(list) {
  const arr = [...list]
  if (sortKey.value === 'transfer') arr.sort((a, b) => a.transfers - b.transfers || a.totalMin - b.totalMin)
  else if (sortKey.value === 'walk') arr.sort((a, b) => walkMin(a) - walkMin(b) || a.totalMin - b.totalMin)
  else arr.sort((a, b) => a.totalMin - b.totalMin || a.transfers - b.transfers)
  return arr
}
const busStart = computed(() => sortCands(props.candidates.filter((it) => it.firstMode !== 'SUBWAY')))
const subwayStart = computed(() => sortCands(props.candidates.filter((it) => it.firstMode === 'SUBWAY')))

/* ---------- 하나만 고르기 ---------- */
const chosenSet = computed(() => new Set(props.chosenIds.map(String)))
const isChosen = (it) => chosenSet.value.has(String(it.id))
/** 다른 경로를 이미 골랐는가 — 그러면 이 카드는 흐리게 잠근다 */
const isLocked = (it) => chosenSet.value.size > 0 && !isChosen(it)
/** 안내 줄 깜빡임 — 토스트는 PC 에서 지도 쪽 아래에 떠서 패널을 보는 사람 눈에 안 띄므로 목록 안에서 알린다 */
const flash = ref(false)
const barEl = ref(null)
let flashTimer = null
function flashBar() {
  clearTimeout(flashTimer)
  flash.value = false
  nextTick(() => {
    // 클래스를 뗀 상태를 한 번 계산시켜(reflow) 연달아 눌러도 애니메이션이 처음부터 다시 돌게 한다
    void barEl.value?.offsetWidth
    flash.value = true
    flashTimer = setTimeout(() => { flash.value = false }, 700)
  })
}
/** 잠긴 카드 어디를 눌러도(체크박스·구간 줄 포함) 고르지 않고 안내만 — capture 로 안쪽 버튼보다 먼저 받는다 */
function onCardClick(e, it) {
  if (!isLocked(it)) return
  e.stopPropagation()
  e.preventDefault()
  flashBar()
}

/* ---------- 표시 ---------- */
function segs(it) {
  return (it.legs || []).map((l) => ({ grow: Math.max(1, (l.min || 1) / 4), color: legColor(l) }))
}
const hhmm = (iso) => (/^\d{2}:\d{2}$/.test(iso || '') ? iso : isoToHHMM(iso))
</script>

<template>
  <div class="rc">
    <span class="row" style="justify-content:space-between">
      <span class="rc-title">{{ title }}</span>
      <span class="rc-src">{{ source }}</span>
    </span>
    <div class="row sorts" role="group" aria-label="경로 정렬">
      <button v-for="s in SORTS" :key="s.key" type="button" class="sortchip" :aria-pressed="sortKey === s.key" @click="sortKey = s.key">{{ s.label }}</button>
    </div>
    <!-- 경로를 고르면 바로 뜨는 안내 — 목록을 내려도 위에 붙어 있고, 잠긴 카드를 누르면 한 번 깜빡인다 -->
    <div v-if="chosenSet.size && message" ref="barEl" class="onebar" :class="{ flash }" role="status" aria-live="polite">
      <Icon name="check" color="#4472B8" :size="14" />{{ message }}
    </div>
    <template v-for="(group, gi) in [busStart, subwayStart]" :key="gi">
      <div v-if="gi === 1 && group.length" class="row subdiv"><span></span>첫 구간이 지하철 · 임시(시간표 기반, 실시간 없음)<span></span></div>
      <div v-for="it in group" :key="it.id" class="card cand" :class="{ on: isChosen(it), locked: isLocked(it) }" :aria-disabled="isLocked(it)" @click.capture="onCardClick($event, it)">
        <button type="button" class="row" style="gap:10px;text-align:left;width:100%" @click="emit('toggle', it)">
          <Checkbox :on="isChosen(it)" />
          <span class="col" style="flex:1;min-width:0;gap:2px">
            <span style="display:flex;align-items:baseline;gap:6px"><b class="num" style="font-size:18px;font-weight:800;white-space:nowrap">{{ minText(it.totalMin) }}</b><b v-if="delays[it.id]" class="num" style="font-size:14px;font-weight:800;color:var(--route-red);white-space:nowrap">+ {{ minText(delays[it.id]) }}</b><span style="font-size:12px;color:var(--sub)">· {{ hhmm(it.arriveAt) }} 도착 · 환승 {{ it.transfers }}회 · 도보 {{ walkMin(it) }}분{{ it.fare ? ' · ' + it.fare.toLocaleString() + '원' : '' }}</span></span>
            <span class="row" style="gap:3px;height:8px"><span v-for="(s, i) in segs(it)" :key="i" :style="`flex-grow:${s.grow};height:100%;border-radius:4px;background:${s.color}`"></span></span>
          </span>
          <Pill v-if="it.tag" :bg="it.tag === '우회 추천' ? '#E7DFF8' : '#DCE3F0'" :color="it.tag === '우회 추천' ? '#5B3FA6' : '#4472B8'" pill-style="padding:3px 8px;flex-shrink:0">{{ it.tag }}</Pill>
        </button>
        <!-- 탈 수 있는 버스는 목록만 (고르지 않는다) -->
        <LegList :legs="it.legs" compact readonly />
      </div>
    </template>
  </div>
</template>

<style scoped>
.rc { display: flex; flex-direction: column; gap: 8px; }
.rc-title { font-size: 13px; font-weight: 700; color: var(--body); }
.rc-src { font-size: 11px; color: var(--cap); }
/* 정렬 칩 */
.sorts { gap: 6px; flex-wrap: wrap; }
.sortchip { height: 30px; padding: 0 12px; border-radius: 999px; border: 1.5px solid var(--line); background: #fff; font-size: 12.5px; font-weight: 700; color: var(--body); }
.sortchip:hover { background: var(--surf); }
.sortchip[aria-pressed="true"] { background: var(--primary); border-color: var(--primary); color: #fff; }
/* 경로 하나만 안내 — 스크롤해도 목록 위에 붙어 있다. 잠긴 카드를 누르면 테두리·배경이 한 번 진해진다 */
.onebar { position: sticky; top: 0; z-index: 2; display: flex; align-items: center; gap: 6px; padding: 9px 12px; border-radius: 10px; background: var(--surf2); border: 1.5px solid var(--surf2); color: var(--navy); font-size: 12.5px; font-weight: 700; line-height: 1.4; word-break: keep-all; box-shadow: 0 2px 8px rgba(16,41,78,.08); }
.onebar.flash { animation: onebar-flash .7s ease; }
@keyframes onebar-flash {
  0%, 100% { border-color: var(--surf2); }
  25%, 75% { border-color: var(--primary); background: #fff; }
  50% { transform: translateX(3px); }
}
@media (prefers-reduced-motion: reduce) { .onebar.flash { animation: none; border-color: var(--primary); } }
/* 지하철로 시작하는 경로 구분선 */
.subdiv { gap: 8px; font-size: 12px; color: var(--sub); }
.subdiv span { flex: 1; height: 1px; background: var(--line); }
/* 경로 카드 — 2px 테두리(체크박스 테두리와 같은 짙은 회청색) + 그림자 + 카드 사이 여백. 카드 안은 요약과 구간 목록 사이 옅은 구분선 */
.cand { padding: 12px 14px; gap: 8px; margin-bottom: 6px; border: 2px solid var(--chk-border); box-shadow: 0 2px 8px rgba(16,41,78,.07); }
.cand :deep(.leglist) { padding-top: 8px; border-top: 1px solid var(--line2); }
.cand.on { border-color: var(--primary); background: #F7FAFF; box-shadow: 0 0 0 3px rgba(68,114,184,.14); }
/* 다른 경로를 골랐을 때 나머지 — 살짝 하얗게, 누르면 안내만 뜬다 */
.cand.locked { opacity: .45; cursor: not-allowed; }
.cand.locked * { cursor: not-allowed; }
</style>
