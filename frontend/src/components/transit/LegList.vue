<!-- 경로 구간 세로 목록 — 한 줄에 구간 하나 (BUS/WALK/SUBWAY 순서대로). 왼쪽 색 마커(대표 노선 번호 배지·호선 배지·도보 아이콘), 가운데 문구, 오른쪽 예측 좌석 pill.
     BUS 구간에 노선이 여러 개(카카오 "같은 구간을 가는 노선 묶음")면 아래에 노선 칩을 나열한다.
       · 기본: 대표(가장 빨리 오는 버스)만 진하게, 칩을 누르면 pick-route → 부모가 representativeIdx 를 바꿔 도착·좌석 기준이 바뀐다
       · selectMode: 루틴 등록용 — 칩이 체크 토글(toggle-route). 우리 DB 에 매칭 안 된 노선(routeId 없음)은 점선 칩, 선택 불가 (FR-02, FR-05, FR-06) -->
<script setup>
import Icon from '@/components/common/Icon.vue'
import { legColor, legText, representative } from '@/composables/useItineraryDraw'
import { etaText } from '@/utils/format'

const props = defineProps({
  legs: { type: Array, default: () => [] }, // Itinerary.legs
  compact: { type: Boolean, default: false }, // 시트 안에서 줄 간격 좁게
  selectMode: { type: Boolean, default: false }, // 루틴 등록: 노선 체크
  selected: { type: Object, default: () => ({}) }, // { legIdx: [routeId,...] } (selectMode)
})
const emit = defineEmits(['leg-click', 'pick-route', 'toggle-route', 'add-route'])

const rep = (l) => representative(l)
const isRep = (l, i) => rep(l) === l.routes[i]
const isSel = (legIdx, r) => (props.selected?.[String(legIdx)] || []).map(String).includes(String(r.routeId))
/** 칩 보조 문구: 실시간 있으면 "3분", 없고 매칭 안 됐으면 "정보 없음" */
function chipSub(r) {
  if (r.arrival && r.arrival.arrivalSec != null) return etaText(r.arrival.arrivalSec)
  if (!r.routeId) return '정보 없음'
  return ''
}
function onChip(legIdx, l, i) {
  const r = l.routes[i]
  if (props.selectMode) {
    if (!r.routeId) return
    emit('toggle-route', { legIdx, route: r })
  } else {
    emit('pick-route', { legIdx, routeIdx: i, route: r })
  }
}
</script>

<template>
  <div class="leglist" :class="{ compact }">
    <div v-for="(l, li) in legs" :key="li" class="legwrap">
      <button type="button" class="legrow" :class="String(l.mode || '').toLowerCase()" @click="$emit('leg-click', l)">
        <!-- 왼쪽 마커: 버스 = 대표 노선색 번호 배지 / 지하철 = 호선색 배지 / 도보 = 회색 원 + 아이콘 -->
        <span v-if="l.mode === 'BUS'" class="mk" :style="`background:${legColor(l)}`">{{ rep(l)?.number || l.number || '버스' }}</span>
        <span v-else-if="l.mode === 'SUBWAY'" class="mk" :style="`background:${legColor(l)}`">{{ l.line }}</span>
        <span v-else class="mk walk"><Icon name="walk" /></span>
        <span class="txt" :style="l.mode === 'WALK' ? 'color:var(--cap)' : ''">{{ legText(l) }}</span>
        <span v-if="l.mode === 'BUS' && l.predictedSeat != null" class="pill" style="background:var(--accent-soft);flex-shrink:0">예측 {{ l.predictedSeat }}석</span>
      </button>
      <!-- 노선 묶음 칩 (2개 이상이거나 선택 모드) -->
      <div v-if="l.mode === 'BUS' && l.routes && (l.routes.length > 1 || selectMode)" class="chips">
        <span class="chiplabel">{{ selectMode ? '탈 버스 선택' : '같은 구간' }}</span>
        <button
          v-for="(r, i) in l.routes"
          :key="r.routeId || r.number"
          type="button"
          class="chip"
          :class="{ rep: !selectMode && isRep(l, i), sel: selectMode && isSel(li, r), unmatched: !r.routeId }"
          :style="`--c:${r.color || '#3D5BAB'}`"
          :title="r.routeId ? '' : '우리 데이터에 없는 노선이라 실시간·좌석을 보여줄 수 없어요'"
          :aria-pressed="selectMode ? isSel(li, r) : isRep(l, i)"
          @click="onChip(li, l, i)"
        >
          <span v-if="selectMode" class="box" :class="{ on: isSel(li, r) }"><Icon v-if="isSel(li, r)" name="check" :size="12" /></span>
          <b>{{ r.number }}</b>
          <small v-if="chipSub(r)">{{ chipSub(r) }}</small>
          <small v-if="r.predictedSeat != null">· {{ r.predictedSeat }}석</small>
        </button>
        <!-- 선택 모드: 같은 승·하차 정류장을 지나는 다른 노선 추가 (예: 대림역→구로구청 654 외에 구로10·6613) -->
        <button v-if="selectMode && l.from?.stopId && l.to?.stopId" type="button" class="chip add" @click="emit('add-route', { legIdx: li, leg: l })">+ 노선 추가</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.leglist { display: flex; flex-direction: column; }
.legwrap { position: relative; display: flex; flex-direction: column; }
.legrow { display: flex; align-items: center; gap: 10px; min-height: 38px; padding: 4px 0; font-size: 13px; text-align: left; width: 100%; position: relative; }
.compact .legrow { min-height: 34px; padding: 2px 0; }
/* 구간 사이 세로 연결선 (마커 중앙 아래) */
.legwrap + .legwrap::before { content: ""; position: absolute; left: 21px; top: -8px; width: 2px; height: 12px; background: var(--line2); }
.mk { min-width: 44px; height: 24px; padding: 0 7px; border-radius: 7px; color: #fff; font-size: 12px; font-weight: 800; display: flex; align-items: center; justify-content: center; flex-shrink: 0; white-space: nowrap; }
.mk.walk { background: var(--surf); border: 1px solid var(--line2); }
.txt { flex: 1; min-width: 0; font-weight: 500; line-height: 1.35; word-break: keep-all; }
.chips { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; padding: 0 0 6px 54px; }
.compact .chips { padding-left: 54px; }
.chiplabel { font-size: 11px; color: var(--cap); margin-right: 2px; }
.chip { display: inline-flex; align-items: center; gap: 4px; height: 26px; padding: 0 9px; border-radius: 999px; font-size: 12px; border: 1.5px solid var(--line); background: #fff; color: var(--body); }
.chip b { font-weight: 800; color: var(--c); }
.chip small { font-size: 11px; color: var(--sub); }
.chip.rep, .chip.sel { background: var(--c); border-color: var(--c); color: #fff; }
.chip.rep b, .chip.sel b, .chip.rep small, .chip.sel small { color: #fff; }
.chip.unmatched { border-style: dashed; opacity: .7; }
.chip.add { border-style: dashed; color: var(--primary); font-weight: 700; }
.box { width: 16px; height: 16px; border-radius: 5px; border: 1.5px solid var(--chk-border); background: #fff; display: inline-flex; align-items: center; justify-content: center; color: var(--c); }
.box.on { border-color: #fff; }
</style>
